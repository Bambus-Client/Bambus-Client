package de.bambus.launcher;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Mods-Verwaltung: Profile, empfohlene Mods (FPS-Boost, Mod Menu), Mods von Modrinth und CurseForge
 * und eigene .jar-Dateien.
 *
 * Profile (wie in der Modrinth-App): Jedes Profil hat seine eigene Mod-Auswahl. Beim SPIELEN wird der
 * Mods-Ordner auf den Stand des aktiven Profils gebracht. Eigene .jar-Dateien gelten für alle Profile.
 *
 * Alles kommt direkt von Modrinth bzw. CurseForge (offizielle Download-Adressen der Mod-Autoren) – der
 * Launcher liefert keine fremden Mods mit. CurseForge verlangt einen eigenen API-Schlüssel
 * (kostenlos unter console.curseforge.com); ohne Schlüssel bleibt nur Modrinth.
 * Einstellungen und die Liste der von Bambus verwalteten Dateien liegen in config/bambus-mods.json
 * (eigene Datei, damit die Mod-Konfiguration bambus.json unberührt bleibt).
 */
final class ModVerwaltung {

	/** Modrinth-Projekt-ID der Fabric API – wird vom Installer selbst verwaltet. */
	private static final String FABRIC_API_ID = "P7dR8mSH";
	private static final String API = "https://api.modrinth.com/v2/";
	private static final String CF_API = "https://api.curseforge.com/v1/";
	/** CurseForge: Minecraft = Spiel 432, Mods = Klasse 6, Fabric = Loader 4, Fabric API = Projekt 306612. */
	private static final String CF_FABRIC_API = "306612";
	static final String MODRINTH = "modrinth", CURSEFORGE = "curseforge";
	/** Schlüssel-Vorsatz für CurseForge-Mods in den Listen (Modrinth-Mods stehen mit ihrem Slug drin). */
	private static final String CF = "cf:";

	/** Empfohlene Mods: {slug, Name, Beschreibung, Gruppe}. Gruppe "FPS" gehört zum FPS-Boost. */
	static final String[][] EMPFOHLEN = {
			{"sodium", "Sodium", "Neue Grafik-Engine – oft doppelt so viele FPS", "FPS"},
			{"lithium", "Lithium", "Schnellere Spiel-Logik: Physik, Tiere, Chunks", "FPS"},
			{"ferrite-core", "FerriteCore", "Braucht deutlich weniger Arbeitsspeicher", "FPS"},
			{"immediatelyfast", "ImmediatelyFast", "Zeichnet HUD, Text und Schilder schneller", "FPS"},
			{"entityculling", "Entity Culling", "Verdeckte Tiere und Truhen werden nicht gezeichnet", "FPS"},
			{"dynamic-fps", "Dynamic FPS", "Spart Leistung, wenn Minecraft im Hintergrund ist", "FPS"},
			{"modmenu", "Mod Menu", "„Mods“-Knopf im Spiel: alle Mods ansehen und einstellen", "MENÜ"},
	};

	/**
	 * Ein Suchergebnis oder eine zusätzlich gewählte Mod. slug ist der Schlüssel in den Listen:
	 * bei Modrinth der Projekt-Slug, bei CurseForge „cf:“ + Projektnummer.
	 */
	static final class Projekt {
		final String slug, titel, beschreibung, icon;
		final long downloads;

		Projekt(String slug, String titel, String beschreibung, long downloads, String icon) {
			this.slug = slug;
			this.titel = titel;
			this.beschreibung = beschreibung;
			this.downloads = downloads;
			this.icon = icon == null || icon.isEmpty() ? null : icon;
		}

		String quelle() {
			return slug.startsWith(CF) ? CURSEFORGE : MODRINTH;
		}
	}

	/** Ein Mod-Profil: eigener Name, eigene Mod-Auswahl. */
	static final class Profil {
		final String id, name, version;
		final int mods;
		final long erstellt, zuletzt;   // Millisekunden; zuletzt = zuletzt aktiviert oder gespielt

		Profil(String id, String name, String version, int mods, long erstellt, long zuletzt) {
			this.id = id;
			this.name = name;
			this.version = version;
			this.mods = mods;
			this.erstellt = erstellt;
			this.zuletzt = zuletzt;
		}

		/** Läuft der Bambus Client in diesem Profil mit? */
		boolean mitBambus() {
			return Installer.bambusFuer(version);
		}
	}

	/** Sortierung der Profil-Liste. */
	static final String NACH_ZULETZT = "zuletzt", NACH_NAME = "name", NACH_MODS = "mods", NACH_NEU = "neu";
	/** Ansicht der Profil-Liste. */
	static final String ALS_LISTE = "liste", ALS_KACHELN = "kacheln";

	/** Eine .jar im Mods-Ordner, die der Spieler selbst hineingelegt hat. */
	static final class EigeneMod {
		final Path datei;
		final boolean an;

		EigeneMod(Path datei, boolean an) {
			this.datei = datei;
			this.an = an;
		}

		String name() {
			String n = datei.getFileName().toString();
			return n.replaceAll("\\.disabled$", "").replaceAll("\\.jar$", "");
		}
	}

	private final Installer installer;
	private final Path datei;
	/** Minecraft-Version, für die gerade installiert wird. */
	private String zielVersion = Installer.MC_VERSION;
	private Map<String, Object> daten = new LinkedHashMap<>();

	ModVerwaltung(Installer installer) {
		this.installer = installer;
		this.datei = installer.spielOrdner.resolve("config").resolve("bambus-mods.json");
		laden();
		installer.nutzeVersion(versionDesProfils(aktivesProfil()));
	}

	// ================================================================ Einstellungen

	private void laden() {
		try {
			if (Files.isRegularFile(datei)) {
				Map<String, Object> m = Json.objekt(Json.parse(new String(Files.readAllBytes(datei), StandardCharsets.UTF_8)));
				if (m != null) {
					daten = m;
				}
			}
		} catch (Exception e) {
			System.err.println("[Bambus] bambus-mods.json nicht lesbar, Standard wird benutzt: " + e);
		}
		profileVorbereiten();
	}

	// ================================================================ Profile

