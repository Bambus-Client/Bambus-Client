package de.bambus.client.mods;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.fabricmc.loader.api.metadata.ModDependency;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Startschutz: Stürzt Minecraft beim Hochfahren wegen einer Mod ab, schaltet Bambus sie aus und startet das Spiel neu.
 *
 * <p>Greift bei jedem Start, auch direkt aus dem Minecraft Launcher – der Autofix des Bambus Launchers läuft nur bei
 * SPIELEN und kann nicht sehen, dass eine Mod beim Start selbst abstürzt (z. B. für 1.21.1 gebaut, aber auch für 1.21.11
 * eingetragen). Gehandelt wird nur, wenn der Absturzbericht die Mod eindeutig nennt.</p>
 *
 * <p>Läuft vor allen anderen Mods ({@code preLaunch}): hier noch keine Minecraft-Klassen anfassen.</p>
 */
public final class Startschutz implements PreLaunchEntrypoint {

	/** Wie oft Bambus Minecraft schon hintereinander gerettet hat (steht im Startbefehl). */
	static final String RETTUNG = "bambus.rettung";
	private static final int MAX_RETTUNGEN = 5;

	/** Fabric und Mixin nennen im Absturzbericht die Mod, die den Start abgebrochen hat. */
	private static final Pattern[] VERURSACHER = {
			Pattern.compile("Could not execute entrypoint stage '[^']+' due to errors, provided by '([^']+)'"),
			Pattern.compile("Mixin apply for mod (\\S+) failed"),
			Pattern.compile("\\.mixins?\\.json:\\S+ from mod (\\S+)"),
	};

	private static volatile boolean gestartet;

	@Override
	public void onPreLaunch() {
		JavaWechsel.pruefe();
		// Beim Schnell-Neustart passt schon der Neustarter auf
		if (System.getProperty(Neustart.MARKER) != null && System.getProperty(RETTUNG) == null) return;
		Runtime.getRuntime().addShutdownHook(new Thread(Startschutz::beimBeenden, "Bambus Startschutz"));
	}

	/** Das Spiel ist hochgefahren – ab jetzt ist ein Absturz kein Startfehler mehr. */
	static void gestartet() {
		gestartet = true;
	}

	private static void beimBeenden() {
		if (gestartet) return;
		try {
			String id = verursacher();
			Map<Path, String> aus = id == null ? Map.of() : abzuschalten(id);
			if (!aus.isEmpty()) rette(aus);
		} catch (Throwable t) {
			System.err.println("[Bambus] Startschutz: " + t);
		}
	}

	/** Die Mod, die der Absturzbericht dieses Starts nennt – oder null. */
	private static String verursacher() throws IOException {
		long start = ManagementFactory.getRuntimeMXBean().getStartTime();
		Path neuester = null;
		long wann = start;
		Path ordner = FabricLoader.getInstance().getGameDir().resolve("crash-reports");
		if (!Files.isDirectory(ordner)) return null;
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(ordner, "*.txt")) {
			for (Path p : ds) {
				long t = Files.getLastModifiedTime(p).toMillis();
				if (t < wann) continue;
				wann = t;
				neuester = p;
			}
		}
		if (neuester == null) return null;
		String bericht = new String(Files.readAllBytes(neuester), StandardCharsets.UTF_8);
		for (Pattern p : VERURSACHER) {
			Matcher m = p.matcher(bericht);
			if (m.find()) return m.group(1);
		}
		return null;
	}

	/**
	 * Die Datei dieser Mod samt allen Mods, die ohne sie nicht starten könnten: Datei → Name. Leer, wenn Bambus selbst
	 * oder die Fabric API betroffen wäre oder die Mod nicht aus dem Mods-Ordner kommt.
	 */
	private static Map<Path, String> abzuschalten(String id) {
		FabricLoader fabric = FabricLoader.getInstance();
		Map<Path, String> aus = new LinkedHashMap<>();
		ModContainer schuld = fabric.getModContainer(id).orElse(null);
		if (schuld == null || !merke(aus, schuld)) return Map.of();
		boolean neu = true;
		while (neu) {
			neu = false;
			Set<String> bleibt = new HashSet<>();
			for (ModContainer m : fabric.getAllMods()) {
				if (aus.containsKey(Mods.wurzelDatei(m))) continue;
				bleibt.add(m.getMetadata().getId());
				bleibt.addAll(m.getMetadata().getProvides());
			}
			for (ModContainer m : fabric.getAllMods()) {
				if (aus.containsKey(Mods.wurzelDatei(m))) continue;
				for (ModDependency d : m.getMetadata().getDependencies()) {
					if (d.getKind() != ModDependency.Kind.DEPENDS || bleibt.contains(d.getModId())) continue;
					if (!merke(aus, m)) return Map.of();
					neu = true;
					break;
				}
			}
		}
		return aus;
	}

	private static boolean merke(Map<Path, String> aus, ModContainer mod) {
		Path datei = Mods.wurzelDatei(mod);
		if (datei == null || !Mods.ordner().normalize().equals(datei.getParent())) return false;
		String name = mod.getMetadata().getName();
		for (ModContainer m : FabricLoader.getInstance().getAllMods()) {
			if (!datei.equals(Mods.wurzelDatei(m))) continue;
			String id = m.getMetadata().getId();
			if (id.equals("bambus") || id.equals("fabric-api")) return false;
			if (m.getContainingMod().isEmpty()) name = m.getMetadata().getName();   // die Mod, die der Spieler kennt
		}
		aus.put(datei, name);
		return true;
	}

	/** Ausschalten, sobald Minecraft weg ist, und – wenn der Launcher es zulässt – gleich neu starten. */
	private static void rette(Map<Path, String> aus) throws IOException {
		List<String[]> um = new ArrayList<>();
		aus.forEach((datei, name) -> um.add(new String[]{datei.toString(), datei + ".disabled", name}));
		Path notiz = Mods.arbeitsOrdner().resolve("zurueckgesetzt.txt");
		int nr = Integer.getInteger(RETTUNG, 0) + 1;
		Set<String> zeilen = new LinkedHashSet<>();
		if (nr > 1 && Files.isRegularFile(notiz)) zeilen.addAll(Files.readAllLines(notiz));   // mehrere Mods nacheinander
		for (String name : aus.values()) zeilen.add("+" + name);

		Mods.wuenscheFuerLauncher(um);
		boolean neuStarten = nr <= MAX_RETTUNGEN && Neustart.warumNicht() == null;
		Neustart.starteHelfer(neuStarten ? "rettung" : "anwenden", neuStarten ? Neustart.befehlNachRettung(nr) : List.of(), um, List.of());
		Files.write(notiz, zeilen, StandardCharsets.UTF_8);
		System.err.println("[Bambus] Startschutz: " + String.join(", ", aus.values()) + " stürzt beim Start ab und wird ausgeschaltet"
				+ (neuStarten ? " – Minecraft startet neu" : ""));
	}
}
