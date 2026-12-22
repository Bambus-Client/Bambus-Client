package de.bambus.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import de.bambus.client.BambusClient;
import de.bambus.client.Farben;
import de.bambus.client.Sprache;
import de.bambus.client.emote.Emote;
import de.bambus.client.emote.Emotes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Emote-Rad: Taste (Standard B) gedrückt halten, Maus in eine Richtung, loslassen – schon tanzt du.
 * Kurz antippen lässt das Rad offen; dann per Klick oder mit den Zahlen 1–8 wählen. Das Mausrad blättert durch
 * die Seiten. In der Mitte tanzt dein eigenes Modell das Emote vor, auf das du gerade zeigst.
 */
public class EmoteRadScreen extends Screen {

	/** Maße des Rads bei Durchmesser 256 (werden mit dem Rad mitskaliert). */
	private static final float MASS = 256f, INNEN = 62f, AUSSEN = 127f, LUECKE = 1.7f, ECKE = 8f;
	private static final double SCHRITT = 2 * Math.PI / Emotes.PLAETZE;

	private static int letzteSeite;

	private final long geoeffnet = System.currentTimeMillis();
	private final Ui.Ziele ziele = new Ui.Ziele();
	private final String[] rad = Emotes.rad();
	private int seite = letzteSeite;
	private int auswahl = -1;
	private float cx, cy;
	private int d;

