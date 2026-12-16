package client;

import common.Protocol;
import java.awt.Component;
import java.io.File;
import java.io.IOException;
import javax.swing.JOptionPane;
import javax.swing.SwingWorker;
import javax.swing.Timer;

/**
 * Controls which screen is shown and routes every server message.
 * Flow: showLogin -> showWaitingRoom -> showQuiz -> showResult.
 * All methods must be called on the Event Dispatch Thread.
 */
public class ClientNavigator {
    /** Receives the outcome of a failed join attempt (success navigates to the waiting room). */
    public interface JoinCallback { void onFailure(String message); }

    private static final int JOIN_TIMEOUT_MS = 6000;

    private final ClientSession session = new ClientSession();
    private final String defaultHost;
    private final int defaultPort;
    private ClientConnection connection;
    private FileDownloader downloader;
    private ClientFrame current;
    private MaterialsDialog materials;
    private Timer joinTimeout;
    private boolean connectionLostShown;

    public ClientNavigator(String defaultHost, int defaultPort) {
        this.defaultHost = defaultHost;
        this.defaultPort = defaultPort;
    }

    public ClientSession getSession() { return session; }
    public String getDefaultHost() { return defaultHost; }
    public int getDefaultPort() { return defaultPort; }

    // ------------------------------------------------------------------ navigation
    public void showLogin() { showLogin(null); }

    public void showLogin(String message) {
        closeConnection();
        session.reset();
        swap(new LoginFrame(this, message));
    }

    public void showWaitingRoom() { swap(new WaitingRoomFrame(this)); }
    public void showQuiz() { swap(new QuizFrame(this)); }
    public void showResult() { swap(new ResultFrame(this)); }

    public void showMaterials(Component owner) {
        if (!(owner instanceof ClientFrame)) return;
        if (materials != null && materials.isShowing()) { materials.toFront(); return; }
        materials = new MaterialsDialog((ClientFrame) owner, this);
        materials.setVisible(true);
        if (connection != null) connection.sendMessage(Msg.build(Protocol.FILE_LIST_REQUEST));
    }

    /** Leaves the application: closes the connection and all windows. */
    public void exit() {
        closeConnection();
        if (materials != null) materials.dispose();
        if (current != null) current.dispose();
    }

    private void swap(ClientFrame next) {
        ClientFrame previous = current;
        current = next;
        if (materials != null) { materials.dispose(); materials = null; }
        if (previous != null) {
            next.setBounds(previous.getBounds());
            next.setExtendedState(previous.getExtendedState());
        }
        next.setVisible(true);
        if (previous != null) previous.dispose();
    }

    // ------------------------------------------------------------------ sending
    public boolean send(String message) {
        return connection != null && connection.sendMessage(message);
    }

    // ------------------------------------------------------------------ join
    /** Connects (off the EDT) and sends JOIN. The answer arrives as JOIN_ACCEPTED / JOIN_REJECTED. */
    public void join(String host, int port, String name, String code, JoinCallback callback) {
        closeConnection();
        session.reset();
        connectionLostShown = false;
        final ClientConnection c = new ClientConnection();
        new SwingWorker<Boolean, Void>() {
            private String error = "";
            @Override protected Boolean doInBackground() {
                try { c.connect(host, port); return true; }
                catch (IOException e) { error = "Cannot reach the server at " + host + ":" + port + "."; return false; }
            }
            @Override protected void done() {
                boolean ok;
                try { ok = get(); } catch (Exception e) { ok = false; error = "Connection failed."; }
                if (!ok) { callback.onFailure(error); return; }
                connection = c;
                session.connected = true;
                c.addListener(ClientNavigator.this::handleMessage, true);
                c.setDisconnectListener(ClientNavigator.this::connectionLost);
                downloader = new FileDownloader(c, new File("downloads"), ClientNavigator.this::downloadProgress);
                c.sendMessage(Msg.build(Protocol.JOIN, name, code));
                joinTimeout = new Timer(JOIN_TIMEOUT_MS, e -> {
                    if (session.status == ClientSession.QuizStatus.NOT_JOINED) {
                        closeConnection();
                        callback.onFailure("The server did not respond. Please try again.");
                    }
                });
                joinTimeout.setRepeats(false);
                joinTimeout.start();
            }
        }.execute();
    }

