package de.bambus.launcher;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PROFILE: Zuerst die Liste aller Profile (sortierbar, als Liste oder Kacheln) – jedes lässt sich direkt
 * spielen. Ein Klick öffnet ein Profil mit seinen installierten Mods; „+ MODS HINZUFÜGEN“ führt zu einer
 * eigenen Seite mit Suche bei Modrinth und CurseForge, mit Mod-Icons. Gespielt wird mit dem aktiven Profil.
 */
final class SeiteMods extends JPanel {

	private static final int X = BambusLauncher.SEITE_X, VB = BambusLauncher.SEITE_B;
	private static final int HB = (VB - 16) / 2, RX = X + HB + 16;   // halbe Breite und Beginn der rechten Hälfte

	private final BambusLauncher l;
	private final ModVerwaltung mods;
	private final BoostKarte boost;
	private final JPanel profilListe = liste();
	private final ModListe installiert;
	private final ModSuche entdecken;
	/** Mods, nach deren Icon gerade gefragt wird. */
	private final Set<String> iconGefragt = new HashSet<>();

	/** Bauteile der Profil-Liste bzw. des geöffneten Profils – je nach Ansicht sichtbar. */
	private final List<JComponent> listeTeile = new ArrayList<>();
	private final List<JComponent> profilTeile = new ArrayList<>();
	private List<JComponent> sammeln;
	/** Ansicht: Profil-Liste, geöffnetes Profil oder „Mods hinzufügen“. */
	private static final int LISTE = 0, PROFIL = 1, ENTDECKEN = 2;
	private int ansicht = LISTE;
	private final Map<String, NeonUI.UmrissKnopf> sortKnoepfe = new HashMap<>();
	private NeonUI.UmrissKnopf ansichtKnopf, aktivierenKnopf, pruefKnopf;
	private boolean profilOffen;
	/** Minecraft-Version, zu der die Treffer der Suche passen. */
	private String sucheFuer = "";

