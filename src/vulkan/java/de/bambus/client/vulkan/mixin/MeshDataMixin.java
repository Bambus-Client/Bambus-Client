package de.bambus.client.vulkan.mixin;

import com.mojang.blaze3d.vertex.MeshData;
import de.bambus.client.vulkan.VkSeiten;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(MeshData.class)
public abstract class MeshDataMixin implements VkSeiten.Halter {

	@Unique
	private VkSeiten bambus$seiten;

	@Override
	public VkSeiten bambus$seiten() {
		return bambus$seiten;
	}

	@Override
	public void bambus$seiten(VkSeiten seiten) {
		bambus$seiten = seiten;
	}
}
