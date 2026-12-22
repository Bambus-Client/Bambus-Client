package de.bambus.client.emote;

import de.bambus.client.emote.Kanal.Teil;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Wo die Gelenke einer Haltung auf dem Bildschirm liegen und um welche Achsen sie sich drehen – Grundlage für das
 * Greifen und Drehen an der Figur im Emote-Creator. Rechnet genau wie Minecraft beim Zeichnen des Spielers.
 *
 * <p>Bildschirm: x nach rechts, y nach unten, z zum Betrachter hin (in GUI-Pixeln).</p>
 */
public final class Skelett {

	/** Ein Ring: dreht {@code kanal} um {@code achse} (Länge 1, Bildschirm); {@code wirkung} = Bogenmaß um diese Achse je Einheit. */
	public record Ring(Kanal kanal, Vector3f achse, float wirkung) {}

	/** Getroffenes Körperteil samt Stelle auf dem Glied (Pixel im Modellteil). */
	public record Treffer(Teil teil, float stelle, float tiefe) {}

	private static final float PIXEL = 1 / 16f;
	private static final Vector3f OBEN = new Vector3f(0, 1, 0);

	private final Pose p = new Pose();
	private final Matrix4f welt, modell;
	/** Die Ansicht spiegelt: Drehungen laufen auf dem Bildschirm andersherum. */
	private final float spiegel;

	/** @param sicht  Raum des Spielers (Blöcke, Füße bei 0) → Bildschirm */
	public Skelett(float[] werte, Matrix4f sicht) {
		p.zuruecksetzen();
		Kanal.anwenden(werte, p);
		spiegel = Math.signum(sicht.determinant3x3());
		welt = new Matrix4f(sicht).translate(0, p.hoehe, 0);
		modell = new Matrix4f(welt).rotateY((float) Math.toRadians(p.drehung))   // wie AvatarRendererMixin …
				.translate(0, 0.75f, 0).rotateX((float) Math.toRadians(p.neigung)).translate(0, -0.75f, 0)
				.scale(-1, -1, 1).scale(0.9375f).translate(0, -1.501f, 0).scale(PIXEL);   // … und LivingEntityRenderer
	}

	// ================================================================ Körperteile

	/** Teil, an dem dieses hängt (Ellenbogen → Arm, Knie → Bein), sonst es selbst. */
	private static Teil oberes(Teil t) {
		return switch (t) {
			case R_ELLBOGEN -> Teil.R_ARM;
			case L_ELLBOGEN -> Teil.L_ARM;
			case R_KNIE -> Teil.R_BEIN;
			case L_KNIE -> Teil.L_BEIN;
			default -> t;
		};
	}

	/** Das Teil am Ende des Glieds (Arm → Unterarm, Bein → Unterschenkel), sonst es selbst. */
	public static Teil unteres(Teil t) {
		return switch (t) {
			case R_ARM -> Teil.R_ELLBOGEN;
			case L_ARM -> Teil.L_ELLBOGEN;
			case R_BEIN -> Teil.R_KNIE;
			case L_BEIN -> Teil.L_KNIE;
			default -> t;
		};
	}

	private static boolean istArm(Teil t) {
		return oberes(t) == Teil.R_ARM || oberes(t) == Teil.L_ARM;
	}

	private static boolean istGlied(Teil t) {
		return t != Teil.KOPF && t != Teil.KOERPER && t != Teil.GANZ;
	}

	/** Mitte des Glieds neben seinem Drehpunkt: Arme sitzen versetzt an der Schulter. */
	private static float mitteX(Teil t) {
		return oberes(t) == Teil.R_ARM ? -1 : oberes(t) == Teil.L_ARM ? 1 : 0;
	}

	private static float gelenkHoehe(Teil t) {
		return istArm(t) ? Gelenk.ELLBOGEN : Gelenk.KNIE;
	}

