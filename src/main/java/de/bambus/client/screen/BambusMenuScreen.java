package de.bambus.client.screen;

import de.bambus.client.Sprache;

import com.mojang.blaze3d.platform.InputConstants;
import de.bambus.client.Anzeigen;
import de.bambus.client.DiscordStatus;
import de.bambus.client.Profile;
import de.bambus.client.Statistik;
import de.bambus.client.Einstellbar;
import de.bambus.client.Einstellung;
import de.bambus.client.Texturen;
import de.bambus.client.Visuals;
import de.bambus.client.turbo.MobTurbo;
import de.bambus.client.turbo.Turbo;
import de.bambus.client.BambusClient;
import de.bambus.client.BambusConfig;
import de.bambus.client.Fadenkreuz;
import de.bambus.client.Farben;
import de.bambus.client.MinecraftDateien;
import de.bambus.client.hud.HudModul;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.Player;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Das Bambus-Menü im Neon-Look (Rechts-Shift).
 * Tabs: Module · Freunde · Mehr – mit der TAB-Taste wechseln; Shop und Mods öffnen ihr eigenes Fenster.
 * Alles zum Ein- und Ausschalten ist eine Karte unter MODULE, Einstellungen jeder Karte über ⋮ oder Rechtsklick.
 * Kosmetik gibt es im Shop (ShopScreen) und in der Garderobe (GarderobeScreen).
 */
public class BambusMenuScreen extends Screen {

	/** Bereiche des Menüs – links in der Seitenleiste. */
	private enum Tab {
		MODULE("Module", "HUD, PvP & Extras", "alle"),
		SHOP("Shop", "Alle Kosmetik", "kosmetik"),
		FREUNDE("Freunde", "Liste & Online", "person"),
		MODS("Mods", "Modrinth & Neustart", "mods"),
		MEHR("Mehr", "Design & Extras", "mehr");

		final String titel;
		final String untertitel;
		final String symbol;

		Tab(String titel, String untertitel, String symbol) {
			this.titel = titel;
			this.untertitel = untertitel;
			this.symbol = symbol;
		}

		/** Hat dieser Bereich einen eigenen Bildschirm? */
		boolean eigenesFenster() {
			return this == SHOP || this == MODS;
		}
	}

	/** Eine Schalter-Karte; fav = Modul-Id (Stern), einstellungen = öffnet das ⋮-Fenster (oder null). */
	private record Karte(String name, String text, BooleanSupplier an, Runnable umschalten, int akzent, String fav,
						 Runnable einstellungen) {
		Karte(String name, String text, BooleanSupplier an, Runnable umschalten, int akzent) {
			this(name, text, an, umschalten, akzent, null, null);
		}
	}

	private static final String[] KATEGORIEN = {"ALLE", "PVP", "HUD", "INFO", "EXTRAS", "★"};
	private static String kategorie = "ALLE";
	private EditBox suchFeld;
	private EditBox freundFeld;
	private String entfernenFrage;   // Freund, dessen ✕ einmal geklickt wurde (zweiter Klick entfernt)
	private String meldung = "";
	private long meldungZeit;
	private final long offenSeit = System.currentTimeMillis();
	private long tabSeit = 0;        // für den weichen Inhaltswechsel
	private long schliessSeit = 0;   // für die Schließ-Animation

	/** Klickfläche; rechts = Aktion für Rechtsklick (z. B. Einstellungen einer Modul-Karte) oder null. */
	private record Bereich(int x, int y, int b, int h, Runnable aktion, boolean imInhalt, Runnable rechts) {}

	private static final Map<String, String> MODUL_TEXT = Map.of(
			"fps", "Bilder pro Sekunde",
			"tasten", "W A S D, Maus und Leertaste",
			"server", "Adresse des Servers",
			"ping", "Ping mit Signalbalken",
			"ruestung", "Rüstung mit Haltbarkeit",
			"effekte", "Aktive Tränke mit Restzeit"
	);

	private static Tab letzterTab = Tab.MODULE;

	private final Screen eltern;
	private final List<Bereich> bereiche = new ArrayList<>();

	private Tab tab = letzterTab;
	/** Modul, dessen Einstellungsfenster (⋮ / Rechtsklick) gerade offen ist – oder null. */
	private Einstellbar einstellungsZiel;
	private int einstellungsScroll;
	private int[] einstellungsListe = new int[4];   // Bereich der Schalterliste {x, y, b, h} fürs Mausrad
	private int scroll = 0;
	private int inhaltHoehe = 0;

	// Layout (wird in render berechnet)
	private int px, py, pb, ph;
	private int leiste;   // Breite der Seitenleiste
	private int ix, iy, ib, ih;

	public BambusMenuScreen(Screen eltern) {
		super(Component.literal(Sprache.t("Bambus Client")));
		this.eltern = eltern;
	}

	@Override
	protected void init() {
		if (neu() && minecraft.level == null) WaldPanorama.vorladen(cfg().menueHintergrund);
		suchFeld = new EditBox(font, 0, 0, 120, 14, Component.literal(Sprache.t("Suche")));
		suchFeld.setHint(Component.literal(Sprache.t("Suchen …")));
		suchFeld.setMaxLength(32);
		suchFeld.setResponder(t -> scroll = 0);
		addRenderableWidget(suchFeld);
		freundFeld = new EditBox(font, 0, 0, 120, 14, Component.literal(Sprache.t("Freund")));
		freundFeld.setHint(Component.literal(Sprache.t("Spielername …")));
		freundFeld.setMaxLength(16);
		freundFeld.setVisible(false);
		addRenderableWidget(freundFeld);
	}

	private void melde(String text) {
		meldung = text;
		meldungZeit = System.currentTimeMillis();
		de.bambus.client.Hinweise.zeige("mehr", "Bambus", text, Farben.NEON_CYAN);
	}

	private static BambusConfig cfg() {
		return BambusClient.config;
	}

	private void speichern() {
		cfg().speichern();
	}

	private void oeffneEinstellungen(Einstellbar ziel) {
		einstellungsZiel = ziel;
		einstellungsScroll = 0;
	}

	/**
	 * Textur-Einstellungen in einer Welt: Menü und Abdunkeln verschwinden, das Fenster rückt an den Rand –
	 * so siehst du jede Änderung sofort an deiner echten Hand im Spiel.
	 */
	private boolean liveAnsicht() {
		return einstellungsZiel == Texturen.MODUL && minecraft.level != null && minecraft.player != null;
	}

	private void wechsle(Tab neu) {
		if (neu == Tab.MODS) {   // eigener Bildschirm mit mehr Platz für Suche und Liste
			minecraft.setScreen(new ModBrowserScreen(this));
			return;
		}
		if (neu == Tab.SHOP) {
			minecraft.setScreen(new ShopScreen(this));
			return;
		}
		einstellungsZiel = null;
		if (tab != neu) {
			tab = neu;
			letzterTab = neu;
			scroll = 0;
			tabSeit = System.currentTimeMillis();
		}
	}

	// =================================================================== Zeichnen

	@Override
	public void renderBackground(GuiGraphics g, int mausX, int mausY, float delta) {
		if (liveAnsicht()) {
			return;   // freie Sicht aufs Spiel
		}
		MenüStil.anwenden();
		if (neu()) {   // neues Design: Spiel weichgezeichnet, im Hauptmenü der gewählte Menü-Hintergrund
			if (minecraft.level != null) {
				super.renderBackground(g, mausX, mausY, delta);
				g.fill(0, 0, width, height, 0x59000000);
			} else {
				float t = (System.currentTimeMillis() - offenSeit) / 1000f;
				if (!MenüHintergrund.zeichne(g, font, cfg().menueHintergrund, width, height, t)) {
					g.fillGradient(0, 0, width, height, 0xFF0B1A10, 0xFF050A08);
				}
				g.fill(0, 0, width, height, 0x80000000);
			}
			return;
		}
		g.fill(0, 0, width, height, MenüStil.bambus() ? 0xC0020407 : Farben.HINTERGRUND);
		Neon.gitter(g, 0, 0, width, height, 24, Farben.alpha(Farben.NEON, 7));
	}

	/** Neues Design (wie Hauptmenü, Pause-Menü und HUD-Editor) oder das klassische. */
	private static boolean neu() {
		return cfg().neuesDesign;
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		bereiche.clear();
		MenüStil.anwenden();
		if (liveAnsicht()) {
			suchFeld.setVisible(false);
			freundFeld.setVisible(false);
			liveFenster(g, mx, my, einstellungsZiel);
			return;
		}
		int mausX = mx, mausY = my;
		if (einstellungsZiel != null) {   // darunter liegt alles still, solange das Einstellungsfenster offen ist
			mx = -1;
			my = -1;
		}

		pb = Math.min(width - 20, 540);
		ph = Math.min(height - 20, 310);
		px = (width - pb) / 2;
		py = (height - ph) / 2;
		float sichtbar = 1f;
		if (cfg().menueAnimation) {
			float k = Math.min(1f, (System.currentTimeMillis() - offenSeit) / Anim.OEFFNEN_MS);
			py += (int) ((1 - Anim.aus(k)) * 14);   // weich von unten einschweben
			sichtbar = Anim.aus(k);
			if (schliessSeit > 0) {
				float z = (System.currentTimeMillis() - schliessSeit) / Anim.SCHLIESSEN_MS;
				if (z >= 1f) {
					speichern();
					minecraft.setScreen(eltern);
					return;
				}
				py += (int) (Anim.aus(z) * 10);
				sichtbar = Math.min(sichtbar, 1 - Anim.aus(z));
			}
		}
		leiste = pb < 460 ? 92 : 112;
		ix = px + leiste + 10;
		iy = py + 34;
		ib = pb - leiste - 20;
		ih = ph - 34 - 32;
		boolean suchleiste = tab == Tab.MODULE;
		suchFeld.setVisible(suchleiste);
		if (tab != Tab.FREUNDE) {
			freundFeld.setVisible(false);
		}
		if (suchleiste) {
			iy += 22;
			ih -= 22;
		}

		// Grundfläche je nach Menü-Stil
		if (neu()) {                      // neues Design: gerundete Glasfläche mit weichem Schatten
			Ui.schatten(g, px, py + 4, pb, ph, Ui.radius(), 16, 0x99000000);
			Ui.rund(g, px, py, pb, ph, Ui.radius(), panelNeu());
			Ui.rundRand(g, px, py, pb, ph, Ui.radius(), 1, Ui.rand(0.3f));
		} else if (MenüStil.clean()) {          // weich gerundet, feiner heller Rand
			Neon.flaeche(g, px, py, pb, ph, Farben.PANEL);
			Neon.rahmen(g, px, py, pb, ph, 0x2EFFFFFF);
		} else if (MenüStil.kompakt()) { // kantig, Akzentleiste oben
			g.fill(px, py, px + pb, py + ph, Farben.PANEL);
			g.renderOutline(px, py, pb, ph, Farben.LINIE);
			g.fill(px, py, px + pb, py + 2, Farben.NEON);
		} else {                          // Bambus: ruhiger Neon-Rahmen, Ecken als Schmuck
			g.fill(px, py, px + pb, py + ph, Farben.PANEL);
			g.renderOutline(px - 1, py - 1, pb + 2, ph + 2, Farben.alpha(Farben.NEON, 28));
			g.renderOutline(px, py, pb, ph, Farben.alpha(Farben.NEON, 110));
			Neon.ecken(g, px - 5, py - 5, pb + 10, ph + 10, 12, Farben.alpha(Farben.NEON_CYAN, 170));
		}

		seitenleiste(g, mx, my);
		kopfzeile(g, mx, my);
		if (suchleiste) {
			suchleiste(g, mx, my);
		}

		// Inhalt (scrollbar)
		g.enableScissor(ix, iy, ix + ib, iy + ih);
		float wechsel = cfg().menueAnimation ? Anim.aus(Math.min(1f, (System.currentTimeMillis() - tabSeit) / Anim.WECHSEL_MS)) : 1f;
		int y0 = iy - scroll + (int) ((1 - wechsel) * 10);
		inhaltHoehe = switch (tab) {
			case MODULE -> karten(g, mx, my, moduleKarten(), ix, y0, ib);
			case FREUNDE -> freunde(g, mx, my, ix, y0, ib);
			case SHOP, MODS -> 0;   // eigene Bildschirme
			case MEHR -> mehr(g, mx, my, ix, y0, ib);
		};
		if (wechsel < 1f) {
			g.fill(ix, iy, ix + ib, iy + ih, Farben.alpha(neu() ? panelNeu() : Farben.PANEL, (int) ((1 - wechsel) * 230)));
		}
		g.disableScissor();

		int maxScroll = Math.max(0, inhaltHoehe - ih);
		scroll = Math.max(0, Math.min(scroll, maxScroll));
		if (maxScroll > 0) {
			int balkenH = Math.max(12, ih * ih / inhaltHoehe);
			int balkenY = iy + (ih - balkenH) * scroll / maxScroll;
			if (neu()) {
				Ui.rund(g, px + pb - 6, iy, 3, ih, 1.5f, 0x12FFFFFF);
				Ui.rund(g, px + pb - 6, balkenY, 3, balkenH, 1.5f, Farben.alpha(Ui.akzent(), 190));
			} else {
				g.fill(px + pb - 5, iy, px + pb - 3, iy + ih, Farben.LINIE);
				g.fill(px + pb - 5, balkenY, px + pb - 3, balkenY + balkenH, Farben.NEON);
			}
		}

		fuss(g, mx, my);
		super.render(g, mx, my, delta);
		if (einstellungsZiel != null) {
			bereiche.clear();   // nur das Fenster ist klickbar
			einstellungsFenster(g, mausX, mausY, einstellungsZiel);
		}
		if (sichtbar < 1f && !neu()) {   // ein- und ausblenden (neues Design: nur das Einschweben)
			g.fill(px - 6, py - 6, px + pb + 6, py + ph + 6, Farben.alpha(0xFF020407, (int) ((1 - sichtbar) * 255)));
		}
	}

