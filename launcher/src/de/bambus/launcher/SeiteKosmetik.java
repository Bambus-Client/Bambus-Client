package de.bambus.launcher;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Garderobe: links die Bühne mit deiner Figur ({@link KosmetikBuehne}), rechts Reiter und Karten ({@link KosmetikKarte}).
 * Zeigen auf eine Karte probiert das Stück an, ein Klick zieht es an. Gesperrte Stücke bleiben zur Anprobe an der Figur,
 * bis du sie freischaltest oder etwas anderes wählst.
 */
final class SeiteKosmetik extends JPanel {

	static final int CAPES = 0, FLUEGEL = 1, PARTIKEL = 2, HUETE = 3, KILL = 4, SPUR = 5;
	static final String NEU = "+neu";

	private static final int X = BambusLauncher.SEITE_X, OBEN = 104, UNTEN = 594;
	private static final int BUEHNE_B = 304;
	private static final int R_X = X + BUEHNE_B + 18, R_B = BambusLauncher.SEITE_B - BUEHNE_B - 18;
	private static final int REITER_H = 58, KARTEN_Y = OBEN + REITER_H + 44, SPALTEN = 4, ABSTAND = 10, LEISTE = 10;

	/** Namen der Arten für das Quest-System (Preise und Start-Set). */
	private static final String[] ART_NAMEN = {"cape", "fluegel", "partikel", "hut", "killeffekt", "spur"};
	private static final String[] REITER = {"Umhänge", "Flügel", "Partikel", "Hüte", "Kills", "Pfeile"};
	private static final String[] LEER = {"Kein Umhang", "Keine Flügel", "Keine Partikel", "Kein Hut", "Kein Effekt", "Keine Spur"};
	private static final int[] REIHENFOLGE = {CAPES, FLUEGEL, HUETE, PARTIKEL, KILL, SPUR};

	private final BambusLauncher l;
	private final Spielermodell modell = new Spielermodell();
	private final KosmetikBuehne buehne = new KosmetikBuehne(this, modell);
	final KosmetikBild bilder = new KosmetikBild();
	private final SkinLader skinLader;
	private final EigeneKosmetik eigene;
	private final Map<String, BufferedImage> capeBilder = new HashMap<>();
	private final Map<String, BufferedImage> fluegelBilder = new HashMap<>();
	private final Map<String, BufferedImage> fluegelBlockBilder = new HashMap<>();
	private final JPanel karten = new JPanel(null);
	private final JScrollPane rollen;
	private final TextKnopf ordner, stilHd, stilBlock;

	private BufferedImage skinBild;
	private boolean skinSchmal;
	private int art = CAPES;
	private int freigeschaltet;
	/** Gerade angezeigtes bzw. zur Anprobe angeklicktes Stück der offenen Art (null = nichts). */
	private String zeigerId, anprobeId;

	SeiteKosmetik(BambusLauncher l) {
		this.l = l;
		setOpaque(false);
		setLayout(null);
		skinLader = new SkinLader(l.installer.mcOrdner, l.installer.spielOrdner);
		eigene = new EigeneKosmetik(l.installer.spielOrdner);
		ladeBilder();

		buehne.setBounds(X, OBEN, BUEHNE_B, UNTEN - OBEN);
		add(buehne);

		int rb = (R_B - (REIHENFOLGE.length - 1) * 6) / REIHENFOLGE.length;
		for (int i = 0; i < REIHENFOLGE.length; i++) {
			Reiter r = new Reiter(REIHENFOLGE[i]);
			r.setBounds(R_X + i * (rb + 6), OBEN, rb, REITER_H);
			add(r);
		}

		int ky = OBEN + REITER_H + 10;
		ordner = new TextKnopf("Ordner", "Hier liegen deine eigenen Umhänge und Flügel als PNG", this::oeffneOrdner);
		ordner.setBounds(R_X + R_B - LEISTE - 68, ky, 68, 26);
		add(ordner);
		stilBlock = new TextKnopf("Blockbench", "Eckig mit groben Pixeln – gilt auch im Spiel", () -> setzeStil(true));
		stilBlock.setBounds(R_X + R_B - LEISTE - 68 - 6 - 88, ky, 88, 26);
		add(stilBlock);
		stilHd = new TextKnopf("HD", "Weich und biegsam – gilt auch im Spiel", () -> setzeStil(false));
		stilHd.setBounds(R_X + R_B - LEISTE - 68 - 6 - 88 - 4 - 38, ky, 38, 26);
		add(stilHd);

		karten.setOpaque(false);
		rollen = SeiteMods.scroll(karten, R_X, KARTEN_Y, R_B, UNTEN - KARTEN_Y);
		add(rollen);

		ladeEigene();
		baueKarten();
		aktualisiereModell();
		startSkin();
	}

