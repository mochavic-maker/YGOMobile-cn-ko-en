package cn.garymb.ygomobile.rpg.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Beautified dark-mode leaderboard-table modal for picking Side A or Side B decks
 * in the AI Showdown tab.
 *
 * <p>Places the player's own decks (active + saved) cleanly at the top, followed by
 * all active AI decks at the current timeline date sorted by current-period Elo descending,
 * displaying rank medals, AI avatar &amp; name, tier badge, and Elo score.
 */
public final class RpgShowdownDeckPickerDialog {

    public interface OnPickListener {
        void onPick(String key);
    }

    public static final class DeckOption {
        public final String key;
        public final boolean isPlayerDeck;
        public final boolean isActivePlayerDeck;
        public final String oppId;
        public final String displayName;
        public final String subLabel;
        public final String tierLabel;
        public final int elo;
        public final double winRate;
        public int aiRank;

        public DeckOption(String key,
                          boolean isPlayerDeck,
                          boolean isActivePlayerDeck,
                          String oppId,
                          String displayName,
                          String subLabel,
                          String tierLabel,
                          int elo,
                          double winRate,
                          int aiRank) {
            this.key = key;
            this.isPlayerDeck = isPlayerDeck;
            this.isActivePlayerDeck = isActivePlayerDeck;
            this.oppId = oppId;
            this.displayName = displayName != null ? displayName : "";
            this.subLabel = subLabel != null ? subLabel : "";
            this.tierLabel = tierLabel != null ? tierLabel : "";
            this.elo = elo;
            this.winRate = winRate;
            this.aiRank = aiRank;
        }
    }

    private RpgShowdownDeckPickerDialog() {}

    /**
     * Sorts deck options so player decks stay at the top in original order while AI decks
     * are placed below sorted by current-period Elo descending (tie-break by win rate desc,
     * then key asc) with 1-based {@code aiRank} assigned.
     */
    public static List<DeckOption> sortOptions(List<DeckOption> raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();
        List<DeckOption> playerDecks = new ArrayList<>();
        List<DeckOption> aiDecks = new ArrayList<>();
        for (DeckOption opt : raw) {
            if (opt == null) continue;
            if (opt.isPlayerDeck) {
                opt.aiRank = -1;
                playerDecks.add(opt);
            } else {
                aiDecks.add(opt);
            }
        }
        Collections.sort(aiDecks, (a, b) -> {
            int cmp = Integer.compare(b.elo, a.elo);
            if (cmp != 0) return cmp;
            cmp = Double.compare(b.winRate, a.winRate);
            if (cmp != 0) return cmp;
            String ka = a.key != null ? a.key : "";
            String kb = b.key != null ? b.key : "";
            return ka.compareTo(kb);
        });
        for (int i = 0; i < aiDecks.size(); i++) {
            aiDecks.get(i).aiRank = i + 1;
        }
        List<DeckOption> merged = new ArrayList<>(playerDecks.size() + aiDecks.size());
        merged.addAll(playerDecks);
        merged.addAll(aiDecks);
        return merged;
    }

