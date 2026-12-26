<div align="center">

# ZzzCamera
### 让每一张实验照片，都有迹可循

**支持离线拍摄的 Android 编号水印相机**

[![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)](https://www.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![CameraX](https://img.shields.io/badge/Camera-CameraX-4285F4)](https://developer.android.com/media/camera/camerax)
[![Version](https://img.shields.io/badge/main-v1.3.1-64748b)](./CHANGELOG.md)
[![Privacy](https://img.shields.io/badge/Privacy-Local_First-10B981)](#-隐私与数据)

**[下载 APK](https://github.com/ZzzHe2333/LabCamera/releases/download/v1.3.1/ZzzCamera-v1.3.1.apk) · [快速上手](#-快速上手) · [源码构建](#-开发与构建) · [更新记录](./CHANGELOG.md)**

<sub>v1.3.1 · 拍摄界面与设置优化 · Android 10 及以上</sub>

</div>

---

## ✨ 项目简介

ZzzCamera（原 LabCamera）是一款为**实验记录、样品留档、生产批次及质量检测**设计的 Android 相机。

输入一次实验编号，即可连续拍照。应用把编号直接写入照片水印，并同步保存到文件名与 EXIF 元数据，让照片在分享、归档和导出之后，仍能对应到原始实验编号。

> **一个编号，一组照片。** 不必拍完再逐张重命名，也不必依赖云端服务。

<table>
<tr><td width="50%" valign="top"><strong>📸 即拍即标</strong><br>拍照时预览编号水印，成片自动写入，不再后期逐张添加。</td><td width="50%" valign="top"><strong>🔢 编号记忆</strong><br>支持历史编号快速切换，减少重复输入与归档错误。</td></tr>
<tr><td valign="top"><strong>🗂️ 自动命名</strong><br>编号与序号组合命名，尽量避免同名文件覆盖。</td><td valign="top"><strong>🔒 本地优先</strong><br>拍照和保存可离线完成，上传与检查更新由用户主动发起。</td></tr>
</table>

## 🧭 导航

[功能特性](#-主要功能) · [快速上手](#-快速上手) · [照片保存](#-照片保存与命名) · [开发构建](#-开发与构建) · [签名发布](#-正式版签名与发布) · [项目文档](#-项目文档) · [隐私说明](#-隐私与数据)

## 🚀 主要功能

**v1.3.1** 使用暖金色标示已开启的拍摄选项。点击顶部箭头展开工具面板，底部从左到右依次为相册、快门和修改编号。

| 模块 | 能力 |
| :-- | :-- |
| 相机拍摄 | CameraX 实时取景、点按对焦、双指缩放、前后摄像头、设备支持时的闪光灯、音量键快门 |
| 编号管理 | 自定义编号、记住上次编号、最近 30 个编号快速切换；编号为空时禁止拍摄 |
| 照片水印 | 编号水印实时预览并写入 JPEG；可设置四角位置、字号、背景、透明度与拍摄时间 |
| 保存命名 | 三种文件名模板、自动序号续接、非法路径字符清理及重名保护 |
| 图片信息 | EXIF 记录编号、时间与设备信息；按照片方向修正水印 |
| 保存性能 | 异步处理与保存、高分辨率图片内存保护 |
| 拍摄工具 | 三种照片比例、九宫格、照片框、配置预设 |
| 上传与更新 | 手动上传至 WebDAV 或企业微信，在设置中检查 GitHub 正式版更新 |
| 本地数据 | 使用 Android MediaStore 保存到公共相册，设置与历史编号保存在本机 |

**提示：** 不同 Android 手机对镜头、闪光灯、分辨率和照片处理的支持可能存在差异。具体效果以真机测试为准。

## 🔬 专业拍摄

在取景页展开功能区 → **专业**。

| 优化 | 使用方式 |
| :-- | :-- |
| 高分辨率 | 关闭快拍，优先质量及设备可用的高分辨率；设备不支持时尝试默认配置 |
| JPEG | 高质量且无需水印/边框/裁切/方向修正时尝试保留原 JPEG 像素；其他情况仍需要解码和重新编码 |
| EV 补偿 | 根据设备支持的范围与步长逐级调整，可归零 |
| AF 锁定 | 对准画面中心的样品并锁焦，解锁后恢复点击对焦和缩放 |
| AE/AWB 锁定 | 按 Camera2 硬件支持情况提供自动曝光、自动白平衡锁定；AE 锁定需要关闭闪光灯和暗光增强 |
| 厂商增强 | 可选 AUTO/HDR 扩展，设备或镜头不支持时回退标准模式 |
| 暗光增强 | Android 15+ 及硬件支持时自动增强暗处取景，不等同于夜景合成 |

实验对比建议使用**标准模式、固定光源、固定焦距与拍摄距离**，等待画面稳定后按需锁定 AE/AWB/AF；锁定只在当前相机会话有效。

实际分辨率受镜头、系统、CameraX 配置及内存限制，不能保证获得厂商原生相机的全部像素和专有算法。高像素图片内存不足时可降采样重试，保存后显示实际尺寸。新安装默认画质优先，升级保留用户之前的快拍配置。

## 📲 快速上手

1. 在 **[GitHub Releases](https://github.com/ZzzHe2333/LabCamera/releases)** 查看可下载的安装包，安装并允许相机权限。
2. 点击右下角的编辑按钮，输入例如 `20261224-7#` 的编号。
3. 对准实验样品，点击快门；照片会自动添加编号水印并保存。
4. 在系统相册或文件管理器中找到图片，再根据需要分享、备份或导出到电脑。

<div align="center">
  <sub>无需注册账号 · 拍摄无需联网 · 适合日常实验现场记录</sub>
</div>

## 🗃️ 照片保存与命名

不同编号的照片保存在同一个目录，序号按编号分别累计。

```text
DCIM/ZzzCamera/
├── 20261224-7#_001.jpg
├── 20261224-7#_002.jpg
└── 20261224-8#_001.jpg
```

## 🛠️ 开发与构建

| 技术 | 当前配置 |
| :-- | :-- |
| 语言 / 界面 | Kotlin / Jetpack Compose |
| 相机框架 | AndroidX CameraX |
| 最低系统 | Android 10（API 29） |
| 编译目标 | Android SDK 35 |
| JDK | 17 |
| 构建工具 | Gradle Kotlin DSL |
| 应用版本（main） | 1.3.1 |
| 包名 | `com.zzzcamera.android` |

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

首次安装 SDK 或下载依赖需要联网；拍摄与保存可离线使用。Debug 使用调试签名，不应作为正式版本长期覆盖升级的签名依据。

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

## 🛡️ 隐私与数据

- 当前版本不要求注册账号，不包含广告或在线授权。
- 相机权限用于拍照，网络用于手动上传和检查更新。安装更新和写入大致位置需要对应的系统授权。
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
