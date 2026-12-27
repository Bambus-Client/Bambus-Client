package de.bambus.client;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

public final class Schriften {

	private Schriften() {}

	public static final String[] NAMEN = {"Minecraft", "Poppins", "Montserrat", "Pixel"};
	private static final String[] DATEI = {null, "poppins", "montserrat", "monocraft"};
	private static final FontDescription[] SCHRIFT = new FontDescription[DATEI.length];

	static {
		for (int i = 0; i < DATEI.length; i++) {
			SCHRIFT[i] = DATEI[i] == null ? null
					: new FontDescription.Resource(Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, DATEI[i]));
		}
	}

	public static Component text(String text, int schrift, boolean fett) {
		int i = Math.floorMod(schrift, NAMEN.length);
		MutableComponent c = Component.literal(Sprache.t(text));
		Style stil = SCHRIFT[i] != null ? Style.EMPTY.withFont(SCHRIFT[i]) : Style.EMPTY.withBold(fett);
		return c.setStyle(stil);
	}
}
