package de.bambus.launcher;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/** Animierte Hintergründe für den Launcher (in den Einstellungen wählbar). */
final class Hintergründe {

	static final String[][] ARTEN = {   // {id, Name}
			{"bambuswald", "BAMBUSWALD"},
			{"gitter", "GITTER"},
			{"partikel", "PARTIKEL"},
			{"synthwave", "SYNTHWAVE"},
			{"aurora", "AURORA"},
			{"datenregen", "DATENREGEN"},
			{"bild", "EIGENES BILD"},
	};

	/** Name der Bilddatei im config-Ordner – Launcher und Mod nutzen dieselbe. */
	static final String BILD_DATEI = "bambus-hintergrund.png";

	private static BufferedImage eigenes;
	/** Das Fenster wird gerade größer oder kleiner gezogen: nicht für jede Zwischengröße ein fertiges Bild rechnen. */
	static boolean schnell;

	static boolean hatBild() { return eigenes != null; }

	/** Eigenes Hintergrundbild setzen (null = keins). */
	static void setzeBild(BufferedImage bild) {
		eigenes = bild;
	}

	/** Lädt das eigene Hintergrundbild aus dem config-Ordner, falls vorhanden. */
	static void ladeBild(java.nio.file.Path spielOrdner) {
		try {
			java.nio.file.Path p = spielOrdner.resolve("config").resolve(BILD_DATEI);
			eigenes = java.nio.file.Files.exists(p) ? javax.imageio.ImageIO.read(p.toFile()) : null;
		} catch (Exception e) {
			eigenes = null;
		}
	}

	private static final int ANZAHL = 46;
	private static final float[][] PUNKTE = new float[ANZAHL][4];   // x, y (0..1), Tempo, Größe

	static {
		java.util.Random r = new java.util.Random(7);
		for (float[] p : PUNKTE) {
			p[0] = r.nextFloat();
			p[1] = r.nextFloat();
			p[2] = 0.012f + r.nextFloat() * 0.03f;
			p[3] = 1.5f + r.nextFloat() * 2.5f;
		}
	}

	private Hintergründe() {}

	/** Wie {@link #zeichne}, aber als einzelnes Bild in anderen Farben (für Vorschauen). */
	static void standbild(Graphics2D g, String art, Color[] farben, int b, int h) {
		auroraStand = 0;   // das gemerkte Polarlicht hat die Farben des Fensters
		NeonUI.mitFarben(farben, () -> zeichne(g, art, 0, 0, b, h));
		auroraStand = 0;
	}

	static void zeichne(Graphics2D g, String art, int x, int y, int b, int h) {
		double t = System.currentTimeMillis() / 1000.0;
		switch (art == null ? "gitter" : art) {
			case "partikel": partikel(g, x, y, b, h, t); break;
			case "synthwave": synthwave(g, x, y, b, h, t); break;
			case "aurora": aurora(g, x, y, b, h, t); break;
			case "datenregen": datenregen(g, x, y, b, h, t); break;
			case "bambuswald": if (wald(g, x, y, b, h)) break; NeonUI.gitter(g, x, y, b, h, 28, new Color(255, 255, 255, 6)); break;
			case "bild": if (bild(g, x, y, b, h)) break; NeonUI.gitter(g, x, y, b, h, 28, new Color(255, 255, 255, 6)); break;
			default: NeonUI.gitter(g, x, y, b, h, 28, new Color(255, 255, 255, 6));
		}
	}

	/**
	 * Eigenes Bild: füllt die Fläche ganz aus (Seitenverhältnis bleibt, Überstand wird abgeschnitten)
	 * und wird abgedunkelt, damit die Schrift darüber gut lesbar bleibt.
	 */
	private static BufferedImage waldQuelle;
	private static boolean waldGeladen;
	/** Fertig skalierte Fassungen je Größe (Fenster und kleine Vorschauen). */
	private static final java.util.Map<Long, BufferedImage> WALD = new java.util.HashMap<>();

