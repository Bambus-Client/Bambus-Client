package de.bambus.client.turbo;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.OptionalInt;

/** Zeichenbefehle von Bambus Turbo. Für 26.x liegen eigene Fassungen in versionen/neu/src. */
final class TurboBild {

	private static final RenderPipeline FILTER = RenderPipeline.builder()
			.withLocation(Identifier.fromNamespaceAndPath("bambus", "pipeline/turbo"))
			.withVertexShader("core/screenquad")
			.withFragmentShader(Identifier.fromNamespaceAndPath("bambus", "core/turbo"))
			.withSampler("InSampler")
			.withDepthWrite(false)
			.withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
			.withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
			.build();

	private TurboBild() {}

	/** false bei Panorama-Aufnahmen – die haben eine eigene Größe. */
	static boolean moeglich(Minecraft mc) {
		return !mc.gameRenderer.isPanoramicMode();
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
		return new TextureTarget("Bambus Turbo", b, h, true);
	}

	static void zeichne(RenderTarget von, Minecraft mc) {
		try (RenderPass p = RenderSystem.getDevice().createCommandEncoder()
				.createRenderPass(() -> "Bambus Turbo", mc.getMainRenderTarget().getColorTextureView(), OptionalInt.empty())) {
			p.setPipeline(FILTER);
			RenderSystem.bindDefaultUniforms(p);
			p.bindTexture("InSampler", von.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
			p.draw(0, 3);
		}
	}
}
