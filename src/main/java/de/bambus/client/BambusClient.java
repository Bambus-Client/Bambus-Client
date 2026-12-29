package de.bambus.client;

import com.mojang.blaze3d.platform.InputConstants;
import de.bambus.client.hud.*;
import de.bambus.client.screen.BambusMenuScreen;
import de.bambus.client.screen.BambusTitelScreen;
import de.bambus.client.screen.KlassischerTitelScreen;
import de.bambus.client.screen.BambusAuswahlScreen;
import de.bambus.client.screen.GarderobeScreen;
import de.bambus.client.screen.NeonKarte;
import de.bambus.client.screen.HudEditorScreen;
import de.bambus.client.screen.Neon;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.world.InteractionResult;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import de.bambus.client.render.CapeLayer;
import de.bambus.client.render.FlügelLayer;
import de.bambus.client.render.HutLayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

public class BambusClient implements ClientModInitializer {

	public static final String MOD_ID = "bambus";
	public static final String VERSION = "3.4.0";
	public static final String MINECRAFT = net.minecraft.SharedConstants.getCurrentVersion().name();
	private static final String FENSTERTITEL = "Bambus Client " + VERSION + " – Minecraft " + MINECRAFT;

	public static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("Bambus");

	public static BambusConfig config = new BambusConfig();
	private static int screenshotIn = 0;

	public static final List<HudModul> MODULE = List.of(
			new TitelModul(),
			new FpsModul(),
			new CpsModul(),
			new TastenModul(),
			new ServerModul(),
			new PingModul(),
			new ToggleSprintModul(),
			new RüstungModul(),
			new HandModul(),
			new EffekteModul(),
			new ZielModul(),
			new ComboModul(),
			new ReachModul(),
			new TapModul(),
			new KillModul(),
			new PfeileModul(),
			new CooldownModul(),
			new WeltModul(WeltModul.Art.RICHTUNG),
			new WeltModul(WeltModul.Art.BIOM),
			new WeltModul(WeltModul.Art.TEMPO),
			new WeltModul(WeltModul.Art.UHR),
			new WeltModul(WeltModul.Art.SPEICHER),
			new TntModul(),
			new KompassModul(),
			new KoordinatenModul(),
			new SpielzeitModul(),
			new IngameTagModul(),
			new MusikModul(),
			new MediaPlayerModul()
	);

	private static KeyMapping menuTaste;
	private static KeyMapping wegpunktTaste;
	private static KeyMapping zoomTaste;
	private static KeyMapping freelookTaste;
	private static KeyMapping hudTaste;
	private static KeyMapping koordinatenTaste;
	private static KeyMapping musikPause, musikWeiter, musikZurueck;
	private static KeyMapping emoteTaste;

	public static KeyMapping emoteTaste() {
		return emoteTaste;
	}

	private static boolean ersterTick = true;

