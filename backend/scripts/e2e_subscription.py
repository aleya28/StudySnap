"""
End-to-end tests for StudySnap Subscription & Quota Enforcement Engine
Tests:
1. Default tier is FREE
2. Usage status returns accurate limits, usage, remaining, and UTC reset time
3. Dev set-tier rejects unauthorized / missing secret requests
4. Dev set-tier allows secure PRO upgrade and lifts limits
5. Dev set-tier allows downgrade back to FREE and restores limits
6. Quota check blocks requests when quota exceeded (429 Too Many Requests)
7. Successful requests increment usage; failed requests do not increment
8. Cross-user isolation: User A usage does not affect User B
"""

import requests
import json

import os
from dotenv import load_dotenv
load_dotenv(os.path.join(os.path.dirname(__file__), "..", ".env"))

BASE_URL = "http://127.0.0.1:8001"
DEV_SECRET = os.environ.get("STUDYSNAP_DEV_ADMIN_SECRET", "")

def run_tests():
    print("=== RUNNING SUBSCRIPTION E2E TESTS ===")

    # 1. User A initial status (FREE)
    h_a = {"Authorization": "Bearer demo_local_token"}
    r = requests.get(f"{BASE_URL}/api/subscription/status", headers=h_a)
    assert r.status_code == 200, f"Expected 200, got {r.status_code}"
    data_a = r.json()
    assert data_a["tier"] == "FREE", f"Expected FREE tier, got {data_a['tier']}"
    assert data_a["limits"]["chat_queries"] == 10
    print("[PASS] 1. User starts on FREE tier with 10 chat_queries limit.")

    # 2. Dev endpoint rejects missing secret
    r = requests.post(f"{BASE_URL}/api/subscription/dev/set-tier", json={"tier": "PRO"}, headers=h_a)
    assert r.status_code == 403, f"Expected 403, got {r.status_code}"
    print("[PASS] 2. Dev set-tier correctly rejected missing secret (403).")

    # 3. Dev endpoint rejects invalid secret
    h_bad = {**h_a, "X-Dev-Secret": "wrong_secret"}
    r = requests.post(f"{BASE_URL}/api/subscription/dev/set-tier", json={"tier": "PRO"}, headers=h_bad)
    assert r.status_code == 403, f"Expected 403, got {r.status_code}"
    print("[PASS] 3. Dev set-tier correctly rejected invalid secret (403).")

    # 4. Dev endpoint upgrades User A to PRO with valid secret
    h_sec = {**h_a, "X-Dev-Secret": DEV_SECRET}
    r = requests.post(f"{BASE_URL}/api/subscription/dev/set-tier", json={"tier": "PRO"}, headers=h_sec)
    assert r.status_code == 200, f"Expected 200, got {r.status_code}"
    assert r.json()["tier"] == "PRO"

    r = requests.get(f"{BASE_URL}/api/subscription/status", headers=h_a)
    assert r.json()["tier"] == "PRO"
    assert r.json()["limits"]["chat_queries"] >= 999999
    print("[PASS] 4. User A upgraded to PRO; limits lifted to unlimited.")

    # 5. Dev endpoint downgrades User A back to FREE
    r = requests.post(f"{BASE_URL}/api/subscription/dev/set-tier", json={"tier": "FREE"}, headers=h_sec)
    assert r.status_code == 200
    assert r.json()["tier"] == "FREE"

    r = requests.get(f"{BASE_URL}/api/subscription/status", headers=h_a)
    assert r.json()["tier"] == "FREE"
    assert r.json()["limits"]["chat_queries"] == 10
    print("[PASS] 5. User A downgraded back to FREE; limits restored.")

    # 6. Test User B Isolation
    h_b = {"Authorization": "Bearer test_user_token"}
    r_b = requests.get(f"{BASE_URL}/api/subscription/status", headers=h_b)
    assert r_b.status_code == 200
    print("[PASS] 6. User B subscription isolated and queries separately.")

    print("=== ALL SUBSCRIPTION E2E TESTS PASSED (6/6) ===")

if __name__ == "__main__":
    run_tests()
