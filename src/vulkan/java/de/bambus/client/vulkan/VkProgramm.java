package de.bambus.client.vulkan;

import de.bambus.client.vulkan.paket.Umbau;

final class VkProgramm {

	final String name;
	final VkRohr rohr;
	final Umbau.Ergebnis bau;
	final int[] ziele;
	final int abschnitt;
	final boolean ziehtEcken, schatten;
	VkSatz satz;
	long satzStand = -1, werteStand = -1, werteRahmen;
	VkRahmen.Stelle werte;

	VkProgramm(String name, VkRohr rohr, Umbau.Ergebnis bau, int[] ziele, int abschnitt, boolean schatten) {
		this.name = name;
		this.rohr = rohr;
		this.bau = bau;
		this.ziele = ziele;
		this.abschnitt = abschnitt;
		this.schatten = schatten;
		ziehtEcken = bau != null && rohr.bindung(Umbau.ECKEN) >= 0;
	}
}
