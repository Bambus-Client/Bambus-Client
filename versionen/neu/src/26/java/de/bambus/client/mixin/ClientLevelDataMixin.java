package de.bambus.client.mixin;

import de.bambus.client.Visuals;
import net.minecraft.client.ClientClockManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientClockManager.class)
public class ClientLevelDataMixin {
	@Inject(method = "getTotalTicks", at = @At("HEAD"), cancellable = true)
	private void bambus$eigeneZeit(CallbackInfoReturnable<Long> cir) {
		long zeit = Visuals.eigeneZeit();
		if (zeit >= 0) {
			cir.setReturnValue(zeit);
		}
	}
}