	SeiteMods(BambusLauncher l) {
		this.l = l;
		this.mods = l.mods;
		setOpaque(false);
		setLayout(null);

		// ---- Ansicht 1: Liste aller Profile
		sammeln = listeTeile;
		String[][] sortierungen = {
				{ModVerwaltung.NACH_ZULETZT, "ZULETZT"}, {ModVerwaltung.NACH_NAME, "NAME"},
				{ModVerwaltung.NACH_MODS, "MODS"}, {ModVerwaltung.NACH_NEU, "NEUESTE"},
		};
		for (int i = 0; i < sortierungen.length; i++) {
			final String nach = sortierungen[i][0];
			NeonUI.UmrissKnopf k = knopf(sortierungen[i][1], NeonUI.GRAU, X + 84 + i * 88, 102, 82, 32, () -> {
				mods.setzeProfilSortierung(nach);
				baueProfile();
			});
			sortKnoepfe.put(nach, k);
		}
		ansichtKnopf = knopf("KACHELN", NeonUI.CYAN, X + 84 + 4 * 88 + 10, 102, 92, 32, () -> {
			mods.setzeProfilAnsicht(ModVerwaltung.ALS_LISTE.equals(mods.profilAnsicht()) ? ModVerwaltung.ALS_KACHELN : ModVerwaltung.ALS_LISTE);
			baueProfile();
		});
		ansichtKnopf.setToolTipText("Zwischen Liste und Kacheln wechseln");
		knopf("+ NEUES PROFIL", NeonUI.NEON, X + VB - 150, 102, 150, 32, this::neuesProfil);
		teil(scroll(profilListe, X, 148, VB + 14, 452));

		// ---- Ansicht 2: ein geöffnetes Profil
		sammeln = profilTeile;
		knopf("← PROFILE", NeonUI.CYAN, X, 104, 112, 32, this::zurListe).setToolTipText("Zurück zur Liste aller Profile");
		int kx = X + VB - 5 * 92 - 4 * 8;
		aktivierenKnopf = knopf("AKTIVIEREN", NeonUI.NEON, kx, 104, 92, 32, () -> {
			mods.setzeAktivesProfil(mods.offenesProfil());
			aktualisiere();
		});
		aktivierenKnopf.setToolTipText("Mit diesem Profil spielen");
		knopf("NAME", NeonUI.GRAU, kx + 100, 104, 92, 32, this::profilUmbenennen).setToolTipText("Profil umbenennen");
		knopf("VERSION", NeonUI.CYAN, kx + 200, 104, 92, 32, this::profilVersion)
				.setToolTipText("Minecraft-Version dieses Profils ändern");
		knopf("KOPIE", NeonUI.GRAU, kx + 300, 104, 92, 32, this::profilKopieren).setToolTipText("Profil mit allen Mods kopieren");
		knopf("LÖSCHEN", NeonUI.PINK, kx + 400, 104, 92, 32, this::profilLoeschen).setToolTipText("Profil löschen");

		// ---- installierte Mods (volle Breite), darüber FPS-Boost und MODS HINZUFÜGEN
		boost = new BoostKarte();
		boost.setBounds(X, 154, HB, 58);
		teil(boost);
		NeonUI.UmrissKnopf hinzu = knopf("+  MODS HINZUFÜGEN", NeonUI.NEON, RX, 154, HB, 58, this::zeigeEntdecken);
		hinzu.setFont(NeonUI.titel(16));
		hinzu.setToolTipText("Mods bei Modrinth oder CurseForge suchen – mit Icons");
		installiert = new ModListe(l, 314, () -> {
			boost.repaint();
			baueProfile();
		});
		installiert.setBounds(X, 226, VB + 14, 314);
		teil(installiert);
		knopf("+ MOD-DATEI", NeonUI.GRAU, X, 554, 150, 36, this::dateiHinzufuegen);
		knopf("ORDNER ÖFFNEN", NeonUI.GRAU, X + 158, 554, 150, 36, () -> {
			try {
				java.nio.file.Files.createDirectories(l.installer.modsOrdner);
				java.awt.Desktop.getDesktop().open(l.installer.modsOrdner.toFile());
			} catch (Exception ex) {
				Meldung.zeige(l, Sprache.t("Mods-Ordner: " + l.installer.modsOrdner), Sprache.t("Bambus Launcher"), Meldung.Art.INFO);
			}
		});

		pruefKnopf = knopf("MODS PRÜFEN", NeonUI.CYAN, X + 316, 554, 150, 36, this::modsPruefen);
		pruefKnopf.setToolTipText("Profil aktivieren, Mods einrichten und auf Probleme prüfen (Autofix)");

		NeonUI.SpielKnopf profilSpielen = new NeonUI.SpielKnopf("SPIELEN");
		profilSpielen.setFont(NeonUI.titel(18));
		profilSpielen.setBounds(X + VB - 214, 540, 221, 63);
		profilSpielen.setToolTipText("Dieses Profil aktivieren und Minecraft starten");
		profilSpielen.addActionListener(e -> spielenMit(mods.offenesProfil()));
		teil(profilSpielen);

		// ---- Ansicht 3: Mods hinzufügen (Modrinth / CurseForge mit Icons und Suche)
		entdecken = new ModSuche(l, 498, () -> {
			installiert.aktualisiere();
			zeigeAnsicht(PROFIL);
		}, () -> {
			boost.repaint();
			baueProfile();
		});
		entdecken.setBounds(X, 104, VB + 14, 498);
		add(entdecken);
		sammeln = null;

		baueProfile();
		setTransferHandler(new ModAblage());
		zeigeAnsicht(false);
	}

	/** .jar-Dateien lassen sich direkt auf ein geöffnetes Profil ziehen. */
	private final class ModAblage extends javax.swing.TransferHandler {
		@Override
		public boolean canImport(TransferSupport s) {
			return ansicht == PROFIL && s.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor);
		}

