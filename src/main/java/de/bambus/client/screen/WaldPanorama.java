package de.bambus.client.screen;

import de.bambus.client.BambusClient;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.CubeMap;
import net.minecraft.client.renderer.PanoramaRenderer;
import net.minecraft.client.renderer.texture.CubeMapTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;

import java.util.concurrent.CompletableFuture;

/**
 * Dreht das Bambuswald-Panorama (eigene Datei, weil Minecraft 26.x die Panorama-Klassen anders baut).
 *
 * <p>Die sechs Bilder (je 1024 px) werden im Hintergrund gelesen – das Menü ist sofort bedienbar und der
 * Wald blendet weich ein, sobald er fertig ist. Nur das Hochladen auf die Grafikkarte passiert im Spiel-Thread.</p>
 */
final class WaldPanorama {

	private static final Identifier WALD = Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "textures/gui/bambuswald/panorama");
	private static CubeMapTexture textur;
	private static CompletableFuture<TextureContents> laden;
	private static PanoramaRenderer wald;
	private static long fertigSeit;

	private WaldPanorama() {}

	/** Startet das Laden im Hintergrund (mehrfach aufrufen schadet nicht). */
	static void vorladen() {
		if (laden != null || wald != null) return;
		Minecraft mc = Minecraft.getInstance();
		textur = new CubeMapTexture(WALD);
		CubeMapTexture t = textur;
		laden = CompletableFuture.supplyAsync(() -> {
			try {
				return t.loadContents(mc.getResourceManager());
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
		}, Util.backgroundExecutor());
	}

	static void zeichne(GuiGraphics g, int b, int h) {
		if (wald == null) {
			vorladen();
			if (laden.isDone()) {
				try {
					TextureContents inhalt = laden.join();
					Minecraft.getInstance().getTextureManager().register(WALD, textur);
					textur.apply(inhalt);
					wald = new PanoramaRenderer(new CubeMap(WALD));
					fertigSeit = System.currentTimeMillis();
				} catch (Exception e) {
					BambusClient.LOGGER.warn("Bambuswald konnte nicht geladen werden: {}", e.toString());
					laden = null;   // beim nächsten Bild noch einmal versuchen
				}
			}
		}
		if (wald == null) {   // solange der Wald lädt: Waldgrün, damit nichts schwarz flackert
			g.fillGradient(0, 0, b, h, 0xFF1E3A24, 0xFF0B1A10);
			return;
		}
		wald.render(g, b, h, true);   // zeichnet sofort (vor allen GUI-Flächen), darum oben kein Verlauf
		float ein = Math.min(1f, (System.currentTimeMillis() - fertigSeit) / 600f);
		if (ein < 1f) {
			g.fill(0, 0, b, h, ((int) ((1 - ein) * 255) << 24) | 0x0B1A10);
		}
	}
}
