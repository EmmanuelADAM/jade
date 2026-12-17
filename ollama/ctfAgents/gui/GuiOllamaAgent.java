package ollama.ctfAgents.gui;

import jade.gui.GuiAgent;
import jade.gui.GuiEvent;

import javax.swing.*;
import javax.swing.text.Element;
import javax.swing.text.html.HTMLDocument;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;

/**
 * a simple window for a Jade GuiAgent with two texts areas to display
 * informations
 *
 * @author emmanuel adam & claude
 * @version 1
 */
public class GuiOllamaAgent extends JFrame implements ActionListener {
    /**
     * code associated to the Quit button
     */
    public static final int QUITCODE = -1;
    /**
     * code associated to the "send to lobby" button
     */
    public static final int SENDQUERY = 1;
    /**
     * string associated to the Quit button
     */
    private static final String QUITCMD = "-1";
    /**
     * string associated to the send of an offer to the seller (BUTTON ACTION)
     */
    private static final String SENDQUERYCMD = "1";
    /**
     * code associated to the choice of a model in the combo box (the model name is the 1st parameter of the event)
     */
    public static final int CHANGEMODEL = 2;
    /**
     * string associated to the choice of a model in the combo box
     */
    private static final String CHANGEMODELCMD = "2";
    /**
     * code associated to the choice of a town (the town name is the 1st parameter of the event)
     */
    public static final int CHANGECITY = 3;
    /**
     * string associated to the choice of a town (enter in the town field, or METEO button)
     */
    private static final String CHANGECITYCMD = "3";

    /**
     * nb of windows created
     */
    static int nb = 0;
    /**
     * Low Text area
     */
    public JTextField lowTextArea;
    /**
     * Main area, displays html
     */
    JEditorPane mainPane;
    /**
     * style of the main area
     */
    private static final String STYLE = """
            <style>
            body { font-family: SansSerif; font-size: %dpt; margin: 6px; }
            .log { font-family: Monospaced; font-size: %dpt; color: #555555; }
            pre  { font-family: Monospaced; background-color: #f0f0f0; padding: 4px; }
            code { font-family: Monospaced; color: #a0306a; }
            blockquote { color: #555555; margin-left: 10px; }
            th { background-color: #e8e8e8; }
            </style>""";
    /**
     * font size of the main area (in pt), changed with Ctrl + mouse wheel
     */
    private int fontSize = 11;
    /**
     * min and max font size
     */
    private static final int MIN_FONT = 6, MAX_FONT = 40;
    /**
     * html of the texts already displayed
     */
    private final StringBuilder htmlDone = new StringBuilder();
    /**
     * markdown text being received (answer of the LLM)
     */
    private final StringBuilder markdown = new StringBuilder();
    /**
     * html added since the last refresh : it is only APPENDED to the displayed document
     * (redisplaying the whole document at each line becomes very slow when the text grows)
     */
    private final StringBuilder htmlPending = new StringBuilder();
    /**
     * true if the whole document must be redisplayed (font size changed, markdown being received)
     */
    private boolean fullRefresh = true;
    /**
     * true if a refresh of the main area is already planned
     */
    private boolean refreshPlanned = false;
    /**
     * list of the available LLM models
     */
    JComboBox<String> modelsBox;
    /**
     * town of the user
     */
    JTextField cityField;
    /**
     * animated bar displayed while waiting for the LLM
     */
    JProgressBar waitingBar;
    /**
     * monAgent linked to this frame
     */
    GuiAgent myAgent;
    /**
     * no of the window
     */
    int no;

    /**
     * creates a window and displays it in a free space of the screen
     */
    public GuiOllamaAgent() {
        final int preferedWidth = 500;
        final int preferedHeight = 300;
        no = nb++;

        final Toolkit toolkit = Toolkit.getDefaultToolkit();
        Dimension screenSize = toolkit.getScreenSize();
        int screenWidth = screenSize.width;
        int screenHeight = screenSize.height;
        int x = (no * preferedWidth) % screenWidth;
        int y = (((no * preferedWidth) / screenWidth) * preferedHeight) % screenHeight;

        setBounds(x, y, preferedWidth, preferedHeight);
        buildGui();
        setVisible(true);
    }

    public GuiOllamaAgent(GuiAgent agent) {
        this();
        myAgent = agent;
        setTitle(myAgent.getLocalName());
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
    }

