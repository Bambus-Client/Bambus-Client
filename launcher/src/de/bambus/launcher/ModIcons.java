package de.bambus.launcher;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class ModIcons {

	private static final int GROESSE = 56;

	private final Path ordner;
	private final Runnable neuZeichnen;
	private final Map<String, BufferedImage> bilder = new ConcurrentHashMap<>();
	private final Set<String> laedt = ConcurrentHashMap.newKeySet();
	private final Set<String> fehlgeschlagen = ConcurrentHashMap.newKeySet();
	private final ExecutorService arbeiter = Executors.newFixedThreadPool(3, r -> {
		Thread t = new Thread(r, "Bambus-Mod-Icons");
		t.setDaemon(true);
		return t;
	});

	ModIcons(Path ordner, Runnable neuZeichnen) {
		this.ordner = ordner;
		this.neuZeichnen = neuZeichnen;
	}

	BufferedImage icon(String adresse) {
		return adresse == null || adresse.isEmpty() ? null : hole(adresse, () -> lade(adresse));
	}

	BufferedImage ausDatei(Path jar) {
		return hole("datei:" + jar.getFileName().toString().replaceAll("\\.disabled$", ""), () -> ausJar(jar));
	}

	private BufferedImage hole(String adresse, Callable<BufferedImage> laden) {
		BufferedImage b = bilder.get(adresse);
		if (b != null || fehlgeschlagen.contains(adresse) || !laedt.add(adresse)) {
			return b;
		}
		arbeiter.execute(() -> {
			try {
				BufferedImage geladen = laden.call();
				if (geladen != null) {
					bilder.put(adresse, geladen);
					SwingUtilities.invokeLater(neuZeichnen);
				} else {
					fehlgeschlagen.add(adresse);
				}
			} catch (Exception e) {
				fehlgeschlagen.add(adresse);
				protokoll(adresse, e.toString());
			} finally {
				laedt.remove(adresse);
			}
		});
		return null;
	}

	private BufferedImage lade(String adresse) throws Exception {
		Path datei = ordner.resolve(name(adresse) + ".png");
		if (Files.isRegularFile(datei)) {
			BufferedImage b = ImageIO.read(datei.toFile());
			if (b != null) return b;
		}
		if (!adresse.startsWith("https://")) return null;
		byte[] daten = Installer.lade(adresse);
		BufferedImage roh = ImageIO.read(new ByteArrayInputStream(daten));
		if (roh == null) {
			protokoll(adresse, "Format nicht lesbar (" + daten.length + " Bytes, Anfang: " + anfang(daten)
					+ ", WebP-Leser: " + (webpMoeglich() ? "ja" : "NEIN") + ")");
			return null;
		}
		BufferedImage klein = verkleinere(roh);
		try {
			Files.createDirectories(ordner);
			ImageIO.write(klein, "png", datei.toFile());
		} catch (Exception ignoriert) {
		}
		return klein;
	}

	private static BufferedImage ausJar(Path jar) throws Exception {
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			ZipEntry json = zip.getEntry("fabric.mod.json");
			if (json == null) return null;
			Object icon = Json.objekt(Json.parse(new String(lies(zip, json), StandardCharsets.UTF_8))).get("icon");
			Map<String, Object> groessen = Json.objekt(icon);
			if (groessen != null) {
				int beste = -1;
				for (Map.Entry<String, Object> e : groessen.entrySet()) {
					int g = e.getKey().matches("\\d{1,5}") ? Integer.parseInt(e.getKey()) : 0;
					if (g > beste) {
						beste = g;
						icon = e.getValue();
					}
				}
			}
			ZipEntry bild = icon instanceof String ? zip.getEntry(((String) icon).replaceFirst("^\\.?/", "")) : null;
			BufferedImage roh = bild == null ? null : ImageIO.read(new ByteArrayInputStream(lies(zip, bild)));
			return roh == null ? null : verkleinere(roh);
		}
	}

	private static byte[] lies(ZipFile zip, ZipEntry eintrag) throws Exception {
		try (InputStream in = zip.getInputStream(eintrag)) {
			return Installer.liesAlles(in);
		}
	}

	static void zeichne(Graphics2D g, BufferedImage bild, String name, int x, int y, int groesse, java.awt.Color farbe) {
		int ecke = Math.max(8, groesse / 4);
		if (bild == null) {
			g.setColor(NeonUI.alpha(farbe, 40));
			g.fillRoundRect(x, y, groesse, groesse, ecke, ecke);
			g.setFont(NeonUI.titel(Math.max(12, groesse * 2 / 5)));
			g.setColor(farbe);
			NeonUI.zentriert(g, SeiteMods.anfangsbuchstabe(name), x, y, groesse, groesse);
			return;
		}
		Object alt = g.getRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION);
		g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		java.awt.Shape clip = g.getClip();
		NeonUI.schneide(g, new java.awt.geom.RoundRectangle2D.Float(x, y, groesse, groesse, ecke, ecke));
		g.drawImage(bild, x, y, groesse, groesse, null);
		g.setClip(clip);
		if (alt != null) g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, alt);
	}

	void nochmalVersuchen() {
		fehlgeschlagen.clear();
	}

	static boolean webpMoeglich() {
		return ImageIO.getImageReadersBySuffix("webp").hasNext();
	}

	private static synchronized void protokoll(String adresse, String grund) {
		try {
			java.nio.file.Path datei = java.nio.file.Paths.get(System.getProperty("user.home"), ".bambus-launcher", "mod-icons.log");
			Files.createDirectories(datei.getParent());
			if (Files.isRegularFile(datei) && Files.size(datei) > 200_000) Files.delete(datei);
			String zeile = java.time.LocalDateTime.now().withNano(0) + "  Launcher " + BambusLauncher.VERSION + "  Java "
					+ System.getProperty("java.version") + "  " + adresse + "  →  " + grund + System.lineSeparator();
			Files.write(datei, zeile.getBytes(StandardCharsets.UTF_8),
					java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
		} catch (Exception ignoriert) {
		}
	}

	private static String anfang(byte[] d) {
		StringBuilder s = new StringBuilder();
		for (int i = 0; i < Math.min(16, d.length); i++) {
			char c = (char) (d[i] & 0xFF);
			s.append(c >= 32 && c < 127 ? c : '.');
		}
		return s.toString();
	}

	private static BufferedImage verkleinere(BufferedImage roh) {
		Image bild = roh;
		int b = roh.getWidth(), h = roh.getHeight();
		int seite = Math.max(1, Math.min(b, h));
		BufferedImage quadrat = new BufferedImage(seite, seite, BufferedImage.TYPE_INT_ARGB);
		Graphics2D q = quadrat.createGraphics();
		q.drawImage(bild, -(b - seite) / 2, -(h - seite) / 2, null);
		q.dispose();
		BufferedImage aktuell = quadrat;
		while (aktuell.getWidth() / 2 >= GROESSE) {
			aktuell = skaliere(aktuell, aktuell.getWidth() / 2);
		}
		return aktuell.getWidth() == GROESSE ? aktuell : skaliere(aktuell, GROESSE);
	}

	private static BufferedImage skaliere(BufferedImage b, int seite) {
		BufferedImage neu = new BufferedImage(seite, seite, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = neu.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, b.getWidth() < seite
				? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.drawImage(b, 0, 0, seite, seite, null);
		g.dispose();
		return neu;
	}

	private static String name(String adresse) throws Exception {
		byte[] h = MessageDigest.getInstance("SHA-1").digest(adresse.getBytes(StandardCharsets.UTF_8));
		StringBuilder s = new StringBuilder();
		for (int i = 0; i < 12; i++) s.append(String.format("%02x", h[i]));
		return s.toString();
	}
}
