package io.github.vid19.garage.gui;

import io.github.vid19.garage.model.GarageView;
import io.github.vid19.garage.model.SpotState;
import io.github.vid19.garage.model.SpotView;

import javax.swing.JPanel;
import javax.swing.ToolTipManager;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Consumer;

/**
 * Custom-painted top-down view of the garage: one band per level, spots as parking bays, parked cars drawn
 * with Java2D. Used by both the server window and the reservation client. Must only be touched on the EDT.
 */
public final class GaragePanel extends JPanel {

    private static final int PAD = 16;
    private static final int LEGEND_H = 30;
    private static final int LABEL_W = 92;
    private static final int CELL_W = 46;
    private static final int CELL_H = 66;
    private static final int GAP = 4;
    private static final int LEVEL_GAP = 18;
    private static final int PER_ROW = 10;

    private GarageView view;
    private String selectedSpot;
    private Consumer<String> onSpotClicked = id -> { };

    public GaragePanel() {
        setBackground(Palette.PANEL);
        ToolTipManager.sharedInstance().registerComponent(this);
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                SpotView s = spotAt(e.getX(), e.getY());
                if (s != null) {
                    onSpotClicked.accept(s.id());
                }
            }
        });
    }

    public void setView(GarageView newView) {
        boolean resized = view == null || newView == null
                || view.levels() != newView.levels() || view.spotsPerLevel() != newView.spotsPerLevel();
        this.view = newView;
        if (resized) {
            revalidate();
        }
        repaint();
    }

    public void setSelectedSpot(String spotId) {
        this.selectedSpot = spotId;
        repaint();
    }

    public void setOnSpotClicked(Consumer<String> listener) {
        this.onSpotClicked = listener;
    }

    @Override
    public Dimension getPreferredSize() {
        if (view == null) {
            return new Dimension(640, 420);
        }
        int cols = Math.min(PER_ROW, view.spotsPerLevel());
        int width = PAD * 2 + LABEL_W + cols * (CELL_W + GAP);
        int height = PAD * 2 + LEGEND_H + view.levels() * levelHeight();
        return new Dimension(width, height);
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        SpotView s = spotAt(e.getX(), e.getY());
        if (s == null) {
            return null;
        }
        return switch (s.state()) {
            case FREE -> s.id() + ": free";
            case OCCUPIED -> s.id() + ": " + s.plate();
            case RESERVED -> s.id() + ": reserved for " + s.plate();
        };
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        if (view == null) {
            return;
        }
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        paintLegend(g);
        for (int level = 1; level <= view.levels(); level++) {
            paintLevelLabel(g, level);
        }
        for (SpotView s : view.spots()) {
            paintSpot(g, s, cellBounds(s));
        }
        g.dispose();
    }

    private void paintLegend(Graphics2D g) {
        int x = PAD;
        int y = PAD + 12;
        g.setFont(Palette.SMALL);
        x = legendItem(g, x, y, Palette.FREE, "Free");
        x = legendItem(g, x, y, Palette.OCCUPIED, "Occupied");
        x = legendItem(g, x, y, Palette.RESERVED, "Reserved");
        legendItem(g, x, y, Palette.SELECTED, "Selected");
    }

    private int legendItem(Graphics2D g, int x, int y, Color c, String label) {
        g.setColor(c);
        g.fillRoundRect(x, y - 10, 14, 14, 4, 4);
        g.setColor(Palette.INK);
        g.drawString(label, x + 20, y + 1);
        return x + 20 + g.getFontMetrics().stringWidth(label) + 22;
    }

    private void paintLevelLabel(Graphics2D g, int level) {
        int y = levelTop(level);
        int free = 0;
        for (SpotView s : view.spots()) {
            if (s.level() == level && s.state() == SpotState.FREE) {
                free++;
            }
        }
        g.setColor(Palette.INK);
        g.setFont(Palette.BODY_BOLD);
        g.drawString("Level " + level, PAD, y + 22);
        g.setFont(Palette.SMALL);
        g.setColor(free == 0 ? Palette.SURGE : Palette.QUIET);
        g.drawString(free == 0 ? "FULL" : free + " free", PAD, y + 40);
    }

    private void paintSpot(Graphics2D g, SpotView s, Rectangle r) {
        g.setColor(Palette.ASPHALT);
        g.fillRect(r.x, r.y, r.width, r.height);
        g.setColor(Palette.LINE);
        g.setStroke(new BasicStroke(2f));
        g.drawLine(r.x, r.y, r.x, r.y + r.height);
        g.drawLine(r.x + r.width, r.y, r.x + r.width, r.y + r.height);

        switch (s.state()) {
            case FREE -> {
                g.setColor(Palette.FREE);
                g.fillRoundRect(r.x + r.width / 2 - 4, r.y + r.height - 12, 8, 8, 8, 8);
                drawCentered(g, String.valueOf(s.slot()), r, Palette.LINE, Palette.SMALL);
            }
            case OCCUPIED -> paintCar(g, r, Palette.carColor(s.plate()));
            case RESERVED -> {
                g.setColor(Palette.RESERVED);
                g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f,
                        new float[]{5f, 4f}, 0f));
                g.drawRoundRect(r.x + 6, r.y + 6, r.width - 12, r.height - 12, 8, 8);
                drawCentered(g, "R", r, Palette.RESERVED, Palette.BODY_BOLD);
            }
        }
        if (s.id().equals(selectedSpot)) {
            g.setColor(Palette.SELECTED);
            g.setStroke(new BasicStroke(3f));
            g.drawRect(r.x + 1, r.y + 1, r.width - 2, r.height - 2);
        }
        g.setStroke(new BasicStroke(1f));
    }

    /** A simple top-down car: body, windshield, rear window. */
    private static void paintCar(Graphics2D g, Rectangle r, Color body) {
        int w = r.width - 14;
        int h = r.height - 12;
        int x = r.x + 7;
        int y = r.y + 6;
        g.setColor(body);
        g.fillRoundRect(x, y, w, h, 12, 14);
        g.setColor(body.darker());
        g.drawRoundRect(x, y, w, h, 12, 14);
        g.setColor(new Color(0xB3E5FC));
        g.fillRoundRect(x + 4, y + 10, w - 8, 10, 4, 4);
        g.fillRoundRect(x + 5, y + h - 14, w - 10, 7, 4, 4);
    }

    private static void drawCentered(Graphics2D g, String text, Rectangle r, Color color, java.awt.Font font) {
        g.setFont(font);
        g.setColor(color);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(text, r.x + (r.width - fm.stringWidth(text)) / 2, r.y + (r.height + fm.getAscent()) / 2 - 4);
    }

    private int rowsPerLevel() {
        return (view.spotsPerLevel() + PER_ROW - 1) / PER_ROW;
    }

    private int levelHeight() {
        return rowsPerLevel() * (CELL_H + GAP) + LEVEL_GAP;
    }

    private int levelTop(int level) {
        return PAD + LEGEND_H + (level - 1) * levelHeight();
    }

    private Rectangle cellBounds(SpotView s) {
        int index = s.slot() - 1;
        int x = PAD + LABEL_W + (index % PER_ROW) * (CELL_W + GAP);
        int y = levelTop(s.level()) + (index / PER_ROW) * (CELL_H + GAP);
        return new Rectangle(x, y, CELL_W, CELL_H);
    }

    private SpotView spotAt(int x, int y) {
        if (view == null) {
            return null;
        }
        for (SpotView s : view.spots()) {
            if (cellBounds(s).contains(x, y)) {
                return s;
            }
        }
        return null;
    }
}
