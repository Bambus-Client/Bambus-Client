package de.bambus.client.mods;

import de.bambus.client.Hinweise;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.LanguageAdapter;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.fabricmc.loader.api.metadata.ModDependency;
import net.fabricmc.loader.impl.FabricLoaderImpl;
import net.fabricmc.loader.impl.ModContainerImpl;
import net.fabricmc.loader.impl.discovery.ModCandidateImpl;
import net.fabricmc.loader.impl.entrypoint.EntrypointStorage;
import net.fabricmc.loader.impl.launch.FabricLauncher;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import net.fabricmc.loader.impl.metadata.DependencyOverrides;
import net.fabricmc.loader.impl.metadata.EntrypointMetadata;
import net.fabricmc.loader.impl.metadata.LoaderModMetadata;
import net.fabricmc.loader.impl.metadata.ModMetadataParser;
import net.fabricmc.loader.impl.metadata.NestedJarEntry;
import net.fabricmc.loader.impl.metadata.VersionOverrides;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.Fluid;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Lädt einfache Mods ohne Neustart ins laufende Spiel – und entscheidet vorher, ob das geht.
 *
 * <p>Live geht nur, was Minecraft nicht grundlegend verändert: eine Mod, die Bildschirme, HUD-Anzeigen,
 * Tastenkürzel oder Befehle mitbringt, lässt sich sofort starten. Neue Blöcke, Items, Kreaturen oder Spieldaten
 * gehen auch ohne Neustart, aber nur im Hauptmenü – dort öffnet Bambus die Register kurz ({@link OffeneRegister}).
 * Läuft gerade eine Welt, lädt die Mod, sobald man ins Hauptmenü zurückkehrt. Wer Minecraft-Code beim Start
 * umschreibt (Mixins) oder eigene Register und Netzwerk-Pakete anlegt, braucht weiterhin einen Neustart.
 * Die Prüfung liest dafür die fabric.mod.json und die Klassen der Mod (ohne sie auszuführen).</p>
 */
public final class LiveLader {

	private LiveLader() {}

	/**
	 * Ergebnis der Prüfung: {@code gruende} verlangen einen Neustart, {@code inhalte} nur das Hauptmenü
	 * (neue Spielinhalte). Beides leer = sofort live.
	 */
	public record Pruefung(List<String> gruende, List<String> inhalte) {
		public boolean live() {
			return gruende.isEmpty() && inhalte.isEmpty();
		}

		/** Geht ohne Neustart, aber nur im Hauptmenü. */
		public boolean imMenue() {
			return gruende.isEmpty() && !inhalte.isEmpty();
		}
	}

	/** Gerade laufen die Einstiegspunkte einer live geladenen Mod (für Tastenkürzel, siehe Mixin). */
	private static volatile boolean laedt;
	/** So endet der Grund, wenn eine Abhängigkeit fehlt – sie kann noch dazukommen. */
	private static final String LAEUFT_NOCH_NICHT = ", das noch nicht läuft";
	/** Die Mod ruft Teile von Minecraft oder Fabric auf, die es hier nicht gibt – daran ändert auch ein Neustart nichts. */
	private static final String PASST_NICHT = "nicht für Minecraft " + de.bambus.client.BambusClient.MINECRAFT + " gebaut";
	/** Mods, deren Live-Start fehlschlug: Ihre Klassen sind schon geladen, ein zweiter Versuch liefe nur halb. */
	private static final Set<String> GESCHEITERT = Collections.synchronizedSet(new HashSet<>());
	/** Tastenkürzel, die die gerade startende Mod angemeldet hat. */
	private static final List<KeyMapping> NEUE_TASTEN = new ArrayList<>();
	private static final Pattern ZWISCHENNAME = Pattern.compile("net/minecraft/class_\\d+");

	// ================================================================ Für den Mods-Ordner

	/**
	 * Prüft Dateien, die gerade in den Mods-Ordner kamen oder wieder eingeschaltet wurden (erste = gewählte Mod,
	 * Rest = mitgekommene Abhängigkeiten). Darf im Hintergrund laufen; die Gründe merkt sich {@link Mods}.
	 */
	public static Pruefung pruefeDateien(List<String> namen) {
		Pruefung p = pruefe(pfade(namen));
		if (!p.gruende().isEmpty()) {
			Mods.neustartNoetig(namen.get(0), p.gruende());
			if (p.gruende().stream().allMatch(g -> kannSichAendern(g, imHauptmenue()))) Mods.spaeterPruefen(namen);
		}
		return p;
	}

	/** Kann dieser Grund wegfallen, ohne dass Minecraft neu startet – im Hauptmenü oder wenn eine andere Mod geladen ist? */
	private static boolean kannSichAendern(String grund, boolean hauptmenue) {
		return grund.endsWith(LAEUFT_NOCH_NICHT) || !hauptmenue && grund.endsWith(MixinLive.LAEUFT_SCHON);
	}

	/**
	 * Lädt geprüfte Dateien live (Render-Thread). Mods mit neuen Inhalten ({@link Pruefung#imMenue()}) nur im
	 * Hauptmenü – sonst warten sie dort ({@link #tick}). Gibt null zurück, sonst warum es (noch) nicht ging.
	 */
	public static String ladeDateien(List<String> namen, Pruefung pruefung) {
		if (pruefung.imMenue() && !imHauptmenue()) {
			Mods.imMenue(namen, pruefung.inhalte());
			return "lädt im Hauptmenü";
		}
		List<Path> pfade = pfade(namen);
		for (Path p : pfade) if (!Files.isRegularFile(p)) return "nicht mehr im Mods-Ordner";   // inzwischen gelöscht oder ausgeschaltet
		String fehler = lade(pfade, pruefung.imMenue());
		if (fehler == null) Mods.live(namen);
		else if (fehler.equals(PASST_NICHT)) Mods.passtNicht(namen.get(0), fehler);
		else Mods.neustartNoetig(namen.get(0), List.of(fehler));
		return fehler;
	}

