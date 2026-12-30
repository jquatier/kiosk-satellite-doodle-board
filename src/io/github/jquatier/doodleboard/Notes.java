// SPDX-License-Identifier: Apache-2.0
package io.github.jquatier.doodleboard;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * The notes of this kiosk: each a list of strokes, kept as one small text file in the plugin's own storage.
 *
 * <p>A stroke's points are in page units: 0 to 1 across a page that every card fits inside itself, so a drawing has
 * the same shape on every card. A point may lie a little outside the page, where a card is wider or taller than it.
 * Every stroke has its own ID and every note a revision, so that notes could one day be merged between kiosks.
 */
final class Notes {
    static final int MAX_NOTES = 50;
    static final int MAX_STROKES = 4000;
    static final int MAX_POINTS = 6000;
    /** How far outside the page a point may lie. */
    static final float REACH = 1.5f;
    private static final int GRID = 4000;
    private static final String HEADER = "doodle-board 1";

    /** One line. {@code pen} is an index into the card's pens and {@code width} into its line widths. */
    static final class Stroke {
        final String id;
        final int pen;
        final int width;
        final float[] points;

        Stroke(String id, int pen, int width, float[] points) {
            this.id = id;
            this.pen = pen;
            this.width = width;
            this.points = points;
        }
    }

    private static final class Note {
        final String id;
        long revision;
        final List<Stroke> strokes = new ArrayList<>();
        Note(String id) { this.id = id; }
    }

    interface Listener {
        /** Notes or their strokes changed. May come from any thread. */
        void onNotesChanged();
    }

    private final File directory;
    private final List<Note> notes = new ArrayList<>();
    private final List<Listener> listeners = new ArrayList<>();
    private final ExecutorService writer;
    private long counter;
    private long changedAt, seenAt;
    private String changedNote = "";

