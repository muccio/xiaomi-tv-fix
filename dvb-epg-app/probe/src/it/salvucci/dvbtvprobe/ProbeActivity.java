package it.salvucci.dvbtvprobe;

import android.app.Activity;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Color;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.media.tv.TvView;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

public class ProbeActivity extends Activity {
    private static final String TAG = "DvbProbe";
    private static final String DVB_INPUT = "com.mediatek.dtv.tvinput.dvbtuner/.DvbTvInputService/HW0";
    private TvView tvView;
    private TextView statusView;
    private final StringBuilder sb = new StringBuilder();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(Color.parseColor("#10141C"));
        root.setPadding(32, 32, 32, 32);

        statusView = new TextView(this);
        statusView.setTextColor(Color.WHITE);
        statusView.setTextSize(14f);
        statusView.setGravity(Gravity.TOP | Gravity.START);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        leftLp.rightMargin = 24;
        root.addView(statusView, leftLp);

        FrameLayout previewBox = new FrameLayout(this);
        previewBox.setBackgroundColor(Color.BLACK);
        tvView = new TvView(this);
        previewBox.addView(tvView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        root.addView(previewBox, rightLp);

        setContentView(root);

        tvView.setCallback(new TvView.TvInputCallback() {
            @Override
            public void onConnectionFailed(String inputId) {
                logLine("CALLBACK onConnectionFailed: " + inputId);
            }

            @Override
            public void onDisconnected(String inputId) {
                logLine("CALLBACK onDisconnected: " + inputId);
            }

            @Override
            public void onChannelRetuned(String inputId, Uri channelUri) {
                logLine("CALLBACK onChannelRetuned: " + channelUri);
            }

            @Override
            public void onVideoAvailable(String inputId) {
                logLine("CALLBACK *** onVideoAvailable! *** " + inputId);
            }

            @Override
            public void onVideoUnavailable(String inputId, int reason) {
                logLine("CALLBACK onVideoUnavailable: reason=" + reason);
            }
        });

        runDiagnostics();
    }

    private void logLine(String msg) {
        Log.i(TAG, msg);
        runOnUiThread(() -> {
            sb.append(msg).append('\n');
            statusView.setText(sb.toString());
        });
    }

    private void runDiagnostics() {
        logLine("=== DVB TIF PROBE ===");

        // 1. Check visible TvInputs
        boolean foundDvb = false;
        try {
            TvInputManager tim = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
            List<TvInputInfo> list = tim.getTvInputList();
            logLine("TvInputs count: " + list.size());
            for (TvInputInfo info : list) {
                logLine("  input: " + info.getId());
                if (DVB_INPUT.equals(info.getId())) {
                    foundDvb = true;
                }
            }
        } catch (Throwable t) {
            logLine("ERROR getTvInputList: " + t);
        }
        logLine("DVB_INPUT found: " + foundDvb);

        // 2. Check READ_TV_LISTINGS & Channels query
        Uri firstChannelUri = null;
        try {
            Uri uri = TvContract.buildChannelsUriForInput(DVB_INPUT);
            String[] proj = new String[] {
                    TvContract.Channels._ID,
                    TvContract.Channels.COLUMN_DISPLAY_NUMBER,
                    TvContract.Channels.COLUMN_DISPLAY_NAME,
                    TvContract.Channels.COLUMN_BROWSABLE
            };
            Cursor c = getContentResolver().query(uri, proj, null, null, null);
            if (c == null) {
                logLine("Channels(byInput) cursor == null");
            } else {
                logLine("Channels(byInput) count: " + c.getCount());
                int shown = 0;
                while (c.moveToNext() && shown < 10) {
                    long id = c.getLong(0);
                    String num = c.getString(1);
                    String name = c.getString(2);
                    int br = c.getInt(3);
                    logLine("  ch id=" + id + " LCN=" + num + " name=" + name + " browsable=" + br);
                    if (firstChannelUri == null) {
                        firstChannelUri = TvContract.buildChannelUri(id);
                    }
                    shown++;
                }
                c.close();
            }
        } catch (Throwable t) {
            logLine("ERROR Channels(byInput): " + t);
        }

        // 3. Also test Channels.CONTENT_URI directly
        try {
            Cursor c2 = getContentResolver().query(TvContract.Channels.CONTENT_URI,
                    new String[] { TvContract.Channels._ID, TvContract.Channels.COLUMN_INPUT_ID, TvContract.Channels.COLUMN_DISPLAY_NUMBER, TvContract.Channels.COLUMN_DISPLAY_NAME },
                    null, null, null);
            if (c2 == null) {
                logLine("Channels(ALL) cursor == null");
            } else {
                logLine("Channels(ALL) count: " + c2.getCount());
                if (firstChannelUri == null && c2.moveToFirst()) {
                    long id = c2.getLong(0);
                    firstChannelUri = TvContract.buildChannelUri(id);
                    logLine("  first ALL ch: id=" + id + " in=" + c2.getString(1) + " LCN=" + c2.getString(2) + " " + c2.getString(3));
                }
                c2.close();
            }
        } catch (Throwable t) {
            logLine("ERROR Channels(ALL): " + t);
        }

        // 4. Check Programs count
        try {
            Cursor p = getContentResolver().query(TvContract.Programs.CONTENT_URI,
                    new String[] { TvContract.Programs._ID, TvContract.Programs.COLUMN_CHANNEL_ID, TvContract.Programs.COLUMN_TITLE },
                    null, null, null);
            if (p == null) {
                logLine("Programs cursor == null");
            } else {
                logLine("Programs count: " + p.getCount());
                if (p.moveToFirst()) {
                    logLine("  sample prog: ch=" + p.getLong(1) + " title=" + p.getString(2));
                }
                p.close();
            }
        } catch (Throwable t) {
            logLine("ERROR Programs: " + t);
        }

        // 5. Try tuning known DVB channel 2030 (Italia1 HD) or first discovered channel
        Uri tuneUri = (firstChannelUri != null)
                ? firstChannelUri
                : Uri.parse("content://android.media.tv/channel/2030");
        logLine("TUNING TvView -> " + tuneUri);
        try {
            tvView.tune(DVB_INPUT, tuneUri);
            logLine("tvView.tune() invoked OK");
        } catch (Throwable t) {
            logLine("ERROR tvView.tune(): " + t);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (tvView != null) {
            tvView.reset();
        }
    }
}