	/** Quader des Teils {x1, y1, z1, x2, y2, z2} in seinen eigenen Pixeln. */
	private static float[] kiste(Teil t) {
		float x = mitteX(t), h = gelenkHoehe(t);
		return switch (t) {
			case KOPF -> new float[]{-4, -8, -4, 4, 0, 4};
			case KOERPER, GANZ -> new float[]{-4, 0, -2, 4, 12, 2};
			case R_ARM, L_ARM -> new float[]{x - 2, -2, -2, x + 2, h, 2};
			case R_ELLBOGEN, L_ELLBOGEN -> new float[]{x - 2, h, -2, x + 2, 10, 2};
			case R_BEIN, L_BEIN -> new float[]{-2, 0, -2, 2, h, 2};
			case R_KNIE, L_KNIE -> new float[]{-2, h, -2, 2, 12, 2};
		};
	}

	/** Drehpunkt des Teils im Modell (Pixel). */
	private static Vector3f drehpunkt(Teil t) {
		return switch (oberes(t)) {
			case R_ARM -> new Vector3f(-5, 2, 0);
			case L_ARM -> new Vector3f(5, 2, 0);
			case R_BEIN -> new Vector3f(-1.9f, 12, 0);
			case L_BEIN -> new Vector3f(1.9f, 12, 0);
			default -> new Vector3f();
		};
	}

	/** Drehung {x, y, z} im Bogenmaß, wie sie beim Zeichnen ankommt (siehe Emotes.anwenden). */
	private float[] winkel(Teil t) {
		return switch (oberes(t)) {
			case KOPF -> new float[]{p.kopfX, p.kopfY, p.kopfZ};
			case KOERPER -> new float[]{p.koerperX, p.koerperY, p.koerperZ};
			case R_ARM -> new float[]{p.rArmX, p.rArmY, Pose.seitlich(p.rArmZ, p.rArmX)};
			case L_ARM -> new float[]{p.lArmX, p.lArmY, Pose.seitlich(p.lArmZ, p.lArmX)};
			case R_BEIN -> new float[]{p.rBeinX, p.rBeinY, Pose.seitlich(p.rBeinZ, p.rBeinX)};
			case L_BEIN -> new float[]{p.lBeinX, p.lBeinY, Pose.seitlich(p.lBeinZ, p.lBeinX)};
			default -> new float[3];
		};
	}

	/** Knick {beuge, richtung} des Glieds. */
	private float[] knick(Teil t) {
		return switch (oberes(t)) {
			case R_ARM -> new float[]{p.rEllbogen, p.rEllbogenRichtung};
			case L_ARM -> new float[]{p.lEllbogen, p.lEllbogenRichtung};
			case R_BEIN -> new float[]{p.rKnie, p.rKnieRichtung};
			case L_BEIN -> new float[]{p.lKnie, p.lKnieRichtung};
			default -> new float[2];
		};
	}

	/** Pixel des Teils → Bildschirm; {@code gebeugt}: samt Knick (für Unterarm und Unterschenkel). */
	private Matrix4f matrix(Teil t, boolean gebeugt) {
		float[] w = winkel(t);
		Matrix4f m = new Matrix4f(modell).translate(drehpunkt(t)).rotateZYX(w[2], w[1], w[0]);
		if (!gebeugt || oberes(t) == t) return m;
		float[] k = knick(t);
		float x = mitteX(t), h = gelenkHoehe(t);
		return m.translate(x, h, 0).rotate(Knick.drehung(k[0], k[1])).translate(-x, -h, 0);
	}

	// ================================================================ Punkte und Ringe

	/** Das Gelenk, um das sich das Teil dreht. */
	public Vector3f gelenk(Teil t) {
		if (t == Teil.GANZ) return welt.transformPosition(new Vector3f(0, 0.75f, 0));
		return punkt(t, istGlied(t) && oberes(t) != t ? gelenkHoehe(t) : 0);
	}

	/** Punkt auf der Mittellinie des Teils (Pixel unter dem Drehpunkt des ganzen Glieds). */
	public Vector3f punkt(Teil t, float stelle) {
		return matrix(t, true).transformPosition(new Vector3f(oberes(t) == t && stelle == 0 ? 0 : mitteX(t), stelle, 0));
	}

	/** Stelle am Ende des Teils: Hand, Fuß, Scheitel. */
	public static float ende(Teil t) {
		float[] k = kiste(t);
		return t == Teil.KOPF ? k[1] : k[4];
	}

