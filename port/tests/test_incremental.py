"""Tests of convert.py's manifest logic: python3 -I port/tests/test_incremental.py (standard library only)."""

import contextlib
import io
import sys
import tempfile
import unittest
from pathlib import Path

PORT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PORT))
import convert  # noqa: E402

RULE = "from framework import Rename\nRULES = [Rename('Foo', '%s')]\n"
JAVA = "lib/common/src/main/java"


class IncrementalTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        root = Path(self.tmp.name)
        self.main = root / "main"
        self.port = root / "port"
        (self.port / "rules").mkdir(parents=True)
        (self.main / "lib/neoforge/src/main/java").mkdir(parents=True)
        self.rule("Bar")
        self.src("a/A.java", "class Foo {}\n")
        self.src("a/B.java", "class Foo2 { Foo f; }\n")
        self.src("a/data.json", "{}\n")
        self.saved = (convert.PORT, convert.OUT, convert.EXCLUDE, convert.convert_file)
        convert.PORT, convert.OUT, convert.EXCLUDE = self.port, self.port / "out", self.port / "exclude.txt"
        self.converted = []
        real = convert.convert_file

        def counting(rel, *args):
            self.converted.append(rel)
            return real(rel, *args)

        convert.convert_file = counting

    def tearDown(self):
        convert.PORT, convert.OUT, convert.EXCLUDE, convert.convert_file = self.saved
        self.tmp.cleanup()

    def rule(self, new):
        (self.port / "rules" / "core.py").write_text(RULE % new, encoding="utf-8")

    def module(self, name, new, files=None):
        scope = "" if files is None else f", files={files!r}"
        (self.port / "rules" / f"{name}.py").write_text(
            f"from framework import Rename\nRULES = [Rename('Bar', '{new}'{scope})]\n", encoding="utf-8")

    def src(self, rel, text):
        f = self.main / JAVA / rel
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(text, encoding="utf-8")

    def out(self, rel):
        return self.port / "out" / JAVA / rel

    def run_convert(self, **kw):
        self.converted.clear()
        with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
            convert.run(self.main, "lib", **kw)
        return sorted(Path(r).name for r in self.converted)

    def tree(self):
        out = self.port / "out"
        return {p.relative_to(out).as_posix(): p.read_bytes() for p in out.rglob("*")
                if p.is_file() and ".port" not in p.relative_to(out).parts}

    def test_first_run_converts_everything(self):
        self.assertEqual(self.run_convert(), ["A.java", "B.java", "data.json"])
        self.assertEqual(self.out("a/A.java").read_text(), "class Bar {}\n")

    def test_unchanged_is_skipped(self):
        self.run_convert()
        self.assertEqual(self.run_convert(), [])

    def test_source_change_converts_only_that_file(self):
        self.run_convert()
        self.src("a/A.java", "class Foo { int x; }\n")
        self.assertEqual(self.run_convert(), ["A.java"])
        self.assertEqual(self.out("a/A.java").read_text(), "class Bar { int x; }\n")

    def test_rule_change_converts_everything(self):
        self.run_convert()
        self.rule("Baz")
        self.assertEqual(self.run_convert(), ["A.java", "B.java", "data.json"])
        self.assertEqual(self.out("a/A.java").read_text(), "class Baz {}\n")

    def test_scoped_module_change_converts_only_its_files(self):
        self.module("area", "Q1", (f"{JAVA}/a/A.java",))
        self.run_convert()
        self.assertEqual(self.out("a/A.java").read_text(), "class Q1 {}\n")
        self.module("area", "Q2", (f"{JAVA}/a/A.java",))
        self.assertEqual(self.run_convert(), ["A.java"])
        self.assertEqual(self.out("a/A.java").read_text(), "class Q2 {}\n")

    def test_widened_glob_picks_up_new_files(self):
        self.module("area", "Q1", (f"{JAVA}/a/A.java",))
        self.run_convert()
        self.module("area", "Q1", (f"{JAVA}/a/*.java",))
        self.assertEqual(self.run_convert(), ["A.java", "B.java"])
        self.assertEqual(self.out("a/B.java").read_text(), "class Foo2 { Q1 f; }\n")

    def test_unscoped_module_change_converts_all_java(self):
        self.module("area", "Q1")
        self.run_convert()
        self.module("area", "Q2")
        self.assertEqual(self.run_convert(), ["A.java", "B.java"])

    def test_removed_module_reconverts_its_files(self):
        self.module("area", "Q1", (f"{JAVA}/a/A.java",))
        self.run_convert()
        (self.port / "rules" / "area.py").unlink()
        self.assertEqual(self.run_convert(), ["A.java"])
        self.assertEqual(self.out("a/A.java").read_text(), "class Bar {}\n")

    def test_scoped_change_tree_equals_full_tree(self):
        self.module("area", "Q1", (f"{JAVA}/a/A.java",))
        self.run_convert()
        self.module("area", "Q2", (f"{JAVA}/a/*.java",))
        self.run_convert()
        incremental = self.tree()
        self.run_convert(full=True)
        self.assertEqual(incremental, self.tree())

    def test_deleted_source_removes_output(self):
        self.run_convert()
        (self.main / JAVA / "a/B.java").unlink()
        self.assertEqual(self.run_convert(), [])
        self.assertFalse(self.out("a/B.java").exists())
        self.assertTrue(self.out("a/A.java").exists())

    def test_removed_override_reconverts_the_file(self):
        ov = self.port / "override" / JAVA / "a/A.java"
        ov.parent.mkdir(parents=True)
        ov.write_text("// port-override: base=x\nclass Over {}\n", encoding="utf-8")
        self.run_convert()
        self.assertEqual(self.out("a/A.java").read_text().split("\n")[1], "class Over {}")
        ov.unlink()
        self.assertIn("A.java", self.run_convert())
        self.assertEqual(self.out("a/A.java").read_text(), "class Bar {}\n")

    def test_hits_in_report_match_a_full_run(self):
        self.run_convert()
        self.src("a/A.java", "class Foo { Foo x; }\n")
        self.run_convert()
        report = (self.port / "out/.port/report.txt").read_text()
        self.run_convert(full=True)
        self.assertEqual(report, (self.port / "out/.port/report.txt").read_text())

    def test_incremental_tree_equals_full_tree(self):
        self.run_convert()
        self.src("a/A.java", "class Foo { Foo x; }\n")
        self.src("c/C.java", "class Foo {}\n")
        (self.main / JAVA / "a/B.java").unlink()
        self.run_convert()
        incremental = self.tree()
        self.run_convert(full=True)
        self.assertEqual(incremental, self.tree())


if __name__ == "__main__":
    unittest.main()
