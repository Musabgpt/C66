package dev.newal.code.lite;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.system.Os;
import android.util.Base64;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Puts NewAl Code on the phone and starts it.
 *
 * The APK carries programs in its native library folder, the only place Android lets an app run programs from:
 * libnewalpy.so (python), libllama-server.so (and a faster build for CPUs with dot-product instructions), and
 * Python's own libraries. Its assets carry Python's standard library, NewAl Code and the certificate list, which are
 * unpacked into the app's files once per version. NewAl Code then runs as `python -m newal_code app` and the
 * WebView shows its interface, as on a computer.
 */
final class Setup {
    static final int PORT = 8795;
    static final String UPDATE_COMPAT = "action125-python314-v1";

    final Context ctx;
    final File files, home, python, app, bin, log;
    final String libDir, abi;

    Setup(Context c) {
        ctx = c;
        files = c.getFilesDir();
        home = new File(files, "home");
        python = new File(files, "python");
        app = new File(files, "app");
        bin = new File(files, "bin");
        log = new File(files, "newal.log");
        libDir = c.getApplicationInfo().nativeLibraryDir;
        abi = Build.SUPPORTED_ABIS[0];
    }

    /**
     * The app's key: NewAl Code's server and the phone server answer only requests that carry it (other apps on the
     * phone can reach 127.0.0.1 too). Made once, kept in the app's own files.
     */
    String key() {
        File f = new File(files, "server-key");
        try {
            String k = read(f);
            if (k.length() >= 16) {
                return k;
            }
        } catch (IOException ignored) {
        }
        byte[] b = new byte[24];
        new SecureRandom().nextBytes(b);
        String k = Base64.encodeToString(b, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
        try {
            write(f, k);
        } catch (IOException ignored) {
        }
        return k;
    }

    /** Unpacks the assets when this version of the app has not yet. */
    void prepare() throws IOException {
        String version;
        try {
            PackageInfo p = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            version = p.versionName + "/" + p.lastUpdateTime;
        } catch (Exception e) {
            version = "?";
        }
        File marker = new File(files, "installed.txt");
        if (marker.exists() && version.equals(read(marker))
                && new File(app, "newal_code/server.py").isFile()
                && new File(python, "lib/python3.14/encodings/__init__.py").isFile()
                && new File(python, "cacert.pem").isFile()) {
            BusyBoxApplets.install(bin, new File(libDir, "libbusybox.so"));
            return;
        }
        delete(python);
        delete(app);
        unzip("python-stdlib.zip", python);
        unzip("python-dynload-" + abi + ".zip", new File(python, "lib/python3.14/lib-dynload"));
        unzip("newal_code.zip", app);
        unzip("python-extra.zip", app);         // dulwich and urllib3: git on the phone
        copy("cacert.pem", new File(python, "cacert.pem"));
        // `python3`, `python` and `git` for the agent's commands: links to the program in the native library folder
        // (called as git, it is NewAl Code's git).
        bin.mkdirs();
        for (String name : new String[] {"python3", "python", "git"}) {
            File link = new File(bin, name);
            link.delete();
            try {
                Os.symlink(libDir + "/libnewalpy.so", link.getPath());
            } catch (Exception ignored) {
                // no links on this storage: the agent still has sh and the tools
            }
        }
        // Make the curated BusyBox applets first on the agent's PATH automatically.
        // /system/bin/sh remains the shell; Python, git and permissions are unchanged.
        BusyBoxApplets.install(bin, new File(libDir, "libbusybox.so"));
        File sample = new File(home, "projects/hello");
        if (!sample.exists() && sample.mkdirs()) {
            write(new File(sample, "README.md"), "# hello\n\nA first project for NewAl Code Lite. Ask it to write "
                    + "a Python script here, run it and explain it.\n");
        }
        write(marker, version);
    }

    /** The llama-server build for this CPU (the dot-product build where the CPU has those instructions). */
    String llamaServer() {
        File fast = new File(libDir, "libllama-server-dotprod.so");
        if (fast.exists() && cpuFeatures().contains(" asimddp")) {
            return fast.getPath();
        }
        return new File(libDir, "libllama-server.so").getPath();
    }

    Process start() throws IOException {
        ProcessBuilder pb = new ProcessBuilder(libDir + "/libnewalpy.so", "-m", "newal_code", "app",
                "--port", String.valueOf(PORT), "--no-browser");
        Map<String, String> env = pb.environment();
        env.put("HOME", home.getPath());
        env.put("PYTHONHOME", python.getPath());
        String packagedBuild = String.valueOf(BuildConfig.VERSION_CODE);
        // The signed APK supplies the interpreter and its permission policy. Learned workflow programs
        // run inside the packaged interpreter and never become import paths, including on legacy upgrades.
        env.remove("NEWAL_ACTIVE_REVISION");
        env.put("PYTHONPATH", app.getPath());
        env.put("PYTHONSAFEPATH", "1");
        env.put("PYTHONNOUSERSITE", "1");
        env.put("NEWAL_WORKFLOW_ENGINE", "1");
        env.put("NEWAL_PACKAGED_BUILD", packagedBuild);
        env.put("NEWAL_UPDATE_COMPAT", UPDATE_COMPAT);
        env.put("NEWAL_PACKAGED_ENGINE", app.getPath());
        env.put("PYTHONUNBUFFERED", "1");
        // Python on Android has no time zone and counts in UTC; with the phone's zone it tells the model the real
        // local time (connectors/clock.py) and reads a reminder's "9:00" as 9:00 here.
        env.put("TZ", java.util.TimeZone.getDefault().getID());
        env.put("NEWAL_CODE_HOME", new File(home, ".newal-code").getPath());
        env.put("NEWAL_LLAMA_SERVER", llamaServer());
        File busyboxLibrary = new File(libDir, "libbusybox.so");
        if (BusyBoxApplets.ready(bin, busyboxLibrary)) {
            env.put("NEWAL_BUSYBOX", new File(bin, "busybox").getAbsolutePath());
            env.put("NEWAL_BUSYBOX_AUTO", "1");
        }
        // Toybox ships with Android itself. Use its system executable instead
        // of shipping duplicate native binaries or pretending to gain root.
        File systemToybox = new File("/system/bin/toybox");
        if (systemToybox.canExecute()) {
            env.put("NEWAL_TOYBOX", systemToybox.getAbsolutePath());
        }
        env.put("LD_LIBRARY_PATH", libDir);
        env.put("SSL_CERT_FILE", new File(python, "cacert.pem").getPath());
        env.put("TMPDIR", ctx.getCacheDir().getPath());
        env.put("NEWAL_SERVER_KEY", key());
        env.put("NEWAL_PHONE_URL", "http://127.0.0.1:" + PhoneServer.PORT);
        env.put("NEWAL_PHONE_KEY", key());
        env.put("NEWAL_TERMUX_PORT", String.valueOf(Termux.PORT));
        env.put("NEWAL_PHONE_PORT", String.valueOf(PhoneServer.PORT));
        env.put("NEWAL_TERMUX_PROFILE", "preview");
        // NewAl-Cloud: Action #43 agent/runtime is unchanged; only the model/API heart is replaced.
        File cfg = new File(home, ".newal-code/config.json");
        if (!cfg.exists()) {
            cfg.getParentFile().mkdirs();
            write(cfg, "{\n" +
                    " \"model\": \"kilo-auto/free\",\n" +
                    " \"models\": { \"kilo-auto/free\": {\"id\":\"kilo-auto/free\",\"name\":\"FreeLLMAPI • Auto Free\",\"provider\":\"openai\",\"base_url\":\"https://api.kilo.ai/api/gateway\",\"model\":\"kilo-auto/free\",\"api_key\":\"\",\"context\":256000} },\n" +
                    " \"mode\": \"auto-edit\", \"verify\": true, \"test_after_edit\": true, \"auto_context\": true, \"web\": true\n}");
        }
        // The phone's shared storage: its GGUF files are models once the user lets the app read it.
        env.put("NEWAL_SHARED_STORAGE", android.os.Environment.getExternalStorageDirectory().getPath());
        String path = System.getenv("PATH");
        env.put("PATH", bin.getPath() + ":" + (path != null ? path : "/system/bin"));
        home.mkdirs();
        pb.directory(home);
        pb.redirectErrorStream(true);
        pb.redirectOutput(log);
        return pb.start();
    }

    /** Run the packaged learning checks without starting the UI, a model or either HTTP server. */
    Process startMaintenance() throws IOException {
        ProcessBuilder pb = new ProcessBuilder(libDir + "/libnewalpy.so", "-m", "newal_code.skill_maintenance");
        Map<String, String> env = pb.environment();
        env.put("HOME", home.getPath());
        env.put("NEWAL_CODE_HOME", new File(home, ".newal-code").getPath());
        env.put("PYTHONHOME", python.getPath());
        env.put("PYTHONPATH", app.getPath());
        env.put("PYTHONSAFEPATH", "1");
        env.put("PYTHONNOUSERSITE", "1");
        env.put("NEWAL_PACKAGED_ENGINE", app.getPath());
        env.put("NEWAL_PACKAGED_BUILD", String.valueOf(BuildConfig.VERSION_CODE));
        env.put("NEWAL_WORKFLOW_ENGINE", "1");
        env.put("LD_LIBRARY_PATH", libDir);
        env.put("TMPDIR", ctx.getCacheDir().getPath());
        env.remove("NEWAL_ACTIVE_REVISION");
        pb.directory(home);
        pb.redirectErrorStream(true);
        pb.redirectOutput(new File(ctx.getCacheDir(), "maintenance.log"));
        return pb.start();
    }

    String logTail() {
        try {
            String s = read(log);
            return s.length() > 4000 ? s.substring(s.length() - 4000) : s;
        } catch (IOException e) {
            return "";
        }
    }

    // ---------------------------------------------------------------------------------------------- helpers

    private static String cpuFeatures() {
        try {
            for (String line : read(new File("/proc/cpuinfo")).split("\n")) {
                if (line.startsWith("Features")) {
                    return " " + line.substring(line.indexOf(':') + 1).trim() + " ";
                }
            }
        } catch (IOException ignored) {
        }
        return "";
    }

    private void unzip(String asset, File dest) throws IOException {
        dest.mkdirs();
        String top = dest.getCanonicalPath() + File.separator;
        try (ZipInputStream z = new ZipInputStream(ctx.getAssets().open(asset))) {
            byte[] buf = new byte[65536];
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                File out = new File(dest, e.getName());
                if (!out.getCanonicalPath().startsWith(top)) {
                    throw new IOException("bad entry " + e.getName());
                }
                if (e.isDirectory()) {
                    out.mkdirs();
                    continue;
                }
                out.getParentFile().mkdirs();
                try (OutputStream o = new FileOutputStream(out)) {
                    for (int n; (n = z.read(buf)) > 0; ) {
                        o.write(buf, 0, n);
                    }
                }
            }
        }
    }

    private void copy(String asset, File out) throws IOException {
        out.getParentFile().mkdirs();
        try (InputStream in = ctx.getAssets().open(asset); OutputStream o = new FileOutputStream(out)) {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) {
                o.write(buf, 0, n);
            }
        }
    }

    static String read(File f) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f),
                StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString().trim();
    }

    private static void write(File f, String text) throws IOException {
        try (OutputStream o = new FileOutputStream(f)) {
            o.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void delete(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                delete(k);
            }
        }
        f.delete();
    }
}
