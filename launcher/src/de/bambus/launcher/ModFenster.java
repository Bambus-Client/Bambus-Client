package de.bambus.launcher;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Alles über eine Mod: Bilder, Beschreibung, Autor und Downloads – dazu hinzufügen, entfernen und die Version
 * wählen. Ein Klick auf ein Bild zeigt es groß.
 */
final class ModFenster extends BambusFenster {

	private static final int B = 780, H = 620, TEXT_X = 124, INHALT_Y = 158, INHALT_B = B - 2 * RAND;
	private static final int BILD_B = 230, BILD_H = 130, LUECKE = 13;

	private final BambusLauncher l;
	private final ModVerwaltung mods;
	/** Schlüssel im Profil – null, solange unbekannt (eigene Datei, die Modrinth erst noch zuordnet). */
	private String slug;
	/** Selbst hinzugefügte Datei oder null. */
	private final Path datei;
	private String titel, kurz, iconAdresse, autor = "";
	private ModVerwaltung.Details details;
	private String status = "Wird geladen …";
	private final Map<String, BufferedImage> bilder = new HashMap<>();
	private final Inhalt inhalt = new Inhalt();
	private final JScrollPane rollen = SeiteMods.scroll(inhalt, RAND, INHALT_Y, INHALT_B + 14, H - INHALT_Y - 74);
	private final GrossBild gross = new GrossBild();
	private NeonUI.UmrissKnopf dazu, version;

	private ModFenster(BambusLauncher l, String slug, Path datei, String titel, String kurz, String iconAdresse, String autor) {
		super(l, Sprache.t("Mod"));
		this.l = l;
		this.mods = l.mods;
		this.slug = slug;
		this.datei = datei;
		this.titel = titel;
		this.kurz = kurz;
		this.iconAdresse = iconAdresse;
		this.autor = autor;
	}

	/** Zeigt eine Mod von Modrinth oder CurseForge, bis das Fenster geschlossen wird. */
	static void zeige(BambusLauncher l, ModVerwaltung.Projekt p) {
		new ModFenster(l, p.slug, null, p.titel, p.beschreibung, p.icon != null ? p.icon : l.mods.iconAdresse(p.slug), p.autor).starte();
	}

	/** Zeigt eine selbst hinzugefügte Datei; kennt Modrinth sie, kommen Bilder und Beschreibung von dort. */
	static void zeige(BambusLauncher l, Path datei, String titel, String kurz) {
		new ModFenster(l, null, datei, titel, kurz, null, "").starte();
	}

	private void starte() {
		gross.setBounds(rollen.getBounds());
		gross.setVisible(false);
		flaeche.add(gross);
		flaeche.add(rollen);
		int y = H - 58;
		if (datei == null) {
			dazu = knopf("", NeonUI.NEON, RAND, y, 170, this::wechsle);
			version = knopf("", NeonUI.GRAU, RAND + 180, y, 220, () -> ModVersionWahl.waehle(l, mods, slug, titel, this::knoepfe));
			version.setToolTipText(Sprache.t("Version wählen"));
			knoepfe();
		}
		knopf("SEITE ÖFFNEN", NeonUI.GRAU, B - RAND - 170, y, 170, this::seiteOeffnen).setToolTipText(Sprache.t("Seite der Mod im Browser öffnen"));
		imHintergrund(() -> {
			String s = slug != null ? slug : mods.projektZurDatei(datei);
			ModVerwaltung.Details d = s == null ? null : mods.details(s);
			SwingUtilities.invokeLater(() -> geladen(d));
		}, () -> geladen(null, "Beschreibung konnte nicht geladen werden. Internet prüfen."));
		oeffne(B, H);
	}

	private void geladen(ModVerwaltung.Details d) {
		geladen(d, d == null ? "Diese Datei ist bei Modrinth nicht bekannt – mehr Angaben gibt es nicht." : "");
	}

	private void geladen(ModVerwaltung.Details d, String meldung) {
		details = d;
		status = meldung;
		if (d != null) {
			titel = d.titel;
			kurz = d.kurz;
			if (!d.autor.isEmpty()) autor = d.autor;
			if (d.icon != null) iconAdresse = d.icon;
			for (int i = 0; i < Math.min(3, d.bilder.size()); i++) ladeBild(d.bilder.get(i)[0]);
		}
		inhalt.baue();
		flaeche.repaint();
	}

