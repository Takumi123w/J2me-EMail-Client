import java.util.Vector;
import javax.microedition.midlet.*;
import javax.microedition.lcdui.*;
import javax.microedition.rms.*;

public class EMailMidlet extends MIDlet implements CommandListener {
    private Display display;
    private EMailCanvas canvas;
    private EMailCanvas inboxCanvas = null;
    private TextBox inputTextBox;
    private int currentCanvasState;
    private int editingField = -1;
    int currentPage = 1;
    private static StringBuffer logBuffer = new StringBuffer();
    public int[] inboxUids = new int[0];
    public String userStr = "";
    public String passStr = "";
    public String toStr = "";
    public String subjectStr = "";
    public String messageStr = "";
    private String lastInboxJson = "";
    private String replyFrom = "", replySubject = "", replyDate = "", replyBody = "";
    private boolean isReply = false;
    private Vector contacts = new Vector();
    private List contactList;
    private TextBox addBox;
    private Command ctUse = new Command("Use", Command.OK, 1);
    private Command ctAdd = new Command("Add", Command.SCREEN, 2);
    private Command ctCancel = new Command("Cancel", Command.BACK, 2);
    private Command ctDel = new Command("Delete", Command.SCREEN, 3);
    private Command ctBack = new Command("Back", Command.BACK, 4);
    private Command ctSave = new Command("Save", Command.OK, 1);
    public boolean useServer = false;
private Form settingsForm;
private ChoiceGroup settingsChoice;
private Command stSave = new Command("Save", Command.OK, 1);
private Command stBack = new Command("Back", Command.BACK, 2);

    public static void log(String msg) {
        String entry = msg + "\n";
        System.out.print(entry);
        logBuffer.append(entry);
    }
    
private void loadContacts() {
    contacts.removeAllElements();
    try {
        RecordStore rs = RecordStore.openRecordStore("EMailContacts", false);
        if (rs.getNumRecords() > 0) {
            String s = new String(rs.getRecord(1), "UTF-8");
            int p = 0;
            while (p < s.length()) {
                int e = s.indexOf('\n', p);
                if (e == -1) e = s.length();
                if (e > p) contacts.addElement(s.substring(p, e));
                p = e + 1;
            }
        }
        rs.closeRecordStore();
    } catch (Exception e) {}
}

private void loadSettings() {
    try {
        RecordStore rs = RecordStore.openRecordStore("EMailSettings", false);
        if (rs.getNumRecords() > 0) useServer = rs.getRecord(1)[0] == 1;
        rs.closeRecordStore();
    } catch (Exception e) {}
    ApiClient.useServer = useServer;
}

private void saveSettings() {
    try {
        try { RecordStore.deleteRecordStore("EMailSettings"); } catch (Exception e) {}
        RecordStore rs = RecordStore.openRecordStore("EMailSettings", true);
        byte[] d = new byte[] { (byte) (useServer ? 1 : 0) };
        rs.addRecord(d, 0, 1);
        rs.closeRecordStore();
    } catch (Exception e) {
        log("Settings save error: " + e.toString());
    }
    ApiClient.useServer = useServer;
}

void showSettings() {
    settingsForm = new Form("Settings");
    settingsChoice = new ChoiceGroup("Connection", Choice.MULTIPLE);
    settingsChoice.append("Use server", null);
    settingsChoice.setSelectedIndex(0, useServer);
    settingsForm.append(settingsChoice);
    settingsForm.addCommand(stSave);
    settingsForm.addCommand(stBack);
    settingsForm.setCommandListener(this);
    display.setCurrent(settingsForm);
}

private void saveContacts() {
    try {
        try { RecordStore.deleteRecordStore("EMailContacts"); } catch (Exception e) {}
        RecordStore rs = RecordStore.openRecordStore("EMailContacts", true);
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < contacts.size(); i++) sb.append((String) contacts.elementAt(i)).append('\n');
        byte[] d = sb.toString().getBytes("UTF-8");
        rs.addRecord(d, 0, d.length);
        rs.closeRecordStore();
    } catch (Exception e) {
        log("Contacts save error: " + e.toString());
    }
}

void addContact(String email) {
    email = email.trim();
    if (email.length() == 0) return;
    loadContacts();
    for (int i = 0; i < contacts.size(); i++) {
        if (((String) contacts.elementAt(i)).equalsIgnoreCase(email)) return;
    }
    contacts.addElement(email);
    saveContacts();
}

void showContacts() {
    loadContacts();
    contactList = new List("Contacts", List.IMPLICIT);
    for (int i = 0; i < contacts.size(); i++) contactList.append((String) contacts.elementAt(i), null);
    contactList.setSelectCommand(ctUse);
    contactList.addCommand(ctAdd);
    contactList.addCommand(ctDel);
    contactList.addCommand(ctBack);
    contactList.setCommandListener(this);
    display.setCurrent(contactList);
}

    public void startApp() {
        loadSettings();
        loadCredentials();
        display = Display.getDisplay(this);
        showLoginScreen();
        new Thread(new Runnable() {
            public void run() { ApiClient.ping(); }
        }).start();
    }

    public void pauseApp() {}
    public void destroyApp(boolean unconditional) {}

    private void loadCredentials() {
        try {
            RecordStore rs = RecordStore.openRecordStore("EMailPrefs", false);
            if (rs.getNumRecords() > 0) {
                byte[] data = rs.getRecord(1);
                String saved = new String(data, "UTF-8");
                int idx = saved.indexOf('|');
                if (idx != -1) {
                    userStr = saved.substring(0, idx);
                    passStr = saved.substring(idx + 1);
                }
            }
            rs.closeRecordStore();
        } catch (Exception e) {
            log("No saved credentials found.");
        }
    }
    
