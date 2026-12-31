package tv.orson;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.compose.foundation.layout.PaddingValuesImpl;
import androidx.compose.runtime.ComposerImpl;
import androidx.compose.ui.platform.AndroidCompositionLocals_androidKt;
import androidx.compose.ui.window.DialogLayout;
import androidx.media3.common.Player;
import org.orson.tvplayer.player.PlayerController;
import org.orson.tvplayer.player.TimedSubtitleCue;
import org.orson.tvplayer.ui.components.InfuseComponentsKt;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function1;

/**
 * All Compose/player interaction runs on the main thread. Do no I/O in the
 * subtitle ticker. It keeps using the player's binary search into the *original*
 * list, including overlapping captions and arbitrary seeks.
 */
public final class SubtitleTiming implements Function0 {
    private static final String PREFS = "orson_subtitle_axis_v1";
    private static final ThreadPoolExecutor IO = new ThreadPoolExecutor(0, 1, 3,
        TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> new Thread(r, "subtitle-axis"));
    private static final PaddingValuesImpl BUTTON = new PaddingValuesImpl(11,7,11,7);
    private static Session current;

    // This also keeps other dialogs' window flags completely unchanged.
    public static void dock(ComposerImpl composer) {
        Object view = composer.consume(AndroidCompositionLocals_androidKt.LocalView);
        if (!(view instanceof View)) return;
        Object parent = ((View)view).getParent();
        while (!(parent instanceof DialogLayout) && parent instanceof View)
            parent = ((View)parent).getParent();
        if (!(parent instanceof DialogLayout)) return;
        Window window = ((DialogLayout)parent).window;
        if (window == null) return;
        WindowManager.LayoutParams attrs = window.getAttributes();
        int gravity = Gravity.RIGHT | Gravity.CENTER_VERTICAL;
        if (attrs.gravity != gravity) window.setGravity(gravity);
        if ((attrs.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0)
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    }

    private static final class Session {
        final WeakReference<List<TimedSubtitleCue>> cues;
        final WeakReference<PlayerController> controller;
        final String key;
        final Context app;
        SubtitleAxis axis = SubtitleAxis.NONE;
        boolean modified;

        Session(List<TimedSubtitleCue> cues, PlayerController player, String path, long id) {
            this.cues = new WeakReference<>(cues);
            this.controller = new WeakReference<>(player);
            this.app = player.context.getApplicationContext();
            // Distinguish file replacement, even for a reused cached subtitle name.
            // Do not retain the original name, credentials, or any subtitle text.
            TimedSubtitleCue first = cues.get(0), mid = cues.get(cues.size()/2), last = cues.get(cues.size()-1);
            this.key = id + "." + path.hashCode() + "." + cues.size() + "." + first.startMs
                    + "." + mid.startMs + "." + last.endMs + "." + mid.text.hashCode();
        }

        void restore() {
            IO.execute(() -> {
                try {
                    String value = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, null);
                    if (value == null) return;
                    SubtitleAxis saved = SubtitleAxis.restore(value);
                    new Handler(Looper.getMainLooper()).post(() -> {
                        if (this == current && !modified) axis = saved;
                    });
                } catch (RuntimeException ignored) { /* optional local setting */ }
            });
        }

        void apply(SubtitleAxis correction) {
            modified = true;
            axis = correction;
            // Until the second point is confirmed, the first is a preview only.
            if (correction.pending()) return;
            IO.execute(() -> {
                try {
                    SharedPreferences.Editor edit = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
                    if (correction.complete()) edit.putString(key, correction.encode());
                    else edit.remove(key);
                    edit.apply();
                } catch (RuntimeException ignored) { /* keep the in-memory result */ }
            });
        }
    }

    public static void attach(List<TimedSubtitleCue> cues, PlayerController controller, String path, long id) {
        current = null;
        if (cues == null || cues.isEmpty() || path == null || controller == null) return;
        current = new Session(cues, controller, path, id);
        current.restore();
    }

    public static long position(List<?> cues, long videoMs, long offsetMs) {
        Session s = current;
        return s != null && s.cues.get() == cues
            ? s.axis.map(videoMs, offsetMs) : videoMs - offsetMs;
    }