	/** Alte Dateien (vor den Profilen) hatten „an“ und „extra“ ganz oben – das wird das Profil „Standard“. */
	private void profileVorbereiten() {
		Map<String, Object> profile = Json.objekt(daten.get("profile"));
		if (profile == null || profile.isEmpty()) {
			profile = new LinkedHashMap<>();
			Map<String, Object> standard = new LinkedHashMap<>();
			standard.put("name", "Standard");
			standard.put("an", Json.objekt(daten.get("an")) != null ? daten.get("an") : new LinkedHashMap<String, Object>());
			standard.put("extra", Json.objekt(daten.get("extra")) != null ? daten.get("extra") : new LinkedHashMap<String, Object>());
			profile.put("standard", standard);
			daten.put("profile", profile);
			daten.put("aktiv", "standard");
		}
		daten.remove("an");
		daten.remove("extra");
		if (!(daten.get("aktiv") instanceof String) || !profile.containsKey(daten.get("aktiv"))) {
			daten.put("aktiv", profile.keySet().iterator().next());
		}
	}

	private Map<String, Object> alleProfile() {
		return Json.objekt(daten.get("profile"));
	}

	/** Mit diesem Profil wird gespielt. */
	/** Mod-Profil, mit dem ein Server gespielt wird (null = das gerade aktive). */
	String profilFuerServer(String adresse) {
		Map<String, Object> m = Json.objekt(daten.get("serverProfile"));
		Object id = m == null ? null : m.get(adresse.toLowerCase(java.util.Locale.ROOT));
		return id instanceof String && alleProfile().containsKey(id) ? (String) id : null;
	}

	void setzeProfilFuerServer(String adresse, String profilId) {
		Map<String, Object> m = Json.objekt(daten.get("serverProfile"));
		if (m == null) {
			m = new LinkedHashMap<>();
			daten.put("serverProfile", m);
		}
		String k = adresse.toLowerCase(java.util.Locale.ROOT);
		if (profilId == null) m.remove(k);
		else m.put(k, profilId);
		speichern();
	}

	String aktivesProfil() {
		return (String) daten.get("aktiv");
	}

	/** Profil, das gerade in der MODS-Seite geöffnet ist (nur im Speicher) – null = keins. */
	private volatile String offen;

	/** Das geöffnete Profil wird bearbeitet; ist keins offen, gelten Änderungen dem aktiven. */
	String offenesProfil() {
		String o = offen;
		return o != null && alleProfile().containsKey(o) ? o : aktivesProfil();
	}

	/** Öffnet ein Profil zum Bearbeiten (null = zurück zur Liste). */
	void oeffne(String id) {
		offen = id != null && alleProfile().containsKey(id) ? id : null;
		installer.nutzeVersion(versionOffen());
	}

	List<Profil> profile() {
		List<Profil> l = new ArrayList<>();
		for (Map.Entry<String, Object> e : alleProfile().entrySet()) {
			Map<String, Object> p = Json.objekt(e.getValue());
			if (p != null) {
				l.add(new Profil(e.getKey(), str(p.get("name"), e.getKey()), version(p), anzahlMods(p),
						zahl(p.get("erstellt")), zahl(p.get("zuletzt"))));
			}
		}
		return l;
	}

	Profil profil(String id) {
		for (Profil p : profile()) {
			if (p.id.equals(id)) return p;
		}
		return profile().get(0);
	}

	/** Profile in der gewählten Reihenfolge; das aktive steht bei „zuletzt“ immer oben. */
	List<Profil> profileSortiert() {
		List<Profil> l = profile();
		String nach = profilSortierung();
		java.util.Comparator<Profil> name = (a, b) -> a.name.compareToIgnoreCase(b.name);
		if (NACH_NAME.equals(nach)) {
			l.sort(name);
		} else if (NACH_MODS.equals(nach)) {
			l.sort((a, b) -> a.mods != b.mods ? Integer.compare(b.mods, a.mods) : name.compare(a, b));
		} else if (NACH_NEU.equals(nach)) {
			l.sort((a, b) -> Long.compare(b.erstellt, a.erstellt));
		} else {
			String aktiv = aktivesProfil();
			l.sort((a, b) -> a.id.equals(aktiv) ? -1 : b.id.equals(aktiv) ? 1 : Long.compare(b.zuletzt, a.zuletzt));
		}
		return l;
	}

	String profilSortierung() {
		return str(daten.get("sortierung"), NACH_ZULETZT);
	}

	void setzeProfilSortierung(String nach) {
		daten.put("sortierung", nach);
		speichern();
	}

	String profilAnsicht() {
		return str(daten.get("ansicht"), ALS_LISTE);
	}

	void setzeProfilAnsicht(String ansicht) {
		daten.put("ansicht", ansicht);
		speichern();
	}

	private static long zahl(Object o) {
		return o instanceof Number ? ((Number) o).longValue() : 0;
	}

	private void merkeZuletzt(String id) {
		Map<String, Object> p = Json.objekt(alleProfile().get(id));
		if (p != null) p.put("zuletzt", System.currentTimeMillis());
	}

	/** Eingeschaltete Mods eines Profils (empfohlene + zusätzlich gewählte). */
	private static int anzahlMods(Map<String, Object> profil) {
		Map<String, Object> an = Json.objekt(profil.get("an"));
		Map<String, Object> extra = Json.objekt(profil.get("extra"));
		int n = 0;
		for (String[] m : EMPFOHLEN) {
			Object v = an == null ? null : an.get(m[0]);
			if (!(v instanceof Boolean) || (Boolean) v) n++;
		}
		if (extra != null) {
			for (String k : extra.keySet()) {
				Object v = an == null ? null : an.get(k);
				if (!(v instanceof Boolean) || (Boolean) v) n++;
			}
		}
		return n;
	}

	private static String version(Map<String, Object> profil) {
		String v = profil == null ? null : str(profil.get("version"), Installer.MC_VERSION);
		return Installer.kenntVersion(v) ? v : Installer.MC_VERSION;
	}

	/** Version des Profils, das gerade bearbeitet wird – danach richtet sich die Mod-Suche. */
	String versionOffen() {
		return versionDesProfils(offenesProfil());
	}

	/** Minecraft-Version eines Profils (ältere Profile ohne Eintrag spielen 1.21.11). */
	String versionDesProfils(String id) {
		return version(Json.objekt(alleProfile().get(id)));
	}

	/** Stellt die Minecraft-Version eines Profils um. */
	void setzeVersion(String id, String version) {
		Map<String, Object> p = Json.objekt(alleProfile().get(id));
		if (p != null && Installer.kenntVersion(version)) {
			if (!version.equals(version(p))) p.remove("versionen");   // feste Mod-Versionen waren für die alte Version
			p.put("version", version);
			speichern();
			installer.nutzeVersion(versionOffen());
		}
	}

