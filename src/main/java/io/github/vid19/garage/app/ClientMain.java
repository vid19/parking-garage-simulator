package io.github.vid19.garage.app;

import io.github.vid19.garage.client.ReservationClientFrame;
import io.github.vid19.garage.net.Protocol;

import javax.swing.SwingUtilities;

/**
 * Starts the reservation client window. Start several of these at once to show many users booking.
 * Usage: {@code ClientMain [host] [port]} (defaults: localhost 5050).
 */
public final class ClientMain {

    private ClientMain() {
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : Protocol.DEFAULT_PORT;
        SwingUtilities.invokeLater(() -> {
            ServerMain.useNimbus();
            new ReservationClientFrame(host, port).setVisible(true);
        });
    }
}
