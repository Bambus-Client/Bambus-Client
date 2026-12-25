package de.bambus.client.mixin;

import de.bambus.client.Kosmetik;
import de.bambus.client.emote.Emote;
import de.bambus.client.emote.EmoteZustand;
import de.bambus.client.render.OutfitZustand;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Merkt sich am Zeichenzustand, welches Emote dieses Spielermodell gerade zeigt und welche Kosmetik es anprobiert. */
@Mixin(AvatarRenderState.class)
public class AvatarRenderStateMixin implements EmoteZustand, OutfitZustand {
	@Unique
	private Emote bambus$emote;
	@Unique
	private float bambus$zeit;
	@Unique
	private Kosmetik.Outfit bambus$outfit;

	@Override
	public Emote bambus$emote() {
		return bambus$emote;
	}

	@Override
	public float bambus$zeit() {
		return bambus$zeit;
	}

	@Override
	public void bambus$setze(Emote emote, float zeit) {
		bambus$emote = emote;
		bambus$zeit = zeit;
	}

	@Override
	public Kosmetik.Outfit bambus$outfit() {
		return bambus$outfit;
	}

	@Override
	public void bambus$setzeOutfit(Kosmetik.Outfit outfit) {
		bambus$outfit = outfit;
	}
}
