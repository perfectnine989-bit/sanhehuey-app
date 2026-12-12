#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "$(dirname "$0")"
input="$(realpath "${1:?Usage: bash personalize-tv.sh /path/to/app-debug.apk-or-artifact.zip}")"
secret=/root/.sanhehuey-tv-secret
[[ -s "$secret" ]] || { echo 'Missing TV provisioning secret'; exit 1; }
for cmd in python3 zipalign apksigner keytool; do
  command -v "$cmd" >/dev/null || { echo "Missing tool: $cmd"; exit 1; }
done
mkdir -p out
chmod 700 out
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
python3 - "$input" "$tmp/template.apk" <<'PY'
import sys, zipfile, shutil
from pathlib import Path
src, dst = map(Path, sys.argv[1:])
with zipfile.ZipFile(src) as z:
    if 'AndroidManifest.xml' in z.namelist():
        shutil.copyfile(src, dst)
    else:
        apks = [n for n in z.namelist() if n.endswith('.apk')]
        if len(apks) != 1:
            raise SystemExit('Expected exactly one APK in artifact')
        with z.open(apks[0]) as i, dst.open('wb') as o:
            shutil.copyfileobj(i,o)
PY
apksigner verify "$tmp/template.apk"
python3 - "$tmp/template.apk" "$tmp/unsigned.apk" "$secret" <<'PY'
import sys, zipfile, copy
from pathlib import Path
src, dst, secret = sys.argv[1:]
value = Path(secret).read_bytes().strip()
if not 32 <= len(value) <= 256:
    raise SystemExit('Invalid secret length')
with zipfile.ZipFile(src) as a, zipfile.ZipFile(dst, 'w') as b:
    for info in a.infolist():
        name = info.filename
        upper = name.upper()
        if name == 'assets/tv_provisioning.txt':
            raise SystemExit('Expected an unpersonalized template')
        if upper.startswith('META-INF/') and (
            upper.endswith(('.SF','.RSA','.DSA','.EC')) or
            upper == 'META-INF/MANIFEST.MF' or
            upper.split('/')[-1].startswith('SIG-')
        ):
            continue
        entry = copy.copy(info)
        entry.extra = b''
        b.writestr(entry, a.read(info))
    b.writestr('assets/tv_provisioning.txt', value, compress_type=zipfile.ZIP_DEFLATED)
PY
if zipalign -h 2>&1 | grep -q -- '-P '; then
  zipalign -P 16 -f 4 "$tmp/unsigned.apk" "$tmp/aligned.apk"
else
  zipalign -p -f 4 "$tmp/unsigned.apk" "$tmp/aligned.apk"
fi
keys=/root/.sanhehuey-tv-signing
mkdir -p "$keys"
chmod 700 "$keys"
if [[ ! -s "$keys/password" ]]; then
  [[ ! -e "$keys/key.p12" ]] || { echo 'Signing password missing'; exit 1; }
  python3 -c 'import secrets; print(secrets.token_hex(32))' > "$keys/password"
fi
if [[ ! -s "$keys/key.p12" ]]; then
  keytool -genkeypair -storetype PKCS12 -keystore "$keys/key.p12" \
    -storepass:file "$keys/password" -alias sanhehuey-tv -keyalg RSA \
    -keysize 2048 -validity 10000 -dname 'CN=SanHeHuey TV'
fi
apksigner sign --ks "$keys/key.p12" --ks-key-alias sanhehuey-tv \
  --ks-pass "file:$keys/password" --key-pass "file:$keys/password" \
  --out "$tmp/signed.apk" "$tmp/aligned.apk"
apksigner verify --verbose "$tmp/signed.apk"
install -m 600 "$tmp/signed.apk" out/sanhehuey-tv.apk
echo "PRIVATE APK: $(pwd)/out/sanhehuey-tv.apk"
ls -lh out/sanhehuey-tv.apk
