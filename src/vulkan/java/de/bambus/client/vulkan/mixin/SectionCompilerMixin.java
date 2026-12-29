package de.bambus.client.vulkan.mixin;

import com.mojang.blaze3d.vertex.VertexSorting;
import de.bambus.client.vulkan.VkHaupt;
import de.bambus.client.vulkan.VkSeiten;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SectionCompiler.class)
public abstract class SectionCompilerMixin {

	@Inject(method = "compile", at = @At("RETURN"))
	private void bambus$ordneSeiten(SectionPos ort, RenderSectionRegion bereich, VertexSorting reihenfolge, SectionBufferBuilderPack puffer, CallbackInfoReturnable<SectionCompiler.Results> cir) {
		if (!VkHaupt.aktiv()) return;
		cir.getReturnValue().renderedLayers.forEach((ebene, netz) -> {
			if (!ebene.sortOnUpload()) VkSeiten.ordne(netz);
		});
	}
}
