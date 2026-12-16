package admin;

import common.AppTheme;
import common.AppTheme.CardPanel;
import common.AppTheme.MetricCard;
import network.NetworkMonitor;
import network.NetworkStats;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.geom.GeneralPath;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Network panel for the Admin Dashboard (owner: Person 5).
 *
 * <p>Summary cards for average latency, messages sent, messages received and average
 * response time; a line chart of the last 40 seconds drawn in {@code paintComponent} from
 * {@code NetworkMonitor.getLatencyHistory(40)}; and a per-participant table coloured by the
 * shared quality rule (GOOD below 60 ms, FAIR below 110 ms, POOR otherwise).</p>
 *
 * <p>Everything on screen comes from Person 4's {@link NetworkMonitor} snapshots. The
 * one-second Swing timer only reads those snapshots; it never waits on a socket and never
 * blocks the Event Dispatch Thread.</p>
 */
public class NetworkPanel extends JPanel {

    private static final int WINDOW_SECONDS = 40;

    private final NetworkMonitor networkMonitor;
    private final LatencyChart chart = new LatencyChart();
    private final StatsTableModel tableModel = new StatsTableModel();
    private final JTable table;
    private final MetricCard latencyCard = new MetricCard("Average latency");
    private final MetricCard sentCard = new MetricCard("Messages sent");
    private final MetricCard receivedCard = new MetricCard("Messages received");
    private final MetricCard responseCard = new MetricCard("Average response time");
    private final JLabel windowLabel = AppTheme.muted("last " + WINDOW_SECONDS + " seconds");

    private final Map<String, NetworkStats> known = new LinkedHashMap<>();
    private Function<String, String> nameResolver = Function.identity();
    private javax.swing.Timer refreshTimer;

    public NetworkPanel(NetworkMonitor networkMonitor) {
        super(new BorderLayout(0, AppTheme.SPACE_LG));
        this.networkMonitor = networkMonitor;

        setOpaque(false);
        setBorder(AppTheme.padding(AppTheme.SPACE_XL));

        JPanel titles = new JPanel(new BorderLayout(0, AppTheme.SPACE_XS));
        titles.setOpaque(false);
        titles.add(AppTheme.pageTitle("Network"), BorderLayout.NORTH);
        titles.add(AppTheme.muted("Latency, message counts and answer response times recorded by "
                + "NetworkMonitor. Ping interval 2 s; latency is the round-trip time divided by two."),
                BorderLayout.CENTER);

        JPanel summary = new JPanel(new GridLayout(1, 4, AppTheme.SPACE_MD, 0));
        summary.setOpaque(false);
        summary.add(latencyCard);
        summary.add(sentCard);
        summary.add(receivedCard);
        summary.add(responseCard);

        JPanel north = new JPanel(new BorderLayout(0, AppTheme.SPACE_LG));
        north.setOpaque(false);
        north.add(titles, BorderLayout.NORTH);
        north.add(summary, BorderLayout.CENTER);

        // ---- chart card
        CardPanel chartCard = new CardPanel("Average latency", "Sampled once per second by NetworkMonitor.");
        chartCard.header().add(windowLabel, BorderLayout.EAST);
        chart.setPreferredSize(new Dimension(0, 175));
        chartCard.body().add(chart, BorderLayout.CENTER);

        // ---- per-participant table
        table = new JTable(tableModel);
        AppTheme.styleTable(table);
        table.getColumnModel().getColumn(0).setPreferredWidth(190);
        table.getColumnModel().getColumn(1).setPreferredWidth(90);
        table.getColumnModel().getColumn(2).setPreferredWidth(100);
        table.getColumnModel().getColumn(3).setPreferredWidth(80);
        table.getColumnModel().getColumn(4).setPreferredWidth(90);
        table.getColumnModel().getColumn(5).setPreferredWidth(120);
        table.getColumnModel().getColumn(6).setPreferredWidth(110);
        table.getColumnModel().getColumn(1).setCellRenderer(new LatencyRenderer());
        table.getColumnModel().getColumn(2).setCellRenderer(new QualityRenderer());
        table.getColumnModel().getColumn(6).setCellRenderer(new StatusRenderer());

        JScrollPane scroll = new JScrollPane(table);
        AppTheme.styleScrollPane(scroll);

        CardPanel tableCard = new CardPanel("Per-participant network health");
        tableCard.body().add(scroll, BorderLayout.CENTER);

        JPanel body = new JPanel(new BorderLayout(0, AppTheme.SPACE_LG));
        body.setOpaque(false);
        body.add(chartCard, BorderLayout.NORTH);
        body.add(tableCard, BorderLayout.CENTER);

        add(north, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);

        refresh();
    }

