package de.bambus.launcher;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.nio.file.Files;

/**
 * Was beide Startseiten können ({@link SeiteStart} und {@link SeiteStartLinks}): SPIELEN mit Status und Fortschritt,
 * die Auswahl des Profils und darunter – beim Herunterscrollen – alle Profile als Karten.
 */
abstract class Startseite extends JPanel {

	/** Hier beginnen „Deine Profile“ – so hoch ist die Startseite selbst. */
	static final int PROFILE_Y = BambusLauncher.HOEHE - BambusLauncher.KOPF;

	/** Pflichthinweis nach den Minecraft-Markenrichtlinien von Mojang. */
	static final String[] PFLICHTHINWEIS = {
			"Kein offizielles Minecraft-Produkt.", "Nicht von Mojang oder Microsoft genehmigt", "oder mit ihnen verbunden.",
	};

	final BambusLauncher l;
	final NeonUI.SpielKnopf spielen = new NeonUI.SpielKnopf("SPIELEN");
	String status = "";
	int prozent, modAnzahl;
	private boolean beschaeftigt;
	private JPopupMenu auswahl;
	private final JPanel profile = new JPanel(null);

	Startseite(BambusLauncher l) {
		super(null);
		this.l = l;
		setOpaque(false);
		spielen.addActionListener(e -> l.spielen());
		add(spielen);
		profile.setOpaque(false);
		add(profile);
	}

	void aktualisiere() {
		modAnzahl = l.mods.modsVon(l.mods.aktivesProfil()).size();
		baue();
		if (l.modsSeite != null) l.modsSeite.fehlendeIconsSuchen();
		if (beschaeftigt) return;
		if (!Files.isDirectory(l.installer.mcOrdner)) {
			status = "Minecraft nicht gefunden – installiere zuerst Minecraft.";
		} else if (!l.installer.bambusPasst()) {
			status = "Profil für Minecraft " + l.installer.version() + " – startet ohne Bambus-Mod.";
		} else if (l.installer.modSchonInstalliert()) {
			status = "System bereit. Klicke auf SPIELEN.";
		} else {
			status = "Erster Start: Alles wird automatisch eingerichtet.";
		}
		repaint();
	}

	/** Baut alles neu auf, was von den Profilen abhängt. */
	abstract void baue();

	/** Legt die Karten aller Profile in dieser Breite unter die Startseite. */
	final void legeProfile(int x, int y, int breite) {
		profile.removeAll();
		int h = ProfilKarte.lege(l, profile, l.mods.profileSortiert(), 0, 0, breite, this::aktualisiere);
		profile.setBounds(x, y, breite, h);
		setPreferredSize(new Dimension(BambusLauncher.INHALT_B - 10, Math.max(2 * PROFILE_Y, y + h + 16)));
		revalidate();
	}

	boolean istBeschaeftigt() {
		return beschaeftigt;
	}

	void beschaeftigt(boolean ja) {
		beschaeftigt = ja;
		spielen.setEnabled(!ja);
		repaint();
	}

	void fortschritt(String text, int p) {
		status = text;
		prozent = p;
		repaint();
	}

	static String pflichthinweis() {
		StringBuilder s = new StringBuilder();
		for (String teil : PFLICHTHINWEIS) s.append(s.length() > 0 ? " " : "").append(Sprache.t(teil));
		return s.toString();
	}

	/** Windows: der Hinweis, wie der Launcher in die Taskleiste kommt – bis man ihn schließt. */
	final boolean tippSichtbar() {
		return BambusLauncher.istWindows() && !l.taskleisteTippGesehen;
	}

	// ============================================================ Profil-Auswahl

	final boolean auswahlOffen() {
		return auswahl != null && auswahl.isVisible();
	}

