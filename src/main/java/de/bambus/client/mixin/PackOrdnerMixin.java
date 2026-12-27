package de.bambus.client.mixin;

import de.bambus.client.MinecraftDateien;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.FolderRepositorySource;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.level.validation.DirectoryValidator;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;
import java.util.function.Consumer;

/** Texturepacks aus dem normalen Minecraft-Ordner mit anbieten. Die eigenen kommen danach und gelten bei gleichem Namen. */
@Mixin(FolderRepositorySource.class)
public abstract class PackOrdnerMixin {

	@Shadow @Final private Path folder;
	@Shadow @Final private PackType packType;
	@Shadow @Final private PackSource packSource;
	@Shadow @Final private DirectoryValidator validator;

	@Inject(method = "loadPacks", at = @At("HEAD"), require = 0)
	private void bambus$minecraftPacks(Consumer<Pack> ziel, CallbackInfo ci) {
		Path fremd = packType == PackType.CLIENT_RESOURCES ? MinecraftDateien.texturepacks(folder) : null;
		if (fremd != null) new FolderRepositorySource(fremd, packType, packSource, validator).loadPacks(ziel);
	}
}
