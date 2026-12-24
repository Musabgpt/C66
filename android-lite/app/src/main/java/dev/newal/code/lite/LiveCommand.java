package dev.newal.code.lite;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parse an explicit command from the live bar. Never parse the text of another app as a command. */
final class LiveCommand {
    enum Kind { MARK, HIDE, POINT, TAP, TYPE, REPLACE, APPEND, UNDO, OPEN, WEB, SEARCH, SCROLL, BACK, HOME, CANCEL, CLOSE, HELP }
    final Kind kind;
    final String value;

    private LiveCommand(Kind kind, String value) {
        this.kind = kind;
        this.value = value;
    }

    private static final Pattern TYPE = Pattern.compile("^(?:اكتب|أكتب|type|enter text)\\s+(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern REPLACE = Pattern.compile(
            "^(?:صحح النص|صحّح النص|بدل النص|بدّل النص|استبدل النص|غير النص|غيّر النص|replace (?:the )?(?:text|draft))"
                    + "(?:\\s+(?:بـ|ب|إلى|الى|with|to))?\\s+(.+)$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern APPEND = Pattern.compile(
            "^(?:أضف للنص|اضف للنص|أضف إلى النص|اضف الى النص|أكمل النص|اكمل النص|append|add to (?:the )?draft)\\s+(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern SEARCH = Pattern.compile(
            "^(?:ابحث|إبحث|دور|دوّر|فتش|search)(?:\\s+(?:عن|علي|على|for))?\\s+(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern FOLLOW = Pattern.compile(
            "(?:[,،]?\\s+(?:ثم|وبعدين|بعدين|then|and then|and)\\s+|[,،]?\\s+و\\s*)(?=(?:اضغط|انقر|اكتب|أكتب|ابحث|دور|فتش|مرر|اظهر|أظهر|tap|type|search|scroll|show)\\s+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PREFACE = Pattern.compile(
            "^(?:(?:يا )?مصعب[,،]?\\s+|hey musab[,،]?\\s+)?(?:من فضلك |لو سمحت |ممكن |please )?", Pattern.CASE_INSENSITIVE);
    private static final Pattern WEBSITE = Pattern.compile(
            "^(?:(?:افتح|إفتح|أفتح)\\s+(?:موقع|صفحة|رابط)|open (?:website|page|site)|browse to)\\s+(.+)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern POINT = Pattern.compile(
            "^(?:وين|اين|دلني علي|اشرح لي مكان|حدد|وريني|ارني|show me|find|highlight|where is|point to) (?:زر |the |button )?(.+)$");
    private static final Pattern TAP = Pattern.compile("^(?:اضغط|انقر|اكبس|المس|tap|click|press) (?:علي |زر |the |button )?(.+)$");
    private static final Pattern OPEN = Pattern.compile("^(?:افتح|افتحلي|شغل|شغلي|open|launch) (?:لي )?(?:تطبيق |برنامج |app )?(.+)$");
    private static final Pattern END_PUNCTUATION = Pattern.compile("[.،,!?؟]+$");
    private static final Pattern OPERATOR = Pattern.compile("ال(?:جمع|زائد|ضرب|طرح|ناقص|قسمه|مساواه|يساوي)");
    private static final Pattern MATH_WORDS = Pattern.compile(
            "(?<![\\p{L}])(?:multiply|multiplies|multiplication|times|divide|divides|division|subtract|subtracts|minus|"
                    + "plus|add|adds|addition|sum|equals|equal|(?:ال|لل)?(?:ضرب|جمع|طرح|قسمه|زائد|ناقص|يساوي)|"
                    + "اضرب|اجمع|اطرح|اقسم)(?![\\p{L}])");
    private static final Pattern REVIEW = Pattern.compile(
            "(?:^|[^\\p{L}])(?:send|submit|publish|post|share|delete|erase|remove|uninstall|buy|order|checkout|pay|transfer|"
                    + "subscribe|purchase|confirm|accept|agree|allow|authorize|grant|install|call|dial|sign in|log in|"
                    + "ارسال|ارسل|نشر|انشر|مشاركه|شارك|ازاله|حذف|احذف|الغاء التثبيت|شراء|اشتر|الدفع|دفع|ادفع|تحويل|"
                    + "تاكيد|اكد|تثبيت|السماح|سماح|موافق|اوافق|اتصل|اتصال|اشتراك|تسجيل الدخول)(?:$|[^\\p{L}])");

