package de.bambus.client.vulkan;

import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.Shaderc;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class VkShader {

	private static final String FASSUNG = "2";
	private static final Pattern KOMMENTAR = Pattern.compile("//[^\\n]*|/\\*.*?\\*/", Pattern.DOTALL);
	private static final Pattern VERSION = Pattern.compile("(?m)^\\s*#version[^\\n]*$");
	private static final Pattern BLOCK = Pattern.compile("(?:layout\\s*\\([^)]*\\)\\s*)?\\buniform\\s+(\\w+)\\s*\\{");
	private static final Pattern SPEICHER = Pattern.compile("\\bbambus_speicher\\s+(\\w+)\\s*\\{");
	private static final Pattern ABTASTER = Pattern.compile("\\buniform\\s+(?:(?:lowp|mediump|highp)\\s+)?([iu]?sampler\\w+)\\s+(\\w+)\\s*;");
	private static final Pattern EINZELN = Pattern.compile("(?m)^(\\s*)uniform\\s+(\\w+\\s+\\w+(?:\\s*\\[[^\\]]*\\])?\\s*(?:=[^;]*)?;)");
	private static final Pattern VARIABLE = Pattern.compile(
			"(?m)^([ \\t]*)((?:(?:flat|smooth|noperspective|centroid)\\s+)*)(in|out)\\s+(?:(?:lowp|mediump|highp)\\s+)?(\\w+)\\s+(\\w+)\\s*(\\[[^\\]]*\\])?\\s*;");
	private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void)?\\s*\\)");
	private static final Pattern VERGEBEN = Pattern.compile(
			"(?m)^(\\s*#.*)$|\\b(sampler|sample|patch|buffer|shared|coherent|restrict|readonly|writeonly|subroutine|resource|precise)\\b");
	private static final Pattern SPEICHER_ORT = Pattern.compile("\\bbambus_speicher_(\\d+)\\s+(\\w+)\\s*\\{");
	private static final Pattern GELAENDE = Pattern.compile("\\buniform\\s+ChunkSection\\s*\\{[^}]*\\}\\s*;");
	private static final Pattern LICHT = Pattern.compile("(?m)^\\s*in\\s+ivec2\\s+UV2\\s*;[^\\n]*$");
	private static final Pattern NETZ = Pattern.compile("(?m)^[ \\t]*in\\s+(vec3\\s+Position|vec4\\s+Color|vec2\\s+UV0|ivec2\\s+UV2|vec3\\s+Normal)\\s*;");
	private static final Pattern MATRIZEN = Pattern.compile("\\bProjMat\\s*\\*\\s*ModelViewMat\\s*\\*\\s*(vec4\\s*\\([^()]*\\))");
	private static final Pattern NORMALE = Pattern.compile("\\bNormal\\b");
	static final String KNAPP = "bambus_knapp";
	private static final String AUSPACKEN = "in uvec4 " + KNAPP + """
			;
			#define Position (vec3(bambus_knapp.x & 65535u, bambus_knapp.x >> 16, bambus_knapp.y & 65535u) * (1.0 / 2048.0) - 8.0)
			#define Color unpackUnorm4x8(bambus_knapp.z)
			#define UV0 (vec2(bambus_knapp.w & 65535u, bambus_knapp.w >> 16) * (1.0 / 65536.0))
			#define UV2 ivec2(bambus_knapp.y >> 16 & 255u, bambus_knapp.y >> 24)
			""";
	private static final String ABSCHNITT = "bambus_abschnitt", TEIL = "bambus_teil", SICHT = "bambus_sicht";
	private static final String KOPF = "#version 450\n#define gl_VertexID gl_VertexIndex\n#define gl_InstanceID gl_InstanceIndex\n";

	enum Art { BLOCK, TEXEL, TEXTUR, SPEICHER }

	enum Stufe {
		VERTEX("v", Shaderc.shaderc_glsl_vertex_shader), FRAGMENT("f", Shaderc.shaderc_glsl_fragment_shader), RECHNEN("c", Shaderc.shaderc_glsl_compute_shader);

		private final String kurz;
		private final int art;

		Stufe(String kurz, int art) {
			this.kurz = kurz;
			this.art = art;
		}
	}

	record Bindung(String name, Art art, boolean wuerfel, boolean vergleich) {
	}

	record Eingang(String name, int ort, boolean ganz, int teil) {

		boolean jeAbschnitt() {
			return name.equals(ABSCHNITT);
		}

		boolean knapp() {
			return name.equals(KNAPP);
		}
	}

	record Feld(boolean ganz, int schief) {
	}

	record Paar(String vertex, String fragment, List<Bindung> bindungen, List<Eingang> eingaenge) {
	}

	private final Path ordner;
	private long uebersetzer, optionen;

	VkShader(Path ordner) {
		this.ordner = ordner;
		try {
			Files.createDirectories(ordner);
		} catch (IOException e) {
			VkGeraet.LOG.warn("[Bambus Vulkan] Shader-Zwischenspeicher geht nicht: {}", e.toString());
		}
	}

	static Paar bereite(String vertex, String fragment, Map<String, Feld> format) {
		return bereite(vertex, fragment, format, 1);
	}

	static Paar bereite(String vertex, String fragment, Map<String, Feld> format, float tiefe) {
		return bereite(vertex, fragment, format, tiefe, false);
	}

	private static Paar bereite(String vertex, String fragment, Map<String, Feld> format, float tiefe, boolean eng) {
		String v = KOMMENTAR.matcher(vertex).replaceAll(" "), f = KOMMENTAR.matcher(fragment).replaceAll(" ");
		Map<String, Bindung> bindungen = new LinkedHashMap<>();
		sammle(v, bindungen);
		sammle(f, bindungen);
		List<Bindung> liste = new ArrayList<>(bindungen.values());
		v = binde(v, liste);
		f = binde(f, liste);

		List<Eingang> eingaenge = new ArrayList<>();
		Map<String, String> orte = new LinkedHashMap<>();
		int[] naechster = {0};
		if (eng) ruecke(v, f, orte, naechster);
		v = VARIABLE.matcher(v).replaceAll(m -> Matcher.quoteReplacement(m.group(3).equals("in")
				? eingang(m, format, eingaenge) : verbinde(m, orte, naechster)));
		int[] farbe = {0};
		f = VARIABLE.matcher(f).replaceAll(m -> Matcher.quoteReplacement(m.group(3).equals("in")
				? verbinde(m, orte, naechster) : m.group(1) + "layout(location = " + farbe[0]++ + ") " + m.group().strip()));
		v = MAIN.matcher(v).replaceFirst("void bambus_main()")
				+ "\nvoid main() {\n\tbambus_main();\n\tgl_Position.z = (gl_Position.z * " + tiefe + " + gl_Position.w) * 0.5;\n}\n";
		return new Paar(kopf(v), kopf(f), liste, eingaenge);
	}

	static Paar bereiteGelaende(String vertex, String fragment, Map<String, Feld> format, boolean knapp) {
		String v = KOMMENTAR.matcher(vertex).replaceAll(" "), f = KOMMENTAR.matcher(fragment).replaceAll(" ");
		if (!GELAENDE.matcher(v).find()) throw new IllegalArgumentException("Shader ohne ChunkSection");
		boolean mitOrt = GELAENDE.matcher(f).replaceAll("").contains("ChunkPosition");
		String weiter = mitOrt ? "flat out ivec4 " + TEIL + ";" : "out float " + SICHT + ";";
		String setze = mitOrt ? TEIL + " = " + ABSCHNITT : SICHT + " = intBitsToFloat(" + ABSCHNITT + ".w)";
		v = MATRIZEN.matcher(v).replaceAll("ProjMat * (ModelViewMat * $1)");
		v = MAIN.matcher(jeAbschnitt(v, "in ivec4 " + ABSCHNITT + ";\n" + weiter, ABSCHNITT)).replaceFirst("void bambus_gelaende()")
				+ "\nvoid main() {\n\tbambus_gelaende();\n\t" + setze + ";\n}\n";
		v = knapp ? knapp(v) : LICHT.matcher(v).replaceFirst("$0\n#define UV2 ivec2(UV2.x & 255, UV2.y & 255)");
		f = mitOrt ? jeAbschnitt(f, "flat in ivec4 " + TEIL + ";", TEIL)
				: GELAENDE.matcher(f).replaceFirst(m -> Matcher.quoteReplacement(m.group().replaceAll("\\b(ChunkPosition|ChunkVisibility)\\b", "bambus_$1")
				+ "\nin float " + SICHT + ";\n#define ChunkVisibility " + SICHT + "\n"));
		return bereite(v, f, format, 1, true);
	}

	private static String knapp(String v) {
		Matcher m = NETZ.matcher(v);
		if (!m.find()) throw new IllegalArgumentException("Shader ohne Eckpunkte");
		String s = v.substring(0, m.start()) + AUSPACKEN + NETZ.matcher(v.substring(m.end())).replaceAll("");
		if (NORMALE.matcher(s).find()) throw new IllegalArgumentException("Shader braucht Normalen");
		return s;
	}

	static Paar bereitePaket(String vertex, String fragment, Map<String, Feld> format) {
		String v = KOMMENTAR.matcher(vertex).replaceAll(" "), f = KOMMENTAR.matcher(fragment).replaceAll(" ");
		if (!GELAENDE.matcher(v).find()) return bereite(v, f, format);
		return bereite(jeAbschnitt(v, "in ivec4 " + ABSCHNITT + ";", ABSCHNITT), f, format);
	}

	private static String jeAbschnitt(String s, String variablen, String quelle) {
		return GELAENDE.matcher(s).replaceFirst(m -> Matcher.quoteReplacement(m.group().replaceAll("\\b(ChunkPosition|ChunkVisibility)\\b", "bambus_$1")
				+ "\n" + variablen + "\n#define ChunkPosition " + quelle + ".xyz\n#define ChunkVisibility intBitsToFloat(" + quelle + ".w)\n"));
	}

	private static String kopf(String s) {
		String t = VERGEBEN.matcher(VERSION.matcher(s).replaceAll("")).replaceAll(m -> m.group(1) != null ? Matcher.quoteReplacement(m.group()) : "bambus_" + m.group(2));
		return KOPF + SPEICHER_ORT.matcher(t).replaceAll("layout(std430, set = 0, binding = $1) readonly buffer $2 {");
	}

	private static void sammle(String s, Map<String, Bindung> ziel) {
		Matcher m = BLOCK.matcher(s);
		while (m.find()) ziel.putIfAbsent(m.group(1), new Bindung(m.group(1), Art.BLOCK, false, false));
		m = SPEICHER.matcher(s);
		while (m.find()) ziel.putIfAbsent(m.group(1), new Bindung(m.group(1), Art.SPEICHER, false, false));
		m = ABTASTER.matcher(s);
		while (m.find()) {
			String typ = m.group(1);
			ziel.putIfAbsent(m.group(2), new Bindung(m.group(2), typ.endsWith("Buffer") ? Art.TEXEL : Art.TEXTUR, typ.contains("Cube"), typ.endsWith("Shadow")));
		}
	}

	private static int nummer(List<Bindung> liste, String name) {
		for (int i = 0; i < liste.size(); i++) if (liste.get(i).name.equals(name)) return i;
		throw new IllegalStateException(name);
	}

	private static String binde(String s, List<Bindung> liste) {
		s = BLOCK.matcher(s).replaceAll(m -> "layout(std140, set = 0, binding = " + nummer(liste, m.group(1)) + ") uniform " + m.group(1) + " {");
		s = SPEICHER.matcher(s).replaceAll(m -> "bambus_speicher_" + nummer(liste, m.group(1)) + " " + m.group(1) + " {");
		s = ABTASTER.matcher(s).replaceAll(m -> "layout(set = 0, binding = " + nummer(liste, m.group(2)) + ") uniform " + m.group(1) + " " + m.group(2) + ";");
		return EINZELN.matcher(s).replaceAll("$1$2");
	}

	private static String eingang(java.util.regex.MatchResult m, Map<String, Feld> format, List<Eingang> eingaenge) {
		String typ = m.group(4), name = m.group(5);
		int ort = -1;
		for (Eingang e : eingaenge) if (e.name.equals(name) && e.teil <= 0) ort = e.ort;
		boolean shaderGanz = typ.startsWith("i") || typ.startsWith("u");
		Feld feld = format.getOrDefault(name, new Feld(shaderGanz, 0));
		if (feld.schief > 0) return ausBytes(m, feld, ort, eingaenge);
		boolean ganz = feld.ganz;
		if (ort < 0) {
			ort = eingaenge.size();
			eingaenge.add(new Eingang(name, ort, ganz, -1));
		}
		String anfang = m.group(1) + "layout(location = " + ort + ") in ";
		if (ganz == shaderGanz) return anfang + typ + " " + name + ";";
		String anders = ganz ? typ.equals("float") ? "int" : "i" + typ : typ.equals("int") ? "float" : typ.substring(1);
		return anfang + anders + " " + name + "_roh;\n#define " + name + " " + typ + "(" + name + "_roh)";
	}

	private static String ausBytes(java.util.regex.MatchResult m, Feld feld, int ort, List<Eingang> eingaenge) {
		String typ = m.group(4), name = m.group(5);
		if (ort < 0) {
			ort = eingaenge.size();
			for (int i = 0; i < feld.schief; i++) eingaenge.add(new Eingang(name, ort + i, false, i));
		}
		StringBuilder vorne = new StringBuilder(), werte = new StringBuilder();
		int teile = typ.equals("float") ? 1 : typ.charAt(typ.length() - 1) - '0';
		for (int i = 0; i < teile; i++) {
			String roh = name + "_roh" + i;
			if (i > 0) werte.append(", ");
			if (i >= feld.schief) {
				werte.append(i == 3 ? "1.0" : "0.0");
				continue;
			}
			vorne.append("layout(location = ").append(ort + i).append(") in uvec4 ").append(roh).append(";\n");
			werte.append("uintBitsToFloat(").append(roh).append(".x | ").append(roh).append(".y << 8 | ").append(roh).append(".z << 16 | ").append(roh).append(".w << 24)");
		}
		return m.group(1) + vorne + "#define " + name + " " + typ + "(" + werte + ")";
	}

	private static String verbinde(java.util.regex.MatchResult m, Map<String, String> orte, int[] naechster) {
		String name = m.group(5);
		String ort = orte.get(name);
		if (ort == null) {
			ort = Integer.toString(naechster[0]);
			orte.put(name, ort);
			naechster[0] += plaetze(m.group(4), m.group(6));
		}
		return m.group(1) + "layout(location = " + ort + ") " + m.group().strip();
	}

	private static void ruecke(String v, String f, Map<String, String> orte, int[] naechster) {
		Map<String, String> da = new LinkedHashMap<>(), gebraucht = new LinkedHashMap<>();
		Matcher m = VARIABLE.matcher(v);
		while (m.find()) if (m.group(3).equals("out")) da.put(m.group(5), m.group(2) + m.group(4) + m.group(6));
		m = VARIABLE.matcher(f);
		while (m.find()) if (m.group(3).equals("in")) gebraucht.put(m.group(5), m.group(2) + m.group(4) + m.group(6));
		List<Integer> belegt = new ArrayList<>();
		for (int teile = 4; teile > 0; teile--) {
			String art = (teile == 1 ? "float" : "vec" + teile) + "null";
			for (Map.Entry<String, String> e : da.entrySet()) {
				if (!e.getValue().equals(art) || !art.equals(gebraucht.getOrDefault(e.getKey(), art))) continue;
				int ort = 0;
				while (ort < belegt.size() && belegt.get(ort) + teile > 4) ort++;
				if (ort == belegt.size()) belegt.add(0);
				orte.put(e.getKey(), ort + ", component = " + belegt.get(ort));
				belegt.set(ort, belegt.get(ort) + teile);
			}
		}
		naechster[0] = belegt.size();
	}

	private static int plaetze(String typ, String feld) {
		int n = typ.startsWith("mat") ? typ.charAt(3) - '0' : 1;
		if (feld == null) return n;
		String zahl = feld.substring(1, feld.length() - 1).strip();
		return zahl.matches("\\d+") ? n * Integer.parseInt(zahl) : n * 4;
	}

	ByteBuffer uebersetze(String quelle, Stufe stufe, String name) {
		Path datei = ordner.resolve(pruefsumme(stufe.kurz + FASSUNG + quelle) + ".spv");
		ByteBuffer fertig = lies(datei);
		if (fertig != null) return fertig;
		oeffne();
		return uebersetzeNeu(quelle, stufe, name, datei);
	}

	private synchronized void oeffne() {
		if (uebersetzer == 0) {
			uebersetzer = Shaderc.shaderc_compiler_initialize();
			optionen = Shaderc.shaderc_compile_options_initialize();
			Shaderc.shaderc_compile_options_set_target_env(optionen, Shaderc.shaderc_target_env_vulkan, Shaderc.shaderc_env_version_vulkan_1_2);
			Shaderc.shaderc_compile_options_set_optimization_level(optionen, Shaderc.shaderc_optimization_level_performance);
			Shaderc.shaderc_compile_options_set_auto_map_locations(optionen, true);
			Shaderc.shaderc_compile_options_set_suppress_warnings(optionen);
		}
	}

	private ByteBuffer uebersetzeNeu(String quelle, Stufe stufe, String name, Path datei) {
		ByteBuffer text = MemoryUtil.memUTF8(quelle, false), wer = MemoryUtil.memUTF8(name), start = MemoryUtil.memUTF8("main");
		long r = Shaderc.shaderc_compile_into_spv(uebersetzer, text, stufe.art, wer, start, optionen);
		MemoryUtil.memFree(text);
		MemoryUtil.memFree(wer);
		MemoryUtil.memFree(start);
		try {
			if (Shaderc.shaderc_result_get_compilation_status(r) != Shaderc.shaderc_compilation_status_success) {
				throw new IllegalArgumentException(Shaderc.shaderc_result_get_error_message(r));
			}
			ByteBuffer b = Shaderc.shaderc_result_get_bytes(r);
			ByteBuffer kopie = MemoryUtil.memAlloc(b.remaining());
			kopie.put(b).flip();
			schreibe(datei, kopie);
			return kopie;
		} finally {
			Shaderc.shaderc_result_release(r);
		}
	}

	private static ByteBuffer lies(Path datei) {
		try {
			if (!Files.isRegularFile(datei)) return null;
			byte[] b = Files.readAllBytes(datei);
			if (b.length < 20 || b.length % 4 != 0) return null;
			return MemoryUtil.memAlloc(b.length).put(b).flip();
		} catch (IOException e) {
			return null;
		}
	}

	private static void schreibe(Path datei, ByteBuffer daten) {
		try {
			byte[] b = new byte[daten.remaining()];
			daten.get(0, b);
			Path neu = datei.resolveSibling(datei.getFileName() + "." + Thread.currentThread().threadId() + ".neu");
			Files.write(neu, b);
			Files.move(neu, datei, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException ignoriert) {
		}
	}

	private static String pruefsumme(String s) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	void schliesse() {
		if (uebersetzer == 0) return;
		Shaderc.shaderc_compile_options_release(optionen);
		Shaderc.shaderc_compiler_release(uebersetzer);
		uebersetzer = 0;
	}
}
