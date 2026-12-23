# API Documentation — REST Endpoints & Telephony Webhooks

Base URL (through Nginx reverse proxy): `http://localhost:3000`
Direct Backend URL (dev): `http://localhost:8080`

## Authentication
Admin APIs require a JWT Bearer token obtained via `POST /api/auth/login` (or `?token=<jwt>` for browser SSE streams).
Internal endpoints (`/api/internal/**`) require `X-Internal-Service-Key` matching `.env`.

---

## 1. Auth & Health

### `POST /api/auth/login` (Public)
- **Request**: `{"username": "admin", "password": "<demo-password>"}`
- **Response `200`**: `{"token": "<jwt>", "user": {"id": 1, "username": "admin", "fullName": "...", "role": "SUPER_ADMIN"}}`
- **Errors**: `401 Unauthorized` on invalid credentials.

### `GET /api/auth/me` (Authenticated)
Returns current JWT user profile.

### `GET /api/health` (Public)
Returns backend health, telephony adapter status, and AI service readiness.

---

## 2. Dashboard & Analytics

### `GET /api/overview` (Authenticated)
Returns aggregated live KPIs (`TODAY_OVERVIEW`), 30-day token trend, department load, IVR language distribution, live queue, and recent audit activity.

### `GET /api/analytics/templates` (Authenticated)
Returns the 15 strictly allow-listed read-only analytics template names.

### `GET /api/analytics/{template}?days=30` (Authenticated)
Executes a validated analytics template: `TODAY_OVERVIEW`, `DAILY_TOKEN_TREND` (includes `bookings`, `activeBookings`, `cancellations`), `DEPARTMENT_LOAD`, `WEEK_OVER_WEEK_COMPARISON`, `CANCELLATIONS_BY_DEPARTMENT`, `IVR_LANGUAGE_DISTRIBUTION`, `IVR_CALL_STATS`, `PATIENT_CATEGORY_DISTRIBUTION`, `MONTHLY_PERFORMANCE_SUMMARY`, `HOURLY_CALL_ACTIVITY`, `QUEUE_STATUS_BY_DEPARTMENT`, `DOCTOR_WORKLOAD`, `BOOKING_SOURCE_DISTRIBUTION`, `TOKEN_STATUS_SUMMARY`, `DEPARTMENT_CAPACITY_UTILIZATION`. Rejects unknown templates with `400 Bad Request`.

---

## 3. Patient Management

### `GET /api/patients?search=&status=&category=&abhaLinked=&page=0&size=20`
Roles: `SUPER_ADMIN`, `HOSPITAL_ADMIN`, `RECEPTIONIST`, `SECURITY_AUDITOR`. Mobile numbers are automatically masked for non-privileged roles.

### `GET /api/patients/{id}`
Returns full patient profile and historical OPD tokens.

### `POST /api/patients`
Roles: `SUPER_ADMIN`, `HOSPITAL_ADMIN`, `RECEPTIONIST`.
- **Request**: `{"fullName": "Ravi Kumar", "age": 34, "gender": "MALE", "mobileNumber": "+91-90000-00995", "city": "Chennai", "abhaLinked": false}`
- Optional `abhaId` **must** start with `DEMO-ABHA-` in demo mode.
- **Response `201`**: Created patient record; triggers `PATIENT_REGISTERED` SSE event and mock registration SMS.

---

## 4. OPD Token Management

### `GET /api/tokens?search=&deptCode=&status=&bookingDate=&page=0&size=20`
Returns paginated OPD tokens.

### `POST /api/tokens`
- **Request**: `{"patientId": 1, "departmentCode": "CAR", "doctorId": null, "bookingDate": "2026-12-22", "notes": ""}`
- **Response `201`**: Confirmed token (`OPD-YYYYMMDD-CAR-NNN`) with `queuePosition`.
- **Errors**: `409 Conflict` if duplicate active token exists or daily capacity is exhausted.

### `POST /api/tokens/{id}/cancel`
- **Request**: `{"reason": "Patient requested reschedule"}`
- Updates status to `CANCELLED`, logs mock cancellation SMS, emits SSE `TOKEN_CANCELLED`.

### `PATCH /api/tokens/{id}/status`
- **Request**: `{"status": "CHECKED_IN"}` (valid: `BOOKED`, `CHECKED_IN`, `IN_CONSULTATION`, `COMPLETED`, `NO_SHOW`).