    /**
     * build the gui : a text area in the center of the window, with scroll bars
     */
    private void buildGui() {
        getContentPane().setLayout(new BorderLayout());
        mainPane = new JEditorPane("text/html", "");
        mainPane.setEditable(false);
        JScrollPane jScrollPane = new JScrollPane(mainPane);
        getContentPane().add(BorderLayout.CENTER, jScrollPane);
        addZoom(jScrollPane);
        lowTextArea = new JTextField();
        jScrollPane = new JScrollPane(lowTextArea);
        // bottom : an animated bar (hidden by default) above the text field
        waitingBar = new JProgressBar();
        waitingBar.setIndeterminate(true);
        waitingBar.setStringPainted(true);
        waitingBar.setVisible(false);
        JPanel southPanel = new JPanel(new BorderLayout());
        southPanel.add(BorderLayout.NORTH, waitingBar);
        southPanel.add(BorderLayout.CENTER, jScrollPane);
        getContentPane().add(BorderLayout.SOUTH, southPanel);

        JPanel jpanel = new JPanel();
        jpanel.setLayout(new GridLayout(0, 3));
        // (just add columns to add button, or other thing...
        JButton button = new JButton("--- QUIT ---");
        button.addActionListener(this);
        button.setActionCommand(QUITCMD);
        jpanel.add(button);
        button = new JButton("SEND QUERY");
        button.addActionListener(this);
        button.setActionCommand(SENDQUERYCMD);
        jpanel.add(button);
        modelsBox = new JComboBox<>();
        modelsBox.setActionCommand(CHANGEMODELCMD);
        modelsBox.addActionListener(this);
        jpanel.add(modelsBox);

        // second line : the town of the user (validated by enter or by the METEO button)
        JPanel cityPanel = new JPanel(new BorderLayout());
        cityPanel.add(BorderLayout.WEST, new JLabel(" Ville : "));
        cityField = new JTextField();
        cityField.setActionCommand(CHANGECITYCMD);
        cityField.addActionListener(this);
        cityPanel.add(BorderLayout.CENTER, cityField);
        button = new JButton("MÉTÉO");
        button.addActionListener(this);
        button.setActionCommand(CHANGECITYCMD);
        cityPanel.add(BorderLayout.EAST, button);

        JPanel northPanel = new JPanel(new BorderLayout());
        northPanel.add(BorderLayout.NORTH, jpanel);
        northPanel.add(BorderLayout.SOUTH, cityPanel);
        getContentPane().add(BorderLayout.NORTH, northPanel);
    }

