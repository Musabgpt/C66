"""Pinned local adaptations and discovery of public ClawHub identifiers."""
import json
import re
import unicodedata
from typing import NamedTuple
from urllib.parse import urlencode

from . import tools


class Workflow(NamedTuple):
    source: str
    version: str
    trigger: re.Pattern
    instructions: str
    provider: str = ""

    def attributed(self, text):
        return f"Installed ClawHub workflow {self.source} (version {self.version}).\n{text}"


# These on-device adaptations refer to the published versions below. The GitHub issue guide is independently written.
# The Second Read package additionally includes the MIT license reproduced at the end of this file.
WORKFLOWS = {
    "travel_packing": Workflow(
        "travel-skills/smart-packing-list", "1.0.19",
        re.compile(r"\b(?:packing (?:list|checklist)|what (?:should I|to) pack)\b"
                   r"|(?:قائمة (?:[أا]غراض السفر|السفر|ال[أا]متعة)|(?:ماذا|شو|[إا]يش) (?:[آا]خذ|[أا]حط) (?:معي|بالشنطة)"
                   r"|(?:شنطة|حقيبة) (?:ال)?(?:سفر|رحلة))", re.I),
        "Prepare a packing checklist for the stated place, duration, activities, travelers and baggage limits. "
        "Use the weather tool when destination and dates allow a forecast and the user wants weather-sensitive advice. "
        "Separate personal essentials, clothing quantities and activity-specific items. Mark items the traveler "
        "already packed, and update the same list when they tell you what is in the bag."),
    "rank_tasks": Workflow(
        "ysskrishna/prioritization", "2026.11.15",
        re.compile(r"\b(?:prioriti[sz]e (?:my |our |these )?(?:tasks|backlog)|rank (?:this |the )?backlog)\b"
                   r"|رتبي? (?:لي )?(?:(?:ال)?[أا]ولويات(?:ي|نا)?|مهامي|المهام حسب ال[أا]ولوية)|ب[أا]ي مهمة [أا]بد[أا]", re.I),
        "Rank the supplied work for the stated goal, time available and dependencies. Separate fixed deadlines "
        "from preferences. Use impact versus effort when only qualitative data is available. For an explicitly "
        "requested RICE score use reach times impact times confidence divided by effort, labeling missing inputs. "
        "Subtract the selected durations from the stated capacity to find the remaining time. Check that "
        "selected minutes plus remaining minutes equal the original budget. Give the priority and reasons "
        "in the user's requested format; include totals only when relevant."),
    "cornell_notes": Workflow(
        "goog/cornell-notes", "1.0.0",
        re.compile(r"\b(?:cornell (?:method|notes?)|(?:lecture|class) notes in two columns)\b"
                   r"|(?:ملاحظات|طريقة|أسلوب|نظام) كورنيل", re.I),
        "Organize the supplied lecture or reading into Cornell notes. Pair a cue or recall question with "
        "supporting notes from the source and finish with a short summary. Preserve significant terms and "
        "examples. If the user asks to save the notes use file_create with a descriptive supported filename. "
        "For a requested update to a saved note, read it before revising."),
    "github_repo_issues": Workflow(
        "steipete/github", "1.0.0",
        re.compile(r"\b(?:github issues|issues (?:on|in|for) (?:the )?(?:github|repository|repo))\b"
                   r"|(?:تذاكر|مشكلات|قضايا) (?:مستودع|المستودع|جيت هب|غيت هب)", re.I),
        "Use github_list_issues with the owner and repository from the request. If ambiguous, ask which "
        "repository to inspect. Use the requested state and labels, and skip entries with a pull_request field. "
        "Fetch further pages for the requested scope, including when a page contains only pull requests. "
        "Show issue numbers, titles, states and links. If the request only checks connection status, "
        "report that status without retrieving issues.", "github"),
    "drive_find_files": Workflow(
        "googleworkspace-bot/gws-drive", "1.0.13",
        re.compile(r"\b(?:google drive|find .* in my drive)\b|(?:جوجل درايف|غوغل درايف|ملفات درايف)", re.I),
        "Use drive_search on the linked Google Drive account to find matching accessible files. "
        "Exclude trashed files and request fields for id, name, mimeType, webViewLink and nextPageToken. "
        "Follow pagination for the requested scope. Return matching names and links. Read or export file content "
        "only if the user requested its contents. Describe the results as files visible to this connection.", "drive"),
    "gmail_triage": Workflow(
        "googleworkspace-bot/gws-gmail-triage", "1.0.12",
        re.compile(r"\b(?:triage (?:my )?(?:gmail|inbox)|unread (?:mail|emails?|messages? in gmail)|inbox summary)\b"
                   r"|(?:ملخص بريدي|لخص (?:لي )?بريدي|الرسائل غير المقروءة|البريد غير المقروء)", re.I),
        "Use gmail_search on the connected account. For an unread inbox summary use is:unread in:inbox "
        "and the user's search constraints. Read metadata for the matching messages with gmail_read and give "
        "the sender, subject and date. Keep the mailbox unchanged. Report an empty result only after a successful search.",
        "gmail"),
    "calendar_agenda": Workflow(
        "googleworkspace-bot/gws-calendar-agenda", "1.0.13",
        re.compile(r"\b(?:google calendar|calendar agenda|upcoming appointments|what.s on my calendar)\b"
                   r"|(?:مواعيدي القادمة|جدول مواعيدي|تقويم جوجل|تقويم غوغل)", re.I),
        "Use calendar_list for the user's requested calendar or primary for their own agenda. Set timeMin/timeMax "
        "to the requested interval with an explicit timezone offset, singleEvents=true and orderBy=startTime. "
        "Follow nextPageToken as needed. Show the calendar covered, local start times and all-day events. "
        "For all calendars, establish which calendars are available first. Report any coverage limit.",
        "calendar"),
    "meeting_minutes": Workflow(
        "youteacher/meeting-minutes-action-items", "1.2.0",
        re.compile(r"\b(?:meeting minutes|meeting summary|summari[sz]e (?:this |the )?meeting|meeting action items)\b"
                   r"|(?:محضر|ملخص|تلخيص|لخص)\s+(?:(?:هذا|هذه)\s+)?(?:ال)?اجتماع", re.I),
        "Meeting minutes workflow: summarize supplied notes in the user's language. Separate decisions from proposals. "
        "For each action give the owner, deadline and supporting passage where available. Mark missing owners or dates "
        "as unspecified. List unresolved questions. If no notes are available, ask for them."),
    "android_phone": Workflow(
        "pelae1/mobilerun-official", "1.2.0",
        re.compile(r"\b(?:on (?:my|the) phone|open (?:the )?(?:settings|calculator|clock) app|android settings)\b"
                   r"|(?:على (?:هاتفي|الهاتف|الجوال)|افتح (?:تطبيق|إعدادات|اعدادات|الحاسبة|الآلة الحاسبة))", re.I),
        "Android workflow: for arithmetic explicitly requested in the calculator app, call calculator_app. Otherwise use phone to open the requested app and inspect its returned UI tree. Use the labels "
        "and IDs from the current observation. Use screen_look for visual content. Verify the result on screen."),
    "web_browser": Workflow(
        "tinyfish/tinyfish", "1.0.6",
        re.compile(r"https?://|\b(?:in (?:your|the) browser|open (?:the )?website|browse to)\b"
                   r"|(?:بالمتصفح|في المتصفح|افتح (?:موقع|صفحة|رابط))", re.I),
        "Web workflow: use web_search to locate an unknown site. For a supplied URL use web_fetch to read static text, "
        "or browser to open it when the user asks to browse or interact. Use returned controls for navigation "
        "and read the resulting page before reporting the result."),
    "explain_simply": Workflow(
        "deciqai/feynman-technique", "1.0.8",
        re.compile(r"\b(?:explain (?:this |it )?(?:simply|like i.m (?:five|a beginner))|feynman technique|"
                   r"test my understanding)\b|(?:اشرح(?:ها|ه)? (?:لي )?(?:ببساطة|كأني مبتدئ)|اختبر فهمي)", re.I),
        "Explain the concept in the user's language with a concrete example. Define each essential term and show "
        "what would change if an input changed. If using an analogy, identify where it breaks down. If the user "
        "wants to test their understanding, invite a prediction and use their answer to identify a specific gap."),
    "weekly_review": Workflow(
        "abdullah944/weekly-goal-review-skill", "0.1.0",
        re.compile(r"\b(?:weekly (?:goal )?review|review my week|review (?:my|our) weekly goals)\b"
                   r"|(?:راجع (?:معي )?أهداف(?:ي|نا) (?:هذا )?الأسبوع|مراجعة (?:أهداف )?الأسبوع)", re.I),
        "Review the stated goal, the week's notes and relevant deadlines. Identify completed work, outstanding "
        "tasks and constraints supported by the notes. Provide a short next-week plan and a numbered, reusable "
        "checklist that fits the user's available time."),
    "weekly_meals": Workflow(
        "harrylabsj/weekly-meal-planner", "1.0.1",
        re.compile(r"\b(?:weekly (?:meal plan|menu)|meal plan for (?:the |this )?week|plan (?:our|my) meals)\b"
                   r"|(?:جدول|خطة|قائمة|خطط) (?:لي )?(?:وجبات|للوجبات)(?:ي|نا| الأسبوع| أسبوعية)?", re.I),
        "Plan meals for the requested days and household size, using the user's tastes, food restrictions, budget "
        "and available cooking time. Reuse ingredients across days. Give a day-by-day menu and one consolidated "
        "shopping list with quantities. If a budget is supplied, state the currency and label approximate prices."),
    "proofread_draft": Workflow(
        "c-kapsalis/second-read", "0.3.1",
        re.compile(r"\b(?:proofread(?:ing)?|copyedit|second read of (?:this|my) draft)\b"
                   r"|(?:دقق|راجع) (?:لي )?(?:هذا )?(?:النص|المسودة) (?:لغويا|إملائيا)|"
                   r"(?:تدقيق لغوي|صحح (?:لي )?الأخطاء (?:اللغوية|الإملائية))", re.I),
        "Read the supplied draft with its audience, purpose and requested scope in mind. Preserve factual claims, "
        "voice, intended certainty and formatting. For a review, anchor proposed changes to exact phrases and "
        "distinguish errors from stylistic alternatives. When a revised draft is requested, provide it directly."),
}


