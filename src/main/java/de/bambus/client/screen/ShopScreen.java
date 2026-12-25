package de.bambus.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.bambus.client.BambusClient;
import de.bambus.client.Blätter;
import de.bambus.client.Farben;
import de.bambus.client.Garderobe;
import de.bambus.client.Hinweise;
import de.bambus.client.Kosmetik;
import de.bambus.client.Schriften;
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
 * Kosmetik-Shop: alle Umhänge, Flügel, Hüte, Effekte und Emotes in einem Fenster. Links die Kategorien, in der Mitte
 * das Saison-Banner und die Stücke als Karten, rechts probiert die eigene Figur das gewählte Stück an (ziehen dreht sie).
 * Das Fenster hat ein eigenes, ruhiges Aussehen: dunkelgraue Flächen, weiße Schrift, Farbe nur von der Ware selbst.
 * Bezahlt wird nur mit Blättern aus den Quests – es geht nie um echtes Geld.
 */
public class ShopScreen extends Screen {

	private static final int KARTE_B = 60, KARTE_H = 88, BILD_H = 60, LUECKE = 6, SET_H = 80, TITEL_H = 18, FUSS_H = 68;

	/** Eigene Farben des Fensters (deckend, damit das HUD dahinter nicht stört). */
	private static final int FLAECHE = 0xFF18191C, SEITE = 0xFF111214, KARTE = 0xFF212327, KARTE_HELL = 0xFF2B2E33,
			LINIE = 0x14FFFFFF, GRUEN = 0xFF2B9A5E, GRUEN_HELL = 0xFF36B872;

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
	private int sb;                   // Breite der Kategorien-Leiste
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
		suche.setHint(Schriften.text(Sprache.t("Suchen …"), 1, false).copy().withStyle(st -> st.withColor(0x7F858E)));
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
		MenüStil.anwenden(MenüStil.CLEAN);
		pb = Math.min(width - 16, 740);
		ph = Math.min(height - 16, 430);
		px = (width - pb) / 2;
		py = (height - ph) / 2 + Math.round((1 - Ui.rein((System.currentTimeMillis() - offenSeit) / 1000f, 0, 0.22f)) * 12);
		sb = pb < 400 ? 30 : pb < 560 ? 84 : 112;
		bb = Math.max(96, Math.min(180, Math.round(pb * 0.25f)));
		bh = ph;
		bx = px + pb - bb;
		by = py;
		kx = px + sb + 10;
		ky = py + 36;
		kb = bx - 8 - kx;
		kh = py + ph - ky;

