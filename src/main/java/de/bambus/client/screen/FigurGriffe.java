package de.bambus.client.screen;

import de.bambus.client.Farben;
import de.bambus.client.emote.Emote;
import de.bambus.client.emote.Kanal;
import de.bambus.client.emote.Kanal.Teil;
import de.bambus.client.emote.Skelett;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.Locale;

/**
 * Die Bühne des Emote-Creators zum Anfassen, bedient wie in Blender: Körperteile lassen sich direkt an der Figur
 * ziehen, um das gewählte Gelenk liegen farbige Dreh-Ringe (rot, grün, blau – je Regler einer – und außen ein weißer
 * für die Blickrichtung), Hände und Füße ziehen den ganzen Arm oder das ganze Bein mit. Leere Fläche dreht die Ansicht.
 */
final class FigurGriffe {

	/** Was die Griffe vom Creator brauchen. */
	interface Entwurf {
		/** Die Haltung, die gerade zu sehen ist. */
		float[] werte();

		/** Übernimmt Werte, die sich geändert haben. */
		void setze(Teil teil, float[] werte);

		Teil teil();

		void waehle(Teil teil);

		/** Vor der ersten Änderung eines Zugs (für „Rückgängig“). */
		void beginne();

		/** Nimmt den ganzen Zug zurück. */
		void verwirf();
	}

	private static final Teil[] GLIEDER = {Teil.R_ARM, Teil.L_ARM, Teil.R_BEIN, Teil.L_BEIN};
	private static final int ECKEN = 64;
	/** Ab so viel Neigung zum Betrachter folgt ein Ring der Maus im Kreis, sonst entlang seiner Tangente. */
	private static final float FLACH = 0.35f;
	/** Mitte der Figur über dem Boden (Blöcke) – darum dreht sich die Ansicht. */
	private static final float MITTE = 0.9625f;
	private static final int WEISS = 0xFFFFFFFF, GELB = 0xFFFFE14D;

	private enum Art { ANSICHT, SCHIEBEN, RING, BLICKRING, PFEIL, ZIEHEN, GREIFEN }

	/** Etwas unter der Maus, das man greifen kann. */
	private record Griff(Art art, Teil teil, Skelett.Ring ring, float stelle) {}

	private final Entwurf entwurf;

	// Ansicht: Drehung und Höhe in Grad (90 = von oben, −90 = von unten)
	private float blick = 20, hoch = 8, zoom = 1, schiebX, schiebY;
	private float zielBlick = 20, zielHoch = 8;
	private int x, y, b, h;
	private long letztesBild;

	// laufender Zug
	private Griff aktiv;
	private boolean perTaste;               // mit G oder R begonnen: läuft ohne gedrückte Maustaste
	private boolean bewegt;
	private float[] start;
	private Matrix4f startSicht;
	private Vector3f startMitte, startGriff;
	private float startX, startY, letzterWinkel, summe, vorne;
	private float mausX, mausY;

	FigurGriffe(Entwurf entwurf) {
		this.entwurf = entwurf;
	}

	// ================================================================ Ansicht

	private float groesse() {
		return h * 0.36f * zoom;
	}

