package de.bambus.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import de.bambus.client.BambusClient;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.FaviconTexture;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.world.level.storage.LevelSummary;

import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Daten für das „Spielen“-Feld im Hauptmenü: deine Welten (zuletzt gespielte zuerst) und Server
 * (zuletzt besuchter bzw. ★-Server zuerst) samt Symbol, Ping und Spielerzahl – ein Klick startet.
 */
public final class Schnellstart {

	/** Ein Eintrag: Welt oder Server. */
	public record Eintrag(String name, String unter, String id, LevelSummary welt, ServerData server) {}

	private static final ExecutorService PING = Executors.newFixedThreadPool(3, r -> {
		Thread t = new Thread(r, "Bambus-Schnellstart-Ping");
		t.setDaemon(true);
		return t;
	});

	private final Minecraft mc = Minecraft.getInstance();
	private final ServerStatusPinger pinger = new ServerStatusPinger();
	private final Map<String, FaviconTexture> symbole = new HashMap<>();
	private final Map<String, byte[]> hochgeladen = new HashMap<>();
	private final List<Eintrag> welten = new ArrayList<>();
	private final List<Eintrag> server = new ArrayList<>();
	private boolean weltenGeladen;

	public void laden() {
		server.clear();
		try {
			ServerList liste = new ServerList(mc);
			liste.load();
			List<ServerData> alle = new ArrayList<>();
			for (int i = 0; i < liste.size(); i++) alle.add(liste.get(i));
			String letzter = BambusClient.config.letzterServer == null ? "" : BambusClient.config.letzterServer.toLowerCase(Locale.ROOT);
			alle.sort((a, b) -> Integer.compare(rang(b, letzter), rang(a, letzter)));
			for (ServerData d : alle) {
				server.add(new Eintrag(d.name, d.ip, "s:" + d.ip, null, d));
				if (server.size() <= 5) pinge(d);
			}
		} catch (Exception e) {
			BambusClient.LOGGER.warn("Serverliste für den Schnellstart nicht lesbar: {}", e.toString());
		}
		if (!weltenGeladen) {
			weltenGeladen = true;
			try {
				mc.getLevelSource().loadLevelSummaries(mc.getLevelSource().findLevelCandidates()).thenAcceptAsync(liste -> {
					welten.clear();
					for (LevelSummary w : liste) {
						if (w.isDisabled()) continue;
						welten.add(new Eintrag(w.getLevelName(), wann(w.getLastPlayed()), "w:" + w.getLevelId(), w, null));
					}
				}, mc);
			} catch (Exception e) {
				BambusClient.LOGGER.warn("Welten für den Schnellstart nicht lesbar: {}", e.toString());
			}
		}
	}

	private static int rang(ServerData d, String letzter) {
		String ip = d.ip.toLowerCase(Locale.ROOT);
		if (ip.equals(letzter)) return 2;
		return BambusClient.config.serverSterne.contains(ip) ? 1 : 0;
	}

	private void pinge(ServerData d) {
		d.setState(ServerData.State.PINGING);
		d.ping = -1;
		d.players = null;
		boolean nativ = mc.options.useNativeTransport();
		PING.submit(() -> {
			try {
				pinger.pingServer(d, () -> {}, () -> d.setState(d.protocol == SharedConstants.getCurrentVersion().protocolVersion()
						? ServerData.State.SUCCESSFUL : ServerData.State.INCOMPATIBLE), EventLoopGroupHolder.remote(nativ));
			} catch (Exception e) {
				d.setState(ServerData.State.UNREACHABLE);
				d.ping = -1;
			}
		});
	}

	public List<Eintrag> welten() {
		return welten;
	}

	public List<Eintrag> server() {
		return server;
	}

	public void tick() {
		pinger.tick();
	}

	public void schliessen() {
		pinger.removeAll();
		for (FaviconTexture f : symbole.values()) f.close();
		symbole.clear();
		hochgeladen.clear();
	}

	/** Symbol des Eintrags (Server-Favicon oder Welt-Vorschau), null wenn keins da ist. */
	public Identifier symbol(Eintrag e) {
		byte[] bytes = null;
		if (e.server() != null) {
			bytes = e.server().getIconBytes();
		} else if (e.welt() != null && e.welt().getIcon() != null && Files.isRegularFile(e.welt().getIcon())) {
			if (hochgeladen.containsKey(e.id())) {
				bytes = hochgeladen.get(e.id());
			} else {
				try (InputStream in = Files.newInputStream(e.welt().getIcon())) {
					bytes = in.readAllBytes();
				} catch (Exception ignoriert) {
					hochgeladen.put(e.id(), null);
				}
			}
		}
		if (bytes == null) return null;
		FaviconTexture f = symbole.get(e.id());
		if (f == null) {
			f = e.server() != null ? FaviconTexture.forServer(mc.getTextureManager(), e.server().ip)
					: FaviconTexture.forWorld(mc.getTextureManager(), e.welt().getLevelId());
			symbole.put(e.id(), f);
		}
		if (!Arrays.equals(bytes, hochgeladen.get(e.id())) || !hochgeladen.containsKey(e.id())) {
			try {
				f.upload(NativeImage.read(bytes));
				hochgeladen.put(e.id(), bytes);
			} catch (Exception ex) {
				hochgeladen.put(e.id(), null);
				f.clear();
				return null;
			}
		}
		return f.textureLocation();
	}

	/** Startet die Welt bzw. verbindet mit dem Server. */
	public void starten(Eintrag e, Screen zurueck) {
		if (e.server() != null) {
			BambusClient.config.letzterServer = e.server().ip;
			BambusClient.config.speichern();
			ConnectScreen.startConnecting(zurueck, mc, ServerAddress.parseString(e.server().ip), e.server(), false, null);
		} else if (e.welt() != null) {
			if (e.welt().isLocked() || !e.welt().primaryActionActive() || e.welt().requiresManualConversion()) {
				mc.setScreen(new SelectWorldScreen(zurueck));   // Sonderfälle (Umwandeln, gesperrt) klärt die normale Liste
			} else {
				mc.createWorldOpenFlows().openWorld(e.welt().getLevelId(), () -> mc.setScreen(zurueck));
			}
		}
	}

	/** „vor 5 Min.“, „vor 3 Std.“, „gestern“, „vor 4 Tagen“ … */
	private static String wann(long zeit) {
		if (zeit <= 0) return "";
		long min = (System.currentTimeMillis() - zeit) / 60000;
		if (de.bambus.client.Sprache.englisch()) {
			if (min < 1) return "Played just now";
			if (min < 60) return "Played " + min + " min ago";
			if (min < 60 * 24) return "Played " + (min / 60) + " h ago";
			long tage = min / (60 * 24);
			return tage == 1 ? "Played yesterday" : "Played " + tage + " days ago";
		}
		if (min < 1) return "Gerade gespielt";
		if (min < 60) return "Vor " + min + " Min. gespielt";
		if (min < 60 * 24) return "Vor " + (min / 60) + " Std. gespielt";
		long tage = min / (60 * 24);
		return tage == 1 ? "Gestern gespielt" : "Vor " + tage + " Tagen gespielt";
	}
}
