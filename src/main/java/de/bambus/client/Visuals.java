package de.bambus.client;

import de.bambus.client.mixin.LevelWetterAccessor;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;

/** Eigene Zeit, eigenes Wetter, Treffer-Partikel und Low-End-Modus. Alles nur auf deinem Bildschirm. */
public final class Visuals {

	private Visuals() {}

	public static final String[] ZEITEN = {"Normal", "Morgen", "Mittag", "Abend", "Nacht"};
	private static final long[] ZEIT_WERTE = {-1, 0, 6000, 12500, 18000};
	public static final String[] WETTER = {"Normal", "Klar", "Regen", "Gewitter"};

	public static final Einstellbar ZEIT_WETTER = Einstellbar.von("Zeit & Wetter", "zeitwetter",
			() -> List.of(
					Einstellung.Stufe.auswahl("Zeit", ZEITEN, () -> BambusClient.config.zeitModus, w -> BambusClient.config.zeitModus = w, () -> true),
					Einstellung.Stufe.auswahl("Wetter", WETTER, () -> BambusClient.config.wetterModus, w -> BambusClient.config.wetterModus = w, () -> true)),
			Visuals::zeitWetterNormal);

	public static boolean zeitWetterAngepasst() {
		return BambusClient.config.zeitModus > 0 || BambusClient.config.wetterModus > 0;
	}

	public static void zeitWetterNormal() {
		BambusClient.config.zeitModus = 0;
		BambusClient.config.wetterModus = 0;
	}

	/** -1 = Zeit vom Server benutzen. */
	public static long eigeneZeit() {
		int i = BambusClient.config.zeitModus;
		return i > 0 && i < ZEIT_WERTE.length ? ZEIT_WERTE[i] : -1;
	}

	public static void tick(Minecraft mc) {
		int w = BambusClient.config.wetterModus;
		if (mc.level == null || w <= 0) {
			return;
		}
		float regen = w == 1 ? 0f : 1f;
		float gewitter = w == 3 ? 1f : 0f;
		LevelWetterAccessor a = (LevelWetterAccessor) mc.level;
		a.bambus$setRegen(regen);
		a.bambus$setRegenAlt(regen);
		a.bambus$setGewitter(gewitter);
		a.bambus$setGewitterAlt(gewitter);
	}

	/** Zusätzliche Funken beim Treffen. */
	public static void trefferPartikel(LivingEntity ziel) {
		Minecraft mc = Minecraft.getInstance();
		if (!BambusClient.config.trefferPartikel || mc.level == null) {
			return;
		}
		double x = ziel.getX(), y = ziel.getY() + ziel.getBbHeight() * 0.6, z = ziel.getZ();
		for (int i = 0; i < 12; i++) {
			double vx = (Math.random() - 0.5) * 0.6, vy = Math.random() * 0.4, vz = (Math.random() - 0.5) * 0.6;
			mc.level.addParticle(i % 3 == 0 ? ParticleTypes.ENCHANTED_HIT : ParticleTypes.CRIT, x, y, z, vx, vy, vz);
		}
	}

	// ---------------------------------------------------------------- Low-End-Modus

	/**
	 * Länge der gemerkten Werte: Sichtweite, Simulation, Biom-Übergang, Mipmaps, Wolken, Kreaturen-Sichtweite (seit
	 * jeher, 6 Werte), dann Partikel, Schatten, weiches Licht, durchsichtiges Laub, Transparenz, Wetter-Radius, Texturfilter.
	 */
	private static final int ALT_ALLES = 13;

	/**
	 * Schaltet sparsame Grafik an (alte Werte werden gemerkt und beim Ausschalten zurückgesetzt). Weg fällt,
	 * was viel Leistung kostet und beim Spielen kaum auffällt: Sichtweite und Wolken, aber auch Partikel,
	 * Schatten unter Kreaturen, weiches Licht, durchsichtiges Laub, teure Transparenz und Texturfilter.
	 */
	public static void lowEnd(Minecraft mc, boolean an) {
		BambusConfig c = BambusClient.config;
		Options o = mc.options;
		if (an && c.lowEndAlt == null) {
			c.lowEndAlt = new int[]{o.renderDistance().get(), o.simulationDistance().get(), o.biomeBlendRadius().get(),
					o.mipmapLevels().get(), o.cloudStatus().get().ordinal(), (int) Math.round(o.entityDistanceScaling().get() * 100)};
			o.renderDistance().set(Math.min(o.renderDistance().get(), 6));
			o.simulationDistance().set(5);
			o.biomeBlendRadius().set(0);
			o.mipmapLevels().set(0);
			o.cloudStatus().set(CloudStatus.OFF);
			o.entityDistanceScaling().set(0.75);
			erweitern(o, c);
		} else if (an && c.lowEndAlt.length < ALT_ALLES) {
			erweitern(o, c);   // mit einer älteren Version eingeschaltet: die neuen Sparwerte nachziehen
		} else if (!an && c.lowEndAlt != null) {
			int[] a = c.lowEndAlt;
			o.renderDistance().set(a[0]);
			o.simulationDistance().set(a[1]);
			o.biomeBlendRadius().set(a[2]);
			o.mipmapLevels().set(a[3]);
			o.cloudStatus().set(wert(CloudStatus.values(), a[4]));
			o.entityDistanceScaling().set(a[5] / 100.0);
			if (a.length >= ALT_ALLES) {
				o.particles().set(wert(ParticleStatus.values(), a[6]));
				o.entityShadows().set(a[7] != 0);
				o.ambientOcclusion().set(a[8] != 0);
				o.cutoutLeaves().set(a[9] != 0);
				o.improvedTransparency().set(a[10] != 0);
				o.weatherRadius().set(a[11]);
				o.textureFiltering().set(wert(TextureFilteringMethod.values(), a[12]));
			}
			c.lowEndAlt = null;
		}
		c.lowEnd = an;
		o.save();
		c.speichern();   // die gemerkten Werte sofort sichern – sonst gingen sie bei einem Absturz verloren
	}

	/** Merkt die übrigen Grafikwerte und schaltet sie sparsam. */
	private static void erweitern(Options o, BambusConfig c) {
		int[] a = java.util.Arrays.copyOf(c.lowEndAlt, ALT_ALLES);
		a[6] = o.particles().get().ordinal();
		a[7] = o.entityShadows().get() ? 1 : 0;
		a[8] = o.ambientOcclusion().get() ? 1 : 0;
		a[9] = o.cutoutLeaves().get() ? 1 : 0;
		a[10] = o.improvedTransparency().get() ? 1 : 0;
		a[11] = o.weatherRadius().get();
		a[12] = o.textureFiltering().get().ordinal();
		c.lowEndAlt = a;
		o.particles().set(ParticleStatus.MINIMAL);
		o.entityShadows().set(false);
		o.ambientOcclusion().set(false);
		o.cutoutLeaves().set(false);
		o.improvedTransparency().set(false);
		o.weatherRadius().set(3);
		o.textureFiltering().set(TextureFilteringMethod.NONE);
	}

	private static <T> T wert(T[] werte, int i) {
		return werte[Math.max(0, Math.min(werte.length - 1, i))];
	}
}
