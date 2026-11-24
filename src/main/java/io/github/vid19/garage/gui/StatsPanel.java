package io.github.vid19.garage.gui;

import io.github.vid19.garage.core.SimClock;
import io.github.vid19.garage.model.GarageView;
import io.github.vid19.garage.model.SpotState;
import io.github.vid19.garage.model.StatsSnapshot;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

/** Live numbers for the current run, refreshed from a {@link GarageView}. */
public final class StatsPanel extends JPanel {

    private final JLabel clock = value();
    private final JLabel occupancy = value();
    private final JLabel reserved = value();
    private final JLabel queue = value();
    private final JLabel parked = value();
    private final JLabel turnedAway = value();
    private final JLabel bookings = value();
    private final JLabel revenue = value();
    private final JLabel avgWait = value();
    private final JLabel pricing = value();
    private final JLabel clients = value();

    public StatsPanel() {
        super(new GridBagLayout());
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Live statistics"), BorderFactory.createEmptyBorder(4, 8, 8, 8)));
        row("Simulated time", clock);
        row("Spots taken", occupancy);
        row("Reserved", reserved);
        row("Waiting at gate", queue);
        row("Cars parked", parked);
        row("Turned away", turnedAway);
        row("Bookings", bookings);
        row("Revenue", revenue);
        row("Avg gate wait", avgWait);
        row("Pricing", pricing);
        row("Remote clients", clients);
    }

    public void update(GarageView v, int connectedClients) {
        StatsSnapshot s = v.stats();
        int taken = v.capacity() - v.count(SpotState.FREE);
        clock.setText(SimClock.format(v.simMinute()) + (v.running() ? "" : "  (paused)"));
        occupancy.setText("%d / %d  (%d%%)".formatted(taken, v.capacity(), Math.round(100.0 * taken / v.capacity())));
        reserved.setText(String.valueOf(v.count(SpotState.RESERVED)));
        queue.setText(v.queueLength() == 1 ? "1 car" : v.queueLength() + " cars");
        parked.setText("%d walk-in, %d reserved".formatted(s.walkInsParked(), s.checkIns()));
        turnedAway.setText(String.valueOf(s.turnedAway()));
        bookings.setText("%d  (%d cancelled, %d no-show)".formatted(
                s.reservationsMade(), s.reservationsCancelled(), s.reservationsExpired()));
        revenue.setText(Palette.dollars(s.revenueCents()));
        avgWait.setText("%.1f min".formatted(s.avgWaitMinutes()));
        pricing.setText(v.surgeActive() ? "SURGE x1.5" : "Standard");
        pricing.setForeground(v.surgeActive() ? Palette.SURGE : Palette.INK);
        clients.setText(String.valueOf(connectedClients));
    }

    private int rows;

    private void row(String name, JLabel valueLabel) {
        JLabel l = new JLabel(name);
        l.setFont(Palette.BODY);
        l.setForeground(Palette.QUIET);
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = rows++;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(3, 0, 3, 12);
        add(l, c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        add(valueLabel, c);
    }

    private static JLabel value() {
        JLabel l = new JLabel("-");
        l.setFont(Palette.BODY_BOLD);
        return l;
    }
}
