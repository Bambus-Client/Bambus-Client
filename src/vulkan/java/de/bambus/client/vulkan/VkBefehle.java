package de.bambus.client.vulkan;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.GpuFence;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuQuery;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.KHRDynamicRendering;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkBufferCopy;
import org.lwjgl.vulkan.VkBufferImageCopy;
import org.lwjgl.vulkan.VkClearAttachment;
import org.lwjgl.vulkan.VkClearColorValue;
import org.lwjgl.vulkan.VkClearDepthStencilValue;
import org.lwjgl.vulkan.VkClearRect;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkImageCopy;
import org.lwjgl.vulkan.VkImageMemoryBarrier;
import org.lwjgl.vulkan.VkImageSubresourceRange;
import org.lwjgl.vulkan.VkMemoryBarrier;
import org.lwjgl.vulkan.VkRect2D;
import org.lwjgl.vulkan.VkRenderingAttachmentInfo;
import org.lwjgl.vulkan.VkRenderingInfo;
import org.lwjgl.vulkan.VkViewport;

import java.nio.ByteBuffer;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Supplier;

final class VkBefehle implements CommandEncoder {

	private static final long GENUG_GELIEHEN = 192L << 20;

	private final VkGeraet geraet;
	private VkRahmen rahmen;
	private VkCommandBuffer cb;
	private VkDurchgang durchgang;

	private VkTextur farbe, tiefe;
	private long farbSicht, tiefSicht;
	private int breite, hoehe;
	private OptionalInt loescheFarbe = OptionalInt.empty();
	private OptionalDouble loescheTiefe = OptionalDouble.empty();
	private boolean laeuft;
	private VkSatz satz;
	private int[] einzeln = {-1};

	private long rohr, ecken, eckenVersatz, zeiger, zeigerVersatz;
	private int zeigerArt = -1, sx = -1, sy, sb, sh, bildB = -1, bildH = -1;
	private boolean leerGebunden;

	VkBefehle(VkGeraet geraet) {
		this.geraet = geraet;
	}

	VkRahmen rahmen() {
		return rahmen;
	}

	void setzeRahmen(VkRahmen r) {
		rahmen = r;
		cb = r.haupt;
		rohr = 0;
		ecken = -1;
		zeiger = -1;
		zeigerArt = -1;
		sx = -1;
		bildB = -1;
		leerGebunden = false;
	}

	VkCommandBuffer frei() {
		if (durchgang != null) throw new IllegalStateException("Erst den offenen Render-Durchgang schließen");
		beende();
		return cb;
	}

