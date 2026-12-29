package de.bambus.client.vulkan.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import de.bambus.client.vulkan.VkHaupt;
import de.bambus.client.vulkan.VkSeiten;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionBuffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.ByteBuffer;

@Mixin(CompiledSectionMesh.class)
public abstract class CompiledSectionMeshMixin {

	@Shadow
	public abstract SectionBuffers getBuffers(ChunkSectionLayer ebene);

	@Inject(method = "uploadMeshLayer", at = @At("HEAD"))
	private void bambus$vorher(ChunkSectionLayer ebene, MeshData netz, long ort, CallbackInfo ci) {
		VkHaupt.abschnittLaedt(true);
	}

	@Inject(method = "uploadMeshLayer", at = @At("RETURN"))
	private void bambus$nachher(ChunkSectionLayer ebene, MeshData netz, long ort, CallbackInfo ci) {
		VkHaupt.abschnittLaedt(false);
		SectionBuffers p = getBuffers(ebene);
		if (p != null) VkHaupt.merkeSeiten(p.getVertexBuffer(), ((VkSeiten.Halter) (Object) netz).bambus$seiten());
	}

	@ModifyExpressionValue(method = "uploadMeshLayer", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/MeshData;vertexBuffer()Ljava/nio/ByteBuffer;"))
	private ByteBuffer bambus$knapp(ByteBuffer alle, @Local(argsOnly = true) MeshData netz) {
		VkSeiten seiten = ((VkSeiten.Halter) (Object) netz).bambus$seiten();
		return seiten == null ? alle : seiten.daten(alle);
	}

	@Inject(method = "uploadLayerIndexBuffer", at = @At("HEAD"))
	private void bambus$vorZeigern(ChunkSectionLayer ebene, ByteBufferBuilder.Result zeiger, long ort, CallbackInfo ci) {
		VkHaupt.abschnittLaedt(true);
	}

	@Inject(method = "uploadLayerIndexBuffer", at = @At("RETURN"))
	private void bambus$nachZeigern(ChunkSectionLayer ebene, ByteBufferBuilder.Result zeiger, long ort, CallbackInfo ci) {
		VkHaupt.abschnittLaedt(false);
	}
}