	private void wechsle() {
		if (mods.istDrin(slug)) {
			mods.nimmHeraus(slug);
		} else {
			mods.nimm(new ModVerwaltung.Projekt(slug, titel, kurz, 0, iconAdresse, autor));
		}
		knoepfe();
	}

	private void knoepfe() {
		boolean drin = mods.istDrin(slug);
		dazu.setText(drin ? "ENTFERNEN" : "+ HINZUFÜGEN");
		dazu.setzeFarbe(drin ? NeonUI.PINK : NeonUI.NEON);
		String[] fest = mods.festeVersion(slug);
		version.setText(Sprache.t("Version") + ": " + (fest == null ? Sprache.t("Automatisch") : ModListe.kurzeVersion(fest[1], mods.versionOffen())));
		version.setVisible(drin);
	}

	private void seiteOeffnen() {
		if (details == null || details.seite == null || !details.seite.startsWith("https://")) return;
		try {
			Desktop.getDesktop().browse(new URI(details.seite));
		} catch (Exception ohneBrowser) {
			Meldung.zeige(this, details.seite, Sprache.t("Seite der Mod"), Meldung.Art.INFO);
		}
	}

	private interface Arbeit { void tu() throws Exception; }

	private static void imHintergrund(Arbeit a, Runnable fehler) {
		Thread t = new Thread(() -> {
			try {
				a.tu();
			} catch (Exception e) {
				SwingUtilities.invokeLater(fehler);
			}
		}, "Mod-Details");
		t.setDaemon(true);
		t.start();
	}

	private void ladeBild(String adresse) {
		if (!adresse.startsWith("https://") || bilder.containsKey(adresse)) return;
		bilder.put(adresse, null);   // null = unterwegs oder nicht ladbar
		imHintergrund(() -> {
			BufferedImage b = ImageIO.read(new ByteArrayInputStream(Installer.lade(adresse)));
			SwingUtilities.invokeLater(() -> {
				bilder.put(adresse, b);
				flaeche.repaint();
			});
		}, () -> { });
	}

	@Override
	void bestaetigt() {
		if (gross.isVisible()) gross.weiter(1);
	}

	@Override
	void zeichne(Graphics2D g) {
		BufferedImage icon = datei != null && iconAdresse == null ? l.icons.ausDatei(datei) : l.icons.icon(iconAdresse);
		ModIcons.zeichne(g, icon, titel, RAND, 60, 76, NeonUI.CYAN);
		g.setFont(NeonUI.titel(24));
		g.setColor(NeonUI.TEXT);
		g.drawString(NeonUI.passend(g, titel, B - TEXT_X - RAND), TEXT_X, 82);
		g.setFont(NeonUI.normal(12));
		g.setColor(NeonUI.GRAU);
		g.drawString(NeonUI.passend(g, zahlen(), B - TEXT_X - RAND), TEXT_X, 104);
		g.setFont(NeonUI.normal(13));
		g.setColor(NeonUI.LEISE);
		g.drawString(NeonUI.passend(g, Sprache.t(kurz), B - TEXT_X - RAND), TEXT_X, 128);
	}

	/** „von jellysquid3  ·  269,8 Mio. Downloads  ·  aktualisiert am 08.12.2026“ */
	private String zahlen() {
		List<String> teile = new ArrayList<>();
		boolean en = Sprache.englisch();
		if (!autor.isEmpty()) teile.add((en ? "by " : "von ") + autor);
		if (details != null) {
			if (details.downloads > 0) teile.add(ModSuche.downloads(details.downloads) + " Downloads");
			if (!details.aktualisiert.isEmpty()) teile.add((en ? "updated " : "aktualisiert am ") + details.aktualisiert);
		} else if (datei != null) {
			teile.add(datei.getFileName().toString());
		}
		return String.join("  ·  ", teile);
	}

