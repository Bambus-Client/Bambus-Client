package de.bambus.launcher;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Startseite über dem Bild: links groß das aktive Profil mit SPIELEN, unten die Profile als Reihe von Kacheln –
 * darunter (herunterscrollen) alle Profile als Karten.
 */
final class SeiteStart extends JPanel {

	/** Hier beginnen „Deine Profile“ – so hoch ist die Startseite selbst. */
	static final int PROFILE_Y = BambusLauncher.HOEHE - BambusLauncher.KOPF;
	private static final int X = 64, B = BambusLauncher.BREITE - 2 * X;
	private static final int TITEL_Y = 176, KNOPF_Y = 232, KNOPF_H = 54, STATUS_Y = KNOPF_Y + KNOPF_H + 32;
	private static final int REIHE_H = 122, REIHE_Y = PROFILE_Y - REIHE_H - 52, KACHELN = 4, ABSTAND = 14;

	private final BambusLauncher l;
	private final NeonUI.SpielKnopf spielen = new NeonUI.SpielKnopf("SPIELEN");
	/** ▾ neben SPIELEN: Profil zum Spielen auswählen. */
	private final ProfilPfeil pfeil = new ProfilPfeil();
	private JPopupMenu auswahl;

	private String status = "";
	private int prozent = 0;
	private boolean beschaeftigt = false;

	/** Kacheln der Reihe unten und die Karten aller Profile. */
	private final JPanel reihe = new JPanel(null), profile = new JPanel(null);
	private int modAnzahl;
	private final Rectangle tipp = new Rectangle(X, 22, 660, 40);
	private final Rectangle tippZu = new Rectangle(tipp.x + tipp.width - 34, tipp.y + 6, 28, 28);
	private boolean ueberTippZu;

