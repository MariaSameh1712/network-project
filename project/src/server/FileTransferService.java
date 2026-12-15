package server;

import common.MessageParser;
import common.Protocol;
import files.FileManager;
import files.SharedFile;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Asynchronous file streaming service running on a dedicated {@link ExecutorService}
 * so large file transfers never block quiz traffic or heartbeats.
 */
public class FileTransferService {

    private static final long CHUNK_DELAY_MS = 10L;
    private static final long IDLE_THREAD_KEEPALIVE_SECONDS = 2L;
    private static final long SHUTDOWN_TIMEOUT_SECONDS = 3L;
    private static final String HASH_ALGORITHM = "SHA-256";

    private final FileManager fileManager;
    private final ConnectionManager connectionManager;
    private volatile ExecutorService fileExecutor;

    /**
     * Creates a file transfer service backed by the given managers.
     *
     * @param fileManager       file repository manager
     * @param connectionManager active client connection manager
     */
    public FileTransferService(FileManager fileManager, ConnectionManager connectionManager) {
        this.fileManager = fileManager;
        this.connectionManager = connectionManager;
        initExecutor();
    }

    /**
     * Ensures the dedicated file transfer executor is initialized and active.
     */
    public void start() {
        initExecutor();
    }

    private synchronized void initExecutor() {
        if (fileExecutor == null || fileExecutor.isShutdown()) {
            fileExecutor = new ThreadPoolExecutor(
                    0,
                    Integer.MAX_VALUE,
                    IDLE_THREAD_KEEPALIVE_SECONDS,
                    TimeUnit.SECONDS,
                    new SynchronousQueue<>(),
                    namedThreadFactory("QuizServer-File-"));
        }
    }

    /**
     * Broadcasts a notification to all joined clients that a new shared file is available.
     *
     * @param file the newly available shared file metadata
     */
    public void announceFile(SharedFile file) {
        if (file == null) {
            return;
        }
        String fileId = file.getFileId();
        String fileName = file.getFileName();
        if (!MessageParser.isValidField(fileId) || !MessageParser.isValidField(fileName)) {
            return;
        }
        String message = MessageParser.build(
                Protocol.FILE_AVAILABLE,
                fileId,
                fileName,
                Long.toString(file.getSizeBytes()));
        connectionManager.broadcast(message);
    }

    /**
     * Broadcasts a notification to all joined clients that a shared file was removed.
     *
     * @param fileId the removed file's identifier
     */
    public void announceRemoval(String fileId) {
        if (!MessageParser.isValidField(fileId) || fileId.isEmpty()) {
            return;
        }
        String message = MessageParser.build(Protocol.FILE_REMOVED, fileId);
        connectionManager.broadcast(message);
    }

    /**
     * Sends the current list of shared files to a single client.
     *
     * @param client the requesting client handler
     */
    public void sendFileList(ClientHandler client) {
        if (client == null || client.isClosed()) {
            return;
        }
        List<SharedFile> files = fileManager.getFiles();
        List<String> validEntries = new ArrayList<>();
        if (files != null) {
            for (SharedFile sf : files) {
                if (sf == null) {
                    continue;
                }
                String id = sf.getFileId();
                String name = sf.getFileName();
                if (!MessageParser.isValidField(id) || !MessageParser.isValidField(name)) {
                    continue;
                }
                if (id.contains(Protocol.FILE_ENTRY_DELIMITER)
                        || name.contains(Protocol.FILE_ENTRY_DELIMITER)) {
                    continue;
                }
                validEntries.add(id
                        + Protocol.FILE_ENTRY_DELIMITER + name
                        + Protocol.FILE_ENTRY_DELIMITER + sf.getSizeBytes());
            }
        }

        String[] fields = new String[1 + validEntries.size()];
        fields[0] = Integer.toString(validEntries.size());
        for (int i = 0; i < validEntries.size(); i++) {
            fields[i + 1] = validEntries.get(i);
        }
        client.sendMessage(MessageParser.build(Protocol.FILE_LIST, fields));
    }

    /**
     * Schedules an asynchronous file download to the requesting client on the
     * dedicated file-transfer executor.
     *
     * @param client the requesting client handler
     * @param fileId the requested file identifier
     */
    public void sendFile(ClientHandler client, String fileId) {
        if (client == null || client.isClosed()) {
            return;
        }
        String safeFileId = MessageParser.isValidField(fileId) ? fileId : "unknown";
        ExecutorService executor = this.fileExecutor;
        if (executor == null || executor.isShutdown()) {
            client.sendMessage(MessageParser.build(
                    Protocol.FILE_ERROR,
                    safeFileId,
                    "File transfer service unavailable"));
            return;
        }

        executor.execute(() -> streamFileToClient(client, fileId, safeFileId));
    }

