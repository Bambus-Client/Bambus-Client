package de.bambus.client.mods;

/**
 * Kleiner Decoder für verlustfreies WebP (VP8L, RFC 9649) – Modrinth liefert Mod-Icons in diesem Format,
 * Minecraft und Java können es nicht lesen. Verlustbehaftetes WebP (VP8) wird nicht unterstützt.
 */
public final class WebP {

	private WebP() {}

	/** Ein entschlüsseltes Bild: Pixel als ARGB, zeilenweise. */
	public record Bild(int breite, int hoehe, int[] argb) {}

	/** Entschlüsselt eine WebP-Datei – oder gibt null zurück (kein VP8L, beschädigt). */
	public static Bild lies(byte[] d) {
		try {
			if (d.length < 20 || !tag(d, 0, "RIFF") || !tag(d, 8, "WEBP")) return null;
			int pos = 12;
			while (pos + 8 <= d.length) {
				int groesse = (d[pos + 4] & 0xFF) | (d[pos + 5] & 0xFF) << 8 | (d[pos + 6] & 0xFF) << 16 | (d[pos + 7] & 0xFF) << 24;
				if (tag(d, pos, "VP8L")) return new Decoder(d, pos + 8, Math.min(d.length, pos + 8 + groesse)).bild();
				if (groesse < 0) return null;
				pos += 8 + groesse + (groesse & 1);
			}
		} catch (RuntimeException e) {
			return null;
		}
		return null;
	}

	private static boolean tag(byte[] d, int pos, String t) {
		for (int i = 0; i < 4; i++) if (d[pos + i] != t.charAt(i)) return false;
		return true;
	}

	private static final class Defekt extends RuntimeException {
		Defekt(String grund) {
			super(grund, null, false, false);
		}
	}

	/** Präfix-Code (kanonischer Huffman-Code), Bit für Bit gelesen. */
	private static final class Code {
		final int[] anzahl = new int[16];
		final int[] zeichen;
		final int einziges;

		Code(int[] laengen) {
			int n = 0, letztes = -1;
			for (int i = 0; i < laengen.length; i++) {
				if (laengen[i] > 0) {
					anzahl[laengen[i]]++;
					n++;
					letztes = i;
				}
			}
			if (n == 0) throw new Defekt("leerer Code");
			einziges = n == 1 ? letztes : -1;
			int[] start = new int[16];
			for (int l = 1; l < 16; l++) start[l] = start[l - 1] + anzahl[l - 1];
			zeichen = new int[n];
			for (int i = 0; i < laengen.length; i++) if (laengen[i] > 0) zeichen[start[laengen[i]]++] = i;
		}

		int lies(Decoder b) {
			if (einziges >= 0) return einziges;
			int code = 0, erster = 0, index = 0;
			for (int l = 1; l < 16; l++) {
				code |= b.bits(1);
				int n = anzahl[l];
				if (code - erster < n) return zeichen[index + code - erster];
				index += n;
				erster = (erster + n) << 1;
				code <<= 1;
			}
			throw new Defekt("ungültiger Code");
		}
	}

	private static final int[] LAENGEN_REIHENFOLGE = {17, 18, 0, 1, 2, 3, 4, 5, 16, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15};
	/** Entfernungen 1 … 120 als (x, y)-Versatz, siehe RFC 9649 Abschnitt 4.2.2. */
	private static final int[] ABSTAND = {
			0, 1, 1, 0, 1, 1, -1, 1, 0, 2, 2, 0, 1, 2, -1, 2, 2, 1, -2, 1, 2, 2, -2, 2, 0, 3, 3, 0, 1, 3, -1, 3, 3, 1, -3, 1,
			2, 3, -2, 3, 3, 2, -3, 2, 0, 4, 4, 0, 1, 4, -1, 4, 4, 1, -4, 1, 3, 3, -3, 3, 2, 4, -2, 4, 4, 2, -4, 2, 0, 5,
			3, 4, -3, 4, 4, 3, -4, 3, 5, 0, 1, 5, -1, 5, 5, 1, -5, 1, 2, 5, -2, 5, 5, 2, -5, 2, 4, 4, -4, 4, 3, 5, -3, 5,
			5, 3, -5, 3, 0, 6, 6, 0, 1, 6, -1, 6, 6, 1, -6, 1, 2, 6, -2, 6, 6, 2, -6, 2, 4, 5, -4, 5, 5, 4, -5, 4, 3, 6,
			-3, 6, 6, 3, -6, 3, 0, 7, 7, 0, 1, 7, -1, 7, 5, 5, -5, 5, 7, 1, -7, 1, 4, 6, -4, 6, 6, 4, -6, 4, 2, 7, -2, 7,
			7, 2, -7, 2, 3, 7, -3, 7, 7, 3, -7, 3, 5, 6, -5, 6, 6, 5, -6, 5, 8, 0, 4, 7, -4, 7, 7, 4, -7, 4, 8, 1, 8, 2,
			6, 6, -6, 6, 8, 3, 5, 7, -5, 7, 7, 5, -7, 5, 8, 4, 6, 7, -6, 7, 7, 6, -7, 6, 8, 5, 7, 7, -7, 7, 8, 6, 8, 7
	};

