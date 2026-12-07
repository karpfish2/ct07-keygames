package io.github.keygames;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

/** Убирает приложение из списка «режима мыши» прошивки CT07. */
final class MouseMode {
    static final String KEY = "mouse_support_list";
    static final Uri URI = Settings.Global.getUriFor(KEY);

    private MouseMode() {}

    static boolean removeSelf(Context ctx) {
        try {
            ContentResolver cr = ctx.getContentResolver();
            String self = ctx.getPackageName();
            String value = Settings.Global.getString(cr, KEY);
            if (value == null) return false;
            StringBuilder result = new StringBuilder();
            boolean found = false;
            for (String p : value.split(",")) {
                if (p.trim().equals(self)) {
                    found = true;
                    continue;
                }
                if (!p.isEmpty()) result.append(p).append(',');
            }
            if (found) Settings.Global.putString(cr, KEY, result.toString());
            return found;
        } catch (Exception e) {
            return false; // WRITE_SECURE_SETTINGS ещё не выдан
        }
    }

    public static final class UpdateReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            removeSelf(context);
        }
    }
}
