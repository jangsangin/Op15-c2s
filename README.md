<div align="center">

# ColorGlass

面向 ColorOS 17 的 LSPosed 增强模块，在保留原生交互体验的同时，定制音量面板、快捷操作与系统级液态玻璃视觉效果。

![Platform](https://img.shields.io/badge/Platform-ColorOS%2017-3DDC84?logo=android&logoColor=white)
![Framework](https://img.shields.io/badge/Framework-LSPosed-6C5CE7)
![UI](https://img.shields.io/badge/UI-LiquidGlassUI-0A84FF)
![License](https://img.shields.io/badge/License-GPL--3.0-blue)

</div>

---

## 简介

**ColorGlass** 是一款专为 ColorOS 17 打造的开源系统增强模块。它基于系统原生音量面板与界面交互进行扩展，在不破坏原有使用习惯的前提下，提供丰富的布局定制、快捷控制以及 iOS 27 风格的液态玻璃（Liquid Glass）视觉体验。

## 核心特性

### 🎚️ 音量面板定制
- **自由布局**：支持将音量条置于屏幕左侧或右侧，并分别调整竖屏、横屏的垂直位置与音量条长度（80%–120%）。
- **外观调节**：独立设置浅色与深色模式下的展开底板深浅，支持自定义面板圆角与流光轮廓效果。
- **交互细节**：可选禁用自动收窄、隐藏展开后的音量名称、屏蔽三段式开关提示，支持通话时保留闹钟音量。
- **体验净化**：可选禁止前台应用覆盖系统音量条，以及关闭游戏时的自动多应用音量条。

### ⚡ 快捷操作与配色
- **收起态快捷按钮**：在侧边音量条旁集成静音 / 振动 / 响铃、勿扰模式与耳机模式循环切换按钮，每项均可独立开关。
- **耳机模式自定义**：按需勾选关闭、降噪、自适应、通透，点击按钮即可在已勾选且耳机支持的模式间快速切换。
- **图标自定义配色**：分别为媒体、铃声、通知、闹钟与通话图标定制颜色，内置可编辑预设色板与一键还原。

### 🫧 全局液态玻璃（Liquid Glass）
- **iOS 27 液态玻璃**：提供细腻的折射、高光与通透质感。
- **多场景覆盖**：覆盖音量面板、通知中心、横幅通知、流体云展开、控制中心、锁屏界面、桌面文件夹与抽屉。
- **灵活微调**：支持统一圆角与全局参数调节，也可针对各个界面场景单独配置或一键恢复跟随全局；支持保存自定义预设及调整采样帧率。

### 🎨 双风格设置应用
- **两种界面外观**：设置应用本身支持在「液态玻璃」与「ColorOS 原生风格」间自由切换。
- **实用工具**：内置效果实时预览、完整取色器、桌面图标显隐、分级日志导出以及一键重启作用域。

## 使用要求

- **系统**：ColorOS 17
- **环境**：已获取 Root 权限并安装 LSPosed 框架

> 模块依赖系统内部界面结构，不同机型或系统更新后可能需要适配。

## 安装与使用

1. 下载并安装最新版本的 APK。
2. 打开 LSPosed 管理器，启用 **ColorGlass** 模块。
3. 勾选需要的作用域：
   - **必选**：系统界面（`com.android.systemui`）
   - **按需**：系统桌面（桌面文件夹与抽屉效果）、系统框架（禁止应用覆盖系统音量条，勾选后需重启手机）、游戏助手（关闭游戏自动多应用音量条）
4. 在应用内点击「重启作用域」或手动重启对应进程 / 设备即可生效。

## 从源码构建

本项目以 Git 子模块形式引入 [LiquidGlassUI](https://github.com/SUlTlUS/LiquidGlassUI)：

```bash
git clone https://github.com/SUlTlUS/ColorGlass.git
cd ColorGlass
git submodule update --init
./gradlew assembleDebug
```

如果此前已克隆主仓库但未拉取子模块，请先执行：

```bash
git submodule update --init
```

## 致谢

- [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)（Kyant0，Apache-2.0）— 提供液态玻璃背景采样、图形与交互预览基础
- [LiquidGlassUI](https://github.com/SUlTlUS/LiquidGlassUI) — 提供液态玻璃组件与界面框架
- [LSPosed](https://github.com/LSPosed/LSPosed) — 提供模块运行框架

## 免责声明

- 本项目仅供学习与个人美化交流使用，请自行评估并承担修改系统界面可能带来的风险。
- 不保证兼容其他 Android ROM、其他 ColorOS 大版本或未经测试的机型。

## 许可协议

本项目采用 **GNU General Public License v3.0 (GPL-3.0)** 发布，详情请参阅 [LICENSE](LICENSE)。

第三方开源组件保留其各自原有许可协议。其中 [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) 采用 **Apache License 2.0**（与 GPL-3.0 兼容），声明与完整许可文本请参阅 [NOTICE](NOTICE) 与 [LICENSES/Apache-2.0-AndroidLiquidGlass.txt](LICENSES/Apache-2.0-AndroidLiquidGlass.txt)。
