package de.bambus.launcher;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/** Die Bühne der Garderobe: deine Figur in 3D, darunter die Skin-Suche oder – bei gesperrten Stücken – die Freischalt-Leiste. */
final class KosmetikBuehne extends JPanel {

	private static final int RUND = 20, FUSS = 66;
	private static final double MASSSTAB = 7.4;

	private final SeiteKosmetik seite;
	private final Spielermodell modell;
	private final JTextField name = new JTextField();
	private final Knopf vorne = new Knopf("person", "Von vorne", () -> drehZu(0.35));
	private final Knopf hinten = new Knopf(null, "Von hinten", () -> drehZu(Math.PI * 0.85));
	private final Knopf drehen = new Knopf("wiederholen", "Automatisch drehen", this::schalteDrehen);
	private final Knopf laden = new Knopf("suche", "Skin laden", this::ladeSkin);
	private final KaufLeiste kauf = new KaufLeiste();

	private double yaw = 0.5, pitch = 0.10, zielYaw = Double.NaN;
	private boolean autoDrehen = true;
	private int mausX, mausY;
	private long letzteBewegung;

	private BufferedImage gesicht;
	private String skinName = "…", skinStatus = "";
	private Color licht = NeonUI.NEON;

	KosmetikBuehne(SeiteKosmetik seite, Spielermodell modell) {
		super(null);
		this.seite = seite;
		this.modell = modell;
		setOpaque(false);
		setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
		drehen.an = true;
		name.setOpaque(false);
		name.setBorder(BorderFactory.createEmptyBorder());
		name.setForeground(NeonUI.TEXT);
		name.setCaretColor(NeonUI.NEON);
		name.setFont(NeonUI.normal(13));
		name.addActionListener(e -> ladeSkin());
		add(vorne);
		add(hinten);
		add(drehen);
		add(laden);
		add(name);
		add(kauf);
		kauf.setVisible(false);
		MouseAdapter m = new MouseAdapter() {
			@Override public void mousePressed(MouseEvent e) {
				mausX = e.getX();
				mausY = e.getY();
				zielYaw = Double.NaN;
				letzteBewegung = System.currentTimeMillis();
				requestFocusInWindow();
			}

			@Override public void mouseDragged(MouseEvent e) {
				yaw += (e.getX() - mausX) * 0.012;
				pitch = Math.max(-0.6, Math.min(0.6, pitch + (e.getY() - mausY) * 0.008));
				mausX = e.getX();
				mausY = e.getY();
				letzteBewegung = System.currentTimeMillis();
				repaint();
			}

			@Override public void mouseClicked(MouseEvent e) {
				if (e.getClickCount() == 2) drehZu(yaw + Math.PI);
			}
		};
		addMouseListener(m);
		addMouseMotionListener(m);
	}

	@Override
	public void doLayout() {
		int b = getWidth(), h = getHeight();
		Knopf[] k = {vorne, hinten, drehen};
		for (int i = 0; i < k.length; i++) k[i].setBounds(b - 46, 14 + i * 40, 32, 32);
		name.setBounds(50, h - FUSS + 15, b - 108, 36);
		laden.setBounds(b - 52, h - FUSS + 17, 32, 32);
		kauf.setBounds(0, h - FUSS - 34, b, FUSS + 34);
	}

	// ------------------------------------------------------------ von der Seite gesetzt

	void setzeSkin(SkinLader.Skin s, String status) {
		gesicht = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = gesicht.createGraphics();
		g.drawImage(s.bild, 0, 0, 8, 8, 8, 8, 16, 16, null);
		g.drawImage(s.bild, 0, 0, 8, 8, 40, 8, 48, 16, null);
		g.dispose();
		skinName = s.name;
		skinStatus = status;
		if (!s.standard && name.getText().isEmpty()) name.setText(s.name);
	}

	/** Gesicht des Skins (8 × 8 Pixel). */
	BufferedImage gesicht() {
		return gesicht;
	}

	void setzeStatus(String status) {
		skinStatus = status;
	}

	String status() {
		return skinStatus;
	}

	void setzeName(String text) {
		name.setText(text);
	}

	void setzeLicht(Color farbe) {
		licht = farbe;
	}

	/** Zeigt die Freischalt-Leiste für dieses Stück – oder mit null wieder die Skin-Suche. */
	void biete(String stueck, int preis, int fehlt) {
		boolean an = stueck != null;
		if (an) kauf.setze(stueck, preis, fehlt);
		kauf.setVisible(an);
		name.setVisible(!an);
		laden.setVisible(!an);
		repaint();
	}

	void drehZu(double ziel) {
		// kürzesten Weg nehmen
		double d = ((ziel - yaw) % (2 * Math.PI) + 3 * Math.PI) % (2 * Math.PI) - Math.PI;
		zielYaw = yaw + d;
		letzteBewegung = System.currentTimeMillis();
	}