private String cleanBody(String text) {
    StringBuffer sb = new StringBuffer();
    int i = 0;
    while (i < text.length()) {
        char c = text.charAt(i);
        if (i + 1 < text.length() && c == '\\' && text.charAt(i + 1) == 'r') {
            i += 2;
                } else if (i + 1 < text.length() && c == '\\' && text.charAt(i + 1) == 'n') {
                    if (sb.length() == 0 || sb.charAt(sb.length() - 1) != '\n') {
                        sb.append('\n');
                    }
                    i += 2;
                } else if (i + 1 < text.length() && c == '\\' && text.charAt(i + 1) == '/') {
                    sb.append('/');
                    i += 2;
                } else if (i + 5 < text.length() && c == '\\' && text.charAt(i + 1) == 'u') {
                    try {
                        sb.append((char) Integer.parseInt(text.substring(i + 2, i + 6), 16));
                        i += 6;
                    } catch (Exception e) {
                        sb.append(c);
                        i++;
                    }
                } else if (c == '\n' || c == '\r') {
            if (c == '\n' && (sb.length() == 0 || sb.charAt(sb.length() - 1) != '\n')) {
                sb.append('\n');
            }
            i++;
        } else {
            sb.append(c);
            i++;
        }
    }
    return sb.toString();
}

    private void saveCredentials() {
        try {
            RecordStore rs = RecordStore.openRecordStore("EMailPrefs", true);
            byte[] data = (userStr + "|" + passStr).getBytes("UTF-8");
            if (rs.getNumRecords() == 0) {
                rs.addRecord(data, 0, data.length);
            } else {
                rs.setRecord(1, data, 0, data.length);
            }
            rs.closeRecordStore();
            log("Credentials saved to RMS.");
        } catch (Exception e) {
            log("RMS Save Error: " + e.toString());
        }
    }

    private void showLoginScreen() {
        canvas = new EMailCanvas(this, EMailCanvas.STATE_LOGIN);
        display.setCurrent(canvas);
    }

    public void openTextInput(int state, int fieldIndex) {
        currentCanvasState = state;
        editingField = fieldIndex;
        String title = "";
        String val = "";
        int constraints = TextField.ANY;

        if (state == EMailCanvas.STATE_LOGIN) {
            if (fieldIndex == 0) { title = "Email"; val = userStr; constraints = TextField.EMAILADDR; }
            else if (fieldIndex == 1) { title = "App Pass"; val = passStr; constraints = TextField.ANY; }
        } else if (state == EMailCanvas.STATE_COMPOSE) {
            if (fieldIndex == 0) { title = "To"; val = toStr; constraints = TextField.EMAILADDR; }
            else if (fieldIndex == 1) { title = "Subject"; val = subjectStr; constraints = TextField.ANY; }
            else if (fieldIndex == 2) { title = "Message"; val = messageStr; constraints = TextField.ANY; }
        }

        inputTextBox = new TextBox(title, val, 256, constraints);
        inputTextBox.addCommand(new Command("Save", Command.OK, 1));
        inputTextBox.addCommand(new Command("Cancel", Command.BACK, 2));
        inputTextBox.setCommandListener(this);
        display.setCurrent(inputTextBox);
    }
    
void toggleServer() {
    useServer = !useServer;
    saveSettings();
}

    public void commandAction(Command c, Displayable d) {
        if (d == contactList) {
            int sel = contactList.getSelectedIndex();
            if (c == ctUse && sel >= 0) {
                toStr = (String) contacts.elementAt(sel);
                showComposeScreen();
            } else if (c == ctAdd) {
                addBox = new TextBox("New contact", "", 100, TextField.EMAILADDR);
                addBox.addCommand(ctSave);
                addBox.addCommand(ctCancel);
                addBox.setCommandListener(this);
                display.setCurrent(addBox);
            } else if (c == ctDel && sel >= 0) {
                contacts.removeElementAt(sel);
                saveContacts();
                showContacts();
            } else if (c == ctBack) {
                showComposeScreen();
            }
            return;
        }

        if (d == addBox) {
            if (c == ctSave) addContact(addBox.getString());
            showContacts();
            return;
        }

        if (d == inputTextBox) {
            if (c.getLabel().equals("Save")) {
                String text = inputTextBox.getString();
                if (currentCanvasState == EMailCanvas.STATE_LOGIN) {
                    if (editingField == 0) userStr = text;
                    else if (editingField == 1) passStr = text;
                } else if (currentCanvasState == EMailCanvas.STATE_COMPOSE) {
                    if (editingField == 0) toStr = text;
                    else if (editingField == 1) subjectStr = text;
                    else if (editingField == 2) messageStr = text;
                }
            } else if (c.getLabel().equals("Open")) {
                String text = inputTextBox.getString();
                try {
                    int uid = Integer.parseInt(text.trim());
                    openEmailAction(uid);
                    return;
                } catch (Exception e) {
                    log("Invalid UID.");
                }
            }

            if (currentCanvasState == EMailCanvas.STATE_LOGIN) {
                showLoginScreen();
            } else if (currentCanvasState == EMailCanvas.STATE_COMPOSE) {
                showComposeScreen();
            } else {
                showInboxScreen();
            }
        }
    }

    public void handleCanvasCommand(Command c, int state) {
        if (state == EMailCanvas.STATE_LOGIN) {
            String label = c.getLabel();
            if (label.equals("Login") || (label.equals("Select") && canvas.getFocusedField() == 2)) {
                log("Login button clicked.");
                saveCredentials();
                loadInbox(1);
            } else if (label.equals("Select") && canvas.getFocusedField() == 3) {
    toggleServer();
    canvas.repaint();
            } else if (label.equals("Select") && canvas.getFocusedField() < 2) {
                openTextInput(state, canvas.getFocusedField());
            } else if (label.equals("Exit")) {
                notifyDestroyed();
            }
        } else if (state == EMailCanvas.STATE_INBOX) {
            String label = c.getLabel();
            if (label.equals("Open") || label.equals("Select")) {
                if (canvas.getContent().startsWith("[ Back to Inbox ]")) {
                    if (canvas.getSelectedEmailIndex() == 0) {
                        showInboxScreen();
                    }
                } else {
                    if (canvas.getSelectedEmailIndex() == 0) {
                        log("Compose selected from inbox list.");
                        showComposeScreen();
                    } else if (inboxUids != null && currentPage > 1 && canvas.getSelectedEmailIndex() == inboxUids.length + 1) {
                        log("Previous page selected.");
                        loadInbox(currentPage - 1);
                    } else if (inboxUids != null && canvas.getSelectedEmailIndex() == inboxUids.length + (currentPage > 1 ? 2 : 1)) {
                        log("Next page selected.");
                        loadInbox(currentPage + 1);
                    } else {
                        int selectedUid = canvas.getSelectedUid();
                        if (selectedUid != -1) {
                            log("Opening UID: " + selectedUid);
                            openEmailAction(selectedUid);
                        } else {
                            log("No email selected.");
                        }
                    }
                }
            } else if (label.equals("Add Contact")) {
                addContact(replyFrom);
                display.setCurrent(new Alert("Contacts", "Saved: " + replyFrom, null, AlertType.INFO), canvas);
            } else if (label.equals("Refresh")) {
                log("Refreshing inbox.");
                loadInbox(currentPage);
            } else if (label.equals("Reply")) {
                startReply();
            } else if (label.equals("Back")) {
                showInboxScreen();
            } else if (label.equals("Logout")) {
                log("Back/Logout clicked.");
                showLoginScreen();
            }
        } else if (state == EMailCanvas.STATE_COMPOSE) {
            String label = c.getLabel();
            if (label.equals("Send")) {
                log("Send email button clicked.");
                sendEmailAction();
            } else if (label.equals("Contacts")) {
                showContacts();
            } else if (label.equals("Select")) {
                openTextInput(state, canvas.getFocusedField());
            } else if (label.equals("Back")) {
                isReply = false;
                showInboxScreen();
            }
        }else if (state == EMailCanvas.STATE_LOGS) {
            String label = c.getLabel();
            if (label.equals("Back")) {
                showLoginScreen();
            } else if (label.equals("Clear Logs")) {
                logBuffer.setLength(0);
                log("Logs cleared.");
                showLogScreen();
            }
        }
    }