	void setzeAktivesProfil(String id) {
		if (alleProfile().containsKey(id)) {
			daten.put("aktiv", id);
			merkeZuletzt(id);
			speichern();
			installer.nutzeVersion(versionOffen());
		}
	}

	/** Neues Profil; kopieVon = Id eines Profils, dessen Mods übernommen werden (oder null für ein frisches). */
	String neuesProfil(String name, String kopieVon) {
		return neuesProfil(name, kopieVon, Installer.MC_VERSION);
	}

	/** Neues Profil mit eigener Minecraft-Version. */
	String neuesProfil(String name, String kopieVon, String version) {
		Map<String, Object> profile = alleProfile();
		String id;
		int nr = profile.size();
		do {
			id = "profil" + (++nr);
		} while (profile.containsKey(id));
		Map<String, Object> p = new LinkedHashMap<>();
		p.put("name", profilName(name));
		Map<String, Object> vorlage = kopieVon == null ? null : Json.objekt(profile.get(kopieVon));
		Map<String, Object> an = new LinkedHashMap<>(), extra = new LinkedHashMap<>();
		if (vorlage != null) {
			if (Json.objekt(vorlage.get("an")) != null) an.putAll(Json.objekt(vorlage.get("an")));
			Map<String, Object> alt = Json.objekt(vorlage.get("extra"));
			if (alt != null) {
				for (Map.Entry<String, Object> e : alt.entrySet()) {
					Map<String, Object> eintrag = Json.objekt(e.getValue());
					extra.put(e.getKey(), eintrag == null ? e.getValue() : new LinkedHashMap<>(eintrag));
				}
			}
		}
		p.put("an", an);
		p.put("extra", extra);
		p.put("version", Installer.kenntVersion(version) ? version : Installer.MC_VERSION);
		Map<String, Object> fest = vorlage == null ? null : Json.objekt(vorlage.get("versionen"));
		if (fest != null && version(vorlage).equals(p.get("version"))) {   // feste Versionen gelten nur für dieselbe Minecraft-Version
			Map<String, Object> kopie = new LinkedHashMap<>();
			for (Map.Entry<String, Object> e : fest.entrySet()) {
				Map<String, Object> eintrag = Json.objekt(e.getValue());
				if (eintrag != null) kopie.put(e.getKey(), new LinkedHashMap<>(eintrag));
			}
			p.put("versionen", kopie);
		}
		p.put("erstellt", System.currentTimeMillis());
		profile.put(id, p);
		speichern();
		return id;
	}

	void benenneProfil(String id, String name) {
		Map<String, Object> p = Json.objekt(alleProfile().get(id));
		if (p != null) {
			p.put("name", profilName(name));
			speichern();
		}
	}

	/** Löscht ein Profil – das letzte bleibt immer bestehen. */
	boolean loescheProfil(String id) {
		Map<String, Object> profile = alleProfile();
		if (profile.size() <= 1 || !profile.containsKey(id)) {
			return false;
		}
		profile.remove(id);
		if (id.equals(offen)) {
			offen = null;
		}
		if (id.equals(daten.get("aktiv"))) {
			daten.put("aktiv", profile.keySet().iterator().next());
		}
		speichern();
		return true;
	}

	private static String profilName(String name) {
		String n = name == null ? "" : name.trim().replaceAll("\\s+", " ");
		if (n.isEmpty()) n = "Profil";
		return n.length() > 24 ? n.substring(0, 24) : n;
	}

	// ================================================================ CurseForge-Schlüssel

	String curseforgeSchluessel() {
		return str(daten.get("curseforgeSchluessel"), "").trim();
	}

	void setzeCurseforgeSchluessel(String schluessel) {
		daten.put("curseforgeSchluessel", schluessel == null ? "" : schluessel.trim());
		speichern();
	}

	boolean hatCurseforge() {
		return !curseforgeSchluessel().isEmpty();
	}

