package de.bambus.client.mods;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.bambus.client.BambusClient;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Modrinth (api.modrinth.com): Fabric-Mods für die laufende Minecraft-Version suchen und herunterladen.
 * Alles kommt direkt von Modrinth – Bambus liefert keine fremden Mods mit.
 */
public final class Modrinth {

	private Modrinth() {}

	private static final String API = "https://api.modrinth.com/v2/";
	/** Fabric API verwaltet der Launcher bzw. sie ist ohnehin da. */
	private static final String FABRIC_API = "P7dR8mSH";
	private static final HttpClient HTTP = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(10))
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();

	/** Ein Suchergebnis. */
	public record Treffer(String id, String slug, String titel, String autor, String text, long downloads, String icon) {}

	/** Suche nach Fabric-Mods für diese Minecraft-Version; ohne Text die beliebtesten. */
	public static List<Treffer> suche(String text, int ab) throws IOException {
		String facets = "[[\"categories:fabric\"],[\"versions:" + BambusClient.MINECRAFT + "\"],[\"project_type:mod\"]]";
		String url = API + "search?limit=20&offset=" + ab + "&index=" + (text.isBlank() ? "downloads" : "relevance")
				+ "&facets=" + enc(facets) + (text.isBlank() ? "" : "&query=" + enc(text.trim()));
		// Modrinths Suche antwortet manchmal erst nach über 30 Sekunden – dann lieber warten als abbrechen
		JsonObject o = JsonParser.parseString(new String(holeBytes(url, SUCHE_WARTEN), StandardCharsets.UTF_8)).getAsJsonObject();
		List<Treffer> l = new ArrayList<>();
		for (JsonElement e : o.getAsJsonArray("hits")) {
			JsonObject h = e.getAsJsonObject();
			l.add(new Treffer(str(h, "project_id"), str(h, "slug"), str(h, "title"), str(h, "author"),
					str(h, "description"), h.has("downloads") ? h.get("downloads").getAsLong() : 0, str(h, "icon_url")));
		}
		return l;
	}

	/** Neueste passende Version eines Projekts (stabile bevorzugt) – oder null. */
	static JsonObject passendeVersion(String projekt) throws IOException {
		List<JsonObject> alle = passendeVersionen(projekt);
		return alle.isEmpty() ? null : alle.get(0);
	}

	/** Alle passenden Versionen eines Projekts, die beste zuerst (stabile vor Vorabversionen, neu vor alt). */
	static List<JsonObject> passendeVersionen(String projekt) throws IOException {
		String url = API + "project/" + enc(projekt) + "/version?loaders=" + enc("[\"fabric\"]")
				+ "&game_versions=" + enc("[\"" + BambusClient.MINECRAFT + "\"]");
		JsonArray versionen;
		try {
			versionen = JsonParser.parseString(holeText(url)).getAsJsonArray();
		} catch (NichtGefunden e) {
			return List.of();
		}
		List<JsonObject> stabil = new ArrayList<>(), rest = new ArrayList<>();
		for (JsonElement e : versionen) {
			JsonObject v = e.getAsJsonObject();
			("release".equals(str(v, "version_type")) ? stabil : rest).add(v);
		}
		stabil.addAll(rest);
		return stabil;
	}

	/** Prüfsumme (SHA-1) → Modrinth-Projekt für die Dateien, die Modrinth kennt. */
	public static Map<String, String> projekte(List<Path> dateien) {
		Map<String, String> hashZuDatei = new HashMap<>();
		for (Path p : dateien) {
			try {
				hashZuDatei.put(sha1(Files.readAllBytes(p)), p.getFileName().toString());
			} catch (IOException ignoriert) {
				// Datei gerade nicht lesbar
			}
		}
		Map<String, String> ergebnis = new HashMap<>();
		if (hashZuDatei.isEmpty()) return ergebnis;
		JsonObject anfrage = new JsonObject();
		JsonArray hashes = new JsonArray();
		hashZuDatei.keySet().forEach(hashes::add);
		anfrage.add("hashes", hashes);
		anfrage.addProperty("algorithm", "sha1");
		try {
			HttpRequest req = anfrage(API + "version_files")
					.header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(anfrage.toString())).build();
			HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
			if (r.statusCode() != 200) return ergebnis;
			JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
			for (Map.Entry<String, JsonElement> e : o.entrySet()) {
				String datei = hashZuDatei.get(e.getKey());
				if (datei != null) ergebnis.put(datei, str(e.getValue().getAsJsonObject(), "project_id"));
			}
		} catch (Exception ignoriert) {
			// offline: dann zeigt die Suche nur nicht an, was schon installiert ist
		}
		return ergebnis;
	}

	/** Fortschritt beim Hinzufügen (Text für die Anzeige). */
	public interface Fortschritt {
		void melde(String text);
	}

	/**
	 * Lädt die passende Version einer Mod samt benötigter Abhängigkeiten in den Mods-Ordner.
	 * vorhanden = Modrinth-Projekte, die schon da sind. Gibt die neuen Dateinamen zurück (erste = die Mod).
	 */
	public static List<String> hinzufuegen(Treffer t, Set<String> vorhanden, Fortschritt f) throws IOException {
		Path ordner = Mods.ordner();
		Files.createDirectories(ordner);
		// erst alles planen, dann laden: fehlt eine Abhängigkeit, landet nichts halb im Ordner
		Map<String, List<JsonObject>> plan = new LinkedHashMap<>();
		List<String> warteschlange = new ArrayList<>(List.of(t.id()));
		Set<String> gesehen = new HashSet<>(vorhanden);
		gesehen.add(FABRIC_API);
		while (!warteschlange.isEmpty()) {
			String projekt = warteschlange.remove(0);
			if (!gesehen.add(projekt) && !plan.isEmpty()) continue;   // die gewählte Mod selbst immer
			f.melde(plan.isEmpty() ? "Suche passende Version …" : "Prüfe Abhängigkeiten …");
			List<JsonObject> kandidaten = passendeVersionen(projekt);
			if (kandidaten.isEmpty()) {
				if (projekt.equals(t.id())) throw new IOException("Keine Version für Minecraft " + BambusClient.MINECRAFT);
				throw new IOException("Abhängigkeit fehlt für Minecraft " + BambusClient.MINECRAFT + " (" + projektName(projekt) + ")");
			}
			plan.put(projekt, kandidaten);
			for (JsonElement e : kandidaten.get(0).getAsJsonArray("dependencies")) {
				JsonObject a = e.getAsJsonObject();
				if (!"required".equals(str(a, "dependency_type"))) continue;
				String id = str(a, "project_id");
				if (id.isEmpty() && !str(a, "version_id").isEmpty()) {
					id = str(JsonParser.parseString(holeText(API + "version/" + enc(str(a, "version_id")))).getAsJsonObject(), "project_id");
				}
				if (!id.isEmpty() && !gesehen.contains(id)) warteschlange.add(id);
			}
		}
		List<String> neu = new ArrayList<>();
		int nr = 0;
		for (List<JsonObject> kandidaten : plan.values()) {
			nr++;
			String name = laden(kandidaten, ordner, plan.size() > 1 ? " (" + nr + "/" + plan.size() + ")" : "", f);
			if (name != null) neu.add(name);
		}
		Mods.hinzugefuegt(neu);
		return neu;
	}

	/** So viele ältere Versionen werden probiert, wenn die neueste einen neueren Fabric Loader verlangt. */
	private static final int MAX_VERSUCHE = 6;

	/**
	 * Lädt die beste Version, die zum laufenden Fabric Loader passt (ältere, wenn die neueste einen neueren verlangt).
	 * Gibt den neuen Dateinamen zurück – null, wenn die Datei schon im Ordner liegt.
	 */
	private static String laden(List<JsonObject> kandidaten, Path ordner, String zaehler, Fortschritt f) throws IOException {
		for (int i = 0; i < Math.min(kandidaten.size(), MAX_VERSUCHE); i++) {
			JsonObject datei = primaerDatei(kandidaten.get(i));
			String name = Path.of(str(datei, "filename")).getFileName().toString();
			if (!name.endsWith(".jar")) throw new IOException("Unerwartete Datei: " + name);
			Path ziel = ordner.resolve(name);
			if (Files.exists(ziel)) return null;
			f.melde("Lade " + name + zaehler + " …");
			byte[] daten = holeBytes(str(datei, "url"));
			String erwartet = datei.has("hashes") ? str(datei.getAsJsonObject("hashes"), "sha1") : "";
			if (!erwartet.isEmpty() && !erwartet.equalsIgnoreCase(sha1(daten))) throw new IOException("Prüfsumme stimmt nicht: " + name);
			JsonObject modJson = Mods.modJson(daten);
			if (modJson == null) throw new IOException(name + " ist keine Fabric-Mod");
			if (!Mods.passtZumLoader(modJson)) continue;   // braucht einen neueren Fabric Loader: eine ältere Version nehmen
			Path tmp = ordner.resolve(name + ".download");
			Files.write(tmp, daten);
			Files.move(tmp, ziel, StandardCopyOption.REPLACE_EXISTING);
			return name;
		}
		throw new IOException("Braucht einen neueren Fabric Loader, als hier läuft");
	}

	private static String projektName(String projekt) {
		try {
			return str(JsonParser.parseString(holeText(API + "project/" + enc(projekt))).getAsJsonObject(), "title");
		} catch (Exception e) {
			return projekt;
		}
	}

	private static JsonObject primaerDatei(JsonObject version) throws IOException {
		JsonArray dateien = version.getAsJsonArray("files");
		if (dateien == null || dateien.isEmpty()) throw new IOException("Version ohne Datei");
		for (JsonElement e : dateien) {
			if (e.getAsJsonObject().has("primary") && e.getAsJsonObject().get("primary").getAsBoolean()) return e.getAsJsonObject();
		}
		return dateien.get(0).getAsJsonObject();
	}

	// ================================================================ HTTP

	private static final class NichtGefunden extends IOException {
		NichtGefunden(String url) {
			super("Nicht gefunden: " + url);
		}
	}

	private static final Duration WARTEN = Duration.ofSeconds(30);
	private static final Duration SUCHE_WARTEN = Duration.ofSeconds(90);

	private static HttpRequest.Builder anfrage(String url) {
		return anfrage(url, WARTEN);
	}

	private static HttpRequest.Builder anfrage(String url, Duration warten) {
		return HttpRequest.newBuilder(URI.create(url))
				.timeout(warten)
				.header("User-Agent", "Bambus-Client/" + BambusClient.VERSION + " (github.com/Bambus-Client/Bambus-Client)");
	}

	static String holeText(String url) throws IOException {
		return new String(holeBytes(url), StandardCharsets.UTF_8);
	}

	public static byte[] holeBytes(String url) throws IOException {
		return holeBytes(url, WARTEN);
	}

	private static byte[] holeBytes(String url, Duration warten) throws IOException {
		try {
			HttpResponse<byte[]> r = HTTP.send(anfrage(url, warten).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
			if (r.statusCode() == 404) throw new NichtGefunden(url);
			if (r.statusCode() != 200) throw new IOException("Modrinth antwortet mit " + r.statusCode());
			return r.body();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("abgebrochen");
		} catch (IOException e) {
			if (e instanceof NichtGefunden || e.getMessage() != null && e.getMessage().startsWith("Modrinth")) throw e;
			throw new IOException("Modrinth nicht erreichbar");
		}
	}

	static String sha1(byte[] daten) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(daten));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}

	private static String str(JsonObject o, String feld) {
		JsonElement e = o == null ? null : o.get(feld);
		return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
	}
}
