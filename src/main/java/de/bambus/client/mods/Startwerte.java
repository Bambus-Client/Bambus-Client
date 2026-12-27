package de.bambus.client.mods;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

final class Startwerte {

	private static final AtomicInteger NUMMER = new AtomicInteger();

	private record Teil(InsnList code, Set<String> felder) {}

	private final String mixin;
	private final Set<String> eigene;
	private final Teil objekt, fest;
	private final boolean objektGeht, festGeht;
	private final int nummer = NUMMER.incrementAndGet();

	private Startwerte(ClassNode mixin, Teil objekt, boolean objektGeht, Teil fest, boolean festGeht) {
		this.mixin = mixin.name;
		this.eigene = mixin.fields.stream().map(f -> f.name).collect(java.util.stream.Collectors.toSet());
		this.objekt = objekt;
		this.objektGeht = objektGeht;
		this.fest = fest;
		this.festGeht = festGeht;
	}

	static Startwerte von(ClassNode mixin, Iterable<ClassNode> modKlassen, Predicate<FieldNode> fremd) {
		MethodNode konstruktor = null, start = null;
		boolean mehrere = false;
		for (MethodNode m : mixin.methods) {
			if (m.name.equals("<clinit>")) start = m;
			if (!m.name.equals("<init>")) continue;
			mehrere |= konstruktor != null;
			konstruktor = m;
		}
		boolean klasse = (mixin.access & Opcodes.ACC_INTERFACE) == 0;
		Teil objekt = klasse && !mehrere && konstruktor != null ? lies(mixin, konstruktor, false, fremd) : null;
		if (objekt != null && !nurHier(mixin, objekt.felder, modKlassen)) objekt = null;
		Teil fest = klasse && start != null ? lies(mixin, start, true, fremd) : null;
		if (fest != null && !nurHier(mixin, fest.felder, modKlassen)) fest = null;
		return new Startwerte(mixin, objekt == null || objekt.felder.isEmpty() ? null : objekt, objekt != null,
				fest == null || fest.felder.isEmpty() ? null : fest, fest != null);
	}

	boolean objektGeht() {
		return objektGeht;
	}

	boolean festGeht() {
		return festGeht;
	}

	boolean setzt(FieldNode f) {
		Teil t = (f.access & Opcodes.ACC_STATIC) != 0 ? fest : objekt;
		return t != null && t.felder.contains(f.name);
	}

	boolean leer() {
		return objekt == null && fest == null;
	}

