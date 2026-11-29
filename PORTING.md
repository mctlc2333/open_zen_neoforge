# OpenZen → Minecraft 1.21.11 / NeoForge 移植说明

本文记录这次移植的**事实依据、改造方式、已落地内容、主动降级项与剩余工作**。所有内容都是"已写入磁盘、未经编译验证"的状态描述，请不要把它当成"已验证可运行"的保证。

---

## 1. 目标与约束

- 源：`https://github.com/Margele/OpenZen`（Forge 1.20.1，客户端 mod "Zen"）
- 目标：Minecraft **1.21.11** + **NeoForge 21.11.x**，Java 21，ModDevGradle
- 用户约束：**不执行编译**（不跑 `gradlew build`），产物落在 E 盘
- 产物：`E:\MC-Ports\OpenZen-1.21.11-NeoForge`

## 2. 为什么这不是一次"改版本号"的移植

侦察结论（349 个 Java 文件、约 4.07 万行，其中 176 个文件接触 MC API）：

1. **加载器面极窄**——Forge 专有 import 只有 7 处。mod 主体用的是普通 MC 类。
2. **核心玩法依赖自研 ASM agent**——`asm.patchify` 通过 `-javaagent` 在类加载期改写原版字节码，共 23 个 `@Patch` 补丁类（`@Inject/@Overwrite/@WrapInvoke/@Transform`）。这不是事件监听型 mod，很多功能**只存在于字节码补丁里**。
3. **渲染层是版本级代差**——1.20.1 是立即模式（`Tesselator`+`BufferBuilder`+`RenderSystem.setShader`+手写 GL/Shader/FBO），1.21.11 换成 `RenderPipeline`/`GpuBuffer`/`RenderPass`，GUI 从 `PoseStack` 换成 `Matrix3x2fStack`，并且大规模 mojmap 改名与包重组。原代码有 29 个文件用低层 GL、523 处 GL/RenderSystem 引用。

因此策略是：**保留上层玩法逻辑与几何代码，只重写最底层实现**。

## 3. 架构：同名兼容层

新建 `shit.zen.render.gl` 包，提供与旧版同名的三个垫片类：

| 垫片 | 作用 |
|---|---|
| `Tesselator` | 单例 + 单 builder，`getBuilder()` 返回下面的 `BufferBuilder` |
| `BufferBuilder` | 顶点布局 `[x,y,z,u,v,r,g,b,a]`（STRIDE=9），`begin(Mode,VertexFormat)` → `vertex(...).color(...).endVertex()` → `end()`，`end()` 时在 CPU 侧做矩阵变换并按 mode 三角化 |
| `RenderSystem` | 影子状态（depth/blend/cull 标志）+ `setShader*` 空实现/转调，`enableScissor` 走 `ZenRender.pushScissor` |

配套：

- `ZenRender`：投影切换（GUI 正交 / 世界透视）、`mat(Object)` 归一化（接受 `Matrix4f`、`PoseStack`、`Matrix3x2fc`）、纹理绑定、tint、scissor、`submit(...)`（每次 draw 新开 `RenderPass` + uniform buffer）、以及 `push/pop/translate/scale/rotateZ` 的 pose 兼容层（同时吃 `Matrix3x2fStack` 与 `PoseStack`）。
- `ZenPipelines`：`UI_COLOR / UI_TEXTURED / WORLD_COLOR / WORLD_COLOR_DEPTH / WORLD_LINES / WORLD_LINES_DEPTH / WORLD_TEXTURED`，uniform block 名 `ZenMeshData`（`u_Projection`、`u_ModelView`），着色器资源在 `assets/zen/shaders/core/zen_position_color.*` 与 `zen_position_tex_color.*`（GLSL 330）。
- `ZenTextures`：1.21.11 没有裸 GL 纹理 id，改为 `GpuTextureView + GpuSampler` 包装成新的 `Texture` 类；提供 `createFromPng / createFromBufferedImage / create(NativeImage) / createFromStream / createWhite / resolveGameTexture`。
- 矩阵策略：modelView 恒为单位阵（顶点已在 CPU 侧变换好），只切投影矩阵——GUI 用 `setOrtho(0, w, h, 0, -1000, 1000)`，世界用 `gameRenderer.getProjectionMatrix(fov)`。

## 4. 已完成改造（按面）

**工程骨架**
- `build.gradle`（ModDevGradle 2.0.148、toolchain 21、`neoForge.version=21.11.42`、`runs client/server/clientData`、`-javaagent` jvmArg、obfuscate/native/dll 任务；**无 reobfJar**，1.21.11 运行时本身就是 mojmap）
- `settings.gradle`、`gradle.properties`
- `META-INF/neoforge.mods.toml`（`modLoader=javafml`、`displayTest=IGNORE_ALL_VERSION`），原 `mods.toml` 删除
- `pack.mcmeta` 使用 1.21.9+ 的新格式：`min_format: [75, 0]`、`max_format: 75`

