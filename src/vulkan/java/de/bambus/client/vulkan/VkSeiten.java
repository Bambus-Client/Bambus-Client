package de.bambus.client.vulkan;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.Arrays;

public final class VkSeiten {

	public interface Halter {

		VkSeiten bambus$seiten();

		void bambus$seiten(VkSeiten seiten);
	}

	static final int ECKE = 32, FLAECHE = 4 * ECKE, KNAPP = 16;
	private static final int MINDESTENS = 8, VOLL = 48, KLEIN = 64, SCHRAEG = 6, SEITEN = 7, ECKEN = 8, TEIL = 4;
	private static final float RAND = 1;
	private static final int[] REIHE = {0, 4, 3, SCHRAEG, 2, 1, 5}, PLATZ = {0, 5, 4, 2, 1, 6, 3};

	private int[] teile = new int[TEIL];
	private int anzahl;
	private boolean ueberall = true;
	boolean knapp;

	private VkSeiten() {
	}

	static boolean moeglich() {
		return DefaultVertexFormat.BLOCK.getVertexSize() == ECKE && DefaultVertexFormat.BLOCK.getElementAttributeNames().indexOf("Position") == 0;
	}

	public static void ordne(MeshData m, boolean sortieren, boolean knapp) {
		MeshData.DrawState z = m.drawState();
		int n = z.vertexCount() / 4;
		if (n == 0 || z.mode() != VertexFormat.Mode.QUADS || z.format() != DefaultVertexFormat.BLOCK || !moeglich()) return;
		ByteBuffer daten = m.vertexBuffer();
		if (daten.remaining() != n * FLAECHE) return;
		VkSeiten s = new VkSeiten();
		long adresse = MemoryUtil.memAddress(daten);
		if (sortieren && n >= MINDESTENS && m.indexBuffer() == null) s.sortiere(adresse, n);
		else s.dazu(adresse, SCHRAEG, 0, n);
		if (knapp && s.ueberall) s.packe(MemoryUtil.memAddress(daten), n * 4);
		((Halter) (Object) m).bambus$seiten(s);
	}

	int ecke() {
		return knapp ? KNAPP : ECKE;
	}

	public ByteBuffer daten(ByteBuffer alle) {
		return knapp ? alle.slice(alle.position(), alle.remaining() / ECKE * KNAPP).order(alle.order()) : alle;
	}

	private static int ort(long a) {
		return Math.min(Math.round((MemoryUtil.memGetFloat(a) + 8) * 2048), 0xffff);
	}

	private static int bild(long a) {
		return Math.clamp(Math.round(MemoryUtil.memGetFloat(a) * 65536), 0, 0xffff);
	}

	private void packe(long adresse, int ecken) {
		knapp = true;
		for (int i = 0; i < ecken; i++) {
			long von = adresse + (long) i * ECKE, nach = adresse + (long) i * KNAPP;
			int a = ort(von) | ort(von + 4) << 16, licht = MemoryUtil.memGetByte(von + 24) & 255 | (MemoryUtil.memGetByte(von + 26) & 255) << 8;
			int b = ort(von + 8) | licht << 16, farbe = MemoryUtil.memGetInt(von + 12), c = bild(von + 16) | bild(von + 20) << 16;
			MemoryUtil.memPutInt(nach, a);
			MemoryUtil.memPutInt(nach + 4, b);
			MemoryUtil.memPutInt(nach + 8, farbe);
			MemoryUtil.memPutInt(nach + 12, c);
		}
	}

	private void dazu(long adresse, int seite, int ab, int ende) {
		if (anzahl * TEIL == teile.length) teile = Arrays.copyOf(teile, teile.length * 2);
		int t = anzahl++ * TEIL, von = 0, bis = 0;
		boolean passt = true;
		for (int achse = 0; achse < 3; achse++) {
			float klein = Float.MAX_VALUE, gross = -Float.MAX_VALUE;
			for (long i = adresse + (long) ab * FLAECHE + achse * 4L, z = adresse + (long) ende * FLAECHE; i < z; i += ECKE) {
				float w = MemoryUtil.memGetFloat(i);
				klein = Math.min(klein, w);
				gross = Math.max(gross, w);
			}
			int k = (int) Math.floor((klein + 8) * 8), g = Math.max(1, (int) Math.ceil((gross + 8) * 8));
			passt &= k >= 0 && g <= 255;
			von |= k << achse * 8;
			bis |= g << achse * 8;
		}
		ueberall &= passt;
		teile[t] = ende;
		teile[t + 1] = seite;
		teile[t + 2] = passt ? von : 0;
		teile[t + 3] = passt ? bis : 0;
	}

