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

    // ==================== DAILY BATTLE RECORD & PLAYER DECK ELO ====================

    public static final String PLAYER_DECK_ID_PREFIX = "player_deck:";

    public static boolean isPlayerDeckId(String id) {
        return id != null && id.startsWith(PLAYER_DECK_ID_PREFIX);
    }

    /** Daily AI-battle W/L/D counters keyed by timeline date (YYYY-MM-DD). */
    public static class DailyBattleRecord {
        public int wins;
        public int losses;
        public int draws;

        public DailyBattleRecord() {
        }

        public DailyBattleRecord(int wins, int losses, int draws) {
            this.wins = wins;
            this.losses = losses;
            this.draws = draws;
        }

        public int getTotal() {
            return wins + losses + draws;
        }

        public double getWinRatePercent() {
            int total = getTotal();
            return total > 0 ? ((wins + 0.5 * draws) * 100.0 / total) : 0.0;
        }
    }

    /** Per-timeline-date player AI-battle record (wins/losses/draws on that specific day). */
    public Map<String, DailyBattleRecord> dailyBattleRecords = new LinkedHashMap<>();

    public void recordDailyBattleOutcome(String timelineDate, boolean playerWon, boolean isDraw) {
        String date = normalizeTimelineDate(timelineDate);
        if (dailyBattleRecords == null) {
            dailyBattleRecords = new LinkedHashMap<>();
        }
        DailyBattleRecord rec = dailyBattleRecords.get(date);
        if (rec == null) {
            rec = new DailyBattleRecord();
            dailyBattleRecords.put(date, rec);
        }
        if (isDraw) {
            rec.draws++;
        } else if (playerWon) {
            rec.wins++;
        } else {
            rec.losses++;
        }
    }

    /**
     * Converts 1 previously pre-scored provisional loss on {@code timelineDate} into a Win or Draw
     * once a Random Duel completes with a non-loss outcome. No-op if the actual outcome was a loss.
     */
    public void adjustDailyBattleOutcomeFromLoss(String timelineDate, boolean playerWon, boolean isDraw) {
        if (!playerWon && !isDraw) {
            return;
        }
        String date = normalizeTimelineDate(timelineDate);
        if (dailyBattleRecords == null) {
            dailyBattleRecords = new LinkedHashMap<>();
        }
        DailyBattleRecord rec = dailyBattleRecords.get(date);
        if (rec == null) {
            rec = new DailyBattleRecord();
            dailyBattleRecords.put(date, rec);
        }
        if (rec.losses > 0) {
            rec.losses--;
        }
        if (isDraw) {
            rec.draws++;
        } else {
            rec.wins++;
        }
    }

    /** Rolls back 1 pre-scored provisional loss (used only if launching the duel fails before starting). */
    public void rollbackDailyBattleLoss(String timelineDate) {
        if (dailyBattleRecords == null) return;
        String date = normalizeTimelineDate(timelineDate);
        DailyBattleRecord rec = dailyBattleRecords.get(date);
        if (rec == null) return;
        if (rec.losses > 0) {
            rec.losses--;
        }
        if (rec.wins <= 0 && rec.losses <= 0 && rec.draws <= 0) {
            dailyBattleRecords.remove(date);
        }
    }

    public DailyBattleRecord getDailyBattleRecord(String timelineDate) {
        String date = normalizeTimelineDate(timelineDate);
        if (dailyBattleRecords == null) {
            return new DailyBattleRecord(0, 0, 0);
        }
        DailyBattleRecord rec = dailyBattleRecords.get(date);
        return rec != null
                ? new DailyBattleRecord(rec.wins, rec.losses, rec.draws)
                : new DailyBattleRecord(0, 0, 0);
    }

    /** Stable identity for a distinct player deck so different decks are rated independently in daily Elo. */
    public static final class PlayerDeckIdentity {
        public final String key;
        public final String displayName;

        public PlayerDeckIdentity(String key, String displayName) {
            this.key = key;
            this.displayName = displayName;
        }
    }

    /** Resolves a stable distinct identity for the player's currently active deck. */
    public PlayerDeckIdentity resolveActivePlayerDeckIdentity() {
        return resolvePlayerDeckIdentity(activeDeckMain, activeDeckExtra, activeDeckId);
    }

    /** Resolves a stable distinct identity for a saved deck preset. */
    public PlayerDeckIdentity resolveSavedDeckIdentity(SavedDeck savedDeck) {
        if (savedDeck == null) {
            return resolveActivePlayerDeckIdentity();
        }
        String name = (savedDeck.name != null && !savedDeck.name.trim().isEmpty())
                ? savedDeck.name.trim()
                : "已保存卡组";
        return new PlayerDeckIdentity(PLAYER_DECK_ID_PREFIX + savedDeck.id, name);
    }

    /**
     * Resolves a stable distinct identity for the given player deck card lists.
     * Matches an existing {@link SavedDeck} when card multisets match identically; otherwise
     * hashes the sorted Main + Extra deck content so every distinct custom deck receives its own Elo.
     */
    public PlayerDeckIdentity resolvePlayerDeckIdentity(List<Integer> main,
                                                        List<Integer> extra,
                                                        String activeIdHint) {
        String targetSig = computeDeckContentSignature(main, extra);
        SavedDeck hinted = findSavedDeck(activeIdHint);
        if (hinted != null && targetSig.equals(computeDeckContentSignature(hinted.main, hinted.extra))) {
            return resolveSavedDeckIdentity(hinted);
        }
        if (savedDecks != null) {
            for (SavedDeck sd : savedDecks) {
                if (sd != null && targetSig.equals(computeDeckContentSignature(sd.main, sd.extra))) {
                    return resolveSavedDeckIdentity(sd);
                }
            }
        }
        String hash8 = computeShortDeckHash(targetSig);
        String shortTag = hash8.substring(0, 4).toUpperCase(java.util.Locale.US);
        String label = (hinted != null && hinted.name != null && !hinted.name.trim().isEmpty())
                ? (hinted.name.trim() + "(改#" + shortTag + ")")
                : ("自组卡组#" + shortTag);
        return new PlayerDeckIdentity(PLAYER_DECK_ID_PREFIX + "custom_" + hash8, label);
    }

    private static String computeDeckContentSignature(List<Integer> main, List<Integer> extra) {
        List<Integer> sm = new ArrayList<>();
        if (main != null) {
            for (Integer id : main) {
                if (id != null && id > 0) sm.add(id);
            }
        }
        java.util.Collections.sort(sm);
        List<Integer> se = new ArrayList<>();
        if (extra != null) {
            for (Integer id : extra) {
                if (id != null && id > 0) se.add(id);
            }
        }
        java.util.Collections.sort(se);
        StringBuilder sb = new StringBuilder(sm.size() * 9 + se.size() * 9 + 4);
        for (int i = 0; i < sm.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(sm.get(i));
        }
        sb.append('|');
        for (int i = 0; i < se.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(se.get(i));
        }
        return sb.toString();
    }

    private static String computeShortDeckHash(String signature) {
        int hash = 0x811c9dc5;
        if (signature != null) {
            for (int i = 0; i < signature.length(); i++) {
                hash ^= signature.charAt(i);
                hash *= 0x01000193;
            }
        }
        return String.format(java.util.Locale.US, "%08x", hash);
    }

    /** Per-player-deck head-to-head match history against AI opponents on a specific timeline date. */
    public static class PlayerDeckDailyEloHistory {
        public String deckKey;
        public String deckName;
        /** opponentId -> [playerWins, playerLosses, draws] */
        public Map<String, int[]> vsAi = new LinkedHashMap<>();

        public PlayerDeckDailyEloHistory() {
        }

        public PlayerDeckDailyEloHistory(String deckKey, String deckName) {
            this.deckKey = deckKey;
            this.deckName = deckName;
        }

        public int getTotalWins() {
            int sum = 0;
            if (vsAi != null) {
                for (int[] rec : vsAi.values()) {
                    if (rec != null && rec.length >= 1) sum += rec[0];
                }
            }
            return sum;
        }

        public int getTotalLosses() {
            int sum = 0;
            if (vsAi != null) {
                for (int[] rec : vsAi.values()) {
                    if (rec != null && rec.length >= 2) sum += rec[1];
                }
            }
            return sum;
        }

        public int getTotalDraws() {
            int sum = 0;
            if (vsAi != null) {
                for (int[] rec : vsAi.values()) {
                    if (rec != null && rec.length >= 3) sum += rec[2];
                }
            }
            return sum;
        }

        public int getTotalGames() {
            return getTotalWins() + getTotalLosses() + getTotalDraws();
        }

        public double getWinRatePercent() {
            int total = getTotalGames();
            return total > 0 ? ((getTotalWins() + 0.5 * getTotalDraws()) * 100.0 / total) : 0.0;
        }
    }

    /**
     * Player-deck duel history used for daily Bradley-Terry Elo ranking,
     * keyed by timeline date (YYYY-MM-DD) -> (playerDeckKey -> PlayerDeckDailyEloHistory).
     */
    public Map<String, Map<String, PlayerDeckDailyEloHistory>> dailyPlayerEloHistory = new LinkedHashMap<>();

    public void recordPlayerDeckEloMatch(String timelineDate,
                                         String deckKey,
                                         String deckName,
                                         String opponentId,
                                         boolean playerWon,
                                         boolean isDraw) {
        if (deckKey == null || deckKey.trim().isEmpty()
                || opponentId == null || opponentId.trim().isEmpty()) {
            return;
        }
        String date = normalizeTimelineDate(timelineDate);
        if (dailyPlayerEloHistory == null) {
            dailyPlayerEloHistory = new LinkedHashMap<>();
        }
        Map<String, PlayerDeckDailyEloHistory> byDeck = dailyPlayerEloHistory.get(date);
        if (byDeck == null) {
            byDeck = new LinkedHashMap<>();
            dailyPlayerEloHistory.put(date, byDeck);
        }
        PlayerDeckDailyEloHistory hist = byDeck.get(deckKey);
        if (hist == null) {
            hist = new PlayerDeckDailyEloHistory(deckKey, deckName != null ? deckName : deckKey);
            byDeck.put(deckKey, hist);
        } else if (deckName != null && !deckName.trim().isEmpty()) {
            hist.deckName = deckName.trim();
        }
        if (hist.vsAi == null) {
            hist.vsAi = new LinkedHashMap<>();
        }
        int[] rec = hist.vsAi.get(opponentId);
        if (rec == null || rec.length < 3) {
            rec = new int[3];
            hist.vsAi.put(opponentId, rec);
        }
        if (isDraw) {
            rec[2]++;
        } else if (playerWon) {
            rec[0]++;
        } else {
            rec[1]++;
        }
    }

    /**
     * Converts 1 previously pre-scored provisional loss for {@code deckKey} vs {@code opponentId}
     * into a Win or Draw once a Random Duel completes with a non-loss outcome.
     * No-op if the actual outcome was a loss (already pre-recorded before duel start).
     */
    public void adjustPlayerDeckEloMatchFromLoss(String timelineDate,
                                                 String deckKey,
                                                 String deckName,
                                                 String opponentId,
                                                 boolean playerWon,
                                                 boolean isDraw) {
        if (!playerWon && !isDraw) {
            return;
        }
        if (deckKey == null || deckKey.trim().isEmpty()
                || opponentId == null || opponentId.trim().isEmpty()) {
            return;
        }
        String date = normalizeTimelineDate(timelineDate);
        if (dailyPlayerEloHistory == null) {
            dailyPlayerEloHistory = new LinkedHashMap<>();
        }
        Map<String, PlayerDeckDailyEloHistory> byDeck = dailyPlayerEloHistory.get(date);
        if (byDeck == null) {
            byDeck = new LinkedHashMap<>();
            dailyPlayerEloHistory.put(date, byDeck);
        }
        PlayerDeckDailyEloHistory hist = byDeck.get(deckKey);
        if (hist == null) {
            hist = new PlayerDeckDailyEloHistory(deckKey, deckName != null ? deckName : deckKey);
            byDeck.put(deckKey, hist);
        } else if (deckName != null && !deckName.trim().isEmpty()) {
            hist.deckName = deckName.trim();
        }
        if (hist.vsAi == null) {
            hist.vsAi = new LinkedHashMap<>();
        }
        int[] rec = hist.vsAi.get(opponentId);
        if (rec == null || rec.length < 3) {
            rec = new int[3];
            hist.vsAi.put(opponentId, rec);
        }
        if (rec[1] > 0) {
            rec[1]--;
        }
        if (isDraw) {
            rec[2]++;
        } else {
            rec[0]++;
        }
    }

    /**
     * Rolls back 1 pre-scored provisional loss for {@code deckKey} vs {@code opponentId}
     * (used only if launching the duel fails before the duel starts) and prunes empty maps.
     */
    public void rollbackPlayerDeckEloLoss(String timelineDate, String deckKey, String opponentId) {
        if (dailyPlayerEloHistory == null
                || deckKey == null || deckKey.trim().isEmpty()
                || opponentId == null || opponentId.trim().isEmpty()) {
            return;
        }
        String date = normalizeTimelineDate(timelineDate);
        Map<String, PlayerDeckDailyEloHistory> byDeck = dailyPlayerEloHistory.get(date);
        if (byDeck == null) return;
        PlayerDeckDailyEloHistory hist = byDeck.get(deckKey);
        if (hist == null || hist.vsAi == null) return;
        int[] rec = hist.vsAi.get(opponentId);
        if (rec == null || rec.length < 3) return;
        if (rec[1] > 0) {
            rec[1]--;
        }
        if (rec[0] <= 0 && rec[1] <= 0 && rec[2] <= 0) {
            hist.vsAi.remove(opponentId);
        }
        if (hist.vsAi.isEmpty()) {
            byDeck.remove(deckKey);
        }
        if (byDeck.isEmpty()) {
            dailyPlayerEloHistory.remove(date);
        }
    }

    public Map<String, PlayerDeckDailyEloHistory> getPlayerEloHistoryForDate(String timelineDate) {
        if (dailyPlayerEloHistory == null) return java.util.Collections.emptyMap();
        Map<String, PlayerDeckDailyEloHistory> map = dailyPlayerEloHistory.get(normalizeTimelineDate(timelineDate));
        return map != null ? map : java.util.Collections.emptyMap();
    }

    public boolean hasPlayerEloHistoryForDate(String timelineDate) {
        Map<String, PlayerDeckDailyEloHistory> map = getPlayerEloHistoryForDate(timelineDate);
        for (PlayerDeckDailyEloHistory h : map.values()) {
            if (h != null && h.getTotalGames() > 0) return true;
        }
        return false;
    }

    /** Clears all player-deck Elo history records for {@code timelineDate} (e.g. on 🔄重算Elo). */
    public boolean clearPlayerEloHistoryForDate(String timelineDate) {
        if (dailyPlayerEloHistory == null) return false;
        return dailyPlayerEloHistory.remove(normalizeTimelineDate(timelineDate)) != null;
    }

    /**
     * Merges all player-deck Elo matches recorded under {@code fromDate} into {@code toDate}
     * (summing W/L/D counters per deck & opponent) and removes {@code fromDate}.
     */
    public boolean mergePlayerEloHistoryDate(String fromDate, String toDate) {
        if (dailyPlayerEloHistory == null || fromDate == null || toDate == null) return false;
        String src = normalizeTimelineDate(fromDate);
        String dst = normalizeTimelineDate(toDate);
        if (src.equals(dst)) return false;
        Map<String, PlayerDeckDailyEloHistory> srcMap = dailyPlayerEloHistory.remove(src);
        if (srcMap == null || srcMap.isEmpty()) return false;
        Map<String, PlayerDeckDailyEloHistory> dstMap = dailyPlayerEloHistory.get(dst);
        if (dstMap == null) {
            dstMap = new LinkedHashMap<>();
            dailyPlayerEloHistory.put(dst, dstMap);
        }
        for (Map.Entry<String, PlayerDeckDailyEloHistory> deckEntry : srcMap.entrySet()) {
            String deckKey = deckEntry.getKey();
            PlayerDeckDailyEloHistory srcHist = deckEntry.getValue();
            if (deckKey == null || srcHist == null || srcHist.vsAi == null) continue;
            PlayerDeckDailyEloHistory dstHist = dstMap.get(deckKey);
            if (dstHist == null) {
                dstHist = new PlayerDeckDailyEloHistory(deckKey, srcHist.deckName);
                dstMap.put(deckKey, dstHist);
            } else if ((dstHist.deckName == null || dstHist.deckName.trim().isEmpty())
                    && srcHist.deckName != null && !srcHist.deckName.trim().isEmpty()) {
                dstHist.deckName = srcHist.deckName;
            }
            if (dstHist.vsAi == null) {
                dstHist.vsAi = new LinkedHashMap<>();
            }
            for (Map.Entry<String, int[]> oppEntry : srcHist.vsAi.entrySet()) {
                String oppId = oppEntry.getKey();
                int[] sRec = oppEntry.getValue();
                if (oppId == null || sRec == null || sRec.length < 3) continue;
                int[] dRec = dstHist.vsAi.get(oppId);
                if (dRec == null || dRec.length < 3) {
                    dRec = new int[3];
                    dstHist.vsAi.put(oppId, dRec);
                }
                dRec[0] += Math.max(0, sRec[0]);
                dRec[1] += Math.max(0, sRec[1]);
                dRec[2] += Math.max(0, sRec[2]);
            }
        }
        return true;
    }

    /**
     * Compact AI-vs-AI head-to-head match matrix persisted when user runs 🔄重算Elo,
     * keyed by date (YYYY-MM-DD) -> ("aiA|aiB" with aiA < aiB -> [winsA, winsB, draws]).
     */
    public Map<String, Map<String, int[]>> customAiPairMatrices = new LinkedHashMap<>();

    public void putCustomAiPairMatrix(String date, Map<String, int[]> pairMatrix) {
        if (date == null || date.trim().isEmpty()) return;
        String normDate = date.trim();
        if (customAiPairMatrices == null) {
            customAiPairMatrices = new LinkedHashMap<>();
        }
        if (pairMatrix == null || pairMatrix.isEmpty()) {
            customAiPairMatrices.remove(normDate);
            return;
        }
        Map<String, int[]> copy = new LinkedHashMap<>();
        for (Map.Entry<String, int[]> e : pairMatrix.entrySet()) {
            if (e.getKey() != null && !e.getKey().isEmpty() && e.getValue() != null && e.getValue().length >= 3) {
                int[] v = e.getValue();
                copy.put(e.getKey(), new int[]{v[0], v[1], v[2]});
            }
        }
        if (!copy.isEmpty()) {
            customAiPairMatrices.put(normDate, copy);
        }
    }

    public Map<String, int[]> getCustomAiPairMatrix(String date) {
        if (customAiPairMatrices == null || date == null || date.trim().isEmpty()) {
            return null;
        }
        return customAiPairMatrices.get(date.trim());
    }

    public boolean removeCustomAiPairMatrix(String date) {
        if (customAiPairMatrices == null || date == null || date.trim().isEmpty()) return false;
        return customAiPairMatrices.remove(date.trim()) != null;
    }

    /**
     * AI-vs-AI head-to-head matches played during concurrent random-duel rounds,
     * keyed by Elo anchor date (YYYY-MM-DD) -> ("aiA|aiB" with aiA < aiB -> [winsA, winsB, draws]).
     */
    public Map<String, Map<String, int[]>> dailyAiRandomMatches = new LinkedHashMap<>();

    public void recordDailyAiRandomMatch(String timelineDate,
                                         String aiIdA,
                                         String aiIdB,
                                         boolean aWon,
                                         boolean isDraw) {
        if (aiIdA == null || aiIdA.trim().isEmpty()
                || aiIdB == null || aiIdB.trim().isEmpty()
                || aiIdA.equals(aiIdB)) {
            return;
        }
        String date = normalizeTimelineDate(timelineDate);
        if (dailyAiRandomMatches == null) {
            dailyAiRandomMatches = new LinkedHashMap<>();
        }
        Map<String, int[]> byPair = dailyAiRandomMatches.get(date);
        if (byPair == null) {
            byPair = new LinkedHashMap<>();
            dailyAiRandomMatches.put(date, byPair);
        }
        boolean aFirst = aiIdA.compareTo(aiIdB) < 0;
        String pairKey = aFirst ? (aiIdA + "|" + aiIdB) : (aiIdB + "|" + aiIdA);
        int[] rec = byPair.get(pairKey);
        if (rec == null || rec.length < 3) {
            rec = new int[3];
            byPair.put(pairKey, rec);
        }
        if (isDraw) {
            rec[2]++;
        } else if (aWon) {
            if (aFirst) rec[0]++;
            else rec[1]++;
        } else {
            if (aFirst) rec[1]++;
            else rec[0]++;
        }
    }

    public Map<String, int[]> getDailyAiRandomMatchesForDate(String timelineDate) {
        if (dailyAiRandomMatches == null) return java.util.Collections.emptyMap();
        Map<String, int[]> map = dailyAiRandomMatches.get(normalizeTimelineDate(timelineDate));
        return map != null ? map : java.util.Collections.emptyMap();
    }

    public boolean hasDailyAiRandomMatchesForDate(String timelineDate) {
        Map<String, int[]> map = getDailyAiRandomMatchesForDate(timelineDate);
        for (int[] rec : map.values()) {
            if (rec != null && rec.length >= 3 && (rec[0] + rec[1] + rec[2]) > 0) {
                return true;
            }
        }
        return false;
    }

    public boolean clearDailyAiRandomMatchesForDate(String timelineDate) {
        if (dailyAiRandomMatches == null) return false;
        return dailyAiRandomMatches.remove(normalizeTimelineDate(timelineDate)) != null;
    }

    public boolean mergeDailyAiRandomMatchesDate(String fromDate, String toDate) {
        if (dailyAiRandomMatches == null || fromDate == null || toDate == null) return false;
        String src = normalizeTimelineDate(fromDate);
        String dst = normalizeTimelineDate(toDate);
        if (src.equals(dst)) return false;
        Map<String, int[]> srcMap = dailyAiRandomMatches.remove(src);
        if (srcMap == null || srcMap.isEmpty()) return false;
        Map<String, int[]> dstMap = dailyAiRandomMatches.get(dst);
        if (dstMap == null) {
            dstMap = new LinkedHashMap<>();
            dailyAiRandomMatches.put(dst, dstMap);
        }
        for (Map.Entry<String, int[]> e : srcMap.entrySet()) {
            String pairKey = e.getKey();
            int[] sRec = e.getValue();
            if (pairKey == null || pairKey.isEmpty() || sRec == null || sRec.length < 3) continue;
            int[] dRec = dstMap.get(pairKey);
            if (dRec == null || dRec.length < 3) {
                dRec = new int[3];
                dstMap.put(pairKey, dRec);
            }
            dRec[0] += Math.max(0, sRec[0]);
            dRec[1] += Math.max(0, sRec[1]);
            dRec[2] += Math.max(0, sRec[2]);
        }
        return true;
    }

    private static String normalizeTimelineDate(String timelineDate) {
        return (timelineDate != null && !timelineDate.trim().isEmpty())
                ? timelineDate.trim()
                : DEFAULT_START_DATE;
    }
}