**全局机械迁移**
- 包/类改名：`ResourceLocation→Identifier`、packet/projectile/vehicle/animal 包迁移、`VertexFormat.Mode.LINE_STRIP→DEBUG_LINE_STRIP`、`Tesselator/BufferBuilder/RenderSystem` 全部指向垫片
- 导入存在性普查后，剩余"缺失 import"只剩 2 个库类（`com.mojang.authlib.GameProfile`、`com.mojang.datafixers.util.Pair`），属正常依赖

**加载器接入**
- `ZenClient`：`@Mod(value="hey", dist=CLIENT)` + `ZenClient(IEventBus, ModContainer)`
- `Bootstrap`：保持原样（运行时探测 `Minecraft.tick`，NeoForge 下为 mojmap，SRG 重映射分支天然跳过）
- `MinecraftPatch`：删除 Forge `ModList` 自隐藏逻辑与延迟构造

**新增 NeoForge 事件桥（关键）**
- `ZenHooks`：`asmHooksActive` / `eventBridgeActive` 双标志，保证"补丁层能用就用补丁层，不能用就退事件层"，绝不重复触发
- `ZenClientEvents`：`ClientTickEvent.Post → TickEvent/PostMotionEvent`、`InputEvent.Key → KeyEvent`、`RenderGuiEvent.Post → Render2DEvent + GlRenderEvent(Renderer.render)`；在 `ZenClient.init()` 里注册到 `NeoForge.EVENT_BUS`
- 补丁侧 `MinecraftPatch`/`GameRendererPatch` 的 handler 首次执行即置 `asmHooksActive = true`，事件桥随后静默

**渲染层重写**
- `Texture`、`RoundedRectShader`（**圆角改 CPU 几何三角化**，`CORNER_SEGMENTS=8`，填充用 `TRIANGLE_FAN`、描边用 QUADS 环）、`BlurRenderer`、`StencilHelper`（空实现）、`Renderer`、`DrawContext`（自持 `PoseStack`；裁剪走 `GuiGraphics.enableScissor`）、`GlHelper`、`CustomFont`、`GlyphPage`、`ResourceLocationWrapper`
- `utils/render/RenderUtil`（713 → 约 560 行，PoseStack 形参统一改 `Object pose` + `ZenRender.mat`）、`RenderHelper`（弃 `blitShader`，改 `getColorTextureView()` + Sampler 组 Texture）、`TextureUtil`（返回 `Texture`）、`ProjectionUtil`（viewport 取 window 尺寸、`getProjectionMatrix(fov)`、`getMainCamera()`）
- 删除整包 `shit/zen/render/shader/**`（`ShaderProgram` 等）与 `BlurFbo/BlurShader/BlurFactory`

**GUI / 姿态层**
- `Render2DEvent`/`GlRenderEvent`/`RenderEvent` 的字段类型 `PoseStack → Matrix3x2fStack`
- 全树 `.pushPose/.popPose/.translate/.scale/.mulPose(Axis.ZP…)` 统一换成 `ZenRender.push/pop/translate/scale/rotateZ`（含 `guiGraphics.pose()` 链式调用）
- `X.last().pose()` → `ZenRender.mat(X)`
- GUI 侧 24 个文件的签名从 `PoseStack` 改 `Object`；3D overlay 模块改为自建 `new PoseStack()`
- `GuiGraphics` 构造改为 1.21.11 三/四参构造：`new GuiGraphics(mc, new GuiRenderState(), guiW, guiH)`

**物品类扁平化（1.21.11 删掉了 `SwordItem/PickaxeItem/ArmorItem/BookItem/BowlFoodItem/ItemNameBlockItem`）**
- 新增 `shit/zen/utils/game/ItemCompat`：`ItemTags` 判定剑/镐/斧/锹/锄，`DataComponents.EQUIPPABLE` 判护甲槽位，`ItemAttributeModifiers.forEach(ANY, …)` 累加 `ARMOR/ARMOR_TOUGHNESS/ATTACK_DAMAGE`，附魔加成 `0.5+0.5*level`
- 已接入 `ItemUtil`、`ChestStealer`、`InventoryManager`、`PlayerUtil`、`Stuck`、`BlockUtil`、`AutoTools`、`AutoWebPlace`、`ItemInHandRendererPatch`

**网络包迁移**
- 新增 `PacketUtil.useItemPacket(hand, seq)`，内部补 1.21.11 四参 `ServerboundUseItemPacket(hand, seq, yaw, pitch)`
- `ServerboundPlayerInputPacket(Input)`、`ClientboundAddEntityPacket`（`getUUID/getId/getType`）、`ClientboundLoginFinishedPacket`
- `ServerboundPickItemPacket` 在 1.21.11 消失 → `AutoOffHand` 的 `slot>=9` 分支整体降级 return

