"""Public, synthetic cases for learning and independently checking local workflow routing."""

# Each pair has a shared expression and different surrounding words. The learner sees only this set.
TRAINING = {
    "meeting_minutes": (
        "Make a decision log from these notes", "Prepare the decision log for yesterday",
        "اكتب سجل القرارات من الجلسة", "نحتاج سجل القرارات لفريق التصميم",
    ),
    "cornell_notes": (
        "Build a cue column for this lesson", "Create the cue column from my lecture",
        "أنشئ عمود التلميحات لهذه المحاضرة", "أريد عمود التلميحات لدفتر الفيزياء",
    ),
    "rank_tasks": (
        "Set task priorities for today", "Give me task priorities before lunch",
        "حدد ترتيب المهام لهذا الصباح", "أحتاج ترتيب المهام قبل التسليم",
    ),
    "weekly_review": (
        "Write a weekly retrospective from my notes", "Prepare our weekly retrospective for Friday",
        "اعمل حصاد الأسبوع من ملحوظاتي", "اكتب حصاد الأسبوع لفريق البحث",
    ),
}

# Development examples select among candidate phrase lengths. The final test is used only after selection.
DEVELOPMENT = (
    ("Give us a decision log for the call", "meeting_minutes"),
    ("جهز سجل القرارات لزملائي", "meeting_minutes"),
    ("I want a cue column in my notebook", "cornell_notes"),
    ("ساعدني في كتابة عمود التلميحات للمحاضرة", "cornell_notes"),
    ("Suggest task priorities for tomorrow", "rank_tasks"),
    ("وضح ترتيب المهام للمشروع", "rank_tasks"),
    ("Share a weekly retrospective outline", "weekly_review"),
    ("أعطني حصاد الأسبوع باختصار", "weekly_review"),
    ("Something for today", ""), ("أحتاج خطة مختلفة", ""),
)

HOLDOUT = (
    ("Turn the transcript into a decision log", "meeting_minutes"),
    ("من فضلك استخرج سِجِلّ القَرارات لآخر جلسة", "meeting_minutes"),
    ("Could the first page include a cue column?", "cornell_notes"),
    ("ضع هنا عمود التلميحات مع أسئلة", "cornell_notes"),
    ("List task priorities given these dependencies", "rank_tasks"),
    ("ضع ترتيب المهام وفق مواعيد التسليم", "rank_tasks"),
    ("Draft the team's weekly retrospective", "weekly_review"),
    ("ما حصاد الأسبوع بحسب هذه الأهداف؟", "weekly_review"),
    ("Summarize the meeting", "meeting_minutes"), ("ملاحظات كورنيل لدرس الجغرافيا", "cornell_notes"),
    ("Prioritize my tasks", "rank_tasks"), ("Review my week", "weekly_review"),
    ("What is a column in architecture?", ""), ("اشرح معنى القرارات", ""),
    ("Open the calendar app", ""), ("احسب تكلفة المشروع", ""),
    ("Don't produce a decision log", ""), ("لا أريد ترتيب المهام", ""),
    ("Compare a cue column and a decision log", ""),
)
