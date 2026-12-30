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
 * One Doodle Board card: the canvas, a line of round buttons along one side and the note switcher beside them or
 * in a corner. The buttons take the dashboard's look: flat, with no panel behind them.
 *
 * <p>Everything is drawn here and every touch lands here: a touch on a button presses it, any other draws.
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

    /** Tool sets, from all of them to none: each drops what the one before it kept. */
    static final int EVERY_PEN = 0, ONE_PEN = 1, NO_WIDTH = 2, NO_BIN = 3, NO_TOOLS = 4;
    /** Note switchers: arrows, the count and a new note; the arrows; the next note only; none. */
    static final int COUNTED = 0, ARROWS = 1, NEXT_ONLY = 2, NO_SWITCHER = 3;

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
    /** Where the tools go: a side, or "auto" for the side that costs the drawing least. */
    private String side = "auto";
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
    /** The strip the tools keep to themselves, and the note switcher when it floats over the canvas. */
    private RectF tools, switcher, question, countBox;
    private boolean floating;
    private float pageX, pageY, pageW, pageH, middleX, middleY;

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
        side = "left".equals(s) || "right".equals(s) || "top".equals(s) || "bottom".equals(s) ? (String) s : "auto";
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

    /** The first of the lengths that fits in the room, or how many there are when none does. */
    static int fit(float room, float... lengths) {
        for (int i = 0; i < lengths.length; i++) if (lengths[i] <= room) return i;
        return lengths.length;
    }

    /**
     * Whether "auto" puts the tools beside the drawing. A card much wider than a note has room to spare at its
     * sides, as long as it is tall enough for a pen, undo and the bin. Any other card has them along the bottom.
     */
    static boolean beside(float w, float h, float dp) {
        return w >= h * PAGE_ASPECT * 1.2f && h >= (3 * 44 + 2 * 8 + 2 * 12) * dp;
    }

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
        tools = switcher = question = countBox = null;
        floating = false;
        if (w <= 0 || h <= 0) return;
        float dp = surface.density();
        float left = 0, top = 0, right = w, bottom = h;
        // Buttons keep the size a finger needs on every card. A smaller card has fewer of them.
        unit = 44 * dp;

        if (!peek) {
            float margin = 12 * dp, gap = 8 * dp, cell = 36 * dp, count = 44 * dp, strip = unit + margin + 4 * dp;
            String at = "auto".equals(side) ? (beside(w, h, dp) ? "left" : "bottom") : side;
            boolean vertical = "left".equals(at) || "right".equals(at);
            float along = (vertical ? h : w) - 2 * margin;
            float[] toolLengths = {PENS_LIGHT.length * cell + 3 * gap + 3 * unit, 4 * unit + 3 * gap, 3 * unit + 2 * gap, 2 * unit + gap};
            // A locked card flips through the notes and cannot add one.
            float[] switcherLengths = {2 * unit + count + (locked ? 0 : gap + unit), 2 * unit + 4 * dp, unit};
            int toolSet = NO_TOOLS, notesSet = NO_SWITCHER;
            // Tools only where they leave the drawing some room.
            boolean roomAcross = (vertical ? w : h) >= strip + margin + 48 * dp;
            if (vertical || locked || single) {
                if (!locked && roomAcross) toolSet = fit(along, toolLengths);
                float room = w - 2 * margin - (vertical && toolSet < NO_TOOLS ? strip : 0);
                if (!single && h >= unit + 2 * margin) notesSet = fit(room, switcherLengths);
            } else if (roomAcross) {
                // In one line with the tools: they give way together.
                float join = 12 * dp;
                toolSet = fit(along, toolLengths[0] + join + switcherLengths[0], toolLengths[1] + join + switcherLengths[0],
                    toolLengths[2] + join + switcherLengths[1], toolLengths[3] + join + switcherLengths[2]);
                notesSet = toolSet <= ONE_PEN ? COUNTED : toolSet == NO_WIDTH ? ARROWS : toolSet == NO_BIN ? NEXT_ONLY : NO_SWITCHER;
            }

            boolean hasTools = toolSet < NO_TOOLS;
            float cross = "left".equals(at) || "top".equals(at) ? margin : (vertical ? w : h) - margin - unit;
            if (hasTools) {
                if ("left".equals(at)) { tools = new RectF(0, 0, strip, h); left = strip; }
                else if ("right".equals(at)) { tools = new RectF(w - strip, 0, w, h); right = w - strip; }
                else if ("top".equals(at)) { tools = new RectF(0, 0, w, strip); top = strip; }
                else { tools = new RectF(0, h - strip, w, h); bottom = h - strip; }
                float p = margin;
                if (toolSet == EVERY_PEN) {
                    for (int i = 0; i < PENS_LIGHT.length; i++) p = place(PEN + i, vertical, cross, p, cell);
                    p += gap;
                } else {
                    p = place(CYCLE, vertical, cross, p, unit) + gap;
                }
                if (toolSet <= ONE_PEN) p = place(SIZE, vertical, cross, p, unit) + gap;
                p = place(UNDO, vertical, cross, p, unit) + gap;
                if (toolSet <= NO_WIDTH) place(DELETE, vertical, cross, p, unit);
            }

            if (notesSet < NO_SWITCHER) {
                // At the end of the tools' line, or in a bottom corner they leave free.
                floating = vertical || !hasTools;
                float length = switcherLengths[notesSet];
                float x = "right".equals(at) && hasTools ? margin : w - margin - length;
                float y = floating ? h - margin - unit : cross;
                float around = 4 * dp;
                switcher = new RectF(x - around, y - around, x + length + around, y + unit + around);
                if (notesSet != NEXT_ONLY) {
                    buttons.add(new Button(PREV, new RectF(x, y, x + unit, y + unit)));
                    x += unit + (notesSet == ARROWS ? 4 * dp : 0);
                }
                if (notesSet == COUNTED) {
                    countBox = new RectF(x, y, x + count, y + unit);
                    x += count;
                }
                buttons.add(new Button(NEXT, new RectF(x, y, x + unit, y + unit)));
                x += unit + gap;
                if (notesSet == COUNTED && !locked) buttons.add(new Button(ADD, new RectF(x, y, x + unit, y + unit)));
            }
        }

        // The note takes what the tools leave, so nothing is drawn underneath them.
        pageW = Math.min(right - left, (bottom - top) * PAGE_ASPECT);
        pageH = pageW / PAGE_ASPECT;
        pageX = left + (right - left - pageW) / 2f;
        pageY = top + (bottom - top - pageH) / 2f;
        middleX = (left + right) / 2f;
        middleY = (top + bottom) / 2f;
        if (peek) return;

        if (confirming) {
            float margin = 12 * dp;
            paint.setTextSize(unit * 0.36f);
            float label = paint.measureText(question()), keep = paint.measureText("Keep") + unit * 0.8f, really = paint.measureText(verb()) + unit * 0.8f;
            float inner = 8 * dp;
            float length = 2 * inner + keep + inner + really;
            boolean withLabel = length + label + 2 * inner <= w - 2 * margin;
            if (withLabel) length += label + 2 * inner;
            float x = (w - length) / 2f, y = (h - unit - 2 * inner) / 2f;
            question = new RectF(x, y, x + length, y + unit + 2 * inner);
            float at = x + inner + (withLabel ? label + 2 * inner : 0);
            buttons.add(new Button(KEEP, new RectF(at, y + inner, at + keep, y + inner + unit)));
            at += keep + inner;
            buttons.add(new Button(REALLY, new RectF(at, y + inner, at + really, y + inner + unit)));
        }
    }

    private String question() { return single ? "Clear the board?" : "Delete this note?"; }
    private String verb() { return single ? "Clear" : "Delete"; }

    /** Adds a button a unit across the line and a length along it, and returns where the next one starts. */
    private float place(int id, boolean vertical, float cross, float at, float length) {
        buttons.add(new Button(id, vertical ? new RectF(cross, at, cross + unit, at + length) : new RectF(at, cross, at + length, cross + unit)));
        return at + length;
    }

    /** One color with a share of another laid over it. */
    static int mix(int under, int over, float share) {
        int mixed = 0xFF000000;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int a = under >> shift & 255, b = over >> shift & 255;
            mixed |= Math.round(a + (b - a) * share) << shift;
        }
        return mixed;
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
        int ground = background != null ? background : dark ? 0xFF15151A : 0xFFFFFFFF;
        canvas.drawColor(ground);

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
            canvas.drawText("Draw with a finger", middleX, middleY + 5 * dp, paint);
        }

        // The dashboard's own look: flat round buttons a shade off the canvas, and its blue for what is chosen.
        int box = mix(ground, text, dark ? 0.14f : 0.07f), down = mix(ground, text, dark ? 0.26f : 0.16f);
        int accent = dark ? 0xFF8AB4F8 : 0xFF2F6FE0;
        // A line from a card of another shape can reach past the note. It stops at the tools.
        if (tools != null) fill(canvas, tools, ground, 0);
        if (switcher != null && floating) fill(canvas, switcher, ground, (switcher.bottom - switcher.top) / 2);
        if (countBox != null) {
            List<String> ids = notes.ids();
            label(canvas, (ids.indexOf(id) + 1) + " / " + ids.size(), countBox, text, unit * 0.36f);
        }
        if (confirming && question != null) {
            panel(canvas, question, dark ? mix(ground, text, 0.1f) : ground, mix(ground, text, 0.16f), dp);
            Button keep = null, really = null;
            for (Button button : buttons) {
                if (button.id == KEEP) keep = button;
                if (button.id == REALLY) really = button;
            }
            if (keep != null && really != null) {
                float size = unit * 0.36f;
                if (keep.box.left - question.left > 20 * dp) {
                    arc.set(question.left, question.top, keep.box.left, question.bottom);
                    label(canvas, question(), arc, text, size);
                }
                fill(canvas, keep.box, pressed == KEEP ? down : mix(ground, text, dark ? 0.2f : 0.1f), unit / 2);
                label(canvas, "Keep", keep.box, text, size);
                fill(canvas, really.box, pressed == REALLY ? 0xFFA82A22 : 0xFFC8342B, unit / 2);
                label(canvas, verb(), really.box, 0xFFFFFFFF, size);
            }
        }
        for (Button button : buttons) {
            int which = button.id;
            if (which == KEEP || which == REALLY) continue;
            if (which == CYCLE) fill(canvas, button.box, mix(ground, accent, (dark ? 0.3f : 0.18f) + (which == pressed ? 0.14f : 0)), unit / 2);
            else if (which < PEN) fill(canvas, button.box, which == pressed ? down : box, unit / 2);
            icon(canvas, button, pens, text, accent);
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

    private void panel(Canvas canvas, RectF box, int color, int edge, float dp) {
        float radius = 20 * dp;
        fill(canvas, box, color, radius);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, dp));
        paint.setColor(edge);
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
    private void icon(Canvas canvas, Button button, int[] pens, int color, int accent) {
        float cx = button.box.centerX(), cy = button.box.centerY(), s = unit / 34f;
        int id = button.id;
        if (id == SIZE) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            canvas.drawCircle(cx, cy, new float[] {2f, 3.6f, 5.6f}[width] * s, paint);
            return;
        }
        if (id == CYCLE || (id >= PEN && id < PEN + pens.length)) {
            int which = id == CYCLE ? pen : id - PEN;
            boolean chosen = id != CYCLE && which == pen;
            if (chosen) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2 * s);
                paint.setColor(accent);
                canvas.drawCircle(cx, cy, 12 * s, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(pens[which]);
            canvas.drawCircle(cx, cy, (chosen ? 8.5f : id == CYCLE ? 9.3f : 10) * s, paint);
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
