package com.yansunsky.irwi.client.memory;

import net.minecraft.core.BlockPos;

/**
 * 记忆的唯一键：世界标识 + 维度 + 坐标。
 *
 * @param worldId   存档名或服务器地址
 * @param dimension 维度的注册名，例如 minecraft:overworld
 * @param pos       方块坐标
 */
public record MemoryKey(String worldId, String dimension, BlockPos pos) {
}
