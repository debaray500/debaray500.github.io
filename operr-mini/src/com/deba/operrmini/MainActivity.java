package com.deba.operrmini;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.TrafficStats;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import ai.cleanads.sdk.CleanAds;
import ai.cleanads.sdk.CleanAdsListener;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.common.BitMatrix;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Operr Mini — full WebView browser. All UI is built in code; dark navy + red design. */
public class MainActivity extends Activity {
    // theme colors (set in applyThemeColors)
    int BG, SURFACE, CARD, TEXT, SUB, ACCENT = 0xFFF04452, LINE;
    SharedPreferences prefs;
    Store store;
    Handler ui = new Handler(Looper.getMainLooper());

    FrameLayout content;
    LinearLayout bottomNav;
    TextView tabCountBadge;

    static class Tab {
        WebView web; String url = "about:blank", title = "New tab";
        boolean priv; Bitmap thumb; boolean suspended;
    }
    final List<Tab> tabs = new ArrayList<>();
    Tab current;
    final List<String> closedStack = new ArrayList<>();
    boolean privateMode;

    // browser chrome views (rebuilt per showWeb)
    EditText addressBar; ImageView lockIcon; ProgressBar progress;
    FrameLayout webHolder;
    ValueCallback<Uri[]> fileCallback;
    View customVideoView; WebChromeClient.CustomViewCallback videoCallback;
    FrameLayout fullscreenHolder;

