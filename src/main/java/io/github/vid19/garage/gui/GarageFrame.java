package io.github.vid19.garage.gui;

import io.github.vid19.garage.app.SimulationController;
import io.github.vid19.garage.model.GarageView;
import io.github.vid19.garage.net.GarageServer;
import io.github.vid19.garage.sim.Simulation;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Dimension;

/**
 * Main server window. A {@link Timer} (which fires on the EDT) pulls a fresh snapshot from the current
 * simulation several times a second and hands it to each panel. Worker threads never touch Swing directly.
 */
public final class GarageFrame extends JFrame {

    private static final int REFRESH_MS = 150;

    private final SimulationController controller;
    private final GarageServer server;
    private final GaragePanel garagePanel = new GaragePanel();
    private final StatsPanel statsPanel = new StatsPanel();
    private final OccupancyChart chart = new OccupancyChart();
    private final ControlPanel controlPanel;

    public GarageFrame(SimulationController controller, GarageServer server) {
        super("Parking Garage Simulator");
        this.controller = controller;
        this.server = server;
        this.controlPanel = new ControlPanel(controller, this::openHistory);
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);

        JLabel header = new JLabel("Parking Garage Simulator   ·   reservation server listening on port " + server.port());
        header.setFont(Palette.TITLE);
        header.setBorder(BorderFactory.createEmptyBorder(10, 16, 6, 16));

        JPanel side = new JPanel(new BorderLayout(0, 6));
        side.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 8));
        side.add(controlPanel, BorderLayout.NORTH);
        side.add(statsPanel, BorderLayout.CENTER);
        side.setPreferredSize(new Dimension(390, 560));

        JScrollPane garageScroll = new JScrollPane(garagePanel);
        garageScroll.setBorder(BorderFactory.createEmptyBorder());
        JSplitPane bottom = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, chart, new EventLogPanel(controller.events()));
        bottom.setResizeWeight(0.55);
        bottom.setPreferredSize(new Dimension(1200, 240));

        JPanel center = new JPanel(new BorderLayout());
        center.add(garageScroll, BorderLayout.CENTER);
        center.add(side, BorderLayout.EAST);

        getContentPane().add(header, BorderLayout.NORTH);
        getContentPane().add(center, BorderLayout.CENTER);
        getContentPane().add(bottom, BorderLayout.SOUTH);
        setSize(1280, 860);
        setLocationRelativeTo(null);

        new Timer(REFRESH_MS, e -> refresh()).start();
        refresh();
    }

    private void refresh() {
        Simulation sim = controller.current();
        GarageView v = sim.view();
        garagePanel.setView(v);
        statsPanel.update(v, server.connectedClients());
        chart.setData(sim.samples(), v.capacity(), sim.config().pricing().surgeThreshold());
        controlPanel.sync();
    }

    private void openHistory() {
        new RunHistoryDialog(this, controller.repository()).setVisible(true);
    }
}