	/** Kopf rechts: Titel der Seite und Schließen. */
	private void kopfzeile(GuiGraphics g, int mx, int my) {
		if (neu()) {
			kopfzeileNeu(g, mx, my);
			return;
		}
		int x = px + leiste + 10;
		g.drawString(font, Sprache.t(tab.titel), x, py + 11, Farben.WEISS, false);
		Neon.text(g, font, tab.untertitel, x + font.width(Sprache.t(tab.titel)) + 6, py + 12, 0.75f, Farben.GRAU, false);

		int sx = px + pb - 20;
		int sy = py + 8;
		boolean hover = Neon.ueber(mx, my, sx, sy, 12, 12);
		g.drawString(font, Sprache.t("✕"), sx + 2, sy + 2, hover ? Farben.ROT : Farben.GRAU, false);
		klick(sx, sy, 12, 12, this::onClose, false);

		g.fill(x, py + 28, px + pb - 8, py + 29, Farben.LINIE);
	}


	/** Schlanke Seitenleiste links: Logo, die Bereiche mit gleitender Markierung, unten Tab-Hinweis und Version. */
	private void seitenleiste(GuiGraphics g, int mx, int my) {
		if (neu()) {
			seitenleisteNeu(g, mx, my);
			return;
		}
		int x = px, b = leiste;
		boolean weich = cfg().menueAnimation;
		if (MenüStil.clean()) {
			Neon.flaeche(g, x, py, b, ph, 0x0AFFFFFF);
			g.fill(x + b - 1, py + 8, x + b, py + ph - 8, Farben.LINIE);
		} else if (MenüStil.kompakt()) {
			g.fill(x, py + 2, x + b, py + ph, 0x66000000);
			g.fill(x + b - 1, py + 2, x + b, py + ph, Farben.LINIE);
		} else {
			g.fill(x, py, x + b, py + ph, 0x50000000);
			g.fill(x + b - 1, py + 6, x + b, py + ph - 6, Farben.alpha(Farben.NEON, 70));
		}

		Neon.logo(g, x + 10, py + 10, 16);
		Neon.leuchtText(g, font, "BAMBUS", x + 28, py + 10, 1f, Farben.NEON);
		Neon.text(g, font, "CLIENT", x + 28, py + 21, 0.6f, Farben.NEON_CYAN, false);
		g.fill(x + 8, py + 33, x + b - 8, py + 34, Farben.LINIE);

		Tab[] alle = Tab.values();
		int y0 = py + 40, eh = 28, abstand = 2;
		float ziel = tab.ordinal() * (eh + abstand);
		int markY = y0 + (weich ? Math.round(Anim.zu("menue-markierung", ziel, Anim.GLEITEN)) : (int) ziel);
		if (MenüStil.clean()) {           // ruhige helle Fläche statt Leiste
			Neon.flaeche(g, x + 4, markY, b - 9, eh, 0x1AFFFFFF);
		} else if (MenüStil.kompakt()) {
			g.fill(x + 4, markY, x + b - 5, markY + eh, Farben.alpha(Farben.NEON, 34));
			g.fill(x + 4, markY, x + 7, markY + eh, Farben.NEON);
		} else {
			g.fill(x + 4, markY, x + b - 5, markY + eh, Farben.alpha(Farben.NEON, 26));
			g.fill(x + 4, markY, x + 6, markY + eh, Farben.NEON);
		}

		for (int i = 0; i < alle.length; i++) {
			Tab t = alle[i];
			int y = y0 + i * (eh + abstand);
			boolean aktiv = t == tab;
			boolean hover = Neon.ueber(mx, my, x + 4, y, b - 9, eh);
			float h = weich ? Anim.zu("menue-hover:" + t, hover ? 1f : 0f, Anim.HOVER) : (hover ? 1f : 0f);
			if (!aktiv && h > 0.01f) {
				g.fill(x + 4, y, x + b - 5, y + eh, Farben.alpha(Farben.KARTE_HOVER, (int) (255 * h)));
			}
			int farbe = aktiv ? Farben.NEON : Anim.mische(Farben.GRAU, Farben.WEISS, h);
			Symbole.zeichne(g, t.symbol, x + 12, y + 6, 1, farbe);
			g.drawString(font, Sprache.t(t.titel), x + 26, y + 5, aktiv ? Farben.WEISS : 0xFFC8D2DE, false);
			String unter = font.plainSubstrByWidth(Sprache.t(t.untertitel), (int) ((b - 32) / 0.6f));
			Neon.text(g, font, unter, x + 26, y + 16, 0.6f, aktiv ? Farben.NEON : Farben.GRAU, false);
			klick(x + 4, y, b - 9, eh, () -> wechsle(t), false);
		}

		if (y0 + alle.length * (eh + abstand) > py + ph - 28) return;   // kleines Fenster: kein Platz für den Fuß
		Neon.text(g, font, "[TAB] wechseln", x + 10, py + ph - 26, 0.6f, Farben.GRAU, false);
		Neon.text(g, font, "v" + BambusClient.VERSION + " · " + BambusClient.MINECRAFT, x + 10, py + ph - 16, 0.6f, 0xFF4A5A6E, false);
	}

	/** Fuß rechts unter dem Inhalt: HUD BEARBEITEN und FERTIG. */
	private void fuss(GuiGraphics g, int mx, int my) {
		if (neu()) {
			fussNeu(g, mx, my);
			return;
		}
		int y = py + ph - 26;
		g.fill(ix, y - 5, px + pb - 8, y - 4, Farben.LINIE);

		boolean imSpiel = minecraft.player != null;
		knopf(g, mx, my, "HUD BEARBEITEN", ix, y, 100, 18, false, imSpiel,
				() -> minecraft.setScreen(new HudEditorScreen(this)));
		knopf(g, mx, my, "FERTIG", px + pb - 80, y, 70, 18, true, true, this::onClose);
	}

	// ------------------------------------------------- Rahmen im neuen Design

	/** Grundfarbe der Glasfläche im neuen Design. */
	private static int panelNeu() {
		return MenüStil.clean() ? 0xEB1C1F24 : MenüStil.kompakt() ? 0xF50E0F12 : 0xEB0B1520;
	}

	/** Glattes Symbol (Lucide) für jeden Bereich. */
	private static String tabSymbol(Tab t) {
		return switch (t) {
			case MODULE -> "module";
			case SHOP -> "shop";
			case FREUNDE -> "freunde";
			case MODS -> "mods";
			case MEHR -> "mehr";
		};
	}

	private void kopfzeileNeu(GuiGraphics g, int mx, int my) {
		int x = px + leiste + 12;
		Ui.text(g, font, tab.titel, x, py + 12, 1f, Ui.text());
		Ui.text(g, font, tab.untertitel, x + Ui.breite(font, tab.titel, 1f) + 7, py + 13, 0.75f, Ui.leise());

		int s = 16, sx = px + pb - s - 8, sy = py + 8;
		float h = Ui.weich("menue-schliessen", Neon.ueber(mx, my, sx, sy, s, s));
		if (h > 0.01f) Ui.rund(g, sx, sy, s, s, Ui.radiusKlein(), Farben.alpha(Ui.ROT, Math.round(60 * h)));
		Ui.icon(g, "x", sx + 4, sy + 4, 8, Ui.mische(Ui.leise(), Ui.text(), h));
		klick(sx, sy, s, s, this::onClose, false);

		Ui.rund(g, x, py + 29, px + pb - 10 - x, 1, 0, Ui.rand(0));
	}

	private void seitenleisteNeu(GuiGraphics g, int mx, int my) {
		int x = px, b = leiste;
		boolean weich = cfg().menueAnimation;
		Ui.rund(g, x + b - 1, py + 12, 1, ph - 24, 0, Ui.rand(0));

		Neon.logo(g, x + 12, py + 11, 16);
		Ui.text(g, font, "Bambus", x + 33, py + 11, 1f, Ui.text());
		Ui.text(g, font, "Client", x + 33, py + 21, 0.7f, Ui.leise());

		Tab[] alle = Tab.values();
		int y0 = py + 42, eh = 24, abstand = 3;
		float ziel = tab.ordinal() * (eh + abstand);
		int markY = y0 + (weich ? Math.round(Anim.zu("menue-markierung", ziel, Anim.GLEITEN)) : (int) ziel);
		Ui.rund(g, x + 6, markY, b - 13, eh, Ui.radiusKlein(),
				MenüStil.clean() ? 0x1FFFFFFF : Farben.alpha(Ui.akzent(), 36));
		if (!MenüStil.clean()) Ui.rund(g, x + 6, markY + 6, 2, eh - 12, 1, Ui.akzent());

		for (int i = 0; i < alle.length; i++) {
			Tab t = alle[i];
			int y = y0 + i * (eh + abstand);
			boolean aktiv = t == tab;
			float h = Ui.weich("menue-hover:" + t, Neon.ueber(mx, my, x + 6, y, b - 13, eh));
			if (!aktiv && h > 0.01f) Ui.rund(g, x + 6, y, b - 13, eh, Ui.radiusKlein(), Farben.alpha(0xFFFFFFFF, Math.round(18 * h)));
			int farbe = aktiv ? Ui.text() : Ui.mische(Ui.leise(), Ui.text(), h);
			Ui.icon(g, tabSymbol(t), x + 15, y + (eh - 11) / 2f, 11, aktiv ? Ui.akzentText() : farbe);
			Ui.text(g, font, Ui.kuerzen(font, Sprache.t(t.titel), 1f, b - 44), x + 33, y + (eh - 8) / 2f, 1f, farbe);
			klick(x + 6, y, b - 13, eh, () -> wechsle(t), false);
		}

		if (y0 + alle.length * (eh + abstand) > py + ph - 28) return;   // kleines Fenster: kein Platz für den Fuß
		Ui.text(g, font, "[TAB] wechseln", x + 12, py + ph - 26, 0.6f, Ui.sehrLeise());
		Ui.text(g, font, "v" + BambusClient.VERSION + " · " + BambusClient.MINECRAFT, x + 12, py + ph - 17, 0.6f, Ui.sehrLeise());
	}

	private void fussNeu(GuiGraphics g, int mx, int my) {
		int y = py + ph - 27, h = 20;
		Ui.rund(g, ix, y - 6, px + pb - 10 - ix, 1, 0, Ui.rand(0));
		boolean imSpiel = minecraft.player != null;
		int hb = Ui.breite(font, Ui.label("HUD bearbeiten"), 0.85f) + 42;
		knopfNeu(g, mx, my, "HUD bearbeiten", "hud", Ui.Art.NORMAL, ix, y, hb, h, imSpiel,
				() -> minecraft.setScreen(new HudEditorScreen(this)));
		knopfNeu(g, mx, my, "Fertig", "haken", Ui.Art.HAUPT, px + pb - 90, y, 80, h, true, this::onClose);
	}

	/** Knopf im neuen Design; inaktiv halb durchsichtig und ohne Klick. */
	private void knopfNeu(GuiGraphics g, int mx, int my, String text, String symbol, Ui.Art art,
						  int x, int y, int b, int h, boolean aktiv, Runnable aktion) {
		float hv = aktiv ? Ui.weich("menue-knopf:" + text + ":" + x, Neon.ueber(mx, my, x, y, b, h)) : 0f;
		float alt = Ui.deck;
		if (!aktiv) Ui.deck = 0.45f;
		Ui.knopf(g, font, x, y, b, h, text, symbol, art, hv, 0f);
		Ui.deck = alt;
		if (aktiv) klick(x, y, b, h, aktion, false);
	}

