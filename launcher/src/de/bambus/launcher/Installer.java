package de.bambus.launcher;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Richtet den Bambus Client im offiziellen Minecraft Launcher ein:
 * Fabric, Fabric API, Bambus-Mod und ein eigenes Profil mit eigenem Spielordner.
 */
final class Installer {

	/** Version, für die die Bambus-Mod gebaut ist – nur hier gibt es den Client selbst. */
	static final String MC_VERSION = "1.21.11";
	/** Minecraft-Versionen, die man im Launcher wählen kann (älteste zuerst). */
	static final String[] VERSIONEN = {"1.21.11", "26.1", "26.1.1", "26.1.2", "26.2", "26.3"};
	/** Fabric-Loader, der verwendet wird, wenn Fabric gerade nichts Neueres meldet. */
	static final String LOADER_VERSION = "0.18.1";
	static final String PROFIL_ID = "bambus-client";
	static final String PROFIL_NAME = "Bambus Client";
	static final String MOD_DATEI = "bambus-client.jar";
	/** Profile des Minecraft Launchers (normale Ausgabe und Microsoft Store). */
	private static final String[] PROFIL_DATEIEN = {"launcher_profiles.json", "launcher_profiles_microsoft_store.json"};

	/**
	 * Hauptversion, für die eine Bambus-Mod gebaut wird: Zwischenversionen teilen sich eine
	 * (26.1, 26.1.1 und 26.1.2 → 26.1). Ältere Versionen wie 1.21.11 bleiben, wie sie sind.
	 */
	static String modLinie(String v) {
		String[] t = v.split("\\.");
		boolean neu = t.length >= 2 && t[0].matches("\\d+") && Integer.parseInt(t[0]) >= 26;
		return neu ? t[0] + "." + t[1] : v;
	}

	/** Läuft der Bambus Client auf dieser Minecraft-Version? (1.21.11 ist eingebaut, die anderen lädt {@link Updater#holeMod}.) */
	static boolean bambusFuer(String v) {
		return kenntVersion(v);
	}

	/** Gibt es diese Minecraft-Version im Launcher? */
	static boolean kenntVersion(String v) {
		for (String k : VERSIONEN) if (k.equals(v)) return true;
		return false;
	}
	static final String USER_AGENT = "BambusLauncher/" + BambusLauncher.VERSION;

	interface Fortschritt {
		void melde(String text, int prozent);
	}

	final Path mcOrdner;
	/** Bambus-Zuhause: Einstellungen, Kosmetik, Zwischenspeicher – für alle Versionen dasselbe. */
	final Path spielOrdner;
	/** Spielordner der gewählten Version (bei 1.21.11 ist das der Bambus-Ordner selbst). */
	Path startOrdner;
	/** Mods-Ordner der gewählten Version. */
	Path modsOrdner;
	private String version = MC_VERSION;
	private String loader = LOADER_VERSION;
	/** Ist {@link #loader} schon der, mit dem gestartet wird (und nicht nur der eingebaute Ersatzwert)? */
	private boolean loaderBekannt;
	/** Mods-Verwaltung (FPS-Boost, Mod Menu, Modrinth-Mods) – wird vom Launcher gesetzt. */
	ModVerwaltung mods;
	/** Hinweise vom letzten Einrichten (z. B. Mod gibt es noch nicht für diese Version). */
	List<String> letzteHinweise = new ArrayList<>();

	Installer(Path mcOrdner) {
		this.mcOrdner = mcOrdner;
		this.spielOrdner = mcOrdner.resolve("bambus-client");
		nutzeVersion(MC_VERSION);
	}

	// ------------------------------------------------------- gewählte Version

	/** Spielordner einer Minecraft-Version (mit eigenen Mods und Welten). */
	Path startOrdner(String version) {
		return MC_VERSION.equals(version) ? spielOrdner : spielOrdner.resolve("versionen").resolve(version);
	}

