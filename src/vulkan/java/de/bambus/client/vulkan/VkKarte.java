package de.bambus.client.vulkan;

import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFWVulkan;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.EXTDebugUtils;
import org.lwjgl.vulkan.KHRDynamicRendering;
import org.lwjgl.vulkan.KHRPushDescriptor;
import org.lwjgl.vulkan.KHRSwapchain;
import org.lwjgl.vulkan.VK;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VK11;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkApplicationInfo;
import org.lwjgl.vulkan.VkDebugUtilsMessengerCallbackDataEXT;
import org.lwjgl.vulkan.VkDebugUtilsMessengerCreateInfoEXT;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkDeviceCreateInfo;
import org.lwjgl.vulkan.VkDeviceQueueCreateInfo;
import org.lwjgl.vulkan.VkExtensionProperties;
import org.lwjgl.vulkan.VkFormatProperties;
import org.lwjgl.vulkan.VkInstance;
import org.lwjgl.vulkan.VkInstanceCreateInfo;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceDynamicRenderingFeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceFeatures;
import org.lwjgl.vulkan.VkPhysicalDeviceFeatures2;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features;
import org.lwjgl.vulkan.VkQueueFamilyProperties;

import java.nio.IntBuffer;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class VkKarte {

	private static final List<String> NOETIG = List.of(KHRSwapchain.VK_KHR_SWAPCHAIN_EXTENSION_NAME,
			KHRDynamicRendering.VK_KHR_DYNAMIC_RENDERING_EXTENSION_NAME, KHRPushDescriptor.VK_KHR_PUSH_DESCRIPTOR_EXTENSION_NAME);

	final VkInstance instanz;
	private final long melder;
	VkDevice geraet;
	int familie, zeitBits, maxBild, uniformStufe, maxUniform, maxViele, art;
	float zeitTakt, anisotropie;
	boolean kannLinien, kannLogik, kannViele, kannMehrere;
	String name, hersteller, treiber;

	VkKarte(boolean pruefen, boolean auchProzessor) {
		instanz = instanz(pruefen);
		melder = pruefen ? melder() : 0;
		try {
			VkPhysicalDevice beste = beste(auchProzessor);
			if (beste == null) throw new VkFehler("Keine passende Grafikkarte", 0);
			oeffne(beste);
		} catch (RuntimeException e) {
			schliesse();
			throw e;
		}
	}

	private static VkInstance instanz(boolean pruefen) {
		if (!GLFWVulkan.glfwVulkanSupported()) throw new VkFehler("Kein Vulkan-Treiber gefunden", 0);
		if (VK.getInstanceVersionSupported() < VK12.VK_API_VERSION_1_2) throw new VkFehler("Treiber kann kein Vulkan 1.2", 0);
		PointerBuffer noetig = GLFWVulkan.glfwGetRequiredInstanceExtensions();
		if (noetig == null) throw new VkFehler("Fenster können kein Vulkan", 0);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			PointerBuffer erweiterungen = stack.mallocPointer(noetig.remaining() + 1).put(noetig);
			if (pruefen) erweiterungen.put(stack.UTF8(EXTDebugUtils.VK_EXT_DEBUG_UTILS_EXTENSION_NAME));
			VkInstanceCreateInfo info = VkInstanceCreateInfo.calloc(stack).sType$Default()
					.pApplicationInfo(VkApplicationInfo.calloc(stack).sType$Default().pApplicationName(stack.UTF8("Minecraft"))
							.pEngineName(stack.UTF8("Bambus")).engineVersion(1).apiVersion(VK12.VK_API_VERSION_1_2))
					.ppEnabledExtensionNames(erweiterungen.flip());
			if (pruefen) info.ppEnabledLayerNames(stack.pointers(stack.UTF8("VK_LAYER_KHRONOS_validation")));
			PointerBuffer p = stack.mallocPointer(1);
			VkFehler.pruefe(VK10.vkCreateInstance(info, null, p), "Start");
			return new VkInstance(p.get(0), info);
		}
	}

	private long melder() {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkDebugUtilsMessengerCreateInfoEXT info = VkDebugUtilsMessengerCreateInfoEXT.calloc(stack).sType$Default()
					.messageSeverity(EXTDebugUtils.VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT | EXTDebugUtils.VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT)
					.messageType(EXTDebugUtils.VK_DEBUG_UTILS_MESSAGE_TYPE_VALIDATION_BIT_EXT)
					.pfnUserCallback((schwere, art, daten, nutzer) -> {
						VkGeraet.LOG.error("[Bambus Vulkan] {}", VkDebugUtilsMessengerCallbackDataEXT.npMessageString(daten));
						return VK10.VK_FALSE;
					});
			java.nio.LongBuffer p = stack.mallocLong(1);
			VkFehler.pruefe(EXTDebugUtils.vkCreateDebugUtilsMessengerEXT(instanz, info, null, p), "Prüfmeldungen");
			return p.get(0);
		}
	}

	private VkPhysicalDevice beste(boolean auchProzessor) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			IntBuffer n = stack.mallocInt(1);
			VkFehler.pruefe(VK10.vkEnumeratePhysicalDevices(instanz, n, null), "Grafikkarten");
			if (n.get(0) == 0) return null;
			PointerBuffer p = stack.mallocPointer(n.get(0));
			VkFehler.pruefe(VK10.vkEnumeratePhysicalDevices(instanz, n, p), "Grafikkarten");
			VkPhysicalDevice beste = null;
			int punkte = 0;
			for (int i = 0; i < p.capacity(); i++) {
				VkPhysicalDevice d = new VkPhysicalDevice(p.get(i), instanz);
				int w = bewerte(d, auchProzessor);
				if (w > punkte) {
					punkte = w;
					beste = d;
				}
			}
			return beste;
		}
	}

	private int bewerte(VkPhysicalDevice d, boolean auchProzessor) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkPhysicalDeviceProperties e = VkPhysicalDeviceProperties.malloc(stack);
			VK10.vkGetPhysicalDeviceProperties(d, e);
			if (e.apiVersion() < VK12.VK_API_VERSION_1_2 || familie(d) < 0 || !erweiterungen(d).containsAll(NOETIG)) return 0;
			VkPhysicalDeviceVulkan12Features f12 = VkPhysicalDeviceVulkan12Features.calloc(stack).sType$Default();
			VkPhysicalDeviceDynamicRenderingFeaturesKHR dyn = VkPhysicalDeviceDynamicRenderingFeaturesKHR.calloc(stack)
					.sType(KHRDynamicRendering.VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DYNAMIC_RENDERING_FEATURES_KHR).pNext(f12.address());
			VK11.vkGetPhysicalDeviceFeatures2(d, VkPhysicalDeviceFeatures2.calloc(stack).sType$Default().pNext(dyn.address()));
			if (!f12.timelineSemaphore() || !dyn.dynamicRendering()) return 0;
			return switch (e.deviceType()) {
				case VK10.VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU -> 4;
				case VK10.VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU -> 3;
				case VK10.VK_PHYSICAL_DEVICE_TYPE_VIRTUAL_GPU -> 2;
				default -> auchProzessor ? 1 : 0;
			};
		}
	}

	private static Set<String> erweiterungen(VkPhysicalDevice d) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			IntBuffer n = stack.mallocInt(1);
			VkFehler.pruefe(VK10.vkEnumerateDeviceExtensionProperties(d, (String) null, n, null), "Erweiterungen");
			Set<String> namen = new HashSet<>();
			try (VkExtensionProperties.Buffer alle = VkExtensionProperties.malloc(n.get(0))) {
				VkFehler.pruefe(VK10.vkEnumerateDeviceExtensionProperties(d, (String) null, n, alle), "Erweiterungen");
				for (VkExtensionProperties e : alle) namen.add(e.extensionNameString());
			}
			return namen;
		}
	}

	private int familie(VkPhysicalDevice d) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			IntBuffer n = stack.mallocInt(1);
			VK10.vkGetPhysicalDeviceQueueFamilyProperties(d, n, null);
			VkQueueFamilyProperties.Buffer alle = VkQueueFamilyProperties.malloc(n.get(0), stack);
			VK10.vkGetPhysicalDeviceQueueFamilyProperties(d, n, alle);
			for (int i = 0; i < alle.capacity(); i++) {
				if ((alle.get(i).queueFlags() & VK10.VK_QUEUE_GRAPHICS_BIT) != 0 && GLFWVulkan.glfwGetPhysicalDevicePresentationSupport(instanz, d, i)) {
					zeitBits = alle.get(i).timestampValidBits();
					return i;
				}
			}
			return -1;
		}
	}

	private void oeffne(VkPhysicalDevice d) {
		familie = familie(d);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkPhysicalDeviceProperties e = VkPhysicalDeviceProperties.malloc(stack);
			VK10.vkGetPhysicalDeviceProperties(d, e);
			name = e.deviceNameString();
			art = e.deviceType();
			hersteller = hersteller(e.vendorID());
			treiber = VK10.VK_VERSION_MAJOR(e.apiVersion()) + "." + VK10.VK_VERSION_MINOR(e.apiVersion()) + "." + VK10.VK_VERSION_PATCH(e.apiVersion());
			maxBild = e.limits().maxImageDimension2D();
			uniformStufe = (int) Math.max(16, e.limits().minUniformBufferOffsetAlignment());
			maxUniform = e.limits().maxUniformBufferRange() < 0 ? Integer.MAX_VALUE : e.limits().maxUniformBufferRange();
			zeitTakt = e.limits().timestampPeriod();

			VkPhysicalDeviceFeatures kann = VkPhysicalDeviceFeatures.malloc(stack);
			VK10.vkGetPhysicalDeviceFeatures(d, kann);
			kannLinien = kann.fillModeNonSolid();
			kannLogik = kann.logicOp();
			kannMehrere = kann.independentBlend() && e.limits().maxColorAttachments() >= 8;
			kannViele = kann.multiDrawIndirect() && kann.drawIndirectFirstInstance();
			maxViele = e.limits().maxDrawIndirectCount() < 0 ? Integer.MAX_VALUE : e.limits().maxDrawIndirectCount();
			anisotropie = kann.samplerAnisotropy() ? e.limits().maxSamplerAnisotropy() : 1;

			PointerBuffer namen = stack.mallocPointer(NOETIG.size());
			for (String s : NOETIG) namen.put(stack.UTF8(s));
			VkPhysicalDeviceVulkan12Features f12 = VkPhysicalDeviceVulkan12Features.calloc(stack).sType$Default().timelineSemaphore(true);
			VkPhysicalDeviceDynamicRenderingFeaturesKHR dyn = VkPhysicalDeviceDynamicRenderingFeaturesKHR.calloc(stack)
					.sType(KHRDynamicRendering.VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DYNAMIC_RENDERING_FEATURES_KHR).pNext(f12.address()).dynamicRendering(true);
			VkPhysicalDeviceFeatures an = VkPhysicalDeviceFeatures.calloc(stack).fillModeNonSolid(kannLinien).logicOp(kannLogik)
					.multiDrawIndirect(kannViele).drawIndirectFirstInstance(kannViele)
					.samplerAnisotropy(kann.samplerAnisotropy()).largePoints(kann.largePoints())
					.independentBlend(kannMehrere).shaderImageGatherExtended(kann.shaderImageGatherExtended());
			VkDeviceQueueCreateInfo.Buffer q = VkDeviceQueueCreateInfo.calloc(1, stack).sType$Default().queueFamilyIndex(familie).pQueuePriorities(stack.floats(1));
			VkDeviceCreateInfo info = VkDeviceCreateInfo.calloc(stack).sType$Default().pNext(dyn.address())
					.pQueueCreateInfos(q).ppEnabledExtensionNames(namen.flip()).pEnabledFeatures(an);
			PointerBuffer p = stack.mallocPointer(1);
			VkFehler.pruefe(VK10.vkCreateDevice(d, info, null, p), "Grafikkarte öffnen");
			geraet = new VkDevice(p.get(0), d, info, VK12.VK_API_VERSION_1_2);
		}
	}

	private static String hersteller(int id) {
		return switch (id) {
			case 0x10DE -> "NVIDIA";
			case 0x1002 -> "AMD";
			case 0x8086 -> "Intel";
			case 0x5143 -> "Qualcomm";
			case 0x10005 -> "Mesa";
			default -> "0x" + Integer.toHexString(id);
		};
	}

	int merkmale(int format) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkFormatProperties p = VkFormatProperties.malloc(stack);
			VK10.vkGetPhysicalDeviceFormatProperties(geraet.getPhysicalDevice(), format, p);
			return p.optimalTilingFeatures();
		}
	}

	void schliesse() {
		if (geraet != null) VK10.vkDestroyDevice(geraet, null);
		if (melder != 0) EXTDebugUtils.vkDestroyDebugUtilsMessengerEXT(instanz, melder, null);
		VK10.vkDestroyInstance(instanz, null);
	}
}
