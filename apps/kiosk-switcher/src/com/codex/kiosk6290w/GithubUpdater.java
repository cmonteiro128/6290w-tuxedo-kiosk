package com.codex.kiosk6290w;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/**
 * Self-updater for 6290W Kiosk Switcher pulling from the public GitHub repo:
 *   https://github.com/cmonteiro128/6290w-tuxedo-kiosk
 *
 * Checks both GitHub Releases (/releases/latest) and the main branch manifest + APK,
 * verifies SHA-256 (when available) and APK signing certificate compatibility, and
 * installs silently via PackageInstaller.Session (using platform INSTALL_PACKAGES).
 */
public final class GithubUpdater {
    public static final String REPO_SLUG = "cmonteiro128/6290w-tuxedo-kiosk";
    private static final String API_LATEST_RELEASE =
            "https://api.github.com/repos/" + REPO_SLUG + "/releases/latest";
    private static final String RAW_MAIN_BASE =
            "https://raw.githubusercontent.com/" + REPO_SLUG + "/main";
    private static final String RAW_MANIFEST_URL =
            RAW_MAIN_BASE + "/apps/kiosk-switcher/AndroidManifest.xml";
    private static final String RAW_APK_URL =
            RAW_MAIN_BASE + "/artifacts/kiosk-switcher-6290w.apk";
    private static final String RAW_SHA256_URL =
            RAW_MAIN_BASE + "/SHA256SUMS";

    public static final String ACTION_INSTALL_STATUS = "com.codex.kiosk6290w.INSTALL_STATUS";
    private static final String APK_ASSET_NAME = "kiosk-switcher-6290w.apk";

