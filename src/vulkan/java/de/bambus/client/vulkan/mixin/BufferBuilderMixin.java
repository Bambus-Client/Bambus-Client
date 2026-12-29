package de.bambus.client.vulkan.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import de.bambus.client.vulkan.VkArten;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(BufferBuilder.class)
public abstract class BufferBuilderMixin implements VkArten.Zaehler {

	@Shadow
	private long vertexPointer;

	@Shadow
	private int vertices;

	@Override
	public int bambus$ecken() {
		return vertices;
	}

	@Override
	public long bambus$letzteEcke() {
		return vertexPointer;
	}
}
