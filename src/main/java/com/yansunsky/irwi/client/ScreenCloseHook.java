package com.yansunsky.irwi.client;

import com.mojang.logging.LogUtils;
import com.yansunsky.irwi.client.memory.ContainerMemory;
import com.yansunsky.irwi.client.memory.MemoryStore;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.items.wrapper.PlayerArmorInvWrapper;
import net.neoforged.neoforge.items.wrapper.PlayerInvWrapper;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;
import net.neoforged.neoforge.items.wrapper.PlayerOffhandInvWrapper;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** 把客户端菜单与打开它的方块关联，在界面移除前复制物品。 */
public final class ScreenCloseHook {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long PENDING_TIMEOUT_MS = 1500L;
    private static final ResourceLocation BACKPACK_MENU =
            ResourceLocation.fromNamespaceAndPath("sophisticatedbackpacks", "backpack");
    private static final Set<MenuType<?>> TEMPORARY_MENUS = Set.of(
            MenuType.ANVIL, MenuType.BEACON, MenuType.CARTOGRAPHY_TABLE, MenuType.CRAFTING,
            MenuType.ENCHANTMENT, MenuType.GRINDSTONE, MenuType.LOOM, MenuType.MERCHANT,
            MenuType.SMITHING, MenuType.STONECUTTER);

    @Nullable
    private static BlockInteraction pending;
    @Nullable
    private static OpenContainer openContainer;

    private ScreenCloseHook() {
    }

