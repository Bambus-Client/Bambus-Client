package de.bambus.client.vulkan;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;

final class VkVerdeckung {

	private static final int GRUPPE = 64, GESEHEN = 1 << 17, SCHREIBEN = VK10.VK_ACCESS_SHADER_WRITE_BIT,
			LESEN = VK10.VK_ACCESS_SHADER_READ_BIT, RECHNEN = VK10.VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
			BEFEHLE = VK10.VK_PIPELINE_STAGE_DRAW_INDIRECT_BIT;

	private static final String STUFE = """
			#version 450
			layout(local_size_x = 8, local_size_y = 8) in;
			layout(set = 0, binding = 0) uniform sampler2D quelle;
			layout(set = 0, binding = 1, r32f) uniform writeonly image2D ziel;
			layout(push_constant) uniform Werte { ivec2 groesse; };
			void main() {
				ivec2 z = ivec2(gl_GlobalInvocationID.xy), rand = groesse - 1;
				if (any(greaterThanEqual(z * 2, groesse))) return;
				float a = texelFetch(quelle, min(z * 2, rand), 0).r, b = texelFetch(quelle, min(z * 2 + ivec2(1, 0), rand), 0).r;
				float c = texelFetch(quelle, min(z * 2 + ivec2(0, 1), rand), 0).r, d = texelFetch(quelle, min(z * 2 + 1, rand), 0).r;
				imageStore(ziel, z, vec4(max(max(a, b), max(c, d))));
			}
			""";

	private static final String AUSWAHL = """
			#version 450
			layout(local_size_x = 64) in;
			layout(std430, set = 0, binding = 0) readonly buffer Befehle { uint befehl[]; };
			layout(std430, set = 0, binding = 1) buffer Ziel { uint ziel[]; };
			layout(std430, set = 0, binding = 2) readonly buffer Abschnitte { ivec4 abschnitt[]; };
			layout(std430, set = 0, binding = 3) buffer Gesehen { uint gesehen[]; };
			layout(std140, set = 0, binding = 4) uniform Globals { ivec3 CameraBlockPos; vec3 CameraOffset; };
			layout(std140, set = 0, binding = 5) uniform Projection { mat4 ProjMat; };
			layout(std140, set = 0, binding = 6) uniform ChunkSection { mat4 ModelViewMat; };
			layout(set = 0, binding = 7) uniform sampler2D tiefe;
			layout(push_constant) uniform Werte { ivec2 groesse; int schritt, anzahl, fest; };

			bool sichtbar(ivec3 ort, uvec2 kasten) {
				vec3 von = vec3(kasten.x & 255u, kasten.x >> 8 & 255u, kasten.x >> 16 & 255u) * 0.125 - 8.0;
				vec3 bis = vec3(kasten.y & 255u, kasten.y >> 8 & 255u, kasten.y >> 16 & 255u) * 0.125 - 8.0;
				if (kasten.x == 0u && kasten.y == 0u) return true;
				vec3 basis = vec3(ort - CameraBlockPos) + CameraOffset;
				mat4 m = ProjMat * ModelViewMat;
				vec2 links = vec2(1e9), rechts = vec2(-1e9);
				float vorn = 1.0;
				for (int i = 0; i < 8; i++) {
					vec4 p = m * vec4(basis + mix(von, bis, vec3(i & 1, i >> 1 & 1, i >> 2 & 1)), 1.0);
					if (p.w < 0.1) return true;
					vec3 n = p.xyz / p.w;
					links = min(links, n.xy);
					rechts = max(rechts, n.xy);
					vorn = min(vorn, n.z * 0.5 + 0.5);
				}
				if (any(lessThan(rechts, vec2(-1.01))) || any(greaterThan(links, vec2(1.01)))) return false;
				ivec2 a = clamp(ivec2(floor((links * 0.5 + 0.5) * vec2(groesse))) - 1, ivec2(0), groesse - 1);
				ivec2 b = clamp(ivec2(floor((rechts * 0.5 + 0.5) * vec2(groesse))) + 1, ivec2(0), groesse - 1);
				ivec2 weite = b - a;
				int stufe = clamp(findMSB(max(max(weite.x, weite.y), 1)) - 1, 0, textureQueryLevels(tiefe) - 1);
				a >>= stufe + 1;
				b >>= stufe + 1;
				float hinten = 0.0;
				for (int y = a.y; y <= b.y; y++) for (int x = a.x; x <= b.x; x++) hinten = max(hinten, texelFetch(tiefe, ivec2(x, y), stufe).r);
				return vorn <= hinten;
			}

			void main() {
				uint i = gl_GlobalInvocationID.x;
				if (i >= uint(anzahl)) return;
				uint von = i * 5u, nach = (i + (schritt == 0 ? 0u : uint(anzahl))) * 5u, nummer = befehl[von + 4u];
				ivec3 ort = abschnitt[nummer * 2u].xyz, s = ort >> 4;
				uint platz = uint(s.x & 127) | uint(s.z & 127) << 7 | uint(s.y & 63) << 14, bit = 1u << (platz & 31u);
				uint mal;
				if (schritt == 0) {
					mal = i < uint(fest) && (gesehen[platz >> 5] & bit) != 0u ? 1u : 0u;
				} else {
					bool da = sichtbar(ort, uvec2(abschnitt[nummer * 2u + 1u].xy));
					if (da) atomicOr(gesehen[platz >> 5], bit);
					else atomicAnd(gesehen[platz >> 5], ~bit);
					mal = da && ziel[von + 1u] == 0u ? 1u : 0u;
				}
				ziel[nach] = befehl[von];
				ziel[nach + 1u] = mal;
				ziel[nach + 2u] = befehl[von + 2u];
				ziel[nach + 3u] = befehl[von + 3u];
				ziel[nach + 4u] = nummer;
			}
			""";

