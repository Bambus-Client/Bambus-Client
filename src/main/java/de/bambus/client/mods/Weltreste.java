package de.bambus.client.mods;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Lässt im Hauptmenü die zuletzt gespielte Welt los.
 *
 * <p>Nach dem Verlassen merkt sich Minecrafts Kamera noch die alte Spielfigur und Fabric die Welt des letzten Bildes.
 * Daran hängen Welt, Verbindung und Hunderte Chunks – sie bleiben im Speicher, bis die nächste Welt sie ablöst, und
 * Mods, die daran etwas umbauen, könnten nicht ohne Neustart laden ({@link Lebende}). Beides setzt Minecraft beim
 * ersten Bild der nächsten Welt ohnehin neu.</p>
 */
final class Weltreste {

	private static final String FABRIC = "net.fabricmc.fabric.impl.client.rendering.";

	private Weltreste() {}

	/** Nur im Render-Thread und nur im Hauptmenü. */
	static void loslassen(Minecraft mc) {
		try {
			mc.gameRenderer.getMainCamera().reset();
			for (Field f : LevelRenderer.class.getDeclaredFields()) {
				if (Modifier.isStatic(f.getModifiers()) || !f.getType().getName().startsWith(FABRIC)) continue;
				f.setAccessible(true);
				Object kontext = f.get(mc.levelRenderer);
				if (kontext != null) weltVergessen(kontext);
			}
		} catch (Throwable t) {
			de.bambus.client.BambusClient.LOGGER.warn("[Bambus] Reste der letzten Welt ließen sich nicht loslassen", t);
		}
	}

	private static void weltVergessen(Object kontext) throws IllegalAccessException {
		for (Field f : kontext.getClass().getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers()) || !Level.class.isAssignableFrom(f.getType())) continue;
			f.setAccessible(true);
			f.set(kontext, null);
		}
	}
}
