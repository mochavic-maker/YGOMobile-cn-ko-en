package cn.garymb.ygomobile.rpg.bridge;

import android.content.Context;

import cn.garymb.ygomobile.rpg.data.RpgRepository;
import cn.garymb.ygomobile.rpg.engine.DuelRewardEngine;
import cn.garymb.ygomobile.rpg.engine.TournamentEngine;
import cn.garymb.ygomobile.rpg.model.AiOpponent;
import cn.garymb.ygomobile.rpg.model.RpgProfile;

/**
 * Tracks active RPG duel sessions & tournament brackets so YGOMobile's
 * EngineCallbackDelegate.onDuelResult can settle RPG & tournament rewards cleanly.
 */
public final class RpgSessionManager {
    private static volatile RpgDuelHostBridge sHostBridge;
    private static volatile cn.garymb.ygomobile.rpg.model.RpgCatalog sCachedCatalog;
    private static volatile AiOpponent sActiveOpponent;
    private static volatile boolean sActiveDuelIsTournament;
    private static volatile boolean sActiveDuelIsRandomMatch;
    private static volatile int sActiveDuelReturnTab = 4;
    private static volatile String sActiveCanonDuelId;
    private static volatile String sActiveCanonDuelMode;
    private static volatile boolean sLastDuelWasTournament;
    private static volatile int sLastDuelReturnTab = 4;
    private static volatile boolean sLastDuelPlayerWon;
    private static volatile DuelRewardEngine.RewardSettlement sLastSettlement;
    private static volatile TournamentEngine.TournamentBracket sActiveTournament;

    private RpgSessionManager() {}

    public static void registerHostBridge(RpgDuelHostBridge bridge) {
        sHostBridge = bridge;
    }

    public static RpgDuelHostBridge getHostBridge() {
        return sHostBridge;
    }

    public static void setCachedCatalog(cn.garymb.ygomobile.rpg.model.RpgCatalog catalog) {
        sCachedCatalog = catalog;
    }

    public static cn.garymb.ygomobile.rpg.model.RpgCatalog getCachedCatalog() {
        return sCachedCatalog;
    }

    public static synchronized void setActiveTournament(TournamentEngine.TournamentBracket bracket) {
        sActiveTournament = bracket;
    }

    public static synchronized TournamentEngine.TournamentBracket getActiveTournament() {
        return sActiveTournament;
    }

    public static synchronized void beginRpgDuel(AiOpponent opponent) {
        beginRpgDuel(opponent, false, 4);
    }

    public static synchronized void beginRpgDuel(AiOpponent opponent, boolean isTournamentMatch) {
        beginRpgDuel(opponent, isTournamentMatch, isTournamentMatch ? 5 : 4);
    }

    public static synchronized void beginRpgDuel(AiOpponent opponent, boolean isTournamentMatch, int returnTab) {
        sActiveOpponent = opponent;
        sActiveDuelIsTournament = isTournamentMatch;
        sActiveDuelIsRandomMatch = false;
        sActiveDuelReturnTab = returnTab;
        sActiveCanonDuelId = null;
        sActiveCanonDuelMode = null;
        sLastSettlement = null;
        sLastDuelWasTournament = false;
        sLastLiveReplay = null;
        sLastCanonDuelOutcome = null;
        sLastPlayerEloUpdateSummary = null;
        sLastRandomDuelReveal = null;
    }

    public static synchronized void beginRpgRandomDuel(AiOpponent opponent) {
        sActiveOpponent = opponent;
        sActiveDuelIsTournament = false;
        sActiveDuelIsRandomMatch = true;
        sActiveDuelReturnTab = 4;
        sActiveCanonDuelId = null;
        sActiveCanonDuelMode = null;
        sLastSettlement = null;
        sLastDuelWasTournament = false;
        sLastLiveReplay = null;
        sLastCanonDuelOutcome = null;
        sLastPlayerEloUpdateSummary = null;
        sLastRandomDuelReveal = null;
    }

