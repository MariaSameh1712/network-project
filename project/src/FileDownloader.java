package client;

import common.Protocol;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.swing.SwingUtilities;

/**
 * Receives shared files from the server (FILE_START / FILE_CHUNK / FILE_END) and saves them
 * into the downloads folder. Chunks arrive on the receiver thread, so disk work never touches
 * the Event Dispatch Thread; progress callbacks are delivered on the EDT.
 */
public class FileDownloader implements ClientConnection.MessageListener {
    public enum State { REQUESTED, DOWNLOADING, DONE, FAILED }

    public interface ProgressListener {
        void onProgress(String fileId, int percent, State state, String message);
    }

    private static final class Transfer {
        String name = "";
        long expectedSize;
        int chunkCount;
        int nextIndex;
        long received;
        int lastPercent = -1;
        File partFile;
        FileOutputStream out;
    }

    private final ClientConnection connection;
    private final File folder;
    private final ProgressListener listener;
    private final Map<String, Transfer> active = new ConcurrentHashMap<>();

    public FileDownloader(ClientConnection connection, File downloadsFolder, ProgressListener listener) {
        this.connection = connection;
        this.folder = downloadsFolder;
        this.listener = listener;
        connection.addListener(this, false);      // raw listener: runs on the receiver thread
    }

    public File getDownloadsFolder() { return folder; }

    /** Asks the server for a file. Returns false if a download of this file is already running. */
    public boolean startDownload(String fileId) {
        if (active.containsKey(fileId)) return false;
        active.put(fileId, new Transfer());
        notifyProgress(fileId, 0, State.REQUESTED, "");
        if (!connection.sendMessage(Msg.build(Protocol.FILE_REQUEST, fileId))) {
            fail(fileId, "Not connected to the server.");
            return false;
        }
        return true;
    }

    @Override public void onMessage(String[] p) {
        String type = Msg.type(p);
        if (!type.startsWith("FILE_")) return;
        String id = Msg.get(p, 1);
        Transfer t = active.get(id);
        if (t == null) return;                      // not a transfer we asked for
        try {
            switch (type) {
                case Protocol.FILE_START: onStart(id, t, p); break;
                case Protocol.FILE_CHUNK: onChunk(id, t, p); break;
                case Protocol.FILE_END: onEnd(id, t, p); break;
                case Protocol.FILE_ERROR: fail(id, "Server error: " + Msg.get(p, 2)); break;
                default: break;
            }
        } catch (IOException | RuntimeException ex) {
            fail(id, "Could not save the file: " + ex.getMessage());
        }
    }

    private void onStart(String id, Transfer t, String[] p) throws IOException {
        t.name = safeName(Msg.get(p, 2));
        t.expectedSize = Msg.getLong(p, 3, 0);
        t.chunkCount = Msg.getInt(p, 4, 0);
        if (!folder.exists() && !folder.mkdirs()) throw new IOException("downloads folder cannot be created");
        t.partFile = new File(folder, t.name + "." + id + ".part");
        t.out = new FileOutputStream(t.partFile);
        notifyProgress(id, 0, State.DOWNLOADING, "");
    }

    private void onChunk(String id, Transfer t, String[] p) throws IOException {
        if (t.out == null) throw new IOException("FILE_CHUNK before FILE_START");
        int index = Msg.getInt(p, 2, -1);
        if (index != t.nextIndex) throw new IOException("chunk out of order");
        byte[] data = Base64.getDecoder().decode(Msg.get(p, 3));
        t.out.write(data);
        t.received += data.length;
        t.nextIndex++;
        int percent = t.expectedSize > 0 ? (int) Math.min(99, t.received * 100 / t.expectedSize) : 0;
        if (percent != t.lastPercent) {
            t.lastPercent = percent;
            notifyProgress(id, percent, State.DOWNLOADING, "");
        }
    }

    private void onEnd(String id, Transfer t, String[] p) throws IOException {
        if (t.out == null) throw new IOException("FILE_END before FILE_START");
        t.out.close();
        t.out = null;
        if (t.expectedSize > 0 && t.received != t.expectedSize) {
            throw new IOException("size mismatch (" + t.received + " of " + t.expectedSize + " bytes)");
        }
        String checksum = Msg.get(p, 2).trim();
        if (checksum.length() == 64) {                // optional SHA-256 check
            String actual = sha256(t.partFile);
            if (!actual.equalsIgnoreCase(checksum)) throw new IOException("checksum mismatch");
        }
        File target = uniqueFile(t.name);
        Files.move(t.partFile.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        active.remove(id);
        notifyProgress(id, 100, State.DONE, target.getAbsolutePath());
    }

    private void fail(String id, String reason) {
        Transfer t = active.remove(id);
        if (t != null) {
            try { if (t.out != null) t.out.close(); } catch (IOException ignored) { }
            if (t.partFile != null) t.partFile.delete();
        }
        notifyProgress(id, 0, State.FAILED, reason);
    }

    /** Stops running downloads and removes partial files (call when the connection is closed). */
    public void cancelAll() {
        for (String id : active.keySet()) {
            Transfer t = active.remove(id);
            if (t == null) continue;
            try { if (t.out != null) t.out.close(); } catch (IOException ignored) { }
            if (t.partFile != null) t.partFile.delete();
        }
    }

    private void notifyProgress(String id, int percent, State state, String message) {
        SwingUtilities.invokeLater(() -> listener.onProgress(id, percent, state, message));
    }

    /** Removes any path parts and unsafe characters from a server-supplied name. */
    static String safeName(String name) {
        String n = name.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[\\x00-\\x1f<>:\"|?*]", "_").trim();
        return n.isEmpty() ? "download.bin" : n;
    }

    private File uniqueFile(String name) {
        File f = new File(folder, name);
        if (!f.exists()) return f;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; ; i++) {
            f = new File(folder, base + " (" + i + ")" + ext);
            if (!f.exists()) return f;
        }
    }

    private static String sha256(File file) throws IOException {
        try (InputStream in = Files.newInputStream(file.toPath())) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }
}
