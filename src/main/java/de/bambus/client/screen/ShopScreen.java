package de.bambus.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.bambus.client.BambusClient;
import de.bambus.client.Blätter;
import de.bambus.client.Farben;
import de.bambus.client.Garderobe;
import de.bambus.client.Hinweise;
import de.bambus.client.Kosmetik;
import de.bambus.client.Sprache;
import de.bambus.client.emote.EigeneEmotes;
import de.bambus.client.emote.Emotes;
import de.bambus.quests.Quests;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Kosmetik-Shop: alle Umhänge, Flügel, Hüte, Effekte und Emotes in einem Fenster. Links probiert die eigene Figur das
 * gewählte Stück an (ziehen dreht sie), rechts stehen alle Stücke als Karten, oben das Set der Jahreszeit.
 * Bezahlt wird nur mit Blättern aus den Quests – es geht nie um echtes Geld.
 */
public class ShopScreen extends Screen {

	private static final int KARTE_B = 74, KARTE_H = 96, BILD_H = 62, LUECKE = 6, SET_H = 58;

	private enum Filter {
		ALLE("Alle"), OFFEN("Noch zu haben"), MEINE("Meine");

		final String titel;

		Filter(String titel) {
			this.titel = titel;
		}
	}

	private enum Reihenfolge {
		NORMAL("Nach Art"), GUENSTIG("Günstig zuerst"), TEUER("Teuer zuerst");

		final String titel;

		Reihenfolge(String titel) {
			this.titel = titel;
		}
	}

	/** Ein Stück im Regal. gehoert = gekauft oder geschenkt, frei = darf getragen werden (Entwickler dürfen alles). */
	private record Ware(Garderobe.Art art, Garderobe.Eintrag eintrag, int preis, boolean gehoert, boolean frei, boolean saison) {
		String id() {
			return eintrag.id();
		}

		/** Eindeutig über alle Arten – „funken“ gibt es als Partikel und als Pfeil-Spur. */
		String schluessel() {
			return art.schluessel() + ":" + eintrag.id();
		}
	}

	private static Garderobe.Art letzteArt;   // null = alle Arten
	private static Reihenfolge reihenfolge = Reihenfolge.NORMAL;

	private final Screen eltern;
	private final Ui.Ziele ziele = new Ui.Ziele();
	private final long offenSeit = System.currentTimeMillis();
	private final boolean entwickler = Blätter.istEntwickler();
	private final List<Ware> waren = new ArrayList<>();
	private Garderobe.Art art = letzteArt;
	private Filter filter = Filter.ALLE;
	private EditBox suche;
	private String gewaehlt;          // Schlüssel der Ware auf der Bühne, null = das Saison-Set
	private String kaufBereit;        // dafür wurde schon einmal auf „Kaufen“ geklickt
	private float scroll, scrollZiel;
	private int inhaltHoehe;
	private float drehung;            // vom Spieler gezogen, in Grad
	private boolean drehtGerade;

	private int px, py, pb, ph;
	private int bx, by, bb, bh;       // Bühne
	private int kx, ky, kb, kh;       // Regal

	public ShopScreen(Screen eltern) {
		super(Component.literal(Sprache.t("Shop")));
		this.eltern = eltern;
	}

	@Override
	protected void init() {
		String alt = suche == null ? "" : suche.getValue();
		suche = new EditBox(font, 0, 0, 80, 12, Component.literal(Sprache.t("Suche")));
		suche.setHint(Component.literal(Sprache.t("Suchen …")));
		suche.setMaxLength(24);
		suche.setBordered(false);
		suche.setTextColor(0xFFFFFFFF);
		suche.setValue(alt);
		suche.setResponder(t -> nachOben());
		addRenderableWidget(suche);
		regalFuellen();
	}

