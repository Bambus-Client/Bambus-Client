package de.bambus.launcher;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * Autofix-Fenster: zeigt, was mit den Mods nicht stimmt (siehe {@link ModPruefung}), und behebt es auf Knopfdruck.
 * Läuft vor jedem Start, über „MODS PRÜFEN“ im geöffneten Profil und nach einem gescheiterten Start ({@link Startwaechter}).
 */
final class ModAutofix extends JDialog {

	static final int BEHEBEN = 0, WEITER = 1, ABBRECHEN = 2;
	/** Farbe für „abgeschaltet“: kein Fehler, aber gut zu wissen. */
	private static final Color AUS = new Color(0xFFC857);
	private static final int B = 720, H = 560, ZEILE = 78;

	/** Wann das Fenster aufgeht: vor SPIELEN, über „MODS PRÜFEN“ oder weil Minecraft nicht gestartet ist. */
	private enum Anlass { VOR_START, PRUEFUNG, FEHLSTART }

	private final List<ModPruefung.Problem> probleme;
	private final List<String> erledigt;
	private final Anlass anlass;
	private int wahl = ABBRECHEN;

	private ModAutofix(BambusLauncher l, List<ModPruefung.Problem> probleme, List<String> erledigt, Anlass anlass, boolean beheben) {
		super(l, Sprache.t("Mods prüfen"), true);
		this.probleme = probleme;
		this.erledigt = erledigt;
		this.anlass = anlass;
		setUndecorated(true);
		setSize(B, H);
		setLocationRelativeTo(l);
		JPanel p = new JPanel(null) {
			@Override protected void paintComponent(Graphics gr) { zeichne(NeonUI.glatt(gr)); }
		};
		setContentPane(p);

		NeonUI.UmrissKnopf zu = new NeonUI.UmrissKnopf("✕", NeonUI.GRAU);
		zu.setBounds(B - 54, 16, 38, 32);
		zu.addActionListener(e -> waehle(ABBRECHEN));
		p.add(zu);

		// Liste: erst was erledigt wurde, dann die offenen Probleme
		JPanel liste = new JPanel(null);
		liste.setOpaque(false);
		int y = 0;
		for (String e : erledigt) {
			Erledigt z = new Erledigt(e);
			z.setBounds(0, y, B - 90, 30);
			liste.add(z);
			y += 34;
		}
		if (!erledigt.isEmpty() && !probleme.isEmpty()) y += 8;
		for (ModPruefung.Problem pr : probleme) {
			Karte k = new Karte(pr);
			k.setBounds(0, y, B - 90, ZEILE - 8);
			liste.add(k);
			y += ZEILE;
		}
		liste.setPreferredSize(new Dimension(B - 90, Math.max(y, 10)));
		p.add(SeiteMods.scroll(liste, 40, 128, B - 80, H - 128 - 100));

		int kx = 40;
		if (beheben) {
			NeonUI.SpielKnopf fix = new NeonUI.SpielKnopf("AUTOMATISCH BEHEBEN");
			fix.setFont(NeonUI.titel(15));
			fix.setBounds(kx, H - 80, 280, 52);
			fix.addActionListener(e -> waehle(BEHEBEN));
			p.add(fix);
			kx += 296;
		}
		boolean alleOk = probleme.isEmpty();
		if (anlass == Anlass.VOR_START) {
			javax.swing.JButton weiter;
			if (alleOk) {
				weiter = new NeonUI.SpielKnopf("STARTEN");
				weiter.setFont(NeonUI.titel(15));
				weiter.setBounds(kx, H - 80, 280, 52);
				kx += 296;
			} else {
				weiter = new NeonUI.UmrissKnopf("TROTZDEM STARTEN", NeonUI.GRAU);
				weiter.setBounds(kx, H - 73, 190, 38);
				kx += 206;
			}
			weiter.addActionListener(e -> waehle(WEITER));
			p.add(weiter);
			NeonUI.UmrissKnopf abbrechen = new NeonUI.UmrissKnopf("ABBRECHEN", NeonUI.GRAU);
			abbrechen.setBounds(kx, H - 73, 140, 38);
			abbrechen.addActionListener(e -> waehle(ABBRECHEN));
			p.add(abbrechen);
		} else {
			NeonUI.UmrissKnopf schliessen = new NeonUI.UmrissKnopf("SCHLIESSEN", NeonUI.GRAU);
			schliessen.setBounds(kx, H - 73, 150, 38);
			schliessen.addActionListener(e -> waehle(WEITER));
			p.add(schliessen);
		}
		getRootPane().registerKeyboardAction(e -> waehle(ABBRECHEN), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
				JComponent.WHEN_IN_FOCUSED_WINDOW);
	}

