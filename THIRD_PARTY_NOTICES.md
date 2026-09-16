# 第三方组件与许可证

本项目的自有启动器源码采用 MIT License；发布包同时分发下列独立组件。它们各自保持原有许可证和版权归属。

| 组件 | 用途 | 许可证 / 来源 |
| --- | --- | --- |
| yt-dlp | 媒体解析与下载 | Unlicense — https://github.com/yt-dlp/yt-dlp |
| yt-dlg | 中文图形界面 | Unlicense — https://github.com/oleksis/youtube-dl-gui |
| FFmpeg | 合并、转码与探测 | GPL-3.0-or-later — https://ffmpeg.org/legal.html |
| aria2 | HTTP 多连接下载 | GPL-2.0-or-later — https://github.com/aria2/aria2 |
| Deno | JavaScript 运行时 | MIT — https://github.com/denoland/deno |

`plugins/webstream` 是本仓库的一部分，随本项目以 MIT License 发布。

## Android ARM64 浏览器请求兼容运行包

`scripts/prepare-android-curl-runtime.py` 固定使用 [youtubedl-android PR #361](https://github.com/yausername/youtubedl-android/pull/361) 提交 `76ed1bf9eb6ed2e6858ed88a4ccfbb8a35f292d7` 的 ARM64 Python 运行包（该 PR 尚未合并）。原始文件 SHA-256 固定在脚本中。打包时展开库文件别名、兼容原证书路径、排除可能遮蔽 Android 系统库的无版本 liblzma.so，并从原 0.18.1 AAR 保留 Cryptodome。没有替换 FFmpeg、aria2 或 QuickJS。

- youtubedl-android：GPL-3.0，源码及运行包构建脚本见上述固定提交。
- CPython 3.14：Python Software Foundation License，https://github.com/python/cpython 。
- curl_cffi 0.16.2：MIT，https://github.com/lexiforest/curl_cffi 。
- cffi 2.1.1：MIT，https://github.com/python-cffi/cffi 。
- 原运行包与各 Python 包内的许可文本继续随包保留；其他原生依赖保持各自许可证。

FFmpeg 和 aria2 的完整许可证文本及对应源码获取方式请以各自上游项目为准。发布包未修改这些第三方二进制文件。
