import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.*;

import cn.garymb.ygomobile.engine.OcgDuelEngine;
import cn.garymb.ygomobile.game.replay.ReplayMessageSlicer;
import cn.garymb.ygomobile.rpg.ai.RpgAiDuelState;
import cn.garymb.ygomobile.rpg.ai.RpgAiStrategy;
import cn.garymb.ygomobile.rpg.data.RpgCatalogLoader;
import cn.garymb.ygomobile.rpg.engine.AiDeckGenerator;
import cn.garymb.ygomobile.rpg.engine.CanonDuelDeckBuilder;
import cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine;
import cn.garymb.ygomobile.rpg.engine.RpgHistoricalLuaBuilder;
import cn.garymb.ygomobile.rpg.engine.TimelineEngine;
import cn.garymb.ygomobile.rpg.model.AiOpponent;
import cn.garymb.ygomobile.rpg.model.OcgCanonDuel;
import cn.garymb.ygomobile.rpg.model.OcgRuleSet;
import cn.garymb.ygomobile.rpg.model.RpgCatalog;

/**
 * Benchmarks all 14 Canon Duels using real native ocgcore:
 * 1) 100 head-to-head fast duels (50 A-first, 50 B-first) -> Side A & Side B win rates.
 * 2) Full all-vs-all Round-Robin of {Side A, Side B} + ALL AI opponents unlocked on cd.timelineDate
 *    (balanced first/second games per pair) -> Bradley-Terry Elo + Fisher-Jenks S/A/B/C/D tier
 *    computed directly via RoundRobinLeagueEngine.computeBradleyTerryElo().
 */
public class RpgCanonBenchmark {

    private static final int RESPONSE_BUF_LEN = 256;
    private static final int MAX_PROCESS_STEPS = 8000;
    private static final int MAX_TURNS = 100;

    private static final int REFRESH_MZONE_FLAG = 0x881fff;
    private static final int REFRESH_SZONE_FLAG = 0x681fff;
    private static final int REFRESH_HAND_FLAG  = 0x681fff;

    private static final int MSG_RETRY                = 1;
    private static final int MSG_HINT                 = 2;
    private static final int MSG_WIN                  = 5;
    private static final int MSG_SELECT_BATTLECMD     = 10;
    private static final int MSG_SELECT_IDLECMD       = 11;
    private static final int MSG_SELECT_EFFECTYN      = 12;
    private static final int MSG_SELECT_YESNO         = 13;
    private static final int MSG_SELECT_OPTION        = 14;
    private static final int MSG_SELECT_CARD          = 15;
    private static final int MSG_SELECT_CHAIN         = 16;
    private static final int MSG_SELECT_PLACE         = 18;
    private static final int MSG_SELECT_POSITION      = 19;
    private static final int MSG_SELECT_TRIBUTE       = 20;
    private static final int MSG_SELECT_COUNTER       = 22;
    private static final int MSG_SELECT_SUM           = 23;
    private static final int MSG_SELECT_DISFIELD      = 24;
    private static final int MSG_SORT_CARD            = 25;
    private static final int MSG_SELECT_UNSELECT_CARD = 26;
    private static final int MSG_SHUFFLE_HAND         = 33;
    private static final int MSG_NEW_TURN             = 40;
    private static final int MSG_NEW_PHASE            = 41;
    private static final int MSG_MOVE                 = 50;
    private static final int MSG_POS_CHANGE           = 53;
    private static final int MSG_SET                  = 54;
    private static final int MSG_SWAP                 = 55;
    private static final int MSG_SUMMONING            = 60;
    private static final int MSG_SPSUMMONING          = 62;
    private static final int MSG_FLIPSUMMONING        = 64;
    private static final int MSG_CHAINING             = 70;
    private static final int MSG_CHAIN_END            = 74;
    private static final int MSG_DRAW                 = 90;
    private static final int MSG_DAMAGE               = 91;
    private static final int MSG_RECOVER              = 92;
    private static final int MSG_LPUPDATE             = 94;
    private static final int MSG_CARD_TARGET          = 96;
    private static final int MSG_CANCEL_TARGET        = 97;
    private static final int MSG_PAY_LPCOST           = 100;
    private static final int MSG_ATTACK               = 110;
    private static final int MSG_ROCK_PAPER_SCISSORS  = 132;
    private static final int MSG_ANNOUNCE_RACE        = 140;
    private static final int MSG_ANNOUNCE_ATTRIB      = 141;
    private static final int MSG_ANNOUNCE_CARD        = 142;
    private static final int MSG_ANNOUNCE_NUMBER      = 143;

