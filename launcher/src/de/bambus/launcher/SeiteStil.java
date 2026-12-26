package de.bambus.launcher;

import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/** Style Manager: Aufbau des Launchers, fertige und eigene Styles, darunter alles zum Anpassen (Hintergrund, Farbe, Knöpfe, Design). */
final class SeiteStil extends JPanel {

	private static final int X = BambusLauncher.SEITE_X, B = BambusLauncher.SEITE_B;
	private static final int SPALTEN = 5, ABSTAND = 10, KARTE_B = (B - (SPALTEN - 1) * ABSTAND) / SPALTEN, KARTE_H = 90;
	private static final int AUFBAU_B = (B - ABSTAND) / 2, AUFBAU_H = 156;
	private static final int MAX_NAME = 20;

	private final BambusLauncher l;
	private final JPanel inhalt = new JPanel(null);
	/** Kleine Standbilder der Hintergründe, einmal gezeichnet – sonst liefen hier über ein Dutzend Animationen gleichzeitig. */
	private final Map<String, BufferedImage> vorschau = new HashMap<>();

	SeiteStil(BambusLauncher l) {
		this.l = l;
		setOpaque(false);
		setLayout(null);
		inhalt.setOpaque(false);
		add(SeiteMods.scroll(inhalt, X, 106, B + 14, 502));
		baue();
	}

	private void baue() {
		inhalt.removeAll();
		int y = titel("LAUNCHER", 0), i = 0;
		AufbauKarte oben = new AufbauKarte(Aufbau.OBEN, "Leiste oben", "Großes Startbild,", "Profile als Kacheln"),
				links = new AufbauKarte(Aufbau.LINKS, "Leiste links", "Alle Seiten untereinander,", "Übersicht auf dem Start");
		oben.setBounds(0, y, AUFBAU_B, AUFBAU_H);
		links.setBounds(AUFBAU_B + ABSTAND, y, AUFBAU_B, AUFBAU_H);
		inhalt.add(oben);
		inhalt.add(links);
		y = titel("STYLES", y + AUFBAU_H + 16);
		for (Stil s : Stil.FERTIG) lege(new StilKarte(s, false), i++, y);
		for (Stil s : l.stile) lege(new StilKarte(s, true), i++, y);
		lege(new SpeicherKarte(), i++, y);
		y += (i + SPALTEN - 1) / SPALTEN * (KARTE_H + ABSTAND) + 6;

		y = titel("HINTERGRUND", y);
		int anzahl = Hintergründe.ARTEN.length, b = (B - (anzahl - 1) * 10) / anzahl;
		for (int h = 0; h < anzahl; h++) {
			HintergrundKarte k = new HintergrundKarte(Hintergründe.ARTEN[h][0], Hintergründe.ARTEN[h][1]);
			k.setBounds(h * (b + 10), y, b, 70);
			inhalt.add(k);
		}
		y = titel("FARBE", y + 70 + 16);
		Farbwahl farben = new Farbwahl();
		farben.setBounds(0, y, B, 38);
		inhalt.add(farben);
		y += 38 + 16;

		int x = 0;
		if (NeonUI.neu) {
			titel("PLAY-BUTTON", y);
			for (String[] k : NeonUI.SPIELKNOEPFE) {
				KnopfProbe p = new KnopfProbe(k[0], k[1]);
				p.setBounds(x, y + 24, 122, 48);
				inhalt.add(p);
				x += 128;
			}
			x += 22;
			titel("ECKEN", x, y);
			x = wahl(x, y, "RUND", null, () -> !NeonUI.kantig, () -> NeonUI.kantig = false);
			x = wahl(x, y, "KANTIG", null, () -> NeonUI.kantig, () -> NeonUI.kantig = true) + 22;
		}
		titel("DESIGN", x, y);
		x = wahl(x, y, "NEU", "Neues Design im Launcher und im Spiel (Launcher: nach Neustart)",
				() -> l.client.wert("neuesDesign", true), () -> l.client.setze("neuesDesign", true));
		wahl(x, y, "KLASSISCH", "Klassischer Neon-Look im Launcher und im Spiel (Launcher: nach Neustart)",
				() -> !l.client.wert("neuesDesign", true), () -> l.client.setze("neuesDesign", false));
		inhalt.setPreferredSize(new Dimension(B, y + 74));
		inhalt.revalidate();
		inhalt.repaint();
	}

