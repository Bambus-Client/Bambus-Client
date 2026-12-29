package de.bambus.client.vulkan;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkQueryPoolCreateInfo;

import java.nio.LongBuffer;
import java.util.BitSet;

final class VkUhr {

	private static final int PLAETZE = 64;

	private final VkGeraet geraet;
	private final double takt;
	private final long maske;
	private final BitSet belegt = new BitSet(PLAETZE);
	private long becken;

	VkUhr(VkGeraet geraet, double takt, int bits) {
		this.geraet = geraet;
		this.takt = takt;
		maske = bits >= 64 ? -1 : (1L << bits) - 1;
		if (bits == 0) return;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkQueryPoolCreateInfo info = VkQueryPoolCreateInfo.calloc(stack).sType$Default()
					.queryType(VK10.VK_QUERY_TYPE_TIMESTAMP).queryCount(PLAETZE * 2);
			LongBuffer p = stack.mallocLong(1);
			VkFehler.pruefe(VK10.vkCreateQueryPool(geraet.vk, info, null, p), "Uhr");
			becken = p.get(0);
		}
	}

	VkAbfrage starte(VkCommandBuffer cb) {
		int platz = becken == 0 ? PLAETZE : belegt.nextClearBit(0);
		if (platz >= PLAETZE) return new VkAbfrage(geraet, -1);
		belegt.set(platz);
		VK10.vkCmdResetQueryPool(cb, becken, platz * 2, 2);
		VK10.vkCmdWriteTimestamp(cb, VK10.VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, becken, platz * 2);
		return new VkAbfrage(geraet, platz);
	}

	void beende(VkCommandBuffer cb, VkAbfrage a, long rahmen) {
		if (a.platz >= 0) VK10.vkCmdWriteTimestamp(cb, VK10.VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, becken, a.platz * 2 + 1);
		a.rahmen = rahmen;
	}

	long dauer(int platz) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer p = stack.callocLong(2);
			int r = VK10.vkGetQueryPoolResults(geraet.vk, becken, platz * 2, 2, p, 8, VK10.VK_QUERY_RESULT_64_BIT);
			return r == VK10.VK_SUCCESS ? (long) (((p.get(1) - p.get(0)) & maske) * takt) : 0;
		}
	}

	void gibFrei(int platz) {
		belegt.clear(platz);
	}

	void schliesse() {
		if (becken != 0) VK10.vkDestroyQueryPool(geraet.vk, becken, null);
	}
}
