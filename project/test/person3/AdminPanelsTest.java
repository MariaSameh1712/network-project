package person3;

import admin.FilesPanel;
import admin.QuizManagementPanel;
import common.AppTheme;
import files.FileManager;
import files.SharedFile;
import quiz.AccessManager;
import quiz.Question;
import quiz.QuizManager;

import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Rectangle;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Automated GUI tests for {@link QuizManagementPanel} and {@link FilesPanel}
 * driving Add, Edit, Delete, Clear, New code, locking, Send, Remove, and live download refresh.
 */
public final class AdminPanelsTest {

    private AdminPanelsTest() {
    }

    public static void main(String[] args) {
        TestRunner runner = new TestRunner();
        runAll(runner);
        System.out.println("\nSummary: Passed=" + runner.getPassed() + ", Failed=" + runner.getFailed());
        if (runner.getFailed() > 0) {
            System.exit(1);
        }
    }

    public static void runAll(TestRunner t) {
        try {
            SwingUtilities.invokeAndWait(AppTheme::install);
        } catch (Exception e) {
            t.fail("AppTheme.install failed: " + e);
            return;
        }
        testQuizManagementPanel(t);
        testQuizManagementPanelEditInFrame(t);
        testFilesPanel(t);
    }

    private static void testQuizManagementPanel(TestRunner t) {
        QuizManager qm = new QuizManager();
        AccessManager am = new AccessManager(qm);
        AtomicBoolean confirmAnswer = new AtomicBoolean(true);
        AtomicReference<QuizManagementPanel> panelRef = new AtomicReference<>();

        runOnEdt(t, () -> {
            QuizManagementPanel panel = new QuizManagementPanel(
                    qm, am, (parent, title, msg, ok) -> confirmAnswer.get());
            panelRef.set(panel);
        });

        QuizManagementPanel panel = panelRef.get();
        if (panel == null) {
            return;
        }

        // Initial values and New code button
        runOnEdt(t, () -> {
            t.checkEquals("Initial question count field is 0", "0", panel.getQuestionCountField().getText());
            String initialCode = panel.getAccessCodeField().getText();
            t.check("Initial access code matches QZ-xxxx", initialCode.matches("^QZ-\\d{4}$"));

            panel.getTitleField().setText("Networks Quiz");
            panel.getDurationField().setText("12");
            t.checkEquals("QuizManager title updated", "Networks Quiz", qm.getTitle());
            t.checkEquals("QuizManager duration updated", 12, qm.getDurationMinutes());

            panel.getNewCodeButton().doClick();
            t.checkEquals("Access code field synced with AccessManager",
                    am.getAccessCode(), panel.getAccessCodeField().getText());

            // Validation error when saving empty question
            panel.getSaveButton().doClick();
            t.checkEquals("Validation error on empty question",
                    "Question text and all four options are required.",
                    panel.getValidationLabel().getText());
            t.checkEquals("No question added on error", 0, qm.getQuestionCount());

            // Validation error on '|'
            panel.getQuestionArea().setText("Bad|question");
            panel.getOptionFields()[0].setText("A");
            panel.getOptionFields()[1].setText("B");
            panel.getOptionFields()[2].setText("C");
            panel.getOptionFields()[3].setText("D");
            panel.getCorrectRadios()[1].setSelected(true);
            panel.getSaveButton().doClick();
            t.checkEquals("Validation error on '|'",
                    "The | character is not allowed.",
                    panel.getValidationLabel().getText());

            // Clear button resets editor
            panel.getQuestionArea().setText("Temporary");
            panel.getOptionFields()[0].setText("X");
            panel.getClearButton().doClick();
            t.checkEquals("Clear empties question area", "", panel.getQuestionArea().getText());
            t.checkEquals("Clear empties option A", "", panel.getOptionFields()[0].getText());

            // Add 5 valid questions via UI
            for (int i = 1; i <= 5; i++) {
                panel.getQuestionArea().setText("Question " + i + "?");
                panel.getOptionFields()[0].setText("OptA" + i);
                panel.getOptionFields()[1].setText("OptB" + i);
                panel.getOptionFields()[2].setText("OptC" + i);
                panel.getOptionFields()[3].setText("OptD" + i);
                panel.getCorrectRadios()[i % 4].setSelected(true);
                panel.getSaveButton().doClick();
            }
            t.checkEquals("5 questions added to QuizManager", 5, qm.getQuestionCount());
            t.checkEquals("Table has 5 rows", 5, panel.getQuestionTable().getRowCount());
            t.checkEquals("Question count field reads 5", "5", panel.getQuestionCountField().getText());

            // Edit row 0
            panel.editQuestionRow(0);
            t.checkEquals("Save button switches to Save changes", "Save changes", panel.getSaveButton().getText());
            panel.getQuestionArea().setText("Updated Q1 text?");
            panel.getCorrectRadios()[3].setSelected(true);
            panel.getSaveButton().doClick();

            Question updatedQ1 = qm.getQuestions().get(0);
            t.checkEquals("Q1 text updated in QuizManager", "Updated Q1 text?", updatedQ1.getQuestionText());
            t.checkEquals("Q1 correct index updated in QuizManager", 3, updatedQ1.getCorrectOptionIndex());
            t.checkEquals("Table reflects updated correct letter D",
                    "D", panel.getQuestionTable().getValueAt(0, 2));

            // Cancel Delete leaves row intact
            confirmAnswer.set(false);
            panel.deleteQuestionRow(4);
            t.checkEquals("Cancelled delete keeps 5 questions", 5, qm.getQuestionCount());

            // Confirm Delete removes row
            confirmAnswer.set(true);
            panel.deleteQuestionRow(4);
            t.checkEquals("Confirmed delete leaves 4 questions", 4, qm.getQuestionCount());
            t.checkEquals("Table has 4 rows after delete", 4, panel.getQuestionTable().getRowCount());

            // Add 5th question back so quiz can start, then verify RUNNING locks editing
            panel.getQuestionArea().setText("Question 6?");
            panel.getOptionFields()[0].setText("1");
            panel.getOptionFields()[1].setText("2");
            panel.getOptionFields()[2].setText("3");
            panel.getOptionFields()[3].setText("4");
            panel.getCorrectRadios()[0].setSelected(true);
            panel.getSaveButton().doClick();
            t.checkEquals("5 questions before startQuiz", 5, qm.getQuestionCount());

            qm.startQuiz();
            panel.refreshFromManager();
            t.check("Title field disabled while RUNNING", !panel.getTitleField().isEnabled());
            t.check("Duration field disabled while RUNNING", !panel.getDurationField().isEnabled());
            t.check("New code button disabled while RUNNING", !panel.getNewCodeButton().isEnabled());
            t.check("Question area disabled while RUNNING", !panel.getQuestionArea().isEnabled());
            t.check("Save button disabled while RUNNING", !panel.getSaveButton().isEnabled());
            t.checkEquals("Locked message displayed while RUNNING",
                    "Editing is locked while the quiz is running.",
                    panel.getValidationLabel().getText());
        });
    }

