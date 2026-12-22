package de.bambus.launcher;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BasicStroke;
import java.awt.CardLayout;
import java.awt.Color;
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
import java.util.List;
import java.util.Properties;

/** Der Bambus Launcher im Neon-Look. */
public final class BambusLauncher extends JFrame {

	static final String VERSION = "3.4.0";

	static final int BREITE = 1000;
	static final int HOEHE = 640;
	static final int LEISTE = 224;
	static final int KOPF = 46;

	private static final String[][] SEITEN = {
			{"start", "START", "spielen"},          // {Seite, Name wie im Spiel, Pixel-Symbol}
			{"kosmetik", "GARDEROBE", "person"},
			{"mods", "PROFILE", "blitz"},
			{"server", "SERVER", "server"},
			{"neu", "NEUIGKEITEN", "update"},
			{"quests", "QUESTS", "stern"},
			{"meinspiel", "MEIN SPIEL", "kamera"},
			{"helfer", "HELFER", "helfer"},
			{"einstellungen", "EINSTELLUNGEN", "zahnrad"},
	};

	final Installer installer = new Installer(Installer.findeMinecraftOrdner());
	final ClientEinstellungen client = new ClientEinstellungen(installer.spielOrdner);
	final ModVerwaltung mods = new ModVerwaltung(installer);
	final MicrosoftKonto konto = new MicrosoftKonto();
	private final Path launcherDatei = installer.spielOrdner.resolve("launcher.properties");

	int ramGb = 4;
	boolean autoUpdate = true;
	String hintergrund = "bambuswald";
	boolean eingerichtet = false;
	/** Bis zu diesem Zeitpunkt hat der {@link Startwaechter} Fehler schon gesehen (anfangs: seit gestern). */
	volatile long letzterFehler = System.currentTimeMillis() - 24 * 3600_000L;
	/** Launcher im Vollbild (siehe {@link Vollbild}) – gilt sofort und beim nächsten Start. */
	boolean vollbild = false;
	/** Die ganze Oberfläche; im Vollbild liegt sie in einer {@link Vollbild.Lupe}. */
	private Hintergrund wurzel;
	private FensterKnopf vollKnopf;
	volatile Updater.Release update;
	volatile String updateStatus = "";
	private UpdateChip updateChip;
	private BlaetterChip blaetterChip;
	boolean taskleisteTippGesehen = false;
	private String seite = "start";

	private final CardLayout karten = new CardLayout();
	private final JPanel inhalt = new JPanel(karten);
	private final List<NavPunkt> nav = new ArrayList<>();

