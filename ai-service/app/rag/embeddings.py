"""Multilingual E5 embedding wrapper (intfloat/multilingual-e5-base)."""

from __future__ import annotations

import logging
import threading

from app.config import settings

logger = logging.getLogger(__name__)

_lock = threading.Lock()
_model = None
_model_error: str | None = None


def get_embedding_model():
    global _model, _model_error
    if _model is not None:
        return _model
    with _lock:
        if _model is not None:
            return _model
        try:
            from sentence_transformers import SentenceTransformer

            logger.info("Loading embedding model %s ...", settings.embedding_model)
            _model = SentenceTransformer(settings.embedding_model, device="cpu")
            _model_error = None
            logger.info("Embedding model loaded successfully.")
        except Exception as exc:
            _model_error = str(exc)
            logger.error("Failed to load embedding model %s: %s", settings.embedding_model, exc)
            raise
    return _model


def embedding_status() -> dict:
    return {
        "model": settings.embedding_model,
        "loaded": _model is not None,
        "error": _model_error,
    }


def embed_passages(texts: list[str]) -> list[list[float]]:
    model = get_embedding_model()
    prefixed = [f"passage: {t}" for t in texts]
    vecs = model.encode(prefixed, normalize_embeddings=True, batch_size=16, show_progress_bar=False)
    return [v.tolist() for v in vecs]


def embed_query(text: str) -> list[float]:
    model = get_embedding_model()
    vec = model.encode([f"query: {text}"], normalize_embeddings=True, show_progress_bar=False)[0]
    return vec.tolist()
