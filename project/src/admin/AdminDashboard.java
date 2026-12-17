package admin;

import common.AppTheme;
import common.AppTheme.CardPanel;
import common.AppTheme.Pill;
import common.AppTheme.RoundedButton;
import common.AppTheme.StatusLabel;
import files.FileManager;
import network.NetworkMonitor;
import quiz.AccessManager;
import quiz.Question;
import quiz.QuizManager;
import scoring.Leaderboard;
import scoring.PlayerResult;
import scoring.ScoreManager;
import server.QuizServer;
import session.SessionInfo;
import session.SessionManager;
import timer.QuizTimer;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingWorker;

/**
 * Main Admin window (owner: Person 5).
 *
 * <p>Top bar with server status, port and connected count; a 200 px left navigation with the
 * six sections from Section 3.1; and a {@link CardLayout} content area so switching sections
 * never opens a second window. Quiz Management and Files are Person 3's panels, embedded
 * unchanged; the leaderboard table shows Person 4's ranking data.</p>
 *
 * <p>No quiz, session, scoring or network logic lives here: the dashboard only reads the
 * agreed contracts and calls {@code QuizServer.startServer()/stopServer()}.</p>
 */
public class AdminDashboard extends JFrame {

    /** Navigation keys, in the order they appear in the sidebar. */
    public static final String PANEL_QUIZ = "Quiz Management";
    public static final String PANEL_PARTICIPANTS = "Participants";
    public static final String PANEL_CONTROL = "Quiz Control";
    public static final String PANEL_LEADERBOARD = "Leaderboard";
    public static final String PANEL_FILES = "Files";
    public static final String PANEL_NETWORK = "Network";

    private static final List<String> SECTIONS = Arrays.asList(
            PANEL_QUIZ, PANEL_PARTICIPANTS, PANEL_CONTROL, PANEL_LEADERBOARD, PANEL_FILES, PANEL_NETWORK);

