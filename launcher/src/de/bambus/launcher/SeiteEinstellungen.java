package de.bambus.launcher;

import de.bambus.ordner.MinecraftOrdner;
import de.bambus.ordner.MinecraftOrdner.Teil;

import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Arbeitsspeicher, Sprache, Ordner und Updates. Das Aussehen steckt im Style Manager ({@link SeiteStil}). */
final class SeiteEinstellungen extends JPanel {

	private static final int X = BambusLauncher.SEITE_X, B = BambusLauncher.SEITE_B;
	/** Zwei Spalten aus Karten; {@link #RAND} ist der Abstand in einer Karte. */
	private static final int SPALTE_B = (B - 16) / 2, RX = X + SPALTE_B + 16, RAND = 18, INNEN_B = SPALTE_B - 2 * RAND;
	private static final int REIHE1 = 88, REIHE1_H = 148, REIHE2 = REIHE1 + REIHE1_H + 16, REIHE2_H = 196, REIHE3 = REIHE2 + REIHE2_H + 16, REIHE3_H = 128,
			REIHE4 = REIHE3 + REIHE3_H + 16, REIHE4_H = 72, UNTEN = REIHE4 + REIHE4_H + 16;
	private static final int[] RAM = {2, 3, 4, 6, 8, 12, 16};

	/** Was aus dem normalen Minecraft-Ordner mitbenutzt wird: {Name, Erklärung} zu jedem {@link Teil}. */
	private static final String[][] MITBENUTZEN = {
			{"Texturepacks", "Aus dem Ordner „resourcepacks“"}, {"Shaderpacks", "Aus „shaderpacks“, für Iris"}, {"Welten", "Aus „saves“ – keine Kopien"}};
	private static final int DRITTEL = (B - 2 * RAND) / 3;

	private final BambusLauncher l;
	private final MinecraftOrdner minecraftOrdner;
	private final List<NeonUI.UmrissKnopf> schriftKnoepfe = new ArrayList<>();

	SeiteEinstellungen(BambusLauncher l) {
		this.l = l;
		setOpaque(false);
		setLayout(null);

		RamWahl ram = new RamWahl();
		ram.setBounds(X + RAND, REIHE1 + 44, INNEN_B, 44);
		add(ram);
		spracheUndSchrift();

		Path[] ordner = {l.installer.mcOrdner, l.installer.spielOrdner, l.installer.modsOrdner};
		for (int i = 0; i < ordner.length; i++) {
			final Path p = ordner[i];
			knopf("ÖFFNEN", NeonUI.CYAN, X + SPALTE_B - RAND - 92, REIHE2 + 44 + i * 48, 92, 34).addActionListener(e -> l.oeffne(p));
		}
		updatesUndSymbole();
		minecraftOrdner = MinecraftOrdner.fuer(l.installer.spielOrdner);
		mitbenutzen();

		knopf("STYLE MANAGER", NeonUI.NEON, X + B - RAND - 160, REIHE4 + 18, 160, 36).addActionListener(e -> l.zeige("stil"));
		knopf("WILLKOMMENS-SEITE", NeonUI.GRAU, X, UNTEN, 170, 34).addActionListener(e -> new Willkommen(l).setVisible(true));
		knopf("CLIENT-EINSTELLUNGEN ZURÜCKSETZEN", NeonUI.PINK, X + B - 290, UNTEN, 290, 34).addActionListener(e -> zuruecksetzen());
	}

	@Override
	public Dimension getPreferredSize() {
		return new Dimension(BambusLauncher.INHALT_B, UNTEN + 74);
	}

