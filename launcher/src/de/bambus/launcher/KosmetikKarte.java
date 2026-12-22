package de.bambus.launcher;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RadialGradientPaint;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/** Ein Kosmetik-Stück als Karte: großes Bild auf farbigem Grund, Name und Zustand. Zeigen probiert es an der Figur an. */
final class KosmetikKarte extends JComponent {

	static final int HOEHE = 158;
	private static final int RUND = 16, BILD_H = 112;

	private final SeiteKosmetik seite;
	private final String id, name;
	private final Color farbe;
	private boolean ueber, ueberLoeschen;

	KosmetikKarte(SeiteKosmetik seite, String[] eintrag) {
		this.seite = seite;
		this.id = eintrag[0];
		this.name = eintrag[1];
		this.farbe = NeonUI.farbe(eintrag[2]);
		setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		MouseAdapter maus = new MouseAdapter() {
			@Override public void mouseEntered(MouseEvent e) { ueber = true; KosmetikKarte.this.seite.zeigeAuf(istNeu() ? null : id); }
			@Override public void mouseExited(MouseEvent e) { ueber = ueberLoeschen = false; KosmetikKarte.this.seite.zeigeAuf(null); }
			@Override public void mouseMoved(MouseEvent e) { ueberLoeschen = istEigen() && loeschKnopf().contains(e.getPoint()); }
			@Override public void mousePressed(MouseEvent e) {
				if (istNeu()) {
					KosmetikKarte.this.seite.oeffneStudio();
				} else if (istEigen() && (SwingUtilities.isRightMouseButton(e) || loeschKnopf().contains(e.getPoint()))) {
					KosmetikKarte.this.seite.loeschen(id, name);
				} else {
					KosmetikKarte.this.seite.waehle(id);
				}
			}
		};
		addMouseListener(maus);
		addMouseMotionListener(maus);
	}

	private boolean istNeu() {
		return SeiteKosmetik.NEU.equals(id);
	}

	private boolean istEigen() {
		return EigeneKosmetik.istEigen(id);
	}

	private Rectangle loeschKnopf() {
		return new Rectangle(getWidth() - 34, 8, 26, 26);
	}

	@Override
	protected void paintComponent(Graphics graphics) {
		Graphics2D g = NeonUI.glatt(graphics);
		int b = getWidth(), h = getHeight(), mx = b / 2;
		boolean aus = ClientEinstellungen.AUS.equals(id);
		boolean aktiv = seite.istAngezogen(id), probe = seite.istAnprobe(id), gesperrt = seite.istGesperrt(id);
		RoundRectangle2D form = new RoundRectangle2D.Float(1, 1, b - 2, h - 2, RUND, RUND);

		g.setColor(ueber ? new Color(0x13203A) : new Color(0x0D1626));
		g.fill(form);
		if (!aus && !istNeu()) {   // Farbe des Stücks als Licht hinter dem Bild
			g.setPaint(new RadialGradientPaint(mx, BILD_H * 0.55f, b * 0.72f, new float[]{0, 1},
					new Color[]{NeonUI.alpha(farbe, ueber ? 105 : 70), NeonUI.alpha(farbe, 0)}));
			g.fill(form);
		}
		bild(g, mx, aus);

		g.setPaint(new GradientPaint(0, BILD_H - 14, new Color(9, 15, 26, 0), 0, BILD_H + 12, new Color(9, 15, 26, 215)));
		g.fill(new RoundRectangle2D.Float(1, BILD_H - 14, b - 2, h - BILD_H + 13, RUND, RUND));

		g.setFont(NeonUI.titel(13));
		g.setColor(NeonUI.TEXT);
		g.drawString(NeonUI.passend(g, Sprache.t(name), b - 24), 12, h - 26);
		zustand(g, h, aktiv, probe, gesperrt, aus);

		if (gesperrt) {
			preis(g, b, h);
		} else if (aktiv) {
			g.setColor(NeonUI.NEON);
			g.fillOval(b - 32, 10, 22, 22);
			NeonUI.icon(g, "haken", b - 28, 14, 14, NeonUI.DUNKEL);
		} else if (istEigen() && ueber) {
			Rectangle r = loeschKnopf();
			g.setColor(ueberLoeschen ? new Color(0xD8435A) : new Color(6, 11, 18, 190));
			g.fill(new RoundRectangle2D.Float(r.x, r.y, r.width, r.height, 10, 10));
			NeonUI.icon(g, "muell", r.x + 6, r.y + 6, 14, NeonUI.TEXT);
		}

		g.setStroke(aktiv || probe ? new BasicStroke(2f)
				: istNeu() ? new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{5, 5}, 0) : new BasicStroke(1.2f));
		g.setColor(aktiv ? NeonUI.NEON : probe ? farbe : new Color(255, 255, 255, ueber ? 95 : istNeu() ? 60 : 26));
		g.draw(form);
		g.dispose();
	}

	private void bild(Graphics2D g, int mx, boolean aus) {
		int my = BILD_H / 2 + 5;
		if (istNeu() || aus) {
			g.setColor(new Color(255, 255, 255, ueber ? 26 : 14));
			g.fillOval(mx - 25, my - 25, 50, 50);
			NeonUI.icon(g, istNeu() ? "plus" : "x", mx - 11, my - 11, 22, istNeu() ? NeonUI.NEON : NeonUI.GRAU);
			return;
		}
		int art = seite.art();
		BufferedImage bild = seite.textur(art, id);
		if (art == SeiteKosmetik.CAPES && bild != null) {
			seite.bilder.umhang(g, id, bild, mx, my - (ueber ? 2 : 0), 92);
		} else if (art == SeiteKosmetik.FLUEGEL && bild != null) {
			seite.bilder.fluegel(g, id, bild, mx, my, getWidth() - 14);
		} else if (art == SeiteKosmetik.HUETE) {
			seite.bilder.hut(g, id, 6, 4, getWidth() - 12, BILD_H - 2);
		} else {
			KosmetikBild.effekt(g, art, id, farbe, mx, my, 34, System.currentTimeMillis() % 3600000 / 1000.0);
		}
	}

	private void zustand(Graphics2D g, int h, boolean aktiv, boolean probe, boolean gesperrt, boolean aus) {
		String text = istNeu() ? "Eigenes Design bauen" : aktiv ? (aus ? "Ausgewählt" : "Angezogen") : gesperrt ? (probe ? "Anprobe" : "Gesperrt")
				: aus ? "Ausziehen" : istEigen() ? "Von dir" : "Anziehen";
		g.setFont(NeonUI.normal(11));
		g.setColor(aktiv ? NeonUI.NEON : ueber || probe ? new Color(0xC3CEDA) : NeonUI.GRAU);
		g.drawString(NeonUI.passend(g, Sprache.t(text), getWidth() - 24), 12, h - 11);
	}

	/** Preis mit Blatt unten rechts – das Bild bleibt ganz frei. */
	private void preis(Graphics2D g, int b, int h) {
		String preis = String.valueOf(seite.preis(id));
		g.setFont(NeonUI.titel(11));
		int x = b - 12 - g.getFontMetrics().stringWidth(preis);
		SeiteQuests.blattSaison(g, x - 11, h - 18, 12);
		g.setColor(NeonUI.TEXT);
		g.drawString(preis, x, h - 11);
	}
}
