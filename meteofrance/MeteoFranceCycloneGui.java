import javax.swing.*;
import java.awt.*;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Small Swing tool to test the Météo-France "rwg" cyclone API.
 *
 * How the public token works: when you open https://meteofrance.com, the site sets a
 * cookie named "mfsession". Its value is the API bearer token encoded with ROT13.
 * Decode it and send it as "Authorization: Bearer <token>" to rwg.meteofrance.com.
 *
 * Run (Java 11+, no build needed):  java MeteoFranceCycloneGui.java
 */
public class MeteoFranceCycloneGui extends JFrame {

    private static final String HOME_URL = "https://meteofrance.com/";
    private static final String API_BASE = "https://rwg.meteofrance.com/internet2018client/2.0";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/124.0 Safari/537.36";

    private final CookieManager cookies = new CookieManager();
    private final HttpClient http = HttpClient.newBuilder()
            .cookieHandler(cookies)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private final JTextField tokenField = new JTextField(40);
    private final JTextField basinField = new JTextField("SWI", 5);
    private final JTextField seasonField = new JTextField("20262027", 8);
    private final JTextField cycloneIdField = new JTextField("SWI$04/20262027", 16);
    private final JTextArea output = new JTextArea();

    public MeteoFranceCycloneGui() {
        super("Météo-France Cyclone API tester");
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        JButton tokenBtn = new JButton("1. Get public token");
        JButton listBtn = new JButton("2. Cyclone list");
        JButton trajBtn = new JButton("3. Trajectory");
        JButton clearBtn = new JButton("Clear");

        tokenBtn.addActionListener(e -> runAsync(this::fetchToken));
        listBtn.addActionListener(e -> runAsync(this::callList));
        trajBtn.addActionListener(e -> runAsync(this::callTrajectory));
        clearBtn.addActionListener(e -> output.setText(""));

        JPanel top = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;

        c.gridx = 0; c.gridy = 0; top.add(new JLabel("Token:"), c);
        c.gridx = 1; c.gridwidth = 3; c.fill = GridBagConstraints.HORIZONTAL; c.weightx = 1;
        top.add(tokenField, c);
        c.gridx = 4; c.gridwidth = 1; c.fill = GridBagConstraints.NONE; c.weightx = 0;
        top.add(tokenBtn, c);

        c.gridx = 0; c.gridy = 1; top.add(new JLabel("Basin:"), c);
        c.gridx = 1; top.add(basinField, c);
        c.gridx = 2; top.add(new JLabel("Season:"), c);
        c.gridx = 3; top.add(seasonField, c);
        c.gridx = 4; top.add(listBtn, c);

        c.gridx = 0; c.gridy = 2; top.add(new JLabel("Cyclone id:"), c);
        c.gridx = 1; c.gridwidth = 3; top.add(cycloneIdField, c);
        c.gridx = 4; c.gridwidth = 1; top.add(trajBtn, c);

        c.gridx = 4; c.gridy = 3; top.add(clearBtn, c);

        output.setEditable(false);
        output.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        output.setLineWrap(true);

        setLayout(new BorderLayout());
        add(top, BorderLayout.NORTH);
        add(new JScrollPane(output), BorderLayout.CENTER);
        setSize(900, 650);
        setLocationRelativeTo(null);
    }

    // ---------- Actions ----------

    private void fetchToken() throws Exception {
        log("GET " + HOME_URL);
        HttpRequest req = HttpRequest.newBuilder(URI.create(HOME_URL))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/html")
                .GET().build();
        HttpResponse<Void> resp = http.send(req, HttpResponse.BodyHandlers.discarding());
        log("-> HTTP " + resp.statusCode());

        String raw = null;
        // Look in the cookie store first, then in raw Set-Cookie headers.
        for (HttpCookie ck : cookies.getCookieStore().getCookies()) {
            if (ck.getName().equals("mfsession")) raw = ck.getValue();
        }
        if (raw == null) {
            for (String h : resp.headers().allValues("set-cookie")) {
                if (h.startsWith("mfsession=")) raw = h.substring(10, h.indexOf(';') > 0 ? h.indexOf(';') : h.length());
            }
        }
        if (raw == null) {
            log("No 'mfsession' cookie found. Headers:\n" + resp.headers().map());
            log("Tip: open meteofrance.com in a browser, copy the mfsession cookie (DevTools > Application > Cookies),"
                    + " ROT13-decode it and paste it into the Token field.");
            return;
        }
        String token = rot13(raw);
        log("mfsession cookie : " + raw);
        log("decoded token    : " + token);
        SwingUtilities.invokeLater(() -> tokenField.setText(token));
    }

    private void callList() throws Exception {
        String url = API_BASE + "/cyclone/list"
                + "?basin=" + enc(basinField.getText().trim())
                + "&season=" + enc(seasonField.getText().trim())
                + "&current=current";
        callApi(url);
    }

    private void callTrajectory() throws Exception {
        // "$" and "/" in the id must be URL-encoded: SWI$04/20262027 -> SWI%2404%2F20262027
        String url = API_BASE + "/cyclone/trajectory?cyclone_id=" + enc(cycloneIdField.getText().trim());
        callApi(url);
    }

    private void callApi(String url) throws Exception {
        String token = tokenField.getText().trim();
        if (token.isEmpty()) {
            log("No token yet: click \"1. Get public token\" first (or paste one).");
            return;
        }
        log("GET " + url);
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + token)
                .timeout(Duration.ofSeconds(30))
                .GET().build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        log("-> HTTP " + resp.statusCode());
        log(prettyJson(resp.body()));
    }

    // ---------- Helpers ----------

    /** ROT13 on letters only; digits and symbols are left unchanged. */
    static String rot13(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (char ch : s.toCharArray()) {
            if (ch >= 'a' && ch <= 'z') sb.append((char) ('a' + (ch - 'a' + 13) % 26));
            else if (ch >= 'A' && ch <= 'Z') sb.append((char) ('A' + (ch - 'A' + 13) % 26));
            else sb.append(ch);
        }
        return sb.toString();
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    /** Minimal JSON indenter (no external libraries). */
    static String prettyJson(String json) {
        if (json == null || json.isBlank()) return "(empty body)";
        String t = json.trim();
        if (!(t.startsWith("{") || t.startsWith("["))) return json;
        StringBuilder sb = new StringBuilder();
        int indent = 0;
        boolean inStr = false;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if (ch == '"' && (i == 0 || t.charAt(i - 1) != '\\')) inStr = !inStr;
            if (inStr) { sb.append(ch); continue; }
            switch (ch) {
                case '{', '[' -> { sb.append(ch).append('\n'); indent++; sb.append("  ".repeat(indent)); }
                case '}', ']' -> { sb.append('\n'); indent--; sb.append("  ".repeat(Math.max(indent, 0))).append(ch); }
                case ',' -> { sb.append(ch).append('\n').append("  ".repeat(indent)); }
                case ':' -> sb.append(": ");
                default -> { if (!Character.isWhitespace(ch)) sb.append(ch); }
            }
        }
        return sb.toString();
    }

    private void log(String msg) {
        SwingUtilities.invokeLater(() -> {
            output.append(msg + "\n\n");
            output.setCaretPosition(output.getDocument().getLength());
        });
    }

    interface Task { void run() throws Exception; }

    private void runAsync(Task task) {
        new Thread(() -> {
            try { task.run(); }
            catch (Exception ex) { log("ERROR: " + ex); }
        }, "http-call").start();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new MeteoFranceCycloneGui().setVisible(true));
    }
}
