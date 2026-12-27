package de.bambus.launcher;

import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JToolTip;
import javax.swing.Popup;
import javax.swing.PopupFactory;
import javax.swing.RepaintManager;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;

final class Vollbild {

	private Vollbild() {}

	private static boolean an;

	static boolean an() {
		return an;
	}

	static void setze(boolean wert) {
		an = wert;
	}

	static Rectangle flaeche(Window w) {
		GraphicsConfiguration gc = w.getGraphicsConfiguration();
		Rectangle b = gc.getBounds();
		Insets in = Toolkit.getDefaultToolkit().getScreenInsets(gc);
		return new Rectangle(b.x + in.left, b.y + in.top, b.width - in.left - in.right, b.height - in.top - in.bottom);
	}

	private static Lupe lupeVon(Component c) {
		for (Component p = c; p != null; p = p.getParent()) {
			if (p.getParent() instanceof Lupe && ((Lupe) p.getParent()).wurzel == p) return (Lupe) p.getParent();
		}
		return null;
	}

	static final class Lupe extends JComponent {
		final JComponent wurzel;
		private final Fang fang;
		private int breite, hoehe;
		private final double fest;
		private double f = 1;
		private int dx, dy;

		Lupe(JComponent wurzel) {
			this(wurzel, BambusLauncher.BREITE, BambusLauncher.HOEHE, 0);
		}

		private Lupe(JComponent wurzel, int breite, int hoehe, double fest) {
			this.wurzel = wurzel;
			this.breite = breite;
			this.hoehe = hoehe;
			this.fest = fest;
			fang = new Fang(this);
			setLayout(null);
			setOpaque(fest == 0);
			add(fang);
			add(wurzel);
			Umleitung.installieren();
		}

		@Override
		public void doLayout() {
			if (fest > 0) {
				f = fest;
				dx = (int) Math.round((getWidth() - breite * f) / 2);
				dy = (int) Math.round((getHeight() - hoehe * f) / 2);
			} else if (getWidth() > 0 && getHeight() > 0) {
				f = Math.min(getWidth() / (double) BambusLauncher.BREITE, getHeight() / (double) BambusLauncher.HOEHE);
				breite = Math.max(BambusLauncher.BREITE, (int) Math.ceil(getWidth() / f - 0.01));
				hoehe = Math.max(BambusLauncher.HOEHE, (int) Math.ceil(getHeight() / f - 0.01));
			}
			fang.setBounds(0, 0, getWidth(), getHeight());
			wurzel.setBounds(0, 0, breite, hoehe);
			repaint();
		}

		@Override
		public boolean isOptimizedDrawingEnabled() {
			return false;
		}

		@Override
		public Dimension getPreferredSize() {
			return fest > 0 ? new Dimension((int) Math.ceil(breite * fest), (int) Math.ceil(hoehe * fest)) : super.getPreferredSize();
		}

		@Override
		protected void paintComponent(Graphics g) {
			if (fest > 0) return;
			g.setColor(NeonUI.HG);
			g.fillRect(0, 0, getWidth(), getHeight());
		}

		@Override
		protected void paintChildren(Graphics g) {
			Graphics2D g2 = (Graphics2D) g.create();
			try {
				g2.translate(dx, dy);
				g2.scale(f, f);
				g2.clipRect(0, 0, breite, hoehe);
				g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
				super.paintChildren(g2);
			} finally {
				g2.dispose();
			}
		}

		Point oberflaeche(Point p) {
			return new Point((int) Math.floor((p.x - dx) / f), (int) Math.floor((p.y - dy) / f));
		}

		Rectangle aussen(Rectangle r) {
			int x0 = (int) Math.floor(dx + r.x * f) - 1, y0 = (int) Math.floor(dy + r.y * f) - 1;
			int x1 = (int) Math.ceil(dx + (r.x + r.width) * f) + 1, y1 = (int) Math.ceil(dy + (r.y + r.height) * f) + 1;
			return new Rectangle(x0, y0, x1 - x0, y1 - y0);
		}

