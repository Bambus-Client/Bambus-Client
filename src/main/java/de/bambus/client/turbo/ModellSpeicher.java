package de.bambus.client.turbo;

import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Die fertig berechneten Modelle eines entfernten Mobs (Körper, Rüstung, Fell …). Solange sein Zustand gilt, ändert sich
 * nur seine Position – dann werden die Eckpunkte verschoben statt neu berechnet.
 */
public final class ModellSpeicher {
	/** Schreibt Eckpunkte direkt in den Speicher des Spiels – unabhängig davon, welche Mod ihn gerade nutzt. */
	public interface Puffer {
		/** Aufbau eines Eckpunkts – Modelle passen nur in einen Puffer mit demselben. */
		Object bambus$format();
		/** Anzahl fertiger Eckpunkte, -1 = gerade nicht möglich. */
		int bambus$anzahl();
		byte[] bambus$lies(int anzahl, byte[] ziel);
		void bambus$schreibe(byte[] daten, int anzahl, float dx, float dy, float dz);
	}

	/** Ein gezeichnetes Modell: womit, wo und das Ergebnis. */
	private static final class Stueck {
		Object modell, art, bild, format;
		int licht, ueberzug, farbe, anzahl;
		final Matrix4f lage = new Matrix4f();
		double x, y, z;
		byte[] daten = new byte[0];
	}

	private static final float GENAU = 1e-3f;

	/** Bleibt samt Speicherplatz erhalten, wenn der Mob neu ausgelesen wird – sonst entstünde viel Müll. */
	private final List<Stueck> stuecke = new ArrayList<>();
	private int belegt;
	/** Ort des Mobs von der Kamera aus. */
	private double x, y, z;

	void leeren() {
		belegt = 0;
	}

	void ort(double x, double y, double z) {
		this.x = x;
		this.y = y;
		this.z = z;
	}

	/** Zeichnet das Modell aus dem Speicher. false = noch nicht gemerkt. */
	boolean zeichne(Puffer p, Object modell, Object art, Object bild, int licht, int ueberzug, int farbe, Matrix4f lage) {
		for (int i = 0; i < belegt; i++) {
			Stueck s = stuecke.get(i);
			if (s.modell != modell || s.art != art || s.bild != bild || s.licht != licht || s.ueberzug != ueberzug || s.farbe != farbe || s.format != p.bambus$format()) continue;
			float dx = lage.m30() - s.lage.m30(), dy = lage.m31() - s.lage.m31(), dz = lage.m32() - s.lage.m32();
			if (!gleichGedreht(lage, s.lage) || Math.abs(x - s.x - dx) > GENAU || Math.abs(y - s.y - dy) > GENAU || Math.abs(z - s.z - dz) > GENAU) continue;
			if (s.anzahl > 0) p.bambus$schreibe(s.daten, s.anzahl, dx, dy, dz);
			return true;
		}
		return false;
	}

	void merke(Puffer p, int anzahl, Object modell, Object art, Object bild, int licht, int ueberzug, int farbe, Matrix4f lage) {
		if (belegt == stuecke.size()) stuecke.add(new Stueck());
		Stueck s = stuecke.get(belegt++);
		s.modell = modell;
		s.art = art;
		s.bild = bild;
		s.format = p.bambus$format();
		s.licht = licht;
		s.ueberzug = ueberzug;
		s.farbe = farbe;
		s.lage.set(lage);
		s.x = x;
		s.y = y;
		s.z = z;
		s.anzahl = anzahl;
		if (anzahl > 0) s.daten = p.bambus$lies(anzahl, s.daten);
	}

	private static boolean gleichGedreht(Matrix4f a, Matrix4f b) {
		return a.m00() == b.m00() && a.m01() == b.m01() && a.m02() == b.m02() && a.m10() == b.m10() && a.m11() == b.m11()
				&& a.m12() == b.m12() && a.m20() == b.m20() && a.m21() == b.m21() && a.m22() == b.m22();
	}
}
