package de.bambus.client.screen;

import de.bambus.client.Sprache;

import com.mojang.blaze3d.platform.InputConstants;
import de.bambus.client.Farben;
import de.bambus.helfer.HelferWissen;
import de.bambus.helfer.Rezepte;
import de.bambus.helfer.WikiSuche;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Bambus-Helfer im Spiel: derselbe Hilfe-Chat wie im Launcher (gemeinsames {@link HelferWissen}). Antwortet offline;
 * nur was er nicht kennt, schlägt er über {@link WikiSuche} im Minecraft Wiki nach.
 * Erreichbar über Rechts-Shift → HELFER, abschaltbar unter Mod-Menü → MEHR → EXTRAS.
 */
public class HelferScreen extends Screen {

	private record Nachricht(String text, boolean vonHelfer, HelferWissen.Eintrag eintrag, boolean en) {

		HelferWissen.Tabelle tabelle() {
			return eintrag == null ? null : eintrag.tabelle(en);
		}
	}

	private record Knopf(String text, Runnable aktion) {}

	private record Bereich(int x, int y, int b, int h, Runnable aktion) {}

	/** Gegenstand zu einer Minecraft-Id aus den Helfer-Rezepten (Gruppen wie „#planks“ → Beispiel). */
	private static Item ding(String id) {
		if (id == null || id.isEmpty()) return null;
		Item i = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(Rezepte.anzeige(id)));
		return i == Items.AIR ? null : i;
	}

	private static final int FELD = 18;          // Rezept-Feld
	private static final int PAD = 6;            // Innenabstand der Sprechblasen
	private static final int ZEILE = 10;
	private static final int REIHE = 13;         // Tabellenzeile
	private static final int KURZ = 10;          // so viele Zeilen zeigt eine zugeklappte Tabelle
	private static final float KLEIN = 0.8f;     // Schrift in Tabellen und Knöpfen

	/** Verlauf bleibt erhalten, solange das Spiel läuft. */
	private static final List<Nachricht> VERLAUF = new ArrayList<>();
	/** Aufgeklappte lange Tabellen. */
	private static final Set<Nachricht> OFFEN = Collections.newSetFromMap(new IdentityHashMap<>());

	private final Screen eltern;
	private final List<Bereich> bereiche = new ArrayList<>();
	private EditBox feld;
	private String wartendeFrage;
	private long antwortAb;
	private CompletableFuture<HelferWissen.Eintrag> wiki;
	private int scroll;
	private int inhaltHoehe;
	private boolean nachUnten = true;
	private final Map<Nachricht, List<FormattedCharSequence>> umbruch = new IdentityHashMap<>();
	private final Map<Nachricht, Integer> hoehen = new IdentityHashMap<>();
	private final Map<HelferWissen.Tabelle, int[]> spaltenBreiten = new IdentityHashMap<>();
	private int umbruchBreite = -1;

	// Layout (wird in render berechnet)
	private int px, py, pb, ph;
	private int cx, cy, cb, ch;

	public HelferScreen(Screen eltern) {
		super(Component.literal(Sprache.t("Bambus-Helfer")));
		this.eltern = eltern;
	}

	private boolean englisch() {
		return Sprache.englisch();
	}

	@Override
	protected void init() {
		feld = new EditBox(font, 0, 0, 200, 16, Component.literal(Sprache.t("Frage")));
		feld.setHint(Component.literal(Sprache.t(englisch() ? "Ask something …" : "Frag etwas …")));
		feld.setMaxLength(120);
		addRenderableWidget(feld);
		setInitialFocus(feld);
		if (VERLAUF.isEmpty()) {
			VERLAUF.add(new Nachricht(HelferWissen.begruessung(englisch()), true, null, englisch()));
		}
		nachUnten = true;
	}

	// =================================================================== Logik

	private void senden(String text) {
		text = text.trim();
		if (text.isEmpty() || wartendeFrage != null) {
			return;
		}
		feld.setValue("");
		VERLAUF.add(new Nachricht(text, false, null, englisch()));
		wartendeFrage = text;
		antwortAb = System.currentTimeMillis() + 380 + Math.min(500, text.length() * 8L);   // kurz „tippen“
		nachUnten = true;
	}

	@Override
	public void tick() {
		super.tick();
		if (wartendeFrage == null || System.currentTimeMillis() < antwortAb) {
			return;
		}
		boolean en = HelferWissen.englischGefragt(wartendeFrage, englisch());   // Antwort in der Sprache der Frage
		if (wiki != null) {
			if (wiki.isDone()) {
				HelferWissen.Eintrag e = wiki.join();
				wiki = null;
				fertig(new Nachricht(e.text(en), true, e, en));
			}
			return;
		}
		String rechnung = HelferWissen.netherRechner(wartendeFrage, en);
		HelferWissen.Eintrag e = rechnung != null ? null : HelferWissen.finde(wartendeFrage);
		if (rechnung != null || e != null) {
			fertig(new Nachricht(rechnung != null ? rechnung : e.text(en), true, e, en));
		} else {
			String frage = wartendeFrage;
			wiki = CompletableFuture.supplyAsync(() -> WikiSuche.antwort(frage, en));
		}
	}

	private void fertig(Nachricht n) {
		VERLAUF.add(n);
		wartendeFrage = null;
		nachUnten = true;
	}

	// =================================================================== Zeichnen

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		g.fill(0, 0, width, height, 0xC0020407);
		Neon.gitter(g, 0, 0, width, height, 24, Farben.alpha(Farben.NEON, 7));
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		bereiche.clear();
		MenüStil.anwenden();
		pb = Math.min(width - 20, 440);
		ph = Math.min(height - 20, 300);
		px = (width - pb) / 2;
		py = (height - ph) / 2;

		g.fill(px, py, px + pb, py + ph, Farben.PANEL);
		Neon.gitter(g, px, py, pb, ph, 16, Farben.alpha(Farben.NEON, 6));
		Neon.leuchtRahmen(g, px, py, pb, ph, Farben.NEON, 0.55f + 0.45f * Farben.puls());
		Neon.ecken(g, px - 5, py - 5, pb + 10, ph + 10, 12, Farben.NEON_CYAN);

		kopf(g, mx, my);
		int chipsUnten = vorschlaege(g, mx, my, py + 36);

		cx = px + 10;
		cy = chipsUnten + 6;
		cb = pb - 20;
		ch = py + ph - 32 - cy;
		verlauf(g, mx, my);

		// Eingabe
		int sb = 64;
		feld.setX(px + 10);
		feld.setY(py + ph - 24);
		feld.setWidth(pb - 20 - sb - 6);
		knopf(g, mx, my, englisch() ? "SEND" : "SENDEN", px + pb - 10 - sb, py + ph - 25, sb, 18, () -> senden(feld.getValue()));

		super.render(g, mx, my, delta);
	}

	private void kopf(GuiGraphics g, int mx, int my) {
		Neon.logo(g, px + 12, py + 8, 16);
		Neon.leuchtText(g, font, englisch() ? "BAMBUS HELPER" : "BAMBUS-HELFER", px + 30, py + 9, 1.25f, Farben.NEON);
		String unter = englisch() ? "exact values offline · the rest from the Minecraft Wiki" : "genaue Werte offline · der Rest aus dem Minecraft Wiki";
		Neon.text(g, font, unter, px + 30, py + 21, 0.6f, Farben.GRAU, false);

		int sx = px + pb - 20, sy = py + 8;
		boolean hover = Neon.ueber(mx, my, sx, sy, 12, 12);
		g.drawString(font, Sprache.t("✕"), sx + 2, sy + 2, hover ? Farben.ROT : Farben.GRAU, false);
		klick(sx, sy, 12, 12, this::onClose);
		g.fill(px + 8, py + 30, px + pb - 8, py + 31, Farben.LINIE);
	}

	/** Vorschlags-Chips; gibt die Unterkante zurück. */
	private int vorschlaege(GuiGraphics g, int mx, int my, int y) {
		String[] liste = englisch() ? HelferWissen.VORSCHLAEGE_EN : HelferWissen.VORSCHLAEGE_DE;
		int x = px + 10;
		for (String v : liste) {
			int b = (int) (font.width(Sprache.t(v)) * 0.75f) + 12;
			if (x + b > px + pb - 10) {
				break;   // eine Zeile reicht – der Rest passt nicht
			}
			boolean hover = Neon.ueber(mx, my, x, y, b, 13);
			g.fill(x, y, x + b, y + 13, hover ? Farben.alpha(Farben.NEON, 40) : Farben.KARTE);
			g.renderOutline(x, y, b, 13, hover ? Farben.NEON : Farben.LINIE);
			Neon.text(g, font, v, x + 6, y + 3, 0.75f, hover ? Farben.WEISS : Farben.GRAU, false);
			klick(x, y, b, 13, () -> senden(v));
			x += b + 4;
		}
		return y + 13;
	}

	private void verlauf(GuiGraphics g, int mx, int my) {
		int maxB = (int) (cb * 0.78f);
		if (maxB != umbruchBreite) {   // Maße nur neu berechnen, wenn sich die Breite ändert (nicht jedes Bild)
			umbruch.clear();
			hoehen.clear();
			spaltenBreiten.clear();
			umbruchBreite = maxB;
		}
		// erst messen: Die letzte Frage soll oben stehen, wenn die Antwort länger ist als das Fenster
		inhaltHoehe = 0;
		int frage = 0;
		for (Nachricht n : VERLAUF) {
			if (!n.vonHelfer()) {
				frage = inhaltHoehe;
			}
			inhaltHoehe += hoehe(n, maxB) + 6;
		}
		if (wartendeFrage != null) {
			inhaltHoehe += 22;
		}
		int maxScroll = Math.max(0, inhaltHoehe - ch);
		if (nachUnten) {
			scroll = frage;
			nachUnten = false;
		}
		scroll = Math.max(0, Math.min(scroll, maxScroll));

		g.enableScissor(cx, cy, cx + cb, cy + ch);
		int y = cy - scroll;
		for (Nachricht n : VERLAUF) {
			int h = hoehe(n, maxB);
			if (y + h > cy && y < cy + ch) {
				blase(g, n, maxB, y, h, mx, my);
			}
			y += h + 6;
		}
		if (wartendeFrage != null) {
			tippen(g, y);
		}
		g.disableScissor();

		if (maxScroll > 0) {
			int balkenH = Math.max(12, ch * ch / inhaltHoehe);
			int balkenY = cy + (ch - balkenH) * scroll / maxScroll;
			g.fill(px + pb - 5, cy, px + pb - 3, cy + ch, Farben.LINIE);
			g.fill(px + pb - 5, balkenY, px + pb - 3, balkenY + balkenH, Farben.NEON);
		}
	}

	/** Umgebrochene Zeilen je Nachricht. */
	private List<FormattedCharSequence> zeilen(Nachricht n, int maxB) {
		return umbruch.computeIfAbsent(n, m -> font.split(Component.literal(Sprache.t(m.text())), maxB - 2 * PAD));
	}

	private boolean hatRezept(Nachricht n) {
		return n.eintrag() != null && n.eintrag().rezept != null;
	}

	private int hoehe(Nachricht n, int maxB) {
		Integer fertig = hoehen.get(n);
		if (fertig == null) {
			hoehen.put(n, fertig = messen(n, maxB));
		}
		return fertig;
	}

	private int messen(Nachricht n, int maxB) {
		int h = zeilen(n, maxB).size() * ZEILE + 2 * PAD - 2;
		if (hatRezept(n)) {
			h += 3 * FELD + 8;
		}
		HelferWissen.Tabelle t = n.tabelle();
		if (t != null) {
			h += 5 + REIHE * (reihen(n, t).size() + 1) + fuss(t, inhaltBreite(n, maxB)).size() * 8;
		}
		List<Knopf> k = knoepfe(n);
		return k.isEmpty() ? h : h + 5 + 17 * knopfReihen(k, tabelleMax());
	}

	/** Breite des Inhalts einer Sprechblase; Tabellen dürfen breiter sein als Text. */
	private int inhaltBreite(Nachricht n, int maxB) {
		int b = hatRezept(n) ? 3 * FELD + 44 : 0;
		for (FormattedCharSequence s : zeilen(n, maxB)) {
			b = Math.max(b, font.width(Sprache.t(s)));
		}
		HelferWissen.Tabelle t = n.tabelle();
		if (t != null) {
			b = Math.max(b, summe(spalten(t)));
		}
		int reihe = 0;
		for (Knopf k : knoepfe(n)) {
			int kb = knopfBreite(k);
			reihe = reihe > 0 && reihe + kb > tabelleMax() ? kb : reihe + kb;
			b = Math.max(b, reihe);
			reihe += 4;
		}
		return b;
	}

	private int tabelleMax() {
		return cb - 8 - 2 * PAD;
	}

	private void blase(GuiGraphics g, Nachricht n, int maxB, int y, int h, int mx, int my) {
		int inhalt = inhaltBreite(n, maxB), b = inhalt + 2 * PAD;
		int x = n.vonHelfer() ? cx : cx + cb - 8 - b;

		if (n.vonHelfer()) {
			g.fill(x, y, x + b, y + h, Farben.KARTE);
			g.fill(x, y, x + 2, y + h, Farben.NEON);
			g.renderOutline(x, y, b, h, Farben.LINIE);
		} else {
			g.fill(x, y, x + b, y + h, Farben.alpha(Farben.NEON_CYAN, 40));
			g.renderOutline(x, y, b, h, Farben.alpha(Farben.NEON_CYAN, 140));
		}
		int ty = y + PAD;
		for (FormattedCharSequence s : zeilen(n, maxB)) {
			g.drawString(font, Sprache.t(s), x + PAD, ty, n.vonHelfer() ? 0xFFDCE6F0 : Farben.WEISS, false);
			ty += ZEILE;
		}
		if (hatRezept(n)) {
			rezept(g, n.eintrag(), x + PAD, ty + 4);
			ty += 3 * FELD + 8;
		}
		HelferWissen.Tabelle t = n.tabelle();
		if (t != null) {
			ty = tabelle(g, t, reihen(n, t), x + PAD, ty + 2, inhalt) + 1;
		}
		knopfReihe(g, mx, my, knoepfe(n), x + PAD, ty + 2, inhalt);
	}

	// ------------------------------------------------------------------- Tabellen

	private static List<HelferWissen.Zeile> reihen(Nachricht n, HelferWissen.Tabelle t) {
		return t.zeilen.size() <= KURZ + 3 || OFFEN.contains(n) ? t.zeilen : t.anfang(KURZ);
	}

	private int breite(String s) {
		return (int) Math.ceil(font.width(s) * KLEIN);
	}

	/** Breite jeder Spalte: Die Werte bekommen, was sie brauchen, der Name höchstens den Rest. */
	private int[] spalten(HelferWissen.Tabelle t) {
		int[] b = spaltenBreiten.get(t);
		if (b != null) {
			return b;
		}
		b = new int[t.kopf.length];
		for (int i = 0; i < b.length; i++) {
			b[i] = breite(t.kopf[i]) + 9;
		}
		for (HelferWissen.Zeile z : t.zeilen) {   // immer alle, damit beim Aufklappen nichts springt
			b[0] = Math.max(b[0], breite(z.name) + (z.werte == null ? 9 : 22));
			for (int i = 1; z.werte != null && i < b.length && i <= z.werte.length; i++) {
				b[i] = Math.max(b[i], breite(z.werte[i - 1]) + 9);
			}
		}
		b[0] = Math.min(Math.max(b[0], 90), Math.max(70, tabelleMax() - summe(b) + b[0]));
		spaltenBreiten.put(t, b);
		return b;
	}

	private static int summe(int[] b) {
		int s = 0;
		for (int i : b) {
			s += i;
		}
		return s;
	}

	private List<FormattedCharSequence> fuss(HelferWissen.Tabelle t, int breite) {
		return t.fuss.isEmpty() ? List.of() : font.split(Component.literal(t.fuss), (int) (breite / 0.7f));
	}

	/** Tabelle mit echten Gegenständen; gibt die Unterkante zurück. */
	private int tabelle(GuiGraphics g, HelferWissen.Tabelle t, List<HelferWissen.Zeile> reihen, int x, int y, int breite) {
		int[] sp = spalten(t);
		g.fill(x, y, x + breite, y + REIHE * (reihen.size() + 1), 0x40000000);
		g.fill(x, y, x + breite, y + REIHE, Farben.alpha(Farben.NEON, 34));
		klein(g, t.kopf[0], x + 4, y + 4, Farben.NEON);
		werte(g, t.kopf, 1, sp, x + breite, y + 4, Farben.NEON);
		boolean hell = false;
		for (HelferWissen.Zeile z : reihen) {
			y += REIHE;
			hell = z.werte != null && !hell;
			if (y + REIHE <= cy || y >= cy + ch) {
				continue;   // außerhalb des Fensters
			}
			if (z.werte == null) {
				g.fill(x, y, x + breite, y + REIHE, Farben.alpha(Farben.NEON_CYAN, 26));
				klein(g, z.name, x + 4, y + 4, Farben.NEON_CYAN);
				continue;
			}
			if (hell) {
				g.fill(x, y, x + breite, y + REIHE, 0x0AFFFFFF);
			}
			Item ding = ding(z.bild);
			if (ding != null) {
				g.pose().pushMatrix();
				g.pose().translate(x + 3, y + 0.5f);
				g.pose().scale(0.75f, 0.75f);
				de.bambus.client.Kompat.item(g, ding, 0, 0);
				g.pose().popMatrix();
			}
			int platz = (int) ((breite - summe(sp) + sp[0] - 20) / KLEIN);
			String name = font.width(z.name) <= platz ? z.name : font.plainSubstrByWidth(z.name, platz - font.width("…")) + "…";
			klein(g, name, x + 18, y + 4, 0xFFDCE6F0);
			werte(g, z.werte, 0, sp, x + breite, y + 4, Farben.WEISS);
		}
		y += REIHE + 2;
		for (FormattedCharSequence s : fuss(t, breite)) {
			g.pose().pushMatrix();
			g.pose().translate(x, y);
			g.pose().scale(0.7f, 0.7f);
			g.drawString(font, s, 0, 0, Farben.GRAU, false);
			g.pose().popMatrix();
			y += 8;
		}
		return y;
	}

	/** Werte rechtsbündig unter ihre Überschrift; {@code ab} = Stelle des ersten Werts. */
	private void werte(GuiGraphics g, String[] werte, int ab, int[] spalten, int rechts, int y, int farbe) {
		for (int i = spalten.length - 1; i >= 1; i--) {
			int k = i - 1 + ab;
			if (k < werte.length) {
				klein(g, werte[k], rechts - 4 - breite(werte[k]), y, farbe);
			}
			rechts -= spalten[i];
		}
	}

	private void klein(GuiGraphics g, String s, int x, int y, int farbe) {
		Neon.text(g, font, s, x, y, KLEIN, farbe, false);
	}

	// ------------------------------------------------------------------- Knöpfe unter der Antwort

	private List<Knopf> knoepfe(Nachricht n) {
		List<Knopf> k = new ArrayList<>();
		HelferWissen.Tabelle t = n.tabelle();
		if (t != null && t.zeilen.size() > KURZ + 3) {
			boolean offen = OFFEN.contains(n);
			String text = offen ? n.en() ? "Show less ▲" : "Weniger zeigen ▲" : n.en() ? "Show all " + t.zeilen.size() + " rows ▼" : "Alle " + t.zeilen.size() + " Zeilen zeigen ▼";
			k.add(new Knopf(text, () -> {
				if (!OFFEN.remove(n)) {
					OFFEN.add(n);
				}
				hoehen.remove(n);
			}));
		}
		if (n.eintrag() != null) {
			for (String[] a : n.eintrag().aktionen) {
				String text = n.en() ? a[1] : a[0];
				if (HelferWissen.FRAGE.equals(a[2])) {
					k.add(new Knopf(text + " →", () -> senden(text)));
				} else if (a[2].startsWith("https://")) {
					k.add(new Knopf(text + " →", () -> ConfirmLinkScreen.confirmLinkNow(this, URI.create(a[2]))));
				}   // Seiten des Launchers gibt es im Spiel nicht
			}
		}
		return k;
	}

	private int knopfBreite(Knopf k) {
		return breite(k.text()) + 12;
	}

	private int knopfReihen(List<Knopf> knoepfe, int max) {
		int reihen = 1, x = 0;
		for (Knopf k : knoepfe) {
			int b = knopfBreite(k);
			if (x > 0 && x + b > max) {
				x = 0;
				reihen++;
			}
			x += b + 4;
		}
		return reihen;
	}

	private void knopfReihe(GuiGraphics g, int mx, int my, List<Knopf> knoepfe, int x0, int y, int max) {
		int x = x0;
		for (Knopf k : knoepfe) {
			int b = knopfBreite(k);
			if (x > x0 && x + b > x0 + max) {
				x = x0;
				y += 17;
			}
			int oben = Math.max(y, cy), unten = Math.min(y + 14, cy + ch);   // nur der sichtbare Teil ist anklickbar
			boolean hover = unten > oben && Neon.ueber(mx, my, x, oben, b, unten - oben);
			g.fill(x, y, x + b, y + 14, Farben.alpha(Farben.NEON, hover ? 60 : 22));
			g.renderOutline(x, y, b, 14, Farben.alpha(Farben.NEON, hover ? 230 : 120));
			klein(g, k.text(), x + 6, y + 4, Farben.NEON);
			if (unten > oben) {
				klick(x, oben, b, unten - oben, k.aktion());
			}
			x += b + 4;
		}
	}

	/** 3×3-Raster mit echten Gegenständen, Pfeil und Ergebnis. */
	private void rezept(GuiGraphics g, HelferWissen.Eintrag e, int x, int y) {
		for (int i = 0; i < 9; i++) {
			int fx = x + (i % 3) * FELD, fy = y + (i / 3) * FELD;
			g.fill(fx, fy, fx + FELD - 1, fy + FELD - 1, 0xFF1C2633);
			g.renderOutline(fx, fy, FELD - 1, FELD - 1, 0xFF2C3A4C);
			Item ding = ding(e.rezept[i]);
			if (ding != null) {
				de.bambus.client.Kompat.item(g, ding, fx, fy);
			}
		}
		int mitte = y + 3 * FELD / 2;
		int gx = x + 3 * FELD + 6;
		g.drawString(font, Sprache.t("→"), gx, mitte - 4, Farben.NEON, false);
		int ex = gx + 14, ey = mitte - FELD / 2 - 1;
		g.fill(ex, ey, ex + FELD + 2, ey + FELD + 2, Farben.alpha(Farben.NEON, 30));
		g.renderOutline(ex, ey, FELD + 2, FELD + 2, Farben.NEON);
		Item ergebnis = ding(e.ergebnis);
		if (ergebnis != null) {
			de.bambus.client.Kompat.item(g, font, ergebnis, Math.max(1, Math.min(64, e.anzahl)), ex + 2, ey + 2);   // mit Anzahl
		}
	}

	/** „Helfer tippt …“ – drei hüpfende Punkte. */
	private void tippen(GuiGraphics g, int y) {
		g.fill(cx, y, cx + 34, y + 16, Farben.KARTE);
		g.fill(cx, y, cx + 2, y + 16, Farben.NEON);
		long t = System.currentTimeMillis() / 160;
		for (int i = 0; i < 3; i++) {
			int dy = (t + i) % 3 == 0 ? -2 : 0;
			g.fill(cx + 9 + i * 7, y + 7 + dy, cx + 12 + i * 7, y + 10 + dy, Farben.NEON);
		}
		if (wiki != null) {
			klein(g, englisch() ? "Looking it up in the Minecraft Wiki …" : "Ich schaue im Minecraft Wiki nach …", cx + 40, y + 5, Farben.GRAU);
		}
	}

	private void knopf(GuiGraphics g, int mx, int my, String text, int x, int y, int b, int h, Runnable aktion) {
		boolean hover = Neon.ueber(mx, my, x, y, b, h);
		g.fill(x, y, x + b, y + h, hover ? 0xFF7DFFB0 : Farben.NEON);
		if (hover) {
			Neon.leuchtRahmen(g, x, y, b, h, Farben.NEON, 1f);
		}
		g.drawString(font, Sprache.t(text), x + (b - font.width(Sprache.t(text))) / 2, y + (h - 8) / 2, Farben.SCHWARZ, false);
		klick(x, y, b, h, aktion);
	}

	// ============================================================ Eingabe

	private void klick(int x, int y, int b, int h, Runnable aktion) {
		bereiche.add(new Bereich(x, y, b, h, aktion));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doppelt) {
		if (e.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
			for (int i = bereiche.size() - 1; i >= 0; i--) {
				Bereich b = bereiche.get(i);
				if (Neon.ueber(e.x(), e.y(), b.x(), b.y(), b.b(), b.h())) {
					minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
					b.aktion().run();
					return true;
				}
			}
		}
		return super.mouseClicked(e, doppelt);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertikal) {
		if (Neon.ueber(mx, my, cx, cy, cb, ch)) {
			scroll -= (int) (vertikal * 18);
			return true;
		}
		return super.mouseScrolled(mx, my, horizontal, vertikal);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (e.key() == InputConstants.KEY_RETURN || e.key() == InputConstants.KEY_NUMPADENTER) {
			senden(feld.getValue());
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public void onClose() {
		minecraft.setScreen(eltern);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
