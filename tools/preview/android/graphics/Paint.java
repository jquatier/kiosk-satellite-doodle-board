package android.graphics;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;
    public enum Style { FILL, STROKE }
    public enum Cap { ROUND, BUTT }
    public enum Join { ROUND, MITER }
    public enum Align { LEFT, CENTER, RIGHT }
    public int color = 0xFF000000; public Style style = Style.FILL; public float width = 1, size = 12, shadow; public int shadowColor; public float sdy; public Align align = Align.LEFT;
    public Paint(int flags) {}
    public void setColor(int c) { color = c; }
    public void setStyle(Style s) { style = s; }
    public void setStrokeWidth(float w) { width = w; }
    public void setStrokeCap(Cap c) {}
    public void setStrokeJoin(Join j) {}
    public void setTextSize(float s) { size = s; }
    public void setTextAlign(Align a) { align = a; }
    public void setShadowLayer(float r, float dx, float dy, int c) { shadow = r; sdy = dy; shadowColor = c; }
    public void clearShadowLayer() { shadow = 0; }
    public java.awt.Font font() { return new java.awt.Font("Helvetica Neue", java.awt.Font.PLAIN, 1).deriveFont(size); }
    public float measureText(String t) { return (float) font().getStringBounds(t, new java.awt.font.FontRenderContext(null, true, true)).getWidth(); }
}
