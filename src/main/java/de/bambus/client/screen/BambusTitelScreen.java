package de.bambus.client.screen;

import de.bambus.client.BambusClient;
import de.bambus.client.Blätter;
import de.bambus.client.Farben;
import de.bambus.client.Musik;
import de.bambus.client.Sprache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Das Bambus-Hauptmenü: ersetzt den Minecraft-Titelbildschirm.
 *
 * <p>Oben Logo, Bereiche (Spielen · Garderobe · Mod-Menü · Quests) und Einstellungen/Beenden.
 * Rechts unten das Spielen-Feld: Einzelspieler oder Mehrspieler wählen, die zuletzt gespielte Welt bzw. der
 * zuletzt besuchte Server steht schon bereit – ein Klick auf „Spielen“ (oder Enter) startet.
 * Links unten dein Profil und – wenn Musik läuft – der aktuelle Song.</p>
 *
 * <p>Über „Minecraft-Menü“ kommt man jederzeit zum normalen Titelbildschirm.</p>
 */
public class BambusTitelScreen extends Screen {

	/** Wenn true, ersetzt der Client den normalen Titelbildschirm in dieser Sitzung nicht mehr. */
	public static boolean vanillaGewuenscht = false;

	/** Design-Schalter: neues oder klassisches Design wählen, speichern und das passende Hauptmenü zeigen. */
	public static void designWechseln(boolean neu) {
		BambusClient.config.neuesDesign = neu;
		BambusClient.config.speichern();
		Minecraft.getInstance().setScreen(neu ? new BambusTitelScreen() : new KlassischerTitelScreen());
	}

	private record Segment(float x, float y, float tempo, float groesse, int farbe) {}

	private final List<Segment> segmente = new ArrayList<>();
	private final long start = System.currentTimeMillis();
	private final Ui.Ziele ziele = new Ui.Ziele();
	private final Schnellstart schnell = new Schnellstart();
	/** Gewählter Eintrag je Modus (Index in der Liste). */
	private int wahlWelt, wahlServer;

	public BambusTitelScreen() {
		super(Component.literal(Sprache.t("Bambus Client")));
		Random r = new Random(7);
		for (int i = 0; i < 26; i++) {
			int farbe = r.nextInt(5) == 0 ? Farben.NEON_CYAN : r.nextInt(7) == 0 ? Farben.NEON_PINK : Farben.NEON;
			segmente.add(new Segment(r.nextFloat(), r.nextFloat(), 0.012f + r.nextFloat() * 0.03f, 2 + r.nextFloat() * 4, farbe));
		}
	}

	@Override
	protected void init() {
		if ("bambuswald".equals(BambusClient.config.menueHintergrund)) WaldPanorama.vorladen();
		schnell.laden();
	}

	@Override
	public void tick() {
		schnell.tick();
	}

	@Override
	public void removed() {
		schnell.schliessen();
	}

	/** Öffnet die Mod-Liste von Mod Menu (über dessen öffentliche API, ohne feste Abhängigkeit). */
	private void oeffneModMenu() {
		try {
			Class<?> api = Class.forName("com.terraformersmc.modmenu.api.ModMenuApi");
			Object screen = api.getMethod("createModsScreen", Screen.class).invoke(null, this);
			minecraft.setScreen((Screen) screen);
		} catch (Throwable t) {
			BambusClient.LOGGER.warn("Mod Menu konnte nicht geöffnet werden: {}", t.toString());
		}
	}

	private float zeit() {
		return (System.currentTimeMillis() - start) / 1000f;
	}

	private boolean mehrspieler() {
		return BambusClient.config.startMehrspieler;
	}

	private List<Schnellstart.Eintrag> eintraege() {
		return mehrspieler() ? schnell.server() : schnell.welten();
	}

	private Schnellstart.Eintrag gewaehlt() {
		List<Schnellstart.Eintrag> l = eintraege();
		if (l.isEmpty()) return null;
		int i = mehrspieler() ? wahlServer : wahlWelt;
		return l.get(Math.max(0, Math.min(i, l.size() - 1)));
	}

	private void waehle(int i) {
		if (mehrspieler()) wahlServer = i;
		else wahlWelt = i;
	}

	private void modus(boolean mehr) {
		if (mehr == mehrspieler()) return;
		BambusClient.config.startMehrspieler = mehr;
		BambusClient.config.speichern();
	}