	private void lege(JComponent karte, int i, int y) {
		karte.setBounds(i % SPALTEN * (KARTE_B + ABSTAND), y + i / SPALTEN * (KARTE_H + ABSTAND), KARTE_B, KARTE_H);
		inhalt.add(karte);
	}

	private int titel(String text, int y) {
		return titel(text, 0, y);
	}

	/** Überschrift eines Abschnitts; zurück kommt die Höhe, in der sein Inhalt beginnt. */
	private int titel(String text, int x, int y) {
		JComponent t = new JComponent() {
			@Override
			protected void paintComponent(Graphics graphics) {
				Graphics2D g = NeonUI.glatt(graphics);
				g.setFont(NeonUI.neu ? NeonUI.titel(15) : NeonUI.mono(12));
				g.setColor(NeonUI.neu ? NeonUI.TEXT : NeonUI.NEON);
				g.drawString(text, 0, 15);
				g.dispose();
			}
		};
		t.setBounds(x, y, 200, 22);
		inhalt.add(t);
		return y + 26;
	}

	/** Knopf, der leuchtet, solange seine Auswahl gilt; zurück kommt der Platz für den nächsten. */
	private int wahl(int x, int y, String text, String tipp, java.util.function.BooleanSupplier gewaehlt, Runnable waehle) {
		NeonUI.UmrissKnopf k = new NeonUI.UmrissKnopf(text, gewaehlt.getAsBoolean() ? NeonUI.NEON : NeonUI.GRAU);
		k.setBounds(x, y + 30, 96, 36);
		k.setToolTipText(tipp);
		k.addActionListener(e -> {
			waehle.run();
			uebernommen();
		});
		inhalt.add(k);
		return x + 102;
	}

	// ============================================================ Anwenden und speichern

	/** Speichert die Auswahl und zeigt sie im ganzen Launcher. */
	private void uebernommen() {
		l.speichereLauncherEinstellungen();
		baue();
		l.neuGestalten();
	}

	private Stil aktuell(String name) {
		return new Stil(name, l.hintergrund, NeonUI.thema(), eigeneFarben(), NeonUI.spielKnopf, NeonUI.kantig);
	}

	private void wendeAn(Stil s) {
		if (!setzeHintergrund(s.hintergrund, false)) return;
		if (s.thema == NeonUI.EIGEN) {
			int[] f = new int[3];
			for (int i = 0; i < 3; i++) f[i] = s.farben()[i].getRGB() & 0xFFFFFF;
			NeonUI.eigeneFarben(f[0], f[1], f[2]);
			l.client.setze("themaEigen", s.eigeneFarben);
		}
		NeonUI.spielKnopf = s.spielKnopf;
		NeonUI.kantig = s.kantig;
		setzeFarbe(s.thema);
	}

	private void speichere() {
		String name = Meldung.eingabe(this, Sprache.t("Wie soll dein Style heißen?"), Sprache.t("Style speichern"), Sprache.t("Mein Style"));
		if (name == null || name.trim().isEmpty()) return;
		String kurz = name.trim().substring(0, Math.min(MAX_NAME, name.trim().length()));
		l.stile.removeIf(s -> s.name.equalsIgnoreCase(kurz));
		l.stile.add(aktuell(kurz));
		uebernommen();
	}

	/** Merkt sich den Aufbau und bietet den Neustart an, der ihn zeigt. */
	private void waehleAufbau(String neu) {
		if (neu.equals(l.aufbau)) return;
		l.aufbau = neu;
		uebernommen();
		if (neu.equals(Aufbau.LINKS) == Aufbau.MIT_LEISTE_LINKS) return;   // zurück zu dem, der gerade läuft
		if (Meldung.frage(this, Sprache.t("Der andere Launcher erscheint nach einem Neustart. Jetzt neu starten?"), Sprache.t("Launcher wechseln"),
				"NEU STARTEN", "SPÄTER") && !l.jetztNeuStarten()) {
			Meldung.zeige(this, Sprache.t("Bitte schließe den Launcher und öffne ihn wieder."), Sprache.t("Launcher wechseln"), Meldung.Art.INFO);
		}
	}

