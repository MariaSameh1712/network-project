package server;

import common.MessageParser;
import common.Protocol;
import files.FileManager;
import files.SharedFile;
import network.NetworkMonitor;
import quiz.AccessManager;
import quiz.QuizManager;
import scoring.ScoreManager;
import session.SessionManager;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Main TCP server for QuizArena.
 * Accepts client connections, delegates each client to {@link ClientHandler}
 * on a dedicated {@link ExecutorService}, runs the periodic heartbeat PING/PONG
 * scheduler, and exposes lifecycle and status listener hooks.
 */
public class QuizServer {

    private static final long SHUTDOWN_TIMEOUT_SECONDS = 3L;
    private static final long IDLE_THREAD_KEEPALIVE_SECONDS = 2L;
    private static final long PING_EXPIRY_NANOS = TimeUnit.SECONDS.toNanos(30L);

    /**
     * Listener interface for observing server lifecycle and client count changes.
     */
    public interface ServerStatusListener {
        /**
         * Called when the server starts or stops.
         *
         * @param running {@code true} if the server is running, {@code false} if stopped
         * @param port    the TCP port configured or bound by the server
         */
        void onServerStatusChanged(boolean running, int port);

        /**
         * Called whenever the number of connected clients changes.
         *
         * @param connectedCount the updated connected client count
         */
        void onClientCountChanged(int connectedCount);
    }

    private static final class PendingPing {
        private final String playerId;
        private final long sendTimeNanos;

        private PendingPing(String playerId, long sendTimeNanos) {
            this.playerId = playerId;
            this.sendTimeNanos = sendTimeNanos;
        }
    }

    private final int port;
    private final ConnectionManager connectionManager;
    private final AccessManager accessManager;
    private final QuizManager quizManager;
    private final SessionManager sessionManager;
    private final FileManager fileManager;
    private final ScoreManager scoreManager;
    private final NetworkMonitor networkMonitor;
    private final FileTransferService fileTransferService;

    private final ConcurrentHashMap<String, PendingPing> pendingPings = new ConcurrentHashMap<>();
    private final AtomicLong pingSequence = new AtomicLong(0L);
    private final AtomicBoolean running = new AtomicBoolean(false);

    private volatile ServerSocket serverSocket;
    private volatile ExecutorService clientExecutor;
    private volatile ScheduledExecutorService heartbeatExecutor;
    private volatile Thread acceptThread;
    private volatile ServerStatusListener statusListener;

    /**
     * Creates a server on the default {@link Protocol#PORT} with default manager instances.
     */
    public QuizServer() {
        this(Protocol.PORT);
    }

    /**
     * Creates a server on the specified TCP port with default manager instances.
     *
     * @param port the TCP port to listen on (0 for an ephemeral port)
     */
    public QuizServer(int port) {
        this(port, new QuizManager());
    }

    private QuizServer(int port, QuizManager quizManager) {
        this(port,
                new AccessManager(),
                quizManager,
                new SessionManager(),
                new FileManager(),
                new ScoreManager(quizManager),
                new NetworkMonitor());
    }

    /**
     * Creates a server with explicitly supplied dependencies.
     *
     * @param port           TCP port to listen on
     * @param accessManager  access code and player registration manager
     * @param quizManager    quiz lifecycle state manager
     * @param sessionManager session deduplication/policy manager
     * @param fileManager    shared file repository manager
     * @param scoreManager   answer grading and scoring manager
     * @param networkMonitor network telemetry monitor
     */
    public QuizServer(int port,
                      AccessManager accessManager,
                      QuizManager quizManager,
                      SessionManager sessionManager,
                      FileManager fileManager,
                      ScoreManager scoreManager,
                      NetworkMonitor networkMonitor) {
        this.port = port;
        this.accessManager = accessManager;
        this.quizManager = quizManager;
        this.sessionManager = sessionManager;
        this.fileManager = fileManager;
        this.scoreManager = scoreManager;
        this.networkMonitor = networkMonitor;
        this.connectionManager = new ConnectionManager();
        this.fileTransferService = new FileTransferService(fileManager, connectionManager);

        this.fileManager.addListener(new FileManager.FileListener() {
            @Override
            public void onFileAdded(SharedFile file) {
                fileTransferService.announceFile(file);
            }

            @Override
            public void onFileRemoved(String fileId) {
                fileTransferService.announceRemoval(fileId);
            }
        });

        this.connectionManager.setCountChangeListener(count -> {
            ServerStatusListener listener = this.statusListener;
            if (listener != null) {
                listener.onClientCountChanged(count);
            }
        });
    }

    /**
     * Registers a listener to receive server status and connection count updates.
     *
     * @param listener the status listener, or {@code null} to clear
     */
    public void setServerStatusListener(ServerStatusListener listener) {
        this.statusListener = listener;
    }

