package de.bambus.client.emote;

public record Emote(String id, String name, String beschreibung, int farbe, boolean schleife, float dauer, int preis,
					Bewegung bewegung, Takt takt, Effekt effekt) {

	@FunctionalInterface
	public interface Effekt {
		void tick(net.minecraft.client.Minecraft mc, net.minecraft.world.entity.player.Player spieler, float t, int nr);
	}

	@FunctionalInterface
	public interface Bewegung {
		void pose(Pose p, float t);
	}

	public Pose pose(float t, Pose ziel) {
		ziel.zuruecksetzen();
		bewegung.pose(ziel, t);
		return ziel;
	}
}
