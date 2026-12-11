package com.cyclonetool.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Cyclone Tool: mobile version of the desktop cyclone data download tool.
 *
 * Météo-France: meteofrance.com sets a cookie "mfsession" whose value is the API bearer
 * token encoded with ROT13. It is sent as "Authorization: Bearer <token>" to rwg.meteofrance.com.
 *
 * WeatherNext: Google DeepMind Weather Lab cyclone forecast CSV files.
 */
public class MainActivity extends Activity {

    private static final String UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/124.0 Mobile Safari/537.36";
    private static final String MF_HOME = "https://meteofrance.com/";
    private static final String MF_API = "https://rwg.meteofrance.com/internet2018client/2.0";
    private static final String WN_BASE =
            "https://deepmind.google.com/science/weatherlab/download/cyclones";
    private static final int REQ_SAVE = 1;
    private static final int MAX_TABLE_ROWS = 300;

    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private CookieManager cookies;

    // Tabs
    private Button tabMf, tabWn;
    private View mfPanel, wnPanel;

    // Météo-France
    private EditText tokenField, basinField, seasonField, cycloneField;
    private TextView mfOutput;
    private String lastMfBody;

    // WeatherNext
    private EditText modelField, dateField, urlField, filterField;
    private Spinner productSpin, hourSpin;
    private TextView wnStatus, wnLog;
    private TableLayout table;
    private String lastCsv;
    private Net.CsvData lastData;

