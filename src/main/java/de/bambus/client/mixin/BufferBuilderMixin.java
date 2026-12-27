package de.bambus.client.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import de.bambus.client.turbo.ModellSpeicher;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Turbo für Mobs: fertige Eckpunkte am Stück lesen und schreiben. */
@Mixin(BufferBuilder.class)
public abstract class BufferBuilderMixin implements ModellSpeicher.Puffer {
	@Shadow @Final private ByteBufferBuilder buffer;
	@Shadow @Final private VertexFormat format;
	@Shadow @Final private VertexFormat.Mode mode;
	@Shadow @Final private int vertexSize;
	@Shadow @Final private int[] offsetsByElement;
	@Shadow private long vertexPointer;
	@Shadow private int vertices;
	@Shadow private int elementsToFill;
	@Shadow private boolean building;

	@Override
	public Object bambus$format() {
		return format;
	}

	@Override
	public int bambus$anzahl() {
		return building && mode == VertexFormat.Mode.QUADS && (vertices == 0 || elementsToFill == 0) ? vertices : -1;
	}

	@Override
	public byte[] bambus$lies(int anzahl, byte[] ziel) {
		int laenge = anzahl * vertexSize;
		byte[] b = ziel.length >= laenge ? ziel : new byte[laenge];
		MemoryUtil.memByteBuffer(vertexPointer - (long) (anzahl - 1) * vertexSize, laenge).get(b, 0, laenge);
		return b;
	}

	@Override
	public void bambus$schreibe(byte[] daten, int anzahl, float dx, float dy, float dz) {
		int laenge = anzahl * vertexSize;
		long p = buffer.reserve(laenge);
		MemoryUtil.memByteBuffer(p, laenge).put(daten, 0, laenge);
		vertexPointer = p + laenge - vertexSize;
		vertices += anzahl;
		elementsToFill = 0;
		long ende = p + laenge;
		for (long o = p + offsetsByElement[VertexFormatElement.POSITION.id()]; o < ende; o += vertexSize) {
			MemoryUtil.memPutFloat(o, MemoryUtil.memGetFloat(o) + dx);
			MemoryUtil.memPutFloat(o + 4, MemoryUtil.memGetFloat(o + 4) + dy);
			MemoryUtil.memPutFloat(o + 8, MemoryUtil.memGetFloat(o + 8) + dz);
		}
	}
}
