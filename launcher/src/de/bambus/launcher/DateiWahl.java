package de.bambus.launcher;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileSystemView;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Dateien öffnen und speichern im Bambus-Look: links die üblichen Orte, rechts Ordner und passende Dateien
 * (neueste zuerst), bei Bildern mit Vorschau. Ordner werden im Hintergrund gelesen, damit langsame
 * Laufwerke das Fenster nicht einfrieren.
 */
final class DateiWahl extends BambusFenster {

	static final String[] BILDER = {"png", "jpg", "jpeg"};

	private static final int H = 560, ORTE_B = 170, LISTE_X = RAND + ORTE_B + 16, LISTE_Y = 112, ZEILE = 40, VORSCHAU = 200;
	/** Zuletzt benutzter Ordner – die nächste Auswahl beginnt wieder dort. */
	private static File zuletzt;

	private final String[] endungen;
	private final boolean speichern, bilder;
	private final int b, listeB;
	private final JTextField pfad = feld("");
	private final JTextField name = feld("");
	private final DefaultListModel<Eintrag> eintraege = new DefaultListModel<>();
	private final JList<Eintrag> liste = new JList<>(eintraege);
	private File ordner;
	private String status = "";
	private int lauf;
	private BufferedImage vorschau;
	private File vorschauVon;
	private final List<File> ergebnis = new ArrayList<>();

	/** Datei oder Ordner mit allem, was die Liste zeigt – beim Lesen einmal geholt, nicht bei jedem Zeichnen. */
	private static final class Eintrag {
		final File datei;
		final boolean istOrdner;
		final long geaendert, groesse;

		Eintrag(File f) {
			datei = f;
			istOrdner = f.isDirectory();
			geaendert = f.lastModified();
			groesse = f.length();
		}
	}

	private DateiWahl(Component eltern, String titel, boolean speichern, boolean mehrere, String[] endungen) {
		super(eltern, titel);
		this.speichern = speichern;
		this.endungen = endungen;
		bilder = Arrays.asList(endungen).contains("png");
		b = bilder ? 900 : 760;
		listeB = b - RAND - LISTE_X - (bilder ? VORSCHAU + 16 : 0);

		int y = 64;
		for (Map.Entry<String, File> ort : orte().entrySet()) {
			Ort o = new Ort(ort.getKey(), ort.getValue());
			o.setBounds(RAND, y, ORTE_B, 34);
			flaeche.add(o);
			y += 38;
			if (y > H - 110) break;
		}

		NeonUI.UmrissKnopf hoch = knopf("↑", NeonUI.GRAU, LISTE_X, 62, 40, this::hoch);
		hoch.setToolTipText(Sprache.t("Eine Ebene höher"));
		pfad.setBounds(LISTE_X + 48, 64, b - RAND - LISTE_X - 48, 34);
		pfad.addActionListener(e -> eingetippt());
		flaeche.add(pfad);

		liste.setOpaque(false);
		liste.setFixedCellHeight(ZEILE);
		liste.setFixedCellWidth(listeB - 10);
		liste.setCellRenderer(new Zeile());
		liste.setSelectionMode(mehrere ? ListSelectionModel.MULTIPLE_INTERVAL_SELECTION : ListSelectionModel.SINGLE_SELECTION);
		liste.addListSelectionListener(e -> gewaehlt());
		liste.addMouseListener(new MouseAdapter() {
			@Override public void mouseClicked(MouseEvent e) {
				int i = liste.locationToIndex(e.getPoint());
				if (e.getClickCount() == 2 && i >= 0 && liste.getCellBounds(i, i).contains(e.getPoint())) bestaetigt();
			}
		});
		liste.registerKeyboardAction(e -> hoch(), javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0), JComponent.WHEN_FOCUSED);
		flaeche.add(SeiteMods.scroll(liste, LISTE_X, LISTE_Y, listeB, H - LISTE_Y - 84));

		zuerst = speichern ? name : liste;