    static String fold(String s) {
        String text = END_PUNCTUATION.matcher(TextFold.fold(s)).replaceAll("").trim();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int digit = Character.digit(c, 10);
            out.append(digit >= 0 ? (char) ('0' + digit) : c);
        }
        return out.toString();
    }

    static boolean review(String label) {
        return REVIEW.matcher(fold(label).replace('_', ' ')).find();
    }

    // Gemini's launcher hands off to this specific activity of the Google app on some phones.
    static boolean geminiWindow(CharSequence pkg, CharSequence activity) {
        return pkg != null && activity != null && "com.google.android.googlequicksearchbox".contentEquals(pkg)
                && "com.google.android.apps.search.assistant.surfaces.voice.robin.main.MainActivity".contentEquals(activity);
    }

    static boolean isSearch(String label) {
        String clean = fold(label).replace('_', ' ').replace('/', ' ').replace(':', ' ');
        return Pattern.compile("(?:^|\\s)(?:بحث|البحث|ابحث|search)(?:$|\\s)").matcher(clean).find();
    }

    static int number(String text) {
        String value = fold(text);
        if (value.startsWith("رقم ") || value.startsWith("number ")) {
            String spoken = value.substring(value.indexOf(' ') + 1);
            String[] words = {"", "واحد|واحده|one", "اثنين|اثنان|اتنين|تنين|two", "ثلاثه|تلاته|ثلاث|تلات|three",
                    "اربعه|اربع|four", "خمسه|خمس|five", "سته|ست|six", "سبعه|سبع|seven",
                    "ثمانيه|تمانيه|ثمان|eight", "تسعه|تسع|nine", "عشره|عشر|ten"};
            if (!spoken.isEmpty() && !Character.isDigit(spoken.charAt(0))) {
                for (int n = 1; n < words.length; n++) if (spoken.matches(words[n])) return n;
            }
        }
        if (!value.matches("(?:#|رقم |number |no )\\s*[0-9]{1,2}")) return -1;
        return Integer.parseInt(value.replaceAll("[^0-9]", ""));
    }

    static List<LiveCommand> parse(String phrase) {
        List<LiveCommand> result = new ArrayList<>();
        if (phrase == null || phrase.length() > 1000) return result;
        phrase = PREFACE.matcher(phrase.trim()).replaceFirst("").trim();
        Matcher typing = TYPE.matcher(phrase.trim());
        if (typing.matches()) {
            // Dictation is opaque. A "then" in the passage cannot become an action.
            result.add(new LiveCommand(Kind.TYPE, typing.group(1)));
            return result;
        }
        Matcher replace = REPLACE.matcher(phrase);
        if (replace.matches()) {
            result.add(new LiveCommand(Kind.REPLACE, replace.group(1)));
            return result;
        }
        Matcher append = APPEND.matcher(phrase);
        if (append.matches()) {
            result.add(new LiveCommand(Kind.APPEND, append.group(1)));
            return result;
        }
        if (fold(phrase).matches("تراجع عن الكتابه|تراجع عن الاملاء|تراجع عن التعديل|undo (?:dictation|typing|edit)")) {
            result.add(new LiveCommand(Kind.UNDO, ""));
            return result;
        }
        Matcher search = SEARCH.matcher(phrase);
        if (search.matches()) {
            result.add(new LiveCommand(Kind.SEARCH, search.group(1)));
            return result;
        }
        Matcher site = WEBSITE.matcher(phrase.trim());
        if (site.matches()) {
            // Leave case-sensitive paths and query parameters untouched.
            String url = site.group(1).trim().replaceAll("(?i)\\s+(?:dot|نقطة|نقطه)\\s+", ".");
            if (url.matches(".*[\\s\\p{Cntrl}\\\\].*")) return result;
            if (!url.contains("://")) url = "https://" + url;
            try {
                java.net.URI uri = java.net.URI.create(url);
                if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                        || uri.getHost() == null || uri.getRawUserInfo() != null) return result;
                result.add(new LiveCommand(Kind.WEB, url));
            } catch (IllegalArgumentException malformed) { /* no app fallback for invalid addresses */ }
            return result;
        }
        String[] follow = FOLLOW.split(phrase, 2);
        if (follow.length == 2) {
            LiveCommand launch = one(fold(follow[0]));
            if (launch.kind == Kind.OPEN && !launch.value.matches(".* (?:ثم|then|بعدين) .*")) {
                List<LiveCommand> next = parse(follow[1]);
                if (next.isEmpty() || next.size() > 9) return result;
                for (LiveCommand c : next) {
                    if (c.kind != Kind.MARK && c.kind != Kind.POINT && c.kind != Kind.TAP && c.kind != Kind.TYPE
                            && c.kind != Kind.SEARCH && c.kind != Kind.SCROLL) return result;
                }
                result.add(launch);
                result.addAll(next);
                return result;
            }
        }
        String[] parts = fold(phrase).split("\\s+(?:ثم|وبعدين|بعدين|then|and then)\\s+", -1);
        if (parts.length > 10) return result;
        for (String part : parts) {
            LiveCommand cmd = one(part);
            if (parts.length > 1 && (cmd.kind != Kind.TAP && cmd.kind != Kind.POINT && cmd.kind != Kind.SCROLL)) {
                return new ArrayList<>();
            }
            result.add(cmd);
        }
        return result;
    }

    private static LiveCommand one(String part) {
        if (part.matches("توقف|وقف|توقف الان|وقف الان|الغاء|الغي|بس|خلاص|stop|cancel|pause")) return new LiveCommand(Kind.CANCEL, "");
        if (part.matches("انهي الجلسه|انه الجلسه|انهاء الجلسه|اغلق المساعد|اوقف الاستماع|وقف الاستماع|توقف عن الاستماع|exit|end session|stop listening")) return new LiveCommand(Kind.CLOSE, "");
        if (part.matches("رقم الازرار|اظهر الارقام|الارقام|رقم الشاشه|ارني الازرار|show numbers|numbers|number buttons"))
            return new LiveCommand(Kind.MARK, "");
        if (part.matches("اخف الارقام|اخفي الارقام|اخف العلامات|hide numbers|hide|clear marks"))
            return new LiveCommand(Kind.HIDE, "");
        if (part.matches("رجوع|ارجع|للخلف|ارجع للخلف|ارجع لورا|ارجع خطوه|back|go back")) return new LiveCommand(Kind.BACK, "");
        if (part.matches("الشاشه الرئيسيه|الرئيسيه|ارجع للشاشه الرئيسيه|روح علي الرئيسيه|home|go home")) return new LiveCommand(Kind.HOME, "");
        if (part.matches("انزل|للاسفل|مرر (الي )?(الاسفل|للاسفل|لتحت)|scroll down|page down"))
            return new LiveCommand(Kind.SCROLL, "down");
        if (part.matches("اصعد|للاعلي|اطلع|مرر (الي )?(الاعلي|للاعلي|لفوق)|scroll up|page up"))
            return new LiveCommand(Kind.SCROLL, "up");
        Matcher match = POINT.matcher(part);
        if (match.matches()) return new LiveCommand(Kind.POINT, match.group(1));
        match = TAP.matcher(part);
        if (match.matches()) return new LiveCommand(Kind.TAP, match.group(1));
        match = OPEN.matcher(part);
        if (match.matches()) return new LiveCommand(Kind.OPEN, match.group(1));
        return new LiveCommand(Kind.HELP, part);
    }

    static String key(String label) {
        String f = fold(label);
        if (OPERATOR.matcher(f).matches()) f = f.substring(2);
        switch (f) {
            case "صفر": case "zero": return "0";
            case "واحد": case "one": return "1";
            case "اثنين": case "اتنين": case "تنين": case "two": return "2";
            case "ثلاثه": case "تلاته": case "three": return "3";
            case "اربعه": case "four": return "4";
            case "خمسه": case "five": return "5";
            case "سته": case "six": return "6";
            case "سبعه": case "seven": return "7";
            case "ثمانيه": case "تمانيه": case "eight": return "8";
            case "تسعه": case "nine": return "9";
            case "بحث": case "البحث": case "ابحث": case "search": case "search here": return "search";
            case "محادثه جديده": case "دردشه جديده": case "new chat": case "new conversation": return "new chat";
            case "كتابه رساله": case "انشاء رساله": case "compose": case "compose email": return "compose";
            case "plus": case "جمع": case "زائد": return "+";
            case "minus": case "ناقص": case "طرح": case "−": return "-";
            case "ضرب": case "في": case "multiply": case "times": case "*": case "×": return "×";
            case "divide": case "قسمه": case "/": case "÷": return "÷";
            case "يساوي": case "مساواه": case "equals": case "equal": return "=";
            default: return f;
        }
    }

    /** For a question only. This lookup can point, never dispatch an action. */
    static int localGuide(List<String> labels, List<String> symbols, String question) {
        String query = fold(question);
        if (query.matches(".*(?:^| )(?:not|never|except|لا|ليس|بدون|غير)(?: |$).*")) return -1;
        Matcher point = POINT.matcher(query);
        if (point.matches()) {
            int direct = match(labels, symbols, point.group(1), true);
            if (direct >= 0) return direct;
        }
        // Understand an operator only on a screen which actually has a numeric keypad.
        if (!symbols.contains("1") || !symbols.contains("2") || !symbols.contains("=")) return -1;
        Matcher words = MATH_WORDS.matcher(query);
        String operation = "";
        while (words.find()) {
            String word = words.group();
            if (word.startsWith("لل")) word = word.substring(2);
            switch (word) {
                case "اجمع": case "add": case "adds": case "addition": case "sum": word = "+"; break;
                case "اطرح": case "subtract": case "subtracts": word = "-"; break;
                case "اضرب": case "multiplies": case "multiplication": word = "×"; break;
                case "اقسم": case "divides": case "division": word = "÷"; break;
            }
            String next = key(word);
            if (!operation.isEmpty() && !operation.equals(next)) return -1;
            operation = next;
        }
        return operation.isEmpty() ? -1 : match(labels, symbols, operation, false);
    }

    /** Tapping is exact. In guide mode a unique partial label may also be highlighted. */
    static int match(List<String> labels, String query, boolean guide) {
        return match(labels, null, query, guide);
    }

    static int match(List<String> labels, List<String> symbols, String query, boolean guide) {
        String wanted = key(query);
        if (wanted.isEmpty()) return -1;
        int best = -1, partial = -1;
        for (int i = 0; i < labels.size(); i++) {
            String candidate = key(labels.get(i));
            if (candidate.equals(wanted) || (symbols != null && wanted.equals(key(symbols.get(i))))) {
                if (best >= 0) return -2;
                best = i;
            } else if (guide && wanted.length() >= 2 && candidate.contains(wanted)) {
                partial = partial == -1 ? i : -2;
            }
        }
        return best == -1 ? partial : best;
    }
}
