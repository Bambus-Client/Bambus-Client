package de.bambus.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class Profile {

	private Profile() {}

	public static final String[] NAMEN = {"PvP", "Bauen", "Eigenes"};
	private static final String PAKETE = "bambusRessourcenpakete";

	private static Path datei(int slot) {
		return FabricLoader.getInstance().getConfigDir().resolve("bambus-profil-" + (slot + 1) + ".json");
	}

	public static boolean vorhanden(int slot) {
		return Files.isRegularFile(datei(slot));
	}

	public static boolean speichern(int slot) {
		try {
			JsonObject o = JsonParser.parseString(BambusClient.config.alsJson()).getAsJsonObject();
			Minecraft mc = Minecraft.getInstance();
			JsonArray pakete = new JsonArray();
			for (String p : mc.options.resourcePacks) pakete.add(p);
			o.add(PAKETE, pakete);
			Files.writeString(datei(slot), o.toString(), StandardCharsets.UTF_8);
			return true;
		} catch (Exception e) {
			BambusClient.LOGGER.warn("Profil nicht speicherbar: {}", e.toString());
			return false;
		}
	}

	public static boolean laden(int slot) {
		try {
			String json = Files.readString(datei(slot), StandardCharsets.UTF_8);
			Minecraft mc = Minecraft.getInstance();
			boolean ok = EinstellungsTransfer.nurEinstellungen(mc, json);
			if (ok) paketeAnwenden(mc, json);
			return ok;
		} catch (Exception e) {
			return false;
		}
	}

	private static void paketeAnwenden(Minecraft mc, String json) {
		try {
			JsonObject o = JsonParser.parseString(json).getAsJsonObject();
			if (!o.has(PAKETE) || !o.get(PAKETE).isJsonArray()) return;
			List<String> soll = new ArrayList<>();
			for (JsonElement e : o.getAsJsonArray(PAKETE)) soll.add(e.getAsString());
			if (soll.equals(mc.options.resourcePacks)) return;
			mc.options.resourcePacks.clear();
			mc.options.resourcePacks.addAll(soll);
			mc.getResourcePackRepository().setSelected(soll);
			mc.options.save();
			mc.reloadResourcePacks();
		} catch (Exception e) {
			BambusClient.LOGGER.warn("Ressourcenpakete des Profils nicht übernommen: {}", e.toString());
		}
	}

	public static String serverAdresse(Minecraft mc) {
		if (mc.hasSingleplayerServer()) return null;
		ServerData s = mc.getCurrentServer();
		return s == null ? null : s.ip.toLowerCase(Locale.ROOT);
	}

	public static int fuerServer(String adresse) {
		if (adresse == null) return -1;
		Integer slot = BambusClient.config.serverProfile.get(adresse);
		return slot == null || slot < 0 || slot >= NAMEN.length ? -1 : slot;
	}

	public static void zuordnen(String adresse, int slot) {
		if (adresse == null) return;
		if (slot < 0) BambusClient.config.serverProfile.remove(adresse);
		else BambusClient.config.serverProfile.put(adresse, slot);
		BambusClient.config.speichern();
	}

	public static void serverBetreten(Minecraft mc) {
		String adresse = serverAdresse(mc);
		int slot = fuerServer(adresse);
		if (slot < 0 || !vorhanden(slot)) return;
		if (laden(slot)) {
			Hinweise.zeige("server", "Profil „" + NAMEN[slot] + "“ geladen", "für " + adresse, Farben.NEON);
		}
	}
}