	private void mitbenutzen() {
		for (int i = 0; i < MITBENUTZEN.length; i++) {
			final Teil teil = Teil.values()[i];
			JComponent schalter = new JComponent() {
				@Override protected void paintComponent(Graphics graphics) {
					Graphics2D g = NeonUI.glatt(graphics);
					NeonUI.schalter(g, 0, 0, 40, 20, minecraftOrdner.an(teil), NeonUI.NEON);
					g.dispose();
				}
			};
			schalter.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			schalter.addMouseListener(new MouseAdapter() {
				@Override public void mousePressed(MouseEvent e) {
					schalteUm(teil);
					schalter.repaint();
				}
			});
			schalter.setBounds(X + RAND + i * DRITTEL, REIHE3 + 78, 40, 20);
			add(schalter);
		}
		addHierarchyListener(e -> {
			if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) minecraftOrdner.lade();   // im Spiel geändert?
		});
	}

	private void schalteUm(Teil teil) {
		try {
			minecraftOrdner.setze(teil, !minecraftOrdner.an(teil));
		} catch (IOException ex) {
			Meldung.zeige(this, Sprache.t("Das hat nicht geklappt:\n" + ex.getMessage()), "Minecraft-Ordner", Meldung.Art.FEHLER);
		}
	}

	private NeonUI.UmrissKnopf knopf(String text, Color farbe, int x, int y, int b, int h) {
		NeonUI.UmrissKnopf k = new NeonUI.UmrissKnopf(text, farbe);
		k.setBounds(x, y, b, h);
		add(k);
		return k;
	}

	private void spracheUndSchrift() {
		int x = RX + SPALTE_B - RAND;
		NeonUI.UmrissKnopf de = knopf("DEUTSCH", Sprache.englisch() ? NeonUI.GRAU : NeonUI.NEON, x - 206, REIHE1 + 48, 100, 34);
		NeonUI.UmrissKnopf en = knopf("ENGLISH", Sprache.englisch() ? NeonUI.NEON : NeonUI.GRAU, x - 100, REIHE1 + 48, 100, 34);
		de.addActionListener(e -> setzeSprache(Sprache.DE, de, en));
		en.addActionListener(e -> setzeSprache(Sprache.EN, en, de));

		// Schriftgröße – gut, wenn man kleine Schrift schlecht lesen kann
		float[] stufen = {0.85f, 1f, 1.15f};
		String[] zeichen = {"A−", "A", "A+"};
		for (int i = 0; i < stufen.length; i++) {
			final float f = stufen[i];
			NeonUI.UmrissKnopf k = knopf(zeichen[i], Math.abs(NeonUI.textFaktor() - f) < 0.01f ? NeonUI.NEON : NeonUI.GRAU, x - 206 + i * 70, REIHE1 + 94, 66, 34);
			k.setToolTipText("Schriftgröße im Launcher");
			k.addActionListener(e -> {
				NeonUI.setzeTextFaktor(f);
				l.speichereLauncherEinstellungen();
				for (NeonUI.UmrissKnopf o : schriftKnoepfe) o.setzeFarbe(NeonUI.GRAU);
				k.setzeFarbe(NeonUI.NEON);
				l.neuGestalten();
			});
			schriftKnoepfe.add(k);
		}
	}

	private void setzeSprache(String sprache, NeonUI.UmrissKnopf gewaehlt, NeonUI.UmrissKnopf anderer) {
		Sprache.setze(sprache);
		gewaehlt.setzeFarbe(NeonUI.NEON);
		anderer.setzeFarbe(NeonUI.GRAU);
		l.speichereLauncherEinstellungen();
		l.neuGestalten();
	}

	private void updatesUndSymbole() {
		int halb = (INNEN_B - 10) / 2, x = RX + RAND;
		NeonUI.UmrissKnopf auto = knopf(autoText(), NeonUI.GRAU, x, REIHE2 + 72, halb, 36);
		auto.addActionListener(e -> {
			l.autoUpdate = !l.autoUpdate;
			l.speichereLauncherEinstellungen();
			auto.setText(autoText());
		});
		auto.setVisible(Updater.aktiv());
		NeonUI.UmrissKnopf jetzt = knopf("JETZT PRÜFEN", NeonUI.CYAN, x + halb + 10, REIHE2 + 72, halb, 36);
		jetzt.addActionListener(e -> l.pruefeUpdates(true));
		jetzt.setVisible(Updater.aktiv());
		if (!BambusLauncher.istWindows()) return;
		String anheften = Sprache.t("Taskleiste: Rechtsklick aufs Symbol → „Anheften“");
		NeonUI.UmrissKnopf desktop = knopf("AUF DEN DESKTOP", NeonUI.GRAU, x, REIHE2 + 142, halb, 36);
		desktop.addActionListener(e -> verknuepfung("Desktop", "auf dem Desktop"));
		desktop.setToolTipText(anheften);
		NeonUI.UmrissKnopf startmenue = knopf("INS STARTMENÜ", NeonUI.GRAU, x + halb + 10, REIHE2 + 142, halb, 36);
		startmenue.addActionListener(e -> verknuepfung("Programs", "im Startmenü"));
		startmenue.setToolTipText(anheften);
	}

	private String autoText() {
		return l.autoUpdate ? "AUTO-UPDATE: AN" : "AUTO-UPDATE: AUS";
	}

	private void verknuepfung(String ordner, String wo) {
		try {
			Installer.erstelleVerknuepfung(ordner);
			Meldung.zeige(this, Sprache.t("Fertig! Der Bambus Launcher liegt jetzt " + wo + "."), Sprache.t("Verknüpfung"), Meldung.Art.FERTIG);
		} catch (Exception ex) {
			Meldung.zeige(this, Sprache.t("Das hat nicht geklappt:\n" + ex.getMessage()), Sprache.t("Verknüpfung"), Meldung.Art.FEHLER);
		}
	}

	private void zuruecksetzen() {
		if (Meldung.frage(this, Sprache.t("Alle Bambus-Einstellungen (Module, HUD-Positionen, Kosmetik) zurücksetzen?"), Sprache.t("Zurücksetzen"),
				"ZURÜCKSETZEN", "ABBRECHEN", Meldung.Art.WARNUNG)) {
			try {
				Files.deleteIfExists(l.installer.spielOrdner.resolve("config").resolve("bambus.json"));
			} catch (Exception ignoriert) {
				// egal
			}
			l.client.laden();
			Meldung.zeige(this, Sprache.t("Zurückgesetzt. Starte den Launcher neu, damit alle Schalter stimmen."), Sprache.t("Zurücksetzen"), Meldung.Art.INFO);
		}
	}

	@Override
	protected void paintComponent(Graphics graphics) {
		Graphics2D g = NeonUI.glatt(graphics);
		g.setFont(NeonUI.titel(30));
		NeonUI.leuchtText(g, "EINSTELLUNGEN", X, 62, NeonUI.TEXT, 1);

		karte(g, "ARBEITSSPEICHER", X, REIHE1, SPALTE_B, REIHE1_H);
		g.setFont(NeonUI.normal(12));
		g.setColor(NeonUI.GRAU);
		int y = REIHE1 + 110;
		for (String z : SeiteMeinSpiel.umbrich(g, "4–6 GB reichen für die meisten Computer. Nicht mehr als die Hälfte deines RAMs wählen.", INNEN_B)) {
			g.drawString(z, X + RAND, y);
			y += 18;
		}

		karte(g, "ANZEIGE", RX, REIHE1, SPALTE_B, REIHE1_H);
		g.setFont(NeonUI.normal(13));
		g.setColor(NeonUI.TEXT);
		g.drawString("Sprache", RX + RAND, REIHE1 + 70);
		g.drawString("Schriftgröße", RX + RAND, REIHE1 + 116);

		karte(g, "ORDNER", X, REIHE2, SPALTE_B, REIHE2_H);
		String[] namen = {"Minecraft", "Bambus-Spielordner", "Mods"};
		Path[] pfade = {l.installer.mcOrdner, l.installer.spielOrdner, l.installer.modsOrdner};
		for (int i = 0; i < namen.length; i++) {
			int zy = REIHE2 + 44 + i * 48;
			g.setFont(NeonUI.normal(13));
			g.setColor(NeonUI.TEXT);
			g.drawString(namen[i], X + RAND, zy + 14);
			g.setFont(NeonUI.normal(11));
			g.setColor(NeonUI.GRAU);
			g.drawString(kuerzen(g.getFontMetrics(), pfade[i].toString(), INNEN_B - 104), X + RAND, zy + 31);
		}

		karte(g, "UPDATES", RX, REIHE2, SPALTE_B, REIHE2_H);
		g.setFont(NeonUI.normal(12));
		g.setColor(NeonUI.GRAU);
		g.drawString(NeonUI.passend(g, "Version " + Updater.versionText() + (l.updateStatus.isEmpty() ? "" : "  ·  " + l.updateStatus), INNEN_B), RX + RAND, REIHE2 + 56);
		if (BambusLauncher.istWindows()) g.drawString("Bambus-Symbol anlegen", RX + RAND, REIHE2 + 132);

		karte(g, "MINECRAFT-ORDNER MITBENUTZEN", X, REIHE3, B, REIHE3_H);
		g.setFont(NeonUI.normal(12));
		g.setColor(NeonUI.GRAU);
		g.drawString("Zeigt im Spiel zusätzlich, was in deinem normalen Minecraft-Ordner liegt. Aus = nur der Bambus-Ordner.", X + RAND, REIHE3 + 54);
		for (int i = 0; i < MITBENUTZEN.length; i++) {
			int tx = X + RAND + i * DRITTEL + 52;
			g.setFont(NeonUI.normal(13));
			g.setColor(NeonUI.TEXT);
			g.drawString(MITBENUTZEN[i][0], tx, REIHE3 + 86);
			g.setFont(NeonUI.normal(11));
			g.setColor(NeonUI.GRAU);
			g.drawString(NeonUI.passend(g, Sprache.t(MITBENUTZEN[i][1]), DRITTEL - 62), tx, REIHE3 + 103);
		}

		karte(g, "AUSSEHEN", X, REIHE4, B, REIHE4_H);
		g.setFont(NeonUI.normal(12));
		g.setColor(NeonUI.GRAU);
		g.drawString("Leiste oben oder links, Styles, Hintergrund, Farben und Design", X + RAND, REIHE4 + 52);
		g.setFont(NeonUI.normal(11));
		g.drawString(Startseite.pflichthinweis(), X, UNTEN + 54);
		g.dispose();
	}

	private static void karte(Graphics2D g, String titel, int x, int y, int b, int h) {
		NeonUI.karte(g, x, y, b, h);
		g.setFont(NeonUI.neu ? NeonUI.titel(15) : NeonUI.mono(12));
		g.setColor(NeonUI.neu ? NeonUI.TEXT : NeonUI.NEON);
		g.drawString(titel, x + RAND, y + 30);
	}

	private static String kuerzen(FontMetrics fm, String text, int max) {
		if (fm.stringWidth(text) <= max) {
			return text;
		}
		while (text.length() > 4 && fm.stringWidth("…" + text) > max) {
			text = text.substring(1);
		}
		return "…" + text;
	}

	/** Pillen zur Auswahl des Arbeitsspeichers. */
	private final class RamWahl extends JComponent {
		private int ueber = -1;

		RamWahl() {
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			MouseAdapter m = new MouseAdapter() {
				@Override public void mouseMoved(MouseEvent e) {
					int neu = index(e.getX());
					if (neu != ueber) {
						ueber = neu;
						repaint();
					}
				}
				@Override public void mouseExited(MouseEvent e) { ueber = -1; repaint(); }
				@Override public void mouseClicked(MouseEvent e) {
					int i = index(e.getX());
					if (i >= 0) {
						l.ramGb = RAM[i];
						l.speichereLauncherEinstellungen();
						repaint();
						l.start.repaint();
					}
				}
			};
			addMouseListener(m);
			addMouseMotionListener(m);
		}

		private int index(int x) {
			int i = x / 57;
			return i >= 0 && i < RAM.length && x % 57 < 51 ? i : -1;
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			for (int i = 0; i < RAM.length; i++) {
				int x = i * 57;
				boolean aktiv = RAM[i] == l.ramGb;
				RoundRectangle2D form = new RoundRectangle2D.Float(x + 0.5f, 4, 50, 34, 12, 12);
				if (aktiv) {
					if (NeonUI.neu) {
						NeonUI.hauptKnopf(g, form, false, false);
					} else {
						g.setColor(NeonUI.alpha(NeonUI.NEON, 60));
						g.fill(form);
						NeonUI.leuchten(g, form, NeonUI.NEON, 3);
					}
				} else {
					g.setColor(i == ueber ? NeonUI.KARTE_HOVER : NeonUI.FELD);
					g.fill(form);
					g.setColor(i == ueber ? NeonUI.alpha(NeonUI.NEON, 140) : NeonUI.LINIE);
					g.setStroke(new BasicStroke(1.2f));
					g.draw(form);
				}
				g.setFont(NeonUI.mono(NeonUI.neu ? 12 : 10));
				g.setColor(aktiv ? Color.WHITE : NeonUI.GRAU);
				NeonUI.zentriert(g, RAM[i] + " GB", x, 4, 51, 34);
			}
			g.dispose();
		}
	}
}
