package de.bambus.client.mods;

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

public final class MixinLive {

	private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
	private static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";
	private static Instrumentation instrumentation;

	private static final Map<String, List<Startwerte>> STARTWERTE = new HashMap<>();

	private MixinLive() {}

	static final List<String> SCHALTER = List.of("-XX:+AllowEnhancedClassRedefinition", "-Djdk.attach.allowAttachSelf=true",
			"-XX:+EnableDynamicAgentLoading", "-XX:MarkSweepDeadRatio=0");

	public static String grundGegen() {
		if (!erweiterbar()) {
			return bambusJava() != null ? "noch ohne neue Bambus-Java"
					: "Minecraft läuft ohne die Bambus-Java – starte es einmal über SPIELEN im Bambus Launcher";
		}
		if (!"intermediary".equals(net.fabricmc.loader.api.FabricLoader.getInstance().getMappingResolver().getCurrentRuntimeNamespace())) {
			return "geht nur im normalen Spiel, nicht in der Entwicklungsumgebung";
		}
		return null;
	}

	static boolean erweiterbar() {
		try {
			HotSpotDiagnosticMXBean vm = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
			return "true".equals(vm.getVMOption("AllowEnhancedClassRedefinition").getValue())
					&& "0".equals(vm.getVMOption("MarkSweepDeadRatio").getValue());
		} catch (Throwable t) {
			return false;
		}
	}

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
			}
		}
		return null;
	}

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
		Class<?> agent = ClassLoader.getSystemClassLoader().loadClass("de.bambus.agent.BambusAgent");
		instrumentation = (Instrumentation) agent.getField("instrumentation").get(null);
		if (instrumentation == null || !instrumentation.isRedefineClassesSupported()) throw new IllegalStateException("Klassen-Austausch nicht verfügbar");
		return instrumentation;
	}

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

		Set<String> ziele = new LinkedHashSet<>();
		for (byte[] t : tweaker) ziele.addAll(tweakerZiele(t));
		Instrumentation inst = instrumentation();

		for (byte[] t : tweaker) ClassTweakerReader.create(FabricLoaderImpl.INSTANCE.getClassTweaker()).read(t, laufzeitNamen());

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
			if (neu.size() != configs.size()) throw new Bedenken("eine Mixin-Datei mit diesem Namen ist schon angemeldet");

			if (!neu.isEmpty()) alsWaereNichtsGeladen(() -> {
				Method select = prozessor.getClass().getDeclaredMethod("select", MixinEnvironment.class);
				select.setAccessible(true);
				synchronized (prozessor) {
					select.invoke(prozessor, MixinEnvironment.getCurrentEnvironment());
				}
				return null;
			});

			Lebende[] gezaehlt = new Lebende[1];
			Supplier<Lebende> lebende = () -> gezaehlt[0] == null ? gezaehlt[0] = Lebende.jetzt() : gezaehlt[0];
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
			Set<String> geladen = new LinkedHashSet<>();
			for (String z : ziele) if (launcher.isClassLoaded(z)) geladen.add(z);

			ClassLoader knot = MixinLive.class.getClassLoader();
			for (Map.Entry<String, List<Startwerte>> e : startwerte.entrySet()) {
				Class<?> ziel = Class.forName(e.getKey(), true, knot);
				for (Startwerte s : e.getValue()) {
					if (s.doppelt(ziel)) throw new Bedenken("ein neues Feld gibt es dort schon");
					STARTWERTE.computeIfAbsent(e.getKey(), x -> new ArrayList<>()).add(s);
				}
			}
			Bauer bauer = Bauer.von(knot);
			List<ClassDefinition> tausch = new ArrayList<>();
			for (String z : ziele) {
				byte[] bytes = bauer.bytes(z);
				if (bytes == null) continue;
				if (geladen.contains(z)) tausch.add(new ClassDefinition(Class.forName(z, false, knot), bytes));
			}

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

	private static void abmelden(List<Config> configs) throws ReflectiveOperationException {
		Object prozessor = feld(MixinEnvironment.getCurrentEnvironment().getActiveTransformer(), "processor");
		Mixins.getConfigs().removeAll(configs);
		for (String liste : new String[]{"configs", "pendingConfigs"}) {
			List<?> l = feld(prozessor, liste);
			for (Config c : configs) l.remove(c.getConfig());
		}
	}

	record Einbau(boolean modelle, List<Config> configs, Set<String> ziele, Map<String, List<Startwerte>> startwerte) {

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

	static final String MODELLE = "baut Figuren und Modelle um";

	static final String WELT = "baut Welt, Server oder Verbindung um";

	static final String FELDER = "ergänzt Teile, die schon laufen";

	static final Set<String> IM_MENUE = Set.of(MODELLE, WELT, FELDER);

	static final String LAEUFT_SCHON = "baut Teile um, die schon laufen";

	private static final String START_VORBEI = "greift in den Start von Minecraft ein";

	static String bedenken(Path jar, Collection<String> configs) throws IOException {
		List<MixinKlasse> mixins = new ArrayList<>();
		for (String config : configs) mixins.addAll(mixinKlassen(jar, config));
		return bedenken(jar, new ModKlassen(jar), mixins, LiveLader.imHauptmenue(), Lebende::kuerzlich);
	}

	private static String bedenken(Path jar, ModKlassen klassen, List<MixinKlasse> mixins, boolean hauptmenue, Supplier<Lebende> lebende) throws IOException {
		FabricLauncher launcher = FabricLauncherBase.getLauncher();
		LeereFelder felder = new LeereFelder(klassen);
		String ergebnis = null;
		for (MixinKlasse mixin : mixins) {
			List<Class<?>> ziele = new ArrayList<>();
			for (String z : mixin.ziele()) if (launcher.isClassLoaded(z)) ziele.add(geladene(z));
			if (ziele.isEmpty()) continue;
			if (ziele.contains(Main.class)) return START_VORBEI;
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

	private static String staerker(String a, String b) {
		List<String> rang = List.of(FELDER, WELT, MODELLE, LAEUFT_SCHON);
		return a == null || rang.indexOf(b) > rang.indexOf(a) ? b : a;
	}

	private static String bedenken(ClassNode mixin, boolean modelle, boolean einmalig, LeereFelder felder, Startwerte start) throws IOException {
		String ergebnis = null;
		for (FieldNode f : mixin.fields) {
			if (annotiert(f.visibleAnnotations, f.invisibleAnnotations, SHADOW)) continue;
			if ((f.access & Opcodes.ACC_STATIC) != 0 && f.value != null) continue;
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
			if (!konstruktor || einmalig) continue;
			if (!modelle) return "klinkt sich in Konstruktoren ein";
			ergebnis = MODELLE;
		}
		return ergebnis;
	}

	private static final List<Class<?>> NEU_GEBAUT = List.of(EntityRenderer.class, BlockEntityRenderer.class, RenderLayer.class,
			Model.class, ModelPart.class, SpecialModelRenderer.class, EntityRenderState.class, BlockEntityRenderState.class,
			SkullModelBase.State.class, Entity.class, BlockEntity.class);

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
			throw new IllegalStateException(e);
		}
	}

	private static boolean nurOberKonstruktor(MethodNode m) {
		boolean aufgerufen = false, fertig = false;
		for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
			int op = i.getOpcode();
			if (op < 0) continue;
			if (fertig) return false;
			if (aufgerufen) {
				if (op != Opcodes.RETURN) return false;
				fertig = true;
			} else if (op == Opcodes.INVOKESPECIAL && ((MethodInsnNode) i).name.equals("<init>")) {
				aufgerufen = true;
			} else if (!(i instanceof VarInsnNode && op >= Opcodes.ILOAD && op <= Opcodes.ALOAD) && op != Opcodes.ACONST_NULL) {
				return false;
			}
		}
		return fertig;
	}

	private static final class LeereFelder {
		private final ModKlassen mod;
		private final Map<String, Boolean> sicher = new HashMap<>();
		private final Map<MethodNode, Frame<SourceValue>[]> frames = new HashMap<>();

		LeereFelder(ModKlassen mod) {
			this.mod = mod;
		}

		boolean nullSicher(ClassNode besitzer, FieldNode f) throws IOException {
			if (f.desc.length() == 1) return true;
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

		private boolean einmal(String frage, Pruefung p) throws IOException {
			Boolean bekannt = sicher.get(frage);
			if (bekannt != null) return bekannt;
			sicher.put(frage, true);
			boolean ergebnis = p.los();
			sicher.put(frage, ergebnis);
			return ergebnis;
		}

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

		private boolean gebrauch(ClassNode k, MethodNode m, AbstractInsnNode c, int d, Frame<SourceValue>[] f, int tiefe) throws IOException {
			int op = c.getOpcode();
			switch (op) {
				case Opcodes.IFNULL, Opcodes.IFNONNULL, Opcodes.INSTANCEOF, Opcodes.IF_ACMPEQ, Opcodes.IF_ACMPNE, Opcodes.POP:
					return true;
				case Opcodes.CHECKCAST, Opcodes.DUP:
					return sicher(k, m, c, tiefe + 1);
				case Opcodes.ASTORE: {
					int v = ((VarInsnNode) c).var;
					for (int x = 0; x < m.instructions.size(); x++) {
						AbstractInsnNode l = m.instructions.get(x);
						if (l instanceof VarInsnNode vi && vi.getOpcode() == Opcodes.ALOAD && vi.var == v && f[x] != null
								&& f[x].getLocal(v).insns.contains(c) && !sicher(k, m, l, tiefe + 1)) return false;
					}
					return true;
				}
				case Opcodes.ARETURN:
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
				case Opcodes.PUTFIELD, Opcodes.PUTSTATIC: {
					FieldInsnNode put = (FieldInsnNode) c;
					ClassNode ziel = d == 0 ? klassen().get(put.owner) : null;
					FieldNode feld = ziel == null ? null : feld(ziel, put.name);
					return feld != null && nullSicher(ziel, feld);
				}
				default:
					return c instanceof MethodInsnNode mi && argument(mi, d, tiefe);
			}
		}

		private boolean nurVonDerMod(MethodNode m) throws IOException {
			if (!annotationen(m.visibleAnnotations, m.invisibleAnnotations).isEmpty()) return false;
			if ((m.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) != 0) return true;
			for (ClassNode k : klassen().values()) {
				if ((k.access & Opcodes.ACC_INTERFACE) == 0) continue;
				for (MethodNode im : k.methods) if (im.name.equals(m.name) && im.desc.equals(m.desc)) return true;
			}
			return false;
		}

		private boolean argument(MethodInsnNode aufruf, int d, int tiefe) throws IOException {
			if (aufruf.owner.equals("java/util/Objects")) return Set.of("equals", "isNull", "nonNull", "hash", "hashCode", "toString").contains(aufruf.name);
			Type[] parameter = Type.getArgumentTypes(aufruf.desc);
			if (aufruf.name.equals("equals") && aufruf.desc.equals("(Ljava/lang/Object;)Z")) return d == 0;
			int index = parameter.length - 1 - d;
			if (index < 0) return false;
			boolean gefunden = false;
			for (ClassNode k : klassen().values()) {
				for (MethodNode m : k.methods) {
					if (!m.name.equals(aufruf.name) || !m.desc.equals(aufruf.desc) || (m.access & Opcodes.ACC_ABSTRACT) != 0) continue;
					gefunden = true;
					int platz = (m.access & Opcodes.ACC_STATIC) != 0 ? 0 : 1;
					for (int p = 0; p < index; p++) platz += parameter[p].getSize();
					for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
						if (!(i instanceof VarInsnNode vi) || vi.var != platz) continue;
						if (vi.getOpcode() == Opcodes.ASTORE) return false;
						if (vi.getOpcode() == Opcodes.ALOAD && !sicher(k, m, i, tiefe + 1)) return false;
					}
				}
			}
			return gefunden;
		}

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

	static String tweakerBedenken(Path jar, String datei) {
		try (FileSystem fs = FileSystems.newFileSystem(jar)) {
			Path p = fs.getPath(datei);
			if (!Files.isRegularFile(p)) return "die Datei dazu fehlt";
			tweakerZiele(Files.readAllBytes(p));
			return null;
		} catch (Throwable t) {
			return "passt nicht zu diesem Spiel";
		}
	}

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

	private record MixinKlasse(ClassNode klasse, Set<String> ziele) {}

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

	private static JsonObject refmap(FileSystem fs, JsonObject config) throws IOException {
		if (!config.has("refmap")) return new JsonObject();
		Path datei = fs.getPath(config.get("refmap").getAsString());
		if (!Files.isRegularFile(datei)) return new JsonObject();
		JsonObject r = JsonParser.parseString(Files.readString(datei, StandardCharsets.UTF_8)).getAsJsonObject();
		return r.has("mappings") ? r.getAsJsonObject("mappings") : new JsonObject();
	}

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

	private static List<?> werte(AnnotationNode a, String name) {
		if (a.values == null) return List.of();
		for (int i = 0; i + 1 < a.values.size(); i += 2) {
			if (!name.equals(a.values.get(i))) continue;
			Object w = a.values.get(i + 1);
			return w instanceof List<?> l ? l : List.of(w);
		}
		return List.of();
	}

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
			}
		}
		return FabricUtil.COMPATIBILITY_0_9_2;
	}

	static final class Bedenken extends Exception {
		Bedenken(String grund) {
			super(grund);
		}
	}

	private interface Arbeit {
		Object los() throws Exception;
	}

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

	private record Bauer(Object delegat, Method bauen) {
		static Bauer von(ClassLoader knot) throws ReflectiveOperationException {
			Method delegat = null;
			for (Class<?> k = knot.getClass(); k != null && delegat == null; k = k.getSuperclass()) {
				try {
					delegat = k.getDeclaredMethod("getDelegate");
				} catch (NoSuchMethodException weiter) {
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
			}
		}
		throw new NoSuchFieldException(name);
	}
}
