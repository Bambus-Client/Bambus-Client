package de.bambus.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import de.bambus.client.turbo.MobTurbo;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/** Turbo für Mobs: Items nur mit den Flächen einreichen, die man sehen kann. */
@Mixin(SubmitNodeCollection.class)
public abstract class ItemFlaechenMixin {

	@ModifyVariable(method = "submitItem", at = @At("HEAD"), argsOnly = true, require = 0)
	private List<BakedQuad> bambus$sichtbar(List<BakedQuad> flaechen, @Local(argsOnly = true) PoseStack lage, @Local(argsOnly = true) RenderType art) {
		return MobTurbo.sichtbar(flaechen, lage.last().pose(), art.pipeline().isCull());
	}
}
