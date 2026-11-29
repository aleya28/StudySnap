"""Every test runs against a throwaway database and upload folder, never the real demo data."""
import os
import tempfile

_tmp = tempfile.mkdtemp(prefix="studysnap_test_")
os.environ["DATABASE_PATH"] = os.path.join(_tmp, "test.db")
os.environ["UPLOAD_DIR"] = os.path.join(_tmp, "uploads")
os.environ["STUDYSNAP_ALLOW_DEMO_TOKEN"] = "1"
