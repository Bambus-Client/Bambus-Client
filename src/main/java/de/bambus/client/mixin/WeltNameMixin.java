package de.bambus.client.mixin;

import de.bambus.client.MinecraftDateien;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.file.Path;

/** Welten aus dem Minecraft-Ordner bekommen einen eigenen Namen, damit sie nie mit eigenen verwechselt werden. */
@Mixin(LevelStorageSource.LevelDirectory.class)
public abstract class WeltNameMixin {

	@Shadow @Final private Path path;

	@Inject(method = "directoryName", at = @At("RETURN"), cancellable = true, require = 0)
	private void bambus$kennzeichnen(CallbackInfoReturnable<String> cir) {
		String name = MinecraftDateien.weltName(path, cir.getReturnValue());
		if (!name.equals(cir.getReturnValue())) cir.setReturnValue(name);
	}
}
