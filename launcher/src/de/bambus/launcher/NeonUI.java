package de.bambus.launcher;

import javax.swing.JButton;
import javax.swing.JComponent;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/** Farben, Schriften und Bauteile im Neon-Look. */
final class NeonUI {

	private NeonUI() {}

	/** Grund der Seiten und Fenster. */
	static Color HG = new Color(0x05070D);
	static Color KARTE = new Color(0x0B1322);
	static Color KARTE_HOVER = new Color(0x112038);
	static Color LINIE = new Color(0x1A2A40);
	/** Deckender Grund für Eingabefelder (die zeichnen ihren Hintergrund selbst und brauchen volle Deckung). */
	static Color FELD = new Color(0x0B1322);

	// ================================================================ Design

	/**
	 * Neues Design: ruhiger dunkler Grund, deckende Karten mit feiner Kante, Poppins statt Pixelschrift, normale
	 * Groß- und Kleinschreibung ({@link Sprache#ruhig}) und nur eine Farbe – für das, was gewählt oder wichtig ist.
	 * Gleiche Einstellung wie im Spiel („neuesDesign“ in der bambus.json); wird beim Start gesetzt.
	 */
	static boolean neu;

	static void setzeDesign(boolean neuesDesign) {
		neu = neuesDesign;
		if (neu && Aufbau.MIT_LEISTE_LINKS) {   // durchscheinende Karten über dem Bild
			KARTE = new Color(12, 20, 30, 205);
			KARTE_HOVER = new Color(22, 34, 48, 220);
			LINIE = new Color(255, 255, 255, 30);
			FELD = new Color(0x111B27);
		} else if (neu) {
			HG = new Color(0x11171C);
			KARTE = new Color(0x1A2229);
			KARTE_HOVER = new Color(0x222D36);
			LINIE = new Color(255, 255, 255, 26);
			FELD = new Color(0x151C22);
			GRAU = new Color(0x8D9AAD);
		}
	}
	static final Color TEXT = new Color(0xE6F1FF);
	static Color GRAU = new Color(0x7D8DA6);
	static final Color DUNKEL = new Color(0x04110A);
	/** Schrift auf ruhigen Knöpfen und Reitern (heller beim Drüberfahren). */
	static final Color LEISE = new Color(0xB8C4D4);
	/** Löschen, Zurücksetzen und andere heikle Knöpfe im neuen Design. */
	private static final Color HEIKEL = new Color(0xFF7D8E);

	// Akzentfarben – nicht final, weil das Farbthema sie ändert (gleiche Themen wie im Spiel)
	static Color NEON = new Color(0x3DFF8A);
	static Color CYAN = new Color(0x00E5FF);
	static Color PINK = new Color(0xFF2BD6);

	/** Farbthemen wie im Spiel (Farben.THEMEN der Mod): {Name, Haupt, Akzent, Zweitakzent}. */
	static final String[] THEMEN = {"NEON", "OZEAN", "SAKURA", "GOLD", "LILA", "EIS", "RGB", "EIGEN"};
	/** Nummer des selbst gemischten Themas. */
	static final int EIGEN = THEMEN.length - 1;
	private static final int[][] THEMA_FARBEN = {
			{0x3DFF8A, 0x00E5FF, 0xFF2BD6},
			{0x00E5FF, 0x2B6BFF, 0x7DF9FF},
			{0xFF8CC0, 0xFFC2DD, 0xFF2BD6},
			{0xFFC846, 0xFF8A3D, 0xFF4D6D},
			{0xB06BFF, 0xFF2BD6, 0x00E5FF},
			{0xAEEBFF, 0xFFFFFF, 0x5AE6FF},
			{0x3DFF8A, 0x00E5FF, 0xFF2BD6},
			{0x3DFF8A, 0x00E5FF, 0xFF2BD6},   // EIGEN – wird aus den Einstellungen überschrieben
	};
	private static int thema;

	/** Setzt die selbst gemischten Farben (Haupt, Akzent, Zweitakzent). */
	static void eigeneFarben(int haupt, int akzent, int zweit) {
		THEMA_FARBEN[EIGEN][0] = haupt;
		THEMA_FARBEN[EIGEN][1] = akzent;
		THEMA_FARBEN[EIGEN][2] = zweit;
		if (thema == EIGEN) themaAnwenden(EIGEN);
	}

	static int eigeneFarbe(int i) {
		return THEMA_FARBEN[EIGEN][i];
	}

	static int thema() { return thema; }

	/** Hauptfarbe eines Themas (für Farbfelder in den Einstellungen). */
	static Color themaFarbe(int t) {
		return new Color(THEMA_FARBEN[Math.floorMod(t, THEMEN.length)][0]);
	}

	/** Haupt-, Akzent- und zweite Akzentfarbe eines Themas. */
	static Color[] themaFarben(int t) {
		int[] f = THEMA_FARBEN[Math.floorMod(t, THEMEN.length)];
		return new Color[] {new Color(f[0]), new Color(f[1]), new Color(f[2])};
	}

