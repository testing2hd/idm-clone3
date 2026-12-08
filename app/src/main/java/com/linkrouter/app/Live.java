package com.linkrouter.app;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The downloads that are running or waiting right now (the main screen shows them with a progress bar). */
final class Live {
    private Live() { }

    static final class Item {
        final String url, folder;
        volatile String title = "";
        volatile int pct = -1;
        volatile boolean running, cancel;

        Item(String url, String folder) {
            this.url = url;
            this.folder = folder == null ? "" : folder;
        }
    }

    private static final List<Item> ITEMS = new CopyOnWriteArrayList<>();

    static Item add(String url, String folder) {
        Item i = new Item(url, folder);
        ITEMS.add(i);
        return i;
    }

    static void remove(Item i) { ITEMS.remove(i); }

    static List<Item> all() { return new ArrayList<>(ITEMS); }

    /** Stops a running download, or drops a waiting one before it starts. */
    static void cancel(Item i) {
        i.cancel = true;
        if (i.running) Downloader.cancel();
        else ITEMS.remove(i);
    }
}
