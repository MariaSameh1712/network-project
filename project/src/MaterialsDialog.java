package client;

import common.AppTheme;
import java.awt.*;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Window listing the files shared by the Admin, with Download buttons and progress bars. */
public class MaterialsDialog extends JDialog {
    private final ClientNavigator nav;
    private final ClientSession session;
    private final JPanel list = new JPanel();
    private final Map<String, JPanel> rowPanels = new HashMap<>();
    private String signature = "";

    public MaterialsDialog(ClientFrame owner, ClientNavigator nav) {
        super(owner, "Materials", false);
        this.nav = nav;
        this.session = nav.getSession();
        setSize(560, 520);
        setMinimumSize(new Dimension(460, 360));
        setLocationRelativeTo(owner);
        getContentPane().setBackground(AppTheme.CREAM);
        setLayout(new BorderLayout(0, 12));
        ((JComponent) getContentPane()).setBorder(new EmptyBorder(20, 22, 18, 22));

        JPanel head = new JPanel();
        head.setOpaque(false);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        JLabel title = AppTheme.headingLabel("MATERIALS", 24);
        JLabel sub = AppTheme.label("Files shared by your teacher through the server.", Font.PLAIN, 13, AppTheme.MUTED);
        title.setAlignmentX(LEFT_ALIGNMENT);
        sub.setAlignmentX(LEFT_ALIGNMENT);
        head.add(title);
        head.add(Box.createVerticalStrut(4));
        head.add(sub);
        add(head, BorderLayout.NORTH);

        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setBackground(Color.WHITE);
        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(BorderFactory.createLineBorder(AppTheme.LINE));
        sp.getViewport().setBackground(Color.WHITE);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        add(sp, BorderLayout.CENTER);

        JPanel foot = new JPanel(new BorderLayout());
        foot.setOpaque(false);
        JLabel where = AppTheme.label("Saved in: " + nav.getDownloadsFolder().getAbsolutePath(), Font.PLAIN, 11, AppTheme.MUTED);
        where.setToolTipText(nav.getDownloadsFolder().getAbsolutePath());
        foot.add(where, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        JButton open = AppTheme.secondaryButton("Open folder");
        JButton close = AppTheme.primaryButton("Close");
        open.addActionListener(e -> openFolder());
        close.addActionListener(e -> dispose());
        buttons.add(open);
        buttons.add(close);
        foot.add(buttons, BorderLayout.EAST);
        add(foot, BorderLayout.SOUTH);
        refresh();
    }

    private void openFolder() {
        try {
            java.io.File f = nav.getDownloadsFolder();
            if (!f.exists()) f.mkdirs();
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(f);
        } catch (IOException | UnsupportedOperationException ex) {
            JOptionPane.showMessageDialog(this, "The folder cannot be opened: " + nav.getDownloadsFolder().getAbsolutePath());
        }
    }

    /** Rebuilds the list when the set of files changed; otherwise only updates states. */
    public void refresh() {
        StringBuilder sig = new StringBuilder();
        for (SharedFileInfo f : session.files.values()) sig.append(f.fileId).append(',');
        if (!sig.toString().equals(signature)) {
            signature = sig.toString();
            rebuild();
        }
        for (SharedFileInfo f : session.files.values()) updateRow(f);
    }

    private void rebuild() {
        list.removeAll();
        rowPanels.clear();
        if (session.files.isEmpty()) {
            JLabel empty = AppTheme.label("No files have been shared yet.", Font.PLAIN, 14, AppTheme.MUTED);
            empty.setBorder(new EmptyBorder(24, 20, 24, 20));
            list.add(empty);
        } else {
            for (SharedFileInfo f : session.files.values()) {
                JPanel row = new JPanel(new BorderLayout(14, 0));
                row.setBackground(Color.WHITE);
                row.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 0, AppTheme.LINE), new EmptyBorder(12, 14, 12, 14)));
                row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 76));
                row.setAlignmentX(LEFT_ALIGNMENT);
                rowPanels.put(f.fileId, row);
                list.add(row);
            }
        }
        list.revalidate();
        list.repaint();
    }

    private void updateRow(SharedFileInfo f) {
        JPanel row = rowPanels.get(f.fileId);
        if (row == null) return;
        row.removeAll();
        JLabel badge = new JLabel(f.extension().length() > 4 ? f.extension().substring(0, 4) : f.extension(), SwingConstants.CENTER);
        badge.setOpaque(true);
        badge.setBackground(AppTheme.BURGUNDY);
        badge.setForeground(Color.WHITE);
        badge.setFont(AppTheme.body(Font.BOLD, 10));
        badge.setPreferredSize(new Dimension(40, 46));
        row.add(badge, BorderLayout.WEST);

        JPanel mid = new JPanel();
        mid.setOpaque(false);
        mid.setLayout(new BoxLayout(mid, BoxLayout.Y_AXIS));
        JLabel name = AppTheme.label(f.fileName, Font.BOLD, 14, AppTheme.CHOCOLATE);
        name.setToolTipText(f.fileName);
        name.setAlignmentX(LEFT_ALIGNMENT);
        JLabel size = AppTheme.label(SharedFileInfo.formatSize(f.sizeBytes), Font.PLAIN, 12, AppTheme.MUTED);
        size.setAlignmentX(LEFT_ALIGNMENT);
        mid.add(name);
        mid.add(size);
        Integer pct = session.progress.get(f.fileId);
        boolean done = session.downloaded.contains(f.fileId);
        String error = session.downloadError.get(f.fileId);
        JComponent action;
        if (done) {
            action = AppTheme.label("SAVED", Font.BOLD, 12, AppTheme.SUCCESS);
        } else if (pct != null) {
            JProgressBar bar = new JProgressBar(0, 100);
            AppTheme.styleProgressBar(bar);
            bar.setValue(pct);
            bar.setAlignmentX(LEFT_ALIGNMENT);
            bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 8));
            mid.add(Box.createVerticalStrut(6));
            mid.add(bar);
            action = AppTheme.label(pct + "%", Font.BOLD, 12, AppTheme.MUTED);
        } else {
            JButton b = AppTheme.primaryButton(error != null ? "Retry" : "Download");
            b.setPreferredSize(new Dimension(120, 34));
            b.setEnabled(session.connected);
            b.addActionListener(e -> nav.downloadFile(f.fileId));
            action = b;
            if (error != null) {
                JLabel err = AppTheme.label(error, Font.PLAIN, 11, AppTheme.ERROR);
                err.setAlignmentX(LEFT_ALIGNMENT);
                mid.add(err);
            }
        }
        row.add(mid, BorderLayout.CENTER);
        JPanel east = new JPanel(new GridBagLayout());
        east.setOpaque(false);
        east.add(action);
        row.add(east, BorderLayout.EAST);
        row.revalidate();
        row.repaint();
    }
}
