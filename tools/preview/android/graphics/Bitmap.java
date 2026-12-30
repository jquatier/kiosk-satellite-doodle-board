package android.graphics;
import java.awt.image.BufferedImage;
public class Bitmap {
    public enum Config { ARGB_8888 }
    public BufferedImage image;
    public static Bitmap createBitmap(int w, int h, Config c) { Bitmap b = new Bitmap(); b.image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB); return b; }
    public int getWidth() { return image.getWidth(); }
    public int getHeight() { return image.getHeight(); }
    public void eraseColor(int c) { java.awt.Graphics2D g = image.createGraphics(); g.setComposite(java.awt.AlphaComposite.Src); g.setColor(new java.awt.Color(c, true)); g.fillRect(0, 0, getWidth(), getHeight()); g.dispose(); }
    public void recycle() {}
}
