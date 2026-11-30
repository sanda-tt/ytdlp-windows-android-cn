"""Fetch pinned release binaries and stage only the portable runtime files."""
import hashlib
import json
from pathlib import Path
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]


def prepare():
    output = ROOT / 'third_party/compact'
    output.mkdir(parents=True, exist_ok=True)
    sources = json.loads((ROOT / 'scripts/windows-dependencies.json').read_text())
    for source in sources:
        target = output / source['file']
        if not target.exists():
            with urllib.request.urlopen(source['url'], timeout=60) as response:
                data = response.read()
            if hashlib.sha256(data).hexdigest() != source['sha256']:
                raise ValueError('Upstream checksum mismatch: ' + source['file'])
            target.write_bytes(data)
        elif hashlib.sha256(target.read_bytes()).hexdigest() != source['sha256']:
            raise ValueError('Cached checksum mismatch: ' + str(target))
        if source['repo'].endswith('/FFmpeg-Builds'):
            binary_dir = output / 'ffmpeg'
            binary_dir.mkdir(exist_ok=True)
            with zipfile.ZipFile(target) as archive:
                for entry in archive.infolist():
                    name = Path(entry.filename).name
                    if '/bin/' in entry.filename and (name.endswith('.dll') or name in ('ffmpeg.exe', 'ffprobe.exe')):
                        (binary_dir / name).write_bytes(archive.read(entry))
        print('Ready:', source['file'])
    licenses = output / 'licenses'
    licenses.mkdir(exist_ok=True)
    for name, url in {
        'QuickJS-NG.txt': 'https://raw.githubusercontent.com/quickjs-ng/quickjs/v0.18.0/LICENSE',
        'FFmpeg-GPLv3.txt': 'https://raw.githubusercontent.com/FFmpeg/FFmpeg/master/COPYING.GPLv3',
        'aria2-GPLv2.txt': 'https://raw.githubusercontent.com/aria2/aria2/release-1.37.0/COPYING',
        'yt-dlp.txt': 'https://raw.githubusercontent.com/yt-dlp/yt-dlp/2026.11.23/LICENSE',
        'yt-dlg.txt': 'https://raw.githubusercontent.com/oleksis/youtube-dl-gui/v1.8.5/LICENSE',
    }.items():
        if not (licenses / name).exists():
            with urllib.request.urlopen(url, timeout=30) as response:
                (licenses / name).write_bytes(response.read())


if __name__ == '__main__':
    prepare()