    /** @param directory where the notes are kept, or null to keep them in memory only. */
    Notes(File directory) {
        this.directory = directory;
        writer = directory == null ? null : Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "doodle-board-notes");
            thread.setDaemon(true);
            return thread;
        });
        if (directory != null) { load(); loadState(); }
        if (notes.isEmpty()) notes.add(new Note(newId()));
    }

    synchronized void addListener(Listener listener) { listeners.add(listener); }
    synchronized void removeListener(Listener listener) { listeners.remove(listener); }

    /** The notes' IDs, oldest first. There is always at least one. */
    synchronized List<String> ids() {
        List<String> ids = new ArrayList<>(notes.size());
        for (Note note : notes) ids.add(note.id);
        return ids;
    }

    synchronized List<Stroke> strokes(String id) {
        Note note = find(id);
        return note == null ? Collections.<Stroke>emptyList() : new ArrayList<>(note.strokes);
    }

    /** Changes with every edit of the note: what a card compares to know its picture is stale. */
    synchronized long revision(String id) {
        Note note = find(id);
        return note == null ? -1 : note.revision;
    }

    synchronized boolean full() { return notes.size() >= MAX_NOTES; }

    /** Adds an empty note at the end and returns its ID, or the last note's when there is no room for another. */
    String add() {
        Note note;
        synchronized (this) {
            if (full()) return notes.get(notes.size() - 1).id;
            note = new Note(newId());
            notes.add(note);
        }
        save(note.id);
        changed();
        return note.id;
    }

    /** Adds a stroke to a note. Returns false when the note is gone or holds as many strokes as it may. */
    boolean draw(String id, int pen, int width, float[] points) {
        if (points == null || points.length < 2) return false;
        float[] kept = points.length > MAX_POINTS * 2 ? Arrays.copyOf(points, MAX_POINTS * 2) : points.clone();
        if (kept.length == 2) kept = new float[] {kept[0], kept[1], kept[0], kept[1]};
        for (int i = 0; i < kept.length; i++) kept[i] = reach(kept[i]);
        synchronized (this) {
            Note note = find(id);
            if (note == null || note.strokes.size() >= MAX_STROKES) return false;
            note.strokes.add(new Stroke(newId(), pen, width, kept));
            note.revision++;
            changedAt = Math.max(System.currentTimeMillis(), seenAt + 1);
            changedNote = id;
        }
        save(id);
        saveState();
        changed();
        return true;
    }

    /** Takes the newest stroke off a note. */
    boolean undo(String id) {
        synchronized (this) {
            Note note = find(id);
            if (note == null || note.strokes.isEmpty()) return false;
            note.strokes.remove(note.strokes.size() - 1);
            note.revision++;
        }
        save(id);
        changed();
        return true;
    }

    /** Empties a note and keeps it. */
    void clear(String id) {
        synchronized (this) {
            Note note = find(id);
            if (note == null || note.strokes.isEmpty()) return;
            note.strokes.clear();
            note.revision++;
        }
        save(id);
        changed();
    }

    /** Deletes a note. The last note left is emptied instead, so there is always one to draw on. */
    void delete(String id) {
        boolean emptied = false;
        synchronized (this) {
            Note note = find(id);
            if (note == null) return;
            if (notes.size() == 1) {
                note.strokes.clear();
                note.revision++;
                emptied = true;
            } else {
                notes.remove(note);
            }
        }
        if (emptied) save(id); else remove(id);
        changed();
    }

    /** Whether something was drawn since the board was last opened to be looked at. */
    synchronized boolean unseen() { return changedAt > seenAt; }

    /** When a note was last drawn on, in milliseconds since 1970, or 0 when none ever was. */
    synchronized long changedAt() { return changedAt; }

    /** The board was opened to be looked at: nothing on it is new any more. */
    void markSeen() {
        synchronized (this) {
            if (!unseen()) return;
            seenAt = changedAt;
        }
        saveState();
        changed();
    }

    /** The note last drawn on, or the newest when that one is gone. */
    synchronized String latest() {
        return find(changedNote) != null ? changedNote : notes.get(notes.size() - 1).id;
    }

    /** Waits for the notes to reach storage. */
    void close() {
        if (writer == null) return;
        writer.shutdown();
        try { writer.awaitTermination(2, TimeUnit.SECONDS); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
    }

    private Note find(String id) {
        for (Note note : notes) if (note.id.equals(id)) return note;
        return null;
    }

    /** IDs sort by when they were made, which is the order of the notes. */
    private synchronized String newId() {
        long now = Math.max(System.currentTimeMillis(), counter + 1);
        counter = now;
        return String.format("%011x%04x", now, (int) (Math.random() * 0xffff));
    }

    private void changed() {
        List<Listener> notify;
        synchronized (this) { notify = new ArrayList<>(listeners); }
        for (Listener listener : notify) listener.onNotesChanged();
    }

    // Text form: a header line, the revision, then one line a stroke: id, pen, width and the points.

    static String encode(long revision, List<Stroke> strokes) {
        StringBuilder text = new StringBuilder(HEADER).append('\n').append(revision).append('\n');
        for (Stroke stroke : strokes) {
            text.append(stroke.id).append(' ').append(stroke.pen).append(' ').append(stroke.width).append(' ');
            for (int i = 0; i < stroke.points.length; i++) {
                if (i > 0) text.append(',');
                text.append(Math.round(stroke.points[i] * GRID));
            }
            text.append('\n');
        }
        return text.toString();
    }

    /** Reads a note's text. Lines that do not read as a stroke are left out; a file of another kind gives null. */
    static List<Stroke> decode(String text, long[] revision) {
        String[] lines = text.split("\n");
        if (lines.length < 2 || !HEADER.equals(lines[0].trim())) return null;
        try { revision[0] = Long.parseLong(lines[1].trim()); } catch (NumberFormatException none) { revision[0] = 0; }
        List<Stroke> strokes = new ArrayList<>();
        for (int l = 2; l < lines.length && strokes.size() < MAX_STROKES; l++) {
            String[] parts = lines[l].trim().split(" ");
            if (parts.length != 4) continue;
            String[] numbers = parts[3].split(",");
            if (numbers.length < 4 || numbers.length % 2 != 0 || numbers.length > MAX_POINTS * 2) continue;
            try {
                float[] points = new float[numbers.length];
                for (int i = 0; i < numbers.length; i++) points[i] = reach(Integer.parseInt(numbers[i]) / (float) GRID);
                int pen = Integer.parseInt(parts[1]), width = Integer.parseInt(parts[2]);
                if (pen < 0 || width < 0 || pen > 63 || width > 15) continue;
                strokes.add(new Stroke(parts[0], pen, width, points));
            } catch (NumberFormatException notAStroke) {
                // Left out.
            }
        }
        return strokes;
    }

    private static float reach(float v) {
        if (v != v) return 0;
        return v < -REACH ? -REACH : v > REACH + 1 ? REACH + 1 : v;
    }

    private void load() {
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".note"));
        if (files == null) return;
        Arrays.sort(files);
        for (File file : files) {
            if (notes.size() >= MAX_NOTES) break;
            String name = file.getName();
            String id = name.substring(0, name.length() - 5);
            if (!id.matches("[0-9a-f]{8,32}") || file.length() > 8_000_000) continue;
            try {
                long[] revision = new long[1];
                List<Stroke> strokes = decode(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8), revision);
                if (strokes == null) continue;
                Note note = new Note(id);
                note.revision = revision[0];
                note.strokes.addAll(strokes);
                notes.add(note);
            } catch (IOException | RuntimeException unreadable) {
                // A note that cannot be read is left on disk and not shown.
            }
        }
    }

    private void save(String id) {
        if (writer == null) return;
        writer.execute(() -> {
            String text;
            synchronized (this) {
                Note note = find(id);
                if (note == null) return;
                text = encode(note.revision, note.strokes);
            }
            try {
                directory.mkdirs();
                File part = new File(directory, id + ".part");
                Files.write(part.toPath(), text.getBytes(StandardCharsets.UTF_8));
                Files.move(part.toPath(), new File(directory, id + ".note").toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | RuntimeException failed) {
                // The note stays in memory; the next stroke tries again.
            }
        });
    }

    private void loadState() {
        try {
            String[] parts = new String(Files.readAllBytes(new File(directory, "state").toPath()), StandardCharsets.UTF_8).trim().split(" ");
            changedAt = Long.parseLong(parts[0]);
            seenAt = Long.parseLong(parts[1]);
            if (parts.length > 2) changedNote = parts[2];
        } catch (IOException | RuntimeException none) {
            changedAt = seenAt = 0;
        }
    }

    private void saveState() {
        if (writer == null) return;
        writer.execute(() -> {
            String text;
            synchronized (this) { text = changedAt + " " + seenAt + " " + changedNote; }
            try {
                directory.mkdirs();
                File part = new File(directory, "state.part");
                Files.write(part.toPath(), text.getBytes(StandardCharsets.UTF_8));
                Files.move(part.toPath(), new File(directory, "state").toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | RuntimeException failed) {
                // Kept in memory.
            }
        });
    }

    private void remove(String id) {
        if (writer == null) return;
        writer.execute(() -> new File(directory, id + ".note").delete());
    }
}
