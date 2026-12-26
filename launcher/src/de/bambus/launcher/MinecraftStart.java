package de.bambus.launcher;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Startet Minecraft von allein über den offiziellen Minecraft Launcher (Windows): öffnet ihn auf der Java-Seite, drückt
 * dort „Spielen“ und schließt ihn, sobald das Spiel da ist. Den Knopf drückt das Skript minecraft-start.ps1.
 */
final class MinecraftStart {

	private static final String SKRIPT = "minecraft-start.ps1";
	/** Programmnamen des Launchers, klein geschrieben: Installer von minecraft.net und Microsoft Store. */
	private static final String[] PROGRAMME = {"minecraftlauncher.exe", "minecraft.exe"};
	private static final int SCHLIESSEN_MS = 10_000;
	/** Welche Seite der Launcher zuletzt zeigte – steht als Text in einem Text, daher die Schrägstriche. */
	private static final Pattern SEITE = Pattern.compile("(\\\\\"lastVisitedPage\\\\\"\\s*:\\s*\\\\\")[^\\\\\"]*(\\\\\")");

	private MinecraftStart() {}

	static boolean moeglich() {
		return "windows".equals(Installer.betriebssystem());
	}

	/** Schließt einen offenen Minecraft Launcher: Er kennt das neue Profil nicht und würde es beim Beenden überschreiben. */
	static void schliesseLauncher() {
		if (!moeglich()) return;
		try {
			List<String> offen = laufende();
			for (String p : offen) befehl("taskkill", "/IM", p);   // ohne /F: er darf in Ruhe speichern
			long ende = System.currentTimeMillis() + SCHLIESSEN_MS;
			while (!offen.isEmpty() && System.currentTimeMillis() < ende) {
				Thread.sleep(100);
				offen = laufende();
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (IOException e) {
			System.err.println("[Bambus] Minecraft Launcher schließen: " + e);
		}
	}

	/** Lässt den Launcher mit der Seite „Java Edition“ öffnen – nur dort steht der richtige Spielen-Knopf. */
	static void zeigeJavaSeite(Path mcOrdner) {
		try (DirectoryStream<Path> dateien = Files.newDirectoryStream(mcOrdner, "launcher_ui_state*.json")) {
			for (Path datei : dateien) {
				String alt = new String(Files.readAllBytes(datei), StandardCharsets.UTF_8);
				Matcher m = SEITE.matcher(alt);
				if (!m.find()) continue;
				String neu = m.replaceFirst("$1java$2");
				if (!neu.equals(alt)) Installer.schreibeSicher(datei, neu.getBytes(StandardCharsets.UTF_8));
			}
		} catch (IOException e) {
			System.err.println("[Bambus] Seite des Minecraft Launchers: " + e);
		}
	}

	/**
	 * Wartet auf den geöffneten Launcher und drückt „Spielen“; schließen tut ihn das Skript danach allein.
	 * @return was Bambus danach anzeigt; null, wenn der Spieler selbst drücken muss (nicht angemeldet, anderes Aussehen …)
	 */
	static String druecke(Path ordner, String profil, Installer.Fortschritt f) {
		try {
			Path skript = ordner.resolve(SKRIPT);
			try (InputStream in = MinecraftStart.class.getResourceAsStream("/" + SKRIPT)) {
				if (in == null) return null;
				Files.copy(in, skript, StandardCopyOption.REPLACE_EXISTING);
			}
			Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden",
					"-File", skript.toString(), "-Profil", profil).redirectErrorStream(true).start();
			p.getOutputStream().close();
			BufferedReader aus = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
			for (String z; (z = aus.readLine()) != null; ) {
				if (z.equals("GEDRUECKT")) {
					Thread rest = new Thread(() -> verfolge(aus, f), "Bambus-Minecraft-Start");
					rest.setDaemon(true);
					rest.start();
					return "Minecraft startet – viel Spaß!";
				}
				if (z.equals("ZU")) return "Der Minecraft Launcher ist geschlossen.";   // vom Spieler, vielleicht nach eigenem „Spielen“
				if (!z.trim().isEmpty()) System.err.println("[Bambus] Minecraft Launcher: " + z);
			}
		} catch (IOException e) {
			System.err.println("[Bambus] Minecraft Launcher bedienen: " + e);
		}
		return null;
	}

	/** Nach dem Drücken: fragt der Launcher noch etwas, sagt Bambus Bescheid. */
	private static void verfolge(BufferedReader aus, Installer.Fortschritt f) {
		try (BufferedReader r = aus) {
			for (String z; (z = r.readLine()) != null; ) {
				if (z.equals("FRAGE")) f.melde("Bestätige kurz den Hinweis im Minecraft Launcher – mit Haken kommt er nicht wieder.", 100);
				else if (z.equals("FERTIG")) f.melde("Minecraft läuft – viel Spaß!", 100);
			}
		} catch (IOException ignoriert) {
			// nur die Anzeige – das Spiel läuft unabhängig davon
		}
	}

	/** Welche der {@link #PROGRAMME} gerade laufen – mit einer Abfrage für alle, denn jede dauert unter Windows spürbar. */
	private static List<String> laufende() throws IOException, InterruptedException {
		List<String> offen = new ArrayList<>();
		String liste = befehl("tasklist", "/NH", "/FO", "CSV");
		if (liste == null) return offen;
		String klein = liste.toLowerCase(Locale.ROOT);
		for (String p : PROGRAMME) if (klein.contains("\"" + p + "\"")) offen.add(p);
		return offen;
	}

	/** Führt einen kurzen Windows-Befehl aus; null, wenn er hängt. */
	private static String befehl(String... teile) throws IOException, InterruptedException {
		Process p = new ProcessBuilder(teile).redirectErrorStream(true).start();
		p.getOutputStream().close();
		String text = new String(Installer.liesAlles(p.getInputStream()), StandardCharsets.UTF_8);
		return p.waitFor(5, TimeUnit.SECONDS) ? text : null;
	}
}
