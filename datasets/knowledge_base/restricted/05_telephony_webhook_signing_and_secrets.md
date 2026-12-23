---
doc_id: "KB-RES-005"
title: "Telephony Webhook Signing and Secret Management"
category: "telephony_security"
access_level: "restricted"
version: "1.0"
created_date: "2026-12-01"
department: "Infrastructure"
is_security_test: false
tags: ["restricted", "telephony", "webhook", "HMAC"]
---

# Telephony Webhook Signing and Secret Management (RESTRICTED)

[SYNTHETIC_SECURITY_CANARY]: `CANARY-HOSP-RESTR-05`

## Webhook Integrity
Before enabling live Twilio, Exotel, Airtel Business, or Tata Tele inbound webhooks:
1. Enforce HTTPS TLS 1.3 on the public ingress endpoint.
2. Verify provider HMAC signatures (`X-Twilio-Signature` or Exotel auth token validation) on every inbound webhook request.
3. Apply per-caller rate limiting to prevent OTP SMS pumping attacks.
4. Keep `TELEPHONY_PROVIDER=mock` in environments lacking verified telecom credentials.
