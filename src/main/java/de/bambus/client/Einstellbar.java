package de.bambus.client;

import java.util.List;
import java.util.function.Supplier;

/** Etwas mit eigenem Einstellungsfenster im Mod-Menü: jedes HUD-Modul, Texturen, Fadenkreuz und die Anzeigen von Minecraft. */
public interface Einstellbar {

	/** Überschrift des Fensters. */
	String titel();

	/** Name des Symbols (siehe screen.Symbole). */
	String symbol();

	/** Alle Zeilen des Fensters, in Anzeige-Reihenfolge. */
	List<Einstellung> einstellungen();

	/** Alles auf Standard zurück (Knopf STANDARD). */
	void standard();

	/** Kleines Einstellungsfenster ohne eigene Klasse. */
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
