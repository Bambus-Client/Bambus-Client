package de.bambus.client.mixin;

import de.bambus.client.MinecraftDateien;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Welten aus dem normalen Minecraft-Ordner mit in die Liste nehmen und an ihrem Platz öffnen. */
@Mixin(LevelStorageSource.class)
public abstract class WeltOrdnerMixin {

	@Inject(method = "findLevelCandidates", at = @At("RETURN"), cancellable = true, require = 0)
	private void bambus$minecraftWelten(CallbackInfoReturnable<LevelStorageSource.LevelCandidates> cir) {
		List<Path> welten = MinecraftDateien.welten();
		if (welten.isEmpty()) return;
		List<LevelStorageSource.LevelDirectory> alle = new ArrayList<>(cir.getReturnValue().levels());
		for (Path p : welten) alle.add(new LevelStorageSource.LevelDirectory(p));
		cir.setReturnValue(new LevelStorageSource.LevelCandidates(alle));
	}

	@Inject(method = "getLevelPath", at = @At("HEAD"), cancellable = true, require = 0)
	private void bambus$minecraftWelt(String name, CallbackInfoReturnable<Path> cir) {
		Path welt = MinecraftDateien.welt(name);
		if (welt != null) cir.setReturnValue(welt);
	}
}