	synchronized void speichern() {
		try {
			Files.createDirectories(datei.getParent());
			Path tmp = datei.resolveSibling("bambus-mods.json.tmp");
			Files.write(tmp, Json.write(daten).getBytes(StandardCharsets.UTF_8));
			Files.move(tmp, datei, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			System.err.println("[Bambus] bambus-mods.json nicht speicherbar: " + e);
		}
	}

	/**
	 * Merkliste der Dateien, die Bambus selbst in den Mods-Ordner gelegt hat – je Minecraft-Version
	 * eine eigene, denn jede Version hat ihren eigenen Mods-Ordner.
	 */
	private Map<String, Object> installiertMap(String version) {
		String schluessel = Installer.MC_VERSION.equals(version) ? "installiert" : "installiert-" + version;
		Map<String, Object> m = Json.objekt(daten.get(schluessel));
		if (m == null) {
			m = new LinkedHashMap<>();
			daten.put(schluessel, m);
		}
		return m;
	}

	private Map<String, Object> map(String schluessel) {
		return map(offenesProfil(), schluessel);
	}

	private Map<String, Object> map(String profilId, String schluessel) {
		Map<String, Object> ort = daten;   // „an“, „extra“ und „versionen“ gehören zum Profil, alles andere gilt für alle
		if ("an".equals(schluessel) || "extra".equals(schluessel) || "versionen".equals(schluessel)) {
			ort = Json.objekt(alleProfile().get(profilId));
		}
		Map<String, Object> m = Json.objekt(ort.get(schluessel));
		if (m == null) {
			m = new LinkedHashMap<>();
			ort.put(schluessel, m);
		}
		return m;
	}

	boolean istAn(String slug) {
		return istAn(offenesProfil(), slug);
	}

	private boolean istAn(String profilId, String slug) {
		Object v = map(profilId, "an").get(slug);
		if (v instanceof Boolean) {
			return (Boolean) v;
		}
		return istEmpfohlen(slug); // empfohlene Mods sind standardmäßig an
	}

	void setzeAn(String slug, boolean an) {
		map("an").put(slug, an);
		speichern();
	}

	/** FPS-Boost = alle Mods der Gruppe "FPS" gemeinsam. */
	boolean fpsBoost() {
		for (String[] m : EMPFOHLEN) {
			if ("FPS".equals(m[3]) && istAn(m[0])) {
				return true;
			}
		}
		return false;
	}

	void setzeFpsBoost(boolean an) {
		for (String[] m : EMPFOHLEN) {
			if ("FPS".equals(m[3])) {
				map("an").put(m[0], an);
			}
		}
		speichern();
	}

	static boolean istEmpfohlen(String slug) {
		for (String[] m : EMPFOHLEN) {
			if (m[0].equals(slug)) {
				return true;
			}
		}
		return false;
	}

	/** Zusätzlich gewählte Mods des aktiven Profils von Modrinth und CurseForge (nicht die empfohlenen). */
	List<Projekt> extras() {
		return extras(offenesProfil());
	}

	private List<Projekt> extras(String profilId) {
		List<Projekt> l = new ArrayList<>();
		for (Map.Entry<String, Object> e : map(profilId, "extra").entrySet()) {
			Map<String, Object> p = Json.objekt(e.getValue());
			if (p != null) {
				l.add(new Projekt(e.getKey(), str(p.get("titel"), e.getKey()), str(p.get("beschreibung"), ""), 0,
						str(p.get("icon"), null)));
			}
		}
		return l;
	}

	void fuegeHinzu(Projekt p) {
		Map<String, Object> eintrag = new LinkedHashMap<>();
		eintrag.put("titel", p.titel);
		eintrag.put("beschreibung", p.beschreibung);
		if (p.icon != null) eintrag.put("icon", p.icon);
		map("extra").put(p.slug, eintrag);
		map("an").put(p.slug, true);
		speichern();
	}

	void entferne(String slug) {
		map("extra").remove(slug);
		map("an").remove(slug);
		map("versionen").remove(slug);
		speichern();
	}

	// ================================================================ Feste Versionen je Mod

	/** Eine Version einer Mod (Modrinth-Version bzw. CurseForge-Datei). */
	static final class ModVersion {
		final String id, nummer, typ, datum;
		final List<String> minecraft;

		ModVersion(String id, String nummer, String typ, String datum, List<String> minecraft) {
			this.id = id;
			this.nummer = nummer;
			this.typ = typ;
			this.datum = datum;
			this.minecraft = minecraft;
		}
	}

	/** Fest gewählte Version {id, nummer} einer Mod im geöffneten Profil – null = automatisch die neueste passende. */
	String[] festeVersion(String slug) {
		return festeVersion(offenesProfil(), slug);
	}

	private String[] festeVersion(String profilId, String slug) {
		Map<String, Object> v = Json.objekt(map(profilId, "versionen").get(slug));
		if (v == null || !(v.get("id") instanceof String)) return null;
		return new String[]{(String) v.get("id"), str(v.get("nummer"), (String) v.get("id"))};
	}

	/** Version fest wählen (id = null: wieder automatisch). */
	void setzeFesteVersion(String slug, String id, String nummer) {
		if (id == null) {
			map("versionen").remove(slug);
		} else {
			Map<String, Object> v = new LinkedHashMap<>();
			v.put("id", id);
			v.put("nummer", nummer);
			map("versionen").put(slug, v);
		}
		speichern();
	}

	/**
	 * Alle Fabric-Versionen einer Mod, neueste zuerst. alleMinecraft = false: nur die für die Version des
	 * geöffneten Profils. Darf im Hintergrund laufen.
	 */
	List<ModVersion> versionen(String slug, boolean alleMinecraft) throws IOException {
		List<ModVersion> l = new ArrayList<>();
		String mc = versionOffen();
		if (slug.startsWith(CF)) {
			Map<String, Object> antwort = Json.objekt(cf("mods/" + enc(slug.substring(CF.length())) + "/files?modLoaderType=4&pageSize=50"
					+ (alleMinecraft ? "" : "&gameVersion=" + enc(mc))));
			List<Object> dateien = antwort == null ? null : Json.liste(antwort.get("data"));
			if (dateien == null) return l;
			for (Object o : dateien) {
				Map<String, Object> d = Json.objekt(o);
				if (d == null || !(d.get("id") instanceof Number)) continue;
				int art = d.get("releaseType") instanceof Number ? ((Number) d.get("releaseType")).intValue() : 1;
				List<String> mcs = new ArrayList<>();
				List<Object> gv = Json.liste(d.get("gameVersions"));
				if (gv != null) for (Object g : gv) if (g instanceof String && !((String) g).isEmpty() && Character.isDigit(((String) g).charAt(0))) mcs.add((String) g);
				l.add(new ModVersion(String.valueOf(((Number) d.get("id")).longValue()), str(d.get("displayName"), str(d.get("fileName"), "?")),
						art == 1 ? "release" : art == 2 ? "beta" : "alpha", datum(str(d.get("fileDate"), "")), mcs));
			}
			return l;
		}
		String url = API + "project/" + enc(slug) + "/version?loaders=" + enc("[\"fabric\"]")
				+ (alleMinecraft ? "" : "&game_versions=" + enc("[\"" + mc + "\"]"));
		List<Object> versionen = Json.liste(Json.parse(new String(Installer.lade(url), StandardCharsets.UTF_8)));
		if (versionen == null) return l;
		for (Object o : versionen) {
			Map<String, Object> v = Json.objekt(o);
			if (v == null || !(v.get("id") instanceof String)) continue;
			List<String> mcs = new ArrayList<>();
			List<Object> gv = Json.liste(v.get("game_versions"));
			if (gv != null) for (Object g : gv) if (g instanceof String) mcs.add((String) g);
			l.add(new ModVersion((String) v.get("id"), str(v.get("version_number"), "?"), str(v.get("version_type"), "release"),
					datum(str(v.get("date_published"), "")), mcs));
		}
		return l;
	}

	/** „2025-12-09T…“ → „09.12.2025“. */
	private static String datum(String iso) {
		return iso.length() >= 10 ? iso.substring(8, 10) + "." + iso.substring(5, 7) + "." + iso.substring(0, 4) : "";
	}

	boolean istExtra(String slug) {
		return map("extra").containsKey(slug);
	}

	// ================================================================ Eigene .jar-Dateien

	/** Dateinamen, die Bambus selbst verwaltet (nicht als "eigene Mod" anzeigen). */
	private Set<String> verwalteteDateien() {
		Set<String> s = new LinkedHashSet<>();
		for (Object v : installiertMap(versionOffen()).values()) {
			if (v instanceof String) {
				s.add((String) v);
			}
		}
		return s;
	}

	List<EigeneMod> eigeneMods() {
		List<EigeneMod> l = new ArrayList<>();
		if (!Files.isDirectory(installer.modsOrdner)) {
			return l;
		}
		Set<String> verwaltet = verwalteteDateien();
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(installer.modsOrdner)) {
			for (Path p : ds) {
				String n = p.getFileName().toString();
				boolean jar = n.endsWith(".jar"), aus = n.endsWith(".jar.disabled");
				if (!jar && !aus) continue;
				if (n.equals(Installer.MOD_DATEI) || n.startsWith("fabric-api-") || verwaltet.contains(n)) continue;
				l.add(new EigeneMod(p, jar));
			}
		} catch (IOException e) {
			return l;
		}
		l.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
		return l;
	}

