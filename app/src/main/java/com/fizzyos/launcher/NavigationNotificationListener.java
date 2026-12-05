package com.fizzyos.launcher;

import android.app.Notification;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;

public class NavigationNotificationListener extends NotificationListenerService {

    public static final String PREFS = "fizzy_navigation";
    public static final String ICON_FILE = "navigation_icon.png";
    public static final String MUSIC_ART_FILE = "music_artwork.png";

    // Prefs berasingan untuk muzik supaya tak terpadam bila clearNavigation() dipanggil
    public static final String MUSIC_PREFS = "fizzy_music";
    public static final String MUSIC_PKG_KEY = "music_pkg";

    private static final String TAG = "FizzyNav";
    private static final String MAPS_PACKAGE = "com.google.android.apps.maps";

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active == null) return;

            for (StatusBarNotification sbn : active) {
                handle(sbn);
            }
        } catch (Exception e) {
            Log.e(TAG, "Tak dapat scan notification yang aktif", e);
        }
    }

    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        clearNavigation();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        handle(sbn);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn == null || !MAPS_PACKAGE.equals(sbn.getPackageName())) return;

        String storedKey = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString("key", "");

        if (storedKey.isEmpty() || storedKey.equals(sbn.getKey())) {
            clearNavigation();
            refreshActiveMapsNotification();
        }
    }

    private void handle(StatusBarNotification sbn) {
        if (sbn == null) return;

        Notification notification = sbn.getNotification();
        if (notification == null || notification.extras == null) return;

        String pkg = sbn.getPackageName();

        if (MAPS_PACKAGE.equals(pkg)) {
            handleNavigation(sbn, notification);
        } else if (!getPackageName().equals(pkg)) {
            // Abaikan notification app sendiri, selebihnya disaring dalam handleMediaArtwork
            handleMediaArtwork(sbn, notification);
        }
    }

    private void handleNavigation(StatusBarNotification sbn, Notification notification) {
        Bundle extras = notification.extras;

        boolean navigationNotification =
                Notification.CATEGORY_NAVIGATION.equals(notification.category)
                        || (notification.flags & Notification.FLAG_ONGOING_EVENT) != 0;

        if (!navigationNotification) return;

        String title = getText(extras.getCharSequence(Notification.EXTRA_TITLE));
        String text = getText(extras.getCharSequence(Notification.EXTRA_TEXT));
        String bigText = getText(extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        String subText = getText(extras.getCharSequence(Notification.EXTRA_SUB_TEXT));

        String instruction = !bigText.isEmpty() ? bigText : text;
        if (instruction.isEmpty()) instruction = title;
        if (title.isEmpty() && instruction.isEmpty()) return;

        Bitmap navigationIcon = null;
        try {
            Icon largeIcon = notification.getLargeIcon();
            if (largeIcon != null) {
                navigationIcon = toBitmap(largeIcon.loadDrawable(this));
            }
        } catch (Exception e) {
            Log.w(TAG, "Tak dapat load icon navigasi", e);
        }

        if (navigationIcon == null) {
            try {
                Icon smallIcon = notification.getSmallIcon();
                if (smallIcon != null) {
                    navigationIcon = toBitmap(smallIcon.loadDrawable(this));
                }
            } catch (Exception e) {
                Log.w(TAG, "Tak dapat load small icon navigasi", e);
            }
        }

        boolean hasIcon = navigationIcon != null;
        if (hasIcon) {
            saveBitmap(navigationIcon, ICON_FILE);
        } else {
            deleteFileIfExists(ICON_FILE);
        }

        // Key ini sama dengan yang dibaca oleh MainActivity
        getSharedPreferences(PREFS, MODE_PRIVATE)
                .edit()
                .putString("key", sbn.getKey())
                .putString("title", title)
                .putString("body", instruction)
                .putString("sub", subText)
                .putString("text", text)
                .putString("bigText", bigText)
                .putString("subText", subText)
                .putString("instruction", instruction)
                .putBoolean("active", true)
                .putBoolean("has_icon", hasIcon)
                .putLong("updated_at", System.currentTimeMillis())
                .apply();

        Log.d(TAG, "Notification navigasi Maps diterima");
    }

    private void handleMediaArtwork(StatusBarNotification sbn, Notification notification) {
        Bundle extras = notification.extras;
        if (extras == null) return;

        // Hanya ambil notification media (ada token MediaSession atau kategori transport).
        // Ini elak gambar profil WhatsApp dan sebagainya tertimpa jadi album art.
        boolean isMedia = extras.get(Notification.EXTRA_MEDIA_SESSION) != null
                || Notification.CATEGORY_TRANSPORT.equals(notification.category);
        if (!isMedia) return;

        Bitmap artwork = null;

        try {
            Object picture = extras.get(Notification.EXTRA_PICTURE);
            if (picture instanceof Bitmap) {
                artwork = (Bitmap) picture;
            }
        } catch (Exception e) {
            Log.w(TAG, "Tak dapat baca gambar notification", e);
        }

        if (artwork == null) {
            try {
                Icon icon = notification.getLargeIcon();
                if (icon != null) {
                    artwork = toBitmap(icon.loadDrawable(this));
                }
            } catch (Exception e) {
                Log.w(TAG, "Tak dapat baca large icon media", e);
            }
        }

        if (artwork == null) {
            try {
                Object largeIcon = extras.get(Notification.EXTRA_LARGE_ICON);
                if (largeIcon instanceof Bitmap) {
                    artwork = (Bitmap) largeIcon;
                } else if (largeIcon instanceof Icon) {
                    artwork = toBitmap(((Icon) largeIcon).loadDrawable(this));
                }
            } catch (Exception e) {
                Log.w(TAG, "Tak dapat baca artwork besar", e);
            }
        }

        if (artwork != null) {
            saveBitmap(artwork, MUSIC_ART_FILE);
            // Simpan nama package supaya MainActivity boleh pastikan gambar ni dari app yang sama
            getSharedPreferences(MUSIC_PREFS, MODE_PRIVATE)
                    .edit()
                    .putString(MUSIC_PKG_KEY, sbn.getPackageName())
                    .apply();
            Log.d(TAG, "Artwork media disimpan dari " + sbn.getPackageName());
        }
    }

    private Bitmap toBitmap(Drawable drawable) {
        if (drawable == null) return null;

        if (drawable instanceof BitmapDrawable) {
            Bitmap bitmap = ((BitmapDrawable) drawable).getBitmap();
            if (bitmap != null) return bitmap;
        }

        int width = drawable.getIntrinsicWidth();
        int height = drawable.getIntrinsicHeight();

        if (width <= 0) width = 96;
        if (height <= 0) height = 96;

        width = Math.min(width, 512);
        height = Math.min(height, 512);

        try {
            Bitmap bitmap = Bitmap.createBitmap(
                    width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, width, height);
            drawable.draw(canvas);
            return bitmap;
        } catch (Exception e) {
            Log.e(TAG, "Tak dapat tukar drawable kepada bitmap", e);
            return null;
        }
    }

    private void saveBitmap(Bitmap bitmap, String fileName) {
        if (bitmap == null || bitmap.isRecycled()) return;

        File file = new File(getFilesDir(), fileName);
        try (FileOutputStream output = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
            output.flush();
        } catch (Exception e) {
            Log.e(TAG, "Tak dapat simpan " + fileName, e);
        }
    }

    private void deleteFileIfExists(String fileName) {
        File file = new File(getFilesDir(), fileName);
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "Tak dapat padam " + fileName);
        }
    }

    private String getText(CharSequence value) {
        return value == null ? "" : value.toString().trim();
    }

    private void clearNavigation() {
        getSharedPreferences(PREFS, MODE_PRIVATE)
                .edit()
                .clear()
                .putBoolean("active", false)
                .putBoolean("has_icon", false)
                .putLong("updated_at", System.currentTimeMillis())
                .apply();

        deleteFileIfExists(ICON_FILE);
        Log.d(TAG, "Navigasi dibersihkan");
    }

    private void refreshActiveMapsNotification() {
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active == null) return;

            for (StatusBarNotification sbn : active) {
                if (sbn != null && MAPS_PACKAGE.equals(sbn.getPackageName())) {
                    handle(sbn);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Tak dapat refresh notification Maps", e);
        }
    }
}
