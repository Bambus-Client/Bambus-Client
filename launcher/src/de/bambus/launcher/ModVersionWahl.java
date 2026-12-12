package de.bambus.launcher;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.List;

import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * Version einer Mod wählen: „Automatisch“ (immer die neueste passende) oder eine bestimmte Version –
 * z. B. eine ältere, wenn die neueste mit einer anderen Mod nicht läuft. Gilt für das geöffnete Profil.
 */
final class ModVersionWahl extends JDialog {

	private static final int B = 660, H = 580, ZEILE = 50;

	private final ModVerwaltung mods;
	private final String slug, titel, mc;
	private final String[] fest;
	private final JPanel liste = new JPanel(null);
	private final NeonUI.UmrissKnopf alleKnopf;
	private boolean alle;
	private String status = "Versionen werden geladen …";
	private int lauf;
	private boolean ok;
	private ModVerwaltung.ModVersion gewaehlt;   // null + ok = automatisch

	private ModVersionWahl(BambusLauncher l, ModVerwaltung mods, String slug, String titel) {
		super(l, Sprache.t("Version wählen"), true);
		this.mods = mods;
		this.slug = slug;
		this.titel = titel;
		this.mc = mods.versionOffen();
		this.fest = mods.festeVersion(slug);
		setUndecorated(true);
		setSize(B, H);
		setLocationRelativeTo(l);
		JPanel p = new JPanel(null) {
			@Override protected void paintComponent(Graphics gr) { zeichne(NeonUI.glatt(gr)); }
		};
		setContentPane(p);

		NeonUI.UmrissKnopf zu = new NeonUI.UmrissKnopf("✕", NeonUI.GRAU);
		zu.setBounds(B - 54, 16, 38, 32);
		zu.addActionListener(e -> dispose());
		p.add(zu);
		alleKnopf = new NeonUI.UmrissKnopf("ALLE MINECRAFT-VERSIONEN", NeonUI.GRAU);
		alleKnopf.setBounds(B - 40 - 230, 100, 230, 30);
		alleKnopf.setToolTipText(Sprache.t("Auch Versionen für andere Minecraft-Versionen zeigen"));
		alleKnopf.addActionListener(e -> {
			alle = !alle;
			alleKnopf.setzeFarbe(alle ? NeonUI.CYAN : NeonUI.GRAU);
			lade();
		});
		p.add(alleKnopf);

		liste.setOpaque(false);
		p.add(SeiteMods.scroll(liste, 40, 146, B - 80, H - 146 - 40));
		getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
		lade();
	}

	/**
	 * Öffnet die Auswahl und speichert die Wahl im geöffneten Profil. danach läuft nur, wenn sich etwas geändert hat.
	 */
	static void waehle(BambusLauncher l, ModVerwaltung mods, String slug, String titel, Runnable danach) {
		ModVersionWahl w = new ModVersionWahl(l, mods, slug, titel);
		w.setVisible(true);
		if (!w.ok) return;
		if (w.gewaehlt == null) {
			mods.setzeFesteVersion(slug, null, null);
		} else {
			mods.setzeFesteVersion(slug, w.gewaehlt.id, w.gewaehlt.nummer);
		}
		danach.run();
	}

	private void lade() {
		final int nr = ++lauf;
		final boolean alleMc = alle;
		status = "Versionen werden geladen …";
		zeige(null);
		Thread t = new Thread(() -> {
			try {
				List<ModVerwaltung.ModVersion> v = mods.versionen(slug, alleMc);
				SwingUtilities.invokeLater(() -> {
					if (nr != lauf) return;
					status = v.isEmpty() ? (alleMc ? "Keine Fabric-Versionen gefunden." : "Keine Version für Minecraft " + mc
							+ " – „ALLE MINECRAFT-VERSIONEN“ zeigt die übrigen.") : "";
					zeige(v);
				});
			} catch (Exception e) {
				SwingUtilities.invokeLater(() -> {
					if (nr != lauf) return;
					status = "Versionen konnten nicht geladen werden: " + e.getMessage();
					zeige(null);
				});
			}
		}, "Mod-Versionen laden");
		t.setDaemon(true);
		t.start();
	}

	private void zeige(List<ModVerwaltung.ModVersion> versionen) {
		liste.removeAll();
		int y = 0, b = B - 90;
		Zeile auto = new Zeile(null);
		auto.setBounds(0, y, b, ZEILE - 6);
		liste.add(auto);
		y += ZEILE;
		if (versionen != null) {
			for (ModVerwaltung.ModVersion v : versionen) {
				Zeile z = new Zeile(v);
				z.setBounds(0, y, b, ZEILE - 6);
				liste.add(z);
				y += ZEILE;
			}
		}
		liste.setPreferredSize(new Dimension(b, y + 40));
		liste.revalidate();
		liste.repaint();
		repaint();
	}

