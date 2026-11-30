# 视频下载器 · Windows / Android

中文、本地运行的视频下载器。粘贴视频网址即可下载，支持常见分享短链、清晰度选择、下载队列和音视频合并，无需自建服务器。

## 下载

| 平台 | 当前版本 | 安装包 | 大小 |
| --- | --- | --- | --- |
| Windows x64 | 1.1.0 | [下载便携 ZIP](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases/download/v1.1.0/ytdlp-windows-cn-1.1.0.zip) | 约 114 MiB |
| Android ARM64 | 0.2.0 测试版 | [下载 APK，近年手机优先选](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases/download/android-v0.2.0/ytdlp-android-0.2.0-arm64-v8a.apk) | 79.3 MiB |
| Android 32 位 ARM | 0.2.0 测试版 | [下载 APK，旧设备使用](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases/download/android-v0.2.0/ytdlp-android-0.2.0-armeabi-v7a.apk) | 56.5 MiB |

[Windows 更新说明](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases/tag/v1.1.0) · [Android 更新说明](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases/tag/android-v0.2.0) · [历史版本](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases)

Android 最低要求 Android 7.0，APK 沿用本机测试签名，未使用商店正式签名。覆盖安装要求新旧包签名一致。

## 使用

**Windows：** 解压完整文件夹 → 运行 `启动下载器.exe` → 选择清晰度 → 粘贴链接 → 点击“增加”并开始下载。每行一个链接。视频保存在 `Downloads`，配置位于 `data`；保留 `tools`，移动后仍从启动器打开。

**Android：** 安装对应架构 APK → 粘贴链接或完整分享文案 → 点击“下载视频”。也可从其他 App 的系统分享菜单选择本应用。当前界面自动选择可用视频画质，视频保存到系统 `Download/视频下载器/`；通知栏显示进度，支持取消与队列下载。

## 网站与链接

| 类别 | 已接入的平台 |
| --- | --- |
| 国内视频 | 抖音、B站、小红书、快手、西瓜视频、微博、AcFun |
| 长视频与资讯 | 腾讯视频、优酷、爱奇艺、芒果TV、搜狐视频、央视网 |
| 海外视频与社交 | YouTube、TikTok、Instagram、Facebook、X / Twitter、Reddit、Vimeo、Dailymotion |
| 直播与回放 | B站直播、斗鱼、虎牙、Twitch、YouTube 直播，具体场次取决于公开源 |
| 通用地址 | HTTP/HTTPS 媒体直链、HLS（m3u8）、MPEG-DASH（MPD）、部分静态网页播放器 |

新增短链和移动页适配覆盖 `b23.tv`、`bili2233.cn`、`xhslink.com` / `xhslink.cn`、`v.kuaishou.com`、`t.cn`、`v.ixigua.com` 以及腾讯移动页；保留 B站分P和小红书分享参数。

完整内核目录包含 **1,755 个解析条目**，其中 **136 个被上游标记为失效**。同站点的单视频、频道、合集等会分成多条，不能把这个数字当作独立网站数，也不代表全部在线实测可用。

查看：[完整网站/解析器清单](支持网站完整清单.txt) · [网址形式与限制](支持平台.md) · [yt-dlp 原生目录](https://github.com/yt-dlp/yt-dlp/blob/2026.11.23/supportedsites.md)

## 视频格式

| 范围 | 格式或行为 |
| --- | --- |
| Windows 内核识别的视频容器 | MP4、M4V、MKV、WebM、MOV、AVI、FLV、WMV、MPG、OGV、3GP、3G2、F4V、MK3D、DivX |
| Android 当前可识别并保存的视频容器 | MP4、M4V、MKV、WebM、3GP |
| 流媒体输入 | HLS / m3u8、MPEG-DASH / MPD；清单和分片在下载后组装为媒体文件 |
| 默认视频输出 | 优先 MP4；分离音视频自动合并，实际容器和编码仍取决于源格式及合并兼容性 |
| 清晰度 | Windows 提供最高、2160p、1440p、1080p、720p、480p、360p 偏好；Android 当前界面自动选择可用画质 |

文件容器不等于编码：同为 MP4，内部可使用不同音视频编码。本软件不会将低清视频升频为高清，也不是任意格式转换器。MOV、FLV 等不能因 Windows 内核支持就视为 Android 当前保存流程同样支持。

## 本次更新

- 两端升级到 yt-dlp **2026.11.23**，补充分享短链、移动页和快手公开分享页解析。
- Windows 改用 QuickJS-NG，FFmpeg / FFprobe 共用 DLL，保留 aria2 加速和原生下载回退。
- Android 开启 R8 与资源裁剪，默认按 ARM64 / 32 位 ARM 分包；不再默认生成大体积通用 APK。
- 两端共用 `plugins/`，删除 Android 的重复插件副本和重复依赖声明。

相较前一份本地包，Windows ZIP 从 147.6 MiB 降至约 114 MiB；Android ARM64 从 98.2 降至 79.3 MiB，32 位 ARM 从 75.3 降至 56.5 MiB。

已通过两端构建、13 项解析器检查、4 项 Android 单元测试、APK 签名检查、Windows HLS/DASH 下载与合并检查，以及 YouTube 在线解析。**Android 尚未真机验证，快手仅完成页面数据样本验证，其余平台未逐站在线验收。**

## 从源码构建

### Windows

需要 Windows .NET Framework C# 编译器与 PowerShell 7。将 `yt-dlg.exe` 和 `tools/aria2/aria2c.exe` 放入 `third_party`，然后执行：

```powershell
python scripts/prepare-windows-runtime.py
./scripts/build-portable.ps1 -Zip
```

脚本校验固定版本运行依赖，输出到 `dist/ytdlp-windows-cn-1.1.0`，拒绝覆盖非空目录。依赖来源见 `scripts/windows-dependencies.json`。

### Android

需要 JDK 17、Android SDK 36，并配置 `android/local.properties`：

```powershell
python scripts/prepare-android-curl-runtime.py
cd android
./gradlew.bat :app:assembleRelease
```

APK 位于 `android/app/build/outputs/apk/release/`。默认生成两个 ARM 包；额外需要模拟器和通用包时添加 `-PtargetAbis=arm64-v8a,armeabi-v7a,x86_64 -PuniversalApk=true`。本地 Release 启用裁剪并使用测试签名。

## 使用边界与许可证

仅下载有权保存的内容。登录、验证码、地区、站点改版、私有内容和 DRM 可能导致失败；图文图集不在当前支持范围内。网页兜底不执行任意网页 JavaScript。

自有源码采用 [MIT License](LICENSE)；第三方组件保留各自许可证，见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