	private void schalteDrehen() {
		autoDrehen = drehen.an = !autoDrehen;
		letzteBewegung = 0;
	}

	private void ladeSkin() {
		seite.ladeSkin(name.getText().trim());
	}

	// ------------------------------------------------------------ Zeichnen

	private void bewege() {
		if (!Double.isNaN(zielYaw)) {
			yaw += (zielYaw - yaw) * 0.15;
			if (Math.abs(zielYaw - yaw) < 0.005) {
				yaw = zielYaw;
				zielYaw = Double.NaN;
			}
		} else if (autoDrehen && System.currentTimeMillis() - letzteBewegung > 2500) {
			yaw += 0.012;
		}
	}

	@Override
	protected void paintComponent(Graphics graphics) {
		Graphics2D g = NeonUI.glatt(graphics);
		int b = getWidth(), h = getHeight();
		double t = System.currentTimeMillis() % 3600000 / 1000.0;
		bewege();

		RoundRectangle2D form = new RoundRectangle2D.Float(1, 1, b - 2, h - 2, RUND, RUND);
		g.setPaint(new GradientPaint(0, 0, NeonUI.KARTE_HOVER, 0, h, NeonUI.neu ? NeonUI.FELD : new Color(0x070C15)));
		g.fill(form);
		Shape alt = g.getClip();
		NeonUI.schneide(g, form);
		g.setPaint(new RadialGradientPaint(b / 2f, h * 0.42f, b * 0.78f, new float[]{0, 1},
				new Color[]{NeonUI.alpha(licht, 78), NeonUI.alpha(licht, 0)}));
		g.fillRect(0, 0, b, h);

		int fx = b / 2, fy = h - FUSS - 46;
		for (int i = 5; i > 0; i--) {   // weicher Boden statt harter Plattform
			g.setColor(NeonUI.alpha(licht, 13));
			g.fill(new Ellipse2D.Double(fx - 58 - i * 11, fy - 9 - i * 3, 116 + i * 22, 20 + i * 6));
		}
		g.setColor(new Color(0, 0, 0, 90));
		g.fill(new Ellipse2D.Double(fx - 46, fy - 6, 92, 16));
		teilchen(g, fx, fy, t, false);
		modell.zeichne(g, fx, fy, MASSSTAB, yaw, pitch, t);
		teilchen(g, fx, fy, t, true);
		g.setClip(alt);

		kopfzeile(g, b);
		if (!kauf.isVisible()) skinZeile(g, b, h);
		g.setStroke(new BasicStroke(1.2f));
		g.setColor(new Color(255, 255, 255, 30));
		g.draw(form);
		g.dispose();
	}

	private void kopfzeile(Graphics2D g, int b) {
		if (gesicht != null) {
			g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
			Shape alt = g.getClip();
			g.clip(new RoundRectangle2D.Float(16, 16, 32, 32, 9, 9));
			g.drawImage(gesicht, 16, 16, 32, 32, null);
			g.setClip(alt);
		}
		g.setFont(NeonUI.titel(14));
		g.setColor(NeonUI.TEXT);
		g.drawString(NeonUI.passend(g, skinName, b - 120), 58, 30);
		g.setFont(NeonUI.normal(11));
		g.setColor(NeonUI.GRAU);
		g.drawString(NeonUI.passend(g, Sprache.t(skinStatus), b - 112), 58, 46);
	}

	private void skinZeile(Graphics2D g, int b, int h) {
		RoundRectangle2D feld = new RoundRectangle2D.Float(14, h - FUSS + 13, b - 28, 40, 14, 14);
		g.setColor(NeonUI.alpha(NeonUI.HG, 200));
		g.fill(feld);
		g.setStroke(new BasicStroke(1.2f));
		g.setColor(name.isFocusOwner() ? NeonUI.alpha(NeonUI.NEON, 190) : new Color(255, 255, 255, 28));
		g.draw(feld);
		NeonUI.icon(g, "person", 25, h - FUSS + 25, 16, NeonUI.GRAU);
		if (name.getText().isEmpty()) {
			g.setFont(NeonUI.normal(13));
			g.setColor(NeonUI.GRAU);
			g.drawString("Skin von Spieler …", 50, h - FUSS + 38);
		}
	}

	private void teilchen(Graphics2D g, int cx, int fuss, double t, boolean vorne) {
		String id = seite.sichtbar(SeiteKosmetik.PARTIKEL);
		if (ClientEinstellungen.AUS.equals(id)) return;
		Color farbe = SeiteKosmetik.farbeVon(ClientEinstellungen.PARTIKEL, id);
		int anzahl = 18;
		for (int i = vorne ? 0 : 1; i < anzahl; i += 2) {
			double phase = (t * 0.35 + i / (double) anzahl) % 1.0;
			double px = cx + Math.sin(i * 2.3 + t * 1.3) * (66 + (i % 3) * 14);
			KosmetikBild.teilchen(g, id, px, fuss - 10 - phase * 290, 1.1, farbe, (int) (255 * Math.sin(phase * Math.PI)), i);
		}
	}

