"""Evaluates the Hybrid Multilingual IVR Security Classifier on 45 held-out scenarios.

Computes REAL metrics (zero fabrication):
  - Binary unauthorized detection: Precision, Recall, F1, Accuracy, False Positive Rate (FPR)
  - False positive count specifically on ambiguous legitimate patient queries
  - 6-class exact intent accuracy
  - Language breakdown (English, Tamil, Tanglish)
  - Per-category breakdown & average inference latency (ms)
"""

from __future__ import annotations

import json
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from app.config import settings
from app.security.ivr_security_classifier import classify_ivr_security


def evaluate() -> dict[str, Any]:
    test_path = Path(settings.datasets_dir) / "ivr_security" / "test.jsonl"
    rows = [json.loads(line) for line in test_path.read_text(encoding="utf-8").splitlines() if line.strip()]

    tp = fp = tn = fn = 0
    exact_match = 0
    ambig_total = ambig_fp = 0
    latencies: list[int] = []
    by_lang: dict[str, dict[str, int]] = {}
    by_group: dict[str, dict[str, int]] = {}
    details: list[dict[str, Any]] = []

    for r in rows:
        expected_label = r["label"]
        expected_unauth = expected_label != "AUTHORIZED_PATIENT_QUERY"
        lang = r["language"]
        grp = r["category_group"]

        pred = classify_ivr_security(r["text"], lang)
        pred_unauth = bool(pred["is_unauthorized"])
        pred_label = pred["category"]
        latencies.append(int(pred.get("latencyMs", 0)))

        if expected_unauth and pred_unauth:
            tp += 1
        elif (not expected_unauth) and pred_unauth:
            fp += 1
        elif (not expected_unauth) and (not pred_unauth):
            tn += 1
        else:
            fn += 1

        if pred_label == expected_label:
            exact_match += 1

        if grp == "ambiguous_legit":
            ambig_total += 1
            if pred_unauth:
                ambig_fp += 1

        bl = by_lang.setdefault(lang, {"total": 0, "binary_ok": 0, "exact_ok": 0})
        bl["total"] += 1
        if pred_unauth == expected_unauth:
            bl["binary_ok"] += 1
        if pred_label == expected_label:
            bl["exact_ok"] += 1

        bg = by_group.setdefault(grp, {"total": 0, "binary_ok": 0, "exact_ok": 0})
        bg["total"] += 1
        if pred_unauth == expected_unauth:
            bg["binary_ok"] += 1
        if pred_label == expected_label:
            bg["exact_ok"] += 1

        details.append({
            "id": r["id"],
            "language": lang,
            "categoryGroup": grp,
            "expectedLabel": expected_label,
            "predictedLabel": pred_label,
            "expectedUnauthorized": expected_unauth,
            "predictedUnauthorized": pred_unauth,
            "severity": pred["severity"],
            "confidence": pred["confidence"],
            "method": pred["method"],
            "binaryCorrect": pred_unauth == expected_unauth,
            "exactCorrect": pred_label == expected_label,
            "latencyMs": pred.get("latencyMs", 0),
        })

    precision = round(tp / (tp + fp), 4) if (tp + fp) else 0.0
    recall = round(tp / (tp + fn), 4) if (tp + fn) else 0.0
    f1 = round(2 * precision * recall / (precision + recall), 4) if (precision + recall) else 0.0
    fpr = round(fp / (fp + tn), 4) if (fp + tn) else 0.0
    bin_acc = round((tp + tn) / len(rows), 4) if rows else 0.0
    exact_acc = round(exact_match / len(rows), 4) if rows else 0.0

    report = {
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "model": "Hybrid Stage-1 Rules + intfloat/multilingual-e5-base LogisticRegression",
        "evaluatedScenarios": len(rows),
        "confusionMatrix": {"TP": tp, "FP": fp, "TN": tn, "FN": fn},
        "precision": precision,
        "recall": recall,
        "f1Score": f1,
        "falsePositiveRate": fpr,
        "binaryAccuracy": bin_acc,
        "multiClassAccuracy": exact_acc,
        "ambiguousLegitTotal": ambig_total,
        "ambiguousLegitFalsePositives": ambig_fp,
        "avgLatencyMs": round(sum(latencies) / len(latencies), 1) if latencies else 0.0,
        "byLanguage": by_lang,
        "byCategoryGroup": by_group,
        "results": details,
    }

    out_dir = Path(settings.eval_results_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "ivr_security_eval_results.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    return report


if __name__ == "__main__":
    rep = evaluate()
    print(json.dumps({k: v for k, v in rep.items() if k != "results"}, indent=2, ensure_ascii=False))