    private static void testQuizManagementPanelEditInFrame(TestRunner t) {
        QuizManager qm = new QuizManager();
        AccessManager am = new AccessManager(qm);
        for (int i = 1; i <= 5; i++) {
            qm.addQuestion(new Question(
                    "Q" + i,
                    "Networking question #" + i + "?",
                    java.util.Arrays.asList("OptA-" + i, "OptB-" + i, "OptC-" + i, "OptD-" + i),
                    i % 4));
        }

        AtomicReference<JFrame> frameRef = new AtomicReference<>();
        AtomicReference<QuizManagementPanel> panelRef = new AtomicReference<>();

        runOnEdt(t, () -> {
            QuizManagementPanel panel = new QuizManagementPanel(
                    qm, am, (parent, title, msg, ok) -> true);
            JTabbedPane tabs = new JTabbedPane();
            tabs.addTab("Quiz Management", panel);
            JFrame frame = new JFrame("Test Preview");
            frame.setSize(AppTheme.ADMIN_WIDTH, AppTheme.ADMIN_HEIGHT);
            frame.setContentPane(tabs);
            frame.setVisible(true);
            frame.validate();
            frameRef.set(frame);
            panelRef.set(panel);
        });

        try {
            QuizManagementPanel panel = panelRef.get();
            if (panel == null) {
                return;
            }
            runOnEdt(t, () -> {
                // Click the Edit button in row 0, column 3 of the JTable
                var table = panel.getQuestionTable();
                table.editCellAt(0, 3);
                Component editorComp = table.getEditorComponent();
                t.check("Table Edit cell editor is a button", editorComp instanceof javax.swing.AbstractButton);
                if (editorComp instanceof javax.swing.AbstractButton) {
                    ((javax.swing.AbstractButton) editorComp).doClick();
                }

                Question expected = qm.getQuestions().get(0);
                t.checkEquals("Edit loads question text", expected.getQuestionText(), panel.getQuestionArea().getText());
                for (int i = 0; i < Question.OPTION_COUNT; i++) {
                    var field = panel.getOptionFields()[i];
                    t.checkEquals("Edit loads option " + (char) ('A' + i),
                            expected.getOptions().get(i), field.getText());
                    t.check("Option " + (char) ('A' + i) + " field is showing", field.isShowing());
                    t.check("Option " + (char) ('A' + i) + " field has non-zero height (" + field.getHeight() + ")",
                            field.getWidth() > 0 && field.getHeight() >= AppTheme.CONTROL_HEIGHT);
                }
                t.check("Correct radio is selected on Edit",
                        panel.getCorrectRadios()[expected.getCorrectOptionIndex()].isSelected());
                for (int i = 0; i < Question.OPTION_COUNT; i++) {
                    var rb = panel.getCorrectRadios()[i];
                    t.check("Correct radio " + (char) ('A' + i) + " is showing with non-zero size",
                            rb.isShowing() && rb.getWidth() > 0 && rb.getHeight() > 0);
                }
                t.checkEquals("Button reads Save changes on Edit",
                        "Save changes", panel.getSaveButton().getText());

                // Check Clear keeps all 4 options & radios visible with non-zero size
                panel.getClearButton().doClick();
                t.checkEquals("Clear resets Save button to Add question",
                        "Add question", panel.getSaveButton().getText());
                for (int i = 0; i < Question.OPTION_COUNT; i++) {
                    var field = panel.getOptionFields()[i];
                    t.checkEquals("Clear empties option " + (char) ('A' + i), "", field.getText());
                    t.check("Option " + (char) ('A' + i) + " still visible & full height after Clear",
                            field.isShowing() && field.getWidth() > 0 && field.getHeight() >= AppTheme.CONTROL_HEIGHT);
                    t.check("Radio " + (char) ('A' + i) + " unselected after Clear",
                            !panel.getCorrectRadios()[i].isSelected());
                }

                // Check Add keeps all 4 options & radios visible with non-zero size
                panel.getQuestionArea().setText("Added in frame?");
                panel.getOptionFields()[0].setText("A6");
                panel.getOptionFields()[1].setText("B6");
                panel.getOptionFields()[2].setText("C6");
                panel.getOptionFields()[3].setText("D6");
                panel.getCorrectRadios()[2].setSelected(true);
                panel.getSaveButton().doClick();
                t.checkEquals("Add in frame increases count to 6", 6, qm.getQuestionCount());
                for (int i = 0; i < Question.OPTION_COUNT; i++) {
                    var field = panel.getOptionFields()[i];
                    t.check("Option " + (char) ('A' + i) + " still visible & full height after Add",
                            field.isShowing() && field.getWidth() > 0 && field.getHeight() >= AppTheme.CONTROL_HEIGHT);
                }

                // Resize to minimum Admin window size and test RUNNING lock visibility & layout
                JFrame f = frameRef.get();
                f.setSize(AppTheme.ADMIN_MIN_WIDTH, AppTheme.ADMIN_MIN_HEIGHT);
                f.validate();
                qm.startQuiz();
                panel.refreshFromManager();
                t.checkEquals("Locked message visible at min height",
                        "Editing is locked while the quiz is running.",
                        panel.getValidationLabel().getText());
                t.check("Locked validation label showing with non-zero size",
                        panel.getValidationLabel().isShowing()
                                && panel.getValidationLabel().getWidth() > 0
                                && panel.getValidationLabel().getHeight() > 0);
                for (int i = 0; i < Question.OPTION_COUNT; i++) {
                    var field = panel.getOptionFields()[i];
                    t.check("Option " + (char) ('A' + i) + " disabled & full height while RUNNING at min height",
                            !field.isEnabled() && field.isShowing()
                                    && field.getWidth() > 0 && field.getHeight() >= AppTheme.CONTROL_HEIGHT);
                    t.check("Radio " + (char) ('A' + i) + " disabled & showing while RUNNING",
                            !panel.getCorrectRadios()[i].isEnabled() && panel.getCorrectRadios()[i].isShowing());
                }
            });
        } finally {
            runOnEdt(t, () -> {
                JFrame f = frameRef.get();
                if (f != null) {
                    f.dispose();
                }
            });
        }
    }

