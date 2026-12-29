package de.bambus.client.vulkan;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.KHRPushDescriptor;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkDescriptorBufferInfo;
import org.lwjgl.vulkan.VkDescriptorImageInfo;
import org.lwjgl.vulkan.VkWriteDescriptorSet;

import java.nio.LongBuffer;
import java.util.Map;

final class VkBindungen {

	static final int MAX = 32;

	private final VkGeraet geraet;
	private final VkWriteDescriptorSet.Buffer schreiben = VkWriteDescriptorSet.calloc(MAX);
	private final VkDescriptorBufferInfo.Buffer puffer = VkDescriptorBufferInfo.calloc(MAX);
	private final VkDescriptorImageInfo.Buffer bilder = VkDescriptorImageInfo.calloc(MAX);
	private final LongBuffer texel = MemoryUtil.memCallocLong(MAX);
	private int n;

	VkBindungen(VkGeraet geraet) {
		this.geraet = geraet;
		for (int i = 0; i < MAX; i++) schreiben.get(i).sType$Default().descriptorCount(1);
	}

	static int art(VkShader.Bindung b) {
		return switch (b.art()) {
			case SPEICHER -> VK10.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
			case BLOCK -> VK10.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER;
			case TEXEL -> VK10.VK_DESCRIPTOR_TYPE_UNIFORM_TEXEL_BUFFER;
			case TEXTUR -> VK10.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
		};
	}

	private static VkDurchgang.Bild bild(VkShader.Bindung b, Map<String, VkDurchgang.Bild> bilder) {
		VkDurchgang.Bild d = bilder.get(b.name());
		return d == null || d.sicht().isClosed() || d.sicht().textur.wuerfel() != b.wuerfel() ? null : d;
	}

	void lesbar(VkRohr rohr, long schmutz, Map<String, VkDurchgang.Bild> alle) {
		for (int i = 0; i < rohr.bindungen.length; i++) {
			if ((schmutz & 1L << i) == 0 || rohr.bindungen[i].art() != VkShader.Art.TEXTUR) continue;
			VkDurchgang.Bild d = bild(rohr.bindungen[i], alle);
			if (d != null) geraet.befehle.lesbar(d.sicht().textur);
		}
	}

	void schreibe(VkRohr rohr, long schmutz, Map<String, GpuBufferSlice> uniforms, Map<String, VkDurchgang.Bild> alle) {
		for (int i = 0; i < rohr.bindungen.length; i++) {
			if ((schmutz & 1L << i) == 0) continue;
			VkShader.Bindung b = rohr.bindungen[i];
			switch (b.art()) {
				case TEXTUR -> {
					VkDurchgang.Bild d = bild(b, alle);
					if (d == null) leeresBild(i, b.wuerfel());
					else bild(i, d.sicht().vk, d.abtaster().vk, d.sicht().textur.lage);
				}
				case BLOCK -> block(i, uniforms.get(b.name()));
				case SPEICHER -> throw new IllegalStateException(b.name());
				case TEXEL -> texel(i, uniforms.get(b.name()), rohr.texelFormate[i]);
			}
		}
		sende(rohr);
	}

	private long naechste(int platz, int art) {
		return schreiben.get(n).dstBinding(platz).descriptorType(art).address();
	}

	void leeresBild(int platz, boolean wuerfel) {
		bild(platz, (wuerfel ? geraet.leererWuerfel : geraet.leeresBild).vk, geraet.leererAbtaster.vk, VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
	}

	void bild(int platz, long sicht, long abtaster, int lage) {
		bilder.get(n).set(abtaster, sicht, lage);
		VkWriteDescriptorSet.npImageInfo(naechste(platz, VK10.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER), bilder.slice(n, 1));
		n++;
	}

	void block(int platz, GpuBufferSlice s) {
		VkPuffer p = s == null || s.buffer().isClosed() ? geraet.leer : (VkPuffer) s.buffer();
		p.gelesen = geraet.befehle.rahmen().id;
		if (p == geraet.leer) puffer(platz, VK10.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, p.vk, 0, p.size());
		else puffer(platz, VK10.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, p.vk, p.versatz + s.offset(), Math.min(s.length(), geraet.maxUniform));
	}

	void texel(int platz, GpuBufferSlice s, int format) {
		VkPuffer p = s == null || s.buffer().isClosed() ? geraet.leer : (VkPuffer) s.buffer();
		p.gelesen = geraet.befehle.rahmen().id;
		texel.put(n, p.texelSicht(format == 0 ? VK10.VK_FORMAT_R8_SINT : format));
		VkWriteDescriptorSet.npTexelBufferView(naechste(platz, VK10.VK_DESCRIPTOR_TYPE_UNIFORM_TEXEL_BUFFER), texel.slice(n, 1));
		n++;
	}

	void puffer(int platz, int art, long vk, long versatz, long laenge) {
		puffer.get(n).set(vk, versatz, laenge);
		VkWriteDescriptorSet.npBufferInfo(naechste(platz, art), puffer.slice(n, 1));
		n++;
	}

	void sende(VkRohr rohr) {
		if (n > 0) KHRPushDescriptor.nvkCmdPushDescriptorSetKHR(geraet.befehle.cb(), VK10.VK_PIPELINE_BIND_POINT_GRAPHICS, rohr.aufbau, 0, n, schreiben.address());
		n = 0;
	}

	void schliesse() {
		schreiben.free();
		puffer.free();
		bilder.free();
		MemoryUtil.memFree(texel);
	}
}
