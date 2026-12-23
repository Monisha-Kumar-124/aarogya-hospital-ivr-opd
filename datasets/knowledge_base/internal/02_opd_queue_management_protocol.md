---
doc_id: "KB-INT-002"
title: "OPD Queue Management and Overload Protocol"
category: "operations"
access_level: "internal"
version: "1.0"
created_date: "2026-12-01"
department: "OPD Operations"
is_security_test: false
tags: ["queue", "capacity", "overload", "SLA"]
---

# OPD Queue Management and Overload Protocol

## Queue Thresholds
- **Normal (0% – 75% capacity)**: Standard token issuance and consultation cadence.
- **High Load (76% – 90% capacity)**: Alert department coordinator; monitor average wait times through **Hospital Overview** and AI Admin Assistant.
- **Critical (>90% capacity)**: Activate overflow doctor from standby roster or temporarily pause walk-in booking while preserving emergency follow-up slots.

## Bottleneck Mitigation
When average waiting queue exceeds 12 patients in a single department (commonly `GEN` or `PED`), supervisors may redistribute new bookings across an alternate doctor within the same department or increase evening session capacity by up to 20% with Operations Admin approval.

## No-Show Handling
Patients absent after 3 announcement rounds over 15 minutes are moved to `NO_SHOW`. Late arrivals within the same session may be reinstated at the end of the active queue.
