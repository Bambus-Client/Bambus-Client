package de.bambus.client.vulkan;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.CompiledRenderPipeline;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.preprocessor.GlslPreprocessor;
import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.shaders.ShaderType;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.resources.Identifier;
import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.KHRPushDescriptor;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPipelineCacheCreateInfo;
import org.lwjgl.vulkan.VkPipelineLayoutCreateInfo;
import org.lwjgl.vulkan.VkQueue;
import org.lwjgl.vulkan.VkSemaphoreCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreTypeCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreWaitInfo;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;
import org.lwjgl.vulkan.VkSubmitInfo;
import org.lwjgl.vulkan.VkTimelineSemaphoreSubmitInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.Supplier;

final class VkGeraet implements GpuDevice {

	static final Logger LOG = LoggerFactory.getLogger("Bambus Vulkan");
	private static final int VORAUS = 2, LEER = 1 << 16;

	private record Quelltext(Identifier id, ShaderType art, ShaderDefines werte) {
	}

	private final VkKarte karte;
	final VkDevice vk;
	final VkQueue schlange;
	final int familie, maxUniform, maxViele;
	final boolean kannLinien, kannLogik, kannViele, kannMehrere;
	final VkSpeicher speicher;
	final VkUhr uhr;
	final VkBefehle befehle;
	final VkBindungen bindungen;
	final long zwischenspeicher;
	final VkPuffer leer;
	final VkAnsicht leeresBild, leererWuerfel;
	final VkAbtaster leererAbtaster;
	final VkGelaende gelaende = new VkGelaende(this, false);
	private enum Netz { FREI, GELAENDE, KNAPP }

	boolean abschnittLaedt;
	volatile boolean knapp;
	VkFenster fenster;

	private final Path ordner;
	final VkShader shader;
	private final Map<Integer, Integer> merkmale = new HashMap<>();
	final VkShaderwahl shaderwahl;
	VkPaket paket;
	private final long zaehler;
	private final Deque<VkRahmen> unterwegs = new ArrayDeque<>(), frei = new ArrayDeque<>();
	private final Deque<Long> gezeigt = new ArrayDeque<>();
	private final Map<String, Long> aufbauten = new HashMap<>();
	private final List<Long> setAufbauten = new ArrayList<>();
	private final Map<RenderPipeline, VkRohr> rohre = new IdentityHashMap<>(), gelaendeRohre = new IdentityHashMap<>(), knappeRohre = new IdentityHashMap<>();
	private final Map<Quelltext, String> quelltexte = new HashMap<>();
	private ShaderSource quelle;
	private long naechste = 1, erledigt;
	private boolean zu;

	VkGeraet(VkKarte karte, Path ordner) {
		this.karte = karte;
		this.ordner = ordner;
		vk = karte.geraet;
		familie = karte.familie;
		maxUniform = karte.maxUniform;
		kannLinien = karte.kannLinien;
		kannLogik = karte.kannLogik;
		kannViele = karte.kannViele;
		kannMehrere = karte.kannMehrere;
		maxViele = karte.maxViele;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			PointerBuffer p = stack.mallocPointer(1);
			VK10.vkGetDeviceQueue(vk, familie, 0, p);
			schlange = new VkQueue(p.get(0), vk);
			VkSemaphoreTypeCreateInfo art = VkSemaphoreTypeCreateInfo.calloc(stack).sType$Default().semaphoreType(VK12.VK_SEMAPHORE_TYPE_TIMELINE);
			LongBuffer l = stack.mallocLong(1);
			VkFehler.pruefe(VK10.vkCreateSemaphore(vk, VkSemaphoreCreateInfo.calloc(stack).sType$Default().pNext(art.address()), null, l), "Zähler");
			zaehler = l.get(0);
		}
		speicher = new VkSpeicher(karte.instanz, vk);
		shader = new VkShader(ordner.resolve("shader"));
		shaderwahl = new VkShaderwahl(this, ordner);
		zwischenspeicher = ladeZwischenspeicher();
		uhr = new VkUhr(this, karte.zeitTakt, karte.zeitBits);
		bindungen = new VkBindungen(this);
		befehle = new VkBefehle(this);
		naechsterRahmen();

