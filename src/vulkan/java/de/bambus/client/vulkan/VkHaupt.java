package de.bambus.client.vulkan;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

public final class VkHaupt {

	private static final Logger LOG = LoggerFactory.getLogger("Bambus Vulkan");
	private static final int SICHER_NACH_BILDERN = 300;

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
			if (!Files.exists(schalter()) || Files.exists(fehler())) return false;
			for (String mod : new String[]{"sodium", "iris", "vulkanmod"}) {
				if (FabricLoader.getInstance().isModLoaded(mod)) return nein("geht nicht zusammen mit " + mod);
			}
			if (Files.exists(versuch())) {
				Files.writeString(fehler(), "Der letzte Start mit Vulkan ist abgestürzt.");
				Files.delete(versuch());
				return nein("der letzte Start ist abgestürzt");
			}
			VkBibliothek.lade(ordner().resolve("lib"));
			return true;
		} catch (IOException | RuntimeException | LinkageError e) {
			return nein(e.toString());
		}
	}

	private static boolean nein(String grund) {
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
			an = nein(e.toString());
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
		return geraet;
	}

	public static void tausche() {
		geraet.tausche();
		if (bilder < SICHER_NACH_BILDERN && ++bilder == SICHER_NACH_BILDERN) loesche(versuch());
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