**其他**
- `TimerPatch` 重写为 `@Patch(DeltaTracker.Timer.class)` + `@Overwrite(method="advanceTime", desc="(JZ)I")`，反射读写 `lastMs/msPerTick/deltaTickResidual/deltaTicks`
- `PotionEspColor` 的 `ThrownPotion → AbstractThrownPotion`
- `SelfExtinguish` 改走 `ItemStack.use(...)` + `CommonHooks.onItemRightClick`

## 5. 主动降级项（请务必知悉）

| 原能力 | 移植后 |
|---|---|
| 圆角矩形 SDF 抗锯齿描边 | CPU 几何三角化，边缘锯齿变明显（`CORNER_SEGMENTS=8`） |
| 模糊 / 毛玻璃（FBO + 手写 shader） | 半透明近似；`BlurRenderer.renderBlur` 直接执行回调，`GaussianBlur` 只保留 CPU 阴影路径 |
| 模板缓冲（`StencilHelper`） | 全部空实现 |
| 自定义 `ShaderProgram` 体系 | 整包删除，改由 `ZenPipelines` 内置管线承担 |
| 鼠标按键钩子（`ForgeHooksClient.onMouseButtonPre/Post`，用于 KillAura/AutoClicker 的"合成点击"） | 删除。NeoForge 侧要等价实现需要 `MouseButtonInfo`，当前稀疏克隆里没有该类，风险过高，先停用 |
| `ServerboundPickItemPacket`（快捷栏取物） | `AutoOffHand` 该分支降级 |
| 一次性 blit 着色器 | 改 `Texture` + Sampler 绑定 |
| 3D overlay 空间 | 目前仍从 2D GUI 钩子绘制（见待办） |

## 6. 补丁层现状（23 个 patch 类，已逐条核对 1.21.11 签名）

核对方式：用 `E:\MC-Ports\mcdata\mcapi.tsv` 建 `类|方法 → 参数串` 索引，把每个注解的 `desc` 反解成参数串后比对；脚本 `E:\MC-Ports\tools\audit-patches.ps1` 可随时重跑（当前 45 条注解，除 3 条已知停用项外全部 `OK`）。同时全树 `net.minecraft.*` / `com.mojang.blaze3d.*` import 已 100% 落到 1.21.11 实际存在的类（缺失数 0）。

**已重定向（可继续注入）**

| patch | 1.21.11 变化 | 处理 |
|---|---|---|
| `BlockPatch` | `shouldRenderFace` 从 5 参（state/level/pos/side/neighborPos）收窄为 3 参 | 改 `(state, neighbor, side)`，XRay 判定不变 |
| `ChatScreenPatch` | `mouseClicked(double,double,int)` → `(MouseButtonEvent, boolean)` | 用 `event.x()/y()/button()` |
| `EntityRendererPatch` | `renderNameTag(...)` 消失，改 `submitNameTag(EntityRenderState, PoseStack, SubmitNodeCollector, CameraRenderState)` | 注入 `submitNameTag`，用 `state instanceof LivingEntityRenderState` 保持原有过滤 |
| `GameRendererPatch` | `getProjectionMatrix(double)` → `(float)` | desc `(D)`→`(F)`，形参改 `float` |
| `KeyboardHandlerPatch` | `keyPress(long,int,int,int,int)` → `(long,int,KeyEvent)` | 用 `net.minecraft.client.input.KeyEvent.key()`；与 Zen 自带同名事件类用全限定名区分 |
| `KeyboardInputPatch` | `KeyboardInput` 的 impulse 字段消失，改为 `ClientInput.moveVector`（Vec2）+ 不可变 `keyPresses` | 注入仍挂 `tick()V` TAIL，改写 `moveVector`，潜行缩放改乘在向量上 |
| `LevelRendererPatch` | `renderLevel` 换成 10 参（`GraphicsResourceAllocator`/`DeltaTracker`/3×`Matrix4f`/`GpuBufferSlice`/`Vector4f`…） | 按新签名接参；`PoseStack` 此时已不存在，事件暂带空 `Matrix3x2fStack` |
| `ItemInHandRendererPatch` | `renderArmWithItem` 的 `MultiBufferSource` → `SubmitNodeCollector`；`renderItem` 去掉 `leftHand` 布尔 | 同步改签名与 `renderItem(6 参)` 调用 |
| `PlayerPatch` | `drop(ItemStack, boolean, boolean)` → `drop(ItemStack, boolean)` | 去掉 `traceItem` |
| `LivingEntityPatch` | `hasEffect(MobEffect)` → `hasEffect(Holder<MobEffect>)`；`tickHeadTurn(FF)` → `(F)`；`hurt` 消失 | 前两者改签名与泛型（`activeEffects` 的 key 也变 Holder）；`hurt` 见下 |
| `TimerPatch` | `Timer` 变成内部类 `DeltaTracker.Timer` | 注解用 `DeltaTracker.Timer.class`，desc `(JZ)I` 与 1.21.11 一致（审计里的 MISSING 是工具对内部类命名 `$` 的盲区，非真实问题） |
| `MinecraftPatch` / `EntityPatch` / `ClientLevelPatch` / `LocalPlayerPatch` / `ItemPatch` / `PlayerTabOverlayPatch` / `HumanoidModelPatch` / `ItemInHandLayerPatch` / `FriendlyByteBufPatch` | 目标方法签名未变 | 只做 import/类型层面的既有迁移 |
| `BlockOcclusionCachePatch` | Sodium/Embeddium 内部类，不在 MC 索引内 | 保持 name-only 注入 + `Object` 形参，Sodium 缺席时自然不生效 |

