package de.bambus.client.screen;

import de.bambus.client.BambusClient;
import de.bambus.client.Blätter;
import de.bambus.client.Farben;
import de.bambus.client.Musik;
import de.bambus.client.Sprache;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Das Bambus-Pause-Menü (Escape im Spiel).
 *
 * <p>Oben die Bereiche Spiel · Garderobe · Mod-Menü · HUD, links Karten mit dem, was gerade wichtig ist
 * (Musik, Leistung, Server, dein Profil), rechts die Knöpfe – „Zurück zum Spiel“ groß und zuerst.
 * Das Spiel bleibt weichgezeichnet im Hintergrund sichtbar.</p>
 *
 * <p>Die Klasse erbt vom Minecraft-Pause-Menü: Dessen Knöpfe werden ganz normal angelegt (samt allem,
 * was Server oder andere Mods dort ergänzen), aber versteckt – die Bambus-Knöpfe lösen sie aus.
 * So bleibt Trennen, LAN, Melden usw. exakt wie im Original.</p>
 */
public class BambusPauseScreen extends PauseScreen {

	/** Einmal das normale Minecraft-Menü zeigen (über „Mehr → Klassisches Menü“). */
	public static boolean vanillaEinmal = false;

	private final Ui.Ziele ziele = new Ui.Ziele();
	/** Versteckte Minecraft-Knöpfe nach Übersetzungsschlüssel. */
	private final Map<String, Button> vanilla = new LinkedHashMap<>();
	/** Weitere Minecraft-/Mod-Knöpfe ohne eigenen Platz – erscheinen unter „Mehr“. */
	private final List<Button> weitere = new ArrayList<>();

	private long start = System.currentTimeMillis();
	private long schliessen = -1;
	private boolean mehrOffen;
	private long mehrSeit;

	// Leistung: Bilder pro Sekunde der letzten Sekunden, CPU-Last
	private static final float[] FPS_VERLAUF = new float[48];
	private static int verlaufPos;
	private static long naechsteMessung;
	private static double cpu = -1;

	public BambusPauseScreen() {
		super(true);
	}

	@Override
	protected void init() {
		super.init();
		vanilla.clear();
		weitere.clear();
		for (var w : List.copyOf(children())) {
			if (w instanceof AbstractWidget aw) {
				aw.visible = false;
				aw.setX(-10000);   // auch Zusatz-Symbole an den Knöpfen landen außerhalb
			}
			if (w instanceof Button b) {
				String k = schluessel(b);
				if (k != null && !vanilla.containsKey(k)) vanilla.put(k, b);
				if (k == null || !BEKANNT.contains(k) && !k.startsWith("modmenu")) weitere.add(b);
			}
		}
		if (schliessen >= 0) {   // z. B. nach Fenstergröße ändern
			schliessen = -1;
		}
	}

	/** Knöpfe, die einen festen Platz bekommen. */
	private static final List<String> BEKANNT = List.of("menu.returnToGame", "menu.options", "gui.advancements", "gui.stats",
			"menu.returnToMenu", "menu.disconnect", "menu.quit");

	private static String schluessel(Button b) {
		if (b.getMessage().getContents() instanceof TranslatableContents t) return t.getKey();
		return null;
	}

	private void druecke(String schluessel) {
		Button b = vanilla.get(schluessel);
		if (b != null) b.onPress(new KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
	}

	private Button trennenKnopf() {
		for (String k : List.of("menu.returnToMenu", "menu.disconnect", "menu.quit")) {
			if (vanilla.containsKey(k)) return vanilla.get(k);
		}
		return null;
	}

	private float zeit() {
		return (System.currentTimeMillis() - start) / 1000f;
	}

	// ================================================================== Zeichnen

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		super.render(g, mx, my, delta);   // weichgezeichnetes Spiel (die Minecraft-Knöpfe sind versteckt)
		MenüStil.anwenden();
		messen();
		ziele.leeren();

		float t = zeit();
		float auf = schliessen >= 0 ? 1 - Anim.aus((System.currentTimeMillis() - schliessen) / 110f) : 1f;
		if (schliessen >= 0 && System.currentTimeMillis() - schliessen > 110) {
			wirklichSchliessen();
			return;
		}
		float abdunkeln = Ui.rein(t, 0, 0.25f) * auf;
		g.fillGradient(0, 0, width, height, dunkel(0x55, abdunkeln), dunkel(0x80, abdunkeln));

		int rand = width < 480 ? 10 : 16;
		int spalteB = Math.min(176, (width - 2 * rand - 120) / 2);

		bereiche(g, mx, my, t, auf);
		List<int[]> plan = kartenPlan();
		int hoehe = Math.max(knopfHoehe(), summe(plan, 6));
		float oben = Math.max(40, (height - hoehe) / 2f + 6);   // beide Spalten beginnen auf einer Linie
		knoepfe(g, mx, my, t, auf, width - rand - spalteB, spalteB, oben);
		karten(g, mx, my, t, auf, rand, spalteB, oben, plan);

		// unten mittig: Hinweis
		Ui.deck = Ui.rein(t, 0.25f, 0.3f) * auf;
		Ui.textMitte(g, font, "ESC  Zurück zum Spiel", width / 2f, height - 14, 0.75f, Ui.sehrLeise());
		Ui.deck = 1f;

		if (mehrOffen) mehrMenue(g, mx, my, width - rand - spalteB, spalteB, auf);
	}

