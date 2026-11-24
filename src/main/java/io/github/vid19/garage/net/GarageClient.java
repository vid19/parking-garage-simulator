package io.github.vid19.garage.net;

import io.github.vid19.garage.net.Protocol.Request;
import io.github.vid19.garage.net.Protocol.Response;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;

/** Client side of the protocol. {@link #send} is synchronized so several threads can share one connection. */
public final class GarageClient implements AutoCloseable {

    private final Socket socket;
    private final ObjectOutputStream out;
    private final ObjectInputStream in;

    public GarageClient(String host, int port) throws IOException {
        this.socket = new Socket(host, port);
        socket.setTcpNoDelay(true);
        socket.setSoTimeout(15_000);
        this.out = new ObjectOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        out.flush(); // send our stream header first; see ClientHandler for why the order matters
        this.in = new ObjectInputStream(new BufferedInputStream(socket.getInputStream()));
        in.setObjectInputFilter(Protocol.FILTER);
    }

    public synchronized Response send(Request request) throws IOException {
        out.writeObject(request);
        out.reset();
        out.flush();
        try {
            return (Response) in.readObject();
        } catch (ClassNotFoundException e) {
            throw new IOException("Unexpected reply from server", e);
        }
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
