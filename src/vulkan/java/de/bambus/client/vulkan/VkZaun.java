package de.bambus.client.vulkan;

import com.mojang.blaze3d.buffers.GpuFence;

final class VkZaun implements GpuFence {

	private final VkGeraet geraet;
	private final long rahmen;

	VkZaun(VkGeraet geraet, long rahmen) {
		this.geraet = geraet;
		this.rahmen = rahmen;
	}

	@Override
	public void close() {
	}

	@Override
	public boolean awaitCompletion(long nanos) {
		return geraet.warteAuf(rahmen, nanos);
	}
}
