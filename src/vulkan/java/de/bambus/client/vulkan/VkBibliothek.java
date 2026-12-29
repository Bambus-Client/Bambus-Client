package de.bambus.client.vulkan;

import net.fabricmc.loader.impl.launch.FabricLauncherBase;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class VkBibliothek {

	private static final String[] QUELLEN = {"https://repo1.maven.org/maven2/org/lwjgl/", "https://libraries.minecraft.net/org/lwjgl/"};
	private static final String FASSUNG = "3.3.3";
	private static final int WARTEN_MS = 15_000;

	private static final Map<String, String> PRUEFSUMMEN = Map.of(
			"lwjgl-vulkan", "d7715b77abb79c02c2b1928c0b3686762deccfbfd36a4c676c170c1eb138de78",
			"lwjgl-vma", "b3300beb8bf00344056343ddbce9bd9df144d2896a32ba77878805d0ba568bbd",
			"lwjgl-shaderc", "e0dd074be9137e3359e66d911f7b2ee2be6050bf6f0809244bd8206141dd6a49",
			"lwjgl-vma-natives-windows", "8ea4f9a490977b10247463ed3a3b18a496c4524ee073982e3b666f330e43e337",
			"lwjgl-shaderc-natives-windows", "fa0667c4c6982378a4f2f479064637adfe0c0d2353ae930fed73073e903ad10d",
			"lwjgl-vma-natives-windows-arm64", "b01d6748ae8dc88ab5c9c645a648c459c5f2387144121cbdfdf52487e2387bfe",
			"lwjgl-shaderc-natives-windows-arm64", "c41b4d053f413fc2d382782b52a4693668a241b71cb89e232ba59918e286e7a4",
			"lwjgl-vma-natives-linux", "d17817d78d6f92e235e25db81468300835cdb1b7b17bceb462a4fdbbf35220e5",
			"lwjgl-shaderc-natives-linux", "ef038e4e541b30a4158d2ea7c89a640a197a173afe78064537e918845c7c9ec7");

	private VkBibliothek() {
	}

	static String system() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT), art = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
		String name = os.startsWith("windows") ? "windows" : os.startsWith("linux") ? "linux" : null;
		if (name == null) return null;
		String zusatz = art.equals("amd64") || art.equals("x86_64") ? "" : art.equals("aarch64") || art.equals("arm64") ? "-arm64" : null;
		return zusatz == null || !PRUEFSUMMEN.containsKey("lwjgl-vma-natives-" + name + zusatz) ? null : name + zusatz;
	}

	static void lade(Path ordner) throws IOException {
		String system = system();
		if (system == null) throw new IOException("Dieses Betriebssystem wird nicht unterstützt");
		List<Path> dateien = new ArrayList<>();
		Files.createDirectories(ordner);
		for (String teil : List.of("lwjgl-vulkan", "lwjgl-vma", "lwjgl-shaderc")) {
			dateien.add(hole(ordner, teil, ""));
			if (!teil.equals("lwjgl-vulkan")) dateien.add(hole(ordner, teil, "-natives-" + system));
		}
		for (Path p : dateien) FabricLauncherBase.getLauncher().addToClassPath(p);
	}

	private static Path hole(Path ordner, String teil, String zusatz) throws IOException {
		String soll = PRUEFSUMMEN.get(teil + zusatz), name = teil + "-" + FASSUNG + zusatz + ".jar";
		Path ziel = ordner.resolve(name);
		if (Files.isRegularFile(ziel) && soll.equals(pruefsumme(Files.newInputStream(ziel), null))) return ziel;
		IOException fehler = null;
		for (String quelle : QUELLEN) {
			try {
				return ladeVon(quelle + teil + "/" + FASSUNG + "/" + name, soll, ziel);
			} catch (IOException e) {
				if (fehler == null) fehler = e;
				else fehler.addSuppressed(e);
			}
		}
		throw fehler;
	}

	private static Path ladeVon(String adresse, String soll, Path ziel) throws IOException {
		Path neu = ziel.resolveSibling(ziel.getFileName() + ".neu");
		HttpURLConnection c = (HttpURLConnection) URI.create(adresse).toURL().openConnection();
		c.setConnectTimeout(WARTEN_MS);
		c.setReadTimeout(WARTEN_MS);
		try {
			if (c.getResponseCode() != 200) throw new IOException(adresse + ": HTTP " + c.getResponseCode());
			if (!soll.equals(pruefsumme(c.getInputStream(), neu))) throw new IOException(adresse + ": Prüfsumme stimmt nicht");
			Files.move(neu, ziel, StandardCopyOption.REPLACE_EXISTING);
			return ziel;
		} finally {
			c.disconnect();
			Files.deleteIfExists(neu);
		}
	}

	private static String pruefsumme(InputStream von, Path nach) throws IOException {
		try (DigestInputStream in = new DigestInputStream(von, MessageDigest.getInstance("SHA-256"))) {
			if (nach == null) in.transferTo(java.io.OutputStream.nullOutputStream());
			else Files.copy(in, nach, StandardCopyOption.REPLACE_EXISTING);
			return HexFormat.of().formatHex(in.getMessageDigest().digest());
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IOException(e);
		}
	}
}
