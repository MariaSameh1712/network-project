package admin;

import common.AppTheme;
import common.AppTheme.CardPanel;
import common.AppTheme.MetricCard;
import common.AppTheme.Pill;
import common.AppTheme.RoundedButton;
import common.AppTheme.StatusLabel;
import scoring.PlayerResult;
import scoring.ScoreManager;
import session.SecurityEvent;
import session.SessionInfo;
import session.SessionManager;
import session.SessionPolicy;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Participants panel for the Admin Dashboard (owner: Person 5).
 *
 * <p>Shows every participant with name/ID, device and IP, connection state and score;
 * a switch for the duplicate-login policy that calls {@code SessionManager.setPolicy()};
 * the blocked-attempts counter; and the security log from
 * {@code SessionManager.getSecurityLog()}.</p>
 *
 * <p>Reads only. Sessions come from Person 3's {@link SessionManager}, scores from
 * Person 4's {@link ScoreManager}. A one-second Swing timer re-reads those snapshots; it
 * never touches a socket and never blocks the Event Dispatch Thread.</p>
 */
public class ParticipantsPanel extends JPanel {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final SessionManager sessionManager;
    private final ScoreManager scoreManager;

    private final ParticipantTableModel tableModel = new ParticipantTableModel();
    private final SecurityLogTableModel logModel = new SecurityLogTableModel();
    private final Map<String, ParticipantRow> known = new LinkedHashMap<>();

    private final JTable table;
    private final JTable logTable;
    private final PolicySwitch policySwitch;
    private final JLabel policyName;
    private final JLabel policyHint;
    private final MetricCard totalCard;
    private final MetricCard connectedCard;
    private final MetricCard blockedCard;
    private final StatusLabel emptyHint;

    private Function<SessionInfo, String> deviceResolver;
    private javax.swing.Timer refreshTimer;
    private boolean updatingPolicySwitch;