	/** Zeichnet etwas in anderen Farben, ohne das Thema zu wechseln (nur im Oberflächen-Thread). */
	static void mitFarben(Color[] farben, Runnable zeichne) {
		Color haupt = NEON, akzent = CYAN, zweit = PINK;
		NEON = farben[0];
		CYAN = farben[1];
		PINK = farben[2];
		try {
			zeichne.run();
		} finally {
			NEON = haupt;
			CYAN = akzent;
			PINK = zweit;
		}
	}

	/** Setzt die Farben des Themas. Bei RGB jedes Bild aufrufen, dann dreht sich die Farbe langsam weiter. */
	static void themaAnwenden(int t) {
		thema = Math.floorMod(t, THEMEN.length);
		if (THEMEN[thema].equals("RGB")) {
			float h = (System.currentTimeMillis() % 8000L) / 8000f;
			NEON = Color.getHSBColor(h, 0.75f, 1f);
			CYAN = Color.getHSBColor((h + 0.33f) % 1f, 0.8f, 1f);
			PINK = Color.getHSBColor((h + 0.66f) % 1f, 0.8f, 1f);
		} else {
			NEON = new Color(THEMA_FARBEN[thema][0]);
			CYAN = new Color(THEMA_FARBEN[thema][1]);
			PINK = new Color(THEMA_FARBEN[thema][2]);
		}
	}

	private static Color flaecheAus, flaeche;

	/** Hauptfarbe als Knopffläche, abgedunkelt für weiße Schrift. */
	static Color flaeche() {
		if (!NEON.equals(flaecheAus)) {
			flaeche = dunkel(NEON);
			flaecheAus = NEON;
		}
		return flaeche;
	}

	/** Dunkelt eine Farbe so weit ab, dass weiße Schrift darauf gut lesbar ist. */
	private static Color dunkel(Color f) {
		while (helligkeit(f) > 0.2) f = mische(f, Color.BLACK, 0.06f);
		return f;
	}

	/** Wahrgenommene Helligkeit nach WCAG (0 = schwarz, 1 = weiß). */
	private static double helligkeit(Color c) {
		double[] k = {c.getRed() / 255.0, c.getGreen() / 255.0, c.getBlue() / 255.0};
		for (int i = 0; i < 3; i++) k[i] = k[i] <= 0.03928 ? k[i] / 12.92 : Math.pow((k[i] + 0.055) / 1.055, 2.4);
		return 0.2126 * k[0] + 0.7152 * k[1] + 0.0722 * k[2];
	}

	static boolean rgb() { return THEMEN[thema].equals("RGB"); }

	// =================================================================== Pixelschrift

	/**
	 * Pixelschrift im Minecraft-Stil: „Monocraft“ von Idrees Hassan (SIL Open Font License 1.1,
	 * siehe resources/OFL-Monocraft.txt). Ein Schrift-Pixel ist 1/9 der Schriftgröße – darum werden
	 * die Größen auf passende Stufen gerundet, damit die Pixel scharf bleiben.
	 */
	private static Font pixel;
	private static boolean pixelGeladen;

	private static Font pixelSchrift() {
		if (!pixelGeladen) {
			pixelGeladen = true;
			try (java.io.InputStream in = NeonUI.class.getResourceAsStream("/Monocraft.ttf")) {
				if (in != null) pixel = Font.createFont(Font.TRUETYPE_FONT, in);
			} catch (Exception e) {
				pixel = null;
			}
		}
		return pixel;
	}

	/** Gewünschte Größe (wie früher bei der normalen Schrift) → Pixelschrift-Größe. */
	/** Schriftgröße-Faktor aus den Einstellungen (0,85 bis 1,3). */
	private static float textFaktor = 1f;

	static void setzeTextFaktor(float f) {
		textFaktor = Math.max(0.85f, Math.min(1.3f, f));
	}

	static float textFaktor() {
		return textFaktor;
	}

	static float pixelGroesse(int groesse) {
		float g = groesse <= 11 ? 9f
				: groesse <= 14 ? 12f
				: groesse <= 17 ? 13.5f
				: groesse <= 22 ? 18f
				: groesse <= 28 ? 27f
				: groesse <= 40 ? 36f
				: 45f;
		// Überschriften wachsen nur zur Hälfte mit, sonst stoßen sie an die Knöpfe daneben
		float f = groesse >= 28 ? 1f + (textFaktor - 1f) * 0.45f : textFaktor;
		return g * f;
	}

	private static Font poppins;
	private static boolean poppinsGeladen;

	/** Poppins (SIL OFL, wie im Spiel) für das neue Design. */
	private static Font poppins() {
		if (!poppinsGeladen) {
			poppinsGeladen = true;
			try (java.io.InputStream in = NeonUI.class.getResourceAsStream("/poppins.ttf")) {
				if (in != null) poppins = Font.createFont(Font.TRUETYPE_FONT, in);
			} catch (Exception e) {
				poppins = null;
			}
		}
		return poppins;
	}

	private static Font schrift(int stil, int groesse) {
		if (neu) {
			Font p = poppins();
			float g = groesse * (groesse >= 28 ? 1f + (textFaktor - 1f) * 0.45f : textFaktor) * 0.92f;
			if (p == null) return new Font(Font.SANS_SERIF, stil, Math.round(g));
			return p.deriveFont(stil, g);
		}
		Font p = pixelSchrift();
		if (p == null) return new Font(Font.SANS_SERIF, stil, groesse);
		return p.deriveFont(Font.PLAIN, pixelGroesse(groesse));
	}

