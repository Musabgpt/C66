"""Daily checks run by the signed Android host even when the chat service is stopped."""
from contextlib import contextmanager
import json
import os
from pathlib import Path
import time

from . import settings


@contextmanager
def exclusive(name):
    """Serialize each read-modify-replace with the other Android interpreter. Threads use their own RLocks."""
    if os.name != "posix":
        yield
        return
    import fcntl
    path = Path(settings.HOME) / (name + ".lock")
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("a+b") as handle:
        fcntl.flock(handle, fcntl.LOCK_EX)
        yield


def _path():
    return Path(settings.HOME) / "skill-maintenance.json"


def last_run():
    try:
        if _path().stat().st_size > 4096:
            return {}
        data = json.loads(_path().read_text(encoding="utf-8"))
        return data if isinstance(data, dict) and data.get("schema") == 1 else {}
    except (OSError, ValueError):
        return {}


def run():
    from . import tools, workflow_lab, text_skills
    from .evolution import save
    started = time.monotonic()
    workflow_lab.run_due()
    inspection = workflow_lab.verify_active()
    try:
        repair = text_skills.check_all()
    except tools.ToolError:
        # Keep an unreadable library intact. Other checks still get their own receipt.
        repair = {"library_error": True}
    result = {"schema": 1, "at": int(time.time()), "build": workflow_lab._release(),
              "routing": inspection, "programs": repair, "duration_ms": round(1000 * (time.monotonic() - started), 2)}
    save(_path(), result)
    return result


if __name__ == "__main__":
    if os.environ.get("NEWAL_WORKFLOW_ENGINE") != "1" or not os.environ.get("NEWAL_PACKAGED_ENGINE"):
        raise SystemExit("Android packaged engine required")
    if os.environ.get("NEWAL_DISABLE_AUTOMATION") != "1":
        run()