    private static final String RES_ROOT = "/tmp/ocg_linux/res";

    static class DuelBenchmarkOut {
        String id;
        String title;
        String timelineDate;
        int h2hGames;
        int h2hWinsA;
        int h2hWinsB;
        int h2hDraws;
        double h2hWinRateA;
        double h2hWinRateB;
        int rrParticipants;
        int rrGamesPerPair;
        int rrTotalDuels;
        String nameA;
        int eloA;
        int eloSeA;
        String tierA;
        double rrWinRateA;
        int rankA;
        String nameB;
        int eloB;
        int eloSeB;
        String tierB;
        double rrWinRateB;
        int rankB;
    }

    public static void main(String[] args) throws Exception {
        String repoRoot = args.length > 0 ? args[0] : "/home/antigravity/mochavic-maker/YGOMobile-cn-ko-en";
        int h2hGames = args.length > 1 ? Integer.parseInt(args[1]) : 100;
        int rrGamesPerPair = args.length > 2 ? Integer.parseInt(args[2]) : 6;
        long seedBase = args.length > 3 ? Long.parseLong(args[3]) : 20261130L;
        Set<String> idFilter = new HashSet<>();
        if (args.length > 4 && args[4] != null && !args[4].trim().isEmpty()) {
            for (String s : args[4].split(",")) {
                if (!s.trim().isEmpty()) idFilter.add(s.trim());
            }
        }

        if (!OcgDuelEngine.isAvailable()) throw new IllegalStateException("libygoengine.so unavailable");
        if (!OcgDuelEngine.init(RES_ROOT, new String[]{RES_ROOT + "/cards.cdb"}, false)) {
            throw new IllegalStateException("OcgDuelEngine.init failed");
        }

        RpgCatalog catalog;
        try (InputStream catIs = new FileInputStream(repoRoot + "/rpg-mode/src/main/assets/rpg/ocg_demo_catalog.json");
             InputStream errIs = new FileInputStream(repoRoot + "/rpg-mode/src/main/assets/rpg/ocg_errata_history.json");
             InputStream canIs = new FileInputStream(repoRoot + "/rpg-mode/src/main/assets/rpg/ocg_canon_duels.json")) {
            catalog = RpgCatalogLoader.loadFromStreams(catIs, errIs, canIs);
        }

        List<OcgCanonDuel> canonDuels = catalog.canonDuels != null ? catalog.canonDuels : Collections.emptyList();
        List<AiOpponent> allOpponents = AiDeckGenerator.getDemoOpponents();
        Random masterRng = new Random(seedBase);
        Map<String, DuelBenchmarkOut> existingById = new LinkedHashMap<>();
        File outFile = new File("/tmp/ocg_linux/canon_benchmark_results.json");
        if (!idFilter.isEmpty() && outFile.exists()) {
            try (Reader r = new InputStreamReader(new FileInputStream(outFile), StandardCharsets.UTF_8)) {
                DuelBenchmarkOut[] prev = new Gson().fromJson(r, DuelBenchmarkOut[].class);
                if (prev != null) {
                    for (DuelBenchmarkOut item : prev) {
                        if (item != null && item.id != null) existingById.put(item.id, item);
                    }
                }
            }
        }
        List<DuelBenchmarkOut> results = new ArrayList<>();
        long t0 = System.currentTimeMillis();
        int grandTotalDuels = 0;

        System.out.printf("Canon Benchmark | Duels=%d | H2H=%d games | RR=%d games/pair | Seed=%d%s%n",
                canonDuels.size(), h2hGames, rrGamesPerPair, seedBase,
                idFilter.isEmpty() ? "" : (" | Filter=" + idFilter.size()));

        for (int idx = 0; idx < canonDuels.size(); idx++) {
            OcgCanonDuel cd = canonDuels.get(idx);
            if (!idFilter.isEmpty() && !idFilter.contains(cd.id)) {
                DuelBenchmarkOut kept = existingById.get(cd.id);
                if (kept != null) results.add(kept);
                continue;
            }
            OcgRuleSet ruleSet = TimelineEngine.getActiveRuleSet(catalog, cd.timelineDate);
            writeRuleScript(ruleSet, cd.timelineDate);

            CanonDuelDeckBuilder.BuiltCanonDeck builtA = CanonDuelDeckBuilder.buildDeck(catalog, cd, cd.sideA, cd.timelineDate);
            CanonDuelDeckBuilder.BuiltCanonDeck builtB = CanonDuelDeckBuilder.buildDeck(catalog, cd, cd.sideB, cd.timelineDate);
            String styleA = (cd.sideA.fillStyle != null && !cd.sideA.fillStyle.isEmpty())
                    ? cd.sideA.fillStyle : RpgAiStrategy.inferStyleFromDeck(builtA.main, builtA.extra, ruleSet);
            String styleB = (cd.sideB.fillStyle != null && !cd.sideB.fillStyle.isEmpty())
                    ? cd.sideB.fillStyle : RpgAiStrategy.inferStyleFromDeck(builtB.main, builtB.extra, ruleSet);

            RoundRobinLeagueEngine.Participant partA = new RoundRobinLeagueEngine.Participant(
                    "CANON_A", cd.sideA.characterName, cd.sideA.deckName, false, builtA.main, builtA.extra, styleA);
            RoundRobinLeagueEngine.Participant partB = new RoundRobinLeagueEngine.Participant(
                    "CANON_B", cd.sideB.characterName, cd.sideB.deckName, false, builtB.main, builtB.extra, styleB);

            // 1) 100-game Head-to-Head Fast Duels (50 A-first, 50 B-first)
            int winsA = 0, winsB = 0, draws = 0;
            for (int g = 0; g < h2hGames; g++) {
                boolean aFirst = (g % 2 == 0);
                RoundRobinLeagueEngine.Participant p0 = aFirst ? partA : partB;
                RoundRobinLeagueEngine.Participant p1 = aFirst ? partB : partA;
                int[] res = runSingleDuel(catalog, ruleSet, cd.timelineDate, p0, p1, masterRng.nextLong());
                grandTotalDuels++;
                if (res[0] == 0) {
                    if (aFirst) winsA++; else winsB++;
                } else if (res[0] == 1) {
                    if (aFirst) winsB++; else winsA++;
                } else {
                    draws++;
                }
            }
            double wrA = Math.round(((winsA + 0.5 * draws) * 1000.0) / h2hGames) / 10.0;
            double wrB = Math.round(((winsB + 0.5 * draws) * 1000.0) / h2hGames) / 10.0;

            // 2) Full all-vs-all Round-Robin: {Side A, Side B} + ALL AI opponents unlocked on cd.timelineDate
            List<RoundRobinLeagueEngine.Participant> field = new ArrayList<>();
            field.add(partA);
            field.add(partB);
            for (AiOpponent opp : allOpponents) {
                if (!opp.isActiveOn(cd.timelineDate)) continue;
                AiDeckGenerator.GeneratedAiDeck gen = AiDeckGenerator.generateDeck(catalog, opp, cd.timelineDate,
                        new Random(seedBase + cd.timelineDate.hashCode() + opp.id.hashCode()));
                if (gen == null || gen.main == null || gen.main.size() < 40) continue;
                String st = (gen.appliedProfile != null && gen.appliedProfile.fillStyle != null)
                        ? gen.appliedProfile.fillStyle
                        : RpgAiStrategy.inferStyleFromDeck(gen.main, gen.extra, ruleSet);
                field.add(new RoundRobinLeagueEngine.Participant(opp.id, opp.name, opp.name, false, gen.main, gen.extra, st));
            }

            int n = field.size();
            int rrDuelsHere = 0;
            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    RoundRobinLeagueEngine.Participant pi = field.get(i);
                    RoundRobinLeagueEngine.Participant pj = field.get(j);
                    for (int g = 0; g < rrGamesPerPair; g++) {
                        boolean iFirst = (g % 2 == 0);
                        RoundRobinLeagueEngine.Participant p0 = iFirst ? pi : pj;
                        RoundRobinLeagueEngine.Participant p1 = iFirst ? pj : pi;
                        int[] res = runSingleDuel(catalog, ruleSet, cd.timelineDate, p0, p1, masterRng.nextLong());
                        rrDuelsHere++;
                        grandTotalDuels++;
                        int winner = res[0];
                        int turns = res[1];
                        if (winner == 0) {
                            recordMatch(p0, p1, true, false, turns);
                            recordMatch(p1, p0, false, false, turns);
                        } else if (winner == 1) {
                            recordMatch(p0, p1, false, false, turns);
                            recordMatch(p1, p0, true, false, turns);
                        } else {
                            recordMatch(p0, p1, false, true, turns);
                            recordMatch(p1, p0, false, true, turns);
                        }
                    }
                }
            }

