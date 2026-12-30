// SPDX-License-Identifier: Apache-2.0
package io.github.jquatier.doodleboard;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import me.jxl.kiosk.plugins.CardRenderer;
import me.jxl.kiosk.plugins.CardSurface;

/**
 * One Doodle Board card: the canvas, a floating toolbar on one side and a floating note switcher in a corner.
 *
 * <p>Everything is drawn here and every touch lands here: a touch on a panel presses a button, any other draws.
 * All callbacks arrive on the plugin's render thread, so only {@link #onNotesChanged} needs care.
 */
final class BoardCard implements CardRenderer, Notes.Listener {
    /** The page every card fits inside itself, so a note has the same shape on all of them. */
    private static final float PAGE_ASPECT = 1.6f;
    private static final int[] PENS_LIGHT = {0xFF1C1C28, 0xFFF24726, 0xFFFAC710, 0xFF0CA789, 0xFF2D9BF0, 0xFF9510AC};
    private static final int[] PENS_DARK = {0xFFF2F2F5, 0xFFF24726, 0xFFFAC710, 0xFF0CA789, 0xFF2D9BF0, 0xFFB44BD0};
    /** Line widths as a share of the page's height. */
    private static final float[] WIDTHS = {0.009f, 0.02f, 0.038f};

    /** Home Assistant's color names, which a color setting may store in place of a hex value. */
    private static final String[] NAMED = {
        "red", "#f44336", "pink", "#e91e63", "purple", "#926bc7", "deep-purple", "#6e41ab", "indigo", "#3f51b5",
        "blue", "#2196f3", "light-blue", "#03a9f4", "cyan", "#00bcd4", "teal", "#009688", "green", "#4caf50",
        "light-green", "#8bc34a", "lime", "#cddc39", "yellow", "#ffeb3b", "amber", "#ffc107", "orange", "#ff9800",
        "deep-orange", "#ff6f22", "brown", "#795548", "light-grey", "#bdbdbd", "grey", "#9e9e9e",
        "dark-grey", "#606060", "blue-grey", "#607d8b", "black", "#000000", "white", "#ffffff"
    };

    private static final int SIZE = 0, UNDO = 1, DELETE = 2, PREV = 3, NEXT = 4, ADD = 5, KEEP = 6, REALLY = 7, CYCLE = 8, PEN = 10;
    private static final int NONE = -1;

    private static final class Button {
        final int id;
        final RectF box;
        Button(int id, RectF box) { this.id = id; this.box = box; }
    }

    private final Notes notes;
    private final CardSurface surface;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF arc = new RectF();

    // Settings.
    private String side = "left";
    private String theme = "auto";
    private boolean skinDark;
    private Integer background;
    /** A peek shows the latest note small and takes no touches. Its template writes when it was last drawn on over it. */
    private boolean peek;
    private boolean popup;
    /** One note and no switcher: the bin empties the note. */
    private boolean single;
    /** To look at only: no drawing and no tools, though the notes can still be flipped through. */
    private boolean locked;

    // A peek draws a new note again, line by line, every so often until the board is opened.
    /** Nanoseconds between replays; 0 replays once and -1 never. */
    private long replayEvery = 30_000_000_000L;
    private long replayFrom;
    private long replayRevision = -1;
    private String replayNote;
    private ScheduledExecutorService waker;
    private ScheduledFuture<?> wake;
    /** For a still picture of a moment in the replay: the time to draw, or -1 for now. */
    long clock = -1;

    // What this card shows.
    private String noteId;
    private int pen;
    private int width;
    private boolean confirming;
    private int pressed = NONE;

    // The stroke under the finger, in page units.
    private float[] open = new float[256];
    private int openLength;
    private boolean drawing;
    private float lastX, lastY;

    // Layout, worked out again when the card or the toolbar's side changes.
    private int laidW, laidH;
    private String laidSide;
    private boolean laidConfirm, laidPeek, laidSingle, laidLocked;
    private float unit;
    private final List<Button> buttons = new ArrayList<>();
    private final List<RectF> separators = new ArrayList<>();
    private RectF tools, switcher, question, countBox;
    private float pageX, pageY, pageW, pageH;

    // Finished strokes, drawn once and kept.
    private Bitmap picture;
    private String pictureNote;
    private long pictureRevision;
    private boolean pictureDark;