	/** Füllt die Fläche ganz aus (Überstehendes wird abgeschnitten) oder zeigt das ganze Bild eingepasst. */
	private static void bild(Graphics2D g, BufferedImage bild, Rectangle r, boolean fuellen, int ecke) {
		double sx = r.width / (double) bild.getWidth(), sy = r.height / (double) bild.getHeight();
		double s = fuellen ? Math.max(sx, sy) : Math.min(sx, sy);
		int b = (int) Math.round(bild.getWidth() * s), h = (int) Math.round(bild.getHeight() * s);
		Shape clip = g.getClip();
		int x = r.x + (r.width - b) / 2, y = r.y + (r.height - h) / 2;
		NeonUI.schneide(g, fuellen ? new RoundRectangle2D.Float(r.x, r.y, r.width, r.height, ecke, ecke)
				: new RoundRectangle2D.Float(x, y, b, h, ecke, ecke));
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(bild, x, y, b, h, null);
		g.setClip(clip);
	}

	// ================================================================ Bilder und Beschreibung

	/** Eine fertig umgebrochene Zeile der Beschreibung. */
	private static final class Zeile {
		final String text;
		final Font schrift;
		final Color farbe;
		final int x, y;
		final boolean punkt;

		Zeile(String text, Font schrift, Color farbe, int x, int y, boolean punkt) {
			this.text = text;
			this.schrift = schrift;
			this.farbe = farbe;
			this.x = x;
			this.y = y;
			this.punkt = punkt;
		}
	}

	private final class Inhalt extends JPanel {
		private final List<Zeile> zeilen = new ArrayList<>();

		Inhalt() {
			super(null);
			setOpaque(false);
			MouseAdapter maus = new MouseAdapter() {
				@Override public void mouseClicked(MouseEvent e) {
					int i = bildBei(e);
					if (i >= 0) gross.zeige(i);
				}
				@Override public void mouseMoved(MouseEvent e) {
					setCursor(Cursor.getPredefinedCursor(bildBei(e) >= 0 ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
				}
			};
			addMouseListener(maus);
			addMouseMotionListener(maus);
		}

		private int bildAnzahl() {
			return details == null ? 0 : Math.min(3, details.bilder.size());
		}

		private Rectangle bildFlaeche(int i) {
			return new Rectangle(i * (BILD_B + LUECKE), 0, BILD_B, BILD_H);
		}

		private int bildBei(MouseEvent e) {
			for (int i = 0; i < bildAnzahl(); i++) if (bildFlaeche(i).contains(e.getPoint())) return i;
			return -1;
		}

		/** Bricht die Beschreibung um und legt die Höhe fest. */
		void baue() {
			zeilen.clear();
			int y = bildAnzahl() > 0 ? BILD_H + 14 : 0;
			Graphics2D g = NeonUI.glatt(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics());
			for (ModText t : ModText.lies(details == null ? "" : details.text)) {
				boolean titel = t.art == ModText.Art.TITEL, punkt = t.art == ModText.Art.PUNKT;
				Font f = titel ? NeonUI.titel(16) : NeonUI.normal(13);
				String text = lesbar(t.text, f);
				if (text == null) f = new Font(Font.DIALOG, titel ? Font.BOLD : Font.PLAIN, titel ? 16 : 13);   // z. B. chinesisch
				int x = punkt ? 16 : 0, hoehe = titel ? 24 : 20;
				if (titel) y += 8;
				boolean erste = true;
				for (String z : umbrechen(g.getFontMetrics(f), text == null ? t.text : text, INHALT_B - x - 8)) {
					y += hoehe;
					zeilen.add(new Zeile(z, f, titel ? NeonUI.TEXT : NeonUI.LEISE, x, y - 5, punkt && erste));
					erste = false;
				}
				y += punkt ? 2 : 8;
			}
			g.dispose();
			setPreferredSize(new Dimension(INHALT_B, y + 10));
			revalidate();
			repaint();
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			if (!status.isEmpty()) {
				g.setFont(NeonUI.normal(13));
				g.setColor(NeonUI.GRAU);
				g.drawString(status, 0, 24);
			}
			for (int i = 0; i < bildAnzahl(); i++) {
				Rectangle r = bildFlaeche(i);
				NeonUI.karte(g, r.x, r.y, r.width, r.height);
				BufferedImage b = bilder.get(details.bilder.get(i)[0]);
				if (b != null) bild(g, b, r, true, 14);
			}
			int mehr = details == null ? 0 : details.bilder.size() - bildAnzahl();
			if (mehr > 0) {
				Rectangle r = bildFlaeche(2);
				g.setColor(new Color(0, 0, 0, 170));
				g.fillRoundRect(r.x + r.width - 52, r.y + r.height - 34, 44, 26, 12, 12);
				g.setColor(Color.WHITE);
				g.setFont(NeonUI.titel(13));
				NeonUI.zentriert(g, "+" + mehr, r.x + r.width - 52, r.y + r.height - 34, 44, 26);
			}
			Rectangle sichtbar = g.getClipBounds();
			for (Zeile z : zeilen) {
				if (z.y < sichtbar.y - 10 || z.y > sichtbar.y + sichtbar.height + 30) continue;
				if (z.punkt) {
					g.setColor(NeonUI.NEON);
					g.fillOval(3, z.y - 7, 5, 5);
				}
				g.setFont(z.schrift);
				g.setColor(z.farbe);
				g.drawString(z.text, z.x, z.y);
			}
			g.dispose();
		}
	}

	/** Zeichen weglassen, die die Schrift nicht kennt (Emojis). null = zu viele, dann braucht es eine andere Schrift. */
	private static String lesbar(String text, Font f) {
		StringBuilder s = new StringBuilder();
		int buchstaben = 0, fehlen = 0;
		for (int i = 0; i < text.length(); ) {
			int c = text.codePointAt(i);
			i += Character.charCount(c);
			if (Character.isLetter(c)) buchstaben++;
			if (f.canDisplay(c)) s.appendCodePoint(c);
			else if (Character.isLetter(c)) fehlen++;
		}
		return fehlen * 5 > buchstaben ? null : s.toString().trim();
	}

	private static List<String> umbrechen(FontMetrics fm, String text, int max) {
		List<String> zeilen = new ArrayList<>();
		StringBuilder z = new StringBuilder();
		for (String wort : text.split(" ")) {
			while (fm.stringWidth(wort) > max) {   // lange Adressen und Sprachen ohne Leerzeichen
				if (z.length() > 0) { zeilen.add(z.toString()); z.setLength(0); }
				int n = wort.length() - 1;
				while (n > 1 && fm.stringWidth(wort.substring(0, n)) > max) n--;
				zeilen.add(wort.substring(0, n));
				wort = wort.substring(n);
			}
			if (z.length() > 0 && fm.stringWidth(z + " " + wort) > max) { zeilen.add(z.toString()); z.setLength(0); }
			if (z.length() > 0) z.append(' ');
			z.append(wort);
		}
		if (z.length() > 0) zeilen.add(z.toString());
		return zeilen;
	}

	/** Ein Bild groß über der Beschreibung; Pfeile blättern, ein Klick daneben schließt. */
	private final class GrossBild extends JComponent {
		private int nr;

		GrossBild() {
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseClicked(MouseEvent e) {
					if (details.bilder.size() > 1 && e.getX() < 60) weiter(-1);
					else if (details.bilder.size() > 1 && e.getX() > getWidth() - 60) weiter(1);
					else schliesse(false);
				}
			});
		}

