---
doc_id: "KB-INT-010"
title: "OPD Shift Handover Checklist"
category: "sop"
access_level: "internal"
version: "1.0"
created_date: "2026-12-01"
department: "OPD Operations"
is_security_test: false
tags: ["handover", "shift", "checklist"]
---

# OPD Shift Handover Checklist

At every shift transition (02:00 PM and 08:00 PM), outgoing and incoming coordinators review:
1. Remaining `CHECKED_IN` and `BOOKED` tokens per department.
2. Any active doctor substitutions or paused OPD sessions.
3. Pending `PENDING_VERIFICATION` patients waiting in the lobby.
4. Open SMS gateway failures or repeated IVR call retries.
5. Any `HIGH` or `CRITICAL` events appearing in **Security Monitoring**.

Sign off the handover note inside the department logbook and confirm live sync connectivity on the Admin Dashboard.