    BoardCard(Notes notes, CardSurface surface, Map<String, Object> args) {
        this.notes = notes;
        this.surface = surface;
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        List<String> ids = notes.ids();
        noteId = ids.get(ids.size() - 1);
        read(args);
        if (popup) {
            // Opened from a peek: show what the peek showed, and it is new no longer.
            noteId = notes.latest();
            notes.markSeen();
        }
        notes.addListener(this);
    }

    @Override public void onArgs(CardSurface surface, Map<String, Object> args) {
        read(args);
        surface.requestFrame();
    }

    private void read(Map<String, Object> args) {
        if (args == null) return;
        Object s = args.get("side");
        side = "right".equals(s) || "top".equals(s) || "bottom".equals(s) ? (String) s : "left";
        Object t = args.get("theme");
        theme = "light".equals(t) || "dark".equals(t) ? (String) t : "auto";
        skinDark = Boolean.TRUE.equals(args.get("dark")) || "true".equals(args.get("dark"));
        background = color(args.get("background"));
        peek = "peek".equals(args.get("mode"));
        popup = Boolean.TRUE.equals(args.get("popup")) || "true".equals(args.get("popup"));
        single = on(args.get("single"));
        locked = on(args.get("locked"));
        Object every = args.get("replay");
        if ("off".equals(every)) replayEvery = -1;
        else if ("once".equals(every)) replayEvery = 0;
        else {
            long seconds = 30;
            try { seconds = Math.round(Double.parseDouble(String.valueOf(every))); } catch (RuntimeException keep) { }
            replayEvery = Math.max(5, Math.min(3600, seconds)) * 1_000_000_000L;
        }
    }

    private static boolean on(Object value) { return Boolean.TRUE.equals(value) || "true".equals(value); }

    /** A color setting's value as an opaque color, or null when there is none or it does not read as one. */
    static Integer color(Object value) {
        if (!(value instanceof String)) return null;
        String text = ((String) value).trim();
        for (int i = 0; i + 1 < NAMED.length; i += 2) if (NAMED[i].equals(text)) text = NAMED[i + 1];
        if (!text.matches("#[0-9a-fA-F]{3}|#[0-9a-fA-F]{6}|#[0-9a-fA-F]{8}")) return null;
        if (text.length() == 4) text = "#" + text.charAt(1) + text.charAt(1) + text.charAt(2) + text.charAt(2) + text.charAt(3) + text.charAt(3);
        // CSS puts the alpha last, and a canvas is not see-through: only the color is used.
        return 0xFF000000 | Integer.parseInt(text.substring(1, 7), 16);
    }