	private void waehle(int w) {
		wahl = w;
		dispose();
	}

	private void zeichne(Graphics2D g) {
		g.setColor(NeonUI.HG);
		g.fillRect(0, 0, B, H);
		NeonUI.gitter(g, 0, 0, B, H, 24, NeonUI.alpha(NeonUI.NEON, 8));
		boolean ok = probleme.isEmpty(), abgeschaltet = false;
		for (String e : erledigt) abgeschaltet |= e.startsWith("○");
		Color farbe = ok ? NeonUI.NEON : NeonUI.PINK;
		NeonUI.leuchten(g, new RoundRectangle2D.Float(1, 1, B - 3, H - 3, 18, 18), farbe, 2);
		g.setFont(NeonUI.mono(12));
		g.setColor(farbe);
		g.drawString("● " + Sprache.t("AUTOFIX"), 40, 44);
		g.setFont(NeonUI.titel(26));
		String titel = ok ? (erledigt.isEmpty() ? "ALLES IN ORDNUNG" : "AUTOFIX FERTIG")
				: probleme.size() == 1 ? "1 PROBLEM MIT DEN MODS" : probleme.size() + " PROBLEME MIT DEN MODS";
		NeonUI.leuchtText(g, Sprache.t(titel), 40, 80, NeonUI.TEXT, 1);
		g.setFont(NeonUI.normal(13));
		g.setColor(NeonUI.GRAU);
		String unter = ok ? (erledigt.isEmpty() ? "Keine Probleme gefunden – alle Mods passen zusammen und zur Minecraft-Version."
				: abgeschaltet ? "Die Mods passen jetzt zusammen. Gelb: abgeschaltet, unter PROFILE wieder einschaltbar."
				: "Alles behoben – die Mods passen jetzt zusammen.")
				: !erledigt.isEmpty() ? "Das ließ sich nicht automatisch lösen – bitte unter PROFILE anpassen."
				: anlass == Anlass.FEHLSTART ? "Minecraft ist nicht gestartet. Schließe zuerst sein Fehlerfenster, dann lass Bambus es beheben."
				: anlass == Anlass.VOR_START ? "So würde Minecraft nicht starten. Der Autofix kann das meiste selbst lösen."
				: "Der Autofix kann das meiste selbst lösen.";
		g.drawString(NeonUI.passend(g, Sprache.t(unter), B - 80), 40, 106);
		g.dispose();
	}

	/** Eine erledigte Aufgabe („✓ …“, „○ …“ = Mod abgeschaltet, „✕ …“ = Fehlschlag). */
	private static final class Erledigt extends JComponent {
		private final String text;
		private final String zeichen;

		Erledigt(String text) {
			this.zeichen = text.substring(0, 1);
			this.text = text.substring(2);
			setToolTipText(this.text);
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			Color farbe = zeichen.equals("✓") ? NeonUI.NEON : zeichen.equals("○") ? AUS : NeonUI.PINK;
			g.setColor(NeonUI.alpha(farbe, 22));
			g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
			g.setFont(NeonUI.titel(13));
			g.setColor(farbe);
			g.drawString(zeichen, 12, 20);
			g.setFont(NeonUI.normal(13));
			g.setColor(NeonUI.TEXT);
			g.drawString(NeonUI.passend(g, Sprache.t(text), getWidth() - 50), 34, 20);
			g.dispose();
		}
	}

	/** Ein Problem: was los ist, warum, und was der Autofix tun würde. */
	private static final class Karte extends JComponent {
		private final ModPruefung.Problem p;

