package com.flipassistant.ui;

import net.runelite.client.ui.PluginPanel;

import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.*;
import java.awt.*;

@Singleton
public class MainPanel extends PluginPanel {

    public static final int CONTENT_WIDTH = 242 - 12;

    // dependencies
    public final FlipAssistantSidePanel sidePanel;

    @Inject
    public MainPanel(FlipAssistantSidePanel sidePanel) {
        super(false);
        this.sidePanel = sidePanel;

        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 6));
        add(sidePanel, BorderLayout.CENTER);
    }

    public void refresh() {
        if (!UIUtilities.ensureEdt(this::refresh)) return;
        sidePanel.refresh();
        revalidate();
        repaint();
    }
}
