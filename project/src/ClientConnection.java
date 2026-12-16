package client;

import common.Protocol;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.SwingUtilities;

/**
 * Socket communication of the participant application.
 * - One message = one writeUTF() / readUTF().
 * - A background thread reads messages; the GUI is never blocked.
 * - PING is answered with PONG immediately on the receiver thread (network analyzer).
 */
public class ClientConnection {
    public interface MessageListener { void onMessage(String[] parts); }

    private static final class Registered {
        final MessageListener listener;
        final boolean onEventThread;
        Registered(MessageListener l, boolean edt) { listener = l; onEventThread = edt; }
    }

    private Socket socket;
    private DataInputStream input;
    private DataOutputStream output;
    private final Object writeLock = new Object();
    private final List<Registered> listeners = new CopyOnWriteArrayList<>();
    private volatile boolean connected;
    private volatile Runnable disconnectListener;

    /** Connects and starts the receiver thread. Throws IOException if the server cannot be reached. */
    public void connect(String host, int port) throws IOException {
        Socket s = new Socket();
        s.connect(new InetSocketAddress(host, port), 4000);
        s.setTcpNoDelay(true);
        socket = s;
        input = new DataInputStream(s.getInputStream());
        output = new DataOutputStream(s.getOutputStream());
        connected = true;
        Thread t = new Thread(this::receiveMessage, "client-receiver");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Receiver loop (runs on its own thread, started by connect()).
     * Reads one complete message per readUTF() until the connection ends.
     */
    public void receiveMessage() {
        try {
            while (connected) {
                String message = input.readUTF();
                String[] parts = Msg.parse(message);
                if (Protocol.PING.equals(Msg.type(parts))) {
                    sendMessage(Msg.build(Protocol.PONG, Msg.get(parts, 1)));
                    continue;
                }
                dispatch(parts);
            }
        } catch (IOException e) {
            handleDisconnect();
        }
    }

    private void dispatch(String[] parts) {
        for (Registered r : listeners) {
            if (r.onEventThread) {
                SwingUtilities.invokeLater(() -> safeCall(r.listener, parts));
            } else {
                safeCall(r.listener, parts);
            }
        }
    }

    private void safeCall(MessageListener l, String[] parts) {
        try { l.onMessage(parts); } catch (RuntimeException ex) { ex.printStackTrace(); }
    }

    /** Sends one message. Returns false if the connection is not available. */
    public boolean sendMessage(String message) {
        if (!connected) return false;
        try {
            synchronized (writeLock) {
                output.writeUTF(message);
                output.flush();
            }
            return true;
        } catch (IOException e) {
            handleDisconnect();
            return false;
        }
    }

    public void addListener(MessageListener listener, boolean onEventThread) {
        listeners.add(new Registered(listener, onEventThread));
    }

    /** Called once, on the Event Dispatch Thread, when the connection is lost unexpectedly. */
    public void setDisconnectListener(Runnable r) { disconnectListener = r; }

    public boolean isConnected() { return connected; }

    private void handleDisconnect() {
        if (!connected) return;
        connected = false;
        closeQuietly();
        Runnable r = disconnectListener;
        if (r != null) SwingUtilities.invokeLater(r);
    }

    /** Closes the connection on purpose (no disconnect callback). */
    public void disconnect() {
        connected = false;
        disconnectListener = null;
        closeQuietly();
    }

    private void closeQuietly() {
        try { if (socket != null) socket.close(); } catch (IOException ignored) { }
    }
}
