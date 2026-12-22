package de.bambus.client.emote;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.bambus.quests.Quests;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Ein selbst gebautes Emote: ein paar Schlüsselbilder (Haltung zu einem Zeitpunkt), dazwischen wird weich
 * übergeblendet. Lässt sich als JSON speichern und als normales {@link Emote} abspielen.
 */
public final class EmoteEntwurf {

	public static final float MIN_DAUER = 0.3f, MAX_DAUER = 20f;
	public static final int MAX_BILDER = 120;
	public static final int MAX_PREIS = 9999;
	/** Kleinster Abstand zweier Schlüsselbilder in Sekunden. */
	public static final float ABSTAND = 0.02f;
	private static final int MAX_MUSTER = 32;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	/** Wie es von einem Schlüsselbild zum nächsten geht. */
	public enum Uebergang {
		WEICH("Weich"), GLEICH("Gleichmäßig"), SPRUNG("Sprung");

		public final String titel;

		Uebergang(String titel) {
			this.titel = titel;
		}

		float kurve(float k) {
			return switch (this) {
				case WEICH -> k * k * (3 - 2 * k);
				case GLEICH -> k;
				case SPRUNG -> 0;
			};
		}

		public Uebergang naechster() {
			return values()[(ordinal() + 1) % values().length];
		}
	}

	/** Ein Schlüsselbild: Haltung (Werte je {@link Kanal}) zu einem Zeitpunkt. */
	public static final class Bild {
		public float zeit;
		public Uebergang uebergang = Uebergang.WEICH;
		public final float[] werte;

		public Bild(float zeit, float[] werte) {
			this.zeit = zeit;
			this.werte = werte.clone();
		}
	}

	/** Partikel für eigene Emotes: {Id des eingebauten Emotes, dessen Effekt benutzt wird, Name}. */
	public static final String[][] EFFEKTE = {
			{"", "Keiner"}, {"umarmung", "Herzen"}, {"aura", "Leuchtspur"}, {"rundum", "Feuerwerk"},
			{"feuersprung", "Flammen"}, {"gruselgroove", "Seelen"}, {"tauchgang", "Blasen"}, {"paddelkreisel", "Spritzer"}};

	public String name = "Neues Emote";
	public String beschreibung = "";
	public int farbe = 0xFF3DFF8A;
	public boolean schleife = true;
	public float dauer = 2f;
	/** Beat oder null. */
	public Takt takt;
	public String effekt = "";
	/** So viele Blätter kostet es, das Emote freizuschalten (0 = für alle frei). */
	public int preis = Quests.preis("emote", "");
	/** Nach Zeit sortiert, nie leer. */
	public final List<Bild> bilder = new ArrayList<>();

	public EmoteEntwurf() {
		bilder.add(new Bild(0, Kanal.grundhaltung()));
	}

	// ================================================================ Bewegung

	/** Haltung zum Zeitpunkt t (bei Schleifen läuft es am Ende in das erste Bild zurück). */
	public float[] werteBei(float t) {
		t = schleife ? ((t % dauer) + dauer) % dauer : Math.max(0, Math.min(t, dauer));
		int i = bilder.size() - 1;
		while (i >= 0 && bilder.get(i).zeit > t) i--;
		Bild a, b;
		float von, bis;
		int letztes = bilder.size() - 1;
		if (i >= 0 && i < letztes) {
			a = bilder.get(i);
			b = bilder.get(i + 1);
			von = a.zeit;
			bis = b.zeit;
		} else if (!schleife || letztes == 0) {
			return bilder.get(Math.max(i, 0)).werte.clone();
		} else {   // über das Ende der Schleife hinweg
			a = bilder.get(letztes);
			b = bilder.get(0);
			von = i < 0 ? a.zeit - dauer : a.zeit;
			bis = i < 0 ? b.zeit : b.zeit + dauer;
		}
		float k = bis - von < 1e-4f ? 0 : a.uebergang.kurve((t - von) / (bis - von));
		float[] w = a.werte.clone();
		for (int n = 0; n < w.length; n++) w[n] += (b.werte[n] - w[n]) * k;
		return w;
	}

	/** Das Schlüsselbild an dieser Stelle – oder null. */
	public Bild bildBei(float t) {
		for (Bild b : bilder) if (Math.abs(b.zeit - t) < ABSTAND) return b;
		return null;
	}

	/** Legt an dieser Stelle ein Schlüsselbild mit der gerade sichtbaren Haltung an (oder nimmt das vorhandene). */
	public Bild bildAnlegen(float t) {
		Bild da = bildBei(t);
		if (da != null || bilder.size() >= MAX_BILDER) return da;
		// werteBei(dauer) wäre bei Schleifen schon wieder der Anfang – das passt genau für ein Bild am Ende
		Bild neu = new Bild(t, werteBei(t));
		for (Bild b : bilder) if (b.zeit < t) neu.uebergang = b.uebergang;
		bilder.add(neu);
		sortiere();
		return neu;
	}

	public void sortiere() {
		bilder.sort(Comparator.comparingDouble(b -> b.zeit));
	}

