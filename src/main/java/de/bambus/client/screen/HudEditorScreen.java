package de.bambus.client.screen;

import de.bambus.client.Sprache;

import com.mojang.blaze3d.platform.InputConstants;
import de.bambus.client.BambusClient;
import de.bambus.client.Farben;
import de.bambus.client.Hinweise;
import de.bambus.client.hud.HudModul;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * HUD-Editor: Anzeigen mit der Maus verschieben und in der Größe ändern.
 * Beim Ziehen rasten sie an Bildschirmrändern, der Mitte und an anderen Anzeigen ein
 * (Shift gedrückt halten = frei schieben). Größe: Ecke unten rechts ziehen oder Mausrad.
 * Ausblenden: ✕ neben dem Namen oder Entf – das Modul ist dann auch im Mod-Menü aus; Strg+Z holt es zurück.
 * Oben schwebt eine Leiste: „+ HUD hinzufügen“ (Liste aller Anzeigen mit Suche), Rückgängig, Zurücksetzen,
 * Mod-Menü und Fertig.
 */
public class HudEditorScreen extends Screen {

	private static final int RASTER = 4;      // Einrast-Abstand in Pixeln
	private static final int GRIFF = 5;       // Größe des Eck-Griffs

	private final Screen eltern;
	private HudModul gezogen = null;
	private HudModul groesseAendern = null;
	private int versatzX;
	private int versatzY;
	/** Hilfslinien des aktuellen Einrastens (-1 = keine). */
	private int linieX = -1;
	private int linieY = -1;
	private long groesseZeigenBis;
	private HudModul groesseZeigen;
	/** Zuletzt markiertes Modul – bleibt markiert, solange die Maus auf seinem ✕ ist. */
	private HudModul markiert;
	/** Ausgeblendete Module, neueste zuerst (für Strg+Z). */
	private final Deque<HudModul> ausgeblendet = new ArrayDeque<>();

	private final Ui.Ziele ziele = new Ui.Ziele();
	/** Liste „HUD hinzufügen“ offen? */
	private boolean listeOffen;
	private long listeSeit;
	private float listeScroll;
	private EditBox suche;

	/** Über Rechts-Shift geöffnet: HUD sofort bearbeitbar, in der Mitte das Mod-Menü, unten Garderobe & Co. */
	private final boolean schnell;

	public HudEditorScreen(Screen eltern) {
		this(eltern, false);
	}

	public HudEditorScreen(Screen eltern, boolean schnell) {
		super(Component.literal(Sprache.t("HUD verschieben")));
		this.eltern = eltern;
		this.schnell = schnell;
	}

	@Override
	protected void init() {
		String alt = suche == null ? "" : suche.getValue();
		suche = new EditBox(font, 0, 0, 150, 12, Component.literal(Sprache.t("Suche")));
		suche.setHint(Component.literal(Sprache.t("Anzeige suchen …")).withColor(0xFF6B7380));
		suche.setBordered(false);
		suche.setTextColor(0xFFFFFFFF);
		suche.setValue(alt);
		suche.setResponder(t -> listeScroll = 0);
		suche.visible = listeOffen;
		addRenderableWidget(suche);
		if (!BambusClient.config.neuesDesign) {   // klassisches Design: zwei Knöpfe unten statt der Leiste
			addRenderableWidget(Button.builder(Component.literal(Sprache.t("Zurücksetzen")), b -> allesZuruecksetzen())
					.bounds(width / 2 - 104, height - 28, 100, 20).build());
			addRenderableWidget(Button.builder(Component.literal(Sprache.t("Fertig")), b -> onClose())
					.bounds(width / 2 + 4, height - 28, 100, 20).build());
		}
	}

	private void allesZuruecksetzen() {
		for (HudModul m : BambusClient.MODULE) {
			m.zuruecksetzen();
		}
		BambusClient.config.speichern();
		Hinweise.zeige("hud", "HUD zurückgesetzt", "Alle Anzeigen an ihrem Standardplatz", Farben.NEON);
	}

	private void liste(boolean offen) {
		listeOffen = offen;
		listeSeit = System.currentTimeMillis();
		suche.visible = offen;
		if (offen) {
			suche.setValue("");
			setFocused(suche);
		} else {
			setFocused(null);
		}
	}

	private boolean sichtbar(HudModul m) {
		return m.pos().an && m.breite(minecraft, true) > 0;
	}

	private int bx(HudModul m) { return m.x(minecraft, true); }
	private int by(HudModul m) { return m.y(minecraft, true); }
	private int bb(HudModul m) { return m.breiteS(minecraft, true); }
	private int bh(HudModul m) { return m.hoeheS(minecraft, true); }

