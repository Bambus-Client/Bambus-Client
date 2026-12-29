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

public final class MinecraftDateien {

	private static final String KENNZEICHEN = " `Minecraft`";

	private static final MinecraftOrdner ORDNER = MinecraftOrdner.fuer(FabricLoader.getInstance().getGameDir());

	public static final Einstellbar EINSTELLUNGEN = Einstellbar.von("Minecraft-Ordner", "ordner", () -> List.of(
			schalter("Texturepacks", Teil.TEXTUREPACKS), schalter("Shaderpacks", Teil.SHADER), schalter("Welten", Teil.WELTEN)),
			() -> alle(false));

	private MinecraftDateien() {}

	private static Einstellung.Schalter schalter(String name, Teil teil) {
		return new Einstellung.Schalter(name, () -> an(teil), () -> setze(teil, !an(teil)));
	}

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

	private static Path ordner(Teil teil) {
		if (ORDNER == null) return null;
		ORDNER.lade();
		Path p = ORDNER.ordner(teil);
		return ORDNER.an(teil) && Files.isDirectory(p) ? p : null;
	}

	public static Path texturepacks(Path eigene) {
		Path bambus = FabricLoader.getInstance().getGameDir().resolve("resourcepacks");
		return eigene.toAbsolutePath().normalize().equals(bambus.toAbsolutePath().normalize()) ? ordner(Teil.TEXTUREPACKS) : null;
	}

	public static Path shaderpacks() {
		return ordner(Teil.SHADER);
	}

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

	public static Path shaderpack(Path eigenes) {
		if (Files.exists(eigenes)) return eigenes;
		Path fremd = ordner(Teil.SHADER);
		if (fremd == null) return eigenes;
		Path pack = fremd.resolve(eigenes.getFileName().toString());
		return Files.exists(pack) ? pack : eigenes;
	}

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

	public static String weltName(Path welt, String name) {
		return ORDNER != null && ORDNER.ordner(Teil.WELTEN).equals(welt.getParent()) ? name + KENNZEICHEN : name;
	}

	public static Path welt(String name) {
		if (ORDNER == null || !name.endsWith(KENNZEICHEN)) return null;
		Path p = ORDNER.ordner(Teil.WELTEN).resolve(name.substring(0, name.length() - KENNZEICHEN.length()));
		return Files.isDirectory(p) ? p : null;
	}
}
