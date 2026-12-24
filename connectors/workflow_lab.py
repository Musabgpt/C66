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
import secrets
import threading
import time

from . import clawhub_catalog as catalog, settings, skill_maintenance, tools
from .workflow_examples import DEVELOPMENT, HOLDOUT, TRAINING

TARGETS = frozenset(("meeting_minutes", "cornell_notes", "rank_tasks", "weekly_review",
                     "travel_packing", "weekly_meals", "proofread_draft", "explain_simply"))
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


def _negative(words):
    return bool(set(words).intersection(("don't", "don", "not", "never", "بدون", "لا", "بدل")))


def _match(text, rules, blocked=()):
    words = _words(text)
    if not words or _negative(words):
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
        key = (path, stat.st_ino, stat.st_mtime_ns, stat.st_size)
        if _ledger_cache and _ledger_cache[0] == key:
            return _ledger_cache[1]
        if stat.st_size > 64000:
            return {}
        data = json.loads(path.read_text(encoding="utf-8"))
        if not isinstance(data, dict) or data.get("schema") != 1:
            return {}
        if not _valid_replay(data):
            for field in ("replay", "salt", "personal"):
                data.pop(field, None)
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


def _features(text, salt):
    """Bounded local feature vector. Keep neither input sentences nor reversible token dictionaries."""
    words = _words(text)
    if not 3 <= len(words) <= 80 or _negative(words) or "://" in text or "@" in text:
        return {}
    def feature(value):
        return hashlib.blake2b(value.encode(), key=salt.encode(), digest_size=10).hexdigest()

    result = {"example": feature(" ".join(words))}
    for width in WIDTHS:
        phrases = [" ".join(words[i:i + width]) for i in range(min(12, len(words) - width + 1))]
        result[str(width)] = sorted({feature(p) for p in phrases if all(w.isalpha() for w in p.split())})
    return result


def _valid_replay(data):
    rows, model = data.get("replay", []), data.get("personal", {})
    if not rows and not model:
        return rows == [] and model == {}
    if not isinstance(rows, list) or not 1 <= len(rows) <= 32 or not isinstance(model, dict):
        return False
    token = re.compile(r"[0-9a-f]{20}").fullmatch
    if not isinstance(data.get("salt"), str) or not re.fullmatch(r"[0-9a-f]{24}", data["salt"]):
        return False
    for row in rows:
        if not isinstance(row, dict) or not isinstance(row.get("label"), str) or row["label"] not in TARGETS:
            return False
        if not isinstance(row.get("example"), str) or not token(row["example"]):
            return False
        for width in WIDTHS:
            values = row.get(str(width))
            if not isinstance(values, list) or len(values) > 12 or not all(isinstance(v, str) and token(v) for v in values):
                return False
    if not model:
        return True
    weights = model.get("weights")
    return (model.get("width") in WIDTHS and isinstance(weights, dict) and len(weights) <= 32
            and all(token(k) and isinstance(v, str) and v in TARGETS for k, v in weights.items()))


def _predict(features, model):
    labels = {label for token in features.get(str(model.get("width")), [])
              if (label := model.get("weights", {}).get(token)) in TARGETS}
    return next(iter(labels)) if len(labels) == 1 else ""


def _learn_from_replay(data):
    """Select a phrase length on the fitting rows, then test it on the newest unseen row of each class."""
    rows = data.get("replay", [])
    if not rows:
        return {}
    latest = {r["label"]: r["example"] for r in rows}
    fit = [r for r in rows if r["example"] != latest[r["label"]]]
    check = [r for r in rows if r["example"] == latest[r["label"]]]
    candidates = []
    for width in WIDTHS:
        counts = {label: Counter(token for row in fit if row["label"] == label for token in row[str(width)])
                  for label in TARGETS}
        weights = {}
        for label in sorted(TARGETS):
            for token, count in counts[label].most_common(8):
                if count >= 2 and all(token not in counts[other] for other in TARGETS if other != label):
                    weights[token] = label
        # Stay within the persistent model limit even when several tasks have many matching phrases.
        if len(weights) > 32:
            ranked = sorted(weights, key=lambda k: (-counts[weights[k]][k], k))
            weights = {key: weights[key] for key in ranked[:32]}
        model = {"width": width, "weights": weights}
        predictions = [_predict(row, model) for row in fit]
        if weights and all(not guess or guess == row["label"] for guess, row in zip(predictions, fit)):
            candidates.append((sum(bool(v) for v in predictions), width, model))
    if not candidates:
        return {}
    model = max(candidates, key=lambda x: (x[0], x[1]))[2]
    matched = 0
    for row in check:
        prediction = _predict(row, model)
        if prediction and prediction != row["label"]:
            return {}
        if row["label"] in model["weights"].values():
            if not prediction:
                return {}
            matched += 1
    for text, expected in HOLDOUT:
        prediction = _predict(_features(text, data["salt"]), model)
        if prediction and prediction != expected:
            return {}
    return dict(model, matched=matched, trained=len(fit))


