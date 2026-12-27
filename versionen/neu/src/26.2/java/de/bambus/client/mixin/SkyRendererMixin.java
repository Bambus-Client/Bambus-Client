package de.bambus.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SkyRenderer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Bambus Turbo: Ab 26.2 merkt sich der Himmel sein Bildziel. Er soll aber immer dorthin, wo gerade die Welt entsteht. */
@Mixin(SkyRenderer.class)
public abstract class SkyRendererMixin {

	@ModifyExpressionValue(method = "*", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
			target = "Lnet/minecraft/client/renderer/SkyRenderer;renderTarget:Lcom/mojang/blaze3d/pipeline/RenderTarget;"), require = 0)
	private RenderTarget bambus$turboHimmel(RenderTarget gemerkt) {
		return Minecraft.getInstance().gameRenderer.mainRenderTarget();
	}
}
