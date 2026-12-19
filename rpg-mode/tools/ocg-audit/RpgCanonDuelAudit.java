import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.*;

import cn.garymb.ygomobile.engine.OcgDuelEngine;
import cn.garymb.ygomobile.game.replay.ReplayMessageSlicer;
import cn.garymb.ygomobile.rpg.ai.RpgAiCardKnowledge;
import cn.garymb.ygomobile.rpg.ai.RpgAiDuelState;
import cn.garymb.ygomobile.rpg.ai.RpgAiStrategy;
import cn.garymb.ygomobile.rpg.data.RpgCatalogLoader;
import cn.garymb.ygomobile.rpg.engine.AiDeckGenerator;
import cn.garymb.ygomobile.rpg.engine.CanonDuelDeckBuilder;
import cn.garymb.ygomobile.rpg.engine.RpgHistoricalLuaBuilder;
import cn.garymb.ygomobile.rpg.engine.TimelineEngine;
import cn.garymb.ygomobile.rpg.model.AiOpponent;
import cn.garymb.ygomobile.rpg.model.OcgCanonDuel;
import cn.garymb.ygomobile.rpg.model.OcgRuleSet;
import cn.garymb.ygomobile.rpg.model.RpgCard;
import cn.garymb.ygomobile.rpg.model.RpgCatalog;

public class RpgCanonDuelAudit {

    private static final int RESPONSE_BUF_LEN = 256;
    private static final int MAX_PROCESS_STEPS = 8000;
    private static final int MAX_TURNS = 100;

    private static final int REFRESH_MZONE_FLAG = 0x881fff;
    private static final int REFRESH_SZONE_FLAG = 0x681fff;
    private static final int REFRESH_HAND_FLAG  = 0x681fff;

    // Protocol messages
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
    private static final int MSG_EQUIP                = 93;
    private static final int MSG_LPUPDATE             = 94;
    private static final int MSG_CARD_TARGET          = 96;
    private static final int MSG_CANCEL_TARGET        = 97;
    private static final int MSG_PAY_LPCOST           = 100;
    private static final int MSG_ATTACK               = 110;
    private static final int MSG_BATTLE               = 111;
    private static final int MSG_TOSS_COIN            = 130;
    private static final int MSG_ROCK_PAPER_SCISSORS  = 132;
    private static final int MSG_ANNOUNCE_RACE        = 140;
    private static final int MSG_ANNOUNCE_ATTRIB      = 141;
    private static final int MSG_ANNOUNCE_CARD        = 142;
    private static final int MSG_ANNOUNCE_NUMBER      = 143;

    // Notable Canon-specific card IDs for deep auditing
    private static final int CARD_HANNIBAL_NECRO     = 5640330;
    private static final int CARD_BURNING_LAND       = 24294108;
    private static final int CARD_MAKIU              = 27827272;
    private static final int CARD_SHADOW_SPELL       = 29267084;
    private static final int CARD_SPELLBINDING       = 18807108;
    private static final int CARD_KURIBOH            = 40640057;
    private static final int CARD_MULTIPLY           = 40703222;
    private static final int CARD_PANTHER_WARRIOR    = 42035044;
    private static final int CARD_SHIELD_AND_SWORD   = 52097679;
    private static final int CARD_GRAVEROBBER        = 61705417;
    private static final int CARD_HORN_OF_UNICORN    = 64047146;
    private static final int CARD_LABYRINTH_WALL     = 67284908;
    private static final int CARD_MAGICAL_HATS       = 81210420;
    private static final int CARD_MONSTER_RECOVERY   = 93108433;
    private static final int CARD_SPELL_SHATTER_ARR  = 93260132;
    private static final int CARD_DE_FUSION          = 95286165;
    private static final int CARD_GIFT_MYSTICAL_ELF  = 98299011;
    private static final int CARD_COCOON_OF_EVO      = 40240595;
    private static final int CARD_MESMERIC_CONTROL   = 48642904;

    private static final String RES_ROOT = "/tmp/ocg_linux/res";

    static class Anomaly {
        final String category;
        final String context;
        final String match;
        final int turn;
        final String detail;
        final String logFile;
        Anomaly(String category, String context, String match, int turn, String detail, String logFile) {
            this.category = category;
            this.context = context;
            this.match = match;
            this.turn = turn;
            this.detail = detail;
            this.logFile = logFile;
        }
    }

    static class DeckEntry {
        final String id;
        final String name;
        final String style;
        final List<Integer> main;
        final List<Integer> extra;
        DeckEntry(String id, String name, String style, List<Integer> main, List<Integer> extra) {
            this.id = id;
            this.name = name;
            this.style = style;
            this.main = main;
            this.extra = extra;
        }
    }

    static final Map<String, List<Anomaly>> ANOMALIES = new LinkedHashMap<>();
    static final Map<Integer, Integer> ACTIVATION_COUNTS = new HashMap<>();
    static int totalDuels = 0;
    static int totalTurns = 0;
    static int totalRetries = 0;

    static void recordAnomaly(String cat, String context, String match, int turn, String detail, String logFile) {
        ANOMALIES.computeIfAbsent(cat, k -> new ArrayList<>())
                .add(new Anomaly(cat, context, match, turn, detail, logFile));
    }

