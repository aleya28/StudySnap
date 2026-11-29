"""
StudySnap Subscription & Entitlement Management Engine
Server-authoritative subscription tiers (FREE, PRO), usage tracking,
and quota enforcement with strict user isolation and daily UTC reset.
"""

import os
import sqlite3
import datetime
import secrets
from typing import Dict, Any, Tuple, Optional
from dotenv import load_dotenv

load_dotenv(os.path.join(os.path.dirname(__file__), ".env"))
load_dotenv()

from backend.vector_store import DB_PATH  # one database for documents and plans
DEV_SECRET = os.environ.get("STUDYSNAP_DEV_ADMIN_SECRET", "")

# Centralized Configurable Plan Policy
PLAN_LIMITS: Dict[str, Dict[str, int]] = {
    "FREE": {
        "chat_queries": 10,            # 10 AI Assistant queries per day
        "quiz_generations": 3,          # 3 AI Quiz generations per day
        "flashcard_generations": 3,      # 3 AI Flashcard sets per day
        "summary_generations": 3,        # 3 AI Summary / Key Points per day
        "document_uploads": 5,           # 5 total study documents
        "pdf_exports": 5                # 5 PDF exports per day
    },
    "PRO": {
        "chat_queries": 999999,         # Unlimited
        "quiz_generations": 999999,      # Unlimited
        "flashcard_generations": 999999,  # Unlimited
        "summary_generations": 999999,    # Unlimited
        "document_uploads": 999999,       # Unlimited
        "pdf_exports": 999999           # Unlimited
    }
}

FEATURE_LABELS = {
    "chat_queries": "AI Study Assistant Queries",
    "quiz_generations": "AI Practice Quizzes",
    "flashcard_generations": "AI Revision Flashcards",
    "summary_generations": "AI Summaries & Key Points",
    "document_uploads": "Document Upload Storage",
    "pdf_exports": "PDF Note Exports"
}


def init_subscription_db(conn: sqlite3.Connection):
    """Create subscription tables if they do not exist."""
    with conn:
        conn.execute("""
            CREATE TABLE IF NOT EXISTS user_subscriptions (
                user_id TEXT PRIMARY KEY,
                tier TEXT NOT NULL DEFAULT 'FREE',
                status TEXT NOT NULL DEFAULT 'ACTIVE',
                updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            );
        """)
        conn.execute("""
            CREATE TABLE IF NOT EXISTS user_usage (
                user_id TEXT NOT NULL,
                feature TEXT NOT NULL,
                period_key TEXT NOT NULL,
                count INTEGER NOT NULL DEFAULT 0,
                last_used_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                PRIMARY KEY (user_id, feature, period_key)
            );
        """)
        conn.execute("""
            CREATE INDEX IF NOT EXISTS idx_usage_user ON user_usage(user_id);
        """)


def get_current_period_key() -> str:
    """Returns today's date in UTC (YYYY-MM-DD) for standardized server-side reset."""
    return datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%d")


def get_next_reset_time_iso() -> str:
    """Returns the ISO timestamp of the next UTC midnight reset."""
    now_utc = datetime.datetime.now(datetime.timezone.utc)
    tomorrow = now_utc.date() + datetime.timedelta(days=1)
    reset_dt = datetime.datetime.combine(tomorrow, datetime.time.min, tzinfo=datetime.timezone.utc)
    return reset_dt.isoformat()


