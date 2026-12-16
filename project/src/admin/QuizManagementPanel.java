package admin;

import common.AppTheme;
import common.Protocol;
import quiz.AccessManager;
import quiz.Question;
import quiz.QuizManager;

import javax.swing.AbstractCellEditor;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JViewport;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Embedded Admin panel for configuring quiz settings, access code, and the question bank.
 * Never creates its own window; designed to be embedded inside {@code AdminDashboard}.
 */
public class QuizManagementPanel extends JPanel {

    /**
     * Injectable confirmation callback so automated tests do not block on modal dialogs.
     */
    @FunctionalInterface
    public interface DeleteConfirmer {
        boolean confirm(Component parent, String title, String message, String confirmLabel);
    }

    private static final String CARD_TABLE = "TABLE";
    private static final String CARD_EMPTY = "EMPTY";
    private static final String LOCKED_MESSAGE = "Editing is locked while the quiz is running.";

    private final QuizManager quizManager;
    private final AccessManager accessManager;
    private final DeleteConfirmer deleteConfirmer;

    private final AppTheme.RoundedTextField titleField = new AppTheme.RoundedTextField(20);
    private final AppTheme.RoundedTextField durationField = new AppTheme.RoundedTextField(5);
    private final AppTheme.RoundedTextField questionCountField = new AppTheme.RoundedTextField(5);
    private final AppTheme.RoundedTextField accessCodeField = new AppTheme.RoundedTextField(9);
    private final AppTheme.RoundedButton newCodeButton = AppTheme.RoundedButton.secondary("New code");

    private final JLabel editorModeLabel = AppTheme.fieldLabel("New question");
    private final JTextArea questionArea = new JTextArea(3, 30);
    private final JScrollPane questionScroll = new JScrollPane(questionArea);
    private final AppTheme.RoundedTextField[] optionFields = new AppTheme.RoundedTextField[Question.OPTION_COUNT];
    private final JRadioButton[] correctRadios = new JRadioButton[Question.OPTION_COUNT];
    private final ButtonGroup correctGroup = new ButtonGroup();
    private final AppTheme.RoundedButton clearButton = AppTheme.RoundedButton.secondary("Clear");
    private final AppTheme.RoundedButton saveButton = AppTheme.RoundedButton.primary("Add question");
    private final JLabel validationLabel = AppTheme.label(" ", Font.PLAIN, 12, AppTheme.ERROR);

    private final DefaultTableModel tableModel;
    private final JTable questionTable;
    private final CardLayout tableCardLayout = new CardLayout();
    private final JPanel tableCardHolder = new JPanel(tableCardLayout);

    private String editingQuestionId;
    private boolean syncingSettings;
    private String lastMessage = "";
    private boolean lastMessageError;

    /**
     * Creates a {@code QuizManagementPanel} using {@link AppTheme#confirm} for delete confirmation.
     */
    public QuizManagementPanel(QuizManager quizManager, AccessManager accessManager) {
        this(quizManager, accessManager,
                (parent, title, message, confirmLabel) ->
                        AppTheme.confirm(parent, title, message, confirmLabel, AppTheme.Variant.DANGER));
    }

    /**
     * Creates a {@code QuizManagementPanel} with an injectable confirmation callback for testing.
     */
    public QuizManagementPanel(QuizManager quizManager,
                               AccessManager accessManager,
                               DeleteConfirmer deleteConfirmer) {
        if (quizManager == null || accessManager == null || deleteConfirmer == null) {
            throw new IllegalArgumentException("Managers and confirmer must not be null");
        }
        this.quizManager = quizManager;
        this.accessManager = accessManager;
        this.deleteConfirmer = deleteConfirmer;

        this.tableModel = new DefaultTableModel(
                new Object[]{"ID", "Question", "Correct", "Edit", "Delete"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return column == 3 || column == 4;
            }
        };
        this.questionTable = new JTable(tableModel);

        validationLabel.setFont(AppTheme.bodyFont(12));
        buildUi();
        wireEvents();
        refreshFromManager();
    }