	private void sortiere(long adresse, int n) {
		int[] grenzen = new int[SEITEN * ECKEN + 1];
		byte[] fach = new byte[n];
		for (int i = 0; i < n; i++) {
			long q = adresse + (long) i * FLAECHE;
			int f = PLATZ[seite(q)] * ECKEN + (haelfte(q, 0) | haelfte(q, 1) << 1 | haelfte(q, 2) << 2);
			fach[i] = (byte) f;
			grenzen[f + 1]++;
		}
		for (int i = 1; i < grenzen.length; i++) grenzen[i] += grenzen[i - 1];

		int[] ziel = grenzen.clone();
		long kopie = MemoryUtil.nmemAllocChecked((long) n * FLAECHE);
		MemoryUtil.memCopy(adresse, kopie, (long) n * FLAECHE);
		for (int i = 0; i < n; i++) MemoryUtil.memCopy(kopie + (long) i * FLAECHE, adresse + (long) ziel[fach[i]]++ * FLAECHE, FLAECHE);
		MemoryUtil.nmemFree(kopie);

		for (int s = 0; s < SEITEN; s++) {
			int ab = grenzen[s * ECKEN], ende = grenzen[(s + 1) * ECKEN];
			for (int e = 1; e <= ECKEN && ab < ende; e++) {
				int bis = grenzen[s * ECKEN + e];
				if (bis == ab || bis < ende && (bis - ab < VOLL || ende - bis < VOLL / 2)) continue;
				dazu(adresse, REIHE[s], ab, bis);
				ab = bis;
			}
		}
	}

	private static int haelfte(long q, int achse) {
		return wert(q, 0, achse) + wert(q, 2, achse) < 16 ? 0 : 1;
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
		return teile[(anzahl - 1) * TEIL];
	}

	private boolean sichtbar(int t, float x, float y, float z) {
		int seite = teile[t + 1];
		if (seite == SCHRAEG || teile[t + 3] == 0) return true;
		int achse = seite / 2;
		float k = achse == 0 ? x : achse == 1 ? y : z;
		return seite % 2 == 0 ? k < kante(teile[t + 3], achse) + RAND : k > kante(teile[t + 2], achse) - RAND;
	}

	private static float kante(int kasten, int achse) {
		return (kasten >> achse * 8 & 255) * 0.125f - 8;
	}

	void sammle(float x, float y, float z, boolean alleSeiten, Ziel ziel) {
		int ab = 0, von = 0, bis = 0, anfang = -1, ende = 0;
		for (int i = 0; i < anzahl; i++) {
			int t = i * TEIL, naechste = teile[t];
			if (alleSeiten || sichtbar(t, x, y, z)) {
				if (anfang >= 0 && ende == ab && naechste - anfang <= KLEIN) {
					boolean frei = bis == 0 || teile[t + 3] == 0;
					von = frei ? 0 : kleinste(von, teile[t + 2]);
					bis = frei ? 0 : groesste(bis, teile[t + 3]);
				} else {
					if (anfang >= 0) ziel.nimm(anfang, ende, von, bis);
					anfang = ab;
					von = teile[t + 2];
					bis = teile[t + 3];
				}
				ende = naechste;
			}
			ab = naechste;
		}
		if (anfang >= 0) ziel.nimm(anfang, ende, von, bis);
	}

	interface Ziel {

		void nimm(int ab, int ende, int von, int bis);
	}

	int von() {
		return teile[2];
	}

	int bis() {
		return teile[3];
	}

	private static int kleinste(int a, int b) {
		return Math.min(a & 255, b & 255) | Math.min(a >> 8 & 255, b >> 8 & 255) << 8 | Math.min(a >> 16 & 255, b >> 16 & 255) << 16;
	}

	private static int groesste(int a, int b) {
		return Math.max(a & 255, b & 255) | Math.max(a >> 8 & 255, b >> 8 & 255) << 8 | Math.max(a >> 16 & 255, b >> 16 & 255) << 16;
	}
}
