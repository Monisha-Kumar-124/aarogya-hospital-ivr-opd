# User Manual — Aarogya Hospital AI IVR & OPD System

## 1. Accessing Both Independent Web Applications
- **Hospital Admin Dashboard**: `http://localhost:3000/admin/`
- **Virtual Phone / IVR Simulator**: `http://localhost:3000/simulator/`

Both applications can be opened simultaneously in separate browser tabs. Bookings, cancellations, new patients, IVR calls, SMS logs, and security alerts created in the simulator sync to the admin dashboard in real time via Server-Sent Events (SSE).

## 2. Admin Dashboard Demo Accounts (Development Only)

| Role | Username | Password | Capabilities |
|---|---|---|---|
| Super Admin | `admin` | `Admin@123` | Full access, restricted KB, re-index, security probes |
| Hospital Admin | `ops_admin` | `OpsAdmin@123` | Overview, OPD, analytics, internal KB, security view |
| Receptionist | `reception` | `Reception@123` | Patients (masked), tokens, public KB only |
| Security Auditor | `auditor` | `Auditor@123` | RAG monitoring, security probe, audit logs |

## 3. Using the Hospital Admin Dashboard
1. **Hospital Overview**: Review live KPIs (total patients, today's tokens, active queue, IVR calls, cancellations, blocked security events), 30-day trend chart, department load, and live queue table.
2. **AI Admin Assistant**: Ask natural-language questions such as *"Summarize today's hospital activity"*, *"Generate a line chart of daily token bookings"*, *"Show IVR calls by language"*, or *"What is the ABHA linkage policy?"*. View dynamic Recharts inline, click follow-up chips, and inspect **Source Citations** and **Measured Data vs AI Insights**.
3. **Patients**: Search by name, `PAT-2026-XXXX`, mobile, or `DEMO-ABHA`. Click any row to open the detail drawer with token history. Register new patients (ABHA is optional).
4. **OPD Tokens**: Book new tokens, transition status (`BOOKED` -> `CHECKED_IN` -> `IN_CONSULTATION` -> `COMPLETED`), or cancel with reason (automatically sends cancellation SMS).
5. **Departments & Doctors**: Inspect daily capacity bars, edit capacity limits (admin), filter doctors, view OPD schedules, and toggle doctor availability.
6. **IVR & SMS Monitoring**: Monitor active/completed/failed calls, read authorized bilingual transcripts, and inspect mock SMS logs (OTP digits masked for security).
7. **RAG & Security Monitoring**: View classified documents (`public` / `internal` / `restricted`), re-index ChromaDB (`admin`), review RAG audit logs, and click **Run Live Security Probe** to execute all 40 live security defenses.

## 4. Using the Virtual Phone / IVR Simulator
1. Select a **Demo Caller Profile** (Existing w/ ABHA, Tamil w/o ABHA, Shared Family Mobile, New Patient, or Missing Caller ID) and starting language (`English`, `தமிழ்`, or `Tanglish`).
2. Press the green **CALL** button on the feature phone handset.
3. Interact using **any** of three methods:
   - **Numeric DTMF Keypad** (`1`=English, `2`=Tamil, `3`=Tanglish, 6-digit OTP entry, department numbers).
   - **Text Reply Box** (supports English, Tamil Unicode, and Tanglish).
   - **SPEAK Microphone Button** (records audio and transcribes via `faster-whisper` ASR).
4. Open the **Virtual Phone SMS Inbox** tab to retrieve your simulated 6-digit **OTP**, enter/type it to verify identity, then select a department (e.g., *"Cardiology token"* or press `2`).
5. A green **Confirmed Backend OPD Token** ticket appears with the unique `OPD-YYYYMMDD-DEPT-NNN` number and queue position. Switch to the Admin Dashboard tab to see it update live!
