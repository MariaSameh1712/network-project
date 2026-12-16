package client;

import common.AppTheme;
import java.awt.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Screen: Waiting Room. The quiz screen opens automatically when START_QUIZ arrives. */
public class WaitingRoomFrame extends ClientFrame {
    private final Spinner spinner = new Spinner();
    private final JLabel headline = AppTheme.headingLabel("Waiting for the Admin to start the quiz.", 26);
    private final JLabel detail = AppTheme.label(" ", Font.PLAIN, 14, AppTheme.MUTED);
    private final JLabel stateLabel = AppTheme.label(" ", Font.BOLD, 12, AppTheme.WARNING);
    private final JButton leave = AppTheme.secondaryButton("Leave quiz");

    public WaitingRoomFrame(ClientNavigator nav) {
        super("Waiting Room", nav);
        buildUi();
        refresh();
    }

    private void buildUi() {
        setLayout(new BorderLayout());
        add(buildHeader(), BorderLayout.NORTH);

        JPanel center = new JPanel(new GridBagLayout());
        center.setBackground(AppTheme.CREAM);
        JPanel col = new JPanel();
        col.setOpaque(false);
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        for (JComponent c : new JComponent[] {spinner, headline, detail, stateLabel, leave}) c.setAlignmentX(CENTER_ALIGNMENT);

        JPanel info = AppTheme.card();
        info.setLayout(new GridLayout(1, 3, 24, 0));
        info.setBorder(new EmptyBorder(18, 26, 18, 26));
        info.add(infoCell("PARTICIPANT", session.playerName));
        info.add(infoCell("PLAYER ID", session.playerId));
        info.add(infoCell("QUIZ", session.quizTitle));
        info.setMaximumSize(new Dimension(720, 90));
        info.setAlignmentX(CENTER_ALIGNMENT);

        col.add(spinner);
        col.add(Box.createVerticalStrut(22));
        col.add(headline);
        col.add(Box.createVerticalStrut(8));
        col.add(detail);
        col.add(Box.createVerticalStrut(14));
        col.add(stateLabel);
        col.add(Box.createVerticalStrut(28));
        col.add(info);
        col.add(Box.createVerticalStrut(28));
        col.add(leave);
        center.add(col);
        add(center, BorderLayout.CENTER);

        leave.addActionListener(e -> nav.showLogin());
    }

    private JPanel infoCell(String caption, String value) {
        JPanel p = new JPanel(new BorderLayout(0, 4));
        p.setOpaque(false);
        p.add(AppTheme.label(caption, Font.BOLD, 11, AppTheme.MUTED), BorderLayout.NORTH);
        JLabel v = AppTheme.label(value, Font.BOLD, 15, AppTheme.CHOCOLATE);
        v.setToolTipText(value);
        p.add(v, BorderLayout.CENTER);
        return p;
    }

    @Override public void refresh() {
        super.refresh();
        if (!session.connected) {
            headline.setText("Connection lost");
            detail.setText("The server is not reachable.");
            stateLabel.setText("DISCONNECTED");
            stateLabel.setForeground(AppTheme.ERROR);
            spinner.setRunning(false);
        } else if (session.status == ClientSession.QuizStatus.FINISHED) {
            headline.setText("This quiz is unavailable");
            detail.setText("The quiz has already finished.");
            stateLabel.setText("FINISHED");
            stateLabel.setForeground(AppTheme.MUTED);
            spinner.setRunning(false);
        } else {
            headline.setText("Waiting for the Admin to start the quiz.");
            detail.setText("You are in the waiting room. The quiz opens automatically.");
            stateLabel.setText("WAITING");
            stateLabel.setForeground(AppTheme.WARNING);
            spinner.setRunning(true);
        }
    }

    @Override public void dispose() {
        spinner.setRunning(false);
        super.dispose();
    }

    /** Rotating arc drawn with Java2D and a javax.swing.Timer. */
    private static class Spinner extends JComponent {
        private int angle;
        private boolean running = true;
        private final Timer timer = new Timer(40, e -> { angle = (angle + 12) % 360; repaint(); });

        Spinner() {
            setPreferredSize(new Dimension(64, 64));
            setMaximumSize(new Dimension(64, 64));
            timer.start();
        }

        void setRunning(boolean r) {
            if (r == running) return;
            running = r;
            if (r) timer.start(); else timer.stop();
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            AppTheme.aa(g2);
            g2.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(AppTheme.LINE);
            g2.drawOval(8, 8, 48, 48);
            g2.setColor(running ? AppTheme.BURGUNDY : AppTheme.ERROR);
            g2.drawArc(8, 8, 48, 48, running ? -angle : 90, 100);
            g2.dispose();
        }
    }
}