    private final QuizServer server;
    private final QuizManager quizManager;
    private final SessionManager sessionManager;
    private final ScoreManager scoreManager;
    private final Leaderboard leaderboard;
    private final QuizRun quizRun;
    private final ScheduledExecutorService snapshots = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "network-snapshots");
        thread.setDaemon(true);
        return thread;
    });
    private boolean actionPending;
    private boolean closing;

    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final List<NavButton> navButtons = new ArrayList<>();

    private final StatusLabel serverStatus = new StatusLabel("Server stopped", AppTheme.Status.DISCONNECTED);
    private final JLabel portLabel = new JLabel();
    private final JLabel connectedLabel = new JLabel();
    private final RoundedButton serverButton = RoundedButton.secondary("START SERVER");
    private final Pill quizPill = new Pill("WAITING", AppTheme.Status.WAITING);

    private final LeaderboardTableModel leaderboardModel = new LeaderboardTableModel();
    private JTable leaderboardTable;

    private final ParticipantsPanel participantsPanel;
    private final QuizControlPanel quizControlPanel;
    private final NetworkPanel networkPanel;

    private javax.swing.Timer headerTimer;
    private String currentSection = PANEL_QUIZ;

    /**
     * Full wiring. Every collaborator is a class owned by another member; the dashboard only
     * calls the Section 8 contracts on them.
     */
    public AdminDashboard(QuizServer server, QuizManager quizManager, AccessManager accessManager,
            SessionManager sessionManager, ScoreManager scoreManager, Leaderboard leaderboard,
            FileManager fileManager, NetworkMonitor networkMonitor, QuizTimer quizTimer) {
        super("QuizArena - Admin Dashboard");

        this.server = server;
        this.quizManager = quizManager;
        this.sessionManager = sessionManager;
        this.scoreManager = scoreManager;
        this.leaderboard = leaderboard;
        this.quizRun = new QuizRun(server, quizTimer, leaderboard);

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent event) {
                if (actionPending || closing) return;
                if (quizManager.isQuizRunning() && !AppTheme.confirm(AdminDashboard.this,
                        "Close the server", "Finish the quiz and disconnect all participants?",
                        "Finish and close", AppTheme.Variant.DANGER)) return;
                closing = true;
                runAction("Close server", () -> {
                    quizRun.finish();
                    quizRun.close();
                    server.stopServer();
                });
            }
        });
        setMinimumSize(new Dimension(AppTheme.ADMIN_MIN_WIDTH, AppTheme.ADMIN_MIN_HEIGHT));
        setSize(AppTheme.ADMIN_WIDTH, AppTheme.ADMIN_HEIGHT);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        participantsPanel = new ParticipantsPanel(sessionManager, scoreManager);
        quizControlPanel = new QuizControlPanel(quizManager, quizTimer, () -> server.isRunning() && !actionPending);
        quizControlPanel.setStartWorkflow(() -> runAction("Start quiz", quizRun::start));
        quizControlPanel.setFinishWorkflow(() -> runAction("Finish quiz", quizRun::finish));
        networkPanel = new NetworkPanel(networkMonitor);
        networkPanel.setNameResolver(this::playerName);

        // ---- content cards
        content.setBackground(AppTheme.PAGE_BACKGROUND);
        content.add(wrap(new QuizManagementPanel(quizManager, accessManager)), PANEL_QUIZ);
        content.add(wrap(participantsPanel), PANEL_PARTICIPANTS);
        content.add(wrap(quizControlPanel), PANEL_CONTROL);
        content.add(wrap(buildLeaderboardPanel()), PANEL_LEADERBOARD);
        content.add(wrap(new FilesPanel(fileManager)), PANEL_FILES);
        content.add(wrap(networkPanel), PANEL_NETWORK);

        add(buildHeader(), BorderLayout.NORTH);
        add(buildSidebar(), BorderLayout.WEST);
        add(content, BorderLayout.CENTER);


        showSection(PANEL_QUIZ);
        refreshHeader();
        startHeaderRefresh();
        snapshots.scheduleAtFixedRate(() -> {
            if (server.isRunning()) networkMonitor.takeSnapshot();
        }, 0, 1, TimeUnit.SECONDS);
    }

    /** Convenience wiring that pulls every collaborator from the server it belongs to. */
    public AdminDashboard(QuizServer server) {
        this(server, server.getQuizManager(), server.getAccessManager(), server.getSessionManager(),
                server.getScoreManager(), new Leaderboard(server.getScoreManager()), server.getFileManager(),
                server.getNetworkMonitor(), new QuizTimer());
    }

    private JPanel wrap(JComponent panel) {
        JPanel holder = new JPanel(new BorderLayout());
        holder.setBackground(AppTheme.PAGE_BACKGROUND);
        holder.add(panel, BorderLayout.CENTER);
        return holder;
    }

    // ------------------------------------------------------------------
    // Header bar (54-60 px): logo, server status, port, connected count, start/stop
    // ------------------------------------------------------------------

    private JPanel buildHeader() {
        JPanel header = AppTheme.darkSurface(new BorderLayout(AppTheme.SPACE_XL, 0));
        header.setPreferredSize(new Dimension(0, AppTheme.HEADER_HEIGHT));
        header.setBorder(AppTheme.padding(0, AppTheme.SPACE_XL, 0, AppTheme.SPACE_LG));

        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, AppTheme.SPACE_MD, 0));
        brand.setOpaque(false);
        brand.add(new LogoMark());
        JLabel name = new JLabel("QUIZARENA");
        name.setFont(new Font(AppTheme.HEADING_FAMILY, Font.BOLD, 18));
        name.setForeground(AppTheme.TEXT_ON_DARK);
        brand.add(name);
        JLabel subtitle = new JLabel("ADMIN");
        subtitle.setFont(AppTheme.smallLabelFont());
        subtitle.setForeground(AppTheme.MUTED_ON_DARK);
        brand.add(subtitle);

        JPanel status = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppTheme.SPACE_LG, 0));
        status.setOpaque(false);
        serverStatus.setStatusOnDark(AppTheme.Status.DISCONNECTED, "Server stopped");
        portLabel.setFont(AppTheme.bodyFont(12));
        portLabel.setForeground(AppTheme.MUTED_ON_DARK);
        connectedLabel.setFont(AppTheme.bodyFont(12));
        connectedLabel.setForeground(AppTheme.MUTED_ON_DARK);

        serverButton.setPreferredSize(new Dimension(150, 32));
        serverButton.addActionListener(e -> toggleServer());

        status.add(serverStatus);
        status.add(divider());
        status.add(portLabel);
        status.add(divider());
        status.add(connectedLabel);
        status.add(serverButton);

        header.add(brand, BorderLayout.WEST);
        header.add(status, BorderLayout.EAST);
        return header;
    }

    private JComponent divider() {
        JPanel line = new JPanel();
        line.setBackground(AppTheme.mix(AppTheme.DARK_CHOCOLATE, AppTheme.CREAM, 0.25f));
        line.setPreferredSize(new Dimension(1, 18));
        return line;
    }

    /** Burgundy rounded square with the Q, matching the reference logo. */
    private static final class LogoMark extends JComponent {

        LogoMark() {
            setPreferredSize(new Dimension(30, 30));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(AppTheme.BURGUNDY);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            g2.setColor(AppTheme.CREAM);
            g2.setFont(new Font(AppTheme.HEADING_FAMILY, Font.BOLD, 16));
            String text = "Q";
            int width = g2.getFontMetrics().stringWidth(text);
            g2.drawString(text, (getWidth() - width) / 2, getHeight() / 2 + 6);
            g2.dispose();
        }
    }

    private void toggleServer() {
        boolean stop = server.isRunning();
        runAction(stop ? "Stop server" : "Start server", () -> {
            if (stop) server.stopServer();
            else server.startServer();
        });
    }

    @FunctionalInterface
    private interface ServerAction { void run() throws Exception; }

    private void runAction(String title, ServerAction action) {
        if (actionPending) return;
        actionPending = true;
        refreshHeader();
        quizControlPanel.refresh();
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                action.run();
                return null;
            }

            @Override protected void done() {
                actionPending = false;
                try {
                    get();
                    if (closing) {
                        dispose();
                        return;
                    }
                } catch (Exception e) {
                    closing = false;
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    javax.swing.JOptionPane.showMessageDialog(AdminDashboard.this, cause.getMessage(),
                            title, javax.swing.JOptionPane.ERROR_MESSAGE);
                }
                refreshHeader();
                quizControlPanel.refresh();
                participantsPanel.refresh();
            }
        }.execute();
    }

    @Override public void dispose() {
        if (headerTimer != null) headerTimer.stop();
        snapshots.shutdownNow();
        quizRun.close();
        super.dispose();
    }

    private void refreshHeader() {
        boolean running = server.isRunning();
        serverStatus.setStatusOnDark(running ? AppTheme.Status.CONNECTED : AppTheme.Status.DISCONNECTED,
                running ? "Server running" : "Server stopped");
        portLabel.setText("Port " + server.getPort());
        connectedLabel.setText("Connected " + server.getConnectedCount());
        serverButton.setText(running ? "STOP SERVER" : "START SERVER");
        serverButton.setEnabled(!actionPending && !quizManager.isQuizRunning());

        if (quizManager.isQuizRunning()) {
            quizPill.setState(AppTheme.Status.CONNECTED, "RUNNING");
        } else if (quizManager.isQuizFinished()) {
            quizPill.setState(AppTheme.Status.FINISHED, "FINISHED");
        } else {
            quizPill.setState(AppTheme.Status.WAITING, "WAITING");
        }
    }

    private void startHeaderRefresh() {
        if (headerTimer == null) {
            headerTimer = new javax.swing.Timer(1000, e -> {
                refreshHeader();
                refreshLeaderboard();
            });
        }
        headerTimer.start();
    }

    // ------------------------------------------------------------------
    // Sidebar (200 px)
    // ------------------------------------------------------------------

    private JPanel buildSidebar() {
        JPanel sidebar = AppTheme.darkSurface(new BorderLayout());
        sidebar.setPreferredSize(new Dimension(AppTheme.SIDEBAR_WIDTH, 0));
        sidebar.setBorder(AppTheme.padding(AppTheme.SPACE_LG, AppTheme.SPACE_MD, AppTheme.SPACE_LG,
                AppTheme.SPACE_MD));

        JPanel items = new JPanel();
        items.setOpaque(false);
        items.setLayout(new BoxLayout(items, BoxLayout.Y_AXIS));

        JLabel caption = new JLabel("SECTIONS");
        caption.setFont(AppTheme.smallLabelFont());
        caption.setForeground(AppTheme.MUTED_ON_DARK);
        caption.setBorder(AppTheme.padding(0, AppTheme.SPACE_SM, AppTheme.SPACE_MD, 0));
        caption.setAlignmentX(LEFT_ALIGNMENT);
        items.add(caption);

        for (String section : SECTIONS) {
            NavButton button = new NavButton(section);
            button.addActionListener(e -> showSection(section));
            navButtons.add(button);
            items.add(button);
            items.add(Box.createVerticalStrut(AppTheme.SPACE_XS));
        }

        sidebar.add(items, BorderLayout.NORTH);
        sidebar.add(buildQuizStateFooter(), BorderLayout.SOUTH);
        return sidebar;
    }

    private JPanel buildQuizStateFooter() {
        JPanel footer = new JPanel();
        footer.setOpaque(false);
        footer.setLayout(new BoxLayout(footer, BoxLayout.Y_AXIS));

        JLabel caption = new JLabel("QUIZ STATE");
        caption.setFont(AppTheme.smallLabelFont());
        caption.setForeground(AppTheme.MUTED_ON_DARK);
        caption.setAlignmentX(LEFT_ALIGNMENT);
        caption.setBorder(AppTheme.padding(0, 0, AppTheme.SPACE_SM, 0));

        JPanel pillRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        pillRow.setOpaque(false);
        pillRow.setAlignmentX(LEFT_ALIGNMENT);
        pillRow.add(quizPill);

        footer.add(caption);
        footer.add(pillRow);
        return footer;
    }

    /** Flat navigation item: burgundy fill and a left accent bar when selected. */
    private final class NavButton extends JButton {

        private boolean selectedItem;

        NavButton(String text) {
            super(text);
            setFont(AppTheme.bodyFont());
            setHorizontalAlignment(SwingConstants.LEFT);
            setBorder(AppTheme.padding(0, AppTheme.SPACE_MD, 0, AppTheme.SPACE_MD));
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setAlignmentX(LEFT_ALIGNMENT);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
            setPreferredSize(new Dimension(AppTheme.SIDEBAR_WIDTH - 2 * AppTheme.SPACE_MD, 42));
        }

        void setSelectedItem(boolean selectedItem) {
            this.selectedItem = selectedItem;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (selectedItem) {
                g2.setColor(AppTheme.BURGUNDY);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), AppTheme.RADIUS_CONTROL,
                        AppTheme.RADIUS_CONTROL);
                g2.setColor(AppTheme.CREAM);
                g2.fillRoundRect(0, 8, 3, getHeight() - 16, 3, 3);
            } else if (getModel().isRollover()) {
                g2.setColor(AppTheme.mix(AppTheme.DARK_CHOCOLATE, AppTheme.CREAM, 0.12f));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), AppTheme.RADIUS_CONTROL,
                        AppTheme.RADIUS_CONTROL);
            }
            g2.dispose();
            setForeground(selectedItem ? AppTheme.CREAM : AppTheme.MUTED_ON_DARK);
            super.paintComponent(g);
        }
    }

    // ------------------------------------------------------------------
    // Leaderboard (data from Person 4)
    // ------------------------------------------------------------------

    private JComponent buildLeaderboardPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, AppTheme.SPACE_LG));
        panel.setOpaque(false);
        panel.setBorder(AppTheme.padding(AppTheme.SPACE_XL));

        JPanel titles = new JPanel(new BorderLayout(0, AppTheme.SPACE_XS));
        titles.setOpaque(false);
        titles.add(AppTheme.pageTitle("Leaderboard"), BorderLayout.NORTH);
        titles.add(AppTheme.muted("Rankings as calculated by ScoreManager and Leaderboard. "
                + "The server owns every score; the dashboard only displays them."), BorderLayout.CENTER);

        JTable table = new JTable(leaderboardModel);
        leaderboardTable = table;
        AppTheme.styleTable(table);
        table.getColumnModel().getColumn(0).setPreferredWidth(70);
        table.getColumnModel().getColumn(1).setPreferredWidth(260);
        table.getColumnModel().getColumn(2).setPreferredWidth(90);
        table.getColumnModel().getColumn(3).setPreferredWidth(90);
        table.getColumnModel().getColumn(4).setPreferredWidth(90);
        table.getColumnModel().getColumn(5).setPreferredWidth(110);
        table.getColumnModel().getColumn(0).setCellRenderer(new RankRenderer());

        JScrollPane scroll = new JScrollPane(table);
        AppTheme.styleScrollPane(scroll);

        CardPanel card = new CardPanel("Standings",
                "Equal scores share a rank, as agreed in Section 12.");
        card.body().add(scroll, BorderLayout.CENTER);

        panel.add(titles, BorderLayout.NORTH);
        panel.add(card, BorderLayout.CENTER);
        return panel;
    }

    private void refreshLeaderboard() {
        List<PlayerResult> rankings = leaderboard.getRankings();
        leaderboardModel.setRows(rankings);
    }

    private static final class LeaderboardTableModel extends AbstractTableModel {

        private final String[] columns = {"Rank", "Participant", "Score", "Correct", "Wrong", "Accuracy"};
        private List<PlayerResult> rows = new ArrayList<>();

        void setRows(List<PlayerResult> rows) {
            this.rows = new ArrayList<>(rows);
            fireTableDataChanged();
        }

        PlayerResult rowAt(int index) {
            return rows.get(index);
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            PlayerResult row = rows.get(rowIndex);
            switch (columnIndex) {
                case 0:
                    return row.getRank();
                case 1:
                    return row.getPlayerName();
                case 2:
                    return row.getScore();
                case 3:
                    return row.getCorrectCount();
                case 4:
                    return row.getWrongCount();
                case 5:
                default:
                    return row.getSubmittedCount() == 0 ? "-"
                            : String.format(Locale.ROOT, "%.0f%%", row.getAccuracy());
            }
        }
    }

    private final class RankRenderer extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            label.setFont(AppTheme.bodyBoldFont());
            label.setForeground(AppTheme.BURGUNDY);
            label.setBorder(AppTheme.padding(0, AppTheme.SPACE_MD, 0, AppTheme.SPACE_MD));
            return label;
        }
    }

    private String playerName(String playerId) {
        for (SessionInfo session : sessionManager.getActiveSessions()) {
            if (session.getPlayerId().equals(playerId)) {
                return session.getPlayerName();
            }
        }
        PlayerResult result = scoreManager.getPlayerScore(playerId);
        return result == null || result.getPlayerName() == null ? playerId : result.getPlayerName();
    }

    // ------------------------------------------------------------------
    // Navigation
    // ------------------------------------------------------------------

    /** Switches the content area; no second window is ever created. */
    public void showSection(String section) {
        if (!SECTIONS.contains(section)) {
            return;
        }
        currentSection = section;
        cards.show(content, section);
        for (NavButton button : navButtons) {
            button.setSelectedItem(button.getText().equals(section));
        }
        if (PANEL_PARTICIPANTS.equals(section)) {
            participantsPanel.refresh();
        } else if (PANEL_CONTROL.equals(section)) {
            quizControlPanel.refresh();
        } else if (PANEL_NETWORK.equals(section)) {
            networkPanel.refresh();
        } else if (PANEL_LEADERBOARD.equals(section)) {
            refreshLeaderboard();
        }
    }

    public String getCurrentSection() {
        return currentSection;
    }

    public ParticipantsPanel getParticipantsPanel() {
        return participantsPanel;
    }

    public QuizControlPanel getQuizControlPanel() {
        return quizControlPanel;
    }

    public NetworkPanel getNetworkPanel() {
        return networkPanel;
    }

    public JTable getLeaderboardTable() {
        return leaderboardTable;
    }

    // ------------------------------------------------------------------
    // The admin window owns the live server. --demo loads five example questions, and no fake sessions.
    public static void main(String[] args) {
        boolean demo = args.length > 0 && "--demo".equals(args[0]);
        int portIndex = demo ? 1 : 0;
        int port = args.length > portIndex ? Integer.parseInt(args[portIndex]) : common.Protocol.PORT;
        SwingUtilities.invokeLater(() -> {
            AppTheme.install();
            QuizServer server = new QuizServer(port);
            if (demo) seedDemoQuestions(server.getQuizManager());
            new AdminDashboard(server).setVisible(true);
        });
    }

    private static void seedDemoQuestions(QuizManager quiz) {
        quiz.setTitle("General Networking Quiz");
        quiz.setDurationMinutes(2);
        quiz.addQuestion(new Question("Q1", "Which protocol is connection-oriented?",
                Arrays.asList("UDP", "TCP", "IP", "DNS"), 1));
        quiz.addQuestion(new Question("Q2", "What is the default port of HTTPS?",
                Arrays.asList("80", "22", "443", "8080"), 2));
        quiz.addQuestion(new Question("Q3", "Which class is the client side of a TCP connection?",
                Arrays.asList("ServerSocket", "DatagramSocket", "URLConnection", "Socket"), 3));
        quiz.addQuestion(new Question("Q4", "Which method blocks until a client connects?",
                Arrays.asList("bind()", "accept()", "listen()", "connect()"), 1));
        quiz.addQuestion(new Question("Q5", "Which protocol assigns IP addresses automatically?",
                Arrays.asList("DHCP", "FTP", "SMTP", "SNMP"), 0));
    }
}