	@Override
	public void onInitializeClient() {
		config = BambusConfig.laden();
		de.bambus.client.mods.Mods.beimStart();
		Runtime.getRuntime().addShutdownHook(new Thread(de.bambus.client.mods.Neustart::beimBeenden, "Bambus Mods"));
		if (!config.waldEingefuehrt) {
			config.waldEingefuehrt = true;
			if ("synthwave".equals(config.menueHintergrund)) config.menueHintergrund = "bambuswald";
			config.speichern();
		}
		ModulAufteilung.uebernehmen(config);

		KeyMapping.Category kategorie = KeyMapping.Category.register(
				Identifier.fromNamespaceAndPath(MOD_ID, "bambus"));
		menuTaste = taste("menu", InputConstants.KEY_RSHIFT, kategorie);
		zoomTaste = taste("zoom", InputConstants.KEY_C, kategorie);
		freelookTaste = taste("freelook", InputConstants.KEY_LALT, kategorie);
		hudTaste = taste("hud", InputConstants.KEY_H, kategorie);
		koordinatenTaste = taste("koordinaten", InputConstants.UNKNOWN.getValue(), kategorie);
		musikPause = taste("musik_pause", InputConstants.UNKNOWN.getValue(), kategorie);
		musikWeiter = taste("musik_weiter", InputConstants.UNKNOWN.getValue(), kategorie);
		musikZurueck = taste("musik_zurueck", InputConstants.UNKNOWN.getValue(), kategorie);
		emoteTaste = taste("emotes", InputConstants.KEY_B, kategorie);
		wegpunktTaste = taste("wegpunkt", InputConstants.KEY_N, kategorie);

		ClientTickEvents.END_CLIENT_TICK.register(BambusClient::tick);

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			Blätter.weltBetreten();
			if (client.getCurrentServer() != null && !client.isLocalServer()) {
				config.letzterServer = client.getCurrentServer().ip;
			}
			client.execute(() -> Profile.serverBetreten(client));
		});
		ClientReceiveMessageEvents.GAME.register((nachricht, ueberlagerung) -> Blätter.nachricht(nachricht.getString()));
		Statistik.laden();
		Kampf.killHoerer = (opfer, spieler) -> {
			Kosmetik.killEffekt(opfer);
			if (spieler && config.autoScreenshot) {
				screenshotIn = 6;
			}
		};
		Anzeigen.registrieren();
		Ladebildschirm.registrieren();
		AttackEntityCallback.EVENT.register((spieler, welt, hand, entity, treffer) -> {
			if (welt.isClientSide()) {
				if (Kampf.schuetzeFreund(spieler, entity)) {
					return InteractionResult.FAIL;
				}
				Kampf.angriff(spieler, entity);
			}
			return InteractionResult.PASS;
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
			Musik.stoppe();
			DiscordStatus.trennen();
			Statistik.speichern();
			de.bambus.client.mods.Neustart.beimBeenden();
		});
		ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
			EigeneKosmetik.neuLaden();
			de.bambus.client.emote.EigeneEmotes.neuLaden();
			Hinweise.versionPruefen();
			Hinweise.vulkanPruefen();
			serverFavoritenEintragen(mc);
		});

		LivingEntityFeatureRendererRegistrationCallback.EVENT.register(BambusClient::registriereFluegel);

		HudElementRegistry.attachElementBefore(
				VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath(MOD_ID, "hud"),
				BambusClient::zeichneHud);

		HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, vanilla -> (g, delta) -> {
			if (config.fadenkreuzAn) {
				Fadenkreuz.zeichne(g, Minecraft.getInstance());
			} else {
				vanilla.render(g, delta);
			}
		});

		ScreenEvents.AFTER_INIT.register((client, screen, breite, hoehe) ->
				ScreenEvents.afterRender(screen).register((s, grafik, mausX, mausY, d) -> Hinweise.zeichne(grafik, client)));
		ScreenEvents.AFTER_INIT.register((client, screen, breite, hoehe) -> {
			if (screen instanceof ChatScreen) {
				ScreenMouseEvents.allowMouseClick(screen).register((s, klick) -> {
					if (klick.button() != 0 || !config.hudAn) return true;
					for (HudModul m : MODULE) {
						if (m instanceof MediaPlayerModul player && player.klick(client, klick.x(), klick.y())) return false;
					}
					return true;
				});
			}
		});
		ScreenEvents.AFTER_INIT.register((client, screen, breite, hoehe) -> Sortieren.knopfAnbringen(client, screen, breite, hoehe));
		ScreenEvents.AFTER_INIT.register((client, screen, breite, hoehe) -> {
			if (screen instanceof TitleScreen) {
				Screens.getButtons(screen).add(Button.builder(Component.literal(Sprache.t("§bBAMBUS")),
								b -> client.setScreen(new BambusMenuScreen(screen)))
						.bounds(breite - 84, 6, 78, 20).build());
				ScreenEvents.afterRender(screen).register(
						(s, grafik, mausX, mausY, d) -> zeichneTitelLogo(grafik));
			}
			if (screen instanceof PauseScreen pause && pause.showsPauseMenu() && !(screen instanceof de.bambus.client.screen.BambusPauseScreen)) {
				int h = Math.max(70, Math.min(140, hoehe - 40));
				Screens.getButtons(screen).add(new NeonKarte(10, (hoehe - h) / 2, 96, h, "GARDEROBE", "KOSMETIK ANPASSEN",
						NeonKarte.AVATAR, () -> client.setScreen(new GarderobeScreen(screen))));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void registriereFluegel(EntityType<? extends LivingEntity> typ, LivingEntityRenderer<?, ?, ?> renderer,
										   LivingEntityFeatureRendererRegistrationCallback.RegistrationHelper helfer,
										   EntityRendererProvider.Context kontext) {
		if (renderer instanceof AvatarRenderer) {
			helfer.register(new CapeLayer((AvatarRenderer) renderer));
			helfer.register(new FlügelLayer((AvatarRenderer) renderer));
			helfer.register(new HutLayer((AvatarRenderer) renderer));
		}
	}

	private static void serverFavoritenEintragen(Minecraft mc) {
		if (config.serverFavoriten == null || config.serverFavoriten.isEmpty()) return;
		try {
			net.minecraft.client.multiplayer.ServerList liste = new net.minecraft.client.multiplayer.ServerList(mc);
			liste.load();
			boolean neu = false;
			for (String eintrag : config.serverFavoriten) {
				String[] t = eintrag.split("\\|", 2);
				String name = t[0].trim(), adresse = (t.length > 1 ? t[1] : t[0]).trim();
				if (adresse.isEmpty() || liste.get(adresse) != null) continue;
				liste.add(new net.minecraft.client.multiplayer.ServerData(name.isEmpty() ? adresse : name, adresse,
						net.minecraft.client.multiplayer.ServerData.Type.OTHER), false);
				String stern = adresse.toLowerCase(java.util.Locale.ROOT);
				if (!config.serverSterne.contains(stern)) config.serverSterne.add(stern);
				neu = true;
			}
			if (neu) {
				liste.save();
				config.speichern();
			}
		} catch (Exception e) {
			LOGGER.warn("Server-Favoriten konnten nicht eingetragen werden", e);
		}
	}

	public static ToggleSprintModul toggleSprint() {
		for (HudModul m : MODULE) if (m instanceof ToggleSprintModul t) return t;
		throw new IllegalStateException("Toggle-Sprint-Modul fehlt");
	}

	private static void pingVerlaufUebernehmen() {
		BambusConfig.ModulPos alt = config.module.remove(PingModul.ALTE_ID);
		if (alt == null || !alt.an || config.module.containsKey(PingModul.ID)) return;
		BambusConfig.ModulPos neu = new BambusConfig.ModulPos(alt.x, alt.y);
		neu.an = true;
		neu.groesse = alt.groesse;
		neu.optionen.putAll(alt.optionen == null ? java.util.Map.of() : alt.optionen);
		neu.optionen.put("verlauf", true);
		config.module.put(PingModul.ID, neu);
		config.speichern();
	}

	private static KeyMapping taste(String name, int taste, KeyMapping.Category kategorie) {
		return KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.bambus." + name, InputConstants.Type.KEYSYM, taste, kategorie));
	}

	private static int takt;

	public static void einstellungenNeuLesen(Minecraft mc) {
		BambusConfig neu = BambusConfig.vonAussenGeaendert();
		if (neu == null) return;
		config = neu;
		toggleSprint().ausConfigUebernehmen(neu);
		Funktionen.sprintUndSchleichenAnwenden(mc);
		LOGGER.info("Einstellungen von außen übernommen");
	}

	private static void tick(Minecraft mc) {
		mc.getWindow().setTitle(FENSTERTITEL);
		de.bambus.client.mods.Hintergrund.tick(mc);
		if (!de.bambus.client.mods.Hintergrund.amZug()) return;
		de.bambus.client.mods.Neustart.tick(mc);
		if (de.bambus.client.mods.Hintergrund.stand() == de.bambus.client.mods.Hintergrund.Stand.AUS) de.bambus.client.mods.LiveLader.tick(mc);
		if (++takt % 40 == 0) {
			einstellungenNeuLesen(mc);
		}
		if (mc.level != null && mc.player != null) {
			Blätter.tick(mc);
		}

		if (mc.screen instanceof TitleScreen && mc.getOverlay() == null && config.bambusHauptmenue && !BambusTitelScreen.vanillaGewuenscht
				|| mc.screen instanceof BambusTitelScreen && !config.neuesDesign
				|| mc.screen instanceof KlassischerTitelScreen && config.neuesDesign) {
			mc.setScreen(config.neuesDesign ? new BambusTitelScreen() : new KlassischerTitelScreen());
		}

		if (ersterTick) {
			ersterTick = false;
			if (config.toggleSprint || config.toggleSneak) {
				Funktionen.sprintUndSchleichenAnwenden(mc);
			}
			toggleSprint().ausConfigUebernehmen(config);
			pingVerlaufUebernehmen();
			if (config.lowEnd != (config.lowEndAlt != null) || config.lowEnd) {
				Visuals.lowEnd(mc, config.lowEnd);
			}
		}

		toggleSprint().anwenden(mc);

		while (menuTaste.consumeClick()) {
			if (mc.screen == null) {
				mc.setScreen(config.neuesDesign && mc.player != null ? new de.bambus.client.screen.HudEditorScreen(null, true)
						: new BambusAuswahlScreen());
			}
		}

		while (hudTaste.consumeClick()) {
			config.hudAn = !config.hudAn;
			config.speichern();
			Hinweise.zeige("hud", "Bambus-HUD", config.hudAn ? "eingeschaltet" : "ausgeschaltet", Farben.NEON);
			if (mc.player != null) {
				Kompat.meldung(mc.player,
						Component.literal(Sprache.t("§aBambus-HUD: " + (config.hudAn ? "an" : "aus"))), true);
			}
		}

		Funktionen.zoomTick(mc, zoomTaste.isDown());
		Funktionen.freelookTick(mc, freelookTaste.isDown());
		Funktionen.fullbrightTick(mc);
		Kosmetik.tick(mc);
		Kampf.tick(mc);
		Visuals.tick(mc);
		WeltModul.tick(mc);
		SpielzeitModul.tick(mc);
		PingModul.tick(mc);
		boolean musikGebraucht = false;
		Boolean nurSpotify = null;
		for (HudModul m : MODULE) {
			Boolean wunsch = null;
			if (m instanceof MusikModul musik) {
				musik.tick();
				wunsch = musik.spotifyWunsch();
			} else if (m instanceof MediaPlayerModul player) {
				wunsch = player.spotifyWunsch();
			}
			if (wunsch != null) {
				musikGebraucht = true;
				if (nurSpotify == null) nurSpotify = wunsch;
			}
		}
		if (nurSpotify != null) Musik.nurSpotify(nurSpotify);
		Musik.tick(musikGebraucht);
		while (musikPause.consumeClick()) Musik.pause();
		while (musikWeiter.consumeClick()) Musik.weiter();
		while (musikZurueck.consumeClick()) Musik.zurueck();
		while (emoteTaste.consumeClick()) {
			if (mc.screen == null && mc.player != null) mc.setScreen(new de.bambus.client.screen.EmoteRadScreen());
		}
		de.bambus.client.emote.Emotes.tick(mc);
		Sortieren.tick(mc);
		while (wegpunktTaste.consumeClick()) {
			if (mc.screen == null && mc.player != null) {
				Wegpunkte.Punkt p = Wegpunkte.hierSetzen(mc, null);
				if (p != null) {
					Hinweise.zeige("karte", "Wegpunkt gesetzt: " + p.name,
							p.x + " / " + p.y + " / " + p.z + " · Mod-Menü → Module → Wegpunkte", 0xFF000000 | p.farbe);
				}
			}
		}
		while (koordinatenTaste.consumeClick()) {
			String k = KoordinatenModul.alsText(mc);
			if (!k.isEmpty()) {
				mc.keyboardHandler.setClipboard(k);
				Hinweise.zeige("richtung", "Koordinaten kopiert", k, Farben.NEON);
			}
		}
		Statistik.tick(mc.level != null);
		DiscordStatus.tick(mc);
		Hinweise.tick(mc);
		if (screenshotIn > 0 && --screenshotIn == 0 && mc.player != null) {
			net.minecraft.client.Screenshot.grab(mc.gameDirectory, mc.getMainRenderTarget(), nachricht -> {
				Kompat.meldung(mc.player, nachricht, false);
				Hinweise.zeige("kamera", "Screenshot gespeichert", "Kill-Screenshot im Ordner screenshots", Farben.NEON_CYAN);
			});
		}
	}

	private static void zeichneHud(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		Farben.themaAnwenden(config.thema);
		Funktionen.zaehleKlicks(mc);

		if (mc.screen == null && !mc.options.hideGui) {
			Hinweise.zeichne(g, mc);
		}
		if (!config.hudAn || mc.player == null || mc.options.hideGui || mc.screen instanceof HudEditorScreen) {
			return;
		}
		for (HudModul m : MODULE) {
			if (m instanceof MusikModul musik) musik.welt(g, mc);
		}
		for (HudModul m : MODULE) {
			if (m.pos().an) {
				m.zeichneAnPosition(g, mc, false);
			}
		}
	}

	private static void zeichneTitelLogo(GuiGraphics g) {
		Font font = Minecraft.getInstance().font;
		g.fill(4, 4, 150, 42, 0xA0050A10);
		Neon.ecken(g, 4, 4, 146, 38, 8, Farben.NEON_CYAN);
		Neon.logo(g, 12, 11, 24);
		Neon.leuchtText(g, font, "BAMBUS", 30, 11, 2.0f, Farben.NEON);
		Neon.text(g, font, "CLIENT  v" + VERSION, 31, 30, 0.75f, Farben.NEON_CYAN, false);
	}
}
