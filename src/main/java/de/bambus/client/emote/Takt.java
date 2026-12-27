package de.bambus.client.emote;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

public record Takt(int ticksProAchtel, String kick, String snare, String hat, String bass, String melodie) {

	public void spiele(int schritt) {
		ton(SoundEvents.NOTE_BLOCK_BASEDRUM, kick, schritt, 1f, 0.55f);
		ton(SoundEvents.NOTE_BLOCK_SNARE, snare, schritt, 1f, 0.4f);
		ton(SoundEvents.NOTE_BLOCK_HAT, hat, schritt, 1.4f, 0.22f);
		ton(SoundEvents.NOTE_BLOCK_BASS, bass, schritt, -1f, 0.6f);
		ton(SoundEvents.NOTE_BLOCK_BIT, melodie, schritt, -1f, 0.25f);
	}

	public static void vorhoeren(int spur, char zeichen) {
		String z = String.valueOf(zeichen);
		new Takt(5, spur == 0 ? z : null, spur == 1 ? z : null, spur == 2 ? z : null, spur == 3 ? z : null, spur == 4 ? z : null).spiele(0);
	}

	private static void ton(Holder<SoundEvent> klang, String muster, int schritt, float hoehe, float lautstaerke) {
		if (muster == null || muster.isEmpty()) return;
		char c = muster.charAt(schritt % muster.length());
		if (c == '.') return;
		float tonhoehe = hoehe > 0 ? hoehe : (float) Math.pow(2, (Character.toLowerCase(c) - 'a' - 12) / 12.0);
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(klang.value(), tonhoehe, lautstaerke));
	}
}
