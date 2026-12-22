package de.bambus.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.bambus.client.Blätter;
import de.bambus.client.BambusClient;
import de.bambus.client.Farben;
import de.bambus.client.Hinweise;
import de.bambus.client.Sprache;
import de.bambus.client.emote.EigeneEmotes;
import de.bambus.client.emote.Emote;
import de.bambus.client.emote.EmoteEntwurf;
import de.bambus.client.emote.EmoteEntwurf.Bild;
import de.bambus.client.emote.Emotes;
import de.bambus.client.emote.Kanal;
import de.bambus.client.emote.Skelett;
import de.bambus.client.emote.Takt;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

/**
 * Emote-Creator (nur für Entwickler): Haltungen auf einer Zeitleiste setzen, dazwischen bewegt sich der Spieler weich.
 *
 * <p>Links steht das eigene Modell, dessen Körperteile man direkt greift und dreht ({@link FigurGriffe}), rechts die
 * Regler für das gewählte Körperteil, der Beat und die Angaben zum Emote samt Preis, unten die Zeitleiste. Wer etwas
 * bewegt, ändert das Schlüsselbild an der aktuellen Stelle – gibt es dort keins, entsteht es von selbst.</p>
 */
public class EmoteCreatorScreen extends Screen implements FigurGriffe.Entwurf {

	private static final int[] PALETTE = {0xFF3DFF8A, 0xFF6BFFB0, 0xFF00E5FF, 0xFF38BDF8, 0xFF2B6BFF, 0xFFB06BFF,
			0xFFFF2BD6, 0xFFFF6BA8, 0xFFFF4D2B, 0xFFFF8A3D, 0xFFFFC846, 0xFFFFE680};
	private static final String[] SPUREN = {"Kick", "Snare", "Hi-Hat", "Bass", "Melodie"};
	private static final int SCHRITTE = 16, MAX_RUECKGAENGIG = 60;

	private enum Reiter { POSE, BEAT, ANGABEN }

	/** Ein Regler auf dem Bildschirm (für Ziehen und Mausrad). */
	private record Regler(Kanal kanal, float x, float y, float b, float h) {}

	/** Kopierte Haltung – bleibt auch für das nächste Emote erhalten. */
	private static float[] zwischenablage;
	private static boolean beidseitig = true;

	private final Screen eltern;
	private final Ui.Ziele ziele = new Ui.Ziele();
	private EmoteEntwurf entwurf;
	private String id;                       // null = noch nie gespeichert
	private String gespeichert;              // Stand der Datei (JSON), um Änderungen zu erkennen
	/** Zeigt immer den aktuellen Entwurf; die Schleife rechnet {@link EmoteEntwurf#werteBei} selbst. */
	private Emote vorschau;

	private final Deque<String> zurueck = new ArrayDeque<>(), vor = new ArrayDeque<>();
	private Reiter reiter = Reiter.POSE;
	private Kanal.Teil teil = Kanal.Teil.R_ARM;
	private Bild gewaehlt;
	private float zeit;                      // läuft beim Abspielen über das Ende hinaus weiter (für den Beat)
	private boolean laeuft;
	private long letztesBild;
	private int letzterSchritt = -1;
	private final FigurGriffe griffe = new FigurGriffe(this);
	private String zugStart;                 // Stand vor dem laufenden Zug an der Figur
	private boolean verlassen;               // fragt gerade, was mit den Änderungen passieren soll

	private EditBox nameFeld, textFeld, preisFeld;
	private Object griff;                    // was gerade gezogen wird: Regler, Bild, "zeit" oder "figur"
	private Regler[] regler = new Regler[0];
	private boolean shift;
	private String tipp;

	// Aufteilung (wird in render berechnet)
	private int vx, vy, vb, vh, rx, rb, zy;
	private float spurX, spurY, spurB;
	private float beatX, beatY, beatB, beatH;

	/** @param id  Id des eigenen Emotes, das bearbeitet wird – null für ein neues */
	public EmoteCreatorScreen(Screen eltern, EmoteEntwurf entwurf, String id) {
		super(Component.literal(Sprache.t("Emote-Creator")));
		this.eltern = eltern;
		this.id = id;
		gespeichert = entwurf.alsJson();
		uebernimm(entwurf);
	}

	private void uebernimm(EmoteEntwurf neu) {
		entwurf = neu;
		vorschau = new Emote("", "", "", neu.farbe, true, 0, 0, neu.alsEmote("").bewegung(), null, null);
		gewaehlt = neu.bildBei(zeit);
	}

	@Override
	protected void init() {
		nameFeld = feld(nameFeld, 24, "Name", entwurf.name, t -> entwurf.name = t.isBlank() ? "Neues Emote" : t.trim());
		textFeld = feld(textFeld, 60, "Beschreibung", entwurf.beschreibung, t -> entwurf.beschreibung = t.trim());
		preisFeld = feld(preisFeld, 4, "Preis", String.valueOf(entwurf.preis), t -> {
			String ziffern = t.replaceAll("[^0-9]", "");
			if (!ziffern.equals(t)) preisFeld.setValue(ziffern);   // meldet sich gleich noch einmal, dann ohne Buchstaben
			else entwurf.preis = t.isEmpty() ? 0 : Integer.parseInt(t);
		});
	}

	private EditBox feld(EditBox alt, int max, String name, String wert, java.util.function.Consumer<String> beiAenderung) {
		EditBox f = new EditBox(font, 0, 0, 80, 12, Component.literal(Sprache.t(name)));
		f.setHint(Component.literal(Sprache.t(name)));
		f.setMaxLength(max);
		f.setBordered(false);
		f.setTextColor(0xFFFFFFFF);
		f.setValue(alt == null ? wert : alt.getValue());
		f.setResponder(beiAenderung);
		addRenderableWidget(f);
		return f;
	}

	// ================================================================== Zeit

	private float stelle() {
		float d = entwurf.dauer;
		if (!laeuft) return zeit;
		return entwurf.schleife ? zeit % d : Math.min(zeit % (d + 0.6f), d);   // einmalige Emotes: am Ende kurz stehen bleiben
	}

	/** Raster der Zeitleiste: ein Achtel des Beats, ohne Beat 0,05 Sekunden. */
	private float raster() {
		return entwurf.takt != null ? entwurf.takt.ticksProAchtel() / 20f : 0.05f;
	}

	private float einrasten(float t) {
		float r = raster();
		return Math.max(0, Math.min(entwurf.dauer, Math.round(t / r) * r));
	}

