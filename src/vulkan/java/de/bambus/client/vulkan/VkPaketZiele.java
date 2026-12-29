package de.bambus.client.vulkan;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkImageMemoryBarrier;
import org.lwjgl.vulkan.VkSamplerCreateInfo;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

final class VkPaketZiele {

	private static final int FARBZIEL = VK10.VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK10.VK_IMAGE_USAGE_SAMPLED_BIT | VK10.VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK10.VK_IMAGE_USAGE_TRANSFER_DST_BIT;
	private static final int TIEFZIEL = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT;
	private static final float OHNE_GRENZE = 1000;
	private static final String[] ALTE_NAMEN = {"gcolor", "gdepth", "gnormal", "composite", "gaux1", "gaux2", "gaux3", "gaux4"};

	record Eigenes(VkTextur textur, VkAnsicht sicht, long abtaster) {
	}

	private final VkGeraet geraet;
	private final VkPlan plan;
	private final Map<Integer, VkBild[]> farben = new HashMap<>();
	private final Map<Integer, Boolean> loeschen = new HashMap<>();
	private final Map<Integer, Long> abtaster = new HashMap<>();
	private final Map<String, Eigenes> eigene = new HashMap<>();
	private final Eigenes rauschen, normale, glanz;
	final Eigenes weiss;
	final VkBild[] schattenFarben = new VkBild[2];
	final VkTextur schattenTiefe, schattenTiefeFest;
	final VkAnsicht[] schattenSicht = new VkAnsicht[2];
	VkTextur ohneWasser, ohneHand;
	VkAnsicht ohneWasserSicht, ohneHandSicht;
	private int breite, hoehe;
	long stand;

	VkPaketZiele(VkGeraet geraet, VkPlan plan) {
		this.geraet = geraet;
		this.plan = plan;
		for (int i : plan.bilder) {
			String n = "colortex" + i, alt = i < ALTE_NAMEN.length ? ALTE_NAMEN[i] : n;
			loeschen.put(i, plan.fest(n + "Clear", plan.fest(alt + "Clear", true)));
		}
		rauschen = rauschen();
		normale = einfarbig(0xff, 0x80, 0x80, 0xff);
		glanz = einfarbig(0, 0, 0, 0);
		weiss = einfarbig(0xff, 0xff, 0xff, 0xff);
		int n = plan.hatSchatten() ? (int) Math.max(16, Math.min(geraet.getMaxTextureSize(), plan.fest("shadowMapResolution", 1024))) : 1;
		schattenTiefe = tiefe(n, n);
		schattenTiefeFest = tiefe(n, n);
		schattenSicht[0] = new VkAnsicht(schattenTiefe, 0, 1);
		schattenSicht[1] = new VkAnsicht(schattenTiefeFest, 0, 1);
		if (plan.schattenFarbe) for (int i = 0; i < 2; i++) schattenFarben[i] = bild("shadowcolor" + i, "shadowcolor" + i, n, n);
		leereSchatten();
		geraet.befehle.loesche(schattenTiefeFest, 0, 1);
		eigeneBilder();
	}

	private VkTextur tiefe(int b, int h) {
		return new VkTextur(geraet, TIEFZIEL, "Tiefe", TextureFormat.DEPTH32, b, h, 1, 1);
	}

	private Eigenes einfarbig(int r, int g, int b, int a) {
		ByteBuffer d = MemoryUtil.memAlloc(4).put(0, (byte) b).put(1, (byte) g).put(2, (byte) r).put(3, (byte) a);
		Eigenes e = lade(d, 1, 1, NativeImage.Format.RGBA, abtaster(false, false, true, false));
		MemoryUtil.memFree(d);
		return e;
	}

	private Eigenes lade(ByteBuffer daten, int b, int h, NativeImage.Format art, long wie) {
		VkTextur t = new VkTextur(geraet, TIEFZIEL & ~GpuTexture.USAGE_RENDER_ATTACHMENT, "Shaderbild", TextureFormat.RGBA8, b, h, 1, 1);
		geraet.befehle.writeToTexture(t, daten, art, 0, 0, 0, 0, b, h);
		return new Eigenes(t, new VkAnsicht(t, 0, 1), wie);
	}

	private Eigenes rauschen() {
		String pfad = plan.eigenschaft("texture.noise");
		if (pfad != null) {
			Eigenes e = bild(pfad);
			if (e != null) return e;
		}
		int n = (int) Math.max(1, Math.min(4096, plan.fest("noiseTextureResolution", 256)));
		byte[] b = new byte[n * n * 4];
		new Random(0).nextBytes(b);
		ByteBuffer d = MemoryUtil.memAlloc(b.length).put(b).flip();
		Eigenes e = lade(d, n, n, NativeImage.Format.RGBA, abtaster(true, false, true, false));
		MemoryUtil.memFree(d);
		return e;
	}