	final ModIcons icons = new ModIcons(installer.spielOrdner.resolve("cache").resolve("mod-icons"), this::repaint);
	final SeiteStart start;
	/** Die Startseite lässt sich nach unten zu den Profilen scrollen. */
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
		// Ältere Versionen stellten fürs Vollbild Javas Vergrößerung ein, bevor sie an eine geladene neuere
		// übergaben – das macht jetzt die Lupe selbst, sonst wäre alles doppelt so groß
		if (System.getProperty("bambus.vollbild") != null) {
			System.clearProperty("bambus.vollbild");
			System.clearProperty("sun.java2d.uiScale");
			System.clearProperty("sun.java2d.uiScale.enabled");
		}
		// Selbst-Update: Ist schon eine neuere Version geladen, startet sie hier statt dieser
		if (Selbststart.uebergeben(args)) {
			return;
		}
		KlickHilfe.installieren();   // Klicks zählen auch, wenn die Maus beim Klicken minimal verrutscht
		// Linux: Der XRender-Weg von Java zeichnet gedrehte, teils durchsichtige Bilder fehlerhaft
		// (weiße Flächen in der 3D-Vorschau) – daher den Software-Weg benutzen.
		if ("linux".equals(Installer.betriebssystem()) && System.getProperty("sun.java2d.xrender") == null) {
			System.setProperty("sun.java2d.xrender", "false");
		}
		System.setProperty("awt.useSystemAAFontSettings", "on");
		System.setProperty("swing.aatext", "true");
		// Mac: Name in der Menüleiste und im Dock
		System.setProperty("apple.awt.application.name", "Bambus Launcher");
		System.setProperty("apple.awt.application.appearance", "NSAppearanceNameDarkAqua");
		UIManager.put("ToolTip.background", NeonUI.KARTE);
		UIManager.put("ToolTip.foreground", NeonUI.TEXT);
		SwingUtilities.invokeLater(() -> {
			if (args.length == 0) Startbild.zeige();   // bei Screenshot-Aufrufen stört es nur
			BambusLauncher l = new BambusLauncher();
			Startbild.melde("Fertig", 100);
			l.setVisible(true);
			Startbild.schliesse();
			Selbststart.gestartet();   // die geladene Version läuft – Sicherheitsnetz zurücksetzen
			if (args.length > 0) {
				l.zeige(args[0]); // für Screenshots: start, kosmetik, mods, einstellungen
			}
			if (!l.eingerichtet && args.length == 0) {
				new Willkommen(l).setVisible(true);   // erster Start: Sprache, Name, Look, Leistung
			}
			Startwaechter.starte(l);
			l.fortschritt.tagesBonus();               // Blätter fürs Einloggen
			l.fortschritt.pruefeErfolge(l);
			if (!l.fortschritt.verlorenerRang.isEmpty()) {
				javax.swing.JOptionPane.showMessageDialog(l,
						Sprache.t("Du warst einen Tag nicht da – die Serie ist gerissen.") + "\n"
								+ Sprache.t("Dein Rang fällt von") + " " + Sprache.t(l.fortschritt.verlorenerRang) + " "
								+ Sprache.t("eine Stufe zurück.") + "\n"
								+ Sprache.t("Deine freigeschaltete Kosmetik behältst du."),
						Sprache.t("Serie gerissen"), javax.swing.JOptionPane.WARNING_MESSAGE);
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
		NeonUI.setzeDesign(client.wert("neuesDesign", true));   // gleiches Design wie im Spiel
		Hintergründe.ladeBild(installer.spielOrdner);
		VersionsBild.ordner(installer.mcOrdner, installer.spielOrdner);   // Bilder der Minecraft-Versionen   // eigenes Hintergrundbild, falls vorhanden
		ladeEigeneFarben();
		NeonUI.themaAnwenden(client.zahl("thema", 0));   // gleiche Farben wie im Spiel

		Startbild.melde("Oberfläche wird aufgebaut …", 35);
		wurzel = new Hintergrund();
		wurzel.setLayout(null);
		wurzel.setPreferredSize(new Dimension(BREITE, HOEHE));
		setContentPane(wurzel);

		// Seitenleiste
		for (int i = 0; i < SEITEN.length; i++) {
			NavPunkt p = new NavPunkt(SEITEN[i][0], SEITEN[i][1], SEITEN[i][2]);
			p.setBounds(14, 138 + i * 37, LEISTE - 28, 34);
			nav.add(p);
			wurzel.add(p);
		}

		// Fensterknöpfe
		KontoChip chip = new KontoChip();
		int platz = 44;   // Platz für den Vollbild-Knopf
		chip.setBounds(BREITE - 330 - platz, 8, 226, 30);
		wurzel.add(chip);
		blaetterChip = new BlaetterChip();
		blaetterChip.setBounds(BREITE - 452 - platz, 8, 112, 30);
		wurzel.add(blaetterChip);
		updateChip = new UpdateChip();
		updateChip.setBounds(BREITE - 608 - platz, 8, 146, 30);
		updateChip.setVisible(false);
		wurzel.add(updateChip);

		FensterKnopf min = new FensterKnopf("—", () -> setState(ICONIFIED));
		min.setBounds(BREITE - 92 - platz, 8, 40, 30);
		wurzel.add(min);
		vollKnopf = new FensterKnopf(VOLLBILD, this::vollbildUmschalten);
		vollKnopf.setBounds(BREITE - 92, 8, 40, 30);
		wurzel.add(vollKnopf);
		FensterKnopf zu = new FensterKnopf("✕", () -> System.exit(0));
		zu.setBounds(BREITE - 48, 8, 40, 30);
		wurzel.add(zu);

		// Seiten
		Startbild.melde("Seiten werden vorbereitet …", 55);
		inhalt.setOpaque(false);
		inhalt.setBounds(LEISTE, KOPF, BREITE - LEISTE, HOEHE - KOPF);
		start = new SeiteStart(this);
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
		startScroll = SeiteMods.scroll(start, 0, 0, BREITE - LEISTE, HOEHE - KOPF);
		inhalt.add(startScroll, "start");
		inhalt.add(kosmetik, "kosmetik");
		inhalt.add(einstellungen, "einstellungen");
		wurzel.add(inhalt);

		// Fenster verschieben (oben oder in der Seitenleiste ziehen)
		MouseAdapter ziehen = new MouseAdapter() {
			private Point start;

			@Override
			public void mousePressed(MouseEvent e) {
				start = e.getPoint();
			}

			@Override
			public void mouseDragged(MouseEvent e) {
				if (vollbild || start == null) return;   // im Vollbild bleibt das Fenster, wo es ist
				Point p = getLocation();
				setLocation(p.x + e.getX() - start.x, p.y + e.getY() - start.y);
			}
		};
		wurzel.addMouseListener(ziehen);
		wurzel.addMouseMotionListener(ziehen);

		pack();
		setLocationRelativeTo(null);
		vollbildAnwenden(vollbild && Vollbild.faktor(this) >= 1.1);

		// Animationen (Leuchten, Partikel) – Bildrate passt sich an, siehe animationsSchritt()
		animation = new Timer(BILD_MS, e -> animationsSchritt());
		animation.start();

		Startbild.melde("Letzte Handgriffe …", 85);
		pruefeEntwickler();

		zeige("start");
		if (Updater.aktiv()) {
			if (autoUpdate) pruefeUpdates(false);
			// alle 30 Minuten noch mal nachsehen, solange der Launcher offen ist – auch wenn schon ein
			// älteres Update geladen ist, sonst bliebe der Chip auf einer veralteten Nummer stehen
			Timer updateTimer = new Timer(30 * 60 * 1000, e -> { if (autoUpdate) pruefeUpdates(false); });
			updateTimer.start();
		}
	}

	/**
	 * Entwickler-Konto? Dann ist alle Kosmetik frei. Zählt nur ein echtes Konto: die eigene Microsoft-Anmeldung
	 * oder das angemeldete Konto im offiziellen Minecraft Launcher – nicht ein eingetippter Skin-Name.
	 */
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

	// ---------------------------------------------------------------- Animation

	private static final int BILD_MS = 33;           // 30 Bilder pro Sekunde, wenn genug Luft ist
	private static final int BILD_MS_LANGSAM = 50;   // 20 Bilder pro Sekunde
	private static final int BILD_MS_SPARSAM = 66;   // 15 Bilder pro Sekunde auf sehr langsamen PCs
	private static final int BILD_MS_HINTERGRUND = 250;   // Fenster nicht im Vordergrund (z. B. während Minecraft läuft)

	private Timer animation;
	/** Gleitender Mittelwert: wie lange ein Bild zum Zeichnen braucht (ms). */
	private double zeichenMs;

	/**
	 * Ein Animationsschritt. Damit Klicks und Hover sofort ankommen, bekommt das Zeichnen nie mehr als etwa
	 * ein Drittel der Zeit: braucht ein Bild länger, sinkt die Bildrate. Liegt das Fenster im Hintergrund,
	 * läuft die Animation nur noch ganz langsam weiter und lässt Minecraft die Rechenzeit.
	 */
	private void animationsSchritt() {
		if (!isVisible() || getState() == ICONIFIED) return;
		if (NeonUI.rgb()) NeonUI.themaAnwenden(NeonUI.thema());   // RGB-Thema dreht sich weiter
		int ziel = !isActive() ? BILD_MS_HINTERGRUND
				: zeichenMs > 22 ? BILD_MS_SPARSAM
				: zeichenMs > 12 ? BILD_MS_LANGSAM
				: BILD_MS;
		if (animation.getDelay() != ziel) animation.setDelay(ziel);
		inhalt.repaint();
		if (updateChip != null && updateChip.isVisible()) updateChip.repaint();
		for (NavPunkt p : nav) {
			if (p.id.equals(seite)) {
				p.repaint();
			}
		}
	}

	/** Text des Vollbild-Knopfs – gezeichnet wird ein Symbol. */
	private static final String VOLLBILD = "vollbild";

	/** Vollbild an oder aus – wirkt sofort, ohne Neustart. */
	private void vollbildUmschalten() {
		if (!vollbild && Vollbild.faktor(this) < 1.1) {
			JOptionPane.showMessageDialog(this, Sprache.t("Dein Bildschirm ist kaum größer als der Launcher – Vollbild bringt hier nichts."),
					Sprache.t("Vollbild"), JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		vollbild = !vollbild;
		speichereLauncherEinstellungen();
		vollbildAnwenden(vollbild);
	}

	/** Vollbild: Oberfläche vergrößert über den ganzen Bildschirm. Sonst: das gewohnte runde Fenster. */
	private void vollbildAnwenden(boolean an) {
		Vollbild.setze(an);
		// der Knopf liegt danach woanders – Hervorhebung lösen, sonst leuchtet er weiter
		vollKnopf.dispatchEvent(new MouseEvent(vollKnopf, MouseEvent.MOUSE_EXITED, System.currentTimeMillis(), 0, 0, 0, 0, false));
		if (an) {
			setShape(null);
			setContentPane(new Vollbild.Lupe(wurzel));
			setBounds(Vollbild.flaeche(this));
		} else {
			setContentPane(wurzel);
			setSize(BREITE, HOEHE);
			setLocationRelativeTo(null);
			runderRahmen();
		}
		vollKnopf.setToolTipText(Sprache.t(an ? "Vollbild beenden" : "Vollbild"));
		validate();
		repaint();
	}

	private void runderRahmen() {
		try {
			GraphicsDevice gd = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
			if (gd.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT)) {
				setShape(new RoundRectangle2D.Double(0, 0, BREITE, HOEHE, 22, 22));
			}
		} catch (Exception ignoriert) {
			// eckig ist auch in Ordnung
		}
	}

	/**
	 * Meldet eine Tat an das Quest-System und zeigt eine kurze Meldung, wenn es Blätter gab.
	 * Darf von überall aufgerufen werden – wenn heute keine passende Quest dran ist, passiert nichts.
	 */
	void belohne(String was) {
		if (fortschritt == null) return;
		int p = fortschritt.tat(was);
		if (p > 0) blaetterMeldung(p);
		if (questsSeite != null) questsSeite.repaint();
	}

	/** Begrüßung beim ersten Start am Tag: Serie und Blätter. */
	void tagesBonusMeldung() {
		blaetterMeldung(fortschritt.begruessungBlaetter);
		if (questsSeite != null) questsSeite.repaint();
		for (NavPunkt p : nav) p.repaint();
	}

	/** Kurzer Hinweis unten rechts: „+15 Blätter“ – bei negativer Zahl eine Ausgabe. */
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

	/** Seite PROFILE mit diesem Profil öffnen. */
	void oeffneProfil(String id) {
		zeige("mods");
		modsSeite.oeffneProfil(id);
	}

	/** Startseite weich zu dieser Höhe scrollen (0 = ganz oben). */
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
		for (NavPunkt p : nav) {
			p.repaint();
		}
		getContentPane().repaint();
	}

	// ================================================================== Spielen

	void spielen() {
		if (!Files.isDirectory(installer.mcOrdner)) {
			JOptionPane.showMessageDialog(this, Sprache.t("Der Minecraft-Ordner wurde nicht gefunden:\n" + installer.mcOrdner
							+ "\n\nInstalliere zuerst Minecraft (den offiziellen Minecraft Launcher von minecraft.net),\n"
							+ "melde dich an und starte das Spiel einmal. Danach hier auf SPIELEN klicken."), Sprache.t("Minecraft fehlt"), JOptionPane.WARNING_MESSAGE);
			return;
		}

		Path modDatei = null;
		if (installer.brauchtModDatei()) {
			// Vorschau-Version: der Spiel-Teil ist noch nicht eingebaut
			Object[] wahlKnoepfe = {Sprache.t("Verstanden"), Sprache.t("Ich habe die Datei")};
			int antwort = JOptionPane.showOptionDialog(this, Sprache.t("Das ist eine Vorschau des Bambus Launchers.\n\n"
							+ "Du kannst dir schon alles ansehen: Module, Kosmetik mit 3D-Figur, Mods, Server und Einstellungen.\n"
							+ "Zum Spielen fehlt noch der Spiel-Teil (die Datei bambus-client-" + VERSION + ".jar).\n"
							+ "Er kommt mit der fertigen Version (Setup für Windows bzw. .dmg für den Mac) automatisch mit."), Sprache.t("Vorschau-Version"), JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null, wahlKnoepfe, wahlKnoepfe[0]);
			if (antwort != 1) {
				return;
			}
			JFileChooser wahl = new JFileChooser();
			wahl.setDialogTitle("Bambus-Client-Mod auswählen");
			wahl.setFileFilter(new FileNameExtensionFilter("Minecraft-Mod (*.jar)", "jar"));
			if (wahl.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
				return;
			}
			modDatei = wahl.getSelectedFile().toPath();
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
				if (!ModAutofix.ablauf(this, installer, mods, f, true)) {   // Mods passen nicht zusammen: Autofix
					SwingUtilities.invokeLater(this::abgebrochen);
					return;
				}
				if (direkt) {
					// Mit Microsoft angemeldet: Minecraft direkt aus Bambus starten
					MicrosoftKonto.Sitzung s = konto.sitzung();
					new DirektStart(installer).starte(s, ram, f);
					SwingUtilities.invokeLater(this::fertigDirekt);
					return;
				}
				boolean gestartet = Installer.starteMinecraftLauncher();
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

	private void fertigDirekt() {
		start.beschaeftigt(false);
		start.aktualisiere();
		start.fortschritt("Minecraft startet – viel Spaß, " + konto.name() + "!", 100);
		if (!installer.letzteHinweise.isEmpty()) {
			JOptionPane.showMessageDialog(this, Sprache.t("Hinweis zu den Mods:\n• " + String.join("\n• ", installer.letzteHinweise)), Sprache.t("Bambus Client"), JOptionPane.INFORMATION_MESSAGE);
		}
		setState(ICONIFIED);
	}

	private void fertig(boolean launcherGestartet) {
		start.beschaeftigt(false);
		start.aktualisiere();
		String hinweis = "Im Minecraft Launcher das Profil „" + Installer.PROFIL_NAME + "“ wählen\n"
				+ "(unten links neben dem grünen Spielen-Knopf) und auf „Spielen“ klicken.\n\n"
				+ "War der Minecraft Launcher schon offen? Dann schließe ihn einmal\n"
				+ "und öffne ihn neu, damit er das Bambus-Profil sieht.";
		if (!installer.letzteHinweise.isEmpty()) {
			hinweis += "\n\nHinweis zu den Mods:\n• " + String.join("\n• ", installer.letzteHinweise);
		}
		if (launcherGestartet) {
			start.fortschritt("Minecraft wird geöffnet – Profil „Bambus Client“ wählen.", 100);
			JOptionPane.showMessageDialog(this, Sprache.t("Alles bereit!\n\n" + hinweis), Sprache.t("Bambus Client"), JOptionPane.INFORMATION_MESSAGE);
		} else {
			start.fortschritt("Bereit – öffne jetzt Minecraft.", 100);
			JOptionPane.showMessageDialog(this, Sprache.t("Alles bereit! Minecraft konnte ich aber nicht automatisch öffnen.\n"
							+ "Öffne es bitte selbst.\n\n" + hinweis), Sprache.t("Bambus Client"), JOptionPane.INFORMATION_MESSAGE);
		}
	}

	private void fehler(Exception ex) {
		start.beschaeftigt(false);
		start.fortschritt("Fehler – siehe Meldung.", 0);
		String text = ex.getMessage() != null ? ex.getMessage() : ex.toString();
		JOptionPane.showMessageDialog(this, Sprache.t("Da ist etwas schiefgegangen:\n\n" + text
						+ "\n\nPrüfe deine Internetverbindung und versuche es noch einmal."), Sprache.t("Bambus Launcher"), JOptionPane.ERROR_MESSAGE);
	}

	void oeffne(Path ordner) {
		try {
			Files.createDirectories(ordner);
			Desktop.getDesktop().open(ordner.toFile());
		} catch (Exception ex) {
			JOptionPane.showMessageDialog(this, Sprache.t("Der Ordner liegt hier:\n" + ordner), Sprache.t("Ordner"), JOptionPane.INFORMATION_MESSAGE);
		}
	}

	// ======================================================= Launcher-Einstellungen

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
			// mit dem neuen Design (3.4) einmalig auf den Bambuswald umstellen – danach gilt wieder die eigene Wahl
			if (p.getProperty("hintergrundBambuswald") == null) hintergrund = "bambuswald";
			eingerichtet = Boolean.parseBoolean(p.getProperty("eingerichtet", "false"));
			if (p.getProperty("sprache") != null) Sprache.setze(p.getProperty("sprache"));
			NeonUI.setzeTextFaktor(Float.parseFloat(p.getProperty("schriftgroesse", "1.0")));
			vollbild = Boolean.parseBoolean(p.getProperty("vollbild", "false"));
			if (p.getProperty("letzterFehler") != null) letzterFehler = Long.parseLong(p.getProperty("letzterFehler"));
		} catch (Exception ignoriert) {
			ramGb = 4;
		}
	}

	/** Selbst gemischte Farben aus der bambus.json holen (Format „3DFF8A,00E5FF,FF2BD6“). */
	private void ladeEigeneFarben() {
		try {
			String[] t = client.text("themaEigen", "").split(",");
			if (t.length == 3) {
				NeonUI.eigeneFarben(Integer.parseInt(t[0].trim(), 16),
						Integer.parseInt(t[1].trim(), 16), Integer.parseInt(t[2].trim(), 16));
			}
		} catch (Exception ignoriert) {
			// dann bleiben die Standardfarben
		}
	}

	void speichereLauncherEinstellungen() {
		try {
			Files.createDirectories(launcherDatei.getParent());
			// sicher speichern: erst in eine Zwischendatei, dann austauschen
			java.io.StringWriter w = new java.io.StringWriter();
			{
				Properties p = new Properties();
				p.setProperty("ram", String.valueOf(ramGb));
				p.setProperty("taskleisteTipp", String.valueOf(taskleisteTippGesehen));
				p.setProperty("autoUpdate", String.valueOf(autoUpdate));
				p.setProperty("hintergrund", hintergrund);
				p.setProperty("hintergrundBambuswald", "true");
				p.setProperty("eingerichtet", String.valueOf(eingerichtet));
				p.setProperty("sprache", Sprache.code());
				p.setProperty("schriftgroesse", String.valueOf(NeonUI.textFaktor()));
				p.setProperty("vollbild", String.valueOf(vollbild));
				p.setProperty("letzterFehler", String.valueOf(letzterFehler));
				p.store(w, "Bambus Launcher");
			}
			Installer.schreibeSicher(launcherDatei, w.toString().getBytes(StandardCharsets.UTF_8));
		} catch (Exception ignoriert) {
			// nicht schlimm
		}
	}

	/** Symbol in mehreren Größen – damit es in der Windows-Taskleiste scharf aussieht. */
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

	/** Mac: Symbol im Dock setzen (java.awt.Taskbar gibt es erst ab Java 9, daher per Reflexion). */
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
			// Windows/Linux oder Java 8: nicht nötig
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

	// ================================================================== Updates

	/** Sucht im Hintergrund im Branch auto-update nach einer neueren Version und lädt sie gleich. */
	void pruefeUpdates(boolean manuell) {
		updateStatus = "Suche nach Updates …";
		if (einstellungen != null) einstellungen.repaint();
		Thread t = new Thread(() -> {
			try {
				Updater.Release r = Updater.pruefe();
				if (!Updater.neuer(r)) {
					updateStatus = "Du hast die neueste Version.";
					if (manuell) SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, Sprache.t("Du hast schon die neueste Version") + " (" + Updater.versionText() + ").", Sprache.t("Updates"), JOptionPane.INFORMATION_MESSAGE));
				} else {
					Updater.ladeLauncher(r, text -> updateStatus = text);
					update = r;
					updateStatus = "Update ist geladen.";
					SwingUtilities.invokeLater(() -> {
						updateChip.setVisible(true);
						updateChip.repaint();
						if (manuell) new UpdateDialog(this).setVisible(true);
					});
				}
			} catch (Exception ex) {
				updateStatus = "Update-Suche: " + (ex.getMessage() == null ? "keine Verbindung" : ex.getMessage());
				if (manuell) SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, Sprache.t(updateStatus), Sprache.t("Updates"), JOptionPane.WARNING_MESSAGE));
			}
			SwingUtilities.invokeLater(() -> { if (einstellungen != null) einstellungen.repaint(); updateChip.repaint(); });
		}, "Bambus-Updates");
		t.setDaemon(true);
		t.start();
	}

	/** Startet den Launcher mit der geladenen Version neu. false = bitte selbst neu öffnen. */
	boolean jetztNeuStarten() {
		if (start.istBeschaeftigt()) return false;   // nicht mitten in der Einrichtung
		speichereLauncherEinstellungen();
		if (!Updater.neuStarten()) return false;
		System.exit(0);
		return true;
	}

	// ================================================================ Bauteile

	/** Leuchtender Hinweis oben, sobald ein Update da ist. */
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
			float puls = (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 300.0));
			g.setColor(ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
			g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
			g.setColor(NeonUI.alpha(NeonUI.NEON, (int) (120 + 135 * (ueber ? 1 : puls))));
			g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
			g.setFont(NeonUI.mono(11));
			g.setColor(NeonUI.NEON);
			Updater.Release r = update;
			g.drawString(r == null ? "▲  UPDATE" : "▲  UPDATE  #" + r.build, 12, getHeight() / 2 + 4);
			g.dispose();
		}
	}


	/** Hintergrund mit Seitenleiste, Gitter und Neon-Licht. */
	private final class Hintergrund extends JPanel {
		/** Misst jedes Bild (inklusive aller Seiten darauf) für die anpassbare Bildrate. */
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
			int b = getWidth();
			int h = getHeight();
			if (NeonUI.neu) {
				zeichneNeu(g, b, h);
				g.dispose();
				return;
			}

			g.setColor(NeonUI.HG);
			g.fillRect(0, 0, b, h);
			// animierter Hintergrund (Einstellungen → HINTERGRUND) und farbiges Licht in den Ecken
			java.awt.Shape clip = g.getClip();
			g.clipRect(LEISTE, 0, b - LEISTE, h);
			Hintergründe.zeichne(g, hintergrund, LEISTE, 0, b - LEISTE, h);
			Hintergründe.eckenLicht(g, LEISTE, b - LEISTE, h);
			g.setClip(clip);

			// Seitenleiste
			g.setColor(NeonUI.SEITENLEISTE);
			g.fillRect(0, 0, LEISTE, h);
			g.setPaint(new GradientPaint(LEISTE - 1, 0, NeonUI.alpha(NeonUI.NEON, 120), LEISTE - 1, h,
					NeonUI.alpha(NeonUI.CYAN, 60)));
			g.fillRect(LEISTE - 1, 0, 1, h);

			// Logo
			NeonUI.logo(g, 22, 34, 54);
			g.setFont(NeonUI.titel(30));
			NeonUI.leuchtText(g, "BAMBUS", 64, 66, NeonUI.NEON, 2);
			g.setFont(NeonUI.mono(12));
			g.setColor(NeonUI.CYAN);
			g.drawString("C L I E N T", 66, 86);

			g.setColor(NeonUI.LINIE);
			g.fillRect(20, 122, LEISTE - 40, 1);
			g.setFont(NeonUI.mono(10));
			g.setColor(NeonUI.GRAU);
			g.drawString("NAVIGATION", 24, 140);

			// unten: Versionsinfo
			g.setColor(NeonUI.LINIE);
			g.fillRect(20, h - 128, LEISTE - 40, 1);
			g.setFont(NeonUI.mono(10));
			g.setColor(NeonUI.GRAU);
			g.drawString("VERSION", 24, h - 106);
			g.drawString("MINECRAFT", 24, h - 88);
			g.drawString("LOADER", 24, h - 70);
			g.setColor(NeonUI.TEXT);
			g.drawString(VERSION, 110, h - 106);
			g.drawString(installer.version(), 110, h - 88);
			g.drawString("Fabric " + Installer.LOADER_VERSION, 110, h - 70);
			// Pflichthinweis nach den Minecraft-Markenrichtlinien von Mojang
			g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 9));   // Pflichthinweis gut lesbar in normaler Schrift
			g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setColor(new Color(0x5C6B80));
			g.drawString("Kein offizielles Minecraft-Produkt.", 24, h - 44);
			g.drawString("Nicht von Mojang oder Microsoft genehmigt", 24, h - 32);
			g.drawString("oder mit ihnen verbunden.", 24, h - 20);

			// Kopfzeile
			g.setFont(NeonUI.mono(11));
			g.setColor(NeonUI.GRAU);
			String pfad = "BAMBUS  //  ";
			g.drawString(pfad, LEISTE + 28, 29);
			int px = LEISTE + 28 + g.getFontMetrics().stringWidth(pfad);
			g.setColor(NeonUI.NEON);
			for (String[] s : SEITEN) {
				if (s[0].equals(seite)) {
					g.drawString(s[1], px, 29);
				}
			}
			g.setColor(NeonUI.LINIE);
			g.fillRect(LEISTE, KOPF - 1, b - LEISTE, 1);

			// Rahmen
			g.setColor(NeonUI.alpha(NeonUI.NEON, 70));
			g.setStroke(new BasicStroke(1.5f));
			g.draw(new RoundRectangle2D.Float(0.75f, 0.75f, b - 1.5f, h - 1.5f, 22, 22));
			g.dispose();
		}
	}

	/** Hintergrund im neuen Design: Bambuswald (oder gewählte Art) über das ganze Fenster, Seitenleiste als Glas. */
	private void zeichneNeu(Graphics2D g, int b, int h) {
		g.setColor(NeonUI.HG);
		g.fillRect(0, 0, b, h);
		Hintergründe.zeichne(g, hintergrund, 0, 0, b, h);

		// Seitenleiste: dunkles Glas mit feiner Kante
		g.setColor(new Color(6, 12, 16, 175));
		g.fillRect(0, 0, LEISTE, h);
		g.setColor(new Color(255, 255, 255, 22));
		g.fillRect(LEISTE - 1, 0, 1, h);

		NeonUI.logo(g, 22, 30, 40);
		g.setFont(NeonUI.titel(24));
		g.setColor(NeonUI.TEXT);
		g.drawString("Bambus", 66, 54);
		g.setFont(NeonUI.normal(13));
		g.setColor(NeonUI.GRAU);
		g.drawString("Client", 67, 72);

		// unten: Versionsinfo
		g.setColor(new Color(255, 255, 255, 18));
		g.fillRect(20, h - 128, LEISTE - 40, 1);
		g.setFont(NeonUI.normal(11));
		String[][] info = {{"Version", VERSION}, {"Minecraft", installer.version()}, {"Loader", "Fabric " + Installer.LOADER_VERSION}};
		for (int i = 0; i < info.length; i++) {
			g.setColor(NeonUI.GRAU);
			g.drawString(info[i][0], 24, h - 104 + i * 18);
			g.setColor(NeonUI.TEXT);
			g.drawString(info[i][1], 110, h - 104 + i * 18);
		}
		// Pflichthinweis nach den Minecraft-Markenrichtlinien von Mojang
		g.setFont(NeonUI.normal(9));
		g.setColor(new Color(0x6A7888));
		g.drawString("Kein offizielles Minecraft-Produkt.", 24, h - 44);
		g.drawString("Nicht von Mojang oder Microsoft genehmigt", 24, h - 32);
		g.drawString("oder mit ihnen verbunden.", 24, h - 20);

		// Kopfzeile: Seitentitel
		g.setFont(NeonUI.titel(14));
		g.setColor(NeonUI.TEXT);
		for (String[] s : SEITEN) {
			if (s[0].equals(seite)) g.drawString(ersterGross(Sprache.t(s[1])), LEISTE + 28, 30);
		}
		g.setColor(new Color(255, 255, 255, 18));
		g.fillRect(LEISTE, KOPF - 1, b - LEISTE, 1);

		g.setColor(new Color(255, 255, 255, 34));
		g.setStroke(new BasicStroke(1f));
		g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, b - 1f, h - 1f, 22, 22));
	}

	/** „MEIN SPIEL“ → „Mein Spiel“ (Navigation im neuen Design). */
	static String ersterGross(String t) {
		StringBuilder s = new StringBuilder(t.length());
		boolean anfang = true;
		for (char c : t.toCharArray()) {
			s.append(anfang ? Character.toUpperCase(c) : Character.toLowerCase(c));
			anfang = c == ' ' || c == '-';
		}
		return s.toString();
	}

	/** Glattes Symbol je Seite (neues Design). */
	private static String navSymbol(String id) {
		switch (id) {
			case "start": return "spielen";
			case "kosmetik": return "garderobe";
			case "mods": return "ebenen";
			case "server": return "server";
			case "neu": return "neu";
			case "quests": return "pokal";
			case "meinspiel": return "kamera";
			case "helfer": return "hilfe";
			default: return "einstellungen";
		}
	}

	/** Eintrag in der Seitenleiste. */
	/** Oben rechts: Microsoft-Konto (Anmeldung ist optional). */
	/** Blätter-Guthaben oben rechts neben dem Konto – ein Klick führt zu den Quests. */
	private final class BlaetterChip extends javax.swing.JComponent {
		private boolean ueber;

		BlaetterChip() {
			setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
			setToolTipText("Deine Blätter – auf der Seite QUESTS verdienst du mehr");
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) { zeige("quests"); }
			});
		}

		@Override
		protected void paintComponent(java.awt.Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int h = getHeight();
			g.setColor(ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
			g.fillRoundRect(0, 0, getWidth() - 1, h - 1, 14, 14);
			g.setColor(ueber ? NeonUI.NEON : NeonUI.alpha(NeonUI.NEON, 110));
			g.drawRoundRect(0, 0, getWidth() - 1, h - 1, 14, 14);
			SeiteQuests.blattSaison(g, 16, h / 2 - 3, 14);
			g.setFont(NeonUI.mono(12));
			g.setColor(NeonUI.TEXT);
			g.drawString(String.valueOf(fortschritt.blaetter()), 30, h / 2 + 4);
			g.setFont(NeonUI.mono(9));
			g.setColor(NeonUI.GRAU);
			String rang = fortschritt.rangName().toUpperCase();
			g.drawString(rang, getWidth() - 10 - g.getFontMetrics().stringWidth(Sprache.t(rang)), h / 2 + 4);
			g.dispose();
		}
	}

	private final class KontoChip extends javax.swing.JComponent {
		private boolean ueber;

		KontoChip() {
			setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) {
					new MicrosoftDialog(BambusLauncher.this, konto, KontoChip.this::repaint).setVisible(true);
					pruefeEntwickler();   // nach An-/Abmelden
					repaint();
				}
			});
		}

		@Override
		protected void paintComponent(java.awt.Graphics graphics) {
			java.awt.Graphics2D g = NeonUI.glatt(graphics);
			boolean drin = konto.angemeldet();
			java.awt.Color c = drin ? NeonUI.NEON : konto.freigeschaltet() ? NeonUI.CYAN : NeonUI.GRAU;
			g.setColor(ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
			g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
			g.setColor(ueber ? c : NeonUI.LINIE);
			g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
			g.setColor(c);
			g.fillOval(12, getHeight() / 2 - 4, 8, 8);
			g.setFont(NeonUI.mono(11));
			String t = drin ? konto.name() : "MICROSOFT · ANMELDEN";
			g.setColor(drin ? NeonUI.TEXT : NeonUI.GRAU);
			g.drawString(t, 28, getHeight() / 2 + 4);
			g.dispose();
		}
	}

	private final class NavPunkt extends JComponent {
		final String id;
		private final String titel;
		private final String symbol;
		private boolean ueber;

		NavPunkt(String id, String titel, String symbol) {
			this.id = id;
			this.titel = titel;
			this.symbol = symbol;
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
			int b = getWidth();
			int h = getHeight();
			boolean aktiv = id.equals(seite);
			RoundRectangle2D form = new RoundRectangle2D.Float(1, 1, b - 3, h - 3, 12, 12);
			if (NeonUI.neu) {   // neues Design: helle Glasfläche mit Akzentstrich, glatte Symbole
				if (aktiv) {
					g.setColor(NeonUI.alpha(NeonUI.NEON, 38));
					g.fill(form);
					g.setColor(NeonUI.NEON);
					g.fillRoundRect(1, 10, 3, h - 20, 3, 3);
				} else if (ueber) {
					g.setColor(new Color(255, 255, 255, 16));
					g.fill(form);
				}
				Color farbe = aktiv ? NeonUI.TEXT : ueber ? NeonUI.TEXT : new Color(0xA6B2C2);
				NeonUI.icon(g, navSymbol(id), 18, h / 2 - 8, 16, aktiv ? NeonUI.NEON : farbe);
				g.setFont(NeonUI.normal(14));
				g.setColor(farbe);
				g.drawString(ersterGross(Sprache.t(titel)), 46, h / 2 + 5);
				g.dispose();
				return;
			}
			if (aktiv) {
				g.setPaint(new GradientPaint(0, 0, NeonUI.alpha(NeonUI.NEON, 50), b, 0, NeonUI.alpha(NeonUI.NEON, 0)));
				g.fill(form);
				g.setColor(NeonUI.NEON);
				g.fillRoundRect(0, 9, 4, h - 18, 4, 4);
				g.setColor(NeonUI.alpha(NeonUI.NEON, (int) (40 + 50 * NeonUI.puls())));
				g.fillRoundRect(0, 6, 8, h - 12, 8, 8);
			} else if (ueber) {
				g.setColor(NeonUI.alpha(Color.WHITE, 12));
				g.fill(form);
			}
			Color farbe = aktiv ? NeonUI.NEON : ueber ? NeonUI.TEXT : NeonUI.GRAU;
			Symbole.zeichne(g, symbol, 18, h / 2 - 8, 2, farbe);
			g.setFont(NeonUI.mono(13));
			if (aktiv) NeonUI.schattenText(g, titel, 46, h / 2 + 5, farbe);
			else {
				g.setColor(farbe);
				g.drawString(titel, 46, h / 2 + 5);
			}
			g.dispose();
		}
	}

	/** Minimieren / Schließen. */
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
			g.setColor(ueber ? NeonUI.TEXT : NeonUI.GRAU);
			if (VOLLBILD.equals(getText())) {
				// Vollbild: ein Rahmen – im Vollbild zwei versetzte (zurück ins Fenster)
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
