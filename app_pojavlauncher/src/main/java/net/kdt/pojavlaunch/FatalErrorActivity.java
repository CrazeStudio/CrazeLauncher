package net.kdt.pojavlaunch;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import git.artdeell.mojo.R;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

public class FatalErrorActivity extends AppCompatActivity {
    private static final int MAX_CRASH_REPORT_BYTES = 64 * 1024;
    private static final int MAX_GAME_LOG_BYTES = 384 * 1024;
    private String mReport = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_fatal_error);

        TextView reportView = findViewById(R.id.fatal_error_report);
        TextView copyButton = findViewById(R.id.fatal_error_copy);
        TextView shareButton = findViewById(R.id.fatal_error_share);
        String savePath = getIntent().getStringExtra("savePath");
        String fallbackReport = getIntent().getStringExtra("fallbackReport");

        copyButton.setEnabled(false);
        shareButton.setEnabled(false);
        copyButton.setOnClickListener(view -> copyReport());
        shareButton.setOnClickListener(view -> shareReport());
        findViewById(R.id.fatal_error_close).setOnClickListener(view -> finish());
        findViewById(R.id.fatal_error_restart).setOnClickListener(view -> restartLauncher());

        reportView.setText(R.string.fatal_error_loading);
        Thread reportLoader = new Thread(() -> {
            String report = loadReport(savePath, fallbackReport);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                mReport = report;
                reportView.setText(report);
                copyButton.setEnabled(true);
                shareButton.setEnabled(true);
            });
        }, "CrashReportLoader");
        reportLoader.setDaemon(true);
        reportLoader.start();
    }

    private String loadReport(String requestedCrashPath, String fallbackReport) {
        StringBuilder report = new StringBuilder();
        File crashFile = resolveCrashFile(requestedCrashPath);
        String savedCrash = readFile(crashFile, MAX_CRASH_REPORT_BYTES, false);
        if (!savedCrash.isEmpty()) {
            report.append(getString(R.string.fatal_error_crash_section)).append('\n');
            if (crashFile.length() > MAX_CRASH_REPORT_BYTES) {
                report.append(getString(R.string.fatal_error_truncated)).append('\n');
            }
            report.append(savedCrash.trim());
        } else if (fallbackReport != null && !fallbackReport.trim().isEmpty()) {
            report.append(getString(R.string.fatal_error_exception_section)).append('\n');
            report.append(fallbackReport.trim());
        }

        File gameLog = resolveGameLogFile();
        String savedLog = readFile(gameLog, MAX_GAME_LOG_BYTES, true);
        if (!savedLog.isEmpty()) {
            if (report.length() > 0) report.append("\n\n");
            report.append(getString(R.string.fatal_error_game_log_section)).append('\n');
            if (gameLog.length() > MAX_GAME_LOG_BYTES) {
                report.append(getString(R.string.fatal_error_truncated)).append('\n');
            }
            report.append(savedLog.trim());
        }

        if (report.length() == 0) {
            report.append(getString(R.string.fatal_error_no_report));
        }
        return report.toString();
    }

    private File resolveCrashFile(String requestedPath) {
        if (requestedPath != null) {
            File requested = new File(requestedPath);
            if ("latestcrash.txt".equals(requested.getName()) && requested.isFile()
                    && isKnownStorageRoot(requested.getParentFile())) {
                return requested;
            }
        }
        File external = fileInRoot(Tools.DIR_GAME_HOME, "latestcrash.txt");
        if (external != null && external.isFile()) return external;
        return fileInRoot(Tools.DIR_DATA, "latestcrash.txt");
    }

    private File resolveGameLogFile() {
        return fileInRoot(Tools.DIR_GAME_HOME, "latestlog.txt");
    }

    private boolean isKnownStorageRoot(File candidate) {
        if (candidate == null) return false;
        return samePath(candidate, Tools.DIR_GAME_HOME) || samePath(candidate, Tools.DIR_DATA);
    }

    private boolean samePath(File candidate, String rootPath) {
        if (rootPath == null || rootPath.isEmpty()) return false;
        try {
            return candidate.getCanonicalFile().equals(new File(rootPath).getCanonicalFile());
        } catch (IOException ignored) {
            return candidate.getAbsoluteFile().equals(new File(rootPath).getAbsoluteFile());
        }
    }

    private File fileInRoot(String rootPath, String name) {
        return rootPath == null || rootPath.isEmpty() ? null : new File(rootPath, name);
    }

    private String readFile(File file, int maxBytes, boolean readTail) {
        if (file == null || !file.isFile() || !file.canRead()) return "";
        try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
            long length = input.length();
            long start = readTail ? Math.max(0, length - maxBytes) : 0;
            int size = (int) Math.min(maxBytes, length - start);
            byte[] bytes = new byte[size];
            input.seek(start);
            input.readFully(bytes);
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException | SecurityException error) {
            Log.w("FatalErrorActivity", "Unable to read " + file.getName(), error);
            return "";
        }
    }

    private void copyReport() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            Toast.makeText(this, R.string.fatal_error_copy_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.error_fatal), mReport));
        Toast.makeText(this, R.string.fatal_error_copy_done, Toast.LENGTH_SHORT).show();
    }

    private void shareReport() {
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.fatal_error_share_subject));
        shareIntent.putExtra(Intent.EXTRA_TEXT, mReport);
        try {
            startActivity(Intent.createChooser(shareIntent, getString(R.string.fatal_error_share)));
        } catch (android.content.ActivityNotFoundException error) {
            Toast.makeText(this, R.string.fatal_error_share_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void restartLauncher() {
        Intent intent = new Intent(this, LauncherActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    public static void showError(Context context, String savePath, boolean storageAllow, Throwable throwable) {
        Intent fatalErrorIntent = new Intent(context, FatalErrorActivity.class);
        fatalErrorIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK);
        fatalErrorIntent.putExtra("savePath", savePath);
        fatalErrorIntent.putExtra("storageAllow", storageAllow);
        String stackTrace = throwable == null ? "" : Log.getStackTraceString(throwable);
        if (stackTrace.length() > MAX_CRASH_REPORT_BYTES) {
            stackTrace = stackTrace.substring(0, MAX_CRASH_REPORT_BYTES);
        }
        fatalErrorIntent.putExtra("fallbackReport", stackTrace);
        context.startActivity(fatalErrorIntent);
    }
}