	public EmoteRadScreen() {
		super(Component.literal(Sprache.t("Emotes")));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ================================================================ Bilder des Rads (je Größe einmal erzeugt)

	/** Weiße Masken genau in Bildschirm-Pixeln, damit das Rad bei jeder GUI-Größe scharf ist; gefärbt wird beim Zeichnen. */
	private record Bilder(int groesse, Identifier flaeche, Identifier rand, Identifier keilGerade, Identifier keilSchraeg) {}

	private static Bilder bilder;

	private static Bilder bilder(int groesse) {
		if (bilder != null && bilder.groesse() == groesse) return bilder;
		int strich = Math.max(1, Math.round(groesse / 420f));
		bilder = new Bilder(groesse, maske("flaeche", groesse, strich), maske("rand", groesse, strich),
				maske("keil_gerade", groesse, strich), maske("keil_schraeg", groesse, strich));
		return bilder;
	}

	/** Dieselbe Id wie vorher: Der Textur-Manager gibt das Bild der alten Größe dabei selbst frei. */
	private static Identifier maske(String art, int groesse, int strich) {
		NativeImage b = new NativeImage(groesse, groesse, true);
		float m = groesse / 2f, f = groesse / MASS;
		float c = (float) Math.cos(SCHRITT / 2), s = (float) Math.sin(SCHRITT / 2);
		boolean gerade = art.equals("keil_gerade"), schraeg = art.equals("keil_schraeg");
		for (int py = 0; py < groesse; py++) {
			for (int px = 0; px < groesse; px++) {
				float dx = (px + 0.5f - m) / f, dy = (py + 0.5f - m) / f;
				// alle acht Felder sind gleich: in das Achtel neben der Senkrechten spiegeln
				float x = Math.min(Math.abs(dx), Math.abs(dy)), y = Math.max(Math.abs(dx), Math.abs(dy));
				float zurLinie = x * c - y * s;   // < 0: gerades Feld (0°, 90° …), > 0: schräges (45° …)
				if (gerade && (zurLinie >= 0 || dy > 0 || Math.abs(dx) > -dy)) continue;
				if (schraeg && (zurLinie <= 0 || dy > 0 || dx < 0)) continue;
				float r = (float) Math.sqrt(x * x + y * y);
				float tief = Math.min(AUSSEN - r, r - INNEN), quer = Math.abs(zurLinie) - LUECKE;
				float innen = tief < ECKE && quer < ECKE
						? ECKE - (float) Math.hypot(ECKE - tief, ECKE - quer) : Math.min(tief, quer);
				float voll = klemme(innen * f + 0.5f), kern = klemme(innen * f - strich + 0.5f);
				float a = switch (art) {
					case "flaeche" -> voll;
					case "rand" -> voll - kern;
					default -> kern * (0.25f + 0.5f * (r - INNEN) / (AUSSEN - INNEN)) + (voll - kern);
				};
				if (a > 0) b.setPixel(px, py, Math.round(a * 255) << 24 | 0xFFFFFF);
			}
		}
		Identifier id = Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "emote_rad/" + art);
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "bambus emote-rad " + art, b));
		return id;
	}

	private static float klemme(float v) {
		return Math.max(0, Math.min(1, v));
	}

	// ================================================================ Zeichnen

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		float auf = Ui.rein((System.currentTimeMillis() - geoeffnet) / 1000f, 0, 0.15f);
		g.fill(0, 0, width, height, Farben.alpha(0xFF000000, Math.round(0x85 * auf)));
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		super.render(g, mx, my, delta);
		MenüStil.anwenden();
		ziele.leeren();
		d = Math.min(height - 84, 256) / 2 * 2;
		cx = width / 2f;
		cy = 36 + (height - 84) / 2f;

		// Richtung der Maus → Feld; auf den Knöpfen unten gilt sie nicht
		float unten = cy + d / 2f;
		int fb = fuss(g, mx, my, unten + 20);
		boolean aufKnopf = Neon.ueber(mx, my, Math.round(cx - fb / 2f), Math.round(unten + 2), fb, 40);
		int feld = feld(cx, cy, d, mx, my, false);
		if (aufKnopf) auswahl = -1;
		else if (feld >= 0) auswahl = feld;
		Emote gezeigt = emote(auswahl);
		Emotes.setzeVorschau(gezeigt);
		zeichneRad(g, font, cx, cy, d, rad, seite, auswahl, -1, (System.currentTimeMillis() - geoeffnet) / 1000f);
		seiten(g, font, ziele, mx, my, cx, unten + 9, seite, this::blaettern);

		float oben = cy - d / 2f - 30;
		Ui.textMitte(g, font, gezeigt != null ? gezeigt.name() : "Emotes", cx, oben, 1.4f, gezeigt != null ? heller(gezeigt.farbe()) : Ui.text());
		Ui.textMitte(g, font, gezeigt == null ? "Maus in eine Richtung – loslassen oder klicken"
				: Emotes.gesperrt(gezeigt) ? "Noch gesperrt – im Emote-Menü für " + Emotes.preis(gezeigt) + " Blätter freischalten"
				: gezeigt.beschreibung(), cx, oben + 16, 0.8f, Ui.leise());
	}

	/** Knöpfe unter dem Rad; liefert ihre gesamte Breite. */
	private int fuss(GuiGraphics g, int mx, int my, float y) {
		String musik = BambusClient.config.emoteMusik ? "Musik: AN (M)" : "Musik: AUS (M)";
		int b1 = Ui.chipBreite(font, musik, true), b2 = Ui.chipBreite(font, "Rad belegen", true), gesamt = b1 + b2 + 6;
		Ui.chip(g, font, ziele, mx, my, cx - gesamt / 2f, y, b1, 18, musik, "musik", BambusClient.config.emoteMusik, "rad-musik", EmoteRadScreen::musikUmschalten);
		Ui.chip(g, font, ziele, mx, my, cx - gesamt / 2f + b1 + 6, y, b2, 18, "Rad belegen", "stift", false, "rad-belegen",
				() -> minecraft.setScreen(new EmoteMenuScreen(null)));
		return gesamt;
	}

	static void musikUmschalten() {
		BambusClient.config.emoteMusik = !BambusClient.config.emoteMusik;
		BambusClient.config.speichern();
	}

	/** Dunkle Emote-Farben für Schrift aufhellen. */
	static int heller(int farbe) {
		return Farben.mische(farbe, 0xFFFFFFFF, 0.25f);
	}

	// ================================================================ Rad (auch für das Emote-Menü)

	/**
	 * Feld unter der Maus (0 = oben, im Uhrzeigersinn) oder −1. nurImRing: nur wenn die Maus auf dem Ring ist
	 * (Emote-Menü); sonst zählt nur die Richtung (Rad mit Taste B).
	 */
	public static int feld(float cx, float cy, int d, double mx, double my, boolean nurImRing) {
		float massstab = d / MASS;
		double dx = mx - cx, dy = my - cy;
		double abstand = Math.sqrt(dx * dx + dy * dy);
		if (nurImRing ? abstand < INNEN * massstab || abstand > AUSSEN * massstab : abstand < INNEN * massstab * 0.5f) return -1;
		return Math.floorMod((int) Math.round(Math.atan2(dx, -dy) / SCHRITT), Emotes.PLAETZE);
	}

	/**
	 * Zeichnet eine Seite des Rads; in der Mitte tanzt das eigene Modell (Emotes.setzeVorschau).
	 * hervor: Feld unter der Maus, gewaehlt: Feld mit bleibender Markierung (jeweils 0–7 oder −1).
	 */
	public static void zeichneRad(GuiGraphics g, Font font, float cx, float cy, int d, String[] rad, int seite,
								  int hervor, int gewaehlt, float t) {
		int s = Math.max(1, (int) Minecraft.getInstance().getWindow().getGuiScale());
		int groesse = d * s / 2 * 2;
		Bilder b = bilder(groesse);
		float massstab = d / MASS;
		g.pose().pushMatrix();
		g.pose().translate(Math.round(cx * s) / (float) s, Math.round(cy * s) / (float) s);
		g.pose().scale(1f / s, 1f / s);
		int grund = MenüStil.clean() ? 0xE01C1F24 : MenüStil.kompakt() ? 0xF0101114 : 0xE00B1520;
		maskeZeichnen(g, b.flaeche(), groesse, grund);
		maskeZeichnen(g, b.rand(), groesse, Ui.rand(0.25f));
		for (int i = 0; i < Emotes.PLAETZE; i++) {
			Emote e = Emotes.nachId(rad[seite * Emotes.PLAETZE + i]);
			float an = Math.max(Ui.weich("emote-rad:" + i, i == hervor), i == gewaehlt ? 0.45f : 0);
			if (an < 0.01f) continue;
			g.pose().pushMatrix();
			g.pose().rotate((float) (i / 2 * Math.PI / 2));   // je ein Bild für gerade und schräge Felder, in Vierteldrehungen
			maskeZeichnen(g, i % 2 == 0 ? b.keilGerade() : b.keilSchraeg(), groesse, Farben.alpha(e != null ? e.farbe() : Ui.akzent(), Math.round(235 * an)));
			g.pose().popMatrix();
		}
		g.pose().popMatrix();
		float mitte = (INNEN - 5) * massstab;
		Ui.kreis(g, cx, cy, mitte, grund);
		Ui.rundRand(g, cx - mitte, cy - mitte, 2 * mitte, 2 * mitte, mitte, 1, Ui.rand(0.25f));

		float rm = (INNEN + AUSSEN) / 2f * massstab;
		for (int i = 0; i < Emotes.PLAETZE; i++) {
			double w = i * SCHRITT;
			float fx = cx + (float) Math.sin(w) * rm, fy = cy - (float) Math.cos(w) * rm;
			boolean an = i == hervor;
			Emote e = Emotes.nachId(rad[seite * Emotes.PLAETZE + i]);
			if (e == null) {
				Ui.icon(g, "plus", fx - 4, fy - 9, 8, an ? Ui.text() : Ui.sehrLeise());
				Ui.textMitte(g, font, String.valueOf(i + 1), fx, fy + 4, 0.75f, an ? Ui.text() : Ui.sehrLeise());
				continue;
			}
			boolean zu = Emotes.gesperrt(e);
			// der eigene Spieler führt das Emote vor (das Feld unter der Maus bewegt sich, die anderen zeigen eine Pose)
			int halb = Math.round(22 * massstab), o = Math.round(fy - 27 * massstab), u = Math.round(fy + 14 * massstab);
			EmoteSpieler.zeichne(g, e, an && !zu ? t : 0.6f, Math.round(fx) - halb, o, Math.round(fx) + halb, u, Math.round((an ? 21 : 19) * massstab));
			if (zu) schloss(g, fx, fy - 7 * massstab, Math.max(7, 10 * massstab));
			String n = Ui.kuerzen(font, e.name(), 0.72f, Math.round(62 * massstab));
			Ui.textMitte(g, font, n, fx, fy + 16 * massstab, 0.72f, zu ? Ui.sehrLeise() : an ? Ui.text() : Ui.mische(Ui.leise(), Ui.text(), 0.5f));
		}

		// Mitte: das eigene Modell tanzt die Vorschau groß vor
		int r = Math.round(mitte - 3);
		EmoteSpieler.zeichne(g, Emotes.vorschau(), Emotes.vorschauZeit(), (int) cx - r, (int) cy - r, (int) cx + r, (int) cy + r, Math.round(r * 0.72f));
	}

	private static void maskeZeichnen(GuiGraphics g, Identifier id, int groesse, int farbe) {
		g.blit(RenderPipelines.GUI_TEXTURED, id, -groesse / 2, -groesse / 2, 0f, 0f, groesse, groesse, groesse, groesse, groesse, groesse, farbe);
	}

	/** Pfeile und Punkte zum Blättern, mittig um (cx, y). */
	static void seiten(GuiGraphics g, Font font, Ui.Ziele ziele, int mx, int my, float cx, float y, int seite, java.util.function.IntConsumer blaettern) {
		float b = Emotes.SEITEN * 11, x = cx - b / 2f;
		for (int i = 0; i < Emotes.SEITEN; i++) {
			int ziel = i;
			float an = Ui.weich("emote-seite:" + i, i == seite);
			float hv = Ui.weich("emote-seite-hover:" + i, Neon.ueber(mx, my, (int) x + i * 11, (int) y - 5, 11, 10));
			Ui.kreis(g, x + i * 11 + 5.5f, y, 2 + an, Ui.mische(Farben.alpha(Ui.text(), Math.round(70 + 90 * hv)), Ui.akzent(), an));
			ziele.add("emote-seite" + i, x + i * 11, y - 5, 11, 10, () -> blaettern.accept(ziel - seite));
		}
		pfeil(g, ziele, mx, my, x - 15, y, "vorige", () -> blaettern.accept(-1));
		pfeil(g, ziele, mx, my, x + b + 3, y, "rechts", () -> blaettern.accept(1));
	}

	private static void pfeil(GuiGraphics g, Ui.Ziele ziele, int mx, int my, float x, float y, String symbol, Runnable aktion) {
		float hv = Ui.weich("emote-pfeil:" + symbol, Neon.ueber(mx, my, (int) x, (int) y - 6, 12, 12));
		Ui.icon(g, symbol, x + 2, y - 4, 8, Ui.mische(Ui.leise(), Ui.text(), hv));
		ziele.add("emote-pfeil-" + symbol, x, y - 6, 12, 12, aktion);
	}

	/** Kleines Schloss mit der Mitte (x, y) – für noch gesperrte Emotes. */
	static void schloss(GuiGraphics g, float x, float y, float h) {
		float b = h * 0.8f, k = h * 0.55f, buegel = b * 0.62f;
		Ui.kreis(g, x, y, h * 0.95f, 0xB3080C12);
		Ui.rundRand(g, x - buegel / 2, y - h / 2, buegel, h * 0.7f, buegel / 2, Math.max(1, h * 0.12f), Ui.akzentText());
		Ui.rund(g, x - b / 2, y - h / 2 + h - k, b, k, h * 0.14f, Ui.akzentText());
	}

	// ================================================================ Eingabe

	private Emote emote(int platz) {
		return platz < 0 ? null : Emotes.nachId(rad[seite * Emotes.PLAETZE + platz]);
	}

	private void blaettern(int um) {
		seite = Math.floorMod(seite + um, Emotes.SEITEN);
		letzteSeite = seite;
	}

	private void spiele(int platz) {
		Emote e = emote(platz);
		onClose();
		if (e != null) Emotes.starte(e);
	}

	@Override
	public boolean keyReleased(KeyEvent e) {
		// Taste gehalten und losgelassen: das gezeigte Emote abspielen; nur kurz angetippt: Rad bleibt offen
		if (BambusClient.emoteTaste().matches(e) && System.currentTimeMillis() - geoeffnet > 250) {
			spiele(auswahl);
			return true;
		}
		return super.keyReleased(e);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		int k = e.key();
		if (k >= InputConstants.KEY_1 && k <= InputConstants.KEY_8) {
			spiele(k - InputConstants.KEY_1);
			return true;
		}
		if (k == InputConstants.KEY_LEFT || k == InputConstants.KEY_RIGHT) {
			blaettern(k == InputConstants.KEY_LEFT ? -1 : 1);
			return true;
		}
		if (k == InputConstants.KEY_M) {
			musikUmschalten();
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertikal) {
		if (vertikal != 0) blaettern(vertikal > 0 ? -1 : 1);
		return true;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doppelt) {
		if (e.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (!ziele.klick(e.x(), e.y())) spiele(auswahl);
			return true;
		}
		if (e.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			onClose();
			return true;
		}
		return super.mouseClicked(e, doppelt);
	}

	@Override
	public void removed() {
		Emotes.setzeVorschau(null);
	}
}
