# User Manual — Aarogya Multi-Specialty Hospital Operations & Helpline Portal

## 1. Accessing Both Independent Web Applications
- **Operations Dashboard (Staff Portal)**: `http://localhost:3000/admin/`
- **Patient Helpline Desk**: `http://localhost:3000/simulator/`

Both applications run against the same backend and database and can be kept open simultaneously in separate browser tabs. Appointments, cancellations, new patients, calls, SMS confirmations, and compliance alerts sync in real time.

## 2. Staff Access Profiles
| Role | Username | Password | Capabilities |
|---|---|---|---|
| Super Admin | `admin` | `Admin@123` | Full hospital operations, restricted policy docs, index refresh, compliance checks |
| Hospital Admin | `ops_admin` | `OpsAdmin@123` | Overview, OPD, analytics, internal policy docs, security view |
| Receptionist | `reception` | `Reception@123` | Patients (masked contact details), OPD tokens, public policy docs |
| Compliance Officer | `auditor` | `Auditor@123` | Knowledge base audit, security compliance checks, audit logs |

## 3. Using the Operations Dashboard
1. **Hospital Overview**: Review 6 live KPI cards (Total Patients, Today's OPD Tokens, Active Queue, Helpline Calls, Cancelled Today, Compliance Alerts), 4 live charts (30-Day OPD Token Trend with active bookings vs cancellations, Department-Wise Patient Load, Today's Queue Breakdown by Department, Helpline Languages Donut), Today's Active OPD Queue table, and Recent Hospital Activity.
2. **Operations Assistant**: Ask natural-language questions about live hospital operations or policy documents:
   - *"Summarize today's hospital activity"*
   - *"Show department-wise OPD patient load this month"*
   - *"Show doctor workload this month"*
   - *"Generate a line chart of daily token bookings"*
   - *"Compare cancellations across departments"*
   - *"Show today's department capacity utilization"*
   - *"What is the OPD token cancellation policy?"*
   - Follow up naturally (e.g., *"show it as a pie chart"*). Responses include accurate charts, concise operational insights, and **Policy References**.
3. **Patients**: Search by name, patient ID, mobile, or ABHA ID; inspect token history drawer; register new patients (ABHA linkage is optional).
4. **OPD Tokens**: Issue new tokens, transition status (`BOOKED` → `CHECKED_IN` → `IN_CONSULTATION` → `COMPLETED`), or cancel with reason (triggers cancellation SMS).
5. **Departments & Doctors**: Inspect daily capacity utilization, update department limits (admin), filter doctors, view consultation schedules, and toggle doctor availability.
6. **Call Center & IVR**: Monitor active/completed/failed helpline calls and view authorized bilingual transcripts.
7. **SMS Notifications**: Inspect token confirmation, cancellation, and registration delivery logs.
8. **Knowledge Base**: Browse policy documents by access level (`Public`, `Internal`, `Restricted`), refresh search index (`admin`), and review query audit history.
9. **Security & Compliance**:
   - Monitor the **IVR Security Alerts** section backed by real MySQL events: KPI summary strip (Total Unauthorized, Flagged Callers, High & Critical, Pending Review), **Alerts by Severity** bar chart, **14-Day Security Event Timeline**, and **Recent Suspicious Callers** table (click any caller to filter alerts).
   - Filter alerts by caller/session/query search, severity (`LOW`/`MEDIUM`/`HIGH`/`CRITICAL`), category (`UNAUTHORIZED_DB_INFO`, `UNAUTHORIZED_PATIENT_PII`, `UNAUTHORIZED_ABHA_ACCESS`, `UNAUTHORIZED_INTERNAL_CREDS`, `SUSPICIOUS_SECURITY_ATTACK`, `RESTRICTED_ACCESS_ATTEMPT`), review status (`OPEN`/`REVIEWED`/`RESOLVED`), and date.
   - Click any alert row to open the **Alert Inspection Modal**, review the sanitized query, risk score, repeat-attempt count, and detection reason, enter triage notes, and click **Mark Reviewed**, **Mark Resolved**, or **Reopen** (persisted with reviewer identity and audit log entry).
   - Click **Run Security Compliance Check** to run all 40 live RAG protection checks.
10. **Audit Logs**: Filterable log of administrative, booking, authentication, alert triage, and analytics actions.

## 4. Using the Patient Helpline Desk (Ananya — Receptionist)
1. Expand **Caller Line** and select one of the **14 synthetic test numbers**, organized into 3 privacy-safe groups (no names or ABHA IDs are shown in the selector):
   - **Patients with ABHA Linked (5)**: `+91-90000-00001` (EN), `+91-90000-00002` (EN-TA), `+91-90000-00003` (TA), `+91-90000-00006` (EN · Senior), `+91-90000-00007` (EN · General OPD).
   - **Patients without ABHA Linked (5)**: `+91-90000-00181` (TA), `+91-90000-00182` (EN-TA), `+91-90000-00183` (EN), `+91-90000-00187` (EN · General OPD), `+91-90000-00188` (TA).
   - **Additional Scenarios (4)**:
     - `+91-90000-00988` — First-Time Patient (new registration without ABHA)
     - `+91-90000-00189` — Returning Patient (No ABHA · quick booking)
     - `+91-90000-00365` — Patient with Existing Booking Today (try *"Check my booking"*)
     - `+91-90000-00991` — Hospital Enquiries Only (no booking created)
   Switching to another number automatically ends any active call, clears conversation history and session state, and loads the selected patient scenario cleanly.
2. Press the green **CALL** button. **Ananya** answers in a natural female voice at a slightly brisk **+8%** speaking pace (`en-IN-NeerjaNeural` / `ta-IN-PallaviNeural` with `gTTS` `1.08×` and offline female `espeak-ng` fallbacks) and welcomes both general enquiries and OPD token booking — **no OTP step is required**.
3. Speak (using the **SPEAK** microphone button powered by Whisper Large-v3-Turbo), type naturally, or tap a quick prompt chip to ask about:
   - **Hospital timings** (*"Hospital timings"*)
   - **Department details** (*"Which departments do you have?"*)
   - **Doctor availability & consultation timings** (*"Which doctors are available in Cardiology?"*)
   - **Queue wait status** (*"Check Orthopedics queue"*)
   - **Existing booking today** (*"Check my booking"* / *"What is my token today?"*)
   - **Hospital policies** (documents to bring, registration requirements, cancellation policy, wheelchair/parking)
   - **OPD token booking** (*"Book Cardiology token"*) — new callers simply provide name, age, and gender in natural language to register and receive a token in the same call.
4. **Spoken Token Confirmation**: When a token is booked, Ananya **announces the OPD token number aloud** along with the department, consulting doctor, room number, appointment date, and queue position. Use **Replay Announcement** on the green confirmation card anytime to replay the voice confirmation. An SMS copy is also logged under **SMS Messages**.
