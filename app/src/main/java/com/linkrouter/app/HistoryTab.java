package com.linkrouter.app;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.json.JSONArray;

/** All videos from the phone and the PC. One row per video, with filters and sorting. */
final class HistoryTab implements Tab {
    private static final String[] SORTS = {"Newest first", "Oldest first", "Name A-Z", "Name Z-A", "Saved on"};
    private final MainActivity a;
    private final ScrollView scroll;
    private final LinearLayout col, filterBox, listBox;
    private int filter = 0, sort = 0, shown = 25;
    private String sig = "";

    HistoryTab(MainActivity act) {
        a = act;
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        col = Ui.vbox(a);
        col.setPadding(Ui.dp(a, 14), Ui.dp(a, 4), Ui.dp(a, 14), Ui.dp(a, 24));
        scroll.addView(col);
        filterBox = Ui.vbox(a);
        col.addView(filterBox);
        listBox = Ui.card(a);
        col.addView(listBox);
    }

    @Override public View view() { return scroll; }

    @Override public void shown() { sig = ""; }

    @Override
    public void refresh() {
        JSONArray all = Downloader.visibleHistory(a, 400);
        List<Rows.Group> groups = Rows.groups(all);
        StringBuilder sb = new StringBuilder("" + filter + sort + shown + Live.all().size());
        for (Rows.Group g : groups) sb.append(g.key).append(g.state).append(g.hereDone).append(g.savedOn).append(g.time);
        if (sb.toString().equals(sig)) return;
        sig = sb.toString();

        filterBox.removeAllViews();
        filterBox.addView(Ui.segmented(a, new String[]{"All", "Saved", "Not here", "Failed"}, filter, i -> { filter = i; shown = 25; sig = ""; refresh(); }), Ui.wrapW(a, 4));
        TextView sortBtn = Ui.link(a, "Sort: " + SORTS[sort] + "  \u25BE", v ->
                Ui.dialog(a).setTitle("Sort by").setSingleChoiceItems(SORTS, sort, (dlg, which) -> { sort = which; dlg.dismiss(); sig = ""; refresh(); }).show());
        filterBox.addView(sortBtn, Ui.lp(a, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 6));

        List<Rows.Group> rows = new ArrayList<>();
        for (Rows.Group g : groups) {
            boolean ok = filter == 0
                    || (filter == 1 && "done".equals(g.state))
                    || (filter == 2 && "done".equals(g.state) && !g.hereDone)
                    || (filter == 3 && "failed".equals(g.state));
            if (ok) rows.add(g);
        }
        Comparator<Rows.Group> cmp;
        switch (sort) {
            case 1: cmp = (x, y) -> Long.compare(x.time, y.time); break;
            case 2: cmp = (x, y) -> x.title.compareToIgnoreCase(y.title); break;
            case 3: cmp = (x, y) -> y.title.compareToIgnoreCase(x.title); break;
            case 4: cmp = (x, y) -> android.text.TextUtils.join(",", x.savedOn).compareToIgnoreCase(android.text.TextUtils.join(",", y.savedOn)); break;
            default: cmp = (x, y) -> Long.compare(y.time, x.time);
        }
        Collections.sort(rows, cmp);

        listBox.removeAllViews();
        if (rows.isEmpty()) {
            listBox.addView(Ui.text(a, "Nothing here yet.", 14, Ui.MUTED, false));
            return;
        }
        for (int i = 0; i < rows.size() && i < shown; i++) {
            if (i > 0) listBox.addView(Ui.divider(a));
            listBox.addView(Rows.group(a, rows.get(i), true, () -> { sig = ""; refresh(); }));
        }
        if (rows.size() > shown) listBox.addView(Ui.link(a, "Show more (" + (rows.size() - shown) + ")", v -> { shown += 25; sig = ""; refresh(); }));
    }
}