	/** An/Aus-Schalter im neuen Design: runde Pille mit gleitendem Knopf. */
	private void schalterNeu(GuiGraphics g, int x, int y, boolean an, String schluessel) {
		float k = cfg().menueAnimation ? Anim.zu("schalter:" + schluessel, an ? 1f : 0f, Anim.HOVER) : (an ? 1f : 0f);
		int b = 20, h = 11;
		float r = MenüStil.kompakt() ? 0 : h / 2f;
		Ui.rund(g, x, y, b, h, r, Ui.mische(0xFF2E333B, Ui.akzent(), k));
		float kx = x + 1.5f + (b - h) * k;
		Ui.rund(g, kx, y + 1.5f, h - 3, h - 3, MenüStil.kompakt() ? 0 : (h - 3) / 2f, Ui.mische(0xFFB8C0CA, 0xFFFFFFFF, k));
	}

	// ------------------------------------------------------------- Karten

	private List<Karte> moduleKarten() {
		BambusConfig c = cfg();
		List<Karte> k = new ArrayList<>();
		k.add(new Karte("HUD (alles)", "Alle Anzeigen ein/aus · Taste H",
				() -> c.hudAn, () -> c.hudAn = !c.hudAn, Farben.NEON_CYAN));
		String suche = suchFeld == null ? "" : suchFeld.getValue().trim().toLowerCase(java.util.Locale.ROOT);
		List<HudModul> liste = new ArrayList<>(BambusClient.MODULE);
		// Favoriten zuerst
		liste.sort((a, b2) -> Boolean.compare(!c.favoriten.contains(a.id), !c.favoriten.contains(b2.id)));
		for (HudModul m : liste) {
			String text = m.beschreibung.isEmpty() ? MODUL_TEXT.getOrDefault(m.id, "") : m.beschreibung;
			boolean passt = suche.isEmpty() || m.name.toLowerCase(java.util.Locale.ROOT).contains(suche)
					|| text.toLowerCase(java.util.Locale.ROOT).contains(suche);
			boolean kat = kategorie.equals("ALLE") || kategorie.equals(m.kategorie)
					|| (kategorie.equals("★") && c.favoriten.contains(m.id));
			if (passt && kat) {
				k.add(new Karte(m.name, text, () -> m.pos().an, () -> m.pos().an = !m.pos().an,
						m.kategorie.equals("PVP") ? Farben.NEON_PINK : m.kategorie.equals("INFO") ? Farben.NEON_CYAN : Farben.NEON, m.id,
						() -> oeffneEinstellungen(m)));
			}
		}
		texturKarte(k, suche, c);
		wegpunkteKarte(k, suche, c);
		funktionsKarten(k, suche, c);
		if (!suche.isEmpty() || !kategorie.equals("ALLE")) {
			k.remove(0); // "HUD (alles)" nur in der vollen Liste
		}
		return k;
	}

	/** Das Textur-Modul als Karte (Kategorie PVP) – als Favorit oben, sonst am Ende der Liste. */
	private void texturKarte(List<Karte> k, String suche, BambusConfig c) {
		extraKarte(k, suche, c, "PVP", "low fire shield side short sword kürbis wasser",
				new Karte("Texturen", "Low Fire, Low Shield, Short Sword …", () -> c.texturenAn, () -> c.texturenAn = !c.texturenAn,
						Farben.NEON_PINK, "texturen", () -> oeffneEinstellungen(Texturen.MODUL)));
	}

	/** Wegpunkte als Karte (Kategorie INFO): Schalter = im Kompass zeigen, ⋮ = Wegpunkte verwalten. */
	private void wegpunkteKarte(List<Karte> k, String suche, BambusConfig c) {
		int anzahl = minecraft.player == null ? -1 : de.bambus.client.Wegpunkte.hier(minecraft).size();
		String text = (anzahl > 0 ? anzahl + " hier · " : "") + "Orte merken · Taste N setzt einen";
		extraKarte(k, suche, c, "INFO", "waypoint orte merken basis kompass koordinaten",
				new Karte("Wegpunkte", text, () -> c.wegpunkteImKompass, () -> c.wegpunkteImKompass = !c.wegpunkteImKompass,
						Farben.NEON, "wegpunkte", () -> minecraft.setScreen(new WegpunktScreen(this))));
	}

	/** Eine Karte, die kein HUD-Modul ist, nach Suche/Kategorie einsortieren – als Favorit oben, sonst ans Ende. */
	private void extraKarte(List<Karte> k, String suche, BambusConfig c, String kat, String suchWorte, Karte karte) {
		String id = karte.fav();
		boolean passt = suche.isEmpty() || karte.name().toLowerCase(java.util.Locale.ROOT).contains(suche)
				|| Sprache.t(karte.name()).toLowerCase(java.util.Locale.ROOT).contains(suche)
				|| karte.text().toLowerCase(java.util.Locale.ROOT).contains(suche) || suchWorte.contains(suche);
		boolean fav = c.favoriten.contains(id);
		boolean drin = kategorie.equals("ALLE") || kategorie.equals(kat) || (kategorie.equals("★") && fav);
		if (!passt || !drin) {
			return;
		}
		int favoriten = 0;
		for (Karte x : k) {
			if (x.fav() != null && c.favoriten.contains(x.fav())) favoriten++;
		}
		boolean hudAlles = !k.isEmpty() && k.get(0).fav() == null;
		boolean vorn = fav || "fadenkreuz".equals(id);   // das Fadenkreuz steht gleich nach den Favoriten
		k.add(vorn ? favoriten + (hudAlles ? 1 : 0) : k.size(), karte);
	}

	/** Fadenkreuz, Zoom, Visuals, Anzeigen von Minecraft und Bambus-Menüs als Karten. */
	private void funktionsKarten(List<Karte> k, String suche, BambusConfig c) {
		extraKarte(k, suche, c, "PVP", "crosshair zielen absehen punkt hitmarker cooldown",
				new Karte("Fadenkreuz", "Eigene Form, Farbe und Treffer-Marker", () -> c.fadenkreuzAn, () -> c.fadenkreuzAn = !c.fadenkreuzAn,
						Farben.NEON_PINK, "fadenkreuz", () -> oeffneEinstellungen(Fadenkreuz.MODUL)));
		extraKarte(k, suche, c, "PVP", "hit particles funken", new Karte("Treffer-Partikel", "Extra Funken, wenn du triffst",
				() -> c.trefferPartikel, () -> c.trefferPartikel = !c.trefferPartikel, Farben.NEON_PINK, "trefferpartikel", null));
		extraKarte(k, suche, c, "PVP", "target hud health herzen", new Karte("Gegner-Leben als Zahl",
				"Target-HUD zeigt genaue ❤ · ⚠ nicht überall erlaubt",
				() -> c.gegnerLebenZahl, () -> c.gegnerLebenZahl = !c.gegnerLebenZahl, Farben.NEON_PINK, "gegnerleben", null));

		extraKarte(k, suche, c, "EXTRAS", "scroll", new Karte("Zoom mit Mausrad", "C halten · Mausrad = näher/weiter",
				() -> c.scrollZoom, () -> c.scrollZoom = !c.scrollZoom, Farben.NEON, "zoom", null));
		extraKarte(k, suche, c, "EXTRAS", "perspektive umschauen", new Karte("Freelook", "Linke Alt halten · ⚠ nicht überall erlaubt",
				() -> c.freelook, () -> c.freelook = !c.freelook, Farben.NEON, "freelook", null));
		extraKarte(k, suche, c, "EXTRAS", "gamma helligkeit nachtsicht", new Karte("Fullbright", "Alles hell · ⚠ nicht überall erlaubt",
				() -> c.fullbright, () -> c.fullbright = !c.fullbright, Farben.NEON, "fullbright", null));
		extraKarte(k, suche, c, "EXTRAS", "fps leistung performance boost auflösung upscaling skalierung", new Karte("Bambus Turbo", Turbo.status(),
				() -> c.turbo, Turbo::umschalten, Farben.NEON, "turbo", () -> oeffneEinstellungen(Turbo.EINSTELLUNGEN)));
		extraKarte(k, suche, c, "EXTRAS", "fps leistung performance boost entity entities spieler tiere items", new Karte("Turbo für Mobs", "Mehr FPS bei vielen Mobs, Spielern und Items",
				() -> c.turboMobs, MobTurbo::umschalten, Farben.NEON, "turbo", null));
		extraKarte(k, suche, c, "EXTRAS", "fps leistung performance", new Karte("Low-End-Modus", "Sparsame Grafik für langsame PCs",
				() -> c.lowEnd, () -> Visuals.lowEnd(minecraft, !c.lowEnd), Farben.NEON, "low-end", null));
		String zeit = Visuals.ZEITEN[Math.floorMod(c.zeitModus, Visuals.ZEITEN.length)], wetter = Visuals.WETTER[Math.floorMod(c.wetterModus, Visuals.WETTER.length)];
		extraKarte(k, suche, c, "EXTRAS", "time weather tag nacht mittag regen klar", angepasst("Zeit & Wetter",
				Visuals.zeitWetterAngepasst() ? Sprache.t(zeit) + " · " + Sprache.t(wetter) : "Tageszeit und Wetter nur für dich",
				Visuals::zeitWetterAngepasst, Visuals::zeitWetterNormal, "zeitwetter", Visuals.ZEIT_WETTER));
		extraKarte(k, suche, c, "EXTRAS", "seitenleiste größe", new Karte("Scoreboard", "Rechte Seitenleiste · Größe " + c.scoreboardGroesse + " %",
				() -> c.scoreboardAn, () -> c.scoreboardAn = !c.scoreboardAn, Farben.NEON_CYAN, "scoreboard", () -> oeffneEinstellungen(Anzeigen.SCOREBOARD)));
		extraKarte(k, suche, c, "EXTRAS", "boss größe", new Karte("Bossbar", "Bossleiste oben · Größe " + c.bossbarGroesse + " %",
				() -> c.bossbarAn, () -> c.bossbarAn = !c.bossbarAn, Farben.NEON_CYAN, "bossbar", () -> oeffneEinstellungen(Anzeigen.BOSSBAR)));
		extraKarte(k, suche, c, "EXTRAS", "größe skalieren", angepasst("Tabliste & Chat",
				"Größe: Tabliste " + c.tablisteGroesse + " % · Chat " + c.chatGroesse + " %",
				Anzeigen::tablisteChatAngepasst, Anzeigen::tablisteChatNormal, "tablistechat", Anzeigen.TABLISTE_CHAT));
		if (MinecraftDateien.moeglich()) extraKarte(k, suche, c, "EXTRAS", "texturepack ressourcenpaket shader welten saves ordner .minecraft", new Karte("Minecraft-Ordner",
				"Texturepacks, Shader und Welten von dort", MinecraftDateien::etwasAn, () -> MinecraftDateien.alle(!MinecraftDateien.etwasAn()),
				Farben.NEON_CYAN, "ordner", () -> oeffneEinstellungen(MinecraftDateien.EINSTELLUNGEN)));
		extraKarte(k, suche, c, "EXTRAS", "startbildschirm titel", new Karte("Bambus-Hauptmenü", "Neon-Startbildschirm statt Minecraft-Menü",
				() -> c.bambusHauptmenue, () -> c.bambusHauptmenue = !c.bambusHauptmenue, Farben.NEON_CYAN, "hauptmenue", null));
		extraKarte(k, suche, c, "EXTRAS", "escape esc", new Karte("Bambus-Pause-Menü", "Escape-Menü mit Karten, Garderobe und HUD (neues Design)",
				() -> c.bambusPausenmenue, () -> c.bambusPausenmenue = !c.bambusPausenmenue, Farben.NEON_CYAN, "pausenmenue", null));
	}

	/** Karte ohne eigenen Schalter: an = etwas ist verstellt; Ausschalten stellt auf normal, Anschalten öffnet die Einstellungen. */
	private Karte angepasst(String name, String text, BooleanSupplier verstellt, Runnable normal, String id, Einstellbar ziel) {
		return new Karte(name, text, verstellt, () -> {
			if (verstellt.getAsBoolean()) normal.run();
			else oeffneEinstellungen(ziel);
		}, Farben.NEON_CYAN, id, () -> oeffneEinstellungen(ziel));
	}

	/** Zeichnet Karten im Raster und gibt die benötigte Höhe zurück. */
	private int karten(GuiGraphics g, int mx, int my, List<Karte> karten, int x, int y, int b) {
		return karten(g, mx, my, karten, x, y, b, b >= 420 ? 3 : 2);
	}

