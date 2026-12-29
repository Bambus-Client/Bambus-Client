package de.bambus.client.vulkan.paket;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Umbau {

	public enum Ecken { GELAENDE, DING, WOLKEN, BILD }

	public record Wert(String typ, int feld, int ort) {
	}

	public record Ergebnis(String vertex, String fragment, Map<String, Wert> werte, int groesse, int ziele, int[] ausgaben) {
	}

	private record Stueck(String kopf, String rumpf) {

		boolean ist(String wort) {
			return (" " + kopf.replaceAll("layout\\s*\\([^)]*\\)", " ").replaceAll("\\s+", " ") + " ").contains(" " + wort + " ");
		}
	}

	public static final String WERTE = "BambusWerte", ECKEN = "BambusEcken";
	private static final Pattern KOPF = Pattern.compile("^\\s*((?:(?:(?:flat|smooth|noperspective|centroid|invariant|varying|attribute|uniform|in|out|const|"
			+ "highp|mediump|lowp|readonly|writeonly|coherent|restrict|volatile)\\s+)|layout\\s*\\([^)]*\\)\\s*)*)(.*)$", Pattern.DOTALL);
	private static final Pattern ORT = Pattern.compile("location\\s*=\\s*(\\d+)");
	private static final Pattern NAME = Pattern.compile("^\\s*(\\w+)\\s*((?:\\[[^\\]]*\\]\\s*)*)(?:=.*)?$", Pattern.DOTALL);
	private static final Pattern WORT = Pattern.compile("(?<![\\w.])[A-Za-z_]\\w*\\b|\\bgl_\\w+");
	private static final Pattern FRAGDATA = Pattern.compile("\\bgl_FragData\\s*\\[\\s*(\\d+)\\s*\\]");
	private static final Pattern FORMAT = Pattern.compile("^\\s*const\\s+int\\s+\\w+Format\\s*=.*", Pattern.DOTALL);
	private static final Pattern ZIELE = Pattern.compile("(DRAWBUFFERS|RENDERTARGETS)\\s*:\\s*([0-9A-Fa-f, ]+)");
	private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void)?\\s*\\)");

	private static final Map<String, String> ALT = Map.ofEntries(Map.entry("texture2D", "texture"), Map.entry("texture2DLod", "textureLod"),
			Map.entry("texture2DLodEXT", "textureLod"), Map.entry("texture2DLodARB", "textureLod"), Map.entry("texture2DGrad", "textureGrad"),
			Map.entry("texture2DGradARB", "textureGrad"), Map.entry("texture2DGradEXT", "textureGrad"), Map.entry("texture2DProj", "textureProj"),
			Map.entry("texture3D", "texture"), Map.entry("texture3DLod", "textureLod"), Map.entry("textureCube", "texture"), Map.entry("textureCubeLod", "textureLod"),
			Map.entry("texelFetch2D", "texelFetch"), Map.entry("texelFetch3D", "texelFetch"), Map.entry("shadow2D", "bambus_shadow2D"),
			Map.entry("shadow2DLod", "bambus_shadow2DLod"), Map.entry("shadow2DProj", "bambus_shadow2DProj"), Map.entry("shadow2DEXT", "bambus_shadow2D"),
			Map.entry("gl_FragColor", "bambus_ziel0"));

	private static final String WOLKE = """
			layout(std140) uniform CloudInfo { vec4 CloudColor; vec3 CloudOffset; vec3 CellSize; };
			uniform isamplerBuffer CloudFaces;
			int bambus_platz = gl_VertexIndex / 4 * 3, bambus_art = texelFetch(CloudFaces, bambus_platz + 2).r, bambus_seite = bambus_art & 7;
			int bambus_eck = (bambus_art & 16) != 0 ? 3 - (gl_VertexIndex & 3) : gl_VertexIndex & 3;
			vec3 bambus_wolke() {
				float hoch = bambus_eck == 1 || bambus_eck == 2 ? 1.0 : 0.0, quer = bambus_eck >= 2 ? 1.0 : 0.0, wand = float(bambus_seite & 1);
				if (bambus_seite == 0 || bambus_seite == 3 || bambus_seite == 4) quer = 1.0 - quer;
				vec3 ecke = bambus_seite < 2 ? vec3(quer, wand, hoch) : bambus_seite < 4 ? vec3(quer, hoch, wand) : vec3(wand, hoch, quer);
				vec2 feld = vec2(texelFetch(CloudFaces, bambus_platz).r << 1 | bambus_art >> 7 & 1, texelFetch(CloudFaces, bambus_platz + 1).r << 1 | bambus_art >> 6 & 1);
				return (ecke + vec3(feld.x, 0.0, feld.y)) * CellSize + CloudOffset;
			}
			vec3 bambus_wolkenseite() {
				float s = float(bambus_seite & 1) * 2.0 - 1.0;
				return bambus_seite < 2 ? vec3(0.0, s, 0.0) : bambus_seite < 4 ? vec3(0.0, 0.0, s) : vec3(s, 0.0, 0.0);
			}
			vec4 bambus_wolkenfarbe() {
				float hell = (bambus_art & 32) != 0 || bambus_seite == 1 ? 1.0 : bambus_seite == 0 ? 0.7 : bambus_seite < 4 ? 0.8 : 0.9;
				return vec4(CloudColor.rgb * hell, CloudColor.a);
			}
			""";

	private final Ecken ecken;
	private final boolean hand;
	private final Map<String, String[]> uniformen = new TreeMap<>();
	private final Map<String, String> abtaster = new LinkedHashMap<>();

	private Umbau(Ecken ecken, boolean hand) {
		this.ecken = ecken;
		this.hand = hand;
	}

	public static int[] ziele(Paket.Quelle q) {
		int[] aus = null;
		for (String k : q.kommentare()) {
			Matcher m = ZIELE.matcher(k);
			while (m.find()) {
				String s = m.group(2).strip();
				if (s.isEmpty()) continue;
				if (m.group(1).startsWith("R")) {
					aus = java.util.Arrays.stream(s.split("[,\\s]+")).filter(x -> x.matches("\\d+")).mapToInt(Integer::parseInt).toArray();
				} else {
					aus = s.split("[^0-9A-Fa-f]")[0].chars().map(c -> Character.digit(c, 16)).toArray();
				}
			}
		}
		return aus;
	}

	public static Ergebnis baue(Paket.Quelle vertex, Paket.Quelle fragment, Ecken ecken, boolean hand, String alphaTest, java.util.Set<String> felder) {
		return new Umbau(ecken, hand).baue(vertex, fragment, alphaTest, felder);
	}

	private Ergebnis baue(Paket.Quelle vertex, Paket.Quelle fragment, String alphaTest, java.util.Set<String> felder) {
		Map<String, String> eingaben = new LinkedHashMap<>(), hinaus = new LinkedHashMap<>(), hinein = new LinkedHashMap<>();
		TreeMap<Integer, String[]> ausgaben = new TreeMap<>();
		String v = stufe(vertex.code(), true, eingaben, hinaus, null), f = stufe(fragment.code(), false, hinein, null, ausgaben);

		f = f.replaceAll("\\bbambus_Color\\b", "bambus_FrontColor");
		for (String[] alt : new String[][]{{"bambus_FogFragCoord", "float", ""}, {"bambus_FrontColor", "vec4", ""}, {"bambus_BackColor", "vec4", ""}, {"bambus_TexCoord", "vec4", "[8]"}}) {
			String art = " @ " + alt[1] + " " + alt[0] + alt[2];
			if (hat(v, alt[0])) hinaus.put(alt[0], art);
			if (hat(f, alt[0])) hinein.put(alt[0], art);
		}
		boolean ueberzug = uniformen.remove("entityColor") != null, mitUeberzug = ueberzug && ecken == Ecken.DING && felder.contains("UV1");
		int n = 0;
		Matcher m = FRAGDATA.matcher(f);
		while (m.find()) n = Math.max(n, Integer.parseInt(m.group(1)) + 1);
		if (f.contains("bambus_ziel0")) n = Math.max(n, 1);
		f = FRAGDATA.matcher(f).replaceAll("bambus_ziel$1");
		StringBuilder ziele = new StringBuilder();
		if (n > 0) {
			for (int i = 0; i < n; i++) ziele.append("out vec4 bambus_ziel").append(i).append(";\n");
		} else {
			n = ausgaben.isEmpty() ? 0 : ausgaben.lastKey() + 1;
			for (int i = 0; i < n; i++) {
				String[] a = ausgaben.get(i);
				ziele.append("out ").append(a == null ? "vec4 bambus_leer" + i : a[0] + " " + a[1]).append(";\n");
			}
		}
		String erstes = f.contains("bambus_ziel0") ? "bambus_ziel0" : ausgaben.containsKey(0) && ausgaben.get(0)[0].equals("vec4") ? ausgaben.get(0)[1] : null;

		StringBuilder uebergabe = new StringBuilder(), ankunft = new StringBuilder(), leer = new StringBuilder();
		hinein.forEach((name, art) -> {
			ankunft.append(art.replace(" @", " in")).append(";\n");
			if (hinaus.containsKey(name)) return;
			uebergabe.append(art.replace(" @", " out")).append(";\n");
			if (!art.contains("[")) leer.append('\t').append(name).append(" = ").append(art.strip().split("@\\s*")[1].split("\\s+")[0]).append("(0);\n");
		});
		hinaus.forEach((name, art) -> uebergabe.append((hinein.containsKey(name) ? gleich(art, hinein.get(name)) : art).replace(" @", " out")).append(";\n"));
		if (ueberzug) {
			uebergabe.append("flat out vec4 bambus_ueberzug;\n");
			ankunft.append("flat in vec4 bambus_ueberzug;\n#define entityColor bambus_ueberzug\n");
			leer.append("\tbambus_ueberzug = ").append(mitUeberzug
					? "UV1.y < 8 ? vec4(1.0, 0.0, 0.0, 0.302) : vec4(1.0, 1.0, 1.0, float(UV1.x) * 0.05)" : "vec4(0.0)").append(";\n");
		}

		String vv = vorneV(v, eingaben, felder, mitUeberzug), vf = vorneF(f);
		String alles = v + f + vv + vf;
		abtaster.keySet().removeIf(name -> !hat(alles, name));
		uniformen.keySet().removeIf(name -> !hat(alles, name));
		Map<String, Wert> werte = new LinkedHashMap<>();
		StringBuilder block = new StringBuilder();
		int groesse = lege(werte, block);
		StringBuilder textur = new StringBuilder();
		abtaster.forEach((name, typ) -> textur.append("uniform ").append(typ).append(' ').append(name).append(";\n"));

		String kopf = "#version 450\n" + block + textur;
		v = kopf + "invariant gl_Position;\n" + vv + uebergabe + (ueberzug ? "#define entityColor bambus_ueberzug\n" : "") + MAIN.matcher(v).replaceAll("void bambus_paket()") + "\nvoid main() {\n" + leer + "\tbambus_paket();\n}\n";
		String probe = alphaTest == null || erstes == null ? "" : "\tif (!(" + erstes + ".a " + alphaTest + ")) discard;\n";
		f = kopf + vf + ankunft + ziele + MAIN.matcher(f).replaceAll("void bambus_paket()") + "\nvoid main() {\n\tbambus_paket();\n" + probe + "}\n";
		return new Ergebnis(v, f, werte, groesse, n, null);
	}

	private static String gleich(String hinaus, String hinein) {
		for (String art : new String[]{"flat", "noperspective"}) {
			boolean a = hinaus.contains(art + " "), b = hinein.contains(art + " ");
			if (a && !b) return hinaus.replace(art + " ", "");
			if (b && !a) return art + " " + hinaus;
		}
		return hinaus;
	}

	private static List<Stueck> zerlege(String code) {
		List<Stueck> aus = new ArrayList<>();
		int tiefe = 0, von = 0;
		boolean funktion = false;
		for (int i = 0; i < code.length(); i++) {
			char c = code.charAt(i);
			if (c == '{' && tiefe == 0) {
				String vorne = code.substring(von, i).strip();
				funktion = vorne.endsWith(")") && !vorne.contains("=");
			}
			if (c == '{' || c == '(' || c == '[') tiefe++;
			if (c == '}' || c == ')' || c == ']') tiefe--;
			if (tiefe == 0 && (c == ';' || c == '}' && funktion)) {
				Matcher m = KOPF.matcher(code.substring(von, i + (c == ';' ? 0 : 1)));
				if (m.matches()) aus.add(new Stueck(m.group(1), m.group(2)));
				von = i + 1;
				funktion = false;
			}
		}
		return aus;
	}

	private String stufe(String code, boolean vertex, Map<String, String> rein, Map<String, String> raus, TreeMap<Integer, String[]> ausgaben) {
		StringBuilder rest = new StringBuilder();
		for (Stueck s : zerlege(neu(code))) {
			if (s.rumpf.isBlank() && s.kopf.isBlank()) continue;
			boolean uniform = s.ist("uniform"), hinein = s.ist("attribute") || s.ist("in") || !vertex && s.ist("varying"),
					hinaus = s.ist("out") || vertex && s.ist("varying");
			if (!uniform && !hinein && !hinaus) {
				String ganz = s.kopf + s.rumpf;
				if (FORMAT.matcher(ganz).matches() || s.rumpf.startsWith("precision ")) continue;
				if (s.ist("invariant") || s.kopf.isBlank() && s.rumpf.matches("invariant\\s.*")) continue;
				boolean funktion = s.rumpf.endsWith("}") && s.rumpf.substring(0, s.rumpf.indexOf('{')).stripTrailing().endsWith(")");
				rest.append(ganz).append(funktion ? "\n" : ";\n");
				continue;
			}
			if (s.rumpf.contains("{")) throw new IllegalArgumentException("Blöcke werden nicht unterstützt: " + s.rumpf.split("\\{")[0].strip());
			String rumpf = s.rumpf.replaceFirst("^(?:(?:highp|mediump|lowp)\\s+)", "").strip();
			Matcher t = Pattern.compile("^(\\w+)\\s*((?:\\[[^\\]]*\\])?)\\s*(.*)$", Pattern.DOTALL).matcher(rumpf);
			if (!t.matches()) throw new IllegalArgumentException("Unlesbar: " + rumpf);
			String typ = t.group(1);
			for (String teil : teile(t.group(3))) {
				Matcher m = NAME.matcher(teil);
				if (!m.matches()) throw new IllegalArgumentException("Unlesbar: " + rumpf);
				String name = m.group(1), feld = t.group(2) + m.group(2).strip();
				if (uniform) uniform(typ, name, feld);
				else if (vertex && hinein) rein.put(name, typ);
				else if (!vertex && hinaus) ausgabe(ausgaben, s.kopf, typ, name);
				else (hinein ? rein : raus).put(name, (s.ist("flat") || typ.startsWith("i") || typ.startsWith("u") ? "flat " : s.ist("noperspective") ? "noperspective " : "")
							+ " @ " + typ + " " + name + feld);
			}
		}
		return rest.toString();
	}

	private static void ausgabe(TreeMap<Integer, String[]> ausgaben, String kopf, String typ, String name) {
		Matcher o = ORT.matcher(kopf);
		int ort = o.find() ? Integer.parseInt(o.group(1)) : ausgaben.isEmpty() ? 0 : ausgaben.lastKey() + 1;
		ausgaben.put(ort, new String[]{typ, name});
	}

	private static List<String> teile(String s) {
		List<String> aus = new ArrayList<>();
		int tiefe = 0, von = 0;
		for (int i = 0; i <= s.length(); i++) {
			char c = i < s.length() ? s.charAt(i) : ',';
			if (c == '(' || c == '[' || c == '{') tiefe++;
			if (c == ')' || c == ']' || c == '}') tiefe--;
			if (tiefe == 0 && c == ',') {
				aus.add(s.substring(von, i));
				von = i + 1;
			}
		}
		return aus;
	}

	private void uniform(String typ, String name, String feld) {
		if (typ.matches("[iu]?(sampler|image)\\w+")) {
			abtaster.merge(name, typ, (alt, neu) -> alt.endsWith("Shadow") ? alt : neu);
			return;
		}
		uniformen.put(name, new String[]{typ, feld});
	}

	private static String neu(String code) {
		return WORT.matcher(code).replaceAll(m -> {
			String w = m.group();
			String neu = ALT.get(w);
			if (neu != null) return neu;
			if (w.startsWith("gl_") && ALTE.contains(w)) return "bambus_" + w.substring(3);
			if (!w.equals("texture")) return w;
			int i = m.end();
			while (i < code.length() && Character.isWhitespace(code.charAt(i))) i++;
			return i < code.length() && code.charAt(i) == '(' ? w : "bambus_texture";
		});
	}

	private static final java.util.Set<String> ALTE = java.util.Set.of("gl_Vertex", "gl_Normal", "gl_Color", "gl_MultiTexCoord0", "gl_MultiTexCoord1", "gl_MultiTexCoord2",
			"gl_MultiTexCoord3", "gl_MultiTexCoord4", "gl_MultiTexCoord5", "gl_MultiTexCoord6", "gl_MultiTexCoord7", "gl_ModelViewMatrix", "gl_ProjectionMatrix",
			"gl_ModelViewProjectionMatrix", "gl_ModelViewMatrixInverse", "gl_ProjectionMatrixInverse", "gl_NormalMatrix", "gl_TextureMatrix", "gl_Fog", "gl_FogFragCoord", "gl_FrontColor", "gl_BackColor", "gl_TexCoord");

	private static boolean hat(String s, String wort) {
		return Pattern.compile("\\b" + wort + "\\b").matcher(s).find();
	}

	private void matrizen(String s, StringBuilder aus) {
		boolean mvp = hat(s, "bambus_ModelViewProjectionMatrix") || hat(s, "ftransform") || hat(s, "modelViewProjectionMatrix");
		boolean mvi = hat(s, "bambus_ModelViewMatrixInverse") || hat(s, "modelViewMatrixInverse"), pi = hat(s, "bambus_ProjectionMatrixInverse") || hat(s, "projectionMatrixInverse");
		boolean nm = hat(s, "bambus_NormalMatrix") || hat(s, "normalMatrix"), tm = hat(s, "bambus_TextureMatrix");
		boolean mv = mvp || mvi || nm || hat(s, "bambus_ModelViewMatrix") || hat(s, "modelViewMatrix"), p = mvp || pi || hat(s, "bambus_ProjectionMatrix") || hat(s, "projectionMatrix");
		if (ecken == Ecken.BILD) {
			aus.append("const mat4 bambus_ModelViewMatrix = mat4(1.0);\n"
					+ "const mat4 bambus_ProjectionMatrix = mat4(2.0, 0.0, 0.0, 0.0, 0.0, 2.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, -1.0, -1.0, 0.0, 1.0);\n");
		} else {
			if (p && hand) aus.append("layout(std140) uniform Projection { mat4 bambus_Handsicht; };\n"
					+ "mat4 bambus_ProjectionMatrix = mat4(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 0.125, 0.0, 0.0, 0.0, 0.0, 1.0) * bambus_Handsicht;\n");
			else if (p) aus.append("layout(std140) uniform Projection { mat4 bambus_ProjectionMatrix; };\n");
			if (mv || tm || hat(s, "bambus_Vertex") || hat(s, "bambus_Color") || hat(s, "vaPosition")) aus.append(ecken == Ecken.GELAENDE
					? "" : "layout(std140) uniform DynamicTransforms { mat4 bambus_ModelViewMatrix; vec4 ColorModulator; vec3 ModelOffset; mat4 TextureMat; };\n");
		}
		if (mvp) aus.append("mat4 bambus_ModelViewProjectionMatrix = bambus_ProjectionMatrix * bambus_ModelViewMatrix;\n");
		if (mvi) aus.append("mat4 bambus_ModelViewMatrixInverse = inverse(bambus_ModelViewMatrix);\n");
		if (pi) aus.append("mat4 bambus_ProjectionMatrixInverse = inverse(bambus_ProjectionMatrix);\n");
		if (nm) aus.append("mat3 bambus_NormalMatrix = transpose(inverse(mat3(bambus_ModelViewMatrix)));\n");
		if (tm) aus.append("mat4 bambus_TextureMatrix[8] = mat4[8](").append(ecken == Ecken.DING ? "TextureMat" : "mat4(1.0)")
				.append(", bambus_Licht, bambus_Licht, mat4(1.0), mat4(1.0), mat4(1.0), mat4(1.0), mat4(1.0));\n");
		for (String[] g : new String[][]{{"modelViewMatrix", "ModelViewMatrix"}, {"projectionMatrix", "ProjectionMatrix"}, {"normalMatrix", "NormalMatrix"},
				{"modelViewMatrixInverse", "ModelViewMatrixInverse"}, {"projectionMatrixInverse", "ProjectionMatrixInverse"}}) {
			if (uniformen.containsKey(g[0]) || hat(s, g[0])) aus.append("#define ").append(g[0]).append(" bambus_").append(g[1]).append('\n');
		}
	}

	private void hilfen(String s, StringBuilder aus) {
		if (hat(s, "bambus_shadow2D")) aus.append("vec4 bambus_shadow2D(sampler2DShadow s, vec3 p) { return vec4(texture(s, p)); }\n");
		if (hat(s, "bambus_shadow2DLod")) aus.append("vec4 bambus_shadow2DLod(sampler2DShadow s, vec3 p, float l) { return vec4(textureLod(s, p, l)); }\n");
		if (hat(s, "bambus_shadow2DProj")) aus.append("vec4 bambus_shadow2DProj(sampler2DShadow s, vec4 p) { return vec4(textureProj(s, p)); }\n");
		if (hat(s, "bambus_Fog")) {
			for (String u : new String[]{"fogStart", "fogEnd", "fogDensity"}) uniformen.putIfAbsent(u, new String[]{"float", ""});
			uniformen.putIfAbsent("fogColor", new String[]{"vec3", ""});
			aus.append("struct bambus_FogArt { vec4 color; float density, start, end, scale; };\n"
					+ "bambus_FogArt bambus_Fog = bambus_FogArt(vec4(fogColor, 1.0), fogDensity, fogStart, fogEnd, 1.0 / max(fogEnd - fogStart, 0.0001));\n");
		}
		if (hat(s, "bambus_TextureMatrix")) aus.append("const mat4 bambus_Licht = mat4(0.00390625, 0.0, 0.0, 0.0, 0.0, 0.00390625, 0.0, 0.0, 0.0, 0.0, 0.00390625, 0.0, 0.03125, 0.03125, 0.03125, 1.0);\n");
	}

	private String vorneF(String s) {
		StringBuilder aus = new StringBuilder();
		hilfen(s, aus);
		if (ecken == Ecken.GELAENDE && Pattern.compile("bambus_(ModelView|Normal)|\\b(modelView|normal)Matrix").matcher(s).find()) {
			aus.append("layout(std140) uniform ChunkSection { mat4 bambus_ModelViewMatrix; };\n");
		}
		matrizen(s, aus);
		return aus.toString();
	}

	private String vorneV(String s, Map<String, String> eingaben, java.util.Set<String> felder, boolean ueberzug) {
		StringBuilder aus = new StringBuilder();
		hilfen(s, aus);
		boolean gelaende = ecken == Ecken.GELAENDE, bild = ecken == Ecken.BILD, wolken = ecken == Ecken.WOLKEN;
		if (wolken) aus.append(WOLKE);
		if (gelaende) aus.append("layout(std140) uniform Globals { ivec3 CameraBlockPos; vec3 CameraOffset; };\n"
				+ "layout(std140) uniform ChunkSection { mat4 bambus_ModelViewMatrix; float ChunkVisibility; ivec2 TextureSize; ivec3 ChunkPosition; };\n");
		matrizen(s, aus);
		boolean pos = felder.contains("Position"), farbe = felder.contains("Color"), uv0 = felder.contains("UV0"), uv1 = felder.contains("UV1"),
				uv2 = felder.contains("UV2"), normale = felder.contains("Normal");
		if (bild) {
			aus.append("vec2 bambus_ecke = vec2(gl_VertexIndex == 1 ? 2.0 : 0.0, gl_VertexIndex == 2 ? 2.0 : 0.0);\n");
		} else {
			if (pos) aus.append("in vec3 Position;\n");
			if (farbe) aus.append("in vec4 Color;\n");
			if (uv0) aus.append("in vec2 UV0;\n");
			if (uv1 && (ueberzug || hat(s, "vaUV1"))) aus.append("in ivec2 UV1;\n");
			if (uv2) aus.append("in ivec2 UV2;\n");
			if (normale) aus.append("in vec3 Normal;\n");
		}
		String ort = bild ? "vec3(bambus_ecke, 0.0)" : gelaende ? "Position + vec3(ChunkPosition - CameraBlockPos) + CameraOffset" : wolken ? "bambus_wolke()" : "Position + ModelOffset";
		String licht = !uv2 || bild ? "vec2(240.0)" : gelaende ? "vec2(UV2 & 255)" : "vec2(UV2)";
		String bunt = bild ? "vec4(1.0)" : wolken ? "bambus_wolkenfarbe()" : (farbe ? "Color" : "vec4(1.0)") + (gelaende ? "" : " * ColorModulator");
		String bildOrt = bild ? "bambus_ecke" : uv0 ? "UV0" : "vec2(0.0)", nrm = wolken ? "bambus_wolkenseite()" : normale && !bild ? "Normal" : "vec3(0.0, 1.0, 0.0)";
		aus.append("vec4 bambus_Vertex = vec4(").append(ort).append(", 1.0);\n");
		if (hat(s, "ftransform")) aus.append("vec4 ftransform() { return bambus_ProjectionMatrix * (bambus_ModelViewMatrix * bambus_Vertex); }\n");
		aus.append("vec4 bambus_Color = ").append(bunt).append(";\nvec3 bambus_Normal = ").append(nrm).append(";\n");
		aus.append("vec4 bambus_MultiTexCoord0 = vec4(").append(bildOrt).append(", 0.0, 1.0);\n");
		aus.append("vec4 bambus_MultiTexCoord1 = vec4(").append(licht).append(", 0.0, 1.0);\nvec4 bambus_MultiTexCoord2 = bambus_MultiTexCoord1;\n");
		aus.append("vec4 bambus_MultiTexCoord3 = vec4(0.0), bambus_MultiTexCoord4 = vec4(0.0), bambus_MultiTexCoord5 = vec4(0.0), bambus_MultiTexCoord6 = vec4(0.0), bambus_MultiTexCoord7 = vec4(0.0);\n");

		boolean ziehen = gelaende && (eingaben.containsKey("mc_midTexCoord") || eingaben.containsKey("at_tangent"));
		if (ziehen) aus.append("""
				bambus_speicher %s { uint bambus_ecken[]; };
				vec3 bambus_ort(int i) { return uintBitsToFloat(uvec3(bambus_ecken[i * 8], bambus_ecken[i * 8 + 1], bambus_ecken[i * 8 + 2])); }
				vec2 bambus_uv(int i) { return uintBitsToFloat(uvec2(bambus_ecken[i * 8 + 4], bambus_ecken[i * 8 + 5])); }
				int bambus_e = gl_VertexIndex & ~3;
				vec4 bambus_tangente() {
					vec3 a = bambus_ort(bambus_e + 1) - bambus_ort(bambus_e), b = bambus_ort(bambus_e + 2) - bambus_ort(bambus_e);
					vec2 u = bambus_uv(bambus_e + 1) - bambus_uv(bambus_e), v = bambus_uv(bambus_e + 2) - bambus_uv(bambus_e);
					float d = u.x * v.y - v.x * u.y;
					if (abs(d) < 1e-12) return vec4(1.0, 0.0, 0.0, 1.0);
					vec3 t = (a * v.y - b * u.y) / d, q = (b * u.x - a * v.x) / d;
					return vec4(normalize(t), dot(cross(t, q), Normal) < 0.0 ? -1.0 : 1.0);
				}
				""".formatted(ECKEN));
		for (String[] neu : new String[][]{{"vaPosition", "vec3"}, {"vaColor", "vec4"}, {"vaUV0", "vec2"}, {"vaUV2", "ivec2"}, {"vaNormal", "vec3"}}) {
			if (hat(s, neu[0])) eingaben.putIfAbsent(neu[0], neu[1]);
		}
		eingaben.forEach((name, typ) -> {
			String w = switch (name) {
				case "mc_Entity" -> gelaende ? "vec4(float((UV2.x >> 8 & 255) | (UV2.y >> 8 & 255) << 8) - 1.0, 0.0, 0.0, 0.0)" : "vec4(-1.0, 0.0, 0.0, 0.0)";
				case "mc_midTexCoord" -> ziehen ? "vec4((bambus_uv(bambus_e) + bambus_uv(bambus_e + 1) + bambus_uv(bambus_e + 2) + bambus_uv(bambus_e + 3)) * 0.25, 0.0, 1.0)" : "bambus_MultiTexCoord0";
				case "at_tangent" -> ziehen ? "bambus_tangente()" : "vec4(1.0, 0.0, 0.0, 1.0)";
				case "vaPosition" -> bild ? "vec4(bambus_ecke, 0.0, 1.0)" : gelaende ? "vec4(Position, 1.0)" : "bambus_Vertex";
				case "vaColor" -> "bambus_Color";
				case "vaUV0" -> "bambus_MultiTexCoord0";
				case "vaUV1" -> uv1 && !bild ? "vec4(UV1, 0.0, 1.0)" : "vec4(0.0, 10.0, 0.0, 1.0)";
				case "vaUV2" -> "bambus_MultiTexCoord1";
				case "vaNormal" -> "vec4(bambus_Normal, 0.0)";
				default -> "vec4(0.0)";
			};
			aus.append(typ).append(' ').append(name).append(" = ").append(typ).append('(').append(w).append(");\n");
		});
		if (uniformen.containsKey("chunkOffset") || hat(s, "chunkOffset")) aus.append("vec3 bambus_versatz = ").append(gelaende ? "vec3(ChunkPosition - CameraBlockPos) + CameraOffset" : "vec3(0.0)")
				.append(";\n#define chunkOffset bambus_versatz\n");
		return aus.toString();
	}

	private int lege(Map<String, Wert> werte, StringBuilder block) {
		for (String weg : new String[]{"modelViewMatrix", "projectionMatrix", "normalMatrix", "modelViewMatrixInverse", "projectionMatrixInverse", "chunkOffset"}) uniformen.remove(weg);
		if (uniformen.isEmpty()) return 0;
		block.append("layout(std140) uniform ").append(WERTE).append(" {\n");
		int ort = 0;
		for (Map.Entry<String, String[]> e : uniformen.entrySet()) {
			String typ = e.getValue()[0], feld = e.getValue()[1];
			int zahl = feld.isEmpty() ? 0 : Integer.parseInt(feld.replaceAll("\\D", ""));
			int breite = switch (typ) {
				case "float", "int", "uint", "bool" -> 4;
				case "vec2", "ivec2", "uvec2" -> 8;
				case "vec3", "ivec3", "uvec3" -> 12;
				case "vec4", "ivec4", "uvec4" -> 16;
				case "mat3" -> 48;
				case "mat4" -> 64;
				default -> throw new IllegalArgumentException("Unbekannte Art: " + typ + " " + e.getKey());
			};
			int rand = zahl > 0 ? 16 : breite == 12 ? 16 : Math.min(breite, 16);
			ort = ort + rand - 1 & -rand;
			werte.put(e.getKey(), new Wert(typ, zahl, ort));
			ort += zahl > 0 ? zahl * Math.max(16, breite) : breite;
			block.append('\t').append(typ).append(' ').append(e.getKey()).append(feld).append(";\n");
		}
		block.append("};\n");
		return ort + 15 & -16;
	}
}