    public static void main(String[] args) throws Exception {
        String repoRoot = args.length > 0 ? args[0] : "/home/antigravity/mochavic-maker/YGOMobile-cn-ko-en";
        String mode = args.length > 1 ? args[1] : "canon100"; // "canon100" or "canon_vs_era"
        int gamesCount = args.length > 2 ? Integer.parseInt(args[2]) : ("canon100".equals(mode) ? 100 : 2);
        long seedBase = args.length > 3 ? Long.parseLong(args[3]) : 20261130L;

        if (!OcgDuelEngine.isAvailable()) {
            throw new IllegalStateException("libygoengine.so failed to load!");
        }
        if (!OcgDuelEngine.init(RES_ROOT, new String[]{RES_ROOT + "/cards.cdb"}, false)) {
            throw new IllegalStateException("OcgDuelEngine.init failed!");
        }

        RpgCatalog catalog;
        try (InputStream catIs = new FileInputStream(repoRoot + "/rpg-mode/src/main/assets/rpg/ocg_demo_catalog.json");
             InputStream errIs = new FileInputStream(repoRoot + "/rpg-mode/src/main/assets/rpg/ocg_errata_history.json");
             InputStream canIs = new FileInputStream(repoRoot + "/rpg-mode/src/main/assets/rpg/ocg_canon_duels.json")) {
            catalog = RpgCatalogLoader.loadFromStreams(catIs, errIs, canIs);
        }

        String logRoot = "canon100".equals(mode) ? "/tmp/ocg_linux/canon_logs" : "/tmp/ocg_linux/canon_era_logs";
        deleteDir(new File(logRoot));
        new File(logRoot).mkdirs();

        List<OcgCanonDuel> canonDuels = catalog.canonDuels != null ? catalog.canonDuels : Collections.emptyList();
        List<AiOpponent> allOpponents = AiDeckGenerator.getDemoOpponents();
        System.out.println("Mode=" + mode + " | Canon Duels=" + canonDuels.size() + " | Games=" + gamesCount + " | Seed=" + seedBase);

        long t0 = System.currentTimeMillis();
        Random masterRng = new Random(seedBase);

        if ("canon100".equals(mode)) {
            for (int idx = 0; idx < canonDuels.size(); idx++) {
                OcgCanonDuel cd = canonDuels.get(idx);
                OcgRuleSet ruleSet = TimelineEngine.getActiveRuleSet(catalog, cd.timelineDate);
                writeRuleScript(ruleSet, cd.timelineDate);

                CanonDuelDeckBuilder.BuiltCanonDeck builtA = CanonDuelDeckBuilder.buildDeck(catalog, cd, cd.sideA, cd.timelineDate);
                CanonDuelDeckBuilder.BuiltCanonDeck builtB = CanonDuelDeckBuilder.buildDeck(catalog, cd, cd.sideB, cd.timelineDate);
                if (builtA == null || builtB == null) {
                    System.out.println("SKIP broken canon duel: " + cd.id);
                    continue;
                }
                String styleA = (cd.sideA.fillStyle != null && !cd.sideA.fillStyle.isEmpty())
                        ? cd.sideA.fillStyle : RpgAiStrategy.inferStyleFromDeck(builtA.main, builtA.extra, ruleSet);
                String styleB = (cd.sideB.fillStyle != null && !cd.sideB.fillStyle.isEmpty())
                        ? cd.sideB.fillStyle : RpgAiStrategy.inferStyleFromDeck(builtB.main, builtB.extra, ruleSet);
                DeckEntry deckA = new DeckEntry(cd.sideA.characterId, cd.sideA.characterName, styleA, builtA.main, builtA.extra);
                DeckEntry deckB = new DeckEntry(cd.sideB.characterId, cd.sideB.characterName, styleB, builtB.main, builtB.extra);

                File dir = new File(logRoot, cd.id);
                dir.mkdirs();

                int winsA = 0, winsB = 0, draws = 0;
                int duelTurns = 0;
                for (int g = 0; g < gamesCount; g++) {
                    boolean aFirst = (g % 2 == 0);
                    DeckEntry p0 = aFirst ? deckA : deckB;
                    DeckEntry p1 = aFirst ? deckB : deckA;
                    File logFile = new File(dir, String.format("g%03d_%s_first.txt", g, aFirst ? "A" : "B"));
                    int[] res = runAndAuditDuel(catalog, ruleSet, cd.timelineDate, cd.id, p0, p1, masterRng.nextLong(), logFile);
                    int winner = res[0];
                    duelTurns += res[1];
                    totalDuels++;
                    if (winner == 0) {
                        if (aFirst) winsA++; else winsB++;
                    } else if (winner == 1) {
                        if (aFirst) winsB++; else winsA++;
                    } else {
                        draws++;
                    }
                }
                System.out.printf("[%2d/%2d] %-46s (%s) | %s vs %s | W:%2d-%2d D:%d | AvgT:%.1f%n",
                        idx + 1, canonDuels.size(), cd.id, cd.timelineDate,
                        cd.sideA.characterName, cd.sideB.characterName,
                        winsA, winsB, draws, duelTurns * 1.0 / gamesCount);
            }
        } else {
            // Mode: canon_vs_era -> Each Canon Duel's Side A and Side B play round-robin against ALL AI opponents unlocked on cd.timelineDate
            for (int idx = 0; idx < canonDuels.size(); idx++) {
                OcgCanonDuel cd = canonDuels.get(idx);
                OcgRuleSet ruleSet = TimelineEngine.getActiveRuleSet(catalog, cd.timelineDate);
                writeRuleScript(ruleSet, cd.timelineDate);

                CanonDuelDeckBuilder.BuiltCanonDeck builtA = CanonDuelDeckBuilder.buildDeck(catalog, cd, cd.sideA, cd.timelineDate);
                CanonDuelDeckBuilder.BuiltCanonDeck builtB = CanonDuelDeckBuilder.buildDeck(catalog, cd, cd.sideB, cd.timelineDate);
                if (builtA == null || builtB == null) continue;
                String styleA = (cd.sideA.fillStyle != null && !cd.sideA.fillStyle.isEmpty())
                        ? cd.sideA.fillStyle : RpgAiStrategy.inferStyleFromDeck(builtA.main, builtA.extra, ruleSet);
                String styleB = (cd.sideB.fillStyle != null && !cd.sideB.fillStyle.isEmpty())
                        ? cd.sideB.fillStyle : RpgAiStrategy.inferStyleFromDeck(builtB.main, builtB.extra, ruleSet);
                DeckEntry deckA = new DeckEntry("A_" + cd.sideA.characterId, cd.sideA.characterName, styleA, builtA.main, builtA.extra);
                DeckEntry deckB = new DeckEntry("B_" + cd.sideB.characterId, cd.sideB.characterName, styleB, builtB.main, builtB.extra);

                List<DeckEntry> eraDecks = new ArrayList<>();
                for (AiOpponent opp : allOpponents) {
                    if (!opp.isActiveOn(cd.timelineDate)) continue;
                    AiDeckGenerator.GeneratedAiDeck gen = AiDeckGenerator.generateDeck(catalog, opp, cd.timelineDate,
                            new Random(seedBase + cd.timelineDate.hashCode() + opp.id.hashCode()));
                    if (gen == null || gen.main == null || gen.main.size() < 40) continue;
                    String st = (gen.appliedProfile != null && gen.appliedProfile.fillStyle != null)
                            ? gen.appliedProfile.fillStyle
                            : RpgAiStrategy.inferStyleFromDeck(gen.main, gen.extra, ruleSet);
                    eraDecks.add(new DeckEntry(opp.id, opp.name, st, gen.main, gen.extra));
                }

                File dir = new File(logRoot, cd.id);
                dir.mkdirs();

                int aW = 0, aL = 0, bW = 0, bL = 0, duelsHere = 0;
                for (DeckEntry canonSide : new DeckEntry[]{deckA, deckB}) {
                    for (DeckEntry era : eraDecks) {
                        for (int g = 0; g < gamesCount; g++) {
                            boolean canonFirst = (g % 2 == 0);
                            DeckEntry p0 = canonFirst ? canonSide : era;
                            DeckEntry p1 = canonFirst ? era : canonSide;
                            File logFile = new File(dir, canonSide.id + "_vs_" + era.id + "_g" + g + ".txt");
                            int[] res = runAndAuditDuel(catalog, ruleSet, cd.timelineDate, cd.id, p0, p1, masterRng.nextLong(), logFile);
                            int winner = res[0];
                            duelsHere++;
                            totalDuels++;
                            boolean canonWon = (winner == 0 && canonFirst) || (winner == 1 && !canonFirst);
                            boolean canonLost = (winner == 1 && canonFirst) || (winner == 0 && !canonFirst);
                            if (canonSide == deckA) {
                                if (canonWon) aW++; else if (canonLost) aL++;
                            } else {
                                if (canonWon) bW++; else if (canonLost) bL++;
                            }
                        }
                    }
                }
                System.out.printf("[%2d/%2d] %-46s (%s) | EraAIs:%2d | Duels:%3d | A(%s) %2d-%2d | B(%s) %2d-%2d%n",
                        idx + 1, canonDuels.size(), cd.id, cd.timelineDate, eraDecks.size(), duelsHere,
                        cd.sideA.characterName, aW, aL, cd.sideB.characterName, bW, bL);
            }
        }

        long elapsed = System.currentTimeMillis() - t0;
        System.out.println("\n================ CANON AUDIT SUMMARY (" + mode + ") ================");
        System.out.printf("Total Duels: %d | Total Turns: %d | Avg Turns: %.2f | Retries: %d | Elapsed: %.2fs%n",
                totalDuels, totalTurns, totalDuels > 0 ? (totalTurns * 1.0 / totalDuels) : 0.0, totalRetries, elapsed / 1000.0);

        if (ANOMALIES.isEmpty()) {
            System.out.println("ZERO ANOMALIES DETECTED ACROSS ALL CANON DUELS!");
        } else {
            System.out.println("\nAnomalies by category:");
            List<Map.Entry<String, List<Anomaly>>> entries = new ArrayList<>(ANOMALIES.entrySet());
            entries.sort((x, y) -> Integer.compare(y.getValue().size(), x.getValue().size()));
            for (Map.Entry<String, List<Anomaly>> e : entries) {
                System.out.printf("  %-34s : %4d%n", e.getKey(), e.getValue().size());
                int show = Math.min(5, e.getValue().size());
                for (int k = 0; k < show; k++) {
                    Anomaly a = e.getValue().get(k);
                    System.out.printf("      [%s] %s T%d: %s  (%s)%n", a.context, a.match, a.turn, a.detail, a.logFile);
                }
            }
        }
    }

