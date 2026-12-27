package de.bambus.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.VertexConsumer;
import de.bambus.client.turbo.MobTurbo;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Turbo für Mobs: Modelle entfernter Mobs aus dem Speicher zeichnen. */
@Mixin(ModelFeatureRenderer.class)
public abstract class ModellSpeicherMixin {

	@Inject(method = "prepareModel", at = @At(value = "INVOKE_ASSIGN", target = "Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer;getVertexBuilder(Lnet/minecraft/client/renderer/rendertype/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"), cancellable = true, require = 0)
	private void bambus$ausSpeicher(ModelFeatureRenderer.Submit<?> m, CallbackInfo ci, @Local VertexConsumer ziel) {
		Object zustand = m.sheetedDecalPose() == null ? m.state() : null; // Risse haben eigene Bildkoordinaten
		if (MobTurbo.ausSpeicher(zustand, ziel, m.model(), m.renderType(), m.uvMapping(), m.lightCoords(), m.overlayCoords(), m.tintedColor(), m.pose().pose())) ci.cancel();
	}

	@Inject(method = "prepareModel", at = @At("RETURN"), require = 0)
	private void bambus$merken(ModelFeatureRenderer.Submit<?> m, CallbackInfo ci) {
		MobTurbo.gezeichnet(m.state(), m.model(), m.renderType(), m.uvMapping(), m.lightCoords(), m.overlayCoords(), m.tintedColor(), m.pose().pose());
	}
}
