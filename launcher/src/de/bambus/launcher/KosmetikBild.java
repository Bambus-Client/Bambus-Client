package de.bambus.launcher;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/** Alle kleinen Bilder der Garderobe: Symbole der Reiter, Vorschaubilder der Karten und die bewegten Effekte. */
final class KosmetikBild {

	/** Vorschaubilder entstehen in doppelter Größe, damit sie auch auf scharfen Bildschirmen gut aussehen. */
	private static final int FEIN = 2;

	private final Map<String, BufferedImage> fertig = new HashMap<>();
	private final Spielermodell kopf = new Spielermodell();

	/** Neuer Skin: Die Hüte sitzen auf deinem eigenen Kopf, also neu zeichnen. */
	void setzeSkin(BufferedImage skin, boolean schmal) {
		kopf.setSkin(skin, schmal);
		fertig.keySet().removeIf(k -> k.startsWith("hut:"));
	}

	/** Eigene Kosmetik wurde neu eingelesen. */
	void vergissEigene() {
		fertig.keySet().removeIf(k -> k.contains(":eigen"));
	}

	/** Der Flügel-Stil hat gewechselt. */
	void vergissFluegel() {
		fertig.keySet().removeIf(k -> k.startsWith("fluegel:"));
	}

	/** Umhang mit runden Ecken, Schatten und Lichtkante, mittig um (mx, my). */
	void umhang(Graphics2D g, String id, BufferedImage bild, int mx, int my, int hoehe) {
		int b = Math.round(hoehe * 10 / 16f);
		BufferedImage klein = fertig.computeIfAbsent("cape:" + id + ":" + hoehe, k -> {
			double f = bild.getWidth() / 64.0;
			BufferedImage aus = verkleinert(bild.getSubimage((int) f, (int) f, (int) (10 * f), (int) (16 * f)), b * FEIN, hoehe * FEIN);
			return runde(aus, 5 * FEIN);
		});
		for (int i = 4; i > 0; i--) {
			g.setColor(new Color(0, 0, 0, 26));
			g.fill(new RoundRectangle2D.Float(mx - b / 2f - i, my - hoehe / 2f - i + 4, b + 2 * i, hoehe + 2 * i, 8 + i, 8 + i));
		}
		g.drawImage(klein, mx - b / 2, my - hoehe / 2, b, hoehe, null);
	}

	/** Flügelpaar, links gespiegelt. */
	void fluegel(Graphics2D g, String id, BufferedImage bild, int mx, int my, int breite) {
		boolean breit = bild.getWidth() >= bild.getHeight() * 1.6;   // 3D-Flügel sind 2:1
		int b = breit ? breite / 2 : breite * 3 / 8;
		int h = b * bild.getHeight() / bild.getWidth();
		BufferedImage klein = fertig.computeIfAbsent("fluegel:" + id + ":" + breite,
				k -> bild.getWidth() <= b * FEIN ? bild : verkleinert(bild, b * FEIN, h * FEIN));
		Object alt = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, klein == bild
				? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(klein, mx + 1, my - h / 2, b, h, null);
		g.drawImage(klein, mx - 1, my - h / 2, -b, h, null);
		if (alt != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, alt);
	}

	/** Dein Kopf mit dem Hut – das echte 3D-Modell, einmal gezeichnet und gemerkt. */
	void hut(Graphics2D g, String id, int x, int y, int b, int h) {
		BufferedImage bild = fertig.computeIfAbsent("hut:" + id + ":" + b + "x" + h, k -> {
			BufferedImage aus = new BufferedImage(b * FEIN, h * FEIN, BufferedImage.TYPE_INT_ARGB);
			Graphics2D f = NeonUI.glatt(aus.createGraphics());
			f.scale(FEIN, FEIN);
			f.clipRect(0, 0, b, h);
			double massstab = h / 19.5;
			kopf.setHut(id);
			kopf.zeichne(f, b / 2.0, h + 22.6 * massstab, massstab, -0.55, 0.22, 2.4);
			f.dispose();
			return aus;
		});
		g.drawImage(bild, x, y, b, h, null);
	}

