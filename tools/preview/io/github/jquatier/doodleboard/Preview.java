package io.github.jquatier.doodleboard;
import android.graphics.*;
import java.io.File;
import java.util.*;
import me.jxl.kiosk.plugins.CardSurface;
public class Preview {
    static class Fake implements CardSurface {
        final int w, h; final float d; Bitmap b; int frames;
        Fake(int w, int h, float d) { this.w = w; this.h = h; this.d = d; }
        public int width() { return w; } public int height() { return h; } public float density() { return d; }
        public Canvas lockCanvas() { b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); return new Canvas(b); }
        public void unlockCanvasAndPost(Canvas c) {} public android.view.Surface surface() { return null; }
        public void requestFrame() { frames++; } public long frameIntervalNanos() { return 16_666_667; }
    }
    static void drag(BoardCard c, Fake s, float... p) {
        c.onTouch(s, 0, p[0] * s.w, p[1] * s.h);
        for (int i = 2; i < p.length; i += 2) for (int k = 1; k <= 12; k++) c.onTouch(s, 1, (p[i - 2] + (p[i] - p[i - 2]) * k / 12) * s.w, (p[i - 1] + (p[i + 1] - p[i - 1]) * k / 12) * s.h);
        c.onTouch(s, 2, p[p.length - 2] * s.w, p[p.length - 1] * s.h);
    }
    static void tap(BoardCard c, Fake s, float x, float y) { c.onTouch(s, 0, x, y); c.onTouch(s, 2, x, y); }
    /** A handwritten "Back at 6" and a smiley, as a note someone left on the way out. */
    static void note(Notes notes, String id) {
        float[][][] letters = {
            {{0,0, 0.02f,1}, {0,0.02f, 0.45f,0.02f, 0.6f,0.22f, 0.45f,0.45f, 0.02f,0.5f, 0.5f,0.55f, 0.68f,0.76f, 0.5f,0.98f, 0.02f,1}},                       // B
            {{0.6f,0.5f, 0.35f,0.42f, 0.08f,0.6f, 0.05f,0.85f, 0.25f,1, 0.5f,0.9f, 0.6f,0.6f, 0.6f,0.45f, 0.62f,0.9f, 0.78f,1}},                                 // a
            {{0.6f,0.52f, 0.35f,0.42f, 0.08f,0.62f, 0.08f,0.86f, 0.3f,1, 0.62f,0.9f}},                                                                           // c
            {{0.05f,0, 0.07f,1}, {0.55f,0.45f, 0.08f,0.75f, 0.62f,1}},                                                                                           // k
            {{0.3f,0.1f, 0.3f,0.85f, 0.45f,1, 0.62f,0.94f}, {0.04f,0.45f, 0.6f,0.43f}},                                                                          // t
            {{0.6f,0.05f, 0.3f,0.2f, 0.1f,0.55f, 0.1f,0.85f, 0.3f,1, 0.55f,0.9f, 0.6f,0.7f, 0.45f,0.55f, 0.2f,0.6f, 0.1f,0.75f}},                                // 6
        };
        int[] text = {0, 1, 2, 3, -1, 1, 4, -1, 5};
        float[] wide = {0.7f, 0.8f, 0.7f, 0.7f, 0.7f, 0.75f};
        // A finger is not a ruler: each letter has its own size, lean and height, and every point wanders a little.
        Random hand = new Random(11);
        float tall = 0.15f, x = 0.15f, base = 0.4f;
        for (int n = 0; n < text.length; n++) {
            if (text[n] < 0) { x += 0.045f + hand.nextFloat() * 0.02f; continue; }
            float size = tall * (0.86f + hand.nextFloat() * 0.3f), unit = size / 1.6f;
            float lift = (hand.nextFloat() - 0.5f) * 0.035f + n * 0.004f, lean = 0.004f + hand.nextFloat() * 0.03f;
            for (float[] line : letters[text[n]]) {
                float[] p = new float[line.length];
                for (int i = 0; i < line.length; i += 2) {
                    p[i] = x + line[i] * unit + (1 - line[i + 1]) * lean + (hand.nextFloat() - 0.5f) * 0.007f;
                    p[i + 1] = base - size + line[i + 1] * size + lift + (hand.nextFloat() - 0.5f) * 0.012f;
                }
                notes.draw(id, 0, 1, p);
            }
            x += wide[text[n]] * unit + 0.016f + hand.nextFloat() * 0.016f;
        }
        notes.draw(id, 1, 0, new float[] {0.17f,0.475f, 0.3f,0.452f, 0.44f,0.47f, 0.58f,0.455f, 0.7f,0.474f, 0.83f,0.462f});
        // A smiley with no outline, a little lopsided.
        float cx = 0.52f, cy = 0.7f;
        notes.draw(id, 0, 1, new float[] {cx - 0.036f, cy - 0.062f, cx - 0.033f, cy - 0.012f});
        notes.draw(id, 0, 1, new float[] {cx + 0.03f, cy - 0.07f, cx + 0.036f, cy - 0.026f});
        notes.draw(id, 0, 1, new float[] {cx - 0.075f, cy + 0.03f, cx - 0.045f, cy + 0.085f, cx - 0.004f, cy + 0.098f, cx + 0.04f, cy + 0.072f, cx + 0.07f, cy + 0.012f});
    }
    static void shot(String out, int w, int h, float d, String side, String theme, String bg, boolean skinDark, int mode) throws Exception {
        Notes notes = new Notes(null);
        Fake s = new Fake(w, h, d);
        Map<String, Object> args = new HashMap<>();
        args.put("side", side); args.put("theme", theme); args.put("background", bg); args.put("dark", skinDark); if (mode >= 4 && mode <= 6) { args.put("mode", "peek"); } if (mode == 7) args.put("single", true); if (mode == 8) args.put("locked", true);
        BoardCard c = new BoardCard(notes, s, args);
        if (mode >= 4 && mode <= 6) c.clock = 0;
        c.onFrame(s, 0);
        String id = notes.ids().get(0);
        if (mode == 9) note(notes, id);
        else if (mode != 3) {
            notes.draw(id, 0, 1, new float[] {.3f,.75f,.3f,.45f,.5f,.45f,.5f,.75f});
            notes.draw(id, 0, 1, new float[] {.27f,.47f,.4f,.3f,.53f,.47f});
            notes.draw(id, 1, 1, new float[] {.37f,.75f,.37f,.62f,.43f,.62f,.43f,.75f});
            notes.draw(id, 3, 2, new float[] {.15f,.8f,.3f,.76f,.45f,.82f,.6f,.77f,.8f,.8f});
            float[] sun = new float[50]; for (int i = 0; i < 25; i++) { double a = i * Math.PI * 2 / 24; sun[2*i] = .75f + (float) Math.cos(a) * .07f / 1.6f * 1.6f * .625f; sun[2*i+1] = .25f + (float) Math.sin(a) * .07f; }
            notes.draw(id, 2, 2, sun);
            if (mode < 4 || mode == 7) drag(c, s, .55f, .35f, .6f, .3f, .65f, .36f, .7f, .31f);   // a real dragged stroke, in the middle of the card
        }
        if (mode == 1 || mode == 8) { notes.add(); notes.draw(notes.ids().get(1), 4, 0, new float[] {.4f,.4f,.6f,.6f}); }
        c.onFrame(s, 0);
        if (mode == 2 || mode == 7) {   // press the bin: find it by scanning the toolbar for the delete button's effect
            java.lang.reflect.Field f = BoardCard.class.getDeclaredField("buttons"); f.setAccessible(true);
            for (Object b : (List<?>) f.get(c)) { java.lang.reflect.Field idf = b.getClass().getDeclaredField("id"), bx = b.getClass().getDeclaredField("box"); idf.setAccessible(true); bx.setAccessible(true); if (idf.getInt(b) == 2) { RectF r = (RectF) bx.get(b); tap(c, s, r.centerX(), r.centerY()); } }
        }
        if (mode == 4 || mode == 6) c.clock = 20_000_000_000L; if (mode == 5) c.clock = 700_000_000L;
        c.onFrame(s, 0);
        if (mode >= 4 && mode <= 6) {
            // What the peek's template writes over the texture: how long ago, in the dashboard's small muted text.
            java.awt.Graphics2D g = s.b.image.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(new java.awt.Font("Helvetica Neue", java.awt.Font.PLAIN, 1).deriveFont(12.5f * d));
            g.setColor(skinDark ? new java.awt.Color(0x9A, 0x9A, 0xA6) : new java.awt.Color(0x70, 0x70, 0x7C));
            g.drawString("10m", 10 * d, h - 8 * d - g.getFontMetrics().getDescent());
            g.dispose();
        }
        javax.imageio.ImageIO.write(s.b.image, "png", new File(out));
        System.out.println(out + " strokes=" + notes.strokes(id).size() + " notes=" + notes.ids().size());
    }
    public static void main(String[] a) throws Exception {
        String o = a[0];
        shot(o + "/light-auto.png", 1280, 800, 2f, "auto", "auto", "", false, 1);
        shot(o + "/dark-left.png", 1280, 800, 2f, "left", "auto", "", true, 0);
        shot(o + "/confirm-right.png", 1280, 800, 2f, "right", "auto", "#FFF3D6", true, 2);
        shot(o + "/top.png", 1280, 800, 2f, "top", "auto", "", false, 1);
        shot(o + "/medium.png", 960, 680, 2f, "auto", "auto", "", false, 1);
        shot(o + "/small.png", 640, 480, 2f, "auto", "auto", "", false, 1);
        shot(o + "/tiny.png", 400, 320, 2f, "auto", "auto", "", true, 1);
        shot(o + "/mini.png", 300, 220, 2f, "auto", "auto", "", false, 0);
        shot(o + "/wide.png", 1280, 400, 2f, "auto", "auto", "", false, 1);
        shot(o + "/tall.png", 560, 928, 2f, "auto", "auto", "", false, 1);
        shot(o + "/tall-left.png", 560, 928, 2f, "left", "auto", "", false, 1);
        shot(o + "/note-dark.png", 1280, 800, 2f, "left", "auto", "", true, 9);
        shot(o + "/peek.png", 360, 240, 2f, "left", "auto", "", false, 4);
        shot(o + "/peek-replay.png", 360, 240, 2f, "left", "auto", "", false, 5);
        shot(o + "/peek-dark.png", 360, 240, 2f, "left", "auto", "", true, 6);
        shot(o + "/single-clear.png", 1280, 800, 2f, "auto", "auto", "", false, 7);
        shot(o + "/locked.png", 1280, 800, 2f, "auto", "auto", "", true, 8);
    }
}
