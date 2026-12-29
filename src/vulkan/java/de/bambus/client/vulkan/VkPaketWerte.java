package de.bambus.client.vulkan;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.PoseStack;
import de.bambus.client.vulkan.paket.Ausdruck;
import de.bambus.client.vulkan.paket.Umbau;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.SkyRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

final class VkPaketWerte implements Ausdruck.Umgebung {

	Vector4f nebel;
	private static final double[] NULL = new double[4];
	private static final float ABSTAND = 100;
	private static final double UMBRUCH = 30000;

	private record Formel(String name, Ausdruck wert) {
	}

	private final VkPlan plan;
	private final Map<String, double[]> werte = new HashMap<>();
	private final Map<String, Formel> formeln = new LinkedHashMap<>();
	private final Map<Integer, double[]> geglaettet = new HashMap<>();
	private final Map<String, Integer> dinge;
	private final float sonnenbahn;
	final Matrix4f schattenBlick = new Matrix4f(), schattenSicht = new Matrix4f();
	final float schattenWeite;
	private Vec3 vorher;
	private double[] blickVorher, sichtVorher;
	private long letztesBild;
	private double vergangen, seit;
	private int bild;
	static final float[] NEBEL = new float[4];

	VkPaketWerte(VkPlan plan) {
		this.plan = plan;
		dinge = VkArten.dinge(plan.paket);
		sonnenbahn = (float) plan.fest("sunPathRotation", 0);
		double halb = plan.fest("shadowDistance", 160);
		schattenWeite = (float) halb;
		plan.paket.eigenschaften.forEach((name, wert) -> {
			String[] t = name.split("\\.");
			if (t.length != 3 || !t[0].equals("uniform") && !t[0].equals("variable")) return;
			try {
				formeln.put(t[2], new Formel(t[2], Ausdruck.lies(wert)));
			} catch (RuntimeException e) {
				VkGeraet.LOG.warn("[Bambus Vulkan] {}: {} geht nicht: {}", plan.paket.name, name, e.getMessage());
			}
		});
	}

	private void setze(String name, double... w) {
		werte.put(name, w);
	}

	private static double[] matrix(Matrix4fc m) {
		float[] f = m.get(new float[16]);
		double[] d = new double[16];
		for (int i = 0; i < 16; i++) d[i] = f[i];
		return d;
	}

	private void setze(String name, Matrix4fc m) {
		werte.put(name, matrix(m));
	}

	private double naehere(int nummer, double ziel, double sekunden, boolean halbwert) {
		double[] stand = geglaettet.computeIfAbsent(nummer, n -> new double[]{ziel});
		if (sekunden <= 0) return stand[0] = ziel;
		stand[0] += (ziel - stand[0]) * (1 - Math.exp(-vergangen * (halbwert ? 0.6931 : 4.6) / sekunden));
		return stand[0];
	}

	@Override
	public double geglaettet(int nummer, double ziel, double hoch, double runter) {
		double[] stand = geglaettet.get(nummer);
		return naehere(nummer, ziel, stand != null && ziel < stand[0] ? runter : hoch, false);
	}

	@Override
	public double[] wert(String name) {
		double[] w = werte.get(name);
		if (w != null) return w;
		if (name.startsWith("BIOME_")) return new double[]{biom(Identifier.withDefaultNamespace(name.substring(6).toLowerCase(Locale.ROOT)))};
		return switch (name) {
			case "PPT_RAIN" -> new double[]{1};
			case "PPT_SNOW" -> new double[]{2};
			default -> NULL;
		};
	}

	private static double biom(Identifier name) {
		ClientLevel welt = Minecraft.getInstance().level;
		if (welt == null) return -1;
		var alle = welt.registryAccess().lookupOrThrow(Registries.BIOME);
		return alle.getOptional(name).map(b -> (double) alle.getId(b)).orElse(-1.0);
	}