		ByteBuffer daten = MemoryUtil.memCalloc(LEER);
		daten.putFloat(12, 1);
		leer = (VkPuffer) createBuffer(null, GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, daten);
		MemoryUtil.memFree(daten);
		leeresBild = leer(1, 0);
		leererWuerfel = leer(6, GpuTexture.USAGE_CUBEMAP_COMPATIBLE);
		leererAbtaster = new VkAbtaster(this, AddressMode.REPEAT, AddressMode.REPEAT, FilterMode.NEAREST, FilterMode.NEAREST, 1, OptionalDouble.empty());
	}

	private VkAnsicht leer(int ebenen, int nutzung) {
		VkTextur t = new VkTextur(this, nutzung | GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, "leer", TextureFormat.RGBA8, 1, 1, ebenen, 1);
		ByteBuffer punkt = MemoryUtil.memCalloc(4).put(3, (byte) -1);
		for (int i = 0; i < ebenen; i++) befehle.writeToTexture(t, punkt, com.mojang.blaze3d.platform.NativeImage.Format.RGBA, 0, i, 0, 0, 1, 1);
		MemoryUtil.memFree(punkt);
		befehle.lesbar(t);
		return new VkAnsicht(t, 0, 1);
	}

	void starte(long fensterGriff, ShaderSource quelle) {
		this.quelle = quelle;
		fenster = new VkFenster(this, fensterGriff);
		GLFW.glfwSetWindowSizeLimits(fensterGriff, -1, -1, karte.maxBild, karte.maxBild);
	}

	void spaeter(Runnable r) {
		if (zu) r.run();
		else befehle.rahmen().danach(r);
	}

	private void naechsterRahmen() {
		VkRahmen r = frei.isEmpty() ? new VkRahmen(this) : frei.pop();
		r.beginne(naechste++);
		befehle.setzeRahmen(r);
	}

	void reicheEin() {
		befehle.vergissZiel();
		VkRahmen r = befehle.rahmen();
		VkCommandBuffer hoch = r.beendeHoch();
		VkFehler.pruefe(VK10.vkEndCommandBuffer(r.haupt), "Befehle beenden");
		long warten = fenster == null ? 0 : fenster.warteAuf();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer melden = warten == 0 ? stack.longs(zaehler) : stack.longs(zaehler, fenster.melde());
			LongBuffer werte = warten == 0 ? stack.longs(r.id) : stack.longs(r.id, 0);
			VkTimelineSemaphoreSubmitInfo zeit = VkTimelineSemaphoreSubmitInfo.calloc(stack).sType$Default().pSignalSemaphoreValues(werte);
			VkSubmitInfo info = VkSubmitInfo.calloc(stack).sType$Default().pNext(zeit.address())
					.pCommandBuffers(hoch == null ? stack.pointers(r.haupt) : stack.pointers(hoch, r.haupt)).pSignalSemaphores(melden);
			if (warten != 0) {
				zeit.pWaitSemaphoreValues(stack.longs(0));
				info.waitSemaphoreCount(1).pWaitSemaphores(stack.longs(warten)).pWaitDstStageMask(stack.ints(VK10.VK_PIPELINE_STAGE_TRANSFER_BIT));
			}
			VkFehler.pruefe(VK10.vkQueueSubmit(schlange, info, 0), "Einreichen");
		}
		unterwegs.add(r);
		raeumeAuf();
		naechsterRahmen();
	}

	private void raeumeAuf() {
		if (unterwegs.isEmpty()) return;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer p = stack.mallocLong(1);
			VkFehler.pruefe(VK12.vkGetSemaphoreCounterValue(vk, zaehler, p), "Zähler lesen");
			erledigt = p.get(0);
		}
		while (!unterwegs.isEmpty() && unterwegs.peek().id <= erledigt) {
			VkRahmen r = unterwegs.poll();
			r.fertig();
			frei.push(r);
		}
	}

	boolean warteAuf(long rahmen, long nanos) {
		if (rahmen <= erledigt) return true;
		if (rahmen == befehle.rahmen().id) {
			if (nanos == 0) return false;
			reicheEin();
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkSemaphoreWaitInfo info = VkSemaphoreWaitInfo.calloc(stack).sType$Default().semaphoreCount(1).pSemaphores(stack.longs(zaehler)).pValues(stack.longs(rahmen));
			int r = VK12.vkWaitSemaphores(vk, info, nanos);
			if (r == VK10.VK_TIMEOUT) return false;
			VkFehler.pruefe(r, "Warten");
		}
		erledigt = Math.max(erledigt, rahmen);
		return true;
	}

	void tausche() {
		gezeigt.add(befehle.rahmen().id);
		reicheEin();
		fenster.zeige();
		if (gezeigt.size() > VORAUS) warteAuf(gezeigt.poll(), Long.MAX_VALUE);
	}

	void setzeVsync(boolean an) {
		fenster.setzeVsync(an);
	}

	GpuBuffer strom(int usage, ByteBuffer daten) {
		VkPuffer p = new VkPuffer(this, usage, daten.remaining(), 0, 0, 0, true);
		p.stroeme(daten);
		return p;
	}

	long aufbau(VkShader.Bindung[] b) {
		StringBuilder schluessel = new StringBuilder();
		for (VkShader.Bindung x : b) schluessel.append(x.art().ordinal());
		return aufbauten.computeIfAbsent(schluessel.toString(), k -> baueAufbau(b));
	}

	private long baueAufbau(VkShader.Bindung[] b) {
		if (b.length > VkBindungen.MAX) throw new IllegalArgumentException("Zu viele Bindungen: " + b.length);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkDescriptorSetLayoutBinding.Buffer alle = VkDescriptorSetLayoutBinding.calloc(b.length, stack);
			for (int i = 0; i < b.length; i++) {
				alle.get(i).binding(i).descriptorType(VkBindungen.art(b[i])).descriptorCount(1)
						.stageFlags(VK10.VK_SHADER_STAGE_VERTEX_BIT | VK10.VK_SHADER_STAGE_FRAGMENT_BIT);
			}
			LongBuffer p = stack.mallocLong(1);
			VkFehler.pruefe(VK10.vkCreateDescriptorSetLayout(vk, VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default()
					.flags(KHRPushDescriptor.VK_DESCRIPTOR_SET_LAYOUT_CREATE_PUSH_DESCRIPTOR_BIT_KHR).pBindings(alle), null, p), "Bindungen");
			setAufbauten.add(p.get(0));
			VkFehler.pruefe(VK10.vkCreatePipelineLayout(vk, VkPipelineLayoutCreateInfo.calloc(stack).sType$Default()
					.pSetLayouts(stack.longs(p.get(0))), null, p), "Pipeline-Aufbau");
			return p.get(0);
		}
	}

	boolean kann(int format, int merkmal) {
		return (merkmale.computeIfAbsent(format, karte::merkmale) & merkmal) == merkmal;
	}

	boolean kannMischen(int format) {
		return kann(format, VK10.VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BLEND_BIT);
	}

	VkRohr rohr(RenderPipeline p) {
		VkRohr r = rohre.get(p);
		if (r == null) rohre.put(p, r = baue(p, quelle, Netz.FREI, 1));
		return r;
	}

	VkRohr rohrFuerHand(RenderPipeline p) {
		return baue(p, quelle, Netz.FREI, VkPaket.HANDTIEFE);
	}

	VkRohr gelaendeRohr(RenderPipeline p, boolean knapp) {
		Map<RenderPipeline, VkRohr> alle = knapp ? knappeRohre : gelaendeRohre;
		VkRohr r = alle.get(p);
		if (r == null) alle.put(p, r = baue(p, quelle, knapp ? Netz.KNAPP : Netz.GELAENDE, 1));
		return r;
	}

	private VkRohr baue(RenderPipeline p, ShaderSource q, Netz netz, float tiefe) {
		long[] teile = new long[2];
		try {
			String v = quelltext(p, q, p.getVertexShader(), ShaderType.VERTEX), f = quelltext(p, q, p.getFragmentShader(), ShaderType.FRAGMENT);
			VkShader.Paar paar = netz != Netz.FREI ? VkShader.bereiteGelaende(v, f, felder(p.getVertexFormat()), netz == Netz.KNAPP) : VkShader.bereite(v, f, felder(p.getVertexFormat()), tiefe);
			teile[0] = modul(paar.vertex(), VkShader.Stufe.VERTEX, p.getVertexShader().toString());
			teile[1] = modul(paar.fragment(), VkShader.Stufe.FRAGMENT, p.getFragmentShader().toString());
			return new VkRohr(this, p, paar, teile[0], teile[1]);
		} catch (IllegalArgumentException e) {
			for (long m : teile) if (m != 0) VK10.vkDestroyShaderModule(vk, m, null);
			if (netz == Netz.KNAPP) LOG.info("[Bambus Vulkan] {} zeichnet mit vollen Eckpunkten: {}", p.getLocation(), e.getMessage());
			else LOG.error("[Bambus Vulkan] Pipeline {} geht nicht: {}", p.getLocation(), e.getMessage());
			return new VkRohr(this, p);
		}
	}

	private String quelltext(RenderPipeline p, ShaderSource q, Identifier id, ShaderType art) {
		Quelltext name = new Quelltext(id, art, p.getShaderDefines());
		String s = quelltexte.get(name);
		if (s != null) return s;
		s = q == null ? null : q.get(id, art);
		if (s == null) throw new IllegalArgumentException("Shader " + id + " (" + art + ") fehlt");
		s = GlslPreprocessor.injectDefines(s, p.getShaderDefines());
		quelltexte.put(name, s);
		return s;
	}

	static Map<String, VkShader.Feld> felder(VertexFormat f) {
		Map<String, VkShader.Feld> m = new HashMap<>();
		List<VertexFormatElement> teile = f.getElements();
		for (int i = 0; i < teile.size(); i++) m.put(f.getElementAttributeNames().get(i), VkRohr.feld(f, teile.get(i)));
		return m;
	}

	long modul(String quelltext, VkShader.Stufe stufe, String name) {
		ByteBuffer code = shader.uebersetze(quelltext, stufe, name);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer p = stack.mallocLong(1);
			VkFehler.pruefe(VK10.vkCreateShaderModule(vk, VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(code), null, p), "Shader " + name);
			return p.get(0);
		} finally {
			MemoryUtil.memFree(code);
		}
	}

	private Path zwischendatei() {
		return ordner.resolve("pipelines-" + Integer.toHexString((karte.name + karte.treiber).hashCode()) + ".bin");
	}

	private long ladeZwischenspeicher() {
		ByteBuffer alt = null;
		try {
			if (Files.isRegularFile(zwischendatei())) {
				byte[] b = Files.readAllBytes(zwischendatei());
				alt = MemoryUtil.memAlloc(b.length).put(b).flip();
			}
		} catch (IOException ignoriert) {
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer p = stack.mallocLong(1);
			VkPipelineCacheCreateInfo info = VkPipelineCacheCreateInfo.calloc(stack).sType$Default().pInitialData(alt);
			if (VK10.vkCreatePipelineCache(vk, info, null, p) != VK10.VK_SUCCESS) {
				VkFehler.pruefe(VK10.vkCreatePipelineCache(vk, info.pInitialData(null), null, p), "Zwischenspeicher");
			}
			return p.get(0);
		} finally {
			MemoryUtil.memFree(alt);
		}
	}

	private void sichereZwischenspeicher() {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			PointerBuffer n = stack.mallocPointer(1);
			if (VK10.vkGetPipelineCacheData(vk, zwischenspeicher, n, null) != VK10.VK_SUCCESS || n.get(0) == 0) return;
			ByteBuffer b = MemoryUtil.memAlloc((int) n.get(0));
			try {
				if (VK10.vkGetPipelineCacheData(vk, zwischenspeicher, n, b) != VK10.VK_SUCCESS) return;
				byte[] daten = new byte[(int) n.get(0)];
				b.get(0, daten);
				Files.write(zwischendatei(), daten);
			} finally {
				MemoryUtil.memFree(b);
			}
		} catch (IOException e) {
			LOG.warn("[Bambus Vulkan] Zwischenspeicher nicht gesichert: {}", e.toString());
		}
	}

	@Override
	public CommandEncoder createCommandEncoder() {
		return befehle;
	}

	@Override
	public GpuSampler createSampler(AddressMode u, AddressMode v, FilterMode klein, FilterMode gross, int anisotropie, OptionalDouble maxLod) {
		if (anisotropie < 1 || anisotropie > getMaxSupportedAnisotropy()) throw new IllegalArgumentException("Anisotropie muss zwischen 1 und " + getMaxSupportedAnisotropy() + " liegen, nicht " + anisotropie);
		return new VkAbtaster(this, u, v, klein, gross, anisotropie, maxLod);
	}

	@Override
	public GpuTexture createTexture(Supplier<String> name, int nutzung, TextureFormat format, int b, int h, int ebenen, int stufen) {
		return createTexture(name == null ? null : name.get(), nutzung, format, b, h, ebenen, stufen);
	}

	@Override
	public GpuTexture createTexture(String name, int nutzung, TextureFormat format, int b, int h, int ebenen, int stufen) {
		if (stufen < 1) throw new IllegalArgumentException("mipLevels muss mindestens 1 sein");
		if (ebenen < 1) throw new IllegalArgumentException("depthOrLayers muss mindestens 1 sein");
		if (b < 1 || h < 1 || b > karte.maxBild || h > karte.maxBild) throw new IllegalArgumentException("Texturgröße " + b + "x" + h + " geht nicht");
		if ((nutzung & GpuTexture.USAGE_CUBEMAP_COMPATIBLE) != 0) {
			if (b != h) throw new IllegalArgumentException("Würfeltexturen müssen quadratisch sein, nicht " + b + "x" + h);
			if (ebenen != 6) throw new IllegalArgumentException("Würfeltexturen brauchen 6 Ebenen, nicht " + ebenen);
		} else if (ebenen > 1) {
			throw new UnsupportedOperationException("Texturen mit mehreren Ebenen gibt es nicht");
		}
		return new VkTextur(this, nutzung, name == null ? "Textur" : name, format, b, h, ebenen, Math.min(stufen, 32 - Integer.numberOfLeadingZeros(Math.max(b, h))));
	}

	@Override
	public GpuTextureView createTextureView(GpuTexture t) {
		return createTextureView(t, 0, t.getMipLevels());
	}

	@Override
	public GpuTextureView createTextureView(GpuTexture t, int stufe, int stufen) {
		if (t.isClosed()) throw new IllegalArgumentException("Textur ist geschlossen");
		if (stufe < 0 || stufen < 1 || stufe + stufen > t.getMipLevels()) throw new IllegalArgumentException(stufen + " Mip-Stufen ab " + stufe + " gibt es nicht");
		return new VkAnsicht((VkTextur) t, stufe, stufen);
	}

	@Override
	public GpuBuffer createBuffer(Supplier<String> name, int nutzung, long groesse) {
		if (groesse <= 0) throw new IllegalArgumentException("Puffer braucht eine Größe");
		return speicher.puffer(this, nutzung, groesse);
	}

	@Override
	public GpuBuffer createBuffer(Supplier<String> name, int nutzung, ByteBuffer daten) {
		if (!daten.hasRemaining()) throw new IllegalArgumentException("Puffer ohne Daten");
		VkPuffer p = abschnittLaedt ? speicher.teil(this, nutzung, daten.remaining()) : speicher.puffer(this, nutzung, daten.remaining());
		if (p.abgebildet != 0) MemoryUtil.memCopy(MemoryUtil.memAddress(daten), p.abgebildet, daten.remaining());
		else befehle.schreibe(p, 0, daten);
		return p;
	}

	@Override
	public String getImplementationInformation() {
		return getRenderer() + " Vulkan " + getVersion() + ", " + getVendor();
	}

	@Override
	public List<String> getLastDebugMessages() {
		return List.of();
	}

	@Override
	public boolean isDebuggingEnabled() {
		return false;
	}

	@Override
	public String getVendor() {
		return karte.hersteller;
	}

	@Override
	public String getBackendName() {
		return "Vulkan (Bambus)";
	}

	@Override
	public String getVersion() {
		return karte.treiber;
	}

	@Override
	public String getRenderer() {
		return karte.name;
	}

	@Override
	public int getMaxTextureSize() {
		return karte.maxBild;
	}

	@Override
	public int getUniformOffsetAlignment() {
		return karte.uniformStufe;
	}

	@Override
	public CompiledRenderPipeline precompilePipeline(RenderPipeline p, ShaderSource q) {
		VkRohr r = rohre.get(p);
		if (r == null) rohre.put(p, r = baue(p, q == null ? quelle : q, Netz.FREI, 1));
		return r;
	}

	@Override
	public void clearPipelineCache() {
		if (paket != null) paket.vergissRohre();
		for (VkRohr r : rohre.values()) r.schliesse();
		rohre.clear();
		for (VkRohr r : gelaendeRohre.values()) r.schliesse();
		gelaendeRohre.clear();
		for (VkRohr r : knappeRohre.values()) r.schliesse();
		knappeRohre.clear();
		knapp = false;
		quelltexte.clear();
	}

	@Override
	public List<String> getEnabledExtensions() {
		return List.of("VK_KHR_dynamic_rendering", "VK_KHR_push_descriptor", "VK_KHR_swapchain");
	}

	@Override
	public int getMaxSupportedAnisotropy() {
		return Math.max(1, (int) karte.anisotropie);
	}

	@Override
	public void close() {
		if (zu) return;
		if (paket != null) paket.schliesse();
		paket = null;
		clearPipelineCache();
		reicheEin();
		VK10.vkDeviceWaitIdle(vk);
		sichereZwischenspeicher();
		raeumeAuf();
		zu = true;
		if (fenster != null) fenster.schliesse();
		leeresBild.close();
		leeresBild.textur.close();
		leererWuerfel.close();
		leererWuerfel.textur.close();
		leererAbtaster.close();
		leer.close();
		befehle.rahmen().schliesse();
		for (VkRahmen r : frei) r.schliesse();
		VkRahmen.leereFrei(this);
		for (long l : aufbauten.values()) VK10.vkDestroyPipelineLayout(vk, l, null);
		for (long l : setAufbauten) VK10.vkDestroyDescriptorSetLayout(vk, l, null);
		uhr.schliesse();
		bindungen.schliesse();
		gelaende.schliesse();
		shader.schliesse();
		VK10.vkDestroyPipelineCache(vk, zwischenspeicher, null);
		VK10.vkDestroySemaphore(vk, zaehler, null);
		VkHaupt.geschlossen();
	}
}
