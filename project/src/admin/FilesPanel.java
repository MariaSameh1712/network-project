package admin;

import common.AppTheme;
import common.Protocol;
import files.FileManager;
import files.SharedFile;

import javax.swing.AbstractCellEditor;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.border.Border;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.awt.datatransfer.DataFlavor;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetAdapter;
import java.awt.dnd.DropTargetDragEvent;
import java.awt.dnd.DropTargetDropEvent;
import java.awt.dnd.DropTargetEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;

/**
 * Embedded Admin panel for selecting/dropping files, validating type &amp; size,
 * copying them off the EDT via {@link SwingWorker}, and managing shared materials.
 */
public class FilesPanel extends JPanel {

    /**
     * Injectable confirmation callback so automated tests do not block on modal dialogs.
     */
    @FunctionalInterface
    public interface RemoveConfirmer {
        boolean confirm(Component parent, String title, String message, String confirmLabel);
    }

    private static final String CARD_TABLE = "TABLE";
    private static final String CARD_EMPTY = "EMPTY";
    private static final int DOWNLOAD_REFRESH_INTERVAL_MS = 1000;

    private final FileManager fileManager;
    private final Supplier<JFileChooser> fileChooserFactory;
    private final RemoveConfirmer removeConfirmer;

    private final JPanel dropZone = new JPanel(new GridBagLayout());
    private final JLabel dropTitleLabel = AppTheme.bodyBold("Choose a file or drop it here");
    private final JLabel dropSubLabel = AppTheme.muted("PDF, DOC, PPT, TXT or ZIP \u00b7 up to 10 MB");
    private final JLabel validationLabel = AppTheme.label(" ", Font.PLAIN, 12, AppTheme.ERROR);
    private final AppTheme.RoundedButton chooseButton = AppTheme.RoundedButton.secondary("Choose file");
    private final AppTheme.RoundedButton sendButton = AppTheme.RoundedButton.primary("Send to participants");

    private final DefaultTableModel tableModel;
    private final JTable filesTable;
    private final CardLayout tableCardLayout = new CardLayout();
    private final JPanel tableCardHolder = new JPanel(tableCardLayout);

    private final Timer downloadRefreshTimer;
    private final FileManager.FileListener fileListener;

    private File selectedFile;
    private boolean copyInProgress;
    private boolean dragHover;

    /**
     * Creates a {@code FilesPanel} using a filtered {@link JFileChooser} and {@link AppTheme#confirm}.
     */
    public FilesPanel(FileManager fileManager) {
        this(fileManager, FilesPanel::createDefaultFileChooser,
                (parent, title, message, confirmLabel) ->
                        AppTheme.confirm(parent, title, message, confirmLabel, AppTheme.Variant.DANGER));
    }

    /**
     * Creates a {@code FilesPanel} with injectable file chooser and confirmation dialog for testing.
     */
    public FilesPanel(FileManager fileManager,
                      Supplier<JFileChooser> fileChooserFactory,
                      RemoveConfirmer removeConfirmer) {
        if (fileManager == null || fileChooserFactory == null || removeConfirmer == null) {
            throw new IllegalArgumentException("Dependencies must not be null");
        }
        this.fileManager = fileManager;
        this.fileChooserFactory = fileChooserFactory;
        this.removeConfirmer = removeConfirmer;

        this.tableModel = new DefaultTableModel(
                new Object[]{"Name", "Size", "Sent", "Downloads", "Action"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return column == 4;
            }
        };
        this.filesTable = new JTable(tableModel);

        validationLabel.setFont(AppTheme.bodyFont(12));
        buildUi();
        wireEvents();

        this.fileListener = new FileManager.FileListener() {
            @Override
            public void onFileAdded(SharedFile file) {
                refreshFiles();
            }

            @Override
            public void onFileRemoved(String fileId) {
                refreshFiles();
            }
        };
        this.fileManager.addListener(fileListener);

        this.downloadRefreshTimer = new Timer(DOWNLOAD_REFRESH_INTERVAL_MS, e -> refreshDownloadCounts());
        refreshFiles();
    }

