package de.bambus.client.vulkan.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.vertex.PoseStack;
import de.bambus.client.vulkan.VkHaupt;
import de.bambus.client.vulkan.VkShaderwahl;
import de.bambus.client.vulkan.VkSzene;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.state.LevelRenderState;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererShaderMixin implements VkSzene.Welt {

	@Shadow
	private ViewArea viewArea;

	@Shadow
	@Final
	private LevelRenderState levelRenderState;

	@Shadow
	@Final
	private SubmitNodeStorage submitNodeStorage;

	@Shadow
	protected abstract void submitEntities(PoseStack lage, LevelRenderState stand, SubmitNodeCollector ziel);

	@Shadow
	protected abstract void submitBlockEntities(PoseStack lage, LevelRenderState stand, SubmitNodeStorage ziel);

	@Override
	public SectionRenderDispatcher.RenderSection bambus$abschnitt(int x, int y, int z) {
		return viewArea == null ? null : ((ViewAreaMixin) viewArea).bambus$abschnitt(x, y, z);
	}

	@Override
	public void bambus$dinge(PoseStack lage, boolean wesen, boolean bloecke) {
		if (wesen) submitEntities(lage, levelRenderState, submitNodeStorage);
		if (bloecke) submitBlockEntities(lage, levelRenderState, submitNodeStorage);
	}

	@Inject(method = "renderLevel", at = @At(value = "NEW", target = "()Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;"))
	private void bambus$beginne(GraphicsResourceAllocator becken, DeltaTracker zeit, boolean umriss, Camera kamera, Matrix4f blick, Matrix4f sicht, Matrix4f auswahl,
			GpuBufferSlice nebel, Vector4f nebelfarbe, boolean himmel, CallbackInfo ci) {
		VkShaderwahl shader = VkHaupt.shader();
		if (shader != null) shader.beginneWelt(this, blick, sicht, levelRenderState.skyRenderState, nebelfarbe, zeit.getGameTimeDeltaPartialTick(true));
	}

	@Inject(method = "getTransparencyChain", at = @At("HEAD"), cancellable = true)
	private void bambus$ohneKette(CallbackInfoReturnable<PostChain> cir) {
		VkShaderwahl shader = VkHaupt.shader();
		if (shader != null && shader.an()) cir.setReturnValue(null);
	}
}
