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


def prepare(agent, text, images):
    """Resolve only the allowed built-in. Connector discovery and provider startup are unrelated to a local turn."""
    session = agent.session
    if images or agent.depth or session.goal or not agent.persist:
        return None
    hooks = agent.cfg.get("hooks") or {}
    if not isinstance(hooks, dict) or any(hooks.values()):
        return None
    command = on_phone(text)
    if command is None:
        return None
    name = command[0]
    if name not in agent.tool_names():
        return None
    if name not in session.tool_names:
        session.tool_names.append(name)
    return command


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
        session.add({"role": "assistant", "content": answer})
        agent.emit({"type": "error", "message": answer})
        return answer, "local_tool_failed"
    if name == "data_chart":
        chart = receipt["meta"]["chart"]
        rows, series = len(chart["labels"]), len(chart["series"])
        answer = f"عدد الفئات {rows}، وعدد سلاسل البيانات {series}." if ar else f"{rows} categories, {series} data series."
    elif name == "clawhub_text":
        answer = ("استخدمت دليل " if ar else "Used guide ") + args["skill_id"] + " · " + receipt["meta"]["version"]
    else:
        answer = result if result else ("الناتج نص فارغ." if ar else "The result is an empty string.")
    session.add({"role": "assistant", "content": answer})
    agent.emit({"type": "assistant", "text": answer, "final": True, "literal": name == "text_skill"})
    return answer, ""
