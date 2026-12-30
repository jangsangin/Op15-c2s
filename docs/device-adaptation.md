# 适配接口与版本基线

## 适配原则

- **纯契约扫描，不锁机型**：`DeviceProfile.kt` 已移除 `Build.MODEL` / `forModel()` 机型表，Hook 时直接按反射契约探测并缓存；日志中的 `source=contract-scan` 记录实际命中的契约与拒选原因。
- **按 APK 版本号维护基线**：新增或对比 ROM 时，仅记录目标 APK 的包名、`versionName` 与 `versionCode`，不再按设备型号维护分支。
- **混淆字段自适应**：对经 R8 混淆的桌面底层模糊类与 `SystemUIPlugin` 流体云容器，优先走已验证快路径，未命中时按字段类型与结构自动扫描并缓存。

## 已验证 ColorOS 17 APK 版本基线

当前基线与 Hook 契约均基于 **ColorOS 17（Android 17 / API 37）** 实机及 ROM 包核对；ColorOS 16 及更早大版本未做实机或 APK 验证，暂不保证兼容。

| APK | 包名 | versionName | versionCode | 命中契约 / 关键字段 | 备注 |
| --- | --- | --- | --- | --- | --- |
| `SystemUI.apk` | `com.android.systemui` | `17.99.02.1020` | `179902` | `PLATFORM_BLUR`（平台模糊） | 来自 `17.0.2.302` `system_ext.img`（SHA-256 `d529e252…`）；42/44 目标类精确命中（`OplusCloseAll` 为前缀，`OplusVolumeSettingsButtonMaterialHost` 仅旧契约使用） |
| `SystemUI.apk` | `com.android.systemui` | `17.99.02.1020` | `179902` | `PLATFORM_BLUR`（平台模糊） | 来自 `17.0.2.300` `system_ext.img`（Find X9 Ultra / OnePlus 15R，SHA-256 `97c79006…`）；全部 41 个非旧契约核心类与 `OplusVolumeDialogView$initODICaptionsH$1.sideAccessoryHosts()` 命中 |
| `SystemUI.apk` | `com.android.systemui` | `17.99.02` | — | `PLATFORM_BLUR` / `LEGACY_DYNAMIC_BLUR` | 见下方 `2026-10-05` 历史对比记录 |
| `SystemUIPlugin.apk` | `com.oplus.systemui.plugins` | `17.000.002` | `17000002` | `r8.t41.l`、`InstantContainer`（`h`/`q`） | 来自 `17.0.2.302` 与 `17.0.2.300`（Find X9 Ultra）`system_ext.img`（SHA-256 完全一致：`7ea667f2…`）；全部 Hook 契约直接匹配 |
| `OplusLauncher.apk` | `com.android.launcher` | `17.6.5` | `170060005` | `v/G/l/e` + `H`/`c`（`defpackage.ws0` → `com.oplus.posteffect.drawable.b.n(qt0, b34)` → `is0` → `a`） | 快路径 1（SHA-256 `898d63df…`）；`zi0.a → lf2(a: Bitmap, b: boolean)`、`qt0` 为 `BlurParam` 且 `c` 为 `blurRadius`；`RenderEffectDrawable`（含 `type=13` 分类路径 `refreshAllCategoryEffectDrawableParam`）、`OplusAllAppCategoryTabView`、`AllAppsBlurUtils`、`BlurUtils.getBlurColorParams(Context)` 均匹配 |
| `OplusLauncher.apk` | `com.android.launcher` | `17.6.3` | `170060003` | `v/G/l/e` + `H`/`c`（`defpackage.ls0` → `com.oplus.posteffect.drawable.b` → `a`） | 来自 `17.0.2.302` `system_ext.img`；与 `17.6.4` 快路径完全一致 |
| `OplusLauncher.apk` | `com.android.launcher` | `17.6.4` | `170060004` | `v/G/l/e` + `H`/`c`（`defpackage.is0`、`com.oplus.posteffect.drawable.b.n(et0, g34)` → `a`） | 快路径 1；已由 `17.0.2.300` `system_ext.img`（Find X9 Ultra，SHA-256 `c612d59a…`）通过 REA 核对，`pi0.a → af2(a: Bitmap, b: boolean)`、`et0` 无参构造且 `c` 为 `blurRadius` |
| `OplusLauncher.apk` | `com.android.launcher` | `17.5.5` | — | `q/B/k/d` + `H`/`c` | 快路径 2 |
| `OplusLauncher.apk` | `com.android.launcher` | `17.5.4` | `170050004` | `q/B/k/d` + `C`/`c`（`defpackage.gs0`、`com.oplus.posteffect.drawable.b.m(at0, e24)` → `a`） | 快路径 2（SHA-256 `57a7a49e…`）；`BlurParam` 字段为 `C:at0`（无参构造、`c` 为 `blurRadius`），由自适应扫描命中；`RenderEffectDrawable` 与 `BlurUtils.getBlurColorParams(Context)` 均匹配 |