	/**
	 * Stellt den Installer auf eine Minecraft-Version ein. Jede Version bekommt einen eigenen
	 * Spielordner mit eigenen Mods und eigenen Welten – sonst würde eine neuere Version alte
	 * Welten umbauen, und sie wären in der alten Version nicht mehr zu öffnen.
	 */
	void nutzeVersion(String v) {
		String neu = kenntVersion(v) ? v : MC_VERSION;
		if (loaderBekannt && neu.equals(version)) return;   // schon eingestellt, der Loader muss nicht noch einmal gesucht werden
		version = neu;
		loader = LOADER_VERSION;
		loaderBekannt = false;
		startOrdner = startOrdner(version);
		modsOrdner = startOrdner.resolve("mods");
	}

	String version() {
		return version;
	}

	String loader() {
		return loader;
	}

	/** Läuft die Bambus-Mod auf der gewählten Version? */
	boolean bambusPasst() {
		return bambusFuer(version);
	}

	String versionId() {
		return "fabric-loader-" + loader + "-" + version;
	}

	String profilId() {
		return MC_VERSION.equals(version) ? PROFIL_ID : PROFIL_ID + "-" + version;
	}

	String profilName() {
		return MC_VERSION.equals(version) ? PROFIL_NAME : PROFIL_NAME + " " + version;
	}

	/**
	 * Neuester stabiler Fabric-Loader für diese Minecraft-Version. Klappt die Abfrage nicht, der neueste, der schon
	 * eingerichtet ist, sonst {@link #LOADER_VERSION}. Lädt aus dem Netz – nur im Hintergrund aufrufen.
	 */
	void sucheLoader() {
		if (loaderBekannt) return;
		try {
			List<Object> liste = Json.liste(Json.parse(new String(
					lade("https://meta.fabricmc.net/v2/versions/loader/" + version), StandardCharsets.UTF_8)));
			if (liste == null) return;
			for (Object o : liste) {
				Map<String, Object> eintrag = Json.objekt(o);
				Map<String, Object> l = eintrag == null ? null : Json.objekt(eintrag.get("loader"));
				if (l == null) continue;
				String nr = l.get("version") instanceof String ? (String) l.get("version") : null;
				if (nr != null && Boolean.TRUE.equals(l.get("stable"))) {
					loader = nr;
					loaderBekannt = true;
					return;
				}
			}
		} catch (Exception ignoriert) {
			// kein Netz oder unerwartete Antwort – dann mit dem weiter, was schon da ist
		}
		String anfang = "fabric-loader-", ende = "-" + version;
		try (DirectoryStream<Path> ordner = Files.newDirectoryStream(mcOrdner.resolve("versions"), anfang + "*" + ende)) {
			for (Path p : ordner) {
				String n = p.getFileName().toString();
				String nr = n.substring(anfang.length(), n.length() - ende.length());
				if (nr.matches("[0-9.]+") && gueltigesJson(p.resolve(n + ".json"))
						&& ModPruefung.Versionen.vergleiche(nr, loader) > 0) loader = nr;
			}
		} catch (IOException ignoriert) {
			// noch nichts eingerichtet
		}
	}

	/**
	 * Stellt das vorhandene Bambus-Profil im Minecraft Launcher auf den aktuellen Fabric Loader um. Sonst liefe es nach
	 * „MODS PRÜFEN“ noch mit dem alten, zu dem die gerade geprüften Mods vielleicht nicht passen.
	 */
	void frischeProfilAuf() throws IOException {
		for (String name : PROFIL_DATEIEN) {
			Path datei = mcOrdner.resolve(name);
			if (!gueltigesJson(datei)) continue;
			Map<String, Object> wurzel = Json.objekt(Json.parse(new String(Files.readAllBytes(datei), StandardCharsets.UTF_8)));
			Map<String, Object> profile = Json.objekt(wurzel.get("profiles"));
			Map<String, Object> profil = profile == null ? null : Json.objekt(profile.get(profilId()));
			if (profil == null || versionId().equals(profil.get("lastVersionId"))) continue;
			fabricProfil();
			profil.put("lastVersionId", versionId());
			schreibeSicher(datei, Json.write(wurzel).getBytes(StandardCharsets.UTF_8));
		}
	}

	// ------------------------------------------------------------ Ordner finden

