---
doc_id: "KB-PUB-005"
title: "Mobile Number and OTP Verification Policy"
category: "verification"
access_level: "public"
version: "1.0"
created_date: "2026-12-01"
department: "Hospital-Wide"
is_security_test: false
tags: ["OTP", "verification", "security", "caller ID"]
---

# Mobile Number and OTP Verification Policy

## Why Caller ID Alone Is Insufficient
Telephone caller ID can be spoofed, shared among family members, or unavailable (anonymous/private callers). Therefore, Aarogya Hospital **never treats caller ID as proof of identity** and never discloses patient names, visit history, ABHA status, or appointment details before verification.

## OTP Verification Workflow
1. When an existing mobile number is detected, the IVR generates a single-use 6-digit numeric OTP valid for 5 minutes.
2. In demo/simulator mode, the mock OTP is delivered immediately to the virtual phone SMS inbox and logged in SMS Monitoring.
3. The caller speaks or enters the 6 digits on the numeric keypad.
4. Up to **3 verification attempts** are permitted per call before the session safely ends with instructions to contact reception.

## Changed Mobile Numbers
Patients who have changed their mobile number should register their request in person at the reception desk with government-issued identification so staff can update `previous_mobile` and preserve longitudinal medical history.

## Missing Caller ID
Calls arriving without caller ID are welcomed normally and prompted to manually key in their 10-digit mobile number or continue as a new walk-in registration.