**停用（保留类与说明，去掉注入，避免"永远匹配不上"的补丁污染注册表）**

| patch | 原因 | 重启入口 |
|---|---|---|
| `LivingEntityPatch` 的 `hurt` 注入 | `LivingEntity.hurt(DamageSource, float)` 在 1.21.11 不存在，伤害结算移到服务端 `hurtServer(ServerLevel, DamageSource, float)`，客户端只能看到实体事件 | `ClientboundEntityEventPacket` 或 `LivingEntity.animateHurt`；`DamageGlow` 的 `EntityHurtEvent` 因此暂时收不到 |
| `LivingEntityRendererPatch`（整类） | `render(...)` 被两阶段渲染取代：`extractRenderState` 填状态 → `submit(LivingEntityRenderState, PoseStack, SubmitNodeCollector, CameraRenderState)`；`Entity` 与 `MultiBufferSource` 在提交阶段都已不存在 | 头部/身体朝向的 `Mth.rotLerp/lerp` 包裹应重建在 `extractRenderState` 上，直接写回 `state.yRot/bodyRot/xRot`；`RenderEntityEvent` 本树当前无订阅者，故一并退休 |
| `PacketUtilsPatch` | `ensureRunningOnSameThread` 的 `BlockableEventLoop` 重载消失，客户端路径改为 `(Packet, PacketListener, PacketProcessor)`；`PacketHandlerUtil` 仍按 `BlockableEventLoop` 写 | 以 `PacketProcessor.isSameThread()/scheduleIfPossible(...)` 重写；客户端收包事件目前由未改动的 `ConnectionPatch` 提供，故不影响 |

## 7. 剩余工作（按优先级）

1. **世界空间 overlay 迁移**：`Backtrack / KillAura / Scaffold / AntiTNT / AntiWeb / AutoWebPlace / BlockLava / BlockWater / ExtinguishFire / ChestESP / DamageGlow / Projectiles(3D) / XRay` 目前仍从 GUI 钩子拿 `new PoseStack()` 在当前投影下绘制，语义上应迁到 `RenderLevelStageEvent`（带 `LevelRenderState` 与 `modelViewMatrix`）+ `ZenRender.useWorldSpace()`。
2. **补丁层被停用的三处功能回补**（见上表"重启入口"）：朝向动画、伤害发光、收包直通。
3. **`ZenRender.submit` 性能**：每次 draw 新开 `RenderPass` 与新 uniform buffer，正确但开销高，待做批合并/复用。
4. **遗留细节**：`DamageGlow` 用了 `RenderType.entityTranslucentEmissive`（需确认 1.21.11 `renderer.rendertype` 包内是否存在）；`GlHelper.wrapTexture/drawPlayerHeadRounded` 未逐处回看；`FontRenderer.getId()` 语义已变（现为自有 id）；若干 `import PoseStack` 已成未使用 import。
5. **未编译**：按用户要求没有跑 `gradlew build`，所以上表之外仍可能存在零散编译错误（命名/重载/泛型）。

## 8. 怎么构建与运行

```bash
# 只做配置检查 / 生成 IDE 工程（不产出 jar）
./gradlew --dry-run
./gradlew genSources          # 需要能访问 maven.neoforged.net

# 客户端调试运行（build.gradle 已把 patchify agent 作为 jvmArg）
./gradlew runClient
```

注意两条环境事实：

- 当前机器上 `maven.neoforged.net`、`docs.neoforged.net` **超时不可达**，`github.com` / `raw.githubusercontent.com` / `piston-data.mojang.com` 可达。首次构建需要能访问 NeoForge 的 maven 仓库。
- 1.21.11 运行时是 mojmap，所以 **不需要 reobfJar / 不需要 SRG 重映射**，`Bootstrap` 的旧 SRG 分支会自动跳过。

## 9. 判定 1.21.11 API 的方法（后续维护用）

本地已有官方 mojmap 数据：

