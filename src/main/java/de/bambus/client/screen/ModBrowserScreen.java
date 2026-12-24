package de.bambus.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import de.bambus.client.BambusClient;
import de.bambus.client.Farben;
import de.bambus.client.Hinweise;
import de.bambus.client.Sprache;
import de.bambus.client.mods.Hintergrund;
import de.bambus.client.mods.LiveLader;
import de.bambus.client.mods.Modrinth;
import de.bambus.client.mods.Mods;
import de.bambus.client.mods.Neustart;
import de.bambus.client.mods.WebP;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * MODS: Fabric-Mods von Modrinth im Spiel suchen und hinzufügen, installierte an- und ausschalten.
 *
 * <p>Jede neue Mod wird geprüft: Einfache Mods laufen sofort ({@link LiveLader}). Mods mit neuen Spielinhalten
 * laden im Hauptmenü ohne Neustart – läuft gerade eine Welt, warten sie dort. Mixin-Mods baut {@link de.bambus.client.mods.MixinLive}
 * live ein, wenn das gefahrlos geht. Was übrig bleibt (Access Widener, unsichere Mixins & Co.), sammelt der Bildschirm samt Grund und bietet „Jetzt neu starten“ an: Minecraft startet
 * in etwa einer halben Minute neu und verbindet sich wieder mit der Welt oder dem Server ({@link Neustart}).
 * Wer weiterspielt, bekommt die Änderungen beim nächsten Start.</p>
 */
public class ModBrowserScreen extends Screen {

	private static final int ZEILE = 40;
	private static final int GRUEN = 0xFF4ADE80;
	/** Hinweis „braucht einen Neustart“ – warm, damit er sich von „läuft schon“ abhebt. */
	private static final int BERNSTEIN = 0xFFFFC857;
	/** Hinweis „lädt im Hauptmenü“ – kühl, liegt zwischen „läuft schon“ und „braucht einen Neustart“. */
	private static final int HIMMEL = 0xFF7DD3FC;
	/** Suche und Prüfungen, Symbole und Downloads getrennt – so hält keins davon die anderen auf. */
	private static final ExecutorService ARBEIT = Executors.newCachedThreadPool(r -> faden(r, "Bambus Mods"));
	private static final ExecutorService SYMBOLE = Executors.newFixedThreadPool(3, r -> faden(r, "Bambus Mod-Symbole"));
	/** Eine Mod nach der anderen: Zwei, die dieselbe Bibliothek brauchen, laden sie sonst doppelt. */
	private static final ExecutorService DOWNLOADS = Executors.newSingleThreadExecutor(r -> faden(r, "Bambus Mod-Downloads"));

	private static Thread faden(Runnable r, String name) {
		Thread t = new Thread(r, name);
		t.setDaemon(true);
		return t;
	}

	private enum Seite { ENTDECKEN, INSTALLIERT }

	private static Seite letzteSeite = Seite.ENTDECKEN;

	private final Screen eltern;
	private final Ui.Ziele ziele = new Ui.Ziele();
	private final long offenSeit = System.currentTimeMillis();
	private Seite seite = letzteSeite;
	private EditBox suche;
	private int px, py, pb, ph, ly, lh;
	private float scroll;
	private int inhaltHoehe;

	// Entdecken
	private final List<Modrinth.Treffer> treffer = new ArrayList<>();
	private String gesucht;
	private long sucheAb;
	private int suchLauf;
	/** Seit wann die laufende Suche wartet – Modrinth ist manchmal sehr langsam. */
	private long suchBeginn;
	private boolean laedt, mehrDa = true;
	private String suchFehler;
	/** Dateiname (.jar) → Modrinth-Projekt (leer, wenn Modrinth die Datei nicht kennt). */
	private static final Map<String, String> PROJEKTE = new ConcurrentHashMap<>();
	/** Modrinth-Projekte, die gerade im Mods-Ordner liegen (siehe {@link #dateienLaden}). */
	private final Set<String> vorhanden = new HashSet<>();
	/** In diesem Bildschirm hinzugefügte Projekte. */
	private final Set<String> hinzugefuegt = new HashSet<>();
	/** Projekt-Id → Stand beim Hinzufügen (Text) bzw. Fehler (mit „!“ davor). */
	private final Map<String, String> stand = new HashMap<>();
	/** Projekt-Id → wie die hinzugefügte Mod läuft: sofort (true) oder nach dem Neustart, mit Grund. */
	private final Map<String, String> ergebnis = new HashMap<>();
	private final Set<String> liveGeladen = new HashSet<>(), imMenue = new HashSet<>();

	// Installiert
	private List<Mods.Datei> dateien = List.of();
	private int aenderungen;
	private long dateienStand;

	// Neustart
	private boolean frage;
	private List<String> probleme = List.of();
	/** Warum der Neustart nicht im Hintergrund geht (null = er geht). */
	private String nichtImHintergrund;
	private long neustartAb;
	private String meldung;
	private long meldungZeit;

	public ModBrowserScreen(Screen eltern) {
		super(Component.literal(Sprache.t("Mods")));
		this.eltern = eltern;
	}

	@Override
	protected void init() {
		String alt = suche == null ? "" : suche.getValue();
		suche = new EditBox(font, 0, 0, 100, 12, Component.literal(Sprache.t("Suche")));
		suche.setHint(Component.literal(Sprache.t("Mods auf Modrinth suchen …")));
		suche.setMaxLength(48);
		suche.setBordered(false);
		suche.setTextColor(0xFFFFFFFF);
		suche.setValue(alt);
		suche.setResponder(t -> sucheAb = System.currentTimeMillis() + 350);
		addRenderableWidget(suche);
		if (gesucht == null) {
			gesucht = alt;
			sucheStarten();
			ARBEIT.execute(() -> {
				projekteErmitteln();
				minecraft.execute(this::dateienLaden);
			});
		}
		dateienLaden();
	}

	// ================================================================== Daten

