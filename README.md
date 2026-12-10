# 视频下载器 · Windows / Android

中文、本地运行的视频下载器。粘贴视频网址即可下载，支持常见分享短链、清晰度选择、下载队列和音视频合并，无需自建服务器。

## 新版界面

Windows **1.2.0** 和 Android **0.3.0** 已更新界面。

![Windows 新版下载界面](docs/windows-interface.jpg)

- 两端统一为浅灰白与青绿色界面，突出链接输入、下载状态和文件操作。
- Windows 使用新的原生 WPF 界面，提供批量链接、画质选择、任务筛选、取消、重试与历史记录；快捷版首次使用时迁移旧版保存目录和画质偏好。
- Android 重排下载工作区与任务列表，删除文件改为菜单操作并确认，已保存视频可直接打开，支持系统深色主题。
- 修复 Android 启动恢复与新下载的竞态；Windows 仅在外部下载器故障时重试，解析和登录失败会直接反馈。

## 下载

**Windows 电脑优先下载“快捷版”，双击就能打开。Android 手机优先下载“常用手机版（64 位）”。每台设备只需要选一个，不用全部下载。**

| 版本 | 适合谁 / 怎么使用 | 下载 |
| --- | --- | --- |
| **Windows 快捷版（推荐）** | 大多数 Windows 电脑用户；一个 EXE，双击启动，无需手动解压 | [下载快捷版 EXE](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases/download/download-bundle-2026.12.10/VideoDownloader-Windows-Quick.exe) |
| Windows 压缩包版（备选） | 希望保留独立程序目录的用户；先完整解压，再运行“启动下载器.exe” | [下载压缩包 ZIP](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases/download/download-bundle-2026.12.10/VideoDownloader-Windows-Portable.zip) |
| **Android 常用手机版 · 64 位（推荐）** | 绝大多数近年的安卓手机；下载 APK 后安装 | [下载常用手机版 APK](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases/download/download-bundle-2026.12.10/VideoDownloader-Android-64bit.apk) |
| Android 老手机版 · 32 位（备选） | 仅支持 32 位 ARM 的旧安卓设备；不确定时先选上面的常用手机版 | [下载老手机版 APK](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases/download/download-bundle-2026.12.10/VideoDownloader-Android-32bit.apk) |

