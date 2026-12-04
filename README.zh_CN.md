[English](README.md) | 简体中文 | [日本語](README.ja.md)

# 雹（Hail）浩科社区优化版

[![License](https://img.shields.io/badge/License-GPL--3.0--or--later-blue.svg)](LICENSE)

> **浩科社区优化版（`v1.11.0-haoke.3`，`versionCode 38`）** —— 基于上游开源项目 [`aistra0528/Hail`](https://github.com/aistra0528/Hail) `v1.11.0`（`8bd6f4d`）二次优化，遵循 `GPL-3.0-or-later` 开源许可证。
>
> **正式版下载与软件详情页（浩科工具站）：** [https://www.haoke.org/software/21a5908a4dc35e38](https://www.haoke.org/software/21a5908a4dc35e38)

## 本版优化与新增功能（`v1.11.0-haoke.3`）

- **风格 C「暖纸陶土 · 温润拟物微质感」全套 2.5D 原生重塑**：覆盖首页、应用页、设置页、关于页、环境诊断弹窗、更新提示弹窗与桌面小组件，配套浅色暖纸陶土与暖炭深色双主题、弧形摇篮底栏与居中球面冷青雪花主冻结键、防裁剪自适应六角图标，并内置可商用 `Noto Sans SC` 可变字体（SIL OFL 1.1）。
- **严格系统首选语言中英文适配**：系统首选语言为中文（`zh*`）显示简体中文“雹”，其他语言统一回退英文“Hail”，受控资源目录 275 键 100% 对齐。
- **安全与稳定性修复**：
  - 新增 **6 项环境与权限一键诊断**（检测 Root、Shizuku、Dhizuku、设备所有者、使用情况访问权限、通知使用权，自动推荐可用模式并支持一键复制报告）。
  - 新增 **模式切换防冻死保护**（跨停用/隐藏/暂停大类切换前检测已冻结应用并提示先解冻）与 **关键系统应用防变砖风险提示**（勾选桌面、输入法等关键组件前先弹窗确认）。
  - 修复 Android 12+ 深色主题不即时生效与动态色覆写、生物识别切后台强制重验、暂停模式可选“暂停前先强行停止”，并收紧桌面小组件广播暴露面。
- **日常实用功能增强**：
  - 首页新增顶部状态摘要与 4 态单选筛选（全部 / 未冻结 / 已冻结 / 白名单），支持 **临时解冻并启动**（`10 / 15 / 30 / 60 / 120 分钟` 后自动回冻）、SAF 纯本地 JSON 配置备份还原、最近 50 条操作记录、已卸载残留应用批量清理、应用页多标签勾选归入条、外部白名单 API，以及 `2×1` / `1×1` 自适应一键冻结桌面小组件。
- **浩科签名版本更新通知**：支持前台首页静默只读检查与关于页手动检查（`GET https://www.haoke.org/api/client-updates/v1/com.aistra.hail/stable`，固定 Ed25519 公钥验签与防回滚校验），零广告、零遥测、无后台轮询。

## 正式安装包、签名与验证信息

- **当前正式版本**：`1.11.0-haoke.3`（`versionCode 38`），包名：`com.aistra.hail`
- **系统与架构要求**：Android 6.0 及以上（`minSdk 23`，`targetSdk 36`）；全架构通用 APK（`arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64`）
- **下载入口**：[https://www.haoke.org/software/21a5908a4dc35e38](https://www.haoke.org/software/21a5908a4dc35e38) *（正式安装包统一由浩科工具站软件详情页分发，GitHub Release 仅发布对应源码与校验说明。）*
- **APK 大小**：`16,577,181` 字节（约 `15.81 MB`）
- **APK SHA-256**：`41A5A8802F23A0E5703273E7498D1D4530F35FE4FE8A6E29EC625EF1DAFDCA3D`
- **独立正式签名证书 SHA-256**（V1 + V2 校验通过）：`49b62d8bf9e37940c2035dddfec4c532931d82dc84a137a493e4c5b8f76b2202`
- **安装与共存说明**：保留原包名 `com.aistra.hail` 以兼容既有 Tasker / MacroDroid / 快捷方式与 ADB `dpm` 生态；由于采用浩科独立正式签名，若设备已安装上游官方原版，需先备份配置并卸载原版后再安装本版。
- **验证范围与边界**：
  - `AUTO TESTED`：`:app:testDebugUnitTest`（8 个测试类 26/26 全部通过，含核心功能、语言、备份、日志、防变砖与更新验签状态机）及 `:app:lintVitalRelease` 通过。
  - `EMULATOR TESTED`：MuMu Android 15 模拟器安装正式签名 Release APK 完成冷启动、应用勾选、浅/深双主题、环境诊断、手动检查更新、关于页外链跳转与小组件注册实测。
  - `NOT TESTED`：物理真机直接安装与真机 Shizuku / Dhizuku / 设备所有者实测冻结未在当前构建环境执行。

## 从源码构建

1. 准备 JDK 17+ 与 Android SDK（`compileSdk / targetSdk = 36`）。
2. 参考 `signing.properties.sample` 在本地配置签名文件（不入库），或直接构建调试/未签名包。
3. 运行 `./gradlew :app:testDebugUnitTest :app:assembleRelease`。
4. 第三方组件许可：`net.i2p.crypto:eddsa:0.3.0`（`CC0-1.0`）、内置字体 `Noto Sans SC`（`SIL OFL 1.1`，许可全文位于 `app/src/main/assets/licenses/NotoSansSC-OFL.txt`）。

---

## 上游项目简介（雹 Hail）

雹是一款用于冻结 Android 应用的自由软件，上游仓库位于 [`aistra0528/Hail`](https://github.com/aistra0528/Hail)。

## 冻结

冻结`freeze`是一个营销用语，用于描述使**应用在用户不需要时不可运行**
的行为，以此控制设备使用、减少内存占用和节省电量。用户可在需要时解冻`unfreeze`应用。

在一般情况下，“冻结”是指停用，此外雹也可以通过隐藏和暂停来“冻结”应用。

### 停用

被停用`disable`的应用不会出现在启动器中。在已安装应用列表中会显示已停用`disabled`状态。启用`enable`应用即可恢复。

### 隐藏

被隐藏`hide`的应用不会出现在启动器和已安装应用列表中。取消隐藏`unhide`应用即可恢复。

> 在这种状态下，软件包几乎处于卸载状态，无法使用，但并没有删除数据或实际的软件包文件。

### 暂停 (Android 7.0+)

被暂停`suspend`的应用在启动器中会显示为灰度图标。取消暂停`unsuspend`应用即可恢复。

> 在这种状态下，应用程序的通知将被隐藏，任何启动活动将被停止，不能弹出提示、对话框或播放音频。
> 当用户试图启动一个暂停的应用程序时，系统将向用户显示一个对话框，告知他们在暂停状态下不能使用这个应用程序。

暂停只会阻止用户与应用交互，而**不会**阻止应用在后台运行。

## 工作模式

**冻结的应用需要通过相同工作模式解冻。**

1. 如果您的设备支持无线调试 (Android 11+) 或已 root，推荐选择`Shizuku`。

2. 如果您的设备已 root，可选择`Root`。**此模式速度相对较慢。**

| 授权方式                                                                                           | 强行停止 | 停用 | 隐藏 | 暂停 | 卸载/重新安装（系统应用） |
|------------------------------------------------------------------------------------------------|------|----|----|----|---------------|
| Root                                                                                           | ✓    | ✓  | ✓  | ✓  | ✓             |
| 设备所有者                                                                                          | ✗    | ✗  | ✓  | ✓  | ✗             |
| 特权系统应用                                                                                         | ✓    | ✓  | ✗  | ✗  | ✗             |
| [Shizuku](https://github.com/RikkaApps/Shizuku) (root)/[Sui](https://github.com/RikkaApps/Sui) | ✓    | ✓  | ✓  | ✓  | ✓             |
| [Shizuku](https://github.com/RikkaApps/Shizuku) (adb)                                          | ✓    | ✓  | ✗  | ✓  | ✓             |
| [Dhizuku](https://github.com/iamr0s/Dhizuku)                                                   | ✗    | ✗  | ✓  | ✓  | ✗             |
| [炼妖壶](https://github.com/oasisfeng/island)/[Insular](https://gitlab.com/secure-system/Insular) | ✗    | ✗  | ✓  | ✓  | ✗             |

### 设备所有者

**设置为设备所有者的应用需要移除设备所有者后方可卸载。**

#### 通过 adb 将雹设置为设备所有者

[Android 调试桥 (adb) 指南](https://developer.android.google.cn/studio/command-line/adb)

[下载 Android SDK 平台工具](https://developer.android.google.cn/studio/releases/platform-tools)

通过 adb 发出命令：

```shell
adb shell dpm set-device-owner com.aistra.hail/.receiver.DeviceAdminReceiver
```

设置成功后会输出以下信息：

```
Success: Device owner set to package com.aistra.hail
Active admin set to component {com.aistra.hail/com.aistra.hail.receiver.DeviceAdminReceiver}
```

如输出其他信息，请使用搜索引擎自行查阅与解决。

#### 移除雹的设备所有者

设置 > 移除设备所有者

### 特权系统应用

需要设置特许权限许可名单：

```xml
<?xml version="1.0" encoding="utf-8"?>
<permissions>
    <privapp-permissions package="com.aistra.hail">
        <permission name="android.permission.PACKAGE_USAGE_STATS"/>
        <permission name="android.permission.FORCE_STOP_PACKAGES"/>
        <permission name="android.permission.CHANGE_COMPONENT_ENABLED_STATE"/>
        <permission name="android.permission.MANAGE_APP_OPS_MODES"/>
    </privapp-permissions>
</permissions>
```

并将雹安装为特权系统应用。

推荐方法是在构建 ROM 时导入雹，`Android.bp`配置示例：

```bp
android_app_import {
    name: "Hail",
    apk: "Hail.apk",
    privileged: true,

    dex_preopt: {
        enabled: false,
    },
    presigned: true,
    preprocessed: true,

    required: ["privapp-permissions_com.aistra.hail.xml"]
}

prebuilt_etc {
    name: "privapp-permissions_com.aistra.hail.xml",
    src: "privapp-permissions.xml",
    sub_dir: "permissions",
}
```

## 恢复

### 通过 adb

替换 com.package.name 为目标应用的包名。

```shell
# 启用应用
adb shell pm enable com.package.name
# 取消隐藏应用 (需要 root)
adb shell su -c pm unhide com.package.name
# 取消暂停应用
adb shell pm unsuspend com.package.name
```

### 修改文件

访问`/data/system/users/0/package-restrictions.xml`，此文件存储了应用限制相关信息。您可修改、重命名或直接删除此文件。

- 启用应用：修改`enabled`属性为 2 (DISABLED) 或 3 (DISABLED_USER) 的值为 1 (ENABLED)

- 取消隐藏应用：修改`hidden`属性为 true 的值为 false

- 取消暂停应用：修改`suspended`属性为 true 的值为 false

### 通过恢复模式清除数据 (wipe data)

**希望您能谨慎地选择冻结应用，以免陷入此窘境。**

## API

```shell
adb shell am start -a action -e key value
```

`action`可为：

- `com.aistra.hail.action.LAUNCH`：解冻并启动目标应用。应用未冻结时会直接启动。`key="package"` `value="com.package.name"`

- `com.aistra.hail.action.FREEZE`：冻结目标应用。应用需处于首页。`key="package"` `value="com.package.name"`

- `com.aistra.hail.action.UNFREEZE`：解冻目标应用。`key="package"` `value="com.package.name"`

- `com.aistra.hail.action.FREEZE_TAG`：冻结目标标签中的全部非白名单应用。`key="tag"` `value="标签名"`

- `com.aistra.hail.action.UNFREEZE_TAG`：解冻目标标签中的全部应用。`key="tag"` `value="标签名"`

- `com.aistra.hail.action.FREEZE_ALL`：冻结首页全部应用。无需`extra`。

- `com.aistra.hail.action.UNFREEZE_ALL`：解冻首页全部应用。无需`extra`。

- `com.aistra.hail.action.FREEZE_NON_WHITELISTED`：冻结首页全部非白名单应用。无需`extra`。

- `com.aistra.hail.action.FREEZE_AUTO`：自动冻结首页应用。无需`extra`。

- `com.aistra.hail.action.LOCK`：锁定屏幕。无需`extra`。

- `com.aistra.hail.action.LOCK_FREEZE`：冻结首页全部应用并锁定屏幕。无需`extra`。

或使用以下`schema`:

- `hail://launch?package=xxx`

- `hail://freeze?package=xxx`

- `hail://unfreeze?package=xxx`

- `hail://freeze_tag?tag=xxx`

- `hail://unfreeze_tag?tag=xxx`

- `hail://freeze_all`

- `hail://unfreeze_all`

- `hail://freeze_non_whitelisted`

- `hail://freeze_auto`

- `hail://lock`

- `hail://lock_freeze`

## 协助翻译

要将雹翻译成您的语言，或完善现有的翻译，请使用 [Weblate](https://hosted.weblate.org/engage/hail/)。

[![翻译状态](https://hosted.weblate.org/widgets/hail/-/multi-auto.svg)](https://hosted.weblate.org/engage/hail/)

## 许可证

    Hail - Freeze Android apps
    Copyright (C) 2021-2026 Aistra
    Copyright (C) 2022-2026 Hail contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