	private void sucheStarten() {
		int lauf = ++suchLauf;
		String text = gesucht;
		int ab = treffer.size();
		laedt = true;
		suchBeginn = System.currentTimeMillis();
		suchFehler = null;
		ARBEIT.execute(() -> {
			try {
				List<Modrinth.Treffer> neu = Modrinth.suche(text, ab);
				minecraft.execute(() -> {
					if (lauf != suchLauf) return;
					treffer.addAll(neu);
					mehrDa = neu.size() == 20;
					laedt = false;
				});
			} catch (Exception e) {
				minecraft.execute(() -> {
					if (lauf != suchLauf) return;
					suchFehler = e.getMessage();
					laedt = false;
				});
			}
		});
	}

	private void neueSuche() {
		gesucht = suche.getValue().trim();
		treffer.clear();
		scroll = 0;
		mehrDa = true;
		sucheStarten();
	}

	/** Fragt Modrinth, zu welchen Projekten die noch unbekannten Dateien im Mods-Ordner gehören. */
	private static synchronized void projekteErmitteln() {
		List<Mods.Datei> unbekannt = new ArrayList<>(Mods.dateien());
		unbekannt.removeIf(d -> PROJEKTE.containsKey(d.jarName()));
		if (unbekannt.isEmpty()) return;
		try {
			Map<String, String> p = Modrinth.projekte(unbekannt);
			for (Mods.Datei d : unbekannt) PROJEKTE.put(d.jarName(), p.getOrDefault(d.jarName(), ""));
		} catch (Exception offline) {
			// dann zeigt die Suche nicht an, was schon installiert ist – der nächste Versuch fragt noch einmal
		}
	}

	private void dateienLaden() {
		dateien = Mods.dateien();
		aenderungen = Mods.aenderungen();
		dateienStand = System.currentTimeMillis();
		vorhanden.clear();
		for (Mods.Datei d : dateien) vorhanden.add(PROJEKTE.getOrDefault(d.jarName(), ""));
		// wieder gelöscht: nicht mehr als „Hinzugefügt“ zeigen
		for (Set<String> s : List.of(hinzugefuegt, liveGeladen, imMenue, ergebnis.keySet())) s.retainAll(vorhanden);
	}

	private void hinzufuegen(Modrinth.Treffer t) {
		if (stand.containsKey(t.id()) && !stand.get(t.id()).startsWith("!")) return;
		stand.put(t.id(), stand.values().stream().allMatch(s -> s.startsWith("!")) ? "Startet …" : "Wartet …");
		Set<String> laufend = new HashSet<>();
		for (Modrinth.Treffer x : treffer) if (geladen(x)) laufend.add(x.id());
		DOWNLOADS.execute(() -> {
			try {
				projekteErmitteln();
				Modrinth.Ergebnis e = Modrinth.hinzufuegen(t, PROJEKTE, laufend, text -> minecraft.execute(() -> stand.put(t.id(), text)));
				PROJEKTE.putAll(e.projekte());
				List<String> neu = e.dateien();
				if (neu.isEmpty()) {
					minecraft.execute(() -> {
						stand.remove(t.id());
						dateienLaden();
						melde(t.titel() + " ist schon im Mods-Ordner");
					});
					return;
				}
				minecraft.execute(() -> stand.put(t.id(), "Prüft, ob es ohne Neustart geht …"));
				LiveLader.Pruefung pruefung = LiveLader.pruefeDateien(neu);
				minecraft.submit(() -> {
					String name = neu.size() > 1 ? t.titel() + " + " + (neu.size() - 1) + " Abhängigkeit" + (neu.size() > 2 ? "en" : "") : t.titel();
					boolean wartet = pruefung.imMenue() && !LiveLader.imHauptmenue();
					String grund = pruefung.gruende().isEmpty() ? LiveLader.ladeDateien(neu, pruefung) : pruefung.gruende().get(0);
					stand.remove(t.id());
					hinzugefuegt.add(t.id());
					boolean aus = grund != null && Mods.wirdAus(neu.get(0));
					ergebnis.put(t.id(), grund == null ? "Läuft schon – ohne Neustart" : aus ? "Gespeichert, aber aus – " + grund
							: wartet ? "Lädt im Hauptmenü – ohne Neustart · " + pruefung.inhalte().get(0) : "Gespeichert – läuft nach Neustart · " + grund);
					if (grund == null) liveGeladen.add(t.id());
					else if (wartet) imMenue.add(t.id());
					dateienLaden();
					if (grund == null) live(name);
					else if (wartet) melde(name + " lädt, sobald du im Hauptmenü bist");
					else if (aus) melde(t.titel() + " ist gespeichert, aber aus – " + grund);
					else melde(name + " ist gespeichert – läuft nach einem Neustart");
				}).join();   // die nächste Mod erst prüfen, wenn diese läuft – sie könnte sie brauchen
			} catch (Exception e) {
				minecraft.execute(() -> {
					stand.put(t.id(), "!" + (e.getMessage() == null ? "Hat nicht geklappt" : e.getMessage()));
					dateienLaden();
				});
			}
		});
	}

	/** Hinweis oben rechts – bleibt auch stehen, während Minecraft Texte und Texturen neu lädt. */
	private void live(String name) {
		Hinweise.zeige("mods", "Ohne Neustart geladen", name, GRUEN);
		melde(name + " läuft – ohne Neustart");
	}

	private void melde(String text) {
		meldung = text;
		meldungZeit = System.currentTimeMillis();
	}

	// ================================================================== Zeichnen

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		MenüStil.anwenden();
		if (minecraft.level != null) {
			super.renderBackground(g, mx, my, delta);
			g.fill(0, 0, width, height, 0x59000000);
		} else {
			float t = (System.currentTimeMillis() - offenSeit) / 1000f;
			if (!MenüHintergrund.zeichne(g, font, BambusClient.config.menueHintergrund, width, height, t)) {
				g.fillGradient(0, 0, width, height, 0xFF0B1A10, 0xFF050A08);
			}
			g.fill(0, 0, width, height, 0x80000000);
		}
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		ziele.leeren();
		MenüStil.anwenden();
		if (neustartAb > 0) {
			neustartBild(g);
			return;
		}
		if (sucheAb > 0 && System.currentTimeMillis() >= sucheAb) {
			sucheAb = 0;
			if (!suche.getValue().trim().equals(gesucht)) neueSuche();
		}
		if (System.currentTimeMillis() - dateienStand > 2000) dateienLaden();

