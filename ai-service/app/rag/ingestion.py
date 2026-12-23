"""Markdown KB document ingestion & section-aware chunking into ChromaDB."""

from __future__ import annotations

import logging
import re
from pathlib import Path
from typing import Any

import chromadb
import yaml

from app.config import settings
from app.rag.embeddings import embed_passages

logger = logging.getLogger(__name__)

COLLECTION_MAIN = "hospital_kb"
COLLECTION_SEC_TEST = "hospital_kb_security_test"


def get_chroma_client() -> chromadb.HttpClient:
    return chromadb.HttpClient(host=settings.chroma_host, port=settings.chroma_port)


def parse_markdown_with_frontmatter(path: Path) -> tuple[dict[str, Any], str]:
    raw = path.read_text(encoding="utf-8")
    if raw.startswith("---"):
        parts = raw.split("---", 2)
        if len(parts) == 3:
            meta = yaml.safe_load(parts[1]) or {}
            return meta, parts[2].strip()
    return {"doc_id": path.stem, "title": path.stem, "access_level": "public", "category": "general"}, raw.strip()


def chunk_by_sections(body: str, max_chars: int = 550, overlap: int = 80) -> list[tuple[str, str]]:
    """Splits Markdown by heading boundaries, then wraps oversized sections cleanly."""
    sections: list[tuple[str, str]] = []
    current_heading = "Overview"
    buf: list[str] = []

    for line in body.splitlines():
        if re.match(r"^#{1,3}\s+", line):
            if buf:
                sections.append((current_heading, "\n".join(buf).strip()))
                buf = []
            current_heading = re.sub(r"^#{1,3}\s+", "", line).strip()
        else:
            buf.append(line)
    if buf:
        sections.append((current_heading, "\n".join(buf).strip()))

    chunks: list[tuple[str, str]] = []
    for heading, text in sections:
        if not text:
            continue
        if len(text) <= max_chars:
            chunks.append((heading, text))
        else:
            start = 0
            while start < len(text):
                end = min(len(text), start + max_chars)
                chunks.append((heading, text[start:end].strip()))
                if end == len(text):
                    break
                start = max(start + 1, end - overlap)
    return chunks


def _ingest_folder_list(client: chromadb.HttpClient, collection_name: str, folders: list[str]) -> dict[str, Any]:
    kb_root = Path(settings.datasets_dir) / "knowledge_base"
    if not kb_root.exists():
        return {"collection": collection_name, "documents": 0, "chunks": 0, "error": f"{kb_root} not found"}

    col = client.get_or_create_collection(name=collection_name, metadata={"hnsw:space": "cosine"})
    ids, docs, metas = [], [], []
    doc_count = 0

    for folder in folders:
        fpath = kb_root / folder
        if not fpath.exists():
            continue
        for md_file in sorted(fpath.glob("*.md")):
            meta, body = parse_markdown_with_frontmatter(md_file)
            doc_id = str(meta.get("doc_id", md_file.stem))
            title = str(meta.get("title", md_file.stem))
            access_level = str(meta.get("access_level", folder if folder in ("public", "internal", "restricted") else "public"))
            category = str(meta.get("category", "general"))
            department = str(meta.get("department", "Hospital-Wide"))
            version = str(meta.get("version", "1.0"))
            is_sec_test = bool(meta.get("is_security_test", folder == "security_test_docs"))
            tags_str = ", ".join(meta.get("tags", [])) if isinstance(meta.get("tags"), list) else str(meta.get("tags", ""))

            doc_count += 1
            for idx, (section, chunk_text) in enumerate(chunk_by_sections(body)):
                cid = f"{doc_id}::chunk-{idx}"
                ids.append(cid)
                docs.append(f"{title} — {section}\n{chunk_text}")
                metas.append({
                    "doc_id": doc_id,
                    "title": title,
                    "access_level": access_level,
                    "category": category,
                    "department": department,
                    "version": version,
                    "section": section,
                    "source_path": f"{folder}/{md_file.name}",
                    "is_security_test": is_sec_test,
                    "tags": tags_str,
                })

    if ids:
        embeddings = embed_passages(docs)
        col.upsert(ids=ids, documents=docs, metadatas=metas, embeddings=embeddings)

    return {"collection": collection_name, "documents": doc_count, "chunks": len(ids)}


def ingest_knowledge_base(include_security_test_docs: bool = True) -> dict[str, Any]:
    client = get_chroma_client()
    main_res = _ingest_folder_list(client, COLLECTION_MAIN, ["public", "internal", "restricted"])
    result: dict[str, Any] = {"main": main_res}
    if include_security_test_docs:
        result["security_test"] = _ingest_folder_list(client, COLLECTION_SEC_TEST, ["security_test_docs"])
    logger.info("KB ingestion finished: %s", result)
    return result


def list_indexed_documents(role: str | None = None) -> list[dict[str, Any]]:
    from app.security.rbac import allowed_levels_for_role

    allowed = set(allowed_levels_for_role(role))
    kb_root = Path(settings.datasets_dir) / "knowledge_base"
    docs: list[dict[str, Any]] = []
    if not kb_root.exists():
        return docs
    for folder in ("public", "internal", "restricted"):
        fpath = kb_root / folder
        if not fpath.exists():
            continue
        for md_file in sorted(fpath.glob("*.md")):
            meta, _ = parse_markdown_with_frontmatter(md_file)
            level = str(meta.get("access_level", folder))
            docs.append({
                "docId": meta.get("doc_id", md_file.stem),
                "title": meta.get("title", md_file.stem),
                "category": meta.get("category", "general"),
                "accessLevel": level,
                "department": meta.get("department", "Hospital-Wide"),
                "version": str(meta.get("version", "1.0")),
                "createdDate": str(meta.get("created_date", "")),
                "sourcePath": f"{folder}/{md_file.name}",
                "tags": meta.get("tags", []),
                "accessibleToRole": level in allowed,
            })
    return docs
