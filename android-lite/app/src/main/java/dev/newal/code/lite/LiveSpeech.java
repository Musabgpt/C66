package dev.newal.code.lite;

/** Per-session state. Diagnostics contain no audio, transcript, app names or device identifiers. */
final class LiveSpeech {
    private final String[] locales;
    private int index;
    int lastError, ready, received, spoken, resumed, speechErrors;
    boolean waitingToResume;
    String phase = "starting";

    LiveSpeech(boolean arabic) {
        locales = arabic ? new String[]{"ar", "ar-SA", "ar-EG"} : new String[]{"en", "en-US", "en-GB"};
    }

    String language() { return locales[index]; }

    boolean fallback(int error) {
        lastError = error;
        // Android's ERROR_LANGUAGE_NOT_SUPPORTED and ERROR_LANGUAGE_UNAVAILABLE.
        if ((error != 12 && error != 13) || index + 1 >= locales.length) return false;
        index++;
        return true;
    }

    void listening(boolean interrupt) {
        ready++;
        phase = interrupt ? "interruptible" : "listening";
        if (!interrupt && waitingToResume) {
            waitingToResume = false;
            resumed++;
        }
    }

    void answered(boolean completed) {
        if (completed) spoken++;
        else speechErrors++;
        waitingToResume = true;
        phase = "resuming";
    }

    String diagnostics() {
        return "LiveSpeech phase=" + phase + " locale=" + language() + " ready=" + ready
                + " received=" + received + " spoken=" + spoken + " resumed=" + resumed
                + " lastError=" + lastError + " speechErrors=" + speechErrors;
    }
}
