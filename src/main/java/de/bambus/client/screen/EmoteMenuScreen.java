package de.bambus.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.bambus.client.BambusClient;
import de.bambus.client.Blätter;
import de.bambus.client.Farben;
import de.bambus.client.Hinweise;
import de.bambus.client.Sprache;
import de.bambus.client.emote.EigeneEmotes;
import de.bambus.client.emote.Emote;
import de.bambus.client.emote.EmoteEntwurf;
import de.bambus.client.emote.Emotes;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Emote-Menü: links das Rad mit seinen Seiten, rechts alle Emotes als Karten. Karte anklicken legt das Emote auf den
 * gewählten Platz, ziehen auf einen beliebigen; gesperrte Emotes werden hier mit Blättern freigeschaltet.
 * Entwickler legen hier außerdem eigene Emotes an und bearbeiten sie ({@link EmoteCreatorScreen}).
 */
public class EmoteMenuScreen extends Screen {

	private static final int KARTE_B = 66, KARTE_H = 80, LUECKE = 6;

	private enum Filter {
		ALLE("Alle", "funkeln"), TAENZE("Tänze", "musik"), GESTEN("Gesten", "person"), EIGENE("Eigene", "stift");

		final String titel, symbol;

		Filter(String titel, String symbol) {
			this.titel = titel;
			this.symbol = symbol;
		}
	}

	private static Filter letzterFilter = Filter.ALLE;

	private final Screen eltern;
	private final Ui.Ziele ziele = new Ui.Ziele();
	private final long offenSeit = System.currentTimeMillis();
	private final boolean entwickler = Blätter.istEntwickler();
	private Filter filter = entwickler || letzterFilter != Filter.EIGENE ? letzterFilter : Filter.ALLE;
	private EditBox suche;
	private int px, py, pb, ph;
	private float radX, radY;
	private int radD;
	private int kx, ky, kb, kh;          // Bereich der Karten
	private float scroll;
	private int inhaltHoehe;
	private String kaufBereit;           // Emote, für das schon einmal auf „Kaufen“ geklickt wurde
	private Emote loeschen;              // fragt gerade nach, ob dieses Emote gelöscht werden soll

	private String gezogen;              // Emote, das gerade mit der Maus gezogen wird
	private double zugX, zugY;
	private boolean zugBewegt;

	public EmoteMenuScreen(Screen eltern) {
		super(Component.literal(Sprache.t("Emotes")));
		this.eltern = eltern;
	}

	@Override
	protected void init() {
		String alt = suche == null ? "" : suche.getValue();
		suche = new EditBox(font, 0, 0, 80, 12, Component.literal(Sprache.t("Suche")));
		suche.setHint(Component.literal(Sprache.t("Suchen …")));
		suche.setMaxLength(24);
		suche.setBordered(false);
		suche.setTextColor(0xFFFFFFFF);
		suche.setValue(alt);
		suche.setResponder(t -> scroll = 0);
		addRenderableWidget(suche);
	}

	@Override
	public boolean isPauseScreen() {
		return eltern != null && eltern.isPauseScreen();
	}

	@Override
	public void onClose() {
		minecraft.setScreen(eltern);
	}

	@Override
	public void removed() {
		Emotes.setzeVorschau(null);
	}

	private static int seite() {
		return Emotes.gewaehlterPlatz / Emotes.PLAETZE;
	}

	private static void blaettern(int um) {
		int seite = Math.floorMod(seite() + um, Emotes.SEITEN);
		Emotes.gewaehlterPlatz = seite * Emotes.PLAETZE + Emotes.gewaehlterPlatz % Emotes.PLAETZE;
	}

