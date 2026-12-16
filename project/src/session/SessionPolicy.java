package session;

/**
 * Policy governing duplicate participant logins with the same display name.
 */
public enum SessionPolicy {
    /** Reject the new login while keeping the existing session active. */
    BLOCK_NEW,
    /** Close the existing session and accept the new login. */
    REPLACE_OLD
}