    public static synchronized void beginRpgCanonDuel(AiOpponent opponent,
                                                      String canonDuelId,
                                                      String canonMode,
                                                      int returnTab) {
        sActiveOpponent = opponent;
        sActiveDuelIsTournament = false;
        sActiveDuelIsRandomMatch = false;
        sActiveDuelReturnTab = returnTab;
        sActiveCanonDuelId = canonDuelId;
        sActiveCanonDuelMode = canonMode;
        sLastSettlement = null;
        sLastDuelWasTournament = false;
        sLastLiveReplay = null;
        sLastCanonDuelOutcome = null;
        sLastPlayerEloUpdateSummary = null;
        sLastRandomDuelReveal = null;
    }

    public static synchronized boolean hasActiveRpgDuel() {
        return sActiveOpponent != null;
    }

    public static synchronized boolean isActiveDuelRandomMatch() {
        return sActiveOpponent != null && sActiveDuelIsRandomMatch;
    }

    public static synchronized void cancelActiveRpgDuel() {
        sActiveOpponent = null;
        sActiveDuelIsTournament = false;
        sActiveDuelIsRandomMatch = false;
        sActiveDuelReturnTab = 4;
        sActiveCanonDuelId = null;
        sActiveCanonDuelMode = null;
    }

    /**
     * Called from EngineCallbackDelegate.onDuelResult when a duel finishes.
     * Consumes the active RPG duel session, persists token rewards, updates daily battle record,
     * updates player+AI Elo ratings ONLY for random-matched duels (targeted duels do not alter Elo),
     * and records canon duel clear badges.
     */
    public static synchronized DuelRewardEngine.RewardSettlement onDuelFinished(
            Context context, boolean playerWon, boolean isDraw) {
        if (sActiveOpponent == null) {
            return null;
        }
        AiOpponent opp = sActiveOpponent;
        boolean wasTournament = sActiveDuelIsTournament;
        boolean wasRandomMatch = sActiveDuelIsRandomMatch;
        int returnTab = sActiveDuelReturnTab;
        String canonDuelId = sActiveCanonDuelId;
        String canonDuelMode = sActiveCanonDuelMode;
        sActiveOpponent = null;
        sActiveDuelIsTournament = false;
        sActiveDuelIsRandomMatch = false;
        sActiveDuelReturnTab = 4;
        sActiveCanonDuelId = null;
        sActiveCanonDuelMode = null;

        RpgRepository repo = new RpgRepository(context.getApplicationContext());
        RpgProfile profile = repo.loadProfile();
        if (sCachedCatalog != null) {
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.configureEloAnchorDates(sCachedCatalog);
        }
        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.syncProfileSnapshots(profile);
        DuelRewardEngine.RewardSettlement settlement =
                DuelRewardEngine.settle(profile, opp, playerWon, isDraw);

        String eloSummary = null;
        RandomDuelReveal randomReveal = null;
        if (!wasTournament && canonDuelId == null && opp != null && isStandardAiOpponent(opp.id)) {
            String curDate = profile.currentTimelineDate;
            profile.recordDailyBattleOutcome(curDate, playerWon, isDraw);
            if (wasRandomMatch) {
                String eloDate = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolveEloAnchorDate(curDate);
                RpgProfile.PlayerDeckIdentity deckId = profile.resolveActivePlayerDeckIdentity();
                java.util.Map<String, RatingSnapshot> beforeRatings = new java.util.LinkedHashMap<>();
                for (cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RankedRating rr :
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getDailyLeaderboard(eloDate)) {
                    if (rr != null && rr.id != null && !rr.id.isEmpty() && rr.triple != null) {
                        beforeRatings.put(rr.id, new RatingSnapshot(
                                rr.triple.benchmarkElo, rr.triple.getTierLabel(), rr.rank));
                    }
                }
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple beforeDeckCal =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(deckId.key, eloDate);
                int[] beforeDeckRank =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getUnifiedRank(deckId.key, eloDate);
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple beforeOppCal =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(opp.id, eloDate);
                int[] beforeOppRank =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getUnifiedRank(opp.id, eloDate);

                profile.recordPlayerDeckEloMatch(eloDate, deckId.key, deckId.displayName, opp.id, playerWon, isDraw);
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(eloDate, profile);

                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple afterDeckCal =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(deckId.key, eloDate);
                int[] afterDeckRank =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getUnifiedRank(deckId.key, eloDate);
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple afterOppCal =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(opp.id, eloDate);
                int[] afterOppRank =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getUnifiedRank(opp.id, eloDate);

                AiOpponent.EraDeckProfile oppDeckProfile = opp.getActiveDeckProfile(curDate);
                String oppDeckName = oppDeckProfile != null && oppDeckProfile.deckName != null
                        ? oppDeckProfile.deckName : "";

                int pAfterElo = afterDeckCal != null ? afterDeckCal.benchmarkElo : 1500;
                String pAfterTier = afterDeckCal != null ? afterDeckCal.getTierLabel() : "B";
                int oAfterElo = afterOppCal != null ? afterOppCal.benchmarkElo
                        : (beforeOppCal != null ? beforeOppCal.benchmarkElo : 1500);
                String oAfterTier = afterOppCal != null ? afterOppCal.getTierLabel()
                        : (beforeOppCal != null ? beforeOppCal.getTierLabel() : "B");
                int totalRanked = afterDeckRank != null ? afterDeckRank[1]
                        : (afterOppRank != null ? afterOppRank[1] : 0);

                randomReveal = new RandomDuelReveal(
                        curDate,
                        eloDate,
                        playerWon,
                        isDraw,
                        opp.id,
                        opp.name,
                        opp.title,
                        oppDeckName,
                        deckId.key,
                        deckId.displayName,
                        beforeDeckCal != null ? Integer.valueOf(beforeDeckCal.benchmarkElo) : null,
                        pAfterElo,
                        beforeDeckCal != null ? beforeDeckCal.getTierLabel() : null,
                        pAfterTier,
                        beforeDeckRank != null ? Integer.valueOf(beforeDeckRank[0]) : null,
                        afterDeckRank != null ? Integer.valueOf(afterDeckRank[0]) : null,
                        beforeOppCal != null ? Integer.valueOf(beforeOppCal.benchmarkElo) : null,
                        oAfterElo,
                        beforeOppCal != null ? beforeOppCal.getTierLabel() : null,
                        oAfterTier,
                        beforeOppRank != null ? Integer.valueOf(beforeOppRank[0]) : null,
                        afterOppRank != null ? Integer.valueOf(afterOppRank[0]) : null,
                        totalRanked,
                        beforeRatings
                );

                if (afterDeckCal != null) {
                    String deltaStr = "";
                    if (beforeDeckCal != null) {
                        int diff = afterDeckCal.benchmarkElo - beforeDeckCal.benchmarkElo;
                        if (diff > 0) deltaStr = " (+" + diff + ")";
                        else if (diff < 0) deltaStr = " (" + diff + ")";
                    }
                    String rankStr = afterDeckRank != null ? (" · 排名 #" + afterDeckRank[0] + "/" + afterDeckRank[1]) : "";
                    String bindTag = !eloDate.equals(curDate) ? ("（同步绑定 " + eloDate + "）") : "";
                    eloSummary = "牌组「" + deckId.displayName + "」Elo："
                            + afterDeckCal.benchmarkElo + deltaStr + " [" + afterDeckCal.getTierLabel() + "级]" + rankStr + bindTag;
                }
                cn.garymb.ygomobile.rpg.util.RpgDiagLog.log("RANDOM_DUEL",
                        "finish date=" + curDate + " eloDate=" + eloDate + " deck=" + deckId.key
                                + " opp=" + opp.id + " outcome=" + (isDraw ? "D" : (playerWon ? "W" : "L"))
                                + " playerElo=" + (beforeDeckCal != null ? beforeDeckCal.benchmarkElo : -1) + "->" + pAfterElo
                                + " playerTier=" + (beforeDeckCal != null ? beforeDeckCal.getTierLabel() : "NEW") + "->" + pAfterTier
                                + " oppElo=" + (beforeOppCal != null ? beforeOppCal.benchmarkElo : -1) + "->" + oAfterElo
                                + " oppTier=" + (beforeOppCal != null ? beforeOppCal.getTierLabel() : "?") + "->" + oAfterTier);
            }
        }

        if (playerWon && !isDraw && canonDuelId != null && canonDuelMode != null) {
            profile.recordCanonDuelClear(canonDuelId, canonDuelMode);
        }
        try {
            repo.saveProfile(profile);
        } catch (Exception ignored) {
        }
        sLastSettlement = settlement;
        sLastDuelWasTournament = wasTournament;
        sLastDuelReturnTab = returnTab;
        sLastDuelPlayerWon = playerWon;
        sLastPlayerEloUpdateSummary = eloSummary;
        sLastRandomDuelReveal = randomReveal;
        sLastCanonDuelOutcome = (canonDuelId != null)
                ? new CanonDuelOutcome(canonDuelId, canonDuelMode, playerWon, isDraw)
                : null;
        return settlement;
    }