	/** Hauptmenü: keine Welt, kein Server, keine Verbindung – nichts hängt an den Registern. */
	public static boolean imHauptmenue() {
		Minecraft mc = Minecraft.getInstance();
		return mc.level == null && mc.player == null && mc.getConnection() == null && mc.getSingleplayerServer() == null
				&& !(mc.screen instanceof ConnectScreen) && mc.getOverlay() == null;
	}

	/** So viele Ticks muss das Hauptmenü ruhig offen sein – bis dahin hat Minecraft die alte Welt ganz losgelassen. */
	private static final int RUHE = 20;
	private static int ruhig;
	private static boolean warWeg;
	private static volatile boolean prueft;

	/**
	 * Jeden Tick: Im Hauptmenü Mods laden, die darauf gewartet haben, und abgelehnte noch einmal prüfen – eine nach der
	 * anderen, denn die eine kann die andere brauchen. Geprüft wird im Hintergrund, geladen im Render-Thread.
	 */
	public static void tick(Minecraft mc) {
		if (!imHauptmenue()) {
			ruhig = 0;
			warWeg |= mc.level != null;
			return;
		}
		if (prueft || ++ruhig < RUHE) return;
		if (warWeg) {
			warWeg = false;
			Weltreste.loslassen(mc);
			Mods.nochmalPruefen();
		}
		boolean versprochen = Mods.wartetEtwas();   // wartende kommen vor abgelehnten an die Reihe
		List<String> namen = Mods.naechsteGruppe();
		if (namen == null) return;
		prueft = true;
		Thread t = new Thread(() -> {
			Pruefung p = null;
			try {
				p = pruefeDateien(namen);
			} catch (Throwable unerwartet) {
				de.bambus.client.BambusClient.LOGGER.warn("[Bambus] {} ließ sich nicht prüfen", namen.get(0), unerwartet);
			}
			Pruefung ergebnis = p;
			mc.execute(() -> {
				prueft = false;
				if (ergebnis != null && ergebnis.gruende().isEmpty()) ladeImMenue(namen, ergebnis);
				else if (versprochen) Hinweise.zeige("mods", "Braucht doch einen Neustart", name(namen), 0xFFFBBF24);
			});
		}, "Bambus Mod-Prüfung");
		t.setDaemon(true);
		t.start();
	}

	private static void ladeImMenue(List<String> namen, Pruefung pruefung) {
		if (!imHauptmenue()) {   // inzwischen einer Welt beigetreten: beim nächsten Mal
			Mods.imMenue(namen, pruefung.inhalte());
			return;
		}
		String name = name(namen);
		if (ladeDateien(namen, pruefung) == null) {
			Hinweise.zeige("mods", "Ohne Neustart geladen", name, 0xFF4ADE80);
		} else if (Mods.wirdAus(namen.get(0))) {
			Hinweise.zeige("mods", "Mod passt nicht", name + ": " + PASST_NICHT, 0xFFFF5A6E);
		} else {
			Hinweise.zeige("mods", "Braucht doch einen Neustart", name, 0xFFFBBF24);
		}
	}

	/** Name der gewählten Mod für Hinweise. */
	private static String name(List<String> namen) {
		try {
			return Jar.lies(Mods.ordner().resolve(namen.get(0))).meta.getName();
		} catch (Throwable unlesbar) {
			return namen.get(0);
		}
	}

	/** Pfade im Mods-Ordner, Abhängigkeiten zuerst. */
	private static List<Path> pfade(List<String> namen) {
		List<Path> l = new ArrayList<>();
		for (String n : namen) l.add(0, Mods.ordner().resolve(n));
		return l;
	}

	// ================================================================ Prüfen

	/**
	 * Prüft Mods, die zusammen dazukommen (Mod samt Abhängigkeiten). Darf außerhalb des Render-Threads
	 * laufen. Live geht es nur, wenn keine einzige davon einen Neustart braucht.
	 */
	private static Pruefung pruefe(List<Path> jars) {
		Set<String> gruende = new LinkedHashSet<>(), inhalte = new LinkedHashSet<>();
		try {
			List<Jar> gruppe = new ArrayList<>();
			for (Path p : mitEingebetteten(jars)) gruppe.add(Jar.lies(p));
			for (Jar j : gruppe) if (GESCHEITERT.contains(j.meta.getId())) gruende.add("ließ sich vorhin nicht ohne Neustart starten");
			Map<String, Version> mitgebracht = new HashMap<>();
			for (Jar j : gruppe) {
				mitgebracht.put(j.meta.getId(), j.meta.getVersion());
				for (String id : j.meta.getProvides()) mitgebracht.put(id, j.meta.getVersion());
			}
			for (int i = 0; i < gruppe.size(); i++) {
				Jar j = gruppe.get(i);
				String vor = j.pfad.equals(jars.get(0)) ? "" : j.meta.getName() + ": ";
				for (String g : j.gruende(mitgebracht)) (Inhalte.IM_MENUE.contains(g) ? inhalte : gruende).add(vor + g);
			}
		} catch (Throwable t) {
			gruende.add("ließ sich nicht prüfen");
		}
		return new Pruefung(new ArrayList<>(gruende), new ArrayList<>(inhalte));
	}

