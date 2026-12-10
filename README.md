# I Remember What's Inside（记忆中的箱子）

在容器方块上方悬浮一个面板，显示你**上一次关闭它时**里面的物品，以及**上次打开的时间**。

> **第一阶段为纯客户端实现**：只需在客户端安装，服务器不需要装这个模组。

---

## 目标功能

- 把准星指向箱子（以及后续要支持的其他容器）时，在方块上方浮空显示一个物品面板。
- 面板内容 = **上次关闭该容器时**的内部物品快照，而不是当前内容。
- 面板上额外显示 **上次打开的时间**——这是与参考模组最主要的差异点。

## 明确不做（第一阶段）

- 不做服务端同步、不写网络包，因此换客户端或换存档不会跨设备保留记忆。
- 不修改容器本身的行为（不会真的往箱子里写东西）。
- 不兼容其它模组的自定义容器界面（后续按需扩展）。

## 视觉参考

视觉表达参考自 **Chest Preview**（作者 Hackartem，Modrinth 发布，All Rights Reserved）。
本项目**只借鉴它的视觉呈现方式**（在方块上方贴出原版容器面板的观感），
实现逻辑完全独立，未复制、未包含其任何代码或美术资源。

## 构建

```powershell
# 编译
.\gradlew.bat compileJava

# 构建成品 jar（输出在 build/libs/）
.\gradlew.bat build

# 启动开发客户端
.\gradlew.bat runClient
```

- Minecraft：1.21.1
- NeoForge：21.1.235
- Java：21
- 构建工具：ModDevGradle 2.0.141

## 目录结构

```
src/main/java/com/yansunsky/irwi/
├── IRememberWhatsInside.java     # 模组主类（公共侧）
└── client/
    └── IRememberClient.java      # 客户端入口
src/main/templates/META-INF/
└── neoforge.mods.toml            # 模组元数据模板（构建时展开占位符）
```

## 本地目录约定

以下目录**不纳入版本控制**（见 `.gitignore`）：

| 目录 | 用途 |
| --- | --- |
| `libs/` | 本地依赖 jar |
| `docs/` | 本地参考资料，含参考模组 jar |
| `run/` | 开发环境运行目录 |
| `build/`、`.gradle/` | 构建产物与缓存 |

## 名称

| 语言 | 名称 |
| --- | --- |
| 中文 | 记忆中的箱子 |
| English | I Remember What's Inside |
| modid | `irwi` |

## 作者

yansunsky

## 许可

All Rights Reserved（最终许可待定）。

本项目基于 NeoForged MDK 模板创建，模板自带的 MIT 许可文件已在初始化时移除，其条款不适用于本项目源码。
