package de.bambus.client.screen;

import de.bambus.client.BambusClient;
import de.bambus.client.BambusConfig;
import de.bambus.client.Fadenkreuz;
import de.bambus.client.Farben;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Linke Seite im Einstellungsfenster des Fadenkreuz-Moduls: große Vorschau vor verschiedenen Hintergründen,
 * darunter alle Farben und fertige Vorlagen zum Anklicken.
 */
final class FadenkreuzAnsicht {

	/** Hintergründe {oben, unten}: Himmel, Wald, Höhle – auf allen muss das Fadenkreuz zu sehen sein. */
	private static final int[][] GRUND = {{0xFF7FB2FF, 0xFFB9D4FF}, {0xFF4F7A35, 0xFF38592A}, {0xFF1B1D22, 0xFF0D0E11}};
	private static final int FARBE_G = 11, ABSTAND = 3;

	private FadenkreuzAnsicht() {}

	static void zeichne(GuiGraphics g, int x, int y, int b, int h, int mx, int my, TexturAnsicht.Klick klick) {
		BambusConfig c = BambusClient.config;
		Fadenkreuz.Aussehen jetzt = Fadenkreuz.aussehen();

		int proReihe = Math.min(Fadenkreuz.FARBNAMEN.length, (b + ABSTAND) / (FARBE_G + ABSTAND));
		int farbReihen = (Fadenkreuz.FARBNAMEN.length + proReihe - 1) / proReihe;
		int farbH = farbReihen * (FARBE_G + ABSTAND);
		int spalten = 4, reihen = (Fadenkreuz.VORLAGEN.size() + spalten - 1) / spalten;
		int kachelB = (b - (spalten - 1) * ABSTAND) / spalten;
		int kachelH = Math.max(18, Math.min(30, (h - farbH - 70) / reihen - ABSTAND));
		int vorschauH = h - farbH - reihen * (kachelH + ABSTAND) - 3;

		vorschau(g, x, y, b, vorschauH, jetzt);

		int fy = y + vorschauH + ABSTAND + 2;
		for (int i = 0; i < Fadenkreuz.FARBNAMEN.length; i++) {
			int fx = x + i % proReihe * (FARBE_G + ABSTAND), zy = fy + i / proReihe * (FARBE_G + ABSTAND);
			boolean gewaehlt = i == jetzt.farbe();
			float hv = Ui.weich("fadenkreuz-farbe:" + i, Neon.ueber(mx, my, fx, zy, FARBE_G, FARBE_G));
			Ui.rund(g, fx, zy, FARBE_G, FARBE_G, 3, Fadenkreuz.farbe(i));
			Ui.rundRand(g, fx, zy, FARBE_G, FARBE_G, 3, 1, gewaehlt ? 0xFFFFFFFF : Farben.alpha(0xFFFFFFFF, Math.round(40 + 110 * hv)));
			if (gewaehlt) Ui.rundRand(g, fx - 1.5f, zy - 1.5f, FARBE_G + 3, FARBE_G + 3, 4, 1, Ui.akzent());
			int farbe = i;
			klick.melde(fx, zy, FARBE_G, FARBE_G, () -> {
				c.fadenkreuzFarbe = farbe;
				c.speichern();
			});
		}

		int ky = fy + farbH;
		for (int i = 0; i < Fadenkreuz.VORLAGEN.size(); i++) {
			Fadenkreuz.Vorlage v = Fadenkreuz.VORLAGEN.get(i);
			int kx = x + i % spalten * (kachelB + ABSTAND), zy = ky + i / spalten * (kachelH + ABSTAND);
			boolean gewaehlt = v.aussehen().equals(jetzt);
			float hv = Ui.weich("fadenkreuz-vorlage:" + i, Neon.ueber(mx, my, kx, zy, kachelB, kachelH));
			Ui.rund(g, kx, zy, kachelB, kachelH, Ui.radiusKlein(), Ui.mische(0xFF2A3038, 0xFF3A424C, hv));
			Ui.rundRand(g, kx, zy, kachelB, kachelH, Ui.radiusKlein(), 1, gewaehlt ? Ui.akzent() : Ui.rand(hv));
			g.enableScissor(kx + 1, zy + 1, kx + kachelB - 1, zy + kachelH - 1);
			Fadenkreuz.zeichneBei(g, kx + kachelB / 2f, zy + kachelH / 2f, v.aussehen(), Fadenkreuz.Lage.RUHE);
			g.disableScissor();
			klick.melde(kx, zy, kachelB, kachelH, () -> {
				Fadenkreuz.uebernimm(v.aussehen());
				c.speichern();
			});
		}
	}

	/** Das Fadenkreuz in Spielgröße auf drei Hintergründen, in der Mitte mit einem vorgeführten Schlag. */
	private static void vorschau(GuiGraphics g, int x, int y, int b, int h, Fadenkreuz.Aussehen a) {
		BambusConfig c = BambusClient.config;
		float t = System.currentTimeMillis() % 2600L / 1000f;   // alle 2,6 s: zielen, treffen, wieder aufladen
		boolean schlag = t >= 0.8f;
		float seit = t - 0.8f;
		Fadenkreuz.Lage lage = new Fadenkreuz.Lage(t > 0.3f && t < 1.6f, schlag ? Math.min(1f, seit / 0.9f) : 1f,
				schlag ? Math.max(0f, 1f - seit / 0.26f) : 0f, c.fadenkreuzBewegt ? 1.5f - 1.5f * (float) Math.cos(t / 2.6f * 4 * Math.PI) : 0f);
		int teil = b / GRUND.length;
		for (int i = 0; i < GRUND.length; i++) {
			int x1 = x + i * teil, x2 = i == GRUND.length - 1 ? x + b : x1 + teil;
			g.fillGradient(x1, y, x2, y + h, GRUND[i][0], GRUND[i][1]);
			g.enableScissor(x1, y, x2, y + h);
			Fadenkreuz.zeichneBei(g, (x1 + x2) / 2f, y + h / 2f, a, lage);
			g.disableScissor();
		}
		Ui.rundRand(g, x, y, b, h, 0, 1, Ui.rand(0));
	}
}
