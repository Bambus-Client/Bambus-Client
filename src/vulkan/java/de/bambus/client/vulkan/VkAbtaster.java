package de.bambus.client.vulkan;

import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkSamplerCreateInfo;

import java.nio.LongBuffer;
import java.util.OptionalDouble;

final class VkAbtaster extends GpuSampler {

	private static final float OHNE_GRENZE = 1000;

	private final VkGeraet geraet;
	private final AddressMode u, v;
	private final FilterMode klein, gross;
	private final int anisotropie;
	private final OptionalDouble maxLod;
	final long vk;
	private boolean zu;

	VkAbtaster(VkGeraet geraet, AddressMode u, AddressMode v, FilterMode klein, FilterMode gross, int anisotropie, OptionalDouble maxLod) {
		this.geraet = geraet;
		this.u = u;
		this.v = v;
		this.klein = klein;
		this.gross = gross;
		this.anisotropie = anisotropie;
		this.maxLod = maxLod;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkSamplerCreateInfo info = VkSamplerCreateInfo.calloc(stack).sType$Default()
					.minFilter(filter(klein)).magFilter(filter(gross)).mipmapMode(VK10.VK_SAMPLER_MIPMAP_MODE_LINEAR)
					.addressModeU(rand(u)).addressModeV(rand(v)).addressModeW(VK10.VK_SAMPLER_ADDRESS_MODE_REPEAT)
					.anisotropyEnable(anisotropie > 1).maxAnisotropy(anisotropie)
					.minLod(0).maxLod(maxLod.isPresent() ? (float) maxLod.getAsDouble() : OHNE_GRENZE);
			LongBuffer p = stack.mallocLong(1);
			VkFehler.pruefe(VK10.vkCreateSampler(geraet.vk, info, null, p), "Abtaster");
			vk = p.get(0);
		}
	}

	private static int filter(FilterMode f) {
		return f == FilterMode.NEAREST ? VK10.VK_FILTER_NEAREST : VK10.VK_FILTER_LINEAR;
	}

	private static int rand(AddressMode a) {
		return a == AddressMode.REPEAT ? VK10.VK_SAMPLER_ADDRESS_MODE_REPEAT : VK10.VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
	}

	@Override
	public AddressMode getAddressModeU() {
		return u;
	}

	@Override
	public AddressMode getAddressModeV() {
		return v;
	}

	@Override
	public FilterMode getMinFilter() {
		return klein;
	}

	@Override
	public FilterMode getMagFilter() {
		return gross;
	}

	@Override
	public int getMaxAnisotropy() {
		return anisotropie;
	}

	@Override
	public OptionalDouble getMaxLod() {
		return maxLod;
	}

	@Override
	public void close() {
		if (zu) return;
		zu = true;
		geraet.spaeter(() -> VK10.vkDestroySampler(geraet.vk, vk, null));
	}
}
