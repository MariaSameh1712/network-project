package session;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Thread-safe manager tracking active participant sessions, enforcing
 * duplicate-login policy ({@link SessionPolicy}), and recording bounded security events.
 * Student identity is the trimmed, case-insensitive display name.
 */
public class SessionManager {

    /** Maximum number of recent security events retained in memory. */
    public static final int MAX_SECURITY_LOG_ENTRIES = 50;

    /**
     * Outcome of an atomic {@link #tryRegister(String, String, String)} attempt.
     */
    public static final class SessionResult {

        public enum Status {
            ACCEPTED,
            BLOCKED,
            REPLACED
        }

        private final Status status;
        private final String oldPlayerId;
        private final String reason;

        private SessionResult(Status status, String oldPlayerId, String reason) {
            this.status = status;
            this.oldPlayerId = oldPlayerId;
            this.reason = reason;
        }

        public static SessionResult accepted() {
            return new SessionResult(Status.ACCEPTED, null, null);
        }

        public static SessionResult blocked(String reason) {
            return new SessionResult(Status.BLOCKED, null, reason);
        }

        public static SessionResult replaced(String oldPlayerId, String reason) {
            return new SessionResult(Status.REPLACED, oldPlayerId, reason);
        }

        public Status getStatus() {
            return status;
        }

        public String getOldPlayerId() {
            return oldPlayerId;
        }

        public String getReason() {
            return reason;
        }
    }

    private final Map<String, SessionInfo> sessionsByIdentity = new LinkedHashMap<>();
    private final Map<String, String> identityByPlayerId = new HashMap<>();
    private final Deque<SecurityEvent> securityLog = new ArrayDeque<>();
    private SessionPolicy policy = SessionPolicy.BLOCK_NEW;
    private int blockedAttempts = 0;

    /**
     * Atomically registers a participant session or handles a duplicate-name conflict
     * according to the active {@link SessionPolicy}.
     *
     * @param name        participant display name (trimmed, case-insensitive identity)
     * @param ipAddress   client IP address
     * @param newPlayerId newly assigned participant ID
     * @return {@link SessionResult} describing {@code ACCEPTED}, {@code BLOCKED}, or {@code REPLACED}
     * @throws IllegalArgumentException if {@code name} or {@code newPlayerId} is null or blank
     */
    public synchronized SessionResult tryRegister(String name, String ipAddress, String newPlayerId) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Participant name must not be null or empty");
        }
        if (newPlayerId == null || newPlayerId.trim().isEmpty()) {
            throw new IllegalArgumentException("newPlayerId must not be null or empty");
        }

        String trimmedName = name.trim();
        String identityKey = trimmedName.toLowerCase(Locale.ROOT);
        String safeIp = (ipAddress != null && !ipAddress.trim().isEmpty()) ? ipAddress.trim() : "unknown";
        long now = System.currentTimeMillis();

        SessionInfo existing = sessionsByIdentity.get(identityKey);
        if (existing == null) {
            SessionInfo info = new SessionInfo(newPlayerId, trimmedName, safeIp, now);
            sessionsByIdentity.put(identityKey, info);
            identityByPlayerId.put(newPlayerId, identityKey);
            return SessionResult.accepted();
        }

        if (policy == SessionPolicy.BLOCK_NEW) {
            blockedAttempts++;
            appendSecurityEvent(new SecurityEvent(
                    now,
                    existing.getPlayerName(),
                    safeIp,
                    existing.getIpAddress(),
                    SecurityEvent.ACTION_BLOCKED));
            String reason = "Duplicate session detected. "
                    + existing.getPlayerName()
                    + " is already signed in from another device ("
                    + existing.getIpAddress()
                    + ").";
            return SessionResult.blocked(reason);
        }

        // REPLACE_OLD: swap out the old playerId while preventing stale unregister from removing the new session.
        String oldPlayerId = existing.getPlayerId();
        identityByPlayerId.remove(oldPlayerId);

        SessionInfo replacement = new SessionInfo(newPlayerId, trimmedName, safeIp, now);
        sessionsByIdentity.put(identityKey, replacement);
        identityByPlayerId.put(newPlayerId, identityKey);

        appendSecurityEvent(new SecurityEvent(
                now,
                existing.getPlayerName(),
                safeIp,
                existing.getIpAddress(),
                SecurityEvent.ACTION_REPLACED));
        String reason = "Your session was closed because this account signed in from another device ("
                + safeIp + ").";
        return SessionResult.replaced(oldPlayerId, reason);
    }

    /**
     * Releases the session belonging to {@code playerId}.
     * If {@code playerId} was already replaced by a newer session, this call is a safe no-op
     * and does not remove the newer session.
     *
     * @param playerId the disconnecting participant ID
     */
    public synchronized void unregister(String playerId) {
        if (playerId == null) {
            return;
        }
        String identityKey = identityByPlayerId.remove(playerId);
        if (identityKey == null) {
            return;
        }
        SessionInfo current = sessionsByIdentity.get(identityKey);
        if (current != null && playerId.equals(current.getPlayerId())) {
            sessionsByIdentity.remove(identityKey);
        }
    }

    public synchronized void setPolicy(SessionPolicy policy) {
        if (policy == null) {
            throw new IllegalArgumentException("SessionPolicy must not be null");
        }
        this.policy = policy;
    }

    public synchronized SessionPolicy getPolicy() {
        return policy;
    }

    /**
     * Returns an unmodifiable snapshot copy of all active sessions.
     */
    public synchronized List<SessionInfo> getActiveSessions() {
        return Collections.unmodifiableList(new ArrayList<>(sessionsByIdentity.values()));
    }

    /**
     * Returns an unmodifiable snapshot copy of the most recent security events (newest first).
     */
    public synchronized List<SecurityEvent> getSecurityLog() {
        return Collections.unmodifiableList(new ArrayList<>(securityLog));
    }

    public synchronized int getBlockedAttempts() {
        return blockedAttempts;
    }

    private void appendSecurityEvent(SecurityEvent event) {
        securityLog.addFirst(event);
        while (securityLog.size() > MAX_SECURITY_LOG_ENTRIES) {
            securityLog.removeLast();
        }
    }
}
