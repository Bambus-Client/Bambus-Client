package de.bambus.client.mixin;

import de.bambus.client.BambusClient;
import de.bambus.client.screen.BambusPauseScreen;
import de.bambus.client.screen.BambusServerScreen;
import de.bambus.client.screen.BambusTitelScreen;
import de.bambus.client.screen.KlassischerTitelScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Hauptmenü, Serverliste und Pause-Menü durch die Bambus-Versionen ersetzen (abschaltbar im Mod-Menü). */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	private Screen bambus$serverMenue(Screen screen) {
		if (screen != null && screen.getClass() == JoinMultiplayerScreen.class) {
			if (BambusServerScreen.vanillaEinmal) {
				BambusServerScreen.vanillaEinmal = false;
				return screen;
			}
			if (BambusClient.config != null && BambusClient.config.serverMenue) {
				return new BambusServerScreen(((JoinMultiplayerScreenAccessor) screen).bambus$lastScreen());
			}
		}
		// Hauptmenü sofort ersetzen – sonst blitzt erst das Minecraft-Menü auf
		if (screen != null && screen.getClass() == TitleScreen.class && BambusClient.config != null
				&& BambusClient.config.bambusHauptmenue && !BambusTitelScreen.vanillaGewuenscht) {
			return BambusClient.config.neuesDesign ? new BambusTitelScreen() : new KlassischerTitelScreen();
		}
		if (screen != null && screen.getClass() == PauseScreen.class && ((PauseScreen) screen).showsPauseMenu()) {
			if (BambusPauseScreen.vanillaEinmal) {
				BambusPauseScreen.vanillaEinmal = false;
				return screen;
			}
			if (BambusClient.config != null && BambusClient.config.neuesDesign && BambusClient.config.bambusPausenmenue) {
				return new BambusPauseScreen();
			}
		}
		return screen;
	}
}