		Karte(ModPruefung.Problem p) {
			this.p = p;
			setToolTipText("<html>" + esc(Sprache.t(p.text)) + "<br>→ " + esc(Sprache.t(p.loesung)) + "</html>");
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			boolean fix = p.behebung != null;
			Color farbe = fix ? NeonUI.NEON : NeonUI.PINK;
			RoundRectangle2D form = new RoundRectangle2D.Float(0.5f, 0.5f, b - 2, h - 2, 12, 12);
			g.setColor(NeonUI.KARTE);
			g.fill(form);
			g.setStroke(new BasicStroke(1f));
			g.setColor(NeonUI.LINIE);
			g.draw(form);
			g.setColor(NeonUI.PINK);
			g.fillRoundRect(1, 10, 3, h - 22, 3, 3);
			int tb = b - 34;
			g.setFont(NeonUI.titel(14));
			g.setColor(NeonUI.TEXT);
			g.drawString(NeonUI.passend(g, Sprache.t(p.titel), tb), 18, 22);
			g.setFont(NeonUI.normal(12));
			g.setColor(NeonUI.GRAU);
			g.drawString(NeonUI.passend(g, Sprache.t(p.text), tb), 18, 41);
			g.setFont(NeonUI.normal(12));
			g.setColor(farbe);
			String loesung = (fix ? "→ " : "Von Hand: ") + Sprache.t(p.loesung);
			g.drawString(NeonUI.passend(g, loesung, tb), 18, 60);
			g.dispose();
		}

		private static String esc(String s) {
			return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
		}
	}

	// ================================================================ Ablauf

	/** Zeigt das Fenster (auch aus einem Hintergrund-Thread) und gibt die Wahl zurück. */
	private static int zeige(BambusLauncher l, List<ModPruefung.Problem> p, List<String> erledigt, Anlass anlass, boolean beheben) {
		int[] wahl = {ABBRECHEN};
		Runnable r = () -> {
			ModAutofix d = new ModAutofix(l, p, new ArrayList<>(erledigt), anlass, beheben);
			if (anlass == Anlass.FEHLSTART) {   // Minecraft liegt davor – das Fenster nach vorn holen
				l.setState(java.awt.Frame.NORMAL);
				l.toFront();
			}
			d.setVisible(true);
			wahl[0] = d.wahl;
		};
		if (SwingUtilities.isEventDispatchThread()) {
			r.run();
		} else {
			try {
				SwingUtilities.invokeAndWait(r);
			} catch (Exception e) {
				return anlass == Anlass.VOR_START ? WEITER : ABBRECHEN;   // Fenster ging nicht auf – den Start nicht blockieren
			}
		}
		return wahl[0];
	}

	/** Höchstens so oft wird nach dem Beheben neu eingerichtet und geprüft. */
	private static final int MAX_RUNDEN = 8;

	/**
	 * Prüft den Mods-Ordner des aktiven Profils (nachdem er eingerichtet wurde) und behebt auf Wunsch die Probleme –
	 * ein Klick genügt, auch wenn eine Lösung das nächste Problem aufdeckt. Im Hintergrund-Thread aufrufen.
	 * Gibt zurück, ob gestartet werden soll (vorStart) – ohne Probleme immer true.
	 */
	static boolean ablauf(BambusLauncher l, Installer installer, ModVerwaltung mods, Installer.Fortschritt f, boolean vorStart) {
		f.melde("Mods werden geprüft …", 92);
		if (!vorStart) frischeProfilAuf(installer);
		Anlass anlass = vorStart ? Anlass.VOR_START : Anlass.PRUEFUNG;
		List<String> erledigt = new ArrayList<>();
		List<ModPruefung.Problem> probleme = ModPruefung.pruefe(installer, mods, new HashSet<>());
		if (probleme.isEmpty()) {
			if (!vorStart) zeige(l, probleme, erledigt, anlass, false);
			return true;
		}
		boolean behebbar = false;
		for (ModPruefung.Problem p : probleme) behebbar |= p.behebung != null;
		int wahl = zeige(l, probleme, erledigt, anlass, behebbar);
		if (wahl == BEHEBEN) {
			probleme = behebe(installer, mods, f, erledigt);
			wahl = zeige(l, probleme, erledigt, anlass, false);
		}
		return wahl == WEITER;
	}

