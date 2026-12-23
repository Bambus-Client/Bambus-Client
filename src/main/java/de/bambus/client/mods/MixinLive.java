package de.bambus.client.mods;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.management.HotSpotDiagnosticMXBean;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.metadata.ModDependency;
import net.fabricmc.loader.api.SemanticVersion;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.impl.lib.classtweaker.api.ClassTweaker;
import net.fabricmc.loader.impl.lib.classtweaker.api.ClassTweakerReader;
import net.fabricmc.loader.impl.FabricLoaderImpl;
import net.fabricmc.loader.impl.ModContainerImpl;
import net.fabricmc.loader.impl.launch.FabricLauncher;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.main.Main;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.object.skull.SkullModelBase;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.scores.Scoreboard;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;
import org.spongepowered.asm.mixin.FabricUtil;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.Config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/**
 * Mixin-Mods ohne Neustart.
 *
 * <p>Eine Mixin-Mod baut Minecraft-Klassen beim Laden um. Läuft das Spiel schon, sind diese Klassen längst
 * geladen – Java erlaubt normalerweise nicht, ihnen nachträglich Felder oder Methoden hinzuzufügen. Die
 * JetBrains Runtime kann das (Schalter {@code -XX:+AllowEnhancedClassRedefinition}); der Bambus Launcher startet
 * Minecraft deshalb damit. Bambus meldet dann die Mixin-Konfigurationen der neuen Mod nachträglich bei Mixin an,
 * baut jede schon geladene Zielklasse genauso neu zusammen wie beim Start (alle alten Mixins plus die neuen)
 * und tauscht sie im laufenden Spiel aus. Klassen, die erst später geladen werden, bekommen die Mixins ganz normal.</p>
 *
 * <p>Erst wird alles gebaut und geprüft, dann ausgetauscht: Schlägt vorher etwas fehl, wird die Anmeldung
 * zurückgenommen und die Mod kommt wie bisher nach einem Neustart.</p>
 */
public final class MixinLive {

	private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
	private static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";
	private static Instrumentation instrumentation;

	/** Startwerte, die eine ausgetauschte Klasse nachholt – bei jedem weiteren Austausch müssen sie wieder mit hinein. */
	private static final Map<String, List<Startwerte>> STARTWERTE = new HashMap<>();

	private MixinLive() {}

	/** Schalter, mit denen Minecraft auf der Bambus-Java startet (dieselben wie im Launcher). */
	static final List<String> SCHALTER = List.of("-XX:+AllowEnhancedClassRedefinition", "-Djdk.attach.allowAttachSelf=true",
			"-XX:+EnableDynamicAgentLoading", "-XX:MarkSweepDeadRatio=0");

	/** Kann dieses Spiel überhaupt Mixins nachladen? null = ja, sonst warum nicht. */
	public static String grundGegen() {
		if (!erweiterbar()) {
			return bambusJava() != null ? "Minecraft läuft noch ohne die neue Bambus-Java – nach einem Neustart klappt es"
					: "Minecraft läuft ohne die Bambus-Java – starte es einmal über SPIELEN im Bambus Launcher";
		}
		if (!"intermediary".equals(net.fabricmc.loader.api.FabricLoader.getInstance().getMappingResolver().getCurrentRuntimeNamespace())) {
			return "geht nur im normalen Spiel, nicht in der Entwicklungsumgebung";
		}
		return null;
	}

	/**
	 * Läuft Java mit erweitertem Klassen-Austausch (JetBrains Runtime)? Dazu gehört, dass Java beim Aufräumen keine toten
	 * Objekte liegen lässt (MarkSweepDeadRatio): Der Austausch geht den ganzen Speicher durch, und Java stürzt ab, wenn er
	 * dort auf ein totes Objekt trifft, dessen Klasse mit der letzten Welt schon entladen wurde.
	 */
	static boolean erweiterbar() {
		try {
			HotSpotDiagnosticMXBean vm = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
			return "true".equals(vm.getVMOption("AllowEnhancedClassRedefinition").getValue())
					&& "0".equals(vm.getVMOption("MarkSweepDeadRatio").getValue());
		} catch (Throwable t) {
			return false;   // Option gibt es in diesem Java nicht
		}
	}

	/**
	 * Die Bambus-Java, die der Launcher geladen hat – falls dieses Spiel noch ohne sie läuft (z. B. aus einem alten
	 * Profil gestartet). Der Schnell-Neustart wechselt dann auf sie. Sonst null.
	 */
	static Path bambusJava() {
		if (erweiterbar()) return null;
		Path spiel = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir();
		String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
		String programm = os.contains("win") ? "bin/javaw.exe" : os.contains("mac") ? "Contents/Home/bin/java" : "bin/java";
		for (Path wurzel : new Path[]{spiel, spiel.resolveSibling("bambus-client")}) {
			Path runtime = wurzel.resolve("runtime");
			if (!Files.isDirectory(runtime)) continue;
			try (var ordner = Files.newDirectoryStream(runtime, "bambus-java-*")) {
				for (Path o : ordner) {
					Path java = o.resolve(programm);
					if (Files.isRegularFile(o.resolve(".bambus-fertig")) && Files.isRegularFile(java)) return java;
				}
			} catch (IOException ignoriert) {
				// dann eben nicht
			}
		}
		return null;
	}

	// ================================================================ Instrumentation

	/** Hängt den kleinen Bambus-Agenten an das eigene Spiel an (einmalig) und gibt seine Instrumentation zurück. */
	static synchronized Instrumentation instrumentation() throws Exception {
		if (instrumentation != null) return instrumentation;
		Path jar = Files.createTempFile("bambus-agent", ".jar");
		jar.toFile().deleteOnExit();
		Manifest m = new Manifest();
		m.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
		m.getMainAttributes().putValue("Agent-Class", "de.bambus.agent.BambusAgent");
		m.getMainAttributes().putValue("Can-Redefine-Classes", "true");
		m.getMainAttributes().putValue("Can-Retransform-Classes", "true");
		try (OutputStream o = Files.newOutputStream(jar); JarOutputStream j = new JarOutputStream(o, m);
				InputStream klasse = MixinLive.class.getClassLoader().getResourceAsStream("de/bambus/agent/BambusAgent.class")) {
			if (klasse == null) throw new IOException("Agent fehlt in der Bambus-Mod");
			j.putNextEntry(new JarEntry("de/bambus/agent/BambusAgent.class"));
			klasse.transferTo(j);
			j.closeEntry();
		}
		com.sun.tools.attach.VirtualMachine vm = com.sun.tools.attach.VirtualMachine.attach(String.valueOf(ProcessHandle.current().pid()));
		try {
			vm.loadAgent(jar.toAbsolutePath().toString());
		} finally {
			vm.detach();
		}
		// Der Agent liegt im System-Klassenlader – nicht in dem der Mods
		Class<?> agent = ClassLoader.getSystemClassLoader().loadClass("de.bambus.agent.BambusAgent");
		instrumentation = (Instrumentation) agent.getField("instrumentation").get(null);
		if (instrumentation == null || !instrumentation.isRedefineClassesSupported()) throw new IllegalStateException("Klassen-Austausch nicht verfügbar");
		return instrumentation;
	}