	private static int dunkel(int alpha, float k) {
		return Math.round(alpha * k) << 24;
	}

	/** Oben: Spiel · Garderobe · Shop · Mod-Menü · HUD – eine Leiste mit gleitender Markierung. */
	private void bereiche(GuiGraphics g, int mx, int my, float t, float auf) {
		String[][] tabs = {{"Spiel", "spiel"}, {"Garderobe", "garderobe"}, {"Shop", "shop"}, {"Mod-Menü", "werkzeug"}, {"HUD", "verschieben"}};
		Runnable[] aktionen = {
				null,
				() -> minecraft.setScreen(new GarderobeScreen(this)),
				() -> minecraft.setScreen(new ShopScreen(this)),
				() -> minecraft.setScreen(new BambusMenuScreen(this)),
				() -> minecraft.setScreen(new HudEditorScreen(this)),
		};
		float k = Ui.rein(t, 0, 0.3f) * auf;
		Ui.deck = k;
		boolean schmal = Ui.tabBreite(font, tabs, false) > width - 40;
		float x0 = (width - Ui.tabBreite(font, tabs, schmal)) / 2f;
		Ui.tabLeiste(g, font, ziele, mx, my, x0, 10 - (1 - k) * 8, tabs, 0, aktionen, "pause:tab", schmal);
		Ui.deck = 1f;
	}

	/** Rechte Spalte: die Knöpfe. */
	private int haupt() { return height < 260 ? 26 : 30; }
	private int normal() { return height < 260 ? 20 : 22; }
	private int abst() { return height < 260 ? 4 : 5; }

	private int anzahlKnoepfe() {
		return 5 + (FabricLoader.getInstance().isModLoaded("modmenu") ? 1 : 0);   // ohne „Trennen“
	}

	private int knopfHoehe() {
		return haupt() + 3 + (anzahlKnoepfe() - 1) * (normal() + abst()) + 10 + normal();
	}

	private void knoepfe(GuiGraphics g, int mx, int my, float t, float auf, int x, int b, float y) {
		record K(String text, String symbol, Ui.Art art, Runnable aktion) {}
		List<K> liste = new ArrayList<>();
		liste.add(new K("Zurück zum Spiel", "spielen", Ui.Art.HAUPT, this::onClose));
		liste.add(new K("Optionen", "einstellungen", Ui.Art.NORMAL, () -> druecke("menu.options")));
		liste.add(new K("Fortschritte", "pokal", Ui.Art.NORMAL, () -> druecke("gui.advancements")));
		liste.add(new K("Statistiken", "statistik", Ui.Art.NORMAL, () -> druecke("gui.stats")));
		if (FabricLoader.getInstance().isModLoaded("modmenu")) {
			liste.add(new K("Mods", "mods", Ui.Art.NORMAL, this::oeffneModMenu));
		}
		liste.add(new K("Mehr", "mehr", Ui.Art.NORMAL, () -> {
			mehrOffen = !mehrOffen;
			mehrSeit = System.currentTimeMillis();
		}));
		Button trennen = trennenKnopf();
		String trennText = minecraft.isLocalServer() ? "Speichern & Beenden" : "Trennen";

		int haupt = haupt(), normal = normal(), abst = abst(), luecke = 10;
		for (int i = 0; i < liste.size(); i++) {
			K k = liste.get(i);
			int h = i == 0 ? haupt : normal;
			float rein = Ui.rein(t, 0.04f + i * 0.03f, 0.3f) * auf;
			float kx = x + (1 - rein) * 24;
			Ui.deck = rein;
			String key = "pk" + i;
			boolean ueber = !mehrOffen && Neon.ueber(mx, my, x, Math.round(y), b, h);
			boolean offen = k.symbol().equals("mehr") && mehrOffen;
			Ui.knopf(g, font, kx, y, b, h, k.text(), k.symbol(), k.art(), Ui.weich("pause:" + key, ueber || offen), ziele.druck(key));
			ziele.add(key, x, y, b, h, k.aktion());
			y += h + (i == 0 ? abst + 3 : abst);
		}
		y += luecke - abst;
		float rein = Ui.rein(t, 0.04f + liste.size() * 0.03f, 0.3f) * auf;
		Ui.deck = rein;
		boolean ueber = !mehrOffen && Neon.ueber(mx, my, x, Math.round(y), b, normal);
		Ui.knopf(g, font, x + (1 - rein) * 24, y, b, normal, trennText, "trennen", Ui.Art.GEFAHR,
				Ui.weich("pause:trennen", ueber), ziele.druck("trennen"));
		if (trennen != null && trennen.active) ziele.add("trennen", x, y, b, normal, () -> druecke(schluessel(trennen)));
		Ui.deck = 1f;
	}

