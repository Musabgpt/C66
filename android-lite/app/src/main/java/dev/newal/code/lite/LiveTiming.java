package dev.newal.code.lite;

/**
 * Learn which early foreground checks can be omitted. Training samples are only
 * collected on full schedules. Each sample is the first matching slot, never a
 * package, label, transcript or screen. All policies keep the same tail and deadline.
 */
final class LiveTiming {
    static final int[] SLOTS = {45, 105, 200, 320};
    static final int LIMIT = 48;
    static final int MINIMUM = 8;
    static final int DEFAULT = 0;
    private final StringBuilder history = new StringBuilder();
    int first, fresh, trials, changes, resets, failures, verified;

    LiveTiming(String saved) {
        if (saved == null || saved.length() > 160) return;
        String[] fields = saved.split(",", -1);
        if (fields.length != 8 || !fields[0].matches("[0-3]{0,48}")) return;
        int[] values = new int[7];
        for (int i = 0; i < values.length; i++) {
            if (!fields[i + 1].matches("[0-9]{1,9}")) return;
            values[i] = Integer.parseInt(fields[i + 1]);
        }
        if (values[0] > 2 || values[1] > fields[0].length() || values[5] > 1
                || (values[0] != DEFAULT && fields[0].length() < MINIMUM)) return;
        history.append(fields[0]);
        first = values[0]; fresh = values[1]; trials = values[2]; changes = values[3];
        resets = values[4]; failures = values[5]; verified = values[6];
    }

    String save() {
        return history + "," + first + "," + fresh + "," + trials + "," + changes + "," + resets
                + "," + failures + "," + verified;
    }

    int start() { return verified % 4 == 0 ? DEFAULT : first; }

    void success(int start, int slot) {
        failures = 0;
        verified++;
        if (start != DEFAULT) return;
        if (history.length() >= LIMIT) history.deleteCharAt(0);
        history.append((char) ('0' + Math.max(0, Math.min(3, slot))));
        fresh = Math.min(fresh + 1, LIMIT);
    }

    void timeout() {
        if (first == DEFAULT || ++failures < 2) return;
        resets++;
        first = failures = fresh = 0;
        history.setLength(0);
    }

    // A late first check incurs its full delay. Each needless lookup costs one
    // probe (a 15-point penalty). We never learn to skip the verification itself.
    private int score(int begin, boolean holdout) {
        int total = 0;
        for (int i = 0; i < history.length(); i++) {
            if (((i + 1) % 4 == 0) != holdout) continue;
            int ready = history.charAt(i) - '0';
            int found = Math.max(begin, ready);
            total += SLOTS[found] - SLOTS[ready] + 15 * (found - begin);
        }
        return total;
    }

    boolean evaluate() {
        if (history.length() < MINIMUM || fresh < 4) return false;
        trials++;
        fresh = 0;
        int best = first;
        for (int i = 0; i <= 2; i++) {
            if (score(i, false) < score(best, false)) best = i;
        }
        if (best != first && score(best, true) < score(first, true)
                && score(best, true) <= score(DEFAULT, true)) {
            first = best;
            changes++;
            failures = 0;
        }
        return true;
    }
}
