package server;

import common.MessageParser;
import common.Protocol;
import network.NetworkMonitor;
import quiz.AccessManager;
import quiz.QuizManager;
import scoring.ScoreManager;
import session.SessionManager;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Handles a single connected client over TCP using {@link DataInputStream#readUTF()}
 * and {@link DataOutputStream#writeUTF()}.
 */
public class ClientHandler implements Runnable {

    private static final long NANOS_PER_MILLISECOND = TimeUnit.MILLISECONDS.toNanos(1L);

    private final Socket socket;
    private volatile String playerId;
    private volatile String playerName;
    private final String ipAddress;
    private final DataInputStream input;
    private final DataOutputStream output;

    private final ConnectionManager connectionManager;
    private final AccessManager accessManager;
    private final QuizManager quizManager;
    private final SessionManager sessionManager;
    private final ScoreManager scoreManager;
    private final NetworkMonitor networkMonitor;
    private final FileTransferService fileTransferService;
    private final QuizServer quizServer;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    /**
     * Creates a handler bound to an accepted client socket.
     *
     * @param socket              the client TCP socket
     * @param connectionManager   shared connection registry
     * @param accessManager       access code and player ID provider
     * @param quizManager         quiz lifecycle state provider
     * @param sessionManager      session deduplication manager
     * @param scoreManager        answer submission and scoring manager
     * @param networkMonitor      network telemetry collector
     * @param fileTransferService async file streaming service
     * @param quizServer          owning server instance for heartbeat coordination
     * @throws IOException if socket streams cannot be initialized
     */
    public ClientHandler(Socket socket,
                         ConnectionManager connectionManager,
                         AccessManager accessManager,
                         QuizManager quizManager,
                         SessionManager sessionManager,
                         ScoreManager scoreManager,
                         NetworkMonitor networkMonitor,
                         FileTransferService fileTransferService,
                         QuizServer quizServer) throws IOException {
        this.socket = socket;
        InetAddress inetAddress = socket.getInetAddress();
        this.ipAddress = (inetAddress != null) ? inetAddress.getHostAddress() : "unknown";
        this.input = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        this.output = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        this.connectionManager = connectionManager;
        this.accessManager = accessManager;
        this.quizManager = quizManager;
        this.sessionManager = sessionManager;
        this.scoreManager = scoreManager;
        this.networkMonitor = networkMonitor;
        this.fileTransferService = fileTransferService;
        this.quizServer = quizServer;
    }

    /**
     * Main read loop processing incoming UTF messages until disconnect or shutdown.
     * Guarantees cleanup of session, connection registry, telemetry, and socket in {@code finally}.
     */
    @Override
    public void run() {
        try {
            while (!closed.get() && !Thread.currentThread().isInterrupted()) {
                String rawMessage = input.readUTF();
                String currentPlayerId = this.playerId;
                if (currentPlayerId != null) {
                    networkMonitor.recordReceived(currentPlayerId);
                }
                handleIncomingMessage(rawMessage);
            }
        } catch (EOFException ignored) {
            // Normal client disconnect.
        } catch (IOException ignored) {
            // Socket closed or connection reset.
        } catch (Throwable ignored) {
            // Protect server stability from unexpected per-client errors.
        } finally {
            cleanup();
        }
    }

    private void handleIncomingMessage(String rawMessage) {
        String[] parts;
        try {
            parts = MessageParser.parse(rawMessage);
        } catch (IllegalArgumentException e) {
            if (isJoined()) {
                sendMessage(MessageParser.build(Protocol.ERROR, "Malformed message"));
            }
            return;
        }

        if (parts.length == 0) {
            return;
        }

        String type = parts[0];

        if (!isJoined()) {
            // Ignore everything except JOIN until this handler is authenticated and joined.
            if (Protocol.JOIN.equals(type)) {
                handleJoin(parts);
            }
            return;
        }

        switch (type) {
            case Protocol.JOIN:
                sendMessage(MessageParser.build(Protocol.ERROR, "Already joined"));
                break;
            case Protocol.ANSWER:
                handleAnswer(parts);
                break;
            case Protocol.PONG:
                handlePong(parts);
                break;
            case Protocol.FILE_LIST_REQUEST:
                fileTransferService.sendFileList(this);
                break;
            case Protocol.FILE_REQUEST:
                handleFileRequest(parts);
                break;
            default:
                sendMessage(MessageParser.build(Protocol.ERROR, "Unknown message type: " + type));
                break;
        }
    }

    private void handleJoin(String[] parts) {
        if (parts.length != 3) {
            sendMessage(MessageParser.build(
                    Protocol.JOIN_REJECTED,
                    Protocol.NAME_INVALID,
                    "Invalid JOIN format or illegal delimiter in name"));
            return;
        }

        String participantName = parts[1];
        String accessCode = parts[2];

        if (participantName == null || participantName.trim().isEmpty()
                || !MessageParser.isValidField(participantName)) {
            sendMessage(MessageParser.build(
                    Protocol.JOIN_REJECTED,
                    Protocol.NAME_INVALID,
                    "Participant name is invalid"));
            return;
        }

        String trimmedName = participantName.trim();

        if (quizManager != null && quizManager.isQuizRunning()) {
            sendMessage(MessageParser.build(
                    Protocol.JOIN_REJECTED,
                    Protocol.QUIZ_STARTED,
                    "Quiz has already started"));
            return;
        }
        if (quizManager != null && quizManager.isQuizFinished()) {
            sendMessage(MessageParser.build(
                    Protocol.JOIN_REJECTED,
                    Protocol.QUIZ_FINISHED_REASON,
                    "Quiz has already finished"));
            return;
        }

        if (!accessManager.validateAccessCode(accessCode)) {
            sendMessage(MessageParser.build(
                    Protocol.JOIN_REJECTED,
                    Protocol.INVALID_CODE,
                    "Invalid access code"));
            return;
        }

        String candidatePlayerId;
        try {
            candidatePlayerId = accessManager.registerPlayer(trimmedName, ipAddress);
        } catch (AccessManager.AccessRejectedException e) {
            sendMessage(MessageParser.build(
                    Protocol.JOIN_REJECTED,
                    e.getReasonCode(),
                    e.getMessage()));
            return;
        }
        SessionManager.SessionResult result;
        ClientHandler oldHandler = null;

        synchronized (sessionManager) {
            result = sessionManager.tryRegister(trimmedName, ipAddress, candidatePlayerId);
            SessionManager.SessionResult.Status status = result.getStatus();
            if (status == SessionManager.SessionResult.Status.ACCEPTED) {
                this.playerId = candidatePlayerId;
                this.playerName = trimmedName;
                connectionManager.bindPlayer(candidatePlayerId, this);
            } else if (status == SessionManager.SessionResult.Status.REPLACED) {
                oldHandler = connectionManager.getClient(result.getOldPlayerId());
                this.playerId = candidatePlayerId;
                this.playerName = trimmedName;
                connectionManager.bindPlayer(candidatePlayerId, this);
            }
        }

        if (result.getStatus() == SessionManager.SessionResult.Status.BLOCKED) {
            String reason = (result.getReason() != null && !result.getReason().isEmpty())
                    ? result.getReason()
                    : "A session with this name is already active";
            sendMessage(MessageParser.build(
                    Protocol.JOIN_REJECTED,
                    Protocol.DUPLICATE_SESSION,
                    reason));
            return;
        }

        if (result.getStatus() == SessionManager.SessionResult.Status.REPLACED
                && oldHandler != null && oldHandler != this) {
            String reason = (result.getReason() != null && !result.getReason().isEmpty())
                    ? result.getReason()
                    : "Session replaced by a newer login";
            oldHandler.sendMessage(MessageParser.build(Protocol.SESSION_CLOSED, reason));
            oldHandler.close();
        }

        networkMonitor.recordReceived(this.playerId);
        sendMessage(MessageParser.build(Protocol.JOIN_ACCEPTED, this.playerId, this.playerName));
        scoreManager.addPlayer(this.playerId, this.playerName);
    }

    private void handleAnswer(String[] parts) {
        if (parts.length != 3 || parts[1].isEmpty()) {
            sendMessage(MessageParser.build(Protocol.ERROR, "Invalid ANSWER format"));
            return;
        }

        String questionId = parts[1];
        int optionIndex;
        try {
            optionIndex = Integer.parseInt(parts[2]);
        } catch (NumberFormatException e) {
            sendMessage(MessageParser.build(Protocol.ERROR, "Invalid optionIndex"));
            return;
        }

        String boundPlayerId = this.playerId;
        if (boundPlayerId == null) {
            return;
        }

        long startNanos = System.nanoTime();
        boolean accepted = scoreManager.submitAnswer(boundPlayerId, questionId, optionIndex);
        sendMessage(MessageParser.build(
                Protocol.ANSWER_RESULT,
                questionId,
                Boolean.toString(accepted)));
        long elapsedMs = Math.max(0L, (System.nanoTime() - startNanos) / NANOS_PER_MILLISECOND);
        networkMonitor.recordResponseTime(boundPlayerId, elapsedMs);
    }

    private void handlePong(String[] parts) {
        if (parts.length != 2 || parts[1].isEmpty()) {
            sendMessage(MessageParser.build(Protocol.ERROR, "Invalid PONG format"));
            return;
        }
        quizServer.handlePong(this, parts[1]);
    }

    private void handleFileRequest(String[] parts) {
        if (parts.length != 2 || parts[1].isEmpty()) {
            sendMessage(MessageParser.build(Protocol.ERROR, "Invalid FILE_REQUEST format"));
            return;
        }
        fileTransferService.sendFile(this, parts[1]);
    }

    /**
     * Sends a single UTF protocol message to this client.
     * Synchronized to prevent interleaving across heartbeat, file transfer,
     * quiz timer, and handler threads.
     *
     * @param message the formatted protocol message
     */
    public synchronized void sendMessage(String message) {
        if (closed.get() || message == null) {
            return;
        }
        try {
            output.writeUTF(message);
            output.flush();
            String boundPlayerId = this.playerId;
            if (boundPlayerId != null) {
                networkMonitor.recordSent(boundPlayerId);
            }
        } catch (IOException e) {
            close();
        }
    }

    /**
     * Returns the client's IP address string.
     *
     * @return the client IP address
     */
    public String getIpAddress() {
        return ipAddress;
    }

    /**
     * Returns the bound player ID, or {@code null} if the client has not joined yet.
     *
     * @return the player ID
     */
    public String getPlayerId() {
        return playerId;
    }

    /**
     * Returns the bound participant name, or {@code null} if not joined yet.
     *
     * @return the participant name
     */
    public String getPlayerName() {
        return playerName;
    }

    /**
     * Returns whether this handler has successfully completed the JOIN handshake.
     *
     * @return {@code true} if joined
     */
    public boolean isJoined() {
        return playerId != null;
    }

    /**
     * Returns whether this handler has been closed.
     *
     * @return {@code true} if closed
     */
    public boolean isClosed() {
        return closed.get() || socket.isClosed();
    }

    /**
     * Closes the underlying client socket safely.
     * Intentionally unsynchronized so stalled writes can be interrupted immediately.
     */
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // Ignore errors during socket close.
        }
    }

    private void cleanup() {
        close();
        String boundPlayerId = this.playerId;
        if (boundPlayerId != null) {
            try {
                sessionManager.unregister(boundPlayerId);
            } catch (Exception ignored) {
                // Keep cleanup resilient.
            }
            try {
                quizServer.clearPendingPingsForPlayer(boundPlayerId);
            } catch (Exception ignored) {
                // Keep cleanup resilient.
            }
            try {
                networkMonitor.removePlayer(boundPlayerId);
            } catch (Exception ignored) {
                // Keep cleanup resilient.
            }
            // Do NOT call scoreManager.removePlayer(boundPlayerId) on disconnect so results
            // remain available for FINAL_RESULT/leaderboard (must be agreed with Person 4).
        }
        connectionManager.removeClient(this);
    }
}
