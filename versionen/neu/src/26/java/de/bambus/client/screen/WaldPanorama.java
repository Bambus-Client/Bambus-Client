package de.bambus.client.screen;

import de.bambus.client.BambusClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Fassung für Minecraft 26.x: Dort zeichnet das Spiel nur noch sein eigenes Panorama. Darum laufen die vier
 * Seitenbilder (Bambuswald, Kirschhain, Wüste, Schneewald) hier als endloses, langsam gleitendes Rundbild durch.
 * Die Bilder werden im Hintergrund gelesen – das Menü bleibt bedienbar, die Landschaft blendet ein, sobald sie
 * fertig ist. Es bleibt nur das gewählte Panorama im Speicher.
 */
final class WaldPanorama {

	/** Ein Panorama: die vier Seiten, der Ladevorgang und die Bildgröße. */
	private static final class Bild {
		final String art;
		final int oben, unten;   // Farbverlauf, solange es lädt
		final Identifier[] seiten = new Identifier[4];
		CompletableFuture<TextureContents[]> laden;
		boolean fertig;
		long fertigSeit;
		int groesse = 1024;

		Bild(String art, int oben, int unten) {
			this.art = art;
			this.oben = oben;
			this.unten = unten;
			for (int i = 0; i < 4; i++) seiten[i] = Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "ui/" + art + "_" + i);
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

	static void vorladen(String art) {
		Bild b = BILDER.get(art);
		if (b == null || b.laden != null || b.fertig) return;
		freigeben(art);
		Minecraft mc = Minecraft.getInstance();
		b.laden = CompletableFuture.supplyAsync(() -> {
			TextureContents[] inhalt = new TextureContents[4];
			try {
				for (int i = 0; i < 4; i++) {
					inhalt[i] = TextureContents.load(mc.getResourceManager(),
							Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "textures/gui/" + art + "/panorama_" + i + ".png"));
				}
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
			return inhalt;
		});
		geladen = art;
	}

	/** Gibt das zuvor gewählte Panorama frei, damit nicht alle vier im Speicher liegen. */
	private static void freigeben(String neu) {
		if (geladen == null || geladen.equals(neu)) return;
		Bild alt = BILDER.get(geladen);
		geladen = null;
		if (alt == null) return;
		if (alt.fertig) for (Identifier id : alt.seiten) Minecraft.getInstance().getTextureManager().release(id);
		alt.fertig = false;
		alt.laden = null;
	}

	static void zeichne(GuiGraphicsExtractor g, int b, int h, String art) {
		Bild bild = BILDER.get(art);
		if (bild == null) return;
		if (!bild.fertig) {
			vorladen(art);
			if (bild.laden != null && bild.laden.isDone()) {
				try {
					TextureContents[] inhalt = bild.laden.join();
					for (int i = 0; i < 4; i++) {
						Minecraft.getInstance().getTextureManager().register(bild.seiten[i], new DynamicTexture(() -> art, inhalt[i].image()));
					}
					bild.groesse = inhalt[0].image().getWidth();
					bild.fertig = true;
					bild.fertigSeit = System.currentTimeMillis();
				} catch (Exception e) {
					BambusClient.LOGGER.warn("Panorama {} konnte nicht geladen werden: {}", art, e.toString());
					bild.laden = null;
				}
			}
		}
		g.fillGradient(0, 0, b, h, bild.oben, bild.unten);
		if (!bild.fertig) return;
		int seite = Math.max(b / 2, h) + 1;
		int ring = seite * 4;
		boolean ruhig = !BambusClient.config.menueAnimation;
		float weg = ruhig ? 0 : (System.currentTimeMillis() % 400_000L) / 400_000f * ring;
		int start = -Math.round(weg) - (seite - b / 2) / 2;
		int y = (h - seite) / 2;
		int n = bild.groesse;
		for (int x = start, i = 0; x < b + ring; x += seite, i++) {
			if (x + seite < 0 || x > b) continue;
			g.blit(RenderPipelines.GUI_TEXTURED, bild.seiten[Math.floorMod(i, 4)], x, y, 0f, 0f, seite, seite, n, n, n, n);
		}
		float ein = Math.min(1f, (System.currentTimeMillis() - bild.fertigSeit) / 600f);
		if (ein < 1f) {
			g.fill(0, 0, b, h, ((int) ((1 - ein) * 255) << 24) | (bild.unten & 0xFFFFFF));
		}
	}
}
