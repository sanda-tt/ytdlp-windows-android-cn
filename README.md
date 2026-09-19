# yt-dlp Windows / Android 中文下载器

一个同时支持 Windows 和 Android 的中文视频下载器。Windows 端提供便携式桌面界面；Android 端提供本机解析、下载队列、前台下载服务和 MediaStore 保存能力。两端代码相互独立，共用 yt-dlp 的下载能力与项目许可证说明。

## 两端版本

| 平台 | 适用场景 | 入口 |
| --- | --- | --- |
| Windows | 便携式桌面下载、清晰度选择、aria2 加速 | [Windows Releases](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases) |
| Android | 手机本地下载、队列管理、前台服务、系统 Downloads 保存 | [Android v0.1.4 测试版](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases/tag/android-v0.1.4) |

## Windows 版本

### 下载与使用

到 GitHub 的 [Releases](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases) 下载 Windows 压缩包，解压后双击 `启动下载器.exe`：选择清晰度，然后在打开的中文界面粘贴网页地址、点击“增加”、再开始下载。

发布包不依赖系统安装的 Python、FFmpeg 或 aria2。所有配置保存在包内的 `data` 文件夹，视频默认保存到包内的 `Downloads` 文件夹；移动整个文件夹后，再从 `启动下载器.exe` 打开即可更新路径。

### 功能

- 中文 yt-dlg 图形界面与清晰度选择。
- 普通 HTTP 媒体使用 aria2 多连接下载；HLS/DASH 保持 yt-dlp 原生分片下载。
- aria2 出错时自动回退到 yt-dlp 原生下载器。
- 成功任务中的非致命 yt-dlp 提示不会再被 yt-dlg 误标为 Warning；最终失败仍显示 Error。
- 对原生 yt-dlp 不支持的普通网页，静态提取 video/source、播放器配置、同源脚本和 iframe 中的 m3u8、MPD 或直接媒体地址，再交回 yt-dlp 下载。
- FFmpeg 自动合并分离的音视频流。

## Android 版本

Android 工程全部位于 [`android/`](android)，与 Windows 启动器和 Windows 发布目录相互独立。Android 版优先在设备本机运行 yt-dlp、QuickJS、FFmpeg、aria2 和网页流兜底插件，不依赖远程下载服务器。

### 下载 Android APK

前往 [Android v0.1.4 测试版 Release](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases/tag/android-v0.1.4) 下载 APK：

- `app-arm64-v8a-debug.apk`：绝大多数近年的 Android 手机，优先选择此版本。
- `app-armeabi-v7a-debug.apk`：仅支持 32 位 ARM 的旧设备。
- `app-x86_64-debug.apk`：x86_64 Android 模拟器。
- `app-universal-debug.apk`：通用包，体积较大，适合不确定设备 ABI 时使用。

该 Release 是 Android 调试签名测试版，不是正式商店发行包。安装时可能需要在系统设置中允许当前来源安装应用。

### Android 使用方法

1. 安装与设备 ABI 对应的 APK，打开“视频下载器”。
2. 粘贴 `http` 或 `https` 视频链接，点击“下载视频”。
3. 视频会按最佳画质加入下载队列；同一时间只传输一个媒体任务，并在传输期间预解析队首下一项。
4. 完成文件会通过 Android MediaStore 保存到系统 `Download/视频下载器/`，可用系统文件管理器访问。

下载过程使用前台服务显示状态、进度、速度和剩余时间，支持取消；重新打开应用后会继续消费尚未开始的队列。最近下载记录支持左滑删除记录和本地文件、右滑仅删除记录。应用日志保存在私有目录，并会隐藏链接查询参数中的敏感字段。

### Android 构建与测试

使用 Android Studio 打开 `android` 目录即可。项目使用 JDK 17、Android SDK Platform 36 和 Gradle Wrapper；本机 SDK 路径保存在未提交的 `android/local.properties`。

首次构建 ARM64 运行环境前，在仓库根目录执行：

```powershell
python scripts/prepare-android-curl-runtime.py
```

命令行构建 Debug APK：

```powershell
cd android
.\gradlew :app:assembleDebug
```

运行单元测试和已连接设备的测试：

```powershell
$env:ANDROID_SERIAL = '设备序列号'
.\gradlew :app:testDebugUnitTest :app:connectedDebugAndroidTest
```

APK 输出目录为 `android/app/build/outputs/apk/debug/`。本地 Android 构建产生的 `local.properties`、Gradle 缓存、构建目录和 APK 不会提交到源码仓库。

### Android 功能与兼容性

- APK 内置并完整性校验 yt-dlp `2026.08.19`；首次初始化会覆盖 Android 库自带的旧引擎，之后解析和下载可在本机执行。
- 普通 HTTP/HTTPS 文件通过内置 aria2c 使用 8 路连接分段下载；HLS/m3u8 与 DASH/MPD 使用 yt-dlp 原生下载器。aria2c 失败时会自动回退到原生直链下载器。
- Android `0.1.4` 起，队列使用一个下载槽和一个预解析槽；预解析结果只保存在应用私有临时目录，最长复用 5 分钟，不会并行传输多个视频。
- 分离音视频和音频提取会调用随 APK 提供的 FFmpeg。部分采用 16 KB 内存页的模拟器可能无法执行当前 FFmpeg 二进制，应用会提示失败原因。
- DRM、需要登录或验证码、私有内容、复杂动态接口及受站点访问限制的页面可能无法下载；应用不会绕过这些限制。

## 限制与使用责任

仅下载你有权保存的内容。受 DRM、登录、验证码、复杂动态接口或访问限制保护的站点可能无法解析或下载；网页兜底解析不执行网页 JavaScript，也不会绕过这些限制。

## 从源码构建 Windows 版本

源码仓库不提交第三方二进制文件。将已获取的第三方运行文件放到 `third_party`，布局与 Windows 发布包一致（包括 `yt-dlg.exe` 和 `tools`），然后运行 `scripts/build-portable.ps1`。脚本使用 Windows .NET Framework C# 编译器生成两个启动器，并输出干净的便携文件夹。

第三方组件与许可证见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