- `E:\MC-Ports\mcdata\client-1.21.11.txt`（原始 mojmap）
- `E:\MC-Ports\mcdata\mcapi.tsv`（13.5 万条：`类\t方法\t返回\t参数串`，字段行 `<field> 类型 名称`）
- `E:\MC-Ports\mcdata\classes.txt`（10291 个 MC 自身类全名）

```powershell
# 某个方法是否存在 / 签名
Select-String -Path E:\MC-Ports\mcdata\mcapi.tsv -Pattern '^net\.minecraft\.client\.Minecraft\t(renderBuffers|font)\t'
# 某个类是否存在
Select-String -Path E:\MC-Ports\mcdata\classes.txt -Pattern 'ThrownPotion'
```

参考实现（本地，未随包交付）：`E:\MC-Ports\ref-meteor-111`（Meteor 1.21.11 分支，1.21.11 渲染黄金蓝本）、`E:\MC-Ports\ref-neoforge`（NeoForge `1.21.11` 分支，事件与 patch 权威参考）。

## 10. 中文界面（i18n）

**原则**：英文显示字符串本身即翻译 key。内部标识不翻译——配置文件的键名、`./toggle` 的命令匹配、`Comparator.comparing(Module::getName)` 的排序、`bindName.equalsIgnoreCase("None")` 之类判断，全部仍按英文原名；只有"画出来 / 打到聊天栏"的路径改道。

**三层实现**

| 层 | 文件 | 作用 |
|---|---|---|
| 查表入口 | `src/main/java/shit/zen/utils/misc/ZenLang.java` | `t(key)` / `t(key, args)` / `module/setting/category/has`；先查内置中文词典，未命中再走 MC 的 `I18n`，最后回落英文原文 |
| 内置词典 | `src/main/java/shit/zen/utils/misc/ZenLangZh.java` | 由 `zh_cn.json` 生成、编译进客户端的 `HashMap`，共 327 条。**这样即使玩家 Minecraft 语言是英文，界面也是中文**（只走资源包路线的话会静默回落英文）。类头字段 `ZenLang.PREFER_CHINESE` 置 `false` 即可改为跟随游戏语言 |
| 资源包 | `src/main/resources/assets/zen/lang/zh_cn.json`（同份镜像在 `assets/hey/lang/zh_cn.json`） | 走 MC 正常语言加载，玩家切到简体中文时同样生效；`en_us.json` 故意不建，英文 key 即自身 fallback |

**生成脚本**：`E:\MC-Ports\tools\gen-zenlang.ps1` —— 改完 `zh_cn.json` 后跑一遍，会自动重写 `ZenLangZh.java` 并同步 `assets/hey/lang/` 镜像。别手改 `ZenLangZh.java`。

**覆盖范围**（67 个模块名、9 个分类页签、189 个设置项名 + 界面零散文案，共 327 条键）

- 分类页签：`gui/newclickgui/CategoryPanel`、`gui/legacy/CategoryPanel`
- 模块名：`ModuleElement`、`ModuleButton`、`SettingsPanel`（标题/描述/toast）、`ModuleListPanel`（标题/副标题/搜索/toast）、`KeybindOverlay`、`KeyBindsHud`、`ModuleListHud`
- 设置项名：`BooleanComponent`/`ModeComponent`/`MultiSelectComponent`/`NumberComponent`、四个 `*SettingElement`、四个 `*SettingRenderer`、`SettingRendererRegistry`
- 文案：搜索框占位、`KEYBIND`/`Module:` 提示、按键绑定与清除提示、`On/Off` toast、缩放切换提示、`Username:`/`Branch:`/`Updated:`、水印 `beta`/`Singleplayer`/`Default Config`、`Hotkeys`、`Playerlist`、`Done!`/`Sending you to next game...`、`Find an ender pearl!`/`Found a lightning strike!`、`./toggle` 的 `已切换 %s。` 与 `无效的模块。`、数字设置 `已设为 …`、`输入无效，已取消编辑`、玩家列表的"使用了神斧"告警

**字体**：模块名与设置项名用的 `Axiforma`、`Poppins` 这类字体没有汉字字形，直接画中文会变成空白。现在 `GlyphPage.getFontForChar(char)` 逐字判定：主字体 `canDisplay(c)` 失败时借用内置 `pingfang_sc_regular.ttf`（`FontStore.loadCjkFont(size)` 按当前缩放尺寸派生，懒加载、只读一次）；主字体本身支持中文（如 `PINGFANG_16/18`）时完全不启用回退。代价是汉字按 `pageSize=256` 分页建图集，首屏中文标签会多建几张图集，内存与首帧开销比纯英文高。

**注意点**

