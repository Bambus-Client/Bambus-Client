package de.bambus.client.mods;

import de.bambus.client.Hinweise;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.lang.management.ManagementFactory;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

public final class Neustart {

	private Neustart() {}

	private static final String KNOT = "net.fabricmc.loader.impl.launch.knot.KnotClient";
	private static final String ENTWICKLUNG = "net.fabricmc.devlaunchinjector.Main";
	static final String MARKER = "bambus.neustart.marker";
	private static final String MIT_ZIEL = "bambus.neustart.ziel";
	private static final Set<String> QUICK_PLAY = Set.of("--quickPlayPath", "--quickPlaySingleplayer",
			"--quickPlayMultiplayer", "--quickPlayRealms");

	private static boolean bereitGemeldet;
	private static int inWeltTicks;
	private static long ohneLadebildSeit;
	private static String zurueckgenommen;

	public static String zurueckgenommen() {
		return zurueckgenommen;
	}

	public static void vergiss() {
		zurueckgenommen = null;
	}

	public static String warumNicht() {
		String haupt = hauptKlasse();
		if (!KNOT.equals(haupt) && !ENTWICKLUNG.equals(haupt)) return "Dein Launcher erlaubt keinen Schnell-Neustart";
		if (javaProgramm() == null) return "Java-Programm nicht gefunden";
		return null;
	}

	public static String ziel(Minecraft mc) {
		IntegratedServer s = mc.getSingleplayerServer();
		if (s != null) return "Welt „" + s.getWorldData().getLevelName() + "“";
		ServerData d = mc.getCurrentServer();
		if (d != null && !d.isRealm() && mc.getConnection() != null) return d.ip;
		return null;
	}

	static String[] zielTeile(Minecraft mc) {
		IntegratedServer s = mc.getSingleplayerServer();
		ServerData server = mc.getCurrentServer();
		if (s != null) {
			Path welt = s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
			if (welt != null) return new String[]{"welt", welt.toString()};
		} else if (server != null && !server.isRealm() && mc.getConnection() != null) {
			return new String[]{"server", server.ip};
		}
		return new String[]{"", ""};
	}

	public static String jetzt(Minecraft mc) {
		String grund = warumNicht();
		if (grund != null) return grund;
		Hintergrund.abbrechen();
		String[] ziel = zielTeile(mc);
		List<String> quickPlay = ziel[1].isEmpty() ? List.of() : List.of(ziel[0].equals("server") ? "--quickPlayMultiplayer" : "--quickPlaySingleplayer", ziel[1]);
		try {
			List<String[]> um = Mods.umbenennungen();
			List<String[]> neu = Mods.neueDateien();
			List<String> befehl = befehl(quickPlay);
			merkeAenderungen(um, neu);
			Mods.wuenscheFuerLauncher(um);
			starteHelfer("neustart", befehl, um, neu);
			Mods.setzeUebergeben(true);
		} catch (IOException e) {
			return "Neustart nicht möglich: " + e.getMessage();
		}
		mc.stop();
		return null;
	}

	public static void beimBeenden() {
		Hintergrund.abbrechen();
		if (Mods.uebergeben() || !Mods.offeneUmbenennungen()) return;
		try {
			List<String[]> um = Mods.umbenennungen();
			Mods.wuenscheFuerLauncher(um);
			starteHelfer("anwenden", List.of(), um, List.of());
			Mods.setzeUebergeben(true);
		} catch (IOException e) {
			System.err.println("[Bambus] Mods konnten nicht abgeschaltet werden: " + e);
		}
	}

	public static void tick(Minecraft mc) {
		if (bereitGemeldet || Hintergrund.versteckt()) return;
		if (mc.getOverlay() != null) {
			ohneLadebildSeit = 0;
			return;
		}
		if (ohneLadebildSeit == 0) ohneLadebildSeit = System.currentTimeMillis();
		inWeltTicks = mc.player != null && mc.level != null ? inWeltTicks + 1 : 0;
		boolean bereit = System.getProperty(MIT_ZIEL) == null && !Hintergrund.mitZiel() ? mc.screen != null || inWeltTicks > 0
				: inWeltTicks >= 40 || System.currentTimeMillis() - ohneLadebildSeit > 60_000;
		if (!bereit) return;
		bereitGemeldet = true;
		Startschutz.gestartet();
		String marker = System.getProperty(MARKER);
		try {
			if (marker != null) Files.writeString(Path.of(marker), "bereit");
		} catch (IOException ignoriert) {
		}
		Path arbeit = Mods.arbeitsOrdner();
		Path notiz = arbeit.resolve("zurueckgesetzt.txt"), erfolg = arbeit.resolve("geaendert.txt");
		try {
			if (Files.isRegularFile(notiz)) {
				List<String> namen = new ArrayList<>(), geholt = new ArrayList<>();
				for (String z : Files.readAllLines(notiz)) {
					if (z.startsWith("+")) namen.add(z.substring(1));
					else if (z.startsWith("!")) geholt.add(z.substring(1));
				}
				if (!geholt.isEmpty()) Hinweise.zeige("mods", "Fehlende Mod installiert", String.join(", ", geholt), 0xFF4ADE80);
				if (!namen.isEmpty() || geholt.isEmpty()) {
					zurueckgenommen = namen.isEmpty() ? "Minecraft ist beim Start abgestürzt – Änderungen zurückgenommen"
							: "Absturz beim Start – wieder aus: " + String.join(", ", namen);
					Hinweise.zeige("mods", namen.isEmpty() ? "Mods zurückgesetzt" : "Absturz – jetzt aus:",
							namen.isEmpty() ? "Minecraft ist beim Start abgestürzt" : String.join(", ", namen), 0xFFFF5A6E);
				}
			} else if (Files.isRegularFile(erfolg) && marker != null) {
				List<String> zeilen = Files.readAllLines(erfolg);
				Hinweise.zeige("mods", "Mods übernommen", zeilen.size() == 1 ? zeilen.get(0) : zeilen.size() + " Änderungen", 0xFF4ADE80);
			}
			Files.deleteIfExists(notiz);
			Files.deleteIfExists(erfolg);
		} catch (IOException ignoriert) {
		}
	}

