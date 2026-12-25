package de.bambus.launcher;

import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;

/**
 * Ein Profil als große Karte: Bild seiner Minecraft-Version, Name, die Icons seiner Mods und ein Startknopf.
 * Steht auf der Startseite (beim Herunterscrollen) und auf der Seite PROFILE.
 */
final class ProfilKarte extends JComponent {

	private static final int SPALTEN = 3, ABSTAND = 14, HOEHE = 196, RUND = 18, ICON = 24;
	private static final Color DUNKEL = new Color(6, 11, 15);

	private final BambusLauncher l;
	private final ModVerwaltung.Profil p;
	private final List<ModVerwaltung.ModBild> modListe;
	/** Klick auf „Aktivieren“ – danach baut die Seite ihre Karten neu. */
	private final Runnable geaendert;
	private boolean ueber, ueberStart, ueberAktiv;

	private ProfilKarte(BambusLauncher l, ModVerwaltung.Profil p, Runnable geaendert) {
		this.l = l;
		this.p = p;
		this.geaendert = geaendert;
		this.modListe = l.mods.modsVon(p.id);
		setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		MouseAdapter maus = new MouseAdapter() {
			@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
			@Override public void mouseExited(MouseEvent e) { ueber = ueberStart = ueberAktiv = false; repaint(); }
			@Override public void mouseMoved(MouseEvent e) {
				ueberStart = startKnopf().contains(e.getPoint());
				ueberAktiv = !istAktiv() && aktivKnopf().contains(e.getPoint());
				repaint();
			}
			@Override public void mouseClicked(MouseEvent e) {
				if (startKnopf().contains(e.getPoint())) {
					l.modsSeite.spielenMit(ProfilKarte.this.p.id);
				} else if (!istAktiv() && aktivKnopf().contains(e.getPoint())) {
					l.modsSeite.waehleAktiv(ProfilKarte.this.p.id);
					ProfilKarte.this.geaendert.run();
				} else {
					l.oeffneProfil(ProfilKarte.this.p.id);
				}
			}
		};
		addMouseListener(maus);
		addMouseMotionListener(maus);
	}

	/** Legt für jedes Profil eine Karte in das Feld (drei Spalten). Gibt die Unterkante zurück. */
	static int lege(BambusLauncher l, JPanel ziel, List<ModVerwaltung.Profil> profile, int x, int y, int breite, Runnable geaendert) {
		int b = (breite - (SPALTEN - 1) * ABSTAND) / SPALTEN;
		for (int i = 0; i < profile.size(); i++) {
			ProfilKarte k = new ProfilKarte(l, profile.get(i), geaendert);
			k.setBounds(x + (i % SPALTEN) * (b + ABSTAND), y + (i / SPALTEN) * (HOEHE + ABSTAND), b, HOEHE);
			ziel.add(k);
		}
		return y + (profile.size() + SPALTEN - 1) / SPALTEN * (HOEHE + ABSTAND);
	}

	private boolean istAktiv() {
		return p.id.equals(l.mods.aktivesProfil());
	}

	private Rectangle startKnopf() {
		return new Rectangle(getWidth() - 62, getHeight() - 62, 48, 48);
	}

	private Rectangle aktivKnopf() {
		return new Rectangle(getWidth() - 102, 12, 90, 24);
	}

	@Override
	protected void paintComponent(Graphics graphics) {
		Graphics2D g = NeonUI.glatt(graphics);
		int b = getWidth(), h = getHeight();
		boolean aktiv = istAktiv();
		hintergrund(g, b, h);

		RoundRectangle2D rand = new RoundRectangle2D.Float(0.75f, 0.75f, b - 1.5f, h - 1.5f, RUND, RUND);
		g.setStroke(new BasicStroke(1.5f));
		g.setColor(aktiv ? NeonUI.NEON : new Color(255, 255, 255, ueber ? 110 : 40));
		g.draw(rand);

		// oben: Minecraft-Version und aktiv/aktivieren
		g.setFont(NeonUI.normal(12));
		pille(g, p.version, 12, 12, g.getFontMetrics().stringWidth(p.version) + 22, new Color(6, 11, 15, 170), NeonUI.TEXT);
		Rectangle ak = aktivKnopf();
		if (aktiv) {
			pille(g, "✓ Aktiv", ak.x, ak.y, ak.width, NeonUI.alpha(NeonUI.NEON, 225), NeonUI.DUNKEL);
		} else if (ueber) {
			pille(g, "Aktivieren", ak.x, ak.y, ak.width, ueberAktiv ? NeonUI.alpha(NeonUI.NEON, 200) : new Color(6, 11, 15, 190),
					ueberAktiv ? NeonUI.DUNKEL : NeonUI.TEXT);
		}

		// unten: Name, Kurzinfo, Mod-Icons
		int textB = b - 16 - 74;
		g.setFont(NeonUI.titel(19));
		g.setColor(NeonUI.TEXT);
		g.drawString(NeonUI.passend(g, p.name, textB), 16, h - 66);
		g.setFont(NeonUI.normal(11));
		g.setColor(new Color(0xC3CEDA));
		g.drawString(NeonUI.passend(g, SeiteMods.kurzinfo(p, modListe.size()), textB), 16, h - 48);
		modIcons(g, l.icons, modListe, 16, h - 38, ICON, textB);

		start(g, startKnopf());
		g.dispose();
	}

