package com.yansunsky.irwi;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

/**
 * I Remember What's Inside —— 在容器方块上方悬浮显示它上次被关闭时的物品。
 * <p>
 * 第一阶段为纯客户端模组：所有逻辑都在客户端侧完成，服务端无需安装。
 * </p>
 */
@Mod(IRememberWhatsInside.MOD_ID)
public class IRememberWhatsInside {
    /** 模组 ID，需与 gradle.properties 中的 mod_id 及 neoforge.mods.toml 保持一致。 */
    public static final String MOD_ID = "irwi";

    public static final Logger LOGGER = LogUtils.getLogger();

    public IRememberWhatsInside(IEventBus modEventBus, ModContainer modContainer) {
        // 本阶段脚手架不注册任何内容，后续在此挂接客户端渲染与事件。
    }
}
