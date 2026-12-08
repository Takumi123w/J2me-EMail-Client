import javax.microedition.io.Connector;
import javax.microedition.io.StreamConnection;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Vector;
import javax.microedition.io.HttpConnection;

public class ApiClient {
    private static final String IMAP_URL = "ssl://imap.GMail.com:993";
    private static final String SMTP_URL = "ssl://smtp.GMail.com:465";
    private static final int PER_PAGE = 5;
    private static final String B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

public static boolean useServer = false;
private static final String SERVER_URL = "YourServer/EMail.php";

    public static String ping() {
        return "pong";
    }

public static String fetch(String username, String password, int page, int perPage) {
    Conn c = null;
    try {
        if (useServer) return serverList(username, password, page);
        c = imapOpen(username, password);
            c = imapOpen(username, password);
            String r = imapCmd(c, "a2", "SELECT INBOX");
            int n = existsCount(r);
            int high = n - (page - 1) * PER_PAGE;
            Vector items = new Vector();
            if (high >= 1) {
                int low = Math.max(1, high - PER_PAGE + 1);
                String h = imapCmd(c, "a3", "FETCH " + low + ":" + high
                        + " (UID FLAGS BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE)])");
                Vector blocks = splitBlocks(h);
                for (int i = blocks.size() - 1; i >= 0; i--) {
                    String blk = (String) blocks.elementAt(i);
                    int nl = blk.indexOf('\n');
                    if (nl < 0) continue;
                    String first = blk.substring(0, nl);
                    int ui = first.indexOf("UID ");
                    if (ui < 0) ui = lastIdx(blk, "UID ", blk.length());
                    if (ui < 0) continue;
                    int uid = readInt(blk, ui + 4);
                    String hd = blk.substring(nl + 1);
boolean seen = blk.indexOf("\\Seen") >= 0;
items.addElement("{\"uid\":" + uid
        + ",\"seen\":" + (seen ? 1 : 0)
        + ",\"from\":\"" + js(decodeWords(header(hd, "From")), false)
        + "\",\"subject\":\"" + js(decodeWords(header(hd, "Subject")), false)
        + "\",\"date\":\"" + js(header(hd, "Date"), false) + "\"}");
                }
            }
            StringBuffer sb = new StringBuffer("{\"status\":\"success\",\"emails\":[");
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append((String) items.elementAt(i));
            }
            sb.append("]}");
            return sb.toString();
        } catch (Exception e) {
            EMailMidlet.log("[IMAP Error] " + e.toString());
            return null;
        } finally {
            imapClose(c);
        }
    }

public static String fetchEmailByUid(String username, String password, int uid) {
    Conn c = null;
    try {
        if (useServer) return serverRead(username, password, uid);
        c = imapOpen(username, password);
            imapCmd(c, "a2", "SELECT INBOX");
            String h = imapCmd(c, "a3", "UID FETCH " + uid
                    + " (BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE CONTENT-TYPE CONTENT-TRANSFER-ENCODING)])");
            String hdr = literal(h);
            if (hdr == null) return null;
            String t = imapCmd(c, "a4", "UID FETCH " + uid + " (BODY[TEXT]<0.12000>)");
            String raw = literal(t);
            if (raw == null) raw = "";
            String ct = header(hdr, "Content-Type");
            if (ct == null) ct = "text/plain";
            String body = decodePart(ct, header(hdr, "Content-Transfer-Encoding"), raw, 0);
            return "{\"status\":\"success\""
                    + ",\"from\":\"" + js(decodeWords(header(hdr, "From")), false)
                    + "\",\"subject\":\"" + js(decodeWords(header(hdr, "Subject")), false)
                    + "\",\"date\":\"" + js(header(hdr, "Date"), false)
                    + "\",\"body\":\"" + js(body, true) + "\"}";
        } catch (Exception e) {
            EMailMidlet.log("[IMAP Error] " + e.toString());
            return null;
        } finally {
            imapClose(c);
        }
    }

