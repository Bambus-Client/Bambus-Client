package de.bambus.client.vulkan.mixin;

import de.bambus.client.vulkan.VkGelaende;
import de.bambus.client.vulkan.VkHaupt;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {

	@Shadow
	@Final
	private ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;

	@Inject(method = "prepareChunkRenders", at = @At("HEAD"), cancellable = true)
	private void bambus$bereite(Matrix4fc blick, double x, double y, double z, CallbackInfoReturnable<ChunkSectionsToRender> cir) {
		VkGelaende gelaende = VkHaupt.gelaende();
		ChunkSectionsToRender fertig = gelaende == null ? null : gelaende.bereite(visibleSections, blick, x, y, z);
		if (fertig != null) cir.setReturnValue(fertig);
	}
}
