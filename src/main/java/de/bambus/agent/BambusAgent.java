package de.bambus.agent;

import java.lang.instrument.Instrumentation;

/**
 * Winziger Java-Agent: Bambus hängt ihn zur Laufzeit an das eigene Spiel an, um an {@link Instrumentation} zu kommen
 * (siehe {@code MixinLive}). Er läuft im System-Klassenlader und tut selbst nichts außer sich die Instrumentation zu merken.
 */
public final class BambusAgent {

	public static volatile Instrumentation instrumentation;

	private BambusAgent() {}

	public static void agentmain(String argumente, Instrumentation i) {
		instrumentation = i;
	}
}