    public static void onBlockClick(PlayerInteractEvent.RightClickBlock event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || event.getEntity() != mc.player) {
            return;
        }
        pending = null;
        if (event.isCanceled() || event.getUseBlock().isFalse()) {
            return;
        }
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (ContainerMemory.supportsBlock(state.getBlock())
                && (state.hasBlockEntity() || state.getMenuProvider(level, pos) != null)) {
            // 原版开屏包不带方块坐标，通过最近的一次本地方块交互关联。
            pending = new BlockInteraction(level, pos.immutable(), state.getBlock(), Util.getMillis());
        }
    }

    public static void onItemClick(PlayerInteractEvent.RightClickItem event) {
        var hit = Minecraft.getInstance().hitResult;
        // 服务端可能处理客户端返回 PASS 的方块交互，保留同一次点击的目标。
        if (pending != null && (!(hit instanceof BlockHitResult blockHit) || !pending.pos().equals(blockHit.getBlockPos()))) {
            clearPending(event);
        }
    }

    public static void clearPending(PlayerInteractEvent event) {
        if (event.getEntity() == Minecraft.getInstance().player) {
            pending = null;
        }
    }

    public static void onScreenInit(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        Minecraft mc = Minecraft.getInstance();
        if (screen != mc.screen || (openContainer != null && screen == openContainer.screen())) {
            return;
        }
        BlockInteraction interaction = pending;
        pending = null;
        if (interaction == null || !interaction.matches(mc.level)
                || Util.getMillis() - interaction.clickedAtMillis() > PENDING_TIMEOUT_MS
                || !(screen instanceof MenuAccess<?> menuScreen) || mc.player == null) {
            return;
        }
        AbstractContainerMenu menu = menuScreen.getMenu();
        // 生存和创造物品栏都使用玩家自身的容器 ID。
        if (menu != mc.player.containerMenu || menu.containerId == mc.player.inventoryMenu.containerId) {
            return;
        }
        ResourceLocation menuId = storageMenuId(menu);
        if (menuId == null) {
            return;
        }
        BlockPos partner = partnerOf(menu, interaction.pos(), interaction.level().getBlockState(interaction.pos()));
        openContainer = new OpenContainer(screen, menu, menuId, interaction, partner);
    }

    @Nullable
    private static ResourceLocation storageMenuId(AbstractContainerMenu menu) {
        try {
            MenuType<?> type = menu.getType();
            return TEMPORARY_MENUS.contains(type) ? null : BuiltInRegistries.MENU.getKey(type);
        } catch (UnsupportedOperationException ignored) {
            return null;
        }
    }

    public static void onScreenClosing(ScreenEvent.Closing event) {
        OpenContainer container = openContainer;
        if (container == null || event.getScreen() != container.screen()) {
            return;
        }
        openContainer = null;
        BlockInteraction interaction = container.interaction();
        if (!interaction.matches(Minecraft.getInstance().level)) {
            return;
        }

        try {
            ContainerMemory memory;
            if (BACKPACK_MENU.equals(container.menuId())) {
                memory = captureBackpack(container);
            } else {
                List<Slot> slots = storageSlots(container.menu());
                if (slots.isEmpty()) {
                    return;
                }
                List<ItemStack> items = slots.stream().map(slot -> slot.getItem().copy()).toList();
                PanelTexture layout = PanelTexture.fromMenu(container.menuId(), slots.stream()
                        .map(slot -> new PanelTexture.SlotPosition(slot.x, slot.y)).toList());
                memory = new ContainerMemory(items, System.currentTimeMillis(), interaction.block(), container.partner(), layout);
            }
            if (memory != null) {
                MemoryStore store = MemoryStore.get();
                store.put(interaction.pos(), memory);
                store.flush();
            }
        } catch (Exception e) {
            LOGGER.error("[irwi] 记录容器快照失败 pos={}", interaction.pos(), e);
        }
    }

    /** 仅在已注册的精妙背包菜单上读取公开 API，使可选模组缺席时仍可构建和加载。 */
    @Nullable
    private static ContainerMemory captureBackpack(OpenContainer container) throws ReflectiveOperationException {
        AbstractContainerMenu menu = container.menu();
        Class<?> menuClass = menu.getClass();
        Method getContext = menuClass.getMethod("getBackpackContext");
        Enum<?> contextType = (Enum<?>) getContext.getReturnType().getMethod("getType").invoke(getContext.invoke(menu));
        Optional<?> blockPos = (Optional<?>) menuClass.getMethod("getBlockPosition").invoke(menu);
        BlockInteraction interaction = container.interaction();
        if (!"BLOCK_BACKPACK".equals(contextType.name()) || !interaction.pos().equals(blockPos.orElse(null))) {
            return null;
        }

        int columns = (int) container.screen().getClass().getMethod("getSlotsOnLine").invoke(container.screen());
        int storageSize = (int) menuClass.getMethod("getNumberOfStorageInventorySlots").invoke(menu);
        int upgradeCount = (int) menuClass.getMethod("getNumberOfUpgradeSlots").invoke(menu);
        int firstUpgrade = (int) menuClass.getMethod("getFirstUpgradeSlot").invoke(menu);
        if (columns <= 0 || storageSize < 0 || storageSize > menu.slots.size()
                || upgradeCount < 0 || firstUpgrade < storageSize) {
            throw new IllegalStateException("精妙背包菜单的槽位范围无效");
        }

        List<ItemStack> items = new ArrayList<>(storageSize + upgradeCount);
        List<PanelTexture.SlotPosition> positions = new ArrayList<>(storageSize + upgradeCount);
        // 滚动和筛选会改变屏幕坐标。主仓的槽号在完整网格内始终对应同一行和列。
        for (int i = 0; i < storageSize; i++) {
            items.add(menu.getSlot(i).getItem().copy());
            positions.add(new PanelTexture.SlotPosition(8 + i % columns * 18, 18 + i / columns * 18));
        }
        // 升级设置页可能额外加入槽位，只记录左侧固定升级栏。
        for (int i = 0; i < upgradeCount; i++) {
            Slot slot = menu.getSlot(firstUpgrade + i);
            items.add(slot.getItem().copy());
            positions.add(new PanelTexture.SlotPosition(slot.x, 6 + i * 18));
        }
        PanelTexture layout = PanelTexture.fromMenu(container.menuId(), positions);
        return new ContainerMemory(items, System.currentTimeMillis(), interaction.block(), null, layout);
    }

    static void reset() {
        pending = null;
        openContainer = null;
    }

    /** 保留菜单中的容器槽顺序和空格，跳过玩家背包与临时配方预览。 */
    static List<Slot> storageSlots(AbstractContainerMenu menu) {
        return menu.slots.stream()
                .filter(slot -> !(slot.container instanceof ResultContainer) && !isPlayerSlot(slot))
                .toList();
    }

    private static boolean isPlayerSlot(Slot slot) {
        if (slot.container instanceof Inventory) {
            return true;
        }
        if (!(slot instanceof SlotItemHandler handlerSlot)) {
            return false;
        }
        var handler = handlerSlot.getItemHandler();
        return handler instanceof PlayerInvWrapper || handler instanceof PlayerMainInvWrapper
                || handler instanceof PlayerArmorInvWrapper || handler instanceof PlayerOffhandInvWrapper
                || (handler instanceof InvWrapper wrapper && wrapper.getInv() instanceof Inventory);
    }

    @Nullable
    private static BlockPos partnerOf(AbstractContainerMenu menu, BlockPos pos, BlockState state) {
        if (menu instanceof ChestMenu chest && chest.getRowCount() == 6
                && state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            return pos.relative(ChestBlock.getConnectedDirection(state));
        }
        return null;
    }

    private record BlockInteraction(ClientLevel level, BlockPos pos, Block block, long clickedAtMillis) {
        boolean matches(@Nullable ClientLevel currentLevel) {
            return level == currentLevel && level.getBlockState(pos).is(block);
        }
    }

    private record OpenContainer(Screen screen, AbstractContainerMenu menu, ResourceLocation menuId,
                                 BlockInteraction interaction, @Nullable BlockPos partner) {
    }
}
