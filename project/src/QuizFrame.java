package client;

import common.AppTheme;
import common.Protocol;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/**
 * Screen: Active Quiz. Questions come from the server; answers are sent with ANSWER and
 * confirmed by ANSWER_RESULT. The correct answer is never known to this screen.
 */
public class QuizFrame extends ClientFrame {
    private final JLabel questionCount = AppTheme.label(" ", Font.BOLD, 13, AppTheme.CHOCOLATE);
    private final JProgressBar progress = new JProgressBar(0, 100);
    private final TimerRing ring = new TimerRing();
    private final JLabel questionNo = AppTheme.label(" ", Font.BOLD, 12, AppTheme.COFFEE);
    private final JTextArea questionText = new JTextArea();
    private final OptionRow[] rows = new OptionRow[4];
    private final ButtonGroup group = new ButtonGroup();
    private final JButton submit = AppTheme.primaryButton("Submit answer");
    private final JButton next = AppTheme.secondaryButton("Next question");
    private final JLabel status = AppTheme.label(" ", Font.BOLD, 13, AppTheme.MUTED);

    private QuestionData shown;        // question currently displayed (null while waiting)
    private int shownIndex = -1;
    private int selected = -1;
    private boolean awaitingResult;    // ANSWER sent, ANSWER_RESULT not received yet
    private Timer ackTimeout;

    public QuizFrame(ClientNavigator nav) {
        super("Quiz", nav);
        buildUi();
        refresh();
    }

