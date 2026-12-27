package de.bambus.client.mods;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

final class Weltreste {

	private static final String FABRIC = "net.fabricmc.fabric.impl.client.rendering.";

	private Weltreste() {}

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
