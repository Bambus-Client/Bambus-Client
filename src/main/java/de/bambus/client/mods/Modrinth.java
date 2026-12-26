package de.bambus.client.mods;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.bambus.client.BambusClient;
import de.bambus.mods.FehlendeKlasse;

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
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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

	/** Dateiname (.jar) → Modrinth-Projekt für die Dateien, die Modrinth kennt. */
	public static Map<String, String> projekte(Collection<Mods.Datei> dateien) throws IOException {
		Map<String, String> pruefsummen = new HashMap<>();
		for (Mods.Datei d : dateien) {
			try {
				pruefsummen.put(d.jarName(), sha1(Files.readAllBytes(d.pfad)));
			} catch (IOException ignoriert) {
				// Datei gerade nicht lesbar
			}
		}
		Map<String, String> ergebnis = new HashMap<>();
		if (pruefsummen.isEmpty()) return ergebnis;
		JsonObject anfrage = new JsonObject();
		JsonArray hashes = new JsonArray();
		new HashSet<>(pruefsummen.values()).forEach(hashes::add);
		anfrage.add("hashes", hashes);
		anfrage.addProperty("algorithm", "sha1");
		JsonObject o = JsonParser.parseString(new String(sende(anfrage(API + "version_files", WARTEN)
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(anfrage.toString())).build()), StandardCharsets.UTF_8)).getAsJsonObject();
		pruefsummen.forEach((jar, summe) -> {
			if (o.has(summe)) ergebnis.put(jar, str(o.getAsJsonObject(summe), "project_id"));
		});
		return ergebnis;
	}

	/** Fortschritt beim Hinzufügen (Text für die Anzeige). */
	public interface Fortschritt {
		void melde(String text);
	}

	/**
	 * Was beim Hinzufügen dazukam: {@code dateien} laufen noch nicht (erste = die Mod, Rest = Abhängigkeiten; leer, wenn
	 * alles schon da war), {@code projekte} nennt zu jeder beteiligten Datei ihr Modrinth-Projekt.
	 */
	public record Ergebnis(List<String> dateien, Map<String, String> projekte) {}

	/** Eine ausgewählte Datei: liegt als „.download“ bereit – oder schon fertig im Mods-Ordner. */
	private record Wahl(String name, JsonObject version, JsonObject modJson, boolean schonDa) {}

	/**
	 * Lädt die passende Version einer Mod samt benötigter Abhängigkeiten in den Mods-Ordner. Erst wenn alles
	 * heruntergeladen und geprüft ist, kommt es in den Ordner – scheitert etwas, bleibt nichts Halbes zurück.
	 *
	 * @param bekannt Dateiname (.jar) → Modrinth-Projekt der Mods im Ordner; abgeschaltete schaltet Bambus bei Bedarf ein
	 * @param laufend Projekte, die ohne eigene Datei schon laufen (z. B. in einer anderen Mod eingebaut)
	 */
	public static Ergebnis hinzufuegen(Treffer t, Map<String, String> bekannt, Set<String> laufend, Fortschritt f) throws IOException {
		Path ordner = Mods.ordner();
		Files.createDirectories(ordner);
		Map<String, Mods.Datei> imOrdner = new HashMap<>();
		for (Mods.Datei d : Mods.dateien()) {
			String projekt = bekannt.get(d.jarName());
			if (projekt != null) imOrdner.merge(projekt, d, (a, b) -> Mods.bleibtAn(a) ? a : b);
		}
		Map<String, String> projekte = new LinkedHashMap<>();
		List<Wahl> gewaehlt = new ArrayList<>();
		List<Mods.Datei> einschalten = new ArrayList<>();
		Set<String> schonDa = new LinkedHashSet<>();
		Map<String, List<JsonElement>> verlangt = new HashMap<>();
		List<String> warteschlange = new ArrayList<>(List.of(t.id()));
		Set<String> gesehen = new HashSet<>(Set.of(FABRIC_API));
		List<Path> eingeraeumt = new ArrayList<>();
		boolean fertig = false;
		try {
			while (!warteschlange.isEmpty()) {
				String projekt = warteschlange.remove(0);
				if (!gesehen.add(projekt)) continue;
				boolean abhaengigkeit = !gewaehlt.isEmpty();
				Mods.Datei da = abhaengigkeit ? imOrdner.get(projekt) : null;
				if (da != null && Mods.bleibtAn(da)) {
					schonDa.add(da.jarName());
					continue;
				}
				if (da != null && Mods.passtZumLoader(da.haengtAb) && erfuellt(da.stellt, verlangt)) {
					einschalten.add(da);
					projekte.put(da.jarName(), projekt);
					merke(verlangt, da.haengtAb);
					warteschlange.addAll(abhaengigkeiten(versionZu(da.pfad)));
					continue;
				}
				if (da == null && abhaengigkeit && laufend.contains(projekt)) continue;

				f.melde(abhaengigkeit ? "Prüfe Abhängigkeiten …" : "Suche passende Version …");
				List<JsonObject> kandidaten = passendeVersionen(projekt);
				if (kandidaten.isEmpty()) {
					if (!abhaengigkeit) throw new IOException("Keine Version für Minecraft " + BambusClient.MINECRAFT);
					throw new IOException("Abhängigkeit fehlt für Minecraft " + BambusClient.MINECRAFT + " (" + projektName(projekt) + ")");
				}
				int nr = gewaehlt.size() + 1, von = nr + warteschlange.size();
				Wahl w = waehle(kandidaten, verlangt, ordner, von > 1 ? " (" + nr + "/" + von + ")" : "", f);
				gewaehlt.add(w);
				projekte.put(w.name(), projekt);
				merke(verlangt, haengtAb(w.modJson()));
				warteschlange.addAll(abhaengigkeiten(w.version()));
			}
			for (Wahl w : gewaehlt) {
				if (w.schonDa()) continue;
				Path ziel = ordner.resolve(w.name());
				Files.move(downloadPfad(ordner, w.name()), ziel, StandardCopyOption.REPLACE_EXISTING);
				eingeraeumt.add(ziel);
			}
			for (Mods.Datei d : Mods.dateien()) {   // lag schon da, sollte aber beim Beenden abgeschaltet werden
				if (d.an && gewaehlt.stream().anyMatch(w -> w.schonDa() && w.name().equals(d.jarName()))) einschalten.add(d);
			}
			for (Mods.Datei d : einschalten) Mods.einschalten(d);
			fertig = true;
			for (Path p : eingeraeumt) {   // dieselbe Datei lag abgeschaltet daneben: nicht doppelt behalten
				Path aus = p.resolveSibling(p.getFileName() + ".disabled");
				if (Files.isRegularFile(aus) && Files.mismatch(aus, p) == -1) Files.deleteIfExists(aus);
			}
		} finally {
			for (Wahl w : gewaehlt) if (!w.schonDa()) Files.deleteIfExists(downloadPfad(ordner, w.name()));
			if (!fertig) for (Path p : eingeraeumt) Files.deleteIfExists(p);
		}

		Wahl mod = gewaehlt.get(0);
		List<String> mitgekommen = new ArrayList<>();
		for (Wahl w : gewaehlt) if (w != mod) (w.schonDa() ? schonDa : mitgekommen).add(w.name());
		for (Mods.Datei d : einschalten) if (!d.jarName().equals(mod.name())) schonDa.add(d.jarName());
		Mods.hinzugefuegt(mod.name(), mitgekommen, schonDa);

		// Was jetzt geladen werden soll: Neues und Eingeschaltetes, das noch nicht läuft
		Set<String> dateien = new LinkedHashSet<>();
		boolean neues = !mod.schonDa() || !mitgekommen.isEmpty();
		if (neues) dateien.add(mod.name());
		dateien.addAll(mitgekommen);
		for (Mods.Datei d : einschalten) if (neues || !d.jarName().equals(mod.name())) dateien.add(d.jarName());
		dateien.removeIf(Mods::laeuft);
		return new Ergebnis(new ArrayList<>(dateien), projekte);
	}

	/**
	 * Sucht die Bibliothek, in der diese Klasse steckt, und legt sie samt Abhängigkeiten in den Mods-Ordner: erst die
	 * bekannten Projekte, dann alles, was die Mod dieser Datei bei Modrinth nennt oder in ihrer fabric.mod.json empfiehlt.
	 * Gibt ihren Namen zurück, oder null, wenn keine passt – auch dann, wenn sie längst da ist und trotzdem nicht half.
	 */
	static String holeBibliothek(String klasse, Path modDatei) throws IOException {
		Set<String> kandidaten = new LinkedHashSet<>(FehlendeKlasse.projekte(klasse));
		JsonObject modJson = Mods.modJson(Files.readAllBytes(modDatei));
		for (String feld : List.of("recommends", "suggests")) {
			if (modJson != null && modJson.has(feld) && modJson.get(feld).isJsonObject()) kandidaten.addAll(modJson.getAsJsonObject(feld).keySet());
		}
		kandidaten.addAll(abhaengigkeiten(versionZu(modDatei), Set.of("required", "optional")));
		List<Mods.Datei> an = Mods.dateien().stream().filter(d -> d.an).toList();
		Map<String, String> bekannt = projekte(an);
		for (String k : kandidaten) {
			if (k.equals(FABRIC_API) || k.startsWith("fabric") && !k.startsWith("fabric-language-") && !k.startsWith("fabric-permissions-")) continue;
			List<JsonObject> versionen = passendeVersionen(k);
			if (versionen.isEmpty() || bekannt.containsValue(str(versionen.get(0), "project_id"))) continue;
			if (!FehlendeKlasse.stecktIn(holeBytes(str(primaerDatei(versionen.get(0)), "url")), klasse)) continue;
			String id = str(versionen.get(0), "project_id");
			String name = projektName(id);
			hinzufuegen(new Treffer(id, k, name, "", "", 0, ""), projekte(Mods.dateien()), Set.of(), text -> { });
			return name;
		}
		return null;
	}

	/** Projekte, die diese Version zwingend braucht. */
	private static List<String> abhaengigkeiten(JsonObject version) throws IOException {
		return abhaengigkeiten(version, Set.of("required"));
	}

	private static List<String> abhaengigkeiten(JsonObject version, Set<String> arten) throws IOException {
		List<String> projekte = new ArrayList<>();
		if (version == null || !version.has("dependencies") || !version.get("dependencies").isJsonArray()) return projekte;
		for (JsonElement e : version.getAsJsonArray("dependencies")) {
			JsonObject a = e.getAsJsonObject();
			if (!arten.contains(str(a, "dependency_type"))) continue;
			String id = str(a, "project_id");
			if (id.isEmpty() && !str(a, "version_id").isEmpty()) {
				id = str(JsonParser.parseString(holeText(API + "version/" + enc(str(a, "version_id")))).getAsJsonObject(), "project_id");
			}
			if (!id.isEmpty()) projekte.add(id);
		}
		return projekte;
	}

	/** Die Modrinth-Version, aus der eine Datei stammt – null, wenn Modrinth sie nicht kennt. */
	private static JsonObject versionZu(Path datei) throws IOException {
		try {
			return JsonParser.parseString(holeText(API + "version_file/" + sha1(Files.readAllBytes(datei)) + "?algorithm=sha1")).getAsJsonObject();
		} catch (NichtGefunden e) {
			return null;
		}
	}

	/** So viele Versionen werden höchstens probiert, wenn die neueste nicht passt. */
	private static final int MAX_VERSUCHE = 6;

	/**
	 * Lädt die beste Version herunter, die zum laufenden Fabric Loader passt – und möglichst zu dem, was die anderen
	 * gewählten Mods verlangen (sonst die neueste; die Prüfung vor dem Neustart nennt dann das Problem).
	 */
	private static Wahl waehle(List<JsonObject> kandidaten, Map<String, List<JsonElement>> verlangt, Path ordner, String zaehler, Fortschritt f) throws IOException {
		Wahl notloesung = null;
		byte[] notDaten = null;
		for (int i = 0; i < Math.min(kandidaten.size(), MAX_VERSUCHE); i++) {
			JsonObject datei = primaerDatei(kandidaten.get(i));
			String name = Path.of(str(datei, "filename")).getFileName().toString();
			if (!name.endsWith(".jar")) throw new IOException("Unerwartete Datei: " + name);
			Path ziel = ordner.resolve(name);
			boolean schonDa = Files.isRegularFile(ziel);
			if (!schonDa) f.melde("Lade " + name + zaehler + " …");
			byte[] daten = schonDa ? Files.readAllBytes(ziel) : holeBytes(str(datei, "url"));
			String erwartet = datei.has("hashes") ? str(datei.getAsJsonObject("hashes"), "sha1") : "";
			if (!schonDa && !erwartet.isEmpty() && !erwartet.equalsIgnoreCase(sha1(daten))) throw new IOException("Prüfsumme stimmt nicht: " + name);
			JsonObject modJson = Mods.modJson(daten);
			if (modJson == null) throw new IOException(name + " ist keine Fabric-Mod");
			if (!Mods.passtZumLoader(haengtAb(modJson))) continue;
			Wahl w = new Wahl(name, kandidaten.get(i), modJson, schonDa);
			if (erfuellt(Map.of(str(modJson, "id"), str(modJson, "version")), verlangt)) return bereitlegen(w, daten, ordner);
			if (notloesung == null) {
				notloesung = w;
				notDaten = daten;
			}
		}
		if (notloesung != null) return bereitlegen(notloesung, notDaten, ordner);
		throw new IOException("Braucht einen neueren Fabric Loader, als hier läuft");
	}

	private static Wahl bereitlegen(Wahl w, byte[] daten, Path ordner) throws IOException {
		if (w.schonDa()) return w;
		Path ziel = downloadPfad(ordner, w.name());
		try {
			Files.write(ziel, daten);
		} catch (IOException e) {
			Files.deleteIfExists(ziel);   // z. B. Festplatte voll: keinen Rest liegen lassen
			throw new IOException("Konnte " + w.name() + " nicht speichern");
		}
		return w;
	}

	private static Path downloadPfad(Path ordner, String name) {
		return ordner.resolve(name + ".download");
	}

	private static JsonObject haengtAb(JsonObject modJson) {
		return modJson.has("depends") && modJson.get("depends").isJsonObject() ? modJson.getAsJsonObject("depends") : new JsonObject();
	}

	private static void merke(Map<String, List<JsonElement>> verlangt, JsonObject haengtAb) {
		haengtAb.entrySet().forEach(e -> verlangt.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue()));
	}

	/** Passen diese Mods (Id → Version) zu allen gesammelten Bedingungen? */
	private static boolean erfuellt(Map<String, String> mods, Map<String, List<JsonElement>> verlangt) {
		for (Map.Entry<String, String> m : mods.entrySet()) {
			for (JsonElement bedingung : verlangt.getOrDefault(m.getKey(), List.of())) if (!Mods.passt(bedingung, m.getValue())) return false;
		}
		return true;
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
		return sende(anfrage(url, warten).GET().build());
	}

	private static byte[] sende(HttpRequest anfrage) throws IOException {
		try {
			HttpResponse<byte[]> r = HTTP.send(anfrage, HttpResponse.BodyHandlers.ofByteArray());
			if (r.statusCode() == 404) throw new NichtGefunden(anfrage.uri().toString());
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