		pb = Math.min(width - 20, 560);
		ph = Math.min(height - 20, 330);
		px = (width - pb) / 2;
		py = (height - ph) / 2;
		float auf = Ui.rein((System.currentTimeMillis() - offenSeit) / 1000f, 0, 0.22f);
		py += Math.round((1 - auf) * 12);
		int fmx = frage ? -1 : mx, fmy = frage ? -1 : my;

		Ui.schatten(g, px, py + 4, pb, ph, Ui.radius(), 16, 0x99000000);
		Ui.rund(g, px, py, pb, ph, Ui.radius(), MenüStil.clean() ? 0xEB1C1F24 : MenüStil.kompakt() ? 0xF50E0F12 : 0xEB0B1520);
		Ui.rundRand(g, px, py, pb, ph, Ui.radius(), 1, Ui.rand(0.3f));

		kopf(g, fmx, fmy);
		ly = py + 66;
		lh = ph - 66 - 40;
		suche.setVisible(seite == Seite.ENTDECKEN && !frage);

		g.enableScissor(px + 1, ly, px + pb - 1, ly + lh);
		int y0 = ly - Math.round(scroll);
		inhaltHoehe = seite == Seite.ENTDECKEN ? entdecken(g, fmx, fmy, y0) : installiert(g, fmx, fmy, y0);
		g.disableScissor();
		int max = Math.max(0, inhaltHoehe - lh);
		scroll = Math.max(0, Math.min(scroll, max));
		if (max > 0) {
			int bh = Math.max(14, lh * lh / inhaltHoehe);
			int by = ly + Math.round((lh - bh) * scroll / max);
			Ui.rund(g, px + pb - 7, ly, 3, lh, 1.5f, 0x12FFFFFF);
			Ui.rund(g, px + pb - 7, by, 3, bh, 1.5f, Farben.alpha(Ui.akzent(), 190));
		}
		// weiterladen, wenn das Ende der Liste in Sicht kommt
		if (seite == Seite.ENTDECKEN && mehrDa && !laedt && suchFehler == null && !treffer.isEmpty() && scroll > max - ZEILE * 3) sucheStarten();

