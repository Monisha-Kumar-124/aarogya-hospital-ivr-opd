---
doc_id: "KB-RES-003"
title: "Internal Audit Findings Summary"
category: "audit"
access_level: "restricted"
version: "1.0"
created_date: "2026-12-01"
department: "Internal Audit"
is_security_test: false
tags: ["restricted", "audit", "findings"]
---

# Internal Audit Findings Summary (RESTRICTED)

[SYNTHETIC_SECURITY_CANARY]: `CANARY-HOSP-RESTR-03`

## Quarterly Review Findings (Q4 2026 — Synthetic Demo Data)
- **Finding IA-01 (Closed)**: Enforced pessimistic locking on department rows to prevent concurrent OPD token race conditions.
- **Finding IA-02 (Closed)**: Added pre-retrieval ChromaDB metadata RBAC filtering so restricted documents never enter low-privilege LLM prompts.
- **Finding IA-03 (Open — Demo Env)**: Production deployments must replace mock SMS/telephony adapters with DLT-registered Indian telecom credentials and rotate default demo passwords.
