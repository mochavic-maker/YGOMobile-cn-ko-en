package cn.garymb.ygomobile.rpg.ui;

import android.app.DatePickerDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

import cn.garymb.ygomobile.rpg.R;
import cn.garymb.ygomobile.rpg.bridge.RpgDuelHostBridge;
import cn.garymb.ygomobile.rpg.bridge.RpgSessionManager;
import cn.garymb.ygomobile.rpg.ai.RpgAiAutoDuelModels;
import cn.garymb.ygomobile.rpg.ai.RpgAiStrategy;
import cn.garymb.ygomobile.rpg.data.RpgCatalogLoader;
import cn.garymb.ygomobile.rpg.data.RpgRepository;
import cn.garymb.ygomobile.rpg.engine.AiDeckGenerator;
import cn.garymb.ygomobile.rpg.engine.CanonDuelDeckBuilder;
import cn.garymb.ygomobile.rpg.engine.CardErrataEngine;
import cn.garymb.ygomobile.rpg.engine.CraftingEngine;
import cn.garymb.ygomobile.rpg.engine.DeckValidator;
import cn.garymb.ygomobile.rpg.engine.DuelRewardEngine;
import cn.garymb.ygomobile.rpg.engine.EventClaimEngine;
import cn.garymb.ygomobile.rpg.engine.PackOpeningEngine;
import cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine;
import cn.garymb.ygomobile.rpg.engine.TimelineEngine;
import cn.garymb.ygomobile.rpg.engine.TournamentEngine;
import cn.garymb.ygomobile.rpg.model.AiOpponent;
import cn.garymb.ygomobile.rpg.model.OcgBanlist;
import cn.garymb.ygomobile.rpg.model.OcgCanonDuel;
import cn.garymb.ygomobile.rpg.model.OcgCardErrata;
import cn.garymb.ygomobile.rpg.model.OcgEvent;
import cn.garymb.ygomobile.rpg.util.RpgDiagLog;
import cn.garymb.ygomobile.rpg.model.OcgPack;
import cn.garymb.ygomobile.rpg.model.OcgRuleSet;
import cn.garymb.ygomobile.rpg.model.Rarity;
import cn.garymb.ygomobile.rpg.model.RpgCard;
import cn.garymb.ygomobile.rpg.model.RpgCatalog;
import cn.garymb.ygomobile.rpg.model.RpgProfile;

/**
 * Self-contained Android UI for the 1999 OCG Timeline RPG Mode (1999-02-04 ~ 1999-12-31):
 * - Tab 0: Shop (Vol.1-6 / Booster 1-6 / STARTER BOX / EX / LE1 / PP1-2 at authentic JPY prices)
 * - Tab 1: 1999 Special Promo & Event Card Giveaways
 * - Tab 2: Card Collection & Dust Craft (auto-dismantle excess >3 copies)
 * - Tab 3: Ownership + Timeline + Banlist Restricted Deck Builder (with native DeckEditor reuse)
 * - Tab 4: Timeline-Compliant AI Duel Launcher (Manual & Real-ocgcore AI Auto-Duel) & Token Rewards
 * - Tab 5: OCG Timeline Tournament (4-player / 8-player randomized elimination bracket)
 * - Tab 6: OCG Official Card Errata History Archive (Series 1 ~ Series 13)
 * - Tab 7: Real ocgcore AI-vs-AI Showdown (Headless Batch Win-Rate + Live 3D Spectate)
 * - Tab 8: Canon Manga/Anime/Movie Duel Recreation
 */
public class RpgHomeActivity extends AppCompatActivity {

    public static final String EXTRA_INITIAL_TAB = "extra_initial_tab";
    public static final int TAB_SHOP = 0;
    public static final int TAB_EVENTS = 1;
    public static final int TAB_COLLECTION = 2;
    public static final int TAB_DECK = 3;
    public static final int TAB_AI_DUEL = 4;
    public static final int TAB_TOURNAMENT = 5;
    public static final int TAB_ERRATA = 6;
    public static final int TAB_AI_SHOWDOWN = 7;
    public static final int TAB_CANON_DUELS = 8;
    public static final int TAB_COUNT = 9;

    private static final String[] TAB_TITLES = {
            "卡包商店",
            "特典活动",
            "卡片合成",
            "RPG 组卡",
            "AI 对战",
            "🏆 锦标赛",
            "效果勘误",
            "⚔️ AI 对决",
            "🎬 对决还原"
    };

    private RpgCatalog catalog;
    private RpgRepository repository;
    private RpgProfile profile;
    private final PackOpeningEngine packEngine = new PackOpeningEngine();

    private ScrollView scrollRpgBody;
    private TextView tvTokens;
    private TextView tvDust;
    private TextView tvTimelineDate;
    private TextView tvTimelineDigestBanner;
    private Button btnTimelineDigest;
    private Button btnActiveBanlist;
    private TextView tvActiveBanlist;
    private TextView tvActiveRule;
    private Button btnPrevMilestone;
    private TextView tvCurrentMilestone;
    private Button btnNextMilestone;
    private List<String> timelineEventDates = new ArrayList<>();
    private LinearLayout layoutTabActions;
    private LinearLayout layoutContent;
    private RecyclerView rvNavTabs;
    private RpgNavTabAdapter navTabAdapter;
    private List<Integer> tabOrder = new ArrayList<>();

