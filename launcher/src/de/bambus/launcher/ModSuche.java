package de.bambus.launcher;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * „Mods hinzufügen“: Suche bei Modrinth und CurseForge mit Kategorien und Sortierung. Weitere Treffer kommen beim
 * Herunterscrollen von selbst; ein Klick auf eine Mod zeigt Bilder und Beschreibung ({@link ModFenster}).
 */
final class ModSuche extends JPanel {

	private static final int B = BambusLauncher.SEITE_B, KARTE_B = (B - 10) / 2, KARTE_H = 84, ZEILE = KARTE_H + 8;
	private static final int KATEGORIE_Y = 88, LISTE_Y = 154;
	private static final int TIPP_PAUSE = 350;   // so lange nach dem letzten Buchstaben geht die Suche los (ms)
	private static final Color CF_FARBE = new Color(0xFF8A3D);

	/** Kategorien von Modrinth: {Kennung, Name}. */
	private static final String[][] KATEGORIEN = {
			{null, "ALLE"}, {"optimization", "LEISTUNG"}, {"utility", "NÜTZLICH"}, {"decoration", "OPTIK"}, {"game-mechanics", "SPIELMECHANIK"},
			{"adventure", "ABENTEUER"}, {"worldgen", "WELTEN"}, {"mobs", "MOBS"}, {"equipment", "AUSRÜSTUNG"}, {"storage", "LAGER"}, {"social", "CHAT"},
	};
	private static final String[][] SORTIERUNGEN = {
			{ModVerwaltung.BELIEBT, "BELIEBT"}, {ModVerwaltung.NEU, "NEU"}, {ModVerwaltung.AKTUALISIERT, "AKTUALISIERT"},
	};

	private final BambusLauncher l;
	private final ModVerwaltung mods;
	private final Runnable geaendert;
	private final SuchFeld feld = new SuchFeld("Mods suchen – z. B. Sodium, Iris, Zoom …");
	private final Timer tippPause = new Timer(TIPP_PAUSE, e -> suche());
	private final Map<String, NeonUI.UmrissKnopf> sortKnoepfe = new LinkedHashMap<>();
	private final Map<String, NeonUI.UmrissKnopf> kategorieKnoepfe = new LinkedHashMap<>();
	private final NeonUI.UmrissKnopf modrinth, curseforge, schluessel;
	private final JPanel gitter = new Gitter();
	private final JScrollPane rollen;

	private String quelle = ModVerwaltung.MODRINTH, sortierung = ModVerwaltung.BELIEBT, kategorie;
	private String gesucht = "", status = "";
	/** Nur die Antwort auf die letzte Suche zählt. */
	private int lauf;
	private boolean laedt, geladen;
	private final List<ModVerwaltung.Projekt> treffer = new ArrayList<>();
	private final Set<String> gezeigt = new HashSet<>();
	private long gesamt;
	private int weiter;

	ModSuche(BambusLauncher l, int hoehe, Runnable zurueck, Runnable geaendert) {
		super(null);
		this.l = l;
		this.mods = l.mods;
		this.geaendert = geaendert;
		setOpaque(false);
		knopf("← ZUM PROFIL", 0, 0, 128, 32, zurueck).setToolTipText("Zurück zum Profil");
		modrinth = knopf("MODRINTH", 140, 0, 110, 32, () -> waehleQuelle(ModVerwaltung.MODRINTH));
		curseforge = knopf("CURSEFORGE", 256, 0, 110, 32, () -> waehleQuelle(ModVerwaltung.CURSEFORGE));
		schluessel = knopf("SCHLÜSSEL", 372, 0, 108, 32, () -> { if (frageSchluessel()) suche(); });
		schluessel.setToolTipText("CurseForge-API-Schlüssel eintragen oder ändern");
		int x = B - SORTIERUNGEN.length * 110 + 6;
		for (String[] s : SORTIERUNGEN) {
			sortKnoepfe.put(s[0], knopf(s[1], x, 0, 104, 32, () -> { sortierung = s[0]; suche(); }));
			x += 110;
		}
		feld.setBounds(0, 42, B, 38);
		feld.addActionListener(e -> suche());
		feld.getDocument().addDocumentListener(new DocumentListener() {
			@Override public void insertUpdate(DocumentEvent e) { tippPause.restart(); }
			@Override public void removeUpdate(DocumentEvent e) { tippPause.restart(); }
			@Override public void changedUpdate(DocumentEvent e) { }
		});
		tippPause.setRepeats(false);
		add(feld);
		for (String[] k : KATEGORIEN) {
			kategorieKnoepfe.put(k[0], knopf(k[1], 0, KATEGORIE_Y, 10, 28, () -> { kategorie = k[0]; suche(); }));
		}
		gitter.setOpaque(false);
		rollen = SeiteMods.scroll(gitter, 0, LISTE_Y, B + 14, hoehe - LISTE_Y);
		rollen.getViewport().addChangeListener(e -> {
			Rectangle r = rollen.getViewport().getViewRect();
			if (!laedt && weiter < gesamt && status.isEmpty() && r.y + r.height > gitter.getHeight() - 3 * ZEILE) lade(weiter);
		});
		add(rollen);
		zeigeAuswahl();
	}