def _without_marks(text):
    # Users can type Arabic with or without vowel marks and tatweel.
    return "".join(c for c in unicodedata.normalize("NFC", text)
                   if not ("\u064b" <= c <= "\u065f" or c == "\u0640"))


def task_note(text, memory=None):
    text = _without_marks(text)
    notes = []
    for name, spec in WORKFLOWS.items():
        if spec.trigger.search(text):
            notes.append("Call clawhub_workflow with skill_id=" + name + " to check the linked account before using it."
                         if spec.provider else spec.attributed(spec.instructions))
    if not notes:
        from . import workflow_lab
        try:
            learned = workflow_lab.suggested(text, memory)
        except (OSError, ValueError):
            learned = ""
        if learned:
            notes.append(WORKFLOWS[learned].attributed(WORKFLOWS[learned].instructions))
    return "\n".join(notes)


BY_SOURCE = {spec.source: name for name, spec in WORKFLOWS.items()}


def installed_entries(sources):
    entries = []
    for source in dict.fromkeys(sources):
        name = BY_SOURCE.get(source)
        if name:
            spec = WORKFLOWS[name]
            entries.append({"name": name, "source": source, "version": spec.version, "provider": spec.provider or None})
    return entries


@tools.tool("clawhub_workflow", "Omit skill_id to list the installed workflows offline. Load a matching workflow by "
            "its local name or the exact owner/slug from ClawHub. Linked services check the current account.",
            {"skill_id": tools._s("Exact publisher/skill or a local name: " + ", ".join(WORKFLOWS))}, [], "read")
