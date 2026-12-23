---
doc_id: "KB-PUB-002"
title: "OPD Token Booking Procedure"
category: "booking"
access_level: "public"
version: "1.0"
created_date: "2026-12-01"
department: "Hospital-Wide"
is_security_test: false
tags: ["token", "OPD", "booking", "queue", "appointment"]
---

# OPD Token Booking Procedure

## How OPD Tokens Work
Every outpatient consultation requires a unique OPD token generated exclusively by the hospital's backend booking engine. Token numbers follow the standard format:

`OPD-YYYYMMDD-DEPT-NNN`

For example, `OPD-20261222-GEN-004` represents the 4th General Medicine token issued on December 22, 2026.

## Booking Steps
1. Identify the patient profile via mobile lookup and verify identity using OTP.
2. Select an active clinical department based on live hospital availability.
3. Choose an available doctor or allow the system to assign the next open OPD session.
4. The system verifies remaining department daily capacity and checks for duplicate active bookings (one active token per patient, per department, per date).
5. Upon success, a sequential queue position and unique token number are persisted atomically.
6. A confirmation SMS is dispatched immediately with the token number, department floor location, date, and queue position.

## Reporting Time
Patients are requested to arrive at the respective department waiting lounge **15 minutes prior** to their estimated consultation slot. Unclaimed tokens marked absent after three consecutive queue calls may be classified as `NO_SHOW`.

## Same-Day Booking Limits
To ensure fair clinical access, each department maintains a configurable daily capacity cap. When a department reaches 100% capacity, callers are offered either the next available date or guidance to visit the triage desk for urgent symptoms.
