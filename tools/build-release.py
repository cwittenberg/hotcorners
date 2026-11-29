#!/usr/bin/env python3
"""Build a locally signed APK and AAB; keep the update signing key outside source control."""
import hashlib
import json
import os
import re
from pathlib import Path
import secrets
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent
PRIVATE = ROOT / '.local'
PRIVATE.mkdir(mode=0o700, exist_ok=True)
credentials = PRIVATE / 'signing.json'
env = os.environ.copy()
subprocess.run([sys.executable, str(ROOT / 'tools/generate-locales.py'), '--check'], cwd=ROOT, check=True)
if not env.get('HOTCORNERS_KEYSTORE'):
    if not credentials.exists():
        password = secrets.token_urlsafe(32)
        key = PRIVATE / 'hotcorners-release.p12'
        if key.exists():
            raise SystemExit('Signing key exists without its password file. Restore signing.json before building.')
        key_env = env | {'HC_LOCAL_STOREPASS': password}
        subprocess.run([
            'keytool', '-genkeypair', '-keystore', str(key), '-storetype', 'PKCS12',
            '-storepass:env', 'HC_LOCAL_STOREPASS', '-keypass:env', 'HC_LOCAL_STOREPASS',
            '-alias', 'hotcorners', '-keyalg', 'RSA', '-keysize', '3072',
            '-validity', '10000', '-dname', 'CN=HotCorners', '-noprompt'
        ], env=key_env, check=True)
        key.chmod(0o600)
        fd = os.open(credentials, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        with os.fdopen(fd, 'w') as file:
            json.dump({'password': password}, file)
    secret = json.loads(credentials.read_text())['password']
    env.update(HOTCORNERS_KEYSTORE=str(PRIVATE / 'hotcorners-release.p12'),
               HOTCORNERS_KEYSTORE_PASSWORD=secret,
               HOTCORNERS_KEY_ALIAS='hotcorners', HOTCORNERS_KEY_PASSWORD=secret)
subprocess.run([str(ROOT / 'gradlew'), '--no-daemon', '--console=plain',
                ':app:assembleRelease', ':app:bundleRelease', ':app:lintRelease'],
               cwd=ROOT, env=env, check=True)
dist = ROOT / 'dist'
dist.mkdir(exist_ok=True)
version = re.search(r"versionName\s+['\"]([^'\"]+)['\"]", (ROOT / 'app/build.gradle').read_text()).group(1)
for origin, name in [
    ('app/build/outputs/apk/release/app-release.apk', f'HotCorners-{version}.apk'),
    ('app/build/outputs/bundle/release/app-release.aab', f'HotCorners-{version}.aab')
]:
    target = dist / name
    shutil.copyfile(ROOT / origin, target)
    digest = hashlib.sha256(target.read_bytes()).hexdigest()
    (dist / (name + '.sha256')).write_text(f'{digest}  {name}\n')
    print(f'{target}: {target.stat().st_size:,} bytes, SHA-256 {digest}')
print('Keep .local/hotcorners-release.p12 and .local/signing.json backed up for future app updates.')
