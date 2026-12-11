# I Remember What's Inside（记忆中的箱子）

在容器可见的一侧浮现一块面向玩家的面板，显示你**上一次关闭它时**里面的物品和数量，以及**上次打开的时间**。

> 模组只需安装在客户端。

---

## 目标功能

- 打开并关闭容器后，靠近或注视它时会显示上一次关闭时的物品、数量和时间。
- 支持箱子、木桶、熔炉、烟熏炉、发射器、讲台、潜影盒等可打开的原版方块容器。预览按实际菜单排列，箱子、炉类、发射器等使用对应的原版容器区贴图。
- 能关联到方块且提供标准槽位的第三方菜单会自动采集，并按实际坐标绘制通用槽框。旧版有效记忆可以继续读取，误关联到陶罐的物品栏记忆会在读取对应分区时清理。
- 各位置的记忆独立保存。不同颜色的潜影盒归为同一容器类别，配置面板将在下一版提供。
- 记忆按存档或服务器及维度保存于客户端。第三方自定义界面如果不提供标准槽位，需要单独适配。

## 视觉参考

容器旁浮现物品面板的视觉呈现参考了 Hackartem 的模组（All Rights Reserved）。本模组独立实现渲染并使用原版容器贴图。[Chest Preview](https://modrinth.com/mod/chest-preview)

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
