package com.fizzyos.launcher;

import android.Manifest;
import android.app.Activity;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.content.Context;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.role.RoleManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.os.Build;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;
import java.util.Locale;
import java.net.URLEncoder;

public class MainActivity extends Activity {
    private static final String PREFS = "fizzy_settings";
    private static final String THEME_KEY = "theme";
    private static final int SLOT_COUNT = 4;
    private static final int REQUEST_BLUETOOTH_PERMISSION = 4101;
    private static final int REQUEST_LOCATION_PERMISSION = 4102;
    private static final String MAPS_PACKAGE = "com.google.android.apps.maps";
    private static final String USER_AGENT = "FizzyLauncher/1.0 (Android car head unit)";
    // Saiz rujukan reka bentuk (dp). Semua saiz dikecilkan atau dibesarkan ikut skrin kereta.
    private static final float REF_WIDTH_DP = 914f;
    private static final float REF_HEIGHT_DP = 411f;
    // Factory sidebar order: YouTube, Chrome, Play Store, Google Maps.
    private static final String[] DEFAULT_NAMES = {
            "YouTube", "Chrome", "Play Store", "Maps"
    };
    private static final String[] DEFAULT_PACKAGES = {
            "com.google.android.youtube",
            "com.android.chrome",
            "com.android.vending",
            "com.google.android.apps.maps"
    };
    private static final String[] DEFAULT_SYMBOLS = {"▶", "◎", "▣", "⌖"};

    private boolean lightTheme;
    private int background, panel, panelAlt, foreground, secondary, border, accent;
    private SharedPreferences preferences;
    private TextView clockView;
    private TextView dateView;
    private TextView wifiView;
    private TextView bluetoothView;
    private String connectedBluetoothName = "";
    private BluetoothProfile a2dpProfile;
    private BluetoothProfile headsetProfile;
    private boolean bluetoothReceiverRegistered = false;
    private boolean activityResumed = false;