void loadInbox(final int page) {
    currentPage = page;
    log("Fetching inbox for page " + page);
    
    canvas = new EMailCanvas(this, EMailCanvas.STATE_INBOX);
    canvas.setContent("Loading inbox...");
    display.setCurrent(canvas);
    
    new Thread(new Runnable() {
        public void run() {
            ApiClient.ping();
            ApiClient.ping();
            long t0 = System.currentTimeMillis();
            String json = ApiClient.fetch(userStr, passStr, currentPage, 10);
            lastInboxJson = json;
            
            if (json != null && json.indexOf("\"status\":\"success\"") != -1) {
                long t1 = System.currentTimeMillis();
                canvas.setContent(formatInboxJson(json));
                log("Inbox parsed in " + (System.currentTimeMillis() - t1) + " ms, total " + (System.currentTimeMillis() - t0) + " ms");
            } else {
                canvas.setContent("Failed to load inbox.");
                log("Failed to load inbox or received error response.");
            }
        }
    }).start();
}

    void showInboxScreen() {
        log("Returning to inbox.");
        canvas = new EMailCanvas(this, EMailCanvas.STATE_INBOX);
        if (lastInboxJson != null && lastInboxJson.length() > 0) {
            canvas.setContent(formatInboxJson(lastInboxJson));
            log("Inbox restored from cache.");
        } else {
            loadInbox(currentPage);
            return;
        }
        display.setCurrent(canvas);
    }

void openEmailAction(final int uid) {
    log("Fetching email UID: " + uid);
    
    canvas = new EMailCanvas(this, EMailCanvas.STATE_INBOX);
    canvas.setContent("Loading email...");
    inboxCanvas = canvas;
    display.setCurrent(canvas);
    
    new Thread(new Runnable() {
        public void run() {
            String json = ApiClient.fetchEmailByUid(userStr, passStr, uid);
            
if (json != null && json.indexOf("\"status\":\"success\"") != -1) {
    markSeenCache(uid);
    canvas.setContent(formatSingleEmailJson(json));
                log("Email loaded successfully.");
            } else {
                canvas.setContent("[ Back to Inbox ]\nFailed to load email or message not found.");
                log("Failed to load email.");
            }
        }
    }).start();
}

private String formatInboxJson(String json) {
    Vector uidList = new Vector();
    StringBuffer sb = new StringBuffer("Inbox (Page " + currentPage + "):\n");
    sb.append("[ + Send New Email ]\n");
    int idx = 0;
    while (true) {
        int uidIdx = json.indexOf("\"uid\":", idx);
        if (uidIdx == -1) break;
        int fromIdx = json.indexOf("\"from\":\"", uidIdx);
        int subjIdx = json.indexOf("\"subject\":", fromIdx);
        int dateIdx = json.indexOf("\"date\":\"", subjIdx);
        
        if (fromIdx != -1 && dateIdx != -1) {
            int fromEnd = json.indexOf("\"", fromIdx + 8);
            int dateEnd = json.indexOf("\"", dateIdx + 8);
            
            String uidStr = json.substring(uidIdx + 6, json.indexOf(",", uidIdx)).trim();
            String from = json.substring(fromIdx + 8, fromEnd);
            String date = json.substring(dateIdx + 8, dateEnd);
            
            String subject = "";
            if (subjIdx != -1 && subjIdx < dateIdx) {
                if (json.charAt(subjIdx + 10) == '"') {
                    int subjEnd = json.indexOf("\"", subjIdx + 11);
                    if (subjEnd != -1 && subjEnd < dateIdx) {
                        subject = json.substring(subjIdx + 11, subjEnd);
                    }
                }
            }
            
            uidList.addElement(new Integer(Integer.parseInt(uidStr)));
int seenIdx = json.indexOf("\"seen\":", uidIdx);
boolean unread = seenIdx != -1 && seenIdx < fromIdx && json.charAt(seenIdx + 7) == '0';
sb.append("#").append(uidStr).append(unread ? "*" : "").append(": ").append(from).append("\n  Subj: ").append(subject.length() > 0 ? subject : "(No Subject)").append("\n  ").append(date).append("\n");
        }
        idx = dateIdx + 1;
    }
    inboxUids = new int[uidList.size()];
    for (int i = 0; i < uidList.size(); i++) {
        inboxUids[i] = ((Integer) uidList.elementAt(i)).intValue();
    }
    if (currentPage > 1) {
        sb.append("[ Previous Page ]\n");
    }
    sb.append("[ Next Page ]\n");
    return sb.toString();
}

private void markSeenCache(int uid) {
    if (lastInboxJson == null) return;
    String a = "\"uid\":" + uid + ",\"seen\":0";
    int i = lastInboxJson.indexOf(a);
    if (i < 0) return;
    lastInboxJson = lastInboxJson.substring(0, i) + "\"uid\":" + uid + ",\"seen\":1"
            + lastInboxJson.substring(i + a.length());
}

private String formatSingleEmailJson(String json) {
    StringBuffer sb = new StringBuffer("[ Back to Inbox ]\n");
    int fromIdx = json.indexOf("\"from\":\"");
    int subjIdx = json.indexOf("\"subject\":");
    int dateIdx = json.indexOf("\"date\":\"");
    int bodyIdx = json.indexOf("\"body\":\"");

    String from = fromIdx != -1 ? json.substring(fromIdx + 8, json.indexOf("\"", fromIdx + 8)) : "";
    
    String subject = "";
    if (subjIdx != -1) {
        int valStart = json.indexOf(':', subjIdx) + 1;
        while (valStart < json.length() && (json.charAt(valStart) == ' ' || json.charAt(valStart) == '\t')) valStart++;
        if (valStart < json.length() && json.charAt(valStart) == '"') {
            int subjEnd = json.indexOf('"', valStart + 1);
            if (subjEnd != -1) {
                subject = json.substring(valStart + 1, subjEnd);
            }
        } else {
            subject = "(No Subject)";
        }
    }

    String date = dateIdx != -1 ? json.substring(dateIdx + 8, json.indexOf("\"", dateIdx + 8)) : "";
    
    sb.append("From: ").append(from).append("\n");
    sb.append("Subject: ").append(subject).append("\n");
    sb.append("Date: ").append(date).append("\n\n");
    replyFrom = from;
    replySubject = subject;
    replyDate = date;
    
if (bodyIdx != -1) {
        int bodyEnd = bodyIdx + 8;
        while (bodyEnd < json.length()) {
            char ch = json.charAt(bodyEnd);
            if (ch == '\\') { bodyEnd += 2; continue; }
            if (ch == '"') break;
            bodyEnd++;
        }
        if (bodyEnd > json.length()) bodyEnd = json.length();
        String body = json.substring(bodyIdx + 8, bodyEnd);
        String cleaned = cleanBody(body);
        replyBody = cleaned;
        log("[Email Body]\n" + cleaned);
        sb.append("Body:\n").append(wrapBody(addReplySeparator(cleaned)));
    }
    return sb.toString();
}

