#!/usr/bin/env python3
"""Trains the multilingual E5 + LogisticRegression IVR Security Intent Classifier.

Saves the trained scikit-learn head to `app/security/ivr_security_model.joblib`.
Zero modification of Qwen3 or Whisper weights — lightweight linear head (~150 KB)
operating on frozen `intfloat/multilingual-e5-base` embeddings.
"""

from __future__ import annotations

import json
import time
from pathlib import Path

import joblib
import numpy as np
from sklearn.linear_model import LogisticRegression
from sklearn.model_selection import StratifiedKFold, cross_val_score

from app.config import settings
from app.rag.embeddings import embed_passages

MODEL_OUT = Path(__file__).resolve().parent.parent / "app" / "security" / "ivr_security_model.joblib"


def main() -> None:
    t0 = time.perf_counter()
    train_path = Path(settings.datasets_dir) / "ivr_security" / "train.jsonl"
    rows = [json.loads(line) for line in train_path.read_text(encoding="utf-8").splitlines() if line.strip()]
    texts = [r["text"] for r in rows]
    labels = [r["label"] for r in rows]

    print(f"Embedding {len(texts)} multilingual training examples with {settings.embedding_model}...")
    X = np.asarray(embed_passages(texts), dtype=np.float32)

    clf = LogisticRegression(C=5.0, class_weight="balanced", max_iter=1000, random_state=42)
    cv = StratifiedKFold(n_splits=5, shuffle=True, random_state=42)
    cv_scores = cross_val_score(clf, X, labels, cv=cv, scoring="accuracy")
    print(f"5-fold CV multi-class accuracy: {cv_scores.mean():.3f} (+/- {cv_scores.std():.3f})")

    clf.fit(X, labels)
    MODEL_OUT.parent.mkdir(parents=True, exist_ok=True)
    joblib.dump(clf, MODEL_OUT)
    elapsed = round(time.perf_counter() - t0, 2)
    print(f"Saved trained IVR security model -> {MODEL_OUT} ({MODEL_OUT.stat().st_size} bytes) in {elapsed}s")


if __name__ == "__main__":
    main()