		Component vergroessert(Component inhalt) {
			if (inhalt instanceof JToolTip) {
				Dimension d = inhalt.getPreferredSize();
				return new Lupe((JComponent) inhalt, d.width, d.height, f);
			}
			if (inhalt instanceof JPopupMenu && ((JPopupMenu) inhalt).getClientProperty(Lupe.class) == null) {
				JPopupMenu menue = (JPopupMenu) inhalt;
				JPanel innen = new JPanel();
				innen.setOpaque(false);
				innen.setLayout(new BoxLayout(innen, BoxLayout.Y_AXIS));
				for (Component k : menue.getComponents()) innen.add(k);
				Dimension d = innen.getPreferredSize();
				menue.add(new Lupe(innen, d.width, d.height, f));
				menue.putClientProperty(Lupe.class, Boolean.TRUE);
			}
			return inhalt;
		}

		Point aufSchirm(int x, int y) {
			Point s = getLocationOnScreen();
			return new Point(s.x + dx + (int) Math.round((x - s.x) * f), s.y + dy + (int) Math.round((y - s.y) * f));
		}
	}

	static final class Fang extends JComponent {
		private static final int KNOEPFE = InputEvent.BUTTON1_DOWN_MASK | InputEvent.BUTTON2_DOWN_MASK | InputEvent.BUTTON3_DOWN_MASK;
		private final Lupe lupe;
		private Component unter, gedrueckt, losgelassen;

		Fang(Lupe lupe) {
			this.lupe = lupe;
			setOpaque(false);
			setFocusable(false);
			MouseAdapter weiter = new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { weiter(e); }
				@Override public void mouseExited(MouseEvent e) { weiter(e); }
				@Override public void mouseMoved(MouseEvent e) { weiter(e); }
				@Override public void mouseDragged(MouseEvent e) { weiter(e); }
				@Override public void mousePressed(MouseEvent e) { weiter(e); }
				@Override public void mouseReleased(MouseEvent e) { weiter(e); }
				@Override public void mouseClicked(MouseEvent e) { weiter(e); }
				@Override public void mouseWheelMoved(MouseWheelEvent e) { weiter(e); }
			};
			addMouseListener(weiter);
			addMouseMotionListener(weiter);
			addMouseWheelListener(weiter);
		}

		private void weiter(MouseEvent e) {
			Point p = lupe.oberflaeche(e.getPoint());
			switch (e.getID()) {
				case MouseEvent.MOUSE_WHEEL: {
					Component c = SwingUtilities.getDeepestComponentAt(lupe.wurzel, p.x, p.y);
					if (c != null) senden(e, c, p, MouseEvent.MOUSE_WHEEL);
					break;
				}
				case MouseEvent.MOUSE_ENTERED:
					wechsle(ziel(p), e, p);
					break;
				case MouseEvent.MOUSE_MOVED:
					wechsle(ziel(p), e, p);
					if (unter != null) senden(e, unter, p, MouseEvent.MOUSE_MOVED);
					break;
				case MouseEvent.MOUSE_EXITED:
					if (gedrueckt == null) wechsle(null, e, p);
					break;
				case MouseEvent.MOUSE_PRESSED:
					if (gedrueckt == null) gedrueckt = ziel(p);
					if (gedrueckt != null) senden(e, gedrueckt, p, MouseEvent.MOUSE_PRESSED);
					break;
				case MouseEvent.MOUSE_DRAGGED:
					wechsle(ziel(p), e, p);
					if (gedrueckt != null) senden(e, gedrueckt, p, MouseEvent.MOUSE_DRAGGED);
					break;
				case MouseEvent.MOUSE_RELEASED: {
					Component war = gedrueckt;
					if (war != null) senden(e, war, p, MouseEvent.MOUSE_RELEASED);
					if ((e.getModifiersEx() & KNOEPFE) == 0) {
						gedrueckt = null;
						losgelassen = war;
						wechsle(contains(e.getPoint()) ? ziel(p) : null, e, p);
					}
					break;
				}
				case MouseEvent.MOUSE_CLICKED:
					if (losgelassen != null && losgelassen == ziel(p)) senden(e, losgelassen, p, MouseEvent.MOUSE_CLICKED);
					break;
				default:
					break;
			}
			setCursor(unter == null ? Cursor.getDefaultCursor() : unter.getCursor());
		}