    /**
     * Starts listening for TCP connections and starts the heartbeat scheduler.
     *
     * @throws IOException if the server socket fails to bind
     */
    public synchronized void startServer() throws IOException {
        if (running.get()) {
            return;
        }
        ServerSocket socket = new ServerSocket(port);
        this.serverSocket = socket;
        this.clientExecutor = new ThreadPoolExecutor(
                0,
                Integer.MAX_VALUE,
                IDLE_THREAD_KEEPALIVE_SECONDS,
                TimeUnit.SECONDS,
                new SynchronousQueue<>(),
                namedThreadFactory("QuizServer-Client-"));
        this.heartbeatExecutor = Executors.newSingleThreadScheduledExecutor(
                namedThreadFactory("QuizServer-Heartbeat-"));
        this.fileTransferService.start();
        this.running.set(true);

        this.heartbeatExecutor.scheduleAtFixedRate(
                this::sendHeartbeatPings,
                Protocol.PING_INTERVAL_SECONDS,
                Protocol.PING_INTERVAL_SECONDS,
                TimeUnit.SECONDS
        );

        Thread acceptor = new Thread(this::acceptLoop, "QuizServer-Accept");
        this.acceptThread = acceptor;
        acceptor.start();

        notifyServerStatus(true, getPort());
    }

    private void acceptLoop() {
        while (running.get()) {
            try {
                ServerSocket currentSocket = this.serverSocket;
                if (currentSocket == null || currentSocket.isClosed()) {
                    break;
                }
                Socket clientSocket = currentSocket.accept();
                if (!running.get()) {
                    closeQuietly(clientSocket);
                    break;
                }
                ClientHandler handler = new ClientHandler(
                        clientSocket,
                        connectionManager,
                        accessManager,
                        quizManager,
                        sessionManager,
                        scoreManager,
                        networkMonitor,
                        fileTransferService,
                        this
                );
                connectionManager.addClient(handler);
                ExecutorService executor = this.clientExecutor;
                if (executor != null && !executor.isShutdown()) {
                    executor.execute(handler);
                } else {
                    connectionManager.removeClient(handler);
                    handler.close();
                }
            } catch (SocketException e) {
                if (!running.get()) {
                    break;
                }
            } catch (IOException e) {
                if (!running.get()) {
                    break;
                }
            } catch (Throwable t) {
                // Prevent unexpected errors from crashing the accept loop.
            }
        }
    }