	private void spielen() {
		Schnellstart.Eintrag e = gewaehlt();
		if (e != null) {
			schnell.starten(e, this);
		} else {
			alle();
		}
	}

	private void alle() {
		minecraft.setScreen(mehrspieler() ? new JoinMultiplayerScreen(this) : new SelectWorldScreen(this));
	}

	// ============================================================ Zeichnen

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		MenüStil.anwenden();
		float t = zeit();
		if (MenüHintergrund.zeichne(g, font, BambusClient.config.menueHintergrund, width, height, t)) {
			g.fillGradient(0, 0, width, height / 5, 0x90000000, 0x00000000);
			return;   // anderer Hintergrund gewählt (Launcher-Einstellungen oder Bambus-Menü)
		}
		// Himmel: dunkler Verlauf
		g.fillGradient(0, 0, width, height, 0xFF03060C, 0xFF0A0418);
		int horizont = (int) (height * 0.62f);

		// Neon-Sonne hinter dem Horizont
		int sx = width * 3 / 4;
		int sr = Math.min(width, height) / 5;
		for (int y = -sr; y < 0; y += 2) {
			float k = (float) Math.sqrt(Math.max(0, sr * sr - y * y));
			float p = (y + sr) / (float) sr;            // 0 oben .. 1 Horizont
			if (p > 0.45f && ((int) ((y + t * 8) / 3) & 3) == 0) {
				continue;                                 // Synthwave-Streifen
			}
			int farbe = mischen(Farben.NEON_PINK, 0xFFFFD54A, 1 - p);
			g.fill((int) (sx - k), horizont + y, (int) (sx + k), horizont + y + 2, Farben.alpha(farbe, 150));
		}
		g.fill(0, horizont - 1, width, horizont + 1, Farben.alpha(Farben.NEON_PINK, 200));

		// Boden: perspektivisches Gitter, das auf dich zufährt
		g.fill(0, horizont + 1, width, height, 0xFF05030C);
		float lauf = (t * 0.6f) % 1f;
		for (int i = 0; i < 18; i++) {
			float z = (i + 1 - lauf);                      // 0.x .. 18
			int y = horizont + (int) ((height - horizont) * 1.6f / (z + 0.6f));
			if (y > height || y <= horizont) {
				continue;
			}
			int al = (int) Mth.clamp(220 - z * 11, 30, 220);
			g.fill(0, y, width, y + 1, Farben.alpha(Farben.NEON, al));
		}
		int mitte = width / 2;
		for (int i = -14; i <= 14; i++) {
			for (int y = horizont + 1; y < height; y += 2) {
				float p = (y - horizont) / (float) (height - horizont);
				int x = mitte + (int) (i * 30 * (0.08f + p * 2.4f));
				if (x < -2 || x > width + 2) {
					continue;
				}
				g.fill(x, y, x + 1, y + 2, Farben.alpha(Farben.NEON_CYAN, (int) (40 + 120 * p)));
			}
		}

		// Fliegende Bambus-Segmente
		for (Segment s : segmente) {
			float y = (s.y() - t * s.tempo()) % 1f;
			if (y < 0) {
				y += 1;
			}
			int x = (int) (s.x() * width + Mth.sin(t * 0.7f + s.x() * 20) * 6);
			int py = (int) (y * horizont);
			int b = (int) s.groesse();
			int h = b * 4;
			g.fill(x - 1, py - 1, x + b + 1, py + h + 1, Farben.alpha(s.farbe(), 30));
			g.fill(x, py, x + b, py + h, Farben.alpha(s.farbe(), 120));
			g.fill(x, py + h / 2, x + b, py + h / 2 + 1, Farben.alpha(0xFF000000, 120));
		}
		// leichte Vignette
		g.fillGradient(0, 0, width, height / 5, 0x90000000, 0x00000000);
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		super.render(g, mx, my, delta);
		ziele.leeren();
		float t = zeit();
		// unten etwas dunkler, damit Karten und Text auf jedem Hintergrund lesbar sind
		g.fillGradient(0, height / 2, width, height, 0x00000000, Math.round(160 * Ui.rein(t, 0, 0.6f)) << 24);

