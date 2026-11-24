package io.github.vid19.garage.gui;

import io.github.vid19.garage.core.EventLog;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.util.function.Consumer;

/**
 * Scrolling list of recent events. Events arrive on worker threads, so each one is handed to the Swing
 * event dispatch thread with {@link SwingUtilities#invokeLater} before touching the list model.
 */
public final class EventLogPanel extends JPanel {

    private static final int MAX_LINES = 300;

    private final DefaultListModel<String> model = new DefaultListModel<>();
    private final Consumer<String> listener = line -> SwingUtilities.invokeLater(() -> append(line));

    public EventLogPanel(EventLog events) {
        super(new BorderLayout());
        setBorder(BorderFactory.createTitledBorder("Event log"));
        JList<String> list = new JList<>(model);
        list.setFont(Palette.MONO);
        add(new JScrollPane(list), BorderLayout.CENTER);
        events.subscribe(listener);
    }

    private void append(String line) {
        model.add(0, line); // newest first
        while (model.size() > MAX_LINES) {
            model.remove(model.size() - 1);
        }
    }
}