    private void buildUi() {
        setBackground(AppTheme.PAGE_BACKGROUND);
        setLayout(new BorderLayout(0, AppTheme.SPACE_LG));
        setBorder(AppTheme.padding(AppTheme.SPACE_XL));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(AppTheme.pageTitle("Quiz Management"), BorderLayout.WEST);
        add(header, BorderLayout.NORTH);

        ScrollableStack stack = new ScrollableStack(new GridBagLayout());
        stack.setBackground(AppTheme.PAGE_BACKGROUND);
        stack.setOpaque(true);

        GridBagConstraints rootGbc = new GridBagConstraints();
        rootGbc.gridx = 0;
        rootGbc.weightx = 1.0;
        rootGbc.fill = GridBagConstraints.HORIZONTAL;
        rootGbc.insets = new Insets(0, 0, AppTheme.SPACE_MD, 0);

        rootGbc.gridy = 0;
        stack.add(buildSettingsCard(), rootGbc);

        rootGbc.gridy = 1;
        stack.add(buildEditorCard(), rootGbc);

        rootGbc.gridy = 2;
        rootGbc.weighty = 1.0;
        rootGbc.fill = GridBagConstraints.BOTH;
        rootGbc.insets = new Insets(0, 0, 0, 0);
        stack.add(buildTableCard(), rootGbc);

        JScrollPane pageScroll = new JScrollPane(stack,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        AppTheme.styleScrollPane(pageScroll);
        pageScroll.setBorder(BorderFactory.createEmptyBorder());
        pageScroll.getViewport().setBackground(AppTheme.PAGE_BACKGROUND);
        pageScroll.setBackground(AppTheme.PAGE_BACKGROUND);
        add(pageScroll, BorderLayout.CENTER);
    }

    private JPanel buildSettingsCard() {
        AppTheme.CardPanel card = new LockedHeightCard();
        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);

        questionCountField.setEditable(false);
        questionCountField.setFocusable(false);
        accessCodeField.setEditable(false);
        accessCodeField.setFocusable(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.SOUTH;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(0, 0, 0, AppTheme.SPACE_MD);

        gbc.gridx = 0;
        gbc.weightx = 1.0;
        row.add(labeledField("Quiz title", titleField), gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.0;
        durationField.setPreferredSize(new Dimension(86, AppTheme.CONTROL_HEIGHT));
        row.add(labeledField("Minutes", durationField), gbc);

        gbc.gridx = 2;
        questionCountField.setPreferredSize(new Dimension(92, AppTheme.CONTROL_HEIGHT));
        row.add(labeledField("Questions", questionCountField), gbc);

        gbc.gridx = 3;
        accessCodeField.setPreferredSize(new Dimension(118, AppTheme.CONTROL_HEIGHT));
        row.add(labeledField("Access code", accessCodeField), gbc);

        gbc.gridx = 4;
        gbc.insets = new Insets(0, 0, 0, 0);
        gbc.fill = GridBagConstraints.NONE;
        row.add(newCodeButton, gbc);

        card.body().add(row, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildEditorCard() {
        AppTheme.CardPanel card = new LockedHeightCard();
        JPanel content = new JPanel(new GridBagLayout());
        content.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(0, 0, AppTheme.SPACE_SM, 0);

        gbc.gridy = 0;
        content.add(editorModeLabel, gbc);

        questionArea.setFont(AppTheme.bodyFont());
        questionArea.setForeground(AppTheme.DARK_CHOCOLATE);
        questionArea.setCaretColor(AppTheme.DARK_CHOCOLATE);
        questionArea.setBackground(AppTheme.CARD);
        questionArea.setLineWrap(true);
        questionArea.setWrapStyleWord(true);
        questionArea.setBorder(AppTheme.padding(AppTheme.SPACE_SM, AppTheme.SPACE_MD,
                AppTheme.SPACE_SM, AppTheme.SPACE_MD));
        AppTheme.styleScrollPane(questionScroll);
        questionScroll.setPreferredSize(new Dimension(200, 56));
        questionScroll.setMinimumSize(new Dimension(100, 56));

        JPanel qWrap = new JPanel(new BorderLayout(0, AppTheme.SPACE_XS));
        qWrap.setOpaque(false);
        qWrap.add(AppTheme.fieldLabel("Question"), BorderLayout.NORTH);
        qWrap.add(questionScroll, BorderLayout.CENTER);

        gbc.gridy = 1;
        gbc.insets = new Insets(0, 0, AppTheme.SPACE_MD, 0);
        content.add(qWrap, gbc);

        JPanel optionsGrid = new JPanel(new GridLayout(2, 2, AppTheme.SPACE_MD, AppTheme.SPACE_SM));
        optionsGrid.setOpaque(false);
        for (int i = 0; i < Question.OPTION_COUNT; i++) {
            optionFields[i] = new AppTheme.RoundedTextField();
            AppTheme.keepHeight(optionFields[i]);
            optionsGrid.add(labeledField("Option " + (char) ('A' + i), optionFields[i]));
        }

        gbc.gridy = 2;
        content.add(optionsGrid, gbc);

        JPanel controlsRow = new JPanel(new BorderLayout(AppTheme.SPACE_MD, 0));
        controlsRow.setOpaque(false);

        JPanel radiosPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, AppTheme.SPACE_MD, 0));
        radiosPanel.setOpaque(false);
        radiosPanel.add(AppTheme.fieldLabel("Correct"));
        for (int i = 0; i < Question.OPTION_COUNT; i++) {
            JRadioButton rb = new JRadioButton(String.valueOf((char) ('A' + i)));
            rb.setOpaque(false);
            rb.setFont(AppTheme.bodyFont());
            rb.setForeground(AppTheme.DARK_CHOCOLATE);
            rb.setFocusPainted(false);
            correctRadios[i] = rb;
            correctGroup.add(rb);
            radiosPanel.add(rb);
        }

        JPanel actionsPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppTheme.SPACE_SM, 0));
        actionsPanel.setOpaque(false);
        actionsPanel.add(clearButton);
        actionsPanel.add(saveButton);

        controlsRow.add(radiosPanel, BorderLayout.WEST);
        controlsRow.add(actionsPanel, BorderLayout.EAST);

        gbc.gridy = 3;
        gbc.insets = new Insets(0, 0, AppTheme.SPACE_XS, 0);
        content.add(controlsRow, gbc);

        gbc.gridy = 4;
        gbc.insets = new Insets(0, 0, 0, 0);
        content.add(validationLabel, gbc);

        card.body().add(content, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildTableCard() {
        AppTheme.CardPanel card = new AppTheme.CardPanel();

        AppTheme.styleTable(questionTable);
        questionTable.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);

        TableColumn idCol = questionTable.getColumnModel().getColumn(0);
        idCol.setPreferredWidth(64);
        idCol.setMaxWidth(84);

        TableColumn previewCol = questionTable.getColumnModel().getColumn(1);
        previewCol.setPreferredWidth(380);

        TableColumn correctCol = questionTable.getColumnModel().getColumn(2);
        correctCol.setPreferredWidth(76);
        correctCol.setMaxWidth(92);

        DefaultTableCellRenderer centerRenderer = new DefaultTableCellRenderer();
        centerRenderer.setHorizontalAlignment(JLabel.CENTER);
        correctCol.setCellRenderer(centerRenderer);

        TableColumn editCol = questionTable.getColumnModel().getColumn(3);
        editCol.setPreferredWidth(84);
        editCol.setMaxWidth(96);
        editCol.setCellRenderer(new ButtonRenderer("Edit", false));
        editCol.setCellEditor(new ButtonEditor("Edit", false));

        TableColumn deleteCol = questionTable.getColumnModel().getColumn(4);
        deleteCol.setPreferredWidth(92);
        deleteCol.setMaxWidth(104);
        deleteCol.setCellRenderer(new ButtonRenderer("Delete", true));
        deleteCol.setCellEditor(new ButtonEditor("Delete", true));

        JScrollPane scroll = new JScrollPane(questionTable);
        AppTheme.styleScrollPane(scroll);
        scroll.setPreferredSize(new Dimension(400, 170));
        scroll.setMinimumSize(new Dimension(200, 140));

        JPanel emptyState = new JPanel(new BorderLayout());
        emptyState.setBackground(AppTheme.CARD);
        emptyState.setBorder(AppTheme.padding(AppTheme.SPACE_LG));
        JLabel emptyLabel = AppTheme.muted("The question bank is empty. Add your first question above.");
        emptyState.add(emptyLabel, BorderLayout.NORTH);

        tableCardHolder.setOpaque(false);
        tableCardHolder.add(scroll, CARD_TABLE);
        tableCardHolder.add(emptyState, CARD_EMPTY);

        card.body().add(tableCardHolder, BorderLayout.CENTER);
        return card;
    }

    private static JPanel labeledField(String caption, Component field) {
        JPanel panel = new JPanel(new BorderLayout(0, AppTheme.SPACE_XS));
        panel.setOpaque(false);
        panel.add(AppTheme.fieldLabel(caption), BorderLayout.NORTH);
        panel.add(field, BorderLayout.CENTER);
        return panel;
    }

    private void wireEvents() {
        newCodeButton.addActionListener(e -> onNewCode());
        clearButton.addActionListener(e -> onClear());
        saveButton.addActionListener(e -> onSaveQuestion());

        titleField.addActionListener(e -> commitTitle());
        titleField.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                commitTitle();
            }
        });
        titleField.getDocument().addDocumentListener(new SimpleDocumentListener(this::commitTitleQuietly));

        durationField.addActionListener(e -> commitDuration());
        durationField.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                commitDuration();
            }
        });
        durationField.getDocument().addDocumentListener(new SimpleDocumentListener(this::commitDurationQuietly));
    }

    private void onNewCode() {
        if (quizManager.isQuizRunning()) {
            refreshFromManager();
            return;
        }
        String code = accessManager.generateNewAccessCode();
        accessCodeField.setText(code);
        setStatusMessage("New access code: " + code, false);
    }

    private void commitTitleQuietly() {
        if (syncingSettings || quizManager.isQuizRunning()) {
            return;
        }
        String text = titleField.getText();
        try {
            quizManager.setTitle(text);
            titleField.setErrorState(false);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            titleField.setErrorState(true);
        }
    }

    private void commitTitle() {
        if (syncingSettings || quizManager.isQuizRunning()) {
            return;
        }
        try {
            quizManager.setTitle(titleField.getText());
            titleField.setErrorState(false);
        } catch (IllegalArgumentException ex) {
            titleField.setErrorState(true);
            setStatusMessage(ex.getMessage(), true);
        } catch (IllegalStateException ex) {
            refreshFromManager();
        }
    }

    private void commitDurationQuietly() {
        if (syncingSettings || quizManager.isQuizRunning()) {
            return;
        }
        try {
            int minutes = Integer.parseInt(durationField.getText().trim());
            quizManager.setDurationMinutes(minutes);
            durationField.setErrorState(false);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            durationField.setErrorState(true);
        }
    }

    private void commitDuration() {
        if (syncingSettings || quizManager.isQuizRunning()) {
            return;
        }
        try {
            int minutes = Integer.parseInt(durationField.getText().trim());
            quizManager.setDurationMinutes(minutes);
            durationField.setErrorState(false);
        } catch (NumberFormatException ex) {
            durationField.setErrorState(true);
            setStatusMessage("Duration must be a number between 1 and "
                    + QuizManager.MAX_DURATION_MINUTES + ".", true);
        } catch (IllegalArgumentException ex) {
            durationField.setErrorState(true);
            setStatusMessage(ex.getMessage(), true);
        } catch (IllegalStateException ex) {
            refreshFromManager();
        }
    }

    private void onClear() {
        clearEditorFields();
        setStatusMessage("", false);
        refreshFromManager();
    }

    private void onSaveQuestion() {
        if (quizManager.isQuizRunning()) {
            refreshFromManager();
            return;
        }

        clearFieldErrors();
        String qText = questionArea.getText();
        List<String> options = new ArrayList<>(Question.OPTION_COUNT);
        for (AppTheme.RoundedTextField field : optionFields) {
            options.add(field.getText());
        }

        boolean missingText = qText == null || qText.trim().isEmpty();
        boolean missingOption = false;
        for (int i = 0; i < Question.OPTION_COUNT; i++) {
            if (options.get(i) == null || options.get(i).trim().isEmpty()) {
                optionFields[i].setErrorState(true);
                missingOption = true;
            }
        }
        if (missingText) {
            setQuestionAreaError(true);
        }
        if (missingText || missingOption) {
            setStatusMessage("Question text and all four options are required.", true);
            return;
        }

        boolean hasDelimiter = qText.contains(Protocol.DELIMITER);
        if (hasDelimiter) {
            setQuestionAreaError(true);
        }
        for (int i = 0; i < Question.OPTION_COUNT; i++) {
            if (options.get(i).contains(Protocol.DELIMITER)) {
                optionFields[i].setErrorState(true);
                hasDelimiter = true;
            }
        }
        if (hasDelimiter) {
            setStatusMessage("The | character is not allowed.", true);
            return;
        }

        int correctIndex = getSelectedCorrectIndex();
        if (correctIndex < 0) {
            setStatusMessage("Select the correct option before saving.", true);
            return;
        }

        boolean isUpdate = editingQuestionId != null;
        String id = isUpdate ? editingQuestionId : quizManager.nextQuestionId();
        Question question = new Question(id, qText, options, correctIndex);

        boolean ok = isUpdate ? quizManager.updateQuestion(question) : quizManager.addQuestion(question);
        if (!ok) {
            setStatusMessage(quizManager.isQuizRunning()
                    ? LOCKED_MESSAGE
                    : "Unable to save question " + id + ".", true);
            refreshFromManager();
            return;
        }

        clearEditorFields();
        setStatusMessage(id + (isUpdate ? " updated" : " added"), false);
        refreshFromManager();
    }

    private void startEditRow(int row) {
        if (quizManager.isQuizRunning() || row < 0 || row >= tableModel.getRowCount()) {
            return;
        }
        String questionId = String.valueOf(tableModel.getValueAt(row, 0));
        Question q = quizManager.getQuestion(questionId);
        if (q == null) {
            return;
        }
        editingQuestionId = q.getQuestionId();
        editorModeLabel.setText(("Editing " + editingQuestionId).toUpperCase());
        saveButton.setText("Save changes");
        questionArea.setText(q.getQuestionText());
        List<String> opts = q.getOptions();
        for (int i = 0; i < Question.OPTION_COUNT; i++) {
            optionFields[i].setText(opts.get(i));
        }
        correctRadios[q.getCorrectOptionIndex()].setSelected(true);
        clearFieldErrors();
        setStatusMessage("", false);
        revalidate();
        repaint();
        questionArea.requestFocusInWindow();
    }

    private void deleteRow(int row) {
        if (quizManager.isQuizRunning() || row < 0 || row >= tableModel.getRowCount()) {
            return;
        }
        String questionId = String.valueOf(tableModel.getValueAt(row, 0));
        boolean confirmed = deleteConfirmer.confirm(
                this,
                "Delete " + questionId + "?",
                "This question will be removed from the quiz.",
                "Delete");
        if (!confirmed) {
            return;
        }
        if (quizManager.removeQuestion(questionId)) {
            if (questionId.equals(editingQuestionId)) {
                clearEditorFields();
            }
            setStatusMessage("Question deleted", false);
        }
        refreshFromManager();
    }

    private void clearEditorFields() {
        editingQuestionId = null;
        editorModeLabel.setText("NEW QUESTION");
        saveButton.setText("Add question");
        questionArea.setText("");
        for (AppTheme.RoundedTextField field : optionFields) {
            field.setText("");
        }
        correctGroup.clearSelection();
        clearFieldErrors();
    }

    private void clearFieldErrors() {
        setQuestionAreaError(false);
        for (AppTheme.RoundedTextField field : optionFields) {
            field.setErrorState(false);
        }
    }

    private void setQuestionAreaError(boolean error) {
        Border line = BorderFactory.createLineBorder(error ? AppTheme.ERROR : AppTheme.BORDER, error ? 2 : 1);
        questionScroll.setBorder(line);
    }

    private int getSelectedCorrectIndex() {
        for (int i = 0; i < correctRadios.length; i++) {
            if (correctRadios[i].isSelected()) {
                return i;
            }
        }
        return -1;
    }

    private void setStatusMessage(String message, boolean error) {
        this.lastMessage = message == null ? "" : message;
        this.lastMessageError = error;
        applyValidationDisplay();
    }

    private void applyValidationDisplay() {
        boolean locked = quizManager.isQuizRunning();
        if (locked) {
            lastMessage = "";
            lastMessageError = false;
            validationLabel.setText(LOCKED_MESSAGE);
            validationLabel.setForeground(AppTheme.WARNING);
        } else if (!lastMessage.isEmpty()) {
            validationLabel.setText(lastMessage);
            validationLabel.setForeground(lastMessageError ? AppTheme.ERROR : AppTheme.SUCCESS);
        } else {
            validationLabel.setText(" ");
            validationLabel.setForeground(AppTheme.ERROR);
        }
    }

    /**
     * Refreshes all settings fields, question table rows, and RUNNING lock state from the managers.
     * Marshals onto the Swing EDT automatically if invoked from a background thread.
     */
    public void refreshFromManager() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refreshFromManager);
            return;
        }

        if (questionTable.isEditing() && questionTable.getCellEditor() != null) {
            questionTable.getCellEditor().cancelCellEditing();
        }

        syncingSettings = true;
        try {
            titleField.setText(quizManager.getTitle());
            titleField.setErrorState(false);
            durationField.setText(String.valueOf(quizManager.getDurationMinutes()));
            durationField.setErrorState(false);
            questionCountField.setText(String.valueOf(quizManager.getQuestionCount()));
            accessCodeField.setText(accessManager.getAccessCode());
        } finally {
            syncingSettings = false;
        }

        List<Question> questions = quizManager.getQuestions();
        tableModel.setRowCount(0);
        for (Question q : questions) {
            String letter = String.valueOf((char) ('A' + q.getCorrectOptionIndex()));
            tableModel.addRow(new Object[]{
                    q.getQuestionId(),
                    AppTheme.ellipsis(q.getQuestionText(), 46),
                    letter,
                    "Edit",
                    "Delete"
            });
        }

        tableCardLayout.show(tableCardHolder, questions.isEmpty() ? CARD_EMPTY : CARD_TABLE);

        boolean locked = quizManager.isQuizRunning();
        titleField.setEnabled(!locked);
        durationField.setEnabled(!locked);
        newCodeButton.setEnabled(!locked);
        questionArea.setEnabled(!locked);
        for (int i = 0; i < Question.OPTION_COUNT; i++) {
            optionFields[i].setEnabled(!locked);
            correctRadios[i].setEnabled(!locked);
        }
        clearButton.setEnabled(!locked);
        saveButton.setEnabled(!locked);

        applyValidationDisplay();
        tableCardHolder.revalidate();
        tableCardHolder.repaint();
    }

    // ---- Package/test accessors ----

    public AppTheme.RoundedTextField getTitleField() {
        return titleField;
    }

    public AppTheme.RoundedTextField getDurationField() {
        return durationField;
    }

    public AppTheme.RoundedTextField getQuestionCountField() {
        return questionCountField;
    }

    public AppTheme.RoundedTextField getAccessCodeField() {
        return accessCodeField;
    }

    public JButton getNewCodeButton() {
        return newCodeButton;
    }

    public JTextArea getQuestionArea() {
        return questionArea;
    }

    public AppTheme.RoundedTextField[] getOptionFields() {
        return Arrays.copyOf(optionFields, optionFields.length);
    }

    public JRadioButton[] getCorrectRadios() {
        return Arrays.copyOf(correctRadios, correctRadios.length);
    }

    public JButton getClearButton() {
        return clearButton;
    }

    public JButton getSaveButton() {
        return saveButton;
    }

    public JLabel getValidationLabel() {
        return validationLabel;
    }

    public JTable getQuestionTable() {
        return questionTable;
    }

    /**
     * Triggers row edit directly (equivalent to clicking the Edit button on {@code row}).
     */
    public void editQuestionRow(int row) {
        startEditRow(row);
    }

    /**
     * Triggers row deletion directly (equivalent to clicking the Delete button on {@code row}).
     */
    public void deleteQuestionRow(int row) {
        deleteRow(row);
    }

    private final class ButtonRenderer implements TableCellRenderer {
        private final AppTheme.RoundedButton button;

        private ButtonRenderer(String text, boolean danger) {
            this.button = danger
                    ? AppTheme.RoundedButton.danger(text)
                    : AppTheme.RoundedButton.secondary(text);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table,
                                                       Object value,
                                                       boolean isSelected,
                                                       boolean hasFocus,
                                                       int row,
                                                       int column) {
            button.setEnabled(!quizManager.isQuizRunning());
            return button;
        }
    }

    private final class ButtonEditor extends AbstractCellEditor implements TableCellEditor {
        private final AppTheme.RoundedButton button;
        private int currentRow = -1;

        private ButtonEditor(String text, boolean danger) {
            this.button = danger
                    ? AppTheme.RoundedButton.danger(text)
                    : AppTheme.RoundedButton.secondary(text);
            this.button.addActionListener(e -> {
                int targetRow = currentRow;
                fireEditingStopped();
                if (danger) {
                    deleteRow(targetRow);
                } else {
                    startEditRow(targetRow);
                }
            });
        }

        @Override
        public Component getTableCellEditorComponent(JTable table,
                                                     Object value,
                                                     boolean isSelected,
                                                     int row,
                                                     int column) {
            this.currentRow = row;
            this.button.setEnabled(!quizManager.isQuizRunning());
            return button;
        }

        @Override
        public Object getCellEditorValue() {
            return button.getText();
        }
    }

    private static final class SimpleDocumentListener implements DocumentListener {
        private final Runnable callback;

        private SimpleDocumentListener(Runnable callback) {
            this.callback = callback;
        }

        @Override
        public void insertUpdate(DocumentEvent e) {
            callback.run();
        }

        @Override
        public void removeUpdate(DocumentEvent e) {
            callback.run();
        }

        @Override
        public void changedUpdate(DocumentEvent e) {
            callback.run();
        }
    }

    private static final class LockedHeightCard extends AppTheme.CardPanel {
        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }
    }

    private static final class ScrollableStack extends JPanel implements Scrollable {
        private ScrollableStack(java.awt.LayoutManager layout) {
            super(layout);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return Math.max(32, visibleRect.height - 16);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            Component parent = getParent();
            return parent instanceof JViewport && parent.getHeight() >= getPreferredSize().height;
        }
    }
}
