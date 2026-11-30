"""Sign release APKs with a private key and the existing beta upgrade lineage.

Keys live outside this repository. --init generates the key once and imports the
local beta signer so existing installs can upgrade without deleting their data.
"""
import argparse
import json
import os
from pathlib import Path
import secrets
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--init', action='store_true')
    parser.add_argument('--signing-dir', type=Path,
                        default=Path.home() / '.android/signing/ytdlp-android')
    parser.add_argument('--build-tools', type=Path, required=True)
    parser.add_argument('--output', type=Path, default=ROOT / 'dist')
    args = parser.parse_args()
    directory = args.signing_dir.resolve()
    key = directory / 'release.p12'
    password = directory / 'release.password'
    legacy = directory / 'legacy-beta.keystore'
    lineage = directory / 'release.lineage'
    signer = ['java', '-jar', str(args.build_tools / 'lib/apksigner.jar')]
    old = ['--ks', str(legacy), '--ks-key-alias', 'androiddebugkey', '--ks-pass', 'pass:android']
    new = ['--ks', str(key), '--ks-key-alias', 'ytdlp-release',
           '--ks-pass', 'file:' + str(password)]

    if args.init:
        if any(path.exists() for path in (key, password, legacy, lineage)):
            raise RuntimeError('Signing material already exists; initialization will not overwrite it.')
        directory.mkdir(parents=True, exist_ok=True)
        if os.name == 'nt':
            identity = subprocess.check_output(['whoami'], text=True).strip()
            subprocess.run(['icacls', str(directory), '/inheritance:r', '/grant:r',
                            identity + ':(OI)(CI)F', 'SYSTEM:(OI)(CI)F'], check=True,
                           stdout=subprocess.DEVNULL)
        else:
            directory.chmod(0o700)
        password.write_text(secrets.token_urlsafe(48) + '\n', encoding='ascii')
        shutil.copy2(Path.home() / '.android/debug.keystore', legacy)
        subprocess.run(['keytool', '-genkeypair', '-storetype', 'PKCS12',
                        '-keystore', str(key), '-alias', 'ytdlp-release',
                        '-keyalg', 'RSA', '-keysize', '3072', '-validity', '10950',
                        '-dname', 'CN=Video Downloader Release, OU=ytdlp-windows-android-cn, O=sanda-tt',
                        '-storepass:file', str(password), '-keypass:file', str(password)], check=True)
        subprocess.run([*signer, 'rotate', '--out', str(lineage), '--old-signer', *old,
                        '--set-rollback', 'false', '--new-signer', *new], check=True)

    if not all(path.is_file() for path in (key, password, legacy, lineage)):
        raise RuntimeError('Release signing material is missing; use --init once or restore its private backup.')
    apk_dir = ROOT / 'android/app/build/outputs/apk/release'
    metadata = json.loads((apk_dir / 'output-metadata.json').read_text())
    args.output.mkdir(parents=True, exist_ok=True)
    for element in metadata['elements']:
        abi = next((item['value'] for item in element['filters'] if item['filterType'] == 'ABI'), 'universal')
        source = apk_dir / element['outputFile']
        destination = args.output / f"ytdlp-android-{element['versionName']}-{abi}.apk"
        subprocess.run([*signer, 'sign', '--out', str(destination),
                        '--lineage', str(lineage), '--rotation-min-sdk-version', '28',
                        '--v4-signing-enabled', 'false', '--debuggable-apk-permitted', 'false',
                        *old, '--next-signer', *new, str(source)], check=True)
        subprocess.run([*signer, 'verify', '--verbose', str(destination)], check=True)
        print(f'{destination} ({destination.stat().st_size / 1048576:.2f} MiB)')


if __name__ == '__main__':
    main()