	void schalteEigene(EigeneMod m, boolean an) throws IOException {
		String n = m.datei.getFileName().toString();
		String neu = an ? n.replaceAll("\\.disabled$", "") : (n.endsWith(".disabled") ? n : n + ".disabled");
		if (!neu.equals(n)) {
			Files.move(m.datei, m.datei.resolveSibling(neu), StandardCopyOption.REPLACE_EXISTING);
		}
	}

	void loescheEigene(EigeneMod m) throws IOException {
		Files.deleteIfExists(m.datei);
	}

	void kopiereEigene(Path jar) throws IOException {
		Files.createDirectories(installer.modsOrdner);
		Files.copy(jar, installer.modsOrdner.resolve(jar.getFileName()), StandardCopyOption.REPLACE_EXISTING);
	}

	// ================================================================ Modrinth

	/** Sucht Fabric-Mods für die Minecraft-Version des Clients – bei Modrinth oder CurseForge. */
	List<Projekt> suche(String text, String quelle) throws IOException {
		return CURSEFORGE.equals(quelle) ? sucheCurseforge(text) : suche(text);
	}

	/** Modrinth-Suche; ohne Suchtext die beliebtesten Mods. */
	List<Projekt> suche(String text) throws IOException {
		String facets = "[[\"categories:fabric\"],[\"versions:" + versionOffen() + "\"],[\"project_type:mod\"]]";
		String url = API + "search?limit=40&index=" + (text.isEmpty() ? "downloads" : "relevance")
				+ "&query=" + enc(text) + "&facets=" + enc(facets);
		Map<String, Object> antwort = Json.objekt(Json.parse(new String(Installer.lade(url), StandardCharsets.UTF_8)));
		List<Projekt> l = new ArrayList<>();
		if (antwort == null) return l;
		List<Object> treffer = Json.liste(antwort.get("hits"));
		if (treffer == null) return l;
		for (Object o : treffer) {
			Map<String, Object> h = Json.objekt(o);
			if (h == null) continue;
			Object dl = h.get("downloads");
			l.add(new Projekt(str(h.get("slug"), ""), str(h.get("title"), "?"), str(h.get("description"), ""),
					dl instanceof Number ? ((Number) dl).longValue() : 0, str(h.get("icon_url"), null)));
		}
		return l;
	}

	/**
	 * Icon-Adressen für Mods, deren Icon noch nicht bekannt ist (empfohlene Mods, ältere Einträge).
	 * Modrinth: eine Anfrage für alle; CurseForge: je Mod eine (nur mit Schlüssel). Fehler werden übersprungen.
	 * Ändert nichts – darf im Hintergrund laufen.
	 */
	Map<String, String> sucheIcons(List<String> schluessel) {
		Map<String, String> icons = new LinkedHashMap<>();
		List<String> modrinth = new ArrayList<>();
		for (String k : schluessel) {
			if (!k.startsWith(CF)) {
				modrinth.add(k);
				continue;
			}
			if (!hatCurseforge()) continue;
			try {
				Map<String, Object> mod = Json.objekt(Json.objekt(cf("mods/" + enc(k.substring(CF.length())))).get("data"));
				Map<String, Object> logo = mod == null ? null : Json.objekt(mod.get("logo"));
				String url = logo == null ? null : str(logo.get("thumbnailUrl"), null);
				if (url != null) icons.put(k, url);
			} catch (Exception ignoriert) {
				// ohne Icon weiter
			}
		}
		if (!modrinth.isEmpty()) {
			try {
				StringBuilder ids = new StringBuilder("[");
				for (String k : modrinth) ids.append(ids.length() > 1 ? "," : "").append('"').append(k).append('"');
				ids.append(']');
				List<Object> projekte = Json.liste(Json.parse(new String(Installer.lade(API + "projects?ids=" + enc(ids.toString())),
						StandardCharsets.UTF_8)));
				if (projekte != null) {
					for (Object o : projekte) {
						Map<String, Object> p = Json.objekt(o);
						if (p == null || !(p.get("icon_url") instanceof String)) continue;
						String url = (String) p.get("icon_url");
						// Modrinth antwortet mit Slug und Id – beide Schreibweisen zuordnen
						for (String k : modrinth) {
							if (k.equals(p.get("slug")) || k.equals(p.get("id"))) icons.put(k, url);
						}
					}
				}
			} catch (Exception ignoriert) {
				// ohne Icons weiter
			}
		}
		return icons;
	}

	/** Gefundene Icons zu den gewählten Mods merken, damit sie beim nächsten Start sofort da sind (Swing-Thread). */
	void merkeIcons(Map<String, String> icons) {
		boolean geaendert = false;
		for (Map.Entry<String, String> e : icons.entrySet()) {
			Map<String, Object> eintrag = Json.objekt(map("extra").get(e.getKey()));
			if (eintrag != null && !e.getValue().equals(eintrag.get("icon"))) {
				eintrag.put("icon", e.getValue());
				geaendert = true;
			}
		}
		if (geaendert) speichern();
	}

	// ================================================================ CurseForge

	private Object cf(String pfad) throws IOException {
		String schluessel = curseforgeSchluessel();
		if (schluessel.isEmpty()) throw new IOException("CurseForge-Schlüssel fehlt");
		return Json.parse(new String(Installer.lade(CF_API + pfad, "x-api-key", schluessel, "Accept", "application/json"),
				StandardCharsets.UTF_8));
	}

	/** CurseForge-Suche (Fabric-Mods für die Minecraft-Version); ohne Suchtext die beliebtesten. */
	private List<Projekt> sucheCurseforge(String text) throws IOException {
		Map<String, Object> antwort = Json.objekt(cf("mods/search?gameId=432&classId=6&modLoaderType=4&pageSize=40"
				+ "&sortField=" + (text.isEmpty() ? "6" : "1") + "&sortOrder=desc"
				+ "&gameVersion=" + enc(versionOffen()) + "&searchFilter=" + enc(text)));
		List<Projekt> l = new ArrayList<>();
		List<Object> treffer = antwort == null ? null : Json.liste(antwort.get("data"));
		if (treffer == null) return l;
		for (Object o : treffer) {
			Map<String, Object> h = Json.objekt(o);
			if (h == null || !(h.get("id") instanceof Number)) continue;
			Object dl = h.get("downloadCount");
			Map<String, Object> logo = Json.objekt(h.get("logo"));
			l.add(new Projekt(CF + ((Number) h.get("id")).longValue(), str(h.get("name"), "?"), str(h.get("summary"), ""),
					dl instanceof Number ? ((Number) dl).longValue() : 0, logo == null ? null : str(logo.get("thumbnailUrl"), null)));
		}
		return l;
	}