	/**
	 * Minecraft ist gerade nicht gestartet, z. B. aus dem Minecraft Launcher: zeigt, woran es liegt, und behebt es auf
	 * Wunsch. Passen die Mods zusammen, liegt es an der Mod, die abgestürzt ist (absturz, null = unbekannt).
	 */
	static void nachFehlstart(BambusLauncher l, Installer installer, ModVerwaltung mods, ModPruefung.Problem absturz) {
		List<ModPruefung.Problem> probleme = ModPruefung.pruefe(installer, mods, new HashSet<>());
		boolean abgestuerzt = probleme.isEmpty() && absturz != null;
		if (abgestuerzt) probleme = Collections.singletonList(absturz);
		if (probleme.isEmpty()) return;   // schon behoben, z. B. vom Startschutz im Spiel
		if (zeige(l, probleme, Collections.emptyList(), Anlass.FEHLSTART, true) != BEHEBEN) return;
		List<String> erledigt = new ArrayList<>();
		if (abgestuerzt) {
			try {
				String was = absturz.behebung.beheben();
				if (was != null) erledigt.add("○ " + was);
			} catch (Exception e) {
				erledigt.add("✕ " + absturz.titel + ": " + grund(e));
			}
		}
		frischeProfilAuf(installer);
		zeige(l, behebe(installer, mods, (text, prozent) -> { }, erledigt), erledigt, Anlass.FEHLSTART, false);
	}

	private static void frischeProfilAuf(Installer installer) {
		try {
			installer.frischeProfilAuf();
		} catch (IOException ignoriert) {
			// kein Netz – SPIELEN richtet das Profil ohnehin neu ein
		}
	}

	/**
	 * Behebt Runde für Runde, bis nichts mehr klemmt. Jedes Problem bekommt erst seine eigentliche Lösung; hilft die
	 * nicht oder kommt es wieder, wird die Mod abgeschaltet. So dreht sich der Autofix nie im Kreis.
	 * Gibt zurück, was übrig bleibt; in „erledigt“ steht, was passiert ist.
	 */
	static List<ModPruefung.Problem> behebe(Installer installer, ModVerwaltung mods, Installer.Fortschritt f, List<String> erledigt) {
		Set<String> versucht = new HashSet<>(), aufgegeben = new HashSet<>();
		for (int runde = 0; ; runde++) {
			List<ModPruefung.Problem> probleme = ModPruefung.pruefe(installer, mods, aufgegeben);
			if (probleme.isEmpty() || runde == MAX_RUNDEN) return probleme;
			Set<String> geaendert = new HashSet<>();
			boolean etwasGetan = false;
			for (ModPruefung.Problem p : probleme) {
				// Eine der Mods wurde in dieser Runde schon geändert: erst neu prüfen, vielleicht passt es jetzt
				if (!Collections.disjoint(p.beteiligt, geaendert)) continue;
				f.melde("Autofix: " + p.titel, 93);
				String ergebnis = loese(p, versucht);
				if (ergebnis == null) continue;
				if (!erledigt.contains(ergebnis)) erledigt.add(ergebnis);
				if (ergebnis.startsWith("✕")) continue;
				geaendert.addAll(p.beteiligt);
				etwasGetan = true;
			}
			if (!etwasGetan) return probleme;
			f.melde("Mods werden neu eingerichtet …", 94);
			for (String h : mods.installiere(f, 94, 98)) {
				if (!installer.letzteHinweise.contains(h)) installer.letzteHinweise.add(h);
			}
		}
	}

	/** „✓ …“ = behoben, „○ …“ = abgeschaltet, „✕ …“ = ging nicht, null = schon alles versucht. */
	private static String loese(ModPruefung.Problem p, Set<String> versucht) {
		String grund = null;
		if (p.behebung != null && versucht.add(p.kennung)) {
			try {
				return "✓ " + p.behebung.beheben();
			} catch (Exception e) {
				grund = grund(e);
				if (p.notloesung == null) return "✕ " + p.titel + ": " + grund;
			}
		}
		if (p.notloesung == null || !versucht.add(p.kennung + "!")) return null;
		try {
			return "○ " + p.notloesung.beheben() + (grund == null ? "" : " (" + grund + ")");
		} catch (Exception e) {
			return "✕ " + p.titel + ": " + grund(e);
		}
	}

	private static String grund(Exception e) {
		boolean netz = e instanceof java.net.UnknownHostException || e instanceof java.net.SocketException
				|| e instanceof java.net.SocketTimeoutException || e instanceof javax.net.ssl.SSLException;
		return netz ? "Modrinth nicht erreichbar" : e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
	}
}
