package de.bambus.client;

import java.util.List;
import java.util.function.Supplier;

public interface Einstellbar {

	String titel();

	String symbol();

	List<Einstellung> einstellungen();

	void standard();

	static Einstellbar von(String titel, String symbol, Supplier<List<Einstellung>> zeilen, Runnable standard) {
		return new Einstellbar() {
			@Override
			public String titel() {
				return titel;
			}

			@Override
			public String symbol() {
				return symbol;
			}

			@Override
			public List<Einstellung> einstellungen() {
				return zeilen.get();
			}

			@Override
			public void standard() {
				standard.run();
			}
		};
	}
}