void startReply() {
    toStr = replyFrom;
    subjectStr = replySubject.startsWith("Re:") ? replySubject : "Re: " + replySubject;
    messageStr = "";
    isReply = true;
    showComposeScreen();
}

private String buildQuote() {
    String b = replyBody;
    if (b.length() > 400) b = b.substring(0, 400) + "...";
    StringBuffer q = new StringBuffer("\n\n" + replyDate + " " + replyFrom + " wrote:\n");
    int s = 0, n = b.length();
    while (s <= n) {
        int e = b.indexOf('\n', s);
        if (e == -1) e = n;
        q.append("> ").append(b.substring(s, e)).append("\n");
        s = e + 1;
    }
    return q.toString();
}

private String collapseNewlines(String text) {
    StringBuffer result = new StringBuffer();
    int start = 0;
    int n = text.length();
    while (start <= n) {
        int nl = text.indexOf('\n', start);
        String line;
        if (nl == -1) {
            line = text.substring(start);
            start = n + 1;
        } else {
            line = text.substring(start, nl);
            start = nl + 1;
        }
        line = trimLine(line);
        if (line.length() > 0) {
            if (result.length() > 0) {
                result.append('\n');
            }
            result.append(line);
        }
    }
    return result.toString();
}

private String trimLine(String line) {
    int s = 0;
    int e = line.length();
    while (s < e && (line.charAt(s) == ' ' || line.charAt(s) == '\t')) {
        s++;
    }
    while (e > s && (line.charAt(e - 1) == ' ' || line.charAt(e - 1) == '\t')) {
        e--;
    }
    return line.substring(s, e);
}

private String addReplySeparator(String text) {
    StringBuffer out = new StringBuffer();
    int start = 0, n = text.length();
    boolean done = false;
    while (start <= n) {
        int nl = text.indexOf('\n', start);
        String line;
        if (nl == -1) { line = text.substring(start); start = n + 1; }
        else { line = text.substring(start, nl); start = nl + 1; }

        String t = line.trim();
        if (!done && (t.endsWith("menulis:") || t.endsWith("wrote:"))) {
            if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
            out.append("--------------------\n");
            done = true;
        }
        out.append(line);
        if (start <= n) out.append('\n');
    }
    return out.toString();
}

private String wrapBody(String text) {
    StringBuffer out = new StringBuffer();
    int start = 0, n = text.length();
    while (start <= n) {
        int nl = text.indexOf('\n', start);
        String line;
        if (nl == -1) { line = text.substring(start); start = n + 1; }
        else { line = text.substring(start, nl); start = nl + 1; }

        int depth = 0, p = 0;
        while (p < line.length() && (line.charAt(p) == '>' || (line.charAt(p) == ' ' && p > 0 && line.charAt(p - 1) == '>'))) {
            if (line.charAt(p) == '>') depth++;
            p++;
        }
        String prefix = "";
        for (int d = 0; d < depth; d++) prefix += ">";
        String rest = line.substring(p);

        if (depth == 0) {
            out.append(wrapText(rest));
            if (rest.length() == 0) out.append("\n");
        } else if (rest.length() == 0) {
            out.append(prefix).append("\n");
        } else {
            String w = wrapText(rest, depth * 4);
            int s = 0;
            while (s < w.length()) {
                int e = w.indexOf('\n', s);
                if (e == -1) e = w.length();
                out.append(prefix).append(w.substring(s, e)).append("\n");
                s = e + 1;
            }
        }
    }
    return out.toString();
}

private String wrapText(String text) { return wrapText(text, 0); }

private String wrapText(String text, int reserve) {
    int screenWidth = (canvas != null) ? canvas.getWidth() : 240;
    int maxLineWidth = screenWidth - 20 - reserve;
    Font font = Font.getDefaultFont();
    
    StringBuffer wrapped = new StringBuffer();
    int i = 0;
    int n = text.length();
    
    while (i < n) {
        int j = i;
        int lastSpace = -1;
        
        while (j < n) {
            char c = text.charAt(j);
            if (c == '\n') {
                wrapped.append(text.substring(i, j)).append("\n");
                i = j + 1;
                break;
            }
            
            if (c == ' ') {
                lastSpace = j;
            }
            
            int w = font.stringWidth(text.substring(i, j + 1));
            if (w > maxLineWidth) {
                if (lastSpace > i) {
                    wrapped.append(text.substring(i, lastSpace)).append("\n");
                    i = lastSpace + 1;
                } else {
                    wrapped.append(text.substring(i, j)).append("\n");
                    i = j;
                }
                break;
            }
            j++;
        }
        
        if (j >= n) {
            wrapped.append(text.substring(i, n)).append("\n");
            break;
        }
    }
    return wrapped.toString();
}

    void showComposeScreen() {
        canvas = new EMailCanvas(this, EMailCanvas.STATE_COMPOSE);
        display.setCurrent(canvas);
    }

private void sendEmailAction() {
    log("Sending email to " + toStr);
    
    final String sentTo = toStr;
    canvas = new EMailCanvas(this, EMailCanvas.STATE_INBOX);
    canvas.setContent("Sending email...");
    display.setCurrent(canvas);
    
    new Thread(new Runnable() {
        public void run() {
            String msg = isReply ? messageStr + buildQuote() : messageStr;
            String res = ApiClient.sendEmail(userStr, passStr, toStr, subjectStr, msg);
            if (res != null && res.indexOf("success") != -1) {
                isReply = false;
                log("Email sent successfully.");
                toStr = "";
                subjectStr = "";
                messageStr = "";
                canvas.setContent("Email sent to:\n" + sentTo);
                canvas.startSendAnim();
                try { Thread.sleep(2000); } catch (Exception e) {}
                canvas.stopAnim();
                loadInbox(currentPage);
            } else {
                log("Failed to send email.");
                canvas.setContent("[ Back to Inbox ]\nFailed to send email.");
            }
        }
    }).start();
}

    private void showLogScreen() {
        canvas = new EMailCanvas(this, EMailCanvas.STATE_LOGS);
        canvas.setContent(logBuffer.toString());
        display.setCurrent(canvas);
    }
}

