package de.bambus.launcher;

import javax.swing.JComponent;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Locale;

/**
 * Farben aussuchen im Bambus-Look: Farbfläche, Farbton-Leiste, Hex-Code und fertige Farben. Mischt eine
 * oder mehrere Farben in einem Fenster (oben umschaltbar, z. B. die drei Farben des eigenen Themas).
 */
final class Farbmischer extends BambusFenster {

	private static final int B = 580, FLAECHE = 260, LEISTE_X = RAND + FLAECHE + 14, RECHTS = LEISTE_X + 44, RB = B - RAND - RECHTS;

	private final String[] namen;
	private final Color[] vorher, farben;
	private final String hinweis;
	private final int oben;
	private int nr;
	private float ton, saettigung, helligkeit;
	private final JTextField hex = feld("");
	private boolean schreibt;   // das Hex-Feld wird gerade vom Programm gefüllt
	private boolean ok;

	private Farbmischer(Component eltern, String titel, String[] namen, Color[] start, String hinweis) {
		super(eltern, titel);
		this.namen = namen;
		this.hinweis = hinweis;
		vorher = start.clone();
		farben = start.clone();
		oben = namen.length > 1 ? 124 : 66;

		if (namen.length > 1) {
			int abstand = 8, b = (B - 2 * RAND - abstand * (namen.length - 1)) / namen.length;
			for (int i = 0; i < namen.length; i++) {
				Reiter r = new Reiter(i);
				r.setBounds(RAND + i * (b + abstand), 64, b, 44);
				flaeche.add(r);
			}
		}
		Feld f = new Feld();
		f.setBounds(RAND, oben, FLAECHE, FLAECHE);
		flaeche.add(f);
		Leiste l = new Leiste();
		l.setBounds(LEISTE_X, oben, 26, FLAECHE);
		flaeche.add(l);
		hex.setFont(NeonUI.mono(14));
		hex.setBounds(RECHTS, oben + 88, RB, 36);
		hex.getDocument().addDocumentListener(new DocumentListener() {
			@Override public void insertUpdate(DocumentEvent e) { ausHex(); }
			@Override public void removeUpdate(DocumentEvent e) { ausHex(); }
			@Override public void changedUpdate(DocumentEvent e) { ausHex(); }
		});
		hex.addActionListener(e -> bestaetigt());
		flaeche.add(hex);
		Palette p = new Palette();
		p.setBounds(RECHTS, oben + 156, RB, FLAECHE - 156);
		flaeche.add(p);
		waehle(0);
	}

	/** Eine Farbe wählen; null = abgebrochen. */
	static Color waehle(Component eltern, String titel, Color start) {
		Color[] c = mische(eltern, titel, new String[]{titel}, new Color[]{start}, "");
		return c == null ? null : c[0];
	}

	/** Mehrere Farben in einem Fenster mischen; null = abgebrochen. */
	static Color[] mische(Component eltern, String titel, String[] namen, Color[] start, String hinweis) {
		Farbmischer m = new Farbmischer(eltern, titel, namen, start, hinweis);
		int y = m.oben + FLAECHE + 24;
		m.knopf("ÜBERNEHMEN", NeonUI.NEON, B - RAND - 150, y, 150, m::bestaetigt);
		m.knopf("ABBRECHEN", NeonUI.GRAU, B - RAND - 150 - 10 - 130, y, 130, m::dispose);
		m.oeffne(B, y + 38 + 24);
		return m.ok ? m.farben : null;
	}

	@Override
	void bestaetigt() {
		ok = true;
		dispose();
	}

	/** Schaltet auf die Farbe mit dieser Nummer um. */
	private void waehle(int i) {
		nr = i;
		zerlege(farben[i]);
		hexZeigen();
		flaeche.repaint();
	}

	private void zerlege(Color c) {
		float[] w = Color.RGBtoHSB(c.getRed(), c.getGreen(), c.getBlue(), null);
		if (w[1] > 0 && w[2] > 0) ton = w[0];   // Grau und Schwarz haben keinen Farbton – den alten behalten
		saettigung = w[1];
		helligkeit = w[2];
	}

	/** Übernimmt die Stellung von Fläche und Leiste. */
	private void gemischt() {
		farben[nr] = new Color(Color.HSBtoRGB(ton, saettigung, helligkeit));
		hexZeigen();
		flaeche.repaint();
	}

	private void hexZeigen() {
		schreibt = true;
		hex.setText(String.format("#%06X", farben[nr].getRGB() & 0xFFFFFF));
		schreibt = false;
	}

	private void ausHex() {
		String t = hex.getText().trim().replace("#", "").toUpperCase(Locale.ROOT);
		if (schreibt || !t.matches("[0-9A-F]{6}")) return;
		farben[nr] = new Color(Integer.parseInt(t, 16));
		zerlege(farben[nr]);
		flaeche.repaint();
	}

	private static float anteil(int wert, int laenge) {
		return Math.max(0, Math.min(1, wert / (float) (laenge - 1)));
	}