	/** Neueste stabile Datei (sonst neueste überhaupt) eines CurseForge-Projekts für Fabric + MC_VERSION. */
	private Map<String, Object> passendeCurseforgeDatei(String nummer) throws IOException {
		Map<String, Object> antwort = Json.objekt(cf("mods/" + enc(nummer) + "/files?modLoaderType=4&pageSize=20&gameVersion="
				+ enc(zielVersion)));
		List<Object> dateien = antwort == null ? null : Json.liste(antwort.get("data"));
		if (dateien == null || dateien.isEmpty()) return null;
		for (Object o : dateien) {
			Map<String, Object> d = Json.objekt(o);
			if (d != null && d.get("releaseType") instanceof Number && ((Number) d.get("releaseType")).intValue() == 1) return d;
		}
		return Json.objekt(dateien.get(0));
	}

	/** Lädt eine CurseForge-Mod; gibt den Dateinamen zurück und hängt benötigte Abhängigkeiten an die Warteschlange. */
	private String installiereCurseforge(String schluessel, String[] fest, List<String> warteschlange, List<String> hinweise)
			throws IOException {
		String nummer = schluessel.substring(CF.length());
		String titel = titel(schluessel);
		Map<String, Object> datei = fest != null
				? Json.objekt(Json.objekt(cf("mods/" + enc(nummer) + "/files/" + enc(fest[0]))).get("data"))
				: passendeCurseforgeDatei(nummer);
		if (datei == null) {
			hinweise.add(titel + " gibt es noch nicht für Minecraft " + zielVersion);
			return null;
		}
		String name = str(datei.get("fileName"), "curseforge-" + nummer + ".jar");
		String adresse = str(datei.get("downloadUrl"), "");
		Path ziel = installer.modsOrdner.resolve(name);
		if (!Files.isRegularFile(ziel)) {
			if (adresse.isEmpty()) {
				// Der Autor erlaubt keine Downloads durch andere Launcher
				hinweise.add(titel + ": nur direkt bei curseforge.com ladbar – dort laden und mit „+ MOD-DATEI“ hinzufügen");
				return null;
			}
			Path tmp = installer.modsOrdner.resolve(name + ".download");
			Files.write(tmp, Installer.lade(adresse));
			Files.move(tmp, ziel, StandardCopyOption.REPLACE_EXISTING);
		}
		List<Object> abh = Json.liste(datei.get("dependencies"));
		if (abh != null) {
			for (Object o : abh) {
				Map<String, Object> a = Json.objekt(o);
				if (a == null || !(a.get("relationType") instanceof Number) || ((Number) a.get("relationType")).intValue() != 3) continue;
				Object id = a.get("modId");
				if (id instanceof Number && !CF_FABRIC_API.equals(String.valueOf(((Number) id).longValue()))) {
					warteschlange.add(CF + ((Number) id).longValue());
				}
			}
		}
		return name;
	}

	/** Anzeigename einer gewählten Mod (für Hinweise). */
	private String titel(String schluessel) {
		Map<String, Object> p = Json.objekt(map(aktivesProfil(), "extra").get(schluessel));
		return p == null ? schluessel : str(p.get("titel"), schluessel);
	}

	// ================================================================ Einrichten beim SPIELEN

	/**
	 * Bringt den Mods-Ordner auf den gewünschten Stand: lädt eingeschaltete Mods (samt benötigter
	 * Abhängigkeiten) passend zu Minecraft {@link Installer#MC_VERSION}, entfernt abgeschaltete.
	 * Einzelne Fehler stoppen den Start nicht – sie werden als Hinweise zurückgegeben.
	 */
	List<String> installiere(Installer.Fortschritt f, int von, int bis) {
		List<String> hinweise = new ArrayList<>();
		List<String> gewuenscht = new ArrayList<>();
		String aktiv = aktivesProfil();   // gespielt wird immer das aktive Profil, egal welches gerade offen ist
		zielVersion = versionDesProfils(aktiv);
		uebernehmeWuensche();
		for (String[] m : EMPFOHLEN) if (istAn(aktiv, m[0])) gewuenscht.add(m[0]);
		for (Projekt p : extras(aktiv)) if (istAn(aktiv, p.slug)) gewuenscht.add(p.slug);
		merkeZuletzt(aktiv);

		Map<String, Object> installiert = installiertMap(zielVersion);
		Map<String, String> neu = new LinkedHashMap<>();
		Set<String> gesehen = new LinkedHashSet<>();
		List<String> warteschlange = new ArrayList<>(gewuenscht);
		int nr = 0;
		while (!warteschlange.isEmpty()) {
			String projekt = warteschlange.remove(0);
			if (!gesehen.add(projekt)) continue;
			nr++;
			f.melde("Mods: " + titel(projekt) + " …", von + (bis - von) * Math.min(nr, 10) / 10);
			try {
				if (projekt.startsWith(CF)) {
					String name = installiereCurseforge(projekt, festeVersion(aktiv, projekt), warteschlange, hinweise);
					if (name != null) neu.put(projekt, name);
					continue;
				}
				String[] fest = festeVersion(aktiv, projekt);
				Map<String, Object> version = fest != null
						? Json.objekt(Json.parse(new String(Installer.lade(API + "version/" + enc(fest[0])), StandardCharsets.UTF_8)))
						: passendeVersion(projekt);
				if (version == null) {
					hinweise.add(projekt + " gibt es noch nicht für Minecraft " + zielVersion);
					continue;
				}
				String slug = projekt;
				Map<String, Object> datei = primaerDatei(version);
				String name = str(datei.get("filename"), projekt + ".jar");
				Path ziel = installer.modsOrdner.resolve(name);
				if (!Files.isRegularFile(ziel)) {
					Path tmp = installer.modsOrdner.resolve(name + ".download");
					Files.write(tmp, Installer.lade(str(datei.get("url"), "")));
					Files.move(tmp, ziel, StandardCopyOption.REPLACE_EXISTING);
				}
				neu.put(slug, name);
				// benötigte Abhängigkeiten mitnehmen (Fabric API verwaltet der Installer selbst)
				List<Object> abh = Json.liste(version.get("dependencies"));
				if (abh != null) {
					for (Object o : abh) {
						Map<String, Object> a = Json.objekt(o);
						if (a == null || !"required".equals(a.get("dependency_type"))) continue;
						Object id = a.get("project_id");
						if (id instanceof String && !FABRIC_API_ID.equals(id)) warteschlange.add((String) id);
					}
				}
			} catch (Exception e) {
				hinweise.add(titel(projekt) + ": " + e.getMessage());
				// alte Datei behalten, wenn der Download gerade nicht klappt
				Object alt = installiert.get(projekt);
				if (alt instanceof String) neu.put(projekt, (String) alt);
			}
		}
		// Was Bambus früher installiert hat und jetzt nicht mehr gebraucht wird: löschen
		for (Map.Entry<String, Object> e : installiert.entrySet()) {
			Object alt = e.getValue();
			if (alt instanceof String && !neu.containsValue(alt)) {
				try {
					Files.deleteIfExists(installer.modsOrdner.resolve((String) alt));
				} catch (IOException ignoriert) {
					// nächster Start versucht es erneut
				}
			}
		}
		installiert.clear();
		installiert.putAll(neu);
		speichern();
		return hinweise;
	}

