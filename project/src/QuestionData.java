package client;

/** A question as received by the participant. It never contains the correct answer. */
public class QuestionData {
    public final String id;
    public final String text;
    public final String[] options;

    public QuestionData(String id, String text, String[] options) {
        this.id = id;
        this.text = text;
        this.options = options;
    }
}
