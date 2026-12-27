package de.bambus.client.mods;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class GuiZeichner {

	static final String FABRIC = "net/fabricmc/fabric/api/client/rendering/v1/SpecialGuiElementRegistry";

	private final List<Object> angemeldet, vorher;
	private final Field gesperrt;
	private final Method eintragen;
	private final Object[] argumente;

	GuiZeichner() throws ReflectiveOperationException {
		Class<?> fabric = Class.forName("net.fabricmc.fabric.impl.client.rendering.SpecialGuiElementRegistryImpl");
		Field liste = fabric.getDeclaredField("FACTORIES");
		liste.setAccessible(true);
		@SuppressWarnings("unchecked")
		List<Object> l = (List<Object>) liste.get(null);
		angemeldet = l;
		vorher = new ArrayList<>(l);
		gesperrt = fabric.getDeclaredField("frozen");
		gesperrt.setAccessible(true);
		Method m = null;
		for (Method k : fabric.getDeclaredMethods()) if (k.getName().equals("onReady")) m = k;
		if (m == null) throw new NoSuchMethodException("onReady");
		eintragen = m;
		GuiRenderer zeichner = zeichner();
		argumente = new Object[m.getParameterCount()];
		for (int i = 0; i < argumente.length; i++) {
			Class<?> art = m.getParameterTypes()[i];
			argumente[i] = art == Minecraft.class ? Minecraft.getInstance() : wert(zeichner, art);
		}
		gesperrt.setBoolean(null, false);
	}

	void eintragen() throws ReflectiveOperationException {
		List<Object> alle = new ArrayList<>(angemeldet);
		try {
			angemeldet.removeAll(vorher);
			if (!angemeldet.isEmpty()) eintragen.invoke(null, argumente);
		} finally {
			angemeldet.clear();
			angemeldet.addAll(alle);
			gesperrt.setBoolean(null, true);
		}
	}

	void verwerfen() throws ReflectiveOperationException {
		angemeldet.retainAll(vorher);
		gesperrt.setBoolean(null, true);
	}

	private static GuiRenderer zeichner() throws ReflectiveOperationException {
		Object spiel = Minecraft.getInstance().gameRenderer;
		for (Field f : spiel.getClass().getDeclaredFields()) {
			if (f.getType() != GuiRenderer.class) continue;
			f.setAccessible(true);
			return (GuiRenderer) f.get(spiel);
		}
		throw new NoSuchFieldException("guiRenderer");
	}

	private static Object wert(GuiRenderer zeichner, Class<?> art) throws ReflectiveOperationException {
		for (Field f : GuiRenderer.class.getDeclaredFields()) {
			if (f.getType() != art || Modifier.isStatic(f.getModifiers())) continue;
			f.setAccessible(true);
			Object w = f.get(zeichner);
			if (w != null && (!(w instanceof Map<?, ?> m) || m.values().stream().anyMatch(v -> v instanceof PictureInPictureRenderer<?>))) return w;
		}
		throw new NoSuchFieldException(art.getSimpleName());
	}
}
