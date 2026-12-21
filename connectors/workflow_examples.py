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
    "travel_packing": (
        "Create a suitcase checklist for Oslo", "Make my suitcase checklist before departure",
        "جهز لوازم الرحلة لثلاثة أيام", "اكتب لوازم الرحلة لتركيا",
    ),
    "weekly_meals": (
        "Draft a dinner schedule on a budget", "Set our dinner schedule through Sunday",
        "اقترح عشاء الأسبوع لعائلتي", "خطط عشاء الأسبوع لشخصين",
    ),
    "proofread_draft": (
        "Please fix typos throughout my letter", "Can you fix typos in this passage",
        "ممكن تصحيح الإملاء للرسالة", "أحتاج تصحيح الإملاء فقط",
    ),
    "explain_simply": (
        "Give a beginner explanation of orbits", "Create my beginner explanation about trees",
        "أريد شرحا مبسطا للحركة", "اكتب شرحا مبسطا عن الكهرباء",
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
    ("Return one suitcase checklist per traveler", "travel_packing"),
    ("ما لوازم الرحلة للنمسا؟", "travel_packing"),
    ("Prepare the dinner schedule in a table", "weekly_meals"),
    ("رتب عشاء الأسبوع ضمن ميزانيتي", "weekly_meals"),
    ("Fix typos but keep the tone", "proofread_draft"),
    ("ابدأ تصحيح الإملاء للمقال", "proofread_draft"),
    ("Write a beginner explanation using one example", "explain_simply"),
    ("هل تقدم شرحًا مبسطًا للطاقة؟", "explain_simply"),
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
    ("I need a suitcase checklist for a trek with a child", "travel_packing"),
    ("لخّص لي لوازم الرّحلة إلى جزيرة باردة", "travel_packing"),
    ("Adjust this dinner schedule to feed three guests", "weekly_meals"),
    ("ضع عشاء الأسبوع في سبعة صفوف", "weekly_meals"),
    ("Keep all details and fix typos below", "proofread_draft"),
    ("رجاءً تابع تصحيح الإملاء في الفقرة الثانية", "proofread_draft"),
    ("Show a beginner explanation with a picture of a prism", "explain_simply"),
    ("أعطني شَرْحًا مُبَسَّطًا عن مدار القمر", "explain_simply"),
    ("What should I pack for the mountains?", "travel_packing"),
    ("جهز جدول وجبات لأربعة أشخاص", "weekly_meals"),
    ("Proofread this contract excerpt", "proofread_draft"),
    ("اشرح لي ببساطة كيف يطفو الخشب", "explain_simply"),
    ("Do not fix typos in the quotation", ""), ("لا أريد عشاء الأسبوع", ""),
    ("Find an empty suitcase", ""), ("ما معنى كلمة الإملاء؟", ""),
    ("Compare a beginner explanation with a cue column", ""),
    ("Summarize the meeting", "meeting_minutes"), ("ملاحظات كورنيل لدرس الجغرافيا", "cornell_notes"),
    ("Prioritize my tasks", "rank_tasks"), ("Review my week", "weekly_review"),
    ("What is a column in architecture?", ""), ("اشرح معنى القرارات", ""),
    ("Open the calendar app", ""), ("احسب تكلفة المشروع", ""),
    ("Don't produce a decision log", ""), ("لا أريد ترتيب المهام", ""),
    ("Compare a cue column and a decision log", ""),
)
