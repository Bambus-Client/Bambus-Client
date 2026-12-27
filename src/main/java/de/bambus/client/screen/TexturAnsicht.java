package de.bambus.client.screen;

import de.bambus.client.Sprache;

import de.bambus.client.Farben;
import de.bambus.client.Texturen;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

public final class TexturAnsicht {

	public enum Lage {
		FEUER("BRENNEN"), KUERBIS("KÜRBIS"), WASSER("WASSER");

		final String titel;

		Lage(String titel) {
			this.titel = titel;
		}
	}

	@FunctionalInterface
	public interface Klick {
		void melde(int x, int y, int b, int h, Runnable aktion);
	}

	private static final Identifier FEUER = Identifier.withDefaultNamespace("textures/block/fire_0.png");
	private static final int FEUER_BILDER = 32;
	private static final Identifier KUERBIS = Identifier.withDefaultNamespace("textures/misc/pumpkinblur.png");
	private static final Identifier WASSER = Identifier.withDefaultNamespace("textures/misc/underwater.png");


	private static Lage lage = Lage.FEUER;

	private TexturAnsicht() {}

	public static void zeichne(GuiGraphics g, Font font, int x, int y, int b, int h, int mx, int my, Klick klick) {
		g.fill(x, y, x + b, y + h, 0xFF05080C);

		int cx = x + 4;
		for (Lage l : Lage.values()) {
			int cb = (int) (font.width(Sprache.t(l.titel)) * 0.6f) + 10;
			boolean aktiv = l == lage;
			boolean hover = Neon.ueber(mx, my, cx, y + 4, cb, 11);
			g.fill(cx, y + 4, cx + cb, y + 15, aktiv ? Farben.alpha(Farben.NEON, 60) : hover ? Farben.KARTE_HOVER : Farben.KARTE);
			g.renderOutline(cx, y + 4, cb, 11, aktiv ? Farben.NEON : Farben.LINIE);
			Neon.text(g, font, l.titel, cx + 5, y + 7, 0.6f, aktiv ? Farben.WEISS : Farben.GRAU, false);
			klick.melde(cx, y + 4, cb, 11, () -> lage = l);
			cx += cb + 3;
		}

		int sx = x + 2, sy = y + 18, sb = b - 4, sh = h - 20;
		g.enableScissor(sx, sy, sx + sb, sy + sh);
		szene(g, sx, sy, sb, sh);
		haende(g, sx, sy, sb, sh);
		g.nextStratum();
		switch (lage) {
			case FEUER -> feuer(g, sx, sy, sb, sh);
			case KUERBIS -> {
				if (!Texturen.overlayAusblenden(KUERBIS)) {
					g.blit(RenderPipelines.GUI_TEXTURED, KUERBIS, sx, sy, 0f, 0f, sb, sh, 256, 256, 256, 256);
				}
			}
			case WASSER -> {
				g.fill(sx, sy, sx + sb, sy + sh, 0x60204A9A);
				if (!Texturen.wasserAusblenden()) {
					g.blit(RenderPipelines.GUI_TEXTURED, WASSER, sx, sy, 0f, 0f, sb, sh, 16, 16, 16, 16, 0x99FFFFFF);
				}
			}
		}
		g.disableScissor();
		Neon.ecken(g, x, y + 16, b, h - 16, 8, Farben.NEON_CYAN);
	}

	private static void szene(GuiGraphics g, int x, int y, int b, int h) {
		int horizont = y + h * 11 / 20;
		g.fillGradient(x, y, x + b, horizont, 0xFF6FA6F5, 0xFFBFD9FF);
		for (int i = 0; i < 6; i++) {
			int hx = x + i * b / 5 - b / 12;
			int hh = 6 + (i * 37 % 9);
			g.fill(hx, horizont - hh, hx + b / 4, horizont, 0xFF4E7F3A);
		}
		g.fillGradient(x, horizont, x + b, y + h, 0xFF5E9A3C, 0xFF3A6326);
		int mx = x + b / 2, my = y + h / 2;
		g.fill(mx - 4, my, mx + 5, my + 1, 0xCCFFFFFF);
		g.fill(mx, my - 4, mx + 1, my + 5, 0xCCFFFFFF);
	}

	private static void haende(GuiGraphics g, int x, int y, int b, int h) {
		double t = System.currentTimeMillis() / 1000.0;
		float wippen = (float) Math.sin(t * 3.2) * 1.5f;
		float s = h / 42f;

		float[] schild = Texturen.schildVersatz(true);
		float schildX = x - b * 0.02f + schild[0] * b * 0.5f;
		float schildY = y + h * 0.42f - schild[1] * h * 0.5f + wippen;
		float schmal = (float) Math.max(0.15, Math.cos(Math.toRadians(Texturen.schildDrehung())));
		item(g, Items.SHIELD, schildX, schildY, s * 2.1f * schmal, s * 2.1f);

		float f = Texturen.schwertGroesse();
		float ss = s * 1.5f * f;
		float griffX = x + b * 0.6f, griffY = y + h + 4 + (1f - f) * h * 0.12f + wippen;
		item(g, Items.DIAMOND_SWORD, griffX, griffY - 16 * ss, ss, ss);
	}

	private static void item(GuiGraphics g, net.minecraft.world.item.Item item, float x, float y, float breite, float hoehe) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(breite, hoehe);
		de.bambus.client.Kompat.item(g, item, 0, 0);
		g.pose().popMatrix();
	}

	private static void feuer(GuiGraphics g, int x, int y, int b, int h) {
		int bild = (int) ((System.currentTimeMillis() / 50) % FEUER_BILDER);
		int fb = (int) (b * 0.46f), fh = (int) (h * 0.62f);
		int oben = y + (int) (h * 0.40f + Texturen.feuerVersatz() * h * 0.5f);
		for (int seite = 0; seite < 2; seite++) {
			int fx = seite == 0 ? x - fb / 10 : x + b - fb + fb / 10;
			g.blit(RenderPipelines.GUI_TEXTURED, FEUER, fx, oben, 0f, bild * 16f, fb, fh, 16, 16, 16, 16 * FEUER_BILDER, 0xE6FFFFFF);
		}
	}
}
