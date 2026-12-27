package de.bambus.client.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import de.bambus.client.turbo.Turbo;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Bambus Turbo: Solange die Welt gezeichnet wird, ist das kleine Bildziel das Haupt-Bildziel. */
@Mixin(GameRenderer.class)
public abstract class HauptbildMixin {

	@Inject(method = "mainRenderTarget", at = @At("HEAD"), cancellable = true, require = 0)
	private void bambus$turboBild(CallbackInfoReturnable<RenderTarget> cir) {
		RenderTarget ersatz = Turbo.ersatz();
		if (ersatz != null) cir.setReturnValue(ersatz);
	}
}
