package de.bambus.client.vulkan;

import com.mojang.blaze3d.textures.GpuTextureView;
import org.lwjgl.vulkan.VK10;

final class VkAnsicht extends GpuTextureView {

	final VkTextur textur;
	final long vk;
	private long ziel;
	private boolean zu;

	VkAnsicht(VkTextur textur, int stufe, int stufen) {
		super(textur, stufe, stufen);
		this.textur = textur;
		vk = textur.sicht(stufe, stufen, textur.wuerfel());
		textur.neueSicht();
	}

	long ziel() {
		if (baseMipLevel() == 0) return textur.ziel();
		if (ziel == 0) ziel = mipLevels() == 1 && !textur.wuerfel() ? vk : textur.sicht(baseMipLevel(), 1, false);
		return ziel;
	}

	@Override
	public void close() {
		if (zu) return;
		zu = true;
		VkGeraet g = textur.geraet;
		long a = vk, b = ziel;
		g.spaeter(() -> {
			VK10.vkDestroyImageView(g.vk, a, null);
			if (b != 0 && b != a) VK10.vkDestroyImageView(g.vk, b, null);
		});
		textur.sichtWeg();
	}

	@Override
	public boolean isClosed() {
		return zu;
	}
}
