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
		int n = 0;
		for (int i = 0; i < rohr.bindungen.length; i++) {
			if ((schmutz & 1L << i) == 0) continue;
			VkShader.Bindung b = rohr.bindungen[i];
			VkWriteDescriptorSet w = schreiben.get(n).dstBinding(i).descriptorType(art(b));
			switch (b.art()) {
				case TEXTUR -> {
					VkDurchgang.Bild d = bild(b, alle);
					VkDescriptorImageInfo info = bilder.get(n);
					if (d == null) {
						info.set(geraet.leererAbtaster.vk, (b.wuerfel() ? geraet.leererWuerfel : geraet.leeresBild).vk, VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
					} else {
						info.set(d.abtaster().vk, d.sicht().vk, d.sicht().textur.lage);
					}
					VkWriteDescriptorSet.npImageInfo(w.address(), bilder.slice(n, 1));
				}
				case BLOCK -> {
					GpuBufferSlice s = uniforms.get(b.name());
					VkPuffer p = s == null || s.buffer().isClosed() ? geraet.leer : (VkPuffer) s.buffer();
					p.gelesen = geraet.befehle.rahmen().id;
					if (p == geraet.leer) puffer.get(n).set(p.vk, 0, p.size());
					else puffer.get(n).set(p.vk, p.versatz + s.offset(), Math.min(s.length(), geraet.maxUniform));
					VkWriteDescriptorSet.npBufferInfo(w.address(), puffer.slice(n, 1));
				}
				case TEXEL -> {
					GpuBufferSlice s = uniforms.get(b.name());
					VkPuffer p = s == null || s.buffer().isClosed() ? geraet.leer : (VkPuffer) s.buffer();
					p.gelesen = geraet.befehle.rahmen().id;
					texel.put(n, p.texelSicht(rohr.texelFormate[i] == 0 ? VK10.VK_FORMAT_R8_SINT : rohr.texelFormate[i]));
					VkWriteDescriptorSet.npTexelBufferView(w.address(), texel.slice(n, 1));
				}
			}
			n++;
		}
		if (n > 0) KHRPushDescriptor.nvkCmdPushDescriptorSetKHR(geraet.befehle.cb(), VK10.VK_PIPELINE_BIND_POINT_GRAPHICS, rohr.aufbau, 0, n, schreiben.address());
	}

	void schliesse() {
		schreiben.free();
		puffer.free();
		bilder.free();
		MemoryUtil.memFree(texel);
	}
}
