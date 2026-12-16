package client;

import common.AppTheme;
import java.awt.*;
import javax.swing.JComponent;

/** Small signal-bars + latency display. Green below 60 ms, amber below 110 ms, red otherwise. */
public class ConnectionIndicator extends JComponent {
    private int latencyMs = -1;
    private boolean connected = true;

    public ConnectionIndicator() {
        setPreferredSize(new Dimension(92, 24));
        setToolTipText("Connection quality");
    }

    /** latencyMs &lt; 0 means "not measured yet". */
    public void update(boolean connected, int latencyMs) {
        this.connected = connected;
        this.latencyMs = latencyMs;
        setToolTipText(!connected ? "Disconnected" : latencyMs < 0 ? "Measuring…" : "Latency " + latencyMs + " ms");
        repaint();
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        AppTheme.aa(g2);
        Color c = !connected ? AppTheme.ERROR : latencyMs < 0 ? AppTheme.MUTED
                : latencyMs < 60 ? AppTheme.SUCCESS : latencyMs < 110 ? AppTheme.WARNING : AppTheme.ERROR;
        int bars = !connected ? 0 : latencyMs < 0 ? 1 : latencyMs < 60 ? 4 : latencyMs < 90 ? 3 : latencyMs < 130 ? 2 : 1;
        int x = 2, base = getHeight() - 5;
        for (int i = 0; i < 4; i++) {
            int h = 4 + i * 3;
            g2.setColor(i < bars ? c : AppTheme.LINE);
            g2.fillRoundRect(x + i * 6, base - h, 4, h, 2, 2);
        }
        g2.setFont(AppTheme.body(Font.BOLD, 12));
        g2.setColor(c);
        String text = !connected ? "Offline" : latencyMs < 0 ? "-- ms" : latencyMs + " ms";
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(text, 32, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
        g2.dispose();
    }
}
