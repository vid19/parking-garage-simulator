package io.github.vid19.garage.net;

import io.github.vid19.garage.app.SimulationController;
import io.github.vid19.garage.sim.NamedThreads;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Multithreaded TCP server. One acceptor thread waits for connections and hands each socket to a fixed
 * pool of handler threads, so many clients are served at the same time.
 */
public final class GarageServer implements AutoCloseable {

    private static final int HANDLER_THREADS = 32;

    private final ServerSocket serverSocket;
    private final SimulationController controller;
    private final ExecutorService handlers = Executors.newFixedThreadPool(HANDLER_THREADS, new NamedThreads("client"));
    private final Set<Socket> openSockets = ConcurrentHashMap.newKeySet();
    private final Thread acceptor;

    /** @param port TCP port, or 0 to let the OS choose a free one (useful in tests) */
    public GarageServer(int port, SimulationController controller) throws IOException {
        this.serverSocket = new ServerSocket(port);
        this.controller = controller;
        this.acceptor = new Thread(this::acceptLoop, "acceptor");
        this.acceptor.setDaemon(true);
    }

    public void start() {
        acceptor.start();
    }

    public int port() {
        return serverSocket.getLocalPort();
    }

    public int connectedClients() {
        return openSockets.size();
    }

    private void acceptLoop() {
        while (!serverSocket.isClosed()) {
            try {
                Socket socket = serverSocket.accept();
                socket.setTcpNoDelay(true);
                openSockets.add(socket);
                handlers.submit(new ClientHandler(socket, controller, () -> openSockets.remove(socket)));
            } catch (SocketException e) {
                return; // serverSocket was closed
            } catch (IOException e) {
                System.err.println("Accept failed: " + e);
            }
        }
    }

    @Override
    public void close() {
        try {
            serverSocket.close();
        } catch (IOException ignored) {
            // shutting down
        }
        for (Socket s : openSockets) {
            try {
                s.close();
            } catch (IOException ignored) {
                // shutting down
            }
        }
        handlers.shutdownNow();
    }
}
