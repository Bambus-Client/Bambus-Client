package de.bambus.client.vulkan;

import com.mojang.blaze3d.vertex.BufferBuilder;
import de.bambus.client.vulkan.paket.Paket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.FluidState;
import org.lwjgl.system.MemoryUtil;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

public final class VkArten {

	public interface Zaehler {

		int bambus$ecken();

		long bambus$letzteEcke();
	}

	private static final int LICHT = 24;

	public static final ThreadLocal<Schreiber> LAUFEND = new ThreadLocal<>();
	private final Map<BlockState, Integer> bloecke = new IdentityHashMap<>();

	VkArten(Paket paket) {
		paket.liesEigenschaften("block.properties").forEach((name, liste) -> {
			if (!name.startsWith("block.")) return;
			try {
				int nummer = Integer.parseInt(name.substring(6).strip());
				for (String s : liste.split("\\s+")) if (!s.isBlank()) merke(s, nummer);
			} catch (NumberFormatException ignoriert) {
			}
		});
	}

	static Map<String, Integer> dinge(Paket paket) {
		Map<String, Integer> aus = new HashMap<>();
		paket.liesEigenschaften("item.properties").forEach((name, liste) -> {
			if (!name.startsWith("item.")) return;
			try {
				int nummer = Integer.parseInt(name.substring(5).strip());
				for (String s : liste.split("\\s+")) if (!s.isBlank()) aus.putIfAbsent(s.contains(":") ? s : "minecraft:" + s, nummer);
			} catch (NumberFormatException ignoriert) {
			}
		});
		return aus;
	}

	private void merke(String s, int nummer) {
		String[] t = s.split(":");
		boolean mitRaum = t.length > 1 && !t[1].contains("=");
		Identifier id = Identifier.tryParse(mitRaum ? t[0] + ":" + t[1] : "minecraft:" + t[0]);
		if (id == null) return;
		Block block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
		if (block == null) return;
		for (BlockState zustand : block.getStateDefinition().getPossibleStates()) {
			if (passt(zustand, t, mitRaum ? 2 : 1)) bloecke.putIfAbsent(zustand, nummer);
		}
	}

	private static boolean passt(BlockState zustand, String[] teile, int ab) {
		for (int i = ab; i < teile.length; i++) {
			String[] p = teile[i].split("=", 2);
			Property<?> art = zustand.getBlock().getStateDefinition().getProperty(p[0]);
			if (p.length < 2 || art == null) return false;
			boolean gleich = false;
			for (String w : p[1].split(",")) gleich |= w.equals(wert(zustand, art));
			if (!gleich) return false;
		}
		return true;
	}

	private static <T extends Comparable<T>> String wert(BlockState zustand, Property<T> art) {
		return art.getName(zustand.getValue(art));
	}

	private int nummer(BlockState zustand) {
		Integer n = bloecke.get(zustand);
		return n == null ? -1 : n;
	}

	public static final class Schreiber {

		private final VkArten arten;
		private final Map<BufferBuilder, Integer> bisher = new IdentityHashMap<>();
		private BufferBuilder fluessig;
		private int block = -1, fluid = -1;

		private Schreiber(VkArten arten) {
			this.arten = arten;
		}

		public void beginne(BlockState zustand) {
			schreibe();
			fluessig = null;
			block = arten.nummer(zustand);
			FluidState f = zustand.getFluidState();
			fluid = f.isEmpty() ? -1 : arten.nummer(f.createLegacyBlock());
		}

		public void fluessig(BufferBuilder ziel) {
			fluessig = ziel;
			schreibe(ziel, fluid);
		}

		public void benutzt(BufferBuilder ziel) {
			bisher.putIfAbsent(ziel, 0);
		}

		public void schreibe() {
			for (BufferBuilder b : bisher.keySet()) schreibe(b, b == fluessig && block < 0 ? fluid : block);
		}

		private void schreibe(BufferBuilder ziel, int nummer) {
			Zaehler z = (Zaehler) ziel;
			int ecken = z.bambus$ecken(), neu = ecken - bisher.getOrDefault(ziel, 0);
			if (neu <= 0) return;
			bisher.put(ziel, ecken);
			int n = nummer + 1 & 0xffff;
			if (n == 0) return;
			long letzte = z.bambus$letzteEcke();
			for (int i = 0; i < neu; i++) {
				long licht = letzte - (long) i * VkSeiten.ECKE + LICHT;
				MemoryUtil.memPutByte(licht + 1, (byte) n);
				MemoryUtil.memPutByte(licht + 3, (byte) (n >> 8));
			}
		}
	}

	public Schreiber schreiber() {
		return new Schreiber(this);
	}
}
