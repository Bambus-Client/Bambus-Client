package de.bambus.client.mixin;

import de.bambus.client.mods.Hintergrund;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keine Menümusik aus dem unsichtbaren Spiel. */
@Mixin(MusicManager.class)
public abstract class MusicManagerMixin {

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void bambus$stumm(CallbackInfo ci) {
		if (Hintergrund.versteckt()) ci.cancel();
	}
}