    public static class RatingSnapshot {
        public final int elo;
        public final String tier;
        public final int rank;

        public RatingSnapshot(int elo, String tier, int rank) {
            this.elo = elo;
            this.tier = tier;
            this.rank = rank;
        }
    }

    public static class RandomDuelReveal {
        public final String timelineDate;
        public final String eloDate;
        public final boolean playerWon;
        public final boolean isDraw;
        public final String opponentId;
        public final String opponentName;
        public final String opponentTitle;
        public final String opponentDeckName;
        public final String playerDeckKey;
        public final String playerDeckName;
        public final Integer playerBeforeElo;
        public final int playerAfterElo;
        public final String playerBeforeTier;
        public final String playerAfterTier;
        public final Integer playerBeforeRank;
        public final Integer playerAfterRank;
        public final Integer oppBeforeElo;
        public final int oppAfterElo;
        public final String oppBeforeTier;
        public final String oppAfterTier;
        public final Integer oppBeforeRank;
        public final Integer oppAfterRank;
        public final int totalRanked;
        public final java.util.Map<String, RatingSnapshot> beforeRatings;

        public RandomDuelReveal(String timelineDate,
                                String eloDate,
                                boolean playerWon,
                                boolean isDraw,
                                String opponentId,
                                String opponentName,
                                String opponentTitle,
                                String opponentDeckName,
                                String playerDeckKey,
                                String playerDeckName,
                                Integer playerBeforeElo,
                                int playerAfterElo,
                                String playerBeforeTier,
                                String playerAfterTier,
                                Integer playerBeforeRank,
                                Integer playerAfterRank,
                                Integer oppBeforeElo,
                                int oppAfterElo,
                                String oppBeforeTier,
                                String oppAfterTier,
                                Integer oppBeforeRank,
                                Integer oppAfterRank,
                                int totalRanked,
                                java.util.Map<String, RatingSnapshot> beforeRatings) {
            this.timelineDate = timelineDate;
            this.eloDate = eloDate;
            this.playerWon = playerWon;
            this.isDraw = isDraw;
            this.opponentId = opponentId;
            this.opponentName = opponentName;
            this.opponentTitle = opponentTitle;
            this.opponentDeckName = opponentDeckName;
            this.playerDeckKey = playerDeckKey;
            this.playerDeckName = playerDeckName;
            this.playerBeforeElo = playerBeforeElo;
            this.playerAfterElo = playerAfterElo;
            this.playerBeforeTier = playerBeforeTier;
            this.playerAfterTier = playerAfterTier;
            this.playerBeforeRank = playerBeforeRank;
            this.playerAfterRank = playerAfterRank;
            this.oppBeforeElo = oppBeforeElo;
            this.oppAfterElo = oppAfterElo;
            this.oppBeforeTier = oppBeforeTier;
            this.oppAfterTier = oppAfterTier;
            this.oppBeforeRank = oppBeforeRank;
            this.oppAfterRank = oppAfterRank;
            this.totalRanked = totalRanked;
            this.beforeRatings = beforeRatings != null
                    ? java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(beforeRatings))
                    : java.util.Collections.emptyMap();
        }