	/**
	 * Bambuswald: dieselbe Aufnahme wie im Hauptmenü im Spiel (zwei Seiten des Panoramas nebeneinander).
	 * Wird einmal pro Fenstergröße fertig skaliert und abgedunkelt, danach nur noch kopiert.
	 */
	private static boolean wald(Graphics2D g, int x, int y, int b, int h) {
		if (!waldGeladen) {
			waldGeladen = true;
			try (java.io.InputStream in = Hintergründe.class.getResourceAsStream("/bambuswald.jpg")) {
				if (in != null) waldQuelle = javax.imageio.ImageIO.read(in);
			} catch (Exception e) {
				waldQuelle = null;
			}
		}
		BufferedImage i = waldQuelle;
		if (i == null || b <= 0 || h <= 0) return false;
		if (schnell) {
			waldBild(g, i, x, y, b, h);
			return true;
		}
		double fein = Math.max(1, g.getTransform().getScaleX());   // Vollbild und hochauflösende Bildschirme: auch dort scharf
		int pb = (int) Math.ceil(b * fein), ph = (int) Math.ceil(h * fein);
		long groesse = ((long) pb << 32) | ph;
		BufferedImage fertig = WALD.get(groesse);
		if (fertig == null) {
			if (WALD.size() > 8) WALD.clear();
			BufferedImage f = new BufferedImage(pb, ph, BufferedImage.TYPE_INT_RGB);
			Graphics2D w = f.createGraphics();
			w.scale(pb / (double) b, ph / (double) h);
			w.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			w.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
			waldBild(w, i, 0, 0, b, h);
			w.dispose();
			WALD.put(groesse, fertig = f);
		}
		g.drawImage(fertig, x, y, b, h, null);
		return true;
	}

	private static void waldBild(Graphics2D g, BufferedImage i, int x, int y, int b, int h) {
		double s = Math.max(b / (double) i.getWidth(), h / (double) i.getHeight());
		int zb = (int) Math.ceil(i.getWidth() * s), zh = (int) Math.ceil(i.getHeight() * s);
		g.drawImage(i, x + (b - zb) / 2, y + (h - zh) / 2, zb, zh, null);
		g.setPaint(new GradientPaint(x, y, new Color(4, 10, 8, 80), x, y + h, new Color(4, 10, 8, 110)));   // Schrift bleibt lesbar
		g.fillRect(x, y, b, h);
	}

	private static boolean bild(Graphics2D g, int x, int y, int b, int h) {
		BufferedImage i = eigenes;
		if (i == null || i.getWidth() <= 0 || i.getHeight() <= 0) return false;
		double s = Math.max(b / (double) i.getWidth(), h / (double) i.getHeight());
		int zb = (int) Math.ceil(i.getWidth() * s), zh = (int) Math.ceil(i.getHeight() * s);
		java.awt.Shape alt = g.getClip();
		g.clipRect(x, y, b, h);
		Object vorher = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(i, x + (b - zb) / 2, y + (h - zh) / 2, zb, zh, null);
		if (vorher != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, vorher);
		g.setColor(new Color(5, 7, 13, 105));        // abdunkeln, damit die Schrift lesbar bleibt
		g.fillRect(x, y, b, h);
		g.setPaint(new GradientPaint(x, y, new Color(5, 7, 13, 40), x, y + h, new Color(5, 7, 13, 135)));
		g.fillRect(x, y, b, h);
		g.setClip(alt);
		return true;
	}

	/** Leuchtende Punkte steigen langsam auf; nahe Punkte verbinden sich mit Linien. */
	private static void partikel(Graphics2D g, int x, int y, int b, int h, double t) {
		NeonUI.gitter(g, x, y, b, h, 28, new Color(255, 255, 255, 4));
		float[][] pos = new float[ANZAHL][2];
		for (int i = 0; i < ANZAHL; i++) {
			float[] p = PUNKTE[i];
			float py = (float) ((p[1] - t * p[2]) % 1.0);
			if (py < 0) py += 1;
			float px = (float) (p[0] + 0.02 * Math.sin(t * 0.6 + i));
			pos[i][0] = x + px * b;
			pos[i][1] = y + py * h;
		}
		g.setStroke(new BasicStroke(1f));
		for (int i = 0; i < ANZAHL; i++) {
			for (int j = i + 1; j < ANZAHL; j++) {
				float dx = pos[i][0] - pos[j][0], dy = pos[i][1] - pos[j][1];
				float d = (float) Math.sqrt(dx * dx + dy * dy);
				if (d < 120) {
					g.setColor(NeonUI.alpha(i % 3 == 0 ? NeonUI.CYAN : NeonUI.NEON, (int) (38 * (1 - d / 120))));
					g.drawLine((int) pos[i][0], (int) pos[i][1], (int) pos[j][0], (int) pos[j][1]);
				}
			}
		}
		for (int i = 0; i < ANZAHL; i++) {
			float s = PUNKTE[i][3];
			Color c = i % 3 == 0 ? NeonUI.CYAN : i % 7 == 0 ? NeonUI.PINK : NeonUI.NEON;
			g.setColor(NeonUI.alpha(c, 40));
			g.fillOval((int) (pos[i][0] - s * 2.5f), (int) (pos[i][1] - s * 2.5f), (int) (s * 5), (int) (s * 5));
			g.setColor(NeonUI.alpha(c, 170));
			g.fillOval((int) (pos[i][0] - s / 2), (int) (pos[i][1] - s / 2), (int) Math.max(2, s), (int) Math.max(2, s));
		}
	}

