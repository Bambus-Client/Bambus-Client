package de.bambus.launcher;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Meldungen, Fragen und kurze Eingaben im Bambus-Look – statt der weißen Standardfenster von Java.
 * Alle Texte kommen schon übersetzt an; nur die Knöpfe übersetzt der Launcher beim Zeichnen.
 */
final class Meldung extends BambusFenster {

	enum Art { INFO, FERTIG, FRAGE, WARNUNG, FEHLER }

	private static final int B = 600, TEXT_X = 96, ZEILE = 22, MAX_TEXT = 340, MAX_KOPF = 64;
	private static final Color GELB = new Color(0xFFC846), ROT = new Color(0xFF5C6C);

	private final Art art;
	private String kopf = "";
	private boolean ok;

	private Meldung(Component eltern, String titel, Art art) {
		super(eltern, titel);
		this.art = art;
		farbe = art == Art.WARNUNG ? GELB : art == Art.FEHLER ? ROT : art == Art.FRAGE && !NeonUI.neu ? NeonUI.CYAN : NeonUI.NEON;
	}

	/** Hinweis mit einem OK-Knopf. */
	static void zeige(Component eltern, String text, String titel, Art art) {
		new Meldung(eltern, titel, art).starte(text, null, "OK", null);
	}

	/** Frage mit zwei Knöpfen; true nur, wenn der erste gedrückt wurde. Texte der Knöpfe auf Deutsch. */
	static boolean frage(Component eltern, String text, String titel, String ja, String nein) {
		return frage(eltern, text, titel, ja, nein, Art.FRAGE);
	}

	static boolean frage(Component eltern, String text, String titel, String ja, String nein, Art art) {
		Meldung m = new Meldung(eltern, titel, art);
		m.starte(text, null, ja, nein);
		return m.ok;
	}

	/** Kurze Eingabe; null = abgebrochen. */
	static String eingabe(Component eltern, String text, String titel, String vorschlag) {
		Meldung m = new Meldung(eltern, titel, Art.FRAGE);
		JTextField feld = feld(vorschlag);
		feld.setPreferredSize(new Dimension(0, 38));
		feld.selectAll();
		feld.addActionListener(e -> m.bestaetigt());
		m.starte(text, feld, "ÜBERNEHMEN", "ABBRECHEN");
		return m.ok ? feld.getText() : null;
	}

	/** Längerer Text (z. B. ein Absturzbericht) zum Lesen und Kopieren. */
	static void bericht(Component eltern, String titel, String inhalt) {
		Meldung m = new Meldung(eltern, titel, Art.INFO);
		JTextArea t = new JTextArea(inhalt);
		t.setEditable(false);
		t.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
		t.setForeground(NeonUI.TEXT);
		t.setBackground(NeonUI.FELD);
		t.setCaretColor(NeonUI.NEON);
		t.setSelectionColor(NeonUI.alpha(NeonUI.NEON, 90));
		t.setSelectedTextColor(NeonUI.TEXT);
		t.setLineWrap(true);
		t.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
		t.setCaretPosition(0);
		int b = 880, h = 560;
		JScrollPane sp = SeiteMods.scroll(t, RAND, 64, b - 2 * RAND, h - 64 - 78);
		m.flaeche.add(sp);
		m.knopf("SCHLIESSEN", m.farbe, b - RAND - 150, h - 58, 150, m::dispose);
		m.oeffne(b, h);
	}

	@Override
	void bestaetigt() {
		ok = true;
		dispose();
	}

