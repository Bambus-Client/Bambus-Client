package de.bambus.client.turbo;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.VideoMode;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/** Zeichenbefehle von Bambus Turbo für Minecraft 26.3. */
final class TurboBild {

	private static final RenderPipeline FILTER = RenderPipeline.builder()
			.withLocation(Identifier.fromNamespaceAndPath("bambus", "pipeline/turbo"))
			.withVertexShader("core/screenquad")
			.withFragmentShader(Identifier.fromNamespaceAndPath("bambus", "core/turbo"))
			.withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.withColorTargetState(ColorTargetState.DEFAULT)
			.build();

	private TurboBild() {}

	/** false bei Panorama-Aufnahmen (eigene Größe) und Bildeffekten, die danach noch die Tiefe der Welt brauchen. */
	static boolean moeglich(Minecraft mc) {
		return !mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.isPanoramicMode
				&& mc.gameRenderer.getAppliedPostEffects().isEmpty();
	}

	/** So viele Bilder zeigt der Bildschirm pro Sekunde (60, wenn er es nicht sagt). */
	static int bildrate(Minecraft mc) {
		VideoMode modus = mc.getWindow().getActiveVideoMode();
		return modus == null || modus.getRefreshRate() <= 0 ? 60 : Math.round(modus.getRefreshRate());
	}

	static boolean bereit() {
		return RenderSystem.getCompiledPipelineNullable(FILTER) != null;
	}

	static RenderTarget ziel(int b, int h) {
		return new TextureTarget("Bambus Turbo", b, h, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
	}

	static void zeichne(RenderTarget von, Minecraft mc) {
		try (RenderPass p = RenderSystem.getDevice().createCommandEncoder()
				.createRenderPass(() -> "Bambus Turbo", mc.gameRenderer.mainRenderTarget().getColorTextureView(), Optional.empty())) {
			p.setPipeline(RenderSystem.getCompiledPipeline(FILTER));
			RenderSystem.bindDefaultUniforms(p);
			p.setUniform("InSampler", von.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
			p.draw(3, 1, 0, 0);
		}
	}
}
