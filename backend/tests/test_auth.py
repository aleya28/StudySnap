"""Auth checks (run with: python -m pytest backend/tests)."""
import base64
import json
import os

from fastapi import HTTPException

from backend.main import get_current_user_id


def _rejected(header):
    try:
        get_current_user_id(header)
        return False
    except HTTPException as e:
        return e.status_code == 401


def _b64(d):
    return base64.urlsafe_b64encode(json.dumps(d).encode()).decode().rstrip("=")


def test_forged_token_is_rejected():
    # Right project and claims, fake signature: must still be refused
    forged = ".".join([_b64({"alg": "RS256", "kid": "x"}),
                       _b64({"aud": "studysnap-7e17c", "iss": "https://securetoken.google.com/studysnap-7e17c",
                             "sub": "victim", "user_id": "victim", "exp": 9999999999}),
                       "c2lnbmF0dXJl"])
    assert _rejected(f"Bearer {forged}")


def test_missing_or_malformed_header_is_rejected():
    assert _rejected(None) and _rejected("Bearer ") and _rejected("Basic abc")


def test_guest_token_only_when_enabled(monkeypatch):
    monkeypatch.delenv("STUDYSNAP_ALLOW_DEMO_TOKEN", raising=False)
    assert _rejected("Bearer demo_local_token")
    monkeypatch.setenv("STUDYSNAP_ALLOW_DEMO_TOKEN", "1")
    assert get_current_user_id("Bearer demo_local_token") == "local_student_user"