		@Override
		@SuppressWarnings("unchecked")
		public boolean importData(TransferSupport s) {
			if (!canImport(s)) return false;
			try {
				List<File> dateien = (List<File>) s.getTransferable().getTransferData(java.awt.datatransfer.DataFlavor.javaFileListFlavor);
				SwingUtilities.invokeLater(() -> nimmDateien(dateien));   // erst loslassen, dann vielleicht eine Meldung zeigen
				return true;
			} catch (Exception e) {
				return false;
			}
		}
	}

	private <T extends JComponent> T teil(T c) {
		add(c);
		if (sammeln != null) sammeln.add(c);
		return c;
	}

	/** Profil-Liste (false) oder geöffnetes Profil (true) zeigen. */
	private void zeigeAnsicht(boolean profil) {
		zeigeAnsicht(profil ? PROFIL : LISTE);
	}

	private void zeigeAnsicht(int neu) {
		ansicht = neu;
		profilOffen = neu != LISTE;
		for (JComponent c : listeTeile) c.setVisible(neu == LISTE);
		for (JComponent c : profilTeile) c.setVisible(neu == PROFIL);
		entdecken.setVisible(neu == ENTDECKEN);
		aktivierenKnopf.setVisible(neu == PROFIL && !mods.offenesProfil().equals(mods.aktivesProfil()));
		repaint();
	}

	/** Seite „Mods hinzufügen“ des geöffneten Profils. */
	private void zeigeEntdecken() {
		zeigeAnsicht(ENTDECKEN);
		entdecken.oeffne();
	}

	/** Profil aktivieren und Minecraft starten (der Fortschritt erscheint auf der Startseite). */
	void spielenMit(String id) {
		waehleAktiv(id);
		l.zeige("start");
		l.spielen();
	}

	/** Anderes Profil zum Spielen wählen (ein geöffnetes Profil wird dabei geschlossen). */
	void waehleAktiv(String id) {
		mods.oeffne(null);
		mods.setzeAktivesProfil(id);
		baueProfile();
		zeigeAnsicht(LISTE);
	}

	/** Zurück auf der Startseite gilt wieder das aktive Profil – sonst startete SPIELEN das nur geöffnete. */
	void schliesseProfil() {
		if (ansicht != LISTE && !l.start.istBeschaeftigt()) zurListe();
	}

	/** Öffnet ein Profil: erst jetzt lassen sich seine Mods einstellen. */
	void oeffneProfil(String id) {
		if (!mods.versionDesProfils(id).equals(sucheFuer)) entdecken.verwerfen();
		sucheFuer = mods.versionDesProfils(id);
		mods.oeffne(id);
		l.belohne("profil");
		installiert.neuesProfil();
		boost.repaint();
		zeigeAnsicht(PROFIL);
	}

	private void zurListe() {
		mods.oeffne(null);
		baueProfile();
		zeigeAnsicht(false);
	}

	private NeonUI.UmrissKnopf knopf(String text, Color farbe, int x, int y, int b, int h, Runnable aktion) {
		NeonUI.UmrissKnopf k = new NeonUI.UmrissKnopf(text, farbe);
		k.setFont(NeonUI.mono(11));
		k.setBounds(x, y, b, h);
		k.addActionListener(e -> aktion.run());
		return teil(k);
	}

	// ============================================================ Profile

	private void baueProfile() {
		profilListe.removeAll();
		String nach = mods.profilSortierung();
		for (Map.Entry<String, NeonUI.UmrissKnopf> e : sortKnoepfe.entrySet()) {
			e.getValue().setzeFarbe(e.getKey().equals(nach) ? NeonUI.NEON : NeonUI.GRAU);
		}
		boolean kacheln = ModVerwaltung.ALS_KACHELN.equals(mods.profilAnsicht());
		ansichtKnopf.setText(kacheln ? "LISTE" : "KACHELN");
		int b = VB, hoehe;
		List<ModVerwaltung.Profil> liste = mods.profileSortiert();
		if (kacheln) {
			hoehe = ProfilKarte.lege(l, profilListe, liste, 0, 0, b, () -> { });
		} else {
			for (int i = 0; i < liste.size(); i++) {
				ProfilEintrag k = new ProfilEintrag(liste.get(i));
				k.setBounds(0, i * 66, b, 60);
				profilListe.add(k);
			}
			hoehe = liste.size() * 66;
		}
		profilListe.setPreferredSize(new Dimension(b, Math.max(hoehe, 10)));
		profilListe.revalidate();
		profilListe.repaint();
		repaint();
	}

	/** Fragt Name und Minecraft-Version ab (eigenes Fenster mit Versions-Karten). {name, version} oder null. */
	private String[] frageProfil(String titel, String vorschlagName, String vorschlagVersion) {
		return VersionsWahl.frageProfil(l, titel, vorschlagName, vorschlagVersion);
	}

	private String frageName(String titel, String vorschlag) {
		String eingabe = Meldung.eingabe(l, Sprache.t("Name des Profils:"), Sprache.t(titel), vorschlag);
		String name = eingabe == null ? "" : eingabe.trim();
		return name.isEmpty() ? null : name;
	}

	/** Das geöffnete Profil. */
	private ModVerwaltung.Profil offen() {
		return mods.profil(mods.offenesProfil());
	}

	/** Fragt Name und Version ab, legt das Profil an und öffnet es. */
	void neuesProfil() {
		String[] a = frageProfil("Neues Profil", "Profil " + (mods.profile().size() + 1), Installer.MC_VERSION);
		if (a != null) {
			l.oeffneProfil(mods.neuesProfil(a[0], null, a[1]));
		}
	}

	private void profilKopieren() {
		ModVerwaltung.Profil p = offen();
		String[] a = frageProfil("Profil kopieren", p.name + " 2", p.version);
		if (a != null) {
			oeffneProfil(mods.neuesProfil(a[0], p.id, a[1]));
		}
	}

	/** Minecraft-Version eines bestehenden Profils ändern. */
	private void profilVersion() {
		ModVerwaltung.Profil p = offen();
		String neu = VersionsWahl.frageVersion(l, p.version);
		if (neu == null) return;
		if (neu.equals(p.version)) return;
		mods.setzeVersion(p.id, neu);
		sucheFuer = neu;
		entdecken.verwerfen();
		aktualisiere();
	}

	private void profilUmbenennen() {
		ModVerwaltung.Profil p = offen();
		String name = frageName("Profil umbenennen", p.name);
		if (name != null) {
			mods.benenneProfil(p.id, name);
			repaint();
		}
	}

	private void profilLoeschen() {
		ModVerwaltung.Profil p = offen();
		if (mods.profile().size() <= 1) {
			Meldung.zeige(l, Sprache.t("Das letzte Profil kann nicht gelöscht werden."), Sprache.t("Bambus Launcher"), Meldung.Art.WARNUNG);
			return;
		}
		if (Meldung.frage(l, Sprache.t("Profil „" + p.name + "“ löschen?"), Sprache.t("Profil löschen"),
				"LÖSCHEN", "ABBRECHEN", Meldung.Art.WARNUNG)) {
			mods.loescheProfil(p.id);
			zurListe();
		}
	}

	// ============================================================ Installiert

	/** Für Mods ohne gespeichertes Icon nachfragen (im Hintergrund) – klappt es nicht, beim nächsten Anzeigen wieder. */
	void fehlendeIconsSuchen() {
		List<String> neu = new ArrayList<>();
		for (String k : mods.ohneIcon()) {
			if (iconGefragt.add(k)) neu.add(k);
		}
		if (neu.isEmpty()) return;
		Thread t = new Thread(() -> {
			Map<String, String> gefunden = mods.sucheIcons(neu);
			SwingUtilities.invokeLater(() -> {
				iconGefragt.removeAll(neu);
				if (gefunden.isEmpty()) return;
				mods.merkeIcons(gefunden);
				baueProfile();
				l.start.aktualisiere();
			});
		}, "Mod-Icons suchen");
		t.setDaemon(true);
		t.start();
	}

	/** Profil aktivieren, Mods einrichten und prüfen – im Hintergrund, mit Autofix-Fenster. */
	private void modsPruefen() {
		if (!pruefKnopf.isEnabled()) return;
		mods.setzeAktivesProfil(mods.offenesProfil());
		pruefKnopf.setEnabled(false);
		pruefKnopf.setText(Sprache.t("PRÜFE …"));
		aktualisiere();
		Thread t = new Thread(() -> {
			try {
				java.nio.file.Files.createDirectories(l.installer.modsOrdner);
				Installer.Fortschritt f = (text, prozent) -> { };
				l.installer.letzteHinweise = mods.installiere(f, 0, 100);
				ModAutofix.ablauf(l, l.installer, mods, f, false);
			} catch (Exception ex) {
				SwingUtilities.invokeLater(() -> Meldung.zeige(l, Sprache.t("Prüfen fehlgeschlagen: " + ex.getMessage()), Sprache.t("Bambus Launcher"), Meldung.Art.WARNUNG));
			} finally {
				SwingUtilities.invokeLater(() -> {
					pruefKnopf.setEnabled(true);
					pruefKnopf.setText(Sprache.t("MODS PRÜFEN"));
					aktualisiere();
				});
			}
		}, "Mods prüfen");
		t.setDaemon(true);
		t.start();
	}

	private void dateiHinzufuegen() {
		nimmDateien(DateiWahl.mehrere(l, "Fabric-Mod (.jar) für Minecraft " + mods.versionOffen() + " auswählen", "jar"));
	}

	/** Kopiert Fabric-Mods in den Mods-Ordner; alles andere wird genannt und übergangen. */
	private void nimmDateien(List<File> dateien) {
		StringBuilder fehler = new StringBuilder();
		for (File f : dateien) {
			try {
				if (ModDatei.lies(f.toPath()) == null) throw new java.io.IOException(Sprache.t("keine Fabric-Mod"));
				mods.kopiereEigene(f.toPath());
			} catch (Exception ex) {
				fehler.append(fehler.length() > 0 ? "\n" : "").append(f.getName()).append(": ").append(ex.getMessage());
			}
		}
		aktualisiere();
		if (fehler.length() > 0) Meldung.zeige(l, fehler.toString(), Sprache.t("Nicht hinzugefügt"), Meldung.Art.WARNUNG);
	}

	void aktualisiere() {
		baueProfile();
		installiert.aktualisiere();
		boost.repaint();
		zeigeAnsicht(ansicht);
	}

	// ============================================================ Zeichnen

	@Override
	protected void paintComponent(Graphics graphics) {
		Graphics2D g = NeonUI.glatt(graphics);
		if (ansicht == ENTDECKEN) {
			zeichneEntdecken(g);
			g.dispose();
			return;
		}
		if (!profilOffen) {
			g.setFont(NeonUI.titel(30));
			NeonUI.leuchtText(g, "PROFILE", X, 62, NeonUI.TEXT, 1);
			g.setFont(NeonUI.normal(13));
			g.setColor(NeonUI.GRAU);
			g.drawString("Jedes Profil hat eigene Mods und eine eigene Minecraft-Version.", X, 84);
			g.setFont(NeonUI.mono(10));
			g.setColor(NeonUI.GRAU);
			g.drawString("SORTIEREN", X, 122);
			g.dispose();
			return;
		}
		ModVerwaltung.Profil p = offen();
		boolean aktiv = p.id.equals(mods.aktivesProfil());
		g.setFont(NeonUI.titel(30));
		String titel = NeonUI.passend(g, NeonUI.neu ? p.name : p.name.toUpperCase(java.util.Locale.ROOT), VB - 240);
		NeonUI.leuchtText(g, titel, X, 62, NeonUI.TEXT, 1);
		g.setFont(NeonUI.normal(13));
		g.setColor(aktiv ? NeonUI.NEON : NeonUI.GRAU);
		g.drawString(NeonUI.passend(g, aktiv ? "● Aktives Profil – wird beim nächsten SPIELEN eingerichtet."
				: "○ Nicht aktiv – mit AKTIVIEREN spielst du mit diesem Profil.", VB - 250), X, 84);
		versionsSchild(g, p, X + VB, 36);
		if (aktiv) {
			g.setFont(NeonUI.mono(11));
			int ax = X + VB - 5 * 92 - 4 * 8;
			g.setColor(NeonUI.alpha(NeonUI.NEON, 34));
			g.fillRoundRect(ax, 104, 92, 32, 12, 12);
			g.setColor(NeonUI.NEON);
			NeonUI.zentriert(g, "✓ AKTIV", ax, 104, 92, 32);
		}

		g.setFont(NeonUI.normal(12));
		g.setColor(NeonUI.GRAU);
		g.drawString(NeonUI.passend(g, "oder .jar hierher ziehen", 176), X + 480, 577);
		g.dispose();
	}

	/** Kopf der Seite „Mods hinzufügen“. */
	private void zeichneEntdecken(Graphics2D g) {
		ModVerwaltung.Profil p = offen();
		g.setFont(NeonUI.titel(30));
		NeonUI.leuchtText(g, "MODS HINZUFÜGEN", X, 62, NeonUI.TEXT, 1);
		g.setFont(NeonUI.normal(13));
		g.setColor(NeonUI.GRAU);
		g.drawString(kuerze(g, "Für „" + p.name + "“ · Fabric-Mods für Minecraft " + p.version + " · Klick zeigt Bilder und Beschreibung",
				VB - 250), X, 84);
		versionsSchild(g, p, X + VB, 36);
	}

	/** Schild mit der Minecraft-Version eines Profils. */
	private static void versionsSchild(Graphics2D g, ModVerwaltung.Profil p, int rechts, int y) {
		String text = "MINECRAFT " + p.version;
		Color farbe = p.mitBambus() ? NeonUI.NEON : NeonUI.CYAN;
		g.setFont(NeonUI.mono(12));
		int b = g.getFontMetrics().stringWidth(text) + 20, x = rechts - b;
		g.setColor(NeonUI.alpha(farbe, 30));
		g.fillRoundRect(x, y, b, 24, 12, 12);
		g.setColor(farbe);
		NeonUI.zentriert(g, text, x, y, b, 24);
		g.setFont(NeonUI.normal(11));
		g.setColor(NeonUI.GRAU);
		String unten = p.mitBambus() ? "mit Bambus Client" : "ohne Bambus Client";
		g.drawString(unten, x + b - g.getFontMetrics().stringWidth(unten), y + 42);
	}

	private static JPanel liste() {
		JPanel p = new JPanel(null);
		p.setOpaque(false);
		return p;
	}

	static JScrollPane scroll(javax.swing.JComponent inhalt, int x, int y, int b, int h) {
		JScrollPane sp = new JScrollPane(inhalt, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
		sp.setBounds(x, y, b, h);
		sp.setOpaque(false);
		sp.getViewport().setOpaque(false);
		sp.setBorder(BorderFactory.createEmptyBorder());
		sp.getVerticalScrollBar().setUnitIncrement(16);
		sp.getVerticalScrollBar().setPreferredSize(new Dimension(6, 0));
		sp.getVerticalScrollBar().setOpaque(false);
		sp.getVerticalScrollBar().setUI(new BasicScrollBarUI() {
			@Override protected void paintTrack(Graphics g, JComponent c, java.awt.Rectangle r) { }
			@Override protected void paintThumb(Graphics graphics, JComponent c, java.awt.Rectangle r) {
				Graphics2D g = NeonUI.glatt(graphics);
				g.setColor(NeonUI.neu ? new Color(255, 255, 255, isDragging ? 120 : 60) : NeonUI.alpha(NeonUI.NEON, 120));
				g.fillRoundRect(r.x, r.y, r.width, r.height, r.width, r.width);
				g.dispose();
			}
			@Override protected javax.swing.JButton createDecreaseButton(int o) { return leer(); }
			@Override protected javax.swing.JButton createIncreaseButton(int o) { return leer(); }
			private javax.swing.JButton leer() { javax.swing.JButton k = new javax.swing.JButton(); k.setPreferredSize(new Dimension(0, 0)); return k; }
		});
		SanftScroll.an(sp);
		return sp;
	}

	// ============================================================ Bauteile

	/**
	 * Ein Profil als Zeile: Bild der Minecraft-Version, Name, Mods, zuletzt benutzt (als Kachel: {@link ProfilKarte}).
	 * Klick öffnet das Profil; „AKTIVIEREN“ macht es zum Profil fürs Spielen.
	 */
	private final class ProfilEintrag extends JComponent {
		private final ModVerwaltung.Profil p;
		private final List<ModVerwaltung.ModBild> modListe;
		private boolean ueber, ueberKnopf, ueberSpielen;

		ProfilEintrag(ModVerwaltung.Profil p) {
			this.p = p;
			this.modListe = mods.modsVon(p.id);
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			setToolTipText("Öffnen und Mods einstellen");
			MouseAdapter maus = new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; ueberKnopf = false; ueberSpielen = false; repaint(); }
				@Override public void mouseMoved(MouseEvent e) {
					boolean k = knopf().contains(e.getPoint()), sp = spielenKnopf().contains(e.getPoint());
					if (k != ueberKnopf || sp != ueberSpielen) { ueberKnopf = k; ueberSpielen = sp; repaint(); }
				}
				@Override public void mouseClicked(MouseEvent e) {
					if (spielenKnopf().contains(e.getPoint())) {
						spielenMit(ProfilEintrag.this.p.id);
					} else if (!istAktiv() && knopf().contains(e.getPoint())) {
						mods.setzeAktivesProfil(ProfilEintrag.this.p.id);
						baueProfile();
					} else {
						oeffneProfil(ProfilEintrag.this.p.id);
					}
				}
			};
			addMouseListener(maus);
			addMouseMotionListener(maus);
		}

		private boolean istAktiv() {
			return p.id.equals(mods.aktivesProfil());
		}

		/** Bild der Minecraft-Version des Profils (Titelbild zum Release), mit feinem Rand. */
		private void versionsBild(Graphics2D g, int x, int y, int b, int h) {
			VersionsBild.zeichne(g, p.version, x, y, b, h, 10, this);
			g.setColor(new Color(255, 255, 255, 36));
			g.setStroke(new BasicStroke(1f));
			g.draw(new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, b - 1, h - 1, 10, 10));
		}

		/** Fläche des AKTIVIEREN-Knopfs bzw. des AKTIV-Abzeichens. */
		private java.awt.Rectangle knopf() {
			return new java.awt.Rectangle(getWidth() - 236, (getHeight() - 32) / 2, 108, 32);
		}

		/** Fläche des SPIELEN-Knopfs. */
		private java.awt.Rectangle spielenKnopf() {
			return new java.awt.Rectangle(getWidth() - 122, (getHeight() - 32) / 2, 108, 32);
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			boolean aktiv = istAktiv();
			RoundRectangle2D form = new RoundRectangle2D.Float(1, 1, b - 3, h - 3, 10, 10);
			g.setColor(ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
			g.fill(form);
			g.setColor(aktiv ? NeonUI.NEON : ueber ? new Color(255, 255, 255, 70) : NeonUI.LINIE);
			g.setStroke(new BasicStroke(1.2f));
			g.draw(form);
			java.awt.Rectangle k = knopf();

			versionsBild(g, 14, (h - 40) / 2, 64, 40);
			g.setFont(NeonUI.titel(15));
			g.setColor(NeonUI.TEXT);
			g.drawString(NeonUI.passend(g, p.name, b - 424), 90, 26);
			g.setFont(NeonUI.normal(11));
			g.setColor(NeonUI.GRAU);
			String info = kurzinfo(p, modListe.size());
			g.drawString(info, 90, 44);
			int ix = 90 + g.getFontMetrics().stringWidth(info) + 12;
			ProfilKarte.modIcons(g, l.icons, modListe, ix, 32, 16, b - 318 - ix);
			schild(g, p, b - 246, h / 2 - 9);
			// SPIELEN: aktiviert das Profil und startet Minecraft
			java.awt.Rectangle sp = spielenKnopf();
			RoundRectangle2D sf = new RoundRectangle2D.Float(sp.x, sp.y, sp.width, sp.height, 8, 8);
			if (NeonUI.neu) {
				NeonUI.spielFlaeche(g, new RoundRectangle2D.Float(sp.x, sp.y, sp.width, sp.height, 12, 12), ueberSpielen, false);
				g.setColor(Color.WHITE);
			} else if (ueberSpielen) {
				g.setPaint(new java.awt.GradientPaint(sp.x, 0, NeonUI.NEON, sp.x + sp.width, 0, NeonUI.CYAN));
				g.fill(sf);
				g.setColor(NeonUI.DUNKEL);
			} else {
				g.setColor(NeonUI.alpha(NeonUI.NEON, 28));
				g.fill(sf);
				g.setColor(NeonUI.alpha(NeonUI.NEON, 170));
				g.draw(sf);
				g.setColor(NeonUI.NEON);
			}
			g.setFont(NeonUI.mono(11));
			NeonUI.zentriert(g, "▶ SPIELEN", sp.x, sp.y, sp.width, sp.height);
			// Aktiv-Abzeichen oder AKTIVIEREN-Knopf
			g.setFont(NeonUI.mono(11));
			if (aktiv) {
				g.setColor(NeonUI.alpha(NeonUI.NEON, 34));
				g.fillRoundRect(k.x, k.y, k.width, k.height, 12, 12);
				g.setColor(NeonUI.NEON);
				NeonUI.zentriert(g, "✓ AKTIV", k.x, k.y, k.width, k.height);
			} else {
				g.setColor(new Color(255, 255, 255, ueberKnopf ? 34 : 14));
				g.fillRoundRect(k.x, k.y, k.width, k.height, 12, 12);
				g.setColor(ueberKnopf ? NeonUI.TEXT : NeonUI.LEISE);
				NeonUI.zentriert(g, "AKTIVIEREN", k.x, k.y, k.width, k.height);
			}
			g.dispose();
		}
	}

	/** Kleines Schild mit der Minecraft-Version, rechtsbündig ab x. */
	private static void schild(Graphics2D g, ModVerwaltung.Profil p, int x, int y) {
		Color farbe = p.mitBambus() ? NeonUI.NEON : NeonUI.CYAN;
		g.setFont(NeonUI.mono(10));
		int b = g.getFontMetrics().stringWidth(p.version) + 14;
		g.setColor(NeonUI.neu ? new Color(255, 255, 255, 18) : NeonUI.alpha(farbe, 28));
		g.fillRoundRect(x - b, y, b, 18, 9, 9);
		g.setColor(NeonUI.neu ? NeonUI.TEXT : farbe);
		NeonUI.zentriert(g, p.version, x - b, y, b, 18);
	}

	/** „12 Mods  ·  zuletzt vor 3 Std.“ */
	static String kurzinfo(ModVerwaltung.Profil p, int anzahl) {
		boolean en = Sprache.englisch();
		return anzahl + (anzahl == 1 ? " Mod" : " Mods") + "  ·  "
				+ (p.zuletzt > 0 ? (en ? "last used " : "zuletzt ") + vor(p.zuletzt) : en ? "not used yet" : "noch nicht benutzt");
	}

	static String anfangsbuchstabe(String name) {
		return name == null || name.trim().isEmpty() ? "?" : name.trim().substring(0, 1).toUpperCase(java.util.Locale.ROOT);
	}

	/** „vor 5 Min.“, „vor 3 Std.“, „vor 2 Tagen“ … */
	private static String vor(long zeit) {
		long s = Math.max(0, (System.currentTimeMillis() - zeit) / 1000);
		boolean en = Sprache.englisch();
		if (s < 60) return en ? "just now" : "gerade eben";
		if (s < 3600) return en ? (s / 60) + " min ago" : "vor " + (s / 60) + " Min.";
		if (s < 86400) return en ? (s / 3600) + " h ago" : "vor " + (s / 3600) + " Std.";
		long tage = s / 86400;
		if (tage == 1) return en ? "yesterday" : "gestern";
		return en ? tage + " days ago" : "vor " + tage + " Tagen";
	}

	/** FPS-Boost-Karte: schaltet alle Leistungs-Mods des Profils gemeinsam. */
	private final class BoostKarte extends JComponent {
		private boolean ueber;

		BoostKarte() {
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) {
					mods.setzeFpsBoost(!mods.fpsBoost());
					aktualisiere();
				}
			});
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			boolean an = mods.fpsBoost();
			int b = getWidth(), h = getHeight();
			RoundRectangle2D form = new RoundRectangle2D.Float(0.5f, 0.5f, b - 1, h - 1, 14, 14);
			g.setColor(ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
			g.fill(form);
			if (an && !NeonUI.neu) {
				double p = NeonUI.puls();
				NeonUI.leuchten(g, form, NeonUI.alpha(NeonUI.NEON, (int) (150 + 100 * p)), 3);
			} else {
				g.setColor(NeonUI.LINIE);
				g.draw(form);
			}
			g.setFont(NeonUI.titel(NeonUI.neu ? 17 : 20));
			NeonUI.leuchtText(g, "⚡ FPS-BOOST", 16, 28, an ? NeonUI.neu ? NeonUI.TEXT : NeonUI.NEON : NeonUI.GRAU, an ? 1 : 0);
			g.setFont(NeonUI.normal(12));
			g.setColor(NeonUI.GRAU);
			g.drawString(an ? "An · bis zu doppelte FPS, weniger Ruckler" : "Aus · Klicken für mehr FPS", 16, 44);
			int sb = 54, sh = 26, sx = b - sb - 20, sy = (h - sh) / 2;
			NeonUI.schalter(g, sx, sy, sb, sh, an, NeonUI.NEON);
			g.dispose();
		}
	}

	private static String kuerze(Graphics2D g, String s, int max) {
		if (s == null) return "";
		s = Sprache.t(s);   // erst übersetzen, dann kürzen
		if (g.getFontMetrics().stringWidth(s) <= max) return s;
		while (s.length() > 1 && g.getFontMetrics().stringWidth(s + "…") > max) s = s.substring(0, s.length() - 1);
		return s + "…";
	}
}
