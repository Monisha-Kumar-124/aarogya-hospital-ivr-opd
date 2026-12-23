---
doc_id: "KB-INT-012"
title: "Quality Assurance and Audit Trail SOP"
category: "qa"
access_level: "internal"
version: "1.0"
created_date: "2026-12-01"
department: "Quality Assurance"
is_security_test: false
tags: ["audit", "QA", "compliance", "RAG"]
---

# Quality Assurance and Audit Trail SOP

## Mandatory Logged Events
The system automatically records immutable audit logs for:
- User logins and failed authentication attempts.
- Patient registrations and profile updates.
- OPD token bookings, status transitions, and cancellations.
- AI Admin Assistant analytics queries and RAG document retrievals.
- Security events (prompt injection, restricted document attempts, canary detections).

## Monthly Review
The Quality Assurance team exports audit summaries monthly to verify compliance with hospital privacy standards and confirm zero unmitigated security incidents.
