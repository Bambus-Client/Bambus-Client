package de.bambus.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import de.bambus.client.emote.Emotes;
import de.bambus.client.emote.Gelenk;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Emotes: nach Minecrafts eigener Animation die Gelenke des eigenen Spielers in die Emote-Haltung bringen. */
@Mixin(PlayerModel.class)
public class PlayerModelMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
	private void bambus$emote(AvatarRenderState zustand, CallbackInfo ci) {
		Emotes.anwenden((PlayerModel) (Object) this, zustand);
	}

	/** Der Gegenstand in der Hand bleibt auch bei gebeugtem Ellenbogen in der Hand. */
	@Inject(method = "translateToHand(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At("TAIL"))
	private void bambus$hand(AvatarRenderState zustand, HumanoidArm seite, PoseStack pose, CallbackInfo ci) {
		PlayerModel m = (PlayerModel) (Object) this;
		((Gelenk) (Object) (seite == HumanoidArm.RIGHT ? m.rightArm : m.leftArm)).bambus$folge(pose);
	}
}