		int unten = H - 58;
		knopf(speichern ? "SPEICHERN" : "ÖFFNEN", NeonUI.NEON, b - RAND - 140, unten, 140, this::bestaetigt);
		knopf("ABBRECHEN", NeonUI.GRAU, b - RAND - 280, unten, 130, this::dispose);
		if (speichern) {
			name.setBounds(LISTE_X, unten + 2, b - RAND - 290 - LISTE_X, 34);
			name.addActionListener(e -> bestaetigt());
			flaeche.add(name);
		}
	}

	/** Eine Datei öffnen; null = abgebrochen. titel ist schon übersetzt. */
	static File oeffnen(Component eltern, String titel, String... endungen) {
		List<File> l = starte(new DateiWahl(eltern, titel, false, false, endungen));
		return l.isEmpty() ? null : l.get(0);
	}

	/** Eine oder mehrere Dateien öffnen; leer = abgebrochen. */
	static List<File> mehrere(Component eltern, String titel, String... endungen) {
		return starte(new DateiWahl(eltern, titel, false, true, endungen));
	}

	/** Ziel zum Speichern; die Endung wird ergänzt, vor dem Überschreiben wird gefragt. null = abgebrochen. */
	static File speichern(Component eltern, String titel, String vorschlag, String endung) {
		DateiWahl w = new DateiWahl(eltern, titel, true, false, new String[]{endung});
		w.name.setText(vorschlag);
		List<File> l = starte(w);
		return l.isEmpty() ? null : l.get(0);
	}

	private static List<File> starte(DateiWahl w) {
		File start = zuletzt != null && zuletzt.isDirectory() ? zuletzt : orte().values().iterator().next();
		w.zeige(start);
		w.oeffne(w.b, H);
		if (!w.ergebnis.isEmpty()) zuletzt = w.ergebnis.get(0).getParentFile();
		return w.ergebnis;
	}

	/** Übliche Orte und Laufwerke, soweit vorhanden. */
	private static Map<String, File> orte() {
		FileSystemView system = FileSystemView.getFileSystemView();
		File heim = new File(System.getProperty("user.home"));
		boolean windows = "windows".equals(Installer.betriebssystem());
		Map<String, File> m = new LinkedHashMap<>();
		ort(m, "Downloads", new File(heim, "Downloads"));
		// Windows verschiebt Desktop und Dokumente gern nach OneDrive – das System kennt den richtigen Ort
		ort(m, "Desktop", windows ? system.getHomeDirectory() : new File(heim, "Desktop"));
		ort(m, "Dokumente", windows ? system.getDefaultDirectory() : new File(heim, "Documents"));
		ort(m, "Bilder", new File(heim, "Pictures"));
		ort(m, "Eigener Ordner", heim);
		File[] laufwerke = File.listRoots();
		if (laufwerke != null) {
			for (File f : laufwerke) m.put(windows ? f.getPath() : "Computer", f);
		}
		return m;
	}

	private static void ort(Map<String, File> m, String name, File f) {
		if (f != null && f.isDirectory() && !m.containsValue(f)) m.put(name, f);
	}

	// ============================================================ Ablauf

	private void zeige(File ziel) {
		final int nr = ++lauf;
		ordner = ziel;
		pfad.setText(ziel.getPath());
		eintraege.clear();
		status = "Ordner wird gelesen …";
		flaeche.repaint();
		Thread t = new Thread(() -> {
			List<Eintrag> gelesen = lies(ziel);
			SwingUtilities.invokeLater(() -> {
				if (nr != lauf) return;   // inzwischen in einen anderen Ordner gewechselt
				status = gelesen == null ? "Dieser Ordner lässt sich nicht öffnen."
						: gelesen.isEmpty() ? "Hier sind keine passenden Dateien." : "";
				if (gelesen != null) for (Eintrag e : gelesen) eintraege.addElement(e);
				liste.scrollRectToVisible(new java.awt.Rectangle(0, 0, 1, 1));
				flaeche.repaint();
			});
		}, "Ordner lesen");
		t.setDaemon(true);
		t.start();
	}

	/** Ordner nach Name, danach passende Dateien, neueste zuerst. null = nicht lesbar. */
	private List<Eintrag> lies(File ziel) {
		File[] inhalt = ziel.listFiles();
		if (inhalt == null) return null;
		List<Eintrag> l = new ArrayList<>();
		for (File f : inhalt) {
			if (f.isHidden() || f.getName().startsWith(".")) continue;
			Eintrag e = new Eintrag(f);
			if (e.istOrdner || passt(f)) l.add(e);
		}
		Comparator<Eintrag> nachName = Comparator.comparing(e -> e.datei.getName().toLowerCase(Locale.ROOT));
		Collections.sort(l, (x, y) -> x.istOrdner != y.istOrdner ? (x.istOrdner ? -1 : 1)
				: x.istOrdner || x.geaendert == y.geaendert ? nachName.compare(x, y) : Long.compare(y.geaendert, x.geaendert));
		return l;
	}

	private boolean passt(File f) {
		String n = f.getName().toLowerCase(Locale.ROOT);
		for (String e : endungen) if (n.endsWith("." + e)) return true;
		return false;
	}

	private void hoch() {
		File oben = ordner.getParentFile();
		if (oben != null) zeige(oben);
	}

	/** Im Pfadfeld wurde Enter gedrückt: Ordner öffnen oder die Datei direkt nehmen. */
	private void eingetippt() {
		File f = new File(pfad.getText().trim().replace("\"", ""));
		if (f.isDirectory()) {
			zeige(f.getAbsoluteFile());
		} else if (!speichern && f.isFile() && passt(f)) {
			ergebnis.add(f.getAbsoluteFile());
			dispose();
		} else {
			status = "Diesen Ort gibt es nicht.";
			eintraege.clear();
			lauf++;
			flaeche.repaint();
		}
	}

	private void gewaehlt() {
		Eintrag e = liste.getSelectedValue();
		if (speichern && e != null && !e.istOrdner) name.setText(e.datei.getName());
		if (bilder) ladeVorschau(e == null || e.istOrdner ? null : e.datei);
	}

	@Override
	void bestaetigt() {
		List<Eintrag> wahl = liste.getSelectedValuesList();
		if (wahl.size() == 1 && wahl.get(0).istOrdner && !name.isFocusOwner()) {
			zeige(wahl.get(0).datei);
			return;
		}
		if (speichern) {
			speichereUnter(name.getText().trim());
			return;
		}
		for (Eintrag e : wahl) if (!e.istOrdner) ergebnis.add(e.datei);
		if (!ergebnis.isEmpty()) dispose();
	}

	private void speichereUnter(String n) {
		if (n.isEmpty()) {
			name.requestFocusInWindow();
			return;
		}
		if (!n.toLowerCase(Locale.ROOT).endsWith("." + endungen[0])) n += "." + endungen[0];
		File ziel = new File(ordner, n);
		if (ziel.exists() && !Meldung.frage(this, "„" + n + "“ " + Sprache.t("gibt es schon. Ersetzen?"),
				Sprache.t("Datei ersetzen"), "ERSETZEN", "ABBRECHEN", Meldung.Art.WARNUNG)) return;
		ergebnis.add(ziel);
		dispose();
	}

	// ============================================================ Vorschau

	private void ladeVorschau(File f) {
		vorschau = null;
		vorschauVon = f;
		flaeche.repaint();
		if (f == null) return;
		Thread t = new Thread(() -> {
			BufferedImage bild = verkleinert(f);
			SwingUtilities.invokeLater(() -> {
				if (!f.equals(vorschauVon)) return;
				vorschau = bild;
				flaeche.repaint();
			});
		}, "Bildvorschau");
		t.setDaemon(true);
		t.start();
	}

	/** Liest nur so viele Pixel, wie die Vorschau braucht – auch riesige Fotos bleiben schnell. */
	private static BufferedImage verkleinert(File f) {
		try (ImageInputStream in = ImageIO.createImageInputStream(f)) {
			Iterator<ImageReader> leser = ImageIO.getImageReaders(in);
			if (!leser.hasNext()) return null;
			ImageReader r = leser.next();
			try {
				r.setInput(in);
				int jedes = Math.max(1, Math.max(r.getWidth(0), r.getHeight(0)) / (VORSCHAU * 2));
				ImageReadParam p = r.getDefaultReadParam();
				p.setSourceSubsampling(jedes, jedes, 0, 0);
				return r.read(0, p);
			} finally {
				r.dispose();
			}
		} catch (Exception | OutOfMemoryError e) {
			return null;   // kein lesbares Bild – dann eben ohne Vorschau
		}
	}

	// ============================================================ Zeichnen

	@Override
	void zeichne(Graphics2D g) {
		g.setColor(NeonUI.KARTE);
		g.fillRoundRect(LISTE_X - 6, LISTE_Y - 6, listeB + 8, H - LISTE_Y - 72, 12, 12);
		g.setFont(NeonUI.normal(13));
		g.setColor(NeonUI.GRAU);
		if (!status.isEmpty()) NeonUI.zentriert(g, status, LISTE_X, LISTE_Y, listeB, 80);
		if (!speichern && liste.getSelectionMode() == ListSelectionModel.MULTIPLE_INTERVAL_SELECTION) {
			g.setFont(NeonUI.normal(12));
			g.drawString("Mit gedrückter Strg-Taste wählst du mehrere aus.", RAND, H - 34);
		}
		if (!bilder) return;
		int x = b - RAND - VORSCHAU, y = LISTE_Y - 6;
		g.setColor(NeonUI.KARTE);
		g.fillRoundRect(x, y, VORSCHAU, VORSCHAU, 12, 12);
		if (vorschau == null) {
			g.setColor(NeonUI.GRAU);
			g.setFont(NeonUI.mono(11));
			NeonUI.zentriert(g, "VORSCHAU", x, y, VORSCHAU, VORSCHAU);
			return;
		}
		double f = Math.min((VORSCHAU - 16) / (double) vorschau.getWidth(), (VORSCHAU - 16) / (double) vorschau.getHeight());
		int bb = Math.max(1, (int) (vorschau.getWidth() * f)), bh = Math.max(1, (int) (vorschau.getHeight() * f));
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, f > 1 ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
				: RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(vorschau, x + (VORSCHAU - bb) / 2, y + (VORSCHAU - bh) / 2, bb, bh, null);
	}

	/** Schreibt Dateinamen unverändert – die normale Zeichenfläche würde Wörter darin übersetzen. */
	private static void roh(Graphics2D g, Graphics ziel, String text, int x, int y, int breite) {
		Graphics2D z = (Graphics2D) ziel.create();
		z.setRenderingHints(g.getRenderingHints());
		z.setFont(g.getFont());
		z.setColor(g.getColor());
		String t = text;
		while (t.length() > 1 && z.getFontMetrics().stringWidth(t) > breite) {
			t = t.substring(0, t.length() - (t.endsWith("…") ? 2 : 1)) + "…";
		}
		z.drawString(t, x, y);
		z.dispose();
	}

	/** Zeile der Liste: Symbol, Name, bei Dateien Datum und Größe. */
	private static final class Zeile extends JComponent implements ListCellRenderer<Eintrag> {
		private final SimpleDateFormat datum = new SimpleDateFormat("dd.MM.yyyy");
		private Eintrag e;
		private boolean an;

		Zeile() { setPreferredSize(new Dimension(10, ZEILE)); }

		@Override
		public Component getListCellRendererComponent(JList<? extends Eintrag> l, Eintrag wert, int i, boolean gewaehlt, boolean fokus) {
			e = wert;
			an = gewaehlt;
			return this;
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight() - 4;
			if (an) {
				g.setColor(NeonUI.alpha(NeonUI.NEON, 36));
				g.fillRoundRect(0, 0, b - 1, h - 1, 10, 10);
				g.setColor(NeonUI.alpha(NeonUI.NEON, 170));
				g.drawRoundRect(0, 0, b - 1, h - 1, 10, 10);
			}
			int my = h / 2;
			g.setColor(e.istOrdner ? NeonUI.NEON : NeonUI.CYAN);
			if (e.istOrdner) {
				g.fillRoundRect(12, my - 8, 9, 6, 3, 3);
				g.fillRoundRect(12, my - 5, 20, 13, 4, 4);
			} else {
				g.drawRoundRect(14, my - 9, 14, 18, 3, 3);
				for (int i = 0; i < 3; i++) g.drawLine(18, my - 4 + i * 4, 24, my - 4 + i * 4);
			}
			int rechts = b - 10;
			if (!e.istOrdner) {
				g.setFont(NeonUI.normal(11));
				g.setColor(NeonUI.GRAU);
				String info = datum.format(new Date(e.geaendert)) + "  ·  " + groesse(e.groesse);
				rechts -= g.getFontMetrics().stringWidth(info);
				g.drawString(info, rechts, my + 4);
			}
			g.setFont(NeonUI.normal(13));
			g.setColor(an ? Color.WHITE : NeonUI.TEXT);
			roh(g, graphics, e.datei.getName(), 42, my + 5, rechts - 54);
			g.dispose();
		}

		private static String groesse(long bytes) {
			return bytes < 1024 * 1024 ? Math.max(1, bytes / 1024) + " KB" : String.format("%.1f MB", bytes / 1048576.0);
		}
	}

	/** Ort in der linken Spalte. */
	private final class Ort extends JComponent {
		private final String text;
		private final File ziel;
		private boolean ueber;

		Ort(String text, File ziel) {
			this.text = text;
			this.ziel = ziel;
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mousePressed(MouseEvent e) { zeige(Ort.this.ziel); }
			});
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			boolean an = ziel.equals(ordner);
			if (an || ueber) {
				g.setColor(an ? NeonUI.alpha(NeonUI.NEON, 36) : NeonUI.KARTE_HOVER);
				g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
			}
			g.setFont(NeonUI.normal(13));
			g.setColor(an ? NeonUI.NEON : ueber ? NeonUI.TEXT : new Color(0xB8C4D4));
			g.drawString(text, 14, getHeight() / 2 + 5);
			g.dispose();
		}
	}
}
