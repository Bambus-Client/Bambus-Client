package de.bambus.client.vulkan.mixin;

import com.mojang.blaze3d.textures.GpuSampler;
import de.bambus.client.vulkan.VkGelaende;
import de.bambus.client.vulkan.VkHaupt;
import de.bambus.client.vulkan.VkShaderwahl;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkSectionsToRender.class)
public abstract class ChunkSectionsToRenderMixin {

	@Inject(method = "renderGroup", at = @At("HEAD"), cancellable = true)
	private void bambus$zeichne(ChunkSectionLayerGroup gruppe, GpuSampler abtaster, CallbackInfo ci) {
		VkShaderwahl shader = VkHaupt.shader();
		if (shader != null && gruppe == ChunkSectionLayerGroup.TRANSLUCENT) shader.vorWasser();
		VkGelaende gelaende = VkHaupt.gelaende();
		if (gelaende != null && gelaende.zeichne((ChunkSectionsToRender) (Object) this, gruppe, abtaster)) ci.cancel();
	}
}
