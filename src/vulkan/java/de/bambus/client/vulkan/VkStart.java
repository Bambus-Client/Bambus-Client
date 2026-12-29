package de.bambus.client.vulkan;

import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;

final class VkStart {

	private VkStart() {
	}

	static VkGeraet oeffne(Path ordner) {
		VkKarte karte = new VkKarte(Boolean.getBoolean("bambus.vulkan.pruefen"), Boolean.getBoolean("bambus.vulkan.prozessor"));
		VkGeraet g = new VkGeraet(karte, ordner);
		GLFW.glfwDefaultWindowHints();
		GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_NO_API);
		GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
		long probe = GLFW.glfwCreateWindow(64, 64, "Minecraft", 0, 0);
		if (probe == 0) throw new VkFehler("Fenster lässt sich nicht öffnen", 0);
		try {
			VkFenster f = new VkFenster(g, probe);
			try {
				f.probiere();
			} finally {
				f.schliesse();
			}
		} finally {
			GLFW.glfwDestroyWindow(probe);
		}
		return g;
	}
}