	SeiteStart(BambusLauncher l) {
		this.l = l;
		setOpaque(false);
		setLayout(null);

		spielen.setFont(NeonUI.titel(20));
		spielen.setBounds(X - 6, KNOPF_Y - 6, 212 + 13, KNOPF_H + 13);   // rundum Platz für den Schatten des Knopfs
		spielen.setToolTipText("Anmeldung nur über dein Microsoft-Konto im offiziellen Minecraft Launcher – Bambus sieht nie dein Passwort.");
		spielen.addActionListener(e -> l.spielen());
		add(spielen);
		pfeil.setBounds(X + 212 + 6, KNOPF_Y, 48, KNOPF_H);
		add(pfeil);
		ModsKnopf modsKnopf = new ModsKnopf();
		modsKnopf.setBounds(X + 212 + 6 + 48 + 6, KNOPF_Y, KNOPF_H, KNOPF_H);
		add(modsKnopf);

		reihe.setOpaque(false);
		reihe.setBounds(X, REIHE_Y, B, REIHE_H);
		add(reihe);
		NeonUI.UmrissKnopf neu = new NeonUI.UmrissKnopf("+ NEUES PROFIL", NeonUI.NEON);
		neu.setBounds(X + B - 160, PROFILE_Y + 30, 160, 36);
		neu.addActionListener(e -> l.modsSeite.neuesProfil());
		add(neu);
		profile.setOpaque(false);
		add(profile);

		MouseAdapter maus = new MouseAdapter() {
			@Override
			public void mouseMoved(MouseEvent e) {
				boolean ueber = tippSichtbar() && tippZu.contains(e.getPoint());
				if (ueber == ueberTippZu) return;
				ueberTippZu = ueber;
				setCursor(Cursor.getPredefinedCursor(ueber ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
				repaint();
			}

			@Override
			public void mouseClicked(MouseEvent e) {
				if (tippSichtbar() && tippZu.contains(e.getPoint())) {
					l.tippAusblenden();
					repaint();
				}
			}
		};
		addMouseListener(maus);
		addMouseMotionListener(maus);
		aktualisiere();
	}

	void aktualisiere() {
		baueProfile();
		if (beschaeftigt) {
			return;
		}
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

	private void baueProfile() {
		modAnzahl = l.mods.modsVon(l.mods.aktivesProfil()).size();
		baueReihe();
		profile.removeAll();
		int h = ProfilKarte.lege(l, profile, l.mods.profileSortiert(), 0, 0, B, this::aktualisiere);
		profile.setBounds(X, PROFILE_Y + 92, B, h);
		setPreferredSize(new java.awt.Dimension(BambusLauncher.BREITE - 10, Math.max(2 * PROFILE_Y, PROFILE_Y + 92 + h + 16)));
		revalidate();
		if (l.modsSeite != null) l.modsSeite.fehlendeIconsSuchen();
	}

	/** Die ersten Profile (das aktive ist immer dabei), bei wenigen dazu „Neues Profil“, rechts der Weg zu allen. */
	private void baueReihe() {
		List<ModVerwaltung.Profil> alle = l.mods.profileSortiert(), gezeigt = new ArrayList<>(alle.subList(0, Math.min(KACHELN, alle.size())));
		boolean aktivDabei = false;
		for (ModVerwaltung.Profil p : gezeigt) aktivDabei |= p.id.equals(l.mods.aktivesProfil());
		if (!aktivDabei) gezeigt.set(gezeigt.size() - 1, l.mods.profil(l.mods.aktivesProfil()));
		reihe.removeAll();
		int b = (B - REIHE_H - KACHELN * ABSTAND) / KACHELN;
		for (int i = 0; i < gezeigt.size(); i++) {
			ProfilKachel k = new ProfilKachel(gezeigt.get(i));
			k.setBounds(i * (b + ABSTAND), 0, b, REIHE_H);
			reihe.add(k);
		}
		if (gezeigt.size() < KACHELN) {
			WegKachel neu = new WegKachel("plus", "Neues Profil", () -> l.modsSeite.neuesProfil());
			neu.setBounds(gezeigt.size() * (b + ABSTAND), 0, b, REIHE_H);
			reihe.add(neu);
		}
		WegKachel mehr = new WegKachel("runter", "Alle Profile", () -> l.scrolleStart(PROFILE_Y));
		mehr.setBounds(B - REIHE_H, 0, REIHE_H, REIHE_H);
		reihe.add(mehr);
	}

	boolean istBeschaeftigt() {
		return beschaeftigt;
	}

	void beschaeftigt(boolean ja) {
		beschaeftigt = ja;
		spielen.setEnabled(!ja);
		pfeil.setEnabled(!ja);
		repaint();
	}

	void fortschritt(String text, int p) {
		status = text;
		prozent = p;
		repaint();
	}

	// ============================================================ Profil-Auswahl

	private boolean auswahlOffen() {
		return auswahl != null && auswahl.isVisible();
	}

	/** Liste aller Profile unter dem SPIELEN-Knopf; ein Klick macht das Profil zum aktiven. */
	private void zeigeAuswahl() {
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
		for (ModVerwaltung.Profil p : l.mods.profileSortiert()) {
			auswahl.add(new AuswahlZeile(p, breite));
		}
		auswahl.add(new AuswahlZeile(null, breite));
		auswahl.show(this, X, KNOPF_Y + KNOPF_H + 6);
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

	// ============================================================ Bauteile

	/** Pfeil neben SPIELEN: öffnet die Profil-Auswahl. */
	private final class ProfilPfeil extends NeonUI.Knopf {

		ProfilPfeil() {
			super("");
			setToolTipText("Profil zum Spielen auswählen");
			addActionListener(e -> zeigeAuswahl());
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			glas(g, new RoundRectangle2D.Float(0.5f, 0.5f, b - 1, h - 1, 18, 18), ueber || auswahlOffen());
			if (auswahlOffen()) g.rotate(Math.PI, b / 2.0, h / 2.0);
			NeonUI.icon(g, "runter", (b - 18) / 2, (h - 18) / 2, 18, isEnabled() ? NeonUI.TEXT : NeonUI.GRAU);
			g.dispose();
		}
	}

	/** Öffnet das aktive Profil mit seinen Mods. */
	private final class ModsKnopf extends NeonUI.Knopf {

		ModsKnopf() {
			super("");
			setToolTipText("Mods und Version dieses Profils einstellen");
			addActionListener(e -> l.oeffneProfil(l.mods.aktivesProfil()));
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			glas(g, new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, 18, 18), ueber);
			NeonUI.icon(g, "einstellungen", (getWidth() - 20) / 2, (getHeight() - 20) / 2, 20, NeonUI.TEXT);
			g.dispose();
		}
	}

	/** Durchscheinende dunkle Fläche für Bauteile, die direkt auf dem Bild liegen. */
	private static void glas(Graphics2D g, RoundRectangle2D form, boolean ueber) {
		g.setColor(NeonUI.alpha(ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE, 205));
		g.fill(form);
		g.setStroke(new BasicStroke(1f));
		g.setColor(new Color(255, 255, 255, ueber ? 70 : 36));
		g.draw(form);
	}

	/** Ein Profil in der Reihe: Bild seiner Minecraft-Version und Name. Klick wählt es zum Spielen. */
	private final class ProfilKachel extends JComponent {
		private final ModVerwaltung.Profil p;
		private boolean ueber;

		ProfilKachel(ModVerwaltung.Profil p) {
			this.p = p;
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			setToolTipText("Mit diesem Profil spielen");
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) {
					if (beschaeftigt || p.id.equals(l.mods.aktivesProfil())) return;
					l.modsSeite.waehleAktiv(p.id);
					aktualisiere();
				}
			});
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			boolean aktiv = p.id.equals(l.mods.aktivesProfil());
			RoundRectangle2D form = new RoundRectangle2D.Float(1, 1, b - 2, h - 2, 16, 16);
			VersionsBild.zeichne(g, p.version, 1, 1, b - 2, h - 2, 16, this);
			if (!aktiv && !ueber) {
				g.setColor(NeonUI.alpha(NeonUI.HG, 90));
				g.fill(form);
			}
			g.setPaint(new GradientPaint(0, h * 0.35f, new Color(6, 11, 15, 0), 0, h, new Color(6, 11, 15, 225)));
			g.fill(form);
			g.setStroke(new BasicStroke(aktiv ? 2f : 1f));
			g.setColor(aktiv ? NeonUI.NEON : new Color(255, 255, 255, ueber ? 110 : 40));
			g.draw(form);
			g.setFont(NeonUI.titel(16));
			g.setColor(Color.WHITE);
			g.drawString(NeonUI.passend(g, p.name, b - 28), 14, h - 30);
			g.setFont(NeonUI.normal(12));
			g.setColor(new Color(0xC3CEDA));
			g.drawString(p.version, 14, h - 13);
			g.dispose();
		}
	}

