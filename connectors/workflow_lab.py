"""Learn small local routing programs. A program can only suggest a packaged writing workflow."""
from __future__ import annotations

import ast
from collections import Counter
from functools import lru_cache
import hashlib
import itertools
import json
import os
from pathlib import Path
import re
import threading
import time

from . import clawhub_catalog as catalog, settings, tools
from .workflow_examples import DEVELOPMENT, HOLDOUT, TRAINING

TARGETS = frozenset(("meeting_minutes", "cornell_notes", "rank_tasks", "weekly_review"))
WIDTHS = (3, 2)
INTERVAL = 24 * 3600
HISTORY = 12
_lock = threading.RLock()
_ledger_cache = None
_next_check = None


def _path():
    return Path(settings.HOME) / "workflow-lab.json"


def _release():
    return os.environ.get("NEWAL_PACKAGED_BUILD", "source")


def _words(text):
    words = re.findall(r"[^\W_]+", catalog._without_marks(text[:2000]).casefold())
    return words[:160]


def _phrases(words, width):
    return {" ".join(words[i:i + width]) for i in range(len(words) - width + 1)}


@lru_cache(maxsize=len(WIDTHS))
def _compile(width):
    """Compile repeated labeled phrases into exact-match instructions with a fixed action set."""
    counts = {}
    for label in sorted(TARGETS):
        counts[label] = Counter()
        for example in TRAINING[label]:
            counts[label].update(_phrases(_words(example), width))
    rules = []
    for label, counter in counts.items():
        for phrase, frequency in sorted(counter.items()):
            if frequency >= 2 and not any(phrase in other for name, other in counts.items() if name != label):
                rules.append((phrase, label))
    return tuple(rules)


def _digest(rules):
    return hashlib.sha256(json.dumps(rules, ensure_ascii=False, separators=(",", ":")).encode()).hexdigest()


def _program(rules):
    return {"instructions": [list(row) for row in rules], "sha256": _digest(rules)}


def _rules(program):
    if not isinstance(program, dict):
        return ()
    # Only byte-for-byte output of this release's compiler can be interpreted. Disk data cannot add an opcode.
    for width in WIDTHS:
        rules = _compile(width)
        if rules and program == _program(rules):
            return rules
    return ()


def _match(text, rules, blocked=()):
    words = _words(text)
    if not words or set(words).intersection(("don't", "don", "not", "never", "بدون", "لا", "بدل")):
        return "", ()
    phrases = _phrases(words, 2) | _phrases(words, 3)
    hits = [(phrase, label) for phrase, label in rules if phrase in phrases and phrase not in blocked]
    labels = {label for _, label in hits}
    if len(labels) != 1:
        return "", ()
    return hits[0][1], tuple(phrase for phrase, _ in hits)


def _base(text):
    clean = catalog._without_marks(text)
    matches = [name for name, spec in catalog.WORKFLOWS.items() if spec.trigger.search(clean)]
    return matches[0] if len(matches) == 1 else ("multiple" if matches else "")


def _bench(cases, rules, blocked=()):
    correct = baseline = broken = 0
    for text, expected in cases:
        base = _base(text)
        result = base or _match(text, rules, blocked)[0]
        baseline += base == expected
        correct += result == expected
        broken += base == expected and result != expected
    return {"baseline": baseline, "passed": correct, "total": len(cases), "regressions": broken}


def _load():
    global _ledger_cache
    path = _path()
    try:
        stat = path.stat()
        key = (path, stat.st_mtime_ns, stat.st_size)
        if _ledger_cache and _ledger_cache[0] == key:
            return _ledger_cache[1]
        if stat.st_size > 64000:
            return {}
        data = json.loads(path.read_text(encoding="utf-8"))
        if not isinstance(data, dict) or data.get("schema") != 1:
            return {}
    except (OSError, ValueError, UnicodeError):
        return {}
    _ledger_cache = key, data
    return data


def _save(data):
    from .evolution import save
    global _ledger_cache
    save(_path(), data)
    _ledger_cache = None


def _blocked(data):
    counts = data.get("disagreements", {})
    return {p for p, n in counts.items() if type(n) is int and n >= 2} if isinstance(counts, dict) else set()


def suggested(text):
    if os.environ.get("NEWAL_WORKFLOW_ENGINE") != "1":
        return ""
    with _lock:
        run_due()
        data = _load()
        if data.get("build") != _release():
            return ""
        return _match(text, _rules(data.get("active")), _blocked(data))[0]


def _qualified(result):
    return result["passed"] > result["baseline"] and result["regressions"] == 0


def _experiment():
    with _lock:
        data = _load()
        started = time.monotonic()
        blocked = _blocked(data)
        trials = []
        for width in WIDTHS:
            rules = _compile(width)
            trials.append((rules, _bench(DEVELOPMENT, rules, blocked)))
        eligible = [(rules, score) for rules, score in trials if _qualified(score)]
        winner = max(eligible, key=lambda entry: (entry[1]["passed"], -len(entry[0])))[0] if eligible else ()
        holdout = _bench(HOLDOUT, winner, blocked)
        previous = _rules(data.get("active"))
        if winner and _qualified(holdout):
            rules = winner
            decision = "retained" if rules == previous else "adopted"
        else:
            rules = previous if previous and _qualified(_bench(HOLDOUT, previous, blocked)) else ()
            decision = "retained" if rules else ("rolled_back" if data.get("active") else "baseline")
        summary = {
            "build": _release(), "at": int(time.time()), "decision": decision,
            "development": [{"phrase_words": w, **score} for w, (_, score) in zip(WIDTHS, trials)],
            "holdout": holdout, "active_benchmark": _bench(HOLDOUT, rules, blocked),
            "duration_ms": round((time.monotonic() - started) * 1000, 2),
        }
        history = data.get("history", [])
        history = history[-(HISTORY - 1):] if isinstance(history, list) else []
        _save(dict(data, schema=1, build=_release(), active=_program(rules) if rules else {}, history=history + [summary]))
        return summary


