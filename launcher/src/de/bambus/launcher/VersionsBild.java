package de.bambus.launcher;

import java.awt.Color;
import java.awt.Component;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Bild jeder Minecraft-Version: das Bild, mit dem Mojang sie veröffentlicht hat (aus den Patch Notes des Minecraft
 * Launchers). Wird nicht mitgeliefert, sondern beim ersten Mal von Mojangs Servern geholt und im Spielordner
 * zwischengespeichert. Klappt das nicht, kommt das Titelbild-Panorama der Version aus den Spieldateien.
 */
final class VersionsBild {

	private static final String MOJANG = "https://launchercontent.mojang.com";
	private static final String PATCH_NOTES = MOJANG + "/v2/javaPatchNotes.json";
	private static final String MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
	private static final String OBJEKTE = "https://resources.download.minecraft.net/";
	private static final String PANORAMA = "minecraft/textures/gui/title/background/panorama_0.png";
	/** Breite des gespeicherten Bilds (so groß sind Mojangs Bilder) – reicht für Karten und Listen. */
	private static final int GROESSE = 540;

	private static final Map<String, BufferedImage> BILDER = new ConcurrentHashMap<>();
	private static final Set<String> GESTARTET = ConcurrentHashMap.newKeySet();
	private static final List<Component> WARTEND = new CopyOnWriteArrayList<>();
	private static final ExecutorService ARBEIT = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Versionsbilder");
		t.setDaemon(true);
		return t;
	});
	private static volatile Path mcOrdner, speicher;
	private static volatile Map<String, Object> manifest, patchNotes;

	private VersionsBild() {}

	static void ordner(Path minecraft, Path spielOrdner) {
		mcOrdner = minecraft;
		speicher = spielOrdner.resolve("cache").resolve("versionsbilder");
	}

	/** Bild der Version oder null, solange es noch lädt (danach wird {@code neuZeichnen} neu gezeichnet). */
	static BufferedImage bild(String version, Component neuZeichnen) {
		BufferedImage b = BILDER.get(version);
		if (b != null) return b;
		if (neuZeichnen != null && !WARTEND.contains(neuZeichnen)) WARTEND.add(neuZeichnen);
		if (speicher != null && GESTARTET.add(version)) {
			ARBEIT.submit(() -> {
				BufferedImage geladen = laden(version);
				if (geladen != null) {
					BILDER.put(version, geladen);
					SwingUtilities.invokeLater(() -> {
						for (Component c : WARTEND) c.repaint();
						WARTEND.clear();
					});
				}
			});
		}
		return null;
	}

	/**
	 * Zeichnet das Bild der Version in ein (rundes) Feld – füllt es ganz aus, Überstand wird abgeschnitten.
	 * Solange es lädt: ruhiger Verlauf in der Farbe der Version.
	 */
	static void zeichne(Graphics2D g, String version, int x, int y, int b, int h, int rund, Component neuZeichnen) {
		Shape alt = g.getClip();
		Shape form = new RoundRectangle2D.Float(x, y, b, h, rund, rund);
		NeonUI.schneide(g, form);
		BufferedImage i = bild(version, neuZeichnen);
		if (i != null) {
			double s = Math.max(b / (double) i.getWidth(), h / (double) i.getHeight());
			int zb = (int) Math.ceil(i.getWidth() * s), zh = (int) Math.ceil(i.getHeight() * s);
			Object vorher = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			// etwas unter der Mitte: dort stehen in Mojangs Bildern meist die Figuren
			g.drawImage(i, x + (b - zb) / 2, y + (int) ((h - zh) * 0.62), zb, zh, null);
			if (vorher != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, vorher);
		} else {
			Color farbe = Installer.bambusFuer(version) ? NeonUI.NEON : NeonUI.CYAN;
			g.setPaint(new GradientPaint(x, y, NeonUI.alpha(farbe, 60), x + b, y + h, new Color(10, 16, 24)));
			g.fill(form);
		}
		g.setClip(alt);
	}

	// ------------------------------------------------------------------ Laden

	private static BufferedImage laden(String version) {
		String name = version.replaceAll("[^0-9A-Za-z._-]", "_");
		try {
			BufferedImage b = gespeichert(speicher.resolve(name + "-release.png"), () -> releaseBild(version));
			if (b != null) return b;
		} catch (Exception e) {
			// nicht erreichbar – dann das Panorama, und beim nächsten Start des Launchers noch einmal
		}
		try {
			return gespeichert(speicher.resolve(name + ".png"), () -> panorama(version));
		} catch (Exception e) {
			GESTARTET.remove(version);   // beim nächsten Anzeigen noch einmal versuchen (z. B. ohne Internet)
			return null;
		}
	}

	/** Bild aus dem Zwischenspeicher, sonst holen und dort ablegen. null, wenn es keins gibt. */
	private static BufferedImage gespeichert(Path datei, Callable<byte[]> holen) throws Exception {
		if (Files.isRegularFile(datei)) {
			BufferedImage b = ImageIO.read(datei.toFile());
			if (b != null) return b;
		}
		byte[] daten = holen.call();
		BufferedImage roh = daten == null ? null : ImageIO.read(new ByteArrayInputStream(daten));
		if (roh == null) return null;
		BufferedImage klein = verkleinern(roh, GROESSE);
		Files.createDirectories(speicher);
		ImageIO.write(klein, "png", datei.toFile());
		return klein;
	}

	/** Das Bild aus Mojangs Patch Notes zu dieser Version oder null, wenn dort keins steht. */
	private static byte[] releaseBild(String version) throws Exception {
		if (patchNotes == null) {
			patchNotes = Json.objekt(Json.parse(new String(Installer.lade(PATCH_NOTES), StandardCharsets.UTF_8)));
		}
		for (Object o : Json.liste(patchNotes.get("entries"))) {
			Map<String, Object> eintrag = Json.objekt(o);
			Map<String, Object> bild = Json.objekt(eintrag.get("image"));
			if (version.equals(eintrag.get("version")) && bild != null && bild.get("url") instanceof String) {
				return Installer.lade(MOJANG + ((String) bild.get("url")).replace(" ", "%20"));
			}
		}
		return null;
	}

	/** Das Panorama der Version: Versions-JSON → Asset-Index → Objekt (lokal, sonst von Mojang). */
	@SuppressWarnings("unchecked")
	private static byte[] panorama(String version) throws Exception {
		Map<String, Object> vj = versionsJson(version);
		if (vj == null) return null;
		Map<String, Object> ai = Json.objekt(vj.get("assetIndex"));
		String id = String.valueOf(ai.get("id"));
		Path lokalIndex = mcOrdner == null ? null : mcOrdner.resolve("assets").resolve("indexes").resolve(id + ".json");
		String indexText = lokalIndex != null && Files.isRegularFile(lokalIndex)
				? new String(Files.readAllBytes(lokalIndex), StandardCharsets.UTF_8)
				: new String(Installer.lade(String.valueOf(ai.get("url"))), StandardCharsets.UTF_8);
		Map<String, Object> objekte = Json.objekt(Json.objekt(Json.parse(indexText)).get("objects"));
		Object eintrag = objekte.get(PANORAMA);
		if (eintrag == null) return null;
		String hash = String.valueOf(Json.objekt(eintrag).get("hash"));
		if (!hash.matches("[0-9a-f]{40}")) return null;
		Path lokal = mcOrdner == null ? null : mcOrdner.resolve("assets").resolve("objects").resolve(hash.substring(0, 2)).resolve(hash);
		if (lokal != null && Files.isRegularFile(lokal)) return Files.readAllBytes(lokal);
		return Installer.lade(OBJEKTE + hash.substring(0, 2) + "/" + hash);
	}

	private static Map<String, Object> versionsJson(String version) throws Exception {
		Path lokal = mcOrdner == null ? null : mcOrdner.resolve("versions").resolve(version).resolve(version + ".json");
		if (lokal != null && Files.isRegularFile(lokal)) {
			Map<String, Object> vj = Json.objekt(Json.parse(new String(Files.readAllBytes(lokal), StandardCharsets.UTF_8)));
			if (vj.get("assetIndex") != null) return vj;
		}
		if (manifest == null) {
			manifest = Json.objekt(Json.parse(new String(Installer.lade(MANIFEST), StandardCharsets.UTF_8)));
		}
		for (Object o : Json.liste(manifest.get("versions"))) {
			Map<String, Object> v = Json.objekt(o);
			if (version.equals(v.get("id"))) {
				return Json.objekt(Json.parse(new String(Installer.lade(String.valueOf(v.get("url"))), StandardCharsets.UTF_8)));
			}
		}
		return null;
	}

	private static BufferedImage verkleinern(BufferedImage roh, int breite) {
		int hoehe = Math.max(1, roh.getHeight() * breite / Math.max(1, roh.getWidth()));
		BufferedImage b = new BufferedImage(breite, hoehe, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = b.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.drawImage(roh, 0, 0, breite, hoehe, null);
		g.dispose();
		return b;
	}
}
