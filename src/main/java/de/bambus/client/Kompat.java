package de.bambus.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class Kompat {

	private Kompat() {}

	public static void meldung(Player spieler, Component text, boolean ueberHotbar) {
		spieler.displayClientMessage(text, ueberHotbar);
	}

	public static long tageszeit(Level welt) {
		return welt.getDayTime();
	}

	public static void item(GuiGraphics g, Item item, int x, int y) {
		g.renderItem(new ItemStack(item), x, y);
	}

	public static void item(GuiGraphics g, Font font, Item item, int anzahl, int x, int y) {
		ItemStack stapel = new ItemStack(item, anzahl);
		g.renderItem(stapel, x, y);
		g.renderItemDecorations(font, stapel, x, y);
	}
}
