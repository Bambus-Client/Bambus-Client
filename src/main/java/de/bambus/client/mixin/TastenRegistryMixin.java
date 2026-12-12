package de.bambus.client.mixin;

import de.bambus.client.mods.LiveLader;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fabric lehnt Tastenkürzel ab, sobald die Optionen geladen sind. Für Mods, die Bambus ohne Neustart lädt,
 * nimmt Bambus sie stattdessen selbst an ({@link LiveLader#neueTaste}). Ab Minecraft 26.1 heißt die Klasse
 * KeyMappingRegistryImpl (Umbau-Regel).
 */
@Pseudo
@Mixin(targets = "net.fabricmc.fabric.impl.client.keybinding.KeyBindingRegistryImpl", remap = false)
public abstract class TastenRegistryMixin {

	@Inject(method = "registerKeyBinding", at = @At("HEAD"), cancellable = true, remap = false)
	private static void bambus$liveTaste(KeyMapping taste, CallbackInfoReturnable<KeyMapping> cir) {
		if (LiveLader.laedtGerade()) cir.setReturnValue(LiveLader.neueTaste(taste));
	}
}
