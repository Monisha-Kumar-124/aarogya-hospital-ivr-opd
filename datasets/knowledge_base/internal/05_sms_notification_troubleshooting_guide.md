---
doc_id: "KB-INT-005"
title: "SMS Notification and Gateway Troubleshooting Guide"
category: "notifications"
access_level: "internal"
version: "1.0"
created_date: "2026-12-01"
department: "IT & Operations"
is_security_test: false
tags: ["SMS", "OTP", "gateway", "troubleshooting"]
---

# SMS Notification and Gateway Troubleshooting Guide

## Mock vs Live SMS Mode
In development and demonstration mode (`TELEPHONY_PROVIDER=mock`), all OTP, Token Confirmation, and Cancellation messages are persisted to the `sms_logs` table with `provider=mock` and delivered immediately to the Virtual Phone SMS Inbox.

## Common Delivery Failure Reasons
- **Blank Mobile Number**: Occurs for `MISSING_CALLER_ID` callers before manual phone capture.
- **Invalid/Unreachable Format**: Ensure numbers follow E.164 format (`+91-...`).
- **Gateway Timeout (live mode)**: Retry queued notifications after confirming telecom DLT template approval in India.

## Verification Rule
Never read an OTP aloud from the SMS Monitoring dashboard to an unverified caller over an external phone line.
