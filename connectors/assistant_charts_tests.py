"""Numeric integrity, local request routing and a real engine turn with no provider calls."""
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

from . import agent, assistant, assistant_charts as charts, local_requests, models, session, settings, tools


class ChartTests(unittest.TestCase):
    def test_arabic_numbers_negatives_zero_and_gaps_survive(self):
        c = charts.build("line", "دفعات", "الشهر،الوارد،الصافي\nيناير،١٬٢٣٤٫٥٠،−٣\nفبراير،٠،\nمارس،۲٫۵،٠")
        self.assertEqual(c["labels"], ["يناير", "فبراير", "مارس"])
        self.assertEqual([s["values"] for s in c["series"]], [["1234.50", "0", "2.5"], ["-3", None, "0"]])

    def test_csv_quotes_tabs_and_precision(self):
        c = charts.build("bar", "Title", 'Item,"Cost, GBP"\n"A, B","1,000.25"\nC,0.010')
        self.assertEqual(c["series"], [{"name": "Cost, GBP", "values": ["1000.25", "0.010"]}])
        self.assertEqual(c["labels"][0], "A, B")
        c = charts.build("bar", "Title", "T\tA\tB\nx\t1\t2\ny\t0\t")
        self.assertEqual(c["series"][1]["values"], ["2", None])

    def test_invalid_tables_are_rejected_instead_of_changed(self):
        for table in ("X,Y\nA,12", "X,Y\nA,\nB,",
                      "X,X\nA,3\nB,1", "X,Y\nA,1\nB,2,3", "X,Y\nA,1\n,3",
                      "X,Y\nA,NaN\nB,1", "X,Y\nA,3%\nB,1", 'X,Y\nA,"1,23"\nB,1',
                      "X,Y\nA,99999999999999999\nB,1", "X,Y\nA,0.00000000001\nB,1",
                      "X,Y\n" + "A,1\n" * 49):
            with self.subTest(table=table[:20]), self.assertRaises(tools.ToolError):
                charts.build("line", "Test", table)

    def test_only_explicit_literal_commands_use_the_local_route(self):
        self.assertEqual(local_requests.parse("شغّل مهارة: فرز\n  تفاح\nتين  "),
                         ("text_skill", {"action": "run", "name": "فرز", "text": "  تفاح\nتين  "}, True))
        self.assertEqual(local_requests.parse("Line chart: Budget\nT,V\nA,2\nB,3")[1]["kind"], "line")
        for text in ("Please find data and draw a line chart", "رسم خطي", "Run skill: x\nRows",
                     "Run skill: x & email it\nRows", "Forget skill: sample\nRows",
                     "Bar chart: Test\nX,Y\nA,2" + local_requests._FILES + "an.xlsx"):
            self.assertIsNone(local_requests.parse(text))

    def test_measured_development_report_does_not_contact_a_model(self):
        with tempfile.TemporaryDirectory() as root, patch.dict(os.environ, {"NEWAL_WORKFLOW_ENGINE": "1",
                "NEWAL_PACKAGED_ENGINE": root}), patch.object(settings, "HOME", root), \
                patch.object(settings, "SESSIONS", str(Path(root) / "sessions")), patch.object(assistant, "after_turn"):
            events = []
            runner = agent.Agent(session.Session(root, mode="full-auto"), emit=events.append, client=None,
                                 agent_def={"tools": ["self_development"]})
            self.addCleanup(runner.memory.close)
            with patch.object(runner, "connect", side_effect=AssertionError("unexpected model startup")):
                answer = runner.run("تقرير التطوير الذاتي")
            receipts = [e for e in events if e["type"] == "tool_end" and e["name"] == "self_development"]
            self.assertEqual(len(receipts), 1)
            score = receipts[0]["meta"]["metrics"]
            self.assertIn(f'{score["passed"]}/{score["total"]}', answer)
            self.assertIn("مهارات الكتابة", answer)

    def test_real_dispatch_replays_exact_chart_and_respects_permission_denial(self):
        with tempfile.TemporaryDirectory() as root, patch.dict(os.environ, {"NEWAL_WORKFLOW_ENGINE": "1",
                "NEWAL_PACKAGED_ENGINE": root}), patch.object(settings, "HOME", root), \
                patch.object(settings, "SESSIONS", str(Path(root) / "sessions")), patch.object(assistant, "after_turn") as review:
            events = []
            runner = agent.Agent(session.Session(root, mode="full-auto"), emit=events.append, client=None,
                                 agent_def={"tools": ["data_chart", "text_skill"]})
            self.addCleanup(runner.memory.close)
            self.assertIsNone(runner.client)
            with patch.object(runner, "_call", side_effect=AssertionError("unexpected model request")), \
                    patch.object(runner, "connect", side_effect=AssertionError("unexpected model startup")), \
                    patch.object(runner, "schemas", side_effect=AssertionError("unexpected account discovery")):
                result = runner.run("رسم خطي: مبيعات\nالشهر,صافي\nآذار,-٤\nنيسان,٦")
                self.assertIn("2", result)
                completed = next(e for e in events if e.get("type") == "tool_end")
                self.assertEqual(completed["meta"]["chart"]["series"][0]["values"], ["-4", "6"])
                self.assertEqual([m["role"] for m in runner.session.messages[-4:]], ["user", "assistant", "tool", "assistant"])
                self.assertEqual(runner.session.messages[-3]["tool_calls"][0]["id"], runner.session.messages[-2]["tool_call_id"])
                records = [json.loads(line) for line in Path(runner.session.path).read_text(encoding="utf-8").splitlines()]
                self.assertTrue(any(r.get("e", {}).get("id") == completed["id"] and r["e"].get("meta", {}).get("chart") for r in records))
                self.assertFalse(any(e.get("type") == "model_request" for e in events))
                review.assert_not_called()
                events.clear()
                runner.cfg["permissions"] = {"deny": ["data_chart"]}
                runner.run("Bar chart: Denied\nItem,Count\nA,1\nB,3")
                self.assertTrue(next(e for e in events if e.get("type") == "tool_end")["denied"])
                self.assertFalse(any(e.get("meta", {}).get("chart") for e in events))
                self.assertTrue(next(e for e in events if e.get("type") == "turn_end")["error"])
                review.assert_not_called()

    def test_named_program_runs_once_and_returns_literal_result_including_an_error_like_prefix(self):
        with tempfile.TemporaryDirectory() as root, patch.dict(os.environ, {"NEWAL_WORKFLOW_ENGINE": "1",
                "NEWAL_PACKAGED_ENGINE": root}), patch.object(settings, "HOME", root), \
                patch.object(settings, "SESSIONS", str(Path(root) / "sessions")), patch.object(assistant, "after_turn"):
            from . import text_skills
            client = models.Client({"provider": "openai", "id": "local-skill-test"}, object(), "unused")
            runner = agent.Agent(session.Session(root, mode="full-auto"), client=client, agent_def={"tools": ["text_skill"]})
            self.addCleanup(runner.memory.close)
            examples = [{"input": s, "output": s.lower()} for s in ("ABC", "MiXeD", "ERROR: EXAMPLE")]
            with patch.object(runner, "_call", side_effect=AssertionError):
                text_skills.text_skill(agent.ToolContext(runner), "learn", "lower test", examples=examples)
                self.assertEqual(runner.run("Run skill: lower test\nERROR: QA"), "error: qa")
            self.assertFalse(runner.session.events[-1].get("error"))
            self.assertEqual([e["name"] for e in runner.session.events if e["type"] == "tool_end"], ["text_skill"])