	private boolean darueber(HudModul m, double mx, double my) {
		return mx >= bx(m) && my >= by(m) && mx < bx(m) + bb(m) && my < by(m) + bh(m);
	}

	private boolean aufGriff(HudModul m, double mx, double my) {
		int ex = bx(m) + bb(m), ey = by(m) + bh(m);
		return mx >= ex - GRIFF - 1 && my >= ey - GRIFF - 1 && mx <= ex + 2 && my <= ey + 2;
	}

	/** Name und Größe über dem Modul (oder darunter, wenn oben kein Platz ist): {x, y, b}. */
	private int[] namensFeld(HudModul m) {
		String name = m.name + "  " + Math.round(m.skala() * 100) + " %";
		int nb = (int) (font.width(Sprache.t(name)) * 0.75f) + 6;
		int ny = by(m) - 11 < 0 ? by(m) + bh(m) + 3 : by(m) - 11;
		return new int[]{bx(m) - 1, ny, nb};
	}

	/** Das ✕ direkt neben dem Namen: {x, y, b, h}. */
	private int[] loeschFeld(HudModul m) {
		int[] n = namensFeld(m);
		return new int[]{n[0] + n[2] + 2, n[1], 10, 9};
	}

	private boolean aufLoeschen(HudModul m, double mx, double my) {
		if (m == null || !sichtbar(m)) {
			return false;
		}
		int[] f = loeschFeld(m);
		return Neon.ueber(mx, my, f[0], f[1], f[2], f[3]);
	}

	/** Über der Namenszeile samt ✕ – etwas großzügiger, damit die Lücke zum Modul nicht stört. */
	private boolean aufBeschriftung(HudModul m, double mx, double my) {
		if (m == null || !sichtbar(m)) {
			return false;
		}
		int[] n = namensFeld(m);
		int[] f = loeschFeld(m);
		return Neon.ueber(mx, my, n[0] - 2, n[1] - 3, f[0] + f[2] - n[0] + 4, f[3] + 6);
	}

	/** Modul ausblenden: aus im HUD und im Mod-Menü. */
	private void ausblenden(HudModul m) {
		m.pos().an = false;
		ausgeblendet.push(m);
		markiert = null;
		BambusClient.config.speichern();
		Hinweise.zeige("hud", m.name + " ausgeblendet", "Strg+Z holt es zurück · im Mod-Menü wieder einschalten", Farben.NEON_PINK);
	}

	private void zurueckholen() {
		HudModul m = ausgeblendet.poll();
		if (m == null) {
			return;
		}
		m.pos().an = true;
		BambusClient.config.speichern();
		Hinweise.zeige("hud", m.name + " wieder da", "", Farben.NEON);
	}

	private HudModul oben(double mx, double my) {
		for (int i = BambusClient.MODULE.size() - 1; i >= 0; i--) {
			HudModul m = BambusClient.MODULE.get(i);
			if (sichtbar(m) && (darueber(m, mx, my) || aufGriff(m, mx, my))) return m;
		}
		return null;
	}

	@Override
	public void renderBackground(GuiGraphics g, int mausX, int mausY, float delta) {
		// kein Weichzeichner – man soll das Spiel dahinter sehen
		g.fill(0, 0, width, height, 0x50000000);
		Neon.gitter(g, 0, 0, width, height, 20, Farben.alpha(Farben.NEON, 14));
		g.fill(width / 2, 0, width / 2 + 1, height, Farben.alpha(Farben.NEON_CYAN, 30));
		g.fill(0, height / 2, width, height / 2 + 1, Farben.alpha(Farben.NEON_CYAN, 30));
	}

