package de.bambus.client.vulkan;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVulkan;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.KHRSurface;
import org.lwjgl.vulkan.KHRSwapchain;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkPresentInfoKHR;
import org.lwjgl.vulkan.VkSemaphoreCreateInfo;
import org.lwjgl.vulkan.VkSurfaceCapabilitiesKHR;
import org.lwjgl.vulkan.VkSurfaceFormatKHR;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;

import java.nio.IntBuffer;
import java.nio.LongBuffer;

final class VkFenster {

	private static final int BILDER = 3, WARTER = BILDER + 1;

	private final VkGeraet geraet;
	private final long fenster, flaeche;
	private final long[] geholt = new long[WARTER];
	private long kette;
	private long[] bilder = {}, fertig = {};
	private int format, farbraum, breite, hoehe, platz, bild = -1;
	private boolean vsync = true, veraltet = true, gewartet;

	VkFenster(VkGeraet geraet, long fenster) {
		this.geraet = geraet;
		this.fenster = fenster;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer p = stack.mallocLong(1);
			VkFehler.pruefe(GLFWVulkan.glfwCreateWindowSurface(geraet.vk.getPhysicalDevice().getInstance(), fenster, null, p), "Fensterfläche");
			flaeche = p.get(0);
			IntBuffer kann = stack.mallocInt(1);
			VkFehler.pruefe(KHRSurface.vkGetPhysicalDeviceSurfaceSupportKHR(geraet.vk.getPhysicalDevice(), geraet.familie, flaeche, kann), "Fenster prüfen");
			if (kann.get(0) == 0) throw new VkFehler("Grafikkarte kann nicht in dieses Fenster zeichnen", 0);
		}
		waehleFormat();
		for (int i = 0; i < WARTER; i++) geholt[i] = semaphor();
	}

	private long semaphor() {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer p = stack.mallocLong(1);
			VkFehler.pruefe(VK10.vkCreateSemaphore(geraet.vk, VkSemaphoreCreateInfo.calloc(stack).sType$Default(), null, p), "Semaphor");
			return p.get(0);
		}
	}

	private void waehleFormat() {
		VkPhysicalDevice karte = geraet.vk.getPhysicalDevice();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			IntBuffer n = stack.mallocInt(1);
			VkFehler.pruefe(KHRSurface.vkGetPhysicalDeviceSurfaceFormatsKHR(karte, flaeche, n, null), "Bildformate");
			VkSurfaceFormatKHR.Buffer alle = VkSurfaceFormatKHR.malloc(n.get(0), stack);
			VkFehler.pruefe(KHRSurface.vkGetPhysicalDeviceSurfaceFormatsKHR(karte, flaeche, n, alle), "Bildformate");
			for (VkSurfaceFormatKHR f : alle) {
				if (f.colorSpace() != KHRSurface.VK_COLOR_SPACE_SRGB_NONLINEAR_KHR) continue;
				if (f.format() == VK10.VK_FORMAT_B8G8R8A8_UNORM || f.format() == VK10.VK_FORMAT_R8G8B8A8_UNORM || f.format() == VK10.VK_FORMAT_A8B8G8R8_UNORM_PACK32) {
					format = f.format();
					farbraum = f.colorSpace();
					return;
				}
			}
			throw new VkFehler("Kein passendes Bildformat", 0);
		}
	}

	void setzeVsync(boolean an) {
		if (vsync != an) veraltet = true;
		vsync = an;
	}

	private int anzeigeArt(MemoryStack stack) {
		if (vsync) return KHRSurface.VK_PRESENT_MODE_FIFO_KHR;
		IntBuffer n = stack.mallocInt(1);
		VkPhysicalDevice karte = geraet.vk.getPhysicalDevice();
		VkFehler.pruefe(KHRSurface.vkGetPhysicalDeviceSurfacePresentModesKHR(karte, flaeche, n, null), "Anzeigearten");
		IntBuffer arten = stack.mallocInt(n.get(0));
		VkFehler.pruefe(KHRSurface.vkGetPhysicalDeviceSurfacePresentModesKHR(karte, flaeche, n, arten), "Anzeigearten");
		boolean mailbox = false;
		while (arten.hasRemaining()) {
			int a = arten.get();
			if (a == KHRSurface.VK_PRESENT_MODE_IMMEDIATE_KHR) return a;
			mailbox |= a == KHRSurface.VK_PRESENT_MODE_MAILBOX_KHR;
		}
		return mailbox ? KHRSurface.VK_PRESENT_MODE_MAILBOX_KHR : KHRSurface.VK_PRESENT_MODE_FIFO_KHR;
	}

	private boolean erneuere() {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkSurfaceCapabilitiesKHR kann = VkSurfaceCapabilitiesKHR.malloc(stack);
			VkFehler.pruefe(KHRSurface.vkGetPhysicalDeviceSurfaceCapabilitiesKHR(geraet.vk.getPhysicalDevice(), flaeche, kann), "Fenstergröße");
			if ((kann.supportedUsageFlags() & VK10.VK_IMAGE_USAGE_TRANSFER_DST_BIT) == 0) throw new VkFehler("Fenster lässt keine Kopien zu", 0);
			int b = kann.currentExtent().width(), h = kann.currentExtent().height();
			if (b == -1) {
				IntBuffer pb = stack.mallocInt(1), ph = stack.mallocInt(1);
				GLFW.glfwGetFramebufferSize(fenster, pb, ph);
				b = Math.clamp(pb.get(0), kann.minImageExtent().width(), Math.max(1, kann.maxImageExtent().width()));
				h = Math.clamp(ph.get(0), kann.minImageExtent().height(), Math.max(1, kann.maxImageExtent().height()));
			}
			if (b == 0 || h == 0) return false;
			int anzahl = Math.max(BILDER, kann.minImageCount() + 1);
			if (kann.maxImageCount() > 0) anzahl = Math.min(anzahl, kann.maxImageCount());
			int deckt = (kann.supportedCompositeAlpha() & KHRSurface.VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR) != 0
					? KHRSurface.VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR : Integer.lowestOneBit(kann.supportedCompositeAlpha());

			VK10.vkDeviceWaitIdle(geraet.vk);
			VkSwapchainCreateInfoKHR info = VkSwapchainCreateInfoKHR.calloc(stack).sType$Default().surface(flaeche)
					.minImageCount(anzahl).imageFormat(format).imageColorSpace(farbraum).imageArrayLayers(1)
					.imageUsage(VK10.VK_IMAGE_USAGE_TRANSFER_DST_BIT).imageSharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE)
					.preTransform(kann.currentTransform()).compositeAlpha(deckt).presentMode(anzeigeArt(stack)).clipped(true).oldSwapchain(kette);
			info.imageExtent().set(b, h);
			LongBuffer p = stack.mallocLong(1);
			int r = KHRSwapchain.vkCreateSwapchainKHR(geraet.vk, info, null, p);
			loeseKette();
			VkFehler.pruefe(r, "Bildkette");
			kette = p.get(0);
			breite = b;
			hoehe = h;
			IntBuffer n = stack.mallocInt(1);
			VkFehler.pruefe(KHRSwapchain.vkGetSwapchainImagesKHR(geraet.vk, kette, n, null), "Kettenbilder");
			LongBuffer l = stack.mallocLong(n.get(0));
			VkFehler.pruefe(KHRSwapchain.vkGetSwapchainImagesKHR(geraet.vk, kette, n, l), "Kettenbilder");
			bilder = new long[n.get(0)];
			l.get(bilder);
			fertig = new long[bilder.length];
			for (int i = 0; i < fertig.length; i++) fertig[i] = semaphor();
			veraltet = false;
			return true;
		}
	}

	void probiere() {
		erneuere();
	}

	private void loeseKette() {
		if (kette == 0) return;
		for (long s : fertig) VK10.vkDestroySemaphore(geraet.vk, s, null);
		KHRSwapchain.vkDestroySwapchainKHR(geraet.vk, kette, null);
		kette = 0;
		fertig = new long[0];
	}

	private boolean groesseAnders() {
		Window w = Minecraft.getInstance().getWindow();
		if (w != null && w.getWidth() == breite && w.getHeight() == hoehe) return false;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			IntBuffer b = stack.mallocInt(1), h = stack.mallocInt(1);
			GLFW.glfwGetFramebufferSize(fenster, b, h);
			return b.get(0) > 0 && h.get(0) > 0 && (b.get(0) != breite || h.get(0) != hoehe);
		}
	}

	long hole() {
		if (bild >= 0) return bilder[bild];
		if (groesseAnders()) veraltet = true;
		for (int versuch = 0; versuch < 2; versuch++) {
			if (veraltet && !erneuere()) return 0;
			try (MemoryStack stack = MemoryStack.stackPush()) {
				IntBuffer p = stack.mallocInt(1);
				int r = KHRSwapchain.vkAcquireNextImageKHR(geraet.vk, kette, -1L, geholt[platz], 0, p);
				if (r == KHRSwapchain.VK_ERROR_OUT_OF_DATE_KHR) {
					veraltet = true;
					continue;
				}
				VkFehler.pruefe(r, "Nächstes Bild");
				if (r == KHRSwapchain.VK_SUBOPTIMAL_KHR) veraltet = true;
				bild = p.get(0);
				gewartet = false;
				return bilder[bild];
			}
		}
		return 0;
	}

	void zeichne(VkCommandBuffer cb, VkTextur t, long ziel) {
		VkBefehle.bildSchranke(cb, ziel, VK10.VK_IMAGE_ASPECT_COLOR_BIT, VK10.VK_IMAGE_LAYOUT_UNDEFINED, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
				VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, 0, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_ACCESS_TRANSFER_WRITE_BIT);
		int b = t.getWidth(0), h = t.getHeight(0);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkImageBlit.Buffer k = VkImageBlit.calloc(1, stack);
			k.srcSubresource().set(VK10.VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1);
			k.dstSubresource().set(VK10.VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1);
			k.srcOffsets(0).set(0, h, 0);
			k.srcOffsets(1).set(b, 0, 1);
			k.dstOffsets(1).set(breite, hoehe, 1);
			VK10.vkCmdBlitImage(cb, t.vk, t.lage, ziel, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, k,
					b == breite && h == hoehe ? VK10.VK_FILTER_NEAREST : VK10.VK_FILTER_LINEAR);
		}
		VkBefehle.bildSchranke(cb, ziel, VK10.VK_IMAGE_ASPECT_COLOR_BIT, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, KHRSwapchain.VK_IMAGE_LAYOUT_PRESENT_SRC_KHR,
				VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_ACCESS_TRANSFER_WRITE_BIT, VK10.VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, 0);
	}

	long warteAuf() {
		if (bild < 0 || gewartet) return 0;
		gewartet = true;
		return geholt[platz];
	}

	long melde() {
		return fertig[bild];
	}

	void zeige() {
		if (bild < 0) return;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkPresentInfoKHR info = VkPresentInfoKHR.calloc(stack).sType$Default().pWaitSemaphores(stack.longs(fertig[bild]))
					.swapchainCount(1).pSwapchains(stack.longs(kette)).pImageIndices(stack.ints(bild));
			int r = KHRSwapchain.vkQueuePresentKHR(geraet.schlange, info);
			if (r == KHRSwapchain.VK_ERROR_OUT_OF_DATE_KHR || r == KHRSwapchain.VK_SUBOPTIMAL_KHR) veraltet = true;
			else VkFehler.pruefe(r, "Anzeigen");
		}
		bild = -1;
		platz = (platz + 1) % WARTER;
	}

	void schliesse() {
		loeseKette();
		for (long s : geholt) VK10.vkDestroySemaphore(geraet.vk, s, null);
		KHRSurface.vkDestroySurfaceKHR(geraet.vk.getPhysicalDevice().getInstance(), flaeche, null);
	}
}