	private Eigenes bild(String pfad) {
		byte[] daten = plan.paket.datei(pfad.split("\\s+")[0]);
		if (daten == null || !pfad.toLowerCase(Locale.ROOT).endsWith(".png")) return null;
		String dazu = plan.paket.text(pfad + ".mcmeta");
		boolean glatt = dazu != null && dazu.matches("(?s).*\"blur\"\\s*:\\s*true.*"), rand = dazu != null && dazu.matches("(?s).*\"clamp\"\\s*:\\s*true.*");
		try (NativeImage b = NativeImage.read(daten)) {
			VkTextur t = new VkTextur(geraet, TIEFZIEL & ~GpuTexture.USAGE_RENDER_ATTACHMENT, pfad, TextureFormat.RGBA8, b.getWidth(), b.getHeight(), 1, 1);
			geraet.befehle.writeToTexture(t, b);
			return new Eigenes(t, new VkAnsicht(t, 0, 1), abtaster(glatt, false, !rand, false));
		} catch (IOException e) {
			VkGeraet.LOG.warn("[Bambus Vulkan] {}: Bild {} geht nicht: {}", plan.paket.name, pfad, e.getMessage());
			return null;
		}
	}

	private void eigeneBilder() {
		plan.paket.eigenschaften.forEach((name, wert) -> {
			String[] t = name.split("\\.");
			if (t.length < 3 || !t[0].equals("texture")) return;
			Eigenes e = bild(wert);
			if (e != null) eigene.put(t[1] + "." + kennung(t[2]), e);
		});
	}

	private static String kennung(String name) {
		int n = nummer(name);
		return n < 0 ? name : "colortex" + n;
	}

	static int nummer(String name) {
		if (name.startsWith("colortex") && name.length() > 8 && Character.isDigit(name.charAt(8))) return Integer.parseInt(name.substring(8));
		for (int i = 0; i < ALTE_NAMEN.length; i++) if (ALTE_NAMEN[i].equals(name)) return i;
		return -1;
	}

	Eigenes eigenes(String stufe, String name) {
		Eigenes e = eigene.get(stufe + "." + kennung(name));
		if (e != null) return e;
		return name.equals("noisetex") ? rauschen : name.equals("normals") ? normale : name.equals("specular") ? glanz : null;
	}

	private static int format(String f) {
		return switch (f) {
			case "R8" -> VK10.VK_FORMAT_R8_UNORM;
			case "RG8" -> VK10.VK_FORMAT_R8G8_UNORM;
			case "R8_SNORM" -> VK10.VK_FORMAT_R8_SNORM;
			case "RG8_SNORM" -> VK10.VK_FORMAT_R8G8_SNORM;
			case "RGB8_SNORM", "RGBA8_SNORM" -> VK10.VK_FORMAT_R8G8B8A8_SNORM;
			case "R16" -> VK10.VK_FORMAT_R16_UNORM;
			case "RG16" -> VK10.VK_FORMAT_R16G16_UNORM;
			case "RGB16", "RGBA16" -> VK10.VK_FORMAT_R16G16B16A16_UNORM;
			case "R16_SNORM" -> VK10.VK_FORMAT_R16_SNORM;
			case "RG16_SNORM" -> VK10.VK_FORMAT_R16G16_SNORM;
			case "RGB16_SNORM", "RGBA16_SNORM" -> VK10.VK_FORMAT_R16G16B16A16_SNORM;
			case "R16F" -> VK10.VK_FORMAT_R16_SFLOAT;
			case "RG16F" -> VK10.VK_FORMAT_R16G16_SFLOAT;
			case "RGB16F", "RGBA16F", "RGB9_E5" -> VK10.VK_FORMAT_R16G16B16A16_SFLOAT;
			case "R32F" -> VK10.VK_FORMAT_R32_SFLOAT;
			case "RG32F" -> VK10.VK_FORMAT_R32G32_SFLOAT;
			case "RGB32F", "RGBA32F" -> VK10.VK_FORMAT_R32G32B32A32_SFLOAT;
			case "RGB10_A2" -> VK10.VK_FORMAT_A2B10G10R10_UNORM_PACK32;
			case "R11F_G11F_B10F" -> VK10.VK_FORMAT_B10G11R11_UFLOAT_PACK32;
			case "R8UI", "R32UI", "RG32UI", "RGBA32UI", "RGBA16UI", "RGBA8UI", "R8I", "R32I", "RGBA32I" -> throw new IllegalArgumentException("Ganzzahl-Bilder gehen noch nicht: " + f);
			default -> VK10.VK_FORMAT_R8G8B8A8_UNORM;
		};
	}