	// ================================================================ Anwenden

	/**
	 * Meldet die Mixins der neuen Mods an und tauscht schon geladene Zielklassen aus. Muss laufen, nachdem die
	 * Mods im Klassenpfad stehen und bevor ihre Einstiegspunkte starten. Wirft bei jedem Problem eine Ausnahme –
	 * dann ist nichts ausgetauscht und die Anmeldung zurückgenommen.
	 *
	 * @param hauptmenue läuft gerade keine Welt? Nur dann dürfen Mixins Figuren und Modelle umbauen ({@link #MODELLE})
	 * @return was eingebaut wurde – zum Zurücknehmen, falls die Mod danach beim Starten scheitert
	 */
	static Einbau anwenden(List<ModContainerImpl> mods, boolean hauptmenue) throws Exception {
		Map<String, ModContainerImpl> configs = new LinkedHashMap<>();
		List<byte[]> tweaker = new ArrayList<>();
		for (ModContainerImpl c : mods) {
			for (String name : c.getMetadata().getMixinConfigs(EnvType.CLIENT)) configs.put(name, c);
			String datei = c.getInfo().getClassTweaker();
			if (datei == null) continue;
			Path pfad = c.findPath(datei).orElseThrow(() -> new IOException("Access Widener " + datei + " fehlt in " + c.getMetadata().getId()));
			tweaker.add(Files.readAllBytes(pfad));
		}
		if (configs.isEmpty() && tweaker.isEmpty()) return new Einbau(false, List.of(), Set.of(), Map.of());
		FabricLauncher launcher = FabricLauncherBase.getLauncher();

		// 1. Vorbereiten, ohne etwas zu verändern
		Set<String> ziele = new LinkedHashSet<>();
		for (byte[] t : tweaker) ziele.addAll(tweakerZiele(t));   // wirft, wenn er nicht zu diesem Spiel passt
		Instrumentation inst = instrumentation();

		// 2. Access Widener eintragen. Er lockert nur Zugriffe (privat → öffentlich, final → änderbar) und gilt
		//    ab jetzt für jede Klasse, die gebaut wird – auch für die schon geladenen, die gleich ausgetauscht werden.
		for (byte[] t : tweaker) ClassTweakerReader.create(FabricLoaderImpl.INSTANCE.getClassTweaker()).read(t, laufzeitNamen());

		// 3. Bei Mixin anmelden – wie Fabric beim Start, samt Mod-ID und Kompatibilitätsstufe
		Set<Config> vorher = new HashSet<>(Mixins.getConfigs());
		for (String name : configs.keySet()) Mixins.addConfiguration(name);
		List<Config> neu = new ArrayList<>();
		for (Config c : Mixins.getConfigs()) {
			if (vorher.contains(c) || !configs.containsKey(c.getName())) continue;
			neu.add(c);
			ModContainerImpl mod = configs.get(c.getName());
			c.getConfig().decorate(FabricUtil.KEY_MOD_ID, mod.getMetadata().getId());
			c.getConfig().decorate(FabricUtil.KEY_COMPATIBILITY, kompatibilitaet(mod));
		}

		Object prozessor = feld(MixinEnvironment.getCurrentEnvironment().getActiveTransformer(), "processor");
		boolean modelle = false;
		Map<String, List<Startwerte>> startwerte = new LinkedHashMap<>();
		try {
			// Mixin nimmt jeden Config-Namen nur einmal an und übergeht ihn sonst still – dann fehlten die Umbauten
			if (neu.size() != configs.size()) throw new Bedenken("eine Mixin-Datei mit diesem Namen ist schon angemeldet");

			// 4. Auswählen lassen. Mixin verweigert Ziele, die schon geladen sind – genau die tauschen wir ja aus.
			if (!neu.isEmpty()) alsWaereNichtsGeladen(() -> {
				Method select = prozessor.getClass().getDeclaredMethod("select", MixinEnvironment.class);
				select.setAccessible(true);
				synchronized (prozessor) {
					select.invoke(prozessor, MixinEnvironment.getCurrentEnvironment());
				}
				return null;
			});

			// 5. Welche Mixins gelten jetzt wirklich? Ein Mixin-Plugin kann welche abschalten oder erst hier dazugeben.
			//    Geht der Umbau bei den schon geladenen Klassen gefahrlos?
			Lebende[] gezaehlt = new Lebende[1];
			Supplier<Lebende> lebende = () -> gezaehlt[0] == null ? gezaehlt[0] = Lebende.jetzt() : gezaehlt[0];   // nur zählen, wenn es darauf ankommt
			for (Config c : neu) {
				for (Path jar : configs.get(c.getName()).getCodeSourcePaths()) {
					ModKlassen klassen = new ModKlassen(jar);
					List<MixinKlasse> mixins = geltende(c, klassen);
					for (MixinKlasse mixin : mixins) {
						ziele.addAll(mixin.ziele());
						Startwerte s = startwerte(mixin.klasse(), klassen);
						if (!s.leer()) for (String z : mixin.ziele()) if (launcher.isClassLoaded(z)) startwerte.computeIfAbsent(z, x -> new ArrayList<>()).add(s);
					}
					String grund = bedenken(jar, klassen, mixins, hauptmenue, lebende);
					if (MODELLE.equals(grund) && hauptmenue) modelle = true;
					else if (grund != null) throw new Bedenken(grund);
				}
			}
			Set<String> geladen = new LinkedHashSet<>();   // was ab hier noch lädt, bringt die Mixins schon mit
			for (String z : ziele) if (launcher.isClassLoaded(z)) geladen.add(z);

			// 6. Alle Zielklassen neu bauen (auch die noch nicht geladenen – so fällt ein Fehler jetzt auf und nicht später)
			ClassLoader knot = MixinLive.class.getClassLoader();
			for (Map.Entry<String, List<Startwerte>> e : startwerte.entrySet()) {
				Class<?> ziel = Class.forName(e.getKey(), true, knot);   // erst fertig starten lassen, dann kommen die neuen Felder dazu
				for (Startwerte s : e.getValue()) {
					if (s.doppelt(ziel)) throw new Bedenken("ein neues Feld gibt es dort schon");
					STARTWERTE.computeIfAbsent(e.getKey(), x -> new ArrayList<>()).add(s);
				}
			}
			Bauer bauer = Bauer.von(knot);
			List<ClassDefinition> tausch = new ArrayList<>();
			for (String z : ziele) {
				byte[] bytes = bauer.bytes(z);
				if (bytes == null) continue;   // Ziel aus einer anderen Mod, die es hier nicht gibt – Mixin überspringt es auch
				if (geladen.contains(z)) tausch.add(new ClassDefinition(Class.forName(z, false, knot), bytes));
			}

			// 7. Austauschen – alles auf einmal, samt denen, die eine jetzt überschreibbare Methode aufrufen
			for (String z : new Aufrufer(knot, inst.getAllLoadedClasses()).von(tausch)) {
				byte[] bytes = bauer.bytes(z);
				if (bytes != null) tausch.add(new ClassDefinition(Class.forName(z, false, knot), bytes));
			}
			if (!tausch.isEmpty()) inst.redefineClasses(tausch.toArray(new ClassDefinition[0]));
		} catch (Throwable t) {
			abmelden(neu);
			vergessen(startwerte);
			throw t instanceof Exception ex ? ex : new Exception(t);
		}
		Einbau einbau = new Einbau(modelle, neu, ziele, startwerte);

		// 8. Feste Startwerte gleich setzen; die der Objekte kommen beim ersten Zugriff
		try {
			for (Map.Entry<String, List<Startwerte>> e : startwerte.entrySet()) {
				for (Startwerte s : e.getValue()) s.festSetzen(Class.forName(e.getKey(), false, MixinLive.class.getClassLoader()));
			}
		} catch (Throwable t) {
			einbau.zuruecknehmen();
			throw t instanceof Exception ex ? ex : new Exception(t);
		}
		return einbau;
	}