    // Embedded ISRG Root X1 (Let's Encrypt, expires 2035) for older Android 7.x trust stores
    private static final String ISRG_ROOT_X1_PEM =
            "-----BEGIN CERTIFICATE-----\n" +
            "MIIFazCCA1OgAwIBAgIRAIIQz7DSQONZRGPgu2OCiwAwDQYJKoZIhvcNAQELBQAw\n" +
            "TzELMAkGA1UEBhMCVVMxKTAnBgNVBAoTIEludGVybmV0IFNlY3VyaXR5IFJlc2Vh\n" +
            "cmNoIEdyb3VwMRUwEwYDVQQDEwxJU1JHIFJvb3QgWDEwHhcNMTUwNjA0MTEwNDM4\n" +
            "WhcNMzUwNjA0MTEwNDM4WjBPMQswCQYDVQQGEwJVUzEpMCcGA1UEChMgSW50ZXJu\n" +
            "ZXQgU2VjdXJpdHkgUmVzZWFyY2ggR3JvdXAxFTATBgNVBAMTDElTUkcgUm9vdCBY\n" +
            "MTCCAiIwDQYJKoZIhvcNAQEBBQADggIPADCCAgoCggIBAK3oJHP0FDfzm54rVygc\n" +
            "h77ct984kIxuPOZXoHj3dcKi/vVqbvYATyjb3miGbESTtrFj/RQSa78f0uoxmyF+\n" +
            "0TM8ukj13Xnfs7j/EvEhmkvBioZxaUpmZmyPfjxwv60pIgbz5MDmgK7iS4+3mX6U\n" +
            "A5/TR5d8mUgjU+g4rk8Kb4Mu0UlXjIB0ttov0DiNewNwIRt18jA8+o+u3dpjq+sW\n" +
            "T8KOEUt+zwvo/7V3LvSye0rgTBIlDHCNAymg4VMk7BPZ7hm/ELNKjD+Jo2FR3qyH\n" +
            "B5T0Y3HsLuJvW5iB4YlcNHlsdu87kGJ55tukmi8mxdAQ4Q7e2RCOFvu396j3x+UC\n" +
            "B5iPNgiV5+I3lg02dZ77DnKxHZu8A/lJBdiB3QW0KtZB6awBdpUKD9jf1b0SHzUv\n" +
            "KBds0pjBqAlkd25HN7rOrFleaJ1/ctaJxQZBKT5ZPt0m9STJEadao0xAH0ahmbWn\n" +
            "OlFuhjuefXKnEgV4We0+UXgVCwOPjdAvBbI+e0ocS3MFEvzG6uBQE3xDk3SzynTn\n" +
            "jh8BCNAw1FtxNrQHusEwMFxIt4I7mKZ9YIqioymCzLq9gwQbooMDQaHWBfEbwrbw\n" +
            "qHyGO0aoSCqI3Haadr8faqU9GY/rOPNk3sgrDQoo//fb4hVC1CLQJ13hef4Y53CI\n" +
            "rU7m2Ys6xt0nUW7/vGT1M0NPAgMBAAGjQjBAMA4GA1UdDwEB/wQEAwIBBjAPBgNV\n" +
            "HRMBAf8EBTADAQH/MB0GA1UdDgQWBBR5tFnme7bl5AFzgAiIyBpY9umbbjANBgkq\n" +
            "hkiG9w0BAQsFAAOCAgEAVR9YqbyyqFDQDLHYGmkgJykIrGF1XIpu+ILlaS/V9lZL\n" +
            "ubhzEFnTIZd+50xx+7LSYK05qAvqFyFWhfFQDlnrzuBZ6brJFe+GnY+EgPbk6ZGQ\n" +
            "3BebYhtF8GaV0nxvwuo77x/Py9auJ/GpsMiu/X1+mvoiBOv/2X/qkSsisRcOj/KK\n" +
            "NFtY2PwByVS5uCbMiogziUwthDyC3+6WVwW6LLv3xLfHTjuCvjHIInNzktHCgKQ5\n" +
            "ORAzI4JMPJ+GslWYHb4phowim57iaztXOoJwTdwJx4nLCgdNbOhdjsnvzqvHu7Ur\n" +
            "TkXWStAmzOVyyghqpZXjFaH3pO3JLF+l+/+sKAIuvtd7u+Nxe5AW0wdeRlN8NwdC\n" +
            "jNPElpzVmbUq4JUagEiuTDkHzsxHpFKVK7q4+63SM1N95R1NbdWhscdCb+ZAJzVc\n" +
            "oyi3B43njTOQ5yOf+1CceWxG1bQVs5ZufpsMljq4Ui0/1lvh+wjChP4kqKOJ2qxq\n" +
            "4RgqsahDYVvTH9w7jXbyLeiNdd8XM2w9U/t7y0Ff/9yi0GE44Za4rF2LN9d11TPA\n" +
            "mRGunUHBcnWEvgJBQl9nJEiU0Zsnvgc/ubhPgXRR4Xq37Z0j4r7g1SgEEzwxA57d\n" +
            "emyPxgcYxn/eR44/KJ4EBs+lVDR3veyJm+kXQ99b21/+jh5Xos1AnX5iItreGCc=\n" +
            "-----END CERTIFICATE-----\n";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile SSLContext cachedSslContext;

    public static final class UpdateCandidate {
        public final String versionName;
        public final int versionCode;
        public final String apkUrl;
        public final String sha256; // optional lowercase hex
        public final String sourceLabel; // e.g. "GitHub Release v1.1.0" or "GitHub main"
        public final String notes;
        public final boolean isNewer;

        public UpdateCandidate(String versionName, int versionCode, String apkUrl,
                               String sha256, String sourceLabel, String notes, boolean isNewer) {
            this.versionName = versionName;
            this.versionCode = versionCode;
            this.apkUrl = apkUrl;
            this.sha256 = sha256;
            this.sourceLabel = sourceLabel;
            this.notes = notes;
            this.isNewer = isNewer;
        }
    }

    public interface CheckCallback {
        void onResult(UpdateCandidate candidate, String error);
    }

    public interface InstallCallback {
        void onProgress(String statusText);
        void onError(String error);
    }

    private GithubUpdater() {}

