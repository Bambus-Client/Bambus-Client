package de.bambus.launcher;

import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/** Der vorherige Aufbau ({@link Aufbau}): Leiste links mit Logo, allen Seiten und Versionen – dazu Hintergrund und Kopfzeile. */
final class LeisteLinks extends JPanel {

	static final int BREITE = 224;
	private static final int KOPF = BambusLauncher.KOPF;

	/** {Seite, Name, glattes Symbol, Pixel-Symbol} */
	private static final String[][] SEITEN = {
			{"start", "START", "spielen", "spielen"},
			{"kosmetik", "GARDEROBE", "garderobe", "person"},
			{"mods", "PROFILE", "ebenen", "blitz"},
			{"server", "SERVER", "server", "server"},
			{"neu", "NEUIGKEITEN", "neu", "update"},
			{"quests", "QUESTS", "pokal", "stern"},
			{"meinspiel", "MEIN SPIEL", "kamera", "kamera"},
			{"helfer", "HELFER", "hilfe", "helfer"},
			{"stil", "STYLE MANAGER", "farbe", "textur"},
			{"einstellungen", "EINSTELLUNGEN", "einstellungen", "zahnrad"},
	};

	private final BambusLauncher l;

	LeisteLinks(BambusLauncher l) {
		super(null);
		this.l = l;
		setOpaque(false);
		for (int i = 0; i < SEITEN.length; i++) {
			Eintrag e = new Eintrag(SEITEN[i]);
			e.setBounds(14, 138 + i * 37, BREITE - 28, 34);
			add(e);
		}
	}

	/** „MEIN SPIEL“ → „Mein Spiel“ (neues Design). */
	private static String name(String gross) {
		String t = Sprache.t(gross);
		if (!NeonUI.neu) return t;
		StringBuilder s = new StringBuilder(t.length());
		boolean anfang = true;
		for (char c : t.toCharArray()) {
			s.append(anfang ? Character.toUpperCase(c) : Character.toLowerCase(c));
			anfang = c == ' ' || c == '-';
		}
		return s.toString();
	}

	@Override
	protected void paintComponent(Graphics graphics) {
		Graphics2D g = NeonUI.glatt(graphics);
		int h = getHeight();
		if (NeonUI.neu) {   // dunkles Glas mit feiner Kante
			g.setColor(new Color(6, 12, 16, 175));
			g.fillRect(0, 0, BREITE, h);
			g.setColor(new Color(255, 255, 255, 22));
			g.fillRect(BREITE - 1, 0, 1, h);
			NeonUI.logo(g, 22, 30, 40);
			g.setFont(NeonUI.titel(24));
			g.setColor(NeonUI.TEXT);
			g.drawString("Bambus", 66, 54);
			g.setFont(NeonUI.normal(13));
			g.setColor(NeonUI.GRAU);
			g.drawString("Client", 67, 72);
		} else {
			g.setColor(new Color(0x080C14));
			g.fillRect(0, 0, BREITE, h);
			g.setPaint(new GradientPaint(BREITE - 1, 0, NeonUI.alpha(NeonUI.NEON, 120), BREITE - 1, h, NeonUI.alpha(NeonUI.CYAN, 60)));
			g.fillRect(BREITE - 1, 0, 1, h);
			NeonUI.logo(g, 22, 34, 54);
			g.setFont(NeonUI.titel(30));
			NeonUI.leuchtText(g, "BAMBUS", 64, 66, NeonUI.NEON, 2);
			g.setFont(NeonUI.mono(12));
			g.setColor(NeonUI.CYAN);
			g.drawString("C L I E N T", 66, 86);
			g.setColor(NeonUI.LINIE);
			g.fillRect(20, 112, BREITE - 40, 1);
		}
		versionen(g, h);
		g.dispose();
	}

