package de.bambus.launcher;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Vorübergehend: der ganze Ablauf von {@link MinecraftStart} mit dem echten Minecraft Launcher (ohne Konto). */
public final class Probe {
	static int fehler;
	static long t0 = System.currentTimeMillis();

	static void pruefe(String was, boolean ok) {
		System.out.println((System.currentTimeMillis() - t0) / 1000 + " s  " + (ok ? "OK      " : "FEHLER  ") + was);
		if (!ok) fehler++;
	}

	static String lauf(String... b) throws Exception {
		Process p = new ProcessBuilder(b).redirectErrorStream(true).start();
		p.getOutputStream().close();
		return new String(Installer.liesAlles(p.getInputStream()), StandardCharsets.UTF_8);
	}

	static boolean offen() throws Exception { return lauf("tasklist", "/NH", "/FI", "IMAGENAME eq MinecraftLauncher.exe").contains("MinecraftLauncher"); }

	static String lies(Path p) throws Exception { return Files.exists(p) ? new String(Files.readAllBytes(p), StandardCharsets.UTF_8) : "(fehlt)"; }

	static List<String> skript(Path s, String profil, String namen, int sek) throws Exception {
		String a = lauf("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-File", s.toString(), "-Profil", profil, "-Sekunden", "" + sek, "-Namen", namen);
		System.out.println("   Skript: " + a.trim().replace("\r\n", " | "));
		return Arrays.asList(a.trim().split("\\s*\\r?\\n"));
	}

	public static void main(String[] x) throws Exception {
		Path mc = Paths.get(System.getenv("APPDATA"), ".minecraft"), spiel = Files.createTempDirectory("bambus");
		Path s = spiel.resolve("minecraft-start.ps1");
		Files.copy(Probe.class.getResourceAsStream("/minecraft-start.ps1"), s);

		pruefe("Launcher läuft", offen());
		long t = System.currentTimeMillis();
		MinecraftStart.schliesseLauncher();
		System.out.println("   geschlossen nach " + (System.currentTimeMillis() - t) + " ms");
		pruefe("schliesseLauncher: ist zu", !offen());

		Path profile = mc.resolve("launcher_profiles.json"), ui = mc.resolve("launcher_ui_state.json");
		Installer i = new Installer(mc);
		i.launcherProfil(4, null);
		MinecraftStart.zeigeJavaSeite(mc);
		pruefe("Profil geschrieben, schließt beim Spielstart", lies(profile).contains("Bambus Client") && lies(profile).replace(" ", "").contains("\"keepLauncherOpen\":false"));
		pruefe("Java-Seite gewählt", lies(ui).contains("\\\"lastVisitedPage\\\":\\\"java\\\""));

		pruefe("Launcher geöffnet", Installer.starteMinecraftLauncher());
		// ohne Bambus-Profil auf der Seite darf nichts gedrückt werden
		pruefe("falsches Profil: drückt nicht", skript(s, "Bambus Client", "SIGN IN", 30).contains("ZEIT"));
		pruefe("falscher Knopf: drückt nicht", skript(s, "English", "Spielen|Play", 6).contains("ZEIT"));

		Process fenster = new ProcessBuilder("python", "probe/spiel.py", "16").inheritIO().start();   // öffnet nach 16 s ein Fenster wie Minecraft
		List<String> a = skript(s, "English", "Spielen|Sign in", 30);
		pruefe("drückt den Knopf", a.contains("GEDRUECKT"));
		pruefe("meldet das Ende", a.contains("FERTIG"));
		Thread.sleep(6000);
		pruefe("Launcher ist zu, sobald das Spiel da ist", !offen());
		pruefe("das Spiel läuft weiter", fenster.isAlive());
		fenster.destroy();
		String p = lies(profile);
		pruefe("der Launcher hat Profil und Einstellung behalten", p.contains("Bambus Client") && p.replace(" ", "").contains("\"keepLauncherOpen\":false"));
		pruefe("der Launcher hat die Seite behalten", lies(ui).contains("\\\"lastVisitedPage\\\":\\\"java\\\""));
		System.out.println(fehler + " Fehler");
		System.exit(fehler == 0 ? 0 : 1);
	}
}