    private static int[] runAndAuditDuel(RpgCatalog catalog, OcgRuleSet ruleSet, String date, String contextTag,
                                         DeckEntry p0Deck, DeckEntry p1Deck, long seedVal, File logFile) throws Exception {
        Random rng = new Random(seedVal);
        int startLp = ruleSet != null ? ruleSet.startLp : 8000;
        int startHand = ruleSet != null ? ruleSet.startHand : 5;
        int duelRule = ruleSet != null ? ruleSet.ygoproDuelRule : 1;

        int[] seed = new int[8];
        for (int i = 0; i < 8; i++) seed[i] = rng.nextInt();

        long pduel = OcgDuelEngine.createDuelV2(seed);
        if (pduel == 0L) throw new IllegalStateException("createDuelV2 returned 0");

        String matchName = p0Deck.id + " vs " + p1Deck.id;
        StringBuilder log = new StringBuilder(4096);
        log.append("=== ").append(contextTag).append(" | ").append(date).append(" | ").append(ruleSet.name).append(" ===\n");
        log.append("P0 (先攻): ").append(p0Deck.name).append(" [").append(p0Deck.style).append("]\n");
        log.append("P1 (后攻): ").append(p1Deck.name).append(" [").append(p1Deck.style).append("]\n");

        try {
            OcgDuelEngine.setPlayerInfo(pduel, 0, startLp, startHand, 1);
            OcgDuelEngine.setPlayerInfo(pduel, 1, startLp, startHand, 1);

            List<Integer> p0Main = new ArrayList<>(p0Deck.main);
            List<Integer> p0Extra = new ArrayList<>(p0Deck.extra != null ? p0Deck.extra : Collections.emptyList());
            List<Integer> p1Main = new ArrayList<>(p1Deck.main);
            List<Integer> p1Extra = new ArrayList<>(p1Deck.extra != null ? p1Deck.extra : Collections.emptyList());
            Collections.shuffle(p0Main, rng);
            Collections.shuffle(p1Main, rng);

            OcgDuelEngine.preloadScript(pduel, "./rpg_rule_override.lua");
            loadZone(pduel, p0Main, 0, OcgDuelEngine.LOCATION_DECK);
            loadZone(pduel, p0Extra, 0, OcgDuelEngine.LOCATION_EXTRA);
            loadZone(pduel, p1Main, 1, OcgDuelEngine.LOCATION_DECK);
            loadZone(pduel, p1Extra, 1, OcgDuelEngine.LOCATION_EXTRA);

            int opt = (duelRule << 16);
            OcgDuelEngine.startDuel(pduel, opt);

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

            String[] pNames = new String[]{"P0(" + p0Deck.name + ")", "P1(" + p1Deck.name + ")"};
            ReplayMessageSlicer.ZoneBlocks zones = (player, loc) -> OcgDuelEngine.queryFieldCount(pduel, player, loc);

            int winnerProto = -1;
            int winReason = 0;
            int turnCount = 0;
            int curTurnProto = 0;
            int curPhase = RpgAiDuelState.PHASE_DRAW;
            byte[][] lastQuestion = new byte[2][];
            int[] repeatCount = new int[2];

            boolean[] cohUsedThisTurn = new boolean[2];
            boolean[] stolenMonsterActed = new boolean[2];
            boolean[] stopDefUsedThisTurn = new boolean[2];
            boolean[] attackedThisTurn = new boolean[2];
            boolean[] equipUsedThisTurn = new boolean[2];
            boolean[] makiuUsedThisTurn = new boolean[2];
            int[] makiuKillsThisTurn = new int[2];
            Set<Integer>[] bluffSetCodesThisTurn = new Set[]{new HashSet<>(), new HashSet<>()};
            int[] idleCmdCountThisTurn = new int[2];
            int[] lastChainCodeByPlayer = new int[2];
            int[] activeAttackerCode = new int[1];
            int[] activeFieldSpellCode = new int[2];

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
                                log.append("WIN: ").append(winnerProto <= 1 ? pNames[winnerProto] : "DRAW")
                                        .append(" reason=").append(winReason)
                                        .append(" LP=").append(states[0].lp[0]).append(":").append(states[1].lp[0]).append("\n");
                                break;
                            }

                            if (msgType == MSG_NEW_TURN && body.length >= 1) {
                                if (turnCount > 0) {
                                    int prev = curTurnProto;
                                    if (cohUsedThisTurn[prev] && !stolenMonsterActed[prev]) {
                                        recordAnomaly("WASTED_CHANGE_OF_HEART", contextTag, matchName, turnCount,
                                                pNames[prev] + " used Change of Heart/Brain Control without attacking/tributing/disposing stolen monster",
                                                logFile.getPath());
                                    }
                                    if (stopDefUsedThisTurn[prev] && !attackedThisTurn[prev]) {
                                        recordAnomaly("WASTED_STOP_DEFENSE", contextTag, matchName, turnCount,
                                                pNames[prev] + " activated Stop Defense and never attacked!",
                                                logFile.getPath());
                                    }
                                    if (equipUsedThisTurn[prev] && !attackedThisTurn[prev] && turnCount > 1) {
                                        recordAnomaly("WASTED_EQUIP_NO_ATTACK", contextTag, matchName, turnCount,
                                                pNames[prev] + " activated Equip Spell and never attacked!",
                                                logFile.getPath());
                                    }
                                    if (makiuUsedThisTurn[prev] && makiuKillsThisTurn[prev] == 0) {
                                        recordAnomaly("WASTED_MAKIU_ZERO_KILLS", contextTag, matchName, turnCount,
                                                pNames[prev] + " activated Makiu (forfeiting BP) and destroyed 0 opponent monsters!",
                                                logFile.getPath());
                                    }
                                }
                                curTurnProto = body[0] & 1;
                                turnCount++;
                                if (turnCount > MAX_TURNS) {
                                    recordAnomaly("STALEMATE_MAX_TURNS", contextTag, matchName, turnCount,
                                            "Reached " + MAX_TURNS + " turns, LP=" + states[0].lp[0] + ":" + states[1].lp[0],
                                            logFile.getPath());
                                    int lp0 = states[0].lp[0], lp1 = states[1].lp[0];
                                    winnerProto = (lp0 == lp1) ? 2 : (lp0 > lp1 ? 0 : 1);
                                    break;
                                }
                                Arrays.fill(cohUsedThisTurn, false);
                                Arrays.fill(stolenMonsterActed, false);
                                Arrays.fill(stopDefUsedThisTurn, false);
                                Arrays.fill(attackedThisTurn, false);
                                Arrays.fill(equipUsedThisTurn, false);
                                Arrays.fill(makiuUsedThisTurn, false);
                                Arrays.fill(makiuKillsThisTurn, 0);
                                bluffSetCodesThisTurn[0].clear(); bluffSetCodesThisTurn[1].clear();
                                Arrays.fill(idleCmdCountThisTurn, 0);
                                Arrays.fill(lastChainCodeByPlayer, 0);
                                activeAttackerCode[0] = 0;
                                log.append("\n--- T").append(turnCount).append(" ").append(pNames[curTurnProto])
                                        .append(" LP=").append(states[0].lp[0]).append(":").append(states[1].lp[0])
                                        .append(" Deck=").append(states[0].deckCount[0]).append(":").append(states[1].deckCount[0]).append(" ---\n");
                            } else if (msgType == MSG_NEW_PHASE && body.length >= 2) {
                                curPhase = (body[0] & 0xFF) | ((body[1] & 0xFF) << 8);
                                log.append("  [").append(phaseTag(curPhase)).append("]\n");
                                if (curPhase == 0x200 && turnCount > 0) {
                                    int prev = curTurnProto;
                                    refreshAllVisibleForPlayer(pduel, states[prev], prev);
                                    if (hasFaceUpMonster(states[prev], 0, RpgAiCardKnowledge.CANNON_SOLDIER)
                                            && states[prev].getMonsters(0).size() * 500 >= states[prev].lp[1]
                                            && states[prev].lp[1] > 0) {
                                        recordAnomaly("MISSED_CANNON_LETHAL", contextTag, matchName, turnCount,
                                                pNames[prev] + " ended Main Phase with Cannon Soldier + " + states[prev].getMonsters(0).size()
                                                        + " mons vs opp LP=" + states[prev].lp[1],
                                                logFile.getPath());
                                    }
                                }
                            }

                            auditEventMessage(msgType, body, catalog, contextTag, matchName, turnCount, curTurnProto, curPhase,
                                    states, pNames, log, logFile.getPath(),
                                    cohUsedThisTurn, stolenMonsterActed, stopDefUsedThisTurn, attackedThisTurn,
                                    equipUsedThisTurn, makiuUsedThisTurn, makiuKillsThisTurn,
                                    bluffSetCodesThisTurn, lastChainCodeByPlayer, activeAttackerCode, activeFieldSpellCode);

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
                                    totalRetries++;
                                    recordAnomaly("RETRY_OR_FALLBACK", contextTag, matchName, turnCount,
                                            pNames[responder] + " repeated question msgType=" + msgType + " count=" + repeatCount[responder],
                                            logFile.getPath());
                                } else {
                                    lastQuestion[responder] = questionSig;
                                    repeatCount[responder] = 0;
                                }