	private Quaternionf drehung() {
		return new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(-hoch));
	}

	private Vector3f versatz() {
		return drehung().transform(new Vector3f(0, -MITTE, 0)).add(schiebX / groesse(), schiebY / groesse(), 0);
	}

	/** Raum des Spielers → GUI-Pixel; dieselbe Rechnung wie beim Zeichnen der Figur. */
	private Matrix4f sicht() {
		float s = groesse();
		return new Matrix4f().translate(x + b / 2f, y + h / 2f, 0).scale(s, s, -s).translate(versatz())
				.rotate(drehung()).rotateY((float) Math.toRadians(-blick));
	}

	/** Dreht die Ansicht weich dorthin und stellt Vergrößerung und Ausschnitt zurück. */
	void ansicht(float neuerBlick, float neueHoehe) {
		zielBlick = blick + weg(blick, neuerBlick);
		zielHoch = neueHoehe;
		zoom = 1;
		schiebX = schiebY = 0;
	}

	boolean istAnsicht(float b, float h) {
		return Math.abs(weg(zielBlick, b)) < 0.5f && Math.abs(zielHoch - h) < 0.5f;
	}

	/** Kürzester Weg zwischen zwei Winkeln in Grad. */
	private static float weg(float von, float nach) {
		return ((nach - von) % 360 + 540) % 360 - 180;
	}

	/** Vergrößert um die Stelle unter der Maus. */
	void zoome(double mx, double my, int um) {
		float alt = zoom;
		zoom = Math.max(0.6f, Math.min(5, zoom * (um > 0 ? 1.15f : 1 / 1.15f)));
		float k = zoom / alt - 1;
		schiebX -= ((float) mx - x - b / 2f - schiebX) * k;
		schiebY -= ((float) my - y - h / 2f - schiebY) * k;
		if (zoom <= 1) schiebX = schiebY = 0;
	}

	// ================================================================ Zeichnen

	/** @param griffe  Ringe und Handgriffe zeigen (nicht beim Abspielen) */
	void zeichne(GuiGraphics g, Font font, int mx, int my, int x, int y, int b, int h, Emote emote, float zeit, boolean griffe) {
		this.x = x;
		this.y = y;
		this.b = b;
		this.h = h;
		mausX = mx;
		mausY = my;
		long jetzt = System.nanoTime();
		float k = 1 - (float) Math.exp(-Math.min(0.1f, (jetzt - letztesBild) / 1e9f) * 14);
		letztesBild = jetzt;
		blick += (zielBlick - blick) * k;
		hoch += (zielHoch - hoch) * k;
		if (perTaste) ziehe(mx, my, false);

		EmoteSpieler.zeichne(g, emote, zeit, x, y, x + b, y + h, Math.round(groesse()), blick, drehung(), versatz());
		if (!griffe) return;
		Skelett s = new Skelett(entwurf.werte(), sicht());
		Griff ueber = aktiv != null ? aktiv : unter(s, mx, my);
		g.enableScissor(x, y, x + b, y + h);
		if (aktiv == null && ueber != null && ueber.art() == Art.ZIEHEN) kasten(g, s, ueber.teil(), 0xB0FFFFFF);
		if (aktiv == null || aktiv.art() == Art.ANSICHT || aktiv.art() == Art.SCHIEBEN) {
			if (entwurf.teil() != Teil.GANZ) kasten(g, s, entwurf.teil(), Farben.alpha(Ui.akzent(), 150));
			for (Teil glied : GLIEDER) {
				Vector3f p = hand(s, glied);
				boolean an = ueber != null && ueber.art() == Art.GREIFEN && ueber.teil() == glied;
				Ui.kreis(g, p.x, p.y, an ? 5 : 3.8f, an ? GELB : 0xD0FFFFFF);
				Ui.kreis(g, p.x, p.y, an ? 3.4f : 2.4f, 0xFF10161D);
			}
			ringe(g, s, ueber);
		} else {
			zug(g, font, s);
		}
		g.disableScissor();
	}

	private float radius() {
		return Math.max(20, Math.min(46, h * 0.17f));
	}

	private void ringe(GuiGraphics g, Skelett s, Griff ueber) {
		Teil teil = entwurf.teil();
		Vector3f m = s.gelenk(teil);
		float r = radius();
		if (teil != Teil.GANZ) {
			kreis(g, m, new Vector3f(0, 0, 1), r * 1.2f, ueber != null && ueber.art() == Art.BLICKRING ? WEISS : 0x70FFFFFF, 0.6f, false);
		} else {
			Vector3f spitze = pfeilspitze(s, m);
			boolean an = ueber != null && ueber.art() == Art.PFEIL;
			int farbe = an ? GELB : Kanal.Achse.Z.farbe;
			strich(g, m.x, m.y, spitze.x, spitze.y, an ? 1.1f : 0.8f, farbe);
			Ui.kreis(g, spitze.x, spitze.y, an ? 4.2f : 3.4f, farbe);
		}
		for (Skelett.Ring ring : s.ringe(teil)) {
			boolean an = ueber != null && ueber.art() == Art.RING && ueber.ring().kanal() == ring.kanal();
			kreis(g, m, ring.achse(), r, an ? GELB : ring.kanal().achse().farbe, an ? 1.1f : 0.8f, true);
		}
		Ui.kreis(g, m.x, m.y, 1.8f, WEISS);
	}

	/** Während des Ziehens: nur der benutzte Ring, der überstrichene Winkel und die Werte. */
	private void zug(GuiGraphics g, Font font, Skelett s) {
		Teil teil = aktiv.teil();
		StringBuilder text = new StringBuilder();
		switch (aktiv.art()) {
			case RING, BLICKRING -> {
				Vector3f achse = aktiv.art() == Art.RING ? aktiv.ring().achse() : new Vector3f(0, 0, 1);
				float r = radius() * (aktiv.art() == Art.RING ? 1 : 1.2f);
				int farbe = aktiv.art() == Art.RING ? aktiv.ring().kanal().achse().farbe : WEISS;
				kreis(g, startMitte, achse, r, farbe, 1.1f, false);
				Vector3f von = new Vector3f(startGriff).normalize(r), bis = new Vector3f(von).rotateAxis(summe, achse.x, achse.y, achse.z);
				int stufen = Math.max(1, Math.min(60, (int) (Math.abs(summe) / 0.06f)));
				for (int i = 1; i <= stufen; i++) {   // überstrichene Fläche als Fächer
					Vector3f p = new Vector3f(von).rotateAxis(summe * i / stufen, achse.x, achse.y, achse.z);
					strich(g, startMitte.x, startMitte.y, startMitte.x + p.x, startMitte.y + p.y, 0.4f, Farben.alpha(farbe, 60));
				}
				strich(g, startMitte.x, startMitte.y, startMitte.x + von.x, startMitte.y + von.y, 0.6f, Farben.alpha(farbe, 170));
				strich(g, startMitte.x, startMitte.y, startMitte.x + bis.x, startMitte.y + bis.y, 0.8f, WEISS);
			}
			case PFEIL -> {
				Vector3f m = s.gelenk(Teil.GANZ), spitze = pfeilspitze(s, m);
				strich(g, m.x, m.y, spitze.x, spitze.y, 1.1f, GELB);
				Ui.kreis(g, spitze.x, spitze.y, 4.2f, GELB);
			}
			case GREIFEN -> {
				Teil unten = Skelett.unteres(teil);
				Vector3f oben = s.gelenk(teil), mitte = s.gelenk(unten), ende = hand(s, teil);
				strich(g, oben.x, oben.y, mitte.x, mitte.y, 0.8f, GELB);
				strich(g, mitte.x, mitte.y, ende.x, ende.y, 0.8f, GELB);
				Ui.kreis(g, oben.x, oben.y, 2.2f, WEISS);
				Ui.kreis(g, mitte.x, mitte.y, 2.2f, WEISS);
				Ui.kreis(g, ende.x, ende.y, 4, GELB);
			}
			default -> kasten(g, s, teil, GELB);
		}
		float[] w = entwurf.werte();
		for (Kanal k : Kanal.values()) {
			boolean dabei = aktiv.art() == Art.RING ? k == aktiv.ring().kanal() : aktiv.art() == Art.PFEIL ? k == Kanal.HOEHE
					: k.teil == teil || aktiv.art() == Art.GREIFEN && k.teil == Skelett.unteres(teil) && k.achse() == Kanal.Achse.X;
			if (!dabei) continue;
			if (!text.isEmpty()) text.append("   ");
			text.append(de.bambus.client.Sprache.t(k.titel)).append(' ').append(zahl(k, w[k.ordinal()]));
		}
		float breite = Math.min(b - 8, font.width(text.toString()) * 0.8f + 16);
		Ui.rund(g, x + (b - breite) / 2, y + 4, breite, perTaste ? 27 : 16, 5, 0xD010161D);
		Ui.textMitte(g, font, text.toString(), x + b / 2f, y + 8, 0.8f, WEISS);
		if (perTaste) Ui.textMitte(g, font, Ui.kuerzen(font, "X Y Z: Achse · Klick: fertig · Esc: abbrechen", 0.7f, b - 16), x + b / 2f, y + 20, 0.7f, Ui.leise());
	}

	static String zahl(Kanal k, float wert) {
		return k.inBloecken() ? String.format(Locale.GERMANY, "%.2f", wert) : Math.round(wert) + "°";
	}

	private static Vector3f hand(Skelett s, Teil glied) {
		Teil unten = Skelett.unteres(glied);
		return s.punkt(unten, Skelett.ende(unten));
	}

	private Vector3f pfeilspitze(Skelett s, Vector3f mitte) {
		Vector3f hoch = s.hoch();   // von oben gesehen zeigt der Pfeil auf den Betrachter – dann bleibt er greifbar kurz
		float l = (float) Math.hypot(hoch.x, hoch.y), r = radius() * 1.55f;
		return l < 1 ? new Vector3f(mitte).add(0, -12, 0) : new Vector3f(mitte).add(hoch.mul(Math.min(r / l, r / hoch.length() * 1.4f)));
	}

	/** Umriss des Körperteils. */
	private static void kasten(GuiGraphics g, Skelett s, Teil teil, int farbe) {
		Vector3f[] e = s.ecken(teil);
		for (int i = 0; i < 8; i++) {
			for (int bit = 1; bit < 8; bit <<= 1) if ((i & bit) == 0) strich(g, e[i].x, e[i].y, e[i | bit].x, e[i | bit].y, 0.5f, farbe);
		}
	}

	/** Kreis im Raum um die Achse; {@code hinten}: die abgewandte Hälfte nur angedeutet. */
	private static void kreis(GuiGraphics g, Vector3f m, Vector3f achse, float r, int farbe, float dicke, boolean hinten) {
		Vector3f u = quer(achse), v = new Vector3f(achse).cross(u);
		for (int lage = 0; lage < 2; lage++) {   // erst hinten, dann vorn
			for (int i = 0; i < ECKEN; i++) {
				Vector3f p = aufKreis(u, v, r, i), q = aufKreis(u, v, r, i + 1);
				boolean vorn = !hinten || p.z + q.z >= -0.02f * r;
				if (vorn != (lage == 1)) continue;
				strich(g, m.x + p.x, m.y + p.y, m.x + q.x, m.y + q.y, vorn ? dicke : dicke * 0.6f, vorn ? farbe : Farben.alpha(farbe, 60));
			}
		}
	}

	private static Vector3f aufKreis(Vector3f u, Vector3f v, float r, int i) {
		float w = i * 2 * (float) Math.PI / ECKEN;
		return new Vector3f(u).mul((float) Math.cos(w) * r).add(new Vector3f(v).mul((float) Math.sin(w) * r));
	}

	/** Irgendeine Richtung senkrecht zur Achse. */
	private static Vector3f quer(Vector3f achse) {
		return (Math.abs(achse.x) < 0.8f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0)).cross(achse).normalize();
	}

	/** Linie mit halber Dicke {@code d}, an den Rändern weich auslaufend. */
	private static void strich(GuiGraphics g, float x1, float y1, float x2, float y2, float d, int farbe) {
		float l = (float) Math.hypot(x2 - x1, y2 - y1);
		if (l < 0.01f) return;
		int f = 16;   // feiner zeichnen, als die GUI-Pixel erlauben
		g.pose().pushMatrix();
		g.pose().translate(x1, y1);
		g.pose().rotate((float) Math.atan2(y2 - y1, x2 - x1));
		g.pose().scale(1f / f, 1f / f);
		int lang = Math.max(1, Math.round(l * f)), dick = Math.max(1, Math.round(d * f)), weich = Math.round((d + 0.35f) * f);
		g.fill(0, -weich, lang, weich, Farben.alpha(farbe, (farbe >>> 24) / 3));
		g.fill(0, -dick, lang, dick, farbe);
		g.pose().popMatrix();
	}

	// ================================================================ Greifen

	/** Was liegt unter der Maus? Handgriffe zuerst, dann die Ringe, dann die Figur selbst. */
	private Griff unter(Skelett s, float mx, float my) {
		if (mx < x || my < y || mx >= x + b || my >= y + h) return null;
		for (Teil glied : GLIEDER) {
			Vector3f p = hand(s, glied);
			if (Math.hypot(p.x - mx, p.y - my) < 5.5) return new Griff(Art.GREIFEN, glied, null, 0);
		}
		Teil teil = entwurf.teil();
		Vector3f m = s.gelenk(teil);
		if (teil == Teil.GANZ) {
			Vector3f spitze = pfeilspitze(s, m);
			if (zurStrecke(mx, my, m.x, m.y, spitze.x, spitze.y) < 3 || Math.hypot(spitze.x - mx, spitze.y - my) < 6) return new Griff(Art.PFEIL, teil, null, 0);
		}
		float r = radius(), beste = 4;
		Griff treffer = null;
		for (Skelett.Ring ring : s.ringe(teil)) {
			Vector3f u = quer(ring.achse()), v = new Vector3f(ring.achse()).cross(u);
			for (int i = 0; i < ECKEN; i++) {
				Vector3f p = aufKreis(u, v, r, i), q = aufKreis(u, v, r, i + 1);
				if (p.z + q.z < -0.02f * r) continue;
				float d = zurStrecke(mx, my, m.x + p.x, m.y + p.y, m.x + q.x, m.y + q.y);
				if (d < beste) {
					beste = d;
					treffer = new Griff(Art.RING, teil, ring, 0);
				}
			}
		}
		if (treffer != null) return treffer;
		if (teil != Teil.GANZ && Math.abs(Math.hypot(m.x - mx, m.y - my) - r * 1.2f) < 3) return new Griff(Art.BLICKRING, teil, null, 0);
		Skelett.Treffer figur = s.treffer(mx, my);
		return figur == null ? null : new Griff(Art.ZIEHEN, figur.teil(), null, figur.stelle());
	}

	private static float zurStrecke(float px, float py, float x1, float y1, float x2, float y2) {
		float dx = x2 - x1, dy = y2 - y1, l = dx * dx + dy * dy;
		float k = l < 1e-6f ? 0 : Math.max(0, Math.min(1, ((px - x1) * dx + (py - y1) * dy) / l));
		return (float) Math.hypot(px - x1 - dx * k, py - y1 - dy * k);
	}

	/** Maustaste auf der Bühne: greift, was darunter liegt – sonst dreht (mit Shift: verschiebt) sich die Ansicht. */
	void druecke(double mx, double my, boolean nurAnsicht, boolean shift) {
		Skelett s = new Skelett(entwurf.werte(), sicht());
		Griff ziel = nurAnsicht ? null : unter(s, (float) mx, (float) my);
		if (ziel == null) ziel = new Griff(shift ? Art.SCHIEBEN : Art.ANSICHT, null, null, 0);
		if (ziel.art() == Art.ZIEHEN || ziel.art() == Art.GREIFEN) entwurf.waehle(ziel.teil());
		beginne(ziel, s, (float) mx, (float) my, false);
	}

	private void beginne(Griff ziel, Skelett s, float mx, float my, boolean taste) {
		aktiv = ziel;
		perTaste = taste;
		bewegt = false;
		startX = mx;
		startY = my;
		summe = 0;
		if (ziel.teil() == null) return;
		start = entwurf.werte().clone();
		startSicht = sicht();
		startMitte = s.gelenk(ziel.teil());
		switch (ziel.art()) {
			case ZIEHEN -> {
				startGriff = s.punkt(ziel.teil(), ziel.stelle());
				vorne = startGriff.z - startMitte.z < -0.2f * startGriff.distance(startMitte) ? -1 : 1;
			}
			case GREIFEN -> startGriff = hand(s, ziel.teil());
			case RING -> {
				startGriff = aufRing(ziel.ring().achse(), mx, my);
				letzterWinkel = 0;
			}
			case BLICKRING -> {
				startGriff = new Vector3f(mx - startMitte.x, my - startMitte.y, 0);
				if (startGriff.length() < 1) startGriff.set(1, 0, 0);
			}
			default -> startGriff = new Vector3f(startMitte);
		}
	}

	/** Stelle auf dem Ring (von seiner Mitte aus), auf die die Maus zeigt. */
	private Vector3f aufRing(Vector3f achse, float mx, float my) {
		Vector3f p = new Vector3f(mx - startMitte.x, my - startMitte.y, 0);
		if (Math.abs(achse.z) > FLACH) {
			p.z = -(achse.x * p.x + achse.y * p.y) / achse.z;
		} else {   // fast von der Kante gesehen: der vordere Bogen
			p.fma(-p.dot(achse), achse);
			float r = radius(), l = p.length();
			if (l >= r) p.mul(r / l);
			else p.add(zumBetrachter(achse).mul((float) Math.sqrt(r * r - l * l)));
		}
		return p.length() < 0.5f ? quer(achse) : p;
	}

	/** Richtung in der Ebene des Rings, die am weitesten zum Betrachter zeigt. */
	private static Vector3f zumBetrachter(Vector3f achse) {
		return new Vector3f(0, 0, 1).fma(-achse.z, achse).normalize();
	}

	/** Bewegt das Gegriffene. @param raster in 5-Grad-Schritten (Strg) */
	void ziehe(double mausX, double mausY, boolean raster) {
		if (aktiv == null) return;
		float mx = (float) mausX, my = (float) mausY;
		if (aktiv.teil() == null) {
			if (aktiv.art() == Art.ANSICHT) {
				blick = zielBlick = zielBlick + (mx - startX) * 0.9f;
				hoch = zielHoch = Math.max(-90, Math.min(90, zielHoch + (my - startY) * 0.9f));
			} else {
				schiebX += mx - startX;
				schiebY += my - startY;
			}
			startX = mx;
			startY = my;
			return;
		}
		if (!bewegt) {
			if (Math.hypot(mx - startX, my - startY) < (perTaste ? 0.5 : 2)) return;   // nur angeklickt
			bewegt = true;
			entwurf.beginne();
		}
		float[] w = aktiv.art() == Art.ZIEHEN || aktiv.art() == Art.GREIFEN ? entwurf.werte().clone() : start.clone();
		switch (aktiv.art()) {
			case RING -> {
				summe += drehwinkel(mx, my);
				Kanal k = aktiv.ring().kanal();
				float wirkung = aktiv.ring().wirkung(), kleinste = (float) Math.toRadians(0.3);
				if (Math.abs(wirkung) < kleinste) wirkung = wirkung < 0 ? -kleinste : kleinste;
				w[k.ordinal()] = runde(start[k.ordinal()] + summe / wirkung, raster ? 5 : 1);
			}
			case BLICKRING -> {
				summe += weg((float) Math.toDegrees(summe), (float) Math.toDegrees(Math.atan2(my - startMitte.y, mx - startMitte.x)
						- Math.atan2(startGriff.y, startGriff.x))) * (float) Math.PI / 180;
				w = entwurf.werte().clone();
				Skelett.drehe(w, start, startSicht, aktiv.teil(), raster ? (float) Math.toRadians(runde((float) Math.toDegrees(summe), 5)) : summe);
			}
			case PFEIL -> {
				Vector3f hoch = new Skelett(start, startSicht).hoch();
				float l = hoch.x * hoch.x + hoch.y * hoch.y;
				float weg = l < 25 ? (startY - my) / 60 : ((mx - startX) * hoch.x + (my - startY) * hoch.y) / l;
				w[Kanal.HOEHE.ordinal()] = runde(start[Kanal.HOEHE.ordinal()] + weg, raster ? 0.1f : 0.01f);
			}
			case ZIEHEN -> {
				float zx = startGriff.x + mx - startX, zy = startGriff.y + my - startY;
				if (Math.hypot(zx - startMitte.x, zy - startMitte.y) > startGriff.distance(startMitte) * 0.98f) vorne = 1;   // am Rand: danach kommt das Glied nach vorn
				Skelett.ziehe(w, startSicht, aktiv.teil(), aktiv.stelle(), zx, zy, vorne);
			}
			case GREIFEN -> Skelett.greife(w, startSicht, aktiv.teil(), new Vector3f(startGriff).add(mx - startX, my - startY, 0));
			default -> { }
		}
		entwurf.setze(aktiv.teil(), w);
	}

	/** Wie weit die Maus den Ring seit dem letzten Mal gedreht hat (Bogenmaß um seine Achse). */
	private float drehwinkel(float mx, float my) {
		Vector3f achse = aktiv.ring().achse();
		if (Math.abs(achse.z) > FLACH) {
			Vector3f p = aufRing(achse, mx, my);
			float jetzt = startGriff.angleSigned(p, achse), um = jetzt - letzterWinkel;
			letzterWinkel = jetzt;
			return um > Math.PI ? um - 2 * (float) Math.PI : um < -Math.PI ? um + 2 * (float) Math.PI : um;
		}
		// von der Kante gesehen: entlang der Linie, gemessen an der Stelle, die dem Betrachter am nächsten ist
		Vector3f tangente = new Vector3f(achse).cross(zumBetrachter(achse).mul(radius()));
		float l = tangente.x * tangente.x + tangente.y * tangente.y;
		float jetzt = ((mx - startX) * tangente.x + (my - startY) * tangente.y) / l, um = jetzt - letzterWinkel;
		letzterWinkel = jetzt;
		return um;
	}

	private static float runde(float wert, float stufe) {
		return Math.round(wert / stufe) * stufe;
	}

	// ================================================================ Tasten und Ende

	/** Läuft ein Zug, der mit einer Taste begonnen wurde? */
	boolean perTaste() {
		return aktiv != null && perTaste;
	}

	boolean aktiv() {
		return aktiv != null;
	}

	/** Zug beenden und behalten. */
	void fertig() {
		aktiv = null;
	}

	/** Zug beenden und alles so lassen wie vorher. */
	void abbrechen() {
		boolean zurueck = aktiv != null && aktiv.teil() != null && bewegt;
		aktiv = null;
		if (zurueck) entwurf.verwirf();
	}

	/** Tasten wie in Blender: G greift, R dreht, X/Y/Z wählen die Achse, 1/3/7 (Ziffernblock) die Ansicht. */
	boolean taste(String taste) {
		if (b <= 0 || aktiv != null && !perTaste) return false;
		Teil teil = entwurf.teil();
		switch (taste) {
			case "g" -> starteTaste(teil == Teil.GANZ ? new Griff(Art.PFEIL, teil, null, 0) : griffG(teil));
			case "r" -> {
				if (teil == Teil.GANZ) return taste("y");
				starteTaste(new Griff(Art.BLICKRING, teil, null, 0));
			}
			case "x", "y", "z" -> {
				if (aktiv != null) abbrechen();
				Skelett s = new Skelett(entwurf.werte(), sicht());
				List<Skelett.Ring> ringe = s.ringe(teil);
				for (Skelett.Ring r : ringe) {
					if (r.kanal().achse().name().equalsIgnoreCase(taste)) {
						starteTaste(new Griff(Art.RING, teil, r, 0));
						return true;
					}
				}
				if (teil == Teil.GANZ) starteTaste(new Griff(Art.PFEIL, teil, null, 0));
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	/** G: bei Armen und Beinen die Hand oder den Fuß greifen, sonst das Teil am Ende. */
	private static Griff griffG(Teil teil) {
		for (Teil glied : GLIEDER) if (teil == glied) return new Griff(Art.GREIFEN, teil, null, 0);
		return new Griff(Art.ZIEHEN, teil, null, Skelett.ende(teil));
	}

	private void starteTaste(Griff griff) {
		if (aktiv != null) abbrechen();
		beginne(griff, new Skelett(entwurf.werte(), sicht()), mausX, mausY, true);
	}
}
