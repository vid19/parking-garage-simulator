package io.github.vid19.garage.verify;

import io.github.vid19.garage.app.SimulationController;
import io.github.vid19.garage.db.InMemoryRepository;
import io.github.vid19.garage.net.GarageClient;
import io.github.vid19.garage.net.GarageServer;
import io.github.vid19.garage.net.Protocol;
import io.github.vid19.garage.net.Protocol.Booked;
import io.github.vid19.garage.net.Protocol.Response;
import io.github.vid19.garage.sim.SimulationConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Opens many client connections and has all of them book the same spot at the same instant over the
 * network. Exactly one must win. Good live demo:
 *
 * <pre>
 *   # against a running server (another terminal):
 *   mvn -q exec:java -Dexec.mainClass=io.github.vid19.garage.verify.NetworkRaceTest -Dexec.args="localhost 5050 L1-05 20"
 *   # or self-hosted, starts its own server:
 *   mvn -q exec:java -Dexec.mainClass=io.github.vid19.garage.verify.NetworkRaceTest
 * </pre>
 */
public final class NetworkRaceTest {

    private NetworkRaceTest() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length >= 2) {
            String spot = args.length >= 3 ? args[2] : "L1-01";
            int clients = args.length >= 4 ? Integer.parseInt(args[3]) : 20;
            race(args[0], Integer.parseInt(args[1]), spot, clients);
            return;
        }
        System.exit(run() ? 0 : 1);
    }

    public static boolean run() throws Exception {
        System.out.println("== Network race test ==");
        Check check = new Check("Network race test");
        try (SimulationController controller = new SimulationController(new InMemoryRepository());
             GarageServer server = new GarageServer(0, controller)) {
            // No car arrivals at all, so the only competition for the spot is the clients themselves.
            controller.reset(SimulationConfig.defaults().withRates(0.001, 30), true);
            server.start();
            int winners = race("localhost", server.port(), "L1-05", 25);
            check.equal(1, winners, "exactly one of 25 simultaneous network clients booked L1-05");
        }
        return check.report();
    }

    /** Returns how many clients got the spot. */
    static int race(String host, int port, String spot, int clients) throws Exception {
        List<GarageClient> connections = new ArrayList<>();
        for (int i = 0; i < clients; i++) {
            connections.add(new GarageClient(host, port));
        }
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(clients);
        List<Future<Response>> results = new ArrayList<>();
        for (int i = 0; i < clients; i++) {
            GarageClient c = connections.get(i);
            String plate = "NET-" + (i + 1);
            results.add(pool.submit(() -> {
                go.await();
                return c.send(new Protocol.Book(plate, spot, 10));
            }));
        }
        System.out.println("  " + clients + " clients connected, all booking " + spot + " at once...");
        go.countDown();
        int winners = 0;
        for (int i = 0; i < clients; i++) {
            Response r = results.get(i).get(20, TimeUnit.SECONDS);
            if (r instanceof Booked b) {
                winners++;
                System.out.println("  client " + (i + 1) + " WON: reservation #" + b.reservation().id());
            }
        }
        System.out.println("  " + (clients - winners) + " clients were told the spot is already taken");
        pool.shutdown();
        for (GarageClient c : connections) {
            c.close();
        }
        return winners;
    }
}
