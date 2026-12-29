package de.bambus.client.vulkan.mixin;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import de.bambus.client.vulkan.VkHaupt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.ByteBuffer;
import java.util.function.Supplier;

@Mixin(VertexFormat.class)
public abstract class VertexFormatMixin {

	@Inject(method = "uploadToBuffer", at = @At("HEAD"), cancellable = true)
	private static void bambus$strom(GpuBuffer alt, ByteBuffer daten, int nutzung, Supplier<String> name, CallbackInfoReturnable<GpuBuffer> cir) {
		GpuBuffer neu = VkHaupt.aktiv() ? VkHaupt.strom(nutzung, daten) : null;
		if (neu != null) cir.setReturnValue(neu);
	}
}