    public ParticipantsPanel(SessionManager sessionManager, ScoreManager scoreManager) {
        super(new BorderLayout(0, AppTheme.SPACE_LG));
        this.sessionManager = sessionManager;
        this.scoreManager = scoreManager;

        setOpaque(false);
        setBorder(AppTheme.padding(AppTheme.SPACE_XL));

        // ---- header: title on the left, duplicate-login policy card on the right
        JPanel header = new JPanel(new BorderLayout(0, AppTheme.SPACE_LG));
        header.setOpaque(false);

        JPanel titles = new JPanel(new BorderLayout(0, AppTheme.SPACE_XS));
        titles.setOpaque(false);
        titles.add(AppTheme.pageTitle("Participants"), BorderLayout.NORTH);
        titles.add(AppTheme.muted("Who is connected, how they reached the server, and every blocked or "
                + "replaced login."), BorderLayout.CENTER);

        CardPanel policyCard = new CardPanel("Duplicate-login policy");
        policyCard.setPreferredSize(new Dimension(360, 116));

        policySwitch = new PolicySwitch();
        policyName = AppTheme.bodyBold("");
        policyHint = AppTheme.muted("");

        JPanel switchRow = new JPanel(new FlowLayout(FlowLayout.LEFT, AppTheme.SPACE_MD, 0));
        switchRow.setOpaque(false);
        switchRow.add(policySwitch);
        switchRow.add(policyName);

        JPanel policyBody = new JPanel(new BorderLayout(0, AppTheme.SPACE_XS));
        policyBody.setOpaque(false);
        policyBody.add(switchRow, BorderLayout.NORTH);
        policyBody.add(policyHint, BorderLayout.CENTER);
        policyCard.body().add(policyBody, BorderLayout.NORTH);

        header.add(titles, BorderLayout.CENTER);
        header.add(policyCard, BorderLayout.EAST);

        // ---- summary cards
        totalCard = new MetricCard("Known participants");
        connectedCard = new MetricCard("Connected now");
        blockedCard = new MetricCard("Blocked attempts");
        JPanel summary = new JPanel(new GridLayout(1, 3, AppTheme.SPACE_MD, 0));
        summary.setOpaque(false);
        summary.add(totalCard);
        summary.add(connectedCard);
        summary.add(blockedCard);

        JPanel north = new JPanel(new BorderLayout(0, AppTheme.SPACE_LG));
        north.setOpaque(false);
        north.add(header, BorderLayout.NORTH);
        north.add(summary, BorderLayout.CENTER);

        // ---- participant table
        table = new JTable(tableModel);
        AppTheme.styleTable(table);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        table.getColumnModel().getColumn(0).setPreferredWidth(220);
        table.getColumnModel().getColumn(1).setPreferredWidth(90);
        table.getColumnModel().getColumn(2).setPreferredWidth(230);
        table.getColumnModel().getColumn(3).setPreferredWidth(140);
        table.getColumnModel().getColumn(4).setPreferredWidth(140);
        table.getColumnModel().getColumn(5).setPreferredWidth(80);
        table.getColumnModel().getColumn(5).setCellRenderer(new ScoreRenderer());
        table.getColumnModel().getColumn(4).setCellRenderer(new ConnectionRenderer());

        JScrollPane tableScroll = new JScrollPane(table);
        AppTheme.styleScrollPane(tableScroll);

        CardPanel tableCard = new CardPanel("Participant list",
                "Scores and IP addresses come from the server. Device names are not sent by the client.");
        tableCard.body().add(tableScroll, BorderLayout.CENTER);

        emptyHint = new StatusLabel("No participants connected yet.", AppTheme.Status.WAITING);
        emptyHint.setBorder(AppTheme.padding(AppTheme.SPACE_SM, 0, 0, 0));
        tableCard.body().add(emptyHint, BorderLayout.SOUTH);

        // ---- security log
        logTable = new JTable(logModel);
        AppTheme.styleTable(logTable);
        logTable.getColumnModel().getColumn(0).setPreferredWidth(90);
        logTable.getColumnModel().getColumn(1).setPreferredWidth(200);
        logTable.getColumnModel().getColumn(2).setPreferredWidth(140);
        logTable.getColumnModel().getColumn(3).setPreferredWidth(140);
        logTable.getColumnModel().getColumn(4).setPreferredWidth(110);
        logTable.getColumnModel().getColumn(4).setCellRenderer(new ActionRenderer());

        JScrollPane logScroll = new JScrollPane(logTable);
        AppTheme.styleScrollPane(logScroll);

        CardPanel logCard = new CardPanel("Security log",
                "Newest first. Every blocked or replaced login attempt is recorded by SessionManager.");
        logCard.body().add(logScroll, BorderLayout.CENTER);
        logCard.setPreferredSize(new Dimension(0, 196));

        add(north, BorderLayout.NORTH);
        add(tableCard, BorderLayout.CENTER);
        add(logCard, BorderLayout.SOUTH);

        policySwitch.addActionListener(e -> applyPolicyFromSwitch());
        refresh();
    }

    // ------------------------------------------------------------------
    // Wiring
    // ------------------------------------------------------------------

    /**
     * Optional device label per session. Section 6 lists no device field on SessionInfo,
     * so the Device column shows Not reported unless the server supplies a label here.
     */
    public void setDeviceResolver(Function<SessionInfo, String> deviceResolver) {
        this.deviceResolver = deviceResolver;
        refresh();
    }

    /** Starts the one-second refresh; called automatically when the panel is shown. */
    public void startRefreshing() {
        if (refreshTimer == null) {
            refreshTimer = new javax.swing.Timer(1000, e -> refresh());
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

    /** Re-reads sessions, scores and the security log. Safe from any thread. */
    public void refresh() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refresh);
            return;
        }

        List<SessionInfo> sessions = new ArrayList<>(sessionManager.getActiveSessions());
        sessions.sort(Comparator.comparing(SessionInfo::getPlayerName, String.CASE_INSENSITIVE_ORDER));

