package de.bambus.client.vulkan;

import com.mojang.blaze3d.systems.GpuQuery;

import java.util.OptionalLong;

final class VkAbfrage implements GpuQuery {

	private final VkGeraet geraet;
	final int platz;
	long rahmen = Long.MAX_VALUE;
	private boolean zu;

	VkAbfrage(VkGeraet geraet, int platz) {
		this.geraet = geraet;
		this.platz = platz;
	}

	@Override
	public OptionalLong getValue() {
		if (zu) throw new IllegalStateException("Abfrage ist geschlossen");
		if (platz < 0) return OptionalLong.of(0);
		if (rahmen == Long.MAX_VALUE || !geraet.warteAuf(rahmen, 0)) return OptionalLong.empty();
		return OptionalLong.of(geraet.uhr.dauer(platz));
	}

	@Override
	public void close() {
		if (zu) return;
		zu = true;
		if (platz >= 0) geraet.spaeter(() -> geraet.uhr.gibFrei(platz));
	}
}