	private int karten(GuiGraphics g, int mx, int my, List<Karte> karten, int x, int y, int b, int spalten) {
		int abstand = 6;
		int kb = (b - 6 - abstand * (spalten - 1)) / spalten;
		int kh = 38;

		for (int i = 0; i < karten.size(); i++) {
			Karte k = karten.get(i);
			int kx = x + (i % spalten) * (kb + abstand);
			int ky = y + (i / spalten) * (kh + abstand);
			boolean an = k.an().getAsBoolean();
			boolean hover = imInhalt(mx, my) && Neon.ueber(mx, my, kx, ky, kb, kh);

			float hk = cfg().menueAnimation ? Anim.zu("karte:" + k.name(), hover ? 1f : 0f, Anim.HOVER) : (hover ? 1f : 0f);
			if (neu()) {
				karteNeu(g, mx, my, k, kx, ky, kb, kh, an, hover, hk);
				continue;
			}
			Neon.flaeche(g, kx, ky, kb, kh, Anim.mische(Farben.KARTE, Farben.KARTE_HOVER, hk));
			int randHover = MenüStil.clean() ? 0x55FFFFFF : MenüStil.kompakt() ? Farben.alpha(Farben.NEON, 150) : 0xFF2E4058;
			Neon.rahmen(g, kx, ky, kb, kh, Anim.mische(Farben.LINIE, randHover, hk));
			if (an && !MenüStil.clean()) {   // ein Balken zeigt „an“ – der Schalter sagt den Rest (Clean: nur der Schalter)
				g.fill(kx, ky + 1, kx + (MenüStil.kompakt() ? 3 : 2), ky + kh - 1, k.akzent());
			}

			Symbole.zeichne(g, Symbole.fuer(k.fav() != null ? k.fav() : k.name()), kx + 8, ky + 7, 1, an ? k.akzent() : 0xFF4A5A6E);
			String name = kuerzen(k.name(), kb - (k.fav() != null ? 66 : 52), 1f);
			g.drawString(font, Sprache.t(name), kx + 20, ky + 7, an ? Farben.WEISS : 0xFFAAB6C4, false);
			String text = kuerzen(k.text(), kb - (k.einstellungen() != null ? 28 : 14), 0.75f);
			Neon.text(g, font, text, kx + 8, ky + 22, 0.75f, an ? Farben.GRAU : 0xFF5E6E82, false);
			Neon.schalter(g, kx + kb - 26, ky + 7, an, k.name());

			bereiche.add(new Bereich(kx, ky, kb, kh, () -> {
				k.umschalten().run();
				speichern();
			}, true, k.einstellungen()));   // Rechtsklick öffnet die Einstellungen
			if (k.einstellungen() != null) {
				punkte(g, mx, my, kx + kb - 14, ky + kh - 16, k.einstellungen());
			}
			if (k.fav() != null) {
				boolean fav = cfg().favoriten.contains(k.fav());
				int sx = kx + kb - 40;
				boolean sh = imInhalt(mx, my) && Neon.ueber(mx, my, sx - 2, ky + 4, 12, 12);
				if (fav || hover) {   // leerer Stern nur, wenn man über der Karte ist
					g.drawString(font, Sprache.t(fav ? "★" : "☆"), sx, ky + 6, fav ? Farben.GELB : sh ? Farben.WEISS : 0xFF4A5A6E, false);
				}
				klick(sx - 2, ky + 4, 12, 12, () -> {
					if (!cfg().favoriten.remove(k.fav())) {
						cfg().favoriten.add(k.fav());
					}
					speichern();
				}, true);
			}
		}
		int zeilen = (karten.size() + spalten - 1) / spalten;
		return zeilen * (kh + abstand);
	}

	/** Eine Modul-Karte im neuen Design: Glaskarte, Symbol im Chip, runder Schalter. */
	private void karteNeu(GuiGraphics g, int mx, int my, Karte k, int kx, int ky, int kb, int kh,
						  boolean an, boolean hover, float hk) {
		Ui.karte(g, kx, ky, kb, kh, hk);
		Ui.rund(g, kx + 6, ky + 6, 14, 14, Ui.radiusKlein(), an ? Farben.alpha(k.akzent(), 46) : 0x12FFFFFF);
		Symbole.zeichne(g, Symbole.fuer(k.fav() != null ? k.fav() : k.name()), kx + 9, ky + 9, 1, an ? k.akzent() : Ui.sehrLeise());
		String name = Ui.kuerzen(font, Sprache.t(k.name()), 1f, kb - (k.fav() != null ? 72 : 58));
		Ui.text(g, font, name, kx + 25, ky + 9, 1f, an ? Ui.text() : Ui.leise());
		String text = Ui.kuerzen(font, Sprache.t(k.text()), 0.75f, kb - (k.einstellungen() != null ? 30 : 14));
		Ui.text(g, font, text, kx + 7, ky + 25, 0.75f, an ? Ui.leise() : Ui.sehrLeise());
		schalterNeu(g, kx + kb - 27, ky + 7, an, k.name());

		bereiche.add(new Bereich(kx, ky, kb, kh, () -> {
			k.umschalten().run();
			speichern();
		}, true, k.einstellungen()));   // Rechtsklick öffnet die Einstellungen
		if (k.einstellungen() != null) {
			int sx = kx + kb - 17, sy = ky + kh - 16;
			boolean sh = imInhalt(mx, my) && Neon.ueber(mx, my, sx, sy, 13, 13);
			float h = Ui.weich("karte-einst:" + k.name(), sh);
			if (h > 0.01f) Ui.rund(g, sx, sy, 13, 13, Ui.radiusKlein(), Farben.alpha(0xFFFFFFFF, Math.round(30 * h)));
			Ui.icon(g, "einstellungen", sx + 2.5f, sy + 2.5f, 8, Ui.mische(Ui.sehrLeise(), Ui.text(), Math.max(h, hk * 0.5f)));
			klick(sx, sy, 13, 13, k.einstellungen(), true);
		}
		if (k.fav() != null) {
			boolean fav = cfg().favoriten.contains(k.fav());
			int sx = kx + kb - 44, sy = ky + 6;
			boolean sh = imInhalt(mx, my) && Neon.ueber(mx, my, sx, sy, 13, 13);
			if (fav || hover) {   // leerer Stern nur, wenn man über der Karte ist
				Ui.icon(g, "stern", sx + 2, sy + 2, 9, fav ? Farben.GELB : sh ? Ui.text() : Ui.sehrLeise());
			}
			klick(sx, sy, 13, 13, () -> {
				if (!cfg().favoriten.remove(k.fav())) {
					cfg().favoriten.add(k.fav());
				}
				speichern();
			}, true);
		}
	}

	/** Text auf eine Breite kürzen – mit „…“ statt mitten im Wort abzuschneiden. */
	private String kuerzen(String text, int breite, float groesse) {
		int max = (int) (breite / groesse);
		if (font.width(Sprache.t(text)) <= max) {
			return text;
		}
		return font.plainSubstrByWidth(Sprache.t(text), max - font.width(Sprache.t("…"))).stripTrailing() + "…";
	}

	/** ⋮ – drei Punkte unten rechts auf der Karte, öffnen die Modul-Einstellungen. */
	private void punkte(GuiGraphics g, int mx, int my, int x, int y, Runnable aktion) {
		boolean hover = imInhalt(mx, my) && Neon.ueber(mx, my, x, y, 12, 14);
		if (hover) {
			g.fill(x, y, x + 12, y + 14, Farben.alpha(Farben.NEON, 40));
			g.renderOutline(x, y, 12, 14, Farben.alpha(Farben.NEON, 160));
		}
		int farbe = hover ? Farben.NEON : Farben.GRAU;
		for (int i = 0; i < 3; i++) {
			g.fill(x + 5, y + 3 + i * 4, x + 7, y + 5 + i * 4, farbe);
		}
		klick(x, y, 12, 14, aktion, true);
	}

	// ------------------------------------------------------ Modul-Einstellungen (⋮)

	/**
	 * Live-Modus (Textur-Modul in einer Welt): kompakte Leiste oben in der Mitte, Zeilen in zwei Spalten –
	 * beide Hände unten bleiben frei, jede Änderung wirkt sofort im Spiel.
	 */
	private void liveFenster(GuiGraphics g, int mx, int my, Einstellbar ziel) {
		List<Einstellung> zeilen = ziel.einstellungen();
		int zeile = 18;
		// in zwei Spalten teilen – eine Stufe bleibt bei ihrem Schalter
		int teilung = (zeilen.size() + 1) / 2;
		while (teilung < zeilen.size() && zeilen.get(teilung) instanceof Einstellung.Stufe) {
			teilung++;
		}
		int proSpalte = Math.max(teilung, zeilen.size() - teilung);
		int fb = Math.min(width - 20, 440);
		int fh = 28 + proSpalte * zeile + 4;
		int fx = (width - fb) / 2;
		int fy = 36;   // unter den Minecraft-Einblendungen oben rechts (Tutorial, Erfolge)

		Neon.flaeche(g, fx, fy, fb, fh, MenüStil.bambus() ? 0xE60A0F17 : Farben.PANEL);
		Neon.leuchtRahmen(g, fx, fy, fb, fh, Farben.NEON, 0.8f);
		Symbole.zeichne(g, Symbole.fuer(ziel.symbol()), fx + 8, fy + 8, 1, Farben.NEON);
		Neon.leuchtText(g, font, ziel.titel(), fx + 20, fy + 7, 1f, Farben.NEON);
		Neon.text(g, font, "LIVE · SIEH DIR DEINE HÄNDE AN", fx + 24 + font.width(Sprache.t(ziel.titel())), fy + 9, 0.6f, Farben.NEON_CYAN, false);
		knopf(g, mx, my, "FERTIG", fx + fb - 58, fy + 5, 50, 14, true, true, () -> einstellungsZiel = null);
		knopf(g, mx, my, "STANDARD", fx + fb - 124, fy + 5, 62, 14, false, true, () -> {
			ziel.standard();
			speichern();
		});

		int sb = (fb - 16 - 6) / 2;
		for (int i = 0; i < zeilen.size(); i++) {
			int spalte = i < teilung ? 0 : 1;
			int reihe = spalte == 0 ? i : i - teilung;
			int zx = fx + 8 + spalte * (sb + 6), zy = fy + 26 + reihe * zeile;
			Einstellung e = zeilen.get(i);
			if (e instanceof Einstellung.Schalter sch) {
				schalterZeile(g, mx, my, ziel, sch, zx, zy, sb, zeile - 2, true);
			} else if (e instanceof Einstellung.Stufe st) {
				stufenZeile(g, mx, my, st, zx, zy, sb, zeile - 2, true);
			}
		}
	}

