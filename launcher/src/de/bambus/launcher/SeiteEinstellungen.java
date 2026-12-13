package de.bambus.launcher;

import javax.swing.JComponent;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.nio.file.Files;
import java.nio.file.Path;

/** Arbeitsspeicher, Ordner und Hilfe. */
final class SeiteEinstellungen extends JPanel {

	private final java.util.List<NeonUI.UmrissKnopf> hgKnoepfe = new java.util.ArrayList<>();
	private final java.util.List<NeonUI.UmrissKnopf> schriftKnoepfe = new java.util.ArrayList<>();

	private static final int X = 40;
	private static final int[] RAM = {2, 3, 4, 6, 8, 12, 16};

	private final BambusLauncher l;

	SeiteEinstellungen(BambusLauncher l) {
		this.l = l;
		setOpaque(false);
		setLayout(null);

		RamWahl ram = new RamWahl();
		ram.setBounds(X, 128, 540, 44);
		add(ram);

		Path[] ordner = {l.installer.mcOrdner, l.installer.spielOrdner, l.installer.modsOrdner};
		for (int i = 0; i < ordner.length; i++) {
			final Path p = ordner[i];
			NeonUI.UmrissKnopf k = new NeonUI.UmrissKnopf("ÖFFNEN", NeonUI.CYAN);
			k.setBounds(X + 560, 230 + i * 44, 120, 38);
			k.addActionListener(e -> l.oeffne(p));
			add(k);
		}

		if (BambusLauncher.istWindows()) {
			NeonUI.UmrissKnopf desktop = new NeonUI.UmrissKnopf("AUF DEN DESKTOP", NeonUI.NEON);
			desktop.setFont(NeonUI.mono(10));
			desktop.setBounds(X, 494, 170, 30);
			desktop.addActionListener(e -> verknuepfung("Desktop", "auf dem Desktop"));
			add(desktop);
			NeonUI.UmrissKnopf startmenue = new NeonUI.UmrissKnopf("INS STARTMENÜ", NeonUI.NEON);
			startmenue.setFont(NeonUI.mono(10));
			startmenue.setBounds(X + 180, 494, 170, 30);
			startmenue.addActionListener(e -> verknuepfung("Programs", "im Startmenü"));
			// Platz rechts daneben gehört dem Design – der Hinweis steht deshalb im Tooltip
			String anheften = Sprache.t("Taskleiste: Rechtsklick aufs Symbol → „Anheften“");
			desktop.setToolTipText(anheften);
			startmenue.setToolTipText(anheften);
			add(startmenue);
		}

		// Schriftgröße – gut, wenn man kleine Schrift schlecht lesen kann
		float[] stufen = {0.85f, 1f, 1.15f};
		String[] zeichen = {"A−", "A", "A+"};
		for (int i = 0; i < stufen.length; i++) {
			final float f = stufen[i];
			NeonUI.UmrissKnopf k = new NeonUI.UmrissKnopf(zeichen[i],
					Math.abs(NeonUI.textFaktor() - f) < 0.01f ? NeonUI.NEON : NeonUI.GRAU);
			k.setBounds(X + 560 + i * 34, 136, 32, 30);
			k.setToolTipText("Schriftgröße im Launcher");
			k.addActionListener(e -> {
				NeonUI.setzeTextFaktor(f);
				l.speichereLauncherEinstellungen();
				for (NeonUI.UmrissKnopf o : schriftKnoepfe) o.setzeFarbe(NeonUI.GRAU);
				((NeonUI.UmrissKnopf) e.getSource()).setzeFarbe(NeonUI.NEON);
				l.repaint();
			});
			schriftKnoepfe.add(k);
			add(k);
		}

		NeonUI.UmrissKnopf zuruecksetzen = new NeonUI.UmrissKnopf("CLIENT-EINSTELLUNGEN ZURÜCKSETZEN", NeonUI.PINK);
		// Sprache + Willkommens-Seite (oben rechts)
		NeonUI.UmrissKnopf de = new NeonUI.UmrissKnopf("DEUTSCH", Sprache.englisch() ? NeonUI.GRAU : NeonUI.NEON);
		NeonUI.UmrissKnopf en = new NeonUI.UmrissKnopf("ENGLISH", Sprache.englisch() ? NeonUI.NEON : NeonUI.GRAU);
		de.setBounds(X + 340, 36, 104, 32);
		en.setBounds(X + 452, 36, 104, 32);
		de.addActionListener(e -> { Sprache.setze(Sprache.DE); de.setzeFarbe(NeonUI.NEON); en.setzeFarbe(NeonUI.GRAU); l.speichereLauncherEinstellungen(); l.repaint(); });
		en.addActionListener(e -> { Sprache.setze(Sprache.EN); en.setzeFarbe(NeonUI.NEON); de.setzeFarbe(NeonUI.GRAU); l.speichereLauncherEinstellungen(); l.repaint(); });
		add(de);
		add(en);
		NeonUI.UmrissKnopf willkommen = new NeonUI.UmrissKnopf("WILLKOMMENS-SEITE", NeonUI.CYAN);
		willkommen.setFont(NeonUI.mono(10));
		willkommen.setBounds(X + 564, 36, 132, 32);
		willkommen.addActionListener(e -> new Willkommen(l).setVisible(true));
		add(willkommen);

		// Hintergrund-Auswahl
		for (int i = 0; i < Hintergründe.ARTEN.length; i++) {
			final String id = Hintergründe.ARTEN[i][0];
			NeonUI.UmrissKnopf k = new NeonUI.UmrissKnopf(Hintergründe.ARTEN[i][1], id.equals(l.hintergrund) ? NeonUI.NEON : NeonUI.GRAU);
			int schritt = 702 / Hintergründe.ARTEN.length;
			k.setBounds(X + i * schritt, 388, schritt - 8, 34);
			if (id.equals("bild")) k.setToolTipText("Eigenes Bild als Hintergrund – gilt auch im Bambus-Hauptmenü im Spiel");
			k.addActionListener(e -> {
				if (id.equals("bild") && (!Hintergründe.hatBild() || id.equals(l.hintergrund)) && !waehleBild()) return;
				l.hintergrund = id;
				l.client.setze("menueHintergrund", id);
				l.belohne("hintergrund");
				if (id.equals("bild")) l.fortschritt.erfolg("bild");   // gleicher Hintergrund im Bambus-Hauptmenü
				l.speichereLauncherEinstellungen();
				for (NeonUI.UmrissKnopf o : hgKnoepfe) o.setzeFarbe(NeonUI.GRAU);
				((NeonUI.UmrissKnopf) e.getSource()).setzeFarbe(NeonUI.NEON);
				l.repaint();
			});
			hgKnoepfe.add(k);
			add(k);
		}
		// Farbthema – gleiche Themen und gleiche Einstellung wie im Spiel
		Farbwahl farben = new Farbwahl();
		farben.setBounds(X, 452, 696, 36);
		add(farben);
		zuruecksetzen.setBounds(X, 532, 330, 40);
		zuruecksetzen.addActionListener(e -> zuruecksetzen());
		add(zuruecksetzen);

		// Design – dieselbe Einstellung wie im Spiel; der Launcher übernimmt sie beim nächsten Start
		boolean neuGewaehlt = l.client.wert("neuesDesign", true);
		NeonUI.UmrissKnopf neu = new NeonUI.UmrissKnopf("NEU", neuGewaehlt ? NeonUI.NEON : NeonUI.GRAU);
		NeonUI.UmrissKnopf klassisch = new NeonUI.UmrissKnopf("KLASSISCH", neuGewaehlt ? NeonUI.GRAU : NeonUI.NEON);
		neu.setBounds(X + 440, 494, 100, 30);
		klassisch.setBounds(X + 548, 494, 120, 30);
		neu.setToolTipText("Neues Design im Launcher und im Spiel (Launcher: nach Neustart)");
		klassisch.setToolTipText("Klassischer Neon-Look im Launcher und im Spiel (Launcher: nach Neustart)");
		neu.addActionListener(e -> { l.client.setze("neuesDesign", true); neu.setzeFarbe(NeonUI.NEON); klassisch.setzeFarbe(NeonUI.GRAU); repaint(); });
		klassisch.addActionListener(e -> { l.client.setze("neuesDesign", false); klassisch.setzeFarbe(NeonUI.NEON); neu.setzeFarbe(NeonUI.GRAU); repaint(); });
		add(neu);
		add(klassisch);

		// Updates
		NeonUI.UmrissKnopf auto = new NeonUI.UmrissKnopf("", NeonUI.NEON);
		auto.setText(l.autoUpdate ? "AUTO-UPDATE: AN" : "AUTO-UPDATE: AUS");
		auto.setBounds(X + 344, 532, 180, 40);
		auto.addActionListener(e -> {
			l.autoUpdate = !l.autoUpdate;
			l.speichereLauncherEinstellungen();
			auto.setText(l.autoUpdate ? "AUTO-UPDATE: AN" : "AUTO-UPDATE: AUS");
		});
		auto.setVisible(Updater.aktiv());
		add(auto);
		NeonUI.UmrissKnopf jetzt = new NeonUI.UmrissKnopf("JETZT PRÜFEN", NeonUI.CYAN);
		jetzt.setBounds(X + 536, 532, 150, 40);
		jetzt.addActionListener(e -> l.pruefeUpdates(true));
		jetzt.setVisible(Updater.aktiv());
		add(jetzt);
	}

