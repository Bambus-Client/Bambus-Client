package de.bambus.client.vulkan;

import com.mojang.blaze3d.GpuOutOfMemoryException;
import com.mojang.blaze3d.buffers.GpuBuffer;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.util.vma.VmaAllocationInfo;
import org.lwjgl.util.vma.VmaAllocatorCreateInfo;
import org.lwjgl.util.vma.VmaVulkanFunctions;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkImageCreateInfo;
import org.lwjgl.vulkan.VkInstance;

import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.List;

final class VkSpeicher {

	private static final int PUFFER_NUTZUNG = VK10.VK_BUFFER_USAGE_TRANSFER_SRC_BIT | VK10.VK_BUFFER_USAGE_TRANSFER_DST_BIT;
	private static final long ECKEN_BECKEN = 64L << 20, ZEIGER_BECKEN = 16L << 20;

	private final long vma;
	private final List<VkBecken> ecken = new ArrayList<>(), zeiger = new ArrayList<>();

	VkSpeicher(VkInstance instanz, VkDevice geraet) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VmaVulkanFunctions f = VmaVulkanFunctions.calloc(stack).set(instanz, geraet);
			VmaAllocatorCreateInfo info = VmaAllocatorCreateInfo.calloc(stack)
					.instance(instanz).physicalDevice(geraet.getPhysicalDevice()).device(geraet)
					.pVulkanFunctions(f).vulkanApiVersion(VK12.VK_API_VERSION_1_2)
					.flags(Vma.VMA_ALLOCATOR_CREATE_EXTERNALLY_SYNCHRONIZED_BIT);
			PointerBuffer p = stack.mallocPointer(1);
			VkFehler.pruefe(Vma.vmaCreateAllocator(info, p), "Speicherverwaltung");
			vma = p.get(0);
		}
	}

	private static int nutzung(int usage) {
		int n = PUFFER_NUTZUNG;
		if ((usage & GpuBuffer.USAGE_VERTEX) != 0) n |= VK10.VK_BUFFER_USAGE_VERTEX_BUFFER_BIT | VK10.VK_BUFFER_USAGE_INDIRECT_BUFFER_BIT | VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT;
		if ((usage & GpuBuffer.USAGE_INDEX) != 0) n |= VK10.VK_BUFFER_USAGE_INDEX_BUFFER_BIT;
		if ((usage & GpuBuffer.USAGE_UNIFORM) != 0) n |= VK10.VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT;
		if ((usage & GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER) != 0) n |= VK10.VK_BUFFER_USAGE_UNIFORM_TEXEL_BUFFER_BIT;
		return n;
	}

	VkPuffer puffer(VkGeraet g, int usage, long groesse) {
		boolean lesen = (usage & GpuBuffer.USAGE_MAP_READ) != 0, schreiben = (usage & GpuBuffer.USAGE_MAP_WRITE) != 0;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkBufferCreateInfo info = VkBufferCreateInfo.calloc(stack).sType$Default()
					.size((groesse + 3) & ~3L).usage(nutzung(usage)).sharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE);
			VmaAllocationCreateInfo a = VmaAllocationCreateInfo.calloc(stack).usage(Vma.VMA_MEMORY_USAGE_AUTO);
			if (lesen || schreiben) {
				a.flags(Vma.VMA_ALLOCATION_CREATE_MAPPED_BIT | (lesen ? Vma.VMA_ALLOCATION_CREATE_HOST_ACCESS_RANDOM_BIT
						: Vma.VMA_ALLOCATION_CREATE_HOST_ACCESS_SEQUENTIAL_WRITE_BIT));
				a.requiredFlags(VK10.VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK10.VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
			}
			LongBuffer b = stack.mallocLong(1);
			PointerBuffer s = stack.mallocPointer(1);
			VmaAllocationInfo da = VmaAllocationInfo.calloc(stack);
			int r = Vma.vmaCreateBuffer(vma, info, a, b, s, da);
			if (voll(r)) throw new GpuOutOfMemoryException("Kein Grafikspeicher für einen Puffer mit " + groesse + " Bytes");
			VkFehler.pruefe(r, "Puffer");
			return new VkPuffer(g, usage, groesse, b.get(0), s.get(0), lesen || schreiben ? da.pMappedData() : 0, false);
		}
	}

	VkPuffer teil(VkGeraet g, int usage, long groesse) {
		boolean fuerEcken = (usage & GpuBuffer.USAGE_VERTEX) != 0;
		List<VkBecken> alle = fuerEcken ? ecken : zeiger;
		int stufe = fuerEcken ? VkSeiten.ECKE : 4;
		for (VkBecken b : alle) {
			VkPuffer p = b.teile(usage, groesse, stufe);
			if (p != null) return p;
		}
		VkBecken neu = new VkBecken(puffer(g, usage, Math.max(groesse + stufe, fuerEcken ? ECKEN_BECKEN : ZEIGER_BECKEN)));
		alle.add(neu);
		return neu.teile(usage, groesse, stufe);
	}

	void gibTeilFrei(VkBecken b, long teil) {
		b.gibFrei(teil);
		if (!b.leer()) return;
		List<VkBecken> alle = ecken.contains(b) ? ecken : zeiger;
		if (alle.size() == 1) return;
		alle.remove(b);
		b.schliesse();
		gibFrei(b.ganz.vk, b.ganz.speicher);
	}

	void bild(VkImageCreateInfo info, LongBuffer bild, PointerBuffer speicher) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VmaAllocationCreateInfo a = VmaAllocationCreateInfo.calloc(stack).usage(Vma.VMA_MEMORY_USAGE_AUTO);
			int r = Vma.vmaCreateImage(vma, info, a, bild, speicher, null);
			if (voll(r)) throw new GpuOutOfMemoryException("Kein Grafikspeicher für eine Textur");
			VkFehler.pruefe(r, "Textur");
		}
	}

	private static boolean voll(int r) {
		return r == VK10.VK_ERROR_OUT_OF_DEVICE_MEMORY || r == VK10.VK_ERROR_OUT_OF_HOST_MEMORY;
	}

	void gibFrei(long puffer, long speicher) {
		Vma.vmaDestroyBuffer(vma, puffer, speicher);
	}

	void gibBildFrei(long bild, long speicher) {
		Vma.vmaDestroyImage(vma, bild, speicher);
	}

	void schliesse() {
		Vma.vmaDestroyAllocator(vma);
	}
}