    private static JFileChooser createDefaultFileChooser() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Select material to share");
        chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setFileFilter(new FileNameExtensionFilter(
                "Course materials (PDF, DOC, DOCX, PPT, PPTX, TXT, ZIP)",
                "pdf", "doc", "docx", "ppt", "pptx", "txt", "zip"));
        return chooser;
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (!downloadRefreshTimer.isRunning()) {
            downloadRefreshTimer.start();
        }
    }

    @Override
    public void removeNotify() {
        downloadRefreshTimer.stop();
        super.removeNotify();
    }

    private void buildUi() {
        setBackground(AppTheme.PAGE_BACKGROUND);
        setLayout(new BorderLayout(0, AppTheme.SPACE_LG));
        setBorder(AppTheme.padding(AppTheme.SPACE_XL));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(AppTheme.pageTitle("Files"), BorderLayout.WEST);
        add(header, BorderLayout.NORTH);

        JPanel main = new JPanel(new BorderLayout(0, AppTheme.SPACE_MD));
        main.setOpaque(false);
        main.add(buildUploadCard(), BorderLayout.NORTH);
        main.add(buildTableCard(), BorderLayout.CENTER);
        add(main, BorderLayout.CENTER);
    }

    private JPanel buildUploadCard() {
        AppTheme.CardPanel card = new AppTheme.CardPanel();
        JPanel content = new JPanel(new BorderLayout(0, AppTheme.SPACE_SM));
        content.setOpaque(false);

        content.add(AppTheme.fieldLabel("Send a file to participants"), BorderLayout.NORTH);

        JPanel dropStack = new JPanel(new BorderLayout(0, AppTheme.SPACE_XS));
        dropStack.setOpaque(false);
        dropTitleLabel.setHorizontalAlignment(SwingConstants.CENTER);
        dropSubLabel.setHorizontalAlignment(SwingConstants.CENTER);
        dropStack.add(dropTitleLabel, BorderLayout.NORTH);
        dropStack.add(dropSubLabel, BorderLayout.CENTER);

        dropZone.setBackground(AppTheme.CARD);
        dropZone.setOpaque(true);
        dropZone.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        dropZone.setPreferredSize(new Dimension(200, 86));
        updateDropZoneAppearance();
        dropZone.add(dropStack);

        JPanel center = new JPanel(new BorderLayout(0, AppTheme.SPACE_SM));
        center.setOpaque(false);
        center.add(dropZone, BorderLayout.CENTER);
        center.add(validationLabel, BorderLayout.SOUTH);
        content.add(center, BorderLayout.CENTER);

        JPanel buttonBar = new JPanel(new BorderLayout());
        buttonBar.setOpaque(false);
        buttonBar.add(chooseButton, BorderLayout.WEST);
        buttonBar.add(sendButton, BorderLayout.EAST);
        content.add(buttonBar, BorderLayout.SOUTH);

        card.body().add(content, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildTableCard() {
        AppTheme.CardPanel card = new AppTheme.CardPanel();

        AppTheme.styleTable(filesTable);
        filesTable.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);

        TableColumn nameCol = filesTable.getColumnModel().getColumn(0);
        nameCol.setPreferredWidth(260);

        TableColumn sizeCol = filesTable.getColumnModel().getColumn(1);
        sizeCol.setPreferredWidth(90);

        TableColumn sentCol = filesTable.getColumnModel().getColumn(2);
        sentCol.setPreferredWidth(80);

        TableColumn dlCol = filesTable.getColumnModel().getColumn(3);
        dlCol.setPreferredWidth(96);
        DefaultTableCellRenderer centerRenderer = new DefaultTableCellRenderer();
        centerRenderer.setHorizontalAlignment(JLabel.CENTER);
        dlCol.setCellRenderer(centerRenderer);

        TableColumn removeCol = filesTable.getColumnModel().getColumn(4);
        removeCol.setPreferredWidth(104);
        removeCol.setMaxWidth(116);
        removeCol.setCellRenderer(new RemoveButtonRenderer());
        removeCol.setCellEditor(new RemoveButtonEditor());

        JScrollPane scroll = new JScrollPane(filesTable);
        AppTheme.styleScrollPane(scroll);
        scroll.setPreferredSize(new Dimension(400, 220));

        JPanel emptyState = new JPanel(new BorderLayout());
        emptyState.setBackground(AppTheme.CARD);
        emptyState.setBorder(AppTheme.padding(AppTheme.SPACE_LG));
        emptyState.add(AppTheme.muted("No files shared yet."), BorderLayout.NORTH);

        tableCardHolder.setOpaque(false);
        tableCardHolder.add(scroll, CARD_TABLE);
        tableCardHolder.add(emptyState, CARD_EMPTY);

        card.body().add(tableCardHolder, BorderLayout.CENTER);
        return card;
    }

    private void wireEvents() {
        chooseButton.addActionListener(e -> openChooser());
        sendButton.addActionListener(e -> sendSelectedFile());

        dropZone.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (!copyInProgress) {
                    openChooser();
                }
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                dragHover = true;
                updateDropZoneAppearance();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                dragHover = false;
                updateDropZoneAppearance();
            }
        });

        new DropTarget(dropZone, DnDConstants.ACTION_COPY, new DropTargetAdapter() {
            @Override
            public void dragEnter(DropTargetDragEvent dtde) {
                if (dtde.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                    dtde.acceptDrag(DnDConstants.ACTION_COPY);
                    dragHover = true;
                    updateDropZoneAppearance();
                } else {
                    dtde.rejectDrag();
                }
            }

            @Override
            public void dragExit(DropTargetEvent dte) {
                dragHover = false;
                updateDropZoneAppearance();
            }

            @Override
            @SuppressWarnings("unchecked")
            public void drop(DropTargetDropEvent dtde) {
                dragHover = false;
                updateDropZoneAppearance();
                if (!dtde.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                    dtde.rejectDrop();
                    return;
                }
                dtde.acceptDrop(DnDConstants.ACTION_COPY);
                try {
                    List<File> dropped = (List<File>) dtde.getTransferable()
                            .getTransferData(DataFlavor.javaFileListFlavor);
                    if (dropped != null && !dropped.isEmpty()) {
                        selectFile(dropped.get(0));
                    }
                    dtde.dropComplete(true);
                } catch (Exception ex) {
                    dtde.dropComplete(false);
                    setStatusMessage("Could not read dropped file.", true);
                }
            }
        }, true);
    }

    private void updateDropZoneAppearance() {
        dropZone.setBackground(dragHover
                ? AppTheme.mix(AppTheme.WARM_BEIGE, AppTheme.CARD, 0.55f)
                : AppTheme.CARD);
        Border dashed = BorderFactory.createDashedBorder(
                dragHover ? AppTheme.DARK_CHOCOLATE : AppTheme.BORDER,
                1.5f, 4f, 3f, false);
        dropZone.setBorder(BorderFactory.createCompoundBorder(
                dashed, AppTheme.padding(AppTheme.SPACE_MD)));
    }

    /**
     * Opens the configured {@link JFileChooser} and validates any chosen file.
     */
    public void openChooser() {
        JFileChooser chooser = fileChooserFactory.get();
        if (chooser == null) {
            return;
        }
        int result = chooser.showOpenDialog(this);
        if (result == JFileChooser.APPROVE_OPTION) {
            selectFile(chooser.getSelectedFile());
        }
    }

    /**
     * Validates and stages a file for sending without copying it yet.
     */
    public void selectFile(File candidate) {
        this.selectedFile = null;
        if (candidate == null) {
            resetDropPrompt();
            setStatusMessage("", false);
            return;
        }

        String name = candidate.getName();
        if (name.contains(Protocol.DELIMITER) || name.contains(Protocol.FILE_ENTRY_DELIMITER)) {
            resetDropPrompt();
            setStatusMessage("File name must not contain '|' or ';'.", true);
            return;
        }
        if (!hasAllowedExtension(name)) {
            resetDropPrompt();
            setStatusMessage("This file type is not allowed. Use PDF, DOC, PPT, TXT or ZIP.", true);
            return;
        }
        if (!candidate.exists() || !candidate.isFile()) {
            resetDropPrompt();
            setStatusMessage("Selected file does not exist.", true);
            return;
        }
        long size = candidate.length();
        if (size > FileManager.MAX_FILE_SIZE_BYTES) {
            resetDropPrompt();
            setStatusMessage("The file is larger than 10 MB.", true);
            return;
        }

        this.selectedFile = candidate;
        dropTitleLabel.setText(name);
        dropSubLabel.setText(formatSize(size));
        setStatusMessage("", false);
    }

    /**
     * Copies the selected file off the EDT using a {@link SwingWorker} and updates the table on the EDT.
     *
     * @return the running {@link SwingWorker}, or {@code null} if validation failed before starting
     */
    public SwingWorker<SharedFile, Void> sendSelectedFile() {
        if (copyInProgress) {
            return null;
        }
        if (selectedFile == null) {
            setStatusMessage("Choose a file first.", true);
            return null;
        }

        final File fileToCopy = selectedFile;
        copyInProgress = true;
        chooseButton.setEnabled(false);
        sendButton.setEnabled(false);
        sendButton.setText("Sending...");
        setStatusMessage("", false);

        SwingWorker<SharedFile, Void> worker = new SwingWorker<>() {
            @Override
            protected SharedFile doInBackground() {
                return fileManager.addFile(fileToCopy);
            }

            @Override
            protected void done() {
                copyInProgress = false;
                chooseButton.setEnabled(true);
                sendButton.setEnabled(true);
                sendButton.setText("Send to participants");

                try {
                    SharedFile added = get();
                    selectedFile = null;
                    resetDropPrompt();
                    setStatusMessage("Shared: " + added.getFileName(), false);
                    refreshFiles();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    setStatusMessage("File sharing was interrupted.", true);
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    String msg = (cause != null && cause.getMessage() != null)
                            ? cause.getMessage()
                            : "Could not share file.";
                    setStatusMessage(msg, true);
                }
            }
        };
        worker.execute();
        return worker;
    }

    private void removeRow(int row) {
        List<SharedFile> files = fileManager.getFiles();
        if (row < 0 || row >= files.size()) {
            return;
        }
        SharedFile target = files.get(row);
        boolean confirmed = removeConfirmer.confirm(
                this,
                "Remove file?",
                "Participants will no longer be able to download " + target.getFileName() + ".",
                "Remove");
        if (!confirmed) {
            return;
        }
        if (fileManager.removeFile(target.getFileId())) {
            setStatusMessage("File removed", false);
        }
        refreshFiles();
    }

    /**
     * Reloads the shared files table from {@link FileManager} on the EDT.
     */
    public void refreshFiles() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refreshFiles);
            return;
        }

        if (filesTable.isEditing() && filesTable.getCellEditor() != null) {
            filesTable.getCellEditor().cancelCellEditing();
        }

        List<SharedFile> files = fileManager.getFiles();
        tableModel.setRowCount(0);
        for (SharedFile sf : files) {
            tableModel.addRow(new Object[]{
                    sf.getFileName(),
                    formatSize(sf.getSizeBytes()),
                    sf.getUploadedAt(),
                    sf.getDownloadCount(),
                    "Remove"
            });
        }

        tableCardLayout.show(tableCardHolder, files.isEmpty() ? CARD_EMPTY : CARD_TABLE);
        tableCardHolder.revalidate();
        tableCardHolder.repaint();
    }

    /**
     * Updates only the download counts in-place on the EDT for live refresh.
     */
    public void refreshDownloadCounts() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refreshDownloadCounts);
            return;
        }
        List<SharedFile> files = fileManager.getFiles();
        if (files.size() != tableModel.getRowCount()) {
            refreshFiles();
            return;
        }
        for (int i = 0; i < files.size(); i++) {
            int currentCount = files.get(i).getDownloadCount();
            Object displayed = tableModel.getValueAt(i, 3);
            if (!(displayed instanceof Integer) || ((Integer) displayed) != currentCount) {
                tableModel.setValueAt(currentCount, i, 3);
            }
        }
    }

    private void resetDropPrompt() {
        dropTitleLabel.setText("Choose a file or drop it here");
        dropSubLabel.setText("PDF, DOC, PPT, TXT or ZIP \u00b7 up to 10 MB");
    }

    private void setStatusMessage(String message, boolean error) {
        if (message == null || message.isEmpty()) {
            validationLabel.setText(" ");
            validationLabel.setForeground(AppTheme.ERROR);
        } else {
            validationLabel.setText(message);
            validationLabel.setForeground(error ? AppTheme.ERROR : AppTheme.SUCCESS);
        }
    }

    private static boolean hasAllowedExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot <= 0 || dot == fileName.length() - 1) {
            return false;
        }
        String ext = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        return FileManager.ALLOWED_EXTENSIONS.contains(ext);
    }

    public static String formatSize(long sizeBytes) {
        if (sizeBytes >= 1048576L) {
            return String.format(Locale.ROOT, "%.1f MB", sizeBytes / 1048576.0);
        }
        return Math.max(1L, Math.round(sizeBytes / 1024.0)) + " KB";
    }

    // ---- Accessors for testing & dashboard integration ----

    public JLabel getDropTitleLabel() {
        return dropTitleLabel;
    }

    public JLabel getDropSubLabel() {
        return dropSubLabel;
    }

    public JLabel getValidationLabel() {
        return validationLabel;
    }

    public JButton getChooseButton() {
        return chooseButton;
    }

    public JButton getSendButton() {
        return sendButton;
    }

    public JTable getFilesTable() {
        return filesTable;
    }

    public File getSelectedFile() {
        return selectedFile;
    }

    public void removeFileRow(int row) {
        removeRow(row);
    }

    private final class RemoveButtonRenderer implements TableCellRenderer {
        private final AppTheme.RoundedButton button = AppTheme.RoundedButton.danger("Remove");

        @Override
        public Component getTableCellRendererComponent(JTable table,
                                                       Object value,
                                                       boolean isSelected,
                                                       boolean hasFocus,
                                                       int row,
                                                       int column) {
            return button;
        }
    }

    private final class RemoveButtonEditor extends AbstractCellEditor implements TableCellEditor {
        private final AppTheme.RoundedButton button = AppTheme.RoundedButton.danger("Remove");
        private int currentRow = -1;

        private RemoveButtonEditor() {
            button.addActionListener(e -> {
                int targetRow = currentRow;
                fireEditingStopped();
                removeRow(targetRow);
            });
        }

        @Override
        public Component getTableCellEditorComponent(JTable table,
                                                     Object value,
                                                     boolean isSelected,
                                                     int row,
                                                     int column) {
            this.currentRow = row;
            return button;
        }

        @Override
        public Object getCellEditorValue() {
            return button.getText();
        }
    }
}
