import importlib.util
from pathlib import Path
import tempfile
import unittest

SCRIPT = Path(__file__).with_name("audit_single_server_match_isolation.py")
spec = importlib.util.spec_from_file_location("isolation_audit", SCRIPT)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class MatchIsolationAuditTests(unittest.TestCase):
    def test_detects_singleton_match_state(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "Game.java"
            path.write_text("private State state = State.WAITING;\nprivate final Set<UUID> players = new HashSet<>();\nprivate World world;", encoding="utf-8")
            result = module.audit_source("sample", path)
        self.assertEqual(result["assessment"], "SINGLE_MATCH_STATE_DETECTED")
        self.assertFalse(result["multi_match_ready"])

    def test_does_not_mark_session_manager_as_ready_with_singletons(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "Game.java"
            path.write_text("class MatchSession {}\nprivate State state = State.WAITING;", encoding="utf-8")
            result = module.audit_source("sample", path)
        self.assertFalse(result["multi_match_ready"])

    def test_reports_session_based_shape(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "Game.java"
            path.write_text("class MatchSession {}", encoding="utf-8")
            result = module.audit_source("sample", path)
        self.assertTrue(result["multi_match_ready"])


if __name__ == "__main__":
    unittest.main()