    final Set<String> adHosts = new HashSet<>();
    long blockedCount, sessionStartRx, sessionStartTx;
    final ConcurrentHashMap<Long, Downloader> activeDownloads = new ConcurrentHashMap<>();
    String newsCategory = "Top stories";
    // CleanAds rewarded schedule: 2 min after open, then +15, +25, +40 min (then every 40)
    private static final String REWARDED_ID = "pl_YOUR_PLACEMENT_ID";
    private static final long[] AD_GAPS_MS = {2*60_000L, 15*60_000L, 25*60_000L, 40*60_000L};
    private int adStep = 0;
    private boolean adsInit, adShowing, activityResumed;
    private String lastAdError = "none yet";
    private final Runnable adRunnable = this::showRewardedAd;
    Uri qrPhotoUri;
    boolean newsLoaded;

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    boolean pref(String k, boolean d) { return prefs.getBoolean(k, d); }
    String prefS(String k, String d) { return prefs.getString(k, d); }
    void setPref(String k, boolean v) { prefs.edit().putBoolean(k, v).apply(); }
    void setPrefS(String k, String v) { prefs.edit().putString(k, v).apply(); }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    void applyThemeColors() {
        String mode = prefS("theme", "dark");
        boolean dark = mode.equals("dark") ||
            (mode.equals("auto") && (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        if (dark) { BG = 0xFF101522; SURFACE = 0xFF171E30; CARD = 0xFF1E2740; TEXT = 0xFFFFFFFF; SUB = 0xFF9AA6C2; LINE = 0xFF2A3450; }
        else { BG = 0xFFF4F6FB; SURFACE = 0xFFFFFFFF; CARD = 0xFFFFFFFF; TEXT = 0xFF141A2A; SUB = 0xFF5B6B8C; LINE = 0xFFDDE3F0; }
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("operrmini", MODE_PRIVATE);
        store = new Store(this);
        applyThemeColors();
        sessionStartRx = TrafficStats.getUidRxBytes(android.os.Process.myUid());
        sessionStartTx = TrafficStats.getUidTxBytes(android.os.Process.myUid());
        loadAdHosts();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("downloads", "Downloads", NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel("general", "Operr Mini", NotificationManager.IMPORTANCE_DEFAULT));
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
        try { startForegroundService(new Intent(this, KeepAliveService.class)); } catch (Exception ignored) {}
        try { if (pref("adsTestMode", false)) CleanAds.init(this, CleanAds.DEFAULT_API_URL, true); else CleanAds.init(this); adsInit = true; }
        catch (Exception e) { adsInit = false; }
        scheduleNextAd();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        bottomNav = buildBottomNav();
        if (pref("compact", false)) bottomNav.setVisibility(View.GONE);
        root.addView(bottomNav, new LinearLayout.LayoutParams(-1, dp(62)));
        fullscreenHolder = new FrameLayout(this);
        fullscreenHolder.setVisibility(View.GONE);
        FrameLayout outer = new FrameLayout(this);
        outer.addView(root, new FrameLayout.LayoutParams(-1, -1));
        outer.addView(fullscreenHolder, new FrameLayout.LayoutParams(-1, -1));
        getWindow().setDecorFitsSystemWindows(false);
        setContentView(outer);
        outer.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
            root.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return android.view.WindowInsets.CONSUMED;
        });
        outer.requestApplyInsets();

        if (!pref("onboarded", false)) showOnboarding();
        else {
            restoreSession();
            boolean openedLink = handleIntent(getIntent());
            if (current == null) newTab(false, null);
            if (!openedLink) showHome();
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }
    boolean handleIntent(Intent intent) {
        if (intent == null) return false;
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            newTab(false, intent.getDataString()); showWeb(); return true;
        } else if (Intent.ACTION_WEB_SEARCH.equals(intent.getAction())) {
            String q = intent.getStringExtra("query");
            if (q != null) { newTab(false, searchUrl(q)); showWeb(); return true; }
        }
        return false;
    }
    @Override protected void onPause() {
        super.onPause(); saveSession();
        activityResumed = false;
        for (Tab t : tabs) if (t.web != null) t.web.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        activityResumed = true;
        for (Tab t : tabs) if (t.web != null) t.web.onResume();
    }
    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK) {
            if (customVideoView != null) { exitFullscreen(); return true; }
            if (current != null && current.web != null && webHolder != null && webHolder.isShown()
                    && current.web.canGoBack()) { current.web.goBack(); return true; }
            if (webHolder != null && webHolder.isShown()) { showHome(); return true; }
        }
        return super.onKeyDown(code, e);
    }

    // ---------- small UI helpers ----------
    GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radius)); return g;
    }
    TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    ImageView iconView(int resId, int sizeDp, int color, View.OnClickListener click) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(resId);
        iv.setColorFilter(color);
        int pad = dp(7);
        iv.setPadding(pad, pad, pad, pad);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        if (click != null) iv.setOnClickListener(click);
        return iv;
    }
    TextView iconBtn(String glyph, int sp, View.OnClickListener click) {
        TextView t = tv(glyph, sp, TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(6), dp(8), dp(6));
        if (click != null) t.setOnClickListener(click);
        return t;
    }
    LinearLayout col() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    void setScreen(View v) {
        content.removeAllViews();
        content.addView(v, new FrameLayout.LayoutParams(-1, -1));
    }
    ScrollView scrollOf(View inner) {
        ScrollView s = new ScrollView(this);
        s.setBackgroundColor(BG);
        s.addView(inner, new ViewGroup.LayoutParams(-1, -2));
        return s;
    }
    void confirm(String title, String msg, Runnable yes) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg)
            .setPositiveButton("Yes", (d, w) -> yes.run())
            .setNegativeButton("Cancel", null).show();
    }
    void inputDialog(String title, String hint, String initial, java.util.function.Consumer<String> done) {
        EditText et = new EditText(this);
        et.setHint(hint); et.setText(initial == null ? "" : initial);
        et.setTextColor(TEXT); et.setHintTextColor(SUB);
        new AlertDialog.Builder(this).setTitle(title).setView(et)
            .setPositiveButton("Save", (d, w) -> done.accept(et.getText().toString().trim()))
            .setNegativeButton("Cancel", null).show();
    }
    void choiceDialog(String title, String[] items, java.util.function.IntConsumer pick) {
        new AlertDialog.Builder(this).setTitle(title)
            .setItems(items, (d, w) -> pick.accept(w)).show();
    }

    LinearLayout buildBottomNav() {
        LinearLayout nav = row();
        nav.setBackgroundColor(SURFACE);
        nav.setPadding(dp(6), dp(4), dp(6), dp(4));
        String[] labels = {"Home", "Search", "Tabs", "Downloads", "Menu"};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_search, R.drawable.ic_tab,
            R.drawable.ic_download, R.drawable.ic_menu};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            LinearLayout cell = col(); cell.setGravity(Gravity.CENTER);
            FrameLayout iconWrap = new FrameLayout(this);
            ImageView ic = iconView(icons[i], 30, TEXT, null);
            iconWrap.addView(ic, new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER));
            if (i == 2) {
                tabCountBadge = tv("", 10, Color.WHITE, true);
                tabCountBadge.setGravity(Gravity.CENTER);
                tabCountBadge.setBackground(round(ACCENT, 10));
                FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP | Gravity.END);
                iconWrap.addView(tabCountBadge, blp);
            }
            TextView lb = tv(labels[i], 11, SUB, false); lb.setGravity(Gravity.CENTER);
            cell.addView(iconWrap, new LinearLayout.LayoutParams(dp(44), dp(32)));
            cell.addView(lb);
            cell.setOnClickListener(v -> {
                if (idx == 0) showHome();
                else if (idx == 1) showSearchScreen();
                else if (idx == 2) showTabs();
                else if (idx == 3) showDownloads("All");
                else showMainMenu();
            });
            nav.addView(cell, new LinearLayout.LayoutParams(0, -1, 1));
        }
        return nav;
    }
    void updateTabBadge() {
        if (tabCountBadge != null) tabCountBadge.setText(String.valueOf(tabs.size()));
    }

    void showOnboarding() {
        LinearLayout page = col();
        page.setGravity(Gravity.CENTER);
        page.setPadding(dp(32), dp(32), dp(32), dp(32));
        page.setBackgroundColor(BG);
        TextView logo = tv("O", 84, ACCENT, true); logo.setGravity(Gravity.CENTER);
        page.addView(logo);
        TextView name = tv("OPERR MINI", 30, TEXT, true); name.setGravity(Gravity.CENTER);
        page.addView(name);
        TextView sub = tv("Fast, light browsing with ad blocking,\ndata saving and private tabs.", 16, SUB, false);
        sub.setGravity(Gravity.CENTER); sub.setPadding(0, dp(14), 0, dp(28));
        page.addView(sub);
        Button start = new Button(this);
        start.setText("Start browsing");
        start.setTextColor(Color.WHITE); start.setBackground(round(ACCENT, 28));
        start.setPadding(dp(36), dp(14), dp(36), dp(14));
        start.setOnClickListener(v -> {
            setPref("onboarded", true);
            newTab(false, null); showHome();
        });
        LinearLayout wrap = row(); wrap.setGravity(Gravity.CENTER); wrap.addView(start);
        page.addView(wrap);
        setScreen(page);
    }

    // ---------- home ----------
    void showHome() {
        downloadsVisible = false;
        if (current == null) newTab(privateMode, null);
        LinearLayout page = col();
        page.setBackgroundColor(BG);
        page.setPadding(dp(18), dp(14), dp(18), dp(18));
        // header
        LinearLayout head = row();
        TextView logo = tv("O ", 26, ACCENT, true);
        TextView name = tv("OPERR MINI", 19, TEXT, true);
        head.addView(logo); head.addView(name);
        View spacer = new View(this);
        head.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        head.addView(iconView(R.drawable.ic_download, 38, TEXT, v -> showDownloads("All")));
        head.addView(iconView(R.drawable.ic_notifications, 38, TEXT, v -> showNotifications()));
        head.addView(iconView(R.drawable.ic_more_vert, 38, TEXT, v -> showMainMenu()));
        page.addView(head);
        if (privateMode) {
            TextView pv = tv("🕶  Private browsing — history is not saved", 13, ACCENT, true);
            pv.setPadding(0, dp(8), 0, 0); page.addView(pv);
        }
        // search bar
        LinearLayout bar = row();
        bar.setBackground(round(CARD, 30));
        bar.setPadding(dp(16), dp(4), dp(8), dp(4));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(-1, dp(56));
        barLp.topMargin = dp(18); barLp.bottomMargin = dp(20);
        EditText search = new EditText(this);
        search.setHint("Search or enter website");
        search.setHintTextColor(SUB); search.setTextColor(TEXT);
        search.setBackground(null); search.setSingleLine(true);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        search.setOnEditorActionListener((v, actionId, ev) -> { openInput(search.getText().toString()); return true; });
        bar.addView(search, new LinearLayout.LayoutParams(0, -1, 1));
        bar.addView(iconView(R.drawable.ic_qr_code_scanner, 40, SUB, v -> scanQr()));
        bar.addView(iconView(R.drawable.ic_mic, 40, ACCENT, v -> voiceSearch()));
        page.addView(bar, barLp);
        // speed dial
        page.addView(tv("Speed Dial", 16, TEXT, true));
        LinearLayout grid = col();
        List<Store.Row> shortcuts = store.shortcuts();
        LinearLayout dialRow = null;
        int dialCount = 0;
        for (Store.Row r : shortcuts) {
            if (dialCount % 4 == 0) { dialRow = row(); grid.addView(dialRow); }
            dialRow.addView(speedDialCell(r), new LinearLayout.LayoutParams(0, -2, 1));
            dialCount++;
        }
        if (dialCount % 4 == 0) { dialRow = row(); grid.addView(dialRow); }
        // add cell
        LinearLayout add = col(); add.setGravity(Gravity.CENTER);
        TextView plus = tv("+", 26, SUB, false); plus.setGravity(Gravity.CENTER);
        plus.setBackground(round(CARD, 18));
        add.addView(plus, new LinearLayout.LayoutParams(dp(58), dp(58)));
        TextView al = tv("Add", 12, SUB, false); al.setGravity(Gravity.CENTER);
        add.addView(al);
        add.setPadding(dp(6), dp(10), dp(6), dp(6));
        // add cell goes into current dial row below
        add.setOnClickListener(v -> inputDialog("Add shortcut", "Title", "", title ->
            inputDialog("Add shortcut", "URL", "https://", url -> {
                if (!title.isEmpty() && !url.isEmpty()) { store.addShortcut(title, normalizeUrl(url)); showHome(); }
            })));
        dialRow.addView(add, new LinearLayout.LayoutParams(0, -2, 1));
        for (int i = (dialCount % 4) + 1; i < 4; i++)
            dialRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        page.addView(grid);
        // data saving strip
        LinearLayout strip = row();
        strip.setBackground(round(CARD, 18));
        strip.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(-1, -2);
        stripLp.topMargin = dp(16);
        LinearLayout stripText = col();
        stripText.addView(tv("Data Saving: " + prefS("dataMode", "Automatic"), 15, TEXT, true));
        stripText.addView(tv("Blocked " + blockedCount + " ads/trackers this session", 12, SUB, false));
        strip.addView(stripText, new LinearLayout.LayoutParams(0, -2, 1));
        strip.addView(tv("›", 22, SUB, false));
        strip.setOnClickListener(v -> showDataDashboard());
        page.addView(strip, stripLp);
        // news
        if (pref("showNews", true)) {
            LinearLayout newsHead = row();
            LinearLayout.LayoutParams nhLp = new LinearLayout.LayoutParams(-1, -2);
            nhLp.topMargin = dp(22);
            newsHead.addView(tv("News", 17, TEXT, true));
            View sp2 = new View(this); newsHead.addView(sp2, new LinearLayout.LayoutParams(0, 1, 1));
            newsHead.addView(iconView(R.drawable.ic_refresh, 36, TEXT, v -> { newsLoaded = false; showHome(); }));
            newsHead.addView(iconView(R.drawable.ic_more_vert, 36, TEXT, v -> choiceDialog("News", new String[]{"Hide news", "Refresh"},
                i -> { if (i == 0) { setPref("showNews", false); showHome(); } else { newsLoaded = false; showHome(); } })));
            page.addView(newsHead, nhLp);
            String[] cats = {"Top stories", "World", "Technology", "Sports", "Business", "Entertainment"};
            LinearLayout chips = row();
            for (String c : cats) {
                TextView chip = tv(c, 13, c.equals(newsCategory) ? Color.WHITE : SUB, c.equals(newsCategory));
                chip.setBackground(round(c.equals(newsCategory) ? ACCENT : CARD, 20));
                chip.setPadding(dp(14), dp(7), dp(14), dp(7));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
                clp.rightMargin = dp(8);
                chip.setOnClickListener(v -> { newsCategory = c; newsLoaded = false; showHome(); });
                chips.addView(chip, clp);
            }
            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false); hsv.addView(chips);
            page.addView(hsv);
            LinearLayout newsBox = col();
            newsBox.setPadding(0, dp(10), 0, 0);
            newsBox.addView(tv("Loading news…", 14, SUB, false));
            page.addView(newsBox);
            loadNews(newsBox);
        }
        setScreen(scrollOf(page));
        updateTabBadge();
    }
    View speedDialCell(Store.Row r) {
        LinearLayout cell = col(); cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(6), dp(10), dp(6), dp(6));
        TextView badge = tv(r.a.isEmpty() ? "?" : r.a.substring(0, 1).toUpperCase(Locale.ROOT), 24, Color.WHITE, true);
        badge.setGravity(Gravity.CENTER);
        int brand = r.a.equals("Google") ? 0xFF4285F4 : r.a.equals("YouTube") ? 0xFFFF0000
            : r.a.equals("Facebook") ? 0xFF1877F2 : r.a.equals("Instagram") ? 0xFFE1306C
            : r.a.equals("WhatsApp") ? 0xFF25D366 : r.a.equals("Gmail") ? 0xFFEA4335
            : r.a.equals("Wikipedia") ? 0xFF3A3F4A : r.a.equals("X") ? 0xFF000000
            : r.a.equals("ChatGPT") ? 0xFF10A37F : r.a.equals("GitHub") ? 0xFF24292E
            : r.a.equals("TikTok") ? 0xFF161823 : r.a.equals("BBC News") ? 0xFFB80000
            : new int[]{0xFF4285F4, 0xFFF04452, 0xFF1877F2, 0xFFE1306C, 0xFF25D366}[Math.abs(r.a.hashCode()) % 5];
        badge.setBackground(round(brand, 18));
        cell.addView(badge, new LinearLayout.LayoutParams(dp(58), dp(58)));
        TextView label = tv(r.a, 12, TEXT, false); label.setGravity(Gravity.CENTER);
        label.setSingleLine(true); label.setPadding(0, dp(5), 0, 0);
        cell.addView(label);
        cell.setOnClickListener(v -> openUrl(r.b));
        cell.setOnLongClickListener(v -> {
            choiceDialog(r.a, new String[]{"Open", "Edit", "Move left", "Move right", "Delete"}, i -> {
                if (i == 0) openUrl(r.b);
                else if (i == 1) inputDialog("Edit shortcut", "Title", r.a, title ->
                    inputDialog("Edit shortcut", "URL", r.b, url -> { store.updateShortcut(r.id, title, normalizeUrl(url)); showHome(); }));
                else if (i == 2) { store.moveShortcut(r.id, -1); showHome(); }
                else if (i == 3) { store.moveShortcut(r.id, 1); showHome(); }
                else confirm("Delete shortcut", r.a, () -> { store.deleteShortcut(r.id); showHome(); });
            });
            return true;
        });
        return cell;
    }
    String newsFeedUrl() {
        switch (newsCategory) {
            case "World": return "https://feeds.bbci.co.uk/news/world/rss.xml";
            case "Technology": return "https://feeds.bbci.co.uk/news/technology/rss.xml";
            case "Sports": return "https://feeds.bbci.co.uk/sport/rss.xml";
            case "Business": return "https://feeds.bbci.co.uk/news/business/rss.xml";
            case "Entertainment": return "https://feeds.bbci.co.uk/news/entertainment_and_arts/rss.xml";
            default: return "https://feeds.bbci.co.uk/news/rss.xml";
        }
    }
    void loadNews(LinearLayout box) {
        new Thread(() -> {
            List<String[]> items = new ArrayList<>();
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(newsFeedUrl()).openConnection();
                c.setConnectTimeout(10000); c.setReadTimeout(10000);
                c.setRequestProperty("User-Agent", "OperrMini/1.0");
                XmlPullParser p = XmlPullParserFactory.newInstance().newPullParser();
                p.setInput(c.getInputStream(), "UTF-8");
                String title = null, link = null, tag = null; boolean inItem = false;
                int ev = p.getEventType();
                while (ev != XmlPullParser.END_DOCUMENT && items.size() < 20) {
                    if (ev == XmlPullParser.START_TAG) { tag = p.getName(); if ("item".equals(tag)) inItem = true; }
                    else if ((ev == XmlPullParser.TEXT || ev == XmlPullParser.CDSECT) && inItem) {
                        if ("title".equals(tag)) title = (title == null ? "" : title) + p.getText();
                        else if ("link".equals(tag)) link = (link == null ? "" : link) + p.getText();
                    } else if (ev == XmlPullParser.END_TAG && "item".equals(p.getName())) {
                        if (title != null && link != null) items.add(new String[]{title.trim(), link.trim()});
                        title = null; link = null; inItem = false;
                    }
                    ev = p.next();
                }
            } catch (Exception ignored) {}
            ui.post(() -> {
                box.removeAllViews();
                if (items.isEmpty()) { box.addView(tv("News unavailable — check connection, tap ⟳ to retry.", 14, SUB, false)); return; }
                for (String[] it : items) {
                    LinearLayout card = col();
                    card.setBackground(round(CARD, 16));
                    card.setPadding(dp(16), dp(13), dp(16), dp(13));
                    card.addView(tv(it[0], 15, TEXT, true));
                    card.addView(tv(hostOf(it[1]), 12, SUB, false));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                    lp.bottomMargin = dp(10);
                    card.setOnClickListener(v -> openUrl(it[1]));
                    box.addView(card, lp);
                }
            });
        }).start();
    }
    String hostOf(String url) {
        try { String h = new URL(url).getHost(); return h == null ? url : h; }
        catch (Exception e) { return url; }
    }
    void showNotifications() {
        int active = activeDownloads.size();
        new AlertDialog.Builder(this).setTitle("Notifications")
            .setMessage(active == 0 ? "No active downloads.\nDownload and website notifications will appear here and in the system tray."
                : active + " download(s) in progress. See Downloads for details.")
            .setPositiveButton("Downloads", (d, w) -> showDownloads("All"))
            .setNegativeButton("Close", null).show();
    }

    // ---------- search ----------
    String searchEngineBase() {
        switch (prefS("engine", "Google")) {
            case "Bing": return "https://www.bing.com/search?q=";
            case "DuckDuckGo": return "https://duckduckgo.com/?q=";
            case "Yahoo": return "https://search.yahoo.com/search?p=";
            case "Custom": return prefS("customEngine", "https://www.google.com/search?q=");
            default: return "https://www.google.com/search?q=";
        }
    }
    String searchUrl(String q) {
        try { return searchEngineBase() + URLEncoder.encode(q, "UTF-8"); }
        catch (Exception e) { return searchEngineBase() + q; }
    }
    String normalizeUrl(String input) {
        String s = input.trim();
        if (s.startsWith("http://") || s.startsWith("https://") || s.startsWith("about:") || s.startsWith("file:")) return s;
        return "https://" + s;
    }
    boolean looksLikeUrl(String s) {
        return !s.contains(" ") && (s.contains(".") || s.startsWith("localhost"));
    }
    void openInput(String input) {
        if (input == null || input.trim().isEmpty()) return;
        String s = input.trim();
        openUrl(looksLikeUrl(s) ? normalizeUrl(s) : searchUrl(s));
    }
    void showSearchScreen() {
        downloadsVisible = false;
        LinearLayout page = col();
        page.setBackgroundColor(BG);
        page.setPadding(dp(18), dp(16), dp(18), dp(18));
        LinearLayout bar = row();
        bar.setBackground(round(CARD, 30));
        bar.setPadding(dp(16), dp(4), dp(8), dp(4));
        EditText search = new EditText(this);
        search.setHint("Search or enter website");
        search.setHintTextColor(SUB); search.setTextColor(TEXT);
        search.setBackground(null); search.setSingleLine(true);
        search.requestFocus();
        bar.addView(search, new LinearLayout.LayoutParams(0, dp(52), 1));
        bar.addView(iconView(R.drawable.ic_qr_code_scanner, 40, SUB, v -> scanQr()));
        bar.addView(iconView(R.drawable.ic_mic, 40, ACCENT, v -> voiceSearch()));
        page.addView(bar);
        LinearLayout results = col();
        results.setPadding(0, dp(12), 0, 0);
        page.addView(results);
        search.setOnEditorActionListener((v, a, e) -> { openInput(search.getText().toString()); return true; });
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable e) {
                String q = e.toString().trim();
                results.removeAllViews();
                if (q.isEmpty()) return;
                // history + bookmark matches first
                for (Store.Row r : store.history(q)) {
                    if (results.getChildCount() > 6) break;
                    results.addView(suggestionRow("◷  " + r.a, r.b));
                }
                if (pref("suggestions", true)) fetchSuggestions(q, results);
            }
        });
        setScreen(scrollOf(page));
    }
    View suggestionRow(String label, String url) {
        TextView t = tv(label, 15, TEXT, false);
        t.setPadding(dp(8), dp(13), dp(8), dp(13));
        t.setSingleLine(true);
        t.setOnClickListener(v -> openUrl(url));
        return t;
    }
    void fetchSuggestions(String q, LinearLayout results) {
        new Thread(() -> {
            List<String> sug = new ArrayList<>();
            try {
                String u = "https://duckduckgo.com/ac/?q=" + URLEncoder.encode(q, "UTF-8") + "&type=list";
                HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                c.setConnectTimeout(6000); c.setReadTimeout(6000);
                BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream()));
                StringBuilder sb = new StringBuilder(); String line;
                while ((line = br.readLine()) != null) sb.append(line);
                // format: ["query",["s1","s2",...]]
                String body = sb.toString();
                int start = body.indexOf("[[");
                if (start >= 0) {
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"([^\"]+)\"")
                        .matcher(body.substring(start + 1));
                    boolean first = true;
                    while (m.find() && sug.size() < 8) {
                        if (first) { first = false; continue; }
                        sug.add(m.group(1));
                    }
                }
            } catch (Exception ignored) {}
            ui.post(() -> {
                for (String s : sug) results.addView(suggestionRow("⌕  " + s, searchUrl(s)));
            });
        }).start();
    }
    void voiceSearch() {
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH);
            i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search");
            startActivityForResult(i, 41);
        } catch (Exception e) { toast("Voice search not available on this device"); }
    }
    void scanQr() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 42);
            toast("Allow camera, then tap QR again");
            return;
        }
        try {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, "operrmini-qr-" + System.currentTimeMillis() + ".jpg");
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            qrPhotoUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            if (qrPhotoUri != null) {
                i.putExtra(MediaStore.EXTRA_OUTPUT, qrPhotoUri);
                i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }
            startActivityForResult(i, 43);
            toast("Point camera at a QR code and take the photo");
        } catch (Exception e) { toast("Camera not available"); }
    }

    // ---------- tabs & web ----------
    Tab newTab(boolean priv, String url) {
        Tab t = new Tab();
        t.priv = priv;
        t.web = makeWebView(t);
        tabs.add(t);
        current = t;
        privateMode = priv;
        if (url != null) { t.url = url; t.web.loadUrl(url); }
        suspendOldTabs();
        updateTabBadge();
        return t;
    }
    void suspendOldTabs() {
        int alive = 0;
        for (int i = tabs.size() - 1; i >= 0; i--) {
            Tab t = tabs.get(i);
            if (t.web != null && !t.suspended) {
                alive++;
                if (alive > 3 && t != current) {
                    t.url = t.web.getUrl() != null ? t.web.getUrl() : t.url;
                    t.web.destroy(); t.web = null; t.suspended = true;
                }
            }
        }
    }
    void switchTab(Tab t) {
        current = t; privateMode = t.priv;
        if (t.web == null) { t.web = makeWebView(t); t.suspended = false; t.web.loadUrl(t.url); }
        if ("about:blank".equals(t.url)) showHome(); else showWeb();
    }
    void closeTab(Tab t) {
        if (!t.priv && t.url != null && !t.url.equals("about:blank")) closedStack.add(t.url);
        if (t.web != null) { t.web.destroy(); t.web = null; }
        tabs.remove(t);
        if (tabs.isEmpty()) { newTab(privateMode, null); showHome(); return; }
        if (current == t) switchTab(tabs.get(tabs.size() - 1));
        updateTabBadge();
    }
    void openUrl(String url) {
        if (current == null || current.priv != privateMode) newTab(privateMode, url);
        else {
            if (current.web == null) { current.web = makeWebView(current); current.suspended = false; }
            current.url = url; current.web.loadUrl(url);
        }
        showWeb();
    }
    String desktopUA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";
    void applyWebSettings(WebView w) {
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(pref("javascript", true));
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(true);
        s.setTextZoom(prefs.getInt("fontSize", 100));
        s.setMediaPlaybackRequiresUserGesture(pref("noAutoplay", true) && !pref("autoplay", false));
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        String dataMode = prefS("dataMode", "Automatic");
        boolean save = dataMode.equals("High") || (dataMode.equals("Automatic") && isMetered());
        s.setBlockNetworkImage(save && pref("reduceImages", true));
        s.setCacheMode(save ? WebSettings.LOAD_CACHE_ELSE_NETWORK : WebSettings.LOAD_DEFAULT);
        if (pref("desktop", false)) s.setUserAgentString(desktopUA);
        else s.setUserAgentString(null);
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(pref("cookies", true));
        cm.setAcceptThirdPartyCookies(w, pref("thirdPartyCookies", false));
    }
    boolean isMetered() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc == null || !nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
        } catch (Exception e) { return false; }
    }
    WebView makeWebView(final Tab tab) {
        WebView w = new WebView(this);
        w.setBackgroundColor(BG);
        applyWebSettings(w);
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                String u = req.getUrl().toString();
                if (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("about:") || u.startsWith("data:"))
                    return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); }
                catch (Exception e) { toast("No app can open this link"); }
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                if (pref("adblock", true)) {
                    String host = req.getUrl().getHost();
                    if (host != null && isAdHost(host) && !store.whitelisted(hostOf(tab.url))) {
                        blockedCount++;
                        prefs.edit().putLong("blockedTotal", prefs.getLong("blockedTotal", 0) + 1).apply();
                        return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                    }
                }
                return null;
            }
            @Override public void onPageStarted(WebView view, String url, Bitmap fav) {
                tab.url = url;
                if (tab == current && addressBar != null) {
                    addressBar.setText(url);
                    lockIcon.setImageResource(url != null && url.startsWith("https://") ? R.drawable.ic_lock : R.drawable.ic_warning);
                }
            }
            @Override public void onPageFinished(WebView view, String url) {
                tab.url = url;
                tab.title = view.getTitle() != null ? view.getTitle() : url;
                if (!tab.priv) store.addHistory(tab.title, url);
                if (tab == current && addressBar != null && !addressBar.isFocused()) addressBar.setText(url);
                captureThumb(tab);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) {
                    String html = "<html><body style='background:#101522;color:#fff;font-family:sans-serif;padding:40px;text-align:center'>"
                        + "<h2 style='color:#F04452'>Page could not load</h2><p>" + err.getDescription() + "</p>"
                        + "<p>Check your connection and tap reload.</p></body></html>";
                    view.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
                }
            }
            @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError err) {
                new AlertDialog.Builder(MainActivity.this)
                    .setTitle("⚠ Certificate problem")
                    .setMessage("The security certificate for this site could not be verified.\n\n" + err.getUrl()
                        + "\n\nGoing back is the safe choice.")
                    .setPositiveButton("Go back", (d, x) -> handler.cancel())
                    .setNegativeButton("Continue anyway", (d, x) -> handler.proceed())
                    .setCancelable(false).show();
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int p) {
                if (tab == current && progress != null) {
                    progress.setProgress(p);
                    progress.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
                }
            }
            @Override public void onReceivedTitle(WebView view, String title) { tab.title = title; }
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb,
                    FileChooserParams params) {
                fileCallback = cb;
                Intent i = params.createIntent();
                try { startActivityForResult(i, 51); }
                catch (Exception e) { fileCallback = null; return false; }
                return true;
            }
            @Override public void onPermissionRequest(final PermissionRequest req) {
                String[] resources = req.getResources();
                boolean cam0 = false, mic0 = false;
                for (String r : resources) {
                    if (r.equals(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) cam0 = true;
                    if (r.equals(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) mic0 = true;
                }
                final boolean cam = cam0, mic = mic0;
                if ((cam && !pref("siteCamera", true)) || (mic && !pref("siteMic", true))) { req.deny(); return; }
                new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Website permission")
                    .setMessage(hostOf(req.getOrigin().toString()) + " wants to use your "
                        + (cam && mic ? "camera and microphone" : cam ? "camera" : "microphone") + ".")
                    .setPositiveButton("Allow", (d, x) -> {
                        List<String> need = new ArrayList<>();
                        if (cam && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
                            need.add(Manifest.permission.CAMERA);
                        if (mic && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                            need.add(Manifest.permission.RECORD_AUDIO);
                        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 52);
                        req.grant(resources);
                    })
                    .setNegativeButton("Block", (d, x) -> req.deny()).show();
            }
            @Override public void onGeolocationPermissionsShowPrompt(String origin,
                    GeolocationPermissions.Callback cb) {
                if (!pref("siteLocation", true)) { cb.invoke(origin, false, false); return; }
                new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Location")
                    .setMessage(hostOf(origin) + " wants your location.")
                    .setPositiveButton("Allow", (d, x) -> {
                        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
                            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 53);
                        cb.invoke(origin, true, false);
                    })
                    .setNegativeButton("Block", (d, x) -> cb.invoke(origin, false, false)).show();
            }
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                customVideoView = view; videoCallback = cb;
                fullscreenHolder.removeAllViews();
                fullscreenHolder.addView(view, new FrameLayout.LayoutParams(-1, -1));
                fullscreenHolder.setVisibility(View.VISIBLE);
                getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            }
            @Override public void onHideCustomView() { exitFullscreen(); }
            @Override public boolean onCreateWindow(WebView view, boolean dialog, boolean gesture, android.os.Message result) {
                if (pref("blockPopups", true)) { toast("Pop-up blocked"); blockedCount++; return false; }
                Tab t = newTab(tab.priv, null);
                WebView.WebViewTransport transport = (WebView.WebViewTransport) result.obj;
                transport.setWebView(t.web);
                result.sendToTarget();
                showWeb();
                return true;
            }
        });
        w.getSettings().setSupportMultipleWindows(true);
        w.setDownloadListener((url, ua, disposition, mime, len) -> {
            String name = URLUtil.guessFileName(url, disposition, mime);
            confirmDownload(name, url, len);
        });
        w.setOnLongClickListener(v -> {
            WebView.HitTestResult hit = w.getHitTestResult();
            if (hit != null && hit.getExtra() != null
                    && (hit.getType() == WebView.HitTestResult.SRC_ANCHOR_TYPE
                        || hit.getType() == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                        || hit.getType() == WebView.HitTestResult.IMAGE_TYPE)) {
                String link = hit.getExtra();
                choiceDialog(link, new String[]{"Open in new tab", "Copy link", "Download", "Share"}, i -> {
                    if (i == 0) { newTab(tab.priv, link); showWeb(); }
                    else if (i == 1) copyText(link);
                    else if (i == 2) confirmDownload(URLUtil.guessFileName(link, null, null), link, -1);
                    else shareText(link);
                });
                return true;
            }
            return false;
        });
        return w;
    }
    void exitFullscreen() {
        if (customVideoView != null) {
            fullscreenHolder.removeAllViews();
            fullscreenHolder.setVisibility(View.GONE);
            if (videoCallback != null) videoCallback.onCustomViewHidden();
            customVideoView = null; videoCallback = null;
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
    }
    void captureThumb(Tab tab) {
        if (tab.web == null || tab.web.getWidth() == 0) return;
        try {
            Bitmap b = Bitmap.createBitmap(tab.web.getWidth(), tab.web.getHeight(), Bitmap.Config.RGB_565);
            tab.web.draw(new Canvas(b));
            tab.thumb = Bitmap.createScaledBitmap(b, Math.max(1, b.getWidth() / 3), Math.max(1, b.getHeight() / 3), true);
            b.recycle();
        } catch (Exception ignored) {}
    }
    void showWeb() {
        downloadsVisible = false;
        if (current == null) { newTab(privateMode, null); }
        if (current.web == null) { current.web = makeWebView(current); current.suspended = false; current.web.loadUrl(current.url); }
        LinearLayout page = col();
        page.setBackgroundColor(BG);
        LinearLayout top = row();
        top.setBackgroundColor(SURFACE);
        top.setPadding(dp(4), dp(6), dp(4), dp(6));
        top.addView(iconView(R.drawable.ic_chevron_left, 38, TEXT, v -> { if (current.web.canGoBack()) current.web.goBack(); }));
        top.addView(iconView(R.drawable.ic_chevron_right, 38, TEXT, v -> { if (current.web.canGoForward()) current.web.goForward(); }));
        lockIcon = iconView(current.url != null && current.url.startsWith("https://") ? R.drawable.ic_lock : R.drawable.ic_warning, 30, SUB, null);
        lockIcon.setOnClickListener(v -> showSiteInfo());
        LinearLayout addrWrap = row();
        addrWrap.setBackground(round(CARD, 24));
        addrWrap.setPadding(dp(12), 0, dp(6), 0);
        addrWrap.addView(lockIcon);
        addressBar = new EditText(this);
        addressBar.setText(current.url);
        addressBar.setTextColor(TEXT); addressBar.setTextSize(14);
        addressBar.setBackground(null); addressBar.setSingleLine(true);
        addressBar.setSelectAllOnFocus(true);
        addressBar.setOnEditorActionListener((v, a, e) -> { openInput(addressBar.getText().toString()); return true; });
        addrWrap.addView(addressBar, new LinearLayout.LayoutParams(0, dp(44), 1));
        top.addView(addrWrap, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(iconView(R.drawable.ic_refresh, 38, TEXT, v -> current.web.reload()));
        top.addView(iconView(R.drawable.ic_home, 38, TEXT, v -> showHome()));
        page.addView(top);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.getProgressDrawable().setColorFilter(ACCENT, android.graphics.PorterDuff.Mode.SRC_IN);
        page.addView(progress, new LinearLayout.LayoutParams(-1, dp(3)));
        webHolder = new FrameLayout(this);
        if (current.web.getParent() != null) ((ViewGroup) current.web.getParent()).removeView(current.web);
        webHolder.addView(current.web, new FrameLayout.LayoutParams(-1, -1));
        page.addView(webHolder, new LinearLayout.LayoutParams(-1, 0, 1));
        setScreen(page);
        updateTabBadge();
    }
    void showSiteInfo() {
        String url = current != null ? current.url : "";
        boolean https = url != null && url.startsWith("https://");
        String host = hostOf(url == null ? "" : url);
        new AlertDialog.Builder(this)
            .setTitle(https ? "🔒 Connection is secure" : "⚠ Not secure")
            .setMessage(host + "\n" + url + "\n\n"
                + (https ? "Your connection to this site is encrypted (HTTPS)."
                         : "This site uses HTTP. Do not enter passwords or payment details."))
            .setPositiveButton("Site settings", (d, w) -> showSettingsSection("Website settings"))
            .setNegativeButton("Close", null).show();
    }
    void copyText(String s) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("Operr Mini", s));
        toast("Copied");
    }
    void shareText(String s) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain"); i.putExtra(Intent.EXTRA_TEXT, s);
        startActivity(Intent.createChooser(i, "Share"));
    }
    // adblock
    void loadAdHosts() {
        new Thread(() -> {
            try {
                BufferedReader br = new BufferedReader(new InputStreamReader(getAssets().open("adhosts.txt")));
                String line;
                while ((line = br.readLine()) != null) {
                    line = line.trim().toLowerCase(Locale.ROOT);
                    if (!line.isEmpty() && !line.startsWith("#")) adHosts.add(line);
                }
            } catch (Exception ignored) {}
            String extra = prefS("filterHosts", "");
            if (!extra.isEmpty()) for (String h : extra.split("\n")) if (!h.trim().isEmpty()) adHosts.add(h.trim());
        }).start();
    }
    boolean isAdHost(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        while (true) {
            if (adHosts.contains(h)) return true;
            int dot = h.indexOf('.');
            if (dot < 0) return false;
            h = h.substring(dot + 1);
            if (!h.contains(".")) return adHosts.contains(h);
        }
    }
    // session
    void saveSession() {
        if (!pref("restoreSession", true)) return;
        StringBuilder sb = new StringBuilder();
        for (Tab t : tabs) if (!t.priv && t.url != null && !t.url.equals("about:blank"))
            sb.append(t.url).append("\n");
        setPrefS("sessionUrls", sb.toString());
    }
    void restoreSession() {
        if (!pref("restoreSession", true)) return;
        String saved = prefS("sessionUrls", "");
        if (saved.isEmpty()) return;
        for (String u : saved.split("\n")) if (!u.trim().isEmpty()) {
            Tab t = new Tab(); t.url = u.trim(); t.title = hostOf(u.trim());
            t.suspended = true; tabs.add(t);
        }
        if (!tabs.isEmpty()) current = tabs.get(tabs.size() - 1); // tabs restored in background, home shows first
    }

    // ---------- tab manager ----------
    void showTabs() {
        downloadsVisible = false;
        LinearLayout page = col();
        page.setBackgroundColor(privateMode ? 0xFF17102A : BG);
        page.setPadding(dp(16), dp(14), dp(16), dp(16));
        LinearLayout head = row();
        head.addView(tv("Tabs (" + tabs.size() + ")", 21, TEXT, true));
        View sp = new View(this); head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1));
        head.addView(iconView(R.drawable.ic_more_vert, 40, TEXT, v -> choiceDialog("Tabs",
            new String[]{"New tab", "New private tab", "Restore closed tab", "Close all private tabs", "Close all tabs"}, i -> {
                if (i == 0) { privateMode = false; newTab(false, null); showHome(); }
                else if (i == 1) { privateMode = true; newTab(true, null); showHome(); }
                else if (i == 2) {
                    if (closedStack.isEmpty()) toast("No recently closed tabs");
                    else { newTab(false, closedStack.remove(closedStack.size() - 1)); showWeb(); }
                } else if (i == 3) closeAllPrivate();
                else confirm("Close all tabs?", tabs.size() + " tabs will close.", () -> {
                    while (!tabs.isEmpty()) { Tab t = tabs.remove(0); if (t.web != null) t.web.destroy(); }
                    current = null; newTab(privateMode, null); showHome();
                });
            })));
        page.addView(head);
        // normal / private toggle
        LinearLayout toggle = row();
        toggle.setBackground(round(CARD, 24));
        toggle.setPadding(dp(4), dp(4), dp(4), dp(4));
        LinearLayout.LayoutParams tgLp = new LinearLayout.LayoutParams(-1, -2);
        tgLp.topMargin = dp(12); tgLp.bottomMargin = dp(14);
        for (int i = 0; i < 2; i++) {
            final boolean priv = i == 1;
            long count = tabs.stream().filter(t -> t.priv == priv).count();
            TextView seg = tv((priv ? "🕶 Private" : "Normal") + " (" + count + ")", 15,
                privateMode == priv ? Color.WHITE : SUB, privateMode == priv);
            seg.setGravity(Gravity.CENTER);
            seg.setBackground(round(privateMode == priv ? ACCENT : Color.TRANSPARENT, 20));
            seg.setPadding(0, dp(10), 0, dp(10));
            seg.setOnClickListener(v -> { privateMode = priv; showTabs(); });
            toggle.addView(seg, new LinearLayout.LayoutParams(0, -2, 1));
        }
        page.addView(toggle, tgLp);
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(2);
        for (Tab t : new ArrayList<>(tabs)) {
            if (t.priv != privateMode) continue;
            grid.addView(tabCard(t));
        }
        page.addView(grid);
        Button add = new Button(this);
        add.setText(privateMode ? "+  New private tab" : "+  New tab");
        add.setTextColor(Color.WHITE); add.setBackground(round(ACCENT, 26));
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(-1, dp(52));
        addLp.topMargin = dp(16);
        add.setOnClickListener(v -> { newTab(privateMode, null); showHome(); });
        page.addView(add, addLp);
        setScreen(scrollOf(page));
    }
    View tabCard(Tab t) {
        LinearLayout card = col();
        card.setBackground(round(CARD, 18));
        card.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout topRow = row();
        TextView title = tv(t.title == null ? hostOf(t.url) : t.title, 13, TEXT, true);
        title.setSingleLine(true);
        topRow.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        topRow.addView(iconView(R.drawable.ic_close, 32, SUB, v -> { closeTab(t); showTabs(); }));
        card.addView(topRow);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackground(round(SURFACE, 12));
        if (t.thumb != null) img.setImageBitmap(t.thumb);
        card.addView(img, new LinearLayout.LayoutParams(-1, dp(150)));
        TextView url = tv(t.priv ? "🕶 " + hostOf(t.url) : hostOf(t.url), 12, SUB, false);
        url.setSingleLine(true); url.setPadding(0, dp(7), 0, 0);
        card.addView(url);
        if (t == current) {
            TextView cur = tv("● Current", 11, ACCENT, true);
            card.addView(cur);
        }
        card.setOnClickListener(v -> switchTab(t));
        card.setOnLongClickListener(v -> {
            choiceDialog(t.title, new String[]{"Open", "Duplicate tab", "Move left", "Move right", "Close tab"}, i -> {
                if (i == 0) switchTab(t);
                else if (i == 1) { newTab(t.priv, t.url); showTabs(); }
                else if (i == 2 || i == 3) {
                    int idx = tabs.indexOf(t); int j = idx + (i == 2 ? -1 : 1);
                    if (j >= 0 && j < tabs.size()) { tabs.remove(idx); tabs.add(j, t); }
                    showTabs();
                } else { closeTab(t); showTabs(); }
            });
            return true;
        });
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = 0; lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        lp.setMargins(dp(5), dp(5), dp(5), dp(5));
        card.setLayoutParams(lp);
        return card;
    }
    void closeAllPrivate() {
        List<Tab> priv = new ArrayList<>();
        for (Tab t : tabs) if (t.priv) priv.add(t);
        for (Tab t : priv) { if (t.web != null) t.web.destroy(); tabs.remove(t); }
        // private session end: clear session cookies + web storage
        CookieManager.getInstance().removeSessionCookies(null);
        android.webkit.WebStorage.getInstance().deleteAllData();
        privateMode = false;
        if (tabs.isEmpty()) { newTab(false, null); showHome(); }
        else { current = tabs.get(tabs.size() - 1); showTabs(); }
        toast("Private tabs closed, session data cleared");
    }

    // ---------- main menu ----------
    void showMainMenu() {
        String url = current != null ? current.url : "";
        boolean hasPage = url != null && url.startsWith("http");
        List<String> items = new ArrayList<>();
        items.add("New Tab");
        items.add("New Private Tab");
        items.add("Bookmarks");
        items.add("History");
        items.add("Downloads");
        if (hasPage) {
            items.add("Share");
            items.add("Find in Page");
            items.add("Translate Page");
            items.add("Desktop Site");
            items.add("Add to Home Screen");
            items.add("Add Bookmark");
            items.add("Save Page");
            items.add("Screenshot Page");
            items.add("Page QR Code");
            items.add("Reader Mode");
            items.add("Print Page");
        }
        AlertDialog dialog = new AlertDialog.Builder(this).create();
        LinearLayout sheet = col();
        sheet.setBackground(round(BG, 28));
        sheet.setPadding(dp(18), dp(10), dp(18), dp(18));
        // drag handle
        View handle = new View(this);
        handle.setBackground(round(SUB, 4));
        LinearLayout handleWrap = row(); handleWrap.setGravity(Gravity.CENTER);
        handleWrap.addView(handle, new LinearLayout.LayoutParams(dp(44), dp(5)));
        sheet.addView(handleWrap);
        // header: current site or brand
        LinearLayout head = row();
        head.setPadding(0, dp(14), 0, dp(4));
        TextView badge = tv(hasPage ? hostOf(url).substring(0, 1).toUpperCase(Locale.ROOT) : "O",
            18, Color.WHITE, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(round(ACCENT, 14));
        head.addView(badge, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout headText = col();
        headText.setPadding(dp(12), 0, 0, 0);
        TextView ht = tv(hasPage && current.title != null ? current.title : "Operr Mini", 16, TEXT, true);
        ht.setSingleLine(true);
        headText.addView(ht);
        headText.addView(tv(hasPage ? hostOf(url) : "Fast, light, private browsing", 12, SUB, false));
        head.addView(headText, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(iconView(R.drawable.ic_close, 36, SUB, v -> dialog.dismiss()));
        sheet.addView(head);
        // icon tile grid, 4 per row
        ScrollView sv = new ScrollView(this);
        LinearLayout grid = col();
        grid.setPadding(0, dp(12), 0, 0);
        LinearLayout tileRow = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % 4 == 0) { tileRow = row(); grid.addView(tileRow); }
            tileRow.addView(menuTile(items.get(i), dialog), new LinearLayout.LayoutParams(0, -2, 1));
        }
        for (int i = items.size() % 4; i != 0 && i < 4; i++)
            tileRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        sv.addView(grid);
        sheet.addView(sv, new LinearLayout.LayoutParams(-1, dp(hasPage ? 330 : 190)));
        // wide action cards: Data Saving / Ad Blocking / Settings
        String[][] wide = {{"Data Saving", prefS("dataMode", "Automatic")},
            {"Ad Blocking", pref("adblock", true) ? "On • " + blockedCount + " blocked" : "Off"},
            {"Settings", "Theme, privacy, downloads…"}};
        for (String[] w : wide) {
            LinearLayout card = row();
            card.setBackground(round(CARD, 18));
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            LinearLayout iconBox = col(); iconBox.setGravity(Gravity.CENTER);
            iconBox.setBackground(round(BG, 14));
            iconBox.addView(iconView(menuIcon(w[0]), 36, ACCENT, null));
            card.addView(iconBox, new LinearLayout.LayoutParams(dp(48), dp(48)));
            LinearLayout texts = col();
            texts.setPadding(dp(14), 0, 0, 0);
            texts.addView(tv(w[0], 15, TEXT, true));
            texts.addView(tv(w[1], 12, SUB, false));
            card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(iconView(R.drawable.ic_chevron_right, 32, SUB, null));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(10);
            card.setLayoutParams(lp);
            card.setOnClickListener(v -> { dialog.dismiss(); menuAction(w[0]); });
            sheet.addView(card);
        }
        dialog.setView(sheet);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setGravity(Gravity.BOTTOM);
            dialog.getWindow().setLayout(-1, -2);
            dialog.getWindow().setBackgroundDrawable(round(BG, 28));
        }
    }
    View menuTile(String item, AlertDialog dialog) {
        LinearLayout tile = col();
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(4), dp(8), dp(4), dp(8));
        LinearLayout iconBox = col(); iconBox.setGravity(Gravity.CENTER);
        boolean active = (item.equals("Desktop Site") && pref("desktop", false))
            || (item.equals("Add Bookmark") && current != null && store.isBookmarked(current.url));
        iconBox.setBackground(round(active ? ACCENT : CARD, 20));
        iconBox.addView(iconView(menuIcon(item), 40, active ? Color.WHITE : TEXT, null));
        tile.addView(iconBox, new LinearLayout.LayoutParams(dp(60), dp(60)));
        TextView label = tv(item, 11, TEXT, false);
        label.setGravity(Gravity.CENTER);
        label.setPadding(dp(2), dp(7), dp(2), 0);
        label.setMaxLines(2);
        tile.addView(label);
        tile.setOnClickListener(v -> { dialog.dismiss(); menuAction(item); });
        return tile;
    }
    int menuIcon(String item) {
        if (item.contains("Private")) return R.drawable.ic_visibility_off;
        if (item.contains("New Tab")) return R.drawable.ic_add;
        if (item.contains("Bookmarks")) return R.drawable.ic_bookmark;
        if (item.contains("History")) return R.drawable.ic_history;
        if (item.contains("Downloads")) return R.drawable.ic_download;
        if (item.contains("Share")) return R.drawable.ic_share;
        if (item.contains("Find")) return R.drawable.ic_manage_search;
        if (item.contains("Translate")) return R.drawable.ic_translate;
        if (item.contains("Desktop")) return R.drawable.ic_desktop_windows;
        if (item.contains("Home Screen")) return R.drawable.ic_smartphone;
        if (item.contains("Bookmark")) return R.drawable.ic_star;
        if (item.contains("Save Page")) return R.drawable.ic_download;
        if (item.contains("Screenshot")) return R.drawable.ic_photo_camera;
        if (item.contains("QR")) return R.drawable.ic_qr_code_2;
        if (item.contains("Reader")) return R.drawable.ic_article;
        if (item.contains("Print")) return R.drawable.ic_print;
        if (item.contains("Data")) return R.drawable.ic_data_saver_on;
        if (item.contains("Ad Blocking")) return R.drawable.ic_shield;
        return R.drawable.ic_settings;
    }
    void menuAction(String item) {
        String url = current != null ? current.url : "";
        if (item.contains("New Private")) { privateMode = true; newTab(true, null); showHome(); }
        else if (item.contains("New Tab")) { privateMode = false; newTab(false, null); showHome(); }
        else if (item.contains("Bookmarks")) showBookmarks("");
        else if (item.contains("History")) showHistory("");
        else if (item.contains("Downloads") && !item.contains("Save")) showDownloads("All");
        else if (item.contains("Share")) shareText(url);
        else if (item.contains("Find in Page")) findInPage();
        else if (item.contains("Translate")) {
            String lang = prefS("translateLang", "bn");
            openUrl("https://translate.google.com/translate?sl=auto&tl=" + lang + "&u=" + Uri.encode(url));
        }
        else if (item.contains("Desktop Site")) {
            setPref("desktop", !pref("desktop", false));
            if (current != null && current.web != null) { applyWebSettings(current.web); current.web.reload(); }
            toast(pref("desktop", false) ? "Desktop site on" : "Desktop site off");
        }
        else if (item.contains("Add to Home")) addToHomeScreen();
        else if (item.contains("Add Bookmark")) {
            store.addBookmark(current.title, url, "");
            toast("Bookmark added");
        }
        else if (item.contains("Save Page")) savePageOffline();
        else if (item.contains("Screenshot")) screenshotPage();
        else if (item.contains("QR Code")) showPageQr(url);
        else if (item.contains("Reader Mode")) readerMode();
        else if (item.contains("Print")) printPage();
        else if (item.contains("Data Saving")) showDataDashboard();
        else if (item.contains("Ad Blocking")) showAdDashboard();
        else if (item.contains("Settings")) showSettings();
    }
    void findInPage() {
        inputDialog("Find in page", "Text to find", "", q -> {
            if (q.isEmpty() || current == null || current.web == null) return;
            showWeb();
            current.web.findAllAsync(q);
            current.web.setFindListener((active, count, done) -> {
                if (done) toast(count == 0 ? "Not found" : count + " matches");
            });
        });
    }
    void addToHomeScreen() {
        try {
            android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
            if (sm != null && sm.isRequestPinShortcutSupported()) {
                Intent target = new Intent(Intent.ACTION_VIEW, Uri.parse(current.url), this, MainActivity.class);
                android.content.pm.ShortcutInfo info = new android.content.pm.ShortcutInfo.Builder(this,
                        "site-" + Math.abs(current.url.hashCode()))
                    .setShortLabel(current.title == null ? hostOf(current.url) : current.title)
                    .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.mipmap.ic_launcher))
                    .setIntent(target).build();
                sm.requestPinShortcut(info, null);
            } else toast("Home screen shortcuts not supported by launcher");
        } catch (Exception e) { toast("Could not add shortcut"); }
    }
    void savePageOffline() {
        if (current == null || current.web == null) return;
        File dir = new File(getFilesDir(), "offline");
        dir.mkdirs();
        String name = "page-" + System.currentTimeMillis() + ".mht";
        File f = new File(dir, name);
        String title = current.title, url = current.url;
        current.web.saveWebArchive(f.getAbsolutePath(), false, path -> {
            if (path != null) { store.addOffline(title, url, path); toast("Saved for offline reading"); }
            else toast("Save failed");
        });
    }
    void screenshotPage() {
        if (current == null || current.web == null) return;
        captureThumb(current);
        try {
            Bitmap b = Bitmap.createBitmap(current.web.getWidth(), current.web.getHeight(), Bitmap.Config.ARGB_8888);
            current.web.draw(new Canvas(b));
            String name = "operrmini-" + System.currentTimeMillis() + ".png";
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/OperrMini");
            Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            OutputStream os = getContentResolver().openOutputStream(uri);
            b.compress(Bitmap.CompressFormat.PNG, 100, os); os.close();
            toast("Screenshot saved to Pictures/OperrMini");
        } catch (Exception e) { toast("Screenshot failed"); }
    }
    void showPageQr(String url) {
        try {
            BitMatrix m = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 640, 640);
            Bitmap b = Bitmap.createBitmap(640, 640, Bitmap.Config.RGB_565);
            for (int x = 0; x < 640; x++) for (int y = 0; y < 640; y++)
                b.setPixel(x, y, m.get(x, y) ? Color.BLACK : Color.WHITE);
            ImageView img = new ImageView(this);
            img.setImageBitmap(b);
            new AlertDialog.Builder(this).setTitle("Page QR code").setView(img)
                .setMessage(url).setPositiveButton("Share link", (d, w) -> shareText(url))
                .setNegativeButton("Close", null).show();
        } catch (Exception e) { toast("QR generation failed"); }
    }
    void readerMode() {
        if (current == null || current.web == null) return;
        current.web.evaluateJavascript(
            "(function(){var t=document.title;var ps=[].slice.call(document.querySelectorAll('p'))"
            + ".map(function(p){return p.innerText}).filter(function(s){return s.length>60});"
            + "return t+'\\n\\n'+ps.join('\\n\\n')})()",
            value -> {
                String text = value == null ? "" : value.replace("\\n", "\n").replace("\\\"", "\"");
                if (text.length() > 2 && text.startsWith("\"")) text = text.substring(1, text.length() - 1);
                LinearLayout page = col();
                page.setBackgroundColor(BG);
                page.setPadding(dp(22), dp(20), dp(22), dp(20));
                page.addView(tv("📖 Reader Mode", 15, ACCENT, true));
                TextView body = tv(text.length() < 120 ? "No readable article text found on this page." : text, 17, TEXT, false);
                body.setLineSpacing(dp(6), 1.15f);
                body.setPadding(0, dp(14), 0, 0);
                body.setTextIsSelectable(true);
                page.addView(body);
                Button back = new Button(this);
                back.setText("Back to page");
                back.setTextColor(Color.WHITE); back.setBackground(round(ACCENT, 24));
                back.setOnClickListener(v -> showWeb());
                page.addView(back);
                setScreen(scrollOf(page));
            });
    }
    void printPage() {
        if (current == null || current.web == null) return;
        PrintManager pm = (PrintManager) getSystemService(PRINT_SERVICE);
        pm.print(current.title == null ? "Operr Mini page" : current.title,
            current.web.createPrintDocumentAdapter(current.title),
            new PrintAttributes.Builder().build());
    }

    // ---------- bookmarks & history ----------
    LinearLayout listHeader(String title, Runnable back) {
        LinearLayout head = row();
        head.addView(iconView(R.drawable.ic_arrow_back, 40, TEXT, v -> back.run()));
        head.addView(tv(title, 21, TEXT, true));
        return head;
    }
    void showBookmarks(String query) {
        downloadsVisible = false;
        LinearLayout page = col();
        page.setBackgroundColor(BG);
        page.setPadding(dp(16), dp(14), dp(16), dp(16));
        LinearLayout head = listHeader("Bookmarks", this::showHome);
        View sp = new View(this); head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1));
        head.addView(iconView(R.drawable.ic_add, 40, TEXT, v -> inputDialog("Add bookmark", "Title", "", title ->
            inputDialog("Add bookmark", "URL", "https://", url -> {
                store.addBookmark(title, normalizeUrl(url), ""); showBookmarks(query);
            }))));
        head.addView(iconView(R.drawable.ic_more_vert, 40, TEXT, v -> choiceDialog("Bookmarks",
            new String[]{"Export bookmarks", "Import bookmarks"}, i -> {
                if (i == 0) exportBookmarks(); else importBookmarks();
            })));
        page.addView(head);
        EditText search = new EditText(this);
        search.setHint("Search bookmarks"); search.setHintTextColor(SUB); search.setTextColor(TEXT);
        search.setBackground(round(CARD, 24)); search.setPadding(dp(16), dp(10), dp(16), dp(10));
        search.setText(query);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
        sLp.topMargin = dp(12); sLp.bottomMargin = dp(12);
        page.addView(search, sLp);
        LinearLayout list = col();
        page.addView(list);
        Runnable fill = () -> {
            list.removeAllViews();
            List<Store.Row> rows = store.bookmarks(search.getText().toString().trim());
            if (rows.isEmpty()) list.addView(tv("No bookmarks yet. Tap ☆ in the menu on any page.", 14, SUB, false));
            String lastFolder = null;
            for (Store.Row r : rows) {
                if (r.c != null && !r.c.isEmpty() && !r.c.equals(lastFolder)) {
                    lastFolder = r.c;
                    TextView f = tv("📁 " + r.c, 14, ACCENT, true);
                    f.setPadding(0, dp(12), 0, dp(6));
                    list.addView(f);
                }
                list.addView(bookmarkRow(r, query));
            }
        };
        fill.run();
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable e) { fill.run(); }
        });
        setScreen(scrollOf(page));
    }
    View bookmarkRow(Store.Row r, String query) {
        LinearLayout card = row();
        card.setBackground(round(CARD, 16));
        card.setPadding(dp(16), dp(12), dp(8), dp(12));
        LinearLayout texts = col();
        texts.addView(tv(r.a, 15, TEXT, true));
        texts.addView(tv(r.b, 12, SUB, false));
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(iconView(R.drawable.ic_more_vert, 36, SUB, v -> choiceDialog(r.a,
            new String[]{"Open", "Edit", "Move to folder", "Copy link", "Delete"}, i -> {
                if (i == 0) openUrl(r.b);
                else if (i == 1) inputDialog("Edit bookmark", "Title", r.a, title ->
                    inputDialog("Edit bookmark", "URL", r.b, url -> {
                        store.updateBookmark(r.id, title, normalizeUrl(url), r.c); showBookmarks(query);
                    }));
                else if (i == 2) inputDialog("Folder name", "Folder", r.c, folder -> {
                    store.updateBookmark(r.id, r.a, r.b, folder); showBookmarks(query);
                });
                else if (i == 3) copyText(r.b);
                else confirm("Delete bookmark", r.a, () -> { store.deleteBookmark(r.id); showBookmarks(query); });
            })));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(9);
        card.setLayoutParams(lp);
        card.setOnClickListener(v -> openUrl(r.b));
        return card;
    }
    void exportBookmarks() {
        StringBuilder sb = new StringBuilder();
        for (Store.Row r : store.bookmarks("")) sb.append(r.a).append("\t").append(r.b).append("\n");
        shareText(sb.toString());
    }
    void importBookmarks() {
        inputDialog("Import bookmarks", "Paste lines: Title<TAB>URL", "", text -> {
            int n = 0;
            for (String line : text.split("\n")) {
                String[] parts = line.split("\t|\\s+");
                for (String p : parts) if (p.startsWith("http")) {
                    store.addBookmark(hostOf(p), p, "Imported"); n++;
                }
            }
            toast("Imported " + n + " bookmarks");
            showBookmarks("");
        });
    }
    void showHistory(String query) {
        downloadsVisible = false;
        LinearLayout page = col();
        page.setBackgroundColor(BG);
        page.setPadding(dp(16), dp(14), dp(16), dp(16));
        LinearLayout head = listHeader("History", this::showHome);
        View sp = new View(this); head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1));
        head.addView(iconView(R.drawable.ic_delete, 38, TEXT, v -> choiceDialog("Clear browsing data",
            new String[]{"Last hour", "Today", "All history", "Cache", "Cookies"}, i -> {
                long now = System.currentTimeMillis();
                if (i == 0) store.clearHistorySince(now - 3600_000);
                else if (i == 1) {
                    java.util.Calendar cal = java.util.Calendar.getInstance();
                    cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0);
                    store.clearHistorySince(cal.getTimeInMillis());
                } else if (i == 2) store.clearHistorySince(0);
                else if (i == 3) { for (Tab t : tabs) if (t.web != null) t.web.clearCache(true); toast("Cache cleared"); }
                else { CookieManager.getInstance().removeAllCookies(null); toast("Cookies cleared"); }
                if (i <= 2) { toast("History cleared"); showHistory(query); }
            })));
        page.addView(head);
        EditText search = new EditText(this);
        search.setHint("Search history"); search.setHintTextColor(SUB); search.setTextColor(TEXT);
        search.setBackground(round(CARD, 24)); search.setPadding(dp(16), dp(10), dp(16), dp(10));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
        sLp.topMargin = dp(12); sLp.bottomMargin = dp(12);
        page.addView(search, sLp);
        LinearLayout list = col();
        page.addView(list);
        Runnable fill = () -> {
            list.removeAllViews();
            List<Store.Row> rows = store.history(search.getText().toString().trim());
            if (rows.isEmpty()) list.addView(tv("No history yet.", 14, SUB, false));
            String lastDay = "";
            SimpleDateFormat dayFmt = new SimpleDateFormat("EEEE, d MMM", Locale.getDefault());
            SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
            long todayStart = System.currentTimeMillis() - (System.currentTimeMillis() % 86400_000L);
            for (Store.Row r : rows) {
                String day = r.ts >= todayStart ? "Today" : dayFmt.format(new Date(r.ts));
                if (!day.equals(lastDay)) {
                    lastDay = day;
                    TextView d = tv(day, 14, ACCENT, true);
                    d.setPadding(0, dp(14), 0, dp(6));
                    list.addView(d);
                }
                LinearLayout card = row();
                card.setBackground(round(CARD, 16));
                card.setPadding(dp(16), dp(11), dp(8), dp(11));
                LinearLayout texts = col();
                TextView t = tv(r.a, 15, TEXT, true); t.setSingleLine(true);
                texts.addView(t);
                texts.addView(tv(hostOf(r.b) + "  •  " + timeFmt.format(new Date(r.ts)), 12, SUB, false));
                card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
                card.addView(iconView(R.drawable.ic_close, 32, SUB, v -> { store.deleteHistory(r.id); showHistory(search.getText().toString()); }));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.bottomMargin = dp(8);
                card.setLayoutParams(lp);
                card.setOnClickListener(v -> openUrl(r.b));
                list.addView(card);
            }
        };
        fill.run();
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable e) { fill.run(); }
        });
        // offline pages
        List<Store.Row> off = store.offline();
        if (!off.isEmpty()) {
            TextView h = tv("Saved offline pages", 16, TEXT, true);
            h.setPadding(0, dp(20), 0, dp(8));
            page.addView(h);
            for (Store.Row r : off) {
                LinearLayout card = row();
                card.setBackground(round(CARD, 16));
                card.setPadding(dp(16), dp(12), dp(8), dp(12));
                LinearLayout texts = col();
                texts.addView(tv(r.a, 15, TEXT, true));
                texts.addView(tv(r.b, 12, SUB, false));
                card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
                card.addView(iconView(R.drawable.ic_close, 32, SUB, v -> {
                    new File(r.c).delete(); store.deleteOffline(r.id); showHistory(query);
                }));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.bottomMargin = dp(8);
                card.setLayoutParams(lp);
                card.setOnClickListener(v -> openUrl("file://" + r.c));
                page.addView(card);
            }
        }
        setScreen(scrollOf(page));
    }

    // ---------- downloads ----------
    void confirmDownload(String name, String url, long length) {
        if (pref("wifiOnlyDownloads", false) && isMetered()) {
            toast("Wi-Fi only downloads is on — connect to Wi-Fi first");
            return;
        }
        String size = length > 0 ? " (" + fmtBytes(length) + ")" : "";
        if (length > 50L * 1024 * 1024 && pref("largeDownloadWarning", true)) {
            confirm("Large download" + size, name + "\nDownload anyway?", () -> startDownload(name, url));
        } else startDownload(name, url);
    }
    File downloadDir() {
        File base = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        File d = new File(base != null ? base : getFilesDir(), "OperrMini");
        if (!d.exists()) d.mkdirs();
        return d;
    }
    void startDownload(String name, String url) {
        String path;
        if (Build.VERSION.SDK_INT >= 29) {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, name);
            v.put(MediaStore.Downloads.MIME_TYPE, mimeOf(name));
            v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/OperrMini");
            v.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) { toast("Could not create download file"); return; }
            path = uri.toString();
        } else {
            File out = new File(downloadDir(), name);
            int n = 1;
            while (out.exists()) {
                int dot = name.lastIndexOf('.');
                String base = dot > 0 ? name.substring(0, dot) : name;
                String ext = dot > 0 ? name.substring(dot) : "";
                out = new File(downloadDir(), base + " (" + (n++) + ")" + ext);
            }
            path = out.getAbsolutePath();
        }
        long id = store.addDownload(name, url, path);
        Downloader dl = new Downloader(id, url, path, name);
        activeDownloads.put(id, dl);
        dl.start();
        toast("Downloading " + name + " → Download/OperrMini");
        notifyDownload(id, name, "Downloading…", 0, true);
    }
    long existingSize(String path) {
        try {
            if (path.startsWith("content://")) {
                android.database.Cursor c = getContentResolver().query(Uri.parse(path),
                    new String[]{android.provider.OpenableColumns.SIZE}, null, null, null);
                long size = 0;
                if (c != null) { if (c.moveToFirst() && !c.isNull(0)) size = c.getLong(0); c.close(); }
                return size;
            }
            File f = new File(path);
            return f.exists() ? f.length() : 0;
        } catch (Exception e) { return 0; }
    }
    OutputStream openDownloadOutput(String path, boolean append) throws Exception {
        if (path.startsWith("content://"))
            return getContentResolver().openOutputStream(Uri.parse(path), append ? "wa" : "w");
        return new FileOutputStream(new File(path), append);
    }
    void finishPending(String path) {
        if (Build.VERSION.SDK_INT >= 29 && path.startsWith("content://")) {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(MediaStore.Downloads.IS_PENDING, 0);
            try { getContentResolver().update(Uri.parse(path), v, null, null); } catch (Exception ignored) {}
        }
    }
    void notifyDownload(long id, String name, String text, int percent, boolean ongoing) {
        if (!pref("downloadNotifications", true)) return;
        Notification.Builder b = new Notification.Builder(this, "downloads")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(name).setContentText(text)
            .setOngoing(ongoing).setOnlyAlertOnce(true);
        if (ongoing) b.setProgress(100, percent, percent <= 0);
        Intent open = new Intent(this, MainActivity.class);
        b.setContentIntent(PendingIntent.getActivity(this, (int) id, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify((int) (1000 + id), b.build());
    }
    class Downloader extends Thread {
        final long id; final String url; final String path; final String name;
        volatile boolean paused, cancelled;
        volatile long done, total, speedBps;
        Downloader(long id, String url, String path, String name) {
            this.id = id; this.url = url; this.path = path; this.name = name;
        }
        @Override public void run() {
            HttpURLConnection c = null;
            try {
                long existing = existingSize(path);
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(15000); c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", "OperrMini/1.0 (Android)");
                if (existing > 0) c.setRequestProperty("Range", "bytes=" + existing + "-");
                c.connect();
                int code = c.getResponseCode();
                if (code != 200 && code != 206) throw new Exception("HTTP " + code);
                boolean append = code == 206 && existing > 0;
                if (!append) existing = 0;
                total = existing + Math.max(0, c.getContentLengthLong());
                done = existing;
                InputStream in = c.getInputStream();
                OutputStream fos = openDownloadOutput(path, append);
                byte[] buf = new byte[65536];
                int read; long lastTime = System.currentTimeMillis(); long lastDone = done;
                while ((read = in.read(buf)) != -1) {
                    while (paused && !cancelled) Thread.sleep(300);
                    if (cancelled) break;
                    fos.write(buf, 0, read);
                    done += read;
                    long now = System.currentTimeMillis();
                    if (now - lastTime >= 700) {
                        speedBps = (done - lastDone) * 1000 / Math.max(1, now - lastTime);
                        lastTime = now; lastDone = done;
                        store.updateDownload(id, total, done, paused ? "paused" : "downloading");
                        int pct = total > 0 ? (int) (done * 100 / total) : 0;
                        notifyDownload(id, name, fmtBytes(done) + " / " + fmtBytes(total) + " • " + fmtBytes(speedBps) + "/s", pct, true);
                        ui.post(() -> { if (downloadsVisible) showDownloads(currentDownloadFilter); });
                    }
                }
                fos.close(); in.close();
                if (cancelled) {
                    store.updateDownload(id, total, done, "cancelled");
                    notifyDownload(id, name, "Cancelled", 0, false);
                } else {
                    store.updateDownload(id, total > 0 ? total : done, done, "completed");
                    notifyDownload(id, name, "Download complete", 100, false);
                    finishPending(path);
                    ui.post(() -> toast("Downloaded " + name + " → Download/OperrMini"));
                }
            } catch (Exception e) {
                store.updateDownload(id, total, done, "failed");
                notifyDownload(id, name, "Failed: " + e.getMessage(), 0, false);
            } finally {
                if (c != null) c.disconnect();
                activeDownloads.remove(id);
                ui.post(() -> { if (downloadsVisible) showDownloads(currentDownloadFilter); });
            }
        }
    }
    boolean downloadsVisible;
    String currentDownloadFilter = "All";
    String fmtBytes(long b) {
        if (b < 0) return "?";
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.ROOT, "%.1f KB", b / 1024.0);
        if (b < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.2f MB", b / 1048576.0);
        return String.format(Locale.ROOT, "%.2f GB", b / 1073741824.0);
    }
    String downloadCategory(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.matches(".*\\.(jpg|jpeg|png|gif|webp|bmp|svg)$")) return "Images";
        if (n.matches(".*\\.(mp4|mkv|webm|mov|avi|mp3|m4a|wav)$")) return "Videos";
        if (n.matches(".*\\.(pdf|doc|docx|xls|xlsx|ppt|pptx|txt|epub)$")) return "Documents";
        return "Other";
    }
    void showDownloads(String filter) {
        currentDownloadFilter = filter;
        downloadsVisible = true;
        LinearLayout page = col();
        page.setBackgroundColor(BG);
        page.setPadding(dp(16), dp(14), dp(16), dp(16));
        page.addView(listHeader("Downloads", () -> { downloadsVisible = false; showHome(); }));
        String[] cats = {"All", "Downloading", "Completed", "Failed", "Images", "Videos", "Documents", "Other"};
        LinearLayout chips = row();
        for (String c : cats) {
            TextView chip = tv(c, 13, c.equals(filter) ? Color.WHITE : SUB, c.equals(filter));
            chip.setBackground(round(c.equals(filter) ? ACCENT : CARD, 20));
            chip.setPadding(dp(14), dp(7), dp(14), dp(7));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
            clp.rightMargin = dp(8); clp.topMargin = dp(12); clp.bottomMargin = dp(12);
            chip.setOnClickListener(v -> showDownloads(c));
            chips.addView(chip, clp);
        }
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false); hsv.addView(chips);
        page.addView(hsv);
        List<Store.Row> rows = store.downloads();
        int shown = 0;
        for (Store.Row r : rows) {
            String status = store.statusMap.getOrDefault(r.id, "completed");
            boolean match = filter.equals("All")
                || (filter.equals("Downloading") && (status.equals("downloading") || status.equals("paused")))
                || (filter.equals("Completed") && status.equals("completed"))
                || (filter.equals("Failed") && (status.equals("failed") || status.equals("cancelled")))
                || filter.equals(downloadCategory(r.a));
            if (!match) continue;
            shown++;
            page.addView(downloadCard(r, status));
        }
        if (shown == 0) page.addView(tv("No downloads here yet.", 14, SUB, false));
        TextView free = tv("Free space: " + fmtBytes(downloadDir().getFreeSpace()), 12, SUB, false);
        free.setPadding(0, dp(14), 0, 0);
        page.addView(free);
        setScreen(scrollOf(page));
    }
    View downloadCard(Store.Row r, String status) {
        LinearLayout card = col();
        card.setBackground(round(CARD, 18));
        card.setPadding(dp(16), dp(13), dp(16), dp(13));
        LinearLayout top = row();
        TextView icon = tv(downloadCategory(r.a).equals("Images") ? "🖼" :
            downloadCategory(r.a).equals("Videos") ? "🎬" :
            downloadCategory(r.a).equals("Documents") ? "📄" : "📦", 22, TEXT, false);
        top.addView(icon);
        LinearLayout texts = col();
        texts.setPadding(dp(12), 0, 0, 0);
        TextView name = tv(r.a, 15, TEXT, true); name.setSingleLine(true);
        texts.addView(name);
        Downloader dl = activeDownloads.get(r.id);
        long done = dl != null ? dl.done : r.n2;
        long total = dl != null && dl.total > 0 ? dl.total : r.n1;
        String info = status.equals("downloading") && dl != null
            ? fmtBytes(done) + " / " + fmtBytes(total) + " • " + fmtBytes(dl.speedBps) + "/s"
            : status + " • " + fmtBytes(total > 0 ? total : done);
        texts.addView(tv(info, 12, SUB, false));
        top.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(top);
        if (status.equals("downloading") || status.equals("paused")) {
            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax(100);
            pb.setProgress(total > 0 ? (int) (done * 100 / total) : 0);
            pb.getProgressDrawable().setColorFilter(ACCENT, android.graphics.PorterDuff.Mode.SRC_IN);
            LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(-1, dp(8));
            pbLp.topMargin = dp(10);
            card.addView(pb, pbLp);
        }
        LinearLayout actions = row();
        actions.setPadding(0, dp(10), 0, 0);
        if (status.equals("downloading") && dl != null)
            actions.addView(actionBtn("Pause", v -> { dl.paused = true; store.updateDownload(r.id, total, done, "paused"); showDownloads(currentDownloadFilter); }));
        if (status.equals("paused"))
            actions.addView(actionBtn("Resume", v -> {
                if (dl != null) { dl.paused = false; store.updateDownload(r.id, total, done, "downloading"); }
                else { Downloader nd = new Downloader(r.id, r.b, r.c, r.a); activeDownloads.put(r.id, nd); nd.start(); }
                showDownloads(currentDownloadFilter);
            }));
        if (status.equals("downloading") || status.equals("paused"))
            actions.addView(actionBtn("Cancel", v -> {
                if (dl != null) dl.cancelled = true;
                store.updateDownload(r.id, total, done, "cancelled");
                showDownloads(currentDownloadFilter);
            }));
        if (status.equals("failed") || status.equals("cancelled"))
            actions.addView(actionBtn("Retry", v -> {
                Downloader nd = new Downloader(r.id, r.b, r.c, r.a);
                activeDownloads.put(r.id, nd); nd.start();
                store.updateDownload(r.id, total, done, "downloading");
                showDownloads(currentDownloadFilter);
            }));
        if (status.equals("completed")) {
            actions.addView(actionBtn("Open", v -> openDownloadedFile(r)));
            actions.addView(actionBtn("Share", v -> shareDownloadedFile(r)));
        }
        actions.addView(actionBtn("Delete", v -> confirm("Delete download", r.a, () -> {
            if (r.c.startsWith("content://")) {
                try { getContentResolver().delete(Uri.parse(r.c), null, null); } catch (Exception ignored) {}
            } else new File(r.c).delete();
            store.deleteDownload(r.id); showDownloads(currentDownloadFilter);
        })));
        card.addView(actions);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        card.setLayoutParams(lp);
        return card;
    }
    TextView actionBtn(String label, View.OnClickListener click) {
        TextView t = tv(label, 13, ACCENT, true);
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        t.setOnClickListener(click);
        return t;
    }
    String mimeOf(String name) {
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        String mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return mime == null ? "*/*" : mime;
    }
    Uri fileUri(File f) {
        return new Uri.Builder().scheme("content").authority("com.deba.operrmini.files")
            .appendPath(f.getName()).build();
    }
    void openDownloadedFile(Store.Row r) {
        Uri uri = r.c.startsWith("content://") ? Uri.parse(r.c) : fileUri(new File(r.c));
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, mimeOf(r.a));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(i); }
        catch (Exception e) { toast("No app can open this file"); }
    }
    void shareDownloadedFile(Store.Row r) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType(mimeOf(r.a));
        i.putExtra(Intent.EXTRA_STREAM, r.c.startsWith("content://") ? Uri.parse(r.c) : fileUri(new File(r.c)));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(Intent.createChooser(i, "Share file")); }
        catch (Exception e) { toast("Share failed"); }
    }

    // ---------- dashboards ----------
    LinearLayout statCard(String title, String big, String small) {
        LinearLayout card = col();
        card.setBackground(round(CARD, 18));
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        card.addView(tv(title, 13, SUB, true));
        TextView b = tv(big, 28, TEXT, true);
        b.setPadding(0, dp(6), 0, dp(2));
        card.addView(b);
        card.addView(tv(small, 12, SUB, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);
        return card;
    }
    void showDataDashboard() {
        LinearLayout page = col();
        page.setBackgroundColor(BG);
        page.setPadding(dp(16), dp(14), dp(16), dp(16));
        page.addView(listHeader("Data Saving", this::showHome));
        long rx = TrafficStats.getUidRxBytes(android.os.Process.myUid()) - sessionStartRx;
        long tx = TrafficStats.getUidTxBytes(android.os.Process.myUid()) - sessionStartTx;
        long blockedTotal = prefs.getLong("blockedTotal", 0);
        // transparent estimate: each blocked ad/tracker request averages ~45 KB
        long estSaved = blockedTotal * 45L * 1024;
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(-1, -2);
        first.topMargin = dp(16);
        View c1 = statCard("DATA USED THIS SESSION (measured)", fmtBytes(Math.max(0, rx + tx)),
            "Downloaded " + fmtBytes(Math.max(0, rx)) + " • Uploaded " + fmtBytes(Math.max(0, tx)));
        c1.setLayoutParams(first);
        page.addView(c1);
        page.addView(statCard("ESTIMATED DATA SAVED BY BLOCKING", fmtBytes(estSaved),
            blockedTotal + " requests blocked × ~45 KB average. Estimate only — no compression proxy is used."));
        page.addView(tv("Mode", 16, TEXT, true));
        String[] modes = {"Off", "Automatic", "High"};
        for (String m : modes) {
            LinearLayout rowView = row();
            rowView.setBackground(round(CARD, 16));
            rowView.setPadding(dp(16), dp(13), dp(16), dp(13));
            rowView.addView(tv((prefS("dataMode", "Automatic").equals(m) ? "● " : "○ ") + m
                + (m.equals("High") ? " — images off, cache first" :
                   m.equals("Automatic") ? " — saves on mobile data" : " — full quality"), 15, TEXT, false),
                new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(9);
            rowView.setLayoutParams(lp);
            rowView.setOnClickListener(v -> {
                setPrefS("dataMode", m);
                for (Tab t : tabs) if (t.web != null) applyWebSettings(t.web);
                toast("Data saving: " + m);
                showDataDashboard();
            });
            page.addView(rowView);
        }
        page.addView(settingSwitch("Reduce image quality / block images in saving mode", "reduceImages", true));
        page.addView(settingSwitch("Disable video autoplay", "noAutoplay", true));
        page.addView(settingSwitch("Warn before large downloads (50 MB+)", "largeDownloadWarning", true));
        page.addView(settingSwitch("Wi-Fi only downloads", "wifiOnlyDownloads", false));
        setScreen(scrollOf(page));
    }
    void showAdDashboard() {
        LinearLayout page = col();
        page.setBackgroundColor(BG);
        page.setPadding(dp(16), dp(14), dp(16), dp(16));
        page.addView(listHeader("Ad Blocking", this::showHome));
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(-1, -2);
        first.topMargin = dp(16);
        View c1 = statCard("BLOCKED THIS SESSION", String.valueOf(blockedCount),
            "Total blocked: " + prefs.getLong("blockedTotal", 0) + " • Filter list: " + adHosts.size() + " hosts");
        c1.setLayoutParams(first);
        page.addView(c1);
        page.addView(settingSwitch("Block ads", "adblock", true));
        page.addView(settingSwitch("Block trackers (same filter list)", "trackerBlock", true));
        page.addView(settingSwitch("Block pop-ups", "blockPopups", true));
        // whitelist current site
        if (current != null && current.url != null && current.url.startsWith("http")) {
            String host = hostOf(current.url);
            page.addView(settingSwitchCustom("Allow ads on " + host, store.whitelisted(host),
                on -> store.setWhitelist(host, on)));
        }
        TextView wl = tv("Whitelisted sites", 16, TEXT, true);
        wl.setPadding(0, dp(18), 0, dp(8));
        page.addView(wl);
        List<String> hosts = store.whitelistAll();
        if (hosts.isEmpty()) page.addView(tv("None. Sites you allow will appear here.", 13, SUB, false));
        for (String h : hosts) {
            LinearLayout rowView = row();
            rowView.setBackground(round(CARD, 14));
            rowView.setPadding(dp(16), dp(11), dp(8), dp(11));
            rowView.addView(tv(h, 14, TEXT, false), new LinearLayout.LayoutParams(0, -2, 1));
            rowView.addView(iconView(R.drawable.ic_close, 32, SUB, v -> { store.setWhitelist(h, false); showAdDashboard(); }));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(8);
            rowView.setLayoutParams(lp);
            page.addView(rowView);
        }
        Button update = new Button(this);
        update.setText("Update filter list (hosts file URL)");
        update.setTextColor(Color.WHITE); update.setBackground(round(ACCENT, 24));
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(-1, dp(50));
        uLp.topMargin = dp(18);
        update.setOnClickListener(v -> inputDialog("Filter list URL", "https://…/hosts", prefS("filterUrl", ""), url -> {
            setPrefS("filterUrl", url);
            toast("Downloading filter list…");
            new Thread(() -> {
                int added = 0;
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(12000); c.setReadTimeout(20000);
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream()));
                    StringBuilder keep = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null && added < 60000) {
                        line = line.trim().toLowerCase(Locale.ROOT);
                        if (line.startsWith("#") || line.isEmpty()) continue;
                        String[] parts = line.split("\\s+");
                        String host = parts.length > 1 ? parts[1] : parts[0];
                        if (host.contains(".") && adHosts.add(host)) { keep.append(host).append("\n"); added++; }
                    }
                    setPrefS("filterHosts", keep.toString());
                    final int n = added;
                    ui.post(() -> { toast("Filter list updated: +" + n + " hosts"); showAdDashboard(); });
                } catch (Exception e) {
                    ui.post(() -> toast("Filter update failed: " + e.getMessage()));
                }
            }).start();
        }));
        page.addView(update, uLp);
        setScreen(scrollOf(page));
    }

    // ---------- settings ----------
    View settingSwitch(String label, String key, boolean def) {
        return settingSwitchCustom(label, pref(key, def), on -> {
            setPref(key, on);
            for (Tab t : tabs) if (t.web != null) applyWebSettings(t.web);
        });
    }
    int settingIcon(String label) {
        String l = label.toLowerCase(Locale.ROOT);
        if (l.contains("cookie") || l.contains("privacy") || l.contains("track") || l.contains("pop-up")) return R.drawable.ic_shield;
        if (l.contains("camera")) return R.drawable.ic_photo_camera;
        if (l.contains("microphone") || l.contains("voice")) return R.drawable.ic_mic;
        if (l.contains("location")) return R.drawable.ic_language;
        if (l.contains("download")) return R.drawable.ic_download;
        if (l.contains("theme") || l.contains("dark") || l.contains("wallpaper") || l.contains("compact")) return R.drawable.ic_dark_mode;
        if (l.contains("font") || l.contains("text") || l.contains("larger") || l.contains("contrast")) return R.drawable.ic_accessibility;
        if (l.contains("notification")) return R.drawable.ic_notifications;
        if (l.contains("language") || l.contains("translate")) return R.drawable.ic_translate;
        if (l.contains("search") || l.contains("autocomplete") || l.contains("suggestion")) return R.drawable.ic_search;
        if (l.contains("tab") || l.contains("restore") || l.contains("preview")) return R.drawable.ic_tab;
        if (l.contains("news")) return R.drawable.ic_article;
        if (l.contains("data") || l.contains("image") || l.contains("autoplay") || l.contains("video")) return R.drawable.ic_data_saver_on;
        if (l.contains("ad ") || l.contains("ads") || l.contains("block")) return R.drawable.ic_shield;
        if (l.contains("homepage") || l.contains("home")) return R.drawable.ic_home;
        if (l.contains("cache") || l.contains("clear") || l.contains("reset")) return R.drawable.ic_delete;
        if (l.contains("share")) return R.drawable.ic_share;
        if (l.contains("privacy policy") || l.contains("about") || l.contains("version")) return R.drawable.ic_info;
        return R.drawable.ic_settings;
    }
    View settingSwitchCustom(String label, boolean value, java.util.function.Consumer<Boolean> change) {
        LinearLayout rowView = row();
        rowView.setBackground(round(CARD, 16));
        rowView.setPadding(dp(12), dp(10), dp(12), dp(10));
        rowView.addView(iconView(settingIcon(label), 34, ACCENT, null));
        TextView lab = tv(label, 15, TEXT, false);
        lab.setPadding(dp(10), 0, 0, 0);
        rowView.addView(lab, new LinearLayout.LayoutParams(0, -2, 1));
        Switch sw = new Switch(this);
        sw.setChecked(value);
        sw.setOnCheckedChangeListener((b, on) -> change.accept(on));
        rowView.addView(sw);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(9);
        rowView.setLayoutParams(lp);
        return rowView;
    }
    View settingChoice(String label, String value, Runnable click) {
        LinearLayout rowView = row();
        rowView.setBackground(round(CARD, 16));
        rowView.setPadding(dp(12), dp(12), dp(16), dp(12));
        rowView.addView(iconView(settingIcon(label), 34, ACCENT, null));
        TextView lab = tv(label, 15, TEXT, false);
        lab.setPadding(dp(10), 0, 0, 0);
        rowView.addView(lab, new LinearLayout.LayoutParams(0, -2, 1));
        rowView.addView(tv(value + "  ›", 14, SUB, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(9);
        rowView.setLayoutParams(lp);
        rowView.setOnClickListener(v -> click.run());
        return rowView;
    }
    void sectionTitle(LinearLayout page, String title) {
        TextView t = tv(title.toUpperCase(Locale.ROOT), 13, ACCENT, true);
        t.setPadding(0, dp(24), 0, dp(2));
        page.addView(t);
    }
    void showSettings() { showSettingsSection(null); }
    void showSettingsSection(String focus) {
        downloadsVisible = false;
        LinearLayout page = col();
        page.setBackgroundColor(BG);
        page.setPadding(dp(16), dp(14), dp(16), dp(24));
        page.addView(listHeader("Settings", this::showHome));

        sectionTitle(page, "General");
        page.addView(settingChoice("Homepage", prefS("homepage", "Speed Dial"), () ->
            inputDialog("Homepage URL (blank = Speed Dial)", "https://…",
                prefS("homepage", "").equals("Speed Dial") ? "" : prefS("homepage", ""), v -> {
                    setPrefS("homepage", v.isEmpty() ? "Speed Dial" : normalizeUrl(v)); showSettings();
                })));
        page.addView(settingSwitch("Restore tabs on startup", "restoreSession", true));
        page.addView(settingChoice("Default browser", "Set in Android settings", () -> {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)); }
            catch (Exception e) { toast("Open Android Settings → Apps → Default apps"); }
        }));
        page.addView(settingSwitch("Search suggestions", "suggestions", true));
        page.addView(settingSwitch("Address autocomplete (history)", "autocomplete", true));

        sectionTitle(page, "Homepage");
        page.addView(settingSwitch("Show news feed", "showNews", true));
        page.addView(settingChoice("Wallpaper", prefS("wallpaper", "Navy"), () ->
            choiceDialog("Wallpaper", new String[]{"Navy", "Midnight", "Crimson", "Forest"}, i -> {
                setPrefS("wallpaper", new String[]{"Navy", "Midnight", "Crimson", "Forest"}[i]);
                toast("Wallpaper: " + prefS("wallpaper", "Navy"));
                showSettings();
            })));

        sectionTitle(page, "Search engine");
        page.addView(settingChoice("Search engine", prefS("engine", "Google"), () ->
            choiceDialog("Search engine", new String[]{"Google", "Bing", "DuckDuckGo", "Yahoo", "Custom"}, i -> {
                String e = new String[]{"Google", "Bing", "DuckDuckGo", "Yahoo", "Custom"}[i];
                setPrefS("engine", e);
                if (e.equals("Custom"))
                    inputDialog("Custom search URL (end with ?q=)", "https://…?q=", prefS("customEngine", ""), v -> {
                        setPrefS("customEngine", v); showSettings();
                    });
                else showSettings();
            })));

        sectionTitle(page, "Privacy & security");
        page.addView(settingChoice("Private browsing", "Open private tab", () -> {
            privateMode = true; newTab(true, null); showHome();
        }));
        page.addView(settingSwitch("Accept cookies", "cookies", true));
        page.addView(settingSwitch("Third-party cookies", "thirdPartyCookies", false));
        page.addView(settingSwitch("Send Do Not Track", "dnt", true));
        page.addView(settingChoice("Clear browsing data", "History / cache / cookies", () -> showHistory("")));
        page.addView(tv("Passwords are never stored by Operr Mini. Use your Android password manager for autofill.", 12, SUB, false));

        sectionTitle(page, "Ad blocking");
        page.addView(settingChoice("Ad blocking dashboard", pref("adblock", true) ? "On" : "Off", this::showAdDashboard));

        sectionTitle(page, "Data saving");
        page.addView(settingChoice("Data saving dashboard", prefS("dataMode", "Automatic"), this::showDataDashboard));

        sectionTitle(page, "Downloads");
        page.addView(settingChoice("Download location", "Download/OperrMini (file manager)", () -> showDownloads("All")));
        page.addView(settingSwitch("Download notifications", "downloadNotifications", true));
        page.addView(settingSwitch("Wi-Fi only downloads", "wifiOnlyDownloads", false));

        sectionTitle(page, "Appearance");
        page.addView(settingChoice("Theme", prefS("theme", "dark"), () ->
            choiceDialog("Theme", new String[]{"Light", "Dark", "Automatic"}, i -> {
                setPrefS("theme", new String[]{"light", "dark", "auto"}[i]);
                recreate();
            })));
        page.addView(settingChoice("Font size", prefs.getInt("fontSize", 100) + "%", () ->
            choiceDialog("Font size", new String[]{"85%", "100%", "115%", "130%", "150%"}, i -> {
                prefs.edit().putInt("fontSize", new int[]{85, 100, 115, 130, 150}[i]).apply();
                for (Tab t : tabs) if (t.web != null) applyWebSettings(t.web);
                showSettings();
            })));
        page.addView(settingSwitch("Compact mode (smaller bottom bar)", "compact", false));
        page.addView(settingChoice("Toolbar position", "Bottom (fixed)", () ->
            toast("Toolbar stays at the bottom for one-hand use")));

        sectionTitle(page, "Tabs");
        page.addView(settingSwitch("Tab previews (thumbnails)", "tabPreviews", true));
        page.addView(settingSwitch("Restore closed tabs", "restoreClosed", true));
        page.addView(tv("Background tabs are suspended automatically after 6 active tabs to save memory.", 12, SUB, false));

        sectionTitle(page, "Website settings");
        page.addView(settingSwitch("Camera permission prompts", "siteCamera", true));
        page.addView(settingSwitch("Microphone permission prompts", "siteMic", true));
        page.addView(settingSwitch("Location permission prompts", "siteLocation", true));
        page.addView(settingSwitch("JavaScript", "javascript", true));
        page.addView(settingSwitch("Block pop-ups", "blockPopups", true));
        page.addView(settingSwitch("Video autoplay with sound", "autoplay", false));
        page.addView(settingSwitch("Automatic downloads", "autoDownloads", true));

        sectionTitle(page, "Notifications");
        page.addView(settingChoice("App notifications", "Android settings", () -> {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            try { startActivity(i); } catch (Exception e) { toast("Open Android Settings → Apps → Operr Mini"); }
        }));

        sectionTitle(page, "Accessibility");
        page.addView(settingSwitch("Larger controls", "largeControls", false));
        page.addView(settingSwitch("High contrast text", "highContrast", false));
        page.addView(tv("Screen readers (TalkBack) work with all Operr Mini screens and web content.", 12, SUB, false));

        sectionTitle(page, "Languages");
        page.addView(settingChoice("Translate pages to", prefS("translateLang", "bn"), () ->
            choiceDialog("Translate to", new String[]{"Bangla (bn)", "English (en)", "Hindi (hi)", "Arabic (ar)", "Spanish (es)"}, i -> {
                setPrefS("translateLang", new String[]{"bn", "en", "hi", "ar", "es"}[i]);
                showSettings();
            })));

        sectionTitle(page, "Advanced");
        page.addView(settingChoice("Clear cache", "", () -> {
            for (Tab t : tabs) if (t.web != null) t.web.clearCache(true);
            toast("Cache cleared");
        }));
        page.addView(settingChoice("Clear cookies", "", () -> {
            CookieManager.getInstance().removeAllCookies(null);
            toast("Cookies cleared");
        }));
        page.addView(settingChoice("WebView version", webViewVersion(), () -> {}));
        page.addView(settingChoice("Reset browser", "Deletes settings, history, bookmarks", () ->
            confirm("Reset Operr Mini?", "All settings, history and bookmarks will be deleted. Downloads stay on disk.", () -> {
                prefs.edit().clear().apply();
                store.clearHistorySince(0);
                for (Store.Row r : store.bookmarks("")) store.deleteBookmark(r.id);
                CookieManager.getInstance().removeAllCookies(null);
                toast("Browser reset");
                recreate();
            })));

        sectionTitle(page, "About");
        LinearLayout about = col();
        about.setBackground(round(CARD, 18));
        about.setPadding(dp(18), dp(16), dp(18), dp(16));
        about.addView(tv("O  Operr Mini", 20, TEXT, true));
        about.addView(tv("Version 1.0 • Fast, light, private browsing.\nBuilt on Android WebView (Chromium).", 13, SUB, false));
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(-1, -2);
        abLp.topMargin = dp(10);
        about.setLayoutParams(abLp);
        about.setOnLongClickListener(v -> {
            new AlertDialog.Builder(this).setTitle("Diagnostics")
                .setMessage("Ads init: " + adsInit + "\nTest mode: " + pref("adsTestMode", false)
                    + "\nLast ad error: " + lastAdError)
                .setPositiveButton("Show ad now", (d, w) -> showRewardedAd())
                .setNeutralButton(pref("adsTestMode", false) ? "Test mode OFF" : "Test mode ON", (d, w) -> {
                    setPref("adsTestMode", !pref("adsTestMode", false));
                    toast("Restart app to apply");
                })
                .setNegativeButton("Close", null).show();
            return true;
        });
        page.addView(about);
        page.addView(settingChoice("Privacy policy", "", () -> openUrl("file:///android_asset/privacy.html")));
        page.addView(settingChoice("Share Operr Mini", "", () ->
            shareText("Operr Mini — fast, light browser with ad blocking and data saving.")));
        setScreen(scrollOf(page));
        if (focus != null) toast(focus);
    }
    String webViewVersion() {
        try {
            android.content.pm.PackageInfo pi = android.webkit.WebView.getCurrentWebViewPackage();
            return pi != null ? pi.versionName : "unknown";
        } catch (Exception e) { return "unknown"; }
    }

    // ---------- CleanAds rewarded ----------
    void scheduleNextAd() {
        long gap = AD_GAPS_MS[Math.min(adStep, AD_GAPS_MS.length - 1)];
        ui.postDelayed(adRunnable, gap);
    }
    void showRewardedAd() {
        if (!adsInit || adShowing || isFinishing() || customVideoView != null) {
            ui.postDelayed(adRunnable, 60_000); // retry in 1 min, schedule step unchanged
            return;
        }
        if (!activityResumed) {
            ui.postDelayed(adRunnable, 30_000); // wait until user is back in the app
            return;
        }
        adShowing = true;
        adStep++;
        try {
            CleanAds.showRewarded(this, REWARDED_ID, new CleanAdsListener() {
                @Override public void onShown() {}
                @Override public void onRewarded() { adDone(); }
                @Override public void onClosed() { adDone(); }
                @Override public void onFailed(String reason) {
                    lastAdError = String.valueOf(reason).replaceAll("pl_[A-Za-z0-9_-]+", "[placement]");
                    adDone();
                }
            });
        } catch (Exception e) { adDone(); }
        // safety: if no callback ever arrives, release after 90s and keep schedule
        ui.postDelayed(() -> { if (adShowing) adDone(); }, 90_000);
    }
    void adDone() {
        if (!adShowing) return;
        adShowing = false;
        scheduleNextAd();
    }

    // ---------- activity results ----------
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 51) {
            if (fileCallback != null) {
                Uri[] result = null;
                if (resultCode == RESULT_OK && data != null) {
                    if (data.getClipData() != null) {
                        int n = data.getClipData().getItemCount();
                        result = new Uri[n];
                        for (int i = 0; i < n; i++) result[i] = data.getClipData().getItemAt(i).getUri();
                    } else if (data.getData() != null) result = new Uri[]{data.getData()};
                }
                fileCallback.onReceiveValue(result);
                fileCallback = null;
            }
        } else if (requestCode == 41 && resultCode == RESULT_OK && data != null) {
            List<String> matches = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (matches != null && !matches.isEmpty()) openInput(matches.get(0));
        } else if (requestCode == 43 && resultCode == RESULT_OK) {
            Bitmap bmp = null;
            try {
                if (qrPhotoUri != null) {
                    InputStream in = getContentResolver().openInputStream(qrPhotoUri);
                    bmp = BitmapFactory.decodeStream(in);
                    if (in != null) in.close();
                    getContentResolver().delete(qrPhotoUri, null, null);
                }
            } catch (Exception ignored) {}
            if (bmp == null && data != null && data.getExtras() != null
                    && data.getExtras().get("data") instanceof Bitmap)
                bmp = (Bitmap) data.getExtras().get("data");
            if (bmp != null) {
                int max = 1400;
                if (bmp.getWidth() > max)
                    bmp = Bitmap.createScaledBitmap(bmp, max, bmp.getHeight() * max / bmp.getWidth(), true);
                decodeQr(bmp);
            } else toast("No photo captured");
        }
    }
    void decodeQr(Bitmap bmp) {
        new Thread(() -> {
            String text = null;
            try {
                int w = bmp.getWidth(), h = bmp.getHeight();
                int[] pixels = new int[w * h];
                bmp.getPixels(pixels, 0, w, 0, 0, w, h);
                RGBLuminanceSource src = new RGBLuminanceSource(w, h, pixels);
                Result r = new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(src)));
                text = r.getText();
            } catch (Exception ignored) {}
            final String result = text;
            ui.post(() -> {
                if (result == null) toast("No QR code found — try again, closer and steady");
                else if (result.startsWith("http")) openUrl(result);
                else new AlertDialog.Builder(this).setTitle("QR code").setMessage(result)
                    .setPositiveButton("Search", (d, w) -> openInput(result))
                    .setNegativeButton("Copy", (d, w) -> copyText(result)).show();
            });
        }).start();
    }
}