		void zeige(int i) {
			nr = i;
			ladeBild(details.bilder.get(nr)[1]);
			schliesse(true);
		}

		void weiter(int um) {
			zeige(Math.floorMod(nr + um, details.bilder.size()));
		}

		private void schliesse(boolean offen) {
			setVisible(offen);
			rollen.setVisible(!offen);
			flaeche.repaint();
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			String[] adressen = details.bilder.get(nr);
			BufferedImage b = bilder.get(adressen[1]) != null ? bilder.get(adressen[1]) : bilder.get(adressen[0]);
			if (b != null) {
				bild(g, b, new Rectangle(56, 0, getWidth() - 112, getHeight() - 26), false, 14);
			}
			if (details.bilder.size() > 1) {
				int y = getHeight() / 2 - 24;
				NeonUI.icon(g, "rechts", getWidth() - 38, y, 26, NeonUI.TEXT);
				Graphics2D gespiegelt = (Graphics2D) g.create();
				gespiegelt.translate(38, 0);
				gespiegelt.scale(-1, 1);
				NeonUI.icon(gespiegelt, "rechts", 0, y, 26, NeonUI.TEXT);
				gespiegelt.dispose();
				g.setFont(NeonUI.normal(12));
				g.setColor(NeonUI.GRAU);
				NeonUI.zentriert(g, (nr + 1) + " / " + details.bilder.size(), 0, getHeight() - 22, getWidth(), 20);
			}
			g.dispose();
		}
	}
}