	/** Ein Block nach oben auf dem Bildschirm: Richtung und Länge der Höhen-Verschiebung. */
	public Vector3f hoch() {
		return welt.transformDirection(new Vector3f(OBEN));
	}

	/** Die Ringe eines Teils – je Regler, der es dreht, einer. */
	public List<Ring> ringe(Teil t) {
		List<Ring> ringe = new ArrayList<>();
		for (Kanal k : Kanal.ALLE) {
			if (k.teil != t || k.inBloecken()) continue;
			float wirkung = k.bogen();
			Vector3f achse;
			Matrix4f raum;
			if (t == Teil.GANZ) {
				raum = welt;
				achse = k == Kanal.DREHUNG ? new Vector3f(OBEN) : new Vector3f(1, 0, 0).rotateY((float) Math.toRadians(p.drehung));
			} else if (oberes(t) != t) {   // Ellenbogen und Knie: Knick um eine waagerechte Achse, die „Richtung“ um den Arm dreht
				raum = matrix(t, false);
				float r = knick(t)[1];
				achse = k.achse() == Kanal.Achse.Y ? new Vector3f(0, -1, 0) : new Vector3f((float) Math.cos(r), 0, (float) Math.sin(r));
			} else {   // Drehung Z · Y · X: die inneren Achsen drehen mit
				float[] w = winkel(t);
				raum = modell;
				achse = switch (k.achse()) {
					case X -> new Vector3f(1, 0, 0).rotateY(w[1]).rotateZ(w[2]);
					case Y -> new Vector3f(OBEN).rotateZ(w[2]);
					case Z -> new Vector3f(0, 0, 1);
				};
				if (k.achse() == Kanal.Achse.Z && istGlied(t)) wirkung *= Pose.seitlich(w[0]);
			}
			ringe.add(new Ring(k, raum.transformDirection(achse).normalize(), wirkung * spiegel));
		}
		return ringe;
	}

	// ================================================================ Treffen

	/** Das vorderste Körperteil unter der Maus – oder null. */
	public Treffer treffer(float mx, float my) {
		Treffer bester = null;
		for (Teil t : Teil.values()) {
			if (t == Teil.GANZ) continue;
			Matrix4f zurueck = matrix(t, true).invert();
			Vector3f von = zurueck.transformPosition(new Vector3f(mx, my, 0)), weg = zurueck.transformDirection(new Vector3f(0, 0, 1));
			float[] k = kiste(t);
			float nah = Float.NEGATIVE_INFINITY, fern = Float.POSITIVE_INFINITY;
			for (int i = 0; i < 3; i++) {
				float w = weg.get(i), a = (k[i] - 0.25f - von.get(i)) / w, b = (k[i + 3] + 0.25f - von.get(i)) / w;
				if (Math.abs(w) < 1e-7f) {
					if (von.get(i) < k[i] || von.get(i) > k[i + 3]) fern = Float.NEGATIVE_INFINITY;
					continue;
				}
				nah = Math.max(nah, Math.min(a, b));
				fern = Math.min(fern, Math.max(a, b));
			}
			if (nah > fern || bester != null && bester.tiefe() >= fern) continue;
			bester = new Treffer(t, von.y + weg.y * fern, fern);
		}
		return bester;
	}

	/** Die acht Ecken des Teils auf dem Bildschirm (Bit 0 = x, Bit 1 = y, Bit 2 = z). */
	public Vector3f[] ecken(Teil t) {
		float[] k = kiste(t);
		Matrix4f m = matrix(t, true);
		Vector3f[] e = new Vector3f[8];
		for (int i = 0; i < 8; i++) {
			e[i] = m.transformPosition(new Vector3f(k[(i & 1) * 3], k[1 + (i >> 1 & 1) * 3], k[2 + (i >> 2 & 1) * 3]));
		}
		return e;
	}

	// ================================================================ Bewegen

	/** Ein Wert, den {@link #loese} ändern darf: kleineres Gewicht = wird seltener benutzt. */
	private record Freiheit(Kanal kanal, float gewicht, float min) {}