class EMailCanvas extends Canvas implements CommandListener {
    public static final int STATE_LOGIN = 1;
    public static final int STATE_INBOX = 2;
    public static final int STATE_COMPOSE = 3;
    public static final int STATE_LOGS = 4;
    private Command cmdLogin, cmdCompose, cmdSend, cmdBack, cmdViewLogs, cmdClearLogs, cmdExit, cmdOpen, cmdSelect, cmdReply, cmdContacts, cmdAddContact, cmdRefresh;
    private int selectedEmailIndex = 0;
    private EMailMidlet midlet;
    private int state;
    private String content = "";
    private int focusedField = 0;
    private int scrollOffset = 0;
    private int pointerStartY = 0;
    private int lastPointerY = 0;
    private boolean isDragging = false;
    private Image sendImg1, sendImg2;
    private volatile boolean animating = false;
    private int animFrame = 0;
    
public void startSendAnim() {
    try {
        if (sendImg1 == null) sendImg1 = Image.createImage("/send1.png");
        if (sendImg2 == null) sendImg2 = Image.createImage("/send2.png");
    } catch (Exception e) {
        EMailMidlet.log("Anim image error: " + e.toString());
        return;
    }
    animating = true;
    new Thread(new Runnable() {
        public void run() {
            while (animating) {
                animFrame = 1 - animFrame;
                repaint();
                try { Thread.sleep(400); } catch (Exception e) {}
            }
        }
    }).start();
}

public void stopAnim() {
    animating = false;
}

private int loginContentH = 0;

    public EMailCanvas(EMailMidlet midlet, int state) {
        this.midlet = midlet;
        this.state = state;
        setupCommands();
    }
    
    public int getSelectedEmailIndex() {
    return selectedEmailIndex;
}

public void setContent(String c) {
        animating = false;
        this.content = c;
        this.scrollOffset = 0;
        updateCommands();
        repaint();
    }

    public String getContent() {
        return content;
    }

    private void updateCommands() {
        if (state == STATE_INBOX) {
            removeCommand(cmdSelect);
            removeCommand(cmdBack);
            removeCommand(cmdReply);
            removeCommand(cmdAddContact);
            if (content.startsWith("[ Back to Inbox ]")) {
                cmdSelect = new Command("Select", Command.OK, 1);
                cmdReply = new Command("Reply", Command.SCREEN, 2);
                cmdBack = new Command("Back", Command.BACK, 3);
                if (content.indexOf("\nFrom: ") != -1) {
                    addCommand(cmdReply);
                    cmdAddContact = new Command("Add Contact", Command.SCREEN, 4);
                    addCommand(cmdAddContact);
                }
            } else {
                cmdSelect = new Command("Select", Command.OK, 1);
                cmdBack = new Command("Logout", Command.BACK, 3);
                if (content.startsWith("Inbox")) {
                    cmdRefresh = new Command("Refresh", Command.SCREEN, 2);
                    addCommand(cmdRefresh);
                }
            }
            addCommand(cmdSelect);
            addCommand(cmdBack);
        }
    }
    
public int getSelectedUid() {
    if (selectedEmailIndex > 0 && midlet.inboxUids != null && (selectedEmailIndex - 1) < midlet.inboxUids.length) {
        return midlet.inboxUids[selectedEmailIndex - 1];
    }
    return -1;
}

private void setupCommands() {
        if (state == STATE_LOGIN) {
            cmdSelect = new Command("Select", Command.OK, 1);
            cmdExit = new Command("Exit", Command.EXIT, 2);
            addCommand(cmdSelect);
            addCommand(cmdExit);
        } else if (state == STATE_INBOX) {
            cmdSelect = new Command("Select", Command.OK, 1);
            cmdBack = new Command("Logout", Command.BACK, 3);
            addCommand(cmdSelect);
            addCommand(cmdBack);
        } else if (state == STATE_COMPOSE) {
            cmdSend = new Command("Send", Command.SCREEN, 1);
            cmdSelect = new Command("Select", Command.OK, 2);
            cmdBack = new Command("Back", Command.BACK, 3);
            cmdContacts = new Command("Contacts", Command.SCREEN, 4);
            addCommand(cmdContacts);
            addCommand(cmdSend);
            addCommand(cmdSelect);
            addCommand(cmdBack);
        } else if (state == STATE_LOGS) {
            cmdBack = new Command("Back", Command.BACK, 1);
            cmdClearLogs = new Command("Clear Logs", Command.SCREEN, 2);
            addCommand(cmdBack);
            addCommand(cmdClearLogs);
        }
        setCommandListener(this);
    }

private void scrollToSelected() {
        if (!content.startsWith("Inbox")) return;
        int fontHeight = Font.getDefaultFont().getHeight();
        int lineSpacing = fontHeight + 2;
        
        int currentLine = 0;
        int itemIdx = -1;
        int itemStartLine = 0;
        int itemLineCount = 1;

        int startIndex = 0;
        int n = content.length();
        while (startIndex <= n) {
            int nextIndex = content.indexOf('\n', startIndex);
            String line;
            if (nextIndex == -1) {
                line = content.substring(startIndex);
                startIndex = n + 1;
            } else {
                line = content.substring(startIndex, nextIndex);
                startIndex = nextIndex + 1;
            }

            if (currentLine == 1) {
                if (selectedEmailIndex == 0) {
                    itemStartLine = currentLine;
                    itemLineCount = 1;
                    break;
                }
            } else if (line.startsWith("#")) {
                itemIdx++;
                if ((itemIdx + 1) == selectedEmailIndex) {
                    itemStartLine = currentLine;
                    int count = 1;
                    int scanIdx = startIndex;
                    while (scanIdx <= n) {
                        int nextNl = content.indexOf('\n', scanIdx);
                        String nextLine;
                        if (nextNl == -1) {
                            nextLine = content.substring(scanIdx);
                            scanIdx = n + 1;
                        } else {
                            nextLine = content.substring(scanIdx, nextNl);
                            scanIdx = nextNl + 1;
                        }
                        if (nextLine.startsWith("#") || nextLine.startsWith("[ Previous Page ]") || nextLine.startsWith("[ Next Page ]") || nextLine.length() == 0) {
                            break;
                        }
                        count++;
                    }
                    itemLineCount = count;
                    break;
                }
            } else if (line.startsWith("[ Previous Page ]")) {
                int prevPageIndex = (midlet.inboxUids != null ? midlet.inboxUids.length + 1 : 1);
                if (selectedEmailIndex == prevPageIndex) {
                    itemStartLine = currentLine;
                    itemLineCount = 1;
                    break;
                }
            } else if (line.startsWith("[ Next Page ]")) {
                int nextPageIndex = (midlet.inboxUids != null ? midlet.inboxUids.length + (midlet.currentPage > 1 ? 2 : 1) : (midlet.currentPage > 1 ? 2 : 1));
                if (selectedEmailIndex == nextPageIndex) {
                    itemStartLine = currentLine;
                    itemLineCount = 1;
                    break;
                }
            }
            currentLine++;
        }

        int itemTopY = 30 + itemStartLine * lineSpacing;
        int itemBottomY = itemTopY + itemLineCount * lineSpacing;
        
        int viewTop = 24;
        int viewBottom = getHeight();

        if (itemTopY < scrollOffset + viewTop) {
            scrollOffset = Math.max(0, itemTopY - viewTop);
        } else if (itemBottomY > scrollOffset + viewBottom) {
            scrollOffset = Math.min(getMaxScrollOffset(), itemBottomY - viewBottom + 10);
        }
    }

