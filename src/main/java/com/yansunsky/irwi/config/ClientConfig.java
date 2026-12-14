package com.yansunsky.irwi.config;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/** 客户端配置。 */
public final class ClientConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue NEARBY_RADIUS = BUILDER
            .comment("模式 1（靠近显示）的球形半径，单位：格。")
            .defineInRange("nearbyRadius", 6, 1, 32);

    public static final ModConfigSpec.IntValue ALWAYS_MAX_DISTANCE = BUILDER
            .comment("模式 2（总是显示）的距离上限，单位：格。超过该距离的容器不显示。")
            .defineInRange("alwaysModeMaxDistance", 32, 1, 128);

    public static final ModConfigSpec.IntValue TARGETED_DELAY_MS = BUILDER
            .comment("模式 3（精准显示）需要准星停留多久才出现面板，单位：毫秒。")
            .defineInRange("targetedDelayMs", 400, 0, 5000);

    public static final ModConfigSpec.IntValue PANEL_GAP = BUILDER
            .comment("面板离容器表面的额外距离，单位为 1/16 格。")
            .defineInRange("panelGapSixteenths", 3, 0, 8);

    public static final ModConfigSpec.IntValue PANEL_SCALE = BUILDER
            .comment("预览整体缩放百分比，100 为原始大小。")
            .defineInRange("panelScalePercent", 100, 50, 150);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> DISABLED_CATEGORIES = BUILDER
            .comment("不显示世界预览的容器类别，使用命名空间:路径格式。")
            .defineListAllowEmpty("disabledCategories", List.of(), () -> "minecraft:chest", value -> {
                if (!(value instanceof String id)) {
                    return false;
                }
                ResourceLocation category = ResourceLocation.tryParse(id);
                return category != null && category.toString().equals(id);
            });

    public static final ModConfigSpec SPEC = BUILDER.build();

    private ClientConfig() {
    }
}