	private VkBild bild(String name, String alt, int b, int h) {
		String f = plan.fest(name + "Format");
		if (f == null) f = plan.fest(alt + "Format");
		if (f == null) f = "RGBA8";
		int art = format(f), noetig = VK10.VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT | VK10.VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT | VK10.VK_FORMAT_FEATURE_BLIT_SRC_BIT | VK10.VK_FORMAT_FEATURE_BLIT_DST_BIT;
		if (!geraet.kann(art, noetig)) art = VK10.VK_FORMAT_R16G16B16A16_SFLOAT;
		int stufen = 32 - Integer.numberOfLeadingZeros(Math.max(b, h));
		return new VkBild(geraet, art, b, h, stufen, FARBZIEL, f.startsWith("RGB") && !f.startsWith("RGBA") && !f.equals("RGB10_A2") || f.startsWith("R11"));
	}

	private int groesse(String s, int ganz) {
		String wert = s;
		for (int i = 0; i < 4 && plan.paket.optionen.containsKey(wert); i++) wert = plan.paket.wert(wert);
		double d = Double.parseDouble(wert);
		return Math.max(1, (int) (s.contains(".") || d <= 4 ? Math.ceil(d * ganz) : d));
	}

	boolean passeAn(int b, int h) {
		if (b == breite && h == hoehe) return false;
		breite = b;
		hoehe = h;
		stand++;
		farben.values().forEach(p -> {
			for (VkBild x : p) x.schliesse();
		});
		farben.clear();
		schliesse(ohneWasser, ohneWasserSicht);
		schliesse(ohneHand, ohneHandSicht);
		ohneWasser = tiefe(b, h);
		ohneHand = tiefe(b, h);
		ohneWasserSicht = new VkAnsicht(ohneWasser, 0, 1);
		ohneHandSicht = new VkAnsicht(ohneHand, 0, 1);
		for (int i : plan.bilder) {
			String n = "colortex" + i, alt = i < ALTE_NAMEN.length ? ALTE_NAMEN[i] : n, g = plan.eigenschaft("size.buffer." + n);
			if (g == null) g = plan.eigenschaft("size.buffer." + alt);
			int bb = b, hh = h;
			if (g != null) {
				String[] t = g.split("\\s+");
				bb = groesse(t[0], b);
				hh = groesse(t[t.length - 1], h);
			}
			VkBild[] paar = {bild(n, alt, bb, hh), bild(n, alt, bb, hh)};
			for (VkBild x : paar) geraet.befehle.fuelle(x, 0, 0, 0, 0);
			farben.put(i, paar);
		}
		return true;
	}

	private static void schliesse(VkTextur t, VkAnsicht a) {
		if (t == null) return;
		a.close();
		t.close();
	}

	VkBild vorne(int i) {
		VkBild[] p = farben.get(i);
		return p == null ? null : p[0];
	}

	VkBild hinten(int i) {
		VkBild[] p = farben.get(i);
		return p == null ? null : p[1];
	}

	void tausche(int i) {
		VkBild[] p = farben.get(i);
		VkBild a = p[0];
		p[0] = p[1];
		p[1] = a;
		stand++;
	}

	void leere(double[] nebel) {
		for (int i : plan.bilder) {
			if (!loeschen.get(i)) continue;
			double[] w = wert(plan.fest("colortex" + i + "ClearColor"));
			if (w == null && i < ALTE_NAMEN.length) w = wert(plan.fest(ALTE_NAMEN[i] + "ClearColor"));
			if (w == null) w = i == 0 ? new double[]{nebel[0], nebel[1], nebel[2], 1} : i == 1 ? new double[]{1, 1, 1, 1} : new double[4];
			geraet.befehle.fuelle(vorne(i), (float) w[0], (float) w[1], (float) w[2], (float) w[3]);
		}
	}

