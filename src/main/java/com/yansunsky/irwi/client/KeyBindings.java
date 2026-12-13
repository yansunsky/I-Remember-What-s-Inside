package com.yansunsky.irwi.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/** 模组按键。 */
public final class KeyBindings {
    public static final String CATEGORY = "key.categories.irwi";

    public static final KeyMapping CYCLE_MODE = new KeyMapping(
            "key.irwi.cycle_mode",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_I,
            CATEGORY);

    public static final KeyMapping OPEN_CONFIG = new KeyMapping(
            "key.irwi.open_config",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            CATEGORY);

    private KeyBindings() {
    }
}
