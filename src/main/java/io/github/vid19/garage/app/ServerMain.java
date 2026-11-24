package io.github.vid19.garage.app;

import io.github.vid19.garage.core.SimClock;
import io.github.vid19.garage.db.Database;
import io.github.vid19.garage.db.GarageRepository;
import io.github.vid19.garage.db.InMemoryRepository;
import io.github.vid19.garage.db.JdbcGarageRepository;
import io.github.vid19.garage.gui.GarageFrame;
import io.github.vid19.garage.model.GarageView;
import io.github.vid19.garage.model.SpotState;
import io.github.vid19.garage.net.GarageServer;
import io.github.vid19.garage.net.Protocol;
import io.github.vid19.garage.sim.Simulation;
import io.github.vid19.garage.sim.SimulationConfig;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.nio.file.Path;

/**
 * Starts the garage: database, simulation, reservation server and (unless {@code --headless}) the window.
 *
 * <pre>
 * Options:
 *   --port N        TCP port for reservation clients (default 5050)
 *   --levels N      levels in the garage (default 3)
 *   --spots N       spots per level (default 20)
 *   --rate X        car arrivals per simulated hour (default 40)
 *   --speed X       simulated minutes per real second (default 30)
 *   --db PATH       database folder (default data/garage-db)
 *   --in-memory     do not use a database (nothing is saved)
 *   --headless      no window; print a status line every few seconds
 * </pre>
 */
public final class ServerMain {

    private ServerMain() {
    }

    public static void main(String[] args) throws Exception {
        int port = Protocol.DEFAULT_PORT;
        SimulationConfig cfg = SimulationConfig.defaults();
        int levels = cfg.levels();
        int spots = cfg.spotsPerLevel();
        double rate = cfg.arrivalsPerHour();
        double speed = cfg.simMinutesPerSecond();
        Path dbPath = Path.of("data", "garage-db");
        boolean headless = false;
        boolean inMemory = false;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--port" -> port = Integer.parseInt(args[++i]);
                case "--levels" -> levels = Integer.parseInt(args[++i]);
                case "--spots" -> spots = Integer.parseInt(args[++i]);
                case "--rate" -> rate = Double.parseDouble(args[++i]);
                case "--speed" -> speed = Double.parseDouble(args[++i]);
                case "--db" -> dbPath = Path.of(args[++i]);
                case "--in-memory" -> inMemory = true;
                case "--headless" -> headless = true;
                default -> {
                    System.err.println("Unknown option " + args[i]);
                    System.exit(2);
                }
            }
        }
        cfg = cfg.withSize(levels, spots).withRates(rate, speed);

        GarageRepository repo = inMemory ? new InMemoryRepository() : new JdbcGarageRepository(Database.open(dbPath));
        SimulationController controller = new SimulationController(repo);
        controller.reset(cfg, headless); // with a window, the run waits for the Start button
        GarageServer server = new GarageServer(port, controller);
        server.start();
        System.out.println("Reservation server listening on port " + server.port()
                + (inMemory ? " (in-memory, nothing saved)" : " (database: " + dbPath.toAbsolutePath() + ")"));

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.close();
            controller.close();
        }, "shutdown"));

        if (headless) {
            controller.events().subscribe(System.out::println);
            while (true) {
                Thread.sleep(5_000);
                printStatus(controller.current(), server);
            }
        }
        SwingUtilities.invokeLater(() -> {
            useNimbus();
            new GarageFrame(controller, server).setVisible(true);
        });
    }

    private static void printStatus(Simulation sim, GarageServer server) {
        GarageView v = sim.view();
        System.out.printf("[status] %s  taken %d/%d  reserved %d  queue %d  revenue $%.2f  clients %d%n",
                SimClock.format(v.simMinute()), v.capacity() - v.count(SpotState.FREE), v.capacity(),
                v.count(SpotState.RESERVED), v.queueLength(), v.stats().revenueCents() / 100.0,
                server.connectedClients());
    }

    static void useNimbus() {
        try {
            for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                if ("Nimbus".equals(info.getName())) {
                    UIManager.setLookAndFeel(info.getClassName());
                    return;
                }
            }
        } catch (Exception ignored) {
            // fall back to the default look and feel
        }
    }
}
