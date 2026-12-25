package de.bambus.client.render;

import de.bambus.client.Kosmetik;

/** Zusatz am Zeichenzustand eines Spielers (AvatarRenderState, per Mixin): Kosmetik, die dieses Modell anprobiert (null = die eigene). */
public interface OutfitZustand {
	Kosmetik.Outfit bambus$outfit();

	void bambus$setzeOutfit(Kosmetik.Outfit outfit);
}
