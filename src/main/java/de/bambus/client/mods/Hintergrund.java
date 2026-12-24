package de.bambus.client.mods;

import de.bambus.client.BambusClient;
import de.bambus.client.Hinweise;
import de.bambus.client.Statistik;
import de.bambus.client.screen.BambusTitelScreen;
import de.bambus.client.screen.KlassischerTitelScreen;
import de.bambus.client.screen.ModBrowserScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.main.GameConfig;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.quickplay.QuickPlay;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Neustart im Hintergrund: Ein zweites Minecraft lädt unsichtbar mit den geänderten Mods, während man weiterspielt.
 * Ist es fertig, speichert das alte die Welt, das neue zeigt sein Fenster an derselben Stelle und geht in dieselbe Welt
 * oder auf denselben Server. So laufen auch Mods, die schon beim Start da sein müssen (Sodium, Iris, Lithium …).
 *
 * <p>Diese Klasse steckt in beiden Spielen. Sie reden über kleine Dateien im {@linkplain Mods#arbeitsOrdner() Arbeitsordner}:</p>
 * <ul>
 * <li>{@link #PID} – der {@link Neustarter} hat das neue Spiel gestartet</li>
 * <li>{@link #GELADEN} – das neue Spiel steht im Hauptmenü und wartet</li>
 * <li>{@link #WECHSEL} – das alte Spiel hat die Welt verlassen, das neue ist dran</li>
 * <li>{@link #DA} – das Fenster des neuen Spiels ist zu sehen, das alte kann weg</li>
 * <li>{@link #ABBRUCH} – das neue Spiel wird nicht mehr gebraucht</li>
 * </ul>
 * <p>Beendet sich der Neustarter, bevor gewechselt wurde, ist das neue Spiel beim Laden gescheitert.</p>
 */
public final class Hintergrund {

	private Hintergrund() {}

	/** Steht im Startbefehl des neuen Spiels. */
	static final String KENNUNG = "bambus.hintergrund";
	static final String OHNE_MODS = "fabric.debug.disableModIds";
	static final String PID = "hintergrund.pid", GELADEN = "hintergrund.geladen",
			WECHSEL = "hintergrund.wechsel", DA = "hintergrund.da", ABBRUCH = "hintergrund.abbruch";
	/** Dateinamen der Mods, die das neue Spiel auslässt (sie werden erst nach dem Wechsel umbenannt). */
	private static final String OHNE = "hintergrund.ohne";

	private static final long GB = 1L << 30;

	public enum Stand { AUS, LAEDT, FERTIG }

	// ================================================================ Das neue Spiel

	private static volatile boolean versteckt = System.getProperty(KENNUNG) != null;
	/** Die Mixins fürs Fenster greifen – nur dann bliebe das neue Spiel wirklich unsichtbar. */
	private static boolean fensterGreift;
	private static boolean mitZiel;
	private static int fertigeTicks;
	private static boolean gemeldet;

	/** Lädt dieses Minecraft gerade unsichtbar? */
	public static boolean versteckt() {
		return versteckt;
	}

	/** Ist dies das Minecraft, in dem man spielt? Nur dann darf es Spielstände schreiben. */
	public static boolean amZug() {
		return !versteckt && !abgegeben;
	}

	/** Wartet dieses Minecraft fertig geladen auf den Wechsel (dann genügen wenige Bilder pro Sekunde)? */
	public static boolean wartet() {
		return versteckt && gemeldet;
	}

	/** Kurz bevor Minecraft sein Fenster anlegt. */
	public static void fensterEntsteht() {
		fensterGreift = true;
		if (versteckt) Fenster.unsichtbarAnlegen();
	}

	/** Ist dieses Spiel nach dem Wechsel auf dem Weg in eine Welt oder auf einen Server? */
	static boolean mitZiel() {
		return mitZiel;
	}

	/** Mods, die noch als .jar daliegen, die dieses Spiel aber absichtlich nicht geladen hat. */
	static List<String> ausgelassen() {
		if (!versteckt) return List.of();
		try {
			return Files.readAllLines(datei(OHNE));
		} catch (IOException e) {
			return List.of();
		}
	}

	private static void tickVersteckt(Minecraft mc) {
		if (!gemeldet) {
			fertigeTicks = mc.getOverlay() == null && mc.screen != null ? fertigeTicks + 1 : 0;
			if (fertigeTicks < 10) return;
			gemeldet = true;
			schreibe(GELADEN, List.of("fertig"));
		}
		if (!Files.exists(datei(WECHSEL))) return;
		try {
			zeigen(mc, Files.readAllLines(datei(WECHSEL)));
		} catch (IOException e) {
			// gleich noch einmal lesen
		}
	}

	/** Zeilen: Art und Name des Ziels, dann x, y, Breite, Höhe, maximiert, Vollbild. */
	private static void zeigen(Minecraft mc, List<String> z) {
		versteckt = false;
		Fenster.zeigen(mc, zahl(z, 2), zahl(z, 3), zahl(z, 4), zahl(z, 5), zahl(z, 6) != 0);
		// Was man inzwischen im alten Spiel umgestellt hat
		mc.options.load();
		BambusClient.einstellungenNeuLesen(mc);
		Statistik.laden();
		if (zahl(z, 7) != 0) Fenster.vollbild(mc);
		schreibe(DA, List.of("da"));

		mitZiel = !z.get(1).isEmpty();
		if (!mitZiel) return;
		QuickPlay.connect(mc, z.get(0).equals("server") ? new GameConfig.QuickPlayMultiplayerData(z.get(1))
				: new GameConfig.QuickPlaySinglePlayerData(z.get(1)), null);
	}

	private static int zahl(List<String> zeilen, int nr) {
		return Integer.parseInt(zeilen.get(nr));
	}

	// ================================================================ Das alte Spiel

	private static volatile Stand stand = Stand.AUS;
	private static long seit;
	private static boolean wechselGewuenscht;
	/** Der {@link Neustarter}, der auf das neue Spiel aufpasst. */
	private static Process helfer;
	/** Das neue Spiel hat übernommen. */
	private static volatile boolean abgegeben;

	public static final String VERWORFEN = "Mods geändert – starte neu, wenn du fertig bist";
	private static volatile boolean verworfen;

	public static Stand stand() {
		return stand;
	}

	/** Wie lange das neue Spiel schon lädt, in Sekunden. */
	public static int sekunden() {
		return (int) ((System.currentTimeMillis() - seit) / 1000);
	}

	/** null, wenn der Neustart im Hintergrund geht – sonst der Grund, warum nicht. */
	public static String warumNicht() {
		String grund = Neustart.warumNicht();
		if (grund != null) return grund;
		if (!fensterGreift || System.getProperty(OHNE_MODS) != null) return "Geht mit diesem Start nicht im Hintergrund";
		if (!speicherReicht()) return "Zu wenig freier Arbeitsspeicher für ein zweites Minecraft";
		if (Mods.abschaltIds() == null) return "Eine ältere Version ersetzt eine neuere – das geht nur mit normalem Neustart";
		return null;
	}

	/** Das zweite Minecraft unsichtbar starten. Gibt eine Fehlermeldung zurück oder null. */
	public static String starten() {
		if (stand != Stand.AUS) return null;
		String grund = warumNicht();
		if (grund != null) return grund;
		try {
			Files.createDirectories(Mods.arbeitsOrdner());
			// Ein eben abgebrochener Neustart muss ganz weg sein, sonst hält sein Helfer den neuen für seinen eigenen
			if (helfer != null && !helfer.waitFor(3, TimeUnit.SECONDS)) return "Der letzte Neustart wird noch beendet – versuch es gleich noch einmal";
			for (String n : new String[]{PID, GELADEN, WECHSEL, DA, ABBRUCH}) Files.deleteIfExists(datei(n));
			List<String[]> um = Mods.umbenennungen();
			List<String> ohne = new ArrayList<>();
			for (String[] u : um) ohne.add(Path.of(u[0]).getFileName().toString());
			schreibe(OHNE, ohne);
			List<String> befehl = Neustart.befehl(List.of());
			befehl.remove("--fullscreen");   // ins Vollbild geht es erst beim Wechsel
			String ids = String.join(",", Mods.abschaltIds());
			if (!ids.isEmpty()) befehl.add(1, "-D" + OHNE_MODS + "=" + ids);
			befehl.add(1, "-D" + KENNUNG + "=1");
			helfer = Neustart.starteHelfer("hintergrund", befehl, um, Mods.neueDateien());
		} catch (IOException e) {
			return "Neustart nicht möglich: " + e.getMessage();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return "Neustart nicht möglich";
		}
		verworfen = false;
		seit = System.currentTimeMillis();
		stand = Stand.LAEDT;
		return null;
	}

	/** Das neue Spiel wird nicht gebraucht (Mods noch einmal geändert, Minecraft beendet): schließen. */
	public static void abbrechen() {
		if (stand == Stand.AUS) return;
		stand = Stand.AUS;
		wechselGewuenscht = false;
		schreibe(ABBRUCH, List.of("abbruch"));
		ProcessHandle neu = neuesSpiel();
		if (neu == null) return;   // noch gar nicht gestartet – der Helfer sieht den Abbruch
		neu.destroyForcibly();
		try {
			neu.onExit().get(2, TimeUnit.SECONDS);   // Windows gibt die Mod-Dateien erst danach frei
		} catch (Exception e) {
			// dann eben ohne zu warten
		}
	}

	/** Die Mods haben sich geändert: Das neue Spiel hätte noch die alten – schließen und Bescheid sagen. */
	static void verwerfen() {
		if (stand == Stand.AUS) return;
		abbrechen();
		verworfen = true;
	}

	/** Wurde das neue Spiel gerade {@linkplain #verwerfen() verworfen}? Sagt es nur einmal. */
	public static boolean nimmVerworfen() {
		boolean ja = verworfen;
		verworfen = false;
		return ja;
	}

	/** Beim nächsten Tick hinüberwechseln (nicht mitten im Zeichnen). */
	public static void wechseln() {
		wechselGewuenscht = stand == Stand.FERTIG;
	}

	public static void tick(Minecraft mc) {
		if (versteckt) {
			tickVersteckt(mc);
			return;
		}
		if (!(mc.screen instanceof ModBrowserScreen) && nimmVerworfen()) Hinweise.zeige("mods", "Neues Minecraft lädt nicht weiter", VERWORFEN, 0xFFFFC857);
		if (stand == Stand.AUS) return;
		if (stand == Stand.LAEDT && Files.exists(datei(GELADEN))) {
			stand = Stand.FERTIG;
			// Im Mods-Fenster steht es schon, dort läge der Hinweis nur über dem Knopf
			if (mc.level != null && !(mc.screen instanceof ModBrowserScreen)) Hinweise.zeige("mods", "Neues Minecraft ist bereit", "Zum Wechseln Mods-Fenster öffnen", 0xFF4ADE80);
		}
		if (!helfer.isAlive()) {
			gescheitert("Du spielst einfach weiter – schalte die letzte Mod aus");
			return;
		}
		// Im Hauptmenü verpasst man nichts: gleich hinüber
		boolean imHauptmenue = mc.level == null && mc.getOverlay() == null
				&& (mc.screen instanceof TitleScreen || mc.screen instanceof BambusTitelScreen || mc.screen instanceof KlassischerTitelScreen);
		if (stand == Stand.FERTIG && (wechselGewuenscht || imHauptmenue)) hinueber(mc);
	}

	private static void gescheitert(String text) {
		ProcessHandle neu = neuesSpiel();   // läuft nur noch, wenn der Helfer ausgefallen ist
		if (neu != null) neu.destroyForcibly();
		stand = Stand.AUS;
		wechselGewuenscht = false;
		Hinweise.zeige("mods", "Minecraft startet mit diesen Mods nicht", text, 0xFFFF5A6E);
	}

	private static void hinueber(Minecraft mc) {
		wechselGewuenscht = false;
		ProcessHandle neu = neuesSpiel();
		if (neu == null) return;   // gerade abgestürzt – der Helfer beendet sich gleich
		String[] ziel = Neustart.zielTeile(mc);
		int[] lage = Fenster.lage(mc);
		List<String[]> um;
		try {
			um = Mods.umbenennungen();
			Neustart.merkeAenderungen(um, Mods.neueDateien());
		} catch (IOException e) {
			Hinweise.zeige("mods", "Wechsel nicht möglich", String.valueOf(e.getMessage()), 0xFFFF5A6E);
			abbrechen();
			return;
		}
		mc.options.save();
		BambusClient.config.speichern();
		if (mc.level != null) mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);   // speichert die Welt und gibt sie frei
		// Das Speichern kann dauern: Ist das neue Spiel inzwischen weg, bleibt man in diesem
		if (!neu.isAlive() || !helfer.isAlive()) {
			gescheitert(WIEDER_HINEIN);
			return;
		}

		Statistik.speichern();
		abgegeben = true;
		Mods.setzeUebergeben(true);
		stand = Stand.AUS;
		List<String> zeilen = new ArrayList<>(List.of(ziel));
		for (int l : lage) zeilen.add(String.valueOf(l));
		Fenster.vordergrundErlauben(neu.pid());
		schreibe(WECHSEL, zeilen);
		// Das alte Fenster bleibt stehen, bis das neue davor liegt – so blitzt der Desktop nicht auf
		for (long ende = System.currentTimeMillis() + 6000; System.currentTimeMillis() < ende && neu.isAlive() && !Files.exists(datei(DA)); ) {
			try {
				Thread.sleep(10);
			} catch (InterruptedException e) {
				break;
			}
		}
		if (!neu.isAlive() && !Files.exists(datei(DA)) && helferFertig()) {   // abgestürzt, bevor der Helfer den Wechsel sah
			abgegeben = false;
			Mods.setzeUebergeben(false);
			gescheitert(WIEDER_HINEIN);
			return;
		}
		Mods.wuenscheFuerLauncher(um);
		Fenster.verstecken(mc);
		mc.stop();
	}

	private static final String WIEDER_HINEIN = "Deine Welt ist gespeichert – geh einfach wieder hinein";

	/** Hat der Helfer aufgegeben? Hat er den Wechsel noch gesehen, startet er selbst ein Minecraft ohne die Änderungen. */
	private static boolean helferFertig() {
		try {
			return helfer.waitFor(2, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			return false;
		}
	}

	private static ProcessHandle neuesSpiel() {
		try {
			return ProcessHandle.of(Long.parseLong(Files.readString(datei(PID)).trim())).filter(ProcessHandle::isAlive).orElse(null);
		} catch (IOException | NumberFormatException e) {
			return null;
		}
	}

	// ================================================================ Arbeitsspeicher

	/** Reicht der freie Arbeitsspeicher für ein zweites Minecraft, ohne dass der Computer auslagern muss? */
	private static boolean speicherReicht() {
		if (!(ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os)) return false;
		// macOS zählt Zwischenspeicher als belegt – dort sagt nur die Gesamtgröße etwas aus
		if (System.getProperty("os.name", "").startsWith("Mac")) return os.getTotalMemorySize() >= 15 * GB;
		long frei = os.getFreeMemorySize();
		try {
			for (String z : Files.readAllLines(Path.of("/proc/meminfo"))) {
				if (z.startsWith("MemAvailable:")) frei = Long.parseLong(z.replaceAll("\\D", "")) * 1024;
			}
		} catch (IOException | RuntimeException e) {
			// nicht Linux
		}
		return frei >= Math.min(Runtime.getRuntime().maxMemory(), 2 * GB) + GB;
	}

	// ================================================================ Dateien

	private static Path datei(String name) {
		return Mods.arbeitsOrdner().resolve(name);
	}

	/** Erst fertig schreiben, dann umbenennen: das andere Spiel liest nie eine halbe Datei. */
	private static void schreibe(String name, List<String> zeilen) {
		Path tmp = datei(name + ".tmp");
		try {
			Files.write(tmp, zeilen, StandardCharsets.UTF_8);
			Files.move(tmp, datei(name), StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			System.err.println("[Bambus] Neustart im Hintergrund: " + e);
		}
	}
}
