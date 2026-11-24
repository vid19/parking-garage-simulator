package io.github.vid19.garage.verify;

import io.github.vid19.garage.core.EventLog;
import io.github.vid19.garage.core.PricingPolicy;
import io.github.vid19.garage.db.Database;
import io.github.vid19.garage.db.JdbcGarageRepository;
import io.github.vid19.garage.db.StaleStateException;
import io.github.vid19.garage.model.RunSummary;
import io.github.vid19.garage.model.SpotState;
import io.github.vid19.garage.model.SpotView;
import io.github.vid19.garage.sim.Simulation;
import io.github.vid19.garage.sim.SimulationConfig;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Proves the database layer is atomic on its own (40 threads race for one spot straight at the repository,
 * bypassing the in-memory lock), then runs a full simulation on Derby and checks that the database and
 * memory agree on every spot.
 *
 * <p>Run: {@code mvn -q exec:java -Dexec.mainClass=io.github.vid19.garage.verify.DbAtomicityTest}
 */
public final class DbAtomicityTest {

    private DbAtomicityTest() {
    }

    public static void main(String[] args) throws Exception {
        System.exit(run(3_000) ? 0 : 1);
    }

    public static boolean run(long millis) throws Exception {
        System.out.println("== Database atomicity test (Derby) ==");
        Check check = new Check("Database atomicity test");
        Path dir = Files.createTempDirectory("garage-db-test");
        try (JdbcGarageRepository repo = new JdbcGarageRepository(Database.open(dir.resolve("db")))) {
            rawRace(repo, check);
            fullRun(repo, check, millis);
            List<RunSummary> runs = repo.runSummaries();
            check.that(runs.size() == 2 && runs.get(0).parked() > 0, "run history query returns both runs");
        }
        return check.report();
    }

    /** 40 threads call the repository directly for the same spot at the same instant. */
    private static void rawRace(JdbcGarageRepository repo, Check check) throws InterruptedException {
        long runId = repo.startRun(1, 5, 0, List.of("L1-01", "L1-02", "L1-03", "L1-04", "L1-05"));
        int threads = 40;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger won = new AtomicInteger();
        AtomicInteger lost = new AtomicInteger();
        AtomicInteger other = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        for (int i = 0; i < threads; i++) {
            String plate = "RACE-" + i;
            pool.submit(() -> {
                ready.countDown();
                try {
                    go.await();
                    repo.reserve(runId, "L1-03", plate, 0, 30);
                    won.incrementAndGet();
                } catch (StaleStateException e) {
                    lost.incrementAndGet();
                } catch (Exception e) {
                    other.incrementAndGet();
                    System.out.println("  unexpected: " + e);
                }
            });
        }
        ready.await();
        go.countDown(); // release all threads at once
        pool.shutdown();
        pool.awaitTermination(30, TimeUnit.SECONDS);
        check.equal(1, won.get(), "exactly one of " + threads + " concurrent DB transactions reserved L1-03");
        check.equal(threads - 1, lost.get(), "all other transactions were rolled back as stale");
        check.equal(0, other.get(), "no unexpected database errors");
        check.that(repo.spotStates(runId).get("L1-03") == SpotState.RESERVED, "database shows L1-03 RESERVED");
    }

    /** A full, overloaded simulation on the real database, then memory and database are compared. */
    private static void fullRun(JdbcGarageRepository repo, Check check, long millis) throws Exception {
        SimulationConfig cfg = new SimulationConfig(2, 10, 300, 300, 2, 20, 15, 5, 40, 5, PricingPolicy.standard());
        try (Simulation sim = new Simulation(cfg, repo, new EventLog())) {
            sim.start();
            AtomicBoolean stop = new AtomicBoolean();
            AtomicInteger checks = new AtomicInteger();
            AtomicInteger violations = new AtomicInteger();
            Thread watcher = InvariantChecker.watchPermits(sim, stop, checks, violations);
            ReservationBots bots = new ReservationBots(sim, 6);
            Thread.sleep(millis);
            bots.stopAndWait();
            stop.set(true);
            watcher.join();

            System.out.printf("  %d walk-ins parked, %d bookings, %d departures on Derby%n",
                    sim.view().stats().walkInsParked(), bots.booked.get(), sim.view().stats().departed());
            check.equal(0, violations.get(), "permits never exceeded FREE spots across " + checks.get() + " live checks");
            InvariantChecker.checkQuiescent(sim, check);

            Map<String, SpotState> inDb = repo.spotStates(sim.runId());
            int mismatches = 0;
            for (SpotView v : sim.garage().snapshot()) {
                if (inDb.get(v.id()) != v.state()) {
                    mismatches++;
                    System.out.println("  mismatch " + v.id() + ": memory " + v.state() + ", db " + inDb.get(v.id()));
                }
            }
            check.equal(0, mismatches, "database and memory agree on all " + inDb.size() + " spots");
        }
    }
}
