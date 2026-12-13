package de.bambus.launcher;

import java.awt.GraphicsConfiguration;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

/**
 * Vollbild: Der Launcher ist auf 1000 × 640 Punkte gebaut. Im Vollbild vergrößert Java die ganze Oberfläche
 * passend zum Bildschirm – Schrift und Bilder bleiben scharf, Klicks landen an der richtigen Stelle. Java
 * legt diese Vergrößerung beim Programmstart fest, deshalb startet der Launcher zum Umschalten kurz neu.
 * Auf dem Mac regelt das System die Vergrößerung selbst; dort gibt es kein Vollbild.
 */
final class Vollbild {

	private Vollbild() {}

	/** Läuft der Launcher gerade im Vollbild? */
	private static boolean an;
	private static final String MERKER = "bambus.vollbild";

	/** Ganz am Anfang von main aufrufen – bevor irgendein Fenster entsteht. */
	static void vorbereiten() {
		if (System.getProperty(MERKER) != null) {   // schon eingestellt (geladene neuere Version startet hier weiter)
			an = true;
			return;
		}
		if (!moeglich() || System.getProperty("sun.java2d.uiScale") != null) return;
		Path datei = Installer.findeMinecraftOrdner().resolve("bambus-client").resolve("launcher.properties");
		if (!Files.isRegularFile(datei)) return;
		try (Reader r = Files.newBufferedReader(datei, StandardCharsets.UTF_8)) {
			Properties p = new Properties();
			p.load(r);
			double faktor = Double.parseDouble(p.getProperty("vollbildFaktor", "0"));
			if (!Boolean.parseBoolean(p.getProperty("vollbild", "false")) || faktor < 1 || faktor > 8) return;
			String wert = String.format(Locale.ROOT, "%.2f", faktor);
			System.setProperty("sun.java2d.uiScale.enabled", "true");
			System.setProperty("sun.java2d.uiScale", wert);
			System.setProperty(MERKER, wert);
			an = true;
		} catch (Exception ignoriert) {
			// dann eben im Fenster
		}
	}

	static boolean an() {
		return an;
	}

	/** Gibt es Vollbild auf diesem System? */
	static boolean moeglich() {
		return !"mac".equals(Installer.betriebssystem());
	}

	/** Nutzbare Fläche des Bildschirms, auf dem das Fenster liegt (ohne Taskleiste), in Fensterpunkten. */
	static Rectangle flaeche(Window w) {
		GraphicsConfiguration gc = w.getGraphicsConfiguration();
		Rectangle b = gc.getBounds();
		Insets in = Toolkit.getDefaultToolkit().getScreenInsets(gc);
		return new Rectangle(b.x + in.left, b.y + in.top, b.width - in.left - in.right, b.height - in.top - in.bottom);
	}

	/**
	 * Vergrößerung, mit der die Oberfläche den Bildschirm ausfüllt (abgerundet). Rechnet in
	 * echten Bildschirmpixeln – unabhängig davon, wie stark gerade vergrößert wird.
	 */
	static double passenderFaktor(Window w) {
		Rectangle f = flaeche(w);
		double skala = w.getGraphicsConfiguration().getDefaultTransform().getScaleX();
		double faktor = Math.min(f.width * skala / BambusLauncher.BREITE, f.height * skala / BambusLauncher.HOEHE);
		// Linux kennt nur ganze Vergrößerungen (2, 3 …), Windows auch Zwischenwerte
		return "linux".equals(Installer.betriebssystem()) ? Math.floor(faktor) : Math.floor(faktor * 100) / 100;
	}
}
