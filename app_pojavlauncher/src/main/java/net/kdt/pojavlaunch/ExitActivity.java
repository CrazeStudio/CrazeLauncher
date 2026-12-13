package net.kdt.pojavlaunch;

import static net.kdt.pojavlaunch.Tools.shareLog;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.widget.Toast;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

import androidx.annotation.Keep;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import git.artdeell.mojo.R;

@Keep
public class ExitActivity extends AppCompatActivity {

    @SuppressLint("StringFormatInvalid") //invalid on some translations but valid on most, cant fix that atm
    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int code = -1;
        boolean isSignal = false;
        Bundle extras = getIntent().getExtras();
        if(extras != null) {
            code = extras.getInt("code",-1);
            isSignal = extras.getBoolean("isSignal", false);
        }

        String message = isSignal ? getString(R.string.mcn_abort_title) : getString(R.string.mcn_exit_title, code);

        new AlertDialog.Builder(this)
                .setMessage(message)
                .setPositiveButton(R.string.main_share_logs, (dialog, which) -> shareLog(this))
                .setNeutralButton(android.R.string.copy, (dialog, which) -> copyCrashInfo(message))
                .setNegativeButton(android.R.string.ok, null)
            .setOnDismissListener(dialog -> ExitActivity.this.finish())
                .show();
    }

    private void copyCrashInfo(String message) {
        StringBuilder sb = new StringBuilder(message);
        File logFile = new File(Tools.DIR_GAME_HOME, "latestlog.txt");
        if (logFile.exists() && logFile.isFile()) {
            try (RandomAccessFile raf = new RandomAccessFile(logFile, "r")) {
                long len = raf.length();
                long start = Math.max(0, len - 8192);
                raf.seek(start);
                byte[] buf = new byte[(int) (len - start)];
                raf.readFully(buf);
                String tail = new String(buf, StandardCharsets.UTF_8);
                if (start > 0) {
                    int firstNewline = tail.indexOf('\n');
                    if (firstNewline >= 0 && firstNewline + 1 < tail.length()) {
                        tail = tail.substring(firstNewline + 1);
                    }
                }
                if (!tail.isEmpty()) {
                    sb.append("\n\n").append(tail);
                }
            } catch (Throwable ignored) {
            }
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Crash Log", sb.toString()));
            Toast.makeText(this, android.R.string.copy, Toast.LENGTH_SHORT).show();
        }
    }
    
    @SuppressWarnings("unused") //used by native jre_launcher_new
    public static void showExitMessage(Context ctx, int code, boolean isSignal) {
        if((!isSignal && code == 0)) {
            if(ctx != null) Tools.restartLauncherActivity(ctx);
            System.exit(0);
            return;
        }

        Object lock = new Object();
        Tools.runOnUiThread(()->{
            Intent i = new Intent(ctx,ExitActivity.class);
            i.putExtra("code",code);
            i.putExtra("isSignal", isSignal);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            synchronized (lock) {
                lock.notify();
            }
        });
        synchronized (lock) {
            try {
                lock.wait();
            } catch (InterruptedException e) {
                Log.e("ExitActivity", "Waiting on lock failed: "+e);
            }
        }
        System.exit(0);
    }

}