    private boolean dark() {
        if ("dark".equals(theme)) return true;
        if ("light".equals(theme)) return false;
        if (background == null) return skinDark;
        int c = background;
        return (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 < 120;
    }

    @Override public void onResize(CardSurface surface, int width, int height) { surface.requestFrame(); }

    // Touch.

    @Override public void onTouch(CardSurface surface, int action, float x, float y) {
        if (peek) return;
        if (action == CardSurface.TOUCH_DOWN) {
            layout();
            pressed = NONE;
            drawing = false;
            Button hit = hit(x, y);
            if (confirming) {
                if (hit != null && (hit.id == KEEP || hit.id == REALLY)) pressed = hit.id;
                else confirming = false;
            } else if (hit != null) {
                pressed = hit.id;
            } else if (!locked && !onPanel(x, y)) {
                drawing = true;
                openLength = 0;
                point(x, y);
                lastX = x;
                lastY = y;
            }
        } else if (action == CardSurface.TOUCH_MOVE) {
            if (drawing) {
                float step = surface.density() * 1.5f;
                if (Math.abs(x - lastX) >= step || Math.abs(y - lastY) >= step) {
                    point(x, y);
                    lastX = x;
                    lastY = y;
                }
            } else if (pressed != NONE) {
                Button hit = hit(x, y);
                if (hit == null || hit.id != pressed) pressed = NONE;
            }
        } else {
            if (drawing) {
                drawing = false;
                if (openLength >= 2) notes.draw(note(), pen, width, Arrays.copyOf(open, openLength));
                openLength = 0;
            } else if (pressed != NONE && action == CardSurface.TOUCH_UP) {
                int id = pressed;
                pressed = NONE;
                press(id);
            }
            pressed = NONE;
        }
        surface.requestFrame();
    }

    private void point(float x, float y) {
        if (openLength >= Notes.MAX_POINTS * 2) return;
        if (openLength + 2 > open.length) open = Arrays.copyOf(open, open.length * 2);
        open[openLength++] = (x - pageX) / pageW;
        open[openLength++] = (y - pageY) / pageH;
    }

    private Button hit(float x, float y) {
        for (Button button : buttons) if (button.box.contains(x, y)) return button;
        return null;
    }

    private boolean onPanel(float x, float y) {
        return (tools != null && tools.contains(x, y)) || (switcher != null && switcher.contains(x, y));
    }

    private void press(int id) {
        List<String> ids = notes.ids();
        int index = Math.max(0, ids.indexOf(note()));
        if (id >= PEN && id < PEN + PENS_LIGHT.length) pen = id - PEN;
        else if (id == CYCLE) pen = (pen + 1) % PENS_LIGHT.length;
        else if (id == SIZE) width = (width + 1) % WIDTHS.length;
        else if (id == UNDO) notes.undo(note());
        else if (id == DELETE) confirming = true;
        else if (id == KEEP) confirming = false;
        else if (id == REALLY) {
            confirming = false;
            if (single) notes.clear(note()); else notes.delete(note());
        }
        else if (id == PREV) noteId = ids.get((index + ids.size() - 1) % ids.size());
        else if (id == NEXT) noteId = ids.get((index + 1) % ids.size());
        else if (id == ADD) {
            // An empty note is already a new one: no piles of blanks.
            String last = ids.get(ids.size() - 1);
            noteId = notes.strokes(last).isEmpty() ? last : notes.add();
        }
    }

    /** The note this card shows. When it was deleted on another card, the one that took its place. */
    private String note() {
        if (peek || single) return notes.latest();
        List<String> ids = notes.ids();
        if (ids.contains(noteId)) return noteId;
        int at = 0;
        while (at < ids.size() - 1 && ids.get(at).compareTo(noteId) < 0) at++;
        noteId = ids.get(at);
        return noteId;
    }

    // Layout.

    private void layout() {
        int w = surface.width(), h = surface.height();
        if (w == laidW && h == laidH && side.equals(laidSide) && confirming == laidConfirm && peek == laidPeek && single == laidSingle && locked == laidLocked) return;
        laidPeek = peek;
        laidSingle = single;
        laidLocked = locked;
        if (locked) confirming = false;
        laidW = w;
        laidH = h;
        laidSide = side;
        laidConfirm = confirming;
        buttons.clear();
        separators.clear();
        tools = switcher = question = countBox = null;
        if (w <= 0 || h <= 0) return;
        float dp = surface.density();
        pageW = Math.min(w, h * PAGE_ASPECT);
        pageH = pageW / PAGE_ASPECT;
        pageX = (w - pageW) / 2f;
        pageY = (h - pageH) / 2f;
        if (peek) return;

        boolean vertical = "left".equals(side) || "right".equals(side);
        float margin = 10 * dp, pad = 5 * dp, gap = 9 * dp;
        float along = (vertical ? h : w) - 2 * margin;
        int pens = PENS_LIGHT.length;
        // The whole toolbar if it fits, at a smaller size if it must; then one pen that cycles; then no tools.
        boolean compact = false;
        unit = Math.min(40 * dp, (along - 2 * pad - 2 * gap) / (pens + 3));
        if (unit < 32 * dp) {
            compact = true;
            unit = Math.min(40 * dp, (along - 2 * pad) / 4);
        }
        boolean showTools = unit >= 28 * dp && !locked;
        float thick = unit + 2 * pad;
        if (showTools) {
            float length = compact ? 4 * unit + 2 * pad : (pens + 3) * unit + 2 * gap + 2 * pad;
            float start = ((vertical ? h : w) - length) / 2f;
            float cross = "left".equals(side) || "top".equals(side) ? margin : (vertical ? w : h) - margin - thick;
            tools = vertical ? new RectF(cross, start, cross + thick, start + length) : new RectF(start, cross, start + length, cross + thick);
            float at = start + pad;
            at = place(SIZE, vertical, cross + pad, at);
            if (!compact) at = separate(vertical, cross + pad, at, gap);
            if (compact) at = place(CYCLE, vertical, cross + pad, at);
            else for (int i = 0; i < pens; i++) at = place(PEN + i, vertical, cross + pad, at);
            if (!compact) at = separate(vertical, cross + pad, at, gap);
            at = place(UNDO, vertical, cross + pad, at);
            place(DELETE, vertical, cross + pad, at);
        } else {
            unit = 36 * dp;
            thick = unit + 2 * pad;
        }

        // The note switcher keeps to a corner the toolbar leaves free.
        float count = unit * 1.35f;
        // A locked card flips through the notes and cannot add one.
        float ends = locked ? 2 * unit : 3 * unit + gap;
        float full = ends + count + 2 * pad, brief = ends + 2 * pad;
        float room = w - 2 * margin - (showTools && vertical ? thick + margin : 0);
        boolean roomDown = !showTools || vertical || h >= 2 * thick + 3 * margin;
        boolean withCount = room >= full;
        if (!single && roomDown && room >= brief && h >= thick + 2 * margin) {
            float length = withCount ? full : brief;
            float left = "right".equals(side) && showTools ? margin : w - margin - length;
            float top = "bottom".equals(side) && showTools ? margin : h - margin - thick;
            switcher = new RectF(left, top, left + length, top + thick);
            float at = left + pad, y = top + pad;
            buttons.add(new Button(PREV, new RectF(at, y, at + unit, y + unit)));
            at += unit;
            if (withCount) {
                countBox = new RectF(at, y, at + count, y + unit);
                at += count;
            }
            buttons.add(new Button(NEXT, new RectF(at, y, at + unit, y + unit)));
            at += unit;
            if (!locked) {
                separators.add(new RectF(at + gap / 2, y + unit * 0.18f, at + gap / 2, y + unit * 0.82f));
                at += gap;
                buttons.add(new Button(ADD, new RectF(at, y, at + unit, y + unit)));
            }
        }

        if (confirming) {
            paint.setTextSize(unit * 0.38f);
            float label = paint.measureText(question()), keep = paint.measureText("Keep") + unit * 0.8f, really = paint.measureText(verb()) + unit * 0.8f;
            float inner = 8 * dp;
            float length = 2 * inner + keep + inner + really;
            boolean withLabel = length + label + 2 * inner <= w - 2 * margin;
            if (withLabel) length += label + 2 * inner;
            float left = (w - length) / 2f, top = (h - unit - 2 * inner) / 2f;
            question = new RectF(left, top, left + length, top + unit + 2 * inner);
            float at = left + inner + (withLabel ? label + 2 * inner : 0);
            buttons.add(new Button(KEEP, new RectF(at, top + inner, at + keep, top + inner + unit)));
            at += keep + inner;
            buttons.add(new Button(REALLY, new RectF(at, top + inner, at + really, top + inner + unit)));
        }
    }

    private String question() { return single ? "Clear the board?" : "Delete this note?"; }
    private String verb() { return single ? "Clear" : "Delete"; }

    private float place(int id, boolean vertical, float cross, float at) {
        buttons.add(new Button(id, vertical ? new RectF(cross, at, cross + unit, at + unit) : new RectF(at, cross, at + unit, cross + unit)));
        return at + unit;
    }

    private float separate(boolean vertical, float cross, float at, float gap) {
        float a = cross + unit * 0.18f, b = cross + unit * 0.82f, m = at + gap / 2;
        separators.add(vertical ? new RectF(a, m, b, m) : new RectF(m, a, m, b));
        return at + gap;
    }

    // Drawing.

    @Override public void onFrame(CardSurface surface, long frameTimeNanos) {
        layout();
        Canvas canvas = surface.lockCanvas();
        if (canvas == null) return;
        try {
            draw(canvas, surface.width(), surface.height(), surface.density());
        } finally {
            surface.unlockCanvasAndPost(canvas);
        }
    }

    /** Draws the whole card. Apart from the kept picture of finished strokes it needs nothing but a canvas. */
    void draw(Canvas canvas, int w, int h, float dp) {
        boolean dark = dark();
        int[] pens = dark ? PENS_DARK : PENS_LIGHT;
        int text = pens[0];
        canvas.drawColor(background != null ? background : dark ? 0xFF15151A : 0xFFFFFFFF);

        String id = note();
        long revision = notes.revision(id);
        List<Notes.Stroke> strokes = null;
        if (peek && replay(canvas, id, revision, pens, dp)) return;
        if (picture == null || picture.getWidth() != w || picture.getHeight() != h || !id.equals(pictureNote) || revision != pictureRevision || dark != pictureDark) {
            strokes = notes.strokes(id);
            try {
                if (picture == null || picture.getWidth() != w || picture.getHeight() != h) {
                    if (picture != null) picture.recycle();
                    picture = null;
                    picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                }
                picture.eraseColor(Color.TRANSPARENT);
                Canvas onto = new Canvas(picture);
                for (Notes.Stroke stroke : strokes) stroke(onto, stroke.points, stroke.points.length, stroke.pen, stroke.width, pens, dp);
                pictureNote = id;
                pictureRevision = revision;
                pictureDark = dark;
            } catch (OutOfMemoryError | RuntimeException noPicture) {
                picture = null;
            }
        }
        boolean empty;
        if (picture != null) {
            canvas.drawBitmap(picture, 0, 0, null);
            empty = strokes != null ? strokes.isEmpty() : notes.strokes(id).isEmpty();
        } else {
            if (strokes == null) strokes = notes.strokes(id);
            for (Notes.Stroke stroke : strokes) stroke(canvas, stroke.points, stroke.points.length, stroke.pen, stroke.width, pens, dp);
            empty = strokes.isEmpty();
        }
        if (drawing && openLength >= 2) stroke(canvas, open, openLength, pen, width, pens, dp);

        if (peek) {
            paint.setStyle(Paint.Style.FILL);
            if (empty && h >= 60 * dp) {
                paint.setColor(dark ? 0x66FFFFFF : 0x661C1C28);
                paint.setTextSize(13 * dp);
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("No doodles yet", w / 2f, h / 2f + 4.5f * dp, paint);
            }
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        if (empty && !drawing && !confirming && !locked && h >= 170 * dp) {
            paint.setColor(dark ? 0x66FFFFFF : 0x661C1C28);
            paint.setTextSize(15 * dp);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("Draw with a finger", w / 2f, h / 2f + 5 * dp, paint);
        }

        if (tools != null) panel(canvas, tools, dark, dp);
        if (switcher != null) panel(canvas, switcher, dark, dp);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, dp));
        paint.setColor(dark ? 0x1FFFFFFF : 0x1F14141E);
        for (RectF line : separators) canvas.drawLine(line.left, line.top, line.right, line.bottom, paint);
        if (countBox != null) {
            List<String> ids = notes.ids();
            label(canvas, (ids.indexOf(id) + 1) + " / " + ids.size(), countBox, text, unit * 0.36f);
        }
        if (confirming && question != null) {
            panel(canvas, question, dark, dp);
            Button keep = null, really = null;
            for (Button button : buttons) {
                if (button.id == KEEP) keep = button;
                if (button.id == REALLY) really = button;
            }
            if (keep != null && really != null) {
                float size = unit * 0.38f;
                if (keep.box.left - question.left > 20 * dp) {
                    arc.set(question.left, question.top, keep.box.left, question.bottom);
                    label(canvas, question(), arc, text, size);
                }
                fill(canvas, keep.box, dark ? 0x24FFFFFF : 0x1414141E, unit / 2);
                label(canvas, "Keep", keep.box, text, size);
                fill(canvas, really.box, pressed == REALLY ? 0xFFA82A22 : 0xFFC8342B, unit / 2);
                label(canvas, verb(), really.box, 0xFFFFFFFF, size);
            }
        }
        for (Button button : buttons) {
            if (button.id == KEEP || button.id == REALLY) continue;
            if (button.id == pressed) fill(canvas, button.box, dark ? 0x24FFFFFF : 0x1414141E, 8 * dp);
            icon(canvas, button, pens, text, dark);
        }
    }

