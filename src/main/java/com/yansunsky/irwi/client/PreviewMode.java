package com.yansunsky.irwi.client;

import net.minecraft.network.chat.Component;

/** 三种显示模式。顺序即快捷键循环顺序，默认从 {@link #NEARBY} 开始。 */
public enum PreviewMode {
    NEARBY("irwi.mode.nearby"),
    ALWAYS("irwi.mode.always"),
    TARGETED("irwi.mode.targeted");

    private final String translationKey;

    PreviewMode(String translationKey) {
        this.translationKey = translationKey;
    }

    public Component displayName() {
        return Component.translatable(this.translationKey);
    }

    public PreviewMode next() {
        PreviewMode[] all = values();
        return all[(this.ordinal() + 1) % all.length];
    }
}
