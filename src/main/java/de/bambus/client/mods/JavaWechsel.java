package de.bambus.client.mods;

import net.fabricmc.loader.api.FabricLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.config.Configurator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Wechselt gleich beim Start auf die Bambus-Java, damit Mixin-Mods live laden.
 *
 * <p>Der Bambus Launcher trägt sie bei SPIELEN ins Profil des Minecraft Launchers ein. War der dabei offen oder stammt
 * das Profil von einer älteren Version, startet Minecraft ohne sie. Dann startet dieses Java dasselbe Minecraft noch
 * einmal richtig und wartet nur: Ausgabe und Exit-Code reicht es weiter, der Minecraft Launcher merkt keinen Unterschied.</p>
 *
 * <p>Kommt das neue Java gar nicht erst so weit, dass es Mods lädt, geht der Start ganz normal hier weiter.</p>
 */
final class JavaWechsel {

	/** Im neuen Start gesetzt: die Datei, mit der er meldet, dass Java läuft und Mods lädt. */
	private static final String LAEUFT = "bambus.javawechsel";

	private JavaWechsel() {}

	/** Kehrt nur zurück, wenn dieses Java Minecraft starten soll. */
	static void pruefe() {
		String laeuft = System.getProperty(LAEUFT);
		if (laeuft != null) {
			try {
				Files.write(Path.of(laeuft), new byte[0]);
			} catch (IOException e) {
				System.err.println("[Bambus] Java-Wechsel nicht gemeldet: " + e);
			}
			return;
		}
		if (!noetig()) return;
		try {
			Path datei = Mods.arbeitsOrdner().resolve("java-laeuft");
			List<String> befehl = Neustart.befehlMitBambusJava();
			befehl.add(1, "-D" + LAEUFT + "=" + datei);
			Files.deleteIfExists(datei);
			LogManager.shutdown();   // gibt latest.log für das neue Java frei
			Process spiel = new ProcessBuilder(befehl).directory(Path.of("").toAbsolutePath().toFile()).inheritIO().start();
			Thread mitbeenden = new Thread(spiel::destroy, "Bambus Java-Wechsel");
			Runtime.getRuntime().addShutdownHook(mitbeenden);
			speicherFrei();
			int code = spiel.waitFor();
			if (Files.exists(datei)) Runtime.getRuntime().halt(code);
			Runtime.getRuntime().removeShutdownHook(mitbeenden);
			System.err.println("[Bambus] Bambus-Java startet nicht (Code " + code + ") – weiter mit dieser Java");
		} catch (IOException e) {
			System.err.println("[Bambus] Wechsel auf die Bambus-Java nicht möglich: " + e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		Configurator.reconfigure();
	}

	/** Dieses Java wartet nur noch: Windows soll den Arbeitsspeicher dem Spiel geben. */
	private static void speicherFrei() {
		System.gc();
		if (!System.getProperty("os.name", "").startsWith("Windows")) return;
		try {
			com.sun.jna.Pointer dieserProzess = com.sun.jna.Pointer.createConstant(-1);
			com.sun.jna.Function.getFunction("kernel32", "K32EmptyWorkingSet").invokeInt(new Object[]{dieserProzess});
		} catch (Throwable t) {
			System.err.println("[Bambus] Arbeitsspeicher nicht freigegeben: " + t);
		}
	}

	private static boolean noetig() {
		if (Runtime.version().feature() != 21) return false;   // die Bambus-Java ist eine Java 21
		// Auf dem Mac muss Minecraft im ersten Thread starten; das lässt sich aus dem laufenden Spiel nicht übernehmen
		if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")) return false;
		// Neustarts von Bambus wechseln schon selbst
		if (System.getProperty(Neustart.MARKER) != null || System.getProperty(Startschutz.RETTUNG) != null) return false;
		return !FabricLoader.getInstance().isDevelopmentEnvironment() && MixinLive.bambusJava() != null && Neustart.warumNicht() == null;
	}
}