	/** Welche Karten links passen: {art, höhe} – Musik fällt zuerst weg, dann Leistung. */
	private List<int[]> kartenPlan() {
		List<int[]> plan = new ArrayList<>();
		boolean musik = Musik.laeuftEtwas && !Musik.titel.isEmpty();
		if (musik) plan.add(new int[]{0, 62});
		plan.add(new int[]{1, 58});
		plan.add(new int[]{2, 40});
		plan.add(new int[]{3, 40});
		while (plan.size() > 1 && summe(plan, 6) > height - 40 - 24) plan.remove(0);
		return plan;
	}

	/** Linke Spalte: Karten mit Musik, Leistung, Server und Profil. */
	private void karten(GuiGraphics g, int mx, int my, float t, float auf, int x, int b, float y, List<int[]> plan) {
		int abst = 6;
		for (int i = 0; i < plan.size(); i++) {
			int art = plan.get(i)[0], h = plan.get(i)[1];
			float rein = Ui.rein(t, 0.04f + i * 0.04f, 0.32f) * auf;
			Ui.deck = rein;
			float kx = x - (1 - rein) * 24;
			switch (art) {
				case 0 -> musikKarte(g, mx, my, kx, y, b, h);
				case 1 -> leistungKarte(g, kx, y, b, h);
				case 2 -> serverKarte(g, kx, y, b, h);
				default -> profilKarte(g, mx, my, kx, y, b, h);
			}
			y += h + abst;
		}
		Ui.deck = 1f;
	}

	private static int summe(List<int[]> plan, int abst) {
		int s = 0;
		for (int[] p : plan) s += p[1] + abst;
		return s - abst;
	}

	private void musikKarte(GuiGraphics g, int mx, int my, float x, float y, int b, int h) {
		Ui.karte(g, x, y, b, h, 0);
		int cs = 34;
		float cx = x + 10, cy = y + 10;
		if (Musik.coverDa()) {
			g.blit(RenderPipelines.GUI_TEXTURED, Musik.COVER, Math.round(cx), Math.round(cy), 0f, 0f, cs, cs, cs, cs,
					Math.round(255 * Ui.deck) << 24 | 0xFFFFFF);
		} else {
			Ui.rund(g, cx, cy, cs, cs, Ui.radiusKlein(), 0x26FFFFFF);
			Ui.icon(g, "musik", cx + 9, cy + 9, 16, Ui.leise());
		}
		float tx = cx + cs + 8;
		int tb = Math.round(x + b - tx - 8);
		Ui.text(g, font, Ui.kuerzen(font, Musik.titel, 0.85f, tb), tx, cy + 2, 0.85f, Ui.text());
		Ui.text(g, font, Ui.kuerzen(font, Musik.kuenstler, 0.7f, tb), tx, cy + 12, 0.7f, Ui.leise());
		// Steuerung
		String[] sym = {"zurueck", Musik.spielt ? "pause" : "spielen", "vor"};
		Runnable[] akt = {Musik::zurueck, Musik::pause, Musik::weiter};
		float sx = tx - 3;
		for (int i = 0; i < 3; i++) {
			float gr = i == 1 ? 11 : 9;
			float bx = sx + i * 17, by = cy + 22;
			boolean ueber = Neon.ueber(mx, my, Math.round(bx), Math.round(by), 15, 13);
			float hv = Ui.weich("pause:musik" + i, ueber);
			if (hv > 0.02f) Ui.rund(g, bx, by, 15, 13, 3, Ui.mische(0x00FFFFFF, 0x1FFFFFFF, hv));
			Ui.icon(g, sym[i], bx + (15 - gr) / 2, by + (13 - gr) / 2, gr, Anim.mische(Ui.leise(), Ui.text(), Math.max(hv, i == 1 ? 1 : 0)));
			ziele.add("musik" + i, bx, by, 15, 13, akt[i]);
		}
		// Fortschritt
		double pos = Musik.positionJetzt(), dauer = Musik.dauer;
		float by = y + h - 13;
		Ui.text(g, font, Musik.zeit(pos), x + 10, by - 2, 0.6f, Ui.sehrLeise());
		String ende = Musik.zeit(dauer);
		Ui.text(g, font, ende, x + b - 10 - Ui.breite(font, ende, 0.6f), by - 2, 0.6f, Ui.sehrLeise());
		float bx = x + 34, bb = b - 68;
		Ui.balken(g, bx, by, bb, 2.5f, dauer > 0 ? (float) (pos / dauer) : 0, Ui.akzent());
	}