- 搜索框两种语言都能命中：过滤条件是 `module.getName() + " " + ZenLang.module(...)`。
- `ZenLangZh` 是 `HashMap`，键按英文原文精确匹配（含尾随空格，如 `"Module: "`、`" bound to "`），改 key 时必须与代码里的字面量逐字一致。
- 带占位符的键（如 `Toggled %s.`、`Switching scale from %.0f%% to %.0f%%`）由 `String.format` 填充；格式化失败会退回未填充的模板，不会抛到渲染循环里。
- 曾经踩过的坑：批量正则替换 `.getName()` 时把 receiver 吃掉，产出 `ZenLang.module(.getName())`、`this.ZenLang.setting(...)` 这类坏语法（约 20 个文件受影响，已逐一修回）。以后做这类改道，改完必须扫一遍 `ZenLang\.\w+\(\.`、`.ZenLang.`、`this.ZenLang.` 三种坏形。

## 11. 在 GitHub Actions 上编译

本地不跑构建的条件下，让 GitHub 的机器来编译。仓库里已放好工作流 `.github/workflows/build.yml`。

**工作流做了什么**

| 步骤 | 说明 |
|---|---|
| `actions/checkout@v4` | 拉代码 |
| `actions/setup-java@v4`（temurin 21） | MDG 需要 JDK 21 toolchain |
| `gradle/actions/setup-gradle@v4` | 缓存 `~/.gradle`：wrapper 发行包、NeoForge userdev、Minecraft 资源，第二次起快很多 |
| `sed -i 's/\r$//' gradlew && chmod +x gradlew` | 仓库在 Windows 上写的，去掉 CR 并补可执行位（否则 `bad interpreter`） |
| `./gradlew compileJava --stacktrace` | 先只编译主源码，几秒内就能暴露编译错误，不用等整包 |
| `./gradlew build --stacktrace` | 完整流程：`processResources`（展开 `neoforge.mods.toml`/`pack.mcmeta`）→ `jar` → `obfuscateClasses` |
| `actions/upload-artifact@v4` | 上传 `build/libs/*.jar`，保留 14 天 |

另有一个 `native` job（`windows-latest`），产出热注入用的 EXE/DLL，见 §12。


**配套改动**

- `gradle/wrapper/gradle-wrapper.properties`：`8.8 → 8.14.3`。MDG 2.0.148 需要 Gradle 8.6+，8.8 处在边界上；8.14.3 对 Java 21 与 MDG 2.0.x 都是安全区间（Gradle 9 反而可能要求 MDG 3.x）。
- `.gitattributes`：`gradlew text eol=lf`、`gradlew.bat text eol=crlf`，防止 Windows 上提交后 CI 拿到 CRLF 的 shell 脚本。
- `.gitignore`：加了 `/mapping/zen-orignial.jar`（34MB 上游参考 jar，构建用不到；`mapping.srg` 仍随包，Bootstrap 运行时要用）。

**推送**

```powershell
cd E:\MC-Ports\OpenZen-1.21.11-NeoForge
git init -b main
git add .
git commit -m "1.21.11 NeoForge port"
git remote add origin https://github.com/<你的账号>/<仓库名>.git
git push -u origin main
```

推上去即触发；之后每次 push / PR 都会跑，也可以在 Actions 页点 "Run workflow" 手动触发。

**迭代历史与结果**

这棵树第一次跑时必然是红的，报的都是真实编译错误（`mcapi.tsv` 只能证明符号存在，证明不了重载、泛型、参数类型都对得上）。实际走了 6 轮：

| 轮次 | run | 提交 | 错误数 | 主要症结 |
|---|---|---|---|---|
| 1 | 46250976305 | `8b0172d` | 100（javac 默认上限） | Lombok 全灭：`-proc:none` 把注解处理器关掉了 |
| 2 | 46251771850 | `2da8c90` | 100（仍被上限截断） | Lombok 恢复，开始暴露真实 API 差异 |
| 3 | 46254335145 | `713e192` | 167 | `Inventory.selected`、`InputConstants.isKeyDown` 参数、motion packet、`Direction`、`RenderPipeline.Builder` |
| 4 | 46255219228 | `181b196` | 34 | 上一轮批量改道后残留：`Direction` 用的是字段不是方法、`ItemAttributeModifiers` |
| 5 | 46255552526 | `fd39562` | 3 | `NoSlow` 的按键状态还传着 `long handle` |
| 6 | 46255727936 | `6cbd31a` | 0 | **通过**：`compileJava` + `build` 全绿，产物 `hey-1.0.jar`（13.6MB，432 个 class，`mapping.srg` 20MB 已打入） |

两个让 CI 可用的关键改动（已在 `build.gradle`）：

- `options.compilerArgs.removeAll { it == '-proc:none' }` —— 某些工具链/插件会注入这个参数，注解处理器一关，Lombok 的 getter/setter 就全部消失，表现成"几百个 cannot find symbol"的假象。这是第一轮 100 个错误的真正根因。
- `options.compilerArgs.addAll(['-Xmaxerrs','2000'])` —— javac 默认只报 100 条，一轮只能看到冰山一角；放开上限后一轮能看到全部 167 条，修起来是"按主题批量改"，而不是一次改一个文件。

