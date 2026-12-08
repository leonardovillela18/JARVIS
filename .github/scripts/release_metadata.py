import hashlib
import json
import os
import re
from zipfile import ZipFile
from pathlib import Path

apk = Path("dist/jarvis.apk")
private_name = re.compile(
    r"\.(?:jks|keystore|p12|pfx|pem|key|pte|gguf)$|(?:^|/)(?:\.env[^/]*|tokenizer\.model|credentials\.json|secrets\.json)$",
    re.IGNORECASE,
)
private_content = re.compile(
    rb"gh[pousr]_[a-zA-Z0-9]{36,}|github_pat_[a-zA-Z0-9_]{70,}|"
    rb"-----BEGIN (?:RSA |EC |ENCRYPTED )?PRIVATE KEY-----\s+[A-Za-z0-9+/=]{20,}"
)
with ZipFile(apk) as archive:
    for entry in archive.infolist():
        if private_name.search(entry.filename) or private_content.search(archive.read(entry)):
            raise SystemExit("O APK contém uma entrada ou padrão proibido pela auditoria de segredos.")

with apk.open("rb") as stream:
    digest = hashlib.file_digest(stream, "sha256").hexdigest()

notes = Path("RELEASE_NOTES.md").read_text(encoding="utf-8").strip()[:6000]
# ASCII JSON stays within the Android client's 24 KiB manifest limit for ordinary text.
manifest = json.dumps({
    "schema": 1,
    "packageName": "br.com.jarvis",
    "versionCode": int(os.environ["VERSION_CODE"]),
    "versionName": os.environ["VERSION_NAME"],
    "sha256": digest,
    "bytes": apk.stat().st_size,
    "notes": notes,
}, ensure_ascii=False)
if not 0 < apk.stat().st_size <= 250 * 1024 * 1024 or len(manifest.encode("utf-8")) > 24 * 1024:
    raise SystemExit("APK ou metadados excedem os limites do cliente OTA")
Path("dist/jarvis-update.json").write_text(manifest, encoding="utf-8")
