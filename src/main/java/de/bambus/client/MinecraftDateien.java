package de.bambus.client;

import de.bambus.ordner.MinecraftOrdner;
import de.bambus.ordner.MinecraftOrdner.Teil;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Texturepacks, Shaderpacks und Welten aus dem normalen Minecraft-Ordner – jedes einzeln einschaltbar. */
public final class MinecraftDateien {

	/**
	 * Kennzeichen am Ordnernamen fremder Welten. Neue Welten prüft Minecraft nur im eigenen Ordner: Ohne Kennzeichen
	 * würde eine neue „Neue Welt“ die gleichnamige im Minecraft-Ordner überschreiben. Das ` kann in keinem Namen
	 * vorkommen, den Minecraft selbst vergibt (es ersetzt das Zeichen durch _).
	 */
	private static final String KENNZEICHEN = " `Minecraft`";

	private static final MinecraftOrdner ORDNER = MinecraftOrdner.fuer(FabricLoader.getInstance().getGameDir());

	public static final Einstellbar EINSTELLUNGEN = Einstellbar.von("Minecraft-Ordner", "ordner", () -> List.of(
			schalter("Texturepacks", Teil.TEXTUREPACKS), schalter("Shaderpacks", Teil.SHADER), schalter("Welten", Teil.WELTEN)),
			() -> alle(false));

	private MinecraftDateien() {}

	// ------------------------------------------------------------------ Auswahl

	private static Einstellung.Schalter schalter(String name, Teil teil) {
		return new Einstellung.Schalter(name, () -> an(teil), () -> setze(teil, !an(teil)));
	}

	/** Liegt der Spielordner im Bambus-Ordner? Sonst gibt es keinen Minecraft-Ordner daneben. */
	public static boolean moeglich() {
		return ORDNER != null;
	}

	public static boolean etwasAn() {
		for (Teil t : Teil.values()) if (an(t)) return true;
		return false;
	}

	public static void alle(boolean an) {
		for (Teil t : Teil.values()) setze(t, an);
	}

	private static boolean an(Teil teil) {
		return ORDNER != null && ORDNER.an(teil);
	}

	private static void setze(Teil teil, boolean an) {
		if (ORDNER == null) return;
		try {
			ORDNER.setze(teil, an);
		} catch (IOException e) {
			BambusClient.LOGGER.warn("Auswahl für den Minecraft-Ordner nicht gespeichert: {}", e.toString());
		}
	}

	/** Der fremde Ordner, wenn er benutzt werden soll und existiert, sonst null. */
	private static Path ordner(Teil teil) {
		if (ORDNER == null) return null;
		ORDNER.lade();
		Path p = ORDNER.ordner(teil);
		return ORDNER.an(teil) && Files.isDirectory(p) ? p : null;
	}

	// ------------------------------------------------------------------ Texturepacks

	/** Der Texturepack-Ordner von Minecraft, wenn eigene gerade der Texturepack-Ordner von Bambus ist, sonst null. */
	public static Path texturepacks(Path eigene) {
		Path bambus = FabricLoader.getInstance().getGameDir().resolve("resourcepacks");
		return eigene.toAbsolutePath().normalize().equals(bambus.toAbsolutePath().normalize()) ? ordner(Teil.TEXTUREPACKS) : null;
	}

	// ------------------------------------------------------------------ Shaderpacks (Iris)

	/** Hängt die Shaderpacks von Minecraft an; bei gleichem Namen gilt das von Bambus. */
	public static List<String> mitShaderpacks(List<String> eigene) {
		Path fremd = ordner(Teil.SHADER);
		if (fremd == null) return eigene;
		List<String> alle = new ArrayList<>(eigene);
		try (Stream<Path> s = Files.list(fremd)) {
			s.filter(p -> Files.isDirectory(p) || p.toString().endsWith(".zip")).map(p -> p.getFileName().toString())
					.filter(n -> !eigene.contains(n)).sorted(String.CASE_INSENSITIVE_ORDER).forEach(alle::add);
		} catch (IOException e) {
			BambusClient.LOGGER.warn("Shaderpacks im Minecraft-Ordner nicht lesbar: {}", e.toString());
		}
		return alle;
	}

	/** Wo das Shaderpack wirklich liegt. */
	public static Path shaderpack(Path eigenes) {
		if (Files.exists(eigenes)) return eigenes;
		Path fremd = ordner(Teil.SHADER);
		if (fremd == null) return eigenes;
		Path pack = fremd.resolve(eigenes.getFileName().toString());
		return Files.exists(pack) ? pack : eigenes;
	}

	// ------------------------------------------------------------------ Welten

	/** Alle Ordner im Welten-Ordner von Minecraft, die eine Welt enthalten. */
	public static List<Path> welten() {
		Path fremd = ordner(Teil.WELTEN);
		if (fremd == null) return List.of();
		try (Stream<Path> s = Files.list(fremd)) {
			return s.filter(p -> Files.isRegularFile(p.resolve("level.dat")) || Files.isRegularFile(p.resolve("level.dat_old"))).toList();
		} catch (IOException e) {
			BambusClient.LOGGER.warn("Welten im Minecraft-Ordner nicht lesbar: {}", e.toString());
			return List.of();
		}
	}

	/** Name, unter dem Minecraft die Welt führt: fremde Welten bekommen das Kennzeichen. */
	public static String weltName(Path welt, String name) {
		return ORDNER != null && ORDNER.ordner(Teil.WELTEN).equals(welt.getParent()) ? name + KENNZEICHEN : name;
	}

	/** Ordner einer fremden Welt zu ihrem Namen; null, wenn es eine eigene ist. */
	public static Path welt(String name) {
		if (ORDNER == null || !name.endsWith(KENNZEICHEN)) return null;
		Path p = ORDNER.ordner(Teil.WELTEN).resolve(name.substring(0, name.length() - KENNZEICHEN.length()));
		return Files.isDirectory(p) ? p : null;
	}
}
