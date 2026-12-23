package de.bambus.client.mixin;

import de.bambus.client.mods.Hintergrund;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Solange das neue Spiel im Hintergrund lädt, gehört options.txt dem Spiel, in dem man gerade spielt. */
@Mixin(Options.class)
public abstract class OptionsMixin {

	@Inject(method = "save", at = @At("HEAD"), cancellable = true)
	private void bambus$nichtImHintergrund(CallbackInfo ci) {
		if (Hintergrund.versteckt()) ci.cancel();
	}
}
