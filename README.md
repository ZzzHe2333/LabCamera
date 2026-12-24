<div align="center">

# ZzzCamera
### 让每一张实验照片，都有迹可循

**Android 实验记录 · 编号水印 · 专业拍摄**

![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)
![CameraX](https://img.shields.io/badge/CameraX-1.5.3-4285F4)
![Version](https://img.shields.io/badge/开发版本-1.3.0-64748b)

[下载发行版](https://github.com/ZzzHe2333/LabCamera/releases) · [更新记录](CHANGELOG.md) · [真机验收清单](docs/TESTING.md)

</div>

> **开发分支 1.3.0：** 本分支为拍摄质量优化测试版，不代表已发布稳定版本。编号、水印、相机与归档核心功能不依赖联网；上传和检查更新需要用户主动操作及网络。

## ✨ 主要功能

| 功能 | 说明 |
| :-- | :-- |
| 编号水印 | 实验编号记忆、最近 30 个编号、四角文字、水印背景、时间、照片框及颜色配置 |
| 相机 | CameraX 实时取景、触摸对焦、缩放、闪光灯、前后摄像头、音量键快门、三种照片比例 |
| 归档 | 统一保存至 `DCIM/ZzzCamera/`，三种文件命名模板、序号续接、EXIF 编号与可选大致位置 |
| 预设与更新 | 配置预设、WebDAV/企业微信主动上传、检查 GitHub 稳定发行版并验证更新包 |

## 🔬 专业拍摄（1.3.0）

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

## 📲 快速开始

1. 安装对应 APK，允许相机权限。
2. 输入实验编号（如 `20261224-7#`），连续拍照。
3. 拍摄后，系统相册或文件管理器中可查看照片。
4. 通过文件管理器或 USB 导出原文件。

```text
DCIM/ZzzCamera/
├── 20261224-7#_001.jpg
├── 20261224-7#_002.jpg
└── 20261224-8#_001.jpg
```

## 🛠️ 构建

| 环境 | 配置 |
| :-- | :-- |
| Android | 10+（最低 API 29），编译与目标 API 35 |
| 开发语言 | Kotlin / Jetpack Compose |
| JDK | 17 |
| 包名 | `com.zzzcamera.android` |

Windows：

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

Linux / macOS：

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Debug APK：`app/build/outputs/apk/debug/app-debug.apk`。正式包需使用原有签名证书才能覆盖升级。

<details>
<summary>正式签名与发布</summary>

使用 `scripts/generate-keystore.ps1` 或 `scripts/generate-keystore.sh` 生成密钥（已有密钥请保留），复制 `keystore.properties.example` 至 `keystore.properties`，配置本地证书后运行对应 `scripts/build-release` 脚本。不要将证书或密码提交 Git。

GitHub Actions 在开发分支构建测试制品；正式版需维护者按发行流程单独发布。使用相同签名和包名可覆盖升级。

</details>

## 🔒 隐私

拍照和保存默认本地进行，无账号与广告。相机权限用于拍照；网络、安装更新和大致位置权限用于既有的可选功能。位置写入设置默认关闭。分享或上传前请检查编号与 EXIF 敏感内容。

---

<div align="center">

**Capture · Label · Archive**

[设计规划](docs/DESIGN.md) · [测试清单](docs/TESTING.md) · [问题反馈](https://github.com/ZzzHe2333/LabCamera/issues)

</div>
