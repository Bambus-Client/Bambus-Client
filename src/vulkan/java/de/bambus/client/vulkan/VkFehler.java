package de.bambus.client.vulkan;

import org.lwjgl.vulkan.VK10;

final class VkFehler extends RuntimeException {

	final int code;

	VkFehler(String was, int code) {
		super(code == 0 ? was : "Vulkan: " + was + " (" + code + ")");
		this.code = code;
	}

	static void pruefe(int code, String was) {
		if (code >= VK10.VK_SUCCESS) return;
		VkFehler f = new VkFehler(was, code);
		VkHaupt.scheitere(f);
		throw f;
	}
}