	/** Unten: Versionen und der Pflichthinweis nach den Minecraft-Markenrichtlinien von Mojang. */
	private void versionen(Graphics2D g, int h) {
		g.setColor(NeonUI.LINIE);
		g.fillRect(20, h - 128, BREITE - 40, 1);
		g.setFont(NeonUI.neu ? NeonUI.normal(11) : NeonUI.mono(10));
		String[][] info = {{"Version", BambusLauncher.VERSION}, {"Minecraft", l.installer.version()}, {"Loader", "Fabric " + Installer.LOADER_VERSION}};
		for (int i = 0; i < info.length; i++) {
			g.setColor(NeonUI.GRAU);
			g.drawString(info[i][0], 24, h - 104 + i * 18);
			g.setColor(NeonUI.TEXT);
			g.drawString(info[i][1], 110, h - 104 + i * 18);
		}
		g.setFont(NeonUI.neu ? NeonUI.normal(9) : new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 9));
		g.setColor(new Color(0x6A7888));
		for (int i = 0; i < Startseite.PFLICHTHINWEIS.length; i++) g.drawString(Startseite.PFLICHTHINWEIS[i], 24, h - 44 + i * 12);
	}

	/** Hintergrund des ganzen Fensters und rechts oben der Name der offenen Seite. */
	static void hintergrund(Graphics2D g, String art, String seite, int b, int h) {
		if (NeonUI.neu) {
			Hintergründe.zeichne(g, art, 0, 0, b, h);
		} else {   // die Leiste bleibt dunkel, daneben buntes Licht in den Ecken
			Shape clip = g.getClip();
			g.clipRect(BREITE, 0, b - BREITE, h);
			Hintergründe.zeichne(g, art, BREITE, 0, b - BREITE, h);
			Hintergründe.eckenLicht(g, BREITE, b - BREITE, h);
			g.setClip(clip);
		}
		g.setColor(NeonUI.alpha(NeonUI.HG, "start".equals(seite) ? 90 : 150));   // damit die Texte auf jedem Bild gut lesbar sind
		g.fillRect(BREITE, 0, b - BREITE, h);
		int x = BREITE + 28;
		if (NeonUI.neu) {
			g.setFont(NeonUI.titel(14));
			g.setColor(NeonUI.TEXT);
		} else {
			g.setFont(NeonUI.mono(11));
			g.setColor(NeonUI.GRAU);
			g.drawString("BAMBUS  //  ", x, 30);
			x += g.getFontMetrics().stringWidth("BAMBUS  //  ");
			g.setColor(NeonUI.NEON);
		}
		for (String[] s : SEITEN) if (s[0].equals(seite)) g.drawString(name(s[1]), x, 30);
		g.setColor(NeonUI.neu ? new Color(255, 255, 255, 18) : NeonUI.LINIE);
		g.fillRect(BREITE, KOPF - 1, b - BREITE, 1);
	}

	/** Fläche eines Knopfs in der Kopfzeile; rand = Farbe der Kante. */
	static void chip(Graphics2D g, int b, int h, boolean ueber, Color rand) {
		g.setColor(ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
		g.fillRoundRect(0, 0, b - 1, h - 1, 14, 14);
		g.setStroke(new BasicStroke(1f));
		g.setColor(rand);
		g.drawRoundRect(0, 0, b - 1, h - 1, 14, 14);
	}

	private final class Eintrag extends JComponent {
		private final String id, titel, symbol, pixel;
		private boolean ueber;

		Eintrag(String[] s) {
			id = s[0];
			titel = s[1];
			symbol = s[2];
			pixel = s[3];
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) { l.zeige(id); }
			});
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			boolean offen = id.equals(l.seite());
			RoundRectangle2D form = new RoundRectangle2D.Float(1, 1, b - 3, h - 3, 12, 12);
			if (offen) {
				if (NeonUI.neu) g.setColor(NeonUI.alpha(NeonUI.NEON, 38));
				else g.setPaint(new GradientPaint(0, 0, NeonUI.alpha(NeonUI.NEON, 50), b, 0, NeonUI.alpha(NeonUI.NEON, 0)));
				g.fill(form);
				g.setColor(NeonUI.NEON);
				g.fillRoundRect(1, 10, 3, h - 20, 3, 3);
			} else if (ueber) {
				g.setColor(new Color(255, 255, 255, 16));
				g.fill(form);
			}
			if (NeonUI.neu) {
				NeonUI.icon(g, symbol, 18, h / 2 - 8, 16, offen ? NeonUI.NEON : ueber ? NeonUI.TEXT : NeonUI.LEISE);
				g.setColor(offen || ueber ? NeonUI.TEXT : NeonUI.LEISE);
				g.setFont(NeonUI.normal(14));
			} else {
				Color farbe = offen ? NeonUI.NEON : ueber ? NeonUI.TEXT : NeonUI.GRAU;
				Symbole.zeichne(g, pixel, 18, h / 2 - 8, 2, farbe);
				g.setColor(farbe);
				g.setFont(NeonUI.mono(13));
			}
			g.drawString(NeonUI.passend(g, name(titel), b - 54), 46, h / 2 + 5);
			g.dispose();
		}
	}
}