	@Override
	void zeichne(Graphics2D g) {
		// Vorher / nachher
		g.setColor(vorher[nr]);
		g.fillRect(RECHTS, oben + 18, RB / 2, 38);
		g.setColor(farben[nr]);
		g.fillRect(RECHTS + RB / 2, oben + 18, RB - RB / 2, 38);
		g.setStroke(new BasicStroke(1f));
		g.setColor(NeonUI.LINIE);
		g.drawRect(RECHTS, oben + 18, RB - 1, 37);
		g.setFont(NeonUI.mono(10));
		g.setColor(NeonUI.GRAU);
		g.drawString("VORHER", RECHTS, oben + 10);
		g.drawString("NEU", RECHTS + RB / 2, oben + 10);
		g.drawString("HEX-CODE", RECHTS, oben + 80);
		g.drawString("FERTIGE FARBEN", RECHTS, oben + 146);
		g.setFont(NeonUI.passendeSchrift(g, NeonUI.normal(12), hinweis, B - 2 * RAND - 300));
		g.drawString(hinweis, RAND, oben + FLAECHE + 48);
	}

	/** Bauteil, das auf Drücken und Ziehen reagiert. */
	private abstract static class Ziehbar extends JComponent {
		Ziehbar() {
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			MouseAdapter m = new MouseAdapter() {
				@Override public void mousePressed(MouseEvent e) { bei(e.getX(), e.getY()); }
				@Override public void mouseDragged(MouseEvent e) { bei(e.getX(), e.getY()); }
			};
			addMouseListener(m);
			addMouseMotionListener(m);
		}

		abstract void bei(int x, int y);
	}

	/** Farbfläche: nach rechts kräftiger, nach oben heller. */
	private final class Feld extends Ziehbar {
		@Override
		void bei(int x, int y) {
			saettigung = anteil(x, getWidth());
			helligkeit = 1 - anteil(y, getHeight());
			gemischt();
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			g.setPaint(new GradientPaint(0, 0, Color.WHITE, b, 0, new Color(Color.HSBtoRGB(ton, 1, 1))));
			g.fillRect(0, 0, b, h);
			g.setPaint(new GradientPaint(0, 0, new Color(0, 0, 0, 0), 0, h, Color.BLACK));
			g.fillRect(0, 0, b, h);
			int x = Math.round(saettigung * (b - 1)), y = Math.round((1 - helligkeit) * (h - 1));
			g.setColor(farben[nr]);
			g.fillOval(x - 8, y - 8, 16, 16);
			g.setStroke(new BasicStroke(4f));
			g.setColor(new Color(0, 0, 0, 120));
			g.drawOval(x - 8, y - 8, 16, 16);
			g.setStroke(new BasicStroke(2f));
			g.setColor(Color.WHITE);
			g.drawOval(x - 8, y - 8, 16, 16);
			g.dispose();
		}
	}

	/** Leiste mit allen Farbtönen. */
	private final class Leiste extends Ziehbar {
		@Override
		void bei(int x, int y) {
			ton = anteil(y, getHeight());
			gemischt();
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			for (int y = 0; y < h; y++) {
				g.setColor(new Color(Color.HSBtoRGB(y / (float) (h - 1), 1, 1)));
				g.fillRect(4, y, b - 8, 1);
			}
			int y = Math.max(3, Math.min(h - 4, Math.round(ton * (h - 1))));
			g.setColor(new Color(0, 0, 0, 140));
			g.fillRect(0, y - 3, b, 7);
			g.setColor(Color.WHITE);
			g.fillRect(1, y - 2, b - 2, 5);
			g.setColor(new Color(Color.HSBtoRGB(ton, 1, 1)));
			g.fillRect(3, y - 1, b - 6, 3);
			g.dispose();
		}
	}

	/** Zwölf fertige Farben zum Anklicken. */
	private final class Palette extends Ziehbar {
		private static final int SPALTEN = 6, ABSTAND = 6;

		private int seite() { return (getWidth() - ABSTAND * (SPALTEN - 1)) / SPALTEN; }

		@Override
		void bei(int x, int y) {
			int raster = seite() + ABSTAND, spalte = x / raster, i = y / raster * SPALTEN + spalte;
			if (x < 0 || y < 0 || spalte >= SPALTEN || i >= KosmetikStudio.PALETTE.length) return;
			farben[nr] = new Color(KosmetikStudio.PALETTE[i]);
			waehle(nr);
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int s = seite();
			for (int i = 0; i < KosmetikStudio.PALETTE.length; i++) {
				int x = i % SPALTEN * (s + ABSTAND), y = i / SPALTEN * (s + ABSTAND);
				g.setColor(new Color(KosmetikStudio.PALETTE[i]));
				g.fillRoundRect(x, y, s - 1, s - 1, 8, 8);
				g.setColor(new Color(255, 255, 255, 50));
				g.drawRoundRect(x, y, s - 1, s - 1, 8, 8);
			}
			g.dispose();
		}
	}

	/** Umschalter zwischen den Farben, mit Farbprobe. */
	private final class Reiter extends Ziehbar {
		private final int i;

		Reiter(int i) { this.i = i; }

		@Override void bei(int x, int y) { if (nr != i) waehle(i); }

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			g.setColor(nr == i ? NeonUI.alpha(farben[i], 40) : NeonUI.KARTE);
			g.fillRoundRect(0, 0, b - 1, h - 1, 10, 10);
			g.setColor(nr == i ? farben[i] : NeonUI.LINIE);
			g.drawRoundRect(0, 0, b - 1, h - 1, 10, 10);
			g.setColor(farben[i]);
			g.fillRoundRect(10, h / 2 - 9, 18, 18, 6, 6);
			g.setColor(nr == i ? NeonUI.TEXT : NeonUI.GRAU);
			g.setFont(NeonUI.passendeSchrift(g, NeonUI.normal(13), namen[i], b - 46));
			g.drawString(namen[i], 38, (h - g.getFontMetrics().getHeight()) / 2 + g.getFontMetrics().getAscent());
			g.dispose();
		}
	}
}