	static Font titel(int groesse) {
		return schrift(Font.BOLD, groesse);
	}

	static Font normal(int groesse) {
		return schrift(Font.PLAIN, groesse);
	}

	static Font mono(int groesse) {
		return schrift(neu ? Font.PLAIN : Font.BOLD, groesse);
	}

	/**
	 * Verkleinert die Schrift so weit, dass der Text in die Breite passt – damit bei großer
	 * Schriftgröße nichts aus den Knöpfen läuft. Kleiner als 8 Pixel wird nicht.
	 */
	static Font passendeSchrift(Graphics2D g, Font f, String text, int breite) {
		if (text == null || text.isEmpty() || breite <= 0) return f;
		Font aktuell = f;
		while (aktuell.getSize2D() > 8f && g.getFontMetrics(aktuell).stringWidth(text) > breite) {
			aktuell = aktuell.deriveFont(aktuell.getSize2D() - 1f);
		}
		return aktuell;
	}

	/** Text (schon übersetzt) so kürzen, dass er in die Breite passt – mit „…“ am Ende. */
	static String passend(Graphics2D g, String text, int max) {
		String t = Sprache.ruhig(Sprache.t(text));
		FontMetrics fm = g.getFontMetrics();
		if (fm.stringWidth(t) <= max) return t;
		while (t.length() > 1 && fm.stringWidth(t + "…") > max) t = t.substring(0, t.length() - 1);
		return t.trim() + "…";
	}

	/** Schatten unter Text – wie bei Minecraft eine dunkle Kopie der Farbe, um ein Schrift-Pixel versetzt. */
	static void schattenText(Graphics2D g, String text, int x, int y, Color farbe) {
		int d = Math.max(1, Math.round(g.getFont().getSize2D() / 9f));
		if (!neu) {
			g.setColor(new Color(farbe.getRed() / 4, farbe.getGreen() / 4, farbe.getBlue() / 4, farbe.getAlpha()));
			g.drawString(text, x + d, y + d);
		}
		g.setColor(farbe);
		g.drawString(text, x, y);
	}