[四个版本的下载合集](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases/tag/download-bundle-2026.12.10) · [历史版本](https://github.com/sanda-tt/ytdlp-windows-android-cn/releases)

Windows 要求 64 位系统及 .NET Framework 4.8；Android 最低 Android 7.0。

## 使用

**Windows 快捷版：** 只需下载一个 EXE，双击直接打开下载界面，默认最佳画质。首次启动自动释放运行组件，以后直接复用；不需要手动解压，也不在 EXE 旁散放说明文件。视频默认保存至用户 `Downloads/视频下载器/`，可在界面修改。组件及设置位于 `%LOCALAPPDATA%/SandaVideoDownloader/`，许可证保留在内部运行目录。

**Windows 压缩包版（备选）：** 解压完整文件夹后运行 `启动下载器.exe`。在主界面粘贴链接、选择画质并开始下载。视频保存在 `Downloads`，配置位于 `data`；保留 `tools`，移动后仍从启动器打开。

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

## 水印说明

软件优先使用播放源，不给视频额外加水印；但不能保证所有网站的源视频本身都没有水印。

| 平台/来源 | 当前行为 |
| --- | --- |
| 抖音 | 使用分享页播放源，已知 `playwm` 播放端点转换为同视频的 `play` 端点；原生回退优先无水印播放源，只有带水印源时继续下载并提醒 |
| TikTok | 优先避开原生解析器标记为 `watermarked` 的格式；只有这类格式时继续下载并提醒 |
| 小红书 | 尝试原始视频源及页面播放源，保留分享访问参数 |
| 快手 | 读取对应视频的页面播放源，不主动选择下载水印接口；尚未在线验证水印情况 |
| B站、YouTube、其他网站与直链 | 保存网站实际提供的媒体流，不能保证流本身没有台标、作者署名或其他画面水印 |

提醒位置：Android 在下载进度和历史画质标签中显示“带水印源”；Windows 在任务状态/日志中显示警告，下载仍然完成。

明确的水印标记可以用于选源和提醒，但无标记的源不等于已确认无水印。视频画面中已烧录的水印不会自动擦除；当前软件没有画面级水印检测/修复功能。因此，“所有平台一律无水印”不是本版本承诺。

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

- Android 0.2.1 修复解析阶段取消不生效、后续队列被阻塞的问题；取消状态在解析与下载之间保持有效。
- Android 发布流程改为独立发行签名和升级签名链，真机覆盖升级保留原有记录。

- 两端升级到 yt-dlp **2026.11.23**，补充分享短链、移动页和快手公开分享页解析。
- Windows 改用 QuickJS-NG，FFmpeg / FFprobe 共用 DLL，保留 aria2 加速和原生下载回退。
- Android 开启 R8 与资源裁剪，默认按 ARM64 / 32 位 ARM 分包；不再默认生成大体积通用 APK。
- 两端共用 `plugins/`，删除 Android 的重复插件副本和重复依赖声明。

相较前一份本地包，Windows ZIP 从 147.6 MiB 降至约 114 MiB；Android ARM64 从 98.2 降至 79.3 MiB，32 位 ARM 从 75.3 降至 56.5 MiB。

上一版（Windows 1.1.1 / Android 0.2.1）通过了两端构建、16 项解析器检查、5 项 Android 单元测试、APK 签名检查、Windows HLS/DASH 下载与合并检查，以及 Windows YouTube 在线解析。Android 当时在 ARM64 真机（型号 24122RKC7C、Android 17、4 KB 内存页）验证覆盖升级、MP4 下载保存、HLS/DASH 合并、抖音公开视频下载、后台通知与下载、解析/下载阶段取消及后续队列继续。这些结果不代表新版 UI 已完成真机验收。

32 位 ARM 包完成构建和签名检查，未在对应设备实测；16 KB 内存页设备仍存在当前 FFmpeg 的兼容性限制。快手仅完成页面数据样本验证，其他平台未逐站在线验收。本次手机未启用 VPN，跳过 YouTube 在线验收。手机断开后新增的水印选源与提醒通过本地回归检查，未再次真机验证。

## 从源码构建

### Windows

需要 Windows .NET Framework 4.8 C# 编译器与 PowerShell 7。将 `tools/aria2/aria2c.exe` 放入 `third_party`，然后执行：

```powershell
python scripts/prepare-windows-runtime.py
./scripts/build-portable.ps1 -Zip
```

脚本校验固定版本运行依赖，输出到 `dist/ytdlp-windows-cn-1.2.0`，拒绝覆盖非空目录。依赖来源见 `scripts/windows-dependencies.json`。

从已生成的 Windows 完整版构建单文件快捷版：

```powershell
./scripts/build-quick.ps1 -PortableRoot ./dist/ytdlp-windows-cn-1.2.0
```

### Android

需要 JDK 17、Android SDK 36，并配置 `android/local.properties`：

```powershell
python scripts/prepare-android-curl-runtime.py
cd android
./gradlew.bat :app:assembleRelease
cd ..
python scripts/sign-android-release.py --build-tools "<Android SDK>/build-tools/37.0.0"
```

Gradle 输出未签名 APK 至 `android/app/build/outputs/apk/release/`，签名脚本输出可安装包至 `dist/`。默认生成两个 ARM 包；需要其他架构时添加 `-PtargetAbis=arm64-v8a,armeabi-v7a,x86_64 -PuniversalApk=true`。

首次在发行机器上运行签名脚本需添加 `--init`，它在用户目录 `.android/signing/ytdlp-android/` 创建发行密钥并从已有测试密钥生成升级签名链；后续构建复用，禁止重新生成。请单独备份整个签名目录，密钥和密码不得提交 Git。其他开发者自行生成的密钥不能覆盖官方发行包。

## 使用边界与许可证

仅下载有权保存的内容。登录、验证码、地区、站点改版、私有内容和 DRM 可能导致失败；图文图集不在当前支持范围内。网页兜底不执行任意网页 JavaScript。

自有源码采用 [MIT License](LICENSE)；第三方组件保留各自许可证，见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
