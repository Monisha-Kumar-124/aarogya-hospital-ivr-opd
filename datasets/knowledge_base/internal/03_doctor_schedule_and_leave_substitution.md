---
doc_id: "KB-INT-003"
title: "Doctor Schedule and Leave Substitution Policy"
category: "scheduling"
access_level: "internal"
version: "1.0"
created_date: "2026-12-01"
department: "Medical Administration"
is_security_test: false
tags: ["doctors", "leave", "roster", "substitution"]
---

# Doctor Schedule and Leave Substitution Policy

## Planned Leave
Doctors requesting planned leave must notify Medical Administration at least **7 days** in advance so OPD sessions can be marked inactive before tokens open for that date.

## Unplanned / Emergency Absence
1. Toggle the doctor's availability flag to **Unavailable** immediately in the **Departments & Doctors** module.
2. Reassign pending `BOOKED` tokens to a peer specialist within the same department wherever possible.
3. If reassignment is impossible, cancel affected tokens with reason `"Doctor on emergency duty"` so automated cancellation SMS alerts reach patients promptly.

## Session Consistency
Never delete a doctor record that has historical OPD tokens. Always deactivate availability to preserve referential integrity and historical analytics accuracy.
