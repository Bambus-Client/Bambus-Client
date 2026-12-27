package de.bambus.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import de.bambus.client.turbo.MobTurbo;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Turbo für Mobs: Sichtfeld merken und wissen, wann Items für die Welt eingereicht werden. */
@Mixin(LevelRenderer.class)
public abstract class MobTurboMixin {

	@Inject(method = "renderLevel", at = @At("HEAD"), require = 0)
	private void bambus$mobSicht(CallbackInfo ci, @Local(argsOnly = true, ordinal = 1) Matrix4f projektion) {
		MobTurbo.sicht(projektion);
	}

	@Inject(method = {"submitEntities", "submitBlockEntities"}, at = @At("HEAD"), require = 0)
	private void bambus$mobAnfang(CallbackInfo ci) {
		MobTurbo.inWelt(true);
	}

	@Inject(method = {"submitEntities", "submitBlockEntities"}, at = @At("RETURN"), require = 0)
	private void bambus$mobEnde(CallbackInfo ci) {
		MobTurbo.inWelt(false);
	}
}
