package de.bambus.client.mixin;

import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;

/** Ab 26.3 ohne GLFW: Der Neustart im Hintergrund ist aus, am Fenster ändert sich nichts. */
@Mixin(Window.class)
public abstract class WindowMixin {
}