	private static final class Decoder {
		private final byte[] d;
		private final int ende;
		private int pos;
		private long puffer;
		private int imPuffer;

		/** Umwandlungen in Lese-Reihenfolge: {Art, Bits, Breite}, dazu die Daten. */
		private final int[][] umwArt = new int[4][];
		private final int[][] umwDaten = new int[4][];
		private int umwAnzahl;

		Decoder(byte[] d, int start, int ende) {
			this.d = d;
			this.pos = start;
			this.ende = ende;
		}

		int bits(int n) {
			if (n == 0) return 0;
			while (imPuffer < n) {
				if (pos >= ende) throw new Defekt("Datei zu kurz");
				puffer |= (long) (d[pos++] & 0xFF) << imPuffer;
				imPuffer += 8;
			}
			int v = (int) (puffer & ((1L << n) - 1));
			puffer >>>= n;
			imPuffer -= n;
			return v;
		}

		Bild bild() {
			if (bits(8) != 0x2F) throw new Defekt("keine VP8L-Signatur");
			int b = bits(14) + 1, h = bits(14) + 1;
			bits(1);   // Alpha benutzt (die Pixel sagen es ohnehin)
			if (bits(3) != 0) throw new Defekt("unbekannte Version");
			if ((long) b * h > 4_000_000) throw new Defekt("zu groß");
			return new Bild(b, h, bildDaten(b, h, true));
		}

		private int[] bildDaten(int breite, int hoehe, boolean haupt) {
			int xb = breite;
			if (haupt) {
				boolean[] gesehen = new boolean[4];
				while (bits(1) == 1) {
					int art = bits(2);
					if (gesehen[art]) throw new Defekt("Umwandlung doppelt");
					gesehen[art] = true;
					int[] info = {art, 0, xb};
					int[] daten = null;
					if (art == 0 || art == 1) {   // Vorhersage, Farbumwandlung
						info[1] = bits(3) + 2;
						daten = bildDaten(teile(xb, info[1]), teile(hoehe, info[1]), false);
					} else if (art == 3) {        // Farbpalette
						int n = bits(8) + 1;
						daten = bildDaten(n, 1, false);
						for (int i = 1; i < n; i++) daten[i] = addiere(daten[i], daten[i - 1]);
						info[1] = n <= 2 ? 3 : n <= 4 ? 2 : n <= 16 ? 1 : 0;
						xb = teile(xb, info[1]);
					}
					umwArt[umwAnzahl] = info;
					umwDaten[umwAnzahl++] = daten;
				}
			}
			int cacheBits = 0;
			if (bits(1) == 1) {
				cacheBits = bits(4);
				if (cacheBits < 1 || cacheBits > 11) throw new Defekt("Farbcache");
			}
			int metaBits = 0, metaBreite = 0;
			int[] meta = null;
			int gruppen = 1;
			if (haupt && bits(1) == 1) {
				metaBits = bits(3) + 2;
				metaBreite = teile(xb, metaBits);
				meta = bildDaten(metaBreite, teile(hoehe, metaBits), false);
				for (int i = 0; i < meta.length; i++) {
					meta[i] = (meta[i] >> 8) & 0xFFFF;
					gruppen = Math.max(gruppen, meta[i] + 1);
				}
			}
			int cacheGroesse = cacheBits > 0 ? 1 << cacheBits : 0;
			Code[][] codes = new Code[gruppen][];
			for (int g = 0; g < gruppen; g++) {
				codes[g] = new Code[]{code(256 + 24 + cacheGroesse), code(256), code(256), code(256), code(40)};
			}

			int[] px = new int[xb * hoehe];
			int[] cache = cacheBits > 0 ? new int[cacheGroesse] : null;
			int n = px.length, i = 0, eingetragen = 0;
			while (i < n) {
				int x = i % xb, y = i / xb;
				Code[] c = codes[meta == null ? 0 : meta[(y >> metaBits) * metaBreite + (x >> metaBits)]];
				int s = c[0].lies(this);
				if (s < 256) {
					int r = c[1].lies(this), bl = c[2].lies(this), a = c[3].lies(this);
					px[i++] = a << 24 | r << 16 | s << 8 | bl;
				} else if (s < 256 + 24) {
					int laenge = praefixWert(s - 256);
					int ds = c[4].lies(this);
					int abstand = praefixWert(ds);
					if (abstand > 120) {
						abstand -= 120;
					} else {
						abstand = ABSTAND[(abstand - 1) * 2] + ABSTAND[(abstand - 1) * 2 + 1] * xb;
						if (abstand < 1) abstand = 1;
					}
					if (abstand > i || i + laenge > n) throw new Defekt("Rückverweis außerhalb");
					for (int k = 0; k < laenge; k++, i++) px[i] = px[i - abstand];
				} else {
					if (cache == null) throw new Defekt("Cache fehlt");
					while (eingetragen < i) eintragen(cache, cacheBits, px[eingetragen++]);
					px[i++] = cache[s - 280];
				}
				if (cache != null) while (eingetragen < i) eintragen(cache, cacheBits, px[eingetragen++]);
			}
			if (!haupt) return px;
			for (int u = umwAnzahl - 1; u >= 0; u--) px = rueckwaerts(umwArt[u], umwDaten[u], px, hoehe);
			return px;
		}

