package de.bambus.client.vulkan;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkImageCreateInfo;
import org.lwjgl.vulkan.VkImageViewCreateInfo;

import java.nio.LongBuffer;

final class VkBild {

	private final VkGeraet geraet;
	final long vk, ganz;
	final int format, breite, hoehe;
	final long[] stufen;
	int lage = VK10.VK_IMAGE_LAYOUT_UNDEFINED;
	private final long speicher;

	VkBild(VkGeraet geraet, int format, int breite, int hoehe, int stufen, int nutzung) {
		this(geraet, format, breite, hoehe, stufen, nutzung, false);
	}

	VkBild(VkGeraet geraet, int format, int breite, int hoehe, int stufen, int nutzung, boolean deckend) {
		this.geraet = geraet;
		this.format = format;
		this.breite = breite;
		this.hoehe = hoehe;
		this.stufen = new long[stufen];
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkImageCreateInfo info = VkImageCreateInfo.calloc(stack).sType$Default().imageType(VK10.VK_IMAGE_TYPE_2D).format(format)
					.mipLevels(stufen).arrayLayers(1).samples(VK10.VK_SAMPLE_COUNT_1_BIT).tiling(VK10.VK_IMAGE_TILING_OPTIMAL)
					.usage(nutzung).sharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE).initialLayout(VK10.VK_IMAGE_LAYOUT_UNDEFINED);
			info.extent().set(breite, hoehe, 1);
			LongBuffer b = stack.mallocLong(1);
			PointerBuffer s = stack.mallocPointer(1);
			geraet.speicher.bild(info, b, s);
			vk = b.get(0);
			speicher = s.get(0);
		}
		ganz = sicht(0, stufen, deckend);
		for (int i = 0; i < stufen; i++) this.stufen[i] = sicht(i, 1, false);
	}

	private long sicht(int stufe, int zahl, boolean deckend) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkImageViewCreateInfo info = VkImageViewCreateInfo.calloc(stack).sType$Default().image(vk).format(format).viewType(VK10.VK_IMAGE_VIEW_TYPE_2D);
			info.subresourceRange().set(VK10.VK_IMAGE_ASPECT_COLOR_BIT, stufe, zahl, 0, 1);
			if (deckend) info.components().a(VK10.VK_COMPONENT_SWIZZLE_ONE);
			LongBuffer p = stack.mallocLong(1);
			VkFehler.pruefe(VK10.vkCreateImageView(geraet.vk, info, null, p), "Bild-Sicht");
			return p.get(0);
		}
	}

	void lege(VkCommandBuffer cb, int neu) {
		if (lage != neu) legeNeu(cb, neu);
	}

	void legeNeu(VkCommandBuffer cb, int neu) {
		VkBefehle.bildSchranke(cb, vk, VK10.VK_IMAGE_ASPECT_COLOR_BIT, lage, neu, VkBefehle.stufe(lage), VkBefehle.zugriff(lage), VkBefehle.stufe(neu), VkBefehle.zugriff(neu));
		lage = neu;
	}

	void schliesse() {
		geraet.spaeter(() -> {
			for (long s : stufen) VK10.vkDestroyImageView(geraet.vk, s, null);
			VK10.vkDestroyImageView(geraet.vk, ganz, null);
			geraet.speicher.gibBildFrei(vk, speicher);
		});
	}
}