	/** Einstellungsfenster (⋮ oder Rechtsklick): links eine Vorschau, rechts Schalter und Stufen (scrollbar). */
	private void einstellungsFenster(GuiGraphics g, int mx, int my, Einstellbar ziel) {
		List<Einstellung> zeilen = ziel.einstellungen();
		int zeile = 20;
		boolean gross = ziel == Texturen.MODUL || ziel == Fadenkreuz.MODUL, mitVorschau = gross || ziel instanceof HudModul;
		int fb = Math.min(gross ? 400 : mitVorschau ? 360 : 260, pb - 30);
		int fh = Math.min(ph - 16, 34 + Math.max(zeilen.size() * zeile, gross ? 150 : mitVorschau ? 96 : 0) + 30);
		int fx = px + (pb - fb) / 2;
		int fy = py + (ph - fh) / 2;
		if (neu()) {   // neues Design: Glasfenster über abgedunkeltem Menü
			Ui.rund(g, px, py, pb, ph, Ui.radius(), 0x8C000000);
			Ui.schatten(g, fx, fy + 4, fb, fh, Ui.radius(), 14, 0xA0000000);
			Ui.rund(g, fx, fy, fb, fh, Ui.radius(), MenüStil.clean() ? 0xF7202329 : MenüStil.kompakt() ? 0xFF111215 : 0xF70D1824);
			Ui.rundRand(g, fx, fy, fb, fh, Ui.radius(), 1, Ui.rand(0.5f));
			Ui.rund(g, fx + 8, fy + 7, 16, 16, Ui.radiusKlein(), Farben.alpha(Ui.akzent(), 40));
			Symbole.zeichne(g, Symbole.fuer(ziel.symbol()), fx + 12, fy + 11, 1, Ui.akzent());
			Ui.text(g, font, ziel.titel(), fx + 30, fy + 8, 1f, Ui.text());
			Ui.text(g, font, "Einstellungen", fx + 30, fy + 18, 0.6f, Ui.leise());
			int s = 16, sx = fx + fb - s - 6, sy = fy + 6;
			float h = Ui.weich("einst-schliessen", Neon.ueber(mx, my, sx, sy, s, s));
			if (h > 0.01f) Ui.rund(g, sx, sy, s, s, Ui.radiusKlein(), Farben.alpha(Ui.ROT, Math.round(60 * h)));
			Ui.icon(g, "x", sx + 4, sy + 4, 8, Ui.mische(Ui.leise(), Ui.text(), h));
			klick(sx, sy, s, s, () -> einstellungsZiel = null, false);
		} else {
			Neon.flaeche(g, px, py, pb, ph, MenüStil.bambus() ? 0xB0020407 : 0xA0000000);
			Neon.flaeche(g, fx, fy, fb, fh, MenüStil.bambus() ? 0xF20A0F17 : Farben.alpha(Farben.PANEL, MenüStil.clean() ? 225 : 250));
			Neon.leuchtRahmen(g, fx, fy, fb, fh, Farben.NEON, 0.8f);
			Neon.ecken(g, fx - 3, fy - 3, fb + 6, fh + 6, 8, Farben.NEON_CYAN);

			// Kopf
			Symbole.zeichne(g, Symbole.fuer(ziel.symbol()), fx + 10, fy + 10, 1, Farben.NEON);
			Neon.leuchtText(g, font, ziel.titel(), fx + 24, fy + 9, 1f, Farben.NEON);
			Neon.text(g, font, "EINSTELLUNGEN", fx + 24, fy + 20, 0.6f, Farben.GRAU, false);
			int sx = fx + fb - 18, sy = fy + 7;
			boolean zuHover = Neon.ueber(mx, my, sx, sy, 12, 12);
			g.drawString(font, Sprache.t("✕"), sx + 2, sy + 2, zuHover ? Farben.ROT : Farben.GRAU, false);
			klick(sx, sy, 12, 12, () -> einstellungsZiel = null, false);
		}

		int inhaltY = fy + 32;
		int inhaltH = fh - 32 - 30;

		// Vorschau links
		int vb = 0;
		if (ziel instanceof HudModul m) {
			vb = Math.max(90, Math.min(130, fb * 2 / 5));
			einstellungsVorschau(g, m, fx + 8, inhaltY, vb, inhaltH);
		} else if (ziel == Texturen.MODUL) {
			vb = Math.max(110, Math.min(190, fb / 2));
			TexturAnsicht.zeichne(g, font, fx + 8, inhaltY, vb, inhaltH, mx, my,
					(kx, ky, kb, kh, aktion) -> klick(kx, ky, kb, kh, aktion, false));
		} else if (ziel == Fadenkreuz.MODUL) {
			vb = fb < 320 ? 104 : Math.min(180, fb / 2 - 10);   // schmal: Platz für die Beschriftung rechts lassen
			FadenkreuzAnsicht.zeichne(g, fx + 8, inhaltY, vb, inhaltH, mx, my,
					(kx, ky, kb, kh, aktion) -> klick(kx, ky, kb, kh, aktion, false));
		}

		// Zeilen rechts
		int ox = vb > 0 ? fx + 8 + vb + 8 : fx + 8, ob = fb - (ox - fx) - 16;
		einstellungsListe = new int[]{ox, inhaltY, ob, inhaltH};
		int maxScroll = Math.max(0, zeilen.size() * zeile - inhaltH);
		einstellungsScroll = Math.max(0, Math.min(einstellungsScroll, maxScroll));
		g.enableScissor(ox, inhaltY, ox + ob, inhaltY + inhaltH);
		for (int i = 0; i < zeilen.size(); i++) {
			int zy = inhaltY + i * zeile - einstellungsScroll;
			if (zy + zeile < inhaltY || zy > inhaltY + inhaltH) {
				continue;
			}
			boolean ganz = zy >= inhaltY && zy + zeile - 2 <= inhaltY + inhaltH;   // nur ganz sichtbare Zeilen sind klickbar
			Einstellung e = zeilen.get(i);
			if (e instanceof Einstellung.Schalter sch) {
				schalterZeile(g, mx, my, ziel, sch, ox, zy, ob, zeile - 2, ganz);
			} else if (e instanceof Einstellung.Stufe st) {
				stufenZeile(g, mx, my, st, ox, zy, ob, zeile - 2, ganz);
			}
		}
		g.disableScissor();
		if (maxScroll > 0) {   // Scrollbalken
			int balkenH = Math.max(10, inhaltH * inhaltH / (zeilen.size() * zeile));
			int balkenY = inhaltY + (inhaltH - balkenH) * einstellungsScroll / maxScroll;
			if (neu()) {
				Ui.rund(g, fx + fb - 6, inhaltY, 3, inhaltH, 1.5f, 0x12FFFFFF);
				Ui.rund(g, fx + fb - 6, balkenY, 3, balkenH, 1.5f, Farben.alpha(Ui.akzent(), 190));
			} else {
				g.fill(fx + fb - 5, inhaltY, fx + fb - 3, inhaltY + inhaltH, Farben.LINIE);
				g.fill(fx + fb - 5, balkenY, fx + fb - 3, balkenY + balkenH, Farben.NEON);
			}
		}

		// Fuß
		int knopfY = fy + fh - 24;
		if (neu()) {
			knopfNeu(g, mx, my, "Standard", "rueckgaengig", Ui.Art.NORMAL, fx + 8, knopfY - 1, 86, 18, true, () -> {
				ziel.standard();
				speichern();
			});
			knopfNeu(g, mx, my, "Fertig", "haken", Ui.Art.HAUPT, fx + fb - 84, knopfY - 1, 76, 18, true, () -> einstellungsZiel = null);
			return;
		}
		knopf(g, mx, my, "STANDARD", fx + 8, knopfY, 80, 16, false, true, () -> {
			ziel.standard();
			speichern();
		});
		knopf(g, mx, my, "FERTIG", fx + fb - 78, knopfY, 70, 16, true, true, () -> einstellungsZiel = null);
	}

	private void schalterZeile(GuiGraphics g, int mx, int my, Einstellbar ziel, Einstellung.Schalter sch,
							   int x, int y, int b, int h, boolean klickbar) {
		boolean hover = klickbar && Neon.ueber(mx, my, x, y, b, h);
		boolean an = sch.an().getAsBoolean();
		if (neu()) {
			float hv = Ui.weich("einst-zeile:" + ziel.symbol() + ":" + sch.name(), hover);
			Ui.rund(g, x, y, b, h, Ui.radiusKlein(), Farben.alpha(0xFFFFFFFF, Math.round(10 + 14 * hv)));
			Ui.text(g, font, Ui.kuerzen(font, Sprache.t(sch.name()), 1f, b - 40), x + 8, y + (h - 8) / 2f, 1f, an ? Ui.text() : Ui.leise());
			schalterNeu(g, x + b - 27, y + (h - 11) / 2, an, ziel.symbol() + ":" + sch.name());
			if (klickbar) {
				klick(x, y, b, h, () -> {
					sch.umschalten().run();
					speichern();
				}, false);
			}
			return;
		}
		g.fill(x, y, x + b, y + h, hover ? Farben.KARTE_HOVER : Farben.KARTE);
		if (an) {
			g.fill(x, y, x + 2, y + h, Farben.NEON);
		}
		g.drawString(font, Sprache.t(font.plainSubstrByWidth(Sprache.t(sch.name()), b - 36)), x + 8, y + 5, an ? Farben.WEISS : 0xFFC8D2DE, false);
		Neon.schalter(g, x + b - 26, y + 4, an, ziel.symbol() + ":" + sch.name());
		if (klickbar) {
			klick(x, y, b, h, () -> {
				sch.umschalten().run();
				speichern();
			}, false);
		}
	}

	/** Zeile „Name   ‹ Wert ›“ – ausgegraut, solange der zugehörige Schalter aus ist. */
	private void stufenZeile(GuiGraphics g, int mx, int my, Einstellung.Stufe st, int x, int y, int b, int h, boolean klickbar) {
		boolean aktiv = st.aktiv().getAsBoolean();
		if (neu()) {
			stufenZeileNeu(g, mx, my, st, x, y, b, h, klickbar, aktiv);
			return;
		}
		g.fill(x + 8, y, x + b, y + h, Farben.alpha(Farben.KARTE, 200));
		g.fill(x + 8, y, x + 9, y + h, Farben.LINIE);   // eingerückt: gehört zum Schalter darüber
		Neon.text(g, font, st.name(), x + 14, y + 6, 0.75f, aktiv ? 0xFFC8D2DE : 0xFF4A5A6E, false);
		int wb = 70, wx = x + b - wb - 4;
		g.renderOutline(wx, y + 2, wb, h - 4, aktiv ? Farben.LINIE : 0xFF161F2B);
		boolean hl = aktiv && klickbar && Neon.ueber(mx, my, wx, y + 2, 14, h - 4);
		boolean hr = aktiv && klickbar && Neon.ueber(mx, my, wx + wb - 14, y + 2, 14, h - 4);
		int grau = aktiv ? Farben.GRAU : 0xFF33404F;
		g.drawString(font, Sprache.t("‹"), wx + 4, y + 5, hl ? Farben.NEON : grau, false);
		g.drawString(font, Sprache.t("›"), wx + wb - 9, y + 5, hr ? Farben.NEON : grau, false);
		String wert = st.text();
		float ws = Math.min(1f, (wb - 30) / (float) Math.max(1, font.width(Sprache.t(wert))));   // lange Namen kleiner
		int wTextB = (int) (font.width(Sprache.t(wert)) * ws);
		Neon.text(g, font, wert, wx + (wb - wTextB) / 2, y + 5 + (int) ((1 - ws) * 4), ws, aktiv ? Farben.WEISS : 0xFF4A5A6E, false);
		if (aktiv && klickbar) {
			klick(wx, y + 2, 14, h - 4, () -> {
				st.aendern(-1);
				speichern();
			}, false);
			klick(wx + wb - 14, y + 2, 14, h - 4, () -> {
				st.aendern(1);
				speichern();
			}, false);
		}
	}

	private void stufenZeileNeu(GuiGraphics g, int mx, int my, Einstellung.Stufe st, int x, int y, int b, int h,
								boolean klickbar, boolean aktiv) {
		float deck = Ui.deck;
		if (!aktiv) Ui.deck = 0.45f;
		Ui.rund(g, x + 8, y + h / 2f - 4, 1, 8, 0, Ui.rand(0));   // eingerückt: gehört zum Schalter darüber
		Ui.text(g, font, st.name(), x + 14, y + (h - 6) / 2f, 0.75f, Ui.leise());
		int wb = 74, wx = x + b - wb - 2, wy = y + 1, wh = h - 2;
		Ui.rund(g, wx, wy, wb, wh, Ui.radiusKlein(), 0x14FFFFFF);
		boolean hl = aktiv && klickbar && Neon.ueber(mx, my, wx, wy, 14, wh);
		boolean hr = aktiv && klickbar && Neon.ueber(mx, my, wx + wb - 14, wy, 14, wh);
		Ui.icon(g, "links", wx + 3, wy + (wh - 8) / 2f, 8, hl ? Ui.akzentText() : Ui.leise());
		Ui.icon(g, "rechts", wx + wb - 11, wy + (wh - 8) / 2f, 8, hr ? Ui.akzentText() : Ui.leise());
		String wert = Sprache.t(st.text());
		float ws = Math.min(1f, (wb - 30) / (float) Math.max(1, Ui.breite(font, wert, 1f)));   // lange Namen kleiner
		Ui.textMitte(g, font, wert, wx + wb / 2f, wy + (wh - 8 * ws) / 2f, ws, Ui.text());
		Ui.deck = deck;
		if (aktiv && klickbar) {
			klick(wx, wy, 14, wh, () -> {
				st.aendern(-1);
				speichern();
			}, false);
			klick(wx + wb - 14, wy, 14, wh, () -> {
				st.aendern(1);
				speichern();
			}, false);
		}
	}

	/** Das HUD-Modul selbst, eingepasst in die Box (wie im HUD, mit Beispielwerten). */
	private void einstellungsVorschau(GuiGraphics g, HudModul m, int x, int y, int b, int h) {
		vorschauBox(g, x, y, b, h);
		int mb = m.breite(minecraft, true), mh = m.hoehe(minecraft, true);
		if (mb <= 0 || mh <= 0) {
			String[] leer = {"Alles", "ausgeschaltet"};
			for (int i = 0; i < leer.length; i++) {
				int tb = (int) (font.width(Sprache.t(leer[i])) * 0.75f);
				Neon.text(g, font, leer[i], x + (b - tb) / 2, y + h / 2 - 8 + i * 9, 0.75f, Farben.GRAU, false);
			}
			return;
		}
		float s = Math.min(1.5f, Math.min((b - 12) / (float) mb, (h - 12) / (float) mh));
		g.enableScissor(x + 1, y + 1, x + b - 1, y + h - 1);
		g.pose().pushMatrix();
		g.pose().translate(x + (b - mb * s) / 2f, y + (h - mh * s) / 2f);
		g.pose().scale(s, s);
		m.zeichne(g, minecraft, 0, 0, true);
		g.pose().popMatrix();
		g.disableScissor();
	}

