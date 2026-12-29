package de.bambus.client.vulkan;

import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkImageCreateInfo;
import org.lwjgl.vulkan.VkImageViewCreateInfo;

import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.List;

final class VkTextur extends GpuTexture {

	private static final int MAX_FLECKEN = 48;

	final VkGeraet geraet;
	final long vk, speicher;
	final int format, seite, ebenen;
	int lage = VK10.VK_IMAGE_LAYOUT_UNDEFINED;
	long genutzt;
	final List<int[]> flecken = new ArrayList<>();
	private int sichten;
	private long ziel;
	private boolean zu;

	VkTextur(VkGeraet geraet, int usage, String name, TextureFormat format, int breite, int hoehe, int ebenen, int stufen) {
		super(usage, name, format, breite, hoehe, ebenen, stufen);
		this.geraet = geraet;
		this.format = format(format);
		this.ebenen = ebenen;
		seite = format.hasDepthAspect() ? VK10.VK_IMAGE_ASPECT_DEPTH_BIT : VK10.VK_IMAGE_ASPECT_COLOR_BIT;
		int nutzung = VK10.VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK10.VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK10.VK_IMAGE_USAGE_SAMPLED_BIT;
		if ((usage & USAGE_RENDER_ATTACHMENT) != 0) {
			nutzung |= format.hasDepthAspect() ? VK10.VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT : VK10.VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkImageCreateInfo info = VkImageCreateInfo.calloc(stack).sType$Default()
					.flags(wuerfel() ? VK10.VK_IMAGE_CREATE_CUBE_COMPATIBLE_BIT : 0)
					.imageType(VK10.VK_IMAGE_TYPE_2D).format(this.format).mipLevels(stufen).arrayLayers(ebenen)
					.samples(VK10.VK_SAMPLE_COUNT_1_BIT).tiling(VK10.VK_IMAGE_TILING_OPTIMAL).usage(nutzung)
					.sharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE).initialLayout(VK10.VK_IMAGE_LAYOUT_UNDEFINED);
			info.extent().set(breite, hoehe, 1);
			LongBuffer b = stack.mallocLong(1);
			PointerBuffer s = stack.mallocPointer(1);
			geraet.speicher.bild(info, b, s);
			vk = b.get(0);
			speicher = s.get(0);
		}
	}

	static int format(TextureFormat f) {
		return switch (f) {
			case RGBA8 -> VK10.VK_FORMAT_R8G8B8A8_UNORM;
			case RED8 -> VK10.VK_FORMAT_R8_UNORM;
			case RED8I -> VK10.VK_FORMAT_R8_SINT;
			case DEPTH32 -> VK10.VK_FORMAT_D32_SFLOAT;
		};
	}

	boolean wuerfel() {
		return (usage() & USAGE_CUBEMAP_COMPATIBLE) != 0;
	}

	boolean trifft(int stufe, int ebene, int x, int y, int b, int h) {
		if (flecken.size() >= MAX_FLECKEN) return true;
		for (int[] f : flecken) {
			if (f[0] == stufe && f[1] == ebene && x < f[2] + f[4] && f[2] < x + b && y < f[3] + f[5] && f[3] < y + h) return true;
		}
		return false;
	}

	long sicht(int stufe, int stufen, boolean wuerfel) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkImageViewCreateInfo info = VkImageViewCreateInfo.calloc(stack).sType$Default().image(vk).format(format)
					.viewType(wuerfel ? VK10.VK_IMAGE_VIEW_TYPE_CUBE : VK10.VK_IMAGE_VIEW_TYPE_2D);
			info.subresourceRange().set(seite, stufe, stufen, 0, wuerfel ? ebenen : 1);
			LongBuffer p = stack.mallocLong(1);
			VkFehler.pruefe(VK10.vkCreateImageView(geraet.vk, info, null, p), "Textur-Sicht");
			return p.get(0);
		}
	}

	long ziel() {
		if (ziel == 0) ziel = sicht(0, 1, false);
		return ziel;
	}

	void neueSicht() {
		sichten++;
	}

	void sichtWeg() {
		sichten--;
		if (zu && sichten == 0) vernichte();
	}

	private void vernichte() {
		geraet.spaeter(() -> {
			if (ziel != 0) VK10.vkDestroyImageView(geraet.vk, ziel, null);
			geraet.speicher.gibBildFrei(vk, speicher);
		});
	}

	@Override
	public void close() {
		if (zu) return;
		zu = true;
		if (sichten == 0) vernichte();
	}

	@Override
	public boolean isClosed() {
		return zu;
	}
}
