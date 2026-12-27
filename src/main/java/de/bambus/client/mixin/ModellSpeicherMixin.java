package de.bambus.client.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import de.bambus.client.turbo.MobTurbo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Turbo für Mobs: Modelle entfernter Mobs aus dem Speicher zeichnen. */
@Mixin(ModelFeatureRenderer.class)
public abstract class ModellSpeicherMixin {

	@Inject(method = "renderModel", at = @At("HEAD"), cancellable = true, require = 0)
	private void bambus$ausSpeicher(SubmitNodeStorage.ModelSubmit<?> m, RenderType art, VertexConsumer ziel, OutlineBufferSource umriss, MultiBufferSource.BufferSource risse, CallbackInfo ci) {
		// Leuchtende Mobs und Risse zeichnen dasselbe Modell noch in andere Ziele
		Object zustand = m.outlineColor() == 0 && m.crumblingOverlay() == null ? m.state() : null;
		if (MobTurbo.ausSpeicher(zustand, ziel, m.model(), art, m.sprite(), m.lightCoords(), m.overlayCoords(), m.tintedColor(), m.pose().pose())) ci.cancel();
	}

	@Inject(method = "renderModel", at = @At("RETURN"), require = 0)
	private void bambus$merken(SubmitNodeStorage.ModelSubmit<?> m, RenderType art, VertexConsumer ziel, OutlineBufferSource umriss, MultiBufferSource.BufferSource risse, CallbackInfo ci) {
		MobTurbo.gezeichnet(m.state(), m.model(), art, m.sprite(), m.lightCoords(), m.overlayCoords(), m.tintedColor(), m.pose().pose());
	}
}
