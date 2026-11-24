package io.github.vid19.garage.net;

import io.github.vid19.garage.app.SimulationController;
import io.github.vid19.garage.model.BookingResult;
import io.github.vid19.garage.net.Protocol.Book;
import io.github.vid19.garage.net.Protocol.Booked;
import io.github.vid19.garage.net.Protocol.Cancel;
import io.github.vid19.garage.net.Protocol.CheckIn;
import io.github.vid19.garage.net.Protocol.Done;
import io.github.vid19.garage.net.Protocol.Failed;
import io.github.vid19.garage.net.Protocol.GetSnapshot;
import io.github.vid19.garage.net.Protocol.Request;
import io.github.vid19.garage.net.Protocol.Response;
import io.github.vid19.garage.net.Protocol.Snapshot;
import io.github.vid19.garage.sim.Simulation;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;
import java.net.SocketException;

/** Serves one connected client on its own pool thread: read a request, answer it, repeat until disconnect. */
final class ClientHandler implements Runnable {

    private static final int MAX_PLATE = 16;

    private final Socket socket;
    private final SimulationController controller;
    private final Runnable onClose;

    ClientHandler(Socket socket, SimulationController controller, Runnable onClose) {
        this.socket = socket;
        this.controller = controller;
        this.onClose = onClose;
    }

    @Override
    public void run() {
        String who = socket.getRemoteSocketAddress().toString();
        // Create and flush the output stream BEFORE the input stream. Each ObjectInputStream constructor waits
        // for the other side's stream header, so doing it the other way round on both ends deadlocks.
        try (socket;
             ObjectOutputStream out = new ObjectOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {
            out.flush();
            ObjectInputStream in = new ObjectInputStream(new BufferedInputStream(socket.getInputStream()));
            in.setObjectInputFilter(Protocol.FILTER);
            while (!Thread.currentThread().isInterrupted()) {
                Object message = in.readObject();
                Response response = message instanceof Request request
                        ? handle(request)
                        : new Failed("Unknown message type");
                out.writeObject(response);
                out.reset(); // forget sent objects, otherwise later snapshots would be sent as stale references
                out.flush();
            }
        } catch (EOFException | SocketException e) {
            // Client disconnected or the server is shutting down.
        } catch (IOException | ClassNotFoundException e) {
            System.err.println("Client " + who + " failed: " + e);
        } finally {
            onClose.run();
        }
    }

    Response handle(Request request) {
        Simulation sim = controller.current();
        try {
            return switch (request) {
                case Book b -> book(sim, b);
                case Cancel c -> toResponse(sim.cancel(c.reservationId()));
                case CheckIn c -> toResponse(sim.checkIn(c.reservationId()));
                case GetSnapshot g -> new Snapshot(sim.view());
            };
        } catch (RuntimeException e) {
            return new Failed("Server error: " + e.getMessage());
        }
    }

    private static Response book(Simulation sim, Book b) {
        String plate = b.plate() == null ? "" : b.plate().trim().toUpperCase();
        if (plate.isEmpty() || plate.length() > MAX_PLATE) {
            return new Failed("Plate must be 1 to " + MAX_PLATE + " characters");
        }
        if (b.arriveWithinMinutes() < 0 || b.arriveWithinMinutes() > 240) {
            return new Failed("Arrival window must be between 0 and 240 minutes");
        }
        String spot = b.spotId() == null || b.spotId().isBlank() ? null : b.spotId().trim().toUpperCase();
        BookingResult r = sim.reserve(plate, spot, b.arriveWithinMinutes());
        return r.ok() ? new Booked(r.reservation()) : new Failed(r.message());
    }

    private static Response toResponse(BookingResult r) {
        return r.ok() ? new Done(r.message()) : new Failed(r.message());
    }
}