    /** Maps a playerId to a display name; the panel falls back to the ID. */
    public void setNameResolver(Function<String, String> nameResolver) {
        if (nameResolver != null) {
            this.nameResolver = nameResolver;
        }
        refresh();
    }

    // ------------------------------------------------------------------
    // Refresh
    // ------------------------------------------------------------------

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

    /** Re-reads the NetworkMonitor snapshots. Safe from any thread. */
    public void refresh() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refresh);
            return;
        }

        List<NetworkStats> live = new ArrayList<>(networkMonitor.getAllStats());
        live.sort(Comparator.comparing(NetworkStats::getPlayerId));

        List<Row> rows = new ArrayList<>();
        for (NetworkStats stats : live) {
            known.put(stats.getPlayerId(), stats);
            rows.add(new Row(stats, true));
        }
        for (NetworkStats remembered : known.values()) {
            boolean stillLive = false;
            for (NetworkStats stats : live) {
                if (stats.getPlayerId().equals(remembered.getPlayerId())) {
                    stillLive = true;
                    break;
                }
            }
            if (!stillLive) {
                rows.add(new Row(remembered, false));
            }
        }

        tableModel.setRows(rows);
        chart.setSamples(networkMonitor.getLatencyHistory(WINDOW_SECONDS));

        int average = networkMonitor.getAverageLatency();
        latencyCard.setValue(live.isEmpty() ? "-" : average + " ms", live.isEmpty()
                ? AppTheme.MUTED_TEXT : AppTheme.qualityColor(NetworkStats.qualityFor(average)));
        sentCard.setValue(String.valueOf(networkMonitor.getTotalSent()));
        receivedCard.setValue(String.valueOf(networkMonitor.getTotalReceived()));
        int response = networkMonitor.getAverageResponseTime();
        responseCard.setValue(response + " ms", AppTheme.DARK_CHOCOLATE);
    }

    public JTable getStatsTable() {
        return table;
    }

    public LatencyChart getChart() {
        return chart;
    }

    // ------------------------------------------------------------------
    // Table model
    // ------------------------------------------------------------------

    /** One row: live stats plus whether the participant is still connected. */
    private final class Row {
        final String playerId;
        final String name;
        final int latencyMs;
        final String quality;
        final int sent;
        final int received;
        final int responseMs;
        final boolean online;

        Row(NetworkStats stats, boolean online) {
            this.playerId = stats.getPlayerId();
            String resolved;
            try {
                resolved = nameResolver.apply(stats.getPlayerId());
            } catch (RuntimeException e) {
                resolved = null;
            }
            this.name = resolved == null || resolved.trim().isEmpty() ? stats.getPlayerId() : resolved;
            this.latencyMs = stats.getLatencyMs();
            this.quality = stats.getQuality();
            this.sent = stats.getMessagesSent();
            this.received = stats.getMessagesReceived();
            this.responseMs = stats.getAverageResponseMs();
            this.online = online;
        }
    }

    private static final class StatsTableModel extends AbstractTableModel {

        private final String[] columns = {"Participant", "Latency", "Quality", "Sent", "Received",
                "Avg response", "Connection"};
        private List<Row> rows = new ArrayList<>();

        void setRows(List<Row> rows) {
            this.rows = new ArrayList<>(rows);
            fireTableDataChanged();
        }

        Row rowAt(int index) {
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
            Row row = rows.get(rowIndex);
            switch (columnIndex) {
                case 0:
                    return row.name;
                case 1:
                    return row.latencyMs + " ms";
                case 2:
                    return row.quality;
                case 3:
                    return row.sent;
                case 4:
                    return row.received;
                case 5:
                    return row.responseMs + " ms";
                case 6:
                default:
                    return row.online ? "Online" : "Offline";
            }
        }
    }

    // ------------------------------------------------------------------
    // Renderers
    // ------------------------------------------------------------------

    private final class LatencyRenderer extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            Row data = ((StatsTableModel) table.getModel()).rowAt(row);
            label.setFont(AppTheme.bodyBoldFont());
            label.setForeground(data.online ? AppTheme.qualityColor(data.quality) : AppTheme.MUTED_TEXT);
            label.setBorder(AppTheme.padding(0, AppTheme.SPACE_MD, 0, AppTheme.SPACE_MD));
            return label;
        }
    }

    private final class QualityRenderer extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            Row data = ((StatsTableModel) table.getModel()).rowAt(row);
            Color color = data.online ? AppTheme.qualityColor(data.quality) : AppTheme.MUTED_TEXT;
            label.setText(data.quality);
            label.setFont(AppTheme.smallLabelFont());
            label.setForeground(color);
            label.setIcon(new AppTheme.DotIcon(color, 8));
            label.setIconTextGap(AppTheme.SPACE_SM);
            label.setBorder(AppTheme.padding(0, AppTheme.SPACE_MD, 0, AppTheme.SPACE_MD));
            return label;
        }
    }

    private final class StatusRenderer extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            Row data = ((StatsTableModel) table.getModel()).rowAt(row);
            label.setText(data.online ? "Online" : "Offline");
            label.setForeground(data.online ? AppTheme.SUCCESS : AppTheme.ERROR);
            label.setIcon(new AppTheme.DotIcon(data.online ? AppTheme.SUCCESS : AppTheme.ERROR, 8));
            label.setIconTextGap(AppTheme.SPACE_SM);
            label.setBorder(AppTheme.padding(0, AppTheme.SPACE_MD, 0, AppTheme.SPACE_MD));
            return label;
        }
    }

    // ------------------------------------------------------------------
    // Chart
    // ------------------------------------------------------------------

    /**
     * Latency line chart for the last {@link #WINDOW_SECONDS} samples.
     * The Y axis always shows at least 120 ms so the two quality thresholds stay visible.
     */
    public static final class LatencyChart extends JPanel {

        private static final int PADDING_LEFT = 42;
        private static final int PADDING_RIGHT = 12;
        private static final int PADDING_TOP = 14;
        private static final int PADDING_BOTTOM = 22;

        private List<Integer> samples = new ArrayList<>();

        public LatencyChart() {
            setOpaque(false);
        }

        public void setSamples(List<Integer> samples) {
            this.samples = samples == null ? new ArrayList<>() : new ArrayList<>(samples);
            repaint();
        }

        public List<Integer> getSamples() {
            return new ArrayList<>(samples);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int width = getWidth();
            int height = getHeight();
            int plotLeft = PADDING_LEFT;
            int plotTop = PADDING_TOP;
            int plotWidth = Math.max(1, width - PADDING_LEFT - PADDING_RIGHT);
            int plotHeight = Math.max(1, height - PADDING_TOP - PADDING_BOTTOM);
            int plotBottom = plotTop + plotHeight;

            int maxValue = 120;
            for (Integer sample : samples) {
                if (sample != null && sample > maxValue) {
                    maxValue = sample;
                }
            }
            maxValue = (int) (Math.ceil(maxValue / 20d) * 20);

            g2.setFont(AppTheme.bodyFont(10));
            g2.setColor(AppTheme.mix(AppTheme.WARM_BEIGE, AppTheme.CREAM, 0.35f));
            for (int i = 0; i <= 4; i++) {
                int y = plotTop + (int) Math.round(plotHeight * i / 4d);
                g2.drawLine(plotLeft, y, plotLeft + plotWidth, y);
                int value = Math.round(maxValue * (4 - i) / 4f);
                g2.setColor(AppTheme.MUTED_TEXT);
                String label = value + "";
                int labelWidth = g2.getFontMetrics().stringWidth(label);
                g2.drawString(label, plotLeft - 8 - labelWidth, y + 4);
                g2.setColor(AppTheme.mix(AppTheme.WARM_BEIGE, AppTheme.CREAM, 0.35f));
            }

            // quality thresholds: GOOD below 60 ms, FAIR below 110 ms
            drawThreshold(g2, 60, AppTheme.SUCCESS, "60", plotLeft, plotWidth, plotTop, plotHeight, maxValue);
            drawThreshold(g2, 110, AppTheme.WARNING, "110", plotLeft, plotWidth, plotTop, plotHeight, maxValue);

            if (samples.isEmpty()) {
                g2.setColor(AppTheme.MUTED_TEXT);
                g2.setFont(AppTheme.bodyFont(12));
                String text = "No samples yet. The chart fills as soon as clients connect.";
                int textWidth = g2.getFontMetrics().stringWidth(text);
                g2.drawString(text, plotLeft + Math.max(0, (plotWidth - textWidth) / 2),
                        plotTop + plotHeight / 2);
                g2.dispose();
                return;
            }

            int slots = Math.max(WINDOW_SECONDS, samples.size());
            double stepX = plotWidth / (double) Math.max(1, slots - 1);

            GeneralPath line = new GeneralPath();
            List<int[]> points = new ArrayList<>();
            for (int i = 0; i < samples.size(); i++) {
                int value = samples.get(i) == null ? 0 : samples.get(i);
                double ratio = Math.min(1d, value / (double) maxValue);
                int x = plotLeft + (int) Math.round((slots - samples.size() + i) * stepX);
                int y = plotBottom - (int) Math.round(ratio * plotHeight);
                points.add(new int[]{x, y});
                if (i == 0) {
                    line.moveTo(x, y);
                } else {
                    line.lineTo(x, y);
                }
            }

            // soft area under the line
            GeneralPath area = new GeneralPath(line);
            area.lineTo(points.get(points.size() - 1)[0], plotBottom);
            area.lineTo(points.get(0)[0], plotBottom);
            area.closePath();
            g2.setColor(AppTheme.alpha(AppTheme.BURGUNDY, 28));
            g2.fill(area);

            g2.setColor(AppTheme.BURGUNDY);
            g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(line);

            g2.setColor(AppTheme.BURGUNDY);
            for (int[] point : points) {
                g2.fillOval(point[0] - 2, point[1] - 2, 5, 5);
            }

            // axis labels
            g2.setColor(AppTheme.MUTED_TEXT);
            g2.setFont(AppTheme.bodyFont(10));
            g2.drawString("now", plotLeft + plotWidth - g2.getFontMetrics().stringWidth("now"),
                    plotBottom + 15);
            g2.drawString("-" + slots + " s", plotLeft, plotBottom + 15);

            g2.dispose();
        }

        private void drawThreshold(Graphics2D g2, int value, Color color, String label, int plotLeft,
                int plotWidth, int plotTop, int plotHeight, int maxValue) {
            if (value > maxValue) {
                return;
            }
            int y = plotTop + (int) Math.round(plotHeight * (1 - value / (double) maxValue));
            g2.setColor(AppTheme.alpha(color, 120));
            g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f,
                    new float[]{4f, 4f}, 0f));
            g2.drawLine(plotLeft, y, plotLeft + plotWidth, y);
            g2.setStroke(new BasicStroke(1f));
            g2.setColor(color);
            g2.setFont(AppTheme.bodyFont(10));
            g2.drawString(label, plotLeft + plotWidth - g2.getFontMetrics().stringWidth(label) - 2, y - 3);
        }
    }
}
