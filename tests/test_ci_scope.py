import unittest
from unittest.mock import patch
from ci_scope import classify, scope

class ScopeChecks(unittest.TestCase):
    def test_allowed(self):
        self.assertEqual(classify(b"M\0README.md\0M\0CHANGELOG.md\0"), "docs")
        self.assertEqual(classify(b"M\0README.md\0M\0app/src/main/res/drawable/ic_service.xml\0"), "visual")

    def test_fail_closed(self):
        for diff in (b"", b"M\0README.md", b"R100\0README.md\0CHANGELOG.md\0",
                     b"A\0README.md\0", b"D\0README.md\0", b"T\0README.md\0",
                     b"M\0README.md\0M\0app/src/main/java/ru/rak/ha/MainActivity.java\0",
                     b"M\0app/src/main/res/drawable/ic_lock.xml\0", b"M\0app/build.gradle\0",
                     b"M\0.github/workflows/build.yml\0", b"M\0tests/ci_scope.py\0",
                     b"M\0SECURITY.md\0", b"M\0AGENTS.md\0", b"M\0\xff\0"):
            self.assertEqual(classify(diff), "full", repr(diff))

    def test_exact_diff_scope(self):
        with patch("ci_scope.subprocess.check_output", side_effect=["b"*40+"\n", b"M\0README.md\0"]), patch("ci_scope.subprocess.run"):
            self.assertEqual(scope("push", {"before": "a"*40}, False, False, "b"*40), "docs")
        with patch("ci_scope.subprocess.check_output", return_value="c"*40+"\n"):
            self.assertEqual(scope("push", {"before": "a"*40}, False, False, "b"*40), "full")

    def test_release_and_manual_are_full(self):
        self.assertEqual(scope("push", {}, True, False, None), "full")
        self.assertEqual(scope("pull_request", {}, False, True, None), "full")
        self.assertEqual(scope("workflow_dispatch", {}, False, False, None), "full")
        self.assertEqual(scope("push", {}, False, False, None), "full")
        with patch("ci_scope.subprocess.check_output", side_effect=OSError):
            self.assertEqual(scope("push", {"before": "a"*40}, False, False, "b"*40), "full")

if __name__ == "__main__":
    unittest.main()
