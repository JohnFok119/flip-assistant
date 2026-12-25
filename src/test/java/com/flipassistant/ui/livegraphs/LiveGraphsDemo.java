package com.flipassistant.ui.livegraphs;

import com.flipassistant.engine.Horizon;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionType;
import com.google.gson.Gson;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Paints the Live graphs window, filled by {@link DemoSources}, into a picture. It is in this package because the
 * window's render hook is package-private. It opens a real (never shown) frame, so it needs a desktop session.
 */
public final class LiveGraphsDemo {

    /** The window's size at 100% zoom. */
    static final int WIDTH = 1560;
    static final int HEIGHT = 880;
    static final int GIF_HEIGHT = 700;
    /** The mouse slides to each target in this many pictures of 1/20 second. */
    private static final int GLIDE_FRAMES = 16;
    private static final double GLIDE_SECONDS = 0.05;

    private LiveGraphsDemo() {
    }

    /** The invented suggestion shared by the Live graphs and the side panel screenshots. */
    public static Suggestion suggestion() {
        Suggestion s = new Suggestion();
        s.setType(SuggestionType.BUY);
        s.setItemId(207);
        s.setName("Ranarr weed");
        s.setQuantity(1_800);
        s.setPrice(6_341);
        s.setExpectedProfit(58_000.0);
        s.setExpectedDuration(2_700.0);
        s.setMessage("");
        s.setHorizon(Horizon.SWING);
        s.setConfidence(0.78);
        return s;
    }

    /**
     * @param view     the tab to show
     * @param selected the Cards-view tile to open in the side drawer, or 0 for none
     * @param scale    the window's own UI zoom (1.25 matches the launcher's scale setting); the picture grows with it
     */
    public static BufferedImage render(LiveGraphSettings.View view, int selected, double scale) throws Exception {
        Open open = open(view, scale);
        BufferedImage out = shoot(open.frame, (int) Math.round(WIDTH * scale), (int) Math.round(height(view) * scale));
        open.close();
        return out;
    }

    /** One picture of the README's Live graphs GIF and how long it stays. */
    public static final class Frame {
        public final BufferedImage image;
        public final double seconds;

        Frame(BufferedImage image, double seconds) {
            this.image = image;
            this.seconds = seconds;
        }
    }

    /** The window clicked through with real mouse events: open an item, switch to candles, look at 24 hours. */
    public static List<Frame> clickThrough() throws Exception {
        Open open = open(LiveGraphSettings.View.LIST, 1.0);
        List<Frame> out = new ArrayList<>();
        Point mouse = new Point(620, 590);
        BufferedImage screen = shoot(open.frame, WIDTH, GIF_HEIGHT);
        out.add(new Frame(withPointer(screen, mouse, false), 1.2));
        for (String target : new String[] {"Ranarr weed", "Candles", "24h", "Nature rune"}) {
            Point to = new Point();
            JLabel[] label = new JLabel[1];
            SwingUtilities.invokeAndWait(() -> {
                Container root = open.frame.getContentPane();
                label[0] = find(root, target);
                to.setLocation(SwingUtilities.convertPoint(label[0], Math.min(40, label[0].getWidth() / 2),
                        label[0].getHeight() / 2, root));
            });
            for (int i = 1; i <= GLIDE_FRAMES; i++) {
                double t = (double) i / GLIDE_FRAMES;
                double eased = t * t * (3 - 2 * t); // starts and stops softly
                out.add(new Frame(withPointer(screen, new Point(
                        (int) Math.round(mouse.x + (to.x - mouse.x) * eased),
                        (int) Math.round(mouse.y + (to.y - mouse.y) * eased)), false), GLIDE_SECONDS));
            }
            out.add(new Frame(withPointer(screen, to, false), 0.2));
            out.add(new Frame(withPointer(screen, to, true), 0.15));
            SwingUtilities.invokeAndWait(() -> {
                for (int id : new int[] {MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED}) {
                    label[0].dispatchEvent(new MouseEvent(label[0], id, System.currentTimeMillis(), 0,
                            label[0].getWidth() / 2, label[0].getHeight() / 2, 1, false, MouseEvent.BUTTON1));
                }
            });
            settle();
            screen = shoot(open.frame, WIDTH, GIF_HEIGHT);
            out.add(new Frame(withPointer(screen, to, false), 1.8));
            mouse = to;
        }
        open.close();
        return out;
    }