	private void leistungKarte(GuiGraphics g, float x, float y, int b, int h) {
		Ui.karte(g, x, y, b, h, 0);
		int fps = minecraft.getFps();
		String zahl = String.valueOf(fps);
		Ui.text(g, font, zahl, x + 10, y + 9, 2f, Ui.text());
		Ui.text(g, font, "FPS", x + 12 + Ui.breite(font, zahl, 2f), y + 18, 0.7f, Ui.leise());
		double ms = fps > 0 ? 1000.0 / fps : 0;
		boolean en = Sprache.englisch();
		String zeile = (fps <= 0 ? "–" : String.format(en ? java.util.Locale.ROOT : java.util.Locale.GERMANY, "%.1f", ms))
				+ (en ? " ms per frame" : " ms pro Bild");
		Ui.text(g, font, zeile, x + 10, y + 30, 0.7f, Ui.leise());
		long frei = Runtime.getRuntime().freeMemory(), gesamt = Runtime.getRuntime().totalMemory(), max = Runtime.getRuntime().maxMemory();
		String ram = "RAM " + ((gesamt - frei) * 100 / Math.max(1, max)) + " %";
		String zweite = cpu >= 0 ? "CPU " + Math.round(cpu * 100) + " %   ·   " + ram : ram;
		Ui.text(g, font, zweite, x + 10, y + 41, 0.7f, Ui.leise());

		// kleiner Verlauf rechts oben: jede Säule = 0,25 s
		int n = FPS_VERLAUF.length;
		float vb = Math.min(64, b * 0.4f), vh = 22, vx = x + b - 10 - vb, vy = y + 10;
		float hoechste = 1;
		for (float f : FPS_VERLAUF) hoechste = Math.max(hoechste, f);
		float sb = vb / n;
		for (int i = 0; i < n; i++) {
			float f = FPS_VERLAUF[(verlaufPos + i) % n];
			if (f <= 0) continue;
			float sh = Math.max(1, vh * f / hoechste);
			Ui.rund(g, vx + i * sb, vy + vh - sh, Math.max(1, sb - 0.5f), sh, 0, Farben.alpha(Ui.akzent(), 70 + 120 * i / n));
		}
	}