	private static double[] wert(String s) {
		if (s == null || !s.startsWith("vec4")) return null;
		String[] t = s.substring(s.indexOf('(') + 1, s.lastIndexOf(')')).split(",");
		double[] w = new double[4];
		try {
			for (int i = 0; i < 4; i++) w[i] = Double.parseDouble(t[Math.min(i, t.length - 1)].strip().replaceAll("[fF]$", ""));
			return w;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	void leereSchatten() {
		for (int i = 0; i < 2; i++) {
			if (schattenFarben[i] == null) continue;
			double[] w = wert(plan.fest("shadowcolor" + i + "ClearColor"));
			if (w == null) w = new double[]{1, 1, 1, 1};
			geraet.befehle.fuelle(schattenFarben[i], (float) w[0], (float) w[1], (float) w[2], (float) w[3]);
		}
		geraet.befehle.loesche(schattenTiefe, 0, 1);
	}

	long abtaster(boolean weich, boolean stufen, boolean wiederholen, boolean vergleich) {
		int k = (weich ? 1 : 0) | (stufen ? 2 : 0) | (wiederholen ? 4 : 0) | (vergleich ? 8 : 0);
		return abtaster.computeIfAbsent(k, n -> {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				int filter = weich ? VK10.VK_FILTER_LINEAR : VK10.VK_FILTER_NEAREST;
				int rand = wiederholen ? VK10.VK_SAMPLER_ADDRESS_MODE_REPEAT : VK10.VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
				VkSamplerCreateInfo info = VkSamplerCreateInfo.calloc(stack).sType$Default().minFilter(filter).magFilter(filter)
						.mipmapMode(stufen && weich ? VK10.VK_SAMPLER_MIPMAP_MODE_LINEAR : VK10.VK_SAMPLER_MIPMAP_MODE_NEAREST)
						.addressModeU(rand).addressModeV(rand).addressModeW(rand).maxAnisotropy(1).maxLod(stufen ? OHNE_GRENZE : 0)
						.compareEnable(vergleich).compareOp(VK10.VK_COMPARE_OP_LESS_OR_EQUAL);
				LongBuffer p = stack.mallocLong(1);
				VkFehler.pruefe(VK10.vkCreateSampler(geraet.vk, info, null, p), "Abtaster");
				return p.get(0);
			}
		});
	}

	void stufen(VkBild b) {
		VkCommandBuffer cb = geraet.befehle.frei();
		b.legeNeu(cb, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkImageMemoryBarrier.Buffer s = VkImageMemoryBarrier.calloc(1, stack).sType$Default().oldLayout(VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL)
					.newLayout(VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL).srcAccessMask(VK10.VK_ACCESS_TRANSFER_WRITE_BIT).dstAccessMask(VK10.VK_ACCESS_TRANSFER_READ_BIT)
					.srcQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED).image(b.vk);
			VkImageBlit.Buffer k = VkImageBlit.calloc(1, stack);
			boolean weich = geraet.kann(b.format, VK10.VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT);
			for (int i = 0; i < b.stufen.length; i++) {
				if (i > 0) {
					k.srcSubresource().set(VK10.VK_IMAGE_ASPECT_COLOR_BIT, i - 1, 0, 1);
					k.dstSubresource().set(VK10.VK_IMAGE_ASPECT_COLOR_BIT, i, 0, 1);
					k.srcOffsets(1).set(Math.max(1, b.breite >> i - 1), Math.max(1, b.hoehe >> i - 1), 1);
					k.dstOffsets(1).set(Math.max(1, b.breite >> i), Math.max(1, b.hoehe >> i), 1);
					VK10.vkCmdBlitImage(cb, b.vk, VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, b.vk, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, k,
							weich ? VK10.VK_FILTER_LINEAR : VK10.VK_FILTER_NEAREST);
				}
				s.subresourceRange().set(VK10.VK_IMAGE_ASPECT_COLOR_BIT, i, 1, 0, 1);
				VK10.vkCmdPipelineBarrier(cb, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, 0, null, null, s);
			}
		}
		b.lage = VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
	}

	void schliesse() {
		farben.values().forEach(p -> {
			for (VkBild x : p) x.schliesse();
		});
		farben.clear();
		for (VkBild b : schattenFarben) if (b != null) b.schliesse();
		schliesse(ohneWasser, ohneWasserSicht);
		schliesse(ohneHand, ohneHandSicht);
		schliesse(schattenTiefe, schattenSicht[0]);
		schliesse(schattenTiefeFest, schattenSicht[1]);
		for (Eigenes e : eigene.values()) schliesse(e.textur, e.sicht);
		for (Eigenes e : new Eigenes[]{rauschen, normale, glanz, weiss}) schliesse(e.textur, e.sicht);
		geraet.spaeter(() -> abtaster.values().forEach(s -> VK10.vkDestroySampler(geraet.vk, s, null)));
	}
}
