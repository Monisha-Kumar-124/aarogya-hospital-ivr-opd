---
doc_id: "KB-PUB-003"
title: "Appointment Cancellation and Rescheduling Policy"
category: "cancellation"
access_level: "public"
version: "1.0"
created_date: "2026-12-01"
department: "Hospital-Wide"
is_security_test: false
tags: ["cancel", "reschedule", "refund", "OPD"]
---

# Appointment Cancellation and Rescheduling Policy

## Patient-Initiated Cancellation
Patients may cancel a booked OPD token before entering consultation (`BOOKED` or `CHECKED_IN` status) via the AI IVR helpline or reception desk.
- Identity verification (OTP) is mandatory before cancelling a token over the phone.
- Patients must provide the exact token number and an optional cancellation reason.
- Upon cancellation, the token status immediately updates to `CANCELLED`, releasing the slot for waiting patients.
- A confirmation SMS is automatically dispatched recording the cancelled token number and reason.

## Rescheduling
To reschedule an appointment to another date or department, the patient's existing active token is cancelled first and a new token is booked against the target date/department so capacity counts remain strictly accurate.

## Non-Cancellable Statuses
Tokens already marked `IN_CONSULTATION` or `COMPLETED` cannot be cancelled. Patients needing administrative corrections must contact the OPD helpdesk.

## Hospital-Initiated Cancellation
If a doctor is summoned for an emergency procedure or goes on unplanned leave, affected tokens are either reassigned to an on-duty doctor in the same department or cancelled with priority rebooking SMS notifications sent to every affected patient.
