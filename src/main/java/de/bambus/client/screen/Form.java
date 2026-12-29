package de.bambus.client.screen;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.BlitRenderState;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

public record Form(BlitRenderState ganz, int ecke, int groesse, boolean mitte) implements GuiElementRenderState {

	private static boolean geht = true, offen, offenMitte;
	private static int offenEcke, offenGroesse;

	static boolean zeichne(GuiGraphics g, Identifier id, int x, int y, int b, int h, int ecke, int groesse, boolean mitte, int farbe) {
		if (!geht) return false;
		offen = true;
		offenEcke = ecke;
		offenGroesse = groesse;
		offenMitte = mitte;
		g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, b, h, groesse, groesse, groesse, groesse, farbe);
		geht = !offen;
		offen = false;
		return geht;
	}

	public static GuiElementRenderState ersetze(GuiElementRenderState e) {
		if (!offen || !(e instanceof BlitRenderState ganz)) return e;
		offen = false;
		return new Form(ganz, offenEcke, offenGroesse, offenMitte);
	}

	@Override
	public void buildVertices(VertexConsumer v) {
		int[] x = {ganz.x0(), ganz.x0() + ecke, ganz.x1() - ecke, ganz.x1()}, y = {ganz.y0(), ganz.y0() + ecke, ganz.y1() - ecke, ganz.y1()};
		float[] uv = {0, (float) ecke / groesse, (ecke + 1f) / groesse, 1};
		for (int i = 0; i < 3; i++) {
			for (int j = 0; j < 3; j++) {
				if (x[i] >= x[i + 1] || y[j] >= y[j + 1] || i == 1 && j == 1 && !mitte) continue;
				punkt(v, x[i], y[j], uv[i], uv[j]);
				punkt(v, x[i], y[j + 1], uv[i], uv[j + 1]);
				punkt(v, x[i + 1], y[j + 1], uv[i + 1], uv[j + 1]);
				punkt(v, x[i + 1], y[j], uv[i + 1], uv[j]);
			}
		}
	}

	private void punkt(VertexConsumer v, int x, int y, float u, float w) {
		v.addVertexWith2DPose(ganz.pose(), x, y).setUv(u, w).setColor(ganz.color());
	}

	@Override
	public RenderPipeline pipeline() {
		return ganz.pipeline();
	}

	@Override
	public TextureSetup textureSetup() {
		return ganz.textureSetup();
	}

	@Override
	public ScreenRectangle scissorArea() {
		return ganz.scissorArea();
	}

	@Override
	public ScreenRectangle bounds() {
		return ganz.bounds();
	}
}
