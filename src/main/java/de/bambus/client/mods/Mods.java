package de.bambus.client.mods;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.metadata.ModDependency;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Der Mods-Ordner aus Sicht des laufenden Spiels: welche .jar-Dateien es gibt, was seit dem Start
 * dazukam oder ab- bzw. angeschaltet wurde, und was beim nächsten Start gilt.
 *
 * <p>Neue Mods liegen sofort als .jar im Ordner. Einfache Mods lädt der {@link LiveLader} gleich ins laufende
 * Spiel, alle anderen werden beim nächsten Start geladen. Abschalten heißt umbenennen in „.jar.disabled“;
 * bei geladenen Mods geht das unter Windows erst, wenn Minecraft beendet ist – das erledigt der
 * {@link Neustarter}.</p>
 */
public final class Mods {

	private Mods() {}

	/** Eine Mod-Datei im Mods-Ordner. */
	public static final class Datei {
		public final Path pfad;
		public final String id, name, version, beschreibung;
		/** Liegt als .jar da (nicht .jar.disabled). */
		public final boolean an;
		/** Mod-Ids, die diese Datei mitbringt: eigene Id, „provides“ und eingebettete Jars (mit Version). */
		final Map<String, String> stellt = new LinkedHashMap<>();
		final JsonObject haengtAb, bricht;
		/** PNG-Symbol aus der Jar (oder null). */
		public final byte[] icon;

		Datei(Path pfad, JsonObject json, byte[] icon, Map<String, String> eingebettet) {
			this.pfad = pfad;
			this.an = pfad.getFileName().toString().endsWith(".jar");
			String datei = basis(pfad.getFileName().toString());
			this.id = json == null ? datei : text(json, "id", datei);
			this.name = json == null ? datei : text(json, "name", id);
			this.version = json == null ? "" : text(json, "version", "");
			this.beschreibung = json == null ? "" : text(json, "description", "");
			this.haengtAb = json != null && json.has("depends") && json.get("depends").isJsonObject() ? json.getAsJsonObject("depends") : new JsonObject();
			this.bricht = json != null && json.has("breaks") && json.get("breaks").isJsonObject() ? json.getAsJsonObject("breaks") : new JsonObject();
			this.icon = icon;
			stellt.put(id, version);
			if (json != null && json.has("provides") && json.get("provides").isJsonArray()) {
				for (JsonElement e : json.getAsJsonArray("provides")) stellt.putIfAbsent(e.getAsString(), version);
			}
			eingebettet.forEach(stellt::putIfAbsent);
		}

		/** Dateiname ohne „.disabled“. */
		public String jarName() {
			return basis(pfad.getFileName().toString()) + ".jar";
		}
	}

	/** Wie eine Datei gerade zum Stand beim Spielstart steht. */
	public enum Zustand {
		/** Geladen und bleibt an. */
		AKTIV,
		/** Seit dem Start dazugekommen und ohne Neustart geladen. */
		LIVE,
		/** Seit dem Start dazugekommen – wird beim nächsten Start geladen. */
		NEU,
		/** War schon beim Start aus. */
		AUS,
		/** Geladen, wird beim Beenden abgeschaltet. */
		WIRD_AUS,
		/** War beim Start aus, ist wieder eingeschaltet. */
		WIRD_AN
	}

	/** Dateinamen (.jar), die beim Spielstart aktiv bzw. ausgeschaltet (.jar.disabled) waren. */
	private static final Set<String> START_AN = new HashSet<>(), START_AUS = new HashSet<>();
	/** Geladene Mods, die beim Beenden abgeschaltet werden (Dateinamen .jar). */
	private static final Set<String> AUS = new LinkedHashSet<>();
	/** Ohne Neustart geladene Dateien (.jar). */
	private static final Set<String> LIVE = new HashSet<>();
	/** Datei (.jar) → warum sie erst nach einem Neustart läuft. */
	private static final Map<String, List<String>> GRUND = new HashMap<>();
	/** Mods mit neuen Inhalten, die auf das Hauptmenü warten: gewählte Datei → alle Dateien (samt Abhängigkeiten). */
	private static final Map<String, List<String>> WARTET = new LinkedHashMap<>();
	/** Neu hinzugefügt → Abhängigkeiten, die dafür mitgekommen sind. */
	private static final Map<String, List<String>> MITGEBRACHT = new LinkedHashMap<>();
	/** Gelesene Dateien: Schlüssel Name|Größe|Zeit. */
	private static final Map<String, Datei> CACHE = new HashMap<>();
	/** Die Änderungen wurden schon an einen Neustarter übergeben. */
	private static volatile boolean uebergeben;

