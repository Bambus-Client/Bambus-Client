package de.bambus.ordner;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * Bambus spielt in einem eigenen Ordner („bambus-client“ im Minecraft-Ordner). Hier steht, was es zusätzlich aus dem
 * normalen Minecraft-Ordner benutzt. Launcher und Spiel teilen sich die Datei, und sie gilt für alle Minecraft-Versionen.
 */
public final class MinecraftOrdner {

	public enum Teil {
		TEXTUREPACKS("resourcepacks"), SHADER("shaderpacks"), WELTEN("saves");

		private final String unterordner;

		Teil(String unterordner) {
			this.unterordner = unterordner;
		}
	}

	private static final String ZUHAUSE = "bambus-client";
	/** Pfad der Datei im Bambus-Ordner. */
	public static final String DATEI = "config/bambus-minecraft-ordner.properties";

	private final Path minecraft, datei;
	private volatile Properties werte = new Properties();

	private MinecraftOrdner(Path zuhause) {
		this.minecraft = zuhause.getParent();
		this.datei = zuhause.resolve(DATEI);
		lade();
	}

	/** spiel: Ordner, in dem gespielt wird. null, wenn er nicht im Bambus-Ordner liegt (dann gibt es nichts dazuzuholen). */
	public static MinecraftOrdner fuer(Path spiel) {
		for (Path p = spiel.toAbsolutePath().normalize(); p != null && p.getParent() != null; p = p.getParent()) {
			if (p.getFileName().toString().equals(ZUHAUSE)) return new MinecraftOrdner(p);
		}
		return null;
	}

	/** Liest die Auswahl neu – der andere (Launcher oder Spiel) kann sie geändert haben. */
	public void lade() {
		Properties neu = new Properties();
		if (Files.isRegularFile(datei)) {
			try (Reader r = Files.newBufferedReader(datei, StandardCharsets.UTF_8)) {
				neu.load(r);
			} catch (IOException | IllegalArgumentException e) {
				return;   // gerade nicht lesbar: bisherige Auswahl behalten
			}
		}
		werte = neu;
	}

	public boolean an(Teil teil) {
		return Boolean.parseBoolean(werte.getProperty(teil.unterordner));
	}

	public void setze(Teil teil, boolean an) throws IOException {
		lade();
		Properties neu = new Properties();
		neu.putAll(werte);
		neu.setProperty(teil.unterordner, String.valueOf(an));
		Files.createDirectories(datei.getParent());
		Path tmp = datei.resolveSibling(datei.getFileName() + ".tmp");
		try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
			neu.store(w, null);
		}
		Files.move(tmp, datei, StandardCopyOption.REPLACE_EXISTING);
		werte = neu;
	}

	/** Der Unterordner im normalen Minecraft-Ordner; er muss nicht existieren. */
	public Path ordner(Teil teil) {
		return minecraft.resolve(teil.unterordner);
	}
}
