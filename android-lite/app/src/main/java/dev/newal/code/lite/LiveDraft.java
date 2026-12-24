package dev.newal.code.lite;

/** The last verified dictation only, held in memory for one short correction window. */
final class LiveDraft {
    final String value, previous;
    final long verifiedAt;

    LiveDraft(String value, String previous, long verifiedAt) {
        this.value = value;
        this.previous = previous;
        this.verifiedAt = verifiedAt;
    }

    static boolean edit(LiveCommand.Kind kind) {
        return kind == LiveCommand.Kind.REPLACE || kind == LiveCommand.Kind.APPEND || kind == LiveCommand.Kind.UNDO;
    }

    String proposed(LiveCommand command, long now) {
        if (!edit(command.kind) || now < verifiedAt || now - verifiedAt > 90_000L || value.isEmpty()) return null;
        if (command.kind == LiveCommand.Kind.UNDO) return previous;
        String next = command.kind == LiveCommand.Kind.APPEND ? value + " " + command.value : command.value;
        return next.length() <= 1000 && !next.trim().isEmpty() && !next.equals(value) ? next : null;
    }
}
