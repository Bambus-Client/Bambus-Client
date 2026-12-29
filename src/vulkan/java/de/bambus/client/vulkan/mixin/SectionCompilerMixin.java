package de.bambus.client.vulkan.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import de.bambus.client.vulkan.VkArten;
import de.bambus.client.vulkan.VkHaupt;
import de.bambus.client.vulkan.VkSeiten;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.Set;

@Mixin(SectionCompiler.class)
public abstract class SectionCompilerMixin {

	@Unique
	private static final ThreadLocal<Boolean> bambus$knapp = ThreadLocal.withInitial(() -> false);

	@Inject(method = "compile", at = @At("HEAD"))
	private void bambus$beginne(SectionPos ort, RenderSectionRegion bereich, VertexSorting reihenfolge, SectionBufferBuilderPack puffer, CallbackInfoReturnable<SectionCompiler.Results> cir) {
		VkArten arten = VkHaupt.shader() == null ? null : VkHaupt.shader().arten();
		bambus$knapp.set(arten == null && VkHaupt.knapp());
		if (arten == null) VkArten.LAUFEND.remove();
		else VkArten.LAUFEND.set(arten.schreiber());
	}

	@WrapOperation(method = "compile", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
	private BlockState bambus$block(RenderSectionRegion bereich, BlockPos ort, Operation<BlockState> sonst) {
		BlockState zustand = sonst.call(bereich, ort);
		VkArten.Schreiber s = VkArten.LAUFEND.get();
		if (s != null) s.beginne(zustand);
		return zustand;
	}

	@WrapOperation(method = "compile", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/block/BlockRenderDispatcher;renderLiquid(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/BlockAndTintGetter;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/material/FluidState;)V"))
	private void bambus$fluessig(BlockRenderDispatcher maler, BlockPos ort, BlockAndTintGetter welt, VertexConsumer ziel, BlockState zustand, FluidState fluid, Operation<Void> sonst) {
		sonst.call(maler, ort, welt, ziel, zustand, fluid);
		VkArten.Schreiber s = VkArten.LAUFEND.get();
		if (s != null && ziel instanceof BufferBuilder b) s.fluessig(b);
	}

	@Inject(method = "getOrBeginLayer", at = @At("RETURN"))
	private void bambus$ebene(Map<ChunkSectionLayer, BufferBuilder> alle, SectionBufferBuilderPack puffer, ChunkSectionLayer ebene, CallbackInfoReturnable<BufferBuilder> cir) {
		VkArten.Schreiber s = VkArten.LAUFEND.get();
		if (s != null) s.benutzt(cir.getReturnValue());
	}

	@WrapOperation(method = "compile", at = @At(value = "INVOKE", target = "Ljava/util/Map;entrySet()Ljava/util/Set;"))
	private Set<Map.Entry<ChunkSectionLayer, BufferBuilder>> bambus$fertig(Map<ChunkSectionLayer, BufferBuilder> alle, Operation<Set<Map.Entry<ChunkSectionLayer, BufferBuilder>>> sonst) {
		VkArten.Schreiber s = VkArten.LAUFEND.get();
		if (s != null) s.schreibe();
		VkArten.LAUFEND.remove();
		return sonst.call(alle);
	}

	@Inject(method = "compile", at = @At("RETURN"))
	private void bambus$ordneSeiten(SectionPos ort, RenderSectionRegion bereich, VertexSorting reihenfolge, SectionBufferBuilderPack puffer, CallbackInfoReturnable<SectionCompiler.Results> cir) {
		if (!VkHaupt.aktiv()) return;
		cir.getReturnValue().renderedLayers.forEach((ebene, netz) -> VkSeiten.ordne(netz, !ebene.sortOnUpload(), bambus$knapp.get()));
	}
}
