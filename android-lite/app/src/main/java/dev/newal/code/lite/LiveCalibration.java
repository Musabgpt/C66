package dev.newal.code.lite;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

/** Local numbers only. A timer never requests a wake lock or activates speech or accessibility. */
final class LiveCalibration {
    private static final String KEY = "timing.v1";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SharedPreferences store;
    private final LiveTiming timing;
    private final Runnable minute = new Runnable() {
        @Override public void run() {
            if (timing.evaluate()) persist(true);
            handler.postDelayed(this, 60_000L);
        }
    };

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("live_calibration", Context.MODE_PRIVATE);
    }

    LiveCalibration(Context context) {
        store = prefs(context);
        timing = new LiveTiming(store.getString(KEY, ""));
        handler.postDelayed(minute, 60_000L);
    }

    void close() { handler.removeCallbacks(minute); }

    int start() { return timing.start(); }

    void success(int start, int slot) {
        timing.success(start, slot);
        persist(false);
    }

    void timeout() {
        timing.timeout();
        persist(false);
    }

    private void persist(boolean tested) {
        SharedPreferences.Editor edit = store.edit().putString(KEY, timing.save());
        if (tested) edit.putLong("testedAt", System.currentTimeMillis());
        edit.apply();
    }

    static String report(Context context) {
        try {
            SharedPreferences store = prefs(context);
            LiveTiming data = new LiveTiming(store.getString(KEY, ""));
            return new JSONObject().put("verified", data.verified).put("trials", data.trials)
                    .put("changes", data.changes).put("resets", data.resets)
                    .put("firstMs", LiveTiming.SLOTS[data.first])
                    .put("testedAt", store.getLong("testedAt", 0L)).toString();
        } catch (Exception unavailable) { return "{}"; }
    }

    String spoken(boolean arabic) {
        if (arabic) return "تأكدت من فتح التطبيقات " + timing.verified + " مرة. أجريت " + timing.trials
                + " اختبارات للتوقيت، وعدّلت التوقيت " + timing.changes + " مرة. مرات الرجوع " + timing.resets + ".";
        return timing.verified + " verified launches, " + timing.trials + " timing evaluations, "
                + timing.changes + " adjustments and " + timing.resets + " rollbacks.";
    }
}
