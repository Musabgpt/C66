import json
import os
import tempfile
import unittest
from concurrent.futures import ThreadPoolExecutor
from types import SimpleNamespace
from unittest.mock import patch

from . import assistant, auto_update, clawhub_catalog, evolution, tools, workflow_lab as lab


class WorkflowLabTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        for change in (patch.object(lab.settings, "HOME", directory.name),
                       patch.dict(os.environ, {"NEWAL_WORKFLOW_ENGINE": "1", "NEWAL_PACKAGED_BUILD": "140"})):
            change.start()
            self.addCleanup(change.stop)

    def test_exact_report_requests_use_only_measured_lab_data(self):
        from . import local_requests as requests
        for question in ("تقرير التطوير الذاتي", "افحص نفسك", "ماذا تعلّمت؟"):
            self.assertEqual(requests.parse(question), ("self_development", {"action": "report"}, True))
        self.assertEqual(requests.parse("What did you learn?"), ("self_development", {"action": "report"}, False))
        self.assertIsNone(requests.parse("افحص نفسك ثم اكتب نصًا"))
        self.assertIsNone(requests.parse("What did you learn about the world?"))
        _, receipt = lab.inspect_lab(None)
        score = lab.report()["history"][-1]["active_benchmark"]
        for ar in (True, False):
            answer = requests._development_answer(receipt["metrics"], ar)
            self.assertIn(f'{score["passed"]}/{score["total"]}', answer)
            self.assertIn(f'{score["baseline"]}/{score["total"]}', answer)
            self.assertNotIn("/", requests._development_answer({}, ar))

    def test_proposes_tests_and_promotes_without_a_confirmation(self):
        result = lab.report()
        cycle = result["history"][-1]
        self.assertEqual(cycle["decision"], "adopted")
        self.assertGreater(len(cycle["development"]), 1)
        self.assertEqual(cycle["holdout"]["passed"], cycle["holdout"]["total"])
        self.assertGreater(cycle["holdout"]["passed"], cycle["holdout"]["baseline"])
        self.assertEqual(cycle["holdout"]["regressions"], 0)
        self.assertIn("goog/cornell-notes", clawhub_catalog.task_note("Make a cue column from the extract"))
        self.assertIn("youteacher/meeting-minutes-action-items", clawhub_catalog.task_note("اكتب سجل القرارات للمحاضرة"))
        self.assertFalse(lab.suggested("compare a cue column and a decision log"))
        self.assertFalse(lab.suggested("لا أريد سجل القرارات"))
        self.assertTrue(all(item["suggest"] in lab.TARGETS for item in result["instructions"]))
        self.assertIn("self_development", assistant.NAMES)
        self.assertIn("self_development", tools.REGISTRY)
        payload, _ = lab.inspect_lab(None, "source")
        self.assertGreater(json.loads(payload)["source"]["assistant"]["functions"], 0)

    def test_expanded_selection_is_limited_to_text_workflows(self):
        self.assertEqual(lab.TARGETS, set(lab.TRAINING))
        self.assertFalse(any(clawhub_catalog.WORKFLOWS[name].provider for name in lab.TARGETS))
        self.assertFalse(lab.TARGETS.intersection({"android_phone", "web_browser"}))
        self.assertEqual(lab.suggested("أعطني تصحيح الإملاء هنا"), "proofread_draft")
        self.assertEqual(lab.suggested("My suitcase checklist this spring"), "travel_packing")
        self.assertEqual(lab.suggested("أحتاج عشاء الأسبوع للضيوف"), "weekly_meals")
        self.assertEqual(lab.suggested("A beginner explanation of radio"), "explain_simply")
        self.assertFalse(lab.suggested("لا تعدل تصحيح الإملاء"))
        self.assertFalse(lab.suggested("Combine a dinner schedule and a suitcase checklist"))

    def test_a_change_to_an_identical_example_removes_the_previous_vote(self):
        lab.run_due()
        requests = ["please orchid menu Monday", "write orchid menu Tuesday", "show orchid menu Wednesday"]
        for request in requests:
            lab._observe_example(lab._load(), request, "weekly_meals")
        lab.verify_active()
        memory = SimpleNamespace(enabled=True)
        self.assertEqual(lab.suggested("try orchid menu again", memory), "weekly_meals")
        lab._observe_example(lab._load(), requests[-1], "rank_tasks")
        self.assertFalse(lab.suggested("try orchid menu again", memory))
        self.assertEqual(len(lab._load()["replay"]), 3)
        self.assertEqual(lab._load()["replay"][-1]["label"], "rank_tasks")
        lab.verify_active()
        self.assertFalse(lab.suggested("try orchid menu again", memory))

    def test_cache_and_history_survive_restarts_build_changes_and_concurrency(self):
        with ThreadPoolExecutor(max_workers=4) as pool:
            results = list(pool.map(lambda _: lab.report(), range(8)))
        self.assertTrue(all(len(r["history"]) == 1 for r in results))
        with patch.object(lab, "_next_check", None), patch.object(lab, "_ledger_cache", None):
            self.assertEqual(lab.report()["history"], results[0]["history"])
        with patch.dict(os.environ, {"NEWAL_PACKAGED_BUILD": "141"}):
            history = lab.report()["history"]
        self.assertEqual([h["build"] for h in history], ["140", "141"])
        self.assertEqual(history[-1]["decision"], "retained")

    def test_regression_on_independent_cases_falls_back_without_applying_the_candidate(self):
        lab.run_due()
        with patch.object(lab, "HOLDOUT", (("a cue column", ""),)), patch.dict(os.environ, {"NEWAL_PACKAGED_BUILD": "141"}):
            view = lab.report()
        self.assertEqual(view["history"][-1]["decision"], "rolled_back")
        self.assertFalse(view["instructions"])
        self.assertEqual(view["history"][-1]["holdout"]["regressions"], 1)

    def test_only_packaged_workflows_are_addressable_even_if_state_is_replaced(self):
        lab.run_due()
        data = dict(lab._load())
        data["active"] = lab._program((("sensitive phrase", "gmail_send"),))
        lab._save(data)
        self.assertFalse(lab.suggested("sensitive phrase"))
        self.assertFalse(lab.suggested("a cue column"))
        lab._path().write_text("{", encoding="utf-8")
        self.assertFalse(lab.suggested("sensitive phrase"))

    def test_repeated_real_disagreement_retires_a_phrase_without_storing_messages(self):
        lab.run_due()
        events = [{"type": "turn_start", "text": "decision log for private names"},
                  {"type": "tool_start", "id": "call", "name": "clawhub_workflow", "args": {"skill_id": "cornell_notes"}},
                  {"type": "tool_end", "id": "call", "ok": True}]
        agent = SimpleNamespace(session=SimpleNamespace(events=events, id="first-private-session"), memory=SimpleNamespace(enabled=True))
        lab.observe(agent)
        lab.observe(agent)
        self.assertEqual(lab.report()["live_comparisons"], 1)
        self.assertTrue(lab.suggested("a decision log"))
        agent.session.id = "second-private-session"
        agent.memory.enabled = False
        lab.observe(agent)
        self.assertEqual(lab.report()["live_comparisons"], 1)
        agent.memory.enabled = True
        lab.observe(agent)
        self.assertEqual(lab.report()["paused_phrases"], ["decision log"])
        self.assertFalse(lab.suggested("a decision log"))
        self.assertTrue(lab.suggested("اكتب سجل القرارات"))
        self.assertNotIn("private", lab._path().read_text(encoding="utf-8"))

    def test_raw_engine_activation_and_candidate_execution_are_outside_the_phone_runtime(self):
        self.assertFalse(auto_update.enabled())
        with patch.dict(os.environ, {"NEWAL_DISABLE_AUTOMATION": "1"}):
            self.assertIsNone(auto_update.start(None))
        with patch.dict(os.environ, {"NEWAL_DISABLE_AUTOMATION": "0"}), patch.object(lab, "start", return_value="stop") as scheduler:
            self.assertEqual(auto_update.start(None), "stop")
            scheduler.assert_called_once_with()
        self.assertFalse(auto_update.status()["restart_ready"])
        for operation in (lambda: evolution.prepare(None, "new host"),
                          lambda: evolution._run_verification(None, {}),
                          lambda: evolution.activate(""),
                          lambda: evolution._MANAGER.stage("ignored", ""),
                          lambda: auto_update.configure(True),
                          lambda: auto_update.request_activation("old")):
            with self.assertRaisesRegex(tools.ToolError, "signed APK"):
                operation()
        self.assertEqual(evolution.status()["current"]["revision"], "packaged")

    def test_background_trains_a_private_router_and_rejects_conflicts(self):
        from . import skill_maintenance
        memory = SimpleNamespace(enabled=True)
        lab.run_due()
        def observe(text, label="meeting_minutes"):
            events = [{"type": "turn_start", "text": text},
                      {"type": "tool_start", "id": "x", "name": "clawhub_workflow", "args": {"skill_id": label}},
                      {"type": "tool_end", "id": "x", "ok": True}]
            lab.observe(SimpleNamespace(memory=memory, session=SimpleNamespace(id="test", events=events)))
        observe("capture orchid recap today")
        observe("save orchid recap after lunch")
        observe("capture orchid recap today")
        skill_maintenance.run()
        self.assertFalse(lab.suggested("draft orchid recap tomorrow", memory))
        observe("write orchid recap for my colleagues")
        self.assertEqual(lab.report()["personal"]["examples"], 3)
        skill_maintenance.run()
        self.assertEqual(lab.suggested("draft orchid recap tomorrow", memory), "meeting_minutes")
        self.assertFalse(lab.suggested("do not draft orchid recap tomorrow", memory))
        self.assertFalse(lab.suggested("draft orchid recap tomorrow", SimpleNamespace(enabled=False)))
        self.assertEqual(lab.report()["personal"]["held_out_matches"], 1)
        self.assertNotIn("orchid", lab._path().read_text(encoding="utf-8"))
        observe("collect orchid recap instead", "cornell_notes")
        self.assertFalse(lab.suggested("draft orchid recap tomorrow", memory))
        skill_maintenance.run()
        self.assertFalse(lab.suggested("draft orchid recap tomorrow", memory))

    def test_background_restores_verified_text_program_before_the_next_use(self):
        from . import skill_maintenance, text_skills
        ctx = SimpleNamespace(agent=SimpleNamespace(memory=SimpleNamespace(enabled=True)))
        for fn in (str.upper, str.lower):
            examples = [{"input": item, "output": fn(item)} for item in ("Ab", "Cd", "Ef")]
            text_skills.text_skill(ctx, "learn", name="case test", examples=examples)
        skills = text_skills._read()
        skills["case test"]["active"]["fingerprint"] = "bad"
        text_skills._save(skills)
        first = skill_maintenance.run()
        self.assertEqual(first["programs"], {"checked": 1, "restored": 1, "unavailable": 0})
        self.assertEqual(text_skills._read()["case test"]["active"]["steps"], ["upper"])
        self.assertEqual(lab.report()["background"], first)
        self.assertEqual(skill_maintenance.run()["programs"]["restored"], 0)
        self.assertEqual(len(lab.report()["history"]), 1)
        self.assertNotIn("case test", skill_maintenance._path().read_text(encoding="utf-8"))