        public RandomDuelReveal withUpdatedAfterRatings(int newPlayerAfterElo,
                                                        String newPlayerAfterTier,
                                                        Integer newPlayerAfterRank,
                                                        int newOppAfterElo,
                                                        String newOppAfterTier,
                                                        Integer newOppAfterRank,
                                                        int newTotalRanked) {
            return new RandomDuelReveal(
                    timelineDate, eloDate, playerWon, isDraw,
                    opponentId, opponentName, opponentTitle, opponentDeckName,
                    playerDeckKey, playerDeckName,
                    playerBeforeElo, newPlayerAfterElo,
                    playerBeforeTier, newPlayerAfterTier,
                    playerBeforeRank, newPlayerAfterRank,
                    oppBeforeElo, newOppAfterElo,
                    oppBeforeTier, newOppAfterTier,
                    oppBeforeRank, newOppAfterRank,
                    newTotalRanked, beforeRatings);
        }
    }

    public static class CanonDuelOutcome {
        public final String duelId;
        public final String canonMode;
        public final boolean playerWon;
        public final boolean isDraw;

        public CanonDuelOutcome(String duelId, String canonMode, boolean playerWon, boolean isDraw) {
            this.duelId = duelId;
            this.canonMode = canonMode;
            this.playerWon = playerWon;
            this.isDraw = isDraw;
        }
    }

    private static volatile CanonDuelOutcome sLastCanonDuelOutcome;
    private static volatile String sLastPlayerEloUpdateSummary;
    private static volatile RandomDuelReveal sLastRandomDuelReveal;

    public static synchronized CanonDuelOutcome consumeLastCanonDuelOutcome() {
        CanonDuelOutcome o = sLastCanonDuelOutcome;
        sLastCanonDuelOutcome = null;
        return o;
    }

    public static synchronized String consumeLastPlayerEloUpdateSummary() {
        String s = sLastPlayerEloUpdateSummary;
        sLastPlayerEloUpdateSummary = null;
        return s;
    }

    public static synchronized RandomDuelReveal consumeLastRandomDuelReveal() {
        RandomDuelReveal r = sLastRandomDuelReveal;
        sLastRandomDuelReveal = null;
        return r;
    }

    public static class EditedDeckResult {
        public final java.util.List<Integer> main;
        public final java.util.List<Integer> extra;

        public EditedDeckResult(java.util.List<Integer> main, java.util.List<Integer> extra) {
            this.main = main != null ? new java.util.ArrayList<>(main) : new java.util.ArrayList<>();
            this.extra = extra != null ? new java.util.ArrayList<>(extra) : new java.util.ArrayList<>();
        }
    }

    private static volatile EditedDeckResult sPendingEditedDeck;

    public static synchronized boolean isLastDuelTournament() {
        return sLastDuelWasTournament;
    }

    public static synchronized int getLastDuelReturnTab() {
        return sLastDuelReturnTab;
    }

    public static synchronized void setPendingEditedDeck(
            java.util.List<Integer> main, java.util.List<Integer> extra) {
        sPendingEditedDeck = new EditedDeckResult(main, extra);
    }

    public static synchronized EditedDeckResult consumePendingEditedDeck() {
        EditedDeckResult res = sPendingEditedDeck;
        sPendingEditedDeck = null;
        return res;
    }

    public static synchronized DuelRewardEngine.RewardSettlement consumeLastSettlement() {
        DuelRewardEngine.RewardSettlement s = sLastSettlement;
        sLastSettlement = null;
        return s;
    }

    public static class SavedLiveReplay {
        public final String replayFilePath;
        public final String player0Name;
        public final String player1Name;
        public final int returnTab;

        public SavedLiveReplay(String replayFilePath, String player0Name, String player1Name, int returnTab) {
            this.replayFilePath = replayFilePath;
            this.player0Name = player0Name;
            this.player1Name = player1Name;
            this.returnTab = returnTab;
        }
    }

    private static volatile SavedLiveReplay sLastLiveReplay;

    public static synchronized void setLastLiveReplay(String replayFilePath,
                                                      String player0Name,
                                                      String player1Name,
                                                      int returnTab) {
        if (replayFilePath == null || replayFilePath.isEmpty()) {
            sLastLiveReplay = null;
        } else {
            sLastLiveReplay = new SavedLiveReplay(replayFilePath, player0Name, player1Name, returnTab);
        }
    }

    public static synchronized SavedLiveReplay consumeLastLiveReplay() {
        SavedLiveReplay r = sLastLiveReplay;
        sLastLiveReplay = null;
        return r;
    }

    public static synchronized Boolean consumeTournamentDuelOutcome() {
        if (!sLastDuelWasTournament) return null;
        sLastDuelWasTournament = false;
        return sLastDuelPlayerWon;
    }

    private static boolean isStandardAiOpponent(String opponentId) {
        if (opponentId == null || opponentId.isEmpty()) return false;
        for (AiOpponent candidate : cn.garymb.ygomobile.rpg.engine.AiDeckGenerator.getDemoOpponents()) {
            if (candidate != null && opponentId.equals(candidate.id)) {
                return true;
            }
        }
        return false;
    }
}