	private void zeichne(Graphics2D g) {
		g.setColor(NeonUI.HG);
		g.fillRect(0, 0, B, H);
		NeonUI.gitter(g, 0, 0, B, H, 24, NeonUI.alpha(NeonUI.NEON, 8));
		NeonUI.leuchten(g, new RoundRectangle2D.Float(1, 1, B - 3, H - 3, 18, 18), NeonUI.CYAN, 2);
		g.setFont(NeonUI.mono(12));
		g.setColor(NeonUI.CYAN);
		g.drawString("● " + Sprache.t("VERSION WÄHLEN"), 40, 44);
		g.setFont(NeonUI.passendeSchrift(g, NeonUI.titel(26), titel, B - 140));
		NeonUI.leuchtText(g, titel, 40, 80, NeonUI.TEXT, 1);
		g.setFont(NeonUI.normal(12));
		g.setColor(NeonUI.GRAU);
		g.drawString(Sprache.t("Profil spielt Minecraft " + mc), 40, 120);
		if (!status.isEmpty()) {
			g.setFont(NeonUI.normal(13));
			g.setColor(status.startsWith("Versionen werden") ? NeonUI.GRAU : NeonUI.PINK);
			g.drawString(NeonUI.passend(g, Sprache.t(status), B - 80), 40, 146 + ZEILE + 24);
		}
		g.dispose();
	}

	/** Eine Zeile: „Automatisch“ (v = null) oder eine Version mit Art, Datum und Minecraft-Versionen. */
	private final class Zeile extends JComponent {
		private final ModVerwaltung.ModVersion v;
		private boolean ueber;

		Zeile(ModVerwaltung.ModVersion v) {
			this.v = v;
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { ueber = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { ueber = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) {
					gewaehlt = Zeile.this.v;
					ok = true;
					dispose();
				}
			});
		}

		private boolean aktiv() {
			return v == null ? fest == null : fest != null && fest[0].equals(v.id);
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g = NeonUI.glatt(graphics);
			int b = getWidth(), h = getHeight();
			boolean aktiv = aktiv();
			boolean passt = v == null || v.minecraft.isEmpty() || v.minecraft.contains(mc);
			Color farbe = v == null ? NeonUI.NEON : "release".equals(v.typ) ? NeonUI.NEON : "beta".equals(v.typ) ? NeonUI.CYAN : NeonUI.PINK;
			RoundRectangle2D form = new RoundRectangle2D.Float(0.5f, 0.5f, b - 2, h - 2, 10, 10);
			g.setColor(ueber ? NeonUI.KARTE_HOVER : NeonUI.KARTE);
			g.fill(form);
			g.setStroke(new BasicStroke(aktiv ? 1.6f : 1f));
			g.setColor(aktiv ? NeonUI.NEON : ueber ? NeonUI.alpha(farbe, 120) : NeonUI.LINIE);
			g.draw(form);
			if (aktiv) {
				g.setFont(NeonUI.titel(14));
				g.setColor(NeonUI.NEON);
				g.drawString("✓", b - 28, h / 2 + 5);
			}
			if (v == null) {
				g.setFont(NeonUI.titel(14));
				g.setColor(NeonUI.TEXT);
				g.drawString(Sprache.t("Automatisch"), 16, 19);
				g.setFont(NeonUI.normal(12));
				g.setColor(NeonUI.GRAU);
				g.drawString(Sprache.t("Immer die neueste Version für Minecraft " + mc + " (empfohlen)"), 16, 36);
				g.dispose();
				return;
			}
			g.setFont(NeonUI.titel(14));
			g.setColor(passt ? NeonUI.TEXT : new Color(0x9AA8BC));
			g.drawString(NeonUI.passend(g, v.nummer, b - 230), 16, 19);
			// Art als Schild, dazu Datum
			g.setFont(NeonUI.mono(9));
			String art = Sprache.t("release".equals(v.typ) ? "STABIL" : "beta".equals(v.typ) ? "BETA" : "ALPHA");
			int ab = g.getFontMetrics().stringWidth(art) + 10;
			g.setColor(NeonUI.alpha(farbe, 40));
			g.fillRoundRect(16, 26, ab, 14, 7, 7);
			g.setColor(farbe);
			g.drawString(art, 21, 36);
			g.setFont(NeonUI.normal(12));
			g.setColor(NeonUI.GRAU);
			g.drawString(v.datum, 16 + ab + 8, 37);
			// Minecraft-Versionen rechts
			String mcText = v.minecraft.isEmpty() ? "" : passt ? "Minecraft " + mc : "für " + kurz(v.minecraft);
			g.setFont(NeonUI.normal(12));
			g.setColor(passt ? NeonUI.GRAU : NeonUI.PINK);
			String t = NeonUI.passend(g, Sprache.t(mcText), 170);
			g.drawString(t, b - 40 - g.getFontMetrics().stringWidth(t), h / 2 + 5);
			g.dispose();
		}
	}

	/** „1.21.4, 1.21.5, 1.21.6“ → „1.21.4 – 1.21.6“. */
	private static String kurz(List<String> mcs) {
		if (mcs.size() == 1) return mcs.get(0);
		return mcs.get(0) + " – " + mcs.get(mcs.size() - 1);
	}
}