	/** Dieses Emote zum Abspielen. Spätere Änderungen am Entwurf wirken sofort mit. */
	public Emote alsEmote(String id) {
		Emote vorbild = effekt.isEmpty() ? null : Emotes.nachId(effekt);
		return new Emote(id, name, beschreibung, farbe, schleife, dauer, preis, (p, t) -> Kanal.anwenden(werteBei(t), p),
				takt, vorbild == null ? null : vorbild.effekt());
	}

	// ================================================================ JSON

	public String alsJson() {
		JsonObject o = new JsonObject();
		o.addProperty("format", 1);
		o.addProperty("name", name);
		o.addProperty("beschreibung", beschreibung);
		o.addProperty("farbe", String.format(Locale.ROOT, "#%06X", farbe & 0xFFFFFF));
		o.addProperty("schleife", schleife);
		o.addProperty("dauer", runde(dauer));
		o.addProperty("preis", preis);
		if (!effekt.isEmpty()) o.addProperty("effekt", effekt);
		if (takt != null) {
			JsonObject t = new JsonObject();
			t.addProperty("tempo", takt.ticksProAchtel());
			t.addProperty("kick", takt.kick());
			t.addProperty("snare", takt.snare());
			t.addProperty("hat", takt.hat());
			t.addProperty("bass", takt.bass());
			t.addProperty("melodie", takt.melodie());
			o.add("takt", t);
		}
		float[] grund = Kanal.grundhaltung();
		JsonArray liste = new JsonArray();
		for (Bild b : bilder) {
			JsonObject j = new JsonObject();
			j.addProperty("zeit", runde(b.zeit));
			if (b.uebergang != Uebergang.WEICH) j.addProperty("uebergang", b.uebergang.name().toLowerCase(Locale.ROOT));
			JsonObject pose = new JsonObject();
			for (Kanal k : Kanal.ALLE) {   // nur, was von der Grundhaltung abweicht
				float w = b.werte[k.ordinal()];
				if (Math.abs(w - grund[k.ordinal()]) > 0.005f) pose.addProperty(k.id(), runde(w));
			}
			j.add("pose", pose);
			liste.add(j);
		}
		o.add("bilder", liste);
		return GSON.toJson(o);
	}

	private static double runde(float w) {
		return Math.round(w * 100) / 100.0;
	}

	/** Liest ein Emote; unsinnige Werte werden begrenzt. IllegalArgumentException, wenn es gar kein Emote ist. */
	public static EmoteEntwurf ausJson(String text) {
		try {
			JsonObject o = JsonParser.parseString(text).getAsJsonObject();
			EmoteEntwurf e = new EmoteEntwurf();
			e.name = kurz(wort(o, "name", e.name), 24);
			if (e.name.isBlank()) e.name = "Neues Emote";
			e.beschreibung = kurz(wort(o, "beschreibung", ""), 60);
			e.farbe = 0xFF000000 | Integer.parseInt(wort(o, "farbe", "#3DFF8A").replace("#", ""), 16);
			e.schleife = !o.has("schleife") || o.get("schleife").getAsBoolean();
			e.dauer = klemme(zahl(o, "dauer", 2), MIN_DAUER, MAX_DAUER);
			e.preis = Math.round(klemme(zahl(o, "preis", e.preis), 0, MAX_PREIS));
			String effekt = wort(o, "effekt", "");
			for (String[] x : EFFEKTE) if (x[0].equals(effekt)) e.effekt = effekt;
			if (o.has("takt") && o.get("takt").isJsonObject()) {
				JsonObject t = o.getAsJsonObject("takt");
				e.takt = new Takt(Math.round(klemme(zahl(t, "tempo", 5), 2, 12)), muster(t, "kick"), muster(t, "snare"),
						muster(t, "hat"), muster(t, "bass"), muster(t, "melodie"));
			}
			JsonArray liste = o.getAsJsonArray("bilder");
			if (liste == null || liste.isEmpty()) throw new IllegalArgumentException("keine Schlüsselbilder");
			e.bilder.clear();
			for (JsonElement x : liste) {
				if (e.bilder.size() >= MAX_BILDER) break;
				JsonObject j = x.getAsJsonObject();
				Bild b = new Bild(klemme(zahl(j, "zeit", 0), 0, e.dauer), Kanal.grundhaltung());
				for (Uebergang u : Uebergang.values()) if (u.name().equalsIgnoreCase(wort(j, "uebergang", ""))) b.uebergang = u;
				JsonObject pose = j.has("pose") ? j.getAsJsonObject("pose") : new JsonObject();
				for (Kanal k : Kanal.ALLE) {
					float weit = k.inBloecken() ? 10 : 3600;
					b.werte[k.ordinal()] = klemme(zahl(pose, k.id(), b.werte[k.ordinal()]), -weit, weit);
				}
				if (e.bildBei(b.zeit) == null) e.bilder.add(b);
			}
			e.sortiere();
			return e;
		} catch (IllegalArgumentException ex) {
			throw ex;
		} catch (RuntimeException ex) {   // kaputtes JSON oder falsche Typen
			throw new IllegalArgumentException("kein gültiges Emote", ex);
		}
	}

