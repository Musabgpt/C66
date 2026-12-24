package dev.newal.code.lite;

import android.app.KeyguardManager;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.PowerManager;
import android.text.InputType;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Bounded view of the current application, separate from the agent's numbered screen cache. */
final class LiveWindow {
    private static final int MAX_NODES = 270, MAX_BUTTONS = 48;
    static final class Button {
        final AccessibilityNodeInfo node;
        final String label, id, symbol;
        final Rect bounds = new Rect();

        Button(AccessibilityNodeInfo info, String text) {
            node = info;
            label = text;
            // Samsung Calculator describes "=" as "الحساب" (also "account" elsewhere).
            // Bind only literal keypad glyphs to the same node. Never alias an account button globally.
            CharSequence shown = info.getText();
            symbol = shown != null && shown.length() == 1 && "+-−×÷=*/0123456789".indexOf(shown.charAt(0)) >= 0
                    ? shown.toString() : "";
            id = String.valueOf(info.getViewIdResourceName());
            info.getBoundsInScreen(bounds);
        }

        boolean same(Button other) {
            return other != null && node.getWindowId() == other.node.getWindowId() && id.equals(other.id)
                    && label.equals(other.label) && symbol.equals(other.symbol)
                    && bounds.equals(other.bounds) && node.equals(other.node);
        }
    }

    final int windowId;
    final String pkg;
    final List<Button> buttons = new ArrayList<>();
    final List<String> labels = new ArrayList<>();
    final List<String> symbols = new ArrayList<>();
    private final PhoneControlService service;
    private AccessibilityNodeInfo field, scroll;
    private AccessibilityNodeInfo singleField;
    private AccessibilityNodeInfo searchField;
    private int searchFields;
    private int editableCount;
    private int visited;
    private boolean privateField;

    private LiveWindow(PhoneControlService s, AccessibilityNodeInfo root) {
        service = s;
        pkg = String.valueOf(root.getPackageName());
        windowId = root.getWindowId();
        walk(root, 0);
        buttons.sort(Comparator.comparingInt((Button b) -> b.bounds.top).thenComparingInt(b -> b.bounds.left));
        for (Button button : buttons) {
            labels.add(button.label);
            symbols.add(button.symbol);
        }
    }