		private static void eintragen(int[] cache, int bits, int argb) {
			cache[(0x1E35A7BD * argb) >>> (32 - bits)] = argb;
		}

		private int praefixWert(int praefix) {
			if (praefix < 4) return praefix + 1;
			int extra = (praefix - 2) >> 1;
			int versatz = (2 + (praefix & 1)) << extra;
			return versatz + bits(extra) + 1;
		}

		private Code code(int alphabet) {
			int[] laengen = new int[alphabet];
			if (bits(1) == 1) {   // einfacher Code: ein oder zwei Zeichen
				int anzahl = bits(1) + 1;
				int erstes = bits(bits(1) == 1 ? 8 : 1);
				if (erstes >= alphabet) throw new Defekt("Zeichen außerhalb");
				laengen[erstes] = 1;
				if (anzahl == 2) {
					int zweites = bits(8);
					if (zweites >= alphabet) throw new Defekt("Zeichen außerhalb");
					laengen[zweites] = 1;
				}
				return new Code(laengen);
			}
			int[] llLaengen = new int[19];
			int anzahl = bits(4) + 4;
			for (int i = 0; i < anzahl; i++) llLaengen[LAENGEN_REIHENFOLGE[i]] = bits(3);
			Code ll = new Code(llLaengen);
			int max = alphabet;
			if (bits(1) == 1) {
				int nb = 2 + 2 * bits(3);
				max = 2 + bits(nb);
				if (max > alphabet) throw new Defekt("zu viele Zeichen");
			}
			int vorige = 8;
			for (int z = 0; z < alphabet; ) {
				if (max-- == 0) break;
				int l = ll.lies(this);
				if (l < 16) {
					laengen[z++] = l;
					if (l != 0) vorige = l;
				} else {
					int wdh = l == 16 ? 3 + bits(2) : l == 17 ? 3 + bits(3) : 11 + bits(7);
					if (z + wdh > alphabet) throw new Defekt("Wiederholung zu lang");
					int wert = l == 16 ? vorige : 0;
					for (int k = 0; k < wdh; k++) laengen[z++] = wert;
				}
			}
			return new Code(laengen);
		}