	private void serverKarte(GuiGraphics g, float x, float y, int b, int h) {
		Ui.karte(g, x, y, b, h, 0);
		ServerData server = minecraft.getCurrentServer();
		String titel, unter, symbol;
		if (minecraft.getSingleplayerServer() != null) {
			titel = minecraft.getSingleplayerServer().getWorldData().getLevelName();
			unter = minecraft.getSingleplayerServer().isPublished() ? "Einzelspieler · im LAN geöffnet" : "Einzelspieler";
			symbol = "welt";
		} else if (server != null) {
			titel = server.name;
			unter = server.ip;
			symbol = "server";
		} else {
			titel = "Mehrspieler";
			unter = "";
			symbol = "server";
		}
		float is = 20;
		Ui.rund(g, x + 9, y + (h - is - 6) / 2f, is + 6, is + 6, Ui.radiusKlein(), 0x1AFFFFFF);
		Ui.icon(g, symbol, x + 12, y + (h - is) / 2f, is, Ui.akzentText());
		float tx = x + 9 + is + 6 + 8;
		// rechts: Ping und Spieler
		String ping = null;
		int online = 0;
		if (minecraft.getConnection() != null && minecraft.player != null) {
			online = minecraft.getConnection().getOnlinePlayers().size();
			if (minecraft.getSingleplayerServer() == null) {
				PlayerInfo info = minecraft.getConnection().getPlayerInfo(minecraft.player.getUUID());
				if (info != null) ping = info.getLatency() + " ms";
			}
		}
		float rechts = x + b - 10;
		if (ping != null) {
			int pb = Ui.breite(font, ping, 0.7f);
			Ui.text(g, font, ping, rechts - pb, y + 11, 0.7f, Ui.text());
			Ui.icon(g, "signal", rechts - pb - 11, y + 10, 8, Ui.akzentText());
		}
		String spieler = online + (Sprache.englisch() ? (online == 1 ? " player" : " players online") : (online == 1 ? " Spieler" : " Spieler online"));
		int sb = Ui.breite(font, spieler, 0.65f);
		Ui.text(g, font, spieler, rechts - sb, y + 23, 0.65f, Ui.leise());
		int tb = Math.round(rechts - tx - Math.max(sb, ping == null ? 0 : 40) - 6);
		Ui.text(g, font, Ui.kuerzen(font, titel, 0.85f, tb), tx, y + 11, 0.85f, Ui.text());
		Ui.text(g, font, Ui.kuerzen(font, unter, 0.65f, tb), tx, y + 23, 0.65f, Ui.leise());
	}

	private void profilKarte(GuiGraphics g, int mx, int my, float x, float y, int b, int h) {
		boolean ueber = !mehrOffen && Neon.ueber(mx, my, Math.round(x), Math.round(y), b, h);
		float hv = Ui.weich("pause:profil", ueber);
		Ui.karte(g, x, y, b, h, hv);
		int ks = 22;
		Ui.kopf(g, Math.round(x + 9), Math.round(y + (h - ks) / 2f), ks);
		String name = minecraft.getUser() == null ? "Spieler" : minecraft.getUser().getName();
		float tx = x + 9 + ks + 9;
		Ui.text(g, font, Ui.kuerzen(font, name, 0.85f, Math.round(x + b - tx - 30)), tx, y + 11, 0.85f, Ui.text());
		boolean dev = Blätter.istEntwickler();
		String rang = dev ? "Entwickler" : Blätter.rangName();
		Ui.text(g, font, Sprache.t("Du") + "  ·  " + Sprache.t(rang), tx, y + 23, 0.65f, Ui.leise());
		// rechts: zur Garderobe
		Ui.icon(g, "garderobe", x + b - 10 - 12 - hv * 2, y + (h - 12) / 2f, 12, Anim.mische(Ui.leise(), Ui.akzentText(), hv));
		ziele.add("profil", x, y, b, h, () -> minecraft.setScreen(new GarderobeScreen(this)));
	}

	/** Klappmenü „Mehr“: alles, was Minecraft, Server oder Mods sonst noch anbieten, plus Bambus-Extras. */
	private void mehrMenue(GuiGraphics g, int mx, int my, int spalteX, int spalteB, float auf) {
		record E(String text, String symbol, Runnable aktion) {}
		List<E> liste = new ArrayList<>();
		for (Button b : weitere) {
			if (!b.active) continue;
			String k = schluessel(b) == null ? "" : schluessel(b).toLowerCase(java.util.Locale.ROOT);
			String sym = k.contains("lan") ? "wlan" : k.contains("report") ? "person" : k.contains("feedback") ? "stift"
					: k.contains("bug") ? "hilfe" : k.contains("link") ? "welt" : "rechts";
			liste.add(new E(b.getMessage().getString(), sym, () -> b.onPress(new KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0))));
		}
		int trenner = liste.size();   // ab hier Bambus-Einträge
		liste.add(new E("Wegpunkte", "karte", () -> minecraft.setScreen(new WegpunktScreen(this))));
		liste.add(new E("Screenshots", "kamera", () -> minecraft.setScreen(new ScreenshotScreen(this))));
		liste.add(new E("Bambus-Helfer", "hilfe", () -> minecraft.setScreen(new HelferScreen(this))));
		liste.add(new E("Klassisches Menü", "monitor", () -> {
			vanillaEinmal = true;
			minecraft.setScreen(new PauseScreen(true));
		}));