	private void ladeBilder() {
		for (String[] c : ClientEinstellungen.CAPES) {
			merke(capeBilder, c[0], "/capes/" + c[0] + ".png");
		}
		for (String[] f : ClientEinstellungen.FLUEGEL) {
			merke(fluegelBilder, f[0], "/fluegel/" + f[0] + ".png");
			merke(fluegelBlockBilder, f[0], "/fluegel/" + f[0] + "_block.png");   // grobe Pixel für den Blockbench-Stil
		}
	}

	private static void merke(Map<String, BufferedImage> ziel, String id, String pfad) {
		Image b = BambusLauncher.bild(pfad);
		if (b instanceof BufferedImage) ziel.put(id, (BufferedImage) b);
	}

	// ================================================================== Skin

	private void startSkin() {
		SkinLader.Skin cache = skinLader.ausCache();
		setzeSkin(cache != null ? cache : SkinLader.standard(), cache != null ? "Zuletzt geladen" : "Standard-Skin");

		Thread t = new Thread(() -> {
			String[] konto = skinLader.kontoAusLauncher();
			if (konto == null) {
				SwingUtilities.invokeLater(() -> {
					if (!buehne.status().startsWith("Zuletzt")) buehne.setzeStatus("Kein Konto gefunden");
				});
				return;
			}
			try {
				SkinLader.Skin s = skinLader.lade(konto[0]);
				SwingUtilities.invokeLater(() -> setzeSkin(s, "Aus deinem Minecraft-Konto"));
			} catch (Exception e) {
				SwingUtilities.invokeLater(() -> buehne.setzeStatus("Offline – " + buehne.status()));
			}
		}, "Skin laden");
		t.setDaemon(true);
		t.start();
	}

	/** Auch von der Willkommens-Seite genutzt. */
	void ladeSkin(String name) {
		buehne.setzeName(name);
		if (name.isEmpty()) {
			return;
		}
		buehne.setzeStatus("Lade " + name + " …");
		Thread t = new Thread(() -> {
			try {
				SkinLader.Skin s = skinLader.lade(name);
				SwingUtilities.invokeLater(() -> setzeSkin(s, "Geladen"));
			} catch (Exception e) {
				String meldung = e.getMessage() != null ? e.getMessage() : "Fehler beim Laden";
				SwingUtilities.invokeLater(() -> buehne.setzeStatus(meldung));
			}
		}, "Skin laden");
		t.setDaemon(true);
		t.start();
	}

	private void setzeSkin(SkinLader.Skin s, String status) {
		modell.setSkin(s.bild, s.schmal);
		skinBild = s.bild;
		skinSchmal = s.schmal;
		bilder.setzeSkin(s.bild, s.schmal);
		buehne.setzeSkin(s, status);
		l.setzeGesicht(buehne.gesicht());
		repaint();
	}

	/** Eigene Capes/Flügel neu einlesen (Bilder für Kacheln und 3D-Vorschau). */
	private void ladeEigene() {
		bilder.vergissEigene();
		capeBilder.keySet().removeIf(EigeneKosmetik::istEigen);
		fluegelBilder.keySet().removeIf(EigeneKosmetik::istEigen);
		for (EigeneKosmetik.Eintrag e : eigene.liste(EigeneKosmetik.CAPES)) {
			capeBilder.put(e.id, e.bild);
		}
		for (EigeneKosmetik.Eintrag e : eigene.liste(EigeneKosmetik.FLUEGEL)) {
			fluegelBilder.put(e.id, e.bild);
		}
	}

	private String[][] eigeneListe(String art) {
		List<EigeneKosmetik.Eintrag> l = eigene.liste(art);
		String[][] out = new String[l.size()][];
		for (int i = 0; i < l.size(); i++) {
			out[i] = new String[]{l.get(i).id, l.get(i).name, l.get(i).farbe};
		}
		return out;
	}

