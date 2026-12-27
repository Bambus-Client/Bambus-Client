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

public final class Hintergrund {

	private Hintergrund() {}

	static final String KENNUNG = "bambus.hintergrund";
	static final String OHNE_MODS = "fabric.debug.disableModIds";
	static final String PID = "hintergrund.pid", GELADEN = "hintergrund.geladen",
			WECHSEL = "hintergrund.wechsel", DA = "hintergrund.da", ABBRUCH = "hintergrund.abbruch";
	private static final String OHNE = "hintergrund.ohne";

	private static final long GB = 1L << 30;

	public enum Stand { AUS, LAEDT, FERTIG }

	private static volatile boolean versteckt = System.getProperty(KENNUNG) != null;
	private static boolean fensterGreift;
	private static boolean mitZiel;
	private static int fertigeTicks;
	private static boolean gemeldet;

	public static boolean versteckt() {
		return versteckt;
	}

	public static boolean amZug() {
		return !versteckt && !abgegeben;
	}

	public static boolean wartet() {
		return versteckt && gemeldet;
	}

	public static void fensterEntsteht() {
		fensterGreift = true;
		if (versteckt) Fenster.unsichtbarAnlegen();
	}

	static boolean mitZiel() {
		return mitZiel;
	}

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
		}
	}

	private static void zeigen(Minecraft mc, List<String> z) {
		versteckt = false;
		Fenster.zeigen(mc, zahl(z, 2), zahl(z, 3), zahl(z, 4), zahl(z, 5), zahl(z, 6) != 0);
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

	private static volatile Stand stand = Stand.AUS;
	private static long seit;
	private static boolean wechselGewuenscht;
	private static Process helfer;
	private static volatile boolean abgegeben;

	public static final String VERWORFEN = "Mods geändert – starte neu";
	private static volatile boolean verworfen;

	public static Stand stand() {
		return stand;
	}

	public static int sekunden() {
		return (int) ((System.currentTimeMillis() - seit) / 1000);
	}

	public static String warumNicht() {
		String grund = Neustart.warumNicht();
		if (grund != null) return grund;
		if (!fensterGreift || System.getProperty(OHNE_MODS) != null) return "Geht mit diesem Start nicht im Hintergrund";
		if (!speicherReicht()) return "Zu wenig freier Arbeitsspeicher für ein zweites Minecraft";
		if (Mods.abschaltIds() == null) return "Eine ältere Version ersetzt eine neuere – das geht nur mit normalem Neustart";
		return null;
	}

	public static String starten() {
		if (stand != Stand.AUS) return null;
		String grund = warumNicht();
		if (grund != null) return grund;
		try {
			Files.createDirectories(Mods.arbeitsOrdner());
			if (helfer != null && !helfer.waitFor(3, TimeUnit.SECONDS)) return "Der letzte Neustart wird noch beendet – versuch es gleich noch einmal";
			for (String n : new String[]{PID, GELADEN, WECHSEL, DA, ABBRUCH}) Files.deleteIfExists(datei(n));
			List<String[]> um = Mods.umbenennungen();
			List<String> ohne = new ArrayList<>();
			for (String[] u : um) ohne.add(Path.of(u[0]).getFileName().toString());
			schreibe(OHNE, ohne);
			List<String> befehl = Neustart.befehl(List.of());
			befehl.remove("--fullscreen");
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

	public static void abbrechen() {
		if (stand == Stand.AUS) return;
		stand = Stand.AUS;
		wechselGewuenscht = false;
		schreibe(ABBRUCH, List.of("abbruch"));
		ProcessHandle neu = neuesSpiel();
		if (neu == null) return;
		neu.destroyForcibly();
		try {
			neu.onExit().get(2, TimeUnit.SECONDS);
		} catch (Exception e) {
		}
	}

	static void verwerfen() {
		if (stand == Stand.AUS) return;
		abbrechen();
		verworfen = true;
	}

	public static boolean nimmVerworfen() {
		boolean ja = verworfen;
		verworfen = false;
		return ja;
	}

	public static void wechseln() {
		wechselGewuenscht = stand == Stand.FERTIG;
	}

	public static void tick(Minecraft mc) {
		if (versteckt) {
			tickVersteckt(mc);
			return;
		}
		if (!(mc.screen instanceof ModBrowserScreen) && nimmVerworfen()) Hinweise.zeige("mods", "Neustart gestoppt", VERWORFEN, 0xFFFFC857);
		if (stand == Stand.AUS) return;
		if (stand == Stand.LAEDT && Files.exists(datei(GELADEN))) {
			stand = Stand.FERTIG;
			if (mc.level != null && !(mc.screen instanceof ModBrowserScreen)) Hinweise.zeige("mods", "Neues Minecraft ist bereit", "Zum Wechseln Mods-Fenster öffnen", 0xFF4ADE80);
		}
		if (!helfer.isAlive()) {
			gescheitert("Schalte die letzte Mod aus");
			return;
		}
		boolean imHauptmenue = mc.level == null && mc.getOverlay() == null
				&& (mc.screen instanceof TitleScreen || mc.screen instanceof BambusTitelScreen || mc.screen instanceof KlassischerTitelScreen);
		if (stand == Stand.FERTIG && (wechselGewuenscht || imHauptmenue)) hinueber(mc);
	}

	private static void gescheitert(String text) {
		ProcessHandle neu = neuesSpiel();
		if (neu != null) neu.destroyForcibly();
		stand = Stand.AUS;
		wechselGewuenscht = false;
		Hinweise.zeige("mods", "Minecraft startet nicht", text, 0xFFFF5A6E);
	}

	private static void hinueber(Minecraft mc) {
		wechselGewuenscht = false;
		ProcessHandle neu = neuesSpiel();
		if (neu == null) return;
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
		if (mc.level != null) mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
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
		for (long ende = System.currentTimeMillis() + 6000; System.currentTimeMillis() < ende && neu.isAlive() && !Files.exists(datei(DA)); ) {
			try {
				Thread.sleep(10);
			} catch (InterruptedException e) {
				break;
			}
		}
		if (!neu.isAlive() && !Files.exists(datei(DA)) && helferFertig()) {
			abgegeben = false;
			Mods.setzeUebergeben(false);
			gescheitert(WIEDER_HINEIN);
			return;
		}
		Mods.wuenscheFuerLauncher(um);
		Fenster.verstecken(mc);
		mc.stop();
	}

	private static final String WIEDER_HINEIN = "Geh einfach wieder hinein";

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

	private static boolean speicherReicht() {
		if (!(ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os)) return false;
		if (System.getProperty("os.name", "").startsWith("Mac")) return os.getTotalMemorySize() >= 15 * GB;
		long frei = os.getFreeMemorySize();
		try {
			for (String z : Files.readAllLines(Path.of("/proc/meminfo"))) {
				if (z.startsWith("MemAvailable:")) frei = Long.parseLong(z.replaceAll("\\D", "")) * 1024;
			}
		} catch (IOException | RuntimeException e) {
		}
		return frei >= Math.min(Runtime.getRuntime().maxMemory(), 2 * GB) + GB;
	}

	private static Path datei(String name) {
		return Mods.arbeitsOrdner().resolve(name);
	}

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