    public static String getInstalledVersionName(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "1.0.0";
        } catch (Throwable t) {
            return "unknown";
        }
    }

    public static int getInstalledVersionCode(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionCode;
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void checkForUpdatesAsync(final Context appCtx, final CheckCallback cb) {
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    maybeSyncClockIfPre2025(appCtx);
                    final UpdateCandidate result = checkInternal(appCtx);
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            cb.onResult(result, null);
                        }
                    });
                } catch (final Throwable t) {
                    Log.w(ChandelierBridge.TAG, "Update check failed: " + t, t);
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            cb.onResult(null, t.getMessage() != null ? t.getMessage() : t.toString());
                        }
                    });
                }
            }
        });
    }

    public static void downloadAndInstallAsync(final Context appCtx,
                                               final UpdateCandidate candidate,
                                               final InstallCallback cb) {
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    postProgress(cb, "Downloading v" + candidate.versionName + " from GitHub...");
                    File outApk = new File(appCtx.getCacheDir(), "kiosk-switcher-update.apk");
                    if (outApk.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        outApk.delete();
                    }
                    downloadToFile(candidate.apkUrl, outApk, cb);

                    if (candidate.sha256 != null && !candidate.sha256.isEmpty()) {
                        postProgress(cb, "Verifying SHA-256 checksum...");
                        String actualSha = sha256File(outApk);
                        if (!candidate.sha256.equalsIgnoreCase(actualSha)) {
                            //noinspection ResultOfMethodCallIgnored
                            outApk.delete();
                            throw new SecurityException("SHA-256 mismatch (expected "
                                    + candidate.sha256.substring(0, 12) + "..., got "
                                    + actualSha.substring(0, 12) + "...)");
                        }
                    }

                    postProgress(cb, "Verifying APK package & signature...");
                    verifyDownloadedApk(appCtx, outApk);

                    postProgress(cb, "Installing v" + candidate.versionName + "...");
                    ChandelierBridge.prefs(appCtx).edit()
                            .putBoolean(ChandelierBridge.KEY_REOPEN_UI_AFTER_UPDATE, true)
                            .putString(ChandelierBridge.KEY_LAST_UPDATED_VERSION, candidate.versionName)
                            .commit();

                    commitPackageInstallerSession(appCtx, outApk);
                    postProgress(cb, "Install committed — restarting Switcher...");
                } catch (final Throwable t) {
                    Log.e(ChandelierBridge.TAG, "Self-update failed: " + t, t);
                    ChandelierBridge.prefs(appCtx).edit()
                            .putBoolean(ChandelierBridge.KEY_REOPEN_UI_AFTER_UPDATE, false)
                            .apply();
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            cb.onError(t.getMessage() != null ? t.getMessage() : t.toString());
                        }
                    });
                }
            }
        });
    }

    private static void postProgress(final InstallCallback cb, final String msg) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                cb.onProgress(msg);
            }
        });
    }

    private static UpdateCandidate checkInternal(Context ctx) throws Exception {
        String curVerName = getInstalledVersionName(ctx);
        int curVerCode = getInstalledVersionCode(ctx);

        UpdateCandidate releaseCand = null;
        String releaseErr = null;
        try {
            releaseCand = fetchLatestReleaseCandidate(curVerName, curVerCode);
        } catch (Throwable t) {
            releaseErr = t.getMessage();
            Log.i(ChandelierBridge.TAG, "Release API check note: " + releaseErr);
        }

        UpdateCandidate mainCand = null;
        String mainErr = null;
        try {
            mainCand = fetchMainBranchCandidate(curVerName, curVerCode);
        } catch (Throwable t) {
            mainErr = t.getMessage();
            Log.i(ChandelierBridge.TAG, "Main branch check note: " + mainErr);
        }

        if (releaseCand == null && mainCand == null) {
            throw new Exception("Could not reach GitHub ("
                    + (releaseErr != null ? releaseErr : mainErr) + ")");
        }

        if (releaseCand != null && mainCand != null) {
            if (compareVersions(mainCand.versionName, releaseCand.versionName) > 0
                    || (compareVersions(mainCand.versionName, releaseCand.versionName) == 0
                        && mainCand.versionCode > releaseCand.versionCode)) {
                return mainCand;
            }
            return releaseCand;
        }
        return releaseCand != null ? releaseCand : mainCand;
    }

    private static UpdateCandidate fetchLatestReleaseCandidate(String curVerName, int curVerCode) throws Exception {
        String jsonText = httpGetString(API_LATEST_RELEASE, "application/vnd.github+json");
        JSONObject rel = new JSONObject(jsonText);
        if (rel.optBoolean("draft", false) || rel.optBoolean("prerelease", false)) {
            return null;
        }
        String rawTag = rel.optString("tag_name", "").trim();
        String ver = stripLeadingV(rawTag);
        if (ver.isEmpty()) return null;

        String notes = rel.optString("body", "").trim();
        String apkUrl = null;
        String sha256 = null;

        JSONArray assets = rel.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                String name = a.optString("name", "");
                if (APK_ASSET_NAME.equals(name) || (apkUrl == null && name.endsWith(".apk"))) {
                    apkUrl = a.optString("browser_download_url", null);
                    String digest = a.optString("digest", "");
                    if (digest.startsWith("sha256:") && digest.length() == 7 + 64) {
                        sha256 = digest.substring(7).toLowerCase(Locale.US);
                    }
                }
            }
        }
        if (apkUrl == null || apkUrl.isEmpty()) {
            // Release exists without attached APK binary; fall back to main branch check
            return null;
        }

        boolean newer = compareVersions(ver, curVerName) > 0;
        return new UpdateCandidate(
                ver,
                -1,
                apkUrl,
                sha256,
                "GitHub Release " + rawTag,
                notes,
                newer
        );
    }

    private static UpdateCandidate fetchMainBranchCandidate(String curVerName, int curVerCode) throws Exception {
        String manifestXml = httpGetString(RAW_MANIFEST_URL, "text/plain");
        String verName = extractRegex(manifestXml, "android:versionName\\s*=\\s*\"([^\"]+)\"");
        String verCodeStr = extractRegex(manifestXml, "android:versionCode\\s*=\\s*\"(\\d+)\"");
        if (verName == null || verName.isEmpty()) {
            throw new Exception("Could not parse remote AndroidManifest.xml");
        }
        int verCode = verCodeStr != null ? Integer.parseInt(verCodeStr) : -1;

        String sha256 = null;
        try {
            String sums = httpGetString(RAW_SHA256_URL, "text/plain");
            for (String line : sums.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.endsWith(APK_ASSET_NAME) && trimmed.length() >= 64) {
                    String candidateHash = trimmed.substring(0, 64);
                    if (candidateHash.matches("[0-9a-fA-F]{64}")) {
                        sha256 = candidateHash.toLowerCase(Locale.US);
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {}

        boolean newer = (verCode > 0 && curVerCode > 0)
                ? (verCode > curVerCode || compareVersions(verName, curVerName) > 0)
                : (compareVersions(verName, curVerName) > 0);

        return new UpdateCandidate(
                verName,
                verCode,
                RAW_APK_URL,
                sha256,
                "GitHub main (build " + (verCode > 0 ? verCode : "?") + ")",
                "",
                newer
        );
    }

    /**
     * If the 6290W cold-booted after a full power outage and its clock is still on
     * the 2013 factory epoch before VISTA-20P ECP sync, sync UTC time from an HTTP
     * Date header so TLS certificate notBefore checks don't fail.
     */
    public static void maybeSyncClockIfPre2025(Context ctx) {
        Calendar cal = Calendar.getInstance();
        if (cal.get(Calendar.YEAR) >= 2025) return;
        HttpURLConnection conn = null;
        try {
            URL url = new URL("http://connectivitycheck.gstatic.com/generate_204");
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setInstanceFollowRedirects(false);
            conn.connect();
            String dateHdr = conn.getHeaderField("Date");
            if (dateHdr != null && !dateHdr.isEmpty()) {
                SimpleDateFormat fmt = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
                Date parsed = fmt.parse(dateHdr);
                if (parsed != null && parsed.getTime() > 1735689600000L) {
                    AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
                    if (am != null) {
                        am.setTime(parsed.getTime());
                        Log.i(ChandelierBridge.TAG, "Synced pre-2025 clock from HTTP Date: " + dateHdr);
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(ChandelierBridge.TAG, "HTTP Date clock sync skipped: " + t);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static SSLContext getGithubSslContext() throws Exception {
        if (cachedSslContext != null) return cachedSslContext;
        synchronized (GithubUpdater.class) {
            if (cachedSslContext != null) return cachedSslContext;

            KeyStore combined = KeyStore.getInstance(KeyStore.getDefaultType());
            combined.load(null, null);

            // Load system + user CA certificates from AndroidCAStore
            KeyStore androidStore = KeyStore.getInstance("AndroidCAStore");
            androidStore.load(null, null);
            java.util.Enumeration<String> aliases = androidStore.aliases();
            int idx = 0;
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                java.security.cert.Certificate c = androidStore.getCertificate(alias);
                if (c != null) {
                    combined.setCertificateEntry("sys_" + (idx++), c);
                }
            }

            // Ensure ISRG Root X1 is always present even on older Android 7.0 ROMs
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            X509Certificate isrg = (X509Certificate) cf.generateCertificate(
                    new ByteArrayInputStream(ISRG_ROOT_X1_PEM.getBytes(StandardCharsets.UTF_8)));
            combined.setCertificateEntry("extra_isrg_x1", isrg);

            TrustManagerFactory tmf = TrustManagerFactory.getInstance(
                    TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(combined);

            SSLContext sc = SSLContext.getInstance("TLSv1.2");
            sc.init(null, tmf.getTrustManagers(), null);
            cachedSslContext = sc;
            return sc;
        }
    }

    private static HttpURLConnection openConnectionWithRedirects(String urlStr, String accept) throws Exception {
        String current = urlStr;
        for (int hop = 0; hop < 6; hop++) {
            URL url = new URL(current);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            if (conn instanceof HttpsURLConnection) {
                ((HttpsURLConnection) conn).setSSLSocketFactory(getGithubSslContext().getSocketFactory());
            }
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("User-Agent", "6290W-Kiosk-Switcher/1.1");
            if (accept != null) {
                conn.setRequestProperty("Accept", accept);
            }
            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isEmpty()) {
                    throw new Exception("Redirect without Location header");
                }
                current = new URL(url, loc).toString();
                continue;
            }
            return conn;
        }
        throw new Exception("Too many redirects");
    }

    private static String httpGetString(String urlStr, String accept) throws Exception {
        HttpURLConnection conn = openConnectionWithRedirects(urlStr, accept);
        try {
            int code = conn.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) != -1) {
                    bos.write(buf, 0, n);
                }
                in.close();
            }
            String body = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            if (code < 200 || code >= 300) {
                throw new Exception("HTTP " + code + " from " + new URL(urlStr).getHost());
            }
            return body;
        } finally {
            conn.disconnect();
        }
    }

    private static void downloadToFile(String urlStr, File dest, InstallCallback cb) throws Exception {
        HttpURLConnection conn = openConnectionWithRedirects(urlStr, "application/octet-stream");
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception("Download HTTP " + code);
            }
            int total = conn.getContentLength();
            InputStream in = conn.getInputStream();
            FileOutputStream out = new FileOutputStream(dest);
            try {
                byte[] buf = new byte[8192];
                int got = 0;
                int lastPct = -1;
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    got += n;
                    if (total > 0) {
                        int pct = (int) ((got * 100L) / total);
                        if (pct != lastPct && pct % 10 == 0) {
                            lastPct = pct;
                            postProgress(cb, "Downloading... " + pct + "%");
                        }
                    }
                }
                out.flush();
            } finally {
                try { out.close(); } catch (Throwable ignored) {}
                try { in.close(); } catch (Throwable ignored) {}
            }
        } finally {
            conn.disconnect();
        }
    }

    @SuppressWarnings("deprecation")
    private static void verifyDownloadedApk(Context ctx, File apkFile) throws Exception {
        if (!apkFile.exists() || apkFile.length() < 4096) {
            throw new Exception("Downloaded APK is empty or truncated");
        }
        PackageManager pm = ctx.getPackageManager();
        PackageInfo archive = pm.getPackageArchiveInfo(
                apkFile.getAbsolutePath(), PackageManager.GET_SIGNATURES);
        if (archive == null) {
            throw new Exception("Android could not parse downloaded APK");
        }
        if (!ctx.getPackageName().equals(archive.packageName)) {
            throw new SecurityException("Unexpected package name in APK: " + archive.packageName);
        }
        PackageInfo installed = pm.getPackageInfo(
                ctx.getPackageName(), PackageManager.GET_SIGNATURES);
        if (installed.signatures != null && installed.signatures.length > 0) {
            if (archive.signatures == null || archive.signatures.length == 0) {
                throw new SecurityException("Downloaded APK has no v1/v2 signature info");
            }
            Signature curSig = installed.signatures[0];
            boolean match = false;
            for (Signature s : archive.signatures) {
                if (curSig.equals(s)) {
                    match = true;
                    break;
                }
            }
            if (!match) {
                throw new SecurityException("Signing certificate mismatch — APK was not signed with the same platform key");
            }
        }
    }

    private static void commitPackageInstallerSession(Context ctx, File apkFile) throws Exception {
        PackageInstaller installer = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(ctx.getPackageName());
        params.setSize(apkFile.length());

        int sessionId = installer.createSession(params);
        PackageInstaller.Session session = null;
        boolean committed = false;
        try {
            session = installer.openSession(sessionId);
            OutputStream out = session.openWrite("base.apk", 0, apkFile.length());
            FileInputStream in = new FileInputStream(apkFile);
            try {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                session.fsync(out);
            } finally {
                try { in.close(); } catch (Throwable ignored) {}
                try { out.close(); } catch (Throwable ignored) {}
            }

            Intent statusIntent = new Intent(ctx, BootReceiver.class);
            statusIntent.setAction(ACTION_INSTALL_STATUS);
            PendingIntent pi = PendingIntent.getBroadcast(
                    ctx, sessionId, statusIntent, PendingIntent.FLAG_UPDATE_CURRENT);
            session.commit(pi.getIntentSender());
            committed = true;
        } finally {
            if (session != null) {
                try { session.close(); } catch (Throwable ignored) {}
            }
            if (!committed) {
                try { installer.abandonSession(sessionId); } catch (Throwable ignored) {}
            }
        }
    }

    private static String sha256File(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                md.update(buf, 0, n);
            }
        } finally {
            in.close();
        }
        byte[] dig = md.digest();
        StringBuilder sb = new StringBuilder(64);
        for (byte b : dig) {
            sb.append(String.format(Locale.US, "%02x", b & 0xff));
        }
        return sb.toString();
    }

    private static String stripLeadingV(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.startsWith("v") || t.startsWith("V")) {
            return t.substring(1);
        }
        return t;
    }

    public static int compareVersions(String a, String b) {
        String[] pa = stripLeadingV(a).split("[^0-9]+");
        String[] pb = stripLeadingV(b).split("[^0-9]+");
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int va = (i < pa.length && !pa[i].isEmpty()) ? Integer.parseInt(pa[i]) : 0;
            int vb = (i < pb.length && !pb[i].isEmpty()) ? Integer.parseInt(pb[i]) : 0;
            if (va != vb) return va > vb ? 1 : -1;
        }
        return 0;
    }

    private static String extractRegex(String text, String pattern) {
        Matcher m = Pattern.compile(pattern).matcher(text);
        return m.find() ? m.group(1) : null;
    }
}
