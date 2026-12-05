package io.github.vid19.garage.db;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * Embedded Apache Derby database stored in a folder on disk. Creates the schema on first start.
 * Derby runs inside this JVM, so there is no separate server to install.
 */
public final class Database implements AutoCloseable {

    private static final String TABLE_EXISTS = "X0Y32";
    private static final int POOL_SIZE = 8;

    private static final List<String> SCHEMA = List.of(
            """
            CREATE TABLE sim_run (
                id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                started_at TIMESTAMP NOT NULL,
                levels INT NOT NULL,
                spots_per_level INT NOT NULL,
                arrivals_per_hour DOUBLE NOT NULL)""",
            """
            CREATE TABLE spot (
                run_id BIGINT NOT NULL REFERENCES sim_run(id),
                spot_id VARCHAR(16) NOT NULL,
                state VARCHAR(10) NOT NULL,
                version INT NOT NULL DEFAULT 0,
                PRIMARY KEY (run_id, spot_id))""",
            """
            CREATE TABLE reservation (
                id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                run_id BIGINT NOT NULL,
                spot_id VARCHAR(16) NOT NULL,
                plate VARCHAR(16) NOT NULL,
                created_sim DOUBLE NOT NULL,
                expires_sim DOUBLE NOT NULL,
                status VARCHAR(12) NOT NULL,
                FOREIGN KEY (run_id, spot_id) REFERENCES spot(run_id, spot_id))""",
            """
            CREATE TABLE parking_session (
                id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                run_id BIGINT NOT NULL REFERENCES sim_run(id),
                spot_id VARCHAR(16),
                plate VARCHAR(16) NOT NULL,
                kind VARCHAR(10) NOT NULL,
                outcome VARCHAR(12) NOT NULL,
                arrived_sim DOUBLE NOT NULL,
                parked_sim DOUBLE,
                left_sim DOUBLE,
                wait_minutes DOUBLE)""",
            """
            CREATE TABLE payment (
                id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                session_id BIGINT NOT NULL REFERENCES parking_session(id),
                amount_cents BIGINT NOT NULL,
                surge BOOLEAN NOT NULL)""",
            """
            CREATE TABLE occupancy_sample (
                run_id BIGINT NOT NULL REFERENCES sim_run(id),
                sim_minute DOUBLE NOT NULL,
                occupied INT NOT NULL,
                reserved INT NOT NULL,
                queue_length INT NOT NULL)""");

    private final String url;
    private final ConnectionPool pool;

    private Database(String url, ConnectionPool pool) {
        this.url = url;
        this.pool = pool;
    }

    /** Opens (creating if needed) the database in {@code folder}. */
    public static Database open(Path folder) {
        try {
            Path abs = folder.toAbsolutePath();
            Files.createDirectories(abs.getParent());
            System.setProperty("derby.stream.error.file", abs.getParent().resolve("derby.log").toString());
            // Hand out generated ids in blocks of 1000 instead of 100. Refilling the block briefly locks a
            // Derby catalog row; under heavy concurrent inserts that refill was timing out.
            if (System.getProperty("derby.language.sequence.preallocator") == null) {
                System.setProperty("derby.language.sequence.preallocator", "1000");
            }
            String url = "jdbc:derby:" + abs + ";create=true";
            Database db = new Database("jdbc:derby:" + abs, new ConnectionPool(url, POOL_SIZE));
            db.createSchemaIfMissing();
            return db;
        } catch (Exception e) {
            throw new DataAccessException("Could not open database at " + folder + ": " + e.getMessage(), e);
        }
    }

    public ConnectionPool pool() {
        return pool;
    }

    private void createSchemaIfMissing() {
        pool.inTransaction(c -> {
            try (Statement st = c.createStatement()) {
                for (String ddl : SCHEMA) {
                    try {
                        st.executeUpdate(ddl);
                    } catch (SQLException e) {
                        if (!TABLE_EXISTS.equals(e.getSQLState())) {
                            throw e;
                        }
                    }
                }
            }
            return null;
        });
    }

    @Override
    public void close() {
        pool.close();
        try {
            DriverManager.getConnection(url + ";shutdown=true").close();
        } catch (SQLException expected) {
            // SQLState 08006 means "database shut down normally".
        }
    }
}
