package server;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntConsumer;

/**
 * Thread-safe registry of connected clients supporting lookup by player ID
 * and resilient message broadcasting.
 */
public class ConnectionManager {

    private final Set<ClientHandler> clients = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, ClientHandler> clientsByPlayerId = new ConcurrentHashMap<>();
    private volatile IntConsumer countChangeListener;

    /**
     * Sets a listener notified whenever the connected client count changes.
     *
     * @param listener consumer receiving the updated connected client count
     */
    public void setCountChangeListener(IntConsumer listener) {
        this.countChangeListener = listener;
    }

    /**
     * Registers a newly connected client handler.
     * If the handler already has a bound player ID, it is also indexed by player ID.
     *
     * @param client the client handler to add
     */
    public void addClient(ClientHandler client) {
        if (client == null) {
            return;
        }
        boolean added = clients.add(client);
        String playerId = client.getPlayerId();
        if (playerId != null) {
            clientsByPlayerId.put(playerId, client);
        }
        if (added) {
            notifyCountChanged();
        }
    }

    /**
     * Associates a joined player ID with an active client handler.
     *
     * @param playerId the unique player identifier
     * @param client   the client handler bound to that player
     */
    public void bindPlayer(String playerId, ClientHandler client) {
        if (playerId != null && client != null) {
            clientsByPlayerId.put(playerId, client);
        }
    }

    /**
     * Removes a client handler from both the connection set and the player ID index.
     * Safe to call multiple times.
     *
     * @param client the client handler to remove
     */
    public void removeClient(ClientHandler client) {
        if (client == null) {
            return;
        }
        String playerId = client.getPlayerId();
        if (playerId != null) {
            clientsByPlayerId.remove(playerId, client);
        }
        boolean removed = clients.remove(client);
        if (removed) {
            notifyCountChanged();
        }
    }

    /**
     * Broadcasts a protocol message to all currently joined clients.
     * Disconnects or write errors on individual clients are isolated so other
     * clients continue receiving the broadcast.
     *
     * @param message the formatted protocol message to send
     */
    public void broadcast(String message) {
        if (message == null) {
            return;
        }
        for (ClientHandler client : clients) {
            if (client.isJoined() && !client.isClosed()) {
                try {
                    client.sendMessage(message);
                } catch (Exception ignored) {
                    // Individual client write failures must not interrupt broadcast.
                }
            }
        }
    }

    /**
     * Looks up a joined client handler by its bound player ID.
     *
     * @param playerId the player ID to look up
     * @return the matching {@link ClientHandler}, or {@code null} if not connected
     */
    public ClientHandler getClient(String playerId) {
        if (playerId == null) {
            return null;
        }
        return clientsByPlayerId.get(playerId);
    }

    /**
     * Returns an unmodifiable snapshot of all currently connected client handlers.
     *
     * @return collection of active client handlers
     */
    public Collection<ClientHandler> getAllClients() {
        return Collections.unmodifiableList(new ArrayList<>(clients));
    }

    /**
     * Returns the number of currently connected client sockets.
     *
     * @return connected client count
     */
    public int getConnectedCount() {
        return clients.size();
    }

    private void notifyCountChanged() {
        IntConsumer listener = this.countChangeListener;
        if (listener != null) {
            try {
                listener.accept(clients.size());
            } catch (Exception ignored) {
                // Listener errors must never crash connection management.
            }
        }
    }
}
