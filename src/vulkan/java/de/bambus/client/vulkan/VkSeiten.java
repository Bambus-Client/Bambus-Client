package de.bambus.client.vulkan;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

public final class VkSeiten {

	public interface Halter {

		VkSeiten bambus$seiten();

		void bambus$seiten(VkSeiten seiten);
	}

	static final int ECKE = 32, FLAECHE = 4 * ECKE;
	private static final int MINDESTENS = 8, LUECKE = 4, SCHRAEG = 6;
	private static final float RAND = 1;
	private static final int[] REIHE = {0, 4, 3, SCHRAEG, 2, 1, 5}, PLATZ = {0, 5, 4, 2, 1, 6, 3};

	private int[] grenzen;
	private float[] ebenen;
	int von, bis;

	private VkSeiten() {
	}

	static boolean moeglich() {
		return DefaultVertexFormat.BLOCK.getVertexSize() == ECKE && DefaultVertexFormat.BLOCK.getElementAttributeNames().indexOf("Position") == 0;
	}

	public static void ordne(MeshData m, boolean sortieren) {
		MeshData.DrawState z = m.drawState();
		int n = z.vertexCount() / 4;
		if (n == 0 || z.mode() != VertexFormat.Mode.QUADS || z.format() != DefaultVertexFormat.BLOCK || !moeglich()) return;
		ByteBuffer daten = m.vertexBuffer();
		if (daten.remaining() != n * FLAECHE) return;
		VkSeiten s = new VkSeiten();
		s.messe(MemoryUtil.memAddress(daten), n * 4);
		if (sortieren && n >= MINDESTENS && m.indexBuffer() == null) s.sortiere(MemoryUtil.memAddress(daten), n);
		((Halter) (Object) m).bambus$seiten(s);
	}

	private void messe(long adresse, int ecken) {
		int a = 0, b = 0;
		for (int achse = 0; achse < 3; achse++) {
			float klein = Float.MAX_VALUE, gross = -Float.MAX_VALUE;
			for (int i = 0; i < ecken; i++) {
				float w = MemoryUtil.memGetFloat(adresse + (long) i * ECKE + achse * 4L);
				klein = Math.min(klein, w);
				gross = Math.max(gross, w);
			}
			int k = (int) Math.floor((klein + 8) * 8), g = (int) Math.ceil((gross + 8) * 8);
			if (k < 0 || g > 255) return;
			a |= k << achse * 8;
			b |= Math.max(g, 1) << achse * 8;
		}
		von = a;
		bis = b;
	}

	private void sortiere(long adresse, int n) {
		grenzen = new int[REIHE.length + 1];
		ebenen = new float[SCHRAEG];
		byte[] seite = new byte[n];
		for (int i = 0; i < SCHRAEG; i++) ebenen[i] = i % 2 == 0 ? Float.NEGATIVE_INFINITY : Float.POSITIVE_INFINITY;
		for (int i = 0; i < n; i++) {
			long q = adresse + (long) i * FLAECHE;
			int s = seite(q);
			seite[i] = (byte) s;
			grenzen[PLATZ[s] + 1]++;
			if (s == SCHRAEG) continue;
			float e = MemoryUtil.memGetFloat(q + s / 2 * 4);
			ebenen[s] = s % 2 == 0 ? Math.max(ebenen[s], e) : Math.min(ebenen[s], e);
		}
		for (int i = 1; i < grenzen.length; i++) grenzen[i] += grenzen[i - 1];

		int[] ziel = grenzen.clone();
		long kopie = MemoryUtil.nmemAllocChecked((long) n * FLAECHE);
		MemoryUtil.memCopy(adresse, kopie, (long) n * FLAECHE);
		for (int i = 0; i < n; i++) MemoryUtil.memCopy(kopie + (long) i * FLAECHE, adresse + (long) ziel[PLATZ[seite[i]]]++ * FLAECHE, FLAECHE);
		MemoryUtil.nmemFree(kopie);
	}

	private static float wert(long q, int ecke, int achse) {
		return MemoryUtil.memGetFloat(q + (long) ecke * ECKE + achse * 4L);
	}

	private static float flaeche(long q, int a, int b, int c, int u, int v) {
		float u0 = wert(q, a, u), v0 = wert(q, a, v);
		return (wert(q, b, u) - u0) * (wert(q, c, v) - v0) - (wert(q, b, v) - v0) * (wert(q, c, u) - u0);
	}

	private static int seite(long q) {
		for (int achse = 0; achse < 3; achse++) {
			float e = wert(q, 0, achse);
			if (wert(q, 1, achse) != e || wert(q, 2, achse) != e || wert(q, 3, achse) != e) continue;
			int u = (achse + 1) % 3, v = (achse + 2) % 3;
			float eins = flaeche(q, 0, 1, 2, u, v), zwei = flaeche(q, 2, 3, 0, u, v);
			if (eins >= 0 && zwei >= 0 && eins + zwei > 0) return achse * 2 + 1;
			if (eins <= 0 && zwei <= 0 && eins + zwei < 0) return achse * 2;
			return SCHRAEG;
		}
		return SCHRAEG;
	}

	int flaechen() {
		return grenzen == null ? 0 : grenzen[REIHE.length];
	}

	private boolean sichtbar(int seite, float x, float y, float z) {
		if (seite == SCHRAEG) return true;
		float k = seite < 2 ? x : seite < 4 ? y : z;
		return seite % 2 == 0 ? k < ebenen[seite] + RAND : k > ebenen[seite] - RAND;
	}

	int bereiche(float x, float y, float z, int[] ziel) {
		int n = 0;
		for (int i = 0; i < REIHE.length; i++) {
			int von = grenzen[i], bis = grenzen[i + 1];
			if (von == bis || !sichtbar(REIHE[i], x, y, z)) continue;
			if (n > 0 && von - ziel[n - 1] <= LUECKE) {
				ziel[n - 1] = bis;
			} else {
				ziel[n++] = von;
				ziel[n++] = bis;
			}
		}
		return n;
	}
}