	/** Fertig skaliertes Bild samt Abdunklung – die Startseite zeichnet sich ständig neu, das soll nichts kosten. */
	private BufferedImage fertig;
	private BufferedImage fertigAus;

	private void hintergrund(Graphics2D g, int b, int h) {
		BufferedImage quelle = VersionsBild.bild(p.version, this);
		double s = Math.max(1, g.getTransform().getScaleX());
		int pb = (int) Math.ceil(b * s), ph = (int) Math.ceil(h * s);
		if (fertig == null || fertigAus != quelle || fertig.getWidth() != pb || fertig.getHeight() != ph) {
			fertig = new BufferedImage(pb, ph, BufferedImage.TYPE_INT_ARGB);
			fertigAus = quelle;
			Graphics2D f = NeonUI.glatt(fertig.createGraphics());
			f.scale(pb / (double) b, ph / (double) h);
			RoundRectangle2D form = new RoundRectangle2D.Float(0, 0, b, h, RUND, RUND);
			f.setColor(Color.BLACK);
			f.fill(form);   // glatte Ecken: das Bild füllt danach nur diese Fläche
			f.setComposite(java.awt.AlphaComposite.SrcAtop);
			VersionsBild.zeichne(f, p.version, 0, 0, b, h, 0, null);
			f.setPaint(new GradientPaint(0, h * 0.36f, new Color(6, 11, 15, 0), 0, h * 0.86f, new Color(6, 11, 15, 228)));
			f.fillRect(0, 0, b, h);
			f.dispose();
		}
		g.drawImage(fertig, 0, 0, b, h, null);
		if (ueber) {
			g.setColor(new Color(255, 255, 255, 14));
			g.fill(new RoundRectangle2D.Float(0, 0, b, h, RUND, RUND));
		}
	}

	private void start(Graphics2D g, Rectangle r) {
		Ellipse2D kreis = new Ellipse2D.Float(r.x, r.y, r.width, r.height);
		g.setColor(ueberStart ? NeonUI.NEON : NeonUI.alpha(NeonUI.NEON, ueber ? 215 : 185));
		g.fill(kreis);
		NeonUI.icon(g, "spielen", r.x + 16, r.y + 15, 18, DUNKEL);
	}

	private static void pille(Graphics2D g, String text, int x, int y, int b, Color flaeche, Color schrift) {
		g.setColor(flaeche);
		g.fill(new RoundRectangle2D.Float(x, y, b, 24, 24, 24));
		g.setFont(NeonUI.normal(12));
		g.setColor(schrift);
		NeonUI.zentriert(g, text, x, y, b, 24);
	}

	/** Die Icons der Mods nebeneinander; was nicht in die Breite passt, steht als „+7“ dahinter. */
	static void modIcons(Graphics2D g, ModIcons icons, List<ModVerwaltung.ModBild> mods, int x, int y, int groesse, int breite) {
		int schritt = groesse + 5, passt = Math.max(0, breite / schritt), zeigen = mods.size() <= passt ? mods.size() : Math.max(0, passt - 1);
		for (int i = 0; i < zeigen; i++, x += schritt) {
			ModVerwaltung.ModBild m = mods.get(i);
			BufferedImage bild = m.datei != null ? icons.ausDatei(m.datei) : icons.icon(m.adresse);
			RoundRectangle2D form = new RoundRectangle2D.Float(x, y, groesse, groesse, 7, 7);
			if (bild == null) {   // lädt noch oder hat keins: Anfangsbuchstabe
				g.setColor(new Color(255, 255, 255, 34));
				g.fill(form);
				g.setFont(NeonUI.titel(groesse / 2));
				g.setColor(NeonUI.TEXT);
				NeonUI.zentriert(g, SeiteMods.anfangsbuchstabe(m.titel), x, y, groesse, groesse);
				continue;
			}
			Shape alt = g.getClip();
			NeonUI.schneide(g, form);
			g.drawImage(bild, x, y, groesse, groesse, null);
			g.setClip(alt);
		}
		if (zeigen < mods.size() && passt > 0) {
			g.setFont(NeonUI.normal(Math.max(9, groesse / 2)));
			g.setColor(new Color(0xC3CEDA));
			NeonUI.zentriert(g, "+" + (mods.size() - zeigen), x, y, groesse, groesse);
		}
	}
}
