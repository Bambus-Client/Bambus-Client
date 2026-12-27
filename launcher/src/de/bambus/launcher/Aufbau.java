package de.bambus.launcher;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

final class Aufbau {

	static final String OBEN = "oben", LINKS = "links";
	static final String SCHLUESSEL = "aufbau";

	static final boolean MIT_LEISTE_LINKS = LINKS.equals(gespeichert());

	private Aufbau() {}

	private static String gespeichert() {
		Path datei = new Installer(Installer.findeMinecraftOrdner()).spielOrdner.resolve(BambusLauncher.EINSTELLUNGEN);
		if (!Files.isRegularFile(datei)) return OBEN;
		try (Reader r = Files.newBufferedReader(datei, StandardCharsets.UTF_8)) {
			Properties p = new Properties();
			p.load(r);
			return p.getProperty(SCHLUESSEL, OBEN);
		} catch (Exception unlesbar) {
			return OBEN;
		}
	}
}
