param(
    [string]$DependencyRoot = (Join-Path $PSScriptRoot '..\third_party'),
    [string]$EngineRoot = (Join-Path $PSScriptRoot '..\third_party\compact'),
    [string]$OutputRoot = (Join-Path $PSScriptRoot '..\dist\ytdlp-windows-cn-1.1.1'),
    [switch]$Zip
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$compiler = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
if (-not (Test-Path -LiteralPath $compiler)) { throw '需要 Windows .NET Framework C# 编译器。' }
foreach ($source in @(
    (Join-Path $DependencyRoot 'yt-dlg.exe'), (Join-Path $DependencyRoot 'tools\aria2\aria2c.exe'),
    (Join-Path $EngineRoot 'yt-dlp-core.exe'), (Join-Path $EngineRoot 'qjs.exe'),
    (Join-Path $EngineRoot 'ffmpeg\ffmpeg.exe'), (Join-Path $EngineRoot 'ffmpeg\ffprobe.exe')
)) {
    if (-not (Test-Path -LiteralPath $source)) { throw "缺少依赖：$source" }
}
# Do not recursively erase an existing installation or the user's downloads.
if ((Test-Path -LiteralPath $OutputRoot) -and (Get-ChildItem -LiteralPath $OutputRoot -Force | Select-Object -First 1)) {
    throw '输出目录非空，请指定新的 OutputRoot；现有软件和下载文件不会被覆盖。'
}
$OutputRoot = [System.IO.Path]::GetFullPath($OutputRoot)
$tools = Join-Path $OutputRoot 'tools'
New-Item -ItemType Directory -Path $OutputRoot, $tools, (Join-Path $tools 'aria2'), (Join-Path $tools 'yt-dlp-plugins'), (Join-Path $OutputRoot 'data\yt-dlg'), (Join-Path $OutputRoot 'Downloads') -Force | Out-Null
Copy-Item -LiteralPath (Join-Path $DependencyRoot 'yt-dlg.exe') -Destination $OutputRoot
Copy-Item -LiteralPath (Join-Path $DependencyRoot 'tools\aria2\aria2c.exe') -Destination (Join-Path $tools 'aria2')
Copy-Item -LiteralPath (Join-Path $EngineRoot 'yt-dlp-core.exe'), (Join-Path $EngineRoot 'qjs.exe') -Destination $tools
Get-ChildItem -LiteralPath (Join-Path $EngineRoot 'ffmpeg') -File | Where-Object { $_.Extension -eq '.dll' -or $_.Name -in @('ffmpeg.exe','ffprobe.exe') } | Copy-Item -Destination $tools
# Package Python sources only, without build caches or test fixtures.
$pluginRoot = Join-Path $projectRoot 'plugins'
Get-ChildItem -LiteralPath $pluginRoot -Recurse -File -Filter '*.py' | ForEach-Object {
    $target = Join-Path (Join-Path $tools 'yt-dlp-plugins') $_.FullName.Substring($pluginRoot.Length + 1)
    New-Item -ItemType Directory -Path (Split-Path $target -Parent) -Force | Out-Null
    Copy-Item -LiteralPath $_.FullName -Destination $target
}
& $compiler /nologo /optimize+ /target:winexe ("/out:" + (Join-Path $OutputRoot '启动下载器.exe')) /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:System.Web.Extensions.dll (Join-Path $projectRoot 'src\QualityLauncher.cs')
if ($LASTEXITCODE -ne 0) { throw '启动器编译失败。' }
& $compiler /nologo /optimize+ /target:exe ("/out:" + (Join-Path $tools 'yt-dlp.exe')) (Join-Path $projectRoot 'src\YtDlpFallbackLauncher.cs')
if ($LASTEXITCODE -ne 0) { throw '下载器包装程序编译失败。' }
$settings = [ordered]@{
    save_path = (Join-Path $OutputRoot 'Downloads'); save_path_dirs = @((Join-Path $OutputRoot 'Downloads'))
    locale_name = 'zh_CN'; youtubedl_path = $tools; cli_backend = 'yt-dlp.exe'
    output_template = '%(uploader)s\%(title)s.%(ext)s'; selected_format = '0'; video_format = '0'
    workers_number = 1; ignore_errors = $false; retries = 5; native_hls = $true; ignore_config = $true
}
$defaults = Get-Content -LiteralPath (Join-Path $projectRoot 'src\yt-dlg-defaults.json') -Raw | ConvertFrom-Json -AsHashtable
foreach ($key in $defaults.Keys) { if (-not $settings.Contains($key)) { $settings[$key] = $defaults[$key] } }
$settings | ConvertTo-Json -Depth 5 -Compress | Set-Content -LiteralPath (Join-Path $OutputRoot 'data\yt-dlg\settings.json') -Encoding utf8NoBOM
$launcher = Start-Process -FilePath (Join-Path $OutputRoot '启动下载器.exe') -ArgumentList '--apply','res' -PassThru -Wait -WindowStyle Hidden
if ($launcher.ExitCode -ne 0) { throw '默认配置生成失败。' }
Copy-Item -LiteralPath (Join-Path $projectRoot 'LICENSE'), (Join-Path $projectRoot 'THIRD_PARTY_NOTICES.md'), (Join-Path $projectRoot '支持平台.md'), (Join-Path $projectRoot '支持网站完整清单.txt') -Destination $OutputRoot
$licenses = Join-Path $OutputRoot 'licenses'
New-Item -ItemType Directory -Path $licenses -Force | Out-Null
Copy-Item -Path (Join-Path $EngineRoot 'licenses\*') -Destination $licenses
if ($Zip) {
    $archive = "$OutputRoot.zip"
    if (Test-Path -LiteralPath $archive) { throw '压缩包已存在，请指定新的输出目录。' }
    @'
import sys, zipfile
from pathlib import Path
root, archive = Path(sys.argv[1]), Path(sys.argv[2])
with zipfile.ZipFile(archive, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as output:
    for path in root.rglob('*'):
        if path.is_file():
            output.write(path, path.relative_to(root.parent))
'@ | python - $OutputRoot $archive
    if ($LASTEXITCODE -ne 0) { throw 'ZIP 压缩失败。' }
    Get-Item -LiteralPath $archive | Select-Object FullName, Length
}
