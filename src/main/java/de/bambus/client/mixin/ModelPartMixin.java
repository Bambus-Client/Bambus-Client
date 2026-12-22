package de.bambus.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import de.bambus.client.emote.Gelenk;
import de.bambus.client.emote.Knick;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Map;

/**
 * Emotes: Ellenbogen und Knie. Ein geknicktes Teil zeichnet Bambus selbst, alles andere bleibt bei Minecraft.
 * Kleine Priorität, damit das vor den Zeichen-Abkürzungen anderer Mods (z. B. Sodium) an der Reihe ist.
 */
@Mixin(value = ModelPart.class, priority = 500)
public abstract class ModelPartMixin implements Gelenk {
	@Shadow
	@Final
	private List<ModelPart.Cube> cubes;
	@Shadow
	@Final
	private Map<String, ModelPart> children;
	@Shadow
	public boolean visible;
	@Shadow
	public boolean skipDraw;

	@Unique
	private float bambus$beuge, bambus$richtung, bambus$hoehe;

	@Shadow
	public abstract void translateAndRotate(PoseStack pose);

	@Override
	public void bambus$knicke(float beuge, float richtung, float hoehe) {
		bambus$beuge = beuge;
		bambus$richtung = richtung;
		bambus$hoehe = hoehe;
	}

	@Override
	public void bambus$folge(PoseStack pose) {
		if (bambus$beuge == 0 || cubes.isEmpty()) return;
		ModelPart.Cube q = cubes.get(0);
		float x = (q.minX + q.maxX) / 32, y = bambus$hoehe / 16, z = (q.minZ + q.maxZ) / 32;
		pose.translate(x, y, z);
		pose.mulPose(new Matrix4f().rotation(Knick.drehung(bambus$beuge, bambus$richtung)));
		pose.translate(-x, -y, -z);
	}

	@Inject(method = "resetPose()V", at = @At("HEAD"))
	private void bambus$gerade(CallbackInfo ci) {
		bambus$beuge = 0;
	}

	@Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V", at = @At("HEAD"), cancellable = true)
	private void bambus$geknickt(PoseStack pose, VertexConsumer ziel, int licht, int overlay, int farbe, CallbackInfo ci) {
		if (bambus$beuge == 0 || !visible) return;
		ci.cancel();
		pose.pushPose();
		translateAndRotate(pose);
		if (!skipDraw) {
			for (ModelPart.Cube q : cubes) Knick.zeichne(pose.last(), ziel, q, licht, overlay, farbe, bambus$beuge, bambus$richtung, bambus$hoehe);
		}
		for (ModelPart kind : children.values()) kind.render(pose, ziel, licht, overlay, farbe);
		pose.popPose();
	}
}
