package de.bambus.client.mixin;

import de.bambus.client.mods.LiveLader;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.fabricmc.fabric.impl.client.keybinding.KeyBindingRegistryImpl", remap = false)
public abstract class TastenRegistryMixin {

	@Inject(method = "registerKeyBinding", at = @At("HEAD"), cancellable = true, remap = false)
	private static void bambus$liveTaste(KeyMapping taste, CallbackInfoReturnable<KeyMapping> cir) {
		if (LiveLader.laedtGerade()) cir.setReturnValue(LiveLader.neueTaste(taste));
	}
}