public static String sendEmail(String username, String password, String to, String subject, String message) {
    Conn c = null;
    try {
        if (useServer) return serverSend(username, password, to, subject, message);
        c = new Conn(SMTP_URL);
            smtpExpect(c, "220");
            c.send("EHLO localhost");
            smtpExpect(c, "250");
            c.send("AUTH LOGIN");
            smtpExpect(c, "334");
            c.send(b64enc(utf8(username), false));
            smtpExpect(c, "334");
            c.send(b64enc(utf8(strip(password)), false));
            smtpExpect(c, "235");
            c.send("MAIL FROM:<" + username + ">");
            smtpExpect(c, "250");
            c.send("RCPT TO:<" + addr(to) + ">");
            smtpExpect(c, "250");
            c.send("DATA");
            smtpExpect(c, "354");
            StringBuffer m = new StringBuffer();
            m.append("From: <").append(username).append(">\r\n");
            m.append("To: <").append(addr(to)).append(">\r\n");
            m.append("Subject: =?UTF-8?B?").append(b64enc(utf8(subject), false)).append("?=\r\n");
            m.append("MIME-Version: 1.0\r\n");
            m.append("Content-Type: text/plain; charset=UTF-8\r\n");
            m.append("Content-Transfer-Encoding: base64\r\n\r\n");
            m.append(b64enc(utf8(message), true));
            m.append(".\r\n");
            c.sendRaw(m.toString());
            smtpExpect(c, "250");
            try { c.send("QUIT"); } catch (Exception e) {}
            return "{\"status\":\"success\"}";
        } catch (Exception e) {
            EMailMidlet.log("[SMTP Error] " + e.toString());
            return null;
        } finally {
            if (c != null) c.close();
        }
    }

 private static String serverList(String user, String pass, int page) throws IOException {
    String j = httpGet(SERVER_URL + "?username=" + urlEnc(user) + "&password=" + urlEnc(strip(pass))
            + "&page=" + page + "&per_page=" + PER_PAGE);
    if (j.indexOf("\"status\":\"success\"") < 0) return null;
    StringBuffer sb = new StringBuffer("{\"status\":\"success\",\"emails\":[");
    int p = 0;
    boolean first = true;
    int[] end = new int[1];
    while (true) {
        int u = j.indexOf("\"uid\":", p);
        if (u < 0) break;
        int uid = readInt(j, u + 6);
        int si = j.indexOf("\"seen\":", u);
        int seen = (si >= 0 && j.charAt(si + 7) == '1') ? 1 : 0;
        String from = jv(j, "from", u, end);
        String subj = jv(j, "subject", end[0], end);
        String date = jv(j, "date", end[0], end);
        p = end[0] > u ? end[0] : u + 6;
        if (!first) sb.append(',');
        first = false;
        sb.append("{\"uid\":").append(uid)
  .append(",\"seen\":").append(seen)
  .append(",\"from\":\"").append(js(from, false))
          .append("\",\"subject\":\"").append(js(subj, false))
          .append("\",\"date\":\"").append(js(date, false)).append("\"}");
    }
    return sb.append("]}").toString();
}

private static String serverRead(String user, String pass, int uid) throws IOException {
    String j = httpGet(SERVER_URL + "?username=" + urlEnc(user) + "&password=" + urlEnc(strip(pass))
            + "&uid=" + uid);
    if (j.indexOf("\"status\":\"success\"") < 0) return null;
    int[] end = new int[1];
    String from = jv(j, "from", 0, end);
    String subj = jv(j, "subject", end[0], end);
    String date = jv(j, "date", end[0], end);
    String body = jv(j, "body", end[0], end);
    return "{\"status\":\"success\""
            + ",\"from\":\"" + js(from, false)
            + "\",\"subject\":\"" + js(subj, false)
            + "\",\"date\":\"" + js(date, false)
            + "\",\"body\":\"" + js(body, true) + "\"}";
}

private static String serverSend(String user, String pass, String to, String subject, String message) throws IOException {
    String j = httpGet(SERVER_URL + "?username=" + urlEnc(user) + "&password=" + urlEnc(strip(pass))
            + "&to=" + urlEnc(addr(to)) + "&subject=" + urlEnc(subject) + "&message=" + urlEnc(message));
    return j.indexOf("\"status\":\"success\"") >= 0 ? "{\"status\":\"success\"}" : null;
}

