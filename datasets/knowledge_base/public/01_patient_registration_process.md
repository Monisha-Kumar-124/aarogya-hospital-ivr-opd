---
doc_id: "KB-PUB-001"
title: "Patient Registration Process"
category: "registration"
access_level: "public"
version: "1.0"
created_date: "2026-12-01"
department: "Hospital-Wide"
is_security_test: false
tags: ["registration", "new patient", "OPD", "ID"]
---

# Patient Registration Process

## Overview
All first-time visitors to Aarogya Multi-Specialty Hospital must complete a basic Outpatient Department (OPD) registration before receiving a consultation token. Registration can be completed through three channels: the hospital reception desk, the multilingual AI-powered IVR phone helpline, or the self-service virtual phone simulator.

## Required Information
To create a new patient profile, patients need to provide:
1. Full legal name.
2. Age (or date of birth) and gender.
3. Active mobile number for OTP verification and SMS token confirmation.
4. Optional residential city or address for follow-up communication.
5. Optional Ayushman Bharat Health Account (ABHA) identifier.

## Optional ABHA Linkage
Linking an ABHA ID is **strictly voluntary**. No patient shall be denied registration, emergency care, or an OPD token for not possessing an ABHA number. In demo environments, only synthetic placeholder identifiers (`DEMO-ABHA-XXXX-XXXX`) are accepted.

## Duplicate Protection & Shared Mobile Numbers
Families frequently share a single mobile number (for example, elderly parents or children registered under a caregiver's phone). The registration system supports shared mobile numbers by matching on both mobile number and patient name/age. If a duplicate registration attempt is detected with matching name, age, and mobile number, the system flags the record for reception review rather than creating duplicate medical histories.

## Verification Status
Once a patient verifies their mobile number via a 6-digit One-Time Password (OTP), the profile status becomes **ACTIVE** and mobile verification is marked complete. Patients with missing caller ID or unverified numbers receive a `PENDING_VERIFICATION` status and can complete verification at the reception desk before consultation.