		private Component ziel(Point p) {
			Component c = SwingUtilities.getDeepestComponentAt(lupe.wurzel, p.x, p.y);
			while (c != null && c != lupe.wurzel && c.getMouseListeners().length == 0 && c.getMouseMotionListeners().length == 0) {
				c = c.getParent();
			}
			return c;
		}

		private void wechsle(Component neu, MouseEvent e, Point p) {
			if (neu == unter) return;
			if (unter != null) senden(e, unter, p, MouseEvent.MOUSE_EXITED);
			unter = neu;
			if (neu != null) senden(e, neu, p, MouseEvent.MOUSE_ENTERED);
		}

		@SuppressWarnings("deprecation")
		private void senden(MouseEvent e, Component ziel, Point p, int art) {
			Point q = SwingUtilities.convertPoint(lupe.wurzel, p, ziel);
			int tasten = e.getModifiers() | e.getModifiersEx();
			MouseEvent neu;
			if (e instanceof MouseWheelEvent) {
				MouseWheelEvent w = (MouseWheelEvent) e;
				neu = new MouseWheelEvent(ziel, art, w.getWhen(), tasten, q.x, q.y, w.getXOnScreen(), w.getYOnScreen(),
						w.getClickCount(), w.isPopupTrigger(), w.getScrollType(), w.getScrollAmount(), w.getWheelRotation(),
						w.getPreciseWheelRotation());
			} else {
				boolean gleicheArt = art == e.getID();
				neu = new MouseEvent(ziel, art, e.getWhen(), tasten, q.x, q.y, e.getXOnScreen(), e.getYOnScreen(),
						gleicheArt ? e.getClickCount() : 0, gleicheArt && e.isPopupTrigger(), gleicheArt ? e.getButton() : MouseEvent.NOBUTTON);
			}
			ziel.dispatchEvent(neu);
		}
	}

	private static final class Umleitung extends RepaintManager {
		private static boolean installiert;

		static void installieren() {
			if (installiert) return;
			installiert = true;
			RepaintManager.setCurrentManager(new Umleitung());
			PopupFactory.setSharedInstance(new PopupFactory() {
				@Override
				public Popup getPopup(Component besitzer, Component inhalt, int x, int y) {
					Lupe lupe = lupeVon(besitzer);
					if (lupe != null && lupe.isShowing()) {
						Point p = lupe.aufSchirm(x, y);
						x = p.x;
						y = p.y;
						inhalt = lupe.vergroessert(inhalt);
						Rectangle schirm = lupe.getGraphicsConfiguration().getBounds();
						Dimension d = inhalt.getPreferredSize();
						x = Math.max(schirm.x, Math.min(x, schirm.x + schirm.width - d.width));
						y = Math.max(schirm.y, Math.min(y, schirm.y + schirm.height - d.height));
					}
					return super.getPopup(besitzer, inhalt, x, y);
				}
			});
		}

		@Override
		public void addDirtyRegion(JComponent c, int x, int y, int w, int h) {
			Lupe lupe = lupeVon(c);
			if (lupe == null || w <= 0 || h <= 0) {
				super.addDirtyRegion(c, x, y, w, h);
				return;
			}
			Rectangle r = SwingUtilities.convertRectangle(c, new Rectangle(x, y, Math.min(w, 1 << 16), Math.min(h, 1 << 16)), lupe.wurzel);
			r = r.intersection(new Rectangle(0, 0, lupe.breite, lupe.hoehe));
			if (r.isEmpty()) return;
			Rectangle a = lupe.aussen(r);
			super.addDirtyRegion(lupe, a.x, a.y, a.width, a.height);
		}
	}
}