---

## 5. Departments & Doctors

- `GET /api/departments` — Live booked count, remaining capacity, doctor counts.
- `PATCH /api/departments/{id}/capacity` — Roles: `SUPER_ADMIN`, `HOSPITAL_ADMIN`.
- `GET /api/doctors?deptCode=` — Roster with OPD session schedules.
- `PATCH /api/doctors/{id}/availability` — Toggle availability flag.

---

## 6. IVR, SMS, RAG, Security & Audit

- `GET /api/ivr/sessions?status=&language=&page=0&size=20`
- `GET /api/ivr/sessions/{id}` — Full bilingual transcript (Roles: `SUPER_ADMIN`, `HOSPITAL_ADMIN`, `SECURITY_AUDITOR`).
- `GET /api/ivr/stats`
- `GET /api/sms?type=&status=&page=0&size=25` (OTP digits masked in monitoring view).
- `GET /api/rag/documents` — KB document catalog annotated with `accessibleToRole`.
- `POST /api/rag/ingest` — Trigger ChromaDB re-index (Role: `SUPER_ADMIN`).
- `GET /api/rag/logs` — Audited RAG queries.
- `GET /api/security/events`, `GET /api/security/summary`
- `POST /api/security/probe` — Runs live 40-case RAG security benchmark against `ai-service`.
- `GET /api/audit?action=&actor=&page=0&size=30`

---

## 7. Operations Assistant

### `POST /api/assistant/chat`
Derives `username` and `role` strictly from verified JWT (never trusting client payload).
- **Request**: `{"message": "Show doctor workload this month", "conversationId": "conv-1"}`
- **Response `200`**: `{"answer": "...", "dataSources": ["Hospital Data"], "citations": [...], "chart": {"type": "bar", "title": "...", "xKey": "label", "series": [...], "data": [...]}, "securityStatus": "OK", "followUps": [...]}`

---

## 8. Patient Helpline / IVR Endpoints (Public)

- `GET /api/simulator/info` — Telephony mode, helpline placeholder (`1800-XXX-XXXX`), live departments, caller line profiles.
- `POST /api/simulator/call/start` — `{"callerMobile": "+91-90000-00001", "language": "en"}` → Links existing caller directly (no OTP), returns greeting + female TTS audio (`gender: "female"`) + live departments & doctors.
- `POST /api/simulator/call/turn` — `{"callSid": "SIM-...", "userText": "...", "dtmfDigit": null}` → Handles general hospital enquiries (`HOSPITAL_INFO`, `DOCTOR_AVAILABILITY`, `CONSULTATION_TIMINGS`, `DEPARTMENT_INFO`, `CHECK_QUEUE`, `POLICY_INFO`) and direct booking/cancellation **without OTP**. When a token is booked, sets `tokenAnnouncedAloud: true` and returns female TTS audio explicitly speaking the token number, department, doctor, room, date, and queue position.
- `POST /api/simulator/call/voice` — Multipart audio (`file`, `callSid`, `language`) → Whisper `large-v3-turbo` ASR → receptionist turn → female TTS audio.
- `POST /api/simulator/call/end` — `{"callSid": "SIM-..."}`
- `GET /api/simulator/call/{callSid}/sms` — Session SMS log (token confirmation & cancellation copies; no OTP messages generated).

### Internal Service Endpoint (Service Key Required)
- `GET /api/internal/doctors` — Live doctor roster, room numbers, fees, availability, and active OPD session schedules consumed by `ai-service`.

---

## 9. Telephony Webhooks (Provider Adapters)

- `GET /api/webhooks/telephony/status`
- `POST /api/webhooks/telephony/twilio/inbound` — Returns valid TwiML `<Response><Gather>` XML.
- `POST /api/webhooks/telephony/twilio/gather` — Processes DTMF/speech digits and returns next TwiML prompt.
- `POST /api/webhooks/telephony/exotel/inbound` — Exotel-compatible inbound adapter response.

---

## 10. Real-Time SSE Stream

- `GET /api/events/stream?token=<jwt>` (`text/event-stream`)
- Events: `CONNECTED`, `TOKEN_BOOKED`, `TOKEN_CANCELLED`, `TOKEN_UPDATED`, `PATIENT_REGISTERED`, `IVR_CALL_UPDATED`, `SMS_SENT`, `SECURITY_EVENT`.
