package de.bambus.client.vulkan.mixin;

import de.bambus.client.vulkan.VkHaupt;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.ByteBuffer;

@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {

	@Inject(method = "updateBuffer", at = @At("HEAD"))
	private void bambus$merke(ByteBuffer ziel, int ort, Vector4f farbe, float von, float bis, float sichtVon, float sichtBis, float himmel, float wolken, CallbackInfo ci) {
		if (sichtBis != Float.MAX_VALUE) VkHaupt.merkeNebel(von, bis, sichtVon, sichtBis);
	}
}
