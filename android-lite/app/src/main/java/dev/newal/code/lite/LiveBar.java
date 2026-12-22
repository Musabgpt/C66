package dev.newal.code.lite;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** A small, movable control strip plus a separate, entirely touch-through drawing layer. */
final class LiveBar {
    private static final int INK = 0xff092f35, MINT = 0xff91ebd1, WHITE = 0xffffffff;
    private static final int WRAP = WindowManager.LayoutParams.WRAP_CONTENT;
    private static final int FILL = WindowManager.LayoutParams.MATCH_PARENT;
    private final PhoneControlService service;
    private final LiveScreenGuide guide;
    private final WindowManager windows;
    private final LinearLayout bar, editor;
    private final TextView status, numbers, mic;
    private final EditText entry;
    private final Marks marks;
    private final WindowManager.LayoutParams position;
    private boolean bottom;

    LiveBar(PhoneControlService service, LiveScreenGuide guide) {
        this.service = service;
        this.guide = guide;
        windows = service.getSystemService(WindowManager.class);
        bar = new LinearLayout(service);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setLayoutDirection(guide.ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        bar.setBackground(shape(INK, 24));
        bar.setPadding(dp(6), dp(5), dp(6), dp(5));
        bar.setElevation(dp(9));
        status = label("", MINT, 13);
        status.setMaxLines(3);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setMinHeight(dp(31));
        status.setOnClickListener(v -> move());
        bar.addView(status, FILL, WRAP);
        LinearLayout row = new LinearLayout(service);
        row.setBaselineAligned(false);
        bar.addView(row, FILL, WRAP);
        numbers = button(row, "123", guide.t("ترقيم الأزرار", "Number buttons"), 0xff21474e, WHITE,
                v -> guide.toggleNumbers());
        button(row, guide.t("اكتب", "Type"), guide.t("اكتب أمرًا", "Type command"), 0xff21474e, WHITE,
                v -> editing(!editing()));
        mic = button(row, guide.t("صوت", "Voice"), guide.t("أمر صوتي، اضغط مطولًا لثلاثة أوامر", "Voice command, hold for three turns"),
                MINT, INK, v -> guide.voice(1));
        mic.setOnLongClickListener(v -> { guide.voice(3); return true; });
        button(row, "■", guide.t("إيقاف المهمة", "Stop action"), 0xff723f42, 0xffffded7, v -> guide.stop());
        button(row, "×", guide.t("إنهاء الجلسة", "End session"), 0xff21474e, WHITE, v -> service.endGuide());
        editor = new LinearLayout(service);
        editor.setOrientation(LinearLayout.VERTICAL);
        editor.setPadding(dp(6), dp(8), dp(6), dp(4));
        editor.setVisibility(View.GONE);
        bar.addView(editor, FILL, WRAP);
        entry = new EditText(service);
        entry.setSingleLine(true);
        entry.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        entry.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        entry.setHint(guide.t("مثال: أين زر الجمع؟", "Try: where is plus?"));
        entry.setTextColor(INK);
        entry.setTextSize(16);
        entry.setBackground(shape(0xfff1faf8, 13));
        entry.setPadding(dp(11), 0, dp(11), 0);
        entry.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1000)});
        entry.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_GO) return false;
            submit(false);
            return true;
        });
        editor.addView(entry, FILL, dp(49));
        LinearLayout actions = new LinearLayout(service);
        actions.setBaselineAligned(false);
        actions.setPadding(0, dp(6), 0, 0);
        editor.addView(actions, FILL, WRAP);
        button(actions, guide.t("نفّذ", "Run"), guide.t("نفّذ الأمر", "Run command"), MINT, INK, v -> submit(false));
        button(actions, guide.t("أرشدني", "Guide me"), guide.t("اسأل عن الأزرار", "Ask about buttons"),
                0xff424974, WHITE, v -> submit(true));
        TextView note = label(guide.t("يبحث «أرشدني» على هاتفك أولًا، وقد يرسل سؤالك وأسماء الأزرار للنموذج ليشير إلى زر.",
                "Guide me checks locally first and may share your question and button labels with your model."), 0xffd1e2e3, 12);
        editor.addView(note, FILL, WRAP);
        int width = Math.min(dp(385), service.getResources().getDisplayMetrics().widthPixels - dp(20));
        position = params(width, WRAP);
        position.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        position.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        position.y = dp(8);
        position.setTitle("MusabAI live controls");
        marks = new Marks();
        bar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> marks.invalidate());
    }

    private WindowManager.LayoutParams params(int width, int height) {
        return new WindowManager.LayoutParams(width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
    }

    private TextView label(String title, int color, int size) {
        TextView text = new TextView(service);
        text.setTextSize(size);
        text.setGravity(Gravity.CENTER);
        text.setTextColor(color);
        text.setText(title);
        text.setPadding(dp(5), dp(2), dp(5), dp(2));
        return text;
    }

    private TextView button(LinearLayout parent, String title, String description, int fill, int ink, View.OnClickListener click) {
        TextView text = label(title, ink, title.equals("×") ? 25 : 14);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setContentDescription(description);
        text.setBackground(shape(fill, 16));
        text.setOnClickListener(click);
        text.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1);
        lp.setMargins(dp(2), 0, dp(2), 0);
        parent.addView(text, lp);
        return text;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(radius));
        bg.setColor(color);
        return bg;
    }

    private int dp(int value) {
        return Math.round(value * service.getResources().getDisplayMetrics().density);
    }

    void attach() { windows.addView(bar, position); }

    void setStatus(String text) { status.setText(text); }

    void recording(boolean on) {
        mic.setBackground(shape(on ? 0xffffcbab : MINT, 16));
        mic.setText(on ? guide.t("ألغِ", "Cancel") : guide.t("صوت", "Voice"));
        mic.setContentDescription(on ? guide.t("إيقاف الاستماع", "Stop listening")
                : guide.t("أمر صوتي، اضغط مطولًا لثلاثة أوامر", "Voice command, hold for three turns"));
    }

    void dialogue(String phase, boolean active) {
        mic.setBackground(shape(active ? 0xffffcbab : MINT, 16));
        mic.setTextSize(guide.ar ? 13 : 11);
        mic.setText(phase);
        mic.setContentDescription(phase + guide.t("، اضغط لإيقاف الصوت", ", tap to stop voice"));
    }

    private void move() {
        if (editing()) return;
        bottom = !bottom;
        position.gravity = (bottom ? Gravity.BOTTOM : Gravity.TOP) | Gravity.CENTER_HORIZONTAL;
        windows.updateViewLayout(bar, position);
        bar.postOnAnimation(() -> marks.postInvalidateOnAnimation());
    }

    boolean editing() { return editor.getVisibility() == View.VISIBLE; }

    void editing(boolean show) {
        if (show == editing()) return;
        InputMethodManager ime = service.getSystemService(InputMethodManager.class);
        if (show) {
            guide.beginEdit();
            if (bottom) move();
            position.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            editor.setVisibility(View.VISIBLE);
            windows.updateViewLayout(bar, position);
            entry.requestFocus();
            entry.postDelayed(() -> {
                if (entry.isAttachedToWindow() && editing()) ime.showSoftInput(entry, InputMethodManager.SHOW_IMPLICIT);
            }, 130);
        } else {
            ime.hideSoftInputFromWindow(entry.getWindowToken(), 0);
            entry.clearFocus();
            editor.setVisibility(View.GONE);
            position.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            windows.updateViewLayout(bar, position);
        }
    }

    private void submit(boolean ask) {
        String text = entry.getText().toString().trim();
        if (text.isEmpty()) return;
        entry.setText("");
        editing(false);
        guide.submit(text, ask);
    }

    void draw(List<LiveWindow.Button> buttons, int selected) {
        boolean all = selected < 0 && !buttons.isEmpty();
        numbers.setBackground(shape(all ? MINT : 0xff21474e, 16));
        numbers.setTextColor(all ? INK : WHITE);
        marks.boxes.clear();
        for (LiveWindow.Button b : buttons) marks.boxes.add(new Rect(b.bounds));
        marks.selected = selected;
        if (buttons.isEmpty()) {
            if (marks.isAttachedToWindow()) windows.removeViewImmediate(marks);
            return;
        }
        if (!marks.isAttachedToWindow()) {
            WindowManager.LayoutParams lp = params(FILL, FILL);
            lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            lp.setTitle("MusabAI highlights");
            windows.addView(marks, lp);
        }
        if (selected >= 0 && !editing()) {
            Rect target = buttons.get(selected).bounds;
            int[] xy = new int[2];
            bar.getLocationOnScreen(xy);
            if (target.top < xy[1] + bar.getHeight() && target.bottom > xy[1]) move();
        }
        marks.invalidate();
    }

    void detach() {
        if (marks.isAttachedToWindow()) windows.removeViewImmediate(marks);
        if (bar.isAttachedToWindow()) windows.removeViewImmediate(bar);
    }

    private final class Marks extends View {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final List<Rect> boxes = new ArrayList<>();
        int selected;

        Marks() {
            super(LiveBar.this.service);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(dp(13));
            paint.setTextAlign(Paint.Align.CENTER);
        }

        @Override protected void onDraw(Canvas canvas) {
            int[] xy = new int[2];
            getLocationOnScreen(xy);
            canvas.translate(-xy[0], -xy[1]);
            int[] barXY = new int[2];
            bar.getLocationOnScreen(barXY);
            Rect strip = new Rect(barXY[0], barXY[1], barXY[0] + bar.getWidth(), barXY[1] + bar.getHeight());
            strip.inset(-dp(15), -dp(15));
            for (int i = 0; i < boxes.size(); i++) {
                if (selected >= 0 && i != selected) continue;
                Rect r = boxes.get(i);
                if (selected >= 0) {
                    RectF box = new RectF(r);
                    box.inset(-dp(2), -dp(2));
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(dp(6));
                    paint.setColor(INK);
                    canvas.drawRoundRect(box, dp(16), dp(16), paint);
                    paint.setStrokeWidth(dp(3));
                    paint.setColor(0xff30f0bf);
                    canvas.drawRoundRect(box, dp(16), dp(16), paint);
                }
                float x = Math.max(dp(15), r.left + dp(9)), y = Math.max(xy[1] + dp(15), r.top + dp(9));
                if (strip.contains((int) x, (int) y)) continue;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                canvas.drawCircle(x, y, dp(14), paint);
                paint.setColor(selected >= 0 ? INK : 0xff4543a8);
                canvas.drawCircle(x, y, dp(12), paint);
                paint.setColor(Color.WHITE);
                canvas.drawText(String.valueOf(i + 1), x, y - (paint.ascent() + paint.descent()) / 2, paint);
            }
        }
    }
}