	private void springe(float t) {
		laeuft = false;
		zeit = Math.max(0, Math.min(entwurf.dauer, t));
		gewaehlt = entwurf.bildBei(zeit);
	}

	private void abspielen() {
		if (laeuft) {
			springe(einrasten(stelle()));
			return;
		}
		laeuft = true;
		if (zeit >= entwurf.dauer - 0.01f) zeit = 0;
		letztesBild = System.nanoTime();
		letzterSchritt = -1;
	}

	private void weiterlaufen() {
		long jetzt = System.nanoTime();
		if (laeuft && !verlassen) {
			zeit += Math.min(0.1f, (jetzt - letztesBild) / 1e9f);
			gewaehlt = null;
			if (entwurf.takt != null && BambusClient.config.emoteMusik) {
				int schritt = (int) (zeit * 20 / entwurf.takt.ticksProAchtel());
				if (schritt != letzterSchritt) entwurf.takt.spiele(schritt);
				letzterSchritt = schritt;
			}
		}
		letztesBild = jetzt;
	}

	// ================================================================== Ändern

	/** Vor jeder Änderung aufrufen: merkt sich den Stand für „Rückgängig“. */
	private void merken() {
		String stand = entwurf.alsJson();
		if (stand.equals(zurueck.peek())) return;
		zurueck.push(stand);
		if (zurueck.size() > MAX_RUECKGAENGIG) zurueck.removeLast();
		vor.clear();
	}

	private void rueckgaengig(Deque<String> von, Deque<String> nach) {
		String jetzt = entwurf.alsJson();
		while (jetzt.equals(von.peek())) von.pop();   // Klick ohne Änderung
		if (von.isEmpty()) return;
		nach.push(jetzt);
		laeuft = false;
		lade(EmoteEntwurf.ausJson(von.pop()));
	}

	/** Entwurf austauschen und die Textfelder nachziehen. */
	private void lade(EmoteEntwurf neu) {
		zeit = Math.min(zeit, neu.dauer);
		uebernimm(neu);
		nameFeld.setValue(neu.name);
		textFeld.setValue(neu.beschreibung);
		preisFeld.setValue(String.valueOf(neu.preis));
	}

	/** Das Schlüsselbild, das die Regler gerade ändern (wird bei Bedarf angelegt). */
	private Bild bild() {
		if (laeuft) springe(einrasten(stelle()));
		if (gewaehlt == null) gewaehlt = entwurf.bildAnlegen(zeit);
		return gewaehlt;
	}

	private void setze(Kanal k, float wert) {
		Bild b = bild();
		if (b == null) return;   // Höchstzahl an Bildern erreicht
		wert = Math.max(-k.grenze, Math.min(k.grenze, wert));
		b.werte[k.ordinal()] = wert;
		if (beidseitig) b.werte[k.gegenueber().ordinal()] = wert;
	}

	// ------------------------------------------------------------ für die Griffe an der Figur

	@Override
	public float[] werte() {
		return gewaehlt != null ? gewaehlt.werte : entwurf.werteBei(stelle());
	}

	@Override
	public void setze(Kanal.Teil teil, float[] neu) {
		Bild b = bild();
		if (b == null) return;
		for (Kanal k : Kanal.values()) if (k.teil == teil || k.teil == Skelett.unteres(teil)) setze(k, neu[k.ordinal()]);
	}

	@Override
	public Kanal.Teil teil() {
		return teil;
	}

	@Override
	public void waehle(Kanal.Teil neu) {
		teil = neu;
		reiter = Reiter.POSE;
	}

	@Override
	public void beginne() {
		merken();
		zugStart = entwurf.alsJson();
	}

	@Override
	public void verwirf() {
		lade(EmoteEntwurf.ausJson(zugStart));
	}

	private void loescheBild() {
		if (gewaehlt == null || entwurf.bilder.size() < 2) return;
		merken();
		entwurf.bilder.remove(gewaehlt);
		gewaehlt = null;
	}

	private void naechstesBild(int richtung) {
		float hier = stelle();
		Bild ziel = null;
		for (Bild b : entwurf.bilder) {
			if (richtung > 0 && b.zeit > hier + EmoteEntwurf.ABSTAND) {
				ziel = b;
				break;
			}
			if (richtung < 0 && b.zeit < hier - EmoteEntwurf.ABSTAND) ziel = b;
		}
		if (ziel == null) ziel = entwurf.bilder.get(richtung > 0 ? 0 : entwurf.bilder.size() - 1);
		springe(ziel.zeit);
	}

	/** Länger oder kürzer; mit Shift wird die ganze Bewegung mitgestreckt. */
	private void laenge(int richtung) {
		float alt = entwurf.dauer, schritt = entwurf.takt != null ? raster() * 2 : 0.1f;
		float neu = Math.max(EmoteEntwurf.MIN_DAUER, Math.min(EmoteEntwurf.MAX_DAUER, Math.round(alt / schritt + richtung) * schritt));
		float letztes = entwurf.bilder.get(entwurf.bilder.size() - 1).zeit;
		if (!shift && neu < letztes - 0.001f) {
			Hinweise.zeige("stift", "Kürzer geht nicht", "Da liegt noch ein Bild – mit Shift alles stauchen", Farben.NEON_CYAN);
			return;
		}
		merken();
		if (shift) for (Bild b : entwurf.bilder) b.zeit *= neu / alt;
		entwurf.dauer = neu;
		springe(shift ? zeit * neu / alt : zeit);
	}

	private void speichere() {
		try {
			id = EigeneEmotes.speichere(entwurf, id);
			gespeichert = entwurf.alsJson();
			Hinweise.zeige("haken", "Emote gespeichert", entwurf.name, entwurf.farbe);
		} catch (IOException ex) {
			Hinweise.zeige("x", "Speichern hat nicht geklappt", String.valueOf(ex.getMessage()), Ui.ROT);
		}
	}

	private boolean geaendert() {
		return !entwurf.alsJson().equals(gespeichert);
	}

	private void teste() {
		laeuft = false;
		minecraft.setScreen(null);
		Emotes.teste(entwurf.alsEmote("test"), () -> minecraft.setScreen(this));
	}

	private void ausZwischenablage() {
		try {
			EmoteEntwurf neu = EmoteEntwurf.ausJson(minecraft.keyboardHandler.getClipboard());
			merken();
			lade(neu);
		} catch (IllegalArgumentException ex) {
			Hinweise.zeige("x", "Kein Emote in der Zwischenablage", "Kopiere zuerst den Inhalt einer Emote-Datei", Ui.ROT);
		}
	}