    static boolean unlocked(PhoneControlService s) {
        return s.getSystemService(PowerManager.class).isInteractive()
                && !s.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private static AccessibilityNodeInfo application(PhoneControlService s) {
        if (!unlocked(s)) return null;
        AccessibilityWindowInfo top = null;
        for (AccessibilityWindowInfo w : s.getWindows()) {
            if (w.getType() == AccessibilityWindowInfo.TYPE_SYSTEM && (w.isActive() || w.isFocused())) return null;
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            if (top == null || w.isActive() || (w.isFocused() && !top.isActive())) top = w;
        }
        if (top == null) return null;
        AccessibilityNodeInfo root = top.getRoot();
        if (root == null || root.getPackageName() == null) return null;
        String pkg = root.getPackageName().toString();
        if (pkg.equals("android") || pkg.contains("permissioncontroller") || pkg.contains("packageinstaller")
                || pkg.equals("com.android.systemui") || pkg.equals("com.android.settings")
                || pkg.contains("credentialmanager") || pkg.contains("keyguard")) return null;
        return root;
    }

    static LiveWindow read(PhoneControlService s) {
        AccessibilityNodeInfo root = application(s);
        if (root == null) return null;
        LiveWindow win = new LiveWindow(s, root);
        return win.privateField ? null : win;
    }

    static String launchTarget(PhoneControlService s, String expected, int geminiWindow) {
        AccessibilityNodeInfo root = application(s);
        if (root == null) return "";
        String visible = String.valueOf(root.getPackageName());
        if (expected.equals(visible)) return visible;
        if (geminiWindow >= 0 && root.getWindowId() == geminiWindow
                && "com.google.android.apps.bard".equals(expected)
                && "com.google.android.googlequicksearchbox".equals(visible)) return visible;
        return "";
    }

    boolean current() {
        AccessibilityNodeInfo root = application(service);
        return root != null && root.getWindowId() == windowId && pkg.contentEquals(root.getPackageName());
    }

    private static boolean sensitive(AccessibilityNodeInfo n) {
        if (n.isPassword()) return true;
        int type = n.getInputType();
        int variant = type & InputType.TYPE_MASK_VARIATION;
        int kind = type & InputType.TYPE_MASK_CLASS;
        return (kind == InputType.TYPE_CLASS_NUMBER && variant == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
                || (kind == InputType.TYPE_CLASS_TEXT && (variant == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variant == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || variant == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD));
    }

    private static String name(AccessibilityNodeInfo n) {
        CharSequence name = n.getContentDescription();
        if (name == null || name.length() == 0) name = n.getText();
        if (name == null || name.length() > 110) return "";
        return name.toString().trim();
    }

    private void walk(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 26 || ++visited > MAX_NODES || privateField) return;
        if (n.isVisibleToUser()) {
            if (sensitive(n)) {
                privateField = true;
                return;
            }
            if (n.isEnabled() && n.isEditable()) {
                editableCount++;
                singleField = n;
                if (n.isFocused()) field = n;
                String purpose = LiveCommand.fold(n.getHintText() + " " + n.getViewIdResourceName() + " " + n.getContentDescription());
                if (LiveCommand.isSearch(purpose)) { searchField = n; searchFields++; }
            }
            if (n.isScrollable() && n.isEnabled() && scroll == null) scroll = n;
            if (n.isEnabled() && n.isClickable() && !n.isEditable() && buttons.size() < MAX_BUTTONS) {
                String label = name(n);
                if (!label.isEmpty()) {
                    Button b = new Button(n, label);
                    if (!b.bounds.isEmpty()) {
                        buttons.add(b);
                    }
                }
            }
        }
        for (int i = 0, count = n.getChildCount(); i < count && visited < MAX_NODES && !privateField; i++) {
            walk(n.getChild(i), depth + 1);
        }
    }

    int locate(Button old) {
        for (int i = 0; i < buttons.size(); i++) if (buttons.get(i).same(old)) return i;
        return -1;
    }

    boolean click(Button button) {
        AccessibilityNodeInfo n = button.node;
        if (!current() || !n.refresh() || !n.isVisibleToUser() || !n.isEnabled() || !n.isClickable()
                || n.isEditable() || sensitive(n) || !button.same(new Button(n, name(n)))) return false;
        return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    int searchButton() {
        int index = -1;
        for (int i = 0; i < buttons.size(); i++) {
            Button candidate = buttons.get(i);
            if (LiveCommand.review(candidate.label) || LiveCommand.review(candidate.id)) continue;
            if (LiveCommand.isSearch(candidate.label) || LiveCommand.isSearch(candidate.id)) {
                if (index >= 0) return -2;
                index = i;
            }
        }
        return index;
    }

    boolean hasSearchField() { return searchFields == 1; }
    boolean hasInput() { return field != null || editableCount == 1; }

    boolean enterSearch(String text) {
        if (!hasSearchField()) return false;
        field = searchField;
        if (!field.isFocused() && (!current() || !field.refresh() || sensitive(field)
                || !field.performAction(AccessibilityNodeInfo.ACTION_FOCUS))) return false;
        return type(text);
    }

    boolean type(String text) {
        if (field == null && editableCount == 1 && current() && singleField.refresh()
                && !sensitive(singleField) && singleField.isVisibleToUser() && singleField.isEditable()
                && singleField.isEnabled() && (singleField.isShowingHintText()
                || singleField.getText() == null || singleField.getText().length() == 0)) {
            if (singleField.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) field = singleField;
        }
        if (field == null || !current() || !field.refresh() || !field.isVisibleToUser() || !field.isEnabled()
                || !field.isFocused() || !field.isEditable() || sensitive(field)) return false;
        CharSequence old = field.getText();
        if (old != null && old.length() > 0 && !field.isShowingHintText()) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    /** WebView commits text asynchronously. Verification must never repeat the write. */
    boolean containsTypedText(String text) {
        if (field == null || !current() || !field.refresh() || !field.isVisibleToUser()
                || !field.isEditable() || sensitive(field)) return false;
        CharSequence value = field.getText();
        if (text.isEmpty()) return field.isShowingHintText() || value == null || value.length() == 0;
        return !field.isShowingHintText() && value != null && text.contentEquals(value);
    }

    boolean replaceOwnText(String expected, String text) {
        if (expected.isEmpty() || !containsTypedText(expected) || !field.isFocused() || !field.isEnabled()) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    boolean scroll(boolean down) {
        return scroll != null && current() && scroll.refresh() && scroll.isVisibleToUser()
                && scroll.performAction(down ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
    }
}