	/** Bewegte Vorschau: Partikel kreisen, Kill-Effekte platzen auf, Pfeilspuren ziehen vorbei. */
	static void effekt(Graphics2D g, int art, String id, Color farbe, int mx, int my, int radius, double t) {
		if (art == SeiteKosmetik.KILL) {
			double phase = t * 0.55 % 1;
			double weit = 1 - Math.pow(1 - phase, 3);
			int a = (int) (255 * (1 - phase * phase));
			for (int i = 0; i < 12; i++) {
				double w = i * Math.PI / 6 + (i % 2) * 0.2, r = radius * weit * (i % 2 == 0 ? 1 : 0.62);
				teilchen(g, id, mx + Math.cos(w) * r, my + Math.sin(w) * r, i % 2 == 0 ? 1.15 : 0.8, farbe, a, i);
			}
			g.setColor(NeonUI.alpha(farbe, a / 3));
			g.setStroke(new BasicStroke(2f));
			double r = radius * weit * 0.8;
			g.draw(new java.awt.geom.Ellipse2D.Double(mx - r, my - r, 2 * r, 2 * r));
		} else if (art == SeiteKosmetik.SPUR) {
			for (int i = 0; i < 9; i++) {
				double q = (i + t * 2.2 % 1) / 9.0;
				double px = mx + radius * (0.72 - 1.75 * q), py = my - radius * (0.52 - 1.2 * q) + Math.sin(i * 2.1 + Math.floor(t * 2.2) * 2.1) * 5 * q;
				teilchen(g, id, px, py, 1.15 - q * 0.6, farbe, (int) (235 * (1 - q)), i);
			}
			pfeil(g, mx + radius * 0.92, my - radius * 0.66);
		} else {
			for (int i = 0; i < 7; i++) {
				double w = t * 0.9 + i * Math.PI * 2 / 7;
				double tiefe = 0.5 + 0.5 * Math.sin(w);
				teilchen(g, id, mx + Math.cos(w) * radius, my + Math.sin(w) * radius * 0.42 + Math.sin(t * 1.7 + i * 1.9) * radius * 0.30,
						0.75 + 0.5 * tiefe, farbe, (int) (120 + 135 * tiefe), i);
			}
		}
	}

