package cn.garymb.ygomobile.rpg.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import cn.garymb.ygomobile.rpg.engine.AiDeckGenerator;
import cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator;
import cn.garymb.ygomobile.rpg.model.AiOpponent;
import cn.garymb.ygomobile.rpg.model.OcgBanlist;
import cn.garymb.ygomobile.rpg.model.OcgEvent;
import cn.garymb.ygomobile.rpg.model.OcgPack;
import cn.garymb.ygomobile.rpg.model.OcgRuleSet;
import cn.garymb.ygomobile.rpg.model.RpgCatalog;
import cn.garymb.ygomobile.rpg.util.RpgDiagLog;

/**
 * Interactive dark-themed multi-series Elo timeline chart modal for the AI Duel tab.
 *
 * <p>Displays historical Bradley-Terry Elo trajectories across all calibrated OCG meta milestones
 * with smooth monotone cubic splines, touch-to-scrub date inspection, scope/preset filters,
 * and tap-to-toggle / long-press-to-solo opponent legend chips.
 */
public final class RpgAiEloTrendDialog {

    static final String PRESET_TOP5 = "TOP5";
    static final String PRESET_TOP10 = "TOP10";
    static final String PRESET_PLAYER = "PLAYER";
    static final String PRESET_CANON = "CANON";
    static final String PRESET_ALL = "ALL";

    private static final Set<String> CANON_CHARACTER_OPPONENTS = new HashSet<>(Arrays.asList(
            "ai_vol1_yugi",
            "ai_starter_kaiba",
            "ai_weekend_challenger",
            "ai_bandit_keith",
            "ai_pegasus"
    ));

    /** Curated high-contrast dark-mode palette keyed by opponent ID for visual stability. */
    private static final Map<String, Integer> OPPONENT_COLORS = buildOpponentColors();

    /** Concise display names for legend chips and scrubbed readout pills. */
    private static final Map<String, String> SHORT_NAMES = buildShortNames();

    private static final int[] FALLBACK_PALETTE = new int[]{
            0xFF38BDF8, 0xFFFBBF24, 0xFF34D399, 0xFFFB7185,
            0xFFA78BFA, 0xFFFB923C, 0xFF2DD4BF, 0xFFE879F9,
            0xFFA3E635, 0xFF818CF8, 0xFFF472B6, 0xFF60A5FA
    };

    private RpgAiEloTrendDialog() {}

    private static Map<String, Integer> buildOpponentColors() {
        Map<String, Integer> m = new HashMap<>();
        m.put("ai_vol1_yugi", 0xFFFBBF24);          // Royal Gold (Yugi)
        m.put("ai_starter_kaiba", 0xFF38BDF8);      // Ice Blue (Kaiba)
        m.put("ai_weekend_challenger", 0xFFFB923C); // Flame Orange (Joey)
        m.put("ai_bandit_keith", 0xFFEF4444);       // Crimson (Bandit Keith)
        m.put("ai_pegasus", 0xFFE879F9);            // Illusion Magenta (Pegasus)
        m.put("ai_burn_mage", 0xFFFB7185);          // Coral Rose (Burn)
        m.put("ai_equip_beat", 0xFF34D399);         // Emerald (Equip Beat)
        m.put("ai_flip_control", 0xFF2DD4BF);       // Teal (Flip Control)
        m.put("ai_virus_control", 0xFFA78BFA);      // Dark Violet (Virus Control)
        m.put("ai_exodia_master", 0xFFFDE047);      // Sunburst Yellow (Exodia)
        m.put("ai_mill_morphing", 0xFF22D3EE);      // Electric Cyan (Deck Destruction)
        m.put("ai_fusion_stein", 0xFFC084FC);       // Cyber Purple (Stein Fusion)
        m.put("ai_hand_control", 0xFF818CF8);       // Indigo (Hand Control)
        m.put("ai_tokyo_dome", 0xFFF43F5E);         // Ruby Red (Tokyo Dome 1999)
        m.put("ai_asia_champ_2000", 0xFF10B981);    // Champion Green (Asia Champ 2000)
        m.put("ai_street_novice", 0xFF94A3B8);      // Cool Slate (Street Novice)
        m.put("ai_shop_regular", 0xFF64748B);       // Muted Steel (Shop Regular)
        return m;
    }

    private static Map<String, String> buildShortNames() {
        Map<String, String> m = new HashMap<>();
        m.put("ai_vol1_yugi", "暗游戏");
        m.put("ai_starter_kaiba", "海马濑人");
        m.put("ai_weekend_challenger", "城之内克也");
        m.put("ai_bandit_keith", "盗贼基斯");
        m.put("ai_pegasus", "贝卡斯");
        m.put("ai_burn_mage", "火焰烧血");
        m.put("ai_equip_beat", "装备重击");
        m.put("ai_flip_control", "反转控制");
        m.put("ai_virus_control", "死毒暗控");
        m.put("ai_exodia_master", "艾克佐迪亚");
        m.put("ai_mill_morphing", "变形壶削卡");
        m.put("ai_fusion_stein", "科学怪人融合");
        m.put("ai_hand_control", "削手三神器");
        m.put("ai_tokyo_dome", "巨蛋决赛(限)");
        m.put("ai_asia_champ_2000", "亚洲冠军(限)");
        m.put("ai_street_novice", "街边新人");
        m.put("ai_shop_regular", "卡牌屋阿健");
        return m;
    }

    private static final int[] PLAYER_DECK_PALETTE = new int[]{
            0xFF34D399, 0xFFFBBF24, 0xFFF472B6, 0xFF22D3EE, 0xFFA3E635, 0xFFFB923C
    };

    private static int getOpponentColor(String oppId) {
        if (cn.garymb.ygomobile.rpg.model.RpgProfile.isPlayerDeckId(oppId)) {
            int idx = Math.abs(oppId.hashCode()) % PLAYER_DECK_PALETTE.length;
            return PLAYER_DECK_PALETTE[idx];
        }
        Integer c = OPPONENT_COLORS.get(oppId);
        if (c != null) return c;
        int idx = Math.abs(oppId != null ? oppId.hashCode() : 0) % FALLBACK_PALETTE.length;
        return FALLBACK_PALETTE[idx];
    }

    private static String getShortName(String oppId, Map<String, String> fallbackNames) {
        if (cn.garymb.ygomobile.rpg.model.RpgProfile.isPlayerDeckId(oppId)) {
            String full = fallbackNames != null ? fallbackNames.get(oppId) : null;
            if (full == null || full.trim().isEmpty()) {
                full = EraBountyCalibrator.getPlayerDeckDisplayName(oppId);
            }
            return "⭐ " + (full != null && !full.trim().isEmpty() ? full.trim() : "玩家卡组");
        }
        String s = SHORT_NAMES.get(oppId);
        if (s != null) return s;
        String full = fallbackNames.get(oppId);
        return full != null ? full : oppId;
    }

