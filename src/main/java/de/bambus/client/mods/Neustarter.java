package de.bambus.client.mods;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Kleiner Helfer-Prozess für den Schnell-Neustart (läuft ohne Minecraft, nur mit dem JDK).
 *
 * <p>Ablauf: Plan über die Standardeingabe lesen → warten, bis das alte Minecraft beendet ist →
 * Mods umbenennen (unter Windows erst jetzt möglich, vorher sind die Dateien gesperrt) → im Modus
 * „neustart“ Minecraft mit demselben Befehl wieder starten. Bis das neue Spiel meldet, dass es läuft
 * (Markierungsdatei), passt der Helfer auf: Stürzt es vorher ab, nimmt er die Änderungen zurück,
 * schreibt eine Notiz für den Client und startet einmal ohne die neuen Mods.</p>
 *
 * <p>Im Modus „hintergrund“ startet das neue Minecraft sofort und unsichtbar neben dem alten ({@link Hintergrund}).
 * Erst wenn das alte übergeben und sich beendet hat, geht es wie oben weiter: umbenennen und aufpassen.</p>
 *
 * <p>Der Plan kommt über die Standardeingabe, nicht über eine Datei: der Startbefehl enthält die
 * Anmeldedaten von Minecraft, die sollen nicht auf der Festplatte landen.</p>
 *
 * <p>Plan-Zeilen (Tab-getrennt): {@code pid}, {@code modus} (neustart|hintergrund|rettung|anwenden), {@code ordner},
 * {@code marker}, {@code notiz}, {@code ausgabe}, {@code neu <datei> <name>}, {@code um <von> <nach> <name>},
 * {@code arg <wert>} …, zum Schluss {@code ende}.</p>
 */
public final class Neustarter {

	private Neustarter() {}

	private static final long WARTEN_MAX_MS = TimeUnit.MINUTES.toMillis(3);
	private static final long AUFPASSEN_MS = TimeUnit.MINUTES.toMillis(8);

	public static void main(String[] args) throws Exception {
		long pid = -1;
		String modus = "anwenden";
		Path ordner = null, marker = null, notiz = null, ausgabe = null;
		List<String[]> neu = new ArrayList<>(), um = new ArrayList<>();
		List<String> befehl = new ArrayList<>();

		BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
		String zeile;
		boolean vollstaendig = false;
		while ((zeile = in.readLine()) != null) {
			if (zeile.equals("ende")) {
				vollstaendig = true;
				break;
			}
			String[] t = zeile.split("\t", -1);
			switch (t[0]) {
				case "pid" -> pid = Long.parseLong(t[1]);
				case "modus" -> modus = t[1];
				case "ordner" -> ordner = Paths.get(t[1]);
				case "marker" -> marker = Paths.get(t[1]);
				case "notiz" -> notiz = Paths.get(t[1]);
				case "ausgabe" -> ausgabe = Paths.get(t[1]);
				case "neu" -> neu.add(new String[]{t[1], t[2]});
				case "um" -> um.add(new String[]{t[1], t[2], t[3]});
				case "arg" -> befehl.add(t[1]);
				default -> log("Unbekannte Zeile: " + t[0]);
			}
		}
		if (!vollstaendig || pid <= 0) {
			log("Plan unvollständig – nichts zu tun.");
			return;
		}
		log("Plan: " + modus + ", " + neu.size() + " neu, " + um.size() + " umbenennen, warte auf " + pid);

		Process spiel = null;
		if ("hintergrund".equals(modus)) {
			spiel = starte(befehl, ordner, ausgabe);
			try {
				if (!uebergabe(pid, spiel, marker.getParent())) return;
			} catch (Exception e) {
				spiel.destroyForcibly();
				throw e;
			}
			// Stürzt es ab jetzt ab, startet ein ganz normales Minecraft ohne die Änderungen
			befehl.removeIf(a -> a.startsWith("-Dbambus.hintergrund=") || a.startsWith("-Dfabric.debug.disableModIds="));
		} else if (!warte(pid)) {
			log("Minecraft hat sich nicht beendet – breche ab, damit nichts doppelt läuft.");
			return;
		}
		Thread.sleep(800);   // Windows gibt Dateisperren manchmal erst kurz nach dem Prozessende frei

		for (String[] u : um) verschiebe(Paths.get(u[0]), Paths.get(u[1]));
		if (befehl.isEmpty()) return;
		if ("rettung".equals(modus)) {   // ab hier passt der Startschutz im Spiel selbst auf
			starte(befehl, ordner, ausgabe);
			return;
		}

		if (spiel == null) {
			if (marker != null) Files.deleteIfExists(marker);
			spiel = starte(befehl, ordner, ausgabe);
		}
		boolean zurueckgesetzt = false;
		long frist = System.currentTimeMillis() + AUFPASSEN_MS;
		while (System.currentTimeMillis() < frist) {
			if (marker != null && Files.exists(marker)) {
				log("Minecraft läuft.");
				return;
			}
			if (!spiel.isAlive()) {
				int code = spiel.exitValue();
				log("Minecraft beendet mit Code " + code);
				if (code == 0 || zurueckgesetzt || (neu.isEmpty() && um.isEmpty())) return;
				// Absturz beim Start: Änderungen zurücknehmen und einmal ohne sie starten
				List<String> namen = new ArrayList<>();
				for (String[] n : neu) {
					Path p = Paths.get(n[0]);
					if (Files.exists(p) && verschiebe(p, p.resolveSibling(p.getFileName() + ".disabled"))) namen.add("+" + n[1]);
				}
				for (int i = um.size() - 1; i >= 0; i--) {
					String[] u = um.get(i);
					if (verschiebe(Paths.get(u[1]), Paths.get(u[0]))) namen.add("-" + u[2]);
				}
				if (notiz != null) {
					Files.createDirectories(notiz.getParent());
					Files.write(notiz, String.join("\n", namen).getBytes(StandardCharsets.UTF_8));
				}
				zurueckgesetzt = true;
				spiel = starte(befehl, ordner, ausgabe);
				frist = System.currentTimeMillis() + AUFPASSEN_MS;
			}
			Thread.sleep(500);
		}
		log("Aufpassen beendet.");
	}

