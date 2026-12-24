"""Literal, local chat requests. Open-ended prompts still follow the usual model loop."""
import json
import os
import re
import uuid

from . import providers


_CHART = re.compile(r"(bar chart|line chart|رسم أعمدة|رسم خطي)\s*[:：]\s*(.+)", re.IGNORECASE)
_SKILL = re.compile(r"(run skill|شغّل مهارة|شغل مهارة|طبّق مهارتي|طبق مهارتي)\s*[:：]\s*(.+)",
                    re.IGNORECASE)
_FILES = "\n\nFiles attached to this message (open them with file_read):\n"
_GUIDE = re.compile(r"(ClawHub guide|دليل ClawHub)\s*[:：]\s*([A-Za-z0-9_-]{1,100}/[A-Za-z0-9_-]{1,100})", re.I)


def parse(text):
    if not isinstance(text, str) or _FILES in text:
        return None
    query = text.strip().rstrip("؟?.!").strip().casefold()
    if query in {"تقرير التطوير الذاتي", "افحص نفسك", "ما الذي تعلمته", "ماذا تعلمت", "ماذا تعلّمت",
                 "self-development report", "what did you learn", "check yourself"}:
        return "self_development", {"action": "report"}, bool(re.search(r"[ء-ي]", query))
    header, newline, body = text.lstrip().partition("\n")
    if not newline:
        return None
    guide = _GUIDE.fullmatch(header.strip())
    if guide:
        return "clawhub_text", {"skill_id": guide[2], "task": body}, guide[1].startswith("دليل")
    chart = _CHART.fullmatch(header.strip())
    if chart:
        kind = "line" if chart[1].lower() in ("line chart", "رسم خطي") else "bar"
        return "data_chart", {"title": chart[2], "kind": kind, "table": body}, chart[1].startswith("رسم")
    skill = _SKILL.fullmatch(header.strip())
    if skill:
        from . import text_skills, tools
        try:
            name = text_skills._name(skill[2])
        except tools.ToolError:
            return None
        return "text_skill", {"name": name, "action": "run", "text": body}, skill[1].lower() != "run skill"
    return None


def on_phone(text):
    if os.environ.get("NEWAL_WORKFLOW_ENGINE") != "1":
        return None
    command = parse(text)
    if not command:
        return None
    from . import lean
    return command if lean.assistant() else None


def _simple_turn(agent, images):
    hooks = agent.cfg.get("hooks") or {}
    return (not images and not agent.depth and not agent.session.goal and agent.persist
            and isinstance(hooks, dict) and not any(hooks.values()))


def prepare(agent, text, images):
    """Resolve only the allowed built-in. Connector discovery and provider startup are unrelated to a local turn."""
    if not _simple_turn(agent, images):
        return None
    session = agent.session
    command = on_phone(text)
    if command is None:
        return None
    name = command[0]
    if name not in agent.tool_names():
        return None
    if name not in session.tool_names:
        session.tool_names.append(name)
    return command


def _attribution(meta, ar):
    return ("استخدمت دليل " if ar else "Used guide ") + meta["source"] + " · " + meta["version"]


def finish_guide(agent, ctx, calls, text, images):
    """A successful guide already rendered the answer. End a standalone drafting turn with its source."""
    if len(calls) != 1 or calls[0]["name"] != "clawhub_text":
        return None
    if (os.environ.get("NEWAL_WORKFLOW_ENGINE") != "1" or ctx.changed or ctx.cancel.is_set()
            or not _simple_turn(agent, images) or _FILES in text):
        return None
    from . import lean
    if not lean.assistant():
        return None
    receipt = None
    for event in reversed(agent.session.events):
        if event.get("sub"):
            continue
        if event.get("type") == "turn_start":
            break
        if event.get("type") == "tool_start" and event.get("name") not in (
                "clawhub_text", "clawhub_search", "clawhub_browse", "clawhub_workflow"):
            return None
        if (event.get("type") == "tool_end" and event.get("name") == "clawhub_text"
                and event.get("id") == calls[0]["id"] and receipt is None):
            receipt = event
    if not receipt or not receipt.get("ok") or receipt.get("denied"):
        return None
    meta = receipt.get("meta") or {}
    if not all(isinstance(meta.get(key), str) and meta[key] for key in ("source", "version", "draft")):
        return None
    answer = _attribution(meta, bool(re.search(r"[\u0621-\u064a]", text)))
    agent.session.add({"role": "assistant", "content": answer})
    agent.emit({"type": "assistant", "text": answer, "final": True, "literal": True, "guide": True})
    return answer


def _development_answer(metrics, ar):
    if not metrics or not isinstance(metrics.get("passed"), int) or not metrics.get("total"):
        return "لا توجد نتيجة اختبار محلية حتى الآن." if ar else "No local benchmark result is available yet."
    score = f'{metrics["passed"]}/{metrics["total"]}'
    baseline = f'{metrics["baseline"]}/{metrics["total"]}'
    examples = metrics["examples"]
    comparisons = metrics["comparisons"]
    if ar:
        return (f"في اختبار اختيار مهارات الكتابة، حققت القواعد الحالية {score} مقابل {baseline} للقواعد الأساسية. "
                f"عدد المقارنات من الاستخدام الفعلي {comparisons}، وعدد أمثلة التعلّم الشخصية {examples}.")
    return (f"On the writing skill selection benchmark, current rules scored {score} against a baseline of {baseline}. "
            f"Actual use produced {comparisons} comparisons and {examples} personal training examples.")


def execute(agent, ctx, command):
    name, args, ar = command
    session = agent.session
    # Dispatch through the engine's normal permission check, validation, cancellation and tool event stream.
    agent.step += 1
    cid = "local_" + uuid.uuid4().hex
    completion = providers.Completion()
    completion.tool_calls = [{"name": name, "id": cid, "arguments": json.dumps(args, ensure_ascii=False)}]
    session.add(completion.message())
    agent._run_tools(ctx, completion.tool_calls)
    if agent.cancel.is_set():
        raise providers.Cancelled()
    receipt = next((e for e in reversed(session.events) if e.get("id") == cid and e.get("type") == "tool_end"), {})
    result = session.messages[-1]["content"]
    if not receipt.get("ok") or receipt.get("denied"):
        answer = str(result).removeprefix("error: ") or ("تعذّر إكمال الطلب." if ar else "The request could not be completed.")
        if ar and name == "clawhub_text" and answer == "This version has no clean, warning-free scan":
            answer = "تعذّر التحقق من فحص خالٍ من التحذيرات لهذا الإصدار. اختر دليلًا آخر."
        session.add({"role": "assistant", "content": answer})
        agent.emit({"type": "error", "message": answer})
        return answer, "local_tool_failed"
    if name == "self_development":
        answer = _development_answer((receipt.get("meta") or {}).get("metrics"), ar)
    elif name == "data_chart":
        chart = receipt["meta"]["chart"]
        rows, series = len(chart["labels"]), len(chart["series"])
        answer = f"عدد الفئات {rows}، وعدد سلاسل البيانات {series}." if ar else f"{rows} categories, {series} data series."
    elif name == "clawhub_text":
        answer = _attribution(receipt["meta"], ar)
    else:
        answer = result if result else ("الناتج نص فارغ." if ar else "The result is an empty string.")
    session.add({"role": "assistant", "content": answer})
    agent.emit({"type": "assistant", "text": answer, "final": True,
                "literal": name in ("text_skill", "clawhub_text", "self_development"), "guide": name == "clawhub_text"})
    return answer, ""
