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
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.FabricUtil;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

	private MixinLive() {}

	/** Schalter, mit denen Minecraft auf der Bambus-Java startet (dieselben wie im Launcher). */
	static final List<String> SCHALTER = List.of("-XX:+AllowEnhancedClassRedefinition", "-Djdk.attach.allowAttachSelf=true",
			"-XX:+EnableDynamicAgentLoading");

	/** Kann dieses Spiel überhaupt Mixins nachladen? null = ja, sonst warum nicht. */
	public static String grundGegen() {
		if (!erweiterbar()) {
			return bambusJava() != null ? "Minecraft läuft noch ohne die Bambus-Java – nach einem Neustart klappt es"
					: "Minecraft läuft ohne die Bambus-Java – starte es einmal über SPIELEN im Bambus Launcher";
		}
		if (!"intermediary".equals(net.fabricmc.loader.api.FabricLoader.getInstance().getMappingResolver().getCurrentRuntimeNamespace())) {
			return "geht nur im normalen Spiel, nicht in der Entwicklungsumgebung";
		}
		return null;
	}

	/** Läuft Java mit erweitertem Klassen-Austausch (JetBrains Runtime)? */
	static boolean erweiterbar() {
		try {
			HotSpotDiagnosticMXBean vm = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
			return "true".equals(vm.getVMOption("AllowEnhancedClassRedefinition").getValue());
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
	 */
	static void anwenden(List<ModContainerImpl> mods) throws Exception {
		Map<String, ModContainerImpl> configs = new LinkedHashMap<>();
		List<byte[]> tweaker = new ArrayList<>();
		for (ModContainerImpl c : mods) {
			for (String name : c.getMetadata().getMixinConfigs(EnvType.CLIENT)) configs.put(name, c);
			String datei = c.getInfo().getClassTweaker();
			if (datei == null) continue;
			Path pfad = c.findPath(datei).orElseThrow(() -> new IOException("Access Widener " + datei + " fehlt in " + c.getMetadata().getId()));
			tweaker.add(Files.readAllBytes(pfad));
		}
		if (configs.isEmpty() && tweaker.isEmpty()) return;
		FabricLauncher launcher = FabricLauncherBase.getLauncher();

		// 1. Welche Klassen wollen die neuen Mixins umbauen – und geht das bei den schon geladenen gefahrlos?
		Set<String> ziele = new LinkedHashSet<>();
		for (Map.Entry<String, ModContainerImpl> e : configs.entrySet()) {
			for (Path jar : e.getValue().getCodeSourcePaths()) {
				for (MixinKlasse mixin : mixinKlassen(jar, e.getKey())) ziele.addAll(mixin.ziele());
				String grund = bedenken(jar, List.of(e.getKey()));
				if (grund != null) throw new Bedenken(grund);
			}
		}
		for (byte[] t : tweaker) ziele.addAll(tweakerZiele(t));   // wirft, wenn er nicht zu diesem Spiel passt
		Set<String> geladen = new LinkedHashSet<>();
		for (String z : ziele) if (launcher.isClassLoaded(z)) geladen.add(z);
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
		List<?> aktiv = feld(prozessor, "configs");
		try {
			// 4. Auswählen lassen. Mixin verweigert Ziele, die schon geladen sind – genau die tauschen wir ja aus.
			if (!neu.isEmpty()) mitUngeladenen(geladen, () -> {
				Method select = prozessor.getClass().getDeclaredMethod("select", MixinEnvironment.class);
				select.setAccessible(true);
				synchronized (prozessor) {
					select.invoke(prozessor, MixinEnvironment.getCurrentEnvironment());
				}
				return null;
			});

			// 5. Alle Zielklassen neu bauen (auch die noch nicht geladenen – so fällt ein Fehler jetzt auf und nicht später)
			ClassLoader knot = MixinLive.class.getClassLoader();
			Bauer bauer = Bauer.von(knot);
			List<ClassDefinition> tausch = new ArrayList<>();
			for (String z : ziele) {
				byte[] bytes = bauer.bytes(z);
				if (bytes == null) continue;   // Ziel aus einer anderen Mod, die es hier nicht gibt – Mixin überspringt es auch
				if (geladen.contains(z)) tausch.add(new ClassDefinition(Class.forName(z, false, knot), bytes));
			}

			// 6. Austauschen – alles auf einmal
			if (!tausch.isEmpty()) inst.redefineClasses(tausch.toArray(new ClassDefinition[0]));
		} catch (Throwable t) {
			// zurücknehmen: die neuen Configs wirken nicht mehr auf künftig geladene Klassen
			for (Config c : neu) aktiv.remove(c.getConfig());
			throw t instanceof Exception ex ? ex : new Exception(t);
		}
	}

	/**
	 * Was dagegen spricht, diese Mixins im laufenden Spiel einzubauen (null = nichts). Zählt nur für Mixins, deren
	 * Zielklasse schon geladen ist – alle anderen wirken ganz normal, sobald ihr Ziel lädt.
	 */
	static String bedenken(Path jar, Collection<String> configs) throws IOException {
		FabricLauncher launcher = FabricLauncherBase.getLauncher();
		for (String config : configs) {
			for (MixinKlasse mixin : mixinKlassen(jar, config)) {
				boolean betroffen = false;
				for (String z : mixin.ziele()) betroffen |= launcher.isClassLoaded(z);
				String grund = betroffen ? bedenken(mixin.klasse()) : null;
				if (grund != null) {
					de.bambus.client.BambusClient.LOGGER.info("[Bambus] {} lädt erst nach einem Neustart: {} {}", jar.getFileName(), mixin.klasse().name, grund);
					return "baut Teile um, die schon laufen";
				}
			}
		}
		return null;
	}

	/**
	 * Ein ausgetauschtes Objekt behält seine Felder, und Konstruktoren und Einrichtung laufen nicht noch einmal.
	 * Neue Felder blieben in schon bestehenden Objekten leer – ob die Mod damit klarkommt, ist von außen nicht zu
	 * sehen (FerriteCore z. B. stürzt dann beim nächsten Block ab). Darum: neue Felder nur bei frischen Klassen.
	 */
	private static String bedenken(ClassNode mixin) {
		for (FieldNode f : mixin.fields) {
			if (!annotiert(f.visibleAnnotations, f.invisibleAnnotations, SHADOW)) return "fügt bestehenden Objekten das neue Feld " + f.name + " hinzu";
		}
		for (MethodNode m : mixin.methods) {
			if (m.name.equals("<clinit>")) return "legt beim Start feste Werte an";
			if (m.name.equals("<init>") && !nurOberKonstruktor(m)) return "gibt neuen Feldern Startwerte";
			for (AnnotationNode a : annotationen(m.visibleAnnotations, m.invisibleAnnotations)) {
				for (Object wert : werte(a, "method")) {
					if (wert instanceof String s && (s.contains("<init>") || s.contains("<clinit>"))) return "klinkt sich in Konstruktoren ein";
				}
			}
		}
		return null;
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

	/** Lässt den Fabric-Launcher während der Arbeit behaupten, diese Klassen seien noch nicht geladen. */
	private static void mitUngeladenen(Set<String> klassen, Arbeit arbeit) throws Exception {
		Field f = FabricLauncherBase.class.getDeclaredField("launcher");
		f.setAccessible(true);
		FabricLauncher echt = (FabricLauncher) f.get(null);
		FabricLauncher vorgabe = (FabricLauncher) Proxy.newProxyInstance(FabricLauncher.class.getClassLoader(), new Class<?>[]{FabricLauncher.class},
				(p, m, args) -> {
					if (m.getName().equals("isClassLoaded") && args != null && args.length == 1
							&& klassen.contains(String.valueOf(args[0]).replace('/', '.'))) {
						return false;
					}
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
				return (byte[]) bauen.invoke(delegat, klasse, true);
			} catch (InvocationTargetException e) {
				throw e.getCause() instanceof Exception ex ? ex : new Exception(e.getCause());
			}
		}
	}

	@SuppressWarnings("unchecked")
	private static <T> T feld(Object o, String name) throws ReflectiveOperationException {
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