        Set<String> onlineIds = new LinkedHashSet<>();
        List<ParticipantRow> rows = new ArrayList<>();
        for (SessionInfo session : sessions) {
            onlineIds.add(session.getPlayerId());
            ParticipantRow row = known.computeIfAbsent(session.getPlayerId(), id -> new ParticipantRow());
            row.playerId = session.getPlayerId();
            row.name = session.getPlayerName() == null || session.getPlayerName().isEmpty()
                    ? "(unnamed)" : session.getPlayerName();
            row.ip = session.getIpAddress() == null || session.getIpAddress().isEmpty()
                    ? "unknown" : session.getIpAddress();
            row.device = resolveDevice(session);
            row.connectedAt = session.getConnectedAt();
            row.online = true;
            PlayerResult result = scoreManager.getPlayerScore(session.getPlayerId());
            row.score = result == null ? 0 : result.getScore();
            row.correct = result == null ? 0 : result.getCorrectCount();
            rows.add(row);
        }
        // players that were seen before but are gone now stay visible as offline
        for (ParticipantRow previous : known.values()) {
            if (!onlineIds.contains(previous.playerId)) {
                previous.online = false;
                rows.add(previous);
            }
        }

        tableModel.setRows(rows);
        emptyHint.setVisible(rows.isEmpty());

        totalCard.setValue(String.valueOf(known.size()));
        connectedCard.setValue(String.valueOf(onlineIds.size()), AppTheme.SUCCESS);
        int blocked = sessionManager.getBlockedAttempts();
        blockedCard.setValue(String.valueOf(blocked), blocked > 0 ? AppTheme.ERROR : AppTheme.DARK_CHOCOLATE);