	private NeonUI.UmrissKnopf knopf(String text, int x, int y, int b, int h, Runnable aktion) {
		NeonUI.UmrissKnopf k = new NeonUI.UmrissKnopf(text, NeonUI.GRAU);
		k.setFont(NeonUI.mono(11));
		k.setBounds(x, y, b, h);
		k.addActionListener(e -> aktion.run());
		add(k);
		return k;
	}

	/** Die Seite wird gezeigt: beim ersten Mal die beliebtesten Mods, sonst die alten Treffer mit frischen Häkchen. */
	void oeffne() {
		if (!geladen) suche();
		zeigeAuswahl();
		gitter.repaint();
		SwingUtilities.invokeLater(feld::requestFocusInWindow);
	}

	/** Andere Minecraft-Version oder anderes Profil: die Treffer passen vielleicht nicht mehr. */
	void verwerfen() {
		geladen = false;
	}

	/** Hebt die gewählten Knöpfe hervor und verteilt die Kategorien (ihre Breite hängt von Sprache und Schrift ab). */
	private void zeigeAuswahl() {
		boolean cf = ModVerwaltung.CURSEFORGE.equals(quelle);
		modrinth.setzeFarbe(cf ? NeonUI.GRAU : NeonUI.NEON);
		curseforge.setzeFarbe(cf ? NeonUI.NEON : NeonUI.GRAU);
		schluessel.setVisible(cf);
		for (Map.Entry<String, NeonUI.UmrissKnopf> e : sortKnoepfe.entrySet()) {
			e.getValue().setzeFarbe(e.getKey().equals(sortierung) ? NeonUI.NEON : NeonUI.GRAU);
		}
		Graphics2D g = NeonUI.glatt(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics());
		FontMetrics fm = g.getFontMetrics(NeonUI.mono(11));
		g.dispose();
		int texte = 0, n = kategorieKnoepfe.size(), abstand = 6;
		for (NeonUI.UmrissKnopf k : kategorieKnoepfe.values()) texte += breite(fm, k);
		int rand = (B - (n - 1) * abstand - texte) / n, x = 0;
		int uebrig = B - (n - 1) * abstand - texte - rand * n;
		for (Map.Entry<String, NeonUI.UmrissKnopf> e : kategorieKnoepfe.entrySet()) {
			NeonUI.UmrissKnopf k = e.getValue();
			int b = breite(fm, k) + rand + (uebrig-- > 0 ? 1 : 0);
			k.setBounds(x, KATEGORIE_Y, b, 28);
			k.setVisible(!cf);
			k.setzeFarbe(e.getKey() == null ? kategorie == null ? NeonUI.NEON : NeonUI.GRAU : e.getKey().equals(kategorie) ? NeonUI.NEON : NeonUI.GRAU);
			x += b + abstand;
		}
		int y = cf ? LISTE_Y - 34 : LISTE_Y, unten = rollen.getY() + rollen.getHeight();
		rollen.setBounds(0, y, rollen.getWidth(), unten - y);
		repaint();
	}

	private static int breite(FontMetrics fm, NeonUI.UmrissKnopf k) {
		return fm.stringWidth(Sprache.ruhig(Sprache.t(k.getText())));
	}

	// ============================================================ Quelle

	private void waehleQuelle(String neu) {
		if (ModVerwaltung.CURSEFORGE.equals(neu) && !mods.hatCurseforge() && !frageSchluessel()) return;
		quelle = neu;
		suche();
	}

	/** CurseForge gibt Mods nur mit einem eigenen (kostenlosen) API-Schlüssel heraus. */
	private boolean frageSchluessel() {
		String eingabe = Meldung.eingabe(l, Sprache.t("CurseForge verlangt einen eigenen API-Schlüssel (kostenlos):\n"
						+ "1. Auf console.curseforge.com anmelden\n2. Unter „API keys“ den Schlüssel kopieren\n3. Hier einfügen\n\n"
						+ "Der Schlüssel bleibt nur auf diesem Computer."),
				Sprache.t("CurseForge-Schlüssel"), mods.curseforgeSchluessel());
		if (eingabe == null) return false;
		mods.setzeCurseforgeSchluessel(eingabe);
		return mods.hatCurseforge();
	}

	// ============================================================ Suchen

