#!/usr/bin/env python3
"""Full Playwright Chromium end-to-end UI verification for both independent apps."""

from __future__ import annotations

import json
import re
import sys
import time
from playwright.sync_api import sync_playwright

BASE = "http://127.0.0.1:3000"


def main() -> int:
    results = []
    console_errors = []
    http_errors = []

    def rec(name: str, ok: bool, detail: str):
        results.append({"test": name, "passed": ok, "detail": detail})
        print(f"[{'PASS' if ok else 'FAIL'}] {name}: {detail}")

    with sync_playwright() as p:
        browser = p.chromium.launch()
        ctx = browser.new_context(viewport={"width": 1366, "height": 860})

        admin = ctx.new_page()
        sim = ctx.new_page()

        for label, pg in (("admin", admin), ("simulator", sim)):
            pg.on("console", lambda m, lbl=label: console_errors.append(f"[{lbl}] {m.type}: {m.text}") if m.type == "error" else None)
            pg.on("pageerror", lambda e, lbl=label: console_errors.append(f"[{lbl}] PAGEERROR: {e}"))
            pg.on("response", lambda r, lbl=label: http_errors.append(f"[{lbl}] {r.status} {r.request.method} {r.url}") if r.status >= 400 else None)

        # 1. Admin Dashboard login via relative subpath API
        admin.goto(f"{BASE}/admin/", wait_until="networkidle")
        admin.wait_for_selector("#login-submit", timeout=10000)
        admin.click("#login-submit")
        admin.wait_for_selector("text=Hospital Overview", timeout=10000)
        admin.wait_for_selector("text=Total Patients", timeout=10000)
        admin.wait_for_timeout(1500)
        body = admin.inner_text("body").lower()
        rec("Admin Login & Overview KPIs", "total patients" in body and "today's opd tokens" in body, "Rendered live KPIs + charts")

        # 2. Check all Admin sidebar modules load cleanly
        modules = [
            ("Patients", "#/patients", "Patient Management"),
            ("OPD Tokens", "#/tokens", "OPD Token Management"),
            ("Departments & Doctors", "#/departments", "Departments & Doctors"),
            ("IVR Call Monitoring", "#/ivr", "IVR Call Monitoring"),
            ("SMS Monitoring", "#/sms", "SMS Monitoring"),
            ("RAG Monitoring", "#/rag", "RAG Monitoring"),
            ("Security Monitoring", "#/security", "Security Monitoring"),
            ("Audit Logs", "#/audit", "Audit Logs"),
        ]
        for label, hash_route, heading in modules:
            admin.goto(f"{BASE}/admin/{hash_route}", wait_until="networkidle")
            admin.wait_for_timeout(800)
            ok = heading in admin.inner_text("body")
            rec(f"Admin Module: {label}", ok, f"heading='{heading}'")

        # 3. Register a new synthetic patient via modal UI
        admin.goto(f"{BASE}/admin/#/patients", wait_until="networkidle")
        unique_name = f"Playwright Verify {int(time.time()) % 10000}"
        admin.click("text=Register Patient")
        admin.fill('input[placeholder="Full Name"]', unique_name)
        admin.fill('input[placeholder*="Mobile"]', "+91-90000-00977")
        admin.click("text=Save Patient")
        admin.wait_for_timeout(1200)
        pat_ok = unique_name in admin.inner_text("body")
        rec("UI Patient Registration Modal", pat_ok, f"name={unique_name}")

        # 4. AI Admin Assistant: analytics chart + policy citations
        admin.goto(f"{BASE}/admin/#/assistant", wait_until="networkidle")
        admin.fill("#assistant-input", "Show department-wise patient registrations this month")
        admin.click("#assistant-send")
        admin.wait_for_selector("text=Live Hospital Analytics", timeout=90000)
        admin.wait_for_timeout(1500)
        chart_svg_count = admin.locator(".recharts-wrapper svg").count()
        rec("AI Assistant Dynamic Chart UI", chart_svg_count >= 1, f"recharts_svgs={chart_svg_count}")

        admin.fill("#assistant-input", "What is the patient registration and ABHA linkage policy?")
        admin.click("#assistant-send")
        admin.wait_for_selector("text=Source Citations", timeout=90000)
        admin.wait_for_timeout(800)
        rec("AI Assistant RAG Citations UI", "source citations" in admin.inner_text("body").lower(), "Citations rendered")

        # 5. Virtual Phone Simulator — full live call using quick-action chips & SMS Inbox
        sim.goto(f"{BASE}/simulator/", wait_until="networkidle")
        sim.wait_for_selector("#sim-call-btn", timeout=10000)
        sim.click("#sim-call-btn")
        sim.wait_for_selector("text=1 · English", timeout=15000)
        sim.click("text=1 · English")
        sim.wait_for_selector("button:has-text('Verify Mock OTP:')", timeout=15000)
        otp_btn_text = sim.locator("button:has-text('Verify Mock OTP:')").inner_text()
        m = re.search(r"(\d{6})", otp_btn_text)
        rec("Simulator Call + Mock OTP Chip", bool(m), otp_btn_text)

        sim.click("button:has-text('Verify Mock OTP:')")
        sim.wait_for_selector("button:has-text('Cardiology')", timeout=15000)
        sim.click("button:has-text('Cardiology')")
        sim.wait_for_selector("#confirmed-token-card", timeout=15000)
        token_text = sim.locator("#confirmed-token-card").inner_text()
        tok_match = re.search(r"(OPD-\d{8}-CAR-\d{3})", token_text)
        booked_tok = tok_match.group(1) if tok_match else ""
        rec("Simulator Live OPD Token Booking", bool(booked_tok), f"token={booked_tok}")

        sim.click("#sim-end-btn")
        sim.wait_for_timeout(600)

        # Verify booked token appears live in Admin Dashboard OPD Tokens page
        admin.goto(f"{BASE}/admin/#/tokens", wait_until="networkidle")
        admin.wait_for_timeout(1200)
        rec("Cross-App Sync: Token in Admin UI", booked_tok in admin.inner_text("body"), f"found={booked_tok}")

        # 6. Check Downloads link served via /admin/downloads/ and /downloads/
        dl_status = admin.evaluate("fetch('downloads/Aarogya_Hospital_IVR_OPD_Complete_Project.zip', {method: 'HEAD'}).then(r => r.status)")
        rec("Admin Download ZIP Link (HTTP 200)", dl_status == 200, f"HTTP {dl_status}")

        browser.close()

    rec("Zero Browser Console Errors", len(console_errors) == 0, f"count={len(console_errors)} {console_errors[:3]}")
    rec("Zero HTTP >=400 Network Errors", len(http_errors) == 0, f"count={len(http_errors)} {http_errors[:3]}")

    passed = sum(1 for r in results if r["passed"])
    out = {"total": len(results), "passed": passed, "failed": len(results) - passed, "results": results, "console_errors": console_errors, "http_errors": http_errors}
    with open("/home/antigravity/hospital-ivr-opd/datasets/eval_results/playwright_results.json", "w", encoding="utf-8") as f:
        json.dump(out, f, indent=2)
    print(f"\nPLAYWRIGHT SUMMARY: {passed}/{len(results)} passed")
    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())
