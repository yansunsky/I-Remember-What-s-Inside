package com.yansunsky.irwi.client;

import com.yansunsky.irwi.IRememberWhatsInside;
import com.yansunsky.irwi.config.ClientConfig;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.client.Minecraft;

import java.nio.file.Path;

/**
 * 客户端入口。该类的 {@code dist = Dist.CLIENT} 保证它不会在专用服务器上加载。
 */
@Mod(value = IRememberWhatsInside.MOD_ID, dist = Dist.CLIENT)
public final class IRememberClient {
    public IRememberClient(ModContainer container, IEventBus modBus) {
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);

        modBus.addListener(IRememberClient::registerKeys);

        var gameBus = NeoForge.EVENT_BUS;
        gameBus.addListener(IRememberClient::onClientTick);
        gameBus.addListener(EventPriority.LOWEST, true, PlayerInteractEvent.RightClickBlock.class, ScreenCloseHook::onBlockClick);
        gameBus.addListener(PlayerInteractEvent.RightClickItem.class, ScreenCloseHook::onItemClick);
        gameBus.addListener(PlayerInteractEvent.RightClickEmpty.class, ScreenCloseHook::clearPending);
        gameBus.addListener(PlayerInteractEvent.EntityInteractSpecific.class, ScreenCloseHook::clearPending);
        gameBus.addListener(PlayerInteractEvent.EntityInteract.class, ScreenCloseHook::clearPending);
        gameBus.addListener(ScreenCloseHook::onScreenInit);
        gameBus.addListener(ScreenCloseHook::onScreenClosing);
        gameBus.addListener(PreviewRenderer::onRenderLevelStage);
        gameBus.addListener(IRememberClient::onLevelUnload);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(KeyBindings.CYCLE_MODE);
        event.register(KeyBindings.OPEN_CONFIG);
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            TriggerController.get().resetTargetTimer();
            return;
        }
        while (KeyBindings.CYCLE_MODE.consumeClick()) {
            if (mc.screen == null) {
                PreviewMode mode = TriggerController.get().cycleMode();
                mc.player.displayClientMessage(mode.displayName(), true);
            }
        }
        while (KeyBindings.OPEN_CONFIG.consumeClick()) {
            if (mc.screen == null && ClientConfig.SPEC.isLoaded()) {
                mc.setScreen(new ClientConfigScreen(mc.options));
            }
        }
    }

    private static void onLevelUnload(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        ScreenCloseHook.reset();
        com.yansunsky.irwi.client.memory.MemoryStore.get().onWorldUnload();
    }

    // ---------------------------------------------------------------- 路径工具

    /** 每个世界/服务器的记忆目录根。 */
    public static Path memoryDirectory() {
        return Minecraft.getInstance().gameDirectory.toPath()
                .resolve("config").resolve("irwi").resolve("memory");
    }

    /** 把任意字符串净化成安全的路径片段。 */
    public static String sanitizeForPath(String raw) {
        String cleaned = raw.replaceAll("[^A-Za-z0-9._-]", "_");
        return cleaned.isEmpty() ? "unknown" : cleaned;
    }

    /** 当前世界的标识：单人用存档名，多人用服务器地址。 */
    @org.jetbrains.annotations.Nullable
    public static String currentWorldId() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null) {
            return mc.getSingleplayerServer().getWorldPath(
                    net.minecraft.world.level.storage.LevelResource.ROOT).getFileName().toString();
        }
        var server = mc.getCurrentServer();
        if (server != null) {
            return server.ip;
        }
        return null;
    }
}
