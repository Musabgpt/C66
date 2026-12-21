"""The registry guide is version-bound and isolated from the tool-capable conversation."""
import hashlib
import json
from types import SimpleNamespace
import threading
import unittest
from unittest.mock import Mock, patch

from . import clawhub_text as guides, local_requests, providers, tools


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
