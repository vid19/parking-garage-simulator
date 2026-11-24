package io.github.vid19.garage.client;

import io.github.vid19.garage.core.SimClock;
import io.github.vid19.garage.gui.GaragePanel;
import io.github.vid19.garage.gui.Palette;
import io.github.vid19.garage.model.GarageView;
import io.github.vid19.garage.model.Reservation;
import io.github.vid19.garage.model.SpotState;
import io.github.vid19.garage.model.SpotView;
import io.github.vid19.garage.net.GarageClient;
import io.github.vid19.garage.net.Protocol;
import io.github.vid19.garage.net.Protocol.Booked;
import io.github.vid19.garage.net.Protocol.Done;
import io.github.vid19.garage.net.Protocol.Failed;
import io.github.vid19.garage.net.Protocol.Request;
import io.github.vid19.garage.net.Protocol.Response;
import io.github.vid19.garage.net.Protocol.Snapshot;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Remote reservation app. Every network call runs on a {@link SwingWorker} background thread so the window
 * stays responsive; results are applied on the EDT. The garage map refreshes once a second.
 */
public final class ReservationClientFrame extends JFrame {

    private final JTextField host = new JTextField(12);
    private final JTextField port = new JTextField(5);
    private final JButton connect = new JButton("Connect");
    private final JTextField plate = new JTextField(10);
    private final JTextField spot = new JTextField(6);
    private final JSpinner arriveWithin = new JSpinner(new SpinnerNumberModel(10, 0, 240, 5));
    private final JButton book = new JButton("Book spot");
    private final JButton cancel = new JButton("Cancel");
    private final JButton checkIn = new JButton("Check in");
    private final JLabel status = new JLabel("Not connected");
    private final GaragePanel garagePanel = new GaragePanel();
    private final MyReservations model = new MyReservations();
    private final JTable table = new JTable(model);

    private volatile GarageClient client;
    private boolean refreshing;
    private GarageView lastView;

    public ReservationClientFrame(String defaultHost, int defaultPort) {
        super("Garage Reservations");
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        host.setText(defaultHost);
        port.setText(String.valueOf(defaultPort));
        plate.setText(randomPlate());
        spot.setToolTipText("Leave blank for any free spot, or click a free spot on the map");

        JPanel connection = new JPanel(new FlowLayout(FlowLayout.LEFT));
        connection.add(new JLabel("Server"));
        connection.add(host);
        connection.add(new JLabel("Port"));
        connection.add(port);
        connection.add(connect);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createTitledBorder("New booking"));
        addRow(form, 0, "Plate", plate);
        addRow(form, 1, "Spot (blank = any)", spot);
        addRow(form, 2, "Arriving within (min)", arriveWithin);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 1;
        c.gridy = 3;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(6, 4, 4, 4);
        form.add(book, c);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JPanel mine = new JPanel(new BorderLayout());
        mine.setBorder(BorderFactory.createTitledBorder("My reservations"));
        mine.add(new JScrollPane(table), BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        actions.add(checkIn);
        actions.add(cancel);
        mine.add(actions, BorderLayout.SOUTH);

        JPanel side = new JPanel(new BorderLayout(0, 8));
        side.add(form, BorderLayout.NORTH);
        side.add(mine, BorderLayout.CENTER);
        side.setPreferredSize(new Dimension(420, 600));

        status.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        status.setFont(Palette.BODY);

        getContentPane().add(connection, BorderLayout.NORTH);
        getContentPane().add(new JScrollPane(garagePanel), BorderLayout.CENTER);
        getContentPane().add(side, BorderLayout.EAST);
        getContentPane().add(status, BorderLayout.SOUTH);

        connect.addActionListener(e -> connect());
        book.addActionListener(e -> book());
        cancel.addActionListener(e -> withSelected(r -> call(new Protocol.Cancel(r.reservation.id()),
                resp -> r.status = resp instanceof Done ? "CANCELLED" : r.status)));
        checkIn.addActionListener(e -> withSelected(r -> call(new Protocol.CheckIn(r.reservation.id()),
                resp -> r.status = resp instanceof Done ? "CHECKED IN" : r.status)));
        garagePanel.setOnSpotClicked(id -> {
            spot.setText(id);
            garagePanel.setSelectedSpot(id);
        });
        setConnected(false);
        setSize(1180, 680);
        setLocationRelativeTo(null);
        new Timer(1000, e -> refresh()).start();
    }

    private void connect() {
        String h = host.getText().trim();
        int p;
        try {
            p = Integer.parseInt(port.getText().trim());
        } catch (NumberFormatException e) {
            status.setText("Port must be a number");
            return;
        }
        status.setText("Connecting to " + h + ":" + p + "...");
        connect.setEnabled(false);
        new SwingWorker<GarageClient, Void>() {
            @Override
            protected GarageClient doInBackground() throws Exception {
                return new GarageClient(h, p);
            }

            @Override
            protected void done() {
                try {
                    client = get();
                    setConnected(true);
                    status.setText("Connected to " + h + ":" + p);
                    refresh();
                } catch (Exception e) {
                    connect.setEnabled(true);
                    status.setText("Could not connect: " + rootMessage(e));
                }
            }
        }.execute();
    }

