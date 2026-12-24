package de.bambus.client;

import de.bambus.client.screen.Neon;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;

/**
 * Ladebildschirm im Bambus-Stil beim Betreten einer Welt bzw. eines Servers.
 * Er liegt über den Minecraft-Ladebildschirmen; deren Knöpfe (z. B. „Abbrechen“) bleiben bedienbar.
 */
public final class Ladebildschirm {

	private static final String[] TIPPS = {
			"RECHTS-SHIFT: Garderobe, Mod-Menü und Helfer",
			"Im HUD-Editor rasten Anzeigen an Kanten ein – mit Shift frei schieben",
			"Mausrad oder Ecke ziehen im HUD-Editor ändert die Größe",
			"Mit ★ markierst du Lieblingsmodule für die Favoriten-Liste",
			"Im Kosmetik-Studio im Launcher baust du eigene Capes und Flügel",
			"Low-End-Modus: mehr FPS auf langsamen Computern",
			"H schaltet das ganze Bambus-HUD an und aus",
			"Neue Bambus-Versionen kommen automatisch über den Launcher",
	};

	/** Höhe des Logos: ein Vielfaches seiner 18 Pixelreihen, damit es scharf bleibt. */
	private static final int LOGO = 54;

	private static long seit;

	private Ladebildschirm() {}

