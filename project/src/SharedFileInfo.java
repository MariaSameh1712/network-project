package client;

/** A file the Admin shared with participants (data received from the server). */
public class SharedFileInfo {
    public final String fileId;
    public final String fileName;
    public final long sizeBytes;

    public SharedFileInfo(String fileId, String fileName, long sizeBytes) {
        this.fileId = fileId;
        this.fileName = fileName;
        this.sizeBytes = sizeBytes;
    }

    /** Parses "fileId;fileName;sizeBytes" (the file name may itself contain ';'). Returns null if malformed. */
    public static SharedFileInfo parse(String item) {
        int first = item.indexOf(';');
        int last = item.lastIndexOf(';');
        if (first < 0 || last <= first) return null;
        try {
            return new SharedFileInfo(item.substring(0, first), item.substring(first + 1, last),
                    Long.parseLong(item.substring(last + 1).trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public String extension() {
        int dot = fileName.lastIndexOf('.');
        return dot >= 0 && dot < fileName.length() - 1 ? fileName.substring(dot + 1).toUpperCase() : "FILE";
    }

    public static String formatSize(long bytes) {
        if (bytes >= 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
        return Math.max(1, Math.round(bytes / 1024.0)) + " KB";
    }
}