	// ================================================================== Zeichnen

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		MenüStil.anwenden();
		if (minecraft.level != null) super.renderBackground(g, mx, my, delta);
		else g.fillGradient(0, 0, width, height, 0xFF0B1A10, 0xFF050A08);
		g.fill(0, 0, width, height, 0x8C04070B);
	}

	@Override
	public void render(GuiGraphics g, int mausX, int mausY, float delta) {
		ziele.leeren();
		MenüStil.anwenden();
		weiterlaufen();
		tipp = null;
		int mx = verlassen ? -1 : mausX, my = verlassen ? -1 : mausY;
		rb = Math.max(184, Math.min(250, Math.round(width * 0.4f)));
		rx = width - 8 - rb;
		zy = height - 8 - 56;
		vx = 8;
		vy = 38;
		vb = rx - 8 - vx;
		vh = zy - 8 - vy;

		kopf(g, mx, my);
		buehne(g, mx, my);
		flaeche(g, rx, vy, rb, vh);
		String[][] tabs = {{"Pose", "person"}, {"Beat", "musik"}, {"Angaben", "stift"}};
		Runnable[] aktionen = {() -> reiter = Reiter.POSE, () -> reiter = Reiter.BEAT, () -> reiter = Reiter.ANGABEN};
		float tb = Ui.tabBreite(font, tabs, false);
		Ui.tabLeiste(g, font, ziele, mx, my, rx + (rb - tb) / 2f, vy + 5, tabs, reiter.ordinal(), aktionen, "creator-tabs", false);
		regler = new Regler[0];
		beatB = 0;
		textFeld.setVisible(reiter == Reiter.ANGABEN);
		preisFeld.setVisible(reiter == Reiter.ANGABEN);
		switch (reiter) {
			case POSE -> pose(g, mx, my, vy + 33);
			case BEAT -> beat(g, mx, my, vy + 33);
			case ANGABEN -> angaben(g, mx, my, vy + 33);
		}
		zeitleiste(g, mx, my);
		super.render(g, mx, my, delta);
		if (tipp != null) tippZeichnen(g, mx, my);
		if (verlassen) verlassenFrage(g, mausX, mausY);
	}

	private static void flaeche(GuiGraphics g, float x, float y, float b, float h) {
		float r = Math.min(Ui.radius(), 9);
		Ui.rund(g, x, y, b, h, r, MenüStil.clean() ? 0xD91C1F24 : MenüStil.kompakt() ? 0xF50E0F12 : 0xD90B1520);
		Ui.rundRand(g, x, y, b, h, r, 1, Ui.rand(0.15f));
	}

	private void knopf(GuiGraphics g, int mx, int my, float x, float y, float b, float h, String text, String symbol,
					   boolean an, String schluessel, String hilfe, Runnable aktion) {
		Ui.chip(g, font, ziele, mx, my, x, y, b, h, text, symbol, an, "creator-" + schluessel, aktion);
		if (hilfe != null && mx >= x && my >= y && mx < x + b && my < y + h) tipp = hilfe;
	}

	private void kopf(GuiGraphics g, int mx, int my) {
		knopf(g, mx, my, 8, 9, 22, 22, "", "links", false, "zurueck", "Zurück zum Emote-Menü", this::onClose);
		int sb = Ui.chipBreite(font, "Speichern", true), tb = Ui.chipBreite(font, "Testen", true);
		float x = width - 8 - sb;
		boolean neu = id == null || geaendert();
		knopf(g, mx, my, x, 9, sb, 22, "Speichern", "haken", neu, "speichern", "Strg + S", this::speichere);
		if (minecraft.player != null) {
			x -= tb + 5;
			knopf(g, mx, my, x, 9, tb, 22, "Testen", "spielen", false, "testen", "In der Welt vorführen – Bewegen bringt dich zurück", this::teste);
		}
		x -= 27;
		knopf(g, mx, my, x, 9, 22, 22, "", "wiederholen", false, "vor", "Wiederholen (Strg + Y)", () -> rueckgaengig(vor, zurueck));
		x -= 25;
		knopf(g, mx, my, x, 9, 22, 22, "", "rueckgaengig", false, "undo", "Rückgängig (Strg + Z)", () -> rueckgaengig(zurueck, vor));
		float fb = Math.min(x - 6 - 36, 170);
		Ui.feld(g, nameFeld, 36, 9, fb, 22, "stift");
		if (36 + fb + 70 < x && neu) Ui.text(g, font, "Nicht gespeichert", 36 + fb + 8, 17, 0.7f, Ui.leise());
	}

	/** Der Spieler auf der Bühne: Körperteile greifen, Ringe drehen, leere Fläche dreht die Ansicht. */
	private void buehne(GuiGraphics g, int mx, int my) {
		flaeche(g, vx, vy, vb, vh);
		Ui.rund(g, vx + 4, vy + 4, vb - 8, vh - 8, 6, Farben.alpha(entwurf.farbe, 16));
		vorschauFarbe();
		boolean anfassen = minecraft.player != null && !laeuft && !verlassen;   // ohne Welt gibt es nur die Strichfigur
		griffe.zeichne(g, font, griffe.aktiv() ? mx : ueberKnopf(mx, my) ? -1 : mx, my, vx + 3, vy + 3, vb - 6, vh - 6, vorschau, stelle(), anfassen);
		String[][] ansichten = {{"Vorn", "0", "4"}, {"Seite", "90", "4"}, {"Hinten", "180", "4"}, {"Oben", "0", "90"}};
		float x = vx + 8;
		for (String[] a : ansichten) {
			int b = Ui.chipBreite(font, a[0], false), grad = Integer.parseInt(a[1]), hoch = Integer.parseInt(a[2]);
			knopf(g, mx, my, x, vy + vh - 22, b, 15, a[0], null, griffe.istAnsicht(grad, hoch), "ansicht" + a[0], null, () -> griffe.ansicht(grad, hoch));
			x += b + 4;
		}
		if (griffe.aktiv() || vh < 180) return;   // auf kleinen Bildschirmen läge der Hinweis auf der Figur
		String[] info = minecraft.player == null ? new String[]{"In einer Welt kannst du hier", "deinen Spieler direkt bewegen"}
				: laeuft ? new String[]{"Anhalten, um die", "Figur zu bewegen"}
				: new String[]{"Körperteil ziehen, Ringe drehen", "Leere Fläche: Ansicht", "Mausrad: Zoom"};
		for (int i = 0; i < info.length; i++) Ui.text(g, font, Ui.kuerzen(font, info[i], 0.7f, vb - 16), vx + 9, vy + 9 + i * 10, 0.7f, Ui.sehrLeise());
	}

	/** Liegt die Maus auf den Knöpfen der Bühne? Dann gehört der Klick nicht der Figur. */
	private boolean ueberKnopf(double mx, double my) {
		return my >= vy + vh - 24 && mx < vx + 170;
	}

	private void vorschauFarbe() {   // die Strichfigur im Hauptmenü benutzt die Farbe des Emotes
		if (vorschau.farbe() != entwurf.farbe) {
			vorschau = new Emote("", "", "", entwurf.farbe, true, 0, 0, vorschau.bewegung(), null, null);
		}
	}

	// ------------------------------------------------------------ Pose

	private void pose(GuiGraphics g, int mx, int my, int y) {
		boolean eng = vh < 143;   // sonst läge „Ganz“ unter den Knöpfen
		puppe(g, mx, my, rx + 10, eng ? y - 2 : y, eng);
		float x = rx + 66, b = rb - 66 - 10;
		Ui.text(g, font, beidseitig && teil.paar != null ? teil.paar : teil.titel, x, y, 0.85f, Ui.akzentText());
		float[] werte = werte();
		java.util.List<Regler> neu = new java.util.ArrayList<>();
		// Platz nach unten auf die Regler verteilen, damit sie auf großen Bildschirmen leichter zu treffen sind
		float ry = y + 12, abstand = Math.max(23, Math.min(32, (vh - 33 - 12 - 26) / 3f));
		for (Kanal k : Kanal.values()) {
			if (k.teil != teil) continue;
			Regler r = new Regler(k, x, ry, b, abstand - 2);
			zeichneRegler(g, mx, my, r, werte[k.ordinal()]);
			neu.add(r);
			ry += abstand;
		}
		regler = neu.toArray(Regler[]::new);

		float ky = Math.min(Math.max(ry + 4, y + 88), vy + vh - 20), kb = (rb - 20 - 9) / 4f, kx = rx + 10;
		knopf(g, mx, my, kx, ky, kb, 16, "Beide", null, beidseitig, "beide", "Linke und rechte Seite zusammen bewegen", () -> beidseitig = !beidseitig);
		knopf(g, mx, my, kx + kb + 3, ky, kb, 16, "Kopieren", null, false, "kopie", "Ganze Haltung kopieren (Strg + C)", this::kopiere);
		knopf(g, mx, my, kx + 2 * (kb + 3), ky, kb, 16, "Einfügen", null, false, "einfuegen", "Haltung hier einfügen (Strg + V)", this::fuegeEin);
		knopf(g, mx, my, kx + 3 * (kb + 3), ky, kb, 16, "Reset", null, false, "reset", "Dieses Körperteil zurücksetzen", () -> {
			merken();
			float[] grund = Kanal.grundhaltung();
			for (Kanal k : Kanal.values()) if (k.teil == teil) setze(k, grund[k.ordinal()]);
		});
		if (vy + vh - ky < 62) return;   // darunter, wenn Platz ist: wie es geht
		String[] hilfe = {"G greifen · R drehen · X Y Z Achse · Strg: 5°-Schritte", "Mittlere Maustaste: Ansicht (Shift: verschieben)",
				"Mausrad auf einem Regler: fein einstellen", "Das Schlüsselbild entsteht von selbst"};
		for (int i = 0; i < hilfe.length; i++) Ui.textMitte(g, font, Ui.kuerzen(font, hilfe[i], 0.7f, rb - 16), rx + rb / 2f, ky + 25 + i * 10, 0.7f, Ui.sehrLeise());
	}

	private void kopiere() {
		zwischenablage = entwurf.werteBei(stelle());
	}

	private void fuegeEin() {
		if (zwischenablage == null) return;
		merken();
		Bild b = bild();
		if (b != null) System.arraycopy(zwischenablage, 0, b.werte, 0, zwischenablage.length);
	}

	/** Anklickbare Figur zur Wahl des Körperteils (von vorn gesehen: ihr rechter Arm ist links). */
	private void puppe(GuiGraphics g, int mx, int my, float x, float y, boolean eng) {
		koerperteil(g, mx, my, Kanal.Teil.KOPF, x + 15, y, 16, 16);
		koerperteil(g, mx, my, Kanal.Teil.KOERPER, x + 13, y + 18, 20, 24);
		koerperteil(g, mx, my, Kanal.Teil.R_ARM, x + 2, y + 18, 9, 11.5f);
		koerperteil(g, mx, my, Kanal.Teil.R_ELLBOGEN, x + 2, y + 30.5f, 9, 11.5f);
		koerperteil(g, mx, my, Kanal.Teil.L_ARM, x + 35, y + 18, 9, 11.5f);
		koerperteil(g, mx, my, Kanal.Teil.L_ELLBOGEN, x + 35, y + 30.5f, 9, 11.5f);
		koerperteil(g, mx, my, Kanal.Teil.R_BEIN, x + 13, y + 44, 9, 10.5f);
		koerperteil(g, mx, my, Kanal.Teil.R_KNIE, x + 13, y + 55.5f, 9, 10.5f);
		koerperteil(g, mx, my, Kanal.Teil.L_BEIN, x + 24, y + 44, 9, 10.5f);
		koerperteil(g, mx, my, Kanal.Teil.L_KNIE, x + 24, y + 55.5f, 9, 10.5f);
		knopf(g, mx, my, x, eng ? y + 67 : y + 69, 46, eng ? 10 : 14, "Ganz", null, teil == Kanal.Teil.GANZ, "teil-ganz", Kanal.Teil.GANZ.titel, () -> teil = Kanal.Teil.GANZ);
	}

	private void koerperteil(GuiGraphics g, int mx, int my, Kanal.Teil t, float x, float y, float b, float h) {
		boolean ueber = mx >= x && my >= y && mx < x + b && my < y + h;
		float an = t == teil ? 1 : beidseitig && t.gegenueber() == teil ? 0.55f : 0;
		float hv = Ui.weich("creator-teil:" + t, ueber);
		Ui.rund(g, x, y, b, h, 2.5f, Ui.mische(Ui.mische(0x40FFFFFF, 0x70FFFFFF, hv), Farben.alpha(Ui.akzent(), 210), an));
		Ui.rundRand(g, x, y, b, h, 2.5f, 1, Ui.mische(Ui.rand(hv), Ui.akzent(), an));
		if (ueber) tipp = t.titel;
		ziele.add("creator-teil-" + t, x, y, b, h, () -> teil = t);
	}

	private void zeichneRegler(GuiGraphics g, int mx, int my, Regler r, float wert) {
		boolean aktiv = griff instanceof Regler a && a.kanal() == r.kanal();
		float hv = Ui.weich("creator-regler:" + r.kanal(), aktiv || mx >= r.x() && my >= r.y() && mx < r.x() + r.b() && my < r.y() + r.h());
		String zahl = FigurGriffe.zahl(r.kanal(), wert);
		int farbe = r.kanal().achse().farbe;   // wie der Ring an der Figur
		Ui.kreis(g, r.x() + 2, r.y() + 4, 2, farbe);
		Ui.text(g, font, r.kanal().titel, r.x() + 7, r.y() + 1, 0.72f, Ui.mische(Ui.leise(), Ui.text(), hv));
		Ui.text(g, font, zahl, r.x() + r.b() - Ui.breite(font, zahl, 0.72f), r.y() + 1, 0.72f, Ui.text());
		float sy = r.y() + 13, mitte = r.x() + r.b() / 2;
		float k = Math.max(0, Math.min(1, (wert / r.kanal().grenze + 1) / 2));
		float knauf = r.x() + 4 + (r.b() - 8) * k;
		Ui.rund(g, r.x(), sy, r.b(), 3, 1.5f, 0x30FFFFFF);
		Ui.rund(g, Math.min(mitte, knauf), sy, Math.abs(knauf - mitte), 3, 1.5f, Farben.alpha(farbe, 210));
		Ui.rund(g, mitte - 0.5f, sy - 1, 1, 5, 0, 0x60FFFFFF);
		Ui.kreis(g, knauf, sy + 1.5f, 3.5f + hv, 0xFFFFFFFF);
	}

	// ------------------------------------------------------------ Beat

	private void beat(GuiGraphics g, int mx, int my, int y) {
		Takt t = entwurf.takt;
		float x = rx + 10, b = rb - 20;
		if (t == null) {
			Ui.textMitte(g, font, "Dieses Emote hat keinen Beat", rx + rb / 2f, y + 16, 0.8f, Ui.leise());
			int kb = Ui.chipBreite(font, "Beat hinzufügen", true);
			knopf(g, mx, my, rx + (rb - kb) / 2f, y + 30, kb, 18, "Beat hinzufügen", "plus", true, "beat-neu", null, () -> {
				merken();
				entwurf.takt = new Takt(5, "x...x...x...x...", "....x.......x...", "x.x.x.x.x.x.x.x.", null, null);
			});
			return;
		}
		beatX = x + 34;
		beatY = y;
		beatB = b - 34;
		beatH = 15;
		int spielt = laeuft ? Math.floorMod((int) (zeit * 20 / t.ticksProAchtel()), SCHRITTE) : -1;
		float zb = beatB / SCHRITTE;
		for (int s = 0; s < SPUREN.length; s++) {
			float zeileY = beatY + s * beatH;
			Ui.text(g, font, SPUREN[s], x, zeileY + 4, 0.68f, Ui.leise());
			for (int i = 0; i < SCHRITTE; i++) {
				char c = zeichen(t, s, i);
				float cx = beatX + i * zb;
				boolean ueber = mx >= cx && mx < cx + zb && my >= zeileY && my < zeileY + beatH;
				int leer = i / 4 % 2 == 0 ? 0x2AFFFFFF : 0x18FFFFFF;
				Ui.rund(g, cx + 0.5f, zeileY + 1, zb - 1, beatH - 2, 2, c == '.' ? (ueber ? 0x50FFFFFF : leer)
						: Farben.alpha(i == spielt ? 0xFFFFFFFF : Ui.mische(Ui.akzent(), entwurf.farbe, s / 5f), 215));
				if (c != '.' && s >= 3) {   // Tonhöhe als Strich
					float hoch = Math.max(0, Math.min(1, (c - 'a') / 24f));
					Ui.rund(g, cx + 1.5f, zeileY + beatH - 4 - hoch * (beatH - 6), zb - 3, 1.5f, 0, 0xFF0A1017);
				}
				if (ueber) tipp = s < 3 ? "Klicken setzt oder löscht den Schlag" : c == '.' ? "Klicken setzt einen Ton" : "Mausrad ändert die Tonhöhe";
			}
		}
		float u = beatY + 5 * beatH + 6;
		String tempo = Math.round(600f / t.ticksProAchtel()) + " BPM";
		knopf(g, mx, my, x, u, 16, 16, "−", null, false, "langsamer", null, () -> tempo(1));
		Ui.textMitte(g, font, tempo, x + 16 + 25, u + 5, 0.75f, Ui.text());
		knopf(g, mx, my, x + 66, u, 16, 16, "+", null, false, "schneller", null, () -> tempo(-1));
		int wb = Ui.chipBreite(font, "Entfernen", false);
		knopf(g, mx, my, x + b - wb, u, wb, 16, "Entfernen", null, false, "beat-weg", null, () -> {
			merken();
			entwurf.takt = null;
		});
	}

	private static String[] spuren(Takt t) {
		return new String[]{t.kick(), t.snare(), t.hat(), t.bass(), t.melodie()};
	}

	private static char zeichen(Takt t, int spur, int schritt) {
		String m = spuren(t)[spur];
		return m == null || m.isEmpty() ? '.' : m.charAt(schritt % m.length());
	}

	private void setzeZeichen(int spur, int schritt, char c) {
		String[] neu = spuren(entwurf.takt);
		StringBuilder m = new StringBuilder();
		for (int i = 0; i < SCHRITTE; i++) m.append(i == schritt ? c : zeichen(entwurf.takt, spur, i));
		neu[spur] = m.toString().chars().allMatch(z -> z == '.') ? null : m.toString();
		entwurf.takt = new Takt(entwurf.takt.ticksProAchtel(), neu[0], neu[1], neu[2], neu[3], neu[4]);
		if (c != '.') Takt.vorhoeren(spur, c);
	}

	private void tempo(int um) {
		merken();
		Takt t = entwurf.takt;
		entwurf.takt = new Takt(Math.max(2, Math.min(12, t.ticksProAchtel() + um)), t.kick(), t.snare(), t.hat(), t.bass(), t.melodie());
	}

	/** Feld des Beat-Rasters unter der Maus als {Spur, Schritt} – oder null. */
	private int[] beatFeld(double mx, double my) {
		if (reiter != Reiter.BEAT || beatB <= 0 || mx < beatX || my < beatY) return null;
		int i = (int) ((mx - beatX) / (beatB / SCHRITTE)), s = (int) ((my - beatY) / beatH);
		return i < SCHRITTE && s < SPUREN.length ? new int[]{s, i} : null;
	}

	// ------------------------------------------------------------ Angaben

	private void angaben(GuiGraphics g, int mx, int my, int y) {
		float x = rx + 10, b = rb - 20;
		Ui.feld(g, textFeld, x, y, b, 18, null);
		float fb = b / PALETTE.length;
		for (int i = 0; i < PALETTE.length; i++) {
			int farbe = PALETTE[i];
			float cx = x + fb * i + fb / 2;
			if (entwurf.farbe == farbe) Ui.kreis(g, cx, y + 29, 6.5f, 0xFFFFFFFF);
			Ui.kreis(g, cx, y + 29, 5, farbe);
			ziele.add("creator-farbe", cx - fb / 2, y + 22, fb, 14, () -> {
				merken();
				entwurf.farbe = farbe;
			});
		}
		preis(g, mx, my, x, y + 40, b);
		y += 20;
		knopf(g, mx, my, x, y + 40, b / 2 - 2, 15, "Endlos", null, entwurf.schleife, "endlos", "Läuft, bis du dich bewegst", () -> schleife(true));
		knopf(g, mx, my, x + b / 2 + 2, y + 40, b / 2 - 2, 15, "Einmalig", null, !entwurf.schleife, "einmal", "Endet von selbst", () -> schleife(false));

		if (y + 86 > vy + vh) return;   // kleiner Bildschirm: Partikel und Weitergeben passen nicht mehr
		Ui.text(g, font, "Partikel", x, y + 61, 0.7f, Ui.leise());
		float eb = (b - 9) / 4;
		for (int i = 0; i < EmoteEntwurf.EFFEKTE.length; i++) {
			String[] e = EmoteEntwurf.EFFEKTE[i];
			if (y + 84 + i / 4 * 17 > vy + vh) break;
			knopf(g, mx, my, x + i % 4 * (eb + 3), y + 69 + i / 4 * 17, eb, 15, e[1], null, entwurf.effekt.equals(e[0]), "effekt" + i,
					"Partikel siehst du beim Testen", () -> {
						merken();
						entwurf.effekt = e[0];
					});
		}
		float ty = y + 109, tb = (b - 6) / 3;
		if (ty + 16 > vy + vh) return;
		knopf(g, mx, my, x, ty, tb, 16, "Kopieren", null, false, "json", "Emote als Text kopieren – zum Weitergeben", () -> {
			minecraft.keyboardHandler.setClipboard(entwurf.alsJson());
			Hinweise.zeige("haken", "Emote kopiert", "Als Text in der Zwischenablage", entwurf.farbe);
		});
		knopf(g, mx, my, x + tb + 3, ty, tb, 16, "Einfügen", null, false, "json-ein", "Emote aus der Zwischenablage laden", this::ausZwischenablage);
		knopf(g, mx, my, x + 2 * (tb + 3), ty, tb, 16, "Ordner", null, false, "ordner", "Ordner mit deinen Emote-Dateien", () -> {
			EigeneEmotes.ordner().toFile().mkdirs();
			Util.getPlatform().openPath(EigeneEmotes.ordner());
		});
	}

	/** Preis in Blättern: eintippen, mit − und + (Shift: große Schritte) oder dem Mausrad. */
	private void preis(GuiGraphics g, int mx, int my, float x, float y, float b) {
		Ui.text(g, font, "Preis", x, y + 5, 0.7f, Ui.leise());
		float px = x + 30, fb = Math.min(74, b - 30 - 38 - 44);
		knopf(g, mx, my, px, y, 16, 16, "−", null, false, "billiger", "10 Blätter weniger (Shift: 100)", () -> aenderePreis(-1));
		Ui.feld(g, preisFeld, px + 19, y - 1, fb, 18, null);
		Symbole.zeichne(g, "blatt", Math.round(px + fb + 6), Math.round(y + 4), 1, Blätter.blattFarbe());
		knopf(g, mx, my, px + fb + 22, y, 16, 16, "+", null, false, "teurer", "10 Blätter mehr (Shift: 100)", () -> aenderePreis(1));
		knopf(g, mx, my, x + b - 40, y, 40, 16, "Gratis", null, entwurf.preis == 0, "gratis", "Alle Spieler haben das Emote sofort", () -> setzePreis(0));
		if (mx >= px + 19 && mx < px + 19 + fb && my >= y && my < y + 16) tipp = "So viele Blätter kostet das Emote die Spieler";
	}

	private void aenderePreis(int richtung) {
		int stufe = shift ? 100 : 10;
		setzePreis((richtung > 0 ? entwurf.preis / stufe + 1 : (entwurf.preis - 1) / stufe) * stufe);   // auf runde Zahlen
	}

	private void setzePreis(int neu) {
		merken();
		preisFeld.setValue(String.valueOf(Math.max(0, Math.min(EmoteEntwurf.MAX_PREIS, neu))));
	}

	private void schleife(boolean an) {
		merken();
		entwurf.schleife = an;
	}

	// ------------------------------------------------------------ Zeitleiste

	private void zeitleiste(GuiGraphics g, int mx, int my) {
		flaeche(g, 8, zy, width - 16, 56);
		float x = 14, y = zy + 6;
		knopf(g, mx, my, x, y, 22, 16, "", laeuft ? "pause" : "spielen", laeuft, "play", "Abspielen (Leertaste)", this::abspielen);
		knopf(g, mx, my, x + 25, y, 16, 16, "", "vorige", false, "bild-vor", "Voriges Bild (Pfeil links)", () -> naechstesBild(-1));
		knopf(g, mx, my, x + 43, y, 16, 16, "", "rechts", false, "bild-nach", "Nächstes Bild (Pfeil rechts)", () -> naechstesBild(1));
		String wo = String.format(Locale.GERMANY, "%.2f s", stelle());
		Ui.text(g, font, wo, x + 65, y + 5, 0.75f, Ui.text());
		x += 100;
		int bb = Ui.chipBreite(font, "Bild", true);
		if (gewaehlt == null) {
			knopf(g, mx, my, x, y, bb, 16, "Bild", "plus", false, "bild-neu", "Schlüsselbild an dieser Stelle anlegen", () -> {
				merken();
				bild();
			});
		} else {
			knopf(g, mx, my, x, y, bb, 16, "Bild", "muell", false, "bild-weg", "Schlüsselbild löschen (Entf)", this::loescheBild);
			String u = gewaehlt.uebergang.titel;
			knopf(g, mx, my, x + bb + 4, y, 66, 16, u, null, false, "uebergang", "So geht es zum nächsten Bild", () -> {
				merken();
				gewaehlt.uebergang = gewaehlt.uebergang.naechster();
			});
		}
		float r = width - 14;
		String dauer = String.format(Locale.GERMANY, "%.2f s", entwurf.dauer);
		knopf(g, mx, my, r - 16, y, 16, 16, "+", null, false, "laenger", "Länger (Shift: Bewegung strecken)", () -> laenge(1));
		Ui.textMitte(g, font, dauer, r - 16 - 20, y + 5, 0.75f, Ui.text());
		knopf(g, mx, my, r - 72, y, 16, 16, "−", null, false, "kuerzer", "Kürzer (Shift: Bewegung stauchen)", () -> laenge(-1));
		if (r - 72 - x > 175) Ui.text(g, font, "Länge", r - 72 - 6 - Ui.breite(font, "Länge", 0.7f), y + 5, 0.7f, Ui.leise());

		spurX = 22;
		spurB = width - 44;
		spurY = zy + 40;
		Ui.rund(g, spurX - 5, spurY - 9, spurB + 10, 18, 5, 0x24FFFFFF);
		float schritt = entwurf.takt != null ? raster() : 0.1f;
		int jeder = Math.max(1, (int) Math.ceil(3 / (schritt / entwurf.dauer * spurB)));   // Striche nie enger als 3 Pixel
		for (int i = 0; i * schritt <= entwurf.dauer + 0.001f; i += jeder) {
			boolean stark = i % (entwurf.takt != null ? 4 : 5) == 0;
			Ui.rund(g, xBei(i * schritt) - 0.25f, spurY + (stark ? 2 : 5), 0.5f, stark ? 6 : 3, 0, stark ? 0x70FFFFFF : 0x38FFFFFF);
		}
		float jetzt = xBei(stelle());
		Ui.rund(g, spurX - 5, spurY - 9, jetzt - spurX + 5, 18, 5, Farben.alpha(entwurf.farbe, 26));
		for (Bild b : entwurf.bilder) {
			boolean ueber = bildUnter(mx, my) == b;
			raute(g, xBei(b.zeit), spurY - 1, b == gewaehlt ? 5.5f : ueber ? 5 : 4, b == gewaehlt ? 0xFFFFFFFF : heller(entwurf.farbe, ueber));
		}
		Ui.rund(g, jetzt - 0.5f, spurY - 11, 1, 22, 0, 0xFFFFFFFF);
		Ui.kreis(g, jetzt, spurY - 11, 2.5f, 0xFFFFFFFF);
	}

	private static int heller(int farbe, boolean ueber) {
		return ueber ? Ui.mische(farbe, 0xFFFFFFFF, 0.5f) : farbe;
	}

	private static void raute(GuiGraphics g, float x, float y, float r, int farbe) {
		int s = 8;   // feiner zeichnen, als die GUI-Pixel erlauben
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().rotate((float) Math.PI / 4);
		g.pose().scale(1f / s, 1f / s);
		int h = Math.round(r * 0.75f * s);
		g.fill(-h - s, -h - s, h + s, h + s, 0xA0000000);
		g.fill(-h, -h, h, h, farbe);
		g.pose().popMatrix();
	}

	private float xBei(float t) {
		return spurX + spurB * Math.max(0, Math.min(1, t / entwurf.dauer));
	}

	private float zeitBei(double mx) {
		return (float) Math.max(0, Math.min(1, (mx - spurX) / spurB)) * entwurf.dauer;
	}

	private Bild bildUnter(double mx, double my) {
		if (Math.abs(my - spurY) > 7) return null;   // darüber sitzt der Griff der Zeit
		Bild nah = null;
		for (Bild b : entwurf.bilder) {
			double weg = Math.abs(xBei(b.zeit) - mx);
			if (weg < 6 && (nah == null || weg < Math.abs(xBei(nah.zeit) - mx))) nah = b;
		}
		return nah;
	}

	// ------------------------------------------------------------ Hilfe und Frage

	private void tippZeichnen(GuiGraphics g, int mx, int my) {
		int b = Ui.breite(font, tipp, 0.7f) + 10;
		float x = Math.max(4, Math.min(width - b - 4, mx - b / 2f)), y = my > height - 40 ? my - 20 : my + 14;
		Ui.rund(g, x, y, b, 14, 4, 0xF00A0F15);
		Ui.rundRand(g, x, y, b, 14, 4, 1, Ui.rand(0.4f));
		Ui.text(g, font, tipp, x + 5, y + 4, 0.7f, Ui.text());
	}

	private void verlassenFrage(GuiGraphics g, int mx, int my) {
		ziele.leeren();
		g.fill(0, 0, width, height, 0x90000000);
		int b = 290, h = 80, x = (width - b) / 2, y = (height - h) / 2, kb = 86;
		Ui.fenster(g, x, y, b, h);
		Ui.textMitte(g, font, "Änderungen speichern?", width / 2f, y + 16, 1f, Ui.text());
		String[] texte = {"Weiter bauen", "Verwerfen", "Speichern"};
		Ui.Art[] arten = {Ui.Art.NORMAL, Ui.Art.GEFAHR, Ui.Art.HAUPT};
		Runnable[] aktionen = {() -> verlassen = false, () -> minecraft.setScreen(eltern), () -> {
			speichere();
			if (!geaendert()) minecraft.setScreen(eltern);   // sonst hat das Speichern nicht geklappt
			else verlassen = false;
		}};
		for (int i = 0; i < 3; i++) {
			int kx = x + 10 + i * (kb + 6);
			Ui.knopf(g, font, kx, y + 46, kb, 20, texte[i], null, arten[i], Ui.weich("creator-frage" + i, Neon.ueber(mx, my, kx, y + 46, kb, 20)), 0);
			ziele.add("creator-frage" + i, kx, y + 46, kb, 20, aktionen[i]);
		}
	}

	// ================================================================== Eingabe

	@Override
	public void onClose() {
		if (geaendert()) {
			laeuft = false;
			verlassen = true;
		} else {
			minecraft.setScreen(eltern);
		}
	}

	private Regler reglerBei(double mx, double my) {
		for (Regler r : regler) if (mx >= r.x() - 3 && my >= r.y() && mx < r.x() + r.b() + 3 && my < r.y() + r.h()) return r;
		return null;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doppelt) {
		shift = e.hasShiftDown();
		if (griffe.perTaste()) {   // G oder R: Klick übernimmt, rechte Maustaste bricht ab
			if (e.button() == InputConstants.MOUSE_BUTTON_LEFT) griffe.fertig();
			else griffe.abbrechen();
			return true;
		}
		if (e.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			if (griffe.aktiv()) {   // während des Ziehens: zurück
				griffe.abbrechen();
				griff = null;
				return true;
			}
			if (verlassen || !Neon.ueber(e.x(), e.y(), vx, vy, vb, vh)) return super.mouseClicked(e, doppelt);
			griff = "figur";
			griffe.druecke(e.x(), e.y(), true, shift);
			return true;
		}
		if (ziele.klick(e.x(), e.y())) {
			setFocused(null);
			return true;
		}
		if (verlassen) return true;
		Regler r = reglerBei(e.x(), e.y());
		int[] beat = beatFeld(e.x(), e.y());
		Bild b = bildUnter(e.x(), e.y());
		if (r != null) {
			merken();
			griff = r;
			ziehe(e.x());
		} else if (beat != null) {
			merken();
			setzeZeichen(beat[0], beat[1], zeichen(entwurf.takt, beat[0], beat[1]) != '.' ? '.' : beat[0] < 3 ? 'x' : 'm');
		} else if (b != null) {
			merken();
			springe(b.zeit);
			griff = b;
		} else if (Neon.ueber(e.x(), e.y(), 8, Math.round(spurY - 13), width - 16, 26)) {
			griff = "zeit";
			ziehe(e.x());
		} else if (Neon.ueber(e.x(), e.y(), vx, vy, vb, vh)) {
			griff = "figur";
			griffe.druecke(e.x(), e.y(), laeuft || minecraft.player == null, shift);
		} else {
			return super.mouseClicked(e, doppelt);
		}
		setFocused(null);
		return true;
	}

	/** Bewegt, was gerade gegriffen ist, an die Mausposition. */
	private void ziehe(double mx) {
		if (griff instanceof Regler r) {
			Kanal k = r.kanal();
			float wert = (float) ((mx - r.x() - 4) / (r.b() - 8) * 2 - 1) * k.grenze;
			float stufe = k.inBloecken() ? 0.05f : k.grenze > 180 ? 5 : 1;
			wert = Math.round(wert / stufe) * stufe;
			setze(k, Math.abs(wert) < k.grenze * 0.02f ? 0 : wert);   // rastet in der Mitte ein
		} else if (griff instanceof Bild b) {
			float neu = einrasten(zeitBei(mx));
			Bild da = entwurf.bildBei(neu);
			if (da != null && da != b) return;   // dort liegt schon ein Bild
			b.zeit = neu;
			entwurf.sortiere();
			zeit = neu;
		} else if ("zeit".equals(griff)) {
			float t = zeitBei(mx);
			Bild nah = null;
			for (Bild b : entwurf.bilder) if (Math.abs(xBei(b.zeit) - mx) < 4) nah = b;
			springe(nah != null ? nah.zeit : einrasten(t));
		}
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (griff == null) return super.mouseDragged(e, dx, dy);
		if ("figur".equals(griff)) griffe.ziehe(e.x(), e.y(), e.hasControlDown());
		else ziehe(e.x());
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		if ("figur".equals(griff)) griffe.fertig();
		griff = null;
		return super.mouseReleased(e);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertikal) {
		if (verlassen || vertikal == 0) return true;
		int um = vertikal > 0 ? 1 : -1;
		Regler r = reglerBei(mx, my);
		int[] beat = beatFeld(mx, my);
		if (r != null) {
			merken();
			Bild b = bild();
			if (b != null) setze(r.kanal(), b.werte[r.kanal().ordinal()] + um * (r.kanal().inBloecken() ? 0.05f : 1));
		} else if (beat != null && beat[0] >= 3 && zeichen(entwurf.takt, beat[0], beat[1]) != '.') {
			merken();
			char c = (char) Math.max('a', Math.min('y', zeichen(entwurf.takt, beat[0], beat[1]) + um));
			setzeZeichen(beat[0], beat[1], c);
		} else if (Neon.ueber(mx, my, vx, vy, vb, vh)) {
			griffe.zoome(mx, my, um);
		} else if (reiter == Reiter.ANGABEN && preisFeld.isMouseOver(mx, my)) {
			setzePreis(entwurf.preis + um * 10);
		}
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (e.key() == InputConstants.KEY_ESCAPE && verlassen) {
			verlassen = false;
			return true;
		}
		if (verlassen) return true;
		if (griffe.aktiv()) {
			if (e.key() == InputConstants.KEY_ESCAPE) {
				griffe.abbrechen();
				griff = null;
			} else if (griffe.perTaste()) {
				if (e.key() == InputConstants.KEY_RETURN) griffe.fertig();
				else griffe.taste(buchstabe(e));
			}
			return true;
		}
		boolean schreibt = nameFeld.isFocused() || textFeld.isFocused() || preisFeld.isFocused();
		if (e.hasControlDown()) {
			Runnable aktion = switch (buchstabe(e)) {
				case "s" -> this::speichere;
				case "z" -> schreibt ? null : () -> rueckgaengig(zurueck, vor);
				case "y" -> schreibt ? null : () -> rueckgaengig(vor, zurueck);
				case "c" -> schreibt ? null : this::kopiere;
				case "v" -> schreibt ? null : this::fuegeEin;
				default -> null;
			};
			if (aktion != null) {
				aktion.run();
				return true;
			}
		} else if (!schreibt) {
			switch (e.key()) {
				case InputConstants.KEY_SPACE -> abspielen();
				case InputConstants.KEY_DELETE, InputConstants.KEY_BACKSPACE -> loescheBild();
				case InputConstants.KEY_LEFT -> naechstesBild(-1);
				case InputConstants.KEY_RIGHT -> naechstesBild(1);
				case InputConstants.KEY_NUMPAD1 -> griffe.ansicht(0, 4);
				case InputConstants.KEY_NUMPAD3 -> griffe.ansicht(90, 4);
				case InputConstants.KEY_NUMPAD7 -> griffe.ansicht(0, 90);
				default -> {
					if (minecraft.player != null && !laeuft && griffe.taste(buchstabe(e))) {
						reiter = Reiter.POSE;
						return true;
					}
					return super.keyPressed(e);
				}
			}
			return true;
		}
		return super.keyPressed(e);
	}

	/** Buchstabe, der auf der Taste steht: Z und Y liegen auf deutschen Tastaturen vertauscht. */
	private static String buchstabe(KeyEvent e) {
		return InputConstants.getKey(e).getDisplayName().getString().toLowerCase(Locale.ROOT);
	}
}