    private void buildUi() {
        setLayout(new BorderLayout());
        add(buildHeader(), BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setBackground(AppTheme.CREAM);
        content.setBorder(new EmptyBorder(20, 40, 20, 40));

        JPanel top = new JPanel(new BorderLayout(28, 0));
        top.setOpaque(false);
        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        questionCount.setAlignmentX(LEFT_ALIGNMENT);
        AppTheme.styleProgressBar(progress);
        progress.setAlignmentX(LEFT_ALIGNMENT);
        progress.setMaximumSize(new Dimension(Integer.MAX_VALUE, 8));
        left.add(Box.createVerticalGlue());
        left.add(questionCount);
        left.add(Box.createVerticalStrut(8));
        left.add(progress);
        left.add(Box.createVerticalGlue());
        top.add(left, BorderLayout.CENTER);
        top.add(ring, BorderLayout.EAST);
        top.setPreferredSize(new Dimension(10, 80));
        content.add(top, BorderLayout.NORTH);

        JPanel mid = new JPanel(new BorderLayout(0, 14));
        mid.setOpaque(false);
        JPanel qCard = AppTheme.card();
        qCard.setLayout(new BorderLayout(0, 8));
        qCard.setBorder(new EmptyBorder(16, 22, 16, 22));
        qCard.setPreferredSize(new Dimension(10, 140));
        qCard.add(questionNo, BorderLayout.NORTH);
        questionText.setEditable(false);
        questionText.setOpaque(false);
        questionText.setLineWrap(true);
        questionText.setWrapStyleWord(true);
        questionText.setFont(AppTheme.heading(22));
        questionText.setForeground(AppTheme.CHOCOLATE);
        questionText.setBorder(null);
        JScrollPane qs = new JScrollPane(questionText);
        qs.setBorder(null);
        qs.setOpaque(false);
        qs.getViewport().setOpaque(false);
        qCard.add(qs, BorderLayout.CENTER);
        mid.add(qCard, BorderLayout.NORTH);

        JPanel options = new JPanel(new GridLayout(4, 1, 0, 10));
        options.setOpaque(false);
        for (int i = 0; i < 4; i++) { rows[i] = new OptionRow(i); options.add(rows[i]); }
        mid.add(options, BorderLayout.CENTER);
        content.add(mid, BorderLayout.CENTER);

        JPanel actions = new JPanel(new BorderLayout(16, 0));
        actions.setOpaque(false);
        actions.add(status, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        submit.setPreferredSize(new Dimension(170, 44));
        next.setPreferredSize(new Dimension(170, 44));
        buttons.add(submit);
        buttons.add(next);
        actions.add(buttons, BorderLayout.EAST);
        actions.setPreferredSize(new Dimension(10, 48));
        content.add(actions, BorderLayout.SOUTH);
        add(content, BorderLayout.CENTER);

        submit.addActionListener(e -> onSubmit());
        next.addActionListener(e -> { session.currentIndex++; refresh(); });
    }

    // ------------------------------------------------------------------ behaviour
    private void onSubmit() {
        if (shown == null || selected < 0 || awaitingResult) return;       // prevents repeated submission
        if (!nav.send(Msg.build(Protocol.ANSWER, shown.id, selected))) {
            setStatus("Could not send the answer: not connected.", AppTheme.ERROR);
            return;
        }
        awaitingResult = true;
        setStatus("Sending your answer...", AppTheme.MUTED);
        if (ackTimeout != null) ackTimeout.stop();
        ackTimeout = new Timer(6000, e -> {
            if (awaitingResult) {
                awaitingResult = false;
                setStatus("The server did not confirm your answer. Please submit again.", AppTheme.ERROR);
                updateControls();
            }
        });
        ackTimeout.setRepeats(false);
        ackTimeout.start();
        updateControls();
    }

    @Override public void onMessage(String[] parts) {
        if (Protocol.ANSWER_RESULT.equals(Msg.type(parts)) && shown != null
                && shown.id.equals(Msg.get(parts, 1))) {
            awaitingResult = false;
            if (ackTimeout != null) ackTimeout.stop();
            if (!session.lastAnswerAccepted) {
                setStatus("The server rejected your answer.", AppTheme.ERROR);
            }
        }
    }

    @Override public void refresh() {
        super.refresh();
        ring.setTime(session.remainingSeconds, session.durationSeconds);
        QuestionData wanted = session.currentIndex < session.questions.size() ? session.questions.get(session.currentIndex) : null;
        if (shownIndex != session.currentIndex || shown != wanted) showQuestion(wanted);
        updateControls();
    }

    private void showQuestion(QuestionData q) {
        shown = q;
        shownIndex = session.currentIndex;
        selected = -1;
        awaitingResult = false;
        group.clearSelection();
        int total = Math.max(session.questionCount, session.questions.size());
        questionCount.setText("QUESTION " + (shownIndex + 1) + " OF " + Math.max(total, 1));
        questionNo.setText("QUESTION " + (shownIndex + 1));
        questionText.setText(q == null ? "Waiting for the question..." : q.text);
        questionText.setCaretPosition(0);
        for (int i = 0; i < 4; i++) rows[i].setOption(q == null ? "" : q.options[i]);
        if (q != null && !session.acceptedAnswers.contains(q.id)) {
            setStatus("Choose an answer, then press Submit.", AppTheme.MUTED);
        }
    }

    private void updateControls() {
        boolean running = session.status == ClientSession.QuizStatus.RUNNING && session.connected;
        boolean answered = shown != null && session.acceptedAnswers.contains(shown.id);
        boolean canAnswer = shown != null && running && !answered && !awaitingResult;
        for (OptionRow r : rows) r.setLocked(!canAnswer);
        submit.setEnabled(canAnswer && selected >= 0);
        submit.setText(answered ? "Submitted" : "Submit answer");
        boolean hasNext = shownIndex + 1 < session.questions.size();
        boolean isLast = session.questionCount > 0 && shownIndex + 1 >= session.questionCount;
        next.setVisible(!isLast);
        next.setEnabled(answered && hasNext && running);
        int answeredCount = session.acceptedAnswers.size();
        progress.setValue(session.questionCount == 0 ? 0 : answeredCount * 100 / session.questionCount);
        if (!session.connected) setStatus("Connection lost.", AppTheme.ERROR);
        else if (answered && isLast) setStatus("All answers submitted. Waiting for the quiz to finish...", AppTheme.SUCCESS);
        else if (answered && !hasNext) setStatus("Answer submitted. Waiting for the next question...", AppTheme.SUCCESS);
        else if (answered) setStatus("Answer submitted. Press Next question.", AppTheme.SUCCESS);
        else if (shown == null) setStatus("Waiting for the question...", AppTheme.MUTED);
    }

    private void setStatus(String text, Color color) {
        status.setText(text);
        status.setForeground(color);
    }

    private void onOptionSelected(int index) {
        selected = index;
        for (OptionRow r : rows) r.repaint();
        if (shown != null && !session.acceptedAnswers.contains(shown.id) && !awaitingResult) {
            setStatus("Option " + (char) ('A' + index) + " selected. Press Submit.", AppTheme.MUTED);
            updateControls();
        }
    }

    @Override public void dispose() {
        if (ackTimeout != null) ackTimeout.stop();
        super.dispose();
    }

    // ------------------------------------------------------------------ components
    /** Countdown ring (value comes from the server's TIME_UPDATE). */
    private static class TimerRing extends JComponent {
        private int remaining, total;
        TimerRing() { setPreferredSize(new Dimension(72, 72)); }

        void setTime(int remaining, int total) { this.remaining = remaining; this.total = total; repaint(); }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            AppTheme.aa(g2);
            Color c = remaining <= 10 ? AppTheme.ERROR : remaining <= 30 ? AppTheme.WARNING : AppTheme.CHOCOLATE;
            g2.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(AppTheme.LINE);
            g2.drawOval(6, 6, 60, 60);
            g2.setColor(c);
            double fraction = total <= 0 ? 0 : Math.max(0, Math.min(1, remaining / (double) total));
            g2.drawArc(6, 6, 60, 60, 90, (int) Math.round(-360 * fraction));
            g2.setFont(AppTheme.body(Font.BOLD, 14));
            String t = String.format("%02d:%02d", remaining / 60, remaining % 60);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(t, (72 - fm.stringWidth(t)) / 2, (72 - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }

    private static class RadioIcon implements Icon {
        private final Color ring;
        private final boolean dot;
        RadioIcon(Color ring, boolean dot) { this.ring = ring; this.dot = dot; }
        @Override public int getIconWidth() { return 22; }
        @Override public int getIconHeight() { return 22; }
        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            AppTheme.aa(g2);
            g2.setColor(ring);
            g2.setStroke(new BasicStroke(2f));
            g2.drawOval(x + 2, y + 2, 17, 17);
            if (dot) g2.fillOval(x + 6, y + 6, 10, 10);
            g2.dispose();
        }
    }

    /** One large clickable answer row: a JRadioButton in a painted rounded panel. */
    private class OptionRow extends JPanel {
        private final int index;
        private final JRadioButton radio = new JRadioButton();
        private final JLabel text = new JLabel();
        private boolean hover, locked = true;

        OptionRow(int index) {
            super(new BorderLayout(14, 0));
            this.index = index;
            setOpaque(false);
            setBorder(new EmptyBorder(8, 18, 8, 18));
            radio.setOpaque(false);
            radio.setFocusPainted(false);
            radio.setIcon(new RadioIcon(AppTheme.MUTED, false));
            radio.setSelectedIcon(new RadioIcon(AppTheme.BURGUNDY, true));
            radio.setDisabledIcon(new RadioIcon(AppTheme.LINE, false));
            radio.setDisabledSelectedIcon(new RadioIcon(AppTheme.SUCCESS, true));
            group.add(radio);
            radio.addItemListener(e -> { if (radio.isSelected()) onOptionSelected(OptionRow.this.index); });
            text.setFont(AppTheme.body(Font.PLAIN, 16));
            text.setForeground(AppTheme.CHOCOLATE);
            add(radio, BorderLayout.WEST);
            add(text, BorderLayout.CENTER);
            MouseAdapter ma = new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) { if (!locked && text.getText().length() > 0) radio.setSelected(true); }
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            };
            addMouseListener(ma);
            text.addMouseListener(ma);
        }

        void setOption(String s) {
            text.setText(s.isEmpty() ? "" : (char) ('A' + index) + "    " + s);
            text.setToolTipText(s);
        }

        void setLocked(boolean l) {
            locked = l;
            radio.setEnabled(!l);
            setCursor(Cursor.getPredefinedCursor(l ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
            text.setForeground(l && !radio.isSelected() ? AppTheme.MUTED : AppTheme.CHOCOLATE);
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            AppTheme.aa(g2);
            boolean sel = radio.isSelected();
            Color fill = sel ? AppTheme.TINT : hover && !locked ? AppTheme.blend(Color.WHITE, AppTheme.TINT, 0.6) : Color.WHITE;
            Color border = sel ? (locked ? AppTheme.SUCCESS : AppTheme.BURGUNDY) : hover && !locked ? AppTheme.COFFEE : AppTheme.LINE;
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            g2.setStroke(new BasicStroke(sel ? 2f : 1f));
            g2.setColor(border);
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            g2.dispose();
        }
    }
}
