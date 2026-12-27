package de.bambus.launcher;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import java.awt.BasicStroke;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public final class BambusLauncher extends JFrame {

	static final String VERSION = "3.4.0";

	static final String EINSTELLUNGEN = "launcher.properties";

	static final int BREITE = Aufbau.MIT_LEISTE_LINKS ? 1160 : 1120;
	static final int KOPF = Aufbau.MIT_LEISTE_LINKS ? 46 : 64;
	static final int HOEHE = 616 + KOPF;
	static final int INHALT_X = Aufbau.MIT_LEISTE_LINKS ? LeisteLinks.BREITE : 0, INHALT_B = BREITE - INHALT_X;
	static final int SEITE_B = 880, SEITE_X = (INHALT_B - SEITE_B) / 2;

	private static final String[][] SEITEN = {
			{"start", "START"}, {"mods", "PROFILE"}, {"kosmetik", "GARDEROBE"}, {"server", "SERVER"}, {"quests", "QUESTS"}, {"meinspiel", "MEIN SPIEL"},
	};

	final Installer installer = new Installer(Installer.findeMinecraftOrdner());
	final ClientEinstellungen client = new ClientEinstellungen(installer.spielOrdner);
	final ModVerwaltung mods = new ModVerwaltung(installer);
	final MicrosoftKonto konto = new MicrosoftKonto();
	private final Path launcherDatei = installer.spielOrdner.resolve(EINSTELLUNGEN);

	int ramGb = 4;
	String aufbau = Aufbau.MIT_LEISTE_LINKS ? Aufbau.LINKS : Aufbau.OBEN;
	boolean autoUpdate = true;
	String hintergrund = "bambuswald";
	final List<Stil> stile = new ArrayList<>();
	boolean eingerichtet = false;
	volatile long letzterFehler = System.currentTimeMillis() - 24 * 3600_000L;
	boolean vollbild = false;
	private int fensterBreite = BREITE;
	private Fenstergroesse fenstergroesse;
	private Hintergrund wurzel;
	private final Map<JComponent, Integer> rechts = new LinkedHashMap<>();
	private LeisteLinks leiste;
	private FensterKnopf vollKnopf;
	volatile Updater.Release update;
	volatile String updateStatus = "";
	private UpdateChip updateChip;
	private BlaetterChip blaetterChip;
	boolean taskleisteTippGesehen = false;
	private String seite = "start";

	private final CardLayout karten = new CardLayout() {
		@Override
		public void layoutContainer(Container c) {
			super.layoutContainer(c);
			for (Component k : c.getComponents()) if (k != startScroll) k.setBounds((c.getWidth() - INHALT_B) / 2, 0, INHALT_B, c.getHeight());
		}
	};
	private final JPanel inhalt = new JPanel(karten);
	private final List<NavPunkt> nav = new ArrayList<>();
	private final KontoKnopf kontoKnopf = new KontoKnopf();

	final ModIcons icons = new ModIcons(installer.spielOrdner.resolve("cache").resolve("mod-icons"), this::repaint);
	final Startseite start;
	private final JScrollPane startScroll;
	final SeiteKosmetik kosmetik;
	final SeiteEinstellungen einstellungen;
	final SeiteMods modsSeite;
	final SeiteServer serverSeite;
	SeiteMeinSpiel meinSpielSeite;
	final SeiteHelfer helferSeite;
	SeiteQuests questsSeite;
	final Fortschritt fortschritt = new Fortschritt(client);

	public static void main(String[] args) {
		if (System.getProperty("bambus.vollbild") != null) {
			System.clearProperty("bambus.vollbild");
			System.clearProperty("sun.java2d.uiScale");
			System.clearProperty("sun.java2d.uiScale.enabled");
		}
		if (Selbststart.uebergeben(args)) {
			return;
		}
		KlickHilfe.installieren();
		if ("linux".equals(Installer.betriebssystem()) && System.getProperty("sun.java2d.xrender") == null) {
			System.setProperty("sun.java2d.xrender", "false");
		}
		System.setProperty("awt.useSystemAAFontSettings", "on");
		System.setProperty("swing.aatext", "true");
		System.setProperty("apple.awt.application.name", "Bambus Launcher");
		System.setProperty("apple.awt.application.appearance", "NSAppearanceNameDarkAqua");
		UIManager.put("ToolTip.background", NeonUI.KARTE);
		UIManager.put("ToolTip.foreground", NeonUI.TEXT);
		SwingUtilities.invokeLater(() -> {
			if (args.length == 0) Startbild.zeige();
			BambusLauncher l = new BambusLauncher();
			Startbild.melde("Fertig", 100);
			l.setVisible(true);
			Startbild.schliesse();
			Selbststart.gestartet();
			if (args.length > 0) {
				l.zeige(args[0]);
			}
			if (!l.eingerichtet && args.length == 0) {
				new Willkommen(l).setVisible(true);
			}
			Startwaechter.starte(l);
			l.mods.bereiteVor(false);
			l.fortschritt.tagesBonus();
			l.fortschritt.pruefeErfolge(l);
			if (!l.fortschritt.verlorenerRang.isEmpty()) {
				Meldung.zeige(l, Sprache.t("Du warst einen Tag nicht da – die Serie ist gerissen.") + "\n"
								+ Sprache.t("Dein Rang fällt von") + " " + Sprache.t(l.fortschritt.verlorenerRang) + " "
								+ Sprache.t("eine Stufe zurück.") + "\n"
								+ Sprache.t("Deine freigeschaltete Kosmetik behältst du."), Sprache.t("Serie gerissen"), Meldung.Art.WARNUNG);
			}
			if (l.fortschritt.begruessungBlaetter > 0) {
				javax.swing.Timer t = new javax.swing.Timer(900, e -> l.tagesBonusMeldung());
				t.setRepeats(false);
				t.start();
			}
		});
	}

	BambusLauncher() {
		super("Bambus Launcher");
		setDefaultCloseOperation(EXIT_ON_CLOSE);
		setUndecorated(true);
		setResizable(false);
		setIconImages(symbole());
		dockSymbol();
		Startbild.melde("Einstellungen werden geladen …", 15);
		ladeLauncherEinstellungen();
		NeonUI.setzeDesign(client.wert("neuesDesign", true));
		Hintergründe.ladeBild(installer.spielOrdner);
		VersionsBild.ordner(installer.mcOrdner, installer.spielOrdner);
		ladeEigeneFarben();
		NeonUI.themaAnwenden(client.zahl("thema", 0));

		Startbild.melde("Oberfläche wird aufgebaut …", 35);
		wurzel = new Hintergrund();
		wurzel.setPreferredSize(new Dimension(BREITE, HOEHE));
		setContentPane(wurzel);

		FensterKnopf zu = new FensterKnopf("✕", () -> System.exit(0));
		vollKnopf = new FensterKnopf(VOLLBILD, this::vollbildUmschalten);
		FensterKnopf min = new FensterKnopf("—", () -> setState(ICONIFIED));
		blaetterChip = new BlaetterChip();
		updateChip = new UpdateChip();
		updateChip.setVisible(false);
		if (Aufbau.MIT_LEISTE_LINKS) {
			leiste = new LeisteLinks(this);
			leiste.setBounds(0, 0, LeisteLinks.BREITE, HOEHE);
			wurzel.add(leiste);
			reihe(30, new JComponent[] {zu, vollKnopf, min, kontoKnopf, blaetterChip, updateChip},
					new int[] {40, 40, 40, 200, 132, 146}, new int[] {8, 4, 4, 8, 8, 8});
		} else {
			baueLeisteOben(zu, min);
		}

		Startbild.melde("Seiten werden vorbereitet …", 55);
		inhalt.setOpaque(false);
		inhalt.setBounds(INHALT_X, KOPF, INHALT_B, HOEHE - KOPF);
		start = Aufbau.MIT_LEISTE_LINKS ? new SeiteStartLinks(this) : new SeiteStart(this);
		kosmetik = new SeiteKosmetik(this);
		einstellungen = new SeiteEinstellungen(this);
		installer.mods = mods;
		modsSeite = new SeiteMods(this);
		inhalt.add(modsSeite, "mods");
		serverSeite = new SeiteServer(this);
		inhalt.add(serverSeite, "server");
		inhalt.add(new SeiteNeu(this), "neu");
		questsSeite = new SeiteQuests(this);
		inhalt.add(questsSeite, "quests");
		meinSpielSeite = new SeiteMeinSpiel(this);
		inhalt.add(meinSpielSeite, "meinspiel");
		helferSeite = new SeiteHelfer(this);
		inhalt.add(helferSeite, "helfer");
		startScroll = SeiteMods.scroll(new Mitte(start), 0, 0, INHALT_B, HOEHE - KOPF);
		SanftScroll.rasten(startScroll, Startseite.PROFILE_Y);
		startScroll.getViewport().addChangeListener(e -> wurzel.repaint());
		inhalt.add(startScroll, "start");
		inhalt.add(kosmetik, "kosmetik");
		inhalt.add(SeiteMods.scroll(new Mitte(einstellungen), 0, 0, INHALT_B, HOEHE - KOPF), "einstellungen");
		inhalt.add(new SeiteStil(this), "stil");
		wurzel.add(inhalt);

		MouseAdapter ziehen = new MouseAdapter() {
			private Point start;

			@Override
			public void mousePressed(MouseEvent e) {
				start = new Point(e.getXOnScreen() - getX(), e.getYOnScreen() - getY());
			}

			@Override
			public void mouseDragged(MouseEvent e) {
				if (vollbild || start == null) return;
				setLocation(e.getXOnScreen() - start.x, e.getYOnScreen() - start.y);
			}
		};
		wurzel.addMouseListener(ziehen);
		wurzel.addMouseMotionListener(ziehen);

		neuGestalten();
		pack();
		setBackground(NeonUI.HG);
		fenstergroesse = new Fenstergroesse(this);
		vollbildAnwenden(vollbild);

		animation = new Timer(BILD_MS, e -> animationsSchritt());
		animation.start();

		Startbild.melde("Letzte Handgriffe …", 85);
		pruefeEntwickler();

		zeige("start");
		if (Updater.aktiv()) {
			if (autoUpdate) pruefeUpdates(false);
			Timer updateTimer = new Timer(30 * 60 * 1000, e -> { if (autoUpdate) pruefeUpdates(false); });
			updateTimer.start();
		}
	}

	private void baueLeisteOben(FensterKnopf zu, FensterKnopf min) {
		for (String[] s : SEITEN) {
			NavPunkt p = new NavPunkt(s[0], s[1]);
			nav.add(p);
			wurzel.add(p);
		}
		reihe(36, new JComponent[] {zu, vollKnopf, min, kontoKnopf, new SymbolKnopf("einstellungen", "einstellungen", "Einstellungen"),
				new SymbolKnopf("stil", "farbe", "Style Manager"), new SymbolKnopf("helfer", "hilfe", "Helfer"),
				new SymbolKnopf("neu", "funkeln", "Neuigkeiten"), blaetterChip, updateChip},
				new int[] {36, 36, 36, 36, 36, 36, 36, 36, 70, 88}, new int[] {12, 0, 0, 10, 6, 0, 0, 0, 2, 4});
	}

	private void reihe(int hoehe, JComponent[] teile, int[] breiten, int[] luecken) {
		int x = BREITE;
		for (int i = 0; i < teile.length; i++) {
			x -= luecken[i] + breiten[i];
			teile[i].setBounds(x, (KOPF - hoehe) / 2, breiten[i], hoehe);
			rechts.put(teile[i], x);
			wurzel.add(teile[i]);
		}
	}

	void pruefeEntwickler() {
		String name = konto.angemeldet() ? konto.name() : null;
		if (!de.bambus.quests.Quests.istEntwickler(name)) {
			String[] offiziell = new SkinLader(installer.mcOrdner, installer.spielOrdner).kontoAusLauncher();
			name = offiziell == null ? null : offiziell[1];
		}
		boolean war = fortschritt.entwickler;
		fortschritt.entwickler = de.bambus.quests.Quests.istEntwickler(name);
		if (war != fortschritt.entwickler) {
			kosmetik.repaint();
		}
	}

	private static final int BILD_MS = 33;
	private static final int BILD_MS_LANGSAM = 50;
	private static final int BILD_MS_SPARSAM = 66;
	private static final int BILD_MS_HINTERGRUND = 250;

	private Timer animation;
	private double zeichenMs;

	private void animationsSchritt() {
		if (!isVisible() || getState() == ICONIFIED) return;
		if (NeonUI.rgb()) NeonUI.themaAnwenden(NeonUI.thema());
		int ziel = !isActive() ? BILD_MS_HINTERGRUND
				: zeichenMs > 22 ? BILD_MS_SPARSAM
				: zeichenMs > 12 ? BILD_MS_LANGSAM
				: BILD_MS;
		if (animation.getDelay() != ziel) animation.setDelay(ziel);
		inhalt.repaint();
		if (updateChip != null && updateChip.isVisible()) updateChip.repaint();
		if (NeonUI.rgb()) {
			wurzel.repaint(0, 0, wurzel.getWidth(), KOPF);
			if (leiste != null) leiste.repaint();
		}
	}

	private static final String VOLLBILD = "vollbild";

	private void vollbildUmschalten() {
		vollbild = !vollbild;
		speichereLauncherEinstellungen();
		vollbildAnwenden(vollbild);
	}

	private void vollbildAnwenden(boolean an) {
		Vollbild.setze(an);
		vollKnopf.dispatchEvent(new MouseEvent(vollKnopf, MouseEvent.MOUSE_EXITED, System.currentTimeMillis(), 0, 0, 0, 0, false));
		fenstergroesse.zeige(!an);
		Rectangle schirm = Vollbild.flaeche(this);
		setShape(null);
		if (an) {
			mitLupe(true);
			setBounds(schirm);
		} else {
			setSize(Fenstergroesse.zurBreite(fensterBreite, schirm));
			mitLupe(getWidth() != BREITE || getHeight() != HOEHE);
			setLocationRelativeTo(null);
			runderRahmen();
		}
		vollKnopf.setToolTipText(Sprache.t(an ? "Vollbild beenden" : "Vollbild"));
		validate();
		repaint();
	}

	private void mitLupe(boolean an) {
		if (an != getContentPane() instanceof Vollbild.Lupe) setContentPane(an ? new Vollbild.Lupe(wurzel) : wurzel);
	}

	void zieheAuf(Rectangle r) {
		if (r.equals(getBounds())) return;
		Hintergründe.schnell = true;
		setShape(null);
		mitLupe(true);
		setBounds(r);
		validate();
		repaint();
	}

	void fertigGezogen() {
		Hintergründe.schnell = false;
		fensterBreite = getWidth();
		runderRahmen();
		repaint();
		speichereLauncherEinstellungen();
	}

	private void runderRahmen() {
		try {
			GraphicsDevice gd = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
			if (gd.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT)) {
				double ecke = 22 * Math.min(getWidth() / (double) BREITE, getHeight() / (double) HOEHE);
				setShape(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), ecke, ecke));
			}
		} catch (Exception ignoriert) {
		}
	}

	void belohne(String was) {
		if (fortschritt == null) return;
		int p = fortschritt.tat(was);
		if (p > 0) blaetterMeldung(p);
		if (questsSeite != null) questsSeite.repaint();
	}

	void tagesBonusMeldung() {
		blaetterMeldung(fortschritt.begruessungBlaetter);
		if (questsSeite != null) questsSeite.repaint();
	}

	void blaetterMeldung(int blaetter) {
		if (blaetterChip != null) blaetterChip.repaint();
		javax.swing.JWindow w = new javax.swing.JWindow(this);
		javax.swing.JComponent c = new javax.swing.JComponent() {
			@Override protected void paintComponent(java.awt.Graphics graphics) {
				Graphics2D g = NeonUI.glatt(graphics);
				g.setColor(NeonUI.KARTE);
				g.fillRect(0, 0, getWidth(), getHeight());
				g.setStroke(new java.awt.BasicStroke(1.6f));
				g.setColor(blaetter < 0 ? NeonUI.CYAN : NeonUI.NEON);
				g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
				if (blaetter < 0) SeiteQuests.blatt(g, 24, getHeight() / 2 - 3, 16, NeonUI.CYAN);
				else SeiteQuests.blattSaison(g, 24, getHeight() / 2 - 3, 16);
				g.setFont(NeonUI.titel(16));
				NeonUI.schattenText(g, (blaetter < 0 ? "−" + (-blaetter) : "+" + blaetter) + " " + Sprache.t("Blätter"),
						44, getHeight() / 2 + 6, NeonUI.TEXT);
				g.dispose();
			}
		};
		w.setContentPane(c);
		w.setSize(200, 44);
		w.setLocation(getX() + getWidth() - 232, getY() + getHeight() - 84);
		w.setVisible(true);
		javax.swing.Timer t = new javax.swing.Timer(2200, e -> w.dispose());
		t.setRepeats(false);
		t.start();
	}

	void oeffneProfil(String id) {
		zeige("mods");
		modsSeite.oeffneProfil(id);
	}

	String seite() {
		return seite;
	}

	void neuGestalten() {
		if (leiste != null) {
			repaint();
			return;
		}
		Graphics2D g = NeonUI.glatt(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics());
		g.setFont(NeonUI.titel(20));
		int x = SCHRIFTZUG_X + g.getFontMetrics().stringWidth(schriftzug()) + 14, texte = 0;
		g.setFont(navSchrift());
		for (NavPunkt p : nav) texte += g.getFontMetrics().stringWidth(p.titel);
		int rand = Math.max(6, Math.min(14, (updateChip.getX() - 8 - x - texte) / (2 * nav.size())));
		for (NavPunkt p : nav) {
			int b = g.getFontMetrics().stringWidth(p.titel) + 2 * rand;
			p.setBounds(x, (KOPF - 36) / 2, b, 36);
			x += b + 2;
		}
		g.dispose();
		repaint();
	}

	void setzeGesicht(BufferedImage gesicht) {
		kontoKnopf.gesicht = gesicht;
		kontoKnopf.repaint();
	}

	void scrolleStart(int y) {
		SanftScroll.zu(startScroll, y);
	}

	void zeige(String id) {
		seite = id;
		karten.show(inhalt, id);
		if ("start".equals(id)) {
			modsSeite.schliesseProfil();
			start.aktualisiere();
			scrolleStart(0);
		}
		if ("mods".equals(id)) {
			modsSeite.aktualisiere();
		}
		if ("server".equals(id)) {
			serverSeite.aktualisiere();
		}
		if ("helfer".equals(id)) {
			helferSeite.fokus();
		}
		if ("quests".equals(id)) {
			questsSeite.aktualisiere();
		}
		if ("meinspiel".equals(id)) {
			meinSpielSeite.aktualisiere();
		}
		belohne(id.equals("kosmetik") ? "garderobe" : id);
		getContentPane().repaint();
	}

	void spielen() {
		if (!Files.isDirectory(installer.mcOrdner)) {
			Meldung.zeige(this, Sprache.t("Der Minecraft-Ordner wurde nicht gefunden:\n" + installer.mcOrdner
							+ "\n\nInstalliere zuerst Minecraft (den offiziellen Minecraft Launcher von minecraft.net), "
							+ "melde dich an und starte das Spiel einmal. Danach hier auf SPIELEN klicken."), Sprache.t("Minecraft fehlt"), Meldung.Art.WARNUNG);
			return;
		}

		Path modDatei = null;
		if (installer.brauchtModDatei()) {
			if (!Meldung.frage(this, Sprache.t("Das ist eine Vorschau des Bambus Launchers.\n\n"
							+ "Du kannst dir schon alles ansehen: Module, Kosmetik mit 3D-Figur, Mods, Server und Einstellungen.\n"
							+ "Zum Spielen fehlt noch der Spiel-Teil (die Datei bambus-client-" + VERSION + ".jar).\n"
							+ "Er kommt mit der fertigen Version (Setup für Windows bzw. .dmg für den Mac) automatisch mit."), Sprache.t("Vorschau-Version"), "Ich habe die Datei", "Verstanden", Meldung.Art.INFO)) {
				return;
			}
			java.io.File wahl = DateiWahl.oeffnen(this, Sprache.t("Bambus-Client-Mod auswählen"), "jar");
			if (wahl == null) {
				return;
			}
			modDatei = wahl.toPath();
		}

		start.beschaeftigt(true);
		start.fortschritt("Starte …", 2);
		speichereLauncherEinstellungen();

		final Path mod = modDatei;
		final int ram = ramGb;
		final boolean direkt = konto.angemeldet() && konto.direktStart();
		Thread arbeit = new Thread(() -> {
			try {
				Installer.Fortschritt f = (text, prozent) -> SwingUtilities.invokeLater(() -> start.fortschritt(text, prozent));
				installer.installiere(ram, mod, f);
				if (!ModAutofix.ablauf(this, installer, mods, f, true)) {
					SwingUtilities.invokeLater(this::abgebrochen);
					return;
				}
				if (direkt) {
					MicrosoftKonto.Sitzung s = konto.sitzung();
					new DirektStart(installer).starte(s, ram, f);
					SwingUtilities.invokeLater(() -> fertigAutomatisch("Minecraft startet – viel Spaß, " + konto.name() + "!"));
					return;
				}
				boolean gestartet = Installer.starteMinecraftLauncher();
				if (gestartet && MinecraftStart.moeglich()) {
					f.melde("Der Minecraft Launcher startet dein Profil …", 100);
					String text = MinecraftStart.druecke(installer.spielOrdner, installer.profilName(), f);
					if (text != null) {
						SwingUtilities.invokeLater(() -> fertigAutomatisch(text));
						return;
					}
				}
				SwingUtilities.invokeLater(() -> fertig(gestartet));
			} catch (Exception ex) {
				SwingUtilities.invokeLater(() -> fehler(ex));
			}
		}, "Bambus-Installation");
		arbeit.setDaemon(true);
		arbeit.start();
	}

	private void abgebrochen() {
		start.beschaeftigt(false);
		start.aktualisiere();
		start.fortschritt("Start abgebrochen – Mods unter PROFILE anpassen.", 0);
	}

	private void fertigAutomatisch(String text) {
		start.beschaeftigt(false);
		start.aktualisiere();
		start.fortschritt(text, 100);
		if (!installer.letzteHinweise.isEmpty()) {
			Meldung.zeige(this, Sprache.t("Hinweis zu den Mods:\n• " + String.join("\n• ", installer.letzteHinweise)), Sprache.t("Bambus Client"), Meldung.Art.INFO);
		}
		setState(ICONIFIED);
	}

	private void fertig(boolean launcherGestartet) {
		start.beschaeftigt(false);
		start.aktualisiere();
		String hinweis = "Im Minecraft Launcher das Profil „" + installer.profilName() + "“ wählen "
				+ "(unten links neben dem grünen Spielen-Knopf) und auf „Spielen“ klicken.\n\n"
				+ "War der Minecraft Launcher schon offen? Dann schließe ihn einmal "
				+ "und öffne ihn neu, damit er das Bambus-Profil sieht.";
		if (!installer.letzteHinweise.isEmpty()) {
			hinweis += "\n\nHinweis zu den Mods:\n• " + String.join("\n• ", installer.letzteHinweise);
		}
		if (launcherGestartet) {
			start.fortschritt("Minecraft wird geöffnet – Profil „Bambus Client“ wählen.", 100);
			Meldung.zeige(this, Sprache.t("Alles bereit!\n\n" + hinweis), Sprache.t("Bambus Client"), Meldung.Art.FERTIG);
		} else {
			start.fortschritt("Bereit – öffne jetzt Minecraft.", 100);
			Meldung.zeige(this, Sprache.t("Alles bereit! Minecraft konnte ich aber nicht automatisch öffnen.\n"
							+ "Öffne es bitte selbst.\n\n" + hinweis), Sprache.t("Bambus Client"), Meldung.Art.INFO);
		}
	}

	private void fehler(Exception ex) {
		start.beschaeftigt(false);
		start.fortschritt("Fehler – siehe Meldung.", 0);
		String text = ex.getMessage() != null ? ex.getMessage() : ex.toString();
		Meldung.zeige(this, Sprache.t("Da ist etwas schiefgegangen:\n\n" + text
						+ "\n\nPrüfe deine Internetverbindung und versuche es noch einmal."), Sprache.t("Bambus Launcher"), Meldung.Art.FEHLER);
	}

	void oeffne(Path ordner) {
		try {
			Files.createDirectories(ordner);
			Desktop.getDesktop().open(ordner.toFile());
		} catch (Exception ex) {
			Meldung.zeige(this, Sprache.t("Der Ordner liegt hier:\n" + ordner), Sprache.t("Ordner"), Meldung.Art.INFO);
		}
	}

	private void ladeLauncherEinstellungen() {
		if (!Files.isRegularFile(launcherDatei)) {
			return;
		}
		try (Reader r = Files.newBufferedReader(launcherDatei, StandardCharsets.UTF_8)) {
			Properties p = new Properties();
			p.load(r);
			ramGb = Math.max(2, Math.min(16, Integer.parseInt(p.getProperty("ram", "4"))));
			taskleisteTippGesehen = Boolean.parseBoolean(p.getProperty("taskleisteTipp", "false"));
			autoUpdate = Boolean.parseBoolean(p.getProperty("autoUpdate", "true"));
			hintergrund = p.getProperty("hintergrund", "bambuswald");
			if (p.getProperty("hintergrundBambuswald") == null) hintergrund = "bambuswald";
			NeonUI.spielKnopf = p.getProperty("spielKnopf", NeonUI.spielKnopf);
			NeonUI.kantig = Boolean.parseBoolean(p.getProperty("kantig", "false"));
			Stil.lade(p, stile);
			eingerichtet = Boolean.parseBoolean(p.getProperty("eingerichtet", "false"));
			if (p.getProperty("sprache") != null) Sprache.setze(p.getProperty("sprache"));
			NeonUI.setzeTextFaktor(Float.parseFloat(p.getProperty("schriftgroesse", "1.0")));
			vollbild = Boolean.parseBoolean(p.getProperty("vollbild", "false"));
			fensterBreite = Integer.parseInt(p.getProperty("fensterBreite", String.valueOf(BREITE)));
			if (p.getProperty("letzterFehler") != null) letzterFehler = Long.parseLong(p.getProperty("letzterFehler"));
		} catch (Exception ignoriert) {
			ramGb = 4;
		}
	}

	private void ladeEigeneFarben() {
		try {
			String[] t = client.text("themaEigen", "").split(",");
			if (t.length == 3) {
				NeonUI.eigeneFarben(Integer.parseInt(t[0].trim(), 16),
						Integer.parseInt(t[1].trim(), 16), Integer.parseInt(t[2].trim(), 16));
			}
		} catch (Exception ignoriert) {
		}
	}

	void speichereLauncherEinstellungen() {
		try {
			Files.createDirectories(launcherDatei.getParent());
			java.io.StringWriter w = new java.io.StringWriter();
			{
				Properties p = new Properties();
				p.setProperty("ram", String.valueOf(ramGb));
				p.setProperty(Aufbau.SCHLUESSEL, aufbau);
				p.setProperty("taskleisteTipp", String.valueOf(taskleisteTippGesehen));
				p.setProperty("autoUpdate", String.valueOf(autoUpdate));
				p.setProperty("hintergrund", hintergrund);
				p.setProperty("spielKnopf", NeonUI.spielKnopf);
				p.setProperty("kantig", String.valueOf(NeonUI.kantig));
				Stil.speichere(p, stile);
				p.setProperty("hintergrundBambuswald", "true");
				p.setProperty("eingerichtet", String.valueOf(eingerichtet));
				p.setProperty("sprache", Sprache.code());
				p.setProperty("schriftgroesse", String.valueOf(NeonUI.textFaktor()));
				p.setProperty("vollbild", String.valueOf(vollbild));
				if (fensterBreite != BREITE) p.setProperty("fensterBreite", String.valueOf(fensterBreite));
				p.setProperty("letzterFehler", String.valueOf(letzterFehler));
				p.store(w, "Bambus Launcher");
			}
			Installer.schreibeSicher(launcherDatei, w.toString().getBytes(StandardCharsets.UTF_8));
		} catch (Exception ignoriert) {
		}
	}

	private static List<Image> symbole() {
		List<Image> liste = new ArrayList<>();
		Image gross = bild("/bambus-icon-256.png");
		if (gross == null) {
			gross = bild("/bambus-icon.png");
		}
		if (gross == null) {
			return liste;
		}
		for (int groesse : new int[]{16, 20, 24, 32, 40, 48, 64, 128, 256}) {
			BufferedImage b = new BufferedImage(groesse, groesse, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = b.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
			g.drawImage(gross, 0, 0, groesse, groesse, null);
			g.dispose();
			liste.add(b);
		}
		return liste;
	}

	private void dockSymbol() {
		List<Image> bilder = symbole();
		if (bilder.isEmpty()) {
			return;
		}
		try {
			Class<?> taskbar = Class.forName("java.awt.Taskbar");
			Object leiste = taskbar.getMethod("getTaskbar").invoke(null);
			taskbar.getMethod("setIconImage", Image.class).invoke(leiste, bilder.get(bilder.size() - 1));
		} catch (Throwable ignoriert) {
		}
	}

	static boolean istWindows() {
		return "windows".equals(Installer.betriebssystem());
	}

	void tippAusblenden() {
		taskleisteTippGesehen = true;
		speichereLauncherEinstellungen();
	}

	static Image bild(String pfad) {
		try (InputStream in = BambusLauncher.class.getResourceAsStream(pfad)) {
			return in == null ? null : ImageIO.read(in);
		} catch (Exception e) {
			return null;
		}
	}

	void pruefeUpdates(boolean manuell) {
		updateStatus = "Suche nach Updates …";
		if (einstellungen != null) einstellungen.repaint();
		Thread t = new Thread(() -> {
			try {
				Updater.Release r = Updater.pruefe();
				if (!Updater.neuer(r)) {
					updateStatus = "Du hast die neueste Version.";
					if (manuell) SwingUtilities.invokeLater(() -> Meldung.zeige(this, Sprache.t("Du hast schon die neueste Version") + " (" + Updater.versionText() + ").", Sprache.t("Updates"), Meldung.Art.FERTIG));
				} else {
					Updater.ladeLauncher(r, text -> updateStatus = text);
					update = r;
					updateStatus = "Update ist geladen.";
					SwingUtilities.invokeLater(() -> {
						updateChip.setToolTipText(Sprache.t("Update") + " #" + r.build);
						updateChip.setVisible(true);
						updateChip.repaint();
						if (manuell) new UpdateDialog(this).setVisible(true);
					});
				}
			} catch (Exception ex) {
				updateStatus = "Update-Suche: " + (ex.getMessage() == null ? "keine Verbindung" : ex.getMessage());
				if (manuell) SwingUtilities.invokeLater(() -> Meldung.zeige(this, Sprache.t(updateStatus), Sprache.t("Updates"), Meldung.Art.WARNUNG));
			}
			SwingUtilities.invokeLater(() -> { if (einstellungen != null) einstellungen.repaint(); updateChip.repaint(); });
		}, "Bambus-Updates");
		t.setDaemon(true);
		t.start();
	}

	boolean jetztNeuStarten() {
		if (start.istBeschaeftigt()) return false;
		speichereLauncherEinstellungen();
		if (!Updater.neuStarten()) return false;
		System.exit(0);
		return true;
	}

	private final class UpdateChip extends javax.swing.JComponent {
		private boolean ueber;

		UpdateChip() {
			setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) { new UpdateDialog(BambusLauncher.this).setVisible(true); }
			});
		}

		@Override
		protected void paintComponent(java.awt.Graphics graphics) {
			java.awt.Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			RoundRectangle2D form = new RoundRectangle2D.Float(0.5f, 4.5f, b - 1, h - 9, 14, 14);
			NeonUI.hauptKnopf(g, form, ueber, false);
			g.setFont(NeonUI.normal(12));
			g.setColor(Color.WHITE);
			NeonUI.icon(g, "runter", 11, h / 2 - 7, 14, Color.WHITE);
			g.setFont(NeonUI.passendeSchrift(g, g.getFont(), "Update", b - 38));
			NeonUI.zentriert(g, "Update", 26, 0, b - 32, h);
			g.dispose();
		}
	}


	private final class Hintergrund extends JPanel {
		private static final int AUSLAUF = 210;

		Hintergrund() {
			super(null);
		}

		@Override
		public void doLayout() {
			int b = getWidth(), h = getHeight();
			for (Map.Entry<JComponent, Integer> e : rechts.entrySet()) e.getKey().setLocation(e.getValue() + b - BREITE, e.getKey().getY());
			if (leiste != null) leiste.setSize(LeisteLinks.BREITE, h);
			inhalt.setBounds(INHALT_X, KOPF + (h - HOEHE) / 2, b - INHALT_X, HOEHE - KOPF);
		}

		@Override
		public void paint(Graphics graphics) {
			long start = System.nanoTime();
			super.paint(graphics);
			double ms = (System.nanoTime() - start) / 1e6;
			zeichenMs = zeichenMs == 0 ? ms : zeichenMs * 0.9 + ms * 0.1;
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			g.setColor(NeonUI.HG);
			g.fillRect(0, 0, b, h);
			if (Aufbau.MIT_LEISTE_LINKS) {
				LeisteLinks.hintergrund(g, hintergrund, seite, b, h);
			} else {
				if ("start".equals(seite)) startBild(g, b, h);
				else auslauf(g, b, h);
				NeonUI.logo(g, 22, (KOPF - 36) / 2, 36);
				g.setFont(NeonUI.titel(20));
				g.setColor(NeonUI.TEXT);
				g.drawString(schriftzug(), SCHRIFTZUG_X, KOPF / 2 + 7);
			}

			if (!Vollbild.an()) {
				g.setColor(NeonUI.neu ? new Color(255, 255, 255, 34) : NeonUI.alpha(NeonUI.NEON, 70));
				g.setStroke(new BasicStroke(1f));
				g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, b - 1f, h - 1f, 22, 22));
			}
			g.dispose();
		}

		private void startBild(Graphics2D g, int b, int h) {
			Hintergründe.zeichne(g, hintergrund, 0, 0, b, h);
			g.setPaint(new GradientPaint(0, 0, NeonUI.alpha(NeonUI.HG, 170), b * 0.62f, 0, NeonUI.alpha(NeonUI.HG, 0)));
			g.fillRect(0, 0, b, h);
			g.setPaint(new GradientPaint(0, h * 0.5f, NeonUI.alpha(NeonUI.HG, 0), 0, h, NeonUI.alpha(NeonUI.HG, 215)));
			g.fillRect(0, h / 2, b, h - h / 2);
			g.setPaint(new GradientPaint(0, 0, NeonUI.alpha(NeonUI.HG, 150), 0, 130, NeonUI.alpha(NeonUI.HG, 0)));
			g.fillRect(0, 0, b, 130);
			float weg = startScroll == null ? 0 : Math.min(1f, startScroll.getViewport().getViewPosition().y / (float) Startseite.PROFILE_Y);
			if (weg > 0) {
				g.setColor(NeonUI.alpha(NeonUI.HG, Math.round(225 * weg)));
				g.fillRect(0, 0, b, h);
			}
		}

		private void auslauf(Graphics2D g, int b, int h) {
			java.awt.Shape clip = g.getClip();
			g.clipRect(0, 0, b, AUSLAUF);
			Hintergründe.zeichne(g, hintergrund, 0, 0, b, h);
			g.setPaint(new GradientPaint(0, 0, NeonUI.alpha(NeonUI.HG, 150), 0, AUSLAUF, NeonUI.HG));
			g.fillRect(0, 0, b, AUSLAUF + 2);
			g.setClip(clip);
		}
	}

	private static final class Mitte extends JPanel {
		private final JComponent seite;

		Mitte(JComponent seite) {
			super(null);
			this.seite = seite;
			setOpaque(false);
			add(seite);
		}

		@Override
		public Dimension getPreferredSize() {
			return seite.getPreferredSize();
		}

		@Override
		public void doLayout() {
			int b = seite.getPreferredSize().width;
			seite.setBounds(Math.max(0, (getWidth() - b) / 2), 0, b, getHeight());
		}
	}

	private final class BlaetterChip extends javax.swing.JComponent {
		private boolean ueber;

		@Override
		public String getToolTipText() {
			return Sprache.t("Deine Blätter – auf der Seite QUESTS verdienst du mehr") + "  ·  " + Sprache.t(fortschritt.rangName());
		}

		BlaetterChip() {
			setToolTipText("");
			setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) { zeige("quests"); }
			});
		}

		@Override
		protected void paintComponent(java.awt.Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			String zahl = String.valueOf(fortschritt.blaetter());
			if (Aufbau.MIT_LEISTE_LINKS) {
				LeisteLinks.chip(g, b, h, ueber, ueber ? NeonUI.NEON : NeonUI.alpha(NeonUI.NEON, 110));
				SeiteQuests.blattSaison(g, 16, h / 2 - 3, 14);
				g.setFont(NeonUI.mono(12));
				g.setColor(NeonUI.TEXT);
				g.drawString(zahl, 30, h / 2 + 4);
				String rang = Sprache.t(fortschritt.rangName()).toUpperCase();
				g.setFont(NeonUI.mono(9));
				g.setColor(NeonUI.GRAU);
				g.drawString(rang, b - 10 - g.getFontMetrics().stringWidth(rang), h / 2 + 4);
				g.dispose();
				return;
			}
			if (ueber) leisteFlaeche(g, b, h, false);
			g.setFont(NeonUI.titel(14));
			int x = (b - g.getFontMetrics().stringWidth(zahl) - 20) / 2;
			SeiteQuests.blattSaison(g, x + 7, h / 2 - 3, 14);
			g.setColor(NeonUI.TEXT);
			g.drawString(zahl, x + 20, h / 2 + 5);
			g.dispose();
		}
	}

	private static void leisteFlaeche(Graphics2D g, int b, int h, boolean offen) {
		RoundRectangle2D form = new RoundRectangle2D.Float(0.5f, 0.5f, b - 1, h - 1, 12, 12);
		g.setColor(new Color(255, 255, 255, offen ? 24 : 16));
		g.fill(form);
		if (!offen) return;
		g.setStroke(new BasicStroke(1f));
		g.setColor(new Color(255, 255, 255, 30));
		g.draw(form);
	}

	private final class SymbolKnopf extends JComponent {
		private final String id, symbol;
		private boolean ueber;

		SymbolKnopf(String id, String symbol, String name) {
			this.id = id;
			this.symbol = symbol;
			setToolTipText(name);
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) { zeige(SymbolKnopf.this.id); }
			});
		}

		@Override
		public String getToolTipText() {
			return Sprache.t(super.getToolTipText());
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			boolean offen = id.equals(seite);
			if (offen || ueber) leisteFlaeche(g, getWidth(), getHeight(), offen);
			NeonUI.icon(g, symbol, getWidth() / 2 - 9, getHeight() / 2 - 9, 18, offen || ueber ? NeonUI.TEXT : NeonUI.LEISE);
			g.dispose();
		}
	}

	private final class KontoKnopf extends JComponent {
		private BufferedImage gesicht;
		private boolean ueber;

		KontoKnopf() {
			setToolTipText("");
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) {
					new MicrosoftDialog(BambusLauncher.this, konto, KontoKnopf.this::repaint).setVisible(true);
					pruefeEntwickler();
					repaint();
				}
			});
		}

		@Override
		public String getToolTipText() {
			return konto.angemeldet() ? konto.name() : Sprache.t("Mit Microsoft anmelden");
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			if (Aufbau.MIT_LEISTE_LINKS) {
				Color farbe = konto.angemeldet() ? NeonUI.NEON : konto.freigeschaltet() ? NeonUI.CYAN : NeonUI.GRAU;
				LeisteLinks.chip(g, getWidth(), getHeight(), ueber, ueber ? farbe : NeonUI.LINIE);
				g.setColor(farbe);
				g.fillOval(12, getHeight() / 2 - 4, 8, 8);
				g.setFont(NeonUI.mono(11));
				g.setColor(konto.angemeldet() ? NeonUI.TEXT : NeonUI.GRAU);
				g.drawString(NeonUI.passend(g, konto.angemeldet() ? konto.name() : "MICROSOFT · ANMELDEN", getWidth() - 38), 28, getHeight() / 2 + 4);
				g.dispose();
				return;
			}
			RoundRectangle2D form = new RoundRectangle2D.Float(3, 3, 30, 30, 10, 10);
			if (gesicht != null) {
				g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
				java.awt.Shape clip = g.getClip();
				g.clip(form);
				g.drawImage(gesicht, 3, 3, 30, 30, null);
				g.setClip(clip);
			} else {
				g.setColor(NeonUI.KARTE);
				g.fill(form);
				NeonUI.icon(g, "person", 10, 10, 16, NeonUI.LEISE);
			}
			g.setStroke(new BasicStroke(1f));
			g.setColor(new Color(255, 255, 255, ueber ? 150 : 60));
			g.draw(form);
			g.setColor(NeonUI.HG);
			g.fillOval(24, 24, 12, 12);
			g.setColor(konto.angemeldet() ? NeonUI.NEON : NeonUI.GRAU);
			g.fillOval(26, 26, 8, 8);
			g.dispose();
		}
	}

	private final class NavPunkt extends JComponent {
		private final String id, titel;
		private boolean ueber;

		NavPunkt(String id, String titel) {
			this.id = id;
			this.titel = titel;
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) { zeige(NavPunkt.this.id); }
			});
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			boolean offen = id.equals(seite);
			if (offen || ueber) leisteFlaeche(g, b, h, offen);
			g.setFont(navSchrift());
			g.setColor(offen && !NeonUI.neu ? NeonUI.NEON : offen || ueber ? NeonUI.TEXT : NeonUI.LEISE);
			NeonUI.zentriert(g, titel, 0, 0, b, h);
			g.dispose();
		}
	}

	private static final int SCHRIFTZUG_X = 56;

	private static String schriftzug() {
		return NeonUI.neu ? "Bambus" : "BAMBUS";
	}

	private static java.awt.Font navSchrift() {
		return NeonUI.neu ? NeonUI.normal(15) : NeonUI.mono(12);
	}

	private static final class FensterKnopf extends NeonUI.Knopf {
		private final Runnable aktion;

		FensterKnopf(String text, Runnable aktion) {
			super(text);
			this.aktion = aktion;
			addActionListener(e -> this.aktion.run());
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			boolean schliessen = "✕".equals(getText());
			if (ueber) {
				g.setColor(schliessen ? NeonUI.alpha(NeonUI.PINK, 70) : NeonUI.alpha(Color.WHITE, 20));
				g.fillRoundRect(2, 2, getWidth() - 4, getHeight() - 4, 8, 8);
			}
			g.setColor(ueber ? NeonUI.TEXT : NeonUI.LEISE);
			if (VOLLBILD.equals(getText())) {
				g.setStroke(new BasicStroke(1.4f));
				int cx = getWidth() / 2, cy = getHeight() / 2;
				if (Vollbild.an()) {
					g.drawRoundRect(cx - 6, cy - 2, 9, 8, 2, 2);
					g.drawPolyline(new int[]{cx - 3, cx - 3, cx + 6, cx + 6, cx + 3}, new int[]{cy - 2, cy - 6, cy - 6, cy + 2, cy + 2}, 5);
				} else {
					g.drawRoundRect(cx - 6, cy - 5, 12, 10, 3, 3);
				}
			} else {
				g.setFont(NeonUI.titel(13));
				NeonUI.zentriert(g, getText(), 0, 0, getWidth(), getHeight());
			}
			g.dispose();
		}
	}
}
