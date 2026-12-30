package android.graphics;
import java.awt.*;
import java.awt.geom.*;
public class Canvas {
    public final Graphics2D g; final int w, h;
    public Canvas(Bitmap b) { g = b.image.createGraphics(); w = b.getWidth(); h = b.getHeight(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON); g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE); }
    void use(Paint p) { g.setColor(new java.awt.Color(p.color, true)); g.setStroke(new BasicStroke(p.width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); }
    void put(Shape s, Paint p) { use(p); if (p.style == Paint.Style.FILL) g.fill(s); else g.draw(s); }
    public void drawColor(int c) { g.setColor(new java.awt.Color(c, true)); g.fillRect(0, 0, w, h); }
    public void drawBitmap(Bitmap b, float x, float y, Paint p) { g.drawImage(b.image, (int) x, (int) y, null); }
    public void drawPath(Path path, Paint p) { if (p.shadow > 0 && p.style == Paint.Style.FILL) { g.setColor(new java.awt.Color(p.shadowColor & 0xFFFFFF | 0x22000000, true)); for (int i = 1; i <= 3; i++) g.fill(AffineTransform.getTranslateInstance(-i, i * 1.5).createTransformedShape(path.p)); } put(path.p, p); }
    public void drawCircle(float x, float y, float r, Paint p) { put(new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r), p); }
    public void drawLine(float a, float b, float c, float d, Paint p) { use(p); g.draw(new Line2D.Float(a, b, c, d)); }
    public void drawRoundRect(RectF r, float rx, float ry, Paint p) {
        if (p.shadow > 0) { int a = p.shadowColor >>> 24; for (int i = 8; i >= 1; i--) { float e = p.shadow * i / 8f; g.setColor(new java.awt.Color(p.shadowColor & 0xFFFFFF | Math.max(1, a / 14) << 24, true)); g.fill(new RoundRectangle2D.Float(r.left - e, r.top - e + p.sdy, r.right - r.left + 2 * e, r.bottom - r.top + 2 * e, 2 * (rx + e), 2 * (ry + e))); } }
        put(new RoundRectangle2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top, 2 * rx, 2 * ry), p);
    }
    public void drawText(String t, float x, float y, Paint p) { use(p); g.setFont(p.font()); float tw = p.measureText(t); g.drawString(t, p.align == Paint.Align.CENTER ? x - tw / 2 : x, y); }
}
