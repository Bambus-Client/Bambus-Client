package de.bambus.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import de.bambus.client.turbo.MobTurbo;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/** Turbo für Mobs: Items nur mit den Flächen einreichen, die man sehen kann. */
@Mixin(SubmitNodeCollection.class)
public abstract class ItemFlaechenMixin {

	@ModifyVariable(method = "submitItem", at = @At("HEAD"), argsOnly = true, require = 0)
	private ItemQuads bambus$sichtbar(ItemQuads flaechen, @Local(argsOnly = true) PoseStack lage) {
		List<BakedQuad> fest = bambus$sichtbar(flaechen.solid(), lage), durchsichtig = bambus$sichtbar(flaechen.translucent(), lage);
		return fest == flaechen.solid() && durchsichtig == flaechen.translucent() ? flaechen : new ItemQuads(flaechen.all(), fest, durchsichtig);
	}

	@Unique
	private static List<BakedQuad> bambus$sichtbar(List<BakedQuad> flaechen, PoseStack lage) {
		return flaechen.isEmpty() ? flaechen : MobTurbo.sichtbar(flaechen, lage.last().pose(), flaechen.getFirst().materialInfo().itemRenderType().pipeline().isCull());
	}
}