	/** Breite einer Kategorie; enge 0 = mit Text, 1 = nur die gewählte mit Text, 2 = nur Symbole (sehr schmale Fenster). */
	private int katBreite(String kat, int enge) {
		return kat.equals("★") || enge == 2 || enge == 1 && !kat.equals(kategorie) ? 18 : font.width(Sprache.t(kat)) + 22;
	}

	private static int katAbstand(int enge) {
		return enge == 2 ? 1 : 4;
	}

	private int katGesamt(int enge) {
		int gesamt = 0;
		for (String kat : KATEGORIEN) gesamt += katBreite(kat, enge) + katAbstand(enge);
		return gesamt;
	}

	private static String katSymbol(String kat) {
		return switch (kat) {
			case "PVP" -> "pvp";
			case "HUD" -> "hud";
			case "INFO" -> "info";
			case "EXTRAS" -> "blitz";
			case "★" -> "stern";
			default -> "alle";
		};
	}

	/** Suche + Kategorien über der Modul-Liste. */
	private void suchleiste(GuiGraphics g, int mx, int my) {
		int y = py + 36;
		// Suchfeld so breit, dass alle Kategorien daneben passen
		int enge = katGesamt(0) + 68 <= ib ? 0 : katGesamt(1) + 68 <= ib ? 1 : 2;
		int suchB = Math.max(50, Math.min(120, ib - katGesamt(enge) - 8));
		boolean neu = neu();
		suchFeld.setBordered(!neu);
		if (neu) {   // eigenes rundes Feld mit Lupe, das Eingabefeld selbst ohne Rahmen
			boolean fokus = suchFeld.isFocused();
			Ui.rund(g, ix, y, suchB, 16, MenüStil.clean() ? 8 : Ui.radiusKlein(), fokus ? 0x26FFFFFF : 0x14FFFFFF);
			Ui.rundRand(g, ix, y, suchB, 16, MenüStil.clean() ? 8 : Ui.radiusKlein(), 1, fokus ? Farben.alpha(Ui.akzent(), 170) : Ui.rand(0));
			Ui.icon(g, "suche", ix + 5, y + 4, 8, Ui.leise());
			suchFeld.setX(ix + 17);
			suchFeld.setY(y + 4);
			suchFeld.setWidth(suchB - 20);
		} else {
			suchFeld.setX(ix);
			suchFeld.setY(y + 1);
			suchFeld.setWidth(suchB);
		}
		int start = ix + suchB + 8;
		int x = start;
		int aktivX = x, aktivB = 0;
		for (String kat : KATEGORIEN) {
			int b = katBreite(kat, enge);
			if (kategorie.equals(kat)) { aktivX = x; aktivB = b; }
			x += b + katAbstand(enge);
		}
		x = start;
		for (String kat : KATEGORIEN) {
			int b = katBreite(kat, enge);
			boolean hover = Neon.ueber(mx, my, x, y, b, 16);
			if (neu) {
				float h = Ui.weich("kat:" + kat, hover);
				Ui.rund(g, x, y, b, 16, MenüStil.clean() ? 8 : Ui.radiusKlein(), Farben.alpha(0xFFFFFFFF, Math.round(14 + 14 * h)));
			} else {
				g.fill(x, y, x + b, y + 16, hover ? Farben.KARTE_HOVER : Farben.KARTE);
				g.renderOutline(x, y, b, 16, Farben.LINIE);
			}
			x += b + katAbstand(enge);
		}
		boolean weich = cfg().menueAnimation;
		int mxk = weich ? Math.round(Anim.zu("kat-x", aktivX, Anim.GLEITEN)) : aktivX;
		int mbk = weich ? Math.round(Anim.zu("kat-b", aktivB, Anim.GLEITEN)) : aktivB;
		if (neu) {
			float r = MenüStil.clean() ? 8 : Ui.radiusKlein();
			Ui.rund(g, mxk, y, mbk, 16, r, MenüStil.clean() ? 0x33FFFFFF : Farben.alpha(Ui.akzent(), 50));
			Ui.rundRand(g, mxk, y, mbk, 16, r, 1, MenüStil.clean() ? 0x40FFFFFF : Farben.alpha(Ui.akzent(), 200));
		} else {
			g.fill(mxk, y, mxk + mbk, y + 16, Farben.alpha(Farben.NEON, 40));
			g.renderOutline(mxk, y, mbk, 16, Farben.NEON);
		}
		x = start;
		for (String kat : KATEGORIEN) {
			int b = katBreite(kat, enge);
			boolean aktiv = kategorie.equals(kat);
			int farbe = aktiv ? (neu ? Ui.akzentText() : Farben.NEON) : kat.equals("★") ? Farben.GELB : neu ? Ui.leise() : Farben.GRAU;
			Symbole.zeichne(g, katSymbol(kat), x + 5, y + 4, 1, farbe);
			if (b > 18) g.drawString(font, Sprache.t(kat), x + 16, y + 4, farbe, false);
			final String ziel = kat;
			klick(x, y, b, 16, () -> {
				if (!kategorie.equals(ziel)) tabSeit = System.currentTimeMillis();
				kategorie = ziel;
				scroll = 0;
			}, false);
			x += b + katAbstand(enge);
		}
	}

	// ============================================================ Freunde

	private boolean istFreund(String name) {
		return cfg().freunde.stream().anyMatch(f -> f.equalsIgnoreCase(name));
	}

	private void freundHinzufuegen(String name) {
		String n = name.trim();
		if (!n.matches("[A-Za-z0-9_]{2,16}")) {
			melde("Ungültiger Name – 2 bis 16 Zeichen, nur Buchstaben, Zahlen und _");
			return;
		}
		if (istFreund(n)) {
			melde(n + " ist schon dein Freund");
			return;
		}
		cfg().freunde.add(n);
		freundFeld.setValue("");
		speichern();
		melde("♥ " + n + " ist jetzt dein Freund");
	}

	/** Freunde-Liste: hinzufügen, online sehen, anschreiben, entfernen – und Spieler vom Server übernehmen. */
	private int freunde(GuiGraphics g, int mx, int my, int x, int y, int b) {
		BambusConfig c = cfg();
		ClientPacketListener verbindung = minecraft.getConnection();
		int zy = y;

		abschnitt(g, "FREUND HINZUFÜGEN", x, zy);
		zy += 12;
		int feldB = Math.min(160, b - 90);
		freundFeld.setBordered(!neu());
		if (neu()) {   // rundes Feld, das Eingabefeld selbst ohne Rahmen
			float r = MenüStil.clean() ? 7 : Ui.radiusKlein();
			boolean fokus = freundFeld.isFocused();
			Ui.rund(g, x, zy - 1, feldB, 16, r, fokus ? 0x26FFFFFF : 0x14FFFFFF);
			Ui.rundRand(g, x, zy - 1, feldB, 16, r, 1, fokus ? Farben.alpha(Ui.akzent(), 170) : Ui.rand(0));
			Ui.icon(g, "person", x + 5, zy + 3, 8, Ui.leise());
			freundFeld.setX(x + 17);
			freundFeld.setY(zy + 3);
			freundFeld.setWidth(feldB - 20);
		} else {
			freundFeld.setX(x);
			freundFeld.setY(zy);
			freundFeld.setWidth(feldB);
		}
		freundFeld.setVisible(zy >= iy && zy + 14 <= iy + ih);   // scrollt mit – nur ganz sichtbar zeigen
		kleinKnopf(g, mx, my, "+ HINZUFÜGEN", x + feldB + 4, zy, 76, () -> freundHinzufuegen(freundFeld.getValue()));
		zy += 24;

		// Online zuerst, dann nach Namen
		List<String> liste = new ArrayList<>(c.freunde);
		liste.sort(java.util.Comparator.<String, Boolean>comparing(f -> verbindung == null || verbindung.getPlayerInfo(f) == null)
				.thenComparing(String.CASE_INSENSITIVE_ORDER));
		long online = liste.stream().filter(f -> verbindung != null && verbindung.getPlayerInfo(f) != null).count();
		abschnitt(g, "MEINE FREUNDE", x, zy);
		String zahl = liste.size() + (liste.size() == 1 ? " Freund" : " Freunde") + (verbindung != null ? " · " + online + " online" : "");
		Neon.text(g, font, zahl, x + (int) (font.width(Sprache.t("MEINE FREUNDE")) * 0.75f) + 8, zy, 0.75f, Farben.GRAU, false);
		zy += 12;

		if (liste.isEmpty() && neu()) {
			Ui.karte(g, x, zy, b, 30, 0);
			Ui.icon(g, "freunde", x + 9, zy + 9, 12, Ui.leise());
			Ui.text(g, font, "Noch keine Freunde", x + 28, zy + 6, 1f, Ui.text());
			Ui.text(g, font, "Namen oben eintippen oder unten einen Spieler vom Server übernehmen.", x + 28, zy + 18, 0.6f, Ui.leise());
			zy += 36;
		} else if (liste.isEmpty()) {
			Neon.flaeche(g, x, zy, b, 30, Farben.KARTE);
			Neon.rahmen(g, x, zy, b, 30, Farben.LINIE);
			Symbole.zeichne(g, "person", x + 8, zy + 11, 1, Farben.GRAU);
			g.drawString(font, Sprache.t("Noch keine Freunde"), x + 24, zy + 6, Farben.WEISS, false);
			Neon.text(g, font, "Namen oben eintippen oder unten einen Spieler vom Server übernehmen.", x + 24, zy + 18, 0.6f, Farben.GRAU, false);
			zy += 36;
		} else {
			int spalten = b >= 300 ? 2 : 1;
			int kb = (b - (spalten - 1) * 6) / spalten, kh = 28;
			for (int i = 0; i < liste.size(); i++) {
				String f = liste.get(i);
				int kx = x + (i % spalten) * (kb + 6), ky = zy + (i / spalten) * (kh + 4);
				freundKarte(g, mx, my, f, verbindung == null ? null : verbindung.getPlayerInfo(f), kx, ky, kb, kh);
			}
			zy += (liste.size() + spalten - 1) / spalten * (kh + 4) + 4;
		}

		// Spieler auf dem aktuellen Server mit einem Klick übernehmen
		if (verbindung != null) {
			String ich = minecraft.player == null ? "" : minecraft.player.getName().getString();
			List<String> andere = new ArrayList<>();
			for (PlayerInfo info : verbindung.getOnlinePlayers()) {
				String n = info.getProfile().name();
				if (n != null && n.matches("[A-Za-z0-9_]{2,16}") && !n.equalsIgnoreCase(ich) && !istFreund(n)) andere.add(n);
			}
			andere.sort(String.CASE_INSENSITIVE_ORDER);
			abschnitt(g, "SPIELER AUF DIESEM SERVER", x, zy);
			zy += 12;
			if (andere.isEmpty()) {
				Neon.text(g, font, "Gerade niemand sonst hier.", x, zy + 2, 0.75f, Farben.GRAU, false);
				zy += 14;
			} else {
				int fx = x, max = 60;
				for (String n : andere.subList(0, Math.min(max, andere.size()))) {
					int fb = font.width(Sprache.t(n)) + 20;
					if (fx + fb > x + b) {
						fx = x;
						zy += 16;
					}
					boolean hover = imInhalt(mx, my) && Neon.ueber(mx, my, fx, zy, fb, 13);
					g.fill(fx, zy, fx + fb, zy + 13, hover ? Farben.alpha(Farben.NEON, 60) : Farben.KARTE);
					g.drawString(font, Sprache.t("+"), fx + 4, zy + 3, Farben.NEON, false);
					g.drawString(font, Sprache.t(n), fx + 14, zy + 3, hover ? Farben.WEISS : 0xFFC8D2DE, false);
					klick(fx, zy, fb, 13, () -> freundHinzufuegen(n), true);
					fx += fb + 4;
				}
				zy += 16;
				if (andere.size() > max) {
					Neon.text(g, font, "… und " + (andere.size() - max) + " weitere – Namen oben eintippen", x, zy, 0.6f, Farben.GRAU, false);
					zy += 10;
				}
			}
			zy += 8;
		}

		abschnitt(g, "EINSTELLUNGEN", x, zy);
		zy += 12;
		zy += karten(g, mx, my, List.of(
				new Karte("Online-Hinweis", "Meldung, wenn ein Freund auf deinen Server kommt", () -> c.freundHinweis,
						() -> c.freundHinweis = !c.freundHinweis, Farben.NEON_CYAN),
				new Karte("Freunde schützen", "Du kannst Freunde nicht aus Versehen schlagen", () -> c.freundSchutz,
						() -> c.freundSchutz = !c.freundSchutz, Farben.NEON_PINK)),
				x, zy, b, b >= 360 ? 2 : 1);
		return zy - y;
	}