	void neuesBild(Matrix4fc blick, Matrix4fc sicht, SkyRenderState himmel, Vector4f nebelfarbe, float teil, int breite, int hoehe) {
		Minecraft mc = Minecraft.getInstance();
		long jetzt = System.nanoTime();
		vergangen = letztesBild == 0 ? 0 : Math.min(1, (jetzt - letztesBild) / 1e9);
		letztesBild = jetzt;
		seit = (seit + vergangen) % 3600;
		bild = (bild + 1) % 720720;

		setze("frameTime", vergangen);
		setze("frameTimeCounter", seit);
		setze("frameCounter", bild);
		setze("viewWidth", breite);
		setze("viewHeight", hoehe);
		setze("aspectRatio", (double) breite / hoehe);
		setze("near", 0.05);
		setze("far", mc.options.getEffectiveRenderDistance() * 16);
		setze("screenBrightness", mc.options.gamma().get());
		setze("hideGUI", mc.options.hideGui ? 1 : 0);
		setze("isRightHanded", 1);
		var atlas = mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTexture();
		setze("atlasSize", atlas.getWidth(0), atlas.getHeight(0));

		kamera(mc, blick, sicht, teil);
		nebel = new Vector4f(nebelfarbe);
		himmel(mc.level, blick, himmel, nebelfarbe, teil);
		spieler(mc, teil);
		for (Formel f : formeln.values()) {
			try {
				werte.put(f.name, f.wert.werte(this));
			} catch (RuntimeException e) {
				werte.put(f.name, NULL);
			}
		}
	}

	private void kamera(Minecraft mc, Matrix4fc blick, Matrix4fc sicht, float teil) {
		double[] b = matrix(blick), s = matrix(sicht);
		werte.put("gbufferModelView", b);
		werte.put("gbufferProjection", s);
		setze("gbufferModelViewInverse", new Matrix4f(blick).invert());
		setze("gbufferProjectionInverse", new Matrix4f(sicht).invert());
		werte.put("gbufferPreviousModelView", blickVorher == null ? b : blickVorher);
		werte.put("gbufferPreviousProjection", sichtVorher == null ? s : sichtVorher);
		blickVorher = b;
		sichtVorher = s;

		Vec3 ort = mc.gameRenderer.getMainCamera().position();
		double x = Math.floor(ort.x / UMBRUCH) * UMBRUCH, z = Math.floor(ort.z / UMBRUCH) * UMBRUCH;
		Vec3 alt = vorher == null || vorher.distanceToSqr(ort) > 1e6 ? ort : vorher;
		vorher = ort;
		setze("cameraPosition", ort.x - x, ort.y, ort.z - z);
		setze("previousCameraPosition", alt.x - x, alt.y, alt.z - z);
		setze("cameraPositionInt", Math.floor(ort.x), Math.floor(ort.y), Math.floor(ort.z));
		setze("cameraPositionFract", ort.x - Math.floor(ort.x), ort.y - Math.floor(ort.y), ort.z - Math.floor(ort.z));
		setze("previousCameraPositionInt", Math.floor(alt.x), Math.floor(alt.y), Math.floor(alt.z));
		setze("previousCameraPositionFract", alt.x - Math.floor(alt.x), alt.y - Math.floor(alt.y), alt.z - Math.floor(alt.z));
		setze("eyeAltitude", ort.y);
		Entity wer = mc.getCameraEntity();
		Vec3 auge = wer == null ? ort : wer.getEyePosition(teil);
		setze("eyePosition", auge.x - x, auge.y, auge.z - z);
		setze("relativeEyePosition", ort.x - auge.x, ort.y - auge.y, ort.z - auge.z);
		Vec3 hin = wer == null ? Vec3.ZERO : wer.getViewVector(teil);
		setze("playerLookVector", hin.x, hin.y, hin.z);
		setze("playerBodyVector", hin.x, hin.y, hin.z);
		setze("firstPersonCamera", mc.options.getCameraType().isFirstPerson() ? 1 : 0);
	}

	void dreheBahn(PoseStack lage) {
		if (sonnenbahn != 0) lage.mulPose(Axis.ZP.rotationDegrees(sonnenbahn));
	}

