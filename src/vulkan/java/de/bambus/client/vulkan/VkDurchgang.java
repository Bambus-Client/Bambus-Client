package de.bambus.client.vulkan;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.lwjgl.vulkan.VK10;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

final class VkDurchgang implements RenderPass {

	record Bild(VkAnsicht sicht, VkAbtaster abtaster) {
	}

	private final VkGeraet geraet;
	private final VkBefehle befehle;
	private final Map<String, GpuBufferSlice> uniforms = new HashMap<>();
	private final Map<String, Bild> bilder = new HashMap<>();
	private VkRohr rohr;
	private long schmutz;
	private VkPuffer ecken, zeiger;
	private VertexFormat.IndexType zeigerArt = VertexFormat.IndexType.INT;
	private boolean ausschnitt, zu;
	private int ax, ay, ab, ah, gruppen;

	VkDurchgang(VkGeraet geraet, VkBefehle befehle) {
		this.geraet = geraet;
		this.befehle = befehle;
	}

	private void offen() {
		if (zu) throw new IllegalStateException("Render-Durchgang ist geschlossen");
	}

	@Override
	public void pushDebugGroup(Supplier<String> name) {
		offen();
		gruppen++;
	}

	@Override
	public void popDebugGroup() {
		offen();
		if (gruppen == 0) throw new IllegalStateException("Keine offene Debug-Gruppe");
		gruppen--;
	}

	@Override
	public void setPipeline(RenderPipeline p) {
		if (rohr != null && rohr.info == p) return;
		rohr = geraet.rohr(p);
		schmutz = -1;
	}

	private void merke(String name) {
		if (rohr == null || !rohr.isValid()) return;
		int i = rohr.bindung(name);
		if (i >= 0) schmutz |= 1L << i;
	}

	@Override
	public void bindTexture(String name, GpuTextureView sicht, GpuSampler abtaster) {
		if (abtaster == null || sicht == null) bilder.remove(name);
		else bilder.put(name, new Bild((VkAnsicht) sicht, (VkAbtaster) abtaster));
		merke(name);
	}

	@Override
	public void setUniform(String name, GpuBuffer p) {
		setze(name, p.slice());
	}

	@Override
	public void setUniform(String name, GpuBufferSlice s) {
		if (s.offset() % geraet.getUniformOffsetAlignment() != 0) {
			throw new IllegalArgumentException("Uniform-Versatz muss durch " + geraet.getUniformOffsetAlignment() + " teilbar sein");
		}
		setze(name, s);
	}

	private void setze(String name, GpuBufferSlice s) {
		uniforms.put(name, s);
		merke(name);
	}

	@Override
	public void enableScissor(int x, int y, int b, int h) {
		ausschnitt = true;
		ax = x;
		ay = y;
		ab = b;
		ah = h;
	}

	@Override
	public void disableScissor() {
		ausschnitt = false;
	}

	@Override
	public void setVertexBuffer(int platz, GpuBuffer p) {
		if (platz != 0) throw new IllegalArgumentException("Es gibt nur einen Vertex-Puffer, nicht " + platz);
		ecken = (VkPuffer) p;
	}

	@Override
	public void setIndexBuffer(GpuBuffer p, VertexFormat.IndexType art) {
		zeiger = (VkPuffer) p;
		zeigerArt = art;
	}

	private boolean bereit(boolean mitZeiger) {
		offen();
		if (rohr == null) throw new IllegalStateException("Ohne Pipeline lässt sich nichts zeichnen");
		if (!rohr.isValid() || ausschnitt && !schnitt()) return false;
		if (!rohr.info.getVertexFormat().getElements().isEmpty() && (ecken == null || ecken.isClosed())) return false;
		if (mitZeiger && (zeiger == null || zeiger.isClosed())) return false;
		if (schmutz != 0) geraet.bindungen.lesbar(rohr, schmutz, bilder);
		befehle.beginne();
		befehle.bindeRohr(rohr);
		if (schmutz != 0) {
			geraet.bindungen.schreibe(rohr, schmutz, uniforms, bilder);
			schmutz = 0;
		}
		if (!ausschnitt) befehle.setzeAusschnitt(0, 0, befehle.zielBreite(), befehle.zielHoehe());
		if (ecken != null && !ecken.isClosed()) befehle.bindeEcken(ecken);
		if (mitZeiger) befehle.bindeZeiger(zeiger, zeigerArt == VertexFormat.IndexType.SHORT ? VK10.VK_INDEX_TYPE_UINT16 : VK10.VK_INDEX_TYPE_UINT32);
		return true;
	}

	private boolean schnitt() {
		int x = Math.max(0, ax), y = Math.max(0, ay);
		int b = Math.min(befehle.zielBreite(), ax + ab) - x, h = Math.min(befehle.zielHoehe(), ay + ah) - y;
		if (b <= 0 || h <= 0) return false;
		befehle.setzeAusschnitt(x, y, b, h);
		return true;
	}

	@Override
	public void drawIndexed(int ersteEcke, int ersterZeiger, int anzahl, int mal) {
		if (anzahl <= 0 || mal <= 0) return;
		if (bereit(true)) VK10.vkCmdDrawIndexed(befehle.cb(), anzahl, mal, ersterZeiger, ersteEcke, 0);
	}

	@Override
	public <T> void drawMultipleIndexed(Collection<Draw<T>> alle, GpuBuffer zeigerFuerAlle, VertexFormat.IndexType artFuerAlle, Collection<String> spaeter, T was) {
		offen();
		if (artFuerAlle == null) artFuerAlle = VertexFormat.IndexType.SHORT;
		UniformUploader hochlader = this::setze;
		for (Draw<T> d : alle) {
			setIndexBuffer(d.indexBuffer() == null ? zeigerFuerAlle : d.indexBuffer(), d.indexType() == null ? artFuerAlle : d.indexType());
			setVertexBuffer(d.slot(), d.vertexBuffer());
			BiConsumer<T, UniformUploader> u = d.uniformUploaderConsumer();
			if (u != null) u.accept(was, hochlader);
			drawIndexed(0, d.firstIndex(), d.indexCount(), 1);
		}
	}

	@Override
	public void draw(int erste, int anzahl) {
		if (anzahl <= 0) return;
		if (bereit(false)) VK10.vkCmdDraw(befehle.cb(), anzahl, 1, erste, 0);
	}

	@Override
	public void close() {
		if (zu) return;
		if (gruppen > 0) throw new IllegalStateException("Debug-Gruppe ist noch offen");
		zu = true;
		befehle.schliesse(this);
	}
}