	private static Teil lies(ClassNode mixin, MethodNode m, boolean fest, Predicate<FieldNode> fremd) {
		if (!m.tryCatchBlocks.isEmpty()) return null;
		Map<String, FieldNode> eigene = new HashMap<>();
		for (FieldNode f : mixin.fields) if (!fremd.test(f)) eigene.put(f.name, f);
		InsnList code = new InsnList();
		Set<String> felder = new HashSet<>();
		boolean los = fest;
		for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
			int op = i.getOpcode();
			if (op < 0) continue;
			if (!los) {
				if (op == Opcodes.INVOKESPECIAL) {
					los = ((MethodInsnNode) i).name.equals("<init>") && ((MethodInsnNode) i).owner.equals(mixin.superName);
					if (!los) return null;
				} else if (!(i instanceof VarInsnNode) && op != Opcodes.ACONST_NULL) {
					return null;
				}
				continue;
			}
			AbstractInsnNode abfrageEnde = fest ? assertAbfrage(mixin.name, i) : null;
			if (abfrageEnde != null) {
				code.add(new InsnNode(Opcodes.ICONST_1));
				i = abfrageEnde.getPrevious();
				continue;
			}
			if (op == Opcodes.RETURN) return naechste(i) == null ? new Teil(code, felder) : null;
			if (!erlaubt(mixin.name, i, fest)) return null;
			if (i instanceof FieldInsnNode f && (op == Opcodes.PUTFIELD || op == Opcodes.PUTSTATIC)) {
				FieldNode ziel = f.owner.equals(mixin.name) ? eigene.get(f.name) : null;
				if (ziel == null || ((ziel.access & Opcodes.ACC_STATIC) != 0) != fest || (op == Opcodes.PUTSTATIC) != fest) return null;
				felder.add(f.name);
			}
			code.add(i.clone(Map.of()));
		}
		return null;
	}

	private static AbstractInsnNode assertAbfrage(String mixin, AbstractInsnNode i) {
		if (!(i instanceof LdcInsnNode l) || !(l.cst instanceof Type t) || t.getSort() != Type.OBJECT || !t.getInternalName().equals(mixin)) return null;
		AbstractInsnNode n = naechste(i);
		if (!(n instanceof MethodInsnNode m) || !m.name.equals("desiredAssertionStatus")) return null;
		for (int op : new int[]{Opcodes.IFNE, Opcodes.ICONST_1, Opcodes.GOTO, Opcodes.ICONST_0, Opcodes.PUTSTATIC}) {
			n = naechste(n);
			if (n == null || n.getOpcode() != op) return null;
		}
		return n;
	}

	private static boolean erlaubt(String mixin, AbstractInsnNode i, boolean fest) {
		if (i instanceof JumpInsnNode || i instanceof TableSwitchInsnNode || i instanceof LookupSwitchInsnNode || i instanceof IincInsnNode) return false;
		if (i instanceof VarInsnNode v) return !fest && v.getOpcode() == Opcodes.ALOAD && v.var == 0;
		if (i instanceof MethodInsnNode m) return !m.owner.equals(mixin);
		if (i instanceof TypeInsnNode t) return !t.desc.equals(mixin);
		if (i instanceof LdcInsnNode l) return !(l.cst instanceof Type t && t.getSort() == Type.OBJECT && t.getInternalName().equals(mixin));
		if (i instanceof InvokeDynamicInsnNode d) {
			if (!d.bsm.getOwner().startsWith("java/lang/")) return false;
			for (Object a : d.bsmArgs) if (a instanceof Handle h && h.getOwner().equals(mixin)) return false;
			return !d.desc.contains("L" + mixin + ";");
		}
		int op = i.getOpcode();
		return op != Opcodes.ATHROW && op != Opcodes.MONITORENTER && op != Opcodes.MONITOREXIT && !(op >= Opcodes.IRETURN && op <= Opcodes.ARETURN);
	}

	private static boolean nurHier(ClassNode mixin, Set<String> felder, Iterable<ClassNode> modKlassen) {
		for (ClassNode k : modKlassen) {
			if (k.name.equals(mixin.name)) continue;
			for (MethodNode m : k.methods) {
				for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
					if (i instanceof FieldInsnNode f && f.owner.equals(mixin.name) && felder.contains(f.name)) return false;
				}
			}
		}
		return true;
	}

	private static AbstractInsnNode naechste(AbstractInsnNode i) {
		AbstractInsnNode n = i.getNext();
		while (n != null && n.getOpcode() < 0) n = n.getNext();
		return n;
	}

	static byte[] einbauen(byte[] klasse, List<Startwerte> alle) throws MixinLive.Bedenken {
		ClassNode k = new ClassNode();
		new ClassReader(klasse).accept(k, 0);
		for (Startwerte s : alle) {
			if (s.objekt != null) s.einbauen(k, s.objekt, false);
			if (s.fest != null) s.einbauen(k, s.fest, true);
		}
		ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
		k.accept(w);
		return w.toByteArray();
	}

	private void einbauen(ClassNode k, Teil teil, boolean fest) throws MixinLive.Bedenken {
		if (k.fields.stream().noneMatch(f -> teil.felder.contains(f.name))) return;
		for (AbstractInsnNode i : teil.code) {
			if (i instanceof FieldInsnNode f && f.owner.equals(mixin) && eigene.contains(f.name) && feld(k, f) == null) throw new MixinLive.Bedenken("das neue Feld " + f.name + " heißt im Spiel anders");
		}
		for (FieldNode f : k.fields) if (teil.felder.contains(f.name)) f.access &= ~Opcodes.ACC_FINAL;

		String fertig = "bambus$fertig" + (fest ? "Fest$" : "$") + nummer, frage = "bambus$frage" + (fest ? "Fest$" : "$") + nummer;
		String desc = fest ? "()V" : "(L" + k.name + ";)V";
		for (MethodNode m : k.methods) {
			if (m.name.equals("<clinit>")) continue;
			fragen(k, m, teil, fest, frage, desc);
			if (!fest && m.name.equals("<init>")) schonFertig(k, m, fertig);
		}
		k.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_VOLATILE | Opcodes.ACC_SYNTHETIC | (fest ? Opcodes.ACC_STATIC : 0), fertig, "Z", null, null));

		MethodNode f = methode(frage, desc, 0);
		wennFertig(f, k, fertig, fest);
		if (!fest) f.visitVarInsn(Opcodes.ALOAD, 0);
		f.visitMethodInsn(Opcodes.INVOKESTATIC, k.name, frage + "$setze", desc, false);
		f.visitInsn(Opcodes.RETURN);
		k.methods.add(f);

		MethodNode s = methode(frage + "$setze", desc, Opcodes.ACC_SYNCHRONIZED);
		wennFertig(s, k, fertig, fest);
		for (AbstractInsnNode i : teil.code) {
			AbstractInsnNode neu = i.clone(Map.of());
			if (neu instanceof FieldInsnNode n && n.owner.equals(mixin)) n.owner = k.name;
			s.instructions.add(neu);
		}
		if (!fest) s.visitVarInsn(Opcodes.ALOAD, 0);
		s.visitInsn(Opcodes.ICONST_1);
		s.visitFieldInsn(fest ? Opcodes.PUTSTATIC : Opcodes.PUTFIELD, k.name, fertig, "Z");
		s.visitInsn(Opcodes.RETURN);
		k.methods.add(s);
	}

	private static MethodNode methode(String name, String desc, int dazu) {
		return new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC | dazu, name, desc, null, null);
	}

	private static void wennFertig(MethodNode m, ClassNode k, String fertig, boolean fest) {
		LabelNode weiter = new LabelNode();
		if (!fest) m.visitVarInsn(Opcodes.ALOAD, 0);
		m.visitFieldInsn(fest ? Opcodes.GETSTATIC : Opcodes.GETFIELD, k.name, fertig, "Z");
		m.instructions.add(new JumpInsnNode(Opcodes.IFEQ, weiter));
		m.visitInsn(Opcodes.RETURN);
		m.instructions.add(weiter);
		m.instructions.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
	}

	private static void fragen(ClassNode k, MethodNode m, Teil teil, boolean fest, String frage, String desc) {
		for (AbstractInsnNode i : m.instructions.toArray()) {
			if (!(i instanceof FieldInsnNode f) || !f.owner.equals(k.name) || !teil.felder.contains(f.name)) continue;
			InsnList vor = new InsnList();
			MethodInsnNode ruf = new MethodInsnNode(Opcodes.INVOKESTATIC, k.name, frage, desc, false);
			boolean breit = Type.getType(f.desc).getSize() == 2;
			switch (f.getOpcode()) {
				case Opcodes.GETFIELD -> stapel(vor, ruf, new int[]{Opcodes.DUP}, new int[0]);
				case Opcodes.PUTFIELD -> {
					if (breit) stapel(vor, ruf, new int[]{Opcodes.DUP2_X1, Opcodes.POP2, Opcodes.DUP}, new int[]{Opcodes.DUP_X2, Opcodes.POP});
					else stapel(vor, ruf, new int[]{Opcodes.SWAP, Opcodes.DUP}, new int[]{Opcodes.SWAP});
				}
				default -> vor.add(ruf);
			}
			m.instructions.insertBefore(i, vor);
		}
	}

	private static void stapel(InsnList l, MethodInsnNode ruf, int[] vorher, int[] nachher) {
		for (int op : vorher) l.add(new InsnNode(op));
		l.add(ruf);
		for (int op : nachher) l.add(new InsnNode(op));
	}

	private static void schonFertig(ClassNode k, MethodNode m, String fertig) {
		int angelegt = 0;
		for (AbstractInsnNode i : m.instructions.toArray()) {
			if (i instanceof TypeInsnNode t && t.getOpcode() == Opcodes.NEW && (t.desc.equals(k.superName) || t.desc.equals(k.name))) angelegt++;
			if (!(i instanceof MethodInsnNode c) || c.getOpcode() != Opcodes.INVOKESPECIAL || !c.name.equals("<init>")
					|| !(c.owner.equals(k.superName) || c.owner.equals(k.name))) continue;
			if (angelegt-- > 0) continue;
			if (c.owner.equals(k.name)) return;
			InsnList nach = new InsnList();
			nach.add(new VarInsnNode(Opcodes.ALOAD, 0));
			nach.add(new InsnNode(Opcodes.ICONST_1));
			nach.add(new FieldInsnNode(Opcodes.PUTFIELD, k.name, fertig, "Z"));
			m.instructions.insert(i, nach);
			return;
		}
	}

	private static FieldNode feld(ClassNode k, FieldInsnNode gesucht) {
		for (FieldNode f : k.fields) if (f.name.equals(gesucht.name) && f.desc.equals(gesucht.desc)) return f;
		return null;
	}

	boolean doppelt(Class<?> ziel) {
		for (java.lang.reflect.Field f : ziel.getDeclaredFields()) {
			if (objekt != null && objekt.felder.contains(f.getName()) || fest != null && fest.felder.contains(f.getName())) return true;
		}
		return false;
	}

	void festSetzen(Class<?> ziel) throws ReflectiveOperationException {
		String frage = "bambus$frageFest$" + nummer;
		for (java.lang.reflect.Method m : ziel.getDeclaredMethods()) if (m.getName().equals(frage)) m.invoke(null);
	}
}
