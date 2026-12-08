package com.linkrouter.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

/** Edit the folder list (rename, delete, re-order). "+ New folder" is the LAST row of the list, not a button that is always there. */
final class FolderEditor {
    private FolderEditor() { }

    interface Done { void done(String text); }

    /** A small "type a name" window. */
    static void prompt(Context c, String title, String initial, String okLabel, final Done cb) {
        final EditText e = Ui.edit(c, "Folder name", initial, false);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
        LinearLayout body = Ui.dialogBody(c);
        body.addView(e, Ui.wrapW(c, 6));
        final AlertDialog d = Ui.dialog(c).setTitle(title).setView(body)
                .setPositiveButton(okLabel, null).setNegativeButton("Cancel", null).create();
        d.setOnShowListener(x -> {
            Ui.showKeyboard(e);
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String t = Folders.clean(e.getText().toString());
                if (t.isEmpty()) { Ui.toast(c, "Type a folder name"); return; }
                d.dismiss();
                cb.done(t);
            });
        });
        e.setOnEditorActionListener((tv, action, ev) -> { d.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); return true; });
        d.show();
    }

    static void show(final Activity a, final boolean audio, final Runnable onChange) {
        final LinearLayout list = Ui.vbox(a);
        final ScrollView sv = new ScrollView(a);
        sv.addView(list);
        LinearLayout body = Ui.vbox(a);
        body.setPadding(Ui.dp(a, 16), Ui.dp(a, 4), Ui.dp(a, 16), 0);
        body.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(Ui.text(a, Sync.signedIn(a) ? "The same list is on your PC. Changes sync by themselves."
                : "Sign in under Settings > Sync to share this list with your PC.", 12, Ui.MUTED, false), Ui.wrapW(a, 10));
        final AlertDialog d = Ui.dialog(a).setTitle(audio ? "Music folders" : "Video folders").setView(body)
                .setPositiveButton("Done", null).create();
        d.setOnDismissListener(x -> { if (onChange != null) onChange.run(); });
        final Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            List<String> names = Folders.get(a, audio);
            for (final String n : names) {
                LinearLayout row = Ui.hbox(a);
                row.setPadding(Ui.dp(a, 4), Ui.dp(a, 2), Ui.dp(a, 2), Ui.dp(a, 2));
                TextView name = Ui.oneLine(Ui.text(a, n, 16, Ui.TEXT, false));
                name.setPadding(0, Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12));
                name.setOnClickListener(v -> prompt(a, "Rename folder", n, "Rename", t -> {
                    if (!Folders.rename(a, audio, n, t)) Ui.toast(a, "That name is already used");
                    fill[0].run();
                }));
                row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(icon(a, "\u2191", v -> { Folders.move(a, audio, n, -1); fill[0].run(); }));
                row.addView(icon(a, "\u2193", v -> { Folders.move(a, audio, n, 1); fill[0].run(); }));
                row.addView(icon(a, "\u00D7", v -> { Folders.remove(a, audio, n); fill[0].run(); }));
                list.addView(row);
                list.addView(Ui.divider(a));
            }
            // "+ New folder" is the last row of the list
            TextView add = Ui.text(a, "+ New folder", 15, Ui.SOFT, true);
            add.setPadding(Ui.dp(a, 4), Ui.dp(a, 14), 0, Ui.dp(a, 14));
            add.setOnClickListener(v -> prompt(a, "New folder", "", "Create", t -> { Folders.add(a, audio, t); fill[0].run(); }));
            list.addView(add);
        };
        fill[0].run();
        d.show();
    }

    private static TextView icon(Context c, String glyph, View.OnClickListener l) {
        TextView t = Ui.text(c, glyph, 20, Ui.MUTED, true);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(Ui.dp(c, 44));
        t.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
        t.setOnClickListener(l);
        return t;
    }
}
