package client;

import common.AppTheme;
import java.awt.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;

/** Screen: Login / Join Quiz. Sends JOIN and shows the reason when the server rejects it. */
public class LoginFrame extends ClientFrame {
    private final JTextField nameField = new JTextField();
    private final JPasswordField codeField = new JPasswordField();
    private final JTextField serverField = new JTextField();
    private final JLabel message = AppTheme.label(" ", Font.BOLD, 13, AppTheme.ERROR);
    private final JLabel status = AppTheme.label("Not connected", Font.BOLD, 12, AppTheme.MUTED);
    private final JButton joinButton = AppTheme.primaryButton("Join quiz");
    private boolean busy;

    public LoginFrame(ClientNavigator nav, String initialMessage) {
        super("Join Quiz", nav);
        buildUi();
        if (initialMessage != null) showError(initialMessage);
    }

    private void buildUi() {
        JPanel root = new JPanel(new GridBagLayout());
        root.setBackground(AppTheme.CREAM);

        JPanel col = new JPanel();
        col.setOpaque(false);
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setPreferredSize(new Dimension(420, 560));

        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        brand.setOpaque(false);
        brand.add(new JLabel(new ImageIcon(AppTheme.createLogo(40))));
        brand.add(AppTheme.headingLabel("QUIZARENA", 22));
        brand.setAlignmentX(LEFT_ALIGNMENT);
        JLabel title = AppTheme.headingLabel("JOIN A QUIZ", 32);
        title.setAlignmentX(LEFT_ALIGNMENT);
        JLabel sub = AppTheme.label("Enter your name and the access code from the Admin.", Font.PLAIN, 14, AppTheme.MUTED);
        sub.setAlignmentX(LEFT_ALIGNMENT);

        AppTheme.styleTextField(nameField);
        AppTheme.styleTextField(codeField);
        AppTheme.styleTextField(serverField);
        serverField.setText(nav.getDefaultHost() + ":" + nav.getDefaultPort());
        nameField.setToolTipText("2 to 24 characters, without the | character");

        JCheckBox show = new JCheckBox("Show code");
        show.setOpaque(false);
        show.setFont(AppTheme.body(Font.PLAIN, 12));
        show.setForeground(AppTheme.MUTED);
        show.setFocusPainted(false);
        char echo = codeField.getEchoChar();
        show.addActionListener(e -> codeField.setEchoChar(show.isSelected() ? (char) 0 : echo));
        show.setAlignmentX(LEFT_ALIGNMENT);

        message.setAlignmentX(LEFT_ALIGNMENT);
        message.setBorder(new EmptyBorder(0, 0, 0, 0));
        joinButton.setAlignmentX(LEFT_ALIGNMENT);
        joinButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        joinButton.setPreferredSize(new Dimension(420, 44));
        status.setAlignmentX(LEFT_ALIGNMENT);

        col.add(Box.createVerticalGlue());
        col.add(brand);
        col.add(Box.createVerticalStrut(26));
        col.add(title);
        col.add(Box.createVerticalStrut(6));
        col.add(sub);
        col.add(Box.createVerticalStrut(22));
        col.add(field("Your name", nameField));
        col.add(Box.createVerticalStrut(14));
        col.add(field("Access code", codeField));
        col.add(Box.createVerticalStrut(2));
        col.add(show);
        col.add(Box.createVerticalStrut(10));
        col.add(field("Server address (host:port)", serverField));
        col.add(Box.createVerticalStrut(12));
        col.add(message);
        col.add(Box.createVerticalStrut(10));
        col.add(joinButton);
        col.add(Box.createVerticalStrut(14));
        col.add(status);
        col.add(Box.createVerticalGlue());
        root.add(col);
        setContentPane(root);

        joinButton.addActionListener(e -> onJoin());
        getRootPane().setDefaultButton(joinButton);
    }

    private JComponent field(String caption, JComponent input) {
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setOpaque(false);
        p.add(AppTheme.label(caption, Font.BOLD, 13, AppTheme.CHOCOLATE), BorderLayout.NORTH);
        p.add(input, BorderLayout.CENTER);
        p.setAlignmentX(LEFT_ALIGNMENT);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 74));
        return p;
    }

    private void showError(String text) {
        message.setForeground(AppTheme.ERROR);
        message.setText("<html><body style='width:420px'>" + text.replace("&", "&amp;").replace("<", "&lt;") + "</body></html>");
        status.setText("Not connected");
        status.setForeground(AppTheme.MUTED);
    }

    private void setBusy(boolean on) {
        busy = on;
        joinButton.setEnabled(!on);
        joinButton.setText(on ? "Connecting..." : "Join quiz");
        nameField.setEnabled(!on);
        codeField.setEnabled(!on);
        serverField.setEnabled(!on);
        if (on) { status.setText("Connecting..."); status.setForeground(AppTheme.WARNING); }
    }

    /** Called by the navigator when the server rejected the join. */
    void showJoinError(String text) {
        setBusy(false);
        showError(text);
    }

    private void onJoin() {
        if (busy) return;
        AppTheme.markError(nameField, false);
        AppTheme.markError(codeField, false);
        message.setText(" ");
        String name = nameField.getText().trim();
        String code = new String(codeField.getPassword()).trim();
        if (name.isEmpty() || code.isEmpty()) {
            AppTheme.markError(nameField, name.isEmpty());
            AppTheme.markError(codeField, code.isEmpty());
            showError(name.isEmpty() && code.isEmpty() ? "Please enter your name and the access code."
                    : name.isEmpty() ? "Please enter your name." : "Please enter the access code.");
            return;
        }
        if (name.length() < 2 || name.length() > 24 || name.contains("|")) {
            AppTheme.markError(nameField, true);
            showError("The name must have 2 to 24 characters and must not contain the | character.");
            return;
        }
        if (code.contains("|")) { AppTheme.markError(codeField, true); showError("The access code is not valid."); return; }

        String host = nav.getDefaultHost();
        int port = nav.getDefaultPort();
        String server = serverField.getText().trim();
        if (!server.isEmpty()) {
            int colon = server.lastIndexOf(':');
            try {
                host = colon > 0 ? server.substring(0, colon) : server;
                if (colon > 0) port = Integer.parseInt(server.substring(colon + 1).trim());
            } catch (NumberFormatException ex) {
                showError("The server address must look like host:port, for example localhost:5000.");
                return;
            }
        }
        setBusy(true);
        nav.join(host, port, name, code, failure -> { setBusy(false); showError(failure); });
    }

    @Override public void refresh() { /* nothing to update from the session on this screen */ }
}
