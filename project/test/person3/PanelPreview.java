package person3;

import admin.FilesPanel;
import admin.QuizManagementPanel;
import common.AppTheme;
import files.FileManager;
import files.SharedFile;
import quiz.AccessManager;
import quiz.Question;
import quiz.QuizManager;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Standalone visual preview launching {@link QuizManagementPanel} and {@link FilesPanel}
 * in a single {@link JFrame} with two tabs for comparison against the UI prototype.
 */
public final class PanelPreview {

    private PanelPreview() {
    }

    public static void main(String[] args) throws IOException {
        Path tempDir = Files.createTempDirectory("quizarena_panel_preview_");

        QuizManager quizManager = new QuizManager();
        quizManager.setTitle("General Networking Quiz");
        quizManager.setDurationMinutes(2);
        AccessManager accessManager = new AccessManager(quizManager);
        FileManager fileManager = new FileManager(tempDir.toFile());

        SwingUtilities.invokeLater(() -> {
            AppTheme.install();

            QuizManagementPanel quizPanel = new QuizManagementPanel(quizManager, accessManager);
            FilesPanel filesPanel = new FilesPanel(fileManager);

            JTabbedPane tabs = new JTabbedPane();
            tabs.setFont(AppTheme.bodyBoldFont());
            tabs.setBackground(AppTheme.CREAM);
            tabs.setForeground(AppTheme.DARK_CHOCOLATE);
            tabs.addTab("Quiz Management", quizPanel);
            tabs.addTab("Files", filesPanel);

            JFrame frame = new JFrame("QuizArena Admin - Person 3 Panel Preview");
            frame.setIconImage(AppTheme.createLogo(64));
            frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            frame.setSize(AppTheme.ADMIN_WIDTH, AppTheme.ADMIN_HEIGHT);
            frame.setMinimumSize(new Dimension(AppTheme.ADMIN_MIN_WIDTH, AppTheme.ADMIN_MIN_HEIGHT));
            frame.setLayout(new BorderLayout());
            frame.add(tabs, BorderLayout.CENTER);
            frame.add(buildPreviewToolbar(quizManager, fileManager, quizPanel, filesPanel), BorderLayout.SOUTH);

            frame.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent e) {
                    deleteRecursively(tempDir);
                }
            });

            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
        });
    }

    private static JPanel buildPreviewToolbar(QuizManager quizManager,
                                              FileManager fileManager,
                                              QuizManagementPanel quizPanel,
                                              FilesPanel filesPanel) {
        JPanel bar = AppTheme.darkSurface(new FlowLayout(FlowLayout.LEFT, AppTheme.SPACE_MD, AppTheme.SPACE_SM));
        JLabel hint = AppTheme.label("Preview helpers:", java.awt.Font.BOLD, 12, AppTheme.TEXT_ON_DARK);

        JButton seedBtn = AppTheme.RoundedButton.secondary("Seed 5 sample questions");
        seedBtn.addActionListener(e -> {
            for (int i = 1; i <= 5; i++) {
                String id = quizManager.nextQuestionId();
                quizManager.addQuestion(new Question(
                        id,
                        "Sample networking question #" + i + "?",
                        Arrays.asList("Option A", "Option B", "Option C", "Option D"),
                        i % 4));
            }
            quizPanel.refreshFromManager();
        });

        JButton toggleRunBtn = AppTheme.RoundedButton.secondary("Start quiz (test RUNNING lock)");
        toggleRunBtn.addActionListener(e -> {
            if (quizManager.getState() == QuizManager.QuizState.WAITING && quizManager.canStart()) {
                quizManager.startQuiz();
                toggleRunBtn.setText("Finish quiz");
            } else if (quizManager.isQuizRunning()) {
                quizManager.finishQuiz();
                toggleRunBtn.setEnabled(false);
            }
            quizPanel.refreshFromManager();
        });

        JButton dlBtn = AppTheme.RoundedButton.secondary("Simulate +1 download");
        dlBtn.addActionListener(e -> {
            List<SharedFile> files = fileManager.getFiles();
            if (!files.isEmpty()) {
                fileManager.recordDownload(files.get(0).getFileId(), "P-PREVIEW");
                filesPanel.refreshDownloadCounts();
            }
        });

        bar.add(hint);
        bar.add(seedBtn);
        bar.add(toggleRunBtn);
        bar.add(dlBtn);
        return bar;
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
