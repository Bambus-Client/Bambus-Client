package de.bambus.client.vulkan.mixin;

import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.SamplerCache;
import de.bambus.client.vulkan.VkHaupt;
import net.minecraft.client.renderer.DynamicUniforms;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderSystem.class)
public abstract class RenderSystemMixin {

	@Shadow
	private static GpuDevice DEVICE;

	@Shadow
	private static String apiDescription;

	@Shadow
	private static DynamicUniforms dynamicUniforms;

	@Shadow
	private static SamplerCache samplerCache;

	@Inject(method = "initRenderer", at = @At("HEAD"), cancellable = true)
	private static void bambus$starte(long fenster, int stufe, boolean synchron, ShaderSource quelle, boolean namen, CallbackInfo ci) {
		if (!VkHaupt.aktiv()) return;
		DEVICE = VkHaupt.starte(fenster, quelle);
		apiDescription = DEVICE.getImplementationInformation();
		dynamicUniforms = new DynamicUniforms();
		samplerCache.initialize();
		ci.cancel();
	}

	@Redirect(method = "flipFrame", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapBuffers(J)V"))
	private static void bambus$tausche(long fenster) {
		if (VkHaupt.aktiv()) VkHaupt.tausche();
		else GLFW.glfwSwapBuffers(fenster);
	}
}
