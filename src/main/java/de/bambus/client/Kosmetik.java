package de.bambus.client;

import de.bambus.client.render.OutfitZustand;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.ClientAsset;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public final class Kosmetik {

	private Kosmetik() {}

	public record Cape(String id, String name, int farbe) {}

	public record Fluegel(String id, String name, int farbe) {}

	public record FluegelForm(float[][] kante, float knochenBis, float dicke, int knochenHell, int knochenDunkel,
							  boolean leuchtet, float tempo) {}

	private static final Map<String, FluegelForm> FORMEN = Map.ofEntries(
			Map.entry("engel", new FluegelForm(new float[][]{{0, 47}, {10, 32}, {24, 17}, {40, 8}, {58, 4}, {76, 5}, {92, 11}},
					92, 1.8f, 0xFFFFFFFF, 0xFF9FB1D3, false, 1)),
			Map.entry("drache", new FluegelForm(new float[][]{{0, 38}, {12, 26}, {26, 13}, {38, 6}, {127, 15}},
					126, 1.2f, 0xFFCFC4D6, 0xFF544A5E, false, 0.75f)),
			Map.entry("cyber", new FluegelForm(new float[][]{{0, 38}, {14, 24}, {30, 11}, {78, 8}},
					78, 1.2f, 0xFF93A5BA, 0xFF333E4D, true, 1.1f)),
			Map.entry("schmetterling", new FluegelForm(new float[][]{{0, 38}, {30, 22}, {60, 11}, {100, 6}},
					0, 0, 0xFF3A2A1A, 0xFF120C08, false, 1.7f)),
			Map.entry("phoenix", new FluegelForm(new float[][]{{0, 40}, {30, 27}, {70, 22}, {127, 20}},
					0, 0, 0xFFFFFAD7, 0xFFEB5F0F, true, 1.15f)),
			Map.entry("seraph", new FluegelForm(new float[][]{{0, 32}, {40, 27}, {84, 25}, {127, 30}},
					0, 0, 0xFFFFF0A8, 0xFFB9811F, false, 0.85f)),
			Map.entry("nachtschwinge", new FluegelForm(new float[][]{{0, 30}, {12, 15}, {28, 6}, {48, 3}, {76, 6}, {96, 13}},
					96, 1.8f, 0xFF4B2C7D, 0xFF110A20, false, 0.9f)),
			Map.entry("kristall", new FluegelForm(new float[][]{{0, 36}, {127, 24}},
					0, 0, 0xFFFFFFFF, 0xFF3A7FB8, true, 0.8f)),
			Map.entry("aurora", new FluegelForm(new float[][]{{0, 36}, {127, 28}},
					0, 0, 0xFFC9FFF0, 0xFF1B6F8A, true, 0.6f)),
			Map.entry("sakura", new FluegelForm(new float[][]{{0, 34}, {14, 23}, {34, 14}, {60, 8}, {88, 6}, {114, 9}},
					110, 1.2f, 0xFFA56A4C, 0xFF4B2A20, false, 0.8f)),
			Map.entry("bambus", new FluegelForm(new float[][]{{0, 38}, {40, 26}, {127, 9}},
					0, 0, 0xFFAACD5F, 0xFF325816, false, 0.9f))
	);

	public static FluegelForm fluegelForm(String id) {
		return istEigen(id) ? null : FORMEN.get(id);
	}

	private static final Set<String> LEUCHTENDE_FLUEGEL = Set.of("phoenix_classic", "fee");

	public static boolean fluegelLeuchtet(String id) {
		return LEUCHTENDE_FLUEGEL.contains(id);
	}

	private static final Map<String, Float> FLUEGEL_GROESSE = Map.of(
			"engel_classic", 1.45f, "drache_classic", 1.45f, "fee", 1.35f, "phoenix_classic", 1.45f);

	public static float fluegelGroesse(String id) {
		return FLUEGEL_GROESSE.getOrDefault(id, 1f);
	}

	public static Identifier fluegelBlock(String id) {
		return Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "textures/fluegel/" + id + "_block.png");
	}

	public static Identifier fluegelEbene(String id, String ebene) {
		return Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "textures/fluegel/" + id + "_" + ebene + ".png");
	}

	private static final Map<String, float[]> CAPE_ANIMATION = Map.ofEntries(
			Map.entry("bambus", new float[]{0, -14, 0.9f}),
			Map.entry("neon", new float[]{0, 60, 0.8f}),
			Map.entry("cyber", new float[]{0, 45, 0.75f}),
			Map.entry("galaxie", new float[]{6, 0, 0.9f}),
			Map.entry("sunset", new float[]{8, 0, 0.9f}),
			Map.entry("matrix", new float[]{0, 90, 0.95f}),
			Map.entry("polarlicht", new float[]{16, 0, 0.75f}),
			Map.entry("glut", new float[]{0, -46, 0.85f}),
			Map.entry("gold", new float[]{4, -10, 0.9f}),
			Map.entry("eis", new float[]{5, 22, 0.9f}),
			Map.entry("prisma", new float[]{0, 26, 0.8f})
	);

	public static float[] capeAnimation(String id) {
		return istEigen(id) ? null : CAPE_ANIMATION.get(id);
	}

	public static Identifier capeAnimBild(String id) {
		return Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "textures/cape/" + id + "_anim.png");
	}

	public record Outfit(String cape, String fluegel, String hut) {

		public static final Outfit NICHTS = new Outfit(AUS, AUS, AUS);

		public static Outfit eigenes() {
			BambusConfig c = BambusClient.config;
			return new Outfit(c.capeAn ? c.capeDesign : AUS, c.fluegel, c.hut);
		}

		public Outfit mit(Garderobe.Art art, String id) {
			return switch (art) {
				case CAPES -> new Outfit(id, fluegel, hut);
				case FLUEGEL -> new Outfit(cape, id, hut);
				case HUETE -> new Outfit(cape, fluegel, id);
				default -> this;
			};
		}
	}

	public static Outfit outfit(AvatarRenderState zustand) {
		Outfit o = zustand instanceof OutfitZustand z ? z.bambus$outfit() : null;
		return o != null ? o : Outfit.eigenes();
	}

	public static String capeId(Outfit o) {
		String id = o.cape();
		if (id == null || AUS.equals(id)) {
			return null;
		}
		if (istEigen(id)) {
			return EigeneKosmetik.cape(id) != null ? id : null;
		}
		return CAPES.stream().anyMatch(k -> k.id().equals(id)) ? id : CAPES.get(0).id();
	}

	public record Partikel(String id, String name, int farbe, SimpleParticleType typ, boolean ueberKopf) {}

	public record Hut(String id, String name, int farbe) {}

	public record Effekt(String id, String name, int farbe, SimpleParticleType typ) {}

	public static final String AUS = "aus";

	public static final List<Hut> HUETE = List.of(
			new Hut("krone", "Krone", 0xFFFFD54A),
			new Hut("zylinder", "Zylinder", 0xFF3DFF8A),
			new Hut("heiligenschein", "Heiligenschein", 0xFFFFF3A0),
			new Hut("hoerner", "Hörner", 0xFFFF4D6D),
			new Hut("katzenohren", "Katzenohren", 0xFFFF9BD6),
			new Hut("partyhut", "Partyhut", 0xFFB06BFF),
			new Hut("bandana", "Bandana", 0xFFFF2BD6),
			new Hut("visier", "Neon-Visier", 0xFF00E5FF)
	);

	public static final List<Effekt> KILL_EFFEKTE = List.of(
			new Effekt("blitz", "Neon-Blitz", 0xFF00E5FF, ParticleTypes.ELECTRIC_SPARK),
			new Effekt("feuerwerk", "Feuerwerk", 0xFFFFD54A, ParticleTypes.FIREWORK),
			new Effekt("seelen", "Seelen", 0xFF00E5FF, ParticleTypes.SOUL),
			new Effekt("flammen", "Flammen", 0xFFFF8A3D, ParticleTypes.FLAME),
			new Effekt("herzen", "Herzen", 0xFFFF4D6D, ParticleTypes.HEART),
			new Effekt("totem", "Totem", 0xFF3DFF8A, ParticleTypes.TOTEM_OF_UNDYING)
	);

	public static final List<Effekt> SPUREN = List.of(
			new Effekt("funken", "Neon-Funken", 0xFF00E5FF, ParticleTypes.ELECTRIC_SPARK),
			new Effekt("glitzer", "Sternenstaub", 0xFFFFFFFF, ParticleTypes.END_ROD),
			new Effekt("flammen", "Flammen", 0xFFFF8A3D, ParticleTypes.FLAME),
			new Effekt("seelen", "Seelenfeuer", 0xFF00E5FF, ParticleTypes.SOUL_FIRE_FLAME),
			new Effekt("noten", "Musik", 0xFF3DFF8A, ParticleTypes.NOTE),
			new Effekt("magie", "Magie", 0xFFB06BFF, ParticleTypes.WITCH),
			new Effekt("herzen", "Herzen", 0xFFFF4D6D, ParticleTypes.HEART)
	);

	public static Hut hut(Outfit o) {
		String id = o.hut();
		return HUETE.stream().filter(h -> h.id().equals(id)).findFirst().orElse(null);
	}

	public static Effekt effekt(List<Effekt> liste, String id) {
		return liste.stream().filter(e -> e.id().equals(id)).findFirst().orElse(null);
	}

	public static void killEffekt(net.minecraft.world.entity.LivingEntity opfer) {
		Minecraft mc = Minecraft.getInstance();
		Effekt e = effekt(KILL_EFFEKTE, BambusClient.config.killEffekt);
		if (e == null || mc.level == null) {
			return;
		}
		double x = opfer.getX(), y = opfer.getY(), z = opfer.getZ();
		for (int i = 0; i < 40; i++) {
			double w = i * Math.PI * 2 / 40;
			mc.level.addParticle(e.typ(), x + Math.cos(w) * 0.4, y + 0.15, z + Math.sin(w) * 0.4,
					Math.cos(w) * 0.32, 0.01, Math.sin(w) * 0.32);
		}
		for (int i = 0; i < 48; i++) {
			double h = i / 48.0;
			for (int strang = 0; strang < 2; strang++) {
				double w = h * Math.PI * 5 + strang * Math.PI;
				double r = 0.65 - h * 0.35;
				mc.level.addParticle(e.typ(), x + Math.cos(w) * r, y + h * 2.4, z + Math.sin(w) * r, 0, 0.02, 0);
			}
		}
		for (int i = 0; i < 24; i++) {
			double w = ZUFALL.nextDouble() * Math.PI * 2, v = 0.1 + ZUFALL.nextDouble() * 0.2;
			mc.level.addParticle(e.typ(), x, y + 1.0, z, Math.cos(w) * v, (ZUFALL.nextDouble() - 0.3) * 0.3, Math.sin(w) * v);
		}
		if (e.id().equals("blitz") || e.id().equals("seelen")) {
			for (int i = 0; i < 40; i++) {
				mc.level.addParticle(e.typ(), x + (ZUFALL.nextDouble() - 0.5) * 0.2, y + i * 0.12, z + (ZUFALL.nextDouble() - 0.5) * 0.2,
						0, 0.04, 0);
			}
		}
	}

	private static void spuren(Minecraft mc) {
		Effekt e = effekt(SPUREN, BambusClient.config.spur);
		if (e == null || mc.level == null || mc.player == null) {
			return;
		}
		for (net.minecraft.world.entity.Entity ent : mc.level.entitiesForRendering()) {
			if (ent instanceof net.minecraft.world.entity.projectile.Projectile pr && pr.getOwner() == mc.player
					&& pr.getDeltaMovement().lengthSqr() > 0.01) {
				net.minecraft.world.phys.Vec3 v = pr.getDeltaMovement().normalize();
				net.minecraft.world.phys.Vec3 a = Math.abs(v.y) < 0.9 ? v.cross(new net.minecraft.world.phys.Vec3(0, 1, 0)).normalize()
						: v.cross(new net.minecraft.world.phys.Vec3(1, 0, 0)).normalize();
				net.minecraft.world.phys.Vec3 b = v.cross(a);
				double w = pr.tickCount * 0.9;
				for (int strang = 0; strang < 2; strang++) {
					double ww = w + strang * Math.PI;
					double ox = (a.x * Math.cos(ww) + b.x * Math.sin(ww)) * 0.18;
					double oy = (a.y * Math.cos(ww) + b.y * Math.sin(ww)) * 0.18;
					double oz = (a.z * Math.cos(ww) + b.z * Math.sin(ww)) * 0.18;
					mc.level.addParticle(e.typ(), pr.getX() + ox, pr.getY() + oy, pr.getZ() + oz, 0, 0, 0);
				}
			}
		}
	}

	public static final List<Cape> CAPES = List.of(
			new Cape("bambus", "Bambus", 0xFF3DFF8A),
			new Cape("neon", "Neon-Platine", 0xFF3DFF8A),
			new Cape("cyber", "Cyber", 0xFF00E5FF),
			new Cape("galaxie", "Galaxie", 0xFFB06BFF),
			new Cape("sunset", "Synthwave", 0xFFFF2BD6),
			new Cape("matrix", "Matrix", 0xFF39FF14),
			new Cape("polarlicht", "Polarlicht", 0xFF5AFFC0),
			new Cape("glut", "Glut", 0xFFFF8A3D),
			new Cape("gold", "Goldhalm", 0xFFFFC846),
			new Cape("eis", "Eiskristall", 0xFFAEEBFF),
			new Cape("prisma", "Lichtkristall", 0xFFB06BFF)
	);

	public static final List<Fluegel> FLUEGEL = List.of(
			new Fluegel("engel", "Engel", 0xFF00E5FF),
			new Fluegel("drache", "Drache", 0xFFFF2BD6),
			new Fluegel("cyber", "Cyber", 0xFF3DFF8A),
			new Fluegel("schmetterling", "Schmetterling", 0xFFFFD54A),
			new Fluegel("phoenix", "Phönix", 0xFFFF8A3D),
			new Fluegel("seraph", "Seraph", 0xFFFFC846),
			new Fluegel("nachtschwinge", "Nachtschwinge", 0xFFB040FF),
			new Fluegel("kristall", "Kristall", 0xFF5AE6FF),
			new Fluegel("aurora", "Aurora", 0xFF3DFFC8),
			new Fluegel("sakura", "Sakura", 0xFFFF8CC0),
			new Fluegel("bambus", "Bambus", 0xFF7BD65C),
			new Fluegel("engel_classic", "Engel Classic", 0xFFE6ECF5),
			new Fluegel("drache_classic", "Drache Classic", 0xFFC0303C),
			new Fluegel("fee", "Fee", 0xFF8A6BFF),
			new Fluegel("phoenix_classic", "Phönix Classic", 0xFFFFB03D)
	);

	public static List<Cape> alleCapes() {
		List<Cape> alle = new ArrayList<>(CAPES);
		for (EigeneKosmetik.Eintrag e : EigeneKosmetik.capes()) {
			alle.add(new Cape(e.id(), e.name(), e.farbe()));
		}
		return alle;
	}

	public static List<Fluegel> alleFluegel() {
		List<Fluegel> alle = new ArrayList<>(FLUEGEL);
		for (EigeneKosmetik.Eintrag e : EigeneKosmetik.fluegel()) {
			alle.add(new Fluegel(e.id(), e.name(), e.farbe()));
		}
		return alle;
	}

	public static boolean istEigen(String id) {
		return id != null && id.startsWith(EigeneKosmetik.PRAEFIX);
	}

	public static final List<Partikel> PARTIKEL = List.of(
			new Partikel("funken", "Neon-Funken", 0xFF00E5FF, ParticleTypes.ELECTRIC_SPARK, false),
			new Partikel("glitzer", "Sternenstaub", 0xFFFFFFFF, ParticleTypes.END_ROD, false),
			new Partikel("herzen", "Herzen", 0xFFFF4D6D, ParticleTypes.HEART, true),
			new Partikel("noten", "Musik", 0xFF3DFF8A, ParticleTypes.NOTE, true),
			new Partikel("seelen", "Seelenfeuer", 0xFF00E5FF, ParticleTypes.SOUL_FIRE_FLAME, false),
			new Partikel("kirsche", "Kirschblüten", 0xFFFF9BD6, ParticleTypes.CHERRY_LEAVES, true),
			new Partikel("magie", "Magie", 0xFFB06BFF, ParticleTypes.ENCHANT, false),
			new Partikel("flammen", "Flammen", 0xFFFF8A3D, ParticleTypes.FLAME, false),
			new Partikel("komet", "Kometen", 0xFFFFFFFF, ParticleTypes.FIREWORK, false),
			new Partikel("zauber", "Drachenatem", 0xFFB06BFF, ParticleTypes.REVERSE_PORTAL, false)
	);

	private static final Map<String, ClientAsset.Texture> TEXTUREN = new HashMap<>();
	private static final Random ZUFALL = new Random();

	public static Identifier capeBild(String id) {
		if (istEigen(id)) {
			EigeneKosmetik.Eintrag e = EigeneKosmetik.cape(id);
			return e != null ? e.bild() : capeBild("bambus");
		}
		return Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "textures/cape/" + id + ".png");
	}

	public static ClientAsset.Texture gewaehltesCape() {
		BambusConfig c = BambusClient.config;
		if (!c.capeAn || c.capeDesign == null || AUS.equals(c.capeDesign)) {
			return null;
		}
		if (istEigen(c.capeDesign)) {
			EigeneKosmetik.Eintrag e = EigeneKosmetik.cape(c.capeDesign);
			if (e == null) {
				return null;
			}
			return new ClientAsset.ResourceTexture(e.bild(), e.bild());
		}
		Cape cape = CAPES.stream().filter(k -> k.id().equals(c.capeDesign)).findFirst().orElse(CAPES.get(0));
		return TEXTUREN.computeIfAbsent(cape.id(), id -> new ClientAsset.ResourceTexture(
				Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "cape/" + id), capeBild(id)));
	}

	public static Identifier fluegelBild(String id) {
		if (istEigen(id)) {
			EigeneKosmetik.Eintrag e = EigeneKosmetik.fluegel(id);
			return e != null ? e.bild() : fluegelBild("engel");
		}
		return Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "textures/fluegel/" + id + ".png");
	}

	public static Fluegel fluegel(Outfit o) {
		String id = o.fluegel();
		if (id == null || AUS.equals(id)) {
			return null;
		}
		return alleFluegel().stream().filter(f -> f.id().equals(id)).findFirst().orElse(null);
	}

	public static Partikel gewaehltePartikel() {
		String id = BambusClient.config.partikel;
		if (id == null || AUS.equals(id)) {
			return null;
		}
		return PARTIKEL.stream().filter(p -> p.id().equals(id)).findFirst().orElse(null);
	}

	public static void tick(Minecraft mc) {
		if (!mc.isPaused()) {
			spuren(mc);
		}
		LocalPlayer p = mc.player;
		Partikel art = gewaehltePartikel();
		if (art == null || p == null || mc.level == null || p.isInvisible() || mc.isPaused()) {
			return;
		}
		double w = p.tickCount * 0.35;
		if (art.ueberKopf()) {
			if (p.tickCount % 2 != 0) {
				return;
			}
			double r = 0.45;
			mc.level.addParticle(art.typ(), p.getX() + Math.cos(w) * r, p.getY() + 2.15, p.getZ() + Math.sin(w) * r, 0, 0.0, 0);
		} else {
			double r = 0.75;
			double h = 0.9 + Math.sin(p.tickCount * 0.08) * 0.5;
			for (int strang = 0; strang < 2; strang++) {
				double ww = w + strang * Math.PI;
				mc.level.addParticle(art.typ(), p.getX() + Math.cos(ww) * r, p.getY() + h, p.getZ() + Math.sin(ww) * r,
						0, 0.01, 0);
			}
		}
	}
}
