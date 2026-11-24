package io.github.vid19.garage.gui;

import io.github.vid19.garage.app.SimulationController;
import io.github.vid19.garage.sim.Simulation;
import io.github.vid19.garage.sim.SimulationConfig;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import java.awt.Component;
import java.awt.FlowLayout;

/** Start, pause and reset the run, and tune arrival rate and speed while it runs. */
public final class ControlPanel extends JPanel {

    private final SimulationController controller;
    private final JButton startPause = new JButton("Start");
    private final JSlider rate = new JSlider(5, 150, 40);
    private final JSlider speed = new JSlider(5, 180, 30);
    private final JLabel rateLabel = new JLabel();
    private final JLabel speedLabel = new JLabel();
    private final JSpinner levels = new JSpinner(new SpinnerNumberModel(3, 1, 6, 1));
    private final JSpinner spots = new JSpinner(new SpinnerNumberModel(20, 4, 40, 1));

    public ControlPanel(SimulationController controller, Runnable openHistory) {
        this.controller = controller;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Controls"), BorderFactory.createEmptyBorder(4, 8, 8, 8)));

        SimulationConfig cfg = controller.current().config();
        rate.setValue((int) Math.round(cfg.arrivalsPerHour()));
        speed.setValue((int) Math.round(cfg.simMinutesPerSecond()));
        levels.setValue(cfg.levels());
        spots.setValue(cfg.spotsPerLevel());

        JButton reset = new JButton("Reset with new size");
        JButton history = new JButton("Run history...");
        startPause.addActionListener(e -> toggle());
        reset.addActionListener(e -> reset());
        history.addActionListener(e -> openHistory.run());
        rate.addChangeListener(e -> {
            controller.current().setArrivalsPerHour(rate.getValue());
            updateLabels();
        });
        speed.addChangeListener(e -> {
            controller.current().setSpeed(speed.getValue());
            updateLabels();
        });

        JPanel buttons = left(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)));
        buttons.add(startPause);
        add(buttons);
        add(gap());
        add(left(rateLabel));
        add(left(rate));
        add(left(speedLabel));
        add(left(speed));
        add(gap());
        JPanel size = left(new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0)));
        size.add(new JLabel("Levels"));
        size.add(levels);
        size.add(new JLabel("Spots"));
        size.add(spots);
        add(size);
        JPanel more = left(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 4)));
        more.add(reset);
        more.add(history);
        add(more);
        updateLabels();
    }

    /** Keeps the Start/Pause button in step with the simulation (called by the frame's refresh timer). */
    public void sync() {
        startPause.setText(controller.current().isRunning() ? "Pause" : "Start");
    }

    private void toggle() {
        Simulation sim = controller.current();
        if (sim.isRunning()) {
            sim.pause();
        } else {
            sim.start();
        }
        sync();
    }

    private void reset() {
        SimulationConfig cfg = controller.current().config()
                .withSize((Integer) levels.getValue(), (Integer) spots.getValue())
                .withRates(rate.getValue(), speed.getValue());
        controller.reset(cfg, false);
        sync();
    }

    private void updateLabels() {
        rateLabel.setText("Arrivals: " + rate.getValue() + " cars per hour");
        speedLabel.setText("Speed: " + speed.getValue() + " sim minutes per second");
    }

    private static <T extends java.awt.Container> T left(T c) {
        ((javax.swing.JComponent) c).setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    private static JLabel left(JLabel l) {
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private static JSlider left(JSlider s) {
        s.setAlignmentX(Component.LEFT_ALIGNMENT);
        return s;
    }

    private static Component gap() {
        return javax.swing.Box.createVerticalStrut(8);
    }
}