	static void schranke(VkCommandBuffer cb, int vonStufe, int vonZugriff, int nachStufe, int nachZugriff) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkMemoryBarrier.Buffer b = VkMemoryBarrier.calloc(1, stack).sType$Default().srcAccessMask(vonZugriff).dstAccessMask(nachZugriff);
			VK10.vkCmdPipelineBarrier(cb, vonStufe, nachStufe, 0, b, null, null);
		}
	}

	static int stufe(int lage) {
		return switch (lage) {
			case VK10.VK_IMAGE_LAYOUT_UNDEFINED -> VK10.VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT;
			case VK10.VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL -> VK10.VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
			case VK10.VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL -> VK10.VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT | VK10.VK_PIPELINE_STAGE_LATE_FRAGMENT_TESTS_BIT;
			case VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL -> VK10.VK_PIPELINE_STAGE_VERTEX_SHADER_BIT | VK10.VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT | VK10.VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT;
			case VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL -> VK10.VK_PIPELINE_STAGE_TRANSFER_BIT;
			default -> VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT;
		};
	}

	static int zugriff(int lage) {
		return switch (lage) {
			case VK10.VK_IMAGE_LAYOUT_UNDEFINED -> 0;
			case VK10.VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL -> VK10.VK_ACCESS_COLOR_ATTACHMENT_READ_BIT | VK10.VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
			case VK10.VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL -> VK10.VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT | VK10.VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT;
			case VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL -> VK10.VK_ACCESS_SHADER_READ_BIT;
			case VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL -> VK10.VK_ACCESS_TRANSFER_READ_BIT;
			case VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL -> VK10.VK_ACCESS_TRANSFER_WRITE_BIT;
			default -> VK10.VK_ACCESS_MEMORY_READ_BIT | VK10.VK_ACCESS_MEMORY_WRITE_BIT;
		};
	}

	static void bildSchranke(VkCommandBuffer cb, long bild, int seite, int alt, int neu, int vonStufe, int vonZugriff, int nachStufe, int nachZugriff) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkImageMemoryBarrier.Buffer b = VkImageMemoryBarrier.calloc(1, stack).sType$Default()
					.oldLayout(alt).newLayout(neu).srcAccessMask(vonZugriff).dstAccessMask(nachZugriff)
					.srcQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED).image(bild);
			b.subresourceRange().set(seite, 0, VK10.VK_REMAINING_MIP_LEVELS, 0, VK10.VK_REMAINING_ARRAY_LAYERS);
			VK10.vkCmdPipelineBarrier(cb, vonStufe, nachStufe, 0, null, null, b);
		}
	}

	private void lege(VkCommandBuffer ziel, VkTextur t, int neu, boolean ganzNeu) {
		if (t.lage == VK10.VK_IMAGE_LAYOUT_UNDEFINED && !ganzNeu) {
			bildSchranke(ziel, t.vk, t.seite, t.lage, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
					VK10.VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, 0, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_ACCESS_TRANSFER_WRITE_BIT);
			t.lage = VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
			fuelle(ziel, t, 0, 1, VK10.VK_REMAINING_MIP_LEVELS);
		}
		bildSchranke(ziel, t.vk, t.seite, ganzNeu ? VK10.VK_IMAGE_LAYOUT_UNDEFINED : t.lage, neu, stufe(t.lage), zugriff(t.lage), stufe(neu), zugriff(neu));
		t.lage = neu;
		t.flecken.clear();
	}

	private static void fuelle(VkCommandBuffer cb, VkTextur t, int argb, double tiefe, int stufen) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkImageSubresourceRange bereich = VkImageSubresourceRange.calloc(stack).set(t.seite, 0, stufen, 0, VK10.VK_REMAINING_ARRAY_LAYERS);
			if (t.seite == VK10.VK_IMAGE_ASPECT_DEPTH_BIT) {
				VK10.vkCmdClearDepthStencilImage(cb, t.vk, t.lage, VkClearDepthStencilValue.calloc(stack).set((float) tiefe, 0), bereich);
			} else {
				VK10.vkCmdClearColorImage(cb, t.vk, t.lage, farbwert(VkClearColorValue.calloc(stack), argb), bereich);
			}
		}
	}

	private static VkClearColorValue farbwert(VkClearColorValue w, int argb) {
		return w.float32(0, (argb >> 16 & 255) / 255f).float32(1, (argb >> 8 & 255) / 255f).float32(2, (argb & 255) / 255f).float32(3, (argb >>> 24) / 255f);
	}

	void setzeSatz(VkSatz s) {
		if (s == null ? satz == null : s.gleich(satz)) return;
		beende();
		satz = s;
	}

	void lesbar(VkBild b) {
		if (b.lage == VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL) return;
		beende();
		b.lege(cb, VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
	}

	private void beginneSatz() {
		for (VkBild b : satz.farben()) b.legeNeu(cb, VK10.VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);
		if (satz.tiefe() != null) ziellage(satz.tiefe(), VK10.VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL, loescheTiefe.isPresent());
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkRenderingAttachmentInfo.Buffer f = VkRenderingAttachmentInfo.calloc(satz.farben().length, stack);
			for (int i = 0; i < satz.farben().length; i++) anhang(f.get(i), satz.farben()[i].stufen[0], VK10.VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, false);
			male(stack, f, satz.tiefe(), satz.tiefe() == null ? 0 : satz.tiefe().ziel(), satz.breite(), satz.hoehe());
		}
	}

	void lesbar(VkTextur t) {
		t.genutzt = rahmen.id;
		boolean ziel = satz == null ? t == farbe || t == tiefe : t == satz.tiefe();
		int soll = ziel ? VK10.VK_IMAGE_LAYOUT_GENERAL : VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
		if (t.lage == soll) return;
		if (ziel) beginne();
		beende();
		lege(cb, t, soll, false);
	}

	private void setzeZiel(VkTextur f, long fs, VkTextur t, long ts, int b, int h, OptionalInt lf, OptionalDouble lt) {
		if (f == farbe && fs == farbSicht && t == tiefe && ts == tiefSicht && lf.isEmpty() && lt.isEmpty()) return;
		beende();
		farbe = f;
		farbSicht = fs;
		tiefe = t;
		tiefSicht = ts;
		breite = b;
		hoehe = h;
		loescheFarbe = lf;
		loescheTiefe = lt;
	}

	private void ziellage(VkTextur t, int lage, boolean ganzNeu) {
		t.genutzt = rahmen.id;
		lege(cb, t, t.lage == VK10.VK_IMAGE_LAYOUT_GENERAL ? VK10.VK_IMAGE_LAYOUT_GENERAL : lage, ganzNeu && t.getMipLevels() == 1);
	}

	void beginne() {
		if (laeuft) return;
		laeuft = true;
		if (satz != null) {
			beginneSatz();
			return;
		}
		ziellage(farbe, VK10.VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, loescheFarbe.isPresent());
		if (tiefe != null) ziellage(tiefe, VK10.VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL, loescheTiefe.isPresent());
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkRenderingAttachmentInfo.Buffer f = VkRenderingAttachmentInfo.calloc(1, stack);
			anhang(f.get(0), farbSicht, farbe.lage, loescheFarbe.isPresent());
			if (loescheFarbe.isPresent()) farbwert(f.get(0).clearValue().color(), loescheFarbe.getAsInt());
			male(stack, f, tiefe, tiefSicht, breite, hoehe);
		}
	}

	private void male(MemoryStack stack, VkRenderingAttachmentInfo.Buffer farben, VkTextur tief, long sicht, int b, int h) {
		VkRenderingInfo info = VkRenderingInfo.calloc(stack).sType(KHRDynamicRendering.VK_STRUCTURE_TYPE_RENDERING_INFO_KHR)
				.layerCount(1).pColorAttachments(farben);
		info.renderArea().extent().set(b, h);
		if (tief != null) {
			VkRenderingAttachmentInfo t = VkRenderingAttachmentInfo.calloc(stack);
			anhang(t, sicht, tief.lage, loescheTiefe.isPresent());
			if (loescheTiefe.isPresent()) t.clearValue().depthStencil().depth((float) loescheTiefe.getAsDouble());
			info.pDepthAttachment(t);
		}
		KHRDynamicRendering.vkCmdBeginRenderingKHR(cb, info);
		if (bildB != b || bildH != h) setzeSicht(b, h);
		loescheFarbe = OptionalInt.empty();
		loescheTiefe = OptionalDouble.empty();
	}

	void setzeSicht(int b, int h) {
		bildB = b;
		bildH = h;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VK10.vkCmdSetViewport(cb, 0, VkViewport.calloc(1, stack).width(b).height(h).minDepth(0).maxDepth(1));
		}
	}

	private static void anhang(VkRenderingAttachmentInfo a, long sicht, int lage, boolean loeschen) {
		a.sType(KHRDynamicRendering.VK_STRUCTURE_TYPE_RENDERING_ATTACHMENT_INFO_KHR).imageView(sicht).imageLayout(lage)
				.loadOp(loeschen ? VK10.VK_ATTACHMENT_LOAD_OP_CLEAR : VK10.VK_ATTACHMENT_LOAD_OP_LOAD).storeOp(VK10.VK_ATTACHMENT_STORE_OP_STORE);
	}

	void beende() {
		if (laeuft) {
			KHRDynamicRendering.vkCmdEndRenderingKHR(cb);
			laeuft = false;
		}
	}

	void vergissZiel() {
		beende();
		satz = null;
		farbe = tiefe = null;
		farbSicht = tiefSicht = 0;
	}

	void schliesse(VkDurchgang d) {
		if (durchgang != d) return;
		if (loescheFarbe.isPresent() || loescheTiefe.isPresent()) beginne();
		durchgang = null;
	}

	int zielBreite() {
		return satz == null ? breite : satz.breite();
	}

	int zielHoehe() {
		return satz == null ? hoehe : satz.hoehe();
	}

	void bindeRohr(VkRohr r) {
		if (satz == null && einzeln[0] != farbe.format) einzeln = new int[]{farbe.format};
		long vk = satz == null ? r.fuer(einzeln, tiefe != null) : r.fuer(satz.formate(), satz.tiefe() != null);
		if (vk != rohr) {
			rohr = vk;
			VK10.vkCmdBindPipeline(cb, VK10.VK_PIPELINE_BIND_POINT_GRAPHICS, vk);
		}
		if (r.braucheLeer && !leerGebunden) {
			leerGebunden = true;
			binde(1, geraet.leer.vk, 0);
		}
	}

	void setzeAusschnitt(int x, int y, int b, int h) {
		if (x == sx && y == sy && b == sb && h == sh) return;
		sx = x;
		sy = y;
		sb = b;
		sh = h;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkRect2D.Buffer r = VkRect2D.malloc(1, stack);
			r.offset().set(x, y);
			r.extent().set(b, h);
			VK10.vkCmdSetScissor(cb, 0, r);
		}
	}

	void bindeEcken(VkPuffer p) {
		p.gelesen = rahmen.id;
		bindeEcken(p.vk, p.versatz);
	}

	void bindeEcken(long puffer, long versatz) {
		if (ecken == puffer && eckenVersatz == versatz) return;
		ecken = puffer;
		eckenVersatz = versatz;
		binde(0, puffer, versatz);
	}

	void binde(int platz, long puffer, long versatz) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VK10.vkCmdBindVertexBuffers(cb, platz, stack.longs(puffer), stack.longs(versatz));
		}
	}

	void bindeZeiger(VkPuffer p, VertexFormat.IndexType art) {
		p.gelesen = rahmen.id;
		bindeZeiger(p.vk, p.versatz, art);
	}

	void bindeZeiger(long puffer, long versatz, VertexFormat.IndexType typ) {
		int art = typ == VertexFormat.IndexType.SHORT ? VK10.VK_INDEX_TYPE_UINT16 : VK10.VK_INDEX_TYPE_UINT32;
		if (zeiger == puffer && zeigerVersatz == versatz && zeigerArt == art) return;
		zeiger = puffer;
		zeigerVersatz = versatz;
		zeigerArt = art;
		VK10.vkCmdBindIndexBuffer(cb, puffer, versatz, art);
	}

	void kopiere(VkTextur von, VkTextur nach) {
		copyTextureToTexture(von, nach, 0, 0, 0, 0, 0, von.getWidth(0), von.getHeight(0));
	}

	void kopiereTiefe(VkTextur von, int x, int y, VkPuffer nach) {
		VkCommandBuffer c = frei();
		von.genutzt = nach.geschrieben = nach.gelesen = rahmen.id;
		lege(c, von, VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, false);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkBufferImageCopy.Buffer k = VkBufferImageCopy.calloc(1, stack).bufferOffset(nach.versatz);
			k.imageSubresource().set(VK10.VK_IMAGE_ASPECT_DEPTH_BIT, 0, 0, 1);
			k.imageOffset().set(x, y, 0);
			k.imageExtent().set(1, 1, 1);
			VK10.vkCmdCopyImageToBuffer(c, von.vk, von.lage, nach.vk, k);
		}
		nachher(c, nach);
	}

	void fuelle(VkBild b, float rot, float gruen, float blau, float alpha) {
		VkCommandBuffer c = frei();
		b.legeNeu(c, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkClearColorValue w = VkClearColorValue.calloc(stack).float32(0, rot).float32(1, gruen).float32(2, blau).float32(3, alpha);
			VkImageSubresourceRange bereich = VkImageSubresourceRange.calloc(stack).set(VK10.VK_IMAGE_ASPECT_COLOR_BIT, 0, VK10.VK_REMAINING_MIP_LEVELS, 0, 1);
			VK10.vkCmdClearColorImage(c, b.vk, b.lage, w, bereich);
		}
	}

	VkCommandBuffer cb() {
		return cb;
	}

	private static VkTextur ziel(GpuTextureView v, String was) {
		if (v.isClosed()) throw new IllegalStateException(was + " ist geschlossen");
		return ziel(v.texture(), was);
	}

	private static VkTextur ziel(GpuTexture t, String was) {
		if (t.isClosed()) throw new IllegalStateException(was + " ist geschlossen");
		if ((t.usage() & GpuTexture.USAGE_RENDER_ATTACHMENT) == 0) throw new IllegalStateException(was + " braucht USAGE_RENDER_ATTACHMENT");
		if (t.getDepthOrLayers() > 1) throw new UnsupportedOperationException(was + " darf nur eine Ebene haben");
		return (VkTextur) t;
	}

	private static VkTextur farbziel(GpuTexture t) {
		if (!t.getFormat().hasColorAspect()) throw new IllegalStateException("Keine Farbtextur");
		return ziel(t, "Farbtextur");
	}

	private static VkTextur tiefziel(GpuTexture t) {
		if (!t.getFormat().hasDepthAspect()) throw new IllegalStateException("Keine Tiefentextur");
		return ziel(t, "Tiefentextur");
	}

	@Override
	public RenderPass createRenderPass(Supplier<String> name, GpuTextureView farbe, OptionalInt loeschen) {
		return createRenderPass(name, farbe, loeschen, null, OptionalDouble.empty());
	}

	@Override
	public RenderPass createRenderPass(Supplier<String> name, GpuTextureView f, OptionalInt lf, GpuTextureView t, OptionalDouble lt) {
		if (durchgang != null) throw new IllegalStateException("Erst den offenen Render-Durchgang schließen");
		VkTextur ft = ziel(f, "Farbtextur"), tt = t == null ? null : ziel(t, "Tiefentextur");
		setzeZiel(ft, ((VkAnsicht) f).ziel(), tt, tt == null ? 0 : ((VkAnsicht) t).ziel(), f.getWidth(0), f.getHeight(0), lf, tt == null ? OptionalDouble.empty() : lt);
		VkPaket paket = geraet.paket != null && geraet.paket.zeichnet(ft) ? geraet.paket : null;
		if (paket == null) setzeSatz(null);
		durchgang = new VkDurchgang(geraet, this, paket);
		return durchgang;
	}

	void loesche(VkTextur t, int argb, double wert) {
		VkCommandBuffer c = frei();
		t.genutzt = rahmen.id;
		lege(c, t, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, t.getMipLevels() == 1);
		fuelle(c, t, argb, wert, 1);
		t.flecken.add(new int[]{0, 0, 0, 0, t.getWidth(0), t.getHeight(0)});
	}

	@Override
	public void clearColorTexture(GpuTexture t, int argb) {
		loesche(farbziel(t), argb, 0);
	}

	@Override
	public void clearColorAndDepthTextures(GpuTexture f, int argb, GpuTexture t, double wert) {
		VkTextur ft = farbziel(f), tt = tiefziel(t);
		loesche(ft, argb, 0);
		loesche(tt, 0, wert);
	}

	@Override
	public void clearColorAndDepthTextures(GpuTexture f, int argb, GpuTexture t, double wert, int x, int y, int b, int h) {
		VkTextur ft = farbziel(f), tt = tiefziel(t);
		if (x < 0 || y < 0 || b <= 0 || h <= 0 || x + b > f.getWidth(0) || y + h > f.getHeight(0)) {
			throw new IllegalArgumentException("Bereich liegt außerhalb der Textur");
		}
		frei();
		satz = null;
		setzeZiel(ft, ft.ziel(), tt, tt.ziel(), f.getWidth(0), f.getHeight(0), OptionalInt.empty(), OptionalDouble.empty());
		beginne();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkClearAttachment.Buffer a = VkClearAttachment.calloc(2, stack);
			a.get(0).aspectMask(VK10.VK_IMAGE_ASPECT_COLOR_BIT).colorAttachment(0);
			farbwert(a.get(0).clearValue().color(), argb);
			a.get(1).aspectMask(VK10.VK_IMAGE_ASPECT_DEPTH_BIT).clearValue().depthStencil().depth((float) wert);
			VkClearRect.Buffer r = VkClearRect.calloc(1, stack).layerCount(1);
			r.rect().offset().set(x, y);
			r.rect().extent().set(b, h);
			VK10.vkCmdClearAttachments(cb, a, r);
		}
	}

	@Override
	public void clearDepthTexture(GpuTexture t, double wert) {
		if (geraet.paket != null && geraet.paket.behaeltTiefe(t)) return;
		loesche(tiefziel(t), 0, wert);
	}

	private static VkPuffer puffer(GpuBuffer p, int nutzung, String was) {
		if (p.isClosed()) throw new IllegalStateException("Puffer ist geschlossen");
		if ((p.usage() & nutzung) != nutzung) throw new IllegalStateException("Puffer braucht " + was);
		return (VkPuffer) p;
	}

	private static void passt(GpuBufferSlice s, long laenge) {
		if (laenge > s.length() || s.offset() < 0 || s.offset() + s.length() > s.buffer().size()) {
			throw new IllegalArgumentException(laenge + " Bytes passen nicht in den Puffer (" + s.offset() + "+" + s.length() + " von " + s.buffer().size() + ")");
		}
	}

	@Override
	public void writeToBuffer(GpuBufferSlice s, ByteBuffer daten) {
		if (durchgang != null) frei();
		VkPuffer p = puffer(s.buffer(), GpuBuffer.USAGE_COPY_DST, "USAGE_COPY_DST");
		passt(s, daten.remaining());
		if (daten.hasRemaining()) schreibe(p, s.offset(), daten);
	}

	void schreibe(VkPuffer p, long versatz, ByteBuffer daten) {
		if (p.strom) throw new IllegalStateException("Puffer gilt nur für einen Aufruf");
		int n = daten.remaining();
		VkRahmen.Stelle q = rahmen.leihe(n);
		MemoryUtil.memCopy(MemoryUtil.memAddress(daten), q.adresse(), n);
		if (p.gelesen == rahmen.id) {
			kopiere(frei(), q.puffer(), q.versatz(), p, versatz, n);
		} else {
			boolean frisch = p.gelesen == 0 && p.geschrieben == 0;
			VkCommandBuffer hoch = rahmen.hoch(!frisch);
			if (p.geschrieben != rahmen.id) {
				p.geschrieben = rahmen.id;
				p.schreibVon = versatz;
				p.schreibBis = versatz + n;
			} else {
				if (versatz < p.schreibBis && versatz + n > p.schreibVon) {
					schranke(hoch, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_ACCESS_TRANSFER_WRITE_BIT, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_ACCESS_TRANSFER_WRITE_BIT);
				}
				p.schreibVon = Math.min(p.schreibVon, versatz);
				p.schreibBis = Math.max(p.schreibBis, versatz + n);
			}
			kopie(hoch, q.puffer(), q.versatz(), p.vk, p.versatz + versatz, n);
		}
		entlaste();
	}

	private void entlaste() {
		if (rahmen.geliehen > GENUG_GELIEHEN && durchgang == null) geraet.reicheEin();
	}

	private static void kopie(VkCommandBuffer cb, long von, long vonVersatz, long nach, long nachVersatz, long n) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkBufferCopy.Buffer c = VkBufferCopy.malloc(1, stack).srcOffset(vonVersatz).dstOffset(nachVersatz).size(n);
			VK10.vkCmdCopyBuffer(cb, von, nach, c);
		}
	}

	private void kopiere(VkCommandBuffer c, long von, long vonVersatz, VkPuffer nach, long nachVersatz, long n) {
		nach.gelesen = nach.geschrieben = rahmen.id;
		schranke(c, VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK10.VK_ACCESS_MEMORY_WRITE_BIT,
				VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_ACCESS_TRANSFER_READ_BIT | VK10.VK_ACCESS_TRANSFER_WRITE_BIT);
		kopie(c, von, vonVersatz, nach.vk, nach.versatz + nachVersatz, n);
		nachher(c, nach);
	}

	private static void nachher(VkCommandBuffer c, VkPuffer p) {
		boolean lesen = (p.usage() & GpuBuffer.USAGE_MAP_READ) != 0;
		schranke(c, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_ACCESS_TRANSFER_WRITE_BIT,
				VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT | (lesen ? VK10.VK_PIPELINE_STAGE_HOST_BIT : 0), VK10.VK_ACCESS_MEMORY_READ_BIT | VK10.VK_ACCESS_MEMORY_WRITE_BIT);
	}

	@Override
	public GpuBuffer.MappedView mapBuffer(GpuBuffer p, boolean lesen, boolean schreiben) {
		return mapBuffer(p.slice(), lesen, schreiben);
	}

	@Override
	public GpuBuffer.MappedView mapBuffer(GpuBufferSlice s, boolean lesen, boolean schreiben) {
		if (durchgang != null) frei();
		if (!lesen && !schreiben) throw new IllegalArgumentException("Lesen oder Schreiben muss an sein");
		VkPuffer p = puffer(s.buffer(), (lesen ? GpuBuffer.USAGE_MAP_READ : 0) | (schreiben ? GpuBuffer.USAGE_MAP_WRITE : 0), "USAGE_MAP_READ oder USAGE_MAP_WRITE");
		passt(s, s.length());
		if (lesen && p.geschrieben != 0) geraet.warteAuf(p.geschrieben, Long.MAX_VALUE);
		return new VkPuffer.Abbild(MemoryUtil.memByteBuffer(p.abgebildet + s.offset(), (int) s.length()));
	}

	@Override
	public void copyToBuffer(GpuBufferSlice von, GpuBufferSlice nach) {
		VkCommandBuffer c = frei();
		VkPuffer a = puffer(von.buffer(), GpuBuffer.USAGE_COPY_SRC, "USAGE_COPY_SRC"), b = puffer(nach.buffer(), GpuBuffer.USAGE_COPY_DST, "USAGE_COPY_DST");
		if (von.length() != nach.length()) throw new IllegalArgumentException("Beide Bereiche müssen gleich groß sein");
		passt(von, von.length());
		passt(nach, nach.length());
		a.gelesen = rahmen.id;
		kopiere(c, a.vk, a.versatz + von.offset(), b, nach.offset(), von.length());
	}

	private static VkTextur kopierziel(GpuTexture t, int stufe, int ebene, int x, int y, int b, int h) {
		if (t.isClosed()) throw new IllegalStateException("Textur ist geschlossen");
		if ((t.usage() & GpuTexture.USAGE_COPY_DST) == 0) throw new IllegalStateException("Textur braucht USAGE_COPY_DST");
		if (stufe < 0 || stufe >= t.getMipLevels()) throw new IllegalArgumentException("Falsche Mip-Stufe " + stufe);
		if (ebene < 0 || ebene >= t.getDepthOrLayers()) throw new UnsupportedOperationException("Falsche Ebene " + ebene);
		if (x < 0 || y < 0 || x + b > t.getWidth(stufe) || y + h > t.getHeight(stufe)) {
			throw new IllegalArgumentException(b + "x" + h + " bei " + x + "," + y + " passt nicht in " + t.getWidth(stufe) + "x" + t.getHeight(stufe));
		}
		return (VkTextur) t;
	}

	@Override
	public void writeToTexture(GpuTexture t, NativeImage bild) {
		if (bild.getWidth() != t.getWidth(0) || bild.getHeight() != t.getHeight(0)) {
			throw new IllegalArgumentException("Bild " + bild.getWidth() + "x" + bild.getHeight() + " passt nicht zur Textur " + t.getWidth(0) + "x" + t.getHeight(0));
		}
		writeToTexture(t, bild, 0, 0, 0, 0, bild.getWidth(), bild.getHeight(), 0, 0);
	}

	@Override
	public void writeToTexture(GpuTexture t, NativeImage bild, int stufe, int ebene, int x, int y, int b, int h, int vonX, int vonY) {
		if (vonX < 0 || vonY < 0 || vonX + b > bild.getWidth() || vonY + h > bild.getHeight()) throw new IllegalArgumentException("Ausschnitt liegt außerhalb des Bildes");
		int teile = bild.format().components();
		long zeile = (long) bild.getWidth() * teile;
		lade(kopierziel(t, stufe, ebene, x, y, b, h), bild.getPointer() + vonY * zeile + (long) vonX * teile, zeile, teile, stufe, ebene, x, y, b, h);
	}

	@Override
	public void writeToTexture(GpuTexture t, ByteBuffer daten, NativeImage.Format format, int stufe, int ebene, int x, int y, int b, int h) {
		int teile = format.components();
		if ((long) b * h * teile > daten.remaining()) throw new IllegalArgumentException("Zu wenig Bilddaten");
		lade(kopierziel(t, stufe, ebene, x, y, b, h), MemoryUtil.memAddress(daten), (long) b * teile, teile, stufe, ebene, x, y, b, h);
	}

	private void lade(VkTextur t, long quelle, long zeile, int teile, int stufe, int ebene, int x, int y, int b, int h) {
		if (durchgang != null) frei();
		if (b <= 0 || h <= 0) return;
		if (t.getFormat() == TextureFormat.DEPTH32) throw new IllegalArgumentException("Tiefentexturen lassen sich nicht hochladen");
		int punkt = t.getFormat().pixelSize();
		VkRahmen.Stelle q = rahmen.leihe((long) b * h * punkt);
		fuelleStelle(q.adresse(), punkt, quelle, zeile, teile, b, h);

		boolean spaeter = t.genutzt == rahmen.id;
		VkCommandBuffer c = spaeter ? frei() : rahmen.hoch(false);
		if (t.lage != VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL || t.trifft(stufe, ebene, x, y, b, h)) {
			lege(c, t, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
					t.getMipLevels() == 1 && t.ebenen == 1 && b == t.getWidth(0) && h == t.getHeight(0));
		}
		t.flecken.add(new int[]{stufe, ebene, x, y, b, h});
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VK10.vkCmdCopyBufferToImage(c, q.puffer(), t.vk, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, stelle(stack, t, q.versatz(), stufe, ebene, x, y, b, h));
		}
		entlaste();
	}

	private static VkBufferImageCopy.Buffer stelle(MemoryStack stack, VkTextur t, long versatz, int stufe, int ebene, int x, int y, int b, int h) {
		VkBufferImageCopy.Buffer c = VkBufferImageCopy.calloc(1, stack).bufferOffset(versatz);
		c.imageSubresource().set(t.seite, stufe, ebene, 1);
		c.imageOffset().set(x, y, 0);
		c.imageExtent().set(b, h, 1);
		return c;
	}

	private static void fuelleStelle(long ziel, int punkt, long quelle, long zeile, int teile, int b, int h) {
		if (punkt == teile) {
			long breit = (long) b * punkt;
			if (breit == zeile) MemoryUtil.memCopy(quelle, ziel, breit * h);
			else for (int y = 0; y < h; y++) MemoryUtil.memCopy(quelle + y * zeile, ziel + y * breit, breit);
			return;
		}
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < b; x++) {
				long von = quelle + y * zeile + (long) x * teile, nach = ziel + ((long) y * b + x) * punkt;
				for (int i = 0; i < punkt; i++) MemoryUtil.memPutByte(nach + i, i < teile ? MemoryUtil.memGetByte(von + i) : (byte) (i == 3 ? -1 : 0));
			}
		}
	}

	@Override
	public void copyTextureToBuffer(GpuTexture t, GpuBuffer p, long versatz, Runnable danach, int stufe) {
		copyTextureToBuffer(t, p, versatz, danach, stufe, 0, 0, t.getWidth(stufe), t.getHeight(stufe));
	}

	private static VkTextur kopierquelle(GpuTexture t, int stufe, int x, int y, int b, int h) {
		if (t.isClosed()) throw new IllegalStateException("Textur ist geschlossen");
		if ((t.usage() & GpuTexture.USAGE_COPY_SRC) == 0) throw new IllegalArgumentException("Textur braucht USAGE_COPY_SRC");
		if (stufe < 0 || stufe >= t.getMipLevels()) throw new IllegalArgumentException("Falsche Mip-Stufe " + stufe);
		if (t.getDepthOrLayers() > 1) throw new UnsupportedOperationException("Texturen mit mehreren Ebenen lassen sich nicht kopieren");
		if (x < 0 || y < 0 || x + b > t.getWidth(stufe) || y + h > t.getHeight(stufe)) throw new IllegalArgumentException("Ausschnitt liegt außerhalb der Textur");
		return (VkTextur) t;
	}

	@Override
	public void copyTextureToBuffer(GpuTexture gt, GpuBuffer gp, long versatz, Runnable danach, int stufe, int x, int y, int b, int h) {
		VkCommandBuffer c = frei();
		VkTextur t = kopierquelle(gt, stufe, x, y, b, h);
		VkPuffer p = puffer(gp, GpuBuffer.USAGE_COPY_DST, "USAGE_COPY_DST");
		if ((long) b * h * t.getFormat().pixelSize() + versatz > p.size()) throw new IllegalArgumentException("Puffer ist zu klein");
		t.genutzt = rahmen.id;
		p.gelesen = p.geschrieben = rahmen.id;
		lege(c, t, VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, false);
		schranke(c, VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK10.VK_ACCESS_MEMORY_WRITE_BIT, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_ACCESS_TRANSFER_WRITE_BIT);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VK10.vkCmdCopyImageToBuffer(c, t.vk, t.lage, p.vk, stelle(stack, t, p.versatz + versatz, stufe, 0, x, y, b, h));
		}
		nachher(c, p);
		RenderSystem.queueFencedTask(danach);
	}

	@Override
	public void copyTextureToTexture(GpuTexture von, GpuTexture nach, int stufe, int nachX, int nachY, int vonX, int vonY, int b, int h) {
		VkCommandBuffer c = frei();
		VkTextur q = kopierquelle(von, stufe, vonX, vonY, b, h), z = kopierziel(nach, stufe, 0, nachX, nachY, b, h);
		if (nach.getDepthOrLayers() > 1) throw new UnsupportedOperationException("Texturen mit mehreren Ebenen lassen sich nicht kopieren");
		if (b <= 0 || h <= 0) return;
		q.genutzt = z.genutzt = rahmen.id;
		if (q == z) {
			lege(c, q, VK10.VK_IMAGE_LAYOUT_GENERAL, false);
		} else {
			lege(c, q, VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, false);
			lege(c, z, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, false);
			z.flecken.add(new int[]{0, 0, 0, 0, z.getWidth(0), z.getHeight(0)});
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkImageCopy.Buffer k = VkImageCopy.calloc(1, stack);
			k.srcSubresource().set(q.seite, 0, 0, 1);
			k.dstSubresource().set(z.seite, 0, 0, 1);
			k.srcOffset().set(vonX, vonY, 0);
			k.dstOffset().set(nachX, nachY, 0);
			k.extent().set(b, h, 1);
			VK10.vkCmdCopyImage(c, q.vk, q.lage, z.vk, z.lage, k);
		}
	}

	@Override
	public void presentTexture(GpuTextureView v) {
		VkCommandBuffer c = frei();
		VkTextur t = ziel(v, "Bild");
		if (!t.getFormat().hasColorAspect()) throw new IllegalStateException("Nur Farbtexturen lassen sich anzeigen");
		long bild = geraet.fenster.hole();
		if (bild == 0) return;
		t.genutzt = rahmen.id;
		lege(c, t, VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, false);
		geraet.fenster.zeichne(c, t, bild);
	}

	@Override
	public GpuFence createFence() {
		if (durchgang != null) frei();
		return new VkZaun(geraet, rahmen.id);
	}

	@Override
	public GpuQuery timerQueryBegin() {
		return geraet.uhr.starte(frei());
	}

	@Override
	public void timerQueryEnd(GpuQuery a) {
		geraet.uhr.beende(frei(), (VkAbfrage) a, rahmen.id);
	}
}