private static String httpGet(String url) throws IOException {
    HttpConnection h = null;
    InputStream is = null;
    try {
        h = (HttpConnection) Connector.open(url);
        h.setRequestMethod(HttpConnection.GET);
        is = h.openInputStream();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[1024];
        int n;
        while ((n = is.read(b)) != -1) o.write(b, 0, n);
        try { return new String(o.toByteArray(), "UTF-8"); }
        catch (Exception e) { return new String(o.toByteArray()); }
    } finally {
        try { if (is != null) is.close(); } catch (Exception e) {}
        try { if (h != null) h.close(); } catch (Exception e) {}
    }
}

private static String urlEnc(String s) {
    byte[] d = utf8(s);
    StringBuffer sb = new StringBuffer();
    String hx = "0123456789ABCDEF";
    for (int i = 0; i < d.length; i++) {
        int c = d[i] & 0xFF;
        if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                || c == '-' || c == '_' || c == '.' || c == '~') sb.append((char) c);
        else sb.append('%').append(hx.charAt(c >> 4)).append(hx.charAt(c & 15));
    }
    return sb.toString();
}

private static String jv(String j, String key, int from, int[] end) {
    String k = "\"" + key + "\":\"";
    int i = j.indexOf(k, from);
    if (i < 0) { end[0] = from; return ""; }
    i += k.length();
    StringBuffer sb = new StringBuffer();
    int n = j.length();
    while (i < n) {
        char c = j.charAt(i);
        if (c == '"') { i++; break; }
        if (c == '\\' && i + 1 < n) {
            char x = j.charAt(i + 1);
            if (x == 'n') { sb.append('\n'); i += 2; }
            else if (x == 'r') { i += 2; }
            else if (x == 't') { sb.append(' '); i += 2; }
            else if (x == 'u' && i + 5 < n) {
                try { sb.append((char) Integer.parseInt(j.substring(i + 2, i + 6), 16)); i += 6; }
                catch (Exception e) { sb.append(x); i += 2; }
            }
            else { sb.append(x); i += 2; }
        } else { sb.append(c); i++; }
    }
    end[0] = i;
    return sb.toString();
}

    private static class Conn {
        StreamConnection sc;
        InputStream in;
        OutputStream out;
        byte[] buf = new byte[1024];
        int pos = 0, lim = 0;

        Conn(String url) throws IOException {
            sc = (StreamConnection) Connector.open(url, Connector.READ_WRITE);
            in = sc.openInputStream();
            out = sc.openOutputStream();
        }

        int rd() throws IOException {
            if (pos >= lim) {
                lim = in.read(buf, 0, buf.length);
                pos = 0;
                if (lim <= 0) { lim = 0; return -1; }
            }
            return buf[pos++] & 0xFF;
        }

        String readLine() throws IOException {
            StringBuffer sb = new StringBuffer();
            int c;
            while ((c = rd()) != -1) {
                if (c == '\n') return sb.toString();
                if (c != '\r') sb.append((char) c);
            }
            if (sb.length() == 0) throw new IOException("Connection closed");
            return sb.toString();
        }

        String readBytes(int n) throws IOException {
            StringBuffer sb = new StringBuffer(n);
            while (n > 0) {
                int c = rd();
                if (c == -1) break;
                sb.append((char) c);
                n--;
            }
            return sb.toString();
        }

        void send(String s) throws IOException {
            sendRaw(s + "\r\n");
        }

        void sendRaw(String s) throws IOException {
            out.write(s.getBytes("ISO-8859-1"));
            out.flush();
        }

        void close() {
            try { if (in != null) in.close(); } catch (Exception e) {}
            try { if (out != null) out.close(); } catch (Exception e) {}
            try { if (sc != null) sc.close(); } catch (Exception e) {}
        }
    }

    private static Conn imapOpen(String user, String pass) throws IOException {
        Conn c = new Conn(IMAP_URL);
        c.readLine();
        imapCmd(c, "a1", "LOGIN " + quote(user) + " " + quote(strip(pass)));
        return c;
    }

    private static void imapClose(Conn c) {
        if (c == null) return;
        try { c.send("a9 LOGOUT"); } catch (Exception e) {}
        c.close();
    }

    private static String imapCmd(Conn c, String tag, String cmd) throws IOException {
        c.send(tag + " " + cmd);
        StringBuffer all = new StringBuffer();
        while (true) {
            String line = c.readLine();
            all.append(line).append("\r\n");
            int e = line.length();
            if (e > 0 && line.charAt(e - 1) == '}') {
                int b = line.lastIndexOf('{');
                if (b >= 0) {
                    try {
                        int n = Integer.parseInt(line.substring(b + 1, e - 1));
                        all.append(c.readBytes(n));
                        continue;
                    } catch (NumberFormatException x) {}
                }
            }
            if (line.startsWith(tag + " ")) {
                if (!line.startsWith(tag + " OK")) throw new IOException(line);
                return all.toString();
            }
        }
    }

    private static int existsCount(String r) {
        int x = r.indexOf(" EXISTS");
        if (x < 0) return 0;
        int s = lastIdx(r, "* ", x);
        if (s < 0) return 0;
        return readInt(r, s + 2);
    }
    
