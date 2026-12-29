package de.bambus.client.vulkan;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.KHRPushDescriptor;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkComputePipelineCreateInfo;
import org.lwjgl.vulkan.VkDescriptorBufferInfo;
import org.lwjgl.vulkan.VkDescriptorImageInfo;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkPipelineLayoutCreateInfo;
import org.lwjgl.vulkan.VkPushConstantRange;
import org.lwjgl.vulkan.VkWriteDescriptorSet;

import java.nio.LongBuffer;

final class VkRechner {

	static final int SPEICHER = VK10.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, BLOCK = VK10.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER,
			BILD = VK10.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, ZIEL = VK10.VK_DESCRIPTOR_TYPE_STORAGE_IMAGE;

	private final VkGeraet geraet;
	private final long satz, aufbau, rohr;
	private final int zahlen;
	private final VkWriteDescriptorSet.Buffer schreiben;
	private final VkDescriptorBufferInfo.Buffer puffer;
	private final VkDescriptorImageInfo.Buffer bilder;

	VkRechner(VkGeraet geraet, String name, String quelle, int zahlen, int... arten) {
		this.geraet = geraet;
		this.zahlen = zahlen;
		schreiben = VkWriteDescriptorSet.calloc(arten.length);
		puffer = VkDescriptorBufferInfo.calloc(arten.length);
		bilder = VkDescriptorImageInfo.calloc(arten.length);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkDescriptorSetLayoutBinding.Buffer alle = VkDescriptorSetLayoutBinding.calloc(arten.length, stack);
			for (int i = 0; i < arten.length; i++) {
				alle.get(i).binding(i).descriptorType(arten[i]).descriptorCount(1).stageFlags(VK10.VK_SHADER_STAGE_COMPUTE_BIT);
				VkWriteDescriptorSet w = schreiben.get(i).sType$Default().dstBinding(i).descriptorType(arten[i]).descriptorCount(1);
				if (arten[i] == SPEICHER || arten[i] == BLOCK) VkWriteDescriptorSet.npBufferInfo(w.address(), puffer.slice(i, 1));
				else VkWriteDescriptorSet.npImageInfo(w.address(), bilder.slice(i, 1));
			}
			LongBuffer p = stack.mallocLong(1);
			VkFehler.pruefe(VK10.vkCreateDescriptorSetLayout(geraet.vk, VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default()
					.flags(KHRPushDescriptor.VK_DESCRIPTOR_SET_LAYOUT_CREATE_PUSH_DESCRIPTOR_BIT_KHR).pBindings(alle), null, p), name);
			satz = p.get(0);
			VkPipelineLayoutCreateInfo info = VkPipelineLayoutCreateInfo.calloc(stack).sType$Default().pSetLayouts(stack.longs(satz));
			if (zahlen > 0) info.pPushConstantRanges(VkPushConstantRange.calloc(1, stack).stageFlags(VK10.VK_SHADER_STAGE_COMPUTE_BIT).size(zahlen * 4));
			VkFehler.pruefe(VK10.vkCreatePipelineLayout(geraet.vk, info, null, p), name);
			aufbau = p.get(0);
			long modul = geraet.modul(quelle, VkShader.Stufe.RECHNEN, name);
			try {
				VkComputePipelineCreateInfo.Buffer r = VkComputePipelineCreateInfo.calloc(1, stack).sType$Default().layout(aufbau).basePipelineIndex(-1);
				r.stage().sType$Default().stage(VK10.VK_SHADER_STAGE_COMPUTE_BIT).module(modul).pName(stack.UTF8("main"));
				VkFehler.pruefe(VK10.vkCreateComputePipelines(geraet.vk, geraet.zwischenspeicher, r, null, p), name);
				rohr = p.get(0);
			} finally {
				VK10.vkDestroyShaderModule(geraet.vk, modul, null);
			}
		}
	}

	VkRechner puffer(int platz, long vk, long versatz, long groesse) {
		puffer.get(platz).set(vk, versatz, groesse);
		return this;
	}

	VkRechner puffer(int platz, GpuBufferSlice s) {
		VkPuffer p = (VkPuffer) s.buffer();
		p.gelesen = geraet.befehle.rahmen().id;
		return puffer(platz, p.vk, p.versatz + s.offset(), s.length());
	}

	VkRechner bild(int platz, long sicht, int lage) {
		bilder.get(platz).set(geraet.leererAbtaster.vk, sicht, lage);
		return this;
	}

	void rufe(VkCommandBuffer cb, int x, int y, int... werte) {
		if (werte.length != zahlen) throw new IllegalArgumentException("Falsche Zahl von Werten");
		VK10.vkCmdBindPipeline(cb, VK10.VK_PIPELINE_BIND_POINT_COMPUTE, rohr);
		KHRPushDescriptor.vkCmdPushDescriptorSetKHR(cb, VK10.VK_PIPELINE_BIND_POINT_COMPUTE, aufbau, 0, schreiben);
		if (zahlen > 0) VK10.vkCmdPushConstants(cb, aufbau, VK10.VK_SHADER_STAGE_COMPUTE_BIT, 0, werte);
		VK10.vkCmdDispatch(cb, x, y, 1);
	}

	void schliesse() {
		VK10.vkDestroyPipeline(geraet.vk, rohr, null);
		VK10.vkDestroyPipelineLayout(geraet.vk, aufbau, null);
		VK10.vkDestroyDescriptorSetLayout(geraet.vk, satz, null);
		schreiben.free();
		puffer.free();
		bilder.free();
	}
}
