package com.linkrouter.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * "New folder" for the sidebar card. It floats over the video app, creates the folder, adds it to the synced list and
 * (when opened from the sidebar card) goes on to download into it.
 */
public class NewFolderActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        Ui.init(this);
        setTheme(Ui.light ? R.style.DialogActivityLight : R.style.DialogActivity);
        super.onCreate(b);
        final boolean audio = getIntent().getBooleanExtra("audio", false);
        final boolean grab = getIntent().getBooleanExtra("grab", false);
        setFinishOnTouchOutside(true);
        getWindow().setLayout(Ui.dp(this, 300), ViewGroup.LayoutParams.WRAP_CONTENT);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);

        LinearLayout box = Ui.vbox(this);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 16));
        box.addView(Ui.text(this, audio ? "New music folder" : "New video folder", 18, Ui.TEXT, true));
        final EditText e = Ui.edit(this, "Folder name", "", false);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
        box.addView(e, Ui.wrapW(this, 12));
        LinearLayout row = Ui.hbox(this);
        row.setGravity(Gravity.END);
        TextView cancel = Ui.pill(this, "Cancel", false, v -> finish());
        TextView ok = Ui.pill(this, grab ? "Create & download" : "Create", true, v -> {
            String name = Folders.clean(e.getText().toString());
            if (name.isEmpty()) { Ui.toast(this, "Type a folder name"); return; }
            name = Folders.add(this, audio, name);
            finish();
            if (grab && name != null) LinkAccessibilityService.grabInto(name);
        });
        row.addView(cancel);
        row.addView(ok, Ui.lp(this, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0, 0, 0));
        box.addView(row, Ui.wrapW(this, 14));
        setContentView(box);
        e.setOnEditorActionListener((tv, action, ev) -> { ok.performClick(); return true; });
        Ui.showKeyboard(e);
    }
}
