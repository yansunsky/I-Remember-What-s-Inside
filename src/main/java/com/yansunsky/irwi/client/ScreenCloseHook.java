package com.yansunsky.irwi.client;

import com.mojang.logging.LogUtils;
import com.yansunsky.irwi.client.memory.ContainerMemory;
import com.yansunsky.irwi.client.memory.MemoryStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * 在容器界面关闭的瞬间抓取快照。
 *
 * <p>难点在于：客户端上的 {@link ChestMenu} 持有的是一个 {@code SimpleContainer}，
 * 拿不到方块坐标。所以坐标必须在玩家右键容器的那个瞬间捕获，暂存到
 * {@link #pendingPos}，并在界面关闭时消费掉。
 */
public final class ScreenCloseHook {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 右键容器后多久内打开界面才算数。超出说明那次右键没打开容器界面，丢弃。 */
    private static final long PENDING_TIMEOUT_MS = 1500L;

    /** 右键容器时捕获的坐标，等待界面打开后被消费。 */
    @Nullable
    private static BlockPos pendingPos = null;
    private static long pendingSince = 0L;

    /** 当前打开的容器界面对应的坐标。 */
    @Nullable
    private static BlockPos openContainerPos = null;

    private ScreenCloseHook() {
    }

    /** 玩家右键方块：如果目标是受支持的容器，记下坐标。 */
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }
        if (event.getEntity() != mc.player) {
            return;
        }
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (!TriggerController.isSupported(state.getBlock())) {
            return;
        }
        pendingPos = pos.immutable();
        pendingSince = System.currentTimeMillis();
    }

    /** 取走暂存坐标；超过时限的一律视为无效，避免误记到别的容器上。 */
    @Nullable
    private static BlockPos consumePending() {
        if (pendingPos == null) {
            return null;
        }
        BlockPos pos = pendingPos;
        boolean fresh = System.currentTimeMillis() - pendingSince <= PENDING_TIMEOUT_MS;
        pendingPos = null;
        return fresh ? pos : null;
    }

    /** 界面初始化时，把暂存的坐标认领为当前容器。 */
    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (!(screen instanceof AbstractContainerScreen<?> containerScreen)) {
            openContainerPos = null;
            return;
        }
        if (!(containerScreen.getMenu() instanceof ChestMenu)) {
            openContainerPos = null;
            return;
        }
        // 只认领刚右键过的那一个坐标
        openContainerPos = consumePending();
    }

    /** 界面关闭：抓取快照并写入记忆。 */
    @SubscribeEvent
    public static void onScreenClosing(ScreenEvent.Closing event) {
        Screen screen = event.getScreen();
        if (!(screen instanceof AbstractContainerScreen<?> containerScreen)) {
            return;
        }
        if (!(containerScreen.getMenu() instanceof ChestMenu menu)) {
            return;
        }
        BlockPos pos = openContainerPos;
        openContainerPos = null;
        pendingPos = null;
        if (pos == null) {
            // 没有捕获到坐标（例如通过其他方式打开），放弃记录而不是记到错误位置
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        if (!TriggerController.isSupported(block)) {
            return;
        }

        try {
            List<ItemStack> items = extractItems(menu);
            BlockPos partner = partnerOf(level, pos, state);
            ContainerMemory memory = new ContainerMemory(
                    items,
                    System.currentTimeMillis(),
                    block,
                    partner);
            MemoryStore.get().put(pos, memory);
            MemoryStore.get().flush();
        } catch (Exception e) {
            LOGGER.error("[irwi] 记录容器快照失败 pos={}", pos, e);
        }
    }

    /** 从菜单里只取容器自己的那部分格子，跳过玩家背包。 */
    private static List<ItemStack> extractItems(ChestMenu menu) {
        int containerSlots = menu.getRowCount() * 9;
        NonNullList<Slot> slots = menu.slots;
        List<ItemStack> out = new ArrayList<>(containerSlots);
        for (int i = 0; i < containerSlots && i < slots.size(); i++) {
            out.add(slots.get(i).getItem().copy());
        }
        return List.copyOf(out);
    }

    /** 求大箱子的另一半坐标；不是大箱子返回 null。 */
    @Nullable
    private static BlockPos partnerOf(ClientLevel level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof ChestBlock)) {
            return null;
        }
        ChestType type = state.getValue(ChestBlock.TYPE);
        if (type == ChestType.SINGLE) {
            return null;
        }
        return pos.relative(ChestBlock.getConnectedDirection(state));
    }
}