	@Override
	public void render(GuiGraphics g, int mausX, int mausY, float delta) {
		HudModul hover = gezogen != null ? gezogen : groesseAendern != null ? groesseAendern
				: aufBeschriftung(markiert, mausX, mausY) ? markiert : oben(mausX, mausY);
		markiert = hover;

		for (HudModul m : BambusClient.MODULE) {
			if (!sichtbar(m)) {
				continue;
			}
			m.zeichneAnPosition(g, minecraft, true);
			int x = bx(m), y = by(m), b = bb(m), h = bh(m);
			boolean aktiv = m == hover;
			float k = Anim.zu("editor:" + m.id, aktiv ? 1f : 0f, Anim.GLEITEN);
			g.renderOutline(x - 1, y - 1, b + 2, h + 2, Anim.mische(0x60FFFFFF, Farben.NEON, k));
			if (k > 0.02f) {
				Neon.leuchtRahmen(g, x - 1, y - 1, b + 2, h + 2, Farben.alpha(Farben.NEON, (int) (200 * k)), 0.6f * k);
				// Eck-Griff zum Größe-Ändern
				int gx = x + b - GRIFF, gy = y + h - GRIFF;
				g.fill(gx, gy, x + b + 1, y + h + 1, Farben.alpha(Farben.NEON, (int) (255 * k)));
				g.fill(gx + 1, gy + 1, x + b, y + h, Farben.alpha(0xFF05080C, (int) (255 * k)));
				g.fill(gx + 2, gy + 2, x + b - 1, y + h - 1, Farben.alpha(Farben.NEON, (int) (255 * k)));
				// Name darüber, daneben ✕ zum Ausblenden
				String name = m.name + "  " + Math.round(m.skala() * 100) + " %";
				int[] n = namensFeld(m);
				g.fill(n[0], n[1], n[0] + n[2], n[1] + 9, Farben.alpha(0xFF05080C, (int) (220 * k)));
				Neon.text(g, font, name, x + 2, n[1] + 1, 0.75f, Farben.alpha(Farben.NEON, (int) (255 * k)), false);
				int[] f = loeschFeld(m);
				boolean ueberX = Neon.ueber(mausX, mausY, f[0], f[1], f[2], f[3]);
				g.fill(f[0], f[1], f[0] + f[2], f[1] + f[3], Farben.alpha(ueberX ? Farben.ROT : 0xFF05080C, (int) (230 * k)));
				g.renderOutline(f[0], f[1], f[2], f[3], Farben.alpha(Farben.ROT, (int) (255 * k)));
				Neon.text(g, font, "✕", f[0] + 3, f[1] + 1, 0.75f, Farben.alpha(ueberX ? Farben.WEISS : Farben.ROT, (int) (255 * k)), false);
			}
		}

		// Hilfslinien beim Einrasten
		if (linieX >= 0) g.fill(linieX, 0, linieX + 1, height, Farben.alpha(Farben.NEON_PINK, 200));
		if (linieY >= 0) g.fill(0, linieY, width, linieY + 1, Farben.alpha(Farben.NEON_PINK, 200));

		// große Prozentanzeige beim Ändern der Größe
		HudModul gz = groesseAendern != null ? groesseAendern : (System.currentTimeMillis() < groesseZeigenBis ? groesseZeigen : null);
		if (gz != null) {
			String p = Math.round(gz.skala() * 100) + " %";
			Neon.leuchtText(g, font, p, width / 2 - (int) (font.width(Sprache.t(p)) * 1.5f), 18, 3f, Farben.NEON);
		}

		String[] tipps = {"Ziehen = verschieben  ·  Ecke/Mausrad = Größe  ·  Shift = frei  ·  Rechtsklick = 100 %",
				"Entf = ausblenden  ·  Strg+Z = zurückholen"};
		String eineZeile = tipps[0] + "  ·  " + tipps[1];
		if (font.width(Sprache.t(eineZeile)) * 0.75f <= width - 24) {
			tipps = new String[]{eineZeile};
		}
		if (!BambusClient.config.neuesDesign) {
			klassischeTipps(g, tipps);
			super.render(g, mausX, mausY, delta);
			return;
		}
		MenüStil.anwenden();
		Ui.deck = gezogen != null || groesseAendern != null ? 0.35f : 1f;   // beim Ziehen tritt alles zurück
		for (int i = 0; i < tipps.length; i++) {   // unten, von unten nach oben
			float tb = Ui.breite(font, tipps[i], 0.7f);
			float ty = height - (schnell ? 58 : 16) - (tipps.length - 1 - i) * 13;
			Ui.rund(g, width / 2f - tb / 2 - 7, ty - 3, tb + 14, 12, Ui.radiusKlein(), MenüStil.kompakt() ? 0xE6000000 : 0xC00B0F14);
			Ui.text(g, font, tipps[i], width / 2f - tb / 2, ty, 0.7f, Ui.leise());
		}
		ziele.leeren();
		if (schnell && !listeOffen) schnellmenue(g, mausX, mausY);
		leiste(g, mausX, mausY);
		if (listeOffen) liste(g, mausX, mausY);
		Ui.deck = 1f;
		super.render(g, mausX, mausY, delta);
	}