	/** Baut das Fenster passend zur Textlänge auf und zeigt es. */
	private void starte(String text, JComponent eingabe, String ja, String nein) {
		// „Alles bereit!“ + Leerzeile + Erklärung: der erste Absatz wird zur Überschrift
		int absatz = text.indexOf("\n\n"), y = 66;
		if (absatz > 0 && absatz <= MAX_KOPF && text.indexOf('\n') == absatz) {
			kopf = text.substring(0, absatz);
			text = text.substring(absatz + 2);
			y = 106;
		}
		Textblock block = new Textblock(text.trim(), B - TEXT_X - RAND - 10);
		int voll = block.getPreferredSize().height, th = Math.min(voll, MAX_TEXT);
		if (kopf.isEmpty() && th < 44) {   // kurzer Text mittig neben dem Symbol
			block.oben = (44 - th) / 2;
			th = 44;
		}
		flaeche.add(SeiteMods.scroll(block, TEXT_X, y, B - TEXT_X - RAND, th));
		y += th + 18;
		if (eingabe != null) {
			eingabe.setBounds(TEXT_X, y, B - TEXT_X - RAND, eingabe.getPreferredSize().height);
			flaeche.add(eingabe);
			zuerst = eingabe;
			y += eingabe.getHeight() + 18;
		}
		y += 6;
		int kb = Math.max(130, breite(ja)), x = B - RAND - kb;
		knopf(ja, farbe, x, y, kb, this::bestaetigt);
		if (nein != null) {
			int nb = Math.max(130, breite(nein));
			knopf(nein, NeonUI.GRAU, x - 10 - nb, y, nb, this::dispose);
		}
		oeffne(B, y + 38 + 24);
	}

	private int breite(String knopf) {
		return flaeche.getFontMetrics(NeonUI.mono(12)).stringWidth(Sprache.t(knopf)) + 36;
	}

	@Override
	void zeichne(Graphics2D g) {
		int x = RAND, y = 66, d = 44;
		g.setColor(NeonUI.alpha(farbe, 30));
		g.fillOval(x, y, d, d);
		g.setStroke(new BasicStroke(1.5f));
		g.setColor(NeonUI.alpha(farbe, 170));
		g.drawOval(x, y, d, d);
		g.setColor(farbe);
		g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		int mx = x + d / 2, my = y + d / 2;
		if (art == Art.FERTIG) {
			Path2D haken = new Path2D.Float();
			haken.moveTo(mx - 8, my + 1);
			haken.lineTo(mx - 2, my + 7);
			haken.lineTo(mx + 9, my - 6);
			g.draw(haken);
		} else if (art == Art.FEHLER) {
			g.drawLine(mx - 7, my - 7, mx + 7, my + 7);
			g.drawLine(mx + 7, my - 7, mx - 7, my + 7);
		} else if (art == Art.FRAGE) {
			g.setFont(NeonUI.titel(24));
			NeonUI.zentriert(g, "?", x, y, d, d);
		} else {
			int s = art == Art.WARNUNG ? 1 : -1;   // „i“ ist ein umgedrehtes „!“
			g.drawLine(mx, my - 9 * s, mx, my + 2 * s);
			g.fillOval(mx - 2, my + 9 * s - 2, 4, 4);
		}
		if (!kopf.isEmpty()) {
			g.setFont(NeonUI.passendeSchrift(g, NeonUI.titel(22), kopf, B - TEXT_X - RAND));
			NeonUI.leuchtText(g, kopf, TEXT_X, 92, NeonUI.TEXT, 1);
		}
	}

	/** Mehrzeiliger Text, an Wortgrenzen umgebrochen. */
	private static final class Textblock extends JComponent {
		private final List<String> zeilen = new ArrayList<>();
		private int oben;

		Textblock(String text, int breite) {
			setFont(NeonUI.normal(14));
			FontMetrics fm = getFontMetrics(getFont());
			for (String absatz : text.split("\n", -1)) umbrechen(absatz, fm, breite);
			setPreferredSize(new Dimension(breite, zeilen.size() * ZEILE + 4));
		}

		private void umbrechen(String absatz, FontMetrics fm, int breite) {
			StringBuilder z = new StringBuilder();
			for (String wort : absatz.split(" ")) {
				if (z.length() > 0 && fm.stringWidth(z + " " + wort) > breite) {
					zeilen.add(z.toString());
					z.setLength(0);
				}
				if (z.length() > 0) z.append(' ');
				z.append(wort);
				while (fm.stringWidth(z.toString()) > breite) {   // ein Wort allein zu lang (Dateipfade)
					int n = z.length() - 1;
					while (n > 1 && fm.stringWidth(z.substring(0, n)) > breite) n--;
					zeilen.add(z.substring(0, n));
					z.delete(0, n);
				}
			}
			zeilen.add(z.toString());
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			g.setFont(getFont());
			g.setColor(new Color(0xC3D0E2));
			int y = oben + 16;
			for (String z : zeilen) {
				g.drawString(z, 0, y);
				y += ZEILE;
			}
			g.dispose();
		}
	}
}