	private void freundKarte(GuiGraphics g, int mx, int my, String f, PlayerInfo info, int x, int y, int b, int h) {
		boolean online = info != null;
		boolean hover = imInhalt(mx, my) && Neon.ueber(mx, my, x, y, b, h);
		Neon.flaeche(g, x, y, b, h, hover ? Farben.KARTE_HOVER : Farben.KARTE);
		Neon.rahmen(g, x, y, b, h, online ? Farben.alpha(Farben.NEON, 140) : Farben.LINIE);
		g.fill(x, y + 3, x + 2, y + h - 3, online ? Farben.NEON : Farben.LINIE);

		// Kopf: echter Skin, wenn er hier ist – sonst ein Platzhalter
		if (online) {
			PlayerFaceRenderer.draw(g, info.getSkin(), x + 6, y + 6, 16);
		} else {
			g.fill(x + 6, y + 6, x + 22, y + 22, 0xFF1A2230);
			g.drawString(font, Sprache.t("?"), x + 12, y + 10, Farben.GRAU, false);
		}

		int rechts = x + b - 4;
		// ✕ entfernen (zweimal klicken)
		boolean frage = f.equals(entfernenFrage);
		String xText = frage ? "SICHER?" : "✕";
		int xb = frage ? 46 : 14;
		int xx = rechts - xb, by = y + (h - 14) / 2;
		boolean xHover = imInhalt(mx, my) && Neon.ueber(mx, my, xx, by, xb, 14);
		g.fill(xx, by, xx + xb, by + 14, frage ? Farben.alpha(0xFFFF4D6A, xHover ? 140 : 90) : xHover ? Farben.alpha(0xFFFF4D6A, 70) : 0x00000000);
		Neon.text(g, font, xText, xx + (xb - (int) (font.width(Sprache.t(xText)) * 0.75f)) / 2, by + 4, 0.75f,
				frage || xHover ? Farben.WEISS : Farben.GRAU, false);
		klick(xx, by, xb, 14, () -> {
			if (f.equals(entfernenFrage)) {
				cfg().freunde.removeIf(n -> n.equalsIgnoreCase(f));
				entfernenFrage = null;
				speichern();
				melde(f + " entfernt");
			} else {
				entfernenFrage = f;
			}
		}, true);
		rechts = xx - 4;

		// Nachricht schreiben (nur wenn er hier ist)
		if (online) {
			int nb = 52, nx = rechts - nb;
			kleinKnopf(g, mx, my, "NACHRICHT", nx, by, nb, () -> minecraft.setScreen(new ChatScreen("/msg " + f + " ", false)));
			rechts = nx - 4;
		}

		int tx = x + 28, platz = rechts - tx;
		String name = online ? info.getProfile().name() : f;
		g.drawString(font, Sprache.t(font.plainSubstrByWidth(Sprache.t(name), platz)), tx, y + 5, Farben.WEISS, false);
		String status;
		int farbe;
		if (online) {
			Player p = minecraft.level == null ? null : minecraft.level.players().stream()
					.filter(s -> s.getName().getString().equalsIgnoreCase(f)).findFirst().orElse(null);
			status = p != null && minecraft.player != null && p != minecraft.player
					? "● In der Nähe · " + Math.round(p.distanceTo(minecraft.player)) + " Blöcke"
					: "● Online · " + info.getLatency() + " ms";
			farbe = Farben.NEON;
		} else {
			status = minecraft.getConnection() == null ? "○ Offline – nicht verbunden" : "○ Nicht auf diesem Server";
			farbe = Farben.GRAU;
		}
		Neon.text(g, font, font.plainSubstrByWidth(Sprache.t(status), (int) (platz / 0.6f)), tx, y + 17, 0.6f, farbe, false);
	}

	/** MEHR: Design, Profile, Teilen, Tasten, Statistik und Extras. */
	private void sprache(BambusConfig c, int richtung) {
		c.sprache = de.bambus.client.Sprache.naechste(c.sprache, richtung);
		de.bambus.client.Sprache.geaendert();
		rebuildWidgets();   // Felder (z. B. Suche) mit neuem Platzhaltertext
	}

	private int mehr(GuiGraphics g, int mx, int my, int x, int y, int b) {
		BambusConfig c = cfg();
		int zy = y;
		int hb = (b - 6) / 2;

		abschnitt(g, "DESIGN", x, zy);
		zy += 12;
		auswahl(g, mx, my, "THEMA", Farben.THEMEN[Math.floorMod(c.thema, Farben.THEMEN.length)], x, zy, hb,
				() -> c.thema = Math.floorMod(c.thema - 1, Farben.THEMEN.length),
				() -> c.thema = Math.floorMod(c.thema + 1, Farben.THEMEN.length));
		zy += 22;
		MenüStil stil = MenüStil.von(c.menueStil);
		auswahl(g, mx, my, "MENÜ-STIL", stil.name, x, zy, hb,
				() -> c.menueStil = stil.naechster(-1).id,
				() -> c.menueStil = stil.naechster(1).id);
		Neon.text(g, font, stil.beschreibung, x + hb + 8, zy + 6, 0.6f, Farben.GRAU, false);
		zy += 22;
		Runnable designWechsel = () -> c.neuesDesign = !c.neuesDesign;
		auswahl(g, mx, my, "DESIGN", c.neuesDesign ? "Neu" : "Klassisch", x, zy, hb, designWechsel, designWechsel);
		Neon.text(g, font, "Hauptmenü · Pause-Menü · Mod-Menü · HUD", x + hb + 8, zy + 6, 0.6f, Farben.GRAU, false);
		zy += 22;
		auswahl(g, mx, my, "SPRACHE", de.bambus.client.Sprache.name(c.sprache), x, zy, hb,
				() -> sprache(c, -1), () -> sprache(c, 1));
		Neon.text(g, font, "Deutsch · English", x + hb + 8, zy + 6, 0.6f, Farben.GRAU, false);
		zy += 22;
		zy += karten(g, mx, my, List.of(
				new Karte("Farbverlauf", "HUD-Kästen mit Verlauf statt einer Farbe", () -> c.verlauf, () -> c.verlauf = !c.verlauf, Farben.NEON_CYAN),
				new Karte("Weiche Animationen", "Menü, Schalter und Tabs gleiten weich", () -> c.menueAnimation, () -> c.menueAnimation = !c.menueAnimation, Farben.NEON),
				new Karte("Benachrichtigungen", "Neon-Karten für Updates, Freunde, Screenshots", () -> c.hinweise, () -> c.hinweise = !c.hinweise, Farben.NEON_CYAN),
				new Karte("Menü-Hintergrund: " + MenüHintergrund.name(c.menueHintergrund), "Klicken zum Wechseln (wie im Launcher)", () -> true,
						() -> c.menueHintergrund = MenüHintergrund.naechste(c.menueHintergrund), Farben.NEON_CYAN),
				new Karte("Bambus-Ladebildschirm", "Eigener Ladebildschirm beim Betreten einer Welt", () -> c.ladebildschirm, () -> c.ladebildschirm = !c.ladebildschirm, Farben.NEON_PINK),
				new Karte("Bambus-Serverauswahl", "Serverliste mit Favoriten ★, Suche und Ping", () -> c.serverMenue, () -> c.serverMenue = !c.serverMenue, Farben.GELB),
				new Karte("Inventar sortieren: " + de.bambus.client.Sortieren.regelName(), "Knopf ⇅ neben Inventar und Truhe · klicken wechselt die Regel",
						() -> true, de.bambus.client.Sortieren::naechsteRegel, Farben.NEON)),
				x, zy, b, 2);

		Neon.text(g, font, "PROFILE", x, zy + 2, 0.75f, Farben.NEON, false);
		zy += 14;
		for (int i = 0; i < Profile.NAMEN.length; i++) {
			final int slot = i;
			int px0 = x + i * (b / 3);
			Neon.text(g, font, Profile.NAMEN[i] + (Profile.vorhanden(i) ? "" : " (leer)"), px0, zy + 4, 0.75f, Farben.WEISS, false);
			kleinKnopf(g, mx, my, "SPEICHERN", px0, zy + 13, 52, () -> melde(Profile.speichern(slot) ? "Profil „" + Profile.NAMEN[slot] + "“ gespeichert" : "Speichern fehlgeschlagen"));
			if (Profile.vorhanden(i)) {
				kleinKnopf(g, mx, my, "LADEN", px0 + 56, zy + 13, 40, () -> melde(Profile.laden(slot) ? "Profil „" + Profile.NAMEN[slot] + "“ geladen" : "Laden fehlgeschlagen"));
			}
		}
		zy += 36;
		// Server-Profil: dieses Profil automatisch laden, sobald man diesen Server betritt
		String adresse = Profile.serverAdresse(minecraft);
		if (adresse != null) {
			int fest = Profile.fuerServer(adresse);
			for (int i = 0; i < Profile.NAMEN.length; i++) {
				if (!Profile.vorhanden(i)) continue;
				final int slot = i;
				int px0 = x + i * (b / 3);
				boolean an = fest == slot;
				kleinKnopf(g, mx, my, (an ? "✔ " : "") + "AUTO HIER", px0, zy - 8, 96, () -> {
					Profile.zuordnen(adresse, an ? -1 : slot);
					melde(an ? "Kein Auto-Profil mehr für " + adresse
							: "„" + Profile.NAMEN[slot] + "“ lädt jetzt automatisch auf " + adresse);
				});
			}
			zy += 16;
		}

		abschnitt(g, "TEILEN & STEUERUNG", x, zy);
		zy += 12;
		kleinKnopf(g, mx, my, "EINSTELLUNGS-CODE", x, zy, 124, () -> minecraft.setScreen(new EinstellungsCodeScreen(this)));
		kleinKnopf(g, mx, my, "TASTENBELEGUNG", x + 128, zy, 84, () ->
				minecraft.setScreen(new KeyBindsScreen(this, minecraft.options)));
		zy += 22;
		if (!meldung.isEmpty() && System.currentTimeMillis() - meldungZeit < 4000) {
			Neon.text(g, font, meldung, x, zy, 0.75f, Farben.NEON_CYAN, false);
		}
		zy += 12;

		abschnitt(g, "STATISTIK", x, zy);
		zy += 12;
		Statistik.Daten d = Statistik.daten;
		String[][] werte = {
				{"Kills", String.valueOf(d.kills)}, {"davon Spieler", String.valueOf(d.killsSpieler)},
				{"Tode", String.valueOf(d.tode)}, {"K/D", Statistik.kd()},
				{"Beste Combo", String.valueOf(d.besteCombo)}, {"Spielzeit", Statistik.spielzeit()}};
		for (int i = 0; i < werte.length; i++) {
			int wx = x + (i % 3) * (b / 3), wy = zy + (i / 3) * 22;
			g.fill(wx, wy, wx + b / 3 - 6, wy + 19, Farben.KARTE);
			Neon.text(g, font, werte[i][0].toUpperCase(), wx + 5, wy + 3, 0.6f, Farben.GRAU, false);
			g.drawString(font, Sprache.t(werte[i][1]), wx + 5, wy + 10, Farben.WEISS, false);
		}
		zy += 48;
		zy = extras(g, mx, my, x, zy, b);
		return zy - y;
	}

	private static final String[][] SERVER = {
			{"Hypixel", "mc.hypixel.net", "Minispiele, SkyBlock, Bedwars"},
			{"GommeHD.net", "gommehd.net", "Deutsch · Bedwars, SkyWars"},
			{"GrieferGames", "griefergames.net", "Deutsch · Citybuild"},
			{"Minemen Club", "eu.minemen.club", "PvP-Training · Practice"},
	};

