package de.bambus.client.screen;

import de.bambus.client.BambusClient;
import de.bambus.client.Farben;
import de.bambus.client.Schriften;
import de.bambus.client.Sprache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Bausteine für die Bambus-Oberfläche (Pause-Menü, Hauptmenü, HUD-Leiste).
 *
 * <p>Alle Formen werden in echten Bildschirmpixeln gezeichnet und an den Rundungen kantengeglättet –
 * dadurch sehen Ecken bei jeder GUI-Größe sauber aus. Jeder Baustein richtet sich nach dem
 * {@link MenüStil}: Bambus (Neon, Pixelschrift), Clean (Glas, weich gerundet, Poppins),
 * Kompakt (schwarz, kantig, Montserrat).</p>
 *
 * <p>{@link #deck} blendet alles, was gerade gezeichnet wird, gemeinsam ein oder aus (für Animationen).</p>
 */
public final class Ui {

	private Ui() {}

	/** Deckkraft für alles, was gerade gezeichnet wird (0 … 1). */
	public static float deck = 1f;

	// ================================================================== Stil

	/** Eckenradius großer Flächen in GUI-Pixeln. */
	public static float radius() {
		return MenüStil.clean() ? 7f : MenüStil.kompakt() ? 0f : 3f;
	}

	/** Eckenradius kleiner Elemente (Knöpfe in Leisten, Felder). */
	public static float radiusKlein() {
		return MenüStil.clean() ? 5f : MenüStil.kompakt() ? 0f : 2f;
	}

	/** Schrift des Stils (Index in {@link Schriften#NAMEN}). */
	public static int schrift() {
		return MenüStil.clean() ? 1 : MenüStil.kompakt() ? 2 : 0;
	}

	/** Akzentfarbe für Hervorhebungen und den Hauptknopf. */
	public static int akzent() {
		return MenüStil.clean() ? Farben.NEON_CYAN : Farben.NEON;
	}

	/** Textfarbe auf dem Akzent (der Hauptknopf). */
	public static int aufAkzent() {
		return helligkeit(akzent()) > 0.6f ? 0xFF0B0F14 : 0xFFFFFFFF;
	}

	public static int text() {
		return MenüStil.bambus() ? 0xFFE8F1FA : 0xFFF4F6F8;
	}

	public static int leise() {
		return MenüStil.bambus() ? 0xFF8A9BB0 : MenüStil.clean() ? 0xFFA9B0BA : 0xFF8B8F96;
	}

	public static int sehrLeise() {
		return MenüStil.bambus() ? 0xFF4F6075 : 0xFF666B73;
	}

	/** Fläche einer Karte (hover 0 … 1). */
	public static int karte(float hover) {
		if (MenüStil.clean()) return Anim.mische(0x8C1A1D22, 0xA82A2E35, hover);
		if (MenüStil.kompakt()) return Anim.mische(0xCC0E0F12, 0xDB181A1E, hover);
		return Anim.mische(0xB30A111A, 0xC9101B29, hover);
	}

	/** Rand einer Karte (hover 0 … 1). */
	public static int rand(float hover) {
		if (MenüStil.clean()) return Anim.mische(0x24FFFFFF, 0x40FFFFFF, hover);
		if (MenüStil.kompakt()) return Anim.mische(0xFF24262B, 0xFF34373D, hover);
		return Anim.mische(0xFF1B2939, Farben.alpha(Farben.NEON, 200), hover);
	}

	public static final int ROT = 0xFFFF5A6E;

	// ================================================================== Grundformen

	private static int skala() {
		return Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
	}

	/** Gefülltes Rechteck mit runden, kantengeglätteten Ecken. */
	public static void rund(GuiGraphics g, float x, float y, float b, float h, float r, int farbe) {
		form(g, x, y, b, h, r, FUELLEN, 0, farbe);
	}

	/** Rand (dicke in GUI-Pixeln, auch Bruchteile) mit runden Ecken. */
	public static void rundRand(GuiGraphics g, float x, float y, float b, float h, float r, float dicke, int farbe) {
		form(g, x, y, b, h, r, RAND, dicke, farbe);
	}

	/** Weicher Schatten um ein Rechteck (weite in GUI-Pixeln). */
	public static void schatten(GuiGraphics g, float x, float y, float b, float h, float r, float weite, int farbe) {
		form(g, x - weite, y - weite, b + 2 * weite, h + 2 * weite, Math.max(r + weite, 2 * weite), SCHATTEN, weite, farbe);
	}

	/** Gefüllter Kreis. */
	public static void kreis(GuiGraphics g, float mx, float my, float radius, int farbe) {
		rund(g, mx - radius, my - radius, 2 * radius, 2 * radius, radius, farbe);
	}

	private static final int FUELLEN = 0, RAND = 1, SCHATTEN = 2;

	/**
	 * Fertig berechnete Rundung als kleine Textur (2R+1)²: vier Viertelkreise, dazwischen je eine Pixelreihe
	 * für die geraden Kanten. Weiß, die Deckung steckt im Alpha – eingefärbt wird beim Zeichnen.
	 * So kostet jede Form nur neun Zeichenaufrufe statt Tausender Einzelpixel-Rechtecke.
	 */
	private record Muster(Identifier id, int groesse, int innen) {}

	private static final Map<Long, Muster> MUSTER = new HashMap<>();
	private static int musterNr;

	private static void form(GuiGraphics g, float x, float y, float b, float h, float r, int art, float wert, int farbe) {
		int a0 = Math.round((farbe >>> 24) * Math.max(0, Math.min(1, deck)));
		if (a0 <= 2 || b <= 0 || h <= 0) return;
		int s = skala();
		int X = Math.round(x * s), Y = Math.round(y * s);
		int B = Math.round((x + b) * s) - X, H = Math.round((y + h) * s) - Y;
		if (B <= 0 || H <= 0) return;
		int R = Math.max(0, Math.min(Math.round(r * s), Math.min(B, H) / 2));
		int W = Math.max(1, Math.round(wert * s));
		int rgb = farbe & 0xFFFFFF;
		int c = (a0 << 24) | rgb;

		g.pose().pushMatrix();
		g.pose().scale(1f / s, 1f / s);
		if (R == 0) {
			if (art == RAND) {
				g.fill(X, Y, X + B, Y + W, c);
				g.fill(X, Y + H - W, X + B, Y + H, c);
				g.fill(X, Y + W, X + W, Y + H - W, c);
				g.fill(X + B - W, Y + W, X + B, Y + H - W, c);
			} else {
				g.fill(X, Y, X + B, Y + H, c);
			}
			g.pose().popMatrix();
			return;
		}
		Muster m = muster(R, art, art == FUELLEN ? 1 : W);
		Identifier id = m.id();
		int n = m.groesse();
		int mb = B - 2 * R, mh = H - 2 * R;
		var p = RenderPipelines.GUI_TEXTURED;
		// Ecken
		g.blit(p, id, X, Y, 0f, 0f, R, R, R, R, n, n, c);
		g.blit(p, id, X + B - R, Y, R + 1, 0f, R, R, R, R, n, n, c);
		g.blit(p, id, X, Y + H - R, 0f, R + 1, R, R, R, R, n, n, c);
		g.blit(p, id, X + B - R, Y + H - R, R + 1, R + 1, R, R, R, R, n, n, c);
		// gerade Kanten: die mittlere Pixelreihe gestreckt
		if (mb > 0) {
			g.blit(p, id, X + R, Y, R, 0f, mb, R, 1, R, n, n, c);
			g.blit(p, id, X + R, Y + H - R, R, R + 1, mb, R, 1, R, n, n, c);
		}
		if (mh > 0) {
			g.blit(p, id, X, Y + R, 0f, R, R, mh, R, 1, n, n, c);
			g.blit(p, id, X + B - R, Y + R, R + 1, R, R, mh, R, 1, n, n, c);
		}
		if (m.innen() > 0 && mb > 0 && mh > 0) {
			g.fill(X + R, Y + R, X + B - R, Y + H - R, ((a0 * m.innen() / 255) << 24) | rgb);
		}
		g.pose().popMatrix();
	}

	/** Deckung eines Pixels, dessen Mitte u Pixel innerhalb der Außenkante liegt. */
	private static float deckung(float u, int art, int w) {
		return switch (art) {
			case RAND -> klemme(u + 0.5f) - klemme(u - w + 0.5f);
			case SCHATTEN -> {
				float t = klemme(u / (2f * w));
				yield t * t * (3 - 2 * t);
			}
			default -> klemme(u + 0.5f);
		};
	}

	private static float klemme(float v) {
		return v < 0 ? 0 : v > 1 ? 1 : v;
	}

	private static Muster muster(int R, int art, int w) {
		long schluessel = ((long) R << 32) | ((long) art << 24) | w;
		Muster m = MUSTER.get(schluessel);
		if (m != null) return m;
		var texturen = Minecraft.getInstance().getTextureManager();
		if (MUSTER.size() > 256) {   // sehr viele Größen (z. B. GUI-Größe oft gewechselt): aufräumen
			for (Muster alt : MUSTER.values()) texturen.release(alt.id());
			MUSTER.clear();
		}
		int n = 2 * R + 1;
		com.mojang.blaze3d.platform.NativeImage bild = new com.mojang.blaze3d.platform.NativeImage(n, n, true);
		for (int j = 0; j < n; j++) {
			int qj = j <= R ? j : n - 1 - j;   // in den oberen linken Viertelkreis spiegeln
			for (int i = 0; i < n; i++) {
				int qi = i <= R ? i : n - 1 - i;
				float d;
				if (qi < R && qj < R) {
					float dx = R - qi - 0.5f, dy = R - qj - 0.5f;
					d = deckung(R - (float) Math.sqrt(dx * dx + dy * dy), art, w);
				} else if (qi < R) {
					d = deckung(qi + 0.5f, art, w);
				} else if (qj < R) {
					d = deckung(qj + 0.5f, art, w);
				} else {
					d = deckung(R + 0.5f, art, w);
				}
				bild.setPixel(i, j, (Math.round(d * 255) << 24) | 0xFFFFFF);
			}
		}
		Identifier id = Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "ui/form_" + (musterNr++));
		texturen.register(id, new net.minecraft.client.renderer.texture.DynamicTexture(() -> "bambus form", bild));
		m = new Muster(id, n, Math.round(deckung(R + 0.5f, art, w) * 255));
		MUSTER.put(schluessel, m);
		return m;
	}

	// ================================================================== Symbole

	private static final Map<String, Identifier> SYMBOLE = new HashMap<>();

	/** Glattes Symbol aus assets/bambus/textures/gui/icon (64 × 64, weiß, wird eingefärbt). */
	public static void icon(GuiGraphics g, String name, float x, float y, float groesse, int farbe) {
		int a = Math.round((farbe >>> 24) * Math.max(0, Math.min(1, deck)));
		if (a <= 2) return;
		Identifier id = SYMBOLE.computeIfAbsent(name,
				n -> Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "textures/gui/icon/" + n + ".png"));
		int s = skala();
		int X = Math.round(x * s), Y = Math.round(y * s), G = Math.max(1, Math.round(groesse * s));
		g.pose().pushMatrix();
		g.pose().scale(1f / s, 1f / s);
		g.blit(RenderPipelines.GUI_TEXTURED, id, X, Y, 0f, 0f, G, G, 64, 64, 64, 64, (a << 24) | (farbe & 0xFFFFFF));
		g.pose().popMatrix();
	}

	// ================================================================== Text

	/** Text in der Schrift des Stils. */
	public static Component komponente(String text) {
		return Schriften.text(text, schrift(), false);
	}

	public static int breite(Font font, String text, float groesse) {
		return Math.round(font.width(komponente(text)) * groesse);
	}

	public static void text(GuiGraphics g, Font font, String text, float x, float y, float groesse, int farbe) {
		int a = Math.round((farbe >>> 24) * Math.max(0, Math.min(1, deck)));
		if (a <= 4) return;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(groesse, groesse);
		g.drawString(font, komponente(text), 0, 0, (a << 24) | (farbe & 0xFFFFFF), false);
		g.pose().popMatrix();
	}

	public static void textMitte(GuiGraphics g, Font font, String text, float mx, float y, float groesse, int farbe) {
		text(g, font, text, mx - breite(font, text, groesse) / 2f, y, groesse, farbe);
	}

	/** Kürzt Text mit „…“, bis er in die Breite passt. */
	public static String kuerzen(Font font, String text, float groesse, int max) {
		if (breite(font, text, groesse) <= max) return text;
		String t = text;
		while (t.length() > 1 && breite(font, t + "…", groesse) > max) t = t.substring(0, t.length() - 1);
		return t + "…";
	}

	/** Beschriftung im Stil: Kompakt schreibt groß. */
	public static String label(String text) {
		String t = Sprache.t(text);
		return MenüStil.kompakt() ? t.toUpperCase(java.util.Locale.ROOT) : t;
	}

	// ================================================================== Bausteine

	/** Karte: Fläche, Rand und je nach Stil Schatten oder Neon-Leuchten. */
	public static void karte(GuiGraphics g, float x, float y, float b, float h, float hover) {
		float r = radius();
		if (MenüStil.clean()) {
			schatten(g, x, y + 2, b, h, r, 10, 0x70000000);
			rund(g, x, y, b, h, r, karte(hover));
			rundRand(g, x, y, b, h, r, 1f / skala(), rand(hover));
			return;
		}
		if (MenüStil.kompakt()) {
			rund(g, x, y, b, h, 0, karte(hover));
			rundRand(g, x, y, b, h, 0, 1, rand(hover));
			if (hover > 0.01f) rund(g, x, y, 2, h, 0, Farben.alpha(akzent(), Math.round(255 * hover)));
			return;
		}
		if (hover > 0.01f) schatten(g, x, y, b, h, r, 6, Farben.alpha(Farben.NEON, Math.round(60 * hover)));
		rund(g, x, y, b, h, r, karte(hover));
		rundRand(g, x, y, b, h, r, 1, rand(hover));
	}

	// ================================================================== HUD (neues Design)

	/**
	 * Kasten für HUD-Anzeigen im neuen Design: dieselbe Fläche und derselbe feine Rand wie eine Karte im Menü
	 * (folgt dem Menü-Stil), links ein kleiner Akzentstrich. Der Text sitzt ab x + 6.
	 */
	public static void hudKarte(GuiGraphics g, float x, float y, float b, float h) {
		float r = Math.min(radius(), h / 2f);
		rund(g, x, y, b, h, r, karte(0));
		rundRand(g, x, y, b, h, r, 1f / skala(), rand(0));
		if (h < 9) return;
		float sh = h - 6;
		if (BambusClient.config.verlauf) {   // oben Neon, unten Cyan
			rund(g, x + 2f, y + 3, 1.5f, sh, 0.75f, Farben.NEON);
			rund(g, x + 2f, y + 3 + sh / 2f, 1.5f, sh / 2f, 0.75f, Farben.NEON_CYAN);
		} else {
			rund(g, x + 2f, y + 3, 1.5f, sh, 0.75f, Farben.NEON);
		}
	}

	/** Eine Taste im HUD (Tastenanzeige): gedrückt grün gefüllt, sonst Karte oder gar nichts (ohne Hintergrund). */
	public static void hudTaste(GuiGraphics g, float x, float y, float b, float h, boolean gedrueckt, boolean hintergrund) {
		float r = Math.min(Math.max(radiusKlein(), 0f), h / 2f);
		if (gedrueckt) {
			rund(g, x, y, b, h, r, Farben.GRUEN_GEDRUECKT);
		} else if (hintergrund) {
			rund(g, x, y, b, h, r, karte(0));
			rundRand(g, x, y, b, h, r, 1f / skala(), rand(0));
		}
	}

	/** Arten von Knöpfen. */
	public enum Art { HAUPT, NORMAL, GEFAHR, LEISE }

	/**
	 * Knopf mit Symbol (darf null sein) und Text. hover/druck 0 … 1 (weich animiert vom Aufrufer).
	 * Der Text sitzt links neben dem Symbol, bei HAUPT mittig.
	 */
	public static void knopf(GuiGraphics g, Font font, float x, float y, float b, float h, String text, String symbol,
							 Art art, float hover, float druck) {
		float r = radiusKlein();
		// beim Drücken leicht einsinken
		float ein = druck * 1.2f;
		x += ein / 2;
		y += ein / 2;
		b -= ein;
		h -= ein;
		int fl, rd, tx;
		switch (art) {
			case HAUPT -> {   // Glas mit Schimmer in der Akzentfarbe, weiße Schrift
				int ak = akzent();
				fl = Farben.alpha(ak, Math.round(66 + 50 * hover));
				rd = mische(ak, 0xFFFFFFFF, 0.12f + 0.3f * hover);
				tx = 0xFFFFFFFF;
				schatten(g, x, y + 3 * (1 - druck), b, h, r, 7, Farben.alpha(0xFF000000, Math.round((70 + 30 * hover) * (1 - druck))));
			}
			case GEFAHR -> {
				fl = Anim.mische(MenüStil.kompakt() ? 0xF2140A0C : 0x26FF5A6E, Farben.alpha(ROT, 220), hover);
				rd = Farben.alpha(ROT, Math.round(110 + 100 * (1 - hover)));
				tx = Anim.mische(ROT, 0xFFFFFFFF, hover);
			}
			case LEISE -> {
				fl = Farben.alpha(0xFFFFFFFF, Math.round(22 * hover));
				rd = 0;
				tx = Anim.mische(leise(), text(), hover);
			}
			default -> {
				fl = karte(hover);
				rd = rand(hover);
				tx = text();
				if (MenüStil.clean()) schatten(g, x, y + 1, b, h, r, 6, 0x40000000);
			}
		}
		rund(g, x, y, b, h, r, fl);
		if (art == Art.HAUPT) {   // heller Schimmer oben, nach unten auslaufend
			int a = Math.round((0x28 + 0x0C * hover) * Math.max(0, Math.min(1, deck)));
			g.fillGradient(Math.round(x + r), Math.round(y + 1), Math.round(x + b - r), Math.round(y + h * 0.7f), a << 24 | 0xFFFFFF, 0x00FFFFFF);
		}
		if (rd != 0) rundRand(g, x, y, b, h, r, art == Art.HAUPT ? 1 : MenüStil.clean() ? 1f / skala() : 1, rd);
		if (art == Art.NORMAL && MenüStil.kompakt() && hover > 0.01f) {
			rund(g, x, y, 2, h, 0, Farben.alpha(akzent(), Math.round(255 * hover)));
		}

		String t = label(text);
		float gr = h >= 26 ? 1f : 0.85f;
		int th = Math.round(8 * gr);
		float is = Math.min(h - 8, 12);
		boolean mitSymbol = symbol != null;
		int tb = breite(font, t, gr);
		if (art == Art.HAUPT) {
			float gesamt = tb + (mitSymbol ? is + 6 : 0);
			float sx = x + (b - gesamt) / 2;
			if (mitSymbol) icon(g, symbol, sx, y + (h - is) / 2, is, tx);
			text(g, font, t, sx + (mitSymbol ? is + 6 : 0), y + (h - th) / 2f + 0.5f, gr, tx);
		} else {
			float sx = x + 10 + hover * 2;   // gleitet beim Drüberfahren ein Stück nach rechts
			if (mitSymbol) {
				icon(g, symbol, sx, y + (h - is) / 2, is, Anim.mische(leise(), art == Art.GEFAHR ? tx : akzentText(), hover));
				sx += is + 8;
			}
			if (!t.isEmpty()) text(g, font, kuerzen(font, t, gr, Math.round(x + b - sx - 6)), sx, y + (h - th) / 2f + 0.5f, gr, tx);
		}
	}

	/** Großes Fenster in der Mitte des Bildschirms. */
	public static void fenster(GuiGraphics g, float x, float y, float b, float h) {
		schatten(g, x, y + 4, b, h, radius(), 16, 0x99000000);
		rund(g, x, y, b, h, radius(), MenüStil.clean() ? 0xEB1C1F24 : MenüStil.kompakt() ? 0xF50E0F12 : 0xEB0B1520);
		rundRand(g, x, y, b, h, radius(), 1, rand(0.3f));
	}

	/** Kleiner Knopf mit mittigem Text (symbol darf null sein), der auch „an“ sein kann. */
	public static void chip(GuiGraphics g, Font font, Ziele ziele, int mx, int my, float x, float y, float b, float h,
							String text, String symbol, boolean an, String schluessel, Runnable aktion) {
		float hv = weich(schluessel, mx >= x && my >= y && mx < x + b && my < y + h);
		float r = Math.min(radiusKlein(), h / 2f);
		rund(g, x, y, b, h, r, an ? Farben.alpha(akzent(), Math.round(52 + 30 * hv)) : karte(hv));
		rundRand(g, x, y, b, h, r, MenüStil.clean() ? 1f / skala() : 1, an ? Farben.alpha(akzent(), 200) : rand(hv));
		int farbe = an ? text() : Anim.mische(leise(), text(), hv);
		float is = symbol == null ? 0 : Math.min(h - 6, 9), luecke = symbol == null || text.isEmpty() ? 0 : 4;
		float gr = 0.75f;
		String t = text.isEmpty() ? "" : kuerzen(font, label(text), gr, Math.round(b - is - luecke - 4));
		float sx = x + (b - is - luecke - breite(font, t, gr)) / 2f;
		if (symbol != null) icon(g, symbol, sx, y + (h - is) / 2f, is, an ? akzentText() : farbe);
		if (!t.isEmpty()) text(g, font, t, sx + is + luecke, y + (h - 6) / 2f, gr, farbe);
		ziele.add(schluessel, x, y, b, h, aktion);
	}

	/** Breite eines Chips mit diesem Text. */
	public static int chipBreite(Font font, String text, boolean mitSymbol) {
		return breite(font, label(text), 0.75f) + (mitSymbol ? 13 : 0) + 14;
	}

	/** Rahmen um ein (randloses) Eingabefeld, das passend hineingesetzt wird. */
	public static void feld(GuiGraphics g, net.minecraft.client.gui.components.EditBox feld, float x, float y, float b, float h, String symbol) {
		boolean fokus = feld.isFocused();
		rund(g, x, y, b, h, radiusKlein(), karte(fokus ? 1 : 0));
		rundRand(g, x, y, b, h, radiusKlein(), 1, fokus ? Farben.alpha(akzent(), 200) : rand(0));
		float links = symbol == null ? 7 : 20;
		if (symbol != null) icon(g, symbol, x + 6, y + (h - 9) / 2f, 9, leise());
		feld.setX(Math.round(x + links));
		feld.setY(Math.round(y + (h - 8) / 2f));
		feld.setWidth(Math.round(b - links - 6));
	}

	/** Akzent als Textfarbe (Clean: weiß, damit es ruhig bleibt). */
	public static int akzentText() {
		return MenüStil.clean() ? 0xFFFFFFFF : akzent();
	}

	/** Dünner Fortschrittsbalken. */
	public static void balken(GuiGraphics g, float x, float y, float b, float h, float anteil, int farbe) {
		rund(g, x, y, b, h, h / 2, 0x33FFFFFF);
		anteil = Math.max(0, Math.min(1, anteil));
		if (anteil > 0) rund(g, x, y, Math.max(h, b * anteil), h, h / 2, farbe);
	}

	// ================================================================== Spielerkopf

	private static Supplier<PlayerSkin> eigenerSkin;

	/** Kopf des eigenen Spielers (im Spiel der echte Skin, im Menü über den Skin-Dienst). */
	public static void kopf(GuiGraphics g, int x, int y, int groesse) {
		Minecraft mc = Minecraft.getInstance();
		PlayerSkin skin;
		if (mc.player != null) {
			skin = mc.player.getSkin();
		} else {
			if (eigenerSkin == null) eigenerSkin = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
			skin = eigenerSkin.get();
		}
		if (MenüStil.clean()) {
			// runder Rahmen um den Kopf: der Kopf selbst bleibt eckig (Pixel-Art), die Fassung ist weich
			rund(g, x - 2, y - 2, groesse + 4, groesse + 4, 4, 0x33FFFFFF);
		}
		PlayerFaceRenderer.draw(g, skin, x, y, groesse);
	}

	// ================================================================== Hilfen

	private static float helligkeit(int c) {
		return (0.299f * ((c >> 16) & 255) + 0.587f * ((c >> 8) & 255) + 0.114f * (c & 255)) / 255f;
	}

	public static int mische(int a, int b, float t) {
		return Anim.mische(a, b, t);
	}

	/** Weich animierter Wert (0 … 1) für Hover und Ähnliches. */
	public static float weich(String schluessel, boolean an) {
		if (!BambusClient.config.menueAnimation) return an ? 1f : 0f;
		return Anim.zu(schluessel, an ? 1f : 0f, Anim.HOVER * 0.7f);
	}

	/** Einblenden mit Verzögerung: 0 … 1 (weich abgebremst). t und verzoegerung in Sekunden. */
	public static float rein(float t, float verzoegerung, float dauer) {
		if (!BambusClient.config.menueAnimation) return 1f;
		return Anim.aus((t - verzoegerung) / dauer);
	}


	// ================================================================== Tab-Leiste

	/** Breite der Tab-Leiste (für das Layout). */
	public static int tabBreite(Font font, String[][] tabs, boolean nurSymbole) {
		int gesamt = 6;
		for (int i = 0; i < tabs.length; i++) gesamt += tabB(font, tabs[i][0], nurSymbole) + (i > 0 ? 2 : 0);
		return gesamt;
	}

	private static int tabB(Font font, String text, boolean nurSymbole) {
		return nurSymbole ? 30 : 10 + 10 + 5 + breite(font, label(text), 0.85f) + 10;
	}

	/**
	 * Leiste mit Bereichen ({Text, Symbol}): der aktive ist unterstrichen, eine weiche Markierung gleitet
	 * zum Bereich unter der Maus. Klick auf einen anderen Bereich führt dessen Aktion aus.
	 */
	public static void tabLeiste(GuiGraphics g, Font font, Ziele ziele, int mx, int my, float x0, float y0,
								 String[][] tabs, int aktiv, Runnable[] aktionen, String anim, boolean nurSymbole) {
		int h = 22, innen = 3, abst = 2, pad = 10, is = 10;
		float gesamt = tabBreite(font, tabs, nurSymbole);
		karte(g, x0, y0, gesamt, h, 0);
		float x = x0 + innen;
		int ziel = aktiv;
		float[] tx = new float[tabs.length];
		int[] b = new int[tabs.length];
		for (int i = 0; i < tabs.length; i++) {
			tx[i] = x;
			b[i] = tabB(font, tabs[i][0], nurSymbole);
			if (mx >= x && my >= y0 && mx < x + b[i] && my < y0 + h) ziel = i;
			x += b[i] + abst;
		}
		float mPos = Anim.zu(anim + ":x", tx[ziel], Anim.GLEITEN * 0.8f);
		float mB = Anim.zu(anim + ":b", b[ziel], Anim.GLEITEN * 0.8f);
		int markierung = MenüStil.clean() ? 0x26FFFFFF : MenüStil.kompakt() ? 0xFF1C1E22 : Farben.alpha(akzent(), 40);
		rund(g, mPos, y0 + innen, mB, h - 2 * innen, radiusKlein() - 1, markierung);
		rund(g, tx[aktiv] + pad, y0 + h - innen - 2, b[aktiv] - 2 * pad, 1.5f, 0.75f, akzent());
		for (int i = 0; i < tabs.length; i++) {
			boolean an = i == aktiv;
			float hv = weich(anim + ":" + i, i == ziel);
			int farbe = an ? text() : Anim.mische(leise(), text(), hv);
			float ix = nurSymbole ? tx[i] + (b[i] - is) / 2f : tx[i] + pad;
			icon(g, tabs[i][1], ix, y0 + (h - is) / 2f, is, an ? akzentText() : farbe);
			if (!nurSymbole) text(g, font, label(tabs[i][0]), ix + is + 5, y0 + (h - 7) / 2f, 0.85f, farbe);
			int fi = i;
			if (!an && aktionen[i] != null) ziele.add(anim + i, tx[i], y0, b[i], h, aktionen[fi]);
		}
	}

	/** Quadratischer Symbol-Knopf (z. B. Einstellungen, Beenden). */
	public static void symbolKnopf(GuiGraphics g, Ziele ziele, int mx, int my, float x, float y, float groesse, String symbol,
								   int farbeHover, String schluessel, Runnable aktion) {
		boolean ueber = mx >= x && my >= y && mx < x + groesse && my < y + groesse;
		float hv = weich(schluessel, ueber);
		karte(g, x, y, groesse, groesse, hv);
		float is = groesse * 0.46f;
		icon(g, symbol, x + (groesse - is) / 2, y + (groesse - is) / 2, is, Anim.mische(leise(), farbeHover, hv));
		ziele.add(schluessel, x, y, groesse, groesse, aktion);
	}

	// ================================================================== Klickflächen

	/** Klickbare Flächen eines Bildes: werden beim Zeichnen gesammelt, der Klick sucht die oberste. */
	public static final class Ziele {
		private record Ziel(String schluessel, float x, float y, float b, float h, Runnable aktion) {}

		private final java.util.List<Ziel> liste = new java.util.ArrayList<>();
		private final Map<String, Long> gedrueckt = new HashMap<>();

		public void leeren() {
			liste.clear();
		}

		public void add(String schluessel, float x, float y, float b, float h, Runnable aktion) {
			liste.add(new Ziel(schluessel, x, y, b, h, aktion));
		}

		/** Führt die oberste getroffene Aktion aus (mit Klick-Ton). */
		public boolean klick(double mx, double my) {
			for (int i = liste.size() - 1; i >= 0; i--) {
				Ziel z = liste.get(i);
				if (mx >= z.x() && my >= z.y() && mx < z.x() + z.b() && my < z.y() + z.h()) {
					gedrueckt.put(z.schluessel(), System.currentTimeMillis());
					Minecraft.getInstance().getSoundManager().play(
							net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0f));
					z.aktion().run();
					return true;
				}
			}
			return false;
		}

		/** 1 direkt nach dem Klick, fällt in 160 ms auf 0. */
		public float druck(String schluessel) {
			Long t = gedrueckt.get(schluessel);
			if (t == null) return 0;
			float k = 1 - (System.currentTimeMillis() - t) / 160f;
			return k <= 0 ? 0 : k;
		}
	}
}
