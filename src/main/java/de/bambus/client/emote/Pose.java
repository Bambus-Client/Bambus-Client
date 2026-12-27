package de.bambus.client.emote;

public final class Pose {

	public float kopfX, kopfY, kopfZ;
	public float koerperX, koerperY, koerperZ;
	public float rArmX, rArmY, rArmZ;
	public float lArmX, lArmY, lArmZ;
	public float rBeinX, rBeinY, rBeinZ;
	public float lBeinX, lBeinY, lBeinZ;
	public float rEllbogen, rEllbogenRichtung, lEllbogen, lEllbogenRichtung;
	public float rKnie, rKnieRichtung, lKnie, lKnieRichtung;
	public float drehung, hoehe, neigung;

	void zuruecksetzen() {
		kopfX = kopfY = kopfZ = 0;
		koerperX = koerperY = koerperZ = 0;
		rArmX = rArmY = 0;
		rArmZ = 0.06f;
		lArmX = lArmY = 0;
		lArmZ = -0.06f;
		rBeinX = rBeinY = rBeinZ = 0;
		lBeinX = lBeinY = lBeinZ = 0;
		rEllbogen = rEllbogenRichtung = lEllbogen = lEllbogenRichtung = 0;
		rKnie = rKnieRichtung = lKnie = lKnieRichtung = 0;
		drehung = hoehe = neigung = 0;
	}

	void arme(float x, float z) {
		rArmX = x;
		rArmZ = z;
		lArmX = x;
		lArmZ = -z;
	}

	void ellbogen(float beuge, float richtung) {
		rEllbogen = lEllbogen = -beuge;
		rEllbogenRichtung = richtung;
		lEllbogenRichtung = -richtung;
	}

	static float seitlich(float z, float x) {
		return z * seitlich(x);
	}

	static float seitlich(float x) {
		float c = (float) Math.cos(x);
		return c / Math.max(Math.abs(c), 0.3f);
	}
}
