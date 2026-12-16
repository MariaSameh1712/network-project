package client;

import common.AppTheme;
import java.awt.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/**
 * Screen: Final Result. Every number shown here comes from the server
 * (FINAL_RESULT and LEADERBOARD). The client does not calculate scores.
 */
public class ResultFrame extends ClientFrame {
    /** Points awarded per correct answer (agreed team rule: 1). Only used to show "score / maximum". */
    private static final int POINTS_PER_CORRECT = 1;

    private final JLabel headline = AppTheme.headingLabel("QUIZ COMPLETED", 30);
    private final JLabel sub = AppTheme.label(" ", Font.PLAIN, 14, AppTheme.MUTED);
    private final JLabel scoreValue = value("-");
    private final JLabel rankValue = value("-");
    private final JLabel accuracyValue = value("-");
    private final JLabel counts = AppTheme.label(" ", Font.PLAIN, 13, AppTheme.MUTED);
    private final DefaultTableModel model = new DefaultTableModel(new String[] {"RANK", "PARTICIPANT", "SCORE", "CORRECT", "WRONG"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);
    private final JButton back = AppTheme.primaryButton("Return to join screen");

    public ResultFrame(ClientNavigator nav) {
        super("Result", nav);
        buildUi();
        refresh();
    }

    private static JLabel value(String text) {
        JLabel l = new JLabel(text);
        l.setFont(AppTheme.heading(34));
        l.setForeground(AppTheme.CHOCOLATE);
        return l;
    }

    private JPanel stat(String caption, JLabel value) {
        JPanel c = AppTheme.card();
        c.setLayout(new BorderLayout(0, 6));
        c.add(AppTheme.label(caption, Font.BOLD, 11, AppTheme.MUTED), BorderLayout.NORTH);
        c.add(value, BorderLayout.CENTER);
        return c;
    }

    private void buildUi() {
        setLayout(new BorderLayout());
        add(buildHeader(), BorderLayout.NORTH);
        JPanel content = new JPanel(new BorderLayout(0, 18));
        content.setBackground(AppTheme.CREAM);
        content.setBorder(new EmptyBorder(24, 40, 24, 40));

        JPanel head = new JPanel();
        head.setOpaque(false);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        headline.setAlignmentX(LEFT_ALIGNMENT);
        sub.setAlignmentX(LEFT_ALIGNMENT);
        head.add(headline);
        head.add(Box.createVerticalStrut(6));
        head.add(sub);
        content.add(head, BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(0, 14));
        body.setOpaque(false);
        JPanel stats = new JPanel(new GridLayout(1, 3, 14, 0));
        stats.setOpaque(false);
        stats.add(stat("SCORE", scoreValue));
        stats.add(stat("RANK", rankValue));
        stats.add(stat("ACCURACY", accuracyValue));
        stats.setPreferredSize(new Dimension(10, 100));
        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.setOpaque(false);
        top.add(stats, BorderLayout.NORTH);
        top.add(counts, BorderLayout.SOUTH);
        body.add(top, BorderLayout.NORTH);

        AppTheme.styleTable(table);
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean s, boolean f, int row, int col) {
                super.getTableCellRendererComponent(t, v, false, false, row, col);
                setBorder(new EmptyBorder(0, 10, 0, 10));
                boolean me = row < session.leaderboard.size() && session.leaderboard.get(row).playerId.equals(session.playerId);
                setBackground(me ? AppTheme.TINT : Color.WHITE);
                setFont(AppTheme.body(me ? Font.BOLD : Font.PLAIN, 13));
                setForeground(AppTheme.CHOCOLATE);
                setHorizontalAlignment(col == 1 ? SwingConstants.LEFT : SwingConstants.CENTER);
                return this;
            }
        };
        table.setDefaultRenderer(Object.class, renderer);
        JScrollPane sp = new JScrollPane(table);
        sp.setBorder(BorderFactory.createLineBorder(AppTheme.LINE));
        sp.getViewport().setBackground(Color.WHITE);
        body.add(sp, BorderLayout.CENTER);
        content.add(body, BorderLayout.CENTER);

        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        foot.setOpaque(false);
        foot.add(back);
        content.add(foot, BorderLayout.SOUTH);
        add(content, BorderLayout.CENTER);
        back.addActionListener(e -> nav.showLogin());
    }

    @Override public void refresh() {
        super.refresh();
        if (session.resultReceived) {
            int total = session.questionCount;
            int submitted = session.correct + session.wrong;
            headline.setText("QUIZ COMPLETED" + (session.playerName.isEmpty() ? "" : ", " + session.playerName.toUpperCase()));
            sub.setText(submitted == 0 ? "You did not submit any answers." : "Final result from the server.");
            scoreValue.setText(session.score + (total > 0 ? " / " + total * POINTS_PER_CORRECT : ""));
            rankValue.setText("#" + session.rank);
            accuracyValue.setText(submitted == 0 ? "-" : Math.round(session.correct * 100.0 / submitted) + "%");
            int unanswered = Math.max(0, total - submitted);
            counts.setText(session.correct + " correct   |   " + session.wrong + " wrong   |   " + unanswered + " unanswered");
        } else {
            headline.setText("QUIZ COMPLETED");
            sub.setText(session.connected ? "Waiting for the final result from the server..." : "Connection lost. The final result could not be received.");
            scoreValue.setText("-");
            rankValue.setText("-");
            accuracyValue.setText("-");
            counts.setText(" ");
        }
        model.setRowCount(0);
        for (LeaderboardRow r : session.leaderboard) {
            model.addRow(new Object[] {r.rank, r.name + (r.playerId.equals(session.playerId) ? " (You)" : ""), r.score, r.correct, r.wrong});
        }
    }
}
