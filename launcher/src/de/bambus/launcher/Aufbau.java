package de.bambus.launcher;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Welcher Launcher zu sehen ist: der neue mit der Leiste oben oder der vorherige mit der Leiste links, eigener
 * Startseite und durchscheinenden Karten. Wählbar im Style Manager; gilt ab dem nächsten Start.
 */
final class Aufbau {

	static final String OBEN = "oben", LINKS = "links";
	/** Schlüssel in der launcher.properties. */
	static final String SCHLUESSEL = "aufbau";

	/** Ob dieser Launcher mit der Leiste links läuft – steht fest, bevor das erste Bauteil entsteht. */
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