	/** Klassisches Design: Tipps als schlichte Zeilen über den Knöpfen. */
	private void klassischeTipps(GuiGraphics g, String[] tipps) {
		for (int i = 0; i < tipps.length; i++) {   // von unten nach oben über den Knöpfen
			int tb = (int) (font.width(Sprache.t(tipps[i])) * 0.75f);
			int ty = height - 42 - (tipps.length - 1 - i) * 11;
			g.fill(width / 2 - tb / 2 - 6, ty - 2, width / 2 + tb / 2 + 6, ty + 9, 0xB005080C);
			Neon.text(g, font, tipps[i], width / 2 - tb / 2, ty, 0.75f, Farben.WEISS, false);
		}
	}

	/** Rechts-Shift: großer Mod-Menü-Knopf in der Mitte, darunter am Rand eine Leiste mit den anderen Bereichen. */
	private void schnellmenue(GuiGraphics g, int mx, int my) {
		float k = Ui.rein((System.currentTimeMillis() - offenSeit) / 1000f, 0.05f, 0.35f);
		float alt = Ui.deck;
		Ui.deck *= k;
		// Mitte: Mod-Menü
		float mb = Math.max(150, Ui.breite(font, Ui.label("Mod-Menü"), 1.1f) + 64), mh = 38;
		float mxp = (width - mb) / 2f, myp = (height - mh) / 2f + (1 - k) * 8;
		boolean ueM = Neon.ueber(mx, my, Math.round(mxp), Math.round(myp), Math.round(mb), Math.round(mh));
		float hvM = Ui.weich("hud:mod", ueM);
		if (MenüStil.clean()) Ui.schatten(g, mxp, myp + 3, mb, mh, Ui.radius(), 12, 0x90000000);
		if (MenüStil.bambus() && hvM > 0.01f) Ui.schatten(g, mxp, myp, mb, mh, Ui.radius(), 10, Farben.alpha(Farben.NEON, (int) (90 * hvM)));
		Ui.knopf(g, font, mxp, myp, mb, mh, "Mod-Menü", "werkzeug", Ui.Art.HAUPT, hvM, ziele.druck("mod"));
		ziele.add("mod", mxp, myp, mb, mh, () -> minecraft.setScreen(new BambusMenuScreen(this)));
		Ui.textMitte(g, font, "Module, Fadenkreuz, Texturen und Design", width / 2f, myp + mh + 7, 0.6f, Farben.alpha(Ui.leise(), 220));

		// unten: die anderen Bereiche
		java.util.List<String[]> knoepfe = new java.util.ArrayList<>();
		java.util.List<Runnable> aktionen = new java.util.ArrayList<>();
		knoepfe.add(new String[]{"Garderobe", "garderobe"});
		aktionen.add(() -> minecraft.setScreen(new GarderobeScreen(this)));
		knoepfe.add(new String[]{"Shop", "shop"});
		aktionen.add(() -> minecraft.setScreen(new ShopScreen(this)));
		knoepfe.add(new String[]{"Emotes", "funkeln"});
		aktionen.add(() -> minecraft.setScreen(new EmoteMenuScreen(this)));
		knoepfe.add(new String[]{"Quests", "pokal"});
		aktionen.add(() -> minecraft.setScreen(new QuestScreen(this)));
		if (BambusClient.config.helferAn) {
			knoepfe.add(new String[]{"Helfer", "hilfe"});
			aktionen.add(() -> minecraft.setScreen(new HelferScreen(this)));
		}
		float kh = 24, abstand = 4, pad = 4;
		float[] kb = new float[knoepfe.size()];
		float gesamt = 2 * pad - abstand;
		for (int i = 0; i < kb.length; i++) {
			kb[i] = Ui.breite(font, Ui.label(knoepfe.get(i)[0]), 0.85f);
			gesamt += kb[i] + abstand;
		}
		float rand = Math.min(42, (width - 8 - gesamt) / kb.length);   // Symbol und Luft
		boolean nurSymbole = rand < 38;                                 // in sehr schmalen Fenstern ohne Text
		gesamt = 2 * pad - abstand;
		for (int i = 0; i < kb.length; i++) {
			kb[i] = nurSymbole ? 32 : kb[i] + rand;
			gesamt += kb[i] + abstand;
		}
		float dh = kh + 2 * pad;
		float dx = (width - gesamt) / 2f, dy = height - dh - 10 + (1 - k) * 8;
		if (MenüStil.clean()) Ui.schatten(g, dx, dy + 2, gesamt, dh, Ui.radius(), 10, 0x80000000);
		Ui.rund(g, dx, dy, gesamt, dh, Ui.radius(), MenüStil.clean() ? 0xEB1A1D22 : MenüStil.kompakt() ? 0xFA0B0C0E : 0xF00A111A);
		Ui.rundRand(g, dx, dy, gesamt, dh, Ui.radius(), 1, Ui.rand(0));
		float cx = dx + pad;
		for (int i = 0; i < kb.length; i++) {
			String name = nurSymbole ? "" : knoepfe.get(i)[0];
			boolean ue = Neon.ueber(mx, my, Math.round(cx), Math.round(dy + pad), Math.round(kb[i]), Math.round(kh));
			Ui.knopf(g, font, cx, dy + pad, kb[i], kh, name, knoepfe.get(i)[1], Ui.Art.LEISE, Ui.weich("hud:dock" + i, ue), ziele.druck("dock" + i));
			ziele.add("dock" + i, cx, dy + pad, kb[i], kh, aktionen.get(i));
			cx += kb[i] + abstand;
		}
		Ui.deck = alt;
	}