		Ui.schatten(g, px, py + 4, pb, ph, 7, 18, 0xA0000000);
		Ui.rund(g, px, py, pb, ph, 7, FLAECHE);
		seite(g, mx, my);
		werkzeuge(g, mx, my);
		regal(g, mx, my);
		buehne(g, mx, my);
		Ui.rundRand(g, px, py, pb, ph, 7, 0.34f, 0x26FFFFFF);
		super.render(g, mx, my, delta);
		MenüStil.anwenden();   // alles andere (HUD, Hinweise) behält den eingestellten Stil
	}

	/** Linke Leiste: Name, Kategorien und unten die Blätter. In schmalen Fenstern nur Symbole. */
	private void seite(GuiGraphics g, int mx, int my) {
		boolean breit = sb > 30;
		Ui.rund(g, px, py, sb, ph, 7, SEITE);
		Ui.rund(g, px + sb - 7, py, 7, ph, 0, SEITE);   // rechts ohne Rundung
		Ui.icon(g, "shop", px + 9, py + 12, 12, Ui.text());
		if (breit) Ui.text(g, font, "Shop", px + 26, py + 13, 1.1f, Ui.text());

		int fuss = 46, y = py + 34;
		int h = Math.max(14, Math.min(22, (ph - 34 - fuss) / (Garderobe.Art.values().length + 1)));
		kategorie(g, mx, my, null, "Entdecken", "haus", y, h);
		for (Garderobe.Art a : Garderobe.Art.values()) kategorie(g, mx, my, a, a.titel, symbol(a), y += h, h);

		int by = py + ph - fuss + 4;
		Ui.rund(g, px + 8, by, sb - 16, 0.5f, 0, LINIE);
		String guthaben = String.valueOf(Blätter.blaetter());
		Runnable quests = () -> minecraft.setScreen(new QuestScreen(this));
		if (!breit) {
			float hv = Ui.weich("shop-quests", Neon.ueber(mx, my, px, by, sb, fuss - 4));
			Ui.icon(g, "blatt", px + 10, by + 9, 10, Ui.mische(Blätter.blattFarbe(), 0xFFFFFFFF, hv));
			Ui.textMitte(g, font, guthaben, px + sb / 2f, by + 24, 0.75f, Ui.text());
			ziele.add("shop-quests", px, by, sb, fuss - 4, quests);
			return;
		}
		Ui.icon(g, "blatt", px + 9, by + 7, 9, Blätter.blattFarbe());
		Ui.text(g, font, guthaben, px + 22, by + 7.5f, 0.95f, Ui.text());
		knopf(g, mx, my, "shop-quests", px + 7, by + 20, sb - 14, 16, "Verdienen", "plus", false, quests);
	}

	private void kategorie(GuiGraphics g, int mx, int my, Garderobe.Art a, String text, String symbol, int y, int h) {
		boolean an = art == a;
		String schluessel = "shop-kat:" + symbol;
		float hv = Ui.weich(schluessel, Neon.ueber(mx, my, px, y, sb, h));
		float da = Ui.weich(schluessel + ":an", an);
		Ui.rund(g, px + 5, y + 1, sb - 10, h - 2, 4, Farben.alpha(0xFFFFFFFF, Math.round(Math.max(26 * da, 12 * hv))));
		int farbe = Ui.mische(Ui.leise(), Ui.text(), Math.max(da, hv));
		Ui.icon(g, symbol, px + 10, y + (h - 10) / 2f, 10, farbe);
		if (sb > 30) {
			Ui.text(g, font, Ui.kuerzen(font, text, 0.8f, sb - 32), px + 25, y + (h - 6) / 2f, 0.8f, farbe);
			if (sb > 100 && a != null) {
				String zahl = String.valueOf(waren.stream().filter(w -> w.art() == a).count());
				Ui.text(g, font, zahl, px + sb - 10 - Ui.breite(font, zahl, 0.7f), y + (h - 5) / 2f, 0.7f, Ui.sehrLeise());
			}
		}
		if (!an) ziele.add(schluessel, px, y, sb, h, () -> wechsle(a));
	}

	/** Über den Karten: Suche, Filter und Reihenfolge. */
	private void werkzeuge(GuiGraphics g, int mx, int my) {
		int y = py + 10, h = 18;
		int rb = Ui.chipBreite(font, reihenfolge.titel, true), fb = Ui.chipBreite(font, filter.titel, true);
		boolean nurSymbole = kb - rb - fb - 10 < 80;   // schmal: der Text weicht der Suche
		if (nurSymbole) rb = fb = h;
		auswahl(g, mx, my, kx + kb - rb, y, rb, h, nurSymbole ? "" : reihenfolge.titel, "verschieben", reihenfolge != Reihenfolge.NORMAL,
				"shop-reihenfolge", () -> reihenfolge = Reihenfolge.values()[(reihenfolge.ordinal() + 1) % Reihenfolge.values().length]);
		auswahl(g, mx, my, kx + kb - rb - fb - 5, y, fb, h, nurSymbole ? "" : filter.titel, "auge", filter != Filter.ALLE,
				"shop-filter", () -> filter = Filter.values()[(filter.ordinal() + 1) % Filter.values().length]);
		int b = kb - rb - fb - 10;
		Ui.rund(g, kx, y, b, h, 5, suche.isFocused() ? KARTE_HELL : KARTE);
		Ui.icon(g, "suche", kx + 6, y + 4.5f, 9, Ui.leise());
		suche.setX(kx + 20);
		suche.setY(y + 5);
		suche.setWidth(b - 26);
	}

	private void auswahl(GuiGraphics g, int mx, int my, int x, int y, int b, int h, String text, String symbol, boolean an,
						 String schluessel, Runnable aktion) {
		float hv = Ui.weich(schluessel, Neon.ueber(mx, my, x, y, b, h));
		Ui.rund(g, x, y, b, h, 5, an ? 0xFFE9EBEE : Ui.mische(KARTE, KARTE_HELL, hv));
		int farbe = an ? 0xFF16171A : Ui.mische(Ui.leise(), Ui.text(), hv);
		float tb = text.isEmpty() ? 0 : Ui.breite(font, text, 0.75f) + 4, sx = x + (b - 9 - tb) / 2f;
		Ui.icon(g, symbol, sx, y + (h - 9) / 2f, 9, farbe);
		if (tb > 0) Ui.text(g, font, text, sx + 13, y + (h - 6) / 2f, 0.75f, farbe);
		ziele.add(schluessel, x, y, b, h, () -> {
			aktion.run();
			nachOben();
		});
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
		int bildH = bh - FUSS_H, cx = bx + bb / 2, boden = by + bildH - 14;
		Ui.rund(g, bx, by, bb, bh, 7, SEITE);
		Ui.rund(g, bx, by, 7, bh, 0, SEITE);   // links ohne Rundung
		g.enableScissor(bx, by, bx + bb, by + bildH);
		schein(g, cx, by + bildH / 2, bb * 0.75f, farbe, 70);
		Ui.schatten(g, cx - bb * 0.2f, boden - 1, bb * 0.4f, 2, 1, 7, 0xB0000000);
		aufDerBuehne(g, w, farbe, cx, boden, bildH);
		g.disableScissor();

		int r = bx + bb - 22;
		float h = Ui.weich("shop-zu", Neon.ueber(mx, my, r, py + 6, 16, 16));
		Ui.rund(g, r, py + 6, 16, 16, 5, Ui.mische(0x00FFFFFF, 0x24FFFFFF, h));
		Ui.icon(g, "x", r + 4, py + 10, 8, Ui.mische(Ui.leise(), Ui.text(), h));
		ziele.add("shop-zu", r, py + 6, 16, 16, this::onClose);

		String name = w != null ? w.eintrag().name() : Blätter.saison()[1];
		String unter = w != null ? w.art().titel + (w.saison() ? " · Saison-Set" : "") : "Saison-Set · Vier Stücke";
		int y = by + bildH;
		Ui.text(g, font, Ui.kuerzen(font, name, 1f, bb - 20), bx + 10, y, 1f, Ui.text());
		Ui.text(g, font, Ui.kuerzen(font, unter, 0.7f, bb - 20), bx + 10, y + 11, 0.7f, Ui.leise());
		knoepfe(g, mx, my, w, bx + 10, y + 20, bb - 20);
	}

	/** Weicher Lichtfleck in der Farbe der Ware. */
	private static void schein(GuiGraphics g, float cx, float cy, float weite, int farbe, int deckkraft) {
		Ui.schatten(g, cx - 1, cy - 1, 2, 2, 1, weite, Farben.alpha(farbe, deckkraft));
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
					stueck(g, teile[i][0], teile[i][1], cx + (i % 2 == 0 ? -1 : 1) * bb / 5, by + bildH * 2 / 5 + (i / 2) * bb / 2, bb / 130f);
				}
				return;
			}
			gross(g, a, w.id(), farbe, cx, by + bildH / 2, Math.min(3f, bb / 52f));
			return;
		}
		int groesse = Math.round(Math.min((bildH - 40) / 2.15f, bb / (w == null || a == Garderobe.Art.FLUEGEL ? 2.3f : 1.8f))), x1 = bx, y1 = by, x2 = bx + bb, y2 = by + bildH;
		float ruhe = a == Garderobe.Art.FLUEGEL ? 172 : a == Garderobe.Art.CAPES ? 152 : -24;   // Rückenstücke zuerst von hinten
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
			knopf(g, mx, my, x, y + 16, b, bb < 110 ? "Quests" : "Zu den Quests", "pokal", Ui.Art.NORMAL, () -> minecraft.setScreen(new QuestScreen(this)));
			return;
		}
		if (!frei) {
			preis(g, x, y + 2, preis, w == null ? Quests.saisonEinzeln(Blätter.saison()) : 0);
			boolean sicher = schluessel.equals(kaufBereit);
			knopf(g, mx, my, x, y + 16, b, sicher ? "Bestätigen" : "Kaufen", sicher ? "haken" : "shop", Ui.Art.HAUPT, () -> {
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
		knopf(g, mx, my, "shop-knopf", x, y, b, 22, text, symbol, art == Ui.Art.HAUPT, aktion);
	}

	/** Schlichter, voll gefüllter Knopf: grün für Kaufen und Anziehen, sonst grau. */
	private void knopf(GuiGraphics g, int mx, int my, String schluessel, int x, int y, int b, int h, String text, String symbol,
					   boolean haupt, Runnable aktion) {
		float hv = Ui.weich(schluessel, Neon.ueber(mx, my, x, y, b, h)), gr = h > 18 ? 0.9f : 0.75f, is = h > 18 ? 10 : 8;
		int farbe = haupt ? Ui.mische(GRUEN, GRUEN_HELL, hv) : Ui.mische(KARTE, KARTE_HELL, hv);
		Ui.rund(g, x, y, b, h, 5, Ui.mische(farbe, 0xFF000000, 0.25f * ziele.druck(schluessel)));
		String t = Ui.kuerzen(font, text, gr, Math.round(b - is - 12));
		float sx = x + (b - is - 5 - Ui.breite(font, t, gr)) / 2f;
		Ui.icon(g, symbol, sx, y + (h - is) / 2f, is, 0xFFFFFFFF);
		Ui.text(g, font, t, sx + is + 5, y + (h - 8 * gr) / 2f + 0.3f, gr, 0xFFFFFFFF);
		ziele.add(schluessel, x, y, b, h, aktion);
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
		boolean start = art == null && filter == Filter.ALLE && reihenfolge == Reihenfolge.NORMAL && suche.getValue().isBlank();
		int b = kb - 8, spalten = Math.max(1, (b + LUECKE) / (KARTE_B + LUECKE));
		if (kb > 260) spalten = Math.max(3, (b + LUECKE) / (80 + LUECKE));   // viel Platz: lieber größere Karten
		int reihe = KARTE_H + LUECKE;
		inhaltHoehe = 8 + (start ? SET_H + LUECKE + Garderobe.Art.values().length * (TITEL_H + reihe)
				: TITEL_H + (liste.size() + spalten - 1) / spalten * reihe);
		int max = Math.max(0, inhaltHoehe - kh);
		scrollZiel = Math.max(0, Math.min(scrollZiel, max));
		scroll = BambusClient.config.menueAnimation ? scroll + (scrollZiel - scroll) * 0.35f : scrollZiel;
		if (Math.abs(scrollZiel - scroll) < 0.5f) scroll = scrollZiel;

		int y = ky - Math.round(scroll);
		if (!Neon.ueber(mx, my, kx, ky, kb, kh)) mx = -1;   // außerhalb leuchtet nichts auf
		g.enableScissor(kx - 2, ky, kx + kb, ky + kh);
		if (start) {
			if (y + SET_H > ky) banner(g, mx, my, kx, y, b);
			y += SET_H + LUECKE;
			for (Garderobe.Art a : Garderobe.Art.values()) {
				titel(g, mx, my, a.titel, null, y, b, () -> wechsle(a));
				// zuerst, was noch fehlt
				List<Ware> reiheA = waren.stream().filter(w -> w.art() == a).sorted(Comparator.comparing(Ware::gehoert)).limit(spalten).toList();
				karten(g, mx, my, reiheA, y + TITEL_H, b, spalten);
				y += TITEL_H + reihe;
			}
		} else {
			long meine = liste.stream().filter(Ware::gehoert).count();
			titel(g, mx, my, art == null ? "Alles" : art.titel, meine + " von " + liste.size() + " gesammelt", y, b, null);
			karten(g, mx, my, liste, y + TITEL_H, b, spalten);
		}
		g.disableScissor();
		if (liste.isEmpty()) {
			String leer = filter == Filter.OFFEN && suche.getValue().isBlank() ? "Du hast hier schon alles" : "Nichts gefunden";
			Ui.textMitte(g, font, leer, kx + b / 2f, ky + kh / 2f - 4, 0.9f, Ui.leise());
		}
		if (max > 0) {
			int spur = kh - 8, balken = Math.max(14, spur * kh / inhaltHoehe);
			Ui.rund(g, kx + kb - 3, ky + (spur - balken) * scroll / max, 3, balken, 1.5f, 0x40FFFFFF);
		}
	}

	/** Überschrift einer Reihe – rechts „Alle ansehen“ (aktion) oder ein leiser Text. */
	private void titel(GuiGraphics g, int mx, int my, String text, String rechts, int y, int b, Runnable aktion) {
		if (y + TITEL_H < ky || y > ky + kh) return;
		Ui.text(g, font, text, kx, y + 5, 0.95f, Ui.text());
		String t = aktion != null ? "Alle ansehen" : rechts;
		int tb = Ui.breite(font, t, 0.7f), x = kx + b - tb - (aktion != null ? 10 : 0);
		if (x < kx + Ui.breite(font, text, 0.95f) + 6) return;
		boolean ueber = aktion != null && Neon.ueber(mx, my, x - 4, y, tb + 14, TITEL_H);
		int farbe = ueber ? Ui.text() : Ui.leise();
		Ui.text(g, font, t, x, y + 6.5f, 0.7f, farbe);
		if (aktion == null) return;
		Ui.icon(g, "rechts", kx + b - 8, y + 5.5f, 7, farbe);
		regalZiel("shop-alle:" + text, x - 4, y, tb + 14, TITEL_H, aktion);
	}

	private void karten(GuiGraphics g, int mx, int my, List<Ware> liste, int y0, int b, int spalten) {
		int kartenB = (b - (spalten - 1) * LUECKE) / spalten;
		for (int i = 0; i < liste.size(); i++) {
			int x = kx + i % spalten * (kartenB + LUECKE), y = y0 + i / spalten * (KARTE_H + LUECKE);
			if (y + KARTE_H < ky || y > ky + kh) continue;
			karte(g, liste.get(i), x, y, kartenB, Neon.ueber(mx, my, x, y, kartenB, KARTE_H));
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

	/** Großes Banner mit dem Set der Jahreszeit, rechts trägt es die eigene Figur. */
	private void banner(GuiGraphics g, int mx, int my, int x, int y, int b) {
		String[] s = Blätter.saison();
		int farbe = Blätter.blattFarbe(), figurB = Math.min(130, b * 2 / 5), fx = x + b - figurB;
		float hv = Ui.weich("shop-set", Neon.ueber(mx, my, x, y, b, SET_H));
		Ui.rund(g, x, y, b, SET_H, 6, Ui.mische(KARTE, farbe, 0.10f + 0.06f * hv));
		int y1 = Math.max(y, ky), y2 = Math.min(y + SET_H, ky + kh);
		g.enableScissor(x + 1, y1, x + b - 1, y2);
		schein(g, fx + figurB / 2f, y + SET_H / 2f, figurB * 0.8f, farbe, 110);
		Kosmetik.Outfit outfit = Kosmetik.Outfit.NICHTS;
		String[][] teile = Quests.saisonStuecke(s);
		for (String[] st : teile) outfit = outfit.mit(Garderobe.Art.zuSchluessel(st[0]), st[1]);
		if (minecraft.player != null) {
			EmoteSpieler.anprobe(g, outfit, fx, y, x + b, y + SET_H, 42, -28, 1.35f);
		} else {
			for (int i = 0; i < 2; i++) stueck(g, teile[i][0], teile[i][1], fx + figurB / 4 + i * figurB / 2, y + SET_H / 2, 0.9f);
		}
		g.disableScissor();
		Ui.rundRand(g, x, y, b, SET_H, 6, 0.34f, gewaehlt == null ? 0xB0FFFFFF : LINIE);

		int tb = b - figurB - 12;
		Ui.text(g, font, Ui.kuerzen(font, "SAISON-SET", 0.65f, tb), x + 12, y + 13, 0.65f, Ui.mische(farbe, 0xFFFFFFFF, 0.3f));
		Ui.text(g, font, Ui.kuerzen(font, s[1], 1.7f, tb), x + 12, y + 23, 1.7f, Ui.text());
		if (Blätter.saisonOffen()) preis(g, x + 12, y + 46, Integer.parseInt(s[3]), Quests.saisonEinzeln(s));
		else besitz(g, x + 12, y + 46, "Gehört dir");
		Ui.text(g, font, Ui.kuerzen(font, "Vier Stücke, ein Preis", 0.7f, tb), x + 12, y + 60, 0.7f, Ui.leise());
		regalZiel("shop-set", x, y, b, SET_H, () -> zeige(null));
	}

	private void besitz(GuiGraphics g, float x, float y, String text) {
		Ui.icon(g, "haken", x, y, 7, GRUEN_HELL);
		Ui.text(g, font, text, x + 10, y + 1, 0.7f, Ui.leise());
	}

	private void karte(GuiGraphics g, Ware w, int x, int y, int b, boolean ueber) {
		boolean aktiv = w.schluessel().equals(gewaehlt);
		float hv = Ui.weich("shop-karte:" + w.schluessel(), ueber);
		Ui.rund(g, x, y, b, KARTE_H, 6, Ui.mische(KARTE, KARTE_HELL, hv));
		g.enableScissor(x + 1, Math.max(y, ky), x + b - 1, Math.min(y + BILD_H + 2, ky + kh));
		schein(g, x + b / 2f, y + BILD_H / 2f + 4, Math.min(b, BILD_H) * 0.62f, w.eintrag().farbe(), Math.round(60 + 50 * hv));
		g.disableScissor();
		bild(g, w, x + 1, y + 2, b - 2, ueber);
		Ui.rundRand(g, x, y, b, KARTE_H, 6, aktiv ? 0.67f : 0.34f, aktiv ? 0xE6FFFFFF : Ui.mische(LINIE, 0x50FFFFFF, hv));

		if (w.saison() && !w.gehoert()) Ui.icon(g, "stern", x + 5, y + 5, 8, Ui.mische(Blätter.blattFarbe(), 0xFFFFFFFF, 0.3f));
		Ui.text(g, font, Ui.kuerzen(font, w.eintrag().name(), 0.75f, b - 12), x + 6, y + BILD_H + 7, 0.75f, Ui.text());
		int y2 = y + BILD_H + 17;
		if (w.gehoert()) besitz(g, x + 6, y2, getragen(w) ? "Angezogen" : "Gehört dir");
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
			case FLUEGEL -> EmoteSpieler.anprobe(g, nur, x, y, x2, y2, Math.min(40, Math.round(b / 2.4f)), 180, 1.45f);   // beide Flügel gleich gut zu sehen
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

	// ================================================================== Eingabe

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doppelt) {
		if (e.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (ziele.klick(e.x(), e.y())) return true;
			if (Neon.ueber(e.x(), e.y(), bx, by, bb, bh - FUSS_H)) {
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