	/** Liest alle Stücke samt Preis und Besitz neu ein (beim Öffnen und nach jedem Kauf). */
	private void regalFuellen() {
		Set<String> saison = new HashSet<>();
		for (String[] st : Quests.saisonStuecke(Blätter.saison())) saison.add(st[0] + ":" + st[1]);
		waren.clear();
		for (Garderobe.Art a : Garderobe.Art.values()) {
			for (Garderobe.Eintrag e : a.eintraege()) {
				if (e.eigen() || EigeneEmotes.istEigen(e.id())) continue;   // selbst gemacht: nichts zu kaufen
				waren.add(new Ware(a, e, Blätter.preis(a.schluessel(), e.id()), Blätter.gehoert(a.schluessel(), e.id()),
						!Blätter.gesperrt(a.schluessel(), e.id()), saison.contains(a.schluessel() + ":" + e.id())));
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return eltern != null && eltern.isPauseScreen();
	}

	@Override
	public void onClose() {
		minecraft.setScreen(eltern);
	}

	private void nachOben() {
		scroll = scrollZiel = 0;
	}

	private static float zeit() {
		return (System.currentTimeMillis() % 100_000L) / 1000f;
	}

	// ================================================================== Zeichnen

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		MenüStil.anwenden();
		if (minecraft.level != null) {
			super.renderBackground(g, mx, my, delta);
			g.fill(0, 0, width, height, 0x59000000);
			return;
		}
		float t = (System.currentTimeMillis() - offenSeit) / 1000f;
		if (!MenüHintergrund.zeichne(g, font, BambusClient.config.menueHintergrund, width, height, t)) {
			g.fillGradient(0, 0, width, height, 0xFF0B1A10, 0xFF050A08);
		}
		g.fill(0, 0, width, height, 0x80000000);
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		ziele.leeren();
		MenüStil.anwenden();
		pb = Math.min(width - 16, 700);
		ph = Math.min(height - 16, 400);
		px = (width - pb) / 2;
		py = (height - ph) / 2 + Math.round((1 - Ui.rein((System.currentTimeMillis() - offenSeit) / 1000f, 0, 0.22f)) * 12);
		Ui.fenster(g, px, py, pb, ph);
		kopf(g, mx, my);

		bx = px + 12;
		by = py + 60;
		bb = Math.max(126, Math.min(200, Math.round(pb * 0.29f)));
		bh = py + ph - 12 - by;
		kx = bx + bb + 12;
		ky = by + 22;
		kb = px + pb - 12 - kx;
		kh = py + ph - 12 - ky;

		buehne(g, mx, my);
		regalKopf(g, mx, my);
		regal(g, mx, my);
		super.render(g, mx, my, delta);
	}

	private void kopf(GuiGraphics g, int mx, int my) {
		int x = px + 14;
		Ui.icon(g, "shop", x, py + 11, 13, Ui.akzentText());
		Ui.text(g, font, "Shop", x + 19, py + 13, 1f, Ui.text());
		int tx = x + 19 + Ui.breite(font, "Shop", 1f) + 8;

		int r = px + pb - 8 - 16;
		float h = Ui.weich("shop-zu", Neon.ueber(mx, my, r, py + 8, 16, 16));
		if (h > 0.01f) Ui.rund(g, r, py + 8, 16, 16, Ui.radiusKlein(), Farben.alpha(Ui.ROT, Math.round(60 * h)));
		Ui.icon(g, "x", r + 4, py + 12, 8, Ui.mische(Ui.leise(), Ui.text(), h));
		ziele.add("shop-zu", r, py + 8, 16, 16, this::onClose);

		String quests = "Blätter verdienen";
		int qb = Ui.chipBreite(font, quests, true), links = r - qb - 6;
		Ui.chip(g, font, ziele, mx, my, links, py + 8, qb, 16, quests, "pokal", false, "shop-quests", () -> minecraft.setScreen(new QuestScreen(this)));
		String guthaben = String.valueOf(Blätter.blaetter());
		int gb = Ui.breite(font, guthaben, 0.9f) + 24;
		links -= gb + 6;
		Ui.rund(g, links, py + 8, gb, 16, Math.min(8, Ui.radiusKlein() + 2), Farben.alpha(Blätter.blattFarbe(), 36));
		Ui.icon(g, "blatt", links + 6, py + 12, 8, Blätter.blattFarbe());
		Ui.text(g, font, guthaben, links + 17, py + 12.5f, 0.9f, Ui.text());

		long meine = waren.stream().filter(Ware::gehoert).count();
		String stand = meine + " von " + waren.size() + " gesammelt";
		if (pb > 330 && tx + Ui.breite(font, stand, 0.75f) + 8 < links) Ui.text(g, font, stand, tx, py + 14, 0.75f, Ui.leise());

		Garderobe.Art[] arten = Garderobe.Art.values();
		String[][] tabs = new String[arten.length + 1][];
		Runnable[] aktionen = new Runnable[tabs.length];
		tabs[0] = new String[]{"Alles", "module"};
		aktionen[0] = () -> wechsle(null);
		for (int i = 0; i < arten.length; i++) {
			Garderobe.Art a = arten[i];
			tabs[i + 1] = new String[]{a.titel, symbol(a)};
			aktionen[i + 1] = () -> wechsle(a);
		}
		boolean nurSymbole = Ui.tabBreite(font, tabs, false) + 90 > pb - 28;
		int aktiv = art == null ? 0 : art.ordinal() + 1;
		Ui.tabLeiste(g, font, ziele, mx, my, px + 12, py + 31, tabs, aktiv, aktionen, "shop-tabs", nurSymbole);
		float fx = px + 12 + Ui.tabBreite(font, tabs, nurSymbole) + 8;
		float fb = px + pb - 12 - fx;
		if (fb >= 60) Ui.feld(g, suche, fx, py + 31, fb, 22, "suche");
		else Ui.feld(g, suche, tx, py + 8, links - 6 - tx, 16, "suche");   // schmales Fenster: oben neben dem Titel
	}

	private static String symbol(Garderobe.Art a) {
		return switch (a) {
			case CAPES -> "garderobe";
			case FLUEGEL -> "feder";
			case PARTIKEL -> "funkeln";
			case HUETE -> "krone";
			case KILL -> "schaedel";
			case PFEIL -> "bogen";
			case EMOTES -> "person";
		};
	}

	private void wechsle(Garderobe.Art neu) {
		art = letzteArt = neu;
		kaufBereit = null;
		nachOben();
	}

	// ------------------------------------------------------------ Bühne

	/** Die Ware auf der Bühne – null, wenn dort das Saison-Set steht. */
	private Ware ware() {
		for (Ware w : waren) if (w.schluessel().equals(gewaehlt)) return w;
		return null;
	}

	private void buehne(GuiGraphics g, int mx, int my) {
		Ware w = ware();
		int farbe = w != null ? w.eintrag().farbe() : Blätter.blattFarbe();
		int fuss = 66, bildH = bh - fuss;
		float r = Math.min(Ui.radius(), 9);
		Ui.rund(g, bx, by, bb, bh, r, Ui.karte(0));
		Ui.rund(g, bx + 4, by + 4, bb - 8, bildH - 4, Math.max(0, r - 3), Farben.alpha(farbe, 26));
		Ui.rundRand(g, bx, by, bb, bh, r, 1, Ui.rand(0.2f));

		int cx = bx + bb / 2, boden = by + bildH - 12;
		g.enableScissor(bx + 4, by + 4, bx + bb - 4, by + bildH);
		Ui.schatten(g, cx - bb * 0.24f, boden - 1, bb * 0.48f, 3, 1.5f, 9, Farben.alpha(farbe, 120));   // Lichtkreis am Boden
		aufDerBuehne(g, w, farbe, cx, boden, bildH);
		g.disableScissor();

		String name = w != null ? w.eintrag().name() : "Saison-Set " + Sprache.t(Blätter.saison()[1]);
		String unter = w != null ? w.art().titel + (w.saison() ? " · Teil des Saison-Sets" : "") : "Vier Stücke, ein Preis";
		int y = by + bildH + 5;
		Ui.text(g, font, Ui.kuerzen(font, name, 1f, bb - 16), bx + 8, y, 1f, Ui.text());
		Ui.text(g, font, Ui.kuerzen(font, unter, 0.7f, bb - 16), bx + 8, y + 11, 0.7f, Ui.leise());
		knoepfe(g, mx, my, w, bx + 8, y + 21, bb - 16);
	}

	private void aufDerBuehne(GuiGraphics g, Ware w, int farbe, int cx, int boden, int bildH) {
		Garderobe.Art a = w != null ? w.art() : null;
		if (a == Garderobe.Art.KILL || a == Garderobe.Art.PFEIL || minecraft.player == null && a != Garderobe.Art.EMOTES) {
			if (a == Garderobe.Art.PARTIKEL) {
				partikelBild(g, w, cx, by + bildH / 2, 4);
				return;
			}
			if (w == null) {   // ohne Welt gibt es keine Figur: die vier Stücke des Sets
				String[][] teile = Quests.saisonStuecke(Blätter.saison());
				for (int i = 0; i < teile.length; i++) {
					stueck(g, teile[i][0], teile[i][1], cx + (i % 2 == 0 ? -1 : 1) * bb / 5, by + bildH / 4 + 4 + i / 2 * bildH / 2, bildH / 110f);
				}
				return;
			}
			gross(g, a, w.id(), farbe, cx, by + bildH / 2, Math.min(3f, bildH / 62f));
			return;
		}
		int groesse = Math.round((bildH - 26) / 2.15f), x1 = bx + 4, y1 = by + 4, x2 = bx + bb - 4, y2 = by + bildH;
		float ruhe = a == Garderobe.Art.CAPES || a == Garderobe.Art.FLUEGEL ? 152 : -24;   // Rückenstücke zuerst von hinten
		float blick = Anim.zu("shop-blick", ruhe, Anim.GLEITEN * 0.5f) + drehung;
		if (a == Garderobe.Art.EMOTES) {
			EmoteSpieler.zeichne(g, Emotes.nachId(w.id()), zeit(), x1, y1, x2, y2, groesse, 0);
			return;
		}
		Kosmetik.Outfit outfit = Kosmetik.Outfit.eigenes();
		if (w != null) outfit = outfit.mit(a, w.id());
		else for (String[] st : Quests.saisonStuecke(Blätter.saison())) outfit = outfit.mit(Garderobe.Art.zuSchluessel(st[0]), st[1]);
		String partikel = a == Garderobe.Art.PARTIKEL ? w.id() : w == null ? Blätter.saison()[7] : null;
		if (partikel != null) partikel(g, partikel, cx, boden, groesse, false);
		// die Mitte des Bereichs so legen, dass die Füße auf dem Boden stehen
		EmoteSpieler.anprobe(g, outfit, x1, y1, x2, y2, groesse, blick, (boden - (y1 + y2) / 2f) / groesse);
		if (partikel != null) partikel(g, partikel, cx, boden, groesse, true);
	}

	/** Partikel kreisen um die Figur – erst die hintere Hälfte, dann (über der Figur) die vordere. */
	private void partikel(GuiGraphics g, String id, int cx, int boden, int groesse, boolean vorn) {
		Kosmetik.Partikel p = Kosmetik.PARTIKEL.stream().filter(q -> q.id().equals(id)).findFirst().orElse(null);
		if (p == null) return;
		int anzahl = 12;
		for (int i = 0; i < anzahl; i++) {
			double w = zeit() * 1.8 + i * Math.PI * 2 / anzahl;
			if (Math.sin(w) > 0 != vorn) continue;
			float r = (p.ueberKopf() ? 0.45f : 0.75f) * groesse;
			float hoch = p.ueberKopf() ? 2.12f : 0.95f + 0.35f * (float) Math.sin(zeit() * 1.3 + i * 0.9);
			KosmetikSymbole.funke(g, id, Farben.alpha(p.farbe(), vorn ? 255 : 130), Math.round(cx + (float) Math.cos(w) * r),
					Math.round(boden - hoch * groesse + (float) Math.sin(w) * r * 0.22f));
		}
	}

	/** Das gezeichnete Bild eines Stücks in beliebiger Größe. */
	private static void gross(GuiGraphics g, Garderobe.Art art, String id, int farbe, int cx, int cy, float s) {
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().scale(s, s);
		KosmetikSymbole.zeichne(g, art, id, farbe, 0, art == Garderobe.Art.CAPES ? 6 : art == Garderobe.Art.FLUEGEL ? 4 : 0, id.hashCode() & 7);
		g.pose().popMatrix();
	}

	private static void stueck(GuiGraphics g, String art, String id, int cx, int cy, float s) {
		Garderobe.Art a = Garderobe.Art.zuSchluessel(art);
		for (Garderobe.Eintrag e : a.eintraege()) if (e.id().equals(id)) gross(g, a, id, e.farbe(), cx, cy, s);
	}

	// ------------------------------------------------------------ Kaufen und Anziehen

	/** Preis und Knopf unter der Figur: kaufen, anziehen, ablegen – oder was noch fehlt. */
	private void knoepfe(GuiGraphics g, int mx, int my, Ware w, int x, int y, int b) {
		String schluessel = w != null ? w.schluessel() : "saison";
		boolean frei = w != null ? w.frei() : !Blätter.saisonOffen();
		int preis = w != null ? w.preis() : Integer.parseInt(Blätter.saison()[3]);
		int fehlt = preis - Blätter.blaetter();
		if (!frei && fehlt > 0) {
			Ui.balken(g, x, y + 1, b, 3, Blätter.blaetter() / (float) preis, Blätter.blattFarbe());
			Ui.text(g, font, Ui.kuerzen(font, "Es fehlen " + fehlt + " Blätter", 0.7f, b), x, y + 7, 0.7f, Ui.leise());
			knopf(g, mx, my, x, y + 16, b, "Zu den Quests", "pokal", Ui.Art.NORMAL, () -> minecraft.setScreen(new QuestScreen(this)));
			return;
		}
		if (!frei) {
			preis(g, x, y + 2, preis, w == null ? Quests.saisonEinzeln(Blätter.saison()) : 0);
			boolean sicher = schluessel.equals(kaufBereit);
			knopf(g, mx, my, x, y + 16, b, sicher ? "Wirklich kaufen?" : "Kaufen", sicher ? "haken" : "shop", Ui.Art.HAUPT, () -> {
				if (sicher) kaufe(w);
				else kaufBereit = schluessel;
			});
			return;
		}
		boolean geschenkt = w != null && !w.gehoert();   // nur Entwickler: noch nicht gekauft, trotzdem frei
		Ui.icon(g, geschenkt ? "stern" : "haken", x, y + 2, 7, Ui.akzentText());
		Ui.text(g, font, geschenkt ? "Für Entwickler frei" : "Gehört dir", x + 11, y + 3, 0.75f, Ui.leise());
		if (w == null) {
			knopf(g, mx, my, x, y + 16, b, "Set anziehen", "garderobe", Ui.Art.HAUPT, this::setAnziehen);
		} else if (w.art() == Garderobe.Art.EMOTES) {
			knopf(g, mx, my, x, y + 16, b, "Ins Emote-Rad legen", "funkeln", Ui.Art.HAUPT, () -> minecraft.setScreen(new EmoteMenuScreen(this)));
		} else if (getragen(w)) {
			knopf(g, mx, my, x, y + 16, b, "Ablegen", "x", Ui.Art.NORMAL, () -> trage(w.art(), Kosmetik.AUS));
		} else {
			knopf(g, mx, my, x, y + 16, b, "Anziehen", "garderobe", Ui.Art.HAUPT, () -> trage(w.art(), w.id()));
		}
	}

	private void knopf(GuiGraphics g, int mx, int my, int x, int y, int b, String text, String symbol, Ui.Art art, Runnable aktion) {
		Ui.knopf(g, font, x, y, b, 20, text, symbol, art, Ui.weich("shop-knopf", Neon.ueber(mx, my, x, y, b, 20)), ziele.druck("shop-knopf"));
		ziele.add("shop-knopf", x, y, b, 20, aktion);
	}

	/** Blatt und Preis; vorher > 0 steht durchgestrichen daneben. Liefert die Breite. */
	private float preis(GuiGraphics g, float x, float y, int preis, int vorher) {
		Ui.icon(g, "blatt", x, y, 8, Blätter.blattFarbe());
		Ui.text(g, font, String.valueOf(preis), x + 11, y + 0.5f, 0.85f, Ui.text());
		float b = 11 + Ui.breite(font, String.valueOf(preis), 0.85f);
		if (vorher <= preis) return b;
		float vb = Ui.breite(font, String.valueOf(vorher), 0.75f);
		Ui.text(g, font, String.valueOf(vorher), x + b + 6, y + 1, 0.75f, Ui.leise());
		Ui.rund(g, x + b + 5, y + 3.7f, vb + 2, 0.6f, 0, Ui.ROT);
		return b + 6 + vb;
	}

	private static boolean getragen(Ware w) {
		if (w.art() == Garderobe.Art.EMOTES) return false;
		if (w.art() == Garderobe.Art.CAPES && !BambusClient.config.capeAn) return false;
		Garderobe.Eintrag e = w.art().gewaehlt();
		return e != null && e.id().equals(w.id());
	}

	private static void trage(Garderobe.Art art, String id) {
		art.waehle(id);
		BambusClient.config.speichern();
	}

	private void setAnziehen() {
		for (String[] st : Quests.saisonStuecke(Blätter.saison())) Garderobe.Art.zuSchluessel(st[0]).waehle(st[1]);
		BambusClient.config.speichern();
	}

	/** Kauft die Ware (null = das Saison-Set) und zieht sie gleich an. */
	private void kaufe(Ware w) {
		kaufBereit = null;
		if (w == null ? !Blätter.kaufeSaison() : !Blätter.kaufe(w.art().schluessel(), w.id())) return;
		String name = w == null ? "Saison-Set " + Sprache.t(Blätter.saison()[1]) : w.eintrag().name();
		int preis = w == null ? Integer.parseInt(Blätter.saison()[3]) : w.preis();
		if (w == null) setAnziehen();
		else if (w.art() != Garderobe.Art.EMOTES) trage(w.art(), w.id());   // Emotes: den Platz im Rad sucht man selbst aus
		Hinweise.zeige("stern", name, "Gekauft für " + preis + " Blätter", Blätter.rangFarbe());
		regalFuellen();
	}

	// ------------------------------------------------------------ Regal

	private void regalKopf(GuiGraphics g, int mx, int my) {
		int rechts = kx + kb;
		int rb = Ui.chipBreite(font, reihenfolge.titel, true), fb = Ui.chipBreite(font, filter.titel, true);
		Ui.chip(g, font, ziele, mx, my, rechts - rb, by, rb, 16, reihenfolge.titel, "verschieben", reihenfolge != Reihenfolge.NORMAL, "shop-reihenfolge", () -> {
			reihenfolge = Reihenfolge.values()[(reihenfolge.ordinal() + 1) % Reihenfolge.values().length];
			nachOben();
		});
		Ui.chip(g, font, ziele, mx, my, rechts - rb - fb - 5, by, fb, 16, filter.titel, "auge", filter != Filter.ALLE, "shop-filter", () -> {
			filter = Filter.values()[(filter.ordinal() + 1) % Filter.values().length];
			nachOben();
		});
		int platz = kb - rb - fb - 13;
		String titel = art == null ? "Alles" : art.titel, text = art == null ? "Kosmetik für Blätter" : art.beschreibung;
		Ui.text(g, font, Ui.kuerzen(font, titel, 1f, platz), kx, by + 4, 1f, Ui.text());
		int tb = Ui.breite(font, titel, 1f) + 7;
		if (platz - tb > 40) Ui.text(g, font, Ui.kuerzen(font, text, 0.7f, platz - tb), kx + tb, by + 6, 0.7f, Ui.leise());
	}

	private List<Ware> sichtbare() {
		String text = suche.getValue().trim().toLowerCase(Locale.ROOT);
		List<Ware> liste = new ArrayList<>();
		for (Ware w : waren) {
			if (art != null && w.art() != art) continue;
			if (filter == Filter.OFFEN && w.gehoert() || filter == Filter.MEINE && !w.gehoert()) continue;
			if ((Sprache.t(w.eintrag().name()) + " " + Sprache.t(w.art().titel)).toLowerCase(Locale.ROOT).contains(text)) liste.add(w);
		}
		if (reihenfolge != Reihenfolge.NORMAL) {
			Comparator<Ware> nachPreis = Comparator.comparingInt(Ware::preis);
			liste.sort(reihenfolge == Reihenfolge.GUENSTIG ? nachPreis : nachPreis.reversed());
		}
		return liste;
	}

	private void regal(GuiGraphics g, int mx, int my) {
		List<Ware> liste = sichtbare();
		boolean mitSet = art == null && filter == Filter.ALLE && suche.getValue().isBlank();
		int b = kb - 8, spalten = Math.max(1, (b + LUECKE) / (KARTE_B + LUECKE)), kartenB = (b - (spalten - 1) * LUECKE) / spalten;
		int oben = mitSet ? SET_H + LUECKE : 0;
		inhaltHoehe = oben + (liste.size() + spalten - 1) / spalten * (KARTE_H + LUECKE) - LUECKE;
		int max = Math.max(0, inhaltHoehe - kh);
		scrollZiel = Math.max(0, Math.min(scrollZiel, max));
		scroll = BambusClient.config.menueAnimation ? scroll + (scrollZiel - scroll) * 0.35f : scrollZiel;
		if (Math.abs(scrollZiel - scroll) < 0.5f) scroll = scrollZiel;

		boolean inListe = Neon.ueber(mx, my, kx, ky, kb, kh);
		int y0 = ky - Math.round(scroll);
		g.enableScissor(kx - 2, ky, kx + kb, ky + kh);
		if (mitSet && y0 + SET_H > ky) setKarte(g, inListe ? mx : -1, my, kx, y0, b);
		for (int i = 0; i < liste.size(); i++) {
			int x = kx + i % spalten * (kartenB + LUECKE), y = y0 + oben + i / spalten * (KARTE_H + LUECKE);
			if (y + KARTE_H < ky || y > ky + kh) continue;
			karte(g, liste.get(i), x, y, kartenB, inListe && Neon.ueber(mx, my, x, y, kartenB, KARTE_H));
		}
		g.disableScissor();
		if (liste.isEmpty()) {
			String leer = filter == Filter.OFFEN && suche.getValue().isBlank() ? "Du hast hier schon alles" : "Nichts gefunden";
			Ui.textMitte(g, font, leer, kx + kb / 2f, ky + kh / 2f - 4, 0.9f, Ui.leise());
		}
		if (max > 0) {
			int balken = Math.max(14, kh * kh / inhaltHoehe);
			Ui.rund(g, kx + kb - 3, ky, 3, kh, 1.5f, 0x12FFFFFF);
			Ui.rund(g, kx + kb - 3, ky + (kh - balken) * scroll / max, 3, balken, 1.5f, Farben.alpha(Ui.akzent(), 190));
		}
	}

	/** Klickfläche im Regal – abgeschnitten, damit man nichts trifft, was gerade hinausgescrollt ist. */
	private void regalZiel(String schluessel, int x, int y, int b, int h, Runnable aktion) {
		int y1 = Math.max(y, ky), y2 = Math.min(y + h, ky + kh);
		if (y2 > y1) ziele.add(schluessel, x, y1, b, y2 - y1, aktion);
	}

	private void zeige(String schluessel) {
		gewaehlt = schluessel;
		kaufBereit = null;
		drehung = 0;
		setFocused(null);
	}

	/** Das Set der Jahreszeit als breite Karte über dem Regal. */
	private void setKarte(GuiGraphics g, int mx, int my, int x, int y, int b) {
		String[] s = Blätter.saison();
		int farbe = Blätter.blattFarbe();
		float hv = Ui.weich("shop-set", Neon.ueber(mx, my, x, y, b, SET_H)), r = Math.min(Ui.radius(), 8);
		Ui.rund(g, x, y, b, SET_H, r, Ui.karte(hv));
		Ui.rund(g, x, y, b, SET_H, r, Farben.alpha(farbe, Math.round(24 + 20 * hv)));
		Ui.rundRand(g, x, y, b, SET_H, r, 1, Farben.alpha(farbe, gewaehlt == null ? 220 : Math.round(90 + 90 * hv)));
		int bilder = Math.min(4 * 40, b - 130), tb = b - bilder - 18;
		Ui.text(g, font, "SAISON-SET", x + 10, y + 9, 0.65f, farbe);
		Ui.text(g, font, Ui.kuerzen(font, s[1], 1.25f, tb), x + 10, y + 19, 1.25f, Ui.text());
		if (Blätter.saisonOffen()) preis(g, x + 10, y + 38, Integer.parseInt(s[3]), Quests.saisonEinzeln(s));
		else {
			Ui.icon(g, "haken", x + 10, y + 38, 8, Ui.akzentText());
			Ui.text(g, font, "Gehört dir", x + 21, y + 39, 0.8f, Ui.leise());
		}
		if (bilder >= 100) {
			String[][] teile = Quests.saisonStuecke(s);
			for (int i = 0; i < teile.length; i++) {
				float gross = teile[i][0].equals(Garderobe.Art.FLUEGEL.schluessel()) ? 0.6f : 0.85f;   // Flügel sind am breitesten
				stueck(g, teile[i][0], teile[i][1], x + b - bilder + i * bilder / 4 + bilder / 8 - 4, y + SET_H / 2, gross);
			}
		}
		regalZiel("shop-set", x, y, b, SET_H, () -> zeige(null));
	}

	private void karte(GuiGraphics g, Ware w, int x, int y, int b, boolean ueber) {
		boolean aktiv = w.schluessel().equals(gewaehlt), an = getragen(w);
		int farbe = w.eintrag().farbe();
		float hv = Ui.weich("shop-karte:" + w.schluessel(), ueber), r = Math.min(Ui.radius(), 8);
		Ui.rund(g, x, y, b, KARTE_H, r, Ui.karte(hv));
		Ui.rund(g, x + 3, y + 3, b - 6, BILD_H, Math.max(0, r - 2), Farben.alpha(farbe, Math.round(24 + 26 * hv)));
		bild(g, w, x + 3, y + 3, b - 6, ueber);
		Ui.rundRand(g, x, y, b, KARTE_H, r, 1, aktiv ? Ui.akzent() : Ui.mische(Ui.rand(0), Farben.alpha(farbe, 200), hv));

		if (w.saison() && !w.gehoert()) marke(g, x + 6, y + 6, "Saison", Blätter.blattFarbe());
		if (an) {
			Ui.kreis(g, x + b - 11, y + 11, 5.5f, Ui.akzent());
			Ui.icon(g, "haken", x + b - 14.5f, y + 7.5f, 7, Ui.aufAkzent());
		}
		Ui.text(g, font, Ui.kuerzen(font, w.eintrag().name(), 0.8f, b - 12), x + 6, y + BILD_H + 8, 0.8f, Ui.text());
		int y2 = y + BILD_H + 20;
		if (w.gehoert()) Ui.text(g, font, an ? "Angezogen" : "Gehört dir", x + 6, y2 + 1, 0.7f, an ? Ui.akzentText() : Ui.leise());
		else preis(g, x + 6, y2, w.preis(), 0);
		regalZiel("shop-karte", x, y, b, KARTE_H, () -> zeige(w.schluessel()));
	}

	/** Bild der Karte: die eigene Figur, nah an der Stelle, um die es geht – oder das gezeichnete Symbol. */
	private void bild(GuiGraphics g, Ware w, int x, int y, int b, boolean ueber) {
		int x2 = x + b, y2 = y + BILD_H;
		if (w.art() == Garderobe.Art.EMOTES) {
			EmoteSpieler.zeichne(g, Emotes.nachId(w.id()), ueber ? zeit() : 0.6f, x, y, x2, y2, 23);
			return;
		}
		if (w.art() == Garderobe.Art.PARTIKEL) {
			partikelBild(g, w, x + b / 2, y + BILD_H / 2, 2.2f);
			return;
		}
		Kosmetik.Outfit nur = Kosmetik.Outfit.NICHTS.mit(w.art(), w.id());
		if (minecraft.player == null || nur.equals(Kosmetik.Outfit.NICHTS)) {
			g.enableScissor(x, y, x2, y2);
			gross(g, w.art(), w.id(), w.eintrag().farbe(), x + b / 2, y + BILD_H / 2, 1.3f);
			g.disableScissor();
			return;
		}
		switch (w.art()) {
			case CAPES -> EmoteSpieler.anprobe(g, nur, x, y, x2, y2, 40, 155, 0.95f);
			case FLUEGEL -> EmoteSpieler.anprobe(g, nur, x, y, x2, y2, 24, 160, 1.15f);
			default -> EmoteSpieler.anprobe(g, nur, x, y, x2, y2, 46, -28, 1.78f);
		}
	}

	/** Drei schwebende Funken der Partikel-Art, der mittlere groß. */
	private static void partikelBild(GuiGraphics g, Ware w, int cx, int cy, float s) {
		float[][] funken = {{0, 0, 2}, {-9, 5, 1}, {9, -5, 1}, {7, 7, 0.7f}, {-7, -7, 0.7f}};
		for (int i = 0; i < funken.length; i++) {
			float hoch = (float) Math.sin(zeit() * 2 + i * 1.7) * 1.2f;
			g.pose().pushMatrix();
			g.pose().translate(cx + funken[i][0] * s, cy + (funken[i][1] + hoch) * s);
			g.pose().scale(funken[i][2] * s, funken[i][2] * s);
			KosmetikSymbole.funke(g, w.id(), Farben.alpha(w.eintrag().farbe(), i == 0 ? 255 : 170), 0, 0);
			g.pose().popMatrix();
		}
	}

	private void marke(GuiGraphics g, int x, int y, String text, int farbe) {
		int b = Ui.breite(font, text, 0.6f) + 8;
		Ui.rund(g, x, y, b, 10, 4, Ui.mische(0xFF000000 | farbe, 0xFF000000, 0.45f));
		Ui.text(g, font, text, x + 4, y + 2.8f, 0.6f, 0xFFFFFFFF);
	}

	// ================================================================== Eingabe

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doppelt) {
		if (e.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (ziele.klick(e.x(), e.y())) return true;
			if (Neon.ueber(e.x(), e.y(), bx, by, bb, bh - 66)) {
				drehtGerade = true;
				return true;
			}
		}
		return super.mouseClicked(e, doppelt);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (!drehtGerade) return super.mouseDragged(e, dx, dy);
		drehung -= (float) dx * 1.6f;
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		if (!drehtGerade) return super.mouseReleased(e);
		drehtGerade = false;
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertikal) {
		scrollZiel -= (float) (vertikal * 34);   // begrenzt wird beim Zeichnen
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (e.key() == InputConstants.KEY_TAB) {   // Shift+Tab = zurück
			int anzahl = Garderobe.Art.values().length + 1, jetzt = art == null ? 0 : art.ordinal() + 1;
			int neu = Math.floorMod(jetzt + ((e.modifiers() & 1) != 0 ? -1 : 1), anzahl);
			wechsle(neu == 0 ? null : Garderobe.Art.values()[neu - 1]);
			return true;
		}
		return super.keyPressed(e);
	}
}