	private void himmel(ClientLevel welt, Matrix4fc blick, SkyRenderState himmel, Vector4f nebelfarbe, float teil) {
		boolean mitSonne = welt.dimensionType().hasSkyLight() && !welt.dimensionType().hasFixedTime();
		long zeit = welt.getDayTime();
		float winkel = mitSonne ? himmel.sunAngle / Mth.TWO_PI : 0;
		winkel -= Mth.floor(winkel);
		float sonne = winkel < 0.75f ? winkel + 0.25f : winkel - 0.75f;
		boolean tag = sonne <= 0.5f;
		setze("worldTime", mitSonne ? Math.floorMod(zeit, 24000L) : 0);
		setze("worldDay", (double) (zeit / 24000 % 0x7fffffffL));
		setze("moonPhase", himmel.moonPhase.index());
		setze("sunAngle", sonne);
		setze("shadowAngle", tag ? sonne : sonne - 0.5f);
		Matrix4f bahn = new Matrix4f(blick).rotateY((float) Math.toRadians(-90)).rotateZ((float) Math.toRadians(sonnenbahn)).rotateX(winkel * Mth.TWO_PI);
		Vector4f s = bahn.transform(new Vector4f(0, ABSTAND, 0, 0));
		setze("sunPosition", s.x, s.y, s.z);
		setze("moonPosition", -s.x, -s.y, -s.z);
		setze("shadowLightPosition", tag ? s.x : -s.x, tag ? s.y : -s.y, tag ? s.z : -s.z);
		Vector4f oben = blick.transform(new Vector4f(0, ABSTAND, 0, 0));
		setze("upPosition", oben.x, oben.y, oben.z);
		schatten(tag ? winkel : winkel - 0.5f);

		float regen = welt.getRainLevel(teil);
		setze("rainStrength", regen);
		setze("thunderStrength", welt.getThunderLevel(teil));
		double[] nass = geglaettet.get(-1001);
		setze("wetness", naehere(-1001, regen, plan.fest(nass != null && regen < nass[0] ? "drynessHalflife" : "wetnessHalflife", nass != null && regen < nass[0] ? 200 : 600) * 0.1, true));
		setze("skyColor", ARGB.redFloat(himmel.skyColor), ARGB.greenFloat(himmel.skyColor), ARGB.blueFloat(himmel.skyColor));
		setze("fogColor", nebelfarbe.x, nebelfarbe.y, nebelfarbe.z);
		boolean nah = NEBEL[1] < NEBEL[3];
		setze("fogStart", nah ? NEBEL[0] : NEBEL[2]);
		setze("fogEnd", nah ? NEBEL[1] : NEBEL[3]);
		setze("fogMode", 9729);
		setze("cloudHeight", 192.33);
		setze("cloudTime", (zeit + teil) % 1e6 * 0.03);
		setze("endFlashIntensity", himmel.endFlashIntensity);
		var art = welt.dimensionType();
		setze("bedrockLevel", art.minY());
		setze("heightLimit", art.height());
		setze("logicalHeightLimit", art.logicalHeight());
		setze("hasCeiling", art.hasCeiling() ? 1 : 0);
		setze("hasSkylight", art.hasSkyLight() ? 1 : 0);
		setze("ambientLight", art.ambientLight());
	}

	private void schatten(float winkel) {
		schattenBlick.translation(0, 0, -100).rotateX((float) Math.toRadians(90)).rotateZ(-winkel * Mth.TWO_PI).rotateX((float) Math.toRadians(sonnenbahn));
		float schritt = (float) plan.fest("shadowIntervalSize", 2);
		if (schritt > 0) schattenBlick.translate(rest(vorher.x, schritt), rest(vorher.y, schritt), rest(vorher.z, schritt));
		schattenSicht.setOrtho(-schattenWeite, schattenWeite, -schattenWeite, schattenWeite, 0.05f, 256);
		setze("shadowModelView", schattenBlick);
		setze("shadowModelViewInverse", new Matrix4f(schattenBlick).invert());
		setze("shadowProjection", schattenSicht);
		setze("shadowProjectionInverse", new Matrix4f(schattenSicht).invert());
	}

	private static float rest(double ort, float schritt) {
		return (float) (ort % schritt) - schritt / 2;
	}