	void oeffneStudio() {
		new KosmetikStudio(l, eigene, skinBild, skinSchmal, art == CAPES, ergebnis -> {
			ladeEigene();
			vergissAnprobe();
			if (EigeneKosmetik.CAPES.equals(ergebnis[0])) {
				art = CAPES;
				l.client.setzeCape(ergebnis[1]);
			} else {
				art = FLUEGEL;
				l.client.setzeFluegel(ergebnis[1]);
			}
			baueKarten();
			SwingUtilities.invokeLater(() -> SanftScroll.zu(rollen, karten.getHeight()));   // unten liegt die neue Kosmetik
			aktualisiereModell();
			buehne.drehZu(Math.PI * 0.85);
		}).setVisible(true);
	}

	void loeschen(String id, String name) {
		if (!Meldung.frage(l, Sprache.t("„" + name + "“ wirklich löschen?"), Sprache.t("Eigene Kosmetik löschen"),
				"LÖSCHEN", "ABBRECHEN", Meldung.Art.WARNUNG)) {
			return;
		}
		try {
			eigene.loeschen(art == CAPES ? EigeneKosmetik.CAPES : EigeneKosmetik.FLUEGEL, id);
			if (id.equals(angezogen(art))) {
				waehle(ClientEinstellungen.AUS);
			}
		} catch (Exception ex) {
			System.err.println("[Bambus] Löschen fehlgeschlagen: " + ex);
		}
		ladeEigene();
		baueKarten();
	}

	private void oeffneOrdner() {
		try {
			java.nio.file.Files.createDirectories(eigene.ordner().resolve(EigeneKosmetik.CAPES));
			java.nio.file.Files.createDirectories(eigene.ordner().resolve(EigeneKosmetik.FLUEGEL));
			java.awt.Desktop.getDesktop().open(eigene.ordner().toFile());
		} catch (Exception ex) {
			Meldung.zeige(l, Sprache.t("Ordner: " + eigene.ordner()), Sprache.t("Bambus Launcher"), Meldung.Art.INFO);
		}
	}

	// ================================================================ Auswahl

	int art() {
		return art;
	}

	/** Das Bild eines Umhangs oder Flügels – bei Flügeln im gewählten Stil. */
	BufferedImage textur(int art, String id) {
		if (art == CAPES) return capeBilder.get(id);
		return blockStil() && fluegelBlockBilder.containsKey(id) ? fluegelBlockBilder.get(id) : fluegelBilder.get(id);
	}

	boolean istAngezogen(String id) {
		return id.equals(angezogen(art));
	}

	boolean istAnprobe(String id) {
		return id.equals(anprobeId);
	}

	boolean istGesperrt(String id) {
		return l.fortschritt.gesperrtKosmetik(ART_NAMEN[art], id);
	}

	int preis(String id) {
		return l.fortschritt.preisKosmetik(ART_NAMEN[art], id);
	}

	/** Was die Figur bei dieser Art gerade zeigt: das Stück unter der Maus, die Anprobe oder das angezogene. */
	String sichtbar(int art) {
		if (art == this.art && zeigerId != null) return zeigerId;
		if (art == this.art && anprobeId != null) return anprobeId;
		return angezogen(art);
	}

	private String angezogen(int art) {
		switch (art) {
			case CAPES: return l.client.cape();
			case FLUEGEL: return l.client.fluegel();
			case HUETE: return l.client.hut();
			case KILL: return l.client.killEffekt();
			case SPUR: return l.client.spur();
			default: return l.client.partikel();
		}
	}

	private static String[][] feste(int art) {
		switch (art) {
			case CAPES: return ClientEinstellungen.CAPES;
			case FLUEGEL: return ClientEinstellungen.FLUEGEL;
			case HUETE: return ClientEinstellungen.HUETE;
			case KILL: return ClientEinstellungen.KILL_EFFEKTE;
			case SPUR: return ClientEinstellungen.SPUREN;
			default: return ClientEinstellungen.PARTIKEL;
		}
	}

	private boolean blockStil() {
		return l.client.wert("fluegelBlock", false);
	}

	private void setzeStil(boolean block) {
		if (block == blockStil()) return;
		l.client.setze("fluegelBlock", block);
		l.belohne("fluegel");
		stilKnoepfe();
		bilder.vergissFluegel();
		aktualisiereModell();
	}

	private void stilKnoepfe() {
		stilHd.an = !blockStil();
		stilBlock.an = blockStil();
	}

	/** Die Maus steht auf dieser Karte (null = auf keiner). */
	void zeigeAuf(String id) {
		zeigerId = id;
		aktualisiereModell();
	}

