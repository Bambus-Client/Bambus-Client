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
import java.util.Collections;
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

public final class Mods {

	private Mods() {}

	public static final class Datei {
		public final Path pfad;
		public final String id, name, version, beschreibung;
		public final boolean an;
		final Map<String, String> stellt = new LinkedHashMap<>();
		final JsonObject haengtAb, bricht;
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

		public String jarName() {
			return basis(pfad.getFileName().toString()) + ".jar";
		}
	}

	public enum Zustand {
		AKTIV,
		LIVE,
		NEU,
		AUS,
		WIRD_AUS,
		WIRD_AN
	}

	private static final Set<String> START_AN = new HashSet<>(), START_AUS = new HashSet<>();
	private static final Set<String> AUS = new LinkedHashSet<>();
	private static final Set<String> LIVE = new HashSet<>();
	private static final Map<String, List<String>> GRUND = new HashMap<>();
	private static final Map<String, List<String>> WARTET = new LinkedHashMap<>();
	private static final Map<String, List<String>> SPAETER = new LinkedHashMap<>();
	private static final Set<String> UNGEPRUEFT = new LinkedHashSet<>();
	private static final Map<String, Set<String>> BRAUCHT = new LinkedHashMap<>();
	private static final Set<String> MITGEKOMMEN = new HashSet<>();
	private static final Map<String, Datei> CACHE = new HashMap<>();
	private static volatile boolean uebergeben;

	public static Path ordner() {
		String eigen = System.getProperty("fabric.modsFolder");
		if (eigen != null && !eigen.isBlank()) return Path.of(eigen).toAbsolutePath();
		return FabricLoader.getInstance().getGameDir().resolve("mods").toAbsolutePath();
	}

	static Path arbeitsOrdner() {
		return FabricLoader.getInstance().getConfigDir().resolve("bambus").resolve("neustart").toAbsolutePath();
	}