	/** Neue Suche mit dem, was gerade eingestellt ist. */
	private void suche() {
		tippPause.stop();
		geladen = true;
		gesucht = feld.getText().trim();
		l.icons.nochmalVersuchen();
		treffer.clear();
		gezeigt.clear();
		gesamt = weiter = 0;
		zeigeAuswahl();
		baue();
		rollen.getVerticalScrollBar().setValue(0);
		lade(0);
	}

	/** Holt die nächsten Treffer ab dieser Stelle. */
	private void lade(int ab) {
		final int nr = ++lauf;
		final String text = gesucht, wo = quelle, ordnung = sortierung, art = kategorie, version = mods.versionOffen();
		laedt = true;
		status = "";
		repaint();
		Thread t = new Thread(() -> {
			ModVerwaltung.Treffer neu = null;
			String meldung = "";
			try {
				neu = mods.suche(text, wo, ordnung, art, ab);
				if (ab == 0 && neu.mods.isEmpty()) meldung = "Nichts gefunden für Minecraft " + version + ".";
			} catch (Exception ex) {
				String grund = String.valueOf(ex.getMessage());
				meldung = grund.contains("(403)") || grund.contains("(401)") ? "CurseForge lehnt den Schlüssel ab – bitte unter SCHLÜSSEL prüfen."
						: "Keine Verbindung zu " + (ModVerwaltung.CURSEFORGE.equals(wo) ? "CurseForge" : "Modrinth") + ". Internet prüfen.";
			}
			final ModVerwaltung.Treffer fertig = neu;
			final String ergebnis = meldung;
			SwingUtilities.invokeLater(() -> {
				if (nr != lauf) return;
				laedt = false;
				status = ergebnis;
				if (fertig != null) {
					for (ModVerwaltung.Projekt p : fertig.mods) if (gezeigt.add(p.slug)) treffer.add(p);
					gesamt = fertig.gesamt;
					weiter = fertig.weiter > ab ? fertig.weiter : (int) Math.min(Integer.MAX_VALUE, gesamt);
				}
				baue();
			});
		}, "Mod-Suche");
		t.setDaemon(true);
		t.start();
	}

	/** Karten für alle Treffer anlegen (vorhandene bleiben stehen). */
	private void baue() {
		if (gitter.getComponentCount() > treffer.size()) gitter.removeAll();
		for (int i = gitter.getComponentCount(); i < treffer.size(); i++) {
			Karte k = new Karte(treffer.get(i));
			k.setBounds(i % 2 * (KARTE_B + 10), i / 2 * ZEILE, KARTE_B, KARTE_H);
			gitter.add(k);
		}
		int zeilen = (treffer.size() + 1) / 2 + (weiter < gesamt ? 1 : 0);
		gitter.setPreferredSize(new Dimension(B, Math.max(zeilen, 4) * ZEILE));
		gitter.revalidate();
		repaint();
	}

	@Override
	protected void paintComponent(Graphics graphics) {
		Graphics2D g = NeonUI.glatt(graphics);
		g.setFont(NeonUI.normal(12));
		g.setColor(status.isEmpty() ? NeonUI.GRAU : NeonUI.TEXT);
		String text = !status.isEmpty() ? status : gesamt == 0 ? Sprache.t("Suche läuft …")
				: String.format(Sprache.englisch() ? java.util.Locale.ENGLISH : java.util.Locale.GERMAN, "%,d Mods", gesamt);
		g.drawString(NeonUI.passend(g, text, B), 2, rollen.getY() - 12);
		g.dispose();
	}

	/** Zeichnet leere Karten, wo gleich Treffer kommen. */
	private final class Gitter extends JPanel {
		Gitter() {
			super(null);
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			if (!laedt) return;
			Graphics2D g = NeonUI.glatt(graphics);
			for (int i = treffer.size(); i < Math.max(8, treffer.size() + 2); i++) {
				g.setColor(NeonUI.alpha(NeonUI.KARTE, 130));
				g.fill(new RoundRectangle2D.Float(i % 2 * (KARTE_B + 10), i / 2 * ZEILE, KARTE_B, KARTE_H, 14, 14));
			}
			g.dispose();
		}
	}

	/** Ein Treffer: Icon, Name, Autor, Beschreibung; der Knopf nimmt die Mod ins Profil oder wieder heraus. */
	private final class Karte extends JComponent {
		private final ModVerwaltung.Projekt p;
		private boolean ueber, ueberKnopf;