	// ================================================================ Orte

	/** Der Mods-Ordner, den Fabric beim Start gelesen hat. */
	public static Path ordner() {
		String eigen = System.getProperty("fabric.modsFolder");
		if (eigen != null && !eigen.isBlank()) return Path.of(eigen).toAbsolutePath();
		return FabricLoader.getInstance().getGameDir().resolve("mods").toAbsolutePath();
	}

	/** Arbeitsordner für den Neustart (Helfer, Notizen, Kopie der Native-Bibliotheken). */
	static Path arbeitsOrdner() {
		return FabricLoader.getInstance().getConfigDir().resolve("bambus").resolve("neustart").toAbsolutePath();
	}

	/** config/bambus-mods.json des Bambus Launchers (liegt bei anderen Minecraft-Versionen zwei Ebenen höher). */
	static Path launcherDatei() {
		Path spiel = FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
		for (Path p = spiel; p != null && spiel.getNameCount() - p.getNameCount() <= 2; p = p.getParent()) {
			Path d = p.resolve("config").resolve("bambus-mods.json");
			if (Files.isRegularFile(d)) return d;
		}
		return null;
	}

	/** Dateien, die der Bambus Launcher selbst in den Mods-Ordner gelegt hat (er würde sie sonst wieder herstellen). */
	static Set<String> vomLauncher() {
		Set<String> s = new HashSet<>();
		Path d = launcherDatei();
		if (d == null) return s;
		try {
			JsonObject o = JsonParser.parseString(Files.readString(d)).getAsJsonObject();
			for (Map.Entry<String, JsonElement> e : o.entrySet()) {
				if (!e.getKey().startsWith("installiert") || !e.getValue().isJsonObject()) continue;
				for (Map.Entry<String, JsonElement> f : e.getValue().getAsJsonObject().entrySet()) {
					if (f.getValue().isJsonPrimitive()) s.add(f.getValue().getAsString());
				}
			}
		} catch (Exception ignoriert) {
			// ohne Launcher-Liste gelten alle Dateien als eigene
		}
		return s;
	}

	// ================================================================ Stand beim Start

