# LabCamera · 实验记录相机

完全本地化的 Android 实验拍照工具，优先适配小米 HyperOS。输入编号一次，连续拍摄后照片自动携带编号水印，按编号保存到公共相册。无账号、广告、服务器或运行时联网功能。

**当前版本：1.0.0**。用户已对前一测试版进行真机测试，反馈核心功能符合预期。原始完整规划保存在 [docs/DESIGN.md](docs/DESIGN.md)。

## 已编写的功能

- CameraX 实时取景、点按对焦、双指缩放、前后摄像头、闪光灯（取决于设备）、音量键快门。
- 编号录入、记忆和最近 30 个编号快速切换，默认编号为空不能拍照。
- 默认左下角白字黑底编号水印；四角位置、字号、背景及透明度可调，可附拍摄时间。
- 取景预览和最终 JPEG 使用同一个水印渲染器；照片方向按 EXIF 修正后绘制。
- 公共相册 MediaStore 保存；三种命名模板、序号续接、路径清理、不覆盖旧照片。
- EXIF 编号、拍摄时间及设备信息写入，默认不记录 GPS；JPEG 质量可配置。
- 执行拍摄/处理/保存异步串行，当前照片完成后可立即拍下一张；高分辨率内存保护。
- 最近一张照片可交由系统相册查看；全量实验相册、原图保留、扫码等后续开发。

## 使用

1. 安装 APK，打开 LabCamera 并允许相机权限。
2. 点“实验编号”，输入例如 `LAB-001#`，确定。
3. 对准样品拍照，保存后状态栏会显示实际文件名。
4. 在系统相册或文件管理器中查找照片，也可 USB 导出。

```text
DCIM/LabCamera/
  LAB-001#/
    LAB-001#_001.jpg
    LAB-001#_002.jpg
```

正常升级/重启保留配置与序号；卸载后公共照片仍可保留。重装后 Android 可能不允许应用访问其旧媒体记录，MediaStore 将新建条目而非覆盖原图，并可能给同名照片加后缀。界面显示实际保存名称。跨设备复制到 Windows 时注意编号大小写区别。

## 构建

推荐使用 Android Studio、JDK 17（Gradle 8.9 支持的 JDK 21 也可）、Android SDK Platform 35 与 Build Tools 35.0.0。首次下载依赖需要网络，软件运行不需要网络。

克隆仓库，用 Android Studio 打开根目录，等待 Gradle Sync。或从命令行运行：

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Debug APK：`app/build/outputs/apk/debug/app-debug.apk`。这是测试用调试签名，不应视为长期升级的正式签名。

## 正式版签名（本地或 GitHub Actions 加密 Secrets）

1. Windows 运行 `scripts/generate-keystore.ps1`；Linux/macOS 执行 `./scripts/generate-keystore.sh`。已有密钥时脚本拒绝覆盖。
2. 复制 `keystore.properties.example` 为 `keystore.properties`，填入自己的本地证书密码。密钥和密码均被 Git 忽略，不要上传。
3. Windows 运行 `scripts/build-release.ps1`；Linux/macOS 执行 `./scripts/build-release.sh`。
4. 正式 APK 输出至 `app/build/outputs/apk/release/app-release.apk`，用同一证书签名后续版本即可覆盖安装。

Release 和 Debug 均禁用 R8/ProGuard 混淆、代码压缩、资源压缩；不使用加壳、加固、DEX/字符串加密、设备绑定或在线验证。只申请 CAMERA 权限。Release 默认不可调试，不代表加固。

## 代码结构

- `ui/`：Compose 拍摄页面、历史编号、水印设置
- `camera/`：CameraX 拍摄调度及照片处理
- `watermark/`：共用水印渲染
- `storage/`：MediaStore、文件名和序号
- `data/`：本地编号、历史及设置持久化（轻量 SharedPreferences）
- `app/src/test/`：文件命名测试
- `docs/TESTING.md`：验收步骤
- `docs/DESIGN.md`：完整规划与后续路线

## 仍需验证 / 后续开发

高像素及横竖屏、小米相机算法、镜头能力与实际照片大小需要真机验证。当前主取景比例 4:3，CameraX 根据实际硬件选择输出分辨率，内存不足风险时可降低分辨率。尚未加入多比例、手动曝光补偿、专用实验相册、保留原图、扫码、批量分享、完整设置导出；请以本 README 的实现清单为准。

GitHub Actions 运行单元测试、构建 Debug 和 Release APK、检查权限及 Android Lint。正式发行通过手动触发 Android build 工作流并勾选 publish，需要维护者预先配置仓库加密 Secrets `LABCAMERA_KEYSTORE_B64` 与 `LABCAMERA_KEYSTORE_PASSWORD`（证书别名 `labcamera`，密钥密码与库密码相同）。仅将签名后的 APK 与 SHA-256 发布到 GitHub Releases；不要将签名文件或密码提交至 Git。正式签名与之前的调试签名不同，首次安装正式版可能需要先卸载调试版，请备份应用设置和照片。