	private static String hauptKlasse() {
		String c = System.getProperty("sun.java.command", "").trim();
		int i = c.indexOf(' ');
		return i < 0 ? c : c.substring(0, i);
	}

	static List<String> befehlNachRettung(int nr) throws IOException {
		List<String> b = befehl(List.of());
		b.add(1, "-D" + Startschutz.RETTUNG + "=" + nr);
		return b;
	}

	static List<String> befehlMitBambusJava() throws IOException {
		List<String> start = Arrays.asList(FabricLoader.getInstance().getLaunchArguments(false));
		List<String> quickPlay = new ArrayList<>();
		for (int i = 0; i + 1 < start.size(); i++) {
			if (QUICK_PLAY.contains(start.get(i)) && !start.get(i + 1).startsWith("--")) quickPlay.addAll(start.subList(i, i + 2));
		}
		List<String> b = befehl(quickPlay);
		b.removeIf(a -> a.startsWith("-D" + MARKER + "=") || a.startsWith("-D" + MIT_ZIEL + "="));
		return b;
	}

	static List<String> befehl(List<String> quickPlay) throws IOException {
		Path arbeit = Mods.arbeitsOrdner();
		Files.createDirectories(arbeit);
		List<String> b = new ArrayList<>();
		Path bambusJava = MixinLive.bambusJava();
		b.add(bambusJava != null ? bambusJava.toString() : javaProgramm());

		List<String> jvm = new ArrayList<>(ManagementFactory.getRuntimeMXBean().getInputArguments());
		if (bambusJava != null) for (String s : MixinLive.SCHALTER) if (!jvm.contains(s)) jvm.add(s);
		jvm.removeIf(a -> a.startsWith("-D" + MARKER + "=") || a.startsWith("-D" + MIT_ZIEL + "=") || a.startsWith("-D" + Startschutz.RETTUNG + "=")
				|| System.getProperty(Hintergrund.KENNUNG) != null && (a.startsWith("-D" + Hintergrund.KENNUNG + "=") || a.startsWith("-D" + Hintergrund.OHNE_MODS + "=")) || a.startsWith("-Djava.awt.headless="));
		jvm.add("-Djava.awt.headless=true");
		nativesSichern(jvm, arbeit);
		b.addAll(jvm);
		b.add("-D" + MARKER + "=" + arbeit.resolve("bereit.txt"));
		if (!quickPlay.isEmpty()) b.add("-D" + MIT_ZIEL + "=1");

		String klassenpfad = System.getProperty("java.class.path", "");
		if (klassenpfad.length() > 6000) {
			Path datei = arbeit.resolve("klassenpfad.txt");
			schreibeArgumente(datei, "-cp \"" + klassenpfad.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
			b.add("@" + datei);
		} else {
			b.add("-cp");
			b.add(klassenpfad);
		}

		String haupt = hauptKlasse();
		b.add(haupt);
		List<String> spiel = new ArrayList<>();
		if (ENTWICKLUNG.equals(haupt)) {
			String c = System.getProperty("sun.java.command", "").trim();
			for (String t : c.substring(haupt.length()).trim().split(" +")) if (!t.isEmpty()) spiel.add(t);
		} else {
			spiel.addAll(Arrays.asList(FabricLoader.getInstance().getLaunchArguments(false)));
		}
		for (int i = 0; i < spiel.size(); i++) {
			String a = spiel.get(i);
			if (QUICK_PLAY.contains(a)) {
				spiel.remove(i);
				if (i < spiel.size() && !spiel.get(i).startsWith("--")) spiel.remove(i);
				i--;
			} else if (a.equals("--versionType") && i + 1 < spiel.size()) {
				String v = spiel.get(i + 1);
				spiel.set(i + 1, v.equals("Fabric") ? "release" : v.endsWith("/Fabric") ? v.substring(0, v.length() - 7) : v);
			}
		}
		b.addAll(spiel);
		b.addAll(quickPlay);
		return b;
	}

	private static void schreibeArgumente(Path datei, String text) throws IOException {
		Charset system;
		try {
			system = Charset.forName(System.getProperty("sun.jnu.encoding", System.getProperty("native.encoding", "UTF-8")));
		} catch (IllegalArgumentException unbekannt) {
			system = Charset.defaultCharset();
		}
		if (!system.newEncoder().canEncode(text)) throw new IOException("Ungewöhnliches Zeichen im Ordnernamen");
		Files.write(datei, text.getBytes(system));
	}

	private static void nativesSichern(List<String> jvm, Path arbeit) {
		String alt = null;
		for (String a : jvm) if (a.startsWith("-Djava.library.path=")) alt = a.substring("-Djava.library.path=".length());
		if (alt == null || alt.isBlank() || alt.contains(File.pathSeparator)) return;
		Path quelle = Path.of(alt).toAbsolutePath().normalize();
		Path ziel = arbeit.resolve("natives");
		if (quelle.startsWith(arbeit) || !Files.isDirectory(quelle)) return;
		try (Stream<Path> alle = Files.walk(quelle)) {
			for (Path p : (Iterable<Path>) alle::iterator) {
				Path z = ziel.resolve(quelle.relativize(p).toString());
				if (Files.isDirectory(p)) Files.createDirectories(z);
				else Files.copy(p, z, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException e) {
			return;
		}
		String vorher = alt;
		jvm.replaceAll(a -> a.contains(vorher) ? a.replace(vorher, ziel.toString()) : a);
	}

	private static String javaProgramm() {
		String p = ProcessHandle.current().info().command().orElse(null);
		if (p != null && Files.isRegularFile(Path.of(p))) return p;
		Path bin = Path.of(System.getProperty("java.home"), "bin");
		for (String n : new String[]{"javaw.exe", "java.exe", "java"}) {
			if (Files.isRegularFile(bin.resolve(n))) return bin.resolve(n).toString();
		}
		return null;
	}

	static void merkeAenderungen(List<String[]> um, List<String[]> neu) throws IOException {
		List<String> zeilen = new ArrayList<>();
		for (String[] n : neu) zeilen.add(n[1] + " ist an");
		for (String[] u : um) zeilen.add(u[2] + " ist aus");
		Files.write(Mods.arbeitsOrdner().resolve("geaendert.txt"), zeilen, StandardCharsets.UTF_8);
	}

	static Process starteHelfer(String modus, List<String> befehl, List<String[]> um, List<String[]> neu) throws IOException {
		Path arbeit = Mods.arbeitsOrdner();
		Path klassen = arbeit.resolve("helfer");
		Path klasse = klassen.resolve("de/bambus/client/mods/Neustarter.class");
		Files.createDirectories(klasse.getParent());
		try (InputStream in = Neustarter.class.getResourceAsStream("Neustarter.class")) {
			if (in == null) throw new IOException("Neustarter fehlt");
			Files.write(klasse, in.readAllBytes());
		}
		Files.deleteIfExists(arbeit.resolve("zurueckgesetzt.txt"));
		Files.deleteIfExists(arbeit.resolve("bereit.txt"));

		StringBuilder plan = new StringBuilder();
		zeile(plan, "pid", String.valueOf(ProcessHandle.current().pid()));
		zeile(plan, "modus", modus);
		zeile(plan, "ordner", Path.of("").toAbsolutePath().toString());
		zeile(plan, "marker", arbeit.resolve("bereit.txt").toString());
		zeile(plan, "notiz", arbeit.resolve("zurueckgesetzt.txt").toString());
		zeile(plan, "ausgabe", arbeit.resolve("spiel-ausgabe.txt").toString());
		for (String[] n : neu) zeile(plan, "neu", n[0], n[1]);
		for (String[] u : um) zeile(plan, "um", u[0], u[1], u[2]);
		for (String a : befehl) zeile(plan, "arg", a);
		plan.append("ende\n");

		ProcessBuilder pb = new ProcessBuilder(javaProgramm(), "-Xmx48m", "-cp", klassen.toString(), Neustarter.class.getName());
		pb.redirectErrorStream(true);
		pb.redirectOutput(arbeit.resolve("helfer.log").toFile());
		Process p = pb.start();
		try (Writer w = new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8)) {
			w.write(plan.toString());
		}
		return p;
	}

	private static void zeile(StringBuilder plan, String... teile) throws IOException {
		for (String t : teile) {
			if (t.indexOf('\n') >= 0 || t.indexOf('\r') >= 0 || t.indexOf('\t') >= 0) throw new IOException("Ungewöhnliches Zeichen im Startbefehl");
		}
		plan.append(String.join("\t", teile)).append('\n');
	}
}