	/**
	 * Die Mods samt ihrer eingebauten Mods (Jar-in-Jar), die noch nicht laufen – eingebaute vor ihrer Mod. Fabric
	 * packt sie beim Start selbst aus; live legt Bambus sie unter .fabric/bambus-live ab (Name = Prüfsumme, so
	 * wird eine Datei, die schon im Klassenpfad steht, nie überschrieben).
	 */
	private static List<Path> mitEingebetteten(List<Path> jars) throws Exception {
		List<Path> alle = new ArrayList<>();
		Set<String> ids = new HashSet<>();
		for (Path p : jars) einbetten(p, alle, ids);
		return alle;
	}

	private static void einbetten(Path jar, List<Path> alle, Set<String> ids) throws Exception {
		LoaderModMetadata meta;
		List<Path> innen = new ArrayList<>();
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			ZipEntry json = zip.getEntry("fabric.mod.json");
			if (json == null) throw new IOException("keine Fabric-Mod");
			meta = metadaten(zip.getInputStream(json), jar);
			for (NestedJarEntry n : meta.getJars()) {
				ZipEntry e = zip.getEntry(n.getFile());
				if (e == null) continue;
				try (InputStream in = zip.getInputStream(e)) {
					innen.add(auspacken(n.getFile(), in.readAllBytes()));
				}
			}
		}
		if (!ids.add(meta.getId())) return;
		for (Path p : innen) {
			String id;
			try (ZipFile zip = new ZipFile(p.toFile())) {
				ZipEntry json = zip.getEntry("fabric.mod.json");
				if (json == null) throw new IOException("keine Fabric-Mod");
				id = metadaten(zip.getInputStream(json), p).getId();
			}
			if (!FabricLoader.getInstance().isModLoaded(id)) einbetten(p, alle, ids);   // läuft schon: Fabric nimmt auch nur eine
		}
		alle.add(jar);
	}

	private static Path auspacken(String name, byte[] jar) throws Exception {
		StringBuilder pruef = new StringBuilder();
		for (byte b : java.security.MessageDigest.getInstance("SHA-1").digest(jar)) pruef.append(String.format("%02x", b));
		Path ziel = FabricLoader.getInstance().getGameDir().resolve(".fabric").resolve("bambus-live").resolve(pruef.toString())
				.resolve(Path.of(name).getFileName().toString());
		if (!Files.isRegularFile(ziel) || Files.size(ziel) != jar.length) {
			Files.createDirectories(ziel.getParent());
			Path tmp = ziel.resolveSibling(ziel.getFileName() + ".tmp");
			Files.write(tmp, jar);
			Files.move(tmp, ziel, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		}
		return ziel;
	}

	/** Eine gelesene Mod-Datei: Metadaten, Klassen und was sonst drinliegt. */
	private static final class Jar {
		final LoaderModMetadata meta;
		final Path pfad;
		final Map<String, Klasse> klassen = new HashMap<>();
		boolean daten, assets;

		private Jar(LoaderModMetadata meta, Path pfad) {
			this.meta = meta;
			this.pfad = pfad;
		}

		static Jar lies(Path pfad) throws Exception {
			try (ZipFile zip = new ZipFile(pfad.toFile())) {
				ZipEntry json = zip.getEntry("fabric.mod.json");
				if (json == null) throw new IOException("keine Fabric-Mod");
				Jar j = new Jar(metadaten(zip.getInputStream(json), pfad), pfad);
				for (ZipEntry e : Collections.list(zip.entries())) {
					String n = e.getName();
					if (e.isDirectory()) continue;
					if (n.endsWith(".class") && !n.startsWith("META-INF/")) {
						try (InputStream in = zip.getInputStream(e)) {
							Klasse k = Klasse.lies(in.readAllBytes());
							if (k != null) j.klassen.put(k.name, k);
						}
					} else if (n.startsWith("data/")) {
						j.daten = true;
					} else if (n.startsWith("assets/")) {
						j.assets = true;
					}
				}
				return j;
			}
		}

		/** Warum diese Mod nicht live laden kann (leer = sie kann). */
		List<String> gruende(Map<String, Version> mitgebracht) throws Exception {
			List<String> g = new ArrayList<>();
			FabricLoader fl = FabricLoader.getInstance();
			if (!meta.loadsInEnvironment(EnvType.CLIENT)) g.add("läuft nur auf Servern");
			if (fl.isModLoaded(meta.getId())) g.add("ist schon in einer anderen Version geladen");
			if (!meta.getMixinConfigs(EnvType.CLIENT).isEmpty()) {
				String gegen = MixinLive.grundGegen();
				if (gegen == null) gegen = MixinLive.bedenken(pfad, meta.getMixinConfigs(EnvType.CLIENT));
				if (gegen != null && MixinLive.IM_MENUE.contains(gegen)) g.add(gegen);   // geht im Hauptmenü
				else if (gegen != null) g.add("verändert Minecraft-Code beim Start (Mixins) – " + gegen);
			}
			if (meta.getClassTweaker() != null) {
				String gegen = MixinLive.grundGegen();
				if (gegen == null) gegen = MixinLive.tweakerBedenken(pfad, meta.getClassTweaker());
				if (gegen != null) g.add("öffnet Minecraft-Klassen beim Start (Access Widener) – " + gegen);
			}
			for (String sprache : meta.getLanguageAdapterDefinitions().keySet()) {
				if (sprachen().containsKey(sprache)) g.add("bringt die Programmiersprache „" + sprache + "“ mit, die schon läuft");   // Fabric kennt jeden Namen nur einmal
			}
			if (!meta.getEntrypoints("preLaunch").isEmpty()) g.add("muss vor dem Spielstart laden");
			for (ModDependency d : meta.getDependencies()) {
				Version da = mitgebracht.containsKey(d.getModId()) ? mitgebracht.get(d.getModId())
						: fl.getModContainer(d.getModId()).map(c -> c.getMetadata().getVersion()).orElse(null);
				if (d.getKind() == ModDependency.Kind.DEPENDS && da == null) g.add("braucht " + d.getModId() + LAEUFT_NOCH_NICHT);
				else if (d.getKind() == ModDependency.Kind.DEPENDS && !d.matches(da)) g.add("braucht eine andere Version von " + d.getModId() + " (da ist " + da.getFriendlyString() + ")");
				if (d.getKind() == ModDependency.Kind.BREAKS && da != null && d.matches(da)) g.add("verträgt sich nicht mit " + d.getModId());
			}
			// … und umgekehrt: Lehnt eine Mod, die schon läuft, diese hier ab?
			for (ModContainer c : fl.getAllMods()) {
				for (ModDependency d : c.getMetadata().getDependencies()) {
					if (d.getKind() != ModDependency.Kind.BREAKS || !d.getModId().equals(meta.getId()) && !meta.getProvides().contains(d.getModId())) continue;
					if (d.matches(meta.getVersion())) g.add("verträgt sich nicht mit " + c.getMetadata().getName());
				}
			}
			if (daten) g.add("bringt Spieldaten mit (Rezepte, Beute, Welt)");
			g.addAll(inhalte());
			return g;
		}

		/** Was die Klassen der Mod ins Spiel eintragen würden. */
		private Set<String> inhalte() {
			Set<String> g = new LinkedHashSet<>();
			Inhalte bekannt = Inhalte.get();
			boolean zwischennamen = false;
			for (Klasse k : klassen.values()) {
				for (String c : k.klassen) {
					if (!zwischennamen && ZWISCHENNAME.matcher(c).matches()) zwischennamen = true;
					String grund = bekannt.direkt.get(c);
					if (grund != null) g.add(grund);
					for (Map.Entry<String, String> e : Inhalte.FABRIC.entrySet()) if (c.startsWith(e.getKey())) g.add(e.getValue());
				}
				String oben = inhalt(k.oben, 0);
				if (oben != null) g.add(oben);
				for (String[] m : k.methoden) {
					if (m[1].equals("<init>")) {
						String neu = inhalt(m[0], 0);
						if (neu != null) g.add(neu);
					} else {
						String r = bekannt.register.get(m[0] + "." + m[1]);
						if (r != null) g.add(r);
					}
				}
			}
			if (zwischennamen && !"intermediary".equals(FabricLoader.getInstance().getMappingResolver().getCurrentRuntimeNamespace())) {
				g.add("passt erst nach einem Neustart zu dieser Spielumgebung");
			}
			return g;
		}

		private final Map<String, String> inhaltCache = new HashMap<>();

		/** Ist diese Klasse (oder eine ihrer Oberklassen) ein Spielinhalt wie Block oder Item? Dann der Grund. */
		private String inhalt(String name, int tiefe) {
			if (name == null || tiefe > 24) return null;
			if (inhaltCache.containsKey(name)) return inhaltCache.get(name);
			String grund;
			Klasse eigen = klassen.get(name);
			if (eigen != null) grund = inhalt(eigen.oben, tiefe + 1);
			else grund = Inhalte.get().oberklasse(name);
			inhaltCache.put(name, grund);
			return grund;
		}
	}

	/** Die Arten von Spielinhalten, die nur beim Start eingetragen werden können. */
	private static final class Inhalte {
		private static Inhalte instanz;

		/** Fabric-APIs, die Inhalte oder Netzwerk-Pakete anmelden. */
		static final Map<String, String> FABRIC = Map.of(
				"net/fabricmc/fabric/api/object/builder/", "fügt neue Spielinhalte hinzu",
				"net/fabricmc/fabric/api/event/registry/FabricRegistryBuilder", "legt neue Spiel-Register an",
				"net/fabricmc/fabric/api/event/registry/DynamicRegistries", "legt neue Spiel-Register an",
				"net/fabricmc/fabric/api/itemgroup/v1/FabricItemGroup", "fügt Kreativ-Tabs hinzu",
				"net/fabricmc/fabric/api/networking/v1/PayloadTypeRegistry", "nutzt eigene Netzwerk-Pakete",
				"net/fabricmc/fabric/api/biome/", "verändert die Welterzeugung",
				"net/fabricmc/fabric/api/client/rendering/v1/hud/HudStatusBarHeightRegistry", "ordnet die HUD-Leisten beim Start an");

		/** Gründe, die nur das Hauptmenü brauchen statt eines Neustarts (siehe {@link OffeneRegister}). */
		static final Set<String> IM_MENUE = Set.of(
				"fügt neue Blöcke hinzu", "fügt neue Items hinzu", "fügt neue Kreaturen hinzu", "fügt Kreativ-Tabs hinzu",
				"fügt neue Effekte hinzu", "fügt neue Flüssigkeiten hinzu", "fügt neue Tränke hinzu", "fügt neue Menüs hinzu",
				"fügt neue Partikel hinzu", "fügt neue Rezeptarten hinzu", "fügt neue Spielinhalte hinzu",
				"trägt neue Inhalte ins Spiel ein", "bringt Spieldaten mit (Rezepte, Beute, Welt)",
				// ohne Verbindung sicher: die nächste Verbindung kennt die neuen Pakete von Anfang an
				"nutzt eigene Netzwerk-Pakete",
				// ohne Welt zeichnet niemand Figuren; danach baut das Neuladen der Ressourcen alle Modelle frisch
				MixinLive.MODELLE,
				// Welt, Server und Verbindung gibt es dort nicht; die nächsten entstehen schon mit der Mod
				MixinLive.WELT,
				// ohne Welt ist es still genug, damit Java die Objekte sicher vergrößert
				MixinLive.FELDER);

		/** Art von Spielinhalt → Grund; zählt für die Klasse und alle Unterklassen (als Oberklasse oder per „new“). */
		final Map<Class<?>, String> arten = new LinkedHashMap<>();
		/** Klassen, deren bloße Erwähnung schon reicht (Bauhelfer für Inhalte). */
		final Map<String, String> direkt = new HashMap<>();
		/** „Besitzer.methode“ → Grund, für die Eintrage-Methoden von Registry, Items und Blocks. */
		final Map<String, String> register = new HashMap<>();
		private final Map<String, String> geprueft = new HashMap<>();

		private Inhalte() {
			arten.put(Block.class, "fügt neue Blöcke hinzu");
			arten.put(BlockEntityType.class, "fügt neue Blöcke hinzu");
			arten.put(Item.class, "fügt neue Items hinzu");
			arten.put(EntityType.class, "fügt neue Kreaturen hinzu");
			arten.put(CreativeModeTab.class, "fügt Kreativ-Tabs hinzu");
			arten.put(MobEffect.class, "fügt neue Effekte hinzu");
			arten.put(Fluid.class, "fügt neue Flüssigkeiten hinzu");
			arten.put(Potion.class, "fügt neue Tränke hinzu");
			arten.put(MenuType.class, "fügt neue Menüs hinzu");
			arten.put(ParticleType.class, "fügt neue Partikel hinzu");
			arten.put(RecipeSerializer.class, "fügt neue Rezeptarten hinzu");
			direkt.put(intern(Item.Properties.class), "fügt neue Items hinzu");
			direkt.put(intern(BlockBehaviour.Properties.class), "fügt neue Blöcke hinzu");
			direkt.put(intern(EntityType.Builder.class), "fügt neue Kreaturen hinzu");
			direkt.put(intern(CreativeModeTab.Builder.class), "fügt Kreativ-Tabs hinzu");
			eintragen(Registry.class, null, "trägt neue Inhalte ins Spiel ein");
			eintragen(Items.class, Item.class, "fügt neue Items hinzu");
			eintragen(Blocks.class, Block.class, "fügt neue Blöcke hinzu");
		}

		static synchronized Inhalte get() {
			if (instanz == null) instanz = new Inhalte();
			return instanz;
		}

		/**
		 * Statische Eintrage-Methoden: bei Registry alle mit einem Register als erstem Parameter, bei Items und
		 * Blocks alle mit Parametern, die ein Item bzw. einen Block liefern. Die Namen kommen zur Laufzeit aus
		 * den Klassen selbst – so passen sie zu den Namen, mit denen die Mods übersetzt sind.
		 */
		private void eintragen(Class<?> besitzer, Class<?> liefert, String grund) {
			for (Method m : besitzer.getDeclaredMethods()) {
				if (!Modifier.isStatic(m.getModifiers()) || m.getParameterCount() == 0) continue;
				boolean passt = liefert == null ? m.getParameterTypes()[0] == Registry.class : liefert.isAssignableFrom(m.getReturnType());
				if (passt) register.put(intern(besitzer) + "." + m.getName(), grund);
			}
		}

		/** Grund, falls die Klasse (aus Minecraft oder einer anderen Mod) ein Spielinhalt ist. */
		synchronized String oberklasse(String name) {
			if (geprueft.containsKey(name)) return geprueft.get(name);
			String grund = null;
			if (!name.startsWith("java/") && !name.startsWith("javax/") && !name.startsWith("jdk/") && !name.startsWith("sun/")
					&& !name.startsWith("kotlin/") && !name.startsWith("com/google/") && !name.startsWith("com/mojang/")
					&& !name.startsWith("it/unimi/") && !name.startsWith("org/")) {
				try {
					Class<?> c = Class.forName(name.replace('/', '.'), false, Block.class.getClassLoader());
					for (Map.Entry<Class<?>, String> e : arten.entrySet()) {
						if (e.getKey().isAssignableFrom(c)) {
							grund = e.getValue();
							break;
						}
					}
				} catch (Throwable unbekannt) {
					// Klasse aus einer Mod, die nicht läuft – zählt nicht
				}
			}
			geprueft.put(name, grund);
			return grund;
		}

		private static String intern(Class<?> c) {
			return c.getName().replace('.', '/');
		}
	}

	/** Die für die Prüfung nötigen Teile einer .class-Datei: Name, Oberklasse, erwähnte Klassen und Methoden. */
	private record Klasse(String name, String oben, Set<String> klassen, List<String[]> methoden) {

		static Klasse lies(byte[] b) throws IOException {
			DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
			if (in.readInt() != 0xCAFEBABE) return null;
			in.readUnsignedShort();
			in.readUnsignedShort();
			int n = in.readUnsignedShort();
			String[] utf = new String[n];
			int[] klasse = new int[n], a = new int[n], c = new int[n];
			byte[] art = new byte[n];
			for (int i = 1; i < n; i++) {
				int tag = in.readUnsignedByte();
				art[i] = (byte) tag;
				switch (tag) {
					case 1 -> utf[i] = in.readUTF();
					case 7 -> klasse[i] = in.readUnsignedShort();
					case 9, 10, 11, 12 -> {
						a[i] = in.readUnsignedShort();
						c[i] = in.readUnsignedShort();
					}
					case 3, 4 -> in.readInt();
					case 5, 6 -> {
						in.readLong();
						i++;
					}
					case 8, 16, 19, 20 -> in.readUnsignedShort();
					case 15 -> {
						in.readUnsignedByte();
						in.readUnsignedShort();
					}
					case 17, 18 -> in.readInt();
					default -> throw new IOException("unbekannter Eintrag " + tag);
				}
			}
			in.readUnsignedShort();
			String name = utf[klasse[in.readUnsignedShort()]];
			int oben = in.readUnsignedShort();
			Set<String> klassen = new HashSet<>();
			List<String[]> methoden = new ArrayList<>();
			for (int i = 1; i < n; i++) {
				if (art[i] == 7 && utf[klasse[i]] != null) klassen.add(utf[klasse[i]]);
				if (art[i] == 10 || art[i] == 11) {
					String besitzer = utf[klasse[a[i]]];
					String methode = utf[a[c[i]]];
					if (besitzer != null && methode != null) methoden.add(new String[]{besitzer, methode});
				}
			}
			return new Klasse(name, oben == 0 ? null : utf[klasse[oben]], klassen, methoden);
		}
	}

	private static LoaderModMetadata metadaten(InputStream in, Path pfad) throws Exception {
		try (in) {
			return ModMetadataParser.parseMetadata(in, pfad.toString(), List.of(), new VersionOverrides(),
					new DependencyOverrides(FabricLoader.getInstance().getConfigDir()), FabricLauncherBase.getLauncher().isDevelopment());
		}
	}

	// ================================================================ Laden

	/**
	 * Lädt geprüfte Mods ins laufende Spiel (Abhängigkeiten zuerst): Klassen bekannt machen, bei Fabric als
	 * geladen eintragen, Einstiegspunkte ausführen, Texte und Texturen neu laden. Nur im Render-Thread.
	 * Mit {@code register} stehen die Spiel-Register währenddessen offen (nur im Hauptmenü).
	 *
	 * @return null, wenn alles geklappt hat, sonst eine Fehlermeldung (die Mods gelten dann nach dem Neustart)
	 */
	private static String lade(List<Path> jars, boolean register) {
		List<ModContainerImpl> neu = new ArrayList<>();
		boolean assets = false, zeichner = false;
		// 1. Alles vorbereiten, ohne etwas zu verändern – schlägt hier etwas fehl, bleibt das Spiel unberührt
		FabricLoaderImpl loader;
		FabricLauncher launcher;
		List<ModContainerImpl> mods;
		Map<String, ModContainerImpl> modMap;
		Map<String, Object> adapter;
		EntrypointStorage einstiege;
		OffeneRegister offen = null;
		try {
			loader = FabricLoaderImpl.INSTANCE;
			launcher = FabricLauncherBase.getLauncher();
			mods = feld(loader, "mods");
			modMap = feld(loader, "modMap");
			adapter = feld(loader, "adapterMap");
			einstiege = feld(loader, "entrypointStorage");
			Method plain = ModCandidateImpl.class.getDeclaredMethod("createPlain", List.class, LoaderModMetadata.class, boolean.class, Collection.class);
			plain.setAccessible(true);
			for (Path p : mitEingebetteten(jars)) {
				Jar j = Jar.lies(p);
				ModCandidateImpl kandidat = (ModCandidateImpl) plain.invoke(null, List.of(p), j.meta, false, List.of());
				neu.add(new ModContainerImpl(kandidat));
				assets |= j.assets;
				zeichner |= j.klassen.values().stream().anyMatch(k -> k.klassen.contains(GuiZeichner.FABRIC));
			}
			if (register) offen = OffeneRegister.oeffnen();
		} catch (Throwable t) {
			return "Live-Laden geht hier nicht (" + t.getClass().getSimpleName() + ")";
		}

		// 2. Eintragen: ab hier gehört die Mod zum laufenden Spiel – scheitert etwas, nimmt „rueckweg“ alles zurück
		Set<ModContainer> eigene = new HashSet<>(neu);
		Rueckweg rueckweg = new Rueckweg(neu, mods, modMap, adapter, einstiege, offen);
		try {
			for (ModContainerImpl c : neu) {
				for (Path p : c.getCodeSourcePaths()) launcher.addToClassPath(p);
			}
		} catch (Throwable t) {
			return rueckweg.los("Konnte nicht eingetragen werden: " + t.getMessage(), t);
		}
		// Programmiersprachen (z. B. Kotlin) anmelden, damit die Einstiegspunkte der Mods sie finden
		try {
			for (ModContainerImpl c : neu) {
				for (Map.Entry<String, String> e : c.getInfo().getLanguageAdapterDefinitions().entrySet()) {
					adapter.put(e.getKey(), Class.forName(e.getValue(), true, launcher.getTargetClassLoader()).getDeclaredConstructor().newInstance());
				}
			}
		} catch (Throwable t) {
			return rueckweg.los("Programmiersprache ließ sich nicht laden: " + t.getClass().getSimpleName(), t);
		}
		// Mixins und Access Widener: Minecraft-Klassen im laufenden Spiel umbauen – geht das nicht, ist noch nichts verändert
		try {
			rueckweg.einbau = MixinLive.anwenden(neu, imHauptmenue());
		} catch (MixinLive.Bedenken b) {
			return rueckweg.los("verändert Minecraft-Code beim Start (Mixins) – " + b.getMessage(), b);
		} catch (Throwable t) {
			return rueckweg.los("Mixins ließen sich nicht live einbauen", t);
		}
		try {
			for (ModContainerImpl c : neu) {
				mods.add(c);
				modMap.put(c.getMetadata().getId(), c);
				for (String id : c.getMetadata().getProvides()) modMap.putIfAbsent(id, c);
				LoaderModMetadata meta = c.getInfo();
				for (String key : meta.getEntrypointKeys()) {
					for (EntrypointMetadata e : meta.getEntrypoints(key)) einstiegHinzu(einstiege, c, key, e, adapter);
				}
			}
		} catch (Throwable t) {
			return rueckweg.los("Konnte nicht eingetragen werden: " + t.getMessage(), t);
		}

		// 3. Starten wie beim Spielstart: erst „main“, dann „client“
		Minecraft mc = Minecraft.getInstance();
		Object[] vorher = handler(ClientLifecycleEvents.CLIENT_STARTED);
		laedt = true;
		String fehler = null;
		try {
			if (zeichner) rueckweg.zeichner = new GuiZeichner();
			for (EntrypointContainer<ModInitializer> e : loader.getEntrypointContainers("main", ModInitializer.class)) {
				if (eigene.contains(e.getProvider())) e.getEntrypoint().onInitialize();
			}
			for (EntrypointContainer<ClientModInitializer> e : loader.getEntrypointContainers("client", ClientModInitializer.class)) {
				if (eigene.contains(e.getProvider())) e.getEntrypoint().onInitializeClient();
			}
			// Was sich für „Spiel ist gestartet“ angemeldet hat, verpasst diesen Moment sonst
			for (Object h : neueHandler(ClientLifecycleEvents.CLIENT_STARTED, vorher)) ((ClientLifecycleEvents.ClientStarted) h).onClientStarted(mc);
			if (zeichner) rueckweg.zeichner.eintragen();
		} catch (Throwable t) {
			fehler = rueckweg.los(fehltImSpiel(t) ? PASST_NICHT : "Startfehler: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()), t);
		} finally {
			laedt = false;
			NEUE_TASTEN.clear();
			if (offen != null && fehler == null) offen.close();
			KeyMapping.resetMapping();
		}
		boolean modelle = rueckweg.einbau.modelle();
		if (fehler == null ? assets || register || modelle : register || modelle) mc.reloadResourcePacks();   // neue Blöcke, Items und umgebaute Modelle
		return fehler;
	}

	/**
	 * Nimmt eine Mod wieder aus dem laufenden Spiel, deren Live-Start fehlschlug: Mod-Liste, Einstiegspunkte,
	 * Ereignisse, Tastenkürzel und umgebaute Klassen. Nur schon eingetragene Spielinhalte und geladene Klassen bleiben
	 * bis zum Neustart – Java und Minecraft können sie nicht vergessen, ohne die Mod ruft sie aber niemand auf.
	 */
	private static final class Rueckweg {
		private final List<ModContainerImpl> neu, mods;
		private final Map<String, ModContainerImpl> modMap;
		private final Map<String, Object> adapter, adapterVorher;
		private final EntrypointStorage einstiege;
		private final OffeneRegister offen;
		private final Map<Object, Map<Object, Object>> ereignisse = ereignisse();
		MixinLive.Einbau einbau;
		GuiZeichner zeichner;

		Rueckweg(List<ModContainerImpl> neu, List<ModContainerImpl> mods, Map<String, ModContainerImpl> modMap,
				 Map<String, Object> adapter, EntrypointStorage einstiege, OffeneRegister offen) {
			this.neu = neu;
			this.mods = mods;
			this.modMap = modMap;
			this.adapter = adapter;
			this.adapterVorher = new HashMap<>(adapter);
			this.einstiege = einstiege;
			this.offen = offen;
		}

		/** Nimmt alles zurück und gibt den Grund weiter. */
		String los(String grund, Throwable ursache) {
			de.bambus.client.BambusClient.LOGGER.warn("[Bambus] {} konnte nicht ohne Neustart geladen werden: {}", neu.get(neu.size() - 1).getMetadata().getId(), grund, ursache);
			for (ModContainerImpl c : neu) GESCHEITERT.add(c.getMetadata().getId());
			mods.removeAll(neu);
			modMap.values().removeAll(neu);
			adapter.keySet().retainAll(adapterVorher.keySet());
			schritt("Einstiegspunkte", this::einstiegeZurueck);
			schritt("Ereignisse", this::ereignisseZurueck);
			schritt("Tastenkürzel", LiveLader::tastenZurueck);
			if (zeichner != null) schritt("GUI-Zeichner", zeichner::verwerfen);
			if (einbau != null) schritt("Mixins", einbau::zuruecknehmen);
			if (offen != null) offen.close();
			return grund;
		}

		private interface Schritt {
			void los() throws Exception;
		}

		private static void schritt(String was, Schritt s) {
			try {
				s.los();
			} catch (Throwable t) {
				de.bambus.client.BambusClient.LOGGER.warn("[Bambus] {} der Mod ließen sich nicht zurücknehmen", was, t);
			}
		}

		private void einstiegeZurueck() throws ReflectiveOperationException {
			Map<String, List<Object>> alle = feld(einstiege, "entryMap");
			for (List<Object> l : alle.values()) {
				for (Object e : new ArrayList<>(l)) {
					Method m = e.getClass().getMethod("getModContainer");
					m.setAccessible(true);
					if (neu.contains(m.invoke(e))) l.remove(e);
				}
			}
		}

		/** Alle Fabric-Ereignisse mit ihren Handlern: Ereignis → {Phase → Handler}. Leer, wenn Fabric sie anders ablegt. */
		private static Map<Object, Map<Object, Object>> ereignisse() {
			Map<Object, Map<Object, Object>> stand = new java.util.IdentityHashMap<>();
			try {
				Field alle = Class.forName("net.fabricmc.fabric.impl.base.event.EventFactoryImpl").getDeclaredField("ARRAY_BACKED_EVENTS");
				alle.setAccessible(true);
				for (Object ereignis : (Collection<?>) alle.get(null)) {
					Map<Object, Object> phasen = new java.util.IdentityHashMap<>();
					for (Object phase : LiveLader.<Collection<?>>feld(ereignis, "sortedPhases")) phasen.put(phase, feld(phase, "listeners"));
					stand.put(ereignis, phasen);
				}
			} catch (Throwable anders) {
				stand.clear();
			}
			return stand;
		}

		private void ereignisseZurueck() throws ReflectiveOperationException {
			for (Map.Entry<Object, Map<Object, Object>> e : ereignisse.entrySet()) {
				int anzahl = 0;
				boolean geaendert = false;
				for (Object phase : LiveLader.<Collection<?>>feld(e.getKey(), "sortedPhases")) {
					Object jetzt = feld(phase, "listeners"), vorher = e.getValue().get(phase);
					if (vorher == null) vorher = Array.newInstance(jetzt.getClass().getComponentType(), 0);   // Phase kam erst mit der Mod
					if (jetzt != vorher) {
						Field f = phase.getClass().getDeclaredField("listeners");
						f.setAccessible(true);
						f.set(phase, vorher);
						geaendert = true;
					}
					anzahl += Array.getLength(vorher);
				}
				if (!geaendert) continue;
				Method neuBauen = e.getKey().getClass().getDeclaredMethod("rebuildInvoker", int.class);
				neuBauen.setAccessible(true);
				neuBauen.invoke(e.getKey(), anzahl);
			}
		}
	}

	private static final Pattern SPIELTEIL = Pattern.compile("net[./]minecraft[./]|net[./]fabricmc[./]|com[./]mojang[./]");

	/** Scheiterte der Start, weil eine Klasse, Methode oder ein Feld von Minecraft oder Fabric fehlt? */
	private static boolean fehltImSpiel(Throwable t) {
		for (int i = 0; t != null && i < 10; i++, t = t.getCause()) {
			boolean fehlt = t instanceof NoSuchMethodError || t instanceof NoSuchFieldError || t instanceof NoClassDefFoundError || t instanceof ClassNotFoundException;
			if (fehlt && t.getMessage() != null && SPIELTEIL.matcher(t.getMessage()).find()) return true;
		}
		return false;
	}

	/** Die Programmiersprachen (Language Adapter), die Fabric schon kennt. */
	private static Map<String, Object> sprachen() throws ReflectiveOperationException {
		return feld(FabricLoaderImpl.INSTANCE, "adapterMap");
	}

	@SuppressWarnings("unchecked")
	private static void einstiegHinzu(EntrypointStorage s, ModContainerImpl c, String key, EntrypointMetadata e, Map<String, ?> adapter) throws Exception {
		s.add(c, key, e, (Map<String, LanguageAdapter>) adapter);
	}

	@SuppressWarnings("unchecked")
	private static <T> T feld(Object o, String name) throws ReflectiveOperationException {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return (T) f.get(o);
	}

	// ================================================================ Tastenkürzel

	/** Läuft gerade der Start einer live geladenen Mod? */
	public static boolean laedtGerade() {
		return laedt;
	}

	/**
	 * Fabric nimmt Tastenkürzel nur vor dem Laden der Optionen an. Für live geladene Mods hängt Bambus sie
	 * selbst an die Liste der Optionen – dann stehen sie unter „Steuerung“ und werden mit gespeichert.
	 */
	public static KeyMapping neueTaste(KeyMapping taste) {
		try {
			NEUE_TASTEN.add(taste);
			Field f = tastenListe();
			KeyMapping[] alt = (KeyMapping[]) f.get(Minecraft.getInstance().options);
			if (Arrays.asList(alt).contains(taste)) return taste;
			KeyMapping[] neu = Arrays.copyOf(alt, alt.length + 1);
			neu[alt.length] = taste;
			f.set(Minecraft.getInstance().options, neu);
		} catch (Throwable ignoriert) {
			// die Taste funktioniert trotzdem, steht nur nicht in der Liste
		}
		return taste;
	}

	/** Das Feld der Optionen mit der Liste aller Tasten (nicht das mit den Schnellzugriffstasten). */
	private static Field tastenListe() throws ReflectiveOperationException {
		var optionen = Minecraft.getInstance().options;
		for (Field f : optionen.getClass().getDeclaredFields()) {
			if (f.getType() != KeyMapping[].class || Modifier.isStatic(f.getModifiers())) continue;
			f.setAccessible(true);
			if (Arrays.asList((KeyMapping[]) f.get(optionen)).contains(optionen.keyJump)) return f;
		}
		throw new NoSuchFieldException("keyMappings");
	}

	/** Nimmt die Tastenkürzel der gerade gescheiterten Mod wieder aus der Steuerung und aus Minecrafts Tastentabellen. */
	private static void tastenZurueck() throws ReflectiveOperationException {
		if (NEUE_TASTEN.isEmpty()) return;
		Field f = tastenListe();
		List<KeyMapping> liste = new ArrayList<>(Arrays.asList((KeyMapping[]) f.get(Minecraft.getInstance().options)));
		liste.removeAll(NEUE_TASTEN);
		f.set(Minecraft.getInstance().options, liste.toArray(new KeyMapping[0]));
		for (Field t : KeyMapping.class.getDeclaredFields()) {
			if (!Modifier.isStatic(t.getModifiers()) || !Map.class.isAssignableFrom(t.getType())) continue;
			t.setAccessible(true);
			((Map<?, ?>) t.get(null)).values().removeIf(NEUE_TASTEN::contains);
		}
	}

	// ================================================================ Ereignisse

	/** Die angemeldeten Handler eines Fabric-Ereignisses (leer, wenn sich das nicht lesen lässt). */
	private static Object[] handler(Object ereignis) {
		try {
			Field f = ereignis.getClass().getDeclaredField("handlers");
			f.setAccessible(true);
			Object a = f.get(ereignis);
			Object[] l = new Object[Array.getLength(a)];
			for (int i = 0; i < l.length; i++) l[i] = Array.get(a, i);
			return l;
		} catch (Throwable ignoriert) {
			// dann eben ohne
		}
		return new Object[0];
	}

	private static List<Object> neueHandler(Object ereignis, Object[] vorher) {
		List<Object> l = new ArrayList<>(Arrays.asList(handler(ereignis)));
		l.removeAll(Arrays.asList(vorher));
		return l;
	}
}