                                byte[] resp = computeResponse(msgType, body, strategies[responder], rng, useFallback);
                                auditDecision(msgType, body, resp, catalog, contextTag, matchName, turnCount, curPhase,
                                        responder, states[responder], strategies[responder], pNames[responder],
                                        log, logFile.getPath(), idleCmdCountThisTurn);

                                OcgDuelEngine.setResponseB(pduel, pad256(resp));
                            } else if (msgType == MSG_RETRY) {
                                totalRetries++;
                                recordAnomaly("MSG_RETRY", contextTag, matchName, turnCount, "Received bare MSG_RETRY", logFile.getPath());
                                OcgDuelEngine.setResponseB(pduel, pad256(RpgAiStrategy.intBytes(-1)));
                            }
                        }
                    }
                }
                if (flag == OcgDuelEngine.PROCESSOR_END) break;
            }

            totalTurns += Math.max(1, turnCount);
            if (ruleSet != null && ruleSet.deckOutCompareLp && winReason == 2 && states[0].lp[0] != states[1].lp[0]) {
                winnerProto = states[0].lp[0] > states[1].lp[0] ? 0 : 1;
            }
            try (FileOutputStream fos = new FileOutputStream(logFile)) {
                fos.write(log.toString().getBytes(StandardCharsets.UTF_8));
            }
            return new int[]{winnerProto, Math.max(1, turnCount)};
        } finally {
            OcgDuelEngine.endDuel(pduel);
        }
    }

    private static void auditEventMessage(int msgType, byte[] body, RpgCatalog catalog,
                                          String context, String match, int turn, int curTurnProto, int curPhase,
                                          RpgAiDuelState[] states, String[] pNames, StringBuilder log, String logPath,
                                          boolean[] cohUsed, boolean[] stolenActed, boolean[] stopDefUsed,
                                          boolean[] attacked, boolean[] equipUsed, boolean[] makiuUsed, int[] makiuKills,
                                          Set<Integer>[] bluffSetCodes, int[] lastChainCode, int[] activeAttackerCode,
                                          int[] activeFieldSpellCode) {
        ByteBuffer b = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN);
        switch (msgType) {
            case MSG_DRAW: {
                if (body.length < 2) return;
                int p = b.get() & 1;
                int cnt = b.get() & 0xFF;
                log.append("    ").append(pNames[p]).append(" 抽卡(").append(cnt).append("): ");
                for (int i = 0; i < cnt && b.remaining() >= 4; i++) {
                    int code = b.getInt() & 0x7FFFFFFF;
                    if (i > 0) log.append(", ");
                    log.append(cardName(catalog, code));
                }
                log.append("\n");
                break;
            }
            case MSG_SUMMONING:
            case MSG_SPSUMMONING:
            case MSG_FLIPSUMMONING: {
                if (body.length < 8) return;
                int code = b.getInt();
                int p = b.get() & 1;
                int loc = b.get() & 0xFF;
                int seq = b.get() & 0xFF;
                int pos = b.get() & 0xFF;
                String verb = msgType == MSG_SUMMONING ? "通常召唤" : (msgType == MSG_SPSUMMONING ? "特殊召唤" : "反转召唤");
                log.append("    ").append(pNames[p]).append(" ").append(verb).append("「").append(cardName(catalog, code))
                        .append("」 pos=").append(pos).append(" M").append(seq + 1).append("\n");
                RpgAiDuelState st = states[p];
                if (msgType == MSG_FLIPSUMMONING) {
                    RpgAiDuelState.CardSlot sl = st.getCard(0, RpgAiDuelState.LOC_MZONE, seq);
                    if (sl != null && sl.isStolenFromOpponent()) stolenActed[p] = true;
                    if ((code == RpgAiCardKnowledge.MAN_EATER_BUG || code == RpgAiCardKnowledge.HANE_HANE
                            || code == RpgAiCardKnowledge.PENGUIN_SOLDIER)
                            && st.getMonsters(1).isEmpty() && (sl == null || !sl.isStolenFromOpponent())) {
                        recordAnomaly("SELF_FLIP_REMOVAL_EMPTY_OPP", context, match, turn,
                                pNames[p] + " Flip-Summoned own " + cardName(catalog, code) + " on empty opp board!", logPath);
                    }
                }
                // Check 0-ATK pure wall (Labyrinth Wall 0/3000, Millennium Shield 0/3000, Cocoon 0/2000) summoned in ATK!
                // (Allow Flip-Summoning a temporarily stolen wall in M2 to expose its 0 ATK before returning it.)
                if ((pos & RpgAiDuelState.POS_FACEUP_ATTACK) != 0) {
                    RpgAiDuelState.CardSlot slNow = st.getCard(0, RpgAiDuelState.LOC_MZONE, seq);
                    boolean stolenFlip = msgType == MSG_FLIPSUMMONING && slNow != null && slNow.isStolenFromOpponent();
                    int atk = st.getCardBaseAtk(code);
                    int def = st.getCardBaseDef(code);
                    if (!stolenFlip && atk == 0 && def >= 2000 && code != RpgAiCardKnowledge.RELINQUISHED && code != RpgAiCardKnowledge.THOUSAND_EYES_RESTRICT) {
                        recordAnomaly("ZERO_ATK_WALL_IN_ATK_POS", context, match, turn,
                                pNames[p] + " " + verb + " 0/" + def + " wall " + cardName(catalog, code) + " in ATK position!", logPath);
                    }
                }
                if (msgType == MSG_SUMMONING && (pos & RpgAiDuelState.POS_FACEUP_ATTACK) != 0) {
                    int myAtk = st.getCardBaseAtk(code);
                    int myEffAtk = myAtk + getMultiEquipBonus(st, code);
                    int oppMaxAtk = st.getStrongestAtk(1);
                    int myMaxAtk = st.getStrongestAtk(0);
                    boolean isIgnition = code == RpgAiCardKnowledge.TIME_WIZARD
                            || code == RpgAiCardKnowledge.CANNON_SOLDIER
                            || code == RpgAiCardKnowledge.CYBER_STEIN
                            || code == RpgAiCardKnowledge.BARREL_DRAGON
                            || code == RpgAiCardKnowledge.RELINQUISHED
                            || (code == RpgAiCardKnowledge.LORD_OF_D && st.hasCardInHand(RpgAiCardKnowledge.FLUTE_OF_SUMMONING_DRAGON))
                            || (code == CARD_KURIBOH && st.hasCardInHand(CARD_MULTIPLY));
                    boolean canKillAnyOpp = false;
                    int fdThreshold = Math.max(900, st.eraEstimatedFaceDownDef + 100);
                    if (curPhase == RpgAiDuelState.PHASE_MAIN1 && turn > 1
                            && !st.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)) {
                        for (RpgAiDuelState.CardSlot om : st.getMonsters(1)) {
                            if (om.isFaceUp() && om.isAttackPos() && myEffAtk > om.atk) { canKillAnyOpp = true; break; }
                            if (om.isFaceUp() && om.isDefensePos() && myEffAtk > om.def) { canKillAnyOpp = true; break; }
                            if (om.isFaceDown() && myEffAtk >= fdThreshold) { canKillAnyOpp = true; break; }
                        }
                    }
                    if (!isIgnition && !canKillAnyOpp && oppMaxAtk > myEffAtk && oppMaxAtk > myMaxAtk
                            && !hasBattleTrapSetOrHand(st, myEffAtk, oppMaxAtk)) {
                        recordAnomaly("SUICIDE_SUMMON_INTO_BOSS", context, match, turn,
                                pNames[p] + " ATK-summoned " + cardName(catalog, code) + "(" + myAtk + "/eff=" + myEffAtk + ") into opp " + oppMaxAtk + " ATK (phase=" + phaseTag(curPhase) + ")",
                                logPath);
                    }
                }
                break;
            }
            case MSG_SET: {
                if (body.length < 8) return;
                int code = b.getInt();
                int p = b.get() & 1;
                int loc = b.get() & 0xFF;
                int seq = b.get() & 0xFF;
                log.append("    ").append(pNames[p]).append(" 盖放「").append(cardName(catalog, code)).append("」 ")
                        .append(loc == 4 ? "M" : "S").append(seq + 1).append("\n");
                if (loc == 8 && RpgAiCardKnowledge.isSafeBluffSpell(code)) bluffSetCodes[p].add((seq << 24) ^ code);
                if (loc == 8 && states[p].getFreeMainSzoneCount(0) == 0 && RpgAiCardKnowledge.isSafeBluffSpell(code)) {
                    recordAnomaly("CLOGGED_5TH_SZONE_BLUFF", context, match, turn,
                            pNames[p] + " bluff-set " + cardName(catalog, code) + " into final 5th S/T zone!", logPath);
                }
                break;
            }
            case MSG_CHAINING: {
                if (body.length < 16) return;
                int code = b.getInt();
                b.position(8);
                int p = b.get() & 1;
                int loc = b.get() & 0xFF;
                int seq = b.get() & 0xFF;
                ACTIVATION_COUNTS.merge(code, 1, Integer::sum);
                lastChainCode[p] = code;
                log.append("    ").append(pNames[p]).append(" 发动「").append(cardName(catalog, code)).append("」 (loc=")
                        .append(loc).append(")\n");

                RpgAiDuelState st = states[p];
                if (loc == 8 && bluffSetCodes[p].contains((seq << 24) ^ code)) {
                    recordAnomaly("BLUFF_SET_THEN_ACTIVATED", context, match, turn, pNames[p] + " bluff-set and immediately activated " + cardName(catalog, code) + "!", logPath);
                }
                if (code == RpgAiCardKnowledge.CHANGE_OF_HEART || code == RpgAiCardKnowledge.BRAIN_CONTROL) {
                    if (st.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)
                            && !hasMonsterOnField(st, 0, RpgAiCardKnowledge.CANNON_SOLDIER)
                            && !hasMonsterOnField(st, 0, RpgAiCardKnowledge.CATAPULT_TURTLE)
                            && !hasTributeInHand(st)) {
                        recordAnomaly("WASTED_COH_UNDER_SWORDS", context, match, turn,
                                pNames[p] + " used " + cardName(catalog, code) + " under opp Swords without tribute/cannon!", logPath);
                    }
                } else if (code == RpgAiCardKnowledge.STOP_DEFENSE) {
                    stopDefUsed[p] = true;
                } else if (loc == 8 && (RpgAiCardKnowledge.isEquipSpell(code) || code == CARD_HORN_OF_UNICORN)
                        && code != RpgAiCardKnowledge.SNATCH_STEAL
                        && code != RpgAiCardKnowledge.PREMATURE_BURIAL) {
                    equipUsed[p] = true;
                    if (turn == 1 || curPhase == RpgAiDuelState.PHASE_MAIN2) {
                        recordAnomaly("WASTED_EQUIP_IN_M2_OR_T1", context, match, turn,
                                pNames[p] + " activated Equip " + cardName(catalog, code) + " on T" + turn + " phase=" + phaseTag(curPhase), logPath);
                    }
                } else if (code == CARD_MAKIU) {
                    makiuUsed[p] = true;
                    if (st.getMonsters(1).isEmpty()) {
                        recordAnomaly("WASTED_MAKIU_ZERO_KILLS", context, match, turn,
                                pNames[p] + " activated Makiu on EMPTY opp board!", logPath);
                    }
                } else if (code == CARD_SHIELD_AND_SWORD) {
                    if (turn == 1 || curPhase == RpgAiDuelState.PHASE_MAIN2 || st.getMonsters(0).isEmpty()) {
                        recordAnomaly("BAD_SHIELD_AND_SWORD", context, match, turn,
                                pNames[p] + " activated Shield & Sword on T" + turn + " phase=" + phaseTag(curPhase) + " myMons=" + st.getMonsters(0).size(), logPath);
                    }
                } else if (code == CARD_MONSTER_RECOVERY) {
                    if (st.hand[0].size() >= 3 && st.getStrongestAtk(0) >= 1800) {
                        recordAnomaly("BAD_MONSTER_RECOVERY", context, match, turn,
                                pNames[p] + " shuffled strong board (" + st.getStrongestAtk(0) + ") + " + st.hand[0].size() + " hand with Monster Recovery!", logPath);
                    }
                } else if (RpgAiCardKnowledge.isClassicFieldSpell(code)) {
                    // Check if a previous identical Field Spell was already active BEFORE this activation
                    if (activeFieldSpellCode[p] == code) {
                        recordAnomaly("BAD_FIELD_SPELL_OVERWRITE", context, match, turn,
                                pNames[p] + " overwrote its OWN identical face-up Field Spell " + cardName(catalog, code) + "!", logPath);
                    }
                    activeFieldSpellCode[p] = code;
                } else if (code == CARD_BURNING_LAND && curPhase != RpgAiDuelState.PHASE_STANDBY) {
                    if (st.lp[0] <= 1500 && st.lp[0] < st.lp[1]) {
                        recordAnomaly("BAD_BURNING_LAND", context, match, turn,
                                pNames[p] + " activated Burning Land while behind at low LP (" + st.lp[0] + " vs " + st.lp[1] + ")!", logPath);
                    }
                } else if (code == CARD_SPELL_SHATTER_ARR) {
                    boolean oppFaceUpSpell = false;
                    for (RpgAiDuelState.CardSlot s : st.getSpellTraps(1)) {
                        if (s.isFaceUp() && s.isSpell()) { oppFaceUpSpell = true; break; }
                    }
                    if (!oppFaceUpSpell) {
                        recordAnomaly("BAD_SPELL_SHATTERING_ARROW", context, match, turn,
                                pNames[p] + " activated Spell Shattering Arrow with 0 face-up opp Spells!", logPath);
                    }
                } else if (code == CARD_KURIBOH) {
                    int attAtk = 0;
                    if (st.lastAttackerLocalCtrl == 1 && st.lastAttackerSeq >= 0 && st.lastAttackerSeq < 7) {
                        RpgAiDuelState.CardSlot att = st.mzone[1][st.lastAttackerSeq];
                        if (att != null) attAtk = att.atk;
                    }
                    if (attAtk > 0 && attAtk <= 500 && st.lp[0] > 3000) {
                        recordAnomaly("BAD_KURIBOH_WASTE", context, match, turn,
                                pNames[p] + " discarded Kuriboh against tiny " + attAtk + " ATK poke at LP=" + st.lp[0], logPath);
                    }
                } else if (code == CARD_GRAVEROBBER) {
                    if (st.lp[0] <= 2500) {
                        recordAnomaly("BAD_GRAVEROBBER_LOW_LP", context, match, turn,
                                pNames[p] + " activated Graverobber at low LP=" + st.lp[0], logPath);
                    }
                } else if (code == CARD_MAGICAL_HATS) {
                    if (st.lastAttackerLocalCtrl == 1 && st.lastDefenderLocalCtrl == 0
                            && st.lastAttackerSeq >= 0 && st.lastAttackerSeq < 7
                            && st.lastDefenderSeq >= 0 && st.lastDefenderSeq < 7) {
                        RpgAiDuelState.CardSlot att = st.mzone[1][st.lastAttackerSeq];
                        RpgAiDuelState.CardSlot def = st.mzone[0][st.lastDefenderSeq];
                        if (att != null && def != null && def.isFaceUp() && def.isAttackPos() && def.atk > att.atk) {
                            recordAnomaly("BAD_MAGICAL_HATS_WINNING", context, match, turn,
                                    pNames[p] + " activated Magical Hats when defender (" + def.atk + ") already beats attacker (" + att.atk + ")!", logPath);
                        }
                    }
                } else if (code == RpgAiCardKnowledge.TIME_WIZARD) {
                    if (st.getMonsters(1).isEmpty()) {
                        recordAnomaly("BAD_TIME_WIZARD", context, match, turn,
                                pNames[p] + " activated Time Wizard on EMPTY opp board!", logPath);
                    }
                } else if (code == RpgAiCardKnowledge.DARK_HOLE) {
                    int ownDefWall = getStrongestOwnDefWall(st);
                    if (st.getMonsters(1).isEmpty()) {
                        recordAnomaly("BAD_DARK_HOLE", context, match, turn,
                                pNames[p] + " activated Dark Hole on EMPTY opp board!", logPath);
                    } else if (!st.getMonsters(0).isEmpty() && st.getStrongestAtk(0) > st.getStrongestThreatValue(1)
                            && st.getMonsters(0).size() >= st.getMonsters(1).size()) {
                        recordAnomaly("BAD_DARK_HOLE", context, match, turn,
                                pNames[p] + " activated Dark Hole while dominating board (" + st.getStrongestAtk(0)
                                        + " vs " + st.getStrongestThreatValue(1) + ")!", logPath);
                    } else if (ownDefWall >= st.eraWallDefThreshold && st.getStrongestAtk(1) <= ownDefWall
                            && st.getMonsters(1).size() < st.getMonsters(0).size() + 2) {
                        recordAnomaly("DARK_HOLE_DESTROYS_OWN_WALL", context, match, turn,
                                pNames[p] + " Dark Hole'd own DEF wall (" + ownDefWall + ") vs oppMaxAtk=" + st.getStrongestAtk(1), logPath);
                    }
                } else if (code == RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT) {
                    if (countFaceUpSzone(st, 0, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT) >= 2) {
                        recordAnomaly("WASTED_SWORDS_STACKED", context, match, turn,
                                pNames[p] + " stacked a 2nd Swords of Revealing Light!", logPath);
                    } else if (!st.getMonsters(0).isEmpty()
                            && st.getStrongestAtk(0) > st.getStrongestThreatValue(1)
                            && st.getMonsters(0).size() >= st.getMonsters(1).size()
                            && st.lp[0] > 3000) {
                        recordAnomaly("WASTED_SWORDS_DOMINATING", context, match, turn,
                                pNames[p] + " activated Swords while dominating (" + st.getStrongestAtk(0) + " vs "
                                        + st.getStrongestThreatValue(1) + ", LP=" + st.lp[0] + ")!", logPath);
                    }
                } else if (code == RpgAiCardKnowledge.HEAVY_STORM) {
                    int myOtherBackrow = Math.max(0, st.getSpellTraps(0).size() - 1);
                    if (st.getSpellTraps(1).size() <= myOtherBackrow) {
                        recordAnomaly("BAD_HEAVY_STORM_SELF_LOSS", context, match, turn,
                                pNames[p] + " activated Heavy Storm destroying " + myOtherBackrow + " own vs " + st.getSpellTraps(1).size() + " opp!", logPath);
                    }
                } else if (code == RpgAiCardKnowledge.ACID_TRAP_HOLE) {
                    boolean oppHasFd = false;
                    for (RpgAiDuelState.CardSlot m : st.getMonsters(1)) {
                        if (m.isFaceDown()) { oppHasFd = true; break; }
                    }
                    if (!oppHasFd) {
                        recordAnomaly("SELF_DESTROY_ACID_TRAP", context, match, turn,
                                pNames[p] + " activated Acid Trap Hole when opp has NO face-down monster!", logPath);
                    }
                }
                break;
            }
            case MSG_EQUIP: {
                if (body.length < 8) return;
                int c1 = b.get() & 1; int l1 = b.get() & 0xFF; int s1 = b.get() & 0xFF; b.get();
                int c2 = b.get() & 1; int l2 = b.get() & 0xFF; int s2 = b.get() & 0xFF; b.get();
                RpgAiDuelState.CardSlot eqCard = states[c1].getCard(0, l1, s1);
                RpgAiDuelState.CardSlot target = states[c1].getCard(states[c1].localPlayer(c2), l2, s2);
                log.append("    装备「").append(eqCard != null ? cardName(catalog, eqCard.code) : "?")
                        .append("」 -> ").append(pNames[c2]).append(" ")
                        .append(target != null ? cardName(catalog, target.code) : "M" + (s2 + 1)).append("\n");
                // Relinquished / Thousand-Eyes Restrict / Blast Sphere / Snatch Steal / Cocoon legitimately equip to opp's monster
                boolean isRelinquishedAbsorb = target != null
                        && (target.code == RpgAiCardKnowledge.RELINQUISHED || target.code == RpgAiCardKnowledge.THOUSAND_EYES_RESTRICT);
                boolean isLegitOppEquip = eqCard != null && (eqCard.code == CARD_COCOON_OF_EVO
                        || eqCard.code == RpgAiCardKnowledge.BLAST_SPHERE
                        || eqCard.code == RpgAiCardKnowledge.SNATCH_STEAL);
                if (c1 != c2 && !isRelinquishedAbsorb && !isLegitOppEquip) {
                    recordAnomaly("SELF_EQUIP_OPP_MONSTER", context, match, turn,
                            pNames[c1] + " equipped OPPONENT's monster with " + (eqCard != null ? cardName(catalog, eqCard.code) : "?") + "!", logPath);
                }
                break;
            }
            case MSG_ATTACK: {
                if (body.length < 8) return;
                int ac = b.get() & 1; b.get(); int as = b.get() & 0xFF; b.get();
                int dc = b.get() & 1; int dl = b.get() & 0xFF; int ds = b.get() & 0xFF; b.get();
                attacked[ac] = true;
                RpgAiDuelState st = states[ac];
                RpgAiDuelState.CardSlot att = st.getCard(0, RpgAiDuelState.LOC_MZONE, as);
                activeAttackerCode[0] = att != null ? att.code : 0;
                if (dl == 0 || (att != null && att.isStolenFromOpponent())) stolenActed[ac] = true;
                RpgAiDuelState.CardSlot def = (dl != 0) ? st.getCard(1, RpgAiDuelState.LOC_MZONE, ds) : null;
                String attName = att != null ? (cardName(catalog, att.code) + "(" + att.atk + ")") : ("M" + (as + 1));
                String defName = def != null ? (def.isFaceDown() ? "里守" : (cardName(catalog, def.code) + "(" + (def.isAttackPos() ? "攻" + def.atk : "守" + def.def) + ")")) : "直接攻击";
                log.append("    ").append(pNames[ac]).append(" ").append(attName).append(" 攻击 ").append(defName).append("\n");

                if (att != null && def != null && !att.isStolenFromOpponent()
                        && !RpgAiCardKnowledge.isSearcherMonster(att.code)
                        && def.isFaceUp()) {
                    if (def.isAttackPos() && att.atk < def.atk) {
                        recordAnomaly("SUICIDE_ATTACK_ATK", context, match, turn,
                                pNames[ac] + " " + attName + " suicided into " + defName, logPath);
                    } else if (def.isDefensePos() && att.atk < def.def) {
                        recordAnomaly("SUICIDE_ATTACK_DEF", context, match, turn,
                                pNames[ac] + " " + attName + " crashed into higher DEF " + defName, logPath);
                    }
                }
                break;
            }
            case MSG_MOVE: {
                if (body.length < 16) return;
                int code = b.getInt();
                int oc = b.get() & 1; int ol = b.get() & 0xFF; int os = b.get() & 0xFF; int op = b.get() & 0xFF;
                int nc = b.get() & 1; int nl = b.get() & 0xFF; int ns = b.get() & 0xFF; int np = b.get() & 0xFF;
                int reason = b.getInt();
                if (ol == 4 && nl == 16) { // MZONE -> GRAVE
                    RpgAiDuelState.CardSlot sl = states[oc].getCard(0, 4, os);
                    if (sl != null && sl.isStolenFromOpponent()) stolenActed[oc] = true;
                    if ((reason & 0x40) != 0 && oc != curTurnProto && lastChainCode[curTurnProto] == CARD_MAKIU) {
                        makiuKills[curTurnProto]++;
                    }
                    // Check Panther Warrior tributing a stronger permanent monster (>= 2000 ATK) non-lethally!
                    if ((reason & 0x02) != 0 && curPhase >= 0x08 && curPhase <= 0x80 && activeAttackerCode[0] == CARD_PANTHER_WARRIOR) {
                        boolean isLethalDirect = states[oc].getMonsters(1).isEmpty() && states[oc].lp[1] <= 3000;
                        if (sl != null && !sl.isStolenFromOpponent() && sl.atk >= 2000 && !isLethalDirect) {
                            recordAnomaly("BAD_PANTHER_WARRIOR_TRIBUTE", context, match, turn,
                                    pNames[oc] + " tributed " + cardName(catalog, code) + "(" + sl.atk + ") to attack with Panther Warrior(2000)!", logPath);
                        }
                    }
                    String why = (reason & 0x20) != 0 ? "战破" : ((reason & 0x02) != 0 ? "解放" : ((reason & 0x40) != 0 ? "效破" : "送墓"));
                    log.append("    ").append(pNames[oc]).append("「").append(cardName(catalog, code)).append("」").append(why).append("\n");
                } else if (ol == 4 && nl == 4 && oc != nc) {
                    if (nc == curTurnProto && curPhase != RpgAiDuelState.PHASE_END
                            && (states[nc].lastActivatingCode == RpgAiCardKnowledge.CHANGE_OF_HEART
                            || states[nc].lastActivatingCode == RpgAiCardKnowledge.BRAIN_CONTROL)) {
                        cohUsed[nc] = true;
                    }
                    log.append("    「").append(cardName(catalog, code)).append("」控制权转移 ").append(pNames[oc]).append("->").append(pNames[nc]).append("\n");
                } else if (ol == 2 && nl == 16 && (reason & 0x4000) != 0) {
                    log.append("    ").append(pNames[oc]).append(" 丢弃「").append(cardName(catalog, code)).append("」\n");
                    if (RpgAiCardKnowledge.isExodiaPiece(code) && states[oc].countInHand(code) <= 1
                            && states[oc].getUniqueExodiaPiecesInHand().size() >= 2) {
                        boolean forcedDiscard = states[oc].lastActivatingCode == RpgAiCardKnowledge.MORPHING_JAR
                                || states[oc].lastActivatingCode == 72892473 // Card Destruction
                                || states[oc].lastActivatingCode == RpgAiCardKnowledge.CRUSH_CARD_VIRUS
                                || states[oc].lastActivatingCode == RpgAiCardKnowledge.DELINQUENT_DUO
                                || states[oc].lastActivatingCode == RpgAiCardKnowledge.CONFISCATION;
                        for (RpgAiDuelState.ChainLink cl : states[oc].currentChain) {
                            if (cl.code == RpgAiCardKnowledge.MORPHING_JAR
                                    || cl.code == 72892473 // Card Destruction
                                    || cl.code == RpgAiCardKnowledge.CRUSH_CARD_VIRUS
                                    || cl.code == RpgAiCardKnowledge.DELINQUENT_DUO
                                    || cl.code == RpgAiCardKnowledge.CONFISCATION) {
                                forcedDiscard = true;
                                break;
                            }
                        }
                        if (!forcedDiscard) {
                            recordAnomaly("EXODIA_DISCARD_UNIQUE", context, match, turn,
                                    pNames[oc] + " discarded unique Exodia piece " + cardName(catalog, code), logPath);
                        }
                    }
                } else if (ol == 8 && nl == 16 && (reason & 0x40) != 0) {
                    if (os == 5 && activeFieldSpellCode[oc] == code) activeFieldSpellCode[oc] = 0;
                    if (oc == curTurnProto && lastChainCode[curTurnProto] == CARD_HANNIBAL_NECRO) {
                        recordAnomaly("BAD_HANNIBAL_SELF_TRAP", context, match, turn,
                                pNames[oc] + " Hannibal Necromancer destroyed OWN trap " + cardName(catalog, code) + "!", logPath);
                    }
                    log.append("    ").append(pNames[oc]).append(" 魔陷「").append(cardName(catalog, code)).append("」效破\n");
                } else if (ol == 8 && os == 5 && nl != 8) {
                    if (activeFieldSpellCode[oc] == code) activeFieldSpellCode[oc] = 0;
                } else if (ol == 4 && nl == 0x40) { // MZONE -> EXTRA (De-Fusion!)
                    log.append("    ").append(pNames[oc]).append("「").append(cardName(catalog, code)).append("」回额外\n");
                    if (oc == curTurnProto && lastChainCode[curTurnProto] == CARD_DE_FUSION && curPhase == RpgAiDuelState.PHASE_MAIN1) {
                        recordAnomaly("BAD_SELF_DE_FUSION", context, match, turn,
                                pNames[oc] + " De-Fused OWN " + cardName(catalog, code) + " in Main 1!", logPath);
                    }
                }
                break;
            }
            case MSG_DAMAGE: {
                if (body.length < 5) return;
                int p = b.get() & 1; int amt = b.getInt();
                log.append("    ").append(pNames[p]).append(" 受伤 -").append(amt).append("\n");
                break;
            }
            case MSG_PAY_LPCOST: {
                if (body.length < 5) return;
                int p = b.get() & 1; int amt = b.getInt();
                log.append("    ").append(pNames[p]).append(" 支付LP -").append(amt).append("\n");
                break;
            }
            case MSG_RECOVER: {
                if (body.length < 5) return;
                int p = b.get() & 1; int amt = b.getInt();
                log.append("    ").append(pNames[p]).append(" 回复LP +").append(amt).append("\n");
                break;
            }
            case MSG_TOSS_COIN: {
                if (body.length < 2) return;
                int p = b.get() & 1; int cnt = b.get() & 0xFF;
                log.append("    ").append(pNames[p]).append(" 掷硬币:");
                for (int i = 0; i < cnt && b.remaining() >= 1; i++) log.append((b.get() & 1) != 0 ? " 正" : " 反");
                log.append("\n");
                break;
            }
            default:
                break;
        }
    }

    private static void auditDecision(int msgType, byte[] body, byte[] resp, RpgCatalog catalog,
                                      String context, String match, int turn, int curPhase,
                                      int responder, RpgAiDuelState st, RpgAiStrategy strat,
                                      String pName, StringBuilder log, String logPath,
                                      int[] idleCmdCountThisTurn) {
        if (msgType == MSG_SELECT_IDLECMD) {
            idleCmdCountThisTurn[responder]++;
            if (idleCmdCountThisTurn[responder] == 34) {
                recordAnomaly("IDLE_LOOP", context, match, turn, pName + " hit 34 idle actions in a single turn!", logPath);
            }
            int cmd = ByteBuffer.wrap(resp).order(ByteOrder.LITTLE_ENDIAN).getInt();
            int op = cmd & 0xFFFF;
            if (op == 7 && curPhase == RpgAiDuelState.PHASE_MAIN1 && turn > 1
                    && st.getMonsters(0).isEmpty() && st.getMonsters(1).isEmpty()
                    && !st.normalSummonedThisTurn) {
                RpgAiStrategy.IdleCmdPrompt p = strat.parseIdleCmd(ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN));
                for (RpgAiStrategy.CmdEntry e : p.summonable) {
                    int atk = st.getCardBaseAtk(e.code);
                    if (atk >= 1000 && !RpgAiCardKnowledge.isExodiaPiece(e.code)
                            && !RpgAiCardKnowledge.isFlipMonster(e.code)
                            && e.code != RpgAiCardKnowledge.TIME_WIZARD) {
                        recordAnomaly("UNPLAYED_BEATER_OPEN_BOARD", context, match, turn,
                                pName + " passed empty-board M1 while holding playable " + cardName(catalog, e.code) + "(" + atk + ")",
                                logPath);
                        break;
                    }
                }
            }
        } else if (msgType == MSG_SELECT_BATTLECMD) {
            int cmd = ByteBuffer.wrap(resp).order(ByteOrder.LITTLE_ENDIAN).getInt();
            int op = cmd & 0xFFFF;
            if ((op == 2 || op == 3) && st.getMonsters(1).isEmpty()) {
                RpgAiStrategy.BattleCmdPrompt p = strat.parseBattleCmd(ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN));
                if (!p.attackable.isEmpty()) {
                    int sumAtk = 0;
                    int pantherCount = 0;
                    int minPantherAtk = Integer.MAX_VALUE;
                    int totalMons = st.getMonsters(0).size();
                    for (RpgAiStrategy.CmdEntry a : p.attackable) {
                        RpgAiDuelState.CardSlot sl = st.getCard(0, RpgAiDuelState.LOC_MZONE, a.sequence);
                        int aAtk = sl != null ? Math.max(0, sl.atk) : st.getCardBaseAtk(a.code);
                        sumAtk += aAtk;
                        if (a.code == RpgAiCardKnowledge.PANTHER_WARRIOR) {
                            pantherCount++;
                            minPantherAtk = Math.min(minPantherAtk, aAtk);
                        }
                    }
                    if (pantherCount > 0 && pantherCount == totalMons && totalMons >= 2) {
                        sumAtk -= minPantherAtk;
                    }
                    if (sumAtk >= st.lp[1]) {
                        recordAnomaly("MISSED_BATTLE_LETHAL", context, match, turn,
                                pName + " left BP with " + p.attackable.size() + " unused attackers (sum=" + sumAtk + ") vs empty opp LP=" + st.lp[1],
                                logPath);
                    }
                }
            }
        } else if (msgType == MSG_SELECT_YESNO && body.length >= 5) {
            ByteBuffer b = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN);
            b.get();
            int desc = b.getInt();
            int ans = ByteBuffer.wrap(resp).order(ByteOrder.LITTLE_ENDIAN).getInt();
            if ((desc >>> 4) == RpgAiCardKnowledge.MIRROR_WALL && ans == 1) {
                if (st.getStrongestAtk(1) < 2000 || st.lp[0] < 3500) {
                    recordAnomaly("BAD_MIRROR_WALL_UPKEEP", context, match, turn,
                            pName + " paid Mirror Wall 2000 LP upkeep vs oppMaxAtk=" + st.getStrongestAtk(1) + " lp=" + st.lp[0],
                            logPath);
                }
            }
        }
    }

    private static int getMultiEquipBonus(RpgAiDuelState st, int monCode) {
        int attr = st.getCardAttrMask(monCode);
        int race = st.getCardRaceMask(monCode);
        int maxEquips = Math.max(0, st.getFreeMainSzoneCount(0) - 1);
        List<Integer> bonuses = new ArrayList<>();
        for (RpgAiDuelState.CardSlot c : st.hand[0]) {
            if (c != null && (RpgAiCardKnowledge.isEquipSpell(c.code) || c.code == CARD_HORN_OF_UNICORN)
                    && (c.code == CARD_HORN_OF_UNICORN || RpgAiCardKnowledge.canEquipTarget(c.code, monCode, attr, race))) {
                bonuses.add(c.code == CARD_HORN_OF_UNICORN ? 700 : Math.max(300, RpgAiCardKnowledge.getEquipAtkBonus(c.code)));
            }
        }
        Collections.sort(bonuses, Collections.reverseOrder());
        int sum = 0;
        for (int i = 0; i < Math.min(maxEquips, bonuses.size()); i++) sum += bonuses.get(i);
        return sum;
    }

    private static boolean hasBattleTrapSetOrHand(RpgAiDuelState st, int myAtk, int oppAtk) {
        for (RpgAiDuelState.CardSlot s : st.getSpellTraps(0)) {
            if (isBattleTrapWin(s.code, myAtk, oppAtk)) return true;
        }
        for (RpgAiDuelState.CardSlot h : st.hand[0]) {
            if (h != null && isBattleTrapWin(h.code, myAtk, oppAtk)) return true;
        }
        return false;
    }

    private static boolean isBattleTrapWin(int code, int myAtk, int oppAtk) {
        if (code == RpgAiCardKnowledge.MIRROR_FORCE || code == RpgAiCardKnowledge.WABOKU
                || code == RpgAiCardKnowledge.NEGATE_ATTACK || code == CARD_MAGICAL_HATS) return true;
        if (code == RpgAiCardKnowledge.REINFORCEMENTS || code == RpgAiCardKnowledge.KUNAI_WITH_CHAIN) {
            return myAtk + 500 >= oppAtk;
        }
        if (code == RpgAiCardKnowledge.MIRROR_WALL) return (oppAtk / 2) <= myAtk;
        if (code == RpgAiCardKnowledge.METALMORPH) return myAtk + 300 >= oppAtk;
        return false;
    }

    private static int getStrongestOwnDefWall(RpgAiDuelState st) {
        int best = 0;
        for (RpgAiDuelState.CardSlot m : st.getMonsters(0)) {
            if (m.isDefensePos()) {
                int d = (m.def > 0 || m.statsQueried) ? m.def : st.getCardBaseDef(m.code);
                if (d > best) best = d;
            }
        }
        return best;
    }

    private static int countFaceUpSzone(RpgAiDuelState st, int localPlayer, int code) {
        int cnt = 0;
        for (RpgAiDuelState.CardSlot s : st.getSpellTraps(localPlayer)) {
            if (s.isFaceUp() && s.code == code) cnt++;
        }
        return cnt;
    }

    private static boolean hasMonsterOnField(RpgAiDuelState st, int localPlayer, int code) {
        for (RpgAiDuelState.CardSlot m : st.getMonsters(localPlayer)) {
            if (m.code == code) return true;
        }
        return false;
    }

    private static boolean hasFaceUpMonster(RpgAiDuelState st, int localPlayer, int code) {
        for (RpgAiDuelState.CardSlot m : st.getMonsters(localPlayer)) {
            if (m.isFaceUp() && m.code == code) return true;
        }
        return false;
    }

    private static boolean hasTributeInHand(RpgAiDuelState st) {
        for (RpgAiDuelState.CardSlot c : st.hand[0]) {
            if (c != null && c.isMonster() && st.tributesNeededForLevel(st.getCardLevel(c.code)) > 0) return true;
        }
        return false;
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
            if (code > 0) {
                OcgDuelEngine.newCard(pduel, code, player, player, location, 0, OcgDuelEngine.POS_FACEDOWN_DEFENSE);
            }
        }
    }

    private static void initStateStart(RpgAiDuelState st, int myProto, int duelRule, int lp,
                                       int d0, int e0, int d1, int e1) {
        ByteBuffer b = ByteBuffer.allocate(18).order(ByteOrder.LITTLE_ENDIAN);
        b.put((byte) myProto).put((byte) duelRule)
                .putInt(lp).putInt(lp)
                .putShort((short) d0).putShort((short) e0)
                .putShort((short) d1).putShort((short) e1);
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

    private static void feedQueryZone(long pduel, RpgAiDuelState st, int targetProto,
                                      int location, int flag, boolean maskHidden) {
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
                case MSG_EQUIP: states[p].onEquip(b); break;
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

    private static byte[] computeResponse(int msgType, byte[] body, RpgAiStrategy strategy,
                                          Random random, boolean useFallback) {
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

    private static String cardName(RpgCatalog catalog, int code) {
        if (catalog != null && code > 0) {
            RpgCard c = catalog.findCardOrCanon(code);
            if (c != null) return c.getDisplayName();
        }
        return "#" + code;
    }

    private static String phaseTag(int ph) {
        switch (ph) {
            case 0x01: return "DP";
            case 0x02: return "SP";
            case 0x04: return "M1";
            case 0x08: case 0x10: case 0x20: case 0x40: case 0x80: return "BP";
            case 0x100: return "M2";
            case 0x200: return "EP";
            default: return "PH" + ph;
        }
    }

    private static void deleteDir(File f) {
        if (!f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) for (File c : children) deleteDir(c);
        }
        f.delete();
    }
}
