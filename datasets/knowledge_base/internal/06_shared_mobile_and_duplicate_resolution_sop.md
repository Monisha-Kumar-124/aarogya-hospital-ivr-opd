---
doc_id: "KB-INT-006"
title: "Shared Mobile and Duplicate Patient Resolution SOP"
category: "data_quality"
access_level: "internal"
version: "1.0"
created_date: "2026-12-01"
department: "Medical Records"
is_security_test: false
tags: ["shared mobile", "duplicate", "merge", "data quality"]
---

# Shared Mobile and Duplicate Patient Resolution SOP

## Shared Mobile Numbers
Shared family numbers are valid and expected. Never overwrite an existing family member's name when registering a child or elderly parent under the same phone number. During IVR calls, the system returns masked candidate hints (`SHARED_MOBILE`) only after OTP verification so the caller selects the right family member.

## Duplicate Record Review
Records flagged `DUPLICATE_FLAGGED` must be reviewed weekly by Medical Records staff:
1. Compare full name, age, gender, city, and `previous_mobile`.
2. Confirm whether the two entries represent the same individual or distinct family members.
3. Preserve the original `PAT-2026-XXXX` ID with the longest token history.
