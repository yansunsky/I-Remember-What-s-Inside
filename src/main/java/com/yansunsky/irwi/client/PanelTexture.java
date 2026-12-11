package com.yansunsky.irwi.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 界面槽位坐标及其在预览空间中的位置。 */
public record PanelTexture(
        @Nullable ResourceLocation menuId, List<SlotPosition> slots,
        @Nullable ResourceLocation background, int width, int contentHeight, int offsetX, int offsetY
) {
    public static final int TIME_BAR_HEIGHT = 13;
    public static final int SLOT_SPACING = 18;
    public static final ResourceLocation SLOT_BACKGROUND = ResourceLocation.withDefaultNamespace(
            "textures/gui/sprites/container/slot.png");

    private static final int VANILLA_WIDTH = 176;
    private static final int FIRST_ROW_Y = 18;
    private static final int HORIZONTAL_PADDING = 8;
    private static final List<SlotPosition> FURNACE_SLOTS = List.of(
            new SlotPosition(56, 17), new SlotPosition(56, 53), new SlotPosition(116, 35));
    private static final Map<String, VanillaLayout> VANILLA_LAYOUTS = Map.ofEntries(
            Map.entry("generic_9x1", chest(1)), Map.entry("generic_9x2", chest(2)),
            Map.entry("generic_9x3", chest(3)), Map.entry("generic_9x4", chest(4)),
            Map.entry("generic_9x5", chest(5)), Map.entry("generic_9x6", chest(6)),
            Map.entry("shulker_box", new VanillaLayout("shulker_box", 71, grid(27, 9, 8, 18))),
            Map.entry("generic_3x3", new VanillaLayout("dispenser", 72, grid(9, 3, 62, 17))),
            Map.entry("crafter_3x3", new VanillaLayout("crafter", 72, grid(9, 3, 26, 17))),
            Map.entry("furnace", new VanillaLayout("furnace", 72, FURNACE_SLOTS)),
            Map.entry("blast_furnace", new VanillaLayout("blast_furnace", 72, FURNACE_SLOTS)),
            Map.entry("smoker", new VanillaLayout("smoker", 72, FURNACE_SLOTS)),
            Map.entry("hopper", new VanillaLayout("hopper", 38, grid(5, 5, 44, 20))),
            Map.entry("brewing_stand", new VanillaLayout("brewing_stand", 77, List.of(
                    new SlotPosition(56, 51), new SlotPosition(79, 58), new SlotPosition(102, 51),
                    new SlotPosition(79, 17), new SlotPosition(17, 17)))));

    public PanelTexture {
        slots = List.copyOf(slots);
    }

    public int slotX(int index) {
        return slots.get(index).x() + offsetX;
    }

    public int slotY(int index) {
        return slots.get(index).y() + offsetY;
    }

    public int panelHeight() {
        return contentHeight + TIME_BAR_HEIGHT;
    }

    public static PanelTexture fromMenu(@Nullable ResourceLocation menuId, List<SlotPosition> slots) {
        VanillaLayout vanilla = vanillaLayout(menuId);
        if (vanilla != null && vanilla.slots().equals(slots)) {
            return new PanelTexture(menuId, slots, vanilla.background(), VANILLA_WIDTH, vanilla.height(), 0, 0);
        }
        if (slots.isEmpty()) {
            return new PanelTexture(menuId, slots, null, VANILLA_WIDTH, FIRST_ROW_Y, 0, 0);
        }

        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (SlotPosition slot : slots) {
            minX = Math.min(minX, slot.x());
            minY = Math.min(minY, slot.y());
            maxX = Math.max(maxX, slot.x());
            maxY = Math.max(maxY, slot.y());
        }
        // 有些界面把隐藏槽停放在屏幕极远处，此时保留物品并使用网格。
        if ((long) maxX - minX > 4096 || (long) maxY - minY > 4096) {
            return fromMenu(null, grid(slots.size(), 9, HORIZONTAL_PADDING, FIRST_ROW_Y));
        }
        int slotWidth = maxX - minX + 16;
        int width = Math.max(VANILLA_WIDTH, slotWidth + HORIZONTAL_PADDING * 2);
        int height = FIRST_ROW_Y + maxY - minY + SLOT_SPACING;
        return new PanelTexture(menuId, slots, null, width, height,
                (width - slotWidth) / 2 - minX, FIRST_ROW_Y - minY);
    }

    public static PanelTexture legacy(Block block, int slotCount) {
        ResourceLocation menuId = BuiltInRegistries.BLOCK.getKey(block);
        if (block instanceof ChestBlock || block == Blocks.BARREL) {
            menuId = ResourceLocation.withDefaultNamespace(slotCount == 54 ? "generic_9x6" : "generic_9x3");
        } else if (block instanceof ShulkerBoxBlock) {
            menuId = ResourceLocation.withDefaultNamespace("shulker_box");
        } else if (block == Blocks.DISPENSER || block == Blocks.DROPPER) {
            menuId = ResourceLocation.withDefaultNamespace("generic_3x3");
        } else if (block == Blocks.CRAFTER) {
            menuId = ResourceLocation.withDefaultNamespace("crafter_3x3");
        }
        VanillaLayout vanilla = vanillaLayout(menuId);
        if (vanilla != null && vanilla.slots().size() == slotCount) {
            return fromMenu(menuId, vanilla.slots());
        }
        return fromMenu(null, grid(slotCount, 9, HORIZONTAL_PADDING, FIRST_ROW_Y));
    }

    @Nullable
    private static VanillaLayout vanillaLayout(@Nullable ResourceLocation menuId) {
        return menuId != null && ResourceLocation.DEFAULT_NAMESPACE.equals(menuId.getNamespace())
                ? VANILLA_LAYOUTS.get(menuId.getPath()) : null;
    }

    private static VanillaLayout chest(int rows) {
        return new VanillaLayout("generic_54", 17 + rows * SLOT_SPACING, grid(rows * 9, 9, 8, 18));
    }

    private static List<SlotPosition> grid(int count, int columns, int x, int y) {
        List<SlotPosition> slots = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            slots.add(new SlotPosition(x + i % columns * SLOT_SPACING, y + i / columns * SLOT_SPACING));
        }
        return slots;
    }

    public record SlotPosition(int x, int y) {
    }

    private record VanillaLayout(ResourceLocation background, int height, List<SlotPosition> slots) {
        VanillaLayout(String texture, int height, List<SlotPosition> slots) {
            this(ResourceLocation.withDefaultNamespace("textures/gui/container/" + texture + ".png"), height, slots);
        }
    }
}
