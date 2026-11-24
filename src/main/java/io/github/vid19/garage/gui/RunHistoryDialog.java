package io.github.vid19.garage.gui;

import io.github.vid19.garage.db.GarageRepository;
import io.github.vid19.garage.model.OccupancySample;
import io.github.vid19.garage.model.RunSummary;

import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.util.List;

/**
 * Past runs read back from the database. Queries run on a {@link SwingWorker} so the window never freezes
 * while waiting for SQL; results are applied on the EDT in {@code done()}.
 */
public final class RunHistoryDialog extends JDialog {

    private static final String[] COLUMNS = {
        "Run", "Started", "Size", "Cars/hr", "Parked", "Turned away", "Bookings", "Revenue", "Avg wait"
    };

    private final GarageRepository repo;
    private final RunTableModel model = new RunTableModel();
    private final OccupancyChart chart = new OccupancyChart();

    public RunHistoryDialog(JFrame owner, GarageRepository repo) {
        super(owner, "Run history", false);
        this.repo = repo;
        JTable table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && table.getSelectedRow() >= 0) {
                showRun(model.rows.get(table.getSelectedRow()));
            }
        });
        chart.setTitle("Select a run to see its occupancy");
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(table), chart);
        split.setResizeWeight(0.5);
        add(split, BorderLayout.CENTER);
        setSize(900, 560);
        setLocationRelativeTo(owner);
        load();
    }

    private void load() {
        new SwingWorker<List<RunSummary>, Void>() {
            @Override
            protected List<RunSummary> doInBackground() {
                return repo.runSummaries();
            }

            @Override
            protected void done() {
                try {
                    model.setRows(get());
                } catch (Exception e) {
                    chart.setTitle("Could not load runs: " + e.getMessage());
                }
            }
        }.execute();
    }

    private void showRun(RunSummary run) {
        new SwingWorker<List<OccupancySample>, Void>() {
            @Override
            protected List<OccupancySample> doInBackground() {
                return repo.samples(run.runId());
            }

            @Override
            protected void done() {
                try {
                    chart.setTitle("Run #" + run.runId() + " occupancy");
                    chart.setData(get(), run.levels() * run.spotsPerLevel(), 0.8);
                } catch (Exception e) {
                    chart.setTitle("Could not load samples: " + e.getMessage());
                }
            }
        }.execute();
    }

    private static final class RunTableModel extends AbstractTableModel {

        private List<RunSummary> rows = List.of();

        void setRows(List<RunSummary> newRows) {
            rows = newRows;
            fireTableDataChanged();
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
        public Object getValueAt(int row, int column) {
            RunSummary r = rows.get(row);
            return switch (column) {
                case 0 -> "#" + r.runId();
                case 1 -> r.startedAt().replace('T', ' ');
                case 2 -> r.levels() + " x " + r.spotsPerLevel();
                case 3 -> Math.round(r.arrivalsPerHour());
                case 4 -> r.parked();
                case 5 -> r.turnedAway();
                case 6 -> r.reservations();
                case 7 -> Palette.dollars(r.revenueCents());
                case 8 -> "%.1f min".formatted(r.avgWaitMinutes());
                default -> "";
            };
        }
    }
}
