package de.bambus.client.mixin;

import de.bambus.client.MinecraftDateien;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Iris: Shaderpacks aus dem normalen Minecraft-Ordner in der Auswahl zeigen. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shaderpack.discovery.ShaderpackDirectoryManager", remap = false)
public abstract class IrisListeMixin {

	@Inject(method = "enumerate", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
	private void bambus$minecraftShader(CallbackInfoReturnable<List<String>> cir) {
		cir.setReturnValue(MinecraftDateien.mitShaderpacks(cir.getReturnValue()));
	}
}