    private static void testFilesPanel(TestRunner t) {
        Path tempRoot = null;
        try {
            tempRoot = Files.createTempDirectory("quizarena_files_panel_");
            Path storage = tempRoot.resolve("shared");
            Path staging = tempRoot.resolve("staging");
            Files.createDirectories(staging);

            Path badExe = staging.resolve("tool.exe");
            Files.write(badExe, new byte[]{1, 2, 3});

            Path tooBig = staging.resolve("huge.zip");
            Files.write(tooBig, new byte[(int) FileManager.MAX_FILE_SIZE_BYTES + 1]);

            Path validPdf = staging.resolve("Syllabus.pdf");
            Files.write(validPdf, "Syllabus content".getBytes());

            FileManager fm = new FileManager(storage.toFile());
            AtomicReference<File> chooserSelection = new AtomicReference<>(badExe.toFile());
            AtomicBoolean confirmRemove = new AtomicBoolean(true);
            AtomicReference<FilesPanel> panelRef = new AtomicReference<>();

            runOnEdt(t, () -> {
                FilesPanel panel = new FilesPanel(
                        fm,
                        () -> new JFileChooser() {
                            @Override
                            public int showOpenDialog(Component parent) {
                                return JFileChooser.APPROVE_OPTION;
                            }

                            @Override
                            public File getSelectedFile() {
                                return chooserSelection.get();
                            }
                        },
                        (parent, title, msg, ok) -> confirmRemove.get());
                panelRef.set(panel);
            });

            FilesPanel panel = panelRef.get();
            if (panel == null) {
                return;
            }

            // Sending with no file selected shows error
            runOnEdt(t, () -> {
                panel.getSendButton().doClick();
                t.checkEquals("Send without selection shows error",
                        "Choose a file first.", panel.getValidationLabel().getText());
            });

            // Selecting .exe via injected chooser rejects it cleanly
            chooserSelection.set(badExe.toFile());
            runOnEdt(t, () -> {
                panel.getChooseButton().doClick();
                t.check("Unsupported type rejected in UI",
                        panel.getValidationLabel().getText().contains("not allowed"));
                t.check("Selected file remains null after .exe rejection", panel.getSelectedFile() == null);
            });

            // Selecting > 10 MB file via injected chooser rejects it cleanly
            chooserSelection.set(tooBig.toFile());
            runOnEdt(t, () -> {
                panel.getChooseButton().doClick();
                t.checkEquals("Oversized file rejected in UI",
                        "The file is larger than 10 MB.", panel.getValidationLabel().getText());
                t.check("Selected file remains null after >10 MB rejection", panel.getSelectedFile() == null);
            });

            // Selecting valid PDF shows name and size, then Send copies off EDT via SwingWorker
            CountDownLatch addedLatch = new CountDownLatch(1);
            fm.addListener(new FileManager.FileListener() {
                @Override
                public void onFileAdded(SharedFile file) {
                    addedLatch.countDown();
                }

                @Override
                public void onFileRemoved(String fileId) {
                }
            });

            chooserSelection.set(validPdf.toFile());
            runOnEdt(t, () -> {
                panel.getChooseButton().doClick();
                t.checkEquals("Drop zone shows selected filename",
                        "Syllabus.pdf", panel.getDropTitleLabel().getText());
                t.check("Drop zone shows formatted size",
                        panel.getDropSubLabel().getText().endsWith("KB"));
                panel.getSendButton().doClick();
            });

            t.check("FileManager received file via SwingWorker",
                    addedLatch.await(5, TimeUnit.SECONDS));

            // Wait for SwingWorker.done() to complete on EDT
            long deadline = System.currentTimeMillis() + 5000L;
            AtomicBoolean sendDone = new AtomicBoolean(false);
            while (System.currentTimeMillis() < deadline && !sendDone.get()) {
                runOnEdt(t, () -> sendDone.set(
                        panel.getSendButton().isEnabled() && panel.getFilesTable().getRowCount() == 1));
                if (!sendDone.get()) {
                    Thread.sleep(15L);
                }
            }
            t.check("SwingWorker.done() updated UI on EDT", sendDone.get());

            runOnEdt(t, () -> {
                t.checkEquals("FileManager has 1 file", 1, fm.getFiles().size());
                t.checkEquals("Files table has 1 row", 1, panel.getFilesTable().getRowCount());
                t.checkEquals("Files table row 0 name",
                        "Syllabus.pdf", panel.getFilesTable().getValueAt(0, 0));
                t.checkEquals("Files table initial downloads",
                        0, panel.getFilesTable().getValueAt(0, 3));
            });

            // Live refresh of download counts
            SharedFile sf = fm.getFiles().get(0);
            fm.recordDownload(sf.getFileId(), "P-001");
            fm.recordDownload(sf.getFileId(), "P-002");

            runOnEdt(t, () -> {
                panel.refreshDownloadCounts();
                t.checkEquals("Live download count updated to 2",
                        2, panel.getFilesTable().getValueAt(0, 3));

                // Cancel remove keeps file
                confirmRemove.set(false);
                panel.removeFileRow(0);
                t.checkEquals("Cancelled remove keeps file", 1, fm.getFiles().size());

                // Confirm remove deletes file
                confirmRemove.set(true);
                panel.removeFileRow(0);
                t.checkEquals("Confirmed remove deletes file from manager", 0, fm.getFiles().size());
                t.checkEquals("Files table empty after remove", 0, panel.getFilesTable().getRowCount());
            });
        } catch (IOException | InterruptedException e) {
            t.fail("FilesPanel test failed: " + e);
        } finally {
            deleteRecursively(tempRoot);
        }
    }

    private static void runOnEdt(TestRunner t, Runnable action) {
        try {
            SwingUtilities.invokeAndWait(action);
        } catch (Exception e) {
            t.fail("EDT execution failed: " + e);
        }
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
