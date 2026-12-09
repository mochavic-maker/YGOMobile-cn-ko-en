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
        sActiveDuelReturnTab = returnTab;
        sActiveCanonDuelId = null;
        sActiveCanonDuelMode = null;
        sLastSettlement = null;
        sLastDuelWasTournament = false;
        sLastLiveReplay = null;
        sLastCanonDuelOutcome = null;
        sLastPlayerEloUpdateSummary = null;
    }

    public static synchronized void beginRpgCanonDuel(AiOpponent opponent,
                                                      String canonDuelId,
                                                      String canonMode,
                                                      int returnTab) {
        sActiveOpponent = opponent;
        sActiveDuelIsTournament = false;
        sActiveDuelReturnTab = returnTab;
        sActiveCanonDuelId = canonDuelId;
        sActiveCanonDuelMode = canonMode;
        sLastSettlement = null;
        sLastDuelWasTournament = false;
        sLastLiveReplay = null;
        sLastCanonDuelOutcome = null;
        sLastPlayerEloUpdateSummary = null;
    }

    public static synchronized boolean hasActiveRpgDuel() {
        return sActiveOpponent != null;
    }

    public static synchronized void cancelActiveRpgDuel() {
        sActiveOpponent = null;
        sActiveDuelIsTournament = false;
        sActiveDuelReturnTab = 4;
        sActiveCanonDuelId = null;
        sActiveCanonDuelMode = null;
    }

    /**
     * Called from EngineCallbackDelegate.onDuelResult when a duel finishes.
     * Consumes the active RPG duel session, persists token rewards, updates daily battle record &
     * daily player+AI Elo ratings for AI battles, and records canon duel clear badges.
     */
    public static synchronized DuelRewardEngine.RewardSettlement onDuelFinished(
            Context context, boolean playerWon, boolean isDraw) {
        if (sActiveOpponent == null) {
            return null;
        }
        AiOpponent opp = sActiveOpponent;
        boolean wasTournament = sActiveDuelIsTournament;
        int returnTab = sActiveDuelReturnTab;
        String canonDuelId = sActiveCanonDuelId;
        String canonDuelMode = sActiveCanonDuelMode;
        sActiveOpponent = null;
        sActiveDuelIsTournament = false;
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
        if (!wasTournament && canonDuelId == null && opp != null && isStandardAiOpponent(opp.id)) {
            String curDate = profile.currentTimelineDate;
            String eloDate = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolveEloAnchorDate(curDate);
            profile.recordDailyBattleOutcome(curDate, playerWon, isDraw);
            RpgProfile.PlayerDeckIdentity deckId = profile.resolveActivePlayerDeckIdentity();
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple beforeCal =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(deckId.key, eloDate);
            profile.recordPlayerDeckEloMatch(eloDate, deckId.key, deckId.displayName, opp.id, playerWon, isDraw);
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(eloDate, profile);
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple afterCal =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(deckId.key, eloDate);
            int[] rankInfo = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getUnifiedRank(deckId.key, eloDate);
            if (afterCal != null) {
                String deltaStr = "";
                if (beforeCal != null) {
                    int diff = afterCal.benchmarkElo - beforeCal.benchmarkElo;
                    if (diff > 0) deltaStr = " (+" + diff + ")";
                    else if (diff < 0) deltaStr = " (" + diff + ")";
                }
                String rankStr = rankInfo != null ? (" · 排名 #" + rankInfo[0] + "/" + rankInfo[1]) : "";
                String bindTag = !eloDate.equals(curDate) ? ("（同步绑定 " + eloDate + "）") : "";
                eloSummary = "牌组「" + deckId.displayName + "」Elo："
                        + afterCal.benchmarkElo + deltaStr + " [" + afterCal.getTierLabel() + "级]" + rankStr + bindTag;
                cn.garymb.ygomobile.rpg.util.RpgDiagLog.log("PLAYER_ELO",
                        "manualDuel date=" + curDate + " eloDate=" + eloDate + " deck=" + deckId.key
                                + " opp=" + opp.id + " outcome=" + (isDraw ? "D" : (playerWon ? "W" : "L"))
                                + " elo=" + afterCal.benchmarkElo + " tier=" + afterCal.getTierLabel()
                                + (rankInfo != null ? (" rank=" + rankInfo[0] + "/" + rankInfo[1]) : ""));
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
        sLastCanonDuelOutcome = (canonDuelId != null)
                ? new CanonDuelOutcome(canonDuelId, canonDuelMode, playerWon, isDraw)
                : null;
        return settlement;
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
