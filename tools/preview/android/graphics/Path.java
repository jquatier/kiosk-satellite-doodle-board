package android.graphics;
import java.awt.geom.*;
public class Path {
    public Path2D.Float p = new Path2D.Float();
    public void rewind() { p.reset(); }
    public void moveTo(float x, float y) { p.moveTo(x, y); }
    public void lineTo(float x, float y) { p.lineTo(x, y); }
    public void quadTo(float a, float b, float x, float y) { p.quadTo(a, b, x, y); }
    public void arcTo(RectF o, float start, float sweep) { p.append(new Arc2D.Float(o.left, o.top, o.right - o.left, o.bottom - o.top, -start, -sweep, Arc2D.OPEN), true); }
}
