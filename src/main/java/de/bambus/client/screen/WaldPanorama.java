package de.bambus.client.screen;

import de.bambus.client.BambusClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.CubeMap;
import net.minecraft.client.renderer.PanoramaRenderer;
import net.minecraft.client.renderer.texture.CubeMapTexture;
import net.minecraft.resources.Identifier;

/** Dreht das Bambuswald-Panorama (eigene Datei, weil Minecraft 26.x die Panorama-Klassen anders baut). */
final class WaldPanorama {

	private static final Identifier WALD = Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "textures/gui/bambuswald/panorama");
	private static PanoramaRenderer wald;

	private WaldPanorama() {}

	static void zeichne(GuiGraphics g, int b, int h) {
		if (wald == null) {
			// sofort laden (registerTextures würde erst beim nächsten Ressourcen-Neuladen laden)
			Minecraft.getInstance().getTextureManager().registerAndLoad(WALD, new CubeMapTexture(WALD));
			wald = new PanoramaRenderer(new CubeMap(WALD));
		}
		wald.render(g, b, h, true);
	}
}