	private void spieler(Minecraft mc, float teil) {
		ClientLevel welt = mc.level;
		LocalPlayer ich = mc.player;
		FogType wo = mc.gameRenderer.getMainCamera().getFluidInCamera();
		setze("isEyeInWater", wo == FogType.WATER ? 1 : wo == FogType.LAVA ? 2 : wo == FogType.POWDER_SNOW ? 3 : 0);
		if (ich == null) return;
		BlockPos auge = BlockPos.containing(ich.getEyePosition(teil));
		int block = welt.getBrightness(LightLayer.BLOCK, auge) * 16, himmel = welt.getBrightness(LightLayer.SKY, auge) * 16;
		setze("eyeBrightness", block, himmel);
		double halb = plan.fest("eyeBrightnessHalflife", 10) * 0.1;
		setze("eyeBrightnessSmooth", naehere(-1002, block, halb, true), naehere(-1003, himmel, halb, true));
		setze("nightVision", ich.hasEffect(MobEffects.NIGHT_VISION) ? GameRenderer.getNightVisionScale(ich, teil) : 0);
		setze("blindness", ich.getEffectBlendFactor(MobEffects.BLINDNESS, teil));
		setze("darknessFactor", ich.getEffectBlendFactor(MobEffects.DARKNESS, teil));
		setze("playerMood", ich.getCurrentMood());
		setze("is_sneaking", ich.isCrouching() ? 1 : 0);
		setze("is_sprinting", ich.isSprinting() ? 1 : 0);
		setze("is_hurt", ich.hurtTime > 0 ? 1 : 0);
		setze("is_invisible", ich.isInvisible() ? 1 : 0);
		setze("is_burning", ich.isOnFire() ? 1 : 0);
		setze("is_on_ground", ich.onGround() ? 1 : 0);
		setze("isElytraFlying", ich.isFallFlying() ? 1 : 0);
		setze("isSpectator", ich.isSpectator() ? 1 : 0);
		hand("", ich.getMainHandItem());
		hand("2", ich.getOffhandItem());

		Holder<Biome> b = welt.getBiome(auge);
		setze("biome", b.unwrapKey().map(k -> biom(k.identifier())).orElse(-1.0));
		setze("temperature", b.value().getBaseTemperature());
		setze("rainfall", b.value().hasPrecipitation() ? 0.5 : 0);
		setze("biome_precipitation", switch (b.value().getPrecipitationAt(auge, welt.getSeaLevel())) {
			case NONE -> 0;
			case RAIN -> 1;
			case SNOW -> 2;
		});
	}

	private void hand(String zahl, ItemStack ding) {
		Identifier name = ding.getItem().builtInRegistryHolder().key().identifier();
		setze("heldItemId" + zahl, ding.isEmpty() ? 0 : dinge.getOrDefault(name.toString(), 0));
		setze("heldBlockLightValue" + zahl, ding.getItem() instanceof BlockItem b ? b.getBlock().defaultBlockState().getLightEmission() : 0);
	}

	void tiefeInDerMitte(double tiefe) {
		setze("centerDepthSmooth", naehere(-1004, tiefe, plan.fest("centerDepthHalflife", 1) * 0.1, true));
	}

	void schreibe(Umbau.Ergebnis bau, int abschnitt, boolean gelaende, long ziel) {
		MemoryUtil.memSet(ziel, 0, bau.groesse());
		for (Map.Entry<String, Umbau.Wert> e : bau.werte().entrySet()) {
			Umbau.Wert w = e.getValue();
			long ort = ziel + w.ort();
			String name = e.getKey();
			if (name.equals("renderStage")) MemoryUtil.memPutInt(ort, abschnitt);
			else if (name.equals("entityId") || name.equals("blockEntityId") || name.equals("currentRenderedItemId")) MemoryUtil.memPutInt(ort, 0);
			else if (gelaende || !name.equals("atlasSize")) lege(ort, w.typ(), wert(name));
		}
	}

	private static void lege(long ort, String typ, double[] w) {
		if (typ.equals("mat3")) {
			for (int s = 0; s < 3; s++) for (int z = 0; z < 3; z++) MemoryUtil.memPutFloat(ort + s * 16L + z * 4L, w.length == 16 ? (float) w[s * 4 + z] : 0);
			return;
		}
		int n = switch (typ) {
			case "mat4" -> 16;
			case "float", "int", "uint", "bool" -> 1;
			default -> typ.charAt(typ.length() - 1) - '0';
		};
		boolean ganz = typ.startsWith("i") || typ.startsWith("u") || typ.startsWith("b");
		for (int i = 0; i < n && i < w.length; i++) {
			if (ganz) MemoryUtil.memPutInt(ort + i * 4L, (int) w[i]);
			else MemoryUtil.memPutFloat(ort + i * 4L, (float) w[i]);
		}
	}
}
