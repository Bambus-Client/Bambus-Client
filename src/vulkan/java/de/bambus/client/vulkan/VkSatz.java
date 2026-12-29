package de.bambus.client.vulkan;

record VkSatz(VkBild[] farben, int[] formate, VkTextur tiefe, int breite, int hoehe) {

	static VkSatz aus(VkBild[] farben, VkTextur tiefe, int breite, int hoehe) {
		int[] formate = new int[farben.length];
		for (int i = 0; i < farben.length; i++) formate[i] = farben[i].format;
		return new VkSatz(farben, formate, tiefe, breite, hoehe);
	}

	boolean gleich(VkSatz s) {
		if (s == this) return true;
		if (s == null || s.tiefe != tiefe || s.farben.length != farben.length || s.breite != breite || s.hoehe != hoehe) return false;
		for (int i = 0; i < farben.length; i++) if (farben[i] != s.farben[i]) return false;
		return true;
	}

	boolean hat(VkBild b) {
		for (VkBild f : farben) if (f == b) return true;
		return false;
	}
}
