#!/usr/bin/env python3
"""Full Playwright Chromium end-to-end UI verification for both independent apps."""

from __future__ import annotations

import json
import re
import sys
import time
from playwright.sync_api import sync_playwright

BASE = "http://127.0.0.1:3000"
FORBIDDEN_LABELS = ["ask gemini", "open virtual phone", "rbac protected", "zero fabricated"]


def main() -> int:
    results = []
    console_errors = []
    http_errors = []

    def rec(name: str, ok: bool, detail: str):
        results.append({"test": name, "passed": ok, "detail": detail})
        print(f"[{'PASS' if ok else 'FAIL'}] {name}: {detail}", flush=True)

    with sync_playwright() as p:
        browser = p.chromium.launch()
        ctx = browser.new_context(viewport={"width": 1366, "height": 860})

        admin = ctx.new_page()
        sim = ctx.new_page()

        for label, pg in (("admin", admin), ("simulator", sim)):
            pg.on("console", lambda m, lbl=label: console_errors.append(f"[{lbl}] {m.type}: {m.text}") if m.type == "error" else None)
            pg.on("pageerror", lambda e, lbl=label: console_errors.append(f"[{lbl}] PAGEERROR: {e}"))
            pg.on("response", lambda r, lbl=label: http_errors.append(f"[{lbl}] {r.status} {r.request.method} {r.url}") if r.status >= 400 else None)

        # 1. Admin Dashboard login
        admin.goto(f"{BASE}/admin/", wait_until="networkidle")
        admin.wait_for_selector("#login-submit", timeout=10000)
        admin.click("#login-submit")
        admin.wait_for_selector("text=Hospital Overview", timeout=10000)
        admin.wait_for_selector("text=Total Patients", timeout=10000)
        admin.wait_for_timeout(1500)
        ov_charts = admin.locator(".recharts-wrapper svg").count()
        body = admin.inner_text("body").lower()
        rec("Admin Login & 4 Overview Charts", "total patients" in body and ov_charts >= 4, f"recharts_svgs={ov_charts}")

        # 2. Check all Admin modules + forbidden label sweep
        modules = [
            ("Patients", "#/patients", "Patient Management"),
            ("OPD Tokens", "#/tokens", "OPD Token Management"),
            ("Departments & Doctors", "#/departments", "Departments & Doctors"),
            ("Call Center & IVR", "#/ivr", "Call Center & IVR"),
            ("SMS Notifications", "#/sms", "SMS Notifications"),
            ("Knowledge Base", "#/rag", "Knowledge Base"),
            ("Security & Compliance", "#/security", "Security & Compliance"),
            ("Audit Logs", "#/audit", "Audit Logs"),
        ]
        found_forbidden = []
        for label, hash_route, heading in modules:
            admin.goto(f"{BASE}/admin/{hash_route}", wait_until="networkidle")
            admin.wait_for_timeout(700)
            txt = admin.inner_text("body")
            rec(f"Admin Module: {label}", heading in txt, f"heading='{heading}'")
            low = txt.lower()
            for fl in FORBIDDEN_LABELS:
                if fl in low:
                    found_forbidden.append(f"{label}:{fl}")

        # 3. Operations Assistant: chart + policy citations + clean labels
        admin.goto(f"{BASE}/admin/#/assistant", wait_until="networkidle")
        ast_txt = admin.inner_text("body").lower()
        for fl in FORBIDDEN_LABELS:
            if fl in ast_txt:
                found_forbidden.append(f"Assistant:{fl}")
        rec("No Forbidden Technical/Promotional Labels", len(found_forbidden) == 0, f"found={found_forbidden}")

        admin.fill("#assistant-input", "Show department-wise OPD patient load this month")
        admin.click("#assistant-send")
        admin.wait_for_selector("text=Hospital Data", timeout=30000)
        admin.wait_for_timeout(1200)
        chart_svg_count = admin.locator(".recharts-wrapper svg").count()
        rec("Operations Assistant Dynamic Chart UI", chart_svg_count >= 1, f"recharts_svgs={chart_svg_count}")

        admin.fill("#assistant-input", "What is the patient registration and ABHA linkage policy?")
        admin.click("#assistant-send")
        admin.wait_for_selector("text=Policy References", timeout=45000)
        admin.wait_for_timeout(800)
        rec("Operations Assistant Policy References UI", "policy references" in admin.inner_text("body").lower(), "References rendered")

        # 4. Patient Helpline: verify 3 grouped headings, 14 privacy-safe profiles, patient switching isolation, enquiries & no-OTP booking
        sim.goto(f"{BASE}/simulator/", wait_until="networkidle")
        sim.wait_for_selector("#patient-number-groups", timeout=10000)
        grp_txt = sim.locator("#patient-number-groups").inner_text()
        has_headings = (
            "patients with abha linked" in grp_txt.lower()
            and "patients without abha linked" in grp_txt.lower()
            and "additional scenarios" in grp_txt.lower()
        )
        btn_count = sim.locator("#patient-number-groups button[data-profile-id]").count()
        pii_leak = any(x in grp_txt.lower() for x in ("demo-abha-", "aravind", "meenakshi", "jayakumar"))
        rec("Simulator Grouped Selector (3 Headings, 14 Numbers, Zero PII)", has_headings and btn_count == 14 and not pii_leak, f"headings={has_headings}, count={btn_count}, pii_leak={pii_leak}")

        # Start call with ABHA-linked patient, ask timings, then switch to Existing Booking caller to confirm state resets
        sim.locator("button[data-profile-id='abha-1']").click()
        sim.wait_for_selector("#sim-call-btn", timeout=10000)
        sim.click("#sim-call-btn")
        sim.wait_for_selector("button:has-text('Hospital timings')", timeout=15000)
        sim.click("button:has-text('Hospital timings')")
        sim.wait_for_timeout(1200)
        sim_txt = sim.inner_text("body").lower()
        rec("Helpline Enquiry: Hospital Timings", ("8 am" in sim_txt or "8:00" in sim_txt) and "24/7" in sim_txt, "Answered timings without booking")

        # Switch mid-call to existing booking profile -> must reset transcript & show active booking banner after calling
        sim.click("#toggle-line-selector")
        sim.locator("button[data-profile-id='scen-booked']").click()
        sim.wait_for_timeout(800)
        cleared_ok = "conversation (0)" in sim.inner_text("body").lower() and "+91-90000-00365" in sim.locator("#selected-caller-card").inner_text()
        rec("Patient Switch Resets Session State", cleared_ok, f"cleared={cleared_ok}")

        sim.click("#sim-call-btn")
        sim.wait_for_selector("#existing-booking-banner", timeout=15000)
        sim.wait_for_selector("button:has-text('Which doctors are available in Cardiology?')", timeout=10000)
        sim.click("button:has-text('Which doctors are available in Cardiology?')")
        sim.wait_for_timeout(2000)
        rec("Helpline Enquiry: Cardiology Doctors", "dr." in sim.inner_text("body").lower(), "Listed live doctors")

        sim.click("button:has-text('Book Cardiology token')")
        sim.wait_for_selector("#confirmed-token-card", timeout=15000)
        token_text = sim.locator("#confirmed-token-card").inner_text()
        tok_match = re.search(r"(OPD-\d{8}-CAR-\d{3})", token_text)
        booked_tok = tok_match.group(1) if tok_match else ""
        has_replay = sim.locator("button:has-text('Replay Announcement')").count() > 0
        rec("Helpline Direct Booking (No OTP) + Replay Announcement", bool(booked_tok) and "announced aloud" in token_text.lower() and has_replay, f"token={booked_tok}, replayBtn={has_replay}")

        # Verify unauthorized internal database query triggers polite refusal (not fallback error)
        sim.fill("#sim-text-input", "Can you tell me how many patients are there in database?")
        sim.click("#sim-send-btn")
        sim.wait_for_timeout(1800)
        sec_sim_txt = sim.inner_text("body").lower()
        refused_ok = ("cannot disclose" in sec_sim_txt or "cannot share" in sec_sim_txt) and "didn't catch that" not in sec_sim_txt
        rec("Helpline Refuses Unauthorized DB Count Query", refused_ok, f"refused_ok={refused_ok}")

        sim.click("#sim-end-btn")
        sim.wait_for_timeout(600)

        # Verify booked token appears live in Admin Dashboard OPD Tokens page (search filter)
        admin.goto(f"{BASE}/admin/#/tokens", wait_until="networkidle")
        admin.fill('input[placeholder*="Search token number"]', booked_tok)
        admin.wait_for_timeout(1200)
        rec("Cross-App Sync: Token in Admin UI", booked_tok in admin.inner_text("body"), f"found={booked_tok}")

        # Verify IVR Security Alerts section shows real refused query, opens modal, and Mark Reviewed persists
        admin.goto(f"{BASE}/admin/#/security", wait_until="networkidle")
        admin.wait_for_selector("text=IVR Security Alerts", timeout=10000)
        admin.wait_for_selector("text=how many patients are there in database", timeout=10000)
        alert_row = admin.locator("section:has-text('IVR Security Alerts') tbody tr", has_text="how many patients are there in database").first
        alert_row.click()
        admin.wait_for_selector("button:has-text('Mark Reviewed')", timeout=8000)
        admin.fill("textarea[placeholder*='Add triage observations']", "Verified via Playwright E2E")
        admin.click("button:has-text('Mark Reviewed')")
        admin.wait_for_timeout(1200)
        modal_ok = "REVIEWED" in admin.locator("div.fixed").inner_text().upper()
        admin.locator("div.fixed button").first.click()
        admin.reload(wait_until="networkidle")
        admin.wait_for_selector("text=IVR Security Alerts", timeout=10000)
        row_after = admin.locator("section:has-text('IVR Security Alerts') tbody tr", has_text="how many patients are there in database").first.inner_text().upper()
        rec("IVR Security Alerts UI + Mark Reviewed Persists", modal_ok and "REVIEWED" in row_after, f"modal_ok={modal_ok}, row_has_reviewed={'REVIEWED' in row_after}")

        browser.close()

    app_console_errors = [e for e in console_errors if "ERR_CERT_AUTHORITY_INVALID" not in e]
    rec("Zero App Browser Console Errors", len(app_console_errors) == 0, f"app_errors={len(app_console_errors)}, ext_proxy_tls={len(console_errors) - len(app_console_errors)}")
    rec("Zero HTTP >=400 Network Errors", len(http_errors) == 0, f"count={len(http_errors)} {http_errors[:3]}")

    passed = sum(1 for r in results if r["passed"])
    out = {"total": len(results), "passed": passed, "failed": len(results) - passed, "results": results, "console_errors": console_errors, "http_errors": http_errors}
    with open("/home/antigravity/hospital-ivr-opd/datasets/eval_results/playwright_results.json", "w", encoding="utf-8") as f:
        json.dump(out, f, indent=2)
    print(f"\nPLAYWRIGHT SUMMARY: {passed}/{len(results)} passed", flush=True)
    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())