		int zh = 20, pad = 4;
		int b = Math.max(150, spalteB);
		int h = liste.size() * zh + 2 * pad + (trenner > 0 ? 7 : 0);
		float k = (BambusClient.config.menueAnimation ? Anim.aus((System.currentTimeMillis() - mehrSeit) / 140f) : 1f) * auf;
		float x = spalteX - b - 8 + (1 - k) * 8;
		float y = Math.max(8, Math.min(height - h - 8, (height - h) / 2f));
		Ui.deck = k;
		// das Klappmenü schwebt über allem: harter Schatten, kräftigere Fläche
		Ui.schatten(g, x, y + 3, b, h, Ui.radius(), 12, 0x99000000);
		Ui.rund(g, x, y, b, h, Ui.radius(), MenüStil.clean() ? 0xF21C1F24 : MenüStil.kompakt() ? 0xFF0E0F12 : 0xF20B1520);
		Ui.rundRand(g, x, y, b, h, Ui.radius(), 1, Ui.rand(0.3f));
		// alles außerhalb schließt das Menü
		ziele.add("mehr-zu", 0, 0, width, height, () -> mehrOffen = false);
		for (int i = 0; i < liste.size(); i++) {
			E e = liste.get(i);
			float zy = y + pad + i * zh + (trenner > 0 && i >= trenner ? 7 : 0);
			if (i == trenner && trenner > 0) Ui.rund(g, x + pad + 6, zy - 4, b - 2 * pad - 12, 1, 0, Ui.rand(0));
			boolean ueber = Neon.ueber(mx, my, Math.round(x + pad), Math.round(zy), b - 2 * pad, zh);
			float hv = Ui.weich("pause:mehr" + i, ueber);
			if (hv > 0.02f) Ui.rund(g, x + pad, zy, b - 2 * pad, zh, Ui.radiusKlein(), Ui.mische(0x00FFFFFF, 0x1AFFFFFF, hv));
			Ui.icon(g, e.symbol(), x + pad + 7, zy + (zh - 10) / 2f, 10, Anim.mische(Ui.leise(), Ui.akzentText(), hv));
			Ui.text(g, font, Ui.kuerzen(font, Ui.label(e.text()), 0.8f, b - 2 * pad - 30), x + pad + 23 + hv * 2, zy + (zh - 7) / 2f, 0.8f, Ui.text());
			ziele.add("mehr" + i, x + pad, zy, b - 2 * pad, zh, () -> {
				mehrOffen = false;
				e.aktion().run();
			});
		}
		Ui.deck = 1f;
	}

	private void oeffneModMenu() {
		try {
			Class<?> api = Class.forName("com.terraformersmc.modmenu.api.ModMenuApi");
			minecraft.setScreen((Screen) api.getMethod("createModsScreen", Screen.class).invoke(null, this));
		} catch (Throwable t) {
			BambusClient.LOGGER.warn("Mod Menu konnte nicht geöffnet werden: {}", t.toString());
		}
	}

	/** FPS-Verlauf und CPU-Last – höchstens viermal pro Sekunde. */
	private void messen() {
		long jetzt = System.currentTimeMillis();
		if (jetzt < naechsteMessung) return;
		naechsteMessung = jetzt + 250;
		FPS_VERLAUF[verlaufPos] = minecraft.getFps();
		verlaufPos = (verlaufPos + 1) % FPS_VERLAUF.length;
		try {
			if (java.lang.management.ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
				double c = os.getProcessCpuLoad();
				if (c >= 0) cpu = c;
			}
		} catch (Throwable ignoriert) {
			cpu = -1;
		}
	}

	// ================================================================== Eingabe

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doppelt) {
		if (schliessen < 0 && e.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && ziele.klick(e.x(), e.y())) {
			return true;
		}
		if (mehrOffen) {
			mehrOffen = false;
			return true;
		}
		return super.mouseClicked(e, doppelt);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (e.key() == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE && mehrOffen) {
			mehrOffen = false;
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public void onClose() {
		if (!BambusClient.config.menueAnimation) {
			wirklichSchliessen();
			return;
		}
		if (schliessen < 0) schliessen = System.currentTimeMillis();
	}

	private void wirklichSchliessen() {
		schliessen = -1;
		super.onClose();
	}
}
