package io.github.vid19.garage.verify;

import io.github.vid19.garage.app.SimulationController;
import io.github.vid19.garage.client.ReservationClientFrame;
import io.github.vid19.garage.db.Database;
import io.github.vid19.garage.db.JdbcGarageRepository;
import io.github.vid19.garage.gui.GarageFrame;
import io.github.vid19.garage.net.GarageClient;
import io.github.vid19.garage.net.GarageServer;
import io.github.vid19.garage.net.Protocol;
import io.github.vid19.garage.sim.SimulationConfig;

import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Developer tool: starts a server window and a client window, lets the simulation run, and saves both as
 * PNG files. Lets an agent check GUI changes without a screen:
 * {@code xvfb-run -a mvn -q exec:java -Dexec.mainClass=io.github.vid19.garage.verify.ScreenshotTool -Dexec.args=docs/screenshots}
 */
public final class ScreenshotTool {

    private ScreenshotTool() {
    }

    public static void main(String[] args) throws Exception {
        try {
            capture(args);
        } finally {
            System.exit(0); // Swing threads would otherwise keep the JVM alive
        }
    }

    private static void capture(String[] args) throws Exception {
        Path outDir = Path.of(args.length > 0 ? args[0] : ".");
        Files.createDirectories(outDir);
        Path dbDir = Files.createTempDirectory("garage-screens");
        SimulationController controller = new SimulationController(
                new JdbcGarageRepository(Database.open(dbDir.resolve("db"))));
        controller.reset(SimulationConfig.defaults().withRates(24, 20), false);
        GarageServer server = new GarageServer(0, controller);
        server.start();

        GarageFrame[] frame = new GarageFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
            } catch (Exception ignored) {
                // default look and feel is fine
            }
            frame[0] = new GarageFrame(controller, server);
            frame[0].setVisible(true);
        });
        controller.current().start();
        try (GarageClient c = new GarageClient("localhost", server.port())) {
            for (int i = 0; i < 3; i++) {
                c.send(new Protocol.Book("DEMO-" + i, "L3-1" + i, 60));
            }
        }
        Thread.sleep(8_000);
        snap(frame[0], outDir.resolve("server.png"));

        ReservationClientFrame[] client = new ReservationClientFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            client[0] = new ReservationClientFrame("localhost", server.port());
            client[0].setVisible(true);
        });
        Thread.sleep(500);
        SwingUtilities.invokeAndWait(() -> button(client[0].getContentPane(), "Connect").doClick());
        Thread.sleep(2_500);
        snap(client[0], outDir.resolve("client.png"));
        System.out.println("Saved screenshots to " + outDir.toAbsolutePath());
    }

    private static void snap(Window w, Path file) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            BufferedImage img = new BufferedImage(w.getWidth(), w.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            w.paint(g);
            g.dispose();
            try {
                ImageIO.write(img, "png", new File(file.toString()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private static AbstractButton button(Container root, String text) {
        AbstractButton found = find(root, text);
        if (found == null) {
            throw new IllegalStateException("No button " + text);
        }
        return found;
    }

    private static AbstractButton find(Container root, String text) {
        for (Component c : root.getComponents()) {
            if (c instanceof AbstractButton b && text.equals(b.getText())) {
                return b;
            }
            if (c instanceof Container inner) {
                AbstractButton found = find(inner, text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
