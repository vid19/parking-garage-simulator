package io.github.vid19.garage.net;

import io.github.vid19.garage.model.GarageView;
import io.github.vid19.garage.model.Reservation;

import java.io.ObjectInputFilter;
import java.io.Serializable;

/**
 * Messages between reservation clients and the garage server. Each message is a record sent with Java
 * object serialization over a TCP socket: the client writes one {@link Request}, the server answers with
 * one {@link Response}.
 *
 * <p>The interfaces are {@code sealed}, so a {@code switch} over them is checked for completeness by the
 * compiler: adding a new request type without handling it is a compile error.
 */
public final class Protocol {

    public static final int DEFAULT_PORT = 5050;

    /**
     * Deserializing untrusted bytes can run attacker-chosen code, so both ends only accept our own
     * classes plus the JDK basics records and lists need. Everything else is rejected.
     *
     * <p>Only per-object limits are used (nesting depth, array length). The stream-wide limits
     * {@code maxrefs} and {@code maxbytes} count across the whole life of a connection, so a client that
     * polls once a second would hit them after a few minutes and be disconnected.
     */
    public static final ObjectInputFilter FILTER = ObjectInputFilter.Config.createFilter(
            "maxdepth=20;maxarray=100000;"
                    + "io.github.vid19.garage.net.*;io.github.vid19.garage.model.*;java.lang.*;java.util.*;!*");

    private Protocol() {
    }

    public sealed interface Request extends Serializable permits Book, Cancel, CheckIn, GetSnapshot {
    }

    /** Reserve a spot. {@code spotId} may be null for "any free spot". */
    public record Book(String plate, String spotId, double arriveWithinMinutes) implements Request {
    }

    public record Cancel(long reservationId) implements Request {
    }

    public record CheckIn(long reservationId) implements Request {
    }

    public record GetSnapshot() implements Request {
    }

    public sealed interface Response extends Serializable permits Booked, Done, Failed, Snapshot {
    }

    public record Booked(Reservation reservation) implements Response {
    }

    public record Done(String message) implements Response {
    }

    public record Failed(String reason) implements Response {
    }

    public record Snapshot(GarageView view) implements Response {
    }
}
