package de.bambus.client.vulkan;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

public final class VkMixinWahl implements IMixinConfigPlugin {

	@Override
	public void onLoad(String paket) {
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public boolean shouldApplyMixin(String ziel, String mixin) {
		return VkHaupt.an();
	}

	@Override
	public void acceptTargets(Set<String> meine, Set<String> andere) {
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String ziel, ClassNode klasse, String mixin, IMixinInfo info) {
	}

	@Override
	public void postApply(String ziel, ClassNode klasse, String mixin, IMixinInfo info) {
	}
}
