package client;

import common.AppTheme;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;

/** Common window setup and header bar for the participant screens. */
abstract class ClientFrame extends JFrame {
    protected final ClientNavigator nav;
    protected final ClientSession session;
    protected final ConnectionIndicator indicator = new ConnectionIndicator();
    protected final JButton materialsButton = AppTheme.secondaryButton("Materials");
    private final JLabel playerLabel = AppTheme.label(" ", Font.BOLD, 12, AppTheme.CHOCOLATE);
    private final JLabel centerLabel = AppTheme.label(" ", Font.BOLD, 14, AppTheme.MUTED);

    ClientFrame(String screenTitle, ClientNavigator nav) {
        super("QuizArena - " + screenTitle);
        this.nav = nav;
        this.session = nav.getSession();
        setIconImage(AppTheme.createLogo(64));
        getContentPane().setBackground(AppTheme.CREAM);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1000, 740);
        setMinimumSize(new Dimension(900, 680));
        setLocationRelativeTo(null);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { ClientFrame.this.nav.exit(); }
        });
        materialsButton.setPreferredSize(new Dimension(150, 32));
        materialsButton.addActionListener(e -> ClientFrame.this.nav.showMaterials(ClientFrame.this));
    }

    /** Top bar: logo, quiz title, Materials button, player, connection indicator. */
    protected JComponent buildHeader() {
        JPanel bar = new JPanel(new BorderLayout(16, 0));
        bar.setBackground(AppTheme.SURFACE);
        bar.setBorder(BorderFactory.createCompoundBorder(new MatteBorder(0, 0, 1, 0, AppTheme.LINE), new EmptyBorder(10, 24, 10, 24)));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);
        left.add(new JLabel(new ImageIcon(AppTheme.createLogo(30))));
        left.add(AppTheme.headingLabel("QUIZARENA", 18));
        bar.add(left, BorderLayout.WEST);
        centerLabel.setHorizontalAlignment(SwingConstants.CENTER);
        bar.add(centerLabel, BorderLayout.CENTER);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 0));
        right.setOpaque(false);
        right.add(materialsButton);
        right.add(playerLabel);
        right.add(indicator);
        bar.add(right, BorderLayout.EAST);
        updateHeader();
        return bar;
    }

    protected void updateHeader() {
        centerLabel.setText(session.quizTitle);
        playerLabel.setText(session.playerId.isEmpty() ? "" : session.playerId + "  " + session.playerName);
        int pending = session.pendingFileCount();
        materialsButton.setText(pending > 0 ? "Materials (" + pending + ")" : "Materials");
        indicator.update(session.connected, session.latencyMs);
    }

    /** Called for every server message after the session has been updated. */
    public void onMessage(String[] parts) { }

    /** Re-reads the session and updates the screen. */
    public void refresh() { updateHeader(); }
}