    /**
     * zoom of the main area :
     * Ctrl + mouse wheel enlarges / reduces the font, the wheel alone still scrolls the text ;
     * Ctrl + '+', Ctrl + '-' and Ctrl + '0' (reset) do the same with the keyboard
     * @param scrollPane the scroll pane containing the main area
     */
    private void addZoom(JScrollPane scrollPane) {
        mainPane.addMouseWheelListener(e -> {
            if (e.isControlDown()) {
                // wheel up (negative rotation) : bigger font
                changeFontSize(fontSize - e.getWheelRotation());
                e.consume();
            } else {
                // a listener on the pane hides the wheel from the scroll pane : the event is passed on to it
                scrollPane.dispatchEvent(SwingUtilities.convertMouseEvent(mainPane, e, scrollPane));
            }
        });
        InputMap keys = getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap actions = getRootPane().getActionMap();
        int ctrl = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_ADD, ctrl), "zoomIn");
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_PLUS, ctrl), "zoomIn");
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_EQUALS, ctrl), "zoomIn");
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_SUBTRACT, ctrl), "zoomOut");
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_MINUS, ctrl), "zoomOut");
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_NUMPAD0, ctrl), "zoomReset");
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_0, ctrl), "zoomReset");
        actions.put("zoomIn", new AbstractAction() {
            public void actionPerformed(ActionEvent e) { changeFontSize(fontSize + 1); }
        });
        actions.put("zoomOut", new AbstractAction() {
            public void actionPerformed(ActionEvent e) { changeFontSize(fontSize - 1); }
        });
        actions.put("zoomReset", new AbstractAction() {
            public void actionPerformed(ActionEvent e) { changeFontSize(11); }
        });
    }

    /**
     * change the font size of the main area (and of the input field), then redisplay the texts
     * @param size new size in pt (bounded between MIN_FONT and MAX_FONT)
     */
    public synchronized void changeFontSize(int size) {
        int newSize = Math.max(MIN_FONT, Math.min(MAX_FONT, size));
        if (newSize == fontSize) return;
        fontSize = newSize;
        lowTextArea.setFont(lowTextArea.getFont().deriveFont((float) fontSize + 2));
        fullRefresh = true;
        planRefresh();
    }

    /**
     * fill the combo box with the models, and select one of them (without sending an event to the agent)
     * @param models names of the models
     * @param selected name of the selected model
     */
    public void setModels(String[] models, String selected) {
        modelsBox.removeActionListener(this);
        modelsBox.removeAllItems();
        for (String model : models) modelsBox.addItem(model);
        modelsBox.setSelectedItem(selected);
        modelsBox.addActionListener(this);
    }

    /**
     * display the town of the user (without sending an event to the agent)
     */
    public void setCity(String city) {
        SwingUtilities.invokeLater(() -> cityField.setText(city));
    }

    /**
     * add a string (raw text, not markdown) to the main area
     */
    public synchronized void println(final String chaine) {
        closeMarkdown();
        String html = "<div class=\"log\">" + MarkdownToHtml.escape(chaine).replace("\n", "<br>") + "</div>\n";
        htmlDone.append(html);
        htmlPending.append(html);
        planRefresh();
    }

    /**
     * the markdown text being received is finished : it is converted once for all in html
     */
    private void closeMarkdown() {
        if (!markdown.isEmpty()) {
            htmlDone.append(MarkdownToHtml.convert(markdown.toString()));
            markdown.setLength(0);
            fullRefresh = true; // the markdown displayed until now is replaced by its final version
        }
    }

    /**
     * plan a refresh of the main area in the swing thread
     * (if many texts arrive quickly, only one refresh is done)
     */
    private void planRefresh() {
        if (refreshPlanned) return;
        refreshPlanned = true;
        SwingUtilities.invokeLater(() -> {
            String html;
            boolean full;
            synchronized (this) {
                refreshPlanned = false;
                full = fullRefresh || !markdown.isEmpty();
                fullRefresh = false;
                html = full ? "<html><head>" + STYLE.formatted(fontSize, Math.max(MIN_FONT, fontSize - 1)) + "</head><body>"
                        + htmlDone + MarkdownToHtml.convert(markdown.toString()) + "</body></html>"
                        : htmlPending.toString();
                htmlPending.setLength(0);
            }
            if (!full && !html.isEmpty()) full = !append(html);
            if (full) mainPane.setText(html.startsWith("<html>") ? html : fullHtml());
            mainPane.setCaretPosition(mainPane.getDocument().getLength());
        });
    }

    /**
     * append some html at the end of the body of the displayed document (in the swing thread)
     * @return false if it was not possible (the whole document must then be redisplayed)
     */
    private boolean append(String html) {
        try {
            HTMLDocument doc = (HTMLDocument) mainPane.getDocument();
            Element root = doc.getDefaultRootElement();
            for (int i = 0; i < root.getElementCount(); i++)
                if ("body".equals(root.getElement(i).getName())) {
                    doc.insertBeforeEnd(root.getElement(i), html);
                    return true;
                }
        } catch (Exception e) {
            // document inattendu : on réaffichera tout
        }
        return false;
    }

    /** the whole html document */
    private synchronized String fullHtml() {
        return "<html><head>" + STYLE.formatted(fontSize, Math.max(MIN_FONT, fontSize - 1)) + "</head><body>"
                + htmlDone + MarkdownToHtml.convert(markdown.toString()) + "</body></html>";
    }

    /**
     * display the animated bar with a message (ex. while the model is loading)
     * @param message text displayed on the bar
     */
    public void startWaiting(final String message) {
        SwingUtilities.invokeLater(() -> {
            waitingBar.setString(message);
            waitingBar.setVisible(true);
            revalidate();
        });
    }

    /**
     * hide the animated bar
     */
    public void stopWaiting() {
        SwingUtilities.invokeLater(() -> {
            waitingBar.setVisible(false);
            revalidate();
        });
    }

    /**
     * add a markdown text to the main area, without going to the next line
     * (used to display the answer of a LLM piece by piece, the answer is displayed in html)
     */
    public synchronized void print(final String chaine) {
        markdown.append(chaine);
        htmlPending.setLength(0); // a full refresh will be done
        planRefresh();
    }

    /**
     * add a string to a text area  (main parameter is no more used)
     * @param chaine text to add
     * @param main if true text is added to the main text area, if false, text is set in the small text area
     */
    public void println(final String chaine, final boolean main) {
        if(main)println(chaine);
        else {
            lowTextArea.setText(chaine);
        }
    }

    /**
     * reaction to the button event and communication with the agent
     */
    @Override
    public void actionPerformed(ActionEvent evt) {
        final String source = evt.getActionCommand();
        if (source.equals(QUITCMD) || source.equals(SENDQUERYCMD) ) {
            GuiEvent ev = new GuiEvent(this, Integer.parseInt(source));
            myAgent.postGuiEvent(ev);
        }
        else if (source.equals(CHANGEMODELCMD) && modelsBox.getSelectedItem() != null) {
            GuiEvent ev = new GuiEvent(this, CHANGEMODEL);
            ev.addParameter(modelsBox.getSelectedItem());
            myAgent.postGuiEvent(ev);
        }
        else if (source.equals(CHANGECITYCMD) && !cityField.getText().isBlank()) {
            GuiEvent ev = new GuiEvent(this, CHANGECITY);
            ev.addParameter(cityField.getText().trim());
            myAgent.postGuiEvent(ev);
        }
    }

}