	/**
	 * Wartet, bis das alte Minecraft an das unsichtbar geladene übergeben und sich beendet hat. false = es kam nicht
	 * dazu; das neue Spiel ist dann beendet und an den Mods ist nichts geändert. Das alte Spiel merkt es daran, dass
	 * sich dieser Helfer beendet.
	 */
	private static boolean uebergabe(long alt, Process neu, Path arbeit) throws Exception {
		Files.write(arbeit.resolve("hintergrund.pid"), String.valueOf(neu.pid()).getBytes(StandardCharsets.UTF_8));
		Path wechsel = arbeit.resolve("hintergrund.wechsel"), abbruch = arbeit.resolve("hintergrund.abbruch"), geladen = arbeit.resolve("hintergrund.geladen");
		long frist = System.currentTimeMillis() + AUFPASSEN_MS;
		while (!Files.exists(wechsel)) {
			boolean altWeg = !ProcessHandle.of(alt).map(ProcessHandle::isAlive).orElse(false);
			boolean haengt = System.currentTimeMillis() > frist && !Files.exists(geladen);
			if (Files.exists(abbruch) || altWeg && !Files.exists(wechsel)) {
				log("Kein Wechsel – das neue Minecraft wird nicht gebraucht.");
				neu.destroyForcibly();
				return false;
			}
			if (haengt || !neu.isAlive()) {
				log(haengt ? "Das neue Minecraft wird nicht fertig." : "Das neue Minecraft ist beim Laden abgestürzt, Code " + neu.exitValue());
				neu.destroyForcibly();
				return false;
			}
			Thread.sleep(200);
		}
		log("Wechsel zum neuen Minecraft.");
		return warte(alt);
	}

	private static boolean warte(long pid) {
		Optional<ProcessHandle> h = ProcessHandle.of(pid);
		if (h.isEmpty()) return true;
		try {
			h.get().onExit().get(WARTEN_MAX_MS, TimeUnit.MILLISECONDS);
			return true;
		} catch (Exception e) {
			return !h.get().isAlive();
		}
	}

	/** Umbenennen mit Wiederholungen (gesperrte Dateien unter Windows). */
	private static boolean verschiebe(Path von, Path nach) {
		for (int i = 0; i < 40; i++) {
			try {
				if (!Files.exists(von)) {
					log("Fehlt: " + von);
					return false;
				}
				if (nach.getParent() != null) Files.createDirectories(nach.getParent());
				Files.move(von, nach, StandardCopyOption.REPLACE_EXISTING);
				log("Umbenannt: " + von.getFileName() + " → " + nach.getFileName());
				return true;
			} catch (IOException e) {
				if (i == 39) log("Konnte nicht umbenennen: " + von + " (" + e + ")");
				try {
					Thread.sleep(250);
				} catch (InterruptedException ie) {
					return false;
				}
			}
		}
		return false;
	}

	private static Process starte(List<String> befehl, Path ordner, Path ausgabe) throws IOException {
		ProcessBuilder pb = new ProcessBuilder(befehl);
		if (ordner != null) pb.directory(ordner.toFile());
		pb.redirectErrorStream(true);
		if (ausgabe != null) {
			Files.createDirectories(ausgabe.getParent());
			pb.redirectOutput(ausgabe.toFile());
		} else {
			pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
		}
		pb.redirectInput(ProcessBuilder.Redirect.PIPE);
		Process p = pb.start();
		p.getOutputStream().close();
		log("Minecraft gestartet (pid " + p.pid() + ")");
		return p;
	}

	private static void log(String text) {
		System.out.println("[" + LocalTime.now().withNano(0) + "] " + text);
	}
}