	// ================================================================== Zeichnen

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		MenüStil.anwenden();
		if (minecraft.level != null) {
			super.renderBackground(g, mx, my, delta);
			g.fill(0, 0, width, height, 0x59000000);
			return;
		}
		float t = (System.currentTimeMillis() - offenSeit) / 1000f;
		if (!MenüHintergrund.zeichne(g, font, BambusClient.config.menueHintergrund, width, height, t)) {
			g.fillGradient(0, 0, width, height, 0xFF0B1A10, 0xFF050A08);
		}
		g.fill(0, 0, width, height, 0x80000000);
	}

	@Override
	public void render(GuiGraphics g, int mausX, int mausY, float delta) {
		ziele.leeren();
		MenüStil.anwenden();
		int mx = loeschen != null ? -1 : mausX, my = loeschen != null ? -1 : mausY;   // die Frage liegt über allem
		pb = Math.min(width - 16, 640);
		ph = Math.min(height - 16, 360);
		px = (width - pb) / 2;
		py = (height - ph) / 2 + Math.round((1 - Ui.rein((System.currentTimeMillis() - offenSeit) / 1000f, 0, 0.22f)) * 12);
		Ui.fenster(g, px, py, pb, ph);
		kopf(g, mx, my);

		int oben = py + 62, unten = py + ph - 12;
		radD = Math.min(Math.round(pb * 0.42f), unten - oben - 34);
		int spalte = Math.max(radD, 150);
		radX = px + 14 + spalte / 2f;
		radY = oben + radD / 2f;
		kx = px + 14 + spalte + 14;
		ky = oben;
		kb = px + pb - 14 - kx;
		kh = unten - oben;

		String[] rad = Emotes.rad();
		String unterMaus = karten(g, mx, my, rad);
		radSpalte(g, mx, my, rad, unterMaus, spalte);
		super.render(g, mx, my, delta);

		if (gezogen != null && zugBewegt) {   // das gezogene Emote hängt an der Maus
			Emote e = Emotes.nachId(gezogen);
			if (e != null) {
				Ui.schatten(g, mx - 20, my - 34, 40, 52, 6, 8, 0x90000000);
				Ui.rund(g, mx - 20, my - 34, 40, 52, 6, 0xF0121A24);
				Ui.rundRand(g, mx - 20, my - 34, 40, 52, 6, 1, e.farbe());
				EmoteSpieler.zeichne(g, e, zeit(), mx - 19, my - 33, mx + 19, my + 17, 23);
			}
		}
		if (loeschen != null) loeschFrage(g, mausX, mausY);
	}

	private static float zeit() {
		return (System.currentTimeMillis() % 100_000L) / 1000f;
	}

	private void kopf(GuiGraphics g, int mx, int my) {
		int x = px + 14;
		Ui.icon(g, "funkeln", x, py + 12, 12, Ui.akzentText());
		Ui.text(g, font, "Emotes", x + 18, py + 13, 1f, Ui.text());
		long frei = Emotes.ALLE.stream().filter(e -> !Emotes.gesperrt(e)).count();
		int tx = x + 18 + Ui.breite(font, "Emotes", 1f) + 7;
		String stand = frei + " von " + Emotes.ALLE.size() + " freigeschaltet";
		Ui.text(g, font, stand, tx, py + 14, 0.75f, Ui.leise());

		int r = px + pb - 8 - 16;
		float h = Ui.weich("emotes-zu", Neon.ueber(mx, my, r, py + 8, 16, 16));
		if (h > 0.01f) Ui.rund(g, r, py + 8, 16, 16, Ui.radiusKlein(), Farben.alpha(Ui.ROT, Math.round(60 * h)));
		Ui.icon(g, "x", r + 4, py + 12, 8, Ui.mische(Ui.leise(), Ui.text(), h));
		ziele.add("emotes-zu", r, py + 8, 16, 16, this::onClose);
		String musik = BambusClient.config.emoteMusik ? "Musik: AN" : "Musik: AUS";
		int mb = Ui.chipBreite(font, musik, true);
		Ui.chip(g, font, ziele, mx, my, r - mb - 6, py + 8, mb, 16, musik, "musik", BambusClient.config.emoteMusik, "emotes-musik", EmoteRadScreen::musikUmschalten);
		String blaetter = Blätter.blaetter() + " Blätter";
		int bb = Ui.breite(font, blaetter, 0.75f), bx = r - mb - 14 - bb;
		if (bx > tx + Ui.breite(font, stand, 0.75f) + 8) Ui.text(g, font, blaetter, bx, py + 14, 0.75f, Blätter.blattFarbe());

		int anzahl = entwickler ? Filter.values().length : Filter.values().length - 1;
		String[][] tabs = new String[anzahl][];
		Runnable[] aktionen = new Runnable[anzahl];
		for (int i = 0; i < anzahl; i++) {
			Filter f = Filter.values()[i];
			tabs[i] = new String[]{f.titel, f.symbol};
			aktionen[i] = () -> {
				filter = letzterFilter = f;
				scroll = 0;
			};
		}
		String neu = "Neues Emote";
		int nb = entwickler ? Ui.chipBreite(font, neu, true) + 6 : 0;
		boolean nurSymbole = Ui.tabBreite(font, tabs, false) + nb + 110 > pb - 28;
		Ui.tabLeiste(g, font, ziele, mx, my, x, py + 32, tabs, filter.ordinal(), aktionen, "emote-tabs", nurSymbole);
		if (entwickler) {
			Ui.chip(g, font, ziele, mx, my, px + pb - 14 - nb + 6, py + 32, nb - 6, 22, neu, "plus", true, "emote-neu",
					() -> minecraft.setScreen(new EmoteCreatorScreen(this, new EmoteEntwurf(), null)));
		}
		float fx = x + Ui.tabBreite(font, tabs, nurSymbole) + 8;
		Ui.feld(g, suche, fx, py + 32, px + pb - 14 - nb - fx, 22, "suche");
	}

	// ------------------------------------------------------------ Rad

	private void radSpalte(GuiGraphics g, int mx, int my, String[] rad, String unterMaus, int spalte) {
		int gewaehlt = Emotes.gewaehlterPlatz, erster = seite() * Emotes.PLAETZE;
		int feld = EmoteRadScreen.feld(radX, radY, radD, mx, my, true);
		// Vorschau: Karte unter der Maus, sonst das gezogene, sonst das Feld unter der Maus, sonst der gewählte Platz
		String zeigen = unterMaus != null ? unterMaus : gezogen != null ? gezogen
				: feld >= 0 && !rad[erster + feld].isEmpty() ? rad[erster + feld] : rad[gewaehlt];
		Emote e = Emotes.nachId(zeigen);
		Emotes.setzeVorschau(e);
		EmoteRadScreen.zeichneRad(g, font, radX, radY, radD, rad, seite(), feld, gewaehlt % Emotes.PLAETZE, zeit());

		float y = radY + radD / 2f + 9;
		EmoteRadScreen.seiten(g, font, ziele, mx, my, radX, y, seite(), EmoteMenuScreen::blaettern);
		int ab = 70;
		boolean spielbar = minecraft.player != null && Emotes.nachId(rad[gewaehlt]) != null;
		String hinweis = gezogen != null ? "Auf einen Platz im Rad ziehen und loslassen" : "Platz wählen, dann Emote anklicken – oder ziehen";
		float links = radX - spalte / 2f;
		if (spielbar) {
			Ui.chip(g, font, ziele, mx, my, links + spalte - ab, y + 9, ab, 16, "Abspielen", "spielen", false, "emote-abspielen", () -> {
				Emote gemeint = Emotes.nachId(rad[gewaehlt]);
				minecraft.setScreen(null);
				Emotes.starte(gemeint);
			});
		}
		int platz = spalte - (spielbar ? ab + 6 : 0);
		if (e != null && gezogen == null) {   // Name und Beschreibung dessen, was in der Mitte tanzt
			Ui.text(g, font, Ui.kuerzen(font, e.name(), 0.85f, platz), links, y + 9, 0.85f, EmoteRadScreen.heller(e.farbe()));
			Ui.text(g, font, Ui.kuerzen(font, e.beschreibung(), 0.7f, platz), links, y + 19, 0.7f, Ui.leise());
		} else {
			Ui.text(g, font, Ui.kuerzen(font, hinweis, 0.7f, platz), links, y + 14, 0.7f, Ui.leise());
		}
	}

	// ------------------------------------------------------------ Karten

	private List<Emote> sichtbare() {
		String text = suche.getValue().trim().toLowerCase(Locale.ROOT);
		List<Emote> liste = new ArrayList<>();
		for (Emote e : Emotes.ALLE) {
			boolean passt = switch (filter) {
				case ALLE -> true;
				case TAENZE -> !Emotes.istGeste(e);
				case GESTEN -> Emotes.istGeste(e);
				case EIGENE -> EigeneEmotes.istEigen(e.id());
			};
			if (passt && (Sprache.t(e.name()) + " " + Sprache.t(e.beschreibung())).toLowerCase(Locale.ROOT).contains(text)) liste.add(e);
		}
		return liste;
	}

	/** Zeichnet die Karten und liefert die Id des Emotes unter der Maus (oder null). */
	private String karten(GuiGraphics g, int mx, int my, String[] rad) {
		List<Emote> liste = sichtbare();
		int spalten = Math.max(1, (kb - 8 + LUECKE) / (KARTE_B + LUECKE));
		int b = (kb - 8 - (spalten - 1) * LUECKE) / spalten;
		inhaltHoehe = (liste.size() + spalten - 1) / spalten * (KARTE_H + LUECKE) - LUECKE;
		int max = Math.max(0, inhaltHoehe - kh);
		scroll = Math.max(0, Math.min(scroll, max));
		boolean inListe = gezogen == null && Neon.ueber(mx, my, kx, ky, kb, kh);
		String unterMaus = null;
		g.enableScissor(kx - 2, ky, kx + kb, ky + kh);
		for (int i = 0; i < liste.size(); i++) {
			int x = kx + i % spalten * (b + LUECKE), y = ky + i / spalten * (KARTE_H + LUECKE) - Math.round(scroll);
			if (y + KARTE_H < ky || y > ky + kh) continue;
			boolean ueber = inListe && Neon.ueber(mx, my, x, y, b, KARTE_H);
			if (ueber) unterMaus = liste.get(i).id();
			karte(g, mx, my, liste.get(i), x, y, b, ueber, Arrays.asList(rad).indexOf(liste.get(i).id()));
		}
		g.disableScissor();
		if (liste.isEmpty()) {
			boolean leer = filter == Filter.EIGENE && suche.getValue().isBlank();
			Ui.textMitte(g, font, leer ? "Noch keine eigenen Emotes" : "Nichts gefunden", kx + kb / 2f, ky + kh / 2f - 8, 0.9f, Ui.text());
			if (leer) Ui.textMitte(g, font, "Oben auf „Neues Emote“ klicken", kx + kb / 2f, ky + kh / 2f + 5, 0.75f, Ui.leise());
		}
		if (max > 0) {
			int bh = Math.max(14, kh * kh / inhaltHoehe);
			Ui.rund(g, kx + kb - 3, ky, 3, kh, 1.5f, 0x12FFFFFF);
			Ui.rund(g, kx + kb - 3, ky + (kh - bh) * scroll / max, 3, bh, 1.5f, Farben.alpha(Ui.akzent(), 190));
		}
		return unterMaus;
	}

	private void karte(GuiGraphics g, int mx, int my, Emote e, int x, int y, int b, boolean ueber, int imRad) {
		boolean zu = Emotes.gesperrt(e), eigen = EigeneEmotes.istEigen(e.id());
		float hv = Ui.weich("emote-karte:" + e.id(), ueber);
		float r = Math.min(Ui.radius(), 8);
		Ui.rund(g, x, y, b, KARTE_H, r, Ui.karte(hv));
		// ein Hauch der Emote-Farbe hinter der Figur
		Ui.rund(g, x + 3, y + 3, b - 6, 52, Math.max(0, r - 2), Farben.alpha(e.farbe(), Math.round(18 + 26 * hv)));
		Ui.rundRand(g, x, y, b, KARTE_H, r, 1, Ui.mische(Ui.rand(0), Farben.alpha(e.farbe(), 200), imRad >= 0 ? Math.max(0.45f, hv) : hv));
		// der eigene Spieler mit diesem Emote (bewegt sich, wenn die Maus darauf ist)
		EmoteSpieler.zeichne(g, e, ueber ? zeit() : 0.6f, x + 3, y + 3, x + b - 3, y + 55, 22);
		if (zu) EmoteRadScreen.schloss(g, x + b / 2f, y + 28, 12);
		Ui.textMitte(g, font, Ui.kuerzen(font, e.name(), 0.75f, b - 6), x + b / 2f, y + 59, 0.75f, zu ? Ui.leise() : Ui.text());
		String unter = zu ? (e.id().equals(kaufBereit) ? "Kaufen?" : Emotes.preis(e) + " Blätter")
				: imRad >= 0 ? platzName(imRad) : eigen ? (e.preis() == 0 ? "Eigenes · Gratis" : e.preis() + " Blätter") : Emotes.istGeste(e) ? "Geste" : "Tanz";
		Ui.textMitte(g, font, Ui.kuerzen(font, unter, 0.68f, b - 6), x + b / 2f, y + 69, 0.68f,
				zu ? Blätter.blattFarbe() : imRad >= 0 ? Ui.akzentText() : Ui.sehrLeise());

		if (!entwickler || !ueber) return;   // Werkzeuge für Entwickler
		int wx = x + b - 17;
		if (eigen) {
			werkzeug(g, mx, my, wx, y + 5, "stift", () -> bearbeite(e.id(), false));
			werkzeug(g, mx, my, wx, y + 20, "ebenen", () -> bearbeite(e.id(), true));
			werkzeug(g, mx, my, wx, y + 35, "muell", () -> loeschen = e);
		} else {
			werkzeug(g, mx, my, wx, y + 5, "stift", () -> minecraft.setScreen(new EmoteCreatorScreen(this, EmoteEntwurf.ausEmote(e), null)));
		}
	}

	private static String platzName(int platz) {
		int seite = platz / Emotes.PLAETZE;
		return "Platz " + (platz % Emotes.PLAETZE + 1) + (seite > 0 ? " · Seite " + (seite + 1) : "");
	}

	private void werkzeug(GuiGraphics g, int mx, int my, int x, int y, String symbol, Runnable aktion) {
		float hv = Ui.weich("emote-werkzeug:" + symbol, Neon.ueber(mx, my, x, y, 13, 13));
		Ui.rund(g, x, y, 13, 13, 4, Ui.mische(0xD0101820, Farben.alpha(symbol.equals("muell") ? Ui.ROT : Ui.akzent(), 170), hv));
		Ui.icon(g, symbol, x + 3, y + 3, 7, Ui.text());
		ziele.add("emote-werkzeug-" + symbol, x, y, 13, 13, aktion);
	}

	private void bearbeite(String id, boolean kopie) {
		EmoteEntwurf e = EigeneEmotes.entwurf(id);
		if (e == null) return;
		if (kopie) e.name = e.name.length() > 22 ? e.name.substring(0, 22) + " 2" : e.name + " 2";
		minecraft.setScreen(new EmoteCreatorScreen(this, e, kopie ? null : id));
	}

	private void loeschFrage(GuiGraphics g, int mx, int my) {
		ziele.leeren();
		g.fill(0, 0, width, height, 0x90000000);
		int b = 230, h = 84, x = (width - b) / 2, y = (height - h) / 2;
		Ui.fenster(g, x, y, b, h);
		Ui.textMitte(g, font, Ui.kuerzen(font, Sprache.t("Emote löschen:") + " " + loeschen.name(), 1f, b - 20), width / 2f, y + 14, 1f, Ui.text());
		Ui.textMitte(g, font, "Das lässt sich nicht rückgängig machen.", width / 2f, y + 30, 0.75f, Ui.leise());
		Ui.knopf(g, font, x + 12, y + 52, 100, 20, "Abbrechen", null, Ui.Art.HAUPT, Ui.weich("emote-nein", Neon.ueber(mx, my, x + 12, y + 52, 100, 20)), 0);
		ziele.add("emote-nein", x + 12, y + 52, 100, 20, () -> loeschen = null);
		Ui.knopf(g, font, x + b - 112, y + 52, 100, 20, "Löschen", "muell", Ui.Art.GEFAHR, Ui.weich("emote-ja", Neon.ueber(mx, my, x + b - 112, y + 52, 100, 20)), 0);
		ziele.add("emote-ja", x + b - 112, y + 52, 100, 20, () -> {
			try {
				EigeneEmotes.loesche(loeschen.id());
			} catch (IOException ex) {
				Hinweise.zeige("muell", "Löschen hat nicht geklappt", String.valueOf(ex.getMessage()), Ui.ROT);
			}
			loeschen = null;
		});
	}

	// ================================================================== Aktionen

	private void lege(int platz, String id) {
		Emotes.setzePlatz(platz, id);
		Emotes.gewaehlterPlatz = platz;
	}

	/** Erster Klick fragt nach, zweiter Klick kauft – damit nichts aus Versehen weg ist. */
	private void kaufe(Emote e) {
		int fehlt = Emotes.preis(e) - Blätter.blaetter();
		if (fehlt > 0) {
			kaufBereit = null;
			Hinweise.zeige("stern", "Noch nicht genug Blätter", "Es fehlen " + fehlt + " – hol dir Quests", Farben.NEON_CYAN);
		} else if (!e.id().equals(kaufBereit)) {
			kaufBereit = e.id();
			Hinweise.zeige("stern", "Für " + Emotes.preis(e) + " Blätter freischalten?", "Noch einmal klicken zum Kaufen", Farben.NEON_CYAN);
		} else {
			kaufBereit = null;
			if (!Blätter.kaufe("emote", e.id())) return;
			Hinweise.zeige("stern", Sprache.t(e.name()) + " freigeschaltet", "−" + Emotes.preis(e) + " Blätter", Blätter.rangFarbe());
			lege(Emotes.gewaehlterPlatz, e.id());
		}
	}

	private void klickTon() {
		minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0f));
	}

	// ================================================================== Eingabe

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doppelt) {
		boolean links = e.button() == InputConstants.MOUSE_BUTTON_LEFT, rechts = e.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		if (links && ziele.klick(e.x(), e.y())) return true;
		if (loeschen != null) return true;
		int feld = EmoteRadScreen.feld(radX, radY, radD, e.x(), e.y(), true);
		if (feld >= 0 && (links || rechts)) {
			int platz = seite() * Emotes.PLAETZE + feld;
			if (rechts) Emotes.setzePlatz(platz, "");
			else Emotes.gewaehlterPlatz = platz;
			klickTon();
			return true;
		}
		Emote unterMaus = links ? karteBei(e.x(), e.y()) : null;
		if (unterMaus != null) {
			setFocused(null);
			if (Emotes.gesperrt(unterMaus)) {
				klickTon();
				kaufe(unterMaus);
			} else {
				gezogen = unterMaus.id();
				zugX = e.x();
				zugY = e.y();
				zugBewegt = false;
			}
			return true;
		}
		return super.mouseClicked(e, doppelt);
	}

	private Emote karteBei(double mx, double my) {
		if (!Neon.ueber(mx, my, kx, ky, kb, kh)) return null;
		List<Emote> liste = sichtbare();
		int spalten = Math.max(1, (kb - 8 + LUECKE) / (KARTE_B + LUECKE));
		int b = (kb - 8 - (spalten - 1) * LUECKE) / spalten;
		int sp = (int) ((mx - kx) / (b + LUECKE)), ze = (int) ((my - ky + scroll) / (KARTE_H + LUECKE));
		boolean dazwischen = mx - kx - sp * (b + LUECKE) >= b || my - ky + scroll - ze * (KARTE_H + LUECKE) >= KARTE_H;
		int i = ze * spalten + sp;
		return sp >= spalten || dazwischen || i >= liste.size() ? null : liste.get(i);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (gezogen == null) return super.mouseDragged(e, dx, dy);
		if (Math.abs(e.x() - zugX) + Math.abs(e.y() - zugY) > 4) zugBewegt = true;
		return true;
	}

	/** Losgelassen: auf dem Rad → dieser Platz; nur geklickt → gewählter Platz (dann weiter zum nächsten). */
	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		if (gezogen == null) return super.mouseReleased(e);
		if (!zugBewegt) {
			int platz = Emotes.gewaehlterPlatz, erster = seite() * Emotes.PLAETZE;
			Emotes.setzePlatz(platz, gezogen);
			Emotes.gewaehlterPlatz = erster + (platz + 1) % Emotes.PLAETZE;
			klickTon();
		} else if (Math.hypot(e.x() - radX, e.y() - radY) <= radD / 2f) {
			int feld = EmoteRadScreen.feld(radX, radY, radD, e.x(), e.y(), false);
			if (feld >= 0) {
				lege(seite() * Emotes.PLAETZE + feld, gezogen);
				klickTon();
			}
		}
		gezogen = null;
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertikal) {
		if (loeschen != null || vertikal == 0) return true;
		if (Neon.ueber(mx, my, kx, ky, kb, kh)) scroll -= (float) (vertikal * 28);
		else blaettern(vertikal > 0 ? -1 : 1);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (e.key() == InputConstants.KEY_ESCAPE && loeschen != null) {
			loeschen = null;
			return true;
		}
		return super.keyPressed(e);
	}
}