---

## SystemUI 适配接口

### 1. 音量面板契约探测（`DeviceProfile.kt`）

Hook `com.android.systemui` 时，依次按以下优先级执行纯反射契约扫描：

1. **`PLATFORM_BLUR`（平台模糊契约，优先）**
2. **`LEGACY_DYNAMIC_BLUR`（旧版描边契约，回退）**

两套契约均要求 `OplusVolumeDialogView` 具备通用容器字段：`mDialogView`、`mVolumeRecyclerview`、`volumeListAdapter`、`volumeInteractor`、`mMoreRowStreamLl`，以及 `OplusVolumeSeekBar.mMaterialHost`。

| 契约项 | `PLATFORM_BLUR`（平台模糊） | `LEGACY_DYNAMIC_BLUR`（旧版描边） |
| --- | --- | --- |
| 面板背景宿主与字段 | `OplusVolumeDialogView.blurHostHelper.panelBackground` | `OplusVolumeDialogView.mVolumeBackgroundBlurDrawable` |
| 滑块可见边界方法 | `mMaterialHost.resolveVisualShapeInto(Rect)` | `mMaterialHost.resolveVisualCapsuleInto(Rect)` |
| 独立描边宿主类 | 不要求（保留平台材质渲染；包内存在 `OplusVolumeSettingsButtonDrawableHelper`） | 要求 `com.oplus.systemui.volume.utils.material.OplusVolumeSettingsButtonMaterialHost` 存在 |

两套契约均不匹配时不安装音量面板 Hook，并记录 `detectionSummary`。

侧边快捷按钮宿主（`SoundbarModule.installAccessoryHostsHook`）自动按序探测以下合成内部类，要求存在 `this$0`（指向 `OplusVolumeDialogView`）与返回 `List` 的 `sideAccessoryHosts()`：
- `OplusVolumeDialogView$blurHostHelper$1`
- `OplusVolumeDialogView$initODICaptionsH$1`

### 2. 其余 SystemUI 核心 Hook 类（`SoundbarModule.kt` / `NativeSystemUiGlass.kt`）

