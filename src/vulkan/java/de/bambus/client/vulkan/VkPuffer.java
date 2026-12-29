package de.bambus.client.vulkan;

import com.mojang.blaze3d.buffers.GpuBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkBufferViewCreateInfo;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;

final class VkPuffer extends GpuBuffer {

	final VkGeraet geraet;
	final boolean strom;
	long vk, speicher, abgebildet, versatz;
	long gelesen, geschrieben, schreibVon, schreibBis;
	private long sicht;
	private int sichtFormat;
	private boolean zu;
	private VkBecken becken;
	VkSeiten seiten;

	VkPuffer(VkGeraet geraet, int usage, long groesse, long vk, long speicher, long abgebildet, boolean strom) {
		super(usage, groesse);
		this.geraet = geraet;
		this.vk = vk;
		this.speicher = speicher;
		this.abgebildet = abgebildet;
		this.strom = strom;
	}

	VkPuffer(VkGeraet geraet, int usage, long groesse, VkBecken becken, long teil, long versatz) {
		this(geraet, usage, groesse, becken.ganz.vk, teil, 0, false);
		this.becken = becken;
		this.versatz = versatz;
	}

	void stroeme(ByteBuffer daten) {
		VkRahmen.Stelle s = geraet.befehle.rahmen().leihe(daten.remaining());
		MemoryUtil.memCopy(MemoryUtil.memAddress(daten), s.adresse(), daten.remaining());
		vk = s.puffer();
		versatz = s.versatz();
	}

	long texelSicht(int format) {
		if (sicht != 0 && sichtFormat == format) return sicht;
		gibSichtFrei();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkBufferViewCreateInfo info = VkBufferViewCreateInfo.calloc(stack).sType$Default()
					.buffer(vk).format(format).offset(versatz).range(size());
			LongBuffer p = stack.mallocLong(1);
			VkFehler.pruefe(VK10.vkCreateBufferView(geraet.vk, info, null, p), "Puffer-Sicht");
			sicht = p.get(0);
			sichtFormat = format;
		}
		return sicht;
	}

	private void gibSichtFrei() {
		if (sicht == 0) return;
		long alt = sicht;
		sicht = 0;
		geraet.spaeter(() -> VK10.vkDestroyBufferView(geraet.vk, alt, null));
	}

	@Override
	public boolean isClosed() {
		return zu;
	}

	@Override
	public void close() {
		if (zu) return;
		zu = true;
		gibSichtFrei();
		if (strom) return;
		geraet.spaeter(() -> {
			if (becken == null) geraet.speicher.gibFrei(vk, speicher);
			else geraet.speicher.gibTeilFrei(becken, speicher);
		});
	}

	record Abbild(ByteBuffer data) implements MappedView {
		@Override
		public void close() {
		}
	}
}
