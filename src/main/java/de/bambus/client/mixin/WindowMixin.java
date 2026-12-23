package de.bambus.client.mixin;

import com.mojang.blaze3d.platform.Window;
import de.bambus.client.mods.Hintergrund;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Beim Neustart im Hintergrund bleibt das Fenster des neuen Spiels bis zum Wechsel unsichtbar. */
@Mixin(Window.class)
public abstract class WindowMixin {

	@ModifyArg(method = "<init>", index = 0, at = @At(value = "INVOKE", ordinal = 0, remap = false,
			target = "Lorg/lwjgl/glfw/GLFW;glfwWindowHint(II)V"))
	private int bambus$versteckt(int hinweis) {
		Hintergrund.fensterEntsteht();
		return hinweis;
	}

	/** Ein Vollbild-Fenster lässt sich nicht verstecken. */
	@Inject(method = "toggleFullScreen", at = @At("HEAD"), cancellable = true)
	private void bambus$keinVollbild(CallbackInfo ci) {
		if (Hintergrund.versteckt()) ci.cancel();
	}
}