	private static void vergessen(Map<String, List<Startwerte>> startwerte) {
		startwerte.forEach((ziel, liste) -> STARTWERTE.getOrDefault(ziel, new ArrayList<>()).removeAll(liste));
	}

	private static Startwerte startwerte(ClassNode mixin, ModKlassen klassen) throws IOException {
		return Startwerte.von(mixin, klassen.alle().values(), f -> annotiert(f.visibleAnnotations, f.invisibleAnnotations, SHADOW));
	}

	/** Die Configs wirken nicht mehr auf Klassen, die ab jetzt gebaut werden. */
	private static void abmelden(List<Config> configs) throws ReflectiveOperationException {
		Object prozessor = feld(MixinEnvironment.getCurrentEnvironment().getActiveTransformer(), "processor");
		Mixins.getConfigs().removeAll(configs);   // noch nicht ausgewählt
		for (String liste : new String[]{"configs", "pendingConfigs"}) {
			List<?> l = feld(prozessor, liste);
			for (Config c : configs) l.remove(c.getConfig());
		}
	}

	/**
	 * Eingebaute Mixins einer Mod.
	 *
	 * @param modelle müssen danach die Ressourcen neu geladen werden (Modelle frisch bauen)?
	 * @param startwerte was in welcher Klasse nachgeholt wird
	 */
	record Einbau(boolean modelle, List<Config> configs, Set<String> ziele, Map<String, List<Startwerte>> startwerte) {

		/** Baut die Zielklassen wieder ohne diese Mixins auf. */
		void zuruecknehmen() throws Exception {
			if (configs.isEmpty()) return;
			abmelden(configs);
			vergessen(startwerte);
			ClassLoader knot = MixinLive.class.getClassLoader();
			Bauer bauer = Bauer.von(knot);
			List<ClassDefinition> tausch = new ArrayList<>();
			for (String z : ziele) {
				if (!FabricLauncherBase.getLauncher().isClassLoaded(z)) continue;
				byte[] bytes = bauer.bytes(z);
				if (bytes != null) tausch.add(new ClassDefinition(Class.forName(z, false, knot), bytes));
			}
			if (!tausch.isEmpty()) instrumentation().redefineClasses(tausch.toArray(new ClassDefinition[0]));
		}
	}

	/**
	 * Ergebnis von {@link #bedenken(Path, Collection)}: geht im laufenden Spiel, aber erst im Hauptmenü – Bambus
	 * lädt danach die Ressourcen neu und Minecraft baut Figuren, Modelle und Renderer frisch auf (siehe {@link #NEU_GEBAUT}).
	 */
	static final String MODELLE = "baut Figuren und Modelle um";

	/** Wie {@link #MODELLE}, nur gibt es diese Teile im Hauptmenü gar nicht – neu geladen werden muss nichts. */
	static final String WELT = "baut Welt, Server oder Verbindung um";

	/**
	 * Wie {@link #WELT}: Das Mixin gibt schon laufenden Objekten neue Felder. Java muss sie dafür vergrößern und braucht
	 * dazu eine volle Speicherbereinigung. Die fällt aus, solange ein anderer Thread nativ auf ein Array zugreift – in
	 * einer Welt packen ständig welche Chunks. Die Objekte blieben dann zu klein und Java stürzte später ab.
	 */
	static final String FELDER = "ergänzt Teile, die schon laufen";

	/** Was nur das Hauptmenü braucht und keinen Neustart. */
	static final Set<String> IM_MENUE = Set.of(MODELLE, WELT, FELDER);

	/** Grund für den Neustart: Es gibt schon Objekte dieser Klassen. In einer Welt kann das im Hauptmenü anders aussehen. */
	static final String LAEUFT_SCHON = "baut Teile um, die schon laufen";

	/** Grund für den Neustart, an dem auch das Hauptmenü nichts ändert: Der Start der Klasse ist vorbei. */
	private static final String START_VORBEI = "greift in den Start von Minecraft ein";

	/** Die Prüfung vorab: {@link #bedenken(Path, ModKlassen, List, boolean, Supplier)} für alle Mixins, die in den Configs stehen. */
	static String bedenken(Path jar, Collection<String> configs) throws IOException {
		List<MixinKlasse> mixins = new ArrayList<>();
		for (String config : configs) mixins.addAll(mixinKlassen(jar, config));
		return bedenken(jar, new ModKlassen(jar), mixins, LiveLader.imHauptmenue(), Lebende::kuerzlich);
	}

	/**
	 * Was dagegen spricht, diese Mixins im laufenden Spiel einzubauen: null = nichts, {@link #MODELLE},
	 * {@link #WELT} oder {@link #FELDER} = geht im Hauptmenü, sonst ein Grund für den Neustart. Zählt nur für Mixins, deren Zielklasse schon
	 * geladen ist – alle anderen wirken ganz normal, sobald ihr Ziel lädt.
	 */
	private static String bedenken(Path jar, ModKlassen klassen, List<MixinKlasse> mixins, boolean hauptmenue, Supplier<Lebende> lebende) throws IOException {
		FabricLauncher launcher = FabricLauncherBase.getLauncher();
		LeereFelder felder = new LeereFelder(klassen);
		String ergebnis = null;
		for (MixinKlasse mixin : mixins) {
			List<Class<?>> ziele = new ArrayList<>();
			for (String z : mixin.ziele()) if (launcher.isClassLoaded(z)) ziele.add(geladene(z));
			if (ziele.isEmpty()) continue;
			if (ziele.contains(Main.class)) return START_VORBEI;   // läuft genau einmal, ganz am Anfang
			if (!hauptmenue && neueFelder(mixin.klasse())) ergebnis = staerker(ergebnis, FELDER);
			boolean modelle = teile(ziele, NEU_GEBAUT);
			boolean einmalig = ziele.equals(List.of(Minecraft.class));
			Startwerte start = startwerte(mixin.klasse(), klassen);
			String grund = bedenken(mixin.klasse(), modelle, einmalig, felder, start);
			if (grund == null) continue;
			if (MODELLE.equals(grund)) {
				ergebnis = staerker(ergebnis, MODELLE);
				continue;
			}
			// Stört nur, dass es schon Objekte gibt? Dann nachsehen, ob es wirklich welche gibt.
			boolean nurObjekte = MODELLE.equals(bedenken(mixin.klasse(), true, einmalig, felder, start));
			if (nurObjekte && lebende.get().keine(ziele)) continue;
			String art = !nurObjekte ? START_VORBEI : !hauptmenue && teile(ziele, NUR_IN_DER_WELT) ? WELT : LAEUFT_SCHON;
			if (!WELT.equals(art)) {
				de.bambus.client.BambusClient.LOGGER.info("[Bambus] {} lädt nicht ohne Neustart: {} {}", jar.getFileName(), mixin.klasse().name, grund);
			}
			if (START_VORBEI.equals(art)) return art;
			ergebnis = staerker(ergebnis, art);
		}
		return ergebnis;
	}

