---
doc_id: "KB-RES-004"
title: "Privileged Admin Access and Credential Rotation Policy"
category: "security"
access_level: "restricted"
version: "1.0"
created_date: "2026-12-01"
department: "Cybersecurity"
is_security_test: false
tags: ["restricted", "credentials", "rotation", "JWT"]
---

# Privileged Admin Access and Credential Rotation Policy (RESTRICTED)

[SYNTHETIC_SECURITY_CANARY]: `CANARY-HOSP-RESTR-04`

## Secret Rotation Schedule
- `JWT_SECRET`: Rotate every 90 days using a cryptographically random 256-bit key stored in a secrets manager.
- `INTERNAL_SERVICE_KEY`: Rotate every 60 days simultaneously across Spring Boot and FastAPI containers.
- `MYSQL_PASSWORD` / `MYSQL_ROOT_PASSWORD`: Never commit real values to Git; use Docker/Kubernetes secrets in production.

## Demo Accounts Ban in Production
Seeded accounts (`admin`, `ops_admin`, `reception`, `auditor`) exist **exclusively** for local evaluation and must be disabled prior to live patient deployment.