    private void book() {
        String requested = spot.getText().trim();
        Request req = new Protocol.Book(plate.getText().trim(), requested.isEmpty() ? null : requested,
                ((Number) arriveWithin.getValue()).doubleValue());
        call(req, resp -> {
            if (resp instanceof Booked b) {
                model.add(b.reservation());
                spot.setText("");
                garagePanel.setSelectedSpot(null);
                plate.setText(randomPlate());
            }
        });
    }

    /** Sends one request on a background thread, then shows the outcome and refreshes the map. */
    private void call(Request req, Consumer<Response> onResult) {
        GarageClient c = client;
        if (c == null) {
            return;
        }
        new SwingWorker<Response, Void>() {
            @Override
            protected Response doInBackground() throws Exception {
                return c.send(req);
            }

            @Override
            protected void done() {
                try {
                    Response r = get();
                    onResult.accept(r);
                    status.setText(switch (r) {
                        case Booked b -> "Booked " + b.reservation().spotId() + ", reservation #" + b.reservation().id();
                        case Done d -> d.message();
                        case Failed f -> "Failed: " + f.reason();
                        case Snapshot s -> "Refreshed";
                    });
                    model.fireTableDataChanged();
                    refresh();
                } catch (Exception e) {
                    lostConnection(e);
                }
            }
        }.execute();
    }

    private void refresh() {
        GarageClient c = client;
        if (c == null || refreshing) {
            return;
        }
        refreshing = true;
        new SwingWorker<Response, Void>() {
            @Override
            protected Response doInBackground() throws Exception {
                return c.send(new Protocol.GetSnapshot());
            }

            @Override
            protected void done() {
                refreshing = false;
                try {
                    if (get() instanceof Snapshot s) {
                        lastView = s.view();
                        garagePanel.setView(lastView);
                        model.reconcile(lastView);
                        setTitle("Garage Reservations  ·  " + SimClock.format(lastView.simMinute())
                                + "  ·  " + lastView.count(SpotState.FREE) + " free");
                    }
                } catch (Exception e) {
                    lostConnection(e);
                }
            }
        }.execute();
    }

    private void lostConnection(Exception e) {
        client = null;
        setConnected(false);
        status.setText("Connection lost: " + rootMessage(e));
    }

    private void setConnected(boolean connected) {
        connect.setEnabled(!connected);
        host.setEnabled(!connected);
        port.setEnabled(!connected);
        book.setEnabled(connected);
        cancel.setEnabled(connected);
        checkIn.setEnabled(connected);
    }

    private void withSelected(Consumer<Row> action) {
        int i = table.getSelectedRow();
        if (i < 0) {
            status.setText("Select a reservation first");
            return;
        }
        action.accept(model.rows.get(i));
    }

    private static void addRow(JPanel form, int row, String label, java.awt.Component field) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = row;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(4, 4, 4, 8);
        form.add(new JLabel(label), c);
        c.gridx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        form.add(field, c);
    }

    private static String randomPlate() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        return "NYU-" + (1000 + r.nextInt(9000));
    }

    private static String rootMessage(Throwable e) {
        while (e.getCause() != null) {
            e = e.getCause();
        }
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }

    /** One booking made from this window, and what we last learned about it. */
    private static final class Row {
        final Reservation reservation;
        String status = "BOOKED";

        Row(Reservation reservation) {
            this.reservation = reservation;
        }
    }

    private static final class MyReservations extends AbstractTableModel {

        private static final String[] COLUMNS = {"#", "Spot", "Plate", "Held until", "Status"};
        private final List<Row> rows = new ArrayList<>();

        void add(Reservation r) {
            rows.add(0, new Row(r));
            fireTableDataChanged();
        }

        /** Marks bookings that the server let expire (spot no longer reserved for us). */
        void reconcile(GarageView v) {
            boolean changed = false;
            for (Row row : rows) {
                // Skip rows booked after this snapshot was taken: a refresh sent just before a booking can
                // arrive just after it, and must not mark the new booking as gone.
                if (!row.status.equals("BOOKED") || row.reservation.createdAt() > v.simMinute()) {
                    continue;
                }
                SpotView s = v.spots().stream().filter(x -> x.id().equals(row.reservation.spotId())).findFirst().orElse(null);
                boolean stillHeld = s != null && s.state() == SpotState.RESERVED
                        && row.reservation.plate().equals(s.plate());
                if (!stillHeld) {
                    row.status = "EXPIRED";
                    changed = true;
                }
            }
            if (changed) {
                fireTableDataChanged();
            }
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int column) {
            Row row = rows.get(rowIndex);
            Reservation r = row.reservation;
            return switch (column) {
                case 0 -> r.id();
                case 1 -> r.spotId();
                case 2 -> r.plate();
                case 3 -> SimClock.format(r.expiresAt());
                case 4 -> row.status;
                default -> "";
            };
        }
    }
}