	static String betriebssystem() {
		String test = System.getProperty("bambus.os");
		if (test != null) {
			return test;
		}
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		if (os.contains("win")) return "windows";
		if (os.contains("mac")) return "mac";
		return "linux";
	}

	static Path findeMinecraftOrdner() {
		String test = System.getProperty("bambus.mcdir");
		if (test != null) {
			return Paths.get(test);
		}
		String home = System.getProperty("user.home");
		switch (betriebssystem()) {
			case "windows": {
				String appdata = System.getenv("APPDATA");
				return Paths.get(appdata != null ? appdata : home, ".minecraft");
			}
			case "mac":
				return Paths.get(home, "Library", "Application Support", "minecraft");
			default:
				return Paths.get(home, ".minecraft");
		}
	}

	// ----------------------------------------------------------- Bambus-Mod

	/** Ist die Mod im Launcher eingebaut (nach „gradlew build“)? */
	static boolean modEingebaut() {
		return Installer.class.getResource("/" + MOD_DATEI) != null;
	}

	/** Sucht eine bambus-client-*.jar im selben Ordner wie der Launcher. */
	static Path modNebenLauncher() {
		try {
			Path launcher = Updater.startProgramm();   // auch wenn gerade eine geladene neuere Version läuft
			if (launcher == null) {
				return null;
			}
			Path ordner = Files.isDirectory(launcher) ? launcher : launcher.getParent();
			if (ordner == null) {
				return null;
			}
			try (DirectoryStream<Path> dateien = Files.newDirectoryStream(ordner, "bambus-client*.jar")) {
				for (Path p : dateien) {
					String n = p.getFileName().toString();
					if (!n.contains("sources") && !n.contains("-dev")) {
						return p;
					}
				}
			}
		} catch (Exception ignoriert) {
			// kein Problem – dann eben nicht
		}
		return null;
	}

	boolean modSchonInstalliert() {
		return Files.isRegularFile(modsOrdner.resolve(MOD_DATEI));
	}

	/** Braucht der Launcher noch eine Mod-Datei vom Nutzer? */
	boolean brauchtModDatei() {
		if (mods != null && !MC_VERSION.equals(mods.versionDesProfils(mods.aktivesProfil()))) {
			return false;   // dieses Profil spielt eine andere Minecraft-Version, ganz ohne Bambus-Mod
		}
		return !modEingebaut() && modNebenLauncher() == null && !modSchonInstalliert();
	}

	// ---------------------------------------------------------- Installation

	void installiere(int ramGb, Path modVomNutzer, Fortschritt f) throws IOException {
		if (mods != null) {
			nutzeVersion(mods.versionDesProfils(mods.aktivesProfil()));
		}
		Files.createDirectories(modsOrdner);

		// Was nicht aufeinander warten muss, läuft gleichzeitig
		long beginn = System.currentTimeMillis();
		CompletableFuture<Void> launcherZu = CompletableFuture.runAsync(MinecraftStart::schliesseLauncher);
		// Bambus-Java: Mixin-Mods ohne Neustart. Klappt der Download nicht, startet Minecraft mit Mojangs Java.
		CompletableFuture<Path> java = CompletableFuture.supplyAsync(() -> BambusJava.passtZu(version) ? BambusJava.sorge(spielOrdner) : null);
		if (mods != null) mods.bereiteVor(true);

		f.melde("Minecraft " + version + " wird vorbereitet …", 5);
		sucheLoader();

		f.melde("Fabric " + loader + " wird eingerichtet …", 10);
		fabricProfil();

		f.melde("Fabric API wird geprüft …", 35);
		fabricApi(f);

		letzteHinweise = new ArrayList<>();
		if (mods != null) {
			letzteHinweise = mods.installiere(f, 50, 72);
		}

		if (bambusPasst()) {
			f.melde("Bambus Client wird kopiert …", 75);
			bambusMod(modVomNutzer, f);
		} else {
			f.melde("Minecraft " + version + " ohne Bambus-Mod …", 75);
			letzteHinweise.add("Den Bambus Client gibt es für Minecraft " + version
					+ " noch nicht. Dieses Profil startet mit Fabric und deinen Mods.");
		}

		if (!java.isDone()) f.melde("Bambus-Java wird geladen (einmalig, etwa 60 MB) …", 85);
		Path bambusJava = java.join();

		f.melde("Profil „" + profilName() + "“ wird angelegt …", 90);
		launcherZu.join();
		if (System.currentTimeMillis() - beginn > 10_000) MinecraftStart.schliesseLauncher();   // inzwischen vielleicht wieder geöffnet
		launcherProfil(ramGb, bambusJava);
		MinecraftStart.zeigeJavaSeite(mcOrdner);

		f.melde("Fertig! Viel Spaß mit dem Bambus Client.", 100);
	}

