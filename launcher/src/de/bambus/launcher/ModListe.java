package de.bambus.launcher;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Die Mods des geöffneten Profils: suchen, nach an/aus filtern, einzeln oder alle zusammen schalten. Ein Klick auf
 * eine Mod zeigt ihre Beschreibung ({@link ModFenster}).
 */
final class ModListe extends JPanel {

	private static final int B = BambusLauncher.SEITE_B, ZEILE = 56, LISTE_Y = 44;
	private static final Color CF_FARBE = new Color(0xFF8A3D);

	/** Welche Mods zu sehen sind. */
	private enum Filter {
		ALLE("ALLE"), AN("AN"), AUS("AUS");

		final String name;

		Filter(String name) {
			this.name = name;
		}

		boolean passt(Mod m) {
			return this == ALLE || m.an == (this == AN);
		}
	}

	/** Eine Mod des Profils, egal woher sie kommt. */
	private static final class Mod {
		String titel, text, marke, iconAdresse;
		Color farbe;
		boolean an;
		/** Schlüssel im Profil – null bei einer eigenen Datei. */
		String slug;
		ModVerwaltung.EigeneMod eigene;
		/** Datei im Mods-Ordner; null, solange sie noch nicht geladen ist. */
		Path datei;
		boolean entfernbar;

		String titel() {
			ModDatei d = eigene == null ? null : ModDatei.gelesen(datei);
			return d == null ? titel : d.name;
		}

		String text() {
			ModDatei d = eigene == null ? null : ModDatei.gelesen(datei);
			return d == null || d.beschreibung.isEmpty() ? text : d.beschreibung;
		}
	}

	private final BambusLauncher l;
	private final ModVerwaltung mods;
	/** Nach jeder Änderung an der Auswahl (Zähler, FPS-Boost und Profil-Liste auffrischen). */
	private final Runnable geaendert;
	private final NeonUI.Feld suche = new SuchFeld("Installierte Mods suchen …");
	private final List<NeonUI.UmrissKnopf> filterKnoepfe = new ArrayList<>();
	private final JPanel liste = new JPanel(null);
	private Filter filter = Filter.ALLE;
	private List<Mod> alle = new ArrayList<>();
	private int lesen;

	ModListe(BambusLauncher l, int hoehe, Runnable geaendert) {
		super(null);
		this.l = l;
		this.mods = l.mods;
		this.geaendert = geaendert;
		setOpaque(false);
		suche.setBounds(0, 0, 290, 34);
		add(suche);
		suche.getDocument().addDocumentListener(new DocumentListener() {
			@Override public void insertUpdate(DocumentEvent e) { zeige(); }
			@Override public void removeUpdate(DocumentEvent e) { zeige(); }
			@Override public void changedUpdate(DocumentEvent e) { }
		});
		int x = 300;
		for (Filter f : Filter.values()) {
			NeonUI.UmrissKnopf k = knopf("", x, 84, () -> {
				filter = f;
				zeige();
			});
			filterKnoepfe.add(k);
			x += 90;
		}
		knopf("ALLE AN", B - 218, 106, () -> schalteAlle(true)).setToolTipText("Alle angezeigten Mods einschalten");
		knopf("ALLE AUS", B - 106, 106, () -> schalteAlle(false)).setToolTipText("Alle angezeigten Mods ausschalten");
		liste.setOpaque(false);
		add(SeiteMods.scroll(liste, 0, LISTE_Y, B + 14, hoehe - LISTE_Y));
	}

	private NeonUI.UmrissKnopf knopf(String text, int x, int b, Runnable aktion) {
		NeonUI.UmrissKnopf k = new NeonUI.UmrissKnopf(text, NeonUI.GRAU);
		k.setFont(NeonUI.mono(11));
		k.setBounds(x, 0, b, 34);
		k.addActionListener(e -> aktion.run());
		add(k);
		return k;
	}

	/** Ein anderes Profil wurde geöffnet: Suche und Filter von vorne. */
	void neuesProfil() {
		filter = Filter.ALLE;
		suche.setText("");
		aktualisiere();
	}

	/** Liest die Mods des geöffneten Profils neu ein. */
	void aktualisiere() {
		alle = sammle();
		zeige();
		dateienLesen();
	}

