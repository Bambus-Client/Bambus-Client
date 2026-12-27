package de.bambus.client.turbo;

import net.minecraft.client.renderer.block.model.BakedQuad;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Die Flächen eines Item-Modells, sortiert nach ihren sechs Richtungen. Ein Schwert besteht aus zwei großen Flächen und
 * weit über hundert winzigen Kanten – von der Kamera aus zeigt immer mindestens die Hälfte davon weg.
 */
final class ItemFlaechen {
	private static final int SCHRAEG = 6;
	private static final int ALLE = 0b111111;
	/** So dünn ist ein flaches Item (ein Bildpunkt der Textur), mit etwas Luft für Rundung. */
	private static final float FLACH = 1.05f / 16;

	private final List<BakedQuad> alle;
	private final BakedQuad letzte;
	/** Richtung je Fläche: Achse × 2, +1 für die positive Seite, {@link #SCHRAEG} = keiner Achse zugeordnet. */
	private final byte[] richtung;
	/** Je Richtung die Ebene, ab der die Kamera die erste Fläche von vorn sieht. */
	private final float[] ebene = new float[6];
	/** Bei flachen Items die Achse durch die Dicke, sonst -1. */
	private final int dickeAchse;
	private final float dicke;
	/** Fertige Teil-Listen je Auswahl der sechs Richtungen. */
	@SuppressWarnings("unchecked")
	private final List<BakedQuad>[] auswahl = new List[ALLE + 1];

	ItemFlaechen(List<BakedQuad> flaechen) {
		alle = List.copyOf(flaechen);
		letzte = alle.getLast();
		richtung = new byte[alle.size()];
		Arrays.fill(ebene, Float.POSITIVE_INFINITY);
		float[] min = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY}, max = {Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
		Vector3f a = new Vector3f(), b = new Vector3f();
		boolean schraeg = false;
		for (int i = 0; i < richtung.length; i++) {
			BakedQuad q = alle.get(i);
			Vector3fc p = q.position(0);
			for (int e = 0; e < 4; e++) for (int x = 0; x < 3; x++) {
				float w = q.position(e).get(x);
				min[x] = Math.min(min[x], w);
				max[x] = Math.max(max[x], w);
			}
			// Die Umlaufrichtung entscheidet wie bei der Grafikkarte, welche Seite vorn ist
			q.position(1).sub(p, a).cross(q.position(2).sub(p, b)).normalize();
			int r = achse(a);
			richtung[i] = (byte) r;
			if (r == SCHRAEG) schraeg = true;
			else ebene[r] = Math.min(ebene[r], seite(r) * p.get(r >> 1));
		}
		int flach = -1;
		for (int x = 0; x < 3 && !schraeg; x++) if (max[x] - min[x] <= FLACH) flach = x;
		dickeAchse = flach;
		dicke = flach < 0 ? 0 : max[flach] - min[flach];
	}

	/** Gehört dieser Eintrag noch zu der Liste? (Der Schlüssel ist nur ihre erste Fläche.) */
	boolean passt(List<BakedQuad> flaechen) {
		return flaechen.size() == alle.size() && flaechen.getLast() == letzte;
	}

	/**
	 * Nur die Flächen, die man sehen kann.
	 * @param kamera Kamera im Raum des Items
	 * @param luft so weit kann das Auge neben der Kamera liegen
	 * @param bildpunkte wie viele Bildpunkte eine Einheit des Items gerade groß ist
	 */
	List<BakedQuad> sichtbar(Vector3f kamera, float luft, float bildpunkte) {
		int maske = 0;
		for (int r = 0; r < 6; r++) if (seite(r) * kamera.get(r >> 1) + luft > ebene[r]) maske |= 1 << r;
		if (dickeAchse >= 0 && kantenZuDuenn(kamera, bildpunkte)) maske &= 0b11 << dickeAchse * 2;
		List<BakedQuad> l = auswahl[maske];
		return l != null ? l : (auswahl[maske] = filter(maske));
	}

	/**
	 * Von schräg gesehen ragen die Kanten so weit heraus – unter einem halben Bildpunkt fällt das nicht auf. Fast genau von
	 * der Seite gesehen sind sie dagegen alles, was vom Item übrig ist.
	 */
	private boolean kantenZuDuenn(Vector3f kamera, float bildpunkte) {
		float x = kamera.x - 0.5f, y = kamera.y - 0.5f, z = kamera.z - 0.5f;
		float laenge2 = x * x + y * y + z * z, tief = dickeAchse == 0 ? x : dickeAchse == 1 ? y : z;
		float vorn2 = tief * tief / laenge2, breite = dicke * bildpunkte;
		return vorn2 > 0.1f && breite * breite * (1 - vorn2) < 0.25f;
	}

	private List<BakedQuad> filter(int maske) {
		List<BakedQuad> l = new ArrayList<>();
		for (int i = 0; i < richtung.length; i++) if (richtung[i] == SCHRAEG || (maske & 1 << richtung[i]) != 0) l.add(alle.get(i));
		return l.size() == alle.size() ? alle : List.copyOf(l);
	}

	private static int achse(Vector3f n) {
		for (int x = 0; x < 3; x++) if (Math.abs(n.get(x)) > 0.9999f) return x * 2 + (n.get(x) > 0 ? 1 : 0);
		return SCHRAEG;
	}

	private static int seite(int richtung) {
		return (richtung & 1) == 1 ? 1 : -1;
	}
}
