package cn.garymb.ygomobile.rpg.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Persistent player save data for the OCG RPG progression mode.
 */
public class RpgProfile {
    /** 1500 tokens = 10 packs of Vol.1 at historical 150 JPY/pack. */
    public static final int DEFAULT_STARTING_TOKENS = 1500;
    public static final String DEFAULT_START_DATE = "1999-02-04";

    public int tokens = DEFAULT_STARTING_TOKENS;
    public int dust = 120;
    /** Player-controlled timeline date (YYYY-MM-DD). */
    public String currentTimelineDate = DEFAULT_START_DATE;

    /** Owned card counts keyed by 8-digit Konami passcode. */
    public Map<Integer, Integer> collection = new HashMap<>();
    /** Pack opening counts keyed by pack id. */
    public Map<String, Integer> packsOpened = new HashMap<>();
    /** Claimed historical special promo event IDs. */
    public Set<String> claimedEventIds = new LinkedHashSet<>();
    /** Consecutive packs opened without pulling R or higher. */
    public int packsSinceLastRare = 0;

    public static final int RECENT_MATCH_WINDOW = 20;

    public int wins = 0;
    public int losses = 0;
    public int draws = 0;
    public int tournamentWins = 0;
    public int tournamentsPlayed = 0;

    /**
     * Per-(timelineDate|opponentId) rolling list of up to 20 most recent duel outcomes ("W", "L", "D").
     */
    public Map<String, List<String>> recentMatchHistory = new HashMap<>();

    /** Active RPG deck (card passcodes). */
    public List<Integer> activeDeckMain = new ArrayList<>();
    public List<Integer> activeDeckExtra = new ArrayList<>();

    /** Multi-deck saved presets for easy switching and editing. */
    public List<SavedDeck> savedDecks = new ArrayList<>();
    /** Optional ID of the saved deck currently loaded in the editor. */
    public String activeDeckId = null;
    /** Optional manual AI strategy override for the active deck (null/empty = auto infer). */
    public String activeDeckAiStyle = null;

    /** User-customized navigation tab order (stores logical TAB_* IDs). */
    public List<Integer> tabOrder = new ArrayList<>();

    /**
     * Returns a sanitized permutation of [0, tabCount) preserving the user's saved tab order,
     * dropping invalid/duplicate entries and appending any newly introduced tabs at the end.
     */
    public List<Integer> getNormalizedTabOrder(int tabCount) {
        List<Integer> normalized = new ArrayList<>(Math.max(0, tabCount));
        Set<Integer> seen = new LinkedHashSet<>();
        if (tabOrder != null) {
            for (Integer id : tabOrder) {
                if (id != null && id >= 0 && id < tabCount && seen.add(id)) {
                    normalized.add(id);
                }
            }
        }
        for (int i = 0; i < tabCount; i++) {
            if (seen.add(i)) {
                normalized.add(i);
            }
        }
        return normalized;
    }

    /** Persists a new sanitized tab order. */
    public void setTabOrder(List<Integer> order, int tabCount) {
        this.tabOrder = order != null ? new ArrayList<>(order) : new ArrayList<>();
        this.tabOrder = getNormalizedTabOrder(tabCount);
    }

    public static final String CANON_MODE_ROLE_A = "ROLE_A";
    public static final String CANON_MODE_ROLE_B = "ROLE_B";
    public static final String CANON_MODE_OWN_VS_A = "OWN_VS_A";
    public static final String CANON_MODE_OWN_VS_B = "OWN_VS_B";

    /**
     * Cleared canon duel challenge modes, keyed by "<duelId>|<mode>"
     * where mode is one of ROLE_A / ROLE_B / OWN_VS_A / OWN_VS_B.
     */
    public Set<String> clearedCanonDuelModes = new LinkedHashSet<>();

    public static String canonModeKey(String duelId, String mode) {
        return (duelId != null ? duelId : "") + "|" + (mode != null ? mode : "");
    }

    public void recordCanonDuelClear(String duelId, String mode) {
        if (duelId == null || duelId.isEmpty() || mode == null || mode.isEmpty()) return;
        if (clearedCanonDuelModes == null) {
            clearedCanonDuelModes = new LinkedHashSet<>();
        }
        clearedCanonDuelModes.add(canonModeKey(duelId, mode));
    }

    public boolean isCanonDuelModeCleared(String duelId, String mode) {
        if (clearedCanonDuelModes == null || duelId == null || mode == null) return false;
        return clearedCanonDuelModes.contains(canonModeKey(duelId, mode));
    }

