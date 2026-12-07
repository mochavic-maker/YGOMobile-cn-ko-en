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

    private static final String PRESET_TOP5 = "TOP5";
    private static final String PRESET_TOP10 = "TOP10";
    private static final String PRESET_CANON = "CANON";
    private static final String PRESET_ALL = "ALL";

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

    private static int getOpponentColor(String oppId) {
        Integer c = OPPONENT_COLORS.get(oppId);
        if (c != null) return c;
        int idx = Math.abs(oppId != null ? oppId.hashCode() : 0) % FALLBACK_PALETTE.length;
        return FALLBACK_PALETTE[idx];
    }

    private static String getShortName(String oppId, Map<String, String> fallbackNames) {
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
        state.selectedIds = new LinkedHashSet<>(resolvePresetIds(state.snapshots, state.activePreset));
        state.focusedId = null;

        RpgDiagLog.log("ELO_CHART", "show curDate=" + safeCurDate
                + " fullTimeline=" + state.fullTimeline
                + " snapshots=" + state.snapshots.size()
                + " preset=" + state.activePreset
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
        tvSub.setText("实测循环赛 Bradley-Terry Elo · 滑动图表查看任意历史节点");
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

        // 2d. Legend section header + wrapped chips container
        LinearLayout legendHeader = new LinearLayout(activity);
        legendHeader.setOrientation(LinearLayout.HORIZONTAL);
        legendHeader.setGravity(Gravity.CENTER_VERTICAL);
        legendHeader.setPadding(dp(activity, 2), dp(activity, 2), dp(activity, 2), dp(activity, 6));

        final TextView tvLegendHint = new TextView(activity);
        tvLegendHint.setText("点击选手开关曲线 · 长按高亮单看（再点取消）");
        tvLegendHint.setTextColor(Color.parseColor("#64748B"));
        tvLegendHint.setTextSize(11f);
        tvLegendHint.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        legendHeader.addView(tvLegendHint);
        body.addView(legendHeader);

        final FlowChipLayout legendFlow = new FlowChipLayout(activity, dp(activity, 6), dp(activity, 6));
        legendFlow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(legendFlow);

        // Refresh lambdas
        final Runnable[] refreshAll = new Runnable[1];

        final Runnable refreshReadout = () -> {
            if (state.snapshots.isEmpty()) return;
            int idx = Math.max(0, Math.min(state.scrubIndex, state.snapshots.size() - 1));
            EraBountyCalibrator.EloTimelineSnapshot snap = state.snapshots.get(idx);
            EraBountyCalibrator.EloTimelineSnapshot prevSnap = idx > 0 ? state.snapshots.get(idx - 1) : null;

            boolean isCustomSnap = EraBountyCalibrator.hasCustomSnapshot(snap.date);
            tvScrubDate.setText("📅 " + snap.date + (isCustomSnap ? " ★已重算" : ""));
            String eventDesc = dateEventSummaries.get(snap.date);
            String countText = "活跃 " + snap.ratings.size() + " 位";
            if (eventDesc != null && !eventDesc.isEmpty()) {
                tvScrubEvent.setText(eventDesc + " · " + countText);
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
                if (prevSnap != null && prevSnap.ratings.containsKey(oppId)) {
                    int diff = rt.benchmarkElo - prevSnap.ratings.get(oppId).benchmarkElo;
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
                                        resolvePresetIds(state.snapshots, state.activePreset));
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
                            state.scrubIndex = state.snapshots.size() - 1;
                            state.focusedId = null;
                            if (state.activePreset != null) {
                                state.selectedIds = new LinkedHashSet<>(
                                        resolvePresetIds(state.snapshots, state.activePreset));
                            }
                            RpgDiagLog.log("ELO_CHART", "scope=FULL snapshots=" + state.snapshots.size());
                            refreshAll[0].run();
                        }));
            } else {
                scopeScroll.setVisibility(View.GONE);
            }

            String[][] presets = {
                    {PRESET_TOP5, "Top 5"},
                    {PRESET_TOP10, "Top 10"},
                    {PRESET_CANON, "原著角色"},
                    {PRESET_ALL, "全部选手"}
            };
            for (final String[] p : presets) {
                final String key = p[0];
                final String label = p[1];
                presetRow.addView(makeFilterPill(activity,
                        label,
                        key.equals(state.activePreset),
                        "#0D9488",
                        v -> {
                            state.activePreset = key;
                            state.focusedId = null;
                            state.selectedIds = new LinkedHashSet<>(resolvePresetIds(state.snapshots, key));
                            RpgDiagLog.log("ELO_CHART", "preset=" + key + " selected=" + state.selectedIds.size());
                            refreshAll[0].run();
                        }));
            }
        };

        final Runnable rebuildLegend = () -> {
            legendFlow.removeAllViews();
            List<OpponentSummary> summaries = buildOpponentSummaries(state.snapshots);
            if (state.focusedId != null) {
                tvLegendHint.setText("当前高亮单看：" + getShortName(state.focusedId, fullOpponentNames)
                        + " · 点击任意芯片恢复对比");
                tvLegendHint.setTextColor(Color.parseColor("#FDE68A"));
            } else {
                tvLegendHint.setText("点击选手切换曲线（已选 " + state.selectedIds.size()
                        + "/" + summaries.size() + "）· 长按可单独高亮");
                tvLegendHint.setTextColor(Color.parseColor("#64748B"));
            }

            for (final OpponentSummary sum : summaries) {
                final boolean selected = state.selectedIds.contains(sum.id);
                final boolean focused = sum.id.equals(state.focusedId);
                final int color = getOpponentColor(sum.id);

                LinearLayout chip = new LinearLayout(activity);
                chip.setOrientation(LinearLayout.HORIZONTAL);
                chip.setGravity(Gravity.CENTER_VERTICAL);
                chip.setPadding(dp(activity, 8), dp(activity, 5), dp(activity, 8), dp(activity, 5));

                GradientDrawable chipBg = new GradientDrawable();
                chipBg.setCornerRadius(dp(activity, 14));
                if (focused) {
                    chipBg.setColor(blendAlpha(color, 0x3D));
                    chipBg.setStroke(dp(activity, 2), color);
                } else if (selected) {
                    chipBg.setColor(Color.parseColor("#1E293B"));
                    chipBg.setStroke(dp(activity, 1), blendAlpha(color, 0xB8));
                } else {
                    chipBg.setColor(Color.parseColor("#0F172A"));
                    chipBg.setStroke(dp(activity, 1), Color.parseColor("#1E293B"));
                }
                chip.setBackground(chipBg);

                View dot = new View(activity);
                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                dotBg.setColor(selected ? color : blendAlpha(color, 0x44));
                dot.setBackground(dotBg);
                LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(activity, 8), dp(activity, 8));
                dLp.setMarginEnd(dp(activity, 5));
                dot.setLayoutParams(dLp);
                chip.addView(dot);

                TextView tvName = new TextView(activity);
                tvName.setText(getShortName(sum.id, fullOpponentNames));
                tvName.setTextColor(selected ? Color.parseColor("#F1F5F9") : Color.parseColor("#64748B"));
                tvName.setTextSize(11.5f);
                tvName.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
                chip.addView(tvName);

                TextView tvStat = new TextView(activity);
                String statText = sum.activeAtEnd
                        ? (" " + sum.latestElo)
                        : (" 峰" + sum.peakElo);
                tvStat.setText(statText);
                tvStat.setTextColor(selected
                        ? (sum.activeAtEnd ? Color.parseColor("#94A3B8") : Color.parseColor("#64748B"))
                        : Color.parseColor("#475569"));
                tvStat.setTextSize(10.5f);
                chip.addView(tvStat);

                chip.setOnClickListener(v -> {
                    if (state.focusedId != null) {
                        state.focusedId = null;
                    } else if (state.selectedIds.contains(sum.id)) {
                        if (state.selectedIds.size() > 1) {
                            state.selectedIds.remove(sum.id);
                            state.activePreset = null;
                        }
                    } else {
                        state.selectedIds.add(sum.id);
                        state.activePreset = null;
                    }
                    RpgDiagLog.log("ELO_CHART", "toggle opp=" + sum.id + " selectedCount=" + state.selectedIds.size());
                    refreshAll[0].run();
                });

                chip.setOnLongClickListener(v -> {
                    if (sum.id.equals(state.focusedId)) {
                        state.focusedId = null;
                    } else {
                        state.selectedIds.add(sum.id);
                        state.focusedId = sum.id;
                    }
                    RpgDiagLog.log("ELO_CHART", "focus opp=" + state.focusedId);
                    refreshAll[0].run();
                    return true;
                });

                legendFlow.addView(chip);
            }
        };

        chartView.setOnScrubListener(index -> {
            if (index != state.scrubIndex) {
                state.scrubIndex = index;
                refreshReadout.run();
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

    private static final class DialogState {
        boolean fullTimeline;
        String activePreset;
        List<EraBountyCalibrator.EloTimelineSnapshot> snapshots;
        int scrubIndex;
        Set<String> selectedIds;
        String focusedId;
    }

    private static final class OpponentSummary {
        final String id;
        final boolean activeAtEnd;
        final int latestElo;
        final int peakElo;

        OpponentSummary(String id, boolean activeAtEnd, int latestElo, int peakElo) {
            this.id = id;
            this.activeAtEnd = activeAtEnd;
            this.latestElo = latestElo;
            this.peakElo = peakElo;
        }
    }

    private static List<OpponentSummary> buildOpponentSummaries(
            List<EraBountyCalibrator.EloTimelineSnapshot> snapshots) {
        Map<String, Integer> peakMap = new LinkedHashMap<>();
        Map<String, Integer> lastSeenMap = new HashMap<>();
        for (EraBountyCalibrator.EloTimelineSnapshot snap : snapshots) {
            for (Map.Entry<String, EraBountyCalibrator.RewardTriple> e : snap.ratings.entrySet()) {
                String id = e.getKey();
                int elo = e.getValue().benchmarkElo;
                Integer curPeak = peakMap.get(id);
                if (curPeak == null || elo > curPeak) {
                    peakMap.put(id, elo);
                }
                lastSeenMap.put(id, elo);
            }
        }
        EraBountyCalibrator.EloTimelineSnapshot endSnap =
                snapshots.isEmpty() ? null : snapshots.get(snapshots.size() - 1);
        List<OpponentSummary> list = new ArrayList<>(peakMap.size());
        for (String id : peakMap.keySet()) {
            boolean activeAtEnd = endSnap != null && endSnap.ratings.containsKey(id);
            int latestElo = activeAtEnd
                    ? endSnap.ratings.get(id).benchmarkElo
                    : lastSeenMap.get(id);
            list.add(new OpponentSummary(id, activeAtEnd, latestElo, peakMap.get(id)));
        }
        Collections.sort(list, (a, b) -> {
            if (a.activeAtEnd != b.activeAtEnd) return a.activeAtEnd ? -1 : 1;
            int cmp = Integer.compare(b.latestElo, a.latestElo);
            if (cmp != 0) return cmp;
            return Integer.compare(b.peakElo, a.peakElo);
        });
        return list;
    }

    private static List<String> resolvePresetIds(
            List<EraBountyCalibrator.EloTimelineSnapshot> snapshots,
            String preset) {
        if (snapshots == null || snapshots.isEmpty()) return Collections.emptyList();
        EraBountyCalibrator.EloTimelineSnapshot last = snapshots.get(snapshots.size() - 1);
        if (PRESET_TOP5.equals(preset)) {
            return EraBountyCalibrator.getTopOpponentIdsAt(last, 5);
        }
        if (PRESET_TOP10.equals(preset)) {
            return EraBountyCalibrator.getTopOpponentIdsAt(last, 10);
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
            return out.isEmpty() ? EraBountyCalibrator.getTopOpponentIdsAt(last, 5) : out;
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
            for (String id : selectedIds) {
                if (!id.equals(highlightId)) drawOrder.add(id);
            }
            if (highlightId != null && selectedIds.contains(highlightId)) {
                drawOrder.add(highlightId);
            }

            // 6. Draw smooth monotone cubic spline for each selected series
            for (String oppId : drawOrder) {
                boolean isFocused = focusedId != null && focusedId.equals(oppId);
                boolean isDimmed = focusedId != null && !isFocused;
                boolean isHighlightArea = oppId.equals(highlightId);
                int baseColor = getOpponentColor(oppId);
                int strokeColor = isDimmed ? blendAlpha(baseColor, 0x30) : baseColor;
                float strokeWidth = isFocused ? 3.1f * density : (isDimmed ? 1.3f * density : 2.2f * density);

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
            List<Float> runX = new ArrayList<>();
            List<Float> runY = new ArrayList<>();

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
                float cx = xs.get(0);
                float cy = ys.get(0);
                float r = 5.2f * density;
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

    // =========================================================================
    // Lightweight Flow/Wrap Layout for Interactive Opponent Legend Chips
    // =========================================================================

    private static final class FlowChipLayout extends ViewGroup {
        private final int hGap;
        private final int vGap;

        FlowChipLayout(Context context, int hGapPx, int vGapPx) {
            super(context);
            this.hGap = hGapPx;
            this.vGap = vGapPx;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int maxWidth = MeasureSpec.getSize(widthMeasureSpec);
            int padLeft = getPaddingLeft();
            int padRight = getPaddingRight();
            int availWidth = Math.max(1, maxWidth - padLeft - padRight);

            int x = 0;
            int y = getPaddingTop();
            int rowHeight = 0;

            int childCount = getChildCount();
            int childWSpec = MeasureSpec.makeMeasureSpec(availWidth, MeasureSpec.AT_MOST);
            int childHSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);

            for (int i = 0; i < childCount; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                child.measure(childWSpec, childHSpec);
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + cw > availWidth) {
                    x = 0;
                    y += rowHeight + vGap;
                    rowHeight = 0;
                }
                x += cw + hGap;
                if (ch > rowHeight) rowHeight = ch;
            }
            int totalHeight = y + rowHeight + getPaddingBottom();
            setMeasuredDimension(maxWidth, resolveSize(totalHeight, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int availWidth = Math.max(1, (r - l) - getPaddingLeft() - getPaddingRight());
            int x = getPaddingLeft();
            int y = getPaddingTop();
            int rowHeight = 0;

            int childCount = getChildCount();
            for (int i = 0; i < childCount; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > getPaddingLeft() && (x - getPaddingLeft()) + cw > availWidth) {
                    x = getPaddingLeft();
                    y += rowHeight + vGap;
                    rowHeight = 0;
                }
                child.layout(x, y, x + cw, y + ch);
                x += cw + hGap;
                if (ch > rowHeight) rowHeight = ch;
            }
        }
    }
}