	private static void pfeil(Graphics2D g, double x, double y) {
		AffineTransform alt = g.getTransform();
		g.translate(x, y);
		g.rotate(Math.toRadians(-34));
		g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0x9A7448));
		g.draw(new java.awt.geom.Line2D.Double(-24, 0, -3, 0));
		g.setColor(new Color(0xDCE6F2));
		Path2D p = new Path2D.Double();
		p.moveTo(5, 0); p.lineTo(-5, -4.6); p.lineTo(-2.5, 0); p.lineTo(-5, 4.6); p.closePath();
		g.fill(p);
		g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int i = 0; i < 2; i++) {
			g.draw(new java.awt.geom.Line2D.Double(-22 + i * 4, 0, -26 + i * 4, -4));
			g.draw(new java.awt.geom.Line2D.Double(-22 + i * 4, 0, -26 + i * 4, 4));
		}
		g.setTransform(alt);
	}

	/** Ein einzelnes Teilchen mit weichem Schein. */
	static void teilchen(Graphics2D g, String id, double x, double y, double gross, Color farbe, int a, int nr) {
		if (a <= 2) return;
		AffineTransform alt = g.getTransform();
		g.translate(x, y);
		g.scale(gross, gross);
		g.setPaint(new RadialGradientPaint(0, 0, 11, new float[]{0, 1}, new Color[]{NeonUI.alpha(farbe, a / 2), NeonUI.alpha(farbe, 0)}));
		g.fillRect(-11, -11, 22, 22);
		g.setColor(NeonUI.alpha(farbe, a));
		Path2D p = new Path2D.Double();
		switch (id) {
			case "herzen":
				p.moveTo(0, 6); p.curveTo(-9, -1, -5, -8, 0, -3); p.curveTo(5, -8, 9, -1, 0, 6);
				g.fill(p);
				break;
			case "noten":
				g.fill(new java.awt.geom.Ellipse2D.Double(-5, 2, 5, 4));
				g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				p.moveTo(-0.8, 4); p.lineTo(-0.8, -6); p.lineTo(nr % 2 == 0 ? 3.5 : 5, nr % 2 == 0 ? -2.5 : -7);
				if (nr % 2 != 0) { p.lineTo(5, 2.4); }
				g.draw(p);
				if (nr % 2 != 0) g.fill(new java.awt.geom.Ellipse2D.Double(0.8, 1, 5, 4));
				break;
			case "flammen":
			case "seelen":
				flamme(p, 1);
				g.fill(p);
				p = new Path2D.Double();
				flamme(p, 0.52);
				g.setColor(new Color(255, 255, 255, a * 3 / 4));
				g.translate(0, 2.4);
				g.fill(p);
				break;
			case "kirsche":
				g.rotate(nr * 0.9);
				p.moveTo(-5, 0); p.curveTo(-3, -5, 4, -4, 5.5, -1); p.lineTo(4, 0); p.lineTo(5.5, 1.4); p.curveTo(3, 4, -3, 4, -5, 0);
				g.fill(p);
				break;
			case "blitz":
				p.moveTo(1.5, -7); p.lineTo(-4, 1); p.lineTo(-0.6, 1); p.lineTo(-1.8, 7); p.lineTo(4, -1.6); p.lineTo(0.6, -1.6); p.closePath();
				g.fill(p);
				break;
			case "komet":
				g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.setPaint(new java.awt.GradientPaint(-8, 6, NeonUI.alpha(farbe, 0), 2, -2, NeonUI.alpha(farbe, a)));
				g.draw(new java.awt.geom.Line2D.Double(-8, 6, 2, -2));
				g.setColor(NeonUI.alpha(farbe, a));
				g.fill(new java.awt.geom.Ellipse2D.Double(0, -5, 5, 5));
				break;
			case "zauber":
				g.setColor(NeonUI.alpha(farbe, a / 2));
				g.fill(new java.awt.geom.Ellipse2D.Double(-7, -4, 10, 8));
				g.fill(new java.awt.geom.Ellipse2D.Double(-2, -6, 9, 9));
				break;
			case "magie":
			case "totem":
				g.rotate(Math.PI / 4);
				g.fill(new RoundRectangle2D.Double(-3.2, -3.2, 6.4, 6.4, 2, 2));
				break;
			default:   // Funken, Sternenstaub, Feuerwerk: vierzackiger Stern
				for (int i = 0; i < 8; i++) {
					double w = i * Math.PI / 4, r = i % 2 == 0 ? 6.4 : 1.7;
					if (i == 0) p.moveTo(r, 0); else p.lineTo(Math.cos(w) * r, Math.sin(w) * r);
				}
				p.closePath();
				g.fill(p);
		}
		g.setTransform(alt);
	}

	private static void flamme(Path2D p, double s) {
		p.moveTo(0, -8 * s);
		p.curveTo(1.5 * s, -4 * s, 5.5 * s, -2 * s, 5 * s, 2.5 * s);
		p.curveTo(4.5 * s, 7 * s, -4.5 * s, 7 * s, -5 * s, 2.5 * s);
		p.curveTo(-5 * s, 0, -2 * s, -1.5 * s, 0, -8 * s);
	}

	/** Liniensymbol eines Reiters, gezeichnet in einem Feld von 24 × 24 wie die übrigen Symbole. */
	static void symbol(Graphics2D g, int art, double x, double y, double groesse, Color farbe) {
		AffineTransform alt = g.getTransform();
		g.translate(x, y);
		g.scale(groesse / 24, groesse / 24);
		g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(farbe);
		Path2D p = new Path2D.Double();
		switch (art) {
			case SeiteKosmetik.CAPES:
				p.moveTo(8, 3); p.lineTo(16, 3); p.curveTo(17, 9, 18.5, 15, 20, 20); p.curveTo(17.5, 21.5, 16, 18.6, 14, 20);
				p.curveTo(12.5, 21.2, 11.5, 21.2, 10, 20); p.curveTo(8, 18.6, 6.5, 21.5, 4, 20); p.curveTo(5.5, 15, 7, 9, 8, 3);
				p.moveTo(9.5, 8); p.lineTo(8.8, 14); p.moveTo(14.5, 8); p.lineTo(15.2, 14);
				break;
			case SeiteKosmetik.FLUEGEL:
				for (int s = -1; s <= 1; s += 2) {
					p.moveTo(12 + s * 1.5, 17); p.curveTo(12 + s * 1.5, 9, 12 + s * 5, 5, 12 + s * 10, 5);
					p.curveTo(12 + s * 10.5, 9, 12 + s * 9, 10.5, 12 + s * 7.5, 11); p.curveTo(12 + s * 8, 13.5, 12 + s * 6.5, 14.6, 12 + s * 5, 14.6);
					p.curveTo(12 + s * 5, 16.5, 12 + s * 3.2, 17.4, 12 + s * 1.5, 17);
				}
				break;
			case SeiteKosmetik.HUETE:
				p.moveTo(7, 17); p.lineTo(6, 5); p.lineTo(18, 5); p.lineTo(17, 17);
				p.moveTo(2.5, 16.5); p.curveTo(5, 20, 19, 20, 21.5, 16.5);
				p.moveTo(6.9, 13); p.curveTo(10, 14.4, 14, 14.4, 17.1, 13);
				break;
			case SeiteKosmetik.PARTIKEL:
				for (double[] st : new double[][]{{10, 13, 8}, {18.5, 5.5, 3.6}, {19, 18.5, 2.6}}) {
					p.moveTo(st[0], st[1] - st[2]); p.quadTo(st[0], st[1], st[0] + st[2], st[1]); p.quadTo(st[0], st[1], st[0], st[1] + st[2]);
					p.quadTo(st[0], st[1], st[0] - st[2], st[1]); p.quadTo(st[0], st[1], st[0], st[1] - st[2]);
				}
				break;
			case SeiteKosmetik.KILL:
				p.moveTo(5, 13); p.curveTo(3, 5, 8, 3, 12, 3); p.curveTo(16, 3, 21, 5, 19, 13); p.lineTo(16, 15.5); p.lineTo(16, 20);
				p.lineTo(8, 20); p.lineTo(8, 15.5); p.closePath();
				p.moveTo(9, 10.5); p.lineTo(9, 10.6); p.moveTo(15, 10.5); p.lineTo(15, 10.6); p.moveTo(12, 17.5); p.lineTo(12, 20);
				break;
			default:
				p.moveTo(4, 20); p.lineTo(20, 4); p.moveTo(13, 4); p.lineTo(20, 4); p.lineTo(20, 11);
				p.moveTo(4, 14.5); p.lineTo(4, 20); p.lineTo(9.5, 20);
		}
		g.draw(p);
		g.setTransform(alt);
	}

	/** Verkleinert in Halbschritten – ein einziger großer Schritt würde feine Linien verschlucken. */
	static BufferedImage verkleinert(BufferedImage bild, int b, int h) {
		BufferedImage jetzt = bild;
		int jb = bild.getWidth(), jh = bild.getHeight();
		do {
			jb = Math.max(b, (jb + 1) / 2);
			jh = Math.max(h, (jh + 1) / 2);
			BufferedImage neu = new BufferedImage(jb, jh, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = neu.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.drawImage(jetzt, 0, 0, jb, jh, null);
			g.dispose();
			jetzt = neu;
		} while (jb > b || jh > h);
		return jetzt;
	}

	private static BufferedImage runde(BufferedImage bild, int radius) {
		BufferedImage aus = new BufferedImage(bild.getWidth(), bild.getHeight(), BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = NeonUI.glatt(aus.createGraphics());
		Shape form = new RoundRectangle2D.Float(0, 0, bild.getWidth(), bild.getHeight(), radius, radius);
		g.fill(form);
		g.setComposite(java.awt.AlphaComposite.SrcIn);
		g.drawImage(bild, 0, 0, null);
		g.dispose();
		return aus;
	}
}
