package io.github.vid19.garage.gui;

import io.github.vid19.garage.core.SimClock;
import io.github.vid19.garage.model.OccupancySample;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.util.List;

/**
 * Line chart drawn with Java2D: spots taken over simulated time, split into occupied and reserved, with
 * the surge threshold as a dashed line. No charting library.
 */
public final class OccupancyChart extends JPanel {

    private static final int LEFT = 44;
    private static final int RIGHT = 16;
    private static final int TOP = 30;
    private static final int BOTTOM = 30;

    private List<OccupancySample> samples = List.of();
    private int capacity = 1;
    private double surgeThreshold = 0.8;
    private String title = "Occupancy over time";

    public OccupancyChart() {
        setBackground(Color.WHITE);
        setPreferredSize(new Dimension(520, 220));
    }

    public void setData(List<OccupancySample> newSamples, int newCapacity, double newSurgeThreshold) {
        this.samples = List.copyOf(newSamples);
        this.capacity = Math.max(1, newCapacity);
        this.surgeThreshold = newSurgeThreshold;
        repaint();
    }

    public void setTitle(String newTitle) {
        this.title = newTitle;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = getWidth() - LEFT - RIGHT;
        int h = getHeight() - TOP - BOTTOM;

        g.setFont(Palette.BODY_BOLD);
        g.setColor(Palette.INK);
        g.drawString(title, LEFT, 18);
        legend(g, getWidth() - RIGHT - 230, 18);

        // grid and y axis labels (0, 50%, 100% of capacity)
        g.setFont(Palette.SMALL);
        for (int i = 0; i <= 4; i++) {
            int y = TOP + h - h * i / 4;
            g.setColor(new Color(0xEEEEEE));
            g.drawLine(LEFT, y, LEFT + w, y);
            g.setColor(Palette.QUIET);
            String label = String.valueOf(Math.round(capacity * i / 4.0));
            g.drawString(label, LEFT - 6 - g.getFontMetrics().stringWidth(label), y + 4);
        }

        // surge threshold
        int surgeY = TOP + h - (int) Math.round(h * surgeThreshold);
        g.setColor(Palette.SURGE);
        g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{4f, 4f}, 0f));
        g.drawLine(LEFT, surgeY, LEFT + w, surgeY);
        g.drawString("surge", LEFT + w - 34, surgeY - 4);
        g.setStroke(new BasicStroke(1f));

        if (samples.size() < 2) {
            g.setColor(Palette.QUIET);
            g.drawString("Waiting for data... press Start", LEFT + 10, TOP + h / 2);
            g.dispose();
            return;
        }
        double t0 = samples.get(0).simMinute();
        double t1 = Math.max(t0 + 1, samples.get(samples.size() - 1).simMinute());

        Path2D occupied = new Path2D.Double();
        Path2D taken = new Path2D.Double();
        for (int i = 0; i < samples.size(); i++) {
            OccupancySample s = samples.get(i);
            double x = LEFT + (s.simMinute() - t0) / (t1 - t0) * w;
            double yOcc = TOP + h - (double) s.occupied() / capacity * h;
            double yTaken = TOP + h - (double) (s.occupied() + s.reserved()) / capacity * h;
            if (i == 0) {
                occupied.moveTo(x, yOcc);
                taken.moveTo(x, yTaken);
            } else {
                occupied.lineTo(x, yOcc);
                taken.lineTo(x, yTaken);
            }
        }
        g.setStroke(new BasicStroke(2f));
        g.setColor(Palette.RESERVED);
        g.draw(taken);
        g.setColor(Palette.OCCUPIED.darker());
        g.draw(occupied);

        g.setColor(Palette.QUIET);
        g.setFont(Palette.SMALL);
        g.drawString(SimClock.format(t0), LEFT, TOP + h + 18);
        String end = SimClock.format(t1);
        g.drawString(end, LEFT + w - g.getFontMetrics().stringWidth(end), TOP + h + 18);
        g.dispose();
    }

    private void legend(Graphics2D g, int x, int y) {
        g.setFont(Palette.SMALL);
        g.setColor(Palette.OCCUPIED.darker());
        g.fillRect(x, y - 4, 16, 3);
        g.setColor(Palette.INK);
        g.drawString("occupied", x + 20, y);
        g.setColor(Palette.RESERVED);
        g.fillRect(x + 84, y - 4, 16, 3);
        g.setColor(Palette.INK);
        g.drawString("occupied + reserved", x + 104, y);
    }
}