	private static List<Freiheit> freiheiten(Teil t, boolean ganzesGlied) {
		List<Freiheit> f = new ArrayList<>();
		for (Kanal k : Kanal.ALLE) {
			if (k.teil == t) f.add(new Freiheit(k, k.achse() == Kanal.Achse.Y && istGlied(t) || k == Kanal.KOPF_NEIGEN ? 0.5f : 1, -k.grenze));
			else if (ganzesGlied && k.teil == unteres(t) && k.achse() == Kanal.Achse.X) f.add(new Freiheit(k, 1, 0));
		}
		return f;
	}

	/**
	 * Dreht ein Teil so, dass die gegriffene Stelle bei (zielX, zielY) liegt. Liegt das Ziel näher am Gelenk als das
	 * Glied lang ist, zeigt es nach vorn (vorne = 1) oder nach hinten (−1).
	 */
	public static void ziehe(float[] werte, Matrix4f sicht, Teil t, float stelle, float zielX, float zielY, float vorne) {
		Skelett s = new Skelett(werte, sicht);
		Vector3f gelenk = s.gelenk(t), arm = s.punkt(t, stelle).sub(gelenk);
		float laenge = arm.length(), dx = zielX - gelenk.x, dy = zielY - gelenk.y, weit = (float) Math.hypot(dx, dy);
		if (laenge < 1e-3f) return;
		Vector3f ziel = weit >= laenge ? new Vector3f(dx, dy, 0).mul(laenge / weit)
				: new Vector3f(dx, dy, vorne * (float) Math.sqrt(laenge * laenge - weit * weit));
		if (oberes(t) != t) {
			beuge(werte, s, t, ziel);
			return;
		}
		ziel.add(gelenk);
		loese(werte, freiheiten(t, false), w -> abstand(new Skelett(w, sicht).punkt(t, stelle), ziel, laenge));
	}

