package de.bambus.client;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Scoreboard-, Bossbar- und Tablisten-Anpassung: ausblenden und Größe ändern.
 * Die Chat-Größe nutzt die Minecraft-Option selbst, damit Klicks im Chat weiter stimmen.
 */
public final class Anzeigen {

	private Anzeigen() {}

	private enum Anker { RECHTS_MITTE, OBEN_MITTE }

	public static void registrieren() {
		BambusConfig c = BambusClient.config;
		umhuelle(VanillaHudElements.SCOREBOARD, () -> c.scoreboardAn, () -> c.scoreboardGroesse, Anker.RECHTS_MITTE);
		umhuelle(VanillaHudElements.BOSS_BAR, () -> c.bossbarAn, () -> c.bossbarGroesse, Anker.OBEN_MITTE);
		umhuelle(VanillaHudElements.PLAYER_LIST, () -> true, () -> c.tablisteGroesse, Anker.OBEN_MITTE);
	}

	private static void umhuelle(Identifier id, BooleanSupplier an, IntSupplier prozent, Anker anker) {
		HudElementRegistry.replaceElement(id, vanilla -> (HudElement) (g, delta) -> {
			if (!an.getAsBoolean()) {
				return;
			}
			int p = prozent.getAsInt();
			if (p == 100) {
				vanilla.render(g, delta);
				return;
			}
			float s = p / 100f;
			float ax = anker == Anker.RECHTS_MITTE ? g.guiWidth() : g.guiWidth() / 2f;
			float ay = anker == Anker.RECHTS_MITTE ? g.guiHeight() / 2f : 0f;
			g.pose().pushMatrix();
			g.pose().translate(ax, ay);
			g.pose().scale(s, s);
			g.pose().translate(-ax, -ay);
			vanilla.render(g, delta);
			g.pose().popMatrix();
		});
	}

	// ------------------------------------------------------------- Mod-Menü

	private static final int MIN = 50, MAX = 150, SCHRITT = 10, CHAT_MAX = 100;   // mehr als 100 % kann Minecraft beim Chat nicht

	public static final Einstellbar SCOREBOARD = Einstellbar.von("Scoreboard", "scoreboard",
			() -> List.of(groesse("Größe", () -> cfg().scoreboardGroesse, w -> cfg().scoreboardGroesse = w, MAX)),
			() -> cfg().scoreboardGroesse = 100);

	public static final Einstellbar BOSSBAR = Einstellbar.von("Bossbar", "bossbar",
			() -> List.of(groesse("Größe", () -> cfg().bossbarGroesse, w -> cfg().bossbarGroesse = w, MAX)),
			() -> cfg().bossbarGroesse = 100);

	public static final Einstellbar TABLISTE_CHAT = Einstellbar.von("Tabliste & Chat", "chat",
			() -> List.of(groesse("Tabliste", () -> cfg().tablisteGroesse, w -> cfg().tablisteGroesse = w, MAX),
					groesse("Chat", () -> cfg().chatGroesse, Anzeigen::setzeChat, CHAT_MAX)),
			Anzeigen::tablisteChatNormal);

	private static BambusConfig cfg() {
		return BambusClient.config;
	}

	private static Einstellung groesse(String name, IntSupplier wert, IntConsumer setzen, int max) {
		return new Einstellung.Stufe(name, wert, setzen, MIN, max, SCHRITT, "%d %%", () -> true);
	}

	public static boolean tablisteChatAngepasst() {
		return cfg().tablisteGroesse != 100 || cfg().chatGroesse != 100;
	}

	public static void tablisteChatNormal() {
		cfg().tablisteGroesse = 100;
		setzeChat(100);
	}

	private static void setzeChat(int prozent) {
		Minecraft mc = Minecraft.getInstance();
		cfg().chatGroesse = prozent;
		mc.options.chatScale().set(prozent / 100.0);
		mc.options.save();
	}
}