	/** Die schwebende Leiste oben in der Mitte. */
	private void leiste(GuiGraphics g, int mx, int my) {
		float k = Ui.rein((System.currentTimeMillis() - offenSeit) / 1000f, 0, 0.3f);
		float alt = Ui.deck;
		Ui.deck *= k;
		int h = 28, pad = 4, kb = 24;
		String hinzu = "HUD hinzufügen";
		float hinzuB = Ui.breite(font, Ui.label(hinzu), 0.85f) + 36;
		float fertigB = Ui.breite(font, Ui.label("Fertig"), 0.85f) + 46;
		float marke = 16 + 5 + Ui.breite(font, "HUD", 0.9f) + 10;
		float b = pad + marke + 1 + 8 + hinzuB + 6 + 3 * (kb + 4) + 6 + fertigB + pad;
		float x = (width - b) / 2f, y = 8 - (1 - k) * 8;
		if (MenüStil.clean()) Ui.schatten(g, x, y + 2, b, h, Ui.radius(), 10, 0x80000000);
		Ui.rund(g, x, y, b, h, Ui.radius(), MenüStil.clean() ? 0xEB1A1D22 : MenüStil.kompakt() ? 0xFA0B0C0E : 0xF00A111A);
		Ui.rundRand(g, x, y, b, h, Ui.radius(), 1, Ui.rand(0));
		float cx = x + pad + 4;
		Neon.logo(g, Math.round(cx), Math.round(y + 6), 16);
		Ui.text(g, font, "HUD", cx + Neon.logoBreite(16) + 5, y + 10, 0.9f, MenüStil.bambus() ? Farben.NEON : Ui.text());
		cx = x + pad + marke;
		Ui.rund(g, cx, y + 7, 1, h - 14, 0, Ui.rand(0));
		cx += 8;
		// + HUD hinzufügen
		boolean ue = Neon.ueber(mx, my, Math.round(cx), Math.round(y + pad), Math.round(hinzuB), h - 2 * pad);
		Ui.knopf(g, font, cx, y + pad, hinzuB, h - 2 * pad, hinzu, "plus", listeOffen ? Ui.Art.HAUPT : Ui.Art.NORMAL,
				Ui.weich("hud:hinzu", ue), ziele.druck("hinzu"));
		ziele.add("hinzu", cx, y + pad, hinzuB, h - 2 * pad, () -> liste(!listeOffen));
		float listeX = cx;
		cx += hinzuB + 6;
		// Rückgängig, Zurücksetzen, Mod-Menü
		String[][] symbole = {{"rueckgaengig", "Rückgängig (Strg+Z)"}, {"neu", "Alles zurücksetzen"}, {"werkzeug", "Mod-Menü"}};
		Runnable[] aktionen = {this::zurueckholen, this::allesZuruecksetzen, () -> minecraft.setScreen(new BambusMenuScreen(this))};
		String tipp = null;
		for (int i = 0; i < 3; i++) {
			float bx = cx + i * (kb + 4), by = y + (h - kb) / 2f;
			boolean aktiv = i != 0 || !ausgeblendet.isEmpty();
			boolean ueber = Neon.ueber(mx, my, Math.round(bx), Math.round(by), kb, kb);
			float hv = Ui.weich("hud:knopf" + i, ueber && aktiv);
			if (hv > 0.01f) Ui.rund(g, bx, by, kb, kb, Ui.radiusKlein(), Ui.mische(0x00FFFFFF, 0x1FFFFFFF, hv));
			float is = 11;
			Ui.icon(g, symbole[i][0], bx + (kb - is) / 2, by + (kb - is) / 2, is,
					aktiv ? Anim.mische(Ui.leise(), Ui.text(), hv) : Farben.alpha(Ui.sehrLeise(), 140));
			if (aktiv) ziele.add("knopf" + i, bx, by, kb, kb, aktionen[i]);
			if (ueber) tipp = symbole[i][1];
		}
		cx += 3 * (kb + 4) + 6;
		boolean ueF = Neon.ueber(mx, my, Math.round(cx), Math.round(y + pad), Math.round(fertigB), h - 2 * pad);
		Ui.knopf(g, font, cx, y + pad, fertigB, h - 2 * pad, "Fertig", "haken", listeOffen ? Ui.Art.NORMAL : Ui.Art.HAUPT,
				Ui.weich("hud:fertig", ueF), ziele.druck("fertig"));
		ziele.add("fertig", cx, y + pad, fertigB, h - 2 * pad, this::onClose);
		if (tipp != null && !listeOffen) {   // kleine Erklärung unter dem Symbol
			float tb = Ui.breite(font, tipp, 0.7f) + 12;
			float tx = Math.max(4, Math.min(width - tb - 4, mx - tb / 2));
			Ui.rund(g, tx, y + h + 5, tb, 14, Ui.radiusKlein(), MenüStil.clean() ? 0xF22A2E35 : 0xF20B0F14);
			Ui.text(g, font, tipp, tx + 6, y + h + 9, 0.7f, Ui.text());
		}
		this.listeX = listeX;
		this.listeY = y + h + 6;
		Ui.deck = alt;
	}