            // Compute global Bradley-Terry Elo & Fisher-Jenks dynamic S/A/B/C/D tiers
            RoundRobinLeagueEngine.computeBradleyTerryElo(field);
            List<RoundRobinLeagueEngine.Participant> ranked = new ArrayList<>(field);
            ranked.sort((x, y) -> Integer.compare(y.eloRating, x.eloRating));
            int rankA = ranked.indexOf(partA) + 1;
            int rankB = ranked.indexOf(partB) + 1;

            DuelBenchmarkOut out = new DuelBenchmarkOut();
            out.id = cd.id;
            out.title = cd.title;
            out.timelineDate = cd.timelineDate;
            out.h2hGames = h2hGames;
            out.h2hWinsA = winsA;
            out.h2hWinsB = winsB;
            out.h2hDraws = draws;
            out.h2hWinRateA = wrA;
            out.h2hWinRateB = wrB;
            out.rrParticipants = n;
            out.rrGamesPerPair = rrGamesPerPair;
            out.rrTotalDuels = rrDuelsHere;
            out.nameA = cd.sideA.characterName;
            out.eloA = partA.eloRating;
            out.eloSeA = partA.eloStdError;
            out.tierA = partA.getTierLabel();
            out.rrWinRateA = Math.round(partA.getWinRatePercent() * 10.0) / 10.0;
            out.rankA = rankA;
            out.nameB = cd.sideB.characterName;
            out.eloB = partB.eloRating;
            out.eloSeB = partB.eloStdError;
            out.tierB = partB.getTierLabel();
            out.rrWinRateB = Math.round(partB.getWinRatePercent() * 10.0) / 10.0;
            out.rankB = rankB;
            results.add(out);

