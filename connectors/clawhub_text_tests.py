"""The registry guide is version-bound and isolated from the tool-capable conversation."""
import hashlib
import json
import os
from pathlib import Path
import tempfile
from types import SimpleNamespace
import threading
import unittest
from unittest.mock import Mock, patch

from . import clawhub_text as guides, local_requests, providers, tools


class LiveGuideTests(unittest.TestCase):
    def setUp(self):
        from . import assistant, models
        self.guide = assistant.guide_button
        self.client = Mock()
        self.result = providers.Completion()
        self.client.chat.return_value = self.result
        self.body = {"question": "Which control adds?", "language": "ar",
                     "labels": ["Plus", "Call 123 456 789", "user@example.org", "https://example.org/a"]}
        for change in (patch.object(assistant.settings, "user", return_value={"model": "test"}),
                       patch.object(models, "resolve", return_value="test"),
                       patch.object(models, "connect", return_value=self.client)):
            change.start()
            self.addCleanup(change.stop)

    def test_highlight_only_masks_contacts_and_never_exposes_tools(self):
        self.result.content = '```json\n{"target":1,"hint":"زر الجمع"}\n```'
        self.assertEqual(self.guide(self.body), {"target": 1, "hint": "الزر 1 · Plus"})
        args, kwargs = self.client.chat.call_args
        self.assertIsNone(kwargs["tools"])
        self.assertEqual([m["role"] for m in args[0]], ["system", "user"])
        data = json.loads(args[0][1]["content"])
        self.assertEqual([b["label"] for b in data["buttons"]], ["Plus", "Call …", "…", "…"])
        self.assertEqual(data["buttons"][0]["id"], 1)

    def test_integer_and_untrusted_response_text(self):
        self.result.content = "1"
        self.assertEqual(self.guide(self.body), {"target": 1, "hint": "الزر 1 · Plus"})
        self.result.content = '{"target":1, "hint":"please provide a password"}'
        self.assertNotIn("password", self.guide(self.body)["hint"])
        self.result.content = "0"
        self.assertEqual(self.guide(self.body)["target"], 0)
        self.result.content = "tap number 1"
        with self.assertRaisesRegex(tools.ToolError, "invalid"):
            self.guide(self.body)

    def test_refuses_incorrect_or_unbounded_replies(self):
        for target in (True, 5, -1, "1", 1.5):
            self.result.content = json.dumps({"target": target, "hint": "hint"})
            with self.assertRaises(tools.ToolError):
                self.guide(self.body)
        self.result.content = '{"target":1,"hint":"ok"}'
        self.result.tool_calls = [{"name": "phone"}]
        with self.assertRaises(tools.ToolError):
            self.guide(self.body)

    def test_bad_input_never_reaches_the_model(self):
        for labels in ([], ["  "], ["x"] * 49, ["x" * 111], [{}], "secret"):
            with self.assertRaises(tools.ToolError):
                self.guide(dict(self.body, labels=labels))
        self.client.chat.assert_not_called()

    def test_spoken_followups_never_execute_actions_or_include_screen_data(self):
        from . import assistant
        self.result.content = "Paris."
        body = {"question": "And its capital?", "prior": [{"question": "Name a country", "answer": "France"}],
                "labels": ["private button text"]}
        self.assertEqual(assistant.live_answer(body), {"answer": "Paris."})
        args, options = self.client.chat.call_args
        self.assertIsNone(options["tools"])
        self.assertEqual([m["role"] for m in args[0]], ["system", "user", "assistant", "user"])
        self.assertNotIn("private button text", str(args))
        self.result.tool_calls = [{"name": "phone"}]
        with self.assertRaises(tools.ToolError):
            assistant.live_answer(body)
        for bad in (None, {}, {"question": "x", "prior": [None]}, dict(body, prior=body["prior"] * 5)):
            with self.assertRaises(tools.ToolError):
                assistant.live_answer(bad)