	private final long offenSeit = System.currentTimeMillis();
	private float listeX, listeY;

	/** Zeilen der offenen Liste (für Klick und Drag and Drop): x, y, Breite, Höhe + Modul. */
	private record Zeile(int x, int y, int b, int h, HudModul modul) {}
	private final java.util.List<Zeile> zeilen = new java.util.ArrayList<>();
	/** Modul, auf dem in der Liste die Maus gedrückt wurde – wird zum Ziehen, sobald die Maus sich bewegt. */
	private HudModul kandidat;
	private double kandidatX, kandidatY;

	private HudModul zeileBei(double mx, double my) {
		for (Zeile z : zeilen) {
			if (Neon.ueber(mx, my, z.x(), z.y(), z.b(), z.h())) return z.modul();
		}
		return null;
	}

	private void umschalten(HudModul m) {
		m.pos().an = !m.pos().an;
		ausgeblendet.remove(m);
		BambusClient.config.speichern();
	}

	/** Zieht ein Modul aus der Liste ins HUD: einschalten, Liste zu, Modul hängt an der Maus. */
	private void ausListeZiehen(HudModul m, double mx, double my) {
		m.pos().an = true;
		ausgeblendet.remove(m);
		liste(false);
		gezogen = m;
		versatzX = bb(m) / 2;
		versatzY = Math.min(8, bh(m) / 2);
		markiert = m;
		minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.2f));
	}

	/** Alle Anzeigen zum Ein- und Ausschalten, mit Suche. */
	private void liste(GuiGraphics g, int mx, int my) {
		String s = suche.getValue().trim().toLowerCase(java.util.Locale.ROOT);
		java.util.List<HudModul> treffer = new java.util.ArrayList<>();
		for (HudModul m : BambusClient.MODULE) {
			if (s.isEmpty() || Sprache.t(m.name).toLowerCase(java.util.Locale.ROOT).contains(s)
					|| m.name.toLowerCase(java.util.Locale.ROOT).contains(s)) treffer.add(m);
		}
		treffer.sort((a, b) -> Sprache.t(a.name).compareToIgnoreCase(Sprache.t(b.name)));
		zeilen.clear();
		int b = 220, zh = 22, kopf = 26, pad = 4, fuss = 14;
		int max = Math.max(3, (int) ((height - listeY - 40 - kopf) / zh));
		int sichtbar = Math.min(max, Math.max(1, treffer.size()));
		int h = kopf + sichtbar * zh + 2 * pad + fuss;
		float k = BambusClient.config.menueAnimation ? Anim.aus((System.currentTimeMillis() - listeSeit) / 140f) : 1f;
		float alt = Ui.deck;
		Ui.deck = k;
		float x = Math.min(listeX, width - b - 6), y = listeY - (1 - k) * 6;
		Ui.schatten(g, x, y + 3, b, h, Ui.radius(), 12, 0x99000000);
		Ui.rund(g, x, y, b, h, Ui.radius(), MenüStil.clean() ? 0xF51C1F24 : MenüStil.kompakt() ? 0xFF0E0F12 : 0xF50B1520);
		Ui.rundRand(g, x, y, b, h, Ui.radius(), 1, Ui.rand(0.3f));
		// Suchfeld
		Ui.rund(g, x + pad, y + pad, b - 2 * pad, kopf - 4, Ui.radiusKlein(), 0x14FFFFFF);
		Ui.icon(g, "suche", x + pad + 6, y + pad + 6, 10, Ui.leise());
		suche.setX(Math.round(x + pad + 22));
		suche.setY(Math.round(y + pad + 7));
		suche.setWidth(b - 2 * pad - 28);
		ziele.add("liste-zu", 0, 0, width, height, () -> liste(false));
		ziele.add("liste", x, y, b, h, () -> {});   // Klicks in die Liste schließen sie nicht

		int scrollMax = Math.max(0, treffer.size() - sichtbar);
		listeScroll = Math.max(0, Math.min(listeScroll, scrollMax));
		int erste = Math.round(listeScroll);
		if (treffer.isEmpty()) {
			Ui.text(g, font, "Keine Anzeige gefunden", x + pad + 10, y + kopf + pad + 7, 0.8f, Ui.leise());
		}
		for (int i = 0; i < sichtbar && erste + i < treffer.size(); i++) {
			HudModul m = treffer.get(erste + i);
			float zy = y + kopf + pad + i * zh;
			boolean ueber = Neon.ueber(mx, my, Math.round(x + pad), Math.round(zy), b - 2 * pad, zh);
			float hv = Ui.weich("hud:zeile" + m.id, ueber);
			if (hv > 0.02f) Ui.rund(g, x + pad, zy, b - 2 * pad, zh, Ui.radiusKlein(), Ui.mische(0x00FFFFFF, 0x1AFFFFFF, hv));
			boolean an = m.pos().an;
			Symbole.zeichne(g, Symbole.fuer(m.id), Math.round(x + pad + 7), Math.round(zy + 7), 1,
					Farben.alpha(an ? Ui.akzentText() : Ui.leise(), Math.round(255 * Ui.deck)));
			Ui.text(g, font, Ui.kuerzen(font, m.name, 0.8f, b - 80), x + pad + 22, zy + 7.5f, 0.8f, an ? Ui.text() : Ui.leise());
			if (Ui.deck > 0.5f) Neon.schalter(g, Math.round(x + b - pad - 26), Math.round(zy + 6.5f), an, "hud:" + m.id);
			zeilen.add(new Zeile(Math.round(x + pad), Math.round(zy), b - 2 * pad, zh, m));
		}
		Ui.text(g, font, "Klick = ein/aus  ·  ziehen = ins HUD setzen", x + pad + 6, y + h - fuss + 1, 0.6f, Ui.sehrLeise());
		if (scrollMax > 0) {   // Bildlaufleiste
			float bh = (h - kopf - 2 * pad - fuss) * sichtbar / (float) treffer.size();
			float by = y + kopf + pad + (h - kopf - 2 * pad - fuss - bh) * (listeScroll / scrollMax);
			Ui.rund(g, x + b - 3, by, 2, bh, 1, 0x40FFFFFF);
		}
		Ui.deck = alt;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doppelt) {
		if (listeOffen && suche.isMouseOver(e.x(), e.y())) {
			return super.mouseClicked(e, doppelt);
		}
		if (listeOffen && e.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
			HudModul z = zeileBei(e.x(), e.y());
			if (z != null) {   // erst beim Loslassen oder Ziehen entscheiden: Umschalten oder ins HUD setzen
				kandidat = z;
				kandidatX = e.x();
				kandidatY = e.y();
				return true;
			}
		}
		if (e.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && gezogen == null && ziele.klick(e.x(), e.y())) {
			return true;
		}
		if (listeOffen) {
			liste(false);
			return true;
		}
		if (super.mouseClicked(e, doppelt)) {
			return true;
		}
		if (e.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && aufLoeschen(markiert, e.x(), e.y())) {
			ausblenden(markiert);
			return true;
		}
		HudModul m = oben(e.x(), e.y());
		if (m == null) {
			return false;
		}
		if (e.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {            // Rechtsklick: Größe zurück auf 100 %
			m.pos().groesse = 1f;
			zeigeGroesse(m);
			BambusClient.config.speichern();
			return true;
		}
		if (aufGriff(m, e.x(), e.y())) {
			groesseAendern = m;
		} else {
			gezogen = m;
			versatzX = (int) e.x() - bx(m);
			versatzY = (int) e.y() - by(m);
		}
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (kandidat != null) {
			if (Math.hypot(e.x() - kandidatX, e.y() - kandidatY) < 4) return true;   // noch ein Klick
			HudModul m = kandidat;
			kandidat = null;
			ausListeZiehen(m, e.x(), e.y());
		}
		if (groesseAendern != null) {
			HudModul m = groesseAendern;
			float roh = (float) ((e.x() - bx(m)) / Math.max(1, m.breite(minecraft, true)));
			m.pos().groesse = Math.max(0.5f, Math.min(2.5f, Math.round(roh * 20) / 20f));   // in 5-%-Schritten
			return true;
		}
		if (gezogen != null) {
			int b = bb(gezogen);
			int h = bh(gezogen);
			int nx = (int) e.x() - versatzX;
			int ny = (int) e.y() - versatzY;
			linieX = -1;
			linieY = -1;
			if (!e.hasShiftDown()) {
				int[] sx = einrasten(nx, b, true);
				int[] sy = einrasten(ny, h, false);
				nx = sx[0];
				linieX = sx[1];
				ny = sy[0];
				linieY = sy[1];
			}
			gezogen.pos().x = Math.max(0, Math.min(nx, width - b));
			gezogen.pos().y = Math.max(0, Math.min(ny, height - h));
			return true;
		}
		return super.mouseDragged(e, dx, dy);
	}

	/**
	 * Sucht die nächste Kante (Bildschirmrand, Mitte, Kanten/Mitten anderer Anzeigen).
	 * Gibt {neue Position, Hilfslinie oder -1} zurück.
	 */
	private int[] einrasten(int pos, int groesse, boolean waagerecht) {
		int bildschirm = waagerecht ? width : height;
		int beste = pos, linie = -1, abstand = RASTER + 1;
		// Kandidaten als {Position der Anzeige, Lage der Hilfslinie}
		java.util.List<int[]> ziele = new java.util.ArrayList<>();
		ziele.add(new int[]{2, 2});
		ziele.add(new int[]{bildschirm - groesse - 2, bildschirm - 2});
		ziele.add(new int[]{bildschirm / 2 - groesse / 2, bildschirm / 2});
		for (HudModul o : BambusClient.MODULE) {
			if (o == gezogen || !sichtbar(o)) continue;
			int a = waagerecht ? bx(o) : by(o);
			int l = waagerecht ? bb(o) : bh(o);
			ziele.add(new int[]{a, a});                          // gleiche linke/obere Kante
			ziele.add(new int[]{a + l - groesse, a + l});        // gleiche rechte/untere Kante
			ziele.add(new int[]{a + l + 2, a + l});              // direkt dahinter
			ziele.add(new int[]{a - groesse - 2, a});            // direkt davor
			ziele.add(new int[]{a + l / 2 - groesse / 2, a + l / 2});   // mittig zueinander
		}
		for (int[] z : ziele) {
			int d = Math.abs(z[0] - pos);
			if (d < abstand) {
				abstand = d;
				beste = z[0];
				linie = z[1];
			}
		}
		return new int[]{beste, linie};
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (listeOffen) {
			listeScroll -= (float) sy;
			return true;
		}
		HudModul m = oben(mx, my);
		if (m != null && sy != 0) {
			m.pos().groesse = Math.max(0.5f, Math.min(2.5f, Math.round((m.skala() + (sy > 0 ? 0.05f : -0.05f)) * 20) / 20f));
			zeigeGroesse(m);
			BambusClient.config.speichern();
			return true;
		}
		return super.mouseScrolled(mx, my, sx, sy);
	}

	private void zeigeGroesse(HudModul m) {
		groesseZeigen = m;
		groesseZeigenBis = System.currentTimeMillis() + 900;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		if (kandidat != null) {   // nur geklickt: ein/aus
			HudModul m = kandidat;
			kandidat = null;
			if (zeileBei(e.x(), e.y()) == m) umschalten(m);
			return true;
		}
		if (gezogen != null || groesseAendern != null) {
			if (groesseAendern != null) zeigeGroesse(groesseAendern);
			gezogen = null;
			groesseAendern = null;
			linieX = -1;
			linieY = -1;
			BambusClient.config.speichern();
			return true;
		}
		return super.mouseReleased(e);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (listeOffen) {
			if (e.key() == InputConstants.KEY_ESCAPE) {
				liste(false);
				return true;
			}
			return super.keyPressed(e);   // Tippen geht ins Suchfeld
		}
		if (e.key() == InputConstants.KEY_DELETE && markiert != null && gezogen == null && groesseAendern == null) {
			ausblenden(markiert);
			return true;
		}
		if (e.key() == InputConstants.KEY_Z && (e.modifiers() & (2 | 8)) != 0) {   // Strg+Z (Mac: Cmd+Z)
			zurueckholen();
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public void onClose() {
		BambusClient.config.speichern();
		minecraft.setScreen(eltern);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
