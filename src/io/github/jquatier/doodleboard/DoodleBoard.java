// SPDX-License-Identifier: Apache-2.0
package io.github.jquatier.doodleboard;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import me.jxl.kiosk.plugins.KioskPlugin;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * Doodle Board: a dashboard card to draw notes on with a finger.
 *
 * <p>The card is one texture that draws the canvas and its tools and takes the touches. The notes are kept on this
 * kiosk, in the plugin's own storage, and every Doodle Board card on it shows the same notes.
 */
public final class DoodleBoard implements KioskPlugin, Notes.Listener {
    private Notes notes;
    private PluginHost host;
    private ScheduledExecutorService clock;
    private String published;

    @Override public void start(PluginHost host, Map<String, Object> settings) {
        Notes store;
        try {
            store = new Notes(new File(host.dataDirectory(), "notes"));
        } catch (RuntimeException noStorage) {
            store = new Notes(null);
            try { host.status("Notes cannot be saved on this kiosk: " + noStorage.getMessage(), true); } catch (RuntimeException ignored) { }
        }
        notes = store;
        final Notes shared = store;
        host.publishCardRenderer("board", (surface, args) -> new BoardCard(shared, surface, args));
        this.host = host;
        store.addListener(this);
        publish();
        // "3m" becomes "4m", and a time becomes a date at midnight, with nobody drawing. Published only when it reads differently.
        clock = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "doodle-board-clock");
            thread.setDaemon(true);
            return thread;
        });
        clock.scheduleWithFixedDelay(this::publish, 20, 20, TimeUnit.SECONDS);
    }

    @Override public void configure(Map<String, Object> settings) { }
    @Override public void execute(String command, Map<String, Object> arguments) { }
    @Override public void onEvent(String event, Map<String, Object> payload) { }

    @Override public void onNotesChanged() { publish(); }

    /** What a peek's template shows over the note: when it was last drawn on, as a time and as how long ago. */
    private synchronized void publish() {
        Notes store = notes;
        PluginHost to = host;
        if (store == null || to == null) return;
        boolean unseen = store.unseen();
        long at = store.changedAt();
        long now = System.currentTimeMillis();
        String updated = at > 0 ? BoardCard.when(at, now) : "";
        String ago = at > 0 ? BoardCard.ago(at, now) : "";
        String state = unseen + " " + updated + " " + ago;
        if (state.equals(published)) return;
        Map<String, Object> data = new HashMap<>();
        data.put("unseen", unseen);
        data.put("updated", updated);
        data.put("ago", ago);
        try {
            to.publishCardData("doodle", data);
            published = state;
        } catch (RuntimeException later) {
            // Too many changes in a second, or a release without card data: the next change publishes again.
        }
    }

    @Override public void stop() {
        if (clock != null) clock.shutdownNow();
        clock = null;
        host = null;
        if (notes != null) notes.removeListener(this);
        if (notes != null) notes.close();
        notes = null;
    }
}
