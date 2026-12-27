package de.bambus.client.mods;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.Config;

import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.ClassDefinition;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class Aufrufer {

	private final ClassLoader knot;
	private final Class<?>[] geladen;

	Aufrufer(ClassLoader knot, Class<?>[] geladen) {
		this.knot = knot;
		this.geladen = geladen;
	}

	Set<String> von(List<ClassDefinition> tausch) throws Exception {
		Set<String> methoden = new HashSet<>();
		Set<String> dabei = new HashSet<>();
		for (ClassDefinition d : tausch) {
			dabei.add(d.getDefinitionClass().getName());
			methoden.addAll(gelockert(d));
		}
		Set<String> aufrufer = new LinkedHashSet<>();
		if (methoden.isEmpty()) return aufrufer;

		Set<String> ausMixins = new HashSet<>();
		for (Config c : Mixins.getConfigs()) {
			for (IMixinInfo mixin : MixinLive.<List<IMixinInfo>>feld(c.getConfig(), "mixins")) {
				if (!ruftAuf(mixin.getClassRef(), methoden)) continue;
				for (String ziel : mixin.getTargetClasses()) ausMixins.add(ziel.replace('/', '.'));
			}
		}
		Set<String> mitLambdas = new HashSet<>();
		for (Class<?> c : geladen) if (c.isHidden()) mitLambdas.add(c.getName().replaceFirst("\\$\\$Lambda.*", ""));
		for (Class<?> c : geladen) {
			if (c.getClassLoader() != knot || c.isHidden() || c.isArray()) continue;
			String name = c.getName();
			boolean ruft = ruftAuf(name.replace('.', '/'), methoden);
			if (ruft && mitLambdas.contains(name) && alsVerweis(name.replace('.', '/'), methoden)) {
				throw new MixinLive.Bedenken("macht Methoden überschreibbar, die schon fest verbunden sind");
			}
			if ((ruft || ausMixins.contains(name)) && !dabei.contains(name)) aufrufer.add(name);
		}
		return aufrufer;
	}

	private static Set<String> gelockert(ClassDefinition d) {
		Class<?> c = d.getDefinitionClass();
		Set<String> fest = new HashSet<>();
		if (c.isInterface()) return fest;
		for (Method m : c.getDeclaredMethods()) {
			if (!Modifier.isStatic(m.getModifiers()) && fest(m.getModifiers() | c.getModifiers() & Modifier.FINAL)) fest.add(m.getName() + Type.getMethodDescriptor(m));
		}
		Set<String> gelockert = new HashSet<>();
		new ClassReader(d.getDefinitionClassFile()).accept(new ClassVisitor(Opcodes.ASM9) {
			private int klasse;

			@Override
			public void visit(int version, int zugriff, String name, String signatur, String ober, String[] schnittstellen) {
				klasse = zugriff & Opcodes.ACC_FINAL;
			}

			@Override
			public MethodVisitor visitMethod(int zugriff, String name, String beschreibung, String signatur, String[] ausnahmen) {
				if (!fest(zugriff | klasse) && fest.contains(name + beschreibung)) gelockert.add(name + beschreibung);
				return null;
			}
		}, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		return gelockert;
	}

	private static boolean fest(int zugriff) {
		return (zugriff & (Modifier.FINAL | Modifier.PRIVATE)) != 0;
	}

	private boolean ruftAuf(String klasse, Set<String> methoden) throws IOException {
		return sucht(klasse, methoden, false);
	}

	private boolean alsVerweis(String klasse, Set<String> methoden) throws IOException {
		return sucht(klasse, methoden, true);
	}

	private boolean sucht(String klasse, Set<String> methoden, boolean verweis) throws IOException {
		byte[] bytes;
		try (InputStream in = knot.getResourceAsStream(klasse + ".class")) {
			if (in == null) return false;
			bytes = in.readAllBytes();
		}
		ClassReader r = new ClassReader(bytes);
		char[] puffer = new char[r.getMaxStringLength()];
		for (int i = 1; i < r.getItemCount(); i++) {
			int ort = r.getItem(i);
			if (ort == 0) continue;
			int art = r.readByte(ort - 1);
			if (verweis) {
				if (art != 15) continue;
				ort = r.getItem(r.readUnsignedShort(ort + 1));
				art = r.readByte(ort - 1);
			}
			if (art != 10) continue;
			int name = r.getItem(r.readUnsignedShort(ort + 2));
			if (methoden.contains(r.readUTF8(name, puffer) + r.readUTF8(name + 2, puffer))) return true;
		}
		return false;
	}
}
