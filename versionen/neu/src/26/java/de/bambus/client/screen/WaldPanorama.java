package de.bambus.client.screen;

import de.bambus.client.BambusClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;

import java.util.concurrent.CompletableFuture;

/**
 * Fassung für Minecraft 26.x: Dort zeichnet das Spiel nur noch sein eigenes Panorama. Darum laufen die vier
 * Seitenbilder des Bambuswalds hier als endloses, langsam gleitendes Rundbild durch. Die Bilder werden im
 * Hintergrund gelesen – das Menü bleibt bedienbar, der Wald blendet ein, sobald er fertig ist.
 */
final class WaldPanorama {

	private static final Identifier[] SEITEN = new Identifier[4];
	private static CompletableFuture<TextureContents[]> laden;
	private static boolean fertig;
	private static long fertigSeit;

	static {
		for (int i = 0; i < 4; i++) {
			SEITEN[i] = Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "ui/wald_" + i);
		}
	}

	private WaldPanorama() {}

	static void vorladen() {
		if (laden != null || fertig) return;
		Minecraft mc = Minecraft.getInstance();
		laden = CompletableFuture.supplyAsync(() -> {
			TextureContents[] inhalt = new TextureContents[4];
			try {
				for (int i = 0; i < 4; i++) {
					inhalt[i] = TextureContents.load(mc.getResourceManager(),
							Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "textures/gui/bambuswald/panorama_" + i + ".png"));
				}
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
			return inhalt;
		});
	}

	static void zeichne(GuiGraphicsExtractor g, int b, int h) {
		if (!fertig) {
			vorladen();
			if (laden.isDone()) {
				try {
					TextureContents[] inhalt = laden.join();
					for (int i = 0; i < 4; i++) {
						Minecraft.getInstance().getTextureManager().register(SEITEN[i], new DynamicTexture(() -> "bambuswald", inhalt[i].image()));
					}
					fertig = true;
					fertigSeit = System.currentTimeMillis();
				} catch (Exception e) {
					BambusClient.LOGGER.warn("Bambuswald konnte nicht geladen werden: {}", e.toString());
					laden = null;
				}
			}
		}
		g.fillGradient(0, 0, b, h, 0xFF1E3A24, 0xFF0B1A10);
		if (!fertig) return;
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
		float ein = Math.min(1f, (System.currentTimeMillis() - fertigSeit) / 600f);
		if (ein < 1f) {
			g.fill(0, 0, b, h, ((int) ((1 - ein) * 255) << 24) | 0x0B1A10);
		}
	}
}
