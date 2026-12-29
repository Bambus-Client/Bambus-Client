package de.bambus.client.vulkan.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import de.bambus.client.vulkan.VkHaupt;
import de.bambus.client.vulkan.VkShaderwahl;
import de.bambus.client.vulkan.VkSzene;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionfc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin implements VkSzene.Hand {

	@Shadow
	protected abstract float getFov(Camera kamera, float teil, boolean mitEinstellung);

	@Shadow
	protected abstract void renderItemInHand(float teil, boolean schlaeft, Matrix4f blick);

	@Override
	public float bambus$sichtfeld(Camera kamera, float teil) {
		return getFov(kamera, teil, false);
	}

	@Override
	public void bambus$hand(float teil, boolean schlaeft, Matrix4f blick) {
		renderItemInHand(teil, schlaeft, blick);
	}

	@Inject(method = "renderLevel", at = @At("HEAD"))
	private void bambus$vorWelt(DeltaTracker zeit, CallbackInfo ci) {
		VkShaderwahl shader = VkHaupt.shader();
		if (shader != null) shader.vorWelt();
	}

	@WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;mul(Lorg/joml/Matrix4fc;)Lorg/joml/Matrix4f;"))
	private Matrix4f bambus$ohneWackeln(Matrix4f sicht, Matrix4fc wackeln, Operation<Matrix4f> sonst, @Share("wackeln") LocalRef<Matrix4f> gemerkt) {
		VkShaderwahl shader = VkHaupt.shader();
		if (shader == null || !shader.an()) return sonst.call(sicht, wackeln);
		gemerkt.set(new Matrix4f(wackeln));
		return sicht;
	}

	@WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;rotation(Lorg/joml/Quaternionfc;)Lorg/joml/Matrix4f;"))
	private Matrix4f bambus$wackelnImBlick(Matrix4f ziel, Quaternionfc drehung, Operation<Matrix4f> sonst, @Share("wackeln") LocalRef<Matrix4f> gemerkt) {
		Matrix4f blick = sonst.call(ziel, drehung);
		return gemerkt.get() == null ? blick : blick.mulLocal(gemerkt.get());
	}

	@Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
	private void bambus$beende(float teil, boolean schlaeft, Matrix4f blick, CallbackInfo ci) {
		VkShaderwahl shader = VkHaupt.shader();
		if (shader != null && shader.beendeWelt()) ci.cancel();
	}
}