- **音量**：`OplusVolumeDialogImpl`、`OplusVolumeDialogView`、`OplusVolumeSeekBar`、`OplusVolumeRow`、`VolumeListAdapter`、`IconAbility`、`VolumeLayoutUtil`、`VolumeItemAnimator`、`OplusVolumeSideAccessoryButton`、`VolumeBlurManager`、`VolumeBlurConfigWriter`、`OplusVolumeBlurDrawableFinder`、`VolumeAnimUtil`
- **通知 / 模糊 / Scrim / 流体云宿主**：`NotificationBackgroundViewExtImp`、`KeyguardStackingBackgroundControl`、`NotificationStackScrollLayout`、`ViewBlurManager`、`PlatformBlurManagerImpl`、`SeedlingPluginManager`、`ScrimControllerExImp`、`ScrimViewExImp`、`ScrimView`、`OplusCustomRow`、`NotificationSpotLightDelegate`、`NotificationMaterialShadowEdgeUtils`、`NotificationPlatFormBlurParamsManager`
- **前缀匹配类**：`com.oplus.systemui.statusbar.notification.OplusCloseAll`（实际命中 `OplusCloseAllController` / `OplusCloseAllButton`）、`com.oplus.systemui.separate.OplusQSSimpleHeader` 等
- **控制中心 / 媒体 / 锁屏**：`QSLottieAnimationView`、`LightStyleStrokeDrawable`、`OplusQsMediaBackgroundDrawable`、`MultiLightDrawable`、`CapsuleBackgroundHelper`、`StrokeView`、`OplusImmersiveBgContainer`、`OplusKeyguardBottomAreaViewBinder`、`CustomOplusKeyguardStyleClock`
- **底层渲染与通用控件**：`com.oplus.posteffect.drawable.BaseDrawable`、`com.oplus.posteffect.Blur` / `BlurDrawable` / `BlurParam`、`COUIShadowEdgeDrawable`、`COUISpotLightEffectDrawable`、`PasswordDialKeyBlurHolder`

---

## SystemUIPlugin 流体云适配接口

涉及类加载器由 `SeedlingPluginManager` 传入（`SoundbarModule.kt`）：

| 目标类 | Hook 方法 / 作用 |
| --- | --- |
| `com.oplus.systemui.plugins.seedling.card.ui.view.CardBackgroundView` | `onDetachedFromWindow()`、`setBlurRadiusFollowAlpha(float)` 及绘制同步 |
| `com.oplus.systemui.plugins.seedling.card.ui.view.CardGradientOverlayView` | 卡片渐变遮罩层识别 |
| `com.oplus.systemui.plugins.shared.template.page.view.PageBackgroundView` | 页面背景层识别 |
| `com.oplus.systemui.plugins.shared.template.component.media.view.MediaBackGroundView` | 媒体背景层识别 |
| `com.oplus.systemui.plugins.seedling.card.ui.view.InstantContainer` | `dispatchDraw(Canvas)`、`onDetachedFromWindow()` |
| `com.oplus.systemui.plugins.r8.t41` | 卡片背景初始化方法（见下） |

### 混淆自适应规则

1. **`InstantContainerFieldScanner`（顶层 `internal object`，`ConcurrentHashMap` 缓存）**：
   - `vrmField`：优先字段名 `q` 且声明类型或运行时类型含 `ViewRootManager` → 声明类型含 `ViewRootManager` → 运行时非空值类型含 `ViewRootManager`。
   - `targetViewField`（`View` 可赋值字段）：优先字段名 `h`（非空或唯一 `View` 字段）→ 已挂载（`isAttachedToWindow`）或有效尺寸（`width > 0 && height > 0`）→ 唯一非空 `View` 字段 → 字段名 `h`。
   - `isAttachedToWindow` / `width` / `height` 均以 `runCatching` 保护，避免 JVM 单元测试未 mock 方法报错。
2. **`com.oplus.systemui.plugins.r8.t41` 方法匹配**：
   - 优先匹配名为 `l` 的 3 参方法，首参可赋值 `android.view.View`。
   - 若方法名被 R8 改动，回退匹配任意 3 参 declared method：`(View, *ViewRootManager*, View)`。

---

## OplusLauncher 桌面与后台管理适配接口

### 1. 桌面 Hook 类（`SoundbarModule.kt` / `NativeLauncherGlass.kt`）