    private static JLabel find(Container c, String text) {
        for (Component child : c.getComponents()) {
            if (child instanceof JLabel && text.equals(((JLabel) child).getText())) {
                return (JLabel) child;
            }
            JLabel inside = child instanceof Container ? find((Container) child, text) : null;
            if (inside != null) {
                return inside;
            }
        }
        return null;
    }

    /** A copy of the picture with a mouse pointer, its tip at p, and a ring around it while it clicks. */
    private static BufferedImage withPointer(BufferedImage screen, Point p, boolean click) {
        BufferedImage img = new BufferedImage(screen.getWidth(), screen.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.drawImage(screen, 0, 0, null);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate(p.x, p.y);
        if (click) {
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(2.5f));
            g.drawOval(-16, -16, 32, 32);
        }
        g.scale(1.6, 1.6);
        Polygon arrow = new Polygon(new int[] {0, 0, 4, 7, 10, 7, 12}, new int[] {0, 17, 13, 20, 19, 12, 12}, 7);
        g.setColor(Color.WHITE);
        g.fillPolygon(arrow);
        g.setColor(Color.BLACK);
        g.setStroke(new BasicStroke(1.2f));
        g.drawPolygon(arrow);
        g.dispose();
        return img;
    }

    /** A demo window with its loads finished. */
    private static final class Open {
        final JFrame frame;
        final ScheduledExecutorService executor;

        Open(JFrame frame, ScheduledExecutorService executor) {
            this.frame = frame;
            this.executor = executor;
        }

        void close() throws Exception {
            SwingUtilities.invokeAndWait(frame::dispose);
            executor.shutdownNow();
        }
    }

    private static Open open(LiveGraphSettings.View view, double scale) throws Exception {

        LiveGraphSettings settings = new LiveGraphSettings();
        settings.setView(view);
        String settingsText = settings.encode(new Gson());
        PinnedGraphs.Store store = new PinnedGraphs.Store() {
            @Override
            public List<Integer> load(long accountHash) {
                return DemoSources.pinned();
            }

            @Override
            public void save(long accountHash, List<Integer> itemIds) {
            }

            @Override
            public String loadSettings(long accountHash) {
                return settingsText;
            }
        };
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "demo-shots");
            t.setDaemon(true);
            return t;
        });
        LiveGraphsWindow window = new LiveGraphsWindow(new DemoSources(), new PinnedGraphs(store, new Gson()), executor);
        window.onSuggestion(suggestion());
        final JFrame[] frame = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> frame[0] = window.openForRender());
        SwingUtilities.invokeAndWait(() -> {
            try {
                Method zoom = LiveGraphsWindow.class.getDeclaredMethod("setScale", double.class, boolean.class);
                zoom.setAccessible(true);
                zoom.invoke(window, scale, false);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        settle();
        return new Open(frame[0], executor);
    }

    private static BufferedImage shoot(JFrame f, int w, int h) throws Exception {
        BufferedImage[] out = new BufferedImage[1];
        SwingUtilities.invokeAndWait(() -> {
            f.pack();
            f.setSize(w, h);
            f.validate();
            out[0] = paint(f.getContentPane(), w, h);
        });
        return out[0];
    }

    /** Lets the background loads finish and their answers land on the Swing thread. */
    private static void settle() throws Exception {
        for (int i = 0; i < 8; i++) {
            Thread.sleep(250);
            SwingUtilities.invokeAndWait(() -> { });
        }
    }

    /** Tabs with less to show get a shorter picture (at 100% zoom). */
    private static int height(LiveGraphSettings.View view) {
        switch (view) {
            case LIST:
                return 530;
            default:
                return HEIGHT;
        }
    }

    static BufferedImage paint(java.awt.Container c, int width, int height) {
        c.setSize(width, height);
        layoutAll(c);
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        c.printAll(g);
        g.dispose();
        return img;
    }

    private static void layoutAll(java.awt.Container c) {
        c.doLayout();
        for (java.awt.Component child : c.getComponents()) {
            if (child instanceof java.awt.Container) {
                layoutAll((java.awt.Container) child);
            }
        }
    }
}
