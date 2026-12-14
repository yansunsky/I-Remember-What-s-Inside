package com.yansunsky.irwi.client;

import com.yansunsky.irwi.client.memory.ContainerMemory;
import com.yansunsky.irwi.client.memory.MemoryStore;
import com.yansunsky.irwi.config.ClientConfig;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.gui.widget.ExtendedSlider;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** 游戏内预览设置，点击「完成」时才提交草稿。 */
public final class ClientConfigScreen extends OptionsSubScreen {
    private static final int ROW_WIDTH = 310;
    private static final List<Block> VANILLA_CONTAINERS = List.of(
            Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL, Blocks.SHULKER_BOX,
            Blocks.HOPPER, Blocks.DISPENSER, Blocks.DROPPER, Blocks.FURNACE,
            Blocks.BLAST_FURNACE, Blocks.SMOKER, Blocks.BREWING_STAND, Blocks.LECTERN, Blocks.CRAFTER);
    private static final List<String> BACKPACK_BLOCKS = List.of(
            "backpack", "copper_backpack", "iron_backpack", "gold_backpack", "diamond_backpack", "netherite_backpack");

    private final Set<String> disabledCategories = new TreeSet<>(ClientConfig.DISABLED_CATEGORIES.get());
    private ExtendedSlider nearbyRadius;
    private ExtendedSlider alwaysMaxDistance;
    private ExtendedSlider targetedDelay;
    private ExtendedSlider panelGap;
    private ExtendedSlider panelScale;

    ClientConfigScreen(Options options) {
        super(null, options, Component.translatable("irwi.config.title"));
    }

    @Override
    protected void addOptions() {
        this.nearbyRadius = addSlider("irwi.config.nearby_radius", "irwi.config.unit.blocks", ClientConfig.NEARBY_RADIUS);
        this.alwaysMaxDistance = addSlider("irwi.config.always_distance", "irwi.config.unit.blocks", ClientConfig.ALWAYS_MAX_DISTANCE);
        this.targetedDelay = addSlider("irwi.config.targeted_delay", "irwi.config.unit.ms", ClientConfig.TARGETED_DELAY_MS);
        this.panelGap = addSlider("irwi.config.panel_gap", "irwi.config.unit.sixteenths", ClientConfig.PANEL_GAP);
        this.panelScale = addSlider("irwi.config.panel_scale", "irwi.config.unit.percent", ClientConfig.PANEL_SCALE);
        this.list.addSmall(new StringWidget(Component.translatable("irwi.config.categories"), this.font), null);
        for (ResourceLocation id : availableCategories()) {
            this.list.addSmall(categoryCheckbox(id), null);
        }
    }

    private ExtendedSlider addSlider(String label, String unit, ModConfigSpec.IntValue config) {
        ModConfigSpec.Range<Integer> range = config.getSpec().getRange();
        ExtendedSlider slider = new ExtendedSlider(0, 0, ROW_WIDTH, 20,
                Component.translatable(label).append(" "), Component.translatable(unit),
                range.getMin(), range.getMax(), config.get(), 1, 0, true);
        this.list.addSmall(slider, null);
        return slider;
    }

    private Checkbox categoryCheckbox(ResourceLocation id) {
        Component name = BuiltInRegistries.BLOCK.get(id).getName();
        int labelWidth = ROW_WIDTH - Checkbox.getBoxSize(this.font) - 4;
        Checkbox.Builder builder = Checkbox.builder(name, this.font);
        if (this.font.width(name) > labelWidth) {
            String shortened = this.font.plainSubstrByWidth(name.getString(), labelWidth - this.font.width("…")) + "…";
            builder = Checkbox.builder(Component.literal(shortened), this.font).tooltip(Tooltip.create(name));
        }
        String category = id.toString();
        return builder.selected(!this.disabledCategories.contains(category))
                .onValueChange((checkbox, enabled) -> {
                    if (enabled) {
                        this.disabledCategories.remove(category);
                    } else {
                        this.disabledCategories.add(category);
                    }
                })
                .build();
    }

    private static Set<ResourceLocation> availableCategories() {
        Set<ResourceLocation> categories = new LinkedHashSet<>();
        for (Block block : VANILLA_CONTAINERS) {
            categories.add(BuiltInRegistries.BLOCK.getKey(block));
        }
        for (String name : BACKPACK_BLOCKS) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("sophisticatedbackpacks", name);
            if (BuiltInRegistries.BLOCK.containsKey(id)) {
                categories.add(id);
            }
        }
        MemoryStore.get().currentMemories().values().stream()
                .map(ContainerMemory::categoryId)
                .distinct()
                .sorted()
                .forEach(categories::add);
        return categories;
    }

    @Override
    protected void addFooter() {
        this.layout.addToFooter(Button.builder(CommonComponents.GUI_DONE, button -> saveAndClose()).width(200).build());
    }

    private void saveAndClose() {
        ClientConfig.NEARBY_RADIUS.set(this.nearbyRadius.getValueInt());
        ClientConfig.ALWAYS_MAX_DISTANCE.set(this.alwaysMaxDistance.getValueInt());
        ClientConfig.TARGETED_DELAY_MS.set(this.targetedDelay.getValueInt());
        ClientConfig.PANEL_GAP.set(this.panelGap.getValueInt());
        ClientConfig.PANEL_SCALE.set(this.panelScale.getValueInt());
        ClientConfig.DISABLED_CATEGORIES.set(List.copyOf(this.disabledCategories));
        ClientConfig.SPEC.save();
        TriggerController.get().resetTargetTimer();
        this.onClose();
    }
}