	/** Kachel mit Symbol, die woanders hinführt. */
	private static final class WegKachel extends JComponent {
		private final String symbol, text;
		private boolean ueber;

		WegKachel(String symbol, String text, Runnable klick) {
			this.symbol = symbol;
			this.text = text;
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) { klick.run(); }
			});
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			glas(g, new RoundRectangle2D.Float(0.5f, 0.5f, b - 1, h - 1, 16, 16), ueber);
			NeonUI.icon(g, symbol, b / 2 - 11, h / 2 - 24, 22, NeonUI.TEXT);
			g.setFont(NeonUI.normal(13));
			g.setColor(ueber ? NeonUI.TEXT : NeonUI.LEISE);
			g.setFont(NeonUI.passendeSchrift(g, g.getFont(), Sprache.t(text), b - 12));
			NeonUI.zentriert(g, text, 0, h / 2 + 10, b, 20);
			g.dispose();
		}
	}

	// ============================================================ Zeichnen

	@Override
	protected void paintComponent(Graphics graphics) {
		Graphics2D g = NeonUI.glatt(graphics);
		ModVerwaltung.Profil aktiv = l.mods.profil(l.mods.aktivesProfil());
		g.setFont(NeonUI.titel(56));
		g.setColor(Color.WHITE);
		g.drawString(NeonUI.passend(g, aktiv.name, 760), X - 2, TITEL_Y);
		g.setFont(NeonUI.normal(16));
		g.setColor(NeonUI.alpha(NeonUI.TEXT, 215));
		g.drawString("Minecraft " + aktiv.version + "  ·  Fabric  ·  " + modAnzahl + (modAnzahl == 1 ? " Mod" : " Mods") + "  ·  "
				+ Sprache.t(aktiv.mitBambus() ? "mit Bambus Client" : "ohne Bambus Client"), X, TITEL_Y + 32);

		g.setFont(NeonUI.normal(14));
		g.setColor(NeonUI.alpha(NeonUI.TEXT, 215));
		g.drawString(NeonUI.passend(g, status, 620), X, STATUS_Y);
		if (prozent > 0) {
			int breite = 326;
			g.setColor(new Color(255, 255, 255, 40));
			g.fillRoundRect(X, STATUS_Y + 14, breite, 6, 6, 6);
			g.setColor(NeonUI.NEON);
			g.fillRoundRect(X, STATUS_Y + 14, breite * prozent / 100, 6, 6, 6);
			g.setFont(NeonUI.normal(12));
			g.drawString(prozent + "%", X + breite + 10, STATUS_Y + 21);
		}
		if (tippSichtbar()) taskleistenTipp(g);
		fusszeile(g);

		g.setFont(NeonUI.titel(28));
		g.setColor(NeonUI.TEXT);
		g.drawString("Deine Profile", X, PROFILE_Y + 50);
		g.setFont(NeonUI.normal(13));
		g.setColor(NeonUI.LEISE);
		g.drawString("Klick auf ein Profil zeigt seine Mods, der runde Knopf startet es.", X, PROFILE_Y + 74);
		g.dispose();
	}

	/** Ganz unten: der Pflichthinweis nach den Minecraft-Markenrichtlinien von Mojang und die Versionen. */
	private static void fusszeile(Graphics2D g) {
		g.setFont(NeonUI.neu ? NeonUI.normal(11) : new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 10));
		g.setColor(NeonUI.alpha(NeonUI.LEISE, 190));
		g.drawString(pflichthinweis(), X, PROFILE_Y - 20);
		String version = "Bambus " + BambusLauncher.VERSION + "  ·  Fabric " + Installer.LOADER_VERSION;
		g.drawString(version, X + B - g.getFontMetrics().stringWidth(version), PROFILE_Y - 20);
	}

	static String pflichthinweis() {
		return Sprache.t("Kein offizielles Minecraft-Produkt.") + " " + Sprache.t("Nicht von Mojang oder Microsoft genehmigt") + " "
				+ Sprache.t("oder mit ihnen verbunden.");
	}

	private boolean tippSichtbar() {
		return BambusLauncher.istWindows() && !l.taskleisteTippGesehen;
	}

	/** Hinweis: So kommt der Launcher in die Windows-Taskleiste. */
	private void taskleistenTipp(Graphics2D g) {
		glas(g, new RoundRectangle2D.Float(tipp.x, tipp.y, tipp.width, tipp.height, 14, 14), false);
		g.setFont(NeonUI.titel(13));
		g.setColor(NeonUI.NEON);
		g.drawString("TIPP", tipp.x + 16, tipp.y + 25);
		int tb = g.getFontMetrics().stringWidth("TIPP");
		g.setFont(NeonUI.normal(13));
		g.setColor(NeonUI.TEXT);
		g.drawString(NeonUI.passend(g, "Rechtsklick aufs Bambus-Symbol in der Taskleiste → „An Taskleiste anheften“", tipp.width - tb - 74),
				tipp.x + 16 + tb + 12, tipp.y + 25);
		NeonUI.icon(g, "x", tippZu.x + 7, tippZu.y + 7, 14, ueberTippZu ? NeonUI.TEXT : NeonUI.GRAU);
	}
}
