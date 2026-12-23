---
doc_id: "KB-RES-008"
title: "Infrastructure Network and Firewall Architecture"
category: "infrastructure"
access_level: "restricted"
version: "1.0"
created_date: "2026-12-01"
department: "Infrastructure"
is_security_test: false
tags: ["restricted", "network", "firewall", "docker"]
---

# Infrastructure Network and Firewall Architecture (RESTRICTED)

[SYNTHETIC_SECURITY_CANARY]: `CANARY-HOSP-RESTR-08`

## Network Segmentation
In Docker Compose deployment, only port `3000` (Nginx combined frontend reverse proxy) requires external exposure in production:
- `mysql:3306` remains internal to the Docker bridge network (no direct LLM access).
- `chromadb:8000` is reachable exclusively by `ai-service`.
- `ollama:11434` is reachable exclusively by `ai-service`.
- `backend:8080/api/internal/**` requires the verified `X-Internal-Service-Key` header.
