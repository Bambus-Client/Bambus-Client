package de.bambus.helfer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Genaue Spielwerte für den Bambus-Helfer: Drop-Raten, Truhen, Handel, Verzauberungen, Tränke, Blöcke, Biome …
 * Die Daten stehen in {@code assets/bambus/helfer/spielwissen.txt}, erzeugt mit {@code werkzeuge/helfer/spielwissen.py}
 * aus den Spieldaten; dort sind auch die Zeilenarten beschrieben. Java-8-kompatibel und ohne Abhängigkeiten.
 */
final class Spielwissen {

	static final String VERSION = "1.21.11";
	private static final String DATEI = "/assets/bambus/helfer/spielwissen.txt";

	/** Etwas, nach dem man fragen kann. Art: i Gegenstand/Block, m Mob, z Verzauberung, b Biom, e Effekt, f Beruf, p Trank, s Struktur, t Truhe. */
	static final class Ding {
		final char art;
		final String id, de, en;

		Ding(char art, String id, String de, String en) {
			this.art = art;
			this.id = id;
			this.de = de;
			this.en = en;
		}

		String name(boolean en) { return en ? this.en : de; }
	}

	/**
	 * Antwort mit ihrer Sicherheit: 0 = vielleicht ein Tippfehler oder kaum etwas bekannt, 1 = nur das Ding erkannt,
	 * 2 = auch verstanden, was man darüber wissen will, 3 = genau diese Auskunft gewollt (Drop-Rate, Handel, Trank …).
	 */
	static final class Treffer {
		final HelferWissen.Eintrag eintrag;
		final int sicherheit;
		final Ding ding;
		int laenge;                        // so viele Buchstaben der Frage nennen das Ding

		Treffer(HelferWissen.Eintrag eintrag, int sicherheit, Ding ding) {
			this.eintrag = eintrag;
			this.sicherheit = sicherheit;
			this.ding = ding;
		}
	}

	/** Zeilen je Art und erstem Feld („d/zombie“) sowie rückwärts nach Gegenstand („<d/bone“). */
	private static final Map<String, List<String[]>> ZEILEN = new HashMap<>();
	private static final Map<String, Ding> DINGE = new HashMap<>();
	/** Name ohne Leerzeichen → Dinge; einmal wörtlich, einmal als Wortstamm. */
	private static final Map<String, List<Ding>> NAMEN = new HashMap<>(), STAEMME = new HashMap<>();
	private static final List<HelferWissen.Eintrag> MECHANIK = new ArrayList<>();

	private Spielwissen() {}

	// ================================================================ Laden