	static Path launcherDatei() {
		Path spiel = FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
		for (Path p = spiel; p != null && spiel.getNameCount() - p.getNameCount() <= 2; p = p.getParent()) {
			Path d = p.resolve("config").resolve("bambus-mods.json");
			if (Files.isRegularFile(d)) return d;
		}
		return null;
	}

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
		}
		return s;
	}

	public static void beimStart() {
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(ordner())) {
			for (Path p : ds) {
				String n = p.getFileName().toString();
				if (n.endsWith(".jar")) START_AN.add(n);
				else if (n.endsWith(".jar.disabled")) START_AUS.add(basis(n) + ".jar");
			}
		} catch (IOException ignoriert) {
		}
		for (String n : Hintergrund.ausgelassen()) if (START_AN.remove(n)) START_AUS.add(n);
	}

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

	public static synchronized Zustand zustand(Datei d) {
		String jar = d.jarName();
		if (LIVE.contains(jar)) return d.an && !AUS.contains(jar) ? Zustand.LIVE : Zustand.WIRD_AUS;
		boolean warAn = START_AN.contains(jar);
		if (d.an) {
			if (AUS.contains(jar)) return Zustand.WIRD_AUS;
			if (!warAn) return START_AUS.contains(jar) ? Zustand.WIRD_AN : Zustand.NEU;
			return Zustand.AKTIV;
		}
		return warAn ? Zustand.WIRD_AUS : Zustand.AUS;
	}

	public static boolean geschuetzt(Datei d) {
		return d.id.equals("bambus") || d.id.equals("fabric-api") || d.id.equals("fabricloader");
	}

	public static synchronized int aenderungen() {
		int n = 0;
		for (Datei d : dateien()) {
			Zustand z = zustand(d);
			if (z != Zustand.AKTIV && z != Zustand.LIVE && z != Zustand.AUS) n++;
		}
		return n;
	}

	public static synchronized String umschalten(Datei d) {
		if (geschuetzt(d)) return d.name + " bleibt immer an";
		Hintergrund.verwerfen();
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
			geaendert();
			return null;
		} catch (IOException e) {
			return "Konnte " + d.name + " nicht ändern: " + e.getMessage();
		}
	}

	private static void entferne(Datei d) throws IOException {
		String jar = d.jarName();
		Files.deleteIfExists(d.pfad);
		vergiss(jar);
		Set<String> mit = BRAUCHT.remove(jar);
		if (mit == null) return;
		for (Datei m : entbehrlich(mit)) {
			Files.deleteIfExists(m.pfad);
			vergiss(m.jarName());
		}
	}

	private static void vergiss(String jar) {
		GRUND.remove(jar);
		WARTET.remove(jar);
		SPAETER.remove(jar);
		MITGEKOMMEN.remove(jar);
	}

	private static Collection<Datei> entbehrlich(Set<String> abhaengigkeiten) {
		Map<String, Datei> weg = new LinkedHashMap<>();
		List<Datei> bleibt = new ArrayList<>();
		for (Datei d : dateien()) {
			String jar = d.jarName();
			boolean gebraucht = BRAUCHT.values().stream().anyMatch(l -> l.contains(jar));
			if (abhaengigkeiten.contains(jar) && MITGEKOMMEN.contains(jar) && !gebraucht && zustand(d) == Zustand.NEU) weg.put(jar, d);
			else bleibt.add(d);
		}
		for (int i = 0; i < bleibt.size(); i++) {
			Set<String> ids = bleibt.get(i).haengtAb.keySet();
			for (Datei d : new ArrayList<>(weg.values())) {
				if (Collections.disjoint(d.stellt.keySet(), ids)) continue;
				weg.remove(d.jarName());
				bleibt.add(d);
			}
		}
		return weg.values();
	}

	static synchronized void hinzugefuegt(String jar, Collection<String> mitgekommen, Collection<String> schonDa) {
		Set<String> braucht = BRAUCHT.computeIfAbsent(jar, k -> new LinkedHashSet<>());
		braucht.addAll(mitgekommen);
		braucht.addAll(schonDa);
		MITGEKOMMEN.addAll(mitgekommen);
		geaendert();
	}

	static synchronized boolean bleibtAn(Datei d) {
		return d.an && !AUS.contains(d.jarName());
	}

	static synchronized boolean laeuft(String jar) {
		return START_AN.contains(jar) || LIVE.contains(jar);
	}

	static synchronized void einschalten(Datei d) throws IOException {
		AUS.remove(d.jarName());
		if (!d.an) Files.move(d.pfad, d.pfad.resolveSibling(d.jarName()), StandardCopyOption.REPLACE_EXISTING);
		geaendert();
	}

	static synchronized void live(Collection<String> jars) {
		LIVE.addAll(jars);
		GRUND.keySet().removeAll(jars);
		WARTET.keySet().removeAll(jars);
		SPAETER.keySet().removeAll(jars);
		nochmalPruefen();
	}

	static synchronized void neustartNoetig(String jar, List<String> gruende) {
		GRUND.put(jar, List.copyOf(gruende));
		WARTET.remove(jar);
		SPAETER.remove(jar);
	}

	static synchronized void spaeterPruefen(List<String> dateien) {
		SPAETER.put(dateien.get(0), List.copyOf(dateien));
	}

	static synchronized void nochmalPruefen() {
		UNGEPRUEFT.addAll(SPAETER.keySet());
	}

	static synchronized void passtNicht(String jar, String grund) {
		neustartNoetig(jar, List.of(grund));
		AUS.add(jar);
		geaendert();
	}

	public static synchronized boolean wirdAus(String jar) {
		return AUS.contains(jar);
	}

	static synchronized void imMenue(List<String> dateien, List<String> gruende) {
		GRUND.put(dateien.get(0), List.copyOf(gruende));
		WARTET.put(dateien.get(0), List.copyOf(dateien));
	}

	public static synchronized boolean wartetEtwas() {
		return !WARTET.isEmpty();
	}

	static synchronized List<String> naechsteGruppe() {
		if (!WARTET.isEmpty()) return WARTET.remove(WARTET.keySet().iterator().next());
		while (!UNGEPRUEFT.isEmpty()) {
			String jar = UNGEPRUEFT.iterator().next();
			UNGEPRUEFT.remove(jar);
			List<String> gruppe = SPAETER.get(jar);
			if (gruppe != null && !AUS.contains(jar) && gruppe.stream().allMatch(n -> Files.isRegularFile(ordner().resolve(n)))) return gruppe;
		}
		return null;
	}

	public static synchronized boolean wartetAufMenue(Datei d) {
		return WARTET.containsKey(d.jarName());
	}

	public static synchronized List<String> neustartGrund(Datei d) {
		return GRUND.getOrDefault(d.jarName(), List.of());
	}

	private static final Set<String> EINGEBAUT = Set.of("minecraft", "java", "fabricloader", "mixinextras");

	public static synchronized List<String> pruefe() {
		List<String> probleme = new ArrayList<>();
		List<Datei> alle = dateien();
		Set<Path> wegfallend = new HashSet<>();
		for (Datei d : alle) if (zustand(d) == Zustand.WIRD_AUS) wegfallend.add(d.pfad.resolveSibling(d.jarName()));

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
		for (ModContainer m : FabricLoader.getInstance().getAllMods()) {
			Path wurzel = wurzelDatei(m);
			if (wurzel != null && wegfallend.contains(wurzel)) continue;
			for (ModDependency abh : m.getMetadata().getDependencies()) {
				String id = abh.getModId();
				if (abh.getKind() == ModDependency.Kind.DEPENDS && !wegfallend.isEmpty() && !da.containsKey(id)) {
					probleme.add(m.getMetadata().getName() + " braucht " + id);
				} else if (abh.getKind() == ModDependency.Kind.BREAKS) {
					for (Datei d : neu) {
						if (d.stellt.containsKey(id) && trifft(abh, d.stellt.get(id))) probleme.add(m.getMetadata().getName() + " verträgt sich nicht mit " + d.name);
					}
				}
			}
		}
		return new ArrayList<>(new LinkedHashSet<>(probleme));
	}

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

	static boolean passtZumLoader(JsonObject haengtAb) {
		JsonElement bedingung = haengtAb.get("fabricloader");
		String laeuft = FabricLoader.getInstance().getModContainer("fabricloader").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse(null);
		return bedingung == null || laeuft == null || passt(bedingung, laeuft);
	}

	private static boolean trifft(ModDependency bedingung, String version) {
		try {
			return bedingung.matches(Version.parse(version));
		} catch (Exception e) {
			return false;
		}
	}

	static boolean passt(JsonElement bedingung, String version) {
		try {
			Version v = Version.parse(version);
			if (bedingung.isJsonArray()) {
				for (JsonElement e : bedingung.getAsJsonArray()) if (VersionPredicate.parse(e.getAsString()).test(v)) return true;
				return bedingung.getAsJsonArray().isEmpty();
			}
			return VersionPredicate.parse(bedingung.getAsString()).test(v);
		} catch (Exception e) {
			return true;
		}
	}

	private static String bedingung(JsonElement e) {
		if (!e.isJsonArray()) return e.getAsString();
		List<String> l = new ArrayList<>();
		for (JsonElement x : e.getAsJsonArray()) l.add(x.getAsString());
		return String.join(" oder ", l);
	}

	static synchronized List<String[]> umbenennungen() {
		List<String[]> l = new ArrayList<>();
		for (Datei d : dateien()) {
			if (d.an && AUS.contains(d.jarName())) {
				l.add(new String[]{d.pfad.toString(), d.pfad.resolveSibling(d.jarName() + ".disabled").toString(), d.name});
			}
		}
		return l;
	}

	static synchronized List<String[]> neueDateien() {
		List<String[]> l = new ArrayList<>();
		for (Datei d : dateien()) {
			Zustand z = zustand(d);
			if (z == Zustand.NEU || z == Zustand.WIRD_AN || z == Zustand.LIVE) l.add(new String[]{d.pfad.toString(), d.name});
		}
		return l;
	}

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
		}
	}

	private static void geaendert() {
		uebergeben = false;
		Hintergrund.verwerfen();
	}

	static synchronized List<String> abschaltIds() {
		List<String> ids = new ArrayList<>();
		List<Datei> alle = dateien();
		for (Datei d : alle) {
			if (!d.an || zustand(d) != Zustand.WIRD_AUS) continue;
			Datei statt = alle.stream().filter(x -> x.an && zustand(x) != Zustand.WIRD_AUS && x.id.equals(d.id)).findFirst().orElse(null);
			if (statt == null) ids.add(d.id);
			else if (!neuer(statt.version, d.version)) return null;
		}
		return ids;
	}

	private static boolean neuer(String a, String b) {
		try {
			return Version.parse(a).compareTo(Version.parse(b)) > 0;
		} catch (Exception e) {
			return false;
		}
	}

	static boolean uebergeben() {
		return uebergeben;
	}

	static void setzeUebergeben(boolean ja) {
		uebergeben = ja;
	}

	static synchronized boolean offeneUmbenennungen() {
		return !AUS.isEmpty() && !umbenennungen().isEmpty();
	}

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
