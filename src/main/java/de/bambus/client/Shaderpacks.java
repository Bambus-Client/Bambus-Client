package de.bambus.client;

import net.minecraft.client.gui.screens.Screen;

import java.nio.file.Path;

public final class Shaderpacks {

	public interface Quelle {

		boolean an();

		String status();

		void schalte();

		Screen bildschirm(Screen eltern);
	}

	private static Quelle quelle;

	private Shaderpacks() {}

	public static void setze(Quelle neu) {
		quelle = neu;
	}

	public static Quelle quelle() {
		return quelle;
	}

	public static boolean an() {
		return quelle != null && quelle.an();
	}

	public static Path fremderOrdner() {
		return MinecraftDateien.shaderpacks();
	}
}