	private List<Mod> sammle() {
		List<Mod> l = new ArrayList<>();
		for (ModVerwaltung.Projekt p : mods.extras()) {
			boolean cf = ModVerwaltung.CURSEFORGE.equals(p.quelle());
			Mod m = mod(p.titel, p.beschreibung, cf ? "CURSEFORGE" : "MODRINTH", cf ? CF_FARBE : NeonUI.CYAN, mods.istAn(p.slug));
			m.slug = p.slug;
			m.iconAdresse = p.icon;
			m.datei = mods.dateiVon(p.slug);
			m.entfernbar = true;
			l.add(m);
		}
		for (ModVerwaltung.EigeneMod e : mods.eigeneMods()) {
			Mod m = mod(e.name(), e.datei.getFileName().toString(), "DATEI", NeonUI.PINK, e.an);
			m.eigene = e;
			m.datei = e.datei;
			m.entfernbar = true;
			l.add(m);
		}
		for (String[] e : ModVerwaltung.EMPFOHLEN) {
			boolean fps = "FPS".equals(e[3]);
			Mod m = mod(e[1], e[2], fps ? "FPS" : "MENÜ", fps ? NeonUI.NEON : NeonUI.CYAN, mods.istAn(e[0]));
			m.slug = e[0];
			m.datei = mods.dateiVon(e[0]);
			l.add(m);
		}
		return l;
	}

	private static Mod mod(String titel, String text, String marke, Color farbe, boolean an) {
		Mod m = new Mod();
		m.titel = titel;
		m.text = text;
		m.marke = marke;
		m.farbe = farbe;
		m.an = an;
		return m;
	}

	/** Namen und Versionen aus den Mod-Dateien holen, ohne die Oberfläche aufzuhalten. */
	private void dateienLesen() {
		final int nr = ++lesen;
		List<Path> dateien = new ArrayList<>();
		for (Mod m : alle) if (m.datei != null) dateien.add(m.datei);
		Thread t = new Thread(() -> {
			for (Path p : dateien) ModDatei.lies(p);
			SwingUtilities.invokeLater(() -> { if (nr == lesen) zeige(); });   // Suche und Namen kennen jetzt mehr
		}, "Mod-Dateien lesen");
		t.setDaemon(true);
		t.start();
	}

	/** Zeigt die Mods, die zu Suche und Filter passen. */
	private void zeige() {
		int an = 0;
		for (Mod m : alle) if (m.an) an++;
		int[] anzahl = {alle.size(), an, alle.size() - an};
		for (Filter f : Filter.values()) {
			NeonUI.UmrissKnopf k = filterKnoepfe.get(f.ordinal());
			k.setText(Sprache.ruhig(Sprache.t(f.name)) + "  " + anzahl[f.ordinal()]);
			k.setzeFarbe(f == filter ? NeonUI.NEON : NeonUI.GRAU);
		}
		liste.removeAll();
		int y = 0;
		for (Mod m : sichtbar()) {
			Zeile z = new Zeile(m);
			z.setBounds(0, y, B, ZEILE - 6);
			liste.add(z);
			y += ZEILE;
		}
		if (y == 0) {
			JComponent leer = new JComponent() {
				@Override protected void paintComponent(Graphics graphics) {
					Graphics2D g = NeonUI.glatt(graphics);
					g.setFont(NeonUI.normal(13));
					g.setColor(NeonUI.GRAU);
					NeonUI.zentriert(g, "Keine passende Mod in diesem Profil.", 0, 0, getWidth(), getHeight());
					g.dispose();
				}
			};
			leer.setBounds(0, 0, B, 90);
			liste.add(leer);
		}
		liste.setPreferredSize(new Dimension(B, Math.max(y, 90)));
		liste.revalidate();
		liste.repaint();
	}

	private List<Mod> sichtbar() {
		String text = suche.getText().trim().toLowerCase(Locale.ROOT);
		List<Mod> l = new ArrayList<>();
		for (Mod m : alle) {
			if (filter.passt(m) && (m.titel() + " " + m.titel + " " + m.text()).toLowerCase(Locale.ROOT).contains(text)) l.add(m);
		}
		return l;
	}

	// ============================================================ Ändern

