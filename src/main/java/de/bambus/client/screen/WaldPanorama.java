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

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Dreht ein Panorama (Bambuswald, Kirschhain, Wüste, Schneewald – eigene Dateien, weil Minecraft 26.x die
 * Panorama-Klassen anders baut).
 *
 * <p>Die sechs Bilder werden im Hintergrund gelesen – das Menü ist sofort bedienbar und die Landschaft
 * blendet weich ein, sobald sie fertig ist. Nur das Hochladen auf die Grafikkarte passiert im Spiel-Thread.
 * Es bleibt nur das Panorama im Speicher, das gerade gewählt ist.</p>
 */
final class WaldPanorama {

	/** Ein Panorama: Textur, Hintergrund-Ladevorgang und der Renderer, sobald es fertig ist. */
	private static final class Bild {
		final Identifier id;
		final int unten, oben;   // Farbe, solange es lädt
		CubeMapTexture textur;
		CompletableFuture<TextureContents> laden;
		PanoramaRenderer renderer;
		long fertigSeit;

		Bild(String art, int oben, int unten) {
			this.id = Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "textures/gui/" + art + "/panorama");
			this.oben = oben;
			this.unten = unten;
		}
	}

	private static final Map<String, Bild> BILDER = new HashMap<>();
	private static String geladen;   // das Panorama, das gerade im Speicher ist

	static {
		BILDER.put("bambuswald", new Bild("bambuswald", 0xFF1E3A24, 0xFF0B1A10));
		BILDER.put("kirschhain", new Bild("kirschhain", 0xFF6E8FC8, 0xFF2C3A28));
		BILDER.put("wueste", new Bild("wueste", 0xFF7DB4E6, 0xFF8A4A2A));
		BILDER.put("schneewald", new Bild("schneewald", 0xFF9DBCEB, 0xFF22362E));
	}

	private WaldPanorama() {}

	/** Ist das ein Panorama-Hintergrund? */
	static boolean ist(String art) {
		return art != null && BILDER.containsKey(art);
	}

	/** Startet das Laden im Hintergrund (mehrfach aufrufen schadet nicht). */
	static void vorladen(String art) {
		Bild b = BILDER.get(art);
		if (b == null || b.laden != null || b.renderer != null) return;
		freigeben(art);
		Minecraft mc = Minecraft.getInstance();
		b.textur = new CubeMapTexture(b.id);
		CubeMapTexture t = b.textur;
		b.laden = CompletableFuture.supplyAsync(() -> {
			try {
				return t.loadContents(mc.getResourceManager());
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
		}, Util.backgroundExecutor());
		geladen = art;
	}

	/** Gibt das zuvor gewählte Panorama frei, damit nicht alle vier im Speicher liegen. */
	private static void freigeben(String neu) {
		if (geladen == null || geladen.equals(neu)) return;
		Bild alt = BILDER.get(geladen);
		geladen = null;
		if (alt == null) return;
		if (alt.renderer != null) {
			Minecraft.getInstance().getTextureManager().release(alt.id);
			alt.renderer = null;
		}
		alt.textur = null;
		alt.laden = null;
	}

	static void zeichne(GuiGraphics g, int b, int h, String art) {
		Bild bild = BILDER.get(art);
		if (bild == null) return;
		if (bild.renderer == null) {
			vorladen(art);
			if (bild.laden != null && bild.laden.isDone()) {
				try {
					TextureContents inhalt = bild.laden.join();
					Minecraft.getInstance().getTextureManager().register(bild.id, bild.textur);
					bild.textur.apply(inhalt);
					bild.renderer = new PanoramaRenderer(new CubeMap(bild.id));
					bild.fertigSeit = System.currentTimeMillis();
				} catch (Exception e) {
					BambusClient.LOGGER.warn("Panorama {} konnte nicht geladen werden: {}", art, e.toString());
					bild.laden = null;   // beim nächsten Bild noch einmal versuchen
				}
			}
		}
		if (bild.renderer == null) {   // solange es lädt: Farbverlauf der Landschaft, damit nichts schwarz flackert
			g.fillGradient(0, 0, b, h, bild.oben, bild.unten);
			return;
		}
		bild.renderer.render(g, b, h, true);   // zeichnet sofort (vor allen GUI-Flächen), darum oben kein Verlauf
		float ein = Math.min(1f, (System.currentTimeMillis() - bild.fertigSeit) / 600f);
		if (ein < 1f) {
			g.fill(0, 0, b, h, ((int) ((1 - ein) * 255) << 24) | (bild.unten & 0xFFFFFF));
		}
	}
}