	static Color alpha(Color c, int a) {
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a)));
	}

	static Color farbe(String hex) {
		return new Color(Integer.parseInt(hex, 16));
	}

	/** Langsames Pulsieren zwischen 0 und 1. */
	static float puls() {
		return (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 500.0));
	}

	static Graphics2D glatt(Graphics graphics) {
		Graphics2D g = (Graphics2D) graphics.create();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		// Pixelschrift ohne Kantenglättung, damit die Pixel scharf bleiben
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
				!neu && pixelSchrift() != null ? RenderingHints.VALUE_TEXT_ANTIALIAS_OFF : RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
				neu ? RenderingHints.VALUE_FRACTIONALMETRICS_ON : RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		return new ÜbersetzteGrafik(g);   // Sprache + eckige Kästen (Pixel-Look)
	}

	/** Neon-Leuchten um eine Form. */
	static void leuchten(Graphics2D g, Shape form, Color farbe, int staerke) {
		if (neu) {   // neues Design: feiner Rand statt Leuchten
			g.setStroke(new BasicStroke(1.2f));
			g.setColor(alpha(farbe, Math.min(farbe.getAlpha(), 190)));
			g.draw(form);
			return;
		}
		for (int i = staerke; i >= 1; i--) {
			g.setColor(alpha(farbe, (int) (60.0 / (i + 1))));
			g.setStroke(new BasicStroke(i * 2f, BasicStroke.CAP_SQUARE, BasicStroke.JOIN_MITER));
			g.draw(form);
		}
		g.setStroke(new BasicStroke(2f, BasicStroke.CAP_SQUARE, BasicStroke.JOIN_MITER));
		g.setColor(farbe);
		g.draw(form);
	}

	/** Leuchtender Text. */
	static void leuchtText(Graphics2D g, String text, int x, int y, Color farbe, int staerke) {
		if (staerke > 1 && farbe != TEXT && !neu) {   // leichtes Leuchten nur bei farbigen Überschriften
			g.setColor(alpha(farbe, 26));
			for (int dx = -2; dx <= 2; dx += 2) {
				for (int dy = -2; dy <= 2; dy += 2) {
					g.drawString(text, x + dx, y + dy);
				}
			}
		}
		schattenText(g, text, x, y, farbe);
	}

	static void gitter(Graphics2D g, int x, int y, int b, int h, int abstand, Color farbe) {
		if (neu) return;
		g.setColor(farbe);
		g.setStroke(new BasicStroke(1f));
		for (int gx = x; gx <= x + b; gx += abstand) {
			g.drawLine(gx, y, gx, y + h);
		}
		for (int gy = y; gy <= y + h; gy += abstand) {
			g.drawLine(x, gy, x + b, gy);
		}
	}

	/** Futuristische Eckwinkel. */
	static void ecken(Graphics2D g, int x, int y, int b, int h, int l, Color farbe) {
		if (neu) return;
		g.setColor(farbe);
		g.setStroke(new BasicStroke(2f));
		g.drawLine(x, y, x + l, y);
		g.drawLine(x, y, x, y + l);
		g.drawLine(x + b, y, x + b - l, y);
		g.drawLine(x + b, y, x + b, y + l);
		g.drawLine(x, y + h, x + l, y + h);
		g.drawLine(x, y + h, x, y + h - l);
		g.drawLine(x + b, y + h, x + b - l, y + h);
		g.drawLine(x + b, y + h, x + b, y + h - l);
	}

	private static final java.util.Map<String, java.awt.image.BufferedImage> SYMBOLE = new java.util.HashMap<>();

	/** Glattes Symbol (Lucide, wie im Spiel; weiß, 64 × 64) in der gewünschten Farbe. */
	static void icon(Graphics2D g, String name, int x, int y, int groesse, Color farbe) {
		java.awt.image.BufferedImage weiss = SYMBOLE.computeIfAbsent(name, n -> {
			try (java.io.InputStream in = NeonUI.class.getResourceAsStream("/icon/" + n + ".png")) {
				return in == null ? null : javax.imageio.ImageIO.read(in);
			} catch (Exception e) {
				return null;
			}
		});
		if (weiss == null) return;
		java.awt.image.BufferedImage bunt = SYMBOLE.computeIfAbsent(name + "#" + Integer.toHexString(farbe.getRGB()), k -> {
			java.awt.image.BufferedImage b = new java.awt.image.BufferedImage(weiss.getWidth(), weiss.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
			int rgb = farbe.getRGB() & 0xFFFFFF;
			for (int yy = 0; yy < b.getHeight(); yy++) {
				for (int xx = 0; xx < b.getWidth(); xx++) {
					int a = (weiss.getRGB(xx, yy) >>> 24) * farbe.getAlpha() / 255;
					b.setRGB(xx, yy, (a << 24) | rgb);
				}
			}
			return b;
		});
		Object alt = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.drawImage(bunt, x, y, groesse, groesse, null);
		if (alt != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, alt);
	}

	static void zentriert(Graphics2D g, String text, int x, int y, int b, int h) {
		FontMetrics fm = g.getFontMetrics();
		// Poppins hat oben viel Luft: dort an der Höhe der Großbuchstaben ausrichten (70 % der Schriftgröße)
		int grundlinie = neu ? Math.round((h + g.getFont().getSize2D() * 0.7f) / 2) : (h - fm.getHeight()) / 2 + fm.getAscent();
		g.drawString(text, x + (b - fm.stringWidth(text)) / 2, y + grundlinie);
	}

	/**
	 * Das Bambus-Zeichen als Pixel-Art: ein Halm mit drei Segmenten und Knoten, oben ein kräftiges Blatt,
	 * das seitlich herauswächst, unten ein kleines. Raster 12 × 18 Pixel, vergrößert in ganzen Stufen
	 * (groesse = Höhe in Bildschirmpixeln). Farben folgen dem Farbthema; dazu ein leichtes Pixel-Leuchten.
	 */
	static void logo(Graphics2D g, int x, int y, int groesse) {
		int p = Math.max(1, Math.round(groesse / 18f));
		Color hell = mische(NEON, Color.WHITE, 0.6f), dunkel = mische(NEON, Color.BLACK, 0.55f),
				knoten = mische(NEON, Color.BLACK, 0.3f), rippe = mische(CYAN, Color.WHITE, 0.65f),
				schatten = mische(CYAN, Color.BLACK, 0.45f);
		// Leuchten: zwei Ringe um die Form, nach außen schwächer
		boolean[][] form = new boolean[LOGO.length + 4][LOGO[0].length() + 4];
		for (int r = 0; r < LOGO.length; r++) {
			for (int c = 0; c < LOGO[r].length(); c++) {
				form[r + 2][c + 2] = LOGO[r].charAt(c) != '.';
			}
		}
		for (int ring = 2; ring >= 1; ring--) {
			g.setColor(alpha(NEON, ring == 1 ? 30 : 10));
			for (int r = 0; r < form.length; r++) {
				for (int c = 0; c < form[r].length; c++) {
					if (!form[r][c] && nahe(form, r, c, ring) && (ring == 2 ? !nahe(form, r, c, 1) : true)) {
						g.fillRect(x + (c - 2) * p, y + (r - 2) * p, p, p);
					}
				}
			}
		}
		for (int r = 0; r < LOGO.length; r++) {
			for (int c = 0; c < LOGO[r].length(); c++) {
				Color farbe;
				switch (LOGO[r].charAt(c)) {
					case 'H': farbe = hell; break;
					case 'N': farbe = NEON; break;
					case 'D': farbe = dunkel; break;
					case 'K': farbe = knoten; break;
					case 'L': farbe = CYAN; break;
					case 'M': farbe = rippe; break;
					case 'l': farbe = schatten; break;
					default: continue;
				}
				g.setColor(farbe);
				g.fillRect(x + c * p, y + r * p, p, p);
			}
		}
	}

	/** H hell, N Neon, D dunkle Seite, K Knoten · L Blatt, M Blattrippe, l Blattschatten */
	private static final String[] LOGO = {
			".HNND.....LL",
			".HNND...LLLL",
			".HNND..LLLMl",
			".HNND.LLMMl.",
			".HNNDLLMll..",
			"KKKKKKMll...",
			".HNND.l.....",
			".HNND.......",
			".HNND.......",
			".HNND.......",
			".HNND...LLl.",
			"KKKKKKLLMl..",
			".HNND.lll...",
			".HNND.......",
			".HNND.......",
			".HNND.......",
			".HNND.......",
			".DDDD.......",
	};

	/** Breite des Logos in Bildschirmpixeln bei dieser Höhe. */
	static int logoBreite(int groesse) {
		return LOGO[0].length() * Math.max(1, Math.round(groesse / 18f));
	}

	private static boolean nahe(boolean[][] form, int r, int c, int abstand) {
		for (int dr = -abstand; dr <= abstand; dr++) {
			for (int dc = -abstand; dc <= abstand; dc++) {
				int rr = r + dr, cc = c + dc;
				if (rr >= 0 && cc >= 0 && rr < form.length && cc < form[rr].length && form[rr][cc]) return true;
			}
		}
		return false;
	}

	static Color mische(Color a, Color b, float t) {
		return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
				Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
				Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
	}

	// =================================================================== Bauteile

	/** Hauptknopf im neuen Design: ruhige Fläche in der Hauptfarbe, beim Drüberfahren heller, beim Drücken dunkler. */
	static void hauptKnopf(Graphics2D g, Shape form, boolean ueber, boolean druck) {
		g.setColor(druck ? mische(flaeche(), Color.BLACK, 0.15f) : ueber ? mische(flaeche(), Color.WHITE, 0.12f) : flaeche());
		g.fill(form);
	}

	/** Aussehen des SPIELEN-Knopfs, wählbar im Style Manager: {id, Name}. */
	static final String[][] SPIELKNOEPFE = {{"glas", "GLAS"}, {"flaeche", "GEFÜLLT"}, {"verlauf", "VERLAUF"}};
	static String spielKnopf = SPIELKNOEPFE[0][0];
	/** Style Manager: Karten und Knöpfe mit geraden statt runden Ecken. */
	static boolean kantig;

	/** Ob abgerundete Formen wirklich rund gezeichnet werden (Klassisch und „Kantig“: eckig). */
	static boolean rund() {
		return neu && !kantig;
	}

	/** Begrenzt das Zeichnen auf diese Form – mit den Ecken, die gerade gelten. */
	static void schneide(Graphics2D g, Shape form) {
		g.clip(rund() ? form : form.getBounds2D());
	}

	/** Fläche des SPIELEN-Knopfs im gewählten Aussehen. */
	static void spielFlaeche(Graphics2D g, RoundRectangle2D form, boolean ueber, boolean druck) {
		spielFlaeche(g, form, spielKnopf, NEON, CYAN, ueber, druck);
	}

	static void spielFlaeche(Graphics2D g, RoundRectangle2D form, String art, Color haupt, Color akzent, boolean ueber, boolean druck) {
		if ("flaeche".equals(art) || "verlauf".equals(art)) {
			Color links = dunkel(haupt), rechts = "verlauf".equals(art) ? dunkel(akzent) : links;
			Color ton = druck ? Color.BLACK : Color.WHITE;
			float staerke = druck ? 0.15f : ueber ? 0.12f : 0;
			g.setPaint(new GradientPaint((float) form.getX(), 0, mische(links, ton, staerke), (float) form.getMaxX(), 0, mische(rechts, ton, staerke)));
			g.fill(form);
			return;
		}
		glasKnopf(g, form, haupt, ueber, druck);
	}

	/**
	 * Durchscheinende Fläche in der Farbe, oben ein heller Schimmer, feiner farbiger Rand und weicher Schatten.
	 * Beim Drüberfahren kräftiger, beim Drücken sinkt sie ein.
	 */
	private static void glasKnopf(Graphics2D g, RoundRectangle2D form, Color farbe, boolean ueber, boolean druck) {
		RoundRectangle2D f = druck ? new RoundRectangle2D.Double(form.getX() + 1, form.getY() + 1,
				form.getWidth() - 2, form.getHeight() - 2, form.getArcWidth(), form.getArcHeight()) : form;
		if (!druck) {   // weicher Schatten
			for (int i = 6; i >= 1; i--) {
				g.setColor(new Color(0, 0, 0, ueber ? 16 : 11));
				g.fill(new RoundRectangle2D.Double(f.getX() - i, f.getY() - i + 4, f.getWidth() + 2 * i, f.getHeight() + 2 * i,
						f.getArcWidth() + 2 * i, f.getArcHeight() + 2 * i));
			}
		}
		g.setColor(alpha(farbe, ueber ? 96 : 66));
		g.fill(f);
		java.awt.Shape clip = g.getClip();
		g.clip(f);
		g.setPaint(new GradientPaint(0, (float) f.getY(), new Color(255, 255, 255, ueber ? 52 : 40),
				0, (float) (f.getY() + f.getHeight() * 0.75), new Color(255, 255, 255, 0)));
		g.fill(f);
		g.setClip(clip);
		g.setStroke(new BasicStroke(1.5f));
		g.setColor(ueber ? mische(farbe, Color.WHITE, 0.3f) : mische(farbe, Color.WHITE, 0.12f));
		g.draw(f);
	}

	/** Weiße Schrift mit leichtem, weichem Schatten (für Glasknöpfe). */
	static void schattenTextWeich(Graphics2D g, String text, int x, int y, Color farbe) {
		g.setColor(new Color(0, 0, 0, 80));
		g.drawString(text, x, y + 1);
		g.setColor(farbe);
		g.drawString(text, x, y);
	}

	/** Rahmen eines eigenen Fensters: Klassisch mit Gitter und Leuchtrand, sonst nur eine feine Kante. */
	static void fensterRahmen(Graphics2D g, int b, int h, Color farbe) {
		if (!neu) gitter(g, 0, 0, b, h, 24, alpha(farbe, 8));
		RoundRectangle2D rand = new RoundRectangle2D.Float(1, 1, b - 3, h - 3, 18, 18);
		if (!neu) {
			leuchten(g, rand, farbe, 2);
			return;
		}
		g.setStroke(new BasicStroke(1f));
		g.setColor(new Color(255, 255, 255, 46));
		g.draw(rand);
	}

	/** Karte: ruhige Fläche mit feiner Kante. */
	static void karte(Graphics2D g, int x, int y, int b, int h) {
		RoundRectangle2D form = new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, b - 1, h - 1, 16, 16);
		g.setColor(KARTE);
		g.fill(form);
		g.setStroke(new BasicStroke(1f));
		g.setColor(LINIE);
		g.draw(form);
	}

	/** Eingabefeld mit runder Fläche und feiner Kante. */
	static class Feld extends javax.swing.JTextField {
		Feld(int rand) {
			setOpaque(false);
			setBorder(javax.swing.BorderFactory.createEmptyBorder(4, rand, 4, 10));
			setForeground(TEXT);
			setCaretColor(NEON);
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = glatt(graphics);
			RoundRectangle2D form = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, 12, 12);
			g.setColor(FELD);
			g.fill(form);
			g.setStroke(new BasicStroke(1f));
			g.setColor(isFocusOwner() ? alpha(NEON, 150) : LINIE);
			g.draw(form);
			g.dispose();
			super.paintComponent(graphics);
		}
	}

	/** Basis: Knopf mit Hover-Erkennung und Handcursor. */
	abstract static class Knopf extends JButton {
		boolean ueber;

		Knopf(String text) {
			super(text);
			setContentAreaFilled(false);
			setBorderPainted(false);
			setFocusPainted(false);
			setOpaque(false);
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
			});
		}
	}

	/** Großer, leuchtender Spielen-Knopf. */
	static final class SpielKnopf extends Knopf {
		String wartenText = "BITTE WARTEN";

		SpielKnopf(String text) {
			super(text);
			setFont(titel(24));
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = glatt(graphics);
			int b = getWidth();
			int h = getHeight();
			RoundRectangle2D form = new RoundRectangle2D.Float(8, 8, b - 17, h - 17, 14, 14);
			if (neu) {
				form = new RoundRectangle2D.Float(6, 6, b - 13, h - 13, 18, 18);   // außen Platz für den Schatten
				if (isEnabled()) {
					boolean druck = getModel().isPressed();
					spielFlaeche(g, form, ueber, druck);
					g.setFont(getFont());
					FontMetrics fm = g.getFontMetrics();
					int is = Math.max(14, fm.getAscent() - 3), sx = (b - is - 10 - fm.stringWidth(getText())) / 2, dy = druck ? 1 : 0;
					icon(g, "spielen", sx, (h - is) / 2 + 1 + dy, is, new Color(0, 0, 0, 80));
					icon(g, "spielen", sx, (h - is) / 2 + dy, is, Color.WHITE);
					schattenTextWeich(g, getText(), sx + is + 10, Math.round((h + g.getFont().getSize2D() * 0.7f) / 2) + dy, Color.WHITE);
				} else {
					g.setColor(KARTE);
					g.fill(form);
					g.setColor(GRAU);
					g.setFont(normal(14));
					zentriert(g, wartenText, 0, 0, b, h);
				}
				g.dispose();
				return;
			}
			if (isEnabled()) {
				float p = puls();
				leuchten(g, form, ueber ? CYAN : NEON, ueber ? 6 : 3 + (int) (2 * p));
				g.setPaint(new GradientPaint(0, 0, ueber ? CYAN : NEON, b, h, ueber ? NEON : alpha(CYAN, 255)));
				g.fill(form);
				g.setColor(DUNKEL);
				g.setFont(getFont());
				zentriert(g, "▶  " + getText(), 0, 0, b, h);
			} else {
				g.setColor(KARTE);
				g.fill(form);
				leuchten(g, form, alpha(NEON, 120), 1);
				g.setColor(GRAU);
				g.setFont(mono(15));
				zentriert(g, wartenText, 0, 0, b, h);
			}
			g.dispose();
		}
	}

	/** Umrandeter Knopf. */
	static final class UmrissKnopf extends Knopf {
		private Color fest;
		private int rolle;   // 0 = feste Farbe, 1 = NEON, 2 = CYAN, 3 = PINK (folgt dem Farbthema)

		void setzeFarbe(Color f) {
			rolle = f == NEON ? 1 : f == CYAN ? 2 : f == PINK ? 3 : 0;
			this.fest = f;
			repaint();
		}

		UmrissKnopf(String text, Color farbe) {
			super(text);
			setzeFarbe(farbe);
			setFont(mono(12));
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = glatt(graphics);
			Color farbe = rolle == 1 ? NEON : rolle == 2 ? CYAN : rolle == 3 ? PINK : fest;
			RoundRectangle2D form = new RoundRectangle2D.Float(2, 2, getWidth() - 5, getHeight() - 5, 10, 10);
			if (neu && Aufbau.MIT_LEISTE_LINKS) {   // die Farbe zeigen nur der Text und ein feiner Rand
				boolean gewaehlt = farbe != GRAU;
				g.setColor(ueber ? KARTE_HOVER : gewaehlt ? alpha(farbe, 34) : KARTE);
				g.fill(form);
				g.setStroke(new BasicStroke(1f));
				g.setColor(gewaehlt ? alpha(farbe, ueber ? 220 : 150) : ueber ? new Color(255, 255, 255, 70) : LINIE);
				g.draw(form);
				g.setColor(ueber ? TEXT : gewaehlt ? farbe : LEISE);
				g.setFont(passendeSchrift(g, getFont(), Sprache.t(getText()), getWidth() - 14));
				zentriert(g, getText(), 0, 0, getWidth(), getHeight());
				g.dispose();
				return;
			}
			if (neu) {   // Hauptfarbe = gewählt oder wichtig: gefüllt; alles andere bleibt ruhig
				form = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, 12, 12);
				if (rolle == 1) {
					hauptKnopf(g, form, ueber, getModel().isPressed());
				} else {
					g.setColor(ueber ? KARTE_HOVER : KARTE);
					g.fill(form);
					g.setStroke(new BasicStroke(1f));
					g.setColor(LINIE);
					g.draw(form);
				}
				g.setColor(rolle == 1 ? Color.WHITE : rolle == 3 ? HEIKEL : ueber ? TEXT : LEISE);
				g.setFont(passendeSchrift(g, getFont(), Sprache.ruhig(Sprache.t(getText())), getWidth() - 14));
				zentriert(g, getText(), 0, 0, getWidth(), getHeight());
				g.dispose();
				return;
			}
			g.setColor(ueber ? alpha(farbe, 40) : KARTE);
			g.fill(form);
			if (ueber) {
				leuchten(g, form, farbe, 2);
			} else {
				g.setColor(alpha(farbe, 150));
				g.setStroke(new BasicStroke(1.2f));
				g.draw(form);
			}
			g.setColor(ueber ? TEXT : farbe);
			g.setFont(passendeSchrift(g, getFont(), Sprache.t(getText()), getWidth() - 12));
			zentriert(g, getText(), 0, 0, getWidth(), getHeight());
			g.dispose();
		}
	}

	/** Karte mit Titel, Beschreibung und Ein-/Aus-Schalter. */
	static final class SchalterKarte extends JComponent {
		interface Aenderung {
			void neu(boolean an);
		}

		private final String titel;
		private final String text;
		private final String warnung;
		private final Aenderung aenderung;
		private boolean an;
		private boolean ueber;
		private float animation;
		private String symbol;

		/** Symbol aus dem gemeinsamen Satz (wie im Spiel). */
		SchalterKarte mitSymbol(String name) {
			this.symbol = name;
			return this;
		}

		SchalterKarte(String titel, String text, String warnung, boolean an, Aenderung aenderung) {
			this.titel = titel;
			this.text = text;
			this.warnung = warnung;
			this.an = an;
			this.animation = an ? 1f : 0f;
			this.aenderung = aenderung;
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			setToolTipText(warnung != null && !warnung.isEmpty() ? "⚠ " + warnung : null);
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) {
					SchalterKarte.this.an = !SchalterKarte.this.an;
					aenderung.neu(SchalterKarte.this.an);
					repaint();
				}
			});
		}

		void setAn(boolean an) {
			this.an = an;
			repaint();
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = glatt(graphics);
			int b = getWidth();
			int h = getHeight();
			animation += ((an ? 1f : 0f) - animation) * 0.35f;
			if (Math.abs((an ? 1f : 0f) - animation) > 0.01f) {
				repaint(16);
			}

			boolean warn = warnung != null && !warnung.isEmpty();
			Color akzent = warn ? PINK : NEON;
			RoundRectangle2D form = new RoundRectangle2D.Float(3, 3, b - 7, h - 7, 12, 12);
			g.setColor(ueber ? KARTE_HOVER : KARTE);
			g.fill(form);
			if (an && neu) {   // neues Design: nur ein zarter Akzentrand – den Rest sagt der Schalter
				g.setStroke(new BasicStroke(1f));
				g.setColor(alpha(akzent, ueber ? 150 : 80));
				g.draw(form);
			} else if (an) {
				leuchten(g, form, alpha(akzent, ueber ? 255 : 170), ueber ? 3 : 2);
				g.setColor(akzent);
				g.fillRoundRect(3, 14, 3, h - 30, 3, 3);
			} else {
				g.setColor(ueber ? new Color(0x2B3D57) : LINIE);
				g.setStroke(new BasicStroke(1.2f));
				g.draw(form);
			}

			int tx = 18;
			if (symbol != null) {
				Symbole.zeichne(g, symbol, 18, 17, 2, an ? akzent : new Color(0x4A5A6E));
				tx = 42;
			}
			g.setFont(titel(15));
			if (g.getFontMetrics().stringWidth(titel) > b - 62 - 8 - tx) g.setFont(titel(13));   // Platz für den Schalter lassen
			g.setColor(an ? TEXT : new Color(0xB5C2D4));
			g.drawString(passend(g, titel, b - 62 - 8 - tx), tx, 30);
			g.setFont(normal(12));
			g.setColor(GRAU);
			g.drawString(passend(g, text, b - 30), 18, 50);
			if (warn) {
				g.setFont(mono(10));
				g.setColor(alpha(PINK, 220));
				g.drawString("⚠ " + warnung.toUpperCase(), 18, 68);
			}

			// Schalter
			int sb = 44;
			int sh = 22;
			int sx = b - sb - 18;
			int sy = 16;
			RoundRectangle2D bahn = new RoundRectangle2D.Float(sx, sy, sb, sh, sh, sh);
			g.setColor(neu ? (an ? akzent : new Color(0x2E333B)) : an ? alpha(akzent, 70) : new Color(0x1E2A3C));
			g.fill(bahn);
			if (an) {
				leuchten(g, bahn, alpha(akzent, 200), 2);
			}
			int kx = (int) (sx + 3 + animation * (sb - sh));
			g.setColor(neu ? (an ? Color.WHITE : new Color(0xB8C0CA)) : an ? akzent : GRAU);
			if (neu) g.fillOval(kx, sy + 3, sh - 6, sh - 6);
			else g.fillRect(kx, sy + 3, sh - 6, sh - 6);
			g.dispose();
		}
	}

	/** Schalter: Bahn mit Knopf, an = Hauptfarbe (bzw. die übergebene Farbe). */
	static void schalter(Graphics2D g, int x, int y, int b, int h, boolean an, Color farbe) {
		g.setColor(an ? neu ? flaeche() : alpha(farbe, 70) : new Color(neu ? 0x36414B : 0x1E2A3C));
		g.fill(new RoundRectangle2D.Float(x, y, b, h, h, h));
		int k = h - 6, kx = an ? x + b - k - 3 : x + 3;
		g.setColor(an ? neu ? Color.WHITE : farbe : neu ? LEISE : GRAU);
		if (neu) g.fillOval(kx, y + 3, k, k);
		else g.fillRect(kx, y + 3, k, k);
	}

	/** Kleiner Schalter ohne Karte (z. B. neben einer Überschrift). */
	static final class MiniSchalter extends JComponent {
		private boolean an;
		private final String beschriftung;

		MiniSchalter(boolean an, SchalterKarte.Aenderung aenderung) {
			this(an, "HUD", aenderung);
		}

		/** beschriftung: Wort vor dem Schalter, z. B. „HUD“ → „HUD AN“ / „HUD AUS“. */
		MiniSchalter(boolean an, String beschriftung, SchalterKarte.Aenderung aenderung) {
			this.an = an;
			this.beschriftung = beschriftung;
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseClicked(MouseEvent e) {
					MiniSchalter.this.an = !MiniSchalter.this.an;
					aenderung.neu(MiniSchalter.this.an);
					repaint();
				}
			});
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = glatt(graphics);
			int h = 20;
			int b = 40;
			int x = getWidth() - b - 4;
			int y = (getHeight() - h) / 2;
			g.setFont(mono(10));
			g.setColor(an ? NEON : GRAU);
			String t = beschriftung + (an ? " AN" : " AUS");
			g.drawString(t, x - g.getFontMetrics().stringWidth(t) - 10, y + 14);
			RoundRectangle2D bahn = new RoundRectangle2D.Float(x, y, b, h, h, h);
			g.setColor(neu ? (an ? NEON : new Color(0x2E333B)) : an ? alpha(NEON, 70) : new Color(0x1E2A3C));
			g.fill(bahn);
			if (an && !neu) {
				leuchten(g, bahn, alpha(NEON, 200), 2);
			}
			g.setColor(neu ? (an ? Color.WHITE : new Color(0xB8C0CA)) : an ? NEON : GRAU);
			if (neu) g.fillOval(an ? x + b - h + 3 : x + 3, y + 3, h - 6, h - 6);
			else g.fillRect(an ? x + b - h + 3 : x + 3, y + 3, h - 6, h - 6);
			g.dispose();
		}
	}

	/** Sanft einblendendes Panel (für Seitenwechsel). */
	static void blende(Graphics2D g, float deckkraft) {
		g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, deckkraft))));
	}
}