    private final Context context;
    private final Function1 onAdjust;
    private final long offset;
    private final float density;

    private SubtitleTiming(Context context, Function1 onAdjust, long offset) {
        this.context = context;
        this.onAdjust = onAdjust;
        this.offset = offset;
        this.density = context.getResources().getDisplayMetrics().density;
    }

    // Called only in the existing external-subtitle branch of SubtitleControls.
    public static void button(ComposerImpl composer, Function1 onAdjust, long offset) {
        composer.startReplaceGroup(0x50cb1d);
        Object prev = composer.rememberedValue();
        if (!(prev instanceof SubtitleTiming) || ((SubtitleTiming)prev).onAdjust != onAdjust
                || ((SubtitleTiming)prev).offset != offset) {
            Context ctx = (Context)composer.consume(AndroidCompositionLocals_androidKt.LocalContext);
            prev = new SubtitleTiming(ctx, onAdjust, offset);
            composer.updateRememberedValue(prev);
        }
        InfuseComponentsKt.TvFocusButton("两点校时", (SubtitleTiming)prev, null, null,
            false, false, BUTTON, composer, 0, 0x3c);
        composer.end(false);
    }

    @Override public Object invoke() {
        Session session = current;
        PlayerController controller = session == null ? null : session.controller.get();
        Player player = controller == null ? null : controller.exoPlayer;
        List<TimedSubtitleCue> cues = session == null ? null : session.cues.get();
        if (player == null || cues == null || cues.isEmpty()) {
            notifyUser("请先加载外挂字幕");
            return Unit.INSTANCE;
        }

        try {
            long time = Math.max(0, player.getCurrentPosition());
            boolean resume = player.getPlayWhenReady();
            Dialog dialog = buildDialog(session, cues, time);
            dialog.setOnDismissListener(d -> {
                // Closing a stale dialog must never resume another episode.
                if (resume && session == current && controller.exoPlayer == player) {
                    try { player.play(); } catch (IllegalStateException ignored) { }
                }
            });
            dialog.show();
            if (resume) player.pause();
        } catch (WindowManager.BadTokenException | IllegalStateException ignored) {
            // Composable is already leaving its window.
        }
        return Unit.INSTANCE;
    }

    private Dialog buildDialog(Session session, List<TimedSubtitleCue> cues, long videoMs) {
        Dialog dialog = new Dialog(context, android.R.style.Theme_Material_Dialog_NoActionBar);
        dialog.setCanceledOnTouchOutside(true);
        SubtitleAxis axis = session.axis;
        long cueNow = axis.map(videoMs, offset);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(18), dp(16), dp(14));
        root.setBackgroundColor(0xee101f32);
        TextView heading = label(18, Color.WHITE);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setText((axis.pending() ? "标记第二处" : axis.complete() ? "重新校时" : "标记第一处")
                + "    " + stamp(videoMs));
        root.addView(heading);
        TextView help = label(13, 0xffcad6e6);
        help.setPadding(0, dp(7), 0, dp(10));
        String prior = axis.pending() ? "第一处 " + stamp(axis.videoA) + "，两处至少相隔 30 秒。\n"
                : axis.complete() ? String.format(Locale.ROOT, "已校正 · 速率 %.5f×\n",axis.rate) : "";
        help.setText(prior + "在说话开头暂停，选中对应字幕。也可先手动对齐，再按当前偏移标记。");
        root.addView(help);