def run_due():
    """At most one cycle per day and build, including concurrent chat and settings requests."""
    global _next_check
    with _lock:
        identity = (_path(), _release())
        now = time.time()
        if _next_check and _next_check[:2] == identity and 0 < _next_check[2] - now <= INTERVAL:
            return
        data = _load()
        history = data.get("history") or []
        last = history[-1] if isinstance(history, list) and history and isinstance(history[-1], dict) else {}
        at = last.get("at")
        valid = not data.get("active") or bool(_rules(data["active"]))
        if not (valid and data.get("build") == _release() and type(at) in (float, int) and 0 <= now - at < INTERVAL):
            last = _experiment()
        _next_check = (*identity, last["at"] + INTERVAL)


def start():
    """Keep the daily check running for the lifetime of the Android engine service."""
    stop = threading.Event()

    def work():
        while not stop.is_set():
            try:
                run_due()
                with _lock:
                    delay = max(1, min(INTERVAL, _next_check[2] - time.time()))
            except (OSError, ValueError):
                delay = 3600
            stop.wait(delay)

    threading.Thread(target=work, name="workflow-development", daemon=True).start()
    return stop


def observe(agent):
    """Compare a learned suggestion to an actually loaded skill. Save only public phrases and opaque vote IDs."""
    memory = getattr(agent, "memory", None)
    if os.environ.get("NEWAL_WORKFLOW_ENGINE") != "1" or not getattr(memory, "enabled", False):
        return
    events = getattr(getattr(agent, "session", None), "events", ()) or ()
    start = next((i for i in range(len(events) - 1, -1, -1)
                  if events[i].get("type") == "turn_start" and not events[i].get("sub")), None)
    if start is None:
        return
    request = str(events[start].get("text") or "")
    if not request or _base(request):
        return
    selected, completed = {}, set()
    for event in itertools.islice(events, start + 1, None):
        if event.get("sub"):
            continue
        if event.get("type") == "tool_start" and event.get("name") == "clawhub_workflow":
            label = (event.get("args") or {}).get("skill_id")
            label = catalog.BY_SOURCE.get(label, label) if isinstance(label, str) else None
            if label in TARGETS:
                selected[event.get("id")] = label
        if event.get("type") == "tool_end" and event.get("ok") and not event.get("denied"):
            completed.add(event.get("id"))
    seen = {label for call, label in selected.items() if call and call in completed}
    if len(seen) != 1:
        return
    with _lock:
        data = _load()
        if data.get("build") != _release():
            return
        predicted, hits = _match(request, _rules(data.get("active")), _blocked(data))
        if not predicted:
            return
        session_id = str(getattr(agent.session, "id", ""))
        if not session_id:
            return
        fingerprint = hashlib.sha256((session_id + "/" + str(start)).encode()).hexdigest()[:24]
        recent = data.get("recent_votes", [])
        if fingerprint in recent:
            return
        disagreements = dict(data.get("disagreements", {}))
        if predicted not in seen:
            for phrase in hits:
                disagreements[phrase] = min(2, disagreements.get(phrase, 0) + 1)
        _save(dict(data, disagreements=disagreements, recent_votes=(recent + [fingerprint])[-32:],
                   comparisons=min(1000000, int(data.get("comparisons", 0)) + 1)))


def report():
    with _lock:
        run_due()
        data = _load()
        rules = _rules(data.get("active"))
        blocked = _blocked(data)
        return {"scope": "local writing-workflow selection", "build": _release(),
                "instructions": [{"when": phrase, "suggest": name} for phrase, name in rules if phrase not in blocked],
                "paused_phrases": sorted(blocked), "live_comparisons": data.get("comparisons", 0),
                "history": data.get("history", []), "interval_hours": INTERVAL // 3600}


def source_inventory():
    root = Path(__file__).resolve().parent
    result = {}
    for name in ("assistant", "clawhub_catalog", "workflow_lab", "workflow_examples", "text_skills", "own_browser", "assistant_memory"):
        with (root / (name + ".py")).open(encoding="utf-8") as handle:
            source = handle.read(256001)
        if len(source) > 256000:
            result[name] = {"status": "size_limit"}
            continue
        tree = ast.parse(source)
        result[name] = {"lines": len(source.splitlines()), "functions": sum(isinstance(n, (ast.FunctionDef, ast.AsyncFunctionDef)) for n in ast.walk(tree)),
                        "classes": sum(isinstance(n, ast.ClassDef) for n in ast.walk(tree))}
    return result


@tools.tool("self_development", "Inspect the installed assistant's local self-improvement cycle, benchmark and learned "
            "workflow rules. Use action=source to analyze its packaged modules. Returns measured facts for this build.",
            {"action": {"type": "string", "enum": ["report", "source"]}}, [], "read")
def inspect_lab(ctx, action="report"):
    if action not in ("report", "source"):
        raise tools.ToolError("Choose report or source")
    result = report()
    if action == "source":
        result["source"] = source_inventory()
    return json.dumps(result, ensure_ascii=False), {"build": result["build"], "scope": result["scope"]}
