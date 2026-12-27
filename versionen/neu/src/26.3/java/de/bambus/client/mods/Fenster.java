package de.bambus.client.mods;

import net.minecraft.client.Minecraft;

final class Fenster {

	private Fenster() {}

	static void unsichtbarAnlegen() {}

	static void zeigen(Minecraft mc, int x, int y, int breite, int hoehe, boolean maximiert) {}

	static void vollbild(Minecraft mc) {}

	static void verstecken(Minecraft mc) {}

	static int[] lage(Minecraft mc) {
		return new int[6];
	}

	static void vordergrundErlauben(long pid) {}
}
