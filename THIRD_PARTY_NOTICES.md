# 第三方组件与许可证

本项目的自有启动器源码采用 MIT License；发布包同时分发下列独立组件。它们各自保持原有许可证和版权归属。

| 组件 | 用途 | 许可证 / 来源 |
| --- | --- | --- |
| yt-dlp | 媒体解析与下载 | Unlicense — https://github.com/yt-dlp/yt-dlp |
| yt-dlg | 1.1.x 及更早版本的中文图形界面；1.2.0 起不再打包 | Unlicense — https://github.com/oleksis/youtube-dl-gui |
| FFmpeg | 合并、转码与探测 | GPL-3.0-or-later — https://ffmpeg.org/legal.html |
| aria2 | HTTP 多连接下载 | GPL-2.0-or-later — https://github.com/aria2/aria2 |
| QuickJS-NG 0.18.0 | Windows JavaScript 运行时 | MIT — https://github.com/quickjs-ng/quickjs |

`plugins/webstream` 是本仓库的一部分，随本项目以 MIT License 发布。

## Android ARM64 浏览器请求兼容运行包

`scripts/prepare-android-curl-runtime.py` 固定使用 [youtubedl-android PR #361](https://github.com/yausername/youtubedl-android/pull/361) 提交 `76ed1bf9eb6ed2e6858ed88a4ccfbb8a35f292d7` 的 ARM64 Python 运行包（该 PR 尚未合并）。原始文件 SHA-256 固定在脚本中。打包时展开库文件别名、兼容原证书路径、排除可能遮蔽 Android 系统库的无版本 liblzma.so，并从原 0.18.1 AAR 保留 Cryptodome。没有替换 FFmpeg、aria2 或 QuickJS。

- youtubedl-android：GPL-3.0，源码及运行包构建脚本见上述固定提交。
- CPython 3.14：Python Software Foundation License，https://github.com/python/cpython 。
- curl_cffi 0.16.2：MIT，https://github.com/lexiforest/curl_cffi 。
- cffi 2.1.1：MIT，https://github.com/python-cffi/cffi 。
- 原运行包与各 Python 包内的许可文本继续随包保留；其他原生依赖保持各自许可证。

FFmpeg 和 aria2 的完整许可证文本及对应源码获取方式请以各自上游项目为准。发布包未修改这些第三方二进制文件。

## Windows 1.1.0 精简运行包

Windows 改用 QuickJS-NG；FFmpeg / FFprobe 使用共享 DLL，保留合并、格式转换及媒体探测能力，不打包 ffplay。依赖版本、下载地址和上游校验值固定在 `scripts/windows-dependencies.json`，由 `scripts/prepare-windows-runtime.py` 准备。FFmpeg 构建来源为 [FFmpeg-Builds](https://github.com/FFmpeg-Builds/FFmpeg-Builds/releases/tag/autobuild-2026-11-29-12-41)，对应构建脚本和依赖源码见该项目；发行包 `licenses/` 保留许可证文本。
