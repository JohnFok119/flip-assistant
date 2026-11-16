package com.flipassistant.demo;

import com.flipassistant.ui.SidePanelDemo;
import com.flipassistant.ui.livegraphs.LiveGraphSettings;
import com.flipassistant.ui.livegraphs.LiveGraphsDemo;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Paints the plugin's main panels, filled with invented data, into PNG files for the website and the Plugin Hub
 * listing. Test scope only. Run with {@code gradlew demoShots}; the pictures land in {@code site/img/} at the repo
 * root. Nothing is read from the real data folder, the RuneLite config or the network.
 */
public final class DemoScreenshots {

    /** The launcher's "Scale" setting the Live graphs shots imitate, through the window's own UI zoom. */
    static final double SCALE = 1.25;

    private DemoScreenshots() {
    }

    public static void main(String[] args) throws Exception {
        File dir = outputDir(args);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IllegalStateException("cannot create " + dir);
        }
        write(dir, "live-cards.png", LiveGraphsDemo.render(LiveGraphSettings.View.CARDS, 207, SCALE));
        write(dir, "live-list.png", LiveGraphsDemo.render(LiveGraphSettings.View.LIST, 0, 1.0));
        write(dir, "live-watchlist.png", LiveGraphsDemo.render(LiveGraphSettings.View.WATCHLIST, 0, SCALE));
        write(dir, "live-alch.png", LiveGraphsDemo.render(LiveGraphSettings.View.ALCH, 0, SCALE));
        write(dir, "live-alch-search.png", LiveGraphsDemo.render(LiveGraphSettings.View.ALCH, 0, SCALE, "rune"));
        write(dir, "live-alch-expanded.png", LiveGraphsDemo.renderAlchOpen(SCALE, 1127));
        write(dir, "side-suggestion.png", SidePanelDemo.suggestion(1.0));
        write(dir, "side-stats.png", SidePanelDemo.stats(1.0));
        System.exit(0);
    }

    /** The first argument, or {@code ../site/img} (the gradle task runs in {@code plugin/}). */
    private static File outputDir(String[] args) {
        return new File(args.length > 0 ? args[0] : "../site/img").getAbsoluteFile();
    }

    static void write(File dir, String name, BufferedImage image) throws Exception {
        File file = new File(dir, name);
        ImageIO.write(image, "png", file);
        System.out.println("wrote " + file + " " + image.getWidth() + "x" + image.getHeight());
    }
}