	/** Perspektiv-Gitter, das auf dich zufährt, mit leuchtendem Horizont. */
	private static void synthwave(Graphics2D g, int x, int y, int b, int h, double t) {
		int horizont = y + (int) (h * 0.58);
		int mitte = x + b / 2;
		// Sonne
		int r = (int) (h * 0.2);
		g.setPaint(new GradientPaint(0, horizont - 2 * r, NeonUI.alpha(new Color(0xFFC846), 60), 0, horizont, NeonUI.alpha(NeonUI.PINK, 50)));
		g.fillOval(mitte - r, horizont - 2 * r + r / 3, 2 * r, 2 * r);
		g.setColor(NeonUI.HG);
		for (int i = 0; i < 6; i++) {
			int sy = horizont - r / 2 - i * (r / 6) + (int) ((t * 6) % (r / 6));
			g.fillRect(mitte - r, sy, 2 * r, 2 + i / 2);
		}
		g.fillRect(x, horizont, b, h);
		// Horizont-Leuchten
		g.setPaint(new GradientPaint(0, horizont - 40, NeonUI.alpha(NeonUI.PINK, 0), 0, horizont, NeonUI.alpha(NeonUI.PINK, 70)));
		g.fillRect(x, horizont - 40, b, 40);
		// Längslinien
		g.setStroke(new BasicStroke(1.2f));
		for (int i = -14; i <= 14; i++) {
			int unten = mitte + i * b / 9;
			g.setColor(NeonUI.alpha(NeonUI.PINK, 70 - Math.abs(i) * 3));
			g.drawLine(mitte + i * 12, horizont, unten, y + h);
		}
		// Querlinien, die näherkommen
		double phase = (t * 0.6) % 1.0;
		for (int i = 0; i < 14; i++) {
			double k = (i + phase) / 14.0;
			int ly = horizont + (int) ((y + h - horizont) * k * k);
			g.setColor(NeonUI.alpha(NeonUI.CYAN, (int) (20 + 80 * k)));
			g.drawLine(x, ly, x + b, ly);
		}
	}

	// Zwischenbilder: das Eckenlicht ändert sich nie (nur bei neuer Größe/Farbe), die Aurora nur langsam
	private static BufferedImage lichtBild;
	private static long lichtSchluessel;
	private static BufferedImage auroraKlein;
	private static BufferedImage auroraVoll;
	private static long auroraStand;
	private static final long AURORA_MS = 66;   // Bänder 15-mal pro Sekunde erneuern – sie wogen ohnehin langsam

	/**
	 * Weiche Nordlicht-Bänder, die langsam wogen. Die Bänder sind ohnehin weich – darum in halber Auflösung
	 * malen, weich hochskalieren und nur 15-mal pro Sekunde erneuern; jedes Bild kopiert nur das fertige Bild.
	 */
	private static void aurora(Graphics2D g, int x, int y, int b, int h, double t) {
		NeonUI.gitter(g, x, y, b, h, 28, new Color(255, 255, 255, 3));
		if (b <= 0 || h <= 0) return;
		long jetzt = System.currentTimeMillis();
		if (auroraVoll == null || auroraVoll.getWidth() != b || auroraVoll.getHeight() != h || jetzt - auroraStand >= AURORA_MS) {
			auroraErneuern(b, h, t);
			auroraStand = jetzt;
		}
		g.drawImage(auroraVoll, x, y, null);
		// funkelnde Sterne (scharf, in voller Auflösung)
		for (int i = 0; i < 40; i++) {
			float sx = PUNKTE[i][0] * b, sy = PUNKTE[i][1] * h * 0.5f;
			int al = (int) (60 + 60 * Math.sin(t * 2 + i));
			g.setColor(new Color(255, 255, 255, Math.max(0, al)));
			g.fillRect(x + (int) sx, y + (int) sy, 2, 2);
		}
	}

