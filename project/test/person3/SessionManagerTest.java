package person3;

import session.SecurityEvent;
import session.SessionInfo;
import session.SessionManager;
import session.SessionPolicy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Unit and concurrency tests for {@link SessionManager}, {@link SessionPolicy},
 * {@link SessionInfo}, and {@link SecurityEvent}.
 */
public final class SessionManagerTest {

    private SessionManagerTest() {
    }

    public static void runAll(TestRunner t) {
        testTwoSimultaneousSameNameBlockNew(t);
        testFiftySimultaneousJoinsRepeated(t);
        testReplaceOldAndStaleUnregister(t);
        testRejoinAfterUnregisterAndBoundedSecurityLog(t);
    }

    private static void testTwoSimultaneousSameNameBlockNew(TestRunner t) {
        SessionManager sm = new SessionManager();
        t.checkEquals("Default policy is BLOCK_NEW", SessionPolicy.BLOCK_NEW, sm.getPolicy());

        SessionManager.SessionResult r1 = sm.tryRegister("Omar", "10.0.0.1", "P-001");
        SessionManager.SessionResult r2 = sm.tryRegister("  omar  ", "10.0.0.2", "P-002");

        t.checkEquals("First join ACCEPTED", SessionManager.SessionResult.Status.ACCEPTED, r1.getStatus());
        t.checkEquals("Second case-insensitive join BLOCKED",
                SessionManager.SessionResult.Status.BLOCKED, r2.getStatus());
        t.checkEquals("Active sessions count is 1", 1, sm.getActiveSessions().size());
        t.checkEquals("Blocked attempts is 1", 1, sm.getBlockedAttempts());
        t.checkEquals("Security log size is 1", 1, sm.getSecurityLog().size());
        SecurityEvent ev = sm.getSecurityLog().get(0);
        t.checkEquals("Event action BLOCKED", SecurityEvent.ACTION_BLOCKED, ev.getAction());
        t.checkEquals("Event newIp", "10.0.0.2", ev.getNewIp());
        t.checkEquals("Event existingIp", "10.0.0.1", ev.getExistingIp());
    }

    private static void testFiftySimultaneousJoinsRepeated(TestRunner t) {
        final int threads = 50;
        final int repetitions = 20;
        boolean allRunsExact = true;

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (int run = 0; run < repetitions; run++) {
                SessionManager sm = new SessionManager();
                CountDownLatch ready = new CountDownLatch(threads);
                CountDownLatch go = new CountDownLatch(1);
                List<Future<SessionManager.SessionResult>> futures = new ArrayList<>(threads);

                for (int i = 0; i < threads; i++) {
                    final int idx = i;
                    Callable<SessionManager.SessionResult> task = () -> {
                        ready.countDown();
                        go.await(5, TimeUnit.SECONDS);
                        String variant = (idx % 2 == 0) ? "Amira" : "  amira ";
                        return sm.tryRegister(variant, "192.168.1." + (10 + idx), "P-" + idx);
                    };
                    futures.add(pool.submit(task));
                }

                ready.await(5, TimeUnit.SECONDS);
                go.countDown();

                int accepted = 0;
                int blocked = 0;
                for (Future<SessionManager.SessionResult> f : futures) {
                    SessionManager.SessionResult res = f.get(5, TimeUnit.SECONDS);
                    if (res.getStatus() == SessionManager.SessionResult.Status.ACCEPTED) {
                        accepted++;
                    } else if (res.getStatus() == SessionManager.SessionResult.Status.BLOCKED) {
                        blocked++;
                    }
                }

                if (accepted != 1 || blocked != threads - 1
                        || sm.getActiveSessions().size() != 1
                        || sm.getBlockedAttempts() != threads - 1) {
                    allRunsExact = false;
                    break;
                }
            }
        } catch (Exception e) {
            t.fail("50-thread simultaneous join threw exception: " + e);
            return;
        } finally {
            pool.shutdownNow();
        }

        t.check("50 simultaneous joins x 20 runs: strictly 1 ACCEPTED and 49 BLOCKED each time",
                allRunsExact);
    }

    private static void testReplaceOldAndStaleUnregister(TestRunner t) {
        SessionManager sm = new SessionManager();
        sm.setPolicy(SessionPolicy.REPLACE_OLD);
        t.checkEquals("Policy switched to REPLACE_OLD", SessionPolicy.REPLACE_OLD, sm.getPolicy());

        SessionManager.SessionResult r1 = sm.tryRegister("Youssef", "10.0.0.10", "P-001");
        t.checkEquals("Initial join ACCEPTED", SessionManager.SessionResult.Status.ACCEPTED, r1.getStatus());

        SessionManager.SessionResult r2 = sm.tryRegister("youssef", "10.0.0.20", "P-002");
        t.checkEquals("Second join REPLACED", SessionManager.SessionResult.Status.REPLACED, r2.getStatus());
        t.checkEquals("REPLACED returns oldPlayerId", "P-001", r2.getOldPlayerId());
        t.checkEquals("Blocked attempts stays 0 on replace", 0, sm.getBlockedAttempts());

        // Stale unregister for P-001 must NOT remove P-002
        sm.unregister("P-001");
        List<SessionInfo> active = sm.getActiveSessions();
        t.checkEquals("Active session count still 1 after stale unregister", 1, active.size());
        t.checkEquals("Active session still belongs to P-002", "P-002", active.get(0).getPlayerId());
        t.checkEquals("Active session IP updated to 10.0.0.20", "10.0.0.20", active.get(0).getIpAddress());

        List<SecurityEvent> log = sm.getSecurityLog();
        t.checkEquals("Security log has 1 REPLACED event", 1, log.size());
        t.checkEquals("Event action REPLACED", SecurityEvent.ACTION_REPLACED, log.get(0).getAction());
    }

    private static void testRejoinAfterUnregisterAndBoundedSecurityLog(TestRunner t) {
        SessionManager sm = new SessionManager();
        sm.tryRegister("Laila", "10.0.0.5", "P-001");
        sm.unregister("P-001");
        t.checkEquals("Active sessions empty after unregister", 0, sm.getActiveSessions().size());

        SessionManager.SessionResult rejoin = sm.tryRegister("Laila", "10.0.0.6", "P-002");
        t.checkEquals("Rejoin after unregister ACCEPTED",
                SessionManager.SessionResult.Status.ACCEPTED, rejoin.getStatus());

        // Trigger more than MAX_SECURITY_LOG_ENTRIES blocked events
        for (int i = 0; i < SessionManager.MAX_SECURITY_LOG_ENTRIES + 15; i++) {
            sm.tryRegister("Laila", "10.0.1." + (i % 200), "P-dup-" + i);
        }
        t.checkEquals("Blocked attempts counts all blocked events",
                SessionManager.MAX_SECURITY_LOG_ENTRIES + 15, sm.getBlockedAttempts());
        t.checkEquals("Security log is bounded to MAX_SECURITY_LOG_ENTRIES",
                SessionManager.MAX_SECURITY_LOG_ENTRIES, sm.getSecurityLog().size());
        t.checkThrows("getSecurityLog returns unmodifiable copy",
                UnsupportedOperationException.class,
                () -> sm.getSecurityLog().clear());
        t.checkThrows("getActiveSessions returns unmodifiable copy",
                UnsupportedOperationException.class,
                () -> sm.getActiveSessions().clear());

        sm.unregister(null);
        sm.unregister("NON_EXISTENT");
        t.checkEquals("Null/unknown unregister leaves active sessions intact", 1, sm.getActiveSessions().size());
    }
}
