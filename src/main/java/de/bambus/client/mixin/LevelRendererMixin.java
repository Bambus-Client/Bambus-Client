package de.bambus.client.mixin;

import de.bambus.client.turbo.Turbo;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bambus Turbo: Anfang und Ende der Welt im Bild. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {

	@Inject(method = "renderLevel", at = @At("HEAD"), require = 0)
	private void bambus$turboAnfang(CallbackInfo ci) {
		Turbo.anfang();
	}

	@Inject(method = "renderLevel", at = @At("RETURN"), require = 0)
	private void bambus$turboEnde(CallbackInfo ci) {
		Turbo.ende();
	}
}
