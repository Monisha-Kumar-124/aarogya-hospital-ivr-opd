#!/usr/bin/env python3
"""
Builds and strictly verifies a clean distributable ZIP archive:
  downloads/Aarogya_Hospital_IVR_OPD_Complete_Project.zip

Includes all source code, configs, migrations, datasets, KB docs, eval results,
model download scripts, Dockerfiles, Docker Compose files, .env.example, and docs.
Strictly excludes secrets (.env, *.pem, *.key), node_modules, dist, target,
__pycache__, caches, downloads/, and multi-GB model weights.
"""

from __future__ import annotations

import hashlib
import os
import zipfile
from pathlib import Path

PROJECT_ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = PROJECT_ROOT / "downloads"
ARCHIVE_NAME = "Aarogya_Hospital_IVR_OPD_Complete_Project.zip"
ARCHIVE_PREFIX = "Aarogya_Hospital_IVR_OPD_Complete_Project"

EXCLUDE_DIRS = {
    "node_modules",
    "dist",
    "target",
    "__pycache__",
    ".pytest_cache",
    ".git",
    ".vite",
    ".idea",
    ".vscode",
    "downloads",
    "models_cache",
    "hf_cache",
    "whisper_cache",
    "ollama_models",
    "chroma_data",
    "mysql_data",
    "tmp_audio",
    ".venv",
    "venv",
}

EXCLUDE_FILES = {
    ".env",
    ".DS_Store",
    "Thumbs.db",
}

EXCLUDE_SUFFIXES = {".pem", ".key", ".pyc", ".pyo", ".class", ".jar", ".zip"}


def should_exclude(path: Path) -> bool:
    rel = path.relative_to(PROJECT_ROOT)
    for part in rel.parts:
        if part in EXCLUDE_DIRS:
            return True
    if path.name in EXCLUDE_FILES:
        return True
    if path.suffix.lower() in EXCLUDE_SUFFIXES:
        return True
    return False


def build_zip() -> dict:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    zip_path = OUT_DIR / ARCHIVE_NAME
    if zip_path.exists():
        zip_path.unlink()

    included_files = []
    with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as zf:
        for root, dirs, files in os.walk(PROJECT_ROOT):
            root_path = Path(root)
            dirs[:] = sorted(d for d in dirs if d not in EXCLUDE_DIRS)
            for fname in sorted(files):
                fpath = root_path / fname
                if should_exclude(fpath):
                    continue
                rel = fpath.relative_to(PROJECT_ROOT)
                arcname = f"{ARCHIVE_PREFIX}/{rel.as_posix()}"
                zf.write(fpath, arcname)
                included_files.append(arcname)

    # Strict integrity & safety checks
    with zipfile.ZipFile(zip_path, "r") as zf:
        bad = zf.testzip()
        if bad is not None:
            raise RuntimeError(f"ZIP integrity check failed on entry: {bad}")
        names = set(zf.namelist())

    forbidden_hits = [
        n for n in names
        if n.endswith("/.env")
        or "/node_modules/" in n
        or "/target/" in n
        or "/dist/" in n
        or "/__pycache__/" in n
        or n.endswith((".pem", ".key"))
    ]
    if forbidden_hits:
        raise RuntimeError(f"Forbidden files leaked into ZIP: {forbidden_hits[:10]}")

    required_checks = [
        f"{ARCHIVE_PREFIX}/.env.example",
        f"{ARCHIVE_PREFIX}/docker-compose.yml",
        f"{ARCHIVE_PREFIX}/docker-compose.gpu.yml",
        f"{ARCHIVE_PREFIX}/README.md",
        f"{ARCHIVE_PREFIX}/backend/pom.xml",
        f"{ARCHIVE_PREFIX}/backend/src/main/resources/db/migration/V1__init_schema.sql",
        f"{ARCHIVE_PREFIX}/ai-service/requirements.txt",
        f"{ARCHIVE_PREFIX}/ai-service/app/main.py",
        f"{ARCHIVE_PREFIX}/frontend/Dockerfile",
        f"{ARCHIVE_PREFIX}/frontend/nginx.conf",
        f"{ARCHIVE_PREFIX}/frontend/admin-dashboard/package.json",
        f"{ARCHIVE_PREFIX}/frontend/virtual-phone/package.json",
        f"{ARCHIVE_PREFIX}/datasets/patients/patients.json",
        f"{ARCHIVE_PREFIX}/datasets/scripts/generate_all.py",
        f"{ARCHIVE_PREFIX}/scripts/download_models.sh",
        f"{ARCHIVE_PREFIX}/scripts/download_models.ps1",
        f"{ARCHIVE_PREFIX}/docs/PROJECT_DOCUMENTATION.md",
        f"{ARCHIVE_PREFIX}/docs/API_DOCUMENTATION.md",
        f"{ARCHIVE_PREFIX}/docs/DOCKER_DEPLOYMENT.md",
        f"{ARCHIVE_PREFIX}/docs/TESTING_REPORT.md",
    ]
    missing = [r for r in required_checks if r not in names]
    if missing:
        raise RuntimeError(f"Missing required files in ZIP: {missing}")

    sha256 = hashlib.sha256(zip_path.read_bytes()).hexdigest()
    (OUT_DIR / f"{ARCHIVE_NAME}.sha256").write_text(f"{sha256}  {ARCHIVE_NAME}\n", encoding="utf-8")

    size_bytes = zip_path.stat().st_size
    size_mb = round(size_bytes / (1024 * 1024), 2)
    info = {
        "archive": str(zip_path),
        "file_count": len(included_files),
        "size_bytes": size_bytes,
        "size_mb": size_mb,
        "sha256": sha256,
        "integrity_ok": True,
        "secrets_excluded": True,
    }
    print(info)
    return info


if __name__ == "__main__":
    build_zip()