            System.out.printf("[%2d/%2d] %-44s (%s, N=%2d) | H2H: %4.1f%%-%4.1f%% | A(%s): %s级 Elo %4d (±%2d, #%2d/%2d) | B(%s): %s级 Elo %4d (±%2d, #%2d/%2d)%n",
                    idx + 1, canonDuels.size(), cd.id, cd.timelineDate, n,
                    wrA, wrB,
                    out.nameA, out.tierA, out.eloA, out.eloSeA, rankA, n,
                    out.nameB, out.tierB, out.eloB, out.eloSeB, rankB, n);
        }

        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        try (Writer w = new OutputStreamWriter(new FileOutputStream("/tmp/ocg_linux/canon_benchmark_results.json"), StandardCharsets.UTF_8)) {
            gson.toJson(results, w);
        }
        long elapsed = System.currentTimeMillis() - t0;
        System.out.printf("%nDONE! Grand Total Duels: %d | Elapsed: %.2fs | Saved: /tmp/ocg_linux/canon_benchmark_results.json%n",
                grandTotalDuels, elapsed / 1000.0);
    }

    private static void recordMatch(RoundRobinLeagueEngine.Participant self,
                                    RoundRobinLeagueEngine.Participant opp,
                                    boolean won, boolean isDraw, int turns) {
        self.gamesPlayed++;
        self.totalTurns += Math.max(0, turns);
        int[] h = self.headToHead.computeIfAbsent(opp.id, k -> new int[3]);
        if (isDraw) {
            self.draws++;
            h[2]++;
        } else if (won) {
            self.wins++;
            h[0]++;
        } else {
            self.losses++;
            h[1]++;
        }
    }

    private static int[] runSingleDuel(RpgCatalog catalog, OcgRuleSet ruleSet, String date,
                                       RoundRobinLeagueEngine.Participant p0Deck,
                                       RoundRobinLeagueEngine.Participant p1Deck,
                                       long seedVal) {
        Random rng = new Random(seedVal);
        int startLp = ruleSet != null ? ruleSet.startLp : 8000;
        int startHand = ruleSet != null ? ruleSet.startHand : 5;
        int duelRule = ruleSet != null ? ruleSet.ygoproDuelRule : 1;

        int[] seed = new int[8];
        for (int i = 0; i < 8; i++) seed[i] = rng.nextInt();

        long pduel = OcgDuelEngine.createDuelV2(seed);
        if (pduel == 0L) throw new IllegalStateException("createDuelV2 returned 0");
        try {
            OcgDuelEngine.setPlayerInfo(pduel, 0, startLp, startHand, 1);
            OcgDuelEngine.setPlayerInfo(pduel, 1, startLp, startHand, 1);

            List<Integer> p0Main = new ArrayList<>(p0Deck.main);
            List<Integer> p0Extra = new ArrayList<>(p0Deck.extra);
            List<Integer> p1Main = new ArrayList<>(p1Deck.main);
            List<Integer> p1Extra = new ArrayList<>(p1Deck.extra);
            Collections.shuffle(p0Main, rng);
            Collections.shuffle(p1Main, rng);

            OcgDuelEngine.preloadScript(pduel, "./rpg_rule_override.lua");
            loadZone(pduel, p0Main, 0, OcgDuelEngine.LOCATION_DECK);
            loadZone(pduel, p0Extra, 0, OcgDuelEngine.LOCATION_EXTRA);
            loadZone(pduel, p1Main, 1, OcgDuelEngine.LOCATION_DECK);
            loadZone(pduel, p1Extra, 1, OcgDuelEngine.LOCATION_EXTRA);

            OcgDuelEngine.startDuel(pduel, duelRule << 16);

            RpgAiDuelState[] states = new RpgAiDuelState[]{
                    new RpgAiDuelState(catalog, ruleSet, date),
                    new RpgAiDuelState(catalog, ruleSet, date)
            };
            RpgAiStrategy[] strategies = new RpgAiStrategy[]{
                    new RpgAiStrategy(states[0], null, p0Deck.style),
                    new RpgAiStrategy(states[1], null, p1Deck.style)
            };
            initStateStart(states[0], 0, duelRule, startLp, p0Main.size(), p0Extra.size(), p1Main.size(), p1Extra.size());
            initStateStart(states[1], 1, duelRule, startLp, p0Main.size(), p0Extra.size(), p1Main.size(), p1Extra.size());

            ReplayMessageSlicer.ZoneBlocks zones = (player, loc) -> OcgDuelEngine.queryFieldCount(pduel, player, loc);
            int winnerProto = -1;
            int winReason = 0;
            int turnCount = 0;
            byte[][] lastQuestion = new byte[2][];
            int[] repeatCount = new int[2];

            for (int step = 0; step < MAX_PROCESS_STEPS && winnerProto < 0; step++) {
                int result = OcgDuelEngine.process(pduel);
                int len = result & OcgDuelEngine.PROCESSOR_BUFFER_LEN;
                int flag = result & OcgDuelEngine.PROCESSOR_FLAG;

                if (len > 0) {
                    byte[] raw = OcgDuelEngine.getMessage(pduel);
                    if (raw != null && raw.length > 0) {
                        ByteBuffer stream = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
                        while (stream.hasRemaining() && winnerProto < 0) {
                            int msgType = stream.get() & 0xFF;
                            int bodyStart = stream.position();
                            if (!ReplayMessageSlicer.slice(msgType, stream, zones)) break;
                            int bodyEnd = stream.position();
                            byte[] body = Arrays.copyOfRange(raw, bodyStart, bodyEnd);

                            if (msgType == MSG_WIN) {
                                winnerProto = body.length >= 1 ? (body[0] & 0xFF) : 2;
                                winReason = body.length >= 2 ? (body[1] & 0xFF) : 0;
                                break;
                            }
                            if (msgType == MSG_NEW_TURN) {
                                turnCount++;
                                if (turnCount > MAX_TURNS) {
                                    int lp0 = states[0].lp[0], lp1 = states[1].lp[0];
                                    winnerProto = (lp0 == lp1) ? 2 : (lp0 > lp1 ? 0 : 1);
                                    break;
                                }
                            }
                            if (msgType == MSG_MOVE || msgType == MSG_NEW_PHASE || msgType == MSG_CHAIN_END) {
                                lastQuestion[0] = null; lastQuestion[1] = null;
                            }
                            applyStateMessage(msgType, body, states);
                            if (msgType == MSG_CHAIN_END) {
                                refreshAllVisibleForPlayer(pduel, states[0], 0);
                                refreshAllVisibleForPlayer(pduel, states[1], 1);
                            }

                            if (isQuestionMessage(msgType)) {
                                int responder = extractResponder(msgType, body);
                                if (responder < 0 || responder > 1) responder = 0;
                                if (msgType == MSG_SELECT_IDLECMD || msgType == MSG_SELECT_BATTLECMD || msgType == MSG_SELECT_CHAIN) {
                                    refreshAllVisibleForPlayer(pduel, states[responder], responder);
                                }
                                byte[] questionSig = new byte[1 + body.length];
                                questionSig[0] = (byte) msgType;
                                System.arraycopy(body, 0, questionSig, 1, body.length);
                                boolean useFallback = false;
                                if (msgType != MSG_SELECT_CHAIN && msgType != MSG_SELECT_CARD
                                        && lastQuestion[responder] != null && Arrays.equals(lastQuestion[responder], questionSig)) {
                                    repeatCount[responder]++;
                                    useFallback = repeatCount[responder] >= 1;
                                } else {
                                    lastQuestion[responder] = questionSig;
                                    repeatCount[responder] = 0;
                                }
                                byte[] resp = computeResponse(msgType, body, strategies[responder], rng, useFallback);
                                OcgDuelEngine.setResponseB(pduel, pad256(resp));
                            } else if (msgType == MSG_RETRY) {
                                OcgDuelEngine.setResponseB(pduel, pad256(RpgAiStrategy.intBytes(-1)));
                            }
                        }
                    }
                }
                if (flag == OcgDuelEngine.PROCESSOR_END) break;
            }
            if (ruleSet != null && ruleSet.deckOutCompareLp && winReason == 2 && states[0].lp[0] != states[1].lp[0]) {
                winnerProto = states[0].lp[0] > states[1].lp[0] ? 0 : 1;
            }
            return new int[]{winnerProto, Math.max(1, turnCount)};
        } finally {
            OcgDuelEngine.endDuel(pduel);
        }
    }

    private static void writeRuleScript(OcgRuleSet rule, String date) throws IOException {
        String lua = RpgHistoricalLuaBuilder.buildScript(rule, date);
        try (FileOutputStream fos = new FileOutputStream(new File(RES_ROOT, "rpg_rule_override.lua"))) {
            fos.write(lua.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void loadZone(long pduel, List<Integer> cards, int player, int location) {
        for (int i = cards.size() - 1; i >= 0; i--) {
            int code = cards.get(i);
            if (code > 0) OcgDuelEngine.newCard(pduel, code, player, player, location, 0, OcgDuelEngine.POS_FACEDOWN_DEFENSE);
        }
    }

    private static void initStateStart(RpgAiDuelState st, int myProto, int duelRule, int lp, int d0, int e0, int d1, int e1) {
        ByteBuffer b = ByteBuffer.allocate(18).order(ByteOrder.LITTLE_ENDIAN);
        b.put((byte) myProto).put((byte) duelRule).putInt(lp).putInt(lp)
                .putShort((short) d0).putShort((short) e0).putShort((short) d1).putShort((short) e1);
        b.flip();
        st.onStart(b);
    }

    private static void refreshAllVisibleForPlayer(long pduel, RpgAiDuelState st, int responderProto) {
        int oppProto = 1 - responderProto;
        feedQueryZone(pduel, st, responderProto, OcgDuelEngine.LOCATION_MZONE, REFRESH_MZONE_FLAG, false);
        feedQueryZone(pduel, st, oppProto,       OcgDuelEngine.LOCATION_MZONE, REFRESH_MZONE_FLAG, true);
        feedQueryZone(pduel, st, responderProto, OcgDuelEngine.LOCATION_SZONE, REFRESH_SZONE_FLAG, false);
        feedQueryZone(pduel, st, oppProto,       OcgDuelEngine.LOCATION_SZONE, REFRESH_SZONE_FLAG, true);
        feedQueryZone(pduel, st, responderProto, OcgDuelEngine.LOCATION_HAND,  REFRESH_HAND_FLAG,  false);
        feedQueryZone(pduel, st, oppProto,       OcgDuelEngine.LOCATION_HAND,  REFRESH_HAND_FLAG,  true);
    }

    private static void feedQueryZone(long pduel, RpgAiDuelState st, int targetProto, int location, int flag, boolean maskHidden) {
        byte[] blocks = OcgDuelEngine.queryFieldCard(pduel, targetProto, location, flag, 0);
        if (blocks == null || blocks.length == 0) return;
        byte[] copy = Arrays.copyOf(blocks, blocks.length);
        if (maskHidden) maskHiddenQueryBlocks(copy, location == OcgDuelEngine.LOCATION_HAND);
        ByteBuffer buf = ByteBuffer.allocate(2 + copy.length).order(ByteOrder.LITTLE_ENDIAN);
        buf.put((byte) targetProto).put((byte) location).put(copy);
        buf.flip();
        st.onUpdateData(buf);
    }

    private static void maskHiddenQueryBlocks(byte[] blocks, boolean isHand) {
        int pos = 0;
        while (pos + 4 <= blocks.length) {
            int clen = (blocks[pos] & 0xFF) | ((blocks[pos + 1] & 0xFF) << 8)
                    | ((blocks[pos + 2] & 0xFF) << 16) | ((blocks[pos + 3] & 0xFF) << 24);
            if (clen < 4 || pos + clen > blocks.length) break;
            if (clen > 8 && pos + 16 <= blocks.length) {
                int position = blocks[pos + 15] & 0xFF;
                boolean hide = isHand ? ((position & 0x05) == 0) : ((position & 0x0A) != 0 && (position & 0x80) == 0);
                if (hide) Arrays.fill(blocks, pos + 4, pos + clen, (byte) 0);
            }
            pos += clen;
        }
    }

    private static void applyStateMessage(int msgType, byte[] body, RpgAiDuelState[] states) {
        for (int p = 0; p < 2; p++) {
            ByteBuffer b = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN);
            switch (msgType) {
                case MSG_HINT: states[p].onHint(b); break;
                case MSG_NEW_TURN: states[p].onNewTurn(b); break;
                case MSG_NEW_PHASE: states[p].onNewPhase(b); break;
                case MSG_DAMAGE: states[p].onDamage(b); break;
                case MSG_RECOVER: states[p].onRecover(b); break;
                case MSG_PAY_LPCOST: states[p].onPayLpCost(b); break;
                case MSG_LPUPDATE: states[p].onLpUpdate(b); break;
                case MSG_DRAW:
                    if (body.length >= 2 && (body[0] & 1) != p) {
                        byte[] masked = Arrays.copyOf(body, body.length);
                        Arrays.fill(masked, 2, masked.length, (byte) 0);
                        states[p].onDraw(ByteBuffer.wrap(masked).order(ByteOrder.LITTLE_ENDIAN));
                    } else {
                        states[p].onDraw(b);
                    }
                    break;
                case MSG_SHUFFLE_HAND:
                    if (body.length >= 2 && (body[0] & 1) == p) states[p].onShuffleHand(b);
                    break;
                case MSG_MOVE: states[p].onMove(b); break;
                case MSG_POS_CHANGE: states[p].onPosChange(b); break;
                case MSG_SET: states[p].onSet(b); break;
                case MSG_SWAP: states[p].onSwap(b); break;
                case MSG_SUMMONING: states[p].onSummoning(b, true); break;
                case MSG_SPSUMMONING:
                case MSG_FLIPSUMMONING: states[p].onSummoning(b, false); break;
                case MSG_CHAINING: states[p].onChaining(b); break;
                case 75:
                case 76: states[p].onChainNegatedOrDisabled(b); break;
                case MSG_CHAIN_END: states[p].onChainEnd(); break;
                case 93: states[p].onEquip(b); break;
                case MSG_ATTACK: states[p].onAttack(b); break;
                case 112:
                case 114: states[p].clearActiveAttack(); break;
                case MSG_CARD_TARGET: states[p].onCardTarget(b); break;
                case MSG_CANCEL_TARGET: states[p].onCancelTarget(b); break;
                default: break;
            }
        }
    }

    private static int extractResponder(int msgType, byte[] body) {
        if (body == null || body.length == 0) return 0;
        if (msgType == MSG_SELECT_SUM) return body.length >= 2 ? (body[1] & 1) : 0;
        return body[0] & 1;
    }

    private static boolean isQuestionMessage(int msgType) {
        return (msgType >= MSG_SELECT_BATTLECMD && msgType <= MSG_SELECT_UNSELECT_CARD)
                || msgType == MSG_ROCK_PAPER_SCISSORS
                || (msgType >= MSG_ANNOUNCE_RACE && msgType <= MSG_ANNOUNCE_NUMBER);
    }

    private static byte[] computeResponse(int msgType, byte[] body, RpgAiStrategy strategy, Random random, boolean useFallback) {
        ByteBuffer b = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN);
        switch (msgType) {
            case MSG_SELECT_IDLECMD: {
                RpgAiStrategy.IdleCmdPrompt prompt = strategy.parseIdleCmd(b);
                int r = useFallback ? (prompt.canEnd ? 7 : (prompt.canBattle ? 6 : 7)) : strategy.chooseIdleCmd(prompt);
                return RpgAiStrategy.intBytes(r);
            }
            case MSG_SELECT_BATTLECMD: {
                RpgAiStrategy.BattleCmdPrompt prompt = strategy.parseBattleCmd(b);
                int r = useFallback ? (prompt.canEnd ? 3 : (prompt.canMain2 ? 2 : 3)) : strategy.chooseBattleCmd(prompt);
                return RpgAiStrategy.intBytes(r);
            }
            case MSG_SELECT_CHAIN: return RpgAiStrategy.intBytes(useFallback ? fallbackChain(body) : strategy.chooseChain(b));
            case MSG_SELECT_EFFECTYN: return RpgAiStrategy.intBytes(useFallback ? 0 : strategy.chooseEffectYn(b));
            case MSG_SELECT_YESNO: return RpgAiStrategy.intBytes(useFallback ? 0 : strategy.chooseYesNo(b));
            case MSG_SELECT_OPTION: return RpgAiStrategy.intBytes(strategy.chooseOption(b));
            case MSG_SELECT_CARD: return useFallback ? fallbackSelectCard(body) : strategy.chooseSelectCard(b);
            case MSG_SELECT_TRIBUTE: return useFallback ? fallbackSelectCard(body) : strategy.chooseSelectTribute(b);
            case MSG_SELECT_POSITION: return RpgAiStrategy.intBytes(strategy.choosePosition(b));
            case MSG_SELECT_PLACE:
            case MSG_SELECT_DISFIELD: return strategy.choosePlace(b);
            case MSG_SELECT_SUM: return strategy.chooseSelectSum(b);
            case MSG_SELECT_UNSELECT_CARD: return strategy.chooseUnselectCard(b);
            case MSG_SORT_CARD: return strategy.chooseSortCard(b);
            case MSG_SELECT_COUNTER: return strategy.chooseCounter(b);
            case MSG_ROCK_PAPER_SCISSORS: return RpgAiStrategy.intBytes(1 + random.nextInt(3));
            case MSG_ANNOUNCE_RACE:
            case MSG_ANNOUNCE_ATTRIB: return RpgAiStrategy.intBytes(strategy.chooseAnnounceBitmask(b));
            case MSG_ANNOUNCE_NUMBER: return RpgAiStrategy.intBytes(strategy.chooseAnnounceNumber(b));
            case MSG_ANNOUNCE_CARD: return RpgAiStrategy.intBytes(strategy.chooseAnnounceCard(b));
            default: return RpgAiStrategy.intBytes(0);
        }
    }

    private static int fallbackChain(byte[] body) {
        if (body.length < 11) return -1;
        int count = body[1] & 0xFF;
        int off = 11;
        for (int i = 0; i < count && off + 14 <= body.length; i++) {
            if ((body[off + 1] & 0xFF) != 0) return i;
            off += 14;
        }
        return -1;
    }

    private static byte[] fallbackSelectCard(byte[] body) {
        if (body.length < 5) return RpgAiStrategy.intBytes(0);
        boolean cancelable = (body[1] & 0xFF) != 0;
        int min = body[2] & 0xFF;
        int count = body[4] & 0xFF;
        if (cancelable) return RpgAiStrategy.intBytes(-1);
        int take = Math.min(min, count);
        byte[] resp = new byte[1 + take];
        resp[0] = (byte) take;
        for (int i = 0; i < take; i++) resp[1 + i] = (byte) i;
        return resp;
    }

    private static byte[] pad256(byte[] src) {
        byte[] out = new byte[RESPONSE_BUF_LEN];
        if (src != null) System.arraycopy(src, 0, out, 0, Math.min(src.length, RESPONSE_BUF_LEN - 1));
        return out;
    }
}