	private void loesche(Stil s) {
		if (!Meldung.frage(this, "„" + s.name + "“ " + Sprache.t("löschen?"), Sprache.t("Style löschen"), "LÖSCHEN", "ABBRECHEN", Meldung.Art.WARNUNG)) return;
		l.stile.remove(s);
		uebernommen();
	}

	/** Gilt auch im Bambus-Hauptmenü im Spiel. false = Bildauswahl abgebrochen, nichts geändert. */
	private boolean setzeHintergrund(String id, boolean neuesBild) {
		if (id.equals("bild") && (neuesBild || !Hintergründe.hatBild()) && !waehleBild()) return false;
		if (id.equals(l.hintergrund) && !neuesBild) return true;
		l.hintergrund = id;
		l.client.setze("menueHintergrund", id);
		l.belohne("hintergrund");
		if (id.equals("bild")) l.fortschritt.erfolg("bild");
		return true;
	}

	/** Gleiche Themen und gleiche Einstellung wie im Spiel. */
	private void setzeFarbe(int thema) {
		if (thema != NeonUI.thema()) {
			l.client.setze("thema", thema);
			l.fortschritt.farbeGesehen(thema);
			l.belohne("thema");
		}
		NeonUI.themaAnwenden(thema);
		uebernommen();
	}

	private static String eigeneFarben() {
		return String.format("%06X,%06X,%06X", NeonUI.eigeneFarbe(0), NeonUI.eigeneFarbe(1), NeonUI.eigeneFarbe(2));
	}

	/**
	 * Eigenes Hintergrundbild aussuchen: wird als PNG in den config-Ordner kopiert
	 * (höchstens 2560 Pixel breit), damit auch die Mod es im Bambus-Hauptmenü zeigen kann.
	 */
	private boolean waehleBild() {
		java.io.File datei = DateiWahl.oeffnen(this, Sprache.t("Hintergrundbild aussuchen"), DateiWahl.BILDER);
		if (datei == null) return false;
		try {
			java.awt.image.BufferedImage bild = javax.imageio.ImageIO.read(datei);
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
			vorschau.clear();
			return true;
		} catch (Exception ex) {
			Meldung.zeige(this, Sprache.t("Das Bild konnte nicht gelesen werden. Probier ein anderes PNG oder JPG."), Sprache.t("Hintergrundbild"), Meldung.Art.WARNUNG);
			return false;
		}
	}

	/**
	 * Dialog zum Selbermischen: drei Farben (Haupt, Akzent, zweiter Akzent).
	 * Die Farben gelten auch im Spiel, weil sie mit in die bambus.json geschrieben werden.
	 */
	private boolean mischen() {
		String[] namen = {"Hauptfarbe", "Akzentfarbe", "Zweite Akzentfarbe"};
		Color[] start = new Color[namen.length];
		for (int i = 0; i < start.length; i++) start[i] = new Color(NeonUI.eigeneFarbe(i));
		Color[] neu = Farbmischer.mische(this, Sprache.t("Eigene Farben mischen"), namen, start, "Die Farben gelten auch im Spiel.");
		if (neu == null) return false;
		int[] farben = new int[neu.length];
		for (int i = 0; i < neu.length; i++) farben[i] = neu[i].getRGB() & 0xFFFFFF;
		NeonUI.eigeneFarben(farben[0], farben[1], farben[2]);
		l.client.setze("themaEigen", eigeneFarben());
		return true;
	}

	// ============================================================ Zeichnen

	@Override
	protected void paintComponent(Graphics graphics) {
		Graphics2D g = NeonUI.glatt(graphics);
		g.setFont(NeonUI.titel(30));
		NeonUI.leuchtText(g, "STYLE MANAGER", X, 62, NeonUI.TEXT, 1);
		g.setFont(NeonUI.normal(13));
		g.setColor(NeonUI.GRAU);
		g.drawString(l.client.wert("neuesDesign", true) != NeonUI.neu ? "Das andere Design wird beim nächsten Start des Launchers übernommen."
				: "Fertigen Style wählen oder selbst bauen – Hintergrund und Farbe gelten auch im Spiel.", X, 86);
		g.dispose();
	}