	static {
		try (InputStream in = Spielwissen.class.getResourceAsStream(DATEI)) {
			if (in != null) lade(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
		} catch (IOException | RuntimeException e) {
			System.err.println("Bambus-Helfer: Spielwissen nicht lesbar: " + e);
		}
	}

	private static void lade(BufferedReader r) throws IOException {
		for (String z = r.readLine(); z != null; z = r.readLine()) {
			String[] f = z.replace("\\n", "\n").split("\t", -1);
			switch (f[0]) {
				case "n": benenne(new Ding(f[1].charAt(0), f[2], f[3], f[4])); break;
				case "S": benenne(new Ding('s', f[1], f[2], f[3])); namen(ding('s', f[1]), f[4]); break;
				case "T": truhe(new Ding('t', f[1], f[3], f[4])); break;
				case "A": namen(ding(f[1].charAt(0), f[2]), f[3]); break;
				case "F": MECHANIK.add(new HelferWissen.Eintrag(f[1], f[2], f[3])); break;
				default: break;
			}
			if (f.length < 2) continue;
			merke(f[0] + "/" + f[1], f);
			int rueck = "d".equals(f[0]) || "k".equals(f[0]) || "z".equals(f[0]) || "r".equals(f[0]) ? 2 : "h".equals(f[0]) ? 8 : "b".equals(f[0]) ? 3 : 0;
			if (rueck > 0) merke("<" + f[0] + "/" + grund(f[rueck]), f);
			if ("h".equals(f[0])) merke(">h/" + grund(f[4]), f);
			if ("T".equals(f[0])) merke("<T/" + f[5], f);
			if ("O".equals(f[0])) for (String i : f[1].split(" ")) merke("o/" + i, f);
			if ("q".equals(f[0])) merke("<q/" + f[3], f);
			if ("p".equals(f[0])) for (String e : f[2].split(" ")) merke("<p/" + e.split(":")[0], f);
			if ("v".equals(f[0])) for (String i : f[4].split(" ")) merke("<v/" + i, f);
			if ("l".equals(f[0])) for (String i : f[2].split(" ")) merke("<l/" + i, f);
		}
	}

	private static void merke(String schluessel, String[] f) {
		List<String[]> l = ZEILEN.get(schluessel);
		if (l == null) ZEILEN.put(schluessel, l = new ArrayList<>());
		l.add(f);
	}

	private static void benenne(Ding d) {
		DINGE.put(d.art + "/" + d.id, d);
		namen(d, d.de);
		namen(d, d.en);
		if (d.art != 't') namen(d, d.id.replace('_', ' '));
		if (d.art == 'p') {   // „Trank der Stärke“ → „Stärketrank“, „Strength Potion“
			String kurz = HelferWissen.norm(d.de).replaceFirst("^trank (der|des) ", "");
			namen(d, kurz + " trank," + kurz + "s trank,trank " + kurz + "," + d.en.replace("Potion of ", "") + " potion");
		}
	}

	/** „Dorf (Waffenschmied)“ heißt auch „Waffenschmied Dorf“ und „Waffenschmied-Truhe“. */
	private static void truhe(Ding d) {
		benenne(d);
		for (String n : new String[]{d.de, d.en}) {
			int k = n.indexOf(" (");
			if (k < 0) continue;
			String ort = n.substring(0, k), teil = n.substring(k + 2, n.length() - 1).replace(",", "");
			namen(d, teil + " " + ort + "," + teil + " truhe," + teil + " chest," + ort + " " + teil + " truhe," + teil + " " + ort + " truhe," + teil + " " + ort + " chest," + ort + " " + teil + " chest");
		}
	}

	private static void namen(Ding d, String liste) {
		if (d == null) return;
		for (String n : liste.split(",")) {
			String wort = HelferWissen.norm(n).replace(" ", "");
			if (wort.length() < 2) continue;
			dazu(NAMEN, wort, d);
			String stamm = HelferWissen.stamm(wort);
			if (stamm.length() > 4) dazu(STAEMME, stamm, d);
		}
	}

	private static void dazu(Map<String, List<Ding>> karte, String wort, Ding d) {
		List<Ding> l = karte.get(wort);
		if (l == null) karte.put(wort, l = new ArrayList<>(2));
		if (!l.contains(d)) l.add(d);
	}

	static List<HelferWissen.Eintrag> mechanik() { return MECHANIK; }

	static boolean geladen() { return !DINGE.isEmpty(); }

	static int anzahl() { return DINGE.size(); }

	private static Ding ding(char art, String id) { return DINGE.get(art + "/" + id); }

	private static List<String[]> zeilen(String schluessel) {
		List<String[]> l = ZEILEN.get(schluessel);
		return l == null ? Collections.<String[]>emptyList() : l;
	}

	private static String[] zeile(String schluessel) {
		List<String[]> l = zeilen(schluessel);
		return l.isEmpty() ? null : l.get(0);
	}

	// ================================================================ Frage verstehen

	/** Worum es bei der Frage geht. */
	private enum Absicht {
		DROP("drop|dropt|droppt|drops|dropp|droprat|loot|beute|laesst fallen|lassen fallen|fallen lassen|wahrscheinlich|chance|prozent|probability|percent"),
		NUTZEN("wofuer|wozu|used for|use for|what can i do with|was kann man mit|was kann ich mit|was macht man mit|nutzen|verwend"),
		LEBEN("leben|herzen|hp|health|hearts|lebenspunkte"),
		SCHADEN("schaden|damage|wie stark|how strong|dps"),
		ZUCHT("zuecht|vermehr|frisst|fressen|fuetter|futter|zaehm|breed|tame|taming|feed|what do|eats"),
		VERZAUBERN("verzauberung|verzaubern|enchantment|enchant|enchants|enchantments"),
		BRAUEN("brau|brew|trank|potion"),
		HOEHE("hoehe|schicht|ebene am besten|y level|ylevel|level y|layer|height|which y|what y|welches y|welche y|welcher y|auf welchem level|welchem level"),
		HANDEL("beruf|arbeitsblock|job|profession|handel|trade|trades|trading|tauscht|tauschen|verkauf|kauft|kaufen|sell|sells|buy|preis|price|angebot|kostet"),
		INHALT("truhe|truhen|chest|chests|inhalt|ist drin|inside"),
		ABBAU("bau[a-z]* .*ab |abbau|abzubau|spitzhack|werkzeug|haerte|hardness|blast|sprengfest|explosionsfest|break|mine|mining|tool|welche hacke"),
		HALTBAR("haltbarkeit|durability|haelt"),
		WIRKUNG("wirkung|bewirkt|was macht|was bringt|effekt|effect|what does|was ist|what is"),
		SPAWN("spawn|spawnt|spawnen|spawned|lebt|leben in|kommt vor|kommen vor|vorkommen|biom|biome"),
		WO("wo|woher|where|finde|finden|find|bekomm|bekommt|krieg|kriege|get|obtain|farmen|farm|holen|her"),
		BRENNSTOFF("brennstoff|fuel|brennt|burn"),
		KOMPOST("kompost|compost");

		final Pattern muster;

		Absicht(String worte) { muster = Pattern.compile("(?:^| )(?:" + worte + ")"); }
	}

	/** Wörter, die allein kein Ding bezeichnen, obwohl es im Spiel etwas mit dem Namen gibt. */
	private static final Set<String> KEIN_DING = new HashSet<>(Arrays.asList(
			"licht", "light", "ei", "egg", "level", "luft", "air", "leere", "map", "karte", "boot", "boat", "farm", "drops", "drop", "spawn", "schlag", "beste", "bester",
			"bestes", "besten", "best", "wieviel", "chance", "schaden", "leben", "spiel", "server", "client", "launcher", "handel", "tausch", "farbe", "ende", "end",
			"wetter", "abbau", "gibt", "block", "bloecke", "blocks", "mob", "mobs", "tier", "tiere", "monster", "boden", "wasser", "water", "lava", "feuer", "fire", "kompost",
			"glueck", "luck", "schutz", "sog", "weg", "bann", "trank", "potion", "wurftrank", "zeit", "punch", "power", "speed", "haste", "nether", "hand"));

	/** Angehängte Wörter wie in „Creeperdrops“ oder „Diamantfarm“. */
	private static final String[] ANHANG = {"droprates", "droprate", "dropraten", "drops", "drop", "loot", "beute", "farmen", "farm", "spawnrate", "spawn", "chance",
			"schaden", "leben", "truhen", "truhe", "verzauberungen", "verzauberung", "handel", "fundort", "hoehe"};

	private static final class Fund {
		final int von, bis;
		final double guete;
		final boolean geraten;             // nur ähnlich geschrieben
		final List<Ding> dinge;

		Fund(int von, int bis, double guete, boolean geraten, List<Ding> dinge) {
			this.von = von;
			this.bis = bis;
			this.guete = guete;
			this.geraten = geraten;
			this.dinge = dinge;
		}
	}

	/** Alle Namen in der Frage, der längste zuerst und ohne Überschneidung. */
	private static List<Fund> funde(String[] w) {
		List<Fund> alle = new ArrayList<>();
		for (int i = 0; i < w.length; i++) {
			StringBuilder b = new StringBuilder();
			for (int j = i; j < w.length && j < i + 6; j++) {
				b.append(w[j]);
				Fund f = fund(w, i, j, b.toString());
				if (f != null) alle.add(f);
			}
		}
		Collections.sort(alle, (a, b) -> Double.compare(b.guete, a.guete));
		List<Fund> aus = new ArrayList<>();
		for (Fund f : alle) {
			boolean frei = true;
			for (Fund g : aus) if (f.von <= g.bis && g.von <= f.bis) frei = false;
			if (frei) aus.add(f);
		}
		return aus;
	}

	/** „Bambus“ meint meistens den Client – die Pflanze nur, wenn es ums Finden oder Benutzen geht. */
	private static boolean pflanzeBambus(String[] w) {
		for (String x : w) if (Absicht.WO.muster.matcher(x).find() || Absicht.SPAWN.muster.matcher(x).find() || Absicht.NUTZEN.muster.matcher(x).find() || x.startsWith("wachs") || x.startsWith("waechs") || x.startsWith("grow")) return true;
		return false;
	}

	private static Fund fund(String[] w, int i, int j, String wort) {
		if (wort.length() < 3 || i == j && KEIN_DING.contains(wort) || "bambus".equals(wort) && !pflanzeBambus(w)) return null;
		boolean fuell = HelferWissen.fuellwort(w[i]) || HelferWissen.fuellwort(w[j]);
		List<Ding> d = NAMEN.get(wort);
		if (d != null) return i == j && fuell ? null : new Fund(i, j, wort.length() + 0.5, false, d);
		if (fuell) return null;
		d = STAEMME.get(HelferWissen.stamm(wort));
		if (d != null && wort.length() >= 4) return new Fund(i, j, wort.length() - 0.5, false, d);
		for (String a : ANHANG) {
			if (!wort.endsWith(a) || wort.length() - a.length() < 3) continue;
			String kern = wort.substring(0, wort.length() - a.length());
			if (KEIN_DING.contains(kern)) continue;
			d = NAMEN.get(kern);
			if (d == null) d = STAEMME.get(HelferWissen.stamm(kern));
			if (d != null) return new Fund(i, j, kern.length() - 0.6, a.startsWith("farm"), d);   // „Eisenfarm“ hat oft eine eigene Antwort
		}
		if (wort.length() < 6 || j - i > 2) return null;
		int erlaubt = wort.length() >= 10 ? 2 : 1, best = erlaubt + 1;
		for (Map.Entry<String, List<Ding>> e : NAMEN.entrySet()) {
			String n = e.getKey();
			if (n.charAt(0) != wort.charAt(0) || Math.abs(n.length() - wort.length()) > erlaubt) continue;
			int a = HelferWissen.abstand(n, wort);
			if (a < best) { best = a; d = e.getValue(); }
		}
		return d == null ? null : new Fund(i, j, wort.length() - 1.5 - best * 1.5, true, d);
	}

	/** Beste Antwort aus den Spieldaten oder null. */
	static Treffer finde(String frage) {
		String n = HelferWissen.norm(frage);
		if (n.isEmpty() || !geladen()) return null;
		Set<Absicht> will = new LinkedHashSet<>();
		String mit = " " + n.replaceAll("(droprate|drops?|loot|spawn|farm|truhen?|verzauberung(en)?|handel|schaden|leben|hoehe)( |$)", " $1 ").replaceAll("\\s+", " ").trim() + " ";
		for (Absicht a : Absicht.values()) if (a.muster.matcher(mit).find()) will.add(a);

		List<Fund> funde = funde(n.split(" "));
		if (funde.isEmpty()) return null;
		Ding mob = null, item = null, zauber = null, ort = null, sonst = null;
		for (Fund f : funde) {
			Ding d = waehle(f.dinge, will);
			if (d.art == 'm' && mob == null) mob = d;
			else if (d.art == 'i' && item == null) item = d;
			else if (d.art == 'z' && zauber == null) zauber = d;
			else if ((d.art == 's' || d.art == 't') && ort == null) ort = d;
			else if (sonst == null) sonst = d;
		}
		Ding erstes = waehle(funde.get(0).dinge, will);

		// Zwei Dinge zusammen: „Chance auf Schädel beim Witherskelett“, „goldener Apfel im Verlies“, „Schärfe auf Axt“
		if (mob != null && item != null && !drops(mob, item.id).isEmpty() && !will.contains(Absicht.ZUCHT)) return treffer(3, mob, mobDrop(mob, item.id));
		if (ort != null && item != null && !fundstellen(ort, item.id).isEmpty()) return treffer(3, ort, ortGegenstand(ort, item));
		if (zauber != null && item != null && item != erstes || zauber != null && item != null && will.contains(Absicht.VERZAUBERN)) {
			if (!istBuch(item)) return treffer(3, zauber, passtDrauf(zauber, item));
		}
		Treffer t = antwort(erstes, will);
		HelferWissen.Eintrag e = t.eintrag;
		boolean mager = e.tabelleDe == null && e.rezept == null && e.de.length() < 60;
		if (funde.get(0).geraten || mager) t = new Treffer(e, 0, t.ding);
		for (int i = funde.get(0).von; i <= funde.get(0).bis; i++) t.laenge += n.split(" ")[i].length();
		return t;
	}

	private static boolean istBuch(Ding d) { return "enchanted_book".equals(d.id) || "book".equals(d.id); }

	/** Mehrere Dinge heißen gleich (Kugelfisch als Tier und als Gegenstand) – die Frage entscheidet. */
	private static Ding waehle(List<Ding> l, Set<Absicht> will) {
		if (l.size() == 1) return l.get(0);
		String folge = will.contains(Absicht.DROP) || will.contains(Absicht.LEBEN) || will.contains(Absicht.SCHADEN) || will.contains(Absicht.ZUCHT) || will.contains(Absicht.SPAWN) ? "mstbfizpe"
				: will.contains(Absicht.INHALT) ? "tsimbfzpe"
				: will.contains(Absicht.HANDEL) ? "fimstbzpe"
				: will.contains(Absicht.BRAUEN) ? "peimstbfz"
				: will.contains(Absicht.VERZAUBERN) ? "zimstbfpe"
				: will.contains(Absicht.NUTZEN) ? "imstbfzpe" : "mstibfzpe";
		Ding beste = l.get(0);
		for (Ding d : l) if (folge.indexOf(d.art) < folge.indexOf(beste.art)) beste = d;
		return beste;
	}

	private static Treffer antwort(Ding d, Set<Absicht> will) {
		boolean klar = !will.isEmpty();
		switch (d.art) {
			case 'm':
				if (will.contains(Absicht.ZUCHT) && !zeilen("l/" + d.id).isEmpty()) return treffer(3, d, zucht(d));
				if ("villager".equals(d.id) && will.contains(Absicht.HANDEL)) return treffer(3, d, berufe());
				if ("wandering_trader".equals(d.id)) return treffer(3, d, handel(d));
				if (will.contains(Absicht.SPAWN) || will.contains(Absicht.WO) && !will.contains(Absicht.DROP)) return treffer(2, d, spawn(d));
				return treffer(klar ? 2 : 1, d, mob(d, will.contains(Absicht.LEBEN) || will.contains(Absicht.SCHADEN)));
			case 'i':
				if (will.contains(Absicht.VERZAUBERN) && !zeilen("<v/" + d.id).isEmpty() && !istBuch(d)) return treffer(3, d, verzauberungen(d));
				if (will.contains(Absicht.NUTZEN)) return treffer(3, d, nutzen(d));
				if ((will.contains(Absicht.HOEHE) || will.contains(Absicht.WO) || will.contains(Absicht.SPAWN) || !klar) && zeile("o/" + d.id) != null) return mitRezept(treffer(klar ? 2 : 1, d, erz(d)));
				if (will.contains(Absicht.ABBAU) && zeile("x/" + d.id) != null) return treffer(3, d, abbau(d));
				List<String[]> mobs = zeilen("<d/" + d.id);
				if (will.contains(Absicht.DROP) && mobs.size() == 1 && zeilen("<k/" + d.id).isEmpty()) return treffer(3, d, mobDrop(ding('m', mobs.get(0)[1]), d.id));
				boolean quelle = will.contains(Absicht.DROP) || will.contains(Absicht.WO) || will.contains(Absicht.INHALT) || will.contains(Absicht.HANDEL) || will.contains(Absicht.SPAWN);
				boolean werte = will.contains(Absicht.SCHADEN) || will.contains(Absicht.HALTBAR) || will.contains(Absicht.BRENNSTOFF) || will.contains(Absicht.KOMPOST) || will.contains(Absicht.WIRKUNG);
				return mitRezept(treffer(quelle || werte ? 2 : 1, d, gegenstand(d)));
			case 'z': return treffer(klar ? 2 : 1, d, zauber(d));
			case 'b': return treffer(klar ? 2 : 1, d, biom(d));
			case 'e': return treffer(klar ? 2 : 1, d, effekt(d));
			case 'p': return treffer(3, d, trank(d));
			case 'f': return treffer(3, d, handel(d));
			case 's': return treffer(klar ? 2 : 1, d, struktur(d));
			default: return treffer(3, d, tabelle(d));
		}
	}

	// ================================================================ Antworten zusammensetzen

	/** Schreibt Text und Tabelle einer Antwort; wird für jede Sprache einmal aufgerufen. */
	private interface Bau { void bau(Blatt b, boolean en); }

	private static final class Blatt {
		final boolean en;
		final StringBuilder text = new StringBuilder();
		HelferWissen.Tabelle tabelle;

		Blatt(boolean en) { this.en = en; }

		/** Hängt einen Absatz an. */
		Blatt satz(String de, String englisch) {
			String s = en ? englisch : de;
			if (s.isEmpty()) return this;
			if (text.length() > 0) text.append('\n');
			text.append(s);
			return this;
		}

		HelferWissen.Tabelle tabelle(String... kopf) { return tabelle = new HelferWissen.Tabelle(kopf); }
	}

	private static Treffer treffer(int sicherheit, Ding d, Bau bau) {
		Blatt de = new Blatt(false), en = new Blatt(true);
		bau.bau(de, false);
		bau.bau(en, true);
		HelferWissen.Eintrag e = new HelferWissen.Eintrag("", de.text.toString(), en.text.toString());
		e.tabelleDe = leer(de.tabelle);
		e.tabelleEn = leer(en.tabelle);
		if (d.art == 's') {
			List<String[]> t = zeilen("<T/" + d.id);
			if (t.size() > 1) for (int i = 0; i < Math.min(3, t.size()); i++) e.frage(t.get(i)[3], t.get(i)[4]);
		}
		return new Treffer(e, sicherheit, d);
	}

	/** Zeigt zu einem Gegenstand auch sein Rezept, wenn es eins gibt. */
	private static Treffer mitRezept(Treffer t) {
		Rezepte.Rezept r = rezept(t.ding.id);
		if (r != null) t.eintrag.rezept(r);
		return t;
	}

	private static HelferWissen.Tabelle leer(HelferWissen.Tabelle t) { return t == null || t.zeilen.isEmpty() ? null : t; }

	// ---------------------------------------------------------------- Zahlen und Namen

	private static String komma(String s, boolean en) { return en ? s.replace(',', '.') : s.replace('.', ','); }

	/** „2.5“ → „2,5 %“; auch Spannen wie „50–66.67“. */
	private static String prozent(String p, boolean en) {
		StringBuilder b = new StringBuilder();
		for (String teil : p.split("–")) {
			double x = Double.parseDouble(teil);
			if (b.length() > 0) b.append('–');
			b.append(rund(x, x >= 10 ? 1 : 2));
		}
		return komma(b.toString(), en) + (en ? "%" : " %");
	}

	private static String rund(double x, int stellen) {
		String s = String.format(Locale.ROOT, "%." + stellen + "f", x);
		return s.contains(".") ? s.replaceAll("0+$", "").replaceAll("\\.$", "") : s;
	}

	private static String menge(String von, String bis) { return von.equals(bis) ? von : von + "–" + bis; }

	/** Id ohne Zusätze für „verzaubert“ und Trankart. */
	private static String grund(String id) {
		int g = id.indexOf('=');
		if (g > 0) id = id.substring(0, g);
		return id.endsWith("*") ? id.substring(0, id.length() - 1) : id;
	}

	/** Anzeigename eines Schlüssels aus den Daten, siehe {@code gegenstand()} in spielwissen.py. */
	private static String name(String id, boolean en) {
		if (id.startsWith("=")) {
			Ding k = ding('k', id.substring(1));
			return k == null ? id : k.name(en);
		}
		Ding d = ding('i', grund(id));
		String n = d == null ? grund(id).replace('_', ' ') : d.name(en);
		if (id.contains("=")) {
			String trank = id.substring(id.indexOf('=') + 1);
			Ding p = ding('p', trank.replaceFirst("^(long|strong)_", ""));
			String pn = p == null ? trank : p.name(en).replaceFirst("^(Trank (der|des) |Potion of (the )?)", "") + (trank.startsWith("strong_") ? " II" : "");
			return "water".equals(trank) ? en ? "Water Bottle" : "Wasserflasche" : n + " (" + pn + ")";
		}
		return id.endsWith("*") ? n + (en ? " (enchanted)" : " (verzaubert)") : n;
	}

	/** Bild zu einem Schlüssel: Gegenstand, den beide Oberflächen zeichnen können. */
	private static String bild(String id) {
		if (id.startsWith("=")) return "filled_map";
		if ("#creeper_drop_music_discs".equals(id)) return "music_disc_cat";
		return id.startsWith("#") || id.startsWith("~") ? "white_" + id.substring(1) : grund(id);
	}

	private static String mobBild(String mob) {
		switch (mob) {
			case "ender_dragon": return "dragon_head";
			case "wither": return "nether_star";
			default: return ding('i', mob + "_spawn_egg") != null ? mob + "_spawn_egg" : "spawner";
		}
	}

	private static String tabellenBild(String art) {
		switch (art) {
			case "angeln": return "fishing_rod";
			case "tausch": return "gold_ingot";
			case "spawner": return "trial_spawner";
			case "pinsel": return "brush";
			case "krug": return "decorated_pot";
			case "geschenk": return "bundle";
			default: return "chest";
		}
	}

	private static String aufzaehlung(List<String> l, boolean en) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < l.size(); i++) b.append(i == 0 ? "" : i == l.size() - 1 ? en ? " and " : " und " : ", ").append(l.get(i));
		return b.toString();
	}

	private static List<String> namen(String[] ids, int hoechstens, boolean en) {
		List<String> l = new ArrayList<>();
		for (String i : ids) {
			if (i.isEmpty()) continue;
			if (l.size() == hoechstens) { l.add(en ? "more" : "weitere"); break; }
			l.add(name(i, en));
		}
		return l;
	}

	private static String roemisch(int n) { return n <= 0 || n > 5 ? String.valueOf(n) : new String[]{"I", "II", "III", "IV", "V"}[n - 1]; }

	private static String dauer(int sekunden) { return sekunden / 60 + ":" + (sekunden % 60 < 10 ? "0" : "") + sekunden % 60; }

	// ---------------------------------------------------------------- Mobs

	private static List<String[]> drops(Ding mob, String item) {
		List<String[]> l = new ArrayList<>();
		for (String[] d : zeilen("d/" + mob.id)) if (item == null || grund(d[2]).equals(item)) l.add(d);
		return l;
	}

	private static String dropZusatz(String art, boolean en) {
		switch (art) {
			case "spieler": return " *";
			case "getragen": return en ? " (worn) *" : " (getragen) *";
			case "nebenhand": return en ? " (offhand)" : " (Nebenhand)";
			case "skelett": return en ? " (killed by skeleton)" : " (vom Skelett erschossen)";
			case "feuerball": return en ? " (own fireball)" : " (eigener Feuerball)";
			case "blitz": return en ? " (lightning)" : " (Blitz)";
			case "hauptmann": return en ? " (captain)" : " (Hauptmann)";
			case "frosch": return en ? " (eaten by frog)" : " (von Frosch gefressen)";
			default: return "";
		}
	}

	private static void dropTabelle(Blatt b, List<String[]> drops) {
		if (drops.isEmpty()) return;
		boolean stern = false, stufen = false;
		for (String[] d : drops) if (!d[6].equals(d[9])) stufen = true;
		HelferWissen.Tabelle t = stufen ? b.tabelle(b.en ? "Drop" : "Beute", b.en ? "Amount" : "Menge", b.en ? "Chance" : "Chance", "I", "II", "III")
				: b.tabelle(b.en ? "Drop" : "Beute", b.en ? "Amount" : "Menge", "Chance");
		for (String[] d : drops) {
			String zusatz = dropZusatz(d[14], b.en);
			stern |= zusatz.endsWith("*");
			List<String> w = new ArrayList<>();
			w.add(menge(d[3], d[4]));
			for (int i = 0; i < (stufen ? 4 : 1); i++) w.add(prozent(d[6 + i], b.en));
			t.zeile(bild(d[2]), name(d[2], b.en) + zusatz, w);
		}
		List<String> fuss = new ArrayList<>();
		if (stufen) fuss.add(b.en ? "I–III: with Looting. Amounts grow by up to 1 per level." : "I–III: mit Plünderung. Auch die Menge steigt um bis zu 1 je Stufe.");
		if (stern) fuss.add(b.en ? "* only if a player or tamed wolf kills it." : "* nur, wenn ein Spieler oder sein Wolf tötet.");
		t.fuss = String.join(" ", fuss);
	}

	/** Alles über ein Mob; {@code werteZuerst}, wenn nach Leben oder Schaden gefragt wurde. */
	private static Bau mob(final Ding d, final boolean werteZuerst) {
		return (b, en) -> {
			String[] m = zeile("m/" + d.id), t = zeile("M/" + d.id), h = zeile("H/" + d.id);
			if (werteZuerst) b.satz(d.de, d.en);
			else b.satz(d.de + (t == null ? "" : ": " + t[4]), d.en + (t == null ? "" : ": " + t[5]));
			if (m != null) {
				String leben = h != null ? h[2] : m[3];
				String herzen = h != null ? "" : " (" + rund(Double.parseDouble(m[3]) / 2, 1) + (en ? " hearts)" : " Herzen)");
				b.satz("• Leben: " + komma(leben + herzen, false) + ("0".equals(m[5]) ? "" : ", Rüstung " + m[5]), "• Health: " + leben + herzen + ("0".equals(m[5]) ? "" : ", armor " + m[5]));
			}
			if (t != null && !t[3].isEmpty()) {
				List<String> s = new ArrayList<>();
				for (String teil : t[3].split(";")) {
					String[] x = teil.split("\\|");
					s.add(x.length == 1 ? x[0] : (en ? x[1] : x[0]) + " " + x[2]);
				}
				b.satz("• Schaden (Leicht/Normal/Schwer): " + String.join("; ", s), "• Damage (easy/normal/hard): " + komma(String.join("; ", s), true));
			}
			if (t != null) b.satz("• Erfahrung: " + (t[2].isEmpty() ? "keine" : t[2]), "• Experience: " + (t[2].isEmpty() ? "none" : t[2]));
			if (werteZuerst && t != null) b.satz(t[4], t[5]);
			List<String[]> drops = drops(d, null);
			if (drops.isEmpty()) b.satz("Lässt keine Gegenstände fallen.", "Drops no items.");
			dropTabelle(b, drops);
		};
	}

	/** Ein bestimmter Drop, mit Rechnung, wie viele Mobs man dafür braucht. */
	private static Bau mobDrop(final Ding mob, final String item) {
		return (b, en) -> {
			List<String[]> l = drops(mob, item);
			String[] d = l.get(0);
			double p = Double.parseDouble(d[6]) / 100, p3 = Double.parseDouble(d[9]) / 100;
			String was = name(d[2], en);
			if (p >= 0.9999) {
				b.satz(mob.de + ": " + was + " fällt immer (" + menge(d[3], d[4]) + " Stück).", mob.en + ": always drops " + was + " (" + menge(d[3], d[4]) + ").");
			} else if (p > 0) {
				b.satz(mob.de + ": " + was + " fällt mit " + prozent(d[6], false) + " Chance" + (p < 0.6 ? " – im Schnitt bei jedem " + Math.round(1 / p) + ". Mal." : "."),
						mob.en + ": " + was + " has a " + prozent(d[6], true) + " chance" + (p < 0.6 ? " – about 1 in " + Math.round(1 / p) + "." : "."));
				if (p3 > p) b.satz("Mit Plünderung III sind es " + prozent(d[9], false) + (p3 < 0.6 ? ", also etwa jedes " + Math.round(1 / p3) + ". Mal." : "."),
						"With Looting III it is " + prozent(d[9], true) + (p3 < 0.6 ? ", about 1 in " + Math.round(1 / p3) + "." : "."));
				if (p < 0.5) {
					long n = (long) Math.ceil(Math.log(0.1) / Math.log(1 - p)), n3 = (long) Math.ceil(Math.log(0.1) / Math.log(1 - p3));
					b.satz("Für 90 % Sicherheit musst du etwa " + n + " besiegen" + (n3 < n ? " (mit Plünderung III: " + n3 + ")." : "."),
							"To be 90% sure, defeat about " + n + (n3 < n ? " (with Looting III: " + n3 + ")." : "."));
				}
			}
			dropTabelle(b, l);
		};
	}

	private static Bau zucht(final Ding d) {
		return (b, en) -> {
			String[] futter = zeile("l/" + d.id)[2].split(" "), t = zeile("M/" + d.id);
			if (t != null) b.satz(d.de + ": " + t[4], d.en + ": " + t[5]);
			b.satz("Futter: " + aufzaehlung(namen(futter, 12, false), false) + ".", "Food: " + aufzaehlung(namen(futter, 12, true), true) + ".");
			if (!Arrays.asList("mule", "zombie_horse", "camel_husk", "happy_ghast", "parrot", "piglin", "zombie_nautilus", "skeleton_horse").contains(d.id)) {
				b.satz("Züchten: Füttere zwei ausgewachsene Tiere. Danach brauchen sie 5 Minuten Pause; das Junge ist nach 20 Minuten groß.",
						"Breeding: feed two adults. They need a 5 minute break afterwards; the baby grows up in 20 minutes.");
			}
		};
	}

	private static String gruppe(String g, boolean en) {
		switch (g) {
			case "monster": return en ? "Monsters" : "Monster";
			case "creature": return en ? "Animals" : "Tiere";
			case "ambient": case "axolotls": case "underground_water_creature": return en ? "Caves" : "Höhlen";
			case "water_creature": case "water_ambient": return en ? "In water" : "Im Wasser";
			default: return en ? "Other" : "Sonstige";
		}
	}

	private static Bau spawn(final Ding d) {
		return (b, en) -> {
			String[] t = zeile("M/" + d.id);
			b.satz(d.de + (t == null ? "" : ": " + t[4]), d.en + (t == null ? "" : ": " + t[5]));
			List<String[]> l = new ArrayList<>(zeilen("<b/" + d.id));
			if (l.isEmpty()) return;
			Collections.sort(l, (x, y) -> Double.compare(Double.parseDouble(y[4]), Double.parseDouble(x[4])));
			HelferWissen.Tabelle tab = b.tabelle(en ? "Biome" : "Biom", en ? "Count" : "Anzahl", en ? "Share" : "Anteil");
			for (String[] z : l) {
				if (tab.zeilen.size() == 8) break;
				tab.zeile("grass_block", ding('b', z[1]).name(en), Arrays.asList(menge(z[5], z[6]), prozent(z[4], en)));
			}
			String rest = l.size() > 8 ? en ? "And " + (l.size() - 8) + " more biomes. " : "Dazu " + (l.size() - 8) + " weitere Biome. " : "";
			tab.fuss = rest + (en ? "Share among all " : "Anteil an allen Spawns der Gruppe „") + gruppe(l.get(0)[2], en) + (en ? " spawns there." : "“ dort.");
		};
	}

	// ---------------------------------------------------------------- Gegenstände

	private static Rezepte.Rezept rezept(String id) {
		for (Rezepte.Rezept r : Rezepte.ALLE) if (r.id.equals(id)) return r;
		return null;
	}

	private static Map<String, String> werte(String id) {
		Map<String, String> w = new LinkedHashMap<>();
		String[] g = zeile("g/" + id);
		if (g != null) for (String s : g[2].split(" ")) w.put(s.substring(0, s.indexOf('=')), s.substring(s.indexOf('=') + 1));
		return w;
	}

	/** Zahlenwerte eines Gegenstands als Aufzählung. */
	private static void eigenschaften(Blatt b, String id) {
		Map<String, String> w = werte(id);
		List<String> de = new ArrayList<>(), en = new ArrayList<>();
		wert(w, "ad", "Schaden", "damage", de, en);
		wert(w, "as", "Angriffstempo", "attack speed", de, en);
		wert(w, "ar", "Rüstung", "armor", de, en);
		wert(w, "at", "Härte", "toughness", de, en);
		wert(w, "hb", "Haltbarkeit", "durability", de, en);
		wert(w, "hu", "Hunger", "hunger", de, en);
		wert(w, "sa", "Sättigung", "saturation", de, en);
		wert(w, "za", "Zauberkraft", "enchantability", de, en);
		if (w.containsKey("ko")) { de.add("Kompost " + w.get("ko") + " %"); en.add("compost " + w.get("ko") + "%"); }
		if (w.containsKey("br")) {
			double t = Double.parseDouble(w.get("br"));
			de.add("Brennstoff für " + rund(t / 200, 1) + " Gegenstände");
			en.add("fuel for " + rund(t / 200, 1) + " items");
		}
		if (w.containsKey("fe")) { de.add("verbrennt nicht in Lava"); en.add("does not burn in lava"); }
		if (w.containsKey("st")) { de.add("Stapel " + w.get("st")); en.add("stack " + w.get("st")); }
		if (!de.isEmpty()) b.satz("• " + komma(String.join(" · ", de), false), "• " + String.join(" · ", en));
	}

	private static void wert(Map<String, String> w, String schluessel, String de, String en, List<String> lde, List<String> len) {
		String v = w.get(schluessel);
		if (v == null) return;
		lde.add(de + " " + v);
		len.add(en + " " + v);
	}

	private static Bau gegenstand(final Ding d) {
		return (b, en) -> {
			b.satz(d.de, d.en);
			String[] eigen = zeile("B/" + d.id);
			if (eigen != null) b.satz(eigen[2], eigen[3]);
			eigenschaften(b, d.id);
			boolean her = quellen(b, d) || eigen != null;
			String[] o = zeile("o/" + d.id);
			if (o != null) b.satz("• Beste Höhe: " + o[2], "• Best height: " + o[3]);
			String[] x = zeile("x/" + d.id);
			if (!her && o == null && rezept(d.id) == null && x != null && x[9].equals(d.id)) {
				boolean behutsam = zeile("y/" + d.id) != null && "behutsam".equals(zeile("y/" + d.id)[2]);
				b.satz(behutsam ? "Bekommst du nur mit Behutsamkeit." : "Bekommst du, indem du den Block abbaust.", behutsam ? "Only with Silk Touch." : "Get it by mining the block.");
			}
		};
	}

	/** Woher ein Gegenstand kommt: Schmelzen, Schmiedetisch, Mobs, Beute, Blöcke, Handel. */
	private static boolean quellen(Blatt b, Ding d) {
		boolean en = b.en;
		Set<String> aus = new LinkedHashSet<>();
		for (String[] r : zeilen("<r/" + d.id)) {
			if ("smelting".equals(r[1])) aus.addAll(namen(r[5].split(" "), 3, en));
			if ("smithing".equals(r[1])) b.satz("• Schmiedetisch: " + aufzaehlung(namen(r[5].split(" "), 3, false), false), "• Smithing table: " + aufzaehlung(namen(r[5].split(" "), 3, true), true));
		}
		if (!aus.isEmpty()) b.satz("• Im Ofen aus: " + String.join(", ", aus), "• Smelt: " + String.join(", ", aus));

		HelferWissen.Tabelle t = b.tabelle(en ? "Source" : "Quelle", en ? "Amount" : "Menge", "Chance");
		List<String[]> mobs = new ArrayList<>(zeilen("<d/" + d.id));
		sortiere(mobs, 6);
		abschnitt(t, mobs.size(), 8, en ? "Mobs" : "Monster und Tiere", i -> {
			String[] z = mobs.get(i);
			t.zeile(mobBild(z[1]), ding('m', z[1]).name(en) + dropZusatz(z[14], en).replace(" *", ""), Arrays.asList(menge(z[3], z[4]), prozent(z[6], en)));
		}, en);
		List<String[]> truhen = new ArrayList<>(zeilen("<k/" + d.id));
		sortiere(truhen, 5);
		abschnitt(t, truhen.size(), 10, en ? "Chests and loot" : "Truhen und Beute", i -> {
			String[] z = truhen.get(i);
			t.zeile(tabellenBild(zeile("T/" + z[1])[2]), ding('t', z[1]).name(en) + (z[2].endsWith("*") ? en ? ", enchanted" : ", verzaubert" : ""), Arrays.asList(menge(z[3], z[4]), prozent(z[5], en)));
		}, en);
		List<String[]> bloecke = new ArrayList<>();
		for (String[] z : zeilen("<z/" + d.id)) if (!z[1].equals(d.id)) bloecke.add(z);
		sortiere(bloecke, 5);
		abschnitt(t, bloecke.size(), 5, en ? "Blocks" : "Blöcke", i -> {
			String[] z = bloecke.get(i);
			t.zeile(z[1], name(z[1], en), Arrays.asList(menge(z[3], z[4]), prozent(z[5], en)));
		}, en);
		List<String[]> handel = new ArrayList<>(zeilen("<h/" + d.id));
		for (String art : new String[]{"wool", "carpet", "bed", "banner", "dye", "candle", "glazed_terracotta", "terracotta"}) {
			if (d.id.endsWith("_" + art)) { handel.addAll(zeilen("<h/~" + art)); break; }
		}
		abschnitt(t, handel.size(), 5, en ? "Trading (price)" : "Handel (Preis)", i -> {
			String[] z = handel.get(i);
			t.zeile("emerald", haendler(z, en), Arrays.asList(preis(z, en), prozent(z[3], en)));
		}, en);
		return !t.zeilen.isEmpty() || !aus.isEmpty();
	}

	private static void sortiere(List<String[]> l, final int feld) {
		Collections.sort(l, (x, y) -> Double.compare(Double.parseDouble(y[feld]), Double.parseDouble(x[feld])));
	}

	private interface Nummer { void zeile(int i); }

	private static void abschnitt(HelferWissen.Tabelle t, int anzahl, int hoechstens, String titel, Nummer n, boolean en) {
		if (anzahl == 0) return;
		t.titel(titel + (anzahl > hoechstens ? en ? " – top " + hoechstens + " of " + anzahl : " – beste " + hoechstens + " von " + anzahl : ""));
		for (int i = 0; i < Math.min(anzahl, hoechstens); i++) n.zeile(i);
	}

	/** Rezepte, Tränke, Tiere und Händler, die den Gegenstand brauchen. */
	private static Bau nutzen(final Ding d) {
		return (b, en) -> {
			b.satz(d.de + " – dafür kannst du es brauchen:", d.en + " – what it is used for:");
			String[] w = zeile("B/" + d.id);
			Set<String> craften = new LinkedHashSet<>();
			for (Rezepte.Rezept r : Rezepte.ALLE) for (String f : r.felder) if (f.equals(d.id) || f.startsWith("#") && Rezepte.anzeige(f).equals(d.id)) craften.add(en ? r.en : r.de);
			int vorher = b.text.length();
			if (!craften.isEmpty()) b.satz("• Craften: " + kurzListe(craften, 14, false), "• Crafting: " + kurzListe(craften, 14, true));
			Set<String> traenke = new LinkedHashSet<>(), tiere = new LinkedHashSet<>(), haendler = new LinkedHashSet<>(), schmelzen = new LinkedHashSet<>();
			for (Map.Entry<String, List<String[]>> e : ZEILEN.entrySet()) {
				if (e.getKey().startsWith("q/")) for (String[] q : e.getValue()) if (q[2].equals(d.id) && ding('p', q[3]) != null) traenke.add(ding('p', q[3]).name(en));
				if (e.getKey().startsWith("r/smelting")) for (String[] r : e.getValue()) if (Arrays.asList(r[5].split(" ")).contains(d.id)) schmelzen.add(name(r[2], en));
			}
			for (String[] l : zeilen("<l/" + d.id)) tiere.add(ding('m', l[1]).name(en));
			for (String[] h : zeilen(">h/" + d.id)) haendler.add(haendler(h, en) + ": " + h[5] + " → " + h[9] + " " + name(h[8], en));
			if (!schmelzen.isEmpty()) b.satz("• Schmelzen zu: " + kurzListe(schmelzen, 6, false), "• Smelts into: " + kurzListe(schmelzen, 6, true));
			if (!traenke.isEmpty()) b.satz("• Brauen: " + kurzListe(traenke, 10, false), "• Brewing: " + kurzListe(traenke, 10, true));
			if (!tiere.isEmpty()) b.satz("• Futter für: " + kurzListe(tiere, 12, false), "• Food for: " + kurzListe(tiere, 12, true));
			if (!haendler.isEmpty()) b.satz("• Verkaufen an: " + kurzListe(haendler, 6, false), "• Sell to: " + kurzListe(haendler, 6, true));
			eigenschaften(b, d.id);
			if (b.text.length() == vorher) b.satz(w != null ? w[2] : "Ich kenne kein Rezept damit.", w != null ? w[3] : "I know no recipe with it.");
		};
	}

	private static String kurzListe(Set<String> s, int hoechstens, boolean en) {
		List<String> l = new ArrayList<>(s);
		return l.size() <= hoechstens ? String.join(", ", l) : String.join(", ", l.subList(0, hoechstens)) + (en ? " and " : " und ") + (l.size() - hoechstens) + (en ? " more" : " weitere");
	}

	// ---------------------------------------------------------------- Blöcke

	private static Bau erz(final Ding d) {
		return (b, en) -> {
			String[] o = zeile("o/" + d.id);
			b.satz(d.de + " – beste Höhe: " + o[2] + ". " + o[4], d.en + " – best height: " + o[3] + ". " + o[5]);
			String[] ids = o[1].split(" ");
			for (String i : ids) if (i.endsWith("_ore") && !zeilen("z/" + i).isEmpty()) { gluecksTabelle(b, i); return; }
			quellen(b, d);
		};
	}

	private static void gluecksTabelle(Blatt b, String block) {
		boolean en = b.en, stufen = false;
		List<String[]> l = zeilen("z/" + block);
		for (String[] z : l) if (!z[5].equals(z[8]) || !z[9].equals(z[12])) stufen = true;
		HelferWissen.Tabelle t = stufen ? b.tabelle(name(block, en), en ? "Amount" : "Menge", en ? "None" : "Ohne", "I", "II", "III") : b.tabelle(name(block, en), en ? "Amount" : "Menge", "Chance");
		boolean schnitt = false;
		for (String[] z : l) {
			List<String> w = new ArrayList<>();
			w.add(menge(z[3], z[4]));
			boolean immer = "100".equals(z[5]) && "100".equals(z[8]);
			schnitt |= immer && stufen;
			for (int i = 0; i < (stufen ? 4 : 1); i++) w.add(immer && stufen ? "Ø " + komma(z[9 + i], en) : prozent(z[5 + i], en));
			t.zeile(bild(z[2]), name(z[2], en), w);
		}
		String[] y = zeile("y/" + block);
		List<String> fuss = new ArrayList<>();
		if (stufen) fuss.add(en ? "I–III: with Fortune" + (schnitt ? ", Ø = average per block." : ".") : "I–III: mit Glück" + (schnitt ? ", Ø = Schnitt je Block." : "."));
		if (y != null && "behutsam".equals(y[2])) fuss.add(en ? "The block itself only with Silk Touch." : "Den Block selbst nur mit Behutsamkeit.");
		if (y != null && "schere".equals(y[2])) fuss.add(en ? "The block itself with shears." : "Den Block selbst mit der Schere.");
		t.fuss = String.join(" ", fuss);
	}

	private static final String[][] WERKZEUGE = {{"wooden", "2", "0"}, {"stone", "4", "1"}, {"copper", "5", "1"}, {"iron", "6", "2"}, {"golden", "12", "0"}, {"diamond", "8", "3"}, {"netherite", "9", "3"}};

	/** Härte, passendes Werkzeug und Abbauzeiten – gerechnet wie im Spiel (ganze Ticks). */
	private static Bau abbau(final Ding d) {
		return (b, en) -> {
			String[] x = zeile("x/" + d.id);
			double haerte = Double.parseDouble(x[2]);
			if (haerte < 0) {
				b.satz(d.de + " kannst du im Überleben nicht abbauen.", d.en + " cannot be mined in survival.");
				return;
			}
			boolean muss = "1".equals(x[7]);
			int stufe = "stone".equals(x[6]) ? 1 : "iron".equals(x[6]) ? 2 : "diamond".equals(x[6]) ? 3 : 0;
			String[] art = werkzeug(x[5]);
			if (art == null) b.satz(d.de + ": Dafür brauchst du kein bestimmtes Werkzeug.", d.en + ": no special tool needed.");
			else {
				String ab = stufe == 0 ? "" : stufe == 1 ? " (mindestens Stein)" : stufe == 2 ? " (mindestens Eisen)" : " (mindestens Diamant)";
				String from = stufe == 0 ? "" : stufe == 1 ? " (stone or better)" : stufe == 2 ? " (iron or better)" : " (diamond or better)";
				b.satz(d.de + ": Am besten mit " + art[0] + ab + "." + (muss ? " Sonst fällt nichts." : ""), d.en + ": best mined with " + art[1] + from + "." + (muss ? " Otherwise nothing drops." : ""));
			}
			b.satz("• Härte " + komma(x[2], false) + " · Sprengfestigkeit " + komma(x[3], false) + ("0".equals(x[4]) ? "" : " · Licht " + x[4]), "• Hardness " + x[2] + " · blast resistance " + x[3] + ("0".equals(x[4]) ? "" : " · light " + x[4]));
			HelferWissen.Tabelle t = b.tabelle(en ? "Tool" : "Werkzeug", en ? "Time" : "Zeit", en ? "Drops" : "Fällt");
			t.zeile("", en ? "By hand" : "Mit der Hand", Arrays.asList(zeit(haerte, 1, !muss, en), jaNein(!muss, en)));
			if (art != null) for (String[] w : WERKZEUGE) {
				boolean faellt = !muss || Integer.parseInt(w[2]) >= stufe;
				String id = w[0] + "_" + x[5];
				t.zeile(id, name(id, en), Arrays.asList(zeit(haerte, Double.parseDouble(w[1]), faellt, en), jaNein(faellt, en)));
			}
			t.fuss = en ? "Without Efficiency and Haste, standing on the ground." : "Ohne Effizienz und Eile, auf dem Boden stehend.";
		};
	}

	private static String jaNein(boolean ja, boolean en) { return ja ? en ? "yes" : "ja" : en ? "no" : "nein"; }

	private static String zeit(double haerte, double tempo, boolean richtig, boolean en) {
		double jeTick = haerte == 0 ? 1 : tempo / haerte / (richtig ? 30 : 100);
		return jeTick >= 1 ? en ? "instant" : "sofort" : komma(rund(Math.ceil(1 / jeTick - 1e-9) / 20, 2), en) + " s";
	}

	private static String[] werkzeug(String art) {
		switch (art) {
			case "pickaxe": return new String[]{"einer Spitzhacke", "a pickaxe"};
			case "axe": return new String[]{"einer Axt", "an axe"};
			case "shovel": return new String[]{"einer Schaufel", "a shovel"};
			case "hoe": return new String[]{"einer Hacke", "a hoe"};
			default: return null;
		}
	}

	// ---------------------------------------------------------------- Verzauberungen

	private static String gruppenName(String g, String[] dinge, boolean en) {
		switch (g) {
			case "armor": return en ? "all armor" : "alle Rüstungsteile";
			case "head_armor": return en ? "helmets" : "Helme";
			case "leg_armor": return en ? "leggings" : "Beinschutz";
			case "foot_armor": return en ? "boots" : "Stiefel";
			case "bow": return en ? "bows" : "Bögen";
			case "crossbow": return en ? "crossbows" : "Armbrüste";
			case "trident": return en ? "tridents" : "Dreizacke";
			case "mace": return en ? "maces" : "Streitkolben";
			case "fishing": return en ? "fishing rods" : "Angeln";
			case "lunge": return en ? "spears" : "Speere";
			case "sweeping": return en ? "swords" : "Schwerter";
			case "sharp_weapon": case "weapon": return en ? "swords, spears, axes" + ("weapon".equals(g) ? ", maces" : "") : "Schwerter, Speere, Äxte" + ("weapon".equals(g) ? ", Streitkolben" : "");
			case "melee_weapon": return en ? "swords, spears" : "Schwerter, Speere";
			case "fire_aspect": return en ? "swords, spears, maces" : "Schwerter, Speere, Streitkolben";
			case "mining": return en ? "pickaxes, axes, shovels, hoes, shears" : "Spitzhacken, Äxte, Schaufeln, Hacken, Scheren";
			case "mining_loot": return en ? "pickaxes, axes, shovels, hoes" : "Spitzhacken, Äxte, Schaufeln, Hacken";
			case "durability": case "vanishing": return en ? "everything with durability" : "alles mit Haltbarkeit";
			case "equippable": return en ? "everything you can wear" : "alles, was du anziehen kannst";
			default: return kurzListe(new LinkedHashSet<>(namen(dinge, 6, en)), 6, en);
		}
	}

	private static List<String> zauberNamen(String ids, boolean en) {
		List<String> l = new ArrayList<>();
		for (String i : ids.split(" ")) if (ding('z', i) != null) l.add(ding('z', i).name(en));
		return l;
	}

	private static Bau zauber(final Ding d) {
		return (b, en) -> {
			String[] v = zeile("v/" + d.id), t = zeile("Z/" + d.id);
			b.satz(d.de + (t == null ? "" : ": " + t[2]), d.en + (t == null ? "" : ": " + t[3]));
			if (v == null) return;
			b.satz("• Höchste Stufe: " + roemisch(Integer.parseInt(v[2])), "• Highest level: " + roemisch(Integer.parseInt(v[2])));
			b.satz("• Passt auf: " + gruppenName(v[3], v[4].split(" "), false), "• Works on: " + gruppenName(v[3], v[4].split(" "), true));
			if (!v[5].isEmpty()) b.satz("• Nicht zusammen mit: " + aufzaehlung(zauberNamen(v[5], false), false), "• Not together with: " + aufzaehlung(zauberNamen(v[5], true), true));
			List<String> her = new ArrayList<>();
			if ("1".equals(v[6])) her.add(en ? "enchanting table" : "Zaubertisch");
			if ("1".equals(v[7])) her.add(en ? "librarian" : "Bibliothekar");
			her.add(en ? "chests" : "Truhen");
			if ("1".equals(v[7])) her.add(en ? "fishing" : "Angeln");
			b.satz("• Woher: " + aufzaehlung(her, false) + ("1".equals(v[8]) ? " – nicht vom Zaubertisch" : ""), "• Source: " + aufzaehlung(her, true) + ("1".equals(v[8]) ? " – not from the enchanting table" : ""));
		};
	}

	private static Bau passtDrauf(final Ding z, final Ding item) {
		return (b, en) -> {
			String[] v = zeile("v/" + z.id), t = zeile("Z/" + z.id);
			boolean ja = Arrays.asList(v[4].split(" ")).contains(item.id);
			b.satz(ja ? "Ja, " + z.de + " geht auf " + item.de + " – höchstens Stufe " + roemisch(Integer.parseInt(v[2])) + "." : "Nein, " + z.de + " geht nicht auf " + item.de + ". Es passt auf: " + gruppenName(v[3], v[4].split(" "), false) + ".",
					ja ? "Yes, " + z.en + " works on " + item.en + " – up to level " + roemisch(Integer.parseInt(v[2])) + "." : "No, " + z.en + " does not work on " + item.en + ". It works on: " + gruppenName(v[3], v[4].split(" "), true) + ".");
			if (t != null) b.satz(t[2], t[3]);
			if (!v[5].isEmpty()) b.satz("• Nicht zusammen mit: " + aufzaehlung(zauberNamen(v[5], false), false), "• Not together with: " + aufzaehlung(zauberNamen(v[5], true), true));
		};
	}

	private static Bau verzauberungen(final Ding d) {
		return (b, en) -> {
			b.satz("Diese Verzauberungen passen auf " + d.de + ":", "These enchantments work on " + d.en + ":");
			HelferWissen.Tabelle t = b.tabelle(en ? "Enchantment" : "Verzauberung", "Max.", en ? "Not with" : "Nicht mit");
			Set<String> da = new HashSet<>();
			for (String[] v : zeilen("<v/" + d.id)) da.add(v[1]);
			for (String[] v : zeilen("<v/" + d.id)) {
				List<String> gegen = new ArrayList<>();
				for (String g : v[5].split(" ")) if (da.contains(g)) gegen.add(ding('z', g).name(en));
				t.zeile("enchanted_book", ding('z', v[1]).name(en), Arrays.asList(roemisch(Integer.parseInt(v[2])), gegen.isEmpty() ? "–" : gegen.size() > 1 ? gegen.get(0) + " +" + (gegen.size() - 1) : gegen.get(0)));
			}
			String za = werte(d.id).get("za");
			if (za != null) t.fuss = en ? "Enchantability " + za + " (higher = better results at the table)." : "Zauberkraft " + za + " (höher = bessere Ergebnisse am Zaubertisch).";
		};
	}

	// ---------------------------------------------------------------- Effekte und Tränke

	private static Bau effekt(final Ding d) {
		return (b, en) -> {
			String[] t = zeile("E/" + d.id);
			b.satz("Effekt " + d.de + (t == null ? "" : ": " + t[2]), "Effect " + d.en + (t == null ? "" : ": " + t[3]));
			HelferWissen.Tabelle tab = b.tabelle(en ? "Potion" : "Trank", en ? "Level" : "Stufe", en ? "Time" : "Dauer");
			for (String[] p : zeilen("<p/" + d.id)) trankZeile(tab, p, d.id, en);
		};
	}

	private static void trankZeile(HelferWissen.Tabelle t, String[] p, String nur, boolean en) {
		String grund = p[1].replaceFirst("^(long|strong)_", "");
		Ding d = ding('p', grund);
		if (d == null) return;
		String art = p[1].startsWith("long_") ? en ? " + redstone" : " + Redstone" : p[1].startsWith("strong_") ? en ? " + glowstone" : " + Glowstone" : "";
		for (String e : p[2].split(" ")) {
			String[] x = e.split(":");
			if (nur != null && !x[0].equals(nur)) continue;
			int s = Integer.parseInt(x[2]);
			String was = nur != null ? d.name(en) : ding('e', x[0]).name(en);
			t.zeile("potion", was + art, Arrays.asList(roemisch(Integer.parseInt(x[1])), s < 1 ? en ? "instant" : "sofort" : dauer(s)));
		}
	}

	private static Bau trank(final Ding d) {
		return (b, en) -> {
			List<String> schritte = new ArrayList<>();
			String p = d.id;
			for (int i = 0; i < 5 && !"water".equals(p); i++) {
				List<String[]> her = zeilen("<q/" + p);
				if (her.isEmpty()) break;
				String[] q = her.get(0);
				for (String[] x : her) if ("awkward".equals(x[1])) q = x;
				schritte.add(0, name(q[2], en));
				p = q[1];
			}
			if ("water".equals(p) && !schritte.isEmpty()) {
				String kette = String.join(" → ", schritte);
				b.satz(d.de + " brauen: Wasserflasche → " + kette + ". Der Braustand braucht Lohenstaub als Brennstoff.", "Brewing " + d.en + ": water bottle → " + kette + ". The brewing stand needs blaze powder as fuel.");
			} else {
				b.satz(d.de + " kannst du nicht brauen.", d.en + " cannot be brewed.");
			}
			b.satz("• Redstone verlängert, Glowstonestaub verstärkt (nicht bei allen), Schwarzpulver macht einen Wurftrank, Drachenatem daraus einen Verweiltrank.",
					"• Redstone makes it last longer, glowstone dust stronger (not all), gunpowder makes it a splash potion, dragon's breath then a lingering one.");
			HelferWissen.Tabelle t = b.tabelle(en ? "Effect" : "Wirkung", en ? "Level" : "Stufe", en ? "Time" : "Dauer");
			for (String v : new String[]{"", "long_", "strong_"}) for (String[] z : zeilen("p/" + v + d.id)) if (!z[2].isEmpty()) trankZeile(t, z, null, en);
			for (String[] z : zeilen("p/" + d.id)) for (String e : z[2].split(" ")) {
				String[] t2 = zeile("E/" + e.split(":")[0]);
				if (t2 != null) b.satz("• " + ding('e', t2[1]).de + ": " + t2[2], "• " + ding('e', t2[1]).en + ": " + t2[3]);
			}
		};
	}

	// ---------------------------------------------------------------- Handel

	private static final String[] STUFEN_DE = {"", "Neuling", "Lehrling", "Geselle", "Experte", "Meister"}, STUFEN_EN = {"", "Novice", "Apprentice", "Journeyman", "Expert", "Master"};

	private static String haendler(String[] h, boolean en) {
		if ("wandering_trader".equals(h[1])) return ding('m', h[1]).name(en);
		return ding('f', h[1]).name(en) + (en ? ", level " : ", Stufe ") + h[2];
	}

	private static String preis(String[] h, boolean en) {
		String erster = h[5] + ("emerald".equals(h[4]) ? en ? " em." : " Smar." : "× " + name(h[4], en));
		return h[6].isEmpty() ? erster : erster + " + " + name(h[6], en);
	}

	private static Bau handel(final Ding d) {
		return (b, en) -> {
			String[] w = zeile("W/" + d.id);
			if (w != null) b.satz(d.de + " – Arbeitsblock: " + name(w[2], false) + ". Auf jeder Stufe bekommt er zwei zufällige Angebote; die Chance steht dahinter.",
					d.en + " – job site block: " + name(w[2], true) + ". It gets two random offers per level; the chance is shown.");
			else {
				String[] m = zeile("M/" + d.id);
				b.satz(d.de + ": " + (m == null ? "" : m[4]), d.en + ": " + (m == null ? "" : m[5]));
			}
			HelferWissen.Tabelle t = b.tabelle(en ? "You get" : "Du bekommst", en ? "You give" : "Du gibst", "Chance");
			String stufe = "0";
			for (String[] h : zeilen("h/" + d.id)) {
				if (!h[2].equals(stufe)) t.titel((en ? "Level " : "Stufe ") + h[2] + " – " + (en ? STUFEN_EN : STUFEN_DE)[Integer.parseInt(h[2])]);
				stufe = h[2];
				String was = (h[9].equals("1") ? "" : h[9] + "× ") + name(h[8], en) + ("verzaubert".equals(h[10]) ? en ? " (enchanted)" : " (verzaubert)" : "");
				t.zeile(bild(h[8]), was, Arrays.asList(preis(h, en), prozent(h[3], en)));
			}
		};
	}

	private static Bau berufe() {
		return (b, en) -> {
			b.satz("Dorfbewohner bekommen ihren Beruf durch einen Arbeitsblock in der Nähe. Frag mich nach einem Beruf, dann zeige ich alle Angebote mit Preisen.",
					"Villagers get their job from a job site block nearby. Ask me about a job and I show all offers with prices.");
			HelferWissen.Tabelle t = b.tabelle(en ? "Job" : "Beruf", en ? "Job site block" : "Arbeitsblock");
			for (String f : "armorer butcher cartographer cleric farmer fisherman fletcher leatherworker librarian mason shepherd toolsmith weaponsmith".split(" ")) {
				String block = zeile("W/" + f)[2];
				t.zeile(block, ding('f', f).name(en), Collections.singletonList(name(block, en)));
			}
		};
	}

	// ---------------------------------------------------------------- Biome, Strukturen und Truhen

	private static Bau biom(final Ding d) {
		return (b, en) -> {
			b.satz(d.de + " – das spawnt hier:", d.en + " – what spawns here:");
			HelferWissen.Tabelle t = b.tabelle("Mob", en ? "Count" : "Anzahl", en ? "Share" : "Anteil");
			String letzte = "";
			for (String art : new String[]{"creature", "monster", "water_creature", "water_ambient", "ambient", "axolotls", "underground_water_creature", "misc"}) {
				for (String[] z : zeilen("b/" + d.id)) {
					if (!z[2].equals(art)) continue;
					String g = gruppe(art, en);
					if (!g.equals(letzte)) t.titel(letzte = g);
					t.zeile(mobBild(z[3]), ding('m', z[3]).name(en), Arrays.asList(menge(z[5], z[6]), prozent(z[4], en)));
				}
			}
			t.fuss = en ? "Share within each group. Structures have their own mobs." : "Anteil jeweils in seiner Gruppe. Strukturen haben eigene Mobs.";
		};
	}

	/** Besonders begehrte Beute – steht bei Strukturen mit mehreren Truhen in der Übersicht. */
	private static final Set<String> BEGEHRT = new HashSet<>(Arrays.asList("diamond", "emerald", "netherite_ingot", "netherite_scrap", "ancient_debris", "enchanted_golden_apple", "golden_apple",
			"enchanted_book", "saddle", "name_tag", "heavy_core", "trident", "ender_pearl", "obsidian", "iron_ingot", "gold_ingot", "heart_of_the_sea", "echo_shard", "netherite_upgrade_smithing_template",
			"experience_bottle", "music_disc_pigstep", "music_disc_otherside", "totem_of_undying", "sniffer_egg", "map", "diamond_sword", "diamond_chestplate", "diamond_pickaxe", "wind_charge", "trial_key", "ominous_trial_key"));

	private static List<String[]> fundstellen(Ding ort, String item) {
		List<String[]> l = new ArrayList<>();
		if (ort.art == 't') {
			for (String[] k : zeilen("k/" + ort.id)) if (grund(k[2]).equals(item)) l.add(k);
		} else {
			for (String[] t : zeilen("<T/" + ort.id)) for (String[] k : zeilen("k/" + t[1])) if (grund(k[2]).equals(item)) l.add(k);
		}
		return l;
	}

	private static Bau ortGegenstand(final Ding ort, final Ding item) {
		return (b, en) -> {
			List<String[]> l = fundstellen(ort, item.id);
			sortiere(l, 5);
			double p = Double.parseDouble(l.get(0)[5]) / 100;
			boolean truhe = "truhe".equals(zeile("T/" + l.get(0)[1])[2]);
			b.satz(item.de + " – " + ort.de + ": " + (l.size() > 1 ? "bis zu " : "") + prozent(l.get(0)[5], false) + " Chance je " + (truhe ? "Truhe" : "Versuch") + (p < 0.6 ? ", also etwa 1 zu " + Math.round(1 / p) + "." : "."),
					item.en + " – " + ort.en + ": " + (l.size() > 1 ? "up to a " : "a ") + prozent(l.get(0)[5], true) + " chance per " + (truhe ? "chest" : "try") + (p < 0.6 ? ", about 1 in " + Math.round(1 / p) + "." : "."));
			HelferWissen.Tabelle t = b.tabelle(en ? "Where" : "Wo", en ? "Amount" : "Menge", "Chance");
			for (String[] k : l) t.zeile(tabellenBild(zeile("T/" + k[1])[2]), ding('t', k[1]).name(en) + (k[2].endsWith("*") ? en ? ", enchanted" : ", verzaubert" : ""), Arrays.asList(menge(k[3], k[4]), prozent(k[5], en)));
		};
	}

	private static void beuteZeile(HelferWissen.Tabelle t, String[] k, boolean en) {
		t.zeile(bild(k[2]), name(k[2], en), Arrays.asList(menge(k[3], k[4]), prozent(k[5], en)));
	}

	private static Bau struktur(final Ding d) {
		return (b, en) -> {
			String[] s = zeile("S/" + d.id);
			b.satz(d.de + ": " + s[5], d.en + ": " + s[6]);
			List<String[]> tabellen = zeilen("<T/" + d.id);
			if (tabellen.isEmpty()) return;
			HelferWissen.Tabelle t = b.tabelle(en ? "Loot" : "Beute", en ? "Amount" : "Menge", "Chance");
			if (tabellen.size() == 1) {
				for (String[] k : zeilen("k/" + tabellen.get(0)[1])) beuteZeile(t, k, en);
				t.fuss = en ? "Amount per stack, chance per chest." : "Menge je Stapel, Chance je Truhe.";
				return;
			}
			for (String[] tab : tabellen) {
				List<String[]> gut = new ArrayList<>();
				for (String[] k : zeilen("k/" + tab[1])) if (BEGEHRT.contains(grund(k[2]))) gut.add(k);
				if (gut.isEmpty()) continue;
				t.titel(en ? tab[4] : tab[3]);
				for (int i = 0; i < Math.min(tabellen.size() > 6 ? 3 : 6, gut.size()); i++) beuteZeile(t, gut.get(i), en);
			}
			t.fuss = en ? "Only the best loot – ask me about one chest for everything." : "Nur die beste Beute – frag nach einer Truhe, dann zeige ich alles.";
		};
	}

	private static Bau tabelle(final Ding d) {
		return (b, en) -> {
			String art = zeile("T/" + d.id)[2];
			boolean truhe = "truhe".equals(art);
			b.satz(d.de + (truhe ? " – das kann in der Truhe sein:" : " – das kannst du bekommen:"), d.en + (truhe ? " – possible chest loot:" : " – possible loot:"));
			if ("angeln".equals(art)) b.satz("Fisch 85 %, Schrott 10 %, Schatz 5 %. Schätze gibt es nur in offenem Wasser (5×4×5 Blöcke frei). Mit Glück des Meeres III: 11,3 % Schatz.",
					"Fish 85%, junk 10%, treasure 5%. Treasure needs open water (5×4×5 blocks). With Luck of the Sea III: 11.3% treasure.");
			HelferWissen.Tabelle t = b.tabelle(en ? "Loot" : "Beute", en ? "Amount" : "Menge", "Chance");
			for (String[] k : zeilen("k/" + d.id)) beuteZeile(t, k, en);
			t.fuss = truhe ? en ? "Amount per stack, chance per chest." : "Menge je Stapel, Chance je Truhe." : "";
		};
	}
}
