package de.bambus.client.mods;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** Was der Neustart im {@link Hintergrund} mit den Fenstern der beiden Spiele macht. */
final class Fenster {

	private Fenster() {}

	/** Gilt für das nächste Fenster, das angelegt wird. */
	static void unsichtbarAnlegen() {
		GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
	}

	static void zeigen(Minecraft mc, int x, int y, int breite, int hoehe, boolean maximiert) {
		long f = mc.getWindow().handle();
		GLFW.glfwSetWindowSize(f, breite, hoehe);
		GLFW.glfwSetWindowPos(f, x, y);
		if (maximiert) GLFW.glfwMaximizeWindow(f);
		GLFW.glfwShowWindow(f);
		GLFW.glfwFocusWindow(f);
	}

	static void vollbild(Minecraft mc) {
		if (!mc.getWindow().isFullscreen()) mc.getWindow().toggleFullScreen();
	}

	static void verstecken(Minecraft mc) {
		GLFW.glfwHideWindow(mc.getWindow().handle());
	}

	/** x, y, Breite, Höhe, maximiert, Vollbild. */
	static int[] lage(Minecraft mc) {
		long f = mc.getWindow().handle();
		boolean voll = mc.getWindow().isFullscreen(), maximiert = GLFW.glfwGetWindowAttrib(f, GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_TRUE;
		int[] x = new int[1], y = new int[1], b = new int[1], h = new int[1];
		GLFW.glfwGetWindowPos(f, x, y);
		GLFW.glfwGetWindowSize(f, b, h);
		if (voll || maximiert) {   // danach soll wieder ein normal großes Fenster möglich sein
			x[0] += 60;
			y[0] += 60;
			b[0] = Math.min(b[0], 854);
			h[0] = Math.min(h[0], 480);
		}
		return new int[]{x[0], y[0], b[0], h[0], maximiert && !voll ? 1 : 0, voll ? 1 : 0};
	}

	/** Windows lässt nur das Programm im Vordergrund entscheiden, wer als Nächstes nach vorn darf. */
	static void vordergrundErlauben(long pid) {
		if (!System.getProperty("os.name", "").startsWith("Windows")) return;
		try {
			com.sun.jna.Function.getFunction("user32", "AllowSetForegroundWindow").invokeInt(new Object[]{(int) pid});
		} catch (Throwable e) {
			System.err.println("[Bambus] Das neue Fenster kommt vielleicht nicht von selbst nach vorn: " + e);
		}
	}
}
