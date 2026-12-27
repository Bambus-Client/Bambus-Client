package de.bambus.client.turbo;

import com.mojang.blaze3d.pipeline.RenderTarget;
import de.bambus.client.BambusClient;
import de.bambus.client.BambusConfig;
import de.bambus.client.Einstellbar;
import de.bambus.client.Einstellung;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Bambus Turbo: Die Welt wird in kleinerer Auflösung gezeichnet und danach mit einem eigenen Filter scharf auf
 * Fenstergröße gebracht. Hand, HUD und Menüs bleiben voll aufgelöst. Entlastet die Grafikkarte und arbeitet mit
 * Sodium zusammen, weil nur das Bildziel getauscht wird – wer die Welt hineinzeichnet, ist egal.
 */
public final class Turbo {

	private static final int[] ZIELE = {0, 60, 75, 100, 120, 144, 165, 240};
	private static final String[] ZIEL_NAMEN = {"Wie Bildschirm", "60", "75", "100", "120", "144", "165", "240"};
	private static final String[] MODI = {"Automatisch", "Fest"};
	private static final int FPS_UNBEGRENZT = 260;

	public static final Einstellbar EINSTELLUNGEN = Einstellbar.von("Bambus Turbo", "turbo", () -> List.of(
			Einstellung.Stufe.auswahl("Auflösung", MODI, () -> cfg().turboAuto ? 0 : 1, w -> cfg().turboAuto = w == 0, () -> true),
			Einstellung.Stufe.auswahl("Ziel-FPS", ZIEL_NAMEN, () -> cfg().turboZiel, w -> cfg().turboZiel = w, () -> cfg().turboAuto),
			new Einstellung.Stufe("Kleinste Auflösung", () -> cfg().turboMin, w -> cfg().turboMin = w, 50, 90, 5, "%d %%", () -> cfg().turboAuto),
			new Einstellung.Stufe("Feste Auflösung", () -> cfg().turboFest, w -> cfg().turboFest = w, 50, 95, 5, "%d %%", () -> !cfg().turboAuto)),
			Turbo::standard);

	private static final TurboRegler REGLER = new TurboRegler();
	/** Das kleine Bildziel – bleibt bestehen, solange sich die Größe nicht ändert. */
	private static RenderTarget klein;
	/** Gerade wird die Welt hineingezeichnet. */
	private static boolean aktiv;
	/** Auf diesem PC nicht möglich (Filter lässt sich nicht laden, andere Mod im Weg). */
	private static boolean gesperrt;
	private static int prozent = 100;

	private Turbo() {}

	private static BambusConfig cfg() {
		return BambusClient.config;
	}

	private static void standard() {
		BambusConfig c = cfg(), neu = new BambusConfig();
		c.turboAuto = neu.turboAuto;
		c.turboZiel = neu.turboZiel;
		c.turboMin = neu.turboMin;
		c.turboFest = neu.turboFest;
	}

	public static void umschalten() {
		cfg().turbo = !cfg().turbo;
		REGLER.neu();
		prozent = 100;
	}

	/** Zeile unter dem Namen im Mod-Menü: was Turbo gerade macht. */
	public static String status() {
		if (!cfg().turbo) return "Mehr FPS, wenn die Grafikkarte bremst";
		if (gesperrt) return "Geht auf diesem PC leider nicht";
		if (shaderpackAn()) return "Pause – ein Shaderpack ist an";
		if (cfg().turboAuto && REGLER.prozessorBremst(System.nanoTime())) return "Volle Auflösung – der Prozessor bremst";
		return "Welt gerade mit " + prozent + " %";
	}

	/** Vor dem Zeichnen der Welt: ab jetzt geht alles in das kleine Bildziel. */
	public static void anfang() {
		Minecraft mc = Minecraft.getInstance();
		if (aktiv || BambusClient.config == null) return;
		if (!cfg().turbo || gesperrt || !TurboBild.moeglich(mc) || shaderpackAn()) {
			raeumeAuf();
			return;
		}
		prozent = cfg().turboAuto ? automatisch(mc) : cfg().turboFest;
		if (prozent >= 100) {
			raeumeAuf();
			return;
		}
		RenderTarget gross = mc.getMainRenderTarget();
		int b = Math.max(1, Math.round(gross.width * prozent / 100f)), h = Math.max(1, Math.round(gross.height * prozent / 100f));
		try {
			if (klein == null) {
				if (!TurboBild.bereit()) throw new IllegalStateException("Filter lässt sich nicht laden");
				klein = TurboBild.ziel(b, h);
			} else if (klein.width != b || klein.height != h) {
				klein.resize(b, h);
			}
			aktiv = true;
			if (mc.getMainRenderTarget() != klein) throw new IllegalStateException("Bildziel lässt sich nicht tauschen");
		} catch (RuntimeException e) {
			sperre(e);
		}
	}

	/** Nach dem Zeichnen der Welt: Bild scharf auf Fenstergröße bringen. */
	public static void ende() {
		if (!aktiv) return;
		aktiv = false;
		try {
			TurboBild.zeichne(klein, Minecraft.getInstance());
		} catch (RuntimeException e) {
			sperre(e);
		}
	}

	/** Ersatz für das Haupt-Bildziel, solange die Welt gezeichnet wird – sonst null. */
	public static RenderTarget ersatz() {
		return aktiv ? klein : null;
	}

	private static int automatisch(Minecraft mc) {
		// Im Hintergrund oder mit Menü drosselt das Spiel selbst – das sagt nichts über die Grafikkarte
		if (!mc.isWindowActive() || mc.screen != null) REGLER.pause();
		else REGLER.bild(System.nanoTime(), ziel(mc), cfg().turboMin);
		return REGLER.prozent();
	}

	/** Mehr Bilder als der Bildschirm zeigt oder die FPS-Grenze erlaubt, bringen nichts. */
	private static int ziel(Minecraft mc) {
		int grenze = mc.options.framerateLimit().get(), hz = TurboBild.bildrate(mc);
		int ziel = ZIELE[Math.floorMod(cfg().turboZiel, ZIELE.length)];
		if (ziel == 0 || mc.options.enableVsync().get()) ziel = ziel == 0 ? hz : Math.min(ziel, hz);
		return grenze < FPS_UNBEGRENZT ? Math.min(ziel, grenze) : ziel;
	}

	private static void sperre(RuntimeException grund) {
		aktiv = false;
		gesperrt = true;
		BambusClient.LOGGER.warn("Bambus Turbo ist auf diesem PC nicht möglich", grund);
		raeumeAuf();
	}

	private static void raeumeAuf() {
		if (klein == null) return;
		klein.destroyBuffers();
		klein = null;
	}

	// ------------------------------------------------------------------ Shaderpacks (Iris)

	private static final Object IRIS;
	private static final Method IRIS_AN;

	static {
		Object iris = null;
		Method an = null;
		if (FabricLoader.getInstance().isModLoaded("iris")) {
			try {
				Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
				iris = api.getMethod("getInstance").invoke(null);
				an = api.getMethod("isShaderPackInUse");
			} catch (ReflectiveOperationException | LinkageError e) {
				BambusClient.LOGGER.warn("Iris lässt sich nicht fragen, ob ein Shaderpack an ist", e);
			}
		}
		IRIS = iris;
		IRIS_AN = an;
	}

	/** Shaderpacks haben eigene Bildziele in Fenstergröße – dann hält sich Turbo heraus. */
	private static boolean shaderpackAn() {
		if (IRIS_AN == null) return false;
		try {
			return (Boolean) IRIS_AN.invoke(IRIS);
		} catch (ReflectiveOperationException e) {
			return true;
		}
	}
}
