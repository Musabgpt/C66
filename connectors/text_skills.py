"""Synthesize and replay bounded text transformations. Programs have no file, network or device operations."""
import hashlib
import itertools
import json
from pathlib import Path
import re
import threading
import unicodedata

from . import settings, tools
from .skill_maintenance import exclusive

_lock = threading.RLock()
MAX_SKILLS = 24
MAX_STEPS = 3
MAX_CHARS = 12000
MAX_LINES = 256
_bullet = re.compile(r"^\s*(?:[-*•]|[0-9٠-٩]+[.)])\s+")
_probe = "  زيتون  \n• Lemon\n\n• Lemon\n3. تمر\na\nA\nStraße"


def _apply(step, rows):
    if step == "trim":
        return [line.strip() for line in rows]
    if step == "drop_blank":
        return [line for line in rows if line.strip()]
    if step == "unbullet":
        return [_bullet.sub("", line, count=1) for line in rows]
    if step == "unique":
        return list(dict.fromkeys(rows))
    if step == "sort":
        return sorted(rows, key=str.casefold)
    if step == "lower":
        return [line.lower() for line in rows]
    if step == "upper":
        return [line.upper() for line in rows]
    if step == "number":
        return [f"{i}. {line}" for i, line in enumerate(rows, 1)]
    raise tools.ToolError("Unknown text instruction")


# These reference outputs ship with the host, separate from the examples used to generate each program.
_fixture = [" B ", "• شمس", "", "a", "a", "2. Z"]
_expected = {
    "trim": ["B", "• شمس", "", "a", "a", "2. Z"],
    "drop_blank": [" B ", "• شمس", "a", "a", "2. Z"],
    "unbullet": [" B ", "شمس", "", "a", "a", "Z"],
    "unique": [" B ", "• شمس", "", "a", "2. Z"],
    "sort": ["", " B ", "2. Z", "a", "a", "• شمس"],
    "lower": [" b ", "• شمس", "", "a", "a", "2. z"],
    "upper": [" B ", "• شمس", "", "A", "A", "2. Z"],
    "number": ["1.  B ", "2. • شمس", "3. ", "4. a", "5. a", "6. 2. Z"],
}


def _run(steps, text):
    rows = text.splitlines()
    for step in steps:
        rows = _apply(step, rows)
    return "\n".join(rows)


def _fingerprint(steps):
    payload = json.dumps([steps, _run(steps, _probe)], ensure_ascii=False)
    return hashlib.sha256(payload.encode()).hexdigest()


def _valid(version):
    if not isinstance(version, dict):
        return False
    steps = version.get("steps")
    return (isinstance(steps, list) and 0 < len(steps) <= MAX_STEPS
            and all(isinstance(s, str) and s in _expected for s in steps)
            and len(set(steps)) == len(steps)
            and all(_apply(step, _fixture) == _expected[step] for step in steps)
            and version.get("fingerprint") == _fingerprint(steps))


def _name(raw):
    if not isinstance(raw, str):
        raise tools.ToolError("Name the reusable text skill")
    name = " ".join(unicodedata.normalize("NFC", raw).strip().split()).casefold()
    if not 2 <= len(name) <= 48 or not all(c.isalpha() or c.isdigit() or c in " -" for c in name) or not any(c.isalpha() for c in name):
        raise tools.ToolError("Use a short skill name made of letters, digits, spaces or hyphens")
    return name


def _text(value, chars, lines):
    if not isinstance(value, str) or len(value) > chars or len(value.splitlines()) > lines or "\0" in value:
        raise tools.ToolError(f"Text must fit within {chars} characters and {lines} lines")
    return value.replace("\r\n", "\n").replace("\r", "\n")


def _train(examples):
    if not isinstance(examples, list) or not 3 <= len(examples) <= 6:
        raise tools.ToolError("Supply 3 to 6 distinct input/output examples. The last checks generalization.")
    pairs = []
    for example in examples:
        if not isinstance(example, dict):
            raise tools.ToolError("Each example needs input and output strings")
        pairs.append((_text(example.get("input"), 512, 24), _text(example.get("output"), 1536, 24)))
    if len({source for source, _ in pairs}) != len(pairs):
        raise tools.ToolError("Use distinct inputs, including the held-out example")
    fitting, holdout = pairs[:-1], pairs[-1]
    if all(a == b for a, b in fitting):
        raise tools.ToolError("Show a change in at least one training example")
    tried = 0
    for depth in range(1, MAX_STEPS + 1):
        for steps in itertools.permutations(_expected, depth):
            tried += 1
            if not all(_run(steps, a) == b for a, b in fitting):
                continue
            # Choose from the fitting examples alone. A failed independent example cannot be used for tuning.
            if _run(steps, holdout[0]) != holdout[1]:
                raise tools.ToolError("The simplest fitting program failed the held-out example. The saved skill was preserved.")
            version = {"steps": list(steps), "fingerprint": _fingerprint(steps)}
            if not _valid(version):
                raise tools.ToolError("An independent host check failed")
            return version, {"candidates_tried": tried, "training_examples": len(fitting), "held_out": 1,
                             "host_checks": len(steps)}
    raise tools.ToolError("No supported text program fits these examples within three instructions")