| 目标类 | Hook 方法 |
| --- | --- |
| `com.android.launcher3.uioverrides.states.blurdrawable.LayerBlurDrawable` | `draw(Canvas)`（`mBlurDrawable` 为底层模糊 Drawable，如 `17.6.3` 中的 `defpackage.ls0` → `com.oplus.posteffect.drawable.b` → `a`） |
| `com.android.launcher3.uioverrides.states.blurdrawable.RenderEffectDrawable` | `draw(Canvas)`、`setBackdropRenderEffect(RenderEffect, int)`（配合 `mRenderEffect`、`mBackdropMode` 防止分类与文件夹刷新时短暂覆写为原生模糊） |
| `com.android.launcher3.allapps.search.AllAppsBlurUtils` | `setBlurProgress(View, float)` |
| `com.android.launcher3.allapps.OplusAllAppCategoryTabView` | `getCustomBackgroundPaint()` |
| `com.coui.appcompat.segmentbutton.COUISegmentButtonLayout` | `onDraw(Canvas)`、`onAttachedToWindow()`、`setMaterialEffectEnabled(boolean)`、`setIsDrawMaterialEffect(boolean)` |

### 2. 后台管理清除按钮识别（`NativeLauncherGlass.isRecentsClearHost`）

独立走 `LiquidGlassFeature.RECENTS` 配置，不跟随桌面配置。通过以下类名与资源 ID 匹配：
- 类名：`OplusClearAllPanelView`、`OplusCleanStorageView`、`OverviewActionsView`
- 资源 ID：`btn_clear`、`oplus_clear_all_panel`、`clear_and_clean_panel`、`clean_storage_button`、`overview_actions_view`

#### 后台管理背景

在本地 17.0.2.300 X9U 和 17.0.2.302 的 OplusLauncher APK 中，`RecentContainerView.dispatchDraw` 都先调用 `mOverviewScrim.draw`，再绘制子视图。后台管理与通知中心使用不同进程，各自保存背景设置。

- `graphics.Scrim.draw(Canvas)` 仅处理 `OplusOverviewScrim`。按原始颜色和动画透明度绘制遮罩。LayerBlurDrawable 路径在壁纸上复用遮罩，RenderEffectDrawable 路径直接采样已合成的背景。
- `OplusDepthController.setBlur(float, boolean)` 仅在 `overviewUi` 状态调整模糊。动态路径只缩放当前调用内的 `OplusBlurManager.setBackgroundBlurRadius` 半径。静态路径受系统模糊层透明度上限约束。
- 真机验收时分别调节后台管理的色调、透明度和模糊程度，并检查清除按钮、任务卡片文字以及返回桌面后的壁纸。静态 APK 分析无法确认设备实际选择的渲染路径。

### 3. 桌面底层模糊类混淆字段自适应（`NativeLauncherGlass.kt`）

`resolveWallpaperLayout(target, boundsToSkip)` 使用 `ConcurrentHashMap` 缓存：

1. **快路径**：
   - `17.6.3` / `17.6.4`：`lock=v`、`holder=G`、`image=a`、`bitmap=a`、`invalidFlag=b`、`matrix=l`、`position=e`
   - `17.5.4` / `17.5.5`：`lock=q`、`holder=B`、`image=a`、`bitmap=a`、`invalidFlag=b`、`matrix=k`、`position=d`
2. **类型/结构回退扫描**：
   - `matrixField`：非空 `Matrix` 字段（否则首个 `Matrix` 字段）。
   - `positionField`：与 `boundsToSkip` 不同且非空的 `Rect` 字段。
   - `bitmap` 链路：先扫描 1 跳 `holder -> Bitmap`，再扫描 2 跳 `holder -> image -> Bitmap`（跳过回收的 `Bitmap` 及 `java.*` / `android.*` / `kotlin.*` 类型）；`invalidFlagField` 优先取 `b`，否则取唯一 `Boolean` 字段。
   - `lockField`：优先 `v`/`q` 且类型为 `Any` 的非空字段，否则首个非空 `Any` 字段。
3. **`BlurParam` 与半径字段自适应**：
   - `findBlurParam`：优先字段 `H`，否则扫描 `toString().startsWith("BlurParam(")` 的非基础字段并缓存。
   - `resolveBlurParamRadiusField`：用正则 `(?:blurRadius|radius)\s*=\s*(-?\d+)` 匹配数值对应的 `Int` 字段 → 优先 `c` → 首个值在 `1..500` 的 `Int` 字段 → 首个 `Int` 字段。
   - `cloneBlurParamWithRadius`：无参构造并复制继承链全部非静态字段后写入目标半径，提交方法按参数类型匹配（如 `17.6.3` 中 `com.oplus.posteffect.drawable.b.n(gt0, g34)`）。