	/** Nur die Mods des aktiven Profils einrichten, ohne zu starten – für „MODS PRÜFEN“. */
	void richteModsEin() throws IOException {
		Fortschritt f = (text, prozent) -> { };
		Files.createDirectories(modsOrdner);
		mods.bereiteVor(true);
		fabricApi(f);
		letzteHinweise = mods.installiere(f, 0, 100);
	}

	/** Gibt es die Datei und enthält sie ein vollständiges JSON-Objekt? */
	static boolean gueltigesJson(Path datei) {
		try {
			return Files.isRegularFile(datei) && Files.size(datei) > 0
					&& Json.objekt(Json.parse(new String(Files.readAllBytes(datei), StandardCharsets.UTF_8))) != null;
		} catch (Exception e) {
			return false;
		}
	}

	/** Erst in eine Zwischendatei schreiben, dann in einem Schritt austauschen – nie eine halbe Datei. */
	static void schreibeSicher(Path ziel, byte[] daten) throws IOException {
		Path tmp = ziel.resolveSibling(ziel.getFileName() + ".tmp");
		Files.write(tmp, daten);
		try {
			Files.move(tmp, ziel, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			Files.move(tmp, ziel, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	void fabricProfil() throws IOException {
		String id = versionId();
		Path ordner = mcOrdner.resolve("versions").resolve(id);
		Path json = ordner.resolve(id + ".json");
		Files.createDirectories(ordner);
		if (!gueltigesJson(json)) {   // fehlt, leer oder halb geschrieben → neu laden
			String text = new String(lade("https://meta.fabricmc.net/v2/versions/loader/"
					+ version + "/" + loader + "/profile/json"), StandardCharsets.UTF_8);
			Json.parse(text); // prüfen, dass es gültiges JSON ist
			schreibeSicher(json, text.getBytes(StandardCharsets.UTF_8));
		}
		Path jar = ordner.resolve(id + ".jar");
		if (!Files.exists(jar)) {
			Files.createFile(jar); // leere Datei, genau wie beim offiziellen Fabric-Installer
		}
	}

	void fabricApi(Fortschritt f) throws IOException {
		List<Path> alte = new ArrayList<>();
		try (DirectoryStream<Path> dateien = Files.newDirectoryStream(modsOrdner, "fabric-api-*.jar")) {
			for (Path p : dateien) {
				if (p.getFileName().toString().contains("+" + version + ".jar")) {
					return; // passende Version ist schon da
				}
				alte.add(p);
			}
		}

		f.melde("Fabric API wird heruntergeladen …", 45);
		Object antwort = Json.parse(new String(lade("https://api.modrinth.com/v2/project/fabric-api/version"
				+ "?game_versions=%5B%22" + version + "%22%5D&loaders=%5B%22fabric%22%5D"), StandardCharsets.UTF_8));
		List<Object> versionen = Json.liste(antwort);
		if (versionen == null || versionen.isEmpty()) {
			throw new IOException("Keine Fabric API für Minecraft " + version + " gefunden.");
		}
		Map<String, Object> datei = ModrinthNetz.primaerDatei(Json.objekt(versionen.get(0)));
		legeMod((String) datei.get("filename"), ModrinthNetz.lade(datei));
		for (Path p : alte) {
			Files.deleteIfExists(p);
		}
	}

	/**
	 * Datei direkt im Mods-Ordner. Der Name kommt aus dem Internet oder aus einer eingespielten Sicherung; einer, der
	 * woanders hinzeigt („../…“), wird abgelehnt.
	 */
	Path modDatei(String name) throws IOException {
		try {
			Path ordner = modsOrdner.toAbsolutePath().normalize(), datei = ordner.resolve(name).normalize();
			if (ordner.equals(datei.getParent()) && datei.getFileName().toString().equals(name)) return datei;
		} catch (InvalidPathException e) {
			// kein gültiger Dateiname
		}
		throw new IOException("Unerlaubter Dateiname: " + name);
	}

	/** Erst vollständig schreiben, dann einsetzen – so liegt nie eine halbe .jar im Mods-Ordner. */
	void legeMod(String name, byte[] jar) throws IOException {
		Path ziel = modDatei(name), tmp = modDatei(name + ".download");
		Files.write(tmp, jar);
		Files.move(tmp, ziel, StandardCopyOption.REPLACE_EXISTING);
	}

	void bambusMod(Path vomNutzer, Fortschritt f) throws IOException {
		Path ziel = modsOrdner.resolve(MOD_DATEI);
		Path tmp = modsOrdner.resolve(MOD_DATEI + ".download");
		if (!MC_VERSION.equals(version)) {   // neuere Minecraft-Versionen: eigene Mod, wird bei Bedarf geladen
			if (!Updater.holeMod(modLinie(version), ziel, tmp, f)) return;
		} else if (modEingebaut()) {   // beim Selbst-Update kommt die Mod mit dem neuen Launcher
			if (modAktuell(ziel)) return;
			try (InputStream in = Installer.class.getResourceAsStream("/" + MOD_DATEI)) {
				Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
			}
		} else {
			Path quelle = vomNutzer != null ? vomNutzer : modNebenLauncher();
			if (quelle == null) {
				if (modSchonInstalliert()) {
					return;
				}
				throw new IOException("Die Bambus-Client-Mod (bambus-client-….jar) wurde nicht gefunden.");
			}
			Files.copy(quelle, tmp, StandardCopyOption.REPLACE_EXISTING);
		}
		Files.move(tmp, ziel, StandardCopyOption.REPLACE_EXISTING);

		// ältere Kopien mit Versionsnummer im Namen entfernen
		try (DirectoryStream<Path> dateien = Files.newDirectoryStream(modsOrdner, "bambus-client*.jar")) {
			for (Path p : dateien) {
				if (!p.getFileName().toString().equals(MOD_DATEI)) {
					Files.deleteIfExists(p);
				}
			}
		}
	}

	/** Liegt genau die eingebaute Mod schon im Mods-Ordner? */
	private static boolean modAktuell(Path ziel) throws IOException {
		if (!Files.isRegularFile(ziel)) return false;
		try (InputStream in = Installer.class.getResourceAsStream("/" + MOD_DATEI)) {
			return Arrays.equals(liesAlles(in), Files.readAllBytes(ziel));
		}
	}

	void launcherProfil(int ramGb, Path java) throws IOException {
		boolean geschrieben = false;
		for (String n : PROFIL_DATEIEN) {
			Path p = mcOrdner.resolve(n);
			if (Files.isRegularFile(p)) {
				schreibeProfil(p, ramGb, java);
				geschrieben = true;
			}
		}
		if (!geschrieben) {
			schreibeProfil(mcOrdner.resolve(PROFIL_DATEIEN[0]), ramGb, java);
		}
	}

	private void schreibeProfil(Path datei, int ramGb, Path java) throws IOException {
		Map<String, Object> wurzel;
		if (Files.isRegularFile(datei) && Files.size(datei) > 0) {
			String text = new String(Files.readAllBytes(datei), StandardCharsets.UTF_8);
			try {
				wurzel = Json.objekt(Json.parse(text));
			} catch (RuntimeException e) {
				throw new IOException("Die Datei " + datei.getFileName() + " ist beschädigt: " + e.getMessage());
			}
			if (wurzel == null) {
				throw new IOException("Unerwarteter Inhalt in " + datei.getFileName());
			}
			Path sicherung = datei.resolveSibling(datei.getFileName() + ".vor-bambus");
			if (!Files.exists(sicherung)) {
				Files.copy(datei, sicherung);
			}
		} else {
			wurzel = new LinkedHashMap<>();
			wurzel.put("settings", new LinkedHashMap<String, Object>());
			wurzel.put("version", 3L);
		}

		Map<String, Object> profile = Json.objekt(wurzel.get("profiles"));
		if (profile == null) {
			profile = new LinkedHashMap<>();
			wurzel.put("profiles", profile);
		}

		Map<String, Object> alt = Json.objekt(profile.get(profilId()));
		String jetzt = Instant.now().toString();

		Map<String, Object> profil = new LinkedHashMap<>();
		profil.put("created", alt != null && alt.get("created") != null ? alt.get("created") : jetzt);
		profil.put("gameDir", startOrdner.toAbsolutePath().toString());
		String icon = iconDataUrl();
		if (icon != null) {
			profil.put("icon", icon);
		}
		String argumente = "-Xmx" + ramGb + "G -Xms1G -XX:+UseG1GC -XX:+UnlockExperimentalVMOptions"
				+ " -XX:G1NewSizePercent=20 -XX:G1ReservePercent=20 -XX:MaxGCPauseMillis=50 -XX:G1HeapRegionSize=32M";
		if (java != null) {
			profil.put("javaDir", java.toAbsolutePath().toString());
			for (String a : BambusJava.SCHALTER) argumente += " " + a;
		}
		profil.put("javaArgs", argumente);
		profil.put("lastUsed", jetzt);
		profil.put("lastVersionId", versionId());
		profil.put("name", profilName());
		profil.put("type", "custom");
		profile.put(profilId(), profil);

		Map<String, Object> einstellungen = Json.objekt(wurzel.get("settings"));
		if (einstellungen == null) {
			einstellungen = new LinkedHashMap<>();
			wurzel.put("settings", einstellungen);
		}
		einstellungen.put("keepLauncherOpen", false);   // der Minecraft Launcher schließt sich, wenn das Spiel startet

		Files.createDirectories(datei.getParent());
		Path tmp = datei.resolveSibling(datei.getFileName() + ".tmp");
		Files.write(tmp, Json.write(wurzel).getBytes(StandardCharsets.UTF_8));
		Files.move(tmp, datei, StandardCopyOption.REPLACE_EXISTING);
	}

	private static String iconDataUrl() {
		try (InputStream in = Installer.class.getResourceAsStream("/bambus-icon.png")) {
			if (in == null) {
				return null;
			}
			return "data:image/png;base64," + Base64.getEncoder().encodeToString(liesAlles(in));
		} catch (IOException e) {
			return null;
		}
	}

	// ------------------------------------------------- Minecraft Launcher starten

	/** Versucht, den offiziellen Minecraft Launcher zu öffnen. */
	static boolean starteMinecraftLauncher() {
		try {
			switch (betriebssystem()) {
				case "windows": {
					String[] orte = {
							System.getenv("ProgramFiles(x86)") + "\\Minecraft Launcher\\MinecraftLauncher.exe",
							System.getenv("ProgramFiles") + "\\Minecraft Launcher\\MinecraftLauncher.exe",
							System.getenv("LOCALAPPDATA") + "\\Programs\\Minecraft Launcher\\MinecraftLauncher.exe"
					};
					for (String ort : orte) {
						if (new File(ort).isFile()) {
							new ProcessBuilder(ort).start();
							return true;
						}
					}
					// Minecraft Launcher aus dem Microsoft Store / der Xbox-App
					new ProcessBuilder("explorer.exe",
							"shell:AppsFolder\\Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft").start();
					return true;
				}
				case "mac": {
					Process p = new ProcessBuilder("open", "-a", "Minecraft").start();
					return p.waitFor() == 0;
				}
				default: {
					new ProcessBuilder("minecraft-launcher").start();
					return true;
				}
			}
		} catch (Exception e) {
			return false;
		}
	}

	// ------------------------------------------------ Windows-Verknüpfungen

	/** Pfad zum laufenden Programm: die .exe (mit eingebautem Java) oder die .jar. */
	static Path eigenesProgramm() {
		Path p = Updater.startProgramm();   // die installierte Datei, nicht die geladene Update-Version
		return p != null && Files.isRegularFile(p) ? p : null;
	}

	/**
	 * Legt unter Windows eine Verknüpfung an.
	 * @param ordner "Desktop" oder "Programs" (= Startmenü)
	 */
	static void erstelleVerknuepfung(String ordner) throws IOException {
		if (!"windows".equals(betriebssystem())) {
			throw new IOException("Verknüpfungen gibt es nur unter Windows.");
		}
		Path programm = eigenesProgramm();
		if (programm == null) {
			throw new IOException("Das Launcher-Programm wurde nicht gefunden.");
		}
		String ziel;
		String argumente = "";
		String symbol;
		if (programm.toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
			ziel = Paths.get(System.getProperty("java.home"), "bin", "javaw.exe").toString();
			argumente = "-jar \"" + programm + "\"";
			symbol = ziel;
		} else {
			ziel = programm.toString();
			symbol = ziel;
		}
		String befehl = "$o=[Environment]::GetFolderPath('" + ordner + "');"
				+ "$s=(New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path $o 'Bambus Launcher.lnk'));"
				+ "$s.TargetPath=" + ps(ziel) + ";"
				+ "$s.Arguments=" + ps(argumente) + ";"
				+ "$s.WorkingDirectory=" + ps(programm.getParent().toString()) + ";"
				+ "$s.IconLocation=" + ps(symbol + ",0") + ";"
				+ "$s.Description='Bambus Client starten';"
				+ "$s.Save()";
		try {
			Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass",
					"-Command", befehl).redirectErrorStream(true).start();
			String ausgabe = new String(liesAlles(p.getInputStream()), StandardCharsets.UTF_8).trim();
			if (p.waitFor() != 0) {
				throw new IOException("PowerShell-Fehler: " + ausgabe);
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("Abgebrochen.");
		}
	}

	/** Text für PowerShell in einfache Anführungszeichen setzen. */
	private static String ps(String text) {
		return "'" + text.replace("'", "''") + "'";
	}

	// ------------------------------------------------------------- Download

	static byte[] lade(String adresse) throws IOException {
		return lade(adresse, new String[0]);
	}

	/** Wie {@link #lade(String)}, mit zusätzlichen Kopfzeilen (Name, Wert, Name, Wert …) – nur für die erste Adresse. */
	static byte[] lade(String adresse, String... kopf) throws IOException {
		String url = adresse;
		for (int umleitung = 0; umleitung < 5; umleitung++) {
			if (!verschluesselt(url)) throw new IOException("Unsichere Adresse (ohne https): " + url);
			HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
			c.setRequestProperty("User-Agent", USER_AGENT);
			if (umleitung == 0) {   // Schlüssel nie an eine Weiterleitung auf einen anderen Server mitgeben
				for (int i = 0; i + 1 < kopf.length; i += 2) c.setRequestProperty(kopf[i], kopf[i + 1]);
			}
			c.setConnectTimeout(15000);
			c.setReadTimeout(60000);
			c.setInstanceFollowRedirects(false);
			int code = c.getResponseCode();
			if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
				url = URI.create(url).resolve(c.getHeaderField("Location")).toString();
				continue;
			}
			if (code != 200) {
				throw new IOException("Download fehlgeschlagen (" + code + "): " + url);
			}
			try (InputStream in = c.getInputStream()) {
				return liesAlles(in);
			}
		}
		throw new IOException("Zu viele Weiterleitungen: " + adresse);
	}

	/** Nur https, auch nach einer Weiterleitung – außer von diesem Rechner selbst (zum Testen). */
	private static boolean verschluesselt(String url) {
		return url.startsWith("https://") || url.matches("http://(localhost|127\\.0\\.0\\.1)[:/].*");
	}

	static byte[] liesAlles(InputStream in) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] puffer = new byte[16384];
		int n;
		while ((n = in.read(puffer)) > 0) {
			out.write(puffer, 0, n);
		}
		return out.toByteArray();
	}
}