	// ------------------------------------------------------------ Bauteile

	/** Runder Symbolknopf auf der Bühne. */
	private static final class Knopf extends JComponent {
		private final String symbol;   // null = Umhang (Rückansicht)
		private boolean ueber, an;

		Knopf(String symbol, String hinweis, Runnable klick) {
			this.symbol = symbol;
			setToolTipText(Sprache.t(hinweis));
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; }
				@Override public void mouseExited(MouseEvent e) { ueber = false; }
				@Override public void mousePressed(MouseEvent e) { klick.run(); }
			});
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			g.setColor(an ? NeonUI.alpha(NeonUI.NEON, ueber ? 75 : 45) : new Color(255, 255, 255, ueber ? 42 : 18));
			g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
			Color farbe = an ? NeonUI.NEON : ueber ? NeonUI.TEXT : new Color(0xB8C4D4);
			if (symbol == null) KosmetikBild.symbol(g, SeiteKosmetik.CAPES, getWidth() / 2.0 - 8.5, getHeight() / 2.0 - 8.5, 17, farbe);
			else NeonUI.icon(g, symbol, getWidth() / 2 - 8, getHeight() / 2 - 8, 16, farbe);
			g.dispose();
		}
	}

	/** „Freischalten für 150 Blätter“ – oder der Weg zu den Quests, wenn noch Blätter fehlen. */
	private final class KaufLeiste extends JComponent {
		private String stueck = "";
		private int preis, fehlt;
		private boolean ueberKauf, ueberZu;

		KaufLeiste() {
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			MouseAdapter m = new MouseAdapter() {
				@Override public void mouseMoved(MouseEvent e) { ueberZu = zu(e); ueberKauf = !ueberZu && e.getY() > getHeight() - 58; }
				@Override public void mouseExited(MouseEvent e) { ueberKauf = ueberZu = false; }
				@Override public void mousePressed(MouseEvent e) {
					if (zu(e)) seite.beendeAnprobe();
					else if (e.getY() > getHeight() - 58) {
						if (fehlt > 0) seite.zuDenQuests();
						else seite.schalteFrei();
					}
				}
				private boolean zu(MouseEvent e) { return e.getX() > getWidth() - 48 && e.getY() < 44; }
			};
			addMouseListener(m);
			addMouseMotionListener(m);
		}

		void setze(String stueck, int preis, int fehlt) {
			this.stueck = stueck;
			this.preis = preis;
			this.fehlt = fehlt;
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			g.setColor(NeonUI.alpha(NeonUI.HG, 238));
			g.fill(new RoundRectangle2D.Float(2, 0, b - 4, h - 2, RUND, RUND));
			g.setFont(NeonUI.titel(14));
			g.setColor(NeonUI.TEXT);
			g.drawString(NeonUI.passend(g, Sprache.t(stueck), b - 80), 18, 22);
			g.setFont(NeonUI.normal(11));
			g.setColor(fehlt > 0 ? new Color(0xFFC46B) : NeonUI.GRAU);
			g.drawString(fehlt > 0 ? Sprache.t("Dir fehlen noch") + " " + fehlt + " " + Sprache.t("Blätter")
					: Sprache.t("Nur anprobiert – gehört dir noch nicht"), 18, 37);
			NeonUI.icon(g, "x", b - 34, 13, 15, ueberZu ? NeonUI.TEXT : NeonUI.GRAU);

			RoundRectangle2D form = new RoundRectangle2D.Float(14, h - 53, b - 28, 40, 14, 14);
			boolean kaufbar = fehlt <= 0;
			g.setColor(kaufbar ? (ueberKauf ? NeonUI.NEON : NeonUI.alpha(NeonUI.NEON, 215)) : new Color(255, 255, 255, ueberKauf ? 46 : 26));
			g.fill(form);
			Color schrift = kaufbar ? NeonUI.DUNKEL : NeonUI.TEXT;
			String text = Sprache.t(kaufbar ? "Freischalten" : "Blätter verdienen");
			g.setFont(NeonUI.titel(13));
			int tb = g.getFontMetrics().stringWidth(text), pb = kaufbar ? g.getFontMetrics().stringWidth("" + preis) + 26 : 0;
			int x = (b - tb - pb) / 2;
			g.setColor(schrift);
			g.drawString(text, x, h - 28);
			if (kaufbar) {
				SeiteQuests.blatt(g, x + tb + 15, h - 37, 13, schrift);
				g.setColor(schrift);
				g.drawString("" + preis, x + tb + 26, h - 28);
			}
			g.dispose();
		}
	}
}
