import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;

/** Draws the app's banner (Fire TV home row) and icon. Run: java tools/Art.java app/res/drawable-nodpi */
public class Art {
    public static void main(String[] a) throws Exception {
        File dir = new File(a[0]);
        dir.mkdirs();
        ImageIO.write(draw(640, 360, true), "png", new File(dir, "banner.png"));
        ImageIO.write(draw(192, 192, false), "png", new File(dir, "icon.png"));
    }

    static BufferedImage draw(int w, int h, boolean banner) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        Shape bg = banner ? new Rectangle2D.Double(0, 0, w, h) : new RoundRectangle2D.Double(0, 0, w, h, w * 0.36, h * 0.36);
        // Day sky on the left fading into night on the right.
        g.setPaint(new LinearGradientPaint(0, 0, w, 0, new float[]{0f, 0.5f, 1f},
                new Color[]{new Color(0x4C6E5E), new Color(0x1E3346), new Color(0x0B1220)}));
        g.fill(bg);
        g.setClip(bg);
        double s = h / 360.0;
        // Sun
        g.setPaint(new RadialGradientPaint(new Point2D.Double(w * 0.22, h * 0.36), (float) (120 * s),
                new float[]{0f, 1f}, new Color[]{new Color(255, 230, 176, 150), new Color(255, 230, 176, 0)}));
        g.fill(new Rectangle2D.Double(0, 0, w, h));
        g.setColor(new Color(0xFFE6B0));
        g.fill(circle(w * 0.22, h * 0.36, 42 * s));
        // Moon
        Area moon = new Area(circle(w * 0.78, h * 0.32, 40 * s));
        moon.subtract(new Area(circle(w * 0.78 + 18 * s, h * 0.32 - 12 * s, 36 * s)));
        g.setColor(new Color(0xE8ECF4));
        g.fill(moon);
        // Waves
        g.setStroke(new BasicStroke((float) (7 * s), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int k = 0; k < 3; k++) {
            double y = h * (0.66 + k * 0.1);
            Path2D p = new Path2D.Double();
            p.moveTo(-20, y);
            for (double x = -20; x <= w + 20; x += 4) p.lineTo(x, y + Math.sin(x / (34 * s) + k) * 7 * s);
            g.setColor(new Color(255, 255, 255, 150 - k * 40));
            g.draw(p);
        }
        if (banner) {
            g.setFont(new Font("SansSerif", Font.BOLD, (int) (54 * s)));
            g.setColor(Color.WHITE);
            String t = "Ambient";
            int tw = g.getFontMetrics().stringWidth(t);
            g.drawString(t, (w - tw) / 2f, (float) (h * 0.42));
        }
        g.dispose();
        return img;
    }

    static Shape circle(double cx, double cy, double r) {
        return new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r);
    }
}
