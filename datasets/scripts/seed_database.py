#!/usr/bin/env python3
"""
Idempotent MySQL Seeder for the Hospital IVR & OPD Token Booking System.
Reads validated synthetic datasets from /datasets (or relative path) and loads
them into MySQL using natural unique keys (safe to run repeatedly without
creating duplicate rows).

Supports `--reset` (strictly guarded by ALLOW_DEMO_RESET=true).
Note: Default admin/staff users are bootstrapped by Spring Boot DataBootstrap
using Spring Security's BCryptPasswordEncoder to guarantee 100% compatibility.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import time
from pathlib import Path

import pymysql

DATASETS_DIR = Path(os.getenv("DATASETS_DIR", str(Path(__file__).resolve().parent.parent)))


def connect_mysql(max_retries: int = 30):
    host = os.getenv("MYSQL_HOST", "mysql")
    port = int(os.getenv("MYSQL_PORT", "3306"))
    user = os.getenv("MYSQL_USER", "hospital_app")
    password = os.getenv("MYSQL_PASSWORD", "dev_app_change_me_2026")
    db = os.getenv("MYSQL_DATABASE", "hospital_ivr")

    last_err = None
    for attempt in range(1, max_retries + 1):
        try:
            conn = pymysql.connect(
                host=host,
                port=port,
                user=user,
                password=password,
                database=db,
                charset="utf8mb4",
                autocommit=False,
                cursorclass=pymysql.cursors.DictCursor,
            )
            return conn
        except Exception as exc:
            last_err = exc
            print(f"[seeder] Waiting for MySQL ({attempt}/{max_retries}): {exc}", flush=True)
            time.sleep(2)
    raise RuntimeError(f"Could not connect to MySQL: {last_err}")


def load_json(rel: str):
    return json.loads((DATASETS_DIR / rel).read_text(encoding="utf-8"))


def reset_demo_data(cur) -> None:
    if os.getenv("ALLOW_DEMO_RESET", "false").lower() != "true":
        print("[seeder] Refusing --reset because ALLOW_DEMO_RESET != true", file=sys.stderr)
        sys.exit(2)
    print("[seeder] Truncating demo tables (preserving users table)...", flush=True)
    cur.execute("SET FOREIGN_KEY_CHECKS = 0")
    for tbl in [
        "ivr_transcript_turns",
        "sms_logs",
        "opd_tokens",
        "ivr_call_sessions",
        "opd_sessions",
        "doctors",
        "departments",
        "patients",
    ]:
        cur.execute(f"TRUNCATE TABLE {tbl}")
    cur.execute("SET FOREIGN_KEY_CHECKS = 1")


def seed(reset: bool = False) -> None:
    conn = connect_mysql()
    try:
        with conn.cursor() as cur:
            if reset:
                reset_demo_data(cur)

            # 1. Departments
            departments = load_json("hospital/departments.json")
            for d in departments:
                cur.execute(
                    """
                    INSERT IGNORE INTO departments (code, name, tamil_name, location, daily_capacity, description, active)
                    VALUES (%s, %s, %s, %s, %s, %s, %s)
                    """,
                    (d["code"], d["name"], d["tamil_name"], d["location"], d["daily_capacity"], d["description"], d["active"]),
                )
            cur.execute("SELECT id, code FROM departments")
            dept_id_map = {r["code"]: r["id"] for r in cur.fetchall()}

            # 2. Doctors
            doctors = load_json("hospital/doctors.json")
            for doc in doctors:
                cur.execute(
                    """
                    INSERT IGNORE INTO doctors (employee_code, department_id, full_name, qualification, specialization, room_number, consultation_fee, available)
                    VALUES (%s, %s, %s, %s, %s, %s, %s, %s)
                    """,
                    (
                        doc["employee_code"],
                        dept_id_map[doc["department_code"]],
                        doc["full_name"],
                        doc["qualification"],
                        doc["specialization"],
                        doc["room_number"],
                        doc["consultation_fee"],
                        doc["available"],
                    ),
                )
            cur.execute("SELECT id, employee_code FROM doctors")
            doc_id_map = {r["employee_code"]: r["id"] for r in cur.fetchall()}

            # 3. OPD Sessions
            sessions = load_json("hospital/opd_sessions.json")
            for s in sessions:
                cur.execute(
                    """
                    INSERT IGNORE INTO opd_sessions (session_code, department_id, doctor_id, session_label, day_pattern, start_time, end_time, max_tokens, active)
                    VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s)
                    """,
                    (
                        s["session_code"],
                        dept_id_map[s["department_code"]],
                        doc_id_map[s["doctor_employee_code"]],
                        s["session_label"],
                        s["day_pattern"],
                        s["start_time"],
                        s["end_time"],
                        s["max_tokens"],
                        s["active"],
                    ),
                )
            cur.execute("SELECT id, session_code FROM opd_sessions")
            sess_id_map = {r["session_code"]: r["id"] for r in cur.fetchall()}

            from datetime import date, datetime, timedelta

            anchor = date(2026, 12, 22)
            day_shift = (date.today() - anchor).days
            anchor_compact = anchor.strftime("%Y%m%d")

            def shift_date_str(s: str | None) -> str | None:
                if not s:
                    return None
                if day_shift == 0:
                    return s
                try:
                    d = date.fromisoformat(s[:10]) + timedelta(days=day_shift)
                    return d.isoformat()
                except Exception:
                    return s

            def shift_dt_str(s: str | None) -> str | None:
                if not s:
                    return None
                if day_shift == 0:
                    return s
                try:
                    sep = "T" if "T" in s else " "
                    dt = datetime.fromisoformat(s.replace("Z", "")) + timedelta(days=day_shift)
                    return dt.strftime(f"%Y-%m-%d{sep}%H:%M:%S")
                except Exception:
                    return s

            def shift_token_num(tok: str | None) -> str | None:
                if not tok or day_shift == 0:
                    return tok
                import re as _re
                m = _re.match(r"^(OPD-)(\d{8})(-[A-Z]{3}-\d{3})$", tok)
                if not m:
                    return tok
                try:
                    d = datetime.strptime(m.group(2), "%Y%m%d").date() + timedelta(days=day_shift)
                    return f"{m.group(1)}{d.strftime('%Y%m%d')}{m.group(3)}"
                except Exception:
                    return tok

            # 4. Patients
            patients = load_json("patients/patients.json")
            for p in patients:
                cur.execute(
                    """
                    INSERT IGNORE INTO patients (
                        patient_code, full_name, age, gender, mobile_number, previous_mobile,
                        mobile_verified, registration_status, abha_linked, abha_id,
                        patient_category, preferred_language, city, blood_group, address,
                        edge_case_tag, registered_at
                    ) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)
                    """,
                    (
                        p["patient_code"],
                        p["full_name"],
                        p["age"],
                        p["gender"],
                        p["mobile_number"] or None,
                        p["previous_mobile"] or None,
                        p["mobile_verified"],
                        p["registration_status"],
                        p["abha_linked"],
                        p["abha_id"] or None,
                        p["patient_category"],
                        p["preferred_language"],
                        p["city"] or None,
                        p["blood_group"] or None,
                        p["address"] or None,
                        p["edge_case_tag"],
                        shift_dt_str(p["registered_at"]),
                    ),
                )
            cur.execute("SELECT id, patient_code FROM patients")
            pat_id_map = {r["patient_code"]: r["id"] for r in cur.fetchall()}

            # 5. Historical OPD Tokens
            tokens = load_json("tokens/opd_tokens.json")
            for t in tokens:
                cur.execute(
                    """
                    INSERT IGNORE INTO opd_tokens (
                        token_number, patient_id, department_id, doctor_id, session_id,
                        booking_date, queue_position, status, booking_source,
                        cancellation_reason, notes, booked_at
                    ) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)
                    """,
                    (
                        shift_token_num(t["token_number"]),
                        pat_id_map[t["patient_code"]],
                        dept_id_map[t["department_code"]],
                        doc_id_map[t["doctor_employee_code"]],
                        sess_id_map[t["session_code"]],
                        shift_date_str(t["booking_date"]),
                        t["queue_position"],
                        t["status"],
                        t["booking_source"],
                        t["cancellation_reason"] or None,
                        t["notes"] or None,
                        shift_dt_str(t["booked_at"]),
                    ),
                )

            # 6. Historical IVR Sessions & Transcript Turns
            ivr_sessions = load_json("hospital/ivr_history.json")
            for c in ivr_sessions:
                cur.execute("SELECT id FROM ivr_call_sessions WHERE call_sid = %s", (c["call_sid"],))
                if cur.fetchone():
                    continue
                pid = pat_id_map.get(c["patient_code"]) if c.get("patient_code") else None
                started_shifted = shift_dt_str(c["started_at"])
                ended_shifted = shift_dt_str(c["ended_at"])
                tok_shifted = shift_token_num(c["booked_token_number"])
                cur.execute(
                    """
                    INSERT INTO ivr_call_sessions (
                        call_sid, patient_id, caller_mobile, selected_language,
                        current_stage, call_status, verified, duration_seconds,
                        booked_token_number, error_detail, started_at, ended_at
                    ) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)
                    """,
                    (
                        c["call_sid"],
                        pid,
                        c["caller_mobile"] or None,
                        c["selected_language"],
                        c["current_stage"],
                        c["call_status"],
                        c["verified"],
                        c["duration_seconds"],
                        tok_shifted or None,
                        c["error_detail"] or None,
                        started_shifted,
                        ended_shifted or None,
                    ),
                )
                session_pk = cur.lastrowid
                for idx, turn in enumerate(c.get("turns", []), start=1):
                    cur.execute(
                        """
                        INSERT INTO ivr_transcript_turns (session_id, turn_index, speaker, language, stage, intent, message_text, created_at)
                        VALUES (%s,%s,%s,%s,%s,%s,%s,%s)
                        """,
                        (session_pk, idx, turn["speaker"], turn["language"], turn["stage"], turn.get("intent"), turn["text"], started_shifted),
                    )

            # 7. Historical SMS logs (idempotent via checking existing count)
            cur.execute("SELECT COUNT(*) AS cnt FROM sms_logs")
            if cur.fetchone()["cnt"] == 0 or reset:
                sms_logs = load_json("hospital/sms_history.json")
                for s in sms_logs:
                    cur.execute(
                        """
                        INSERT INTO sms_logs (recipient_mobile, message_type, status, provider, token_number, call_sid, message_body, sent_at)
                        VALUES (%s,%s,%s,%s,%s,%s,%s,%s)
                        """,
                        (
                            s["recipient_mobile"],
                            s["message_type"],
                            s["status"],
                            s["provider"],
                            shift_token_num(s["token_number"]) or None,
                            s["call_sid"] or None,
                            s["message_body"],
                            shift_dt_str(s["sent_at"]),
                        ),
                    )

            conn.commit()
            counts = {}
            for tbl in ["departments", "doctors", "opd_sessions", "patients", "opd_tokens", "ivr_call_sessions", "ivr_transcript_turns", "sms_logs"]:
                cur.execute(f"SELECT COUNT(*) AS cnt FROM {tbl}")
                counts[tbl] = cur.fetchone()["cnt"]
            print("[seeder] Idempotent seeding complete:", json.dumps(counts), flush=True)
    finally:
        conn.close()


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--reset", action="store_true", help="Truncate demo tables before seeding (requires ALLOW_DEMO_RESET=true)")
    args = parser.parse_args()
    seed(reset=args.reset)
