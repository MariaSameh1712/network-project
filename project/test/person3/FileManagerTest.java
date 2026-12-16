package person3;

import files.FileManager;
import files.SharedFile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Unit and concurrency tests for {@link FileManager} and {@link SharedFile}.
 */
public final class FileManagerTest {

    private FileManagerTest() {
    }

    public static void runAll(TestRunner t) {
        Path tempRoot = null;
        try {
            tempRoot = Files.createTempDirectory("quizarena_fm_test_");
            testValidationAndSizeLimits(t, tempRoot);
            testAddListRemoveAndListeners(t, tempRoot);
            testConcurrentRecordDownloads(t, tempRoot);
        } catch (IOException e) {
            t.fail("Failed to create temp directory for FileManagerTest: " + e);
        } finally {
            deleteRecursively(tempRoot);
        }
    }

    private static void testValidationAndSizeLimits(TestRunner t, Path tempRoot) throws IOException {
        Path storage = tempRoot.resolve("storage_validation");
        Path staging = tempRoot.resolve("staging_validation");
        Files.createDirectories(staging);

        FileManager fm = new FileManager(storage.toFile());

        // .exe rejected
        Path exeFile = staging.resolve("malware.exe");
        Files.write(exeFile, new byte[]{1, 2, 3});
        t.checkThrows(".exe file rejected",
                IllegalArgumentException.class, () -> fm.addFile(exeFile.toFile()));

        // '|' in file name rejected without creating a file on disk (Windows forbids '|' in filenames)
        t.checkThrows("'|' in filename rejected without creating file",
                IllegalArgumentException.class, () -> fm.addFile(new File("notes|part1.pdf")));

        // ';' in file name rejected (breaks FILE_LIST delimiter)
        Path semiFile = staging.resolve("notes;part1.pdf");
        Files.write(semiFile, new byte[]{1, 2, 3});
        t.checkThrows("';' in filename rejected",
                IllegalArgumentException.class, () -> fm.addFile(semiFile.toFile()));

        // Path traversal rejected
        File traversalNameFile = new File("ok.pdf") {
            @Override
            public String getName() {
                return "../escape.pdf";
            }
        };
        t.checkThrows("Path traversal in filename rejected",
                IllegalArgumentException.class, () -> fm.addFile(traversalNameFile));
        t.check("getFile with traversal ID returns null", fm.getFile("../escape") == null);

        // Exactly 10 MB accepted
        Path exact10Mb = staging.resolve("exact10mb.zip");
        Files.write(exact10Mb, new byte[(int) FileManager.MAX_FILE_SIZE_BYTES]);
        SharedFile added10Mb = fm.addFile(exact10Mb.toFile());
        t.checkEquals("Exactly 10 MB accepted", FileManager.MAX_FILE_SIZE_BYTES, added10Mb.getSizeBytes());

        // 10 MB + 1 byte rejected
        Path over10Mb = staging.resolve("over10mb.zip");
        Files.write(over10Mb, new byte[(int) FileManager.MAX_FILE_SIZE_BYTES + 1]);
        t.checkThrows("10 MB + 1 byte rejected",
                IllegalArgumentException.class, () -> fm.addFile(over10Mb.toFile()));

        // Duplicate name rejected without silently overwriting
        Path duplicateName = Files.createDirectories(staging.resolve("sub")).resolve("exact10mb.zip");
        Files.write(duplicateName, new byte[]{9, 9, 9});
        t.checkThrows("Duplicate file name rejected",
                IllegalArgumentException.class, () -> fm.addFile(duplicateName.toFile()));
        t.checkEquals("Original file size preserved after duplicate rejection",
                FileManager.MAX_FILE_SIZE_BYTES, fm.getFile(added10Mb.getFileId()).length());
    }

    private static void testAddListRemoveAndListeners(TestRunner t, Path tempRoot) throws IOException {
        Path storage = tempRoot.resolve("storage_crud");
        Path staging = tempRoot.resolve("staging_crud");
        Files.createDirectories(staging);

        FileManager fm = new FileManager(storage.toFile());
        List<String> events = new ArrayList<>();
        FileManager.FileListener listener = new FileManager.FileListener() {
            @Override
            public void onFileAdded(SharedFile file) {
                events.add("ADD:" + file.getFileId() + ":" + file.getFileName());
            }

            @Override
            public void onFileRemoved(String fileId) {
                events.add("REMOVE:" + fileId);
            }
        };
        fm.addListener(listener);

        Path pdf = staging.resolve("Lecture_1.PDF");
        byte[] pdfBytes = "PDF-CONTENT".getBytes();
        Files.write(pdf, pdfBytes);

        SharedFile sf = fm.addFile(pdf.toFile());
        t.check("addFile returns SharedFile", sf != null && !sf.getFileId().isEmpty());
        t.checkEquals("getFiles lists 1 file", 1, fm.getFiles().size());
        t.checkEquals("Listed file name", "Lecture_1.PDF", fm.getFiles().get(0).getFileName());
        t.check("uploadedAt is non-empty", !sf.getUploadedAt().isEmpty());

        File stored = fm.getFile(sf.getFileId());
        t.check("getFile returns existing file", stored != null && stored.exists());
        t.checkEquals("Stored file contents match", "PDF-CONTENT", Files.readString(stored.toPath()));

        // Rejected upload must NOT fire listener
        t.checkThrows("Bad file rejected", IllegalArgumentException.class, () -> fm.addFile(new File("bad|x.pdf")));
        t.checkEquals("Listener fired only once on valid add", 1, events.size());

        t.check("removeFile unknown returns false", !fm.removeFile("F999"));
        t.check("removeFile valid returns true", fm.removeFile(sf.getFileId()));
        t.checkEquals("getFiles empty after remove", 0, fm.getFiles().size());
        t.check("getFile null after remove", fm.getFile(sf.getFileId()) == null);
        t.check("Stored file deleted from disk", !stored.exists());
        t.checkEquals("Listener received ADD and REMOVE",
                "REMOVE:" + sf.getFileId(), events.get(1));
    }

    private static void testConcurrentRecordDownloads(TestRunner t, Path tempRoot) throws IOException {
        Path storage = tempRoot.resolve("storage_dl");
        Path staging = tempRoot.resolve("staging_dl");
        Files.createDirectories(staging);

        FileManager fm = new FileManager(storage.toFile());
        Path txt = staging.resolve("notes.txt");
        Files.writeString(txt, "hello");
        SharedFile sf = fm.addFile(txt.toFile());

        final int threads = 20;
        final int perThread = 50;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch ready = new CountDownLatch(threads);
            CountDownLatch go = new CountDownLatch(1);
            List<Future<?>> futures = new ArrayList<>(threads);
            for (int i = 0; i < threads; i++) {
                final String playerId = "P-" + i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await(5, TimeUnit.SECONDS);
                    for (int j = 0; j < perThread; j++) {
                        fm.recordDownload(sf.getFileId(), playerId);
                    }
                    return null;
                }));
            }
            ready.await(5, TimeUnit.SECONDS);
            go.countDown();
            for (Future<?> f : futures) {
                f.get(5, TimeUnit.SECONDS);
            }
        } catch (Exception e) {
            t.fail("Concurrent recordDownload threw exception: " + e);
            return;
        } finally {
            pool.shutdownNow();
        }

        t.checkEquals("Concurrent recordDownload total exact",
                threads * perThread, sf.getDownloadCount());
    }

    private static void deleteRecursively(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            stream.sorted((a, b) -> b.compareTo(a))
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                        }
                    });
        } catch (IOException ignored) {
        }
    }
}