	/**
	 * Im Spiel (Mod-Browser) abgeschaltete Mods, die Bambus verwaltet, auch im aktiven Profil abschalten – sonst
	 * würde sie das Einrichten wieder herunterladen. Das Spiel hat sie in „.jar.disabled“ umbenannt; die Datei
	 * räumt Bambus weg, denn er verwaltet sie selbst.
	 */
	private void uebernehmeWuensche() {
		Path wunsch = datei.resolveSibling("bambus-mod-wuensche.json");
		if (!Files.isRegularFile(wunsch)) return;
		try {
			Map<String, Object> o = Json.objekt(Json.parse(new String(Files.readAllBytes(wunsch), StandardCharsets.UTF_8)));
			List<Object> aus = o == null ? null : Json.liste(o.get("aus"));
			if (aus != null) {
				for (Object n : aus) {
					if (!(n instanceof String)) continue;
					String schluessel = schluesselFuerDatei((String) n);
					if (schluessel == null) continue;
					if (imAktivenProfil(schluessel)) schalteAusImAktiven(schluessel);
					Files.deleteIfExists(installer.modsOrdner.resolve(n + ".disabled"));
				}
			}
			Files.deleteIfExists(wunsch);
		} catch (Exception e) {
			System.err.println("[Bambus] Mod-Wünsche aus dem Spiel nicht lesbar: " + e);
		}
	}

	// ================================================================ Für den Autofix (ModPruefung)

	/** Gewählte Mod (Schlüssel im Profil), zu der Bambus diese Datei im Mods-Ordner gelegt hat – sonst null. */
	String schluesselFuerDatei(String dateiname) {
		for (Map.Entry<String, Object> e : installiertMap(installer.version()).entrySet()) {
			if (dateiname.equals(e.getValue())) return e.getKey();
		}
		return null;
	}

	/** Steht die Mod im aktiven Profil (empfohlen oder zusätzlich gewählt)? */
	boolean imAktivenProfil(String schluessel) {
		return istEmpfohlen(schluessel) || map(aktivesProfil(), "extra").containsKey(schluessel);
	}

	/** Hat die Mod im aktiven Profil eine fest gewählte Version? */
	boolean hatFesteVersion(String schluessel) {
		return festeVersion(aktivesProfil(), schluessel) != null;
	}

	/** Feste Version im aktiven Profil lösen – beim nächsten Einrichten kommt wieder die neueste passende. */
	void loeseFesteVersion(String schluessel) {
		map(aktivesProfil(), "versionen").remove(schluessel);
		speichern();
	}

	/** Mod im aktiven Profil abschalten. */
	void schalteAusImAktiven(String schluessel) {
		map(aktivesProfil(), "an").put(schluessel, false);
		speichern();
	}

	/**
	 * Fehlende Abhängigkeit dem aktiven Profil hinzufügen. Am genauesten über die Mod, die sie braucht: deren
	 * Version bei Modrinth (per Prüfsumme) nennt die benötigten Projekte. Sonst: Modrinth-Projekt mit der Mod-Id
	 * als Namen. Gibt die Namen der hinzugefügten Mods zurück, oder null, wenn nichts Passendes gefunden wurde.
	 */
	String fuegeAbhaengigkeitHinzu(String modId, Path brauchtDatei) throws IOException {
		zielVersion = versionDesProfils(aktivesProfil());
		List<String> kandidaten = new ArrayList<>();
		try {
			Map<String, Object> version = Json.objekt(Json.parse(new String(Installer.lade(API + "version_file/" + sha1(brauchtDatei)),
					StandardCharsets.UTF_8)));
			List<Object> abh = version == null ? null : Json.liste(version.get("dependencies"));
			if (abh != null) {
				for (Object o : abh) {
					Map<String, Object> a = Json.objekt(o);
					if (a != null && "required".equals(a.get("dependency_type")) && a.get("project_id") instanceof String
							&& !FABRIC_API_ID.equals(a.get("project_id"))) {
						kandidaten.add((String) a.get("project_id"));
					}
				}
			}
		} catch (IOException e) {
			if (e.getMessage() == null || !e.getMessage().contains("(404)")) throw new IOException("„" + modId + "“: Modrinth nicht erreichbar");
		}
		if (kandidaten.isEmpty()) kandidaten.add(modId);
		List<String> hinzu = new ArrayList<>();
		for (String k : kandidaten) {
			Map<String, Object> projekt;
			try {
				projekt = Json.objekt(Json.parse(new String(Installer.lade(API + "project/" + enc(k)), StandardCharsets.UTF_8)));
			} catch (IOException e) {
				if (e.getMessage() != null && e.getMessage().contains("(404)")) continue;   // gibt es bei Modrinth nicht
				throw new IOException("„" + modId + "“: Modrinth nicht erreichbar");
			}
			if (projekt == null || !(projekt.get("slug") instanceof String)) continue;
			String slug = (String) projekt.get("slug");
			if (imAktivenProfil(slug) || imAktivenProfil(str(projekt.get("id"), "")) || passendeVersion(slug) == null) continue;
			String titel = str(projekt.get("title"), slug);
			Map<String, Object> eintrag = new LinkedHashMap<>();
			eintrag.put("titel", titel);
			eintrag.put("beschreibung", str(projekt.get("description"), ""));
			if (projekt.get("icon_url") instanceof String) eintrag.put("icon", projekt.get("icon_url"));
			map(aktivesProfil(), "extra").put(slug, eintrag);
			map(aktivesProfil(), "an").put(slug, true);
			hinzu.add(titel);
		}
		if (hinzu.isEmpty()) return null;
		speichern();
		return "„" + String.join("“, „", hinzu) + "“";
	}