	/** Liste aller Profile; ein Klick macht das Profil zum aktiven. Sie klappt nach unten auf – oder nach oben, dann ist y ihr Ende. */
	final void zeigeAuswahl(int x, int y, boolean nachOben) {
		if (auswahlOffen()) {
			auswahl.setVisible(false);
			return;
		}
		auswahl = new JPopupMenu();
		auswahl.setBackground(NeonUI.FELD);
		auswahl.setBorder(BorderFactory.createLineBorder(NeonUI.neu ? new Color(0x36414B) : NeonUI.NEON, 1));
		auswahl.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
			@Override public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e) { repaint(); }
			@Override public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e) { spaeterNeuZeichnen(); }
			@Override public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) { spaeterNeuZeichnen(); }
		});
		int breite = 330;
		for (ModVerwaltung.Profil p : l.mods.profileSortiert()) auswahl.add(new AuswahlZeile(p, breite));
		auswahl.add(new AuswahlZeile(null, breite));
		auswahl.show(this, x, nachOben ? y - auswahl.getPreferredSize().height : y);
	}

	private void spaeterNeuZeichnen() {
		javax.swing.SwingUtilities.invokeLater(this::repaint);
	}

	/** Eine Zeile der Profil-Auswahl (p == null: „Profile verwalten“). */
	private final class AuswahlZeile extends JComponent {
		private final ModVerwaltung.Profil p;
		private boolean ueber;

		AuswahlZeile(ModVerwaltung.Profil p, int breite) {
			this.p = p;
			setPreferredSize(new java.awt.Dimension(breite, p == null ? 34 : 50));
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseReleased(MouseEvent e) {
					auswahl.setVisible(false);
					if (AuswahlZeile.this.p == null) {
						l.zeige("mods");
					} else {
						l.modsSeite.waehleAktiv(AuswahlZeile.this.p.id);
						aktualisiere();
					}
				}
			});
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			g.setColor(ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
			g.fillRect(0, 0, b, h);
			if (p == null) {
				g.setColor(NeonUI.LINIE);
				g.fillRect(0, 0, b, 1);
				g.setFont(NeonUI.mono(11));
				g.setColor(ueber ? NeonUI.CYAN : NeonUI.GRAU);
				g.drawString("PROFILE VERWALTEN →", 14, h / 2 + 4);
				g.dispose();
				return;
			}
			boolean aktiv = p.id.equals(l.mods.aktivesProfil());
			if (aktiv) {
				g.setColor(NeonUI.NEON);
				g.fillRect(0, 8, 3, h - 16);
			}
			// Bild der Minecraft-Version (Titelbild zum Release)
			VersionsBild.zeichne(g, p.version, 10, 7, 58, h - 14, 8, this);
			g.setColor(new Color(255, 255, 255, aktiv ? 90 : 36));
			g.setStroke(new BasicStroke(1f));
			g.draw(new RoundRectangle2D.Float(10.5f, 7.5f, 57, h - 15, 8, 8));
			int tx = 78;
			g.setFont(NeonUI.titel(14));
			g.setColor(aktiv ? NeonUI.NEON : NeonUI.TEXT);
			g.drawString(NeonUI.passend(g, p.name, b - tx - 96), tx, 22);
			g.setFont(NeonUI.normal(10));
			g.setColor(NeonUI.GRAU);
			g.drawString(Sprache.t(p.mods + (p.mods == 1 ? " Mod" : " Mods") + (p.mitBambus() ? " · mit Bambus" : " · ohne Bambus")), tx, 38);
			Color farbe = p.mitBambus() ? NeonUI.NEON : NeonUI.CYAN;
			g.setFont(NeonUI.mono(10));
			int vb = g.getFontMetrics().stringWidth(p.version) + 12;
			g.setColor(NeonUI.alpha(farbe, 30));
			g.fillRect(b - vb - 34, (h - 18) / 2, vb, 18);
			g.setColor(farbe);
			NeonUI.zentriert(g, p.version, b - vb - 34, (h - 18) / 2, vb, 18);
			if (aktiv) {
				g.setFont(NeonUI.titel(14));
				g.drawString("✓", b - 22, h / 2 + 5);
			}
			g.dispose();
		}
	}
}
