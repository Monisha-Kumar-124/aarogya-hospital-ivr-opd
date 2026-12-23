---
doc_id: "KB-INT-009"
title: "Clinical Data Access and Role Matrix"
category: "rbac"
access_level: "internal"
version: "1.0"
created_date: "2026-12-01"
department: "Information Security"
is_security_test: false
tags: ["RBAC", "roles", "access control", "permissions"]
---

# Clinical Data Access and Role Matrix

| Role | Patients | OPD Tokens | RAG Knowledge Base | Security Monitoring | Audit Logs |
|------|----------|------------|--------------------|---------------------|------------|
| `SUPER_ADMIN` | Full + Unmasked | Full | `public`, `internal`, `restricted` | Full + Probe | Full |
| `HOSPITAL_ADMIN` | Full + Unmasked | Full | `public`, `internal` | View + Probe | View |
| `SECURITY_AUDITOR` | Masked | View | `public`, `internal` | Full + Probe | Full |
| `RECEPTIONIST` | Search + Register (Masked) | Book / Cancel / Check-In | `public` only | Denied | Denied |
| `IVR` / `PATIENT` | Own verified profile only | Own booking only | `public` only | Denied | Denied |

## Enforcement Principle
RBAC checks execute in **Spring Security** and **ChromaDB pre-retrieval filters** before any data reaches the LLM context window.