	/** Extras (Screenshots, Auto-Screenshot, Discord) und empfohlene Server. */
	private int extras(GuiGraphics g, int mx, int my, int x, int zy, int b) {
		BambusConfig c = cfg();
		abschnitt(g, "EXTRAS", x, zy);
		zy += 12;
		String discordText = DiscordStatus.moeglich() ? "Zeigt in Discord „Spielt Bambus Client“" : "Braucht eine Discord-App-ID (siehe Anleitung)";
		zy += karten(g, mx, my, List.of(
				new Karte("Auto-Screenshot", "Screenshot bei jedem Spieler-Kill", () -> c.autoScreenshot, () -> c.autoScreenshot = !c.autoScreenshot, Farben.NEON_CYAN),
				new Karte("Discord-Status", discordText, () -> c.discordAn, () -> c.discordAn = !c.discordAn, Farben.NEON_PINK),
				new Karte("Bambus-Helfer", "Hilfe-Chat bei Rechts-Shift anbieten", () -> c.helferAn, () -> c.helferAn = !c.helferAn, Farben.NEON)),
				x, zy, b, 2);
		kleinKnopf(g, mx, my, "SCREENSHOTS ANSEHEN", x, zy, 110, () -> minecraft.setScreen(new ScreenshotScreen(this)));
		kleinKnopf(g, mx, my, "RESSOURCENPAKETE", x + 114, zy, 100, () ->
				minecraft.setScreen(new net.minecraft.client.gui.screens.options.OptionsScreen(this, minecraft.options)));
		zy += 24;

		abschnitt(g, "EMPFOHLENE SERVER", x, zy);
		zy += 12;
		for (String[] sv : SERVER) {
			g.fill(x, zy, x + b - 6, zy + 18, Farben.KARTE);
			g.drawString(font, Sprache.t(sv[0]), x + 6, zy + 5, Farben.WEISS, false);
			Neon.text(g, font, sv[1] + " · " + sv[2], x + 10 + font.width(Sprache.t(sv[0])), zy + 7, 0.6f, Farben.GRAU, false);
			kleinKnopf(g, mx, my, "+ LISTE", x + b - 62, zy + 2, 54, () -> {
				net.minecraft.client.multiplayer.ServerList liste = new net.minecraft.client.multiplayer.ServerList(minecraft);
				liste.load();
				if (liste.get(sv[1]) == null) {
					liste.add(new net.minecraft.client.multiplayer.ServerData(sv[0], sv[1],
							net.minecraft.client.multiplayer.ServerData.Type.OTHER), false);
					liste.save();
					melde(sv[0] + " steht jetzt in deiner Serverliste");
				} else {
					melde(sv[0] + " ist schon in deiner Serverliste");
				}
			});
			zy += 21;
		}
		return zy + 4;
	}

	/** Zeile „NAME   ‹ Wert ›“ mit zwei Pfeilen. */
	private void auswahl(GuiGraphics g, int mx, int my, String name, String wert, int x, int y, int b,
						 Runnable links, Runnable rechts) {
		int wx = x + 44;
		int wb = Math.min(b - 44, 150);
		if (neu()) {
			auswahlNeu(g, mx, my, name, wert, x, y, wx, wb, links, rechts);
			return;
		}
		Neon.text(g, font, name, x, y + 5, 0.75f, Farben.GRAU, false);
		g.fill(wx, y, wx + wb, y + 16, Farben.KARTE);
		g.renderOutline(wx, y, wb, 16, Farben.LINIE);

		boolean hl = imInhalt(mx, my) && Neon.ueber(mx, my, wx, y, 16, 16);
		boolean hr = imInhalt(mx, my) && Neon.ueber(mx, my, wx + wb - 16, y, 16, 16);
		g.drawString(font, Sprache.t("‹"), wx + 6, y + 4, hl ? Farben.NEON : Farben.GRAU, false);
		g.drawString(font, Sprache.t("›"), wx + wb - 10, y + 4, hr ? Farben.NEON : Farben.GRAU, false);
		String w = font.plainSubstrByWidth(Sprache.t(wert), wb - 36);
		g.drawString(font, Sprache.t(w), wx + (wb - font.width(Sprache.t(w))) / 2, y + 4, Farben.WEISS, false);

		klick(wx, y, 16, 16, () -> {
			links.run();
			speichern();
		}, true);
		klick(wx + wb - 16, y, 16, 16, () -> {
			rechts.run();
			speichern();
		}, true);
	}

	private void auswahlNeu(GuiGraphics g, int mx, int my, String name, String wert, int x, int y, int wx, int wb,
							Runnable links, Runnable rechts) {
		Ui.text(g, font, name, x, y + 5, 0.75f, Ui.leise());
		float r = Ui.radiusKlein();
		Ui.rund(g, wx, y, wb, 16, r, 0x14FFFFFF);
		Ui.rundRand(g, wx, y, wb, 16, r, 1, Ui.rand(0));
		boolean hl = imInhalt(mx, my) && Neon.ueber(mx, my, wx, y, 16, 16);
		boolean hr = imInhalt(mx, my) && Neon.ueber(mx, my, wx + wb - 16, y, 16, 16);
		float l = Ui.weich("auswahl-l:" + name, hl), rr = Ui.weich("auswahl-r:" + name, hr);
		if (l > 0.01f) Ui.rund(g, wx, y, 16, 16, r, Farben.alpha(0xFFFFFFFF, Math.round(26 * l)));
		if (rr > 0.01f) Ui.rund(g, wx + wb - 16, y, 16, 16, r, Farben.alpha(0xFFFFFFFF, Math.round(26 * rr)));
		Ui.icon(g, "links", wx + 4, y + 4, 8, Ui.mische(Ui.leise(), Ui.akzentText(), l));
		Ui.icon(g, "rechts", wx + wb - 12, y + 4, 8, Ui.mische(Ui.leise(), Ui.akzentText(), rr));
		String w = Ui.kuerzen(font, Sprache.t(wert), 1f, wb - 36);
		Ui.textMitte(g, font, w, wx + wb / 2f, y + 4.5f, 1f, Ui.text());
		klick(wx, y, 16, 16, () -> {
			links.run();
			speichern();
		}, true);
		klick(wx + wb - 16, y, 16, 16, () -> {
			rechts.run();
			speichern();
		}, true);
	}

	/** Überschrift eines Abschnitts im Inhalt. */
	private void abschnitt(GuiGraphics g, String text, int x, int y) {
		if (neu()) {
			Ui.text(g, font, text, x, y, 0.75f, MenüStil.clean() ? Ui.leise() : Ui.akzent());
		} else {
			Neon.text(g, font, text, x, y, 0.75f, Farben.NEON, false);
		}
	}

	private void kleinKnopf(GuiGraphics g, int mx, int my, String text, int x, int y, int b, Runnable aktion) {
		boolean hover = imInhalt(mx, my) && Neon.ueber(mx, my, x, y, b, 15);
		if (neu()) {
			float h = Ui.weich("klein:" + text + ":" + x + ":" + y, hover);
			Ui.rund(g, x, y, b, 15, Ui.radiusKlein(), Ui.karte(h));
			Ui.rundRand(g, x, y, b, 15, Ui.radiusKlein(), 1, Ui.rand(h));
			Ui.textMitte(g, font, Ui.kuerzen(font, Sprache.t(text), 0.6f, b - 6), x + b / 2f, y + 5, 0.6f, Ui.mische(Ui.leise(), Ui.text(), h));
			klick(x, y, b, 15, aktion, true);
			return;
		}
		Neon.flaeche(g, x, y, b, 15, hover ? Farben.KARTE_HOVER : Farben.KARTE);
		Neon.rahmen(g, x, y, b, 15, hover ? Farben.NEON_PINK : Farben.LINIE);
		int tb = (int) (font.width(Sprache.t(text)) * 0.6f);
		Neon.text(g, font, text, x + (b - tb) / 2, y + 5, 0.6f, hover ? Farben.WEISS : Farben.GRAU, false);
		klick(x, y, b, 15, aktion, true);
	}

	private void vorschauBox(GuiGraphics g, int x, int y, int b, int h) {
		if (neu()) {
			Ui.rund(g, x, y, b, h, Ui.radiusKlein(), 0x40000000);
			Ui.rundRand(g, x, y, b, h, Ui.radiusKlein(), 1, Ui.rand(0));
			return;
		}
		if (MenüStil.bambus()) {
			g.fillGradient(x, y, x + b, y + h, 0xFF0B1626, 0xFF050A10);
		} else {
			Neon.flaeche(g, x, y, b, h, Farben.KARTE);
		}
		Neon.gitter(g, x, y, b, h, 12, Farben.alpha(Farben.NEON_CYAN, 14));
		Neon.ecken(g, x, y, b, h, 8, Farben.NEON_CYAN);
	}

	// ------------------------------------------------------------- Knöpfe

	private void knopf(GuiGraphics g, int mx, int my, String text, int x, int y, int b, int h,
					   boolean voll, boolean aktiv, Runnable aktion) {
		if (neu()) {
			knopfNeu(g, mx, my, text, null, voll ? Ui.Art.HAUPT : Ui.Art.NORMAL, x, y, b, h, aktiv, aktion);
			return;
		}
		boolean hover = aktiv && Neon.ueber(mx, my, x, y, b, h);
		if (!aktiv) {
			Neon.flaeche(g, x, y, b, h, Farben.KARTE);
			Neon.rahmen(g, x, y, b, h, Farben.LINIE);
		} else if (voll) {
			Neon.flaeche(g, x, y, b, h, hover ? Farben.mische(Farben.NEON, 0xFFFFFFFF, 0.35f) : Farben.NEON);
			if (hover && MenüStil.bambus()) {
				Neon.leuchtRahmen(g, x, y, b, h, Farben.NEON, 1f);
			}
		} else {
			Neon.flaeche(g, x, y, b, h, hover ? Farben.alpha(Farben.NEON, 30) : Farben.KARTE);
			Neon.rahmen(g, x, y, b, h, hover ? Farben.NEON : Farben.alpha(Farben.NEON, 120));
		}
		int farbe = !aktiv ? Farben.GRAU : voll ? Farben.SCHWARZ : Farben.NEON;
		g.drawString(font, Sprache.t(text), x + (b - font.width(Sprache.t(text))) / 2, y + (h - 8) / 2, farbe, false);
		if (aktiv) {
			klick(x, y, b, h, aktion, false);
		}
	}

	// ============================================================ Eingabe

	private void klick(int x, int y, int b, int h, Runnable aktion, boolean imInhalt) {
		bereiche.add(new Bereich(x, y, b, h, aktion, imInhalt, null));
	}

	private boolean imInhalt(double mx, double my) {
		return Neon.ueber(mx, my, ix, iy, ib, ih);
	}

	private void klickGeraeusch() {
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doppelt) {
		boolean rechts = e.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
		if (e.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT || rechts) {
			// rückwärts, damit oben liegende Bereiche zuerst drankommen
			for (int i = bereiche.size() - 1; i >= 0; i--) {
				Bereich b = bereiche.get(i);
				Runnable aktion = rechts ? b.rechts() : b.aktion();
				if (aktion == null || (b.imInhalt() && !imInhalt(e.x(), e.y()))) {
					continue;
				}
				if (Neon.ueber(e.x(), e.y(), b.x(), b.y(), b.b(), b.h())) {
					klickGeraeusch();
					aktion.run();
					return true;
				}
			}
		}
		if (einstellungsZiel != null) {   // Klick neben das Fenster schließt es
			einstellungsZiel = null;
			return true;
		}
		return super.mouseClicked(e, doppelt);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertikal) {
		if (einstellungsZiel != null) {
			int[] l = einstellungsListe;
			if (Neon.ueber(mx, my, l[0], l[1], l[2], l[3])) {
				einstellungsScroll -= (int) (vertikal * 20);   // begrenzt wird beim Zeichnen
			}
			return true;
		}
		if (imInhalt(mx, my)) {
			scroll -= (int) (vertikal * 18);
			scroll = Math.max(0, Math.min(scroll, Math.max(0, inhaltHoehe - ih)));
			return true;
		}
		return super.mouseScrolled(mx, my, horizontal, vertikal);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (tab == Tab.FREUNDE && freundFeld.isVisible() && freundFeld.isFocused()
				&& (e.key() == InputConstants.KEY_RETURN || e.key() == InputConstants.KEY_NUMPADENTER)) {
			freundHinzufuegen(freundFeld.getValue());   // Enter im Namensfeld fügt hinzu
			return true;
		}
		if (einstellungsZiel != null && (e.key() == InputConstants.KEY_ESCAPE || e.key() == InputConstants.KEY_TAB)) {
			einstellungsZiel = null;   // ESC/Tab schließt erst das Einstellungsfenster
			return true;
		}
		if (e.key() == InputConstants.KEY_TAB) {
			Tab[] alle = Tab.values();
			int richtung = (e.modifiers() & 1) != 0 ? -1 : 1; // Shift+Tab = zurück
			Tab neu = alle[Math.floorMod(tab.ordinal() + richtung, alle.length)];
			while (neu.eigenesFenster()) neu = alle[Math.floorMod(neu.ordinal() + richtung, alle.length)];
			wechsle(neu);
			klickGeraeusch();
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public void onClose() {
		if (cfg().menueAnimation && schliessSeit == 0) {
			schliessSeit = System.currentTimeMillis();   // erst ausblenden, dann schließen (siehe render)
			return;
		}
		if (schliessSeit == 0 || !cfg().menueAnimation) {
			speichern();
			minecraft.setScreen(eltern);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
