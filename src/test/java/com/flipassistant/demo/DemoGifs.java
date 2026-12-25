package com.flipassistant.demo;

import com.flipassistant.engine.Horizon;
import com.flipassistant.model.Offer;
import com.flipassistant.model.OfferStatus;
import com.flipassistant.model.Suggestion;
import com.flipassistant.model.SuggestionType;
import com.flipassistant.ui.SidePanelDemo;
import com.flipassistant.ui.livegraphs.LiveGraphsDemo;

import net.runelite.client.ui.laf.RuneLiteLAF;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.List;

/**
 * Paints the frames of the README's two GIFs from invented data: one flip in the side panel, and a click through the
 * Live graphs window. Test scope only. Run {@code scripts/demo-gifs.sh}, which turns the frames into GIFs with ffmpeg.
 */
public final class DemoGifs {

    private static final int QUANTITY = 1_800;
    private static final int BUY = 6_341;
    private static final int SELL = 6_503;
    /** 1,800 x (6,503 minus 130 tax minus 6,341). */
    private static final double PROFIT = 57_600;
    private static final int PANEL_HEIGHT = 640;
    private static final int CAPTION_HEIGHT = 34;
    private static final double SCALE = 2;

    private final File dir;
    private final StringBuilder list = new StringBuilder("ffconcat version 1.0\n");
    private String last;
    private int count;

    private DemoGifs(File dir) {
        this.dir = dir;
    }

    public static void main(String[] args) throws Exception {
        RuneLiteLAF.setup(); // the theme the real client gives every panel
        File root = new File(args[0]).getAbsoluteFile();
        flip(new DemoGifs(folder(root, "flip")));
        liveGraphs(new DemoGifs(folder(root, "live-graphs")));
        System.exit(0);
    }

    private static File folder(File root, String name) {
        File dir = new File(root, name);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IllegalStateException("cannot create " + dir);
        }
        return dir;
    }

    /** One flip from the buy suggestion to the profit. While an offer fills, the card shows the next idea. */
    private static void flip(DemoGifs out) throws Exception {
        Suggestion buy = suggestion(SuggestionType.BUY, 207, "Ranarr weed", QUANTITY, BUY, PROFIT, Horizon.SWING, 0.78);
        Suggestion sell = suggestion(SuggestionType.SELL, 207, "Ranarr weed", QUANTITY, SELL, PROFIT, Horizon.SWING, 0.78);
        Suggestion next = suggestion(SuggestionType.BUY, 1513, "Magic logs", 700, 1_186, 21_000, Horizon.SWING, 0.81);

        out.panel("1. It suggests a buy", buy, null, false, false, 2.6);
        for (int part = 0; part <= 4; part++) {
            out.panel("2. You place it, it fills", next, offer(OfferStatus.BUY, BUY, part), false, false, part == 0 ? 1.0 : 0.5);
        }
        out.panel("3. It tells you when to sell", sell, null, false, false, 2.6);
        for (int part = 0; part <= 4; part++) {
            out.panel("4. You sell, it fills", next, offer(OfferStatus.SELL, SELL, part), false, false, part == 0 ? 1.0 : 0.5);
        }
        out.panel("5. The flip is saved", next, null, true, false, 2.6);
        out.panel("6. Your profit adds up", next, null, true, true, 3.0);
        out.finish();
    }

    private static void liveGraphs(DemoGifs out) throws Exception {
        for (LiveGraphsDemo.Frame f : LiveGraphsDemo.clickThrough()) {
            out.add(f.image, f.seconds);
        }
        out.finish();
    }

    private static Suggestion suggestion(SuggestionType type, int item, String name, int quantity, int price,
            double profit, Horizon horizon, double confidence) {
        Suggestion s = LiveGraphsDemo.suggestion();
        s.setType(type);
        s.setItemId(item);
        s.setName(name);
        s.setQuantity(quantity);
        s.setPrice(price);
        s.setExpectedProfit(profit);
        s.setHorizon(horizon);
        s.setConfidence(confidence);
        return s;
    }

    private static Offer offer(OfferStatus side, int price, int quarters) {
        int traded = QUANTITY * quarters / 4;
        return new Offer(side, 207, price, QUANTITY, (long) price * traded, traded, 3, quarters < 4, true);
    }

    private void panel(String caption, Suggestion card, Offer slot4, boolean sold, boolean profitLog, double seconds)
            throws Exception {
        BufferedImage panel = SidePanelDemo.step(card, slot4, sold, profitLog, PANEL_HEIGHT, SCALE);
        int bar = (int) (CAPTION_HEIGHT * SCALE);
        BufferedImage img = new BufferedImage(panel.getWidth(), panel.getHeight() + bar, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x141414));
        g.fillRect(0, 0, img.getWidth(), bar);
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, (int) (15 * SCALE)));
        g.drawString(caption, (int) (10 * SCALE), (int) (22 * SCALE));
        g.drawImage(panel, 0, bar, null);
        g.dispose();
        add(img, seconds);
    }

    private void add(BufferedImage image, double seconds) throws Exception {
        last = String.format("%03d.png", count++);
        DemoScreenshots.write(dir, last, image);
        list.append("file ").append(last).append("\nduration ").append(seconds).append('\n');
    }

    /** The frame list ffmpeg reads; it needs the last file twice to keep its duration. */
    private void finish() throws Exception {
        list.append("file ").append(last).append('\n');
        Files.write(new File(dir, "frames.txt").toPath(), List.of(list.toString()));
    }
}
