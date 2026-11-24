package io.github.vid19.garage.db;

import io.github.vid19.garage.model.OccupancySample;
import io.github.vid19.garage.model.RunSummary;
import io.github.vid19.garage.model.SpotState;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** JDBC implementation of {@link GarageRepository} on top of {@link Database}. */
public final class JdbcGarageRepository implements GarageRepository {

    private final Database db;
    private final ConnectionPool pool;

    public JdbcGarageRepository(Database db) {
        this.db = db;
        this.pool = db.pool();
    }

    @Override
    public long startRun(int levels, int spotsPerLevel, double arrivalsPerHour, List<String> spotIds) {
        return pool.inTransaction(c -> {
            long runId;
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO sim_run (started_at, levels, spots_per_level, arrivals_per_hour) VALUES (?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setTimestamp(1, Timestamp.from(Instant.now()));
                ps.setInt(2, levels);
                ps.setInt(3, spotsPerLevel);
                ps.setDouble(4, arrivalsPerHour);
                ps.executeUpdate();
                runId = generatedKey(ps);
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO spot (run_id, spot_id, state) VALUES (?, ?, 'FREE')")) {
                for (String id : spotIds) {
                    ps.setLong(1, runId);
                    ps.setString(2, id);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return runId;
        });
    }

    @Override
    public long parkWalkIn(long runId, String spotId, String plate, double arrivedAt, double parkedAt) {
        return pool.inTransaction(c -> {
            moveSpot(c, runId, spotId, SpotState.FREE, SpotState.OCCUPIED);
            return insertSession(c, runId, spotId, plate, "WALK_IN", arrivedAt, parkedAt);
        });
    }

    @Override
    public void recordTurnedAway(long runId, String plate, double arrivedAt, double gaveUpAt) {
        pool.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO parking_session (run_id, plate, kind, outcome, arrived_sim, left_sim, wait_minutes)
                    VALUES (?, ?, 'WALK_IN', 'TURNED_AWAY', ?, ?, ?)""")) {
                ps.setLong(1, runId);
                ps.setString(2, plate);
                ps.setDouble(3, arrivedAt);
                ps.setDouble(4, gaveUpAt);
                ps.setDouble(5, gaveUpAt - arrivedAt);
                ps.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public void depart(long runId, long sessionId, String spotId, double leftAt, long amountCents, boolean surge) {
        pool.inTransaction(c -> {
            moveSpot(c, runId, spotId, SpotState.OCCUPIED, SpotState.FREE);
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE parking_session SET outcome = 'DEPARTED', left_sim = ? WHERE id = ? AND outcome = 'PARKED'")) {
                ps.setDouble(1, leftAt);
                ps.setLong(2, sessionId);
                expectOneRow(ps.executeUpdate(), "Session " + sessionId + " is not open");
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO payment (session_id, amount_cents, surge) VALUES (?, ?, ?)")) {
                ps.setLong(1, sessionId);
                ps.setLong(2, amountCents);
                ps.setBoolean(3, surge);
                ps.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public long reserve(long runId, String spotId, String plate, double createdAt, double expiresAt) {
        return pool.inTransaction(c -> {
            moveSpot(c, runId, spotId, SpotState.FREE, SpotState.RESERVED);
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO reservation (run_id, spot_id, plate, created_sim, expires_sim, status)
                    VALUES (?, ?, ?, ?, ?, 'BOOKED')""", Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, runId);
                ps.setString(2, spotId);
                ps.setString(3, plate);
                ps.setDouble(4, createdAt);
                ps.setDouble(5, expiresAt);
                ps.executeUpdate();
                return generatedKey(ps);
            }
        });
    }

    @Override
    public long checkIn(long runId, long reservationId, String spotId, String plate, double now) {
        return pool.inTransaction(c -> {
            setReservationStatus(c, reservationId, "CHECKED_IN");
            moveSpot(c, runId, spotId, SpotState.RESERVED, SpotState.OCCUPIED);
            return insertSession(c, runId, spotId, plate, "RESERVED", now, now);
        });
    }

    @Override
    public void releaseReservation(long runId, long reservationId, String spotId, String finalStatus) {
        pool.inTransaction(c -> {
            setReservationStatus(c, reservationId, finalStatus);
            moveSpot(c, runId, spotId, SpotState.RESERVED, SpotState.FREE);
            return null;
        });
    }

    @Override
    public void recordSample(long runId, OccupancySample s) {
        pool.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO occupancy_sample (run_id, sim_minute, occupied, reserved, queue_length) VALUES (?, ?, ?, ?, ?)")) {
                ps.setLong(1, runId);
                ps.setDouble(2, s.simMinute());
                ps.setInt(3, s.occupied());
                ps.setInt(4, s.reserved());
                ps.setInt(5, s.queueLength());
                ps.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public Map<String, SpotState> spotStates(long runId) {
        return pool.inTransaction(c -> {
            Map<String, SpotState> out = new LinkedHashMap<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT spot_id, state FROM spot WHERE run_id = ? ORDER BY spot_id")) {
                ps.setLong(1, runId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.put(rs.getString(1), SpotState.valueOf(rs.getString(2)));
                    }
                }
            }
            return out;
        });
    }

    @Override
    public List<OccupancySample> samples(long runId) {
        return pool.inTransaction(c -> {
            List<OccupancySample> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT sim_minute, occupied, reserved, queue_length FROM occupancy_sample WHERE run_id = ? ORDER BY sim_minute")) {
                ps.setLong(1, runId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(new OccupancySample(rs.getDouble(1), rs.getInt(2), rs.getInt(3), rs.getInt(4)));
                    }
                }
            }
            return out;
        });
    }

    @Override
    public List<RunSummary> runSummaries() {
        String sql = """
                SELECT r.id, r.started_at, r.levels, r.spots_per_level, r.arrivals_per_hour,
                    (SELECT COUNT(*) FROM parking_session s WHERE s.run_id = r.id AND s.outcome <> 'TURNED_AWAY'),
                    (SELECT COUNT(*) FROM parking_session s WHERE s.run_id = r.id AND s.outcome = 'TURNED_AWAY'),
                    (SELECT COUNT(*) FROM reservation v WHERE v.run_id = r.id),
                    (SELECT COALESCE(SUM(p.amount_cents), 0) FROM payment p
                        JOIN parking_session s ON p.session_id = s.id WHERE s.run_id = r.id),
                    (SELECT COALESCE(AVG(s.wait_minutes), 0) FROM parking_session s
                        WHERE s.run_id = r.id AND s.kind = 'WALK_IN' AND s.outcome <> 'TURNED_AWAY')
                FROM sim_run r ORDER BY r.id DESC""";
        return pool.inTransaction(c -> {
            List<RunSummary> out = new ArrayList<>();
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
                while (rs.next()) {
                    out.add(new RunSummary(rs.getLong(1), rs.getTimestamp(2).toLocalDateTime().withNano(0).toString(),
                            rs.getInt(3), rs.getInt(4), rs.getDouble(5), rs.getInt(6), rs.getInt(7), rs.getInt(8),
                            rs.getLong(9), rs.getDouble(10)));
                }
            }
            return out;
        });
    }

    @Override
    public void close() {
        db.close();
    }

    // ---- helpers ----

    /** The heart of database-level atomicity: change state only if the row is still in the state we expect. */
    private static void moveSpot(Connection c, long runId, String spotId, SpotState from, SpotState to)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE spot SET state = ?, version = version + 1 WHERE run_id = ? AND spot_id = ? AND state = ?")) {
            ps.setString(1, to.name());
            ps.setLong(2, runId);
            ps.setString(3, spotId);
            ps.setString(4, from.name());
            expectOneRow(ps.executeUpdate(), "Spot %s is not %s".formatted(spotId, from));
        }
    }

    private static void setReservationStatus(Connection c, long reservationId, String status) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE reservation SET status = ? WHERE id = ? AND status = 'BOOKED'")) {
            ps.setString(1, status);
            ps.setLong(2, reservationId);
            expectOneRow(ps.executeUpdate(), "Reservation " + reservationId + " is not BOOKED");
        }
    }

    private static long insertSession(Connection c, long runId, String spotId, String plate, String kind,
                                      double arrivedAt, double parkedAt) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO parking_session (run_id, spot_id, plate, kind, outcome, arrived_sim, parked_sim, wait_minutes)
                VALUES (?, ?, ?, ?, 'PARKED', ?, ?, ?)""", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, runId);
            ps.setString(2, spotId);
            ps.setString(3, plate);
            ps.setString(4, kind);
            ps.setDouble(5, arrivedAt);
            ps.setDouble(6, parkedAt);
            ps.setDouble(7, parkedAt - arrivedAt);
            ps.executeUpdate();
            return generatedKey(ps);
        }
    }

    private static void expectOneRow(int updated, String message) {
        if (updated != 1) {
            throw new StaleStateException(message);
        }
    }

    private static long generatedKey(PreparedStatement ps) throws SQLException {
        try (ResultSet keys = ps.getGeneratedKeys()) {
            if (!keys.next()) {
                throw new SQLException("No generated key returned");
            }
            return keys.getLong(1);
        }
    }
}
