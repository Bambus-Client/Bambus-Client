package de.bambus.client.mixin;

import de.bambus.client.turbo.MobTurbo;
import de.bambus.client.turbo.ModellSpeicher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Turbo für Mobs: verbindet einen ausgelesenen Zustand mit den Modellen, die daraus schon berechnet wurden. */
@Mixin(EntityRenderState.class)
public abstract class MobSpeicherMixin implements MobTurbo.Zustand {
	@Unique private ModellSpeicher bambus$speicher;

	@Override
	public ModellSpeicher bambus$speicher() {
		return bambus$speicher;
	}

	@Override
	public void bambus$speicher(ModellSpeicher speicher) {
		bambus$speicher = speicher;
	}
}