    protected void keyPressed(int keyCode) {
        int action = getGameAction(keyCode);

        if (action == Canvas.UP || keyCode == Canvas.KEY_NUM2 || keyCode == 50 || keyCode == 116 || keyCode == -1) {
            if (state == STATE_LOGIN) {
    if (scrollOffset > 0) scrollOffset = Math.max(0, scrollOffset - 20);
    else if (focusedField > 0) focusedField--;
} else if (state == STATE_COMPOSE && focusedField > 0) {
                focusedField--;
            } else if (state == STATE_INBOX) {
                if (content.startsWith("Inbox")) {
                    if (selectedEmailIndex > 0) {
                        selectedEmailIndex--;
                        scrollToSelected();
                    } else {
                        scrollOffset = Math.max(0, scrollOffset - 20);
                    }
                } else if (content.startsWith("[ Back to Inbox ]")) {
                if (selectedEmailIndex > 0) {
                    selectedEmailIndex--;
                } else {
                    scrollOffset = Math.max(0, scrollOffset - 20);
                }
            } else {
                scrollOffset = Math.max(0, scrollOffset - 20);
            }
        } else if (state == STATE_LOGS) {
            scrollOffset = Math.max(0, scrollOffset - 20);
        }
        repaint();
    } else if (action == Canvas.DOWN || keyCode == Canvas.KEY_NUM8 || keyCode == 56 || keyCode == 98 || keyCode == -2) {
        if (state == STATE_LOGIN) {
    if (focusedField < 3) focusedField++;
    else scrollOffset = Math.min(getMaxScrollOffset(), scrollOffset + 20);
        } else if (state == STATE_COMPOSE && focusedField < 2) {
            focusedField++;
        } else if (state == STATE_INBOX) {
            if (content.startsWith("Inbox")) {
                int maxIndex = (midlet.inboxUids != null ? midlet.inboxUids.length + (midlet.currentPage > 1 ? 2 : 1) : (midlet.currentPage > 1 ? 2 : 1));
                if (selectedEmailIndex < maxIndex) {
                    selectedEmailIndex++;
                    scrollToSelected();
                } else {
                    scrollOffset = Math.min(getMaxScrollOffset(), scrollOffset + 20);
                }
            } else if (content.startsWith("[ Back to Inbox ]")) {
                scrollOffset = Math.min(getMaxScrollOffset(), scrollOffset + 20);
            } else {
                scrollOffset = Math.min(getMaxScrollOffset(), scrollOffset + 20);
            }
        } else if (state == STATE_LOGS) {
            scrollOffset = Math.min(getMaxScrollOffset(), scrollOffset + 20);
        }
        repaint();
    } else if (keyCode == Canvas.KEY_NUM5 || action == Canvas.FIRE || keyCode == -5 || keyCode == 53 || keyCode == 103 || keyCode == -10 || keyCode == 10) {
        if (state == STATE_INBOX) {
            if (content.startsWith("Inbox")) {
                if (selectedEmailIndex == 0) {
                midlet.showComposeScreen();
            } else if (midlet.inboxUids != null && midlet.currentPage > 1 && selectedEmailIndex == midlet.inboxUids.length + 1) {
                midlet.loadInbox(midlet.currentPage - 1);
            } else if (midlet.inboxUids != null && selectedEmailIndex == midlet.inboxUids.length + (midlet.currentPage > 1 ? 2 : 1)) {
                midlet.loadInbox(midlet.currentPage + 1);
            } else {
                    int uid = getSelectedUid();
                    if (uid != -1) {
                        midlet.openEmailAction(uid);
                    }
                }
            } else if (content.startsWith("[ Back to Inbox ]")) {
                if (selectedEmailIndex == 0) {
                    midlet.showInboxScreen();
                }
            }
        } else if (state == STATE_LOGIN && focusedField == 2) {
    midlet.handleCanvasCommand(new Command("Login", Command.SCREEN, 1), STATE_LOGIN);
} else if (state == STATE_LOGIN && focusedField == 3) {
    midlet.toggleServer();
} else {
    midlet.openTextInput(state, focusedField);
}
        repaint();
    }
}

protected void pointerPressed(int x, int y) {
        pointerStartY = y;
        lastPointerY = y;
        isDragging = false;
    }

    protected void pointerDragged(int x, int y) {
        int dy = lastPointerY - y;
        if (Math.abs(y - pointerStartY) > 6) {
            isDragging = true;
        }
        if (isDragging) {
            scrollOffset = Math.max(0, Math.min(getMaxScrollOffset(), scrollOffset + dy));
            lastPointerY = y;
            repaint();
        }
    }

    protected void pointerReleased(int x, int y) {
        if (isDragging) {
            isDragging = false;
            return;
        }
        int pressY = pointerStartY + (state == STATE_LOGIN ? scrollOffset : 0);
        if (state == STATE_LOGIN) {
            if (pressY >= 32 && pressY <= 60) {
                focusedField = 0;
                midlet.openTextInput(state, focusedField);
            } else if (pressY >= 64 && pressY <= 92) {
                focusedField = 1;
                midlet.openTextInput(state, focusedField);
            } else if (pressY >= 95 && pressY <= 123) {
                focusedField = 2;
                midlet.handleCanvasCommand(new Command("Login", Command.SCREEN, 1), STATE_LOGIN);
            } else if (pressY >= 127 && pressY <= 127 + 4 * Font.getDefaultFont().getHeight() + 8) {
    focusedField = 3;
    midlet.toggleServer();
}
        } else if (state == STATE_COMPOSE) {
            if (pressY >= 25 && pressY <= 43) {
                focusedField = 0;
                midlet.openTextInput(state, focusedField);
            } else if (pressY >= 48 && pressY <= 66) {
                focusedField = 1;
                midlet.openTextInput(state, focusedField);
            } else if (pressY >= 71 && pressY <= 111) {
                focusedField = 2;
                midlet.openTextInput(state, focusedField);
            }
        } else if (state == STATE_INBOX) {
            int lineSpacing = Font.getDefaultFont().getHeight() + 2;
            int clickedY = pressY + scrollOffset - 30;
            if (clickedY >= 0) {
                int clickedLine = clickedY / lineSpacing;
                if (content.startsWith("Inbox")) {
                    if (clickedLine == 1) {
                        selectedEmailIndex = 0;
                        midlet.showComposeScreen();
                    } else if (clickedLine >= 2) {
                        int numUids = (midlet.inboxUids != null ? midlet.inboxUids.length : 0);
                        int emailsEndLine = 2 + 3 * numUids;
                        if (clickedLine < emailsEndLine) {
                            int emailIdx = (clickedLine - 2) / 3;
                            if (emailIdx >= 0 && emailIdx < numUids) {
                                selectedEmailIndex = emailIdx + 1;
                                int uid = getSelectedUid();
                                if (uid != -1) {
                                    midlet.openEmailAction(uid);
                                }
                            }
                        } else {
                            if (midlet.currentPage > 1 && clickedLine == emailsEndLine) {
                                midlet.loadInbox(midlet.currentPage - 1);
                            } else if (clickedLine == emailsEndLine + (midlet.currentPage > 1 ? 1 : 0)) {
                                midlet.loadInbox(midlet.currentPage + 1);
                            }
                        }
                    }
                } else if (content.startsWith("[ Back to Inbox ]")) {
                    if (clickedLine == 0) {
                        selectedEmailIndex = 0;
                        midlet.showInboxScreen();
                    }
                }
            }
        } else if (state == STATE_LOGS) {
            scrollOffset = Math.max(0, scrollOffset + 20);
        }
        repaint();
    }

private void drawOutlined(Graphics g, String s, int x, int y, int color) {
    int a = Graphics.TOP | Graphics.LEFT;
    g.setColor(0xA25954);
    g.drawString(s, x - 1, y, a);
    g.drawString(s, x + 1, y, a);
    g.drawString(s, x, y - 1, a);
    g.drawString(s, x, y + 1, a);
    g.setColor(color);
    g.drawString(s, x, y, a);
}

protected void paint(Graphics g) {
    g.setColor(255, 255, 255);
    g.fillRect(0, 0, getWidth(), getHeight());
    g.setColor(0xC94E3F);
    g.fillRect(0, 0, getWidth(), 24);

    int[] gc = {0x5C9BFF, 0xFF5A4A, 0xFFD020, 0x5C9BFF, 0x48D068, 0xFF5A4A};
    String gs = "Google";
    Font tf = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_MEDIUM);
    g.setFont(tf);
    int tx = 10;
    for (int i = 0; i < gs.length(); i++) {
        String ch = gs.substring(i, i + 1);
        drawOutlined(g, ch, tx, 3, gc[i]);
        tx += tf.stringWidth(ch) + 1;
    }
    drawOutlined(g, " Mail", tx, 3, 0xFFFFFF);
    g.setFont(Font.getDefaultFont());

