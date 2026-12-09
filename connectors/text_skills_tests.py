import json
import tempfile
import unittest
from types import SimpleNamespace
from unittest.mock import patch

from . import text_skills as skills, tools


class TextSkillTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        change = patch.object(skills.settings, "HOME", directory.name)
        change.start()
        self.addCleanup(change.stop)
        self.memory = SimpleNamespace(enabled=True)
        self.ctx = SimpleNamespace(agent=SimpleNamespace(memory=self.memory))
        self.examples = [
            {"input": "Zebra\nBee\nZebra", "output": "Bee\nZebra"},
            {"input": "Mango\nFig\nMango\nApple", "output": "Apple\nFig\nMango"},
            {"input": "زنجبيل\nتفاح\nزنجبيل", "output": "تفاح\nزنجبيل"},
        ]

    def call(self, action, name="قائمة الورد", **kwargs):
        return skills.text_skill(self.ctx, action, name, **kwargs)

    def test_learns_composed_program_runs_on_unseen_input_and_forgets(self):
        raw, meta = self.call("learn", examples=self.examples)
        self.assertTrue(meta["verified"])
        result = json.loads(raw)
        self.assertEqual(set(result["steps"]), {"sort", "unique"})
        self.assertEqual((result["training_examples"], result["held_out"], result["host_checks"]), (2, 1, 2))
        self.assertGreater(result["candidates_tried"], 8)
        self.assertEqual(self.call("run", text="ورد\r\nياسمين\r\nورد")[0], "ورد\nياسمين")
        self.assertNotIn("Mango", skills._path().read_text(encoding="utf-8"))
        self.assertIn("text_skill(action=run)", skills.task_note("طبق قائمة الورد على السطور", self.memory))
        self.assertEqual(skills.task_note("قائمة الوردية", self.memory), "")
        self.assertEqual(json.loads(self.call("list")[0]), [{"name": "قائمة الورد", "ready": True}])
        self.assertTrue(self.call("forget")[1]["removed"])
        self.assertEqual(json.loads(self.call("list")[0]), [])

    def test_failed_holdout_keeps_previous_version_and_samples_are_bounded(self):
        self.call("learn", examples=self.examples)
        before = skills._path().read_bytes()
        conflicting = self.examples[:-1] + [{"input": "Tea\nTea", "output": "Coffee"}]
        for cases in (conflicting, [self.examples[0]] * 3, self.examples + [{"input": "a"*513, "output": "a"}]):
            with self.assertRaises(tools.ToolError):
                self.call("learn", examples=cases)
        self.assertEqual(skills._path().read_bytes(), before)
        self.assertEqual(self.call("run", text="C\nB\nC")[0], "B\nC")
        with self.assertRaises(tools.ToolError):
            self.call("run", text="x\n" * 257)

    def test_restores_last_verified_program_and_persists_recovery(self):
        self.call("learn", examples=self.examples)
        self.call("learn", examples=[{"input": s, "output": s.upper()} for s in ("abcd", "Roses", "daisy")])
        self.assertEqual(self.call("run", text="Rose")[0], "ROSE")
        data = skills._read()
        data["قائمة الورد"]["active"]["steps"] = ["unknown"]
        skills._save(data)
        text, meta = self.call("run", text="Tea\nApple\nTea")
        self.assertEqual(text, "Apple\nTea")
        self.assertTrue(meta["restored_previous"])
        self.assertFalse(self.call("run", text="Tea")[1]["restored_previous"])

    def test_rejects_a_broken_primitive_and_respects_disabled_memory(self):
        with patch.dict(skills._expected, {"unique": ["wrong"]}), self.assertRaisesRegex(tools.ToolError, "host check"):
            self.call("learn", examples=self.examples)
        self.assertFalse(skills._path().exists())
        self.call("learn", examples=self.examples)
        self.memory.enabled = False
        self.assertEqual(skills.task_note("قائمة الورد", self.memory), "")
        for action in ("learn", "list", "run"):
            with self.assertRaisesRegex(tools.ToolError, "memory is disabled"):
                self.call(action, examples=self.examples)
        self.assertTrue(self.call("forget")[1]["removed"])

    def test_unknown_programs_names_and_file_paths_have_no_execution_semantics(self):
        for name in ("../notes", "a\u0000b"):
            with self.assertRaises(tools.ToolError):
                self.call("learn", name=name, examples=self.examples)
        with self.assertRaisesRegex(tools.ToolError, "No supported"):
            self.call("learn", examples=[{"input": s, "output": "unrelated" + s} for s in ["red", "green", "blue"]])
        self.call("learn", examples=self.examples)
        self.assertEqual(self.call("run", text="/data/example\n/data/example")[0], "/data/example")
