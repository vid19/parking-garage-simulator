# Parking Garage Simulator

A multithreaded, networked simulation of a multi-level parking garage, written in Java 21 for
CS6103 Introduction to Java (NYU Tandon, Fall 2026).

Simulated cars, each running on its own thread, compete for a limited number of spots with real users who
reserve spots from a separate client app over TCP. The server guarantees a spot is never given to two
parties: once in memory with a semaphore and a lock, and again in the database with conditional updates
inside transactions. A Swing window animates the garage, charts occupancy and applies surge pricing, and
every run is saved to an embedded Derby database for later comparison.

![Server window](docs/screenshots/server.png)

![Reservation client](docs/screenshots/client.png)

## Run it

Requires Java 21 and Maven.

```bash
mvn -q compile
mvn -q exec:java                                                             # server window, press Start
mvn -q exec:java -Dexec.mainClass=io.github.vid19.garage.app.ClientMain      # reservation client (open several)
```

Or build one runnable jar: `mvn -q package && java -jar target/garage-simulator.jar`.

Server options (pass with `-Dexec.args="..."`): `--port 5050`, `--levels 3`, `--spots 20`, `--rate 24`
(cars per simulated hour), `--speed 30` (simulated minutes per real second), `--db data/garage-db`,
`--in-memory`, `--headless`.

## Prove it is correct

```bash
mvn -q exec:java -Dexec.mainClass=io.github.vid19.garage.verify.VerifyAll
```

| Check | Result |
| --- | --- |
| Overloaded garage with 8 reservation bots racing walk-in cars for 3 seconds | Permits never exceeded free spots across about 25 million live checks, and every counter reconciles |
| 40 threads reserve the same spot directly in the database at once | Exactly 1 commits, 39 roll back |
| Full run on Derby, then memory compared with the database | All spots agree |
| 25 network clients book the same spot at the same instant | Exactly 1 wins |

Live demo against a running server: `-Dexec.mainClass=io.github.vid19.garage.verify.NetworkRaceTest -Dexec.args="localhost 5050 L2-05 20"`.

## Java concepts demonstrated

| Concept | Where |
| --- | --- |
| Threads and executors (fixed, cached, scheduled pools; ThreadFactory) | `Simulation`, `NamedThreads`, `GarageServer` |
| Semaphore and ReentrantLock | `Garage` |
| Condition variables (await / signalAll) | `SimClock` |
| Producer-consumer with BlockingQueue | `CarGenerator`, `EntryGate`, `ConnectionPool` |
| Atomic variables and lock-free counters | `GarageStats` |
| Concurrent collections (ConcurrentHashMap, CopyOnWriteArrayList) | `GarageService`, `EventLog` |
| CountDownLatch for synchronized starts | `DbAtomicityTest`, `NetworkRaceTest` |
| Sockets and a multithreaded server | `GarageServer`, `ClientHandler`, `GarageClient` |
| Object serialization with a deserialization filter | `Protocol` |
| JDBC transactions, rollback, conditional updates, deadlock retry | `JdbcGarageRepository`, `ConnectionPool` |
| Swing GUI, custom Java2D painting, EDT rules, SwingWorker, Swing Timer | `gui`, `client` packages |
| Observer pattern | `EventLog`, `GaragePanel` click listener |
| Records, sealed interfaces, pattern-matching switch, text blocks | `model`, `Protocol`, `ClientHandler`, `Database` |

## Project layout

```
src/main/java/io/github/vid19/garage/
  app/      ServerMain, ClientMain, SimulationController
  core/     Garage, GarageService, SimClock, GarageStats, PricingPolicy, EventLog
  db/       Database, ConnectionPool, GarageRepository, JdbcGarageRepository, InMemoryRepository
  sim/      Simulation, CarGenerator, EntryGate, SimulationConfig
  net/      Protocol, GarageServer, ClientHandler, GarageClient
  gui/      GarageFrame, GaragePanel, OccupancyChart, StatsPanel, ControlPanel, EventLogPanel, RunHistoryDialog
  client/   ReservationClientFrame
  model/    records shared by every layer
  verify/   VerifyAll and the verification programs, ScreenshotTool
```

Design details and invariants are documented in the source Javadocs.
