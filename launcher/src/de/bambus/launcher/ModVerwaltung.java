package de.bambus.launcher;

import de.bambus.mods.FehlendeKlasse;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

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
			{"badoptimizations", "BadOptimizations", "Rechnet Himmel, Licht und HUD nur neu, wenn sich etwas ändert", "FPS"},
			{"moreculling", "More Culling", "Verdeckte Seiten von Blöcken, Bildern und Rahmen werden nicht gezeichnet", "FPS"},
			{"dynamic-fps", "Dynamic FPS", "Spart Leistung, wenn Minecraft im Hintergrund ist", "FPS"},
			{"modmenu", "Mod Menu", "„Mods“-Knopf im Spiel: alle Mods ansehen und einstellen", "MENÜ"},
	};

	/**
	 * Ein Suchergebnis oder eine zusätzlich gewählte Mod. slug ist der Schlüssel in den Listen:
	 * bei Modrinth der Projekt-Slug, bei CurseForge „cf:“ + Projektnummer.
	 */
	static final class Projekt {
		final String slug, titel, beschreibung, icon, autor;
		final long downloads;

		Projekt(String slug, String titel, String beschreibung, long downloads, String icon, String autor) {
			this.slug = slug;
			this.titel = titel;
			this.beschreibung = beschreibung;
			this.downloads = downloads;
			this.icon = icon == null || icon.isEmpty() ? null : icon;
			this.autor = autor;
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

	/** Eine Mod in der Icon-Reihe eines Profils: Icon von einer Adresse oder aus der Mod-Datei. */
	static final class ModBild {
		final String titel, adresse;
		final Path datei;

		ModBild(String titel, String adresse, Path datei) {
			this.titel = titel;
			this.adresse = adresse;
			this.datei = datei;
		}
	}

	private final Installer installer;
	private final Path datei;
	/** Minecraft-Version, für die gerade installiert wird. */
	private String zielVersion = Installer.MC_VERSION;
	private Map<String, Object> daten = new LinkedHashMap<>();
	/** Beim letzten Einrichten: benötigte Mod → Mods, die sie mitgebracht haben (Schlüssel wie im Profil). */
	private final Map<String, Set<String>> herkunft = new HashMap<>();
	/** Vom Autofix schon geladene Dateien (Adresse → Inhalt), damit das Einrichten sie nicht noch einmal lädt. */
	private final Map<String, byte[]> vorrat = new HashMap<>();
	/** fabric.mod.json schon untersuchter Modrinth-Versionen – der Autofix schaut manche mehrmals an. */
	private final Map<String, Map<String, Object>> gelesen = new HashMap<>();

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
		return str(daten.get("ansicht"), ALS_KACHELN);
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
		for (String[] m : EMPFOHLEN) if (empfohleneAn(an, m)) n++;
		if (extra != null) {
			for (String k : extra.keySet()) {
				if (istEmpfohlen(k)) continue;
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

	static final String CF_SCHLUESSEL = "curseforgeSchluessel";

	String curseforgeSchluessel() {
		return str(daten.get(CF_SCHLUESSEL), "").trim();
	}

	void setzeCurseforgeSchluessel(String schluessel) {
		daten.put(CF_SCHLUESSEL, schluessel == null ? "" : schluessel.trim());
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
		Map<String, Object> an = map(profilId, "an");
		for (String[] m : EMPFOHLEN) if (m[0].equals(slug)) return empfohleneAn(an, m);
		return Boolean.TRUE.equals(an.get(slug));
	}

	/** Empfohlene Mods sind standardmäßig an – neu dazugekommene FPS-Mods aber nicht, wenn der FPS-Boost ausgeschaltet wurde. */
	private static boolean empfohleneAn(Map<String, Object> an, String[] mod) {
		Object v = an == null ? null : an.get(mod[0]);
		if (v instanceof Boolean) return (Boolean) v;
		if (an == null || !"FPS".equals(mod[3])) return true;
		boolean gewaehlt = false;
		for (String[] m : fpsMods()) {
			Object w = an.get(m[0]);
			if (Boolean.TRUE.equals(w)) return true;
			gewaehlt |= w != null;
		}
		return !gewaehlt;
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
			if (p != null && !istEmpfohlen(e.getKey())) {   // früher selbst hinzugefügt, inzwischen empfohlen
				l.add(new Projekt(e.getKey(), str(p.get("titel"), e.getKey()), str(p.get("beschreibung"), ""), 0,
						str(p.get("icon"), null), ""));
			}
		}
		return l;
	}

	/** Alle eingeschalteten Mods eines Profils für die Icon-Reihe: selbst gewählte zuerst, dann die empfohlenen. */
	List<ModBild> modsVon(String profilId) {
		List<ModBild> l = new ArrayList<>();
		for (Projekt p : extras(profilId)) {
			if (istAn(profilId, p.slug)) l.add(new ModBild(p.titel, p.icon != null ? p.icon : iconAdresse(p.slug), null));
		}
		String version = versionDesProfils(profilId);
		for (EigeneMod m : eigeneMods(installer.startOrdner(version).resolve("mods"), version)) {
			if (m.an) l.add(new ModBild(m.name(), null, m.datei));
		}
		for (String[] m : EMPFOHLEN) {
			if (istAn(profilId, m[0])) l.add(new ModBild(m[1], iconAdresse(m[0]), null));
		}
		return l;
	}

	/** Mods aller Profile, deren Icon-Adresse noch nicht bekannt ist. */
	Set<String> ohneIcon() {
		Set<String> s = new LinkedHashSet<>();
		for (String[] m : EMPFOHLEN) if (iconAdresse(m[0]) == null) s.add(m[0]);
		for (String id : alleProfile().keySet()) {
			for (Projekt p : extras(id)) if (p.icon == null && iconAdresse(p.slug) == null) s.add(p.slug);
		}
		return s;
	}

	/** Gemerkte Icon-Adresse einer Mod oder null. */
	String iconAdresse(String slug) {
		return str(map("icons").get(slug), null);
	}

	private void fuegeHinzu(Projekt p) {
		Map<String, Object> eintrag = new LinkedHashMap<>();
		eintrag.put("titel", p.titel);
		eintrag.put("beschreibung", p.beschreibung);
		if (p.icon != null) eintrag.put("icon", p.icon);
		map("extra").put(p.slug, eintrag);
		map("an").put(p.slug, true);
		speichern();
	}

	private void entferne(String slug) {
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
		String url = ModrinthNetz.API + "project/" + enc(slug) + "/version?loaders=" + enc("[\"fabric\"]")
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

	/** Ist die Mod im geöffneten Profil? Empfohlene Mods zählen nur, wenn sie an sind. */
	boolean istDrin(String slug) {
		return map("extra").containsKey(slug) || istEmpfohlen(slug) && istAn(slug);
	}

	/** Mod ins geöffnete Profil nehmen (eine empfohlene wird eingeschaltet). */
	void nimm(Projekt p) {
		if (istEmpfohlen(p.slug)) setzeAn(p.slug, true); else fuegeHinzu(p);
	}

	/** Mod aus dem geöffneten Profil nehmen (eine empfohlene wird ausgeschaltet). */
	void nimmHeraus(String slug) {
		if (istEmpfohlen(slug)) setzeAn(slug, false); else entferne(slug);
	}

	/** Mod-Datei, die Bambus zuletzt für diese Mod geladen hat – null, solange noch keine da ist. */
	Path dateiVon(String slug) {
		Object name = installiertMap(versionOffen()).get(slug);
		return name instanceof String ? vorhandene((String) name) : null;
	}

	/** Mod-Datei mit diesem Namen – null, wenn sie nicht im Mods-Ordner liegt. */
	private Path vorhandene(String name) {
		try {
			Path datei = installer.modDatei(name);
			return Files.isRegularFile(datei) ? datei : null;
		} catch (IOException e) {
			return null;
		}
	}

	// ================================================================ Eigene .jar-Dateien

	/** Dateinamen, die Bambus selbst verwaltet (nicht als "eigene Mod" anzeigen). */
	private Set<String> verwalteteDateien(String version) {
		Set<String> s = new LinkedHashSet<>();
		for (Object v : installiertMap(version).values()) {
			if (v instanceof String) {
				s.add((String) v);
			}
		}
		return s;
	}

	List<EigeneMod> eigeneMods() {
		return eigeneMods(installer.modsOrdner, versionOffen());
	}

	/** Eigene Mods im Ordner einer Minecraft-Version. */
	private List<EigeneMod> eigeneMods(Path ordner, String version) {
		List<EigeneMod> l = new ArrayList<>();
		if (!Files.isDirectory(ordner)) {
			return l;
		}
		Set<String> verwaltet = verwalteteDateien(version);
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(ordner)) {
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

	/** So viele Mods holt eine Such-Anfrage auf einmal. */
	private static final int SEITE = 40;

	/** Sortierung der Suche. „Beliebt“ heißt mit Suchtext: am besten passend. */
	static final String BELIEBT = "beliebt", NEU = "neu", AKTUALISIERT = "aktualisiert";

	/** Eine Seite Suchtreffer und wie viele es insgesamt gibt. */
	static final class Treffer {
		final List<Projekt> mods = new ArrayList<>();
		long gesamt;
		/** Ab hier geht die nächste Seite los (zählt auch ausgelassene Treffer mit). */
		int weiter;
	}

	/**
	 * Sucht Fabric-Mods für die Minecraft-Version des geöffneten Profils.
	 *
	 * @param kategorie Modrinth-Kategorie (z. B. „optimization“) oder null; CurseForge kennt sie nicht
	 * @param ab        so viele Treffer überspringen (zum Nachladen)
	 */
	Treffer suche(String text, String quelle, String sortierung, String kategorie, int ab) throws IOException {
		return CURSEFORGE.equals(quelle) ? sucheCurseforge(text, sortierung, ab) : sucheModrinth(text, sortierung, kategorie, ab);
	}

	private Treffer sucheModrinth(String text, String sortierung, String kategorie, int ab) throws IOException {
		StringBuilder facets = new StringBuilder("[[\"categories:fabric\"],[\"versions:" + versionOffen() + "\"],[\"project_type:mod\"]");
		if (kategorie != null) {
			facets.append(",[\"categories:").append(kategorie).append("\"]");
		} else if (text.isEmpty()) {
			facets.append(",[\"categories!=library\"]");   // Bibliotheken kommen von selbst mit, wenn eine Mod sie braucht
		}
		String index = NEU.equals(sortierung) ? "newest" : AKTUALISIERT.equals(sortierung) ? "updated" : text.isEmpty() ? "downloads" : "relevance";
		String url = ModrinthNetz.API + "search?limit=" + SEITE + "&offset=" + ab + "&index=" + index + "&query=" + enc(text) + "&facets=" + enc(facets + "]");
		Map<String, Object> antwort = Json.objekt(Json.parse(new String(Installer.lade(url), StandardCharsets.UTF_8)));
		Treffer t = new Treffer();
		List<Object> liste = antwort == null ? null : Json.liste(antwort.get("hits"));
		if (liste == null) return t;
		t.gesamt = zahl(antwort.get("total_hits"));
		t.weiter = ab + liste.size();
		for (Object o : liste) {
			Map<String, Object> h = Json.objekt(o);
			if (h == null || FABRIC_API_ID.equals(h.get("project_id"))) continue;   // ist immer dabei
			t.mods.add(new Projekt(str(h.get("slug"), ""), str(h.get("title"), "?"), str(h.get("description"), ""),
					zahl(h.get("downloads")), str(h.get("icon_url"), null), str(h.get("author"), "")));
		}
		return t;
	}

	/** Alles, was das Detailfenster über eine Mod zeigt. */
	static final class Details {
		String titel, kurz, text = "", autor = "", icon, seite, aktualisiert = "";
		long downloads;
		/** Bilder der Mod: {kleine Adresse, große Adresse}. */
		final List<String[]> bilder = new ArrayList<>();
	}

	/** Beschreibung, Bilder und Zahlen einer Mod. Darf im Hintergrund laufen. */
	Details details(String slug) throws IOException {
		return slug.startsWith(CF) ? detailsCurseforge(slug.substring(CF.length())) : detailsModrinth(slug);
	}

	private static Details detailsModrinth(String slug) throws IOException {
		Map<String, Object> p = Json.objekt(ModrinthNetz.frage("project/" + enc(slug)));
		if (p == null) throw new IOException("Unerwartete Antwort");
		Details d = new Details();
		d.titel = str(p.get("title"), slug);
		d.kurz = str(p.get("description"), "");
		d.text = str(p.get("body"), "");
		d.icon = str(p.get("icon_url"), null);
		d.seite = "https://modrinth.com/mod/" + enc(str(p.get("slug"), slug));
		d.aktualisiert = datum(str(p.get("updated"), ""));
		d.downloads = zahl(p.get("downloads"));
		List<Object> bilder = Json.liste(p.get("gallery"));
		if (bilder != null) {
			for (Object o : bilder) {
				Map<String, Object> b = Json.objekt(o);
				if (b == null || !(b.get("url") instanceof String)) continue;
				String[] adressen = {(String) b.get("url"), str(b.get("raw_url"), (String) b.get("url"))};
				if (Boolean.TRUE.equals(b.get("featured"))) d.bilder.add(0, adressen); else d.bilder.add(adressen);
			}
		}
		try {
			List<Object> leute = Json.liste(ModrinthNetz.frage("project/" + enc(slug) + "/members"));
			if (leute != null) for (Object o : leute) {
				Map<String, Object> m = Json.objekt(o), nutzer = m == null ? null : Json.objekt(m.get("user"));
				if (nutzer == null) continue;
				boolean leitet = Boolean.TRUE.equals(m.get("is_owner")) || str(m.get("role"), "").matches("Owner|Project Lead");
				if (d.autor.isEmpty() || leitet) d.autor = str(nutzer.get("username"), "");
			}
		} catch (IOException ohneAutor) {
			// die Mod lässt sich auch so ansehen
		}
		return d;
	}

	private Details detailsCurseforge(String nummer) throws IOException {
		Map<String, Object> antwort = Json.objekt(cf("mods/" + enc(nummer))), p = antwort == null ? null : Json.objekt(antwort.get("data"));
		if (p == null) throw new IOException("Unerwartete Antwort");
		Details d = new Details();
		d.titel = str(p.get("name"), nummer);
		d.kurz = str(p.get("summary"), "");
		d.aktualisiert = datum(str(p.get("dateModified"), ""));
		d.downloads = zahl(p.get("downloadCount"));
		Map<String, Object> logo = Json.objekt(p.get("logo")), links = Json.objekt(p.get("links"));
		d.icon = logo == null ? null : str(logo.get("thumbnailUrl"), null);
		d.seite = links == null ? null : str(links.get("websiteUrl"), null);
		d.autor = ersterAutor(p);
		List<Object> bilder = Json.liste(p.get("screenshots"));
		if (bilder != null) for (Object o : bilder) {
			Map<String, Object> b = Json.objekt(o);
			if (b == null || !(b.get("url") instanceof String)) continue;
			d.bilder.add(new String[]{str(b.get("thumbnailUrl"), (String) b.get("url")), (String) b.get("url")});
		}
		Map<String, Object> text = Json.objekt(cf("mods/" + enc(nummer) + "/description"));
		if (text != null) d.text = str(text.get("data"), "");
		return d;
	}

	private static String ersterAutor(Map<String, Object> projekt) {
		List<Object> autoren = Json.liste(projekt.get("authors"));
		Map<String, Object> a = autoren == null || autoren.isEmpty() ? null : Json.objekt(autoren.get(0));
		return a == null ? "" : str(a.get("name"), "");
	}

	/** Modrinth-Projekt, aus dem eine selbst hinzugefügte Datei stammt – null, wenn Modrinth sie nicht kennt. */
	String projektZurDatei(Path datei) throws IOException {
		Map<String, Object> v = versionZurDatei(datei);
		return v == null ? null : str(v.get("project_id"), null);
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
				List<Object> projekte = Json.liste(Json.parse(new String(Installer.lade(ModrinthNetz.API + "projects?ids=" + enc(ids.toString())),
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

	/** Gefundene Icon-Adressen merken, damit sie beim nächsten Start sofort da sind (Swing-Thread). */
	void merkeIcons(Map<String, String> icons) {
		if (icons.isEmpty()) return;
		map("icons").putAll(icons);
		speichern();
	}

	// ================================================================ CurseForge

	private Object cf(String pfad) throws IOException {
		String schluessel = curseforgeSchluessel();
		if (schluessel.isEmpty()) throw new IOException("CurseForge-Schlüssel fehlt");
		return Json.parse(new String(Installer.lade(CF_API + pfad, "x-api-key", schluessel, "Accept", "application/json"),
				StandardCharsets.UTF_8));
	}

	private Treffer sucheCurseforge(String text, String sortierung, int ab) throws IOException {
		// Sortierung bei CurseForge: 1 = empfohlen, 3 = zuletzt aktualisiert, 6 = Downloads, 11 = Erscheinungsdatum
		int feld = NEU.equals(sortierung) ? 11 : AKTUALISIERT.equals(sortierung) ? 3 : text.isEmpty() ? 6 : 1;
		Map<String, Object> antwort = Json.objekt(cf("mods/search?gameId=432&classId=6&modLoaderType=4&pageSize=" + SEITE + "&index=" + ab
				+ "&sortField=" + feld + "&sortOrder=desc"
				+ "&gameVersion=" + enc(versionOffen()) + "&searchFilter=" + enc(text)));
		Treffer t = new Treffer();
		List<Object> liste = antwort == null ? null : Json.liste(antwort.get("data"));
		if (liste == null) return t;
		Map<String, Object> seiten = Json.objekt(antwort.get("pagination"));
		t.weiter = ab + liste.size();
		t.gesamt = seiten == null ? t.weiter : zahl(seiten.get("totalCount"));
		for (Object o : liste) {
			Map<String, Object> h = Json.objekt(o);
			if (h == null || !(h.get("id") instanceof Number)) continue;
			String nummer = String.valueOf(((Number) h.get("id")).longValue());
			if (CF_FABRIC_API.equals(nummer)) continue;
			Map<String, Object> logo = Json.objekt(h.get("logo"));
			t.mods.add(new Projekt(CF + nummer, str(h.get("name"), "?"), str(h.get("summary"), ""),
					zahl(h.get("downloadCount")), logo == null ? null : str(logo.get("thumbnailUrl"), null), ersterAutor(h)));
		}
		return t;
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
		if (!Files.isRegularFile(installer.modDatei(name))) {
			if (adresse.isEmpty()) {
				// Der Autor erlaubt keine Downloads durch andere Launcher
				hinweise.add(titel + ": nur direkt bei curseforge.com ladbar – dort laden und mit „+ MOD-DATEI“ hinzufügen");
				return null;
			}
			byte[] jar = Installer.lade(adresse);
			String soll = curseforgeSha1(datei);
			if (soll != null && !soll.equalsIgnoreCase(DirektStart.sha1(jar))) throw new IOException("Download beschädigt: " + name);
			installer.legeMod(name, jar);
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

	/** SHA-1 aus den Angaben von CurseForge (dort Verfahren 1) – null, wenn keine dabeisteht. */
	private static String curseforgeSha1(Map<String, Object> datei) {
		List<Object> hashes = Json.liste(datei.get("hashes"));
		if (hashes == null) return null;
		for (Object o : hashes) {
			Map<String, Object> h = Json.objekt(o);
			if (h != null && zahl(h.get("algo")) == 1) return str(h.get("value"), null);
		}
		return null;
	}

	/** Anzeigename einer gewählten Mod (für Hinweise). */
	private String titel(String schluessel) {
		Map<String, Object> p = Json.objekt(map(aktivesProfil(), "extra").get(schluessel));
		return p == null ? schluessel : str(p.get("titel"), schluessel);
	}

	// ================================================================ Einrichten beim SPIELEN

	/** Eingeschaltete Mods eines Profils: empfohlene und zusätzlich gewählte. */
	private List<String> eingeschaltete(String profilId) {
		List<String> l = new ArrayList<>();
		for (String[] m : EMPFOHLEN) if (istAn(profilId, m[0])) l.add(m[0]);
		for (Projekt p : extras(profilId)) if (istAn(profilId, p.slug)) l.add(p.slug);
		return l;
	}

	/**
	 * Fragt Modrinth nach allen Mods des aktiven Profils auf einmal, damit {@link #installiere} nicht bei jeder einzeln
	 * wartet, und liest den Mods-Ordner für die Prüfung. Kehrt sofort zurück. mitDateien: lädt auch schon, was im Mods-Ordner fehlt.
	 */
	void bereiteVor(boolean mitDateien) {
		String aktiv = aktivesProfil();
		new Vorarbeit(aktiv, mitDateien).frage(eingeschaltete(aktiv));
		ModPruefung.liesVoraus(installer.startOrdner(versionDesProfils(aktiv)).resolve("mods"));
	}

	/** Die Mods eines Profils samt Abhängigkeiten im Hintergrund abfragen. Fehler zeigt erst das Einrichten. */
	private final class Vorarbeit {
		final String minecraft;
		final Path ordner;   // null = nichts herunterladen
		final Map<String, String> feste = new HashMap<>();
		final Set<String> gesehen = Collections.newSetFromMap(new ConcurrentHashMap<>());

		Vorarbeit(String profilId, boolean mitDateien) {
			minecraft = versionDesProfils(profilId);
			ordner = mitDateien ? installer.startOrdner(minecraft).resolve("mods") : null;
			for (String projekt : map(profilId, "versionen").keySet()) {
				String[] fest = festeVersion(profilId, projekt);
				if (fest != null) feste.put(projekt, fest[0]);
			}
		}

		void frage(List<String> projekte) {
			for (String projekt : projekte) {
				if (projekt.startsWith(CF) || !gesehen.add(projekt)) continue;
				String fest = feste.get(projekt);
				ModrinthNetz.voraus(fest != null ? "version/" + enc(fest) : versionenPfad(projekt, minecraft)).thenAccept(antwort -> {
					Map<String, Object> version = fest != null ? Json.objekt(antwort) : ModrinthNetz.beste(Json.liste(antwort));
					if (version == null) return;
					if (ordner != null) ladeFehlendes(version);
					frage(benoetigt(version));
				});
			}
		}

		private void ladeFehlendes(Map<String, Object> version) {
			try {
				Map<String, Object> d = ModrinthNetz.primaerDatei(version);
				if (!vollstaendig(ordner.resolve(str(d.get("filename"), "")), d)) ModrinthNetz.ladeVoraus(d);
			} catch (IOException ignoriert) {
				// meldet das Einrichten
			}
		}
	}

	/** Projekte, die diese Modrinth-Version zwingend braucht – ohne die Fabric API, die verwaltet der Installer. */
	private static List<String> benoetigt(Map<String, Object> version) {
		List<String> projekte = new ArrayList<>();
		List<Object> abh = Json.liste(version.get("dependencies"));
		if (abh == null) return projekte;
		for (Object o : abh) {
			Map<String, Object> a = Json.objekt(o);
			if (a == null || !"required".equals(a.get("dependency_type"))) continue;
			Object id = a.get("project_id");
			if (id instanceof String && !FABRIC_API_ID.equals(id)) projekte.add((String) id);
		}
		return projekte;
	}

	/**
	 * Bringt den Mods-Ordner auf den gewünschten Stand: lädt eingeschaltete Mods (samt benötigter
	 * Abhängigkeiten) passend zu Minecraft {@link Installer#MC_VERSION}, entfernt abgeschaltete.
	 * Einzelne Fehler stoppen den Start nicht – sie werden als Hinweise zurückgegeben.
	 */
	List<String> installiere(Installer.Fortschritt f, int von, int bis) {
		List<String> hinweise = new ArrayList<>();
		String aktiv = aktivesProfil();   // gespielt wird immer das aktive Profil, egal welches gerade offen ist
		zielVersion = versionDesProfils(aktiv);
		uebernehmeWuensche();
		installer.sucheLoader();
		loeseAlteAutofixVersionen(aktiv);
		merkeZuletzt(aktiv);

		Map<String, Object> installiert = installiertMap(zielVersion);
		Map<String, String> neu = new LinkedHashMap<>();
		Set<String> gesehen = new LinkedHashSet<>();
		Set<String> projekte = new LinkedHashSet<>();   // Modrinth-Projektnummern: dieselbe Mod nicht zweimal
		List<String> warteschlange = eingeschaltete(aktiv);
		herkunft.clear();
		boolean unvollstaendig = false;   // eine Mod ließ sich nicht abfragen – was sie braucht, ist dann unbekannt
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
				Map<String, Object> version = fest != null ? modrinthVersion(fest[0]) : passendeVersion(projekt);
				if (version == null) {
					if (projekte.contains(projekt)) continue;   // steht schon mit fest gewählter Version im Profil
					hinweise.add(projekt + " gibt es noch nicht für Minecraft " + zielVersion);
					continue;
				}
				// Eine Mod kann mit Namen im Profil stehen und zugleich (mit Nummer) von einer anderen gebraucht werden
				String nummer = str(version.get("project_id"), projekt);
				if (!projekte.add(nummer)) continue;
				if (fest == null && (fest = festeVersion(aktiv, nummer)) != null) version = modrinthVersion(fest[0]);
				String slug = projekt;
				Map<String, Object> datei = ModrinthNetz.primaerDatei(version);
				String name = str(datei.get("filename"), projekt + ".jar");
				if (!vollstaendig(installer.modDatei(name), datei)) installer.legeMod(name, ladeDatei(datei));
				neu.put(slug, name);
				for (String id : benoetigt(version)) {
					warteschlange.add(id);
					merkeHerkunft(id, projekt);
				}
			} catch (Exception e) {
				hinweise.add(titel(projekt) + ": " + e.getMessage());
				// alte Datei behalten, wenn der Download gerade nicht klappt
				Object alt = installiert.get(projekt);
				if (alt instanceof String) {
					neu.put(projekt, (String) alt);
					unvollstaendig = true;
				}
			}
		}
		// Ohne Netz ist unbekannt, welche Bibliotheken die behaltenen Mods brauchen: nichts davon löschen, sonst
		// startet Minecraft nicht mehr
		if (unvollstaendig) {
			for (Map.Entry<String, Object> e : installiert.entrySet()) {
				String k = e.getKey();
				if (neu.containsKey(k) || !(e.getValue() instanceof String) || neu.containsValue(e.getValue())) continue;
				if (imAktivenProfil(k) && !istAn(aktiv, k)) continue;   // absichtlich abgeschaltet
				if (vorhandene((String) e.getValue()) != null) neu.put(k, (String) e.getValue());
			}
		}
		// Was Bambus früher installiert hat und jetzt nicht mehr gebraucht wird: löschen
		for (Map.Entry<String, Object> e : installiert.entrySet()) {
			Object alt = e.getValue();
			if (alt instanceof String && !neu.containsValue(alt)) {
				try {
					Files.deleteIfExists(installer.modDatei((String) alt));
				} catch (IOException ignoriert) {
					// nächster Start versucht es erneut
				}
			}
		}
		installiert.clear();
		installiert.putAll(neu);
		vorrat.clear();
		ModrinthNetz.raeumeAuf();
		speichern();
		return hinweise;
	}

	private void merkeHerkunft(String benoetigt, String von) {
		Set<String> s = herkunft.get(benoetigt);
		if (s == null) herkunft.put(benoetigt, s = new LinkedHashSet<>());
		s.add(von);
	}

	/**
	 * Versionen, die der Autofix für einen älteren Fabric Loader festgelegt hat, wieder freigeben, sobald Bambus einen
	 * anderen mitbringt – sonst bliebe die Mod für immer veraltet.
	 */
	private void loeseAlteAutofixVersionen(String profilId) {
		map(profilId, "versionen").values().removeIf(o -> {
			Map<String, Object> v = Json.objekt(o);
			return v != null && v.get("autofix") instanceof String && !installer.loader().equals(v.get("autofix"));
		});
	}

	// ---------------------------------------------------------------- Laden mit Prüfung

	private static Map<String, Object> modrinthVersion(String id) throws IOException {
		return Json.objekt(ModrinthNetz.gemerkt("version/" + enc(id)));
	}

	/** Liegt die Datei schon ganz da? (Ein abgebrochener Download hat eine andere Größe.) */
	private static boolean vollstaendig(Path ziel, Map<String, Object> datei) throws IOException {
		if (!Files.isRegularFile(ziel)) return false;
		Object groesse = datei.get("size");
		return !(groesse instanceof Number) || Files.size(ziel) == ((Number) groesse).longValue();
	}

	/** Mod-Datei von Modrinth, am liebsten die, die der Autofix gerade schon geladen hat. */
	private byte[] ladeDatei(Map<String, Object> datei) throws IOException {
		byte[] da = vorrat.get(str(datei.get("url"), ""));
		return da != null ? da : ModrinthNetz.lade(datei);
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
					Files.deleteIfExists(installer.modDatei(n + ".disabled"));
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

	/** Mod im aktiven Profil abschalten. */
	void schalteAusImAktiven(String schluessel) {
		map(aktivesProfil(), "an").put(schluessel, false);
		speichern();
	}

	/** Mods, für die Bambus diese Bibliothek beim letzten Einrichten mitgeladen hat. */
	Set<String> gebrauchtVon(String schluessel) {
		Set<String> s = herkunft.get(schluessel);
		return s == null ? Collections.<String>emptySet() : s;
	}

	/** Datei einer verwalteten Mod löschen – braucht Bambus sie noch, lädt das nächste Einrichten sie frisch. */
	void entferneDatei(Path datei, String schluessel) throws IOException {
		Files.deleteIfExists(datei);
		if (schluessel != null) {
			installiertMap(installer.version()).remove(schluessel);
			speichern();
		}
	}

	/** Mod-Ids, deren Projekt bei Modrinth ganz anders heißt. Ob es stimmt, wird immer an der .jar geprüft. */
	private static final String[][] ANDERE_NAMEN = {
			{"yet_another_config_lib_v3", "yacl"}, {"yet_another_config_lib", "yacl"}, {"cloth-config2", "cloth-config"},
			{"architectury", "architectury-api"}, {"owo", "owo-lib"}, {"puzzleslib", "puzzles-lib"},
			{"forgeconfigapiport", "forge-config-api-port"}, {"resourcefullib", "resourceful-lib"},
			{"resourcefulconfig", "resourceful-config"}, {"supermartijn642corelib", "supermartijn642s-core-lib"},
			{"supermartijn642configlib", "supermartijn642s-config-lib"}, {"libipn", "libipn"}, {"cardinal-components-base", "cardinal-components-api"},
			{"cardinal-components-entity", "cardinal-components-api"}, {"fabric-permissions-api-v0", "fabric-permissions-api"},
	};

	/** Prüft an fabric.mod.json, ob eine Mod mit Minecraft, Java und Fabric Loader des Profils läuft. */
	interface Laeuft extends Predicate<Map<String, Object>> {}

	/**
	 * Fehlende Mod dem aktiven Profil hinzufügen (oder wieder anschalten, wenn sie dort nur abgeschaltet ist). Gesucht
	 * wird bei den Projekten, die die brauchende Mod bei Modrinth nennt, dann nach dem Namen. Genommen wird nur ein
	 * Projekt, dessen Datei die gesuchte Mod-Id wirklich enthält. Gibt zurück, was erledigt wurde, oder null.
	 */
	String fuegeAbhaengigkeitHinzu(String modId, Path brauchtDatei, Laeuft laeuft) throws IOException {
		Set<String> namen = new LinkedHashSet<>();
		for (String[] n : ANDERE_NAMEN) if (n[0].equals(modId)) namen.add(n[1]);
		namen.add(modId);
		namen.add(modId.replace('_', '-'));
		Predicate<byte[]> richtig = jar -> ModPruefung.mitgebracht(jar).contains(modId);
		String erg = nimmErste(namen, brauchtDatei, richtig, laeuft);
		if (erg != null) return erg;

		Map<String, Object> suche = Json.objekt(ModrinthNetz.frage("search?limit=5&query=" + enc(modId.replace('_', ' ').replace('-', ' ')) + "&facets="
				+ enc("[[\"categories:fabric\"],[\"project_type:mod\"],[\"versions:" + zielVersion + "\"]]")));
		List<Object> treffer = suche == null ? null : Json.liste(suche.get("hits"));
		if (treffer == null) return null;
		for (Object o : treffer) {
			Map<String, Object> t = Json.objekt(o);
			if (t == null || !(t.get("slug") instanceof String) || namen.contains(t.get("slug")) || namen.contains(t.get("project_id"))) continue;
			erg = nimmWennPassend((String) t.get("slug"), richtig, laeuft);
			if (erg != null) return erg;
		}
		return null;
	}

	/**
	 * Eine Mod ist abgestürzt, weil diese Klasse fehlte: die Bibliothek suchen, in der sie steckt, und dem aktiven
	 * Profil hinzufügen. Gibt zurück, was erledigt wurde, oder null.
	 */
	String fuegeBibliothekHinzu(String klasse, Path brauchtDatei, Laeuft laeuft) throws IOException {
		Set<String> namen = new LinkedHashSet<>(FehlendeKlasse.projekte(klasse));
		Map<String, Object> json = ModPruefung.modJson(Files.readAllBytes(brauchtDatei));
		for (String feld : new String[]{"recommends", "suggests"}) {   // manche nennen sie wenigstens als Empfehlung
			Map<String, Object> m = json == null ? null : Json.objekt(json.get(feld));
			if (m != null) for (String id : m.keySet()) if (!ModPruefung.vomInstaller(id)) namen.add(id);
		}
		return nimmErste(namen, brauchtDatei, jar -> FehlendeKlasse.stecktIn(jar, klasse), laeuft);
	}

	/** Das erste passende dieser Projekte – oder eines, das die brauchende Mod bei Modrinth nennt ({@code namen} wächst um diese). */
	private String nimmErste(Set<String> namen, Path brauchtDatei, Predicate<byte[]> richtig, Laeuft laeuft) throws IOException {
		zielVersion = versionDesProfils(aktivesProfil());
		Map<String, Object> braucht = versionZurDatei(brauchtDatei);
		List<Object> abh = braucht == null ? null : Json.liste(braucht.get("dependencies"));
		if (abh != null) {
			for (Object o : abh) {
				Map<String, Object> a = Json.objekt(o);
				if (a != null && !"incompatible".equals(a.get("dependency_type")) && a.get("project_id") instanceof String
						&& !FABRIC_API_ID.equals(a.get("project_id"))) {
					namen.add((String) a.get("project_id"));
				}
			}
		}
		for (String n : namen) {
			String erg = nimmWennPassend(n, richtig, laeuft);
			if (erg != null) return erg;
		}
		return null;
	}

	/** Bringt das Modrinth-Projekt mit, was fehlt, kommt es ins aktive Profil. Sonst null. */
	private String nimmWennPassend(String projektName, Predicate<byte[]> richtig, Laeuft laeuft) throws IOException {
		Map<String, Object> projekt, version, d;
		boolean genau;
		byte[] jar;
		try {
			projekt = Json.objekt(ModrinthNetz.gemerkt("project/" + enc(projektName)));
			if (projekt == null || !(projekt.get("slug") instanceof String)) return null;
			version = passendeVersion((String) projekt.get("slug"));
			genau = version != null;
			if (!genau) version = naheVersion((String) projekt.get("slug"), laeuft);
			if (version == null) return null;
			d = ModrinthNetz.primaerDatei(version);
			jar = ladeDatei(d);
		} catch (IOException e) {
			if (ModrinthNetz.gibtEsNicht(e)) return null;
			throw e;
		}
		if (!richtig.test(jar)) return null;
		String slug = (String) projekt.get("slug"), titel = str(projekt.get("title"), slug);
		String nummer = str(projekt.get("id"), slug);
		String schluessel = imAktivenProfil(slug) ? slug : imAktivenProfil(nummer) ? nummer : null;
		boolean neu = schluessel == null, an = !neu && istAn(aktivesProfil(), schluessel);
		if (an && (genau || festeVersion(aktivesProfil(), schluessel) != null)) return null;   // ist schon an und reicht trotzdem nicht
		if (neu) {
			schluessel = slug;
			Map<String, Object> eintrag = new LinkedHashMap<>();
			eintrag.put("titel", titel);
			eintrag.put("beschreibung", str(projekt.get("description"), ""));
			if (projekt.get("icon_url") instanceof String) eintrag.put("icon", projekt.get("icon_url"));
			map(aktivesProfil(), "extra").put(slug, eintrag);
		}
		map(aktivesProfil(), "an").put(schluessel, true);
		if (!genau) legeFest(schluessel, version);
		speichern();
		vorrat.put(str(d.get("url"), ""), jar);
		return "„" + titel + "“ " + (neu ? "zum Profil hinzugefügt" : an ? "→ Version " + str(version.get("version_number"), "") : "wieder angeschaltet");
	}

	/** Vom Autofix gewählte Version – gilt, bis ein neuer Fabric Loader da ist ({@link #loeseAlteAutofixVersionen}). */
	private void legeFest(String schluessel, Map<String, Object> version) {
		Map<String, Object> fest = new LinkedHashMap<>();
		fest.put("id", version.get("id"));
		fest.put("nummer", str(version.get("version_number"), str(version.get("id"), "")));
		fest.put("autofix", installer.loader());
		map(aktivesProfil(), "versionen").put(schluessel, fest);
	}

	/** So viele Versionen für ein Nachbar-Minecraft sieht sich der Autofix höchstens an. */
	private static final int MAX_NAHE = 5;

	/**
	 * Manche Bibliothek ist bei Modrinth nur für eine Nachbarversion eingetragen (1.21.10), läuft laut ihrer
	 * fabric.mod.json aber auch hier. Die neueste solche Version, oder null.
	 */
	private Map<String, Object> naheVersion(String projekt, Laeuft laeuft) throws IOException {
		List<Object> alle = Json.liste(ModrinthNetz.gemerkt("project/" + enc(projekt) + "/version?loaders=" + enc("[\"fabric\"]")));
		if (alle == null) return null;
		String linie = linie(zielVersion);
		int geprueft = 0;
		for (Object o : alle) {
			Map<String, Object> v = Json.objekt(o);
			List<Object> fuer = v == null ? null : Json.liste(v.get("game_versions"));
			if (fuer == null || fuer.stream().noneMatch(x -> linie.equals(linie(String.valueOf(x))))) continue;
			if (++geprueft > MAX_NAHE) return null;
			Map<String, Object> d = ModrinthNetz.primaerDatei(v);
			byte[] jar = ladeDatei(d);
			Map<String, Object> json = ModPruefung.modJson(jar), depends = json == null ? null : Json.objekt(json.get("depends"));
			// ohne Angabe zu Minecraft wäre es geraten
			if (depends == null || !depends.containsKey("minecraft") || !laeuft.test(json)) continue;
			vorrat.put(str(d.get("url"), ""), jar);
			return v;
		}
		return null;
	}

	/** „1.21.11“ → „1.21“, „26.1.2“ → „26.1“. */
	private static String linie(String minecraft) {
		String[] t = minecraft.split("\\.");
		return t.length < 2 ? minecraft : t[0] + "." + t[1];
	}

	/** Modrinth-Version zu einer Datei (über die Prüfsumme) – null, wenn sie nicht von Modrinth ist. */
	private static Map<String, Object> versionZurDatei(Path datei) throws IOException {
		try {
			return Json.objekt(ModrinthNetz.frage("version_file/" + DirektStart.sha1(datei)));
		} catch (IOException e) {
			if (ModrinthNetz.gibtEsNicht(e)) return null;
			throw e;
		}
	}

	/** So viele fertige und so viele Beta-Versionen sieht sich der Autofix höchstens an. */
	private static final int MAX_VERSIONEN = 10;

	/**
	 * Andere Version einer Mod suchen, deren fabric.mod.json die Bedingung erfüllt (z. B. „Sodium ≥ 0.6“), und sie
	 * einsetzen: bei einer gewählten Mod als feste Version im Profil, bei einer eigenen .jar als neue Datei (die alte wird
	 * abgeschaltet). Fertige Versionen gehen vor Betas, neue vor alten. Nur Modrinth.
	 * Gibt die neue Versionsnummer zurück, oder null, wenn keine passt.
	 */
	String tauscheVersion(Path datei, String schluessel, Predicate<Map<String, Object>> passt) throws IOException {
		if (schluessel != null && schluessel.startsWith(CF)) return null;
		String projekt = schluessel;
		if (projekt == null) {   // eigene .jar: Projekt über die Prüfsumme finden
			Map<String, Object> v = versionZurDatei(datei);
			projekt = v == null ? null : str(v.get("project_id"), null);
			if (projekt == null) return null;   // nicht von Modrinth
		}
		zielVersion = versionDesProfils(aktivesProfil());
		List<Object> alle = versionenFuer(projekt);
		if (alle == null) return null;
		String jetzt = datei.getFileName().toString();
		for (boolean fertig : new boolean[]{true, false}) {
			int geprueft = 0;
			for (Object o : alle) {
				Map<String, Object> v = Json.objekt(o);
				if (v == null || !(v.get("id") instanceof String) || "release".equals(v.get("version_type")) != fertig) continue;
				Map<String, Object> d = ModrinthNetz.primaerDatei(v);
				String name = str(d.get("filename"), "");
				if (name.equals(jetzt) || !name.endsWith(".jar")) continue;
				if (++geprueft > MAX_VERSIONEN) break;   // nicht ewig suchen
				String id = (String) v.get("id");
				byte[] jar = null;
				Map<String, Object> json = gelesen.get(id);
				if (json == null) {
					jar = ladeDatei(d);
					json = ModPruefung.modJson(jar);
					if (json == null) continue;
					gelesen.put(id, json);
				}
				if (!passt.test(json)) continue;
				if (jar == null) jar = ladeDatei(d);
				String nummer = str(v.get("version_number"), name);
				if (schluessel != null) {
					legeFest(schluessel, v);
					speichern();
					vorrat.put(str(d.get("url"), ""), jar);
				} else {
					installer.legeMod(name, jar);
					Files.move(datei, datei.resolveSibling(jetzt + ".disabled"), StandardCopyOption.REPLACE_EXISTING);
				}
				return nummer;
			}
		}
		return null;
	}

	/** Neueste stabile Version (sonst neueste Beta) für Fabric + die Minecraft-Version des Profils. */
	private Map<String, Object> passendeVersion(String projekt) throws IOException {
		return ModrinthNetz.beste(versionenFuer(projekt));
	}

	/** Alle Fabric-Versionen eines Projekts für die Minecraft-Version des Profils, neueste zuerst. */
	private List<Object> versionenFuer(String projekt) throws IOException {
		return Json.liste(ModrinthNetz.gemerkt(versionenPfad(projekt, zielVersion)));
	}

	private static String versionenPfad(String projekt, String minecraft) {
		return "project/" + enc(projekt) + "/version?loaders=" + enc("[\"fabric\"]") + "&game_versions=" + enc("[\"" + minecraft + "\"]");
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
