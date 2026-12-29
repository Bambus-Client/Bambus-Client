package de.bambus.client.vulkan;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import de.bambus.client.Shaderpacks;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class VkHaupt {

	private static final Logger LOG = LoggerFactory.getLogger("Bambus Vulkan");
	private static final int SICHER_NACH_BILDERN = 300;
	private static final String GRUND = "bambus.vulkan.grund", ABGESTUERZT = "Der letzte Start ist abgestürzt";

	private static Boolean an;
	private static VkGeraet geraet;
	private static int bilder;

	private VkHaupt() {
	}

	private static Path ordner() {
		return FabricLoader.getInstance().getConfigDir().resolve("bambus").resolve("vulkan").toAbsolutePath();
	}

	private static Path schalter() {
		return ordner().resolve("an.txt");
	}

	private static Path versuch() {
		return ordner().resolve("versuch.txt");
	}

	private static Path fehler() {
		return ordner().resolve("fehler.txt");
	}

	public static synchronized boolean an() {
		if (an == null) an = pruefe();
		return an;
	}

	private static boolean pruefe() {
		try {
			if (!Files.exists(schalter())) return false;
			if (Files.exists(fehler())) return nein(Files.readString(fehler()).strip());
			for (String mod : new String[]{"Sodium", "Iris", "VulkanMod"}) {
				if (FabricLoader.getInstance().isModLoaded(mod.toLowerCase(Locale.ROOT))) return nein("Geht nicht zusammen mit " + mod);
			}
			if (Files.exists(versuch())) {
				Files.writeString(fehler(), ABGESTUERZT);
				Files.delete(versuch());
				return nein(ABGESTUERZT);
			}
			return ladeBibliothek();
		} catch (IOException | RuntimeException | LinkageError e) {
			return nein(text(e));
		}
	}

	private static boolean ladeBibliothek() {
		try {
			VkBibliothek.lade(ordner().resolve("lib"));
			return true;
		} catch (IOException e) {
			LOG.warn("[Bambus Vulkan] {}", e.toString());
			return nein(VkBibliothek.system() == null ? "Dieses Betriebssystem kann es nicht" : "Dateien ließen sich nicht laden – Internet prüfen");
		}
	}

	private static String text(Throwable e) {
		return e.getMessage() == null ? e.toString() : e.getMessage();
	}

	static void scheitere(Throwable e) {
		try {
			Files.writeString(fehler(), text(e));
		} catch (IOException io) {
			LOG.warn("[Bambus Vulkan] {}", io.toString());
		}
	}

	private static boolean nein(String grund) {
		System.setProperty(GRUND, grund);
		LOG.warn("[Bambus Vulkan] Bleibt aus, Minecraft zeichnet mit OpenGL: {}", grund);
		return false;
	}

	public static void vorFenster() {
		if (!an()) return;
		GLFWErrorCallback alt = GLFW.glfwSetErrorCallback(null);
		try {
			Files.writeString(versuch(), "Vulkan startet.");
			geraet = VkStart.oeffne(ordner());
			LOG.info("[Bambus Vulkan] {}", geraet.getImplementationInformation());
		} catch (IOException | RuntimeException | LinkageError e) {
			geraet = null;
			scheitere(e);
			an = nein(text(e));
			loesche(versuch());
		} finally {
			GLFW.glfwSetErrorCallback(alt);
		}
	}

	public static boolean aktiv() {
		return geraet != null;
	}

	public static GpuDevice starte(long fenster, ShaderSource quelle) {
		geraet.starte(fenster, quelle);
		Shaderpacks.setze(geraet.shaderwahl);
		return geraet;
	}

	public static void tausche() {
		geraet.tausche();
		if (bilder < SICHER_NACH_BILDERN && ++bilder == SICHER_NACH_BILDERN) loesche(versuch());
	}

	public static VkGelaende gelaende() {
		return geraet == null ? null : geraet.gelaende;
	}

	public static VkShaderwahl shader() {
		return geraet == null ? null : geraet.shaderwahl;
	}

	public static void merkeNebel(float von, float bis, float sichtVon, float sichtBis) {
		VkPaketWerte.NEBEL[0] = von;
		VkPaketWerte.NEBEL[1] = bis;
		VkPaketWerte.NEBEL[2] = sichtVon;
		VkPaketWerte.NEBEL[3] = sichtBis;
	}

	public static void abschnittLaedt(boolean ja) {
		if (geraet != null) geraet.abschnittLaedt = ja && geraet.kannViele;
	}

	public static boolean knapp() {
		return geraet != null && geraet.knapp && shader().arten() == null;
	}

	public static void merkeSeiten(GpuBuffer ecken, VkSeiten seiten) {
		if (ecken instanceof VkPuffer p) p.seiten = seiten;
	}

	public static void setzeVsync(boolean vsync) {
		geraet.setzeVsync(vsync);
	}

	public static GpuBuffer strom(int nutzung, ByteBuffer daten) {
		return RenderSystem.tryGetDevice() == geraet ? geraet.strom(nutzung, daten) : null;
	}

	static void geschlossen() {
		loesche(versuch());
	}

	private static void loesche(Path p) {
		try {
			Files.deleteIfExists(p);
		} catch (IOException e) {
			LOG.warn("[Bambus Vulkan] {}", e.toString());
		}
	}
}
