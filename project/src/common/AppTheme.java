package common;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JViewport;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.table.JTableHeader;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.ActionListener;
import java.awt.font.TextAttribute;
import java.awt.geom.RoundRectangle2D;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class AppTheme {

    public static final Color CREAM = new Color(0xF8F1E7);

    public static final Color WARM_BEIGE = new Color(0xD8C3A5);

    public static final Color COFFEE_BROWN = new Color(0x8B6B4A);

    public static final Color BURGUNDY = new Color(0x6B2C2C);

    public static final Color DARK_CHOCOLATE = new Color(0x3E2723);

    public static final Color SUCCESS = new Color(0x4A7A3F);

    public static final Color WARNING = new Color(0x946018);

    public static final Color ERROR = new Color(0xC0412C);

    public static final Color PAGE_BACKGROUND = mix(CREAM, WARM_BEIGE, 0.38f);

    public static final Color CARD = mix(CREAM, Color.WHITE, 0.45f);

    public static final Color BORDER = mix(WARM_BEIGE, CREAM, 0.25f);

    public static final Color MUTED_TEXT = COFFEE_BROWN;

    public static final Color TEXT_ON_DARK = CREAM;

    public static final Color MUTED_ON_DARK = mix(CREAM, DARK_CHOCOLATE, 0.45f);

    public static final int SPACE_XS = 4;
    public static final int SPACE_SM = 8;
    public static final int SPACE_MD = 12;
    public static final int SPACE_LG = 16;
    public static final int SPACE_XL = 24;
    public static final int SPACE_XXL = 32;

    public static final int RADIUS_CONTROL = 6;
    public static final int RADIUS_CARD = 8;

    public static final int CONTROL_HEIGHT = 40;
    public static final int TABLE_ROW_HEIGHT = 44;
    public static final int TABLE_HEADER_HEIGHT = 36;

    public static final int ADMIN_WIDTH = 1240;
    public static final int ADMIN_HEIGHT = 780;
    public static final int ADMIN_MIN_WIDTH = 1100;
    public static final int ADMIN_MIN_HEIGHT = 680;
    public static final int SIDEBAR_WIDTH = 200;
    public static final int HEADER_HEIGHT = 58;

    public static final int PAGE_TITLE_SIZE = 30;
    public static final int SECTION_TITLE_SIZE = 20;
    public static final int BODY_SIZE = 14;
    public static final int SMALL_LABEL_SIZE = 11;
    public static final int BUTTON_SIZE = 14;
    public static final int TIMER_SIZE = 40;

    public static final String HEADING_FAMILY = firstAvailable("Playfair Display", "Georgia", "Serif");

    public static final String BODY_FAMILY = firstAvailable("Montserrat", "Segoe UI", "SansSerif");

    private AppTheme() {

    }

    private static String firstAvailable(String... families) {
        Set<String> installed = new HashSet<>();
        try {
            String[] names = GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getAvailableFontFamilyNames(Locale.ROOT);
            for (String n : names) {
                installed.add(n.toLowerCase(Locale.ROOT));
            }
        } catch (Throwable ignored) {

        }
        for (String candidate : families) {
            if (installed.contains(candidate.toLowerCase(Locale.ROOT))) {
                return candidate;
            }
        }
        return families[families.length - 1];
    }

    public static Font pageTitleFont() {
        return new Font(HEADING_FAMILY, Font.BOLD, PAGE_TITLE_SIZE);
    }

    public static Font sectionTitleFont() {
        return new Font(HEADING_FAMILY, Font.BOLD, SECTION_TITLE_SIZE);
    }

    public static Font headingFont(int size) {
        return new Font(HEADING_FAMILY, Font.BOLD, size);
    }

    public static Font bodyFont() {
        return new Font(BODY_FAMILY, Font.PLAIN, BODY_SIZE);
    }

    public static Font bodyFont(int size) {
        return new Font(BODY_FAMILY, Font.PLAIN, size);
    }

    public static Font bodyBoldFont() {
        return new Font(BODY_FAMILY, Font.BOLD, BODY_SIZE);
    }

    public static Font smallLabelFont() {
        Map<TextAttribute, Object> attributes = new HashMap<>();
        attributes.put(TextAttribute.TRACKING, 0.09f);
        return new Font(BODY_FAMILY, Font.BOLD, SMALL_LABEL_SIZE).deriveFont(attributes);
    }

    public static Font buttonFont() {
        return new Font(BODY_FAMILY, Font.BOLD, BUTTON_SIZE);
    }

    public static Font timerFont() {
        Map<TextAttribute, Object> attributes = new HashMap<>();
        attributes.put(TextAttribute.TRACKING, 0.02f);
        return new Font(BODY_FAMILY, Font.BOLD, TIMER_SIZE).deriveFont(attributes);
    }

    public static JLabel pageTitle(String text) {
        JLabel label = new JLabel(text.toUpperCase(Locale.ROOT));
        label.setFont(pageTitleFont());
        label.setForeground(DARK_CHOCOLATE);
        return label;
    }

    public static JLabel sectionTitle(String text) {
        JLabel label = new JLabel(text);
        label.setFont(sectionTitleFont());
        label.setForeground(DARK_CHOCOLATE);
        return label;
    }

    public static JLabel label(String text) {
        JLabel label = new JLabel(text);
        label.setFont(bodyFont());
        label.setForeground(DARK_CHOCOLATE);
        return label;
    }

    public static JLabel bodyBold(String text) {
        JLabel label = new JLabel(text);
        label.setFont(bodyBoldFont());
        label.setForeground(DARK_CHOCOLATE);
        return label;
    }

    public static JLabel fieldLabel(String text) {
        JLabel label = new JLabel(text.toUpperCase(Locale.ROOT));
        label.setFont(smallLabelFont());
        label.setForeground(MUTED_TEXT);
        return label;
    }

    public static JLabel muted(String text) {
        JLabel label = new JLabel(text);
        label.setFont(bodyFont(12));
        label.setForeground(MUTED_TEXT);
        return label;
    }

    public enum Variant {

        PRIMARY,

        SECONDARY,

        SUCCESS,

        DANGER
    }

    public static class RoundedButton extends JButton {

        private final Variant variant;

        public RoundedButton(String text, Variant variant) {
            super(text);
            this.variant = variant;
            setFont(buttonFont());
            setFocusPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setBorderPainted(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(0, SPACE_LG, 0, SPACE_LG));
            setMargin(new Insets(0, SPACE_LG, 0, SPACE_LG));
        }

        public static RoundedButton primary(String text) {
            return new RoundedButton(text, Variant.PRIMARY);
        }

        public static RoundedButton secondary(String text) {
            return new RoundedButton(text, Variant.SECONDARY);
        }

        public static RoundedButton success(String text) {
            return new RoundedButton(text, Variant.SUCCESS);
        }

        public static RoundedButton danger(String text) {
            return new RoundedButton(text, Variant.DANGER);
        }

        public Variant getVariant() {
            return variant;
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            return new Dimension(size.width, CONTROL_HEIGHT);
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        private Color fill() {
            if (!isEnabled()) {
                return mix(CREAM, WARM_BEIGE, 0.55f);
            }
            switch (variant) {
                case SUCCESS:
                    return SUCCESS;
                case DANGER:
                    return AppTheme.ERROR;
                case SECONDARY:
                    return getModel().isPressed() ? mix(CREAM, WARM_BEIGE, 0.75f)
                            : getModel().isRollover() ? mix(CREAM, WARM_BEIGE, 0.45f) : CARD;
                case PRIMARY:
                default:
                    return getModel().isPressed() ? mix(BURGUNDY, DARK_CHOCOLATE, 0.45f)
                            : getModel().isRollover() ? mix(BURGUNDY, Color.WHITE, 0.14f) : BURGUNDY;
            }
        }

        private Color textColor() {
            if (!isEnabled()) {
                return mix(MUTED_TEXT, CREAM, 0.45f);
            }
            return variant == Variant.SECONDARY ? DARK_CHOCOLATE : CREAM;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int width = getWidth();
            int height = getHeight();
            RoundRectangle2D shape = new RoundRectangle2D.Float(0.5f, 0.5f, width - 1f, height - 1f,
                    RADIUS_CONTROL, RADIUS_CONTROL);
            g2.setColor(fill());
            g2.fill(shape);
            if (variant == Variant.SECONDARY || !isEnabled()) {
                g2.setColor(isEnabled() ? BORDER : mix(BORDER, CREAM, 0.4f));
                g2.setStroke(new BasicStroke(1f));
                g2.draw(shape);
            }
            if (isFocusOwner() && isEnabled()) {
                g2.setColor(alpha(COFFEE_BROWN, 150));
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(new RoundRectangle2D.Float(2.2f, 2.2f, width - 4.4f, height - 4.4f,
                        RADIUS_CONTROL, RADIUS_CONTROL));
            }
            g2.dispose();

            Color previous = getForeground();
            setForeground(textColor());
            super.paintComponent(g);
            setForeground(previous);
        }
    }

    public static class RoundedTextField extends JTextField {

        private boolean error;

        public RoundedTextField() {
            this("", 0);
        }

        public RoundedTextField(int columns) {
            this("", columns);
        }

        public RoundedTextField(String text, int columns) {
            super(text, columns);
            setOpaque(false);
            setFont(bodyFont());
            setForeground(DARK_CHOCOLATE);
            setCaretColor(DARK_CHOCOLATE);
            setBorder(BorderFactory.createEmptyBorder(0, SPACE_MD, 0, SPACE_MD));
            setSelectionColor(mix(BURGUNDY, CREAM, 0.72f));
            setSelectedTextColor(DARK_CHOCOLATE);
        }

        public boolean isErrorState() {
            return error;
        }

        public void setErrorState(boolean error) {
            if (this.error != error) {
                this.error = error;
                repaint();
            }
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            return new Dimension(size.width, CONTROL_HEIGHT);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, CONTROL_HEIGHT);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D shape = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f,
                    RADIUS_CONTROL, RADIUS_CONTROL);
            g2.setColor(isEnabled() ? CARD : mix(CREAM, WARM_BEIGE, 0.5f));
            g2.fill(shape);
            g2.setColor(error ? AppTheme.ERROR : isFocusOwner() ? COFFEE_BROWN : BORDER);
            g2.setStroke(new BasicStroke(error || isFocusOwner() ? 1.6f : 1f));
            g2.draw(shape);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    public static class DotIcon implements javax.swing.Icon {

        private final Color color;
        private final int diameter;

        public DotIcon(Color color, int diameter) {
            this.color = color;
            this.diameter = diameter;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.fillOval(x, y, diameter, diameter);
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return diameter;
        }

        @Override
        public int getIconHeight() {
            return diameter;
        }
    }

    public enum Status {
        CONNECTED, WAITING, FINISHED, DISCONNECTED, ERROR, NEUTRAL
    }

    public static Color colorFor(Status status) {
        switch (status) {
            case CONNECTED:
                return SUCCESS;
            case WAITING:
                return WARNING;
            case FINISHED:
                return COFFEE_BROWN;
            case DISCONNECTED:
            case ERROR:
                return ERROR;
            case NEUTRAL:
            default:
                return COFFEE_BROWN;
        }
    }

    public static class StatusLabel extends JLabel {

        private Status status = Status.NEUTRAL;

        public StatusLabel(String text) {
            this(text, Status.NEUTRAL);
        }

        public StatusLabel(String text, Status status) {
            super(text);
            setFont(bodyFont());
            setForeground(DARK_CHOCOLATE);
            setIconTextGap(SPACE_SM);
            setStatus(status, text);
        }

        public Status getStatus() {
            return status;
        }

        public void setStatus(Status status, String text) {
            this.status = status;
            setText(text);
            setIcon(new DotIcon(colorFor(status), 9));
            setForeground(status == Status.NEUTRAL ? DARK_CHOCOLATE : DARK_CHOCOLATE);
        }

        public void setStatusOnDark(Status status, String text) {
            this.status = status;
            setText(text);
            setIcon(new DotIcon(colorFor(status), 9));
            setForeground(TEXT_ON_DARK);
        }
    }

    public static class Pill extends JLabel {

        private Color accent = COFFEE_BROWN;

        public Pill(String text, Status status) {
            super(text.toUpperCase(Locale.ROOT), SwingConstants.CENTER);
            setFont(smallLabelFont());
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(4, SPACE_MD, 4, SPACE_MD));
            setState(status, text);
        }

        public void setState(Status status, String text) {
            this.accent = colorFor(status);
            setText(text.toUpperCase(Locale.ROOT));
            setForeground(accent);
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            return new Dimension(size.width + SPACE_SM, Math.max(size.height, 24));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(mix(accent, CARD, 0.82f));
            g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), getHeight(), getHeight()));
            g2.dispose();
            super.paintComponent(g);
        }
    }

    public static class CardPanel extends JPanel {

        private final JPanel body;
        private final JPanel header;

        public CardPanel() {
            this(null, null);
        }

        public CardPanel(String title) {
            this(title, null);
        }

        public CardPanel(String title, String subtitle) {
            super(new java.awt.BorderLayout(0, SPACE_MD));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(SPACE_LG, SPACE_LG, SPACE_LG, SPACE_LG));

            header = new JPanel(new java.awt.BorderLayout(0, SPACE_XS));
            header.setOpaque(false);
            if (title != null) {
                JLabel titleLabel = new JLabel(title);
                titleLabel.setFont(bodyBoldFont());
                titleLabel.setForeground(DARK_CHOCOLATE);
                header.add(titleLabel, java.awt.BorderLayout.NORTH);
            }
            if (subtitle != null) {
                header.add(muted(subtitle), java.awt.BorderLayout.CENTER);
            }
            if (title != null || subtitle != null) {
                add(header, java.awt.BorderLayout.NORTH);
            }

            body = new JPanel(new java.awt.BorderLayout());
            body.setOpaque(false);
            add(body, java.awt.BorderLayout.CENTER);
        }

        public JPanel body() {
            return body;
        }

        public JPanel header() {
            return header;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D shape = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f,
                    RADIUS_CARD, RADIUS_CARD);
            g2.setColor(CARD);
            g2.fill(shape);
            g2.setColor(BORDER);
            g2.setStroke(new BasicStroke(1f));
            g2.draw(shape);
            g2.dispose();
        }
    }

    public static class MetricCard extends CardPanel {

        private final JLabel value;
        private final JLabel caption;

        public MetricCard(String caption) {
            super();
            this.caption = fieldLabel(caption);
            this.value = new JLabel("-");
            value.setFont(headingFont(24));
            value.setForeground(DARK_CHOCOLATE);

            JPanel stack = new JPanel(new java.awt.BorderLayout(0, SPACE_XS));
            stack.setOpaque(false);
            stack.add(this.caption, java.awt.BorderLayout.NORTH);
            stack.add(value, java.awt.BorderLayout.CENTER);
            body().add(stack, java.awt.BorderLayout.CENTER);
        }

        public void setValue(String text) {
            value.setText(text);
        }

        public void setValue(String text, Color color) {
            value.setText(text);
            value.setForeground(color);
        }

        public void setCaption(String text) {
            caption.setText(text.toUpperCase(Locale.ROOT));
        }
    }

    public static void styleTable(JTable table) {
        table.setFont(bodyFont());
        table.setForeground(DARK_CHOCOLATE);
        table.setBackground(CARD);
        table.setSelectionBackground(mix(BURGUNDY, CREAM, 0.78f));
        table.setSelectionForeground(DARK_CHOCOLATE);
        table.setGridColor(mix(WARM_BEIGE, CREAM, 0.45f));
        table.setRowHeight(TABLE_ROW_HEIGHT);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(false);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);
        table.setAutoCreateRowSorter(false);
        table.setRowSelectionAllowed(true);
        table.setFocusable(false);
        if (table.getTableHeader() != null) {
            styleTableHeader(table.getTableHeader());
        }
    }

    public static void styleTableHeader(JTableHeader header) {
        header.setFont(smallLabelFont());
        header.setForeground(DARK_CHOCOLATE);
        header.setBackground(WARM_BEIGE);
        header.setReorderingAllowed(false);
        header.setPreferredSize(new Dimension(header.getPreferredSize().width, TABLE_HEADER_HEIGHT));
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, mix(WARM_BEIGE, COFFEE_BROWN, 0.35f)));
        header.setDefaultRenderer(new javax.swing.table.DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                    boolean hasFocus, int row, int column) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, false, false, row, column);
                label.setFont(smallLabelFont());
                label.setForeground(DARK_CHOCOLATE);
                label.setBackground(WARM_BEIGE);
                label.setBorder(BorderFactory.createEmptyBorder(0, SPACE_SM, 0, SPACE_SM));
                label.setText(value == null ? "" : value.toString().toUpperCase(Locale.ROOT));
                return label;
            }
        });
    }

    public static void styleScrollPane(JScrollPane scrollPane) {
        scrollPane.setBorder(BorderFactory.createLineBorder(BORDER, 1));
        scrollPane.setViewportBorder(null);
        scrollPane.getViewport().setBackground(CARD);
        scrollPane.setBackground(CARD);
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
        scrollPane.setOpaque(true);
    }

    public static JPanel darkSurface(java.awt.LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(DARK_CHOCOLATE);
        panel.setOpaque(true);
        return panel;
    }

    public static Border padding(int top, int left, int bottom, int right) {
        return BorderFactory.createEmptyBorder(top, left, bottom, right);
    }

    public static Border padding(int all) {
        return BorderFactory.createEmptyBorder(all, all, all, all);
    }

    public static void install() {
        UIManager.put("Panel.background", CREAM);
        UIManager.put("Label.foreground", DARK_CHOCOLATE);
        UIManager.put("Label.font", bodyFont());
        UIManager.put("OptionPane.background", CREAM);
        UIManager.put("OptionPane.messageForeground", DARK_CHOCOLATE);
        UIManager.put("OptionPane.messageFont", bodyFont());
        UIManager.put("OptionPane.buttonFont", buttonFont());
        UIManager.put("TextField.background", CARD);
        UIManager.put("TextField.foreground", DARK_CHOCOLATE);
        UIManager.put("TextField.caretForeground", DARK_CHOCOLATE);
        UIManager.put("TextField.font", bodyFont());
        UIManager.put("TextArea.font", bodyFont());
        UIManager.put("TextArea.background", CARD);
        UIManager.put("TextArea.foreground", DARK_CHOCOLATE);
        UIManager.put("ComboBox.background", CARD);
        UIManager.put("ComboBox.foreground", DARK_CHOCOLATE);
        UIManager.put("ComboBox.font", bodyFont());
        UIManager.put("Table.font", bodyFont());
        UIManager.put("Table.background", CARD);
        UIManager.put("Table.foreground", DARK_CHOCOLATE);
        UIManager.put("Table.selectionBackground", mix(BURGUNDY, CREAM, 0.78f));
        UIManager.put("Table.selectionForeground", DARK_CHOCOLATE);
        UIManager.put("TableHeader.background", WARM_BEIGE);
        UIManager.put("TableHeader.foreground", DARK_CHOCOLATE);
        UIManager.put("ScrollPane.background", CREAM);
        UIManager.put("Viewport.background", CARD);
        UIManager.put("List.background", CARD);
        UIManager.put("List.foreground", DARK_CHOCOLATE);
        UIManager.put("List.font", bodyFont());
        UIManager.put("ToolTip.background", DARK_CHOCOLATE);
        UIManager.put("ToolTip.foreground", CREAM);
        UIManager.put("ToolTip.font", bodyFont(12));
    }

    public static boolean confirm(Component parent, String title, String message, String confirmLabel,
            Variant variant) {
        final boolean[] accepted = {false};
        Window owner = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

        JPanel content = new JPanel(new java.awt.BorderLayout(0, SPACE_LG));
        content.setBackground(CREAM);
        content.setBorder(padding(SPACE_XL));

        JLabel titleLabel = new JLabel(title);
        titleLabel.setFont(sectionTitleFont());
        titleLabel.setForeground(DARK_CHOCOLATE);

        JLabel messageLabel = new JLabel("<html><body style='width:320px'>" + message + "</body></html>");
        messageLabel.setFont(bodyFont());
        messageLabel.setForeground(DARK_CHOCOLATE);

        JPanel text = new JPanel(new java.awt.BorderLayout(0, SPACE_SM));
        text.setOpaque(false);
        text.add(titleLabel, java.awt.BorderLayout.NORTH);
        text.add(messageLabel, java.awt.BorderLayout.CENTER);

        JPanel buttons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, SPACE_SM, 0));
        buttons.setOpaque(false);
        RoundedButton cancel = RoundedButton.secondary("Cancel");
        RoundedButton confirm = new RoundedButton(confirmLabel, variant);
        cancel.addActionListener(e -> dialog.dispose());
        confirm.addActionListener(e -> {
            accepted[0] = true;
            dialog.dispose();
        });
        buttons.add(cancel);
        buttons.add(confirm);

        content.add(text, java.awt.BorderLayout.CENTER);
        content.add(buttons, java.awt.BorderLayout.SOUTH);
        dialog.setContentPane(content);
        dialog.pack();
        dialog.setLocationRelativeTo(parent);
        dialog.setVisible(true);
        return accepted[0];
    }

    public static boolean confirm(Component parent, String title, String message, String confirmLabel) {
        return confirm(parent, title, message, confirmLabel, Variant.PRIMARY);
    }

    public static Color mix(Color a, Color b, float ratio) {
        float r = Math.max(0f, Math.min(1f, ratio));
        return new Color(
                Math.round(a.getRed() + (b.getRed() - a.getRed()) * r),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * r),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * r));
    }

    public static Color alpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.max(0, Math.min(255, alpha)));
    }

    public static Color qualityColor(String quality) {
        if (quality == null) {
            return MUTED_TEXT;
        }
        switch (quality.toUpperCase(Locale.ROOT)) {
            case "GOOD":
                return SUCCESS;
            case "FAIR":
                return WARNING;
            case "POOR":
                return ERROR;
            default:
                return MUTED_TEXT;
        }
    }

    public static String formatClock(int totalSeconds) {
        int seconds = Math.max(0, totalSeconds);
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }

    public static String ellipsis(String text, int max) {
        if (text == null) {
            return "";
        }
        String flat = text.replace('\n', ' ').trim();
        return flat.length() <= max ? flat : flat.substring(0, Math.max(0, max - 1)) + "\u2026";
    }

    public static void sizeToText(JLabel label) {
        FontMetrics metrics = label.getFontMetrics(label.getFont());
        label.setPreferredSize(new Dimension(metrics.stringWidth(label.getText()) + SPACE_SM,
                label.getPreferredSize().height));
    }

    public static <T extends JButton> T onClick(T button, ActionListener listener) {
        button.addActionListener(listener);
        return button;
    }

    public static Component vgap(int height) {
        return javax.swing.Box.createVerticalStrut(height);
    }

    public static void keepHeight(JComponent component) {
        Dimension size = component.getPreferredSize();
        component.setPreferredSize(new Dimension(size.width, CONTROL_HEIGHT));
        component.setMaximumSize(new Dimension(Integer.MAX_VALUE, CONTROL_HEIGHT));
    }

    public static final Color CHOCOLATE = DARK_CHOCOLATE;

    public static final Color COFFEE = COFFEE_BROWN;

    public static final Color MUTED = MUTED_TEXT;

    public static final Color LINE = BORDER;

    public static final Color TINT = WARM_BEIGE;

    public static final Color SURFACE = CARD;

    public static JLabel label(String text, int style, int size, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(new Font(BODY_FAMILY, style, size));
        label.setForeground(color);
        return label;
    }

    public static JLabel headingLabel(String text, int size) {
        JLabel label = new JLabel(text);
        label.setFont(headingFont(size));
        label.setForeground(DARK_CHOCOLATE);
        return label;
    }

    public static Font heading(int size) {
        return headingFont(size);
    }

    public static Font body(int style, int size) {
        return new Font(BODY_FAMILY, style, size);
    }

    public static JButton primaryButton(String text) {
        return RoundedButton.primary(text);
    }

    public static JButton secondaryButton(String text) {
        return RoundedButton.secondary(text);
    }

    public static CardPanel card() {
        return new CardPanel();
    }

    public static java.awt.Image createLogo(int size) {
        int px = Math.max(8, size);
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(px, px,
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();
        aa(g2);
        int arc = Math.max(4, px / 4);
        g2.setColor(BURGUNDY);
        g2.fillRoundRect(0, 0, px, px, arc, arc);
        g2.setColor(CREAM);
        g2.setFont(new Font(HEADING_FAMILY, Font.BOLD, Math.max(8, (int) (px * 0.62))));
        FontMetrics fm = g2.getFontMetrics();
        String mark = "Q";
        int x = (px - fm.stringWidth(mark)) / 2;
        int y = (px - fm.getHeight()) / 2 + fm.getAscent();
        g2.drawString(mark, x, y);
        g2.dispose();
        return image;
    }

    public static void aa(Graphics2D g2) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    public static Color blend(Color a, Color b, double ratio) {
        return mix(a, b, (float) ratio);
    }

    public static void markError(JTextField field, boolean error) {
        if (field == null) {
            return;
        }
        if (field instanceof RoundedTextField) {
            ((RoundedTextField) field).setErrorState(error);
            return;
        }
        field.setBorder(inputBorder(error));
    }

    public static void styleTextField(JTextField field) {
        if (field == null) {
            return;
        }
        if (field instanceof RoundedTextField) {
            return;
        }
        field.setFont(bodyFont());
        field.setForeground(DARK_CHOCOLATE);
        field.setCaretColor(DARK_CHOCOLATE);
        field.setBackground(CARD);
        field.setBorder(inputBorder(false));
        field.setSelectionColor(mix(BURGUNDY, CREAM, 0.72f));
        field.setSelectedTextColor(DARK_CHOCOLATE);
        field.setPreferredSize(new Dimension(field.getPreferredSize().width, CONTROL_HEIGHT));
    }

    public static void styleProgressBar(javax.swing.JProgressBar bar) {
        if (bar == null) {
            return;
        }
        bar.setStringPainted(true);
        bar.setFont(bodyFont(SMALL_LABEL_SIZE));
        bar.setForeground(COFFEE_BROWN);
        bar.setBackground(mix(CREAM, WARM_BEIGE, 0.45f));
        bar.setBorder(BorderFactory.createLineBorder(BORDER));
        bar.setPreferredSize(new Dimension(bar.getPreferredSize().width, 16));
    }

    private static Border inputBorder(boolean error) {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(error ? ERROR : BORDER, error ? 2 : 1, true),
                BorderFactory.createEmptyBorder(0, SPACE_SM, 0, SPACE_SM));
    }

}
