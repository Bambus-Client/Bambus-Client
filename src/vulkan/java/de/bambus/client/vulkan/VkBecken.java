package de.bambus.client.vulkan;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaVirtualAllocationCreateInfo;
import org.lwjgl.util.vma.VmaVirtualBlockCreateInfo;
import org.lwjgl.vulkan.VK10;

import java.nio.LongBuffer;

final class VkBecken {

	final VkPuffer ganz;
	private final long block;

	VkBecken(VkPuffer ganz) {
		this.ganz = ganz;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			PointerBuffer p = stack.mallocPointer(1);
			VkFehler.pruefe(Vma.vmaCreateVirtualBlock(VmaVirtualBlockCreateInfo.calloc(stack).size(ganz.size()), p), "Speicherblock");
			block = p.get(0);
		}
	}

	VkPuffer teile(int usage, long groesse, int stufe) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			PointerBuffer p = stack.mallocPointer(1);
			LongBuffer versatz = stack.mallocLong(1);
			VmaVirtualAllocationCreateInfo info = VmaVirtualAllocationCreateInfo.calloc(stack).size((groesse + stufe - 1) / stufe * stufe).alignment(stufe);
			if (Vma.vmaVirtualAllocate(block, info, p, versatz) != VK10.VK_SUCCESS) return null;
			return new VkPuffer(ganz.geraet, usage, groesse, this, p.get(0), versatz.get(0));
		}
	}

	void gibFrei(long teil) {
		Vma.vmaVirtualFree(block, teil);
	}

	boolean leer() {
		return Vma.vmaIsVirtualBlockEmpty(block);
	}

	void schliesse() {
		Vma.vmaDestroyVirtualBlock(block);
	}
}
