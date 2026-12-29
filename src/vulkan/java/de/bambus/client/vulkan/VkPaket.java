package de.bambus.client.vulkan;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import de.bambus.client.vulkan.paket.Umbau;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PerspectiveProjectionMatrixBuffer;
import net.minecraft.client.renderer.state.SkyRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VK10;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

final class VkPaket {

	static final float HANDTIEFE = 0.125f;
	private static final int FARBE = VK10.VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT;
	private static final RenderPipeline BILD = RenderPipeline.builder().withLocation(name("bild")).withVertexShader(name("bild")).withFragmentShader(name("bild"))
			.withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES).withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false).withCull(false).build();

	enum Phase { AUS, SCHATTEN, WELT, HAND }

	private final VkGeraet geraet;
	final VkPlan plan;
	final VkPaketZiele ziele;
	private final VkPaketWerte werte;
	private final VkGelaende schattenGelaende;
	private final Map<Phase, Map<VkRohr, VkProgramm>> programme = new EnumMap<>(Phase.class);
	private final Map<String, VkProgramm> bilder = new HashMap<>();
	private final VkProgramm nichts = new VkProgramm("", null, null, null, 0, false);
	private final PerspectiveProjectionMatrixBuffer schattenSicht = new PerspectiveProjectionMatrixBuffer("Bambus Schatten");
	private Phase phase = Phase.AUS;
	private VkTextur farbe, tiefe;
	private VkAnsicht tiefeSicht;
	private RenderTarget haupt;
	private VkPuffer mitte;
	private boolean mitteUnterwegs, handGezeichnet, zu;
	private long stand;
	private final VkSzene szene = new VkSzene(this);

	VkPaket(VkGeraet geraet, VkPlan plan) {
		if (!geraet.kannViele || !geraet.kannMehrere) throw new IllegalArgumentException("Die Grafikkarte kann keine Shaderpacks");
		this.geraet = geraet;
		this.plan = plan;
		ziele = new VkPaketZiele(geraet, plan);
		werte = new VkPaketWerte(plan);
		schattenGelaende = plan.hatSchatten() ? new VkGelaende(geraet, true) : null;
		for (Phase p : Phase.values()) programme.put(p, new IdentityHashMap<>());
		for (List<String> l : List.of(plan.vorher, plan.mitte, plan.nachher, List.of("final"))) for (String n : l) bilder.put(n, baueBild(n));
		if (plan.fragtMitte) mitte = (VkPuffer) geraet.createBuffer(null, GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, 4);
	}

	private static Identifier name(String s) {
		return Identifier.fromNamespaceAndPath("bambus", "vulkan/" + s);
	}

	boolean zeichnet(VkTextur ziel) {
		return phase != Phase.AUS && ziel == farbe;
	}

	boolean behaeltTiefe(GpuTexture t) {
		return phase != Phase.AUS && t == tiefe;
	}

	boolean aktiv() {
		return phase != Phase.AUS;
	}

	private VkRohr rohr(VkPlan.Fertig f, RenderPipeline info, String name, BlendFunction mischen, boolean beideSeiten) {
		VkShader.Paar p = f.paar();
		long v = geraet.modul(p.vertex(), VkShader.Stufe.VERTEX, name), g = geraet.modul(p.fragment(), VkShader.Stufe.FRAGMENT, name);
		int n = f.bau().ziele();
		BlendFunction[] arten = new BlendFunction[n];
		int[] z = plan.programme.get(name).ziele();
		for (int i = 0; i < n; i++) {
			arten[i] = mischung(plan.eigenschaft("blend." + name), mischen);
			int nummer = z == null ? i : i < z.length ? z[i] : -1;
			arten[i] = mischung(plan.eigenschaft("blend." + name + ".colortex" + nummer), arten[i]);
		}
		return new VkRohr(geraet, info, p, v, g, new VkRohr.Mischung(arten, n, beideSeiten));
	}

	private static BlendFunction mischung(String s, BlendFunction sonst) {
		if (s == null) return sonst;
		String[] t = s.split("\\s+");
		if (t.length < 4) return s.equals("off") ? null : sonst;
		try {
			return new BlendFunction(SourceFactor.valueOf(t[0]), DestFactor.valueOf(t[1]), SourceFactor.valueOf(t[2]), DestFactor.valueOf(t[3]));
		} catch (IllegalArgumentException e) {
			return sonst;
		}
	}

	private int[] ziele(String name, int ausgaben) {
		int[] z = plan.programme.get(name).ziele();
		if (z == null) {
			z = new int[ausgaben];
			for (int i = 0; i < ausgaben; i++) z[i] = i;
		}
		return Arrays.copyOf(z, Math.min(8, z.length));
	}

	private VkProgramm baueBild(String name) {
		VkPlan.Fertig f = plan.baueBild(name);
		if (f == null) throw new IllegalArgumentException("Programm " + name + " lässt sich nicht übersetzen");
		return new VkProgramm(name, rohr(f, BILD, name, null, true), f.bau(), ziele(name, f.bau().ziele()), 0, false);
	}

	private VkProgramm baue(VkRohr r) {
		RenderPipeline p = r.info;
		String ort = p.getLocation().getPath();
		boolean schatten = phase == Phase.SCHATTEN;
		if (ort.endsWith("entity_shadow") && plan.hatSchatten() || ort.contains("clouds") && plan.aus("clouds")) return nichts;
		int abschnitt = VkPlan.abschnitt(p, phase);
		VkPlan.Wahl w = plan.wahl(p, phase);
		while (w != null) {
			VkPlan.Fertig f = plan.baue(w, VkGeraet.felder(p.getVertexFormat()));
			if (f != null) {
				VkRohr eigen = rohr(f, p, w.programm(), schatten ? null : p.getBlendFunction().orElse(null), schatten);
				return new VkProgramm(w.programm(), eigen, f.bau(), schatten ? new int[]{0, 1} : ziele(w.programm(), f.bau().ziele()), abschnitt, schatten);
			}
			String n = plan.naechstes(w.programm());
			w = n == null ? null : new VkPlan.Wahl(n, w.ecken(), w.alpha(), w.hand());
		}
		if (schatten) return nichts;
		VkRohr alt = phase == Phase.HAND ? geraet.rohrFuerHand(p) : r;
		return alt.isValid() ? new VkProgramm(ort, alt, null, new int[]{0}, abschnitt, false) : nichts;
	}

	VkProgramm programm(VkRohr r) {
		Map<VkRohr, VkProgramm> alle = programme.get(phase);
		VkProgramm p = alle.get(r);
		if (p == null) alle.put(r, p = baue(r));
		if (p == nichts) return null;
		if (p.satz == null || p.satzStand != ziele.stand) {
			p.satz = p.schatten ? schattenSatz() : satz(p, false);
			p.satzStand = ziele.stand;
		}
		return p;
	}

	private VkSatz schattenSatz() {
		VkBild[] f = ziele.schattenFarben[0] == null ? new VkBild[0] : ziele.schattenFarben;
		return VkSatz.aus(f, ziele.schattenTiefe, ziele.schattenTiefe.getWidth(0), ziele.schattenTiefe.getHeight(0));
	}

	private VkSatz satz(VkProgramm p, boolean bild) {
		VkBild[] b = new VkBild[p.ziele.length];
		for (int i = 0; i < b.length; i++) {
			b[i] = bild ? ziele.hinten(p.ziele[i]) : ziele.vorne(p.ziele[i]);
			if (b[i] == null || b[i].breite != b[0].breite || b[i].hoehe != b[0].hoehe) throw new IllegalArgumentException(p.name + ": Zielbilder passen nicht zusammen");
		}
		int breite = b.length == 0 ? tiefe.getWidth(0) : b[0].breite, hoehe = b.length == 0 ? tiefe.getHeight(0) : b[0].hoehe;
		return VkSatz.aus(b, bild ? null : tiefe, breite, hoehe);
	}

	private static String stufe(String programm) {
		return programm.startsWith("gbuffers") || programm.startsWith("shadow") ? "gbuffers" : programm.startsWith("final") ? "composite" : programm.replaceAll("\\d+$", "");
	}

	private void bild(int platz, VkBild b, boolean stufen) {
		if (b == null) {
			geraet.bindungen.leeresBild(platz, false);
			return;
		}
		boolean weich = geraet.kann(b.format, FARBE);
		geraet.bindungen.bild(platz, b.ganz, ziele.abtaster(weich, stufen, false, false), b.lage);
	}

	private VkBild farbbild(VkProgramm p, String name) {
		int n = VkPaketZiele.nummer(name);
		if (n >= 0) {
			VkBild v = ziele.vorne(n);
			return v != null && p.satz != null && p.satz.hat(v) ? ziele.hinten(n) : v;
		}
		if (p.schatten) return null;
		return switch (name) {
			case "shadowcolor", "shadowcolor0" -> ziele.schattenFarben[0];
			case "shadowcolor1" -> ziele.schattenFarben[1];
			default -> null;
		};
	}

	private VkAnsicht tiefenbild(VkProgramm p, String name) {
		boolean wasser = p.rohr.bindung("watershadow") >= 0;
		return switch (name) {
			case "depthtex0", "gdepthtex" -> phase == Phase.AUS || p.rohr.info == BILD ? tiefeSicht : ziele.ohneWasserSicht;
			case "depthtex1" -> ziele.ohneWasserSicht;
			case "depthtex2" -> ziele.ohneHandSicht;
			case "shadowtex0", "watershadow" -> p.schatten ? ziele.schattenSicht[1] : ziele.schattenSicht[0];
			case "shadowtex1" -> ziele.schattenSicht[1];
			case "shadow" -> wasser || p.schatten ? ziele.schattenSicht[1] : ziele.schattenSicht[0];
			default -> null;
		};
	}

	private static String spielbild(String name) {
		return switch (name) {
			case "gtexture", "tex", "bambus_texture" -> "Sampler0";
			case "lightmap" -> "Sampler2";
			default -> null;
		};
	}

	void lesbar(VkProgramm p, Map<String, VkDurchgang.Bild> gegeben) {
		for (VkShader.Bindung b : p.rohr.bindungen) {
			if (b.art() != VkShader.Art.TEXTUR) continue;
			VkBild f = farbbild(p, b.name());
			VkAnsicht t = tiefenbild(p, b.name());
			String spiel = spielbild(b.name());
			VkPaketZiele.Eigenes e = ziele.eigenes(stufe(p.name), b.name());
			if (e != null) geraet.befehle.lesbar(e.textur());
			else if (f != null) geraet.befehle.lesbar(f);
			else if (t != null) geraet.befehle.lesbar(t.textur);
			else if (spiel != null && gegeben.get(spiel) != null) geraet.befehle.lesbar(gegeben.get(spiel).sicht().textur);
			else if (spiel != null) geraet.befehle.lesbar(ziele.weiss.textur());
		}
	}

	void schreibe(VkProgramm p, Map<String, GpuBufferSlice> bloecke, Map<String, VkDurchgang.Bild> gegeben, long ecken, long versatz) {
		VkShader.Bindung[] alle = p.rohr.bindungen;
		for (int i = 0; i < alle.length; i++) {
			VkShader.Bindung b = alle[i];
			switch (b.art()) {
				case TEXTUR -> schreibeBild(p, i, b, gegeben);
				case BLOCK -> {
					if (b.name().equals(Umbau.WERTE)) schreibeWerte(p, i);
					else geraet.bindungen.block(i, bloecke.get(b.name()));
				}
				case SPEICHER -> geraet.bindungen.puffer(i, VK10.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, ecken, versatz, VK10.VK_WHOLE_SIZE);
				case TEXEL -> geraet.bindungen.texel(i, bloecke.get(b.name()), p.rohr.texelFormate[i]);
			}
		}
		geraet.bindungen.sende(p.rohr);
	}

	private void schreibeWerte(VkProgramm p, int platz) {
		VkRahmen r = geraet.befehle.rahmen();
		if (p.werteStand != stand || p.werteRahmen != r.id) {
			p.werte = r.leihe(p.bau.groesse());
			werte.schreibe(p.bau, p.abschnitt, p.ziehtEcken || p.name.contains("terrain") || p.name.contains("water"), p.werte.adresse());
			p.werteStand = stand;
			p.werteRahmen = r.id;
		}
		geraet.bindungen.puffer(platz, VK10.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, p.werte.puffer(), p.werte.versatz(), p.bau.groesse());
	}

	private void schreibeBild(VkProgramm p, int platz, VkShader.Bindung b, Map<String, VkDurchgang.Bild> gegeben) {
		VkBindungen ziel = geraet.bindungen;
		VkPaketZiele.Eigenes e = ziele.eigenes(stufe(p.name), b.name());
		if (e != null) {
			ziel.bild(platz, e.sicht().vk, e.abtaster(), e.textur().lage);
			return;
		}
		VkBild f = farbbild(p, b.name());
		if (f != null) {
			bild(platz, f, plan.programme.get(p.name).stufen().contains(VkPaketZiele.nummer(b.name())));
			return;
		}
		VkAnsicht t = tiefenbild(p, b.name());
		if (t != null) {
			boolean schatten = b.name().contains("shadow"), weich = schatten && geraet.kann(VK10.VK_FORMAT_D32_SFLOAT, FARBE)
					&& (b.vergleich() || !plan.fest(b.name() + "Nearest", plan.fest("shadowtexNearest", false)));
			ziel.bild(platz, t.vk, ziele.abtaster(weich, false, false, b.vergleich()), t.textur.lage);
			return;
		}
		String spiel = spielbild(b.name());
		if (spiel == null) {
			ziel.leeresBild(platz, b.wuerfel());
			return;
		}
		VkDurchgang.Bild d = gegeben.get(spiel);
		if (d != null) ziel.bild(platz, d.sicht().vk, d.abtaster().vk, d.sicht().textur.lage);
		else ziel.bild(platz, ziele.weiss.sicht().vk, ziele.weiss.abtaster(), ziele.weiss.textur().lage);
	}

	private void zeichneReihe(List<String> namen) {
		for (String n : namen) zeichneBild(bilder.get(n));
	}

	private void bereiteBild(VkProgramm p) {
		geraet.befehle.frei();
		for (int n : plan.programme.get(p.name).stufen()) if (ziele.vorne(n) != null) ziele.stufen(ziele.vorne(n));
	}

	private void zeichneBild(VkProgramm p) {
		bereiteBild(p);
		p.satz = null;
		VkSatz s = satz(p, true);
		geraet.befehle.setzeSatz(s);
		lesbar(p, Map.of());
		male(p, s.breite(), s.hoehe());
		geraet.befehle.beende();
		for (int z : p.ziele) if (!"false".equals(plan.eigenschaft("flip." + p.name + ".colortex" + z))) ziele.tausche(z);
	}

	private void male(VkProgramm p, int breite, int hoehe) {
		VkBefehle b = geraet.befehle;
		b.beginne();
		b.bindeRohr(p.rohr);
		schreibe(p, Map.of(), Map.of(), 0, 0);
		b.setzeAusschnitt(0, 0, breite, hoehe);
		VK10.vkCmdDraw(b.cb(), 3, 1, 0, 0);
	}

	private void zeichneSchluss() {
		VkProgramm p = bilder.get("final");
		bereiteBild(p);
		try (VkDurchgang d = (VkDurchgang) geraet.befehle.createRenderPass(null, haupt.getColorTextureView(), OptionalInt.empty())) {
			lesbar(p, Map.of());
			male(p, farbe.getWidth(0), farbe.getHeight(0));
		}
	}

	private void frageMitte() {
		if (mitte == null || mitteUnterwegs) return;
		mitteUnterwegs = true;
		geraet.befehle.frei();
		geraet.befehle.kopiereTiefe(tiefe, tiefe.getWidth(0) / 2, tiefe.getHeight(0) / 2, mitte);
		geraet.befehle.rahmen().danach(() -> {
			mitteUnterwegs = false;
			if (!zu) werte.tiefeInDerMitte(MemoryUtil.memGetFloat(mitte.abgebildet));
		});
	}

	void beginneWelt(Matrix4fc blick, Matrix4fc sicht, SkyRenderState himmel, Vector4f nebel, float teil, VkSzene.Welt welt) {
		haupt = Minecraft.getInstance().getMainRenderTarget();
		farbe = (VkTextur) haupt.getColorTexture();
		tiefe = (VkTextur) haupt.getDepthTexture();
		tiefeSicht = (VkAnsicht) haupt.getDepthTextureView();
		handGezeichnet = false;
		stand++;
		ziele.passeAn(farbe.getWidth(0), farbe.getHeight(0));
		werte.neuesBild(blick, sicht, himmel, nebel, teil, farbe.getWidth(0), farbe.getHeight(0));
		ziele.leere(new double[]{nebel.x, nebel.y, nebel.z});
		szene.beginne(welt, teil);
		if (schattenGelaende != null) zeichneSchatten();
		geraet.befehle.loesche(tiefe, 0, 1);
		zeichneReihe(plan.vorher);
		phase = Phase.WELT;
	}

	Matrix4f schattenBlick() {
		return werte.schattenBlick;
	}

	float schattenWeite() {
		return werte.schattenWeite;
	}

	VkGelaende schattenGelaende() {
		return schattenGelaende;
	}

	VkPaketWerte werte() {
		return werte;
	}

	private void zeichneSchatten() {
		ziele.leereSchatten();
		phase = Phase.SCHATTEN;
		Matrix4fStack lage = RenderSystem.getModelViewStack();
		lage.pushMatrix().set(werte.schattenBlick);
		RenderSystem.backupProjectionMatrix();
		RenderSystem.setProjectionMatrix(schattenSicht.getBuffer(werte.schattenSicht), ProjectionType.ORTHOGRAPHIC);
		try {
			szene.schatten();
		} finally {
			RenderSystem.restoreProjectionMatrix();
			lage.popMatrix();
			phase = Phase.AUS;
		}
	}

	void schattenVorWasser() {
		geraet.befehle.kopiere(ziele.schattenTiefe, ziele.schattenTiefeFest);
	}

	void vorWasser() {
		if (phase != Phase.WELT || handGezeichnet) return;
		geraet.befehle.kopiere(tiefe, ziele.ohneHand);
		handGezeichnet = true;
		phase = Phase.HAND;
		try {
			szene.hand();
		} finally {
			phase = Phase.WELT;
		}
		geraet.befehle.kopiere(tiefe, ziele.ohneWasser);
		frageMitte();
		phase = Phase.AUS;
		zeichneReihe(plan.mitte);
		phase = Phase.WELT;
	}

	boolean beendeWelt() {
		if (phase != Phase.WELT) return false;
		vorWasser();
		phase = Phase.AUS;
		zeichneReihe(plan.nachher);
		zeichneSchluss();
		geraet.befehle.loesche(tiefe, 0, 1);
		return true;
	}

	void horizont() {
		if (phase == Phase.WELT) szene.horizont(werte.nebel);
	}

	void brichAb() {
		phase = Phase.AUS;
	}

	void vergissRohre() {
		for (Map<VkRohr, VkProgramm> m : programme.values()) {
			for (VkProgramm p : m.values()) if (p != nichts && p.bau != null) p.rohr.schliesse();
			m.clear();
		}
	}

	void schliesse() {
		zu = true;
		brichAb();
		vergissRohre();
		for (VkProgramm p : bilder.values()) p.rohr.schliesse();
		ziele.schliesse();
		szene.schliesse();
		schattenSicht.close();
		if (schattenGelaende != null) schattenGelaende.schliesse();
		if (mitte != null) mitte.close();
	}
}