    private void streamFileToClient(ClientHandler client, String fileId, String safeFileId) {
        if (client.isClosed() || Thread.currentThread().isInterrupted()) {
            return;
        }
        if (fileId == null || fileId.isEmpty() || !MessageParser.isValidField(fileId)) {
            client.sendMessage(MessageParser.build(
                    Protocol.FILE_ERROR,
                    safeFileId,
                    "Invalid file ID"));
            return;
        }

        File file = fileManager.getFile(fileId);
        if (file == null || !file.exists() || !file.isFile()) {
            client.sendMessage(MessageParser.build(
                    Protocol.FILE_ERROR,
                    safeFileId,
                    "File not found"));
            return;
        }

        String fileName = file.getName();
        if (!MessageParser.isValidField(fileName)) {
            client.sendMessage(MessageParser.build(
                    Protocol.FILE_ERROR,
                    safeFileId,
                    "File name contains illegal delimiter"));
            return;
        }

        long sizeBytes = file.length();
        long chunkCount = (sizeBytes == 0L)
                ? 0L
                : (sizeBytes + Protocol.CHUNK_SIZE - 1L) / Protocol.CHUNK_SIZE;

        client.sendMessage(MessageParser.build(
                Protocol.FILE_START,
                fileId,
                fileName,
                Long.toString(sizeBytes),
                Long.toString(chunkCount)));

        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance(HASH_ALGORITHM);
        } catch (NoSuchAlgorithmException e) {
            client.sendMessage(MessageParser.build(
                    Protocol.FILE_ERROR,
                    safeFileId,
                    "SHA-256 algorithm unavailable"));
            return;
        }

        byte[] buffer = new byte[Protocol.CHUNK_SIZE];
        Base64.Encoder base64Encoder = Base64.getEncoder();
        long chunkIndex = 0L;

        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            while (!client.isClosed() && !Thread.currentThread().isInterrupted()) {
                int bytesRead = readFullChunk(in, buffer);
                if (bytesRead <= 0) {
                    break;
                }
                digest.update(buffer, 0, bytesRead);
                byte[] slice = (bytesRead == buffer.length)
                        ? buffer
                        : Arrays.copyOf(buffer, bytesRead);
                String base64Data = base64Encoder.encodeToString(slice);
                client.sendMessage(MessageParser.build(
                        Protocol.FILE_CHUNK,
                        fileId,
                        Long.toString(chunkIndex),
                        base64Data));
                chunkIndex++;

                if (CHUNK_DELAY_MS > 0L) {
                    Thread.sleep(CHUNK_DELAY_MS);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        } catch (IOException e) {
            if (!client.isClosed()) {
                client.sendMessage(MessageParser.build(
                        Protocol.FILE_ERROR,
                        safeFileId,
                        "Failed while reading file"));
            }
            return;
        }

        if (client.isClosed() || Thread.currentThread().isInterrupted()) {
            return;
        }

        String checksumHex = toHexString(digest.digest());
        client.sendMessage(MessageParser.build(Protocol.FILE_END, fileId, checksumHex));

        String playerId = client.getPlayerId();
        if (playerId != null) {
            fileManager.recordDownload(fileId, playerId);
        }
    }

    /**
     * Reads up to {@code buffer.length} bytes from the stream, continuing across
     * partial reads until the buffer is full or EOF is reached.
     */
    private static int readFullChunk(InputStream in, byte[] buffer) throws IOException {
        int totalRead = 0;
        while (totalRead < buffer.length) {
            int read = in.read(buffer, totalRead, buffer.length - totalRead);
            if (read == -1) {
                break;
            }
            totalRead += read;
        }
        return totalRead;
    }

    private static String toHexString(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    /**
     * Shuts down the dedicated file-transfer executor cleanly.
     */
    public synchronized void shutdown() {
        ExecutorService executor = this.fileExecutor;
        if (executor == null) {
            return;
        }
        executor.shutdownNow();
        try {
            executor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Returns whether the file transfer executor has terminated.
     *
     * @return {@code true} if terminated or not started
     */
    public boolean isTerminated() {
        ExecutorService executor = this.fileExecutor;
        return executor == null || executor.isTerminated();
    }

    private static ThreadFactory namedThreadFactory(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + counter.getAndIncrement());
            thread.setDaemon(false);
            return thread;
        };
    }
}