	void waehle(String id) {
		if (istGesperrt(id)) {
			anprobeId = id;
			dreheZurArt(id);
			bieteAn();
			return;
		}
		beendeAnprobe();
		switch (art) {
			case CAPES: l.client.setzeCape(id); l.belohne("cape"); break;
			case FLUEGEL: l.client.setzeFluegel(id); l.belohne("fluegel"); break;
			case HUETE: l.client.setzeHut(id); break;
			case KILL: l.client.setzeKillEffekt(id); break;
			case SPUR: l.client.setzeSpur(id); break;
			default: l.client.setzePartikel(id);
		}
		aktualisiereModell();
		dreheZurArt(id);
	}

	/** Umhang und Flügel sieht man von hinten, Hüte von vorn. */
	private void dreheZurArt(String id) {
		if (ClientEinstellungen.AUS.equals(id)) return;
		if (art == CAPES || art == FLUEGEL) buehne.drehZu(Math.PI * 0.85);
		else if (art == HUETE) buehne.drehZu(Math.PI * 0.12);
	}

	private void bieteAn() {
		if (anprobeId == null) {
			buehne.biete(null, 0, 0);
		} else {
			int preis = preis(anprobeId);
			buehne.biete(ClientEinstellungen.name(feste(art), anprobeId), preis, preis - l.fortschritt.blaetter());
		}
		aktualisiereModell();
	}

	private void vergissAnprobe() {
		zeigerId = anprobeId = null;
		buehne.biete(null, 0, 0);
	}

	void beendeAnprobe() {
		anprobeId = null;
		bieteAn();
	}

	/** Schaltet das anprobierte Stück mit Blättern frei und zieht es an. */
	void schalteFrei() {
		String id = anprobeId;
		int preis = preis(id);
		if (!l.fortschritt.kaufeKosmetik(ART_NAMEN[art], id)) {
			bieteAn();
			return;
		}
		l.blaetterMeldung(-preis);
		waehle(id);
		zaehle();
	}

	void zuDenQuests() {
		l.zeige("quests");
	}

	private void aktualisiereModell() {
		String cape = sichtbar(CAPES), fluegel = sichtbar(FLUEGEL);
		modell.setCape(capeBilder.get(cape));
		BufferedImage bild = textur(FLUEGEL, fluegel);
		modell.setFluegelBlock(bild != null && bild == fluegelBlockBilder.get(fluegel));
		modell.setFluegel(bild, ClientEinstellungen.fluegelGroesse(fluegel), ClientEinstellungen.fluegelSchulter(fluegel));
		modell.setHut(sichtbar(HUETE));
		buehne.setzeLicht(farbeVon(feste(art), sichtbar(art)));
	}

	static Color farbeVon(String[][] liste, String id) {
		for (String[] e : liste) {
			if (e[0].equals(id)) return NeonUI.farbe(e[2]);
		}
		return NeonUI.NEON;
	}

	// ================================================================ Karten

	/** Karten neu aufbauen – z. B. nachdem im Shop etwas freigeschaltet wurde. */
	void ladeKacheln() {
		vergissAnprobe();
		aktualisiereModell();
		zaehle();
	}

	private void oeffne(int neueArt) {
		if (art == neueArt) return;
		vergissAnprobe();
		art = neueArt;
		baueKarten();
		rollen.getViewport().setViewPosition(new Point(0, 0));
		aktualisiereModell();
		if (art == CAPES || art == FLUEGEL || art == HUETE) dreheZurArt("");
	}

	private void baueKarten() {
		boolean selbstBauen = art == CAPES || art == FLUEGEL;
		List<String[]> eintraege = new ArrayList<>();
		eintraege.add(new String[]{ClientEinstellungen.AUS, LEER[art], "7D8DA6"});
		for (String[] e : feste(art)) eintraege.add(e);
		if (selbstBauen) {
			for (String[] e : eigeneListe(art == CAPES ? EigeneKosmetik.CAPES : EigeneKosmetik.FLUEGEL)) eintraege.add(e);
			eintraege.add(new String[]{NEU, "Selbst bauen", "3DFF8A"});
		}
		karten.removeAll();
		int b = (R_B - LEISTE - (SPALTEN - 1) * ABSTAND) / SPALTEN;
		for (int i = 0; i < eintraege.size(); i++) {
			KosmetikKarte k = new KosmetikKarte(this, eintraege.get(i));
			k.setBounds((i % SPALTEN) * (b + ABSTAND), (i / SPALTEN) * (KosmetikKarte.HOEHE + ABSTAND), b, KosmetikKarte.HOEHE);
			karten.add(k);
		}
		int reihen = (eintraege.size() + SPALTEN - 1) / SPALTEN;
		karten.setPreferredSize(new Dimension(R_B - LEISTE, reihen * (KosmetikKarte.HOEHE + ABSTAND) - ABSTAND));
		ordner.setVisible(selbstBauen);
		stilHd.setVisible(art == FLUEGEL);
		stilBlock.setVisible(art == FLUEGEL);
		stilKnoepfe();
		zaehle();
		karten.revalidate();
		repaint();
	}