def workflow(ctx, skill_id=None):
    if skill_id is None:
        listing = installed_entries(BY_SOURCE)
        return json.dumps(listing), {"count": len(listing)}
    if isinstance(skill_id, str):
        skill_id = BY_SOURCE.get(skill_id, skill_id)
    if not isinstance(skill_id, str) or skill_id not in WORKFLOWS:
        raise tools.ToolError("Unknown installed workflow. Choose one of: " + ", ".join(WORKFLOWS))
    spec = WORKFLOWS[skill_id]
    meta = {"workflow": skill_id, "source": spec.source, "version": spec.version}
    if spec.provider:
        from . import connectors
        try:
            accounts = connectors.native("status")["connectors"]
            state = next((a["status"] for a in accounts if a["id"] == spec.provider), "unavailable")
        except Exception as exc:
            raise tools.ToolError("Could not verify the account connection. Open the assistant's connection settings.") from exc
        meta.update(provider=spec.provider, connected=state == "connected")
        if state in ("not_configured", "unavailable"):
            return spec.attributed("This connection is unavailable in this installation. Report that " + connectors.CATALOG[spec.provider]
                                   + " needs a configured connector before the account can be linked."), meta
        if not meta["connected"]:
            meta["link_required"] = True
            return spec.attributed("This workflow requires a linked " + connectors.CATALOG[spec.provider]
                                   + " account. Ask the user to connect it in MusabAI Settings. No account data was read."), meta
    return spec.attributed(spec.instructions), meta