	public static void registrieren() {
		ScreenEvents.AFTER_INIT.register((client, screen, breite, hoehe) -> {
			if (!istLadebildschirm(screen)) return;
			seit = System.currentTimeMillis();
			// Knöpfe (z. B. „Abbrechen“ beim Verbinden) unter den Ladebalken setzen – Minecraft legt sie sonst
			// je nach Auflösung mitten auf Logo und Text. Läuft bei jeder Größenänderung erneut (init).
			if (BambusClient.config.ladebildschirm) knoepfeAnordnen(screen);
			ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> {
				if (!BambusClient.config.ladebildschirm) return;
				zeichne(g, client, s);
				// Knöpfe der Minecraft-Seite wieder obendrauf zeichnen, damit man sie sieht
				for (AbstractButton w : knoepfe(s)) {
					w.render(g, mx, my, delta);
				}
			});
		});
	}

	/** Mitte des Inhalts (Logo bis Ladebalken), so gewählt, dass darunter Knöpfe und Tipp Platz haben. */
	private static int mitte(int h, int knoepfe) {
		// Immer Platz für einen Knopf: sonst springt das Logo zwischen „Verbinden“ (mit „Abbrechen“) und „Welt laden“
		int unten = 104 + Math.max(1, knoepfe) * 24;    // vom Bezugspunkt bis unter den letzten Knopf
		int cy = Math.min(h / 2 - 34, h - 40 - unten);  // Tipp und Hinweis brauchen unten 40
		return Math.max(40, cy);                        // Logo nicht aus dem Bild schieben
	}

	/** Nur echte Knöpfe – das Textfeld mancher Minecraft-Seiten wiederholt bloß den Status und läge über dem Tipp. */
	private static List<AbstractButton> knoepfe(Screen s) {
		return Screens.getButtons(s).stream().filter(AbstractButton.class::isInstance).map(AbstractButton.class::cast).toList();
	}

	private static void knoepfeAnordnen(Screen s) {
		List<AbstractButton> knoepfe = knoepfe(s);
		if (knoepfe.isEmpty()) return;
		int y = mitte(s.height, knoepfe.size()) + 100;   // unter dem Ladebalken
		for (AbstractButton w : knoepfe) {
			w.setWidth(Math.min(w.getWidth(), 160));
			w.setX(s.width / 2 - w.getWidth() / 2);
			w.setY(y);
			y += w.getHeight() + 4;
		}
	}

	private static boolean istLadebildschirm(Screen s) {
		return s instanceof LevelLoadingScreen || s instanceof ConnectScreen
				|| s instanceof ProgressScreen || s instanceof GenericMessageScreen;
	}

	private static void zeichne(GuiGraphics g, Minecraft mc, Screen s) {
		Font font = mc.font;
		int b = s.width;
		int h = s.height;
		long t = System.currentTimeMillis();
		float sek = (t - seit) / 1000f;

		// Hintergrund: dunkel, Gitter, weiches Leuchten in der Mitte
		g.fill(0, 0, b, h, 0xFF05080C);
		Neon.gitter(g, 0, 0, b, h, 22, Farben.alpha(Farben.NEON, 9));
		for (int i = 6; i > 0; i--) {
			int r = 40 + i * 26;
			g.fill(b / 2 - r, h / 2 - r / 2 - 20, b / 2 + r, h / 2 + r / 2 - 20, Farben.alpha(Farben.NEON, 4));
		}
		// wandernde Leuchtlinie über das Gitter
		int lx = (int) ((sek * 90) % (b + 120)) - 60;
		g.fillGradient(lx, 0, lx + 2, h, Farben.alpha(Farben.NEON_CYAN, 0), Farben.alpha(Farben.NEON_CYAN, 60));

		// Logo mit sanftem Pulsieren
		float puls = 0.5f + 0.5f * (float) Math.sin(sek * 3);
		int anzahlKnoepfe = knoepfe(s).size();
		int cy = mitte(h, anzahlKnoepfe);
		Neon.logo(g, b / 2 - Neon.logoBreite(LOGO) / 2, cy - 2 - LOGO / 2, LOGO);   // mitten im Rahmen
		Neon.leuchtRahmen(g, b / 2 - 34, cy - 34, 68, 64, Farben.alpha(Farben.NEON, (int) (90 + 120 * puls)), 0.4f + 0.6f * puls);

		String titel = "BAMBUS";
		int tb = (int) (font.width(Sprache.t(titel)) * 2.5f + font.width(Sprache.t(" CLIENT")) * 1.25f);
		int tx = b / 2 - tb / 2;
		Neon.leuchtText(g, font, titel, tx, cy + 40, 2.5f, Farben.NEON);
		Neon.text(g, font, " CLIENT", tx + (int) (font.width(Sprache.t(titel)) * 2.5f), cy + 48, 1.25f, Farben.WEISS, false);

		// Status (Titel der Minecraft-Seite, z. B. „Verbinden …“)
		String status = s.getTitle().getString();
		if (status.isEmpty()) status = s instanceof ConnectScreen ? "Verbinde mit dem Server" : "Welt wird geladen";
		int punkte = (int) (sek * 3) % 4;
		String st = status + ".".repeat(punkte);
		Neon.text(g, font, st, b / 2 - (int) (font.width(Sprache.t(status)) * 0.85f / 2), cy + 72, 0.85f, Farben.NEON_CYAN, false);

		// Ladebalken ohne festen Fortschritt: ein Leuchtsegment gleitet hin und her
		int bw = Math.min(220, b - 60);
		int bx = b / 2 - bw / 2;
		int by = cy + 86;
		g.fill(bx, by, bx + bw, by + 3, 0xFF14202E);
		float p = (float) (0.5 - 0.5 * Math.cos(sek * 2.2));
		int seg = bw / 4;
		int sx = bx + Math.round((bw - seg) * p);
		g.fillGradient(sx, by, sx + seg, by + 3, Farben.NEON, Farben.NEON_CYAN);
		g.fill(sx, by - 1, sx + seg, by, Farben.alpha(Farben.NEON, 60));
		g.fill(sx, by + 3, sx + seg, by + 4, Farben.alpha(Farben.NEON, 60));

		// Tipp, wechselt alle 4 Sekunden mit Einblenden
		int nr = (int) (sek / 4) % TIPPS.length;
		float k = Math.min(1f, (sek % 4) / 0.4f) * Math.min(1f, (4 - sek % 4) / 0.4f);
		String tipp = "TIPP  ·  " + TIPPS[nr];
		int tw = (int) (font.width(Sprache.t(tipp)) * 0.75f);
		int unterKnoepfen = cy + 100 + anzahlKnoepfe * 24;
		if (h - 34 >= unterKnoepfen) {   // nur, wenn er nichts überdeckt
			Neon.text(g, font, tipp, b / 2 - tw / 2, h - 34, 0.75f, Farben.alpha(Farben.WEISS, (int) (40 + 200 * k)), false);
		}
		String hinweis = "Kein offizielles Minecraft-Produkt. Nicht von Mojang oder Microsoft genehmigt.";
		int hw = (int) (font.width(Sprache.t(hinweis)) * 0.6f);
		Neon.text(g, font, hinweis, b / 2 - hw / 2, h - 14, 0.6f, 0xFF4A5A6E, false);
	}
}