        LinearLayout actions = new LinearLayout(context);
        TextView mark = action("按当前偏移标记");
        mark.setOnClickListener(v -> confirm(session, dialog, videoMs, cueNow));
        actions.addView(mark, new LinearLayout.LayoutParams(0, dp(38), 1));
        TextView reset = action("清除校时");
        reset.setOnClickListener(v -> {
            if (current == session) {
                session.apply(SubtitleAxis.NONE);
                onAdjust.invoke(0L);
                notifyUser("已清除当前字幕的校时和偏移");
            }
            dialog.dismiss();
        });
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(dp(86),dp(38));
        resetParams.leftMargin = dp(8);
        actions.addView(reset, resetParams);
        root.addView(actions);
        ListView lines = new ListView(context);
        lines.setPadding(0, dp(9), 0, dp(6));
        lines.setDivider(new ColorDrawable(Color.TRANSPARENT));
        lines.setDividerHeight(dp(4));
        lines.setSelector(new ColorDrawable(Color.TRANSPARENT));
        lines.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return cues.size(); }
            @Override public Object getItem(int i) { return cues.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View recycled, ViewGroup container) {
                TextView row = (TextView)recycled;
                if (row == null) {
                    row = action("");
                    row.setFocusable(false);
                    row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    row.setMaxLines(2);
                    row.setEllipsize(TextUtils.TruncateAt.END);
                    row.setPadding(dp(9),dp(8),dp(9),dp(8));
                }
                TimedSubtitleCue cue = cues.get(i);
                String text = cue.text;
                if (text.length() > 150) text = text.substring(0, 150) + "…";
                row.setText(stamp(cue.startMs) + "   " + text.replace('\n', ' '));
                return row;
            }
        });
        lines.setOnItemClickListener((parent, row, i, id) -> confirm(session, dialog, videoMs, cues.get(i).startMs));
        root.addView(lines, new LinearLayout.LayoutParams(-1,0,1));
        TextView close = action("返回");
        close.setOnClickListener(v -> dialog.dismiss());
        root.addView(close, new LinearLayout.LayoutParams(-1,dp(36)));
        dialog.setContentView(root);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            int width = context.getResources().getDisplayMetrics().widthPixels;
            window.setLayout(Math.min(width,Math.max(dp(306), Math.round(width * 0.36f))), -1);
        }
        int low = 0, high = cues.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (cues.get(middle).startMs <= cueNow) low = middle + 1;
            else high = middle;
        }
        int selected = Math.max(0, low-1);
        if (low < cues.size() && cues.get(selected).endMs < cueNow) selected = low;
        final int index = selected;
        dialog.setOnShowListener(d -> {
            lines.requestFocus();
            lines.setSelectionFromTop(index, dp(55));
        });
        return dialog;
    }

    private void confirm(Session s, Dialog dialog, long videoMs, long cueMs) {
        if (current != s) { dialog.dismiss(); return; }
        SubtitleAxis next;
        try {
            next = s.axis.mark(videoMs, cueMs);
        } catch (IllegalArgumentException invalid) {
            notifyUser(invalid.getMessage());
            return;
        }
        s.apply(next);
        onAdjust.invoke(0L); // Fold any manual nudge into the new anchor exactly once.
        notifyUser(next.pending() ? "已标记第一处，请到后段再标记一次" : "两点校时完成，已应用到这份字幕");
        dialog.dismiss();
    }

    private TextView label(int size, int color) {
        TextView v = new TextView(context);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }

    private TextView action(String text) {
        TextView v = label(13, Color.WHITE);
        int[] focused = {android.R.attr.state_focused}, selected = {android.R.attr.state_selected}, normal = {};
        StateListDrawable bg = new StateListDrawable();
        bg.addState(focused, rounded(0xffbcecff));
        bg.addState(selected, rounded(0xffbcecff));
        bg.addState(normal, rounded(0xff23374e));
        v.setBackground(bg);
        v.setTextColor(new ColorStateList(new int[][] {focused, selected, normal},
            new int[]{0xff0d1e30, 0xff0d1e30, Color.WHITE}));
        v.setText(text);
        v.setGravity(Gravity.CENTER);
        v.setFocusable(true);
        v.setMinHeight(dp(36));
        return v;
    }

    private Drawable rounded(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(7));
        return shape;
    }

    private int dp(int size) { return Math.round(size * density); }
    private void notifyUser(String text) { Toast.makeText(context,text,Toast.LENGTH_LONG).show(); }
    private static String stamp(long ms) {
        return String.format(Locale.ROOT,"%02d:%02d:%02d.%d", ms/3600000,ms/60000%60,ms/1000%60,ms/100%10);
    }
}