	private static void auroraErneuern(int b, int h, double t) {
		int hb = Math.max(1, b / 2), hh = Math.max(1, h / 2);
		if (auroraKlein == null || auroraKlein.getWidth() != hb || auroraKlein.getHeight() != hh) {
			auroraKlein = new BufferedImage(hb, hh, BufferedImage.TYPE_INT_ARGB_PRE);
		}
		if (auroraVoll == null || auroraVoll.getWidth() != b || auroraVoll.getHeight() != h) {
			auroraVoll = new BufferedImage(b, h, BufferedImage.TYPE_INT_ARGB_PRE);
		}
		Graphics2D k = auroraKlein.createGraphics();
		k.setComposite(AlphaComposite.Clear);
		k.fillRect(0, 0, hb, hh);
		k.setComposite(AlphaComposite.SrcOver);
		k.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		k.scale(hb / (double) b, hh / (double) h);
		auroraBaender(k, b, h, t);
		k.dispose();
		Graphics2D v = auroraVoll.createGraphics();
		v.setComposite(AlphaComposite.Src);   // ersetzt das alte Bild komplett
		v.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		v.drawImage(auroraKlein, 0, 0, b, h, null);
		v.dispose();
	}

	private static void auroraBaender(Graphics2D g, int b, int h, double t) {
		int x = 0, y = 0;
		Color[] farben = {NeonUI.NEON, NeonUI.CYAN, new Color(0xB06BFF)};
		for (int band = 0; band < 3; band++) {
			Path2D.Float p = new Path2D.Float();
			float basis = y + h * (0.28f + band * 0.14f);
			p.moveTo(x, y + h);
			for (int px = 0; px < b + 16; px += 16) {   // bis über den Rand hinaus
				double w = Math.sin(px / 170.0 + t * (0.35 + band * 0.12) + band * 2) * 34
						+ Math.sin(px / 61.0 - t * 0.7 + band) * 12;
				p.lineTo(x + px, basis + (float) w);
			}
			p.lineTo(x + b + 16, y + h);
			p.closePath();
			g.setPaint(new GradientPaint(0, basis - 60, NeonUI.alpha(farben[band], 0), 0, basis + 10, NeonUI.alpha(farben[band], 34)));
			g.fill(p);
			g.setPaint(new GradientPaint(0, basis, NeonUI.alpha(farben[band], 28), 0, y + h, NeonUI.alpha(farben[band], 0)));
			g.fill(p);
		}
	}

	/** Neonfarbene Zeichen-Spuren regnen herunter. */
	private static void datenregen(Graphics2D g, int x, int y, int b, int h, double t) {
		int spalte = 22;
		g.setFont(NeonUI.mono(12));
		for (int s = 0; s < b / spalte; s++) {
			float[] p = PUNKTE[s % ANZAHL];
			double tempo = 60 + p[2] * 3000;
			int laenge = 6 + (int) (p[3] * 3);
			double kopf = (t * tempo + p[1] * h * 2) % (h + laenge * 16);
			for (int k = 0; k < laenge; k++) {
				int zy = (int) (kopf - k * 16);
				if (zy < 0 || zy > h) continue;
				int a = k == 0 ? 170 : (int) (90 * (1 - k / (float) laenge));
				g.setColor(NeonUI.alpha(k == 0 ? Color.WHITE : (s % 5 == 0 ? NeonUI.CYAN : NeonUI.NEON), a / 2));
				char c = (char) ('0' + (int) ((s * 7 + k * 13 + (int) (t * 4)) % 2));
				g.drawString(String.valueOf(c), x + s * spalte + 6, y + zy);
			}
		}
	}

	/** Für das Licht in den Ecken bei allen Arten – einmal gemalt und danach nur noch als Bild kopiert. */
	static void eckenLicht(Graphics2D g, int x, int b, int h) {
		if (b <= 0 || h <= 0) return;
		long schluessel = ((long) b << 48) ^ ((long) h << 32) ^ (NeonUI.CYAN.getRGB() * 31L + NeonUI.NEON.getRGB());
		if (lichtBild == null || schluessel != lichtSchluessel) {
			lichtBild = new BufferedImage(b, h, BufferedImage.TYPE_INT_ARGB_PRE);
			Graphics2D l = lichtBild.createGraphics();
			l.setPaint(new RadialGradientPaint(b - 120f, 90f, 420f, new float[]{0f, 1f},
					new Color[]{NeonUI.alpha(NeonUI.CYAN, 38), NeonUI.alpha(NeonUI.CYAN, 0)}));
			l.fillRect(0, 0, b, h);
			l.setPaint(new RadialGradientPaint(160f, h - 40f, 460f, new float[]{0f, 1f},
					new Color[]{NeonUI.alpha(NeonUI.NEON, 30), NeonUI.alpha(NeonUI.NEON, 0)}));
			l.fillRect(0, 0, b, h);
			l.dispose();
			lichtSchluessel = schluessel;
		}
		g.drawImage(lichtBild, x, 0, null);
	}
}