    public int getCanonDuelClearedCount(String duelId) {
        if (clearedCanonDuelModes == null || duelId == null || duelId.isEmpty()) return 0;
        int count = 0;
        if (isCanonDuelModeCleared(duelId, CANON_MODE_ROLE_A)) count++;
        if (isCanonDuelModeCleared(duelId, CANON_MODE_ROLE_B)) count++;
        if (isCanonDuelModeCleared(duelId, CANON_MODE_OWN_VS_A)) count++;
        if (isCanonDuelModeCleared(duelId, CANON_MODE_OWN_VS_B)) count++;
        return count;
    }

    public static class SavedDeck {
        public String id;
        public String name;
        public List<Integer> main = new ArrayList<>();
        public List<Integer> extra = new ArrayList<>();
        public String savedAtDate;
        public long updatedAt;
        /** Optional manual AI strategy override (null/empty = auto infer). */
        public String aiStyleOverride;

        public SavedDeck() {
        }

        public SavedDeck(String id, String name, List<Integer> main, List<Integer> extra, String savedAtDate, long updatedAt) {
            this.id = id;
            this.name = name;
            this.main = main != null ? new ArrayList<>(main) : new ArrayList<>();
            this.extra = extra != null ? new ArrayList<>(extra) : new ArrayList<>();
            this.savedAtDate = savedAtDate;
            this.updatedAt = updatedAt;
        }
    }

    public SavedDeck findSavedDeck(String deckId) {
        if (savedDecks == null || deckId == null) return null;
        for (SavedDeck d : savedDecks) {
            if (d != null && deckId.equals(d.id)) return d;
        }
        return null;
    }

    /**
     * Saves the current active deck under the given name.
     * If a saved deck with the exact same trimmed name already exists, it is updated in place;
     * otherwise a new deck slot is created.
     */
    public SavedDeck saveCurrentDeck(String rawName) {
        if (savedDecks == null) {
            savedDecks = new ArrayList<>();
        }
        String name = rawName != null ? rawName.trim() : "";
        if (name.isEmpty()) {
            name = "我的卡组 " + (savedDecks.size() + 1);
        }
        long now = System.currentTimeMillis();
        for (SavedDeck existing : savedDecks) {
            if (existing != null && name.equals(existing.name)) {
                existing.main = new ArrayList<>(activeDeckMain != null ? activeDeckMain : new ArrayList<>());
                existing.extra = new ArrayList<>(activeDeckExtra != null ? activeDeckExtra : new ArrayList<>());
                existing.savedAtDate = currentTimelineDate;
                existing.updatedAt = now;
                existing.aiStyleOverride = activeDeckAiStyle;
                activeDeckId = existing.id;
                return existing;
            }
        }
        String id = "deck_" + now + "_" + (savedDecks.size() + 1);
        SavedDeck created = new SavedDeck(
                id,
                name,
                activeDeckMain,
                activeDeckExtra,
                currentTimelineDate,
                now
        );
        created.aiStyleOverride = activeDeckAiStyle;
        savedDecks.add(created);
        activeDeckId = created.id;
        return created;
    }

    /** Overwrites a specific existing saved deck slot with the current active deck contents. */
    public boolean overwriteSavedDeck(String deckId) {
        SavedDeck target = findSavedDeck(deckId);
        if (target == null) return false;
        target.main = new ArrayList<>(activeDeckMain != null ? activeDeckMain : new ArrayList<>());
        target.extra = new ArrayList<>(activeDeckExtra != null ? activeDeckExtra : new ArrayList<>());
        target.savedAtDate = currentTimelineDate;
        target.updatedAt = System.currentTimeMillis();
        target.aiStyleOverride = activeDeckAiStyle;
        activeDeckId = target.id;
        return true;
    }

    /** Loads a saved deck into the active deck editor (defensive copy). */
    public boolean loadSavedDeck(String deckId) {
        SavedDeck target = findSavedDeck(deckId);
        if (target == null) return false;
        activeDeckMain = new ArrayList<>(target.main != null ? target.main : new ArrayList<>());
        activeDeckExtra = new ArrayList<>(target.extra != null ? target.extra : new ArrayList<>());
        activeDeckId = target.id;
        activeDeckAiStyle = target.aiStyleOverride;
        return true;
    }

    /** Deletes a saved deck slot without wiping the current active editing buffer. */
    public boolean deleteSavedDeck(String deckId) {
        if (savedDecks == null || deckId == null) return false;
        for (int i = 0; i < savedDecks.size(); i++) {
            SavedDeck d = savedDecks.get(i);
            if (d != null && deckId.equals(d.id)) {
                savedDecks.remove(i);
                if (deckId.equals(activeDeckId)) {
                    activeDeckId = null;
                }
                return true;
            }
        }
        return false;
    }

