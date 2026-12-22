package dev.newal.code.lite;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.Telephony;

/** Exact, local launcher lookup. Never guess between two apps with similar titles. */
final class LiveApps {
    static Intent resolve(PhoneControlService context, String label) {
        PackageManager pm = context.getPackageManager();
        String key = LiveCommand.fold(label);
        if (key.matches("رسائل|الرسائل|رسايل|الرسايل|messages|sms|text messages")) {
            String preferred = Telephony.Sms.getDefaultSmsPackage(context);
            if (preferred != null) {
                Intent app = pm.getLaunchIntentForPackage(preferred);
                if (app != null) return app;
            }
        }
        if (key.matches("مصعب|مصعب اي اي|musabai|musab ai")) {
            return new Intent(context, MainActivity.class);
        }
        for (String pkg : QuickPhoneActions.packagesFor(key)) {
            Intent app = pm.getLaunchIntentForPackage(pkg);
            if (app != null) return app;
        }
        String selected = null;
        Intent list = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo info : pm.queryIntentActivities(list, 0)) {
            if (info.activityInfo == null) continue;
            String title = TextFold.fold(info.loadLabel(pm));
            if (!title.equals(key) && !("ال" + title).equals(key) && !("ال" + key).equals(title)) continue;
            String pkg = info.activityInfo.packageName;
            if (selected != null && !selected.equals(pkg)) return null;
            selected = pkg;
        }
        return selected == null ? null : pm.getLaunchIntentForPackage(selected);
    }
}
