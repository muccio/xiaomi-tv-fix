package it.salvucci.dvbtv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.tv.TvContract;
import android.media.tv.TvView;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final String TAG = "DvbTvApp";
    private static final String DVB_INPUT = "com.mediatek.dtv.tvinput.dvbtuner/.DvbTvInputService/HW0";
    private static final String PREFS = "dvbtv_prefs";
    private static final String KEY_LAST_CH_ID = "last_channel_id";
    private static final String KEY_ONLY_EPG = "only_with_epg";

    // Palette
    private static final int BG_DARK = Color.parseColor("#0B1018");
    private static final int BG_CARD = Color.parseColor("#141C28");
    private static final int BG_SELECTED = Color.parseColor("#1F3557");
    private static final int ACCENT = Color.parseColor("#3B82F6");
    private static final int LIVE_GREEN = Color.parseColor("#22C55E");
    private static final int TEXT_PRIMARY = Color.parseColor("#F1F5F9");
    private static final int TEXT_SECONDARY = Color.parseColor("#94A3B8");
    private static final int TEXT_DIM = Color.parseColor("#64748B");

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final EpgRepository epgRepo = new EpgRepository();

    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.ITALY);
    private final SimpleDateFormat dayFmt = new SimpleDateFormat("EEE dd/MM", Locale.ITALY);

    // State
    private SharedPreferences prefs;
    private final List<TvChannelItem> allChannels = new ArrayList<>();
    private final List<TvChannelItem> visibleChannels = new ArrayList<>();
    private Map<String, List<EpgProgram>> epgMap = new HashMap<>();
    private boolean onlyWithEpg = false;
    private boolean isFullScreen = false;
    private boolean epgLoading = false;
    private boolean videoAvailable = false;

    private int tunedChannelIndex = -1;
    private long tunedChannelId = -1L;
    private int selectedChannelIndex = 0;
    private int selectedProgramIndex = 0;
    private List<EpgProgram> currentProgs = new ArrayList<>();

    private StringBuilder digitBuffer = new StringBuilder();
    private final Runnable digitTuneRunnable = this::tuneByDigitBuffer;
    private final Runnable hideBannerRunnable = this::hideZapBanner;
    private final Runnable clockRunnable = new Runnable() {
        @Override
        public void run() {
            updateClockAndLiveInfo();
            handler.postDelayed(this, 15_000L);
        }
    };

    // Views
    private FrameLayout root;
    private FrameLayout tvHost;
    private TvView tvView;
    private View previewFrameBorder;
    private LinearLayout guideRoot;
    private TextView headerStatusView;
    private TextView headerClockView;
    private TextView detailBadgeView;
    private TextView detailChannelView;
    private TextView detailTitleView;
    private TextView detailTimeView;
    private ProgressBar detailProgress;
    private TextView detailDescView;
    private TextView tvPreviewStatusView;
    private TextView channelHeaderView;
    private TextView programHeaderView;
    private ListView channelListView;
    private ListView programListView;
    private ChannelAdapter channelAdapter;
    private ProgramAdapter programAdapter;

    // Fullscreen overlays
    private LinearLayout zapBanner;
    private TextView zapLcnView;
    private TextView zapChannelView;
    private TextView zapNowTitleView;
    private TextView zapNowTimeView;
    private ProgressBar zapProgress;
    private TextView zapNextView;
    private TextView zapClockView;
    private TextView digitOsd;

    private int focusPane = 0; // 0 = channels, 1 = programs

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        onlyWithEpg = prefs.getBoolean(KEY_ONLY_EPG, false);
        tunedChannelId = prefs.getLong(KEY_LAST_CH_ID, -1L);

        buildUi();
        loadDvbChannels();
        applyVisibleChannels(false);

        if (!visibleChannels.isEmpty()) {
            int startIdx = findChannelIndexById(visibleChannels, tunedChannelId);
            if (startIdx < 0) startIdx = 0;
            selectedChannelIndex = startIdx;
            tuneChannel(visibleChannels.get(startIdx), false);
            channelListView.setSelection(startIdx);
            updateProgramsForSelectedChannel(true);
        }

        refreshEpg(false);
        handler.post(clockRunnable);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra("open_guide", false)) {
            setFullScreen(false);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (tunedChannelId > 0 && !visibleChannels.isEmpty()) {
            int idx = findChannelIndexById(visibleChannels, tunedChannelId);
            if (idx >= 0) {
                tuneChannel(visibleChannels.get(idx), true);
            }
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (tvView != null) {
            try {
                tvView.reset();
            } catch (Throwable t) {
                Log.w(TAG, "tvView.reset error", t);
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private GradientDrawable roundRect(int fillColor, int radiusDp, int strokeColor, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dp(radiusDp));
        if (strokePx > 0) d.setStroke(strokePx, strokeColor);
        return d;
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(BG_DARK);

        // 1. Live TvView host (positioned either in top-right preview or fullscreen)
        tvHost = new FrameLayout(this);
        tvHost.setBackgroundColor(Color.BLACK);
        tvView = new TvView(this);
        tvHost.addView(tvView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        tvPreviewStatusView = new TextView(this);
        tvPreviewStatusView.setText("Sintonizzazione DVB-T2...");
        tvPreviewStatusView.setTextColor(Color.parseColor("#CBD5E1"));
        tvPreviewStatusView.setTextSize(13f);
        tvPreviewStatusView.setGravity(Gravity.CENTER);
        tvPreviewStatusView.setBackgroundColor(Color.parseColor("#88000000"));
        tvHost.addView(tvPreviewStatusView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        root.addView(tvHost, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 2. Guide layout (transparent hole over top-right preview slot)
        guideRoot = new LinearLayout(this);
        guideRoot.setOrientation(LinearLayout.VERTICAL);
        root.addView(guideRoot, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Header bar
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setBackgroundColor(Color.parseColor("#EE0E1520"));
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(10), dp(20), dp(10));

        TextView brand = new TextView(this);
        brand.setText("DVB TV");
        brand.setTextColor(TEXT_PRIMARY);
        brand.setTextSize(19f);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setPadding(0, 0, dp(12), 0);
        header.addView(brand);

        TextView livePill = new TextView(this);
        livePill.setText("DECODER");
        livePill.setTextColor(Color.WHITE);
        livePill.setTextSize(10f);
        livePill.setTypeface(Typeface.DEFAULT_BOLD);
        livePill.setPadding(dp(7), dp(2), dp(7), dp(2));
        livePill.setBackground(roundRect(ACCENT, 4, 0, 0));
        header.addView(livePill);

        headerStatusView = new TextView(this);
        headerStatusView.setText("  EPG: caricamento...");
        headerStatusView.setTextColor(TEXT_SECONDARY);
        headerStatusView.setTextSize(12f);
        headerStatusView.setSingleLine(true);
        headerStatusView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        statusLp.leftMargin = dp(12);
        header.addView(headerStatusView, statusLp);

        headerClockView = new TextView(this);
        headerClockView.setText(timeFmt.format(new Date()));
        headerClockView.setTextColor(TEXT_PRIMARY);
        headerClockView.setTextSize(18f);
        headerClockView.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(headerClockView);

        guideRoot.addView(header, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));

        // Upper row: Details card (left) + transparent preview hole (right)
        LinearLayout upper = new LinearLayout(this);
        upper.setOrientation(LinearLayout.HORIZONTAL);
        upper.setBaselineAligned(false);
        LinearLayout.LayoutParams upperLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 44f);
        guideRoot.addView(upper, upperLp);

        LinearLayout detailCard = new LinearLayout(this);
        detailCard.setOrientation(LinearLayout.VERTICAL);
        detailCard.setBackgroundColor(BG_DARK);
        detailCard.setPadding(dp(20), dp(12), dp(16), dp(10));

        LinearLayout detailInner = new LinearLayout(this);
        detailInner.setOrientation(LinearLayout.VERTICAL);
        detailInner.setBackground(roundRect(BG_CARD, 10, Color.parseColor("#243247"), 1));
        detailInner.setPadding(dp(16), dp(12), dp(16), dp(12));

        LinearLayout chRow = new LinearLayout(this);
        chRow.setOrientation(LinearLayout.HORIZONTAL);
        chRow.setGravity(Gravity.CENTER_VERTICAL);

        detailBadgeView = new TextView(this);
        detailBadgeView.setText("--");
        detailBadgeView.setTextColor(Color.WHITE);
        detailBadgeView.setTextSize(13f);
        detailBadgeView.setTypeface(Typeface.DEFAULT_BOLD);
        detailBadgeView.setPadding(dp(8), dp(2), dp(8), dp(2));
        detailBadgeView.setBackground(roundRect(ACCENT, 5, 0, 0));
        chRow.addView(detailBadgeView);

        detailChannelView = new TextView(this);
        detailChannelView.setText("");
        detailChannelView.setTextColor(TEXT_SECONDARY);
        detailChannelView.setTextSize(14f);
        detailChannelView.setTypeface(Typeface.DEFAULT_BOLD);
        detailChannelView.setPadding(dp(10), 0, 0, 0);
        detailChannelView.setSingleLine(true);
        chRow.addView(detailChannelView);
        detailInner.addView(chRow);

        detailTitleView = new TextView(this);
        detailTitleView.setText("Seleziona un canale");
        detailTitleView.setTextColor(TEXT_PRIMARY);
        detailTitleView.setTextSize(19f);
        detailTitleView.setTypeface(Typeface.DEFAULT_BOLD);
        detailTitleView.setMaxLines(2);
        detailTitleView.setEllipsize(TextUtils.TruncateAt.END);
        detailTitleView.setPadding(0, dp(6), 0, dp(2));
        detailInner.addView(detailTitleView);

        detailTimeView = new TextView(this);
        detailTimeView.setText("");
        detailTimeView.setTextColor(Color.parseColor("#93C5FD"));
        detailTimeView.setTextSize(13f);
        detailInner.addView(detailTimeView);

        detailProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        detailProgress.setMax(100);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(5));
        pbLp.topMargin = dp(6);
        pbLp.bottomMargin = dp(6);
        detailInner.addView(detailProgress, pbLp);

        ScrollView descScroll = new ScrollView(this);
        detailDescView = new TextView(this);
        detailDescView.setTextColor(Color.parseColor("#CBD5E1"));
        detailDescView.setTextSize(13f);
        detailDescView.setLineSpacing(dp(2), 1f);
        descScroll.addView(detailDescView);
        detailInner.addView(descScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        detailCard.addView(detailInner, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        upper.addView(detailCard, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 56f));

        // Right transparent slot framed with border so TvView shows through cleanly
        FrameLayout previewSlot = new FrameLayout(this);
        previewFrameBorder = new View(this);
        previewFrameBorder.setBackground(roundRect(Color.TRANSPARENT, 6, Color.parseColor("#334155"), 2));
        FrameLayout.LayoutParams borderLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        borderLp.setMargins(dp(4), dp(12), dp(20), dp(10));
        previewSlot.addView(previewFrameBorder, borderLp);
        upper.addView(previewSlot, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 44f));

        // Lower row: Channels list (left) + Programs list (right)
        LinearLayout lower = new LinearLayout(this);
        lower.setOrientation(LinearLayout.HORIZONTAL);
        lower.setBackgroundColor(BG_DARK);
        lower.setPadding(dp(20), dp(6), dp(20), dp(4));
        guideRoot.addView(lower, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 56f));

        // Left column: Channels
        LinearLayout chCol = new LinearLayout(this);
        chCol.setOrientation(LinearLayout.VERTICAL);
        chCol.setPadding(0, 0, dp(10), 0);

        channelHeaderView = new TextView(this);
        channelHeaderView.setText("CANALI DVB-T");
        channelHeaderView.setTextColor(ACCENT);
        channelHeaderView.setTextSize(12f);
        channelHeaderView.setTypeface(Typeface.DEFAULT_BOLD);
        channelHeaderView.setPadding(dp(8), dp(2), 0, dp(4));
        chCol.addView(channelHeaderView);

        channelListView = new ListView(this);
        channelListView.setDivider(null);
        channelListView.setDividerHeight(dp(4));
        channelListView.setFocusable(false);
        channelListView.setSelector(android.R.color.transparent);
        channelAdapter = new ChannelAdapter();
        channelListView.setAdapter(channelAdapter);
        chCol.addView(channelListView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        lower.addView(chCol, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 44f));

        // Right column: Programmes timeline
        LinearLayout progCol = new LinearLayout(this);
        progCol.setOrientation(LinearLayout.VERTICAL);
        progCol.setPadding(dp(10), 0, 0, 0);

        programHeaderView = new TextView(this);
        programHeaderView.setText("PROGRAMMI");
        programHeaderView.setTextColor(TEXT_SECONDARY);
        programHeaderView.setTextSize(12f);
        programHeaderView.setTypeface(Typeface.DEFAULT_BOLD);
        programHeaderView.setPadding(dp(8), dp(2), 0, dp(4));
        progCol.addView(programHeaderView);

        programListView = new ListView(this);
        programListView.setDivider(null);
        programListView.setDividerHeight(dp(4));
        programListView.setFocusable(false);
        programListView.setSelector(android.R.color.transparent);
        programAdapter = new ProgramAdapter();
        programListView.setAdapter(programAdapter);
        progCol.addView(programListView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        lower.addView(progCol, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 56f));

        // Footer hints bar
        TextView footer = new TextView(this);
        footer.setText("  [▲/▼] Canali / Programmi    [◀/▶] Cambia colonna    [OK] Sintonizza / Schermo intero    [0–9] Numero    [MENU] Opzioni");
        footer.setTextColor(TEXT_SECONDARY);
        footer.setTextSize(12f);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setBackgroundColor(Color.parseColor("#EE0E1520"));
        guideRoot.addView(footer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(32)));

        // 3. Full-screen zap banner
        buildZapBanner();

        // 4. Direct channel digit OSD
        digitOsd = new TextView(this);
        digitOsd.setTextColor(Color.WHITE);
        digitOsd.setTextSize(34f);
        digitOsd.setTypeface(Typeface.DEFAULT_BOLD);
        digitOsd.setPadding(dp(22), dp(10), dp(22), dp(10));
        digitOsd.setBackground(roundRect(Color.parseColor("#DD0E1520"), 10, ACCENT, 2));
        digitOsd.setVisibility(View.GONE);
        FrameLayout.LayoutParams dLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        dLp.setMargins(0, dp(36), dp(42), 0);
        root.addView(digitOsd, dLp);

        setContentView(root);

        // Setup TvView callbacks
        tvView.setCallback(new TvView.TvInputCallback() {
            @Override
            public void onConnectionFailed(String inputId) {
                Log.w(TAG, "TvView onConnectionFailed: " + inputId);
                runOnUiThread(() -> {
                    videoAvailable = false;
                    tvPreviewStatusView.setText("Tuner DVB non disponibile");
                    tvPreviewStatusView.setVisibility(View.VISIBLE);
                });
            }

            @Override
            public void onDisconnected(String inputId) {
                Log.w(TAG, "TvView onDisconnected: " + inputId);
                runOnUiThread(() -> {
                    videoAvailable = false;
                    tvPreviewStatusView.setText("Segnale interrotto");
                    tvPreviewStatusView.setVisibility(View.VISIBLE);
                });
            }

            @Override
            public void onVideoAvailable(String inputId) {
                runOnUiThread(() -> {
                    videoAvailable = true;
                    tvPreviewStatusView.setVisibility(View.GONE);
                });
            }

            @Override
            public void onVideoUnavailable(String inputId, int reason) {
                runOnUiThread(() -> {
                    videoAvailable = false;
                    String msg;
                    if (reason == 1) msg = "Sintonizzazione...";
                    else if (reason == 2) msg = "Segnale debole / assente";
                    else if (reason == 3) msg = "Buffering...";
                    else msg = "Video non disponibile (" + reason + ")";
                    tvPreviewStatusView.setText(msg);
                    tvPreviewStatusView.setVisibility(View.VISIBLE);
                });
            }
        });

        // Position TvView into the exact top-right preview slot once laid out
        previewFrameBorder.post(this::applyVideoBounds);
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> applyVideoBounds());
    }

    private void buildZapBanner() {
        zapBanner = new LinearLayout(this);
        zapBanner.setOrientation(LinearLayout.VERTICAL);
        zapBanner.setBackground(roundRect(Color.parseColor("#E60D1420"), 12, Color.parseColor("#2E4366"), 2));
        zapBanner.setPadding(dp(22), dp(14), dp(22), dp(14));
        zapBanner.setVisibility(View.GONE);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        zapLcnView = new TextView(this);
        zapLcnView.setTextColor(Color.WHITE);
        zapLcnView.setTextSize(20f);
        zapLcnView.setTypeface(Typeface.DEFAULT_BOLD);
        zapLcnView.setPadding(dp(12), dp(3), dp(12), dp(3));
        zapLcnView.setBackground(roundRect(ACCENT, 6, 0, 0));
        top.addView(zapLcnView);

        zapChannelView = new TextView(this);
        zapChannelView.setTextColor(TEXT_PRIMARY);
        zapChannelView.setTextSize(22f);
        zapChannelView.setTypeface(Typeface.DEFAULT_BOLD);
        zapChannelView.setPadding(dp(14), 0, 0, 0);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        top.addView(zapChannelView, chLp);

        zapClockView = new TextView(this);
        zapClockView.setTextColor(TEXT_SECONDARY);
        zapClockView.setTextSize(18f);
        zapClockView.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(zapClockView);
        zapBanner.addView(top);

        LinearLayout nowRow = new LinearLayout(this);
        nowRow.setOrientation(LinearLayout.HORIZONTAL);
        nowRow.setGravity(Gravity.CENTER_VERTICAL);
        nowRow.setPadding(0, dp(8), 0, dp(4));

        zapNowTitleView = new TextView(this);
        zapNowTitleView.setTextColor(TEXT_PRIMARY);
        zapNowTitleView.setTextSize(17f);
        zapNowTitleView.setSingleLine(true);
        zapNowTitleView.setEllipsize(TextUtils.TruncateAt.END);
        nowRow.addView(zapNowTitleView, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        zapNowTimeView = new TextView(this);
        zapNowTimeView.setTextColor(Color.parseColor("#93C5FD"));
        zapNowTimeView.setTextSize(14f);
        zapNowTimeView.setPadding(dp(12), 0, 0, 0);
        nowRow.addView(zapNowTimeView);
        zapBanner.addView(nowRow);

        zapProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        zapProgress.setMax(100);
        zapBanner.addView(zapProgress, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(5)));

        zapNextView = new TextView(this);
        zapNextView.setTextColor(TEXT_SECONDARY);
        zapNextView.setTextSize(14f);
        zapNextView.setSingleLine(true);
        zapNextView.setEllipsize(TextUtils.TruncateAt.END);
        zapNextView.setPadding(0, dp(6), 0, 0);
        zapBanner.addView(zapNextView);

        FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        bLp.setMargins(dp(40), 0, dp(40), dp(34));
        root.addView(zapBanner, bLp);
    }

    private void applyVideoBounds() {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) tvHost.getLayoutParams();
        if (isFullScreen) {
            lp.width = FrameLayout.LayoutParams.MATCH_PARENT;
            lp.height = FrameLayout.LayoutParams.MATCH_PARENT;
            lp.leftMargin = 0;
            lp.topMargin = 0;
            tvHost.setLayoutParams(lp);
            return;
        }
        int[] loc = new int[2];
        int[] rootLoc = new int[2];
        previewFrameBorder.getLocationOnScreen(loc);
        root.getLocationOnScreen(rootLoc);
        int w = previewFrameBorder.getWidth();
        int h = previewFrameBorder.getHeight();
        if (w <= 0 || h <= 0) return;
        lp.width = w - 4;
        lp.height = h - 4;
        lp.leftMargin = (loc[0] - rootLoc[0]) + 2;
        lp.topMargin = (loc[1] - rootLoc[1]) + 2;
        tvHost.setLayoutParams(lp);
    }

    private void setFullScreen(boolean full) {
        isFullScreen = full;
        guideRoot.setVisibility(full ? View.GONE : View.VISIBLE);
        applyVideoBounds();
        if (full) {
            showZapBanner();
        } else {
            hideZapBanner();
            channelAdapter.notifyDataSetChanged();
            programAdapter.notifyDataSetChanged();
            channelListView.setSelectionFromTop(Math.max(0, selectedChannelIndex - 2), 0);
        }
    }

    private void loadDvbChannels() {
        allChannels.clear();
        Uri uri = TvContract.buildChannelsUriForInput(DVB_INPUT);
        String[] proj = new String[] {
                TvContract.Channels._ID,
                TvContract.Channels.COLUMN_DISPLAY_NUMBER,
                TvContract.Channels.COLUMN_DISPLAY_NAME,
                TvContract.Channels.COLUMN_SERVICE_TYPE
        };
        try (Cursor c = getContentResolver().query(uri, proj, null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    String lcn = c.getString(1);
                    String name = c.getString(2);
                    String st = c.getString(3);
                    if (name == null || name.trim().isEmpty()) continue;
                    // Skip radio-only services so channel list stays clean
                    if (TvContract.Channels.SERVICE_TYPE_AUDIO.equals(st)) continue;
                    int lcnInt = parseLcn(lcn);
                    String norm = EpgRepository.normalizeName(name);
                    allChannels.add(new TvChannelItem(id, lcn, lcnInt, name.trim(), norm));
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "loadDvbChannels error", t);
            Toast.makeText(this, "Errore lettura canali DVB: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
        allChannels.sort(Comparator.comparingInt((TvChannelItem ch) -> ch.lcnInt).thenComparing(ch -> ch.name));
        Log.i(TAG, "Loaded DVB TV channels: " + allChannels.size());
    }

    private static int parseLcn(String lcn) {
        if (lcn == null) return 99999;
        try {
            return Integer.parseInt(lcn.trim().replaceAll("[^0-9]", ""));
        } catch (Throwable ignored) {
            return 99999;
        }
    }

    private void applyVisibleChannels(boolean preserveSelection) {
        long keepId = preserveSelection && selectedChannelIndex >= 0 && selectedChannelIndex < visibleChannels.size()
                ? visibleChannels.get(selectedChannelIndex).id : tunedChannelId;
        visibleChannels.clear();
        for (TvChannelItem ch : allChannels) {
            if (!onlyWithEpg || hasEpg(ch)) {
                visibleChannels.add(ch);
            }
        }
        if (visibleChannels.isEmpty() && !allChannels.isEmpty()) {
            visibleChannels.addAll(allChannels);
        }
        int newSel = findChannelIndexById(visibleChannels, keepId);
        selectedChannelIndex = newSel >= 0 ? newSel : 0;
        tunedChannelIndex = findChannelIndexById(visibleChannels, tunedChannelId);
        channelHeaderView.setText((onlyWithEpg ? "CANALI CON EPG (" : "CANALI DVB-T (") + visibleChannels.size() + ")");
        channelAdapter.notifyDataSetChanged();
        if (!visibleChannels.isEmpty()) {
            channelListView.setSelectionFromTop(Math.max(0, selectedChannelIndex - 2), 0);
        }
        updateProgramsForSelectedChannel(true);
    }

    private int findChannelIndexById(List<TvChannelItem> list, long id) {
        if (id < 0) return -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == id) return i;
        }
        return -1;
    }

    private boolean hasEpg(TvChannelItem ch) {
        return ch.epgChannelId != null && epgMap.containsKey(ch.epgChannelId) && !epgMap.get(ch.epgChannelId).isEmpty();
    }

    private List<EpgProgram> getUpcomingPrograms(TvChannelItem ch) {
        if (ch == null || ch.epgChannelId == null) return Collections.emptyList();
        List<EpgProgram> raw = epgMap.get(ch.epgChannelId);
        if (raw == null || raw.isEmpty()) return Collections.emptyList();
        long now = System.currentTimeMillis();
        List<EpgProgram> out = new ArrayList<>();
        for (EpgProgram p : raw) {
            if (p.stopMs > now) out.add(p);
        }
        return out;
    }

    private void tuneChannel(TvChannelItem ch, boolean force) {
        if (ch == null) return;
        if (!force && ch.id == tunedChannelId && tunedChannelIndex >= 0) return;
        tunedChannelId = ch.id;
        tunedChannelIndex = findChannelIndexById(visibleChannels, ch.id);
        prefs.edit().putLong(KEY_LAST_CH_ID, ch.id).apply();

        videoAvailable = false;
        tvPreviewStatusView.setText("Sintonizzazione " + ch.name + "...");
        tvPreviewStatusView.setVisibility(View.VISIBLE);
        try {
            Uri chUri = TvContract.buildChannelUri(ch.id);
            tvView.tune(DVB_INPUT, chUri);
        } catch (Throwable t) {
            Log.e(TAG, "tuneChannel failed", t);
            tvPreviewStatusView.setText("Errore sintonia: " + t.getMessage());
        }
        channelAdapter.notifyDataSetChanged();
        if (isFullScreen) showZapBanner();
    }

    private void updateProgramsForSelectedChannel(boolean resetProgIndex) {
        if (visibleChannels.isEmpty() || selectedChannelIndex < 0 || selectedChannelIndex >= visibleChannels.size()) {
            currentProgs = Collections.emptyList();
            programAdapter.notifyDataSetChanged();
            updateDetailCard();
            return;
        }
        TvChannelItem ch = visibleChannels.get(selectedChannelIndex);
        currentProgs = getUpcomingPrograms(ch);
        if (resetProgIndex || selectedProgramIndex >= currentProgs.size()) {
            selectedProgramIndex = 0;
        }
        if (selectedProgramIndex < 0) selectedProgramIndex = 0;
        programHeaderView.setText("PROGRAMMI — " + ch.name + (currentProgs.isEmpty() ? "" : " (" + currentProgs.size() + ")"));
        programAdapter.notifyDataSetChanged();
        if (!currentProgs.isEmpty()) {
            programListView.setSelectionFromTop(Math.max(0, selectedProgramIndex - 1), 0);
        }
        updateDetailCard();
    }

    private void updateDetailCard() {
        if (visibleChannels.isEmpty() || selectedChannelIndex < 0 || selectedChannelIndex >= visibleChannels.size()) {
            detailBadgeView.setText("--");
            detailChannelView.setText("Nessun canale DVB trovato");
            detailTitleView.setText("");
            detailTimeView.setText("");
            detailProgress.setProgress(0);
            detailDescView.setText("");
            return;
        }
        TvChannelItem ch = visibleChannels.get(selectedChannelIndex);
        detailBadgeView.setText(ch.displayNumber());
        detailChannelView.setText(ch.name + (ch.id == tunedChannelId ? "   ● IN RIPRODUZIONE" : ""));

        if (currentProgs.isEmpty()) {
            detailTitleView.setText("Nessuna informazione EPG");
            detailTimeView.setText(epgLoading ? "Scaricamento guida italiana in corso..." : "Canale non presente nel feed XMLTV");
            detailProgress.setProgress(0);
            detailDescView.setText("Puoi comunque sintonizzare e guardare il canale premendo OK.");
            return;
        }

        int idx = Math.max(0, Math.min(selectedProgramIndex, currentProgs.size() - 1));
        EpgProgram p = currentProgs.get(idx);
        long now = System.currentTimeMillis();
        detailTitleView.setText(p.title);
        String timeStr = formatProgramTime(p, now);
        if (!p.category.isEmpty()) timeStr += "  •  " + p.category;
        detailTimeView.setText(timeStr);
        detailProgress.setProgress(p.isNow(now) ? p.progressPercent(now) : 0);
        detailDescView.setText(p.desc.isEmpty() ? "Nessuna descrizione disponibile." : p.desc);
    }

    private String formatProgramTime(EpgProgram p, long now) {
        String start = timeFmt.format(new Date(p.startMs));
        String stop = timeFmt.format(new Date(p.stopMs));
        String dayNow = dayFmt.format(new Date(now));
        String dayStart = dayFmt.format(new Date(p.startMs));
        String prefix = p.isNow(now) ? "IN ONDA  " : (dayNow.equals(dayStart) ? "Oggi  " : dayStart + "  ");
        return prefix + start + " – " + stop;
    }

    private void showZapBanner() {
        int idx = findChannelIndexById(visibleChannels, tunedChannelId);
        if (idx < 0) return;
        TvChannelItem ch = visibleChannels.get(idx);
        long now = System.currentTimeMillis();
        zapLcnView.setText(ch.displayNumber());
        zapChannelView.setText(ch.name);
        zapClockView.setText(timeFmt.format(new Date(now)));
        List<EpgProgram> progs = getUpcomingPrograms(ch);
        if (progs.isEmpty()) {
            zapNowTitleView.setText("Nessun dato EPG");
            zapNowTimeView.setText("");
            zapProgress.setProgress(0);
            zapNextView.setText("Premi OK o Indietro per aprire la guida");
        } else {
            EpgProgram cur = progs.get(0);
            zapNowTitleView.setText(cur.title);
            zapNowTimeView.setText(timeFmt.format(new Date(cur.startMs)) + " – " + timeFmt.format(new Date(cur.stopMs)));
            zapProgress.setProgress(cur.isNow(now) ? cur.progressPercent(now) : 0);
            if (progs.size() > 1) {
                EpgProgram next = progs.get(1);
                zapNextView.setText("A seguire " + timeFmt.format(new Date(next.startMs)) + ": " + next.title);
            } else {
                zapNextView.setText("");
            }
        }
        zapBanner.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideBannerRunnable);
        handler.postDelayed(hideBannerRunnable, 5_000L);
    }

    private void hideZapBanner() {
        zapBanner.setVisibility(View.GONE);
    }

    private void updateClockAndLiveInfo() {
        String clk = timeFmt.format(new Date());
        headerClockView.setText(clk);
        if (zapClockView != null) zapClockView.setText(clk);
        if (!isFullScreen) updateDetailCard();
    }

    private void refreshEpg(boolean forceDownload) {
        if (epgLoading) return;
        epgLoading = true;
        headerStatusView.setText("  EPG: aggiornamento in corso...");
        executor.execute(() -> {
            EpgRepository.LoadResult cached = null;
            if (!forceDownload && epgRepo.getCacheFile(this).exists()) {
                cached = epgRepo.loadFromCache(this, allChannels, "cache");
                final EpgRepository.LoadResult first = cached;
                runOnUiThread(() -> applyEpgResult(first, false));
            }
            if (forceDownload || epgRepo.needsDownload(this)) {
                boolean ok = epgRepo.download(this, EpgRepository.DEFAULT_EPG_URL);
                String note = ok ? "online" : "cache (offline)";
                EpgRepository.LoadResult fresh = epgRepo.loadFromCache(this, allChannels, note);
                runOnUiThread(() -> applyEpgResult(fresh, true));
            } else {
                runOnUiThread(() -> epgLoading = false);
            }
        });
    }

    private void applyEpgResult(EpgRepository.LoadResult res, boolean finished) {
        if (finished) epgLoading = false;
        if (res.totalProgrammes > 0) {
            epgMap = res.programmesByEpgId;
            String upd = res.lastUpdatedMs > 0 ? timeFmt.format(new Date(res.lastUpdatedMs)) : "--:--";
            headerStatusView.setText("  EPG " + res.sourceNote + ": " + res.matchedChannels + " canali abbinati • " + res.totalProgrammes + " eventi • agg. " + upd);
            applyVisibleChannels(true);
            if (isFullScreen && zapBanner.getVisibility() == View.VISIBLE) showZapBanner();
        } else {
            headerStatusView.setText("  EPG: " + res.sourceNote);
            updateDetailCard();
        }
    }

    private void updateFocusHeaders() {
        channelHeaderView.setTextColor(focusPane == 0 ? ACCENT : TEXT_SECONDARY);
        programHeaderView.setTextColor(focusPane == 1 ? ACCENT : TEXT_SECONDARY);
        channelAdapter.notifyDataSetChanged();
        programAdapter.notifyDataSetChanged();
    }

    private void showOptionsDialog() {
        String[] items = new String[] {
                isFullScreen ? "Apri Guida EPG" : "Guarda a schermo intero",
                onlyWithEpg ? "Mostra tutti i canali (" + allChannels.size() + ")" : "Mostra solo canali con EPG",
                "Aggiorna guida EPG ora",
                "Esci da DVB TV"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Opzioni DVB TV")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        setFullScreen(!isFullScreen);
                    } else if (which == 1) {
                        onlyWithEpg = !onlyWithEpg;
                        prefs.edit().putBoolean(KEY_ONLY_EPG, onlyWithEpg).apply();
                        applyVisibleChannels(true);
                    } else if (which == 2) {
                        refreshEpg(true);
                    } else if (which == 3) {
                        finish();
                    }
                })
                .show();
    }

    private void handleDigit(int digit) {
        digitBuffer.append(digit);
        if (digitBuffer.length() > 4) digitBuffer.delete(0, digitBuffer.length() - 4);
        digitOsd.setText(digitBuffer.toString());
        digitOsd.setVisibility(View.VISIBLE);
        handler.removeCallbacks(digitTuneRunnable);
        handler.postDelayed(digitTuneRunnable, 1_300L);
    }

    private void tuneByDigitBuffer() {
        String s = digitBuffer.toString();
        digitBuffer.setLength(0);
        digitOsd.setVisibility(View.GONE);
        int target;
        try {
            target = Integer.parseInt(s);
        } catch (Throwable ignored) {
            return;
        }
        // Search in allChannels first so numeric entry works even with filter active
        for (TvChannelItem ch : visibleChannels) {
            if (ch.lcnInt == target) {
                selectedChannelIndex = visibleChannels.indexOf(ch);
                tuneChannel(ch, true);
                updateProgramsForSelectedChannel(true);
                channelListView.setSelectionFromTop(Math.max(0, selectedChannelIndex - 2), 0);
                return;
            }
        }
        for (TvChannelItem ch : allChannels) {
            if (ch.lcnInt == target) {
                onlyWithEpg = false;
                prefs.edit().putBoolean(KEY_ONLY_EPG, false).apply();
                applyVisibleChannels(false);
                selectedChannelIndex = visibleChannels.indexOf(ch);
                tuneChannel(ch, true);
                updateProgramsForSelectedChannel(true);
                channelListView.setSelectionFromTop(Math.max(0, selectedChannelIndex - 2), 0);
                return;
            }
        }
        Toast.makeText(this, "Canale " + target + " non trovato", Toast.LENGTH_SHORT).show();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // Direct digit keys (0-9)
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            handleDigit(keyCode - KeyEvent.KEYCODE_0);
            return true;
        }

        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_PROG_BLUE || keyCode == KeyEvent.KEYCODE_SETTINGS) {
            showOptionsDialog();
            return true;
        }

        if (keyCode == KeyEvent.KEYCODE_GUIDE) {
            setFullScreen(false);
            return true;
        }

        if (keyCode == KeyEvent.KEYCODE_CHANNEL_UP) {
            zapStep(1);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN) {
            zapStep(-1);
            return true;
        }

        if (isFullScreen) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    zapStep(1);
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    zapStep(-1);
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_INFO:
                    showZapBanner();
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_BACK:
                    setFullScreen(false);
                    return true;
                default:
                    break;
            }
            return super.onKeyDown(keyCode, event);
        }

        // Guide mode (never allows FocusX = -1!)
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (focusPane == 0 && !visibleChannels.isEmpty()) {
                    selectedChannelIndex = (selectedChannelIndex - 1 + visibleChannels.size()) % visibleChannels.size();
                    channelAdapter.notifyDataSetChanged();
                    channelListView.setSelectionFromTop(Math.max(0, selectedChannelIndex - 2), 0);
                    updateProgramsForSelectedChannel(true);
                } else if (focusPane == 1 && !currentProgs.isEmpty()) {
                    selectedProgramIndex = Math.max(0, selectedProgramIndex - 1);
                    programAdapter.notifyDataSetChanged();
                    programListView.setSelectionFromTop(Math.max(0, selectedProgramIndex - 1), 0);
                    updateDetailCard();
                }
                return true;

            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (focusPane == 0 && !visibleChannels.isEmpty()) {
                    selectedChannelIndex = (selectedChannelIndex + 1) % visibleChannels.size();
                    channelAdapter.notifyDataSetChanged();
                    channelListView.setSelectionFromTop(Math.max(0, selectedChannelIndex - 2), 0);
                    updateProgramsForSelectedChannel(true);
                } else if (focusPane == 1 && !currentProgs.isEmpty()) {
                    selectedProgramIndex = Math.min(currentProgs.size() - 1, selectedProgramIndex + 1);
                    programAdapter.notifyDataSetChanged();
                    programListView.setSelectionFromTop(Math.max(0, selectedProgramIndex - 1), 0);
                    updateDetailCard();
                }
                return true;

            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (focusPane == 0 && !currentProgs.isEmpty()) {
                    focusPane = 1;
                    if (selectedProgramIndex < 0) selectedProgramIndex = 0;
                    updateFocusHeaders();
                    updateDetailCard();
                }
                return true;

            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (focusPane == 1) {
                    focusPane = 0;
                    updateFocusHeaders();
                }
                return true;

            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (!visibleChannels.isEmpty() && selectedChannelIndex >= 0 && selectedChannelIndex < visibleChannels.size()) {
                    TvChannelItem ch = visibleChannels.get(selectedChannelIndex);
                    if (ch.id == tunedChannelId && focusPane == 0) {
                        setFullScreen(true);
                    } else if (focusPane == 1) {
                        updateDetailCard();
                        tuneChannel(ch, false);
                        setFullScreen(true);
                    } else {
                        tuneChannel(ch, false);
                        updateDetailCard();
                    }
                }
                return true;

            case KeyEvent.KEYCODE_INFO:
                showOptionsDialog();
                return true;

            case KeyEvent.KEYCODE_BACK:
                if (focusPane == 1) {
                    focusPane = 0;
                    updateFocusHeaders();
                } else {
                    finish();
                }
                return true;

            default:
                break;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void zapStep(int delta) {
        if (visibleChannels.isEmpty()) return;
        int cur = findChannelIndexById(visibleChannels, tunedChannelId);
        if (cur < 0) cur = 0;
        int next = (cur + delta + visibleChannels.size()) % visibleChannels.size();
        selectedChannelIndex = next;
        tuneChannel(visibleChannels.get(next), true);
        updateProgramsForSelectedChannel(true);
        if (!isFullScreen) {
            channelListView.setSelectionFromTop(Math.max(0, selectedChannelIndex - 2), 0);
        }
    }

    private class ChannelAdapter extends BaseAdapter {
        @Override public int getCount() { return visibleChannels.size(); }
        @Override public Object getItem(int i) { return visibleChannels.get(i); }
        @Override public long getItemId(int i) { return visibleChannels.get(i).id; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            LinearLayout row;
            TextView lcnView;
            TextView nameView;
            TextView nowView;
            View liveDot;

            if (convertView == null) {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(10), dp(7), dp(10), dp(7));

                lcnView = new TextView(MainActivity.this);
                lcnView.setId(1001);
                lcnView.setTextSize(14f);
                lcnView.setTypeface(Typeface.DEFAULT_BOLD);
                lcnView.setGravity(Gravity.CENTER);
                lcnView.setMinWidth(dp(40));
                row.addView(lcnView);

                LinearLayout mid = new LinearLayout(MainActivity.this);
                mid.setOrientation(LinearLayout.VERTICAL);
                mid.setPadding(dp(10), 0, dp(6), 0);

                nameView = new TextView(MainActivity.this);
                nameView.setId(1002);
                nameView.setTextSize(14f);
                nameView.setTypeface(Typeface.DEFAULT_BOLD);
                nameView.setSingleLine(true);
                nameView.setEllipsize(TextUtils.TruncateAt.END);
                mid.addView(nameView);

                nowView = new TextView(MainActivity.this);
                nowView.setId(1003);
                nowView.setTextSize(11f);
                nowView.setSingleLine(true);
                nowView.setEllipsize(TextUtils.TruncateAt.END);
                mid.addView(nowView);

                row.addView(mid, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                liveDot = new View(MainActivity.this);
                liveDot.setId(1004);
                row.addView(liveDot, new LinearLayout.LayoutParams(dp(9), dp(9)));
            } else {
                row = (LinearLayout) convertView;
                lcnView = row.findViewById(1001);
                nameView = row.findViewById(1002);
                nowView = row.findViewById(1003);
                liveDot = row.findViewById(1004);
            }

            TvChannelItem ch = visibleChannels.get(pos);
            boolean selected = (pos == selectedChannelIndex);
            boolean tuned = (ch.id == tunedChannelId);

            int bg = selected ? (focusPane == 0 ? BG_SELECTED : Color.parseColor("#1A2638")) : BG_CARD;
            int stroke = selected && focusPane == 0 ? ACCENT : (tuned ? LIVE_GREEN : Color.TRANSPARENT);
            row.setBackground(roundRect(bg, 7, stroke, stroke == Color.TRANSPARENT ? 0 : 2));

            lcnView.setText(ch.displayNumber());
            lcnView.setTextColor(selected ? Color.WHITE : TEXT_SECONDARY);
            nameView.setText(ch.name);
            nameView.setTextColor(TEXT_PRIMARY);

            List<EpgProgram> progs = getUpcomingPrograms(ch);
            if (!progs.isEmpty()) {
                nowView.setText(progs.get(0).title);
                nowView.setTextColor(Color.parseColor("#93C5FD"));
            } else {
                nowView.setText("—");
                nowView.setTextColor(TEXT_DIM);
            }

            liveDot.setBackground(roundRect(LIVE_GREEN, 5, 0, 0));
            liveDot.setVisibility(tuned ? View.VISIBLE : View.INVISIBLE);
            return row;
        }
    }

    private class ProgramAdapter extends BaseAdapter {
        @Override public int getCount() { return currentProgs.size(); }
        @Override public Object getItem(int i) { return currentProgs.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            LinearLayout row;
            TextView timeView;
            TextView titleView;
            TextView badgeView;

            if (convertView == null) {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(8), dp(12), dp(8));

                timeView = new TextView(MainActivity.this);
                timeView.setId(2001);
                timeView.setTextSize(12f);
                timeView.setTypeface(Typeface.DEFAULT_BOLD);
                timeView.setMinWidth(dp(96));
                row.addView(timeView);

                titleView = new TextView(MainActivity.this);
                titleView.setId(2002);
                titleView.setTextSize(14f);
                titleView.setSingleLine(true);
                titleView.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                tLp.leftMargin = dp(8);
                tLp.rightMargin = dp(8);
                row.addView(titleView, tLp);

                badgeView = new TextView(MainActivity.this);
                badgeView.setId(2003);
                badgeView.setTextSize(10f);
                badgeView.setTypeface(Typeface.DEFAULT_BOLD);
                badgeView.setPadding(dp(6), dp(2), dp(6), dp(2));
                row.addView(badgeView);
            } else {
                row = (LinearLayout) convertView;
                timeView = row.findViewById(2001);
                titleView = row.findViewById(2002);
                badgeView = row.findViewById(2003);
            }

            EpgProgram p = currentProgs.get(pos);
            long now = System.currentTimeMillis();
            boolean isNow = p.isNow(now);
            boolean selected = (pos == selectedProgramIndex && focusPane == 1);

            int bg = selected ? BG_SELECTED : (isNow ? Color.parseColor("#162336") : BG_CARD);
            int stroke = selected ? ACCENT : (isNow ? Color.parseColor("#2563EB") : Color.TRANSPARENT);
            row.setBackground(roundRect(bg, 7, stroke, stroke == Color.TRANSPARENT ? 0 : 2));

            String dayNow = dayFmt.format(new Date(now));
            String dayStart = dayFmt.format(new Date(p.startMs));
            String t = timeFmt.format(new Date(p.startMs)) + "–" + timeFmt.format(new Date(p.stopMs));
            if (!dayNow.equals(dayStart)) {
                t = dayStart.substring(0, 3) + " " + t;
            }
            timeView.setText(t);
            timeView.setTextColor(isNow ? Color.parseColor("#60A5FA") : TEXT_SECONDARY);

            titleView.setText(p.title);
            titleView.setTextColor(TEXT_PRIMARY);

            if (isNow) {
                badgeView.setText("IN ONDA");
                badgeView.setTextColor(Color.WHITE);
                badgeView.setBackground(roundRect(LIVE_GREEN, 4, 0, 0));
                badgeView.setVisibility(View.VISIBLE);
            } else {
                badgeView.setVisibility(View.GONE);
            }
            return row;
        }
    }
}