	/** Beim Spielstart: merken, welche Mods geladen wurden. */
	public static void beimStart() {
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(ordner())) {
			for (Path p : ds) {
				String n = p.getFileName().toString();
				if (n.endsWith(".jar")) START_AN.add(n);
				else if (n.endsWith(".jar.disabled")) START_AUS.add(basis(n) + ".jar");
			}
		} catch (IOException ignoriert) {
			// kein Mods-Ordner
		}
	}

	// ================================================================ Dateien

	/** Alle Mod-Dateien im Mods-Ordner (.jar und .jar.disabled), nach Name sortiert. */
	public static synchronized List<Datei> dateien() {
		List<Datei> l = new ArrayList<>();
		Set<String> gesehen = new HashSet<>();
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(ordner())) {
			for (Path p : ds) {
				String n = p.getFileName().toString();
				if (!(n.endsWith(".jar") || n.endsWith(".jar.disabled")) || !Files.isRegularFile(p)) continue;
				String schluessel = n + "|" + Files.size(p) + "|" + Files.getLastModifiedTime(p).toMillis();
				gesehen.add(schluessel);
				Datei d = CACHE.get(schluessel);
				if (d == null) {
					d = lies(p);
					CACHE.put(schluessel, d);
				}
				l.add(d);
			}
		} catch (IOException ignoriert) {
			// Ordner fehlt
		}
		CACHE.keySet().retainAll(gesehen);
		l.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
		return l;
	}

	private static Datei lies(Path p) {
		try {
			byte[] jar = Files.readAllBytes(p);
			JsonObject json = modJson(jar);
			Map<String, String> eingebettet = new LinkedHashMap<>();
			byte[] icon = null;
			String iconPfad = json == null || !json.has("icon") || !json.get("icon").isJsonPrimitive() ? null : json.get("icon").getAsString();
			if (iconPfad != null && iconPfad.startsWith("/")) iconPfad = iconPfad.substring(1);
			try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
				ZipEntry e;
				while ((e = zip.getNextEntry()) != null) {
					String n = e.getName();
					if (n.startsWith("META-INF/jars/") && n.endsWith(".jar")) {
						JsonObject innen = modJson(zip.readAllBytes());
						if (innen != null && innen.has("id")) {
							eingebettet.putIfAbsent(innen.get("id").getAsString(), text(innen, "version", ""));
							if (innen.has("provides") && innen.get("provides").isJsonArray()) {
								for (JsonElement pr : innen.getAsJsonArray("provides")) eingebettet.putIfAbsent(pr.getAsString(), text(innen, "version", ""));
							}
						}
					} else if (n.equals(iconPfad) && n.endsWith(".png")) {
						icon = zip.readAllBytes();
					}
				}
			}
			return new Datei(p, json, icon, eingebettet);
		} catch (Exception e) {
			return new Datei(p, null, null, Map.of());
		}
	}

	/** fabric.mod.json aus einer Jar (oder null, wenn es keine Fabric-Mod ist). */
	static JsonObject modJson(byte[] jar) throws IOException {
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
			ZipEntry e;
			while ((e = zip.getNextEntry()) != null) {
				if (e.getName().equals("fabric.mod.json")) {
					return JsonParser.parseString(new String(zip.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
				}
			}
		}
		return null;
	}

	// ================================================================ Zustand

	public static synchronized Zustand zustand(Datei d) {
		String jar = d.jarName();
		if (LIVE.contains(jar)) return d.an && !AUS.contains(jar) ? Zustand.LIVE : Zustand.WIRD_AUS;
		boolean warAn = START_AN.contains(jar);
		if (d.an) {
			if (!warAn) return START_AUS.contains(jar) ? Zustand.WIRD_AN : Zustand.NEU;
			return AUS.contains(jar) ? Zustand.WIRD_AUS : Zustand.AKTIV;
		}
		return warAn ? Zustand.WIRD_AUS : Zustand.AUS;
	}

	/** Bambus selbst und die Fabric API bleiben immer an. */
	public static boolean geschuetzt(Datei d) {
		return d.id.equals("bambus") || d.id.equals("fabric-api") || d.id.equals("fabricloader");
	}

	/** Anzahl der Änderungen, die erst nach einem Neustart gelten. */
	public static synchronized int aenderungen() {
		int n = 0;
		for (Datei d : dateien()) {
			Zustand z = zustand(d);
			if (z != Zustand.AKTIV && z != Zustand.LIVE && z != Zustand.AUS) n++;
		}
		return n;
	}

	/** Mod an- oder ausschalten (je nach Zustand). Gibt eine Fehlermeldung zurück oder null. */
	public static synchronized String umschalten(Datei d) {
		if (geschuetzt(d)) return d.name + " bleibt immer an";
		String jar = d.jarName();
		try {
			switch (zustand(d)) {
				case AKTIV, LIVE -> AUS.add(jar);
				case WIRD_AUS -> {
					AUS.remove(jar);
					if (!d.an) Files.move(d.pfad, d.pfad.resolveSibling(jar), StandardCopyOption.REPLACE_EXISTING);
				}
				case AUS -> Files.move(d.pfad, d.pfad.resolveSibling(jar), StandardCopyOption.REPLACE_EXISTING);
				case WIRD_AN -> Files.move(d.pfad, d.pfad.resolveSibling(jar + ".disabled"), StandardCopyOption.REPLACE_EXISTING);
				case NEU -> entferne(d);
			}
			uebergeben = false;
			return null;
		} catch (IOException e) {
			return "Konnte " + d.name + " nicht ändern: " + e.getMessage();
		}
	}

	/** Neu hinzugefügte Mod wieder löschen – samt der Abhängigkeiten, die nur für sie mitgekommen sind. */
	private static void entferne(Datei d) throws IOException {
		String jar = d.jarName();
		Files.deleteIfExists(d.pfad);
		List<String> mit = MITGEBRACHT.remove(jar);
		if (mit == null) return;
		Set<String> nochGebraucht = new HashSet<>();
		for (List<String> l : MITGEBRACHT.values()) nochGebraucht.addAll(l);
		for (String m : mit) {
			if (!nochGebraucht.contains(m) && !START_AN.contains(m)) Files.deleteIfExists(ordner().resolve(m));
		}
	}

	/** Nach einem Download: diese Dateien kamen gemeinsam (erste = gewählte Mod, Rest = Abhängigkeiten). */
	static synchronized void hinzugefuegt(List<String> dateien) {
		if (dateien.isEmpty()) return;
		MITGEBRACHT.put(dateien.get(0), new ArrayList<>(dateien.subList(1, dateien.size())));
		uebergeben = false;
	}

	/** Diese Dateien laufen jetzt – ohne Neustart geladen. */
	static synchronized void live(Collection<String> jars) {
		LIVE.addAll(jars);
		GRUND.keySet().removeAll(jars);
		WARTET.keySet().removeAll(jars);
	}

	/** Merken, warum eine Datei erst nach einem Neustart läuft. */
	static synchronized void neustartNoetig(String jar, List<String> gruende) {
		GRUND.put(jar, List.copyOf(gruende));
		WARTET.remove(jar);
	}

	/** Diese Dateien bringen neue Inhalte mit und laden, sobald das Hauptmenü offen ist. */
	static synchronized void imMenue(List<String> dateien, List<String> gruende) {
		GRUND.put(dateien.get(0), List.copyOf(gruende));
		WARTET.put(dateien.get(0), List.copyOf(dateien));
	}

	/** Warten Mods auf das Hauptmenü? */
	public static synchronized boolean wartetEtwas() {
		return !WARTET.isEmpty();
	}

	/** Alle wartenden Gruppen (erste Datei = gewählte Mod); sie gelten danach nicht mehr als wartend. */
	static synchronized List<List<String>> wartende() {
		List<List<String>> l = new ArrayList<>(WARTET.values());
		WARTET.clear();
		return l;
	}

	/** Welche neuen Inhalte eine wartende Mod mitbringt (wie bei der Prüfung gemerkt). */
	static synchronized List<String> inhalte(String jar) {
		List<String> g = GRUND.get(jar);
		return g == null || g.isEmpty() ? List.of("neue Inhalte") : g;
	}

	/** Lädt diese Datei, sobald das Hauptmenü offen ist (statt nach einem Neustart)? */
	public static synchronized boolean wartetAufMenue(Datei d) {
		return WARTET.containsKey(d.jarName());
	}

	/** Warum die Datei erst nach einem Neustart läuft (leer, wenn unbekannt). */
	public static synchronized List<String> neustartGrund(Datei d) {
		return GRUND.getOrDefault(d.jarName(), List.of());
	}

	// ================================================================ Vorab-Prüfung

	private static final Set<String> EINGEBAUT = Set.of("minecraft", "java", "fabricloader", "mixinextras");

	/**
	 * Prüft den Stand nach dem Neustart: fehlen Abhängigkeiten, passen Versionen nicht, gibt es eine Mod doppelt
	 * oder bricht eine Mod eine andere? Liefert verständliche Meldungen (leer = alles in Ordnung).
	 */
	public static synchronized List<String> pruefe() {
		List<String> probleme = new ArrayList<>();
		List<Datei> alle = dateien();
		Set<Path> wegfallend = new HashSet<>();
		for (Datei d : alle) if (zustand(d) == Zustand.WIRD_AUS) wegfallend.add(d.pfad.resolveSibling(d.jarName()));

		// Was nach dem Neustart da ist: geladene Mods (außer abgeschalteten) + neue Dateien
		Map<String, String> da = new HashMap<>();
		Map<String, String> herkunft = new HashMap<>();
		for (ModContainer m : FabricLoader.getInstance().getAllMods()) {
			Path wurzel = wurzelDatei(m);
			if (wurzel != null && wegfallend.contains(wurzel)) continue;
			da.put(m.getMetadata().getId(), m.getMetadata().getVersion().getFriendlyString());
			for (String p : m.getMetadata().getProvides()) da.putIfAbsent(p, m.getMetadata().getVersion().getFriendlyString());
			if (wurzel != null) herkunft.put(m.getMetadata().getId(), wurzel.getFileName().toString());
		}
		List<Datei> neu = new ArrayList<>();
		for (Datei d : alle) {
			Zustand z = zustand(d);
			if (z != Zustand.NEU && z != Zustand.WIRD_AN) continue;
			neu.add(d);
			if (da.containsKey(d.id) && !EINGEBAUT.contains(d.id)) {
				String andere = herkunft.getOrDefault(d.id, "");
				probleme.add(d.name + " ist doppelt" + (andere.isEmpty() ? "" : " (auch " + andere + ")"));
			}
		}
		for (Datei d : neu) d.stellt.forEach(da::putIfAbsent);

		// Abhängigkeiten der neuen Dateien
		for (Datei d : neu) {
			for (Map.Entry<String, JsonElement> e : d.haengtAb.entrySet()) {
				String id = e.getKey();
				String vorhanden = da.get(id);
				if (vorhanden == null) probleme.add(d.name + " braucht " + id);
				else if (!passt(e.getValue(), vorhanden)) probleme.add(d.name + " braucht " + id + " " + bedingung(e.getValue()) + " (da ist " + vorhanden + ")");
			}
			for (Map.Entry<String, JsonElement> e : d.bricht.entrySet()) {
				String vorhanden = da.get(e.getKey());
				if (vorhanden != null && passt(e.getValue(), vorhanden)) probleme.add(d.name + " verträgt sich nicht mit " + e.getKey());
			}
		}
		// Geladene Mods, denen eine abgeschaltete Mod fehlen würde
		if (!wegfallend.isEmpty()) {
			for (ModContainer m : FabricLoader.getInstance().getAllMods()) {
				Path wurzel = wurzelDatei(m);
				if (wurzel != null && wegfallend.contains(wurzel)) continue;
				for (ModDependency abh : m.getMetadata().getDependencies()) {
					if (abh.getKind() != ModDependency.Kind.DEPENDS || da.containsKey(abh.getModId())) continue;
					probleme.add(m.getMetadata().getName() + " braucht " + abh.getModId());
				}
			}
		}
		return new ArrayList<>(new LinkedHashSet<>(probleme));
	}

	/** Die .jar im Mods-Ordner, aus der eine geladene Mod stammt (eingebettete: die äußere Datei). */
	static Path wurzelDatei(ModContainer m) {
		ModContainer c = m;
		for (int i = 0; i < 4 && c.getOrigin().getKind() == ModOrigin.Kind.NESTED; i++) {
			ModContainer eltern = FabricLoader.getInstance().getModContainer(c.getOrigin().getParentModId()).orElse(null);
			if (eltern == null) return null;
			c = eltern;
		}
		if (c.getOrigin().getKind() != ModOrigin.Kind.PATH) return null;
		for (Path p : c.getOrigin().getPaths()) {
			if (p.getFileName() != null && p.getFileName().toString().endsWith(".jar")) return p.toAbsolutePath().normalize();
		}
		return null;
	}

	/** Läuft der Fabric Loader, den diese Mod verlangt? (Ohne Angabe: ja.) */
	static boolean passtZumLoader(JsonObject modJson) {
		if (!modJson.has("depends") || !modJson.get("depends").isJsonObject()) return true;
		JsonElement bedingung = modJson.getAsJsonObject("depends").get("fabricloader");
		String laeuft = FabricLoader.getInstance().getModContainer("fabricloader").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse(null);
		return bedingung == null || laeuft == null || passt(bedingung, laeuft);
	}

	private static boolean passt(JsonElement bedingung, String version) {
		try {
			Version v = Version.parse(version);
			if (bedingung.isJsonArray()) {
				for (JsonElement e : bedingung.getAsJsonArray()) if (VersionPredicate.parse(e.getAsString()).test(v)) return true;
				return bedingung.getAsJsonArray().isEmpty();
			}
			return VersionPredicate.parse(bedingung.getAsString()).test(v);
		} catch (Exception e) {
			return true;   // unlesbare Versionen nicht als Fehler melden – Fabric entscheidet beim Start
		}
	}

	private static String bedingung(JsonElement e) {
		if (!e.isJsonArray()) return e.getAsString();
		List<String> l = new ArrayList<>();
		for (JsonElement x : e.getAsJsonArray()) l.add(x.getAsString());
		return String.join(" oder ", l);
	}

	// ================================================================ Anwenden

	/** Umbenennungen, die nach dem Beenden nötig sind: {von, nach, Name}. */
	static synchronized List<String[]> umbenennungen() {
		List<String[]> l = new ArrayList<>();
		for (Datei d : dateien()) {
			if (d.an && AUS.contains(d.jarName())) {
				l.add(new String[]{d.pfad.toString(), d.pfad.resolveSibling(d.jarName() + ".disabled").toString(), d.name});
			}
		}
		return l;
	}

	/** Neue oder wieder eingeschaltete Dateien: {Pfad, Name} (für das Zurücknehmen nach einem Absturz). */
	static synchronized List<String[]> neueDateien() {
		List<String[]> l = new ArrayList<>();
		for (Datei d : dateien()) {
			Zustand z = zustand(d);
			if (z == Zustand.NEU || z == Zustand.WIRD_AN) l.add(new String[]{d.pfad.toString(), d.name});
		}
		return l;
	}

	/**
	 * Abgeschaltete Dateien, die der Bambus Launcher verwaltet, als Wunsch für ihn hinterlegen – sonst würde er sie
	 * beim nächsten SPIELEN wieder herunterladen. Er schaltet sie dann im aktiven Profil ab.
	 */
	static synchronized void wuenscheFuerLauncher(Collection<String[]> umbenennungen) {
		Path d = launcherDatei();
		if (d == null || umbenennungen.isEmpty()) return;
		Set<String> verwaltet = vomLauncher();
		Path wunsch = d.resolveSibling("bambus-mod-wuensche.json");
		try {
			JsonObject o = Files.isRegularFile(wunsch) ? JsonParser.parseString(Files.readString(wunsch)).getAsJsonObject() : new JsonObject();
			JsonArray aus = o.has("aus") && o.get("aus").isJsonArray() ? o.getAsJsonArray("aus") : new JsonArray();
			for (String[] u : umbenennungen) {
				String name = Path.of(u[0]).getFileName().toString();
				if (verwaltet.contains(name) && !aus.contains(new com.google.gson.JsonPrimitive(name))) aus.add(name);
			}
			if (aus.isEmpty()) return;
			o.add("aus", aus);
			Files.writeString(wunsch, o.toString());
		} catch (Exception ignoriert) {
			// dann schaltet der Launcher die Mod beim nächsten Start wieder ein – kein Schaden
		}
	}

	static boolean uebergeben() {
		return uebergeben;
	}

	static void setzeUebergeben() {
		uebergeben = true;
	}

	/** Gibt es Abschaltungen, die nach dem Beenden noch erledigt werden müssen? */
	static synchronized boolean offeneUmbenennungen() {
		return !AUS.isEmpty() && !umbenennungen().isEmpty();
	}

	// ================================================================ Hilfen

	static String basis(String dateiname) {
		String n = dateiname;
		if (n.endsWith(".disabled")) n = n.substring(0, n.length() - ".disabled".length());
		if (n.toLowerCase(Locale.ROOT).endsWith(".jar")) n = n.substring(0, n.length() - 4);
		return n;
	}

	private static String text(JsonObject o, String feld, String standard) {
		JsonElement e = o.get(feld);
		return e != null && e.isJsonPrimitive() ? e.getAsString() : standard;
	}
}