    public static void show(final Activity activity,
                            final boolean isSideA,
                            final String timelineDate,
                            final boolean isCustomElo,
                            final List<DeckOption> rawOptions,
                            final String currentKeyA,
                            final String currentKeyB,
                            final OnPickListener listener) {
        if (activity == null || rawOptions == null || rawOptions.isEmpty()) return;

        final List<DeckOption> sorted = sortOptions(rawOptions);
        final List<DeckOption> playerDecks = new ArrayList<>();
        final List<DeckOption> aiDecks = new ArrayList<>();
        for (DeckOption o : sorted) {
            if (o.isPlayerDeck) playerDecks.add(o);
            else aiDecks.add(o);
        }

        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        final DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        final boolean isLandscape = dm.widthPixels > dm.heightPixels;
        final int sideAccentColor = isSideA ? Color.parseColor("#38BDF8") : Color.parseColor("#A78BFA");

        // Root dark modal container
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(Color.parseColor("#0B1120"));
        rootBg.setCornerRadius(dp(activity, 16));
        rootBg.setStroke(dp(activity, 1), Color.parseColor("#334155"));
        root.setBackground(rootBg);
        root.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12));

        // 1. Header bar
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout titleRow = new LinearLayout(activity);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView sideBadge = new TextView(activity);
        sideBadge.setText(isSideA ? "A 方" : "B 方");
        sideBadge.setTextColor(Color.parseColor("#F8FAFC"));
        sideBadge.setTextSize(11f);
        sideBadge.setTypeface(null, Typeface.BOLD);
        GradientDrawable sideBadgeBg = new GradientDrawable();
        sideBadgeBg.setColor(isSideA ? Color.parseColor("#0284C7") : Color.parseColor("#7C3AED"));
        sideBadgeBg.setCornerRadius(dp(activity, 6));
        sideBadge.setBackground(sideBadgeBg);
        sideBadge.setPadding(dp(activity, 7), dp(activity, 2), dp(activity, 7), dp(activity, 2));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.setMarginEnd(dp(activity, 8));
        sideBadge.setLayoutParams(sbLp);
        titleRow.addView(sideBadge);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(isSideA ? "选择 A 方出战卡组" : "选择 B 方出战卡组");
        tvTitle.setTextColor(Color.parseColor("#F8FAFC"));
        tvTitle.setTextSize(16f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        titleRow.addView(tvTitle);
        titleCol.addView(titleRow);

        TextView tvSub = new TextView(activity);
        String safeDate = timelineDate != null ? timelineDate : "";
        tvSub.setText("时间轴 " + safeDate + (isCustomElo ? " · ★已重算Elo" : "") + " · 点击任意行立即选用");
        tvSub.setTextColor(Color.parseColor("#94A3B8"));
        tvSub.setTextSize(11.5f);
        tvSub.setPadding(0, dp(activity, 3), 0, 0);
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

        // 2. Scrollable content
        ScrollView scroll = new ScrollView(activity);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        scLp.topMargin = dp(activity, 10);
        scroll.setLayoutParams(scLp);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, dp(activity, 4));
        scroll.addView(body);
        root.addView(scroll);

        // 2a. Top Section: My Decks (Player active + saved decks)
        if (!playerDecks.isEmpty()) {
            LinearLayout playerCard = makeTableCard(activity);
            LinearLayout.LayoutParams pcLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pcLp.bottomMargin = dp(activity, 12);
            playerCard.setLayoutParams(pcLp);

            LinearLayout pHdr = new LinearLayout(activity);
            pHdr.setOrientation(LinearLayout.HORIZONTAL);
            pHdr.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable pHdrBg = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{Color.parseColor("#0F766E"), Color.parseColor("#115E59")});
            pHdrBg.setCornerRadii(new float[]{
                    dp(activity, 9), dp(activity, 9),
                    dp(activity, 9), dp(activity, 9),
                    0f, 0f, 0f, 0f});
            pHdr.setBackground(pHdrBg);
            pHdr.setPadding(dp(activity, 10), dp(activity, 7), dp(activity, 10), dp(activity, 7));

            TextView tvMyTitle = new TextView(activity);
            tvMyTitle.setText("🃏 我的牌组（" + playerDecks.size() + " 套）");
            tvMyTitle.setTextColor(Color.parseColor("#F0FDFA"));
            tvMyTitle.setTextSize(11.5f);
            tvMyTitle.setTypeface(null, Typeface.BOLD);
            tvMyTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            pHdr.addView(tvMyTitle);

            TextView tvMyHint = new TextView(activity);
            tvMyHint.setText("玩家自构");
            tvMyHint.setTextColor(Color.parseColor("#99F6E4"));
            tvMyHint.setTextSize(10.5f);
            pHdr.addView(tvMyHint);
            playerCard.addView(pHdr);

            for (int i = 0; i < playerDecks.size(); i++) {
                final DeckOption opt = playerDecks.get(i);
                playerCard.addView(makeDivider(activity));
                boolean isCurTarget = (isSideA ? opt.key.equals(currentKeyA) : opt.key.equals(currentKeyB));
                boolean isA = opt.key.equals(currentKeyA);
                boolean isB = opt.key.equals(currentKeyB);

                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(dp(activity, 46));
                row.setPadding(dp(activity, 6), dp(activity, 7), dp(activity, 10), dp(activity, 7));
                if (isCurTarget) {
                    row.setBackgroundColor(blendAlpha(sideAccentColor, 0x26));
                } else {
                    row.setBackgroundColor((i % 2 == 0)
                            ? Color.parseColor("#111C31")
                            : Color.parseColor("#16243D"));
                }

                row.addView(makeSideAccentBar(activity, isA, isB, isSideA));

                // Kind pill (当前 / 已存)
                TextView kindBadge = new TextView(activity);
                kindBadge.setText(opt.isActivePlayerDeck ? "当前" : "已存");
                kindBadge.setTextSize(10f);
                kindBadge.setTypeface(null, Typeface.BOLD);
                kindBadge.setGravity(Gravity.CENTER);
                int kColor = opt.isActivePlayerDeck ? Color.parseColor("#34D399") : Color.parseColor("#38BDF8");
                kindBadge.setTextColor(kColor);
                GradientDrawable kBg = new GradientDrawable();
                kBg.setColor(blendAlpha(kColor, 0x26));
                kBg.setCornerRadius(dp(activity, 5));
                kBg.setStroke(dp(activity, 1), blendAlpha(kColor, 0x66));
                kindBadge.setBackground(kBg);
                kindBadge.setPadding(dp(activity, 6), dp(activity, 2), dp(activity, 6), dp(activity, 2));
                LinearLayout.LayoutParams kLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                kLp.setMarginEnd(dp(activity, 8));
                kindBadge.setLayoutParams(kLp);
                row.addView(kindBadge);

                LinearLayout infoCol = new LinearLayout(activity);
                infoCol.setOrientation(LinearLayout.VERTICAL);
                infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView tvName = new TextView(activity);
                tvName.setText(opt.displayName);
                tvName.setTextColor(Color.parseColor("#F8FAFC"));
                tvName.setTextSize(12.5f);
                tvName.setTypeface(null, Typeface.BOLD);
                tvName.setSingleLine(true);
                tvName.setEllipsize(TextUtils.TruncateAt.END);
                infoCol.addView(tvName);

                if (!opt.subLabel.isEmpty()) {
                    TextView tvSubRow = new TextView(activity);
                    tvSubRow.setText(opt.subLabel);
                    tvSubRow.setTextColor(Color.parseColor("#94A3B8"));
                    tvSubRow.setTextSize(10.5f);
                    tvSubRow.setSingleLine(true);
                    tvSubRow.setEllipsize(TextUtils.TruncateAt.END);
                    tvSubRow.setPadding(0, dp(activity, 1), 0, 0);
                    infoCol.addView(tvSubRow);
                }
                row.addView(infoCol);

                if (opt.elo > 0) {
                    LinearLayout eloCol = new LinearLayout(activity);
                    eloCol.setOrientation(LinearLayout.HORIZONTAL);
                    eloCol.setGravity(Gravity.CENTER_VERTICAL);
                    LinearLayout.LayoutParams ecLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    ecLp.setMarginStart(dp(activity, 6));
                    eloCol.setLayoutParams(ecLp);

                    if (!opt.tierLabel.isEmpty()) {
                        int tColor = getTierColor(opt.tierLabel);
                        TextView tvTier = new TextView(activity);
                        tvTier.setText(opt.tierLabel + "档");
                        tvTier.setTextColor(tColor);
                        tvTier.setTextSize(9.5f);
                        tvTier.setTypeface(null, Typeface.BOLD);
                        GradientDrawable tBg = new GradientDrawable();
                        tBg.setColor(blendAlpha(tColor, 0x24));
                        tBg.setCornerRadius(dp(activity, 5));
                        tBg.setStroke(dp(activity, 1), blendAlpha(tColor, 0x66));
                        tvTier.setBackground(tBg);
                        tvTier.setPadding(dp(activity, 5), dp(activity, 1), dp(activity, 5), dp(activity, 1));
                        LinearLayout.LayoutParams tlLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        tlLp.setMarginEnd(dp(activity, 5));
                        tvTier.setLayoutParams(tlLp);
                        eloCol.addView(tvTier);
                    }

                    TextView tvElo = new TextView(activity);
                    tvElo.setText(String.valueOf(opt.elo));
                    tvElo.setTextColor(Color.parseColor("#FDE68A"));
                    tvElo.setTextSize(12f);
                    tvElo.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                    eloCol.addView(tvElo);
                    row.addView(eloCol);
                }

                if (isA || isB) {
                    row.addView(makeAssignedSidePill(activity, isA, isB));
                }

                row.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (listener != null) listener.onPick(opt.key);
                });
                playerCard.addView(row);
            }
            body.addView(playerCard);
        }

        // 2b. Bottom Section: Current-Period AI Decks Ranked by Elo Descending
        if (!aiDecks.isEmpty()) {
            LinearLayout secRow = new LinearLayout(activity);
            secRow.setOrientation(LinearLayout.HORIZONTAL);
            secRow.setGravity(Gravity.CENTER_VERTICAL);
            secRow.setPadding(dp(activity, 2), 0, dp(activity, 2), dp(activity, 6));

            TextView tvSec = new TextView(activity);
            tvSec.setText("⚔️ 当期 AI 牌组（共 " + aiDecks.size() + " 位 · 按当期 Elo 降序）");
            tvSec.setTextColor(Color.parseColor("#CBD5E1"));
            tvSec.setTextSize(11.5f);
            tvSec.setTypeface(null, Typeface.BOLD);
            tvSec.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            secRow.addView(tvSec);
            body.addView(secRow);

            LinearLayout aiCard = makeTableCard(activity);
            aiCard.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // 4-column Gradient Header Bar
            LinearLayout hdrRow = new LinearLayout(activity);
            hdrRow.setOrientation(LinearLayout.HORIZONTAL);
            hdrRow.setGravity(Gravity.CENTER_VERTICAL);
            int[] hdrGrad = isSideA
                    ? new int[]{Color.parseColor("#2563EB"), Color.parseColor("#1E40AF")}
                    : new int[]{Color.parseColor("#7C3AED"), Color.parseColor("#5B21B6")};
            GradientDrawable hdrBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, hdrGrad);
            hdrBg.setCornerRadii(new float[]{
                    dp(activity, 9), dp(activity, 9),
                    dp(activity, 9), dp(activity, 9),
                    0f, 0f, 0f, 0f});
            hdrRow.setBackground(hdrBg);
            hdrRow.setPadding(dp(activity, 6), dp(activity, 8), dp(activity, 8), dp(activity, 8));

            View hdrSpacer = new View(activity);
            hdrSpacer.setLayoutParams(new LinearLayout.LayoutParams(dp(activity, 6), dp(activity, 1)));
            hdrRow.addView(hdrSpacer);

            hdrRow.addView(makeHeaderCell(activity, "排名", 0.80f, Gravity.CENTER));
            hdrRow.addView(makeHeaderCell(activity, "AI 名称", 3.15f, Gravity.START | Gravity.CENTER_VERTICAL));
            hdrRow.addView(makeHeaderCell(activity, "档位", 0.90f, Gravity.CENTER));
            hdrRow.addView(makeHeaderCell(activity, "Elo 积分", 1.15f, Gravity.CENTER));
            aiCard.addView(hdrRow);

            for (int i = 0; i < aiDecks.size(); i++) {
                final DeckOption opt = aiDecks.get(i);
                aiCard.addView(makeDivider(activity));

                boolean isCurTarget = (isSideA ? opt.key.equals(currentKeyA) : opt.key.equals(currentKeyB));
                boolean isA = opt.key.equals(currentKeyA);
                boolean isB = opt.key.equals(currentKeyB);

                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(dp(activity, 48));
                row.setPadding(dp(activity, 6), dp(activity, 6), dp(activity, 8), dp(activity, 6));
                if (isCurTarget) {
                    row.setBackgroundColor(blendAlpha(sideAccentColor, 0x26));
                } else {
                    row.setBackgroundColor((i % 2 == 0)
                            ? Color.parseColor("#111C31")
                            : Color.parseColor("#16243D"));
                }

                row.addView(makeSideAccentBar(activity, isA, isB, isSideA));

                // Col 1: Rank badge (Gold / Silver / Bronze for Top 3)
                LinearLayout rankCell = new LinearLayout(activity);
                rankCell.setGravity(Gravity.CENTER);
                rankCell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.80f));
                TextView tvRank = new TextView(activity);
                tvRank.setText(String.valueOf(opt.aiRank));
                tvRank.setGravity(Gravity.CENTER);
                tvRank.setTextSize(11.5f);
                tvRank.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                tvRank.setMinWidth(dp(activity, 24));
                tvRank.setPadding(dp(activity, 5), dp(activity, 2), dp(activity, 5), dp(activity, 2));
                GradientDrawable rkBg = new GradientDrawable();
                rkBg.setCornerRadius(dp(activity, 6));
                if (opt.aiRank == 1) {
                    rkBg.setColor(Color.parseColor("#38F59E0B"));
                    rkBg.setStroke(dp(activity, 1), Color.parseColor("#88FBBF24"));
                    tvRank.setTextColor(Color.parseColor("#FBBF24"));
                } else if (opt.aiRank == 2) {
                    rkBg.setColor(Color.parseColor("#2EE2E8F0"));
                    rkBg.setStroke(dp(activity, 1), Color.parseColor("#66CBD5E1"));
                    tvRank.setTextColor(Color.parseColor("#E2E8F0"));
                } else if (opt.aiRank == 3) {
                    rkBg.setColor(Color.parseColor("#33FB923C"));
                    rkBg.setStroke(dp(activity, 1), Color.parseColor("#66FB923C"));
                    tvRank.setTextColor(Color.parseColor("#FB923C"));
                } else {
                    rkBg.setColor(Color.parseColor("#1E293B"));
                    tvRank.setTextColor(Color.parseColor("#CBD5E1"));
                }
                tvRank.setBackground(rkBg);
                rankCell.addView(tvRank);
                row.addView(rankCell);

                // Col 2: Avatar + AI Name + Subtitle (+ A/B pill if slotted)
                LinearLayout nameCell = new LinearLayout(activity);
                nameCell.setOrientation(LinearLayout.HORIZONTAL);
                nameCell.setGravity(Gravity.CENTER_VERTICAL);
                nameCell.setPadding(dp(activity, 2), 0, dp(activity, 4), 0);
                nameCell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 3.15f));

                if (opt.oppId != null && !opt.oppId.isEmpty()) {
                    ImageView av = new ImageView(activity);
                    LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(activity, 30), dp(activity, 30));
                    alp.setMarginEnd(dp(activity, 7));
                    av.setLayoutParams(alp);
                    av.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    av.setPadding(dp(activity, 1), dp(activity, 1), dp(activity, 1), dp(activity, 1));
                    av.setBackground(RpgCardArtLoader.createAvatarPlaceholderDrawable());
                    RpgCardArtLoader.loadOpponentAvatarInto(activity, av, opt.oppId);
                    nameCell.addView(av);
                }

                LinearLayout textCol = new LinearLayout(activity);
                textCol.setOrientation(LinearLayout.VERTICAL);
                textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                LinearLayout nameLine = new LinearLayout(activity);
                nameLine.setOrientation(LinearLayout.HORIZONTAL);
                nameLine.setGravity(Gravity.CENTER_VERTICAL);

                TextView tvName = new TextView(activity);
                tvName.setText(opt.displayName);
                tvName.setTextColor(Color.parseColor("#F8FAFC"));
                tvName.setTextSize(12.5f);
                tvName.setTypeface(null, Typeface.BOLD);
                tvName.setSingleLine(true);
                tvName.setEllipsize(TextUtils.TruncateAt.END);
                tvName.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                nameLine.addView(tvName);

                if (isA || isB) {
                    nameLine.addView(makeAssignedSidePill(activity, isA, isB));
                }
                textCol.addView(nameLine);

                if (!opt.subLabel.isEmpty()) {
                    TextView tvMeta = new TextView(activity);
                    tvMeta.setText(opt.subLabel);
                    tvMeta.setTextColor(Color.parseColor("#94A3B8"));
                    tvMeta.setTextSize(10f);
                    tvMeta.setSingleLine(true);
                    tvMeta.setEllipsize(TextUtils.TruncateAt.END);
                    tvMeta.setPadding(0, dp(activity, 1), 0, 0);
                    textCol.addView(tvMeta);
                }
                nameCell.addView(textCol);
                row.addView(nameCell);

                // Col 3: Tier Badge Pill (S / A / B / C / D)
                LinearLayout tierCell = new LinearLayout(activity);
                tierCell.setGravity(Gravity.CENTER);
                tierCell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.90f));
                String tier = !opt.tierLabel.isEmpty() ? opt.tierLabel : "B";
                int tColor = getTierColor(tier);
                TextView tvTier = new TextView(activity);
                tvTier.setText(tier + " 档");
                tvTier.setTextColor(tColor);
                tvTier.setTextSize(10.5f);
                tvTier.setTypeface(null, Typeface.BOLD);
                tvTier.setGravity(Gravity.CENTER);
                GradientDrawable tBg = new GradientDrawable();
                tBg.setColor(blendAlpha(tColor, 0x24));
                tBg.setCornerRadius(dp(activity, 6));
                tBg.setStroke(dp(activity, 1), blendAlpha(tColor, 0x66));
                tvTier.setBackground(tBg);
                tvTier.setPadding(dp(activity, 6), dp(activity, 2), dp(activity, 6), dp(activity, 2));
                tierCell.addView(tvTier);
                row.addView(tierCell);

                // Col 4: Elo Score
                TextView tvElo = new TextView(activity);
                tvElo.setText(opt.elo > 0 ? String.valueOf(opt.elo) : "—");
                tvElo.setGravity(Gravity.CENTER);
                tvElo.setTextSize(12.5f);
                tvElo.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                tvElo.setTextColor(opt.aiRank == 1
                        ? Color.parseColor("#FDE68A")
                        : Color.parseColor("#F8FAFC"));
                tvElo.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f));
                row.addView(tvElo);

                row.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (listener != null) listener.onPick(opt.key);
                });
                aiCard.addView(row);
            }
            body.addView(aiCard);
        }

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    Math.round(dm.widthPixels * 0.95f),
                    Math.round(dm.heightPixels * (isLandscape ? 0.92f : 0.85f)));
        }
        dialog.show();
    }

    private static LinearLayout makeTableCard(Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#0F172A"));
        bg.setCornerRadius(dp(ctx, 10));
        bg.setStroke(dp(ctx, 1), Color.parseColor("#24344D"));
        card.setBackground(bg);
        card.setClipToOutline(true);
        return card;
    }

    private static View makeDivider(Context ctx) {
        View div = new View(ctx);
        div.setBackgroundColor(Color.parseColor("#1B2840"));
        div.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return div;
    }

    private static View makeSideAccentBar(Context ctx, boolean isA, boolean isB, boolean editingA) {
        View bar = new View(ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(ctx, 2));
        if ((editingA && isA) || (!editingA && isB)) {
            bg.setColor(editingA ? Color.parseColor("#38BDF8") : Color.parseColor("#A78BFA"));
        } else if (isA) {
            bg.setColor(blendAlpha(Color.parseColor("#38BDF8"), 0x80));
        } else if (isB) {
            bg.setColor(blendAlpha(Color.parseColor("#A78BFA"), 0x80));
        } else {
            bg.setColor(Color.TRANSPARENT);
        }
        bar.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ctx, 3), dp(ctx, 26));
        lp.setMarginEnd(dp(ctx, 3));
        bar.setLayoutParams(lp);
        return bar;
    }

    private static TextView makeAssignedSidePill(Context ctx, boolean isA, boolean isB) {
        TextView tv = new TextView(ctx);
        String text = (isA && isB) ? "A·B" : (isA ? "A方" : "B方");
        int col = (isA && isB) ? Color.parseColor("#FBBF24")
                : (isA ? Color.parseColor("#38BDF8") : Color.parseColor("#C084FC"));
        tv.setText(text);
        tv.setTextColor(col);
        tv.setTextSize(9.5f);
        tv.setTypeface(null, Typeface.BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(blendAlpha(col, 0x26));
        bg.setCornerRadius(dp(ctx, 4));
        tv.setBackground(bg);
        tv.setPadding(dp(ctx, 5), dp(ctx, 1), dp(ctx, 5), dp(ctx, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(ctx, 5));
        tv.setLayoutParams(lp);
        return tv;
    }

    private static TextView makeHeaderCell(Context ctx, String text, float weight, int gravity) {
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
}
