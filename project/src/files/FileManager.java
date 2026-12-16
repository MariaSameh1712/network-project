package files;

import common.Protocol;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe manager for the server's shared course materials stored under {@code shared_files/}
 * (or a configurable directory for testing).
 */
public class FileManager {

    /** Maximum allowed file size in bytes (10 MB inclusive). */
    public static final long MAX_FILE_SIZE_BYTES = 10L * 1024L * 1024L;

    /** Allowed case-insensitive file extensions. */
    public static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "pdf", "doc", "docx", "ppt", "pptx", "txt", "zip");

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    /**
     * Listener notified when files are added to or removed from the library,
     * allowing {@code server.FileTransferService} to broadcast {@code FILE_AVAILABLE}
     * and {@code FILE_REMOVED}.
     */
    public interface FileListener {
        void onFileAdded(SharedFile file);

        void onFileRemoved(String fileId);
    }

    private final Path storageDir;
    private final Object lock = new Object();
    private final Map<String, SharedFile> filesById = new LinkedHashMap<>();
    private final Map<String, Path> storedPathsById = new HashMap<>();
    private final CopyOnWriteArrayList<FileListener> listeners = new CopyOnWriteArrayList<>();
    private final AtomicInteger fileSequence = new AtomicInteger(0);

    /**
     * Creates a {@code FileManager} storing files in {@code shared_files/}.
     */
    public FileManager() {
        this(new File("shared_files"));
    }

    /**
     * Creates a {@code FileManager} using the specified storage directory.
     *
     * @param storageDirectory target directory for copied shared files
     * @throws IllegalArgumentException if {@code storageDirectory} is null or cannot be initialized
     */
    public FileManager(File storageDirectory) {
        if (storageDirectory == null) {
            throw new IllegalArgumentException("Storage directory must not be null");
        }
        this.storageDir = storageDirectory.toPath().toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.storageDir);
        } catch (IOException e) {
            throw new IllegalArgumentException(
                    "Unable to initialize storage directory: " + this.storageDir, e);
        }
    }

    public Path getStorageDirectory() {
        return storageDir;
    }

    public void addListener(FileListener listener) {
        if (listener != null) {
            listeners.addIfAbsent(listener);
        }
    }

    public void removeListener(FileListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    /**
     * Validates and copies a file into the shared directory, registering its metadata
     * and notifying registered {@link FileListener} instances.
     *
     * @param source the source file to share
     * @return metadata for the newly shared file
     * @throws IllegalArgumentException if validation fails or copying fails
     */
    public SharedFile addFile(File source) throws IllegalArgumentException {
        if (source == null) {
            throw new IllegalArgumentException("File must not be null");
        }

        String fileName = validateFileName(source.getName());
        validateExtension(fileName);

        if (!source.exists() || !source.isFile()) {
            throw new IllegalArgumentException("Source file does not exist: " + fileName);
        }

        long sizeBytes = source.length();
        if (sizeBytes > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException(
                    "The file is larger than 10 MB (" + sizeBytes + " bytes)");
        }

        Path targetPath = resolveSafeTarget(fileName);
        SharedFile sharedFile;

        synchronized (lock) {
            for (SharedFile existing : filesById.values()) {
                if (existing.getFileName().equalsIgnoreCase(fileName)) {
                    throw new IllegalArgumentException(
                            "A file with that name is already shared: " + fileName);
                }
            }
            if (Files.exists(targetPath)) {
                throw new IllegalArgumentException(
                        "Target file already exists in shared folder: " + fileName);
            }

            try {
                Files.createDirectories(storageDir);
                Files.copy(source.toPath(), targetPath);
            } catch (IOException e) {
                throw new IllegalArgumentException("Failed to copy file into shared folder", e);
            }

            String fileId = "F" + fileSequence.incrementAndGet();
            String uploadedAt = LocalTime.now().format(TIME_FORMATTER);
            sharedFile = new SharedFile(fileId, fileName, sizeBytes, uploadedAt);
            filesById.put(fileId, sharedFile);
            storedPathsById.put(fileId, targetPath);
        }

        notifyFileAdded(sharedFile);
        return sharedFile;
    }

    /**
     * Removes a shared file by ID, deletes its stored copy, and notifies listeners.
     *
     * @param fileId the file ID to remove
     * @return {@code true} if removed, {@code false} if {@code fileId} is null or unknown
     */
    public boolean removeFile(String fileId) {
        if (fileId == null) {
            return false;
        }
        Path storedPath;
        synchronized (lock) {
            SharedFile removed = filesById.remove(fileId);
            if (removed == null) {
                return false;
            }
            storedPath = storedPathsById.remove(fileId);
        }

        if (storedPath != null) {
            try {
                Files.deleteIfExists(storedPath);
            } catch (IOException ignored) {
                // Metadata is already removed so clients can no longer request it.
            }
        }
        notifyFileRemoved(fileId);
        return true;
    }

    /**
     * Returns an unmodifiable snapshot list of currently shared files.
     */
    public List<SharedFile> getFiles() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(filesById.values()));
        }
    }

    /**
     * Returns the stored {@link File} for the given {@code fileId}, or {@code null} if unknown.
     */
    public File getFile(String fileId) {
        if (fileId == null) {
            return null;
        }
        synchronized (lock) {
            Path path = storedPathsById.get(fileId);
            return path != null ? path.toFile() : null;
        }
    }

    /**
     * Records a completed file download for the specified file and participant.
     */
    public void recordDownload(String fileId, String playerId) {
        if (fileId == null || playerId == null || playerId.trim().isEmpty()) {
            return;
        }
        SharedFile sf;
        synchronized (lock) {
            sf = filesById.get(fileId);
        }
        if (sf != null) {
            sf.incrementDownloadCount();
        }
    }

    private String validateFileName(String rawName) {
        if (rawName == null || rawName.trim().isEmpty()) {
            throw new IllegalArgumentException("File name must not be empty");
        }
        if (rawName.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("File name contains invalid null character");
        }
        if (rawName.contains(Protocol.DELIMITER)) {
            throw new IllegalArgumentException(
                    "File name must not contain '" + Protocol.DELIMITER + "'");
        }
        if (rawName.contains(Protocol.FILE_ENTRY_DELIMITER)) {
            throw new IllegalArgumentException(
                    "File name must not contain '" + Protocol.FILE_ENTRY_DELIMITER + "'");
        }
        if (rawName.contains("..") || rawName.contains("/") || rawName.contains("\\")) {
            throw new IllegalArgumentException("File name contains illegal path characters");
        }
        return rawName;
    }

    private void validateExtension(String fileName) {
        int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex <= 0 || dotIndex == fileName.length() - 1) {
            throw new IllegalArgumentException(
                    "This file type is not allowed. Use PDF, DOC, PPT, TXT or ZIP.");
        }
        String ext = fileName.substring(dotIndex + 1).toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new IllegalArgumentException(
                    "This file type is not allowed (." + ext + "). Use PDF, DOC, PPT, TXT or ZIP.");
        }
    }

    private Path resolveSafeTarget(String fileName) {
        Path resolved = storageDir.resolve(fileName).normalize();
        if (!resolved.startsWith(storageDir) || !storageDir.equals(resolved.getParent())) {
            throw new IllegalArgumentException("Path traversal is not permitted in file name");
        }
        return resolved;
    }

    private void notifyFileAdded(SharedFile file) {
        for (FileListener listener : listeners) {
            try {
                listener.onFileAdded(file);
            } catch (Exception ignored) {
                // Listener failures must not break file management.
            }
        }
    }

    private void notifyFileRemoved(String fileId) {
        for (FileListener listener : listeners) {
            try {
                listener.onFileRemoved(fileId);
            } catch (Exception ignored) {
                // Listener failures must not break file management.
            }
        }
    }
}
