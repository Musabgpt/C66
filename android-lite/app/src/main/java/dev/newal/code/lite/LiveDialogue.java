package dev.newal.code.lite;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.ArrayList;
import java.util.Locale;

/** An explicit, foreground conversation. Each utterance has its own identity, timeout and result. */
final class LiveDialogue {
    final LiveVoiceService owner;
    private final LiveScreenGuide guide;
    private final LiveBar bar;
    private final LiveSpeech stats;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SpeechRecognizer mic;
    private TextToSpeech speaker;
    private boolean ready, closed, working;
    private int turn, errors, silent;
    private long lastResult;
    private String lastWords = "";

    LiveDialogue(LiveVoiceService service, LiveScreenGuide guide, LiveBar bar) {
        this.owner = service;
        this.guide = guide;
        this.bar = bar;
        this.stats = new LiveSpeech(guide.ar);
        service.speech = stats;
    }

    void start() {
        try {
            speaker = new TextToSpeech(owner, result -> ui.post(() -> {
                if (closed || speaker == null || result != TextToSpeech.SUCCESS) return;
                Locale language = guide.ar ? Locale.forLanguageTag("ar") : Locale.ENGLISH;
                if (speaker.setLanguage(language) < 0
                        && speaker.setLanguage(Locale.forLanguageTag(guide.ar ? "ar-SA" : "en-US")) < 0) return;
                speaker.setSpeechRate(1.08f);
                speaker.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {}
                    @Override public void onDone(String id) { ui.post(() -> spoken(id, true)); }
                    @Override public void onError(String id) { ui.post(() -> spoken(id, false)); }
                });
                ready = true;
            }));
        } catch (RuntimeException ignored) { /* captions remain available */ }
        bar.setStatus(guide.t("قل «افتح الحاسبة» أو «أوقف الاستماع»", "Say “open calculator” or “stop listening”"));
        listen(false);
    }

    void close() {
        if (closed) return;
        closed = true;
        turn++;
        ui.removeCallbacksAndMessages(null);
        releaseMic();
        if (speaker != null) {
            try { speaker.stop(); speaker.shutdown(); } catch (RuntimeException ignored) {}
            speaker = null;
        }
        bar.recording(false);
    }

    private void releaseMic() {
        SpeechRecognizer old = mic;
        mic = null;
        if (old != null) {
            try { old.cancel(); } catch (RuntimeException ignored) {}
            try { old.destroy(); } catch (RuntimeException ignored) {}
        }
    }

    boolean listening() { return mic != null; }
    private boolean current(int id) { return !closed && turn == id; }
    private boolean hearing(int id) { return current(id) && mic != null; }

    private void listen(boolean interrupt) {
        if (closed || working != interrupt) return;
        if (!guide.available()) { guide.stop(); return; }
        int id = ++turn;
        releaseMic();
        stats.phase = "starting";
        bar.dialogue(guide.t("يتهيأ", "Ready"), false);
        try {
            mic = SpeechRecognizer.createSpeechRecognizer(owner);
            mic.setRecognitionListener(new Listener(id, interrupt));
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, stats.language())
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            mic.startListening(intent);
            ui.postDelayed(() -> { if (hearing(id)) recover(id, interrupt, SpeechRecognizer.ERROR_SPEECH_TIMEOUT); }, 24000);
        } catch (RuntimeException e) { recover(id, interrupt, SpeechRecognizer.ERROR_CLIENT); }
    }

    private void recover(int id, boolean interrupt, int code) {
        if (!current(id)) return;
        int next = ++turn;
        releaseMic();
        stats.phase = "retry";
        if (stats.fallback(code)) {
            ui.postDelayed(() -> { if (current(next)) listen(interrupt); }, 350);
            return;
        }
        boolean quiet = code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || code == SpeechRecognizer.ERROR_NO_MATCH;
        if (quiet) silent++;
        else errors++;
        if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS || errors >= 4) {
            guide.stop();
            bar.setStatus((code == 12 || code == 13
                    ? guide.t("اللغة غير متاحة في خدمة النطق", "Language unavailable in speech service")
                    : guide.t("توقّف الصوت. تحقّق من الميكروفون وخدمة النطق", "Voice stopped. Check microphone and speech service."))
                    + " (" + code + ")");
            return;
        }
        bar.dialogue(guide.t("يتهيأ", "Ready"), false);
        long delay = quiet ? Math.min(1600, 160L + silent * 120L) : 350L * errors;
        ui.postDelayed(() -> { if (current(next)) listen(interrupt); }, delay);
    }

    void reply(String spoken) {
        if (closed) return;
        working = false;
        int id = ++turn;
        releaseMic();
        if (ready && speaker != null && spoken != null && !spoken.isEmpty()) {
            stats.phase = "speaking";
            bar.dialogue(guide.t("يردّ", "Speaking"), false);
            String answer = spoken.substring(0, Math.min(450, spoken.length()));
            try {
                if (speaker.speak(answer, TextToSpeech.QUEUE_FLUSH, null, String.valueOf(id)) == TextToSpeech.SUCCESS) {
                    ui.postDelayed(() -> {
                        if (current(id)) { speaker.stop(); spoken(String.valueOf(id), false); }
                    }, Math.min(38000, 3000 + answer.length() * 115));
                    return;
                }
            } catch (RuntimeException ignored) { ready = false; }
        }
        spoken(String.valueOf(id), false);
    }

    private void spoken(String id, boolean completed) {
        if (closed || !String.valueOf(turn).equals(id)) return;
        stats.answered(completed);
        int next = ++turn;
        ui.postDelayed(() -> { if (current(next)) listen(false); }, 200);
    }

    private final class Listener implements RecognitionListener {
        final int id;
        final boolean interrupt;
        Listener(int id, boolean interrupt) { this.id = id; this.interrupt = interrupt; }
        private String words(Bundle b) {
            ArrayList<String> list = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            return list == null || list.isEmpty() ? "" : list.get(0).trim();
        }
        @Override public void onReadyForSpeech(Bundle b) {
            if (!hearing(id)) return;
            stats.listening(interrupt);
            bar.dialogue(guide.t("يستمع", "Listening"), true);
        }
        @Override public void onError(int code) { if (hearing(id)) recover(id, interrupt, code); }
        @Override public void onPartialResults(Bundle b) {
            if (!hearing(id)) return;
            String text = words(b);
            if (!interrupt && !text.isEmpty()) bar.setStatus(text);
        }
        @Override public void onResults(Bundle b) {
            if (!hearing(id)) return;
            if (!guide.available()) { guide.stop(); return; }
            String text = words(b);
            long now = SystemClock.elapsedRealtime();
            if (text.isEmpty() || (text.equals(lastWords) && now - lastResult < 650)) {
                recover(id, interrupt, SpeechRecognizer.ERROR_NO_MATCH);
                return;
            }
            lastResult = now;
            lastWords = text;
            stats.received++;
            stats.phase = "executing";
            errors = silent = 0;
            int mark = ++turn;
            releaseMic();
            working = true;
            bar.dialogue(guide.t("ينفّذ", "Working"), false);
            guide.heard(text);
            // While waiting on a slow operation the user can say stop or change the request.
            ui.postDelayed(() -> { if (current(mark) && working) listen(true); }, 750);
        }
        @Override public void onBeginningOfSpeech() {}
        @Override public void onEndOfSpeech() {}
        @Override public void onRmsChanged(float value) {}
        @Override public void onBufferReceived(byte[] audio) {}
        @Override public void onEvent(int event, Bundle extras) {}
    }
}
