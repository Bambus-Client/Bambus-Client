package de.bambus.client.turbo;

/**
 * Sucht die höchste Auflösung, mit der die Ziel-FPS erreicht werden. Misst dafür immer ein kurzes Stück:
 * Zu langsam → eine Stufe kleiner. Läuft es rund → später vorsichtig eine Stufe größer probieren.
 * Bringt eine kleinere Auflösung nichts, bremst der Prozessor – dann bleibt das Bild scharf.
 */
final class TurboRegler {

	/** Breite und Höhe der Welt in Prozent. */
	static final int[] STUFEN = {100, 90, 80, 72, 64, 56, 50};

	private static final long SEKUNDE = 1_000_000_000L;
	private static final long MESSEN = SEKUNDE * 7 / 10, MESSEN_MAX = 2 * SEKUNDE;
	private static final int MIN_BILDER = 20;
	/** So viele Bilder nach einem Wechsel zählen nicht (neue Bildspeicher, Nachzügler). */
	private static final int EINSCHWINGEN = 6;
	private static final double ZU_LANGSAM = 0.93, VIEL_LUFT = 1.3;
	/** So viel schneller muss es nach spätestens zwei Stufen sein, sonst liegt es nicht an der Auflösung. */
	private static final double MERKBAR = 1.04;
	private static final long PROBE_ANFANG = 4 * SEKUNDE, PROBE_MAX = 60 * SEKUNDE;
	private static final long SPERRE_ANFANG = 20 * SEKUNDE, SPERRE_MAX = 300 * SEKUNDE;

	private int stufe;
	private long letztes, begonnen;
	private int bilder, auslassen = EINSCHWINGEN;
	/** Letzter Schritt war ein Versuch nach oben. */
	private boolean probe;
	private long probeNach = PROBE_ANFANG, naechsteProbe;
	/** Schon die letzte Messung war zu langsam (einzelne Ruckler zählen nicht). */
	private boolean langsam;
	/** Beim Verkleinern: letzte Stufe, die merkbar etwas gebracht hat, und ihre FPS (0 = kein Abstieg). */
	private int besteStufe;
	private double besteFps;
	private long sperre = SPERRE_ANFANG, gesperrtBis;

	int prozent() {
		return STUFEN[stufe];
	}

	/** Die Auflösung hilft gerade nicht – der Prozessor ist die Bremse. */
	boolean prozessorBremst(long jetzt) {
		return jetzt < gesperrtBis;
	}

	/** Messung verwerfen, z. B. nach einem Menü, Ruckler oder im Hintergrund. */
	void pause() {
		letztes = 0;
		bilder = 0;
		auslassen = EINSCHWINGEN;
	}

	void neu() {
		pause();
		stufe = 0;
		probe = langsam = false;
		besteFps = 0;
		probeNach = PROBE_ANFANG;
		naechsteProbe = 0;
		sperre = SPERRE_ANFANG;
		gesperrtBis = 0;
	}

	/** Einmal pro Bild. ziel = gewünschte FPS, kleinste = kleinste erlaubte Auflösung in Prozent. */
	void bild(long jetzt, int ziel, int kleinste) {
		int unten = unterste(kleinste);
		if (stufe > unten) wechsle(unten);
		if (auslassen > 0) {
			auslassen--;
			letztes = begonnen = jetzt;
			bilder = 0;
			return;
		}
		if (letztes == 0 || jetzt - letztes > SEKUNDE / 2) {   // langer Hänger (Welt lädt): nicht mitzählen
			letztes = begonnen = jetzt;
			bilder = 0;
			return;
		}
		letztes = jetzt;
		bilder++;
		long dauer = jetzt - begonnen;
		if (dauer < MESSEN || bilder < MIN_BILDER && dauer < MESSEN_MAX) return;
		double fps = bilder * (double) SEKUNDE / dauer;
		begonnen = jetzt;
		bilder = 0;
		entscheide(jetzt, fps, ziel, unten);
	}

	private void entscheide(long jetzt, double fps, int ziel, int unten) {
		if (fps < ziel * ZU_LANGSAM) {
			if (probe) {   // der Versuch nach oben war zu viel: zurück und länger warten
				probe = false;
				probeNach = Math.min(PROBE_MAX, probeNach * 2);
				naechsteProbe = jetzt + probeNach;
				wechsle(Math.min(unten, stufe + 1));
				return;
			}
			if (prozessorBremst(jetzt)) return;
			if (!langsam) {
				langsam = true;
				return;
			}
			if (fps >= besteFps * MERKBAR) {
				besteStufe = stufe;
				besteFps = fps;
			} else if (stufe >= besteStufe + 2 || stufe == unten && stufe > besteStufe) {
				gesperrtBis = jetzt + sperre;
				sperre = Math.min(SPERRE_MAX, sperre * 2);
				besteFps = 0;
				wechsle(besteStufe);
				return;
			}
			naechsteProbe = jetzt + probeNach;
			// weit weg vom Ziel: gleich zwei Stufen
			if (stufe < unten) wechsle(Math.min(unten, stufe + (fps < ziel * 0.7 ? 2 : 1)));
			return;
		}
		langsam = false;
		if (probe) {   // Versuch geglückt
			probe = false;
			probeNach = PROBE_ANFANG;
			naechsteProbe = jetzt + PROBE_ANFANG;
		}
		if (besteFps > 0 && stufe > besteStufe) sperre = SPERRE_ANFANG;
		besteFps = 0;
		if (stufe > 0 && (fps > ziel * VIEL_LUFT || jetzt >= naechsteProbe)) {
			probe = true;
			wechsle(stufe - 1);
		}
	}

	private void wechsle(int neu) {
		if (neu == stufe) return;
		stufe = neu;
		auslassen = EINSCHWINGEN;
	}

	private static int unterste(int kleinste) {
		int i = 0;
		while (i + 1 < STUFEN.length && STUFEN[i + 1] >= kleinste) i++;
		return i;
	}
}