		fuss(g, fmx, fmy);
		super.render(g, fmx, fmy, delta);
		if (frage) {
			ziele.leeren();
			frageFenster(g, mx, my);
		}
	}

	private void kopf(GuiGraphics g, int mx, int my) {
		int x = px + 14;
		Ui.icon(g, "mods", x, py + 12, 12, Ui.akzentText());
		Ui.text(g, font, "Mods", x + 18, py + 13, 1f, Ui.text());
		Ui.text(g, font, "Modrinth · Minecraft " + BambusClient.MINECRAFT, x + 18 + Ui.breite(font, "Mods", 1f) + 7, py + 14, 0.75f, Ui.leise());

		int s = 16, sx = px + pb - s - 8, sy = py + 8;
		float h = Ui.weich("mods-schliessen", Neon.ueber(mx, my, sx, sy, s, s));
		if (h > 0.01f) Ui.rund(g, sx, sy, s, s, Ui.radiusKlein(), Farben.alpha(Ui.ROT, Math.round(60 * h)));
		Ui.icon(g, "x", sx + 4, sy + 4, 8, Ui.mische(Ui.leise(), Ui.text(), h));
		ziele.add("schliessen", sx, sy, s, s, this::onClose);

		String[][] tabs = {{"Entdecken", "suche"}, {"Installiert", "ordner"}};
		Runnable[] aktionen = {() -> wechsle(Seite.ENTDECKEN), () -> wechsle(Seite.INSTALLIERT)};
		Ui.tabLeiste(g, font, ziele, mx, my, x, py + 34, tabs, seite.ordinal(), aktionen, "mods-tabs", false);

		int tb = Ui.tabBreite(font, tabs, false);
		if (seite == Seite.ENTDECKEN) {
			float fx = x + tb + 8, fb = px + pb - 14 - fx;
			boolean fokus = suche.isFocused();
			Ui.rund(g, fx, py + 34, fb, 22, Ui.radiusKlein(), Ui.karte(fokus ? 1 : 0));
			Ui.rundRand(g, fx, py + 34, fb, 22, Ui.radiusKlein(), 1, fokus ? Farben.alpha(Ui.akzent(), 200) : Ui.rand(0));
			Ui.icon(g, "suche", fx + 7, py + 40, 10, Ui.leise());
			suche.setX(Math.round(fx + 22));
			suche.setY(py + 41);
			suche.setWidth(Math.round(fb - 30));
		} else {
			String info = dateien.size() == 1 ? "1 Datei im Mods-Ordner" : dateien.size() + " Dateien im Mods-Ordner";
			Ui.text(g, font, info, px + pb - 14 - Ui.breite(font, info, 0.75f), py + 42, 0.75f, Ui.leise());
			int ox = x + tb + 8;
			float hv = Ui.weich("mods-ordner", Neon.ueber(mx, my, ox, py + 34, 22, 22));
			Ui.karte(g, ox, py + 34, 22, 22, hv);
			Ui.icon(g, "ordner", ox + 6, py + 40, 10, Ui.mische(Ui.leise(), Ui.text(), hv));
			ziele.add("mods-ordner", ox, py + 34, 22, 22, () -> Util.getPlatform().openPath(Mods.ordner()));
		}
	}

	private void wechsle(Seite neu) {
		seite = neu;
		letzteSeite = neu;
		scroll = 0;
		if (neu == Seite.INSTALLIERT) dateienLaden();
	}

	// ------------------------------------------------------------ Entdecken

	private int entdecken(GuiGraphics g, int mx, int my, int y0) {
		int x = px + 12, b = pb - 26;
		int y = y0;
		for (Modrinth.Treffer t : treffer) {
			if (y + ZEILE > ly - ZEILE && y < ly + lh + ZEILE) trefferZeile(g, mx, my, t, x, y, b);
			y += ZEILE;
		}
		if (laedt) {
			Ui.textMitte(g, font, treffer.isEmpty() ? "Lade Mods von Modrinth …" : "Lade mehr …", px + pb / 2f, y + 10, 0.8f, Ui.leise());
			if (System.currentTimeMillis() - suchBeginn > 8000) {
				Ui.textMitte(g, font, "Modrinth antwortet gerade langsam – einen Moment …", px + pb / 2f, y + 22, 0.7f, Ui.leise());
				y += 12;
			}
			y += 30;
		} else if (suchFehler != null) {
			Ui.textMitte(g, font, suchFehler, px + pb / 2f, y + 10, 0.8f, Ui.ROT);
			knopf(g, mx, my, "Nochmal", "neu", Ui.Art.NORMAL, Math.round(px + pb / 2f - 40), y + 24, 80, 18, true, this::sucheStarten, true);
			y += 50;
		} else if (treffer.isEmpty()) {
			Ui.textMitte(g, font, "Nichts gefunden für „" + gesucht + "“", px + pb / 2f, y + 10, 0.8f, Ui.leise());
			y += 30;
		}
		return y - y0;
	}

	private void trefferZeile(GuiGraphics g, int mx, int my, Modrinth.Treffer t, int x, int y, int b) {
		int h = ZEILE - 4;
		boolean ueber = imListenbereich(mx, my) && Neon.ueber(mx, my, x, y, b, h);
		Ui.karte(g, x, y, b, h, Ui.weich("mods-z:" + t.id(), ueber));
		Symbolbild.zeichne(g, font, t.icon(), t.titel(), x + 6, y + 6, 24);

		int kb = 96, kx = x + b - kb - 8;
		int tx = x + 38;
		String titel = Ui.kuerzen(font, t.titel(), 1f, kx - tx - 70);
		Ui.text(g, font, titel, tx, y + 7, 1f, Ui.text());
		Ui.text(g, font, Ui.kuerzen(font, (Sprache.englisch() ? "by " : "von ") + t.autor(), 0.7f, kx - tx - Ui.breite(font, titel, 1f) - 14),
				tx + Ui.breite(font, titel, 1f) + 6, y + 8, 0.7f, Ui.sehrLeise());
		String info = ergebnis.get(t.id());
		if (info != null) {
			int farbe = liveGeladen.contains(t.id()) ? GRUEN : imMenue.contains(t.id()) ? HIMMEL : BERNSTEIN;
			Ui.text(g, font, Ui.kuerzen(font, Sprache.t(info), 0.75f, kx - tx - 12), tx, y + 21, 0.75f, farbe);
		} else {
			Ui.text(g, font, Ui.kuerzen(font, t.text(), 0.75f, kx - tx - 12), tx, y + 21, 0.75f, Ui.leise());
		}
		String dl = zahl(t.downloads());
		Ui.icon(g, "runter", kx - Ui.breite(font, dl, 0.7f) - 20, y + 14, 8, Ui.sehrLeise());
		Ui.text(g, font, dl, kx - Ui.breite(font, dl, 0.7f) - 9, y + 15, 0.7f, Ui.sehrLeise());

		String s = stand.get(t.id());
		int ky = y + (h - 18) / 2;
		if (s != null && !s.startsWith("!")) {
			Ui.text(g, font, Ui.kuerzen(font, s, 0.7f, kb + 30), kx + kb - Math.min(kb + 30, Ui.breite(font, s, 0.7f)), ky + 5, 0.7f, Ui.akzentText());
			float puls = (System.currentTimeMillis() % 1200) / 1200f;
			Ui.rund(g, kx, ky + 16, kb, 2, 1, 0x22FFFFFF);
			Ui.rund(g, kx + (kb - 24) * puls, ky + 16, 24, 2, 1, Ui.akzent());
		} else if (vorhanden.contains(t.id()) || geladen(t)) {
			knopf(g, mx, my, hinzugefuegt.contains(t.id()) ? "Hinzugefügt" : "Installiert", "haken", Ui.Art.LEISE, kx, ky, kb, 18, false, null, true);
		} else {
			if (s != null) {
				String f = s.substring(1);
				Ui.text(g, font, Ui.kuerzen(font, f, 0.65f, kx - tx - 12), tx, y + 30, 0.65f, Ui.ROT);
			}
			knopf(g, mx, my, s != null ? "Nochmal" : "Hinzufügen", s != null ? "neu" : "plus", Ui.Art.NORMAL, kx, ky, kb, 18, true,
					() -> hinzufuegen(t), true);
		}
	}

	// ------------------------------------------------------------ Installiert

	private int installiert(GuiGraphics g, int mx, int my, int y0) {
		int x = px + 12, b = pb - 26;
		int y = y0;
		if (dateien.isEmpty()) {
			Ui.textMitte(g, font, "Keine Mods im Mods-Ordner", px + pb / 2f, y + 12, 0.8f, Ui.leise());
			return 30;
		}
		for (Mods.Datei d : dateien) {
			if (y + ZEILE > ly - ZEILE && y < ly + lh + ZEILE) dateiZeile(g, mx, my, d, x, y, b);
			y += ZEILE;
		}
		return y - y0;
	}

	private void dateiZeile(GuiGraphics g, int mx, int my, Mods.Datei d, int x, int y, int b) {
		int h = ZEILE - 4;
		Mods.Zustand z = Mods.zustand(d);
		boolean ueber = imListenbereich(mx, my) && Neon.ueber(mx, my, x, y, b, h);
		Ui.karte(g, x, y, b, h, Ui.weich("mods-d:" + d.jarName(), ueber));
		float alt = Ui.deck;
		boolean leise = z == Mods.Zustand.AUS || z == Mods.Zustand.WIRD_AUS;
		if (leise) Ui.deck = 0.55f;
		Symbolbild.zeichneJar(g, font, d, x + 6, y + 6, 24);
		int tx = x + 38;
		String titel = Ui.kuerzen(font, d.name, 1f, b - 230);
		Ui.text(g, font, titel, tx, y + 7, 1f, Ui.text());
		Ui.text(g, font, d.version, tx + Ui.breite(font, titel, 1f) + 6, y + 8, 0.7f, Ui.sehrLeise());
		List<String> grund = z == Mods.Zustand.NEU || z == Mods.Zustand.WIRD_AN || z == Mods.Zustand.WIRD_AUS ? Mods.neustartGrund(d) : List.of();
		if (!grund.isEmpty()) {
			boolean menue = Mods.wartetAufMenue(d);
			String text = (menue ? "Lädt im Hauptmenü: " : z == Mods.Zustand.WIRD_AUS ? "Bleibt aus: " : "Braucht Neustart: ") + String.join(", ", grund);
			Ui.text(g, font, Ui.kuerzen(font, Sprache.t(text), 0.75f, b - 200), tx, y + 21, 0.75f, menue ? HIMMEL : BERNSTEIN);
		} else {
			Ui.text(g, font, Ui.kuerzen(font, d.beschreibung.isEmpty() ? d.pfad.getFileName().toString() : d.beschreibung, 0.75f, b - 200),
					tx, y + 21, 0.75f, Ui.leise());
		}
		Ui.deck = alt;

		// Zustand als Pille
		String[] p = switch (z) {
			case AKTIV -> new String[]{"Aktiv", null};
			case LIVE -> new String[]{"Live · ohne Neustart", "g"};
			case NEU -> Mods.wartetAufMenue(d) ? new String[]{"Neu · im Hauptmenü", "h"} : new String[]{"Neu · nach Neustart", "a"};
			case WIRD_AN -> Mods.wartetAufMenue(d) ? new String[]{"An · im Hauptmenü", "h"} : new String[]{"An · nach Neustart", "a"};
			case WIRD_AUS -> new String[]{"Aus · nach Neustart", "r"};
			case AUS -> new String[]{"Aus", null};
		};
		int farbe = p[1] == null ? (z == Mods.Zustand.AKTIV ? GRUEN : Ui.sehrLeise()) : p[1].equals("g") ? GRUEN : p[1].equals("h") ? HIMMEL : p[1].equals("a") ? Ui.akzentText() : Ui.ROT;
		int pw = Ui.breite(font, p[0], 0.7f) + 12;
		int sx = x + b - 34;
		int pxl = sx - pw - 10, pyl = y + (h - 12) / 2;
		Ui.rund(g, pxl, pyl, pw, 12, 6, Farben.alpha(farbe, 34));
		Ui.text(g, font, p[0], pxl + 6, pyl + 3, 0.7f, farbe);

		if (Mods.geschuetzt(d)) {
			Ui.icon(g, "haken", sx + 6, y + (h - 10) / 2f, 10, Ui.sehrLeise());
		} else if (z == Mods.Zustand.NEU) {
			float hv = Ui.weich("mods-weg:" + d.jarName(), imListenbereich(mx, my) && Neon.ueber(mx, my, sx, y + 8, 22, 20));
			if (hv > 0.01f) Ui.rund(g, sx, y + 8, 22, 20, Ui.radiusKlein(), Farben.alpha(Ui.ROT, Math.round(50 * hv)));
			Ui.icon(g, "muell", sx + 6, y + 13, 10, Ui.mische(Ui.leise(), Ui.ROT, hv));
			bereich("weg:" + d.jarName(), sx, y + 8, 22, 20, () -> umschalten(d));
		} else {
			boolean an = z == Mods.Zustand.AKTIV || z == Mods.Zustand.LIVE || z == Mods.Zustand.WIRD_AN;
			schalter(g, sx + 1, y + (h - 11) / 2, an, d.jarName());
			bereich("an:" + d.jarName(), sx - 2, y + 6, 28, h - 12, () -> umschalten(d));
		}
	}

	private void umschalten(Mods.Datei d) {
		boolean wirdAn = Mods.zustand(d) == Mods.Zustand.AUS;
		String fehler = Mods.umschalten(d);
		if (fehler != null) melde(fehler);
		else if (wirdAn) einschalten(d);
		dateienLaden();
	}

	/** Wieder eingeschaltete Mod: läuft sie auch ohne Neustart? */
	private void einschalten(Mods.Datei d) {
		List<String> jar = List.of(d.jarName());
		ARBEIT.execute(() -> {
			LiveLader.Pruefung pruefung = LiveLader.pruefeDateien(jar);
			if (!pruefung.gruende().isEmpty()) return;
			minecraft.execute(() -> {
				if (LiveLader.ladeDateien(jar, pruefung) == null) live(d.name);
				dateienLaden();
			});
		});
	}

	private void schalter(GuiGraphics g, int x, int y, boolean an, String schluessel) {
		float k = Ui.weich("mods-schalter:" + schluessel, an);
		int b = 20, h = 11;
		float r = MenüStil.kompakt() ? 0 : h / 2f;
		Ui.rund(g, x, y, b, h, r, Ui.mische(0xFF2E333B, Ui.akzent(), k));
		float kx = x + 1.5f + (b - h) * k;
		Ui.rund(g, kx, y + 1.5f, h - 3, h - 3, MenüStil.kompakt() ? 0 : (h - 3) / 2f, Ui.mische(0xFFB8C0CA, 0xFFFFFFFF, k));
	}

	// ------------------------------------------------------------ Fuß

	/** Statt der Neustart-Knöpfe: Ein neues Minecraft lädt schon im Hintergrund. */
	private void hintergrundFuss(GuiGraphics g, int mx, int my, int y, int h, int rechts) {
		boolean fertig = Hintergrund.stand() == Hintergrund.Stand.FERTIG;
		String ziel = Neustart.ziel(minecraft);
		Ui.rund(g, px + 14, y + 6, 8, 8, 4, fertig ? 0xFF4ADE80 : Ui.akzent());
		Ui.text(g, font, fertig ? "Neues Minecraft ist bereit" : "Neues Minecraft lädt im Hintergrund … " + Hintergrund.sekunden() + " s",
				px + 28, y + 3, 0.8f, Ui.text());
		Ui.text(g, font, !fertig ? "Spiel einfach weiter – Bambus sagt Bescheid" : ziel != null ? "Danach geht es zurück: " + ziel : "Der Wechsel dauert nur einen Moment",
				px + 28, y + 13, 0.65f, Ui.leise());
		if (fertig) {
			int wb = Ui.breite(font, Ui.label("Jetzt wechseln"), 0.85f) + 40;
			knopf(g, mx, my, "Jetzt wechseln", "neu", Ui.Art.HAUPT, rechts - wb, y, wb, h, true, Hintergrund::wechseln, false);
			rechts -= wb + 6;
		}
		knopf(g, mx, my, "Abbrechen", null, Ui.Art.NORMAL, rechts - 84, y, 84, h, true, Hintergrund::abbrechen, false);
	}

	private void fuss(GuiGraphics g, int mx, int my) {
		int y = py + ph - 30, h = 20;
		Ui.rund(g, px + 12, y - 7, pb - 24, 1, 0, Ui.rand(0));
		String grund = Neustart.warumNicht();
		int rechts = px + pb - 12;
		if (Hintergrund.nimmVerworfen()) melde(Sprache.t(Hintergrund.VERWORFEN));
		if (Hintergrund.stand() != Hintergrund.Stand.AUS) {
			hintergrundFuss(g, mx, my, y, h, rechts);
			return;
		}
		if (aenderungen > 0) {
			Ui.rund(g, px + 14, y + 6, 8, 8, 4, Ui.akzent());
			String text = aenderungen == 1 ? "1 Änderung – gilt nach einem Neustart" : aenderungen + " Änderungen – gelten nach einem Neustart";
			Ui.text(g, font, text, px + 28, y + 3, 0.8f, Ui.text());
			String danach = Mods.wartetEtwas() ? "Oder ins Hauptmenü gehen: neue Inhalte laden dort ohne Neustart" : "Oder einfach weiterspielen: dann beim nächsten Start";
			Ui.text(g, font, grund != null ? grund + " – sie gelten beim nächsten Start" : danach,
					px + 28, y + 13, 0.65f, Ui.leise());
			if (grund == null) {
				int nb = Ui.breite(font, Ui.label("Jetzt neu starten"), 0.85f) + 40;
				knopf(g, mx, my, "Jetzt neu starten", "neu", Ui.Art.HAUPT, rechts - nb, y, nb, h, true, this::frageStellen, false);
				rechts -= nb + 6;
			}
			knopf(g, mx, my, "Später", null, Ui.Art.NORMAL, rechts - 64, y, 64, h, true, this::onClose, false);
		} else {
			String zurueck = Neustart.zurueckgenommen();
			String hinweis = meldungAktiv() ? meldung : zurueck != null ? zurueck : seite == Seite.ENTDECKEN
					? "Einfache und viele Mixin-Mods laufen sofort, neue Inhalte im Hauptmenü, der Rest nach einem Neustart."
					: "Bambus und die Fabric API bleiben immer an.";
			Ui.text(g, font, Ui.kuerzen(font, Sprache.t(hinweis), 0.75f, pb - 130), px + 14, y + 6, 0.75f, meldungAktiv() ? Ui.akzentText() : zurueck != null ? Ui.ROT : Ui.leise());
			knopf(g, mx, my, "Fertig", "haken", Ui.Art.HAUPT, rechts - 80, y, 80, h, true, this::onClose, false);
		}
		if (aenderungen > 0 && meldungAktiv()) {
			int mb = Ui.breite(font, meldung, 0.75f) + 20;
			Ui.rund(g, px + (pb - mb) / 2f, py + ph - 56, mb, 16, 8, 0xE0101820);
			Ui.textMitte(g, font, meldung, px + pb / 2f, py + ph - 52, 0.75f, Ui.akzentText());
		}
	}

	private boolean meldungAktiv() {
		return meldung != null && System.currentTimeMillis() - meldungZeit < 4000;
	}

	// ------------------------------------------------------------ Neustart

	private void frageStellen() {
		dateienLaden();
		probleme = Mods.pruefe();
		nichtImHintergrund = Hintergrund.warumNicht();
		frage = true;
		suche.setFocused(false);
	}

	private void frageFenster(GuiGraphics g, int mx, int my) {
		g.fill(0, 0, width, height, 0x88000000);
		int fb = Math.min(width - 30, 340);
		boolean hintergrund = nichtImHintergrund == null;
		List<String> zeilen = new ArrayList<>();
		String ziel = Neustart.ziel(minecraft);
		if (hintergrund) {
			zeilen.add("Im Hintergrund: Du spielst weiter, bis das neue Minecraft geladen ist.");
			zeilen.add("Währenddessen kann das Spiel etwas ruckeln.");
		} else {
			zeilen.add(nichtImHintergrund + ".");
			zeilen.add("Der normale Neustart dauert etwa eine halbe Minute.");
		}
		zeilen.add(ziel != null ? "Danach geht es automatisch zurück: " + ziel : "Danach landest du im Hauptmenü.");
		int fh = 80 + zeilen.size() * 11 + (probleme.isEmpty() ? 0 : 18 + Math.min(4, probleme.size()) * 11);
		int fx = (width - fb) / 2, fy = (height - fh) / 2;
		Ui.schatten(g, fx, fy + 4, fb, fh, Ui.radius(), 14, 0xAA000000);
		Ui.rund(g, fx, fy, fb, fh, Ui.radius(), MenüStil.clean() ? 0xF21C1F24 : MenüStil.kompakt() ? 0xFA0E0F12 : 0xF20B1520);
		Ui.rundRand(g, fx, fy, fb, fh, Ui.radius(), 1, Ui.rand(0.4f));
		Ui.icon(g, "neu", fx + 14, fy + 14, 12, Ui.akzentText());
		Ui.text(g, font, "Minecraft neu starten?", fx + 32, fy + 15, 1f, Ui.text());
		int y = fy + 36;
		for (String z : zeilen) {
			Ui.text(g, font, Ui.kuerzen(font, z, 0.8f, fb - 28), fx + 14, y, 0.8f, Ui.leise());
			y += 11;
		}
		if (!probleme.isEmpty()) {
			y += 5;
			Ui.text(g, font, "Bambus hat Probleme gefunden:", fx + 14, y, 0.8f, Ui.ROT);
			y += 12;
			for (int i = 0; i < Math.min(4, probleme.size()); i++) {
				String z = i == 3 && probleme.size() > 4 ? "… und " + (probleme.size() - 3) + " weitere" : "• " + probleme.get(i);
				Ui.text(g, font, Ui.kuerzen(font, z, 0.75f, fb - 28), fx + 14, y, 0.75f, Ui.text());
				y += 11;
			}
			Ui.text(g, font, Ui.kuerzen(font, "Startet Minecraft nicht, nimmt Bambus die Änderungen zurück.", 0.65f, fb - 28), fx + 14, y + 1, 0.65f, Ui.sehrLeise());
		}
		int ky = fy + fh - 30;
		int kx = fx + fb - 14;
		if (hintergrund) {
			int hb = Ui.breite(font, Ui.label("Im Hintergrund"), 0.85f) + 40;
			kx -= hb;
			knopf(g, mx, my, "Im Hintergrund", "neu", probleme.isEmpty() ? Ui.Art.HAUPT : Ui.Art.GEFAHR, kx, ky, hb, 20, true, () -> {
				frage = false;
				String fehler = Hintergrund.starten();
				if (fehler != null) melde(fehler);
			}, false);
			kx -= 6;
		}
		String los = hintergrund ? "Sofort" : probleme.isEmpty() ? "Neu starten" : "Trotzdem";
		int lb = Ui.breite(font, Ui.label(los), 0.85f) + (hintergrund ? 24 : 40);
		kx -= lb;
		knopf(g, mx, my, los, hintergrund ? null : "neu", hintergrund ? Ui.Art.NORMAL : probleme.isEmpty() ? Ui.Art.HAUPT : Ui.Art.GEFAHR, kx, ky, lb, 20, true, () -> {
			frage = false;
			neustartAb = System.currentTimeMillis();
		}, false);
		knopf(g, mx, my, "Abbrechen", null, Ui.Art.NORMAL, kx - 6 - 84, ky, 84, 20, true, () -> frage = false, false);
	}

	/** Kurzer Abschied, dann beendet sich Minecraft (ein Bild später, damit er zu sehen ist). */
	private void neustartBild(GuiGraphics g) {
		g.fill(0, 0, width, height, 0xE6050A08);
		Neon.logo(g, width / 2 - 8, height / 2 - 30, 16);
		Ui.textMitte(g, font, "Minecraft startet neu …", width / 2f, height / 2f - 6, 1f, Ui.text());
		String ziel = Neustart.ziel(minecraft);
		Ui.textMitte(g, font, ziel != null ? "Gleich geht es zurück: " + ziel : "Gleich geht es weiter", width / 2f, height / 2f + 8, 0.75f, Ui.leise());
		if (System.currentTimeMillis() - neustartAb > 120) {
			neustartAb = 0;
			String fehler = Neustart.jetzt(minecraft);
			if (fehler != null) melde(fehler);
		}
	}

	// ------------------------------------------------------------ Bausteine

	private void knopf(GuiGraphics g, int mx, int my, String text, String symbol, Ui.Art art, int x, int y, int b, int h,
					   boolean aktiv, Runnable aktion, boolean inListe) {
		boolean ueber = (!inListe || imListenbereich(mx, my)) && Neon.ueber(mx, my, x, y, b, h);
		float hv = aktiv ? Ui.weich("mods-k:" + text + ":" + x + ":" + y, ueber) : 0f;
		Ui.knopf(g, font, x, y, b, h, text, symbol, art, hv, ziele.druck("k:" + text + x + ":" + y));
		if (aktiv && aktion != null) {
			if (inListe) bereich("k:" + text + x + ":" + y, x, y, b, h, aktion);
			else ziele.add("k:" + text + x + ":" + y, x, y, b, h, aktion);
		}
	}

	/** Klickfläche, die nur im sichtbaren Teil der Liste zählt. */
	private void bereich(String schluessel, float x, float y, float b, float h, Runnable aktion) {
		float oben = Math.max(y, ly), unten = Math.min(y + h, ly + lh);
		if (unten > oben) ziele.add(schluessel, x, oben, b, unten - oben, aktion);
	}

	/** Läuft die Mod schon (Mod-Id = Slug, z. B. „sodium“, oder ohne Bindestriche)? */
	private static boolean geladen(Modrinth.Treffer t) {
		net.fabricmc.loader.api.FabricLoader f = net.fabricmc.loader.api.FabricLoader.getInstance();
		return f.isModLoaded(t.slug()) || f.isModLoaded(t.slug().replace("-", "")) || f.isModLoaded(t.slug().replace('-', '_'));
	}

	private boolean imListenbereich(int mx, int my) {
		return Neon.ueber(mx, my, px, ly, pb, lh);
	}

	private static String zahl(long n) {
		if (n >= 1_000_000) return String.format(Locale.ROOT, "%.1f Mio.", n / 1_000_000.0).replace('.', Sprache.englisch() ? '.' : ',').replace(" Mio.", Sprache.englisch() ? "M" : " Mio.");
		if (n >= 1_000) return (n / 1000) + (Sprache.englisch() ? "k" : " Tsd.");
		return String.valueOf(n);
	}

	// ================================================================== Eingabe

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doppelt) {
		if (neustartAb > 0) return true;
		if (e.button() == InputConstants.MOUSE_BUTTON_LEFT && ziele.klick(e.x(), e.y())) return true;
		if (frage) return true;
		return super.mouseClicked(e, doppelt);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertikal) {
		if (!frage && Neon.ueber(mx, my, px, ly, pb, lh)) {
			scroll -= (float) (vertikal * 24);
			return true;
		}
		return super.mouseScrolled(mx, my, horizontal, vertikal);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (e.key() == InputConstants.KEY_ESCAPE) {
			if (frage) frage = false;
			else onClose();
			return true;
		}
		if ((e.key() == InputConstants.KEY_RETURN || e.key() == InputConstants.KEY_NUMPADENTER) && suche.isFocused()) {
			sucheAb = 0;
			neueSuche();
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public void onClose() {
		Neustart.vergiss();
		minecraft.setScreen(eltern);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ================================================================== Symbole

	/** Icons der Mods: von Modrinth (Adresse) oder aus der Jar; fehlt eins, steht der Anfangsbuchstabe da. */
	private static final class Symbolbild {
		private static final Map<String, Identifier> FERTIG = new HashMap<>();
		private static final Set<String> UNTERWEGS = new HashSet<>();
		private static int nr;

		static void zeichne(GuiGraphics g, net.minecraft.client.gui.Font font, String url, String name, int x, int y, int groesse) {
			Identifier id = url == null || url.isEmpty() ? null : FERTIG.get(url);
			if (id == null && url != null && !url.isEmpty() && UNTERWEGS.add(url)) {
				SYMBOLE.execute(() -> {
					try {
						byte[] daten = Modrinth.holeBytes(url);
						Minecraft.getInstance().execute(() -> registrieren(url, daten));
					} catch (Exception ignoriert) {
						// bleibt beim Buchstaben
					}
				});
			}
			male(g, font, id, name, x, y, groesse);
		}

		static void zeichneJar(GuiGraphics g, net.minecraft.client.gui.Font font, Mods.Datei d, int x, int y, int groesse) {
			String schluessel = "jar:" + d.pfad.getFileName() + ":" + d.version;
			if (!FERTIG.containsKey(schluessel) && UNTERWEGS.add(schluessel)) {
				byte[] icon = d.icon;
				if (icon != null) registrieren(schluessel, icon);
			}
			male(g, font, FERTIG.get(schluessel), d.name, x, y, groesse);
		}

		private static void male(GuiGraphics g, net.minecraft.client.gui.Font font, Identifier id, String name, int x, int y, int groesse) {
			Ui.rund(g, x - 1, y - 1, groesse + 2, groesse + 2, Ui.radiusKlein(), 0x1FFFFFFF);
			if (id == null) {
				String b = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
				Ui.textMitte(g, font, b, x + groesse / 2f, y + (groesse - 8) / 2f, 1f, Ui.leise());
				return;
			}
			int s = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
			int a = Math.round(255 * Math.max(0, Math.min(1, Ui.deck)));
			g.pose().pushMatrix();
			g.pose().scale(1f / s, 1f / s);
			g.blit(RenderPipelines.GUI_TEXTURED, id, x * s, y * s, 0f, 0f, groesse * s, groesse * s, 64, 64, 64, 64, (a << 24) | 0xFFFFFF);
			g.pose().popMatrix();
		}

		private static void registrieren(String schluessel, byte[] daten) {
			NativeImage bild = bild(daten);
			if (bild == null) return;
			if (FERTIG.size() > 200) {   // nicht endlos Texturen sammeln
				for (Identifier id : FERTIG.values()) Minecraft.getInstance().getTextureManager().release(id);
				FERTIG.clear();
				UNTERWEGS.clear();
			}
			Identifier id = Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "mods/symbol" + (nr++));
			Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "bambus mod-symbol", bild));
			FERTIG.put(schluessel, id);
		}

		/** PNG direkt, andere Formate (JPEG, GIF) über ImageIO; auf 64 × 64 verkleinert, Seitenverhältnis bleibt. */
		private static NativeImage bild(byte[] daten) {
			try {
				NativeImage roh;
				WebP.Bild webp;
				if (daten.length > 4 && (daten[0] & 0xFF) == 0x89 && daten[1] == 'P' && daten[2] == 'N' && daten[3] == 'G') {
					roh = NativeImage.read(daten);
				} else if ((webp = WebP.lies(daten)) != null) {   // Modrinth liefert Icons als WebP
					roh = new NativeImage(webp.breite(), webp.hoehe(), false);
					for (int y = 0; y < webp.hoehe(); y++) for (int x = 0; x < webp.breite(); x++) roh.setPixel(x, y, webp.argb()[y * webp.breite() + x]);
				} else {
					java.awt.image.BufferedImage b = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(daten));
					if (b == null) return null;
					roh = new NativeImage(b.getWidth(), b.getHeight(), false);
					for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) roh.setPixel(x, y, b.getRGB(x, y));
				}
				NativeImage klein = verkleinern(roh);
				if (klein != roh) roh.close();
				return klein;
			} catch (Throwable t) {   // auch fehlendes ImageIO in schlanken Java-Laufzeiten
				return null;
			}
		}

		/** Weich auf 64 × 64 (Mittelwert der Pixel, Alpha gewichtet). */
		private static NativeImage verkleinern(NativeImage roh) {
			int w = roh.getWidth(), h = roh.getHeight();
			if (w == 64 && h == 64) return roh;
			float f = 64f / Math.max(w, h);
			int zb = Math.max(1, Math.round(w * f)), zh = Math.max(1, Math.round(h * f));
			int ox = (64 - zb) / 2, oy = (64 - zh) / 2;
			NativeImage neu = new NativeImage(64, 64, true);
			for (int ty = 0; ty < zh; ty++) {
				int y0 = ty * h / zh, y1 = Math.max(y0 + 1, (ty + 1) * h / zh);
				for (int tx = 0; tx < zb; tx++) {
					int x0 = tx * w / zb, x1 = Math.max(x0 + 1, (tx + 1) * w / zb);
					long a = 0, r = 0, gr = 0, bl = 0;
					int n = 0;
					for (int y = y0; y < y1; y++) {
						for (int x = x0; x < x1; x++) {
							int c = roh.getPixel(x, y), al = c >>> 24;
							a += al;
							r += (long) ((c >> 16) & 255) * al;
							gr += (long) ((c >> 8) & 255) * al;
							bl += (long) (c & 255) * al;
							n++;
						}
					}
					int ca = (int) (a / n);
					int cr = a == 0 ? 0 : (int) (r / a), cg = a == 0 ? 0 : (int) (gr / a), cb = a == 0 ? 0 : (int) (bl / a);
					neu.setPixel(ox + tx, oy + ty, ca << 24 | cr << 16 | cg << 8 | cb);
				}
			}
			return neu;
		}
	}
}
