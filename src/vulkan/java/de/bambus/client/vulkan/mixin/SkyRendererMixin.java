package de.bambus.client.vulkan.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import de.bambus.client.vulkan.VkHaupt;
import de.bambus.client.vulkan.VkShaderwahl;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.world.level.MoonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
public abstract class SkyRendererMixin {

	@Unique
	private static boolean bambus$aus(String was) {
		VkShaderwahl shader = VkHaupt.shader();
		return shader != null && shader.aus(was);
	}

	@Inject(method = "renderSkyDisc", at = @At("HEAD"))
	private void bambus$horizont(int farbe, CallbackInfo ci) {
		VkShaderwahl shader = VkHaupt.shader();
		if (shader != null) shader.horizont();
	}

	@Inject(method = "renderSunMoonAndStars", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", ordinal = 1))
	private void bambus$bahn(PoseStack lage, float sonne, float mond, float sterne, MoonPhase phase, float regen, float hell, CallbackInfo ci) {
		VkShaderwahl shader = VkHaupt.shader();
		if (shader != null) shader.dreheBahn(lage);
	}

	@Inject(method = "renderSun", at = @At("HEAD"), cancellable = true)
	private void bambus$sonne(float hell, PoseStack lage, CallbackInfo ci) {
		if (bambus$aus("sun")) ci.cancel();
	}

	@Inject(method = "renderMoon", at = @At("HEAD"), cancellable = true)
	private void bambus$mond(MoonPhase phase, float hell, PoseStack lage, CallbackInfo ci) {
		if (bambus$aus("moon")) ci.cancel();
	}

	@Inject(method = "renderStars", at = @At("HEAD"), cancellable = true)
	private void bambus$sterne(float hell, PoseStack lage, CallbackInfo ci) {
		if (bambus$aus("stars")) ci.cancel();
	}
}
