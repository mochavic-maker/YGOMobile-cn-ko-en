package cn.garymb.ygomobile.rpg.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Timeline-aware AI opponent with multiple historical deck evolutions (modeled on yugioh-history.com Series 1)
 * and explicit active date windows supporting time-limited event opponents as well as archetype retirement
 * and future revival when new archetype support cards release.
 */
public class AiOpponent {
    public final String id;
    public final String name;
    public final String title;
    public final String unlockDate;
    public final int difficulty; // 1 = Beginner, 2 = Standard, 3 = Ace, 4 = Boss
    public final int winRewardTokens;
    public final int drawRewardTokens;
    public final int lossRewardTokens;
    public final String strategyHint;
    public final List<EraDeckProfile> deckEvolutions;
    public final List<ActiveWindow> activeWindows;

    /**
     * Inclusive date window [startDate, endDate] during which this AI opponent is active on the timeline.
     * {@code endDate == null} means the opponent remains active through the end of the timeline.
     */
    public static class ActiveWindow {
        public final String startDate;
        public final String endDate;
        public final String retireReason;

        public ActiveWindow(String startDate, String endDate) {
            this(startDate, endDate, null);
        }

        public ActiveWindow(String startDate, String endDate, String retireReason) {
            this.startDate = startDate;
            this.endDate = endDate;
            this.retireReason = retireReason;
        }

        public boolean contains(String date) {
            if (date == null || startDate == null) return false;
            if (date.compareTo(startDate) < 0) return false;
            return endDate == null || date.compareTo(endDate) <= 0;
        }

        public boolean isSingleDayEvent() {
            return startDate != null && startDate.equals(endDate);
        }
    }

    public static class EraDeckProfile {
        public final String effectiveDate;
        public final String deckName;
        public final String eraTag;
        public final String description;
        public final Map<Integer, Integer> coreMain;
        public final Map<Integer, Integer> coreExtra;
        public final String fillStyle;
        public final int winRewardTokens;
        public final int drawRewardTokens;
        public final int lossRewardTokens;

        public EraDeckProfile(String effectiveDate, String deckName, String eraTag, String description,
                              Map<Integer, Integer> coreMain, Map<Integer, Integer> coreExtra, String fillStyle) {
            this(effectiveDate, deckName, eraTag, description, coreMain, coreExtra, fillStyle, -1, -1, -1);
        }

        public EraDeckProfile(String effectiveDate, String deckName, String eraTag, String description,
                              Map<Integer, Integer> coreMain, Map<Integer, Integer> coreExtra, String fillStyle,
                              int winRewardTokens, int drawRewardTokens, int lossRewardTokens) {
            this.effectiveDate = effectiveDate;
            this.deckName = deckName;
            this.eraTag = eraTag;
            this.description = description;
            this.coreMain = coreMain != null
                    ? Collections.unmodifiableMap(new LinkedHashMap<>(coreMain))
                    : Collections.emptyMap();
            this.coreExtra = coreExtra != null
                    ? Collections.unmodifiableMap(new LinkedHashMap<>(coreExtra))
                    : Collections.emptyMap();
            this.fillStyle = fillStyle != null ? fillStyle : "GOOD_STUFF";
            this.winRewardTokens = winRewardTokens;
            this.drawRewardTokens = drawRewardTokens;
            this.lossRewardTokens = lossRewardTokens;
        }
    }

    public AiOpponent(String id, String name, String title, String unlockDate,
                      int difficulty, int winRewardTokens, int drawRewardTokens,
                      int lossRewardTokens, String strategyHint,
                      List<EraDeckProfile> deckEvolutions) {
        this(id, name, title, unlockDate, difficulty, winRewardTokens, drawRewardTokens,
                lossRewardTokens, strategyHint, deckEvolutions,
                Collections.singletonList(new ActiveWindow(unlockDate, null, null)));
    }

    public AiOpponent(String id, String name, String title, String unlockDate,
                      int difficulty, int winRewardTokens, int drawRewardTokens,
                      int lossRewardTokens, String strategyHint,
                      List<EraDeckProfile> deckEvolutions,
                      List<ActiveWindow> activeWindows) {
        this.id = id;
        this.name = name;
        this.title = title;
        this.unlockDate = unlockDate;
        this.difficulty = difficulty;
        this.winRewardTokens = winRewardTokens;
        this.drawRewardTokens = drawRewardTokens;
        this.lossRewardTokens = lossRewardTokens;
        this.strategyHint = strategyHint;
        this.deckEvolutions = deckEvolutions != null
                ? Collections.unmodifiableList(deckEvolutions)
                : Collections.emptyList();
        this.activeWindows = (activeWindows != null && !activeWindows.isEmpty())
                ? Collections.unmodifiableList(activeWindows)
                : Collections.singletonList(new ActiveWindow(unlockDate, null, null));
    }

    /** Returns true if this opponent is active on {@code currentDate} under its configured active windows. */
    public boolean isActiveOn(String currentDate) {
        if (currentDate == null || activeWindows == null) return false;
        for (ActiveWindow w : activeWindows) {
            if (w != null && w.contains(currentDate)) {
                return true;
            }
        }
        return false;
    }

    /** Returns the active window covering {@code currentDate}, or {@code null} if inactive. */
    public ActiveWindow getActiveWindowOn(String currentDate) {
        if (currentDate == null || activeWindows == null) return null;
        for (ActiveWindow w : activeWindows) {
            if (w != null && w.contains(currentDate)) {
                return w;
            }
        }
        return null;
    }

    /** Returns true if the opponent is currently in a bounded time-limited window (e.g. Tokyo Dome Finals). */
    public boolean isTimeLimitedOn(String currentDate) {
        ActiveWindow w = getActiveWindowOn(currentDate);
        return w != null && w.endDate != null;
    }

    /** Automatically picks the latest historical deck evolution whose effectiveDate <= currentDate. */
    public EraDeckProfile getActiveDeckProfile(String currentDate) {
        if (deckEvolutions == null || deckEvolutions.isEmpty()) return null;
        EraDeckProfile best = null;
        for (EraDeckProfile p : deckEvolutions) {
            if (currentDate != null && p.effectiveDate != null && p.effectiveDate.compareTo(currentDate) <= 0) {
                if (best == null || p.effectiveDate.compareTo(best.effectiveDate) >= 0) {
                    best = p;
                }
            }
        }
        return best != null ? best : deckEvolutions.get(0);
    }

    public int getWinRewardTokens(String currentDate) {
        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple cal =
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(id, currentDate);
        if (cal != null) return cal.win;
        EraDeckProfile active = getActiveDeckProfile(currentDate);
        return (active != null && active.winRewardTokens > 0) ? active.winRewardTokens : winRewardTokens;
    }

    public int getDrawRewardTokens(String currentDate) {
        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple cal =
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(id, currentDate);
        if (cal != null) return cal.draw;
        EraDeckProfile active = getActiveDeckProfile(currentDate);
        return (active != null && active.drawRewardTokens > 0) ? active.drawRewardTokens : drawRewardTokens;
    }

    public int getLossRewardTokens(String currentDate) {
        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple cal =
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(id, currentDate);
        if (cal != null) return cal.loss;
        EraDeckProfile active = getActiveDeckProfile(currentDate);
        return (active != null && active.lossRewardTokens > 0) ? active.lossRewardTokens : lossRewardTokens;
    }
}
