package de.bambus.client.emote;

import de.bambus.client.Blätter;
import de.bambus.client.BambusClient;
import de.bambus.client.EigeneKosmetik;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Emotes aus dem Emote-Creator (nur für Entwickler): eine JSON-Datei je Emote in config/bambus-kosmetik/emotes/.
 *
 * <p>Fertige Emotes kommen in den Client, indem ihre Datei nach assets/bambus/emotes/ kopiert wird: Von dort
 * lädt sie jeder Spieler wie ein eingebautes Emote (Id = Dateiname, der Preis steht in der Datei).</p>
 */
public final class EigeneEmotes {

	private EigeneEmotes() {}

	private static final Logger LOG = LoggerFactory.getLogger("Bambus Emotes");
	private static final long MAX_BYTES = 512 * 1024;

	/** Id → Entwurf der eigenen Emotes. */
	private static final Map<String, EmoteEntwurf> EIGENE = new LinkedHashMap<>();

	public static Path ordner() {
		return EigeneKosmetik.ordner().resolve("emotes");
	}

	public static boolean istEigen(String id) {
		return id != null && id.startsWith(EigeneKosmetik.PRAEFIX);
	}

	/** Der bearbeitbare Entwurf eines eigenen Emotes (Kopie) – oder null. */
	public static EmoteEntwurf entwurf(String id) {
		EmoteEntwurf e = EIGENE.get(id);
		return e == null ? null : EmoteEntwurf.ausJson(e.alsJson());
	}

	/** Liest die mitgelieferten und – bei Entwicklern – die eigenen Emotes ein. Kaputte Dateien werden übersprungen. */
	public static void neuLaden() {
		List<Emote> alle = new ArrayList<>();
		FabricLoader.getInstance().getModContainer(BambusClient.MOD_ID)
				.flatMap(m -> m.findPath("assets/" + BambusClient.MOD_ID + "/emotes"))
				.ifPresent(p -> lies(p).forEach((id, e) -> alle.add(e.alsEmote(id))));
		EIGENE.clear();
		if (Blätter.istEntwickler()) {
			lies(ordner()).forEach((id, e) -> EIGENE.put(EigeneKosmetik.PRAEFIX + id, e));
			EIGENE.forEach((id, e) -> alle.add(e.alsEmote(id)));
		}
		Emotes.setzeZusatz(alle);
	}

	/** Dateiname ohne Endung → Emote, nach Namen sortiert. */
	private static Map<String, EmoteEntwurf> lies(Path ordner) {
		Map<String, EmoteEntwurf> gefunden = new LinkedHashMap<>();
		if (!Files.isDirectory(ordner)) return gefunden;
		try (Stream<Path> dateien = Files.list(ordner)) {
			for (Path p : dateien.sorted().toList()) {
				String n = p.getFileName().toString();
				if (!n.endsWith(".json")) continue;
				String id = n.substring(0, n.length() - 5);
				if (!id.equals(dateiname(id))) {   // Kommas und Ähnliches würden die Belegung des Rads durcheinanderbringen
					LOG.warn("Emote-Datei {} übersprungen: nur Kleinbuchstaben, Ziffern und - im Namen", n);
					continue;
				}
				try {
					if (Files.size(p) > MAX_BYTES) throw new IllegalArgumentException("Datei ist zu groß");
					gefunden.put(id, EmoteEntwurf.ausJson(Files.readString(p)));
				} catch (IOException | IllegalArgumentException ex) {
					LOG.warn("Emote-Datei {} übersprungen: {}", n, ex.getMessage());
				}
			}
		} catch (IOException ex) {
			LOG.warn("Emote-Ordner {} nicht lesbar: {}", ordner, ex.getMessage());
		}
		return gefunden;
	}

	/** Speichert den Entwurf; id == null legt ein neues Emote an. Liefert die Id. */
	public static String speichere(EmoteEntwurf e, String id) throws IOException {
		Files.createDirectories(ordner());
		if (id == null) {
			String basis = dateiname(e.name), name = basis;
			for (int n = 2; Files.exists(datei(name)); n++) name = basis + "-" + n;
			id = EigeneKosmetik.PRAEFIX + name;
		}
		Path ziel = datei(id.substring(EigeneKosmetik.PRAEFIX.length()));
		Path neu = ziel.resolveSibling(ziel.getFileName() + ".neu");   // erst fertig schreiben, dann austauschen
		Files.writeString(neu, e.alsJson());
		Files.move(neu, ziel, StandardCopyOption.REPLACE_EXISTING);
		neuLaden();
		return id;
	}

	public static void loesche(String id) throws IOException {
		if (!EIGENE.containsKey(id)) return;
		Files.deleteIfExists(datei(id.substring(EigeneKosmetik.PRAEFIX.length())));
		neuLaden();
	}

	private static Path datei(String name) {
		return ordner().resolve(name + ".json");
	}

	/** „Mega Tanz!“ → „mega-tanz“. */
	private static String dateiname(String name) {
		String s = name.toLowerCase(Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
				.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
		return s.isEmpty() ? "emote" : s;
	}
}