    g.setColor(0, 0, 0);
    g.setClip(0, 24, getWidth(), getHeight() - 24);

    if (state == STATE_LOGIN) {
g.translate(0, -scrollOffset);
g.setClip(0, 24 + scrollOffset, getWidth(), getHeight() - 24);
            if (focusedField == 0) {
        g.setColor(255, 220, 220);
        g.fillRect(6, 32, getWidth() - 12, 28);
        g.setColor(255, 0, 0);
        g.drawRect(6, 32, getWidth() - 12, 28);
        g.setColor(0, 0, 0);
    }
    g.drawString("Email: " + midlet.userStr, 10, 38, Graphics.TOP | Graphics.LEFT);

    if (focusedField == 1) {
        g.setColor(255, 220, 220);
        g.fillRect(6, 64, getWidth() - 12, 28);
        g.setColor(255, 0, 0);
        g.drawRect(6, 64, getWidth() - 12, 28);
        g.setColor(0, 0, 0);
    }
    String maskedPass = "";
    for (int i = 0; i < midlet.passStr.length(); i++) maskedPass += "*";
    g.drawString("App Pass: " + maskedPass, 10, 70, Graphics.TOP | Graphics.LEFT);
    if (focusedField == 2) {
        g.setColor(255, 0, 0);
        g.drawRect(8, 95, getWidth() - 16, 28);
        g.setColor(0, 0, 0);
    } else {
        g.setColor(120, 120, 120);
        g.drawRect(8, 95, getWidth() - 16, 28);
        g.setColor(0, 0, 0);
    }
    int fontHeight = g.getFont().getHeight();
    int textY = 95 + (28 - fontHeight) / 2;
    g.drawString("[ Login ]", getWidth() / 2, textY, Graphics.TOP | Graphics.HCENTER);
    int cy = 128;
int ch = 4 * g.getFont().getHeight() + 8;
if (focusedField == 3) {
    g.setColor(255, 220, 220);
    g.fillRect(6, cy, getWidth() - 12, ch);
    g.setColor(255, 0, 0);
    g.drawRect(6, cy, getWidth() - 12, ch);
    g.setColor(0, 0, 0);
}
g.drawRect(10, cy + 5, 12, 12);
if (midlet.useServer) {
    g.drawLine(12, cy + 11, 15, cy + 14);
    g.drawLine(15, cy + 14, 20, cy + 7);
}
String desc = "Use kumia.my.id instead of direct IMAP/SMTP. Enable if your device failed inbox.";
Font df = g.getFont();
int dlh = df.getHeight();
int dmaxW = getWidth() - 38;
int dy = cy + 4;
int di = 0, dn = desc.length();
while (di < dn) {
    int dj = di, dlast = -1;
    while (dj < dn) {
        if (desc.charAt(dj) == ' ') dlast = dj;
        if (df.stringWidth(desc.substring(di, dj + 1)) > dmaxW) break;
        dj++;
    }
    int de;
    if (dj >= dn) { de = dn; }
    else if (dlast > di) { de = dlast; }
    else { de = dj > di ? dj : di + 1; }
    g.drawString(desc.substring(di, de), 28, dy, Graphics.TOP | Graphics.LEFT);
    dy += dlh;
    di = (de < dn && desc.charAt(de) == ' ') ? de + 1 : de;
}
g.setFont(Font.getDefaultFont());
int ny = cy + ch + 4;
int nlines = drawWrapped(g, "Need 2FA then App Password https://myaccount.google.com/apppasswords", 10, ny, getWidth() - 20, 1000);
loginContentH = ny + nlines * g.getFont().getHeight() + 10;
g.translate(0, scrollOffset);
} else if (state == STATE_COMPOSE) {
            g.drawString("New Email", 10, 5, Graphics.TOP | Graphics.LEFT);
            if (focusedField == 0) { g.setColor(255, 220, 220); g.fillRect(8, 25, getWidth()-16, 18); g.setColor(0,0,255); g.drawRect(8, 25, getWidth()-16, 18); g.setColor(0,0,0); }
            g.drawString("To: " + midlet.toStr, 10, 27, Graphics.TOP | Graphics.LEFT);
            if (focusedField == 1) { g.setColor(255, 220, 220); g.fillRect(8, 48, getWidth()-16, 18); g.setColor(0,0,255); g.drawRect(8, 48, getWidth()-16, 18); g.setColor(0,0,0); }
            g.drawString("Subject: " + midlet.subjectStr, 10, 50, Graphics.TOP | Graphics.LEFT);
            if (focusedField == 2) { g.setColor(255, 220, 220); g.fillRect(8, 71, getWidth()-16, 40); g.setColor(0,0,255); g.drawRect(8, 71, getWidth()-16, 40); g.setColor(0,0,0); }
            drawWrapped(g, "Message: " + midlet.messageStr, 10, 73, getWidth() - 20, 38);
} else {
    if (animating && sendImg1 != null && sendImg2 != null) {
        Image im = (animFrame == 0) ? sendImg1 : sendImg2;
        int ix = (getWidth() - im.getWidth()) / 2;
        g.drawImage(im, ix, 36, Graphics.TOP | Graphics.LEFT);
        int ty = 36 + im.getHeight() + 6;
        int lh = g.getFont().getHeight() + 2;
        int s = 0;
        while (s <= content.length()) {
            int e = content.indexOf('\n', s);
            if (e == -1) e = content.length();
            g.drawString(content.substring(s, e), getWidth() / 2, ty, Graphics.TOP | Graphics.HCENTER);
            ty += lh;
            s = e + 1;
        }
        return;
    }
    int fontHeight = g.getFont().getHeight();
    int lineSpacing = fontHeight + 2;
    int y = 30 - scrollOffset;
    int startIndex = 0;
    int itemIndex = -1;
    
    while (startIndex <= content.length()) {
        int nextIndex = content.indexOf('\n', startIndex);
        String line;
        if (nextIndex == -1) {
            line = content.substring(startIndex);
            startIndex = content.length() + 1;
        } else {
            line = content.substring(startIndex, nextIndex);
            startIndex = nextIndex + 1;
        }
        
if (state == STATE_INBOX) {
    if (line.startsWith("[ +")) {
        if (selectedEmailIndex == 0) {
            g.setColor(255, 220, 220);
            g.fillRect(4, y - 2, getWidth() - 8, lineSpacing + 2);
            g.setColor(255, 0, 0);
            g.drawRect(4, y - 2, getWidth() - 8, lineSpacing + 2);
            g.setColor(0, 0, 0);
        }
    } else if (line.startsWith("[ Previous Page ]")) {
        int prevPageIndex = (midlet.inboxUids != null ? midlet.inboxUids.length + 1 : 1);
        if (selectedEmailIndex == prevPageIndex) {
            g.setColor(255, 220, 220);
            g.fillRect(4, y - 2, getWidth() - 8, lineSpacing + 2);
            g.setColor(255, 0, 0);
            g.drawRect(4, y - 2, getWidth() - 8, lineSpacing + 2);
            g.setColor(0, 0, 0);
        }
    } else if (line.startsWith("[ Next Page ]")) {
        int nextPageIndex = (midlet.inboxUids != null ? midlet.inboxUids.length + (midlet.currentPage > 1 ? 2 : 1) : (midlet.currentPage > 1 ? 2 : 1));
        if (selectedEmailIndex == nextPageIndex) {
            g.setColor(255, 220, 220);
            g.fillRect(4, y - 2, getWidth() - 8, lineSpacing + 2);
            g.setColor(255, 0, 0);
            g.drawRect(4, y - 2, getWidth() - 8, lineSpacing + 2);
            g.setColor(0, 0, 0);
        }
    } else if (line.startsWith("#")) {
        itemIndex++;
        if ((itemIndex + 1) == selectedEmailIndex) {
            g.setColor(255, 220, 220);
            g.fillRect(4, y - 2, getWidth() - 8, lineSpacing * 3 + 2);
            g.setColor(255, 0, 0);
            g.drawRect(4, y - 2, getWidth() - 8, lineSpacing * 3 + 2);
            g.setColor(0, 0, 0);
        }
    } else if (line.startsWith("[ Back to Inbox ]")) {
        if (selectedEmailIndex == 0) {
            g.setColor(255, 220, 220);
            g.fillRect(4, y - 2, getWidth() - 8, lineSpacing + 2);
            g.setColor(255, 0, 0);
            g.drawRect(4, y - 2, getWidth() - 8, lineSpacing + 2);
            g.setColor(0, 0, 0);
        }
    }
}
        
        if (y + fontHeight >= 0 && y < getHeight()) {
            boolean isView = state == STATE_INBOX && content.startsWith("[ Back to Inbox ]");
            if (isView && line.startsWith("-----")) {
                int ly = y + fontHeight / 2;
                g.drawLine(10, ly, getWidth() - 10, ly);
            } else if (isView && line.startsWith(">")) {
                int depth = 0;
                while (depth < line.length() && line.charAt(depth) == '>') depth++;
                for (int d = 0; d < depth; d++) g.fillRect(6 + d * 4, y - 1, 2, lineSpacing);
                g.drawString(line.substring(depth), 10 + depth * 4, y, Graphics.TOP | Graphics.LEFT);
            } else {
    boolean unread = false;
    if (state == STATE_INBOX && line.startsWith("#")) {
        int cc = line.indexOf(':');
        unread = cc > 1 && line.charAt(cc - 1) == '*';
    }
    if (unread) g.setFont(Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_MEDIUM));
    g.drawString(line, 10, y, Graphics.TOP | Graphics.LEFT);
    if (unread) g.setFont(Font.getDefaultFont());
}
        }
        y += lineSpacing;
        if (y > getHeight()) break;
    }
}
}

