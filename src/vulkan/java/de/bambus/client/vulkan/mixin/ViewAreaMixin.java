package de.bambus.client.vulkan.mixin;

import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ViewArea.class)
public interface ViewAreaMixin {

	@Invoker("getRenderSection")
	SectionRenderDispatcher.RenderSection bambus$abschnitt(int x, int y, int z);
}