    // ------------------------------------------------------------------ message routing (EDT)
    private void handleMessage(String[] parts) {
        session.apply(parts);
        switch (Msg.type(parts)) {
            case Protocol.JOIN_ACCEPTED:
                stopJoinTimeout();
                showWaitingRoom();
                send(Msg.build(Protocol.FILE_LIST_REQUEST));
                break;
            case Protocol.JOIN_REJECTED: {
                stopJoinTimeout();
                String msg = rejectionMessage(Msg.get(parts, 1), Msg.get(parts, 2));
                closeConnection();
                if (current instanceof LoginFrame) ((LoginFrame) current).showJoinError(msg);
                return;
            }
            case Protocol.SESSION_CLOSED:
                showLogin("Your session was closed: " + Msg.get(parts, 1));
                return;
            case Protocol.START_QUIZ:
                showQuiz();
                break;
            case Protocol.QUIZ_FINISHED:
            case Protocol.FINAL_RESULT:
                if (!(current instanceof ResultFrame)) showResult();
                break;
            default:
                break;
        }
        if (current != null) { current.onMessage(parts); current.refresh(); }
        if (materials != null && materials.isShowing()) materials.refresh();
    }

    private String rejectionMessage(String code, String text) {
        switch (code) {
            case Protocol.INVALID_CODE: return "The access code is not valid.";
            case Protocol.DUPLICATE_SESSION:
                return "Duplicate session detected. This account is already signed in from another device. Access denied.";
            case Protocol.QUIZ_STARTED: return "The quiz has already started.";
            case Protocol.QUIZ_FINISHED_REASON: return "This quiz has already finished.";
            case Protocol.NAME_INVALID: return "That name is not allowed.";
            default: return text.isEmpty() ? "Join was rejected (" + code + ")." : text;
        }
    }

    private void connectionLost() {
        session.connected = false;
        if (connectionLostShown) return;
        connectionLostShown = true;
        if (current instanceof ResultFrame || current instanceof LoginFrame) { current.refresh(); return; }
        if (current != null) current.refresh();
        JOptionPane.showMessageDialog(current, "The connection to the server was lost.", "Connection lost", JOptionPane.WARNING_MESSAGE);
        showLogin("The connection to the server was lost.");
    }

    // ------------------------------------------------------------------ files
    public void downloadFile(String fileId) {
        if (downloader == null) return;
        session.downloadError.remove(fileId);
        session.progress.put(fileId, 0);
        downloader.startDownload(fileId);
        refreshMaterials();
    }

    public File getDownloadsFolder() { return downloader != null ? downloader.getDownloadsFolder() : new File("downloads"); }

    private void downloadProgress(String fileId, int percent, FileDownloader.State state, String message) {
        switch (state) {
            case DONE:
                session.downloaded.add(fileId);
                session.progress.put(fileId, 100);
                break;
            case FAILED:
                session.progress.remove(fileId);
                session.downloadError.put(fileId, message);
                break;
            default:
                session.progress.put(fileId, percent);
        }
        if (current != null) current.refresh();
        refreshMaterials();
    }

    private void refreshMaterials() {
        if (materials != null && materials.isShowing()) materials.refresh();
    }

    // ------------------------------------------------------------------ cleanup
    private void stopJoinTimeout() {
        if (joinTimeout != null) { joinTimeout.stop(); joinTimeout = null; }
    }

    private void closeConnection() {
        stopJoinTimeout();
        if (downloader != null) { downloader.cancelAll(); downloader = null; }
        if (connection != null) { connection.disconnect(); connection = null; }
    }
}