def _path():
    return Path(settings.HOME) / "text-skills.json"


def _read():
    path = _path()
    try:
        if path.stat().st_size > 64000:
            raise tools.ToolError("The saved text skill library exceeds its size limit")
        data = json.loads(path.read_text(encoding="utf-8"))
    except FileNotFoundError:
        return {}
    except (ValueError, OSError) as exc:
        raise tools.ToolError("The text skill library could not be read") from exc
    if not isinstance(data, dict) or data.get("schema") != 1 or not isinstance(data.get("skills"), dict):
        raise tools.ToolError("Invalid text skill library")
    skills = data["skills"]
    if len(skills) > MAX_SKILLS or any(_name(key) != key or not isinstance(value, dict) for key, value in skills.items()):
        raise tools.ToolError("Invalid saved text skills")
    return skills


def _save(skills):
    from .evolution import save
    save(_path(), {"schema": 1, "skills": skills})


def _active(skill):
    if not isinstance(skill, dict):
        return None
    for slot in ("active", "previous"):
        if _valid(skill.get(slot)):
            return skill[slot]
    return None


def check_all():
    """Replay host checks on every program and proactively recover the last verified revision."""
    with _lock, exclusive("text-skills"):
        skills = _read()
        restored = unavailable = 0
        for name, entry in skills.items():
            current = _active(entry)
            if not current:
                unavailable += 1
            elif current != entry.get("active"):
                skills[name] = {"active": current, "previous": None, "recovery": "background host checks"}
                restored += 1
        if restored:
            _save(skills)
        return {"checked": len(skills), "restored": restored, "unavailable": unavailable}


def library():
    with _lock:
        skills = _read()
        return [{"name": key, "ready": bool(_active(skills[key]))} for key in sorted(skills)]


def task_note(text, memory):
    if not getattr(memory, "enabled", False):
        return ""
    try:
        with _lock:
            skills = _read()
    except tools.ToolError:
        return ""
    words = unicodedata.normalize("NFC", str(text)[:2000]).casefold()
    names = [name for name in skills if re.search(r"(?<!\w)" + re.escape(name) + r"(?!\w)", words)]
    return ("Named local text skills mentioned in this request: " + json.dumps(names, ensure_ascii=False)
            + ". Use text_skill(action=run) when the user asks to apply one.") if names else ""


@tools.tool("text_skill", "Learn, run, list or forget reusable local text transforms. Learn by examples for a "
            "requested reusable skill. Synthesize synthetic examples when the transformation is clear. Each program "
            "can compose trimming, removing blanks or bullets, deduplicating, sorting, lower/upper casing and numbering lines.",
            {"action": {"type": "string", "enum": ["learn", "run", "list", "forget"]},
             "name": tools._s("Short name given to the skill"), "text": tools._s("Input to transform when running"),
             "examples": {"type": "array", "items": {"type": "object", "properties": {
                 "input": {"type": "string"}, "output": {"type": "string"}}, "required": ["input", "output"]},
                 "description": "3–6 distinct cases. Last is held out."}},
            ["action"], "meta")
def text_skill(ctx, action, name="", text="", examples=None):
    if action not in ("learn", "run", "list", "forget"):
        raise tools.ToolError("Unknown text skill action")
    if action != "forget" and not getattr(getattr(getattr(ctx, "agent", None), "memory", None), "enabled", False):
        raise tools.ToolError("Persistent memory is disabled for text skills")
    name = _name(name) if action != "list" else ""
    if action == "list":
        rows = library()
        return json.dumps(rows, ensure_ascii=False), {"count": len(rows)}
    with _lock, exclusive("text-skills"):
        skills = _read()
        entry = skills.get(name, {})
        if action == "forget":
            removed = name in skills
            if removed:
                del skills[name]
                _save(skills)
            return json.dumps({"name": name, "removed": removed}, ensure_ascii=False), {"removed": removed}
        current = _active(entry)
        if action == "run":
            if not current:
                raise tools.ToolError("No verified version of this text skill is available")
            result = _run(current["steps"], _text(text, MAX_CHARS, MAX_LINES))
            restored = current != entry.get("active")
            if restored:
                skills[name] = {"active": current, "previous": None, "recovery": "restored verified program"}
                _save(skills)
            return result, {"name": name, "steps": current["steps"], "restored_previous": restored}
        if name not in skills and len(skills) >= MAX_SKILLS:
            raise tools.ToolError("Text skill library is full")
        version, checks = _train(examples)
        if version != entry.get("active"):
            skills[name] = {"active": version, "previous": current, "checks": checks}
            _save(skills)
        return json.dumps({"name": name, "steps": version["steps"], **checks}, ensure_ascii=False), {"verified": True, "name": name}
