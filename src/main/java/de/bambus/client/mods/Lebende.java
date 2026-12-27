package de.bambus.client.mods;

import java.lang.management.ManagementFactory;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import javax.management.ObjectName;

final class Lebende {

	private static final long GUELTIG_MS = 3000;
	private static Lebende letzte;
	private static long gezaehlt;

	private final Set<String> namen;
	private final Class<?>[] geladen;

	private Lebende(Set<String> namen, Class<?>[] geladen) {
		this.namen = namen;
		this.geladen = geladen;
	}

	static synchronized Lebende jetzt() {
		Lebende l;
		try {
			String liste = (String) ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName("com.sun.management:type=DiagnosticCommand"),
					"gcClassHistogram", new Object[]{new String[0]}, new String[]{String[].class.getName()});
			Set<String> namen = new HashSet<>();
			for (String zeile : liste.split("\n")) {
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

	static synchronized Lebende kuerzlich() {
		return letzte != null && System.currentTimeMillis() - gezaehlt < GUELTIG_MS ? letzte : jetzt();
	}

	boolean keine(Collection<Class<?>> klassen) {
		if (namen == null) return false;
		for (Class<?> c : geladen) {
			for (Class<?> k : klassen) {
				if (k.isAssignableFrom(c) && (c.isHidden() || namen.contains(c.getName()))) return false;
			}
		}
		return true;
	}
}
