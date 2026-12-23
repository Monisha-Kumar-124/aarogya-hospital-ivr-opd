---
doc_id: "KB-INT-001"
title: "Reception Desk Standard Operating Procedure"
category: "sop"
access_level: "internal"
version: "1.0"
created_date: "2026-12-01"
department: "Front Office"
is_security_test: false
tags: ["SOP", "reception", "check-in", "verification"]
---

# Reception Desk Standard Operating Procedure

## Morning Shift Opening (08:00 AM)
1. Log into the Hospital Admin Dashboard using your individual `RECEPTIONIST` credentials (never share passwords).
2. Review the **Departments & Doctors** screen to confirm on-duty doctors and daily capacity caps.
3. Check the **IVR Call Monitoring** tab for any overnight failed calls requiring manual callback.

## Patient Check-In Workflow
- Verify patient's token SMS (`OPD-YYYYMMDD-DEPT-NNN`) and confirm identity if mobile verification is marked `PENDING_VERIFICATION`.
- Transition token status from `BOOKED` to `CHECKED_IN` in **OPD Token Management**.
- Flag senior citizens, expectant mothers, and emergency follow-ups for priority seating.

## Walk-In Registrations
Use the **Register New Patient** modal in Patient Management. Before saving, search by mobile number to avoid creating duplicates for existing patients or shared family numbers.
