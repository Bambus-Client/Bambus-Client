package de.bambus.client.mixin;

import de.bambus.client.turbo.MobTurbo;
import de.bambus.client.turbo.ModellSpeicher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Turbo für Mobs: Jeder Mob merkt sich seinen zuletzt ausgelesenen Zustand. */
@Mixin(Entity.class)
public abstract class MobZustandMixin implements MobTurbo.Gemerkt {
	@Unique private EntityRenderState bambus$zustand;
	@Unique private long bambus$zeit;
	@Unique private ModellSpeicher bambus$modelle;

	@Override
	public EntityRenderState bambus$zustand() {
		return bambus$zustand;
	}

	@Override
	public long bambus$zeit() {
		return bambus$zeit;
	}

	@Override
	public void bambus$merke(EntityRenderState zustand, long zeit) {
		bambus$zustand = zustand;
		bambus$zeit = zeit;
	}

	@Override
	public ModellSpeicher bambus$modelle() {
		return bambus$modelle != null ? bambus$modelle : (bambus$modelle = new ModellSpeicher());
	}
}
