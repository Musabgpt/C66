package dev.newal.code.lite;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.speech.SpeechRecognizer;
import android.widget.Toast;

/** A microphone service launched only from the visible assistant. No boot receiver, sticky restart or exported intent. */
public final class LiveVoiceService extends Service {
    private static final String CHANNEL = "musabai-live-voice";
    private static final String FINISH = "dev.newal.code.lite.END_LIVE_VOICE";
    private static final int NOTE = 671;
    private LiveScreenGuide attached;
    LiveSpeech speech;

    @Override protected void dump(java.io.FileDescriptor fd, java.io.PrintWriter out, String[] args) {
        if (speech != null) out.println(speech.diagnostics());
    }

    static boolean start(Activity activity, boolean ar) {
        if (activity.isFinishing() || !activity.hasWindowFocus() || PhoneControlService.on == null
                || activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                || !SpeechRecognizer.isRecognitionAvailable(activity)) return false;
        activity.startForegroundService(new Intent(activity, LiveVoiceService.class).putExtra("ar", ar));
        return true;
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || FINISH.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        boolean ar = intent.getBooleanExtra("ar", true);
        try {
            PhoneControlService control = PhoneControlService.on;
            if (control == null || !LiveWindow.unlocked(control)) throw new IllegalStateException();
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, ar ? "محادثة صوتية" : "Voice session",
                    NotificationManager.IMPORTANCE_LOW));
            PendingIntent stop = PendingIntent.getService(this, NOTE, new Intent(this, LiveVoiceService.class)
                    .setAction(FINISH), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification note = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat)
                    .setContentTitle(ar ? "MusabAI · محادثة صوتية" : "MusabAI · Hands-free")
                    .setContentText(ar ? "الميكروفون نشط خلال الجلسة. قل «أوقف الاستماع»." : "Microphone active during the session. Say “stop listening”.")
                    .setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_SERVICE)
                    .addAction(new Notification.Action.Builder(null, ar ? "إيقاف" : "Stop", stop).build()).build();
            if (Build.VERSION.SDK_INT >= 30) startForeground(NOTE, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(NOTE, note);
            attached = control.showGuide(ar);
            attached.startDialogue(this);
        } catch (RuntimeException unavailable) {
            Toast.makeText(this, ar ? "تعذّر بدء المحادثة الصوتية" : "Voice session unavailable", Toast.LENGTH_SHORT).show();
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    void finishSession() {
        attached = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        LiveScreenGuide previous = attached;
        attached = null;
        if (previous != null) previous.voiceServiceStopped(this);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