private int getMaxScrollOffset() {
    if (state == STATE_LOGIN) return Math.max(0, loginContentH - getHeight());
    int lineSpacing = Font.getDefaultFont().getHeight() + 2;
    int totalLines = 0;
    int startIndex = 0;
    while (startIndex <= content.length()) {
        int nextIndex = content.indexOf('\n', startIndex);
        totalLines++;
        if (nextIndex == -1) break;
        startIndex = nextIndex + 1;
    }
    int totalHeight = totalLines * lineSpacing + 20;
    return Math.max(0, totalHeight - getHeight());
}

public int getFocusedField() {
        return focusedField;
    }
    
    public void commandAction(Command c, Displayable d) {
        midlet.handleCanvasCommand(c, state);
    }

private int drawWrapped(Graphics g, String text, int x, int y, int maxW, int maxH) {
    Font f = g.getFont();
    int lh = f.getHeight();
    Vector lines = new Vector();
    int i = 0, n = text.length();
    while (i <= n) {
        int j = i, last = -1;
        boolean broke = false;
        while (j < n) {
            char c = text.charAt(j);
            if (c == '\n') break;
            if (c == ' ') last = j;
            if (f.stringWidth(text.substring(i, j + 1)) > maxW) {
                if (last > i) {
                    lines.addElement(text.substring(i, last));
                    i = last + 1;
                } else {
                    int e = (j > i) ? j : j + 1;
                    lines.addElement(text.substring(i, e));
                    i = e;
                }
                broke = true;
                break;
            }
            j++;
        }
        if (broke) continue;
        lines.addElement(text.substring(i, j));
        i = j + 1;
    }
    int fit = Math.max(1, maxH / lh);
    int start = Math.max(0, lines.size() - fit);
    for (int k = 0; start + k < lines.size(); k++) {
        g.drawString((String) lines.elementAt(start + k), x, y + k * lh, Graphics.TOP | Graphics.LEFT);
    }
    return lines.size() - start;
}
}
