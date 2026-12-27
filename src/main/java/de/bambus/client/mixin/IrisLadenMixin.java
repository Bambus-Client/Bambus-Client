package de.bambus.client.mixin;

import de.bambus.client.MinecraftDateien;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.nio.file.Path;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.Iris", remap = false)
public abstract class IrisLadenMixin {

	@ModifyVariable(method = "loadExternalShaderpack", at = @At("STORE"), ordinal = 0, require = 0, remap = false)
	private static Path bambus$minecraftShader(Path pack) {
		return MinecraftDateien.shaderpack(pack);
	}
}
