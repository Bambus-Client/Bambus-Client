package de.bambus.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import de.bambus.client.turbo.MobTurbo;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Turbo für Mobs: entfernte Mobs seltener auslesen. */
@Mixin(LevelExtractor.class)
public abstract class MobAuslesenMixin {

	@Inject(method = "extractVisibleEntities", at = @At("HEAD"), require = 0)
	private void bambus$mobBild(CallbackInfo ci, @Local(argsOnly = true) Camera kamera) {
		MobTurbo.bild(kamera.position());
	}

	@Inject(method = "extractEntity", at = @At("HEAD"), cancellable = true, require = 0)
	private void bambus$mobGemerkt(Entity mob, float teil, CallbackInfoReturnable<EntityRenderState> cir) {
		EntityRenderState z = MobTurbo.gemerkt(mob, teil);
		if (z != null) cir.setReturnValue(z);
	}

	@Inject(method = "extractEntity", at = @At("RETURN"), require = 0)
	private void bambus$mobMerken(Entity mob, float teil, CallbackInfoReturnable<EntityRenderState> cir) {
		MobTurbo.merke(mob, cir.getReturnValue());
	}
}
