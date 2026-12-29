package de.bambus.client.vulkan;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import de.bambus.client.vulkan.paket.Ausdruck;
import de.bambus.client.vulkan.paket.Paket;
import de.bambus.client.vulkan.paket.Umbau;
import net.minecraft.client.renderer.RenderPipelines;
import org.lwjgl.system.MemoryUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class VkPlan {

	record Quellen(String name, Paket.Quelle vertex, Paket.Quelle fragment, int[] ziele, Set<Integer> stufen) {
	}

	record Fertig(Umbau.Ergebnis bau, VkShader.Paar paar) {
	}

	record Wahl(String programm, Umbau.Ecken ecken, String alpha, boolean hand) {
	}

	private static final Paket.Quelle BILD_ECKEN = new Paket.Quelle("varying vec2 texcoord;\nvoid main() {\n\tgl_Position = ftransform();\n\ttexcoord = gl_MultiTexCoord0.st;\n}\n", List.of(), 120);
	private static final Paket.Quelle BILD_SCHLUSS = new Paket.Quelle("uniform sampler2D colortex0;\nvarying vec2 texcoord;\nvoid main() {\n\tgl_FragColor = vec4(texture2D(colortex0, texcoord).rgb, 1.0);\n}\n", List.of(), 120);
	private static final Pattern STUFEN = Pattern.compile("\\bconst\\s+bool\\s+(\\w+)MipmapEnabled\\s*=\\s*true\\b");
	private static final Pattern FEST = Pattern.compile("\\bconst\\s+(?:int|float|bool|vec4)\\s+(\\w+)\\s*=\\s*([^;]+);");
	private static final Pattern NUMMER = Pattern.compile("\\b(?:colortex|gaux)(\\d+)\\b");
	private static final Map<String, String> ERSATZ = Map.ofEntries(Map.entry("gbuffers_textured", "gbuffers_basic"), Map.entry("gbuffers_textured_lit", "gbuffers_textured"),
			Map.entry("gbuffers_skybasic", "gbuffers_basic"), Map.entry("gbuffers_skytextured", "gbuffers_textured"), Map.entry("gbuffers_clouds", "gbuffers_textured"),
			Map.entry("gbuffers_terrain", "gbuffers_textured_lit"), Map.entry("gbuffers_terrain_solid", "gbuffers_terrain"), Map.entry("gbuffers_terrain_cutout", "gbuffers_terrain"),
			Map.entry("gbuffers_damagedblock", "gbuffers_terrain"), Map.entry("gbuffers_block", "gbuffers_terrain"), Map.entry("gbuffers_block_translucent", "gbuffers_block"),
			Map.entry("gbuffers_beaconbeam", "gbuffers_textured"), Map.entry("gbuffers_entities", "gbuffers_textured_lit"), Map.entry("gbuffers_entities_translucent", "gbuffers_entities"),
			Map.entry("gbuffers_armor_glint", "gbuffers_textured"), Map.entry("gbuffers_spidereyes", "gbuffers_textured"), Map.entry("gbuffers_hand", "gbuffers_textured_lit"),
			Map.entry("gbuffers_hand_water", "gbuffers_hand"), Map.entry("gbuffers_weather", "gbuffers_textured_lit"), Map.entry("gbuffers_water", "gbuffers_terrain"),
			Map.entry("gbuffers_line", "gbuffers_basic"), Map.entry("gbuffers_lightning", "gbuffers_entities"), Map.entry("gbuffers_particles", "gbuffers_textured_lit"),
			Map.entry("gbuffers_particles_translucent", "gbuffers_particles"), Map.entry("shadow_solid", "shadow"), Map.entry("shadow_cutout", "shadow"),
			Map.entry("shadow_water", "shadow"), Map.entry("shadow_entities", "shadow"), Map.entry("shadow_block", "shadow"));

	final Paket paket;
	final String ordner;
	final Map<String, Quellen> programme = new LinkedHashMap<>();
	final List<String> vorher = new ArrayList<>(), mitte = new ArrayList<>(), nachher = new ArrayList<>();
	final Set<Integer> bilder = new TreeSet<>();
	final boolean schattenFarbe, fragtMitte;
	private final Map<String, String> feste = new HashMap<>();
	private final Map<String, Object> fertig = new ConcurrentHashMap<>();
	private final Set<String> kaputt = ConcurrentHashMap.newKeySet();
	private final VkShader shader;
	final VkArten arten;

	VkPlan(Paket paket, String ordner, VkShader shader) {
		this.paket = paket;
		this.ordner = ordner;
		this.shader = shader;
		arten = new VkArten(paket);
		Set<String> namen = new HashSet<>(ERSATZ.keySet());
		namen.addAll(ERSATZ.values());
		namen.add("final");
		for (String n : namen) lies(n);
		reihe("begin", vorher);
		reihe("prepare", vorher);
		reihe("deferred", mitte);
		reihe("composite", nachher);
		programme.computeIfAbsent("final", n -> new Quellen(n, BILD_ECKEN, BILD_SCHLUSS, null, Set.of()));
		boolean farbe = false, mitteFrage = false;
		for (Quellen q : programme.values()) {
			for (Paket.Quelle t : List.of(q.vertex, q.fragment)) {
				merkeFeste(t.code());
				for (String k : t.kommentare()) merkeFeste(k);
				farbe |= t.code().contains("shadowcolor");
				mitteFrage |= t.code().contains("centerDepthSmooth");
				Matcher m = NUMMER.matcher(t.code());
				while (m.find()) bilder.add(Integer.parseInt(m.group(1)) + (m.group().startsWith("gaux") ? 3 : 0));
			}
			if (q.ziele != null && !q.name.startsWith("shadow")) for (int z : q.ziele) bilder.add(z);
		}
		for (int i = 0; i < 4; i++) bilder.add(i);
		bilder.removeIf(i -> i > 31);
		schattenFarbe = farbe;
		fragtMitte = mitteFrage;
	}

	private void reihe(String name, List<String> ziel) {
		for (int i = 0; i < 100; i++) {
			String n = i == 0 ? name : name + i;
			if (lies(n)) ziel.add(n);
		}
	}

	private boolean lies(String name) {
		String ort = ordner + name;
		boolean bild = !name.startsWith("gbuffers") && !name.startsWith("shadow"), ohneEcken = paket.datei(ort + ".vsh") == null;
		if (paket.datei(ort + ".fsh") == null || ohneEcken && !bild || !paket.anGeschaltet(ort) || !ordner.isEmpty() && !paket.anGeschaltet(name)) return false;
		Paket.Quelle v = ohneEcken ? BILD_ECKEN : paket.quelle(ort + ".vsh"), f = paket.quelle(ort + ".fsh");
		Set<Integer> stufen = new HashSet<>();
		Matcher m = STUFEN.matcher(f.code() + String.join("\n", f.kommentare()));
		while (m.find()) stufen.add(VkPaketZiele.nummer(m.group(1)));
		stufen.remove(-1);
		programme.put(name, new Quellen(name, v, f, Umbau.ziele(f), stufen));
		return true;
	}

	private void merkeFeste(String s) {
		Matcher m = FEST.matcher(s);
		while (m.find()) feste.put(m.group(1), m.group(2).strip());
	}

	String fest(String name) {
		return feste.get(name);
	}

	double fest(String name, double sonst) {
		String s = feste.get(name);
		if (s == null) return sonst;
		if (s.equals("true")) return 1;
		if (s.equals("false")) return 0;
		try {
			return Ausdruck.lies(s.replaceAll("(?<=[\\d.])[fF]\\b", "")).wert(new Ausdruck.Umgebung() {
				@Override
				public double[] wert(String n) {
					return new double[]{n.equals(name) ? sonst : fest(n, 0)};
				}

				@Override
				public double geglaettet(int nummer, double ziel, double hoch, double runter) {
					return ziel;
				}
			});
		} catch (RuntimeException e) {
			return sonst;
		}
	}

	boolean fest(String name, boolean sonst) {
		return fest(name, sonst ? 1 : 0) != 0;
	}

	String eigenschaft(String name) {
		return paket.eigenschaften.get(name);
	}

	boolean aus(String name) {
		String s = eigenschaft(name);
		return s != null && (s.equals("false") || s.equals("off"));
	}

	boolean hatSchatten() {
		return programme.containsKey("shadow");
	}

	String vorhanden(String name) {
		String n = name;
		while (n != null && !programme.containsKey(n)) n = ERSATZ.get(n);
		return n;
	}

	String naechstes(String name) {
		String n = ERSATZ.get(name);
		return n == null ? null : vorhanden(n);
	}

	private String alpha(String programm, String sonst) {
		String s = eigenschaft("alphaTest." + programm);
		if (s == null) return sonst;
		String[] t = s.split("\\s+");
		String art = switch (t[0]) {
			case "GREATER" -> ">";
			case "GEQUAL" -> ">=";
			case "LESS" -> "<";
			case "LEQUAL" -> "<=";
			case "EQUAL" -> "==";
			case "NOTEQUAL" -> "!=";
			default -> null;
		};
		return art == null || t.length < 2 ? null : art + " " + Float.parseFloat(t[1]);
	}

	Fertig baue(Wahl w, Map<String, VkShader.Feld> felder) {
		String schluessel = w + new java.util.TreeMap<>(felder).toString();
		Object da = fertig.computeIfAbsent(schluessel, k -> baueNeu(w, felder));
		return da instanceof Fertig f ? f : null;
	}

	private Object baueNeu(Wahl w, Map<String, VkShader.Feld> felder) {
		Quellen q = programme.get(w.programm);
		try {
			Umbau.Ergebnis e = Umbau.baue(q.vertex, q.fragment, w.ecken, w.hand, w.alpha, felder.keySet());
			VkShader.Paar p = VkShader.bereitePaket(e.vertex(), e.fragment(), felder);
			if (p.bindungen().size() > VkBindungen.MAX) throw new IllegalArgumentException("braucht " + p.bindungen().size() + " Bindungen");
			MemoryUtil.memFree(shader.uebersetze(p.vertex(), VkShader.Stufe.VERTEX, w.programm + ".vsh"));
			MemoryUtil.memFree(shader.uebersetze(p.fragment(), VkShader.Stufe.FRAGMENT, w.programm + ".fsh"));
			return new Fertig(e, p);
		} catch (RuntimeException e) {
			if (kaputt.add(w.programm)) VkGeraet.LOG.error("[Bambus Vulkan] {}: Programm {} geht nicht: {}", paket.name, w.programm, e.getMessage());
			return e;
		}
	}

	void bereite() {
		ExecutorService alle = Executors.newFixedThreadPool(Math.max(1, Runtime.getRuntime().availableProcessors() - 1), r -> {
			Thread t = new Thread(r, "Bambus Shader");
			t.setDaemon(true);
			t.setPriority(Thread.MIN_PRIORITY);
			return t;
		});
		try {
			for (List<String> l : List.of(vorher, mitte, nachher)) for (String n : l) alle.execute(() -> baueBild(n));
			alle.execute(() -> baueBild("final"));
			for (RenderPipeline p : RenderPipelines.getStaticPipelines()) {
				for (VkPaket.Phase phase : new VkPaket.Phase[]{VkPaket.Phase.WELT, VkPaket.Phase.HAND, VkPaket.Phase.SCHATTEN}) {
					Wahl w = wahl(p, phase);
					if (w != null) alle.execute(() -> baue(w, VkGeraet.felder(p.getVertexFormat())));
				}
			}
			alle.shutdown();
			alle.awaitTermination(10, TimeUnit.MINUTES);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} finally {
			alle.shutdownNow();
		}
		for (List<String> l : List.of(vorher, mitte, nachher)) for (String n : l) pruefe(n);
		pruefe("final");
		String gelaende = vorhanden("gbuffers_terrain");
		if (gelaende != null && kaputt.contains(gelaende)) throw nichtUebersetzt(gelaende);
	}

	private static IllegalArgumentException nichtUebersetzt(String name) {
		return new IllegalArgumentException("Programm " + name + " lässt sich nicht übersetzen");
	}

	private void pruefe(String name) {
		if (baueBild(name) == null) throw nichtUebersetzt(name);
	}

	Fertig baueBild(String name) {
		return baue(new Wahl(name, Umbau.Ecken.BILD, null, false), Map.of());
	}

	Wahl wahl(RenderPipeline p, VkPaket.Phase phase) {
		VertexFormat f = p.getVertexFormat();
		VertexFormat.Mode art = p.getVertexFormatMode();
		if (art == VertexFormat.Mode.LINES || art == VertexFormat.Mode.POINTS) return null;
		String ort = p.getLocation().getPath(), n = ort.substring(ort.lastIndexOf('/') + 1);
		if (n.endsWith("clouds")) return phase != VkPaket.Phase.WELT || vorhanden("gbuffers_clouds") == null ? null : new Wahl(vorhanden("gbuffers_clouds"), Umbau.Ecken.WOLKEN, null, false);
		if (!f.getElementAttributeNames().contains("Position")) return null;
		if (n.startsWith("gui") || n.startsWith("debug") || n.startsWith("water_mask") || n.startsWith("end_portal") || n.startsWith("end_gateway") || n.startsWith("wireframe")
				|| n.startsWith("text_intensity") || n.startsWith("dragon") || n.startsWith("outline") || n.startsWith("entity_shadow")) return null;
		boolean gelaende = n.endsWith("_terrain"), durchsichtig = p.getBlendFunction().isPresent();
		String programm = programm(n, f, durchsichtig);
		if (programm == null) return null;
		if (phase == VkPaket.Phase.SCHATTEN) {
			if (n.contains("glint") || n.contains("eyes") || n.contains("emissive") || n.startsWith("text") || n.contains("sky") || n.contains("crumbling")) return null;
			programm = gelaende ? durchsichtig ? "shadow_water" : n.startsWith("cutout") ? "shadow_cutout" : "shadow_solid" : "shadow_entities";
		} else if (phase == VkPaket.Phase.HAND) {
			if (gelaende || programm.contains("sky")) return null;
			if (programm.equals("gbuffers_entities") || programm.equals("gbuffers_block") || programm.equals("gbuffers_terrain")) programm = "gbuffers_hand";
			else if (programm.endsWith("_translucent")) programm = "gbuffers_hand_water";
		}
		programm = vorhanden(programm);
		if (programm == null) return null;
		String grenze = p.getShaderDefines().values().get("ALPHA_CUTOUT");
		String alpha = grenze != null ? "> " + Float.parseFloat(grenze) : durchsichtig && !gelaende ? "> 0.0001" : null;
		return new Wahl(programm, gelaende ? Umbau.Ecken.GELAENDE : Umbau.Ecken.DING, alpha(programm, alpha), phase == VkPaket.Phase.HAND);
	}

	private static String programm(String n, VertexFormat f, boolean durchsichtig) {
		switch (n) {
			case "solid_terrain": return "gbuffers_terrain_solid";
			case "cutout_terrain": return "gbuffers_terrain_cutout";
			case "translucent_terrain", "tripwire_terrain": return "gbuffers_water";
			case "sky", "sunrise_sunset", "stars": return "gbuffers_skybasic";
			case "celestial", "end_sky": return "gbuffers_skytextured";
			case "eyes", "entity_translucent_emissive", "energy_swirl": return "gbuffers_spidereyes";
			case "glint": return "gbuffers_armor_glint";
			case "crumbling": return "gbuffers_damagedblock";
			case "opaque_particle": return "gbuffers_particles";
			case "translucent_particle": return "gbuffers_particles_translucent";
			case "weather_depth_write", "weather_no_depth_write": return "gbuffers_weather";
			case "world_border": return "gbuffers_textured";
			case "lightning": return "gbuffers_lightning";
			default:
		}
		if (n.startsWith("beacon_beam")) return "gbuffers_beaconbeam";
		if (n.startsWith("text")) return f.getElementAttributeNames().contains("UV0") ? "gbuffers_textured_lit" : "gbuffers_basic";
		if (f == DefaultVertexFormat.BLOCK) return durchsichtig ? "gbuffers_block_translucent" : "gbuffers_block";
		if (f == DefaultVertexFormat.NEW_ENTITY) return durchsichtig ? "gbuffers_entities_translucent" : "gbuffers_entities";
		return !f.getElementAttributeNames().contains("UV0") ? "gbuffers_basic" : f.getElementAttributeNames().contains("UV2") ? "gbuffers_textured_lit" : "gbuffers_textured";
	}

	static int abschnitt(RenderPipeline p, VkPaket.Phase phase) {
		String ort = p.getLocation().getPath(), n = ort.substring(ort.lastIndexOf('/') + 1);
		if (phase == VkPaket.Phase.HAND) return p.getBlendFunction().isPresent() ? 22 : 15;
		return switch (n) {
			case "sky", "end_sky" -> 1;
			case "sunrise_sunset" -> 2;
			case "celestial" -> 3;
			case "stars" -> 5;
			case "solid_terrain" -> 7;
			case "cutout_terrain" -> 9;
			case "crumbling" -> 12;
			case "translucent_terrain" -> 16;
			case "tripwire_terrain" -> 17;
			case "opaque_particle", "translucent_particle" -> 18;
			case "clouds", "flat_clouds" -> 19;
			case "weather_depth_write", "weather_no_depth_write" -> 20;
			case "world_border" -> 21;
			default -> 10;
		};
	}
}
