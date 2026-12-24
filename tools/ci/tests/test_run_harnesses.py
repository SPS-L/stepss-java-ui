"""Checks tools/run-harnesses.sh against a directory of stand-in harnesses."""
import os
import re
import shutil
import subprocess
import tempfile
import unittest

RUNNER = os.path.join(os.path.dirname(__file__), "..", "..", "run-harnesses.sh")


class RunHarnessesTest(unittest.TestCase):
    def setUp(self):
        self.root = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.root)
        os.mkdir(os.path.join(self.root, "tools"))
        shutil.copy(RUNNER, os.path.join(self.root, "tools", "run-harnesses.sh"))
        self.harness("deb", "echo deb ran")

    def harness(self, name, body):
        path = os.path.join(self.root, "tools", name + "-harness.sh")
        with open(path, "w") as script:
            script.write("#!/usr/bin/env bash\nset -eu\n" + body + "\n")

    def run_all(self, *names, **extra_env):
        env = {key: value for key, value in os.environ.items()
               if key not in ("GITHUB_ACTIONS", "GITHUB_STEP_SUMMARY",
                              "JAVA_TOOL_OPTIONS")}
        env.update(extra_env)
        # Started from another directory: the runner finds the repository from
        # its own path.
        done = subprocess.run(
            ["bash", os.path.join(self.root, "tools", "run-harnesses.sh")]
            + list(names), cwd=tempfile.gettempdir(), env=env,
            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
            errors="replace")
        return done.returncode, done.stdout

    def assertStatus(self, output, name, status):
        self.assertRegex(
            output, r"(?m)^%s +%s\b" % (re.escape(name), status))

    def test_every_harness_found_is_run_except_the_excluded_one(self):
        self.harness("one", "echo one ran")
        self.harness("two", "echo two ran")
        code, output = self.run_all()
        self.assertEqual(0, code, output)
        self.assertStatus(output, "one", "pass")
        self.assertStatus(output, "two", "pass")
        self.assertNotIn("deb ran", output)

    def test_one_failure_fails_the_run_and_the_others_still_run(self):
        self.harness("a", "echo a ran")
        self.harness("b", "echo b ran; exit 1")
        self.harness("c", "echo c ran")
        code, output = self.run_all()
        self.assertEqual(1, code, output)
        self.assertStatus(output, "a", "pass")
        self.assertStatus(output, "b", "FAIL")
        self.assertStatus(output, "c", "pass")
        self.assertIn("exit status 1", output)

    def test_an_unexpected_skip_fails(self):
        self.harness("a", "echo '  skip  a symbolic link: refused'")
        self.harness("b", "echo b ran")
        code, output = self.run_all()
        self.assertEqual(1, code, output)
        self.assertStatus(output, "a", "FAIL")
        self.assertStatus(output, "b", "pass")
        self.assertIn("unexpected skip: a symbolic link: refused", output)

    def test_a_skip_with_an_invalid_byte_is_still_seen(self):
        self.harness("a", "printf '  skip  bad byte \\377 here\\n'")
        code, output = self.run_all(LC_ALL="en_US.UTF-8")
        self.assertEqual(1, code, output)
        self.assertIn("unexpected skip: bad byte", output)

    def test_an_expected_skip_passes_and_is_reported(self):
        self.harness("file-copy", "echo '  skip  another letter case: "
                                  "names are case-sensitive here'")
        code, output = self.run_all()
        self.assertEqual(0, code, output)
        self.assertRegex(output, r"(?m)^file-copy +pass +\d+ +skip")

    def test_an_expected_skip_belongs_to_its_own_harness(self):
        self.harness("other", "echo '  skip  another letter case: "
                              "names are case-sensitive here'")
        code, output = self.run_all()
        self.assertEqual(1, code, output)

    def test_a_harness_that_prints_nothing_fails(self):
        self.harness("a", "echo 'Picked up JAVA_TOOL_OPTIONS: -Dx' >&2")
        code, output = self.run_all()
        self.assertEqual(1, code, output)
        self.assertIn("printed nothing", output)

    def test_no_harness_found_fails(self):
        code, output = self.run_all()
        self.assertEqual(1, code, output)
        self.assertIn("no harness", output)

    def test_an_excluded_name_without_a_file_fails(self):
        os.remove(os.path.join(self.root, "tools", "deb-harness.sh"))
        self.harness("a", "echo a ran")
        code, output = self.run_all()
        self.assertEqual(1, code, output)
        self.assertIn("deb-harness.sh", output)

    def test_names_select_and_an_unknown_name_fails(self):
        self.harness("a", "echo a ran")
        self.harness("b", "echo b ran")
        code, output = self.run_all("b")
        self.assertEqual(0, code, output)
        self.assertNotIn("a ran", output)
        code, output = self.run_all("b", "nosuch")
        self.assertNotEqual(0, code, output)
        self.assertIn("nosuch", output)

    def test_docs_runs_offline_and_every_jvm_is_headless(self):
        self.harness("docs", 'echo "args=$*"')
        self.harness("a", 'echo "options=$JAVA_TOOL_OPTIONS"')
        code, output = self.run_all(JAVA_TOOL_OPTIONS="-Dkept=1")
        self.assertEqual(0, code, output)
        self.assertIn("args=--offline", output)
        self.assertIn("options=-Dkept=1 -Djava.awt.headless=true", output)

    def test_github_gets_groups_an_error_line_and_the_table(self):
        summary = os.path.join(self.root, "summary.md")
        self.harness("a", "exit 3")
        self.harness("b", "echo b ran")
        code, output = self.run_all(GITHUB_ACTIONS="true",
                                    GITHUB_STEP_SUMMARY=summary)
        self.assertEqual(1, code, output)
        self.assertIn("::group::a", output)
        self.assertRegex(output, r"(?m)^::error::a: exit status 3")
        with open(summary) as table:
            self.assertStatus(table.read(), "a", "FAIL")


if __name__ == "__main__":
    unittest.main()