	private void zaehle() {
		freigeschaltet = 0;
		for (String[] e : feste(art)) {
			if (!istGesperrt(e[0])) freigeschaltet++;
		}
		repaint();
	}

	// ================================================================ Zeichnen

	@Override
	protected void paintComponent(Graphics graphics) {
		Graphics2D g = NeonUI.glatt(graphics);
		g.setFont(NeonUI.titel(30));
		NeonUI.leuchtText(g, "GARDEROBE", X, 62, NeonUI.TEXT, 1);
		g.setFont(NeonUI.normal(13));
		g.setColor(NeonUI.GRAU);
		g.drawString("Zeig auf etwas, um es anzuprobieren. Kosmetik ist nur für dich sichtbar.", X, 84);
		g.setFont(NeonUI.normal(12));
		g.setColor(new Color(0xB8C4D4));
		g.drawString(freigeschaltet + " " + Sprache.t("von") + " " + feste(art).length + " " + Sprache.t("freigeschaltet"), R_X + 2, OBEN + REITER_H + 27);
		g.dispose();
	}

	// ================================================================ Bauteile

	/** Reiter mit Symbol und Name; ein Punkt zeigt, dass du etwas aus dieser Art trägst. */
	private final class Reiter extends JComponent {
		private final int nummer;
		private boolean ueber;

		Reiter(int nummer) {
			this.nummer = nummer;
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; }
				@Override public void mouseExited(MouseEvent e) { ueber = false; }
				@Override public void mousePressed(MouseEvent e) { oeffne(Reiter.this.nummer); }
			});
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			boolean offen = art == nummer;
			RoundRectangle2D form = new RoundRectangle2D.Float(1, 1, b - 2, h - 2, 14, 14);
			g.setColor(NeonUI.KARTE);
			g.fill(form);
			g.setColor(offen ? NeonUI.alpha(NeonUI.NEON, 48) : new Color(255, 255, 255, ueber ? 20 : 0));
			g.fill(form);
			g.setStroke(new BasicStroke(1.2f));
			g.setColor(offen ? NeonUI.alpha(NeonUI.NEON, 210) : new Color(255, 255, 255, ueber ? 70 : 26));
			g.draw(form);
			Color farbe = offen ? NeonUI.NEON : ueber ? NeonUI.TEXT : new Color(0xB8C4D4);
			KosmetikBild.symbol(g, nummer, b / 2.0 - 10, 9, 20, farbe);
			g.setColor(offen ? NeonUI.TEXT : farbe);
			String text = Sprache.t(REITER[nummer]);
			g.setFont(NeonUI.passendeSchrift(g, NeonUI.normal(11), text, b - 6));
			NeonUI.zentriert(g, text, 0, h - 25, b, 16);
			if (!ClientEinstellungen.AUS.equals(angezogen(nummer))) {
				g.setColor(NeonUI.NEON);
				g.fillOval(b - 12, 7, 5, 5);
			}
			g.dispose();
		}
	}

	/** Kleiner Textknopf über den Karten. */
	private static final class TextKnopf extends JComponent {
		private final String text;
		private boolean ueber, an;

		TextKnopf(String text, String hinweis, Runnable klick) {
			this.text = text;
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
			int b = getWidth(), h = getHeight();
			g.setColor(an ? NeonUI.alpha(NeonUI.NEON, 60) : ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
			g.fillRoundRect(0, 0, b, h, 12, 12);
			g.setColor(an ? NeonUI.NEON : ueber ? NeonUI.TEXT : new Color(0xB8C4D4));
			g.setFont(NeonUI.normal(11));
			NeonUI.zentriert(g, text, 0, 0, b, h);
			g.dispose();
		}
	}
}
