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

    @Test public void consentAndSensitiveControlsNeedAUserTap() {
        for (String label : Arrays.asList("إرسال", "تأكيد الدفع", "Allow", "com.example:id/button_delete", "تسجيل الدخول", "BUY NOW"))
            assertTrue(label, LiveCommand.review(label));
        for (String label : Arrays.asList("7", "ضرب", "Calendar", "Payment history"))
            assertFalse(label, LiveCommand.review(label));
        assertEquals(LiveCommand.Kind.CANCEL, LiveCommand.parse("توقّف").get(0).kind);
    }
}
