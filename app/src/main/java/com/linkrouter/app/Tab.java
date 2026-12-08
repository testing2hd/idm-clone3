package com.linkrouter.app;

import android.view.View;

/** One of the three screens (Home, History, Settings). */
interface Tab {
    View view();

    /** Called about once a second while the screen is visible: repaint only what changed. */
    void refresh();

    /** Called when the screen is brought to the front or the app returns from the background. */
    void shown();
}