		private static int[] rueckwaerts(int[] info, int[] daten, int[] px, int hoehe) {
			int art = info[0], bits = info[1], breite = info[2];
			switch (art) {
				case 0 -> vorhersage(px, breite, hoehe, bits, daten);
				case 1 -> {
					int kb = teile(breite, bits);
					for (int y = 0; y < hoehe; y++) {
						for (int x = 0; x < breite; x++) {
							int e = daten[(y >> bits) * kb + (x >> bits)];
							int argb = px[y * breite + x];
							int gruen = (byte) (argb >> 8);
							int rot = (argb >> 16) & 0xFF, blau = argb & 0xFF;
							rot = (rot + (((byte) e * gruen) >> 5)) & 0xFF;
							blau += ((byte) (e >> 8)) * gruen >> 5;
							blau += ((byte) (e >> 16)) * (byte) rot >> 5;
							px[y * breite + x] = (argb & 0xFF00FF00) | rot << 16 | (blau & 0xFF);
						}
					}
				}
				case 2 -> {
					for (int i = 0; i < px.length; i++) {
						int argb = px[i], g = (argb >> 8) & 0xFF;
						px[i] = (argb & 0xFF00FF00) | ((((argb >> 16) & 0xFF) + g) & 0xFF) << 16 | (((argb & 0xFF) + g) & 0xFF);
					}
				}
				case 3 -> {
					int gepackt = teile(breite, bits);
					int[] aus = new int[breite * hoehe];
					int bpp = 8 >> bits, maske = (1 << bpp) - 1;
					for (int y = 0; y < hoehe; y++) {
						for (int x = 0; x < breite; x++) {
							int g = (px[y * gepackt + (x >> bits)] >> 8) & 0xFF;
							int idx = bits == 0 ? g : (g >> ((x & ((1 << bits) - 1)) * bpp)) & maske;
							aus[y * breite + x] = idx < daten.length ? daten[idx] : 0;
						}
					}
					return aus;
				}
				default -> throw new Defekt("Umwandlung");
			}
			return px;
		}

		private static void vorhersage(int[] px, int b, int h, int bits, int[] modi) {
			int kb = teile(b, bits);
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < b; x++) {
					int i = y * b + x;
					int p;
					if (y == 0) p = x == 0 ? 0xFF000000 : px[i - 1];
					else if (x == 0) p = px[i - b];
					else {
						int L = px[i - 1], T = px[i - b], TL = px[i - b - 1], TR = px[i - b + 1];
						p = switch ((modi[(y >> bits) * kb + (x >> bits)] >> 8) & 0xF) {
							case 0 -> 0xFF000000;
							case 1 -> L;
							case 2 -> T;
							case 3 -> TR;
							case 4 -> TL;
							case 5 -> mittel(mittel(L, TR), T);
							case 6 -> mittel(L, TL);
							case 7 -> mittel(L, T);
							case 8 -> mittel(TL, T);
							case 9 -> mittel(T, TR);
							case 10 -> mittel(mittel(L, TL), mittel(T, TR));
							case 11 -> waehle(L, T, TL);
							case 12 -> klemmeVoll(L, T, TL);
							case 13 -> klemmeHalb(mittel(L, T), TL);
							default -> 0xFF000000;
						};
					}
					px[i] = addiere(px[i], p);
				}
			}
		}

		private static int kanal(int c, int s) {
			return (c >>> s) & 0xFF;
		}

		private static int mittel(int a, int b) {
			return (((a ^ b) & 0xFEFEFEFE) >>> 1) + (a & b);
		}

		private static int waehle(int L, int T, int TL) {
			int pL = 0, pT = 0;
			for (int s = 0; s < 32; s += 8) {
				int p = kanal(L, s) + kanal(T, s) - kanal(TL, s);
				pL += Math.abs(p - kanal(L, s));
				pT += Math.abs(p - kanal(T, s));
			}
			return pL < pT ? L : T;
		}

		private static int klemmeVoll(int a, int b, int c) {
			int r = 0;
			for (int s = 0; s < 32; s += 8) r |= klemme(kanal(a, s) + kanal(b, s) - kanal(c, s)) << s;
			return r;
		}

		private static int klemmeHalb(int a, int b) {
			int r = 0;
			for (int s = 0; s < 32; s += 8) r |= klemme(kanal(a, s) + (kanal(a, s) - kanal(b, s)) / 2) << s;
			return r;
		}

		private static int klemme(int v) {
			return v < 0 ? 0 : Math.min(v, 255);
		}
	}

	private static int addiere(int a, int b) {
		return (((a & 0xFF00FF00) + (b & 0xFF00FF00)) & 0xFF00FF00) | (((a & 0x00FF00FF) + (b & 0x00FF00FF)) & 0x00FF00FF);
	}

	private static int teile(int n, int bits) {
		return (n + (1 << bits) - 1) >> bits;
	}
}
