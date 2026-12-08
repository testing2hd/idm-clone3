package com.linkrouter.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The app: a header, one of three screens (Home / History / Settings) and a bottom bar. Everything is drawn in code, no WebView. */
public class MainActivity extends Activity {
    private static final int REQ_TREE = 41;
    private final Handler h = new Handler(Looper.getMainLooper());
    private FrameLayout content;
    private TextView syncPill;
    private final TextView[] navLabels = new TextView[3];
    private final Tab[] tabs = new Tab[3];
    private int cur = -1, ticks = 0;
    private boolean treeAudio;
    private Runnable afterTree;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            try {
                if (cur >= 0) tabs[cur].refresh();
                paintSync();
                if (++ticks % 15 == 0) Sync.syncAsync(MainActivity.this);       // pull what the PC did, about every 15 s
            } catch (Throwable ignored) { }
            h.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        Ui.init(this);
        setTheme(Ui.light ? R.style.AppThemeLight : R.style.AppTheme);
        super.onCreate(b);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Ui.BG));

        LinearLayout root = Ui.vbox(this);
        root.setBackgroundColor(Ui.BG);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
        root.addView(buildHeader());
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(buildNav());
        setContentView(root);

        WindowInsetsController ic = getWindow().getInsetsController();
        if (ic != null) {
            int bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            ic.setSystemBarsAppearance(Ui.light ? bars : 0, bars);      // dark icons on the light theme, light icons on the dark one
        }

        tabs[0] = new HomeTab(this);
        tabs[1] = new HistoryTab(this);
        tabs[2] = new SettingsTab(this);
        showTab(0);

        UpdateJob.schedule(this);
        new Thread(() -> { try { Downloader.ensureInit(this); } catch (Throwable ignored) { } }).start();
    }

    // ---------------------------------------------------------------- chrome

    private View buildHeader() {
        LinearLayout hd = Ui.hbox(this);
        hd.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 8));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        hd.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        TextView title = Ui.text(this, getString(R.string.app_name), 21, Ui.TEXT, true);
        title.setPadding(Ui.dp(this, 12), 0, 0, 0);
        hd.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        syncPill = Ui.text(this, "Sync off", 12, Ui.MUTED, true);
        syncPill.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        syncPill.setBackground(Ui.rounded(this, Ui.PANEL, 16));
        syncPill.setCompoundDrawablePadding(Ui.dp(this, 6));
        syncPill.setOnClickListener(v -> { showTab(2); ((SettingsTab) tabs[2]).openSync(); });
        hd.addView(syncPill);
        return hd;
    }

    private View buildNav() {
        LinearLayout nav = Ui.hbox(this);
        nav.setBackgroundColor(Ui.PANEL);
        nav.setElevation(Ui.dp(this, 6));
        nav.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        String[] names = {"Home", "History", "Settings"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = Ui.text(this, names[i], 12, Ui.MUTED, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            t.setCompoundDrawablePadding(Ui.dp(this, 2));
            t.setOnClickListener(v -> showTab(idx));
            navLabels[i] = t;
            nav.addView(t, Ui.lp(this, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 3, 0, 3, 0));
            ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1f;
        }
        return nav;
    }

    void showTab(int i) {
        if (i == cur) { tabs[i].shown(); return; }
        cur = i;
        content.removeAllViews();
        content.addView(tabs[i].view(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        for (int k = 0; k < 3; k++) {
            boolean on = k == i;
            int col = on ? Ui.PURPLE : Ui.MUTED;
            navLabels[k].setTextColor(col);
            int res = k == 0 ? R.drawable.ic_home : k == 1 ? R.drawable.ic_history : R.drawable.ic_settings;
            android.graphics.drawable.Drawable d = Ui.icon(this, res, col);
            int sz = Ui.dp(this, 24);
            d.setBounds(0, 0, sz, sz);
            navLabels[k].setCompoundDrawables(null, d, null, null);
            navLabels[k].setBackground(on ? Ui.rounded(this, Ui.SEL, 14) : null);
        }
        tabs[i].shown();
        tabs[i].refresh();
    }

    private void paintSync() {
        boolean on = Sync.signedIn(this);
        boolean bad = Sync.message(this).startsWith("Sync problem");
        syncPill.setText(!on ? "Sync off" : bad ? "Sync problem" : "Synced");
        syncPill.setTextColor(!on ? Ui.MUTED : bad ? Ui.WARN : Ui.OK);
    }

    // ---------------------------------------------------------------- lifecycle

    /** Called after the colour choice changed: draws everything again with the new colours. */
    void applyTheme() { recreate(); }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration cfg) {
        super.onConfigurationChanged(cfg);
        String t = getSharedPreferences("ui", 0).getString("theme", "light");
        if ("auto".equals(t)) recreate();                  // the phone switched between light and dark
    }

    @Override
    protected void onResume() {
        super.onResume();
        h.removeCallbacks(tick);
        h.post(tick);
        Sync.syncAsync(this);
        if (cur >= 0) tabs[cur].shown();
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
    }

    @Override
    public void onBackPressed() {
        if (cur != 0) showTab(0);
        else super.onBackPressed();
    }

    // ---------------------------------------------------------------- picking a folder on the phone (any folder, e.g. "Videos")

    /** Lets the user choose any folder for videos or music; after.run() is called when one was chosen. */
    void pickTree(boolean audio, Runnable after) {
        treeAudio = audio;
        afterTree = after;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try { startActivityForResult(i, REQ_TREE); } catch (Throwable t) { Ui.toast(this, "No folder picker on this phone"); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_TREE || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri tree = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            String id = DocumentsContract.getTreeDocumentId(tree);                 // e.g. primary:Videos
            String label = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
            if (label.isEmpty()) label = "Internal storage";
            Config.setDl(this, treeAudio ? "audioTree" : "videoTree", tree.toString());
            Config.setDl(this, treeAudio ? "audioTreeName" : "videoTreeName", label);
        } catch (Throwable t) { Ui.toast(this, "Could not use that folder"); }
        if (afterTree != null) afterTree.run();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (cur >= 0) tabs[cur].refresh();
    }
}