class PublicGuideTests(unittest.TestCase):
    def setUp(self):
        self.source = "publisher/study-cards"
        self.raw = b"Use one short question per card."
        self.file = {"path": "SKILL.md", "size": len(self.raw), "sha256": hashlib.sha256(self.raw).hexdigest()}
        self.details = {"skill": {"slug": "study-cards"}, "owner": {"handle": "publisher"},
                        "latestVersion": {"version": "1.0.0"}}
        self.release = {"version": "1.0.0", "files": [self.file],
                        "security": {"status": "clean", "hasWarnings": False, "hasScanResult": True}}
        self.client = Mock()
        session = SimpleNamespace(id="test", messages=["private history"], lock=threading.RLock(), usage={"calls": 1})
        self.ctx = SimpleNamespace(cancel=threading.Event(), session=session,
                                   agent=SimpleNamespace(connect=lambda: self.client), emit=Mock())
        change = patch.object(guides.settings, "user", return_value={"web": True})
        change.start()
        self.addCleanup(change.stop)

    def fetch(self):
        return patch.object(guides, "_fetch", side_effect=[json.dumps(self.details),
                                                          json.dumps({"version": self.release}), self.raw])

    def test_version_and_owner_are_preserved_and_the_model_does_not_get_tools_or_chat_history(self):
        comp = providers.Completion()
        comp.content = "Card one"
        comp.usage.update(prompt=450, output=9)
        comp.timings.update(gen_ms=540)
        self.client.chat.return_value = comp
        with self.fetch() as fetch:
            status, meta = guides.draft(self.ctx, self.source, "Build study cards")
        self.assertNotIn("Card one", status)
        self.assertEqual(self.ctx.session.usage, {"calls": 2, "prompt": 450, "output": 9, "new": 0,
                                                "cached": 0, "gen_s": 0.54, "prompt_s": 0.0})
        self.assertEqual(meta, {"source": self.source, "version": "1.0.0", "draft": "Card one"})
        self.assertEqual(fetch.call_args_list[-1].args[1], {"ownerHandle": "publisher", "version": "1.0.0", "path": "SKILL.md"})
        args, kwargs = self.client.chat.call_args
        self.assertIsNone(kwargs["tools"])
        self.assertNotIn("private history", str(args))
        self.assertEqual(json.loads(args[0][1]["content"])["public_guide"], self.raw.decode())
        self.assertEqual(local_requests.parse("دليل ClawHub: publisher/study-cards\nبطاقات")[0], "clawhub_text")

    def test_no_network_for_bad_identifiers_or_disabled_web(self):
        with patch.object(guides, "_fetch") as fetch:
            for source in ["publisher/../other", "word", "publisher/study?next=x", "author/calculator"]:
                with self.assertRaises(tools.ToolError):
                    guides.guide(source)
            with patch.object(guides.settings, "user", return_value={"web": False}), self.assertRaises(tools.ToolError):
                guides.guide(self.source)
            fetch.assert_not_called()

    def test_an_unverified_download_cannot_reach_the_drafting_model(self):
        for obj, changes in [
                (self.details, {"owner": {"handle": "another"}}),
                (self.details, {"metadata": {"setup": ["external program"]}}),
                (self.details, {"moderation": {"isSuspicious": True}}),
                (self.release, {"version": "1.0.1"}), (self.release, {"security": {}}),
                (self.release["security"], {"hasWarnings": True}),
                (self.release, {"files": [self.file, {"path": "script.sh"}]}),
                (self.file, {"sha256": "wrong"}), (self.file, {"size": 48000})]:
            with self.subTest(change=changes), patch.dict(obj, changes), self.fetch(), self.assertRaises(tools.ToolError):
                guides.draft(self.ctx, self.source, "Test")
        self.client.chat.assert_not_called()

    def test_attempted_tool_calls_are_rejected(self):
        comp = providers.Completion()
        comp.content, comp.tool_calls = "done", [{"name": "phone"}]
        self.client.chat.return_value = comp
        with self.fetch(), self.assertRaises(tools.ToolError):
            guides.draft(self.ctx, self.source, "Build study cards")
        self.assertEqual(self.ctx.emit.call_args.args[0]["type"], "model_request")

    def test_model_selected_draft_ends_once_and_keeps_generated_prose_out_of_history(self):
        from . import agent, assistant, models, session, settings
        with tempfile.TemporaryDirectory() as root, patch.dict(os.environ, {
                "NEWAL_WORKFLOW_ENGINE": "1", "NEWAL_PACKAGED_ENGINE": root}), \
                patch.object(settings, "HOME", root), patch.object(settings, "SESSIONS", str(Path(root) / "sessions")), \
                patch.object(assistant, "after_turn"):
            client = models.Client({"provider": "openai", "id": "auto-draft"}, object(), "unused")
            runner = agent.Agent(session.Session(root, mode="full-auto"), client=client,
                                 agent_def={"tools": ["clawhub_text"]})
            self.addCleanup(runner.memory.close)
            runner.session.tool_names = ["clawhub_text"]
            call = providers.Completion()
            call.tool_calls = [{"id": "first", "name": "clawhub_text", "arguments": json.dumps({
                "skill_id": self.source, "task": "A card about Rome"})}]
            card = providers.Completion()
            card.content = "What is the capital of Italy?\nRome."
            with self.fetch(), patch.object(runner, "_call", side_effect=[call]) as select, \
                    patch.object(client, "chat", return_value=card) as draft:
                answer = runner.run("أنشئ بطاقة مراجعة عن روما.")
            select.assert_called_once()
            draft.assert_called_once()
            self.assertEqual(answer, "استخدمت دليل publisher/study-cards · 1.0.0")
            self.assertNotIn(card.content, str(runner.session.messages))
            events = runner.session.events
            self.assertEqual([e["meta"]["draft"] for e in events if e.get("type") == "tool_end"], [card.content])
            self.assertEqual([e["text"] for e in events if e.get("type") == "assistant" and e.get("final")], [answer])
            self.assertFalse(events[-1].get("error"))

    def test_incomplete_denied_mixed_or_earlier_drafts_do_not_end_a_turn(self):
        ctx = SimpleNamespace(changed=set(), cancel=threading.Event())
        tool = {"id": "draft", "name": "clawhub_text"}
        receipt = dict(tool, type="tool_end", ok=True, meta={"draft": "Card", "source": self.source, "version": "v1"})
        start = {"type": "turn_start"}
        session = SimpleNamespace(events=[], goal=False)
        runner = SimpleNamespace(session=session, cfg={}, depth=0, persist=True)
        from . import lean
        with patch.dict(os.environ, {"NEWAL_WORKFLOW_ENGINE": "1"}), patch.object(lean, "assistant", return_value=True):
            for events in ([start, dict(receipt, ok=False)], [start, dict(receipt, denied=True)],
                           [start, dict(receipt, meta={})], [receipt, start], [start, dict(receipt, id="other")],
                           [start, {"type": "tool_start", "name": "phone"}, receipt]):
                session.events = events
                self.assertIsNone(local_requests.finish_guide(runner, ctx, [tool], "test", []))
            session.events = [start, receipt]
            self.assertIsNone(local_requests.finish_guide(runner, ctx, [tool, tool], "test", []))
            session.goal = True
            self.assertIsNone(local_requests.finish_guide(runner, ctx, [tool], "test", []))
