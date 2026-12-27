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

final class Installer {

	static final String MC_VERSION = "1.21.11";
	static final String[] VERSIONEN = {"1.21.11", "26.1", "26.1.1", "26.1.2", "26.2", "26.3"};
	static final String LOADER_VERSION = "0.18.1";
	static final String PROFIL_ID = "bambus-client";
	static final String PROFIL_NAME = "Bambus Client";
	static final String MOD_DATEI = "bambus-client.jar";
	private static final String[] PROFIL_DATEIEN = {"launcher_profiles.json", "launcher_profiles_microsoft_store.json"};

	static String modLinie(String v) {
		String[] t = v.split("\\.");
		boolean neu = t.length >= 2 && t[0].matches("\\d+") && Integer.parseInt(t[0]) >= 26;
		return neu ? t[0] + "." + t[1] : v;
	}

	static boolean bambusFuer(String v) {
		return kenntVersion(v);
	}

	static boolean kenntVersion(String v) {
		for (String k : VERSIONEN) if (k.equals(v)) return true;
		return false;
	}
	static final String USER_AGENT = "BambusLauncher/" + BambusLauncher.VERSION;

	interface Fortschritt {
		void melde(String text, int prozent);
	}

	final Path mcOrdner;
	final Path spielOrdner;
	Path startOrdner;
	Path modsOrdner;
	private String version = MC_VERSION;
	private String loader = LOADER_VERSION;
	private boolean loaderBekannt;
	ModVerwaltung mods;
	List<String> letzteHinweise = new ArrayList<>();

	Installer(Path mcOrdner) {
		this.mcOrdner = mcOrdner;
		this.spielOrdner = mcOrdner.resolve("bambus-client");
		nutzeVersion(MC_VERSION);
	}

	Path startOrdner(String version) {
		return MC_VERSION.equals(version) ? spielOrdner : spielOrdner.resolve("versionen").resolve(version);
	}

	void nutzeVersion(String v) {
		String neu = kenntVersion(v) ? v : MC_VERSION;
		if (loaderBekannt && neu.equals(version)) return;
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
		}
	}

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

	static boolean modEingebaut() {
		return Installer.class.getResource("/" + MOD_DATEI) != null;
	}

	static Path modNebenLauncher() {
		try {
			Path launcher = Updater.startProgramm();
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
		}
		return null;
	}

	boolean modSchonInstalliert() {
		return Files.isRegularFile(modsOrdner.resolve(MOD_DATEI));
	}

	boolean brauchtModDatei() {
		if (mods != null && !MC_VERSION.equals(mods.versionDesProfils(mods.aktivesProfil()))) {
			return false;
		}
		return !modEingebaut() && modNebenLauncher() == null && !modSchonInstalliert();
	}

	void installiere(int ramGb, Path modVomNutzer, Fortschritt f) throws IOException {
		if (mods != null) {
			nutzeVersion(mods.versionDesProfils(mods.aktivesProfil()));
		}
		Files.createDirectories(modsOrdner);

		long beginn = System.currentTimeMillis();
		CompletableFuture<Void> launcherZu = CompletableFuture.runAsync(MinecraftStart::schliesseLauncher);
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
		if (System.currentTimeMillis() - beginn > 10_000) MinecraftStart.schliesseLauncher();
		launcherProfil(ramGb, bambusJava);
		MinecraftStart.zeigeJavaSeite(mcOrdner);

		f.melde("Fertig! Viel Spaß mit dem Bambus Client.", 100);
	}

	void richteModsEin() throws IOException {
		Fortschritt f = (text, prozent) -> { };
		Files.createDirectories(modsOrdner);
		mods.bereiteVor(true);
		fabricApi(f);
		letzteHinweise = mods.installiere(f, 0, 100);
	}

	static boolean gueltigesJson(Path datei) {
		try {
			return Files.isRegularFile(datei) && Files.size(datei) > 0
					&& Json.objekt(Json.parse(new String(Files.readAllBytes(datei), StandardCharsets.UTF_8))) != null;
		} catch (Exception e) {
			return false;
		}
	}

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
		if (!gueltigesJson(json)) {
			String text = new String(lade("https://meta.fabricmc.net/v2/versions/loader/"
					+ version + "/" + loader + "/profile/json"), StandardCharsets.UTF_8);
			Json.parse(text);
			schreibeSicher(json, text.getBytes(StandardCharsets.UTF_8));
		}
		Path jar = ordner.resolve(id + ".jar");
		if (!Files.exists(jar)) {
			Files.createFile(jar);
		}
	}

	void fabricApi(Fortschritt f) throws IOException {
		List<Path> alte = new ArrayList<>();
		try (DirectoryStream<Path> dateien = Files.newDirectoryStream(modsOrdner, "fabric-api-*.jar")) {
			for (Path p : dateien) {
				if (p.getFileName().toString().contains("+" + version + ".jar")) {
					return;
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

	Path modDatei(String name) throws IOException {
		try {
			Path ordner = modsOrdner.toAbsolutePath().normalize(), datei = ordner.resolve(name).normalize();
			if (ordner.equals(datei.getParent()) && datei.getFileName().toString().equals(name)) return datei;
		} catch (InvalidPathException e) {
		}
		throw new IOException("Unerlaubter Dateiname: " + name);
	}

	void legeMod(String name, byte[] jar) throws IOException {
		Path ziel = modDatei(name), tmp = modDatei(name + ".download");
		Files.write(tmp, jar);
		Files.move(tmp, ziel, StandardCopyOption.REPLACE_EXISTING);
	}

	void bambusMod(Path vomNutzer, Fortschritt f) throws IOException {
		Path ziel = modsOrdner.resolve(MOD_DATEI);
		Path tmp = modsOrdner.resolve(MOD_DATEI + ".download");
		if (!MC_VERSION.equals(version)) {
			if (!Updater.holeMod(modLinie(version), ziel, tmp, f)) return;
		} else if (modEingebaut()) {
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

		try (DirectoryStream<Path> dateien = Files.newDirectoryStream(modsOrdner, "bambus-client*.jar")) {
			for (Path p : dateien) {
				if (!p.getFileName().toString().equals(MOD_DATEI)) {
					Files.deleteIfExists(p);
				}
			}
		}
	}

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
		einstellungen.put("keepLauncherOpen", false);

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

	static Path eigenesProgramm() {
		Path p = Updater.startProgramm();
		return p != null && Files.isRegularFile(p) ? p : null;
	}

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

	private static String ps(String text) {
		return "'" + text.replace("'", "''") + "'";
	}

	static byte[] lade(String adresse) throws IOException {
		return lade(adresse, new String[0]);
	}

	static byte[] lade(String adresse, String... kopf) throws IOException {
		String url = adresse;
		for (int umleitung = 0; umleitung < 5; umleitung++) {
			if (!verschluesselt(url)) throw new IOException("Unsichere Adresse (ohne https): " + url);
			HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
			c.setRequestProperty("User-Agent", USER_AGENT);
			if (umleitung == 0) {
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
