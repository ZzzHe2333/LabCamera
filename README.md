<div align="center">

# ZzzCamera
### 让每一张实验照片，都有迹可循

**轻量、离线、可追溯的 Android 编号水印相机**

[![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)](https://www.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![CameraX](https://img.shields.io/badge/Camera-CameraX-4285F4)](https://developer.android.com/media/camera/camerax)
[![Version](https://img.shields.io/badge/main-v1.0.0-64748b)](./CHANGELOG.md)
[![Privacy](https://img.shields.io/badge/Privacy-Offline-10B981)](#-隐私与数据)

**[下载 APK](https://github.com/ZzzHe2333/LabCamera/releases) · [快速上手](#-快速上手) · [源码构建](#-开发与构建) · [更新记录](./CHANGELOG.md)**

<sub>仓库名称仍为 LabCamera；当前 main 分支的应用版本和包名以实际源码为准。</sub>

</div>

---

## ✨ 项目简介

ZzzCamera（原 LabCamera）是一款为**实验记录、样品留档、生产批次及质量检测**设计的 Android 相机。

输入一次实验编号，即可连续拍照。应用把编号直接写入照片水印，并同步保存到文件名与 EXIF 元数据，让照片在分享、归档和导出之后，仍能对应到原始实验编号。

> **一个编号，一组照片。** 不必拍完再逐张重命名，也不必依赖云端服务。

<table>
<tr><td width="50%" valign="top"><strong>📸 即拍即标</strong><br>拍照时预览编号水印，成片自动写入，不再后期逐张添加。</td><td width="50%" valign="top"><strong>🔢 编号记忆</strong><br>支持历史编号快速切换，减少重复输入与归档错误。</td></tr>
<tr><td valign="top"><strong>🗂️ 自动命名</strong><br>编号与序号组合命名，尽量避免同名文件覆盖。</td><td valign="top"><strong>🔒 本地优先</strong><br>无需登录、广告与云端存储；当前源码不申请网络权限。</td></tr>
</table>

## 🧭 导航

[功能特性](#-主要功能) · [快速上手](#-快速上手) · [照片保存](#-照片保存与命名) · [开发构建](#-开发与构建) · [签名发布](#-正式版签名与发布) · [项目文档](#-项目文档) · [隐私说明](#-隐私与数据)

## 🚀 主要功能

| 模块 | 能力 |
| :-- | :-- |
| 相机拍摄 | CameraX 实时取景、点按对焦、双指缩放、前后摄像头、设备支持时的闪光灯、音量键快门 |
| 编号管理 | 自定义编号、记住上次编号、最近 30 个编号快速切换；编号为空时禁止拍摄 |
| 照片水印 | 编号水印实时预览并写入 JPEG；可设置四角位置、字号、背景、透明度与拍摄时间 |
| 保存命名 | 三种文件名模板、自动序号续接、非法路径字符清理及重名保护 |
| 图片信息 | EXIF 记录编号、时间与设备信息；按照片方向修正水印 |
| 保存性能 | 异步处理与保存、高分辨率图片内存保护 |
| 本地数据 | 使用 Android MediaStore 保存到公共相册，设置与历史编号保存在本机 |

**提示：** 不同 Android 手机对镜头、闪光灯、分辨率和照片处理的支持可能存在差异。具体效果以真机测试为准。

## 📲 快速上手

1. 在 **[GitHub Releases](https://github.com/ZzzHe2333/LabCamera/releases)** 查看可下载的安装包，安装并允许相机权限。
2. 点击「实验编号」，输入例如 `20261224-7#` 的编号。
3. 对准实验样品，点击快门；照片会自动添加编号水印并保存。
4. 在系统相册或文件管理器中找到图片，再根据需要分享、备份或导出到电脑。

<div align="center">
  <sub>无需注册账号 · 无需连接服务器 · 适合日常实验现场记录</sub>
</div>

## 🗃️ 照片保存与命名

**当前 main 分支（v1.0.0）** 使用按编号分目录的保存方式：

```text
DCIM/
└── LabCamera/
    └── 20261224-7#/
        ├── 20261224-7#_001.jpg
        └── 20261224-7#_002.jpg
```

应用支持三种命名模板，并在连续拍摄及重启后续接序号；尽量避免覆盖已有照片。公共相册内的图片通常不会因为卸载应用而被一并删除。

> **关于新版本：** 项目计划将公共照片目录统一为 `DCIM/ZzzCamera/`，取消“每个编号单独建文件夹”，并采用 `com.zzzcamera.android` 包名。**这些变更尚未出现在当前 main 分支源码中**，请以对应发行版的实际行为为准。

## 🛠️ 开发与构建

| 技术 | 当前配置 |
| :-- | :-- |
| 语言 / 界面 | Kotlin / Jetpack Compose |
| 相机框架 | AndroidX CameraX |
| 最低系统 | Android 10（API 29） |
| 编译目标 | Android SDK 35 |
| JDK | 17 |
| 构建工具 | Gradle Kotlin DSL |
| 应用版本（main） | 1.0.0 |

首先克隆仓库：

```bash
git clone https://github.com/ZzzHe2333/LabCamera.git
cd LabCamera
```

用 Android Studio 打开项目根目录并完成 Gradle Sync，或者在终端构建：

**Windows（PowerShell）**

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

**Linux / macOS**

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

调试 APK 生成位置：

```text
app/build/outputs/apk/debug/app-debug.apk
```

首次安装 SDK 或下载依赖需要联网；构建完成的当前应用运行不依赖互联网。Debug 使用调试签名，不应作为正式版本长期覆盖升级的签名依据。

## 🔐 正式版签名与发布

正式发行建议使用稳定的私有证书，以保证后续版本可以正常覆盖升级。

1. 生成签名密钥：Windows 运行 `scripts/generate-keystore.ps1`，Linux/macOS 运行 `scripts/generate-keystore.sh`。
2. 将 `keystore.properties.example` 复制为 `keystore.properties`，填写本地证书配置。
3. 构建 Release：Windows 运行 `scripts/build-release.ps1`，Linux/macOS 运行 `scripts/build-release.sh`。
4. 查看产物：`app/build/outputs/apk/release/app-release.apk`。

> ⚠️ **不要提交签名文件、证书密码或本地密钥配置。** 请妥善备份证书；签名变化或应用包名变化，可能导致 Android 不允许直接覆盖安装。

项目还包含 GitHub Actions 构建与发布流程。自动发布需要维护者配置相应 GitHub Secrets；发行文件和校验值请以 [Releases 页面](https://github.com/ZzzHe2333/LabCamera/releases) 为准。

## 🧩 项目文档

| 文档 | 内容 |
| :-- | :-- |
| [CHANGELOG.md](./CHANGELOG.md) | 已记录的版本变化 |
| [docs/DESIGN.md](./docs/DESIGN.md) | 初期设计目标及开发路线，**并非全部功能均已完成** |
| [docs/TESTING.md](./docs/TESTING.md) | 功能验收与测试参考 |
| [Issues](https://github.com/ZzzHe2333/LabCamera/issues) | 报告问题、提出建议 |
| [Releases](https://github.com/ZzzHe2333/LabCamera/releases) | 查看正式发布版本 |

**开发方向：** 继续改善照片比例与裁切体验、编号与照片管理、保存目录以及应用内更新。后续功能以实际提交与发行说明为准。

## 🛡️ 隐私与数据

- 当前版本不要求注册账号，不包含广告或在线授权。
- 当前 Android Manifest 仅申请相机相关的核心权限，不申请网络、位置或录音权限。
- 实验编号、偏好设置及照片在本地处理；图片保存到系统公共媒体目录。
- 默认不写入 GPS 地理位置；照片的 EXIF 可能包含拍摄时间与设备信息，分享前请自行检查敏感内容。
- 当前构建不启用 R8/ProGuard 代码与资源压缩，也不采用加壳、加固或在线设备绑定。

---

<div align="center">

### ZzzCamera

**Capture · Label · Archive**

让实验影像记录更简单，也更有序。

[项目仓库](https://github.com/ZzzHe2333/LabCamera) · [下载版本](https://github.com/ZzzHe2333/LabCamera/releases) · [问题反馈](https://github.com/ZzzHe2333/LabCamera/issues)

<sub>Made for laboratory workflows.</sub>

</div>