---

## 可选作用域接口

- **系统框架（`android`）**：`com.android.server.policy.PhoneWindowManager.dispatchDirectAudioEvent(KeyEvent)`（`SoundbarModule.kt`，用于禁止前台应用覆盖系统音量条）。
- **游戏助手（`com.oplus.games`）**：`GameMultiAppVolume.kt`
  - `com.oplus.games.legacy.multivolume.MultiVolumeManager$showMultiVolumeViewForUser$1`
  - `com.oplus.games.legacy.multivolume.LegacyMultiVolumeFeature`
  - `business.module.volume.GameVolumeUiFeature`（布尔方法 `isFeatureEnabled`、`isNewGameVolumeBarEnabled`、`isSupportNewVolumeBar`、`onVolumeKeyDown` 及 void 方法 `armEarlyGameVolumeIntercept`、`ensureEarlyGameVolumeSession`、`gameStart`、`showSidePanel`、`invalidateGateAndReconcile`、`onMultiVolumeSwitchChanged`、`onUserPresent`、`gameAssistantSwitchChange`）

---

## 新版本核对流程

1. 使用 `extract.erofs` 从目标版本 `system_ext.img` 提取 `SystemUI.apk`、`OplusLauncher.apk`、`SystemUIPlugin.apk`，记录包名、`versionName`、`versionCode`。
2. 使用 REA（`inspect-android-package` / `search-android-classes` / `inspect-android-class` / `inspect-android-method`）逐项核对上述契约与混淆字段。
3. 若出现新的契约或 R8 改名，优先补充自适应扫描规则或新快路径，并同步更新单元测试：
   - [DeviceProfileTest.kt](file:///c:/IDE/Android/ColorGlass/app/src/test/java/dev/glass/soundbar/DeviceProfileTest.kt)
   - [NativeLauncherGlassTest.kt](file:///c:/IDE/Android/ColorGlass/app/src/test/java/dev/glass/soundbar/NativeLauncherGlassTest.kt)
   - [PluginFieldScanTest.kt](file:///c:/IDE/Android/ColorGlass/app/src/test/java/dev/glass/soundbar/PluginFieldScanTest.kt)
4. 运行 `node tools/check-framework-color-picker.mjs` 与 `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon --console=plain` 验证通过后再登记到上方「已验证 APK 版本基线」。

---

## 历史记录：2026-10-05 APK 对比

| 项目 | 一加 Ace 6（PLQ110） | 一加 15（PLK110） |
| --- | --- | --- |
| SystemUI 版本 | 17.99.02 | 17.99.02 |
| APK SHA-256 | `29ff19621cb37017cfd195109e2b4ed202175c72c1a0d247519ec866d1dabcbe` | `31a3d5ad620488c64a77ac8a08b051686b2e177d84445c614cb904a129391a77` |
| 面板背景字段 | `OplusVolumeDialogView.mVolumeBackgroundBlurDrawable` | `OplusVolumeDialogView.blurHostHelper.panelBackground` |
| 滑块可见边界接口 | `OplusVolumeBarMaterialHost.resolveVisualCapsuleInto(Rect)` | `OplusVolumeBarMaterialHost.resolveVisualShapeInto(Rect)` |
| 原生背景创建 | `getVolumePanelBackground(Context, boolean, View, int, float)`，调用时 blurRadius=800 | `getVolumePanelBackground(Context, boolean, View, float)`，内部使用 blurRadius=250 |
| 材质管理 | AutoBlur / Motion | `VolumePlatformBlurSession`，由 ROM 选择 PlatformStatic / Motion / solid |
| 独立描边类 | `OplusVolumeSettingsButtonMaterialHost` 存在 | 该类不存在，保留系统平台材质渲染 |
| 收起时更多按钮容器 | `LinearLayout` | `OplusVolumeSideAccessoryButton : FrameLayout` |

0.3.5 将收起按钮容器、缓存键和触摸命中检查统一为 `ViewGroup`；两者共同的父级按钮栏仍是 `LinearLayout`，继续使用其排列和布局参数。修复一加 15 因容器转换失败而提前返回、不创建快捷按钮的问题。QS 图标类由 SystemUI 类加载器加载。

模块按 `Build.MODEL` 优先选择上述设备配置；别名支持 OnePlus 15、一加15、OnePlus Ace 6、一加Ace6。0.3.7 对其他型号自动尝试一加 15、Ace 6 两套接口；已知型号的首选方案不匹配时也尝试另一套。检测背景字段链、滑块边界方法和必要容器字段；两套都不匹配时不安装 SystemUI hooks。尝试结果和缺失接口写入带版本标记的日志。接口匹配不等于该机型通过实机验证。

两份 APK 的 `vertical_volume_row.xml` 在将资源 ID 还原为资源名后完全相同。关键资源值相同：行宽 56dp、滑块宽 46dp、列表高 224dp、纵向间距资源 11dp、横屏原生留白 45dp、圆角 23dp、阴影上/下留白 4dp/8dp。因此不人为添加机型尺寸偏移，布局继续读取当前 ROM 资源。

一加 15 的背景仍为 AutoBlurDrawable，可通过 `getViewBlurProxy()` 修改面板圆角。模块保留 blurRadius、捕获会话及原生混色模式。0.3.11 允许调节展开面板混色层的 RGB 深浅，保留原透明度、混合模式和动画参数；中点恢复原始颜色，每次收起归还原配置，不累积修改。低高斯/省电模式的纯色背景保持系统行为。

0.3.11 新接口描边使用 `VolumeBlurLightParams.resolveSideBarBackgroundStroke()` 的原生参数，通过 `adaptVolumeStrokeCorner()` 匹配外框圆角和尺寸，再由 `VolumeBlurManager.hotUpdateStaticPlatformLightAndStroke()` 同步已缓存的平台模糊 Drawable。收起恢复原描边及圆角参数。旧接口继续使用独立的原生描边渲染器。

设置页分别控制响铃切换、勿扰、耳机模式按钮，默认均开启。两个接口共用设置；隐藏按钮使用 GONE，不保留空位和触摸区域，关闭耳机按钮停止耳机状态监听。设置在下次显示/展开时读取，无需为每次设置变动重启 SystemUI。0.3.11 视觉与设备交互验证由用户进行。

0.3.12 将底色设置与描边接口失败隔离。BlurConfig 是可变数据类，不能用其会变化的 hashCode 作为缓存索引；底色、圆角、描边快照改用 IdentityHashMap，保证重复应用和收起恢复可找到同一个配置。滑块数值变化立即保存。日志新增设置读取结果、实际 blurType 和两套混色参数，以及调节失败或纯色背景无法调节的原因。回归测试使用会随颜色变化 hashCode 的配置对象。

用户提供的 0.3.12 日志确认 ONEPLUS_15 已加载，tone=-0.70706105 / 0.8178077 均成功读入，但平台混色始终为原始 #92000000 / #66999999，且无调节异常。0.3.13 取消按 javaClass.simpleName 判定混色类型，改用零参数颜色 getter 和单参数 copy 的接口契约，避免缺少嵌套类元数据或运行时类名不同导致静默跳过。回归测试覆盖两个接口使用不同运行时类名时仍能修改颜色并恢复原对象。设置页移除重复说明和开关旁的已开启/已关闭，继续使用框架的 LiquidToggle。

0.3.18 修复新版原生混色刷新覆盖描边：`refreshVolumePlatformMixColors()` 调用 `VolumeBlurConfigWriter.writePanelPlatform()`，随后 `applyPanelPlatformDefaults()` 会清空渐变描边并关闭圆角裁剪。模块在该配置写入结束后，仅对当前展开面板已登记的同一个 BlurConfig 恢复原生描边及圆角，并重新应用底色调节；保留当前原生 blurAmount，使淡出过程中刷新不会恢复成不透明描边。未登记的滑块、按钮和收起背景不受影响，旧接口保持原流程。测试覆盖原生刷新、淡出中刷新及淡出终点后的再次显示；视觉验证交由用户。

0.3.19 在当前展开面板的 AutoBlurDrawable.draw 前，通过原生 getBlurDrawable(defaultDrawable) 取得实际绘制对象，仅在它是 PlatformBlurDrawable 时向其底层 BlurDrawable 调用 setEnableBlurShader(true)、setGradientStrokeLineParams() 和 setCornerParams()；不创建额外背景或自绘描边。淡出沿用该代理当前 blurAmount，收起归还原 Shader 开关。日志记录实际渲染对象缺失、Shader 是否有效、透明度、原生描边与圆角参数，每个显隐阶段仅记录一次。此前用户再次提供的同一路径日志仍是 0.3.12，因此无法证明 0.3.18 的实际运行失败点；0.3.19 的视觉结果仍待实机确认。

最新提供的 0.3.18 日志已确认 SystemUI 加载 0.3.18(24)、ONEPLUS_15 匹配且使用 BlurTypePlatformStatic，展开配置无描边异常；但没有原生刷新后恢复描边的记录，因此该次流程不能证明 0.3.18 假设的覆盖点就是实际原因。保存于 evidence/op15-0318-no-stroke.log。0.3.19 构建、Lint、26 项单元测试及签名验证通过，实际描边效果待用户验证。

0.3.20 对照新版 OplusVolumeSeekBar.draw → OplusVolumeBarMaterialHost.syncBeforeDraw → syncVolumeBarPlatformLightBounds → writeBarPlatform，外框改用相同的展开音量条 LightTemplate：随亮暗主题选择 BAR_STROKE_LIGHT/DARK，包含原生 OpticsParams 和 InnerShadowParams，通过 applyTemplate 匹配外框尺寸和圆角。此前使用收起侧边条的描边预设，且未带完整光学包。模块外框描边在系统全局描边开关关闭时仍使用原生预设，但不修改该开关。保留原面板混色、模糊半径和代理；恢复时归还光学包原值，绘制时用原生 Drawable alpha 同步整体光学包淡出，避免描边透明度重复相乘。原生 COUISpotLightEffectDrawable 仅负责按压聚光，未添加到外框。实机效果待用户验证。

## 历史验证范围

2026-10-06：Ace 6 安装上述一加 15 APK 后，实机确认自动选择 ONEPLUS_15，收起按钮可见、四条滑块对齐。0.3.8 开启新版静态模糊的圆角裁剪，并通过 `assignSideAccessoryBackground` 单独绑定新增按钮背景；实机截图确认圆角及模糊恢复。按钮点击切换尚未完成验收。0.3.10 新接口外侧快捷图标跟随原生更多按钮的实时 imageTintList；系统清除 tint 时使用原生 more_row_stream_system 矢量的默认 #4D4D4D。勿扰开启仍为原蓝色，旧接口颜色保持不变。

0.3.10 实机颜色验证：`evidence/op15-0310-adaptive.png` 和 `evidence/op15-0310-restore-relaunch.png` 确认普通图标与原生更多按钮一致；`evidence/op15-0310-dnd-active.png` 确认勿扰开启仍为蓝色。测试结束已确认响铃 NORMAL、勿扰 OFF。当前实机仅验证了平台模糊生效时的颜色；清除 tint 时的默认颜色由该 APK 矢量资源确认。

- 已从两份 APK 反编译核对背景字段、边界方法及音量面板字段。
- 型号匹配单元测试覆盖两组代码/别名，以及 15R、Ace 6T 等相似名称不能误匹配的情况。
- 本次未连接实机；一加 15 的展开/收起、圆角稳定性、亮暗主题和横屏效果仍需设备验证。
