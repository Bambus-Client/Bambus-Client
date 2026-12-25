package de.bambus.launcher;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Was eine Mod-Datei über sich selbst sagt (fabric.mod.json): Name, Beschreibung und Version. */
final class ModDatei {

	private static final Map<Path, ModDatei> GELESEN = new ConcurrentHashMap<>();

	final String name, beschreibung, version;
	private final long geaendert;

	private ModDatei(String name, String beschreibung, String version, long geaendert) {
		this.name = name;
		this.beschreibung = beschreibung;
		this.version = version;
		this.geaendert = geaendert;
	}

	/** Schon gelesene Angaben oder null – liest selbst nichts, also auch beim Zeichnen erlaubt. */
	static ModDatei gelesen(Path jar) {
		return jar == null ? null : GELESEN.get(jar);
	}

	/** Liest die Datei (nur, wenn sie sich geändert hat). null = keine Fabric-Mod. */
	static ModDatei lies(Path jar) {
		try {
			long geaendert = Files.getLastModifiedTime(jar).toMillis();
			ModDatei d = GELESEN.get(jar);
			if (d != null && d.geaendert == geaendert) return d;
			try (ZipFile zip = new ZipFile(jar.toFile())) {
				ZipEntry eintrag = zip.getEntry("fabric.mod.json");
				if (eintrag == null) return null;
				Map<String, Object> json;
				try (InputStream in = zip.getInputStream(eintrag)) {
					json = Json.objekt(Json.parse(new String(Installer.liesAlles(in), StandardCharsets.UTF_8)));
				}
				if (json == null || !(json.get("id") instanceof String)) return null;
				d = new ModDatei(text(json.get("name"), (String) json.get("id")), text(json.get("description"), ""),
						text(json.get("version"), ""), geaendert);
				GELESEN.put(jar, d);
				return d;
			}
		} catch (Exception unlesbar) {
			return null;
		}
	}

	private static String text(Object o, String standard) {
		return o instanceof String && !((String) o).trim().isEmpty() ? ((String) o).replaceAll("\\s+", " ").trim() : standard;
	}
}