def _observe_example(data, request, label):
    salt = data.get("salt") or secrets.token_hex(12)
    features = _features(request, salt)
    if not features:
        return
    rows = data.get("replay", [])
    repeated = next((row for row in rows if row["example"] == features["example"]), None)
    if repeated is not None:
        if repeated["label"] == label:
            return
        # A correction to the exact same request also invalidates the old prediction.
        rows = [row for row in rows if row["example"] != features["example"]]
    # A conflicting independent choice stops matching immediately, pending a fresh experiment.
    model = data.get("personal", {})
    previous = _predict(features, model)
    if previous == label and repeated is None:
        return
    if previous or repeated is not None:
        model = {}
    rows = rows[-31:] + [dict(features, label=label)]
    _save(dict(data, salt=salt, replay=rows, personal=model))


def suggested(text, memory=None):
    if os.environ.get("NEWAL_WORKFLOW_ENGINE") != "1":
        return ""
    with _lock:
        run_due()
        data = _load()
        if data.get("build") != _release():
            return ""
        fixed = _match(text, _rules(data.get("active")), _blocked(data))[0]
        if fixed or not getattr(memory, "enabled", False) or not data.get("personal"):
            return fixed
        return _predict(_features(text, data["salt"]), data["personal"])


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
        personal = _learn_from_replay(data)
        summary = {
            "build": _release(), "at": int(time.time()), "decision": decision,
            "development": [{"phrase_words": w, **score} for w, (_, score) in zip(WIDTHS, trials)],
            "holdout": holdout, "active_benchmark": _bench(HOLDOUT, rules, blocked),
            "duration_ms": round((time.monotonic() - started) * 1000, 2),
        }
        history = data.get("history", [])
        history = history[-(HISTORY - 1):] if isinstance(history, list) else []
        _save(dict(data, schema=1, build=_release(), personal=personal, active=_program(rules) if rules else {},
                   history=history + [summary]))
        return summary


def run_due():
    """At most one cycle per day and build, including concurrent chat and settings requests."""
    global _next_check
    with _lock:
        identity = (_path(), _release())
        now = time.time()
        if _next_check and _next_check[:2] == identity and 0 < _next_check[2] - now <= INTERVAL:
            return
        with skill_maintenance.exclusive("workflow-lab"):
            data = _load()
            history = data.get("history") or []
            last = history[-1] if isinstance(history, list) and history and isinstance(history[-1], dict) else {}
            at = last.get("at")
            valid = not data.get("active") or bool(_rules(data["active"]))
            if not (valid and data.get("build") == _release() and type(at) in (float, int) and 0 <= now - at < INTERVAL):
                last = _experiment()
            _next_check = (*identity, last["at"] + INTERVAL)


def verify_active():
    """Also exercise the current program if the daily training ran in the foreground already."""
    with _lock, skill_maintenance.exclusive("workflow-lab"):
        data = _load()
        rules = _rules(data.get("active"))
        score = _bench(HOLDOUT, rules, _blocked(data))
        if data.get("active") and (not rules or not _qualified(score)):
            score = _experiment()["active_benchmark"]
            data = _load()
        personal = _learn_from_replay(data)
        if personal != data.get("personal", {}):
            _save(dict(data, personal=personal))
        return score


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
    with _lock, skill_maintenance.exclusive("workflow-lab"):
        data = _load()
        if data.get("build") != _release():
            return
        predicted, hits = _match(request, _rules(data.get("active")), _blocked(data))
        if not predicted:
            if not _match(request, _rules(data.get("active")))[0]:
                _observe_example(data, request, next(iter(seen)))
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
        personal = data.get("personal") or {}
        return {"scope": "local writing-workflow selection", "build": _release(),
                "personal": {"examples": len(data.get("replay", [])), "features": len(personal.get("weights", {})),
                             "held_out_matches": personal.get("matched", 0)},
                "instructions": [{"when": phrase, "suggest": name} for phrase, name in rules if phrase not in blocked],
                "paused_phrases": sorted(blocked), "live_comparisons": data.get("comparisons", 0),
                "history": data.get("history", []), "interval_hours": INTERVAL // 3600,
                "background": skill_maintenance.last_run()}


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
    latest = (result["history"] or [{}])[-1]
    metrics = dict(latest.get("active_benchmark") or {})
    metrics.update(examples=result["personal"]["examples"], comparisons=result["live_comparisons"])
    return json.dumps(result, ensure_ascii=False), {"build": result["build"], "scope": result["scope"], "metrics": metrics}