class SubscriptionManager:
    def __init__(self, db_path: str = DB_PATH):
        self.db_path = db_path
        with sqlite3.connect(self.db_path) as conn:
            init_subscription_db(conn)

    def _get_conn(self) -> sqlite3.Connection:
        conn = sqlite3.connect(self.db_path)
        conn.row_factory = sqlite3.Row
        return conn

    def get_tier(self, user_id: str) -> str:
        """Fetch subscription tier for a user. Defaults to 'FREE'."""
        if not user_id:
            return "FREE"
        with self._get_conn() as conn:
            cursor = conn.cursor()
            cursor.execute("SELECT tier, status FROM user_subscriptions WHERE user_id = ?", (user_id,))
            row = cursor.fetchone()
            if row and row["status"] == "ACTIVE":
                tier = row["tier"].upper()
                if tier in PLAN_LIMITS:
                    return tier
            return "FREE"

    def get_user_status(self, user_id: str, current_doc_count: Optional[int] = None) -> Dict[str, Any]:
        """
        Returns full subscription & usage status for a user:
        tier, limits, current usage, remaining allowance, and next reset time.
        """
        tier = self.get_tier(user_id)
        limits = PLAN_LIMITS.get(tier, PLAN_LIMITS["FREE"])
        period_key = get_current_period_key()

        # Query usage from DB
        usage_map: Dict[str, int] = {}
        with self._get_conn() as conn:
            cursor = conn.cursor()
            cursor.execute(
                "SELECT feature, count FROM user_usage WHERE user_id = ? AND period_key = ?",
                (user_id, period_key)
            )
            for row in cursor.fetchall():
                usage_map[row["feature"]] = row["count"]

            # If current_doc_count not passed, compute from materials table
            if current_doc_count is None:
                cursor.execute("SELECT COUNT(DISTINCT material_id) as cnt FROM materials WHERE user_id = ?", (user_id,))
                doc_row = cursor.fetchone()
                usage_map["document_uploads"] = doc_row["cnt"] if doc_row else 0
            else:
                usage_map["document_uploads"] = current_doc_count

        # Build limits, usage, remaining
        current_usage: Dict[str, int] = {}
        remaining: Dict[str, int] = {}

        for feat, limit_val in limits.items():
            used = usage_map.get(feat, 0)
            current_usage[feat] = used
            if limit_val >= 999999:
                remaining[feat] = 999999
            else:
                remaining[feat] = max(0, limit_val - used)

        return {
            "user_id": user_id,
            "tier": tier,
            "status": "ACTIVE",
            "reset_period": "DAILY_UTC",
            "reset_at_utc": get_next_reset_time_iso(),
            "limits": limits,
            "usage": current_usage,
            "remaining": remaining,
            "feature_labels": FEATURE_LABELS
        }

    def check_quota(self, user_id: str, feature: str, current_doc_count: Optional[int] = None) -> Tuple[bool, Optional[str]]:
        """
        Check if user has remaining quota for the specified feature.
        Returns (True, None) if allowed, or (False, error_message) if limit reached.
        """
        status = self.get_user_status(user_id, current_doc_count)
        tier = status["tier"]
        limit = status["limits"].get(feature, 0)
        used = status["usage"].get(feature, 0)

        if limit >= 999999:
            return True, None

        if used >= limit:
            feat_name = FEATURE_LABELS.get(feature, feature)
            if feature == "document_uploads":
                msg = f"You have reached the Free plan limit of {limit} uploaded study documents. Upgrade to Pro for unlimited document storage."
            else:
                msg = f"You have reached your daily Free plan limit of {limit} {feat_name}. Your allowance resets at midnight UTC, or you can upgrade to Pro for unlimited access."
            return False, msg

        return True, None

    def increment_usage(self, user_id: str, feature: str) -> int:
        """
        Atomically increment usage count for the specified feature.
        Only called upon successful request completion.
        """
        if feature == "document_uploads":
            # Document upload count is tracked by active materials in SQLite
            return 0

        period_key = get_current_period_key()
        with self._get_conn() as conn:
            cursor = conn.cursor()
            cursor.execute("""
                INSERT INTO user_usage (user_id, feature, period_key, count, last_used_at)
                VALUES (?, ?, ?, 1, CURRENT_TIMESTAMP)
                ON CONFLICT(user_id, feature, period_key) DO UPDATE SET
                    count = count + 1,
                    last_used_at = CURRENT_TIMESTAMP
            """, (user_id, feature, period_key))
            conn.commit()

            cursor.execute(
                "SELECT count FROM user_usage WHERE user_id = ? AND feature = ? AND period_key = ?",
                (user_id, feature, period_key)
            )
            row = cursor.fetchone()
            return row["count"] if row else 1

    def set_tier(self, user_id: str, tier: str, dev_secret: str) -> Dict[str, Any]:
        """
        Secure development-only method to update subscription tier.
        Requires secret verification to prevent unauthorized privilege escalation.
        """
        expected_secret = os.environ.get("STUDYSNAP_DEV_ADMIN_SECRET") or os.environ.get("DEV_SECRET") or DEV_SECRET
        if not expected_secret or not dev_secret or not secrets.compare_digest(dev_secret, expected_secret):
            raise PermissionError("Unauthorized: Invalid developer secret for subscription modification.")

        clean_tier = tier.strip().upper()
        if clean_tier not in PLAN_LIMITS:
            raise ValueError(f"Invalid subscription tier: {tier}. Must be 'FREE' or 'PRO'.")

        with self._get_conn() as conn:
            conn.execute("""
                INSERT INTO user_subscriptions (user_id, tier, status, updated_at)
                VALUES (?, ?, 'ACTIVE', CURRENT_TIMESTAMP)
                ON CONFLICT(user_id) DO UPDATE SET
                    tier = excluded.tier,
                    status = 'ACTIVE',
                    updated_at = CURRENT_TIMESTAMP
            """, (user_id, clean_tier))
            conn.commit()

        return {
            "status": "success",
            "user_id": user_id,
            "tier": clean_tier,
            "message": f"Successfully set subscription tier to {clean_tier} for user {user_id}."
        }
