package dev.newal.code.lite;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Toast;

import org.json.JSONObject;

/**
 * What NewAl Code's web interface may ask of the phone (window.NewAlPhone): the clipboard (a copied API key), links
 * in the browser (an API key page, GitHub), whether screen control and Termux are on, and the way to them. Only
 * NewAl Code's own pages load in this WebView (everything else opens in the browser).
 */
final class WebBridge {
    private final Activity act;
    private final WebView web;
    private final String key;

    WebBridge(Activity a, WebView w, String key) {
        act = a;
        web = w;
        this.key = key;
    }

    @JavascriptInterface
    public String clipboard() {
        try {
            return Phone.onMain(() -> {
                ClipboardManager cm = act.getSystemService(ClipboardManager.class);
                ClipData c = cm.getPrimaryClip();
                if (c == null || c.getItemCount() == 0) {
                    return "";
                }
                CharSequence t = c.getItemAt(0).coerceToText(act);
                return t == null ? "" : t.toString();
            });
        } catch (Exception e) {
            return "";
        }
    }

    @JavascriptInterface
    public void setClipboard(String text) {
        act.runOnUiThread(() -> act.getSystemService(ClipboardManager.class)
                .setPrimaryClip(ClipData.newPlainText("NewAl Code", text)));
    }

    @JavascriptInterface
    public void openUrl(String url) {
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) {
            return;
        }
        act.runOnUiThread(() -> {
            try {
                act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Exception ignored) {
            }
        });
    }

    /** Opens a file of the conversation (made by the assistant, or shared by the user) in the phone's app for it. */
    @JavascriptInterface
    public String openFile(String path) {
        return file(path, false);
    }

    /** The phone's share sheet for a file of the conversation. */
    @JavascriptInterface
    public String shareFile(String path) {
        return file(path, true);
    }

    /** "ok", else why not. Only the conversation's own folders (Files, Shared) are served, one file at a time. */
    private String file(String path, boolean share) {
        try {
            java.io.File home = new Setup(act).home.getCanonicalFile();
            java.io.File f = new java.io.File(path == null ? "" : path).getCanonicalFile();
            String made = new java.io.File(home, "Files").getPath() + java.io.File.separator;
            String given = new java.io.File(home, "Shared").getPath() + java.io.File.separator;
            if (!(f.getPath().startsWith(made) || f.getPath().startsWith(given)) || !f.isFile()) {
                return "no such file";
            }
            final Intent view = Phone.viewFile(act, f);
            final Intent send = new Intent(Intent.ACTION_SEND).setType(view.getType())
                    .putExtra(Intent.EXTRA_STREAM, view.getData())
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(android.content.ClipData.newRawUri(f.getName(), view.getData()));
            final Intent chooser = Intent.createChooser(send, f.getName()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            act.runOnUiThread(() -> {
                try {
                    act.startActivity(share ? chooser : view);
                } catch (android.content.ActivityNotFoundException e) {
                    try {
                        act.startActivity(chooser);       // no app opens this kind: let the user choose where it goes
                    } catch (Exception ignored) {
                    }
                } catch (Exception ignored) {
                }
            });
            return "ok";
        } catch (Exception e) {
            return String.valueOf(e.getMessage());
        }
    }

    /** {"accessibility": the screen control is on, "termux": {...}} */
    @JavascriptInterface
    public String status() {
        JSONObject o = new JSONObject();
        try {
            o.put("accessibility", PhoneControlService.on != null);
            JSONObject t = new JSONObject();
            t.put("installed", Termux.installed(act));
            t.put("allowed", Termux.allowed(act));
            t.put("up", Termux.up());
            o.put("termux", t);
            o.put("phone", "http://127.0.0.1:" + PhoneServer.PORT);
            o.put("sdk", Build.VERSION.SDK_INT);
            o.put("floating_overlay", Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(act));
            o.put("microphone", act.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED);
            o.put("files", Access.files(act));
            o.put("contacts", act.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)
                    == PackageManager.PERMISSION_GRANTED);
            o.put("location", act.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED);
            o.put("notification_access", FirstRunSetup.readsNotifications(act));
            o.put("notifications", Build.VERSION.SDK_INT < 33 || act.checkSelfPermission(
                    "android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED);
        } catch (Exception ignored) {
        }
        return o.toString();
    }

    /**
     * A one-step request done on the phone itself, in milliseconds and with no model: an alarm, a timer, a reminder,
     * a call, a message, directions, a search, the torch, the volume, opening an app. {"handled": false} leaves it to
     * the agent. Nothing is sent or dialled without the person: calls and messages open ready for them to press.
     */
    @JavascriptInterface
    public String quick(String phrase) {
        JSONObject o = new JSONObject();
        try {
            QuickPhoneActions.ActionResult r = Phone.onMain(() -> QuickPhoneActions.executeQuickAction(act, phrase));
            o.put("handled", r.handled);
            o.put("message", r.displayMessage);
            o.put("spoken", r.spokenMessage);
        } catch (Exception e) {
            try {
                o.put("handled", false);
            } catch (Exception ignored) {
            }
        }
        return o.toString();
    }

    /** Contacts, for "اتصل بأحمد": Android's own permission prompt. */
    @JavascriptInterface
    public void allowContacts() {
        act.runOnUiThread(() -> act.requestPermissions(new String[] {android.Manifest.permission.READ_CONTACTS}, 41));
    }

    /** Approximate location, for "the weather here" (the weather tool asks the phone): Android's own prompt. */
    @JavascriptInterface
    public void allowLocation() {
        act.runOnUiThread(() -> act.requestPermissions(
                new String[] {android.Manifest.permission.ACCESS_COARSE_LOCATION}, 42));
    }

    /** Restart the native setup wizard from the app's connections screen. */
    @JavascriptInterface
    public void setupAll() {
        act.runOnUiThread(() -> FirstRunSetup.start((MainActivity) act));
    }

    /** Store a NVIDIA credential only via the encrypted Android Keystore. */
    @JavascriptInterface
    public void configureNvidia() {
        act.runOnUiThread(() -> FirstRunSetup.askNvidia((MainActivity) act, false));
    }

    /** User-controlled floating overlay, no background permission escalation. */
    /** Opens the task memory: the categorized library of procedures the assistant uses (TaskMemoryActivity). */
    @JavascriptInterface
    public void openTaskMemory() {
        act.runOnUiThread(() -> act.startActivity(new android.content.Intent(act, TaskMemoryActivity.class)));
    }

    @JavascriptInterface
    public void floatingAssistant(boolean enabled, boolean handsFree) {
        act.runOnUiThread(() -> {
            if (enabled) FirstRunSetup.startOverlay((MainActivity) act, handsFree);
            else {
                Intent intent = new Intent(act, FloatingAssistantService.class);
                intent.setAction(FloatingAssistantService.ACTION_STOP);
                act.startService(intent);
            }
        });
    }

    /** Only the local assistant page exposes the user's explicit start control. No session survives unbinding. */
    @JavascriptInterface
    public boolean startScreenGuide(boolean arabic) {
        try {
            return Phone.onMain(() -> {
                if (act.isFinishing() || !act.hasWindowFocus() || PhoneControlService.on == null) return false;
                PhoneControlService.on.showGuide(arabic);
                return true;
            });
        } catch (Exception ignored) {
            return false;
        }
    }

    @JavascriptInterface
    public String liveLearning() {
        return LiveCalibration.report(act);
    }

    @JavascriptInterface
    public boolean startLiveVoice(boolean arabic) {
        try { return Phone.onMain(() -> LiveVoiceService.start(act, arabic)); }
        catch (Exception unavailable) { return false; }
    }

    /** The assistant's own browser, brought in front of the conversation for the user (a sign-in, a check). */
    @JavascriptInterface
    public void showBrowser() {
        act.runOnUiThread(() -> InAppBrowser.show(act));
    }

    @JavascriptInterface
    public boolean openBrowserPage(String url) {
        return InAppBrowser.openFromChat(act, url);
    }

    @JavascriptInterface
    public void browserVoiceAnswer(String id, String answer) {
        act.runOnUiThread(() -> InAppBrowser.voiceAnswer(act, id, answer));
    }

    @JavascriptInterface
    public void openAccessibilitySettings() {
        act.runOnUiThread(() -> {
            act.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            Toast.makeText(act, Build.VERSION.SDK_INT >= 33
                    ? "Turn on NewAl Code here. If Android says \"Restricted setting\": App info > ⋮ > Allow "
                    + "restricted settings, then again"
                    : "Turn on NewAl Code here (under Downloaded or Installed apps)", Toast.LENGTH_LONG).show();
        });
    }

    /**
     * This app's App info page: on Android 13 and up, an app installed from an APK has its accessibility switch
     * greyed out ("Restricted setting") until "Allow restricted settings" in the menu there.
     */
    @JavascriptInterface
    public void openAppInfo() {
        act.runOnUiThread(() -> act.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + act.getPackageName()))));
    }

    /** The one-time setup: the command goes to the clipboard, Termux opens, the user pastes it and presses Enter. */
    @JavascriptInterface
    public void termuxSetup(String command) {
        act.runOnUiThread(() -> {
            if (!Termux.installed(act)) {
                act.startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://f-droid.org/packages/com.termux/")));
                return;
            }
            act.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("NewAl Code", command));
            Toast.makeText(act, "Copied: paste it in Termux and press Enter", Toast.LENGTH_LONG).show();
            Termux.open(act);
        });
    }

    /** Asks Android for Termux's RUN_COMMAND permission (then the app starts NewAl Code in Termux by itself). */
    @JavascriptInterface
    public void termuxAllow() {
        act.runOnUiThread(() -> act.requestPermissions(new String[] {Termux.PERMISSION}, 2));
    }

    /**
     * The link in one tap: Termux runs the setup command in a session the user sees (it can ask for a GitHub sign-in
     * there). Termux refuses it until allow-external-apps is on, which the first setup turns on; the page then falls
     * back to termuxSetup (one paste). It also starts VS Code (code-server) in Termux.
     */
    @JavascriptInterface
    public String termuxRunVisible(String command) {
        if (command == null || !(command.startsWith("curl -fsSL 'http://127.0.0.1:")
                || "newal-vscode start".equals(command))) {
            return "invalid";
        }
        if (!Termux.installed(act)) {
            return "not installed";
        }
        if (!Termux.allowed(act)) {
            return "not allowed";
        }
        try {
            Termux.runVisible(act, command);
            return "started";
        } catch (Exception e) {
            return String.valueOf(e.getMessage());
        }
    }

    /** Starts NewAl Code in Termux (once it was set up there), without opening Termux. */
    @JavascriptInterface
    public String termuxStart() {
        if (!Termux.allowed(act)) {
            return "not allowed";
        }
        try {
            Termux.run(act, "newal-termux-preview start");
            return "started";
        } catch (Exception e) {
            return String.valueOf(e.getMessage());
        }
    }

    /** Speech to text for the composer: Android's recognizer (lang: "" for the phone's language). */
    @JavascriptInterface
    public void listen(String lang) {
        act.runOnUiThread(() -> {
            Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "MusabAI");
            if (lang != null && !lang.isEmpty()) {
                i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, lang);
            }
            try {
                act.startActivityForResult(i, MainActivity.VOICE);
            } catch (Exception e) {
                Toast.makeText(act, "No speech recognition on this phone (Google's app or another speech service "
                        + "adds it)", Toast.LENGTH_LONG).show();
            }
        });
    }

    /**
     * A thread finished while the app was in the background: a notification (tap: back to the app). A task on a
     * phone's own model takes minutes, and the user does something else meanwhile.
     */
    @JavascriptInterface
    public void notifyDone(String title, String text) {
        android.app.NotificationManager nm = act.getSystemService(android.app.NotificationManager.class);
        nm.createNotificationChannel(new android.app.NotificationChannel("newal-done", "Finished tasks",
                android.app.NotificationManager.IMPORTANCE_DEFAULT));
        android.app.PendingIntent open = android.app.PendingIntent.getActivity(act, 1,
                new Intent(act, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                android.app.PendingIntent.FLAG_IMMUTABLE);
        android.app.Notification n = new android.app.Notification.Builder(act, "newal-done")
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title == null || title.isEmpty() ? "NewAl Code" : title)
                .setContentText(text)
                .setStyle(new android.app.Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(2, n);
        } catch (SecurityException ignored) {
            // notifications not allowed
        }
    }

    /** The icon shortcut that opened the app ("new", "voice"), once; "" when none. */
    @JavascriptInterface
    public String takeAction() {
        return Shared.takeAction();
    }

    @JavascriptInterface
    public void saveDocument(String url, String name, String mime) {
        act.runOnUiThread(() -> ((MainActivity) act).saveDocument(url, name, mime));
    }

    /** Applies an explicitly selected engine after the user requests a restart. */
    @JavascriptInterface
    public void restartEngine() {
        act.runOnUiThread(() -> ((MainActivity) act).restartEngine());
    }

    /** What another app shared ({"text", "files"}), once; "" when nothing. */
    @JavascriptInterface
    public String takeShared() {
        return Shared.take();
    }

    /** The one permission's phone part: Android's own grants, one after another (see Access). */
    @JavascriptInterface
    public void fullAccess() {
        act.runOnUiThread(() -> Access.start((MainActivity) act));
    }

    /** The page's colour (its theme): the status and navigation bars take it. */
    @JavascriptInterface
    public void theme(String color, boolean dark) {
        try {
            int c = Color.parseColor(color.trim());
            act.runOnUiThread(() -> ((MainActivity) act).bars(c, dark));
        } catch (Exception ignored) {
        }
    }

    /** {"root": the phone's shared storage, "granted": NewAl Code may read its files (the GGUF files there)}. */
    @JavascriptInterface
    public String storage() {
        JSONObject o = new JSONObject();
        try {
            o.put("root", Environment.getExternalStorageDirectory().getPath());
            o.put("granted", storageGranted());
            o.put("all_files", Build.VERSION.SDK_INT >= 30);
        } catch (Exception ignored) {
        }
        return o.toString();
    }

    private boolean storageGranted() {
        if (Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager();
        }
        return act.checkSelfPermission("android.permission.READ_EXTERNAL_STORAGE") == PackageManager.PERMISSION_GRANTED;
    }

    /** Asks for the phone's files: Android's "All files access" page for this app (11 and up), else the permission. */
    @JavascriptInterface
    public void allowStorage() {
        act.runOnUiThread(() -> {
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    act.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:" + act.getPackageName())));
                } catch (Exception e) {
                    try {
                        act.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                    } catch (Exception e2) {
                        Toast.makeText(act, "This phone does not let apps read all files: use \"Copy a GGUF into the "
                                + "app\" instead", Toast.LENGTH_LONG).show();
                        return;
                    }
                }
                Toast.makeText(act, "Turn on \"Allow access to manage all files\", then come back",
                        Toast.LENGTH_LONG).show();
            } else {
                act.requestPermissions(new String[] {"android.permission.READ_EXTERNAL_STORAGE",
                        "android.permission.WRITE_EXTERNAL_STORAGE"}, 3);
            }
        });
    }

    /** Android's file picker for a GGUF file, which is then copied into NewAl Code's models folder (ModelImport). */
    @JavascriptInterface
    public void importModel() {
        act.runOnUiThread(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            try {
                act.startActivityForResult(i, MainActivity.PICK_MODEL);
            } catch (Exception e) {
                Toast.makeText(act, "No file picker on this phone", Toast.LENGTH_LONG).show();
            }
        });
    }

    /** Shows NewAl Code in Termux (where = "termux") or in the app (anything else) in this window. */
    @JavascriptInterface
    public void go(String where) {
        int port = "termux".equals(where) ? Termux.PORT : Setup.PORT;
        act.runOnUiThread(() -> web.loadUrl("http://127.0.0.1:" + port + "/?key=" + Uri.encode(key)));
    }
}