    /**
     * While a peek's note is new, draws it again line by line, as often as its setting says. Returns true when
     * it drew the note itself, part way through; false leaves the whole note to the caller.
     */
    private boolean replay(Canvas canvas, String id, long revision, int[] pens, float dp) {
        if (wake != null) wake.cancel(false);
        wake = null;
        if (!notes.unseen() || replayEvery < 0) {
            replayRevision = -1;
            return false;
        }
        long now = clock >= 0 ? clock : System.nanoTime();
        if (revision != replayRevision || !id.equals(replayNote)) {
            replayRevision = revision;
            replayNote = id;
            replayFrom = now;
        }
        List<Notes.Stroke> strokes = notes.strokes(id);
        int total = 0;
        for (Notes.Stroke stroke : strokes) total += stroke.points.length / 2;
        if (total == 0) return false;
        // A short note takes a second and a half, a long one no more than five.
        long length = Math.max(1_500_000_000L, Math.min(5_000_000_000L, total * 12_000_000L));
        long since = Math.max(0, now - replayFrom);
        long into = replayEvery > 0 ? since % Math.max(replayEvery, length + 1_000_000_000L) : since;
        if (into >= length) {
            if (replayEvery > 0) wakeIn(Math.max(replayEvery, length + 1_000_000_000L) - into);
            return false;
        }
        float t = into / (float) length;
        int show = Math.max(1, Math.round(total * t * (2 - t)));   // Eases out, as a hand slows at the end.
        for (Notes.Stroke stroke : strokes) {
            int points = stroke.points.length / 2;
            if (show <= 0) break;
            stroke(canvas, stroke.points, Math.min(points, show) * 2, stroke.pen, stroke.width, pens, dp);
            show -= points;
        }
        surface.requestFrame();
        return true;
    }

