package de.bambus.client.emote;

import com.mojang.blaze3d.vertex.PoseStack;

public interface Gelenk {

	float ELLBOGEN = 4, KNIE = 6;

	void bambus$knicke(float beuge, float richtung, float hoehe);

	void bambus$folge(PoseStack pose);
}
