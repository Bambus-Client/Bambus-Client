package de.bambus.client.vulkan;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicUniforms;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.chunk.SectionBuffers;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.system.MemoryUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

public final class VkGelaende {

	static final int BEFEHL = 20;
	private static final int ABSCHNITT = 16;
	private static final ChunkSectionLayer[] EBENEN = ChunkSectionLayer.values();

	private static final class Liste {
		private long ecken, zeiger, befehle;
		private VertexFormat.IndexType art;
		private int anzahl, platz;

		private void dazu(int zeigerZahl, int ersterZeiger, int ersteEcke, int abschnitt) {
			if (anzahl == platz) {
				platz = Math.max(256, platz * 2);
				befehle = MemoryUtil.nmemReallocChecked(befehle, (long) platz * BEFEHL);
			}
			long a = befehle + (long) anzahl++ * BEFEHL;
			MemoryUtil.memPutInt(a, zeigerZahl);
			MemoryUtil.memPutInt(a + 4, 1);
			MemoryUtil.memPutInt(a + 8, ersterZeiger);
			MemoryUtil.memPutInt(a + 12, ersteEcke);
			MemoryUtil.memPutInt(a + 16, abschnitt);
		}
	}

	private final VkGeraet geraet;
	private final List<List<Liste>> listen = new ArrayList<>();
	private final List<Liste> frei = new ArrayList<>();
	private final List<VkPuffer> benutzt = new ArrayList<>();
	private final List<SectionBuffers> durchsichtig = new ArrayList<>();
	private final VkRohr[] rohre = new VkRohr[EBENEN.length];
	private final int[] bereiche = new int[16];
	private int[] durchsichtigVon = new int[256];
	private long abschnitte, rahmen;
	private int abschnittPlatz, anzahl, meisteZeiger;
	private ChunkSectionsToRender stand;
	private GpuBufferSlice gemeinsam;

	VkGelaende(VkGeraet geraet) {
		this.geraet = geraet;
		for (int i = 0; i < EBENEN.length; i++) listen.add(new ArrayList<>());
	}

	private boolean moeglich() {
		if (!geraet.kannViele || !VkSeiten.moeglich() || Minecraft.getInstance().wireframe) return false;
		for (int i = 0; i < EBENEN.length; i++) {
			rohre[i] = geraet.gelaendeRohr(EBENEN[i].pipeline());
			if (!rohre[i].isValid()) return false;
		}
		return true;
	}

	public ChunkSectionsToRender bereite(List<SectionRenderDispatcher.RenderSection> sichtbar, Matrix4fc blick, double x, double y, double z) {
		stand = null;
		if (!moeglich()) return null;
		leere();
		rahmen = geraet.befehle.rahmen().id;
		long jetzt = Util.getMillis();
		for (int i = 0, n = sichtbar.size(); i < n; i++) nimm(sichtbar.get(i), jetzt, x, y, z);
		for (int i = durchsichtig.size() - 1; i >= 0; i--) nimmDurchsichtige(durchsichtig.get(i), durchsichtigVon[i]);
		durchsichtig.clear();

		GpuTextureView atlas = Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView();
		gemeinsam = RenderSystem.getDynamicUniforms().writeChunkSections(
				new DynamicUniforms.ChunkSectionInfo(new Matrix4f(blick), 0, 0, 0, 1, atlas.getWidth(0), atlas.getHeight(0)))[0];
		EnumMap<ChunkSectionLayer, List<RenderPass.Draw<GpuBufferSlice[]>>> leer = new EnumMap<>(ChunkSectionLayer.class);
		for (ChunkSectionLayer e : EBENEN) leer.put(e, List.of());
		return stand = new ChunkSectionsToRender(atlas, leer, 0, new GpuBufferSlice[]{gemeinsam});
	}

	private void leere() {
		for (List<Liste> l : listen) {
			for (Liste e : l) e.anzahl = 0;
			frei.addAll(l);
			l.clear();
		}
		benutzt.clear();
		anzahl = 0;
		meisteZeiger = 0;
	}

	private void nimm(SectionRenderDispatcher.RenderSection a, long jetzt, double x, double y, double z) {
		SectionMesh netz = a.getSectionMesh();
		if (!netz.hasRenderableLayers()) return;
		BlockPos ort = a.getRenderOrigin();
		int nummer = -1;
		for (ChunkSectionLayer ebene : EBENEN) {
			SectionBuffers s = netz.getBuffers(ebene);
			if (s == null || s.getVertexBuffer().isClosed()) continue;
			if (nummer < 0) nummer = merke(ort, a.getVisibility(jetzt));
			if (s.getIndexBuffer() == null) {
				nimmFlaechen(ebene, s, nummer, (float) (x - ort.getX()), (float) (y - ort.getY()), (float) (z - ort.getZ()));
			} else if (!s.getIndexBuffer().isClosed()) {
				if (durchsichtig.size() == durchsichtigVon.length) durchsichtigVon = Arrays.copyOf(durchsichtigVon, durchsichtigVon.length * 2);
				durchsichtigVon[durchsichtig.size()] = nummer;
				durchsichtig.add(s);
			}
		}
	}

