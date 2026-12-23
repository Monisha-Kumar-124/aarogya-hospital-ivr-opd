---
doc_id: "KB-INT-007"
title: "Daily Hospital Analytics and Reporting Procedure"
category: "analytics"
access_level: "internal"
version: "1.0"
created_date: "2026-12-01"
department: "Administration"
is_security_test: false
tags: ["analytics", "reporting", "KPIs", "assistant"]
---

# Daily Hospital Analytics and Reporting Procedure

## End-of-Day Checklist (06:00 PM)
Using the **AI Admin Assistant** or **Hospital Overview**, Operations Admins verify:
1. Total new patient registrations vs prior day baseline.
2. Department-wise OPD token load and utilization percentage.
3. Cancellation count and primary cancellation reasons.
4. IVR language distribution (`en`, `ta`, `en-ta`) and completion rate.
5. Security Monitoring summary (any prompt-injection or restricted-access alerts).

## Data Traceability Standard
Every numerical KPI reported to hospital leadership must originate strictly from approved backend analytics templates—never estimated or generated freehand by an LLM.
