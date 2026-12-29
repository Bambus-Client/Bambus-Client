package de.bambus.client.vulkan.mixin;

import com.mojang.blaze3d.platform.Window;
import de.bambus.client.vulkan.VkHaupt;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Window.class)
public abstract class WindowMixin {

	@Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwDefaultWindowHints()V"))
	private void bambus$vorFenster() {
		VkHaupt.vorFenster();
		GLFW.glfwDefaultWindowHints();
	}

	@Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwCreateWindow(IILjava/lang/CharSequence;JJ)J"))
	private long bambus$fenster(int breite, int hoehe, CharSequence titel, long monitor, long geteilt) {
		if (VkHaupt.aktiv()) GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_NO_API);
		return GLFW.glfwCreateWindow(breite, hoehe, titel, monitor, geteilt);
	}

	@Redirect(method = "updateVsync", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapInterval(I)V"))
	private void bambus$vsync(int takt) {
		if (VkHaupt.aktiv()) VkHaupt.setzeVsync(takt != 0);
		else GLFW.glfwSwapInterval(takt);
	}
}