	private int merke(BlockPos ort, float sichtbar) {
		if (anzahl == abschnittPlatz) {
			abschnittPlatz = Math.max(1024, abschnittPlatz * 2);
			abschnitte = MemoryUtil.nmemReallocChecked(abschnitte, (long) abschnittPlatz * ABSCHNITT);
		}
		long a = abschnitte + (long) anzahl * ABSCHNITT;
		MemoryUtil.memPutInt(a, ort.getX());
		MemoryUtil.memPutInt(a + 4, ort.getY());
		MemoryUtil.memPutInt(a + 8, ort.getZ());
		MemoryUtil.memPutFloat(a + 12, sichtbar);
		return anzahl++;
	}

	private void nimmFlaechen(ChunkSectionLayer ebene, SectionBuffers s, int nummer, float x, float y, float z) {
		VkPuffer p = benutze(s.getVertexBuffer());
		int ecke = (int) (p.versatz / VkSeiten.ECKE), alle = s.getIndexCount() / 6;
		Liste l = liste(ebene, p.vk, 0, null);
		if (p.seiten == null || p.seiten.flaechen() != alle || !ebene.pipeline().isCull()) {
			zeichne(l, 0, alle, ecke, nummer);
			return;
		}
		int n = p.seiten.bereiche(x, y, z, bereiche);
		for (int i = 0; i < n; i += 2) zeichne(l, bereiche[i], bereiche[i + 1], ecke, nummer);
	}

	private void zeichne(Liste l, int von, int bis, int ecke, int nummer) {
		int n = (bis - von) * 6;
		meisteZeiger = Math.max(meisteZeiger, n);
		l.dazu(n, 0, ecke + von * 4, nummer);
	}

	private void nimmDurchsichtige(SectionBuffers s, int nummer) {
		VkPuffer p = benutze(s.getVertexBuffer()), z = benutze(s.getIndexBuffer());
		liste(ChunkSectionLayer.TRANSLUCENT, p.vk, z.vk, s.getIndexType())
				.dazu(s.getIndexCount(), (int) (z.versatz / s.getIndexType().bytes), (int) (p.versatz / VkSeiten.ECKE), nummer);
	}

	private VkPuffer benutze(GpuBuffer b) {
		VkPuffer p = (VkPuffer) b;
		p.gelesen = rahmen;
		benutzt.add(p);
		return p;
	}

	private Liste liste(ChunkSectionLayer ebene, long ecken, long zeiger, VertexFormat.IndexType art) {
		List<Liste> alle = listen.get(ebene.ordinal());
		int bis = zeiger == 0 ? 0 : Math.max(0, alle.size() - 1);
		for (int i = alle.size() - 1; i >= bis; i--) {
			Liste l = alle.get(i);
			if (l.ecken == ecken && l.zeiger == zeiger && l.art == art) return l;
		}
		Liste l = frei.isEmpty() ? new Liste() : frei.removeLast();
		l.ecken = ecken;
		l.zeiger = zeiger;
		l.art = art;
		alle.add(l);
		return l;
	}

	public boolean zeichne(ChunkSectionsToRender was, ChunkSectionLayerGroup gruppe, GpuSampler abtaster) {
		if (was != stand) return false;
		boolean etwas = false;
		for (ChunkSectionLayer e : gruppe.layers()) etwas |= !listen.get(e.ordinal()).isEmpty();
		if (!etwas) return true;
		long id = geraet.befehle.rahmen().id;
		if (id != rahmen) for (VkPuffer p : benutzt) p.gelesen = id;

		RenderSystem.AutoStorageIndexBuffer flaechen = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
		VkPuffer zeiger = meisteZeiger == 0 ? null : (VkPuffer) flaechen.getBuffer(meisteZeiger);
		RenderTarget ziel = gruppe.outputTarget();
		VkRahmen.Stelle orte = kopiere(abschnitte, (long) anzahl * ABSCHNITT);
		try (VkDurchgang d = (VkDurchgang) geraet.befehle.createRenderPass(null, ziel.getColorTextureView(), OptionalInt.empty(), ziel.getDepthTextureView(), OptionalDouble.empty())) {
			RenderSystem.bindDefaultUniforms(d);
			d.bindTexture("Sampler2", Minecraft.getInstance().gameRenderer.lightTexture().getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
			d.bindTexture("Sampler0", was.textureView(), abtaster);
			d.setUniform("ChunkSection", gemeinsam);
			for (ChunkSectionLayer e : gruppe.layers()) {
				for (Liste l : listen.get(e.ordinal())) {
					if (l.anzahl == 0) continue;
					VkRahmen.Stelle befehle = kopiere(l.befehle, (long) l.anzahl * BEFEHL);
					if (l.zeiger == 0) d.zeichneViele(rohre[e.ordinal()], l.ecken, zeiger.vk, flaechen.type(), orte, befehle, l.anzahl);
					else d.zeichneViele(rohre[e.ordinal()], l.ecken, l.zeiger, l.art, orte, befehle, l.anzahl);
				}
			}
		}
		if (zeiger != null) zeiger.gelesen = id;
		return true;
	}

	private VkRahmen.Stelle kopiere(long von, long n) {
		VkRahmen.Stelle s = geraet.befehle.rahmen().leihe(n);
		MemoryUtil.memCopy(von, s.adresse(), n);
		return s;
	}

	void schliesse() {
		leere();
		for (Liste l : frei) MemoryUtil.nmemFree(l.befehle);
		frei.clear();
		MemoryUtil.nmemFree(abschnitte);
		abschnitte = 0;
		abschnittPlatz = 0;
	}
}
