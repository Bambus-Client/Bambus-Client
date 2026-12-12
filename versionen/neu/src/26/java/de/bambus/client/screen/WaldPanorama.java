package de.bambus.client.screen;

import de.bambus.client.BambusClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * Fassung für Minecraft 26.x: Dort zeichnet das Spiel nur noch sein eigenes Panorama. Darum laufen die vier
 * Seitenbilder des Bambuswalds hier als endloses, langsam gleitendes Rundbild durch.
 */
final class WaldPanorama {

	private static final Identifier[] SEITEN = new Identifier[4];

	static {
		for (int i = 0; i < 4; i++) {
			SEITEN[i] = Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "textures/gui/bambuswald/panorama_" + i + ".png");
		}
	}

	private WaldPanorama() {}

	static void zeichne(GuiGraphicsExtractor g, int b, int h) {
		int seite = Math.max(b / 2, h) + 1;
		int ring = seite * 4;
		boolean ruhig = !BambusClient.config.menueAnimation;
		float weg = ruhig ? 0 : (System.currentTimeMillis() % 400_000L) / 400_000f * ring;
		int start = -Math.round(weg) - (seite - b / 2) / 2;
		int y = (h - seite) / 2;
		for (int x = start, i = 0; x < b + ring; x += seite, i++) {
			if (x + seite < 0 || x > b) continue;
			g.blit(RenderPipelines.GUI_TEXTURED, SEITEN[Math.floorMod(i, 4)], x, y, 0f, 0f, seite, seite, 1024, 1024, 1024, 1024);
		}
	}
}