	private void verknuepfung(String ordner, String wo) {
		try {
			Installer.erstelleVerknuepfung(ordner);
			JOptionPane.showMessageDialog(this, Sprache.t("Fertig! Der Bambus Launcher liegt jetzt " + wo + "."), Sprache.t("Verknüpfung"), JOptionPane.INFORMATION_MESSAGE);
		} catch (Exception ex) {
			JOptionPane.showMessageDialog(this, Sprache.t("Das hat nicht geklappt:\n" + ex.getMessage()), Sprache.t("Verknüpfung"), JOptionPane.ERROR_MESSAGE);
		}
	}

	private void zuruecksetzen() {
		int antwort = JOptionPane.showConfirmDialog(this, Sprache.t("Alle Bambus-Einstellungen (Module, HUD-Positionen, Kosmetik) zurücksetzen?"), Sprache.t("Zurücksetzen"), JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
		if (antwort == JOptionPane.YES_OPTION) {
			try {
				Files.deleteIfExists(l.installer.spielOrdner.resolve("config").resolve("bambus.json"));
			} catch (Exception ignoriert) {
				// egal
			}
			l.client.laden();
			JOptionPane.showMessageDialog(this, Sprache.t("Zurückgesetzt. Starte den Launcher neu, damit alle Schalter stimmen."), Sprache.t("Zurücksetzen"), JOptionPane.INFORMATION_MESSAGE);
		}
	}

	@Override
	protected void paintComponent(Graphics graphics) {
		Graphics2D g = NeonUI.glatt(graphics);
		g.setFont(NeonUI.titel(30));
		NeonUI.leuchtText(g, "EINSTELLUNGEN", X, 62, NeonUI.TEXT, 1);

		// Update-Zeile ganz unten
		g.setFont(NeonUI.normal(11));
		g.setColor(NeonUI.GRAU);
		String st = "Version " + Updater.versionText() + (l.updateStatus.isEmpty() ? "" : "  ·  " + l.updateStatus);
		g.drawString(st, X, 592);

		ueberschrift(g, "ARBEITSSPEICHER", 112);
		g.setFont(NeonUI.mono(10));
		g.setColor(NeonUI.NEON);
		g.drawString(Sprache.t("SCHRIFTGRÖSSE"), X + 560, 126);
		g.drawString(Sprache.t("DESIGN"), X + 368, 513);
		if (l.client.wert("neuesDesign", true) != NeonUI.neu) {
			g.setFont(NeonUI.normal(11));
			g.setColor(NeonUI.GRAU);
			g.drawString(Sprache.t("Wird beim nächsten Start des Launchers übernommen."), X + 440, 588);
		}
		g.setFont(NeonUI.normal(12));
		g.setColor(NeonUI.GRAU);
		g.drawString(NeonUI.passend(g, "4–6 GB reichen für die meisten Computer. Nicht mehr als die Hälfte deines RAMs wählen.", 696), X, 190);

		ueberschrift(g, "ORDNER", 216);
		String[] namen = {"Minecraft", "Bambus-Spielordner", "Mods"};
		Path[] pfade = {l.installer.mcOrdner, l.installer.spielOrdner, l.installer.modsOrdner};
		for (int i = 0; i < namen.length; i++) {
			int y = 230 + i * 44;
			RoundRectangle2D form = new RoundRectangle2D.Float(X, y, 548, 38, 10, 10);
			g.setColor(NeonUI.KARTE);
			g.fill(form);
			g.setColor(NeonUI.LINIE);
			g.setStroke(new BasicStroke(1.2f));
			g.draw(form);
			g.setFont(NeonUI.mono(10));
			g.setColor(NeonUI.NEON);
			g.drawString(namen[i].toUpperCase(), X + 14, y + 23);
			g.setFont(NeonUI.normal(12));
			g.setColor(NeonUI.TEXT);
			g.drawString(kuerzen(g.getFontMetrics(), pfade[i].toString(), 370), X + 168, y + 24);
		}

		ueberschrift(g, "HINTERGRUND", 376);
		ueberschrift(g, "FARBE  –  GILT AUCH IM SPIEL", 442);
		g.dispose();
	}

	/**
	 * Eigenes Hintergrundbild aussuchen: wird als PNG in den config-Ordner kopiert
	 * (höchstens 2560 Pixel breit), damit auch die Mod es im Bambus-Hauptmenü zeigen kann.
	 */
	private boolean waehleBild() {
		javax.swing.JFileChooser w = new javax.swing.JFileChooser();
		w.setDialogTitle(Sprache.t("Hintergrundbild aussuchen"));
		w.setAcceptAllFileFilterUsed(false);
		w.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(Sprache.t("Bilder (PNG, JPG)"), "png", "jpg", "jpeg"));
		if (w.showOpenDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) return false;
		try {
			java.awt.image.BufferedImage bild = javax.imageio.ImageIO.read(w.getSelectedFile());
			if (bild == null) throw new java.io.IOException("Kein Bild");
			int max = 2560;
			if (bild.getWidth() > max) {
				int h = Math.max(1, bild.getHeight() * max / bild.getWidth());
				java.awt.image.BufferedImage klein = new java.awt.image.BufferedImage(max, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
				Graphics2D bg = klein.createGraphics();
				bg.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
				bg.drawImage(bild, 0, 0, max, h, null);
				bg.dispose();
				bild = klein;
			} else if (bild.getType() != java.awt.image.BufferedImage.TYPE_INT_RGB) {
				java.awt.image.BufferedImage fest = new java.awt.image.BufferedImage(bild.getWidth(), bild.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
				Graphics2D bg = fest.createGraphics();
				bg.drawImage(bild, 0, 0, null);
				bg.dispose();
				bild = fest;
			}
			java.nio.file.Path ziel = l.installer.spielOrdner.resolve("config").resolve(Hintergründe.BILD_DATEI);
			java.nio.file.Files.createDirectories(ziel.getParent());
			javax.imageio.ImageIO.write(bild, "png", ziel.toFile());
			Hintergründe.setzeBild(bild);
			return true;
		} catch (Exception ex) {
			javax.swing.JOptionPane.showMessageDialog(this,
					Sprache.t("Das Bild konnte nicht gelesen werden. Probier ein anderes PNG oder JPG."),
					Sprache.t("Hintergrundbild"), javax.swing.JOptionPane.WARNING_MESSAGE);
			return false;
		}
	}

	/** Sieben Farbfelder: Neon, Ozean, Sakura, Gold, Lila, Eis, RGB. */
	/**
	 * Dialog zum Selbermischen: drei Farben (Haupt, Akzent, zweiter Akzent).
	 * Die Farben gelten auch im Spiel, weil sie mit in die bambus.json geschrieben werden.
	 */
	private boolean mischen() {
		final int[] farben = {NeonUI.eigeneFarbe(0), NeonUI.eigeneFarbe(1), NeonUI.eigeneFarbe(2)};
		String[] namen = {"Hauptfarbe", "Akzentfarbe", "Zweite Akzentfarbe"};
		javax.swing.JPanel teil = new javax.swing.JPanel(new java.awt.GridLayout(0, 1, 0, 8));
		final javax.swing.JButton[] knoepfe = new javax.swing.JButton[3];
		for (int i = 0; i < 3; i++) {
			final int nr = i;
			javax.swing.JButton k = new javax.swing.JButton(Sprache.t(namen[i]));
			k.setOpaque(true);
			k.setBackground(new java.awt.Color(farben[i]));
			k.setForeground(java.awt.Color.BLACK);
			k.setFocusPainted(false);
			k.addActionListener(e -> {
				java.awt.Color neu = javax.swing.JColorChooser.showDialog(l,
						Sprache.t(namen[nr]), new java.awt.Color(farben[nr]));
				if (neu != null) {
					farben[nr] = neu.getRGB() & 0xFFFFFF;
					knoepfe[nr].setBackground(neu);
				}
			});
			knoepfe[i] = k;
			teil.add(k);
		}
		teil.add(new javax.swing.JLabel(Sprache.t("Die Farben gelten auch im Spiel.")));
		if (javax.swing.JOptionPane.showConfirmDialog(l, teil, Sprache.t("Eigene Farben mischen"),
				javax.swing.JOptionPane.OK_CANCEL_OPTION, javax.swing.JOptionPane.PLAIN_MESSAGE)
				!= javax.swing.JOptionPane.OK_OPTION) {
			return false;
		}
		NeonUI.eigeneFarben(farben[0], farben[1], farben[2]);
		l.client.setze("themaEigen", String.format("%06X,%06X,%06X", farben[0], farben[1], farben[2]));
		return true;
	}

	private final class Farbwahl extends javax.swing.JComponent {
		private static final int FB = 79, ABSTAND = 8;
		private int ueber = -1;

		Farbwahl() {
			setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
			java.awt.event.MouseAdapter m = new java.awt.event.MouseAdapter() {
				@Override public void mouseMoved(java.awt.event.MouseEvent e) { int u = bei(e.getX()); if (u != ueber) { ueber = u; repaint(); } }
				@Override public void mouseExited(java.awt.event.MouseEvent e) { ueber = -1; repaint(); }
				@Override public void mouseClicked(java.awt.event.MouseEvent e) {
					int i = bei(e.getX());
					if (i < 0) return;
					if (i == NeonUI.EIGEN && !mischen()) return;
					l.client.setze("thema", i);
					NeonUI.themaAnwenden(i);
					l.fortschritt.farbeGesehen(i);
					l.belohne("thema");
					l.repaint();
				}
			};
			addMouseListener(m);
			addMouseMotionListener(m);
		}

		private int bei(int x) {
			int i = x / (FB + ABSTAND);
			return i >= 0 && i < NeonUI.THEMEN.length && x - i * (FB + ABSTAND) < FB ? i : -1;
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int h = getHeight();
			for (int i = 0; i < NeonUI.THEMEN.length; i++) {
				int x = i * (FB + ABSTAND);
				boolean aktiv = i == NeonUI.thema(), rgb = NeonUI.THEMEN[i].equals("RGB");
				java.awt.Color c = rgb ? java.awt.Color.getHSBColor((System.currentTimeMillis() % 4000L) / 4000f, 0.75f, 1f) : NeonUI.themaFarbe(i);
				g.setColor(i == ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
				g.fillRect(x, 1, FB, h - 3);
				g.setStroke(new BasicStroke(aktiv ? 2f : 1.2f));
				g.setColor(aktiv ? c : NeonUI.LINIE);
				g.drawRect(x, 1, FB, h - 3);
				if (aktiv) NeonUI.ecken(g, x - 2, -1, FB + 4, h + 1, 6, c);
				g.setColor(c);
				g.fillRect(x + 9, 10, 14, h - 21);
				g.setFont(NeonUI.mono(10));
				g.setColor(aktiv ? NeonUI.TEXT : NeonUI.GRAU);
				g.drawString(NeonUI.THEMEN[i], x + 31, h / 2 + 4);
			}
			g.dispose();
		}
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

	private static void ueberschrift(Graphics2D g, String text, int y) {
		g.setFont(NeonUI.mono(12));
		g.setColor(NeonUI.NEON);
		g.drawString(text, X, y);
		int tb = g.getFontMetrics().stringWidth(text);
		g.setColor(NeonUI.LINIE);
		g.fillRect(X + tb + 12, y - 4, 180, 1);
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
			int i = x / 76;
			return i >= 0 && i < RAM.length && x % 76 < 68 ? i : -1;
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			for (int i = 0; i < RAM.length; i++) {
				int x = i * 76;
				boolean aktiv = RAM[i] == l.ramGb;
				RoundRectangle2D form = new RoundRectangle2D.Float(x + 2, 4, 64, 34, 34, 34);
				if (aktiv) {
					g.setColor(NeonUI.alpha(NeonUI.NEON, 60));
					g.fill(form);
					NeonUI.leuchten(g, form, NeonUI.NEON, 3);
				} else {
					g.setColor(i == ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
					g.fill(form);
					g.setColor(i == ueber ? NeonUI.alpha(NeonUI.NEON, 140) : NeonUI.LINIE);
					g.setStroke(new BasicStroke(1.2f));
					g.draw(form);
				}
				g.setFont(NeonUI.mono(13));
				g.setColor(aktiv ? NeonUI.TEXT : NeonUI.GRAU);
				NeonUI.zentriert(g, RAM[i] + " GB", x + 2, 4, 64, 34);
			}
			g.dispose();
		}
	}
}