    public static void show(final Activity activity,
                            final RpgCatalog catalog,
                            final String currentTimelineDate) {
        if (activity == null) return;

        final List<EraBountyCalibrator.EloTimelineSnapshot> allSnapshots =
                EraBountyCalibrator.getEloHistorySnapshots(null);
        if (allSnapshots.isEmpty()) return;

        final String safeCurDate = (currentTimelineDate != null && !currentTimelineDate.trim().isEmpty())
                ? currentTimelineDate.trim()
                : allSnapshots.get(allSnapshots.size() - 1).date;

        final List<EraBountyCalibrator.EloTimelineSnapshot> currentSnapshots =
                EraBountyCalibrator.getEloHistorySnapshots(safeCurDate);

        final Map<String, String> fullOpponentNames = new HashMap<>();
        for (AiOpponent opp : AiDeckGenerator.getDemoOpponents()) {
            fullOpponentNames.put(opp.id, opp.name);
        }
        fullOpponentNames.putAll(EraBountyCalibrator.getAllPlayerDeckDisplayNames());

        final Map<String, String> dateEventSummaries = buildMilestoneDescriptions(catalog);

        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        final DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        final boolean isLandscape = dm.widthPixels > dm.heightPixels;

        // Mutable UI state inside dialog
        final DialogState state = new DialogState();
        // If current date only has 1 milestone (e.g. 1999-02-04), default to Full Timeline so trends are immediately visible
        state.fullTimeline = currentSnapshots.size() < 2
                || currentSnapshots.size() == allSnapshots.size();
        state.activePreset = PRESET_TOP5;
        state.snapshots = state.fullTimeline ? allSnapshots : currentSnapshots;
        int initialScrub = state.snapshots.size() - 1;
        for (int i = state.snapshots.size() - 1; i >= 0; i--) {
            if (state.snapshots.get(i).date.compareTo(safeCurDate) <= 0) {
                initialScrub = i;
                break;
            }
        }
        state.scrubIndex = initialScrub;
        state.selectedIds = new LinkedHashSet<>(resolvePresetIds(state.snapshots, state.scrubIndex, state.activePreset));
        state.focusedId = null;

        final boolean hasAnyPlayerDecksInTimeline = !collectPlayerDeckIds(allSnapshots).isEmpty();
        RpgDiagLog.log("ELO_CHART", "show curDate=" + safeCurDate
                + " fullTimeline=" + state.fullTimeline
                + " snapshots=" + state.snapshots.size()
                + " preset=" + state.activePreset
                + " hasPlayerDecks=" + hasAnyPlayerDecksInTimeline
                + " selected=" + state.selectedIds.size());

        // Root modal container
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(Color.parseColor("#0B1120"));
        rootBg.setCornerRadius(dp(activity, 16));
        rootBg.setStroke(dp(activity, 1), Color.parseColor("#334155"));
        root.setBackground(rootBg);
        root.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12));

        // 1. Header bar (Title + Subtitle + Top-right Close button)
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = new TextView(activity);
        tvTitle.setText("📈 选手 Elo 历史趋势图");
        tvTitle.setTextColor(Color.parseColor("#F8FAFC"));
        tvTitle.setTextSize(16.5f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        titleCol.addView(tvTitle);

        TextView tvSub = new TextView(activity);
        tvSub.setText(hasAnyPlayerDecksInTimeline
                ? "AI 循环赛 + ⭐玩家牌组 Bradley-Terry Elo · 滑动查看任意节点"
                : "实测循环赛 Bradley-Terry Elo · 滑动图表查看任意历史节点");
        tvSub.setTextColor(Color.parseColor("#94A3B8"));
        tvSub.setTextSize(11.5f);
        tvSub.setPadding(0, dp(activity, 2), 0, 0);
        titleCol.addView(tvSub);
        header.addView(titleCol);

        TextView btnClose = new TextView(activity);
        btnClose.setText("✕");
        btnClose.setTextColor(Color.parseColor("#CBD5E1"));
        btnClose.setTextSize(15f);
        btnClose.setTypeface(null, Typeface.BOLD);
        btnClose.setGravity(Gravity.CENTER);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setColor(Color.parseColor("#1E293B"));
        closeBg.setCornerRadius(dp(activity, 16));
        closeBg.setStroke(dp(activity, 1), Color.parseColor("#334155"));
        btnClose.setBackground(closeBg);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(dp(activity, 32), dp(activity, 32));
        closeLp.setMarginStart(dp(activity, 8));
        btnClose.setLayoutParams(closeLp);
        btnClose.setOnClickListener(v -> dialog.dismiss());
        header.addView(btnClose);
        root.addView(header);

        // 2. Scrollable body (so landscape and small phones never clip legend or controls)
        ScrollView scroll = new ScrollView(activity);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(activity, 8), 0, dp(activity, 4));
        scroll.addView(body);
        root.addView(scroll);

        // 2a. Controls bar Row 1: Timeline scope toggle (截至当前 / 全时间线)
        final HorizontalScrollView scopeScroll = new HorizontalScrollView(activity);
        scopeScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout scopeRow = new LinearLayout(activity);
        scopeRow.setOrientation(LinearLayout.HORIZONTAL);
        scopeRow.setGravity(Gravity.CENTER_VERTICAL);
        scopeScroll.addView(scopeRow);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.bottomMargin = dp(activity, 6);
        scopeScroll.setLayoutParams(sLp);
        body.addView(scopeScroll);

        // 2b. Controls bar Row 2: Contestant count / preset pills (Top 5 / Top 10 / 原著角色 / 全部选手)
        HorizontalScrollView presetScroll = new HorizontalScrollView(activity);
        presetScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout presetRow = new LinearLayout(activity);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetRow.setGravity(Gravity.CENTER_VERTICAL);
        presetScroll.addView(presetRow);
        LinearLayout.LayoutParams pRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pRowLp.bottomMargin = dp(activity, 8);
        presetScroll.setLayoutParams(pRowLp);
        body.addView(presetScroll);

        // 2b. Live Scrub Readout Card
        LinearLayout readoutCard = new LinearLayout(activity);
        readoutCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable roBg = new GradientDrawable();
        roBg.setColor(Color.parseColor("#111C31"));
        roBg.setCornerRadius(dp(activity, 10));
        roBg.setStroke(dp(activity, 1), Color.parseColor("#1E293B"));
        readoutCard.setBackground(roBg);
        readoutCard.setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8));
        LinearLayout.LayoutParams roLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        roLp.bottomMargin = dp(activity, 8);
        readoutCard.setLayoutParams(roLp);

        LinearLayout roTopRow = new LinearLayout(activity);
        roTopRow.setOrientation(LinearLayout.HORIZONTAL);
        roTopRow.setGravity(Gravity.CENTER_VERTICAL);

        final TextView tvScrubDate = new TextView(activity);
        tvScrubDate.setTextColor(Color.parseColor("#FDE68A"));
        tvScrubDate.setTextSize(13f);
        tvScrubDate.setTypeface(null, Typeface.BOLD);
        roTopRow.addView(tvScrubDate);

        final TextView tvScrubEvent = new TextView(activity);
        tvScrubEvent.setTextColor(Color.parseColor("#94A3B8"));
        tvScrubEvent.setTextSize(11.5f);
        tvScrubEvent.setSingleLine(true);
        tvScrubEvent.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams evLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        evLp.setMarginStart(dp(activity, 8));
        tvScrubEvent.setLayoutParams(evLp);
        roTopRow.addView(tvScrubEvent);
        readoutCard.addView(roTopRow);

        HorizontalScrollView roChipsScroll = new HorizontalScrollView(activity);
        roChipsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams roChipsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        roChipsLp.topMargin = dp(activity, 6);
        roChipsScroll.setLayoutParams(roChipsLp);
        final LinearLayout roChipsRow = new LinearLayout(activity);
        roChipsRow.setOrientation(LinearLayout.HORIZONTAL);
        roChipsRow.setGravity(Gravity.CENTER_VERTICAL);
        roChipsScroll.addView(roChipsRow);
        readoutCard.addView(roChipsScroll);
        body.addView(readoutCard);

        // 2c. Main Interactive Chart View
        int chartHeightPx = isLandscape
                ? Math.max(dp(activity, 195), Math.round(dm.heightPixels * 0.44f))
                : Math.min(dp(activity, 310), Math.max(dp(activity, 240), Math.round(dm.heightPixels * 0.36f)));

        final EloTrendChartView chartView = new EloTrendChartView(activity);
        LinearLayout.LayoutParams chartLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, chartHeightPx);
        chartLp.bottomMargin = dp(activity, 8);
        chartView.setLayoutParams(chartLp);
        body.addView(chartView);

        // 2d. Leaderboard table header bar + beautified 5-column ranking/selection table
        LinearLayout legendHeader = new LinearLayout(activity);
        legendHeader.setOrientation(LinearLayout.HORIZONTAL);
        legendHeader.setGravity(Gravity.CENTER_VERTICAL);
        legendHeader.setPadding(dp(activity, 2), dp(activity, 2), dp(activity, 2), dp(activity, 6));

        final TextView tvLegendHint = new TextView(activity);
        tvLegendHint.setText("点击行切换曲线 · 长按单独高亮");
        tvLegendHint.setTextColor(Color.parseColor("#94A3B8"));
        tvLegendHint.setTextSize(11f);
        tvLegendHint.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        legendHeader.addView(tvLegendHint);

        final TextView tvTableCompare = new TextView(activity);
        tvTableCompare.setTextColor(Color.parseColor("#60A5FA"));
        tvTableCompare.setTextSize(10.5f);
        tvTableCompare.setTypeface(null, Typeface.BOLD);
        legendHeader.addView(tvTableCompare);
        body.addView(legendHeader);

        final LinearLayout legendTableCard = new LinearLayout(activity);
        legendTableCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable tableBg = new GradientDrawable();
        tableBg.setColor(Color.parseColor("#0F172A"));
        tableBg.setCornerRadius(dp(activity, 10));
        tableBg.setStroke(dp(activity, 1), Color.parseColor("#24344D"));
        legendTableCard.setBackground(tableBg);
        legendTableCard.setClipToOutline(true);
        legendTableCard.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(legendTableCard);

        // Refresh lambdas
        final Runnable[] refreshAll = new Runnable[1];

        final Runnable refreshReadout = () -> {
            if (state.snapshots.isEmpty()) return;
            int idx = Math.max(0, Math.min(state.scrubIndex, state.snapshots.size() - 1));
            EraBountyCalibrator.EloTimelineSnapshot snap = state.snapshots.get(idx);
            EraBountyCalibrator.EloTimelineSnapshot prevSnap = idx > 0 ? state.snapshots.get(idx - 1) : null;

            boolean isCustomSnap = EraBountyCalibrator.hasCustomSnapshot(snap.date);
            boolean hasPlayerLive = EraBountyCalibrator.hasDailyLiveSnapshot(snap.date);
            String badgeSuffix = hasPlayerLive ? " ★含玩家" : (isCustomSnap ? " ★已重算" : "");
            tvScrubDate.setText("📅 " + snap.date + badgeSuffix);
            String eventDesc = dateEventSummaries.get(snap.date);
            String countText = "活跃 " + snap.ratings.size() + " 位";
            if (eventDesc != null && !eventDesc.isEmpty()) {
                tvScrubEvent.setText(eventDesc + " · " + countText);
            } else if (hasPlayerLive) {
                tvScrubEvent.setText("当日玩家+AI实时排名 · " + countText);
            } else if (isCustomSnap) {
                tvScrubEvent.setText("全员 AI 循环赛自测 · " + countText);
            } else {
                tvScrubEvent.setText(countText);
            }

            roChipsRow.removeAllViews();
            List<String> displayOrder = new ArrayList<>();
            if (state.focusedId != null && snap.ratings.containsKey(state.focusedId)) {
                displayOrder.add(state.focusedId);
            } else {
                for (String oppId : snap.ratings.keySet()) {
                    if (state.selectedIds.contains(oppId)) {
                        displayOrder.add(oppId);
                    }
                }
            }

            if (displayOrder.isEmpty()) {
                TextView emptyTv = new TextView(activity);
                emptyTv.setText("当前勾选的选手在该日期尚未登场或已退场");
                emptyTv.setTextColor(Color.parseColor("#64748B"));
                emptyTv.setTextSize(11.5f);
                roChipsRow.addView(emptyTv);
                return;
            }

            for (int i = 0; i < displayOrder.size(); i++) {
                String oppId = displayOrder.get(i);
                EraBountyCalibrator.RewardTriple rt = snap.ratings.get(oppId);
                if (rt == null) continue;
                int color = getOpponentColor(oppId);
                String name = getShortName(oppId, fullOpponentNames);
                String deltaStr = "";
                EraBountyCalibrator.EloTimelineSnapshot refPrev = findPreviousSnapshotForParticipant(
                        state.snapshots, idx, oppId);
                if (refPrev != null && refPrev.ratings.containsKey(oppId)) {
                    int diff = rt.benchmarkElo - refPrev.ratings.get(oppId).benchmarkElo;
                    if (diff > 0) deltaStr = " +" + diff;
                    else if (diff < 0) deltaStr = " " + diff;
                }

                LinearLayout pill = new LinearLayout(activity);
                pill.setOrientation(LinearLayout.HORIZONTAL);
                pill.setGravity(Gravity.CENTER_VERTICAL);
                GradientDrawable pBg = new GradientDrawable();
                pBg.setColor(blendAlpha(color, 0x1A));
                pBg.setCornerRadius(dp(activity, 8));
                pBg.setStroke(dp(activity, 1), blendAlpha(color, 0x77));
                pill.setBackground(pBg);
                pill.setPadding(dp(activity, 7), dp(activity, 3), dp(activity, 7), dp(activity, 3));
                LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) pLp.setMarginStart(dp(activity, 6));
                pill.setLayoutParams(pLp);

                View dot = new View(activity);
                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                dotBg.setColor(color);
                dot.setBackground(dotBg);
                LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(activity, 7), dp(activity, 7));
                dLp.setMarginEnd(dp(activity, 5));
                dot.setLayoutParams(dLp);
                pill.addView(dot);

                TextView tvName = new TextView(activity);
                tvName.setText(name + " ");
                tvName.setTextColor(Color.parseColor("#E2E8F0"));
                tvName.setTextSize(11.5f);
                tvName.setTypeface(null, Typeface.BOLD);
                pill.addView(tvName);

                TextView tvTier = new TextView(activity);
                tvTier.setText(rt.getTierLabel());
                tvTier.setTextColor(getTierColor(rt.getTierLabel()));
                tvTier.setTextSize(11f);
                tvTier.setTypeface(null, Typeface.BOLD);
                tvTier.setPadding(0, 0, dp(activity, 4), 0);
                pill.addView(tvTier);

                TextView tvElo = new TextView(activity);
                tvElo.setText(String.format(Locale.US, "%d%s (%.0f%%)",
                        rt.benchmarkElo, deltaStr, rt.benchmarkWinRate));
                tvElo.setTextColor(Color.parseColor("#F8FAFC"));
                tvElo.setTextSize(11.5f);
                pill.addView(tvElo);

                roChipsRow.addView(pill);
            }
        };

        final Runnable rebuildControls = () -> {
            scopeRow.removeAllViews();
            presetRow.removeAllViews();

            boolean hasSeparateCurrent = currentSnapshots.size() >= 2
                    && currentSnapshots.size() < allSnapshots.size();

            if (hasSeparateCurrent) {
                scopeScroll.setVisibility(View.VISIBLE);
                scopeRow.addView(makeFilterPill(activity,
                        "截至当前 (" + safeCurDate.substring(2) + ")",
                        !state.fullTimeline,
                        "#2563EB",
                        v -> {
                            if (!state.fullTimeline) return;
                            state.fullTimeline = false;
                            state.snapshots = currentSnapshots;
                            state.scrubIndex = state.snapshots.size() - 1;
                            state.focusedId = null;
                            if (state.activePreset != null) {
                                state.selectedIds = new LinkedHashSet<>(
                                        resolvePresetIds(state.snapshots, state.scrubIndex, state.activePreset));
                            }
                            RpgDiagLog.log("ELO_CHART", "scope=CURRENT snapshots=" + state.snapshots.size());
                            refreshAll[0].run();
                        }));
                scopeRow.addView(makeFilterPill(activity,
                        "全时间线 (99~00)",
                        state.fullTimeline,
                        "#2563EB",
                        v -> {
                            if (state.fullTimeline) return;
                            state.fullTimeline = true;
                            state.snapshots = allSnapshots;
                            int targetIdx = state.snapshots.size() - 1;
                            for (int i = state.snapshots.size() - 1; i >= 0; i--) {
                                if (state.snapshots.get(i).date.compareTo(safeCurDate) <= 0) {
                                    targetIdx = i;
                                    break;
                                }
                            }
                            state.scrubIndex = targetIdx;
                            state.focusedId = null;
                            if (state.activePreset != null) {
                                state.selectedIds = new LinkedHashSet<>(
                                        resolvePresetIds(state.snapshots, state.scrubIndex, state.activePreset));
                            }
                            RpgDiagLog.log("ELO_CHART", "scope=FULL snapshots=" + state.snapshots.size());
                            refreshAll[0].run();
                        }));
            } else {
                scopeScroll.setVisibility(View.GONE);
            }

            List<String> playerDeckIdsInScope = collectPlayerDeckIds(state.snapshots);
            List<String[]> presets = new ArrayList<>();
            presets.add(new String[]{PRESET_TOP5, "Top 5"});
            presets.add(new String[]{PRESET_TOP10, "Top 10"});
            if (!playerDeckIdsInScope.isEmpty()) {
                presets.add(new String[]{PRESET_PLAYER, "⭐ 我的牌组(" + playerDeckIdsInScope.size() + ")"});
            }
            presets.add(new String[]{PRESET_CANON, "原著角色"});
            presets.add(new String[]{PRESET_ALL, "全部选手"});

            for (final String[] p : presets) {
                final String key = p[0];
                final String label = p[1];
                String pillHex = PRESET_PLAYER.equals(key) ? "#059669" : "#0D9488";
                presetRow.addView(makeFilterPill(activity,
                        label,
                        key.equals(state.activePreset),
                        pillHex,
                        v -> {
                            state.activePreset = key;
                            state.focusedId = null;
                            state.selectedIds = new LinkedHashSet<>(
                                    resolvePresetIds(state.snapshots, state.scrubIndex, key));
                            RpgDiagLog.log("ELO_CHART", "preset=" + key + " selected=" + state.selectedIds.size());
                            refreshAll[0].run();
                        }));
            }
        };

        final Runnable rebuildLegend = () -> {
            legendTableCard.removeAllViews();
            int idx = Math.max(0, Math.min(state.scrubIndex, state.snapshots.size() - 1));
            EraBountyCalibrator.EloTimelineSnapshot snap = state.snapshots.get(idx);
            EraBountyCalibrator.EloTimelineSnapshot prevSnap = idx > 0 ? state.snapshots.get(idx - 1) : null;
            List<OpponentRow> rows = buildRankingRows(state.snapshots, idx);

            if (state.focusedId != null) {
                tvLegendHint.setText("当前高亮单看：" + getShortName(state.focusedId, fullOpponentNames)
                        + " · 点击任意行恢复");
                tvLegendHint.setTextColor(Color.parseColor("#FDE68A"));
            } else {
                tvLegendHint.setText("点击行切换曲线（已选 " + state.selectedIds.size()
                        + "/" + rows.size() + "）· 长按单看");
                tvLegendHint.setTextColor(Color.parseColor("#94A3B8"));
            }
            if (prevSnap != null) {
                tvTableCompare.setText(snap.date.substring(2) + " vs " + prevSnap.date.substring(2));
            } else {
                tvTableCompare.setText("首期榜单 · " + snap.date.substring(2));
            }

            // Table Header Row (crisp dark-mode royal blue gradient bar)
            LinearLayout headerRow = new LinearLayout(activity);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable hdrBg = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{Color.parseColor("#2563EB"), Color.parseColor("#1E40AF")});
            hdrBg.setCornerRadii(new float[]{
                    dp(activity, 9), dp(activity, 9),
                    dp(activity, 9), dp(activity, 9),
                    0f, 0f, 0f, 0f});
            headerRow.setBackground(hdrBg);
            headerRow.setPadding(dp(activity, 6), dp(activity, 8), dp(activity, 8), dp(activity, 8));

            // Placeholder matching left 3.5dp accent stripe width
            View hdrAccentSpacer = new View(activity);
            hdrAccentSpacer.setLayoutParams(new LinearLayout.LayoutParams(dp(activity, 4), dp(activity, 1)));
            headerRow.addView(hdrAccentSpacer);

            headerRow.addView(makeTableHeaderCell(activity, "排名", 0.90f, Gravity.CENTER));
            headerRow.addView(makeTableHeaderCell(activity, "名字", 2.55f, Gravity.START | Gravity.CENTER_VERTICAL));
            headerRow.addView(makeTableHeaderCell(activity, "积分", 1.05f, Gravity.CENTER));
            headerRow.addView(makeTableHeaderCell(activity, "排名变化", 1.15f, Gravity.CENTER));
            headerRow.addView(makeTableHeaderCell(activity, "积分变化", 1.15f, Gravity.CENTER));
            legendTableCard.addView(headerRow);

            boolean shownInactiveDivider = false;
            int activeRowIdx = 0;

            for (final OpponentRow row : rows) {
                if (!row.activeAtScrub && !shownInactiveDivider) {
                    shownInactiveDivider = true;
                    TextView sep = new TextView(activity);
                    sep.setText("以下选手在 " + snap.date + " 未登场或已退场（点击仍可查看历史曲线）");
                    sep.setTextColor(Color.parseColor("#64748B"));
                    sep.setTextSize(10f);
                    sep.setGravity(Gravity.CENTER);
                    sep.setBackgroundColor(Color.parseColor("#0A101E"));
                    sep.setPadding(dp(activity, 8), dp(activity, 5), dp(activity, 8), dp(activity, 5));
                    legendTableCard.addView(sep);
                }

                // Subtle 1px horizontal divider
                View div = new View(activity);
                div.setBackgroundColor(Color.parseColor("#1B2840"));
                div.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
                legendTableCard.addView(div);

                final boolean isPlayerDeck = cn.garymb.ygomobile.rpg.model.RpgProfile.isPlayerDeckId(row.id);
                final boolean selected = state.selectedIds.contains(row.id);
                final boolean focused = row.id.equals(state.focusedId);
                final int color = getOpponentColor(row.id);

                LinearLayout tr = new LinearLayout(activity);
                tr.setOrientation(LinearLayout.HORIZONTAL);
                tr.setGravity(Gravity.CENTER_VERTICAL);
                tr.setMinimumHeight(dp(activity, 38));
                tr.setPadding(dp(activity, 6), dp(activity, 6), dp(activity, 8), dp(activity, 6));

                if (focused) {
                    tr.setBackgroundColor(blendAlpha(color, 0x30));
                } else if (isPlayerDeck && selected) {
                    tr.setBackgroundColor(row.activeAtScrub
                            ? Color.parseColor("#0F2A2E")
                            : Color.parseColor("#0D2126"));
                } else if (isPlayerDeck) {
                    tr.setBackgroundColor(Color.parseColor("#0B1C22"));
                } else if (selected && row.activeAtScrub) {
                    tr.setBackgroundColor((activeRowIdx % 2 == 0)
                            ? Color.parseColor("#111C31")
                            : Color.parseColor("#16243D"));
                } else if (selected) {
                    tr.setBackgroundColor(Color.parseColor("#101A2C"));
                } else {
                    tr.setBackgroundColor((activeRowIdx % 2 == 0)
                            ? Color.parseColor("#0B1220")
                            : Color.parseColor("#0E1626"));
                }
                activeRowIdx++;

                // Left vertical color bar indicating curve selection/focus
                View accentBar = new View(activity);
                GradientDrawable barBg = new GradientDrawable();
                barBg.setCornerRadius(dp(activity, 2));
                if (focused) {
                    barBg.setColor(color);
                } else if (selected) {
                    barBg.setColor(blendAlpha(color, 0xCC));
                } else {
                    barBg.setColor(Color.TRANSPARENT);
                }
                accentBar.setBackground(barBg);
                LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                        dp(activity, 3), dp(activity, 22));
                barLp.setMarginEnd(dp(activity, 3));
                accentBar.setLayoutParams(barLp);
                tr.addView(accentBar);

                // Col 1: 排名 (Rank badge with Gold/Silver/Bronze medal styling for Top 3)
                LinearLayout rankCell = new LinearLayout(activity);
                rankCell.setGravity(Gravity.CENTER);
                rankCell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.90f));
                TextView tvRank = new TextView(activity);
                tvRank.setGravity(Gravity.CENTER);
                tvRank.setTextSize(11.5f);
                tvRank.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                tvRank.setMinWidth(dp(activity, 24));
                tvRank.setPadding(dp(activity, 5), dp(activity, 2), dp(activity, 5), dp(activity, 2));
                if (row.activeAtScrub) {
                    tvRank.setText(String.valueOf(row.rank));
                    GradientDrawable rkBg = new GradientDrawable();
                    rkBg.setCornerRadius(dp(activity, 6));
                    if (row.rank == 1) {
                        rkBg.setColor(Color.parseColor("#38F59E0B"));
                        rkBg.setStroke(dp(activity, 1), Color.parseColor("#88FBBF24"));
                        tvRank.setTextColor(Color.parseColor("#FBBF24"));
                        tvRank.setBackground(rkBg);
                    } else if (row.rank == 2) {
                        rkBg.setColor(Color.parseColor("#2EE2E8F0"));
                        rkBg.setStroke(dp(activity, 1), Color.parseColor("#66CBD5E1"));
                        tvRank.setTextColor(Color.parseColor("#E2E8F0"));
                        tvRank.setBackground(rkBg);
                    } else if (row.rank == 3) {
                        rkBg.setColor(Color.parseColor("#33FB923C"));
                        rkBg.setStroke(dp(activity, 1), Color.parseColor("#66FB923C"));
                        tvRank.setTextColor(Color.parseColor("#FB923C"));
                        tvRank.setBackground(rkBg);
                    } else {
                        if (selected) {
                            rkBg.setColor(Color.parseColor("#1E293B"));
                            tvRank.setBackground(rkBg);
                            tvRank.setTextColor(Color.parseColor("#CBD5E1"));
                        } else {
                            tvRank.setTextColor(Color.parseColor("#64748B"));
                        }
                    }
                } else {
                    tvRank.setText("—");
                    tvRank.setTextColor(Color.parseColor("#475569"));
                }
                rankCell.addView(tvRank);
                tr.addView(rankCell);

                // Col 2: 名字 (Curve color dot + Name + Tier pill)
                LinearLayout nameCell = new LinearLayout(activity);
                nameCell.setOrientation(LinearLayout.HORIZONTAL);
                nameCell.setGravity(Gravity.CENTER_VERTICAL);
                nameCell.setPadding(dp(activity, 2), 0, dp(activity, 4), 0);
                nameCell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2.55f));

                View dot = new View(activity);
                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                dotBg.setColor(selected ? color : blendAlpha(color, 0x44));
                dot.setBackground(dotBg);
                LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(activity, 8), dp(activity, 8));
                dLp.setMarginEnd(dp(activity, 6));
                dot.setLayoutParams(dLp);
                nameCell.addView(dot);

                TextView tvName = new TextView(activity);
                tvName.setText(getShortName(row.id, fullOpponentNames));
                if (isPlayerDeck && selected) {
                    tvName.setTextColor(row.activeAtScrub
                            ? Color.parseColor("#6EE7B7")
                            : Color.parseColor("#34D399"));
                } else {
                    tvName.setTextColor(selected
                            ? (row.activeAtScrub ? Color.parseColor("#F8FAFC") : Color.parseColor("#94A3B8"))
                            : Color.parseColor("#64748B"));
                }
                tvName.setTextSize(12f);
                tvName.setTypeface(null, (selected || focused) ? Typeface.BOLD : Typeface.NORMAL);
                tvName.setSingleLine(true);
                tvName.setEllipsize(android.text.TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                tvName.setLayoutParams(nameLp);
                nameCell.addView(tvName);

                if (row.activeAtScrub && row.tierLabel != null && !row.tierLabel.isEmpty()) {
                    int tierColor = getTierColor(row.tierLabel);
                    TextView tvTier = new TextView(activity);
                    tvTier.setText(row.tierLabel);
                    tvTier.setTextColor(selected ? tierColor : blendAlpha(tierColor, 0x88));
                    tvTier.setTextSize(9.5f);
                    tvTier.setTypeface(null, Typeface.BOLD);
                    tvTier.setGravity(Gravity.CENTER);
                    GradientDrawable tBg = new GradientDrawable();
                    tBg.setColor(blendAlpha(tierColor, selected ? 0x24 : 0x12));
                    tBg.setCornerRadius(dp(activity, 4));
                    tvTier.setBackground(tBg);
                    tvTier.setPadding(dp(activity, 4), dp(activity, 1), dp(activity, 4), dp(activity, 1));
                    LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    tLp.setMarginStart(dp(activity, 4));
                    tvTier.setLayoutParams(tLp);
                    nameCell.addView(tvTier);
                }
                tr.addView(nameCell);

                // Col 3: 积分 (Elo)
                TextView tvElo = new TextView(activity);
                tvElo.setGravity(Gravity.CENTER);
                tvElo.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.05f));
                if (row.activeAtScrub) {
                    tvElo.setText(String.valueOf(row.elo));
                    tvElo.setTextColor(selected ? Color.parseColor("#F8FAFC") : Color.parseColor("#64748B"));
                    tvElo.setTextSize(12f);
                    tvElo.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                } else {
                    tvElo.setText("峰" + row.peakElo);
                    tvElo.setTextColor(Color.parseColor("#475569"));
                    tvElo.setTextSize(10.5f);
                    tvElo.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
                }
                tr.addView(tvElo);

                // Col 4: 排名变化 (Rank Delta)
                LinearLayout rankDeltaCell = new LinearLayout(activity);
                rankDeltaCell.setGravity(Gravity.CENTER);
                rankDeltaCell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f));
                TextView tvRankDelta = new TextView(activity);
                tvRankDelta.setGravity(Gravity.CENTER);
                tvRankDelta.setTextSize(11f);
                tvRankDelta.setPadding(dp(activity, 6), dp(activity, 2), dp(activity, 6), dp(activity, 2));
                if (row.newlyEntered) {
                    tvRankDelta.setText("NEW");
                    tvRankDelta.setTextSize(9.5f);
                    tvRankDelta.setTypeface(null, Typeface.BOLD);
                    tvRankDelta.setTextColor(Color.parseColor("#38BDF8"));
                    GradientDrawable newBg = new GradientDrawable();
                    newBg.setColor(Color.parseColor("#2438BDF8"));
                    newBg.setCornerRadius(dp(activity, 5));
                    tvRankDelta.setBackground(newBg);
                } else if (row.rankDelta != null && row.rankDelta > 0) {
                    tvRankDelta.setText("▲" + row.rankDelta);
                    tvRankDelta.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                    tvRankDelta.setTextColor(selected ? Color.parseColor("#4ADE80") : Color.parseColor("#228B4E"));
                    GradientDrawable upBg = new GradientDrawable();
                    upBg.setColor(selected ? Color.parseColor("#1F22C55E") : Color.parseColor("#1222C55E"));
                    upBg.setCornerRadius(dp(activity, 5));
                    tvRankDelta.setBackground(upBg);
                } else if (row.rankDelta != null && row.rankDelta < 0) {
                    tvRankDelta.setText("▼" + Math.abs(row.rankDelta));
                    tvRankDelta.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                    tvRankDelta.setTextColor(selected ? Color.parseColor("#FB7185") : Color.parseColor("#9E4253"));
                    GradientDrawable dnBg = new GradientDrawable();
                    dnBg.setColor(selected ? Color.parseColor("#1FEF4444") : Color.parseColor("#12EF4444"));
                    dnBg.setCornerRadius(dp(activity, 5));
                    tvRankDelta.setBackground(dnBg);
                } else {
                    tvRankDelta.setText("—");
                    tvRankDelta.setTextColor(Color.parseColor("#475569"));
                }
                rankDeltaCell.addView(tvRankDelta);
                tr.addView(rankDeltaCell);

                // Col 5: 积分变化 (Elo Delta)
                TextView tvEloDelta = new TextView(activity);
                tvEloDelta.setGravity(Gravity.CENTER);
                tvEloDelta.setTextSize(11.5f);
                tvEloDelta.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                tvEloDelta.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f));
                if (row.eloDelta != null && row.eloDelta > 0) {
                    tvEloDelta.setText("+" + row.eloDelta);
                    tvEloDelta.setTextColor(selected ? Color.parseColor("#4ADE80") : Color.parseColor("#228B4E"));
                } else if (row.eloDelta != null && row.eloDelta < 0) {
                    tvEloDelta.setText(String.valueOf(row.eloDelta));
                    tvEloDelta.setTextColor(selected ? Color.parseColor("#FB7185") : Color.parseColor("#9E4253"));
                } else if (row.eloDelta != null) {
                    tvEloDelta.setText("0");
                    tvEloDelta.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
                    tvEloDelta.setTextColor(Color.parseColor("#64748B"));
                } else {
                    tvEloDelta.setText("—");
                    tvEloDelta.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
                    tvEloDelta.setTextColor(Color.parseColor("#475569"));
                }
                tr.addView(tvEloDelta);

                // Row click: toggle curve visibility; long-press: solo focus
                tr.setOnClickListener(v -> {
                    if (state.focusedId != null) {
                        state.focusedId = null;
                    } else if (state.selectedIds.contains(row.id)) {
                        if (state.selectedIds.size() > 1) {
                            state.selectedIds.remove(row.id);
                            state.activePreset = null;
                        }
                    } else {
                        state.selectedIds.add(row.id);
                        state.activePreset = null;
                    }
                    RpgDiagLog.log("ELO_CHART", "toggle opp=" + row.id + " selectedCount=" + state.selectedIds.size());
                    refreshAll[0].run();
                });

                tr.setOnLongClickListener(v -> {
                    if (row.id.equals(state.focusedId)) {
                        state.focusedId = null;
                    } else {
                        state.selectedIds.add(row.id);
                        state.focusedId = row.id;
                    }
                    RpgDiagLog.log("ELO_CHART", "focus opp=" + state.focusedId);
                    refreshAll[0].run();
                    return true;
                });

                legendTableCard.addView(tr);
            }
        };

        chartView.setOnScrubListener(index -> {
            if (index != state.scrubIndex) {
                state.scrubIndex = index;
                refreshReadout.run();
                rebuildLegend.run();
            }
        });

        refreshAll[0] = () -> {
            rebuildControls.run();
            chartView.setChartData(
                    state.snapshots,
                    state.selectedIds,
                    state.focusedId,
                    safeCurDate,
                    state.scrubIndex,
                    fullOpponentNames);
            refreshReadout.run();
            rebuildLegend.run();
        };

        refreshAll[0].run();

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    Math.round(dm.widthPixels * 0.95f),
                    Math.round(dm.heightPixels * (isLandscape ? 0.94f : 0.88f)));
        }
        dialog.show();
    }

    private static TextView makeTableHeaderCell(Context ctx, String text, float weight, int gravity) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#F8FAFC"));
        tv.setTextSize(11f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(gravity);
        tv.setSingleLine(true);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight));
        return tv;
    }

    private static final class DialogState {
        boolean fullTimeline;
        String activePreset;
        List<EraBountyCalibrator.EloTimelineSnapshot> snapshots;
        int scrubIndex;
        Set<String> selectedIds;
        String focusedId;
    }

    static final class OpponentRow {
        final String id;
        final boolean activeAtScrub;
        final int rank;
        final int elo;
        final int peakElo;
        final String tierLabel;
        final Integer rankDelta;
        final Integer eloDelta;
        final boolean newlyEntered;

        OpponentRow(String id, boolean activeAtScrub, int rank, int elo, int peakElo,
                    String tierLabel, Integer rankDelta, Integer eloDelta, boolean newlyEntered) {
            this.id = id;
            this.activeAtScrub = activeAtScrub;
            this.rank = rank;
            this.elo = elo;
            this.peakElo = peakElo;
            this.tierLabel = tierLabel;
            this.rankDelta = rankDelta;
            this.eloDelta = eloDelta;
            this.newlyEntered = newlyEntered;
        }
    }

    /**
     * Computes sorted 1-based ranking rows at {@code scrubIndex}, including rank delta
     * ({@code prevRank - curRank}, positive = moved up) and Elo delta vs the previous milestone
     * (or for player decks, vs the most recent earlier date on which that deck participated).
     * Inactive participants (not present at {@code scrubIndex}) are appended below in peak-Elo order
     * so users can still toggle their historical curves on the chart.
     */
    static List<OpponentRow> buildRankingRows(
            List<EraBountyCalibrator.EloTimelineSnapshot> snapshots,
            int scrubIndex) {
        if (snapshots == null || snapshots.isEmpty()) return Collections.emptyList();
        int idx = Math.max(0, Math.min(scrubIndex, snapshots.size() - 1));
        EraBountyCalibrator.EloTimelineSnapshot curSnap = snapshots.get(idx);
        EraBountyCalibrator.EloTimelineSnapshot prevSnap = idx > 0 ? snapshots.get(idx - 1) : null;

        Map<String, Integer> peakMap = new LinkedHashMap<>();
        for (EraBountyCalibrator.EloTimelineSnapshot snap : snapshots) {
            for (Map.Entry<String, EraBountyCalibrator.RewardTriple> e : snap.ratings.entrySet()) {
                String id = e.getKey();
                int elo = e.getValue().benchmarkElo;
                Integer curPeak = peakMap.get(id);
                if (curPeak == null || elo > curPeak) {
                    peakMap.put(id, elo);
                }
            }
        }

        Map<String, Integer> curRankMap = computeRankMap(curSnap);
        Map<String, Integer> prevRankMap = prevSnap != null ? computeRankMap(prevSnap) : Collections.<String, Integer>emptyMap();
        Map<Integer, Map<String, Integer>> cachedRankMaps = new HashMap<>();
        if (prevSnap != null) {
            cachedRankMaps.put(idx - 1, prevRankMap);
        }

        List<OpponentRow> activeList = new ArrayList<>();
        List<OpponentRow> inactiveList = new ArrayList<>();
        for (Map.Entry<String, Integer> pe : peakMap.entrySet()) {
            String id = pe.getKey();
            int peakElo = pe.getValue();
            EraBountyCalibrator.RewardTriple curRt = curSnap.ratings.get(id);
            if (curRt != null) {
                int curRank = curRankMap.get(id);
                int curElo = curRt.benchmarkElo;
                Integer rankDelta = null;
                Integer eloDelta = null;
                boolean newlyEntered = false;
                if (idx > 0) {
                    int refIdx = findPreviousSnapshotIndexForParticipant(snapshots, idx, id);
                    if (refIdx >= 0) {
                        EraBountyCalibrator.EloTimelineSnapshot refSnap = snapshots.get(refIdx);
                        EraBountyCalibrator.RewardTriple refRt = refSnap.ratings.get(id);
                        Map<String, Integer> refRanks = cachedRankMaps.get(refIdx);
                        if (refRanks == null) {
                            refRanks = computeRankMap(refSnap);
                            cachedRankMaps.put(refIdx, refRanks);
                        }
                        Integer refRank = refRanks.get(id);
                        if (refRt != null && refRank != null) {
                            rankDelta = refRank - curRank;
                            eloDelta = curElo - refRt.benchmarkElo;
                        }
                    } else {
                        newlyEntered = true;
                    }
                }
                activeList.add(new OpponentRow(id, true, curRank, curElo, peakElo,
                        curRt.getTierLabel(), rankDelta, eloDelta, newlyEntered));
            } else {
                inactiveList.add(new OpponentRow(id, false, -1, peakElo, peakElo,
                        "", null, null, false));
            }
        }

        Collections.sort(activeList, (a, b) -> Integer.compare(a.rank, b.rank));
        Collections.sort(inactiveList, (a, b) -> {
            int cmp = Integer.compare(b.peakElo, a.peakElo);
            if (cmp != 0) return cmp;
            return a.id.compareTo(b.id);
        });

        List<OpponentRow> merged = new ArrayList<>(activeList.size() + inactiveList.size());
        merged.addAll(activeList);
        merged.addAll(inactiveList);
        return merged;
    }

    private static int findPreviousSnapshotIndexForParticipant(
            List<EraBountyCalibrator.EloTimelineSnapshot> snapshots,
            int curIdx,
            String id) {
        if (snapshots == null || curIdx <= 0 || id == null) return -1;
        // For standard AI opponents, compare strictly against the immediately preceding milestone (curIdx - 1)
        if (!cn.garymb.ygomobile.rpg.model.RpgProfile.isPlayerDeckId(id)) {
            return snapshots.get(curIdx - 1).ratings.containsKey(id) ? (curIdx - 1) : -1;
        }
        // For player decks, players may skip intermediate milestone dates; find the latest prior date played
        for (int i = curIdx - 1; i >= 0; i--) {
            if (snapshots.get(i).ratings.containsKey(id)) {
                return i;
            }
        }
        return -1;
    }

    private static EraBountyCalibrator.EloTimelineSnapshot findPreviousSnapshotForParticipant(
            List<EraBountyCalibrator.EloTimelineSnapshot> snapshots,
            int curIdx,
            String id) {
        int refIdx = findPreviousSnapshotIndexForParticipant(snapshots, curIdx, id);
        return refIdx >= 0 ? snapshots.get(refIdx) : null;
    }

    private static Map<String, Integer> computeRankMap(EraBountyCalibrator.EloTimelineSnapshot snap) {
        if (snap == null || snap.ratings == null || snap.ratings.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Map.Entry<String, EraBountyCalibrator.RewardTriple>> entries =
                new ArrayList<>(snap.ratings.entrySet());
        Collections.sort(entries, (a, b) -> {
            int cmp = Integer.compare(b.getValue().benchmarkElo, a.getValue().benchmarkElo);
            if (cmp != 0) return cmp;
            cmp = Double.compare(b.getValue().benchmarkWinRate, a.getValue().benchmarkWinRate);
            if (cmp != 0) return cmp;
            return a.getKey().compareTo(b.getKey());
        });
        Map<String, Integer> ranks = new HashMap<>(entries.size());
        for (int i = 0; i < entries.size(); i++) {
            ranks.put(entries.get(i).getKey(), i + 1);
        }
        return ranks;
    }

    /** Collects all distinct player deck IDs present in {@code snapshots}, sorted by peak Elo descending. */
    static List<String> collectPlayerDeckIds(List<EraBountyCalibrator.EloTimelineSnapshot> snapshots) {
        if (snapshots == null || snapshots.isEmpty()) return Collections.emptyList();
        Map<String, Integer> peakElo = new LinkedHashMap<>();
        for (EraBountyCalibrator.EloTimelineSnapshot snap : snapshots) {
            if (snap == null || snap.ratings == null) continue;
            for (Map.Entry<String, EraBountyCalibrator.RewardTriple> e : snap.ratings.entrySet()) {
                if (cn.garymb.ygomobile.rpg.model.RpgProfile.isPlayerDeckId(e.getKey())) {
                    int elo = e.getValue().benchmarkElo;
                    Integer cur = peakElo.get(e.getKey());
                    if (cur == null || elo > cur) {
                        peakElo.put(e.getKey(), elo);
                    }
                }
            }
        }
        List<String> ids = new ArrayList<>(peakElo.keySet());
        Collections.sort(ids, (a, b) -> {
            int cmp = Integer.compare(peakElo.get(b), peakElo.get(a));
            return cmp != 0 ? cmp : a.compareTo(b);
        });
        return ids;
    }

    static List<String> resolvePresetIds(
            List<EraBountyCalibrator.EloTimelineSnapshot> snapshots,
            int scrubIndex,
            String preset) {
        if (snapshots == null || snapshots.isEmpty()) return Collections.emptyList();
        int safeIdx = Math.max(0, Math.min(scrubIndex, snapshots.size() - 1));
        EraBountyCalibrator.EloTimelineSnapshot anchor = snapshots.get(safeIdx);
        List<String> playerDecks = collectPlayerDeckIds(snapshots);
        if (PRESET_PLAYER.equals(preset)) {
            return !playerDecks.isEmpty()
                    ? new ArrayList<>(playerDecks)
                    : EraBountyCalibrator.getTopOpponentIdsAt(anchor, 5);
        }
        if (PRESET_TOP5.equals(preset)) {
            LinkedHashSet<String> merged = new LinkedHashSet<>(
                    EraBountyCalibrator.getTopOpponentIdsAt(anchor, 5));
            merged.addAll(playerDecks);
            return new ArrayList<>(merged);
        }
        if (PRESET_TOP10.equals(preset)) {
            LinkedHashSet<String> merged = new LinkedHashSet<>(
                    EraBountyCalibrator.getTopOpponentIdsAt(anchor, 10));
            merged.addAll(playerDecks);
            return new ArrayList<>(merged);
        }
        Set<String> present = new LinkedHashSet<>();
        for (EraBountyCalibrator.EloTimelineSnapshot snap : snapshots) {
            present.addAll(snap.ratings.keySet());
        }
        if (PRESET_CANON.equals(preset)) {
            List<String> out = new ArrayList<>();
            for (String id : present) {
                if (CANON_CHARACTER_OPPONENTS.contains(id)) out.add(id);
            }
            return out.isEmpty() ? EraBountyCalibrator.getTopOpponentIdsAt(anchor, 5) : out;
        }
        return new ArrayList<>(present);
    }

    private static Map<String, String> buildMilestoneDescriptions(RpgCatalog catalog) {
        Map<String, List<String>> grouped = new HashMap<>();
        if (catalog != null) {
            if (catalog.rules != null) {
                for (OcgRuleSet r : catalog.rules) {
                    if (r != null && r.effectiveDate != null && r.name != null) {
                        addMilestoneTag(grouped, r.effectiveDate, r.name);
                    }
                }
            }
            if (catalog.banlists != null) {
                for (OcgBanlist b : catalog.banlists) {
                    if (b != null && b.effectiveDate != null && b.name != null) {
                        addMilestoneTag(grouped, b.effectiveDate, "禁限表更新");
                    }
                }
            }
            if (catalog.packs != null) {
                for (OcgPack p : catalog.packs) {
                    if (p != null && p.releaseDate != null && p.name != null) {
                        addMilestoneTag(grouped, p.releaseDate, p.name);
                    }
                }
            }
            if (catalog.events != null) {
                for (OcgEvent e : catalog.events) {
                    if (e != null && e.releaseDate != null && e.name != null) {
                        addMilestoneTag(grouped, e.releaseDate, e.name);
                    }
                }
            }
        }
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, List<String>> e : grouped.entrySet()) {
            List<String> tags = e.getValue();
            StringBuilder sb = new StringBuilder();
            int limit = Math.min(2, tags.size());
            for (int i = 0; i < limit; i++) {
                if (i > 0) sb.append(" / ");
                sb.append(tags.get(i));
            }
            if (tags.size() > 2) sb.append(" 等");
            out.put(e.getKey(), sb.toString());
        }
        return out;
    }

    private static void addMilestoneTag(Map<String, List<String>> map, String date, String tag) {
        List<String> list = map.get(date);
        if (list == null) {
            list = new ArrayList<>();
            map.put(date, list);
        }
        if (!list.contains(tag)) {
            list.add(tag);
        }
    }

    private static TextView makeFilterPill(Activity activity,
                                           String text,
                                           boolean active,
                                           String activeHex,
                                           View.OnClickListener listener) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextSize(11.5f);
        tv.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
        tv.setTextColor(active ? Color.WHITE : Color.parseColor("#94A3B8"));
        tv.setPadding(dp(activity, 10), dp(activity, 5), dp(activity, 10), dp(activity, 5));

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(activity, 14));
        if (active) {
            bg.setColor(Color.parseColor(activeHex));
        } else {
            bg.setColor(Color.parseColor("#1E293B"));
            bg.setStroke(dp(activity, 1), Color.parseColor("#334155"));
        }
        tv.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(activity, 6));
        tv.setLayoutParams(lp);
        tv.setOnClickListener(listener);
        return tv;
    }

    private static int getTierColor(String tier) {
        if ("S".equals(tier)) return Color.parseColor("#FBBF24");
        if ("A".equals(tier)) return Color.parseColor("#34D399");
        if ("B".equals(tier)) return Color.parseColor("#38BDF8");
        if ("C".equals(tier)) return Color.parseColor("#A78BFA");
        return Color.parseColor("#94A3B8");
    }

    private static int blendAlpha(int argb, int alphaByte) {
        return (argb & 0x00FFFFFF) | ((alphaByte & 0xFF) << 24);
    }

    private static int dp(Context ctx, int value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }

    // =========================================================================
    // Custom High-DPI Monotone-Spline Elo Trend Chart View
    // =========================================================================

    private interface OnScrubListener {
        void onScrubIndexChanged(int index);
    }

    private static final class EloTrendChartView extends View {
        private final float density;
        private List<EraBountyCalibrator.EloTimelineSnapshot> snapshots = Collections.emptyList();
        private Set<String> selectedIds = Collections.emptySet();
        private String focusedId = null;
        private String currentDateMarker = null;
        private int scrubIndex = 0;
        private Map<String, String> fallbackNames = Collections.emptyMap();
        private OnScrubListener scrubListener;

        private int yMin = 1000;
        private int yMax = 1900;
        private int yStep = 200;

        // Reusable Paints & Paths (zero per-frame allocations in hot loop)
        private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cardStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint baseline1500Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint markerLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint axisTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint badgeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint areaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotCenterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint crosshairPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pillBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF cardRect = new RectF();
        private final RectF pillRect = new RectF();
        private final Path linePath = new Path();
        private final Path areaPath = new Path();
        private final Path diamondPath = new Path();

        EloTrendChartView(Context context) {
            super(context);
            this.density = context.getResources().getDisplayMetrics().density;

            cardPaint.setColor(Color.parseColor("#0F172A"));
            cardPaint.setStyle(Paint.Style.FILL);

            cardStrokePaint.setColor(Color.parseColor("#1E293B"));
            cardStrokePaint.setStyle(Paint.Style.STROKE);
            cardStrokePaint.setStrokeWidth(1f * density);

            gridPaint.setColor(Color.parseColor("#1E293B"));
            gridPaint.setStyle(Paint.Style.STROKE);
            gridPaint.setStrokeWidth(1f * density);

            baseline1500Paint.setColor(Color.parseColor("#55F59E0B"));
            baseline1500Paint.setStyle(Paint.Style.STROKE);
            baseline1500Paint.setStrokeWidth(1.1f * density);
            baseline1500Paint.setPathEffect(new DashPathEffect(new float[]{5f * density, 4f * density}, 0));

            markerLinePaint.setStyle(Paint.Style.STROKE);
            markerLinePaint.setStrokeWidth(1f * density);
            markerLinePaint.setPathEffect(new DashPathEffect(new float[]{4f * density, 4f * density}, 0));

            axisTextPaint.setColor(Color.parseColor("#64748B"));
            axisTextPaint.setTextSize(10f * density);
            axisTextPaint.setTypeface(Typeface.MONOSPACE);

            badgeTextPaint.setTextSize(9.5f * density);
            badgeTextPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeCap(Paint.Cap.ROUND);
            linePaint.setStrokeJoin(Paint.Join.ROUND);

            areaPaint.setStyle(Paint.Style.FILL);

            dotFillPaint.setStyle(Paint.Style.FILL);
            dotCenterPaint.setColor(Color.parseColor("#0F172A"));
            dotCenterPaint.setStyle(Paint.Style.FILL);

            crosshairPaint.setColor(Color.parseColor("#66E2E8F0"));
            crosshairPaint.setStyle(Paint.Style.STROKE);
            crosshairPaint.setStrokeWidth(1.2f * density);

            pillBgPaint.setStyle(Paint.Style.FILL);
        }

        void setOnScrubListener(OnScrubListener listener) {
            this.scrubListener = listener;
        }

        void setChartData(List<EraBountyCalibrator.EloTimelineSnapshot> snapshots,
                          Set<String> selectedIds,
                          String focusedId,
                          String currentDateMarker,
                          int scrubIndex,
                          Map<String, String> fallbackNames) {
            this.snapshots = snapshots != null ? snapshots : Collections.emptyList();
            this.selectedIds = selectedIds != null ? selectedIds : Collections.emptySet();
            this.focusedId = focusedId;
            this.currentDateMarker = currentDateMarker;
            this.scrubIndex = Math.max(0, Math.min(scrubIndex, Math.max(0, this.snapshots.size() - 1)));
            this.fallbackNames = fallbackNames != null ? fallbackNames : Collections.emptyMap();
            computeYRange();
            invalidate();
        }

        private void computeYRange() {
            int rawMin = Integer.MAX_VALUE;
            int rawMax = Integer.MIN_VALUE;
            for (EraBountyCalibrator.EloTimelineSnapshot snap : snapshots) {
                for (Map.Entry<String, EraBountyCalibrator.RewardTriple> e : snap.ratings.entrySet()) {
                    if (!selectedIds.contains(e.getKey())) continue;
                    int elo = e.getValue().benchmarkElo;
                    if (elo < rawMin) rawMin = elo;
                    if (elo > rawMax) rawMax = elo;
                }
            }
            if (rawMin == Integer.MAX_VALUE || rawMax == Integer.MIN_VALUE) {
                yMin = 1100;
                yMax = 1900;
                yStep = 200;
                return;
            }
            // Include 1500 baseline gently in view and round to clean 100-Elo grid ticks
            int pad = 55;
            int minBound = Math.min(rawMin - pad, 1450);
            int maxBound = Math.max(rawMax + pad, 1550);
            int span = maxBound - minBound;
            yStep = span > 750 ? 200 : 100;
            yMin = (minBound / yStep) * yStep;
            if (yMin > minBound) yMin -= yStep;
            yMax = ((maxBound + yStep - 1) / yStep) * yStep;
            if (yMax - yMin < 300) {
                yMin -= 100;
                yMax += 100;
            }
        }

        private float getPlotLeft() { return 42f * density; }
        private float getPlotTop() { return 24f * density; }
        private float getPlotRight() { return getWidth() - 14f * density; }
        private float getPlotBottom() { return getHeight() - 28f * density; }

        private float xForIndex(int idx) {
            float left = getPlotLeft();
            float right = getPlotRight();
            int n = snapshots.size();
            if (n <= 1) return (left + right) * 0.5f;
            return left + (right - left) * (idx / (float) (n - 1));
        }

        private float yForElo(int elo) {
            float top = getPlotTop();
            float bottom = getPlotBottom();
            float t = (elo - yMin) / (float) Math.max(1, yMax - yMin);
            if (t < 0f) t = 0f;
            if (t > 1f) t = 1f;
            return bottom - t * (bottom - top);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (snapshots.isEmpty()) return super.onTouchEvent(event);
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                float left = getPlotLeft();
                float right = getPlotRight();
                float x = Math.max(left, Math.min(right, event.getX()));
                int n = snapshots.size();
                int idx = (n <= 1) ? 0 : Math.round(((x - left) / Math.max(1f, right - left)) * (n - 1));
                idx = Math.max(0, Math.min(n - 1, idx));
                if (idx != scrubIndex) {
                    scrubIndex = idx;
                    invalidate();
                    if (scrubListener != null) {
                        scrubListener.onScrubIndexChanged(idx);
                    }
                }
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;
            }
            return super.onTouchEvent(event);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            // 1. Rounded dark chart card background
            cardRect.set(0.5f * density, 0.5f * density, w - 0.5f * density, h - 0.5f * density);
            float corner = 12f * density;
            canvas.drawRoundRect(cardRect, corner, corner, cardPaint);
            canvas.drawRoundRect(cardRect, corner, corner, cardStrokePaint);

            if (snapshots.isEmpty()) return;

            float plotLeft = getPlotLeft();
            float plotTop = getPlotTop();
            float plotRight = getPlotRight();
            float plotBottom = getPlotBottom();

            // 2. Horizontal gridlines + Y-axis labels
            axisTextPaint.setTextAlign(Paint.Align.RIGHT);
            for (int v = yMin; v <= yMax; v += yStep) {
                float y = yForElo(v);
                canvas.drawLine(plotLeft, y, plotRight, y, gridPaint);
                axisTextPaint.setColor(v == 1500 ? Color.parseColor("#F59E0B") : Color.parseColor("#64748B"));
                canvas.drawText(String.valueOf(v), plotLeft - 6f * density, y + 3.5f * density, axisTextPaint);
            }

            // 2b. Dedicated 1500 Elo baseline (even if yStep doesn't land on 1500)
            if (1500 > yMin && 1500 < yMax) {
                float y1500 = yForElo(1500);
                canvas.drawLine(plotLeft, y1500, plotRight, y1500, baseline1500Paint);
                if ((1500 - yMin) % yStep != 0) {
                    axisTextPaint.setColor(Color.parseColor("#D97706"));
                    canvas.drawText("1500", plotLeft - 6f * density, y1500 + 3.5f * density, axisTextPaint);
                }
            }

            // 3. Subtle historical milestone markers (New Expert Rules 2000-04-20 & Current Date)
            drawVerticalMilestoneMarker(canvas, "2000-04-20", "新专家", Color.parseColor("#38BDF8"), plotTop, plotBottom);
            if (currentDateMarker != null
                    && !snapshots.get(snapshots.size() - 1).date.equals(currentDateMarker)) {
                drawVerticalMilestoneMarker(canvas, currentDateMarker, "当前", Color.parseColor("#FBBF24"), plotTop, plotBottom);
            }

            // 4. X-axis date ticks (evenly spaced, non-overlapping YY/MM labels)
            int n = snapshots.size();
            int maxLabels = Math.max(3, Math.min(7, (int) ((plotRight - plotLeft) / (50f * density))));
            axisTextPaint.setColor(Color.parseColor("#64748B"));
            axisTextPaint.setTextAlign(Paint.Align.CENTER);
            if (n == 1) {
                canvas.drawText(formatShortDate(snapshots.get(0).date), xForIndex(0), h - 8f * density, axisTextPaint);
            } else {
                float lastDrawnX = -9999f;
                for (int i = 0; i < maxLabels; i++) {
                    int idx = (i == maxLabels - 1)
                            ? (n - 1)
                            : Math.round(i * (n - 1) / (float) (maxLabels - 1));
                    float x = xForIndex(idx);
                    if (x - lastDrawnX < 36f * density && i != maxLabels - 1) continue;
                    if (i == 0) axisTextPaint.setTextAlign(Paint.Align.LEFT);
                    else if (i == maxLabels - 1) axisTextPaint.setTextAlign(Paint.Align.RIGHT);
                    else axisTextPaint.setTextAlign(Paint.Align.CENTER);
                    canvas.drawText(formatShortDate(snapshots.get(idx).date), x, h - 8f * density, axisTextPaint);
                    lastDrawnX = x;
                }
            }

            // 5. Determine draw order: dimmed/normal series first, leader / focused series on top
            String highlightId = focusedId;
            if (highlightId == null && !snapshots.isEmpty()) {
                EraBountyCalibrator.EloTimelineSnapshot last = snapshots.get(n - 1);
                for (String id : last.ratings.keySet()) {
                    if (selectedIds.contains(id)) {
                        highlightId = id;
                        break;
                    }
                }
            }

            List<String> drawOrder = new ArrayList<>();
            List<String> playerOrder = new ArrayList<>();
            for (String id : selectedIds) {
                if (id.equals(highlightId)) continue;
                if (cn.garymb.ygomobile.rpg.model.RpgProfile.isPlayerDeckId(id)) {
                    playerOrder.add(id);
                } else {
                    drawOrder.add(id);
                }
            }
            // Layer player decks above regular AI lines so player trajectories stay unmistakable
            drawOrder.addAll(playerOrder);
            if (highlightId != null && selectedIds.contains(highlightId)) {
                drawOrder.add(highlightId);
            }

            // 6. Draw smooth monotone cubic spline for each selected series
            for (String oppId : drawOrder) {
                boolean isPlayerDeck = cn.garymb.ygomobile.rpg.model.RpgProfile.isPlayerDeckId(oppId);
                boolean isFocused = focusedId != null && focusedId.equals(oppId);
                boolean isDimmed = focusedId != null && !isFocused;
                boolean isHighlightArea = oppId.equals(highlightId);
                int baseColor = getOpponentColor(oppId);
                int strokeColor = isDimmed ? blendAlpha(baseColor, 0x30) : baseColor;
                float strokeWidth = isFocused
                        ? (isPlayerDeck ? 3.4f : 3.1f) * density
                        : (isDimmed ? 1.3f * density : (isPlayerDeck ? 2.7f : 2.2f) * density);

                drawSeries(canvas, oppId, strokeColor, baseColor, strokeWidth, isHighlightArea && !isDimmed, plotTop, plotBottom);
            }

            // 7. Draw active scrub vertical crosshair + glowing point markers + top date pill
            int safeIdx = Math.max(0, Math.min(scrubIndex, n - 1));
            float scrubX = xForIndex(safeIdx);
            canvas.drawLine(scrubX, plotTop, scrubX, plotBottom, crosshairPaint);

            // Top floating date badge above crosshair
            String scrubDateLabel = snapshots.get(safeIdx).date;
            badgeTextPaint.setTextAlign(Paint.Align.CENTER);
            float textW = badgeTextPaint.measureText(scrubDateLabel);
            float padX = 7f * density;
            float pillW = textW + padX * 2f;
            float pillH = 16f * density;
            float pillLeft = Math.max(plotLeft, Math.min(plotRight - pillW, scrubX - pillW * 0.5f));
            float pillTop = 4f * density;
            pillRect.set(pillLeft, pillTop, pillLeft + pillW, pillTop + pillH);
            pillBgPaint.setColor(Color.parseColor("#1E293B"));
            canvas.drawRoundRect(pillRect, 8f * density, 8f * density, pillBgPaint);
            badgeTextPaint.setColor(Color.parseColor("#FDE68A"));
            canvas.drawText(scrubDateLabel, pillRect.centerX(), pillTop + 11.5f * density, badgeTextPaint);

            // Glowing dots at scrubbed date for visible series
            EraBountyCalibrator.EloTimelineSnapshot activeSnap = snapshots.get(safeIdx);
            for (String oppId : drawOrder) {
                EraBountyCalibrator.RewardTriple rt = activeSnap.ratings.get(oppId);
                if (rt == null) continue;
                boolean isFocused = focusedId != null && focusedId.equals(oppId);
                boolean isDimmed = focusedId != null && !isFocused;
                if (isDimmed) continue;
                int color = getOpponentColor(oppId);
                float cy = yForElo(rt.benchmarkElo);

                // Outer translucent halo
                dotFillPaint.setColor(blendAlpha(color, 0x44));
                canvas.drawCircle(scrubX, cy, (isFocused ? 8f : 6.2f) * density, dotFillPaint);
                // Crisp colored ring
                dotFillPaint.setColor(color);
                canvas.drawCircle(scrubX, cy, (isFocused ? 4.8f : 3.8f) * density, dotFillPaint);
                // Dark hollow center for modern financial-chart polish
                canvas.drawCircle(scrubX, cy, (isFocused ? 2.1f : 1.7f) * density, dotCenterPaint);
            }
        }

        private void drawVerticalMilestoneMarker(Canvas canvas,
                                                 String targetDate,
                                                 String label,
                                                 int color,
                                                 float plotTop,
                                                 float plotBottom) {
            int matchIdx = -1;
            for (int i = 0; i < snapshots.size(); i++) {
                if (snapshots.get(i).date.compareTo(targetDate) >= 0) {
                    matchIdx = i;
                    break;
                }
            }
            if (matchIdx < 0) return;
            float x = xForIndex(matchIdx);
            markerLinePaint.setColor(blendAlpha(color, 0x66));
            canvas.drawLine(x, plotTop, x, plotBottom, markerLinePaint);

            badgeTextPaint.setColor(blendAlpha(color, 0xCC));
            badgeTextPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(label, x, plotTop + 10f * density, badgeTextPaint);
        }

        private void drawSeries(Canvas canvas,
                                String oppId,
                                int strokeColor,
                                int baseColor,
                                float strokeWidth,
                                boolean drawAreaFill,
                                float plotTop,
                                float plotBottom) {
            int n = snapshots.size();
            boolean isPlayerDeck = cn.garymb.ygomobile.rpg.model.RpgProfile.isPlayerDeckId(oppId);
            List<Float> runX = new ArrayList<>();
            List<Float> runY = new ArrayList<>();

            if (isPlayerDeck) {
                // Connect all dates on which this player deck dueled continuously across unplayed milestones,
                // and mark each actual recorded date with a crisp glowing diamond node.
                for (int i = 0; i < n; i++) {
                    EraBountyCalibrator.RewardTriple rt = snapshots.get(i).ratings.get(oppId);
                    if (rt != null) {
                        runX.add(xForIndex(i));
                        runY.add(yForElo(rt.benchmarkElo));
                    }
                }
                if (runX.isEmpty()) return;
                if (runX.size() >= 2) {
                    flushRun(canvas, runX, runY, strokeColor, baseColor, strokeWidth, drawAreaFill, plotTop, plotBottom);
                }
                float r = (runX.size() == 1 ? 5.6f : 4.2f) * density;
                for (int i = 0; i < runX.size(); i++) {
                    drawDiamondNode(canvas, runX.get(i), runY.get(i), r, strokeColor, baseColor);
                }
                return;
            }

            for (int i = 0; i < n; i++) {
                EraBountyCalibrator.RewardTriple rt = snapshots.get(i).ratings.get(oppId);
                if (rt != null) {
                    runX.add(xForIndex(i));
                    runY.add(yForElo(rt.benchmarkElo));
                } else if (!runX.isEmpty()) {
                    flushRun(canvas, runX, runY, strokeColor, baseColor, strokeWidth, drawAreaFill, plotTop, plotBottom);
                    runX.clear();
                    runY.clear();
                }
            }
            if (!runX.isEmpty()) {
                flushRun(canvas, runX, runY, strokeColor, baseColor, strokeWidth, drawAreaFill, plotTop, plotBottom);
            }
        }

        private void drawDiamondNode(Canvas canvas,
                                     float cx,
                                     float cy,
                                     float r,
                                     int strokeColor,
                                     int baseColor) {
            dotFillPaint.setColor(blendAlpha(baseColor, 0x38));
            canvas.drawCircle(cx, cy, r * 1.65f, dotFillPaint);
            diamondPath.reset();
            diamondPath.moveTo(cx, cy - r);
            diamondPath.lineTo(cx + r, cy);
            diamondPath.lineTo(cx, cy + r);
            diamondPath.lineTo(cx - r, cy);
            diamondPath.close();
            dotFillPaint.setColor(strokeColor);
            canvas.drawPath(diamondPath, dotFillPaint);
        }

        private void flushRun(Canvas canvas,
                              List<Float> xs,
                              List<Float> ys,
                              int strokeColor,
                              int baseColor,
                              float strokeWidth,
                              boolean drawAreaFill,
                              float plotTop,
                              float plotBottom) {
            int m = xs.size();
            if (m == 0) return;

            if (m == 1) {
                // Single-day limited opponent (e.g. Tokyo Dome / Asia Champ 2000): render crisp diamond
                drawDiamondNode(canvas, xs.get(0), ys.get(0), 5.2f * density, strokeColor, baseColor);
                return;
            }

            // Fritsch-Carlson monotone cubic Hermite interpolation (smooth & zero overshoot)
            float[] d = new float[m - 1];
            float[] dx = new float[m - 1];
            for (int i = 0; i < m - 1; i++) {
                dx[i] = Math.max(0.001f, xs.get(i + 1) - xs.get(i));
                d[i] = (ys.get(i + 1) - ys.get(i)) / dx[i];
            }
            float[] tan = new float[m];
            tan[0] = d[0];
            tan[m - 1] = d[m - 2];
            for (int i = 1; i < m - 1; i++) {
                if (d[i - 1] * d[i] <= 0f) {
                    tan[i] = 0f;
                } else {
                    tan[i] = 0.5f * (d[i - 1] + d[i]);
                }
            }
            // Enforce monotonicity bounds
            for (int i = 0; i < m - 1; i++) {
                if (Math.abs(d[i]) < 1e-5f) {
                    tan[i] = 0f;
                    tan[i + 1] = 0f;
                } else {
                    float a = tan[i] / d[i];
                    float b = tan[i + 1] / d[i];
                    float sumSq = a * a + b * b;
                    if (sumSq > 9f) {
                        float tau = 3f / (float) Math.sqrt(sumSq);
                        tan[i] = tau * a * d[i];
                        tan[i + 1] = tau * b * d[i];
                    }
                }
            }

            linePath.reset();
            linePath.moveTo(xs.get(0), ys.get(0));
            for (int i = 0; i < m - 1; i++) {
                float x0 = xs.get(i);
                float y0 = ys.get(i);
                float x1 = xs.get(i + 1);
                float y1 = ys.get(i + 1);
                float step = (x1 - x0) / 3f;
                float cp1x = x0 + step;
                float cp1y = Math.max(plotTop, Math.min(plotBottom, y0 + tan[i] * step));
                float cp2x = x1 - step;
                float cp2y = Math.max(plotTop, Math.min(plotBottom, y1 - tan[i + 1] * step));
                linePath.cubicTo(cp1x, cp1y, cp2x, cp2y, x1, y1);
            }

            if (drawAreaFill) {
                areaPath.reset();
                areaPath.addPath(linePath);
                areaPath.lineTo(xs.get(m - 1), plotBottom);
                areaPath.lineTo(xs.get(0), plotBottom);
                areaPath.close();
                areaPaint.setShader(new LinearGradient(
                        0, plotTop, 0, plotBottom,
                        blendAlpha(baseColor, 0x36),
                        blendAlpha(baseColor, 0x00),
                        Shader.TileMode.CLAMP));
                canvas.drawPath(areaPath, areaPaint);
            }

            linePaint.setColor(strokeColor);
            linePaint.setStrokeWidth(strokeWidth);
            canvas.drawPath(linePath, linePaint);

            // Subtle end-cap dot on the final point of each run
            float endX = xs.get(m - 1);
            float endY = ys.get(m - 1);
            dotFillPaint.setColor(strokeColor);
            canvas.drawCircle(endX, endY, 2.5f * density, dotFillPaint);
        }

        private static String formatShortDate(String iso) {
            if (iso == null || iso.length() < 7) return iso != null ? iso : "";
            return iso.substring(2, 4) + "/" + iso.substring(5, 7);
        }
    }

}