    public static class RecentMatchStats {
        public final int total;
        public final int wins;
        public final int losses;
        public final int draws;
        public final double winRatePercent;

        public RecentMatchStats(int total, int wins, int losses, int draws) {
            this.total = total;
            this.wins = wins;
            this.losses = losses;
            this.draws = draws;
            this.winRatePercent = total > 0 ? (wins * 100.0 / total) : 0.0;
        }
    }

    public static String recentHistoryKey(String timelineDate, String opponentId) {
        return (timelineDate != null ? timelineDate : DEFAULT_START_DATE) + "|" + (opponentId != null ? opponentId : "");
    }

    public void recordMatchOutcome(String timelineDate, String opponentId, boolean playerWon, boolean isDraw) {
        if (opponentId == null || opponentId.isEmpty()) return;
        if (recentMatchHistory == null) {
            recentMatchHistory = new HashMap<>();
        }
        String key = recentHistoryKey(timelineDate, opponentId);
        List<String> list = recentMatchHistory.get(key);
        if (list == null) {
            list = new ArrayList<>();
            recentMatchHistory.put(key, list);
        }
        list.add(isDraw ? "D" : (playerWon ? "W" : "L"));
        while (list.size() > RECENT_MATCH_WINDOW) {
            list.remove(0);
        }
    }

    public RecentMatchStats getRecentStats(String timelineDate, String opponentId) {
        if (recentMatchHistory == null || opponentId == null) {
            return new RecentMatchStats(0, 0, 0, 0);
        }
        List<String> list = recentMatchHistory.get(recentHistoryKey(timelineDate, opponentId));
        if (list == null || list.isEmpty()) {
            return new RecentMatchStats(0, 0, 0, 0);
        }
        int start = Math.max(0, list.size() - RECENT_MATCH_WINDOW);
        int w = 0, l = 0, d = 0;
        for (int i = start; i < list.size(); i++) {
            String r = list.get(i);
            if ("W".equals(r)) w++;
            else if ("L".equals(r)) l++;
            else if ("D".equals(r)) d++;
        }
        return new RecentMatchStats(w + l + d, w, l, d);
    }

    public int getOwnedCount(int cardId) {
        Integer count = collection.get(cardId);
        return count != null ? count : 0;
    }

    public void addCard(int cardId, int delta) {
        int next = Math.max(0, getOwnedCount(cardId) + delta);
        if (next == 0) {
            collection.remove(cardId);
        } else {
            collection.put(cardId, next);
        }
    }

    public int getTotalOwnedCards() {
        int sum = 0;
        for (Integer c : collection.values()) {
            if (c != null) sum += c;
        }
        return sum;
    }

    /** Persisted Elo rating and win rate for a single AI opponent from an in-app round-robin recalibration. */
    public static class CustomEloEntry {
        public int elo;
        public double winRate;

        public CustomEloEntry() {
        }

        public CustomEloEntry(int elo, double winRate) {
            this.elo = elo;
            this.winRate = winRate;
        }
    }

    /**
     * User-recalibrated AI Elo snapshots from in-app full round-robin tournaments,
     * keyed by timeline date (YYYY-MM-DD) -> (opponentId -> CustomEloEntry).
     */
    public Map<String, Map<String, CustomEloEntry>> customEloSnapshots = new LinkedHashMap<>();

    public void putCustomEloSnapshot(String date, Map<String, CustomEloEntry> entries) {
        if (date == null || date.trim().isEmpty() || entries == null || entries.isEmpty()) return;
        if (customEloSnapshots == null) {
            customEloSnapshots = new LinkedHashMap<>();
        }
        Map<String, CustomEloEntry> copy = new LinkedHashMap<>();
        for (Map.Entry<String, CustomEloEntry> e : entries.entrySet()) {
            if (e.getKey() != null && !e.getKey().isEmpty() && e.getValue() != null) {
                copy.put(e.getKey(), new CustomEloEntry(e.getValue().elo, e.getValue().winRate));
            }
        }
        if (!copy.isEmpty()) {
            customEloSnapshots.put(date.trim(), copy);
        }
    }

    public boolean removeCustomEloSnapshot(String date) {
        if (customEloSnapshots == null || date == null || date.trim().isEmpty()) return false;
        return customEloSnapshots.remove(date.trim()) != null;
    }
}
