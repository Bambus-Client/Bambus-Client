package de.bambus.client.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import de.bambus.client.mods.Hintergrund;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FramerateLimitTracker.class)
public abstract class FramerateLimitTrackerMixin {

	@Inject(method = "getFramerateLimit", at = @At("HEAD"), cancellable = true)
	private void bambus$sparsam(CallbackInfoReturnable<Integer> cir) {
		if (Hintergrund.wartet()) cir.setReturnValue(10);
	}
}