	private static String wort(JsonObject o, String feld, String sonst) {
		return o.has(feld) ? o.get(feld).getAsString() : sonst;
	}

	private static float zahl(JsonObject o, String feld, float sonst) {
		if (!o.has(feld)) return sonst;
		float w = o.get(feld).getAsFloat();
		return Float.isFinite(w) ? w : sonst;
	}

	private static String kurz(String s, int max) {
		return s.length() > max ? s.substring(0, max) : s;
	}

	private static float klemme(float w, float von, float bis) {
		return Math.max(von, Math.min(bis, w));
	}

	/** Muster einer Beat-Spur: nur Kleinbuchstaben und Pausen. */
	private static String muster(JsonObject o, String feld) {
		if (!o.has(feld) || o.get(feld).isJsonNull()) return null;
		return kurz(o.get(feld).getAsString(), MAX_MUSTER).toLowerCase(Locale.ROOT).replaceAll("[^a-z]", ".");
	}

	// ================================================================ Eingebautes Emote als Vorlage

	private static final float RASTER = 0.025f, GENAU = 5f;

	/** Baut ein eingebautes Emote mit Schlüsselbildern nach – als Ausgangspunkt für ein eigenes. */
	public static EmoteEntwurf ausEmote(Emote e) {
		EmoteEntwurf n = new EmoteEntwurf();
		n.name = kurz(e.name() + " 2", 24);
		n.beschreibung = e.beschreibung();
		n.farbe = e.farbe();
		n.schleife = e.schleife();
		n.takt = e.takt();
		n.preis = e.preis();
		for (String[] x : EFFEKTE) if (x[0].equals(e.id())) n.effekt = x[0];
		n.dauer = Math.max(MIN_DAUER, e.schleife() ? periode(e) : e.dauer());
		int schritte = Math.max(2, Math.round(n.dauer / RASTER));
		float[][] proben = new float[schritte + 1][];
		for (int i = 0; i <= schritte; i++) proben[i] = probe(e, n.dauer * i / schritte);
		n.bilder.clear();
		n.naehere(proben, 0, schritte);
		n.bilder.add(new Bild(n.dauer, proben[schritte]));
		return n;
	}

	private static float[] probe(Emote e, float t) {
		return Kanal.werte(e.pose(t, new Pose()));
	}

	/** Teilt ein Stück so lange, bis ein Übergang zwischen zwei Bildern die Bewegung gut genug trifft. */
	private void naehere(float[][] proben, int von, int bis) {
		Uebergang bester = Uebergang.WEICH;
		float fehler = Float.MAX_VALUE;
		int stelle = (von + bis) / 2;
		for (Uebergang u : Uebergang.values()) {
			float groesster = 0;
			int wo = (von + bis) / 2;
			for (int i = von + 1; i < bis; i++) {
				float k = u.kurve((i - von) / (float) (bis - von));
				float f = 0;
				for (Kanal c : Kanal.ALLE) {
					int n = c.ordinal();
					float soll = proben[von][n] + (proben[bis][n] - proben[von][n]) * k;
					f = Math.max(f, Math.abs(soll - proben[i][n]) * (c.inBloecken() ? 100 : 1));
				}
				if (f > groesster) {
					groesster = f;
					wo = i;
				}
			}
			if (groesster < fehler) {
				fehler = groesster;
				bester = u;
				stelle = wo;
			}
		}
		if (fehler > GENAU && bis - von > 2 && bilder.size() < MAX_BILDER / 2) {
			naehere(proben, von, stelle);
			naehere(proben, stelle, bis);
			return;
		}
		Bild b = new Bild(dauer * von / (proben.length - 1), proben[von]);
		b.uebergang = bester;
		bilder.add(b);
	}

	/** Nach wie vielen Sekunden sich eine Tanz-Schleife wiederholt (kürzeste gut passende Länge bis 8 s). */
	private static float periode(Emote e) {
		int punkte = 24;
		float[][] anfang = new float[punkte][];
		for (int i = 0; i < punkte; i++) anfang[i] = probe(e, i * 0.17f);
		float beste = 2, kleinster = Float.MAX_VALUE;
		for (int z = 40; z <= 800; z++) {
			float laenge = z / 100f, fehler = 0;
			for (int i = 0; i < punkte && fehler < kleinster; i++) {
				float[] w = probe(e, i * 0.17f + laenge);
				for (Kanal k : Kanal.ALLE) {
					float f = Math.abs(w[k.ordinal()] - anfang[i][k.ordinal()]);
					if (k.inBloecken()) f *= 100;
					else f = Math.min(f % 360, 360 - f % 360);   // ganze Umdrehungen zählen nicht
					fehler = Math.max(fehler, f);
				}
			}
			if (fehler < kleinster) {
				kleinster = fehler;
				beste = laenge;
			}
			if (kleinster < 4) {   // passt schon – noch die nächsten Hundertstel auf ein besseres Ende prüfen
				if (laenge - beste > 0.03f) break;
			}
		}
		return beste;
	}
}