    // Pending "Save as" request
    private String pendingSaveText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        CookieHandler.setDefault(cookies);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(8), dp(8), dp(8), 0);

        tabMf = new Button(this);
        tabMf.setText("Météo-France");
        tabWn = new Button(this);
        tabWn.setText("WeatherNext");
        tabMf.setOnClickListener(v -> showTab(true));
        tabWn.setOnClickListener(v -> showTab(false));
        root.addView(row(tabMf, tabWn));

        FrameLayout content = new FrameLayout(this);
        mfPanel = buildMeteoFrancePanel();
        wnPanel = buildWeatherNextPanel();
        content.addView(mfPanel);
        content.addView(wnPanel);
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        showTab(true);
    }

    @Override
    protected void onDestroy() {
        exec.shutdownNow();
        super.onDestroy();
    }

    private void showTab(boolean mf) {
        mfPanel.setVisibility(mf ? View.VISIBLE : View.GONE);
        wnPanel.setVisibility(mf ? View.GONE : View.VISIBLE);
        tabMf.setTypeface(null, mf ? Typeface.BOLD : Typeface.NORMAL);
        tabWn.setTypeface(null, mf ? Typeface.NORMAL : Typeface.BOLD);
        tabMf.setAlpha(mf ? 1f : 0.6f);
        tabWn.setAlpha(mf ? 0.6f : 1f);
    }

    // =====================================================================
    // Météo-France
    // =====================================================================

    private View buildMeteoFrancePanel() {
        LinearLayout p = vertical();

        tokenField = edit("Token (tap Get token)", "", InputType.TYPE_CLASS_TEXT);
        p.addView(label("Token"));
        p.addView(tokenField);
        p.addView(button("1. Get public token", v -> runAsync(this::mfFetchToken, true)));

        basinField = edit("Basin", "SWI", InputType.TYPE_CLASS_TEXT);
        seasonField = edit("Season", "20262027", InputType.TYPE_CLASS_NUMBER);
        p.addView(row(labeled("Basin", basinField), labeled("Season", seasonField)));
        p.addView(button("2. Cyclone list", v -> runAsync(this::mfList, true)));

        cycloneField = edit("Cyclone id", "SWI$04/20262027", InputType.TYPE_CLASS_TEXT);
        p.addView(label("Cyclone id"));
        p.addView(cycloneField);
        p.addView(button("3. Trajectory", v -> runAsync(this::mfTrajectory, true)));

        p.addView(row(
                button("Save", v -> saveAs(lastMfBody, "meteofrance.json", "application/json")),
                button("Share", v -> share(lastMfBody)),
                button("Clear", v -> { mfOutput.setText(""); lastMfBody = null; })));

        mfOutput = monoText();
        p.addView(mfOutput);
        return scroll(p);
    }

    private void mfFetchToken() throws Exception {
        mfLog("GET " + MF_HOME);
        HttpURLConnection c = open(MF_HOME, "text/html");
        int code = c.getResponseCode();
        Map<String, List<String>> headers = c.getHeaderFields();
        Net.readAll(code >= 400 ? c.getErrorStream() : c.getInputStream());
        c.disconnect();
        mfLog("-> HTTP " + code);

        String raw = null;
        for (HttpCookie ck : cookies.getCookieStore().getCookies()) {
            if ("mfsession".equals(ck.getName())) raw = ck.getValue();
        }
        if (raw == null) {
            for (Map.Entry<String, List<String>> e : headers.entrySet()) {
                if (e.getKey() == null || !e.getKey().equalsIgnoreCase("set-cookie")) continue;
                for (String h : e.getValue()) {
                    if (h.startsWith("mfsession=")) {
                        int end = h.indexOf(';');
                        raw = h.substring(10, end > 0 ? end : h.length());
                    }
                }
            }
        }
        if (raw == null) {
            mfLog("No 'mfsession' cookie found. You can paste a token into the Token field.");
            return;
        }
        final String token = Net.rot13(raw);
        mfLog("Token received (" + token.length() + " characters).");
        runOnUiThread(() -> tokenField.setText(token));
    }

    private void mfList() throws Exception {
        mfApi(MF_API + "/cyclone/list?basin=" + Net.enc(text(basinField))
                + "&season=" + Net.enc(text(seasonField)) + "&current=current");
    }

    private void mfTrajectory() throws Exception {
        // "$" and "/" must be URL-encoded: SWI$04/20262027 -> SWI%2404%2F20262027
        mfApi(MF_API + "/cyclone/trajectory?cyclone_id=" + Net.enc(text(cycloneField)));
    }

    private void mfApi(String url) throws Exception {
        String token = text(tokenField);
        if (token.isEmpty()) {
            mfLog("No token yet: tap \"1. Get public token\" first.");
            return;
        }
        mfLog("GET " + url);
        HttpURLConnection c = open(url, "application/json");
        c.setRequestProperty("Authorization", "Bearer " + token);
        int code = c.getResponseCode();
        String body = Net.readAll(code >= 400 ? c.getErrorStream() : c.getInputStream());
        c.disconnect();
        mfLog("-> HTTP " + code);
        if (code == 401 || code == 403) mfLog("Token refused: tap \"1. Get public token\" again.");
        lastMfBody = body;
        mfLog(Net.prettyJson(body));
    }

    // =====================================================================
    // WeatherNext
    // =====================================================================

    private View buildWeatherNextPanel() {
        LinearLayout p = vertical();

        modelField = edit("Model", "OPER", InputType.TYPE_CLASS_TEXT);
        productSpin = spinner(new String[]{"ensemble_mean", "ensemble"});
        p.addView(row(labeled("Model", modelField), labeled("Product", productSpin)));

        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        dateField = edit("yyyy-mm-dd", f.format(new Date()), InputType.TYPE_CLASS_DATETIME);
        hourSpin = spinner(new String[]{"00", "06", "12", "18"});
        p.addView(row(labeled("Init date (UTC)", dateField), labeled("Hour", hourSpin)));

        urlField = edit("URL", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlField.setTextSize(12);
        p.addView(label("URL"));
        p.addView(urlField);

        p.addView(row(
                button("Build URL", v -> urlField.setText(buildUrl())),
                button("Download", v -> {
                    if (text(urlField).isEmpty()) urlField.setText(buildUrl());
                    runAsync(this::wnDownload, false);
                })));

        filterField = edit("Filter rows (e.g. a cyclone id)", "", InputType.TYPE_CLASS_TEXT);
        filterField.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { renderTable(); }
        });
        p.addView(filterField);
        p.addView(button("Save CSV", v -> saveAs(lastCsv, fileNameFromUrl(), "text/csv")));

        wnStatus = new TextView(this);
        wnStatus.setPadding(0, dp(4), 0, dp(4));
        p.addView(wnStatus);

        table = new TableLayout(this);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.addView(table);
        p.addView(hs);

        wnLog = monoText();
        p.addView(wnLog);

        urlField.setText(buildUrl());
        return scroll(p);
    }

    private String buildUrl() {
        String m = text(modelField);
        String prod = (String) productSpin.getSelectedItem();
        String[] d = text(dateField).split("-");
        String h = (String) hourSpin.getSelectedItem();
        if (d.length != 3) return "";
        String file = m + "_" + d[0] + "_" + d[1] + "_" + d[2] + "T" + h + "_00_paired.csv";
        return WN_BASE + "/" + m + "/" + prod + "/paired/csv/" + file;
    }

    private String fileNameFromUrl() {
        String u = text(urlField);
        return u.substring(u.lastIndexOf('/') + 1);
    }

    private void wnDownload() throws Exception {
        String url = text(urlField);
        wnLog("GET " + url);
        HttpURLConnection c = open(url, "text/csv,*/*");
        c.setReadTimeout(60000);
        int code = c.getResponseCode();
        String body = Net.readAll(code >= 400 ? c.getErrorStream() : c.getInputStream());
        c.disconnect();
        wnLog("-> HTTP " + code + " (" + body.length() + " characters)");
        if (code != 200) {
            wnLog(body.length() > 1500 ? body.substring(0, 1500) + "..." : body);
            if (code == 404) wnLog("No file for this date/hour yet. Try an earlier date or hour.");
            return;
        }
        final Net.CsvData data = Net.parseCsv(body);
        if (!data.comments.isEmpty()) wnLog(android.text.TextUtils.join("\n", data.comments));
        runOnUiThread(() -> {
            lastCsv = body;
            lastData = data;
            renderTable();
        });
    }

    private void renderTable() {
        table.removeAllViews();
        if (lastData == null) return;
        String f = text(filterField).toLowerCase(Locale.ROOT);

        TableRow head = new TableRow(this);
        for (String h : lastData.header) head.addView(cell(h, true));
        table.addView(head);

        int matching = 0, shown = 0;
        for (String[] r : lastData.rows) {
            if (!f.isEmpty() && !rowMatches(r, f)) continue;
            matching++;
            if (shown >= MAX_TABLE_ROWS) continue;
            TableRow tr = new TableRow(this);
            if (shown % 2 == 1) tr.setBackgroundColor(Color.rgb(240, 244, 248));
            for (String v : r) tr.addView(cell(v, false));
            table.addView(tr);
            shown++;
        }
        wnStatus.setText(matching + " of " + lastData.rows.size() + " rows match, "
                + lastData.header.size() + " columns"
                + (matching > shown ? " (showing first " + shown + "; use the filter)" : ""));
    }

    private static boolean rowMatches(String[] r, String f) {
        for (String v : r) if (v.toLowerCase(Locale.ROOT).contains(f)) return true;
        return false;
    }

    private TextView cell(String s, boolean header) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(12);
        t.setPadding(dp(6), dp(3), dp(6), dp(3));
        if (header) {
            t.setTypeface(null, Typeface.BOLD);
            t.setBackgroundColor(Color.rgb(220, 228, 238));
        }
        return t;
    }

    // =====================================================================
    // Save / share
    // =====================================================================

    private void saveAs(String text, String fileName, String mime) {
        if (text == null) {
            toast("Nothing to save yet.");
            return;
        }
        pendingSaveText = text;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime);
        i.putExtra(Intent.EXTRA_TITLE, fileName);
        startActivityForResult(i, REQ_SAVE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_SAVE || resultCode != RESULT_OK || data == null || pendingSaveText == null) return;
        Uri uri = data.getData();
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            out.write(pendingSaveText.getBytes(StandardCharsets.UTF_8));
            toast("Saved.");
        } catch (Exception e) {
            toast("Save failed: " + e.getMessage());
        }
        pendingSaveText = null;
    }

    private void share(String text) {
        if (text == null) {
            toast("Nothing to share yet.");
            return;
        }
        if (text.length() > 100_000) text = text.substring(0, 100_000);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(i, "Share"));
    }

    // =====================================================================
    // Networking and threading
    // =====================================================================

    private static HttpURLConnection open(String url, String accept) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", accept);
        return c;
    }

    interface Task { void run() throws Exception; }

    private void runAsync(Task task, boolean mf) {
        exec.execute(() -> {
            try {
                task.run();
            } catch (Exception e) {
                String msg = "ERROR: " + e;
                if (mf) mfLog(msg); else wnLog(msg);
            }
        });
    }

    private void mfLog(String s) { appendTo(mfOutput, s); }

    private void wnLog(String s) { appendTo(wnLog, s); }

    private void appendTo(TextView tv, String s) {
        runOnUiThread(() -> tv.append(s + "\n\n"));
    }

    // =====================================================================
    // Small UI helpers
    // =====================================================================

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static String text(EditText e) {
        return e.getText().toString().trim();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private LinearLayout vertical() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(0, 0, 0, dp(24));
        return l;
    }

    private View scroll(View child) {
        ScrollView s = new ScrollView(this);
        s.addView(child);
        return s;
    }

    private LinearLayout row(View... views) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        for (View v : views) {
            l.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return l;
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(0, dp(6), 0, 0);
        return t;
    }

    private LinearLayout labeled(String s, View v) {
        LinearLayout l = vertical();
        l.setPadding(0, 0, dp(6), 0);
        l.addView(label(s));
        l.addView(v);
        return l;
    }

    private EditText edit(String hint, String value, int inputType) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setInputType(inputType);
        e.setSingleLine(true);
        return e;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private Spinner spinner(String[] items) {
        Spinner s = new Spinner(this);
        s.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        return s;
    }

    private TextView monoText() {
        TextView t = new TextView(this);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextSize(12);
        t.setTextIsSelectable(true);
        t.setPadding(0, dp(8), 0, 0);
        return t;
    }
}