	/**
	 * Andere Version einer Mod suchen, deren fabric.mod.json die Bedingung erfüllt (z. B. „Sodium ≥ 0.6“), und sie
	 * einsetzen: bei einer gewählten Mod als feste Version im Profil, bei einer eigenen .jar als neue Datei (die alte wird
	 * abgeschaltet). Geprüft werden die neuesten Versionen für die Minecraft-Version des Profils. Nur Modrinth.
	 * Gibt die neue Versionsnummer zurück, oder null, wenn keine passt.
	 */
	String tauscheVersion(Path datei, String schluessel, java.util.function.Predicate<Map<String, Object>> passt) throws IOException {
		if (schluessel != null && schluessel.startsWith(CF)) return null;
		String projekt = schluessel;
		if (projekt == null) {   // eigene .jar: Projekt über die Prüfsumme finden
			try {
				Map<String, Object> v = Json.objekt(Json.parse(new String(Installer.lade(API + "version_file/" + sha1(datei)), StandardCharsets.UTF_8)));
				projekt = v == null ? null : str(v.get("project_id"), null);
			} catch (IOException e) {
				if (e.getMessage() == null || !e.getMessage().contains("(404)")) throw e;
			}
			if (projekt == null) return null;   // nicht von Modrinth
		}
		zielVersion = versionDesProfils(aktivesProfil());
		String url = API + "project/" + enc(projekt) + "/version?loaders=" + enc("[\"fabric\"]")
				+ "&game_versions=" + enc("[\"" + zielVersion + "\"]");
		List<Object> versionen = Json.liste(Json.parse(new String(Installer.lade(url), StandardCharsets.UTF_8)));
		if (versionen == null) return null;
		String jetzt = datei.getFileName().toString();
		int geprueft = 0;
		for (Object o : versionen) {
			Map<String, Object> v = Json.objekt(o);
			if (v == null || !(v.get("id") instanceof String)) continue;
			Map<String, Object> d = primaerDatei(v);
			String name = str(d.get("filename"), "");
			if (name.equals(jetzt) || name.isEmpty()) continue;
			if (++geprueft > 12) break;   // nicht ewig suchen
			byte[] jar = Installer.lade(str(d.get("url"), ""));
			Map<String, Object> json = ModPruefung.modJson(jar);
			if (json == null || !passt.test(json)) continue;
			String nummer = str(v.get("version_number"), name);
			if (schluessel != null) {
				Map<String, Object> fest = new LinkedHashMap<>();
				fest.put("id", v.get("id"));
				fest.put("nummer", nummer);
				map(aktivesProfil(), "versionen").put(schluessel, fest);
				speichern();
			} else {
				Path tmp = installer.modsOrdner.resolve(name + ".download");
				Files.write(tmp, jar);
				Files.move(tmp, installer.modsOrdner.resolve(name), StandardCopyOption.REPLACE_EXISTING);
				Files.move(datei, datei.resolveSibling(jetzt + ".disabled"), StandardCopyOption.REPLACE_EXISTING);
			}
			return nummer;
		}
		return null;
	}

	/**
	 * Eigene .jar für eine andere Minecraft-Version: über ihre Prüfsumme bei Modrinth die passende Version
	 * derselben Mod suchen und laden. Gibt den neuen Dateinamen zurück, sonst null.
	 */
	String passendeFuerEigene(Path jar) throws IOException {
		String sha1 = sha1(jar);
		String koerper = "{\"hashes\":[\"" + sha1 + "\"],\"algorithm\":\"sha1\",\"loaders\":[\"fabric\"],\"game_versions\":[\""
				+ installer.version() + "\"]}";
		Map<String, Object> antwort = Json.objekt(Json.parse(new String(Installer.sende(API + "version_files/update", koerper),
				StandardCharsets.UTF_8)));
		Map<String, Object> version = antwort == null ? null : Json.objekt(antwort.get(sha1));
		if (version == null) return null;
		Map<String, Object> datei = primaerDatei(version);
		String name = str(datei.get("filename"), null);
		if (name == null || name.equals(jar.getFileName().toString())) return null;
		Path ziel = installer.modsOrdner.resolve(name);
		Path tmp = installer.modsOrdner.resolve(name + ".download");
		Files.write(tmp, Installer.lade(str(datei.get("url"), "")));
		Files.move(tmp, ziel, StandardCopyOption.REPLACE_EXISTING);
		return name;
	}

	private static String sha1(Path datei) throws IOException {
		try {
			java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-1");
			byte[] h = md.digest(Files.readAllBytes(datei));
			StringBuilder sb = new StringBuilder();
			for (byte b : h) sb.append(String.format("%02x", b));
			return sb.toString();
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IOException(e);
		}
	}

	/** Neueste stabile Version (sonst neueste Beta) für Fabric + MC_VERSION. */
	private Map<String, Object> passendeVersion(String projekt) throws IOException {
		String url = API + "project/" + enc(projekt) + "/version?loaders=" + enc("[\"fabric\"]")
				+ "&game_versions=" + enc("[\"" + zielVersion + "\"]");
		List<Object> versionen = Json.liste(Json.parse(new String(Installer.lade(url), StandardCharsets.UTF_8)));
		if (versionen == null || versionen.isEmpty()) return null;
		for (Object o : versionen) {
			Map<String, Object> v = Json.objekt(o);
			if (v != null && "release".equals(v.get("version_type"))) return v;
		}
		return Json.objekt(versionen.get(0));
	}

	private static Map<String, Object> primaerDatei(Map<String, Object> version) throws IOException {
		List<Object> dateien = Json.liste(version.get("files"));
		if (dateien == null || dateien.isEmpty()) throw new IOException("keine Datei");
		for (Object o : dateien) {
			Map<String, Object> d = Json.objekt(o);
			if (d != null && Boolean.TRUE.equals(d.get("primary"))) return d;
		}
		return Json.objekt(dateien.get(0));
	}

	private static String enc(String s) {
		try {
			return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
		} catch (Exception e) {
			return s;
		}
	}

	private static String str(Object o, String standard) {
		return o instanceof String ? (String) o : standard;
	}

	static List<String[]> fpsMods() {
		List<String[]> l = new ArrayList<>();
		for (String[] m : EMPFOHLEN) if ("FPS".equals(m[3])) l.add(m);
		return Collections.unmodifiableList(l);
	}
}
