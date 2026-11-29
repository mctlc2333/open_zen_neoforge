# OpenZen — Minecraft 1.21.11 / NeoForge

[OpenZen](https://github.com/Margele/OpenZen)（原为 Forge 1.20.1 的客户端工具/辅助 mod）的非官方移植版，目标平台为 **Minecraft 1.21.11 + NeoForge**。

当前是一棵进行中的移植树，**尚未编译**。哪些部分已经重写、哪些能力被主动降级、还有哪些没做完，都逐条写在 `PORTING.md` 里。

## 这个 mod 是什么

- 模块化系统（战斗 / 移动 / 渲染 / 玩家 / 杂项 / 世界），带游戏内 ClickGUI、HUD 元素与配置系统。
- 行为由两层配合驱动：
  1. **字节码补丁层** —— `asm.patchify` 以 `-javaagent` 运行，在类加载期改写原版类（23 个 patch 类）。原版 mod 就是靠它挂 `Minecraft`、`GameRenderer`、`LivingEntity`、网络包处理等。
  2. **事件层** —— 内部事件总线（`TickEvent`、`Render2DEvent`、`GlRenderEvent`、`KeyEvent`、各类数据包事件等）。
- 本移植版额外让事件层可以直接由 NeoForge 喂入（`ClientTickEvent.Post`、`InputEvent.Key`、`RenderGuiEvent.Post`，见 `ZenClientEvents`），因此即使补丁 agent 缺失或只应用了一部分，客户端仍能正常 tick 与绘制；`ZenHooks` 保证两条路径不会同时触发。

## 环境要求

- Minecraft **1.21.11**
- NeoForge **21.11.x**（`gradle.properties` 中锁定为 `21.11.42`）
- **Java 21**（`build.gradle` 里已用 toolchain 强制）

## 目录结构

```
src/main/java/shit/zen/
  ZenClient.java          入口（@Mod，dist = CLIENT）
  ZenClientEvents.java    NeoForge 事件桥（tick / 按键 / HUD）
  ZenHooks.java           补丁层与事件桥的互斥仲裁
  render/gl/              兼容垫片：Tesselator、BufferBuilder、RenderSystem、
                          ZenRender、ZenPipelines、ZenTextures
  render/                 渲染器、DrawContext、Texture、圆角矩形、模糊、字体
  modules/, hud/, gui/    玩法与界面（平移到新版本，未做重新设计）
  utils/misc/ZenLang*.java  中文显示词典（英文原文即翻译 key，共 327 条）
  patch/                  asm.patchify 补丁类（注解签名已按 1.21.11 重定向；
                          有 3 处入口已停用，见 PORTING.md 第 6 节）
asm/patchify/             patchify 加载器与注解（未改动）
src/main/resources/assets/zen/   着色器、字体、贴图、音效
```

渲染说明：1.21.11 没有立即模式。旧几何代码被保留，但整体改道到一组同名垫片上（`Tesselator.getInstance().getBuilder() → begin(...) → vertex(...).color(...).endVertex() → end()`），在 CPU 侧三角化，每次 draw 提交一个 `RenderPass`。先保证正确，性能后续再优化。

界面语言：模块名、分类页签、设置项名与各类提示已全部中文化（`utils/misc/ZenLang.java` + 内置词典 `ZenLangZh.java` + `assets/zen/lang/zh_cn.json`，共 327 条）。内置词典优先，因此即使 Minecraft 语言设为英文，界面仍显示中文；`ZenLang.PREFER_CHINESE` 改 `false` 可改为跟随游戏语言设置。配置文件键名、命令参数与内部排序仍使用英文原名。汉字字形缺失时由 `GlyphPage` 逐字回退到内置苹方字体（Axiforma 这类拉丁字体本身不含中文）。

## 构建 / 运行

```bash
./gradlew runClient      # patchify agent 已作为 JVM 参数接入
```

没有 `reobfJar` 步骤：1.21.11 运行时本身就是 mojmap，`Bootstrap` 里旧的 SRG 重映射分支会自动跳过。

## 免责声明

这是供个人使用与技术研究的三方移植版本，与 Mojang、Microsoft 及 NeoForged 项目无关。使用风险自负，且仅应在允许此类客户端修改的服务器上使用。