	/** Standbild eines Hintergrunds in diesen drei Farben, füllt die Fläche. */
	private void zeichneVorschau(Graphics2D g, String id, Color[] farben, int b, int h) {
		String schluessel = id + farben[0] + farben[1] + farben[2];
		BufferedImage bild = vorschau.get(schluessel);
		if (bild == null) {
			bild = new BufferedImage(2 * KARTE_B, 2 * KARTE_H, BufferedImage.TYPE_INT_RGB);
			Graphics2D v = NeonUI.glatt(bild.createGraphics());
			v.scale(0.5, 0.5);   // größer gezeichnet und verkleinert: so wirken Muster und Linien wie im Fenster
			v.setColor(NeonUI.HG);
			v.fillRect(0, 0, 4 * KARTE_B, 4 * KARTE_H);
			Hintergründe.standbild(v, id, farben, 4 * KARTE_B, 4 * KARTE_H);
			v.dispose();
			vorschau.put(schluessel, bild);
		}
		int hoehe = Math.max(h, b * KARTE_H / KARTE_B);
		g.drawImage(bild, 0, (h - hoehe) / 2, b, hoehe, null);
	}

	/** Anklickbare Karte mit runden Ecken; der Rand zeigt, ob sie gewählt ist. */
	private abstract static class Kachel extends JComponent {
		boolean ueber;