		oberleiste(g, mx, my, t);
		spielenFeld(g, mx, my, t);
		linksUnten(g, mx, my, t);
		fuss(g, mx, my, t);
		Ui.deck = 1f;
	}

	/** Oben: Logo, Bereiche, Einstellungen und Beenden. */
	private void oberleiste(GuiGraphics g, int mx, int my, float t) {
		float k = Ui.rein(t, 0.05f, 0.4f);
		Ui.deck = k;
		float y = 12 - (1 - k) * 10;
		int rand = width < 480 ? 10 : 16;

		// Logo und Schriftzug
		Neon.logo(g, rand, Math.round(y), 22);
		float wx = rand + Neon.logoBreite(22) + 7;
		int farbe = MenüStil.bambus() ? Farben.NEON : Ui.text();
		String marke = MenüStil.kompakt() ? "BAMBUS" : "Bambus";
		Ui.text(g, font, marke, wx, y + 3, 1.45f, farbe);
		float markeB = Ui.breite(font, marke, 1.45f);
		Ui.text(g, font, MenüStil.kompakt() ? "CLIENT" : "Client", wx + markeB + 4, y + 9, 0.75f, Ui.leise());
		float logoEnde = wx + markeB + 4 + Ui.breite(font, "Client", 0.75f);

		// Bereiche in der Mitte
		String[][] tabs = {{"Spielen", "spiel"}, {"Garderobe", "garderobe"}, {"Mod-Menü", "werkzeug"}, {"Quests", "pokal"}};
		Runnable[] aktionen = {
				null,
				() -> minecraft.setScreen(new GarderobeScreen(this)),
				() -> minecraft.setScreen(new BambusMenuScreen(this)),
				() -> minecraft.setScreen(new QuestScreen(this)),
		};
		int knoepfeB = 2 * 24 + 6;
		boolean schmal = Ui.tabBreite(font, tabs, false) > width - 2 * Math.max(logoEnde, knoepfeB + rand) - 16;
		int tb = Ui.tabBreite(font, tabs, schmal);
		float tx = (width - tb) / 2f;
		if (tx < logoEnde + 8) tx = logoEnde + 8;   // auf sehr schmalen Fenstern rechts vom Logo
		Ui.tabLeiste(g, font, ziele, mx, my, tx, y + 1, tabs, 0, aktionen, "titel:tab", schmal);

		// rechts: Einstellungen und Beenden
		float bx = width - rand - 24;
		Ui.symbolKnopf(g, ziele, mx, my, bx, y, 24, "beenden", Ui.ROT, "titel:beenden", () -> minecraft.stop());
		Ui.symbolKnopf(g, ziele, mx, my, bx - 30, y, 24, "einstellungen", Ui.akzentText(), "titel:optionen",
				() -> minecraft.setScreen(new OptionsScreen(this, minecraft.options)));
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("modmenu")) {
			Ui.symbolKnopf(g, ziele, mx, my, bx - 60, y, 24, "mods", Ui.akzentText(), "titel:mods", this::oeffneModMenu);
		}
	}

	/** Rechts unten: Modus, Auswahl, Spielen, zuletzt gespielt. */
	private void spielenFeld(GuiGraphics g, int mx, int my, float t) {
		int rand = width < 480 ? 10 : 16;
		int b = Math.max(170, Math.min(224, Math.round(width * 0.36f)));
		float x = width - rand - b;
		int hModus = 22, hKarte = 48, hSpielen = 32, hZuletzt = 24, abst = 6;
		float unten = height - 26;
		float y = unten - (hModus + hKarte + hSpielen + hZuletzt + 3 * abst);

		// Modus: Einzelspieler | Mehrspieler
		float k = Ui.rein(t, 0.12f, 0.4f);
		Ui.deck = k;
		float yy = y + (1 - k) * 16;
		Ui.karte(g, x, yy, b, hModus, 0);
		float halb = (b - 6) / 2f;
		float m = Anim.zu("titel:modus", mehrspieler() ? 1f : 0f, Anim.GLEITEN * 0.8f);
		int markierung = MenüStil.clean() ? 0x2EFFFFFF : MenüStil.kompakt() ? 0xFF1C1E22 : Farben.alpha(Ui.akzent(), 46);
		Ui.rund(g, x + 3 + m * halb, yy + 3, halb, hModus - 6, Ui.radiusKlein() - 1, markierung);
		String[][] modi = {{"Einzelspieler", "welt"}, {"Mehrspieler", "server"}};
		for (int i = 0; i < 2; i++) {
			boolean an = (i == 1) == mehrspieler();
			float hx = x + 3 + i * halb;
			boolean ueber = Neon.ueber(mx, my, Math.round(hx), Math.round(yy), Math.round(halb), hModus);
			float hv = Ui.weich("titel:modus" + i, ueber);
			int farbe = an ? Ui.text() : Anim.mische(Ui.leise(), Ui.text(), hv);
			String text = Ui.label(modi[i][0]);
			float gr = 0.8f;
			float inhalt = 9 + 5 + Ui.breite(font, text, gr);
			float sx = hx + (halb - inhalt) / 2f;
			Ui.icon(g, modi[i][1], sx, yy + (hModus - 9) / 2f, 9, an ? Ui.akzentText() : farbe);
			Ui.text(g, font, text, sx + 14, yy + (hModus - 6) / 2f, gr, farbe);
			boolean mehr = i == 1;
			ziele.add("modus" + i, hx, yy, halb, hModus, () -> modus(mehr));
		}
		y += hModus + abst;

		// Auswahl-Karte
		k = Ui.rein(t, 0.18f, 0.4f);
		float wechsel = 1 - Math.min(1, Math.abs(m - (mehrspieler() ? 1 : 0)) * 3);   // Inhalt blendet beim Wechsel neu ein
		Ui.deck = k;
		yy = y + (1 - k) * 16;
		Schnellstart.Eintrag e = gewaehlt();
		boolean ueberKarte = Neon.ueber(mx, my, Math.round(x), Math.round(yy), b, hKarte);
		Ui.karte(g, x, yy, b, hKarte, Ui.weich("titel:karte", ueberKarte && e != null));
		Ui.deck = k * wechsel;
		auswahl(g, e, x, yy, b, hKarte);
		if (e != null) ziele.add("karte", x, yy, b, hKarte, this::spielen);
		y += hKarte + abst;

		// Spielen
		k = Ui.rein(t, 0.24f, 0.4f);
		Ui.deck = k;
		yy = y + (1 - k) * 16;
		boolean ueber = Neon.ueber(mx, my, Math.round(x), Math.round(yy), b, hSpielen);
		String text = e != null ? "Spielen" : mehrspieler() ? "Server hinzufügen" : "Welt erstellen";
		if (MenüStil.bambus() && e != null) {   // ruhiges Atmen, damit der wichtigste Knopf auffällt
			float puls = 0.5f + 0.5f * Mth.sin(t * 2.2f);
			Ui.schatten(g, x, yy, b, hSpielen, Ui.radiusKlein(), 8, Farben.alpha(Ui.akzent(), Math.round(30 * puls)));
		}
		Ui.knopf(g, font, x, yy, b, hSpielen, text, e != null ? "spielen" : "plus", Ui.Art.HAUPT,
				Ui.weich("titel:spielen", ueber), ziele.druck("spielen"));
		ziele.add("spielen", x, yy, b, hSpielen, this::spielen);
		y += hSpielen + abst;

		// Zuletzt gespielt + „Alle …“
		k = Ui.rein(t, 0.3f, 0.4f);
		Ui.deck = k * wechsel;
		yy = y + (1 - k) * 16;
		List<Schnellstart.Eintrag> l = eintraege();
		int n = Math.min(4, l.size());
		int s = hZuletzt;
		Schnellstart.Eintrag hover = null;
		for (int i = 0; i < n; i++) {
			float kx = x + i * (s + 5);
			Schnellstart.Eintrag ei = l.get(i);
			boolean ue = Neon.ueber(mx, my, Math.round(kx), Math.round(yy), s, s);
			float hv = Ui.weich("titel:zuletzt" + i, ue);
			boolean an = ei == e;
			Ui.karte(g, kx, yy, s, s, hv);
			symbol(g, ei, kx + 3, yy + 3, s - 6);
			if (an) Ui.rundRand(g, kx - 1.5f, yy - 1.5f, s + 3, s + 3, Ui.radiusKlein() + 1.5f, 1.2f, Ui.akzent());
			if (ue) hover = ei;
			int fi = i;
			ziele.add("zuletzt" + i, kx, yy, s, s, () -> waehle(fi));
		}
		float ax = x + n * (s + 5);
		float ab = x + b - ax;
		boolean ueAlle = Neon.ueber(mx, my, Math.round(ax), Math.round(yy), Math.round(ab), s);
		Ui.knopf(g, font, ax, yy, ab, s, mehrspieler() ? "Alle Server" : "Alle Welten", "ordner", Ui.Art.NORMAL,
				Ui.weich("titel:alle", ueAlle), ziele.druck("alle"));
		ziele.add("alle", ax, yy, ab, s, this::alle);
		if (hover != null) {   // Name als kleine Blase über dem Kästchen
			String name = Ui.kuerzen(font, hover.name(), 0.75f, 160);
			float nb = Ui.breite(font, name, 0.75f) + 12;
			float nx = Math.min(x + b - nb, Math.max(x, mx - nb / 2));
			Ui.deck = 1f;
			Ui.rund(g, nx, yy - 18, nb, 14, Ui.radiusKlein(), MenüStil.clean() ? 0xF22A2E35 : 0xF20B0F14);
			Ui.text(g, font, name, nx + 6, yy - 14, 0.75f, Ui.text());
		}
		Ui.deck = 1f;
	}

	/** Inhalt der Auswahl-Karte. */
	private void auswahl(GuiGraphics g, Schnellstart.Eintrag e, float x, float y, int b, int h) {
		float is = 32;
		float ix = x + 8, iy = y + (h - is) / 2f;
		if (e == null) {
			Ui.rund(g, ix, iy, is, is, Ui.radiusKlein(), 0x1AFFFFFF);
			Ui.icon(g, "plus", ix + 9, iy + 9, 14, Ui.leise());
			Ui.text(g, font, mehrspieler() ? "Noch kein Server" : "Noch keine Welt", ix + is + 9, y + 13, 0.9f, Ui.text());
			Ui.text(g, font, mehrspieler() ? "Füge deinen ersten Server hinzu" : "Erstelle deine erste Welt", ix + is + 9, y + 26, 0.7f, Ui.leise());
			return;
		}
		symbol(g, e, ix, iy, Math.round(is));
		float tx = ix + is + 9;
		float rechts = x + b - 9;
		String status = null;
		int statusFarbe = Ui.leise();
		String spieler = null;
		if (e.server() != null) {
			ServerData d = e.server();
			if (d.state() == ServerData.State.PINGING) {
				status = "…";
			} else if (d.state() == ServerData.State.SUCCESSFUL && d.ping >= 0) {
				status = d.ping + " ms";
				statusFarbe = d.ping < 80 ? 0xFF5BE38A : d.ping < 180 ? 0xFFFFC857 : Ui.ROT;
			} else if (d.state() == ServerData.State.INCOMPATIBLE) {
				status = "Andere Version";
				statusFarbe = 0xFFFFC857;
			} else {
				status = "Offline";
				statusFarbe = Ui.ROT;
			}
			if (d.players != null) spieler = d.players.online() + " / " + d.players.max();
		}
		float platz = rechts - tx;
		if (status != null) {
			float sb = Ui.breite(font, status, 0.7f);
			Ui.kreis(g, rechts - sb - 6, y + 15.5f, 2, statusFarbe);
			Ui.text(g, font, status, rechts - sb, y + 13, 0.7f, statusFarbe);
			platz -= sb + 14;
		}
		if (spieler != null) {
			float sb = Ui.breite(font, spieler, 0.65f);
			Ui.icon(g, "freunde", rechts - sb - 11, y + 25, 8, Ui.leise());
			Ui.text(g, font, spieler, rechts - sb, y + 26, 0.65f, Ui.leise());
		}
		Ui.text(g, font, Ui.kuerzen(font, e.name(), 0.95f, Math.round(platz)), tx, y + 12, 0.95f, Ui.text());
		Ui.text(g, font, Ui.kuerzen(font, e.unter(), 0.7f, Math.round(rechts - tx - (spieler != null ? 50 : 0))), tx, y + 26, 0.7f, Ui.leise());
	}

	/** Server-Favicon / Welt-Vorschau – oder ein ruhiges Ersatz-Symbol. */
	private void symbol(GuiGraphics g, Schnellstart.Eintrag e, float x, float y, int groesse) {
		Identifier bild = schnell.symbol(e);
		if (bild != null) {
			g.blit(RenderPipelines.GUI_TEXTURED, bild, Math.round(x), Math.round(y), 0f, 0f, groesse, groesse, groesse, groesse,
					(Math.round(255 * Math.max(0, Math.min(1, Ui.deck))) << 24) | 0xFFFFFF);
			return;
		}
		Ui.rund(g, x, y, groesse, groesse, Ui.radiusKlein(), 0x1AFFFFFF);
		float is = groesse * 0.5f;
		Ui.icon(g, e.server() != null ? "server" : "welt", x + (groesse - is) / 2, y + (groesse - is) / 2, is, Ui.akzentText());
	}

	/** Links unten: Musik (wenn etwas läuft) und dein Profil. */
	private void linksUnten(GuiGraphics g, int mx, int my, float t) {
		int rand = width < 480 ? 10 : 16;
		int b = Math.min(190, width - 224 - 3 * rand);
		if (b < 120) return;   // zu schmal: das Spielen-Feld hat Vorrang
		float k = Ui.rein(t, 0.2f, 0.45f);
		Ui.deck = k;
		float x = rand - (1 - k) * 16;
		int h = 40;
		float y = height - 26 - h;
		boolean ueber = Neon.ueber(mx, my, Math.round(x), Math.round(y), b, h);
		float hv = Ui.weich("titel:profil", ueber);
		Ui.karte(g, x, y, b, h, hv);
		Ui.kopf(g, Math.round(x + 9), Math.round(y + 9), 22);
		String name = minecraft.getUser() == null ? "Spieler" : minecraft.getUser().getName();
		float tx = x + 40;
		Ui.text(g, font, Ui.kuerzen(font, name, 0.85f, Math.round(b - 70)), tx, y + 11, 0.85f, Ui.text());
		boolean dev = Blätter.istEntwickler();
		String unter = Sprache.t(dev ? "Entwickler" : Blätter.rangName()) + "  ·  " + Blätter.blaetter() + " " + Sprache.t("Blätter");
		Ui.text(g, font, Ui.kuerzen(font, unter, 0.65f, Math.round(b - 50)), tx, y + 23, 0.65f, Ui.leise());
		Ui.icon(g, "garderobe", x + b - 22 - hv * 2, y + (h - 12) / 2f, 12, Anim.mische(Ui.leise(), Ui.akzentText(), hv));
		ziele.add("profil", x, y, b, h, () -> minecraft.setScreen(new GarderobeScreen(this)));

		if (Musik.laeuftEtwas && !Musik.titel.isEmpty()) {
			float my2 = y - 6 - 40;
			Ui.karte(g, x, my2, b, 40, 0);
			int cs = 26;
			if (Musik.coverDa()) {
				g.blit(RenderPipelines.GUI_TEXTURED, Musik.COVER, Math.round(x + 7), Math.round(my2 + 7), 0f, 0f, cs, cs, cs, cs,
						(Math.round(255 * Ui.deck) << 24) | 0xFFFFFF);
			} else {
				Ui.rund(g, x + 7, my2 + 7, cs, cs, Ui.radiusKlein(), 0x1AFFFFFF);
				Ui.icon(g, "musik", x + 13, my2 + 13, 14, Ui.leise());
			}
			float mtx = x + 7 + cs + 8;
			Ui.text(g, font, Ui.kuerzen(font, Musik.titel, 0.8f, Math.round(x + b - mtx - 26)), mtx, my2 + 10, 0.8f, Ui.text());
			Ui.text(g, font, Ui.kuerzen(font, Musik.kuenstler, 0.65f, Math.round(x + b - mtx - 26)), mtx, my2 + 22, 0.65f, Ui.leise());
			float px = x + b - 22, py = my2 + 13;
			boolean ue = Neon.ueber(mx, my, Math.round(px), Math.round(py), 14, 14);
			Ui.icon(g, Musik.spielt ? "pause" : "spielen", px + 2, py + 2, 10, Anim.mische(Ui.leise(), Ui.text(), Ui.weich("titel:musik", ue)));
			ziele.add("musik", px, py, 14, 14, () -> { if (Musik.spielt) Musik.pause(); else Musik.weiter(); });
		}
	}

	/** Ganz unten: Pflichthinweis, Version und der Weg zum normalen Minecraft-Menü. */
	private void fuss(GuiGraphics g, int mx, int my, float t) {
		Ui.deck = Ui.rein(t, 0.35f, 0.5f);
		int rand = width < 480 ? 10 : 16;
		// Pflichthinweis nach den Minecraft-Markenrichtlinien von Mojang
		Ui.text(g, font, "Kein offizielles Minecraft-Produkt. Nicht von Mojang oder Microsoft genehmigt oder mit ihnen verbunden.",
				rand, height - 13, 0.55f, Ui.sehrLeise());
		String vanilla = "Minecraft-Menü";
		float vb = Ui.breite(font, vanilla, 0.65f);
		float vx = width - rand - vb, vy = height - 14;
		boolean ueber = Neon.ueber(mx, my, Math.round(vx - 4), Math.round(vy - 3), Math.round(vb + 8), 12);
		Ui.text(g, font, vanilla, vx, vy, 0.65f, Anim.mische(Ui.leise(), Ui.text(), Ui.weich("titel:vanilla", ueber)));
		ziele.add("vanilla", vx - 4, vy - 3, vb + 8, 12, () -> {
			vanillaGewuenscht = true;
			minecraft.setScreen(new TitleScreen());
		});
		float sx = designSchalter(g, mx, my, vx - 12, vy - 3);
		String version = "v" + BambusClient.VERSION + " · " + BambusClient.MINECRAFT;
		float versB = Ui.breite(font, version, 0.55f);
		Ui.text(g, font, version, sx - 10 - versB, vy + 1, 0.55f, Ui.sehrLeise());
	}

	/** Kleiner Umschalter „Neu | Klassisch“, rechtsbündig bis {@code rechts}. Gibt die linke Kante zurück. */
	private float designSchalter(GuiGraphics g, int mx, int my, float rechts, float y) {
		String[] namen = {"Neu", "Klassisch"};
		float s = 0.6f, h = 12, pad = 6;
		float[] b = {Ui.breite(font, namen[0], s) + 2 * pad, Ui.breite(font, namen[1], s) + 2 * pad};
		float gesamt = b[0] + b[1] + 2;
		float x = rechts - gesamt;
		Ui.rund(g, x, y, gesamt, h, Ui.radiusKlein(), MenüStil.kompakt() ? 0x99000000 : 0x660B0F14);
		Ui.rundRand(g, x, y, gesamt, h, Ui.radiusKlein(), 1, Ui.rand(0));
		Ui.rund(g, x + 1, y + 1, b[0], h - 2, Math.max(0, Ui.radiusKlein() - 1), Ui.akzent());   // „Neu“ ist hier gewählt
		Ui.text(g, font, namen[0], x + 1 + pad, y + 3, s, Ui.aufAkzent());
		float kx = x + 1 + b[0];
		boolean ueber = Neon.ueber(mx, my, Math.round(kx), Math.round(y), Math.round(b[1]), Math.round(h));
		Ui.text(g, font, namen[1], kx + pad, y + 3, s, Anim.mische(Ui.leise(), Ui.text(), Ui.weich("titel:design", ueber)));
		ziele.add("design", kx, y, b[1], h, () -> designWechseln(false));
		String titel = "Design";
		float tb = Ui.breite(font, titel, 0.55f);
		Ui.text(g, font, titel, x - 5 - tb, y + 3, 0.55f, Ui.sehrLeise());
		return x - 5 - tb;
	}

	private static int mischen(int a, int b, float t) {
		t = Mth.clamp(t, 0, 1);
		int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int gr = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return 0xFF000000 | (r << 16) | (gr << 8) | bl;
	}

	// ============================================================ Eingabe

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doppelt) {
		if (e.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && ziele.klick(e.x(), e.y())) {
			return true;
		}
		return super.mouseClicked(e, doppelt);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		int k = e.key();
		if (k == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN || k == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER) {
			spielen();
			return true;
		}
		if (k == com.mojang.blaze3d.platform.InputConstants.KEY_TAB) {   // Tab: Einzelspieler ⇄ Mehrspieler
			modus(!mehrspieler());
			return true;
		}
		if (k == com.mojang.blaze3d.platform.InputConstants.KEY_LEFT || k == com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT) {
			int n = Math.min(4, eintraege().size());
			if (n > 0) {
				int i = mehrspieler() ? wahlServer : wahlWelt;
				waehle(Math.floorMod(i + (k == com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT ? 1 : -1), n));
			}
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