	private void schalteAlle(boolean an) {
		List<Mod> welche = sichtbar();
		welche.removeIf(m -> m.an == an);
		if (welche.isEmpty()) return;
		if (!an && !Meldung.frage(l, Sprache.t("Alle angezeigten Mods ausschalten?") + " (" + welche.size() + ")", Sprache.t("Mods ausschalten"),
				"AUSSCHALTEN", "ABBRECHEN")) return;
		for (Mod m : welche) schalte(m, an);
		fertig();
	}

	private void schalte(Mod m, boolean an) {
		if (m.slug != null) {
			mods.setzeAn(m.slug, an);
			return;
		}
		try {
			mods.schalteEigene(m.eigene, an);
		} catch (Exception ex) {
			Meldung.zeige(l, Sprache.t("Umschalten fehlgeschlagen: " + ex.getMessage()), Sprache.t("Bambus Launcher"), Meldung.Art.WARNUNG);
		}
	}

	private void entferne(Mod m) {
		if (m.slug != null) {
			mods.nimmHeraus(m.slug);
		} else {
			if (!Meldung.frage(l, Sprache.t("„" + m.titel() + "“ löschen?"), Sprache.t("Mod entfernen"),
					"LÖSCHEN", "ABBRECHEN", Meldung.Art.WARNUNG)) return;
			try {
				mods.loescheEigene(m.eigene);
			} catch (Exception ex) {
				Meldung.zeige(l, Sprache.t("Löschen fehlgeschlagen: " + ex.getMessage()), Sprache.t("Bambus Launcher"), Meldung.Art.WARNUNG);
			}
		}
		fertig();
	}

	private void details(Mod m) {
		if (m.slug == null) {
			ModFenster.zeige(l, m.datei, m.titel(), m.text());
		} else {
			ModFenster.zeige(l, new ModVerwaltung.Projekt(m.slug, m.titel, m.text, 0, m.iconAdresse, ""));
			fertig();   // im Fenster lassen sich Mod und Version ändern
		}
	}

	private void fertig() {
		aktualisiere();
		geaendert.run();
	}

	/** „mc1.21.11-0.8.13-fabric“ → „0.8.13“: Minecraft-Version und Loader weglassen, sie stehen schon im Profil. */
	static String kurzeVersion(String nummer, String mc) {
		String v = nummer.replace("mc" + mc, "").replace(mc, "").replaceAll("(?i)[-+_]?fabric", "")
				.replaceAll("[-+_]{2,}", "-").replaceAll("^[-+_.]+|[-+_.]+$", "");
		return v.isEmpty() ? nummer : v;
	}

	// ============================================================ Zeile

	/** Eine Mod: Icon, Name, Herkunft und Beschreibung, rechts Entfernen, Version und Schalter. */
	private final class Zeile extends JComponent {
		private final Mod m;
		private boolean ueber;
		/** Teil unter der Maus: Schalter, Version, Entfernen oder nichts davon. */
		private Rectangle teil;

