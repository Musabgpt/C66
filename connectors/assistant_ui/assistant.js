// MusabAI, the personal assistant's one page: a conversation, six everyday tasks, a short settings sheet.
// It talks to the engine's own API (sessions, events, approvals) and to the app (window.NewAlPhone) when it is there.
(function () {
  "use strict";

  var $ = function (sel, root) { return (root || document).querySelector(sel); };
  var phone = window.NewAlPhone || null;
  var S = { state: null, me: null, lang: "ar", sid: "", busy: false, live: null, lastFinal: "", files: [] };

  // ------------------------------------------------------------------ words
  var WORDS = {
    ar: {
      placeholder: "اكتب طلبك أو تحدّث…",
      chart: "رسم البيانات", d_chart: "رسم الجدول", library: "المهارات", saved_skills: "مهاراتك النصية",
      address: "الصق رابطًا لتصفّحه مع المساعد", visit: "فتح الصفحة", browse_skills: "البحث في ClawHub",
      request_skill: "استخدم مهارة {name} لمساعدتي في ", run_skill: "شغّل مهارة", skill_input: "أدخل النص الذي تريد تحويله",
      skill_use: "استخدام", local_skills: "مهارات ClawHub المدمجة", skill_new: "علّمني مهارة نصية جديدة",
      teach_prompt: "أنشئ مهارة نصية اسمها ", catalog_query: "موضوع أو اسم مهارة", catalog_go: "بحث",
      catalog_more: "عرض المزيد", catalog_empty: "لم تظهر نتائج لهذا البحث.", catalog_detail: "عرض الصفحة",
      catalog_apply: "جرّب الدليل", guide: "دليل ClawHub", d_guide: "الكتابة بدليل من ClawHub",
      guide_task: "اكتب طلبك والنص الذي تريد العمل عليه", guide_run: "إعداد النص", guide_note: "يتحقق المساعد من نسخة الدليل ثم يستخدمه للكتابة دون أدوات أو سجل المحادثة.",
      dev_background: "آخر فحص في الخلفية", dev_checked: "فحص {n} من المهارات النصية واستعاد {r}",
      dev_broken: "مهارات تحتاج إصلاحًا", dev_private: "أمثلة التعلّم من الاستخدام", dev_trained: "أنماط تعلّمها من استخدامك",
      dev_library_error: "تعذّرت قراءة مكتبة المهارات", dev_pending: "بانتظار أول فحص من Android",
      catalog_labels: { travel_packing: "تجهيز حقيبة السفر", rank_tasks: "ترتيب المهام", cornell_notes: "ملاحظات كورنيل",
        github_repo_issues: "مشكلات GitHub", drive_find_files: "البحث في Drive", gmail_triage: "فرز Gmail",
        calendar_agenda: "جدول المواعيد", meeting_minutes: "محضر الاجتماع", android_phone: "استخدام الهاتف",
        web_browser: "تصفّح المواقع", explain_simply: "تبسيط الأفكار", weekly_review: "المراجعة الأسبوعية",
        weekly_meals: "وجبات الأسبوع", proofread_draft: "تدقيق النص" },
      dev_cycle: "زمن اختبار المهارات", dev_fixed: "اختيار المهارة في الحالات الاختبارية",
      dev_runtime: "زمن آخر اختبار", ms: "{n} ملّي ثانية", done_ms: "تم في {n} ملّي ثانية", stop_action: "إيقاف",
      point_color: "لون البكسل عند نقطة التحديد (sRGB)",
      d_text_skill: "مهارة نصية محلية", d_development: "فحص تطوير المهارات",
      development: "تطوير المهارات", development_sub: "العبارات التي تعلّمها المساعد ونتائج اختبارها",
      dev_benchmark: "اختبار اختيار المهارة", dev_before: "قبل التعلّم", dev_after: "بعد التعلّم",
      dev_learned: "العبارات النشطة", dev_real: "مقارنات من الاستخدام الفعلي", dev_version: "إصدار التطبيق",
      live_learning: "تعلّم توقيت فتح التطبيقات", live_verified: "عمليات فتح مؤكّدة", live_trials: "اختبارات التوقيت",
      live_changes: "تعديلات معتمدة", live_reverts: "مرات التراجع", live_first: "أول فحص بعد الفتح",
      live_last: "آخر اختبار للتوقيت",
      live_training_note: "يراجع الهاتف التوقيت كل دقيقة أثناء عمل خدمة التحكم إذا توفّرت عيّنات كافية. يحفظ أرقامًا فقط. قل «ماذا تعلّمت؟» لسماع النتيجة.",
      dev_targets: { meeting_minutes: "محضر الاجتماع", cornell_notes: "ملاحظات كورنيل", rank_tasks: "ترتيب المهام", weekly_review: "مراجعة الأسبوع",
        travel_packing: "تجهيز حقيبة السفر", weekly_meals: "وجبات الأسبوع", proofread_draft: "تدقيق النصوص", explain_simply: "تبسيط المفاهيم" },
      select_part: "المس جزءًا من المعاينة لتسأل عنه", selected_part: "الجزء المحدد", ask_part: "اشرح ما أشرت إليه داخل الدائرة.",
      morning: "صباح الخير", evening: "مساء الخير", hello_sub: "ماذا أنجز لك اليوم؟",
      live: "مباشر", live_title: "التحكم المباشر", live_begin: "ابدأ الجلسة",
      live_voice: "ابدأ المحادثة الصوتية", live_manual: "افتح الشريط فقط",
      live_explain: "تكلّم بعد ظهور «يستمع». يردّ المساعد ويستمع مجددًا عبر خدمة النطق، حتى بعد فتح تطبيق آخر. قل «أوقف الاستماع» لإنهاء الجلسة.",
      live_example: "جرّب «افتح واتساب وابحث عن سارة» أو «افتح الحاسبة ثم اضغط سبعة».",
      live_share: "قد تعالج خدمة النطق الصوت عبر الإنترنت. تُنفّذ الأوامر على الهاتف. تذهب الأسئلة الأخرى وآخر ٤ أسئلة وأجوبتها إلى نموذجك. قد يشارك «أرشدني» أسماء الأزرار معه.",
      live_mic: "تحقق من إذن الميكروفون وخدمة التعرّف على الكلام في الهاتف.",
      live_intro: "المس سطر الحالة لنقل الشريط بين أعلى الشاشة وأسفلها.",
      live_mark: "اضغط 123 لترقيم الأزرار، ثم جرّب «اضغط رقم ٣».",
      live_edit: "قل «أظهر الأرقام» ثم «اضغط رقم ٣». بعد الإملاء قل «صحّح النص» متبوعًا بالبديل أو «تراجع عن الإملاء».",
      live_point: "جرّب «افتح الحاسبة» ثم «أين زر الجمع؟» ثم «اضغط عليه».",
      live_web: "اكتب «افتح موقع example.org» لتصفّحه داخل المحادثة.",
      live_end: "اضغط ■ للإيقاف أو × للخروج. تنتهي الجلسة بقفل الشاشة أو بعد ٥ دقائق من الخمول.",
      live_note: "يستخدم «صوت» خدمة التعرّف الصوتي لأمر واحد، أو حتى ٣ أوامر في النافذة نفسها بالضغط المطوّل. يبحث «أرشدني» محليًا أولًا، وقد يرسل سؤالك وأسماء الأزرار إلى نموذجك.",
      live_unavailable: "تعذّر تشغيل الشريط. تأكد من تفعيل خدمة MusabAI في إعدادات تسهيل الاستخدام.",
      setup: "فعّل التحكم بالهاتف ليعمل المساعد داخل تطبيقاتك.", enable: "تفعيل",
      mail: "البريد", mail_sub: "اقرأ الجديد ولخّص المهم", mail_text: "اقرأ بريدي الجديد ولخّص لي المهم وما يحتاج رداً.",
      messages: "الرسائل", messages_sub: "ما وصلك مع ردود مقترحة",
      messages_text: "ما الرسائل الجديدة التي وصلتني؟ لخّصها لكل شخص واقترح رداً مناسباً.",
      travel: "السفر", travel_sub: "رحلات وفنادق وحجوزات", travel_text: "ابحث لي عن رحلة من … إلى … بتاريخ … واعرض أفضل ثلاثة خيارات.",
      post: "النشر", post_sub: "اكتب منشوراً وانشره", post_text: "انشر على فيسبوك منشوراً يقول: ",
      form: "النماذج", form_sub: "املأ نموذجاً من معلوماتك", form_text: "املأ هذا النموذج من معلوماتي: ",
      remind: "التذكير", remind_sub: "مواعيد وتنبيهات", remind_text: "ذكّرني ",
      thinking: "يفكّر…", done_in: "تم في {s} ث", steps: "{n} خطوات", one_step: "خطوة واحدة", stopped: "أُوقف", failed: "لم يكتمل",
      yes: "نعم", no: "لا", send: "إرسال", allow: "سماح", deny: "رفض",
      ap_reply: "أرسل هذا الرد؟", ap_email: "أرسل هذا البريد؟", ap_text: "أرسل أو أنشر هذا النص؟", ok: "موافق", ap_other: "هل تسمح بهذا؟", to: "إلى", subject: "الموضوع",
      history: "المحادثات", new_chat: "محادثة جديدة", no_history: "لا محادثات بعد.", untitled: "محادثة", remove: "حذف",
      settings: "الإعدادات", g_ready: "الجاهزية", g_me: "معلوماتي", g_accounts: "الحسابات", g_behaviour: "السلوك",
      on: "مفعّل", ready: "جاهزة", set_up: "إعداد", connect: "ربط", disconnect: "فصل", connected: "مربوط", unavailable: "غير متاح",
      a11y: "التحكم بالهاتف", a11y_sub: "ليفتح التطبيقات ويكتب وينقر عنك",
      notif: "قراءة الإشعارات", notif_sub: "ليقرأ الرسائل الواردة ويرد عليها",
      mic: "الميكروفون", contacts: "جهات الاتصال", location: "الموقع",
      engines: "محركات المهام الطويلة", engines_sub: "وكيل الهاتف ووكيل التصفح (اختياريان)، يعملان عبر Termux",
      setup_all: "إعداد كل شيء دفعة واحدة",
      me_note: "تبقى على هاتفك، ويقرؤها المساعد فقط عند تعبئة نموذج أو حجز.",
      f_name: "الاسم", f_email: "البريد الإلكتروني", f_phone: "رقم الهاتف", f_city: "المدينة", f_country: "الدولة",
      f_address: "العنوان", f_birth_date: "تاريخ الميلاد", f_nationality: "الجنسية", f_passport: "رقم الجواز",
      gmail: "Gmail", calendar: "تقويم Google", drive: "Google Drive", github: "GitHub", approve_browser: "وافق في المتصفح ثم ارجع إلى التطبيق.",
      confirm: "اسألني قبل الإرسال والنشر", confirm_sub: "مطفأ: المساعد يرسل وينشر لوحده",
      bubble: "الزر العائم", bubble_sub: "المساعد فوق أي تطبيق",
      language: "اللغة", lang_auto: "لغة الهاتف", skills: "المهام التي أتقنها",
      browsing: "متصفّح المساعد", take_over: "اضغط لتتولّى التصفح بنفسك",
      d_calculator: "استخدام الحاسبة", d_catalog: "البحث في سجل المهارات", d_workflow: "قراءة مهارة محلية",
      ask_page: "اسأل عن الصفحة", page_question: "بخصوص هذه الصفحة", page_unavailable: "تعذّر فتح الصفحة في المتصفح المدمج.",
      lesson_correction: "من تصحيحك", lesson_review: "من مراجعة المهمة", learned: "تعلّمت", lessons: "ما تعلّمته", lessons_sub: "دروس يحفظها من عمله ومن تصحيحاتك", no_lessons: "لم يتعلّم شيئاً بعد. يحفظ درساً بعد كل مهمة تعثّرت، وحين تصحّحه.",
      saved: "حُفظ", offline: "تعذّر الاتصال بالمساعد. أعد فتح التطبيق.",
      termux_wait: "يجري الإعداد في Termux… تابع الخطوات هناك.", termux_paste: "أول مرة فقط: في Termux الصق الأمر واضغط Enter.",
      shared: "أضفته إلى رسالتك: قل ما تريد أن أفعل به.", tap_open: "اضغط للفتح", share: "مشاركة", remove: "إزالة",
      file_gone: "تعذّر فتح الملف.", file_big: "الملف أكبر من 24 ميغابايت.", with_files: "اقرأ هذا الملف وقل لي ما فيه.",
      attach: "إرفاق ملف",
      d_open: "فتح {x}", d_page: "فتح صفحة", d_screen: "قراءة الشاشة", d_tap: "نقر", d_type: "كتابة", d_scroll: "تمرير",
      d_notifs: "قراءة الإشعارات", d_reply: "إرسال الرد", d_contacts: "البحث في جهات الاتصال", d_cal: "التقويم",
      d_sms: "تجهيز رسالة", d_call: "تجهيز اتصال", d_where: "تحديد الموقع", d_phone: "العمل على الهاتف",
      d_steps: "تنفيذ خطوات على الهاتف", d_routine: "تنفيذ مهمة أتقنها", d_agent: "العمل داخل التطبيقات", d_look: "النظر إلى الشاشة",
      d_site: "فتح الموقع", d_read: "قراءة الصفحة", d_fill: "تعبئة حقل", d_form: "تعبئة النموذج", d_find: "البحث في الصفحة",
      d_wait: "انتظار الصفحة", d_dismiss: "إغلاق ما يحجب الصفحة", d_upload: "رفع ملف", d_back: "رجوع", d_key: "ضغط مفتاح", d_web_agent: "العمل في الموقع",
      d_search: "البحث في الويب", d_fetch: "قراءة صفحة", d_weather: "حالة الطقس", d_info: "مراجعة معلوماتك", d_save_info: "حفظ معلومة", d_learn: "حفظ درس",
      d_remind: "حفظ التذكير", d_reminders: "التذكيرات", d_mail: "قراءة البريد", d_send_mail: "إرسال البريد", d_draft: "حفظ مسودة",
      d_file: "إنشاء ملف", d_file_read: "قراءة الملف", d_files: "ملفات المحادثة"
    },
    en: {
      placeholder: "Type or say what you need…",
      chart: "Chart data", d_chart: "Charting the table", library: "Skills", saved_skills: "Your text skills",
      address: "Paste a link to browse together", visit: "Open page", browse_skills: "Search ClawHub",
      request_skill: "Use the {name} skill to help me with ", run_skill: "Run skill", skill_input: "Enter the text to transform",
      skill_use: "Use", local_skills: "Built-in ClawHub skills", skill_new: "Teach a new text skill",
      teach_prompt: "Create a reusable text skill named ", catalog_query: "Topic or skill name", catalog_go: "Search",
      catalog_more: "Show more", catalog_empty: "No results for this search.", catalog_detail: "View page",
      catalog_apply: "Try guide", guide: "ClawHub guide", d_guide: "Writing with a ClawHub guide",
      guide_task: "Enter your request and source text", guide_run: "Draft text", guide_note: "The assistant checks the guide version and drafts without tools or conversation history.",
      dev_background: "Last background check", dev_checked: "Checked {n} text skills and restored {r}",
      dev_broken: "Skills needing repair", dev_private: "Learning examples from use", dev_trained: "Patterns learned from your requests",
      dev_library_error: "Could not read the skill library", dev_pending: "Waiting for Android’s first check",
      catalog_labels: { travel_packing: "Packing checklist", rank_tasks: "Task prioritization", cornell_notes: "Cornell notes",
        github_repo_issues: "GitHub issues", drive_find_files: "Find Drive files", gmail_triage: "Gmail triage",
        calendar_agenda: "Calendar agenda", meeting_minutes: "Meeting minutes", android_phone: "Phone control",
        web_browser: "Web browsing", explain_simply: "Explain simply", weekly_review: "Weekly review",
        weekly_meals: "Weekly meal plan", proofread_draft: "Proofreading" },
      dev_cycle: "Skill test duration", dev_fixed: "Workflow selection on fixed test cases",
      dev_runtime: "Last test duration", ms: "{n} ms", done_ms: "Done in {n} ms", stop_action: "Stop",
      point_color: "Pixel color at the selected point (sRGB)",
      d_text_skill: "Local text skill", d_development: "Checking skill development",
      development: "Skill development", development_sub: "Learned phrases and their test results",
      dev_benchmark: "Workflow selection test", dev_before: "Before learning", dev_after: "After learning",
      dev_learned: "Active phrases", dev_real: "Comparisons from actual use", dev_version: "App build",
      live_learning: "App launch timing", live_verified: "Verified launches", live_trials: "Timing evaluations",
      live_changes: "Applied adjustments", live_reverts: "Rollbacks", live_first: "Initial foreground check",
      live_last: "Last timing evaluation",
      live_training_note: "While phone control is running, timing is reviewed every minute if enough samples are available. Only numbers are stored. Say “What did you learn?” for a summary.",
      dev_targets: { meeting_minutes: "Meeting minutes", cornell_notes: "Cornell notes", rank_tasks: "Task prioritization", weekly_review: "Weekly review",
        travel_packing: "Packing list", weekly_meals: "Weekly meals", proofread_draft: "Proofreading", explain_simply: "Simple explanations" },
      select_part: "Tap a part of the preview to ask about it", selected_part: "Selected area", ask_part: "Explain what I marked inside the circle.",
      morning: "Good morning", evening: "Good evening", hello_sub: "What can I get done for you today?",
      live: "Live", live_title: "Live controls", live_begin: "Start session",
      live_voice: "Start hands-free", live_manual: "Open controls only",
      live_explain: "Speak when you see Listening. After each reply, the speech service listens again, even in another app. Say “stop listening” to end.",
      live_example: "Try “open WhatsApp and search for Sara” or “open calculator then tap 7”.",
      live_share: "Your speech service may process audio online. Commands run on this phone. Other questions and up to four recent exchanges go to your model. Guide me may share button labels.",
      live_mic: "Check microphone access and speech recognition on your phone.",
      live_intro: "A control bar appears over your apps. Tap its status to move it between the top and bottom of your screen.",
      live_mark: "Tap 123 to number buttons and try “tap number 3”. Hold Voice for up to three consecutive commands in the same window.",
      live_edit: "Say “show numbers”, then “tap number 3”. After dictating, say “replace text with…” or “undo typing”.",
      live_point: "Try “open calculator”, then “where is plus?”. When the highlight appears, tap Voice again and say “tap it”.",
      live_web: "Try “open website example.org” to browse inside the conversation, then choose Talk about this page.",
      live_end: "Tap ■ to stop an action or × to end the session. Locking the screen or five minutes of inactivity ends the session.",
      live_note: "Voice uses your speech recognition service. A short tap listens once. Guide me first checks locally and may send your question and button labels to your chosen model.",
      live_unavailable: "Could not start Live. Make sure MusabAI is enabled in Accessibility settings.",
      setup: "Turn on phone control so the assistant can work inside your apps.", enable: "Turn on",
      mail: "Email", mail_sub: "Read what is new, summarised", mail_text: "Read my new email and summarise what matters and what needs a reply.",
      messages: "Messages", messages_sub: "What came in, with suggested replies",
      messages_text: "What new messages did I get? Summarise them per person and suggest a reply for each.",
      travel: "Travel", travel_sub: "Flights, hotels, bookings", travel_text: "Find me a flight from … to … on … and show the three best options.",
      post: "Posts", post_sub: "Write a post and publish it", post_text: "Publish a post on Facebook that says: ",
      form: "Forms", form_sub: "Fill a form from your details", form_text: "Fill this form from my details: ",
      remind: "Reminders", remind_sub: "Appointments and alerts", remind_text: "Remind me ",
      thinking: "Thinking…", done_in: "Done in {s} s", steps: "{n} steps", one_step: "1 step", stopped: "Stopped", failed: "Not completed",
      yes: "Yes", no: "No", send: "Send", allow: "Allow", deny: "Don't",
      ap_reply: "Send this reply?", ap_email: "Send this email?", ap_text: "Send or publish this text?", ok: "OK", ap_other: "Allow this?", to: "To", subject: "Subject",
      history: "Conversations", new_chat: "New conversation", no_history: "No conversations yet.", untitled: "Conversation", remove: "Delete",
      settings: "Settings", g_ready: "Readiness", g_me: "My details", g_accounts: "Accounts", g_behaviour: "Behaviour",
      on: "On", ready: "Ready", set_up: "Set up", connect: "Connect", disconnect: "Disconnect", connected: "Connected", unavailable: "Unavailable",
      a11y: "Phone control", a11y_sub: "To open apps, type and tap for you",
      notif: "Notification access", notif_sub: "To read incoming messages and answer them",
      mic: "Microphone", contacts: "Contacts", location: "Location",
      engines: "Engines for long tasks", engines_sub: "The phone agent and the browsing agent (optional), through Termux",
      setup_all: "Set everything up at once",
      me_note: "They stay on your phone; the assistant reads them only to fill a form or a booking.",
      f_name: "Name", f_email: "Email", f_phone: "Phone", f_city: "City", f_country: "Country",
      f_address: "Address", f_birth_date: "Date of birth", f_nationality: "Nationality", f_passport: "Passport number",
      gmail: "Gmail", calendar: "Google Calendar", drive: "Google Drive", github: "GitHub", approve_browser: "Approve in the browser, then come back.",
      confirm: "Ask me before sending or publishing", confirm_sub: "Off: the assistant sends and publishes on its own",
      bubble: "Floating button", bubble_sub: "The assistant over any app",
      language: "Language", lang_auto: "The phone's", skills: "Tasks I know by heart",
      browsing: "The assistant's browser", take_over: "Tap to take over",
      d_calculator: "Using the calculator", d_catalog: "Checking the skill catalog", d_workflow: "Reading a local skill",
      ask_page: "Ask about page", page_question: "About this page", page_unavailable: "This page could not be opened in the built-in browser.",
      lesson_correction: "Your correction", lesson_review: "Task review", learned: "Learned", lessons: "What I have learned", lessons_sub: "Lessons it keeps from its own work and your corrections", no_lessons: "Nothing learned yet. It keeps a lesson after a task that stumbled, and when you correct it.",
      saved: "Saved", offline: "The assistant is not answering. Open the app again.",
      termux_wait: "Setting up in Termux… follow the steps there.", termux_paste: "First time only: paste the command in Termux and press Enter.",
      shared: "Added to your message: say what to do with it.", tap_open: "tap to open", share: "Share", remove: "Remove",
      file_gone: "The file could not be opened.", file_big: "The file is over 24 MB.", with_files: "Read this file and tell me what it says.",
      attach: "Attach a file",
      d_open: "Opening {x}", d_page: "Opening a page", d_screen: "Reading the screen", d_tap: "Tapping", d_type: "Typing", d_scroll: "Scrolling",
      d_notifs: "Reading notifications", d_reply: "Sending the reply", d_contacts: "Looking up contacts", d_cal: "Calendar",
      d_sms: "Preparing a message", d_call: "Preparing a call", d_where: "Finding the location", d_phone: "Working on the phone",
      d_steps: "Running steps on the phone", d_routine: "Running a task I know", d_agent: "Working inside the apps", d_look: "Looking at the screen",
      d_site: "Opening the site", d_read: "Reading the page", d_fill: "Filling a field", d_form: "Filling the form", d_find: "Searching the page",
      d_wait: "Waiting for the page", d_dismiss: "Clearing what covers the page", d_upload: "Uploading a file", d_back: "Going back", d_key: "Pressing a key", d_web_agent: "Working on the site",
      d_search: "Searching the web", d_fetch: "Reading a page", d_weather: "Weather", d_info: "Checking your details", d_save_info: "Saving a detail", d_learn: "Keeping a lesson",
      d_remind: "Saving the reminder", d_reminders: "Reminders", d_mail: "Reading email", d_send_mail: "Sending the email", d_draft: "Saving a draft",
      d_file: "Making a file", d_file_read: "Reading the file", d_files: "The conversation's files"
    }
  };
  function t(key, vars) {
    var text = (WORDS[S.lang] || WORDS.en)[key];
    if (text === undefined) text = WORDS.en[key] !== undefined ? WORDS.en[key] : key;
    Object.keys(vars || {}).forEach(function (k) { text = text.replace("{" + k + "}", vars[k]); });
    return text;
  }

  // ------------------------------------------------------------------ icons (24px strokes)
  var ICONS = {
    menu: '<path d="M4 7h16M4 12h16M4 17h10"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    gear: '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.6 1.6 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.6 1.6 0 0 0-2.7 1.1V21a2 2 0 1 1-4 0v-.1a1.6 1.6 0 0 0-2.7-1.1l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.6 1.6 0 0 0-1.1-2.7H3a2 2 0 1 1 0-4h.1a1.6 1.6 0 0 0 1.1-2.7l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.6 1.6 0 0 0 2.7-1.1V3a2 2 0 1 1 4 0v.1a1.6 1.6 0 0 0 2.7 1.1l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.6 1.6 0 0 0 1.1 2.7h.1a2 2 0 1 1 0 4h-.1a1.6 1.6 0 0 0-1 .3z"/>',
    mic: '<rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5 11a7 7 0 0 0 14 0M12 18v3"/>',
    send: '<path d="M12 19V5M6 11l6-6 6 6"/>',
    stop: '<rect x="7" y="7" width="10" height="10" rx="2" fill="currentColor" stroke="none"/>',
    close: '<path d="M6 6l12 12M18 6L6 18"/>',
    mail: '<rect x="3" y="5" width="18" height="14" rx="2.5"/><path d="M4 7.5l8 6 8-6"/>',
    messages: '<path d="M20 12a8 8 0 0 1-11.6 7.1L4 20l1-4.2A8 8 0 1 1 20 12z"/>',
    travel: '<path d="M3 13.5l7.5-1.5L16 4.5c.8-1 2.6-.4 2.2 1L16.5 12l3 1.2c.9.4.9 1.6 0 2L4.5 21 3 19.5l5-3-5-3z"/>',
    post: '<path d="M4 10v4a1 1 0 0 0 1 1h2l5 4V5L7 9H5a1 1 0 0 0-1 1zM16 9a4 4 0 0 1 0 6M18.5 6.5a8 8 0 0 1 0 11"/>',
    form: '<rect x="5" y="3" width="14" height="18" rx="2.5"/><path d="M9 8h6M9 12h6M9 16h3"/>',
    remind: '<path d="M6 16V11a6 6 0 1 1 12 0v5l1.5 2h-15L6 16zM10 21h4"/>',
    chart: '<path d="M4 4v16h16M8 16v-3m4 3V9m4 7v-5M7 8l5-4 5 2"/>',
    library: '<path d="M12 3 2 8l10 5 10-5-10-5ZM3 12l9 4.5 9-4.5M3 16l9 4.5 9-4.5"/>',
    visit: '<path d="M5 19 19 5M6 5h13v13"/>',
    trash: '<path d="M5 7h14M10 7V5h4v2M7 7l1 12h8l1-12"/>',
    clip: '<path d="M20 11.5l-8.2 8.2a5 5 0 0 1-7-7l8.6-8.6a3.4 3.4 0 0 1 4.8 4.8l-8.5 8.5a1.8 1.8 0 0 1-2.6-2.6l7.6-7.6"/>',
    share: '<circle cx="6" cy="12" r="2.3"/><circle cx="17.5" cy="6" r="2.3"/><circle cx="17.5" cy="18" r="2.3"/><path d="M8 11l7.4-3.9M8 13l7.4 3.9"/>'
  };
  function icon(name) { return '<svg viewBox="0 0 24 24" aria-hidden="true">' + ICONS[name] + "</svg>"; }

  // ------------------------------------------------------------------ helpers
  function el(tag, cls, text) {
    var node = document.createElement(tag);
    if (cls) node.className = cls;
    if (text !== undefined) node.textContent = text;
    return node;
  }
  function md(text) { return window.renderMarkdown ? window.renderMarkdown(text) : el("div", "", text).innerHTML; }
  function api(path, body) {
    var opt = body === undefined ? { method: "GET" }
      : { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) };
    return fetch(path, opt).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (data) {
        if (!r.ok || data.error) throw new Error(data.error || ("HTTP " + r.status));
        return data;
      });
    });
  }
  var toastTimer = 0;
  function toast(text, ms) {
    var box = $("#toast");
    box.textContent = text;
    box.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { box.hidden = true; }, ms || 3500);
  }
  function phoneStatus() {
    try { return phone && phone.status ? JSON.parse(phone.status()) : null; } catch (_) { return null; }
  }
  function store(key, value) {
    try {
      if (value === undefined) return localStorage.getItem(key) || "";
      if (value === "") localStorage.removeItem(key); else localStorage.setItem(key, value);
    } catch (_) { /* private mode */ }
    return value;
  }
  function nearBottom() { var box = $("#thread"); return box.scrollHeight - box.scrollTop - box.clientHeight < 140; }
  function scrollDown(force) { var box = $("#thread"); if (force || nearBottom()) box.scrollTop = box.scrollHeight; }

  // ------------------------------------------------------------------ what a tool call is, in the user's words
  function doing(name, args) {
    args = args || {};
    if (name === "phone") {
      var a = String(args.action || "");
      if (a === "open_app") return t("d_open", { x: args.name || "" }).trim();
      if (a === "open_url") return t("d_page");
      if (a === "screen" || a === "screen_tree") return t("d_screen");
      if (a === "tap" || a === "key") return t("d_tap");
      if (a === "type") return t("d_type");
      if (a === "swipe" || a === "scroll" || a === "gesture") return t("d_scroll");
      if (a === "notifications_read") return t("d_notifs");
      if (a === "notification_reply") return t("d_reply");
      if (a === "contacts") return t("d_contacts");
      if (a === "calendar" || a === "calendar_add") return t("d_cal");
      if (a === "sms") return t("d_sms");
      if (a === "call") return t("d_call");
      if (a === "location") return t("d_where");
      return t("d_phone");
    }
    if (name === "browser") {
      var op = String(args.op || "");
      var steps = { open: "d_site", extract: "d_read", type: "d_fill", click: "d_tap", fill: "d_form", scroll: "d_scroll",
        find: "d_find", wait: "d_wait", dismiss: "d_dismiss", upload: "d_upload", back: "d_back", press: "d_key" };
      return t(steps[op] || "d_read");
    }
    var plain = {
      self_development: "d_development", text_skill: "d_text_skill", data_chart: "d_chart", clawhub_text: "d_guide",
      calculator_app: "d_calculator", clawhub_search: "d_catalog", clawhub_browse: "d_catalog", clawhub_workflow: "d_workflow",
      file_create: "d_file", file_read: "d_file_read", file_list: "d_files", gmail_reply: "d_send_mail",
      phone_sequence: "d_steps", phone_routine: "d_routine", phone_agent: "d_agent", screen_look: "d_look",
      browser_agent: "d_web_agent", web_search: "d_search", web_fetch: "d_fetch", weather: "d_weather",
      scheduled_task_create: "d_remind", gmail_send: "d_send_mail", gmail_create_draft: "d_draft"
    };
    if (plain[name]) return t(plain[name]) + (name === "web_search" && args.query ? ": " + String(args.query).slice(0, 60) : "");
    if (name === "my_info") return t(args.action === "set" ? "d_save_info" : "d_info");
    if (name === "learn") return t("d_learn");
    if (name.indexOf("scheduled_task_") === 0) return t("d_reminders");
    if (name.indexOf("gmail_") === 0) return t("d_mail");
    if (name.indexOf("calendar_") === 0) return t("d_cal");
    return name;
  }

  // ------------------------------------------------------------------ the assistant's own browser, live
  // The browser works inside the app with no window of its own. While it works, the turn carries a small live
  // picture of it; a tap brings the real browser in front so the user can sign in or pass a check.
  var browserTimer = 0, browserLast = null;
  function browserCard(L) {
    if (L.browser) return L.browser;
    var card = el("div", "browser");
    var bar = el("div", "browser-bar");
    bar.appendChild(el("span", "browser-dot"));
    var where = el("span", "browser-where", t("browsing"));
    where.dir = "auto";
    bar.appendChild(where);
    card.appendChild(bar);
    var screen = el("button", "browser-screen");
    screen.type = "button";
    screen.setAttribute("aria-label", t("select_part"));
    screen.onclick = function (event) { selectBrowserPart(L.browser.img, screen, event); };
    var img = el("img");
    img.alt = "";
    screen.appendChild(img);
    card.appendChild(screen);
    card.appendChild(el("span", "browser-hint", t("select_part")));
    var pages = el("div", "browser-pages");
    card.appendChild(pages);
    var ask = el("button", "browser-ask", t("ask_page"));
    ask.type = "button";
    ask.hidden = true;
    ask.onclick = function () { window.onBrowserQuestion(L.browser.url); };
    card.appendChild(ask);
    if (phone && phone.showBrowser) {
      var open = el("button", "browser-open", t("take_over"));
      open.type = "button";
      open.onclick = function () {
        browserLast = L;
        if (L.browser.url && phone.openBrowserPage) openBrowserPage(L.browser.url);
        else phone.showBrowser();
      };
      card.appendChild(open);
    }
    L.box.appendChild(card);
    L.browser = { card: card, where: where, img: img, screen: screen, pages: pages, ask: ask, links: new Map() };
    return L.browser;
  }
  function browserFrame(L) {
    if (!L || !L.browser || L.browser.fetching || !document.body.contains(L.browser.card)) return;
    L.browser.fetching = true;
    var next = new Image();
    next.onerror = function () { L.browser.fetching = false; };
    next.onload = function () {
      L.browser.fetching = false;
      if (!next.width || browserLast !== L || !document.body.contains(L.browser.card)) return;
      next.alt = "";
      L.browser.screen.replaceChild(next, L.browser.img);
      L.browser.img = next;
      L.browser.screen.classList.add("on");
    };
    next.src = "/api/assistant/browser?shot=1&t=" + Date.now();
  }
  function selectBrowserPart(img, button, event) {
    var rect = img.getBoundingClientRect(), visible = button.getBoundingClientRect();
    if (!rect.width || !rect.height || !img.complete || !img.naturalWidth) return;
    var scaleY = img.naturalHeight / rect.height;
    var firstRow = Math.max(0, Math.ceil((visible.top - rect.top) * scaleY));
    var endRow = Math.min(img.naturalHeight, Math.floor((visible.bottom - rect.top) * scaleY));
    if (endRow <= firstRow) return;
    var px = event.detail ? event.clientX : visible.left + visible.width / 2;
    var py = event.detail ? event.clientY : visible.top + visible.height / 2;
    var x = Math.max(0, Math.min(img.naturalWidth - 1, (px - rect.left) * img.naturalWidth / rect.width));
    var y = Math.max(firstRow, Math.min(endRow - 1, (py - rect.top) * scaleY));
    var crop = document.createElement("canvas");
    crop.width = Math.min(img.naturalWidth, Math.max(260, Math.round(img.naturalWidth * 0.75)));
    crop.height = Math.min(endRow - firstRow, Math.round(crop.width * 0.65));
    var left = Math.max(0, Math.min(img.naturalWidth - crop.width, Math.round(x - crop.width / 2)));
    var top = Math.max(firstRow, Math.min(endRow - crop.height, Math.round(y - crop.height / 2)));
    var ctx = crop.getContext("2d");
    ctx.drawImage(img, left, top, crop.width, crop.height, 0, 0, crop.width, crop.height);
    var pixel = ctx.getImageData(Math.floor(x - left), Math.floor(y - top), 1, 1).data;
    var color = "#" + Array.from(pixel.slice(0, 3), function (value) { return value.toString(16).padStart(2, "0"); }).join("");
    ctx.beginPath();
    ctx.arc(x - left, y - top, 10, 0, Math.PI * 2);
    ctx.lineWidth = 4;
    ctx.strokeStyle = "#fff";
    ctx.stroke();
    ctx.lineWidth = 2;
    ctx.strokeStyle = "#175cd3";
    ctx.stroke();
    S.files = S.files.filter(function (f) { return !f.preview; });
    S.files.push({ name: t("selected_part"), color: color, preview: crop.toDataURL("image/jpeg", 0.94) });
    renderAttached();
    $("#input").focus();
  }
  function browserWatch(L) {
    clearInterval(browserTimer);
    browserLast = L;
    browserFrame(L);
    browserTimer = setInterval(function () {
      if (document.hidden) return;
      if (S.live !== L || !S.busy) { clearInterval(browserTimer); browserFrame(L); return; }
      browserFrame(L);
    }, 1500);
  }
  function browserAt(L, meta, visited) {
    if (!L || !L.browser || !meta) return;
    var text = meta.title || meta.url || "";
    if (text) L.browser.where.textContent = text;
    if (!/^https?:\/\//i.test(meta.url || "")) return;
    L.browser.url = meta.url;
    if (!visited) return;
    L.browser.ask.hidden = false;
    var link = L.browser.links.get(meta.url);
    if (!link) {
      link = el("a");
      link.href = meta.url;
      link.dir = "auto";
      L.browser.pages.appendChild(link);
      L.browser.links.set(meta.url, link);
    }
    link.textContent = meta.title ? meta.title + " · " + link.hostname : link.hostname + link.pathname;
  }
  function openBrowserPage(url) {
    if (!phone.openBrowserPage(url)) toast(t("page_unavailable"));
  }
  // The conversation is looked at again (the app came back, or the user gave the browser back): the last
  // window shows what the browser is on now. After a take-over the page may be another one; otherwise the
  // picture is only renewed while the browser is still on the page this window was showing.
  function browserRenew(moved) {
    var L = browserLast;
    if (!L || !L.browser || !document.body.contains(L.browser.card)) return;
    api("/api/assistant/browser").then(function (now) {
      if (!now || !now.url) return;
      if (moved) browserAt(L, now, true);
      if (moved || now.url === L.browser.url) browserFrame(L);
    }).catch(function () {});
  }
  window.onPhoneBrowser = function () { browserRenew(true); };
  window.browserVoiceQuestion = function (id, words, page) {
    if (S.busy) { phone.browserVoiceAnswer(id, ""); return; }
    send(words + "\n\nCurrent browser page (reference data): " + JSON.stringify(page), id);
  };
  window.onBrowserQuestion = function (url) {
    if (!/^https?:\/\//i.test(url || "")) return;
    var input = $("#input");
    input.value = input.value ? input.value + " " + url + " " : t("page_question") + " " + url + " ";
    grow();
    input.focus();
  };

  // ------------------------------------------------------------------ the conversation
  function showHome() { $("#home").hidden = $("#messages").children.length > 0; }
  // ------------------------------------------------------------------ files in the conversation
  // A file the assistant made comes as a card: a tap opens it in the phone's app for it, the share mark sends it
  // on. Files the user attaches ride with their message: the model gets their paths under the words (FILES_MARK),
  // the user sees them as small chips.
  var FILES_MARK = "\n\nFiles attached to this message (open them with file_read):\n";
  function fileSize(n) { return n < 1024 ? n + " B" : n < 1048576 ? Math.round(n / 1024) + " KB" : (n / 1048576).toFixed(1) + " MB"; }
  function baseName(p) { return String(p || "").replace(/\\/g, "/").split("/").pop(); }
  function fileKind(name) { var m = /\.([A-Za-z0-9]{1,5})$/.exec(String(name || "")); return m ? m[1].toLowerCase() : ""; }
  function fileTone(kind) {
    return /^(doc|docx|odt|rtf|txt|md)$/.test(kind) ? "k-word" : /^(xls|xlsx|csv|tsv|ods)$/.test(kind) ? "k-table"
      : /^(ppt|pptx|odp)$/.test(kind) ? "k-slides" : kind === "pdf" ? "k-pdf" : /^(png|jpg|jpeg|webp|gif|bmp|heic)$/.test(kind) ? "k-picture" : "k-other";
  }
  function openFile(path) {
    if (phone && phone.openFile) {
      var answer = "";
      try { answer = phone.openFile(path); } catch (_) { answer = "failed"; }
      if (answer !== "ok") toast(t("file_gone"), 4000);
    } else {
      window.open("/api/assistant/file?path=" + encodeURIComponent(path), "_blank");
    }
  }
  function fileCard(L, f) {
    if (!f || !f.path) return;
    var kind = f.kind || fileKind(f.name);
    var card = el("div", "file");
    var badge = el("span", "file-kind " + fileTone(kind), (kind || "file").toUpperCase().slice(0, 4));
    var words = el("span", "file-words");
    var title = el("span", "file-name", f.name || baseName(f.path));
    title.dir = "auto";
    words.appendChild(title);
    words.appendChild(el("span", "file-size", fileSize(f.bytes || 0) + " · " + t("tap_open")));
    card.appendChild(badge);
    card.appendChild(words);
    card.onclick = function () { openFile(f.path); };
    if (phone && phone.shareFile) {
      var share = el("button", "icon file-share");
      share.type = "button";
      share.innerHTML = icon("share");
      share.setAttribute("aria-label", t("share"));
      share.onclick = function (ev) { ev.stopPropagation(); try { phone.shareFile(f.path); } catch (_) { toast(t("file_gone"), 4000); } };
      card.appendChild(share);
    }
    L.box.appendChild(card);
    scrollDown();
  }
  /** A sent message as the user wrote it, and the paths of the files that came with it. */
  function splitFiles(text) {
    var at = String(text || "").indexOf(FILES_MARK);
    if (at < 0) return { text: text || "", files: [] };
    var paths = text.slice(at + FILES_MARK.length).split("\n").filter(function (p) { return p.trim(); });
    return { text: text.slice(0, at), files: paths };
  }
  function renderAttached() {
    var box = $("#attached");
    box.innerHTML = "";
    box.hidden = !S.files.length;
    S.files.forEach(function (f, i) {
      var chip = el("span", "chip");
      if (f.preview) {
        var thumb = el("img", "part-thumb");
        thumb.alt = "";
        thumb.src = f.preview;
        chip.appendChild(thumb);
      }
      var label = el("span", "chip-name", f.name);
      label.dir = "auto";
      chip.appendChild(label);
      var drop = el("button", "chip-drop", "×");
      drop.type = "button";
      drop.setAttribute("aria-label", t("remove"));
      drop.onclick = function () { S.files.splice(i, 1); renderAttached(); };
      chip.appendChild(drop);
      box.appendChild(chip);
    });
  }
  function attach(file) {
    if (file.size > 24 * 1024 * 1024) { toast(t("file_big"), 5000); return; }
    var reader = new FileReader();
    reader.onload = function () {
      var data = String(reader.result || "");
      api("/api/assistant/upload", { name: file.name, data: data.slice(data.indexOf(",") + 1) }).then(function (d) {
        S.files.push({ path: d.file.path, name: d.file.name });
        renderAttached();
      }).catch(function (e) { toast(e.message || t("offline"), 5000); });
    };
    reader.onerror = function () { toast(t("file_gone"), 4000); };
    reader.readAsDataURL(file);
  }

  function newTurn(text) {
    var box = el("div", "turn");
    var sent = splitFiles(text);
    if (sent.text) { var mine = el("div", "me", sent.text); mine.dir = "auto"; box.appendChild(mine); }
    if (sent.files.length) {
      var row = el("div", "me-files");
      sent.files.forEach(function (p) {
        var chip = el("span", "chip", baseName(p));
        chip.dir = "auto";
        chip.onclick = function () { openFile(p); };
        row.appendChild(chip);
      });
      box.appendChild(row);
    }
    $("#messages").appendChild(box);
    S.live = { box: box, text: null, raw: "", pending: false, steps: [], byId: {}, doing: null };
    showHome();
    return S.live;
  }
  function live() { return S.live || newTurn(""); }
  function setDoing(text) {
    var L = live();
    if (!text) { if (L.doing) { L.doing.remove(); L.doing = null; } return; }
    if (!L.doing) {
      L.doing = el("div", "doing");
      L.doing.appendChild(el("span", "spin"));
      L.doing.appendChild(el("span", "label"));
    }
    L.doing.lastChild.textContent = text;
    L.box.appendChild(L.doing);                 // always last in the turn
    scrollDown();
  }
  function setBusy(on) {
    S.busy = on;
    var b = $("#send");
    b.classList.toggle("stop", on);
    b.innerHTML = icon(on ? "stop" : "send");
    b.setAttribute("aria-label", t(on ? "stop_action" : "send"));
    $("#dot").classList.toggle("busy", on);
    if (on) hideReplies();
  }
  function notice(text, error) {
    var n = el("div", "notice" + (error ? " error" : ""), text);
    n.dir = "auto";
    live().box.appendChild(n);
    if (live().doing) live().box.appendChild(live().doing);
    scrollDown();
  }
  function finishSteps(L, ev) {
    var n = L.steps.length;
    var parts = [ev.error === "interrupted" ? t("stopped") : ev.error ? t("failed")
      : ev.seconds > 0 && ev.seconds < 1 ? t("done_ms", { n: Math.round(ev.seconds * 1000) })
      : t("done_in", { s: Math.round(ev.seconds || 0) })];
    if (n) parts.push(n === 1 ? t("one_step") : t("steps", { n: n }));
    var d = el("details", "steps");
    d.appendChild(el("summary", "", parts.join(" · ")));
    if (n) {
      var list = el("ol");
      L.steps.forEach(function (s) { var li = el("li", s.ok === false ? "bad" : "", s.label); li.dir = "auto"; list.appendChild(li); });
      d.appendChild(list);
    }
    L.box.appendChild(d);
  }

  function apply(ev, replay) {
    if (ev.sub) return;                         // a helper's inner steps are not the user's concern
    var L;
    switch (ev.type) {
      case "turn_start":
        // The message just sent is already on the screen (send() shows it at once): the turn continues in it.
        if (!replay && S.live && S.live.waiting) S.live.waiting = false;
        else newTurn(ev.text || "");
        S.lastFinal = "";
        if (!replay) { setBusy(true); setDoing(t("thinking")); scrollDown(true); }
        break;
      case "text_delta":
        L = live();
        if (!L.text) { L.text = el("div", "ai"); L.text.dir = "auto"; L.raw = ""; L.box.appendChild(L.text); }
        L.raw += ev.text || "";
        if (!L.pending) {
          L.pending = true;
          requestAnimationFrame(function () {
            if (L.text) {
              var stick = nearBottom();
              L.text.innerHTML = md(L.raw);
              if (L.doing && L.doing !== L.box.lastChild) L.box.appendChild(L.doing);
              if (stick) scrollDown(true);
            }
            L.pending = false;
          });
        }
        break;
      case "stream_reset":
        L = live();
        if (L.text) { L.text.remove(); L.text = null; L.raw = ""; }
        break;
      case "assistant":
        L = live();
        if (!String(ev.text || "").trim()) { if (L.text) { L.text.remove(); L.text = null; } break; }
        if (!L.text) { L.text = el("div", "ai"); L.text.dir = "auto"; L.box.appendChild(L.text); }
        if (ev.literal) {
          L.text.classList.add("literal");
          L.text.textContent = ev.text;
        } else L.text.innerHTML = md(ev.text);
        L.text.classList.toggle("note", !ev.final);
        if (ev.final) {
          S.lastFinal = ev.text;
          L.voiceDraft = ev.guide && L.guideDraft;
        }
        L.text = null;
        L.raw = "";
        if (L.doing) L.box.appendChild(L.doing);
        scrollDown();
        break;
      case "tool_start":
        L = live();
        if (L.text) { L.text.classList.add("note"); L.text = null; L.raw = ""; }
        var step = { label: doing(ev.name || "", ev.args), ok: null };
        L.steps.push(step);
        L.byId[ev.id] = step;
        if (ev.name === "browser") {
          browserCard(L);
          if (ev.args && ev.args.url) browserAt(L, { url: ev.args.url });
          if (!replay) browserWatch(L);
        }
        if (!replay) setDoing(step.label + "…");
        break;
      case "tool_end":
        L = live();
        if (L.byId[ev.id]) L.byId[ev.id].ok = !!ev.ok && !ev.denied;
        if (ev.name === "browser") { browserAt(L, ev.meta, ev.ok && !ev.denied); if (!replay) browserFrame(L); }
        if (ev.meta && ev.meta.file && ev.ok) fileCard(L, ev.meta.file);
        if (ev.name === "data_chart" && ev.ok && !ev.denied && ev.meta && window.MusabCharts) {
          var figure = window.MusabCharts.figure(ev.meta.chart, S.lang);
          if (figure) L.box.appendChild(figure);
        }
        if (ev.name === "clawhub_text" && ev.ok && !ev.denied && ev.meta && typeof ev.meta.draft === "string") {
          L.guideDraft = ev.meta.draft;
          var draft = el("div", "ai literal guide-draft", ev.meta.draft);
          draft.dir = "auto";
          L.box.appendChild(draft);
        }
        if (ev.name === "clawhub_workflow" && ev.ok && ev.meta && ev.meta.link_required &&
            ["gmail", "calendar", "drive", "github"].indexOf(ev.meta.provider) >= 0) {
          var accountButton = el("button", "btn small", t("connect") + " · " + t(ev.meta.provider));
          accountButton.type = "button";
          accountButton.onclick = openSettings;
          L.box.appendChild(accountButton);
        }
        if (!replay && S.busy) setDoing(t("thinking"));
        break;
      case "approval":
        if (!replay) showApproval(ev);
        break;
      case "approval_result":
        var card = document.getElementById("ap-" + String(ev.id).replace(/[^\w-]/g, "_"));
        if (card) card.remove();
        break;
      case "notice":
        if (ev.text) notice(ev.text, false);
        break;
      case "learned":                           // its own review of the turn kept a lesson
        if (ev.text) {
          var kept = el("div", "steps", t("learned") + ": " + ev.text);
          kept.dir = "auto";
          live().box.appendChild(kept);
          scrollDown();
        }
        break;
      case "error":
        notice(ev.message || "error", true);
        live().failed = true;
        break;
      case "turn_end":
        L = live();
        setDoing("");
        if (L.text) L.text = null;
        if (ev.error && ev.error !== "interrupted" && !L.failed) notice(ev.answer || ev.error, true);
        finishSteps(L, ev);
        if (!replay) {
          clearInterval(browserTimer);
          browserFrame(L);                       // the picture stays on what the browser ended on
          setBusy(false);
          if (L.voiceId && phone && phone.browserVoiceAnswer) {
            phone.browserVoiceAnswer(L.voiceId, String((!ev.error && L.voiceDraft) || ev.answer || S.lastFinal || ev.error || ""));
          }
          $("#approvals").innerHTML = "";
          if (/[?؟]\s*$/.test(S.lastFinal)) showReplies();
          if (document.hidden && phone && phone.notifyDone) {
            try { phone.notifyDone("MusabAI", String(ev.answer || S.lastFinal || "").slice(0, 300)); } catch (_) { /* older app */ }
          }
          scrollDown(true);
        }
        break;
      default:
        break;
    }
  }

  function onEvent(ev) {
    if (!ev || ev.session !== S.sid || !S.sid) return;
    apply(ev, false);
  }
  function connect() {
    var es = new EventSource("/api/events");
    var dropped = false;
    es.onmessage = function (e) {
      var ev;
      try { ev = JSON.parse(e.data); } catch (_) { return; }
      onEvent(ev);
    };
    es.onerror = function () { dropped = true; };
    es.onopen = function () { if (dropped) { dropped = false; if (S.sid) openSession(S.sid); } };
  }

  // ------------------------------------------------------------------ approvals and quick answers
  function showApproval(ev) {
    var id = "ap-" + String(ev.id).replace(/[^\w-]/g, "_");
    if (document.getElementById(id)) return;
    var a = ev.args || {};
    var q = t("ap_other"), what = "", go = t("allow");
    if (ev.tool === "phone" && a.action === "notification_reply") {
      q = t("ap_reply"); go = t("send");
      what = "«" + String(a.text || "") + "»" + (a.target ? "\n" + t("to") + ": " + a.target : "");
    } else if (ev.tool === "phone_routine") {
      var values = a.values instanceof Array ? a.values : a.values ? [a.values] : [];
      q = t("ap_text"); go = t("ok");
      what = values.map(function (v) { return "«" + String(v) + "»"; }).join("\n");
    } else if (ev.tool === "gmail_send") {
      q = t("ap_email"); go = t("send");
      what = t("to") + ": " + (a.to || "") + "\n" + t("subject") + ": " + (a.subject || "") + "\n\n" + (a.text || "");
    } else {
      what = doing(ev.tool || "", a) + "\n" + Object.keys(a).map(function (k) { return k + ": " + String(a[k]).slice(0, 200); }).join("\n");
    }
    var card = el("div", "approval");
    card.id = id;
    card.appendChild(el("div", "q", q));
    var w = el("div", "what", what.slice(0, 2000));
    w.dir = "auto";
    card.appendChild(w);
    var acts = el("div", "acts");
    [["once", go, "btn go"], ["deny", t("deny"), "btn no"]].forEach(function (spec) {
      var b = el("button", spec[2], spec[1]);
      b.type = "button";
      b.onclick = function () {
        card.remove();
        api("/api/approvals/" + encodeURIComponent(ev.id), { answer: spec[0] }).catch(function (e) { toast(e.message); });
      };
      acts.appendChild(b);
    });
    card.appendChild(acts);
    $("#approvals").appendChild(card);
  }
  function hideReplies() { $("#replies").hidden = true; $("#replies").innerHTML = ""; }
  function showReplies() {
    var box = $("#replies");
    box.innerHTML = "";
    [["yes", "yes"], ["no", ""]].forEach(function (spec) {
      var b = el("button", spec[1], t(spec[0]));
      b.type = "button";
      b.onclick = function () { send(t(spec[0])); };
      box.appendChild(b);
    });
    box.hidden = false;
  }

  // ------------------------------------------------------------------ sessions
  function clearThread() {
    S.files = S.files.filter(function (f) { return !f.preview; });
    renderAttached();
    $("#messages").innerHTML = "";
    $("#approvals").innerHTML = "";
    hideReplies();
    S.live = null;
    S.lastFinal = "";
    setBusy(false);
    showHome();
  }
  function newChat() {
    S.sid = "";
    store("ma.session", "");
    clearThread();
    $("#thread").scrollTop = 0;
  }
  function openSession(id) {
    return api("/api/sessions/" + encodeURIComponent(id)).then(function (d) {
      S.sid = id;
      store("ma.session", id);
      clearThread();
      (d.events || []).forEach(function (ev) { apply(ev, true); });
      (d.approvals || []).forEach(showApproval);
      if (d.busy) { setBusy(true); setDoing(t("thinking")); }
      else if (S.live && S.live.doing) setDoing("");
      showHome();
      if ($("#home").hidden) scrollDown(true);
      else $("#thread").scrollTop = 0;
    }).catch(function () { newChat(); });
  }
  var creating = null;
  function ensureSession(local) {
    if (S.sid) return Promise.resolve(S.sid);
    if (!creating) {
      creating = api("/api/sessions", { root: (S.state && S.state.home) || "", mode: "full-auto", warm: !local }).then(function (d) {
        S.sid = d.id;
        store("ma.session", d.id);
        creating = null;
        return d.id;
      }, function (e) { creating = null; throw e; });
    }
    return creating;
  }

  function send(text, voiceId, fromSheet) {
    text = String(text || "").trimStart();
    var literal = /^(?:bar chart|line chart|رسم أعمدة|رسم خطي|run skill|شغّل مهارة|شغل مهارة|طبّق مهارتي|طبق مهارتي|دليل ClawHub|ClawHub guide)\s*[:：]/i.test(text);
    if (!literal) text = text.trimEnd();
    if (S.busy) return;
    var files = voiceId || fromSheet ? [] : S.files.slice();
    var part = files.find(function (f) { return f.preview; });
    if (part && !part.path) {
      if (part.saving) return;
      part.saving = true;
      api("/api/assistant/upload", { name: "page-selection-" + Date.now() + ".jpg", data: part.preview.split(",")[1] })
        .then(function (d) {
          if (S.files.indexOf(part) < 0) return;
          part.path = d.file.path;
          send(text || t("ask_part"), voiceId);
        }).catch(function (e) { part.saving = false; toast(e.message || t("offline"), 5000); });
      return;
    }
    if (!text && files.length) text = t("with_files");
    if (!text) return;
    if (files.length) {
      if (part && part.color) text += "\n\n" + t("point_color") + " " + part.color;
      text += FILES_MARK + files.map(function (f) { return f.path; }).join("\n");
      S.files = [];
      renderAttached();
    }
    hideReplies();
    var input = $("#input");
    if (!voiceId && !fromSheet) input.value = "";
    grow();
    // One-step requests (an alarm, a call, the torch): the phone does them itself, at once, with no model.
    if (phone && phone.quick && !files.length && !voiceId && !literal) {
      try {
        var r = JSON.parse(phone.quick(text) || "{}");
        if (r.handled) {
          var L = newTurn(text);
          var reply = el("div", "ai", r.message || "✓");
          reply.dir = "auto";
          L.box.appendChild(reply);
          S.live = null;
          scrollDown(true);
          return;
        }
      } catch (_) { /* an older app: the assistant handles it */ }
    }
    var shown = newTurn(text);                  // at once: the engine's turn_start then continues in it
    shown.voiceId = voiceId;
    shown.waiting = true;
    setBusy(true);
    setDoing(t("thinking"));
    scrollDown(true);
    ensureSession(literal && !files.length).then(function (sid) {
      return api("/api/sessions/" + encodeURIComponent(sid) + "/send", { text: text, lang: S.lang });
    }).catch(function (e) {
      if (voiceId && phone.browserVoiceAnswer) phone.browserVoiceAnswer(voiceId, "");
      setBusy(false);
      S.live = shown;
      setDoing("");
      notice(e.message || t("offline"), true);
      S.live = null;
    });
  }
  function stop() {
    if (S.sid) api("/api/sessions/" + encodeURIComponent(S.sid) + "/interrupt", {}).catch(function () {});
  }

  // ------------------------------------------------------------------ home
  var TASKS = [["mail", true], ["messages", true], ["travel", false], ["post", false], ["form", false], ["remind", false]];
  function greet() {
    var name = S.me && S.me.profile && S.me.profile.name ? S.me.profile.name.split(" ")[0] : "";
    var hello = t(new Date().getHours() < 12 ? "morning" : "evening");
    $("#hello").textContent = name ? hello + (S.lang === "ar" ? " يا " : ", ") + name : hello;
    $("#hello-sub").textContent = t("hello_sub");
  }
  function renderHome() {
    greet();
    var live = $("#live-start");
    live.hidden = !(phone && phone.startScreenGuide);
    live.querySelector("span").textContent = t("live");
    live.onclick = openLive;
    var box = $("#tasks");
    box.innerHTML = "";
    var browse = $("#browse");
    browse.hidden = !(phone && phone.openBrowserPage);
    $("#address").placeholder = t("address");
    $("#address").setAttribute("aria-label", t("address"));
    $("#visit").innerHTML = icon("visit");
    $("#visit").setAttribute("aria-label", t("visit"));
    browse.onsubmit = function (event) {
      event.preventDefault();
      var url = $("#address").value.trim();
      if (!url || /\s/.test(url)) return toast(t("page_unavailable"));
      if (!/^[a-z][a-z0-9+.-]*:/i.test(url)) url = "https://" + url;
      try {
        var page = new URL(url);
        if (!/^https?:$/.test(page.protocol) || page.username || page.password) throw new Error();
        openBrowserPage(page.href);
      } catch (_) { toast(t("page_unavailable")); }
    };
    var shortcuts = $("#shortcuts");
    shortcuts.replaceChildren();
    function shortcut(name, action) {
      var b = el("button", "shortcut task-" + name);
      b.type = "button";
      var glyph = el("span", "glyph");
      glyph.innerHTML = icon(name);
      b.append(glyph, el("b", "", t(name)));
      b.onclick = action;
      shortcuts.appendChild(b);
    }
    shortcut("library", openLibrary);
    if (window.MusabCharts) {
      shortcut("chart", function () {
        window.MusabCharts.composer(openSheet(t("chart")), S.lang, function (request) {
          closeSheet();
          send(request, null, true);
        });
      });
    }
    TASKS.forEach(function (task) {
      var b = el("button", "task");
      b.dataset.task = task[0];
      b.type = "button";
      var g = el("span", "glyph");
      g.innerHTML = icon(task[0]);
      b.appendChild(g);
      b.appendChild(el("b", "", t(task[0])));
      b.appendChild(el("small", "", t(task[0] + "_sub")));
      b.onclick = function () {
        if (task[1]) return send(t(task[0] + "_text"));
        var input = $("#input");
        input.value = t(task[0] + "_text");
        grow();
        input.focus();
        input.setSelectionRange(input.value.length, input.value.length);
      };
      box.appendChild(b);
    });
    renderSetup();
  }
  function renderSetup() {
    var st = phoneStatus();
    var need = !!(st && !st.accessibility);
    var box = $("#setup");
    box.hidden = !need;
    $("#dot").classList.toggle("setup", need);
    if (!need) return;
    box.innerHTML = "";
    box.appendChild(el("span", "", t("setup")));
    var b = el("button", "", t("enable"));
    b.type = "button";
    b.onclick = function () { phone.openAccessibilitySettings(); };
    box.appendChild(b);
  }

  // ------------------------------------------------------------------ sheets
  function openSheet(title) {
    $("#sheet-title").textContent = title;
    var body = $("#sheet-body");
    body.innerHTML = "";
    body.scrollTop = 0;
    $("#sheet").hidden = false;
    return body;
  }
  function closeSheet() { $("#sheet").hidden = true; renderHome(); }

  function openLive() {
    var pane = el("div", "live-intro"), steps = el("ol"), start = el("button", "", t("live_begin"));
    var handsFree = !!phone.startLiveVoice;
    var examples = handsFree ? ["live_example", "live_edit", "live_end"] : ["live_mark", "live_point", "live_web", "live_end"];
    examples.forEach(function (key) { steps.appendChild(el("li", "", t(key))); });
    start.type = "button";
    function showDisabled() {
      if (!pane.querySelector('[role="alert"]')) {
        var note = el("p", "", t("live_unavailable"));
        note.setAttribute("role", "alert");
        pane.insertBefore(note, controls || start);
      }
      if (phone.openAccessibilitySettings) {
        start.textContent = t("enable");
        start.onclick = function () {
          phone.openAccessibilitySettings();
          closeSheet();
        };
      }
    }
    start.onclick = function () {
      try { if (phone.startScreenGuide(S.lang === "ar")) return closeSheet(); } catch (_) {}
      showDisabled();
    };
    pane.append(el("p", "", t(handsFree ? "live_explain" : "live_intro")), steps, el("p", "live-note", t(handsFree ? "live_share" : "live_note")));
    if (handsFree) {
      start.textContent = t("live_manual");
      var controls = el("div", "live-options"), voice = el("button", "live-voice", t("live_voice"));
      voice.type = "button";
      voice.onclick = function () {
        try { if (phone.startLiveVoice(S.lang === "ar")) return closeSheet(); } catch (_) {}
        var st = phoneStatus();
        if (st && !st.accessibility) return showDisabled();
        var warn = pane.querySelector('[role="alert"]') || el("p", "live-note");
        warn.setAttribute("role", "alert");
        warn.textContent = t("live_mic");
        pane.insertBefore(warn, controls);
      };
      controls.append(voice, start);
      pane.appendChild(controls);
    } else pane.appendChild(start);
    openSheet(t("live_title")).appendChild(pane);
  }

  function textTask(name, guide) {
    var form = el("form", "chart-form"), input = el("textarea");
    input.dir = "auto"; input.rows = 8; input.maxLength = guide ? 6000 : 12000; input.required = true;
    input.placeholder = t(guide ? "guide_task" : "skill_input");
    input.setAttribute("aria-label", input.placeholder);
    if (guide) form.appendChild(el("small", "", t("guide_note")));
    form.append(input, el("button", "btn go", t(guide ? "guide_run" : "run_skill")));
    form.onsubmit = function (e) {
      e.preventDefault();
      closeSheet();
      send(t(guide ? "guide" : "run_skill") + ": " + name + "\n" + input.value, null, true);
    };
    openSheet(name).appendChild(form);
  }

  function openCatalog(draft) {
    var pane = el("div"), form = el("form", "catalog-search"), query = el("input");
    query.dir = "auto"; query.type = "search"; query.maxLength = 96;
    query.placeholder = t("catalog_query"); query.setAttribute("aria-label", query.placeholder);
    form.append(query, el("button", "btn go", t("catalog_go")));
    var results = el("div", "card"), status = el("p", "about"), more = el("button", "btn wide", t("catalog_more"));
    status.setAttribute("role", "status"); more.hidden = true;
    pane.append(form, results, status, more);
    openSheet(t("browse_skills")).appendChild(pane);
    var sequence = 0, seen = new Set(), next = "";
    function load(page) {
      var id = ++sequence;
      more.hidden = true;
      status.textContent = t("d_catalog") + "…";
      if (!page) { results.replaceChildren(); seen.clear(); }
      api("/api/assistant/catalog", page ? {page: page} : {query: query.value.trim()}).then(function (data) {
        if (id !== sequence || !pane.isConnected) return;
        var installed = new Map((data.installed || []).map(item => [item.source, item]));
        var writing = new Set(data.writing || []);
        Array.from(installed.keys()).concat(data.catalog_ids || []).forEach(function (source) {
          if (seen.has(source) || !/^[\w-]+\/[\w-]+$/.test(source)) return;
          seen.add(source);
          var local = installed.get(source);
          var label = local ? WORDS[S.lang].catalog_labels[local.name] : "";
          var entry = row(label || source.split("/")[1], source);
          var buttons = el("div", "catalog-actions");
          if (local || writing.has(source)) {
            var use = el("button", "btn small", t(local ? "skill_use" : "catalog_apply"));
            use.onclick = function () {
              if (local) draft(t("request_skill", {name: source}));
              else textTask(source, true);
            };
            buttons.appendChild(use);
          }
          var view = el("button", "catalog-detail", t("catalog_detail"));
          view.onclick = function () {
            var url = "https://clawhub.ai/" + source;
            if (phone && phone.openBrowserPage) openBrowserPage(url);
            else window.open(url, "_blank", "noopener");
          };
          buttons.appendChild(view); entry.appendChild(buttons); results.appendChild(entry);
        });
        next = data.next_page || "";
        more.hidden = !next;
        if (data.public_status === "unavailable") status.textContent = t("unavailable") + " · ClawHub";
        else status.textContent = seen.size || next ? "" : t("catalog_empty");
      }).catch(function (error) {
        if (id !== sequence) return;
        status.textContent = error.message;
        more.hidden = !page;
      });
    }
    more.onclick = function () { load(next); };
    form.onsubmit = function (e) { e.preventDefault(); query.blur(); load(""); };
    load("");
  }

  function openLibrary() {
    var body = openSheet(t("library"));
    var pane = el("div");
    body.appendChild(pane);
    function draft(text) {
      closeSheet();
      var input = $("#input");
      input.value = text + input.value;
      grow();
      input.focus();
    }
    function action(title, fn) {
      var b = el("button", "btn wide", t(title));
      b.type = "button";
      b.onclick = fn;
      pane.appendChild(b);
    }
    function list(title, rows, personal) {
      if (!rows.length) return;
      pane.appendChild(el("div", "group", t(title) + " (" + rows.length + ")"));
      var card = el("div", "card");
      rows.forEach(function (item) {
        var r = row(personal ? item.name : WORDS[S.lang].catalog_labels[item.name] || item.name, item.source || "");
        var b = el("button", "btn small", t(item.ready === false ? "unavailable" : "skill_use"));
        b.disabled = item.ready === false;
        b.type = "button";
        b.onclick = function () {
          if (!personal) return draft(t("request_skill", {name: item.source}));
          textTask(item.name, false);
        };
        r.appendChild(b);
        card.appendChild(r);
      });
      pane.appendChild(card);
    }
    action("development", openDevelopment);
    action("browse_skills", function () { openCatalog(draft); });
    api("/api/assistant/skills").then(function (data) {
      if (data.enabled) action("skill_new", function () { draft(t("teach_prompt")); });
      list("saved_skills", data.skills || [], true);
      list("local_skills", data.installed || [], false);
    }).catch(function (e) { pane.appendChild(el("div", "empty-note", e.message)); });
  }

  function ago(seconds) {
    var s = Math.max(0, Date.now() / 1000 - (seconds || 0));
    var ar = S.lang === "ar";
    if (s < 3600) return Math.max(1, Math.round(s / 60)) + (ar ? " د" : " min");
    if (s < 86400) return Math.round(s / 3600) + (ar ? " س" : " h");
    return Math.round(s / 86400) + (ar ? " يوم" : " d");
  }
  function openHistory() {
    var body = openSheet(t("history"));
    var fresh = el("button", "btn go wide", t("new_chat"));
    fresh.type = "button";
    fresh.onclick = function () { closeSheet(); newChat(); };
    api("/api/sessions").then(function (list) {
      if (!list.length) body.appendChild(el("div", "empty-note", t("no_history")));
      else {
        var card = el("div", "card");
        list.slice(0, 60).forEach(function (s) {
          var row = el("div", "history-item" + (s.id === S.sid ? " current" : ""));
          var open = el("button", "open");
          open.type = "button";
          var title = el("b", "", s.title || t("untitled"));
          title.dir = "auto";
          open.appendChild(title);
          open.appendChild(el("small", "", ago(s.updated)));
          open.onclick = function () { closeSheet(); openSession(s.id); };
          var del = el("button", "icon");
          del.type = "button";
          del.setAttribute("aria-label", t("remove"));
          del.innerHTML = icon("trash");
          del.onclick = function () {
            api("/api/sessions/delete", { id: s.id }).then(function () {
              row.remove();
              if (s.id === S.sid) newChat();
            }).catch(function (e) { toast(e.message); });
          };
          row.appendChild(open);
          row.appendChild(del);
          card.appendChild(row);
        });
        body.appendChild(card);
      }
      body.appendChild(fresh);
    }).catch(function (e) { body.appendChild(el("div", "empty-note", e.message)); body.appendChild(fresh); });
  }

  function row(title, sub) {
    var r = el("div", "row");
    var g = el("div", "grow");
    g.appendChild(el("b", "", title));
    if (sub) g.appendChild(el("small", "", sub));
    r.appendChild(g);
    return r;
  }
  function stateOrButton(r, on, onText, label, act) {
    if (on) { r.appendChild(el("span", "state on", onText)); return; }
    var b = el("button", "btn small go", label);
    b.type = "button";
    b.onclick = act;
    r.appendChild(b);
  }
  function toggle(r, checked, change) {
    var w = el("label", "switch");
    var box = el("input");
    box.type = "checkbox";
    box.checked = !!checked;
    box.onchange = function () { change(box.checked, box); };
    w.appendChild(box);
    w.appendChild(el("span"));
    r.appendChild(w);
  }

  function linkTermux() {
    var st = (phoneStatus() || {}).termux || {};
    if (!st.installed) { phone.termuxSetup(""); return; }
    var allowed = st.allowed ? Promise.resolve() : new Promise(function (done) {
      if (phone.termuxAllow) phone.termuxAllow();
      var tries = 0;
      var timer = setInterval(function () {
        if (((phoneStatus() || {}).termux || {}).allowed || ++tries > 20) { clearInterval(timer); done(); }
      }, 1000);
    });
    allowed.then(function () { return api("/api/termux/link", {}); }).then(function (d) {
      var ok = ((phoneStatus() || {}).termux || {}).allowed && phone.termuxRunVisible && phone.termuxRunVisible(d.command) === "started";
      if (ok) { toast(t("termux_wait"), 7000); return; }
      return api("/api/termux/link", {}).then(function (again) {       // the token is single use
        phone.termuxSetup(again.command);
        toast(t("termux_paste"), 9000);
      });
    }).catch(function (e) { toast(e.message); });
  }

  function openLessons() {
    var body = openSheet(t("lessons"));
    api("/api/assistant/lessons").then(function (d) {
      var list = d.lessons || [];
      if (!list.length) { body.appendChild(el("div", "empty-note", t("no_lessons"))); return; }
      var card = el("div", "card");
      list.forEach(function (item) {
        var r = el("div", "history-item");
        var text = el("div", "open");
        var line = el("b", "", item.lesson);
        line.dir = "auto";
        line.style.whiteSpace = "normal";
        text.appendChild(line);
        var origin = item.origin === "correction" ? t("lesson_correction") : item.origin === "review" ? t("lesson_review") : "";
        var details = [origin, item.about].filter(Boolean).join(" · ");
        if (details) text.appendChild(el("small", "", details));
        var del = el("button", "icon");
        del.type = "button";
        del.setAttribute("aria-label", t("remove"));
        del.innerHTML = icon("trash");
        del.onclick = function () {
          api("/api/assistant/lessons/forget", { id: item.id }).then(function () { r.remove(); })
            .catch(function (e) { toast(e.message); });
        };
        r.appendChild(text);
        r.appendChild(del);
        card.appendChild(r);
      });
      body.appendChild(card);
    }).catch(function (e) { body.appendChild(el("div", "empty-note", e.message)); });
  }

  function openNotificationAccess() {
    api("/api/assistant/open", { page: "notification_access" }).catch(function (e) { toast(e.message); });
  }

  function openDevelopment() {
    var body = openSheet(t("development"));
    if (phone && phone.liveLearning) {
      try {
        var timing = JSON.parse(phone.liveLearning());
        if (timing && Number.isFinite(timing.verified)) {
          body.appendChild(el("div", "group", t("live_learning")));
          var metrics = el("div", "card");
          ["verified", "trials", "changes", "resets"].forEach(function (key) {
            metrics.appendChild(row(t(key === "resets" ? "live_reverts" : "live_" + key), String(timing[key])));
          });
          metrics.appendChild(row(t("live_first"), t("ms", {n: timing.firstMs})));
          metrics.appendChild(row(t("live_last"), timing.testedAt ? new Date(timing.testedAt).toLocaleString(S.lang) : t("dev_pending")));
          body.appendChild(metrics);
          body.appendChild(el("div", "empty-note", t("live_training_note")));
        }
      } catch (_) { /* Timing data is optional on earlier builds. */ }
    }
    api("/api/assistant/development").then(function (data) {
      var history = data.history || [];
      var latest = history[history.length - 1];
      var card = el("div", "card");
      if (latest && window.MusabCharts) {
        var benchmark = window.MusabCharts.benchmark(latest.active_benchmark, [t("dev_fixed"), t("dev_before"), t("dev_after")]);
        if (benchmark) body.appendChild(benchmark);
      }
      body.appendChild(card);
      card.appendChild(row(t("dev_version"), String(data.build)));
      card.appendChild(row(t("dev_real"), String(data.live_comparisons || 0)));
      if (data.personal) {
        card.appendChild(row(t("dev_private"), String(data.personal.examples)));
        card.appendChild(row(t("dev_trained"), String(data.personal.features)));
      }
      var job = data.background;
      var stamp = job && job.at ? new Date(job.at * 1000).toLocaleString(S.lang) : t("dev_pending");
      card.appendChild(row(t("dev_background"), stamp));
      if (job && job.programs) {
        var programs = job.programs;
        card.appendChild(row(programs.library_error ? t("dev_library_error")
          : t("dev_checked", {n: programs.checked, r: programs.restored}), t("ms", {n: job.duration_ms})));
        if (programs.unavailable) card.appendChild(row(t("dev_broken"), String(programs.unavailable)));
      }
      if (latest && Number.isFinite(latest.duration_ms)) {
        card.appendChild(row(t("dev_runtime"), t("ms", { n: latest.duration_ms })));
      }
      var runs = history.filter(h => Number.isFinite(h.duration_ms) && h.at > 0).slice(-12);
      if (runs.length >= 2 && window.MusabCharts) {
        var dates = new Intl.DateTimeFormat(S.lang, {month: "short", day: "numeric", hour: "2-digit", minute: "2-digit"});
        var times = window.MusabCharts.figure({kind: "line", title: t("dev_cycle"), category: t("dev_version"),
          labels: runs.map(h => String(h.build) + " · " + dates.format(h.at * 1000)),
          series: [{name: t("ms", {n: ""}).trim(), values: runs.map(h => String(h.duration_ms))}]}, S.lang);
        if (times) body.appendChild(times);
      }
      body.appendChild(el("div", "group", t("dev_learned") + " (" + data.instructions.length + ")"));
      var rules = el("div", "card");
      data.instructions.forEach(function (item) {
        rules.appendChild(row(item.when, WORDS[S.lang].dev_targets[item.suggest] || item.suggest));
      });
      body.appendChild(rules);
    }).catch(function (e) { body.appendChild(el("div", "empty-note", e.message)); });
  }

  function openSettings() {
    var body = openSheet(t("settings"));
    var st = phoneStatus();

    // --- readiness: only on the phone
    if (st) {
      body.appendChild(el("div", "group", t("g_ready")));
      var ready = el("div", "card");
      var r = row(t("a11y"), t("a11y_sub"));
      stateOrButton(r, st.accessibility, t("on"), t("enable"), function () { phone.openAccessibilitySettings(); });
      ready.appendChild(r);
      var notif = row(t("notif"), t("notif_sub"));
      if (st.notification_access === undefined) notif.id = "row-notif";      // an older app: the engine tells
      else stateOrButton(notif, st.notification_access, t("on"), t("enable"), openNotificationAccess);
      ready.appendChild(notif);
      r = row(t("mic"));
      stateOrButton(r, st.microphone, t("on"), t("enable"), function () { phone.listen(S.lang === "ar" ? "ar" : ""); });
      ready.appendChild(r);
      r = row(t("contacts"));
      stateOrButton(r, st.contacts, t("on"), t("enable"), function () { phone.allowContacts(); });
      ready.appendChild(r);
      r = row(t("location"));
      stateOrButton(r, st.location, t("on"), t("enable"), function () { phone.allowLocation(); });
      ready.appendChild(r);
      r = row(t("engines"), t("engines_sub"));
      stateOrButton(r, st.termux && st.termux.up, t("ready"), t("set_up"), linkTermux);
      ready.appendChild(r);
      body.appendChild(ready);
      if (phone.setupAll) {
        var all = el("button", "btn wide", t("setup_all"));
        all.type = "button";
        all.onclick = function () { closeSheet(); phone.setupAll(); };
        body.appendChild(all);
      }
    }

    // --- my details
    body.appendChild(el("div", "group", t("g_me")));
    var mine = el("div", "card");
    body.appendChild(mine);
    var note = el("div", "about", t("me_note"));
    body.appendChild(note);

    // --- accounts
    var accountsTitle = el("div", "group", t("g_accounts"));
    var accounts = el("div", "card");
    accounts.id = "accounts";
    body.appendChild(accountsTitle);
    body.appendChild(accounts);

    // --- behaviour
    body.appendChild(el("div", "group", t("g_behaviour")));
    var how = el("div", "card");
    var confirmRow = row(t("confirm"), t("confirm_sub"));
    how.appendChild(confirmRow);
    if (phone && phone.floatingAssistant) {
      var bubble = row(t("bubble"), t("bubble_sub"));
      toggle(bubble, store("ma.bubble") === "1", function (on) {
        store("ma.bubble", on ? "1" : "");
        phone.floatingAssistant(on, on);
      });
      how.appendChild(bubble);
    }
    var langRow = row(t("language"));
    var pick = el("select");
    [["", t("lang_auto")], ["ar", "العربية"], ["en", "English"]].forEach(function (o) {
      var opt = el("option", "", o[1]);
      opt.value = o[0];
      pick.appendChild(opt);
    });
    pick.value = (S.state && S.state.settings && S.state.settings.lang) || "";
    pick.onchange = function () { api("/api/settings", { lang: pick.value }).then(function () { location.reload(); }); };
    langRow.appendChild(pick);
    how.appendChild(langRow);
    var learnt = row(t("lessons"), t("lessons_sub"));
    var more = el("button", "btn small", "›");
    more.type = "button";
    more.onclick = openLessons;
    learnt.appendChild(more);
    how.appendChild(learnt);
    var development = row(t("development"), t("development_sub"));
    stateOrButton(development, false, "", t("development"), openDevelopment);
    how.appendChild(development);
    if (phone && phone.openTaskMemory) {
      var skills = row(t("skills"));
      var go = el("button", "btn small", "›");
      go.type = "button";
      go.onclick = function () { phone.openTaskMemory(); };
      skills.appendChild(go);
      how.appendChild(skills);
    }
    body.appendChild(how);
    body.appendChild(el("div", "about", "MusabAI " + ((S.state && S.state.version) || "")));

    api("/api/assistant").then(function (d) {
      S.me = d;
      (d.fields || []).forEach(function (f) {
        var r2 = el("div", "row");
        var lab = el("label", "", t("f_" + f));
        var input = el("input");
        input.type = f === "email" ? "email" : f === "phone" ? "tel" : "text";
        input.dir = "auto";
        input.value = (d.profile || {})[f] || "";
        input.id = "f-" + f;
        lab.htmlFor = input.id;
        input.onchange = function () {
          var change = {};
          change[f] = input.value;
          api("/api/assistant", { profile: change }).then(function (now) { S.me = now; toast(t("saved"), 1200); })
            .catch(function (e) { toast(e.message); });
        };
        r2.appendChild(lab);
        r2.appendChild(input);
        mine.appendChild(r2);
      });
      toggle(confirmRow, d.confirm, function (on, box) {
        api("/api/assistant", { confirm: on }).then(function (now) { S.me = now; })
          .catch(function (e) { box.checked = !on; toast(e.message); });
      });
      var nrow = $("#row-notif");
      if (nrow) stateOrButton(nrow, !!(d.node || {}).notifications, t("on"), t("enable"), openNotificationAccess);
    }).catch(function (e) { mine.appendChild(el("div", "empty-note", e.message)); });

    api("/api/connectors").then(function (d) {
      var shown = 0;
      (d.connectors || []).forEach(function (c) {
        if (["gmail", "calendar", "drive", "github"].indexOf(c.id) < 0) return;
        shown++;
        var r3 = row(t(c.id));
        if (c.status === "unavailable" || c.status === "not_configured") { r3.appendChild(el("span", "state", t("unavailable"))); accounts.appendChild(r3); return; }
        var linked = c.status === "connected";
        if (linked) r3.appendChild(el("span", "state on", t("connected")));
        var b = el("button", "btn small" + (linked ? "" : " go"), t(linked ? "disconnect" : "connect"));
        b.type = "button";
        b.onclick = function () {
          b.disabled = true;
          api("/api/connectors/" + (linked ? "disconnect" : "connect"), { provider: c.id }).then(function (res) {
            if (res.status === "authorizing") toast(t("approve_browser"), 6000);
            closeSheet();
          }).catch(function (e) { b.disabled = false; toast(e.message); });
        };
        r3.appendChild(b);
        accounts.appendChild(r3);
      });
      if (!shown) { accountsTitle.remove(); accounts.remove(); }
    }).catch(function () { accountsTitle.remove(); accounts.remove(); });
  }

  // ------------------------------------------------------------------ composer
  function grow() {
    var input = $("#input");
    input.style.height = "auto";
    input.style.height = Math.min(150, input.scrollHeight) + "px";
  }
  function wire() {
    $("#open-history").innerHTML = icon("menu");
    $("#new-chat").innerHTML = icon("plus");
    $("#open-settings").innerHTML = icon("gear");
    $("#sheet-close").innerHTML = icon("close");
    $("#mic").innerHTML = icon("mic");
    $("#attach").innerHTML = icon("clip");
    $("#attach").onclick = function () { $("#picker").click(); };
    $("#picker").onchange = function () {
      var picked = this.files || [];
      for (var i = 0; i < picked.length; i++) attach(picked[i]);
      this.value = "";
    };
    $("#send").innerHTML = icon("send");
    $("#send").setAttribute("aria-label", t("send"));
    $("#input").placeholder = t("placeholder");
    $("#mic").hidden = !(phone && phone.listen);

    $("#open-history").onclick = openHistory;
    $("#new-chat").onclick = newChat;
    $("#open-settings").onclick = openSettings;
    $("#sheet-close").onclick = closeSheet;
    $("#sheet").onclick = function (e) { if (e.target === $("#sheet")) closeSheet(); };
    $("#mic").onclick = function () { phone.listen(S.lang === "ar" ? "ar" : ""); };
    $("#input").addEventListener("input", function () { grow(); if ($("#input").value) hideReplies(); });
    $("#input").addEventListener("keydown", function (e) {
      var touch = "ontouchstart" in window;
      if (e.key === "Enter" && !e.shiftKey && !touch) { e.preventDefault(); send($("#input").value); }
    });
    $("#composer").addEventListener("submit", function (e) {
      e.preventDefault();
      if (S.busy) stop(); else send($("#input").value);
    });
    // Open public sources in the same native browser the assistant can read on the next turn.
    $("#messages").addEventListener("click", function (e) {
      var a = e.target.closest ? e.target.closest("a[href]") : null;
      if (!a) return;
      if (phone && phone.openBrowserPage && /^https?:\/\//i.test(a.href)) {
        e.preventDefault();
        browserLast = null;
        openBrowserPage(a.href);
        return;
      }
      if (phone && phone.openUrl) { e.preventDefault(); phone.openUrl(a.href); }
    });
    document.addEventListener("visibilitychange", function () {
      if (document.hidden) return;
      renderSetup();
      browserRenew(false);
    });
  }

  // ------------------------------------------------------------------ the app speaks to the page
  window.onPhoneVoice = function (text) {
    var input = $("#input");
    if (input.value.trim()) { input.value = input.value.replace(/\s*$/, " ") + text; grow(); input.focus(); }
    else send(text);
  };
  function takeShared() {
    var d = null;
    try { d = phone && phone.takeShared ? JSON.parse(phone.takeShared() || "null") : null; } catch (_) { d = null; }
    if (!d || (!d.text && !(d.files || []).length)) return;
    (d.files || []).forEach(function (p) { S.files.push({ path: p, name: baseName(p) }); });
    renderAttached();
    var input = $("#input");
    if (d.text) input.value = d.text;
    grow();
    input.focus();
    toast(t("shared"), 4500);
  }
  function takeAction() {
    var a = "";
    try { a = phone && phone.takeAction ? phone.takeAction() : ""; } catch (_) { a = ""; }
    if (!a) return;
    newChat();
    if (a === "voice" && phone.listen) setTimeout(function () { phone.listen(S.lang === "ar" ? "ar" : ""); }, 400);
  }
  window.onPhoneShared = function () { takeShared(); takeAction(); };
  window.onPhoneAccess = function () { renderSetup(); };
  window.openMusabConnectors = function () { openSettings(); };

  function paintBars() {
    try {
      if (!(phone && phone.theme)) return;
      var dark = window.matchMedia("(prefers-color-scheme: dark)").matches;
      phone.theme(getComputedStyle(document.documentElement).getPropertyValue("--bg").trim() || (dark ? "#101214" : "#f6f6f3"), dark);
    } catch (_) { /* older app */ }
  }
  function startTermux() {
    // Once linked, the engines' host starts with the app.
    var st = (phoneStatus() || {}).termux;
    if (!st) return;
    if (st.up) { store("ma.termux", "1"); return; }
    if (st.installed && st.allowed && store("ma.termux") && phone.termuxStart) { try { phone.termuxStart(); } catch (_) { /* later */ } }
  }

  // ------------------------------------------------------------------ start
  function language(setting) {
    var lang = setting || (/^ar/i.test(navigator.language || "") ? "ar" : "en");
    S.lang = WORDS[lang] ? lang : "en";
    document.documentElement.lang = S.lang;
    document.documentElement.dir = S.lang === "ar" ? "rtl" : "ltr";
  }
  function start() {
    // The screen is there at once, in the phone's language; the engine's answer then fills in the rest.
    language(store("ma.lang"));
    wire();
    renderHome();
    paintBars();
    // Android can rebind accessibility a few seconds after a package update.
    if (!$("#setup").hidden) {
      [2500, 9000].forEach(function (delay) {
        setTimeout(function () { if (!$("#setup").hidden) renderSetup(); }, delay);
      });
    }
    api("/api/state").then(function (state) {
      S.state = state;
      var before = S.lang;
      var chosen = (state.settings && state.settings.lang) || "";
      store("ma.lang", chosen);
      language(chosen);
      if (S.lang !== before) { $("#input").placeholder = t("placeholder"); renderHome(); }
      connect();
      startTermux();
      api("/api/assistant").then(function (d) { S.me = d; greet(); }).catch(function () {});
      var last = store("ma.session");
      var opened = last ? openSession(last) : Promise.resolve();
      opened.then(function () {
        takeShared();
        takeAction();
        if (/[?&]connections=1/.test(location.search)) openSettings();
      });
    }).catch(function () {
      $("#hello-sub").textContent = t("offline");
    });
  }
  window.MusabAssistant = { doing: doing, words: WORDS };
  start();
})();
