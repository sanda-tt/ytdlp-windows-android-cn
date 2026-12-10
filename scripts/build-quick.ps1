param(
    [Parameter(Mandatory=$true)][string]$PortableRoot,
    [string]$OutputFile = (Join-Path $PSScriptRoot '..\dist\视频下载器-快捷版.exe')
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
$archive = Join-Path $projectRoot 'dist\quick-payload.zip'
New-Item -ItemType Directory -Path (Split-Path $archive -Parent), (Split-Path ([IO.Path]::GetFullPath($OutputFile)) -Parent) -Force | Out-Null
@'
from pathlib import Path
import sys, zipfile
root, target = Path(sys.argv[1]), Path(sys.argv[2])
with zipfile.ZipFile(target, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for name in ('LICENSE', 'THIRD_PARTY_NOTICES.md', 'licenses', 'tools'):
        path = root / name
        if not path.exists(): raise FileNotFoundError(path)
        for item in path.rglob('*') if path.is_dir() else [path]:
            if item.is_file() and '__pycache__' not in item.parts and item.suffix not in ('.pyc', '.pyo'):
                z.write(item, item.relative_to(root))
'@ | python - $PortableRoot $archive
if ($LASTEXITCODE -ne 0) { throw '运行组件打包失败。' }
$compiler = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
$framework = Split-Path $compiler -Parent
$wpfReferences = @('WindowsBase.dll', 'PresentationCore.dll', 'PresentationFramework.dll') | ForEach-Object { '/r:' + (Join-Path $framework "WPF\$_") }
& $compiler /nologo /optimize+ /target:winexe /platform:x64 /main:QuickPortable ("/out:" + $OutputFile) ("/resource:" + $archive + ',payload.zip') ("/resource:" + (Join-Path $projectRoot 'src\DesktopApp.xaml') + ',DesktopApp.xaml') /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:System.Web.Extensions.dll /r:System.IO.Compression.dll /r:System.Xaml.dll $wpfReferences (Join-Path $projectRoot 'src\QuickPortable.cs') (Join-Path $projectRoot 'src\DesktopApp.cs')
if ($LASTEXITCODE -ne 0) { throw '快捷版编译失败。' }
Get-Item -LiteralPath $OutputFile | Select-Object FullName, Length
