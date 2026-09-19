# yt-dlp Windows & Android 中文下载器

一个可携带的 Windows\Android 视频下载器：保留 yt-dlg 的中文界面，在其上增加清晰度启动入口、网页视频流兜底解析，以及按媒体类型选择的下载加速。

## 下载与使用

到 GitHub 的 **Releases** 下载 `ytdlp-windows-cn-1.0.1.zip`，解压后双击 `启动下载器.exe`：选择清晰度，然后在打开的中文界面粘贴网页地址、点击“增加”、再开始下载。

发布包不依赖系统安装的 Python、FFmpeg 或 aria2。所有配置保存在包内的 `data` 文件夹，视频默认保存到包内的 `Downloads` 文件夹；移动整个文件夹后，再从 `启动下载器.exe` 打开即可更新路径。

## 功能

- 中文 yt-dlg 图形界面与清晰度选择。
- 普通 HTTP 媒体使用 aria2 多连接下载；HLS/DASH 保持 yt-dlp 原生分片下载。
- aria2 出错时自动回退到 yt-dlp 原生下载器。
- 成功任务中的非致命 yt-dlp 提示不会再被 yt-dlg 误标为 Warning；最终失败仍显示 Error。
- 对原生 yt-dlp 不支持的普通网页，静态提取 video/source、播放器配置、同源脚本和 iframe 中的 m3u8、MPD 或直接媒体地址，再交回 yt-dlp 下载。
- FFmpeg 自动合并分离的音视频流。

## 限制

仅下载你有权保存的内容。受 DRM、登录、验证码、复杂动态接口或访问限制保护的站点可能无法解析或下载。网页兜底解析不执行网页 JavaScript，也不会绕过这些限制。

## 从源码构建

源码仓库不提交第三方二进制文件。将已获取的第三方运行文件放到 `third_party`，布局与发布包一致（包括 `yt-dlg.exe` 和 `tools`），然后运行 `scripts/build-portable.ps1`。脚本使用 Windows .NET Framework C# 编译器生成两个启动器，并输出干净的便携文件夹。

第三方组件与许可证见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## Android 版本（测试中）

Windows 版本与 Android 工程相互独立：Windows 启动器、yt-dlp/FFmpeg/aria2 逻辑仍位于原目录；Android 代码全部位于 [android](android)。Android 版优先在本机运行 yt-dlp、QuickJS、FFmpeg 与网页流兜底插件，不依赖远程下载服务器。

### 安装与使用

1. 运行构建后，将 `android/app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` 安装到绝大多数近年的 Android 手机；仅使用 32 位系统的设备选择 `app-armeabi-v7a-debug.apk`。这些是本机构建产生的调试签名包，仅用于安装测试。
2. 打开“视频下载器”，粘贴 `http/https` 链接并点击“下载视频”。
3. 视频会按最佳画质自动加入下载队列；同一时间只传输一个媒体任务，并在其传输期间预解析队首下一项。完成文件保存在系统 `Download/视频下载器/`，可由文件管理器访问。

Android 版会在应用私有临时目录下载，完成后通过 MediaStore 发布到 Downloads；Android 10 及以上不需要申请宽泛存储权限。下载过程使用前台服务显示状态、进度、速度和剩余时间，支持取消；应用重新打开后会继续消费尚未开始的队列。最近下载记录支持手势操作：左滑删除记录和本地文件，右滑仅删除记录。应用日志仅存于应用私有目录，且会隐藏链接查询参数中的敏感字段。

### Android 构建与测试

ARM64 版 `0.1.1` 补充了 `curl_cffi` 浏览器请求模拟能力。首次构建前，在仓库根目录执行 `python scripts/prepare-android-curl-runtime.py`，脚本下载并校验固定版本的 Python 3.14 / curl_cffi 0.16.2 运行包，保留原有 Cryptodome 加密支持；重复执行使用本地缓存。此运行包来自尚未合并的上游 PR #361，固定提交为 `76ed1bf9eb6ed2e6858ed88a4ccfbb8a35f292d7`。本次修复面向 ARM64 手机；其他 ABI 暂保持原运行环境。

使用 Android Studio 打开 `android` 目录即可。项目使用 JDK 17、Android SDK Platform 36 和 Gradle Wrapper；本机 SDK 路径保存在未提交的 `android/local.properties`。命令行构建：

```powershell
cd android
.\gradlew :app:assembleDebug
```

在已连接的模拟器或真机上运行测试：

```powershell
$env:ANDROID_SERIAL = '设备序列号'
.\gradlew :app:testDebugUnitTest :app:connectedDebugAndroidTest
```

真机验证覆盖了直链下载和发布到 `Download/视频下载器/`、DASH 分离音视频的 FFmpeg 合并、网页流兜底解析，以及 Bilibili 的解析、下载和 MediaStore 发布。测试产物会自动清理。

### 当前兼容性说明

- APK 内置并完整性校验 yt-dlp `2026.08.19`，与当前 Windows 下载器核心版本一致；首次初始化会覆盖 Android 库自带的旧引擎，之后全部解析和下载均可离线本地执行。下载器按最终媒体协议选路：普通 HTTP/HTTPS 文件通过内置 aria2c 使用 8 路连接分段下载；HLS/m3u8 与 DASH/MPD 使用 yt-dlp 原生下载器并发 16 个分片。若 aria2c 因站点不接受 Range 请求或 TLS 不兼容失败，会自动清理临时文件并回退到原生直链下载器。
- 0.1.4 起，队列使用一个下载槽和一个预解析槽。预解析产生的 `info.json` 仅保存在应用私有临时目录、最长复用 5 分钟；失效、下载失败或站点不支持时会自动从原链接重新解析，不会阻断任务。不会并行传输多个视频。
- 分离音视频和音频提取会调用随 APK 提供的 FFmpeg。部分最新模拟器采用 16 KB 内存页，而当前 `youtubedl-android` FFmpeg 二进制仍为 4 KB 对齐，不能在此类环境执行；应用会给出明确提示而不会把失败伪装成下载成功。普通直链下载、解析和保存不受此限制。后续真机测试将确认目标设备的页面大小与合并链路。
- DRM、需要登录/验证码、私有内容、受站点访问限制或复杂动态接口的页面可能无法下载；应用不会绕过这些限制。请只保存你有权下载的内容。