		Kachel() {
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) { klick(e.getX(), e.getY()); }
			});
		}

		abstract void klick(int x, int y);

		abstract boolean gewaehlt();

		abstract void male(Graphics2D g, int b, int h);

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			RoundRectangle2D form = new RoundRectangle2D.Float(1, 1, b - 2, h - 2, 16, 16);
			g.setColor(ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
			g.fill(form);
			java.awt.Shape clip = g.getClip();
			NeonUI.schneide(g, form);
			male(g, b, h);
			g.setClip(clip);
			g.setStroke(new BasicStroke(gewaehlt() ? 2f : 1f));
			g.setColor(gewaehlt() ? NeonUI.NEON : ueber ? new Color(255, 255, 255, 110) : new Color(255, 255, 255, 36));
			g.draw(form);
			g.dispose();
		}

		/** Name unten links auf einem dunklen Verlauf. */
		static void unterschrift(Graphics2D g, String text, int b, int h) {
			g.setPaint(new GradientPaint(0, h * 0.4f, new Color(6, 11, 15, 0), 0, h, new Color(6, 11, 15, 220)));
			g.fillRect(0, 0, b, h);
			g.setColor(Color.WHITE);
			g.setFont(NeonUI.passendeSchrift(g, NeonUI.neu ? NeonUI.titel(13) : NeonUI.mono(10), Sprache.ruhig(Sprache.t(text)), b - 20));
			g.drawString(text, 10, h - 11);
		}
	}

	/** Ein Aufbau des Launchers mit seinem Bild: Ein Klick auf das Bild zeigt es groß, daneben wählt er ihn aus. */
	private final class AufbauKarte extends Kachel {
		private static final int BILD_B = 226, RAND = 10;
		private final String id, name;
		private final String[] text;

		AufbauKarte(String id, String name, String... text) {
			this.id = id;
			this.name = name;
			this.text = text;
			addMouseMotionListener(new MouseAdapter() {
				@Override public void mouseMoved(MouseEvent e) { ueberBild(aufBild(e.getX())); }
			});
			addMouseListener(new MouseAdapter() {
				@Override public void mouseExited(MouseEvent e) { ueberBild(false); }
			});
		}

		private boolean ueberBild;

		private void ueberBild(boolean wert) {
			if (wert == ueberBild) return;
			ueberBild = wert;
			repaint();
		}

		private boolean aufBild(int x) {
			return x < RAND + BILD_B;
		}

		@Override
		void klick(int x, int y) {
			if (!aufBild(x) || AufbauFenster.zeige(this, id, Sprache.t(name), !gewaehlt())) waehleAufbau(id);
		}

		@Override
		boolean gewaehlt() {
			return id.equals(l.aufbau);
		}

		@Override
		void male(Graphics2D g, int b, int h) {
			RoundRectangle2D form = new RoundRectangle2D.Float(RAND, RAND, BILD_B, h - 2 * RAND, 10, 10);
			java.awt.Shape clip = g.getClip();
			NeonUI.schneide(g, form);
			g.drawImage(klein(), RAND, RAND, BILD_B, h - 2 * RAND, null);
			if (ueberBild) {
				g.setColor(new Color(6, 11, 15, 120));
				g.fill(form);
			}
			g.setClip(clip);
			g.setStroke(new BasicStroke(1f));
			g.setColor(new Color(255, 255, 255, ueberBild ? 140 : 50));
			g.draw(form);
			int x = RAND + BILD_B, y = h - RAND;   // Lupe: hier geht es zur großen Ansicht
			g.setColor(new Color(6, 11, 15, 210));
			g.fillRoundRect(x - 36, y - 36, 30, 30, 8, 8);
			NeonUI.icon(g, "suche", x - 29, y - 29, 16, ueberBild ? NeonUI.NEON : Color.WHITE);

			int tx = x + 18;
			g.setFont(NeonUI.titel(17));
			g.setColor(NeonUI.TEXT);
			g.drawString(name, tx, 40);
			g.setFont(NeonUI.normal(12));
			g.setColor(NeonUI.GRAU);
			for (int i = 0; i < text.length; i++) g.drawString(NeonUI.passend(g, text[i], b - tx - 12), tx, 64 + i * 18);
			if (gewaehlt()) {
				NeonUI.icon(g, "haken", tx, h - 32, 16, NeonUI.NEON);
				g.setColor(NeonUI.NEON);
				g.drawString("Ausgewählt", tx + 22, h - 20);
			}
		}

		/** Das Bild in doppelter Kartengröße – sauber verkleinert und auch vergrößert noch scharf. */
		private BufferedImage klein() {
			return vorschau.computeIfAbsent("aufbau-" + id + Sprache.englisch(), k -> {
				int b = 2 * BILD_B, h = 2 * (AUFBAU_H - 2 * RAND);
				BufferedImage i = new BufferedImage(b, h, BufferedImage.TYPE_INT_RGB);
				BufferedImage gross = AufbauFenster.bild(id);
				if (gross == null) return i;
				double s = Math.max(b / (double) gross.getWidth(), h / (double) gross.getHeight());
				int zb = (int) Math.ceil(gross.getWidth() * s), zh = (int) Math.ceil(gross.getHeight() * s);
				i.createGraphics().drawImage(gross.getScaledInstance(zb, zh, java.awt.Image.SCALE_SMOOTH), (b - zb) / 2, (h - zh) / 2, null);
				return i;
			});
		}
	}

	/** Ein Style als kleines Bild des Launchers; eigene lassen sich über das X löschen. */
	private final class StilKarte extends Kachel {
		private final Stil s;
		private final boolean eigen;

		StilKarte(Stil s, boolean eigen) {
			this.s = s;
			this.eigen = eigen;
		}

		private boolean aufX(int x, int y) {
			return eigen && x > getWidth() - 30 && y < 30;
		}

		@Override
		void klick(int x, int y) {
			if (aufX(x, y)) loesche(s);
			else if (!gewaehlt()) wendeAn(s);
		}

		@Override
		boolean gewaehlt() {
			return s.gleicht(aktuell(""));
		}

		@Override
		void male(Graphics2D g, int b, int h) {
			Color[] farben = s.farben();
			zeichneVorschau(g, s.hintergrund, farben, b, h);
			unterschrift(g, s.name, b, h);
			g.setColor(new Color(255, 255, 255, 220));
			g.fillRoundRect(12, 14, 58, 8, 8, 8);
			g.setColor(new Color(255, 255, 255, 110));
			g.fillRoundRect(12, 26, 38, 4, 4, 4);
			int rund = s.kantig ? 0 : 8;
			NeonUI.spielFlaeche(g, new RoundRectangle2D.Float(12, 37, 52, 19, rund, rund), s.spielKnopf, farben[0], farben[1], false, false);
			NeonUI.icon(g, "spielen", 33, 41, 11, Color.WHITE);
			if (eigen && ueber) {
				g.setColor(new Color(6, 11, 15, 190));
				g.fillRoundRect(b - 29, 7, 22, 22, 10, 10);
				NeonUI.icon(g, "x", b - 24, 12, 12, Color.WHITE);
			}
		}
	}

	/** Letzte Karte: speichert das aktuelle Aussehen als eigenen Style. */
	private final class SpeicherKarte extends Kachel {
		@Override void klick(int x, int y) { speichere(); }

		@Override boolean gewaehlt() { return false; }

		@Override
		void male(Graphics2D g, int b, int h) {
			NeonUI.icon(g, "plus", b / 2 - 11, h / 2 - 25, 22, NeonUI.TEXT);
			g.setColor(ueber ? NeonUI.TEXT : NeonUI.LEISE);
			g.setFont(NeonUI.passendeSchrift(g, NeonUI.normal(13), Sprache.t("Aktuellen speichern"), b - 16));
			NeonUI.zentriert(g, "Aktuellen speichern", 0, h / 2 + 8, b, 20);
		}
	}

	private final class HintergrundKarte extends Kachel {
		private final String id, name;

		HintergrundKarte(String id, String name) {
			this.id = id;
			this.name = name;
			if (id.equals("bild")) setToolTipText("Eigenes Bild als Hintergrund – gilt auch im Bambus-Hauptmenü im Spiel");
		}

		@Override
		void klick(int x, int y) {
			if (setzeHintergrund(id, id.equals("bild") && gewaehlt())) uebernommen();   // nochmal auf das eigene Bild: ein anderes aussuchen
		}

		@Override
		boolean gewaehlt() {
			return id.equals(l.hintergrund);
		}

		@Override
		void male(Graphics2D g, int b, int h) {
			if (id.equals("bild") && !Hintergründe.hatBild()) NeonUI.icon(g, "plus", b / 2 - 9, h / 2 - 20, 18, NeonUI.LEISE);
			else zeichneVorschau(g, id, NeonUI.themaFarben(NeonUI.thema()), b, h);
			unterschrift(g, name, b, h);
		}
	}

	/** Ein SPIELEN-Knopf zum Anschauen und Auswählen. */
	private final class KnopfProbe extends NeonUI.Knopf {
		private final String id;

		KnopfProbe(String id, String name) {
			super(name);
			this.id = id;
			addActionListener(e -> {
				NeonUI.spielKnopf = id;
				uebernommen();
			});
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			boolean gewaehlt = id.equals(NeonUI.spielKnopf);
			if (gewaehlt) {
				g.setStroke(new BasicStroke(2f));
				g.setColor(NeonUI.NEON);
				g.draw(new RoundRectangle2D.Float(1, 1, b - 2, h - 2, 18, 18));
			}
			NeonUI.spielFlaeche(g, new RoundRectangle2D.Float(6, 6, b - 12, h - 12, 12, 12), id, NeonUI.NEON, NeonUI.CYAN, ueber, getModel().isPressed());
			g.setFont(NeonUI.titel(13));
			g.setColor(Color.WHITE);
			NeonUI.zentriert(g, getText(), 0, 0, b, h);
			g.dispose();
		}
	}

	/** Farbfelder der Themen; das letzte ist selbst gemischt. */
	private final class Farbwahl extends JComponent {
		private static final int ABSTAND = 8, FB = (B - 7 * ABSTAND) / 8;
		private int ueber = -1;

		Farbwahl() {
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			MouseAdapter m = new MouseAdapter() {
				@Override public void mouseMoved(MouseEvent e) { int u = bei(e.getX()); if (u != ueber) { ueber = u; repaint(); } }
				@Override public void mouseExited(MouseEvent e) { ueber = -1; repaint(); }
				@Override public void mouseClicked(MouseEvent e) {
					int i = bei(e.getX());
					if (i < 0) return;
					if (i < NeonUI.EIGEN || mischen()) setzeFarbe(i);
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
				Color c = rgb ? Color.getHSBColor((System.currentTimeMillis() % 4000L) / 4000f, 0.75f, 1f) : NeonUI.themaFarbe(i);
				g.setColor(i == ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
				g.fillRoundRect(x + 1, 1, FB - 2, h - 3, 14, 14);
				g.setStroke(new BasicStroke(aktiv ? 2f : 1.2f));
				g.setColor(aktiv ? c : NeonUI.LINIE);
				g.drawRoundRect(x + 1, 1, FB - 2, h - 3, 14, 14);
				g.setColor(c);
				if (NeonUI.neu) g.fillOval(x + 11, h / 2 - 8, 15, 15);
				else g.fillRect(x + 9, 10, 14, h - 21);
				g.setFont(NeonUI.mono(10));
				g.setColor(aktiv ? NeonUI.TEXT : NeonUI.GRAU);
				g.drawString(NeonUI.THEMEN[i], x + 34, h / 2 + 4);
			}
			g.dispose();
		}
	}
}
