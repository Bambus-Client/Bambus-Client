package de.bambus.client.vulkan;

import com.mojang.blaze3d.buffers.GpuBuffer;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkCommandBufferAllocateInfo;
import org.lwjgl.vulkan.VkCommandBufferBeginInfo;
import org.lwjgl.vulkan.VkCommandPoolCreateInfo;

import java.nio.LongBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

final class VkRahmen {

	private static final int BLOCK = 4 << 20, AUSRICHTUNG = 256, NUTZUNG = GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_INDEX | GpuBuffer.USAGE_UNIFORM;
	private static final int MAX_FREI = 16;
	private static final Deque<VkPuffer> FREI = new ArrayDeque<>();

	record Stelle(long puffer, long versatz, long adresse) {
	}

	private final VkGeraet geraet;
	private final long becken;
	final VkCommandBuffer haupt;
	private final VkCommandBuffer hoch;
	private final List<VkPuffer> bloecke = new ArrayList<>();
	private final List<Runnable> danach = new ArrayList<>();
	private VkPuffer block;
	private long blockVersatz;
	long id, geliehen;
	private boolean hochOffen, hochWartet;

	VkRahmen(VkGeraet geraet) {
		this.geraet = geraet;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkCommandPoolCreateInfo info = VkCommandPoolCreateInfo.calloc(stack).sType$Default()
					.flags(VK10.VK_COMMAND_POOL_CREATE_TRANSIENT_BIT).queueFamilyIndex(geraet.familie);
			LongBuffer p = stack.mallocLong(1);
			VkFehler.pruefe(VK10.vkCreateCommandPool(geraet.vk, info, null, p), "Befehlsbecken");
			becken = p.get(0);
			VkCommandBufferAllocateInfo a = VkCommandBufferAllocateInfo.calloc(stack).sType$Default()
					.commandPool(becken).level(VK10.VK_COMMAND_BUFFER_LEVEL_PRIMARY).commandBufferCount(2);
			PointerBuffer b = stack.mallocPointer(2);
			VkFehler.pruefe(VK10.vkAllocateCommandBuffers(geraet.vk, a, b), "Befehlspuffer");
			haupt = new VkCommandBuffer(b.get(0), geraet.vk);
			hoch = new VkCommandBuffer(b.get(1), geraet.vk);
		}
	}

	void beginne(long id) {
		this.id = id;
		VK10.vkResetCommandPool(geraet.vk, becken, 0);
		oeffne(haupt);
	}

	private static void oeffne(VkCommandBuffer b) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkCommandBufferBeginInfo info = VkCommandBufferBeginInfo.calloc(stack).sType$Default()
					.flags(VK10.VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT);
			VkFehler.pruefe(VK10.vkBeginCommandBuffer(b, info), "Befehle beginnen");
		}
	}

	VkCommandBuffer hoch(boolean warten) {
		if (!hochOffen) {
			oeffne(hoch);
			hochOffen = true;
			hochWartet = false;
		}
		if (warten && !hochWartet) {
			hochWartet = true;
			VkBefehle.schranke(hoch, VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK10.VK_ACCESS_MEMORY_WRITE_BIT,
					VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_ACCESS_TRANSFER_READ_BIT | VK10.VK_ACCESS_TRANSFER_WRITE_BIT);
		}
		return hoch;
	}

	VkCommandBuffer beendeHoch() {
		if (!hochOffen) return null;
		hochOffen = false;
		VkBefehle.schranke(hoch, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_ACCESS_TRANSFER_WRITE_BIT,
				VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK10.VK_ACCESS_MEMORY_READ_BIT | VK10.VK_ACCESS_MEMORY_WRITE_BIT);
		VkFehler.pruefe(VK10.vkEndCommandBuffer(hoch), "Befehle beenden");
		return hoch;
	}

	Stelle leihe(long groesse) {
		geliehen += groesse;
		if (groesse > BLOCK / 2) {
			VkPuffer eigen = geraet.speicher.puffer(geraet, NUTZUNG, groesse);
			danach.add(() -> geraet.speicher.gibFrei(eigen.vk, eigen.speicher));
			return new Stelle(eigen.vk, 0, eigen.abgebildet);
		}
		if (block == null || blockVersatz + groesse > BLOCK) {
			block = FREI.isEmpty() ? geraet.speicher.puffer(geraet, NUTZUNG, BLOCK) : FREI.pop();
			bloecke.add(block);
			blockVersatz = 0;
		}
		Stelle s = new Stelle(block.vk, blockVersatz, block.abgebildet + blockVersatz);
		blockVersatz = (blockVersatz + groesse + AUSRICHTUNG - 1) & -AUSRICHTUNG;
		return s;
	}

	void danach(Runnable r) {
		danach.add(r);
	}

	void fertig() {
		for (VkPuffer b : bloecke) {
			if (FREI.size() < MAX_FREI) FREI.push(b);
			else geraet.speicher.gibFrei(b.vk, b.speicher);
		}
		bloecke.clear();
		block = null;
		geliehen = 0;
		for (Runnable r : danach) r.run();
		danach.clear();
	}

	void schliesse() {
		fertig();
		VK10.vkDestroyCommandPool(geraet.vk, becken, null);
	}

	static void leereFrei(VkGeraet g) {
		for (VkPuffer b : FREI) g.speicher.gibFrei(b.vk, b.speicher);
		FREI.clear();
	}
}