        logModel.setRows(sessionManager.getSecurityLog());
        updatePolicyControls();
    }

    private String resolveDevice(SessionInfo session) {
        if (deviceResolver != null) {
            try {
                String label = deviceResolver.apply(session);
                if (label != null && !label.trim().isEmpty()) {
                    return label.trim();
                }
            } catch (RuntimeException ignored) {
                // The join protocol does not supply a device name.
            }
        }
        return "Not reported";
    }

    // ------------------------------------------------------------------
    // Duplicate-login policy switch
    // ------------------------------------------------------------------

    private void updatePolicyControls() {
        SessionPolicy policy = sessionManager.getPolicy();
        boolean replaceOld = policy == SessionPolicy.REPLACE_OLD;
        updatingPolicySwitch = true;
        try {
            policySwitch.setSelected(replaceOld);
        } finally {
            updatingPolicySwitch = false;
        }
        policyName.setText(replaceOld ? "REPLACE OLD" : "BLOCK NEW");
        policyName.setForeground(replaceOld ? AppTheme.WARNING : AppTheme.SUCCESS);
        policyHint.setText(replaceOld
                ? "A second login with the same name closes the older session."
                : "A second login with the same name is rejected.");
    }

    private void applyPolicyFromSwitch() {
        if (updatingPolicySwitch) {
            return;
        }
        sessionManager.setPolicy(policySwitch.isSelected() ? SessionPolicy.REPLACE_OLD : SessionPolicy.BLOCK_NEW);
        updatePolicyControls();
    }

    /** Exposed for the integration tests and for keyboard/assistive access. */
    public void setPolicy(SessionPolicy policy) {
        sessionManager.setPolicy(policy);
        updatePolicyControls();
    }

    public JTable getParticipantsTable() {
        return table;
    }

    public JTable getSecurityLogTable() {
        return logTable;
    }

    // ------------------------------------------------------------------
    // Model rows
    // ------------------------------------------------------------------

    /** One participant line; kept after disconnect so it can be shown as offline. */
    private static final class ParticipantRow {
        String playerId = "";
        String name = "";
        String ip = "";
        String device = "";
        long connectedAt;
        int score;
        int correct;
        boolean online;
    }

    private static final class ParticipantTableModel extends AbstractTableModel {

        private final String[] columns = {"Name", "Player ID", "Device", "IP address", "Connection", "Score"};
        private List<ParticipantRow> rows = new ArrayList<>();

        void setRows(List<ParticipantRow> rows) {
            this.rows = new ArrayList<>(rows);
            fireTableDataChanged();
        }

        ParticipantRow rowAt(int index) {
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
            ParticipantRow row = rows.get(rowIndex);
            switch (columnIndex) {
                case 0:
                    return row.name;
                case 1:
                    return row.playerId;
                case 2:
                    return row.device;
                case 3:
                    return row.ip;
                case 4:
                    return row.online ? "Connected" : "Disconnected";
                case 5:
                default:
                    return row.score;
            }
        }
    }

    private static final class SecurityLogTableModel extends AbstractTableModel {

        private final String[] columns = {"Time", "Participant", "New IP", "Existing IP", "Action"};
        private List<SecurityEvent> rows = new ArrayList<>();

        void setRows(List<SecurityEvent> events) {
            this.rows = new ArrayList<>(events);
            fireTableDataChanged();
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
            SecurityEvent event = rows.get(rowIndex);
            switch (columnIndex) {
                case 0:
                    return TIME_FORMAT.format(Instant.ofEpochMilli(event.getTime()));
                case 1:
                    return event.getPlayerName();
                case 2:
                    return event.getNewIp();
                case 3:
                    return event.getExistingIp();
                case 4:
                default:
                    return event.getAction();
            }
        }
    }

    // ------------------------------------------------------------------
    // Renderers and the switch widget
    // ------------------------------------------------------------------

    /** Dims rows for participants that are no longer connected. */
    private class RowRenderer extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                boolean hasFocus, int row, int column) {
            Component component = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if (table.getModel() instanceof ParticipantTableModel) {
                ParticipantRow data = ((ParticipantTableModel) table.getModel()).rowAt(row);
                component.setForeground(data.online || isSelected ? AppTheme.DARK_CHOCOLATE : AppTheme.MUTED_TEXT);
            }
            setBorder(AppTheme.padding(0, AppTheme.SPACE_MD, 0, AppTheme.SPACE_MD));
            return component;
        }
    }

    private final class ConnectionRenderer extends RowRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            ParticipantRow data = ((ParticipantTableModel) table.getModel()).rowAt(row);
            label.setText(data.online ? "Connected" : "Disconnected");
            label.setIcon(new AppTheme.DotIcon(data.online ? AppTheme.SUCCESS : AppTheme.ERROR, 8));
            label.setIconTextGap(AppTheme.SPACE_SM);
            label.setForeground(data.online ? AppTheme.SUCCESS : AppTheme.ERROR);
            return label;
        }
    }

    private final class ScoreRenderer extends RowRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            label.setHorizontalAlignment(SwingConstants.LEFT);
            label.setFont(AppTheme.bodyBoldFont());
            return label;
        }
    }

    private final class ActionRenderer extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            String action = value == null ? "" : value.toString();
            label.setText(action);
            label.setFont(AppTheme.smallLabelFont());
            label.setForeground(SecurityEvent.ACTION_REPLACED.equals(action) ? AppTheme.WARNING : AppTheme.ERROR);
            label.setBorder(AppTheme.padding(0, AppTheme.SPACE_MD, 0, AppTheme.SPACE_MD));
            return label;
        }
    }

    /**
     * Two-state switch: left = BLOCK_NEW, right = REPLACE_OLD.
     * Painted by hand so it keeps the palette and the 6 px control radius.
     */
    private static final class PolicySwitch extends JToggleButton {

        private static final int TRACK_WIDTH = 46;
        private static final int TRACK_HEIGHT = 24;

        PolicySwitch() {
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(TRACK_WIDTH, TRACK_HEIGHT));
            setToolTipText("Switch between BLOCK_NEW (reject the second login) and "
                    + "REPLACE_OLD (close the older session).");
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean on = isSelected();
            Color track = on ? AppTheme.mix(AppTheme.WARNING, AppTheme.CREAM, 0.55f)
                    : AppTheme.mix(AppTheme.SUCCESS, AppTheme.CREAM, 0.6f);
            g2.setColor(track);
            g2.fillRoundRect(0, 0, TRACK_WIDTH, TRACK_HEIGHT, TRACK_HEIGHT, TRACK_HEIGHT);
            g2.setColor(AppTheme.BORDER);
            g2.drawRoundRect(0, 0, TRACK_WIDTH - 1, TRACK_HEIGHT - 1, TRACK_HEIGHT, TRACK_HEIGHT);

            int knob = TRACK_HEIGHT - 6;
            int x = on ? TRACK_WIDTH - knob - 3 : 3;
            g2.setColor(AppTheme.CARD);
            g2.fillOval(x, 3, knob, knob);
            g2.setColor(on ? AppTheme.WARNING : AppTheme.SUCCESS);
            g2.drawOval(x, 3, knob, knob);
            g2.dispose();
        }
    }
}
