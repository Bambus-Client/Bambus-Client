package de.bambus.client.vulkan.mixin;

import de.bambus.client.vulkan.VkHaupt;
import de.bambus.client.vulkan.VkShaderwahl;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {

	@Inject(method = "getShade", at = @At("HEAD"), cancellable = true)
	private void bambus$ohneSchattierung(Direction seite, boolean schattiert, CallbackInfoReturnable<Float> cir) {
		VkShaderwahl shader = VkHaupt.shader();
		if (shader != null && shader.ohneSchattierung()) cir.setReturnValue(1f);
	}
}
