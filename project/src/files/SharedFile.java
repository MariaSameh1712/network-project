package files;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe metadata model for a shared course material file.
 */
public final class SharedFile {

    private final String fileId;
    private final String fileName;
    private final long sizeBytes;
    private final String uploadedAt;
    private final AtomicInteger downloadCount = new AtomicInteger(0);

    public SharedFile(String fileId, String fileName, long sizeBytes, String uploadedAt) {
        this.fileId = Objects.requireNonNull(fileId, "fileId must not be null");
        this.fileName = Objects.requireNonNull(fileName, "fileName must not be null");
        if (sizeBytes < 0L) {
            throw new IllegalArgumentException("sizeBytes must not be negative");
        }
        this.sizeBytes = sizeBytes;
        this.uploadedAt = Objects.requireNonNull(uploadedAt, "uploadedAt must not be null");
    }

    public String getFileId() {
        return fileId;
    }

    public String getFileName() {
        return fileName;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getUploadedAt() {
        return uploadedAt;
    }

    public int getDownloadCount() {
        return downloadCount.get();
    }

    /**
     * Atomically increments and returns the download counter.
     */
    public int incrementDownloadCount() {
        return downloadCount.incrementAndGet();
    }
}
