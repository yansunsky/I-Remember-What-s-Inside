package com.yansunsky.irwi.client;

import com.yansunsky.irwi.IRememberWhatsInside;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

/**
 * 客户端入口。该类的 {@code dist = Dist.CLIENT} 保证它不会在专用服务器上加载。
 */
@Mod(value = IRememberWhatsInside.MOD_ID, dist = Dist.CLIENT)
public final class IRememberClient {
    public IRememberClient(ModContainer container) {
        // 后续在此注册客户端配置、按键与渲染事件。
    }
}
