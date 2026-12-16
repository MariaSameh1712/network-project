package admin;

import common.AppTheme;
import common.AppTheme.CardPanel;
import common.AppTheme.Pill;
import common.AppTheme.RoundedButton;
import quiz.Question;
import quiz.QuizManager;
import timer.QuizTimer;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Quiz Control panel for the Admin Dashboard (owner: Person 5).
 *
 * <p>Shows the quiz state and the authoritative remaining time, and drives the two
 * controlled transitions: Start (only when the server is running and the quiz has at least
 * one valid question) and Finish (only while the quiz is running). Both ask for
 * confirmation first.</p>
 *
 * <p>The panel owns no quiz logic. It calls {@code QuizManager.startQuiz()} and hands the
 * countdown to {@link QuizTimer}; the early finish goes through
 * {@link QuizTimer#finishNow()} so it runs exactly the same workflow as time expiry
 * (stop the clock, mark the quiz FINISHED, broadcast {@code QUIZ_FINISHED}).</p>
 */
public class QuizControlPanel extends JPanel {

    private final QuizManager quizManager;
    private final QuizTimer quizTimer;
    private final BooleanSupplier serverRunning;

    private final Pill statusPill = new Pill("WAITING", AppTheme.Status.WAITING);
    private final JLabel quizTitle = new JLabel("-");
    private final JLabel timerLabel = new JLabel("00:00");
    private final JLabel timerCaption = AppTheme.fieldLabel("Remaining time");
    private final JLabel hint = AppTheme.muted("");
    private final JLabel questionsValue = new JLabel("-");
    private final JLabel durationValue = new JLabel("-");
    private final JProgressBar progress = new JProgressBar(0, 100);
    private final RoundedButton startButton = RoundedButton.success("START QUIZ");
    private final RoundedButton finishButton = RoundedButton.danger("FINISH QUIZ");

    private Runnable startWorkflow;
    private Runnable finishWorkflow;
    private javax.swing.Timer refreshTimer;

    public QuizControlPanel(QuizManager quizManager, QuizTimer quizTimer, BooleanSupplier serverRunning) {
        super(new BorderLayout(0, AppTheme.SPACE_LG));
        this.quizManager = quizManager;
        this.quizTimer = quizTimer;
        this.serverRunning = serverRunning == null ? () -> true : serverRunning;

        setOpaque(false);
        setBorder(AppTheme.padding(AppTheme.SPACE_XL));

        // ---- page header
        JPanel titles = new JPanel(new BorderLayout(0, AppTheme.SPACE_XS));
        titles.setOpaque(false);
        titles.add(AppTheme.pageTitle("Quiz Control"), BorderLayout.NORTH);
        titles.add(AppTheme.muted("Start and finish the quiz. The server owns the countdown; "
                + "clients only display TIME_UPDATE."), BorderLayout.CENTER);

        // ---- status hero card
        CardPanel hero = new CardPanel();
        hero.setPreferredSize(new Dimension(0, 320));
        hero.setMaximumSize(new Dimension(Integer.MAX_VALUE, 320));
        hero.setAlignmentX(LEFT_ALIGNMENT);

        JPanel heroTop = new JPanel(new BorderLayout(0, AppTheme.SPACE_XS));
        heroTop.setOpaque(false);
        quizTitle.setFont(AppTheme.sectionTitleFont());
        quizTitle.setForeground(AppTheme.DARK_CHOCOLATE);
        quizTitle.setHorizontalAlignment(SwingConstants.CENTER);
        statusPill.setAlignmentX(CENTER_ALIGNMENT);

        JPanel pillRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        pillRow.setOpaque(false);
        pillRow.add(statusPill);

        heroTop.add(quizTitle, BorderLayout.NORTH);
        heroTop.add(pillRow, BorderLayout.CENTER);

        timerLabel.setFont(AppTheme.timerFont());
        timerLabel.setForeground(AppTheme.DARK_CHOCOLATE);
        timerLabel.setHorizontalAlignment(SwingConstants.CENTER);
        timerCaption.setHorizontalAlignment(SwingConstants.CENTER);

        JPanel clock = new JPanel(new BorderLayout(0, AppTheme.SPACE_XS));
        clock.setOpaque(false);
        clock.add(timerLabel, BorderLayout.CENTER);
        clock.add(timerCaption, BorderLayout.SOUTH);

        progress.setValue(0);
        progress.setStringPainted(false);
        progress.setBorderPainted(false);
        progress.setPreferredSize(new Dimension(0, 10));
        progress.setBorder(BorderFactory.createEmptyBorder());
        progress.setForeground(AppTheme.COFFEE_BROWN);
        progress.setBackground(AppTheme.mix(AppTheme.WARM_BEIGE, AppTheme.CREAM, 0.35f));

        JPanel center = new JPanel(new BorderLayout(0, AppTheme.SPACE_MD));
        center.setOpaque(false);
        center.add(clock, BorderLayout.CENTER);
        center.add(progress, BorderLayout.SOUTH);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, AppTheme.SPACE_MD, 0));
        buttons.setOpaque(false);
        startButton.setPreferredSize(new Dimension(170, AppTheme.CONTROL_HEIGHT));
        finishButton.setPreferredSize(new Dimension(170, AppTheme.CONTROL_HEIGHT));
        buttons.add(startButton);
        buttons.add(finishButton);

        hint.setHorizontalAlignment(SwingConstants.CENTER);

        JPanel south = new JPanel(new BorderLayout(0, AppTheme.SPACE_MD));
        south.setOpaque(false);
        south.add(buttons, BorderLayout.NORTH);
        south.add(hint, BorderLayout.CENTER);

        hero.body().add(heroTop, BorderLayout.NORTH);
        hero.body().add(center, BorderLayout.CENTER);
        hero.body().add(south, BorderLayout.SOUTH);

        // ---- quiz facts strip
        JPanel facts = new JPanel(new GridLayout(1, 2, AppTheme.SPACE_MD, 0));
        facts.setOpaque(false);
        facts.add(factCard("Questions in the bank", questionsValue));
        facts.add(factCard("Configured duration", durationValue));

        facts.setAlignmentX(LEFT_ALIGNMENT);
        facts.setMaximumSize(new Dimension(Integer.MAX_VALUE, 96));

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.add(hero);
        body.add(Box.createVerticalStrut(AppTheme.SPACE_LG));
        body.add(facts);
        body.add(Box.createVerticalGlue());

        add(titles, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);

        startButton.addActionListener(e -> onStartPressed());
        finishButton.addActionListener(e -> onFinishPressed());

        refresh();
    }

    private CardPanel factCard(String caption, JLabel value) {
        CardPanel card = new CardPanel();
        value.setFont(AppTheme.headingFont(22));
        value.setForeground(AppTheme.DARK_CHOCOLATE);
        JPanel stack = new JPanel();
        stack.setOpaque(false);
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        JLabel captionLabel = AppTheme.fieldLabel(caption);
        stack.add(captionLabel);
        stack.add(Box.createVerticalStrut(AppTheme.SPACE_XS));
        stack.add(value);
        card.body().add(stack, BorderLayout.WEST);
        return card;
    }

    // ------------------------------------------------------------------
    // Optional server-side workflows
    // ------------------------------------------------------------------

    /**
     * Replaces the default start action. The server uses this to run the full workflow
     * (mark the quiz running, broadcast {@code START_QUIZ}, send the first question and start
     * the timer) instead of only the two calls the panel can make on its own.
     */
    public void setStartWorkflow(Runnable startWorkflow) {
        this.startWorkflow = startWorkflow;
    }

    /** Replaces the default finish action (the server may add result broadcasting here). */
    public void setFinishWorkflow(Runnable finishWorkflow) {
        this.finishWorkflow = finishWorkflow;
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    private void onStartPressed() {
        if (!canStart()) {
            refresh();
            return;
        }
        boolean confirmed = AppTheme.confirm(this, "Start the quiz",
                "Start the quiz now for every connected participant? The countdown starts immediately.",
                "Start quiz", AppTheme.Variant.SUCCESS);
        if (!confirmed) {
            return;
        }
        if (startWorkflow != null) {
            startWorkflow.run();
        } else {
            quizManager.startQuiz();
            quizTimer.startTimer(quizManager.getDurationSeconds());
        }
        refresh();
    }

    private void onFinishPressed() {
        if (!canFinish()) {
            refresh();
            return;
        }
        boolean confirmed = AppTheme.confirm(this, "Finish the quiz",
                "Finish the quiz for everyone now? Remaining time is discarded and the final "
                        + "results are broadcast.",
                "Finish quiz", AppTheme.Variant.DANGER);
        if (!confirmed) {
            return;
        }
        if (finishWorkflow != null) {
            finishWorkflow.run();
        } else {
            quizTimer.finishNow();
            if (quizManager.isQuizRunning()) quizManager.finishQuiz();
        }
        refresh();
    }

    private boolean canStart() {
        return serverRunning.getAsBoolean() && quizManager.canStart();
    }

    private boolean canFinish() {
        return quizManager.isQuizRunning();
    }

    // ------------------------------------------------------------------
    // Refresh
    // ------------------------------------------------------------------

    public void startRefreshing() {
        if (refreshTimer == null) {
            refreshTimer = new javax.swing.Timer(500, e -> refresh());
            refreshTimer.setRepeats(true);
        }
        if (!refreshTimer.isRunning()) {
            refreshTimer.start();
        }
    }

    public void stopRefreshing() {
        if (refreshTimer != null) {
            refreshTimer.stop();
        }
    }

    @Override
    public void addNotify() {
        super.addNotify();
        startRefreshing();
    }

    @Override
    public void removeNotify() {
        stopRefreshing();
        super.removeNotify();
    }

    /** Re-reads quiz state and remaining time. Safe from any thread. */
    public void refresh() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refresh);
            return;
        }

        quizTitle.setText(quizManager.getTitle() == null ? "-" : quizManager.getTitle());

        AppTheme.Status status;
        String statusText;
        if (quizManager.isQuizRunning()) {
            status = AppTheme.Status.CONNECTED;
            statusText = "RUNNING";
        } else if (quizManager.isQuizFinished()) {
            status = AppTheme.Status.FINISHED;
            statusText = "FINISHED";
        } else {
            status = AppTheme.Status.WAITING;
            statusText = "WAITING";
        }
        statusPill.setState(status, statusText);

        int total = quizTimer.getTotalSeconds();
        int remaining = quizTimer.isFinished() ? 0 : quizTimer.getRemainingTime();
        if (total <= 0) {
            remaining = quizManager.getState() == QuizManager.QuizState.WAITING ? quizManager.getDurationSeconds() : 0;
            total = quizManager.getDurationSeconds();
        }
        timerLabel.setText(AppTheme.formatClock(remaining));
        timerLabel.setForeground(remaining > 0 && remaining <= 30 && quizManager.isQuizRunning()
                ? AppTheme.ERROR : AppTheme.DARK_CHOCOLATE);
        timerCaption.setText(quizManager.getState() == QuizManager.QuizState.WAITING ? "Remaining time (not started)" : "Remaining time");

        int percent = total <= 0 ? 0 : (int) Math.round(100d * Math.max(0, remaining) / total);
        progress.setValue(Math.max(0, Math.min(100, percent)));

        List<Question> questions = quizManager.getQuestions();
        questionsValue.setText(String.valueOf(questions == null ? 0 : questions.size()));
        durationValue.setText(AppTheme.formatClock(quizManager.getDurationSeconds()));

        startButton.setEnabled(canStart());
        finishButton.setEnabled(canFinish());
        hint.setText(hintText(questions == null ? 0 : questions.size()));
        hint.setForeground(AppTheme.MUTED_TEXT);
    }

    private String hintText(int questionCount) {
        if (!serverRunning.getAsBoolean()) {
            return "Start is disabled: the server is stopped.";
        }
        if (quizManager.isQuizRunning()) {
            return "Running. Finish ends the quiz for everyone and broadcasts the final results.";
        }
        if (quizManager.isQuizFinished()) {
            return "Finished. The results have been broadcast; participants can no longer answer.";
        }
        if (questionCount < QuizManager.MIN_QUESTIONS) {
            return "Start is disabled: add at least " + QuizManager.MIN_QUESTIONS + " questions in Quiz Management.";
        }
        return "Ready to start: " + questionCount + " question" + (questionCount == 1 ? "" : "s") + ", "
                + AppTheme.formatClock(quizManager.getDurationSeconds()) + " on the clock.";
    }

    /** Test hooks. */
    public JLabel getTimerLabel() {
        return timerLabel;
    }

    public RoundedButton getStartButton() {
        return startButton;
    }

    public RoundedButton getFinishButton() {
        return finishButton;
    }

    /** Runs the confirmed start without the dialog, for the integration tests. */
    public void startWithoutConfirmation() {
        if (!canStart()) {
            return;
        }
        if (startWorkflow != null) {
            startWorkflow.run();
        } else {
            quizManager.startQuiz();
            quizTimer.startTimer(quizManager.getDurationSeconds());
        }
        refresh();
    }

    /** Runs the confirmed finish without the dialog, for the integration tests. */
    public void finishWithoutConfirmation() {
        if (!canFinish()) {
            return;
        }
        if (finishWorkflow != null) {
            finishWorkflow.run();
        } else {
            quizTimer.finishNow();
            if (quizManager.isQuizRunning()) quizManager.finishQuiz();
        }
        refresh();
    }
}
