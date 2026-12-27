package de.bambus.agent;

import java.lang.instrument.Instrumentation;

public final class BambusAgent {

	public static volatile Instrumentation instrumentation;

	private BambusAgent() {}

	public static void agentmain(String argumente, Instrumentation i) {
		instrumentation = i;
	}
}