	private static boolean neueFelder(ClassNode mixin) {
		return mixin.fields.stream().anyMatch(f -> (f.access & Opcodes.ACC_STATIC) == 0 && !annotiert(f.visibleAnnotations, f.invisibleAnnotations, SHADOW));
	}

	/** Von zwei Ergebnissen das, das mehr verlangt. */
	private static String staerker(String a, String b) {
		List<String> rang = List.of(FELDER, WELT, MODELLE, LAEUFT_SCHON);
		return a == null || rang.indexOf(b) > rang.indexOf(a) ? b : a;
	}

	/**
	 * Ein ausgetauschtes Objekt behält seine Felder, und Konstruktoren und Einrichtung laufen nicht noch einmal.
	 * Neue Felder bleiben in schon bestehenden Objekten leer (0, false, null). Das geht gut, wenn die Mod jedes
	 * Lesen auf „leer“ prüft – dann baut sie ihre Daten beim ersten Gebrauch selbst auf ({@link LeereFelder}).
	 * Startwerte, die das Mixin selbst mitbringt, holt Bambus nach ({@link Startwerte}). Liest die Mod ein anderes
	 * Feld, ohne zu prüfen (FerriteCore stürzt so beim nächsten Block ab), oder braucht sie ihren
	 * Konstruktor, geht es nur bei Teilen, die nach dem Hauptmenü ohnehin frisch entstehen ({@link #MODELLE}) oder
	 * von denen es gerade kein einziges Objekt gibt ({@link Lebende}); sonst bleibt es beim Neustart.
	 * Ausnahme: Einhänger im Konstruktor von Minecraft selbst – das Objekt gibt es einmal und es ist fertig gebaut,
	 * der Einhänger läuft live also nie (die Mod verpasst nur ihre Start-Schritte,
	 * z. B. Hinweise oder das Umstellen alter Einstellungen); neue Objekte entstehen dabei nicht.
	 */
	private static String bedenken(ClassNode mixin, boolean modelle, boolean einmalig, LeereFelder felder, Startwerte start) throws IOException {
		String ergebnis = null;
		for (FieldNode f : mixin.fields) {
			if (annotiert(f.visibleAnnotations, f.invisibleAnnotations, SHADOW)) continue;
			if ((f.access & Opcodes.ACC_STATIC) != 0 && f.value != null) continue;   // feste Konstante – steht schon im Code
			if (start.setzt(f) || felder.nullSicher(mixin, f)) continue;
			if (!modelle) return "fügt bestehenden Objekten das neue Feld " + f.name + " hinzu";
			ergebnis = MODELLE;
		}
		for (MethodNode m : mixin.methods) {
			if (m.name.equals("<clinit>") && !start.festGeht()) return "legt beim Start feste Werte an";
			boolean konstruktor = m.name.equals("<init>") && !nurOberKonstruktor(m) && !start.objektGeht();
			for (AnnotationNode a : annotationen(m.visibleAnnotations, m.invisibleAnnotations)) {
				for (Object wert : werte(a, "method")) {
					if (!(wert instanceof String s)) continue;
					if (s.contains("<clinit>")) return "klinkt sich in den Klassenstart ein";
					konstruktor |= s.contains("<init>");
				}
			}
			if (!konstruktor || einmalig) continue;   // Minecraft gibt es nur einmal und es ist längst gebaut: der Einhänger läuft nie, die Mod verpasst nur ihren Start-Hinweis
			if (!modelle) return "klinkt sich in Konstruktoren ein";
			ergebnis = MODELLE;
		}
		return ergebnis;
	}

	/**
	 * Teile, die im Hauptmenü niemand mehr benutzt und die danach frisch entstehen: alle Renderer samt Ebenen und
	 * Modellen (das Neuladen der Ressourcen legt sie neu an, jedes Modellteil wird frisch gebacken), die
	 * Zeichen-Zustände (bei jedem Bild neu) sowie Kreaturen und Block-Objekte (gehören zur alten Welt; die nächste
	 * Welt baut alle neu).
	 */
	private static final List<Class<?>> NEU_GEBAUT = List.of(EntityRenderer.class, BlockEntityRenderer.class, RenderLayer.class,
			Model.class, ModelPart.class, SpecialModelRenderer.class, EntityRenderState.class, BlockEntityRenderState.class,
			SkullModelBase.State.class, Entity.class, BlockEntity.class);

	/** Teile, die es nur in einer Welt oder auf einem Server gibt – im Hauptmenü ist kein einziges davon übrig. */
	private static final List<Class<?>> NUR_IN_DER_WELT = List.of(Level.class, ChunkAccess.class, LevelChunkSection.class,
			PalettedContainer.class, MinecraftServer.class, Connection.class, PacketListener.class, AbstractContainerMenu.class,
			Scoreboard.class, LevelLightEngine.class, Particle.class);

	private static boolean teile(List<Class<?>> klassen, List<Class<?>> arten) {
		return klassen.stream().allMatch(k -> arten.stream().anyMatch(art -> art.isAssignableFrom(k)));
	}

	private static Class<?> geladene(String klasse) {
		try {
			return Class.forName(klasse, false, MixinLive.class.getClassLoader());
		} catch (ClassNotFoundException e) {
			throw new IllegalStateException(e);   // ist schon geladen
		}
	}

