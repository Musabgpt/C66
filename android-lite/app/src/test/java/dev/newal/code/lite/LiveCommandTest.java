package dev.newal.code.lite;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class LiveCommandTest {
    @Test public void numbersAndKeysAreDistinct() {
        List<String> labels = Arrays.asList("٣", "Plus", "×", "مِسَاوَاة");
        assertEquals(3, LiveCommand.number(LiveCommand.parse("اضغط رقم ٣").get(0).value));
        assertEquals(-1, LiveCommand.number("3"));
        assertEquals(0, LiveCommand.match(labels, "3", false));
        LiveCommand point = LiveCommand.parse("أين زر الجمع؟").get(0);
        assertEquals(LiveCommand.Kind.POINT, point.kind);
        assertEquals(1, LiveCommand.match(labels, point.value, true));
        assertEquals(2, LiveCommand.match(labels, "الضرب", false));
        assertEquals(3, LiveCommand.match(labels, "equals", false));
        assertEquals("عليه", LiveCommand.parse("اضغط عليه").get(0).value);
        assertEquals("it", LiveCommand.parse("Tap it.").get(0).value);
    }

    @Test public void actionsNeedAnExactUniqueLabel() {
        List<String> labels = Arrays.asList("New file", "New folder", "إفتح", "افتح");
        assertEquals(-2, LiveCommand.match(labels, "new", true));
        assertEquals(0, LiveCommand.match(labels, "file", true));
        assertEquals(-1, LiveCommand.match(labels, "file", false));
        assertEquals(-2, LiveCommand.match(labels, "افتح", false));
        assertEquals(-1, LiveCommand.match(labels, "", true));
    }

    @Test public void voiceCanSwitchAppsAndSearchButNeverTreatDictationAsAnotherCommand() {
        List<LiveCommand> tasks = LiveCommand.parse("يا مصعب، افتح لي واتساب وابحث عن سارة");
        assertEquals(2, tasks.size());
        assertEquals(LiveCommand.Kind.OPEN, tasks.get(0).kind);
        assertEquals("واتساب", tasks.get(0).value);
        assertEquals(LiveCommand.Kind.SEARCH, tasks.get(1).kind);
        assertEquals("سارة", tasks.get(1).value);
        List<LiveCommand> typed = LiveCommand.parse("Open ChatGPT and type New York then tap send");
        assertEquals(2, typed.size());
        assertEquals("New York then tap send", typed.get(1).value);
        assertEquals("خطة ثم افتح بريد", LiveCommand.parse("ابحث عن خطة ثم افتح بريد").get(0).value);
        assertEquals("7", LiveCommand.key(LiveCommand.parse("افتح الحاسبة ثم اضغط سبعة").get(1).value));
        assertEquals(3, LiveCommand.number("رقم تلاتة"));
        assertEquals(LiveCommand.Kind.CLOSE, LiveCommand.parse("يا مصعب أوقف الاستماع").get(0).kind);
        assertTrue(LiveCommand.isSearch("com.example:id/search_bar"));
        assertTrue(LiveCommand.isSearch("البحث في البريد"));
        assertFalse(LiveCommand.isSearch("research"));
        assertFalse(LiveCommand.isSearch("searchable"));
    }

    @Test public void explicitBrowserRequestsKeepPathCaseAndCannotBecomeAppCommands() {
        LiveCommand site = LiveCommand.parse("افتح موقع example.org/Books?Q=Alef").get(0);
        assertEquals(LiveCommand.Kind.WEB, site.kind);
        assertEquals("https://example.org/Books?Q=Alef", site.value);
        assertEquals("https://example.org", LiveCommand.parse("open website example dot org").get(0).value);
        assertEquals("https://example.org", LiveCommand.parse("افتح موقع example نقطة org").get(0).value);
        assertEquals(LiveCommand.Kind.TYPE, LiveCommand.parse("اكتب افتح موقع example.org").get(0).kind);
        for (String raw : Arrays.asList("file:///private", "https://user:pass@example.org", "javascript:alert(1)",
                "example.org then tap settings", "https://example.org\\@evil.com")) {
            assertTrue(raw, LiveCommand.parse("open website " + raw).isEmpty());
        }
    }

    @Test public void keypadGlyphsAreBoundToTheButtonThatActuallyDisplaysThem() {
        List<String> labels = Arrays.asList("الحساب", "الحساب", "۹", "ضرب");
        List<String> symbols = Arrays.asList("", "=", "9", "×");
        assertEquals(1, LiveCommand.match(labels, symbols, "equals", false));
        assertEquals(-1, LiveCommand.match(labels, "equals", false));
        assertEquals(2, LiveCommand.match(labels, symbols, "٩", false));
        assertEquals(3, LiveCommand.match(labels, symbols, "times", false));
        assertEquals(-2, LiveCommand.match(labels, symbols, "الحساب", false));
        assertEquals(-2, LiveCommand.match(Arrays.asList("equals", "الحساب"), Arrays.asList("", "="), "=", false));
    }

    @Test public void questionsAreLocalOnlyForUnambiguousControlsOnAnActualKeypad() {
        List<String> labels = Arrays.asList("۱", "۲", "الحساب", "زائد", "ضرب");
        List<String> symbols = Arrays.asList("1", "2", "=", "+", "×");
        assertEquals(4, LiveCommand.localGuide(labels, symbols, "Which button multiplies two numbers?"));
        assertEquals(3, LiveCommand.localGuide(labels, symbols, "كيف أجمع رقمين هنا؟"));
        assertEquals(4, LiveCommand.localGuide(labels, symbols, "أي مفتاح للضرب؟"));
        assertEquals(-1, LiveCommand.localGuide(labels, symbols, "add or multiply?"));
        assertEquals(-1, LiveCommand.localGuide(labels, symbols, "لا أريد الجمع"));
        assertEquals(-1, LiveCommand.localGuide(Arrays.asList("Add contact"), Arrays.asList("+"), "add a number"));
    }

    @Test public void dictationIsOpaqueAndMixedSequencesAreRejected() {
        String text = "أهلاً ثم اضغط إرسال";
        List<LiveCommand> type = LiveCommand.parse("اكتب " + text);
        assertEquals(1, type.size());
        assertEquals(LiveCommand.Kind.TYPE, type.get(0).kind);
        assertEquals(text, type.get(0).value);
        assertTrue(LiveCommand.parse("tap 2 then open calculator").isEmpty());
        assertTrue(LiveCommand.parse("tap 1 then type hello").isEmpty());
        assertTrue(LiveCommand.parse("tap 1 then tap 1 then tap 1 then tap 1 then tap 1 then tap 1 then tap 1 then tap 1 then tap 1 then tap 1 then tap 1").isEmpty());
        assertEquals(6, LiveCommand.parse("tap 2 then tap 9 then tap times then tap 1 then tap 7 then tap equals").size());
        assertEquals(2, LiveCommand.parse("انقر ٣ ثم اضغط يساوي").size());
    }

    @Test public void missingLanguagePacksFallBackWithoutFakingAnotherTurn() {
        LiveSpeech s = new LiveSpeech(true);
        assertEquals("ar", s.language());
        assertFalse(s.fallback(6));
        assertTrue(s.fallback(12));
        assertEquals("ar-SA", s.language());
        assertTrue(s.fallback(13));
        assertEquals("ar-EG", s.language());
        assertFalse(s.fallback(12));
        s.listening(false);
        s.listening(true);
        assertEquals(0, s.resumed);
        s.answered(true);
        s.listening(false);
        s.listening(false);
        assertEquals(1, s.resumed);
        assertEquals(1, s.spoken);
        s.answered(false);
        s.listening(false);
        assertEquals(2, s.resumed);
        assertEquals(1, s.speechErrors);
        assertEquals(1, s.spoken);
    }

    @Test public void googleSearchIsNotTheGeminiConversation() {
        String google = "com.google.android.googlequicksearchbox";
        String chat = "com.google.android.apps.search.assistant.surfaces.voice.robin.main.MainActivity";
        assertTrue(LiveCommand.geminiWindow(google, chat));
        assertFalse(LiveCommand.geminiWindow(google, "com.google.android.googlequicksearchbox.SearchActivity"));
        assertFalse(LiveCommand.geminiWindow("com.example", chat));
        assertFalse(LiveCommand.geminiWindow(google, null));
    }

    @Test public void editsAreLiteralBoundedAndExpire() {
        LiveDraft draft = new LiveDraft("موعدنا", "", 1000L);
        LiveCommand add = LiveCommand.parse("أضف للنص غدًا ثم اضغط إرسال").get(0);
        assertEquals(LiveCommand.Kind.APPEND, add.kind);
        assertEquals("موعدنا غدًا ثم اضغط إرسال", draft.proposed(add, 1010L));
        assertNull(draft.proposed(add, 91001L));
        assertNull(draft.proposed(LiveCommand.parse("tap send").get(0), 1100L));
        assertEquals("", draft.proposed(LiveCommand.parse("تراجع عن الإملاء").get(0), 1100L));
        LiveDraft edited = new LiveDraft("See you", "Hello", 0L);
        assertEquals("Hello", edited.proposed(LiveCommand.parse("undo edit").get(0), 1));
        assertEquals("Case Then Tap Send", edited.proposed(LiveCommand.parse("replace text with Case Then Tap Send").get(0), 1));
        assertEquals("الموعد الخميس", edited.proposed(LiveCommand.parse("صحّح النص الموعد الخميس").get(0), 1));
        assertNull(new LiveDraft(new String(new char[999]).replace((char) 0, 'x'), "", 0)
                .proposed(LiveCommand.parse("append more").get(0), 1));
        assertTrue(LiveCommand.parse("open gmail then undo typing").isEmpty());
    }

    @Test public void consentAndSensitiveControlsNeedAUserTap() {
        for (String label : Arrays.asList("إرسال", "تأكيد الدفع", "Allow", "com.example:id/button_delete", "تسجيل الدخول", "BUY NOW"))
            assertTrue(label, LiveCommand.review(label));
        for (String label : Arrays.asList("7", "ضرب", "Calendar", "Payment history"))
            assertFalse(label, LiveCommand.review(label));
        assertEquals(LiveCommand.Kind.CANCEL, LiveCommand.parse("توقّف").get(0).kind);
    }
}
