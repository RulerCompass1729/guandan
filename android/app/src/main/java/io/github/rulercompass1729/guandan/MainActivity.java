package io.github.rulercompass1729.guandan;

import android.app.Activity;
import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Native Android widgets. No browser, WebView or HTML rendering is used. */
public final class MainActivity extends Activity {
    private static final int INK = Color.rgb(23, 39, 31), PAPER = Color.rgb(249, 245, 233),
        GOLD = Color.rgb(215, 187, 126), TEXT = Color.rgb(239, 235, 218), MUTED = Color.rgb(180, 197, 172),
        RED = Color.rgb(180, 43, 53), DARK = Color.rgb(15, 39, 31);
    private GameClient client;
    private SharedPreferences display;
    private final Set<Integer> selected = new LinkedHashSet<>();
    private JSONArray patterns = new JSONArray();
    private String chosen = "", selectionMessage = "", activityMessage = "", lastRound = "", lastStage = "";
    private int lastVersion = -1, lastSelf = -1, hintCursor, previewGeneration;
    private boolean compact;
    private boolean lastCueReady;
    private String lastCueTitle = "";
    private String resultAnimationKey = "";
    private long resultAnimationStarted = -1;
    private AlertDialog groupDialog;
    private AlertDialog patternDialog;
    private boolean groupCommitted;
    private Set<Integer> groupBefore;
    private List<JSONObject> groupCards;
    private EditText nickname, joinCode;
    private boolean landscape;
    private int widthDp;
    private static final int EXPORT_ROUNDS = 41;
    private static final int[] BOT_DELAYS = { 750, 1500, 2500 };
    private static final String[] BOT_DELAY_NAMES = { "快", "适中", "慢" };
    private List<Integer> arranged = new ArrayList<>();
    private String arrangedRound = "";
    private boolean dragging;
    private int tapAfterDrag = -1;
    private View marked;
    private int markedSide;
    private AlertDialog historyDialog;
    private ScrollView pageScroll;
    private String pageScrollKey = "";
    private int pendingScroll = -1;
    private View handEnd;
    private int edge;
    private final Runnable edgeTick = this::edgeStep;
    private static final String[] DIFFICULTIES = { "easy", "standard", "advanced" };
    private static final String[] DIFFICULTY_NAMES = { "轻松", "标准", "进阶" };
    private int difficultyIndex(String value) { for (int i = 0; i < DIFFICULTIES.length; i++) if (DIFFICULTIES[i].equals(value)) return i; return 1; }
    private String practiceDifficulty() { return DIFFICULTIES[difficultyIndex(display.getString("difficulty", "standard"))]; }
    private String difficultyName(JSONObject view) { return DIFFICULTY_NAMES[difficultyIndex(view.optString("difficulty", "standard"))]; }
    private int cardHeight() { return Math.max(70, Math.round(48 * getResources().getConfiguration().fontScale + 10)); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        display = getSharedPreferences("display", MODE_PRIVATE);
        compact = display.getBoolean("compact", false);
        client = new GameClient(this, this::changed);
        client.setBotDelay(display.getInt("botDelayMs", BOT_DELAYS[1]));
        render();
    }
    @Override protected void onStart() { super.onStart(); immersive(); client.activate(); }
    @Override protected void onStop() { stopDrag(); client.deactivate(); super.onStop(); }
    @Override protected void onDestroy() { closeGroup(true); closePattern(); closeHistory(); client.close(); super.onDestroy(); }
    @Override public void onConfigurationChanged(Configuration configuration) { super.onConfigurationChanged(configuration); stopDrag(); immersive(); render(); }
    @Override public void onWindowFocusChanged(boolean focused) { super.onWindowFocusChanged(focused); if (focused) immersive(); }
    private void immersive() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) { controller.hide(WindowInsets.Type.systemBars()); controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); }
        } else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private boolean canSubmit() { return client.connected() && !client.busy() && !client.pending(); }
    private int id(String name) { return getResources().getIdentifier(name, "id", getPackageName()); }
    private GradientDrawable surface(int color, int radius, int stroke) {
        GradientDrawable value = new GradientDrawable(); value.setColor(color); value.setCornerRadius(dp(radius));
        if (stroke != 0) value.setStroke(dp(1), stroke); return value;
    }
    private TextView text(String value, float size, int color) {
        TextView label = new TextView(this); label.setText(value); label.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        label.setTextColor(color); label.setIncludeFontPadding(false); label.setMaxLines(2); label.setEllipsize(TextUtils.TruncateAt.END);
        return label;
    }
    private LinearLayout column() { LinearLayout value = new LinearLayout(this); value.setOrientation(LinearLayout.VERTICAL); return value; }
    private LinearLayout row() { LinearLayout value = new LinearLayout(this); value.setOrientation(LinearLayout.HORIZONTAL); value.setGravity(Gravity.CENTER_VERTICAL); return value; }
    private Button button(String label, String name, boolean primary, Runnable action) {
        Button value = new Button(this) {
            @Override public void setEnabled(boolean enabled) { super.setEnabled(enabled); setAlpha(enabled ? 1f : .42f); }
        }; value.setText(label); value.setAllCaps(false); value.setTextSize(17);
        value.setTextColor(primary ? INK : TEXT); value.setMinHeight(dp(48)); value.setMinimumHeight(dp(48));
        value.setPadding(dp(12), dp(4), dp(12), dp(4)); value.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        value.setBackground(surface(primary ? GOLD : Color.rgb(32, 60, 44), 5, primary ? Color.rgb(228, 207, 157) : Color.rgb(92, 116, 91)));
        if (name != null) value.setId(id(name));
        value.setOnClickListener(v -> { activityMessage = ""; action.run(); }); return value;
    }
    private void addButton(LinearLayout parent, Button value, int width) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width == 0 ? 0 : dp(width), dp(48), width == 0 ? 1 : 0);
        p.setMargins(dp(4), 0, dp(4), 0); parent.addView(value, p);
    }
    private void hideKeyboard() { ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getWindow().getDecorView().getWindowToken(), 0); }
    private JSONObject fields(Object... entries) {
        JSONObject result = new JSONObject();
        try { for (int i = 0; i < entries.length; i += 2) result.put((String) entries[i], entries[i + 1]); }
        catch (Exception e) { throw new IllegalArgumentException(e); } return result;
    }
    private JSONArray selectedIds() { return new JSONArray(new ArrayList<>(selected)); }
    private String selectedKey() { List<Integer> ids = new ArrayList<>(selected); Collections.sort(ids); return ids.toString(); }
    private Set<Integer> available(JSONObject v) {
        Set<Integer> result = new LinkedHashSet<>(); JSONArray hand = v == null ? new JSONArray() : v.optJSONArray("hand");
        if (hand != null) for (int i = 0; i < hand.length(); i++) { JSONObject c = hand.optJSONObject(i); if (c != null) result.add(c.optInt("id", -1)); }
        return result;
    }
    private void changed() {
        JSONObject v = client.view();
        if (v == null) { closeGroup(true); closePattern(); closeHistory(); selected.clear(); patterns = new JSONArray(); chosen = ""; lastVersion = -1; }
        else {
            boolean roundChanged = !lastRound.equals(v.optString("roundId")) || lastSelf != v.optInt("self");
            if (roundChanged || !lastStage.equals(v.optString("stage"))) closeGroup(true);
            if (roundChanged) { selected.clear(); hintCursor = 0; selectionMessage = ""; closeHistory(); }
            selected.retainAll(available(v));
            if (groupCards != null) for (JSONObject card : groupCards) if (!available(v).contains(card.optInt("id"))) { closeGroup(true); break; }
            boolean newVersion = lastVersion != v.optInt("version");
            lastRound = v.optString("roundId"); lastSelf = v.optInt("self"); lastStage = v.optString("stage"); lastVersion = v.optInt("version");
            if (newVersion) { closePattern(); patterns = new JSONArray(); chosen = ""; activityMessage = ""; selectionMessage = ""; if (!selected.isEmpty()) requestPreview(); }
        }
        render();
    }
    private void render() {
        if (dragging) return;
        handEnd = null;
        landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        widthDp = Math.round(getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density);
        try {
            if (client.view() == null) { renderHome(); return; }
            JSONObject v = client.view();
            ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(DARK);
            LinearLayout page = column(); page.setId(R.id.app_root); page.setPadding(0, 0, 0, 0);
            page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] { Color.rgb(34, 81, 64), Color.rgb(12, 47, 36) }));
            scroll.addView(page);
            String scrollKey = v.optString("roundId") + "/" + v.optString("stage");
            int scrolled = 0;
            if (pageScroll != null && scrollKey.equals(pageScrollKey)) {
                // Two redraws can land before one frame; the page not yet laid out still reads 0.
                scrolled = pendingScroll >= 0 ? pendingScroll : pageScroll.getScrollY();
            }
            pageScroll = scroll;
            pageScrollKey = scrollKey;
            keepScroll(scroll, scrolled);
            LinearLayout shell = column(); shell.setBackgroundColor(DARK); shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1)); setContentView(shell);
            page.addView(header(v), new LinearLayout.LayoutParams(-1, dp(48)));
            String message = !activityMessage.isEmpty() ? activityMessage : client.message();
            if (!message.isEmpty()) page.addView(status(message));
            if (!client.connected() && !client.pending()) {
                Button reconnect = button("重新连接原牌桌", "reconnect", false, client::retry); reconnect.setEnabled(!client.busy());
                page.addView(reconnect, new LinearLayout.LayoutParams(-1, dp(48)));
            }
            if (client.pending()) { Button retry = button("重试这次操作", "retry_action", true, client::retry); retry.setEnabled(!client.busy()); shell.addView(retry, new LinearLayout.LayoutParams(-1, dp(48))); }
            String stage = v.getString("stage");
            if ("waiting".equals(stage)) { waiting(page, v); return; }
            if ("roundOver".equals(stage) || "matchOver".equals(stage)) { result(page, v, shell); return; }
            page.addView(board(v), new LinearLayout.LayoutParams(-1, dp(boardHeight())));
            int self = v.getInt("self"); boolean auto = v.getJSONArray("seats").getJSONObject(self).optBoolean("auto");
            if (auto) {
                Button resume = button("电脑正在代打 · 点这里接回", "resume_big", true, () -> client.submit("resume", null));
                resume.setEnabled(canSubmit()); page.addView(resume, new LinearLayout.LayoutParams(-1, dp(48)));
            }
            page.addView(hand(v)); shell.addView(selection(v), new LinearLayout.LayoutParams(-1, dp(48)));
            LinearLayout dock = column(); dock.setId(R.id.bottom_controls); dock.setBackgroundColor(DARK);
            LinearLayout controls = row(); controls.setGravity(Gravity.CENTER); controls.setPadding(dp(4), dp(4), dp(4), dp(4));
            boolean returning = "tribute".equals(stage), own = returning ? v.getJSONArray("returnIds").length() > 0 : v.getInt("turn") == self;
            boolean can = own && !auto && canSubmit();
            String currentPlayer = v.optInt("turn", -1) >= 0 ? v.getJSONArray("seats").getJSONObject(v.getInt("turn")).optString("name", "牌友") : "牌友";
            TurnCue cue = TurnCue.resolve(client.connected(), client.busy(), client.pending(), auto, returning, own, currentPlayer);
            View turn = turnBanner(cue);
            if (landscape) { LinearLayout.LayoutParams turnParams = new LinearLayout.LayoutParams(0, -1, 1); turnParams.setMargins(dp(4), 0, dp(12), 0); controls.addView(turn, turnParams); }
            else dock.addView(turn, new LinearLayout.LayoutParams(-1, dp(56)));
            Button hint = button("提示", "hint", false, this::hint); hint.setEnabled(can); addButton(controls, hint, landscape ? 100 : 0);
            Button pass = button("不要", "pass", false, () -> client.submit("pass", null));
            pass.setEnabled(can && !returning && !v.isNull("last")); addButton(controls, pass, landscape ? 100 : 0);
            boolean valid = returning ? selected.size() == 1 && contains(v.optJSONArray("returnIds"), selected.iterator().next()) : patterns.length() > 0 && !chosen.isEmpty();
            Button play = button(returning ? "确认还牌" : "确认出牌", "play", true,
                () -> client.submit(returning ? "return" : "play", fields("ids", selectedIds(), "patternId", chosen)));
            play.setEnabled(can && valid); addButton(controls, play, landscape ? 172 : 0);
            dock.addView(controls, new LinearLayout.LayoutParams(-1, dp(60)));
            shell.addView(dock, new LinearLayout.LayoutParams(-1, -2));
        } catch (Exception e) {
            android.util.Log.e("guandan", "table could not be drawn", e);
            activityMessage = "牌桌信息暂时不完整，请重新连接";
        }
    }
    private View turnBanner(TurnCue cue) {
        LinearLayout box = column(); box.setId(R.id.turn_banner); box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(12), dp(3), dp(8), dp(3));
        box.setBackground(surface(cue.ready ? Color.rgb(242, 207, 139) : Color.rgb(26, 49, 40), 7, cue.ready ? GOLD : Color.rgb(80, 107, 89)));
        TextView title = text((cue.ready ? "▶ " : "") + cue.title, cue.ready ? 22 : 19, cue.ready ? INK : TEXT);
        title.setId(R.id.round_status); title.setMaxLines(1); title.setTypeface(Typeface.DEFAULT, Typeface.BOLD); box.addView(title);
        TextView detail = text(cue.detail, 12, cue.ready ? Color.rgb(52, 78, 61) : MUTED); detail.setId(R.id.turn_detail); detail.setMaxLines(1); box.addView(detail);
        if (!lastCueTitle.equals(cue.title)) title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        if (cue.ready && !lastCueReady && ValueAnimator.areAnimatorsEnabled()) { box.setAlpha(.55f); box.animate().alpha(1f).setDuration(600).start(); }
        lastCueReady = cue.ready; lastCueTitle = cue.title;
        return box;
    }
    private TextView status(String value) { TextView label = text(value, 15, GOLD); label.setId(R.id.status); label.setPadding(dp(14), dp(6), dp(14), dp(6)); return label; }
    private LinearLayout header(JSONObject v) {
        LinearLayout header = row(); header.setPadding(dp(8), 0, dp(8), 0); header.setBackgroundColor(DARK);
        TextView level = text("打 " + rank(v.optInt("level", 2)) + "  ·  第" + v.optInt("round") + "副", 15, GOLD); level.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        header.addView(level, new LinearLayout.LayoutParams(0, -2, 1));
        TextView code = text(v.optString("code"), 13, MUTED); code.setId(R.id.header_code); header.addView(code, new LinearLayout.LayoutParams(0, -2, 1));
        Button mode = button(compact ? "大字" : "紧凑", "mode_toggle", false, () -> {
            closeGroup(false); compact = !compact; display.edit().putBoolean("compact", compact).commit(); render();
        }); mode.setTextSize(13); mode.setContentDescription(compact ? "当前紧凑排列，切换大字" : "当前大字排列，切换紧凑"); addButton(header, mode, 72);
        String stage = v.optString("stage");
        if (landscape && ("playing".equals(stage) || "tribute".equals(stage))) {
            Button record = button("记录", "history_open", false, this::history);
            record.setTextSize(13);
            record.setContentDescription("本副出牌记录");
            addButton(header, record, 62);
        }
        boolean auto = v.optJSONArray("seats").optJSONObject(v.optInt("self")).optBoolean("auto");
        Button automatic = button(auto ? "接回" : "代打", "auto_toggle", false, () -> client.submit(auto ? "resume" : "auto", null));
        automatic.setTextSize(13); automatic.setEnabled(canSubmit() && !"waiting".equals(v.optString("stage"))); addButton(header, automatic, 62);
        Button menu = button("⋯", "rules", false, this::menu); menu.setTextSize(22); addButton(header, menu, 48);
        return header;
    }
    /** The table is rebuilt on every change; without this a small screen would jump back to the top each time. */
    private void keepScroll(ScrollView scroll, int y) {
        pendingScroll = -1;
        if (y <= 0) return;
        pendingScroll = y;
        scroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                scroll.removeOnLayoutChangeListener(this);
                int limit = y;
                if (handEnd != null && handEnd.getParent() instanceof View) {
                    // The grid keeps room for 27 cards; never stay scrolled past the last row that has cards.
                    View area = (View) handEnd.getParent();
                    limit = Math.max(0, area.getTop() + handEnd.getBottom() + dp(8) - scroll.getHeight());
                }
                scroll.scrollTo(0, Math.min(y, limit));
                if (pageScroll == scroll) pendingScroll = -1;
            }
        });
    }
    private void renderHome() {
        pageScroll = null;
        pendingScroll = -1;
        lastCueReady = false; lastCueTitle = "";
        String previousName = nickname == null ? client.name() : nickname.getText().toString();
        String previousCode = joinCode == null ? "" : joinCode.getText().toString();
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(DARK);
        LinearLayout outer = column(); outer.setId(R.id.app_root); outer.setPadding(dp(24), dp(landscape ? 18 : 38), dp(24), dp(22));
        LinearLayout page = column(); page.setPadding(dp(8), 0, dp(8), 0); int max = dp(600);
        LinearLayout.LayoutParams pageParams = new LinearLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels - dp(48), max), -2); pageParams.gravity = Gravity.CENTER_HORIZONTAL;
        outer.addView(page, pageParams); scroll.addView(outer); setContentView(scroll);
        LinearLayout title = row(); TextView brand = text("亲友掼蛋", 30, TEXT); brand.setTypeface(Typeface.SERIF, Typeface.BOLD);
        title.addView(brand, new LinearLayout.LayoutParams(0, -2, 1)); addButton(title, button("帮助", "rules", false, this::homeHelp), 70); page.addView(title);
        TextView intro = text("亲友同桌，缺人电脑来凑。", 17, MUTED); intro.setPadding(0, dp(14), 0, dp(20)); page.addView(intro);
        page.addView(text("怎么称呼你", 17, TEXT)); nickname = edit("输入称呼（可不填）", "nickname", false); nickname.setText(previousName); nickname.setFilters(new InputFilter[] { new InputFilter.LengthFilter(14) }); page.addView(nickname);
        Button create = button("建一桌，等亲友", "create_room", true, () -> { hideKeyboard(); client.join(true, "", nickname.getText().toString().trim()); });
        create.setEnabled(!client.busy()); marginAdd(page, create, 18);
        LinearLayout join = row(); joinCode = edit("8位牌桌号", "join_code", true); joinCode.setText(previousCode); joinCode.setFilters(new InputFilter[] { new InputFilter.LengthFilter(8) });
        join.addView(joinCode, new LinearLayout.LayoutParams(0, dp(54), 1));
        Button enter = button("入座", "join_room", false, () -> { hideKeyboard(); client.join(false, joinCode.getText().toString(), nickname.getText().toString().trim()); });
        enter.setEnabled(!client.busy()); addButton(join, enter, 100); marginAdd(page, join, 14);
        Button practice = button("先和电脑练一局", "practice", false, () -> { hideKeyboard(); client.startPractice(nickname.getText().toString().trim(), practiceDifficulty()); });
        practice.setEnabled(!client.busy()); marginAdd(page, practice, 20);
        Button difficulty = button("电脑难度：" + DIFFICULTY_NAMES[difficultyIndex(practiceDifficulty())], "difficulty_open", false, () -> difficultyDialog(true));
        difficulty.setEnabled(!client.busy()); marginAdd(page, difficulty, 12);
        TextView note = text("练习无需联网。原座位保存在本机应用中，重开自动回桌。", 14, MUTED); marginAdd(page, note, 16);
        if (!client.message().isEmpty()) marginAdd(page, status(client.message()), 12);
    }
    private EditText edit(String hint, String name, boolean number) {
        EditText value = new EditText(this); value.setId(id(name)); value.setTextColor(TEXT); value.setHintTextColor(MUTED); value.setTextSize(18);
        value.setHint(hint); value.setSingleLine(); value.setPadding(dp(12), dp(8), dp(12), dp(8)); value.setMinHeight(dp(54));
        value.setBackground(surface(Color.rgb(25, 50, 38), 6, Color.rgb(102, 123, 94)));
        value.setInputType(number ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS); return value;
    }
    private void marginAdd(LinearLayout parent, View child, int top) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(top); parent.addView(child, p); }
    private void waiting(LinearLayout page, JSONObject v) throws Exception {
        LinearLayout content = column(); content.setPadding(dp(20), dp(landscape ? 8 : 16), dp(20), dp(landscape ? 8 : 18)); page.addView(content);
        TextView code = text(v.getString("code"), 33, GOLD); code.setTypeface(Typeface.DEFAULT, Typeface.BOLD); code.setGravity(Gravity.CENTER); content.addView(code);
        TextView note = text("把桌号告诉亲友。对面是队友，空位由电脑补齐。", 17, TEXT); note.setGravity(Gravity.CENTER); marginAdd(content, note, 10);
        JSONArray seats = v.getJSONArray("seats"); int self = v.getInt("self");
        LinearLayout seatLine = null;
        for (int seat = 0; seat < 4; seat++) {
            final int destination = seat; JSONObject player = seats.getJSONObject(seat);
            String role = seat == self ? "你" : seat % 2 == self % 2 ? "你的队友" : "另一队";
            boolean empty = "empty".equals(player.getString("kind"));
            Button target = button(player.getString("name") + " · " + role + (empty ? "（点此换座）" : ""), empty ? "sit_" + seat : "seat_" + seat,
                seat == self, () -> { if (empty) client.submit("switch", fields("seat", destination)); });
            target.setEnabled(empty && canSubmit()); if (!empty) target.setAlpha(1f);
            if (landscape) {
                if (seat % 2 == 0) { seatLine = row(); marginAdd(content, seatLine, 10); }
                addButton(seatLine, target, 0);
            } else marginAdd(content, target, 10);
        }
        Button copy = button("复制桌号", null, false, () -> {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("掼蛋牌桌号", v.optString("code")));
            activityMessage = "桌号已复制，请发给亲友"; render();
        });
        Button exit = button("离开牌桌", "leave_open", false, this::leave);
        Button difficulty = button("电脑难度：" + difficultyName(v), "difficulty_open", false, () -> difficultyDialog(false));
        if (landscape) { LinearLayout tools = row(); addButton(tools, copy, 0); addButton(tools, difficulty, 0); addButton(tools, exit, 0); marginAdd(content, tools, 12); }
        else { marginAdd(content, copy, 14); marginAdd(content, difficulty, 10); }
        Button start = button("开始 · 空位电脑补齐", "start_game", true, () -> client.submit("start", null));
        start.setEnabled(v.getInt("host") == self && canSubmit()); marginAdd(content, start, 12);
        if (!landscape) marginAdd(content, exit, 10);
    }
    private float fontScale() {
        return getResources().getConfiguration().fontScale;
    }
    private int tagHeight() {
        return Math.round(36 * Math.max(1f, fontScale()));
    }
    private int boardHeight() {
        if (landscape) return Math.max(80, tagHeight() + 45);
        return 2 * tagHeight() + 141;
    }
    private int recordWidth() {
        return Math.round(54 * Math.max(1f, fontScale())) + 28;
    }
    private int measuredDp(View view) {
        int free = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        view.measure(free, free);
        return (int) Math.ceil(view.getMeasuredWidth() / getResources().getDisplayMetrics().density);
    }
    /** edge is the distance from the top, or from the bottom for bottom gravity. */
    private void place(FrameLayout board, View view, int height, int gravity, int side, int edge) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, height < 0 ? height : dp(height), gravity);
        if ((gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM) p.bottomMargin = dp(edge);
        else p.topMargin = dp(edge);
        if ((gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.RIGHT) p.rightMargin = dp(side);
        else p.leftMargin = dp(side);
        board.addView(view, p);
    }

    private static final class Table {
        final JSONObject[] plays = new JSONObject[4];
        int top = -1;
        boolean finished;
    }
    /** What each seat last did in the newest trick. A trick that just ended stays until the next lead. */
    private Table table(JSONObject v) throws Exception {
        Table table = new Table();
        JSONArray history = v.optJSONArray("history");
        JSONObject last = v.optJSONObject("last");
        if (history == null) {
            // An older server sends no history, only the trick in progress.
            JSONArray displays = v.optJSONArray("displays");
            for (int seat = 0; displays != null && seat < 4; seat++) {
                table.plays[seat] = displays.optJSONObject(seat);
            }
        } else {
            int[] seats = new int[history.length()];
            int[] tricks = new int[history.length()];
            for (int i = 0; i < history.length(); i++) {
                seats[i] = history.getJSONObject(i).getInt("seat");
                tricks[i] = history.getJSONObject(i).getInt("trick");
            }
            int[] latest = TableTrick.latest(seats, tricks);
            int best = -1;
            for (int seat = 0; seat < 4; seat++) {
                if (latest[seat] < 0) continue;
                JSONObject turn = history.getJSONObject(latest[seat]);
                table.plays[seat] = turn;
                if (turn.optJSONObject("pattern") != null && latest[seat] > best) {
                    best = latest[seat];
                    table.top = seat;
                }
            }
            table.finished = last == null && history.length() > 0;
        }
        if (last != null) {
            // Also right when the history began in the middle of this trick.
            table.top = last.getInt("seat");
            table.plays[table.top] = last;
        }
        return table;
    }
    private FrameLayout board(JSONObject v) throws Exception {
        FrameLayout board = new FrameLayout(this);
        board.setId(R.id.table_board);
        int self = v.getInt("self");
        int partner = (self + 2) % 4, left = (self + 3) % 4, right = (self + 1) % 4;
        Table table = table(v);
        int tag = tagHeight();
        boolean slim = landscape && widthDp < 700 * Math.max(1f, fontScale());
        View partnerTag = person(v, partner, slim);
        View leftTag = person(v, left, slim);
        View rightTag = person(v, right, slim);
        if (landscape) {
            int partnerWidth = measuredDp(partnerTag), leftWidth = measuredDp(leftTag), rightWidth = measuredDp(rightTag);
            // Centred when its cards still get 210dp beside it; otherwise it moves left to make room.
            int centred = widthDp / 2 - partnerWidth / 2;
            int roomy = widthDp - rightWidth - 17 - 210 - 4 - partnerWidth;
            int partnerLeft = Math.max(leftWidth + 18, Math.min(centred, roomy));
            int beside = partnerLeft + partnerWidth + 4;
            place(board, leftTag, -2, Gravity.TOP | Gravity.LEFT, 9, 3);
            place(board, partnerTag, -2, Gravity.TOP | Gravity.LEFT, partnerLeft, 3);
            place(board, rightTag, -2, Gravity.TOP | Gravity.RIGHT, 9, 3);
            addPlay(board, v, table, partner, widthDp - rightWidth - 17 - beside, Gravity.TOP | Gravity.LEFT, beside, Math.max(0, 3 + (tag - 40) / 2));
            int third = widthDp / 3 - 12;
            addPlay(board, v, table, left, third, Gravity.BOTTOM | Gravity.LEFT, 6, 1);
            addPlay(board, v, table, self, third, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 1);
            addPlay(board, v, table, right, third, Gravity.BOTTOM | Gravity.RIGHT, 6, 1);
            return board;
        }
        int sideTop = 3 + tag + 2 + 40 + 2;
        place(board, partnerTag, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 3);
        addPlay(board, v, table, partner, widthDp - 16, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 3 + tag + 2);
        place(board, leftTag, -2, Gravity.TOP | Gravity.LEFT, 9, sideTop);
        place(board, rightTag, -2, Gravity.TOP | Gravity.RIGHT, 9, sideTop);
        int half = widthDp / 2 - 10;
        addPlay(board, v, table, left, half, Gravity.TOP | Gravity.LEFT, 6, sideTop + tag + 2);
        addPlay(board, v, table, right, half, Gravity.TOP | Gravity.RIGHT, 6, sideTop + tag + 2);
        Button record = button("出牌记录", "history_open", false, this::history);
        record.setTextSize(13);
        record.setContentDescription("本副出牌记录");
        FrameLayout.LayoutParams recordParams = new FrameLayout.LayoutParams(dp(recordWidth()), dp(48), Gravity.BOTTOM | Gravity.RIGHT);
        recordParams.rightMargin = dp(6);
        recordParams.bottomMargin = dp(2);
        board.addView(record, recordParams);
        addPlay(board, v, table, self, widthDp - 2 * (recordWidth() + 12), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 6);
        if (table.finished) {
            TextView note = text("上一轮", 13, MUTED);
            note.setId(R.id.last_trick);
            place(board, note, -2, Gravity.BOTTOM | Gravity.LEFT, 12, 18);
        }
        return board;
    }
    private void addPlay(FrameLayout board, JSONObject v, Table table, int seat, int room, int gravity, int side, int edge) throws Exception {
        JSONObject turn = table.plays[seat];
        if (turn == null) return;
        place(board, played(v, turn, seat, room, table.top == seat, table.finished), 40, gravity, side, edge);
    }
    private String cardName(JSONObject card) {
        return suitName(card.optString("suit")) + rank(card.optInt("rank"));
    }
    /** One seat's action beside its seat: the cards, or 不要. Cards overlap, then shorten to "+k", as room runs out. */
    private View played(JSONObject v, JSONObject turn, int seat, int room, boolean top, boolean finished) throws Exception {
        JSONObject pattern = turn.optJSONObject("pattern");
        JSONArray cards = turn.optJSONArray("cards");
        boolean own = seat == v.getInt("self");
        String who = own ? "你" : v.getJSONArray("seats").getJSONObject(seat).getString("name");
        LinearLayout line = row();
        line.setId(id("play_" + seat));
        line.setPadding(dp(4), dp(2), dp(4), dp(2));
        line.setAlpha(finished ? .75f : 1f);
        line.setFocusable(true);
        String spoken = (finished ? "上一轮，" : "") + who;
        if (pattern == null || cards == null || cards.length() == 0) {
            TextView pass = text(own ? "你 · 不要" : "不要", 16, TEXT);
            pass.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            pass.setMaxLines(1);
            pass.setGravity(Gravity.CENTER);
            pass.setPadding(dp(8), 0, dp(8), 0);
            line.setBackground(surface(Color.rgb(26, 49, 40), 6, Color.rgb(80, 107, 89)));
            line.addView(pass, new LinearLayout.LayoutParams(-2, dp(34)));
            line.setContentDescription(spoken + "不要");
            return line;
        }
        String name = pattern.optString("name");
        String mark = top ? (finished ? "上轮最大" : "最大") : "";
        String full = (own ? "你 · " : "") + name + (mark.isEmpty() ? "" : " · " + mark);
        String brief = mark.isEmpty() ? (own ? "你" : "") : mark;
        TextView label = text("", 11, top ? GOLD : MUTED);
        label.setMaxLines(1);
        float density = getResources().getDisplayMetrics().density;
        int count = cards.length(), inner = room - 8, step = 0;
        String shownLabel = "";
        for (String candidate : new String[] { full, brief, "" }) {
            int labelWidth = candidate.isEmpty() ? 0 : Math.round(label.getPaint().measureText(candidate) / density) + 6;
            shownLabel = candidate;
            step = TableTrick.step(count, 28, 3, inner - labelWidth);
            // 18dp keeps each card's rank and suit corner clear of the next card.
            if (step >= 18) break;
        }
        int visible = count;
        if (step < 12) {
            step = 12;
            visible = Math.max(1, Math.min(count, (inner - 28 - 26) / 12 + 1));
        }
        if (!shownLabel.isEmpty()) {
            label.setText(shownLabel);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(-2, -2);
            labelParams.rightMargin = dp(6);
            line.addView(label, labelParams);
        }
        FrameLayout fan = new FrameLayout(this);
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < count; i++) {
            JSONObject card = cards.getJSONObject(i);
            if (i > 0) names.append("、");
            names.append(cardName(card));
            if (i >= visible) continue;
            boolean wild = card.getInt("rank") == v.optInt("level") && "H".equals(card.getString("suit"));
            PokerCardView mini = new PokerCardView(this, card.getInt("rank"), card.getString("suit"), wild);
            mini.setId(R.id.played_card);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(28), dp(34));
            p.leftMargin = dp(i * step);
            fan.addView(mini, p);
        }
        line.addView(fan, new LinearLayout.LayoutParams(dp(28 + (visible - 1) * step), dp(34)));
        if (visible < count) {
            TextView more = text("+" + (count - visible), 12, TEXT);
            more.setPadding(dp(4), 0, 0, 0);
            line.addView(more);
        }
        if (top) line.setBackground(surface(Color.rgb(45, 77, 54), 6, GOLD));
        String standing = top ? (finished ? "，上一轮最大" : "，目前最大") : "";
        line.setContentDescription(spoken + "出" + name + "，" + names + standing);
        return line;
    }
    private View person(JSONObject v, int seat, boolean slim) throws Exception {
        JSONObject player = v.getJSONArray("seats").getJSONObject(seat);
        boolean mate = seat % 2 == v.getInt("self") % 2;
        boolean playing = "playing".equals(v.optString("stage"));
        LinearLayout person = row();
        person.setId(id("seat_" + seat));
        person.setPadding(dp(6), dp(3), dp(6), dp(3));
        LinearLayout details = column();
        if (!slim) {
            TextView icon = text(player.getString("name").substring(0, 1), 15, GOLD);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(surface(Color.rgb(53, 83, 58), 20, Color.rgb(117, 138, 98)));
            person.addView(icon, new LinearLayout.LayoutParams(dp(30), dp(30)));
            details.setPadding(dp(7), 0, 0, 0);
        }
        boolean active = playing && v.optInt("turn") == seat;
        if (active) person.setBackground(surface(Color.rgb(45, 77, 54), 7, GOLD));
        // The name may be long; the card count beside it must stay readable.
        LinearLayout first = row();
        TextView name = text((active ? "▶ " : "") + player.getString("name"), 14, TEXT);
        name.setMaxLines(1);
        name.setMaxWidth(dp(Math.round(96 * Math.max(1f, fontScale()))));
        first.addView(name);
        int count = player.optInt("count");
        TextView left = text("  " + (playing && count == 0 ? "已出完" : count + "张"), 14, TEXT);
        left.setMaxLines(1);
        first.addView(left);
        details.addView(first);
        String kind = "ai".equals(player.optString("kind")) ? "电脑" : player.optBoolean("auto") ? "电脑代打" : player.optBoolean("connected") ? "已入座" : "暂时离线";
        TextView team = text((mate ? "你的队友" : "另一队") + " · " + kind, 10, mate ? GOLD : MUTED);
        team.setMaxLines(1);
        details.addView(team);
        person.addView(details);
        return person;
    }
    private View hand(JSONObject v) throws Exception {
        handEnd = null;
        JSONArray source = v.getJSONArray("hand"); LinearLayout area = column(); area.setId(R.id.hand); area.setPadding(dp(8), dp(4), dp(8), 0);
        TextView measure = text(compact ? "10♠" : "10", compact ? 18 : 21, INK); measure.setTypeface(Typeface.SERIF, Typeface.BOLD);
        int minimumWidth = Math.max(52, Math.round(measure.getPaint().measureText(measure.getText().toString()) / getResources().getDisplayMetrics().density) + 12);
        int columns = Math.min(14, Math.max(3, (widthDp - 16) / (minimumWidth + 4)));
        List<JSONObject> cards = new ArrayList<>(); for (int i = 0; i < source.length(); i++) cards.add(source.getJSONObject(i));
        if (!compact) {
            Map<Integer, JSONObject> byId = new LinkedHashMap<>();
            for (JSONObject card : cards) byId.put(card.getInt("id"), card);
            cards = new ArrayList<>();
            for (Integer cardId : shownOrder(v)) cards.add(byId.get(cardId));
            area.setOnDragListener((target, event) -> dropInGap(area, event));
        }
        if (compact) {
            Map<Integer, List<JSONObject>> groups = new LinkedHashMap<>();
            for (JSONObject card : cards) { int rank = card.getInt("rank"), key = rank >= 16 ? 16 : rank; if (!groups.containsKey(key)) groups.put(key, new ArrayList<>()); groups.get(key).add(card); }
            List<List<JSONObject>> values = new ArrayList<>(groups.values());
            for (int start = 0; start < values.size(); start += columns) {
                LinearLayout line = row(); line.setGravity(Gravity.BOTTOM); int max = 1;
                for (int j = start; j < Math.min(values.size(), start + columns); j++) max = Math.max(max, Math.min(3, values.get(j).size()));
                int overlap = Math.max(26, Math.round(22 * getResources().getConfiguration().fontScale + 4));
                int badgeHeight = Math.round(16 * getResources().getConfiguration().fontScale);
                int height = badgeHeight + cardHeight() + (max - 1) * overlap;
                for (int j = start; j < Math.min(values.size(), start + columns); j++) {
                    List<JSONObject> group = values.get(j); FrameLayout pile = new FrameLayout(this); pile.setId(id("group_" + (group.get(0).getInt("rank") >= 16 ? 16 : group.get(0).getInt("rank"))));
                    int visible = Math.min(3, group.size()), selectedCount = 0;
                    for (JSONObject c : group) if (selected.contains(c.getInt("id"))) selectedCount++;
                    for (int k = 0; k < visible; k++) {
                        View card = card(group.get(k), v, false); FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, dp(cardHeight()), Gravity.BOTTOM); p.bottomMargin = dp((visible - 1 - k) * overlap); pile.addView(card, p);
                    }
                    TextView count = text("共" + group.size() + "张" + (selectedCount > 0 ? " · 选" + selectedCount : ""), 10, GOLD); count.setMaxLines(1);
                    FrameLayout.LayoutParams countParams = new FrameLayout.LayoutParams(-1, dp(badgeHeight), Gravity.TOP); countParams.topMargin = dp((max - visible) * overlap); pile.addView(count, countParams);
                    pile.setClickable(true); pile.setFocusable(true); pile.setContentDescription("一组" + rank(group.get(0).getInt("rank")) + "，共" + group.size() + "张，已选" + selectedCount + "张，点按展开全部选牌");
                    pile.setOnClickListener(x -> openGroup(group));
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(height), 1); p.setMargins(dp(2), 0, dp(2), 0); line.addView(pile, p);
                }
                for (int j = line.getChildCount(); j < columns; j++) line.addView(new View(this), new LinearLayout.LayoutParams(0, dp(height), 1));
                area.addView(line);
            }
        } else {
            int rows = Math.max((27 + columns - 1) / columns, (cards.size() + columns - 1) / columns);
            for (int r = 0; r < rows; r++) {
                LinearLayout line = row(); line.setClipChildren(false); line.setClipToPadding(false);
                if (!cards.isEmpty() && r == (cards.size() - 1) / columns) handEnd = line;
                for (int c = 0; c < columns; c++) {
                    int index = r * columns + c; View item = index < cards.size() ? card(cards.get(index), v, true) : new View(this);
                    if (index >= cards.size()) item.setOnDragListener((target, event) -> dropOn(target, event, null));
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(cardHeight()), 1); p.setMargins(dp(2), 0, dp(2), dp(4)); line.addView(item, p);
                }
                area.addView(line);
            }
        }
        return area;
    }
    private FrameLayout card(JSONObject c, JSONObject v, boolean interactive) throws Exception {
        int cardId = c.getInt("id"), rank = c.getInt("rank"); boolean on = selected.contains(cardId), red = isRed(c);
        FrameLayout card = new FrameLayout(this); if (interactive) card.setId(id("card_" + cardId));
        card.setPadding(dp(1), dp(1), dp(1), dp(1)); card.setSelected(on);
        card.setBackground(surface(on ? Color.rgb(244, 224, 175) : PAPER, 4, on ? GOLD : Color.rgb(207, 200, 180))); card.setElevation(dp(on ? 4 : 2));
        card.setTranslationY(on ? -dp(4) : 0);
        boolean wild = rank == v.optInt("level") && "H".equals(c.getString("suit"));
        PokerCardView face = new PokerCardView(this, rank, c.getString("suit"), wild); face.setSelected(on);
        card.addView(face, new FrameLayout.LayoutParams(-1, -1));
        String description = suitName(c.getString("suit")) + rank(rank) + (wild ? "，红桃配牌" : "");
        card.setContentDescription((on ? "已选中，" : "") + description + (interactive ? "，点按选择或取消" : ""));
        if (interactive) {
            card.setClickable(true); card.setFocusable(true); card.setOnClickListener(x -> toggle(cardId));
            card.setTag(cardId);
            card.setOnLongClickListener(x -> lift(x, cardId));
            card.setOnDragListener((target, event) -> dropOn(target, event, cardId));
        }
        return card;
    }
    private boolean screenReader() {
        AccessibilityManager manager = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        return manager != null && manager.isTouchExplorationEnabled();
    }
    private List<Integer> arrangement(JSONObject v) {
        String round = v.optString("roundId");
        if (!arrangedRound.equals(round)) {
            arranged = HandOrder.decode(display.getString("handOrder", ""), round);
            arrangedRound = round;
        }
        return arranged;
    }
    private List<Integer> shownOrder(JSONObject v) {
        List<Integer> dealt = new ArrayList<>();
        JSONArray hand = v.optJSONArray("hand");
        for (int i = 0; hand != null && i < hand.length(); i++) dealt.add(hand.optJSONObject(i).optInt("id"));
        return HandOrder.apply(arrangement(v), dealt);
    }
    private void arrange(JSONObject v, List<Integer> order) {
        arranged = order;
        arrangedRound = v.optString("roundId");
        display.edit().putString("handOrder", HandOrder.encode(arrangedRound, order)).apply();
    }
    private void resetArrangement() {
        arranged = new ArrayList<>();
        display.edit().remove("handOrder").apply();
        selectionMessage = "手牌已恢复默认顺序";
        render();
    }
    /** The reachable way to arrange for anyone who cannot drag: the chosen cards go to the front. */
    private void tidy() {
        JSONObject v = client.view();
        if (v == null || selected.isEmpty()) return;
        List<Integer> order = shownOrder(v);
        Integer front = null;
        for (Integer cardId : order) {
            if (!selected.contains(cardId)) { front = cardId; break; }
        }
        arrange(v, HandOrder.move(order, new LinkedHashSet<>(selected), front));
        selected.clear(); patterns = new JSONArray(); chosen = ""; previewGeneration++;
        selectionMessage = "选中的牌已移到最前";
        render();
    }
    private boolean lift(View card, int cardId) {
        JSONObject v = client.view();
        // Returning false lets the press end as an ordinary tap.
        if (v == null || client.busy() || screenReader()) return false;
        if (v.optJSONArray("seats").optJSONObject(v.optInt("self")).optBoolean("auto")) return false;
        if (!card.startDragAndDrop(ClipData.newPlainText("card", ""), new View.DragShadowBuilder(card), cardId, 0)) return false;
        dragging = true;
        tapAfterDrag = -1;
        card.setAlpha(.35f);
        return true;
    }
    private void mark(View target, int side) {
        if (marked == target && markedSide == side) return;
        if (marked != null) marked.setForeground(null);
        marked = side == 0 ? null : target;
        markedSide = side;
        if (marked == null) return;
        GradientDrawable bar = new GradientDrawable();
        bar.setColor(Color.rgb(244, 187, 70));
        bar.setCornerRadius(dp(2));
        LayerDrawable drawable = new LayerDrawable(new Drawable[] { bar });
        drawable.setLayerWidth(0, dp(6));
        drawable.setLayerGravity(0, (side > 0 ? Gravity.RIGHT : Gravity.LEFT) | Gravity.FILL_VERTICAL);
        marked.setForeground(drawable);
    }
    /** A card dropped on the left half of another goes before it, on the right half after it; an empty place means the end. */
    private boolean dropOn(View target, DragEvent event, Integer targetId) {
        if (!(event.getLocalState() instanceof Integer)) return false;
        int action = event.getAction();
        boolean after = targetId != null && event.getX() >= target.getWidth() / 2f;
        if (action == DragEvent.ACTION_DRAG_LOCATION) {
            mark(target, after ? 1 : -1);
            edgeScroll(target, event.getY());
        }
        else if (action == DragEvent.ACTION_DRAG_EXITED && marked == target) mark(target, 0);
        else if (action == DragEvent.ACTION_DROP) drop((Integer) event.getLocalState(), targetId, after);
        else if (action == DragEvent.ACTION_DRAG_ENDED) finishDrag();
        return true;
    }
    /** A drop between cards counts for the nearest card. */
    private boolean dropInGap(ViewGroup area, DragEvent event) {
        if (!(event.getLocalState() instanceof Integer)) return false;
        if (event.getAction() == DragEvent.ACTION_DRAG_ENDED) finishDrag();
        if (event.getAction() == DragEvent.ACTION_DRAG_LOCATION) edgeScroll(area, event.getY());
        if (event.getAction() != DragEvent.ACTION_DROP) return true;
        ViewGroup line = null;
        float lineDistance = Float.MAX_VALUE;
        for (int i = 0; i < area.getChildCount(); i++) {
            View child = area.getChildAt(i);
            float distance = Math.max(0, Math.max(child.getTop() - event.getY(), event.getY() - child.getBottom()));
            if (child instanceof ViewGroup && distance < lineDistance) { line = (ViewGroup) child; lineDistance = distance; }
        }
        if (line == null) return false;
        float x = event.getX() - line.getLeft();
        View cell = null;
        float cellDistance = Float.MAX_VALUE;
        for (int i = 0; i < line.getChildCount(); i++) {
            View child = line.getChildAt(i);
            float distance = Math.max(0, Math.max(child.getLeft() - x, x - child.getRight()));
            if (distance < cellDistance) { cell = child; cellDistance = distance; }
        }
        if (cell == null) return false;
        Integer targetId = cell.getTag() instanceof Integer ? (Integer) cell.getTag() : null;
        drop((Integer) event.getLocalState(), targetId, targetId != null && x >= (cell.getLeft() + cell.getRight()) / 2f);
        return true;
    }
    private void drop(int dragged, Integer targetId, boolean after) {
        JSONObject v = client.view();
        if (v == null) return;
        if (targetId != null && targetId == dragged) {
            // Pressed and released on the same card: the player meant a tap.
            tapAfterDrag = dragged;
            return;
        }
        List<Integer> order = shownOrder(v);
        Set<Integer> moving = new LinkedHashSet<>();
        if (selected.contains(dragged)) moving.addAll(selected);
        else moving.add(dragged);
        moving.retainAll(order);
        if (moving.isEmpty() || (targetId != null && moving.contains(targetId))) return;
        Integer before = targetId;
        if (targetId != null && after) {
            before = null;
            for (int i = order.indexOf(targetId) + 1; i < order.size(); i++) {
                if (!moving.contains(order.get(i))) { before = order.get(i); break; }
            }
        }
        arrange(v, HandOrder.move(order, moving, before));
    }
    /** Holding a dragged card near the top or bottom edge scrolls a hand that does not fit the screen. */
    private void edgeScroll(View under, float y) {
        if (pageScroll == null) return;
        int[] place = new int[2];
        under.getLocationOnScreen(place);
        float pointer = place[1] + y;
        pageScroll.getLocationOnScreen(place);
        int next = 0;
        if (pointer > place[1] + pageScroll.getHeight() - dp(48)) next = 1;
        else if (pointer < place[1] + dp(48)) next = -1;
        if (next == edge) return;
        edge = next;
        pageScroll.removeCallbacks(edgeTick);
        if (edge != 0) pageScroll.post(edgeTick);
    }
    private void edgeStep() {
        if (!dragging || edge == 0 || pageScroll == null) return;
        pageScroll.scrollBy(0, edge * dp(6));
        pageScroll.postDelayed(edgeTick, 16);
    }
    /** Every listening view hears the end of a drag; only the first call acts. */
    private void finishDrag() {
        if (!dragging) return;
        dragging = false;
        edge = 0;
        mark(null, 0);
        int tap = tapAfterDrag;
        tapAfterDrag = -1;
        render();
        if (tap >= 0) toggle(tap);
    }
    private void stopDrag() {
        if (!dragging) return;
        dragging = false;
        edge = 0;
        tapAfterDrag = -1;
        mark(null, 0);
        getWindow().getDecorView().cancelDragAndDrop();
    }
    private boolean contains(JSONArray values, int id) { if (values != null) for (int i = 0; i < values.length(); i++) if (values.optInt(i, -1) == id) return true; return false; }
    private void toggle(int card) {
        JSONObject v = client.view(); if (v == null || client.busy()) return;
        if (v.optJSONArray("seats").optJSONObject(v.optInt("self")).optBoolean("auto")) return;
        if ("tribute".equals(v.optString("stage"))) {
            if (!contains(v.optJSONArray("returnIds"), card)) { selectionMessage = "请选提示范围内的一张还牌"; render(); return; }
            boolean had = selected.contains(card); selected.clear(); if (!had) selected.add(card);
        } else if (selected.contains(card)) selected.remove(card);
        else if (selected.size() < 10) selected.add(card);
        else { selectionMessage = "一手最多选10张牌"; render(); return; }
        patterns = new JSONArray(); chosen = ""; selectionMessage = ""; render(); requestPreview();
    }
    private LinearLayout selection(JSONObject v) {
        LinearLayout line = row(); line.setPadding(dp(10), 0, dp(10), 0);
        String summary = selectionMessage;
        if (summary.isEmpty()) summary = selected.isEmpty() ? "你 · " + v.optJSONArray("hand").length() + "张　" + (compact ? "点牌组展开选牌" : screenReader() ? "点牌选择；选中后点理牌可移到最前" : "点牌选择；长按拖动可挪牌") : "已选 " + selected.size() + " 张" + (!chosen.isEmpty() ? " · " + patternName(chosen) + " · 可以出" : "");
        TextView label = text(summary, 13, GOLD); label.setId(R.id.selection_info); line.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        if (patterns.length() > 1) { Button choices = button("换牌型", "pattern_choice", false, this::choosePattern); choices.setTextSize(12); addButton(line, choices, 80); }
        if (!compact && !selected.isEmpty() && patterns.length() <= 1) {
            Button tidy = button("理牌", "tidy", false, this::tidy);
            tidy.setTextSize(12);
            tidy.setContentDescription("理牌，把选中的牌移到最前");
            addButton(line, tidy, 60);
        }
        Button clear = button("取消选牌", "selection_clear", false, () -> { selected.clear(); patterns = new JSONArray(); chosen = ""; selectionMessage = ""; previewGeneration++; render(); });
        clear.setTextSize(12); clear.setEnabled(!selected.isEmpty()); addButton(line, clear, 92); return line;
    }
    private void requestPreview() {
        JSONObject v = client.view(); if (v == null || selected.isEmpty() || !"playing".equals(v.optString("stage")) || v.optInt("turn") != v.optInt("self")) return;
        final int generation = ++previewGeneration, version = v.optInt("version"); final String key = selectedKey();
        client.preview(selectedIds(), response -> {
            if (generation != previewGeneration || !key.equals(selectedKey()) || client.view() == null || client.view().optInt("version") != version) return;
            patterns = response.optJSONArray("patterns"); if (patterns == null) patterns = new JSONArray();
            boolean found = false; for (int i = 0; i < patterns.length(); i++) if (chosen.equals(patterns.optJSONObject(i).optString("id"))) found = true;
            if (!found) chosen = patterns.length() > 0 ? patterns.optJSONObject(0).optString("id") : "";
            selectionMessage = patterns.length() == 0 ? response.optString("message", "请重新选牌") : ""; render();
        });
    }
    private String patternName(String pattern) { for (int i = 0; i < patterns.length(); i++) if (pattern.equals(patterns.optJSONObject(i).optString("id"))) return patterns.optJSONObject(i).optString("name"); return ""; }
    private void hint() {
        JSONObject v = client.view(); if (v == null) return; final int version = v.optInt("version");
        client.hint(hintCursor++, response -> {
            if (client.view() == null || client.view().optInt("version") != version) return;
            selected.clear(); JSONArray ids = response.optJSONArray("ids"); if (ids != null) for (int i = 0; i < ids.length(); i++) selected.add(ids.optInt(i));
            chosen = response.optString("patternId", ""); patterns = new JSONArray();
            selectionMessage = ids == null || ids.length() == 0 ? "这手压不过，可以点不要" : "已选候选牌，请确认；再点提示可换一手";
            render(); requestPreview();
        });
    }
    private AlertDialog.Builder dialog(String title) { return new AlertDialog.Builder(new ContextThemeWrapper(this, R.style.AppDialogTheme)).setTitle(title); }
    private void choosePattern() {
        JSONObject snapshot = client.view(); if (snapshot == null) return;
        final int version = snapshot.optInt("version"); final String round = snapshot.optString("roundId"), selection = selectedKey();
        String[] names = new String[patterns.length()], ids = new String[patterns.length()];
        for (int i = 0; i < names.length; i++) { JSONObject p = patterns.optJSONObject(i); names[i] = p.optString("name"); JSONArray substitutions = p.optJSONArray("substitutions");
            ids[i] = p.optString("id");
            if (substitutions != null && substitutions.length() > 0) names[i] += "（配牌作" + rank(substitutions.optJSONObject(0).optInt("rank")) + "）"; }
        patternDialog = dialog("这手牌按哪种牌型出").setItems(names, (d, which) -> {
            JSONObject current = client.view();
            if (current == null || current.optInt("version") != version || !round.equals(current.optString("roundId")) || !selection.equals(selectedKey())) {
                activityMessage = "牌局已更新，请重新选择牌型"; render(); return;
            }
            chosen = ids[which]; render();
        }).setNegativeButton("返回", null).create();
        patternDialog.setOnDismissListener(d -> patternDialog = null); patternDialog.show();
    }
    private void closePattern() { if (patternDialog != null) { AlertDialog old = patternDialog; patternDialog = null; old.dismiss(); } }
    private void openGroup(List<JSONObject> cards) {
        if (client.busy() || client.view() == null) return;
        groupBefore = new LinkedHashSet<>(selected); groupCards = cards; groupCommitted = false;
        LinearLayout box = column(); box.setPadding(dp(12), dp(8), dp(12), dp(8));
        final Map<Integer, FrameLayout> tiles = new LinkedHashMap<>();
        try {
            int columns = Math.min(6, Math.max(3, (widthDp - 64) / 68));
            for (int start = 0; start < cards.size(); start += columns) {
                LinearLayout line = row();
                for (int i = start; i < Math.min(cards.size(), start + columns); i++) {
                    JSONObject c = cards.get(i); int cardId = c.getInt("id"); FrameLayout tile = card(c, client.view(), false); tile.setId(id("card_" + cardId)); tiles.put(cardId, tile);
                    tile.setClickable(true); tile.setFocusable(true); tile.setOnClickListener(x -> {
                        JSONObject v = client.view(); if (v == null) return;
                        if ("tribute".equals(v.optString("stage"))) {
                            if (!contains(v.optJSONArray("returnIds"), cardId)) return;
                            boolean had = selected.contains(cardId); selected.clear(); if (!had) selected.add(cardId);
                        } else if (selected.contains(cardId)) selected.remove(cardId); else if (selected.size() < 10) selected.add(cardId);
                        for (Map.Entry<Integer, FrameLayout> entry : tiles.entrySet()) {
                            boolean on = selected.contains(entry.getKey()); entry.getValue().setSelected(on);
                            entry.getValue().setBackground(surface(on ? Color.rgb(244, 224, 175) : PAPER, 4, on ? GOLD : Color.rgb(207, 200, 180)));
                            entry.getValue().setTranslationY(on ? -dp(4) : 0);
                            String oldDescription = entry.getValue().getContentDescription().toString().replace("已选中，", "");
                            entry.getValue().setContentDescription((on ? "已选中，" : "") + oldDescription);
                        }
                    });
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(60), dp(78)); p.setMargins(dp(4), dp(5), dp(4), dp(5)); line.addView(tile, p);
                }
                box.addView(line);
            }
            ScrollView scroll = new ScrollView(this); scroll.addView(box);
            groupDialog = dialog("选择手牌 · 选好后仍需确认出牌").setView(scroll).setNegativeButton("取消", (d, which) -> {})
                .setPositiveButton("选好了", (d, which) -> { groupCommitted = true; patterns = new JSONArray(); chosen = ""; selectionMessage = ""; render(); requestPreview(); }).create();
            groupDialog.setOnDismissListener(d -> {
                if (!groupCommitted && groupBefore != null) { selected.clear(); selected.addAll(groupBefore); selected.retainAll(available(client.view())); }
                groupDialog = null; groupCards = null; groupBefore = null; render();
            });
            groupDialog.show(); groupDialog.getButton(AlertDialog.BUTTON_POSITIVE).setId(R.id.group_close);
        } catch (Exception e) { activityMessage = "请重新选择这组牌"; render(); }
    }
    private void closeGroup(boolean keep) {
        if (groupDialog != null) { groupCommitted = keep; AlertDialog old = groupDialog; groupDialog = null; old.dismiss(); }
    }
    private void result(LinearLayout page, JSONObject v, LinearLayout shell) throws Exception {
        lastCueReady = false; lastCueTitle = "";
        LinearLayout box = column(); box.setPadding(dp(28), dp(20), dp(28), dp(20)); page.addView(box);
        boolean match = "matchOver".equals(v.getString("stage")); JSONObject result = v.getJSONObject("result");
        TextView title = text(match ? "本场结束 · 已过 A" : "第" + v.getInt("round") + "副结束", 27, GOLD); title.setGravity(Gravity.CENTER); box.addView(title);
        int own = v.getInt("self") % 2, winner = result.getInt("winner");
        boolean won = winner == own;
        LinearLayout ribbon = row(); ribbon.setId(R.id.result_banner); ribbon.setGravity(Gravity.CENTER);
        ribbon.setPadding(dp(12), dp(5), dp(12), dp(5)); ribbon.setBackground(surface(won ? Color.rgb(44, 65, 40) : Color.rgb(34, 56, 64), 12, won ? GOLD : Color.rgb(148, 179, 193)));
        ResultEmblemView emblem = new ResultEmblemView(this, won); ribbon.addView(emblem, new LinearLayout.LayoutParams(dp(68), dp(68)));
        TextView resultMessage = text((match ? "本场" : "本副") + (won ? "获胜" : "失利"), 29, won ? GOLD : Color.rgb(186, 212, 222));
        resultMessage.setId(R.id.result_message); resultMessage.setTypeface(Typeface.DEFAULT, Typeface.BOLD); ribbon.addView(resultMessage);
        marginAdd(box, ribbon, 12);
        String resultKey = v.optString("roundId") + ":" + v.optString("stage");
        boolean firstResult = !resultKey.equals(display.getString("shownResult", ""));
        if (firstResult) {
            display.edit().putString("shownResult", resultKey).apply();
            resultAnimationKey = resultKey;
            resultAnimationStarted = ValueAnimator.areAnimatorsEnabled() ? android.os.SystemClock.uptimeMillis() : -1;
        }
        long elapsed = android.os.SystemClock.uptimeMillis() - resultAnimationStarted;
        if (resultAnimationStarted >= 0 && resultKey.equals(resultAnimationKey) && elapsed < 850 && ValueAnimator.areAnimatorsEnabled()) {
            // A submitted last card can publish both its accepted state and busy=false.
            // Continue the same 850ms reveal when either notification rebuilds the view.
            float progress = Math.max(0f, elapsed / 850f), scale = .88f + .12f * progress;
            ribbon.setAlpha(.15f + .85f * progress); ribbon.setScaleX(scale); ribbon.setScaleY(scale);
            ribbon.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(850 - elapsed)
                .setInterpolator(new android.view.animation.LinearInterpolator()).start();
            emblem.setRotation((won ? -15f : 10f) * (1f - progress));
            emblem.animate().rotation(0).setDuration(850 - elapsed).setInterpolator(new android.view.animation.LinearInterpolator()).start();
        }
        TextView outcome = text((winner == own ? "你们" : "另一队") + (match ? "过A获胜" : "升" + result.getInt("upgrade") + "级"), 21, TEXT); outcome.setGravity(Gravity.CENTER); marginAdd(box, outcome, 15);
        JSONArray order = result.getJSONArray("order"), seats = v.getJSONArray("seats");
        for (int i = 0; i < order.length(); i++) {
            boolean doubleDown = result.optBoolean("doubleDown") && i >= 2;
            String place = doubleDown ? "双下" : new String[] { "头游", "二游", "三游", "末游" }[i];
            TextView entry = text(place + "　" + seats.getJSONObject(order.getInt(i)).getString("name"), 18, TEXT); entry.setGravity(Gravity.CENTER); marginAdd(box, entry, 9);
        }
        Button next = button(match ? "再来一场" : "继续下一副", "next_game", true, () -> client.submit(match ? "restart" : "next", null));
        next.setEnabled(v.getInt("host") == v.getInt("self") && canSubmit());
        LinearLayout footer = row(); footer.setPadding(dp(16), dp(6), dp(16), dp(6)); footer.setBackgroundColor(DARK);
        footer.addView(next, new LinearLayout.LayoutParams(-1, dp(48))); shell.addView(footer, new LinearLayout.LayoutParams(-1, dp(60)));
        if (v.getInt("host") != v.getInt("self")) marginAdd(box, text("等房主继续，大家会一起进入下一副。", 15, MUTED), 12);
        marginAdd(box, button("看本副出牌记录", "history_open", false, this::history), 10);
        marginAdd(box, button("电脑难度：" + difficultyName(v), "difficulty_open", false, () -> difficultyDialog(false)), 10);
        marginAdd(box, button("离开牌桌", "leave_open", false, this::leave), 10);
    }
    private void leave() {
        if (client.pending()) {
            dialog("操作仍待确认").setMessage("请先点重试这次操作，确认牌桌状态后再离开。")
                .setPositiveButton("知道了", null).show(); return;
        }
        AlertDialog dialog = dialog("离开这张牌桌？").setMessage("离开会释放座位。只是歇一会儿，可以先请电脑代打。")
            .setNegativeButton("留下继续", null).setPositiveButton("确认离开", (d, which) -> client.submit("leave", null)).create();
        dialog.show(); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setId(R.id.leave_confirm);
    }
    private void menu() {
        JSONObject v = client.view();
        if (v == null) return;
        // Entries come and go, so each label carries its own action.
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add("玩法说明"); actions.add(this::rules);
        labels.add("本副出牌记录"); actions.add(this::history);
        labels.add("电脑难度：" + difficultyName(v)); actions.add(() -> difficultyDialog(false));
        if (client.practice()) {
            labels.add("电脑出牌速度：" + BOT_DELAY_NAMES[botDelayIndex()]); actions.add(this::speedDialog);
        }
        if (!arrangement(v).isEmpty()) {
            labels.add("恢复默认理牌"); actions.add(this::resetArrangement);
        }
        labels.add("导出牌局记录（" + client.savedRounds() + "副）"); actions.add(this::roundsDialog);
        labels.add("离开牌桌"); actions.add(this::leave);
        dialog("牌桌选项").setItems(labels.toArray(new String[0]), (d, which) -> actions.get(which).run())
            .setNegativeButton("返回", null).show();
    }
    private int botDelayIndex() {
        int saved = display.getInt("botDelayMs", BOT_DELAYS[1]);
        for (int i = 0; i < BOT_DELAYS.length; i++) {
            if (BOT_DELAYS[i] == saved) return i;
        }
        return 1;
    }
    private void speedDialog() {
        final int[] choice = { botDelayIndex() };
        dialog("电脑出牌速度").setSingleChoiceItems(new String[] {
            "快\n每手约0.75秒", "适中\n每手约1.5秒", "慢\n每手约2.5秒，看得最清楚"
        }, choice[0], (d, which) -> choice[0] = which).setNegativeButton("取消", null).setPositiveButton("确定", (d, which) -> {
            display.edit().putInt("botDelayMs", BOT_DELAYS[choice[0]]).apply();
            client.setBotDelay(BOT_DELAYS[choice[0]]);
        }).show();
    }
    private void roundsDialog() {
        int count = client.savedRounds();
        AlertDialog.Builder builder = dialog("牌局记录").setMessage("已保存 " + count + " 副。\n\n和电脑练习时，每副打完、或出过牌后中途离开，都会自动保存：发牌、进贡还牌、每一手出牌和结果。亲友联机的牌局不记录。\n\n记录只存在这台手机上，不会上传；最多保留最近 " + RoundLog.KEEP + " 副。\n\n位置：" + client.roundsPath())
            .setNegativeButton("返回", null);
        if (count > 0) builder.setPositiveButton("导出到文件", (d, which) -> exportRounds());
        AlertDialog shown = builder.create();
        shown.show();
        shown.getButton(AlertDialog.BUTTON_POSITIVE).setId(R.id.export_rounds);
    }
    private void exportRounds() {
        String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.ROOT).format(new java.util.Date());
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/octet-stream");
        intent.putExtra(Intent.EXTRA_TITLE, "guandan-rounds-" + stamp + ".jsonl");
        try {
            startActivityForResult(intent, EXPORT_ROUNDS);
        } catch (android.content.ActivityNotFoundException missing) {
            dialog("牌局记录").setMessage("这台设备没有可用的文件保存位置。记录仍在：" + client.roundsPath()).setPositiveButton("知道了", null).show();
        }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != EXPORT_ROUNDS || result != RESULT_OK || data == null || data.getData() == null) return;
        client.exportRounds(data.getData(), outcome -> {
            if (isFinishing() || isDestroyed()) return;
            dialog("牌局记录").setMessage(outcome).setPositiveButton("知道了", null).show();
        });
    }
    /** Every action of this round, newest trick first. In practice the computers wait while it is open. */
    private void history() {
        JSONObject v = client.view();
        if (v == null || historyDialog != null) return;
        LinearLayout box = column();
        box.setId(R.id.history_list);
        box.setPadding(dp(18), dp(6), dp(18), dp(10));
        fillHistory(box, v);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        AlertDialog.Builder builder = dialog("本副出牌记录").setView(scroll).setPositiveButton("返回牌桌", null);
        if (!client.practice()) builder.setNeutralButton("刷新", null);
        historyDialog = builder.create();
        historyDialog.setOnDismissListener(d -> {
            if (historyDialog == d) historyDialog = null;
            client.setPaused(historyDialog != null);
        });
        client.setPaused(true);
        historyDialog.show();
        historyDialog.getButton(AlertDialog.BUTTON_POSITIVE).setId(R.id.history_close);
        if (client.practice()) return;
        // An online table keeps moving; the list changes only when asked, so reading is not disturbed.
        historyDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(x -> {
            JSONObject now = client.view();
            if (now == null) return;
            box.removeAllViews();
            fillHistory(box, now);
            scroll.scrollTo(0, 0);
        });
    }
    private void closeHistory() {
        AlertDialog old = historyDialog;
        historyDialog = null;
        if (old != null) old.dismiss();
    }
    private TextView historyNote(String value) {
        TextView note = text(value, 14, MUTED);
        note.setMaxLines(3);
        note.setPadding(0, dp(6), 0, dp(4));
        return note;
    }
    private void fillHistory(LinearLayout box, JSONObject v) {
        JSONArray history = v.optJSONArray("history");
        boolean playing = "playing".equals(v.optString("stage"));
        if (client.practice() && playing) box.addView(historyNote("查看时电脑暂停出牌，返回后继续。"));
        if (history == null) {
            box.addView(historyNote("这张牌桌的服务版本较旧，没有出牌记录。"));
            return;
        }
        if (history.length() == 0) {
            // A round carried over from a version without the record has cards out but nothing written down yet.
            boolean underway = !v.isNull("last");
            JSONArray seats = v.optJSONArray("seats");
            for (int seat = 0; seats != null && seat < seats.length(); seat++) {
                if (playing && seats.optJSONObject(seat).optInt("count", 27) < 27) underway = true;
            }
            box.addView(historyNote(underway ? "这一副在更新前已经开始，之前的出牌没有记下；从现在起每一手都会记录。" : "这一副还没有人出牌。"));
            return;
        }
        int end = history.length();
        while (end > 0) {
            int trick = history.optJSONObject(end - 1).optInt("trick");
            int start = end;
            while (start > 0 && history.optJSONObject(start - 1).optInt("trick") == trick) start--;
            boolean open = end == history.length() && playing && !v.isNull("last");
            String title = trick == 0 ? "更新前已开始的一轮（记录不全）" : "第" + trick + "轮" + (open ? "（进行中）" : "");
            TextView heading = text(title, 16, GOLD);
            heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            heading.setPadding(0, dp(12), 0, dp(4));
            box.addView(heading);
            for (int i = start; i < end; i++) box.addView(historyLine(v, history.optJSONObject(i)));
            end = start;
        }
    }
    private View historyLine(JSONObject v, JSONObject turn) {
        int seat = turn.optInt("seat");
        JSONObject player = v.optJSONArray("seats").optJSONObject(seat);
        String who = seat == v.optInt("self") ? "你" : player.optString("name");
        if (turn.optBoolean("auto") && !"ai".equals(player.optString("kind"))) who += "（代打）";
        JSONObject pattern = turn.optJSONObject("pattern");
        JSONArray cards = turn.optJSONArray("cards");
        LinearLayout line = row();
        line.setGravity(Gravity.TOP);
        line.setPadding(0, dp(4), 0, dp(4));
        line.setFocusable(true);
        TextView name = text(who, 16, TEXT);
        name.setMaxLines(2);
        line.addView(name, new LinearLayout.LayoutParams(dp(Math.round(84 * Math.max(1f, fontScale()))), -2));
        SpannableStringBuilder shown = new SpannableStringBuilder();
        StringBuilder spoken = new StringBuilder(who);
        if (pattern == null || cards == null || cards.length() == 0) {
            shown.append("不要");
            shown.setSpan(new ForegroundColorSpan(MUTED), 0, shown.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            spoken.append("不要");
        } else {
            String kind = pattern.optString("name");
            JSONArray substitutions = pattern.optJSONArray("substitutions");
            if (substitutions != null && substitutions.length() > 0) {
                StringBuilder stands = new StringBuilder();
                for (int i = 0; i < substitutions.length(); i++) {
                    if (i > 0) stands.append("、");
                    stands.append(rank(substitutions.optJSONObject(i).optInt("rank")));
                }
                kind += "（配牌作" + stands + "）";
            }
            shown.append(kind).append("　");
            spoken.append("出").append(kind).append("，");
            for (int i = 0; i < cards.length(); i++) {
                JSONObject card = cards.optJSONObject(i);
                int from = shown.length();
                // U+FE0E keeps the suit a plain glyph, so it takes the card colour instead of an emoji's.
                String face = card.optInt("rank") >= 16 ? rank(card.optInt("rank")) : suit(card.optString("suit")) + "\uFE0E" + rank(card.optInt("rank"));
                shown.append(" ").append(face).append(" ");
                shown.setSpan(new BackgroundColorSpan(PAPER), from, shown.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                shown.setSpan(new ForegroundColorSpan(isRed(card) ? RED : INK), from, shown.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                shown.setSpan(new StyleSpan(Typeface.BOLD), from, shown.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                shown.append(i + 1 < cards.length() ? " " : "");
                spoken.append(i > 0 ? "、" : "").append(cardName(card));
            }
        }
        TextView detail = text("", 16, TEXT);
        detail.setText(shown);
        detail.setMaxLines(4);
        detail.setLineSpacing(dp(5), 1f);
        line.addView(detail, new LinearLayout.LayoutParams(0, -2, 1));
        line.setContentDescription(spoken);
        return line;
    }
    private void difficultyDialog(boolean home) {
        JSONObject view = client.view();
        if (!home && (view == null || !canSubmit())) return;
        if (!home && (view.optInt("host") != view.optInt("self") || !java.util.Arrays.asList("waiting", "roundOver", "matchOver").contains(view.optString("stage")))) {
            dialog("电脑难度：" + difficultyName(view)).setMessage(view.optInt("host") != view.optInt("self") ?
                "本桌电脑使用同一档难度，由房主在开局前或两副之间调整。" : "这一副保持当前难度，打完后可以调整。")
                .setPositiveButton("知道了", null).show(); return;
        }
        final int[] choice = { difficultyIndex(home ? practiceDifficulty() : view.optString("difficulty", "standard")) };
        final int version = view == null ? -1 : view.optInt("version");
        final String code = view == null ? "" : view.optString("code"), round = view == null ? "" : view.optString("roundId"), stage = view == null ? "" : view.optString("stage");
        final int self = view == null ? -1 : view.optInt("self");
        AlertDialog picker = dialog("电脑难度").setSingleChoiceItems(new String[] {
            "轻松\n优先简单出牌，适合熟悉操作", "标准\n出牌与配合比较均衡", "进阶\n更注意保留组合、拦截与收尾"
        }, choice[0], (d, which) -> choice[0] = which).setNegativeButton("取消", null).setPositiveButton("确定", null).create();
        picker.show(); picker.getButton(AlertDialog.BUTTON_POSITIVE).setId(R.id.difficulty_confirm);
        picker.getButton(AlertDialog.BUTTON_NEGATIVE).setId(R.id.difficulty_cancel);
        picker.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            if (home) {
                try { DurablePreferences.commit(display, display.edit().putString("difficulty", DIFFICULTIES[choice[0]])); }
                catch (java.io.IOException error) { activityMessage = "难度未能保存，请再试一次"; picker.dismiss(); render(); return; }
                picker.dismiss(); render();
            } else {
                JSONObject current = client.view();
                if (current == null || current.optInt("version") != version || !code.equals(current.optString("code")) ||
                    !round.equals(current.optString("roundId")) || !stage.equals(current.optString("stage")) ||
                    current.optInt("self") != self || current.optInt("host") != self || !canSubmit()) {
                    picker.dismiss(); activityMessage = "牌桌已更新，请重新选择难度"; render(); return;
                }
                picker.dismiss(); client.submit("difficulty", fields("difficulty", DIFFICULTIES[choice[0]]));
            }
        });
    }
    private void homeHelp() {
        dialog("帮助").setItems(new String[] { "玩法说明", "设置亲友联机服务", "导出牌局记录", "关于与开源许可" }, (d, which) -> {
            if (which == 0) rules(); else if (which == 1) serverDialog(); else if (which == 2) roundsDialog(); else dialog("亲友掼蛋 " + BuildConfig.VERSION_NAME)
                .setMessage("RulerCompass1729\n原生Android客户端。联机由服务端裁判，练习在本机运行同份规则。\n\nJava-WebSocket：MIT\nRhino：MPL 2.0\n扑克牌图案 SVG-cards：LGPL 2.1\n源码与许可：https://github.com/RulerCompass1729/guandan")
                .setNeutralButton("开源许可", (about, button) -> licenses())
                .setPositiveButton("知道了", null).show();
        }).setNegativeButton("返回", null).show();
    }
    private void licenses() {
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(getAssets().open("THIRD_PARTY_NOTICES.txt"), java.nio.charset.StandardCharsets.UTF_8))) {
            StringBuilder body = new StringBuilder(); String line;
            while ((line = reader.readLine()) != null) body.append(line).append('\n');
            TextView content = text(body.toString(), 14, TEXT); content.setMaxLines(Integer.MAX_VALUE); content.setPadding(dp(16), dp(12), dp(16), dp(12));
            ScrollView scroll = new ScrollView(this); scroll.addView(content); dialog("开源许可与源码").setView(scroll).setPositiveButton("知道了", null).show();
        } catch (java.io.IOException error) { dialog("开源许可").setMessage("请查看源码仓库内的THIRD_PARTY_NOTICES.txt").setPositiveButton("知道了", null).show(); }
    }
    private void serverDialog() {
        EditText address = edit("组织者提供的HTTPS地址", "server_address", false); address.setText(client.server()); address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        AlertDialog dialog = dialog("设置亲友联机服务").setMessage("联机需要大家连接同一服务，只设置一次。尚未开放公网服务时，可以先和电脑练习。")
            .setView(address).setNegativeButton("返回", null).setPositiveButton("保存", null).create();
        dialog.show(); Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE); save.setId(R.id.server_save);
        save.setOnClickListener(v -> client.saveServer(address.getText().toString(), error -> {
            if (error == null) { hideKeyboard(); dialog.dismiss(); activityMessage = "联机服务已保存"; render(); }
            else address.setError(error);
        }));
    }
    private void rules() {
        TextView content = text("两副牌，四人对家合作。每人27张，先从2打起。\n\n红桃级牌可以配牌，不能配大小王。同牌型比大小；炸弹、同花顺按本桌规则比较。\n\n先选牌，点错可取消；提示只选候选牌，仍需自己确认出牌。\n\n上一副的名次决定升级、进贡与还牌。还牌时请选择提示范围内的一张。\n\n需要歇一会儿可请电脑代打，回来点接回。断线后保留座位，重开应用回原桌。\n\n当前规则：gd-2022-home-v1。紧凑排列点牌组展开；大字排列直接逐张点选。\n\n牌桌上每家旁边是它这一轮出的牌或“不要”，一轮结束后留到下一手领出；点“出牌记录”看本副每一轮。和电脑练习时，可在右上角菜单调电脑出牌速度。\n\n大字排列下，长按一张牌可以拖到别处；先选中几张再拖，会一起挪。选中后点“理牌”，这几张移到最前。", 17, TEXT);
        content.setPadding(dp(20), dp(14), dp(20), dp(14)); content.setMaxLines(Integer.MAX_VALUE); ScrollView scroll = new ScrollView(this); scroll.addView(content);
        AlertDialog dialog = dialog("本桌玩法").setView(scroll).setPositiveButton("知道了", null).create(); dialog.show(); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setId(R.id.dialog_close);
    }
    private String rank(int value) { if (value >= 2 && value <= 10) return String.valueOf(value); switch (value) { case 11:return "J";case 12:return "Q";case 13:return "K";case 14:return "A";case 16:return "小王";case 17:return "大王";default:return "?"; } }
    private String suit(String value) { switch (value) { case "S":return "♠";case "H":return "♥";case "C":return "♣";case "D":return "♦";default:return "★"; } }
    private String suitName(String value) { switch (value) { case "S":return "黑桃";case "H":return "红桃";case "C":return "梅花";case "D":return "方块";default:return ""; } }
    private boolean isRed(JSONObject card) { return "H".equals(card.optString("suit")) || "D".equals(card.optString("suit")) || card.optInt("rank") == 17; }
}