		Karte(ModVerwaltung.Projekt p) {
			this.p = p;
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			setToolTipText("Beschreibung und Bilder ansehen");
			MouseAdapter maus = new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; ueberKnopf = false; repaint(); }
				@Override public void mouseMoved(MouseEvent e) {
					boolean k = knopf().contains(e.getPoint());
					if (k != ueberKnopf) { ueberKnopf = k; repaint(); }
				}
				@Override public void mouseClicked(MouseEvent e) {
					if (!knopf().contains(e.getPoint())) {
						ModFenster.zeige(l, p);
					} else if (mods.istDrin(p.slug)) {
						mods.nimmHeraus(p.slug);
					} else {
						mods.nimm(p);
					}
					geaendert.run();
					gitter.repaint();
				}
			};
			addMouseListener(maus);
			addMouseMotionListener(maus);
		}

		private Rectangle knopf() {
			return new Rectangle(getWidth() - 98, getHeight() - 38, 88, 28);
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			boolean cf = ModVerwaltung.CURSEFORGE.equals(p.quelle()), drin = mods.istDrin(p.slug);
			RoundRectangle2D form = new RoundRectangle2D.Float(0.5f, 0.5f, b - 1, h - 1, 14, 14);
			g.setColor(ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
			g.fill(form);
			g.setStroke(new BasicStroke(1f));
			g.setColor(drin ? NeonUI.alpha(NeonUI.NEON, 110) : NeonUI.LINIE);
			g.draw(form);
			ModIcons.zeichne(g, l.icons.icon(p.icon), p.titel, 12, (h - 56) / 2, 56, cf ? CF_FARBE : NeonUI.CYAN);

			int tx = 82, textB = b - tx - 112;
			g.setFont(NeonUI.titel(14));
			g.setColor(NeonUI.TEXT);
			g.drawString(NeonUI.passend(g, p.titel, b - tx - 92), tx, 24);
			g.setFont(NeonUI.normal(12));
			g.setColor(NeonUI.GRAU);
			String[] zeilen = zweiZeilen(g, Sprache.t(p.beschreibung), textB);
			g.drawString(zeilen[0], tx, 42);
			g.drawString(zeilen[1], tx, 57);
			g.setFont(NeonUI.normal(11));
			if (!p.autor.isEmpty()) {
				g.setColor(NeonUI.alpha(NeonUI.GRAU, 190));
				g.drawString(NeonUI.passend(g, (Sprache.englisch() ? "by " : "von ") + p.autor, textB), tx, 73);
			}
			String zahl = downloads(p.downloads);
			if (!zahl.isEmpty()) {
				int zb = g.getFontMetrics().stringWidth(zahl);
				g.setColor(NeonUI.GRAU);
				g.drawString(zahl, b - 12 - zb, 23);
				NeonUI.icon(g, "runter", b - 26 - zb, 13, 11, NeonUI.GRAU);
			}
			Rectangle r = knopf();
			RoundRectangle2D k = new RoundRectangle2D.Float(r.x, r.y, r.width, r.height, 10, 10);
			g.setFont(NeonUI.mono(11));
			if (drin) {
				g.setColor(ueberKnopf ? new Color(255, 255, 255, 30) : NeonUI.alpha(NeonUI.NEON, 30));
				g.fill(k);
				g.setColor(ueberKnopf ? NeonUI.TEXT : NeonUI.NEON);
			} else {
				NeonUI.hauptKnopf(g, k, ueberKnopf, false);
				g.setColor(Color.WHITE);
			}
			String text = !drin ? "+ DAZU" : ueberKnopf ? "ENTFERNEN" : "✓ DRIN";
			g.setFont(NeonUI.passendeSchrift(g, g.getFont(), Sprache.ruhig(Sprache.t(text)), r.width - 10));
			NeonUI.zentriert(g, text, r.x, r.y, r.width, r.height);
			g.dispose();
		}
	}

	/** Text auf höchstens zwei Zeilen umbrechen (zweite Zeile mit „…“ gekürzt). */
	private static String[] zweiZeilen(Graphics2D g, String text, int max) {
		FontMetrics fm = g.getFontMetrics();
		if (fm.stringWidth(text) <= max) return new String[]{text, ""};
		int bruch = text.length();
		while (bruch > 0 && fm.stringWidth(text.substring(0, bruch)) > max) bruch--;
		int leer = text.lastIndexOf(' ', bruch);
		if (leer > bruch / 2) bruch = leer;
		return new String[]{text.substring(0, bruch), NeonUI.passend(g, text.substring(bruch).trim(), max)};
	}

	/** „269,8 Mio.“, „12 Tsd.“ */
	static String downloads(long n) {
		boolean en = Sprache.englisch();
		if (n >= 1_000_000) {
			String m = String.format(java.util.Locale.ENGLISH, "%.1f", n / 1e6);
			return en ? m + "M" : m.replace('.', ',') + " Mio.";
		}
		if (n >= 1_000) return n / 1000 + (en ? "K" : " Tsd.");
		return n > 0 ? String.valueOf(n) : "";
	}
}
