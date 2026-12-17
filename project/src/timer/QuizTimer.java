package timer;

import common.Protocol;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Server-side authoritative countdown (owner: Person 5).
 *
 * <p>Responsibilities from Section 4: broadcast {@code TIME_UPDATE|remainingSeconds} once
 * per second, and when the countdown reaches zero run the same safe finish workflow the
 * Admin's "Finish Quiz" button uses: stop the clock, let the quiz state owner mark the quiz
 * FINISHED (so further answers are rejected), then broadcast {@code QUIZ_FINISHED}.</p>
 *
 * <p>The timer does not score, rank or store quiz state. It calls
 * {@link FinishHandler} so the server can run {@code QuizManager.finishQuiz()} and broadcast
 * the final results in the order the protocol requires.</p>
 *
 * <p>Threading: ticks run on a single daemon scheduler thread. Broadcasts go through the
 * {@link Broadcaster} the server supplies ({@code ConnectionManager::broadcast}). Any
 * {@link TickListener} is called on the scheduler thread, so a Swing listener must wrap its
 * update in {@code SwingUtilities.invokeLater}.</p>
 */
public class QuizTimer {

    /** Sends one protocol message to every connected client. */
    public interface Broadcaster {
        void broadcast(String message);
    }

    /** Called once per quiz, after the clock stops and before {@code QUIZ_FINISHED} is sent. */
    public interface FinishHandler {
        /**
         * @param reason {@link #REASON_TIME_EXPIRED} when the clock ran out,
         *               {@link #REASON_ADMIN_FINISH} when the Admin finished early
         */
        void onQuizFinished(String reason);
    }

    /** Optional observer, used by the Admin panel and by the integration tests. */
    public interface TickListener {
        void onTick(int remainingSeconds);
    }

    public static final String REASON_TIME_EXPIRED = "TIME_EXPIRED";
    public static final String REASON_ADMIN_FINISH = "ADMIN_FINISH";

    private static final long TICK_MILLIS = 1000L;

    private final ScheduledExecutorService scheduler;
    private final AtomicInteger remainingSeconds = new AtomicInteger(0);
    private final AtomicBoolean finished = new AtomicBoolean(false);
    private final List<TickListener> listeners = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();

    private volatile Broadcaster broadcaster;
    private volatile FinishHandler finishHandler;
    private volatile Runnable completionHandler;
    private volatile ScheduledFuture<?> ticker;
    private volatile long deadlineNanos;
    private volatile int totalSeconds;

    /** Test / standalone constructor: no broadcasting and no finish callback. */
    public QuizTimer() {
        this(null, null);
    }

    /**
     * @param broadcaster   usually {@code connectionManager::broadcast}; may be null in tests
     * @param finishHandler usually the server's finish workflow; may be null in tests
     */
    public QuizTimer(Broadcaster broadcaster, FinishHandler finishHandler) {
        this.broadcaster = broadcaster;
        this.finishHandler = finishHandler;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "quiz-timer");
            thread.setDaemon(true);
            return thread;
        });
    }

    public void setBroadcaster(Broadcaster broadcaster) {
        this.broadcaster = broadcaster;
    }

    public void setFinishHandler(FinishHandler finishHandler) {
        this.finishHandler = finishHandler;
    }

    /** Runs after the final countdown and quiz-finished packets have been sent. */
    public void setCompletionHandler(Runnable handler) {
        completionHandler = handler;
    }

    public void addTickListener(TickListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeTickListener(TickListener listener) {
        listeners.remove(listener);
    }

    // ------------------------------------------------------------------
    // Public contract (Section 8)
    // ------------------------------------------------------------------

    /**
     * Starts (or restarts) the countdown. The first {@code TIME_UPDATE} goes out immediately
     * with the full duration so clients never show a stale value.
     *
     * @param durationSeconds quiz duration in seconds; 0 finishes the quiz at once
     */
    public void startTimer(int durationSeconds) {
        int duration = Math.max(0, durationSeconds);
        synchronized (lock) {
            cancelTicker();
            finished.set(false);
            totalSeconds = duration;
            remainingSeconds.set(duration);
            deadlineNanos = System.nanoTime() + duration * 1_000_000_000L;
            if (duration == 0) {
                scheduler.execute(() -> finish(REASON_TIME_EXPIRED));
                return;
            }
            broadcastTimeUpdate(duration);
            notifyTick(duration);
            ticker = scheduler.scheduleAtFixedRate(this::tick, TICK_MILLIS, TICK_MILLIS, TimeUnit.MILLISECONDS);
        }
    }

    /** Stops the countdown and keeps the last remaining value (used on shutdown). */
    public void stopTimer() {
        synchronized (lock) {
            if (ticker != null) {
                remainingSeconds.set(computeRemaining());
                cancelTicker();
            }
        }
    }

    /** Remaining seconds, never negative. */
    public int getRemainingTime() {
        if (finished.get()) {
            return 0;
        }
        ScheduledFuture<?> current = ticker;
        if (current == null || current.isDone()) {
            return Math.max(0, remainingSeconds.get());
        }
        return computeRemaining();
    }

    /** The duration the current (or last) countdown started with. */
    public int getTotalSeconds() {
        return totalSeconds;
    }

    public boolean isRunning() {
        ScheduledFuture<?> current = ticker;
        return current != null && !current.isDone() && !finished.get();
    }

    public boolean isFinished() {
        return finished.get();
    }

    /**
     * Admin early finish. Runs the same workflow as time expiry so both paths leave the
     * quiz in exactly the same state. Safe to call more than once; only the first call has
     * any effect.
     */
    public void finishNow() {
        finish(REASON_ADMIN_FINISH);
    }

    /** Releases the scheduler thread; the timer cannot be restarted afterwards. */
    public void dispose() {
        synchronized (lock) {
            cancelTicker();
            scheduler.shutdownNow();
        }
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private void tick() {
        synchronized (lock) {
            if (ticker == null || finished.get()) return;
            int left = computeRemaining();
            if (left <= 0) {
                finish(REASON_TIME_EXPIRED);
                return;
            }
            remainingSeconds.set(left);
            broadcastTimeUpdate(left);
            notifyTick(left);
        }
    }

    private void finish(String reason) {
        synchronized (lock) {
            if (!finished.compareAndSet(false, true)) return;
            cancelTicker();
            remainingSeconds.set(0);
            FinishHandler handler = finishHandler;
            if (handler != null) handler.onQuizFinished(reason);
            broadcastTimeUpdate(0);
            notifyTick(0);
            broadcast(Protocol.QUIZ_FINISHED);
            Runnable completion = completionHandler;
            if (completion != null) completion.run();
        }
    }

    private int computeRemaining() {
        long leftNanos = deadlineNanos - System.nanoTime();
        if (leftNanos <= 0) {
            return 0;
        }
        return (int) Math.ceil(leftNanos / 1_000_000_000d);
    }

    private void cancelTicker() {
        ScheduledFuture<?> current = ticker;
        if (current != null) {
            current.cancel(false);
            ticker = null;
        }
    }

    private void broadcastTimeUpdate(int seconds) {
        broadcast(Protocol.TIME_UPDATE + "|" + seconds);
    }

    private void broadcast(String message) {
        Broadcaster target = broadcaster;
        if (target == null) {
            return;
        }
        try {
            target.broadcast(message);
        } catch (RuntimeException ignored) {
            // a dead connection must not stop the countdown
        }
    }

    private void notifyTick(int seconds) {
        for (TickListener listener : listeners) {
            try {
                listener.onTick(seconds);
            } catch (RuntimeException ignored) {
                // keep notifying the others
            }
        }
    }
}
