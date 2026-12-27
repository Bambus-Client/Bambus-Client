package de.bambus.client.turbo;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/** Zeichenbefehle von Bambus Turbo für Minecraft 26.2. */
final class TurboBild {

	private static final RenderPipeline FILTER = RenderPipeline.builder()
			.withLocation(Identifier.fromNamespaceAndPath("bambus", "pipeline/turbo"))
			.withVertexShader("core/screenquad")
			.withFragmentShader(Identifier.fromNamespaceAndPath("bambus", "core/turbo"))
			.withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.build();

	private TurboBild() {}

	/** false bei Panorama-Aufnahmen – die haben eine eigene Größe. */
	static boolean moeglich(Minecraft mc) {
		return !mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.isPanoramicMode;
	}

	/** So viele Bilder zeigt der Bildschirm pro Sekunde (60, wenn er es nicht sagt). */
	static int bildrate(Minecraft mc) {
		int hz = mc.getWindow().getRefreshRate();
		return hz > 0 ? hz : 60;
	}

	static boolean bereit() {
		return RenderSystem.getDevice().precompilePipeline(FILTER).isValid();
	}

	static RenderTarget ziel(int b, int h) {
		return new TextureTarget("Bambus Turbo", b, h, true, GpuFormat.RGBA8_UNORM);
	}

	static void zeichne(RenderTarget von, Minecraft mc) {
		try (RenderPass p = RenderSystem.getDevice().createCommandEncoder()
				.createRenderPass(() -> "Bambus Turbo", mc.gameRenderer.mainRenderTarget().getColorTextureView(), Optional.empty())) {
			p.setPipeline(FILTER);
			RenderSystem.bindDefaultUniforms(p);
			p.bindTexture("InSampler", von.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
			p.draw(3, 1, 0, 0);
		}
	}
}