		Zeile(Mod m) {
			this.m = m;
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			MouseAdapter maus = new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; teil = null; repaint(); }
				@Override public void mouseMoved(MouseEvent e) {
					Rectangle t = bei(e);
					if (t == null ? teil == null : t.equals(teil)) return;
					teil = t;
					setToolTipText(t == null ? "Beschreibung und Bilder ansehen" : t.equals(schalter()) ? m.an ? "Ausschalten" : "Einschalten"
							: t.equals(version()) ? "Version wählen" : "Aus dem Profil entfernen");
					repaint();
				}
				@Override public void mouseClicked(MouseEvent e) {
					Rectangle t = bei(e);
					if (t == null) {
						details(m);
					} else if (t.equals(schalter())) {
						schalte(m, !m.an);
						fertig();
					} else if (t.equals(version())) {
						ModVersionWahl.waehle(l, mods, m.slug, m.titel, ModListe.this::zeige);
					} else {
						entferne(m);
					}
				}
			};
			addMouseListener(maus);
			addMouseMotionListener(maus);
		}

		private Rectangle schalter() {
			return new Rectangle(getWidth() - 62, 0, 62, getHeight());
		}

		/** Nur für Mods von Modrinth und CurseForge. */
		private Rectangle version() {
			return m.slug == null ? new Rectangle() : new Rectangle(getWidth() - 212, (getHeight() - 28) / 2, 142, 28);
		}

		private Rectangle entfernen() {
			return m.entfernbar ? new Rectangle(getWidth() - 250, (getHeight() - 28) / 2, 28, 28) : new Rectangle();
		}

		private Rectangle bei(MouseEvent e) {
			for (Rectangle r : new Rectangle[]{schalter(), version(), entfernen()}) if (r.contains(e.getPoint())) return r;
			return null;
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			RoundRectangle2D form = new RoundRectangle2D.Float(0.5f, 0.5f, b - 1, h - 1, 14, 14);
			g.setColor(ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
			g.fill(form);
			g.setStroke(new BasicStroke(1f));
			g.setColor(m.an && !NeonUI.neu ? NeonUI.alpha(m.farbe, 140) : NeonUI.LINIE);
			g.draw(form);

			String url = m.iconAdresse != null ? m.iconAdresse : m.slug == null ? null : mods.iconAdresse(m.slug);
			BufferedImage bild = m.eigene != null ? l.icons.ausDatei(m.datei) : l.icons.icon(url);
			ModIcons.zeichne(g, bild, m.titel(), 9, (h - 34) / 2, 34, m.an ? m.farbe : NeonUI.GRAU);
			int tx = 55, textB = b - tx - 262;
			g.setFont(NeonUI.titel(14));
			g.setColor(m.an ? NeonUI.TEXT : NeonUI.GRAU);
			g.drawString(NeonUI.passend(g, m.titel(), textB), tx, 21);
			g.setFont(NeonUI.mono(9));
			int mb = g.getFontMetrics().stringWidth(Sprache.ruhig(Sprache.t(m.marke))) + 10;
			g.setColor(NeonUI.alpha(m.farbe, 40));
			g.fillRoundRect(tx, 28, mb, 14, 7, 7);
			g.setColor(m.farbe);
			g.drawString(m.marke, tx + 5, 38);
			g.setFont(NeonUI.normal(12));
			g.setColor(NeonUI.GRAU);
			g.drawString(NeonUI.passend(g, m.text(), textB - mb - 8), tx + mb + 8, 39);

			if (m.entfernbar && ueber) {
				Rectangle r = entfernen();
				boolean hell = r.equals(teil);
				if (hell) {
					g.setColor(new Color(255, 255, 255, 22));
					g.fillRoundRect(r.x, r.y, r.width, r.height, 10, 10);
				}
				NeonUI.icon(g, "muell", r.x + 6, r.y + 6, 16, hell ? NeonUI.TEXT : NeonUI.GRAU);
			}
			if (m.slug != null) versionsKnopf(g);
			NeonUI.schalter(g, b - 52, (h - 20) / 2, 40, 20, m.an, m.farbe);
			g.dispose();
		}

		/** „0.8.13 · automatisch“ oder die fest gewählte Version. */
		private void versionsKnopf(Graphics2D g) {
			Rectangle r = version();
			boolean hell = r.equals(teil);
			String[] fest = mods.festeVersion(m.slug);
			RoundRectangle2D pille = new RoundRectangle2D.Float(r.x + 0.5f, r.y + 0.5f, r.width - 1, r.height - 1, 10, 10);
			g.setColor(hell ? new Color(255, 255, 255, 26) : new Color(255, 255, 255, 8));
			g.fill(pille);
			g.setStroke(new BasicStroke(1f));
			g.setColor(fest != null ? NeonUI.alpha(NeonUI.NEON, 150) : NeonUI.LINIE);
			g.draw(pille);
			ModDatei d = ModDatei.gelesen(m.datei);
			String nummer = fest != null ? fest[1] : d == null ? null : d.version;
			String text = nummer == null ? Sprache.t("Automatisch") : kurzeVersion(nummer, mods.versionOffen());
			g.setFont(NeonUI.normal(12));
			g.setColor(hell ? NeonUI.TEXT : NeonUI.LEISE);
			g.drawString(NeonUI.passend(g, text, r.width - 34), r.x + 10, r.y + 18);
			NeonUI.icon(g, "runter", r.x + r.width - 20, r.y + 8, 12, hell ? NeonUI.TEXT : NeonUI.GRAU);
		}
	}
}
