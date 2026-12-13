package de.bambus.client.mods;

import de.bambus.client.BambusClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Öffnet die eingebauten Spiel-Register kurz für neue Einträge – für Mods, die im Hauptmenü nachgeladen werden.
 *
 * <p>Minecraft schließt seine Register (Blöcke, Items, Kreaturen …) beim Start ab. Solange keine Welt läuft,
 * hängt aber noch nichts an ihnen fest: Bambus hebt die Sperre auf, lässt die Mod ihre Inhalte eintragen und
 * schließt danach wieder ab – so, wie es der Spielstart getan hätte. Die Nummern neuer Einträge kommen hinten
 * dran, an den vorhandenen ändert sich nichts. Fabric API hält dabei Blockzustände und Block-Items von selbst
 * aktuell; Kreativ-Tabs und die Debug-Welt baut Bambus danach neu auf.</p>
 */
final class OffeneRegister implements AutoCloseable {

	private static final String REGISTER = "net.minecraft.class_2370";

	private final List<MappedRegistry<?>> offen = new ArrayList<>();
	private final List<MappedRegistry<?>> mitHaltern = new ArrayList<>();
	private final Field gesperrt, halter;
	private final Method tagsBinden;

	private OffeneRegister() throws ReflectiveOperationException {
		gesperrt = feld("field_36463", "Z", "frozen");
		halter = feld("field_40584", "Ljava/util/Map;", "unregisteredIntrusiveHolders");
		tagsBinden = methode("method_62692", "()V", "refreshTagsInHolders");
	}

	/** Hebt die Sperre aller eingebauten Register auf. Schlägt etwas fehl, bleibt alles abgeschlossen. */
	static OffeneRegister oeffnen() throws ReflectiveOperationException {
		OffeneRegister o = new OffeneRegister();
		Field art = typFeld();
		Object intrusiv = art.get(BuiltInRegistries.BLOCK.listElements().findFirst().orElseThrow());   // Blöcke melden sich immer früh an
		List<Registry<?>> alle = new ArrayList<>();
		alle.add(BuiltInRegistries.REGISTRY);
		BuiltInRegistries.REGISTRY.forEach(alle::add);
		try {
			for (Registry<?> r : alle) {
				if (!(r instanceof MappedRegistry<?> m) || !o.gesperrt.getBoolean(m)) continue;
				// Blöcke, Items & Co. melden sich schon beim Erzeugen an – dafür braucht das Register seine Warteliste zurück
				boolean frueh = m.listElements().findFirst().map(h -> {
					try {
						return art.get(h) == intrusiv;
					} catch (IllegalAccessException e) {
						return false;
					}
				}).orElse(false);
				o.offen.add(m);
				o.gesperrt.setBoolean(m, false);
				if (frueh) {
					o.halter.set(m, new IdentityHashMap<>());
					o.mitHaltern.add(m);
				}
			}
		} catch (Throwable t) {
			o.close();
			throw t;
		}
		return o;
	}

	/** Schließt alle geöffneten Register wieder ab und bringt abhängige Listen auf den neuen Stand. */
	@Override
	public void close() {
		for (MappedRegistry<?> m : offen) {
			try {
				if (mitHaltern.contains(m)) {
					Map<?, ?> rest = (Map<?, ?>) halter.get(m);
					if (rest != null && !rest.isEmpty()) {
						BambusClient.LOGGER.warn("[Bambus] {} angelegte, aber nie eingetragene Einträge in {} verworfen", rest.size(), m.key().identifier());
					}
					halter.set(m, null);
				}
				gesperrt.setBoolean(m, true);
				tagsBinden.invoke(m);
			} catch (Throwable t) {
				BambusClient.LOGGER.warn("[Bambus] Register {} ließ sich nicht sauber abschließen", m.key().identifier(), t);
			}
		}
		offen.clear();
		danach();
	}

	/** Was beim Spielstart nach dem Abschließen passiert wäre. */
	private static void danach() {
		try {
			// Kreativ-Inventar: neue Tabs einsortieren (Fabric verteilt sie dabei auf Seiten), Inhalte neu aufbauen
			CreativeModeTabs.validate();
			for (Field f : CreativeModeTabs.class.getDeclaredFields()) {
				if (Modifier.isStatic(f.getModifiers()) && f.getType() == CreativeModeTab.ItemDisplayParameters.class) {
					f.setAccessible(true);
					f.set(null, null);
				}
			}
		} catch (Throwable t) {
			BambusClient.LOGGER.warn("[Bambus] Kreativ-Tabs nicht neu aufgebaut", t);
		}
		try {
			Class.forName("net.fabricmc.fabric.impl.registry.sync.trackers.vanilla.BlockInitTracker").getMethod("postFreeze").invoke(null);
		} catch (Throwable ignoriert) {
			// nur für die Debug-Welt
		}
	}

	// ================================================================ Felder finden

	/** Feld von MappedRegistry – über die Fabric-Zwischennamen, wenn das Spiel mit ihnen läuft. */
	private static Field feld(String zwischen, String beschreibung, String name) throws NoSuchFieldException {
		for (String n : namen(zwischen, beschreibung, name, true)) {
			try {
				Field f = MappedRegistry.class.getDeclaredField(n);
				f.setAccessible(true);
				return f;
			} catch (NoSuchFieldException weiter) {
				// nächster Name
			}
		}
		throw new NoSuchFieldException(name);
	}

	private static Method methode(String zwischen, String beschreibung, String name) throws NoSuchMethodException {
		for (String n : namen(zwischen, beschreibung, name, false)) {
			try {
				Method m = MappedRegistry.class.getDeclaredMethod(n);
				m.setAccessible(true);
				return m;
			} catch (NoSuchMethodException weiter) {
				// nächster Name
			}
		}
		throw new NoSuchMethodException(name);
	}

	private static List<String> namen(String zwischen, String beschreibung, String name, boolean feld) {
		List<String> l = new ArrayList<>();
		try {
			var m = FabricLoader.getInstance().getMappingResolver();
			l.add(feld ? m.mapFieldName("intermediary", REGISTER, zwischen, beschreibung) : m.mapMethodName("intermediary", REGISTER, zwischen, beschreibung));
		} catch (Throwable ohneZwischennamen) {
			// Spielversion ohne Zwischennamen
		}
		l.add(name);
		return l;
	}

	/** Das Feld eines Eintrags, das sagt, ob er sich schon beim Erzeugen angemeldet hat. */
	private static Field typFeld() throws NoSuchFieldException {
		for (Field f : Holder.Reference.class.getDeclaredFields()) {
			if (f.getType().isEnum()) {
				f.setAccessible(true);
				return f;
			}
		}
		throw new NoSuchFieldException("type");
	}
}