private static int lastIdx(String s, String t, int from) {
    for (int i = Math.min(from, s.length() - t.length()); i >= 0; i--) {
        if (s.startsWith(t, i)) return i;
    }
    return -1;
}

    private static Vector splitBlocks(String h) {
        Vector blocks = new Vector();
        StringBuffer cur = null;
        int p = 0;
        while (p < h.length()) {
            int e = h.indexOf('\n', p);
            if (e < 0) e = h.length();
            String line = h.substring(p, e);
            if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
            p = e + 1;
            if (line.startsWith("* ") && line.indexOf(" FETCH") > 0) {
                if (cur != null) blocks.addElement(cur.toString());
                cur = new StringBuffer();
            } else if (line.startsWith("a3 ")) {
                if (cur != null) blocks.addElement(cur.toString());
                cur = null;
                continue;
            }
            if (cur != null) cur.append(line).append('\n');
        }
        if (cur != null) blocks.addElement(cur.toString());
        return blocks;
    }

    private static String literal(String resp) {
        int b = resp.indexOf('{');
        if (b < 0) return null;
        int e = resp.indexOf('}', b);
        if (e < 0) return null;
        int n;
        try { n = Integer.parseInt(resp.substring(b + 1, e)); } catch (Exception x) { return null; }
        int s = resp.indexOf('\n', e);
        if (s < 0) return null;
        s++;
        return resp.substring(s, Math.min(resp.length(), s + n));
    }

    private static void smtpExpect(Conn c, String code) throws IOException {
        String line;
        do {
            line = c.readLine();
        } while (line.length() > 3 && line.charAt(3) == '-');
        if (!line.startsWith(code)) throw new IOException("SMTP: " + line);
    }

    private static String addr(String s) {
        if (s == null) return "";
        int a = s.indexOf('<'), b = s.indexOf('>');
        if (a >= 0 && b > a) return s.substring(a + 1, b).trim();
        return s.trim();
    }

    private static String header(String hdrs, String name) {
        String key = name.toLowerCase() + ":";
        int p = 0, n = hdrs.length();
        StringBuffer val = null;
        while (p < n) {
            int e = hdrs.indexOf('\n', p);
            if (e < 0) e = n;
            String line = hdrs.substring(p, e);
            if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
            p = e + 1;
            if (val != null) {
                if (line.length() > 0 && (line.charAt(0) == ' ' || line.charAt(0) == '\t')) {
                    val.append(' ').append(line.trim());
                    continue;
                }
                break;
            }
            if (line.toLowerCase().startsWith(key)) {
                val = new StringBuffer(line.substring(key.length()).trim());
            }
        }
        return val == null ? null : val.toString();
    }

    private static String param(String ct, String name) {
        String l = ct.toLowerCase();
        int i = l.indexOf(name + "=");
        if (i < 0) return null;
        i += name.length() + 1;
        if (i >= ct.length()) return null;
        if (ct.charAt(i) == '"') {
            int e = ct.indexOf('"', i + 1);
            return e < 0 ? ct.substring(i + 1) : ct.substring(i + 1, e);
        }
        int e = ct.indexOf(';', i);
        return (e < 0 ? ct.substring(i) : ct.substring(i, e)).trim();
    }

    private static String decodePart(String ct, String cte, String raw, int depth) {
        String lct = ct.toLowerCase();
        if (lct.startsWith("multipart/")) {
            String bd = param(ct, "boundary");
            if (bd == null || depth > 4) return "";
            String delim = "--" + bd;
            String plain = null, html = null;
            int p = raw.indexOf(delim);
            while (p >= 0) {
                int s = raw.indexOf('\n', p);
                if (s < 0) break;
                s++;
                int nx = raw.indexOf(delim, s);
                String part = nx < 0 ? raw.substring(s) : raw.substring(s, nx);
                String ph, pb;
                if (part.startsWith("\r\n") || part.startsWith("\n")) {
                    ph = "";
                    pb = part.substring(part.startsWith("\r") ? 2 : 1);
                } else {
                    int sep = part.indexOf("\r\n\r\n"), sl = 4;
                    if (sep < 0) { sep = part.indexOf("\n\n"); sl = 2; }
                    if (sep < 0) { ph = part; pb = ""; }
                    else { ph = part.substring(0, sep); pb = part.substring(sep + sl); }
                }
                String pct = header(ph, "Content-Type");
                if (pct == null) pct = "text/plain";
                String r = decodePart(pct, header(ph, "Content-Transfer-Encoding"), pb, depth + 1);
                String lp = pct.toLowerCase();
                if (r.length() > 0) {
                    if (lp.startsWith("text/html")) { if (html == null) html = r; }
                    else if (plain == null) plain = r;
                }
                if (nx < 0 || raw.startsWith("--", nx + delim.length())) break;
                p = nx;
            }
            return plain != null ? plain : (html != null ? html : "");
        }
        if (!lct.startsWith("text/")) return "";
        String lc = cte == null ? "" : cte.trim().toLowerCase();
        byte[] b;
        if (lc.equals("base64")) b = b64dec(raw);
        else if (lc.equals("quoted-printable")) b = qpDec(raw);
        else {
            try { b = raw.getBytes("ISO-8859-1"); } catch (Exception e) { b = raw.getBytes(); }
        }
        String cs = param(ct, "charset");
        String s = toStr(b, cs == null ? "UTF-8" : cs);
        if (lct.startsWith("text/html")) s = stripHtml(s);
        return s;
    }

    private static String stripHtml(String h) {
        StringBuffer sb = new StringBuffer();
        int i = 0, n = h.length();
        while (i < n) {
            char c = h.charAt(i);
            if (c == '<') {
                int e = h.indexOf('>', i);
                if (e < 0) break;
                String tag = h.substring(i + 1, e).trim().toLowerCase();
                if (tag.startsWith("style") || tag.startsWith("script")) {
                    String close = tag.startsWith("style") ? "</style" : "</script";
                    int k = h.toLowerCase().indexOf(close, e);
                    if (k < 0) break;
                    e = h.indexOf('>', k);
                    if (e < 0) break;
                } else if (tag.startsWith("br") || tag.startsWith("/p") || tag.startsWith("/div")
                        || tag.startsWith("/tr") || tag.startsWith("li") || tag.startsWith("/h")) {
                    if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
                }
                i = e + 1;
            } else if (c == '&') {
                int e = h.indexOf(';', i);
                if (e > 0 && e - i <= 6) {
                    String en = h.substring(i + 1, e);
                    String r = null;
                    if (en.equals("nbsp")) r = " ";
                    else if (en.equals("amp")) r = "&";
                    else if (en.equals("lt")) r = "<";
                    else if (en.equals("gt")) r = ">";
                    else if (en.equals("quot")) r = "\"";
                    else if (en.equals("#39")) r = "'";
                    if (r != null) { sb.append(r); i = e + 1; continue; }
                }
                sb.append(c);
                i++;
            } else {
                if (c == '\r' || c == '\n' || c == '\t') c = ' ';
                if (!(c == ' ' && sb.length() > 0 && (sb.charAt(sb.length() - 1) == ' ' || sb.charAt(sb.length() - 1) == '\n')))
                    sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    private static String decodeWords(String s) {
        if (s == null) return "";
        StringBuffer out = new StringBuffer();
        int i = 0;
        boolean lastEnc = false;
        while (i < s.length()) {
            int a = s.indexOf("=?", i);
            if (a < 0) { out.append(s.substring(i)); break; }
            int q1 = s.indexOf('?', a + 2);
            int q2 = q1 < 0 ? -1 : s.indexOf('?', q1 + 1);
            int e = q2 < 0 ? -1 : s.indexOf("?=", q2 + 1);
            if (e < 0 || q2 != q1 + 2) { out.append(s.substring(i)); break; }
            String between = s.substring(i, a);
            if (!(lastEnc && between.trim().length() == 0)) out.append(between);
            String cs = s.substring(a + 2, q1);
            char enc = Character.toUpperCase(s.charAt(q1 + 1));
            String txt = s.substring(q2 + 1, e);
            byte[] raw = enc == 'B' ? b64dec(txt) : qpDec(txt.replace('_', ' '));
            out.append(toStr(raw, cs));
            lastEnc = true;
            i = e + 2;
        }
        return out.toString();
    }

    private static String toStr(byte[] b, String cs) {
        try { return new String(b, cs.trim().toUpperCase()); }
        catch (Exception e) {
            try { return new String(b, "UTF-8"); } catch (Exception e2) { return new String(b); }
        }
    }

    private static byte[] utf8(String s) {
        if (s == null) s = "";
        try { return s.getBytes("UTF-8"); } catch (Exception e) { return s.getBytes(); }
    }

    private static byte[] b64dec(String s) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int acc = 0, bits = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '=') break;
            int v = B64.indexOf(ch);
            if (v < 0) continue;
            acc = ((acc << 6) | v) & 0xFFFFFF;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                o.write((acc >> bits) & 0xFF);
            }
        }
        return o.toByteArray();
    }

    private static String b64enc(byte[] d, boolean wrap) {
        StringBuffer sb = new StringBuffer();
        int col = 0;
        for (int i = 0; i < d.length; i += 3) {
            int b = (d[i] & 0xFF) << 16, n = 1;
            if (i + 1 < d.length) { b |= (d[i + 1] & 0xFF) << 8; n = 2; }
            if (i + 2 < d.length) { b |= d[i + 2] & 0xFF; n = 3; }
            sb.append(B64.charAt((b >> 18) & 63)).append(B64.charAt((b >> 12) & 63));
            sb.append(n > 1 ? B64.charAt((b >> 6) & 63) : '=');
            sb.append(n > 2 ? B64.charAt(b & 63) : '=');
            col += 4;
            if (wrap && col >= 76) { sb.append("\r\n"); col = 0; }
        }
        if (wrap && col > 0) sb.append("\r\n");
        return sb.toString();
    }

    private static byte[] qpDec(String s) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int n = s.length();
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c == '=') {
                if (i + 1 < n && (s.charAt(i + 1) == '\r' || s.charAt(i + 1) == '\n')) {
                    i++;
                    if (s.charAt(i) == '\r' && i + 1 < n && s.charAt(i + 1) == '\n') i++;
                    continue;
                }
                if (i + 2 < n) {
                    try {
                        o.write(Integer.parseInt(s.substring(i + 1, i + 3), 16));
                        i += 2;
                        continue;
                    } catch (Exception e) {}
                }
            }
            o.write(c & 0xFF);
        }
        return o.toByteArray();
    }

    private static int readInt(String s, int i) {
        int v = 0;
        while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') {
            v = v * 10 + (s.charAt(i) - '0');
            i++;
        }
        return v;
    }

    private static String strip(String s) {
        if (s == null) return "";
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) != ' ') sb.append(s.charAt(i));
        return sb.toString();
    }

    private static String quote(String s) {
        if (s == null) s = "";
        StringBuffer sb = new StringBuffer("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') sb.append('\\');
            sb.append(c);
        }
        return sb.append('"').toString();
    }

    private static String js(String s, boolean keepNl) {
        if (s == null) return "";
        StringBuffer sb = new StringBuffer(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\r') continue;
            if (c == '\n') { if (keepNl) sb.append("\\n"); else sb.append(' '); }
            else if (c == '"') sb.append('\'');
            else if (c == '\\') sb.append('/');
            else if (c < 32) sb.append(' ');
            else sb.append(c);
        }
        return sb.toString();
    }
}
