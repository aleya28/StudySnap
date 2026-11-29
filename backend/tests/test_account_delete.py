"""Account deletion checks (run with: python -m pytest backend/tests)."""
import sqlite3

from backend.main import delete_account_data, vector_store

TABLES = ("materials", "user_usage")


def _count(conn, user):
    return sum(conn.execute(f"SELECT COUNT(*) FROM {t} WHERE user_id=?", (user,)).fetchone()[0] for t in TABLES)


def test_delete_removes_only_that_users_data():
    uid, other = "test_delete_me", "test_keep_me"
    conn = sqlite3.connect(vector_store.db_path)
    with conn:
        for u in (uid, other):
            conn.execute("INSERT OR REPLACE INTO materials (material_id,user_id,chapter_id,filename,format,total_units,"
                         "total_characters,chunk_count,embedding_model) VALUES ('m1',?,'c1','f.pdf','pdf',1,1,0,'x')", (u,))
            conn.execute("INSERT OR REPLACE INTO user_usage (user_id,feature,period_key,count) "
                         "VALUES (?,'chat_queries','2000-01-01',1)", (u,))

    delete_account_data(user_id=uid)

    assert _count(conn, uid) == 0, "deleted account still has data"
    assert _count(conn, other) == 2, "another account's data was touched"
    conn.close()