	/** Ellenbogen und Knie lassen sich direkt ausrechnen: Beuge = Winkel zum gestreckten Glied, Richtung = wohin. */
	private static void beuge(float[] werte, Skelett s, Teil t, Vector3f ziel) {
		Vector3f d = s.matrix(t, false).invert().transformDirection(ziel).normalize();
		for (Kanal k : Kanal.ALLE) {
			if (k.teil != t) continue;
			float sinn = 0;
			for (Kanal b : Kanal.ALLE) if (b.teil == t && b.achse() == Kanal.Achse.X) sinn = Math.signum(b.bogen());
			if (k.achse() == Kanal.Achse.X) {
				werte[k.ordinal()] = Math.min(k.grenze, (float) Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, d.y)))));
			} else if (Math.hypot(d.x, d.z) > 0.05f) {   // fast gestreckt: Richtung behalten, sonst flattert sie
				werte[k.ordinal()] = (float) Math.atan2(-d.x * sinn, d.z * sinn) / k.bogen();
			}
		}
	}

	/** Bewegt Hand oder Fuß an die Stelle: Schulter und Ellenbogen (Hüfte und Knie) stellen sich zusammen darauf ein. */
	public static void greife(float[] werte, Matrix4f sicht, Teil glied, Vector3f ziel) {
		Teil unten = unteres(glied);
		Skelett s = new Skelett(werte, sicht);
		Vector3f schulter = s.gelenk(glied);
		float laenge = s.punkt(unten, ende(unten)).distance(schulter);
		for (Kanal k : Kanal.ALLE) {   // ein ganz gestreckter Arm wüsste nicht, wohin er knicken soll
			if (k.teil == unten && k.achse() == Kanal.Achse.X && werte[k.ordinal()] < 10 && ziel.distance(schulter) < laenge * 0.97f) werte[k.ordinal()] = 10;
		}
		loese(werte, freiheiten(glied, true), w -> abstand(new Skelett(w, sicht).punkt(unten, ende(unten)), ziel, laenge));
	}

	/** Dreht das Teil um die Blickrichtung (Bogenmaß, auf dem Bildschirm im Uhrzeigersinn), ausgehend von {@code start}. */
	public static void drehe(float[] werte, float[] start, Matrix4f sicht, Teil t, float winkel) {
		Skelett s = new Skelett(start, sicht);
		Vector3f mitte = s.gelenk(t);
		Vector3f[] ziel = s.merkpunkte(t);
		for (Vector3f z : ziel) z.sub(mitte).rotateZ(winkel).add(mitte);
		float laenge = Math.max(1, ziel[0].distance(mitte));
		loese(werte, freiheiten(t, false), w -> {
			Vector3f[] ist = new Skelett(w, sicht).merkpunkte(t);
			float[] a = abstand(ist[0], ziel[0], laenge), b = abstand(ist[1], ziel[1], laenge);
			return new float[]{a[0], a[1], a[2], b[0], b[1], b[2]};
		});
	}

	/** Ein Punkt am Ende des Teils und einer daneben – zusammen legen sie seine Drehung fest. */
	private Vector3f[] merkpunkte(Teil t) {
		Matrix4f m = matrix(t, true);
		return new Vector3f[]{m.transformPosition(new Vector3f(mitteX(t), ende(t), 0)), m.transformPosition(new Vector3f(mitteX(t) + 6, ende(t), 0))};
	}

	private static float[] abstand(Vector3f ist, Vector3f soll, float laenge) {
		return new float[]{(ist.x - soll.x) / laenge, (ist.y - soll.y) / laenge, (ist.z - soll.z) / laenge};
	}

	/** Ändert die Werte schrittweise, bis der Fehler klein ist (gedämpftes Gauß-Newton-Verfahren). */
	private static void loese(float[] werte, List<Freiheit> frei, Function<float[], float[]> fehler) {
		int n = frei.size();
		float daempfung = 0.01f;
		float[] f = fehler.apply(werte);
		float gut = summe(f);
		for (int runde = 0; runde < 30 && gut > 1e-6f; runde++) {
			float[][] ableitung = new float[n][];   // je Bogenmaß, nach Gewicht skaliert
			for (int i = 0; i < n; i++) {
				int o = frei.get(i).kanal().ordinal();
				float alt = werte[o], schritt = alt + 0.5f > frei.get(i).kanal().grenze ? -0.5f : 0.5f;
				werte[o] = alt + schritt;
				float[] g = fehler.apply(werte);
				werte[o] = alt;
				for (int j = 0; j < g.length; j++) g[j] = (g[j] - f[j]) / (float) Math.toRadians(schritt) * frei.get(i).gewicht();
				ableitung[i] = g;
			}
			float[][] a = new float[n][n + 1];
			for (int i = 0; i < n; i++) {
				for (int j = 0; j < n; j++) a[i][j] = mal(ableitung[i], ableitung[j]) + (i == j ? daempfung : 0);
				a[i][n] = -mal(ableitung[i], f);
			}
			float[] weg = gleichung(a);
			float[] neu = werte.clone();
			for (int i = 0; i < n; i++) {
				Freiheit x = frei.get(i);
				float grad = Math.max(-25, Math.min(25, (float) Math.toDegrees(weg[i]) * x.gewicht()));
				neu[x.kanal().ordinal()] = Math.max(x.min(), Math.min(x.kanal().grenze, werte[x.kanal().ordinal()] + grad));
			}
			float[] g = fehler.apply(neu);
			if (summe(g) < gut) {
				System.arraycopy(neu, 0, werte, 0, werte.length);
				f = g;
				gut = summe(g);
				daempfung = Math.max(1e-4f, daempfung / 4);
			} else {
				daempfung *= 6;
				if (daempfung > 50) return;
			}
		}
	}

	private static float summe(float[] f) {
		return mal(f, f);
	}

	private static float mal(float[] a, float[] b) {
		float s = 0;
		for (int i = 0; i < a.length; i++) s += a[i] * b[i];
		return s;
	}

	/** Löst das Gleichungssystem (rechte Seite in der letzten Spalte); durch die Dämpfung ist es immer lösbar. */
	private static float[] gleichung(float[][] a) {
		int n = a.length;
		for (int i = 0; i < n; i++) {
			for (int j = i + 1; j < n; j++) {
				float k = a[j][i] / a[i][i];
				for (int s = i; s <= n; s++) a[j][s] -= k * a[i][s];
			}
		}
		float[] x = new float[n];
		for (int i = n - 1; i >= 0; i--) {
			float r = a[i][n];
			for (int j = i + 1; j < n; j++) r -= a[i][j] * x[j];
			x[i] = r / a[i][i];
		}
		return x;
	}
}