    private int activeTab = 0;
    private boolean collectionOnlyOwned = false;
    private String canonFilterMode = "ALL";
    private String showdownKeyA = "current";
    private String showdownKeyB = null;
    private RpgAiAutoDuelModels.BatchResult lastShowdownReport = null;
    private RoundRobinLeagueEngine.LeagueResult lastLeagueResult = null;
    private boolean ladderIncludeActiveDeck = true;
    private final java.util.Set<String> selectedLadderSavedDeckIds = new java.util.LinkedHashSet<>();
    private TimelineEngine.TimelineDigest currentTimelineDigest = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_rpg_home);

        repository = new RpgRepository(this);
        profile = repository.loadProfile();
        try {
            catalog = RpgCatalogLoader.loadFromAssets(this);
        } catch (IOException e) {
            Toast.makeText(this, "加载 OCG RPG 数据失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.configureEloAnchorDates(catalog);
        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.syncProfileSnapshots(profile);
        profile.currentTimelineDate = TimelineEngine.clampDate(catalog, profile.currentTimelineDate);
        CraftingEngine.CraftResult legacySurplus = CraftingEngine.dismantleAllSurplus(profile, catalog);
        if (legacySurplus.success) {
            saveProfileSafe();
            Toast.makeText(this, "旧存档多余卡(>3张)已自动分解：" + legacySurplus.message, Toast.LENGTH_LONG).show();
        }

        RpgDiagLog.init(this);
        RpgDiagLog.log("Home", "onCreate intentTab=" + (getIntent() != null ? getIntent().getIntExtra(EXTRA_INITIAL_TAB, -1) : -1));
        if (RpgSessionManager.hasActiveRpgDuel()) {
            boolean wasAbandonedRandom = RpgSessionManager.isActiveDuelRandomMatch();
            RpgSessionManager.cancelActiveRpgDuel();
            RpgDiagLog.log("RANDOM_DUEL", "abandoned active duel on Home onCreate wasRandom=" + wasAbandonedRandom);
            if (wasAbandonedRandom) {
                Toast.makeText(this, "上次随机决斗中途退出未完赛，已按战败计入 Elo 与战绩", Toast.LENGTH_LONG).show();
            }
        }

        scrollRpgBody = findViewById(R.id.scroll_rpg_body);
        tvTokens = findViewById(R.id.tv_rpg_tokens);
        tvDust = findViewById(R.id.tv_rpg_dust);
        tvTimelineDate = findViewById(R.id.tv_timeline_date);
        tvTimelineDigestBanner = findViewById(R.id.tv_timeline_digest_banner);
        btnTimelineDigest = findViewById(R.id.btn_timeline_digest);
        btnActiveBanlist = findViewById(R.id.btn_active_banlist);
        tvActiveBanlist = findViewById(R.id.tv_active_banlist);
        tvActiveRule = findViewById(R.id.tv_active_rule);
        btnPrevMilestone = findViewById(R.id.btn_prev_milestone);
        tvCurrentMilestone = findViewById(R.id.tv_current_milestone);
        btnNextMilestone = findViewById(R.id.btn_next_milestone);
        layoutTabActions = findViewById(R.id.layout_tab_actions);
        layoutContent = findViewById(R.id.layout_rpg_content);
        rvNavTabs = findViewById(R.id.rv_rpg_nav_tabs);

        timelineEventDates = TimelineEngine.getTimelineEventDates(catalog, AiDeckGenerator.getDemoOpponents());

        findViewById(R.id.btn_rpg_back).setOnClickListener(v -> {
            RpgDiagLog.log("Home", "btn_rpg_back -> finish()");
            finish();
        });
        View diagLogBtn = findViewById(R.id.btn_rpg_diag_log);
        if (diagLogBtn != null) {
            diagLogBtn.setOnClickListener(v -> openDiagLogDialog());
        }
        findViewById(R.id.btn_pick_date).setOnClickListener(v -> openDatePicker());
        tvCurrentMilestone.setOnClickListener(v -> openDatePicker());
        btnPrevMilestone.setOnClickListener(v -> {
            String prev = TimelineEngine.getPreviousEventDate(timelineEventDates, profile.currentTimelineDate);
            if (prev != null) selectTimelineDate(prev);
        });
        btnNextMilestone.setOnClickListener(v -> {
            String next = TimelineEngine.getNextEventDate(timelineEventDates, profile.currentTimelineDate);
            if (next != null) selectTimelineDate(next);
        });
        btnTimelineDigest.setOnClickListener(v -> openTimelineDigestDialog());
        tvTimelineDigestBanner.setOnClickListener(v -> openTimelineDigestDialog());
        btnActiveBanlist.setOnClickListener(v -> openActiveBanlistDialog());
        tvActiveBanlist.setOnClickListener(v -> openActiveBanlistDialog());

        tabOrder = profile.getNormalizedTabOrder(TAB_COUNT);
        activeTab = tabOrder.isEmpty() ? TAB_SHOP : tabOrder.get(0);
        setupDraggableNavTabs();

        RpgSessionManager.setCachedCatalog(catalog);
        currentTimelineDigest = TimelineEngine.buildDigestAtDate(
                catalog, AiDeckGenerator.getDemoOpponents(), profile.currentTimelineDate);
        applyInitialTabFromIntent(getIntent());
        refreshAll();
    }

    private void openDiagLogDialog() {
        RpgDiagLog.init(this);
        final String logText = RpgDiagLog.getRecentLogsText(400);
        final String filePath = RpgDiagLog.getLogFilePath();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(12);
        root.setPadding(pad, dp(8), pad, dp(4));

        TextView pathTv = new TextView(this);
        pathTv.setText("内置日志：" + filePath + "\n点击「导出到 Download」可保存为 Download/"
                + cn.garymb.ygomobile.rpg.util.RpgLogFileExporter.FIXED_DIAG_LOG_FILENAME + " 直接上传");
        pathTv.setTextColor(Color.parseColor("#38BDF8"));
        pathTv.setTextSize(11f);
        pathTv.setPadding(0, 0, 0, dp(8));
        root.addView(pathTv);

        ScrollView scroll = new ScrollView(this);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(340));
        scroll.setLayoutParams(slp);
        scroll.setBackgroundColor(Color.parseColor("#0B1120"));

        TextView logTv = new TextView(this);
        logTv.setText(logText);
        logTv.setTextColor(Color.parseColor("#E2E8F0"));
        logTv.setTextSize(10.5f);
        logTv.setTypeface(android.graphics.Typeface.MONOSPACE);
        logTv.setTextIsSelectable(true);
        logTv.setPadding(dp(8), dp(8), dp(8), dp(8));
        scroll.addView(logTv);
        root.addView(scroll);

        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));

        new AlertDialog.Builder(this)
                .setTitle("📋 RPG 诊断日志（最近 400 条）")
                .setView(root)
                .setPositiveButton("💾 导出到 Download", (d, w) -> {
                    String payload = "=== YGOMobile RPG Diagnostic Log ===\n"
                            + "Timeline: " + (profile != null ? profile.currentTimelineDate : "")
                            + " | ActiveDeckId: " + (profile != null ? profile.activeDeckId : "")
                            + "\nInternalLog: " + filePath + "\n\n" + logText;
                    cn.garymb.ygomobile.rpg.util.RpgLogFileExporter.ExportResult res =
                            cn.garymb.ygomobile.rpg.util.RpgLogFileExporter.saveDiagLogToDownloads(this, payload);
                    if (res.success) {
                        Toast.makeText(this, "已导出诊断日志至 " + res.displayPath, Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(this, "导出失败：" + res.errorMessage, Toast.LENGTH_LONG).show();
                    }
                })
                .setNeutralButton("清空日志", (d, w) -> {
                    RpgDiagLog.clear();
                    Toast.makeText(this, "已清空诊断日志", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private static String deckSummary(List<Integer> main, List<Integer> extra) {
        int m = main != null ? main.size() : 0;
        int e = extra != null ? extra.size() : 0;
        int h = (main != null ? main.hashCode() : 0) * 31 + (extra != null ? extra.hashCode() : 0);
        StringBuilder top = new StringBuilder();
        if (main != null) {
            int limit = Math.min(4, main.size());
            for (int i = 0; i < limit; i++) {
                if (i > 0) top.append(',');
                top.append(main.get(i));
            }
        }
        return "main=" + m + " extra=" + e + " hash=" + Integer.toHexString(h) + " head=[" + top + "]";
    }

    private void setupDraggableNavTabs() {
        rvNavTabs.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        navTabAdapter = new RpgNavTabAdapter();
        rvNavTabs.setAdapter(navTabAdapter);

        final boolean[] orderChanged = {false};
        ItemTouchHelper.SimpleCallback dragCallback = new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, 0) {
            @Override
            public boolean isLongPressDragEnabled() {
                return true;
            }

            @Override
            public boolean isItemViewSwipeEnabled() {
                return false;
            }

            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView,
                                  @NonNull RecyclerView.ViewHolder viewHolder,
                                  @NonNull RecyclerView.ViewHolder target) {
                int fromPos = viewHolder.getBindingAdapterPosition();
                int toPos = target.getBindingAdapterPosition();
                if (fromPos == RecyclerView.NO_POSITION || toPos == RecyclerView.NO_POSITION
                        || fromPos == toPos) {
                    return false;
                }
                if (fromPos < toPos) {
                    for (int i = fromPos; i < toPos; i++) {
                        Collections.swap(tabOrder, i, i + 1);
                    }
                } else {
                    for (int i = fromPos; i > toPos; i--) {
                        Collections.swap(tabOrder, i, i - 1);
                    }
                }
                navTabAdapter.notifyItemMoved(fromPos, toPos);
                orderChanged[0] = true;
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                // Swipe disabled
            }

            @Override
            public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
                super.onSelectedChanged(viewHolder, actionState);
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder instanceof RpgNavTabAdapter.TabVH) {
                    orderChanged[0] = false;
                    if (scrollRpgBody != null) {
                        scrollRpgBody.requestDisallowInterceptTouchEvent(true);
                    }
                    viewHolder.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    ((RpgNavTabAdapter.TabVH) viewHolder).setDragging(true);
                }
            }

            @Override
            public void clearView(@NonNull RecyclerView recyclerView,
                                  @NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(recyclerView, viewHolder);
                if (scrollRpgBody != null) {
                    scrollRpgBody.requestDisallowInterceptTouchEvent(false);
                }
                if (viewHolder instanceof RpgNavTabAdapter.TabVH) {
                    ((RpgNavTabAdapter.TabVH) viewHolder).setDragging(false);
                }
                if (orderChanged[0]) {
                    orderChanged[0] = false;
                    profile.setTabOrder(tabOrder, TAB_COUNT);
                    saveProfileSafe();
                    Toast.makeText(RpgHomeActivity.this,
                            "✔ 已保存标签页顺序（长按标签可随时拖动调整）", Toast.LENGTH_SHORT).show();
                }
            }
        };
        new ItemTouchHelper(dragCallback).attachToRecyclerView(rvNavTabs);
    }

    private void selectTabById(int tabId) {
        if (tabId < 0 || tabId >= TAB_COUNT) return;
        activeTab = tabId;
        if (navTabAdapter != null) {
            navTabAdapter.notifyDataSetChanged();
        }
        int visualPos = tabOrder.indexOf(tabId);
        if (rvNavTabs != null && visualPos >= 0) {
            final int targetPos = visualPos;
            rvNavTabs.post(() -> rvNavTabs.smoothScrollToPosition(targetPos));
        }
        if (layoutTabActions != null && layoutContent != null) {
            renderCurrentTab();
        }
    }

    private class RpgNavTabAdapter extends RecyclerView.Adapter<RpgNavTabAdapter.TabVH> {
        @NonNull
        @Override
        public TabVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout root = new LinearLayout(parent.getContext());
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER_HORIZONTAL);
            root.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
            root.setMinimumWidth(dp(72));

            TextView tvLabel = new TextView(parent.getContext());
            LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 1f);
            tvLabel.setLayoutParams(textLp);
            tvLabel.setGravity(Gravity.CENTER);
            tvLabel.setPadding(dp(12), 0, dp(12), 0);
            tvLabel.setSingleLine(true);
            tvLabel.setTextSize(13f);
            root.addView(tvLabel);

            View indicator = new View(parent.getContext());
            LinearLayout.LayoutParams indLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(3));
            indicator.setLayoutParams(indLp);
            root.addView(indicator);

            return new TabVH(root, tvLabel, indicator);
        }

        @Override
        public void onBindViewHolder(@NonNull TabVH holder, int position) {
            final int tabId = tabOrder.get(position);
            boolean selected = (tabId == activeTab);
            holder.tvLabel.setText(tabId >= 0 && tabId < TAB_TITLES.length ? TAB_TITLES[tabId] : "");
            holder.tvLabel.setTextColor(Color.parseColor(selected ? "#F8FAFC" : "#94A3B8"));
            holder.tvLabel.setTypeface(null, selected
                    ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            holder.indicator.setBackgroundColor(selected
                    ? Color.parseColor("#F59E0B") : Color.TRANSPARENT);
            holder.setDragging(false);
            holder.itemView.setOnClickListener(v -> selectTabById(tabId));
        }

        @Override
        public int getItemCount() {
            return tabOrder.size();
        }

        class TabVH extends RecyclerView.ViewHolder {
            final TextView tvLabel;
            final View indicator;

            TabVH(@NonNull View itemView, TextView tvLabel, View indicator) {
                super(itemView);
                this.tvLabel = tvLabel;
                this.indicator = indicator;
            }

            void setDragging(boolean dragging) {
                if (dragging) {
                    GradientDrawable dragBg = new GradientDrawable();
                    dragBg.setColor(Color.parseColor("#334155"));
                    dragBg.setCornerRadius(dp(6));
                    dragBg.setStroke(dp(1), Color.parseColor("#F59E0B"));
                    itemView.setBackground(dragBg);
                    itemView.setAlpha(0.95f);
                    itemView.setScaleX(1.06f);
                    itemView.setScaleY(1.06f);
                    itemView.setElevation(dp(6));
                } else {
                    itemView.setBackgroundColor(Color.TRANSPARENT);
                    itemView.setAlpha(1.0f);
                    itemView.setScaleX(1.0f);
                    itemView.setScaleY(1.0f);
                    itemView.setElevation(0f);
                }
            }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        applyInitialTabFromIntent(intent);
    }

    private void applyInitialTabFromIntent(Intent intent) {
        if (intent == null) return;
        int requested = intent.getIntExtra(EXTRA_INITIAL_TAB, -1);
        if (requested >= 0 && requested < TAB_COUNT) {
            selectTabById(requested);
            intent.removeExtra(EXTRA_INITIAL_TAB);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (repository != null) {
            profile = repository.loadProfile();
            if (catalog != null) {
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.configureEloAnchorDates(catalog);
            }
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.syncProfileSnapshots(profile);
            tabOrder = profile.getNormalizedTabOrder(TAB_COUNT);
            if (navTabAdapter != null) {
                navTabAdapter.notifyDataSetChanged();
            }
        }

        // Sync back deck edits made in YGOMobile's native DeckEditor
        RpgSessionManager.EditedDeckResult editedDeck = RpgSessionManager.consumePendingEditedDeck();
        if (editedDeck != null && catalog != null) {
            profile.activeDeckMain = new ArrayList<>(editedDeck.main);
            profile.activeDeckExtra = new ArrayList<>(editedDeck.extra);
            saveProfileSafe();
            selectTabById(TAB_DECK);

            DeckValidator.ValidationResult val = DeckValidator.validatePlayerDeck(profile, catalog);
            RpgDiagLog.log("DeckSync", "consumePendingEditedDeck activeDeckId=" + profile.activeDeckId
                    + " " + deckSummary(profile.activeDeckMain, profile.activeDeckExtra)
                    + " valid=" + val.valid);
            if (val.valid) {
                Toast.makeText(this,
                        "✔ 已同步原版卡组编辑器修改（主 " + profile.activeDeckMain.size()
                                + " / 额外 " + profile.activeDeckExtra.size() + "，合规可出战）",
                        Toast.LENGTH_LONG).show();
            } else {
                StringBuilder errs = new StringBuilder();
                int shown = 0;
                for (String e : val.errors) {
                    if (shown++ < 8) errs.append("• ").append(e).append("\n");
                }
                if (val.errors.size() > 8) {
                    errs.append("… 其余 ").append(val.errors.size() - 8).append(" 项问题");
                }
                new AlertDialog.Builder(this)
                        .setTitle("已导入编辑器卡组 · 存在 RPG 规则冲突")
                        .setMessage("当前卡组已同步，但存在未拥有/未发售/超限卡片：\n\n" + errs.toString().trim())
                        .setPositiveButton("一键剔除不合规卡", (d, w) -> {
                            int removed = stripIllegalCardsFromActiveDeck();
                            saveProfileSafe();
                            Toast.makeText(this, "已自动剔除 " + removed + " 张不合规卡片", Toast.LENGTH_SHORT).show();
                            refreshAll();
                        })
                        .setNegativeButton("保留并手动调整", null)
                        .show();
            }
        }

        DuelRewardEngine.RewardSettlement settlement = RpgSessionManager.consumeLastSettlement();
        Boolean tournamentOutcome = RpgSessionManager.consumeTournamentDuelOutcome();
        TournamentEngine.TournamentBracket activeBracket = RpgSessionManager.getActiveTournament();
        if (tournamentOutcome != null && activeBracket != null && catalog != null) {
            TournamentEngine.recordPlayerMatchResult(
                    catalog,
                    activeBracket,
                    tournamentOutcome,
                    tournamentOutcome ? "你通过手打晋级！" : "手打落败止步本轮",
                    null,
                    new Random()
            );
            int prize = TournamentEngine.claimRewardIfFinished(profile, activeBracket);
            if (prize > 0) {
                saveProfileSafe();
            }
            selectTabById(TAB_TOURNAMENT);
        }
        final RpgSessionManager.SavedLiveReplay liveReplay = RpgSessionManager.consumeLastLiveReplay();
        final RpgSessionManager.CanonDuelOutcome canonOutcome = RpgSessionManager.consumeLastCanonDuelOutcome();
        final String playerEloSummary = RpgSessionManager.consumeLastPlayerEloUpdateSummary();
        final RpgSessionManager.RandomDuelReveal randomReveal = RpgSessionManager.consumeLastRandomDuelReveal();
        Runnable showSettlementPopup = null;
        if (settlement != null && randomReveal != null) {
            Runnable onReplay = liveReplay != null ? () -> launchLiveReplay(liveReplay) : null;
            Runnable onCopyLog = liveReplay != null ? () -> copyReplayFileLog(liveReplay.replayFilePath) : null;
            showSettlementPopup = () -> runRandomDuelConcurrentAiRound(randomReveal, settlement, onReplay, onCopyLog);
        } else if (settlement != null) {
            String extraMsg = (tournamentOutcome != null && activeBracket != null && activeBracket.finished)
                    ? ("\n\n🏆 锦标赛完赛：" + activeBracket.playerPlacementLabel
                    + "（额外奖金 +" + activeBracket.rewardTokens + " 代币）")
                    : "";
            String eloLine = (playerEloSummary != null && !playerEloSummary.isEmpty())
                    ? ("\n\n🏅 " + playerEloSummary + "\n（已同步重算当日全员 Elo、段位、奖金与对手排序）")
                    : "";
            String bodyMsg = "获得代币：+" + settlement.tokensEarned
                    + "\n当前代币余额：" + profile.tokens + eloLine + extraMsg
                    + (liveReplay != null ? "\n\n（可直接点下方「回放」重温本局，或点「日志」将策略与操作日志保存到 Download 目录）" : "");
            Runnable onReplay = liveReplay != null ? () -> launchLiveReplay(liveReplay) : null;
            Runnable onCopyLog = liveReplay != null ? () -> copyReplayFileLog(liveReplay.replayFilePath) : null;
            String titleStr = "RPG 决斗结算 · " + settlement.outcomeLabel;
            showSettlementPopup = () -> showDuelSettlementDialog(titleStr, bodyMsg, onReplay, onCopyLog);
        } else if (liveReplay != null) {
            String pInfo = (liveReplay.player0Name != null && liveReplay.player1Name != null)
                    ? (liveReplay.player0Name + " vs " + liveReplay.player1Name + "\n")
                    : "";
            showSettlementPopup = () -> showDuelSettlementDialog(
                    "🎬 本局结算",
                    pInfo + "可直接点下方「回放」重温本局，或点「日志」将双方策略、卡组与完整操作日志保存到 Download 目录。",
                    () -> launchLiveReplay(liveReplay),
                    () -> copyReplayFileLog(liveReplay.replayFilePath));
        }

        OcgCanonDuel finishedCanonDuel = null;
        boolean isCanonRolePlay = canonOutcome != null
                && (RpgProfile.CANON_MODE_ROLE_A.equals(canonOutcome.canonMode)
                || RpgProfile.CANON_MODE_ROLE_B.equals(canonOutcome.canonMode));
        if (isCanonRolePlay && catalog != null) {
            for (OcgCanonDuel cd : catalog.getCanonDuels()) {
                if (cd != null && canonOutcome.duelId != null && canonOutcome.duelId.equals(cd.id)) {
                    boolean hasOutro = (cd.outroSideAWin != null && !cd.outroSideAWin.isEmpty())
                            || (cd.outroSideBWin != null && !cd.outroSideBWin.isEmpty())
                            || (cd.outroDialogue != null && !cd.outroDialogue.isEmpty());
                    if (hasOutro || canonOutcome.isDraw) {
                        finishedCanonDuel = cd;
                    }
                    break;
                }
            }
        }
        if (finishedCanonDuel != null) {
            CanonStoryDialog.showOutcomeOutro(
                    this,
                    finishedCanonDuel,
                    canonOutcome.canonMode,
                    canonOutcome.playerWon,
                    canonOutcome.isDraw,
                    showSettlementPopup);
        } else if (showSettlementPopup != null) {
            showSettlementPopup.run();
        }
        if (catalog != null) {
            refreshAll();
        }
    }

    private int stripIllegalCardsFromActiveDeck() {
        OcgBanlist banlist = TimelineEngine.getActiveBanlist(catalog, profile.currentTimelineDate);
        java.util.Set<Integer> releasedIds = new java.util.HashSet<>();
        for (RpgCard rc : TimelineEngine.getReleasedCards(catalog, profile.currentTimelineDate)) {
            releasedIds.add(rc.id);
        }
        Map<Integer, Integer> used = new HashMap<>();
        int removed = 0;

        List<Integer> cleanMain = new ArrayList<>();
        for (Integer id : profile.activeDeckMain) {
            if (id == null) continue;
            RpgCard c = catalog.findCard(id);
            if (c == null || !releasedIds.contains(id) || c.isExtraDeckCard()) {
                removed++;
                continue;
            }
            int cap = Math.min(profile.getOwnedCount(id), banlist.getMaxCopies(id));
            int cur = used.getOrDefault(id, 0);
            if (cur < cap && cleanMain.size() < DeckValidator.MAX_MAIN_DECK) {
                cleanMain.add(id);
                used.put(id, cur + 1);
            } else {
                removed++;
            }
        }

        List<Integer> cleanExtra = new ArrayList<>();
        for (Integer id : profile.activeDeckExtra) {
            if (id == null) continue;
            RpgCard c = catalog.findCard(id);
            if (c == null || !releasedIds.contains(id) || !c.isExtraDeckCard()) {
                removed++;
                continue;
            }
            int cap = Math.min(profile.getOwnedCount(id), banlist.getMaxCopies(id));
            int cur = used.getOrDefault(id, 0);
            if (cur < cap && cleanExtra.size() < DeckValidator.MAX_EXTRA_DECK) {
                cleanExtra.add(id);
                used.put(id, cur + 1);
            } else {
                removed++;
            }
        }

        profile.activeDeckMain = cleanMain;
        profile.activeDeckExtra = cleanExtra;
        return removed;
    }

    private void saveProfileSafe() {
        try {
            repository.saveProfile(profile);
        } catch (IOException e) {
            Toast.makeText(this, "保存存档失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshAll() {
        profile.currentTimelineDate = TimelineEngine.clampDate(catalog, profile.currentTimelineDate);
        tvTokens.setText("代币: " + profile.tokens);
        tvDust.setText("尘埃: " + profile.dust);
        List<OcgPack> availPacks = TimelineEngine.getAvailablePacks(catalog, profile.currentTimelineDate);
        List<RpgCard> relCards = TimelineEngine.getReleasedCards(catalog, profile.currentTimelineDate);
        int ownedRelCards = 0;
        for (RpgCard c : relCards) {
            if (profile.getOwnedCount(c.id) > 0) ownedRelCards++;
        }
        int openedAvailPacks = 0;
        for (OcgPack p : availPacks) {
            if (profile.packsOpened.getOrDefault(p.id, 0) > 0) openedAvailPacks++;
        }
        int preErrataCnt = CardErrataEngine.getRequiredPreErrataScriptIds(catalog, profile.currentTimelineDate).size();
        tvTimelineDate.setText("当前时间轴: " + profile.currentTimelineDate
                + "\n已收集卡片: " + ownedRelCards + " / " + relCards.size() + " 种"
                + "\n已购商品: " + openedAvailPacks + " / " + availPacks.size() + " 款"
                + " · 旧版勘误卡: " + preErrataCnt + " 张");

        OcgBanlist banlist = TimelineEngine.getActiveBanlist(catalog, profile.currentTimelineDate);
        int banCount = (banlist.forbidden != null ? banlist.forbidden.size() : 0)
                + (banlist.limited != null ? banlist.limited.size() : 0)
                + (banlist.semiLimited != null ? banlist.semiLimited.size() : 0);
        tvActiveBanlist.setText("当前禁限表: " + banlist.name + " — " + banlist.description);
        if (btnActiveBanlist != null) {
            btnActiveBanlist.setText(banCount > 0 ? ("🚫 当期禁限表(" + banCount + ")") : "🚫 当期禁限表(无)");
            btnActiveBanlist.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    Color.parseColor(banCount > 0 ? "#B91C1C" : "#334155")));
        }
        OcgRuleSet ruleSet = TimelineEngine.getActiveRuleSet(catalog, profile.currentTimelineDate);
        tvActiveRule.setText("当前规则（随时间轴自动锁定）: " + ruleSet.name + " — " + ruleSet.description);
        updateTimelineDigestBanner();
        updateMilestoneStepper();
        renderCurrentTab();
    }

    private void openActiveBanlistDialog() {
        if (catalog == null) return;
        OcgBanlist banlist = TimelineEngine.getActiveBanlist(catalog, profile.currentTimelineDate);
        RpgPackVisualDialogs.showBanlistVisualDialog(this, catalog, profile, banlist);
    }

    private void updateTimelineDigestBanner() {
        if (currentTimelineDigest == null
                || !profile.currentTimelineDate.equals(currentTimelineDigest.toDate)) {
            currentTimelineDigest = TimelineEngine.buildDigestAtDate(
                    catalog, AiDeckGenerator.getDemoOpponents(), profile.currentTimelineDate);
        }
        int total = currentTimelineDigest.getTotalChangeCount();
        if (tvTimelineDigestBanner != null) {
            tvTimelineDigestBanner.setText(currentTimelineDigest.buildShortSummary()
                    + (total > 0 ? "  ▸ 点击看详情" : ""));
            tvTimelineDigestBanner.setTextColor(Color.parseColor(total > 0 ? "#FDE68A" : "#94A3B8"));
        }
        if (btnTimelineDigest != null) {
            btnTimelineDigest.setText(total > 0 ? ("📰 当期动态(" + total + ")") : "📰 当期动态");
            btnTimelineDigest.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    Color.parseColor(total > 0 ? "#D97706" : "#334155")));
        }
    }

    private void openTimelineDigestDialog() {
        if (catalog == null) return;
        if (currentTimelineDigest == null
                || !profile.currentTimelineDate.equals(currentTimelineDigest.toDate)) {
            currentTimelineDigest = TimelineEngine.buildDigestAtDate(
                    catalog, AiDeckGenerator.getDemoOpponents(), profile.currentTimelineDate);
        }
        RpgTimelineDigestDialog.show(this, catalog, profile, currentTimelineDigest);
    }

    private void selectTimelineDate(String targetDate) {
        String prevDate = profile.currentTimelineDate;
        String clamped = TimelineEngine.clampDate(catalog, targetDate);
        RpgDiagLog.log("Timeline", "selectDate " + prevDate + " -> " + clamped);
        profile.currentTimelineDate = clamped;
        currentTimelineDigest = TimelineEngine.buildDigestForTransition(
                catalog, AiDeckGenerator.getDemoOpponents(), prevDate, clamped);
        saveProfileSafe();
        refreshAll();
    }

    private void updateMilestoneStepper() {
        if (tvCurrentMilestone == null || btnPrevMilestone == null || btnNextMilestone == null) return;
        String cur = profile.currentTimelineDate;
        int total = timelineEventDates.size();
        int idx = timelineEventDates.indexOf(cur);
        String label = idx >= 0
                ? ("📅 " + cur + " (" + (idx + 1) + "/" + total + ")")
                : ("📅 " + cur);
        tvCurrentMilestone.setText(label);

        GradientDrawable labelBg = new GradientDrawable();
        labelBg.setColor(Color.parseColor("#0F172A"));
        labelBg.setCornerRadius(dp(6));
        labelBg.setStroke(dp(1), Color.parseColor("#D97706"));
        tvCurrentMilestone.setBackground(labelBg);

        boolean hasPrev = TimelineEngine.getPreviousEventDate(timelineEventDates, cur) != null;
        boolean hasNext = TimelineEngine.getNextEventDate(timelineEventDates, cur) != null;
        btnPrevMilestone.setEnabled(hasPrev);
        btnPrevMilestone.setAlpha(hasPrev ? 1.0f : 0.4f);
        btnNextMilestone.setEnabled(hasNext);
        btnNextMilestone.setAlpha(hasNext ? 1.0f : 0.4f);
    }

    /**
     * Opens a custom calendar dialog with `<` [Month ▼] [Year ▼] `>` dropdown controls,
     * a Monday-first 7-column calendar grid, light-green circular badges for dates with OCG events,
     * special rose-pink `🎬` badges for dates with Canon Duels,
     * and strict click enforcement so ONLY event dates can be selected.
     */
    private void openDatePicker() {
        final List<AiOpponent> allOpponents = AiDeckGenerator.getDemoOpponents();
        if (timelineEventDates == null || timelineEventDates.isEmpty()) {
            timelineEventDates = TimelineEngine.getTimelineEventDates(catalog, allOpponents);
        }
        final java.util.Set<String> eventDateSet = new java.util.HashSet<>(timelineEventDates);
        final java.util.Set<String> canonDateSet = TimelineEngine.getCanonDuelDates(catalog);

        int minYear = 1999;
        int maxYear = 1999;
        try {
            if (catalog.minTimelineDate != null && catalog.minTimelineDate.length() >= 4) {
                minYear = Integer.parseInt(catalog.minTimelineDate.substring(0, 4));
            }
            if (catalog.maxTimelineDate != null && catalog.maxTimelineDate.length() >= 4) {
                maxYear = Integer.parseInt(catalog.maxTimelineDate.substring(0, 4));
            }
        } catch (Exception ignored) {}
        if (maxYear < minYear) maxYear = minYear;
        final int finalMinYear = minYear;
        final int finalMaxYear = maxYear;

        int initYear = finalMinYear;
        int initMonth = 2; // 1..12
        try {
            String[] parts = profile.currentTimelineDate.split("-");
            initYear = Integer.parseInt(parts[0]);
            initMonth = Integer.parseInt(parts[1]);
        } catch (Exception ignored) {}
        if (initYear < finalMinYear) initYear = finalMinYear;
        if (initYear > finalMaxYear) initYear = finalMaxYear;
        if (initMonth < 1 || initMonth > 12) initMonth = 1;

        final int[] curYearRef = new int[]{initYear};
        final int[] curMonthRef = new int[]{initMonth}; // 1..12
        final boolean[] updatingSpinners = new boolean[]{false};

        android.widget.ScrollView outerScroll = new android.widget.ScrollView(this);
        outerScroll.setBackgroundColor(Color.parseColor("#0F172A"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(12), dp(10));
        outerScroll.addView(root);

        // ==================== TOP BAR: <  [Month ▼]  [Year ▼]  > ====================
        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER_VERTICAL);
        navRow.setPadding(0, 0, 0, dp(10));

        final Button btnPrevMonth = new Button(this);
        btnPrevMonth.setText("‹");
        btnPrevMonth.setTextSize(18f);
        btnPrevMonth.setTextColor(Color.parseColor("#F8FAFC"));
        btnPrevMonth.setMinWidth(0);
        btnPrevMonth.setMinHeight(0);
        btnPrevMonth.setPadding(0, 0, 0, 0);
        GradientDrawable navBtnBg = new GradientDrawable();
        navBtnBg.setColor(Color.parseColor("#1E293B"));
        navBtnBg.setCornerRadius(dp(6));
        navBtnBg.setStroke(dp(1), Color.parseColor("#475569"));
        btnPrevMonth.setBackground(navBtnBg);
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(dp(34), dp(36));
        prevLp.setMarginEnd(dp(6));
        btnPrevMonth.setLayoutParams(prevLp);
        navRow.addView(btnPrevMonth);

        final android.widget.Spinner spMonth = new android.widget.Spinner(this);
        LinearLayout.LayoutParams spMonthLp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        spMonthLp.setMarginEnd(dp(6));
        spMonth.setLayoutParams(spMonthLp);
        GradientDrawable spBg1 = new GradientDrawable();
        spBg1.setColor(Color.parseColor("#1E293B"));
        spBg1.setCornerRadius(dp(8));
        spBg1.setStroke(dp(1), Color.parseColor("#475569"));
        spMonth.setBackground(spBg1);
        navRow.addView(spMonth);

        final android.widget.Spinner spYear = new android.widget.Spinner(this);
        LinearLayout.LayoutParams spYearLp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        spYearLp.setMarginEnd(dp(6));
        spYear.setLayoutParams(spYearLp);
        GradientDrawable spBg2 = new GradientDrawable();
        spBg2.setColor(Color.parseColor("#1E293B"));
        spBg2.setCornerRadius(dp(8));
        spBg2.setStroke(dp(1), Color.parseColor("#475569"));
        spYear.setBackground(spBg2);
        navRow.addView(spYear);

        final Button btnNextMonth = new Button(this);
        btnNextMonth.setText("›");
        btnNextMonth.setTextSize(18f);
        btnNextMonth.setTextColor(Color.parseColor("#F8FAFC"));
        btnNextMonth.setMinWidth(0);
        btnNextMonth.setMinHeight(0);
        btnNextMonth.setPadding(0, 0, 0, 0);
        GradientDrawable navBtnBg2 = new GradientDrawable();
        navBtnBg2.setColor(Color.parseColor("#1E293B"));
        navBtnBg2.setCornerRadius(dp(6));
        navBtnBg2.setStroke(dp(1), Color.parseColor("#475569"));
        btnNextMonth.setBackground(navBtnBg2);
        btnNextMonth.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(36)));
        navRow.addView(btnNextMonth);

        root.addView(navRow);

        // Populate Year dropdown (minYear .. maxYear)
        final List<Integer> yearValues = new ArrayList<>();
        final List<String> yearLabels = new ArrayList<>();
        for (int y = finalMinYear; y <= finalMaxYear; y++) {
            yearValues.add(y);
            yearLabels.add(y + "年▾");
        }
        android.widget.ArrayAdapter<String> yearAdapter = new android.widget.ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_item, yearLabels) {
            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(Color.parseColor("#F8FAFC"));
                tv.setTextSize(12.5f);
                tv.setSingleLine(true);
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(dp(2), dp(4), dp(2), dp(4));
                return tv;
            }

            @Override
            public View getDropDownView(int position, View convertView, android.view.ViewGroup parent) {
                TextView tv = (TextView) super.getDropDownView(position, convertView, parent);
                int y = yearValues.get(position);
                boolean isSel = (y == curYearRef[0]);
                tv.setBackgroundColor(Color.parseColor(isSel ? "#1E3A5F" : "#1E293B"));
                tv.setTextColor(Color.parseColor(isSel ? "#86EFAC" : "#F8FAFC"));
                tv.setText(y + "年" + (isSel ? "  ✓" : ""));
                tv.setTextSize(13.5f);
                tv.setPadding(dp(14), dp(10), dp(14), dp(10));
                return tv;
            }
        };
        spYear.setAdapter(yearAdapter);

        // Month dropdown labels dynamically mark months that contain OCG events & 🎬 Canon Duels
        final List<String> monthLabels = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            monthLabels.add(m + "月▾");
        }
        final android.widget.ArrayAdapter<String> monthAdapter = new android.widget.ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_item, monthLabels) {
            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(Color.parseColor("#F8FAFC"));
                tv.setTextSize(12.5f);
                tv.setSingleLine(true);
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(dp(2), dp(4), dp(2), dp(4));
                return tv;
            }

            @Override
            public View getDropDownView(int position, View convertView, android.view.ViewGroup parent) {
                TextView tv = (TextView) super.getDropDownView(position, convertView, parent);
                int m = position + 1;
                String ymPrefix = String.format(Locale.US, "%04d-%02d-", curYearRef[0], m);
                int evCount = 0;
                int canonCount = 0;
                for (String d : timelineEventDates) {
                    if (d.startsWith(ymPrefix)) {
                        evCount++;
                        if (canonDateSet.contains(d)) canonCount++;
                    }
                }
                boolean isSel = (m == curMonthRef[0]);
                tv.setBackgroundColor(Color.parseColor(isSel ? "#1E3A5F" : "#1E293B"));
                tv.setTextColor(Color.parseColor(canonCount > 0 ? "#FBCFE8" : (evCount > 0 ? "#86EFAC" : "#94A3B8")));
                String canonSuffix = canonCount > 0 ? " 🎬" : "";
                tv.setText(m + "月" + (evCount > 0 ? ("  ●(" + evCount + ")" + canonSuffix) : "  (无事件)") + (isSel ? "  ✓" : ""));
                tv.setTextSize(13f);
                tv.setPadding(dp(14), dp(10), dp(14), dp(10));
                return tv;
            }
        };
        spMonth.setAdapter(monthAdapter);

        // ==================== WEEKDAY HEADER: 一 二 三 四 五 六 日 ====================
        String[] weekHeaders = {"一", "二", "三", "四", "五", "六", "日"};
        LinearLayout weekRow = new LinearLayout(this);
        weekRow.setOrientation(LinearLayout.HORIZONTAL);
        weekRow.setPadding(0, dp(2), 0, dp(6));
        for (String wh : weekHeaders) {
            TextView tv = new TextView(this);
            tv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            tv.setGravity(Gravity.CENTER);
            tv.setText(wh);
            tv.setTextColor(Color.parseColor("#94A3B8"));
            tv.setTextSize(12f);
            weekRow.addView(tv);
        }
        root.addView(weekRow);

        // ==================== CALENDAR MONTH GRID ====================
        final LinearLayout gridContainer = new LinearLayout(this);
        gridContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(gridContainer);

        // ==================== LEGEND & MONTH EVENTS PREVIEW ====================
        TextView tvLegend = makeSubtleText("🎬 粉框图标：含对决还原   🟢 浅绿圆：其他 OCG 事件   🟠 金框：当前日   ⚪ 灰字：无事件");
        tvLegend.setPadding(dp(2), dp(8), dp(2), dp(4));
        tvLegend.setTextSize(11f);
        tvLegend.setTextColor(Color.parseColor("#94A3B8"));
        root.addView(tvLegend);

        final TextView tvMonthSummary = makeSubtleText("");
        tvMonthSummary.setPadding(dp(8), dp(6), dp(8), dp(6));
        tvMonthSummary.setTextSize(11.5f);
        GradientDrawable sumBg = new GradientDrawable();
        sumBg.setColor(Color.parseColor("#1E293B"));
        sumBg.setCornerRadius(dp(6));
        tvMonthSummary.setBackground(sumBg);
        root.addView(tvMonthSummary);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("📅 移动 OCG 时间点")
                .setView(outerScroll)
                .setNegativeButton("关闭", null)
                .create();

        final Runnable[] renderCalendarRef = new Runnable[1];
        renderCalendarRef[0] = () -> {
            int year = curYearRef[0];
            int month = curMonthRef[0]; // 1..12

            updatingSpinners[0] = true;
            int yPos = yearValues.indexOf(year);
            if (yPos >= 0 && spYear.getSelectedItemPosition() != yPos) {
                spYear.setSelection(yPos);
            }
            if (spMonth.getSelectedItemPosition() != month - 1) {
                spMonth.setSelection(month - 1);
            }
            updatingSpinners[0] = false;

            boolean canPrev = (year > finalMinYear) || (month > 1);
            boolean canNext = (year < finalMaxYear) || (month < 12);
            btnPrevMonth.setEnabled(canPrev);
            btnPrevMonth.setAlpha(canPrev ? 1.0f : 0.35f);
            btnNextMonth.setEnabled(canNext);
            btnNextMonth.setAlpha(canNext ? 1.0f : 0.35f);

            gridContainer.removeAllViews();

            Calendar cal = Calendar.getInstance(Locale.US);
            cal.set(Calendar.DAY_OF_MONTH, 1);
            cal.set(Calendar.YEAR, year);
            cal.set(Calendar.MONTH, month - 1);
            int daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH);
            int dow = cal.get(Calendar.DAY_OF_WEEK); // SUNDAY=1 .. SATURDAY=7
            int leading = (dow + 5) % 7; // Monday-first offset: Mon=0 .. Sun=6

            Calendar prevCal = (Calendar) cal.clone();
            prevCal.add(Calendar.MONTH, -1);
            int prevYear = prevCal.get(Calendar.YEAR);
            int prevMonth = prevCal.get(Calendar.MONTH) + 1;
            int prevMonthDays = prevCal.getActualMaximum(Calendar.DAY_OF_MONTH);

            Calendar nextCal = (Calendar) cal.clone();
            nextCal.add(Calendar.MONTH, 1);
            int nextYear = nextCal.get(Calendar.YEAR);
            int nextMonth = nextCal.get(Calendar.MONTH) + 1;

            int totalCells = ((leading + daysInMonth + 6) / 7) * 7;
            int rows = totalCells / 7;
            int cellSize = dp(36);

            List<String> monthEvents = new ArrayList<>();

            for (int r = 0; r < rows; r++) {
                LinearLayout rowLayout = new LinearLayout(this);
                rowLayout.setOrientation(LinearLayout.HORIZONTAL);
                rowLayout.setPadding(0, dp(3), 0, dp(3));

                for (int c = 0; c < 7; c++) {
                    int cellIdx = r * 7 + c;
                    int dayNum = cellIdx - leading + 1;

                    LinearLayout cellBox = new LinearLayout(this);
                    cellBox.setOrientation(LinearLayout.VERTICAL);
                    cellBox.setGravity(Gravity.CENTER);
                    cellBox.setLayoutParams(new LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                    final int cellYear;
                    final int cellMonth;
                    final int cellDay;
                    final boolean isOverflow;
                    if (dayNum < 1) {
                        // Overflow day from previous month
                        cellYear = prevYear;
                        cellMonth = prevMonth;
                        cellDay = prevMonthDays + dayNum;
                        isOverflow = true;
                    } else if (dayNum > daysInMonth) {
                        // Overflow day from next month
                        cellYear = nextYear;
                        cellMonth = nextMonth;
                        cellDay = dayNum - daysInMonth;
                        isOverflow = true;
                    } else {
                        cellYear = year;
                        cellMonth = month;
                        cellDay = dayNum;
                        isOverflow = false;
                    }

                    final String dateStr = String.format(Locale.US, "%04d-%02d-%02d", cellYear, cellMonth, cellDay);
                    boolean hasEvent = eventDateSet.contains(dateStr);
                    boolean hasCanonDuel = canonDateSet.contains(dateStr);
                    boolean isCurrent = dateStr.equals(profile.currentTimelineDate);

                    if (!isOverflow && hasEvent) {
                        monthEvents.add(dateStr);
                    }

                    if (hasEvent && hasCanonDuel) {
                        // Special rose-pink rounded badge with 🎬 icon for dates containing Canon Duels
                        LinearLayout canonBadge = new LinearLayout(this);
                        canonBadge.setOrientation(LinearLayout.VERTICAL);
                        canonBadge.setGravity(Gravity.CENTER);
                        canonBadge.setLayoutParams(new LinearLayout.LayoutParams(cellSize, cellSize));
                        GradientDrawable badgeBg = new GradientDrawable();
                        badgeBg.setShape(GradientDrawable.RECTANGLE);
                        badgeBg.setCornerRadius(dp(10));
                        if (isCurrent) {
                            badgeBg.setColor(Color.parseColor("#FBCFE8"));
                            badgeBg.setStroke(dp(2), Color.parseColor("#F59E0B"));
                        } else {
                            badgeBg.setColor(Color.parseColor("#FCE7F3"));
                            badgeBg.setStroke(dp(2), Color.parseColor("#EC4899"));
                        }
                        canonBadge.setBackground(badgeBg);

                        TextView numTv = new TextView(this);
                        numTv.setText(String.valueOf(cellDay));
                        numTv.setTextSize(12f);
                        numTv.setTypeface(null, android.graphics.Typeface.BOLD);
                        numTv.setTextColor(Color.parseColor("#831843"));
                        numTv.setIncludeFontPadding(false);
                        numTv.setGravity(Gravity.CENTER);
                        canonBadge.addView(numTv);

                        TextView iconTv = new TextView(this);
                        iconTv.setText("🎬");
                        iconTv.setTextSize(9.5f);
                        iconTv.setIncludeFontPadding(false);
                        iconTv.setGravity(Gravity.CENTER);
                        canonBadge.addView(iconTv);

                        cellBox.addView(canonBadge);
                        cellBox.setClickable(true);
                        cellBox.setFocusable(true);
                        cellBox.setOnClickListener(v -> {
                            RpgDiagLog.log("TimelineCalendar", "click date=" + dateStr
                                    + " overflow=" + isOverflow + " canon=true");
                            dialog.dismiss();
                            selectTimelineDate(dateStr);
                        });
                    } else {
                        TextView dayTv = new TextView(this);
                        dayTv.setGravity(Gravity.CENTER);
                        dayTv.setLayoutParams(new LinearLayout.LayoutParams(cellSize, cellSize));
                        dayTv.setTextSize(13f);
                        dayTv.setText(String.valueOf(cellDay));
                        if (hasEvent) {
                            GradientDrawable circle = new GradientDrawable();
                            circle.setShape(GradientDrawable.OVAL);
                            if (isCurrent) {
                                // Current active date: bright light-green fill + amber gold ring
                                circle.setColor(Color.parseColor("#86EFAC"));
                                circle.setStroke(dp(2), Color.parseColor("#F59E0B"));
                                dayTv.setTextColor(Color.parseColor("#052E16"));
                            } else {
                                // Event date: light-green circle
                                circle.setColor(Color.parseColor("#BBF7D0"));
                                circle.setStroke(dp(1), Color.parseColor("#22C55E"));
                                dayTv.setTextColor(Color.parseColor("#052E16"));
                            }
                            dayTv.setTypeface(null, android.graphics.Typeface.BOLD);
                            dayTv.setBackground(circle);
                            cellBox.setClickable(true);
                            cellBox.setFocusable(true);
                            cellBox.setOnClickListener(v -> {
                                RpgDiagLog.log("TimelineCalendar", "click date=" + dateStr
                                        + " overflow=" + isOverflow + " canon=false");
                                dialog.dismiss();
                                selectTimelineDate(dateStr);
                            });
                        } else if (isCurrent) {
                            // Legacy non-event saved date: faint amber outline only, non-clickable
                            GradientDrawable ring = new GradientDrawable();
                            ring.setShape(GradientDrawable.OVAL);
                            ring.setColor(Color.TRANSPARENT);
                            ring.setStroke(dp(1), Color.parseColor("#F59E0B"));
                            dayTv.setBackground(ring);
                            dayTv.setTextColor(Color.parseColor("#FDE68A"));
                        } else {
                            // Non-event date: muted gray, strictly non-clickable (dimmer for overflow days)
                            dayTv.setTextColor(Color.parseColor(isOverflow ? "#334155" : "#64748B"));
                        }
                        cellBox.addView(dayTv);
                    }

                    // Subtle indicator dot under current date
                    View dot = new View(this);
                    LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(4), dp(4));
                    dotLp.topMargin = dp(2);
                    dot.setLayoutParams(dotLp);
                    if (isCurrent) {
                        GradientDrawable dotBg = new GradientDrawable();
                        dotBg.setShape(GradientDrawable.OVAL);
                        dotBg.setColor(Color.parseColor("#F59E0B"));
                        dot.setBackground(dotBg);
                        dot.setVisibility(View.VISIBLE);
                    } else {
                        dot.setVisibility(View.INVISIBLE);
                    }
                    cellBox.addView(dot);

                    if (isOverflow && (hasEvent || isCurrent)) {
                        // Gently dim adjacent-month event/current cells to distinguish them from current-month days
                        cellBox.setAlpha(0.65f);
                    }

                    rowLayout.addView(cellBox);
                }
                gridContainer.addView(rowLayout);
            }

            if (monthEvents.isEmpty()) {
                tvMonthSummary.setText(year + "年" + month + "月无 OCG 历史事件，请通过上方下拉菜单切换至带绿点 ● 或 🎬 的月份。");
                tvMonthSummary.setTextColor(Color.parseColor("#94A3B8"));
            } else {
                StringBuilder sb = new StringBuilder();
                sb.append(year).append("年").append(month).append("月事件（").append(monthEvents.size()).append("日）：");
                for (int i = 0; i < monthEvents.size(); i++) {
                    String ed = monthEvents.get(i);
                    TimelineEngine.TimelineDigest d = TimelineEngine.buildDigestAtDate(catalog, allOpponents, ed);
                    String raw = d.buildShortSummary();
                    String pfx = "📰 " + ed + "：";
                    String clean = raw.startsWith(pfx) ? raw.substring(pfx.length()) : raw;
                    String bullet = canonDateSet.contains(ed) ? "\n🎬 " : "\n• ";
                    sb.append(bullet).append(ed.substring(5)).append("：").append(clean);
                }
                tvMonthSummary.setText(sb.toString());
                tvMonthSummary.setTextColor(Color.parseColor("#BBF7D0"));
            }
        };

        btnPrevMonth.setOnClickListener(v -> {
            if (curMonthRef[0] > 1) {
                curMonthRef[0]--;
            } else if (curYearRef[0] > finalMinYear) {
                curYearRef[0]--;
                curMonthRef[0] = 12;
            }
            renderCalendarRef[0].run();
        });

        btnNextMonth.setOnClickListener(v -> {
            if (curMonthRef[0] < 12) {
                curMonthRef[0]++;
            } else if (curYearRef[0] < finalMaxYear) {
                curYearRef[0]++;
                curMonthRef[0] = 1;
            }
            renderCalendarRef[0].run();
        });

        spYear.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (updatingSpinners[0]) return;
                curYearRef[0] = yearValues.get(position);
                renderCalendarRef[0].run();
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });

        spMonth.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (updatingSpinners[0]) return;
                curMonthRef[0] = position + 1;
                renderCalendarRef[0].run();
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });

        renderCalendarRef[0].run();
        dialog.show();
    }

    private void renderCurrentTab() {
        layoutTabActions.removeAllViews();
        layoutContent.removeAllViews();
        switch (activeTab) {
            case 0:
                renderShopTab();
                break;
            case 1:
                renderEventsTab();
                break;
            case 2:
                renderCollectionTab();
                break;
            case 3:
                renderDeckTab();
                break;
            case 4:
                renderAiDuelTab();
                break;
            case 5:
                renderTournamentTab();
                break;
            case 6:
                renderErrataTab();
                break;
            case 7:
                renderAiShowdownTab();
                break;
            case 8:
                renderCanonDuelsTab();
                break;
        }
    }

    // ==================== TAB 0: SHOP & PACK OPENING ====================
    private void renderShopTab() {
        List<OcgPack> availPacks = new ArrayList<>(
                TimelineEngine.getAvailablePacks(catalog, profile.currentTimelineDate));
        java.util.Collections.reverse(availPacks);
        availPacks.sort((a, b) -> {
            String da = a.releaseDate != null ? a.releaseDate : "";
            String db = b.releaseDate != null ? b.releaseDate : "";
            return db.compareTo(da);
        });
        TextView hint = makeSubtleText("仅显示 " + profile.currentTimelineDate
                + " 已解锁的 " + availPacks.size() + " 款商品（按发售日降序 · 代币价 1:1 还原当年日元定价）");
        layoutTabActions.addView(hint);

        for (final OcgPack pack : availPacks) {
            LinearLayout card = makeCardContainer();

            java.util.Set<Integer> seenIds = new java.util.LinkedHashSet<>();
            int unlockedInPack = 0;
            int playset3InPack = 0;
            for (RpgCard c : pack.cards) {
                if (!seenIds.add(c.id)) continue;
                int own = profile.getOwnedCount(c.id);
                if (own >= 1) unlockedInPack++;
                if (own >= 3) playset3InPack++;
            }
            int totalInPack = seenIds.size();

            // Top row: authentic pack/box cover art on left + product info on right
            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            ImageView ivCover = new ImageView(this);
            LinearLayout.LayoutParams coverLp = new LinearLayout.LayoutParams(dp(78), dp(116));
            coverLp.setMarginEnd(dp(12));
            ivCover.setLayoutParams(coverLp);
            ivCover.setScaleType(ImageView.ScaleType.FIT_CENTER);
            GradientDrawable coverBg = new GradientDrawable();
            coverBg.setColor(Color.parseColor("#0F172A"));
            coverBg.setCornerRadius(dp(6));
            coverBg.setStroke(dp(1), Color.parseColor("#334155"));
            ivCover.setBackground(coverBg);
            ivCover.setPadding(dp(3), dp(3), dp(3), dp(3));
            RpgCardArtLoader.loadPackCoverInto(this, ivCover, pack.id);
            ivCover.setOnClickListener(v -> showPackPoolDialog(pack));
            topRow.addView(ivCover);

            LinearLayout infoCol = new LinearLayout(this);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            infoCol.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView title = makeTitleText("[" + pack.getProductTypeLabelCn() + "] " + pack.name);
            String unit = pack.fixedContents ? "盒/套" : ("VENDING_MACHINE".equals(pack.productType) ? "次" : "包");
            TextView meta = makeSubtleText("发售日: " + pack.releaseDate
                    + " · " + pack.cardsPerPack + " 张/" + unit
                    + " · 定价 " + pack.priceTokens + " 代币（原价 ¥" + pack.priceTokens + "）"
                    + " · 已购 " + profile.packsOpened.getOrDefault(pack.id, 0) + " " + unit);
            TextView progress = makeSubtleText("收集进度：已解锁 " + unlockedInPack + " / " + totalInPack
                    + " 种 · 已拥有 ≥3 张：" + playset3InPack + " / " + totalInPack + " 种");
            progress.setTextColor(Color.parseColor("#38BDF8"));
            TextView odds = makeSubtleText(pack.description != null ? pack.description : pack.slotRules.description);

            infoCol.addView(title);
            infoCol.addView(meta);
            infoCol.addView(progress);
            infoCol.addView(odds);
            topRow.addView(infoCol);
            card.addView(topRow);

            Button poolBtn = makeActionButton("查看卡池", "#475569");
            poolBtn.setOnClickListener(v -> showPackPoolDialog(pack));

            if (pack.fixedContents) {
                Button buyBox = makeActionButton("购买整套 (" + pack.priceTokens + ")", "#059669");
                buyBox.setOnClickListener(v -> doOpenPack(pack, 1));
                card.addView(makeEqualWeightButtonRow(8, buyBox, poolBtn));
            } else {
                Button b1 = makeActionButton("买 1 " + unit + " (" + pack.priceTokens + ")", "#D97706");
                b1.setOnClickListener(v -> doOpenPack(pack, 1));
                Button b5 = makeActionButton("买 5 " + unit + " (" + (pack.priceTokens * 5) + ")", "#0284C7");
                b5.setOnClickListener(v -> doOpenPack(pack, 5));
                card.addView(makeEqualWeightButtonRow(8, b1, b5, poolBtn));
            }
            layoutContent.addView(card);
        }
    }

    private void showPackPoolDialog(OcgPack pack) {
        RpgPackVisualDialogs.showPackPoolVisualDialog(this, catalog, profile, pack);
    }

    private void doOpenPack(OcgPack pack, int count) {
        PackOpeningEngine.PackOpenResult res = packEngine.openPacks(profile, pack, count, catalog.craftingRules);
        if (!res.success) {
            Toast.makeText(this, res.errorMessage, Toast.LENGTH_SHORT).show();
            return;
        }
        saveProfileSafe();
        refreshAll();
        RpgPackVisualDialogs.showPackOpeningSimulator(this, catalog, profile, pack, count, res, this::doOpenPack);
    }

    // ==================== TAB 1: 1999 SPECIAL PROMO EVENTS (EXACT DATE ONLY) ====================
    private void renderEventsTab() {
        String curDate = profile.currentTimelineDate;
        List<OcgEvent> visibleEvents = TimelineEngine.getEventsOnDate(catalog, curDate);
        List<OcgEvent> availableUpToToday = TimelineEngine.getAvailableEvents(catalog, curDate);
        int unlockedCount = availableUpToToday.size();
        int unlockedClaimed = 0;
        for (OcgEvent ev : availableUpToToday) {
            if (ev != null && profile.claimedEventIds != null && profile.claimedEventIds.contains(ev.id)) {
                unlockedClaimed++;
            }
        }

        TextView hint = makeSubtleText("🎁 当日（" + curDate + "）OCG 特典活动：" + visibleEvents.size()
                + " 项（截至当日已领取 " + unlockedClaimed + "/" + unlockedCount + " 项）");
        layoutTabActions.addView(hint);

        if (visibleEvents.isEmpty()) {
            LinearLayout emptyCard = makeCardContainer();
            emptyCard.addView(makeTitleText("📅 " + curDate + " 当日暂无特典活动"));

            List<String> unclaimedPastDates = new ArrayList<>();
            for (String d : TimelineEngine.getEventDates(catalog)) {
                if (d.compareTo(curDate) >= 0) continue;
                List<OcgEvent> dayEvs = TimelineEngine.getEventsOnDate(catalog, d);
                boolean hasUnclaimed = false;
                for (OcgEvent ev : dayEvs) {
                    if (ev != null && (profile.claimedEventIds == null || !profile.claimedEventIds.contains(ev.id))) {
                        hasUnclaimed = true;
                        break;
                    }
                }
                if (hasUnclaimed) {
                    unclaimedPastDates.add(d);
                }
            }

            if (unclaimedPastDates.isEmpty()) {
                TextView allDoneTv = makeSubtleText("✓ 当前时间点及之前的特典活动已全部领取完毕，推进时间轴可解锁后续新特典。");
                allDoneTv.setTextColor(Color.parseColor("#34D399"));
                emptyCard.addView(allDoneTv);
            } else {
                emptyCard.addView(makeSubtleText("以下为当前时间点之前尚未领取的往期特典日期，点击即可快速跳转补领："));
            }

            Button calBtn = makeActionButton("📅 打开时间轴日历", "#0284C7");
            calBtn.setOnClickListener(v -> openDatePicker());
            LinearLayout calRow = new LinearLayout(this);
            calRow.setOrientation(LinearLayout.HORIZONTAL);
            calRow.setPadding(0, dp(8), 0, dp(4));
            calBtn.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(36)));
            calRow.addView(calBtn);
            emptyCard.addView(calRow);

            for (int i = 0; i < unclaimedPastDates.size(); i += 2) {
                Button b1 = makeEventDateJumpButton(unclaimedPastDates.get(i));
                if (i + 1 < unclaimedPastDates.size()) {
                    Button b2 = makeEventDateJumpButton(unclaimedPastDates.get(i + 1));
                    emptyCard.addView(makeEqualWeightButtonRow(6, b1, b2));
                } else {
                    LinearLayout singleRow = new LinearLayout(this);
                    singleRow.setOrientation(LinearLayout.HORIZONTAL);
                    singleRow.setPadding(0, dp(6), 0, 0);
                    b1.setLayoutParams(new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, dp(36)));
                    singleRow.addView(b1);
                    emptyCard.addView(singleRow);
                }
            }
            layoutContent.addView(emptyCard);
            return;
        }

        for (final OcgEvent ev : visibleEvents) {
            boolean claimed = profile.claimedEventIds != null && profile.claimedEventIds.contains(ev.id);
            int rewardCount = ev.rewardCards != null ? ev.rewardCards.size() : 0;
            String modeNote = ("RANDOM_PICK".equalsIgnoreCase(ev.mode) && ev.randomPickCount > 0)
                    ? (" · 随机抽 " + ev.randomPickCount + " 张（共 " + rewardCount + " 种）")
                    : (" · 含 " + rewardCount + " 张特典卡");

            LinearLayout card = makeCardContainer();
            card.addView(makeTitleText(ev.name + (claimed ? " 【已领取】" : "")));
            card.addView(makeSubtleText("活动日期: " + ev.releaseDate
                    + (ev.endDate != null && !ev.endDate.equals(ev.releaseDate) ? " ~ " + ev.endDate : "")
                    + (ev.requiredWins > 0 ? " · 需累计胜场 ≥ " + ev.requiredWins : " · 免费领取")
                    + modeNote));
            card.addView(makeSubtleText(ev.description));

            // Compact bottom row: status or claim action on the left, small "查看卡池" button pinned on the right
            LinearLayout bottomRow = new LinearLayout(this);
            bottomRow.setOrientation(LinearLayout.HORIZONTAL);
            bottomRow.setGravity(Gravity.CENTER_VERTICAL);
            bottomRow.setPadding(0, dp(6), 0, 0);

            Button poolBtn = makeActionButton("查看卡池", "#475569");
            poolBtn.setTextSize(11f);
            LinearLayout.LayoutParams poolLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(26));
            poolLp.setMarginStart(dp(8));
            poolBtn.setLayoutParams(poolLp);
            poolBtn.setPadding(dp(10), 0, dp(10), 0);
            poolBtn.setOnClickListener(v -> RpgPackVisualDialogs.showEventPoolVisualDialog(this, catalog, profile, ev));

            if (claimed) {
                TextView done = makeSubtleText("✓ 特典已收入卡库");
                done.setTextColor(Color.parseColor("#34D399"));
                done.setPadding(0, 0, 0, 0);
                done.setLayoutParams(new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                bottomRow.addView(done);
                bottomRow.addView(poolBtn);
            } else {
                Button btn = makeActionButton("🎁 领取特典单卡", "#7C3AED");
                btn.setTextSize(11.5f);
                LinearLayout.LayoutParams claimLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, dp(30));
                btn.setLayoutParams(claimLp);
                btn.setPadding(dp(12), 0, dp(12), 0);
                btn.setOnClickListener(v -> {
                    EventClaimEngine.ClaimResult r = EventClaimEngine.claim(profile, ev, new Random());
                    if (!r.success) {
                        Toast.makeText(this, r.errorMessage, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    saveProfileSafe();
                    refreshAll();
                    StringBuilder sb = new StringBuilder();
                    for (RpgCard c : r.grantedCards) {
                        sb.append("[").append(c.rarity).append("] ").append(c.getDisplayName()).append(" x1\n");
                    }
                    if (r.autoDismantledCount > 0) {
                        sb.append("\n超出 3 张的 ").append(r.autoDismantledCount)
                                .append(" 张已自动分解为 +").append(r.autoDismantledDust).append(" 尘埃");
                    }
                    new AlertDialog.Builder(this)
                            .setTitle("特典领取成功 · " + ev.name)
                            .setMessage(sb.toString())
                            .setPositiveButton("收下特典", null)
                            .show();
                });
                bottomRow.addView(btn);
                View spacer = new View(this);
                spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                bottomRow.addView(spacer);
                bottomRow.addView(poolBtn);
            }
            card.addView(bottomRow);
            layoutContent.addView(card);
        }
    }

    private Button makeEventDateJumpButton(final String dateStr) {
        List<OcgEvent> dayEvents = TimelineEngine.getEventsOnDate(catalog, dateStr);
        int claimed = 0;
        for (OcgEvent ev : dayEvents) {
            if (ev != null && profile.claimedEventIds != null && profile.claimedEventIds.contains(ev.id)) {
                claimed++;
            }
        }
        boolean allClaimed = !dayEvents.isEmpty() && claimed >= dayEvents.size();
        String label = "🎁 " + dateStr + " (" + dayEvents.size() + "项"
                + (allClaimed ? " ✅" : (" · 待领" + (dayEvents.size() - claimed))) + ")";
        Button btn = makeActionButton(label, allClaimed ? "#065F46" : "#4C1D95");
        btn.setOnClickListener(v -> selectTimelineDate(dateStr));
        return btn;
    }

    // ==================== TAB 2: CARD CRAFTING (CRAFT-ONLY, HIDES >= 3 OWNED) ====================
    private void renderCollectionTab() {
        Button toggleBtn = makeActionButton(
                collectionOnlyOwned ? "筛选: 仅看未拥有(0张)" : "筛选: 全部未满3张", "#334155");
        toggleBtn.setOnClickListener(v -> {
            collectionOnlyOwned = !collectionOnlyOwned;
            renderCurrentTab();
        });
        layoutTabActions.addView(toggleBtn);

        OcgBanlist banlist = TimelineEngine.getActiveBanlist(catalog, profile.currentTimelineDate);
        List<RpgCard> released = TimelineEngine.getReleasedCards(catalog, profile.currentTimelineDate);

        int hiddenFullCount = 0;
        int shownCount = 0;

        for (final RpgCard card : released) {
            int owned = profile.getOwnedCount(card.id);
            if (owned >= PackOpeningEngine.MAX_OWNED_COPIES) {
                hiddenFullCount++;
                continue;
            }
            if (collectionOnlyOwned && owned > 0) continue;
            shownCount++;

            Rarity rarity = CraftingEngine.getCraftingRarity(catalog, card.id, profile.currentTimelineDate);
            int craftCost = CraftingEngine.getCraftCost(catalog, card.id, profile.currentTimelineDate);
            String limitBadge = banlist.getLimitBadge(card.id);
            String errataBadge = CardErrataEngine.getVersionBadge(catalog, card.id, profile.currentTimelineDate);
            final OcgCardErrata errataRec = catalog.findErrata(card.id);

            LinearLayout box = makeCardContainer();
            box.setOrientation(LinearLayout.HORIZONTAL);
            box.setGravity(Gravity.CENTER_VERTICAL);

            ImageView thumb = new ImageView(this);
            LinearLayout.LayoutParams thumbLp = new LinearLayout.LayoutParams(dp(52), dp(76));
            thumbLp.setMarginEnd(dp(10));
            thumb.setLayoutParams(thumbLp);
            thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
            thumb.setAlpha(owned > 0 ? 1.0f : 0.65f);
            RpgCardArtLoader.loadInto(thumb, card.id, dp(52));
            thumb.setOnClickListener(v -> RpgPackVisualDialogs.showCardDetailDialog(this, catalog, profile, card));
            box.addView(thumb);

            LinearLayout infoCol = new LinearLayout(this);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            String header = "[" + rarity.code + "] " + card.getDisplayName()
                    + (limitBadge.isEmpty() ? "" : " 【" + limitBadge + "】")
                    + (errataBadge.isEmpty() ? "" : " ⟪" + errataBadge + "⟫")
                    + "  (" + owned + "/3)";
            TextView tvTitle = makeTitleText(header);
            tvTitle.setTextColor(Color.parseColor(rarity.colorHex));
            infoCol.addView(tvTitle);

            String stats = card.isMonster()
                    ? (card.formatMonsterStatsCn() + " (" + card.setCode + ")")
                    : (card.getDisplayTypeCn() + " (" + card.setCode + ")");
            infoCol.addView(makeSubtleText(stats));

            String effectiveDesc = CardErrataEngine.getEffectiveDescCn(catalog, card, profile.currentTimelineDate);
            if (!effectiveDesc.isEmpty()) {
                TextView tvDesc = makeSubtleText(effectiveDesc);
                if (!errataBadge.isEmpty()) {
                    tvDesc.setTextColor(Color.parseColor("#FDE68A"));
                }
                infoCol.addView(tvDesc);
            }

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(6), 0, 0);

            Button craftBtn = makeActionButton("合成 (-" + craftCost + "尘)",
                    profile.dust >= craftCost ? "#0284C7" : "#475569");
            craftBtn.setOnClickListener(v -> {
                CraftingEngine.CraftResult r = CraftingEngine.craft(profile, catalog, card.id, 1);
                Toast.makeText(this, r.message, Toast.LENGTH_SHORT).show();
                if (r.success) {
                    saveProfileSafe();
                    refreshAll();
                }
            });
            row.addView(craftBtn);

            if (errataRec != null) {
                Button histBtn = makeActionButton("勘误史(" + errataRec.revisions.size() + ")", "#7C3AED");
                histBtn.setOnClickListener(v -> showErrataHistoryDialog(errataRec));
                row.addView(histBtn);
            }
            infoCol.addView(row);
            box.addView(infoCol);
            layoutContent.addView(box);
        }

        TextView note = makeSubtleText("抽包/购入超 3 张将自动分解为尘埃（不支持手动分解）· 已自动隐藏 "
                + hiddenFullCount + " 种满 3 张的卡片 · 待补齐 " + shownCount + " 种");
        note.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        layoutTabActions.addView(note);

        if (shownCount == 0) {
            LinearLayout empty = makeCardContainer();
            empty.addView(makeTitleText("🎉 当前时间轴全部已发售卡片均已集齐 3 张！"));
            layoutContent.addView(empty);
        }
    }

    // ==================== TAB 3: RPG DECK BUILDER ====================
    private void renderDeckTab() {
        Button nativeEditorBtn = makeActionButton("🛠️ 原版卡组编辑器", "#7C3AED");
        nativeEditorBtn.setOnClickListener(v -> launchNativeDeckEditor());
        Button saveDeckBtn = makeActionButton("💾 保存卡组", "#0284C7");
        saveDeckBtn.setOnClickListener(v -> showSaveDeckDialog());
        Button loadDeckBtn = makeActionButton("📂 读取卡组", "#0D9488");
        loadDeckBtn.setOnClickListener(v -> showLoadDeckDialog());
        Button deleteDeckBtn = makeActionButton("🗑 删除卡组", "#B91C1C");
        deleteDeckBtn.setOnClickListener(v -> showDeleteDeckDialog());
        Button clearBtn = makeActionButton("清空卡组", "#475569");
        clearBtn.setOnClickListener(v -> {
            RpgDiagLog.log("Deck", "clearActiveDeck prev=" + deckSummary(profile.activeDeckMain, profile.activeDeckExtra));
            profile.activeDeckMain.clear();
            profile.activeDeckExtra.clear();
            saveProfileSafe();
            refreshAll();
        });

        android.widget.HorizontalScrollView actionScroll = new android.widget.HorizontalScrollView(this);
        actionScroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        actionScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        actionRow.addView(nativeEditorBtn);
        actionRow.addView(saveDeckBtn);
        actionRow.addView(loadDeckBtn);
        actionRow.addView(deleteDeckBtn);
        actionRow.addView(clearBtn);
        actionScroll.addView(actionRow);
        layoutTabActions.addView(actionScroll);

        DeckValidator.ValidationResult val = DeckValidator.validatePlayerDeck(profile, catalog);
        LinearLayout statusCard = makeCardContainer();
        RpgProfile.SavedDeck activeSaved = profile.findSavedDeck(profile.activeDeckId);
        int savedCount = profile.savedDecks != null ? profile.savedDecks.size() : 0;
        TextView statusTitle = makeTitleText(
                "当前 RPG 卡组" + (activeSaved != null ? " [" + activeSaved.name + "]" : "")
                        + "：主卡组 " + profile.activeDeckMain.size()
                        + " 张 / 额外 " + profile.activeDeckExtra.size() + " 张 · "
                        + (val.valid ? "✔ 合规可出战" : "✘ 未通过校验"));
        statusTitle.setTextColor(Color.parseColor(val.valid ? "#34D399" : "#F87171"));
        statusCard.addView(statusTitle);
        statusCard.addView(makeSubtleText("💡 点击上方「🛠️ 原版卡组编辑器」即可可视化增删卡片（自动同步并校验）· 已保存槽位 " + savedCount + " 套，可通过上方菜单保存/读取/删除。"));
        if (!val.valid) {
            StringBuilder errs = new StringBuilder();
            for (String e : val.errors) {
                errs.append("• ").append(e).append("\n");
            }
            statusCard.addView(makeSubtleText(errs.toString().trim()));
        }
        layoutContent.addView(statusCard);

        // Reuse the same split-screen visual deck viewer used for AI opponent decks
        View deckVisualView = RpgPackVisualDialogs.createPlayerDeckEmbeddedView(this, catalog, profile);
        LinearLayout.LayoutParams dvLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dvLp.bottomMargin = dp(10);
        deckVisualView.setLayoutParams(dvLp);
        layoutContent.addView(deckVisualView);
    }

    private void launchNativeDeckEditor() {
        RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            RpgDiagLog.log("DeckEdit", "launchNativeDeckEditor aborted: bridge=null");
            Toast.makeText(this, "未连接到 YGOMobile 主程序，请从游戏主菜单进入 RPG 模式", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            File playerYdk = DeckValidator.exportToYdk(
                    repository.getPlayerDeckYdkFile(), profile.activeDeckMain, profile.activeDeckExtra);
            OcgBanlist banlist = TimelineEngine.getActiveBanlist(catalog, profile.currentTimelineDate);
            Map<Integer, Integer> allowedCaps = new HashMap<>();
            for (RpgCard c : TimelineEngine.getReleasedCards(catalog, profile.currentTimelineDate)) {
                int owned = profile.getOwnedCount(c.id);
                if (owned <= 0) continue;
                int cap = Math.min(owned, banlist.getMaxCopies(c.id));
                if (cap > 0) {
                    allowedCaps.put(c.id, cap);
                }
            }
            RpgProfile.SavedDeck activeSaved = profile.findSavedDeck(profile.activeDeckId);
            RpgDiagLog.log("DeckEdit", "launchNativeDeckEditor activeDeck="
                    + (activeSaved != null ? activeSaved.name : profile.activeDeckId)
                    + " " + deckSummary(profile.activeDeckMain, profile.activeDeckExtra)
                    + " ydkBytes=" + playerYdk.length()
                    + " caps=" + allowedCaps.size()
                    + " date=" + profile.currentTimelineDate);
            bridge.openNativeDeckEditor(this, playerYdk.getAbsolutePath(), allowedCaps, banlist);
            finish();
        } catch (IOException e) {
            RpgDiagLog.log("DeckEdit", "launchNativeDeckEditor export FAILED: " + e.getMessage());
            Toast.makeText(this, "导出卡组失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showSaveDeckDialog() {
        final List<RpgProfile.SavedDeck> savedList = profile.savedDecks != null
                ? profile.savedDecks : java.util.Collections.emptyList();
        final RpgProfile.SavedDeck activeSaved = profile.findSavedDeck(profile.activeDeckId);
        final int nextIdx = savedList.size() + 1;

        // First-time save when no saved decks exist yet: keep simple direct input
        if (savedList.isEmpty()) {
            final EditText input = new EditText(this);
            input.setHint("例如：青眼强攻 / 封印大法师");
            input.setText("我的卡组 " + nextIdx);
            input.setSelection(input.getText().length());
            LinearLayout container = new LinearLayout(this);
            container.setOrientation(LinearLayout.VERTICAL);
            container.setPadding(dp(16), dp(8), dp(16), 0);
            container.addView(input);

            new AlertDialog.Builder(this)
                    .setTitle("💾 保存当前卡组（主 " + profile.activeDeckMain.size() + " / 额外 " + profile.activeDeckExtra.size() + "）")
                    .setView(container)
                    .setPositiveButton("保存", (dialog, which) -> {
                        String name = input.getText().toString().trim();
                        RpgProfile.SavedDeck saved = profile.saveCurrentDeck(name);
                        saveProfileSafe();
                        Toast.makeText(this, "已保存卡组「" + saved.name + "」", Toast.LENGTH_SHORT).show();
                        refreshAll();
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }

        // Multi-mode save dialog: pick an existing saved deck to overwrite (defaulting to last loaded/saved deck)
        // OR save as a new deck with custom name.
        final String[] selectedOverwriteId = new String[]{activeSaved != null ? activeSaved.id : null};

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#0F172A"));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(12), dp(14), dp(10));
        scroll.addView(body);

        TextView intro = makeSubtleText("选择要覆盖的已有卡组，或另存为新卡组"
                + (activeSaved != null ? ("（已默认选中上次读取的「" + activeSaved.name + "」）") : "") + "：");
        intro.setTextColor(Color.parseColor("#CBD5E1"));
        body.addView(intro);

        final List<android.widget.RadioButton> allRadios = new ArrayList<>();
        final Map<String, android.widget.RadioButton> overwriteRadios = new java.util.LinkedHashMap<>();
        final Map<String, LinearLayout> overwriteBoxes = new java.util.LinkedHashMap<>();
        final android.widget.RadioButton rbNew = new android.widget.RadioButton(this);
        final EditText inputNewName = new EditText(this);
        final AlertDialog[] dlgRef = new AlertDialog[1];

        final Runnable updateSelectionUi = () -> {
            String curTarget = selectedOverwriteId[0];
            for (Map.Entry<String, android.widget.RadioButton> e : overwriteRadios.entrySet()) {
                boolean sel = e.getKey().equals(curTarget);
                e.getValue().setChecked(sel);
                LinearLayout box = overwriteBoxes.get(e.getKey());
                if (box != null) {
                    GradientDrawable bg = new GradientDrawable();
                    bg.setColor(Color.parseColor(sel ? "#1E3A5F" : "#1E293B"));
                    bg.setCornerRadius(dp(8));
                    bg.setStroke(dp(sel ? 2 : 1), Color.parseColor(sel ? "#F59E0B" : "#334155"));
                    box.setBackground(bg);
                }
            }
            boolean isNewMode = (curTarget == null);
            rbNew.setChecked(isNewMode);
            inputNewName.setAlpha(isNewMode ? 1.0f : 0.55f);
            if (!isNewMode) {
                inputNewName.clearFocus();
            }
            if (dlgRef[0] != null) {
                Button pos = dlgRef[0].getButton(AlertDialog.BUTTON_POSITIVE);
                if (pos != null) {
                    pos.setText(isNewMode ? "新建保存" : "覆盖保存");
                }
            }
        };

        // Section 1: Existing saved decks to overwrite
        TextView secExist = makeTitleText("覆盖已有卡组（" + savedList.size() + " 套）");
        secExist.setTextSize(13f);
        secExist.setTextColor(Color.parseColor("#FDE68A"));
        secExist.setPadding(0, dp(10), 0, dp(4));
        body.addView(secExist);

        for (final RpgProfile.SavedDeck sd : savedList) {
            if (sd == null || sd.id == null) continue;
            boolean isLastLoaded = sd.id.equals(profile.activeDeckId);
            int mSize = sd.main != null ? sd.main.size() : 0;
            int eSize = sd.extra != null ? sd.extra.size() : 0;

            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(10), dp(8), dp(10), dp(8));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            blp.topMargin = dp(6);
            box.setLayoutParams(blp);

            android.widget.RadioButton rb = new android.widget.RadioButton(this);
            rb.setText((isLastLoaded ? "⭐ [上次读取] " : "") + sd.name);
            rb.setTextColor(Color.parseColor(isLastLoaded ? "#FDE68A" : "#F8FAFC"));
            rb.setTextSize(13f);
            rb.setOnClickListener(v -> {
                selectedOverwriteId[0] = sd.id;
                updateSelectionUi.run();
            });
            box.addView(rb);

            TextView tvMeta = makeSubtleText("主 " + mSize + " / 额外 " + eSize
                    + (sd.savedAtDate != null ? (" · 存自 " + sd.savedAtDate) : ""));
            tvMeta.setPadding(dp(28), dp(1), 0, 0);
            box.addView(tvMeta);

            box.setOnClickListener(v -> {
                selectedOverwriteId[0] = sd.id;
                updateSelectionUi.run();
            });

            allRadios.add(rb);
            overwriteRadios.put(sd.id, rb);
            overwriteBoxes.put(sd.id, box);
            body.addView(box);
        }

        // Section 2: Save as a brand-new deck
        TextView secNew = makeTitleText("另存为新卡组");
        secNew.setTextSize(13f);
        secNew.setTextColor(Color.parseColor("#38BDF8"));
        secNew.setPadding(0, dp(12), 0, dp(4));
        body.addView(secNew);

        LinearLayout newBox = new LinearLayout(this);
        newBox.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable newBg = new GradientDrawable();
        newBg.setColor(Color.parseColor("#1E293B"));
        newBg.setCornerRadius(dp(8));
        newBg.setStroke(dp(1), Color.parseColor("#334155"));
        newBox.setBackground(newBg);
        newBox.setPadding(dp(10), dp(8), dp(10), dp(10));

        rbNew.setText("➕ 输入新名称另存为新卡组");
        rbNew.setTextColor(Color.parseColor("#F8FAFC"));
        rbNew.setTextSize(13f);
        rbNew.setOnClickListener(v -> {
            selectedOverwriteId[0] = null;
            updateSelectionUi.run();
            inputNewName.requestFocus();
        });
        allRadios.add(rbNew);
        newBox.addView(rbNew);

        inputNewName.setHint("例如：青眼强攻 / 封印大法师（同名将覆盖）");
        inputNewName.setText("我的卡组 " + nextIdx);
        inputNewName.setTextColor(Color.parseColor("#F8FAFC"));
        inputNewName.setHintTextColor(Color.parseColor("#64748B"));
        inputNewName.setTextSize(13.5f);
        inputNewName.setSingleLine(true);
        LinearLayout.LayoutParams inpLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        inpLp.setMargins(dp(24), dp(4), dp(4), 0);
        inputNewName.setLayoutParams(inpLp);
        final boolean[] readyForFocusSwitch = new boolean[]{false};
        if (selectedOverwriteId[0] != null) {
            body.setFocusableInTouchMode(true);
            body.requestFocus();
        }
        inputNewName.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && readyForFocusSwitch[0] && selectedOverwriteId[0] != null) {
                selectedOverwriteId[0] = null;
                updateSelectionUi.run();
            }
        });
        inputNewName.setOnClickListener(v -> {
            if (selectedOverwriteId[0] != null) {
                selectedOverwriteId[0] = null;
                updateSelectionUi.run();
            }
        });
        newBox.addView(inputNewName);
        body.addView(newBox);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("💾 保存当前卡组（主 " + profile.activeDeckMain.size() + " / 额外 " + profile.activeDeckExtra.size() + "）")
                .setView(scroll)
                .setPositiveButton(selectedOverwriteId[0] != null ? "覆盖保存" : "新建保存", (d, which) -> {
                    String targetId = selectedOverwriteId[0];
                    if (targetId != null) {
                        RpgProfile.SavedDeck target = profile.findSavedDeck(targetId);
                        String targetName = target != null ? target.name : "已存卡组";
                        if (profile.overwriteSavedDeck(targetId)) {
                            saveProfileSafe();
                            RpgDiagLog.log("Deck", "overwriteSavedDeck id=" + targetId + " name=" + targetName
                                    + " " + deckSummary(profile.activeDeckMain, profile.activeDeckExtra));
                            Toast.makeText(this, "已覆盖保存卡组「" + targetName + "」", Toast.LENGTH_SHORT).show();
                            refreshAll();
                        }
                    } else {
                        String name = inputNewName.getText().toString().trim();
                        RpgProfile.SavedDeck saved = profile.saveCurrentDeck(name);
                        saveProfileSafe();
                        RpgDiagLog.log("Deck", "saveNewDeck id=" + saved.id + " name=" + saved.name
                                + " " + deckSummary(profile.activeDeckMain, profile.activeDeckExtra));
                        Toast.makeText(this, "已保存卡组「" + saved.name + "」", Toast.LENGTH_SHORT).show();
                        refreshAll();
                    }
                })
                .setNegativeButton("取消", null)
                .create();
        dlgRef[0] = dialog;
        dialog.show();
        if (selectedOverwriteId[0] != null) {
            inputNewName.clearFocus();
            body.requestFocus();
        }
        updateSelectionUi.run();
        body.post(() -> readyForFocusSwitch[0] = true);
    }

    private void showLoadDeckDialog() {
        List<RpgProfile.SavedDeck> savedList = profile.savedDecks;
        if (savedList == null || savedList.isEmpty()) {
            Toast.makeText(this, "暂无已保存卡组，请先点击「💾 保存卡组」", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[savedList.size()];
        for (int i = 0; i < savedList.size(); i++) {
            RpgProfile.SavedDeck sd = savedList.get(i);
            boolean isCur = sd.id != null && sd.id.equals(profile.activeDeckId);
            int mSize = sd.main != null ? sd.main.size() : 0;
            int eSize = sd.extra != null ? sd.extra.size() : 0;
            labels[i] = (isCur ? "▶ [当前] " : "") + sd.name
                    + "（主 " + mSize + " / 额外 " + eSize
                    + (sd.savedAtDate != null ? " · " + sd.savedAtDate : "") + "）";
        }
        new AlertDialog.Builder(this)
                .setTitle("📂 读取已保存卡组（共 " + savedList.size() + " 套）")
                .setItems(labels, (dialog, which) -> {
                    RpgProfile.SavedDeck sd = savedList.get(which);
                    if (sd != null && profile.loadSavedDeck(sd.id)) {
                        saveProfileSafe();
                        RpgDiagLog.log("Deck", "loadSavedDeck id=" + sd.id + " name=" + sd.name
                                + " " + deckSummary(profile.activeDeckMain, profile.activeDeckExtra));
                        Toast.makeText(this, "已读取卡组「" + sd.name + "」", Toast.LENGTH_SHORT).show();
                        refreshAll();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showDeleteDeckDialog() {
        List<RpgProfile.SavedDeck> savedList = profile.savedDecks;
        if (savedList == null || savedList.isEmpty()) {
            Toast.makeText(this, "暂无已保存卡组可删除", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[savedList.size()];
        for (int i = 0; i < savedList.size(); i++) {
            RpgProfile.SavedDeck sd = savedList.get(i);
            boolean isCur = sd.id != null && sd.id.equals(profile.activeDeckId);
            int mSize = sd.main != null ? sd.main.size() : 0;
            int eSize = sd.extra != null ? sd.extra.size() : 0;
            labels[i] = (isCur ? "▶ [当前] " : "") + sd.name
                    + "（主 " + mSize + " / 额外 " + eSize
                    + (sd.savedAtDate != null ? " · " + sd.savedAtDate : "") + "）";
        }
        new AlertDialog.Builder(this)
                .setTitle("🗑 选择要删除的已保存卡组（共 " + savedList.size() + " 套）")
                .setItems(labels, (dialog, which) -> {
                    final RpgProfile.SavedDeck sd = savedList.get(which);
                    if (sd == null) return;
                    new AlertDialog.Builder(this)
                            .setTitle("删除卡组")
                            .setMessage("确认删除已保存卡组「" + sd.name + "」？（不会清空当前编辑中的卡组）")
                            .setPositiveButton("删除", (dlg, w) -> {
                                if (profile.deleteSavedDeck(sd.id)) {
                                    saveProfileSafe();
                                    RpgDiagLog.log("Deck", "deleteSavedDeck id=" + sd.id + " name=" + sd.name);
                                    Toast.makeText(this, "已删除卡组「" + sd.name + "」", Toast.LENGTH_SHORT).show();
                                    refreshAll();
                                }
                            })
                            .setNegativeButton("取消", null)
                            .show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ==================== TAB 4: AI DUEL ====================
    private void renderAiDuelTab() {
        List<AiOpponent> opponents = new ArrayList<>(TimelineEngine.getAvailableOpponents(
                AiDeckGenerator.getDemoOpponents(), profile.currentTimelineDate));
        final String curDate = profile.currentTimelineDate;
        final String eloDate = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolveEloAnchorDate(curDate);
        final boolean isBoundToPrevElo = !eloDate.equals(curDate);
        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.sortOpponentsByEloDesc(opponents, curDate);
        StringBuilder activeLog = new StringBuilder();
        for (int idx = 0; idx < opponents.size(); idx++) {
            if (idx > 0) activeLog.append(',');
            activeLog.append(opponents.get(idx).id);
        }
        final boolean isCustomElo = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.isEffectiveSnapshotCustom(eloDate);
        final boolean hasPlayerLiveElo = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.hasDailyLiveSnapshot(eloDate);
        final RpgProfile.DailyBattleRecord eraRec =
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getEraBattleRecord(profile, curDate);
        RpgDiagLog.log("AI_ROSTER", "renderAiDuelTab date=" + curDate + " eloDate=" + eloDate
                + " activeCount=" + opponents.size()
                + " customElo=" + isCustomElo + " playerLiveElo=" + hasPlayerLiveElo
                + " eraRecord=" + eraRec.wins + "W-" + eraRec.losses + "L-" + eraRec.draws + "D"
                + " ids=[" + activeLog + "]");
        String bindTag = isBoundToPrevElo ? (" · Elo绑定 " + eloDate) : "";
        String eloTag = hasPlayerLiveElo
                ? " · ★含玩家实时Elo"
                : (isCustomElo ? " · ★已重算" : "");
        String recPrefix = isBoundToPrevElo ? ("当期战绩（自 " + eloDate + "）：") : "当期战绩：";
        layoutTabActions.addView(makeSubtleText(recPrefix + eraRec.wins + " 胜 " + eraRec.losses + " 负 "
                + eraRec.draws + " 平 · 当前活跃 " + opponents.size() + " 位对手（按实测 Elo 降序"
                + bindTag + eloTag + " · 仅🎲随机决斗与⚡全员快战更新Elo）"));

        LinearLayout topActionContainer = new LinearLayout(this);
        topActionContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams topContLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        topContLp.bottomMargin = dp(10);
        topActionContainer.setLayoutParams(topContLp);

        if (!opponents.isEmpty()) {
            final int gamesPerOpp = 5;
            final List<AiOpponent> batchTargets = new ArrayList<>(opponents);

            // Row 1: ⚡全员快战 | 🎲随机决斗
            LinearLayout row1 = new LinearLayout(this);
            row1.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams row1Lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            row1Lp.bottomMargin = dp(6);
            row1.setLayoutParams(row1Lp);

            Button batchBtn = makeActionButton("⚡全员快战", "#059669");
            batchBtn.setTextSize(12.5f);
            batchBtn.setPadding(dp(4), 0, dp(4), 0);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            blp.setMarginEnd(dp(6));
            batchBtn.setLayoutParams(blp);
            batchBtn.setOnClickListener(v -> runBatchQuickDuelAllOpponents(batchTargets, gamesPerOpp));
            row1.addView(batchBtn);

            Button randomDuelBtn = makeActionButton("🎲随机决斗", "#E11D48");
            randomDuelBtn.setTextSize(12.5f);
            randomDuelBtn.setPadding(dp(4), 0, dp(4), 0);
            LinearLayout.LayoutParams rdlp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            randomDuelBtn.setLayoutParams(rdlp);
            randomDuelBtn.setOnClickListener(v -> launchRandomMatchedDuel(batchTargets));
            row1.addView(randomDuelBtn);
            topActionContainer.addView(row1);

            // Row 2: 🔄重算Elo | 📈Elo趋势图
            LinearLayout row2 = new LinearLayout(this);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            row2.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            Button recalcEloBtn = makeActionButton("🔄重算Elo", "#D97706");
            recalcEloBtn.setTextSize(12.5f);
            recalcEloBtn.setPadding(dp(4), 0, dp(4), 0);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            rlp.setMarginEnd(dp(6));
            recalcEloBtn.setLayoutParams(rlp);
            recalcEloBtn.setOnClickListener(v -> runAiRoundRobinEloRecalibration(batchTargets, curDate, 16));
            recalcEloBtn.setOnLongClickListener(v -> {
                boolean hasCustom = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.hasCustomSnapshot(eloDate);
                boolean hasPlayer = profile.hasPlayerEloHistoryForDate(eloDate)
                        || profile.hasDailyAiRandomMatchesForDate(eloDate)
                        || cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.hasDailyLiveSnapshot(eloDate);
                if (!hasCustom && !hasPlayer) {
                    return false;
                }
                String targetDesc = isBoundToPrevElo ? (curDate + "（绑定节点 " + eloDate + "）") : eloDate;
                new AlertDialog.Builder(this)
                        .setTitle("↩ 恢复默认 Elo（" + eloDate + "）")
                        .setMessage("确认清除 " + targetDesc + " 的本地循环重算结果与随机对决/玩家 Elo 历史对局，恢复内置默认 Elo、段位与奖金吗？")
                        .setPositiveButton("↩ 恢复默认", (d, w) -> {
                            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.removeCustomSnapshot(eloDate);
                            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.removeDailyLiveSnapshot(eloDate);
                            profile.removeCustomEloSnapshot(eloDate);
                            profile.removeCustomAiPairMatrix(eloDate);
                            profile.clearPlayerEloHistoryForDate(eloDate);
                            profile.clearDailyAiRandomMatchesForDate(eloDate);
                            saveProfileSafe();
                            RpgDiagLog.log("ELO_RECALC", "restoreDefault date=" + curDate + " eloDate=" + eloDate);
                            Toast.makeText(this, "已恢复 " + eloDate + " 的默认 Elo、段位与奖金", Toast.LENGTH_SHORT).show();
                            refreshAll();
                        })
                        .setNegativeButton("取消", null)
                        .show();
                return true;
            });
            row2.addView(recalcEloBtn);

            Button eloTrendBtn = makeActionButton("📈Elo趋势图", "#2563EB");
            eloTrendBtn.setTextSize(12.5f);
            eloTrendBtn.setPadding(dp(4), 0, dp(4), 0);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            eloTrendBtn.setLayoutParams(clp);
            eloTrendBtn.setOnClickListener(v -> {
                RpgDiagLog.log("ELO_CHART", "click Elo trend button date=" + curDate + " eloDate=" + eloDate);
                RpgAiEloTrendDialog.show(this, catalog, curDate);
            });
            row2.addView(eloTrendBtn);
            topActionContainer.addView(row2);
        } else {
            Button eloTrendBtn = makeActionButton("📈Elo趋势图", "#2563EB");
            eloTrendBtn.setTextSize(12.5f);
            eloTrendBtn.setPadding(dp(4), 0, dp(4), 0);
            eloTrendBtn.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(40)));
            eloTrendBtn.setOnClickListener(v -> {
                RpgDiagLog.log("ELO_CHART", "click Elo trend button date=" + curDate + " eloDate=" + eloDate);
                RpgAiEloTrendDialog.show(this, catalog, curDate);
            });
            topActionContainer.addView(eloTrendBtn);
        }
        layoutContent.addView(topActionContainer);

        // Unified leaderboard for current Elo epoch (AI opponents + player decks on eloDate)
        final List<cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RankedRating> leaderboard =
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getDailyLeaderboard(eloDate);
        final Map<String, cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RankedRating> rankById = new HashMap<>();
        final List<cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RankedRating> playerRanked = new ArrayList<>();
        for (cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RankedRating rr : leaderboard) {
            rankById.put(rr.id, rr);
            if (rr.isPlayer) {
                playerRanked.add(rr);
            }
        }
        if (!playerRanked.isEmpty()) {
            final RpgProfile.PlayerDeckIdentity activeDeckId = profile.resolveActivePlayerDeckIdentity();
            final Map<String, RpgProfile.PlayerDeckDailyEloHistory> histMap = profile.getPlayerEloHistoryForDate(eloDate);

            LinearLayout playerCard = new LinearLayout(this);
            playerCard.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable pcBg = new GradientDrawable();
            pcBg.setColor(Color.parseColor("#0F1D34"));
            pcBg.setCornerRadius(dp(10));
            pcBg.setStroke(dp(1), Color.parseColor("#1D4ED8"));
            playerCard.setBackground(pcBg);
            playerCard.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams pcLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            pcLp.bottomMargin = dp(10);
            playerCard.setLayoutParams(pcLp);

            LinearLayout pHeadRow = new LinearLayout(this);
            pHeadRow.setOrientation(LinearLayout.HORIZONTAL);
            pHeadRow.setGravity(Gravity.CENTER_VERTICAL);
            String playerCardTitle = isBoundToPrevElo
                    ? ("🏅 玩家牌组 Elo 排名（绑定 " + eloDate + " · " + playerRanked.size() + " 套）")
                    : ("🏅 当日玩家牌组 Elo 排名（" + playerRanked.size() + " 套已入榜）");
            TextView pTitle = makeTitleText(playerCardTitle);
            pTitle.setTextColor(Color.parseColor("#93C5FD"));
            pTitle.setTextSize(13f);
            pTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            pHeadRow.addView(pTitle);

            TextView pSub = makeSubtleText("共 " + leaderboard.size() + " 位选手");
            pSub.setTextColor(Color.parseColor("#64748B"));
            pSub.setTextSize(11f);
            pHeadRow.addView(pSub);
            playerCard.addView(pHeadRow);

            for (int i = 0; i < playerRanked.size(); i++) {
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RankedRating pr = playerRanked.get(i);
                RpgProfile.PlayerDeckDailyEloHistory hist = histMap.get(pr.id);
                boolean isCurrent = activeDeckId != null && pr.id.equals(activeDeckId.key);

                View div = new View(this);
                div.setBackgroundColor(Color.parseColor("#1E3A5F"));
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1);
                dlp.topMargin = dp(6);
                dlp.bottomMargin = dp(6);
                div.setLayoutParams(dlp);
                playerCard.addView(div);

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);

                TextView rankTv = new TextView(this);
                rankTv.setText("#" + pr.rank);
                rankTv.setTextSize(12f);
                rankTv.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
                rankTv.setGravity(Gravity.CENTER);
                rankTv.setMinWidth(dp(30));
                GradientDrawable rkBg = new GradientDrawable();
                rkBg.setCornerRadius(dp(6));
                if (pr.rank == 1) {
                    rkBg.setColor(Color.parseColor("#38F59E0B"));
                    rankTv.setTextColor(Color.parseColor("#FBBF24"));
                } else if (pr.rank == 2) {
                    rkBg.setColor(Color.parseColor("#2EE2E8F0"));
                    rankTv.setTextColor(Color.parseColor("#E2E8F0"));
                } else if (pr.rank == 3) {
                    rkBg.setColor(Color.parseColor("#33FB923C"));
                    rankTv.setTextColor(Color.parseColor("#FB923C"));
                } else {
                    rkBg.setColor(Color.parseColor("#1E293B"));
                    rankTv.setTextColor(Color.parseColor("#CBD5E1"));
                }
                rankTv.setBackground(rkBg);
                rankTv.setPadding(dp(6), dp(2), dp(6), dp(2));
                LinearLayout.LayoutParams rkp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rkp.setMarginEnd(dp(6));
                rankTv.setLayoutParams(rkp);
                row.addView(rankTv);

                View tierBadge = makeCanonTierBadge(pr.triple.getTierLabel());
                LinearLayout.LayoutParams tbp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                tbp.setMarginEnd(dp(7));
                tierBadge.setLayoutParams(tbp);
                row.addView(tierBadge);

                LinearLayout nameCol = new LinearLayout(this);
                nameCol.setOrientation(LinearLayout.VERTICAL);
                nameCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                String deckTitle = "⭐ " + pr.displayName + (isCurrent ? "  [当前出战]" : "");
                TextView nameTv = new TextView(this);
                nameTv.setText(deckTitle);
                nameTv.setTextColor(isCurrent ? Color.parseColor("#34D399") : Color.parseColor("#F8FAFC"));
                nameTv.setTextSize(12.5f);
                nameTv.setTypeface(null, android.graphics.Typeface.BOLD);
                nameTv.setSingleLine(true);
                nameTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                nameCol.addView(nameTv);

                if (hist != null) {
                    String drawPart = hist.getTotalDraws() > 0 ? (" " + hist.getTotalDraws() + "平") : "";
                    TextView statTv = makeSubtleText(String.format(Locale.US,
                            "当日 %d胜 %d负%s（胜率 %.1f%% · 共%d局）",
                            hist.getTotalWins(), hist.getTotalLosses(), drawPart,
                            hist.getWinRatePercent(), hist.getTotalGames()));
                    statTv.setTextSize(11f);
                    nameCol.addView(statTv);
                }
                row.addView(nameCol);

                TextView eloTv = new TextView(this);
                eloTv.setText("Elo " + pr.triple.benchmarkElo);
                eloTv.setTextColor(Color.parseColor("#FDE68A"));
                eloTv.setTextSize(13f);
                eloTv.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
                eloTv.setPadding(dp(8), 0, 0, 0);
                row.addView(eloTv);

                playerCard.addView(row);
            }
            layoutContent.addView(playerCard);
        }

        for (final AiOpponent opp : opponents) {
            AiOpponent.EraDeckProfile activeDeck = opp.getActiveDeckProfile(profile.currentTimelineDate);
            LinearLayout box = makeCardContainer();

            LinearLayout headerRow = new LinearLayout(this);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);
            headerRow.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            ImageView avatarView = new ImageView(this);
            LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(68), dp(68));
            avLp.setMarginEnd(dp(10));
            avatarView.setLayoutParams(avLp);
            avatarView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            avatarView.setPadding(dp(2), dp(2), dp(2), dp(2));
            avatarView.setBackground(RpgCardArtLoader.createAvatarPlaceholderDrawable());
            RpgCardArtLoader.loadOpponentAvatarInto(this, avatarView, opp.id);
            headerRow.addView(avatarView);

            LinearLayout infoCol = new LinearLayout(this);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            infoCol.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            AiOpponent.ActiveWindow win = opp.getActiveWindowOn(curDate);
            String limitSuffix = (win != null && win.endDate != null)
                    ? (win.isSingleDayEvent() ? "  ⏳当日限定" : ("  ⏳活跃至 " + win.endDate))
                    : "";
            infoCol.addView(makeTitleText(opp.name + "  (" + opp.title + ")" + limitSuffix));
            if (activeDeck != null) {
                TextView deckTv = makeSubtleText("当前自动使用卡组：" + activeDeck.deckName + " [" + activeDeck.eraTag + "]");
                deckTv.setTextColor(Color.parseColor("#38BDF8"));
                infoCol.addView(deckTv);
                infoCol.addView(makeSubtleText(activeDeck.description));
            } else {
                infoCol.addView(makeSubtleText(opp.strategyHint));
            }
            headerRow.addView(infoCol);
            box.addView(headerRow);

            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple cal =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(opp.id, curDate);
            if (cal != null) {
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RankedRating oppRank = rankById.get(opp.id);
                LinearLayout benchRow = new LinearLayout(this);
                benchRow.setOrientation(LinearLayout.HORIZONTAL);
                benchRow.setGravity(Gravity.CENTER_VERTICAL);
                benchRow.setPadding(0, dp(6), 0, dp(2));
                if (oppRank != null) {
                    TextView rkTv = new TextView(this);
                    rkTv.setText("#" + oppRank.rank + " ");
                    rkTv.setTextColor(Color.parseColor("#94A3B8"));
                    rkTv.setTextSize(12f);
                    rkTv.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
                    benchRow.addView(rkTv);
                }
                benchRow.addView(makeCanonTierBadge(cal.getTierLabel()));

                TextView eloTv = new TextView(this);
                eloTv.setText(String.format(Locale.US, "  Elo %d", cal.benchmarkElo));
                eloTv.setTextColor(Color.parseColor("#F8FAFC"));
                eloTv.setTextSize(12.5f);
                eloTv.setTypeface(null, android.graphics.Typeface.BOLD);
                benchRow.addView(eloTv);

                String wrLabel = hasPlayerLiveElo
                        ? "  ·  ★实时胜率 %.1f%%"
                        : (isCustomElo ? "  ·  ★循环重算胜率 %.1f%%" : "  ·  环境循环赛胜率 %.1f%%");
                TextView benchWrTv = makeSubtleText(String.format(Locale.US, wrLabel, cal.benchmarkWinRate));
                benchRow.addView(benchWrTv);
                box.addView(benchRow);
            }
            TextView rewardTv = makeSubtleText("奖励：胜 +" + opp.getWinRewardTokens(curDate)
                    + " / 平 +" + opp.getDrawRewardTokens(curDate)
                    + " / 负 +" + opp.getLossRewardTokens(curDate) + " 代币");
            rewardTv.setPadding(0, cal != null ? dp(2) : dp(6), 0, 0);
            box.addView(rewardTv);

            RpgProfile.RecentMatchStats rs = profile.getRecentStats(profile.currentTimelineDate, opp.id);
            TextView wrTv;
            if (rs.total == 0) {
                wrTv = makeSubtleText("当前时间点近20局胜率：暂无交手记录 (0/20)");
                wrTv.setTextColor(Color.parseColor("#94A3B8"));
            } else {
                String drawPart = rs.draws > 0 ? (" " + rs.draws + "平") : "";
                wrTv = makeSubtleText(String.format(Locale.US,
                        "当前时间点近20局胜率：%.1f%%（%d胜 %d负%s / 共%d局）",
                        rs.winRatePercent, rs.wins, rs.losses, drawPart, rs.total));
                wrTv.setTextColor(Color.parseColor(
                        rs.winRatePercent >= 60.0 ? "#34D399"
                                : (rs.winRatePercent >= 40.0 ? "#FBBF24" : "#F87171")));
            }
            box.addView(wrTv);

            Button fightBtn = makeActionButton("🪙 亲自对战", "#DC2626");
            fightBtn.setOnClickListener(v -> launchAiDuel(opp));

            Button quickBtn = makeActionButton("⚡ AI托管快战", "#D97706");
            quickBtn.setOnClickListener(v -> runQuickDuel(opp));

            Button spectateBtn = makeActionButton("👁️ 3D观战", "#7C3AED");
            spectateBtn.setOnClickListener(v -> launchAiSpectateDuel(opp));

            box.addView(makeEqualWeightButtonRow(8, fightBtn, quickBtn, spectateBtn));

            Button viewDeckBtn = makeActionButton("🃏 查看卡组", "#0284C7");
            viewDeckBtn.setOnClickListener(v -> openAiDeckReadonlyViewer(opp));

            if (opp.deckEvolutions != null && opp.deckEvolutions.size() > 1) {
                Button evoBtn = makeActionButton("📜 演变史(" + opp.deckEvolutions.size() + "套)", "#475569");
                evoBtn.setOnClickListener(v -> showAiEvolutionDialog(opp));
                box.addView(makeEqualWeightButtonRow(6, viewDeckBtn, evoBtn));
            } else {
                box.addView(makeEqualWeightButtonRow(6, viewDeckBtn));
            }
            layoutContent.addView(box);
        }
    }

    private void launchAiSpectateDuel(AiOpponent opponent) {
        DeckValidator.ValidationResult val = DeckValidator.validatePlayerDeck(profile, catalog);
        if (!val.valid) {
            new AlertDialog.Builder(this)
                    .setTitle("RPG 卡组未通过校验")
                    .setMessage(android.text.TextUtils.join("\n", val.errors))
                    .setPositiveButton("去组卡", (d, w) -> {
                        selectTabById(TAB_DECK);
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            Toast.makeText(this, "未连接到 YGOMobile 主程序，请从游戏主菜单进入 RPG 模式", Toast.LENGTH_LONG).show();
            return;
        }
        OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, profile.currentTimelineDate);
        AiDeckGenerator.GeneratedAiDeck aiDeck = AiDeckGenerator.generateDeck(
                catalog, opponent, profile.currentTimelineDate, new Random());
        String playerStyle = RpgAiStrategy.inferStyleFromDeck(
                profile.activeDeckMain, profile.activeDeckExtra, activeRule);
        String aiStyle = (aiDeck.appliedProfile != null && aiDeck.appliedProfile.fillStyle != null)
                ? aiDeck.appliedProfile.fillStyle
                : RpgAiStrategy.inferStyleFromDeck(aiDeck.main, aiDeck.extra, activeRule);
        bridge.startRpgAiSpectateDuel(
                this,
                "我方AI(" + RpgAiStrategy.getStyleDisplayName(playerStyle) + ")",
                profile.activeDeckMain, profile.activeDeckExtra, playerStyle,
                opponent.name, aiDeck.main, aiDeck.extra, aiStyle,
                activeRule, profile.currentTimelineDate, TAB_AI_DUEL);
        finish();
    }

    private void openAiDeckReadonlyViewer(AiOpponent opponent) {
        long stableSeed = (profile.currentTimelineDate + "|" + opponent.id).hashCode();
        AiDeckGenerator.GeneratedAiDeck aiDeck = AiDeckGenerator.generateDeck(
                catalog, opponent, profile.currentTimelineDate, new Random(stableSeed));
        RpgPackVisualDialogs.showAiDeckVisualDialog(this, catalog, profile, opponent, aiDeck);
    }

    private void showAiEvolutionDialog(AiOpponent opp) {
        AiOpponent.EraDeckProfile active = opp.getActiveDeckProfile(profile.currentTimelineDate);
        StringBuilder sb = new StringBuilder();
        sb.append("当前时间轴：").append(profile.currentTimelineDate).append("\n");
        if (opp.activeWindows != null && !opp.activeWindows.isEmpty()) {
            boolean hasBound = false;
            for (AiOpponent.ActiveWindow w : opp.activeWindows) {
                if (w != null && w.endDate != null) {
                    hasBound = true;
                    break;
                }
            }
            if (hasBound || opp.activeWindows.size() > 1) {
                sb.append("活跃时间段：");
                for (int i = 0; i < opp.activeWindows.size(); i++) {
                    AiOpponent.ActiveWindow w = opp.activeWindows.get(i);
                    if (i > 0) sb.append("；");
                    sb.append(w.startDate).append(" ~ ").append(w.endDate != null ? w.endDate : "至今");
                }
                sb.append("\n");
            }
        }
        sb.append("\n");
        for (AiOpponent.EraDeckProfile p : opp.deckEvolutions) {
            boolean isCur = active != null && active.effectiveDate.equals(p.effectiveDate);
            boolean unlocked = TimelineEngine.isReleasedOnOrBefore(p.effectiveDate, profile.currentTimelineDate);
            int w = opp.getWinRewardTokens(p.effectiveDate);
            int d = opp.getDrawRewardTokens(p.effectiveDate);
            int l = opp.getLossRewardTokens(p.effectiveDate);
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple cal =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(opp.id, p.effectiveDate);
            String eloInfo = cal != null ? ("[" + cal.getTierLabel() + "级 · Elo " + cal.benchmarkElo + "] ") : "";
            sb.append(isCur ? "▶ [当前使用] " : (unlocked ? "• [历史旧版] " : "🔒 [未来版本] "))
                    .append(p.effectiveDate).append(" ").append(p.deckName).append("\n")
                    .append("  ").append(eloInfo).append("首发期奖励：胜 +").append(w)
                    .append(" / 平 +").append(d).append(" / 负 +").append(l).append(" 代币\n")
                    .append("  ").append(p.description).append("\n\n");
        }
        new AlertDialog.Builder(this)
                .setTitle("AI 卡组演变史 · " + opp.name)
                .setMessage(sb.toString().trim())
                .setPositiveButton("知道了", null)
                .show();
    }

    // ==================== TAB 5: OCG TIMELINE TOURNAMENT ====================
    private void renderTournamentTab() {
        List<AiOpponent> unlocked = TimelineEngine.getAvailableOpponents(
                AiDeckGenerator.getDemoOpponents(), profile.currentTimelineDate);
        layoutTabActions.addView(makeSubtleText("🏆 锦标赛战绩：" + profile.tournamentWins + " 冠 / "
                + profile.tournamentsPlayed + " 参赛 · 当前时间点开放 " + unlocked.size() + " 名 AI 对手"));

        TournamentEngine.TournamentBracket bracket = RpgSessionManager.getActiveTournament();
        if (bracket == null || !bracket.timelineDate.equals(profile.currentTimelineDate)) {
            LinearLayout startBox = makeCardContainer();
            startBox.addView(makeTitleText("随机抽签淘汰锦标赛（当前环境：" + profile.currentTimelineDate + "）"));
            startBox.addView(makeSubtleText("你将与当前时间轴已解锁的 AI 对手完全随机分组对战，所有选手均严格遵守当前时间轴的规则、禁限表与勘误版本！"));
            startBox.addView(makeSubtleText("• 4 人卡牌屋店赛（2 轮）：冠军 +600 / 亚军 +250 / 参与 +100 代币\n"
                    + "• 8 人地区锦标赛（3 轮）：冠军 +1500 / 亚军 +650 / 四强 +300 / 参与 +120 代币"));
            LinearLayout btnRow = new LinearLayout(this);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            btnRow.setPadding(0, dp(10), 0, 0);
            Button b4 = makeActionButton("🏅 开启 4 人店赛", "#059669");
            b4.setOnClickListener(v -> startNewTournament(4));
            btnRow.addView(b4);
            Button b8 = makeActionButton("🏆 开启 8 人锦标赛", "#D97706");
            b8.setOnClickListener(v -> startNewTournament(8));
            btnRow.addView(b8);
            startBox.addView(btnRow);
            layoutContent.addView(startBox);
            return;
        }

        // Active / finished tournament header
        LinearLayout head = makeCardContainer();
        head.addView(makeTitleText(bracket.tournamentName + (bracket.finished ? " — 已完赛" : " — 进行中")));
        if (bracket.finished) {
            TextView champTv = makeSubtleText("👑 本届冠军：" + (bracket.champion != null ? bracket.champion.displayName : "未知")
                    + " · 你的成绩：" + bracket.playerPlacementLabel + "（奖金 +" + bracket.rewardTokens + " 代币）");
            champTv.setTextColor(Color.parseColor("#FBBF24"));
            head.addView(champTv);
        } else if (bracket.playerEliminated) {
            head.addView(makeSubtleText("你已止步本轮，可点击下方按钮模拟剩余 AI 淘汰赛决出本届冠军并领取奖金。"));
        } else {
            TournamentEngine.Match pm = bracket.findPendingPlayerMatch();
            if (pm != null && pm.getPlayerOpponent() != null) {
                TournamentEngine.Participant opp = pm.getPlayerOpponent();
                TextView nextTv = makeSubtleText("▶ 你的下一场（" + bracket.getRoundTitle(bracket.currentRound)
                        + "）：vs " + opp.displayName + " " + opp.activeDeckName);
                nextTv.setTextColor(Color.parseColor("#38BDF8"));
                head.addView(nextTv);
            }
        }

        Button bReset = makeActionButton(bracket.finished ? "开启新一届" : "放弃本届", "#475569");
        bReset.setOnClickListener(v -> {
            RpgSessionManager.setActiveTournament(null);
            renderCurrentTab();
        });

        TournamentEngine.Match pendingPlayer = bracket.findPendingPlayerMatch();
        if (pendingPlayer != null) {
            Button bManual = makeActionButton("🪙 亲自手打参赛", "#DC2626");
            bManual.setOnClickListener(v -> launchTournamentMatchManual(pendingPlayer));

            Button bQuick = makeActionButton("⚡ AI托管参赛", "#D97706");
            bQuick.setOnClickListener(v -> playTournamentMatchQuick(bracket, pendingPlayer));

            head.addView(makeEqualWeightButtonRow(8, bManual, bQuick));
            head.addView(makeEqualWeightButtonRow(6, bReset));
        } else if (!bracket.finished && bracket.playerEliminated) {
            Button bSimRest = makeActionButton("⏭ 真引擎决出本届冠军", "#2563EB");
            bSimRest.setOnClickListener(v -> {
                AlertDialog waitDlg = new AlertDialog.Builder(this)
                        .setTitle("正在运行真实 ocgcore 锦标赛对决…")
                        .setMessage("双方均由专属 OCG AI 策略自动对战，请稍候…")
                        .setCancelable(false)
                        .show();
                new Thread(() -> {
                    TournamentEngine.simulateRemainingToChampion(catalog, bracket, new Random());
                    runOnUiThread(() -> {
                        if (waitDlg.isShowing()) waitDlg.dismiss();
                        int prize = TournamentEngine.claimRewardIfFinished(profile, bracket);
                        if (prize > 0) saveProfileSafe();
                        refreshAll();
                        Toast.makeText(this, "冠军诞生：" + (bracket.champion != null ? bracket.champion.displayName : "")
                                + "！已发放 +" + prize + " 代币", Toast.LENGTH_LONG).show();
                    });
                }, "RpgTournamentSim").start();
            });
            head.addView(makeEqualWeightButtonRow(8, bSimRest, bReset));
        } else {
            head.addView(makeEqualWeightButtonRow(8, bReset));
        }
        layoutContent.addView(head);

        // Render every round & match card
        for (int r = 0; r < bracket.rounds.size(); r++) {
            TextView rHeader = makeTitleText("—— " + bracket.getRoundTitle(r) + " ——");
            rHeader.setTextColor(Color.parseColor("#F59E0B"));
            rHeader.setPadding(0, dp(6), 0, dp(4));
            layoutContent.addView(rHeader);

            for (final TournamentEngine.Match m : bracket.rounds.get(r)) {
                LinearLayout mBox = makeCardContainer();
                String p1Label = (m.winner == m.p1 ? "✅ " : "") + m.p1.displayName
                        + (m.p1.isPlayer ? "" : " " + m.p1.activeDeckName);
                String p2Label = (m.winner == m.p2 ? "✅ " : "") + m.p2.displayName
                        + (m.p2.isPlayer ? "" : " " + m.p2.activeDeckName);
                mBox.addView(makeTitleText(p1Label + "  VS  " + p2Label));
                if (m.finished) {
                    TextView sumTv = makeSubtleText("结果：" + m.summary);
                    sumTv.setTextColor(Color.parseColor("#34D399"));
                    mBox.addView(sumTv);
                    if (m.logs != null && !m.logs.isEmpty()) {
                        Button replayBtn = null;
                        if (m.replayReport != null && m.replayReport.replayFilePath != null) {
                            replayBtn = makeActionButton("🎬 3D回放", "#0284C7");
                            replayBtn.setOnClickListener(v -> launchNative3dReplay(m.replayReport, TAB_TOURNAMENT));
                        }
                        Button logBtn = makeActionButton("📜 文字战报", "#334155");
                        logBtn.setOnClickListener(v -> showTournamentLogDialog(m));
                        mBox.addView(makeEqualWeightButtonRow(6, replayBtn, logBtn));
                    }
                } else {
                    mBox.addView(makeSubtleText(m.involvesPlayer() ? "⏳ 等待你的对局结果（同轮 AI 比赛将同步结算）" : "⏳ 同轮次 AI 对阵，待本轮推进"));
                }
                layoutContent.addView(mBox);
            }
        }
    }

    private void startNewTournament(int size) {
        DeckValidator.ValidationResult val = DeckValidator.validatePlayerDeck(profile, catalog);
        if (!val.valid) {
            new AlertDialog.Builder(this)
                    .setTitle("RPG 卡组未通过校验")
                    .setMessage(android.text.TextUtils.join("\n", val.errors))
                    .setPositiveButton("去组卡", (d, w) -> {
                        selectTabById(TAB_DECK);
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        TournamentEngine.TournamentBracket bracket = TournamentEngine.createBracket(
                catalog, profile, size, new Random());
        RpgSessionManager.setActiveTournament(bracket);
        renderCurrentTab();
        Toast.makeText(this, "已随机抽签生成 " + size + " 人锦标赛对阵表！", Toast.LENGTH_SHORT).show();
    }

    private void playTournamentMatchQuick(TournamentEngine.TournamentBracket bracket,
                                          TournamentEngine.Match match) {
        final TournamentEngine.Participant opp = match.getPlayerOpponent();
        if (opp == null) return;
        final RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            Toast.makeText(this, "未注册 YGOMobile 决斗引擎桥接器", Toast.LENGTH_LONG).show();
            return;
        }
        final OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, bracket.timelineDate);
        final String playerStyle = RpgAiStrategy.resolveStyleForDeck(
                profile.activeDeckAiStyle, profile.activeDeckMain, profile.activeDeckExtra, activeRule);
        final String oppStyle = (opp.fillStyle != null && !opp.fillStyle.isEmpty())
                ? opp.fillStyle
                : RpgAiStrategy.inferStyleFromDeck(opp.deckMain, opp.deckExtra, activeRule);

        final AlertDialog waitDlg = new AlertDialog.Builder(this)
                .setTitle("⚡ 真实 ocgcore 锦标赛托管对战中…")
                .setMessage("我方策略：" + RpgAiStrategy.getStyleDisplayName(playerStyle)
                        + "\n对手策略：" + RpgAiStrategy.getStyleDisplayName(oppStyle))
                .setCancelable(false)
                .show();
        new Thread(() -> {
            Random rng = new Random();
            final RpgAiAutoDuelModels.DuelResult report = bridge.runHeadlessOcgDuel(
                    catalog,
                    "你", profile.activeDeckMain, profile.activeDeckExtra, playerStyle,
                    opp.displayName, opp.deckMain, opp.deckExtra, oppStyle,
                    activeRule, bracket.timelineDate, rng.nextBoolean(), true, rng);
            if (report == null) {
                runOnUiThread(() -> {
                    if (waitDlg.isShowing()) waitDlg.dismiss();
                    Toast.makeText(this, "ocgcore 引擎未就绪，请稍后再试", Toast.LENGTH_LONG).show();
                });
                return;
            }
            boolean pWin = !report.isDraw ? report.sideAWon : (report.sideALp >= report.sideBLp);
            String summary = (pWin ? "你胜" : opp.displayName + "胜")
                    + " · T" + report.turns + " · LP " + report.sideALp + ":" + report.sideBLp;
            TournamentEngine.recordPlayerMatchResult(catalog, bracket, pWin, summary, report.logs, report, rng);
            runOnUiThread(() -> {
                if (waitDlg.isShowing()) waitDlg.dismiss();
                if (opp.opponent != null) {
                    DuelRewardEngine.settle(profile, opp.opponent, pWin, false);
                }
                int prize = TournamentEngine.claimRewardIfFinished(profile, bracket);
                saveProfileSafe();
                refreshAll();

                String msg = "本场对阵：你（" + RpgAiStrategy.getStyleDisplayName(playerStyle)
                        + "） vs " + opp.displayName + " " + opp.activeDeckName + "\n"
                        + "结果：" + summary + "\n"
                        + (bracket.finished
                        ? ("\n🏆 锦标赛结束！" + bracket.playerPlacementLabel + " · 额外奖金 +" + prize + " 代币")
                        : (pWin ? "\n✅ 你已晋级下一轮！同轮 AI 比赛已按真引擎同步结算。" : "\n❌ 你止步本轮，可点击真引擎决出冠军并领奖。"));
                showDuelSettlementDialog(
                        "🏆 锦标赛赛果 · " + bracket.getRoundTitle(match.roundIndex),
                        msg,
                        report.replayFilePath != null ? () -> launchNative3dReplay(report, TAB_TOURNAMENT) : null,
                        () -> copyDuelReplayLog(report, profile.activeDeckMain, profile.activeDeckExtra, opp.deckMain, opp.deckExtra));
            });
        }, "RpgTourneyQuickMatch").start();
    }

    private void launchTournamentMatchManual(TournamentEngine.Match match) {
        TournamentEngine.Participant opp = match.getPlayerOpponent();
        if (opp == null || opp.opponent == null) return;
        OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, profile.currentTimelineDate);
        OcgBanlist banlist = TimelineEngine.getActiveBanlist(catalog, profile.currentTimelineDate);
        try {
            File playerYdk = DeckValidator.exportToYdk(
                    repository.getPlayerDeckYdkFile(), profile.activeDeckMain, profile.activeDeckExtra);
            File aiYdk = DeckValidator.exportToYdk(
                    repository.getAiDeckYdkFile(opp.opponent.id), opp.deckMain, opp.deckExtra);
            RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
            if (bridge == null) {
                Toast.makeText(this, "未注册 YGOMobile 决斗桥接器", Toast.LENGTH_LONG).show();
                return;
            }
            RpgSessionManager.beginRpgDuel(opp.opponent, true);
            bridge.startRpgAiDuel(this, opp.opponent,
                    playerYdk.getAbsolutePath(), aiYdk.getAbsolutePath(),
                    banlist, activeRule, profile.currentTimelineDate);
            finish();
        } catch (IOException e) {
            Toast.makeText(this, "导出卡组失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showTournamentLogDialog(TournamentEngine.Match m) {
        StringBuilder sb = new StringBuilder();
        sb.append(m.p1.displayName).append(" vs ").append(m.p2.displayName).append("\n")
                .append("结果：").append(m.summary).append("\n\n");
        int limit = Math.min(m.logs.size(), 25);
        for (int i = 0; i < limit; i++) {
            sb.append(m.logs.get(i)).append("\n");
        }
        Runnable onReplay = (m.replayReport != null && m.replayReport.replayFilePath != null)
                ? () -> launchNative3dReplay(m.replayReport, TAB_TOURNAMENT) : null;
        Runnable onCopy = m.replayReport != null
                ? () -> copyDuelReplayLog(
                m.replayReport,
                m.p1 != null ? m.p1.deckMain : null, m.p1 != null ? m.p1.deckExtra : null,
                m.p2 != null ? m.p2.deckMain : null, m.p2 != null ? m.p2.deckExtra : null)
                : null;
        showDuelSettlementDialog("📜 锦标赛战报", sb.toString().trim(), onReplay, onCopy);
    }

    // ==================== TAB 6: OFFICIAL OCG ERRATA ARCHIVE ====================
    private void renderErrataTab() {
        String curDate = profile.currentTimelineDate;
        java.util.TreeMap<String, List<TimelineEngine.ErrataChange>> groupsByDate =
                new java.util.TreeMap<>(java.util.Collections.reverseOrder());
        int totalChanges = 0;

        for (OcgCardErrata rec : catalog.getErrataRecords()) {
            if (rec == null || rec.revisions == null || rec.revisions.size() < 2) continue;
            for (int i = 1; i < rec.revisions.size(); i++) {
                OcgCardErrata.Revision rev = rec.revisions.get(i);
                if (rev == null || rev.versionIndex < 2 || rev.effectiveDate == null) continue;
                if (rev.effectiveDate.compareTo(curDate) <= 0) {
                    List<TimelineEngine.ErrataChange> list = groupsByDate.get(rev.effectiveDate);
                    if (list == null) {
                        list = new ArrayList<>();
                        groupsByDate.put(rev.effectiveDate, list);
                    }
                    list.add(new TimelineEngine.ErrataChange(rec, rev, rec.revisions.get(i - 1)));
                    totalChanges++;
                }
            }
        }

        if (groupsByDate.isEmpty()) {
            layoutTabActions.addView(makeSubtleText(
                    "📜 截至 " + curDate + " 尚未发生官方卡片效果勘误"));
            LinearLayout emptyCard = makeCardContainer();
            emptyCard.addView(makeTitleText("📅 截至 " + curDate + " 暂无已生效的效果勘误"));
            emptyCard.addView(makeSubtleText(
                    "本页仅展示当前时间点及之前已实施的官方效果勘误（按日期降序分组，不剧透未来版本）。\n"
                            + "将时间轴推进至 1999-05-05（地割/落穴/光之护封剑修正）或 1999-12-20（三眼怪初次勘误）后即可查看对应勘误记录。"));
            layoutContent.addView(emptyCard);
            return;
        }

        layoutTabActions.addView(makeSubtleText(
                "📜 截至 " + curDate + " 共 " + groupsByDate.size() + " 个勘误日期 · "
                        + totalChanges + " 条效果变更（按日期降序）"));

        for (Map.Entry<String, List<TimelineEngine.ErrataChange>> entry : groupsByDate.entrySet()) {
            String date = entry.getKey();
            List<TimelineEngine.ErrataChange> items = entry.getValue();

            LinearLayout dateCard = makeCardContainer();
            TextView tvDateHeader = makeTitleText("📅 " + date + "  ·  " + items.size() + " 张卡片效果勘误");
            tvDateHeader.setTextColor(Color.parseColor("#FBBF24"));
            tvDateHeader.setTextSize(15f);
            dateCard.addView(tvDateHeader);

            for (final TimelineEngine.ErrataChange ch : items) {
                View divider = new View(this);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
                dlp.setMargins(0, dp(8), 0, dp(8));
                divider.setLayoutParams(dlp);
                divider.setBackgroundColor(Color.parseColor("#334155"));
                dateCard.addView(divider);

                LinearLayout itemHeader = new LinearLayout(this);
                itemHeader.setOrientation(LinearLayout.HORIZONTAL);
                itemHeader.setGravity(Gravity.CENTER_VERTICAL);

                ImageView ivArt = new ImageView(this);
                LinearLayout.LayoutParams artLp = new LinearLayout.LayoutParams(dp(44), dp(64));
                artLp.setMarginEnd(dp(10));
                ivArt.setLayoutParams(artLp);
                ivArt.setScaleType(ImageView.ScaleType.FIT_CENTER);
                RpgCardArtLoader.loadInto(ivArt, ch.errata.cardId, dp(44));
                final RpgCard catalogCard = catalog.findCard(ch.errata.cardId);
                if (catalogCard != null) {
                    ivArt.setOnClickListener(v ->
                            RpgPackVisualDialogs.showCardDetailDialog(this, catalog, profile, catalogCard));
                }
                itemHeader.addView(ivArt);

                LinearLayout infoCol = new LinearLayout(this);
                infoCol.setOrientation(LinearLayout.VERTICAL);
                infoCol.setLayoutParams(new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                String verRange = (ch.previousRevision != null
                        ? ("v" + ch.previousRevision.versionIndex + " → ") : "")
                        + "v" + ch.revision.versionIndex;
                TextView tvCardTitle = makeTitleText(
                        ch.errata.getDisplayName() + "  (" + ch.errata.nameJp + ")  [" + verRange + "]");
                tvCardTitle.setTextColor(Color.parseColor("#F8FAFC"));
                infoCol.addView(tvCardTitle);

                infoCol.addView(makeSubtleText(
                        ch.errata.getCategoryLabelCn()
                                + (ch.revision.sourceLabel != null && !ch.revision.sourceLabel.isEmpty()
                                ? " · " + ch.revision.sourceLabel : "")));

                if (ch.revision.summary != null && !ch.revision.summary.isEmpty()) {
                    TextView tvSum = makeSubtleText("变更要点：" + ch.revision.summary);
                    tvSum.setTextColor(Color.parseColor("#38BDF8"));
                    infoCol.addView(tvSum);
                }
                itemHeader.addView(infoCol);
                dateCard.addView(itemHeader);

                if (ch.previousRevision != null && ch.previousRevision.descCn != null
                        && !ch.previousRevision.descCn.isEmpty()) {
                    TextView tvBefore = makeSubtleText(
                            "修改前 (v" + ch.previousRevision.versionIndex + " · "
                                    + ch.previousRevision.effectiveDate + ")：" + ch.previousRevision.descCn);
                    tvBefore.setTextColor(Color.parseColor("#94A3B8"));
                    tvBefore.setPadding(0, dp(4), 0, 0);
                    dateCard.addView(tvBefore);
                }

                if (ch.revision.descCn != null && !ch.revision.descCn.isEmpty()) {
                    TextView tvAfter = makeSubtleText(
                            "修改后 (v" + ch.revision.versionIndex + " · "
                                    + ch.revision.effectiveDate + ")：" + ch.revision.descCn);
                    tvAfter.setTextColor(Color.parseColor("#E2E8F0"));
                    tvAfter.setPadding(0, dp(3), 0, 0);
                    dateCard.addView(tvAfter);
                }

                Button detailBtn = makeActionButton("查看该卡历史版本", "#334155");
                detailBtn.setOnClickListener(v -> showErrataHistoryDialog(ch.errata));
                dateCard.addView(makeEqualWeightButtonRow(6, detailBtn));
            }

            layoutContent.addView(dateCard);
        }
    }

    private void showErrataHistoryDialog(OcgCardErrata rec) {
        String curDate = profile.currentTimelineDate;
        OcgCardErrata.Revision active = CardErrataEngine.getActiveRevision(rec, curDate);
        List<OcgCardErrata.Revision> visibleRevs = new ArrayList<>();
        if (rec.revisions != null) {
            for (OcgCardErrata.Revision rev : rec.revisions) {
                if (rev.effectiveDate != null && rev.effectiveDate.compareTo(curDate) <= 0) {
                    visibleRevs.add(rev);
                }
            }
            if (visibleRevs.isEmpty() && !rec.revisions.isEmpty()) {
                visibleRevs.add(rec.revisions.get(0));
            }
        }
        // Descending chronological order (newest revision first)
        java.util.Collections.reverse(visibleRevs);

        StringBuilder sb = new StringBuilder();
        sb.append("日文名：").append(rec.nameJp).append("\n")
                .append("分类：").append(rec.era).append(" · ").append(rec.getCategoryLabelCn()).append("\n")
                .append("当前时间轴：").append(curDate).append("（仅显示截至当前时间点的版本）\n\n");
        for (OcgCardErrata.Revision rev : visibleRevs) {
            boolean isCurrent = active != null && rev.versionIndex == active.versionIndex;
            sb.append(isCurrent ? "▶ [当前生效] " : "• ")
                    .append("v").append(rev.versionIndex).append(" (").append(rev.effectiveDate).append(") ")
                    .append(rev.sourceLabel).append("\n")
                    .append("  变更要点：").append(rev.summary).append("\n")
                    .append("  效果文本：").append(rev.descCn).append("\n\n");
        }
        new AlertDialog.Builder(this)
                .setTitle("官方勘误档案 · " + rec.getDisplayName())
                .setMessage(sb.toString().trim())
                .setPositiveButton("知道了", null)
                .show();
    }

    private void runQuickDuel(final AiOpponent opponent) {
        DeckValidator.ValidationResult val = DeckValidator.validatePlayerDeck(profile, catalog);
        if (!val.valid) {
            new AlertDialog.Builder(this)
                    .setTitle("RPG 卡组未通过校验")
                    .setMessage(android.text.TextUtils.join("\n", val.errors))
                    .setPositiveButton("去组卡", (d, w) -> {
                        selectTabById(TAB_DECK);
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        final RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            Toast.makeText(this, "未注册 YGOMobile 决斗引擎桥接器", Toast.LENGTH_LONG).show();
            return;
        }
        final String curDate = profile.currentTimelineDate;
        final OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, curDate);
        final List<Integer> playerMainSnapshot = new ArrayList<>(profile.activeDeckMain);
        final List<Integer> playerExtraSnapshot = new ArrayList<>(profile.activeDeckExtra);
        final AiDeckGenerator.GeneratedAiDeck aiDeck = AiDeckGenerator.generateDeck(
                catalog, opponent, curDate, new Random());
        final String playerStyle = RpgAiStrategy.resolveStyleForDeck(
                profile.activeDeckAiStyle, playerMainSnapshot, playerExtraSnapshot, activeRule);
        final String aiStyle = (aiDeck.appliedProfile != null && aiDeck.appliedProfile.fillStyle != null)
                ? aiDeck.appliedProfile.fillStyle
                : RpgAiStrategy.inferStyleFromDeck(aiDeck.main, aiDeck.extra, activeRule);

        final AlertDialog waitDlg = new AlertDialog.Builder(this)
                .setTitle("⚡ 真实 ocgcore AI 托管快战中…")
                .setMessage("我方自选卡组 AI：" + RpgAiStrategy.getStyleDisplayName(playerStyle)
                        + "\n对手卡组 AI：" + RpgAiStrategy.getStyleDisplayName(aiStyle))
                .setCancelable(false)
                .show();

        new Thread(() -> {
            Random rng = new Random();
            final RpgAiAutoDuelModels.DuelResult report = bridge.runHeadlessOcgDuel(
                    catalog,
                    "你", playerMainSnapshot, playerExtraSnapshot, playerStyle,
                    opponent.name, aiDeck.main, aiDeck.extra, aiStyle,
                    activeRule, curDate, rng.nextBoolean(), true, rng);
            runOnUiThread(() -> {
                if (waitDlg.isShowing()) waitDlg.dismiss();
                if (report == null) {
                    Toast.makeText(this, "ocgcore 引擎未就绪，请稍后再试", Toast.LENGTH_LONG).show();
                    return;
                }
                DuelRewardEngine.RewardSettlement settlement =
                        DuelRewardEngine.settle(profile, opponent, report.sideAWon, report.isDraw);
                profile.recordDailyBattleOutcome(curDate, report.sideAWon, report.isDraw);
                saveProfileSafe();
                refreshAll();

                StringBuilder sb = new StringBuilder();
                sb.append("引擎：真实 ocgcore + 专属 OCG AI\n")
                        .append("我方 AI 策略：").append(RpgAiStrategy.getStyleDisplayName(report.sideAStyle)).append("\n")
                        .append("对手 AI 策略：").append(RpgAiStrategy.getStyleDisplayName(report.sideBStyle)).append("\n")
                        .append("规则：").append(report.appliedRule != null ? report.appliedRule.name : "").append("\n")
                        .append("结果：").append(settlement.outcomeLabel)
                        .append("（我方 LP ").append(report.sideALp)
                        .append(" vs 对手 LP ").append(report.sideBLp)
                        .append("，共 ").append(report.turns).append(" 回合）\n")
                        .append("获得代币：+").append(settlement.tokensEarned).append("\n")
                        .append("（指定对手对战不计入 Elo，请通过「🎲随机决斗」或「⚡全员快战」更新 Elo）\n");
                sb.append("\n--- 真实 ocgcore 战报摘录 ---\n");
                int limit = Math.min(report.logs.size(), 18);
                for (int i = 0; i < limit; i++) {
                    sb.append(report.logs.get(i)).append("\n");
                }
                showDuelSettlementDialog(
                        "⚡ AI 托管快战 · " + settlement.outcomeLabel,
                        sb.toString().trim(),
                        report.replayFilePath != null ? () -> launchNative3dReplay(report, TAB_AI_DUEL) : null,
                        () -> copyDuelReplayLog(report, playerMainSnapshot, playerExtraSnapshot, aiDeck.main, aiDeck.extra));
            });
        }, "RpgQuickDuelOcg").start();
    }

    private void runBatchQuickDuelAllOpponents(final List<AiOpponent> opponents, final int gamesPerOpponent) {
        if (opponents == null || opponents.isEmpty() || gamesPerOpponent <= 0) return;
        DeckValidator.ValidationResult val = DeckValidator.validatePlayerDeck(profile, catalog);
        if (!val.valid) {
            new AlertDialog.Builder(this)
                    .setTitle("RPG 卡组未通过校验")
                    .setMessage(android.text.TextUtils.join("\n", val.errors))
                    .setPositiveButton("去组卡", (d, w) -> selectTabById(TAB_DECK))
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        final RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            Toast.makeText(this, "未注册 YGOMobile 决斗引擎桥接器", Toast.LENGTH_LONG).show();
            return;
        }
        final String curDate = profile.currentTimelineDate;
        final OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, curDate);
        final List<Integer> playerMainSnapshot = new ArrayList<>(profile.activeDeckMain);
        final List<Integer> playerExtraSnapshot = new ArrayList<>(profile.activeDeckExtra);
        final RpgProfile.PlayerDeckIdentity deckId = profile.resolvePlayerDeckIdentity(
                playerMainSnapshot, playerExtraSnapshot, profile.activeDeckId);
        final String playerStyle = RpgAiStrategy.resolveStyleForDeck(
                profile.activeDeckAiStyle, playerMainSnapshot, playerExtraSnapshot, activeRule);
        final int totalGames = opponents.size() * gamesPerOpponent;
        final java.util.concurrent.atomic.AtomicBoolean stopRequested =
                new java.util.concurrent.atomic.AtomicBoolean(false);

        final TextView progressTv = new TextView(this);
        progressTv.setBackgroundColor(Color.parseColor("#0F172A"));
        progressTv.setTextColor(Color.parseColor("#E2E8F0"));
        progressTv.setTextSize(13f);
        progressTv.setPadding(dp(20), dp(14), dp(20), dp(12));
        progressTv.setText("正在启动真实 ocgcore 批量快战…\n我方 AI 策略："
                + RpgAiStrategy.getStyleDisplayName(playerStyle)
                + "\n进度：0 / " + totalGames + " 局");

        final AlertDialog waitDlg = new AlertDialog.Builder(this)
                .setTitle("⚡ 全员快战 ×" + gamesPerOpponent + " 进行中…")
                .setView(progressTv)
                .setCancelable(false)
                .setNegativeButton("⏹ 提前停止并结算", (d, w) -> stopRequested.set(true))
                .show();

        new Thread(() -> {
            final Random rng = new Random();
            final List<AiOpponent> settledOpps = new ArrayList<>();
            final List<Boolean> settledWins = new ArrayList<>();
            final List<Boolean> settledDraws = new ArrayList<>();
            final int[] oppWins = new int[opponents.size()];
            final int[] oppLosses = new int[opponents.size()];
            final int[] oppDraws = new int[opponents.size()];
            final int[] oppTokensEst = new int[opponents.size()];
            int completed = 0;
            int runningTokens = 0;
            boolean engineMissing = false;

            outer:
            for (int oi = 0; oi < opponents.size(); oi++) {
                final AiOpponent opp = opponents.get(oi);
                final boolean startFirst = rng.nextBoolean();
                for (int g = 0; g < gamesPerOpponent; g++) {
                    if (stopRequested.get()) break outer;
                    final AiDeckGenerator.GeneratedAiDeck aiDeck = AiDeckGenerator.generateDeck(
                            catalog, opp, curDate, rng);
                    final String aiStyle = (aiDeck.appliedProfile != null && aiDeck.appliedProfile.fillStyle != null)
                            ? aiDeck.appliedProfile.fillStyle
                            : RpgAiStrategy.inferStyleFromDeck(aiDeck.main, aiDeck.extra, activeRule);
                    final boolean sideAGoesFirst = (g % 2 == 0) == startFirst;

                    final RpgAiAutoDuelModels.DuelResult report = bridge.runHeadlessOcgDuel(
                            catalog,
                            "你", playerMainSnapshot, playerExtraSnapshot, playerStyle,
                            opp.name, aiDeck.main, aiDeck.extra, aiStyle,
                            activeRule, curDate, sideAGoesFirst, false, rng);
                    if (report == null) {
                        engineMissing = true;
                        break outer;
                    }
                    settledOpps.add(opp);
                    settledWins.add(report.sideAWon);
                    settledDraws.add(report.isDraw);
                    int reward;
                    if (report.isDraw) {
                        oppDraws[oi]++;
                        reward = opp.getDrawRewardTokens(curDate);
                    } else if (report.sideAWon) {
                        oppWins[oi]++;
                        reward = opp.getWinRewardTokens(curDate);
                    } else {
                        oppLosses[oi]++;
                        reward = opp.getLossRewardTokens(curDate);
                    }
                    oppTokensEst[oi] += reward;
                    runningTokens += reward;
                    completed++;

                    final int doneCount = completed;
                    final int tokSoFar = runningTokens;
                    final String curOppName = opp.name;
                    final int curGameNum = g + 1;
                    runOnUiThread(() -> {
                        if (waitDlg.isShowing()) {
                            progressTv.setText("我方 AI 策略：" + RpgAiStrategy.getStyleDisplayName(playerStyle)
                                    + "\n当前对手：" + curOppName + "（第 " + curGameNum + "/" + gamesPerOpponent + " 局）"
                                    + "\n总进度：" + doneCount + " / " + totalGames + " 局"
                                    + "\n已累计奖金：+" + tokSoFar + " 代币");
                        }
                    });
                }
            }

            final boolean missingEngineFinal = engineMissing;
            final boolean stoppedEarly = stopRequested.get();
            runOnUiThread(() -> {
                if (waitDlg.isShowing()) waitDlg.dismiss();
                if (missingEngineFinal && settledOpps.isEmpty()) {
                    Toast.makeText(this, "ocgcore 引擎未就绪，请稍后再试", Toast.LENGTH_LONG).show();
                    return;
                }
                final String eloDate = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolveEloAnchorDate(curDate);
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple beforeDeckCal =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(deckId.key, eloDate);
                int totalEarned = 0;
                int totalW = 0;
                int totalL = 0;
                int totalD = 0;
                for (int i = 0; i < settledOpps.size(); i++) {
                    AiOpponent sOpp = settledOpps.get(i);
                    boolean w = settledWins.get(i);
                    boolean d = settledDraws.get(i);
                    DuelRewardEngine.RewardSettlement st =
                            DuelRewardEngine.settle(profile, sOpp, w, d);
                    profile.recordDailyBattleOutcome(curDate, w, d);
                    profile.recordPlayerDeckEloMatch(eloDate, deckId.key, deckId.displayName, sOpp.id, w, d);
                    totalEarned += st.tokensEarned;
                    if (d) totalD++;
                    else if (w) totalW++;
                    else totalL++;
                }
                if (!settledOpps.isEmpty()) {
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(eloDate, profile);
                }
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple afterDeckCal =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(deckId.key, eloDate);
                int[] rankInfo = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getUnifiedRank(deckId.key, eloDate);
                saveProfileSafe();
                refreshAll();

                int totalPlayed = settledOpps.size();
                RpgDiagLog.log("BatchDuel", "done date=" + curDate + " eloDate=" + eloDate
                        + " opponents=" + opponents.size()
                        + " played=" + totalPlayed + " W=" + totalW + " L=" + totalL + " D=" + totalD
                        + " earned=" + totalEarned + " stoppedEarly=" + stoppedEarly
                        + " deckKey=" + deckId.key
                        + (afterDeckCal != null ? (" elo=" + afterDeckCal.benchmarkElo + "[" + afterDeckCal.getTierLabel() + "]") : "")
                        + (rankInfo != null ? (" rank=" + rankInfo[0] + "/" + rankInfo[1]) : "")
                        + " deck=" + deckSummary(playerMainSnapshot, playerExtraSnapshot));
                double wr = totalPlayed > 0 ? (100.0 * totalW / totalPlayed) : 0.0;
                StringBuilder sb = new StringBuilder();
                sb.append("出战牌组：").append(deckId.displayName).append("\n");
                sb.append("我方 AI 策略：").append(RpgAiStrategy.getStyleDisplayName(playerStyle)).append("\n");
                sb.append(String.format(Locale.US, "本轮战绩：%d 胜 %d 负 %d 平 / 共 %d 局（胜率 %.1f%%）\n",
                        totalW, totalL, totalD, totalPlayed, wr));
                sb.append("共领取奖金：+").append(totalEarned).append(" 代币\n");
                sb.append("当前代币余额：").append(profile.tokens).append("\n");
                if (afterDeckCal != null) {
                    String deltaStr = "";
                    if (beforeDeckCal != null) {
                        int diff = afterDeckCal.benchmarkElo - beforeDeckCal.benchmarkElo;
                        if (diff > 0) deltaStr = " (+" + diff + ")";
                        else if (diff < 0) deltaStr = " (" + diff + ")";
                    }
                    String rankStr = rankInfo != null ? (" · 排名 #" + rankInfo[0] + "/" + rankInfo[1]) : "";
                    String bindNote = !eloDate.equals(curDate)
                            ? ("• 当前日期无新卡/规则/勘误/限表变更，已同步更新绑定节点 " + eloDate + " 的全员 Elo、段位与奖金！\n")
                            : "• 已按当日历史+本轮对局重算全员 Elo、段位、奖金并重新排序 AI 对手！\n";
                    sb.append("\n🏅 Elo 重算结果：\n")
                            .append("• 牌组「").append(deckId.displayName).append("」：Elo ")
                            .append(afterDeckCal.benchmarkElo).append(deltaStr)
                            .append(" [").append(afterDeckCal.getTierLabel()).append("级]").append(rankStr).append("\n")
                            .append(bindNote);
                }
                sb.append("\n--- 各对手明细 ---\n");
                for (int oi = 0; oi < opponents.size(); oi++) {
                    int played = oppWins[oi] + oppLosses[oi] + oppDraws[oi];
                    if (played == 0) continue;
                    String drawTxt = oppDraws[oi] > 0 ? (" " + oppDraws[oi] + "平") : "";
                    sb.append("• ").append(opponents.get(oi).name)
                            .append("：").append(oppWins[oi]).append("胜 ")
                            .append(oppLosses[oi]).append("负").append(drawTxt)
                            .append("（+").append(oppTokensEst[oi]).append(" 代币）\n");
                }

                ScrollView sv = new ScrollView(this);
                sv.setBackgroundColor(Color.parseColor("#0F172A"));
                TextView resTv = new TextView(this);
                resTv.setText(sb.toString().trim());
                resTv.setTextColor(Color.parseColor("#E2E8F0"));
                resTv.setTextSize(13f);
                resTv.setLineSpacing(dp(2), 1.15f);
                resTv.setPadding(dp(18), dp(14), dp(18), dp(10));
                sv.addView(resTv);

                new AlertDialog.Builder(this)
                        .setTitle(stoppedEarly
                                ? ("⚡ 全员快战（已提前结算 · +" + totalEarned + " 代币）")
                                : ("⚡ 全员快战 ×" + gamesPerOpponent + " 完赛 · +" + totalEarned + " 代币"))
                        .setView(sv)
                        .setPositiveButton("✔ 收下全部奖金", null)
                        .show();
            });
        }, "RpgBatchQuickDuelAll").start();
    }

    /**
     * Runs a real in-process ocgcore full round-robin among all active AI opponents on
     * {@code curDate} (fixed 16 games per pair: 8 first + 8 second) and updates Elo, tiers,
     * sort order, bounties, and Elo trend chart directly without requiring extra mode-selection steps.
     */
    private void runAiRoundRobinEloRecalibration(final List<AiOpponent> opponents,
                                                 final String curDate,
                                                 final int gamesPerPair) {
        if (opponents == null || opponents.size() < 2) {
            Toast.makeText(this, "当前时间点活跃 AI 不足 2 位，无法进行循环对战", Toast.LENGTH_SHORT).show();
            return;
        }
        final RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            Toast.makeText(this, "未注册 YGOMobile 决斗引擎桥接器", Toast.LENGTH_LONG).show();
            return;
        }
        final OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, curDate);
        final Map<String, cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple> beforeMap = new HashMap<>();
        for (AiOpponent opp : opponents) {
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple oldCal =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(opp.id, curDate);
            if (oldCal != null) {
                beforeMap.put(opp.id, oldCal);
            }
        }

        final List<RoundRobinLeagueEngine.Participant> participants =
                RoundRobinLeagueEngine.buildParticipants(
                        catalog, curDate, activeRule,
                        java.util.Collections.<RoundRobinLeagueEngine.PlayerDeckEntry>emptyList(),
                        new Random());
        if (participants.size() < 2) {
            Toast.makeText(this, "活跃 AI 不足 2 位，无法开始循环重算", Toast.LENGTH_SHORT).show();
            return;
        }

        final int totalPairs = participants.size() * (participants.size() - 1) / 2;
        final int totalGames = totalPairs * gamesPerPair;
        final AtomicBoolean cancelFlag = new AtomicBoolean(false);
        final long startMs = System.currentTimeMillis();

        RpgDiagLog.log("ELO_RECALC", "start date=" + curDate + " rule=" + (activeRule != null ? activeRule.id : "null")
                + " participants=" + participants.size() + " pairs=" + totalPairs
                + " gpp=" + gamesPerPair + " totalGames=" + totalGames);

        LinearLayout dlgBody = new LinearLayout(this);
        dlgBody.setOrientation(LinearLayout.VERTICAL);
        dlgBody.setBackgroundColor(Color.parseColor("#0F172A"));
        dlgBody.setPadding(dp(20), dp(14), dp(20), dp(12));

        final ProgressBar progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(Math.max(1, totalGames));
        progressBar.setProgress(0);
        dlgBody.addView(progressBar);

        final TextView tvStatus = makeSubtleText(String.format(Locale.US,
                "日期：%s · 规则：%s\n共 %d 位 AI · %d 组对阵 × %d 局 = %d 局\n正在启动真实 ocgcore 引擎…",
                curDate, activeRule != null ? activeRule.name : "",
                participants.size(), totalPairs, gamesPerPair, totalGames));
        tvStatus.setTextColor(Color.parseColor("#E2E8F0"));
        tvStatus.setPadding(0, dp(10), 0, 0);
        dlgBody.addView(tvStatus);

        final AlertDialog progDlg = new AlertDialog.Builder(this)
                .setTitle("🔄 全员 AI 循环重算 Elo 进行中…")
                .setView(dlgBody)
                .setCancelable(false)
                .setNegativeButton("⏹ 停止", (d, w) -> cancelFlag.set(true))
                .show();

        new Thread(() -> {
            try {
                RoundRobinLeagueEngine.ProgressListener listener = (doneGames, totGames, donePairs, totPairs, label) -> {
                    final long sec = (System.currentTimeMillis() - startMs) / 1000L;
                    runOnUiThread(() -> {
                        if (progDlg.isShowing()) {
                            progressBar.setProgress(doneGames);
                            int pct = totGames > 0 ? (doneGames * 100 / totGames) : 0;
                            tvStatus.setText(String.format(Locale.US,
                                    "进度：%d / %d 局（%d%%）· 第 %d / %d 组 · 已耗时 %ds\n当前对阵：%s",
                                    doneGames, totGames, pct,
                                    Math.min(donePairs + 1, totPairs), totPairs, sec, label));
                        }
                    });
                };

                final RoundRobinLeagueEngine.LeagueResult result = RoundRobinLeagueEngine.runRoundRobin(
                        catalog, bridge, participants, activeRule, curDate,
                        gamesPerPair, listener, cancelFlag, new Random());

                runOnUiThread(() -> {
                    if (progDlg.isShowing()) progDlg.dismiss();
                    if (result == null || result.completedGames <= 0) {
                        RpgDiagLog.log("ELO_RECALC", "cancelled with 0 games date=" + curDate);
                        Toast.makeText(this, "已取消重算 Elo", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (result.cancelled) {
                        RpgDiagLog.log("ELO_RECALC", "stoppedEarly date=" + curDate
                                + " completed=" + result.completedGames + "/" + result.totalGames);
                        new AlertDialog.Builder(this)
                                .setTitle("⏹ 循环赛已提前停止")
                                .setMessage(String.format(Locale.US,
                                        "已完成 %d / %d 局（耗时 %.1fs）。\n是否仍按已完赛对局计算并更新 %s 的 Elo、段位、奖金与趋势图？",
                                        result.completedGames, result.totalGames,
                                        result.elapsedMs / 1000.0, curDate))
                                .setPositiveButton("✔ 应用当前结果", (d, w) ->
                                        applyAndShowRecalculatedElo(curDate, result, beforeMap))
                                .setNegativeButton("放弃本次重算", null)
                                .show();
                    } else {
                        applyAndShowRecalculatedElo(curDate, result, beforeMap);
                    }
                });
            } catch (Exception ex) {
                RpgDiagLog.log("ELO_RECALC", "error date=" + curDate + " msg=" + ex.getMessage());
                runOnUiThread(() -> {
                    if (progDlg.isShowing()) progDlg.dismiss();
                    Toast.makeText(this, "重算 Elo 失败：" + ex.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }, "RpgAiEloRecalibrate").start();
    }

    private void applyAndShowRecalculatedElo(
            final String curDate,
            final RoundRobinLeagueEngine.LeagueResult result,
            final Map<String, cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple> beforeMap) {
        final String eloDate = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolveEloAnchorDate(curDate);
        final boolean isBound = !eloDate.equals(curDate);
        Map<String, RpgProfile.CustomEloEntry> customEntries =
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.applyLeagueResult(eloDate, result);
        if (customEntries.isEmpty()) {
            Toast.makeText(this, "未生成有效 Elo 数据", Toast.LENGTH_SHORT).show();
            return;
        }
        // Reset player-deck & random-round AI Elo history on canonical eloDate so pure-AI round-robin becomes the clean new baseline
        boolean resetPlayerHistory = profile.clearPlayerEloHistoryForDate(eloDate)
                | profile.clearDailyAiRandomMatchesForDate(eloDate);
        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.removeDailyLiveSnapshot(eloDate);
        Map<String, int[]> aiPairMatrix =
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.extractAiPairMatrixFromLeague(result);
        profile.putCustomEloSnapshot(eloDate, customEntries);
        profile.putCustomAiPairMatrix(eloDate, aiPairMatrix);
        saveProfileSafe();
        refreshAll();

        // Build detailed ranking summary (sorted by recalculated Elo desc)
        List<RoundRobinLeagueEngine.Participant> sorted = new ArrayList<>();
        for (RoundRobinLeagueEngine.Participant p : result.standings) {
            if (p != null && !p.isPlayer) sorted.add(p);
        }
        java.util.Collections.sort(sorted, (a, b) -> Integer.compare(b.eloRating, a.eloRating));

        StringBuilder logSummary = new StringBuilder();
        StringBuilder sb = new StringBuilder();
        String nodeLabel = isBound ? (curDate + "（绑定节点 " + eloDate + "）") : eloDate;
        sb.append(String.format(Locale.US,
                "时间节点：%s · 完成 %d / %d 局（每对 %d 局 · 耗时 %.1fs）\n",
                nodeLabel, result.completedGames, result.totalGames, result.gamesPerPair, result.elapsedMs / 1000.0));
        if (resetPlayerHistory) {
            sb.append("已重置该环境节点玩家 Elo 历史对局，并按纯 AI 循环赛同步重算：AI 列表排序、段位、Elo 分数、胜平负奖金与 Elo 趋势图！\n\n");
        } else {
            sb.append("已同步更新：AI 列表排序、段位、Elo 分数、胜平负奖金与 Elo 趋势图！\n\n");
        }

        for (int i = 0; i < sorted.size(); i++) {
            RoundRobinLeagueEngine.Participant p = sorted.get(i);
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple afterCal =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(p.id, eloDate);
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple beforeCal = beforeMap.get(p.id);

            String tierNow = afterCal != null ? afterCal.getTierLabel() : p.getTierLabel();
            String tierText = (beforeCal != null && !beforeCal.getTierLabel().equals(tierNow))
                    ? (beforeCal.getTierLabel() + "→" + tierNow)
                    : tierNow;
            String eloDelta = "";
            if (beforeCal != null) {
                int diff = p.eloRating - beforeCal.benchmarkElo;
                if (diff > 0) eloDelta = " (+" + diff + ")";
                else if (diff < 0) eloDelta = " (" + diff + ")";
            }
            int winBounty = afterCal != null ? afterCal.win : 0;
            String bountyDelta = "";
            if (beforeCal != null && afterCal != null) {
                int bDiff = afterCal.win - beforeCal.win;
                if (bDiff > 0) bountyDelta = " (+" + bDiff + ")";
                else if (bDiff < 0) bountyDelta = " (" + bDiff + ")";
            }
            sb.append(String.format(Locale.US,
                    "#%d [%s级] %s\n    Elo %d%s · 胜率 %.1f%%（%d胜%d负%s）· 胜奖 %d%s\n",
                    i + 1, tierText, p.name,
                    p.eloRating, eloDelta, p.getWinRatePercent(),
                    p.wins, p.losses, p.draws > 0 ? (p.draws + "平") : "",
                    winBounty, bountyDelta));
            if (i < 5) {
                if (logSummary.length() > 0) logSummary.append(',');
                logSummary.append(p.id).append(':').append(p.eloRating).append('[').append(tierNow).append(']');
            }
        }

        RpgDiagLog.log("ELO_RECALC", "applied date=" + curDate + " eloDate=" + eloDate
                + " games=" + result.completedGames
                + " elapsedMs=" + result.elapsedMs
                + " resetPlayerHistory=" + resetPlayerHistory
                + " aiPairs=" + aiPairMatrix.size()
                + " top=[" + logSummary + "]");

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.parseColor("#0F172A"));
        TextView resTv = new TextView(this);
        resTv.setText(sb.toString().trim());
        resTv.setTextColor(Color.parseColor("#E2E8F0"));
        resTv.setTextSize(12.5f);
        resTv.setLineSpacing(dp(2), 1.15f);
        resTv.setPadding(dp(16), dp(14), dp(16), dp(10));
        sv.addView(resTv);

        new AlertDialog.Builder(this)
                .setTitle("🏆 Elo 与段位重算完成（" + eloDate + "）")
                .setView(sv)
                .setNeutralButton("📈 查看 Elo 趋势图", (d, w) ->
                        RpgAiEloTrendDialog.show(this, catalog, curDate))
                .setPositiveButton("✔ 完成", null)
                .show();
    }

    /**
     * Unified post-duel settlement dialog with a fixed-height scrollable summary body and a
     * guaranteed single horizontal button row (回放 | 日志 | 完成) — never stacks vertically or
     * requires scrolling to reach the buttons. Tapping「日志」copies without dismissing the dialog.
     */
    private void showDuelSettlementDialog(String title,
                                          String bodyText,
                                          final Runnable onReplay,
                                          final Runnable onCopyLog) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0F172A"));
        root.setPadding(dp(14), dp(12), dp(14), dp(12));

        ScrollView scroll = new ScrollView(this);
        int maxBodyHeight = (bodyText != null && bodyText.length() > 180)
                ? dp(240)
                : LinearLayout.LayoutParams.WRAP_CONTENT;
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, maxBodyHeight);
        scroll.setLayoutParams(slp);

        TextView tvBody = new TextView(this);
        tvBody.setText(bodyText != null ? bodyText : "");
        tvBody.setTextColor(Color.parseColor("#E2E8F0"));
        tvBody.setTextSize(12.5f);
        tvBody.setLineSpacing(dp(2), 1.0f);
        tvBody.setPadding(dp(2), dp(2), dp(2), dp(4));
        scroll.addView(tvBody);
        root.addView(scroll);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(root)
                .create();

        Button btnReplay = null;
        if (onReplay != null) {
            btnReplay = makeActionButton("回放", "#0284C7");
            btnReplay.setOnClickListener(v -> {
                dlg.dismiss();
                onReplay.run();
            });
        }
        Button btnCopy = null;
        if (onCopyLog != null) {
            btnCopy = makeActionButton("日志", "#475569");
            btnCopy.setOnClickListener(v -> onCopyLog.run());
        }
        Button btnDone = makeActionButton("完成", "#059669");
        btnDone.setOnClickListener(v -> dlg.dismiss());

        root.addView(makeEqualWeightButtonRow(12, btnReplay, btnCopy, btnDone));
        dlg.show();
    }

    private static final class AiRoundMatchSummary {
        final AiOpponent sideA;
        final AiOpponent sideB;
        final boolean isBonusMatch;
        final boolean sideAWon;
        final boolean isDraw;
        final int sideALp;
        final int sideBLp;
        final int turns;

        AiRoundMatchSummary(AiOpponent sideA,
                            AiOpponent sideB,
                            boolean isBonusMatch,
                            boolean sideAWon,
                            boolean isDraw,
                            int sideALp,
                            int sideBLp,
                            int turns) {
            this.sideA = sideA;
            this.sideB = sideB;
            this.isBonusMatch = isBonusMatch;
            this.sideAWon = sideAWon;
            this.isDraw = isDraw;
            this.sideALp = sideALp;
            this.sideBLp = sideBLp;
            this.turns = turns;
        }
    }

    /**
     * After a player finishes a Random Duel, pairs all remaining active AI opponents with non-player
     * AI opponents via the exact same 50% Elo + 50% Rank random method, simulates their quick duels
     * via headless ocgcore, folds all results into global Bradley-Terry Elo / Fisher-Jenks tiers /
     * token bounties, re-sorts the AI list, and displays the full reveal + round report dialog.
     */
    private void runRandomDuelConcurrentAiRound(final RpgSessionManager.RandomDuelReveal initialReveal,
                                                final DuelRewardEngine.RewardSettlement settlement,
                                                final Runnable onReplay,
                                                final Runnable onCopyLog) {
        final RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        final String curDate = initialReveal.timelineDate != null
                ? initialReveal.timelineDate : profile.currentTimelineDate;
        final String eloDate = initialReveal.eloDate != null
                ? initialReveal.eloDate
                : cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolveEloAnchorDate(curDate);

        final List<AiOpponent> activeOpps = TimelineEngine.getAvailableOpponents(
                AiDeckGenerator.getDemoOpponents(), curDate);
        if (bridge == null || catalog == null || activeOpps.size() < 2) {
            List<cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RankedRating> board =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getDailyLeaderboard(eloDate);
            showRandomDuelSettlementDialog(initialReveal, settlement, null, board, onReplay, onCopyLog);
            return;
        }

        final Random rng = new Random();
        final List<cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.AiPairing> pairings =
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.pairRandomAiConcurrentRound(
                        activeOpps, initialReveal.opponentId, eloDate, rng);
        if (pairings.isEmpty()) {
            List<cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RankedRating> board =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getDailyLeaderboard(eloDate);
            showRandomDuelSettlementDialog(initialReveal, settlement, null, board, onReplay, onCopyLog);
            return;
        }

        final OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, curDate);
        final TextView progressTv = new TextView(this);
        progressTv.setBackgroundColor(Color.parseColor("#0F172A"));
        progressTv.setTextColor(Color.parseColor("#E2E8F0"));
        progressTv.setTextSize(12.5f);
        progressTv.setPadding(dp(18), dp(14), dp(18), dp(14));
        progressTv.setText("正在进行本轮其他 AI 同步随机对决（0 / " + pairings.size() + "）…\n稍后将一并重算全员 Elo、段位与奖金并重新排序");

        final AlertDialog progressDlg = new AlertDialog.Builder(this)
                .setTitle("🎲 本轮 AI 同步快战结算中")
                .setView(progressTv)
                .setCancelable(false)
                .show();

        new Thread(() -> {
            final List<AiRoundMatchSummary> completedMatches = new ArrayList<>(pairings.size());
            for (int i = 0; i < pairings.size(); i++) {
                final cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.AiPairing pair = pairings.get(i);
                final int idx = i;
                runOnUiThread(() -> {
                    if (!isFinishing() && progressDlg.isShowing()) {
                        progressTv.setText("正在进行本轮 AI 同步随机对决（" + (idx + 1) + " / " + pairings.size() + "）…\n"
                                + "当前对阵：" + pair.sideA.name + " vs " + pair.sideB.name);
                    }
                });

                AiDeckGenerator.GeneratedAiDeck deckA = AiDeckGenerator.generateDeck(catalog, pair.sideA, curDate, rng);
                AiDeckGenerator.GeneratedAiDeck deckB = AiDeckGenerator.generateDeck(catalog, pair.sideB, curDate, rng);
                String styleA = (deckA.appliedProfile != null && deckA.appliedProfile.fillStyle != null)
                        ? deckA.appliedProfile.fillStyle
                        : RpgAiStrategy.inferStyleFromDeck(deckA.main, deckA.extra, activeRule);
                String styleB = (deckB.appliedProfile != null && deckB.appliedProfile.fillStyle != null)
                        ? deckB.appliedProfile.fillStyle
                        : RpgAiStrategy.inferStyleFromDeck(deckB.main, deckB.extra, activeRule);

                RpgAiAutoDuelModels.DuelResult res = bridge.runHeadlessOcgDuel(
                        catalog,
                        pair.sideA.name, deckA.main, deckA.extra, styleA,
                        pair.sideB.name, deckB.main, deckB.extra, styleB,
                        activeRule, curDate, rng.nextBoolean(), false, rng);
                if (res != null) {
                    completedMatches.add(new AiRoundMatchSummary(
                            pair.sideA, pair.sideB, pair.isBonusMatch,
                            res.sideAWon, res.isDraw, res.sideALp, res.sideBLp, res.turns));
                }
            }

            runOnUiThread(() -> {
                if (progressDlg.isShowing()) {
                    try {
                        progressDlg.dismiss();
                    } catch (Exception ignored) {
                    }
                }
                if (isFinishing()) return;

                if (!completedMatches.isEmpty()) {
                    StringBuilder logPairs = new StringBuilder();
                    for (int i = 0; i < completedMatches.size(); i++) {
                        AiRoundMatchSummary m = completedMatches.get(i);
                        profile.recordDailyAiRandomMatch(eloDate, m.sideA.id, m.sideB.id, m.sideAWon, m.isDraw);
                        if (i > 0) logPairs.append(';');
                        logPairs.append(m.sideA.id).append("vs").append(m.sideB.id)
                                .append('=').append(m.isDraw ? "D" : (m.sideAWon ? "A" : "B"));
                    }
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(eloDate, profile);
                    saveProfileSafe();
                    refreshAll();
                    RpgDiagLog.log("RANDOM_ROUND", "date=" + curDate + " eloDate=" + eloDate
                            + " aiMatches=" + completedMatches.size() + " results=[" + logPairs + "]");
                }

                // Refresh final after-round Elo/tier/rank for both player deck and matched opponent
                String pKey = initialReveal.playerDeckKey;
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple finalPlayerCal =
                        pKey != null ? cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(pKey, eloDate) : null;
                int[] finalPlayerRank =
                        pKey != null ? cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getUnifiedRank(pKey, eloDate) : null;
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple finalOppCal =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(initialReveal.opponentId, eloDate);
                int[] finalOppRank =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getUnifiedRank(initialReveal.opponentId, eloDate);
                int finalTotal = finalPlayerRank != null ? finalPlayerRank[1]
                        : (finalOppRank != null ? finalOppRank[1] : initialReveal.totalRanked);

                RpgSessionManager.RandomDuelReveal finalReveal = initialReveal.withUpdatedAfterRatings(
                        finalPlayerCal != null ? finalPlayerCal.benchmarkElo : initialReveal.playerAfterElo,
                        finalPlayerCal != null ? finalPlayerCal.getTierLabel() : initialReveal.playerAfterTier,
                        finalPlayerRank != null ? Integer.valueOf(finalPlayerRank[0]) : initialReveal.playerAfterRank,
                        finalOppCal != null ? finalOppCal.benchmarkElo : initialReveal.oppAfterElo,
                        finalOppCal != null ? finalOppCal.getTierLabel() : initialReveal.oppAfterTier,
                        finalOppRank != null ? Integer.valueOf(finalOppRank[0]) : initialReveal.oppAfterRank,
                        finalTotal);

                List<cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RankedRating> finalBoard =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getDailyLeaderboard(eloDate);

                showRandomDuelSettlementDialog(finalReveal, settlement, completedMatches, finalBoard, onReplay, onCopyLog);
            });
        }, "RpgRandomAiRound").start();
    }

    /**
     * Post-duel reveal dialog for anonymous Random Matched Duels: unveils the hidden opponent's
     * real avatar, name, title and era deck, side-by-side Elo/tier/rank changes for both sides,
     * plus the concurrent AI-vs-AI round pairings, match outcomes, and updated full-league standings.
     */
    private void showRandomDuelSettlementDialog(
            RpgSessionManager.RandomDuelReveal reveal,
            DuelRewardEngine.RewardSettlement settlement,
            List<AiRoundMatchSummary> aiRoundMatches,
            List<cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RankedRating> updatedLeaderboard,
            final Runnable onReplay,
            final Runnable onCopyLog) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0F172A"));
        root.setPadding(dp(14), dp(12), dp(14), dp(12));

        boolean hasRoundReport = (aiRoundMatches != null && !aiRoundMatches.isEmpty())
                || (updatedLeaderboard != null && !updatedLeaderboard.isEmpty());
        ScrollView scroll = new ScrollView(this);
        int maxScrollH = Math.max(dp(320), (int) (getResources().getDisplayMetrics().heightPixels * 0.60f));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                hasRoundReport ? maxScrollH : LinearLayout.LayoutParams.WRAP_CONTENT);
        scroll.setLayoutParams(slp);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        // 1. Opponent Identity Reveal Card
        LinearLayout revealCard = new LinearLayout(this);
        revealCard.setOrientation(LinearLayout.HORIZONTAL);
        revealCard.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable rcBg = new GradientDrawable();
        rcBg.setColor(Color.parseColor("#1E293B"));
        rcBg.setCornerRadius(dp(10));
        rcBg.setStroke(dp(1), Color.parseColor(reveal.isDraw ? "#64748B" : (reveal.playerWon ? "#10B981" : "#F43F5E")));
        revealCard.setBackground(rcBg);
        revealCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams rcLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rcLp.bottomMargin = dp(10);
        revealCard.setLayoutParams(rcLp);

        ImageView avatarView = new ImageView(this);
        avatarView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(64), dp(64));
        avLp.setMarginEnd(dp(12));
        avatarView.setLayoutParams(avLp);
        GradientDrawable avBg = new GradientDrawable();
        avBg.setColor(Color.parseColor("#0F172A"));
        avBg.setCornerRadius(dp(8));
        avBg.setStroke(dp(1), Color.parseColor("#475569"));
        avatarView.setBackground(avBg);
        avatarView.setPadding(dp(1), dp(1), dp(1), dp(1));
        RpgCardArtLoader.loadOpponentAvatarInto(this, avatarView, reveal.opponentId);
        revealCard.addView(avatarView);

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView revealTag = new TextView(this);
        revealTag.setText("🎭 神秘对手真身揭晓");
        revealTag.setTextColor(Color.parseColor("#FDA4AF"));
        revealTag.setTextSize(11f);
        revealTag.setTypeface(null, Typeface.BOLD);
        infoCol.addView(revealTag);

        TextView oppNameTv = new TextView(this);
        String nameLine = (reveal.opponentName != null ? reveal.opponentName : reveal.opponentId);
        oppNameTv.setText(nameLine);
        oppNameTv.setTextColor(Color.parseColor("#F8FAFC"));
        oppNameTv.setTextSize(16f);
        oppNameTv.setTypeface(null, Typeface.BOLD);
        infoCol.addView(oppNameTv);

        if (reveal.opponentTitle != null && !reveal.opponentTitle.isEmpty()) {
            TextView oppTitleTv = new TextView(this);
            oppTitleTv.setText(reveal.opponentTitle);
            oppTitleTv.setTextColor(Color.parseColor("#94A3B8"));
            oppTitleTv.setTextSize(11.5f);
            infoCol.addView(oppTitleTv);
        }

        if (reveal.opponentDeckName != null && !reveal.opponentDeckName.isEmpty()) {
            TextView oppDeckTv = new TextView(this);
            oppDeckTv.setText("使用卡组：" + reveal.opponentDeckName);
            oppDeckTv.setTextColor(Color.parseColor("#CBD5E1"));
            oppDeckTv.setTextSize(11.5f);
            infoCol.addView(oppDeckTv);
        }

        TextView rewardTv = new TextView(this);
        rewardTv.setText("获得代币：+" + settlement.tokensEarned + "  ·  余额 " + profile.tokens);
        rewardTv.setTextColor(Color.parseColor("#FBBF24"));
        rewardTv.setTextSize(11.5f);
        rewardTv.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams rwLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rwLp.topMargin = dp(3);
        rewardTv.setLayoutParams(rwLp);
        infoCol.addView(rewardTv);

        revealCard.addView(infoCol);
        content.addView(revealCard);

        // 2. Both Sides' Elo & Tier Changes
        TextView sectionTitle = new TextView(this);
        sectionTitle.setText("📊 本局双方 Elo 与段位变化");
        sectionTitle.setTextColor(Color.parseColor("#93C5FD"));
        sectionTitle.setTextSize(12.5f);
        sectionTitle.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stLp.bottomMargin = dp(6);
        sectionTitle.setLayoutParams(stLp);
        content.addView(sectionTitle);

        content.addView(buildRandomDuelRatingChangeCard(
                "⭐ 我方牌组",
                reveal.playerDeckName != null ? reveal.playerDeckName : "当前卡组",
                "#10B981",
                reveal.playerBeforeElo,
                reveal.playerAfterElo,
                reveal.playerBeforeTier,
                reveal.playerAfterTier,
                reveal.playerBeforeRank,
                reveal.playerAfterRank,
                reveal.totalRanked));

        content.addView(buildRandomDuelRatingChangeCard(
                "⚔️ 对手 AI",
                nameLine,
                "#F43F5E",
                reveal.oppBeforeElo,
                reveal.oppAfterElo,
                reveal.oppBeforeTier,
                reveal.oppAfterTier,
                reveal.oppBeforeRank,
                reveal.oppAfterRank,
                reveal.totalRanked));

        // 3. Concurrent AI-vs-AI Random Round Pairings & Results
        if (aiRoundMatches != null && !aiRoundMatches.isEmpty()) {
            TextView aiRoundTitle = new TextView(this);
            aiRoundTitle.setText("⚔️ 同轮 AI 随机分组与快战结果（" + aiRoundMatches.size() + " 场）");
            aiRoundTitle.setTextColor(Color.parseColor("#FCD34D"));
            aiRoundTitle.setTextSize(12.5f);
            aiRoundTitle.setTypeface(null, Typeface.BOLD);
            LinearLayout.LayoutParams artLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            artLp.topMargin = dp(6);
            artLp.bottomMargin = dp(6);
            aiRoundTitle.setLayoutParams(artLp);
            content.addView(aiRoundTitle);

            LinearLayout matchesBox = new LinearLayout(this);
            matchesBox.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable mbBg = new GradientDrawable();
            mbBg.setColor(Color.parseColor("#131E33"));
            mbBg.setCornerRadius(dp(8));
            mbBg.setStroke(dp(1), Color.parseColor("#334155"));
            matchesBox.setBackground(mbBg);
            matchesBox.setPadding(dp(8), dp(6), dp(8), dp(6));
            LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            mbLp.bottomMargin = dp(10);
            matchesBox.setLayoutParams(mbLp);

            for (int i = 0; i < aiRoundMatches.size(); i++) {
                AiRoundMatchSummary m = aiRoundMatches.get(i);
                if (i > 0) {
                    View div = new View(this);
                    div.setBackgroundColor(Color.parseColor("#1E293B"));
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, 1);
                    dlp.topMargin = dp(5);
                    dlp.bottomMargin = dp(5);
                    div.setLayoutParams(dlp);
                    matchesBox.addView(div);
                }
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.VERTICAL);

                LinearLayout pairTop = new LinearLayout(this);
                pairTop.setOrientation(LinearLayout.HORIZONTAL);
                pairTop.setGravity(Gravity.CENTER_VERTICAL);

                TextView grpTag = new TextView(this);
                grpTag.setText(m.isBonusMatch ? ("补赛") : ("#" + (i + 1)));
                grpTag.setTextColor(Color.parseColor(m.isBonusMatch ? "#FBBF24" : "#94A3B8"));
                grpTag.setTextSize(10.5f);
                grpTag.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                grpTag.setMinWidth(dp(26));
                pairTop.addView(grpTag);

                TextView vsTv = new TextView(this);
                String nameA = m.sideA != null ? m.sideA.name : "?";
                String nameB = m.sideB != null ? m.sideB.name : "?";
                vsTv.setText(nameA + "  vs  " + nameB);
                vsTv.setTextColor(Color.parseColor("#F1F5F9"));
                vsTv.setTextSize(11.5f);
                vsTv.setTypeface(null, Typeface.BOLD);
                vsTv.setSingleLine(true);
                vsTv.setEllipsize(TextUtils.TruncateAt.END);
                vsTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                pairTop.addView(vsTv);
                row.addView(pairTop);

                LinearLayout resRow = new LinearLayout(this);
                resRow.setOrientation(LinearLayout.HORIZONTAL);
                resRow.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams rrlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rrlp.topMargin = dp(2);
                rrlp.setMarginStart(dp(26));
                resRow.setLayoutParams(rrlp);

                TextView winTv = new TextView(this);
                if (m.isDraw) {
                    winTv.setText("平局");
                    winTv.setTextColor(Color.parseColor("#94A3B8"));
                } else if (m.sideAWon) {
                    winTv.setText("胜者：" + nameA);
                    winTv.setTextColor(Color.parseColor("#34D399"));
                } else {
                    winTv.setText("胜者：" + nameB);
                    winTv.setTextColor(Color.parseColor("#38BDF8"));
                }
                winTv.setTextSize(11f);
                winTv.setTypeface(null, Typeface.BOLD);
                winTv.setSingleLine(true);
                winTv.setEllipsize(TextUtils.TruncateAt.END);
                winTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                resRow.addView(winTv);

                TextView metaTv = new TextView(this);
                metaTv.setText("LP " + m.sideALp + ":" + m.sideBLp + " · " + m.turns + "T");
                metaTv.setTextColor(Color.parseColor("#64748B"));
                metaTv.setTextSize(10.5f);
                metaTv.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
                resRow.addView(metaTv);

                row.addView(resRow);
                matchesBox.addView(row);
            }
            content.addView(matchesBox);
        }

        // 4. Full League Elo / Tier / Rank Changes Table (Re-ranked)
        if (updatedLeaderboard != null && !updatedLeaderboard.isEmpty()) {
            TextView lbTitle = new TextView(this);
            lbTitle.setText("🏆 本轮全员 Elo 与档位变化（已重算奖金并重排）");
            lbTitle.setTextColor(Color.parseColor("#A7F3D0"));
            lbTitle.setTextSize(12.5f);
            lbTitle.setTypeface(null, Typeface.BOLD);
            LinearLayout.LayoutParams lbtLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lbtLp.bottomMargin = dp(6);
            lbTitle.setLayoutParams(lbtLp);
            content.addView(lbTitle);

            Map<String, String> aiNameById = new HashMap<>();
            for (AiOpponent a : AiDeckGenerator.getDemoOpponents()) {
                if (a != null && a.id != null) {
                    aiNameById.put(a.id, a.name);
                }
            }

            LinearLayout table = new LinearLayout(this);
            table.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable tblBg = new GradientDrawable();
            tblBg.setColor(Color.parseColor("#131E33"));
            tblBg.setCornerRadius(dp(8));
            tblBg.setStroke(dp(1), Color.parseColor("#334155"));
            table.setBackground(tblBg);
            table.setPadding(dp(8), dp(6), dp(8), dp(6));
            LinearLayout.LayoutParams tblLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tblLp.bottomMargin = dp(6);
            table.setLayoutParams(tblLp);

            // Header Row
            LinearLayout hdr = new LinearLayout(this);
            hdr.setOrientation(LinearLayout.HORIZONTAL);
            hdr.setPadding(dp(2), dp(2), dp(2), dp(5));
            hdr.addView(makeCompactTableCell("排名", 10.5f, "#94A3B8", dp(46), Gravity.START, true));
            TextView hName = makeCompactTableCell("选手", 10.5f, "#94A3B8", 0, Gravity.START, true);
            hName.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            hdr.addView(hName);
            hdr.addView(makeCompactTableCell("档位", 10.5f, "#94A3B8", dp(56), Gravity.CENTER, true));
            hdr.addView(makeCompactTableCell("Elo变化", 10.5f, "#94A3B8", dp(82), Gravity.END, true));
            table.addView(hdr);

            for (int i = 0; i < updatedLeaderboard.size(); i++) {
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RankedRating rr = updatedLeaderboard.get(i);
                RpgSessionManager.RatingSnapshot before = reveal.beforeRatings.get(rr.id);
                boolean isPlayerActive = reveal.playerDeckKey != null && reveal.playerDeckKey.equals(rr.id);
                boolean isMatchedOpp = reveal.opponentId != null && reveal.opponentId.equals(rr.id);

                View div = new View(this);
                div.setBackgroundColor(Color.parseColor("#1E293B"));
                table.addView(div, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(2), dp(5), dp(2), dp(5));
                if (isPlayerActive) {
                    row.setBackgroundColor(Color.parseColor("#10332C"));
                } else if (isMatchedOpp) {
                    row.setBackgroundColor(Color.parseColor("#2B1927"));
                } else if (i % 2 == 1) {
                    row.setBackgroundColor(Color.parseColor("#0F1829"));
                }

                // Col 1: Rank + Rank Delta
                String rkText = "#" + rr.rank;
                String rkColor = "#CBD5E1";
                if (before != null) {
                    int gain = before.rank - rr.rank;
                    if (gain > 0) {
                        rkText += "↑" + gain;
                        rkColor = "#34D399";
                    } else if (gain < 0) {
                        rkText += "↓" + (-gain);
                        rkColor = "#F87171";
                    }
                } else {
                    rkText += "★";
                    rkColor = "#38BDF8";
                }
                TextView cRank = makeCompactTableCell(rkText, 10.5f, rkColor, dp(46), Gravity.START, true);
                cRank.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                row.addView(cRank);

                // Col 2: Name
                String dispName;
                if (rr.isPlayer) {
                    dispName = "⭐ " + cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getPlayerDeckDisplayName(rr.id);
                } else {
                    dispName = aiNameById.containsKey(rr.id) ? aiNameById.get(rr.id) : rr.id;
                    if (isMatchedOpp) dispName = "⚔ " + dispName;
                }
                TextView cName = makeCompactTableCell(dispName, 11f,
                        rr.isPlayer ? "#6EE7B7" : (isMatchedOpp ? "#FDA4AF" : "#E2E8F0"),
                        0, Gravity.START, rr.isPlayer || isMatchedOpp);
                cName.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                cName.setSingleLine(true);
                cName.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(cName);

                // Col 3: Tier (or before -> after)
                String curTier = (rr.triple != null && rr.triple.getTierLabel() != null)
                        ? rr.triple.getTierLabel() : "B";
                String tierStr;
                String tierColor;
                if (before == null) {
                    tierStr = "新→" + curTier;
                    tierColor = "#38BDF8";
                } else if (before.tier != null && !before.tier.equals(curTier)) {
                    tierStr = before.tier + "→" + curTier;
                    tierColor = "#FBBF24";
                } else {
                    tierStr = curTier + "级";
                    if ("S".equals(curTier)) tierColor = "#F43F5E";
                    else if ("A".equals(curTier)) tierColor = "#F59E0B";
                    else if ("B".equals(curTier)) tierColor = "#38BDF8";
                    else if ("C".equals(curTier)) tierColor = "#34D399";
                    else tierColor = "#94A3B8";
                }
                TextView cTier = makeCompactTableCell(tierStr, 10.5f, tierColor, dp(56), Gravity.CENTER, true);
                row.addView(cTier);

                // Col 4: Elo + delta
                int curElo = rr.triple != null ? rr.triple.benchmarkElo : 1500;
                String eloStr;
                String eloColor;
                if (before != null) {
                    int diff = curElo - before.elo;
                    String sign = diff > 0 ? ("(+" + diff + ")") : (diff < 0 ? ("(" + diff + ")") : "(±0)");
                    eloStr = curElo + sign;
                    eloColor = diff > 0 ? "#34D399" : (diff < 0 ? "#F87171" : "#94A3B8");
                } else {
                    eloStr = curElo + "(新)";
                    eloColor = "#38BDF8";
                }
                TextView cElo = makeCompactTableCell(eloStr, 10.5f, eloColor, dp(82), Gravity.END, true);
                cElo.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                row.addView(cElo);

                table.addView(row);
            }
            content.addView(table);
        }

        if (reveal.eloDate != null && reveal.timelineDate != null && !reveal.eloDate.equals(reveal.timelineDate)) {
            TextView bindNote = new TextView(this);
            bindNote.setText("（当日无环境变更，Elo 同步绑定至 " + reveal.eloDate + "）");
            bindNote.setTextColor(Color.parseColor("#94A3B8"));
            bindNote.setTextSize(11f);
            LinearLayout.LayoutParams bnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            bnLp.topMargin = dp(2);
            bindNote.setLayoutParams(bnLp);
            content.addView(bindNote);
        }

        scroll.addView(content);
        root.addView(scroll);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("🎲 随机决斗结算 · " + settlement.outcomeLabel)
                .setView(root)
                .create();

        Button btnReplay = null;
        if (onReplay != null) {
            btnReplay = makeActionButton("回放", "#0284C7");
            btnReplay.setOnClickListener(v -> {
                dlg.dismiss();
                onReplay.run();
            });
        }
        Button btnCopy = null;
        if (onCopyLog != null) {
            btnCopy = makeActionButton("日志", "#475569");
            btnCopy.setOnClickListener(v -> onCopyLog.run());
        }
        Button btnDone = makeActionButton("完成", "#059669");
        btnDone.setOnClickListener(v -> dlg.dismiss());

        root.addView(makeEqualWeightButtonRow(12, btnReplay, btnCopy, btnDone));
        dlg.show();
    }

    private TextView makeCompactTableCell(String text,
                                          float spSize,
                                          String colorHex,
                                          int fixedWidthPx,
                                          int gravity,
                                          boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(spSize);
        tv.setTextColor(Color.parseColor(colorHex));
        tv.setGravity(gravity);
        if (bold) {
            tv.setTypeface(null, Typeface.BOLD);
        }
        if (fixedWidthPx > 0) {
            tv.setLayoutParams(new LinearLayout.LayoutParams(fixedWidthPx, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        return tv;
    }

    private LinearLayout buildRandomDuelRatingChangeCard(String roleLabel,
                                                         String displayName,
                                                         String accentHex,
                                                         Integer beforeElo,
                                                         int afterElo,
                                                         String beforeTier,
                                                         String afterTier,
                                                         Integer beforeRank,
                                                         Integer afterRank,
                                                         int totalRanked) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#162238"));
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), Color.parseColor("#334155"));
        card.setBackground(bg);
        card.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        card.setLayoutParams(lp);

        // Top row: role + name | tier transition badges
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView nameTv = new TextView(this);
        nameTv.setText(roleLabel + " · " + displayName);
        nameTv.setTextColor(Color.parseColor("#F1F5F9"));
        nameTv.setTextSize(12.5f);
        nameTv.setTypeface(null, Typeface.BOLD);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nameTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        topRow.addView(nameTv);

        LinearLayout tierBox = new LinearLayout(this);
        tierBox.setOrientation(LinearLayout.HORIZONTAL);
        tierBox.setGravity(Gravity.CENTER_VERTICAL);
        String safeAfterTier = afterTier != null ? afterTier : "B";
        if (beforeTier == null) {
            TextView newTag = new TextView(this);
            newTag.setText("新入榜 → ");
            newTag.setTextColor(Color.parseColor("#38BDF8"));
            newTag.setTextSize(11f);
            tierBox.addView(newTag);
            tierBox.addView(makeRatingTierPill(safeAfterTier));
        } else if (!beforeTier.equals(safeAfterTier)) {
            tierBox.addView(makeRatingTierPill(beforeTier));
            TextView arrow = new TextView(this);
            arrow.setText(" → ");
            arrow.setTextColor(Color.parseColor("#FBBF24"));
            arrow.setTextSize(11.5f);
            arrow.setTypeface(null, Typeface.BOLD);
            tierBox.addView(arrow);
            tierBox.addView(makeRatingTierPill(safeAfterTier));
        } else {
            tierBox.addView(makeRatingTierPill(safeAfterTier));
            TextView keepTag = new TextView(this);
            keepTag.setText(" 保持");
            keepTag.setTextColor(Color.parseColor("#64748B"));
            keepTag.setTextSize(10.5f);
            tierBox.addView(keepTag);
        }
        topRow.addView(tierBox);
        card.addView(topRow);

        // Bottom row: Elo before -> after (delta)  |  Rank change
        LinearLayout botRow = new LinearLayout(this);
        botRow.setOrientation(LinearLayout.HORIZONTAL);
        botRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = dp(5);
        botRow.setLayoutParams(brLp);

        TextView eloTv = new TextView(this);
        eloTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        eloTv.setTextSize(12.5f);
        if (beforeElo != null) {
            int diff = afterElo - beforeElo;
            String deltaStr = diff > 0 ? (" (+" + diff + ")") : (diff < 0 ? (" (" + diff + ")") : " (±0)");
            eloTv.setText("Elo " + beforeElo + " → " + afterElo + deltaStr);
            eloTv.setTextColor(Color.parseColor(diff > 0 ? "#34D399" : (diff < 0 ? "#F87171" : "#CBD5E1")));
        } else {
            eloTv.setText("Elo 新入榜 → " + afterElo);
            eloTv.setTextColor(Color.parseColor("#38BDF8"));
        }
        eloTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        botRow.addView(eloTv);

        if (afterRank != null && totalRanked > 0) {
            TextView rankTv = new TextView(this);
            rankTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            rankTv.setTextSize(11.5f);
            if (beforeRank != null) {
                int rankGain = beforeRank - afterRank;
                String rankArrow = rankGain > 0 ? (" ↑" + rankGain) : (rankGain < 0 ? (" ↓" + (-rankGain)) : "");
                rankTv.setText("#" + beforeRank + "→#" + afterRank + "/" + totalRanked + rankArrow);
                rankTv.setTextColor(Color.parseColor(rankGain > 0 ? "#34D399" : (rankGain < 0 ? "#F87171" : "#94A3B8")));
            } else {
                rankTv.setText("排名 #" + afterRank + "/" + totalRanked);
                rankTv.setTextColor(Color.parseColor(accentHex));
            }
            botRow.addView(rankTv);
        }
        card.addView(botRow);
        return card;
    }

    private TextView makeRatingTierPill(String tier) {
        String safe = tier != null ? tier : "B";
        String colorHex;
        if ("S".equals(safe)) colorHex = "#F43F5E";
        else if ("A".equals(safe)) colorHex = "#F59E0B";
        else if ("B".equals(safe)) colorHex = "#38BDF8";
        else if ("C".equals(safe)) colorHex = "#34D399";
        else colorHex = "#94A3B8";
        int color = Color.parseColor(colorHex);

        TextView tv = new TextView(this);
        tv.setText(safe + "级");
        tv.setTextColor(color);
        tv.setTextSize(11f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(6), dp(2), dp(6), dp(2));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(36, Color.red(color), Color.green(color), Color.blue(color)));
        bg.setCornerRadius(dp(5));
        bg.setStroke(dp(1), color);
        tv.setBackground(bg);
        return tv;
    }

    private void copyReplayFileLog(String replayFilePath) {
        if (replayFilePath == null || replayFilePath.isEmpty()) {
            Toast.makeText(this, "暂无可导出的对局录像文件", Toast.LENGTH_SHORT).show();
            return;
        }
        RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        String text = bridge != null ? bridge.buildReplayLogText(replayFilePath) : null;
        if (text == null || text.isEmpty()) {
            Toast.makeText(this, "无法解析本局录像日志（文件可能已被清理）", Toast.LENGTH_SHORT).show();
            return;
        }
        cn.garymb.ygomobile.rpg.util.RpgLogFileExporter.ExportResult res =
                cn.garymb.ygomobile.rpg.util.RpgLogFileExporter.saveDuelLogToDownloads(this, text);
        if (res.success) {
            Toast.makeText(this, "已保存对战日志至 " + res.displayPath, Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, "保存日志失败：" + res.errorMessage, Toast.LENGTH_LONG).show();
        }
    }

    private void launchLiveReplay(RpgSessionManager.SavedLiveReplay liveReplay) {
        if (liveReplay == null || liveReplay.replayFilePath == null || liveReplay.replayFilePath.isEmpty()) {
            Toast.makeText(this, "本局暂无可播放的 3D 录像文件", Toast.LENGTH_SHORT).show();
            return;
        }
        File replayFile = new File(liveReplay.replayFilePath);
        if (!replayFile.exists() || replayFile.length() <= 0L) {
            Toast.makeText(this, "录像文件不存在或已被清理", Toast.LENGTH_LONG).show();
            return;
        }
        RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            Toast.makeText(this, "未连接到 YGOMobile 主程序", Toast.LENGTH_LONG).show();
            return;
        }
        RpgDiagLog.log("Home", "launchLiveReplay file=" + replayFile.getName()
                + " size=" + replayFile.length() + " returnTab=" + liveReplay.returnTab);
        bridge.startRpgReplay(this, liveReplay.replayFilePath,
                liveReplay.player0Name, liveReplay.player1Name, liveReplay.returnTab);
        finish();
    }

    /**
     * Exports the full duel log (strategies / manual mode, both Main+Extra decklists, and turn-by-turn
     * engine action log) as a .txt file into the device Download/ folder for easy file sharing.
     */
    private void copyDuelReplayLog(RpgAiAutoDuelModels.DuelResult report,
                                   List<Integer> mainA, List<Integer> extraA,
                                   List<Integer> mainB, List<Integer> extraB) {
        if (report == null) {
            Toast.makeText(this, "暂无可导出的对局日志", Toast.LENGTH_SHORT).show();
            return;
        }
        String text = null;
        RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge != null && report.replayFilePath != null && !report.replayFilePath.isEmpty()) {
            text = bridge.buildReplayLogText(report.replayFilePath);
        }
        if (text == null || text.isEmpty()) {
            text = cn.garymb.ygomobile.rpg.util.RpgReplayLogFormatter.formatFallbackFromDuelResult(
                    report, profile != null ? profile.currentTimelineDate : "",
                    mainA, extraA, mainB, extraB, catalog);
        }
        if (text == null || text.isEmpty()) {
            Toast.makeText(this, "生成对局日志失败", Toast.LENGTH_SHORT).show();
            return;
        }
        cn.garymb.ygomobile.rpg.util.RpgLogFileExporter.ExportResult res =
                cn.garymb.ygomobile.rpg.util.RpgLogFileExporter.saveDuelLogToDownloads(this, text);
        if (res.success) {
            Toast.makeText(this, "已保存对战日志至 " + res.displayPath, Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, "保存日志失败：" + res.errorMessage, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Exports the complete multi-game AI Showdown batch log (summary + both decklists + all N games'
     * full turn-by-turn engine action logs) into Download/ygomobile_duel_log.txt (overwriting in place).
     */
    private void exportShowdownBatchLog(RpgAiAutoDuelModels.BatchResult batch) {
        if (batch == null) {
            Toast.makeText(this, "暂无可导出的对局日志", Toast.LENGTH_SHORT).show();
            return;
        }
        if (batch.allGameLogs == null || batch.allGameLogs.isEmpty()) {
            copyDuelReplayLog(batch.sampleLastResult, batch.mainA, batch.extraA, batch.mainB, batch.extraB);
            return;
        }
        String text = cn.garymb.ygomobile.rpg.util.RpgReplayLogFormatter.formatBatchShowdownLog(
                batch,
                batch.mainA, batch.extraA,
                batch.mainB, batch.extraB,
                cn.garymb.ygomobile.rpg.util.RpgReplayLogFormatter.catalogResolver(catalog));
        if (text == null || text.isEmpty()) {
            Toast.makeText(this, "生成批量对局日志失败", Toast.LENGTH_SHORT).show();
            return;
        }
        cn.garymb.ygomobile.rpg.util.RpgLogFileExporter.ExportResult res =
                cn.garymb.ygomobile.rpg.util.RpgLogFileExporter.saveDuelLogToDownloads(this, text);
        RpgDiagLog.log("ShowdownLog", "exportBatch games=" + batch.allGameLogs.size()
                + "/" + batch.totalGames + " chars=" + text.length()
                + " ok=" + res.success + " path=" + res.displayPath
                + (res.errorMessage != null ? (" err=" + res.errorMessage) : ""));
        if (res.success) {
            Toast.makeText(this,
                    "已保存全部 " + batch.allGameLogs.size() + " 局对战日志至 " + res.displayPath,
                    Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, "保存日志失败：" + res.errorMessage, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Launches YGOMobile's real 3D duel replay screen to play back the recorded V2 .yrp file
     * generated by the real ocgcore engine, then returns to {@code returnTab} in RPG Mode.
     */
    private void launchNative3dReplay(final RpgAiAutoDuelModels.DuelResult report, final int returnTab) {
        if (report == null || report.replayFilePath == null || report.replayFilePath.isEmpty()) {
            Toast.makeText(this, "本局暂无可播放的 3D 录像文件", Toast.LENGTH_SHORT).show();
            return;
        }
        File replayFile = new File(report.replayFilePath);
        if (!replayFile.exists() || replayFile.length() <= 0L) {
            Toast.makeText(this, "录像文件已被清理或不存在，请重新快战一局再回看", Toast.LENGTH_LONG).show();
            return;
        }
        RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            Toast.makeText(this, "未连接到 YGOMobile 主程序，请从游戏主菜单进入 RPG 模式", Toast.LENGTH_LONG).show();
            return;
        }
        String p0Name = report.sideAFirst ? report.sideAName : report.sideBName;
        String p1Name = report.sideAFirst ? report.sideBName : report.sideAName;
        RpgDiagLog.log("Home", "launchNative3dReplay file=" + replayFile.getName()
                + " size=" + replayFile.length() + " returnTab=" + returnTab + " -> startRpgReplay + finish()");
        bridge.startRpgReplay(this, report.replayFilePath, p0Name, p1Name, returnTab);
        finish();
    }

    // ==================== TAB 8: CANON DUEL RECREATION ====================
    private void renderCanonDuelsTab() {
        String curDate = profile.currentTimelineDate;
        List<OcgCanonDuel> unlockedUpToToday = TimelineEngine.getAvailableCanonDuels(catalog, curDate);
        List<OcgCanonDuel> todayDuels = TimelineEngine.getCanonDuelsOnDate(catalog, curDate);

        // Stack filter bar and summary note vertically inside a single container
        // (layoutTabActions is HORIZONTAL; adding a MATCH_PARENT view + TextView directly would
        // leave 0px width for the TextView, causing single-character wrapping and pushing content off-screen.)
        LinearLayout actionCol = new LinearLayout(this);
        actionCol.setOrientation(LinearLayout.VERTICAL);
        actionCol.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        int totalUnlockedModes = unlockedUpToToday.size() * 4;
        int clearedUnlockedModes = 0;
        for (OcgCanonDuel d : unlockedUpToToday) {
            clearedUnlockedModes += profile.getCanonDuelClearedCount(d.id);
        }
        int totalTodayModes = todayDuels.size() * 4;
        int clearedTodayModes = 0;
        for (OcgCanonDuel d : todayDuels) {
            clearedTodayModes += profile.getCanonDuelClearedCount(d.id);
        }

        if (!todayDuels.isEmpty()) {
            android.widget.HorizontalScrollView filterScroll = new android.widget.HorizontalScrollView(this);
            filterScroll.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            filterScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout filterRow = new LinearLayout(this);
            filterRow.setOrientation(LinearLayout.HORIZONTAL);
            filterRow.setGravity(Gravity.CENTER_VERTICAL);

            String[][] filters = {
                    {"ALL", "当日全部 (" + todayDuels.size() + ")"},
                    {"DM_ANIME", "DM动画"},
                    {"MOVIE", "剧场版"},
                    {"UNCLEARED", "未全通关"}
            };
            for (final String[] f : filters) {
                boolean active = f[0].equals(canonFilterMode);
                Button btn = makeActionButton(f[1], active ? "#DB2777" : "#334155");
                btn.setOnClickListener(v -> {
                    canonFilterMode = f[0];
                    renderCurrentTab();
                });
                filterRow.addView(btn);
            }
            filterScroll.addView(filterRow);
            actionCol.addView(filterScroll);
        }

        TextView note = makeSubtleText("🎬 当日（" + curDate + "）动画/剧场版对决还原：" + todayDuels.size()
                + " 场（当日已通关 " + clearedTodayModes + "/" + totalTodayModes
                + " · 截至当日累计 " + clearedUnlockedModes + "/" + totalUnlockedModes + " 模式 · 按日本首播/上映日解锁）");
        note.setPadding(0, todayDuels.isEmpty() ? 0 : dp(6), 0, 0);
        actionCol.addView(note);
        layoutTabActions.addView(actionCol);

        // Filter today's exact-date duels (already sorted ascending by originalDate)
        List<OcgCanonDuel> filtered = new ArrayList<>();
        for (OcgCanonDuel d : todayDuels) {
            if ("DM_ANIME".equals(canonFilterMode) && !"DM_ANIME".equals(d.mediaType)) continue;
            if ("MOVIE".equals(canonFilterMode) && !"MOVIE".equals(d.mediaType)) continue;
            if ("UNCLEARED".equals(canonFilterMode) && profile.getCanonDuelClearedCount(d.id) >= 4) continue;
            filtered.add(d);
        }

        if (filtered.isEmpty()) {
            LinearLayout empty = makeCardContainer();
            empty.addView(makeTitleText(todayDuels.isEmpty()
                    ? "📅 " + curDate + " 当日暂无对决还原"
                    : "当前筛选条件下暂无符合条件的当日对决还原"));
            if (todayDuels.isEmpty()) {
                List<String> unclearedPastDates = new ArrayList<>();
                for (String d : TimelineEngine.getCanonDuelDates(catalog)) {
                    if (d.compareTo(curDate) >= 0) continue;
                    List<OcgCanonDuel> dayDuels = TimelineEngine.getCanonDuelsOnDate(catalog, d);
                    int dayTotalModes = dayDuels.size() * 4;
                    int dayClearedModes = 0;
                    for (OcgCanonDuel cd : dayDuels) {
                        dayClearedModes += profile.getCanonDuelClearedCount(cd.id);
                    }
                    if (dayTotalModes > 0 && dayClearedModes < dayTotalModes) {
                        unclearedPastDates.add(d);
                    }
                }

                if (unclearedPastDates.isEmpty()) {
                    TextView allDoneTv = makeSubtleText("✓ 当前时间点及之前的对决还原已全部通关，推进时间轴可解锁后续新对决还原。");
                    allDoneTv.setTextColor(Color.parseColor("#34D399"));
                    empty.addView(allDoneTv);
                } else {
                    empty.addView(makeSubtleText("以下为当前时间点之前尚未全部通关的往期对决还原日期，点击即可快速跳转补打："));
                }

                Button openCalBtn = makeActionButton("📅 打开日历（查找 🎬 对决还原日期）", "#DB2777");
                LinearLayout.LayoutParams calLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                calLp.topMargin = dp(8);
                openCalBtn.setLayoutParams(calLp);
                openCalBtn.setOnClickListener(v -> openDatePicker());
                empty.addView(openCalBtn);

                // Quick-jump 2-column grid: ONLY past dates (< curDate) that still have uncleared modes
                for (int i = 0; i < unclearedPastDates.size(); i += 2) {
                    String d1 = unclearedPastDates.get(i);
                    Button b1 = makeCanonDateJumpButton(d1);
                    if (i + 1 < unclearedPastDates.size()) {
                        String d2 = unclearedPastDates.get(i + 1);
                        Button b2 = makeCanonDateJumpButton(d2);
                        empty.addView(makeEqualWeightButtonRow(6, b1, b2));
                    } else {
                        LinearLayout singleRow = new LinearLayout(this);
                        singleRow.setOrientation(LinearLayout.HORIZONTAL);
                        singleRow.setPadding(0, dp(6), 0, 0);
                        b1.setLayoutParams(new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                        singleRow.addView(b1);
                        empty.addView(singleRow);
                    }
                }
            } else {
                empty.addView(makeSubtleText("切换上方筛选条件即可查看当日全部对决还原。"));
            }
            layoutContent.addView(empty);
            return;
        }

        for (final OcgCanonDuel duel : filtered) {
            if (duel == null || duel.sideA == null || duel.sideB == null) continue;
            final CanonDuelDeckBuilder.BuiltCanonDeck deckA =
                    CanonDuelDeckBuilder.buildDeck(catalog, duel, duel.sideA, duel.timelineDate);
            final CanonDuelDeckBuilder.BuiltCanonDeck deckB =
                    CanonDuelDeckBuilder.buildDeck(catalog, duel, duel.sideB, duel.timelineDate);

            boolean clearedRoleA = profile.isCanonDuelModeCleared(duel.id, RpgProfile.CANON_MODE_ROLE_A);
            boolean clearedRoleB = profile.isCanonDuelModeCleared(duel.id, RpgProfile.CANON_MODE_ROLE_B);
            boolean clearedOwnVsA = profile.isCanonDuelModeCleared(duel.id, RpgProfile.CANON_MODE_OWN_VS_A);
            boolean clearedOwnVsB = profile.isCanonDuelModeCleared(duel.id, RpgProfile.CANON_MODE_OWN_VS_B);
            int duelClearedCount = (clearedRoleA ? 1 : 0) + (clearedRoleB ? 1 : 0)
                    + (clearedOwnVsA ? 1 : 0) + (clearedOwnVsB ? 1 : 0);

            LinearLayout card = makeCardContainer();
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#1E293B"));
            bg.setCornerRadius(dp(10));
            bg.setStroke(dp(2), Color.parseColor(duelClearedCount == 4 ? "#10B981" : "#EC4899"));
            card.setBackground(bg);

            // Title & Media/Date/Clear header
            String clearTag = duelClearedCount == 4 ? "  ✅ 全通关(4/4)"
                    : (duelClearedCount > 0 ? ("  🏅 " + duelClearedCount + "/4") : "");
            TextView tvHead = makeTitleText("[" + duel.getMediaLabelCn() + "] " + duel.title + clearTag);
            tvHead.setTextColor(Color.parseColor(duelClearedCount == 4 ? "#6EE7B7" : "#FBCFE8"));
            card.addView(tvHead);

            String dateLine = duel.episodeLabel + " · 首播/上映日 " + duel.timelineDate;
            TextView tvDate = makeSubtleText(dateLine);
            tvDate.setTextColor(Color.parseColor("#38BDF8"));
            card.addView(tvDate);

            if (duel.coreUnlockNote != null && !duel.coreUnlockNote.isEmpty()) {
                TextView tvCore = makeSubtleText("🔑 " + duel.coreUnlockNote);
                tvCore.setTextColor(Color.parseColor("#FDE68A"));
                card.addView(tvCore);
            }

            // Dual Avatar VS Strip
            LinearLayout vsRow = new LinearLayout(this);
            vsRow.setOrientation(LinearLayout.HORIZONTAL);
            vsRow.setGravity(Gravity.CENTER_VERTICAL);
            vsRow.setPadding(0, dp(8), 0, dp(6));

            // Side A column
            LinearLayout colA = new LinearLayout(this);
            colA.setOrientation(LinearLayout.HORIZONTAL);
            colA.setGravity(Gravity.CENTER_VERTICAL);
            colA.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            ImageView avA = new ImageView(this);
            LinearLayout.LayoutParams lpAvA = new LinearLayout.LayoutParams(dp(56), dp(56));
            lpAvA.setMarginEnd(dp(8));
            avA.setLayoutParams(lpAvA);
            avA.setScaleType(ImageView.ScaleType.CENTER_CROP);
            avA.setPadding(dp(2), dp(2), dp(2), dp(2));
            avA.setBackground(RpgCardArtLoader.createAvatarPlaceholderDrawable());
            RpgCardArtLoader.loadOpponentAvatarInto(this, avA, duel.sideA.avatarId);
            colA.addView(avA);

            LinearLayout txtA = new LinearLayout(this);
            txtA.setOrientation(LinearLayout.VERTICAL);
            txtA.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView nameA = makeTitleText(duel.sideA.characterName);
            nameA.setTextSize(13f);
            nameA.setTextColor(Color.parseColor("#FDE68A"));
            txtA.addView(nameA);
            txtA.addView(makeSubtleText("原著" + deckA.canonMainCount + "张+补" + deckA.paddedMainCount + "张"
                    + (deckA.extra.isEmpty() ? "" : (" · 额外" + deckA.extra.size()))));
            colA.addView(txtA);
            vsRow.addView(colA);

            TextView tvVs = new TextView(this);
            tvVs.setText("VS");
            tvVs.setTextColor(Color.parseColor("#F43F5E"));
            tvVs.setTextSize(15f);
            tvVs.setTypeface(null, android.graphics.Typeface.BOLD);
            tvVs.setPadding(dp(6), 0, dp(6), 0);
            vsRow.addView(tvVs);

            // Side B column
            LinearLayout colB = new LinearLayout(this);
            colB.setOrientation(LinearLayout.HORIZONTAL);
            colB.setGravity(Gravity.CENTER_VERTICAL);
            colB.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout txtB = new LinearLayout(this);
            txtB.setOrientation(LinearLayout.VERTICAL);
            txtB.setGravity(Gravity.END);
            txtB.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView nameB = makeTitleText(duel.sideB.characterName);
            nameB.setTextSize(13f);
            nameB.setTextColor(Color.parseColor("#A5F3FC"));
            nameB.setGravity(Gravity.END);
            txtB.addView(nameB);
            TextView subB = makeSubtleText("原著" + deckB.canonMainCount + "张+补" + deckB.paddedMainCount + "张"
                    + (deckB.extra.isEmpty() ? "" : (" · 额外" + deckB.extra.size())));
            subB.setGravity(Gravity.END);
            txtB.addView(subB);
            colB.addView(txtB);

            ImageView avB = new ImageView(this);
            LinearLayout.LayoutParams lpAvB = new LinearLayout.LayoutParams(dp(56), dp(56));
            lpAvB.setMarginStart(dp(8));
            avB.setLayoutParams(lpAvB);
            avB.setScaleType(ImageView.ScaleType.CENTER_CROP);
            avB.setPadding(dp(2), dp(2), dp(2), dp(2));
            avB.setBackground(RpgCardArtLoader.createAvatarPlaceholderDrawable());
            RpgCardArtLoader.loadOpponentAvatarInto(this, avB, duel.sideB.avatarId);
            colB.addView(avB);
            vsRow.addView(colB);

            card.addView(vsRow);

            // Empirical AI Benchmark Strip: 100-game H2H win rates + Era Round-Robin S/A/B/C/D Tier & Bradley-Terry Elo
            if (duel.sideA.hasBenchmarkStats() && duel.sideB.hasBenchmarkStats()) {
                card.addView(buildCanonBenchmarkPanel(duel.sideA, duel.sideB));
            }

            if (duel.summary != null && !duel.summary.isEmpty()) {
                TextView sumTv = makeSubtleText(duel.summary);
                sumTv.setTextColor(Color.parseColor("#E2E8F0"));
                card.addView(sumTv);
            }

            // Canon signature cards preview
            TextView sigTv = makeSubtleText("• " + duel.sideA.characterName + " 原著用卡："
                    + formatCanonCardSample(duel.sideA) + "\n• " + duel.sideB.characterName + " 原著用卡："
                    + formatCanonCardSample(duel.sideB));
            sigTv.setPadding(0, dp(4), 0, 0);
            card.addView(sigTv);

            // Row 1: Role-play either side's reconstructed deck (with top-right success badge if cleared)
            Button playAsABtn = makeActionButton("🎭 扮演 " + duel.sideA.characterName, "#DC2626");
            playAsABtn.setOnClickListener(v ->
                    launchCanonDuelRoleplay(duel, deckA, deckB, RpgProfile.CANON_MODE_ROLE_A));

            Button playAsBBtn = makeActionButton("🎭 扮演 " + duel.sideB.characterName, "#7C3AED");
            playAsBBtn.setOnClickListener(v ->
                    launchCanonDuelRoleplay(duel, deckB, deckA, RpgProfile.CANON_MODE_ROLE_B));
            card.addView(makeBadgeableButtonRow(8, playAsABtn, clearedRoleA, playAsBBtn, clearedRoleB));

            // Row 2: Bring player's own RPG deck against either side (with top-right success badge if cleared)
            Button ownVsABtn = makeActionButton("🃏 自组挑战 " + duel.sideA.characterName, "#D97706");
            ownVsABtn.setOnClickListener(v ->
                    launchCanonDuelWithOwnDeck(duel, deckA, RpgProfile.CANON_MODE_OWN_VS_A));

            Button ownVsBBtn = makeActionButton("🃏 自组挑战 " + duel.sideB.characterName, "#059669");
            ownVsBBtn.setOnClickListener(v ->
                    launchCanonDuelWithOwnDeck(duel, deckB, RpgProfile.CANON_MODE_OWN_VS_B));
            card.addView(makeBadgeableButtonRow(6, ownVsABtn, clearedOwnVsA, ownVsBBtn, clearedOwnVsB));

            // Row 3: Inspect both reconstructed decks visually
            Button viewABtn = makeActionButton("🃏 " + duel.sideA.characterName + " 卡组", "#0284C7");
            viewABtn.setOnClickListener(v -> RpgPackVisualDialogs.showCanonDeckVisualDialog(
                    this, catalog, profile, deckA, duel.episodeLabel));

            Button viewBBtn = makeActionButton("🃏 " + duel.sideB.characterName + " 卡组", "#475569");
            viewBBtn.setOnClickListener(v -> RpgPackVisualDialogs.showCanonDeckVisualDialog(
                    this, catalog, profile, deckB, duel.episodeLabel));

            card.addView(makeEqualWeightButtonRow(6, viewABtn, viewBBtn));

            layoutContent.addView(card);
        }
        RpgDiagLog.log("CanonDuel", "renderCanonDuelsTab date=" + curDate
                + " filter=" + canonFilterMode + " shown=" + filtered.size());
    }

    private LinearLayout buildCanonBenchmarkPanel(OcgCanonDuel.DuelSide sideA, OcgCanonDuel.DuelSide sideB) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lpPanel = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpPanel.topMargin = dp(2);
        lpPanel.bottomMargin = dp(6);
        panel.setLayoutParams(lpPanel);
        panel.setPadding(dp(8), dp(6), dp(8), dp(6));

        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(Color.parseColor("#0F172A"));
        panelBg.setCornerRadius(dp(8));
        panelBg.setStroke(dp(1), Color.parseColor("#334155"));
        panel.setBackground(panelBg);

        double wrA = sideA.headToHeadWinRate != null ? sideA.headToHeadWinRate : 50.0;
        double wrB = sideB.headToHeadWinRate != null ? sideB.headToHeadWinRate : 50.0;
        int eloA = sideA.eraBenchmarkElo != null ? sideA.eraBenchmarkElo : 1500;
        int eloB = sideB.eraBenchmarkElo != null ? sideB.eraBenchmarkElo : 1500;
        String tierA = sideA.eraBenchmarkTier != null ? sideA.eraBenchmarkTier : "B";
        String tierB = sideB.eraBenchmarkTier != null ? sideB.eraBenchmarkTier : "B";

        // Top row: Side A ([Tier] Elo + WinRate) | Side B (Elo [Tier] + WinRate)
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        // Side A column (left-aligned)
        LinearLayout leftCol = new LinearLayout(this);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        leftCol.setGravity(Gravity.START);
        leftCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout leftTop = new LinearLayout(this);
        leftTop.setOrientation(LinearLayout.HORIZONTAL);
        leftTop.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        leftTop.addView(makeCanonTierBadge(tierA));
        TextView tvEloA = new TextView(this);
        tvEloA.setText(String.format(Locale.US, "  Elo %d", eloA));
        tvEloA.setTextColor(Color.parseColor("#E2E8F0"));
        tvEloA.setTextSize(12f);
        tvEloA.setTypeface(null, android.graphics.Typeface.BOLD);
        leftTop.addView(tvEloA);
        leftCol.addView(leftTop);

        TextView tvWrA = new TextView(this);
        tvWrA.setText(String.format(Locale.US, "对决胜率 %.1f%%", wrA));
        tvWrA.setTextColor(Color.parseColor("#FDE68A"));
        tvWrA.setTextSize(11.5f);
        tvWrA.setTypeface(null, android.graphics.Typeface.BOLD);
        tvWrA.setPadding(0, dp(2), 0, 0);
        leftCol.addView(tvWrA);
        topRow.addView(leftCol);

        // Side B column (right-aligned)
        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setGravity(Gravity.END);
        rightCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout rightTop = new LinearLayout(this);
        rightTop.setOrientation(LinearLayout.HORIZONTAL);
        rightTop.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        TextView tvEloB = new TextView(this);
        tvEloB.setText(String.format(Locale.US, "Elo %d  ", eloB));
        tvEloB.setTextColor(Color.parseColor("#E2E8F0"));
        tvEloB.setTextSize(12f);
        tvEloB.setTypeface(null, android.graphics.Typeface.BOLD);
        rightTop.addView(tvEloB);
        rightTop.addView(makeCanonTierBadge(tierB));
        rightCol.addView(rightTop);

        TextView tvWrB = new TextView(this);
        tvWrB.setText(String.format(Locale.US, "对决胜率 %.1f%%", wrB));
        tvWrB.setTextColor(Color.parseColor("#A5F3FC"));
        tvWrB.setTextSize(11.5f);
        tvWrB.setTypeface(null, android.graphics.Typeface.BOLD);
        tvWrB.setPadding(0, dp(2), 0, 0);
        rightCol.addView(tvWrB);
        topRow.addView(rightCol);

        panel.addView(topRow);

        // Middle proportional head-to-head win rate split bar
        LinearLayout barRow = new LinearLayout(this);
        barRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpBar = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(5));
        lpBar.topMargin = dp(5);
        lpBar.bottomMargin = dp(4);
        barRow.setLayoutParams(lpBar);

        float weightA = (float) Math.max(2.0, wrA);
        float weightB = (float) Math.max(2.0, wrB);

        View barA = new View(this);
        barA.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weightA));
        GradientDrawable bgBarA = new GradientDrawable();
        bgBarA.setColor(Color.parseColor("#F59E0B"));
        bgBarA.setCornerRadii(new float[]{dp(3), dp(3), 0, 0, 0, 0, dp(3), dp(3)});
        barA.setBackground(bgBarA);
        barRow.addView(barA);

        View divider = new View(this);
        divider.setLayoutParams(new LinearLayout.LayoutParams(dp(1), LinearLayout.LayoutParams.MATCH_PARENT));
        divider.setBackgroundColor(Color.parseColor("#0F172A"));
        barRow.addView(divider);

        View barB = new View(this);
        barB.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weightB));
        GradientDrawable bgBarB = new GradientDrawable();
        bgBarB.setColor(Color.parseColor("#38BDF8"));
        bgBarB.setCornerRadii(new float[]{0, 0, dp(3), dp(3), dp(3), dp(3), 0, 0});
        barB.setBackground(bgBarB);
        barRow.addView(barB);

        panel.addView(barRow);

        // Bottom caption explaining the benchmark source
        TextView tvNote = new TextView(this);
        tvNote.setText("实测基准：双方AI 100局快战胜率 · 当日全AI循环赛 Bradley-Terry Elo & S~D评级");
        tvNote.setTextColor(Color.parseColor("#94A3B8"));
        tvNote.setTextSize(10f);
        tvNote.setGravity(Gravity.CENTER);
        panel.addView(tvNote);

        return panel;
    }

    private TextView makeCanonTierBadge(String tier) {
        String safeTier = (tier != null && !tier.isEmpty()) ? tier.toUpperCase(Locale.US) : "B";
        int tierColor = Color.parseColor(OcgCanonDuel.getTierColorHex(safeTier));
        TextView badge = new TextView(this);
        badge.setText(safeTier + "级");
        badge.setTextColor(tierColor);
        badge.setTextSize(11f);
        badge.setTypeface(null, android.graphics.Typeface.BOLD);
        badge.setPadding(dp(5), dp(1), dp(5), dp(1));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(36, Color.red(tierColor), Color.green(tierColor), Color.blue(tierColor)));
        bg.setCornerRadius(dp(4));
        bg.setStroke(dp(1), tierColor);
        badge.setBackground(bg);
        return badge;
    }

    private Button makeCanonDateJumpButton(final String dateStr) {
        List<OcgCanonDuel> dayDuels = TimelineEngine.getCanonDuelsOnDate(catalog, dateStr);
        int totalModes = dayDuels.size() * 4;
        int clearedModes = 0;
        for (OcgCanonDuel d : dayDuels) {
            clearedModes += profile.getCanonDuelClearedCount(d.id);
        }
        boolean allCleared = totalModes > 0 && clearedModes >= totalModes;
        String label = "🎬 " + dateStr + " (" + dayDuels.size() + "场"
                + (allCleared ? " ✅" : (" · " + clearedModes + "/" + totalModes)) + ")";
        Button btn = makeActionButton(label, allCleared ? "#065F46" : "#334155");
        btn.setOnClickListener(v -> selectTimelineDate(dateStr));
        return btn;
    }

    private LinearLayout makeBadgeableButtonRow(int topPadDp,
                                                Button btn1, boolean btn1Success,
                                                Button btn2, boolean btn2Success) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        row.setPadding(0, dp(topPadDp), 0, 0);

        Button[] btns = {btn1, btn2};
        boolean[] flags = {btn1Success, btn2Success};
        for (int i = 0; i < btns.length; i++) {
            android.widget.FrameLayout cell = new android.widget.FrameLayout(this);
            cell.setClipChildren(false);
            cell.setClipToPadding(false);
            LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i < btns.length - 1) {
                cellLp.setMarginEnd(dp(8));
            }
            cell.setLayoutParams(cellLp);

            Button b = btns[i];
            android.widget.FrameLayout.LayoutParams bLp = new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
            bLp.topMargin = dp(4);
            b.setLayoutParams(bLp);
            b.setPadding(dp(8), 0, dp(8), 0);
            cell.addView(b);

            if (flags[i]) {
                TextView badge = new TextView(this);
                badge.setText("✔ 成功");
                badge.setTextColor(Color.WHITE);
                badge.setTextSize(9f);
                badge.setTypeface(null, android.graphics.Typeface.BOLD);
                badge.setPadding(dp(5), dp(1), dp(5), dp(1));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor("#10B981"));
                bg.setCornerRadius(dp(8));
                bg.setStroke(dp(1), Color.parseColor("#ECFDF5"));
                badge.setBackground(bg);
                badge.setElevation(dp(4));
                android.widget.FrameLayout.LayoutParams badgeLp = new android.widget.FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP | Gravity.END);
                badgeLp.setMargins(0, 0, dp(2), 0);
                badge.setLayoutParams(badgeLp);
                cell.addView(badge);
            }
            row.addView(cell);
        }
        return row;
    }

    private String formatCanonCardSample(OcgCanonDuel.DuelSide side) {
        if (side == null) return "";
        List<String> names = new ArrayList<>();
        java.util.Set<Integer> seen = new java.util.LinkedHashSet<>();
        if (side.canonExtraIds != null) {
            for (Integer id : side.canonExtraIds) {
                if (id != null && seen.add(id)) {
                    RpgCard c = catalog.findCardOrCanon(id);
                    names.add(c != null ? c.getDisplayName() : String.valueOf(id));
                }
            }
        }
        if (side.canonCardIds != null) {
            for (Integer id : side.canonCardIds) {
                if (names.size() >= 6) break;
                if (id != null && seen.add(id)) {
                    RpgCard c = catalog.findCardOrCanon(id);
                    names.add(c != null ? c.getDisplayName() : String.valueOf(id));
                }
            }
        }
        int totalUnique = seen.size();
        String joined = TextUtils.join("、", names);
        return (side.canonCardIds != null && side.canonCardIds.size() > names.size())
                ? (joined + " 等" + totalUnique + "种") : joined;
    }

    private AiOpponent buildCanonSyntheticOpponent(OcgCanonDuel duel, CanonDuelDeckBuilder.BuiltCanonDeck oppDeck) {
        AiOpponent.EraDeckProfile ep = new AiOpponent.EraDeckProfile(
                duel.timelineDate,
                oppDeck.deckName,
                duel.getMediaLabelCn(),
                duel.summary != null ? duel.summary : "",
                java.util.Collections.emptyMap(),
                java.util.Collections.emptyMap(),
                oppDeck.fillStyle);
        return new AiOpponent(
                "canon_" + duel.id + "_" + oppDeck.characterId,
                oppDeck.characterName,
                duel.title,
                duel.timelineDate,
                3,
                260,
                120,
                80,
                duel.summary != null ? duel.summary : "",
                java.util.Collections.singletonList(ep));
    }

    private void launchCanonDuelRoleplay(OcgCanonDuel duel,
                                         CanonDuelDeckBuilder.BuiltCanonDeck playerCanonDeck,
                                         CanonDuelDeckBuilder.BuiltCanonDeck oppCanonDeck,
                                         String canonMode) {
        RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            Toast.makeText(this, "未连接到 YGOMobile 主程序，请从游戏主菜单进入 RPG 模式", Toast.LENGTH_LONG).show();
            return;
        }
        Runnable proceed = () -> {
            OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, profile.currentTimelineDate);
            OcgBanlist activeBanlist = TimelineEngine.getActiveBanlist(catalog, profile.currentTimelineDate);
            AiOpponent syntheticOpp = buildCanonSyntheticOpponent(duel, oppCanonDeck);
            try {
                File playerYdk = DeckValidator.exportToYdk(
                        repository.getAiDeckYdkFile("canon_player_" + playerCanonDeck.characterId),
                        playerCanonDeck.main, playerCanonDeck.extra);
                File aiYdk = DeckValidator.exportToYdk(
                        repository.getAiDeckYdkFile("canon_opp_" + oppCanonDeck.characterId),
                        oppCanonDeck.main, oppCanonDeck.extra);

                RpgSessionManager.beginRpgCanonDuel(syntheticOpp, duel.id, canonMode, TAB_CANON_DUELS);
                bridge.startRpgCanonDuel(
                        this,
                        playerCanonDeck.characterName,
                        playerCanonDeck.avatarId,
                        playerYdk.getAbsolutePath(),
                        syntheticOpp,
                        oppCanonDeck.avatarId,
                        aiYdk.getAbsolutePath(),
                        activeBanlist,
                        activeRule,
                        profile.currentTimelineDate);
                finish();
            } catch (IOException e) {
                Toast.makeText(this, "导出还原卡组失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        };
        CanonStoryDialog.showIntro(this, duel, proceed);
    }

    private void launchCanonDuelWithOwnDeck(OcgCanonDuel duel,
                                            CanonDuelDeckBuilder.BuiltCanonDeck oppCanonDeck,
                                            String canonMode) {
        if (duel != null && duel.timelineDate != null && !duel.timelineDate.equals(profile.currentTimelineDate)) {
            Toast.makeText(this, "请先切换至 " + duel.timelineDate + " 当日环境再挑战该场对决还原", Toast.LENGTH_LONG).show();
            return;
        }
        DeckValidator.ValidationResult val = DeckValidator.validatePlayerDeck(profile, catalog);
        if (!val.valid) {
            new AlertDialog.Builder(this)
                    .setTitle("RPG 自组卡组未通过校验")
                    .setMessage(TextUtils.join("\n", val.errors))
                    .setPositiveButton("去组卡", (d, w) -> {
                        selectTabById(TAB_DECK);
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            Toast.makeText(this, "未连接到 YGOMobile 主程序，请从游戏主菜单进入 RPG 模式", Toast.LENGTH_LONG).show();
            return;
        }
        Runnable proceed = () -> {
            OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, profile.currentTimelineDate);
            OcgBanlist activeBanlist = TimelineEngine.getActiveBanlist(catalog, profile.currentTimelineDate);
            AiOpponent syntheticOpp = buildCanonSyntheticOpponent(duel, oppCanonDeck);
            try {
                File playerYdk = DeckValidator.exportToYdk(
                        repository.getPlayerDeckYdkFile(), profile.activeDeckMain, profile.activeDeckExtra);
                File aiYdk = DeckValidator.exportToYdk(
                        repository.getAiDeckYdkFile("canon_opp_" + oppCanonDeck.characterId),
                        oppCanonDeck.main, oppCanonDeck.extra);

                RpgSessionManager.beginRpgCanonDuel(syntheticOpp, duel.id, canonMode, TAB_CANON_DUELS);
                bridge.startRpgCanonDuel(
                        this,
                        null,
                        null,
                        playerYdk.getAbsolutePath(),
                        syntheticOpp,
                        oppCanonDeck.avatarId,
                        aiYdk.getAbsolutePath(),
                        activeBanlist,
                        activeRule,
                        profile.currentTimelineDate);
                finish();
            } catch (IOException e) {
                Toast.makeText(this, "导出卡组失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        };
        proceed.run();
    }

    private void launchAiDuel(AiOpponent opponent) {
        DeckValidator.ValidationResult val = DeckValidator.validatePlayerDeck(profile, catalog);
        if (!val.valid) {
            new AlertDialog.Builder(this)
                    .setTitle("RPG 卡组未通过校验")
                    .setMessage(android.text.TextUtils.join("\n", val.errors))
                    .setPositiveButton("去组卡", (d, w) -> {
                        selectTabById(TAB_DECK);
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }

        OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, profile.currentTimelineDate);
        AiDeckGenerator.GeneratedAiDeck aiDeck = AiDeckGenerator.generateDeck(
                catalog, opponent, profile.currentTimelineDate, new Random());
        try {
            File playerYdk = DeckValidator.exportToYdk(
                    repository.getPlayerDeckYdkFile(), profile.activeDeckMain, profile.activeDeckExtra);
            File aiYdk = DeckValidator.exportToYdk(
                    repository.getAiDeckYdkFile(opponent.id), aiDeck.main, aiDeck.extra);

            RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
            if (bridge == null) {
                Toast.makeText(this, "未注册 YGOMobile 决斗桥接器", Toast.LENGTH_LONG).show();
                return;
            }
            RpgSessionManager.beginRpgDuel(opponent);
            bridge.startRpgAiDuel(this, opponent,
                    playerYdk.getAbsolutePath(), aiYdk.getAbsolutePath(),
                    aiDeck.banlist, activeRule, profile.currentTimelineDate);
            finish();
        } catch (IOException e) {
            Toast.makeText(this, "导出卡组失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void launchRandomMatchedDuel(List<AiOpponent> opponents) {
        if (opponents == null || opponents.isEmpty()) {
            Toast.makeText(this, "当前时间节点暂无可匹配的活跃 AI 对手", Toast.LENGTH_SHORT).show();
            return;
        }
        DeckValidator.ValidationResult val = DeckValidator.validatePlayerDeck(profile, catalog);
        if (!val.valid) {
            new AlertDialog.Builder(this)
                    .setTitle("RPG 卡组未通过校验")
                    .setMessage(android.text.TextUtils.join("\n", val.errors))
                    .setPositiveButton("去组卡", (d, w) -> selectTabById(TAB_DECK))
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            Toast.makeText(this, "未注册 YGOMobile 决斗桥接器", Toast.LENGTH_LONG).show();
            return;
        }

        String curDate = profile.currentTimelineDate;
        String eloDate = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolveEloAnchorDate(curDate);
        RpgProfile.PlayerDeckIdentity deckId = profile.resolveActivePlayerDeckIdentity();
        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple playerCal =
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(deckId.key, eloDate);
        int playerElo = playerCal != null ? playerCal.benchmarkElo : 1500;

        Random rng = new Random();
        double[] matchProbs = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator
                .computeMatchmakingProbabilities(opponents, playerElo, eloDate);
        AiOpponent matched = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator
                .pickRandomMatchedOpponent(opponents, playerElo, eloDate, rng);
        if (matched == null) {
            Toast.makeText(this, "未能匹配到对手，请稍后再试", Toast.LENGTH_SHORT).show();
            return;
        }

        double matchedProb = 0.0;
        for (int i = 0; i < opponents.size() && i < matchProbs.length; i++) {
            if (matched.id.equals(opponents.get(i).id)) {
                matchedProb = matchProbs[i];
                break;
            }
        }
        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple oppCal =
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(matched.id, eloDate);
        int oppElo = oppCal != null ? oppCal.benchmarkElo : 1500;
        RpgDiagLog.log("RANDOM_DUEL", "match date=" + curDate + " eloDate=" + eloDate
                + " deck=" + deckId.key + " playerElo=" + playerElo
                + " matched=" + matched.id + " matchedElo=" + oppElo
                + " hybridProb=" + String.format(java.util.Locale.US, "%.1f%%", matchedProb * 100.0)
                + " pool=" + opponents.size());

        OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, curDate);
        AiDeckGenerator.GeneratedAiDeck aiDeck = AiDeckGenerator.generateDeck(catalog, matched, curDate, rng);
        RpgSessionManager.PreScoredRandomMatch preScored = null;
        try {
            File playerYdk = DeckValidator.exportToYdk(
                    repository.getPlayerDeckYdkFile(), profile.activeDeckMain, profile.activeDeckExtra);
            File aiYdk = DeckValidator.exportToYdk(
                    repository.getAiDeckYdkFile("random_match"), aiDeck.main, aiDeck.extra);

            // Pre-score a provisional loss & persist immediately BEFORE entering the duel so
            // quitting mid-duel / force-closing the app cannot dodge Elo loss. If the duel
            // finishes with a Win or Draw, onDuelFinished converts this provisional loss into
            // the actual result and recomputes Elo.
            preScored = RpgSessionManager.beginRpgRandomDuelPreScored(profile, matched);
            saveProfileSafe();
            bridge.startRpgAnonymousAiDuel(this, matched, "神秘决斗者",
                    playerYdk.getAbsolutePath(), aiYdk.getAbsolutePath(),
                    aiDeck.banlist, activeRule, curDate);
            finish();
        } catch (IOException e) {
            if (preScored != null) {
                RpgSessionManager.rollbackPreScoredRandomDuel(profile, preScored);
                saveProfileSafe();
            } else {
                RpgSessionManager.cancelActiveRpgDuel();
            }
            Toast.makeText(this, "导出卡组失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            if (preScored != null) {
                RpgSessionManager.rollbackPreScoredRandomDuel(profile, preScored);
                saveProfileSafe();
            } else {
                RpgSessionManager.cancelActiveRpgDuel();
            }
            Toast.makeText(this, "启动随机决斗失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private Map<Integer, Integer> countDeckCards() {
        Map<Integer, Integer> map = new HashMap<>();
        for (Integer id : profile.activeDeckMain) {
            map.put(id, map.getOrDefault(id, 0) + 1);
        }
        for (Integer id : profile.activeDeckExtra) {
            map.put(id, map.getOrDefault(id, 0) + 1);
        }
        return map;
    }

    private LinearLayout makeCardContainer() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1E293B"));
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), Color.parseColor("#334155"));
        ll.setBackground(bg);
        ll.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        ll.setLayoutParams(lp);
        return ll;
    }

    private TextView makeTitleText(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#F8FAFC"));
        tv.setTextSize(14f);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        return tv;
    }

    private TextView makeSubtleText(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#94A3B8"));
        tv.setTextSize(12f);
        tv.setPadding(0, dp(2), 0, 0);
        return tv;
    }

    private Button makeActionButton(String label, String hexBg) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(12f);
        b.setTextColor(Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(hexBg));
        bg.setCornerRadius(dp(6));
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(36));
        lp.setMarginEnd(dp(8));
        b.setLayoutParams(lp);
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setMinHeight(0);
        b.setMinWidth(0);
        return b;
    }

    private LinearLayout makeEqualWeightButtonRow(int topPadDp, Button... buttons) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        row.setPadding(0, dp(topPadDp), 0, 0);
        List<Button> nonNull = new ArrayList<>();
        for (Button b : buttons) {
            if (b != null) nonNull.add(b);
        }
        for (int i = 0; i < nonNull.size(); i++) {
            Button b = nonNull.get(i);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
            if (i < nonNull.size() - 1) {
                lp.setMarginEnd(dp(8));
            }
            b.setLayoutParams(lp);
            b.setPadding(dp(8), 0, dp(8), 0);
            row.addView(b);
        }
        return row;
    }

    private static class ShowdownDeckChoice {
        final String key;
        final String group;
        final String label;
        final String shortName;
        final String fillStyle;
        final List<Integer> main;
        final List<Integer> extra;
        final boolean isPlayerDeck;
        final boolean isActivePlayerDeck;
        final String oppId;
        final String displayName;
        final String subLabel;
        final String tierLabel;
        final int elo;
        final double winRate;
        int aiRank;

        ShowdownDeckChoice(String key, String group, String label, String shortName,
                           String fillStyle, List<Integer> main, List<Integer> extra,
                           boolean isPlayerDeck, boolean isActivePlayerDeck, String oppId,
                           String displayName, String subLabel, String tierLabel,
                           int elo, double winRate) {
            this.key = key;
            this.group = group;
            this.label = label;
            this.shortName = shortName;
            this.fillStyle = fillStyle;
            this.main = main != null ? new ArrayList<>(main) : new ArrayList<>();
            this.extra = extra != null ? new ArrayList<>(extra) : new ArrayList<>();
            this.isPlayerDeck = isPlayerDeck;
            this.isActivePlayerDeck = isActivePlayerDeck;
            this.oppId = oppId;
            this.displayName = displayName != null ? displayName : shortName;
            this.subLabel = subLabel != null ? subLabel : "";
            this.tierLabel = tierLabel != null ? tierLabel : "";
            this.elo = elo;
            this.winRate = winRate;
            this.aiRank = -1;
        }
    }

    private List<ShowdownDeckChoice> buildShowdownChoices() {
        List<ShowdownDeckChoice> list = new ArrayList<>();
        String curDate = profile.currentTimelineDate;
        OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, curDate);
        String curStyle = RpgAiStrategy.resolveStyleForDeck(
                profile.activeDeckAiStyle, profile.activeDeckMain, profile.activeDeckExtra, activeRule);
        String curStyleTag = (profile.activeDeckAiStyle != null && !profile.activeDeckAiStyle.trim().isEmpty())
                ? ("手动:" + RpgAiStrategy.getStyleDisplayName(curStyle))
                : ("自动:" + RpgAiStrategy.getStyleDisplayName(curStyle));
        String curSub = "主 " + profile.activeDeckMain.size()
                + " / 额外 " + profile.activeDeckExtra.size() + " · AI策略 " + curStyleTag;
        RpgProfile.PlayerDeckIdentity activeDeckId = profile.resolveActivePlayerDeckIdentity();
        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple activeDeckCal =
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(activeDeckId.key, curDate);
        String activeEloSuffix = activeDeckCal != null
                ? (" · " + activeDeckCal.getTierLabel() + "档 Elo " + activeDeckCal.benchmarkElo)
                : "";
        list.add(new ShowdownDeckChoice(
                "current",
                "当前卡组",
                "[当前卡组] " + activeDeckId.displayName + "（" + curSub + activeEloSuffix + "）",
                activeDeckId.displayName,
                curStyle,
                profile.activeDeckMain,
                profile.activeDeckExtra,
                true,
                true,
                null,
                "当前编辑：" + activeDeckId.displayName,
                curSub,
                activeDeckCal != null ? activeDeckCal.getTierLabel() : "",
                activeDeckCal != null ? activeDeckCal.benchmarkElo : -1,
                activeDeckCal != null ? activeDeckCal.benchmarkWinRate : 0.0
        ));
        if (profile.savedDecks != null) {
            for (RpgProfile.SavedDeck sd : profile.savedDecks) {
                if (sd == null) continue;
                int m = sd.main != null ? sd.main.size() : 0;
                int e = sd.extra != null ? sd.extra.size() : 0;
                String st = RpgAiStrategy.resolveStyleForDeck(sd.aiStyleOverride, sd.main, sd.extra, activeRule);
                String stTag = (sd.aiStyleOverride != null && !sd.aiStyleOverride.trim().isEmpty())
                        ? ("手动:" + RpgAiStrategy.getStyleDisplayName(st))
                        : ("自动:" + RpgAiStrategy.getStyleDisplayName(st));
                String savedSub = "主 " + m + " / 额外 " + e + " · AI策略 " + stTag;
                RpgProfile.PlayerDeckIdentity sdId = profile.resolveSavedDeckIdentity(sd);
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple sdCal =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(sdId.key, curDate);
                String sdEloSuffix = sdCal != null
                        ? (" · " + sdCal.getTierLabel() + "档 Elo " + sdCal.benchmarkElo)
                        : "";
                list.add(new ShowdownDeckChoice(
                        "saved:" + sd.id,
                        "已保存卡组",
                        "[已保存] " + sd.name + "（" + savedSub + sdEloSuffix + "）",
                        sd.name,
                        st,
                        sd.main,
                        sd.extra,
                        true,
                        false,
                        null,
                        sd.name,
                        savedSub,
                        sdCal != null ? sdCal.getTierLabel() : "",
                        sdCal != null ? sdCal.benchmarkElo : -1,
                        sdCal != null ? sdCal.benchmarkWinRate : 0.0
                ));
            }
        }
        List<AiOpponent> opps = TimelineEngine.getAvailableOpponents(
                AiDeckGenerator.getDemoOpponents(), curDate);
        List<ShowdownDeckChoice> aiChoices = new ArrayList<>();
        for (AiOpponent opp : opps) {
            AiDeckGenerator.GeneratedAiDeck gen = AiDeckGenerator.generateDeck(
                    catalog, opp, curDate, new Random(opp.id.hashCode()));
            String eraDeckTitle = gen.appliedProfile != null && gen.appliedProfile.deckName != null
                    ? gen.appliedProfile.deckName : "";
            String eraName = !eraDeckTitle.isEmpty() ? (" · " + eraDeckTitle) : "";
            String st = (gen.appliedProfile != null && gen.appliedProfile.fillStyle != null)
                    ? gen.appliedProfile.fillStyle
                    : RpgAiStrategy.inferStyleFromDeck(gen.main, gen.extra, activeRule);
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple cal =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(opp.id, curDate);
            int elo = cal != null ? cal.benchmarkElo : 1500;
            double wr = cal != null ? cal.benchmarkWinRate : 50.0;
            String tier = cal != null ? cal.getTierLabel() : "B";
            String sub = !eraDeckTitle.isEmpty()
                    ? eraDeckTitle
                    : ("策略:" + RpgAiStrategy.getStyleDisplayName(st));
            aiChoices.add(new ShowdownDeckChoice(
                    "ai:" + opp.id,
                    "当前时间点 AI 卡组",
                    "[AI] " + opp.name + eraName + "（" + tier + "档 · Elo " + elo
                            + " · 策略:" + RpgAiStrategy.getStyleDisplayName(st) + "）",
                    opp.name,
                    st,
                    gen.main,
                    gen.extra,
                    false,
                    false,
                    opp.id,
                    opp.name,
                    sub,
                    tier,
                    elo,
                    wr
            ));
        }
        Collections.sort(aiChoices, (a, b) -> {
            int cmp = Integer.compare(b.elo, a.elo);
            if (cmp != 0) return cmp;
            cmp = Double.compare(b.winRate, a.winRate);
            if (cmp != 0) return cmp;
            return a.key.compareTo(b.key);
        });
        for (int i = 0; i < aiChoices.size(); i++) {
            aiChoices.get(i).aiRank = i + 1;
        }
        list.addAll(aiChoices);
        return list;
    }

    private ShowdownDeckChoice findShowdownChoice(List<ShowdownDeckChoice> list, String key, int fallbackIdx) {
        if (key != null) {
            for (ShowdownDeckChoice c : list) {
                if (key.equals(c.key)) return c;
            }
        }
        if (list.isEmpty()) return null;
        return list.get(Math.min(fallbackIdx, list.size() - 1));
    }

    private void showShowdownPickerDialog(final boolean isSideA, final List<ShowdownDeckChoice> choices) {
        List<RpgShowdownDeckPickerDialog.DeckOption> options = new ArrayList<>(choices.size());
        for (ShowdownDeckChoice c : choices) {
            options.add(new RpgShowdownDeckPickerDialog.DeckOption(
                    c.key,
                    c.isPlayerDeck,
                    c.isActivePlayerDeck,
                    c.oppId,
                    c.displayName,
                    c.subLabel,
                    c.tierLabel,
                    c.elo,
                    c.winRate,
                    c.aiRank
            ));
        }
        String curDate = profile.currentTimelineDate;
        boolean isCustomElo = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.isEffectiveSnapshotCustom(curDate);
        RpgShowdownDeckPickerDialog.show(
                this,
                isSideA,
                curDate,
                isCustomElo,
                options,
                showdownKeyA,
                showdownKeyB,
                pickedKey -> {
                    if (isSideA) showdownKeyA = pickedKey;
                    else showdownKeyB = pickedKey;
                    renderCurrentTab();
                });
    }

    private void runRealOcgShowdownBatch(final ShowdownDeckChoice choiceA,
                                         final ShowdownDeckChoice choiceB,
                                         final int gameCount) {
        if (choiceA == null || choiceB == null) return;
        if (choiceA.main.size() < 5 || choiceB.main.size() < 5) {
            Toast.makeText(this, "双方主卡组均需至少 5 张卡片才能开始对战", Toast.LENGTH_LONG).show();
            return;
        }
        final RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            Toast.makeText(this, "未注册 YGOMobile 决斗引擎桥接器", Toast.LENGTH_LONG).show();
            return;
        }
        final OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, profile.currentTimelineDate);
        final TextView tvProg = makeSubtleText("正在初始化真实 ocgcore 引擎…\n进度：0 / " + gameCount);
        tvProg.setPadding(dp(20), dp(14), dp(20), dp(10));
        tvProg.setTextColor(Color.parseColor("#E2E8F0"));
        final AlertDialog progDlg = new AlertDialog.Builder(this)
                .setTitle("⚔️ 真实 ocgcore " + gameCount + " 局 AI 对决")
                .setView(tvProg)
                .setCancelable(false)
                .show();

        new Thread(() -> {
            final RpgAiAutoDuelModels.BatchResult res = bridge.runHeadlessOcgBatch(
                    catalog,
                    choiceA.label, choiceA.main, choiceA.extra, choiceA.fillStyle,
                    choiceB.label, choiceB.main, choiceB.extra, choiceB.fillStyle,
                    activeRule,
                    profile.currentTimelineDate,
                    gameCount,
                    (done, total, wA, wB, dr) -> runOnUiThread(() -> tvProg.setText(
                            "真实 ocgcore 引擎对战中（双方均为 OCG 专属 AI）\n"
                                    + "进度：" + done + " / " + total + " 局\n"
                                    + "当前比分：A 胜 " + wA + " · B 胜 " + wB + " · 平 " + dr)),
                    new Random());
            runOnUiThread(() -> {
                if (progDlg.isShowing()) progDlg.dismiss();
                if (res == null) {
                    Toast.makeText(this, "ocgcore 引擎未就绪，请稍后再试", Toast.LENGTH_LONG).show();
                    return;
                }
                lastShowdownReport = res;
                Toast.makeText(this,
                        "已完成 " + res.totalGames + " 局真实 ocgcore AI 对决（耗时 " + res.elapsedMs + "ms）",
                        Toast.LENGTH_SHORT).show();
                renderCurrentTab();
            });
        }, "RpgOcgShowdownBatch").start();
    }

    private LinearLayout makeShowdownSideRow(final boolean isSideA,
                                             final ShowdownDeckChoice choice,
                                             final List<ShowdownDeckChoice> allChoices) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable rowBg = new GradientDrawable();
        rowBg.setColor(Color.parseColor("#0F172A"));
        rowBg.setCornerRadius(dp(10));
        rowBg.setStroke(dp(1), isSideA ? Color.parseColor("#1E3A5F") : Color.parseColor("#3B246B"));
        row.setBackground(rowBg);
        row.setPadding(dp(8), dp(7), dp(10), dp(7));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(6);
        row.setLayoutParams(rlp);

        TextView sidePill = new TextView(this);
        sidePill.setText(isSideA ? "A方" : "B方");
        sidePill.setTextColor(Color.parseColor("#F8FAFC"));
        sidePill.setTextSize(10.5f);
        sidePill.setTypeface(null, android.graphics.Typeface.BOLD);
        GradientDrawable spBg = new GradientDrawable();
        spBg.setColor(isSideA ? Color.parseColor("#0284C7") : Color.parseColor("#7C3AED"));
        spBg.setCornerRadius(dp(6));
        sidePill.setBackground(spBg);
        sidePill.setPadding(dp(6), dp(3), dp(6), dp(3));
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.setMarginEnd(dp(8));
        sidePill.setLayoutParams(spLp);
        row.addView(sidePill);

        if (choice != null && choice.oppId != null && !choice.oppId.isEmpty()) {
            ImageView av = new ImageView(this);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(34), dp(34));
            alp.setMarginEnd(dp(8));
            av.setLayoutParams(alp);
            av.setScaleType(ImageView.ScaleType.CENTER_CROP);
            av.setPadding(dp(1), dp(1), dp(1), dp(1));
            av.setBackground(RpgCardArtLoader.createAvatarPlaceholderDrawable());
            RpgCardArtLoader.loadOpponentAvatarInto(this, av, choice.oppId);
            row.addView(av);
        }

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvName = new TextView(this);
        tvName.setText(choice != null ? choice.displayName : "未选择");
        tvName.setTextColor(Color.parseColor("#F8FAFC"));
        tvName.setTextSize(13f);
        tvName.setTypeface(null, android.graphics.Typeface.BOLD);
        tvName.setSingleLine(true);
        tvName.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvName);

        if (choice != null && !choice.subLabel.isEmpty()) {
            TextView tvSub = new TextView(this);
            tvSub.setText(choice.subLabel);
            tvSub.setTextColor(Color.parseColor("#94A3B8"));
            tvSub.setTextSize(10.5f);
            tvSub.setSingleLine(true);
            tvSub.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(tvSub);
        }
        row.addView(info);

        if (choice != null && !choice.isPlayerDeck && choice.elo > 0) {
            TextView tvBadge = new TextView(this);
            tvBadge.setText(choice.tierLabel + " · " + choice.elo);
            tvBadge.setTextSize(11f);
            tvBadge.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
            int tc = "S".equals(choice.tierLabel) ? Color.parseColor("#FBBF24")
                    : ("A".equals(choice.tierLabel) ? Color.parseColor("#34D399")
                    : ("B".equals(choice.tierLabel) ? Color.parseColor("#38BDF8")
                    : ("C".equals(choice.tierLabel) ? Color.parseColor("#A78BFA")
                    : Color.parseColor("#94A3B8"))));
            tvBadge.setTextColor(tc);
            GradientDrawable bBg = new GradientDrawable();
            bBg.setColor((tc & 0x00FFFFFF) | 0x24000000);
            bBg.setCornerRadius(dp(6));
            tvBadge.setBackground(bBg);
            tvBadge.setPadding(dp(7), dp(3), dp(7), dp(3));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.setMarginStart(dp(6));
            tvBadge.setLayoutParams(bLp);
            row.addView(tvBadge);
        }

        row.setOnClickListener(v -> showShowdownPickerDialog(isSideA, allChoices));
        return row;
    }

    // ==================== TAB 7: REAL OCGCORE AI SHOWDOWN ====================
    private void renderAiShowdownTab() {
        List<ShowdownDeckChoice> choices = buildShowdownChoices();
        int firstAiIdx = choices.size() > 1 ? choices.size() - 1 : 0;
        for (int i = 0; i < choices.size(); i++) {
            if (!choices.get(i).isPlayerDeck) {
                firstAiIdx = i;
                break;
            }
        }
        final ShowdownDeckChoice choiceA = findShowdownChoice(choices, showdownKeyA, 0);
        final ShowdownDeckChoice choiceB = findShowdownChoice(choices, showdownKeyB, firstAiIdx);
        if (choiceA != null) showdownKeyA = choiceA.key;
        if (choiceB != null) showdownKeyB = choiceB.key;

        layoutTabActions.addView(makeSubtleText("⚔️ 真实 ocgcore 引擎 AI 对决 · 双方均由专属 OCG AI 策略操控（自选卡组自动识别流派），支持批量测胜率或 3D 实况观战"));

        LinearLayout pickerCard = makeCardContainer();
        pickerCard.addView(makeTitleText("选择对战双方卡组（时间轴：" + profile.currentTimelineDate + "）"));
        pickerCard.addView(makeShowdownSideRow(true, choiceA, choices));
        pickerCard.addView(makeShowdownSideRow(false, choiceB, choices));

        Button pickABtn = makeActionButton("选择 A 方", "#0284C7");
        pickABtn.setOnClickListener(v -> showShowdownPickerDialog(true, choices));

        Button pickBBtn = makeActionButton("选择 B 方", "#7C3AED");
        pickBBtn.setOnClickListener(v -> showShowdownPickerDialog(false, choices));

        Button swapBtn = makeActionButton("🔄 互换", "#475569");
        swapBtn.setOnClickListener(v -> {
            String tmp = showdownKeyA;
            showdownKeyA = showdownKeyB;
            showdownKeyB = tmp;
            renderCurrentTab();
        });
        pickerCard.addView(makeEqualWeightButtonRow(8, pickABtn, pickBBtn, swapBtn));

        Button run20Btn = makeActionButton("⚡ 20 局真引擎", "#059669");
        run20Btn.setOnClickListener(v -> runRealOcgShowdownBatch(choiceA, choiceB, 20));

        Button run100Btn = makeActionButton("🔥 100 局真引擎", "#D97706");
        run100Btn.setOnClickListener(v -> runRealOcgShowdownBatch(choiceA, choiceB, 100));

        Button spectateBtn = makeActionButton("👁️ 3D实况观战", "#DC2626");
        spectateBtn.setOnClickListener(v -> {
            if (choiceA == null || choiceB == null) return;
            if (choiceA.main.size() < 5 || choiceB.main.size() < 5) {
                Toast.makeText(this, "双方主卡组均需至少 5 张卡片才能开始观战", Toast.LENGTH_LONG).show();
                return;
            }
            RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
            if (bridge == null) {
                Toast.makeText(this, "未注册 YGOMobile 决斗桥接器", Toast.LENGTH_LONG).show();
                return;
            }
            OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, profile.currentTimelineDate);
            bridge.startRpgAiSpectateDuel(
                    this,
                    choiceA.shortName, choiceA.main, choiceA.extra, choiceA.fillStyle,
                    choiceB.shortName, choiceB.main, choiceB.extra, choiceB.fillStyle,
                    activeRule,
                    profile.currentTimelineDate,
                    TAB_AI_SHOWDOWN);
            finish();
        });

        pickerCard.addView(makeEqualWeightButtonRow(8, run20Btn, run100Btn));
        pickerCard.addView(makeEqualWeightButtonRow(6, spectateBtn));
        layoutContent.addView(pickerCard);

        if (lastShowdownReport != null) {
            RpgAiAutoDuelModels.BatchResult r = lastShowdownReport;
            LinearLayout resCard = makeCardContainer();
            TextView resTitle = makeTitleText(String.format(Locale.US,
                    "📊 %d 局真实 ocgcore 对决结果（%s · %s）",
                    r.totalGames, r.timelineDate, r.appliedRule != null ? r.appliedRule.name : ""));
            resTitle.setTextColor(Color.parseColor("#38BDF8"));
            resCard.addView(resTitle);

            TextView aTv = makeSubtleText(String.format(Locale.US,
                    "A 方胜率：%.1f%%（%d 胜 / %d 局 · AI策略:%s）— %s",
                    r.getSideAWinRate(), r.sideAWins, r.totalGames,
                    RpgAiStrategy.getStyleDisplayName(r.sideAStyle), r.sideAName));
            aTv.setTextColor(Color.parseColor("#34D399"));
            resCard.addView(aTv);

            TextView bTv = makeSubtleText(String.format(Locale.US,
                    "B 方胜率：%.1f%%（%d 胜 / %d 局 · AI策略:%s）— %s",
                    r.getSideBWinRate(), r.sideBWins, r.totalGames,
                    RpgAiStrategy.getStyleDisplayName(r.sideBStyle), r.sideBName));
            bTv.setTextColor(Color.parseColor("#F87171"));
            resCard.addView(bTv);

            resCard.addView(makeSubtleText(String.format(Locale.US,
                    "平局：%d 局 · 平均回合数：%.1f · 耗时：%d ms",
                    r.draws, r.avgTurns, r.elapsedMs)));
            resCard.addView(makeSubtleText(String.format(Locale.US,
                    "先后攻拆分（50/50 交替）：A 先攻胜率 %.1f%%（%d/%d） · A 后攻胜率 %.1f%%（%d/%d）",
                    r.getSideAFirstWinRate(), r.sideAFirstWins, r.sideAFirstGames,
                    r.getSideASecondWinRate(), r.sideASecondWins, r.sideASecondGames)));
            resCard.addView(makeSubtleText("说明：由真实 ocgcore 引擎 + 专属 OCG AI 实战演算，不计入战绩也不发放代币。"));

            if (r.sampleLastResult != null || (r.allGameLogs != null && !r.allGameLogs.isEmpty())) {
                Button sampleBtn = null;
                if (r.sampleLastResult != null && r.sampleLastResult.replayFilePath != null) {
                    sampleBtn = makeActionButton("🎬 3D回放样本(第" + r.totalGames + "局)", "#0284C7");
                    sampleBtn.setOnClickListener(v -> launchNative3dReplay(r.sampleLastResult, TAB_AI_SHOWDOWN));
                }
                int loggedGames = (r.allGameLogs != null && !r.allGameLogs.isEmpty())
                        ? r.allGameLogs.size() : 1;
                String exportLabel = loggedGames > 1
                        ? ("💾 导出全部" + loggedGames + "局日志")
                        : "💾 导出样本日志";
                Button copyAllLogBtn = makeActionButton(exportLabel, "#475569");
                copyAllLogBtn.setOnClickListener(v -> exportShowdownBatchLog(r));
                resCard.addView(makeEqualWeightButtonRow(8, sampleBtn, copyAllLogBtn));
            }
            layoutContent.addView(resCard);
        }

        // ===== Full-Environment AI Ladder: Swiss+Elo (O(N log N)) & Full Round-Robin =====
        List<AiOpponent> unlockedOpps = TimelineEngine.getAvailableOpponents(
                AiDeckGenerator.getDemoOpponents(), profile.currentTimelineDate);
        List<RoundRobinLeagueEngine.PlayerDeckEntry> selectedPlayerDecks = collectSelectedValidLadderPlayerDecks();
        int savedTotalCount = profile.savedDecks != null ? profile.savedDecks.size() : 0;
        int contestantCount = unlockedOpps.size() + selectedPlayerDecks.size();
        int swissRounds = RoundRobinLeagueEngine.recommendedSwissRounds(contestantCount);
        int swissGames = swissRounds * (contestantCount / 2) * RoundRobinLeagueEngine.DEFAULT_SWISS_GAMES_PER_PAIR;
        int rrPairs = contestantCount * (contestantCount - 1) / 2;
        int rrGames = rrPairs * RoundRobinLeagueEngine.DEFAULT_GAMES_PER_PAIR;

        OcgRuleSet ladderRule = TimelineEngine.getActiveRuleSet(catalog, profile.currentTimelineDate);
        String playerDeckSummary;
        if (selectedPlayerDecks.isEmpty()) {
            playerDeckSummary = "（未勾选合规自组卡组，仅 AI 参赛 · 可点下方选择自组卡组与AI策略）";
        } else {
            List<String> names = new ArrayList<>();
            for (RoundRobinLeagueEngine.PlayerDeckEntry e : selectedPlayerDecks) {
                String effSt = RpgAiStrategy.resolveStyleForDeck(e.aiStyleOverride, e.main, e.extra, ladderRule);
                String deckSuffix = (!e.deckName.isEmpty() && !"已存卡组".equals(e.deckName))
                        ? ("(" + e.deckName + ")") : "";
                names.add(e.name + deckSuffix + "[" + RpgAiStrategy.getStyleDisplayName(effSt) + "]");
            }
            playerDeckSummary = " + " + selectedPlayerDecks.size() + " 套自组【" + TextUtils.join("、", names) + "】";
        }

        LinearLayout leagueCard = makeCardContainer();
        TextView leagueTitle = makeTitleText("🏆 全环境天梯赛 · 瑞士轮积分 / 全量循环赛");
        leagueTitle.setTextColor(Color.parseColor("#FBBF24"));
        leagueCard.addView(leagueTitle);
        leagueCard.addView(makeSubtleText(String.format(Locale.US,
                "现环境（%s）已解锁 %d 位 AI%s → 共 %d 名选手。\n"
                        + "• 瑞士轮天梯（推荐）：全局最小权完美匹配撮合对手，%d 轮×每组 %d 局（1先1后消除先后手偏差，共 %d 局），广覆盖交手+相近名次加赛，用 Bradley-Terry 全局最大似然模型解算 Elo、误差 ±SE 与动态 S~D 评级！\n"
                        + "• 全量循环赛：所有选手两两打满 %d 局（%d 组 / %d 局），同步产出胜场榜与 Elo 积分。",
                profile.currentTimelineDate,
                unlockedOpps.size(),
                playerDeckSummary,
                contestantCount,
                swissRounds, RoundRobinLeagueEngine.DEFAULT_SWISS_GAMES_PER_PAIR, swissGames,
                RoundRobinLeagueEngine.DEFAULT_GAMES_PER_PAIR, rrPairs, rrGames)));

        Button selectDecksBtn = makeActionButton(
                "📋 选择参赛卡组与 AI 策略（已选 " + selectedPlayerDecks.size() + " 套自组 · 已存 " + savedTotalCount + " 套）",
                "#2563EB");
        LinearLayout.LayoutParams selLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        selLp.topMargin = dp(8);
        selectDecksBtn.setLayoutParams(selLp);
        selectDecksBtn.setOnClickListener(v -> openLadderDeckSelectorDialog());
        leagueCard.addView(selectDecksBtn);

        Button startSwissBtn = makeActionButton(
                "⚡ 瑞士轮天梯 (" + swissGames + "局)", "#059669");
        startSwissBtn.setOnClickListener(v -> startLeagueFlow(RoundRobinLeagueEngine.MODE_SWISS_ELO));

        Button startRrBtn = makeActionButton(
                "🏆 全量循环赛 (" + rrGames + "局)", "#D97706");
        startRrBtn.setOnClickListener(v -> startLeagueFlow(RoundRobinLeagueEngine.MODE_ROUND_ROBIN));

        leagueCard.addView(makeEqualWeightButtonRow(8, startSwissBtn, startRrBtn));
        layoutContent.addView(leagueCard);

        if (lastLeagueResult != null && !lastLeagueResult.standings.isEmpty()) {
            renderLeagueStandingsCard(lastLeagueResult);
        }
    }

    private boolean isSavedDeckIdenticalToActive(RpgProfile.SavedDeck saved) {
        if (saved == null || profile.activeDeckId == null || !profile.activeDeckId.equals(saved.id)) {
            return false;
        }
        List<Integer> sm = saved.main != null ? saved.main : java.util.Collections.emptyList();
        List<Integer> se = saved.extra != null ? saved.extra : java.util.Collections.emptyList();
        List<Integer> am = profile.activeDeckMain != null ? profile.activeDeckMain : java.util.Collections.emptyList();
        List<Integer> ae = profile.activeDeckExtra != null ? profile.activeDeckExtra : java.util.Collections.emptyList();
        return sm.equals(am) && se.equals(ae);
    }

    private List<RoundRobinLeagueEngine.PlayerDeckEntry> collectSelectedValidLadderPlayerDecks() {
        List<RoundRobinLeagueEngine.PlayerDeckEntry> entries = new ArrayList<>();
        if (ladderIncludeActiveDeck) {
            DeckValidator.ValidationResult activeVal = DeckValidator.validatePlayerDeck(profile, catalog);
            if (activeVal.valid) {
                RpgProfile.SavedDeck activeSaved = profile.findSavedDeck(profile.activeDeckId);
                String playerDeckLabel = activeSaved != null ? activeSaved.name : "当前编辑卡组";
                entries.add(new RoundRobinLeagueEngine.PlayerDeckEntry(
                        "player_deck",
                        "我的卡组",
                        playerDeckLabel,
                        profile.activeDeckMain,
                        profile.activeDeckExtra,
                        profile.activeDeckAiStyle));
            }
        }
        if (profile.savedDecks != null) {
            for (RpgProfile.SavedDeck saved : profile.savedDecks) {
                if (saved == null || saved.id == null || !selectedLadderSavedDeckIds.contains(saved.id)) continue;
                DeckValidator.ValidationResult val = DeckValidator.validateDeck(
                        saved.main, saved.extra, catalog, profile.currentTimelineDate, profile.collection);
                if (val.valid) {
                    String deckTitle = saved.name != null && !saved.name.trim().isEmpty()
                            ? saved.name.trim() : "已存卡组";
                    entries.add(new RoundRobinLeagueEngine.PlayerDeckEntry(
                            "player_saved_" + saved.id,
                            "自组 · " + deckTitle,
                            "已存卡组",
                            saved.main,
                            saved.extra,
                            saved.aiStyleOverride));
                }
            }
        }
        return entries;
    }

    private String formatAiStrategyButtonLabel(String styleOverride, String inferredStyle) {
        if (styleOverride != null && !styleOverride.trim().isEmpty()
                && RpgAiStrategy.SUPPORTED_STYLES.contains(styleOverride.trim())) {
            return "🧠 AI策略：手动指定 · " + RpgAiStrategy.getStyleDisplayName(styleOverride.trim()) + "  ▾";
        }
        return "🧠 AI策略：自动识别（" + RpgAiStrategy.getStyleDisplayName(inferredStyle) + "）  ▾";
    }

    private void openAiStylePickerDialog(String deckTitle,
                                         String currentOverride,
                                         String inferredStyle,
                                         final java.util.function.Consumer<String> onPicked) {
        final List<String> codes = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        codes.add(null);
        labels.add("🤖 自动识别（当前识别：" + RpgAiStrategy.getStyleDisplayName(inferredStyle) + "）");
        int checkedIdx = 0;
        String curNorm = currentOverride != null ? currentOverride.trim() : "";
        for (String styleCode : RpgAiStrategy.PLAYER_SELECTABLE_STYLES) {
            codes.add(styleCode);
            labels.add(RpgAiStrategy.getStyleDisplayName(styleCode) + "（" + styleCode + "）");
            if (styleCode.equals(curNorm)) {
                checkedIdx = codes.size() - 1;
            }
        }
        final int[] chosen = new int[]{checkedIdx};
        new AlertDialog.Builder(this)
                .setTitle("🧠 选择 AI 策略 · " + deckTitle)
                .setSingleChoiceItems(labels.toArray(new String[0]), checkedIdx, (d, which) -> {
                    chosen[0] = which;
                    if (onPicked != null && which >= 0 && which < codes.size()) {
                        onPicked.accept(codes.get(which));
                    }
                    d.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void openLadderDeckSelectorDialog() {
        final OcgRuleSet activeRule = TimelineEngine.getActiveRuleSet(catalog, profile.currentTimelineDate);
        final DeckValidator.ValidationResult activeVal = DeckValidator.validatePlayerDeck(profile, catalog);
        final RpgProfile.SavedDeck activeSaved = profile.findSavedDeck(profile.activeDeckId);
        final String activeLabel = activeSaved != null ? activeSaved.name : "当前编辑卡组";

        final boolean[] tempIncludeActive = new boolean[]{ladderIncludeActiveDeck && activeVal.valid};
        final java.util.Set<String> tempSavedIds = new java.util.LinkedHashSet<>(selectedLadderSavedDeckIds);
        final String[] tempActiveStyle = new String[]{profile.activeDeckAiStyle};
        final Map<String, String> tempSavedStyles = new java.util.LinkedHashMap<>();
        if (profile.savedDecks != null) {
            for (RpgProfile.SavedDeck sd : profile.savedDecks) {
                if (sd != null && sd.id != null) {
                    tempSavedStyles.put(sd.id, sd.aiStyleOverride);
                }
            }
        }

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#0F172A"));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(12), dp(14), dp(10));
        scroll.addView(body);

        TextView intro = makeSubtleText("勾选要加入 " + profile.currentTimelineDate
                + " 天梯排位的自组卡组，并可为每套卡组单独指定 AI 策略（保存后同步作用于天梯、1v1 对决与托管快战）：");
        intro.setTextColor(Color.parseColor("#CBD5E1"));
        body.addView(intro);

        final android.widget.CheckBox cbActive = new android.widget.CheckBox(this);
        final Map<String, android.widget.CheckBox> savedCheckboxes = new java.util.LinkedHashMap<>();
        final Map<String, Boolean> savedValidMap = new HashMap<>();
        final Map<String, Boolean> savedMirrorActiveMap = new HashMap<>();

        // Quick action row: 全选合规 / 仅当前 / 仅 AI
        Button btnSelectAllValid = makeActionButton("✅ 全选合规", "#059669");
        Button btnOnlyActive = makeActionButton("🃏 仅当前", "#2563EB");
        Button btnOnlyAi = makeActionButton("🤖 仅 AI", "#475569");
        body.addView(makeEqualWeightButtonRow(8, btnSelectAllValid, btnOnlyActive, btnOnlyAi));

        // Section 1: Current Active Deck
        TextView secActive = makeTitleText("当前卡组");
        secActive.setTextSize(13f);
        secActive.setTextColor(Color.parseColor("#FDE68A"));
        secActive.setPadding(0, dp(10), 0, dp(4));
        body.addView(secActive);

        LinearLayout activeBox = new LinearLayout(this);
        activeBox.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable actBg = new GradientDrawable();
        actBg.setColor(Color.parseColor("#1E293B"));
        actBg.setCornerRadius(dp(8));
        actBg.setStroke(dp(1), Color.parseColor(activeVal.valid ? "#3B82F6" : "#475569"));
        activeBox.setBackground(actBg);
        activeBox.setPadding(dp(10), dp(8), dp(10), dp(8));

        cbActive.setText("⭐ 我的当前卡组：" + activeLabel);
        cbActive.setTextColor(Color.parseColor(activeVal.valid ? "#F8FAFC" : "#64748B"));
        cbActive.setTextSize(13f);
        cbActive.setEnabled(activeVal.valid);
        cbActive.setChecked(tempIncludeActive[0]);
        cbActive.setOnCheckedChangeListener((btn, checked) -> tempIncludeActive[0] = checked);
        activeBox.addView(cbActive);

        final String activeInferred = RpgAiStrategy.inferStyleFromDeck(
                profile.activeDeckMain, profile.activeDeckExtra, activeRule);
        String activeSub;
        if (activeVal.valid) {
            activeSub = "主卡组 " + profile.activeDeckMain.size() + " 张"
                    + (profile.activeDeckExtra.isEmpty() ? "" : (" · 额外 " + profile.activeDeckExtra.size() + " 张"));
        } else {
            activeSub = "⚠ 未通过当期校验：" + (activeVal.errors.isEmpty() ? "卡组不合规" : activeVal.errors.get(0));
        }
        TextView tvActiveSub = makeSubtleText(activeSub);
        tvActiveSub.setTextColor(Color.parseColor(activeVal.valid ? "#86EFAC" : "#FCA5A5"));
        tvActiveSub.setPadding(dp(28), dp(2), 0, 0);
        activeBox.addView(tvActiveSub);

        if (activeVal.valid) {
            final Button btnActiveStyle = makeActionButton(
                    formatAiStrategyButtonLabel(tempActiveStyle[0], activeInferred),
                    tempActiveStyle[0] != null && !tempActiveStyle[0].isEmpty() ? "#7C3AED" : "#334155");
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(34));
            slp.topMargin = dp(6);
            slp.leftMargin = dp(24);
            btnActiveStyle.setLayoutParams(slp);
            btnActiveStyle.setTextSize(11.5f);
            btnActiveStyle.setOnClickListener(v -> openAiStylePickerDialog(
                    activeLabel, tempActiveStyle[0], activeInferred, picked -> {
                        tempActiveStyle[0] = picked;
                        btnActiveStyle.setText(formatAiStrategyButtonLabel(picked, activeInferred));
                        GradientDrawable dBg = new GradientDrawable();
                        dBg.setColor(Color.parseColor(picked != null ? "#7C3AED" : "#334155"));
                        dBg.setCornerRadius(dp(6));
                        btnActiveStyle.setBackground(dBg);
                    }));
            activeBox.addView(btnActiveStyle);
        }
        body.addView(activeBox);

        // Section 2: Saved Decks
        int savedCount = profile.savedDecks != null ? profile.savedDecks.size() : 0;
        TextView secSaved = makeTitleText("已存储卡组（" + savedCount + " 套）");
        secSaved.setTextSize(13f);
        secSaved.setTextColor(Color.parseColor("#38BDF8"));
        secSaved.setPadding(0, dp(12), 0, dp(4));
        body.addView(secSaved);

        if (savedCount == 0) {
            TextView noSaved = makeSubtleText("暂无已存储卡组。在「🃏 组卡」页点击「💾 保存卡组」即可保存多套卡组并同时加入天梯排位！");
            noSaved.setPadding(dp(4), dp(4), dp(4), dp(6));
            body.addView(noSaved);
        } else {
            for (final RpgProfile.SavedDeck saved : profile.savedDecks) {
                if (saved == null || saved.id == null) continue;
                DeckValidator.ValidationResult sval = DeckValidator.validateDeck(
                        saved.main, saved.extra, catalog, profile.currentTimelineDate, profile.collection);
                boolean isMirror = isSavedDeckIdenticalToActive(saved);
                savedValidMap.put(saved.id, sval.valid);
                savedMirrorActiveMap.put(saved.id, isMirror);
                if (!sval.valid) {
                    tempSavedIds.remove(saved.id);
                }

                LinearLayout itemBox = new LinearLayout(this);
                itemBox.setOrientation(LinearLayout.VERTICAL);
                GradientDrawable itemBg = new GradientDrawable();
                itemBg.setColor(Color.parseColor("#1E293B"));
                itemBg.setCornerRadius(dp(8));
                itemBg.setStroke(dp(1), Color.parseColor(sval.valid ? "#334155" : "#451A1A"));
                itemBox.setBackground(itemBg);
                itemBox.setPadding(dp(10), dp(8), dp(10), dp(8));
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                ilp.topMargin = dp(6);
                itemBox.setLayoutParams(ilp);

                android.widget.CheckBox cb = new android.widget.CheckBox(this);
                final String deckDisplayName = saved.name != null && !saved.name.trim().isEmpty()
                        ? saved.name.trim() : "未命名卡组";
                String title = deckDisplayName + (isMirror ? "（与当前卡组内容一致）" : "");
                cb.setText(title);
                cb.setTextColor(Color.parseColor(sval.valid ? "#F8FAFC" : "#64748B"));
                cb.setTextSize(13f);
                cb.setEnabled(sval.valid);
                cb.setChecked(sval.valid && tempSavedIds.contains(saved.id));
                cb.setOnCheckedChangeListener((btn, checked) -> {
                    if (checked) tempSavedIds.add(saved.id);
                    else tempSavedIds.remove(saved.id);
                });
                savedCheckboxes.put(saved.id, cb);
                itemBox.addView(cb);

                final String savedInferred = RpgAiStrategy.inferStyleFromDeck(saved.main, saved.extra, activeRule);
                String sub;
                if (sval.valid) {
                    int mSz = saved.main != null ? saved.main.size() : 0;
                    int eSz = saved.extra != null ? saved.extra.size() : 0;
                    sub = "主卡组 " + mSz + " 张"
                            + (eSz > 0 ? (" · 额外 " + eSz + " 张") : "")
                            + (saved.savedAtDate != null ? (" · 存自 " + saved.savedAtDate) : "");
                } else {
                    sub = "⚠ 当期不可参赛：" + (sval.errors.isEmpty() ? "卡组不合规" : sval.errors.get(0));
                }
                TextView tvSub = makeSubtleText(sub);
                tvSub.setTextColor(Color.parseColor(sval.valid ? "#93C5FD" : "#FCA5A5"));
                tvSub.setPadding(dp(28), dp(2), 0, 0);
                itemBox.addView(tvSub);

                if (sval.valid) {
                    String curOv = tempSavedStyles.get(saved.id);
                    final Button btnSavedStyle = makeActionButton(
                            formatAiStrategyButtonLabel(curOv, savedInferred),
                            curOv != null && !curOv.isEmpty() ? "#7C3AED" : "#334155");
                    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, dp(34));
                    slp.topMargin = dp(6);
                    slp.leftMargin = dp(24);
                    btnSavedStyle.setLayoutParams(slp);
                    btnSavedStyle.setTextSize(11.5f);
                    btnSavedStyle.setOnClickListener(v -> openAiStylePickerDialog(
                            deckDisplayName, tempSavedStyles.get(saved.id), savedInferred, picked -> {
                                tempSavedStyles.put(saved.id, picked);
                                btnSavedStyle.setText(formatAiStrategyButtonLabel(picked, savedInferred));
                                GradientDrawable dBg = new GradientDrawable();
                                dBg.setColor(Color.parseColor(picked != null ? "#7C3AED" : "#334155"));
                                dBg.setCornerRadius(dp(6));
                                btnSavedStyle.setBackground(dBg);
                            }));
                    itemBox.addView(btnSavedStyle);
                }
                body.addView(itemBox);
            }
        }

        btnSelectAllValid.setOnClickListener(v -> {
            if (activeVal.valid) {
                cbActive.setChecked(true);
            }
            for (Map.Entry<String, android.widget.CheckBox> e : savedCheckboxes.entrySet()) {
                String id = e.getKey();
                boolean valid = Boolean.TRUE.equals(savedValidMap.get(id));
                boolean isMirror = Boolean.TRUE.equals(savedMirrorActiveMap.get(id));
                // Avoid double-entering the exact same deck twice when active deck is already checked
                boolean shouldCheck = valid && !(activeVal.valid && isMirror);
                e.getValue().setChecked(shouldCheck);
            }
        });
        btnOnlyActive.setOnClickListener(v -> {
            if (activeVal.valid) cbActive.setChecked(true);
            for (android.widget.CheckBox cb : savedCheckboxes.values()) {
                cb.setChecked(false);
            }
        });
        btnOnlyAi.setOnClickListener(v -> {
            cbActive.setChecked(false);
            for (android.widget.CheckBox cb : savedCheckboxes.values()) {
                cb.setChecked(false);
            }
        });

        new AlertDialog.Builder(this)
                .setTitle("📋 选择参赛卡组与 AI 策略")
                .setView(scroll)
                .setPositiveButton("确定", (d, w) -> {
                    ladderIncludeActiveDeck = tempIncludeActive[0];
                    selectedLadderSavedDeckIds.clear();
                    selectedLadderSavedDeckIds.addAll(tempSavedIds);
                    profile.activeDeckAiStyle = tempActiveStyle[0];
                    if (profile.savedDecks != null) {
                        for (RpgProfile.SavedDeck sd : profile.savedDecks) {
                            if (sd != null && sd.id != null && tempSavedStyles.containsKey(sd.id)) {
                                sd.aiStyleOverride = tempSavedStyles.get(sd.id);
                            }
                        }
                    }
                    saveProfileSafe();
                    renderCurrentTab();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void startLeagueFlow(final String mode) {
        final RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            Toast.makeText(this, "未注册 YGOMobile 决斗引擎桥接器", Toast.LENGTH_LONG).show();
            return;
        }
        List<RoundRobinLeagueEngine.PlayerDeckEntry> selectedPlayerDecks = collectSelectedValidLadderPlayerDecks();
        if (!selectedPlayerDecks.isEmpty()) {
            runLeague(mode, selectedPlayerDecks, null, 0);
            return;
        }
        // User explicitly unchecked everything or active deck is invalid: confirm before running AI-only
        DeckValidator.ValidationResult val = DeckValidator.validatePlayerDeck(profile, catalog);
        boolean hasSaved = profile.savedDecks != null && !profile.savedDecks.isEmpty();
        if (!ladderIncludeActiveDeck && selectedLadderSavedDeckIds.isEmpty()) {
            // User explicitly chose AI-only in the deck selector
            runLeague(mode, java.util.Collections.emptyList(), null, 0);
            return;
        }
        String errText = val.valid
                ? "当前未勾选任何合规自组卡组。"
                : TextUtils.join("\n", val.errors);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(val.valid ? "未勾选自组卡组" : "当前 RPG 卡组未通过校验")
                .setMessage(errText + "\n\n是否选择已存储卡组、先去组卡，或仅运行现环境所有 AI 之间的天梯赛？")
                .setPositiveButton("仅 AI 参赛", (d, w) -> runLeague(mode, java.util.Collections.emptyList(), null, 0))
                .setNegativeButton("取消", null);
        if (hasSaved) {
            b.setNeutralButton("选已存卡组", (d, w) -> openLadderDeckSelectorDialog());
        } else {
            b.setNeutralButton("去组卡", (d, w) -> selectTabById(TAB_DECK));
        }
        b.show();
    }

    private void appendExtraSwissRounds(final RoundRobinLeagueEngine.LeagueResult baseResult, final int extraRounds) {
        if (baseResult == null || baseResult.standings == null || baseResult.standings.size() < 2) return;
        runLeague(RoundRobinLeagueEngine.MODE_SWISS_ELO, java.util.Collections.emptyList(), baseResult, extraRounds);
    }

    private void runLeague(final String mode,
                           final List<RoundRobinLeagueEngine.PlayerDeckEntry> selectedPlayerDecks,
                           final RoundRobinLeagueEngine.LeagueResult appendBase,
                           final int extraSwissRounds) {
        final RpgDuelHostBridge bridge = RpgSessionManager.getHostBridge();
        if (bridge == null) {
            Toast.makeText(this, "未注册 YGOMobile 决斗引擎桥接器", Toast.LENGTH_LONG).show();
            return;
        }
        final boolean isSwiss = RoundRobinLeagueEngine.MODE_SWISS_ELO.equals(mode);
        final boolean isAppending = isSwiss && appendBase != null && extraSwissRounds > 0;
        final String curDate = isAppending ? appendBase.timelineDate : profile.currentTimelineDate;
        final OcgRuleSet activeRule = isAppending && appendBase.ruleSet != null
                ? appendBase.ruleSet
                : TimelineEngine.getActiveRuleSet(catalog, curDate);

        final List<RoundRobinLeagueEngine.Participant> participants;
        if (isAppending) {
            participants = new ArrayList<>(appendBase.standings);
        } else {
            long deckSeed = ("rpg_ladder_deck_" + curDate).hashCode() * 31L + 19990204L;
            participants = RoundRobinLeagueEngine.buildParticipants(
                    catalog, curDate, activeRule,
                    selectedPlayerDecks,
                    new Random(deckSeed));
        }

        if (participants.size() < 2) {
            Toast.makeText(this, "参赛选手不足 2 名，无法开启赛事", Toast.LENGTH_SHORT).show();
            return;
        }

        final int gamesPerPair = isSwiss
                ? RoundRobinLeagueEngine.DEFAULT_SWISS_GAMES_PER_PAIR
                : RoundRobinLeagueEngine.DEFAULT_GAMES_PER_PAIR;
        final int swissRoundsToRun = isAppending
                ? extraSwissRounds
                : RoundRobinLeagueEngine.recommendedSwissRounds(participants.size());
        final int totalPairsThisRun = isSwiss
                ? (swissRoundsToRun * (participants.size() / 2))
                : (participants.size() * (participants.size() - 1) / 2);
        final int totalGamesThisRun = totalPairsThisRun * gamesPerPair;
        final AtomicBoolean cancelFlag = new AtomicBoolean(false);
        final long startMs = System.currentTimeMillis();

        LinearLayout dlgBody = new LinearLayout(this);
        dlgBody.setOrientation(LinearLayout.VERTICAL);
        dlgBody.setPadding(dp(20), dp(14), dp(20), dp(10));

        final ProgressBar progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(Math.max(1, totalGamesThisRun));
        progressBar.setProgress(0);
        dlgBody.addView(progressBar);

        final TextView tvStatus = makeSubtleText(String.format(Locale.US,
                "准备就绪：%d 名选手 · 本次 %d 组对阵 · 共 %d 局\n正在启动真实 ocgcore 引擎…",
                participants.size(), totalPairsThisRun, totalGamesThisRun));
        tvStatus.setTextColor(Color.parseColor("#E2E8F0"));
        tvStatus.setPadding(0, dp(10), 0, 0);
        dlgBody.addView(tvStatus);

        String dlgTitle = isAppending
                ? ("⚡ 追加 " + extraSwissRounds + " 轮瑞士轮（提升积分精度）")
                : (isSwiss ? "⚡ 全环境瑞士轮天梯赛进行中" : "🏆 全环境 AI 循环赛进行中");
        final AlertDialog progDlg = new AlertDialog.Builder(this)
                .setTitle(dlgTitle)
                .setView(dlgBody)
                .setCancelable(false)
                .setNegativeButton("取消", (d, w) -> cancelFlag.set(true))
                .show();

        new Thread(() -> {
            RoundRobinLeagueEngine.ProgressListener listener = (doneGames, totGames, donePairs, totPairs, label) -> {
                final long sec = (System.currentTimeMillis() - startMs) / 1000L;
                runOnUiThread(() -> {
                    progressBar.setProgress(doneGames);
                    int pct = totGames > 0 ? (doneGames * 100 / totGames) : 0;
                    tvStatus.setText(String.format(Locale.US,
                            "进度：%d / %d 局（%d%%）· 第 %d / %d 组 · 已耗时 %ds\n当前对阵：%s",
                            doneGames, totGames, pct,
                            Math.min(donePairs + 1, totPairs), totPairs, sec, label));
                });
            };
            final RoundRobinLeagueEngine.LeagueResult result = isSwiss
                    ? RoundRobinLeagueEngine.runSwissLadder(
                            catalog, bridge, participants, activeRule, curDate,
                            swissRoundsToRun, gamesPerPair,
                            isAppending ? appendBase.roundsPlayed : 0,
                            isAppending ? appendBase.elapsedMs : 0L,
                            listener, cancelFlag, new Random())
                    : RoundRobinLeagueEngine.runRoundRobin(
                            catalog, bridge, participants, activeRule, curDate,
                            gamesPerPair, listener, cancelFlag, new Random());

            runOnUiThread(() -> {
                if (progDlg.isShowing()) progDlg.dismiss();
                if (result.completedGames > 0) {
                    lastLeagueResult = result;
                    String modeName = result.isSwissMode() ? "瑞士轮天梯" : "全量循环赛";
                    String msg = result.cancelled
                            ? (modeName + "已取消（累计 " + result.completedGames + " 局，展示当前排名）")
                            : String.format(Locale.US, "%s完成！累计 %d 局（耗时 %.1fs）",
                            modeName, result.completedGames, result.elapsedMs / 1000.0);
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                    renderCurrentTab();
                } else {
                    Toast.makeText(this, "赛事已取消", Toast.LENGTH_SHORT).show();
                }
            });
        }, "RpgAiLadderLeague").start();
    }

    private void renderLeagueStandingsCard(final RoundRobinLeagueEngine.LeagueResult res) {
        LinearLayout card = makeCardContainer();
        String headerText = res.isSwissMode()
                ? String.format(Locale.US,
                "⚡ 瑞士轮天梯积分榜（%s · %d名选手 · %d轮/%d局 · %.1fs）%s",
                res.timelineDate, res.standings.size(), res.roundsPlayed,
                res.completedGames, res.elapsedMs / 1000.0, res.cancelled ? " [已取消]" : "")
                : String.format(Locale.US,
                "🏅 全量循环赛排行榜（%s · %d名选手 · %d/%d局 · %.1fs）%s",
                res.timelineDate, res.standings.size(), res.completedGames,
                res.totalGames, res.elapsedMs / 1000.0, res.cancelled ? " [已取消]" : "");
        TextView title = makeTitleText(headerText);
        title.setTextColor(Color.parseColor("#38BDF8"));
        card.addView(title);
        card.addView(makeSubtleText(res.isSwissMode()
                ? "按 Bradley-Terry 全局天梯积分（Elo，基准 1500，自动计入对手强度 SOS）排名 · 点任意选手查对阵明细"
                : "按总胜场数降序排名（同时显示 Bradley-Terry Elo 积分与 S~D 评级 · 点任意选手查对阵明细）"));

        Map<String, RoundRobinLeagueEngine.Participant> byId = new HashMap<>();
        for (RoundRobinLeagueEngine.Participant p : res.standings) {
            byId.put(p.id, p);
        }

        for (int i = 0; i < res.standings.size(); i++) {
            final int rank = i + 1;
            final RoundRobinLeagueEngine.Participant p = res.standings.get(i);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setColor(Color.parseColor(p.isPlayer ? "#1E3A5F" : "#0F172A"));
            rowBg.setCornerRadius(dp(8));
            rowBg.setStroke(dp(p.isPlayer ? 2 : 1),
                    Color.parseColor(p.isPlayer ? "#F59E0B" : "#334155"));
            row.setBackground(rowBg);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(6);
            row.setLayoutParams(rlp);

            String rankBadge;
            if (rank == 1) rankBadge = "🥇 #1";
            else if (rank == 2) rankBadge = "🥈 #2";
            else if (rank == 3) rankBadge = "🥉 #3";
            else rankBadge = "#" + rank;

            LinearLayout leftCol = new LinearLayout(this);
            leftCol.setOrientation(LinearLayout.VERTICAL);
            leftCol.setGravity(Gravity.CENTER_HORIZONTAL);
            leftCol.setMinimumWidth(dp(50));
            TextView tvRank = new TextView(this);
            tvRank.setText(rankBadge);
            tvRank.setTextSize(12f);
            tvRank.setTypeface(null, android.graphics.Typeface.BOLD);
            tvRank.setTextColor(Color.parseColor(rank <= 3 ? "#FBBF24" : "#94A3B8"));
            leftCol.addView(tvRank);

            String tier = p.getTierLabel();
            TextView tvTier = new TextView(this);
            tvTier.setText(tier + "级");
            tvTier.setTextSize(10f);
            tvTier.setTypeface(null, android.graphics.Typeface.BOLD);
            String tierColor;
            if ("S".equals(tier)) tierColor = "#F43F5E";
            else if ("A".equals(tier)) tierColor = "#F59E0B";
            else if ("B".equals(tier)) tierColor = "#38BDF8";
            else if ("C".equals(tier)) tierColor = "#34D399";
            else tierColor = "#94A3B8";
            tvTier.setTextColor(Color.parseColor(tierColor));
            leftCol.addView(tvTier);
            row.addView(leftCol);

            LinearLayout infoCol = new LinearLayout(this);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            infoLp.setMarginStart(dp(6));
            infoCol.setLayoutParams(infoLp);
            TextView tvName = makeTitleText((p.isPlayer ? "⭐ " : "") + p.name);
            tvName.setTextSize(13f);
            if (p.isPlayer) tvName.setTextColor(Color.parseColor("#FDE68A"));
            infoCol.addView(tvName);

            String sub = (!p.deckName.isEmpty() ? p.deckName + " · " : "")
                    + RpgAiStrategy.getStyleDisplayName(p.style);
            TextView tvSub = makeSubtleText(sub);
            tvSub.setTextSize(11f);
            infoCol.addView(tvSub);
            row.addView(infoCol);

            LinearLayout statCol = new LinearLayout(this);
            statCol.setOrientation(LinearLayout.VERTICAL);
            statCol.setGravity(Gravity.END);
            double wr = p.getWinRatePercent();
            TextView tvMainStat = new TextView(this);
            tvMainStat.setText(String.format(Locale.US, "Elo %d ±%d · %.1f%%",
                    p.eloRating, p.eloStdError, wr));
            tvMainStat.setTextSize(12f);
            tvMainStat.setTypeface(null, android.graphics.Typeface.BOLD);
            tvMainStat.setTextColor(Color.parseColor(
                    p.eloRating >= 1580 ? "#34D399" : (p.eloRating >= 1450 ? "#FBBF24" : "#F87171")));
            statCol.addView(tvMainStat);

            String rec = p.wins + "胜" + p.losses + "负"
                    + (p.draws > 0 ? (p.draws + "平") : "")
                    + " · 对手" + p.avgOpponentElo;
            TextView tvRec = makeSubtleText(rec);
            tvRec.setTextSize(10.5f);
            statCol.addView(tvRec);
            row.addView(statCol);

            row.setOnClickListener(v -> showLeagueParticipantDetail(rank, p, byId));
            card.addView(row);
        }

        Button copyBtn = makeActionButton("📋 复制榜单", "#0284C7");
        copyBtn.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("rpg_ai_ladder", res.formatPlainTextReport()));
                Toast.makeText(this, "已复制天梯排行榜到剪贴板", Toast.LENGTH_SHORT).show();
            }
        });
        if (res.isSwissMode() && res.timelineDate.equals(profile.currentTimelineDate)) {
            int addRounds = RoundRobinLeagueEngine.DEFAULT_SWISS_APPEND_ROUNDS;
            int addGames = addRounds * (res.standings.size() / 2) * RoundRobinLeagueEngine.DEFAULT_SWISS_GAMES_PER_PAIR;
            Button moreSwissBtn = makeActionButton("➕ 追加" + addRounds + "轮 (+" + addGames + "局)", "#059669");
            moreSwissBtn.setOnClickListener(v -> appendExtraSwissRounds(res, addRounds));
            card.addView(makeEqualWeightButtonRow(10, moreSwissBtn, copyBtn));
        } else {
            Button rerunBtn = makeActionButton("🔄 再赛一轮", "#059669");
            rerunBtn.setOnClickListener(v -> startLeagueFlow(res.mode));
            card.addView(makeEqualWeightButtonRow(10, copyBtn, rerunBtn));
        }

        layoutContent.addView(card);
    }

    private void showLeagueParticipantDetail(int rank,
                                             RoundRobinLeagueEngine.Participant p,
                                             Map<String, RoundRobinLeagueEngine.Participant> byId) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US,
                "第 %d 名 · [%s级] 天梯积分 Elo %d ±%d（对手均分 SOS %d）\n",
                rank, p.getTierLabel(), p.eloRating, p.eloStdError, p.avgOpponentElo));
        sb.append(String.format(Locale.US,
                "总战绩：%d 胜 %d 负 %d 平（胜率 %.1f%% · 平均 %.1f 回合）\n",
                p.wins, p.losses, p.draws, p.getWinRatePercent(), p.getAvgTurns()));
        if (!p.deckName.isEmpty()) {
            sb.append("使用卡组：").append(p.deckName).append("\n");
        }
        sb.append("AI 策略：").append(RpgAiStrategy.getStyleDisplayName(p.style)).append("\n\n");
        sb.append("--- 交手战绩明细 ---\n");
        for (Map.Entry<String, int[]> e : p.headToHead.entrySet()) {
            RoundRobinLeagueEngine.Participant opp = byId.get(e.getKey());
            String oppName = opp != null
                    ? ((opp.isPlayer ? "⭐ " : "") + opp.name + " (Elo " + opp.eloRating + ")")
                    : e.getKey();
            int[] h = e.getValue();
            int tot = h[0] + h[1] + h[2];
            double rate = tot > 0 ? (h[0] * 100.0 / tot) : 0.0;
            sb.append(String.format(Locale.US, "• vs %s：%d胜 %d负%s (%.0f%%)\n",
                    oppName, h[0], h[1], h[2] > 0 ? (" " + h[2] + "平") : "", rate));
        }
        new AlertDialog.Builder(this)
                .setTitle((p.isPlayer ? "⭐ " : "") + p.name + " · 天梯战绩明细")
                .setMessage(sb.toString().trim())
                .setPositiveButton("知道了", null)
                .show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
