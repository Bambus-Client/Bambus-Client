package de.bambus.client.emote;

import com.mojang.blaze3d.vertex.PoseStack;

/** Ellenbogen und Knie: Jedes Modellteil kann in der Mitte abknicken (siehe ModelPartMixin). */
public interface Gelenk {

	/** Höhe von Ellenbogen und Knie im Modellteil (Pixel unter Schulter bzw. Hüfte). */
	float ELLBOGEN = 4, KNIE = 6;

	/**
	 * Knickt das Teil bis zum nächsten Zurücksetzen der Haltung.
	 *
	 * @param beuge    Winkel im Bogenmaß; negativ = nach vorn, positiv = nach hinten
	 * @param richtung dreht die Knickrichtung um die Achse des Teils (Bogenmaß)
	 * @param hoehe    wo das Gelenk sitzt
	 */
	void bambus$knicke(float beuge, float richtung, float hoehe);

	/** Bewegt etwas, das am Ende des Teils hängt (Gegenstand in der Hand), mit dem Knick mit. */
	void bambus$folge(PoseStack pose);
}
