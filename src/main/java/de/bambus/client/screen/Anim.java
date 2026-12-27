package de.bambus.client.screen;

import java.util.HashMap;
import java.util.Map;

public final class Anim {

	private static final Map<String, double[]> WERTE = new HashMap<>();

	public static final float OEFFNEN_MS = 150f;
	public static final float SCHLIESSEN_MS = 90f;
	public static final float WECHSEL_MS = 120f;
	public static final float HOVER = 24f;
	public static final float GLEITEN = 24f;

	private Anim() {}

	public static float zu(String schluessel, float ziel, float tempo) {
		long jetzt = System.nanoTime();
		double[] w = WERTE.get(schluessel);
		if (w == null) {
			WERTE.put(schluessel, new double[]{ziel, jetzt});
			return ziel;
		}
		double dt = Math.min(0.1, Math.max(0, (jetzt - w[1]) / 1e9));
		w[0] += (ziel - w[0]) * (1 - Math.exp(-tempo * dt));
		if (Math.abs(ziel - w[0]) < 0.001) w[0] = ziel;
		w[1] = jetzt;
		return (float) w[0];
	}

	public static float aus(float k) {
		k = Math.max(0, Math.min(1, k));
		return 1 - (1 - k) * (1 - k) * (1 - k);
	}

	public static float zurueck(float k) {
		k = Math.max(0, Math.min(1, k)) - 1;
		float s = 1.6f;
		return 1 + k * k * ((s + 1) * k + s);
	}

	public static int mische(int a, int b, float t) {
		t = Math.max(0, Math.min(1, t));
		int aa = a >>> 24, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
		int ba = b >>> 24, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
		return (Math.round(aa + (ba - aa) * t) << 24) | (Math.round(ar + (br - ar) * t) << 16)
				| (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
	}
}
