# LabCamera 实验记录相机

状态：开发规划，尚未实现或真机测试。

## 1. 项目定位
面向实验室样品、生产批次及质量检测记录的离线 Android 相机。优先适配小米 HyperOS。输入一次编号，连续拍摄时自动将编号写入照片像素、文件名及 EXIF，并按编号归档。

## 2. 技术选型
- Kotlin、Android Studio、Gradle Kotlin DSL、Jetpack Compose、CameraX、Camera2 能力查询。
- 最低 Android 10（API 29）；目标 SDK 采用开发时稳定版本。
- Canvas/Bitmap 水印，AndroidX ExifInterface，MediaStore 公共存储，DataStore 配置，必要时 Room 管理历史记录。
- 本地 APK 安装，无服务器、账号、广告、统计、在线授权或设备绑定；不申请网络权限。
- 完整源码可读可修改，不加密、不加固、不加壳、不混淆，不使用反调试或反编译检测。

## 3. 功能需求
### 编号管理
支持中文、英文、数字、横杠、下划线及 #；不强制编号格式。记忆上次编号、历史搜索、快速切换、清除；默认编号为空禁止拍摄，可配置解除。切换编号同步切换目录和序号。

### 相机
实时取景、自动及点击对焦、双指缩放、曝光补偿、闪光灯、前后摄像头、横竖屏、4:3/16:9/1:1、分辨率选择、连续点击快门、网格、音量键拍摄；快门声音及辅助镜头按设备能力提供。小米徕卡算法、特殊镜头及最高分辨率须真机验证。

### 水印
取景实时预览，最终照片永久写入像素。默认左下角，可选右下、左上、右上；白色粗体、半透明黑底（65%），边距为短边1.5%，字号按短边等比例缩放。支持字号、背景透明度、背景开关及可选日期、序号、公司名称、备注（默认关闭）。长编号需适配边界，横竖屏方向正确。

### 相册
按编号分组、缩略图、查看、搜索、分享；后续支持批量分享、二维码录入、配置导入导出及可选实验数据关联。

## 4. 存储及命名
默认公共目录 DCIM/LabCamera/<编号>/，示例：
```text
DCIM/LabCamera/20261223-7#/20261223-7#_001.jpg
DCIM/LabCamera/20261223-7#/20261223-7#_002.jpg
```
支持编号+序号、编号+时间、编号+时间+序号三种模板。默认三位序号，超过999继续递增。文件名与目录名清理 Windows 非法字符及路径穿越字符；保留原始水印编号，处理清理后名称碰撞。保存前检查冲突，禁止覆盖；重启后续号。重装后旧媒体可能需要用户授权访问，不能假设 MediaStore 始终可见；无法确认旧序号时使用唯一时间后缀防止覆盖。
JPEG 默认质量98，可调；尽量保留原始分辨率。可选同时保存 _original.jpg，默认关闭。公共目录照片卸载后保留。
EXIF：ImageDescription、UserComment 写入编号及备注，DateTimeOriginal 保留拍摄时间，Make/Model 保留设备信息，Orientation 与实际像素一致，Software 写入版本；默认不记录 GPS。

## 5. 处理流程
快门触发时锁定编号、水印配置及拍摄时间 → CameraX 拍摄 → 修正 EXIF 方向与裁切 → Canvas 渲染水印 → 生成唯一文件名 → 写入 EXIF → MediaStore 使用 IS_PENDING 提交 → 更新相册及计数。
异步处理，限制并发和内存占用；失败清理临时文件及未完成媒体条目，提示用户重试。不得因切换编号造成归档错配。

## 6. 源码结构
```text
app/src/main/java/com/labcamera/android/
  MainActivity.kt
  camera/CameraController.kt
  camera/CameraCapabilities.kt
  watermark/WatermarkRenderer.kt
  watermark/WatermarkConfig.kt
  storage/PhotoStorage.kt
  storage/FileNameGenerator.kt
  storage/ExifManager.kt
  data/SettingsRepository.kt
  data/SampleRepository.kt
  ui/CameraScreen.kt
  ui/GalleryScreen.kt
  ui/SettingsScreen.kt
  ui/WatermarkScreen.kt
  util/
app/src/test/
app/src/androidTest/
scripts/generate-keystore.ps1
scripts/build-release.ps1
scripts/build-release.sh
README.md
CHANGELOG.md
```
建议包名 com.labcamera.android。

## 7. 构建与签名
Release 和 Debug 均关闭代码混淆和资源压缩：
```kotlin
android {
    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            isDebuggable = false
        }
        debug {
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }
}
```
本地生成约50年有效期的签名证书（先创建 signing 目录）：
```bash
keytool -genkeypair -v -keystore signing/labcamera.jks -alias labcamera -keyalg RSA -keysize 2048 -validity 18250
```
使用本地 keystore.properties 或环境变量配置签名；JKS、密码、local.properties 不得提交 Git。固定包名与签名以支持覆盖升级。私钥须安全备份。
Windows: gradlew.bat assembleRelease；Linux: ./gradlew assembleRelease。
输出 app/build/outputs/apk/release/app-release.apk，发布命名 LabCamera_v1.0.0.apk。
首次下载 SDK 和依赖需要网络，缓存完整后可离线构建；签名与应用运行无需公网服务器。

## 8. 权限
仅核心 CAMERA 权限；按需使用系统照片选择器或媒体读取权限访问重装前/其他应用照片。不申请 INTERNET、定位、录音、通讯录、全盘存储等无关权限。

## 9. 设置
照片比例、分辨率、JPEG 质量、音量键、网格、水印位置/样式/大小/透明度、时间与序号开关、命名模板、按编号归档、原图保留、保存目录及版本信息。

## 10. 开发路线
- V1.0：编号、拍摄、水印、文件名、归档、本地签名。
- V1.1：相册、历史搜索、批量分享、水印设置。
- V1.2：扫码、配置导入导出、原图、EXIF 完善。
- V2.0：可选实验数据/TMA 关联及局域网传输（若实施联网功能，需单独确认权限变更）。

## 11. 验收清单
- [ ] 小米真机正常安装启动
- [ ] 实时预览与最终像素水印正确
- [ ] 文件名、目录及 EXIF 编号正确
- [ ] 连续拍摄、重启、重装均不覆盖历史照片
- [ ] 记忆上次编号及历史切换
- [ ] 横竖屏及长编号水印正确
- [ ] 快速切换编号不发生错配
- [ ] 高分辨率连续拍摄无内存溢出
- [ ] USB 导出及系统相册访问正常
- [ ] 飞行模式核心功能正常
- [ ] 卸载后公共照片保留
- [ ] 相同签名覆盖升级正常
- [ ] Release 无混淆、加固、加密及网络权限
- [ ] 完整源码可独立构建

## 12. 交付
APK、完整 Android Studio 项目、本地签名脚本、Windows/Linux 构建脚本、README、CHANGELOG、真机验收记录。当前仅提交设计方案，不代表上述功能已完成。

