package com.yansunsky.irwi.client.memory;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 一个容器的记忆：玩家上一次关闭它时的内容，以及那个时刻。
 *
 * @param items         关闭那一刻的格子内容，长度 = 容器格数
 * @param closedAtMillis 关闭时刻（UTC 毫秒）
 * @param blockType     关闭时该坐标上的方块类型，用于失效校验
 * @param partnerPos    大箱子的另一半坐标；不是大箱子则为 null
 */
public record ContainerMemory(
        List<ItemStack> items,
        long closedAtMillis,
        Block blockType,
        @Nullable BlockPos partnerPos
) {
    /** 这个记忆是否仍然可用于该坐标上当前看到的方块。 */
    public boolean matchesBlock(Block currentType) {
        return currentType == this.blockType;
    }

    /** 格数，用于决定面板布局。 */
    public int size() {
        return items.size();
    }

    /** 复制一份内容，避免外部修改内部列表。 */
    public List<ItemStack> copyItems() {
        return items.stream().map(ItemStack::copy).toList();
    }
}
