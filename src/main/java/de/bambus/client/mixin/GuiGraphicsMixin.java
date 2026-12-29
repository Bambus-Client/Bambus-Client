package de.bambus.client.mixin;

import de.bambus.client.screen.Form;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(GuiGraphics.class)
public abstract class GuiGraphicsMixin {

	@ModifyArg(method = "submitBlit", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/state/GuiRenderState;submitGuiElement(Lnet/minecraft/client/gui/render/state/GuiElementRenderState;)V"))
	private GuiElementRenderState bambus$form(GuiElementRenderState e) {
		return Form.ersetze(e);
	}
}