    /**
     * Stops the server, closes all active client connections, and shuts down
     * the client, file-transfer, and heartbeat executors cleanly.
     */
    public synchronized void stopServer() {
        boolean wasRunning = running.getAndSet(false);

        ServerSocket currentSocket = this.serverSocket;
        this.serverSocket = null;
        if (currentSocket != null) {
            try {
                currentSocket.close();
            } catch (IOException ignored) {
                // Ignore close failures during shutdown.
            }
        }

        shutdownExecutor(this.heartbeatExecutor);

        for (ClientHandler client : connectionManager.getAllClients()) {
            try {
                client.close();
            } catch (Exception ignored) {
                // Ignore close errors per client.
            }
        }

        shutdownExecutor(this.clientExecutor);
        this.fileTransferService.shutdown();

        Thread acceptor = this.acceptThread;
        this.acceptThread = null;
        if (acceptor != null && acceptor != Thread.currentThread()) {
            try {
                acceptor.join(TimeUnit.SECONDS.toMillis(SHUTDOWN_TIMEOUT_SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        pendingPings.clear();

        if (wasRunning) {
            notifyServerStatus(false, port);
            ServerStatusListener listener = this.statusListener;
            if (listener != null) {
                try {
                    listener.onClientCountChanged(0);
                } catch (Exception ignored) {
                    // Ignore listener failures.
                }
            }
        }
    }

    /**
     * Returns whether the server is currently running and accepting clients.
     *
     * @return {@code true} if running
     */
    public boolean isRunning() {
        return running.get();
    }

    /**
     * Returns the number of currently connected client sockets.
     *
     * @return connected client count
     */
    public int getConnectedCount() {
        return connectionManager.getConnectedCount();
    }

    /**
     * Returns the bound TCP port if active, or the configured port otherwise.
     *
     * @return the server port
     */
    public int getPort() {
        ServerSocket current = this.serverSocket;
        return (current != null && !current.isClosed()) ? current.getLocalPort() : port;
    }

    /**
     * Returns whether both the client handler executor and file transfer executor have terminated.
     *
     * @return {@code true} if both executors are terminated (or never started)
     */
    public boolean areExecutorsTerminated() {
        boolean clientsDone = (clientExecutor == null || clientExecutor.isTerminated());
        boolean filesDone = fileTransferService.isTerminated();
        boolean heartbeatDone = (heartbeatExecutor == null || heartbeatExecutor.isTerminated());
        return clientsDone && filesDone && heartbeatDone;
    }

    public ConnectionManager getConnectionManager() {
        return connectionManager;
    }

    public FileTransferService getFileTransferService() {
        return fileTransferService;
    }

    public AccessManager getAccessManager() {
        return accessManager;
    }

    public QuizManager getQuizManager() {
        return quizManager;
    }

    public SessionManager getSessionManager() {
        return sessionManager;
    }

    public FileManager getFileManager() {
        return fileManager;
    }

    public ScoreManager getScoreManager() {
        return scoreManager;
    }

    public NetworkMonitor getNetworkMonitor() {
        return networkMonitor;
    }

    /**
     * Sends a periodic PING to every joined client and prunes expired pending pings.
     */
    private void sendHeartbeatPings() {
        if (!running.get()) {
            return;
        }
        try {
            long nowNanos = System.nanoTime();
            pendingPings.entrySet().removeIf(entry -> (nowNanos - entry.getValue().sendTimeNanos) > PING_EXPIRY_NANOS);

            long serverTimeMs = System.currentTimeMillis();
            for (ClientHandler client : connectionManager.getAllClients()) {
                if (!client.isJoined() || client.isClosed()) {
                    continue;
                }
                String playerId = client.getPlayerId();
                if (playerId == null) {
                    continue;
                }
                String pingId = Long.toString(pingSequence.incrementAndGet());
                pendingPings.put(pingId, new PendingPing(playerId, System.nanoTime()));
                String pingMessage = MessageParser.build(Protocol.PING, pingId, Long.toString(serverTimeMs));
                client.sendMessage(pingMessage);
            }
        } catch (Throwable ignored) {
            // Heartbeat loop must never die on an unexpected exception.
        }
    }

    /**
     * Processes a PONG reply from a client, computes RTT, records telemetry,
     * and responds with NET_STATS|latencyMs.
     *
     * @param client the client that sent the PONG
     * @param pingId the ping identifier echoed by the client
     */
    void handlePong(ClientHandler client, String pingId) {
        if (client == null || pingId == null || pingId.isEmpty()) {
            return;
        }
        PendingPing pending = pendingPings.remove(pingId);
        if (pending == null) {
            return;
        }
        String playerId = client.getPlayerId();
        if (playerId == null || !playerId.equals(pending.playerId)) {
            return;
        }
        long rttMs = Math.max(0L, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - pending.sendTimeNanos));
        networkMonitor.recordPingRtt(playerId, rttMs);
        long latencyMs = rttMs / 2L;
        client.sendMessage(MessageParser.build(Protocol.NET_STATS, Long.toString(latencyMs)));
    }

    /**
     * Removes any pending ping entries associated with a disconnecting player.
     *
     * @param playerId the player ID being cleaned up
     */
    void clearPendingPingsForPlayer(String playerId) {
        if (playerId != null) {
            pendingPings.entrySet().removeIf(entry -> playerId.equals(entry.getValue().playerId));
        }
    }

    private void notifyServerStatus(boolean isRunning, int activePort) {
        ServerStatusListener listener = this.statusListener;
        if (listener != null) {
            try {
                listener.onServerStatusChanged(isRunning, activePort);
            } catch (Exception ignored) {
                // Ignore listener failures.
            }
        }
    }

    private static void shutdownExecutor(ExecutorService executor) {
        if (executor == null) {
            return;
        }
        executor.shutdownNow();
        try {
            executor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void closeQuietly(Socket socket) {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // Ignore close failure.
            }
        }
    }

    private static ThreadFactory namedThreadFactory(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + counter.getAndIncrement());
            thread.setDaemon(false);
            return thread;
        };
    }

    /**
     * Standalone entry point to run QuizServer for manual testing.
     *
     * @param args optional port number as args[0]
     * @throws IOException if binding the server socket fails
     */
    public static void main(String[] args) throws IOException {
        int serverPort = Protocol.PORT;
        if (args.length > 0) {
            serverPort = Integer.parseInt(args[0]);
        }
        QuizServer server = new QuizServer(serverPort);
        server.setServerStatusListener(new ServerStatusListener() {
            @Override
            public void onServerStatusChanged(boolean isRunning, int activePort) {
                System.out.println("[QuizServer] running=" + isRunning + " port=" + activePort);
            }

            @Override
            public void onClientCountChanged(int connectedCount) {
                System.out.println("[QuizServer] connectedClients=" + connectedCount);
            }
        });
        Runtime.getRuntime().addShutdownHook(new Thread(server::stopServer, "QuizServer-ShutdownHook"));
        server.startServer();
        System.out.println("[QuizServer] Ready on port " + server.getPort() + ". Press Ctrl+C to stop.");
    }
}