    private void wakeIn(long nanos) {
        if (clock >= 0) return;
        try {
            if (waker == null) {
                waker = Executors.newSingleThreadScheduledExecutor(task -> {
                    Thread thread = new Thread(task, "doodle-board-peek");
                    thread.setDaemon(true);
                    return thread;
                });
            }
            wake = waker.schedule(() -> {
                try { surface.requestFrame(); } catch (RuntimeException gone) { }
            }, nanos, TimeUnit.NANOSECONDS);
        } catch (RuntimeException stopped) {
            // No replay then; the note still shows.
        }
    }

    /** The time for today, the date for any other day, as the kiosk's language writes them. */
    static String when(long at, long now) {
        java.util.Calendar then = java.util.Calendar.getInstance(), today = java.util.Calendar.getInstance();
        then.setTimeInMillis(at);
        today.setTimeInMillis(now);
        boolean same = then.get(java.util.Calendar.YEAR) == today.get(java.util.Calendar.YEAR) && then.get(java.util.Calendar.DAY_OF_YEAR) == today.get(java.util.Calendar.DAY_OF_YEAR);
        java.text.DateFormat format = same ? java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT) : java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM);
        return format.format(new java.util.Date(at));
    }

    /** How long ago, in as few letters as say it: now, 10m, 3h, 2d. */
    static String ago(long at, long now) {
        long minutes = Math.max(0, now - at) / 60_000;
        if (minutes < 1) return "now";
        if (minutes < 60) return minutes + "m";
        if (minutes < 60 * 24) return minutes / 60 + "h";
        return minutes / (60 * 24) + "d";
    }

    private void stroke(Canvas canvas, float[] points, int length, int pen, int width, int[] pens, float dp) {
        ink.setColor(pens[Math.max(0, Math.min(pens.length - 1, pen))]);
        ink.setStrokeWidth(Math.max((peek ? 1f : 1.5f) * dp, WIDTHS[Math.max(0, Math.min(WIDTHS.length - 1, width))] * pageH));
        path.rewind();
        float x = pageX + points[0] * pageW, y = pageY + points[1] * pageH;
        path.moveTo(x, y);
        if (length <= 2) {
            path.lineTo(x + 0.01f, y);
        } else {
            // Through the midpoints, so corners between touch reports round off.
            for (int i = 2; i + 3 < length; i += 2) {
                float cx = pageX + points[i] * pageW, cy = pageY + points[i + 1] * pageH;
                float nx = pageX + points[i + 2] * pageW, ny = pageY + points[i + 3] * pageH;
                path.quadTo(cx, cy, (cx + nx) / 2, (cy + ny) / 2);
            }
            float lx = pageX + points[length - 2] * pageW, ly = pageY + points[length - 1] * pageH;
            path.lineTo(lx == x && ly == y && length == 4 ? lx + 0.01f : lx, ly);
        }
        canvas.drawPath(path, ink);
    }

    private void panel(Canvas canvas, RectF box, boolean dark, float dp) {
        float radius = 12 * dp;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(dark ? 0xFF25252D : 0xFFFFFFFF);
        paint.setShadowLayer(10 * dp, 0, 3 * dp, dark ? 0x59000000 : 0x2414141E);
        canvas.drawRoundRect(box, radius, radius, paint);
        paint.clearShadowLayer();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, dp));
        paint.setColor(dark ? 0x1AFFFFFF : 0x1A14141E);
        canvas.drawRoundRect(box, radius, radius, paint);
    }

    private void fill(Canvas canvas, RectF box, int color, float radius) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawRoundRect(box, radius, radius, paint);
    }

    private void label(Canvas canvas, String text, RectF box, int color, float size) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(text, box.centerX(), box.centerY() + size * 0.36f, paint);
    }

    /** Icons are drawn on a 34-unit button and scaled to the button's size. */
    private void icon(Canvas canvas, Button button, int[] pens, int color, boolean dark) {
        float cx = button.box.centerX(), cy = button.box.centerY(), s = unit / 34f;
        int id = button.id;
        if (id == SIZE) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(pens[pen]);
            canvas.drawCircle(cx, cy, new float[] {2.5f, 5f, 8f}[width] * s, paint);
            return;
        }
        if (id == CYCLE || (id >= PEN && id < PEN + pens.length)) {
            int which = id == CYCLE ? pen : id - PEN;
            boolean chosen = id == CYCLE || which == pen;
            if (chosen) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2 * s);
                paint.setColor(pens[which]);
                canvas.drawCircle(cx, cy, 12 * s, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(pens[which]);
            canvas.drawCircle(cx, cy, (chosen ? 8 : 9) * s, paint);
            return;
        }
        boolean dim = (id == ADD && notes.full()) || (id == UNDO && notes.strokes(note()).isEmpty());
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.9f * s);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(dim ? (color & 0x00FFFFFF) | 0x47000000 : color);
        path.rewind();
        if (id == UNDO) {
            move(cx, cy, s, -4, -6); line(cx, cy, s, -8, -2); line(cx, cy, s, -4, 2);
            move(cx, cy, s, -8, -2); line(cx, cy, s, 3, -2);
            arc.set(cx - 1 * s, cy - 2 * s, cx + 7 * s, cy + 6 * s);
            path.arcTo(arc, -90, 180);
            line(cx, cy, s, 1, 6);
        } else if (id == DELETE) {
            move(cx, cy, s, -7, -5); line(cx, cy, s, 7, -5);
            move(cx, cy, s, -3, -5); line(cx, cy, s, -3, -7.5f); line(cx, cy, s, 3, -7.5f); line(cx, cy, s, 3, -5);
            move(cx, cy, s, -5, -5); line(cx, cy, s, -4, 7.5f); line(cx, cy, s, 4, 7.5f); line(cx, cy, s, 5, -5);
        } else if (id == PREV) {
            move(cx, cy, s, 3, -6); line(cx, cy, s, -3, 0); line(cx, cy, s, 3, 6);
        } else if (id == NEXT) {
            move(cx, cy, s, -3, -6); line(cx, cy, s, 3, 0); line(cx, cy, s, -3, 6);
        } else if (id == ADD) {
            move(cx, cy, s, -6, 0); line(cx, cy, s, 6, 0); move(cx, cy, s, 0, -6); line(cx, cy, s, 0, 6);
        }
        canvas.drawPath(path, paint);
    }

    private void move(float cx, float cy, float s, float x, float y) { path.moveTo(cx + x * s, cy + y * s); }
    private void line(float cx, float cy, float s, float x, float y) { path.lineTo(cx + x * s, cy + y * s); }

    /** Another card drew or deleted. May come from that card's thread. */
    @Override public void onNotesChanged() {
        try { surface.requestFrame(); } catch (RuntimeException gone) { }
    }

    @Override public void onDestroy() {
        notes.removeListener(this);
        if (waker != null) waker.shutdownNow();
        waker = null;
        if (picture != null) picture.recycle();
        picture = null;
    }
}
