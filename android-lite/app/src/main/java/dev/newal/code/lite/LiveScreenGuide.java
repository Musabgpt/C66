package dev.newal.code.lite;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A visible, user-started session. Only aggregate timing data survives the session. */
final class LiveScreenGuide {
    private final PhoneControlService service;
    final boolean ar;
    private final LiveBar bar;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private final ExecutorService adviser = Executors.newSingleThreadExecutor();
    private final Runnable expire;
    private volatile boolean closed;
    private volatile int revision;
    private int originalEvents;
    private long originalTimeout;
    private boolean subscribed, registered, numbering, executing, refreshing, dirty;
    private long started;
    private LiveWindow marked;
    private boolean awaitingGemini;
    private volatile int geminiWindow = -1;
    private LiveWindow draftWindow;
    private LiveDraft draft;
    private final Runnable forgetDraft = () -> { draft = null; draftWindow = null; };
    private LiveWindow.Button pointed, expectedClick;
    private SpeechRecognizer mic;
    private LiveDialogue dialogue;
    private boolean acceptingSpeech;
    private int remainingVoiceTurns;
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { service.endGuide(); }
    };

    LiveScreenGuide(PhoneControlService service, boolean arabic) {
        this.service = service;
        ar = arabic;
        bar = new LiveBar(service, this);
        expire = service::endGuide;
    }

    String t(String arabic, String english) { return ar ? arabic : english; }

    boolean available() { return !closed && LiveWindow.unlocked(service); }

    void startDialogue(LiveVoiceService owner) {
        if (dialogue != null && dialogue.owner == owner) return;
        stop();
        dialogue = new LiveDialogue(owner, this, bar);
        dialogue.start();
    }

    void voiceServiceStopped(LiveVoiceService owner) {
        if (dialogue != null && dialogue.owner == owner) {
            dialogue.close();
            dialogue = null;
            stop();
        }
    }

    private void leaveDialogue() {
        dialogueHistory.clear();
        if (dialogue == null) return;
        LiveDialogue former = dialogue;
        dialogue = null;
        former.close();
        former.owner.finishSession();
    }

    void heard(String text) {
        if (dialogue == null || !available()) return;
        acceptingSpeech = true;
        try {
            String folded = LiveCommand.fold(text);
            if (folded.matches("ارشدني .+|guide me .+")) {
                submit(text.replaceFirst("(?i)^(?:[اأ]رشدني|guide me)\\s+", ""), true);
            } else submit(text, false);
        } finally { acceptingSpeech = false; }
    }

    private void result(String status, String spoken) {
        bar.setStatus(status);
        if (dialogue != null) dialogue.reply(spoken);
    }

    private void result(String message) { result(message, message); }

    void show() {
        if (!LiveWindow.unlocked(service)) throw new IllegalStateException("Display locked");
        bar.attach();
        AccessibilityServiceInfo info = service.getServiceInfo();
        originalEvents = info.eventTypes;
        originalTimeout = info.notificationTimeout;
        info.eventTypes |= AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED | AccessibilityEvent.TYPE_WINDOWS_CHANGED
                | AccessibilityEvent.TYPE_VIEW_SCROLLED | AccessibilityEvent.TYPE_VIEW_CLICKED;
        info.notificationTimeout = 65;
        service.setServiceInfo(info);
        subscribed = true;
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) service.registerReceiver(screenOff, filter, Context.RECEIVER_NOT_EXPORTED);
        else service.registerReceiver(screenOff, filter);
        registered = true;
        bar.setStatus(t("مباشر · اضغط هنا لنقل الشريط", "Live · tap here to move the bar"));
        keepAlive();
    }

    private void keepAlive() {
        ui.removeCallbacks(expire);
        ui.postDelayed(expire, 5 * 60_000L);
    }

    void close() {
        if (closed) return;
        forgetDraft.run();
        closed = true;
        revision++;
        ui.removeCallbacksAndMessages(null);
        endMic();
        leaveDialogue();
        reader.shutdownNow();
        adviser.shutdownNow();
        if (registered) service.unregisterReceiver(screenOff);
        if (subscribed) {
            try {
                AccessibilityServiceInfo info = service.getServiceInfo();
                if (info != null) {
                    info.eventTypes = originalEvents;
                    info.notificationTimeout = originalTimeout;
                    service.setServiceInfo(info);
                }
            } catch (RuntimeException ignored) { /* already unbound */ }
        }
        marked = null;
        pointed = expectedClick = null;
        bar.detach();
    }

    void onEvent(AccessibilityEvent event) {
        if (closed || event == null || bar.editing() || mic != null) return;
        if (awaitingGemini && event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && LiveCommand.geminiWindow(event.getPackageName(), event.getClassName())) {
            geminiWindow = event.getWindowId();
        }
        if (!numbering && pointed == null && !executing) return;
        if (service.getPackageName().equals(event.getPackageName())) {
            for (AccessibilityWindowInfo w : service.getWindows()) {
                if (w.getId() == event.getWindowId() && w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) return;
            }
        }
        if (executing && event.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            AccessibilityNodeInfo source = event.getSource();
            if (expectedClick == null || !expectedClick.node.equals(source)) {
                stop();
                return;
            }
            expectedClick = null;
        }
        if (executing || (!numbering && pointed == null)) return;
        if (refreshing) { dirty = true; return; }
        queueRefresh();
    }

    private boolean refreshQueued;
    private void queueRefresh() {
        if (refreshQueued || closed) return;
        refreshQueued = true;
        ui.postDelayed(refresh, 110);
    }

    private final Runnable refresh = this::refreshMarks;
    private void refreshMarks() {
        refreshQueued = false;
        if (closed || bar.editing() || mic != null || (!numbering && pointed == null)) return;
        refreshing = true;
        int token = revision;
        reader.execute(() -> {
            LiveWindow next = read();
            ui.post(() -> {
                refreshing = false;
                if (closed) return;
                if (token == revision && (numbering || pointed != null)) {
                    if (next == null) {
                        clearMarks();
                        bar.setStatus(t("لا يمكن قراءة هذه النافذة", "This window is unavailable"));
                    } else if (numbering) {
                        showNumbers(next);
                    } else {
                        int index = next.locate(pointed);
                        if (index < 0) clearMarks();
                        else bar.draw(next.buttons, index);
                    }
                }
                if (dirty) { dirty = false; queueRefresh(); }
            });
        });
    }

    private LiveWindow read() {
        try { return LiveWindow.read(service); }
        catch (RuntimeException gone) { return null; }
    }

    private void clearMarks() {
        numbering = false;
        marked = null;
        pointed = null;
        ui.removeCallbacks(refresh);
        refreshQueued = dirty = false;
        bar.draw(Collections.emptyList(), -1);
    }

    private void showNumbers(LiveWindow screen) {
        boolean changed = marked == null || marked.buttons.size() != screen.buttons.size() || marked.windowId != screen.windowId;
        if (!changed) for (int i = 0; i < screen.buttons.size(); i++) {
            if (!screen.buttons.get(i).same(marked.buttons.get(i))) { changed = true; break; }
        }
        if (!changed) return;
        marked = screen;
        numbering = true;
        pointed = null;
        bar.draw(screen.buttons, -1);
        bar.setStatus(screen.buttons.isEmpty() ? t("لا توجد أزرار مسمّاة", "No labelled buttons")
                : t("قل «اضغط رقم ٣» · ", "Say “tap number 3” · ") + screen.buttons.size());
    }

    private void highlight(LiveWindow screen, int index) {
        marked = screen;
        numbering = false;
        pointed = screen.buttons.get(index);
        bar.draw(screen.buttons, index);
    }

    void beginEdit() {
        awaitingGemini = false;
        geminiWindow = -1;
        if (!acceptingSpeech) leaveDialogue();
        keepAlive();
        revision++;
        remainingVoiceTurns = 0;
        executing = false;
        expectedClick = null;
        endMic();
    }

    void stop() {
        forgetDraft.run();
        leaveDialogue();
        beginEdit();
        bar.editing(false);
        clearMarks();
        bar.setStatus(t("توقف · جاهز لأمر جديد", "Stopped · ready for a new command"));
    }

    void toggleNumbers() {
        bar.editing(false);
        beginEdit();
        if (numbering) {
            clearMarks();
            bar.setStatus(t("أخفيت الأرقام", "Numbers hidden"));
        } else submit("show numbers", false);
    }

    private boolean valid(int token) { return !closed && token == revision; }

    void submit(String text, boolean ask) {
        submit(text, ask, 0);
    }

    private void submit(String text, boolean ask, int extraTurns) {
        beginEdit();
        int token = revision;
        started = SystemClock.elapsedRealtime();
        List<LiveCommand> plan = LiveCommand.parse(text);
        if (!ask && plan.size() == 1 && LiveDraft.edit(plan.get(0).kind)) {
            clearMarks();
            correctDraft(token, plan.get(0));
            return;
        }
        forgetDraft.run();
        if (!ask && LiveCommand.fold(text).matches("ماذا تعلمت|ايش تعلمت|تقرير التعلم|تقرير التطوير الذاتي|what did you learn|learning report")) {
            clearMarks();
            result(service.calibration.spoken(ar));
            return;
        }
        if (ask) {
            clearMarks();
            bar.setStatus(t("أراجع أسماء الأزرار…", "Checking button labels…"));
            ui.postDelayed(() -> inspect(token, screen -> advise(token, text, screen)), 165);
            return;
        }
        if (plan.isEmpty() || plan.get(0).kind == LiveCommand.Kind.HELP) {
            String greeting = ar ? QuickPhoneActions.conversationalReply(text) : null;
            if (greeting != null) result(greeting);
            else if (dialogue != null && !plan.isEmpty()) converse(token, text);
            else result(t("جرّب «أين زر البحث» أو «اضغط رقم ٣» أو استخدم «أرشدني»",
                    "Try “find search”, “tap number 3” or Guide me"));
            return;
        }
        LiveCommand cmd = plan.get(0);
        switch (cmd.kind) {
            case CANCEL: stop(); return;
            case CLOSE: service.endGuide(); return;
            case HIDE: clearMarks(); result(t("أخفيت الأرقام", "Numbers hidden")); return;
            case WEB:
                clearMarks();
                visit(token, cmd.value);
                return;
            case OPEN:
                clearMarks();
                launch(token, plan);
                return;
            case HOME: case BACK:
                clearMarks();
                boolean ok = service.performGlobalAction(cmd.kind == LiveCommand.Kind.HOME ?
                        AccessibilityService.GLOBAL_ACTION_HOME : AccessibilityService.GLOBAL_ACTION_BACK);
                result(ok ? t("تم الانتقال", "Navigated") : t("تعذّر الانتقال", "Navigation unavailable"));
                return;
            default: break;
        }
        final LiveWindow reference = marked;
        final LiveWindow.Button last = pointed;
        clearMarks();
        remainingVoiceTurns = extraTurns;
        executing = true;
        bar.setStatus(t("أتحقق من الشاشة…", "Checking the screen…"));
        ui.postDelayed(() -> step(token, plan, 0, -1, reference, last), 135);
    }

    private interface UseWindow { void run(LiveWindow screen); }

    private final List<JSONObject> dialogueHistory = new ArrayList<>();

    private void converse(int token, String question) {
        bar.setStatus(t("أفكّر… قل «توقف» للمقاطعة", "Thinking… say “stop” to interrupt"));
        JSONArray prior = new JSONArray(dialogueHistory);
        adviser.execute(() -> {
            if (!valid(token)) return;
            try {
                JSONObject body = new JSONObject().put("question", question).put("language", ar ? "ar" : "en")
                        .put("prior", prior);
                String reply = FloatingAssistantService.localRequest(service, "POST", "/api/assistant/live-answer",
                        body, 35000).getString("answer");
                JSONObject pair = new JSONObject().put("question", question).put("answer", reply);
                ui.post(() -> {
                    if (!valid(token) || dialogue == null) return;
                    if (dialogueHistory.size() >= 4) dialogueHistory.remove(0);
                    dialogueHistory.add(pair);
                    result(reply);
                });
            } catch (Exception failure) {
                ui.post(() -> { if (valid(token)) fail(t("تعذّر الرد. أوامر الهاتف متاحة", "No reply. Phone commands still work.")); });
            }
        });
    }

    private void launch(int token, List<LiveCommand> plan) {
        String label = plan.get(0).value;
        bar.setStatus(t("أفتح ", "Opening ") + label);
        reader.execute(() -> {
            if (!valid(token)) return;
            Intent found;
            try { found = LiveApps.resolve(service, label); }
            catch (RuntimeException missing) { found = null; }
            final Intent intent = found;
            ui.post(() -> {
                if (!valid(token) || !available()) return;
                if (intent == null || intent.getComponent() == null) {
                    fail(t("لم أجد تطبيقًا مطابقًا. قل اسمه كاملًا", "No unique app match. Say its full name."));
                    return;
                }
                try {
                    awaitingGemini = "com.google.android.apps.bard".equals(intent.getComponent().getPackageName());
                    service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    int first = service.calibration.start();
                    waitForApp(token, plan, intent.getComponent().getPackageName(), first, first);
                } catch (RuntimeException blocked) { fail(t("تعذّر فتح التطبيق", "Could not open app")); }
            });
        });
    }

    private void waitForApp(int token, List<LiveCommand> plan, String pkg, int first, int round) {
        int delay = round < LiveTiming.SLOTS.length
                ? LiveTiming.SLOTS[round] - (round == first ? 0 : LiveTiming.SLOTS[round - 1])
                : Math.min(240, 70 + (round - 1) * 25);
        ui.postDelayed(() -> {
            if (!valid(token)) return;
            reader.execute(() -> {
                if (!valid(token)) return;
                String visible;
                try { visible = LiveWindow.launchTarget(service, pkg, geminiWindow); }
                catch (RuntimeException gone) { visible = ""; }
                final String destination = visible;
                boolean arrived = !destination.isEmpty();
                ui.post(() -> {
                    if (!valid(token)) return;
                    if (!arrived) {
                        if (round < 25) waitForApp(token, plan, pkg, first, round + 1);
                        else {
                            service.calibration.timeout();
                            fail(t("لم أتأكد من ظهور التطبيق. أوقفت الخطوات", "App not verified. Steps stopped."));
                        }
                        return;
                    }
                    service.calibration.success(first, round);
                    awaitingGemini = false;
                    if (plan.size() == 1) {
                        String opened = t("فتحت ", "Opened ") + plan.get(0).value;
                        result(opened + " · " + (SystemClock.elapsedRealtime() - started) + t(" مللي ثانية", " ms"), opened);
                    } else waitForControls(token, plan, destination, 0);
                });
            });
        }, delay);
    }

    private void waitForControls(int token, List<LiveCommand> plan, String pkg, int round) {
        ui.postDelayed(() -> {
            if (!valid(token)) return;
            inspect(token, view -> {
                if (!pkg.equals(view.pkg) || (geminiWindow >= 0 && "com.google.android.googlequicksearchbox".equals(pkg)
                        && geminiWindow != view.windowId)) {
                    fail(t("تغيّر التطبيق. توقفت", "App changed. Stopped."));
                    return;
                }
                LiveCommand next = plan.get(1);
                boolean ready = next.kind == LiveCommand.Kind.SEARCH ? view.hasSearchField() || view.searchButton() >= 0
                        : next.kind == LiveCommand.Kind.TYPE ? view.hasInput()
                        : next.kind == LiveCommand.Kind.TAP || next.kind == LiveCommand.Kind.POINT
                        ? LiveCommand.match(view.labels, view.symbols, next.value, next.kind == LiveCommand.Kind.POINT) >= 0
                        : !view.buttons.isEmpty();
                if (!ready && round < 12) { waitForControls(token, plan, pkg, round + 1); return; }
                executing = true;
                step(token, plan, 1, view.windowId, null, null);
            });
        }, round == 0 ? 110 : 195);
    }

    private void startSearch(int token, LiveWindow screen, String query) {
        executing = false;
        expectedClick = null;
        if (screen.hasSearchField()) { enterSearch(token, screen, query); return; }
        int at = screen.searchButton();
        if (at < 0) {
            showNumbers(screen);
            fail(t("لم أجد زر بحث واحدًا. اختر رقمه", "No unique search button. Choose its number."));
            return;
        }
        if (!screen.click(screen.buttons.get(at))) { fail(t("تغيّر زر البحث", "Search button changed")); return; }
        bar.setStatus(t("أنتظر حقل البحث…", "Waiting for search…"));
        waitForSearch(token, screen.pkg, query, 0);
    }

    private void waitForSearch(int token, String pkg, String query, int round) {
        ui.postDelayed(() -> {
            if (!valid(token)) return;
            inspect(token, view -> {
                if (!pkg.equals(view.pkg)) { fail(t("تغيّر التطبيق، لم أكتب شيئًا", "App changed, nothing typed.")); return; }
                if (view.hasSearchField()) enterSearch(token, view, query);
                else if (round < 10) waitForSearch(token, pkg, query, round + 1);
                else fail(t("لم أجد حقل بحث واضحًا", "Could not identify the search field"));
            });
        }, 165);
    }

    private void enterSearch(int token, LiveWindow screen, String query) {
        if (!screen.enterSearch(query)) { fail(t("حقل البحث غير فارغ أو غير متاح", "Search field unavailable or not empty")); return; }
        ui.postDelayed(() -> verifyText(token, screen, query, null, 0), 100);
    }

    private void visit(int token, String address) {
        bar.setStatus(t("أتحقق من العنوان…", "Checking address…"));
        InAppBrowser browser = InAppBrowser.get(service);
        adviser.execute(() -> {
            if (!valid(token)) return;
            boolean accepted;
            try { accepted = browser.acceptsAddress(address); }
            catch (RuntimeException invalid) { accepted = false; }
            final boolean allowed = accepted;
            ui.post(() -> {
                if (!valid(token) || !LiveWindow.unlocked(service)) return;
                if (!allowed) { fail(t("تعذّر التحقق من الرابط العام", "Cannot validate this public link")); return; }
                try {
                    service.startActivity(new Intent(service, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    bar.setStatus(t("أفتح متصفح المحادثة…", "Opening the chat browser…"));
                    ui.postDelayed(() -> visitProgress(token, browser, address, -1, 0), 190);
                } catch (RuntimeException denied) { fail(t("تعذّر إظهار المتصفح", "Cannot show the browser")); }
            });
        });
    }

    private void visitProgress(int token, InAppBrowser browser, String address, int expected, int round) {
        if (!valid(token) || !LiveWindow.unlocked(service)) return;
        try {
            int page = expected < 0 ? browser.openValidatedLivePage(address) : expected;
            if (page < 0 && round >= 22) { fail(t("لم يظهر المتصفح", "Browser did not appear")); return; }
            if (page >= 0) {
                String host = browser.livePageHost(page);
                if (host != null) {
                    if (host.isEmpty()) fail(t("تعذّر تأكيد فتح الصفحة", "Could not verify the page"));
                    else result(t("ظهرت الصفحة · ", "Page visible · ") + host);
                    return;
                }
            }
            if (round >= 80) { fail(t("لم يكتمل التحميل بعد", "Page still loading")); return; }
            ui.postDelayed(() -> visitProgress(token, browser, address, page, round + 1), 180);
        } catch (RuntimeException gone) { fail(t("تعذّر فتح الصفحة", "Page unavailable")); }
    }

    private void correctDraft(int token, LiveCommand edit) {
        LiveWindow original = draftWindow;
        LiveDraft before = draft;
        String proposed = before == null ? null : before.proposed(edit, SystemClock.elapsedRealtime());
        if (original == null || proposed == null) {
            fail(t("لا يوجد إملاء حديث يمكن تعديله", "No recent dictation to edit"));
            return;
        }
        // Allow the live editor to relinquish input focus. A changed field is never overwritten.
        bar.setStatus(t("أراجع النص السابق…", "Checking previous text…"));
        ui.postDelayed(() -> {
            if (!valid(token)) return;
            boolean changed = false;
            try {
                if (draft == before && before.proposed(edit, SystemClock.elapsedRealtime()) != null) {
                    changed = original.replaceOwnText(before.value, proposed);
                }
            } catch (RuntimeException stale) { /* Changed field. Do not retry a write. */ }
            forgetDraft.run();
            if (!changed) {
                fail(t("تغيّر النص أو الحقل. توقفت عن التعديل", "Text or field changed. Edit stopped."));
                return;
            }
            String previous = edit.kind == LiveCommand.Kind.UNDO ? null : before.value;
            ui.postDelayed(() -> verifyText(token, original, proposed, previous, 0), 105);
        }, 135);
    }

    private void verifyText(int token, LiveWindow screen, String text, String previous, int round) {
        if (!valid(token)) return;
        reader.execute(() -> {
            if (!valid(token)) return;
            boolean matched;
            try { matched = screen.containsTypedText(text); }
            catch (RuntimeException gone) { matched = false; }
            final boolean found = matched;
            ui.post(() -> {
                if (!valid(token)) return;
                if (found) {
                    if (previous != null) {
                        draftWindow = screen;
                        draft = new LiveDraft(text, previous, SystemClock.elapsedRealtime());
                        ui.removeCallbacks(forgetDraft);
                        ui.postDelayed(forgetDraft, 90_000L);
                    }
                    result(text.isEmpty() ? t("تراجعت عن الإملاء", "Dictation undone")
                            : t("تأكدت من ظهور النص", "Text verified in the field"));
                } else if (round < 4) {
                    ui.postDelayed(() -> verifyText(token, screen, text, previous, round + 1), 175);
                } else {
                    fail(t("راجع الحقل · لم أتمكّن من تأكيد النص", "Check the field · text could not be verified"));
                }
            });
        });
    }

    private void inspect(int token, UseWindow action) {
        if (!valid(token)) return;
        reader.execute(() -> {
            if (!valid(token)) return;
            LiveWindow screen = read();
            ui.post(() -> {
                if (!valid(token)) return;
                if (screen == null) { fail(t("النافذة محمية أو غير متاحة", "Window protected or unavailable")); return; }
                try { action.run(screen); }
                catch (RuntimeException stale) { fail(t("تغيّرت الشاشة، حاول مجددًا", "Screen changed. Try again.")); }
            });
        });
    }

    private void fail(String message) {
        awaitingGemini = false;
        remainingVoiceTurns = 0;
        executing = false;
        expectedClick = null;
        result(message);
    }

    private void step(int token, List<LiveCommand> plan, int index, int windowId,
                      LiveWindow reference, LiveWindow.Button last) {
        inspect(token, screen -> {
            if (windowId != -1 && windowId != screen.windowId) {
                fail(t("تغيّرت النافذة، أوقفت الخطوات", "Window changed. Steps stopped."));
                return;
            }
            LiveCommand c = plan.get(index);
            if (c.kind == LiveCommand.Kind.MARK) {
                executing = false;
                showNumbers(screen);
                if (dialogue != null) dialogue.reply(t("عدد الأزرار ", "Buttons found ") + screen.buttons.size());
                resumeVoice(token, screen);
                return;
            }
            if (c.kind == LiveCommand.Kind.SEARCH) {
                startSearch(token, screen, c.value);
                return;
            }
            if (c.kind == LiveCommand.Kind.SCROLL) {
                if (!screen.scroll(c.value.equals("down"))) { fail(t("تعذّر التمرير", "Cannot scroll here")); return; }
            } else if (c.kind == LiveCommand.Kind.TYPE) {
                if (!screen.type(c.value)) {
                    fail(t("اختر حقلًا فارغًا غير محمي أولًا", "Select an empty non-private field first"));
                    return;
                }
                executing = false;
                bar.setStatus(t("أتحقق من النص…", "Verifying text…"));
                ui.postDelayed(() -> verifyText(token, screen, c.value, "", 0), 105);
                return;
            } else {
                int number = LiveCommand.number(c.value);
                boolean previous = c.value.matches("عليه|عليها|هذا|هذا الزر|it|that|that one");
                int at;
                if (number >= 0 || previous) {
                    LiveWindow.Button target = previous ? last :
                            reference != null && number > 0 && number <= reference.buttons.size()
                                    ? reference.buttons.get(number - 1) : null;
                    at = target == null ? -1 : screen.locate(target);
                } else at = LiveCommand.match(screen.labels, screen.symbols, c.value, c.kind == LiveCommand.Kind.POINT);
                if (at < 0) {
                    showNumbers(screen);
                    fail(at == -2 ? t("أكثر من تطابق، اختر رقمًا", "Several matches. Choose a number.")
                            : t("لم أجد الزر، اختر من الأرقام الظاهرة", "Not found. Use a visible number."));
                    return;
                }
                LiveWindow.Button button = screen.buttons.get(at);
                highlight(screen, at);
                if (c.kind == LiveCommand.Kind.POINT) {
                    lastPointStatus(at);
                } else {
                    if (LiveCommand.review(button.label) || LiveCommand.review(button.id)) {
                        fail(t("حدّدت الزر، اضغطه بنفسك للتأكيد", "Highlighted. Tap it yourself to confirm."));
                        return;
                    }
                    expectedClick = button;
                    if (!screen.click(button)) {
                        clearMarks();
                        fail(t("تغيّر الزر، لم أضغطه", "Button changed. Nothing pressed."));
                        return;
                    }
                }
            }
            if (index + 1 < plan.size()) {
                bar.setStatus(t("خطوة ", "Step ") + (index + 1) + " / " + plan.size() + t(" · ■ للإيقاف", " · ■ to stop"));
                LiveWindow.Button anchor = pointed;
                ui.postDelayed(() -> {
                    if (!valid(token)) return;
                    if (plan.get(index + 1).kind == LiveCommand.Kind.SCROLL) clearMarks();
                    step(token, plan, index + 1, screen.windowId, reference, anchor);
                }, c.kind == LiveCommand.Kind.SCROLL ? 440 : 215);
            } else {
                executing = false;
                expectedClick = null;
                if (c.kind != LiveCommand.Kind.POINT) {
                    long elapsed = SystemClock.elapsedRealtime() - started;
                    String count = plan.size() == 1 ? (c.kind == LiveCommand.Kind.TAP
                            ? t("أرسلت النقرة · ", "Tap sent · ") : t("طلبت التمرير · ", "Scroll sent · "))
                            : plan.size() + t(" خطوات · ", " steps · ");
                    result(count + elapsed + t(" مللي ثانية", " ms"), t("تم", "Done"));
                    ui.postDelayed(() -> { if (valid(token)) clearMarks(); }, 780);
                }
                resumeVoice(token, screen);
            }
        });
    }

    private void lastPointStatus(int at) {
        result(t("هذا هو الزر ", "Here is button ") + (at + 1) + t(" · قل «اضغط عليه»", " · say “tap it”"),
                t("الزر رقم ", "Button number ") + (at + 1));
    }

    private void advise(int token, String question, LiveWindow snapshot) {
        if (snapshot.buttons.isEmpty()) { fail(t("لا أرى أزرارًا مسمّاة", "No labelled buttons")); return; }
        int local = LiveCommand.localGuide(snapshot.labels, snapshot.symbols, question);
        if (local >= 0 && snapshot.current()) {
            LiveWindow.Button button = snapshot.buttons.get(local);
            highlight(snapshot, local);
            result(t("على الهاتف · ", "On device · ") + button.label + " · "
                    + (SystemClock.elapsedRealtime() - started) + t(" مللي ثانية", " ms"),
                    t("الزر رقم ", "Button number ") + (local + 1));
            return;
        }
        adviser.execute(() -> {
            if (!valid(token)) return;
            try {
                JSONObject payload = new JSONObject().put("question", question).put("labels", new JSONArray(snapshot.labels))
                        .put("language", ar ? "ar" : "en");
                JSONObject answer = FloatingAssistantService.localRequest(service, "POST", "/api/assistant/guide",
                        payload, 35000);
                int chosen = answer.getInt("target") - 1;
                String explanation = answer.getString("hint");
                ui.post(() -> {
                    if (!valid(token)) return;
                    if (chosen < 0 || chosen >= snapshot.buttons.size()) { fail(explanation); return; }
                    inspect(token, fresh -> {
                        int current = fresh.locate(snapshot.buttons.get(chosen));
                        if (current < 0) { fail(t("تغيّرت الشاشة، اسأل مجددًا", "Screen changed. Ask again.")); return; }
                        highlight(fresh, current);
                        result(t("إرشاد النموذج · ", "Model · ") + explanation, t("الزر رقم ", "Button number ") + (current + 1));
                    });
                });
            } catch (Exception e) {
                ui.post(() -> { if (valid(token)) fail(t("تعذّر الإرشاد الذكي · الترقيم متاح", "Guide unavailable · numbering works offline")); });
            }
        });
    }

    private void resumeVoice(int token, LiveWindow screen) {
        if (remainingVoiceTurns <= 0) return;
        ui.postDelayed(() -> {
            if (!valid(token) || remainingVoiceTurns <= 0 || bar.editing() || mic != null) return;
            int left = remainingVoiceTurns;
            remainingVoiceTurns = 0;
            inspect(token, live -> {
                if (live.windowId == screen.windowId && live.pkg.equals(screen.pkg)) voice(left);
            });
        }, 850);
    }

    void voice(int turns) {
        if (dialogue != null) { stop(); return; }
        if (mic != null || remainingVoiceTurns > 0) { stop(); return; }
        if (turns < 1 || turns > 3 || !LiveWindow.unlocked(service)) return;
        bar.editing(false);
        beginEdit();
        if (service.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                || !SpeechRecognizer.isRecognitionAvailable(service)) {
            bar.setStatus(t("فعّل الميكروفون والتعرّف الصوتي أو اكتب أمرًا", "Enable speech and microphone or type a command"));
            return;
        }
        int token = revision;
        try {
            mic = SpeechRecognizer.createSpeechRecognizer(service);
            mic.setRecognitionListener(new Voice(token, turns));
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, ar ? "ar" : "en")
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            bar.recording(true);
            bar.setStatus(turns == 1 ? t("أستمع لأمر واحد…", "Listening for a command…")
                    : t("أستمع · الأوامر المتبقية ", "Listening · turns left ") + turns + t(" · ■ للإيقاف", " · ■ to stop"));
            mic.startListening(intent);
            ui.postDelayed(() -> { if (valid(token) && mic != null) stop(); }, 20_000);
        } catch (RuntimeException e) {
            endMic();
            bar.setStatus(t("تعذّر بدء الصوت، اكتب أمرًا", "Voice unavailable. Type a command."));
        }
    }

    private void endMic() {
        SpeechRecognizer old = mic;
        mic = null;
        if (old != null) {
            try { old.cancel(); old.destroy(); } catch (RuntimeException ignored) {}
            bar.recording(false);
        }
    }

    private final class Voice implements RecognitionListener {
        final int token, turns;
        Voice(int token, int turns) { this.token = token; this.turns = turns; }
        private String first(Bundle data) {
            ArrayList<String> words = data == null ? null : data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            return words == null || words.isEmpty() ? "" : words.get(0).trim();
        }
        public void onPartialResults(Bundle b) {
            String words = first(b);
            if (valid(token) && mic != null && !words.isEmpty()) bar.setStatus(words);
        }
        public void onResults(Bundle b) {
            if (!valid(token) || mic == null) return;
            String text = first(b);
            endMic();
            if (text.isEmpty()) stop();
            else submit(text, false, turns - 1);
        }
        public void onError(int code) {
            if (!valid(token) || mic == null) return;
            endMic();
            bar.setStatus(t("لم ألتقط الأمر، أعد المحاولة أو اكتب", "No command heard. Retry or type."));
        }
        public void onReadyForSpeech(Bundle b) {}
        public void onBeginningOfSpeech() {}
        public void onEndOfSpeech() {}
        public void onRmsChanged(float v) {}
        public void onBufferReceived(byte[] b) {}
        public void onEvent(int event, Bundle b) {}
    }
}