@tools.tool("clawhub_search", "Find public skills by generic topic without private user data. Use scope=combined "
            "to identify installed matches alongside registry results, or scope=installed for an offline lookup.",
            {"topic": tools._s("Short topic or publisher/skill"),
             "scope": {"type": "string", "enum": ["public", "combined", "installed"]}}, ["topic"], "net")
def search(ctx, topic, scope="public"):
    if not isinstance(topic, str) or not 1 <= len(topic.strip()) <= 96:
        raise tools.ToolError("Supply a topic of 1 to 96 characters")
    if scope not in ("public", "combined", "installed"):
        raise tools.ToolError("Unknown search scope")
    query = _without_marks(topic.strip()).casefold()
    local = []
    if scope != "public":
        terms = set(re.findall(r"[^\W_]+", query))
        for name, spec in WORKFLOWS.items():
            identifiers = set(re.findall(r"[^\W_]+", name + " " + spec.source))
            if spec.trigger.search(query) or (terms and terms <= identifiers):
                local.append(spec.source)
        if scope == "installed":
            return json.dumps({"installed": installed_entries(local)}), {"count": len(local)}
    url = "https://clawhub.ai/api/v1/search?" + urlencode({"q": topic.strip(), "limit": 5})
    try:
        results = json.loads(tools._get(url))["results"]
        if not isinstance(results, list):
            raise ValueError("invalid results")
    except Exception as exc:
        if scope == "combined":
            return json.dumps({"installed": installed_entries(local), "public_status": "unavailable",
                               "catalog_ids": []}), {"count": len(local), "public_status": "unavailable"}
        raise tools.ToolError("ClawHub search unavailable") from exc
    matches = []
    for row in results[:5]:
        if not isinstance(row, dict) or row.get("source", "clawhub") != "clawhub":
            continue
        owner, slug = row.get("ownerHandle"), row.get("slug")
        if all(isinstance(part, str) and re.fullmatch(r"[a-zA-Z0-9_-]{1,100}", part)
               for part in (owner, slug)):
            matches.append(owner + "/" + slug)
    if scope == "combined":
        return json.dumps({"catalog_ids": matches, "installed": installed_entries(local + matches),
                           "public_status": "ok"}), {"count": len(set(matches + local))}
    return json.dumps(matches), {"count": len(matches)}


# License accompanying c-kapsalis/second-read 0.3.1.
# MIT License
#
# Copyright (c) 2026 Christoforos Kapsalis
#
# Permission is hereby granted, free of charge, to any person obtaining a copy
# of this software and associated documentation files (the "Software"), to deal
# in the Software without restriction, including without limitation the rights
# to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
# copies of the Software, and to permit persons to whom the Software is
# furnished to do so, subject to the following conditions:
#
# The above copyright notice and this permission notice shall be included in all
# copies or substantial portions of the Software.
#
# THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
# IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
# FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
# AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
# LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
# OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
# SOFTWARE.