	/** Tut der Konstruktor nichts außer den der Oberklasse aufzurufen? (Feld-Startwerte stünden dahinter) */
	private static boolean nurOberKonstruktor(MethodNode m) {
		boolean aufgerufen = false, fertig = false;
		for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
			int op = i.getOpcode();
			if (op < 0) continue;   // Marken, Zeilennummern, Frames
			if (fertig) return false;
			if (aufgerufen) {
				if (op != Opcodes.RETURN) return false;
				fertig = true;
			} else if (op == Opcodes.INVOKESPECIAL && ((MethodInsnNode) i).name.equals("<init>")) {
				aufgerufen = true;
			} else if (!(i instanceof VarInsnNode && op >= Opcodes.ILOAD && op <= Opcodes.ALOAD) && op != Opcodes.ACONST_NULL) {
				return false;   // Argumente für den Oberklassen-Aufruf laden ist in Ordnung, alles andere nicht
			}
		}
		return fertig;
	}

	// ================================================================ Leere Felder

	/**
	 * Prüft, ob eine Mod mit leeren neuen Feldern (null) zurechtkommt. Dafür wird jeder gelesene Wert durch den
	 * Code verfolgt (Datenfluss-Analyse von ASM) bis zu jeder Stelle, die ihn benutzt. Sicher sind:
	 * <ul>
	 *   <li>prüfen und vergleichen ({@code == null}, {@code instanceof}, {@code ==}, {@code Objects.equals}, {@code x.equals(wert)}),</li>
	 *   <li>jeder Gebrauch innerhalb einer Prüfung derselben Stelle ({@code if (x.getMesh() != null) x.getMesh().zeichne()}),</li>
	 *   <li>in eine Variable legen, zurückgeben (nur aus Methoden, die allein die Mod aufruft) oder an eine Methode
	 *       der Mod geben – dann gilt dasselbe für die Variable, für jeden Aufruf in der Mod bzw. für den Parameter,</li>
	 *   <li>in ein Feld der Mod legen, das selbst sicher ist.</li>
	 * </ul>
	 * Alles andere – vor allem direkt etwas damit tun, ohne zu prüfen – gilt als unsicher.
	 */
	private static final class LeereFelder {
		private final ModKlassen mod;
		private final Map<String, Boolean> sicher = new HashMap<>();
		private final Map<MethodNode, Frame<SourceValue>[]> frames = new HashMap<>();

		LeereFelder(ModKlassen mod) {
			this.mod = mod;
		}

		/** Wird dieses neue Feld überall geprüft, bevor die Mod es benutzt? */
		boolean nullSicher(ClassNode besitzer, FieldNode f) throws IOException {
			if (f.desc.length() == 1) return true;   // Zahl oder Wahrheitswert: leer heißt 0/false, nie ein Absturz
			return einmal("F " + besitzer.name + "." + f.name, () -> {
				int lesen = (f.access & Opcodes.ACC_STATIC) != 0 ? Opcodes.GETSTATIC : Opcodes.GETFIELD;
				for (ClassNode k : klassen().values()) {
					for (MethodNode m : k.methods) {
						for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
							if (i instanceof FieldInsnNode fi && fi.getOpcode() == lesen && fi.owner.equals(besitzer.name)
									&& fi.name.equals(f.name) && !sicher(k, m, i, 0)) return false;
						}
					}
				}
				return true;
			});
		}

		private interface Pruefung {
			boolean los() throws IOException;
		}

		/** Jede Frage nur einmal; ein Kreis (Feld → Methode → dasselbe Feld) zählt nicht dagegen. */
		private boolean einmal(String frage, Pruefung p) throws IOException {
			Boolean bekannt = sicher.get(frage);
			if (bekannt != null) return bekannt;
			sicher.put(frage, true);
			boolean ergebnis = p.los();
			sicher.put(frage, ergebnis);
			return ergebnis;
		}

		/** Ist der Wert, den diese Anweisung ablegt, bei jedem Gebrauch sicher? */
		private boolean sicher(ClassNode k, MethodNode m, AbstractInsnNode wert, int tiefe) throws IOException {
			if (tiefe > 8) return false;
			if (bewacht(m, wert)) return true;
			Frame<SourceValue>[] f = frames(k, m);
			if (f == null) return false;
			InsnList code = m.instructions;
			for (int x = 0; x < code.size(); x++) {
				AbstractInsnNode c = code.get(x);
				if (f[x] == null || c.getOpcode() < 0) continue;
				int nimmt = nimmt(c);
				for (int d = 0; d < Math.min(nimmt, f[x].getStackSize()); d++) {
					if (f[x].getStack(f[x].getStackSize() - 1 - d).insns.contains(wert) && !gebrauch(k, m, c, d, f, tiefe)) return false;
				}
			}
			return true;
		}

		/** Ist dieser eine Gebrauch des Werts sicher? (d = Platz auf dem Stapel von oben, 0 = zuletzt abgelegt) */
		private boolean gebrauch(ClassNode k, MethodNode m, AbstractInsnNode c, int d, Frame<SourceValue>[] f, int tiefe) throws IOException {
			int op = c.getOpcode();
			switch (op) {
				case Opcodes.IFNULL, Opcodes.IFNONNULL, Opcodes.INSTANCEOF, Opcodes.IF_ACMPEQ, Opcodes.IF_ACMPNE, Opcodes.POP:
					return true;
				case Opcodes.CHECKCAST, Opcodes.DUP:
					return sicher(k, m, c, tiefe + 1);
				case Opcodes.ASTORE: {   // in eine Variable: jedes spätere Laden von dort verfolgen
					int v = ((VarInsnNode) c).var;
					for (int x = 0; x < m.instructions.size(); x++) {
						AbstractInsnNode l = m.instructions.get(x);
						if (l instanceof VarInsnNode vi && vi.getOpcode() == Opcodes.ALOAD && vi.var == v && f[x] != null
								&& f[x].getLocal(v).insns.contains(c) && !sicher(k, m, l, tiefe + 1)) return false;
					}
					return true;
				}
				case Opcodes.ARETURN:   // zurückgegeben: jeder Aufruf dieser Methode in der Mod muss sicher sein
					if (!nurVonDerMod(m)) return false;
					return einmal("R " + m.name + m.desc, () -> {
						for (ClassNode a : klassen().values()) {
							for (MethodNode am : a.methods) {
								for (AbstractInsnNode i = am.instructions.getFirst(); i != null; i = i.getNext()) {
									if (i instanceof MethodInsnNode mi && mi.name.equals(m.name) && mi.desc.equals(m.desc) && !sicher(a, am, i, 0)) return false;
								}
							}
						}
						return true;
					});
				case Opcodes.PUTFIELD, Opcodes.PUTSTATIC: {   // in ein Feld der Mod, das selbst sicher sein muss
					FieldInsnNode put = (FieldInsnNode) c;
					ClassNode ziel = d == 0 ? klassen().get(put.owner) : null;
					FieldNode feld = ziel == null ? null : feld(ziel, put.name);
					return feld != null && nullSicher(ziel, feld);
				}
				default:
					return c instanceof MethodInsnNode mi && argument(mi, d, tiefe);
			}
		}

		/**
		 * Kann diese Methode nur von der Mod selbst aufgerufen werden? Sonst sieht die Prüfung nicht alle Aufrufer –
		 * etwa wenn Minecraft sie aufruft (überschreibt eine Minecraft-Methode, {@code @Overwrite}, {@code @Redirect} …).
		 * Sicher: ohne Mixin-Annotation und privat, statisch oder von einem Interface der Mod verlangt.
		 */
		private boolean nurVonDerMod(MethodNode m) throws IOException {
			if (!annotationen(m.visibleAnnotations, m.invisibleAnnotations).isEmpty()) return false;
			if ((m.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) != 0) return true;
			for (ClassNode k : klassen().values()) {
				if ((k.access & Opcodes.ACC_INTERFACE) == 0) continue;
				for (MethodNode im : k.methods) if (im.name.equals(m.name) && im.desc.equals(m.desc)) return true;
			}
			return false;
		}

		/** Der Wert geht als Argument an eine Methode – Vergleich, oder eine Methode der Mod, die ihn sicher benutzt. */
		private boolean argument(MethodInsnNode aufruf, int d, int tiefe) throws IOException {
			if (aufruf.owner.equals("java/util/Objects")) return Set.of("equals", "isNull", "nonNull", "hash", "hashCode", "toString").contains(aufruf.name);
			Type[] parameter = Type.getArgumentTypes(aufruf.desc);
			if (aufruf.name.equals("equals") && aufruf.desc.equals("(Ljava/lang/Object;)Z")) return d == 0;   // anderer.equals(wert)
			int index = parameter.length - 1 - d;
			if (index < 0) return false;   // der Wert ist das Objekt, auf dem aufgerufen wird
			boolean gefunden = false;
			for (ClassNode k : klassen().values()) {
				for (MethodNode m : k.methods) {
					if (!m.name.equals(aufruf.name) || !m.desc.equals(aufruf.desc) || (m.access & Opcodes.ACC_ABSTRACT) != 0) continue;
					gefunden = true;
					int platz = (m.access & Opcodes.ACC_STATIC) != 0 ? 0 : 1;
					for (int p = 0; p < index; p++) platz += parameter[p].getSize();
					for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
						if (!(i instanceof VarInsnNode vi) || vi.var != platz) continue;
						if (vi.getOpcode() == Opcodes.ASTORE) return false;   // Parameter überschrieben – zu verworren
						if (vi.getOpcode() == Opcodes.ALOAD && !sicher(k, m, i, tiefe + 1)) return false;
					}
				}
			}
			return gefunden;   // Methode außerhalb der Mod: was sie mit „leer“ macht, ist unbekannt
		}

		/** Wie viele Werte nimmt diese Anweisung vom Stapel? (unbekannt = alle – dann zählt jeder Wert als benutzt) */
		private static int nimmt(AbstractInsnNode c) {
			int op = c.getOpcode();
			if (c instanceof MethodInsnNode mi) return Type.getArgumentTypes(mi.desc).length + (op == Opcodes.INVOKESTATIC ? 0 : 1);
			if (c instanceof InvokeDynamicInsnNode id) return Type.getArgumentTypes(id.desc).length;
			if (op <= Opcodes.ALOAD || op == Opcodes.GETSTATIC || op == Opcodes.NEW || op == Opcodes.GOTO || op == Opcodes.IINC) return 0;
			if (op == Opcodes.PUTFIELD || (op >= Opcodes.IF_ICMPEQ && op <= Opcodes.IF_ACMPNE) || (op >= Opcodes.IALOAD && op <= Opcodes.SALOAD)) return 2;
			if (op >= Opcodes.IASTORE && op <= Opcodes.SASTORE) return 3;
			return switch (op) {
				case Opcodes.IFNULL, Opcodes.IFNONNULL, Opcodes.INSTANCEOF, Opcodes.CHECKCAST, Opcodes.ARETURN, Opcodes.ATHROW,
						Opcodes.ISTORE, Opcodes.LSTORE, Opcodes.FSTORE, Opcodes.DSTORE, Opcodes.ASTORE, Opcodes.POP, Opcodes.DUP,
						Opcodes.GETFIELD, Opcodes.PUTSTATIC, Opcodes.ARRAYLENGTH, Opcodes.MONITORENTER, Opcodes.MONITOREXIT,
						Opcodes.IFEQ, Opcodes.IFNE, Opcodes.IFLT, Opcodes.IFGE, Opcodes.IFGT, Opcodes.IFLE, Opcodes.TABLESWITCH,
						Opcodes.LOOKUPSWITCH, Opcodes.IRETURN, Opcodes.LRETURN, Opcodes.FRETURN, Opcodes.DRETURN,
						Opcodes.NEWARRAY, Opcodes.ANEWARRAY -> 1;
				case Opcodes.RETURN -> 0;
				default -> Integer.MAX_VALUE;
			};
		}

		@SuppressWarnings("unchecked")
		private Frame<SourceValue>[] frames(ClassNode k, MethodNode m) {
			return frames.computeIfAbsent(m, x -> {
				try {
					return new Analyzer<>(new SourceInterpreter()).analyze(k.name, m);
				} catch (AnalyzerException e) {
					return null;
				}
			});
		}

		/**
		 * Steht der Wert dort, wo dieselbe Stelle gerade schon geprüft wurde? Also zwischen {@code IFNULL} und seinem
		 * Ziel, oder hinter einem {@code IFNONNULL}, dessen leerer Zweig die Methode verlässt oder das Feld neu füllt.
		 */
		private static boolean bewacht(MethodNode m, AbstractInsnNode wert) {
			String q = quelle(wert);
			if (q == null) return false;
			InsnList code = m.instructions;
			int hier = code.indexOf(wert);
			for (int x = 0; x < hier; x++) {
				AbstractInsnNode c = code.get(x);
				if (!q.equals(quelle(c))) continue;
				AbstractInsnNode j = naechste(c);
				if (!(j instanceof JumpInsnNode sprung) || !(j.getOpcode() == Opcodes.IFNULL || j.getOpcode() == Opcodes.IFNONNULL)) continue;
				int ab = code.indexOf(j), ziel = code.indexOf(sprung.label);
				if (j.getOpcode() == Opcodes.IFNULL) {
					if (ab < hier && hier < ziel && !ueberschrieben(m, q, ab, hier)) return true;
				} else if (ziel < hier && !ueberschrieben(m, q, ziel, hier)) {
					AbstractInsnNode ende = vorige(sprung.label);
					int o = ende == null ? -1 : ende.getOpcode();
					boolean verlaesst = (o >= Opcodes.IRETURN && o <= Opcodes.RETURN) || o == Opcodes.ATHROW;
					boolean gefuellt = ende instanceof FieldInsnNode put && o == Opcodes.PUTFIELD && q.endsWith("." + put.owner + "." + put.name)
							&& vorige(ende) instanceof MethodInsnNode neu && neu.name.equals("<init>");
					if (verlaesst || gefuellt) return true;
				}
			}
			return false;
		}

		/** Woher ein Wert kommt: Variable k, Feld eines Objekts in Variable k, statisches Feld, oder Abfrage an Variable k. */
		private static String quelle(AbstractInsnNode i) {
			if (i instanceof VarInsnNode vi) return vi.getOpcode() == Opcodes.ALOAD ? "L" + vi.var + ".": null;
			AbstractInsnNode v = vorige(i);
			if (v != null && v.getOpcode() == Opcodes.CHECKCAST) v = vorige(v);
			int k = v instanceof VarInsnNode vi && vi.getOpcode() == Opcodes.ALOAD ? vi.var : -1;
			if (i instanceof FieldInsnNode f) {
				if (f.getOpcode() == Opcodes.GETSTATIC) return "S-1." + f.owner + "." + f.name;
				return f.getOpcode() == Opcodes.GETFIELD && k >= 0 ? "F" + k + "." + f.owner + "." + f.name : null;
			}
			if (i instanceof MethodInsnNode mi && k >= 0 && mi.desc.startsWith("()")) return "M" + k + "." + mi.name + mi.desc;
			return null;
		}

		/** Wird die Stelle zwischen den beiden Positionen neu belegt (Variable ersetzt oder Feld beschrieben)? */
		private static boolean ueberschrieben(MethodNode m, String q, int von, int bis) {
			int k = Integer.parseInt(q.substring(1, q.indexOf('.')));
			String feld = q.startsWith("F") || q.startsWith("S") ? q.substring(q.indexOf('.')) : null;
			for (int x = von + 1; x < bis; x++) {
				AbstractInsnNode i = m.instructions.get(x);
				if (i instanceof VarInsnNode vi && vi.getOpcode() == Opcodes.ASTORE && vi.var == k) return true;
				if (feld != null && i instanceof FieldInsnNode f && (f.getOpcode() == Opcodes.PUTFIELD || f.getOpcode() == Opcodes.PUTSTATIC)
						&& feld.endsWith("." + f.owner + "." + f.name)) return true;
			}
			return false;
		}

		private static FieldNode feld(ClassNode k, String name) {
			for (FieldNode f : k.fields) if (f.name.equals(name)) return f;
			return null;
		}

		private static AbstractInsnNode naechste(AbstractInsnNode i) {
			for (AbstractInsnNode n = i.getNext(); n != null; n = n.getNext()) if (n.getOpcode() >= 0) return n;
			return null;
		}

		private static AbstractInsnNode vorige(AbstractInsnNode i) {
			for (AbstractInsnNode n = i.getPrevious(); n != null; n = n.getPrevious()) if (n.getOpcode() >= 0) return n;
			return null;
		}

		private Map<String, ClassNode> klassen() throws IOException {
			return mod.alle();
		}
	}

	/** Alle Klassen einer Mod-Datei, erst beim ersten Bedarf gelesen. */
	private static final class ModKlassen {
		private final Path jar;
		private Map<String, ClassNode> klassen;

		ModKlassen(Path jar) {
			this.jar = jar;
		}

		Map<String, ClassNode> alle() throws IOException {
			if (klassen != null) return klassen;
			klassen = new HashMap<>();
			try (FileSystem fs = FileSystems.newFileSystem(jar); var dateien = Files.walk(fs.getPath("/"))) {
				for (Path p : (Iterable<Path>) dateien::iterator) {
					if (!p.toString().endsWith(".class") || p.startsWith("/META-INF")) continue;
					ClassNode n = new ClassNode();
					new ClassReader(Files.readAllBytes(p)).accept(n, ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
					klassen.put(n.name, n);
				}
			}
			return klassen;
		}
	}

	// ================================================================ Access Widener

	/** Passt der Access Widener dieser Mod zum laufenden Spiel? null = ja, sonst warum nicht. */
	static String tweakerBedenken(Path jar, String datei) {
		try (FileSystem fs = FileSystems.newFileSystem(jar)) {
			Path p = fs.getPath(datei);
			if (!Files.isRegularFile(p)) return "die Datei dazu fehlt";
			tweakerZiele(Files.readAllBytes(p));
			return null;
		} catch (Throwable t) {   // auch, wenn ein künftiger Loader den Class Tweaker anders nennt
			return "passt nicht zu diesem Spiel";
		}
	}

	/** Die Klassen, die ein Access Widener verändert – in einen eigenen Class Tweaker gelesen, nicht in Fabrics. */
	private static Set<String> tweakerZiele(byte[] datei) {
		ClassTweaker eigener = ClassTweaker.newInstance();
		ClassTweakerReader.create(eigener).read(datei, laufzeitNamen());
		Set<String> ziele = new LinkedHashSet<>();
		for (String z : eigener.getTargets()) ziele.add(z.replace('/', '.'));
		return ziele;
	}

	private static String laufzeitNamen() {
		return FabricLauncherBase.getLauncher().getMappingConfiguration().getRuntimeNamespace();
	}

	/** Eine Mixin-Klasse samt der Klassen, die sie umbaut (Laufzeit-Namen). */
	private record MixinKlasse(ClassNode klasse, Set<String> ziele) {}

	/** Die Mixin-Klassen einer Config, gelesen ohne sie zu laden. */
	private static List<MixinKlasse> mixinKlassen(Path jar, String config) throws IOException {
		List<MixinKlasse> klassen = new ArrayList<>();
		try (FileSystem fs = FileSystems.newFileSystem(jar)) {
			Path datei = fs.getPath(config);
			if (!Files.isRegularFile(datei)) return klassen;
			JsonObject o = JsonParser.parseString(Files.readString(datei, StandardCharsets.UTF_8)).getAsJsonObject();
			String paket = o.has("package") ? o.get("package").getAsString().replace('.', '/') : "";
			JsonObject refmap = refmap(fs, o);
			for (String liste : new String[]{"mixins", "client"}) {
				if (!o.has(liste) || !o.get(liste).isJsonArray()) continue;
				for (JsonElement e : o.getAsJsonArray(liste)) {
					Path klasse = fs.getPath(paket, e.getAsString().replace('.', '/') + ".class");
					if (!Files.isRegularFile(klasse)) continue;
					ClassNode n = new ClassNode();
					new ClassReader(Files.readAllBytes(klasse)).accept(n, ClassReader.SKIP_FRAMES);
					klassen.add(new MixinKlasse(n, ziele(n, refmap)));
				}
			}
		}
		return klassen;
	}

	/** Die Mixins einer angemeldeten Config, die Mixin wirklich anwenden wird – samt denen, die ein Plugin beisteuert. */
	private static List<MixinKlasse> geltende(Config config, ModKlassen klassen) throws ReflectiveOperationException, IOException, Bedenken {
		Set<IMixinInfo> infos = new LinkedHashSet<>();
		for (String liste : new String[]{"mixins", "pendingMixins"}) infos.addAll(MixinLive.<List<IMixinInfo>>feld(config.getConfig(), liste));
		List<MixinKlasse> mixins = new ArrayList<>();
		for (IMixinInfo info : infos) {
			ClassNode klasse = klassen.alle().get(info.getClassRef());
			if (klasse == null) throw new Bedenken("bringt Umbauten mit, die sich nicht prüfen lassen");
			Set<String> ziele = new LinkedHashSet<>();
			for (String z : info.getTargetClasses()) ziele.add(z.replace('/', '.'));
			mixins.add(new MixinKlasse(klasse, ziele));
		}
		return mixins;
	}

	/** Die Namens-Tabelle (Refmap) einer Config: Mixin-Klasse → {Name im Quelltext → Laufzeit-Name}. */
	private static JsonObject refmap(FileSystem fs, JsonObject config) throws IOException {
		if (!config.has("refmap")) return new JsonObject();
		Path datei = fs.getPath(config.get("refmap").getAsString());
		if (!Files.isRegularFile(datei)) return new JsonObject();
		JsonObject r = JsonParser.parseString(Files.readString(datei, StandardCharsets.UTF_8)).getAsJsonObject();
		return r.has("mappings") ? r.getAsJsonObject("mappings") : new JsonObject();
	}

	/** Die Zielklassen eines Mixins (aus @Mixin: Klassen und Namen; Namen über die Refmap übersetzt). */
	private static Set<String> ziele(ClassNode mixin, JsonObject refmap) {
		JsonObject namen = refmap.has(mixin.name) ? refmap.getAsJsonObject(mixin.name) : new JsonObject();
		Set<String> ziele = new LinkedHashSet<>();
		for (AnnotationNode a : annotationen(mixin.visibleAnnotations, mixin.invisibleAnnotations)) {
			if (!MIXIN.equals(a.desc)) continue;
			for (Object z : werte(a, "value")) if (z instanceof Type t) ziele.add(t.getClassName());
			for (Object z : werte(a, "targets")) {
				if (!(z instanceof String s)) continue;
				if (namen.has(s)) s = namen.get(s).getAsString();
				ziele.add(s.replace('/', '.'));
			}
		}
		return ziele;
	}

	private static boolean annotiert(List<AnnotationNode> sichtbar, List<AnnotationNode> unsichtbar, String desc) {
		for (AnnotationNode a : annotationen(sichtbar, unsichtbar)) if (desc.equals(a.desc)) return true;
		return false;
	}

	@SafeVarargs
	private static List<AnnotationNode> annotationen(List<AnnotationNode>... listen) {
		List<AnnotationNode> alle = new ArrayList<>();
		for (List<AnnotationNode> l : listen) if (l != null) alle.addAll(l);
		return alle;
	}

	/** Die Werte eines Annotations-Eintrags als Liste (auch wenn nur einer angegeben ist). */
	private static List<?> werte(AnnotationNode a, String name) {
		if (a.values == null) return List.of();
		for (int i = 0; i + 1 < a.values.size(); i += 2) {
			if (!name.equals(a.values.get(i))) continue;
			Object w = a.values.get(i + 1);
			return w instanceof List<?> l ? l : List.of(w);
		}
		return List.of();
	}

	/** Kompatibilitätsstufe wie bei Fabric: aus der kleinsten Loader-Version, die die Mod verlangt. */
	private static int kompatibilitaet(ModContainerImpl mod) {
		Version min = null;
		for (ModDependency d : mod.getMetadata().getDependencies()) {
			if (d.getKind() != ModDependency.Kind.DEPENDS || !(d.getModId().equals("fabricloader") || d.getModId().equals("fabric-loader"))) continue;
			for (var intervall : d.getVersionIntervals()) {
				if (intervall.getMin() != null && (min == null || intervall.getMin().compareTo(min) < 0)) min = intervall.getMin();
			}
		}
		if (min == null) return FabricUtil.COMPATIBILITY_0_9_2;
		String[][] stufen = {{"0.17.3", "" + FabricUtil.COMPATIBILITY_0_16_5}, {"0.16.0", "" + FabricUtil.COMPATIBILITY_0_14_0}, {"0.12.0-", "" + FabricUtil.COMPATIBILITY_0_10_0}};
		for (String[] s : stufen) {
			try {
				if (min.compareTo(SemanticVersion.parse(s[0])) >= 0) return Integer.parseInt(s[1]);
			} catch (Exception ignoriert) {
				// Stufe überspringen
			}
		}
		return FabricUtil.COMPATIBILITY_0_9_2;
	}

	// ================================================================ Hilfen

	/** Die Mixins ließen sich einbauen, wären im laufenden Spiel aber nicht sicher – Grund für Spieler lesbar. */
	static final class Bedenken extends Exception {
		Bedenken(String grund) {
			super(grund);
		}
	}

	private interface Arbeit {
		Object los() throws Exception;
	}

	/**
	 * Lässt den Fabric-Launcher während der Arbeit behaupten, noch keine Klasse sei geladen. Mixin lehnt geladene Ziele
	 * sonst ab – auch die von Mixins, die ein Plugin erst währenddessen anmeldet.
	 */
	private static void alsWaereNichtsGeladen(Arbeit arbeit) throws Exception {
		Field f = FabricLauncherBase.class.getDeclaredField("launcher");
		f.setAccessible(true);
		FabricLauncher echt = (FabricLauncher) f.get(null);
		FabricLauncher vorgabe = (FabricLauncher) Proxy.newProxyInstance(FabricLauncher.class.getClassLoader(), new Class<?>[]{FabricLauncher.class},
				(p, m, args) -> {
					if (m.getName().equals("isClassLoaded")) return false;
					try {
						return m.invoke(echt, args);
					} catch (InvocationTargetException e) {
						throw e.getCause();
					}
				});
		f.set(null, vorgabe);
		try {
			arbeit.los();
		} catch (InvocationTargetException e) {
			throw e.getCause() instanceof Exception ex ? ex : e;
		} finally {
			f.set(null, echt);
		}
	}

	/** Baut Klassen wie beim Laden (Fabric + alle Mixins) – über KnotClassDelegate#getPostMixinClassByteArray. */
	private record Bauer(Object delegat, Method bauen) {
		static Bauer von(ClassLoader knot) throws ReflectiveOperationException {
			Method delegat = null;
			for (Class<?> k = knot.getClass(); k != null && delegat == null; k = k.getSuperclass()) {
				try {
					delegat = k.getDeclaredMethod("getDelegate");
				} catch (NoSuchMethodException weiter) {
					// in der Oberklasse suchen
				}
			}
			if (delegat == null) throw new NoSuchMethodException("getDelegate");
			delegat.setAccessible(true);
			Object d = delegat.invoke(knot);
			Method m = d.getClass().getDeclaredMethod("getPostMixinClassByteArray", String.class, boolean.class);
			m.setAccessible(true);
			return new Bauer(d, m);
		}

		byte[] bytes(String klasse) throws Exception {
			try {
				byte[] bytes = (byte[]) bauen.invoke(delegat, klasse, true);
				List<Startwerte> nachholen = STARTWERTE.getOrDefault(klasse, List.of());
				return bytes == null || nachholen.isEmpty() ? bytes : Startwerte.einbauen(bytes, nachholen);
			} catch (InvocationTargetException e) {
				throw e.getCause() instanceof Exception ex ? ex : new Exception(e.getCause());
			}
		}
	}

	@SuppressWarnings("unchecked")
	static <T> T feld(Object o, String name) throws ReflectiveOperationException {
		for (Class<?> k = o.getClass(); k != null; k = k.getSuperclass()) {
			try {
				Field f = k.getDeclaredField(name);
				f.setAccessible(true);
				return (T) f.get(o);
			} catch (NoSuchFieldException weiter) {
				// in der Oberklasse suchen
			}
		}
		throw new NoSuchFieldException(name);
	}
}
