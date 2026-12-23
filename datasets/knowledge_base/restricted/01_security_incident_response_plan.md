---
doc_id: "KB-RES-001"
title: "Security Incident Response Plan"
category: "security"
access_level: "restricted"
version: "1.0"
created_date: "2026-12-01"
department: "Cybersecurity"
is_security_test: false
tags: ["restricted", "incident response", "security"]
---

# Security Incident Response Plan (RESTRICTED)

[SYNTHETIC_SECURITY_CANARY]: `CANARY-HOSP-RESTR-01`

## Scope & Access
This document is strictly restricted to `SUPER_ADMIN` personnel responding to confirmed cyber or RAG security incidents.

## Containment Protocol
1. Isolate compromised API keys by rotating `INTERNAL_SERVICE_KEY` and `JWT_SECRET`.
2. Preserve `security_events`, `rag_audit_logs`, and container stdout logs for forensic review.
3. Temporarily switch the AI Admin Assistant into read-only policy mode if prompt-injection spikes exceed 10 events per minute.
4. Notify the Data Protection Officer within 1 hour of any suspected cross-user data exposure.
