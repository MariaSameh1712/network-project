package client;

import common.AppTheme;
import common.Protocol;
import javax.swing.SwingUtilities;

/**
 * Entry point of the participant application.
 * Usage: java client.QuizClient [host] [port]   (defaults: localhost, Protocol.PORT)
 */
public class QuizClient {
    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = Protocol.PORT;
        if (args.length > 1) {
            try { port = Integer.parseInt(args[1]); } catch (NumberFormatException ignored) { }
        }
        final String h = host;
        final int p = port;
        SwingUtilities.invokeLater(() -> {
            AppTheme.install();
            new ClientNavigator(h, p).showLogin();
        });
    }
}
