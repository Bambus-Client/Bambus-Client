package de.bambus.client.vulkan;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.CachedPerspectiveProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

public final class VkSzene {

	public interface Welt {

		SectionRenderDispatcher.RenderSection bambus$abschnitt(int x, int y, int z);

		void bambus$dinge(PoseStack lage, boolean wesen, boolean bloecke);
	}

	public interface Hand {

		float bambus$sichtfeld(Camera kamera, float teil);

		void bambus$hand(float teil, boolean schlaeft, Matrix4f blick);
	}

	private static final float WEIT = 1e6f, HALB = 14;
	private static final int NEUE_JE_BILD = 8, TIEFE = 256, RING = 10;

	private final VkPaket paket;
	private final List<SectionRenderDispatcher.RenderSection> abschnitte = new ArrayList<>();
	private CachedPerspectiveProjectionMatrixBuffer handSicht;
	private GpuBuffer horizont;
	private Welt welt;
	private float teil;

	VkSzene(VkPaket paket) {
		this.paket = paket;
	}

	void beginne(Welt welt, float teil) {
		this.welt = welt;
		this.teil = teil;
	}

	private boolean an(String was) {
		return !paket.plan.aus(was);
	}

	void schatten() {
		Minecraft mc = Minecraft.getInstance();
		Vec3 ort = mc.gameRenderer.getMainCamera().position();
		if (an("shadowTerrain")) sammle(ort);
		Matrix4f blick = paket.schattenBlick();
		VkGelaende gelaende = paket.schattenGelaende();
		ChunkSectionsToRender was = gelaende.bereite(abschnitte, blick, ort.x + blick.m02() * WEIT, ort.y + blick.m12() * WEIT, ort.z + blick.m22() * WEIT);
		GpuSampler abtaster = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
		if (was != null) gelaende.zeichne(was, ChunkSectionLayerGroup.OPAQUE, abtaster);
		if (an("shadowEntities") || an("shadowBlockEntities")) {
			welt.bambus$dinge(new PoseStack(), an("shadowEntities"), an("shadowBlockEntities"));
			leereSammler(mc);
		}
		paket.schattenVorWasser();
		if (was != null && an("shadowTranslucent")) gelaende.zeichne(was, ChunkSectionLayerGroup.TRANSLUCENT, abtaster);
		abschnitte.clear();
	}

	private void sammle(Vec3 ort) {
		Matrix4f blick = paket.schattenBlick();
		float weite = paket.schattenWeite();
		int sicht = Minecraft.getInstance().options.getEffectiveRenderDistance(), r = Math.min(sicht, (int) Math.ceil(weite / 16));
		int cx = SectionPos.blockToSectionCoord(ort.x), cz = SectionPos.blockToSectionCoord(ort.z);
		int unten = Minecraft.getInstance().level.getMinSectionY(), oben = Minecraft.getInstance().level.getMaxSectionY(), neue = 0;
		RenderRegionCache speicher = null;
		Vector3f p = new Vector3f();
		for (int x = cx - r; x <= cx + r; x++) {
			for (int z = cz - r; z <= cz + r; z++) {
				for (int y = unten; y <= oben; y++) {
					blick.transformPosition((float) (x * 16 + 8 - ort.x), (float) (y * 16 + 8 - ort.y), (float) (z * 16 + 8 - ort.z), p);
					if (Math.abs(p.x) > weite + HALB || Math.abs(p.y) > weite + HALB || p.z > HALB || p.z < -TIEFE - HALB) continue;
					SectionRenderDispatcher.RenderSection a = welt.bambus$abschnitt(x, y, z);
					if (a == null) continue;
					if (a.getSectionMesh().hasRenderableLayers()) {
						abschnitte.add(a);
					} else if (neue < NEUE_JE_BILD && a.getSectionMesh() == CompiledSectionMesh.UNCOMPILED && a.isDirty() && a.hasAllNeighbors()) {
						neue++;
						if (speicher == null) speicher = new RenderRegionCache();
						a.rebuildSectionAsync(speicher);
						a.setNotDirty();
					}
				}
			}
		}
	}

	private static void leereSammler(Minecraft mc) {
		mc.gameRenderer.getFeatureRenderDispatcher().renderAllFeatures();
		mc.renderBuffers().bufferSource().endBatch();
	}

	void horizont(Vector4f farbe) {
		if (horizont == null) horizont = trichter();
		GpuBufferSlice lage = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrix(), farbe, new Vector3f(), new Matrix4f());
		RenderTarget ziel = Minecraft.getInstance().getMainRenderTarget();
		try (RenderPass d = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Bambus Horizont", ziel.getColorTextureView(), OptionalInt.empty(),
				ziel.getDepthTextureView(), OptionalDouble.empty())) {
			d.setPipeline(RenderPipelines.SKY);
			RenderSystem.bindDefaultUniforms(d);
			d.setUniform("DynamicTransforms", lage);
			d.setVertexBuffer(0, horizont);
			d.draw(0, RING);
		}
	}

	private static GpuBuffer trichter() {
		try (MemoryStack s = MemoryStack.stackPush()) {
			ByteBuffer b = s.malloc(RING * 12);
			b.putFloat(0).putFloat(-64).putFloat(0);
			for (int i = 0; i < RING - 1; i++) {
				double w = Math.toRadians(45 * i - 180);
				b.putFloat((float) (-512 * Math.cos(w))).putFloat(16).putFloat((float) (512 * Math.sin(w)));
			}
			return RenderSystem.getDevice().createBuffer(() -> "Bambus Horizont", GpuBuffer.USAGE_VERTEX, b.flip());
		}
	}

	void hand() {
		Minecraft mc = Minecraft.getInstance();
		Hand hand = (Hand) mc.gameRenderer;
		if (handSicht == null) handSicht = new CachedPerspectiveProjectionMatrixBuffer("Bambus Hand", 0.05f, 100);
		boolean schlaeft = mc.getCameraEntity() instanceof LivingEntity w && w.isSleeping();
		Matrix4fStack lage = RenderSystem.getModelViewStack();
		lage.pushMatrix().identity();
		RenderSystem.backupProjectionMatrix();
		RenderSystem.setProjectionMatrix(handSicht.getBuffer(mc.getWindow().getWidth(), mc.getWindow().getHeight(), hand.bambus$sichtfeld(mc.gameRenderer.getMainCamera(), teil)), ProjectionType.PERSPECTIVE);
		try {
			hand.bambus$hand(teil, schlaeft, new Matrix4f());
			leereSammler(mc);
		} finally {
			RenderSystem.restoreProjectionMatrix();
			lage.popMatrix();
		}
	}

	void schliesse() {
		if (handSicht != null) handSicht.close();
		if (horizont != null) horizont.close();
	}
}