后面的循环已经固化下来（`E:\MC-Ports\tools\ci-fetch.ps1` 就是这套的自动化版本）：改 → push → 等 8~10 分钟 → 抓 `Compile main sources` 步骤的日志 → 按文件聚合 error → 按 API 主题批量改。日志走 `GET /repos/{repo}/actions/jobs/{job_id}/logs`（纯文本，不是 zip），每行前缀是 ISO 时间戳，剥掉后再匹配 `*.java:NNN: error:`。同一错误在日志里会出现三次（`compileJava` 与 `build` 里各跑一遍，加上 summary 回显），统计前先去重。

**只想在本地试一次（可选，与你"不要编译"的约束冲突）**

```powershell
cd E:\MC-Ports\OpenZen-1.21.11-NeoForge
.\gradlew compileJava
```

本机访问不到 `maven.neoforged.net`，会卡在依赖下载，所以这条基本只在能连外网的环境有用。
## 12. 产物形态：jar 是载荷，真正的入口是 EXE

这个客户端的"热注入"不是靠 Mod 加载器装载的，交付物有三层，缺一不可：

| 层 | 文件 | 作用 |
|---|---|---|
| 注入器 | `OpenZenLoader.exe`（Qt6 界面，`requireAdministrator` 清单） | 枚举 `javaw.exe`，`OpenProcess` + `VirtualAllocEx` + 手写 manual mapper 把 DLL 映进目标进程（不落盘、不走 `LoadLibrary`） |
| 载荷 DLL | `OpenZen.dll` | 在宿主进程里 `JNI_GetCreatedJavaVMs` 取 JVM，用 `JVMTI`/attach 起一个 agentmain，从自身 RCDATA 里释放 `zen.jar` 并交给 classloader |
| Java 载荷 | `zen.jar`（构建名 `hey-1.0.jar`） | 真正的客户端逻辑 + `asm.patchify` 字节码改写 |

所以 `hey-1.0.jar` 单独丢进 `mods/` 只能是"能跑一部分"，而热注入链路需要 exe+dll。`OpenZen.dll` 用 `/MT` 静态链接 CRT（manual mapper 假定 CRLF 基址一致，`vcruntime140` 不满足这个假设，会直接崩），归档时 DLL 和 jar 都嵌进了资源里。

**CI 怎么建**

`native` job 的关键点：

1. `./gradlew.bat stageNativeJar` —— 走完 `jar` + `obfuscateClasses`，把混淆后的 jar 复制成 `native/zen.jar`，并生成 `native/dll/src/generated_names.h`；**native 编译器依赖这些生成物，顺序不能反**。
2. Qt 用 `jurplel/install-qt-action@v4` 拉预编译包，不走 `vcpkg.json` 里的 `qtbase`——vcpkg 会从源码编 Qt，单这一项就 ~1 小时。
3. `cmake -S native -B native/build -A x64 -DCMAKE_PREFIX_PATH="$env:QT_ROOT_DIR"` → `cmake --build native/build --config Release --parallel`。
4. `windeployqt` 把 Qt 运行时 DLL 铺到 exe 旁边，否则双击报"缺少 Qt6Widgets.dll"。

**踩到的坑**：Qt 6.5.3（`win64_msvc2019_64`）在 MSVC 2022 + Release（`_ITERATOR_DEBUG_LEVEL=0`）下，`qvarlengtharray.h` 引用的 `stdext::checked_array_iterator` 不存在，几百条 `C3861/C2065` 全部指向 Qt 自己的头文件。换 Qt 6.8.2 `win64_msvc2022_64` 后一次通过，不需要改任何 `_ITERATOR_DEBUG_LEVEL`。

**验证过的结果**（run `46264315035` / commit `aa9bc18`，两个 job 全绿）

- `OpenZenLoader.exe` 13.5 MB（内含 DLL RCDATA）
- `OpenZen.dll` 13.2 MB（内含 `zen.jar` RCDATA）
- `native/dist/` 18 个文件 32 MB：exe + Qt6Core/Gui/Widgets/Network/Svg + `platforms/qwindows.dll` + `styles`/`imageformats`/`tls` 插件 + `opengl32sw.dll`
- artifact：`openzen-native`（84 MB，含 dll/exe/jar/dist 与 `OpenZenLoader-win64.zip`）

**运行时命名体系**：NeoForge 1.20.2 之后的生产环境改用 Mojang 官方名（类名和成员名都是 mojmap 名，SRG 名不再出现在运行期），这也正是 MDG 没有 reobf 任务的原因。因此 `Bootstrap.detectSrgRuntime()` 在 NeoForge 客户端里会走 mojmap 分支，`mapping.srg` 不会被加载；它现在有两个用途：①兼容"类名已反混淆、成员仍是 SRG 名"的旧式环境；②作为 §13 里补丁校对脚本的符号表。
## 13. 1.21.11 的映射文件与"补丁是否真能命中"