	private final VkGeraet geraet;
	private final VkRechner stufe, auswahl;
	private final VkPuffer gesehen;
	private VkPuffer ziel;
	private VkBild pyramide;
	private VkRahmen.Stelle befehle, abschnitte;
	private long befehleGroesse, abschnitteGroesse;
	private GpuBufferSlice gemeinsam;
	private int anzahl, fest;

	VkVerdeckung(VkGeraet geraet) {
		this.geraet = geraet;
		stufe = new VkRechner(geraet, "Tiefenstufe", STUFE, 2, VkRechner.BILD, VkRechner.ZIEL);
		auswahl = new VkRechner(geraet, "Auswahl", AUSWAHL, 5, VkRechner.SPEICHER, VkRechner.SPEICHER, VkRechner.SPEICHER, VkRechner.SPEICHER,
				VkRechner.BLOCK, VkRechner.BLOCK, VkRechner.BLOCK, VkRechner.BILD);
		gesehen = geraet.speicher.puffer(geraet, GpuBuffer.USAGE_VERTEX, GESEHEN);
		VkCommandBuffer cb = geraet.befehle.frei();
		VK10.vkCmdFillBuffer(cb, gesehen.vk, 0, GESEHEN, -1);
		VkBefehle.schranke(cb, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_ACCESS_TRANSFER_WRITE_BIT, RECHNEN, LESEN | SCHREIBEN);
	}

	long ziel() {
		return ziel.vk;
	}

	void vorne(VkRahmen.Stelle befehle, int anzahl, int fest, VkRahmen.Stelle abschnitte, long abschnitteGroesse, GpuBufferSlice gemeinsam) {
		this.befehle = befehle;
		this.abschnitte = abschnitte;
		this.anzahl = anzahl;
		this.fest = fest;
		this.abschnitteGroesse = abschnitteGroesse;
		this.gemeinsam = gemeinsam;
		befehleGroesse = (long) anzahl * VkGelaende.BEFEHL;
		if (ziel == null || ziel.size() < befehleGroesse * 2) {
			if (ziel != null) ziel.close();
			ziel = geraet.speicher.puffer(geraet, GpuBuffer.USAGE_VERTEX, befehleGroesse * 3);
		}
		VkCommandBuffer cb = geraet.befehle.frei();
		VkBefehle.schranke(cb, BEFEHLE | RECHNEN, SCHREIBEN, RECHNEN, LESEN | SCHREIBEN);
		if (pyramide == null) baue(1, 1, cb);
		waehle(cb, 0, 1, 1);
	}

	void hinten(VkTextur tiefe) {
		VkCommandBuffer cb = geraet.befehle.frei();
		int b = tiefe.getWidth(0), h = tiefe.getHeight(0);
		if (pyramide.breite != zweier(b) || pyramide.hoehe != zweier(h)) baue(b, h, cb);
		geraet.befehle.lesbar(tiefe);
		VkBefehle.schranke(cb, RECHNEN, LESEN, RECHNEN, SCHREIBEN);
		int qb = b, qh = h;
		for (int i = 0; i < pyramide.stufen.length; i++) {
			stufe.bild(0, i == 0 ? tiefe.ziel() : pyramide.stufen[i - 1], i == 0 ? tiefe.lage : pyramide.lage).bild(1, pyramide.stufen[i], pyramide.lage)
					.rufe(cb, qb + 15 >> 4, qh + 15 >> 4, qb, qh);
			VkBefehle.schranke(cb, RECHNEN, SCHREIBEN, RECHNEN, LESEN);
			qb = qb + 1 >> 1;
			qh = qh + 1 >> 1;
		}
		waehle(cb, 1, b, h);
	}

	private void baue(int b, int h, VkCommandBuffer cb) {
		if (pyramide != null) pyramide.schliesse();
		int pb = zweier(b), ph = zweier(h);
		pyramide = new VkBild(geraet, VK10.VK_FORMAT_R32_SFLOAT, pb, ph, 32 - Integer.numberOfLeadingZeros(Math.max(pb, ph)),
				VK10.VK_IMAGE_USAGE_STORAGE_BIT | VK10.VK_IMAGE_USAGE_SAMPLED_BIT);
		pyramide.lege(cb, VK10.VK_IMAGE_LAYOUT_GENERAL);
	}

	private static int zweier(int n) {
		int halb = n + 1 >> 1;
		return halb <= 1 ? 1 : Integer.highestOneBit(halb - 1) << 1;
	}

	private void waehle(VkCommandBuffer cb, int schritt, int b, int h) {
		auswahl.puffer(0, befehle.puffer(), befehle.versatz(), befehleGroesse).puffer(1, ziel.vk, 0, befehleGroesse * 2)
				.puffer(2, abschnitte.puffer(), abschnitte.versatz(), abschnitteGroesse).puffer(3, gesehen.vk, 0, GESEHEN)
				.puffer(4, RenderSystem.getGlobalSettingsUniform().slice()).puffer(5, RenderSystem.getProjectionMatrixBuffer()).puffer(6, gemeinsam)
				.bild(7, pyramide.ganz, pyramide.lage).rufe(cb, (anzahl + GRUPPE - 1) / GRUPPE, 1, b, h, schritt, anzahl, fest);
		VkBefehle.schranke(cb, RECHNEN, SCHREIBEN, RECHNEN | BEFEHLE, LESEN | SCHREIBEN | VK10.VK_ACCESS_INDIRECT_COMMAND_READ_BIT);
	}

	void schliesse() {
		if (pyramide != null) pyramide.schliesse();
		if (ziel != null) ziel.close();
		gesehen.close();
		stufe.schliesse();
		auswahl.schliesse();
	}
}