    private final BroadcastReceiver bluetoothConnectionReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
                BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (device != null) {
                    try {
                        connectedBluetoothName = device.getName();
                    } catch (SecurityException ignored) {
                        connectedBluetoothName = "";
                    }
                }
            } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)) {
                connectedBluetoothName = "";
                refreshBluetoothProfileDevices();
            }
            updateConnectivityStatus();
        }
    };

    private final BluetoothProfile.ServiceListener bluetoothProfileListener =
            new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    // getProfileProxy() may complete after onPause() has already run.
                    // Close late proxies immediately instead of retaining them in the background.
                    if (!activityResumed || isFinishing() || isDestroyed()) {
                        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                        if (adapter != null && proxy != null) {
                            try {
                                adapter.closeProfileProxy(profile, proxy);
                            } catch (Exception ignored) { }
                        }
                        return;
                    }

                    if (profile == BluetoothProfile.A2DP) a2dpProfile = proxy;
                    if (profile == BluetoothProfile.HEADSET) headsetProfile = proxy;
                    refreshBluetoothProfileDevices();
                }

                @Override
                public void onServiceDisconnected(int profile) {
                    if (profile == BluetoothProfile.A2DP) a2dpProfile = null;
                    if (profile == BluetoothProfile.HEADSET) headsetProfile = null;
                    refreshBluetoothProfileDevices();
                }
            };

    // Android media-session integration for supported music apps.
    private MediaSessionManager mediaSessionManager;
    private MediaController activeMediaController;
    private MediaController.Callback mediaControllerCallback;
    private ImageView musicArtworkView;
    private TextView musicTitleView;
    private TextView musicArtistView;
    private TextView musicPlayPauseView;
    private String currentArtworkUri = "";
    private int artworkRequestId = 0;
    private long lastNotificationArtworkStamp = -1L;
    private final Handler artworkHandler = new Handler(Looper.getMainLooper());
    private final Runnable artworkRefreshRunnable = new Runnable() {
        @Override public void run() {
            refreshNotificationArtworkIfNeeded();
            if (!isFinishing() && !isDestroyed()) {
                artworkHandler.postDelayed(this, 1500L);
            }
        }
    };

    // Map + navigation UI
    private WebView mapWebView;
    private FrameLayout mapFrame;
    private boolean mapPageLoaded = false;
    private Location lastLocation;
    private TextView navigationInfoView;      // small hint pill at the bottom of the map
    private LinearLayout navCard;             // CarPlay-style turn card (from Maps notification)
    private ImageView navIconView;
    private TextView navTitleView;
    private TextView navBodyView;
    private TextView searchButton;            // "Where to?" button
    private LinearLayout tripCard;            // planned route: ETA + START / CANCEL
    private TextView tripTitleView;
    private TextView tripDetailView;
    private long navIconStamp = -1;
    private SharedPreferences navPrefs;
    private SharedPreferences.OnSharedPreferenceChangeListener navPrefsListener;

    // Planned route state (our own OSRM route, drawn as the blue line)
    private boolean routeActive = false;
    private String routeName = "";
    private String routeCoordsJson = null;
    private double routeDestLat, routeDestLon;
    private long routeDurationS, routeDistanceM;
    private boolean wasNavActive = false;
    private boolean followUser = false;

    // Cuaca (auto ikut lokasi GPS)
    private Location weatherLocation;               // lokasi semasa data cuaca diambil
    private long weatherFetchedAt = 0L;
    private long weatherLastAttemptAt = 0L;
    private boolean weatherLoading = false;
    private boolean weatherHasData = false;
    private String weatherPlaceText = "";                   // kosong = teks lalai ikut bahasa
    private int weatherStatus = 0;                          // 0 = tunggu GPS, 1 = tiada internet
    private long weatherTempNow = 0L;
    private long weatherFeelsNow = 0L;
    private int weatherCodeNow = -1;
    private long[] weatherHourTimes = new long[0];      // masa dalam saat (epoch)
    private double[] weatherHourTemps = new double[0];
    private double[] weatherHourRain = new double[0];
    private long weatherLastSlotMinute = -1L;
    // Zon waktu paparan: ikut lokasi GPS (contoh Asia/Kuala_Lumpur), bukan jam peranti
    private static final String TIMEZONE_KEY = "display_timezone";
    private TimeZone displayTimeZone = TimeZone.getDefault();
    private TextView weatherPlaceView;
    private TextView weatherTempView;
    private TextView weatherConditionView;
    private TextView weatherFeelsView;
    private LinearLayout weatherSlotRow;
    private TextView weatherSlot1View;
    private TextView weatherSlot2View;

    // Waktu solat JAKIM (zon dikesan ikut GPS)
    private static final String[] PRAYER_NAMES = {"Subuh", "Zohor", "Asar", "Maghrib", "Isyak"};
    private boolean prayerHasData = false;
    private boolean prayerLoading = false;
    private long prayerLastAttemptAt = 0L;
    private Location prayerLocation;                    // lokasi semasa zon dicari
    private String prayerDateKey = "";                  // tarikh data (yyyy-MM-dd)
    private String prayerZone = "";                     // kod zon JAKIM, contoh SGR01
    private String prayerHijri = "";                    // mentah dari JAKIM, contoh 1448-05-20
    private String[] prayerTimes = {"--:--", "--:--", "--:--", "--:--", "--:--"};
    private int prayerStatus = 0;                       // 0 = mengesan, 1 = tiada internet, 2 = luar Malaysia, 3 = data tidak sah
    private TextView prayerHijriView;
    private TextView prayerNextView;
    private LinearLayout prayerCellRow;
    private final LinearLayout[] prayerCellBoxes = new LinearLayout[5];
    private final TextView[] prayerNameViews = new TextView[5];
    private final TextView[] prayerTimeViews = new TextView[5];

    private LocationManager locationManager;
    private LocationListener locationListener;
    private boolean locationPermissionAsked = false;
    private boolean locationPermissionPending = false;     // dialog kebenaran sedang dipaparkan
    private boolean promptShowing = false;
    private boolean locationPromptShown = false;
    private boolean homePromptShown = false;
    private static final int REQUEST_HOME_ROLE = 4103;
    private final Runnable startupPromptsRunnable = () -> runStartupPrompts();
    private float uiScaleValue = 0f;
    // Auto-fit: faktor tambahan (0.6 hingga 1) bila kandungan kad kanan tak muat pada skrin
    private float uiFit = 1f;
    private int uiFitAttempts = 0;
    private boolean fitRebuilding = false;
    // Font Inter (lesen OFL): alternatif terbuka yang paling dekat dengan SF Pro.
    // Letak fail dalam app/src/main/assets/fonts/. Kalau tiada, guna font sistem.
    private static final String FONT_REGULAR_PATH = "fonts/Inter-Regular.ttf";
    private static final String FONT_BOLD_PATH = "fonts/Inter-SemiBold.ttf";
    private Typeface fontRegular;
    private Typeface fontBold;
    private boolean fontsLoaded = false;
    // Cuba semula mengesan lokasi setiap beberapa saat selagi belum ada fix GPS
    private final Runnable locationRetryRunnable = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed() || !activityResumed) return;
            if (lastLocation == null) {
                if (hasLocationPermission()) startLocationUpdates(false);
                updateNavigationInfo();
                clockHandler.postDelayed(this, 5000L);
            }
        }
    };
    private final Handler clockHandler = new Handler(Looper.getMainLooper());
    private final Runnable clockRunnable = new Runnable() {
        @Override
        public void run() {
            updateClock();
            clockHandler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        navPrefs = getSharedPreferences(NavigationNotificationListener.PREFS, MODE_PRIVATE);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        lightTheme = preferences.getBoolean(THEME_KEY, true);
        String savedZone = preferences.getString(TIMEZONE_KEY, "");
        if (!savedZone.isEmpty()) {
            TimeZone zone = TimeZone.getTimeZone(savedZone);
            if (zone.getID().equals(savedZone)) displayTimeZone = zone;
        }
        loadSavedPrayer();
        buildHome();
        requestBluetoothPermissionIfNeeded();
        requestLocationPermissionIfNeeded();

        // Live updates: the listener service writes prefs, we redraw the card.
        navPrefsListener = (prefs, key) -> runOnUiThread(this::updateNavigationInfo);
    }

    @Override
    public void onBackPressed() {
        // Launcher: Back must not leave the home screen.
    }

    @Override
    protected void onDestroy() {
        // Defensive cleanup: normally onPause() has already done this, but
        // onDestroy() also releases resources if the Activity is torn down directly.
        activityResumed = false;
        unregisterBluetoothStatusMonitoring();
        clockHandler.removeCallbacks(clockRunnable);
        artworkHandler.removeCallbacks(artworkRefreshRunnable);
        stopLocationUpdates();

        if (navPrefs != null && navPrefsListener != null) {
            navPrefs.unregisterOnSharedPreferenceChangeListener(navPrefsListener);
        }

        // Ignore any artwork result that is still being loaded on a worker thread.
        artworkRequestId++;
        detachMediaController();
        destroyMapWebView();
        super.onDestroy();
    }

    private void destroyMapWebView() {
        if (mapWebView != null) {
            try {
                mapWebView.stopLoading();
                mapWebView.destroy();
            } catch (Exception ignored) { }
            mapWebView = null;
        }
        mapPageLoaded = false;
    }

    // ---------------------------------------------------------------
    // Permissions
    // ---------------------------------------------------------------

    private void requestBluetoothPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{Manifest.permission.BLUETOOTH_CONNECT},
                    REQUEST_BLUETOOTH_PERMISSION);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_BLUETOOTH_PERMISSION) {
            updateConnectivityStatus();
        } else if (requestCode == REQUEST_LOCATION_PERMISSION) {
            locationPermissionPending = false;
            clockHandler.postDelayed(startupPromptsRunnable, 800L);
            if (hasLocationPermission()) {
                startLocationUpdates();
            } else {
                Toast.makeText(this,
                        tr("Kebenaran lokasi ditolak. Lokasi langsung tidak tersedia.",
                                "Location permission denied. Live location is unavailable."),
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestLocationPermissionIfNeeded() {
        if (!hasLocationPermission()) {
            locationPermissionPending = true;
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, REQUEST_LOCATION_PERMISSION);
        } else {
            startLocationUpdates();
        }
    }

    /** True if the user has allowed this app under "Notification access". */
    private boolean hasNotificationAccess() {
        try {
            String enabled = Settings.Secure.getString(
                    getContentResolver(), "enabled_notification_listeners");
            return enabled != null && enabled.contains(getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    private void openNotificationAccessSettings() {
        try {
            startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Toast.makeText(this,
                    tr("Buka Tetapan > Notifikasi > Akses notifikasi dan benarkan FIZZY OS.", "Open Settings > Notifications > Notification access and allow FIZZY OS."),
                    Toast.LENGTH_LONG).show();
        }
    }

    // ---------------------------------------------------------------
    // Location -> Leaflet map
    // ---------------------------------------------------------------

    private void startLocationUpdates() {
        startLocationUpdates(true);
    }

    private void startLocationUpdates(boolean requestFreshFix) {
        if (!hasLocationPermission()) return;
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (locationManager == null) return;

        try {
            Location best = null;
            List<String> enabledProviders = locationManager.getProviders(true);
            for (String provider : enabledProviders) {
                try {
                    Location candidate = locationManager.getLastKnownLocation(provider);
                    if (candidate != null && (best == null
                            || candidate.getTime() > best.getTime())) {
                        best = candidate;
                    }
                } catch (SecurityException ignored) { }
            }
            if (best != null) sendLocationToMap(best);

            if (locationListener == null) {
                locationListener = location -> sendLocationToMap(location);
            }
            locationManager.removeUpdates(locationListener);

            boolean requested = false;
            for (String provider : enabledProviders) {
                try {
                    locationManager.requestLocationUpdates(
                            provider, 3000L, 5f, locationListener, Looper.getMainLooper());
                    requested = true;
                } catch (IllegalArgumentException | SecurityException ignored) { }
            }

            // On Android 11+, request a fresh one-shot fix as well as listening for updates.
            // This avoids depending indefinitely on a stale or missing last-known location.
            if (requestFreshFix && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                for (String provider : enabledProviders) {
                    try {
                        locationManager.getCurrentLocation(provider, null,
                                getMainExecutor(), location -> {
                                    if (location != null && !isFinishing() && !isDestroyed()) {
                                        sendLocationToMap(location);
                                    }
                                });
                    } catch (SecurityException | IllegalArgumentException ignored) { }
                }
            }

            if (requestFreshFix && best == null && !requested && enabledProviders.isEmpty()) {
                Toast.makeText(this,
                        tr("Lokasi tidak tersedia. Hidupkan Lokasi dalam tetapan Android.", "Location is unavailable. Turn on Location in Android settings."),
                        Toast.LENGTH_LONG).show();
            }
        } catch (SecurityException e) {
            Toast.makeText(this, tr("Kebenaran lokasi tidak tersedia.", "Location permission is unavailable."), Toast.LENGTH_SHORT).show();
        }
    }

    /** Remember the latest fix; push it to the map once the page has loaded. */
    private void sendLocationToMap(Location location) {
        if (location == null) return;
        boolean firstFix = lastLocation == null;
        lastLocation = location;
        pushLastLocationToMap();
        maybeRefreshWeather(location);
        maybeRefreshPrayer(location);
        if (firstFix) updateNavigationInfo(); // buang mesej "mencari GPS"
    }

    private void pushLastLocationToMap() {
        if (lastLocation == null) return;
        runMapJs("window.setDeviceLocation(" + lastLocation.getLatitude() + ","
                + lastLocation.getLongitude() + ");");
    }

    /** Runs JavaScript in the map page, but only once the page has loaded. */
    private void runMapJs(String js) {
        if (mapWebView == null || !mapPageLoaded) return;
        final WebView target = mapWebView;
        target.post(() -> target.evaluateJavascript(js, null));
    }

    private void stopLocationUpdates() {
        clockHandler.removeCallbacks(locationRetryRunnable);
        clockHandler.removeCallbacks(startupPromptsRunnable);
        if (locationManager != null && locationListener != null) {
            try {
                locationManager.removeUpdates(locationListener);
            } catch (SecurityException ignored) { }
        }
    }

    private class MapBridge {
        @JavascriptInterface
        public void openGoogleMapsFromMap() {
            runOnUiThread(() -> openNavigationChooser(""));
        }
    }

    private void openGoogleMaps() {
        openNavigationChooser("");
    }

    /** Open a compatible map app; fall back to a browser if no geo handler exists. */
    private static final String DEFAULT_NAV_PACKAGE_KEY = "default_navigation_package";

    /** Senarai app yang boleh buka pautan geo: (peta dan navigasi), disusun ikut nama, tanpa pendua. */
    private ArrayList<ResolveInfo> findNavigationHandlers(Intent mapIntent) {
        PackageManager pm = getPackageManager();
        ArrayList<ResolveInfo> handlers = new ArrayList<>();
        ArrayList<String> seenPackages = new ArrayList<>();
        try {
            List<ResolveInfo> found = pm.queryIntentActivities(mapIntent,
                    PackageManager.MATCH_DEFAULT_ONLY);
            if (found != null) {
                for (ResolveInfo info : found) {
                    if (info.activityInfo == null) continue;
                    String pkg = info.activityInfo.packageName;
                    if (seenPackages.contains(pkg)) continue;
                    seenPackages.add(pkg);
                    handlers.add(info);
                }
            }
        } catch (Exception ignored) { }
        Collections.sort(handlers, (a, b) -> String.valueOf(a.loadLabel(pm))
                .compareToIgnoreCase(String.valueOf(b.loadLabel(pm))));
        return handlers;
    }

    private void openNavigationChooser(String destination) {
        String query = destination == null ? "" : destination.trim();
        String coordinates = "";
        if (query.isEmpty() && lastLocation != null) {
            coordinates = lastLocation.getLatitude() + "," + lastLocation.getLongitude();
        }
        final String mapQuery = !query.isEmpty() ? query : coordinates;
        Uri geoUri = mapQuery.isEmpty()
                ? Uri.parse("geo:0,0")
                : Uri.parse("geo:0,0?q=" + Uri.encode(mapQuery));

        Intent mapIntent = new Intent(Intent.ACTION_VIEW, geoUri);
        mapIntent.addCategory(Intent.CATEGORY_DEFAULT);

        ArrayList<ResolveInfo> handlers = findNavigationHandlers(mapIntent);

        // Kalau pengguna dah pilih "Allow as default", terus buka app itu selagi masih dipasang.
        String defaultPackage = preferences.getString(DEFAULT_NAV_PACKAGE_KEY, "");
        if (!defaultPackage.isEmpty()) {
            for (ResolveInfo info : handlers) {
                if (defaultPackage.equals(info.activityInfo.packageName)) {
                    launchNavigationHandler(info, mapIntent);
                    return;
                }
            }
            // App lalai sudah dinyahpasang: padam pilihan dan tunjuk popup semula
            preferences.edit().remove(DEFAULT_NAV_PACKAGE_KEY).apply();
        }

        // Popup sentiasa keluar, walaupun tiada app peta (dipaparkan sebagai keadaan kosong)
        showNavigationChooserDialog(handlers, mapIntent, false);
    }

    /** Dari Settings: popup yang sama untuk tukar atau padam app navigasi lalai. */
    private void showNavigationSettingsChooser() {
        Intent mapIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"));
        mapIntent.addCategory(Intent.CATEGORY_DEFAULT);
        showNavigationChooserDialog(findNavigationHandlers(mapIntent), mapIntent, true);
    }

    private void styleDialogButton(TextView button, boolean enabled, boolean lit) {
        button.setAlpha(enabled ? 1f : 0.45f);
        button.setClickable(enabled);
        if (enabled && lit) {
            // "Menyala": warna aksen penuh bila app sudah dipilih
            button.setBackground(drawable(accent, crystalEdgeColor(), 14));
            button.setTextColor(Color.WHITE);
        } else {
            button.setBackground(crystalControlDrawable(14));
            button.setTextColor(enabled ? foreground : secondary);
        }
    }

    private TextView dialogButton(String label) {
        TextView button = text(label, 12, true, foreground);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(14), 0, dp(14), 0);
        button.setBackground(crystalControlDrawable(14));
        return button;
    }

    /**
     * Popup pilihan navigasi dengan senarai app yang dikesan secara automatik.
     * Mod biasa (tekan peta): pilih app, kemudian "Allow as default" (simpan dan buka) atau
     * "For once only" (buka sekali, popup keluar lagi lain kali).
     * Mod Settings: "Allow as default" menyimpan app lalai tanpa membuka app, manakala
     * "For once only" memadam app lalai supaya popup keluar setiap kali peta ditekan.
     */
    private void showNavigationChooserDialog(ArrayList<ResolveInfo> appChoices, Intent mapIntent,
                                             boolean settingsMode) {
        PackageManager pm = getPackageManager();
        final boolean hasApps = !appChoices.isEmpty();
        String defaultPackage = preferences.getString(DEFAULT_NAV_PACKAGE_KEY, "");

        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout panelView = new LinearLayout(this);
        panelView.setOrientation(LinearLayout.VERTICAL);
        panelView.setPadding(dp(18), dp(16), dp(18), dp(14));
        panelView.setBackground(crystalPanelDrawable(24));
        panelView.setElevation(dp(18));

        panelView.addView(text(settingsMode
                        ? tr("Pilih navigasi peta anda", "Choose your map navigation")
                        : tr("Pilih navigasi anda", "Choose your navigation"),
                20, true, foreground));

        String subtitleText = tr("Aplikasi navigasi dikesan secara automatik pada peranti ini",
                "Navigation apps detected automatically on this device");
        if (settingsMode) {
            subtitleText += "\n" + (defaultPackage.isEmpty()
                    ? tr("Lalai semasa: tanya setiap kali", "Current default: ask every time")
                    : tr("Lalai semasa: ", "Current default: ") + appLabelFor(defaultPackage));
        }
        TextView subtitle = text(subtitleText, 11, false, secondary);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(-1, -2);
        subtitleParams.topMargin = dp(3);
        subtitleParams.bottomMargin = dp(10);
        panelView.addView(subtitle, subtitleParams);

        final int[] selected = {-1};
        final ArrayList<LinearLayout> rows = new ArrayList<>();
        final ArrayList<TextView> marks = new ArrayList<>();

        final TextView defaultButton = dialogButton(tr("Jadikan lalai", "Allow as default"));
        final TextView onceButton = dialogButton(tr("Sekali sahaja", "For once only"));
        final TextView cancelButton = dialogButton(tr("Batal", "Cancel"));

        final Runnable refresh = () -> {
            for (int i = 0; i < rows.size(); i++) {
                boolean isSelected = i == selected[0];
                rows.get(i).setBackground(isSelected
                        ? drawable(Color.argb(70, Color.red(accent), Color.green(accent),
                        Color.blue(accent)), accent, 15)
                        : crystalControlDrawable(15));
                marks.get(i).setText(isSelected ? "\u25CF" : "\u25CB");
                marks.get(i).setTextColor(isSelected ? accent : secondary);
            }
            boolean ready = selected[0] >= 0;
            styleDialogButton(defaultButton, ready, true);
            styleDialogButton(onceButton, settingsMode || ready, false);
        };

        if (hasApps) {
            ScrollView scroll = new ScrollView(this);
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            scroll.addView(list, new ScrollView.LayoutParams(-1, -2));

            for (int i = 0; i < appChoices.size(); i++) {
                final int index = i;
                ResolveInfo info = appChoices.get(i);
                if (settingsMode && !defaultPackage.isEmpty()
                        && defaultPackage.equals(info.activityInfo.packageName)) {
                    selected[0] = i;   // tunjuk pilihan lalai semasa
                }

                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(6), dp(12), dp(6));
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, dp(52));
                rowParams.bottomMargin = dp(6);
                list.addView(row, rowParams);

                ImageView icon = new ImageView(this);
                icon.setImageDrawable(info.loadIcon(pm));
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                row.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));

                TextView name = text(String.valueOf(info.loadLabel(pm)), 14, true, foreground);
                name.setMaxLines(1);
                name.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0, -2, 1f);
                nameParams.leftMargin = dp(12);
                row.addView(name, nameParams);

                TextView mark = text("\u25CB", 20, true, secondary);
                mark.setGravity(Gravity.CENTER);
                row.addView(mark, new LinearLayout.LayoutParams(dp(30), dp(34)));

                rows.add(row);
                marks.add(mark);
                row.setOnClickListener(v -> {
                    selected[0] = index;
                    refresh.run();
                });
            }

            int listHeight = Math.min(appChoices.size() * (dp(52) + dp(6)), dp(210));
            panelView.addView(scroll, new LinearLayout.LayoutParams(-1, listHeight));
        } else {
            // Keadaan kosong: popup tetap keluar supaya pengguna tahu apa yang perlu dibuat
            TextView empty = text(tr(
                    "Tiada app navigasi dijumpai pada peranti ini. Pasang Google Maps, Waze atau app peta lain.",
                    "No navigation apps found on this device. Install Google Maps, Waze or another maps app."),
                    13, false, secondary);
            empty.setPadding(dp(4), dp(10), dp(4), dp(16));
            panelView.addView(empty, new LinearLayout.LayoutParams(-1, -2));
        }

        // Bawah kiri: Allow as default. Bawah kanan: For once only dan Cancel.
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.addView(defaultButton, new LinearLayout.LayoutParams(-2, dp(40)));
        actions.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        actions.addView(onceButton, new LinearLayout.LayoutParams(-2, dp(40)));
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(-2, dp(40));
        cancelParams.leftMargin = dp(7);
        actions.addView(cancelButton, cancelParams);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, -2);
        actionsParams.topMargin = dp(8);
        panelView.addView(actions, actionsParams);

        defaultButton.setOnClickListener(v -> {
            if (selected[0] < 0) return;
            ResolveInfo chosen = appChoices.get(selected[0]);
            preferences.edit()
                    .putString(DEFAULT_NAV_PACKAGE_KEY, chosen.activityInfo.packageName)
                    .apply();
            dialog.dismiss();
            if (settingsMode) {
                Toast.makeText(this, tr("Navigasi lalai: ", "Default navigation: ")
                        + chosen.loadLabel(pm), Toast.LENGTH_SHORT).show();
            } else {
                launchNavigationHandler(chosen, mapIntent);
            }
        });
        onceButton.setOnClickListener(v -> {
            if (settingsMode) {
                preferences.edit().remove(DEFAULT_NAV_PACKAGE_KEY).apply();
                dialog.dismiss();
                Toast.makeText(this, tr("Popup pilihan akan keluar setiap kali peta ditekan.",
                        "The chooser will appear every time you tap the map."),
                        Toast.LENGTH_SHORT).show();
                return;
            }
            if (selected[0] < 0) return;
            ResolveInfo chosen = appChoices.get(selected[0]);
            dialog.dismiss();
            launchNavigationHandler(chosen, mapIntent);
        });
        cancelButton.setOnClickListener(v -> dialog.dismiss());

        refresh.run();

        dialog.setContentView(panelView);
        dialog.setCancelable(true);
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.width = Math.min(
                    getResources().getDisplayMetrics().widthPixels - dp(40), dp(560));
            attributes.height = WindowManager.LayoutParams.WRAP_CONTENT;
            attributes.gravity = Gravity.CENTER;
            attributes.dimAmount = 0.30f;
            window.setAttributes(attributes);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.setBackgroundBlurRadius(dp(22));
            }
        }
    }

    private void launchNavigationHandler(ResolveInfo chosen, Intent mapIntent) {
        try {
            if (chosen == null || chosen.activityInfo == null) {
                Toast.makeText(this, tr("App navigasi yang dipilih tidak tersedia.", "Selected navigation app is unavailable."),
                        Toast.LENGTH_SHORT).show();
                return;
            }
            Intent explicitIntent = new Intent(mapIntent);
            explicitIntent.setClassName(chosen.activityInfo.packageName,
                    chosen.activityInfo.name);
            startActivity(explicitIntent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, tr("App navigasi yang dipilih tidak dapat dibuka.", "The selected navigation app could not be opened."),
                    Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, tr("Tidak dapat membuka app navigasi yang dipilih.", "Unable to open the selected navigation app."),
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityResumed = true;
        updateClock();
        registerBluetoothStatusMonitoring();
        updateConnectivityStatus();
        clockHandler.removeCallbacks(clockRunnable);
        clockHandler.post(clockRunnable);
        if (hasLocationPermission()) startLocationUpdates();
        clockHandler.removeCallbacks(locationRetryRunnable);
        clockHandler.postDelayed(locationRetryRunnable, 4000L);
        clockHandler.removeCallbacks(startupPromptsRunnable);
        clockHandler.postDelayed(startupPromptsRunnable, 1500L);
        navPrefs.registerOnSharedPreferenceChangeListener(navPrefsListener);
        updateNavigationInfo();
        refreshActiveMediaSession();
        artworkHandler.removeCallbacks(artworkRefreshRunnable);
        artworkHandler.post(artworkRefreshRunnable);
    }

    @Override
    protected void onPause() {
        activityResumed = false;
        super.onPause();
        unregisterBluetoothStatusMonitoring();
        clockHandler.removeCallbacks(clockRunnable);
        artworkHandler.removeCallbacks(artworkRefreshRunnable);
        stopLocationUpdates();
        navPrefs.unregisterOnSharedPreferenceChangeListener(navPrefsListener);
        detachMediaController();
    }

    // ---------------------------------------------------------------
    // Destination search (Nominatim) + route (OSRM)
    // ---------------------------------------------------------------

    private String httpGet(String urlString) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlString).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(15000);
        conn.setRequestProperty("User-Agent", USER_AGENT);
        conn.setRequestProperty("Accept-Language", "en");
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) sb.append(line);
                return sb.toString();
            }
        } finally {
            conn.disconnect();
        }
    }

    private void showDestinationSearch() {
        final ArrayList<String> names = new ArrayList<>();
        final ArrayList<double[]> coords = new ArrayList<>();

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(8), dp(18), dp(4));

        EditText input = new EditText(this);
        applyFont(input, false);
        input.setSingleLine(true);
        input.setHint(tr("Cari tempat atau alamat", "Search place or address"));
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        box.addView(input, new LinearLayout.LayoutParams(-1, -2));

        Button searchBtn = new Button(this);
        applyFont(searchBtn, true);
        searchBtn.setText(tr("Cari", "Search"));
        box.addView(searchBtn, new LinearLayout.LayoutParams(-1, -2));

        TextView status = new TextView(this);
        applyFont(status, false);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12 * uiScale());
        status.setPadding(dp(4), dp(6), dp(4), dp(2));
        box.addView(status, new LinearLayout.LayoutParams(-1, -2));

        ListView list = new ListView(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_list_item_1, names) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View row = super.getView(position, convertView, parent);
                if (row instanceof TextView) applyFont((TextView) row, false);
                return row;
            }
        };
        list.setAdapter(adapter);
        box.addView(list, new LinearLayout.LayoutParams(-1, dp(230)));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(tr("Ke mana?", "Where to?"))
                .setView(box)
                .setNegativeButton(tr("Tutup", "Close"), null)
                .create();

        Runnable doSearch = () -> {
            String q = input.getText().toString().trim();
            if (!q.isEmpty()) searchPlaces(q, names, coords, adapter, status);
        };
        input.setOnEditorActionListener((v, actionId, event) -> {
            doSearch.run();
            return true;
        });
        searchBtn.setOnClickListener(v -> doSearch.run());
        list.setOnItemClickListener((parent, view, position, id) -> {
            dialog.dismiss();
            double[] c = coords.get(position);
            planRoute(names.get(position), c[0], c[1]);
        });

        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
    }

    private void searchPlaces(String query, ArrayList<String> names, ArrayList<double[]> coords,
                              ArrayAdapter<String> adapter, TextView status) {
        status.setText(tr("Mencari...", "Searching..."));
        final Location bias = lastLocation;
        new Thread(() -> {
            try {
                StringBuilder url = new StringBuilder(
                        "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=6&q=");
                url.append(URLEncoder.encode(query, "UTF-8"));
                if (bias != null) {
                    double lat = bias.getLatitude(), lon = bias.getLongitude();
                    // Prefer results near the car (not a hard filter).
                    url.append("&viewbox=").append(lon - 0.7).append(",").append(lat + 0.7)
                            .append(",").append(lon + 0.7).append(",").append(lat - 0.7);
                }
                JSONArray arr = new JSONArray(httpGet(url.toString()));
                ArrayList<String> n = new ArrayList<>();
                ArrayList<double[]> c = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    String name = o.optString("display_name", "");
                    if (name.length() > 95) name = name.substring(0, 92) + "...";
                    n.add(name);
                    c.add(new double[]{o.getDouble("lat"), o.getDouble("lon")});
                }
                runOnUiThread(() -> {
                    names.clear();
                    names.addAll(n);
                    coords.clear();
                    coords.addAll(c);
                    adapter.notifyDataSetChanged();
                    status.setText(n.isEmpty() ? tr("Tiada hasil", "No results") : "");
                });
            } catch (Exception e) {
                runOnUiThread(() -> status.setText(tr("Carian gagal. Semak sambungan internet.", "Search failed. Check the internet connection.")));
            }
        }).start();
    }

    private void planRoute(String name, double destLat, double destLon) {
        if (lastLocation == null) {
            Toast.makeText(this, tr("Menunggu lokasi GPS...", "Waiting for GPS location..."), Toast.LENGTH_SHORT).show();
            return;
        }
        final double oLat = lastLocation.getLatitude();
        final double oLon = lastLocation.getLongitude();
        Toast.makeText(this, tr("Mencari laluan...", "Finding route..."), Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            try {
                String url = "https://router.project-osrm.org/route/v1/driving/"
                        + oLon + "," + oLat + ";" + destLon + "," + destLat
                        + "?overview=simplified&geometries=geojson";
                JSONObject root = new JSONObject(httpGet(url));
                if (!"Ok".equals(root.optString("code"))) throw new Exception("no route");
                JSONObject route = root.getJSONArray("routes").getJSONObject(0);
                String coordsJson = route.getJSONObject("geometry")
                        .getJSONArray("coordinates").toString();
                long dist = Math.round(route.getDouble("distance"));
                long dur = Math.round(route.getDouble("duration"));
                runOnUiThread(() -> {
                    routeName = name;
                    routeCoordsJson = coordsJson;
                    routeDestLat = destLat;
                    routeDestLon = destLon;
                    routeDistanceM = dist;
                    routeDurationS = dur;
                    routeActive = true;
                    runMapJs("window.setRoute(" + coordsJson + "," + destLat + ","
                            + destLon + ");");
                    updateNavigationInfo();
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        tr("Tidak dapat mencari laluan. Semak sambungan internet.", "Could not find a route. Check the internet connection."),
                        Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void clearRouteState() {
        routeActive = false;
        routeCoordsJson = null;
        runMapJs("window.clearRoute();");
    }

    private void cancelRoute() {
        clearRouteState();
        updateNavigationInfo();
    }

    /** Pass the planned destination to an installed app that supports geo navigation. */
    private void startRouteNavigation() {
        if (!routeActive) return;
        openNavigationChooser(routeDestLat + "," + routeDestLon);
    }

    private String formatDuration(long seconds) {
        long minutes = Math.max(1, Math.round(seconds / 60.0));
        if (minutes < 60) return minutes + " min";
        return (minutes / 60) + " h " + (minutes % 60) + " min";
    }

    private String formatDistance(long meters) {
        if (meters < 1000) return meters + " m";
        return String.format(Locale.US, "%.1f km", meters / 1000.0);
    }

    // ---------------------------------------------------------------
    // Navigation card + trip card
    // ---------------------------------------------------------------

    private void updateNavigationInfo() {
        if (navCard == null || navigationInfoView == null) return;

        boolean active = navPrefs.getBoolean("active", false);

        // Navigation just started / ended (from the Google Maps notification).
        if (active != wasNavActive) {
            if (active) {
                followUser = true;
                runMapJs("window.setFollow(true);");
            } else {
                followUser = false;
                runMapJs("window.setFollow(false);");
                if (routeActive) clearRouteState(); // arrived or cancelled in Maps
            }
            wasNavActive = active;
        }

        if (active) {
            String title = navPrefs.getString("title", "");
            String body = navPrefs.getString("body", "");
            String sub = navPrefs.getString("sub", "");

            StringBuilder line2 = new StringBuilder(body);
            if (!sub.isEmpty()) {
                if (line2.length() > 0) line2.append("  •  ");
                line2.append(sub);
            }

            navTitleView.setText(title.isEmpty() ? tr("Sedang bernavigasi", "Navigating") : title);
            navBodyView.setText(line2.toString());
            navBodyView.setVisibility(line2.length() == 0 ? View.GONE : View.VISIBLE);

            long stamp = navPrefs.getLong("updated_at", 0);
            boolean hasIcon = navPrefs.getBoolean("has_icon", false);
            if (hasIcon && stamp != navIconStamp) {
                File file = new File(getFilesDir(), NavigationNotificationListener.ICON_FILE);
                Bitmap bmp = file.exists() ? BitmapFactory.decodeFile(file.getAbsolutePath()) : null;
                if (bmp != null) {
                    navIconView.setImageBitmap(bmp);
                    navIconView.setVisibility(View.VISIBLE);
                } else {
                    navIconView.setVisibility(View.GONE);
                }
                navIconStamp = stamp;
            } else if (!hasIcon) {
                navIconView.setVisibility(View.GONE);
                navIconStamp = -1;
            }
            navCard.setVisibility(View.VISIBLE);
        } else {
            navCard.setVisibility(View.GONE);
            navIconStamp = -1;
        }

        boolean planned = routeActive && !active;
        if (planned) {
            tripTitleView.setText(routeName);
            String arrive = formatInDisplayZone("HH:mm", Locale.getDefault(),
                    new Date(System.currentTimeMillis() + routeDurationS * 1000L));
            tripDetailView.setText(formatDuration(routeDurationS) + "  •  "
                    + formatDistance(routeDistanceM) + tr("  •  Tiba ", "  •  Arrive ") + arrive);
        }
        tripCard.setVisibility(planned ? View.VISIBLE : View.GONE);
        searchButton.setVisibility(active ? View.GONE : View.VISIBLE);

        if (active || planned) {
            navigationInfoView.setVisibility(View.GONE);
        } else {
            navigationInfoView.setVisibility(View.VISIBLE);
            String locationProblem = locationProblemText();
            navigationInfoView.setText(locationProblem != null
                    ? locationProblem
                    : (hasNotificationAccess()
                    ? tr("Tekan peta untuk pilih app navigasi", "Tap map to choose navigation app")
                    : tr("Tekan di sini untuk benarkan maklumat navigasi",
                    "Tap here to allow navigation info")));
        }
    }

    // ---------------------------------------------------------------
    // Status bar helpers
    // ---------------------------------------------------------------

    /** Format masa mengikut zon waktu lokasi semasa. */
    private String formatInDisplayZone(String pattern, Locale locale, Date date) {
        SimpleDateFormat format = new SimpleDateFormat(pattern, locale);
        format.setTimeZone(displayTimeZone);
        return format.format(date);
    }

    private void updateClock() {
        if (clockView == null || dateView == null) return;
        Date now = new Date();
        // Waktu ramalan (+1 jam, +2 jam) mesti sentiasa ikut jam semasa
        long currentMinute = now.getTime() / 60000L;
        if (currentMinute != weatherLastSlotMinute) {
            weatherLastSlotMinute = currentMinute;
            updateWeatherViews();
            updatePrayerViews();
            // Semak data cuaca dan waktu solat walaupun kereta tidak bergerak (GPS tiada update baru)
            if (lastLocation != null) {
                maybeRefreshWeather(lastLocation);
                maybeRefreshPrayer(lastLocation);
            }
        }
        clockView.setText(formatInDisplayZone("HH:mm", Locale.getDefault(), now));
        dateView.setText(formatInDisplayZone("dd/MM/yyyy", Locale.getDefault(), now));
    }

    private String cleanWifiSsid(String ssid) {
        if (TextUtils.isEmpty(ssid)) return "";
        String cleaned = ssid.replace("\"", "").trim();
        if (cleaned.isEmpty()
                || "<unknown ssid>".equalsIgnoreCase(cleaned)
                || "0x".equalsIgnoreCase(cleaned)) {
            return "";
        }
        return cleaned;
    }

    @SuppressWarnings("deprecation")
    private String readWifiSsidFromWifiManager() {
        if (!hasLocationPermission()) return "";

        try {
            LocationManager locationManager =
                    (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    && (locationManager == null
                    || !locationManager.isLocationEnabled())) {
                return "";
            }

            WifiManager wifiManager =
                    (WifiManager) getApplicationContext()
                            .getSystemService(Context.WIFI_SERVICE);
            if (wifiManager == null || !wifiManager.isWifiEnabled()) return "";

            WifiInfo info = wifiManager.getConnectionInfo();
            return info == null ? "" : cleanWifiSsid(info.getSSID());
        } catch (SecurityException ignored) {
            return "";
        } catch (Exception ignored) {
            return "";
        }
    }

    // Warna teks pil pada Dark Maroon. Pil kini kaca maroon lutsinar, jadi teks mesti cerah
    // supaya boleh dibaca. Ubah dua nilai ini kalau mahu warna lain.
    // Light Sky: biru lebih tua daripada aksen supaya jelas dibaca pada kaca cerah
    private static final int LIGHT_STATUS_CONNECTED = Color.rgb(28, 96, 168);
    private static final int DARK_STATUS_CONNECTED = Color.WHITE;
    private static final int DARK_STATUS_OFF = Color.rgb(214, 170, 184);

    /**
     * Warna teks pil Wi-Fi dan Bluetooth (termasuk nama rangkaian atau peranti).
     * Light Sky: tiada sambungan = hitam, ada sambungan = kekal biru.
     * Dark Maroon: tiada sambungan = ros malap, ada sambungan = putih.
     */
    private int statusTextColor(boolean connected) {
        if (lightTheme) return connected ? LIGHT_STATUS_CONNECTED : Color.BLACK;
        return connected ? DARK_STATUS_CONNECTED : DARK_STATUS_OFF;
    }

    /** Latar pil Wi-Fi dan Bluetooth: crystal lutsinar biasa untuk kedua-dua tema. */
    private Drawable statusPillDrawable(int radius) {
        return crystalControlDrawable(radius);
    }

    private void updateConnectivityStatus() {
        ConnectivityManager manager =
                (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        Network active = manager == null ? null : manager.getActiveNetwork();
        NetworkCapabilities caps = active == null || manager == null
                ? null : manager.getNetworkCapabilities(active);

        boolean wifiConnected = caps != null
                && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        String wifiName = "";

        if (wifiConnected) {
            // Preferred path: SSID supplied by the active Wi-Fi network.
            if (caps.getTransportInfo() instanceof WifiInfo) {
                try {
                    WifiInfo info = (WifiInfo) caps.getTransportInfo();
                    wifiName = cleanWifiSsid(info.getSSID());
                } catch (SecurityException ignored) {
                    wifiName = "";
                }
            }

            // Fallback for Android builds/emulators that do not expose WifiInfo
            // through NetworkCapabilities.getTransportInfo().
            if (wifiName.isEmpty()) {
                wifiName = readWifiSsidFromWifiManager();
            }
        }

        if (wifiView != null) {
            String label = wifiConnected ? "Wi-Fi" : tr("Wi-Fi mati", "Wi-Fi off");
            if (wifiConnected && !wifiName.isEmpty()) label += " · " + wifiName;
            wifiView.setText(label);
            wifiView.setTextColor(statusTextColor(wifiConnected));
            wifiView.setContentDescription(wifiConnected
                    ? tr("Wi-Fi bersambung", "Wi-Fi connected") + (wifiName.isEmpty() ? "" : " to " + wifiName)
                    : tr("Wi-Fi terputus", "Wi-Fi disconnected"));
        }

        boolean bluetoothEnabled = false;
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter != null) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                    || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED) {
                try {
                    bluetoothEnabled = adapter.isEnabled();
                } catch (SecurityException ignored) {
                    bluetoothEnabled = false;
                }
            }
        }

        if (bluetoothView != null) {
            String label = bluetoothEnabled ? "Bluetooth" : tr("Bluetooth mati", "Bluetooth off");
            if (bluetoothEnabled && !TextUtils.isEmpty(connectedBluetoothName)) {
                label += " · " + connectedBluetoothName;
            }
            bluetoothView.setText(label);
            bluetoothView.setTextColor(statusTextColor(bluetoothEnabled));
            bluetoothView.setContentDescription(bluetoothEnabled
                    ? tr("Bluetooth dihidupkan", "Bluetooth enabled") + (TextUtils.isEmpty(connectedBluetoothName)
                    ? "" : tr(", bersambung ke ", ", connected to ") + connectedBluetoothName)
                    : tr("Bluetooth dimatikan", "Bluetooth disabled"));
        }
    }

    private void registerBluetoothStatusMonitoring() {
        if (!bluetoothReceiverRegistered) {
            IntentFilter filter = new IntentFilter();
            filter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
            filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
            filter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
            filter.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
            try {
                if (Build.VERSION.SDK_INT >= 33) {
                    registerReceiver(bluetoothConnectionReceiver, filter,
                            Context.RECEIVER_NOT_EXPORTED);
                } else {
                    registerReceiver(bluetoothConnectionReceiver, filter);
                }
                bluetoothReceiverRegistered = true;
            } catch (Exception ignored) { }
        }

        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter != null && (Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED)) {
            try {
                adapter.getProfileProxy(this, bluetoothProfileListener,
                        BluetoothProfile.A2DP);
                adapter.getProfileProxy(this, bluetoothProfileListener,
                        BluetoothProfile.HEADSET);
            } catch (SecurityException ignored) { }
        }
    }

    private void refreshBluetoothProfileDevices() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED)) {
            updateConnectivityStatus();
            return;
        }

        String foundName = "";
        try {
            if (a2dpProfile != null) {
                List<BluetoothDevice> devices =
                        a2dpProfile.getConnectedDevices();
                if (devices != null && !devices.isEmpty()) {
                    foundName = devices.get(0).getName();
                }
            }
            if (TextUtils.isEmpty(foundName) && headsetProfile != null) {
                List<BluetoothDevice> devices =
                        headsetProfile.getConnectedDevices();
                if (devices != null && !devices.isEmpty()) {
                    foundName = devices.get(0).getName();
                }
            }
        } catch (SecurityException ignored) { }

        if (!TextUtils.isEmpty(foundName)) connectedBluetoothName = foundName;
        updateConnectivityStatus();
    }

    private void unregisterBluetoothStatusMonitoring() {
        if (bluetoothReceiverRegistered) {
            try {
                unregisterReceiver(bluetoothConnectionReceiver);
            } catch (Exception ignored) { }
            bluetoothReceiverRegistered = false;
        }

        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter != null) {
            try {
                if (a2dpProfile != null) {
                    adapter.closeProfileProxy(BluetoothProfile.A2DP, a2dpProfile);
                    a2dpProfile = null;
                }
                if (headsetProfile != null) {
                    adapter.closeProfileProxy(BluetoothProfile.HEADSET, headsetProfile);
                    headsetProfile = null;
                }
            } catch (Exception ignored) { }
        }
    }

    private void applyTheme() {
        if (lightTheme) {
            background = Color.rgb(235, 243, 250);
            panel = Color.rgb(250, 253, 255);
            panelAlt = Color.rgb(225, 237, 247);
            foreground = Color.rgb(36, 51, 66);
            secondary = Color.rgb(104, 122, 139);
            border = Color.argb(120, 66, 132, 190);   // biru langit lebih gelap sedikit, lutsinar
            accent = Color.rgb(112, 174, 220);
        } else {
            // Dark Maroon: warm burgundy surfaces with a muted rose accent.
            background = Color.rgb(35, 19, 25);
            panel = Color.rgb(59, 32, 41);
            panelAlt = Color.rgb(48, 25, 34);
            foreground = Color.rgb(249, 241, 243);
            secondary = Color.rgb(194, 164, 173);
            border = Color.argb(77, 255, 255, 255);   // putih lutsinar ~30%
            accent = Color.rgb(190, 126, 145);
        }
    }

    // ---------------------------------------------------------------
    // Home screen layout
    // ---------------------------------------------------------------

    private void buildHome() {
        if (!fitRebuilding) uiFitAttempts = 0;   // binaan dari pengguna: mula semula kiraan
        fitRebuilding = false;
        applyTheme();
        destroyMapWebView(); // avoid leaking the old WebView on every rebuild

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(8), dp(12), dp(10));
        root.addView(buildStatusBar(), new LinearLayout.LayoutParams(-1, dp(54)));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(-1, 0, 1f);
        bodyParams.topMargin = dp(8);
        root.addView(body, bodyParams);
        body.addView(buildSidebar(), new LinearLayout.LayoutParams(dp(76), -1));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams contentParams = new LinearLayout.LayoutParams(0, -1, 1f);
        contentParams.leftMargin = dp(10);
        body.addView(content, contentParams);

        LinearLayout map = card();
        map.setPadding(0, 0, 0, 0);
        map.setClipToOutline(true);
        map.setBackground(crystalPanelDrawable(24));

        mapFrame = new FrameLayout(this);
        mapWebView = new WebView(this);
        mapWebView.setBackgroundColor(panelAlt);
        mapWebView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        mapWebView.setVerticalScrollBarEnabled(false);
        mapWebView.setHorizontalScrollBarEnabled(false);
        WebSettings mapSettings = mapWebView.getSettings();
        mapSettings.setJavaScriptEnabled(true);
        mapSettings.setDomStorageEnabled(true);
        // Fail dalam assets (file:///android_asset) tetap boleh dibaca walaupun akses fail ditutup
        mapSettings.setAllowFileAccess(false);
        mapSettings.setAllowContentAccess(false);
        // OpenStreetMap tile servers expect an identifiable user agent.
        mapSettings.setUserAgentString(USER_AGENT);
        mapWebView.addJavascriptInterface(new MapBridge(), "FizzyMaps");
        mapPageLoaded = false;
        mapWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                mapPageLoaded = true;
                pushLastLocationToMap();
                if (routeActive && routeCoordsJson != null) {
                    runMapJs("window.setRoute(" + routeCoordsJson + "," + routeDestLat + ","
                            + routeDestLon + ");");
                }
                runMapJs("window.setFollow(" + followUser + ");");
            }
        });
        mapFrame.addView(mapWebView, new FrameLayout.LayoutParams(-1, -1));

        // --- CarPlay-style navigation card (top-left of the map) ---
        navCard = new LinearLayout(this);
        navCard.setOrientation(LinearLayout.HORIZONTAL);
        navCard.setGravity(Gravity.CENTER_VERTICAL);
        navCard.setPadding(dp(12), dp(10), dp(16), dp(10));
        navCard.setBackground(crystalPanelDrawable(18));
        navCard.setVisibility(View.GONE);

        navIconView = new ImageView(this);
        navIconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        navIconView.setVisibility(View.GONE);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(46), dp(46));
        iconParams.rightMargin = dp(12);
        navCard.addView(navIconView, iconParams);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        navTitleView = text(tr("Sedang bernavigasi", "Navigating"), 17, true, foreground);
        navTitleView.setMaxLines(2);
        navTitleView.setEllipsize(TextUtils.TruncateAt.END);
        navTitleView.setMaxWidth(dp(300));
        navBodyView = text("", 12, false, secondary);
        navBodyView.setMaxLines(2);
        navBodyView.setEllipsize(TextUtils.TruncateAt.END);
        navBodyView.setMaxWidth(dp(300));
        textCol.addView(navTitleView);
        textCol.addView(navBodyView);
        navCard.addView(textCol);

        FrameLayout.LayoutParams navCardParams = new FrameLayout.LayoutParams(
                -2, -2, Gravity.TOP | Gravity.START);
        navCardParams.topMargin = dp(10);
        navCardParams.leftMargin = dp(10);
        mapFrame.addView(navCard, navCardParams);
        navCard.setOnClickListener(v -> openGoogleMaps());

        // --- "Where to?" search button (top-right) ---
        searchButton = text(tr("Ke mana?", "Where to?"), 14, true, foreground);
        searchButton.setGravity(Gravity.CENTER);
        searchButton.setPadding(dp(16), dp(10), dp(16), dp(10));
        searchButton.setBackground(crystalControlDrawable(18));
        FrameLayout.LayoutParams searchParams = new FrameLayout.LayoutParams(
                -2, -2, Gravity.TOP | Gravity.END);
        searchParams.topMargin = dp(10);
        searchParams.rightMargin = dp(10);
        mapFrame.addView(searchButton, searchParams);
        searchButton.setOnClickListener(v -> showDestinationSearch());

        // --- Trip card: planned route with ETA, START and CANCEL (bottom) ---
        tripCard = new LinearLayout(this);
        tripCard.setOrientation(LinearLayout.HORIZONTAL);
        tripCard.setGravity(Gravity.CENTER_VERTICAL);
        tripCard.setPadding(dp(14), dp(10), dp(10), dp(10));
        tripCard.setBackground(crystalPanelDrawable(18));
        tripCard.setVisibility(View.GONE);

        LinearLayout tripText = new LinearLayout(this);
        tripText.setOrientation(LinearLayout.VERTICAL);
        tripTitleView = text("", 15, true, foreground);
        tripTitleView.setMaxLines(1);
        tripTitleView.setEllipsize(TextUtils.TruncateAt.END);
        tripTitleView.setMaxWidth(dp(230));
        tripDetailView = text("", 12, false, secondary);
        tripText.addView(tripTitleView);
        tripText.addView(tripDetailView);
        tripCard.addView(tripText);

        TextView startBtn = text(tr("MULA", "START"), 14, true, Color.WHITE);
        startBtn.setGravity(Gravity.CENTER);
        startBtn.setPadding(dp(16), dp(10), dp(16), dp(10));
        startBtn.setBackground(drawable(Color.rgb(14, 92, 62), Color.rgb(8, 60, 40), 14));
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(-2, -2);
        startParams.leftMargin = dp(14);
        tripCard.addView(startBtn, startParams);
        startBtn.setOnClickListener(v -> startRouteNavigation());

        TextView cancelBtn = text(tr("BATAL", "CANCEL"), 12, true, secondary);
        cancelBtn.setGravity(Gravity.CENTER);
        cancelBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        tripCard.addView(cancelBtn, new LinearLayout.LayoutParams(-2, -2));
        cancelBtn.setOnClickListener(v -> cancelRoute());

        FrameLayout.LayoutParams tripParams = new FrameLayout.LayoutParams(
                -2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        tripParams.bottomMargin = dp(10);
        mapFrame.addView(tripCard, tripParams);

        // --- small hint pill (bottom) ---
        navigationInfoView = text(tr("Tekan peta untuk pilih app navigasi", "Tap map to choose navigation app"), 11, true, foreground);
        navigationInfoView.setGravity(Gravity.CENTER_VERTICAL);
        navigationInfoView.setPadding(dp(10), dp(7), dp(10), dp(7));
        navigationInfoView.setBackground(crystalControlDrawable(12));
        FrameLayout.LayoutParams navInfoParams = new FrameLayout.LayoutParams(
                -2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        navInfoParams.bottomMargin = dp(10);
        mapFrame.addView(navigationInfoView, navInfoParams);
        navigationInfoView.setOnClickListener(v -> {
            if (lastLocation == null) {
                handleLocationHintTap();
            } else if (!hasNotificationAccess()) {
                openNotificationAccessSettings();
            } else {
                openGoogleMaps();
            }
        });

        map.addView(mapFrame, new LinearLayout.LayoutParams(-1, -1));
        map.setOnClickListener(v -> openGoogleMaps());
        mapWebView.loadUrl("file:///android_asset/map.html");
        navIconStamp = -1;
        updateNavigationInfo();

        content.addView(map, new LinearLayout.LayoutParams(0, -1, 0.64f));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(0, -1, 0.36f);
        rightParams.leftMargin = dp(10);
        content.addView(right, rightParams);
        // Give the music card a little more height; its artwork and controls
        // must never be clipped by the weighted right-side layout.
        View musicCard = buildMusicWidget();
        right.addView(musicCard, new LinearLayout.LayoutParams(-1, 0, 1.25f));
        LinearLayout.LayoutParams weatherParams = new LinearLayout.LayoutParams(-1, 0, 1.0f);
        weatherParams.topMargin = dp(8);
        View weatherCard = buildWeatherWidget();
        right.addView(weatherCard, weatherParams);
        LinearLayout.LayoutParams prayerParams = new LinearLayout.LayoutParams(-1, 0, 1.0f);
        prayerParams.topMargin = dp(8);
        View prayerCard = buildPrayerWidget();
        right.addView(prayerCard, prayerParams);
        FrameLayout screen = new FrameLayout(this);
        screen.addView(new FluidBackgroundView(this, lightTheme),
                new FrameLayout.LayoutParams(-1, -1));
        screen.addView(root, new FrameLayout.LayoutParams(-1, -1));
        setContentView(screen);
        scheduleFitCheck(screen, musicCard, weatherCard, prayerCard);
    }

    /**
     * Auto-resize: selepas skrin disusun, semak sama ada kandungan Now Playing, Weather dan
     * Prayer Times muat dalam kad masing-masing. Kalau tidak, seluruh UI dikecilkan sedikit dan
     * dibina semula (maksimum 4 kali) sehingga semua nampak penuh. Skrin disorok seketika
     * supaya pengguna tidak nampak kelipan semasa pembinaan semula.
     */
    private void scheduleFitCheck(final View screen, final View... cards) {
        screen.setAlpha(0f);
        // Jaring keselamatan: paparkan juga kalau semakan tak sempat dijalankan
        screen.postDelayed(() -> screen.setAlpha(1f), 1500L);

        screen.getViewTreeObserver().addOnGlobalLayoutListener(
                new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        for (View card : cards) {
                            if (card.getHeight() <= 0 || card.getWidth() <= 0) return; // belum siap
                        }
                        ViewTreeObserver observer = screen.getViewTreeObserver();
                        if (observer.isAlive()) observer.removeOnGlobalLayoutListener(this);

                        float ratio = fitRatio(cards);
                        if (ratio < 0.995f && uiFitAttempts < 4 && uiFit > 0.61f) {
                            uiFitAttempts++;
                            uiFit = Math.max(0.6f, uiFit * ratio * 0.97f);
                            fitRebuilding = true;
                            clockHandler.post(() -> buildHome());
                        } else {
                            screen.setAlpha(1f);
                        }
                    }
                });
    }

    /** Nisbah terkecil antara ketinggian tersedia dan ketinggian diperlukan semua kad. 1 = muat. */
    private float fitRatio(View... cards) {
        float worst = 1f;
        for (View card : cards) {
            int available = card.getHeight();
            card.measure(View.MeasureSpec.makeMeasureSpec(card.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int needed = card.getMeasuredHeight();
            card.requestLayout();   // pulihkan ukuran sebenar pada susunan seterusnya
            if (needed > available && needed > 0) {
                worst = Math.min(worst, available / (float) needed);
            }
        }
        return worst;
    }

    private View buildStatusBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), 0, dp(12), 0);
        bar.setBackground(crystalPanelDrawable(22));

        LinearLayout leftGroup = new LinearLayout(this);
        leftGroup.setOrientation(LinearLayout.HORIZONTAL);
        leftGroup.setGravity(Gravity.CENTER_VERTICAL);

        clockView = text("--:--", 21, true, foreground);
        dateView = text("--/--/----", 13, false, secondary);

        leftGroup.addView(clockView);
        LinearLayout.LayoutParams dateParams =
                new LinearLayout.LayoutParams(-2, -2);
        dateParams.leftMargin = dp(14);
        leftGroup.addView(dateView, dateParams);
        bar.addView(leftGroup);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout rightGroup = new LinearLayout(this);
        rightGroup.setOrientation(LinearLayout.HORIZONTAL);
        rightGroup.setGravity(Gravity.CENTER_VERTICAL);

        wifiView = text(tr("Wi-Fi mati", "Wi-Fi off"), 12, true, secondary);
        wifiView.setGravity(Gravity.CENTER);
        wifiView.setSingleLine(true);
        wifiView.setEllipsize(TextUtils.TruncateAt.END);
        wifiView.setMaxWidth(dp(155));
        wifiView.setPadding(dp(11), dp(7), dp(11), dp(7));
        wifiView.setBackground(statusPillDrawable(16));

        bluetoothView = text(tr("Bluetooth mati", "Bluetooth off"), 12, true, secondary);
        bluetoothView.setGravity(Gravity.CENTER);
        bluetoothView.setSingleLine(true);
        bluetoothView.setEllipsize(TextUtils.TruncateAt.END);
        bluetoothView.setMaxWidth(dp(155));
        bluetoothView.setPadding(dp(11), dp(7), dp(11), dp(7));
        bluetoothView.setBackground(statusPillDrawable(16));

        LinearLayout.LayoutParams wifiParams =
                new LinearLayout.LayoutParams(-2, dp(34));
        wifiParams.leftMargin = dp(8);
        rightGroup.addView(wifiView, wifiParams);
        wifiView.setOnClickListener(v -> openWifiSettings());

        LinearLayout.LayoutParams bluetoothParams =
                new LinearLayout.LayoutParams(-2, dp(34));
        bluetoothParams.leftMargin = dp(7);
        rightGroup.addView(bluetoothView, bluetoothParams);
        bluetoothView.setOnClickListener(v -> openBluetoothSettings());

        TextView settings = text("⚙", 21, true, foreground);
        settings.setGravity(Gravity.CENTER);
        settings.setBackground(crystalControlDrawable(16));
        LinearLayout.LayoutParams settingsParams =
                new LinearLayout.LayoutParams(dp(38), dp(38));
        settingsParams.leftMargin = dp(8);
        rightGroup.addView(settings, settingsParams);
        settings.setOnClickListener(v -> showSettings());

        bar.addView(rightGroup);
        updateClock();
        updateConnectivityStatus();
        return bar;
    }

    private void openWifiSettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS));
        } catch (Exception e) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {
                Toast.makeText(this, tr("Tidak dapat membuka tetapan Wi-Fi.", "Unable to open Wi-Fi settings."),
                        Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void openBluetoothSettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
        } catch (Exception e) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {
                Toast.makeText(this, tr("Tidak dapat membuka tetapan Bluetooth.", "Unable to open Bluetooth settings."),
                        Toast.LENGTH_SHORT).show();
            }
        }
    }

    private View buildSidebar() {
        LinearLayout rail = card();
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER);
        rail.setPadding(dp(6), dp(8), dp(6), dp(8));
        rail.setBackground(crystalPanelDrawable(24));

        // Five equal slots: four shortcuts plus the fixed All Apps button.
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            addSidebarButton(rail, slot);
        }

        TextView allApps = text("▦", 29, true, foreground);
        allApps.setGravity(Gravity.CENTER);
        allApps.setIncludeFontPadding(false);
        allApps.setBackground(crystalControlDrawable(17));

        LinearLayout.LayoutParams allAppsParams =
                new LinearLayout.LayoutParams(-1, 0, 1f);
        allAppsParams.topMargin = dp(4);
        allAppsParams.bottomMargin = dp(4);
        rail.addView(allApps, allAppsParams);
        allApps.setOnClickListener(v -> showAppDrawer());

        return rail;
    }

    private void addSidebarButton(LinearLayout rail, int slot) {
        String customPkg = preferences.getString(packageKey(slot), "");
        String customCls = preferences.getString(classKey(slot), "");
        boolean hasCustomShortcut = !customPkg.isEmpty() && !customCls.isEmpty();
        String label = hasCustomShortcut
                ? preferences.getString(labelKey(slot), DEFAULT_NAMES[slot])
                : DEFAULT_NAMES[slot];

        LinearLayout button = new LinearLayout(this);
        button.setGravity(Gravity.CENTER);
        button.setBackground(crystalControlDrawable(17));

        LinearLayout.LayoutParams p =
                new LinearLayout.LayoutParams(-1, 0, 1f);
        p.topMargin = dp(4);
        p.bottomMargin = dp(4);
        rail.addView(button, p);

        Drawable icon = null;
        try {
            if (hasCustomShortcut) {
                icon = getPackageManager().getActivityIcon(
                        new ComponentName(customPkg, customCls));
            } else {
                ResolveInfo defaultApp = findDefaultLauncherApp(slot);
                if (defaultApp != null) {
                    icon = defaultApp.loadIcon(getPackageManager());
                }
            }
        } catch (Exception ignored) {
            // Use the slot's simple fallback symbol if its app icon is unavailable.
        }

        if (icon != null) {
            ImageView image = new ImageView(this);
            image.setImageDrawable(icon);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            button.addView(image, new LinearLayout.LayoutParams(dp(30), dp(30)));
        } else {
            TextView fallback = text(DEFAULT_SYMBOLS[slot], 25, true, foreground);
            fallback.setGravity(Gravity.CENTER);
            button.addView(fallback);
        }

        button.setContentDescription(label);
        button.setOnClickListener(v -> launchSidebarApp(slot));
        button.setOnLongClickListener(v -> {
            showSidebarSlotPicker(slot);
            return true;
        });
    }

    private ResolveInfo findDefaultLauncherApp(int slot) {
        if (slot < 0 || slot >= DEFAULT_PACKAGES.length) return null;

        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps =
                getPackageManager().queryIntentActivities(intent, 0);

        for (ResolveInfo app : apps) {
            if (DEFAULT_PACKAGES[slot].equals(app.activityInfo.packageName)) {
                return app;
            }
        }
        return null;
    }

    private void launchSidebarApp(int slot) {
        if (slot < 0 || slot >= SLOT_COUNT) return;

        String pkg = preferences.getString(packageKey(slot), "");
        String cls = preferences.getString(classKey(slot), "");

        if (pkg.isEmpty() || cls.isEmpty()) {
            ResolveInfo defaultApp = findDefaultLauncherApp(slot);
            if (defaultApp == null) {
                Toast.makeText(this,
                        DEFAULT_NAMES[slot] + tr(" tidak dipasang atau tidak tersedia.", " is not installed or unavailable."),
                        Toast.LENGTH_SHORT).show();
                return;
            }
            pkg = defaultApp.activityInfo.packageName;
            cls = defaultApp.activityInfo.name;
        }

        Intent launch = new Intent();
        launch.setClassName(pkg, cls);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launch);
        } catch (Exception e) {
            Toast.makeText(this, tr("Tidak dapat membuka ", "Unable to open ") + DEFAULT_NAMES[slot] + ".",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private String packageKey(int slot) { return "sidebar_" + slot + "_package"; }
    private String classKey(int slot) { return "sidebar_" + slot + "_class"; }
    private String labelKey(int slot) { return "sidebar_" + slot + "_label"; }

    private List<ResolveInfo> getInstalledLauncherApps() {
        PackageManager pm = getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(intent, 0);
        Collections.sort(apps, (a, b) ->
                a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString()));
        return apps;
    }

    private void showSidebarSlotPicker(int slot) {
        List<ResolveInfo> apps = getInstalledLauncherApps();
        PackageManager pm = getPackageManager();

        if (apps.isEmpty()) {
            Toast.makeText(this, tr("Tiada aplikasi yang boleh dilancarkan dijumpai", "No launchable applications found"),
                    Toast.LENGTH_SHORT).show();
            return;
        }

        String currentLabel = preferences.getString(
                labelKey(slot), DEFAULT_NAMES[slot]);

        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(14), dp(16), dp(12));
        panel.setBackground(crystalPanelDrawable(24));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);

        TextView title = text(tr("Pilih pintasan", "Choose Shortcut"), 20, true, foreground);
        TextView subtitle = text(
                tr("Pintasan ", "Shortcut ") + (slot + 1) + tr("  •  Semasa: ", "  •  Current: ") + currentLabel,
                11, false, secondary);
        subtitle.setMaxLines(1);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        heading.addView(title);
        heading.addView(subtitle);

        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView close = text("✕", 20, true, foreground);
        close.setGravity(Gravity.CENTER);
        close.setBackground(crystalControlDrawable(14));
        header.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
        panel.addView(header);
        close.setOnClickListener(v -> dialog.dismiss());

        TextView instruction = text(
                tr("Pilih aplikasi yang dipasang untuk slot bar sisi ini.", "Select an installed application for this sidebar slot."),
                12, false, secondary);
        LinearLayout.LayoutParams instructionParams =
                new LinearLayout.LayoutParams(-1, -2);
        instructionParams.topMargin = dp(10);
        instructionParams.bottomMargin = dp(8);
        panel.addView(instruction, instructionParams);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(true);

        LinearLayout appList = new LinearLayout(this);
        appList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(appList, new ScrollView.LayoutParams(-1, -2));

        for (ResolveInfo app : apps) {
            String label = app.loadLabel(pm).toString();

            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(7), dp(10), dp(7));
            row.setBackground(crystalControlDrawable(15));

            LinearLayout.LayoutParams rowParams =
                    new LinearLayout.LayoutParams(-1, dp(54));
            rowParams.bottomMargin = dp(5);
            appList.addView(row, rowParams);

            ImageView appIcon = new ImageView(this);
            appIcon.setImageDrawable(app.loadIcon(pm));
            appIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            row.addView(appIcon, new LinearLayout.LayoutParams(dp(32), dp(32)));

            TextView appName = text(label, 14, true, foreground);
            appName.setMaxLines(1);
            appName.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams appNameParams =
                    new LinearLayout.LayoutParams(0, -2, 1f);
            appNameParams.leftMargin = dp(11);
            row.addView(appName, appNameParams);

            TextView choose = text("›", 25, true, secondary);
            choose.setGravity(Gravity.CENTER);
            row.addView(choose, new LinearLayout.LayoutParams(dp(24), dp(36)));

            row.setOnClickListener(v -> {
                String pkg = app.activityInfo.packageName;
                String cls = app.activityInfo.name;

                preferences.edit()
                        .putString(packageKey(slot), pkg)
                        .putString(classKey(slot), cls)
                        .putString(labelKey(slot), label)
                        .apply();

                dialog.dismiss();
                buildHome();
                Toast.makeText(this, label + tr(" ditambah ke bar sisi", " added to sidebar"),
                        Toast.LENGTH_SHORT).show();
            });
        }

        LinearLayout.LayoutParams scrollParams =
                new LinearLayout.LayoutParams(-1, 0, 1f);
        panel.addView(scroll, scrollParams);

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        TextView reset = text(tr("Tetap semula ke lalai", "Reset to Default"), 12, true, foreground);
        reset.setGravity(Gravity.CENTER);
        reset.setPadding(dp(12), 0, dp(12), 0);
        reset.setBackground(crystalControlDrawable(14));
        actions.addView(reset, new LinearLayout.LayoutParams(-2, dp(40)));

        TextView cancel = text(tr("Batal", "Cancel"), 12, true, foreground);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(16), 0, dp(16), 0);
        cancel.setBackground(crystalControlDrawable(14));
        LinearLayout.LayoutParams cancelParams =
                new LinearLayout.LayoutParams(-2, dp(40));
        cancelParams.leftMargin = dp(7);
        actions.addView(cancel, cancelParams);

        LinearLayout.LayoutParams actionsParams =
                new LinearLayout.LayoutParams(-1, -2);
        actionsParams.topMargin = dp(9);
        panel.addView(actions, actionsParams);

        reset.setOnClickListener(v -> {
            preferences.edit()
                    .remove(packageKey(slot))
                    .remove(classKey(slot))
                    .remove(labelKey(slot))
                    .apply();

            dialog.dismiss();
            buildHome();
            Toast.makeText(this,
                    tr("Pintasan ", "Shortcut ") + (slot + 1) + tr(" ditetap semula ke lalai", " reset to default"),
                    Toast.LENGTH_SHORT).show();
        });
        cancel.setOnClickListener(v -> dialog.dismiss());

        dialog.setContentView(panel);
        dialog.setCancelable(true);
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setLayout(
                    Math.min(getResources().getDisplayMetrics().widthPixels - dp(32),
                            dp(620)),
                    (int) (getResources().getDisplayMetrics().heightPixels * 0.86f));
        }
    }

    private View buildMusicWidget() {
        LinearLayout box = card();
        box.setBackground(crystalPanelDrawable(22));
        // Compact spacing so the complete transport row stays inside the card
        // on short landscape head-unit screens.
        box.setPadding(dp(10), dp(6), dp(10), dp(6));
        box.setClipToPadding(true);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(text(tr("♫  SEDANG DIMAINKAN", "♫  NOW PLAYING"), 11, true, secondary));
        box.setOnClickListener(v -> openActiveMusicApp());

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setGravity(Gravity.CENTER_VERTICAL);

        musicArtworkView = new ImageView(this);
        musicArtworkView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        musicArtworkView.setBackground(crystalControlDrawable(12));
        setArtworkPlaceholder();
        LinearLayout.LayoutParams artParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        artParams.rightMargin = dp(9);
        content.addView(musicArtworkView, artParams);

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setGravity(Gravity.CENTER_VERTICAL);

        musicTitleView = text(tr("Tiada muzik dimainkan", "No music playing"), 14, true, foreground);
        musicTitleView.setMaxLines(1);
        musicTitleView.setEllipsize(TextUtils.TruncateAt.END);
        musicArtistView = text(tr("Mainkan muzik dalam app yang disokong", "Play music on any supported app"), 10, false, secondary);
        musicArtistView.setMaxLines(1);
        musicArtistView.setEllipsize(TextUtils.TruncateAt.END);
        details.addView(musicTitleView);
        details.addView(musicArtistView);
        content.addView(details, new LinearLayout.LayoutParams(0, -2, 1f));
        box.addView(content);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);

        TextView previous = mediaControlButton("⏮");
        TextView playPause = mediaControlButton("▶");
        TextView next = mediaControlButton("⏭");
        musicPlayPauseView = playPause;

        LinearLayout.LayoutParams previousParams =
                new LinearLayout.LayoutParams(0, dp(28), 1f);
        previousParams.rightMargin = dp(2);
        LinearLayout.LayoutParams playPauseParams =
                new LinearLayout.LayoutParams(0, dp(28), 1f);
        playPauseParams.leftMargin = dp(1);
        playPauseParams.rightMargin = dp(1);
        LinearLayout.LayoutParams nextParams =
                new LinearLayout.LayoutParams(0, dp(28), 1f);
        nextParams.leftMargin = dp(2);

        controls.addView(previous, previousParams);
        controls.addView(playPause, playPauseParams);
        controls.addView(next, nextParams);
        previous.setOnClickListener(v -> sendMediaCommand(0));
        playPause.setOnClickListener(v -> sendMediaCommand(1));
        next.setOnClickListener(v -> sendMediaCommand(2));

        LinearLayout.LayoutParams controlsParams =
                new LinearLayout.LayoutParams(-1, dp(28));
        controlsParams.topMargin = dp(4);
        box.addView(controls, controlsParams);
        return box;
    }

    private TextView mediaControlButton(String symbol) {
        TextView button = text(symbol, 18, true, foreground);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setPadding(0, 0, 0, 0);
        button.setBackground(crystalControlDrawable(10));
        return button;
    }

    private void refreshActiveMediaSession() {
        if (!hasNotificationAccess()) {
            showNoMediaSession(tr("Benarkan FIZZY OS di bawah Akses notifikasi", "Allow FIZZY OS under Notification access"));
            return;
        }
        try {
            if (mediaSessionManager == null) {
                mediaSessionManager = (MediaSessionManager)
                        getSystemService(Context.MEDIA_SESSION_SERVICE);
            }
            if (mediaSessionManager == null) {
                showNoMediaSession(tr("Kawalan media tidak tersedia", "Media controls unavailable"));
                return;
            }

            List<MediaController> sessions = mediaSessionManager.getActiveSessions(
                    new ComponentName(this, NavigationNotificationListener.class));
            MediaController selected = null;

            for (MediaController controller : sessions) {
                PlaybackState state = controller.getPlaybackState();
                if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
                    selected = controller;
                    break;
                }
            }
            if (selected == null && !sessions.isEmpty()) selected = sessions.get(0);

            if (selected == null) {
                detachMediaController();
                showNoMediaSession(tr("Mainkan muzik dalam Spotify atau app muzik lain", "Play music on Spotify or another music app"));
                return;
            }

            if (activeMediaController != null
                    && activeMediaController.getSessionToken().equals(selected.getSessionToken())) {
                updateMusicWidget(selected.getMetadata(), selected.getPlaybackState(), selected);
                return;
            }

            detachMediaController();
            activeMediaController = selected;
            mediaControllerCallback = new MediaController.Callback() {
                @Override
                public void onMetadataChanged(MediaMetadata metadata) {
                    runOnUiThread(() -> updateMusicWidget(
                            metadata,
                            activeMediaController == null ? null : activeMediaController.getPlaybackState(),
                            activeMediaController));
                }

                @Override
                public void onPlaybackStateChanged(PlaybackState state) {
                    runOnUiThread(() -> updateMusicWidget(
                            activeMediaController == null ? null : activeMediaController.getMetadata(),
                            state, activeMediaController));
                }

                @Override
                public void onSessionDestroyed() {
                    runOnUiThread(() -> {
                        detachMediaController();
                        refreshActiveMediaSession();
                    });
                }
            };
            activeMediaController.registerCallback(mediaControllerCallback);
            updateMusicWidget(selected.getMetadata(), selected.getPlaybackState(), selected);
        } catch (SecurityException e) {
            showNoMediaSession(tr("Hidupkan FIZZY OS di bawah Akses notifikasi", "Enable FIZZY OS under Notification access"));
        } catch (Exception e) {
            showNoMediaSession(tr("Tiada sesi muzik aktif", "No active music session"));
        }
    }

    private void detachMediaController() {
        if (activeMediaController != null && mediaControllerCallback != null) {
            try {
                activeMediaController.unregisterCallback(mediaControllerCallback);
            } catch (Exception ignored) { }
        }
        activeMediaController = null;
        mediaControllerCallback = null;
    }

    private void showNoMediaSession(String message) {
        if (musicTitleView != null) musicTitleView.setText(tr("Tiada muzik dimainkan", "No music playing"));
        if (musicArtistView != null) musicArtistView.setText(message);
        if (musicArtworkView != null) {
            currentArtworkUri = "";
            artworkRequestId++;
            setArtworkPlaceholder();
        }
        if (musicPlayPauseView != null) musicPlayPauseView.setText("▶");
    }

    private void updateMusicWidget(MediaMetadata metadata, PlaybackState state,
                                   MediaController controller) {
        if (musicTitleView == null) return;

        String title = metadata == null ? "" :
                metadata.getString(MediaMetadata.METADATA_KEY_TITLE);
        String artist = metadata == null ? "" :
                metadata.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (TextUtils.isEmpty(artist) && metadata != null) {
            artist = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        }

        if (TextUtils.isEmpty(title) && controller != null) {
            try {
                title = getPackageManager().getApplicationLabel(
                                getPackageManager().getApplicationInfo(controller.getPackageName(), 0))
                        .toString();
            } catch (Exception ignored) { }
        }

        musicTitleView.setText(TextUtils.isEmpty(title) ? tr("Lagu tidak diketahui", "Unknown track") : title);
        musicArtistView.setText(TextUtils.isEmpty(artist) ? " " : artist);

        // Prefer embedded artwork bitmaps. Some players (including YouTube) provide
        // artwork as a content:// or https:// URI instead of a Bitmap.
        Bitmap artwork = null;
        String artworkUri = "";

        if (metadata != null) {
            try {
                artwork = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (artwork == null) artwork = metadata.getBitmap(MediaMetadata.METADATA_KEY_ART);
                if (artwork == null) artwork = metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            } catch (Exception ignored) { }

            if (artwork == null) {
                artworkUri = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI);
                if (TextUtils.isEmpty(artworkUri)) {
                    artworkUri = metadata.getString(MediaMetadata.METADATA_KEY_ART_URI);
                }
                if (TextUtils.isEmpty(artworkUri)) {
                    artworkUri = metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI);
                }
            }
        }

        if (artwork != null) {
            currentArtworkUri = "";
            artworkRequestId++;
            setArtworkBitmap(artwork);
        } else if (!TextUtils.isEmpty(artworkUri)) {
            loadMusicArtworkUri(artworkUri);
        } else {
            currentArtworkUri = "";
            artworkRequestId++;
            Bitmap notificationArtwork = loadNotificationMusicArtwork();
            if (notificationArtwork != null) {
                setArtworkBitmap(notificationArtwork);
            } else {
                setArtworkPlaceholder();
            }
        }

        boolean playing = state != null && state.getState() == PlaybackState.STATE_PLAYING;
        musicPlayPauseView.setText(playing ? "Ⅱ" : "▶");
    }

    private void refreshNotificationArtworkIfNeeded() {
        if (musicArtworkView == null || activeMediaController == null) return;
        File artworkFile = new File(getFilesDir(), NavigationNotificationListener.MUSIC_ART_FILE);
        long stamp = artworkFile.isFile() ? artworkFile.lastModified() : -1L;
        if (stamp <= 0 || stamp == lastNotificationArtworkStamp) return;

        Bitmap bitmap = loadNotificationMusicArtwork();
        if (bitmap != null) {
            lastNotificationArtworkStamp = stamp;
            // Only use the notification image when metadata did not provide its own artwork.
            MediaMetadata metadata = activeMediaController.getMetadata();
            boolean metadataHasArtwork = false;
            if (metadata != null) {
                try {
                    metadataHasArtwork =
                            metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) != null
                                    || metadata.getBitmap(MediaMetadata.METADATA_KEY_ART) != null
                                    || metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) != null
                                    || !TextUtils.isEmpty(metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI))
                                    || !TextUtils.isEmpty(metadata.getString(MediaMetadata.METADATA_KEY_ART_URI))
                                    || !TextUtils.isEmpty(metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI));
                } catch (Exception ignored) { }
            }
            if (!metadataHasArtwork) {
                currentArtworkUri = "";
                artworkRequestId++;
                setArtworkBitmap(bitmap);
            }
        }
    }

    private Bitmap loadNotificationMusicArtwork() {
        try {
            // Guna gambar notification hanya kalau datang dari app muzik yang tengah aktif
            if (activeMediaController == null) return null;

            SharedPreferences musicPrefs = getSharedPreferences(
                    NavigationNotificationListener.MUSIC_PREFS, MODE_PRIVATE);
            String artworkPackage = musicPrefs.getString(
                    NavigationNotificationListener.MUSIC_PKG_KEY, "");
            if (!artworkPackage.equals(activeMediaController.getPackageName())) return null;

            File artworkFile = new File(getFilesDir(),
                    NavigationNotificationListener.MUSIC_ART_FILE);
            if (!artworkFile.isFile() || artworkFile.length() <= 0) return null;

            Bitmap bitmap = BitmapFactory.decodeFile(artworkFile.getAbsolutePath());
            if (bitmap == null || bitmap.getWidth() < 32 || bitmap.getHeight() < 32) return null;
            return bitmap;
        } catch (Exception ignored) {
            return null;
        }
    }

    private void loadMusicArtworkUri(String artworkUri) {
        if (musicArtworkView == null || TextUtils.isEmpty(artworkUri)) return;
        if (artworkUri.equals(currentArtworkUri)) return;

        currentArtworkUri = artworkUri;
        final int requestId = ++artworkRequestId;
        final Uri uri;
        try {
            uri = Uri.parse(artworkUri);
        } catch (Exception e) {
            setArtworkPlaceholder();
            return;
        }

        // Keep the current artwork while the new one loads to avoid flicker.
        Thread loader = new Thread(() -> {
            Bitmap bitmap = null;
            try {
                String scheme = uri.getScheme();
                if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                    java.net.URLConnection connection =
                            new URL(artworkUri).openConnection();
                    connection.setConnectTimeout(5000);
                    connection.setReadTimeout(5000);
                    try (java.io.InputStream input = connection.getInputStream()) {
                        bitmap = BitmapFactory.decodeStream(input);
                    }
                } else {
                    try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                        if (input != null) bitmap = BitmapFactory.decodeStream(input);
                    }
                }
            } catch (Exception ignored) {
                // Some apps expose artwork URIs that are not readable by other apps.
            }

            final Bitmap result = bitmap;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (requestId != artworkRequestId) return;
                if (!artworkUri.equals(currentArtworkUri)) return;

                if (result != null) {
                    setArtworkBitmap(result);
                } else {
                    Bitmap notificationArtwork = loadNotificationMusicArtwork();
                    if (notificationArtwork != null) {
                        setArtworkBitmap(notificationArtwork);
                    } else {
                        setArtworkPlaceholder();
                    }
                }
            });
        }, "FizzyMusicArtwork");
        loader.setDaemon(true);
        loader.start();
    }

    /** Gambar album sebenar: penuhkan petak. */
    private void setArtworkBitmap(Bitmap bitmap) {
        if (musicArtworkView == null) return;
        musicArtworkView.setPadding(0, 0, 0, 0);
        musicArtworkView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        musicArtworkView.setImageBitmap(bitmap);
    }

    /** Tiada gambar album: tunjuk logo app yang tengah main (YouTube, Spotify dan lain-lain). */
    private void setArtworkPlaceholder() {
        if (musicArtworkView == null) return;
        Drawable appIcon = null;
        if (activeMediaController != null) {
            try {
                appIcon = getPackageManager()
                        .getApplicationIcon(activeMediaController.getPackageName());
            } catch (Exception ignored) { }
        }
        if (appIcon != null) {
            musicArtworkView.setPadding(dp(5), dp(5), dp(5), dp(5));
            musicArtworkView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            musicArtworkView.setImageDrawable(appIcon);
        } else {
            musicArtworkView.setPadding(0, 0, 0, 0);
            musicArtworkView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            musicArtworkView.setImageResource(android.R.drawable.ic_media_play);
        }
    }

    /** Tekan widget Now Playing: buka app muzik yang sedang aktif. */
    private void openActiveMusicApp() {
        MediaController controller = activeMediaController;
        if (controller == null) {
            refreshActiveMediaSession();
            Toast.makeText(this, tr("Tiada app muzik yang aktif.", "No active music app."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String pkg = controller.getPackageName();

        // Cara 1: buka app terus. Launcher di foreground jadi sentiasa dibenarkan oleh sistem.
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                startActivity(launch);
                return;
            }
        } catch (Exception ignored) { }

        // Cara 2: cadangan, buka skrin player melalui session activity app tu
        try {
            PendingIntent sessionActivity = controller.getSessionActivity();
            if (sessionActivity != null) {
                sessionActivity.send();
                return;
            }
        } catch (Exception ignored) { }

        Toast.makeText(this, tr("Tak dapat buka app muzik ini.", "Unable to open this music app."),
                Toast.LENGTH_SHORT).show();
    }

    private void sendMediaCommand(int command) {
        MediaController controller = activeMediaController;
        if (controller == null) {
            refreshActiveMediaSession();
            Toast.makeText(this, tr("Tiada app muzik aktif dijumpai.", "No active music app found."), Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            MediaController.TransportControls controls = controller.getTransportControls();
            if (command == 0) controls.skipToPrevious();
            else if (command == 1) {
                PlaybackState state = controller.getPlaybackState();
                if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
                    controls.pause();
                } else {
                    controls.play();
                }
            } else controls.skipToNext();
        } catch (Exception e) {
            Toast.makeText(this, tr("App muzik ini tidak menyokong kawalan itu.", "This music app does not support that control."),
                    Toast.LENGTH_SHORT).show();
        }
    }

    // Follow Android's system language. The Hijri date supplied by JAKIM
    // is intentionally kept exactly as received.
    private boolean isMalaySystemLanguage() {
        return "ms".equalsIgnoreCase(Locale.getDefault().getLanguage());
    }

    // ---------------------------------------------------------------
    // Prompt permulaan: hidupkan Lokasi dan jadikan FIZZY OS skrin utama lalai
    // ---------------------------------------------------------------

    /** Adakah FIZZY OS ialah app skrin utama (HOME) lalai sekarang? */
    private boolean isDefaultHome() {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo info = getPackageManager()
                    .resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            return info != null && info.activityInfo != null
                    && getPackageName().equals(info.activityInfo.packageName);
        } catch (Exception e) {
            return true; // kalau tak dapat semak, jangan ganggu pengguna
        }
    }

    /** Minta sistem jadikan FIZZY OS skrin utama lalai (Android 10 ke atas). */
    private void requestHomeRole() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                RoleManager roleManager = (RoleManager) getSystemService(Context.ROLE_SERVICE);
                if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                    startActivityForResult(
                            roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME),
                            REQUEST_HOME_ROLE);
                    return;
                }
            }
        } catch (Exception ignored) { }
        try {
            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        } catch (Exception ignored) { }
        Toast.makeText(this, tr("Tetapkan app skrin utama lalai melalui tetapan sistem atau adb.",
                "Set the default home app in system settings or with adb."),
                Toast.LENGTH_LONG).show();
    }

    /** Popup crystal ringkas: satu butang utama (menyala) dan satu butang sekunder. */
    private void showCrystalPrompt(String title, String message, String primaryLabel,
                                   Runnable primaryAction, String secondaryLabel) {
        promptShowing = true;
        final boolean[] leftApp = {false};

        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout panelView = new LinearLayout(this);
        panelView.setOrientation(LinearLayout.VERTICAL);
        panelView.setPadding(dp(20), dp(18), dp(20), dp(16));
        panelView.setBackground(crystalPanelDrawable(24));
        panelView.setElevation(dp(18));

        panelView.addView(text(title, 20, true, foreground));
        TextView body = text(message, 13, false, secondary);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(-1, -2);
        bodyParams.topMargin = dp(8);
        bodyParams.bottomMargin = dp(14);
        panelView.addView(body, bodyParams);

        TextView secondaryButton = secondaryLabel == null ? null : dialogButton(secondaryLabel);
        TextView primaryButton = dialogButton(primaryLabel);
        if (secondaryButton != null) styleDialogButton(secondaryButton, true, false);
        styleDialogButton(primaryButton, true, true);

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        if (secondaryButton != null) {
            actions.addView(secondaryButton, new LinearLayout.LayoutParams(-2, dp(40)));
        }
        LinearLayout.LayoutParams primaryParams = new LinearLayout.LayoutParams(-2, dp(40));
        primaryParams.leftMargin = secondaryButton != null ? dp(8) : 0;
        actions.addView(primaryButton, primaryParams);
        panelView.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        primaryButton.setOnClickListener(v -> {
            leftApp[0] = true;          // app akan ke tetapan, prompt seterusnya menunggu onResume
            dialog.dismiss();
            primaryAction.run();
        });
        if (secondaryButton != null) secondaryButton.setOnClickListener(v -> dialog.dismiss());

        dialog.setContentView(panelView);
        dialog.setCancelable(true);
        dialog.setOnDismissListener(d -> {
            promptShowing = false;
            if (!leftApp[0]) runStartupPrompts();   // sambung ke prompt seterusnya
        });
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.width = Math.min(
                    getResources().getDisplayMetrics().widthPixels - dp(40), dp(520));
            attributes.height = WindowManager.LayoutParams.WRAP_CONTENT;
            attributes.gravity = Gravity.CENTER;
            attributes.dimAmount = 0.30f;
            window.setAttributes(attributes);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.setBackgroundBlurRadius(dp(22));
            }
        }
    }

    /**
     * Paparkan prompt permulaan satu demi satu (setiap satu sekali sahaja setiap kali app dibuka):
     * 1) Lokasi dimatikan, 2) FIZZY OS belum jadi skrin utama lalai.
     */
    private void runStartupPrompts() {
        if (promptShowing || isFinishing() || isDestroyed() || !activityResumed) return;
        if (locationPermissionPending) return;      // tunggu dialog kebenaran selesai

        if (!locationPromptShown && hasLocationPermission() && !isLocationOn()) {
            locationPromptShown = true;
            showCrystalPrompt(
                    tr("Hidupkan Lokasi", "Turn on Location"),
                    tr("Lokasi perlu dihidupkan supaya peta, cuaca dan waktu solat berfungsi.",
                            "Location must be on so the map, weather and prayer times work."),
                    tr("Hidupkan", "Turn on"),
                    () -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (Exception e) {
                            openAndroidSystemSettings();
                        }
                    },
                    tr("Nanti", "Not now"));
            return;
        }

        if (!homePromptShown && !isDefaultHome()) {
            homePromptShown = true;
            showCrystalPrompt(
                    tr("Guna FIZZY OS sebagai lalai?", "Use FIZZY OS as default?"),
                    tr("Butang Home akan sentiasa kembali ke FIZZY OS, bukan launcher Android asal. "
                                    + "Anda boleh tukar semula bila-bila masa dalam Settings.",
                            "The Home button will always return to FIZZY OS instead of the stock "
                                    + "Android launcher. You can switch back anytime in Settings."),
                    tr("Guna sebagai lalai", "Use as default"),
                    this::requestHomeRole,
                    tr("Nanti", "Not now"));
        }
    }

    /** Pilih teks Melayu atau English ikut bahasa sistem Android. */
    private String tr(String malay, String english) {
        return isMalaySystemLanguage() ? malay : english;
    }

    private boolean isLocationOn() {
        LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (manager == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return manager.isLocationEnabled();
            return manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                    || manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        } catch (Exception e) {
            return false;
        }
    }

    /** Sebab lokasi belum dikesan. Null kalau lokasi sudah ada. */
    private String locationProblemText() {
        if (lastLocation != null) return null;
        if (!hasLocationPermission()) {
            return tr("Tekan di sini untuk benarkan lokasi", "Tap here to allow location");
        }
        if (!isLocationOn()) {
            return tr("Lokasi dimatikan. Tekan untuk buka tetapan",
                    "Location is off. Tap to open settings");
        }
        return tr("Mencari isyarat GPS...", "Searching for GPS signal...");
    }

    private void handleLocationHintTap() {
        if (!hasLocationPermission()) {
            if (locationPermissionAsked) {
                openAppDetailsSettings();   // dialog kebenaran tidak muncul lagi
            } else {
                locationPermissionAsked = true;
                requestLocationPermissionIfNeeded();
            }
            return;
        }
        if (!isLocationOn()) {
            try {
                startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e) {
                openAndroidSystemSettings();
            }
            return;
        }
        startLocationUpdates();
        Toast.makeText(this, tr("Mencari isyarat GPS...", "Searching for GPS signal..."),
                Toast.LENGTH_SHORT).show();
    }

    private void openAppDetailsSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            openAndroidSystemSettings();
        }
    }

    private String appLabelFor(String packageName) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString();
        } catch (Exception e) {
            return packageName;
        }
    }

    private String prayerDisplayName(int index) {
        String[] english = {"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"};
        return isMalaySystemLanguage() ? PRAYER_NAMES[index] : english[index];
    }

    private String localizedPrayerHeader() {
        return isMalaySystemLanguage() ? "WAKTU SOLAT" : "PRAYER TIMES";
    }

    private View buildWeatherWidget() {
        LinearLayout box = card();
        box.setBackground(crystalPanelDrawable(22));
        box.setPadding(dp(14), dp(8), dp(14), dp(8));
        box.setGravity(Gravity.CENTER_VERTICAL);

        weatherPlaceView = text("", 12, true, secondary);
        weatherPlaceView.setMaxLines(1);
        weatherPlaceView.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(weatherPlaceView);

        // Baris suhu: suhu besar di kiri, keadaan cuaca + terasa + hujan di kanan
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        weatherTempView = text("", 24, true, foreground);
        row.addView(weatherTempView);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        weatherConditionView = text("", 13, true, foreground);
        weatherConditionView.setMaxLines(1);
        weatherConditionView.setEllipsize(TextUtils.TruncateAt.END);
        weatherFeelsView = text("", 11, false, secondary);
        weatherFeelsView.setMaxLines(1);
        weatherFeelsView.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(weatherConditionView);
        info.addView(weatherFeelsView);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(0, -2, 1f);
        infoParams.leftMargin = dp(10);
        row.addView(info, infoParams);
        box.addView(row);

        // Baris ramalan: sekarang + 1 jam dan sekarang + 2 jam (ikut waktu sebenar)
        weatherSlotRow = new LinearLayout(this);
        weatherSlotRow.setOrientation(LinearLayout.HORIZONTAL);
        weatherSlot1View = weatherSlotView();
        weatherSlot2View = weatherSlotView();
        weatherSlotRow.addView(weatherSlot1View, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams slot2Params = new LinearLayout.LayoutParams(0, -2, 1f);
        slot2Params.leftMargin = dp(6);
        weatherSlotRow.addView(weatherSlot2View, slot2Params);
        LinearLayout.LayoutParams slotRowParams = new LinearLayout.LayoutParams(-1, -2);
        slotRowParams.topMargin = dp(4);
        box.addView(weatherSlotRow, slotRowParams);

        updateWeatherViews();
        return box;
    }

    private TextView weatherSlotView() {
        TextView view = text("", 10, true, foreground);
        view.setGravity(Gravity.CENTER);
        view.setMaxLines(2);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setPadding(dp(4), dp(3), dp(4), dp(3));
        view.setBackground(crystalControlDrawable(10));
        return view;
    }

    /** Nilai pada masa tertentu, dikira antara dua jam terdekat (interpolasi). */
    private double weatherValueAt(double[] values, long epochSeconds) {
        if (weatherHourTimes.length < 2 || values.length != weatherHourTimes.length) {
            return Double.NaN;
        }
        for (int i = 0; i < weatherHourTimes.length - 1; i++) {
            long t0 = weatherHourTimes[i];
            long t1 = weatherHourTimes[i + 1];
            if (epochSeconds >= t0 && epochSeconds <= t1) {
                double a = values[i];
                double b = values[i + 1];
                if (Double.isNaN(a)) return b;
                if (Double.isNaN(b)) return a;
                double fraction = (epochSeconds - t0) / (double) (t1 - t0);
                return a + (b - a) * fraction;
            }
        }
        return Double.NaN;
    }

    private String weatherSlotText(long epochSeconds) {
        String time = formatInDisplayZone("h:mm a", Locale.US, new Date(epochSeconds * 1000L));
        double temp = weatherValueAt(weatherHourTemps, epochSeconds);
        double rain = weatherValueAt(weatherHourRain, epochSeconds);
        String tempText = Double.isNaN(temp) ? "--" : Math.round(temp) + "\u00B0C";
        String rainText = Double.isNaN(rain) ? "--" : Math.round(rain) + "%";
        return time + "  " + tempText + "\n" + (isMalaySystemLanguage() ? "Hujan " : "Rain ") + rainText;
    }

    private void updateWeatherViews() {
        if (weatherPlaceView == null) return;
        String place = !weatherPlaceText.isEmpty() ? weatherPlaceText
                : (weatherHasData ? tr("Lokasi semasa", "Current location")
                : tr("Mengesan lokasi...", "Detecting location..."));
        weatherPlaceView.setText(tr("CUACA", "WEATHER") + "  \u2022  " + place);

        if (!weatherHasData) {
            weatherTempView.setText("--\u00B0");
            weatherConditionView.setText(weatherStatus == 1
                    ? tr("Tiada internet untuk cuaca", "No internet for weather")
                    : tr("Mengesan lokasi GPS", "Detecting GPS location"));
            weatherFeelsView.setText("");
            weatherSlotRow.setVisibility(View.GONE);
            return;
        }

        long nowSeconds = System.currentTimeMillis() / 1000L;
        weatherTempView.setText(weatherTempNow + "\u00B0C");
        weatherConditionView.setText(weatherCodeToText(weatherCodeNow));

        String feels = tr("Terasa ", "Feels like ") + weatherFeelsNow + "\u00B0C";
        double rainNow = weatherValueAt(weatherHourRain, nowSeconds);
        if (!Double.isNaN(rainNow)) {
            feels += "  \u2022  " + tr("Hujan ", "Rain ") + Math.round(rainNow) + "%";
        }
        weatherFeelsView.setText(feels);

        weatherSlot1View.setText(weatherSlotText(nowSeconds + 3600L));
        weatherSlot2View.setText(weatherSlotText(nowSeconds + 7200L));
        weatherSlotRow.setVisibility(View.VISIBLE);
    }

    /** Ambil cuaca baru bila kali pertama, bila bergerak lebih 3 km, atau data dah lebih 15 minit. */
    private void maybeRefreshWeather(Location loc) {
        if (loc == null || weatherLoading) return;
        long now = System.currentTimeMillis();

        if (weatherLocation != null && weatherFetchedAt > 0) {
            boolean moved = loc.distanceTo(weatherLocation) > 3000f;
            boolean stale = now - weatherFetchedAt > 15L * 60L * 1000L;
            if (!moved && !stale) return;
        }
        // Elak cuba berulang-ulang setiap kali GPS update kalau gagal
        if (now - weatherLastAttemptAt < 60000L) return;
        weatherLastAttemptAt = now;
        weatherLoading = true;

        final double lat = loc.getLatitude();
        final double lon = loc.getLongitude();
        final Location snapshot = new Location(loc);

        new Thread(() -> {
            try {
                String url = "https://api.open-meteo.com/v1/forecast?latitude=" + lat
                        + "&longitude=" + lon
                        + "&current=temperature_2m,apparent_temperature,weather_code"
                        + "&hourly=temperature_2m,precipitation_probability"
                        + "&timeformat=unixtime&timezone=auto&forecast_days=2";
                JSONObject root = new JSONObject(httpGet(url));
                JSONObject current = root.getJSONObject("current");
                final String zoneId = root.optString("timezone", "");

                final long temp = Math.round(current.getDouble("temperature_2m"));
                final long feels = Math.round(current.optDouble("apparent_temperature", temp));
                final int code = current.optInt("weather_code", -1);

                JSONObject hourly = root.getJSONObject("hourly");
                JSONArray timeArr = hourly.getJSONArray("time");
                JSONArray tempArr = hourly.getJSONArray("temperature_2m");
                JSONArray rainArr = hourly.getJSONArray("precipitation_probability");
                final int count = timeArr.length();
                final long[] times = new long[count];
                final double[] temps = new double[count];
                final double[] rains = new double[count];
                for (int k = 0; k < count; k++) {
                    times[k] = timeArr.getLong(k);
                    temps[k] = tempArr.optDouble(k, Double.NaN);
                    rains[k] = rainArr.optDouble(k, Double.NaN);
                }

                // Nama tempat: "Bandar - Negeri" (kalau gagal, cuaca tetap dipaparkan)
                String place = "";
                try {
                    String reverseUrl = "https://nominatim.openstreetmap.org/reverse?format=jsonv2"
                            + "&zoom=14&addressdetails=1&lat=" + lat + "&lon=" + lon;
                    JSONObject addr = new JSONObject(httpGet(reverseUrl)).optJSONObject("address");
                    if (addr != null) {
                        String[] keys = {"city", "town", "village", "suburb",
                                "municipality", "county", "state_district"};
                        String name = "";
                        for (String key : keys) {
                            String value = addr.optString(key, "");
                            if (!value.isEmpty()) { name = value; break; }
                        }
                        String state = addr.optString("state", "");
                        if (!name.isEmpty() && !state.isEmpty() && !state.equals(name)) {
                            place = name + " - " + state;
                        } else if (!name.isEmpty()) {
                            place = name;
                        } else if (!state.isEmpty()) {
                            place = state;
                        }
                    }
                } catch (Exception ignored) { }
                final String placeFinal = place;

                runOnUiThread(() -> {
                    weatherLocation = snapshot;
                    weatherFetchedAt = System.currentTimeMillis();
                    weatherPlaceText = placeFinal;
                    weatherTempNow = temp;
                    weatherFeelsNow = feels;
                    weatherCodeNow = code;
                    weatherHourTimes = times;
                    weatherHourTemps = temps;
                    weatherHourRain = rains;
                    weatherHasData = true;
                    weatherLoading = false;

                    // Guna zon waktu lokasi ini dan simpan untuk permulaan seterusnya
                    if (!zoneId.isEmpty()) {
                        TimeZone zone = TimeZone.getTimeZone(zoneId);
                        if (zone.getID().equals(zoneId)) {
                            displayTimeZone = zone;
                            preferences.edit().putString(TIMEZONE_KEY, zoneId).apply();
                        }
                    }
                    updateClock();
                    updateWeatherViews();
                    updatePrayerViews();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    weatherLoading = false;
                    if (!weatherHasData) {
                        weatherStatus = 1;
                        updateWeatherViews();
                    }
                });
            }
        }, "FizzyWeather").start();
    }

    /** Tukar kod cuaca WMO (Open-Meteo) kepada teks Melayu. */
    private String weatherCodeToText(int code) {
        boolean ms = isMalaySystemLanguage();
        if (code == 0) return ms ? "Cerah" : "Clear";
        if (code == 1) return ms ? "Kebanyakan cerah" : "Mostly clear";
        if (code == 2) return ms ? "Separa berawan" : "Partly cloudy";
        if (code == 3) return ms ? "Mendung" : "Overcast";
        if (code == 45 || code == 48) return ms ? "Berkabus" : "Foggy";
        if (code >= 51 && code <= 57) return ms ? "Gerimis" : "Drizzle";
        if (code >= 61 && code <= 67) return ms ? "Hujan" : "Rain";
        if (code >= 71 && code <= 77) return ms ? "Salji" : "Snow";
        if (code >= 80 && code <= 82) return ms ? "Hujan lebat sekejap" : "Rain showers";
        if (code == 85 || code == 86) return ms ? "Hujan salji" : "Snow showers";
        if (code >= 95 && code <= 99) return ms ? "Ribut petir" : "Thunderstorm";
        return ms ? "Tiada data" : "No data";
    }

    private View buildPrayerWidget() {
        LinearLayout box = card();
        box.setBackground(crystalPanelDrawable(22));
        box.setPadding(dp(14), dp(8), dp(14), dp(8));
        box.setGravity(Gravity.CENTER_VERTICAL);

        // Tajuk dan tarikh kalendar Islam di sebelahnya
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(text(localizedPrayerHeader(), 12, true, secondary));
        prayerHijriView = text("", 12, true, foreground);
        prayerHijriView.setMaxLines(1);
        prayerHijriView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams hijriParams = new LinearLayout.LayoutParams(0, -2, 1f);
        hijriParams.leftMargin = dp(8);
        header.addView(prayerHijriView, hijriParams);
        box.addView(header);

        // Solat seterusnya dan baki masa
        prayerNextView = text("", 14, true, foreground);
        prayerNextView.setMaxLines(1);
        prayerNextView.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(prayerNextView);

        // Lima waktu solat
        prayerCellRow = new LinearLayout(this);
        prayerCellRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 5; i++) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(dp(2), dp(3), dp(2), dp(3));
            cell.setBackground(crystalControlDrawable(10));

            TextView name = text(prayerDisplayName(i), 10, false, secondary);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(1);
            TextView time = text("--:--", 13, true, foreground);
            time.setGravity(Gravity.CENTER);
            time.setMaxLines(1);
            cell.addView(name);
            cell.addView(time);

            prayerCellBoxes[i] = cell;
            prayerNameViews[i] = name;
            prayerTimeViews[i] = time;

            LinearLayout.LayoutParams cellParams = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) cellParams.leftMargin = dp(4);
            prayerCellRow.addView(cell, cellParams);
        }
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.topMargin = dp(4);
        box.addView(prayerCellRow, rowParams);

        updatePrayerViews();
        return box;
    }

    /** "05:51:00" atau "5:51" menjadi "05:51". Lempar error kalau format tak sah. */
    private String prayerClock(String raw) {
        String[] parts = raw.trim().split(":");
        int hour = Integer.parseInt(parts[0]);
        int minute = Integer.parseInt(parts[1]);
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            throw new IllegalArgumentException("masa tidak sah");
        }
        return String.format(Locale.US, "%02d:%02d", hour, minute);
    }

    private int prayerMinutes(String clock) {
        String[] parts = clock.split(":");
        return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
    }

    private String formatCountdown(int minutes) {
        boolean ms = isMalaySystemLanguage();
        if (minutes < 60) return minutes + " min";
        int hours = minutes / 60;
        int rest = minutes % 60;
        String hourUnit = ms ? " j" : " hr";
        return rest == 0 ? hours + hourUnit
                : hours + hourUnit + " " + rest + " min";
    }

    /** Tukar tarikh Hijrah JAKIM (contoh 1448-05-20) kepada "20 Jamadilawal 1448H". Sentiasa Melayu. */
    private String formatHijri(String raw) {
        try {
            String[] parts = raw.trim().split("-");
            int year = Integer.parseInt(parts[0]);
            int month = Integer.parseInt(parts[1]);
            int day = Integer.parseInt(parts[2]);
            String[] months = {"Muharram", "Safar", "Rabiulawal", "Rabiulakhir",
                    "Jamadilawal", "Jamadilakhir", "Rejab", "Syaaban",
                    "Ramadan", "Syawal", "Zulkaedah", "Zulhijjah"};
            if (month < 1 || month > 12) return raw;
            return day + " " + months[month - 1] + " " + year + "H";
        } catch (Exception e) {
            return raw;
        }
    }

    private void updatePrayerViews() {
        if (prayerHijriView == null) return;

        if (!prayerHasData) {
            prayerHijriView.setText("");
            String message;
            if (prayerStatus == 1) message = tr("Tiada internet untuk waktu solat", "No internet for prayer times");
            else if (prayerStatus == 2) message = tr("Waktu solat JAKIM untuk Malaysia sahaja", "JAKIM prayer times are for Malaysia only");
            else if (prayerStatus == 3) message = tr("Data waktu solat tidak sah", "Invalid prayer time data");
            else message = tr("Mengesan lokasi...", "Detecting location...");
            prayerNextView.setText(message);
            prayerCellRow.setVisibility(View.GONE);
            return;
        }

        prayerHijriView.setText(prayerHijri.isEmpty() ? "" : "\u2022  " + formatHijri(prayerHijri));

        // Masa sekarang (minit sejak tengah malam) mengikut zon waktu lokasi
        Calendar calendar = Calendar.getInstance(displayTimeZone);
        int nowMinutes = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE);

        int[] minutes = new int[5];
        int next = -1;
        try {
            for (int i = 0; i < 5; i++) {
                minutes[i] = prayerMinutes(prayerTimes[i]);
                if (next < 0 && minutes[i] > nowMinutes) next = i;
            }
        } catch (Exception e) {
            prayerHasData = false;
            prayerStatus = 3;
            updatePrayerViews();
            return;
        }

        String nextText;
        int highlight;
        if (next >= 0) {
            highlight = next;
            nextText = (isMalaySystemLanguage() ? "Seterusnya  " : "Next  ")
                    + prayerDisplayName(next) + "  \u2022  "
                    + formatCountdown(minutes[next] - nowMinutes);
        } else {
            // Selepas Isyak: seterusnya Subuh esok (anggaran guna masa Subuh hari ini)
            highlight = 0;
            nextText = (isMalaySystemLanguage() ? "Seterusnya  " : "Next  ")
                    + (isMalaySystemLanguage() ? "Subuh esok" : "Fajr tomorrow")
                    + "  \u2022  " + formatCountdown(24 * 60 - nowMinutes + minutes[0]);
        }
        prayerNextView.setText(nextText);

        for (int i = 0; i < 5; i++) {
            boolean isNext = i == highlight;
            prayerTimeViews[i].setText(prayerTimes[i]);
            prayerNameViews[i].setTextColor(isNext ? foreground : secondary);
            prayerCellBoxes[i].setBackground(isNext
                    ? drawable(Color.argb(90, Color.red(accent), Color.green(accent),
                    Color.blue(accent)), accent, 10)
                    : crystalControlDrawable(10));
        }
        prayerCellRow.setVisibility(View.VISIBLE);
    }

    /** Muat waktu solat terakhir yang disimpan supaya terus keluar walaupun belum ada internet. */
    private void loadSavedPrayer() {
        String zone = preferences.getString("prayer_zone", "");
        String dateKey = preferences.getString("prayer_date", "");
        if (zone.isEmpty() || dateKey.isEmpty()) return;

        String[] loaded = new String[5];
        for (int i = 0; i < 5; i++) {
            loaded[i] = preferences.getString("prayer_t" + i, "");
            if (loaded[i].isEmpty()) return;
        }
        String savedHijri = preferences.getString("prayer_hijri", "");
        // Data lama yang sudah diformat dibuang supaya diambil semula dalam format mentah
        if (!savedHijri.matches("\\d{3,4}-\\d{1,2}-\\d{1,2}")) return;
        prayerZone = zone;
        prayerDateKey = dateKey;
        prayerHijri = preferences.getString("prayer_hijri", "");
        prayerTimes = loaded;
        prayerHasData = true;

        try {
            double lat = Double.parseDouble(preferences.getString("prayer_lat", ""));
            double lon = Double.parseDouble(preferences.getString("prayer_lon", ""));
            Location saved = new Location("saved");
            saved.setLatitude(lat);
            saved.setLongitude(lon);
            prayerLocation = saved;
        } catch (Exception ignored) { }
    }

    /**
     * Ambil waktu solat dari JAKIM sekali sehari, atau bila kereta berpindah lebih 10 km.
     * Zon JAKIM dicari ikut GPS, kemudian waktu dan tarikh Hijrah diambil terus dari e-Solat.
     */
    private void maybeRefreshPrayer(Location loc) {
        if (loc == null || prayerLoading) return;
        long nowMs = System.currentTimeMillis();
        final String todayKey = formatInDisplayZone("yyyy-MM-dd", Locale.US, new Date(nowMs));

        boolean moved = prayerLocation != null && loc.distanceTo(prayerLocation) > 10000f;
        boolean haveToday = prayerHasData && todayKey.equals(prayerDateKey);
        if (haveToday && !moved) return;
        // Elak cuba berulang-ulang kalau gagal
        if (nowMs - prayerLastAttemptAt < 60000L) return;
        prayerLastAttemptAt = nowMs;
        prayerLoading = true;

        final double lat = loc.getLatitude();
        final double lon = loc.getLongitude();
        final Location snapshot = new Location(loc);
        final boolean lookupZone = prayerZone.isEmpty() || prayerLocation == null || moved;
        final String knownZone = prayerZone;

        new Thread(() -> {
            boolean outsideMalaysia = false;
            try {
                String zone = knownZone;
                if (lookupZone) {
                    String found = "";
                    try {
                        String gpsUrl = "https://api.waktusolat.app/v2/solat/"
                                + String.format(Locale.US, "%.4f", lat) + "/"
                                + String.format(Locale.US, "%.4f", lon);
                        found = new JSONObject(httpGet(gpsUrl)).optString("zone", "");
                    } catch (Exception e) {
                        String message = e.getMessage();
                        // Ralat 4xx bermaksud koordinat tidak berada dalam zon JAKIM
                        outsideMalaysia = message != null && message.startsWith("HTTP 4");
                    }
                    if (!found.isEmpty()) {
                        zone = found;
                    } else if (zone.isEmpty()) {
                        throw new IllegalStateException("zon tidak dijumpai");
                    }
                }

                String url = "https://www.e-solat.gov.my/index.php?r=esolatApi/TakwimSolat"
                        + "&period=today&zone=" + URLEncoder.encode(zone, "UTF-8");
                JSONObject root = new JSONObject(httpGet(url));
                JSONObject day = root.getJSONArray("prayerTime").getJSONObject(0);

                final String[] times = {
                        prayerClock(day.getString("fajr")),
                        prayerClock(day.getString("dhuhr")),
                        prayerClock(day.getString("asr")),
                        prayerClock(day.getString("maghrib")),
                        prayerClock(day.getString("isha"))
                };
                final String hijri = day.optString("hijri", "");
                final String zoneFinal = zone;

                runOnUiThread(() -> {
                    prayerZone = zoneFinal;
                    prayerLocation = snapshot;
                    prayerDateKey = todayKey;
                    prayerHijri = hijri;
                    prayerTimes = times;
                    prayerHasData = true;
                    prayerLoading = false;

                    SharedPreferences.Editor editor = preferences.edit()
                            .putString("prayer_zone", zoneFinal)
                            .putString("prayer_date", todayKey)
                            .putString("prayer_hijri", hijri)
                            .putString("prayer_lat", String.valueOf(snapshot.getLatitude()))
                            .putString("prayer_lon", String.valueOf(snapshot.getLongitude()));
                    for (int k = 0; k < 5; k++) editor.putString("prayer_t" + k, times[k]);
                    editor.apply();

                    updatePrayerViews();
                });
            } catch (Exception e) {
                final boolean outside = outsideMalaysia;
                runOnUiThread(() -> {
                    prayerLoading = false;
                    if (!prayerHasData) {
                        prayerStatus = outside ? 2 : 1;
                        updatePrayerViews();
                    }
                });
            }
        }, "FizzyPrayer").start();
    }

    private void showAppDrawer() {
        applyTheme();
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        main.setPadding(dp(14), dp(8), dp(14), dp(6));
        main.setBackground(crystalPanelDrawable(24));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(tr("Aplikasi", "Applications"), 23, true, foreground);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(42), 1f));

        TextView close = text("✕", 23, true, foreground);
        close.setGravity(Gravity.CENTER);
        close.setBackground(crystalControlDrawable(15));
        header.addView(close, new LinearLayout.LayoutParams(dp(46), dp(42)));
        main.addView(header);
        close.setOnClickListener(v -> dialog.dismiss());

        EditText search = new EditText(this);
        applyFont(search, false);
        search.setSingleLine(true);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14 * uiScale());
        search.setTextColor(foreground);
        search.setHintTextColor(secondary);
        search.setHint(tr("Cari aplikasi...", "Search applications..."));
        search.setPadding(dp(14), 0, dp(14), 0);
        search.setBackground(crystalControlDrawable(15));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, dp(42));
        searchParams.topMargin = dp(5);
        main.addView(search, searchParams);

        HorizontalScrollView horizontalScroll = new HorizontalScrollView(this);
        horizontalScroll.setHorizontalScrollBarEnabled(false);
        horizontalScroll.setVerticalScrollBarEnabled(false);
        horizontalScroll.setFillViewport(true);
        horizontalScroll.setSmoothScrollingEnabled(true);
        horizontalScroll.setClipToPadding(false);
        horizontalScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        LinearLayout pagesContainer = new LinearLayout(this);
        pagesContainer.setOrientation(LinearLayout.HORIZONTAL);
        horizontalScroll.addView(pagesContainer,
                new HorizontalScrollView.LayoutParams(-1, -1));

        LinearLayout.LayoutParams scrollParams =
                new LinearLayout.LayoutParams(-1, 0, 1f);
        scrollParams.topMargin = dp(5);
        main.addView(horizontalScroll, scrollParams);

        TextView pageHint = text(tr("Leret kiri atau kanan untuk lihat app", "Swipe left or right to browse apps"), 11, false, secondary);
        pageHint.setGravity(Gravity.CENTER);
        main.addView(pageHint, new LinearLayout.LayoutParams(-1, dp(20)));

        PackageManager pm = getPackageManager();
        List<ResolveInfo> apps = getInstalledLauncherApps();

        Runnable updatePages = () -> {
            pagesContainer.removeAllViews();
            String query = search.getText().toString()
                    .toLowerCase(Locale.ROOT).trim();

            ArrayList<ResolveInfo> filtered = new ArrayList<>();
            for (ResolveInfo app : apps) {
                String appName = app.loadLabel(pm).toString();
                if (appName.toLowerCase(Locale.ROOT).contains(query)) {
                    filtered.add(app);
                }
            }

            int pageWidth = horizontalScroll.getWidth();
            if (pageWidth <= 0) {
                pageWidth = getResources().getDisplayMetrics().widthPixels - dp(28);
            }

            if (filtered.isEmpty()) {
                LinearLayout emptyPage = new LinearLayout(this);
                emptyPage.setGravity(Gravity.CENTER);
                emptyPage.addView(text(tr("Tiada aplikasi dijumpai", "No applications found"), 15, false, secondary));
                pagesContainer.addView(emptyPage,
                        new LinearLayout.LayoutParams(pageWidth, -1));
                pageHint.setText("");
                horizontalScroll.scrollTo(0, 0);
                return;
            }

            int screenHeightDp = (int) (getResources().getDisplayMetrics().heightPixels
                    / getResources().getDisplayMetrics().density);
            final int rows = screenHeightDp >= 480 ? 4 : 3;
            final int columns = 5;
            final int appsPerPage = rows * columns;
            int pageCount = (filtered.size() + appsPerPage - 1) / appsPerPage;

            for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
                LinearLayout page = new LinearLayout(this);
                page.setOrientation(LinearLayout.VERTICAL);
                page.setPadding(dp(2), dp(3), dp(2), dp(3));

                GridLayout grid = new GridLayout(this);
                grid.setColumnCount(columns);
                grid.setRowCount(rows);
                grid.setUseDefaultMargins(false);
                page.addView(grid, new LinearLayout.LayoutParams(-1, -1));

                int first = pageIndex * appsPerPage;
                int last = Math.min(first + appsPerPage, filtered.size());

                for (int i = first; i < last; i++) {
                    ResolveInfo app = filtered.get(i);
                    String appName = app.loadLabel(pm).toString();

                    LinearLayout item = new LinearLayout(this);
                    item.setOrientation(LinearLayout.VERTICAL);
                    item.setGravity(Gravity.CENTER);
                    item.setPadding(dp(3), dp(3), dp(3), dp(3));
                    item.setBackground(crystalControlDrawable(15));

                    ImageView icon = new ImageView(this);
                    icon.setImageDrawable(app.loadIcon(pm));
                    icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    int iconSize = rows == 4 ? 36 : 40;
                    item.addView(icon, new LinearLayout.LayoutParams(
                            dp(iconSize), dp(iconSize)));

                    TextView name = text(appName, 11, false, foreground);
                    name.setGravity(Gravity.CENTER);
                    name.setMaxLines(2);
                    name.setEllipsize(TextUtils.TruncateAt.END);
                    LinearLayout.LayoutParams nameParams =
                            new LinearLayout.LayoutParams(-1, dp(30));
                    nameParams.topMargin = dp(2);
                    item.addView(name, nameParams);

                    GridLayout.LayoutParams itemParams = new GridLayout.LayoutParams();
                    itemParams.width = 0;
                    itemParams.height = 0;
                    itemParams.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
                    itemParams.rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
                    itemParams.setMargins(dp(3), dp(3), dp(3), dp(3));
                    grid.addView(item, itemParams);

                    item.setOnClickListener(v -> {
                        Intent launch = new Intent();
                        launch.setClassName(app.activityInfo.packageName,
                                app.activityInfo.name);
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        try {
                            startActivity(launch);
                            dialog.dismiss();
                        } catch (Exception e) {
                            Toast.makeText(this, tr("Tidak dapat membuka aplikasi", "Unable to open application"),
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                }

                pagesContainer.addView(page,
                        new LinearLayout.LayoutParams(pageWidth, -1));
            }

            pageHint.setText(pageCount > 1
                    ? tr("Leret kiri atau kanan  •  ", "Swipe left or right  •  ") + pageCount + tr(" halaman", " pages")
                    : tr("Semua aplikasi", "All applications"));
            horizontalScroll.scrollTo(0, 0);
        };

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                horizontalScroll.post(updatePages);
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });

        dialog.setContentView(main);
        dialog.setCancelable(true);
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
            window.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }

        horizontalScroll.post(updatePages);
    }

    private void showSettings() {
        Dialog dialog = new Dialog(this);
        LinearLayout panelView = new LinearLayout(this);
        panelView.setOrientation(LinearLayout.VERTICAL);
        panelView.setPadding(dp(18), dp(16), dp(18), dp(14));

        // Permukaan crystal yang sama dengan dialog Customize sidebar dan Appearance
        panelView.setBackground(crystalPanelDrawable(24));
        panelView.setElevation(dp(18));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = text(tr("Tetapan", "Settings"), 20, true, foreground);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView close = text("✕", 20, true, foreground);
        close.setGravity(Gravity.CENTER);
        close.setBackground(crystalControlDrawable(14));
        titleRow.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
        panelView.addView(titleRow);

        TextView subtitle = text(tr("Peribadikan pengalaman FIZZY OS anda", "Personalize your FIZZY OS experience"),
                12, false, secondary);
        LinearLayout.LayoutParams subtitleParams =
                new LinearLayout.LayoutParams(-1, -2);
        subtitleParams.topMargin = dp(3);
        subtitleParams.bottomMargin = dp(14);
        panelView.addView(subtitle, subtitleParams);

        // Baris dalam ScrollView supaya muat pada skrin kereta yang rendah
        ScrollView settingsScroll = new ScrollView(this);
        settingsScroll.setVerticalScrollBarEnabled(false);
        LinearLayout rowsList = new LinearLayout(this);
        rowsList.setOrientation(LinearLayout.VERTICAL);
        settingsScroll.addView(rowsList, new ScrollView.LayoutParams(-1, -2));
        panelView.addView(settingsScroll, new LinearLayout.LayoutParams(-1, -2));

        addSettingsRow(rowsList, tr("Penampilan", "Appearance"),
                tr("Pilih Light Sky atau Dark Maroon", "Choose Light Sky or Dark Maroon"), "›",
                () -> { dialog.dismiss(); showAppearanceSettings(); });

        addSettingsRow(rowsList, tr("Ubah suai bar sisi", "Customize sidebar"),
                tr("Pilih app yang dipaparkan pada skrin utama", "Choose the apps shown on your home screen"), "›",
                () -> { dialog.dismiss(); showSidebarCustomization(); });

        addSettingsRow(rowsList, tr("Tetapan sistem", "System Settings"),
                tr("Buka tetapan Android unit kepala anda", "Open your Android head unit settings"), "↗",
                () -> { dialog.dismiss(); openAndroidSystemSettings(); });

        String accessStatus = hasNotificationAccess() ? tr("Dibenarkan", "Allowed") : tr("Tidak dibenarkan", "Not allowed");
        addSettingsRow(rowsList, tr("Maklumat navigasi", "Navigation info"),
                tr("Akses notifikasi: ", "Notification access: ") + accessStatus, "›",
                () -> { dialog.dismiss(); openNotificationAccessSettings(); });

        // Pilih semula app navigasi: popup yang sama dengan bila peta ditekan
        String defaultNavPackage = preferences.getString(DEFAULT_NAV_PACKAGE_KEY, "");
        addSettingsRow(rowsList,
                tr("Pilih navigasi peta anda", "Choose your map navigation"),
                defaultNavPackage.isEmpty()
                        ? tr("Lalai: tanya setiap kali", "Default: ask every time")
                        : tr("Lalai: ", "Default: ") + appLabelFor(defaultNavPackage),
                "\u203A",
                () -> { dialog.dismiss(); showNavigationSettingsChooser(); });

        // Skrin utama lalai: tetapkan FIZZY OS supaya butang Home kekal di sini
        final boolean isHomeNow = isDefaultHome();
        addSettingsRow(rowsList,
                tr("Skrin utama lalai", "Default home app"),
                isHomeNow
                        ? tr("FIZZY OS ialah skrin utama lalai. Tekan untuk tukar.",
                        "FIZZY OS is the default home. Tap to change.")
                        : tr("Tekan untuk jadikan FIZZY OS skrin utama lalai",
                        "Tap to make FIZZY OS the default home"),
                "\u203A",
                () -> {
                    dialog.dismiss();
                    if (isHomeNow) openHomeSettings(); else requestHomeRole();
                });

        addSettingsRow(rowsList,
                tr("Tentang FIZZY OS", "About FIZZY OS"),
                tr("Lesen dan kredit sumber data", "License and data credits"),
                "\u203A",
                () -> { dialog.dismiss(); showAboutDialog(); });

        dialog.setContentView(panelView);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.width = Math.min(getResources().getDisplayMetrics().widthPixels - dp(48), dp(520));
            attributes.height = WindowManager.LayoutParams.WRAP_CONTENT;
            attributes.gravity = Gravity.CENTER;
            attributes.dimAmount = 0.28f;
            window.setAttributes(attributes);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.setBackgroundBlurRadius(dp(24));
            }
        }
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    Math.min(getResources().getDisplayMetrics().widthPixels - dp(48), dp(520)),
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    /** Latar baris dalam dialog Settings: crystal yang sama dengan baris Customize sidebar. */
    private Drawable glassRowBackground() {
        return crystalControlDrawable(15);
    }

    private void addSettingsRow(LinearLayout parent, String heading,
                                String description, String trailing,
                                Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(13), dp(10), dp(12), dp(10));
        row.setBackground(glassRowBackground());

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setGravity(Gravity.CENTER_VERTICAL);

        TextView name = text(heading, 14, true, foreground);
        TextView detail = text(description, 11, false, secondary);
        detail.setMaxLines(2);
        detail.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(name);
        LinearLayout.LayoutParams detailParams =
                new LinearLayout.LayoutParams(-1, -2);
        detailParams.topMargin = dp(2);
        labels.addView(detail, detailParams);

        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView arrow = text(trailing, 23, false, secondary);
        arrow.setGravity(Gravity.CENTER);
        row.addView(arrow, new LinearLayout.LayoutParams(dp(28), dp(36)));

        LinearLayout.LayoutParams rowParams =
                new LinearLayout.LayoutParams(-1, -2);
        rowParams.bottomMargin = dp(8);
        parent.addView(row, rowParams);
        row.setOnClickListener(v -> action.run());
    }

    /** Maklumat lesen dan kredit sumber data (diperlukan oleh lesen data yang digunakan). */
    private void showAboutDialog() {
        String message = tr(
                "FIZZY OS ialah launcher bergaya CarPlay yang bersumber terbuka (Lesen MIT).\n\n"
                        + "Peta: \u00A9 penyumbang OpenStreetMap, dipaparkan dengan Leaflet\n"
                        + "Cuaca: Open-Meteo.com (CC BY 4.0)\n"
                        + "Waktu solat: JAKIM e-Solat\n"
                        + "Font: Inter (SIL OFL 1.1)",
                "FIZZY OS is an open-source CarPlay-style launcher (MIT License).\n\n"
                        + "Maps: \u00A9 OpenStreetMap contributors, shown with Leaflet\n"
                        + "Weather: Open-Meteo.com (CC BY 4.0)\n"
                        + "Prayer times: JAKIM e-Solat\n"
                        + "Font: Inter (SIL OFL 1.1)");
        showCrystalPrompt("FIZZY OS", message, tr("Tutup", "Close"), () -> { }, null);
    }

    /** Buka tetapan "Default home app" sistem (untuk tukar balik atau pilih app lain). */
    private void openHomeSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            openAndroidSystemSettings();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_HOME_ROLE) {
            boolean nowDefault = resultCode == RESULT_OK || isDefaultHome();
            Toast.makeText(this, nowDefault
                            ? tr("FIZZY OS kini skrin utama lalai.", "FIZZY OS is now the default home.")
                            : tr("Skrin utama lalai tidak diubah.", "Default home app was not changed."),
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void openAndroidSystemSettings() {
        try {
            Intent settingsIntent = new Intent(android.provider.Settings.ACTION_SETTINGS);
            settingsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(settingsIntent);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(Intent.ACTION_MAIN);
                fallback.addCategory(Intent.CATEGORY_DEFAULT);
                fallback.setClassName("com.android.settings",
                        "com.android.settings.Settings");
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(fallback);
            } catch (Exception ignored) {
                Toast.makeText(this, tr("Tidak dapat membuka tetapan sistem Android.", "Unable to open Android system settings."),
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private void showAppearanceSettings() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(14));
        panel.setBackground(crystalPanelDrawable(24));
        panel.setElevation(dp(18));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.addView(text(tr("Penampilan", "Appearance"), 20, true, foreground));
        TextView subtitle = text(tr("Pilih tema FIZZY OS pilihan anda.", "Choose your preferred FIZZY OS theme."),
                11, false, secondary);
        LinearLayout.LayoutParams subtitleParams =
                new LinearLayout.LayoutParams(-1, -2);
        subtitleParams.topMargin = dp(3);
        heading.addView(subtitle, subtitleParams);
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView close = text("✕", 20, true, foreground);
        close.setGravity(Gravity.CENTER);
        close.setBackground(crystalControlDrawable(14));
        header.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
        panel.addView(header);
        close.setOnClickListener(v -> dialog.dismiss());

        LinearLayout lightRow = createAppearanceOption(
                "Light Sky", tr("Permukaan kaca yang cerah dan lapang", "Bright, airy glass surfaces"), lightTheme);
        LinearLayout darkRow = createAppearanceOption(
                "Dark Maroon", tr("Permukaan kaca yang dalam dan hangat", "Deep, warm glass surfaces"), !lightTheme);

        LinearLayout.LayoutParams optionParams =
                new LinearLayout.LayoutParams(-1, dp(62));
        optionParams.topMargin = dp(14);
        panel.addView(lightRow, optionParams);

        LinearLayout.LayoutParams darkParams =
                new LinearLayout.LayoutParams(-1, dp(62));
        darkParams.topMargin = dp(8);
        panel.addView(darkRow, darkParams);

        TextView cancel = text(tr("Batal", "Cancel"), 12, true, foreground);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(18), 0, dp(18), 0);
        cancel.setBackground(crystalControlDrawable(14));
        LinearLayout.LayoutParams cancelParams =
                new LinearLayout.LayoutParams(-2, dp(40));
        cancelParams.gravity = Gravity.END;
        cancelParams.topMargin = dp(13);
        panel.addView(cancel, cancelParams);

        lightRow.setOnClickListener(v -> {
            if (!lightTheme) {
                lightTheme = true;
                preferences.edit().putBoolean(THEME_KEY, true).apply();
                dialog.dismiss();
                buildHome();
            } else {
                dialog.dismiss();
            }
        });
        darkRow.setOnClickListener(v -> {
            if (lightTheme) {
                lightTheme = false;
                preferences.edit().putBoolean(THEME_KEY, false).apply();
                dialog.dismiss();
                buildHome();
            } else {
                dialog.dismiss();
            }
        });
        cancel.setOnClickListener(v -> dialog.dismiss());

        dialog.setContentView(panel);
        dialog.setCancelable(true);
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.width = Math.min(
                    getResources().getDisplayMetrics().widthPixels - dp(40), dp(520));
            attributes.height = WindowManager.LayoutParams.WRAP_CONTENT;
            attributes.gravity = Gravity.CENTER;
            attributes.dimAmount = 0.30f;
            window.setAttributes(attributes);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.setBackgroundBlurRadius(dp(22));
            }
        }
    }

    private LinearLayout createAppearanceOption(
            String name, String description, boolean selected) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(13), dp(8), dp(13), dp(8));
        row.setBackground(crystalControlDrawable(16));

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setGravity(Gravity.CENTER_VERTICAL);
        labels.addView(text(name, 14, true, foreground));
        TextView detail = text(description, 11, false, secondary);
        LinearLayout.LayoutParams detailParams =
                new LinearLayout.LayoutParams(-1, -2);
        detailParams.topMargin = dp(2);
        labels.addView(detail, detailParams);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView state = text(selected ? "✓" : "○", 20, true,
                selected ? accent : secondary);
        state.setGravity(Gravity.CENTER);
        row.addView(state, new LinearLayout.LayoutParams(dp(30), dp(34)));
        return row;
    }

    private void showSidebarCustomization() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(14));
        panel.setBackground(crystalPanelDrawable(24));
        panel.setElevation(dp(18));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);

        TextView title = text(tr("Ubah suai bar sisi", "Customize sidebar"), 20, true, foreground);
        TextView subtitle = text(
                tr("Pilih app yang dipaparkan pada skrin utama anda.", "Choose the apps shown on your home screen."),
                11, false, secondary);
        heading.addView(title);
        LinearLayout.LayoutParams subtitleParams =
                new LinearLayout.LayoutParams(-1, -2);
        subtitleParams.topMargin = dp(3);
        heading.addView(subtitle, subtitleParams);

        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView close = text("✕", 20, true, foreground);
        close.setGravity(Gravity.CENTER);
        close.setBackground(crystalControlDrawable(14));
        header.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
        panel.addView(header);
        close.setOnClickListener(v -> dialog.dismiss());

        LinearLayout slotList = new LinearLayout(this);
        slotList.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listParams =
                new LinearLayout.LayoutParams(-1, -2);
        listParams.topMargin = dp(14);
        panel.addView(slotList, listParams);

        for (int i = 0; i < SLOT_COUNT; i++) {
            final int slot = i;
            String label = preferences.getString(labelKey(i), DEFAULT_NAMES[i]);

            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(13), dp(9), dp(12), dp(9));
            row.setBackground(crystalControlDrawable(15));

            LinearLayout.LayoutParams rowParams =
                    new LinearLayout.LayoutParams(-1, dp(48));
            rowParams.bottomMargin = dp(7);
            slotList.addView(row, rowParams);

            TextView slotNumber = text(String.format(Locale.ROOT, "%02d", i + 1),
                    12, true, accent);
            slotNumber.setGravity(Gravity.CENTER);
            row.addView(slotNumber, new LinearLayout.LayoutParams(dp(30), -1));

            LinearLayout labels = new LinearLayout(this);
            labels.setOrientation(LinearLayout.VERTICAL);
            labels.setGravity(Gravity.CENTER_VERTICAL);

            TextView slotTitle = text(tr("Pintasan ", "Shortcut ") + (i + 1), 13, true, foreground);
            TextView slotApp = text(label, 11, false, secondary);
            slotApp.setMaxLines(1);
            slotApp.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(slotTitle);
            labels.addView(slotApp);

            LinearLayout.LayoutParams labelsParams =
                    new LinearLayout.LayoutParams(0, -2, 1f);
            labelsParams.leftMargin = dp(8);
            row.addView(labels, labelsParams);

            TextView arrow = text("›", 24, false, secondary);
            arrow.setGravity(Gravity.CENTER);
            row.addView(arrow, new LinearLayout.LayoutParams(dp(24), dp(34)));

            row.setOnClickListener(v -> {
                dialog.dismiss();
                showSidebarSlotPicker(slot);
            });
        }

        LinearLayout footer = new LinearLayout(this);
        footer.setGravity(Gravity.CENTER_VERTICAL);

        TextView resetAll = text(tr("↺  Lalaikan semua pintasan", "↺  Default all shortcuts"), 12, true, foreground);
        resetAll.setGravity(Gravity.CENTER);
        resetAll.setPadding(dp(12), 0, dp(12), 0);
        resetAll.setBackground(crystalControlDrawable(14));
        footer.addView(resetAll, new LinearLayout.LayoutParams(-2, dp(40)));

        View spacer = new View(this);
        footer.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView done = text(tr("Selesai", "Done"), 12, true, foreground);
        done.setGravity(Gravity.CENTER);
        done.setPadding(dp(18), 0, dp(18), 0);
        done.setBackground(crystalControlDrawable(14));
        footer.addView(done, new LinearLayout.LayoutParams(-2, dp(40)));

        LinearLayout.LayoutParams footerParams =
                new LinearLayout.LayoutParams(-1, -2);
        footerParams.topMargin = dp(5);
        panel.addView(footer, footerParams);

        resetAll.setOnClickListener(v -> {
            SharedPreferences.Editor editor = preferences.edit();
            for (int i = 0; i < SLOT_COUNT; i++) {
                editor.remove(packageKey(i));
                editor.remove(classKey(i));
                editor.remove(labelKey(i));
            }
            editor.apply();

            dialog.dismiss();
            buildHome();
            Toast.makeText(this, tr("Semua pintasan dipulihkan ke lalai", "All shortcuts restored to default"),
                    Toast.LENGTH_SHORT).show();
        });
        done.setOnClickListener(v -> dialog.dismiss());

        dialog.setContentView(panel);
        dialog.setCancelable(true);
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.width = Math.min(
                    getResources().getDisplayMetrics().widthPixels - dp(40), dp(520));
            attributes.height = WindowManager.LayoutParams.WRAP_CONTENT;
            attributes.gravity = Gravity.CENTER;
            attributes.dimAmount = 0.30f;
            window.setAttributes(attributes);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.setBackgroundBlurRadius(dp(22));
            }
        }
    }

    /**
     * Latar belakang: gradient lembut, gelembung besar dan ombak.
     * Light = biru lembut dan putih, Dark = maroon. Dilukis sekali sahaja (tiada animasi)
     * supaya ringan untuk head unit.
     */
    private static class FluidBackgroundView extends View {
        private final boolean light;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Shader baseShader;
        private final ArrayList<Shader> bubbleShaders = new ArrayList<>();
        private final ArrayList<float[]> bubbleGeometry = new ArrayList<>();
        private final ArrayList<Path> wavePaths = new ArrayList<>();
        private final ArrayList<Integer> waveColors = new ArrayList<>();

        FluidBackgroundView(Context context, boolean light) {
            super(context);
            this.light = light;
            setWillNotDraw(false);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            bubbleShaders.clear();
            bubbleGeometry.clear();
            wavePaths.clear();
            waveColors.clear();
            if (w <= 0 || h <= 0) return;

            int baseTop = light ? Color.rgb(246, 251, 255) : Color.rgb(44, 18, 28);
            int baseBottom = light ? Color.rgb(205, 227, 246) : Color.rgb(82, 30, 48);
            baseShader = new LinearGradient(0, 0, w * 0.6f, h, baseTop, baseBottom,
                    Shader.TileMode.CLAMP);

            // x, y, jejari (nisbah tinggi), R, G, B, alpha
            float[][] bubbles = light ? new float[][]{
                    {0.10f, 0.20f, 0.55f, 150, 200, 242, 170},
                    {0.58f, 0.02f, 0.45f, 255, 255, 255, 235},
                    {0.95f, 0.35f, 0.60f, 160, 206, 246, 160},
                    {0.30f, 1.00f, 0.60f, 255, 255, 255, 220},
                    {0.82f, 0.95f, 0.50f, 130, 185, 236, 150}
            } : new float[][]{
                    {0.10f, 0.20f, 0.55f, 196, 96, 126, 120},
                    {0.58f, 0.02f, 0.45f, 236, 150, 172, 70},
                    {0.95f, 0.35f, 0.60f, 150, 56, 88, 140},
                    {0.30f, 1.00f, 0.60f, 118, 40, 66, 160},
                    {0.82f, 0.95f, 0.50f, 214, 120, 146, 85}
            };
            for (float[] b : bubbles) {
                float cx = b[0] * w;
                float cy = b[1] * h;
                float radius = b[2] * h;
                int center = Color.argb((int) b[6], (int) b[3], (int) b[4], (int) b[5]);
                int edge = Color.argb(0, (int) b[3], (int) b[4], (int) b[5]);
                bubbleShaders.add(new RadialGradient(cx, cy, radius, center, edge,
                        Shader.TileMode.CLAMP));
                bubbleGeometry.add(new float[]{cx, cy, radius});
            }

            // Tiga lapisan ombak dari tengah ke bawah
            int[] colors = light
                    ? new int[]{Color.argb(120, 255, 255, 255), Color.argb(105, 150, 200, 242),
                    Color.argb(150, 255, 255, 255)}
                    : new int[]{Color.argb(55, 214, 120, 146), Color.argb(110, 120, 40, 66),
                    Color.argb(140, 70, 24, 38)};
            for (int k = 0; k < 3; k++) {
                float baseY = h * (0.60f + 0.14f * k);
                float amplitude = h * (0.055f - 0.008f * k);
                float length = w * (0.85f - 0.12f * k);
                float phase = k * 1.7f;
                Path path = new Path();
                path.moveTo(0, h);
                float step = Math.max(8f, w / 80f);
                for (float x = 0; x <= w + step; x += step) {
                    float y = baseY + amplitude
                            * (float) Math.sin(2.0 * Math.PI * x / length + phase);
                    path.lineTo(x, y);
                }
                path.lineTo(w, h);
                path.close();
                wavePaths.add(path);
                waveColors.add(colors[k]);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (baseShader == null) return;
            paint.setShader(baseShader);
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
            for (int i = 0; i < bubbleShaders.size(); i++) {
                float[] g = bubbleGeometry.get(i);
                paint.setShader(bubbleShaders.get(i));
                canvas.drawCircle(g[0], g[1], g[2], paint);
            }
            paint.setShader(null);
            for (int i = 0; i < wavePaths.size(); i++) {
                paint.setColor(waveColors.get(i));
                canvas.drawPath(wavePaths.get(i), paint);
            }
        }
    }

    // Crystal Glass: permukaan lutsinar supaya ombak dan gelembung kelihatan dari belakang.
    // Kad papan pemuka sengaja tidak guna blur langsung supaya head unit kekal laju.
    /**
     * Warna tepi crystal. Light Sky: biru langit yang digelapkan sedikit supaya ada contrast tanpa
     * memenatkan mata. Dark Maroon: putih lutsinar kira-kira 30%.
     */
    private int crystalEdgeColor() {
        return lightTheme ? Color.argb(120, 66, 132, 190) : Color.argb(77, 255, 255, 255);
    }

    /**
     * Permukaan crystal: gradient lutsinar dengan garisan tepi halus dan cahaya lembut (glow)
     * di sekelilingnya. Glow ialah cincin lebih lebar dengan opacity separuh daripada garisan tepi.
     */
    private Drawable crystalSurface(int top, int bottom, int radius) {
        int edge = crystalEdgeColor();
        int glow = Color.argb(Color.alpha(edge) / 2, Color.red(edge), Color.green(edge),
                Color.blue(edge));

        GradientDrawable glowRing = new GradientDrawable();
        glowRing.setColor(Color.TRANSPARENT);
        glowRing.setCornerRadius(dp(radius));
        glowRing.setStroke(dp(3), glow);

        GradientDrawable body = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        body.setCornerRadius(Math.max(0, dp(radius) - dp(1)));
        body.setStroke(dp(1), edge);

        LayerDrawable layers = new LayerDrawable(new Drawable[]{glowRing, body});
        int inset = dp(1);
        layers.setLayerInset(1, inset, inset, inset, inset);
        return layers;
    }

    private Drawable crystalPanelDrawable(int radius) {
        int top;
        int bottom;
        if (lightTheme) {
            top = Color.argb(170, 255, 255, 255);
            bottom = Color.argb(142, 226, 240, 252);
        } else {
            top = Color.argb(178, 112, 52, 72);
            bottom = Color.argb(162, 66, 28, 42);
        }
        return crystalSurface(top, bottom, radius);
    }

    private Drawable crystalControlDrawable(int radius) {
        int top;
        int bottom;
        if (lightTheme) {
            top = Color.argb(160, 255, 255, 255);
            bottom = Color.argb(128, 214, 232, 248);
        } else {
            top = Color.argb(140, 150, 78, 100);
            bottom = Color.argb(120, 98, 44, 62);
        }
        return crystalSurface(top, bottom, radius);
    }

    private LinearLayout card() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(drawable(panel, border, 22));
        return box;
    }

    private TextView text(String value, int size, boolean bold, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size * uiScale());
        view.setTextColor(color);
        applyFont(view, bold);
        return view;
    }

    private void loadFonts() {
        if (fontsLoaded) return;
        fontsLoaded = true;
        try {
            fontRegular = Typeface.createFromAsset(getAssets(), FONT_REGULAR_PATH);
        } catch (Exception e) {
            fontRegular = Typeface.DEFAULT;
        }
        try {
            fontBold = Typeface.createFromAsset(getAssets(), FONT_BOLD_PATH);
        } catch (Exception e) {
            fontBold = Typeface.DEFAULT_BOLD;
        }
    }

    /** Terapkan font Inter pada TextView, EditText atau Button. */
    private void applyFont(TextView view, boolean bold) {
        loadFonts();
        view.setTypeface(bold ? fontBold : fontRegular);
    }

    private GradientDrawable drawable(int fill, int stroke, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(1), stroke);
        return shape;
    }

    /**
     * Faktor skala UI mengikut saiz skrin sebenar (dalam dp), berbanding saiz rujukan.
     * Semua dp() dan saiz teks diskalakan supaya reka bentuk muat pada skrin kereta
     * kecil mahupun besar. Dihadkan antara 0.7 dan 2.2.
     */
    private float uiScale() {
        if (uiScaleValue <= 0f) {
            android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
            float longSide = Math.max(metrics.widthPixels, metrics.heightPixels) / metrics.density;
            float shortSide = Math.min(metrics.widthPixels, metrics.heightPixels) / metrics.density;
            float scale = Math.min(longSide / REF_WIDTH_DP, shortSide / REF_HEIGHT_DP);
            uiScaleValue = Math.max(0.7f, Math.min(scale, 2.2f));
        }
        return uiScaleValue * uiFit;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density * uiScale());
    }
}