**为什么旧的 `mapping.srg` 必须换**：原来那份是 Forge 1.20.1 的 `joined.srg`（104048 行），左侧是 `net/minecraft/.../m_90565_` 这类 SRG 名，右侧才是 mojmap 名。1.21.11 的包结构、类名、方法名全部变过一遍，拿它当符号表查什么都是空。

**怎么重新生成**（`tools/gen-srg.ps1`）：

输入用官方 ProGuard 映射 `client-1.21.11.txt`（`obf -> mojmap`，从 piston-data 取），输出方向与 Forge 的 srg 建法一致——左侧运行时名，右侧 mojmap 名，`Bootstrap` 的解析器读的正是这个方向：

```
CL: gfj net/minecraft/client/Minecraft
FD: gfj/r net/minecraft/client/Minecraft/level
MD: gfj/x ()V net/minecraft/client/Minecraft/tick ()V
```

关键点：方法行要写**两份描述符**。ProGuard 文件里参数类型写的是 mojmap 名（`net.minecraft.world.entity.LivingEntity`），而左侧要的是混淆名，所以生成时得先建 `named→obf` 双向表，再把每个参数/返回值翻成 obf 内部名（`Lgfj;`），否则 srg 的 desc 段是错的。生成结果：

| | 1.20.1 旧文件 | 1.21.11 新文件 |
|---|---|---|
| CL / FD / MD | 7436 / 33135 / 63477 | 10291 / 45679 / 89557 |
| 体积 | 20 MB | 17.5 MB |

（旧文件的 MD 数明显少于 CL×成员数，因为 Forge 那份 srg 是"按方法去重后再展开"的合并格式，并不逐类列举；新文件是逐类全量导出，所以行数、类数都对得上 `client-1.21.11.txt`。）

**但 srg 解决不了"注解写错"**：`@Inject(method="render", desc="(FJZ)V")` 这类字符串编译期完全不受检查，版本一变就静默失效。所以另写了 `tools/verify-patches.ps1`：把 srg 的 mojmap 侧当符号表，扫 `shit/zen/patch` 下所有 `@Patch` 类的 handler 注解，按 `Bootstrap` 相同的三级策略判定（精确 `owner/name+desc` → 全局 `name+desc` 唯一 → 未命中），并且会先抹掉注释，避免把已经 DISABLED 的块算进去。

**本次跑出来的真实命中率**：55 个 handler → 51 精确命中、1 个 name-only（Sodium 的 `BlockOcclusionCache`，我们的映射里没有第三方 mod 类，属预期）、3 个失效，逐条修完：

| 补丁 | 1.21.11 实际情况 | 处理 |
|---|---|---|
| `GameRendererPatch#render` | 签名变成 `render(DeltaTracker, boolean)`，`Gui.render` 也变成 `(GuiGraphics, DeltaTracker)` | 注解 desc 与 `@At` 内层 desc 一起改；handler 参数从 `(float, long, boolean)` 改成 `(DeltaTracker, boolean)`，partialTick 用 `deltaTracker.getGameTimeDeltaPartialTick(true)` |
| `ConnectionPatch#sendPacket` | `(Packet, PacketSendListener)` → `(Packet, ChannelFutureListener, boolean)` | 改 desc；handler 只读 `ALOAD 1`（Packet），不受影响 |
| `LivingEntityPatch#tickHeadTurn` | 返回类型从 `F` 变成 `void`（`tickHeadTurn(float)`） | 改 desc 为 `(F)V`；WrapInvoke 包的是内部的 `Entity.getYRot()`，返回 float 仍然合法 |
| `FriendlyByteBufPatch#readComponent` | 方法已不存在，组件 I/O 改走 `ComponentSerialization` / StreamCodec | 停用，注释写明重做得在包层包 StreamCodec |
| `HumanoidModelPatch#setupAnim` | `(LivingEntity, float×5)` → `(HumanoidRenderState)`，且 render state 里没有 entity 引用 | 停用，注释写明要改成读 `state.xRot` + 在填充 render state 的渲染器里做玩家判定 |
| `LivingEntityPatch#hurt` | 依旧 `hurtServer(ServerLevel, ...)`，客户端没有 `hurt` | 保持停用（原有注释） |

**结论边界**：这只能证明"注解指向的方法在 1.21.11 里存在、描述符对得上"，不能证明注入点语义正确（比如 `tickHeadTurn` 里到底有没有 `getYRot` 调用、`@At` 的 invoke 目标是否还在那个方法体里）。后者要在真实客户端跑一遍看日志里的 `Patch handler ... will not run` 才算数。

**CI 已加一步**：`pwsh -NoProfile -File tools/verify-patches.ps1 ...`，Minecraft 侧出现 MISS/AMBIGUOUS 就让 job 失败，避免以后改签名时又静默失效。