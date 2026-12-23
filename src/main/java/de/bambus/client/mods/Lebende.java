package de.bambus.client.mods;

import java.lang.management.ManagementFactory;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import javax.management.ObjectName;

/**
 * Welche Klassen gerade Objekte im Speicher haben – gezählt von Java selbst.
 *
 * <p>Neue Felder und Konstruktor-Einhänger einer Mod fehlen nur Objekten, die es beim Einbauen schon gibt. Hat eine
 * Klasse gerade keines (im Hauptmenü etwa Welt, Server, Chunks und die meisten Bildschirme), entsteht jedes
 * spätere schon mit der Mod – genau wie nach einem Neustart.</p>
 */
final class Lebende {

	/** So lange gilt eine Zählung beim Prüfen mehrerer Mods (jede hält das Spiel für einen Moment an). */
	private static final long GUELTIG_MS = 3000;
	private static Lebende letzte;
	private static long gezaehlt;

	private final Set<String> namen;   // null = Java konnte nicht zählen
	private final Class<?>[] geladen;

	private Lebende(Set<String> namen, Class<?>[] geladen) {
		this.namen = namen;
		this.geladen = geladen;
	}

	/** Neu zählen – für den Moment des Einbauens. */
	static synchronized Lebende jetzt() {
		Lebende l;
		try {
			// Räumt vorher auf: Übrig bleibt nur, was wirklich noch jemand benutzt
			String liste = (String) ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName("com.sun.management:type=DiagnosticCommand"),
					"gcClassHistogram", new Object[]{new String[0]}, new String[]{String[].class.getName()});
			Set<String> namen = new HashSet<>();
			for (String zeile : liste.split("\n")) {   // „  12:   345   6789  net.minecraft.class_1937 (modul)“
				String[] s = zeile.trim().split("\\s+");
				if (s.length >= 4 && s[0].endsWith(":")) namen.add(s[3]);
			}
			l = new Lebende(namen.isEmpty() ? null : namen, MixinLive.instrumentation().getAllLoadedClasses());
		} catch (Throwable t) {
			de.bambus.client.BambusClient.LOGGER.warn("[Bambus] Objekte ließen sich nicht zählen", t);
			l = new Lebende(null, new Class<?>[0]);
		}
		letzte = l;
		gezaehlt = System.currentTimeMillis();
		return l;
	}

	/** Die letzte Zählung, wenn sie noch frisch ist. */
	static synchronized Lebende kuerzlich() {
		return letzte != null && System.currentTimeMillis() - gezaehlt < GUELTIG_MS ? letzte : jetzt();
	}

	/** Gibt es von keiner dieser Klassen (samt Unterklassen) ein Objekt? Im Zweifel nein. */
	boolean keine(Collection<Class<?>> klassen) {
		if (namen == null) return false;
		for (Class<?> c : geladen) {
			for (Class<?> k : klassen) {
				if (k.isAssignableFrom(c) && (c.isHidden() || namen.contains(c.getName()))) return false;   // versteckte (Lambdas) heißen in der Liste anders
			}
		}
		return true;
	}
}
