package de.bambus.launcher;

import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

final class Fenstergroesse {

	private static final double VERHAELTNIS = BambusLauncher.BREITE / (double) BambusLauncher.HOEHE;
	private static final int MIN_BREITE = BambusLauncher.BREITE * 3 / 4;
	private static final int RAND = 5, ECKE = 20;

	private final BambusLauncher l;
	private final Griff[] griffe = {new Griff(-1, 0, Cursor.W_RESIZE_CURSOR), new Griff(1, 0, Cursor.E_RESIZE_CURSOR),
			new Griff(0, -1, Cursor.N_RESIZE_CURSOR), new Griff(0, 1, Cursor.S_RESIZE_CURSOR),
			new Griff(-1, -1, Cursor.NW_RESIZE_CURSOR), new Griff(1, -1, Cursor.NE_RESIZE_CURSOR),
			new Griff(-1, 1, Cursor.SW_RESIZE_CURSOR), new Griff(1, 1, Cursor.SE_RESIZE_CURSOR)};

	Fenstergroesse(BambusLauncher l) {
		this.l = l;
		for (Griff g : griffe) l.getLayeredPane().add(g, JLayeredPane.PALETTE_LAYER);
		l.getLayeredPane().addComponentListener(new ComponentAdapter() {
			@Override public void componentResized(ComponentEvent e) { verteile(); }
		});
		verteile();
	}

	void zeige(boolean an) {
		for (Griff g : griffe) g.setVisible(an);
	}

	static Dimension zurBreite(double breite, Rectangle schirm) {
		int b = (int) Math.round(Math.min(schirm.width, Math.max(MIN_BREITE, breite)));
		return new Dimension(b, Math.min(schirm.height, (int) Math.round(b / VERHAELTNIS)));
	}

	private void verteile() {
		int b = l.getLayeredPane().getWidth(), h = l.getLayeredPane().getHeight();
		for (Griff g : griffe) {
			boolean ecke = g.quer != 0 && g.hoch != 0;
			int gb = g.quer == 0 ? b - 2 * ECKE : ecke ? ECKE : RAND, gh = g.hoch == 0 ? h - 2 * ECKE : ecke ? ECKE : RAND;
			g.setBounds(g.quer == 0 ? ECKE : g.quer < 0 ? 0 : b - gb, g.hoch == 0 ? ECKE : g.hoch < 0 ? 0 : h - gh, gb, gh);
		}
	}

	private final class Griff extends JComponent {
		final int quer, hoch;
		private Rectangle vorher, schirm;
		private int mausX, mausY;

		Griff(int quer, int hoch, int zeiger) {
			this.quer = quer;
			this.hoch = hoch;
			setCursor(Cursor.getPredefinedCursor(zeiger));
			MouseAdapter m = new MouseAdapter() {
				@Override
				public void mousePressed(MouseEvent e) {
					if (e.getButton() != MouseEvent.BUTTON1) return;
					vorher = l.getBounds();
					schirm = Vollbild.flaeche(l);
					mausX = e.getXOnScreen();
					mausY = e.getYOnScreen();
				}

				@Override
				public void mouseDragged(MouseEvent e) {
					if (vorher != null) l.zieheAuf(neu(e.getXOnScreen() - mausX, e.getYOnScreen() - mausY));
				}

				@Override
				public void mouseReleased(MouseEvent e) {
					if (vorher == null || e.getButton() != MouseEvent.BUTTON1) return;
					vorher = null;
					l.fertigGezogen();
				}
			};
			addMouseListener(m);
			addMouseMotionListener(m);
		}

		private Rectangle neu(int dx, int dy) {
			double ausBreite = vorher.width + quer * dx, ausHoehe = (vorher.height + hoch * dy) * VERHAELTNIS;
			Dimension d = zurBreite(quer == 0 ? ausHoehe : hoch == 0 ? ausBreite : Math.max(ausBreite, ausHoehe), schirm);
			int x = quer < 0 ? vorher.x + vorher.width - d.width : vorher.x, y = hoch < 0 ? vorher.y + vorher.height - d.height : vorher.y;
			x = Math.max(Math.min(schirm.x, vorher.x), Math.min(x, Math.max(schirm.x + schirm.width, vorher.x + vorher.width) - d.width));
			y = Math.max(Math.min(schirm.y, vorher.y), Math.min(y, Math.max(schirm.y + schirm.height, vorher.y + vorher.height) - d.height));
			return new Rectangle(x, y, d.width, d.height);
		}
	}
}
