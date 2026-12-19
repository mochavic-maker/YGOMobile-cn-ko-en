package cn.garymb.ygomobile.rpg;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import cn.garymb.ygomobile.rpg.ai.RpgAiCardKnowledge;
import cn.garymb.ygomobile.rpg.ai.RpgAiDuelClient;
import cn.garymb.ygomobile.rpg.ai.RpgAiDuelState;
import cn.garymb.ygomobile.rpg.ai.RpgAiStrategy;
import cn.garymb.ygomobile.rpg.data.RpgCatalogLoader;
import cn.garymb.ygomobile.rpg.engine.TimelineEngine;
import cn.garymb.ygomobile.rpg.model.OcgRuleSet;
import cn.garymb.ygomobile.rpg.model.RpgCatalog;

public class RpgAiStrategyTest {

    private RpgCatalog catalog;
    private OcgRuleSet noTributeRule;
    private OcgRuleSet tributeRule;

    @Before
    public void setUp() throws Exception {
        File catFile = new File("src/main/assets/rpg/ocg_demo_catalog.json");
        if (!catFile.exists()) {
            catFile = new File("rpg-mode/src/main/assets/rpg/ocg_demo_catalog.json");
        }
        try (FileInputStream fis = new FileInputStream(catFile)) {
            catalog = RpgCatalogLoader.loadFromStream(fis);
        }
        noTributeRule = TimelineEngine.getActiveRuleSet(catalog, "1999-02-04");
        tributeRule = TimelineEngine.getActiveRuleSet(catalog, "1999-08-26");
    }

    private RpgAiDuelState.CardSlot placeMonster(RpgAiDuelState state, int localPlayer, int seq,
                                                 int code, int pos, int atk, int def) {
        RpgAiDuelState.CardSlot s = new RpgAiDuelState.CardSlot();
        s.code = code;
        s.controller = localPlayer;
        s.owner = localPlayer;
        s.location = RpgAiDuelState.LOC_MZONE;
        s.sequence = seq;
        s.position = pos;
        s.atk = atk;
        s.def = def;
        s.type = RpgAiDuelState.TYPE_MONSTER;
        state.enrichFromCatalog(s);
        state.mzone[localPlayer][seq] = s;
        return s;
    }

    private void addHandCard(RpgAiDuelState state, int code) {
        RpgAiDuelState.CardSlot s = new RpgAiDuelState.CardSlot();
        s.code = code;
        s.controller = 0;
        s.owner = 0;
        s.location = RpgAiDuelState.LOC_HAND;
        s.sequence = state.hand[0].size();
        s.position = RpgAiDuelState.POS_FACEUP_ATTACK;
        state.enrichFromCatalog(s);
        state.hand[0].add(s);
    }

    private void addGraveCard(RpgAiDuelState state, int localPlayer, int code) {
        RpgAiDuelState.CardSlot s = new RpgAiDuelState.CardSlot();
        s.code = code;
        s.controller = localPlayer;
        s.owner = localPlayer;
        s.location = RpgAiDuelState.LOC_GRAVE;
        s.sequence = state.grave[localPlayer].size();
        s.position = RpgAiDuelState.POS_FACEUP_ATTACK;
        state.enrichFromCatalog(s);
        state.grave[localPlayer].add(s);
    }

    @Test
    public void darkHoleAlwaysUsedBeforeSummoningAndNeverBlowsUpOwnAdvantage() {
        // Case 1: Empty AI board, opponent has Blue-Eyes (3000), AI has Dark Hole + Dark Magician in hand.
        // AI MUST activate Dark Hole (opcode 5) FIRST, NOT Normal Summon first!
        RpgAiDuelState state = new RpgAiDuelState(catalog, noTributeRule, "1999-03-18");
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.turnPlayer = 0;
        placeMonster(state, 1, 2, RpgAiCardKnowledge.BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        addHandCard(state, RpgAiCardKnowledge.DARK_HOLE);
        addHandCard(state, RpgAiCardKnowledge.DARK_MAGICIAN);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "NO_TRIBUTE_BEAT");
        RpgAiStrategy.IdleCmdPrompt prompt = new RpgAiStrategy.IdleCmdPrompt();
        prompt.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DARK_MAGICIAN, 1, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        prompt.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DARK_HOLE, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        prompt.canBattle = true;
        prompt.canEnd = true;

        int resp1 = strategy.chooseIdleCmd(prompt);
        assertEquals("Should activate Dark Hole before summoning monster!", (0 << 16) + 5, resp1);

        // Case 2: AI ALREADY controls Blue-Eyes (3000) and opponent only has a 1200 ATK monster (or empty board).
        // AI MUST NOT activate Dark Hole and blow up its own Blue-Eyes!
        state.reset();
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.turnPlayer = 0;
        placeMonster(state, 0, 2, RpgAiCardKnowledge.BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        placeMonster(state, 1, 2, 76184692, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 1000);
        addHandCard(state, RpgAiCardKnowledge.DARK_HOLE);

        RpgAiStrategy.IdleCmdPrompt prompt2 = new RpgAiStrategy.IdleCmdPrompt();
        prompt2.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DARK_HOLE, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        prompt2.canBattle = true;
        prompt2.canEnd = true;

        int resp2 = strategy.chooseIdleCmd(prompt2);
        assertEquals("Should enter Battle Phase instead of self-destructing Blue-Eyes with Dark Hole!", 6, resp2);
    }

    @Test
    public void potOfGreedAlwaysRunsFirstAndNoTributeSummonsBlueEyes() {
        RpgAiDuelState state = new RpgAiDuelState(catalog, noTributeRule, "1999-03-18");
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.turnPlayer = 0;
        addHandCard(state, RpgAiCardKnowledge.POT_OF_GREED);
        addHandCard(state, RpgAiCardKnowledge.BLUE_EYES);
        addHandCard(state, 76184692); // Hitotsu-Me Giant 1200

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "NO_TRIBUTE_BEAT");
        RpgAiStrategy.IdleCmdPrompt p1 = new RpgAiStrategy.IdleCmdPrompt();
        p1.summonable.add(new RpgAiStrategy.CmdEntry(76184692, 1, 0, RpgAiDuelState.LOC_HAND, 2, 0, 0, 0));
        p1.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.BLUE_EYES, 1, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        p1.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.POT_OF_GREED, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p1.canBattle = true;
        p1.canEnd = true;

        assertEquals("Pot of Greed should activate first", (0 << 16) + 5, strategy.chooseIdleCmd(p1));

        // After Pot of Greed resolves, AI picks Blue-Eyes (index 1) over Hitotsu-Me Giant (index 0)
        p1.activatable.clear();
        assertEquals("Under 1999-02-04 no-tribute rule, should summon Blue-Eyes", 1 << 16, strategy.chooseIdleCmd(p1));
    }

    @Test
    public void flipMonstersSetFaceDownAndManEaterBugNeverFlipsOnEmptyOpponentBoard() {
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-07-22");
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.turnPlayer = 0;
        addHandCard(state, RpgAiCardKnowledge.MAN_EATER_BUG);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "FLIP_CONTROL");
        RpgAiStrategy.IdleCmdPrompt p1 = new RpgAiStrategy.IdleCmdPrompt();
        p1.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MAN_EATER_BUG, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p1.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MAN_EATER_BUG, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p1.canEnd = true;

        assertEquals("Man-Eater Bug should be Normal Set, not summoned in ATK", (0 << 16) + 3, strategy.chooseIdleCmd(p1));

        // Next turn: Man-Eater Bug is face-down on AI field, opponent has NO monsters -> MUST NOT flip!
        placeMonster(state, 0, 2, RpgAiCardKnowledge.MAN_EATER_BUG, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 450, 600);
        RpgAiStrategy.IdleCmdPrompt p2 = new RpgAiStrategy.IdleCmdPrompt();
        p2.reposable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MAN_EATER_BUG, 1, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        p2.canEnd = true;

        assertEquals("Must NOT flip Man-Eater Bug when opponent has 0 monsters", 7, strategy.chooseIdleCmd(p2));

        // Once opponent summons a monster -> DO flip Man-Eater Bug!
        placeMonster(state, 1, 2, RpgAiCardKnowledge.SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        assertEquals("Should flip Man-Eater Bug when opponent has a monster", (0 << 16) + 2, strategy.chooseIdleCmd(p2));
    }

    @Test
    public void exodiaProtectsUniquePiecesAndSearchesMissingPieces() {
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-11-18");
        state.myProtocolPlayer = 1;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.turnPlayer = 0;
        addHandCard(state, RpgAiCardKnowledge.EXODIA_HEAD);
        addHandCard(state, RpgAiCardKnowledge.EXODIA_RIGHT_ARM);
        addHandCard(state, RpgAiCardKnowledge.SANGAN);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "EXODIA_DRAW");

        // Graceful Charity discard (min=2, max=2): candidates are Head(0), RightArm(1), Sangan(2), Duplicate RightArm(3)
        addHandCard(state, RpgAiCardKnowledge.EXODIA_RIGHT_ARM);
        state.lastSelectHint = 501;
        state.lastActivatingCode = RpgAiCardKnowledge.GRACEFUL_CHARITY;
        ByteBuffer discardBuf = ByteBuffer.allocate(5 + 4 * 8).order(ByteOrder.LITTLE_ENDIAN);
        discardBuf.put((byte) 1).put((byte) 0).put((byte) 2).put((byte) 2).put((byte) 4);
        int[] handCodes = new int[]{
                RpgAiCardKnowledge.EXODIA_HEAD,
                RpgAiCardKnowledge.EXODIA_RIGHT_ARM,
                RpgAiCardKnowledge.SANGAN,
                RpgAiCardKnowledge.EXODIA_RIGHT_ARM
        };
        for (int i = 0; i < 4; i++) {
            discardBuf.putInt(handCodes[i]).put((byte) 1).put((byte) RpgAiDuelState.LOC_HAND).put((byte) i).put((byte) 0);
        }
        discardBuf.flip();
        byte[] discardResp = strategy.chooseSelectCard(discardBuf);
        assertEquals(3, discardResp.length);
        assertEquals(2, discardResp[0]);
        // Must NEVER discard unique Exodia Head (index 0)
        assertNotEquals(0, discardResp[1] & 0xFF);
        assertNotEquals(0, discardResp[2] & 0xFF);

        // Sangan deck search: candidates = Magician of Faith(0), Exodia Left Leg(1 - MISSING!), Exodia Head(2 - already owned)
        state.lastActivatingCode = RpgAiCardKnowledge.SANGAN;
        ByteBuffer searchBuf = ByteBuffer.allocate(5 + 3 * 8).order(ByteOrder.LITTLE_ENDIAN);
        searchBuf.put((byte) 1).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 3);
        int[] deckCodes = new int[]{
                RpgAiCardKnowledge.MAGICIAN_OF_FAITH,
                RpgAiCardKnowledge.EXODIA_LEFT_LEG,
                RpgAiCardKnowledge.EXODIA_HEAD
        };
        for (int i = 0; i < 3; i++) {
            searchBuf.putInt(deckCodes[i]).put((byte) 1).put((byte) RpgAiDuelState.LOC_DECK).put((byte) i).put((byte) 0);
        }
        searchBuf.flip();
        byte[] searchResp = strategy.chooseSelectCard(searchBuf);
        assertEquals("Sangan in Exodia deck must search missing Exodia piece (index 1)", 1, searchResp[1] & 0xFF);
    }

    @Test
    public void battlePhaseNeverSuicidesWeakMonsterIntoStrongerMonster() {
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-08-26");
        state.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        state.turnPlayer = 0;
        placeMonster(state, 0, 2, 76184692, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 1000);
        placeMonster(state, 1, 2, RpgAiCardKnowledge.SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "GOOD_STUFF");
        RpgAiStrategy.BattleCmdPrompt bp = new RpgAiStrategy.BattleCmdPrompt();
        bp.attackable.add(new RpgAiStrategy.CmdEntry(76184692, 1, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        bp.canMain2 = true;
        bp.canEnd = true;

        int resp = strategy.chooseBattleCmd(bp);
        assertTrue("1200 ATK monster must NOT suicide into 2500 ATK Summoned Skull (should go M2 or EP)",
                resp == 2 || resp == 3);
    }

    @Test
    public void solemnJudgmentNegatesRaigekiNotSparksAndWabokuWaitsForBattle() {
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-11-18");
        state.myProtocolPlayer = 1;
        state.turnPlayer = 1; // opponent's turn
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "GOOD_STUFF");

        // Opponent plays Sparks -> Solemn Judgment should PASS (-1)!
        state.currentChain.clear();
        state.currentChain.add(new RpgAiDuelState.ChainLink(RpgAiCardKnowledge.SPARKS, 1, RpgAiDuelState.LOC_SZONE, 0, 0));
        assertEquals(-1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));

        // Opponent plays Raigeki against our Summoned Skull -> Solemn Judgment SHOULD ACTIVATE (0)!
        placeMonster(state, 0, 2, 70781052, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        state.currentChain.clear();
        state.currentChain.add(new RpgAiDuelState.ChainLink(RpgAiCardKnowledge.RAIGEKI, 1, RpgAiDuelState.LOC_SZONE, 0, 0));
        assertEquals(0, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));

        // Opponent in Main Phase 1 (not attacking) -> Waboku should PASS (-1)!
        state.currentChain.clear();
        assertEquals(-1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.WABOKU)));

        // Opponent attacks in Battle Phase -> Waboku SHOULD ACTIVATE (0)!
        state.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        state.lastAttackerLocalCtrl = 1;
        assertEquals(0, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.WABOKU)));
    }

    @Test
    public void doesNotDoubleChainSecondTrapHoleOrDuplicateBattleTrap() {
        RpgAiDuelState state = new RpgAiDuelState(catalog, noTributeRule, "1999-02-04");
        state.myProtocolPlayer = 1;
        state.turnPlayer = 1; // opponent's turn
        state.phase = RpgAiDuelState.PHASE_MAIN1;

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "NO_TRIBUTE_BEAT");

        // Link 1: opponent summons a 1200 ATK monster -> first Trap Hole activates (0)
        state.currentChain.clear();
        assertEquals("First Trap Hole should activate on empty chain",
                0, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TRAP_HOLE)));

        // Link 2: our first Trap Hole is ALREADY on the chain (un-negated) -> second Trap Hole MUST PASS (-1)!
        state.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.TRAP_HOLE, 0, RpgAiDuelState.LOC_SZONE, 0, 0));
        assertEquals("Second Trap Hole must NOT chain onto our own un-negated Trap Hole!",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TRAP_HOLE)));

        // Link 3: if opponent chains Royal Decree to negate our first Trap Hole -> backup Trap Hole IS allowed (resolves before Decree!)
        state.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.ROYAL_DECREE, 1, RpgAiDuelState.LOC_SZONE, 1, 0));
        assertEquals("Backup Trap Hole may chain if opponent tries to negate our Link 1 with Royal Decree",
                0, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TRAP_HOLE)));

        // Battle Phase: never stack Waboku or a 2nd Mirror Force onto our own un-negated Mirror Force!
        state.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        state.lastAttackerLocalCtrl = 1;
        state.currentChain.clear();
        state.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.MIRROR_FORCE, 0, RpgAiDuelState.LOC_SZONE, 0, 0));
        assertEquals("Must NOT chain 2nd Mirror Force onto our own Mirror Force",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MIRROR_FORCE)));
        assertEquals("Must NOT chain Waboku onto our own un-negated Mirror Force",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.WABOKU)));
    }

    @Test
    public void vol1EraCalibrationSummonsMammothGraveyardInAttackAndScalesAcrossEras() {
        final int MAMMOTH_GRAVEYARD = 40374923; // Vol.1 1200 ATK / 800 DEF, Lv3

        RpgAiDuelState vol1State = new RpgAiDuelState(catalog, noTributeRule, "1999-02-04");
        RpgAiDuelState late99State = new RpgAiDuelState(catalog, tributeRule, "1999-12-16");

        // Dynamic era benchmarks should automatically scale as the card pool grows
        assertTrue("Vol.1 estimated face-down DEF should be <= 900, got " + vol1State.eraEstimatedFaceDownDef,
                vol1State.eraEstimatedFaceDownDef <= 900);
        assertEquals("Vol.1 top Lv<=4 ATK should be 1200", 1200, vol1State.eraTopLowerAtk);
        assertTrue("Late-1999 top Lv<=4 ATK (" + late99State.eraTopLowerAtk
                + ") should exceed Vol.1 (" + vol1State.eraTopLowerAtk + ")",
                late99State.eraTopLowerAtk > vol1State.eraTopLowerAtk);
        assertTrue("Late-1999 wall DEF threshold (" + late99State.eraWallDefThreshold
                + ") should exceed Vol.1 (" + vol1State.eraWallDefThreshold + ")",
                late99State.eraWallDefThreshold > vol1State.eraWallDefThreshold);

        RpgAiStrategy strategy = new RpgAiStrategy(vol1State, null, "NO_TRIBUTE_BEAT");

        // Case 1: Empty opponent board on Turn 1 -> MUST Normal Summon Mammoth Graveyard in ATK (0), NOT Set (3)
        vol1State.turnCount = 1;
        vol1State.turnPlayer = 0;
        vol1State.phase = RpgAiDuelState.PHASE_MAIN1;
        addHandCard(vol1State, MAMMOTH_GRAVEYARD);

        RpgAiStrategy.IdleCmdPrompt p = new RpgAiStrategy.IdleCmdPrompt();
        p.summonable.add(new RpgAiStrategy.CmdEntry(MAMMOTH_GRAVEYARD, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p.msetable.add(new RpgAiStrategy.CmdEntry(MAMMOTH_GRAVEYARD, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p.canBattle = true;
        p.canEnd = true;

        assertEquals("Vol.1 Mammoth Graveyard must be Normal Summoned in ATK on empty board",
                0, strategy.chooseIdleCmd(p));

        // Case 2: Board advantage (AI controls Dark Magician 2500) + opponent has a Vol.1 face-down monster -> MUST Summon in ATK
        vol1State.turnCount = 3;
        placeMonster(vol1State, 0, 2, RpgAiCardKnowledge.DARK_MAGICIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 2100);
        placeMonster(vol1State, 1, 2, 0, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 0, 0);
        assertEquals("Vol.1 Mammoth Graveyard must be Normal Summoned in ATK when ahead on board",
                0, strategy.chooseIdleCmd(p));

        // Case 3: Empty AI board vs opponent's Vol.1 face-down monster -> 1200 ATK easily beats Vol.1 Set DEF (~700)
        vol1State.mzone[0][2] = null;
        assertEquals("Vol.1 Mammoth Graveyard must be Normal Summoned in ATK against a Vol.1 face-down",
                0, strategy.chooseIdleCmd(p));

        // Case 4: Battle Phase — Mammoth Graveyard (1200 ATK) should attack a Vol.1 face-down monster
        vol1State.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        placeMonster(vol1State, 0, 2, MAMMOTH_GRAVEYARD, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 800);
        RpgAiStrategy.BattleCmdPrompt bp = new RpgAiStrategy.BattleCmdPrompt();
        bp.attackable.add(new RpgAiStrategy.CmdEntry(MAMMOTH_GRAVEYARD, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        bp.canMain2 = true;
        bp.canEnd = true;
        assertEquals("Vol.1 Mammoth Graveyard (1200 ATK) should attack into a Vol.1 face-down monster",
                (0 << 16) + 1, strategy.chooseBattleCmd(bp));
    }

    @Test
    public void trapHoleHoldsForBossWhenBoardOrHandHandlesLowerSummonAndFiresOnBossOrThreat() {
        final int MAMMOTH_GRAVEYARD = 40374923; // 1200/800 Lv3
        final int GAIA = 6368038;               // 2300/2100 Lv7

        RpgAiDuelState vol1State = new RpgAiDuelState(catalog, noTributeRule, "1999-02-04");
        vol1State.myProtocolPlayer = 1;
        vol1State.turnPlayer = 1;
        vol1State.phase = RpgAiDuelState.PHASE_MAIN1;
        vol1State.lp[0] = 8000;
        RpgAiStrategy strategy = new RpgAiStrategy(vol1State, null, "NO_TRIBUTE_BEAT");

        // Case 1: AI already controls Dark Magician (2500) -> opponent summons Mammoth (1200) -> HOLD Trap Hole (-1)!
        placeMonster(vol1State, 0, 2, RpgAiCardKnowledge.DARK_MAGICIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 2100);
        simulateOppSummon(vol1State, MAMMOTH_GRAVEYARD, 2, 1200, 800);
        assertEquals("Should HOLD Trap Hole against 1200 Mammoth when we already control 2500 Dark Magician",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TRAP_HOLE)));

        // Case 2: AI board empty, healthy LP (8000), holds Dark Magician (2500) in hand -> opponent summons Mammoth (1200) -> HOLD (-1)!
        vol1State.mzone[0][2] = null;
        vol1State.mzone[1][2] = null;
        vol1State.hand[0].clear();
        addHandCard(vol1State, RpgAiCardKnowledge.DARK_MAGICIAN);
        simulateOppSummon(vol1State, MAMMOTH_GRAVEYARD, 2, 1200, 800);
        assertEquals("Should HOLD Trap Hole against 1200 Mammoth when holding 2500 Dark Magician at 8000 LP",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TRAP_HOLE)));

        // Case 3: Opponent summons Gaia (2300) or Dark Magician (2500) -> ALWAYS FIRE Trap Hole (0)!
        vol1State.mzone[1][2] = null;
        placeMonster(vol1State, 0, 2, RpgAiCardKnowledge.DARK_MAGICIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 2100);
        simulateOppSummon(vol1State, GAIA, 2, 2300, 2100);
        assertEquals("Should FIRE Trap Hole immediately on boss Gaia (2300)",
                0, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TRAP_HOLE)));

        // Case 4: AI board empty & NO stronger monster in hand -> opponent summons Mammoth (1200) -> FIRE (0)!
        vol1State.mzone[0][2] = null;
        vol1State.mzone[1][2] = null;
        vol1State.hand[0].clear();
        addHandCard(vol1State, 9159938); // 800 ATK monster
        simulateOppSummon(vol1State, MAMMOTH_GRAVEYARD, 2, 1200, 800);
        assertEquals("Should FIRE Trap Hole on 1200 Mammoth when we have no stronger field/hand answer",
                0, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TRAP_HOLE)));

        // Case 5: AI holds Dark Magician in hand, but LP is low (2500) -> opponent summons Mammoth (1200) -> FIRE (0)!
        vol1State.mzone[1][2] = null;
        vol1State.hand[0].clear();
        addHandCard(vol1State, RpgAiCardKnowledge.DARK_MAGICIAN);
        vol1State.lp[0] = 2500;
        simulateOppSummon(vol1State, MAMMOTH_GRAVEYARD, 2, 1200, 800);
        assertEquals("Should FIRE Trap Hole on 1200 Mammoth when LP is low (2500)",
                0, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TRAP_HOLE)));

        // Case 6: Late-1999 Tribute Era — HOLD Trap Hole on Sangan (1000) to avoid free search, FIRE on Cannon Soldier (1400)!
        RpgAiDuelState lateState = new RpgAiDuelState(catalog, tributeRule, "1999-11-18");
        lateState.myProtocolPlayer = 1;
        lateState.turnPlayer = 1;
        lateState.phase = RpgAiDuelState.PHASE_MAIN1;
        lateState.lp[0] = 8000;
        RpgAiStrategy lateStrategy = new RpgAiStrategy(lateState, null, "GOOD_STUFF");

        simulateOppSummon(lateState, RpgAiCardKnowledge.SANGAN, 2, 1000, 600);
        assertEquals("Should HOLD Trap Hole on Sangan at healthy LP to avoid triggering opponent's search",
                -1, lateStrategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TRAP_HOLE)));

        lateState.mzone[1][2] = null;
        placeMonster(lateState, 0, 2, RpgAiCardKnowledge.BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        simulateOppSummon(lateState, RpgAiCardKnowledge.CANNON_SOLDIER, 2, 1400, 1300);
        assertEquals("Should ALWAYS FIRE Trap Hole on Cannon Soldier even when controlling Blue-Eyes",
                0, lateStrategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TRAP_HOLE)));
    }

    @Test
    public void removalDisciplineHoldsFissureAndDarkHoleWhenMonsterCanBeatOver() {
        final int MAMMOTH = 40374923; // 1200/800
        final int GAIA = 6368038;     // 2300/2100

        // Case 1: Vol.1 — Opponent has ONLY 1200 Mammoth, AI holds Dark Magician (2500) + Fissure + Dark Hole.
        // AI MUST summon Dark Magician and beat over Mammoth in battle instead of wasting Fissure or Dark Hole!
        RpgAiDuelState state = new RpgAiDuelState(catalog, noTributeRule, "1999-02-04");
        state.turnCount = 3;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[1] = 8000;
        placeMonster(state, 1, 2, MAMMOTH, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 800);
        addHandCard(state, RpgAiCardKnowledge.DARK_MAGICIAN);
        addHandCard(state, RpgAiCardKnowledge.FISSURE);
        addHandCard(state, RpgAiCardKnowledge.DARK_HOLE);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "NO_TRIBUTE_BEAT");
        RpgAiStrategy.IdleCmdPrompt p1 = new RpgAiStrategy.IdleCmdPrompt();
        p1.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DARK_MAGICIAN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p1.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.FISSURE, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        p1.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DARK_HOLE, 0, 0, RpgAiDuelState.LOC_HAND, 2, 0, 0, 1));
        p1.canBattle = true;
        p1.canEnd = true;

        assertEquals("Should summon Dark Magician (0) instead of wasting Fissure/Dark Hole on 1200 Mammoth",
                0, strategy.chooseIdleCmd(p1));

        // Case 2: Opponent has Dark Magician (2500) + Mammoth (1200); AI has Gaia (2300) on field + Fissure.
        // Fissure destroys the LOWEST-ATK face-up monster (1200 Mammoth), which Gaia already beats!
        // AI should enter Battle Phase (6) first to kill Mammoth, then fire Fissure in Main 2 on isolated Dark Magician!
        state.reset();
        state.turnCount = 5;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(state, 0, 2, GAIA, RpgAiDuelState.POS_FACEUP_ATTACK, 2300, 2100);
        placeMonster(state, 1, 1, RpgAiCardKnowledge.DARK_MAGICIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 2100);
        placeMonster(state, 1, 2, MAMMOTH, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 800);
        addHandCard(state, RpgAiCardKnowledge.FISSURE);

        RpgAiStrategy.IdleCmdPrompt p2 = new RpgAiStrategy.IdleCmdPrompt();
        p2.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.FISSURE, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p2.canBattle = true;
        p2.canEnd = true;
        assertEquals("Should enter Battle Phase (6) to run over Mammoth instead of wasting Fissure on it",
                6, strategy.chooseIdleCmd(p2));

        // After Gaia destroys Mammoth in battle -> Main 2, only Dark Magician (2500) remains -> NOW fire Fissure!
        state.mzone[1][2] = null;
        state.phase = RpgAiDuelState.PHASE_MAIN2;
        p2.canBattle = false;
        assertEquals("In Main 2 with isolated Dark Magician (2500), MUST fire Fissure!",
                (0 << 16) + 5, strategy.chooseIdleCmd(p2));

        // Case 3: Immediate lethal — opponent has 1200 Mammoth and 2500 LP, AI has Dark Magician + Fissure -> fire Fissure for game!
        state.reset();
        state.turnCount = 7;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[1] = 2500;
        placeMonster(state, 1, 2, MAMMOTH, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 800);
        addHandCard(state, RpgAiCardKnowledge.DARK_MAGICIAN);
        addHandCard(state, RpgAiCardKnowledge.FISSURE);
        RpgAiStrategy.IdleCmdPrompt p3 = new RpgAiStrategy.IdleCmdPrompt();
        p3.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DARK_MAGICIAN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p3.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.FISSURE, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        p3.canBattle = true;
        p3.canEnd = true;
        assertEquals("Should fire Fissure when clearing sole blocker secures immediate lethal!",
                (0 << 16) + 5, strategy.chooseIdleCmd(p3));
    }

    @Test
    public void trapHoleBaitingSummonsLowerBeaterBeforeBossAgainstSetBackrow() {
        final int MAMMOTH = 40374923; // 1200/800
        final int GAIA = 6368038;     // 2300/2100

        RpgAiDuelState state = new RpgAiDuelState(catalog, noTributeRule, "1999-02-04");
        state.turnCount = 3;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;
        state.lp[1] = 8000;
        addHandCard(state, RpgAiCardKnowledge.DARK_MAGICIAN);
        addHandCard(state, MAMMOTH);
        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "NO_TRIBUTE_BEAT");

        RpgAiStrategy.IdleCmdPrompt p = new RpgAiStrategy.IdleCmdPrompt();
        p.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DARK_MAGICIAN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p.summonable.add(new RpgAiStrategy.CmdEntry(MAMMOTH, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        p.canBattle = true;
        p.canEnd = true;

        // Case 1: Opponent has NO set backrow -> summon Dark Magician (index 0) directly!
        assertEquals("With 0 opponent backrow, summon Dark Magician directly",
                0 << 16, strategy.chooseIdleCmd(p));

        // Case 2: Opponent has 1 face-down backrow (potential Trap Hole!) -> summon Mammoth (index 1) FIRST to bait!
        placeSetBackrow(state, 1, 2);
        assertEquals("Against opponent's face-down backrow, summon 1200 Mammoth (index 1) first to bait Trap Hole!",
                1 << 16, strategy.chooseIdleCmd(p));

        // Case 3: Opponent ALSO has face-up Gaia (2300) -> 1200 bait can't handle Gaia -> summon Dark Magician (index 0)!
        placeMonster(state, 1, 2, GAIA, RpgAiDuelState.POS_FACEUP_ATTACK, 2300, 2100);
        assertEquals("When opponent controls face-up 2300 Gaia, summon Dark Magician (index 0) instead of weak bait",
                0 << 16, strategy.chooseIdleCmd(p));
    }

    @Test
    public void equipSpellDisciplineAndBluffSettingFollows1999Metagame() {
        final int MAMMOTH = 40374923; // 1200/800

        RpgAiDuelState state = new RpgAiDuelState(catalog, noTributeRule, "1999-02-04");
        state.turnCount = 3;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;
        state.lp[1] = 8000;
        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "NO_TRIBUTE_BEAT");

        // Equip discipline: Dark Magician (2500) on field vs opponent's 1200 Mammoth + Book of Secret Arts (+300) in hand.
        // Already beats Mammoth without equip -> DO NOT risk 2-for-1! Enter Battle Phase (6) instead!
        placeMonster(state, 0, 2, RpgAiCardKnowledge.DARK_MAGICIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 2100);
        placeMonster(state, 1, 2, MAMMOTH, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 800);
        addHandCard(state, RpgAiCardKnowledge.BOOK_OF_SECRET_ARTS);

        RpgAiStrategy.IdleCmdPrompt p1 = new RpgAiStrategy.IdleCmdPrompt();
        p1.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.BOOK_OF_SECRET_ARTS, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p1.canBattle = true;
        p1.canEnd = true;
        assertEquals("Should NOT equip Book of Secret Arts when Dark Magician already beats 1200 Mammoth",
                6, strategy.chooseIdleCmd(p1));

        // Now opponent has Dark Magician (2500) -> tie! Book of Secret Arts flips 2500 vs 2500 into 2800 win -> EQUIP!
        placeMonster(state, 1, 2, RpgAiCardKnowledge.DARK_MAGICIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 2100);
        assertEquals("Should equip Book of Secret Arts to break 2500 vs 2500 tie!",
                (0 << 16) + 5, strategy.chooseIdleCmd(p1));

        // Bluff Setting: Turn 1, 0 backrow, no real Traps, holding Dark Hole (core spell) + Power of Kaishin (dead equip).
        // MUST bluff-set Power of Kaishin (index 1, +4) to threaten Trap Hole, NEVER Dark Hole!
        state.reset();
        state.turnCount = 1;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        addHandCard(state, RpgAiCardKnowledge.DARK_HOLE);
        addHandCard(state, RpgAiCardKnowledge.POWER_OF_KAISHIN);
        RpgAiStrategy.IdleCmdPrompt pBluff = new RpgAiStrategy.IdleCmdPrompt();
        pBluff.ssetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DARK_HOLE, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pBluff.ssetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.POWER_OF_KAISHIN, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        pBluff.canBattle = false;
        pBluff.canEnd = true;
        assertEquals("Should bluff-set dead Power of Kaishin (index 1) to fake Trap Hole, never Dark Hole",
                (1 << 16) + 4, strategy.chooseIdleCmd(pBluff));

        // Once AI already has 1 set backrow -> do NOT set a 2nd bluff!
        placeSetBackrow(state, 0, 2);
        assertEquals("Should NOT set a 2nd bluff spell when already holding 1 face-down backrow",
                7, strategy.chooseIdleCmd(pBluff));
    }

    @Test
    public void postVol1HistoricalCardsFollow1999MetagameLogic() {
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-12-16");
        state.myProtocolPlayer = 1;
        state.turnPlayer = 1;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;
        state.lp[1] = 8000;
        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "GOOD_STUFF");

        // 1) Kunai with Chain (1999-07-08 DM2): PASS in Main 1, ACTIVATE on opponent's Battle Phase attack!
        assertEquals("Kunai with Chain should NOT waste itself in Main Phase 1",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.KUNAI_WITH_CHAIN)));
        state.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        state.lastAttackerLocalCtrl = 1;
        assertEquals("Kunai with Chain SHOULD activate when opponent attacks in Battle Phase",
                0, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.KUNAI_WITH_CHAIN)));

        // 2) Just Desserts (Booster 5): hold at 1 monster (500 dmg) when non-lethal, fire at 2+ monsters (1000+ dmg)!
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(state, 1, 2, RpgAiCardKnowledge.SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        assertEquals("Just Desserts should hold against a single opponent monster when non-lethal",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.JUST_DESSERTS)));
        placeMonster(state, 1, 1, 76184692, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 1000);
        assertEquals("Just Desserts should fire against 2+ opponent monsters (1000+ burn)",
                0, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.JUST_DESSERTS)));

        // 3) Horn of Heaven (Vol.6): do NOT tribute Blue-Eyes (3000) for a 1200 monster, DO tribute Sangan for Summoned Skull!
        state.mzone[1][1] = null;
        state.mzone[1][2] = null;
        placeMonster(state, 0, 2, RpgAiCardKnowledge.BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        simulateOppSummon(state, 76184692, 2, 1200, 1000);
        assertEquals("Horn of Heaven must NOT tribute Blue-Eyes to negate a 1200 monster",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.HORN_OF_HEAVEN)));
        placeMonster(state, 0, 1, RpgAiCardKnowledge.SANGAN, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1000, 600);
        simulateOppSummon(state, RpgAiCardKnowledge.SUMMONED_SKULL, 2, 2500, 1200);
        assertEquals("Horn of Heaven SHOULD tribute Sangan to negate Summoned Skull",
                0, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.HORN_OF_HEAVEN)));

        // 4) EX Kaiba Combo: Lord of D. + Flute of Summoning Dragon + Blue-Eyes -> summon Lord of D. first, then Flute!
        state.reset();
        state.turnCount = 3;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        addHandCard(state, RpgAiCardKnowledge.LORD_OF_D);
        addHandCard(state, RpgAiCardKnowledge.FLUTE_OF_SUMMONING_DRAGON);
        addHandCard(state, RpgAiCardKnowledge.BLUE_EYES);
        addHandCard(state, 76184692); // 1200 beater
        RpgAiStrategy.IdleCmdPrompt pKaiba = new RpgAiStrategy.IdleCmdPrompt();
        pKaiba.summonable.add(new RpgAiStrategy.CmdEntry(76184692, 0, 0, RpgAiDuelState.LOC_HAND, 3, 0, 0, 0));
        pKaiba.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.LORD_OF_D, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 1));
        pKaiba.canBattle = true;
        pKaiba.canEnd = true;
        assertEquals("Should prioritize summoning Lord of D. (index 1) when holding Flute + Blue-Eyes!",
                1 << 16, strategy.chooseIdleCmd(pKaiba));
    }

    @Test
    public void millMorphingArchetypeUsesHealFor1999LpRuleAndPrioritizesMillFlips() {
        List<Integer> millDeck = Arrays.asList(
                RpgAiCardKnowledge.NEEDLE_WORM, RpgAiCardKnowledge.NEEDLE_WORM,
                RpgAiCardKnowledge.MORPHING_JAR, RpgAiCardKnowledge.MORPHING_JAR,
                RpgAiCardKnowledge.DIAN_KETO);
        assertEquals("MILL_MORPHING", RpgAiStrategy.inferStyleFromDeck(millDeck, Collections.emptyList(), tributeRule));

        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-12-16");
        state.turnCount = 1;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;
        state.lp[1] = 8000;
        addHandCard(state, RpgAiCardKnowledge.DIAN_KETO);
        addHandCard(state, RpgAiCardKnowledge.NEEDLE_WORM);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "MILL_MORPHING");
        assertTrue("MILL_MORPHING should prefer going first", strategy.chooseGoFirst());

        // Set Needle Worm first
        RpgAiStrategy.IdleCmdPrompt p1 = new RpgAiStrategy.IdleCmdPrompt();
        p1.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.NEEDLE_WORM, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        p1.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.NEEDLE_WORM, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        p1.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DIAN_KETO, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p1.canEnd = true;
        assertEquals("MILL_MORPHING should Normal Set Needle Worm", (0 << 16) + 3, strategy.chooseIdleCmd(p1));

        // After setting monster, cast Dian Keto even at 8000 LP to lock in 1999 deck-out LP lead!
        p1.summonable.clear();
        p1.msetable.clear();
        assertEquals("MILL_MORPHING should cast Dian Keto even at 8000 LP for 1999 LP-compare rule",
                (0 << 16) + 5, strategy.chooseIdleCmd(p1));
    }

    @Test
    public void everyAiOpponentHasBundledAvatarAsset() {
        File avatarDir = new File("src/main/assets/rpg/avatars");
        if (!avatarDir.exists()) {
            avatarDir = new File("rpg-mode/src/main/assets/rpg/avatars");
        }
        assertTrue("Expected rpg/avatars asset directory to exist", avatarDir.exists() && avatarDir.isDirectory());
        for (cn.garymb.ygomobile.rpg.model.AiOpponent opp : cn.garymb.ygomobile.rpg.engine.AiDeckGenerator.getDemoOpponents()) {
            File avatarFile = new File(avatarDir, opp.id + ".webp");
            assertTrue("Missing Yu-Gi-Oh! avatar asset for AI opponent '" + opp.id
                    + "' (" + opp.name + "): expected " + avatarFile.getPath(),
                    avatarFile.exists() && avatarFile.length() > 1024);
        }
    }

    @Test
    public void suppressedMonsterSetsFaceDownAndRepositionsToDefenseAgainstStrongerAttacker() {
        final int CELTIC_GUARDIAN = 91152256; // 1400/1200 Lv4 (Vol.2)
        final int GAIA = 6368038;             // 2300/2100 Lv7
        final int MAMMOTH = 40374923;         // 1200/800 Lv3

        // Exact Vol.2 Kaiba scenario: Opponent controls lone Blue-Eyes (3000/2500).
        // AI has an existing ATK-position Celtic Guardian (1400/1200) on field and a second
        // Celtic Guardian in hand, with no removal and no battle traps.
        RpgAiDuelState state = new RpgAiDuelState(catalog, noTributeRule, "1999-03-27");
        state.turnCount = 4;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;
        state.lp[1] = 8000;
        placeMonster(state, 1, 2, RpgAiCardKnowledge.BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        placeMonster(state, 0, 2, CELTIC_GUARDIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 1400, 1200);
        addHandCard(state, CELTIC_GUARDIAN);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "NO_TRIBUTE_BEAT");

        // 1) Second Celtic Guardian in hand MUST be Set face-down (opcode 3), NOT Attack-Summoned (opcode 0)
        RpgAiStrategy.IdleCmdPrompt p1 = new RpgAiStrategy.IdleCmdPrompt();
        p1.summonable.add(new RpgAiStrategy.CmdEntry(CELTIC_GUARDIAN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p1.msetable.add(new RpgAiStrategy.CmdEntry(CELTIC_GUARDIAN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p1.reposable.add(new RpgAiStrategy.CmdEntry(CELTIC_GUARDIAN, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        p1.canBattle = true;
        p1.canEnd = true;
        assertEquals("Suppressed Celtic Guardian in hand must be Normal Set face-down vs Blue-Eyes",
                (0 << 16) + 3, strategy.chooseIdleCmd(p1));

        // 2) After Setting the hand Celtic Guardian, existing ATK Celtic Guardian MUST switch to DEF (opcode 2)
        state.hand[0].clear();
        placeMonster(state, 0, 1, CELTIC_GUARDIAN, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1400, 1200);
        RpgAiStrategy.IdleCmdPrompt p2 = new RpgAiStrategy.IdleCmdPrompt();
        p2.reposable.add(new RpgAiStrategy.CmdEntry(CELTIC_GUARDIAN, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        p2.canBattle = true;
        p2.canEnd = true;
        assertEquals("Existing ATK Celtic Guardian (1400/1200) must reposition to DEF vs Blue-Eyes (3000)",
                (0 << 16) + 2, strategy.chooseIdleCmd(p2));

        // 3) Once switched to DEF, AI ends Main Phase directly (7) instead of entering empty Battle Phase
        state.mzone[0][2].position = RpgAiDuelState.POS_FACEUP_DEFENSE;
        RpgAiStrategy.IdleCmdPrompt p3 = new RpgAiStrategy.IdleCmdPrompt();
        p3.canBattle = true;
        p3.canEnd = true;
        assertEquals("After switching to DEF with no profitable attacks, end turn directly",
                7, strategy.chooseIdleCmd(p3));

        // Positive control A: AI controls Blue-Eyes (3000) vs opponent's Gaia (2300) in Main 1 ->
        // Blue-Eyes clears Gaia, so AI SHOULD Attack-Summon Celtic Guardian (0) to push direct damage!
        state.reset();
        state.turnCount = 5;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(state, 0, 2, RpgAiCardKnowledge.BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        placeMonster(state, 1, 2, GAIA, RpgAiDuelState.POS_FACEUP_ATTACK, 2300, 2100);
        addHandCard(state, CELTIC_GUARDIAN);
        RpgAiStrategy.IdleCmdPrompt pFollowUp = new RpgAiStrategy.IdleCmdPrompt();
        pFollowUp.summonable.add(new RpgAiStrategy.CmdEntry(CELTIC_GUARDIAN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pFollowUp.msetable.add(new RpgAiStrategy.CmdEntry(CELTIC_GUARDIAN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pFollowUp.canBattle = true;
        pFollowUp.canEnd = true;
        assertEquals("When AI already controls 3000 Blue-Eyes over 2300 Gaia, Attack-Summon Celtic Guardian to follow up",
                0 << 16, strategy.chooseIdleCmd(pFollowUp));

        // Positive control B: AI has Summoned Skull (2500) + Set Reinforcements (+500 -> 3000 >= 3000)
        // vs opponent's Blue-Eyes (3000) -> keep Summoned Skull in ATK to spring Reinforcements!
        state.reset();
        state.turnCount = 6;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(state, 0, 2, RpgAiCardKnowledge.SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        placeSetBackrow(state, 0, 2, RpgAiCardKnowledge.REINFORCEMENTS);
        placeMonster(state, 1, 2, RpgAiCardKnowledge.BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        RpgAiStrategy.IdleCmdPrompt pTrick = new RpgAiStrategy.IdleCmdPrompt();
        pTrick.reposable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SUMMONED_SKULL, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        pTrick.canBattle = true;
        pTrick.canEnd = true;
        assertEquals("With set Reinforcements capable of matching Blue-Eyes, keep Summoned Skull in ATK",
                7, strategy.chooseIdleCmd(pTrick));

        // Positive control C: Opponent has Blue-Eyes (3000) AND 1200 Mammoth in Main 1 ->
        // Celtic Guardian (1400) can profitably kill Mammoth, so enter Battle Phase (6) instead of switching to DEF!
        state.reset();
        state.turnCount = 6;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(state, 0, 2, CELTIC_GUARDIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 1400, 1200);
        placeMonster(state, 1, 2, RpgAiCardKnowledge.BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        placeMonster(state, 1, 1, MAMMOTH, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 800);
        RpgAiStrategy.IdleCmdPrompt pTarget = new RpgAiStrategy.IdleCmdPrompt();
        pTarget.reposable.add(new RpgAiStrategy.CmdEntry(CELTIC_GUARDIAN, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        pTarget.canBattle = true;
        pTarget.canEnd = true;
        assertEquals("With a weaker 1200 Mammoth target in Main 1, enter Battle Phase instead of switching to DEF",
                6, strategy.chooseIdleCmd(pTarget));
    }

    private void placeSetBackrow(RpgAiDuelState state, int localPlayer, int seq) {
        placeSetBackrow(state, localPlayer, seq, 0);
    }

    private void placeSetBackrow(RpgAiDuelState state, int localPlayer, int seq, int code) {
        RpgAiDuelState.CardSlot s = new RpgAiDuelState.CardSlot();
        s.code = code;
        s.controller = localPlayer;
        s.owner = localPlayer;
        s.location = RpgAiDuelState.LOC_SZONE;
        s.sequence = seq;
        s.position = RpgAiDuelState.POS_FACEDOWN_DEFENSE;
        state.szone[localPlayer][seq] = s;
    }

    private void simulateOppSummon(RpgAiDuelState state, int code, int seq, int atk, int def) {
        placeMonster(state, 1, seq, code, RpgAiDuelState.POS_FACEUP_ATTACK, atk, def);
        ByteBuffer b = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(code)
                .put((byte) state.protoPlayer(1))
                .put((byte) RpgAiDuelState.LOC_MZONE)
                .put((byte) seq)
                .put((byte) RpgAiDuelState.POS_FACEUP_ATTACK);
        b.flip();
        state.onSummoning(b, true);
    }

    private ByteBuffer buildSingleChainPrompt(int trapCode) {
        ByteBuffer b = ByteBuffer.allocate(11 + 14).order(ByteOrder.LITTLE_ENDIAN);
        b.put((byte) 1).put((byte) 1).put((byte) 0).putInt(0).putInt(0);
        b.put((byte) 0).put((byte) 0).putInt(trapCode)
                .put((byte) 1).put((byte) RpgAiDuelState.LOC_SZONE).put((byte) 0).put((byte) 0)
                .putInt(0);
        b.flip();
        return b;
    }

    @Test
    public void allAiOpponentDeckStylesHaveDedicatedStrategySupport() {
        List<cn.garymb.ygomobile.rpg.model.AiOpponent> opponents =
                cn.garymb.ygomobile.rpg.engine.AiDeckGenerator.getDemoOpponents();
        assertTrue("Expected built-in AI opponents", !opponents.isEmpty());
        for (cn.garymb.ygomobile.rpg.model.AiOpponent opp : opponents) {
            assertTrue("Opponent " + opp.id + " must define at least one EraDeckProfile",
                    opp.deckEvolutions != null && !opp.deckEvolutions.isEmpty());
            for (cn.garymb.ygomobile.rpg.model.AiOpponent.EraDeckProfile prof : opp.deckEvolutions) {
                assertTrue(
                        "AI opponent '" + opp.id + "' era deck '" + prof.deckName
                                + "' uses unregistered fillStyle='" + prof.fillStyle
                                + "'. Register its key cards in RpgAiCardKnowledge, add dedicated"
                                + " tactics in RpgAiStrategy, and add it to RpgAiStrategy.SUPPORTED_STYLES!",
                        RpgAiStrategy.SUPPORTED_STYLES.contains(prof.fillStyle)
                );
            }
        }
    }

    @Test
    public void inferStyleFromDeckClassifiesCustomPlayerDecksAccurately() {
        List<Integer> exodia = Arrays.asList(
                RpgAiCardKnowledge.EXODIA_HEAD, RpgAiCardKnowledge.EXODIA_LEFT_ARM,
                RpgAiCardKnowledge.EXODIA_RIGHT_ARM, RpgAiCardKnowledge.EXODIA_LEFT_LEG,
                RpgAiCardKnowledge.EXODIA_RIGHT_LEG, RpgAiCardKnowledge.POT_OF_GREED);
        assertEquals("EXODIA_DRAW", RpgAiStrategy.inferStyleFromDeck(exodia, Collections.emptyList(), tributeRule));

        List<Integer> virus = Arrays.asList(RpgAiCardKnowledge.CRUSH_CARD_VIRUS, RpgAiCardKnowledge.SANGAN);
        assertEquals("DARK_VIRUS", RpgAiStrategy.inferStyleFromDeck(virus, Collections.emptyList(), tributeRule));

        List<Integer> fusion = Arrays.asList(RpgAiCardKnowledge.CYBER_STEIN, RpgAiCardKnowledge.POLYMERIZATION);
        assertEquals("FUSION_COMBO", RpgAiStrategy.inferStyleFromDeck(
                fusion, Collections.singletonList(RpgAiCardKnowledge.BLUE_EYES_ULTIMATE), tributeRule));

        List<Integer> burn = Arrays.asList(RpgAiCardKnowledge.CANNON_SOLDIER, RpgAiCardKnowledge.OOKAZI);
        assertEquals("BURN_WALL", RpgAiStrategy.inferStyleFromDeck(burn, Collections.emptyList(), tributeRule));

        List<Integer> beat = Arrays.asList(RpgAiCardKnowledge.BLUE_EYES, RpgAiCardKnowledge.DARK_MAGICIAN);
        assertEquals("NO_TRIBUTE_BEAT", RpgAiStrategy.inferStyleFromDeck(beat, Collections.emptyList(), noTributeRule));
        assertEquals("GOOD_STUFF", RpgAiStrategy.inferStyleFromDeck(beat, Collections.emptyList(), tributeRule));
    }

    @Test
    public void endToEndTcpProtocolHandshakeAndIdleDecisionRoundTrip() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            int port = server.getLocalPort();
            List<Integer> main = Arrays.asList(RpgAiCardKnowledge.BLUE_EYES, RpgAiCardKnowledge.DARK_HOLE);
            RpgAiDuelClient client = new RpgAiDuelClient(
                    "127.0.0.1", port, 0x1360, null, "NO_TRIBUTE_BEAT",
                    main, Collections.emptyList(), Collections.emptyList(),
                    catalog, noTributeRule, "1999-03-18", 0L);
            client.start();

            try (Socket accepted = server.accept()) {
                accepted.setSoTimeout(3000);
                InputStream in = accepted.getInputStream();
                OutputStream out = accepted.getOutputStream();

                // 1. Expect CTOS_PLAYER_INFO & CTOS_JOIN_GAME
                byte[] p1 = readPacket(in);
                assertEquals(RpgAiDuelClient.CTOS_PLAYER_INFO, p1[0] & 0xFF);
                byte[] p2 = readPacket(in);
                assertEquals(RpgAiDuelClient.CTOS_JOIN_GAME, p2[0] & 0xFF);

                // 2. Send STOC_JOIN_GAME -> expect CTOS_UPDATE_DECK & CTOS_HS_READY
                sendPacket(out, RpgAiDuelClient.STOC_JOIN_GAME, new byte[20]);
                byte[] p3 = readPacket(in);
                assertEquals(RpgAiDuelClient.CTOS_UPDATE_DECK, p3[0] & 0xFF);
                byte[] p4 = readPacket(in);
                assertEquals(RpgAiDuelClient.CTOS_HS_READY, p4[0] & 0xFF);

                // 3. Send STOC_SELECT_HAND -> expect CTOS_HAND_RESULT in 1..3
                sendPacket(out, RpgAiDuelClient.STOC_SELECT_HAND, new byte[0]);
                byte[] p5 = readPacket(in);
                assertEquals(RpgAiDuelClient.CTOS_HAND_RESULT, p5[0] & 0xFF);
                int handChoice = p5[1] & 0xFF;
                assertTrue(handChoice >= 1 && handChoice <= 3);

                // 4. Send STOC_SELECT_TP -> expect CTOS_TP_RESULT (NO_TRIBUTE_BEAT prefers going 2nd = 0)
                sendPacket(out, RpgAiDuelClient.STOC_SELECT_TP, new byte[0]);
                byte[] p6 = readPacket(in);
                assertEquals(RpgAiDuelClient.CTOS_TP_RESULT, p6[0] & 0xFF);
                assertEquals(0, p6[1] & 0xFF);

                // 5. Send MSG_START (AI is player 1) + MSG_SELECT_IDLECMD (summon Blue-Eyes)
                ByteBuffer startMsg = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN);
                startMsg.put((byte) 4).put((byte) 1).put((byte) 1)
                        .putInt(8000).putInt(8000)
                        .putShort((short) 40).putShort((short) 0)
                        .putShort((short) 40).putShort((short) 0);
                sendPacket(out, RpgAiDuelClient.STOC_GAME_MSG, startMsg.array());

                ByteBuffer idleMsg = ByteBuffer.allocate(1 + 1 + 1 + 7 + 4 + 1 + 3).order(ByteOrder.LITTLE_ENDIAN);
                idleMsg.put((byte) 11) // MSG_SELECT_IDLECMD
                        .put((byte) 1) // selecting player
                        .put((byte) 1) // summonable count = 1
                        .putInt(RpgAiCardKnowledge.BLUE_EYES).put((byte) 1).put((byte) RpgAiDuelState.LOC_HAND).put((byte) 0)
                        .put((byte) 0).put((byte) 0).put((byte) 0).put((byte) 0) // sp, repos, mset, sset
                        .put((byte) 0) // activatable
                        .put((byte) 1).put((byte) 1).put((byte) 0); // canBattle, canEnd, canShuffle
                sendPacket(out, RpgAiDuelClient.STOC_GAME_MSG, idleMsg.array());

                byte[] respPkt = readPacket(in);
                assertEquals(RpgAiDuelClient.CTOS_RESPONSE, respPkt[0] & 0xFF);
                int respInt = ByteBuffer.wrap(respPkt, 1, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
                assertEquals("AI should Normal Summon Blue-Eyes (index 0 << 16)", 0, respInt);

                sendPacket(out, RpgAiDuelClient.STOC_DUEL_END, new byte[0]);
            } finally {
                client.stop();
            }
        }
    }

    @Test
    public void monsterRebornedOpponentBlueEyesIsNeverTributedForCurseOfDragon() {
        final int CURSE_OF_DRAGON = 28279543; // Lv5, 2000/1500
        final int CELTIC_GUARDIAN = 91152256; // Lv4, 1400/1200

        // Case 1: 1999-05-27 Expert Rule — AI revives OPPONENT's Blue-Eyes (3000 ATK) from opponent's
        // Graveyard via Monster Reborn. owner == 1, controller == 0, but control is PERMANENT.
        // AI holds Curse of Dragon (2000 ATK) in hand. AI MUST NOT tribute Blue-Eyes for Curse of Dragon!
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-05-27");
        state.myProtocolPlayer = 1; // local 0 = proto 1 (AI), local 1 = proto 0 (Opponent)
        state.turnPlayer = 0;
        state.turnCount = 4;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;
        state.lp[1] = 8000;

        // Simulate MSG_MOVE: opponent's Blue-Eyes moves from opp LOC_GRAVE (proto 0) -> AI LOC_MZONE (proto 1)
        ByteBuffer rebornMove = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
        rebornMove.putInt(RpgAiCardKnowledge.BLUE_EYES)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 0).put((byte) 0)
                .put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2)
                .put((byte) RpgAiDuelState.POS_FACEUP_ATTACK)
                .putInt(0);
        rebornMove.flip();
        state.onMove(rebornMove);

        assertNotNull("Revived Blue-Eyes should be on AI mzone[2]", state.mzone[0][2]);
        assertEquals("Owner remains opponent (local 1)", 1, state.mzone[0][2].owner);
        assertEquals("Catalog ATK should be populated even before MSG_UPDATE_DATA", 3000, state.mzone[0][2].atk);
        assertFalse("Monster Reborn revival is permanent, NOT temporarily stolen",
                state.mzone[0][2].isStolenFromOpponent());
        assertFalse("hasStolenMonsterOnMyField must be false for Monster Reborn",
                state.hasStolenMonsterOnMyField());

        addHandCard(state, CURSE_OF_DRAGON);
        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt prompt = new RpgAiStrategy.IdleCmdPrompt();
        prompt.summonable.add(new RpgAiStrategy.CmdEntry(
                CURSE_OF_DRAGON, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        prompt.canBattle = true;
        prompt.canEnd = true;

        int resp = strategy.chooseIdleCmd(prompt);
        assertEquals("AI must NOT tribute Monster-Reborned Blue-Eyes for weaker Curse of Dragon; enter Battle Phase instead",
                6, resp);

        // Case 2: If AI controls BOTH Monster-Reborned Blue-Eyes (seq 2) AND Celtic Guardian (seq 1, 1400 ATK)
        // and must choose 1 tribute, AI MUST sacrifice Celtic Guardian (index 1), NOT Blue-Eyes (index 0)!
        placeMonster(state, 0, 1, CELTIC_GUARDIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 1400, 1200);
        ByteBuffer tribBuf = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        tribBuf.put((byte) 1).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 2);
        tribBuf.putInt(RpgAiCardKnowledge.BLUE_EYES).put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 1);
        tribBuf.putInt(CELTIC_GUARDIAN).put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 1).put((byte) 1);
        tribBuf.flip();
        byte[] tribResp = strategy.chooseSelectTribute(tribBuf);
        assertEquals("Must pick 1 tribute", 1, tribResp[0] & 0xFF);
        assertEquals("Must tribute Celtic Guardian (index 1), NOT Monster-Reborned Blue-Eyes (index 0)",
                1, tribResp[1] & 0xFF);

        // Case 3 (Positive control): Change of Heart moving opponent's monster from opp LOC_MZONE -> AI LOC_MZONE
        // IS temporary control, so in Main 2 AI SHOULD tribute it for Curse of Dragon before it returns!
        RpgAiDuelState cohState = new RpgAiDuelState(catalog, tributeRule, "1999-05-27");
        cohState.myProtocolPlayer = 1;
        cohState.turnPlayer = 0;
        cohState.turnCount = 4;
        cohState.phase = RpgAiDuelState.PHASE_MAIN2;
        placeMonster(cohState, 1, 2, RpgAiCardKnowledge.BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);

        ByteBuffer cohMove = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
        cohMove.putInt(RpgAiCardKnowledge.BLUE_EYES)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) RpgAiDuelState.POS_FACEUP_ATTACK)
                .put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) RpgAiDuelState.POS_FACEUP_ATTACK)
                .putInt(0);
        cohMove.flip();
        cohState.onMove(cohMove);

        assertTrue("Change of Heart MZONE->MZONE steal MUST be marked temporarily stolen",
                cohState.mzone[0][2].isStolenFromOpponent());
        addHandCard(cohState, CURSE_OF_DRAGON);
        RpgAiStrategy cohStrategy = new RpgAiStrategy(cohState, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt m2Prompt = new RpgAiStrategy.IdleCmdPrompt();
        m2Prompt.summonable.add(new RpgAiStrategy.CmdEntry(
                CURSE_OF_DRAGON, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        m2Prompt.canBattle = false;
        m2Prompt.canEnd = true;

        int cohResp = cohStrategy.chooseIdleCmd(m2Prompt);
        assertEquals("In Main 2, AI should tribute temporarily stolen monster for Curse of Dragon (index 0 << 16)",
                0, cohResp);
    }

    @Test
    public void swordsOfRevealingLightActivatesWhenOpenBoardAfterTrapHoleAtFullLp() {
        // Case 1: 1999-05-27 — LP 8000, open board on both sides after AI's Normal Summon was
        // destroyed by Trap Hole, holding Swords of Revealing Light with no protective trap.
        // AI MUST activate Swords of Revealing Light (opcode 5) instead of ending turn (7)!
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-05-27");
        state.turnPlayer = 0;
        state.turnCount = 2;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;
        state.lp[1] = 8000;
        state.normalSummonedThisTurn = true;
        addHandCard(state, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt prompt = new RpgAiStrategy.IdleCmdPrompt();
        prompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        prompt.canBattle = true;
        prompt.canEnd = true;

        int resp = strategy.chooseIdleCmd(prompt);
        assertEquals("AI should activate Swords of Revealing Light when open & defenseless after Trap Hole",
                5, resp);

        // Case 2: If AI ALREADY controls a face-up Swords of Revealing Light, do NOT stack a 2nd copy!
        RpgAiDuelState.CardSlot activeSwords = new RpgAiDuelState.CardSlot();
        activeSwords.code = RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT;
        activeSwords.controller = 0;
        activeSwords.owner = 0;
        activeSwords.location = RpgAiDuelState.LOC_SZONE;
        activeSwords.sequence = 0;
        activeSwords.position = RpgAiDuelState.POS_FACEUP_ATTACK;
        activeSwords.type = RpgAiDuelState.TYPE_SPELL;
        state.szone[0][0] = activeSwords;

        int stackedResp = strategy.chooseIdleCmd(prompt);
        assertEquals("AI must NOT waste a 2nd Swords while one is already face-up on field",
                7, stackedResp);

        // Case 3: If opponent board is empty and AI has a real protective trap (Trap Hole) ready to Set,
        // AI should Set Trap Hole (opcode 4) and save Swords for later!
        state.szone[0][0] = null;
        RpgAiStrategy.IdleCmdPrompt withTrapPrompt = new RpgAiStrategy.IdleCmdPrompt();
        withTrapPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        withTrapPrompt.ssetable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.TRAP_HOLE, 1, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        withTrapPrompt.canBattle = true;
        withTrapPrompt.canEnd = true;

        int withTrapResp = strategy.chooseIdleCmd(withTrapPrompt);
        assertEquals("AI with Trap Hole ready on empty opponent board should Set Trap Hole and save Swords",
                4, withTrapResp);
    }

    @Test
    public void darkVirusAiPrioritizesSettingDarkTributeWhenHoldingCrushCardVirus() {
        final int DARK_ARTIST = 72520073;  // DARK Lv3 600/1400 (Booster 3, 1999-07-05)
        final int RYU_KISHIN = 36304921;   // 魔人 死亡撒旦 DARK Lv4 1400/1300

        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-07-08");
        state.turnPlayer = 0;
        state.turnCount = 1;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;
        state.lp[1] = 8000;
        addHandCard(state, RYU_KISHIN);
        addHandCard(state, DARK_ARTIST);
        addHandCard(state, RpgAiCardKnowledge.CRUSH_CARD_VIRUS);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "DARK_VIRUS");
        RpgAiStrategy.IdleCmdPrompt prompt = new RpgAiStrategy.IdleCmdPrompt();
        prompt.summonable.add(new RpgAiStrategy.CmdEntry(
                RYU_KISHIN, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        prompt.summonable.add(new RpgAiStrategy.CmdEntry(
                DARK_ARTIST, 1, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        prompt.msetable.add(new RpgAiStrategy.CmdEntry(
                RYU_KISHIN, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        prompt.msetable.add(new RpgAiStrategy.CmdEntry(
                DARK_ARTIST, 1, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        prompt.ssetable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.CRUSH_CARD_VIRUS, 1, 0, RpgAiDuelState.LOC_HAND, 2, 0, 0, 0));
        prompt.canBattle = false;
        prompt.canEnd = true;

        int resp = strategy.chooseIdleCmd(prompt);
        assertEquals("DARK_VIRUS AI holding Crush Card Virus should Set Dark Artist (msetable index 1 -> (1<<16)+3)",
                (1 << 16) + 3, resp);
    }

    @Test
    public void conservesRaigekiAndFeatherDusterWhenSingleTargetRemovalSuffices() {
        final int BLUE_EYES = 89631139;      // 3000/2500
        final int GIANT_SOLDIER = 13039848;  // 1300/2000
        final int LA_JINN = 97590747;        // 1800/1000
        final int MAMMOTH = 40374923;        // 1200/800

        // Case 1: Opponent has ONLY 1 face-up monster (Blue-Eyes 3000), AI holds 1 Raigeki + 3 Fissures.
        // AI MUST activate Fissure (activatable index 1) and conserve Raigeki (activatable index 0)!
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-07-08");
        state.turnCount = 4;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;
        state.lp[1] = 8000;
        placeMonster(state, 1, 2, BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        addHandCard(state, RpgAiCardKnowledge.RAIGEKI);
        addHandCard(state, RpgAiCardKnowledge.FISSURE);
        addHandCard(state, RpgAiCardKnowledge.FISSURE);
        addHandCard(state, RpgAiCardKnowledge.FISSURE);
        addHandCard(state, LA_JINN);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "BEATDOWN");
        RpgAiStrategy.IdleCmdPrompt p1 = new RpgAiStrategy.IdleCmdPrompt();
        p1.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.RAIGEKI, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p1.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.FISSURE, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        p1.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.FISSURE, 0, 0, RpgAiDuelState.LOC_HAND, 2, 0, 0, 2));
        p1.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.FISSURE, 0, 0, RpgAiDuelState.LOC_HAND, 3, 0, 0, 3));
        p1.summonable.add(new RpgAiStrategy.CmdEntry(LA_JINN, 0, 0, RpgAiDuelState.LOC_HAND, 4, 0, 0, 0));
        p1.canBattle = true;
        p1.canEnd = true;
        assertEquals("With 1 face-up Blue-Eyes and 1 Raigeki + 3 Fissures, MUST fire Fissure (index 1) to save Raigeki!",
                (1 << 16) + 5, strategy.chooseIdleCmd(p1));

        // Case 2: Opponent has ONLY 1 face-up DEF wall (Giant Soldier 1300/2000), AI has La Jinn (1800) + Raigeki + Fissure.
        // Fissure must evaluate the wall's 2000 DEF threat (>= 1800) and fire Fissure instead of Raigeki!
        state.mzone[1][2] = null;
        placeMonster(state, 1, 2, GIANT_SOLDIER, RpgAiDuelState.POS_FACEUP_DEFENSE, 1300, 2000);
        assertEquals("Against lone face-up 1300/2000 DEF wall, MUST fire Fissure (index 1) instead of Raigeki!",
                (1 << 16) + 5, strategy.chooseIdleCmd(p1));

        // Case 3: Opponent has 2 monsters (Giant Soldier + Mammoth) -> NOW Raigeki (index 0) is a genuine 2-for-1 wipe!
        placeMonster(state, 1, 1, MAMMOTH, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 800);
        assertEquals("Against 2 opponent monsters, MUST fire Raigeki (index 0) for 2-for-1 wipe!",
                (0 << 16) + 5, strategy.chooseIdleCmd(p1));

        // Case 4: Backrow conservation — opponent has ONLY 1 face-up Spell (Swords of Revealing Light),
        // AI holds Harpie's Feather Duster (index 0) + De-Spell (index 1) -> MUST fire De-Spell!
        state.reset();
        state.turnCount = 4;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        RpgAiDuelState.CardSlot swords = new RpgAiDuelState.CardSlot();
        swords.code = RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT;
        swords.controller = 1;
        swords.location = RpgAiDuelState.LOC_SZONE;
        swords.sequence = 2;
        swords.position = RpgAiDuelState.POS_FACEUP_ATTACK;
        swords.type = RpgAiDuelState.TYPE_SPELL;
        state.szone[1][2] = swords;

        RpgAiStrategy.IdleCmdPrompt p4 = new RpgAiStrategy.IdleCmdPrompt();
        p4.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p4.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DE_SPELL, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        p4.canEnd = true;
        assertEquals("Against lone face-up Spell, MUST fire De-Spell (index 1) to conserve Harpie's Feather Duster!",
                (1 << 16) + 5, strategy.chooseIdleCmd(p4));
    }

    @Test
    public void reservesFinalSpellTrapZoneAgainstNonEmergencyTrapsAndBluffs() {
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-11-18");
        state.turnCount = 5;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;
        state.lp[1] = 8000;

        // Occupy 4 of 5 Main S/T zones (slots 0..3), leaving only 1 free S/T zone (slot 4)
        placeSetBackrow(state, 0, 0, RpgAiCardKnowledge.TRAP_HOLE);
        placeSetBackrow(state, 0, 1, RpgAiCardKnowledge.JUST_DESSERTS);
        placeSetBackrow(state, 0, 2, RpgAiCardKnowledge.MAGIC_JAMMER);
        placeSetBackrow(state, 0, 3, RpgAiCardKnowledge.SEVEN_TOOLS);
        addHandCard(state, RpgAiCardKnowledge.WABOKU);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt p1 = new RpgAiStrategy.IdleCmdPrompt();
        p1.ssetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.WABOKU, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p1.canBattle = false;
        p1.canEnd = true;

        assertEquals("With 4 S/T zones occupied at 8000 LP, must NOT lock the 5th S/T zone with Waboku",
                7, strategy.chooseIdleCmd(p1));

        // Even with 4 face-up S/T cards (0 face-down backrow), NEVER bluff-set a Spell into the 5th S/T zone!
        state.reset();
        state.turnCount = 5;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;
        state.lp[1] = 8000;
        for (int i = 0; i < 4; i++) {
            RpgAiDuelState.CardSlot eq = new RpgAiDuelState.CardSlot();
            eq.code = RpgAiCardKnowledge.BOOK_OF_SECRET_ARTS;
            eq.controller = 0;
            eq.location = RpgAiDuelState.LOC_SZONE;
            eq.sequence = i;
            eq.position = RpgAiDuelState.POS_FACEUP_ATTACK;
            eq.type = RpgAiDuelState.TYPE_SPELL;
            state.szone[0][i] = eq;
        }
        addHandCard(state, RpgAiCardKnowledge.POWER_OF_KAISHIN);
        RpgAiStrategy.IdleCmdPrompt pBluff = new RpgAiStrategy.IdleCmdPrompt();
        pBluff.ssetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.POWER_OF_KAISHIN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pBluff.canBattle = false;
        pBluff.canEnd = true;
        assertEquals("With 4 face-up S/T zones occupied, must NOT bluff-set into the 5th S/T zone",
                7, strategy.chooseIdleCmd(pBluff));

        // Genuine emergency: 4 non-protective S/T cards on field, LP 1500, empty board vs opponent's Dark Magician (2500)
        // -> Mirror Force IS allowed to use the 5th S/T zone to stay alive!
        state.hand[0].clear();
        state.lp[0] = 1500;
        placeMonster(state, 1, 2, RpgAiCardKnowledge.DARK_MAGICIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 2100);
        addHandCard(state, RpgAiCardKnowledge.MIRROR_FORCE);
        RpgAiStrategy.IdleCmdPrompt pEmerg = new RpgAiStrategy.IdleCmdPrompt();
        pEmerg.ssetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MIRROR_FORCE, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pEmerg.canBattle = false;
        pEmerg.canEnd = true;
        assertEquals("In a lethal emergency with no protective backrow, Mirror Force SHOULD set into the 5th S/T zone",
                4, strategy.chooseIdleCmd(pEmerg));

        // If AI already has a protective trap (Mirror Force) in one of the 4 occupied zones, do NOT lock the 5th zone even at low LP!
        placeSetBackrow(state, 0, 0, RpgAiCardKnowledge.MIRROR_FORCE);
        assertEquals("When a protective trap is already set on field, must keep the 5th S/T zone open even at low LP",
                7, strategy.chooseIdleCmd(pEmerg));
    }

    @Test
    public void reservesFinalSpellTrapZoneAgainstNonLethalEquipAndNonEmergencySwords() {
        RpgAiDuelState state = new RpgAiDuelState(catalog, noTributeRule, "1999-03-18");
        state.turnCount = 5;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;
        state.lp[1] = 8000;
        for (int i = 0; i < 4; i++) {
            placeSetBackrow(state, 0, i, RpgAiCardKnowledge.JUST_DESSERTS);
        }
        placeMonster(state, 0, 2, RpgAiCardKnowledge.DARK_MAGICIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 2100);
        placeMonster(state, 1, 2, RpgAiCardKnowledge.DARK_MAGICIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 2100);
        addHandCard(state, RpgAiCardKnowledge.BOOK_OF_SECRET_ARTS);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "NO_TRIBUTE_BEAT");
        RpgAiStrategy.IdleCmdPrompt pEquip = new RpgAiStrategy.IdleCmdPrompt();
        pEquip.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.BOOK_OF_SECRET_ARTS, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pEquip.canBattle = true;
        pEquip.canEnd = true;

        // 1) Non-lethal combat flip with only 1 S/T zone left -> hold Equip Spell so Normal Spells stay playable!
        assertEquals("With 4 S/T zones occupied, must NOT activate non-lethal Equip Spell into the 5th zone",
                7, strategy.chooseIdleCmd(pEquip));

        // 2) Immediate lethal on open board (Dark Magician 2500 + Book 300 = 2800 >= 2700 LP) -> ALLOW Equip Spell!
        state.mzone[1][2] = null;
        state.lp[1] = 2700;
        assertEquals("With 4 S/T zones occupied, lethal Equip Spell SHOULD still activate into the 5th zone!",
                (0 << 16) + 5, strategy.chooseIdleCmd(pEquip));

        // 3) Swords of Revealing Light with 4 S/T zones occupied: hold at 8000 LP when we control a monster,
        //    but activate when facing lethal on an empty board!
        state.mzone[1][2] = null;
        state.lp[1] = 8000;
        state.hand[0].clear();
        placeMonster(state, 1, 2, 0, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 0, 0);
        addHandCard(state, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT);
        RpgAiStrategy.IdleCmdPrompt pSwords = new RpgAiStrategy.IdleCmdPrompt();
        pSwords.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pSwords.canBattle = false;
        pSwords.canEnd = true;
        assertEquals("With 4 S/T zones occupied at 8000 LP and board presence, must NOT lock 5th zone with Swords",
                7, strategy.chooseIdleCmd(pSwords));

        state.mzone[0][2] = null;
        placeMonster(state, 1, 2, RpgAiCardKnowledge.DARK_MAGICIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 2100);
        state.lp[0] = 2000;
        assertEquals("In a survival emergency with empty board & low LP, Swords SHOULD activate into the 5th zone",
                (0 << 16) + 5, strategy.chooseIdleCmd(pSwords));
    }

    @Test
    public void reservesFinalMonsterZoneForFlipOrLethalInsteadOfRedundantVanilla() {
        final int MAMMOTH = 40374923; // 1200/800 Lv3

        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-07-22");
        state.turnCount = 7;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 8000;
        state.lp[1] = 8000;

        // AI already dominates with 4 monsters (total 6100 ATK < 8000 LP; 5th 1200 vanilla -> 7300 < 8000 non-lethal)
        placeMonster(state, 0, 0, RpgAiCardKnowledge.DARK_MAGICIAN, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 2100);
        placeMonster(state, 0, 1, MAMMOTH, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 800);
        placeMonster(state, 0, 2, MAMMOTH, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 800);
        placeMonster(state, 0, 3, MAMMOTH, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 800);
        addHandCard(state, MAMMOTH);
        addHandCard(state, RpgAiCardKnowledge.MAN_EATER_BUG);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt pWithFlip = new RpgAiStrategy.IdleCmdPrompt();
        pWithFlip.summonable.add(new RpgAiStrategy.CmdEntry(MAMMOTH, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pWithFlip.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MAN_EATER_BUG, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        pWithFlip.msetable.add(new RpgAiStrategy.CmdEntry(MAMMOTH, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pWithFlip.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MAN_EATER_BUG, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        pWithFlip.canBattle = true;
        pWithFlip.canEnd = true;

        // 1) Holding both redundant vanilla (index 0) and Man-Eater Bug (index 1) -> Set Man-Eater Bug into 5th slot!
        assertEquals("With 4 monsters ahead on board, Set Man-Eater Bug (index 1 -> (1<<16)+3) instead of clogging 5th slot with vanilla",
                (1 << 16) + 3, strategy.chooseIdleCmd(pWithFlip));

        // 2) Holding ONLY a redundant weaker non-lethal vanilla -> keep 5th monster zone open and enter Battle Phase (6)!
        RpgAiStrategy.IdleCmdPrompt pVanillaOnly = new RpgAiStrategy.IdleCmdPrompt();
        pVanillaOnly.summonable.add(new RpgAiStrategy.CmdEntry(MAMMOTH, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pVanillaOnly.msetable.add(new RpgAiStrategy.CmdEntry(MAMMOTH, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pVanillaOnly.canBattle = true;
        pVanillaOnly.canEnd = true;
        assertEquals("With 4 monsters ahead on board, hold non-lethal redundant 5th vanilla and enter Battle Phase (6)",
                6, strategy.chooseIdleCmd(pVanillaOnly));

        // 3) Positive control: if 5th vanilla secures immediate lethal (6100 + 1200 = 7300 >= 7000 LP) -> SUMMON IT!
        state.lp[1] = 7000;
        assertEquals("When 5th vanilla secures immediate lethal, DO Normal Summon it (0 << 16)!",
                0 << 16, strategy.chooseIdleCmd(pVanillaOnly));
    }

    @Test
    public void manualAiStyleOverrideAppliesToLadderParticipantsAndPersistsInProfile() {
        // 6 Flip monsters (3 Man-Eater Bug + 3 Magician of Faith) auto-infer as FLIP_CONTROL
        List<Integer> goodStuffWith6Flips = Arrays.asList(
                RpgAiCardKnowledge.MAN_EATER_BUG, RpgAiCardKnowledge.MAN_EATER_BUG, RpgAiCardKnowledge.MAN_EATER_BUG,
                RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiCardKnowledge.MAGICIAN_OF_FAITH,
                RpgAiCardKnowledge.SUMMONED_SKULL, RpgAiCardKnowledge.POT_OF_GREED);
        assertEquals("FLIP_CONTROL",
                RpgAiStrategy.resolveStyleForDeck(null, goodStuffWith6Flips, Collections.<Integer>emptyList(), tributeRule));
        assertEquals("GOOD_STUFF",
                RpgAiStrategy.resolveStyleForDeck("GOOD_STUFF", goodStuffWith6Flips, Collections.<Integer>emptyList(), tributeRule));
        assertEquals("Unknown override should gracefully fall back to auto inference",
                "FLIP_CONTROL",
                RpgAiStrategy.resolveStyleForDeck("NON_EXISTENT_STYLE", goodStuffWith6Flips, Collections.<Integer>emptyList(), tributeRule));

        // Ladder buildParticipants honors per-deck aiStyleOverride
        List<cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.PlayerDeckEntry> entries = Arrays.asList(
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.PlayerDeckEntry(
                        "p_auto", "自组自动", "GS", goodStuffWith6Flips, Collections.<Integer>emptyList(), null),
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.PlayerDeckEntry(
                        "p_manual", "自组手动", "GS", goodStuffWith6Flips, Collections.<Integer>emptyList(), "GOOD_STUFF")
        );
        List<cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant> participants =
                cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.buildParticipants(
                        catalog, "1999-11-18", tributeRule, entries, new java.util.Random(42));
        assertEquals("FLIP_CONTROL", participants.get(0).style);
        assertEquals("GOOD_STUFF", participants.get(1).style);

        // RpgProfile syncs activeDeckAiStyle <-> SavedDeck.aiStyleOverride across save / overwrite / load
        cn.garymb.ygomobile.rpg.model.RpgProfile prof = new cn.garymb.ygomobile.rpg.model.RpgProfile();
        prof.activeDeckMain = new java.util.ArrayList<>(goodStuffWith6Flips);
        prof.activeDeckAiStyle = "GOOD_STUFF";
        cn.garymb.ygomobile.rpg.model.RpgProfile.SavedDeck saved = prof.saveCurrentDeck("我的好卡");
        assertEquals("GOOD_STUFF", saved.aiStyleOverride);

        prof.activeDeckAiStyle = "DARK_VIRUS";
        assertTrue(prof.overwriteSavedDeck(saved.id));
        assertEquals("DARK_VIRUS", saved.aiStyleOverride);

        prof.activeDeckAiStyle = null;
        assertTrue(prof.loadSavedDeck(saved.id));
        assertEquals("DARK_VIRUS", prof.activeDeckAiStyle);
    }

    @Test
    public void exodiaAiNeverRebornsMagicianOfFaithOrDiscardsBothDuplicatePieces() {
        final int DARK_MAGICIAN = 46986414;     // 2500/2100
        final int SUMMONED_SKULL = 70781052;    // 2500/1200
        final int MYSTICAL_ELF = 15025844;      // 800/2000
        final int LEFT_ARM = 7902349;           // 被封印者的左腕
        final int RIGHT_LEG = 8124921;          // 被封印者的右足

        // 1) Monster Reborn in EXODIA_DRAW: Magician of Faith (Flip 300/400) CANNOT trigger when revived face-up!
        //    AI must revive opponent's Summoned Skull (index 2, 2500+100) or own Dark Magician (index 1, 2500),
        //    NEVER Magician of Faith (index 0)!
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-09-23");
        state.myProtocolPlayer = 0;
        state.lastActivatingCode = RpgAiCardKnowledge.MONSTER_REBORN;
        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "EXODIA_DRAW");

        ByteBuffer rebornBuf = ByteBuffer.allocate(5 + 3 * 8).order(ByteOrder.LITTLE_ENDIAN);
        rebornBuf.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 3);
        rebornBuf.putInt(RpgAiCardKnowledge.MAGICIAN_OF_FAITH).put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 0).put((byte) 0);
        rebornBuf.putInt(DARK_MAGICIAN).put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 1).put((byte) 0);
        rebornBuf.putInt(SUMMONED_SKULL).put((byte) 1).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 0).put((byte) 0);
        rebornBuf.flip();
        byte[] rebornResp = strategy.chooseSelectCard(rebornBuf);
        assertEquals(1, rebornResp[0] & 0xFF);
        assertEquals("Monster Reborn must steal Summoned Skull (index 2), NOT revive face-up Magician of Faith (index 0)!",
                2, rebornResp[1] & 0xFF);

        // 2) Graceful Charity 2-card discard while holding TWO copies of Left Arm of the Forbidden One:
        //    AI should discard at most ONE duplicate Left Arm and keep the remaining copy in hand!
        RpgAiDuelState gcState = new RpgAiDuelState(catalog, tributeRule, "1999-09-23");
        gcState.myProtocolPlayer = 0;
        gcState.lastActivatingCode = RpgAiCardKnowledge.GRACEFUL_CHARITY;
        gcState.lastSelectHint = 501; // HINTMSG_DISCARD
        addHandCard(gcState, LEFT_ARM);   // seq 0
        addHandCard(gcState, LEFT_ARM);   // seq 1
        addHandCard(gcState, RIGHT_LEG);  // seq 2 (unique — MUST keep!)
        addHandCard(gcState, MYSTICAL_ELF); // seq 3 (safe filler discard)
        addHandCard(gcState, RpgAiCardKnowledge.POT_OF_GREED); // seq 4 (power spell — MUST keep!)

        RpgAiStrategy gcStrategy = new RpgAiStrategy(gcState, null, "EXODIA_DRAW");
        ByteBuffer gcBuf = ByteBuffer.allocate(5 + 5 * 8).order(ByteOrder.LITTLE_ENDIAN);
        gcBuf.put((byte) 0).put((byte) 0).put((byte) 2).put((byte) 2).put((byte) 5);
        gcBuf.putInt(LEFT_ARM).put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) 0).put((byte) 0);
        gcBuf.putInt(LEFT_ARM).put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) 1).put((byte) 0);
        gcBuf.putInt(RIGHT_LEG).put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) 2).put((byte) 0);
        gcBuf.putInt(MYSTICAL_ELF).put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) 3).put((byte) 0);
        gcBuf.putInt(RpgAiCardKnowledge.POT_OF_GREED).put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) 4).put((byte) 0);
        gcBuf.flip();

        byte[] gcResp = gcStrategy.chooseSelectCard(gcBuf);
        assertEquals("Graceful Charity must discard 2 cards", 2, gcResp[0] & 0xFF);
        int d1 = gcResp[1] & 0xFF;
        int d2 = gcResp[2] & 0xFF;
        boolean discardedBothLeftArms = (d1 == 0 && d2 == 1) || (d1 == 1 && d2 == 0);
        assertFalse("AI must NEVER discard BOTH copies of Left Arm of the Forbidden One!", discardedBothLeftArms);
        assertTrue("AI should discard 1 duplicate Left Arm (index 0 or 1)", d1 == 0 || d1 == 1 || d2 == 0 || d2 == 1);
        assertTrue("AI should discard Mystical Elf (index 3) as the 2nd discard", d1 == 3 || d2 == 3);

        // 3) Last Will in EXODIA_DRAW: Special Summons FACE-UP from Deck — pick Sangan (index 2), NOT Exodia piece (0) or Magician of Faith (1)!
        RpgAiDuelState lwState = new RpgAiDuelState(catalog, tributeRule, "1999-09-23");
        lwState.myProtocolPlayer = 0;
        lwState.lastActivatingCode = RpgAiCardKnowledge.LAST_WILL;
        RpgAiStrategy lwStrategy = new RpgAiStrategy(lwState, null, "EXODIA_DRAW");
        ByteBuffer lwBuf = ByteBuffer.allocate(5 + 3 * 8).order(ByteOrder.LITTLE_ENDIAN);
        lwBuf.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 3);
        lwBuf.putInt(LEFT_ARM).put((byte) 0).put((byte) RpgAiDuelState.LOC_DECK).put((byte) 0).put((byte) 0);
        lwBuf.putInt(RpgAiCardKnowledge.MAGICIAN_OF_FAITH).put((byte) 0).put((byte) RpgAiDuelState.LOC_DECK).put((byte) 1).put((byte) 0);
        lwBuf.putInt(RpgAiCardKnowledge.SANGAN).put((byte) 0).put((byte) RpgAiDuelState.LOC_DECK).put((byte) 2).put((byte) 0);
        lwBuf.flip();
        byte[] lwResp = lwStrategy.chooseSelectCard(lwBuf);
        assertEquals("Last Will must summon Sangan (index 2), NOT Exodia piece or Flip monster face-up",
                2, lwResp[1] & 0xFF);
    }

    @Test
    public void defersTributeSummonToMain2WhenAttackingFirstDealsMoreDamage() {
        final int GEMINI_ELF = 69140098;      // 1900/900 Lv4
        final int MECHANICALCHASER = 7359741; // 1850/800 Lv4
        final int SUMMONED_SKULL = 70781052;  // 2500/1200 Lv6

        // Case 1 (Exact user replay T6): AI has 1 own Gemini Elf (1900) + 1 stolen Gemini Elf (1900),
        // empty opponent board, Blue-Eyes White Dragon (3000) in hand.
        // Attacking first deals 1900 + 1900 = 3800 > 3000! AI MUST enter Battle Phase (6) in Main 1,
        // then Tribute Summon Blue-Eyes (0) in Main Phase 2!
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-09-23");
        state.turnPlayer = 0;
        state.turnCount = 6;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 7950;
        state.lp[1] = 4250;
        placeMonster(state, 0, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        placeMonster(state, 0, 3, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        state.mzone[0][3].owner = 1;
        state.mzone[0][3].temporaryControl = true;
        addHandCard(state, RpgAiCardKnowledge.BLUE_EYES);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt m1Prompt = new RpgAiStrategy.IdleCmdPrompt();
        m1Prompt.summonable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.BLUE_EYES, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        m1Prompt.canBattle = true;
        m1Prompt.canEnd = true;

        assertEquals("In M1 with 2x Gemini Elf (3800) vs Blue-Eyes (3000) on empty board, MUST enter Battle Phase (6) first!",
                6, strategy.chooseIdleCmd(m1Prompt));

        // Now advance to Main Phase 2 -> AI MUST Tribute Summon Blue-Eyes (0), sacrificing both Gemini Elves!
        state.phase = RpgAiDuelState.PHASE_MAIN2;
        RpgAiStrategy.IdleCmdPrompt m2Prompt = new RpgAiStrategy.IdleCmdPrompt();
        m2Prompt.summonable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.BLUE_EYES, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        m2Prompt.canBattle = false;
        m2Prompt.canEnd = true;
        assertEquals("In M2 after dealing 3800 damage, MUST Tribute Summon Blue-Eyes (0) before stolen Elf returns!",
                0, strategy.chooseIdleCmd(m2Prompt));

        // Case 2: Opponent has face-up Mechanicalchaser (1850 ATK) -> 2x Gemini Elf deals (1900-1850)+1900 = 1950 > (3000-1850)=1150 -> defer to M2!
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(state, 1, 2, MECHANICALCHASER, RpgAiDuelState.POS_FACEUP_ATTACK, 1850, 800);
        assertEquals("Against face-up 1850 ATK, 2x Gemini Elf deals 1950 > 1150, so MUST enter Battle Phase (6) first!",
                6, strategy.chooseIdleCmd(m1Prompt));

        // Case 3: Opponent has face-up Summoned Skull (2500 ATK) -> Gemini Elves CANNOT beat 2500 -> MUST Tribute Summon Blue-Eyes in M1 (0)!
        state.mzone[1][2] = null;
        placeMonster(state, 1, 2, SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        assertEquals("Against 2500 ATK Summoned Skull, MUST Tribute Summon Blue-Eyes immediately in M1 (0)!",
                0, strategy.chooseIdleCmd(m1Prompt));

        // Case 4: Weak tributes (1900 stolen + 1000 Sangan = 2900 < 3000 Blue-Eyes) on empty board -> MUST Tribute Summon Blue-Eyes in M1 (0)!
        state.mzone[1][2] = null;
        state.mzone[0][2] = null;
        placeMonster(state, 0, 2, RpgAiCardKnowledge.SANGAN, RpgAiDuelState.POS_FACEUP_ATTACK, 1000, 600);
        assertEquals("With 1900 + 1000 = 2900 < 3000 Blue-Eyes, MUST Tribute Summon Blue-Eyes in M1 (0)!",
                0, strategy.chooseIdleCmd(m1Prompt));

        // Case 5: Opponent has face-up Swords of Revealing Light -> cannot attack in BP -> MUST Tribute Summon Blue-Eyes in M1 (0)!
        state.mzone[0][2] = null;
        placeMonster(state, 0, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        RpgAiDuelState.CardSlot oppSwords = new RpgAiDuelState.CardSlot();
        oppSwords.code = RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT;
        oppSwords.controller = 1;
        oppSwords.location = RpgAiDuelState.LOC_SZONE;
        oppSwords.sequence = 2;
        oppSwords.position = RpgAiDuelState.POS_FACEUP_ATTACK;
        oppSwords.type = RpgAiDuelState.TYPE_SPELL;
        state.szone[1][2] = oppSwords;
        assertEquals("When opponent Swords blocks Battle Phase, MUST Tribute Summon Blue-Eyes immediately in M1 (0)!",
                0, strategy.chooseIdleCmd(m1Prompt));
    }

    @Test
    public void acidTrapHoleNeverSelfDestroysOwnFaceDownMonster() {
        // Case 1 (Exact user replay T2): AI has Set Magician of Faith + Set Acid Trap Hole,
        // opponent has ZERO monsters (or only face-up ATK monster) -> MUST decline Acid Trap Hole (-1)!
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-09-23");
        state.myProtocolPlayer = 0;
        state.turnPlayer = 1;
        state.turnCount = 2;
        state.phase = RpgAiDuelState.PHASE_DRAW;
        placeMonster(state, 0, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 400);

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "DARK_VIRUS");
        ByteBuffer chainBuf = ByteBuffer.allocate(11 + 14).order(ByteOrder.LITTLE_ENDIAN);
        chainBuf.put((byte) 0).put((byte) 1).put((byte) 0).putInt(0).putInt(0);
        chainBuf.put((byte) 0).put((byte) 0)
                .putInt(RpgAiCardKnowledge.ACID_TRAP_HOLE)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_SZONE).put((byte) 2).put((byte) 0)
                .putInt(0);
        chainBuf.flip();

        assertEquals("Acid Trap Hole MUST NOT fire when only AI controls a face-down monster!",
                -1, strategy.chooseChain(chainBuf));

        // Even if opponent has a face-up ATK monster (not face-down DEF), still MUST NOT fire!
        placeMonster(state, 1, 2, 69140098, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        chainBuf.rewind();
        assertEquals("Acid Trap Hole MUST NOT fire when opponent only has a face-up monster!",
                -1, strategy.chooseChain(chainBuf));

        // Case 2: Opponent Sets a face-down Defense monster -> NOW Acid Trap Hole SHOULD activate (index 0)!
        placeMonster(state, 1, 3, RpgAiCardKnowledge.MAN_EATER_BUG, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 450, 600);
        chainBuf.rewind();
        assertEquals("Acid Trap Hole SHOULD activate (index 0) when opponent controls a face-down Defense monster!",
                0, strategy.chooseChain(chainBuf));
    }

    @Test
    public void flipsStolenManEaterBugInMain2ToSelfDestructAndDenyTributeFodder() {
        final int SUMMONED_SKULL = 70781052;
        final int GEMINI_ELF = 69140098;
        // Exact user log scenario (T2): AI stole opponent's Set Man-Eater Bug via Change of Heart,
        // controls Summoned Skull (2500) + Gemini Elf (1900) + stolen face-down Man-Eater Bug (M3),
        // opponent's board is empty.
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-10-17");
        state.myProtocolPlayer = 1;
        state.turnPlayer = 1;
        state.turnCount = 2;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(state, 0, 1, SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        placeMonster(state, 0, 3, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        placeMonster(state, 0, 2, RpgAiCardKnowledge.MAN_EATER_BUG, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 450, 600);
        state.mzone[0][2].owner = 1;
        state.mzone[0][2].temporaryControl = true;

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "GOOD_STUFF");

        // 1) In M1 with Battle Phase available: enter Battle Phase (6) first rather than prematurely flipping
        RpgAiStrategy.IdleCmdPrompt m1Prompt = new RpgAiStrategy.IdleCmdPrompt();
        m1Prompt.reposable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.MAN_EATER_BUG, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        m1Prompt.canBattle = true;
        m1Prompt.canEnd = true;
        assertEquals("In M1 before Battle Phase, AI should enter Battle Phase (6) first!",
                6, strategy.chooseIdleCmd(m1Prompt));

        // 2) In M2 after attacking, no Tribute Summon left -> MUST Flip Summon stolen Man-Eater Bug (reposIdle(0) = 2)!
        state.phase = RpgAiDuelState.PHASE_MAIN2;
        RpgAiStrategy.IdleCmdPrompt m2Prompt = new RpgAiStrategy.IdleCmdPrompt();
        m2Prompt.reposable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.MAN_EATER_BUG, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        m2Prompt.canBattle = false;
        m2Prompt.canEnd = true;
        assertEquals("In M2 before returning stolen Man-Eater Bug, AI MUST Flip Summon it (2)!",
                2, strategy.chooseIdleCmd(m2Prompt));

        // 3) When Man-Eater Bug triggers on empty opponent board, AI MUST target stolen Man-Eater Bug itself (index 2),
        //    NOT Summoned Skull (0) or Gemini Elf (1)!
        state.mzone[0][2].position = RpgAiDuelState.POS_FACEUP_ATTACK;
        state.lastActivatingCode = RpgAiCardKnowledge.MAN_EATER_BUG;
        ByteBuffer selBuf = ByteBuffer.allocate(5 + 3 * 8).order(ByteOrder.LITTLE_ENDIAN);
        selBuf.put((byte) 1).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 3);
        // idx 0: AI's Summoned Skull (protocol ctrl=1 == local 0, M2 seq=1)
        selBuf.putInt(SUMMONED_SKULL).put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 1).put((byte) 0);
        // idx 1: AI's Gemini Elf (protocol ctrl=1 == local 0, M4 seq=3)
        selBuf.putInt(GEMINI_ELF).put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 3).put((byte) 0);
        // idx 2: Stolen Man-Eater Bug (protocol ctrl=1 == local 0, M3 seq=2)
        selBuf.putInt(RpgAiCardKnowledge.MAN_EATER_BUG).put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0);
        selBuf.flip();
        byte[] selResp = strategy.chooseSelectCard(selBuf);
        assertEquals("Must select 1 target", 1, selResp[0] & 0xFF);
        assertEquals("Man-Eater Bug MUST self-destruct stolen Man-Eater Bug (index 2)!", 2, selResp[1] & 0xFF);

        // 4) Control: if Man-Eater Bug is AI's OWN monster (not stolen), MUST NOT self-destruct in M2 -> End Phase (7)
        state.mzone[0][2].position = RpgAiDuelState.POS_FACEDOWN_DEFENSE;
        state.mzone[0][2].owner = 0;
        state.mzone[0][2].temporaryControl = false;
        assertEquals("AI's OWN face-down Man-Eater Bug must NOT flip on empty opponent board in M2 (7)!",
                7, strategy.chooseIdleCmd(m2Prompt));

        // 5) Control: if AI has stolen Man-Eater Bug AND a Tribute Summon (Summoned Skull) available in M2,
        //    Tribute Summon (0) takes priority over self-destructing it!
        state.mzone[0][2].owner = 1;
        state.mzone[0][2].temporaryControl = true;
        RpgAiStrategy.IdleCmdPrompt m2WithTribute = new RpgAiStrategy.IdleCmdPrompt();
        m2WithTribute.summonable.add(new RpgAiStrategy.CmdEntry(
                SUMMONED_SKULL, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        m2WithTribute.reposable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.MAN_EATER_BUG, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        m2WithTribute.canBattle = false;
        m2WithTribute.canEnd = true;
        assertEquals("When a Tribute Summon is available in M2, AI must Tribute stolen Man-Eater Bug (0) first!",
                0, strategy.chooseIdleCmd(m2WithTribute));
    }

    @Test
    public void changeOfHeartNotWastedUnderOpponentSwordsOrZeroPayoff() {
        final int SUMMONED_SKULL = 70781052;
        final int GEMINI_ELF = 69140098;
        final int MILLENNIUM_SHIELD = 32012841;

        // Case 1 (Exact user log T12): Opponent has face-up Swords of Revealing Light + Skelengel;
        // AI has attackers on board and Change of Heart in hand, NO Tribute Summon / Cannon Soldier
        // -> MUST NOT waste Change of Heart (go straight to End Phase = 7)!
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-11-18");
        state.myProtocolPlayer = 1;
        state.turnPlayer = 1;
        state.turnCount = 12;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(state, 0, 1, SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        placeMonster(state, 0, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        placeMonster(state, 1, 2, RpgAiCardKnowledge.SKELENGEL, RpgAiDuelState.POS_FACEUP_ATTACK, 900, 400);
        RpgAiDuelState.CardSlot oppSwords = new RpgAiDuelState.CardSlot();
        oppSwords.code = RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT;
        oppSwords.controller = 1;
        oppSwords.location = RpgAiDuelState.LOC_SZONE;
        oppSwords.sequence = 2;
        oppSwords.position = RpgAiDuelState.POS_FACEUP_ATTACK;
        oppSwords.type = RpgAiDuelState.TYPE_SPELL;
        state.szone[1][2] = oppSwords;

        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt prompt = new RpgAiStrategy.IdleCmdPrompt();
        prompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.CHANGE_OF_HEART, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        prompt.canBattle = true; // ocgcore still sets canBattle=true under Swords!
        prompt.canEnd = true;

        assertEquals("Under opponent Swords with no Tribute/Cannon payoff, MUST conserve Change of Heart and End Phase (7)!",
                7, strategy.chooseIdleCmd(prompt));

        // Case 2: Under opponent Swords, if AI DOES have a Tribute Summon (Summoned Skull) in hand ->
        // stealing opponent's monster to Tribute IS meaningful -> activate Change of Heart (5)!
        RpgAiStrategy.IdleCmdPrompt promptWithTribute = new RpgAiStrategy.IdleCmdPrompt();
        promptWithTribute.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.CHANGE_OF_HEART, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        promptWithTribute.summonable.add(new RpgAiStrategy.CmdEntry(
                SUMMONED_SKULL, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        promptWithTribute.canBattle = true;
        promptWithTribute.canEnd = true;
        assertEquals("Under opponent Swords WITH a Tribute Summon in hand, AI SHOULD activate Change of Heart (5)!",
                5, strategy.chooseIdleCmd(promptWithTribute));

        // Case 3: Once opponent Swords is gone:
        // (a) Against non-lethal weak 900 ATK Skelengel at 8000 LP, AI conserves Change of Heart & destroys it in Battle (6)!
        // (b) When stealing secures immediate lethal (opp LP 5000 <= 2500+1900+900), AI activates Change of Heart (5)!
        // (c) Against a real 1900 ATK Gemini Elf at 8000 LP, AI activates Change of Heart (5)!
        state.szone[1][2] = null;
        assertEquals("Against non-lethal weak 900 ATK Skelengel at 8000 LP, AI should conserve Change of Heart and Battle (6)!",
                6, strategy.chooseIdleCmd(prompt));
        state.lp[1] = 5000;
        assertEquals("When stealing Skelengel secures immediate lethal (5300 >= 5000), AI MUST activate Change of Heart (5)!",
                5, strategy.chooseIdleCmd(prompt));
        state.lp[1] = 8000;
        state.mzone[1][2] = null;
        placeMonster(state, 1, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        assertEquals("Without opponent Swords against a real 1900 ATK threat, AI SHOULD activate Change of Heart (5)!",
                5, strategy.chooseIdleCmd(prompt));

        // Case 4: Empty AI field + no summonable monster in hand + opponent only has 0-ATK Millennium Shield
        // -> stealing gives 0 battle damage & no tribute -> MUST conserve Change of Heart (7)!
        state.mzone[0][1] = null;
        state.mzone[0][2] = null;
        state.mzone[1][2] = null;
        placeMonster(state, 1, 2, MILLENNIUM_SHIELD, RpgAiDuelState.POS_FACEUP_DEFENSE, 0, 3000);
        assertEquals("With 0 attackers and only opponent's 0-ATK wall, MUST conserve Change of Heart (7)!",
                7, strategy.chooseIdleCmd(prompt));

        // Case 5 (Exact user log T4): Opponent has face-up DEF Magician of Faith (300/400) AND face-down Skelengel!
        // AI controls Mechanicalchaser (1850) + Change of Heart ->
        // (a) SHOULD activate Change of Heart (5) because of the face-down monster, AND
        // (b) MUST target the FACE-DOWN monster (index 1), NOT the already-flipped 300/400 Magician of Faith (index 0)!
        state.mzone[1][2] = null;
        placeMonster(state, 0, 1, 7359741, RpgAiDuelState.POS_FACEUP_ATTACK, 1850, 800); // Mechanicalchaser
        placeMonster(state, 1, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEUP_DEFENSE, 300, 400);
        placeMonster(state, 1, 1, RpgAiCardKnowledge.SKELENGEL, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 900, 400);
        assertEquals("With opponent face-down monster on board, AI SHOULD activate Change of Heart (5)!",
                5, strategy.chooseIdleCmd(prompt));

        ByteBuffer cohSel = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        cohSel.put((byte) 1).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 2);
        // idx 0: Opponent's face-up DEF Magician of Faith (protocol ctrl=0 == local 1, seq=2)
        cohSel.putInt(RpgAiCardKnowledge.MAGICIAN_OF_FAITH)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0);
        // idx 1: Opponent's face-down Skelengel (protocol ctrl=0 == local 1, seq=1)
        cohSel.putInt(0)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 1).put((byte) 0);
        cohSel.flip();
        byte[] cohResp = strategy.chooseSelectCard(cohSel);
        assertEquals("Change of Heart MUST steal face-down monster (index 1), NOT face-up 300/400 Magician of Faith (index 0)!",
                1, cohResp[1] & 0xFF);

        // Case 6: If opponent ONLY has a weak face-up 300/400 Magician of Faith (no face-down, not lethal)
        // and AI has 1850 Mechanicalchaser -> CONSERVE Change of Heart and enter Battle Phase (6) to destroy it!
        state.mzone[1][1] = null;
        state.lp[1] = 5850;
        assertEquals("Against lone weak 300/400 Magician of Faith (non-lethal), MUST conserve Change of Heart and Battle (6)!",
                6, strategy.chooseIdleCmd(prompt));
    }

    @Test
    public void timeWizardStrategyAndMasterRule1IgnitionPriorityGuards() {
        final int RED_EYES = 74677422;       // 2400/2000 Lv7
        final int ARMORED_LIZARD = 15480588; // 1500/1200 Lv4
        final int GEMINI_ELF = 69140098;     // 1900/900 Lv4

        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-11-18");
        state.myProtocolPlayer = 0;
        state.turnCount = 3;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        state.lp[0] = 5500;
        state.lp[1] = 8000;
        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "FUSION_COMBO");

        // Case 1 (Exact user log T3 after Fissure clears Summoned Skull):
        // Opponent's board is EMPTY, Joey has 5500 LP and hand {Time Wizard, Red-Eyes, Legendary Sword, Fissure}.
        // AI MUST NOT Attack-Summon 500-ATK Time Wizard (hold in hand!) and should bluff-set Legendary Sword (4)!
        addHandCard(state, RpgAiCardKnowledge.TIME_WIZARD);
        addHandCard(state, RED_EYES);
        addHandCard(state, RpgAiCardKnowledge.LEGENDARY_SWORD);
        addHandCard(state, RpgAiCardKnowledge.FISSURE);
        RpgAiStrategy.IdleCmdPrompt emptyBoardPrompt = new RpgAiStrategy.IdleCmdPrompt();
        emptyBoardPrompt.summonable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.TIME_WIZARD, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        emptyBoardPrompt.msetable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.TIME_WIZARD, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        emptyBoardPrompt.ssetable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.LEGENDARY_SWORD, 0, 0, RpgAiDuelState.LOC_HAND, 2, 0, 0, 0));
        emptyBoardPrompt.canBattle = true;
        emptyBoardPrompt.canEnd = true;
        assertEquals("On empty opponent board at healthy LP, AI MUST hold Time Wizard in hand and bluff-set Legendary Sword (4)!",
                4, strategy.chooseIdleCmd(emptyBoardPrompt));

        // Case 2 (Exact MR1 Ignition Priority bug from log):
        // Even if Time Wizard IS on AI's field and ocgcore sends MSG_SELECT_CHAIN right after MSG_SUMMONED,
        // on an EMPTY opponent board AI MUST PASS (-1) and NEVER blow itself up!
        placeMonster(state, 0, 2, RpgAiCardKnowledge.TIME_WIZARD, RpgAiDuelState.POS_FACEUP_ATTACK, 500, 400);
        assertEquals("MR1 summon-priority MSG_SELECT_CHAIN MUST PASS (-1) for Time Wizard when opponent board is empty!",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TIME_WIZARD)));

        // Case 3: Opponent has Summoned Skull (2500), Time Wizard is on field, AND AI holds Fissure in hand ->
        // MR1 summon-priority MSG_SELECT_CHAIN MUST defer (-1) so Main Phase uses guaranteed Fissure first!
        placeMonster(state, 1, 2, RpgAiCardKnowledge.SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        assertEquals("MR1 summon-priority MUST defer (-1) for Time Wizard when guaranteed Fissure is in hand!",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TIME_WIZARD)));

        // Case 4: Remove Fissure from hand -> NO clean removal available against Summoned Skull (2500) ->
        // NOW Time Wizard SHOULD fire in MR1 summon-priority (0) AND in IDLECMD (5)!
        state.hand[0].clear();
        assertEquals("Against unbeatable Summoned Skull with no clean removal, Time Wizard SHOULD activate in priority (0)!",
                0, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TIME_WIZARD)));
        RpgAiStrategy.IdleCmdPrompt wizIdle = new RpgAiStrategy.IdleCmdPrompt();
        wizIdle.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.TIME_WIZARD, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        wizIdle.canBattle = true;
        wizIdle.canEnd = true;
        assertEquals("Against unbeatable Summoned Skull with no clean removal, Time Wizard SHOULD activate in IDLECMD (5)!",
                5, strategy.chooseIdleCmd(wizIdle));

        // Case 5: AI controls Red-Eyes (2400) + Time Wizard (500) vs opponent's Gemini Elf (1900) ->
        // AI already dominates the board -> MUST NOT risk blowing up Red-Eyes!
        state.mzone[1][2] = null;
        placeMonster(state, 0, 1, RED_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 2400, 2000);
        placeMonster(state, 1, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        assertEquals("When Red-Eyes (2400) already beats Gemini Elf (1900), Time Wizard MUST NOT gamble in chain (-1)!",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TIME_WIZARD)));
        assertEquals("When Red-Eyes (2400) already beats Gemini Elf (1900), AI enters Battle (6) instead of gambling Time Wizard!",
                6, strategy.chooseIdleCmd(wizIdle));

        // Case 6: Suicidal backfire guard — AI has Red-Eyes (2400) + Time Wizard (500) at 1200 LP
        // vs lone Summoned Skull (2500): backfire = 1450 >= 1200, while opponent's attack only deals 100 dmg ->
        // MUST NOT suicide-roll!
        state.lp[0] = 1200;
        state.mzone[1][2] = null;
        placeMonster(state, 1, 2, RpgAiCardKnowledge.SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        assertEquals("When backfire (1450) is self-lethal at 1200 LP and opponent is NOT threatening lethal, MUST NOT gamble (-1)!",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.TIME_WIZARD)));

        // Case 7: Summon decision from hand vs unbeatable Boss (Summoned Skull 2500) when AI has
        // Time Wizard + Armored Lizard (1500/1200) at 5500 LP -> SHOULD Normal Summon Time Wizard (index 0 -> 0) to gamble!
        state.lp[0] = 5500;
        state.mzone[0][1] = null;
        state.mzone[0][2] = null;
        RpgAiStrategy.IdleCmdPrompt gambleSummon = new RpgAiStrategy.IdleCmdPrompt();
        gambleSummon.summonable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.TIME_WIZARD, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        gambleSummon.summonable.add(new RpgAiStrategy.CmdEntry(
                ARMORED_LIZARD, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        gambleSummon.msetable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.TIME_WIZARD, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        gambleSummon.msetable.add(new RpgAiStrategy.CmdEntry(
                ARMORED_LIZARD, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        gambleSummon.canBattle = true;
        gambleSummon.canEnd = true;
        assertEquals("Against unbeatable Summoned Skull with only Armored Lizard & Time Wizard, SHOULD Normal Summon Time Wizard (0)!",
                0, strategy.chooseIdleCmd(gambleSummon));

        // Case 8: Exact lethal on empty opponent board (opp LP 400 <= 500) -> SHOULD Normal Summon Time Wizard (0)!
        state.mzone[1][2] = null;
        state.lp[1] = 400;
        assertEquals("On empty opponent board with 400 LP, SHOULD Normal Summon Time Wizard (0) for exact lethal!",
                0, strategy.chooseIdleCmd(emptyBoardPrompt));

        // Case 9: Cannon Soldier MR1 Ignition Priority guard — MUST NOT blindly tribute itself on summon
        // when non-lethal (8000 LP), SHOULD fire immediately for lethal (500 LP)!
        state.lp[1] = 8000;
        placeMonster(state, 0, 2, RpgAiCardKnowledge.CANNON_SOLDIER, RpgAiDuelState.POS_FACEUP_ATTACK, 1400, 1300);
        assertEquals("Cannon Soldier MR1 priority MUST NOT blindly tribute itself when non-lethal (-1)!",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.CANNON_SOLDIER)));
        state.lp[1] = 500;
        assertEquals("Cannon Soldier MR1 priority SHOULD fire immediately (0) when lethal!",
                0, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.CANNON_SOLDIER)));
    }

    @Test
    public void mirrorWallUpkeepAndCannonSoldierPostBattleLethalStrategy() {
        final int WATER_OMOTICS = 2483611;   // 1400/1200 (or 1600 via equip/test)
        final int SKY_SCOUT = 74029853;      // 1800/600 (Sky Scout / Harpie's Brother)
        final int AXE_RAIDER = 48305365;     // 1700/1150
        final int GIANT_SOLDIER = 13039848;  // 1300/2000

        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-11-18");
        state.myProtocolPlayer = 0;
        state.turnCount = 3;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_STANDBY;
        state.lp[0] = 8000;
        state.lp[1] = 7250;
        RpgAiStrategy strategy = new RpgAiStrategy(state, null, "EQUIP_LIGHT_EARTH");

        // Helper prompt for Mirror Wall Standby Phase 2000 LP maintenance: aux.Stringid(22359980, 0)
        ByteBuffer mirrorWallUpkeep = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN);
        mirrorWallUpkeep.put((byte) 0).putInt(RpgAiCardKnowledge.MIRROR_WALL << 4);
        mirrorWallUpkeep.flip();

        // Case 1 (Exact log T3[SP]): Opponent board is EMPTY -> MUST decline 2000 LP upkeep (0)!
        placeMonster(state, 0, 2, WATER_OMOTICS, RpgAiDuelState.POS_FACEUP_ATTACK, 1600, 1200);
        assertEquals("Mirror Wall upkeep MUST be declined (0) when opponent controls 0 monsters!",
                0, strategy.chooseYesNo(mirrorWallUpkeep));

        // Case 2 (Exact log T5[SP]): Opponent only has face-down Giant Soldier -> MUST decline (0)!
        placeMonster(state, 1, 2, GIANT_SOLDIER, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1300, 2000);
        mirrorWallUpkeep.rewind();
        assertEquals("Mirror Wall upkeep MUST be declined (0) when opponent only has a Set monster!",
                0, strategy.chooseYesNo(mirrorWallUpkeep));

        // Case 3 (Exact log T7[SP]): Opponent only has face-up DEF Giant Soldier (1300/2000) vs AI's 1850 -> decline (0)!
        state.mzone[1][2] = null;
        placeMonster(state, 0, 1, SKY_SCOUT, RpgAiDuelState.POS_FACEUP_ATTACK, 1850, 600);
        placeMonster(state, 1, 2, GIANT_SOLDIER, RpgAiDuelState.POS_FACEUP_DEFENSE, 1300, 2000);
        mirrorWallUpkeep.rewind();
        assertEquals("Mirror Wall upkeep MUST be declined (0) when opponent only has a DEF wall weaker than our field!",
                0, strategy.chooseYesNo(mirrorWallUpkeep));

        // Case 4: Opponent has 3000 ATK Blue-Eyes vs our 1850, LP 6000, NO removal in hand -> SHOULD pay (1)!
        state.lp[0] = 6000;
        state.mzone[1][2] = null;
        placeMonster(state, 1, 2, RpgAiCardKnowledge.BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        mirrorWallUpkeep.rewind();
        assertEquals("Mirror Wall upkeep SHOULD be paid (1) at 6000 LP against unbeatable 3000 Blue-Eyes with no removal!",
                1, strategy.chooseYesNo(mirrorWallUpkeep));

        // Case 5: Same Blue-Eyes, but AI holds Fissure in hand -> decline (0), kill it for free in Main 1!
        addHandCard(state, RpgAiCardKnowledge.FISSURE);
        mirrorWallUpkeep.rewind();
        assertEquals("Mirror Wall upkeep MUST be declined (0) when Fissure in hand answers Blue-Eyes for free!",
                0, strategy.chooseYesNo(mirrorWallUpkeep));

        // Case 6: No Fissure, but LP is 2500 (< 3500) -> decline (0) instead of dropping to 500 LP!
        state.hand[0].clear();
        state.lp[0] = 2500;
        mirrorWallUpkeep.rewind();
        assertEquals("Mirror Wall upkeep MUST be declined (0) when LP < 3500!",
                0, strategy.chooseYesNo(mirrorWallUpkeep));

        // Case 7: Mirror Wall activation on attack — fire when 1700 Axe Raider attacks 1600 Water Omotics,
        // PASS when weak 1200 attacks our 2500 Summoned Skull!
        state.turnPlayer = 1;
        state.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        state.mzone[1][2] = null;
        placeMonster(state, 1, 2, AXE_RAIDER, RpgAiDuelState.POS_FACEUP_ATTACK, 1700, 1150);
        state.lastAttackerLocalCtrl = 1;
        state.lastAttackerSeq = 2;
        state.lastDefenderLocalCtrl = 0;
        state.lastDefenderSeq = 2; // Water Omotics (1600)
        assertEquals("Mirror Wall SHOULD activate (0) when 1700 Axe Raider attacks 1600 Water Omotics!",
                0, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MIRROR_WALL)));
        state.mzone[0][2] = null;
        placeMonster(state, 0, 2, RpgAiCardKnowledge.SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        assertEquals("Mirror Wall MUST NOT waste itself (-1) when 1700 Axe Raider attacks our 2500 Summoned Skull!",
                -1, strategy.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MIRROR_WALL)));

        // Case 8 (Exact log T7[BP] end): Mai finished attacks, Joey is at 600 LP, Mai controls
        // Sky Scout (2250) + Water Omotics (1600) + Cannon Soldier (1400), normalSummonedThisTurn = true, 0 traps.
        // AI MUST enter Main Phase 2 (2) instead of End Phase (3) to finish lethal with Cannon Soldier!
        state.reset();
        state.myProtocolPlayer = 0;
        state.turnCount = 7;
        state.turnPlayer = 0;
        state.phase = RpgAiDuelState.PHASE_BATTLE;
        state.normalSummonedThisTurn = true;
        state.lp[0] = 7850;
        state.lp[1] = 600;
        placeMonster(state, 0, 0, RpgAiCardKnowledge.CANNON_SOLDIER, RpgAiDuelState.POS_FACEUP_ATTACK, 1400, 1300);
        placeMonster(state, 0, 1, SKY_SCOUT, RpgAiDuelState.POS_FACEUP_ATTACK, 2250, 600);
        placeMonster(state, 0, 2, WATER_OMOTICS, RpgAiDuelState.POS_FACEUP_ATTACK, 1600, 1200);
        RpgAiStrategy.BattleCmdPrompt endOfBp = new RpgAiStrategy.BattleCmdPrompt();
        endOfBp.canMain2 = true;
        endOfBp.canEnd = true;
        assertEquals("With Cannon Soldier + 3 monsters vs 600 LP, AI MUST enter Main Phase 2 (2) for burn lethal!",
                2, strategy.chooseBattleCmd(endOfBp));

        // Case 9: In T7[M2], AI fires Cannon Soldier (5) and MUST tribute another monster (Water Omotics, idx 2),
        // NEVER Cannon Soldier itself (idx 0, despite 1400 being the lowest ATK on board)!
        state.phase = RpgAiDuelState.PHASE_MAIN2;
        RpgAiStrategy.IdleCmdPrompt m2Lethal = new RpgAiStrategy.IdleCmdPrompt();
        m2Lethal.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.CANNON_SOLDIER, 0, 0, RpgAiDuelState.LOC_MZONE, 0, 0, 0, 0));
        m2Lethal.canEnd = true;
        assertEquals("In Main Phase 2 with 600 LP left, AI MUST activate Cannon Soldier (5) for lethal!",
                5, strategy.chooseIdleCmd(m2Lethal));

        ByteBuffer releaseSel = ByteBuffer.allocate(5 + 3 * 8).order(ByteOrder.LITTLE_ENDIAN);
        releaseSel.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 3);
        // idx 0: Cannon Soldier (1400, lowest ATK!)
        releaseSel.putInt(RpgAiCardKnowledge.CANNON_SOLDIER)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 0).put((byte) 0);
        // idx 1: Sky Scout (2250)
        releaseSel.putInt(SKY_SCOUT)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 1).put((byte) 0);
        // idx 2: Water Omotics (1600)
        releaseSel.putInt(WATER_OMOTICS)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0);
        releaseSel.flip();
        byte[] releaseResp = strategy.chooseSelectCard(releaseSel);
        assertEquals("Cannon Soldier MUST tribute another monster (Water Omotics idx 2), NEVER itself (idx 0)!",
                2, releaseResp[1] & 0xFF);
    }

    @Test
    public void roundRobinAuditRegressionGuards() {
        final int SUMMONED_SKULL = 70781052;
        final int GEMINI_ELF = 69140098;
        final int MYSTICAL_ELF = 15025844;
        final int HITOTSU_ME_GIANT = 76184692;
        final int SILVER_FANG = 90357090;

        // 1) Metalmorph / Reinforcements MUST NEVER activate when AI only controls a face-down monster
        //    (otherwise ocgcore forces equipping the opponent's face-up monster!).
        RpgAiDuelState s1 = new RpgAiDuelState(catalog, tributeRule, "1999-12-09");
        s1.myProtocolPlayer = 0;
        s1.turnPlayer = 1;
        s1.turnCount = 6;
        s1.phase = RpgAiDuelState.PHASE_BATTLE;
        s1.lastAttackerLocalCtrl = 1;
        s1.lastAttackerSeq = 2;
        s1.lastDefenderLocalCtrl = 0;
        s1.lastDefenderSeq = 2;
        placeMonster(s1, 0, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1900, 900);
        placeMonster(s1, 1, 2, SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        RpgAiStrategy strat1 = new RpgAiStrategy(s1, null, "EQUIP_LIGHT_EARTH");

        ByteBuffer metalChain = ByteBuffer.allocate(11 + 14).order(ByteOrder.LITTLE_ENDIAN);
        metalChain.put((byte) 0).put((byte) 1).put((byte) 0).putInt(0).putInt(0);
        metalChain.put((byte) 0).put((byte) 0)
                .putInt(RpgAiCardKnowledge.METALMORPH)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_SZONE).put((byte) 2).put((byte) 0)
                .putInt(0);
        metalChain.flip();
        assertEquals("Metalmorph MUST NOT activate when AI only has a face-down monster!",
                -1, strat1.chooseChain(metalChain));

        // 2) Kunai with Chain chooseOption MUST select index 2 (BOTH DEF-switch and +500 ATK equip) when 3 modes exist.
        ByteBuffer optBuf = ByteBuffer.allocate(2 + 12).order(ByteOrder.LITTLE_ENDIAN);
        optBuf.put((byte) 0).put((byte) 3);
        optBuf.putInt((RpgAiCardKnowledge.KUNAI_WITH_CHAIN << 4));
        optBuf.putInt((RpgAiCardKnowledge.KUNAI_WITH_CHAIN << 4) + 1);
        optBuf.putInt((RpgAiCardKnowledge.KUNAI_WITH_CHAIN << 4) + 2);
        optBuf.flip();
        assertEquals("Kunai with Chain should choose index 2 (both effects) when 3 options are offered!",
                2, strat1.chooseOption(optBuf));

        // 3) Dark Hole MUST NOT destroy AI's own impenetrable 2000-DEF wall (Mystical Elf) vs 1200 ATK attacker,
        //    nor destroy AI's own face-up DEF-switched Summoned Skull (2500/1200) vs 1500 ATK attacker!
        RpgAiDuelState s3 = new RpgAiDuelState(catalog, noTributeRule, "1999-03-27");
        s3.myProtocolPlayer = 0;
        s3.turnPlayer = 0;
        s3.turnCount = 5;
        s3.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s3, 0, 2, MYSTICAL_ELF, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 800, 2000);
        placeMonster(s3, 1, 2, HITOTSU_ME_GIANT, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 1000);
        RpgAiStrategy strat3 = new RpgAiStrategy(s3, null, "BURN_WALL");
        RpgAiStrategy.IdleCmdPrompt dhWallPrompt = new RpgAiStrategy.IdleCmdPrompt();
        dhWallPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.DARK_HOLE, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        dhWallPrompt.canBattle = true;
        dhWallPrompt.canEnd = true;
        assertEquals("Dark Hole MUST NOT blow up own 2000-DEF Mystical Elf vs 1200 ATK attacker (end=7)!",
                7, strat3.chooseIdleCmd(dhWallPrompt));

        // Face-up DEF-switched Summoned Skull (2500/1200) vs 1500 ATK
        s3.mzone[0][2] = null;
        placeMonster(s3, 0, 2, SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_DEFENSE, 2500, 1200);
        s3.mzone[1][2].atk = 1500;
        assertEquals("Dark Hole MUST NOT blow up own face-up DEF-switched Summoned Skull (2500) vs 1500 ATK!",
                7, strat3.chooseIdleCmd(dhWallPrompt));

        // 4) Bluff-set Sparks in LOC_SZONE MUST NOT be flipped immediately for non-lethal 200 burn!
        RpgAiDuelState s4 = new RpgAiDuelState(catalog, noTributeRule, "1999-03-01");
        s4.myProtocolPlayer = 0;
        s4.turnPlayer = 0;
        s4.turnCount = 3;
        s4.phase = RpgAiDuelState.PHASE_MAIN1;
        s4.lp[0] = 8000;
        s4.lp[1] = 8000;
        RpgAiDuelState.CardSlot setSparks = new RpgAiDuelState.CardSlot();
        setSparks.code = RpgAiCardKnowledge.SPARKS;
        setSparks.controller = 0;
        setSparks.location = RpgAiDuelState.LOC_SZONE;
        setSparks.sequence = 2;
        setSparks.position = RpgAiDuelState.POS_FACEDOWN_DEFENSE;
        s4.szone[0][2] = setSparks;
        RpgAiStrategy strat4 = new RpgAiStrategy(s4, null, "NOVICE_NR");
        RpgAiStrategy.IdleCmdPrompt sparksPrompt = new RpgAiStrategy.IdleCmdPrompt();
        sparksPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.SPARKS, 0, 0, RpgAiDuelState.LOC_SZONE, 2, 0, 0, 0));
        sparksPrompt.canEnd = true;
        assertEquals("Bluff-set Sparks in S/T zone MUST NOT be flipped for non-lethal 200 burn (7)!",
                7, strat4.chooseIdleCmd(sparksPrompt));

        // 5) Swords of Revealing Light MUST NOT be wasted when AI already strictly dominates board at healthy LP!
        RpgAiDuelState s5 = new RpgAiDuelState(catalog, noTributeRule, "1999-03-27");
        s5.myProtocolPlayer = 0;
        s5.turnPlayer = 0;
        s5.turnCount = 7;
        s5.phase = RpgAiDuelState.PHASE_MAIN1;
        s5.lp[0] = 7500;
        placeMonster(s5, 0, 2, RpgAiCardKnowledge.BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        placeMonster(s5, 1, 2, SILVER_FANG, RpgAiDuelState.POS_FACEUP_DEFENSE, 1200, 800);
        RpgAiStrategy strat5 = new RpgAiStrategy(s5, null, "BURN_WALL");
        RpgAiStrategy.IdleCmdPrompt swordsDomPrompt = new RpgAiStrategy.IdleCmdPrompt();
        swordsDomPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        swordsDomPrompt.canBattle = true;
        swordsDomPrompt.canEnd = true;
        assertEquals("Dominating board (3000 vs 1200/800 at 7500 LP) MUST enter BP (6), NOT waste Swords!",
                6, strat5.chooseIdleCmd(swordsDomPrompt));

        // 6) Stop Defense in post-Vol.3 Flip era MUST NOT blind-flip a face-down monster,
        //    but SHOULD flip a known face-up 2000-DEF Mystical Elf when AI controls Gemini Elf (1900)!
        RpgAiDuelState s6 = new RpgAiDuelState(catalog, tributeRule, "1999-06-21");
        s6.myProtocolPlayer = 0;
        s6.turnPlayer = 0;
        s6.turnCount = 4;
        s6.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s6, 0, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        placeMonster(s6, 1, 2, RpgAiCardKnowledge.MAN_EATER_BUG, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 450, 600);
        RpgAiStrategy strat6 = new RpgAiStrategy(s6, null, "LOWER_BEAT");
        RpgAiStrategy.IdleCmdPrompt stopDefPrompt = new RpgAiStrategy.IdleCmdPrompt();
        stopDefPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.STOP_DEFENSE, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        stopDefPrompt.canBattle = true;
        stopDefPrompt.canEnd = true;
        assertEquals("In Flip era, Stop Defense MUST NOT blind-flip unknown face-down monster -> enter BP (6)!",
                6, strat6.chooseIdleCmd(stopDefPrompt));

        s6.mzone[1][2] = null;
        placeMonster(s6, 1, 2, MYSTICAL_ELF, RpgAiDuelState.POS_FACEUP_DEFENSE, 800, 2000);
        assertEquals("Against face-up 800/2000 Mystical Elf with 1900 ATK on field, MUST activate Stop Defense (5)!",
                5, strat6.chooseIdleCmd(stopDefPrompt));

        // 7) RpgAiDuelState.onSet MUST mark normalSummonedThisTurn = true when AI Normal Sets a monster!
        RpgAiDuelState s7 = new RpgAiDuelState(catalog, tributeRule, "1999-12-18");
        s7.myProtocolPlayer = 0;
        s7.turnPlayer = 0;
        s7.turnCount = 3;
        s7.normalSummonedThisTurn = false;
        ByteBuffer setBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        setBuf.putInt(RpgAiCardKnowledge.WALL_OF_ILLUSION)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2)
                .put((byte) RpgAiDuelState.POS_FACEDOWN_DEFENSE);
        setBuf.flip();
        s7.onSet(setBuf);
        assertTrue("Setting a monster on AI's own turn MUST set normalSummonedThisTurn = true!",
                s7.normalSummonedThisTurn);

        // 8) Change of Heart target priority MUST prefer opponent's face-down monster (idx 1) over
        //    weak already-flipped 300-ATK Magician of Faith (idx 0) even before AI has Normal Summoned!
        RpgAiDuelState s8 = new RpgAiDuelState(catalog, tributeRule, "1999-12-09");
        s8.myProtocolPlayer = 0;
        s8.turnPlayer = 0;
        s8.turnCount = 4;
        s8.phase = RpgAiDuelState.PHASE_MAIN1;
        s8.lastActivatingCode = RpgAiCardKnowledge.CHANGE_OF_HEART;
        placeMonster(s8, 1, 1, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEUP_ATTACK, 300, 400);
        placeMonster(s8, 1, 2, MYSTICAL_ELF, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 800, 2000);
        RpgAiStrategy strat8 = new RpgAiStrategy(s8, null, "EQUIP_LIGHT_EARTH");
        ByteBuffer cohSel = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        cohSel.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 2);
        cohSel.putInt(RpgAiCardKnowledge.MAGICIAN_OF_FAITH).put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 1).put((byte) 0);
        cohSel.putInt(0).put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0);
        cohSel.flip();
        byte[] cohResp = strat8.chooseSelectCard(cohSel);
        assertEquals("Change of Heart MUST target face-down blocker (idx 1) over 300-ATK Magician of Faith (idx 0)!",
                1, cohResp[1] & 0xFF);

        // 9) Vol.1 era (eraEstimatedFaceDownDef = 900 -> threshold 1000): a 1200 ATK beater MUST enter BP (6)
        //    to attack opponent's face-down instead of refusing due to a hardcoded 1450 threshold!
        RpgAiDuelState s9 = new RpgAiDuelState(catalog, noTributeRule, "1999-02-04");
        s9.myProtocolPlayer = 0;
        s9.turnPlayer = 0;
        s9.turnCount = 3;
        s9.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s9, 0, 2, SILVER_FANG, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 800);
        placeMonster(s9, 1, 2, HITOTSU_ME_GIANT, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1200, 1000);
        RpgAiStrategy strat9 = new RpgAiStrategy(s9, null, "NOVICE_NR");
        RpgAiStrategy.IdleCmdPrompt vol1BpPrompt = new RpgAiStrategy.IdleCmdPrompt();
        vol1BpPrompt.canBattle = true;
        vol1BpPrompt.canEnd = true;
        assertEquals("In Vol.1 era, 1200 ATK monster MUST enter Battle Phase (6) against face-down monster!",
                6, strat9.chooseIdleCmd(vol1BpPrompt));

        // 10) Stolen equal-ATK monster (1500 vs 1500) MUST enter Battle Phase (6) to crash-trade!
        RpgAiDuelState s10 = new RpgAiDuelState(catalog, tributeRule, "1999-08-26");
        s10.myProtocolPlayer = 0;
        s10.turnPlayer = 0;
        s10.turnCount = 4;
        s10.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s10, 0, 2, 1500, RpgAiDuelState.POS_FACEUP_ATTACK, 1500, 1000);
        s10.mzone[0][2].owner = 1;
        s10.mzone[0][2].temporaryControl = true;
        placeMonster(s10, 1, 2, 1501, RpgAiDuelState.POS_FACEUP_ATTACK, 1500, 1000);
        RpgAiStrategy strat10 = new RpgAiStrategy(s10, null, "GOOD_STUFF");
        assertEquals("Stolen 1500 ATK monster MUST enter Battle Phase (6) to crash-trade into opponent's 1500 ATK!",
                6, strat10.chooseIdleCmd(vol1BpPrompt));
    }

    @Test
    public void canonDuelAuditRegressionGuards() {
        final int HARPIE_LADY = RpgAiCardKnowledge.HARPIE_LADY;
        final int BLUE_WINGED_CROWN = 41396436; // Winged Beast 1600/1200 (NOT Harpie Lady)
        final int SUMMONED_SKULL = RpgAiCardKnowledge.SUMMONED_SKULL;
        final int GIANT_SOLDIER = 13039848;     // 1300/2000

        // 1) Cyber Shield only equips Harpie Lady / Harpie Lady Sisters; 7 Completed only equips Machine (0x20)
        assertTrue(RpgAiCardKnowledge.canEquipTarget(RpgAiCardKnowledge.CYBER_SHIELD, HARPIE_LADY, 0x08, 0x200));
        assertFalse("Cyber Shield MUST NOT treat non-Harpie Winged Beast as valid target!",
                RpgAiCardKnowledge.canEquipTarget(RpgAiCardKnowledge.CYBER_SHIELD, BLUE_WINGED_CROWN, 0x08, 0x200));
        assertTrue(RpgAiCardKnowledge.canEquipTarget(RpgAiCardKnowledge.SEVEN_COMPLETED, 7359741, 0x20, 0x20));
        assertFalse(RpgAiCardKnowledge.canEquipTarget(RpgAiCardKnowledge.SEVEN_COMPLETED, HARPIE_LADY, 0x08, 0x200));

        // 2) Fortress Whale's Oath (Ritual Spell) activates even on Turn 1 / empty opponent board!
        RpgAiDuelState s2 = new RpgAiDuelState(catalog, tributeRule, "1999-12-01");
        s2.myProtocolPlayer = 0;
        s2.turnPlayer = 0;
        s2.turnCount = 1;
        s2.phase = RpgAiDuelState.PHASE_MAIN1;
        RpgAiStrategy strat2 = new RpgAiStrategy(s2, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt ritualPrompt = new RpgAiStrategy.IdleCmdPrompt();
        ritualPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.FORTRESS_WHALES_OATH, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        ritualPrompt.canEnd = true;
        assertEquals("Ritual Spell MUST activate on empty opponent board (5)!",
                5, strat2.chooseIdleCmd(ritualPrompt));

        // 3) Classic Field Spell (Umi) activates when beneficial and NEVER overwrites own identical active Umi!
        RpgAiDuelState s3 = new RpgAiDuelState(catalog, tributeRule, "1999-12-01");
        s3.myProtocolPlayer = 0;
        s3.turnPlayer = 0;
        s3.turnCount = 2;
        s3.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s3, 0, 2, 62337487, RpgAiDuelState.POS_FACEUP_ATTACK, 2350, 2150); // Fortress Whale (Fish)
        s3.mzone[0][2].race = 0x20000;
        RpgAiStrategy strat3 = new RpgAiStrategy(s3, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt umiPrompt = new RpgAiStrategy.IdleCmdPrompt();
        umiPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.UMI, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        umiPrompt.canBattle = true;
        umiPrompt.canEnd = true;
        assertEquals("Umi SHOULD activate when boosting our Fish monster (5)!",
                5, strat3.chooseIdleCmd(umiPrompt));
        // Once Umi is already active in szone[0][5], do NOT overwrite it with a 2nd Umi -> go Battle Phase (6)!
        RpgAiDuelState.CardSlot activeUmi = new RpgAiDuelState.CardSlot();
        activeUmi.code = RpgAiCardKnowledge.UMI;
        activeUmi.controller = 0;
        activeUmi.location = RpgAiDuelState.LOC_SZONE;
        activeUmi.sequence = 5;
        activeUmi.position = RpgAiDuelState.POS_FACEUP_ATTACK;
        activeUmi.type = RpgAiDuelState.TYPE_SPELL | RpgAiDuelState.TYPE_FIELD;
        s3.szone[0][5] = activeUmi;
        assertEquals("Already-active Umi MUST NOT be overwritten by a 2nd Umi (go BP = 6)!",
                6, strat3.chooseIdleCmd(umiPrompt));

        // 4) Shield & Sword activates in Main 1 when swapping ATK/DEF lets Giant Soldier (1300/2000 -> 2000/1300)
        //    beat Summoned Skull (2500/1200 -> 1200/2500), and NEVER activates in Main 2!
        RpgAiDuelState s4 = new RpgAiDuelState(catalog, tributeRule, "1999-12-01");
        s4.myProtocolPlayer = 0;
        s4.turnPlayer = 0;
        s4.turnCount = 4;
        s4.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s4, 0, 2, GIANT_SOLDIER, RpgAiDuelState.POS_FACEUP_ATTACK, 1300, 2000);
        placeMonster(s4, 1, 2, SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        RpgAiStrategy strat4 = new RpgAiStrategy(s4, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt ssPrompt = new RpgAiStrategy.IdleCmdPrompt();
        ssPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.SHIELD_AND_SWORD, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        ssPrompt.canBattle = true;
        ssPrompt.canEnd = true;
        assertEquals("Shield & Sword MUST activate in M1 when swapping lets 1300/2000 kill 2500/1200 (5)!",
                5, strat4.chooseIdleCmd(ssPrompt));
        s4.phase = RpgAiDuelState.PHASE_MAIN2;
        ssPrompt.canBattle = false;
        assertEquals("Shield & Sword MUST NOT activate in Main 2 (7)!",
                7, strat4.chooseIdleCmd(ssPrompt));

        // 5) Kuriboh chain discipline: decline against 300 ATK poke at 8000 LP, activate against 2500 ATK direct attack!
        RpgAiDuelState s5 = new RpgAiDuelState(catalog, tributeRule, "1999-12-18");
        s5.myProtocolPlayer = 0;
        s5.turnPlayer = 1;
        s5.turnCount = 4;
        s5.phase = RpgAiDuelState.PHASE_DAMAGE_CAL;
        s5.lp[0] = 8000;
        placeMonster(s5, 1, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEUP_ATTACK, 300, 400);
        s5.lastAttackerLocalCtrl = 1;
        s5.lastAttackerSeq = 2;
        s5.lastDefenderLocalCtrl = -1;
        s5.lastDefenderSeq = -1;
        RpgAiStrategy strat5 = new RpgAiStrategy(s5, null, "GOOD_STUFF");
        ByteBuffer kuriChain = ByteBuffer.allocate(11 + 14).order(ByteOrder.LITTLE_ENDIAN);
        kuriChain.put((byte) 0).put((byte) 1).put((byte) 0).putInt(0).putInt(0);
        kuriChain.put((byte) 0).put((byte) 0)
                .putInt(RpgAiCardKnowledge.KURIBOH)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) 0).put((byte) 0)
                .putInt(0);
        kuriChain.flip();
        assertEquals("Kuriboh MUST NOT be wasted against a 300 ATK poke at 8000 LP (-1)!",
                -1, strat5.chooseChain(kuriChain));
        s5.mzone[1][2].atk = 2500;
        kuriChain.rewind();
        assertEquals("Kuriboh MUST discard against a 2500 ATK direct attack (0)!",
                0, strat5.chooseChain(kuriChain));

        // 6) MSG_CARD_TARGET tracks opponent's Spellbinding Circle so AI never equips the locked monster!
        RpgAiDuelState s6 = new RpgAiDuelState(catalog, tributeRule, "1999-12-18");
        s6.myProtocolPlayer = 0;
        s6.turnPlayer = 0;
        s6.turnCount = 3;
        s6.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s6, 0, 2, HARPIE_LADY, RpgAiDuelState.POS_FACEUP_ATTACK, 1300, 1400);
        placeMonster(s6, 0, 1, RpgAiCardKnowledge.HARPIE_LADY_SISTERS, RpgAiDuelState.POS_FACEUP_DEFENSE, 1950, 2100);
        placeMonster(s6, 1, 2, 1600, RpgAiDuelState.POS_FACEUP_ATTACK, 1600, 1000);
        RpgAiDuelState.CardSlot oppCircle = new RpgAiDuelState.CardSlot();
        oppCircle.code = RpgAiCardKnowledge.SPELLBINDING_CIRCLE;
        oppCircle.controller = 1;
        oppCircle.location = RpgAiDuelState.LOC_SZONE;
        oppCircle.sequence = 2;
        oppCircle.position = RpgAiDuelState.POS_FACEUP_ATTACK;
        oppCircle.type = RpgAiDuelState.TYPE_TRAP;
        s6.szone[1][2] = oppCircle;
        ByteBuffer ctBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        ctBuf.put((byte) 1).put((byte) RpgAiDuelState.LOC_SZONE).put((byte) 2).put((byte) 0)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0);
        ctBuf.flip();
        s6.onCardTarget(ctBuf);
        assertTrue("onCardTarget MUST mark targeted monster as attack-locked!",
                s6.isAttackLockedByOppTrap(s6.mzone[0][2]));
        RpgAiStrategy strat6 = new RpgAiStrategy(s6, null, "EQUIP_LIGHT_EARTH");
        RpgAiStrategy.IdleCmdPrompt eqLockedPrompt = new RpgAiStrategy.IdleCmdPrompt();
        eqLockedPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.FOLLOW_WIND, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        eqLockedPrompt.canBattle = true;
        eqLockedPrompt.canEnd = true;
        assertEquals("AI MUST NOT equip a Spellbinding-Circle-locked monster (End Phase = 7)!",
                7, strat6.chooseIdleCmd(eqLockedPrompt));

        // 7) Brain Control respects face-up-only targeting: never fires trying to steal a face-down
        //    when opponent's only face-up monster is a 300 ATK Magician of Faith!
        RpgAiDuelState s7 = new RpgAiDuelState(catalog, tributeRule, "1999-12-18");
        s7.myProtocolPlayer = 0;
        s7.turnPlayer = 0;
        s7.turnCount = 4;
        s7.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s7, 0, 2, 5405694, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500); // Black Luster Soldier
        placeMonster(s7, 1, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEUP_ATTACK, 300, 400);
        placeMonster(s7, 1, 1, RpgAiCardKnowledge.SANGAN, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1000, 600);
        RpgAiStrategy strat7 = new RpgAiStrategy(s7, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt bcPrompt = new RpgAiStrategy.IdleCmdPrompt();
        bcPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.BRAIN_CONTROL, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        bcPrompt.canBattle = true;
        bcPrompt.canEnd = true;
        assertEquals("Brain Control MUST NOT fire for face-down-only steal when only face-up is 300 ATK (go BP = 6)!",
                6, strat7.chooseIdleCmd(bcPrompt));

        // 8) Magical Hats MUST NOT activate when our face-up ATK defender (1800) already beats attacker (1200)!
        RpgAiDuelState s8 = new RpgAiDuelState(catalog, tributeRule, "1999-12-18");
        s8.myProtocolPlayer = 0;
        s8.turnPlayer = 1;
        s8.turnCount = 4;
        s8.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        placeMonster(s8, 0, 2, 7359741, RpgAiDuelState.POS_FACEUP_ATTACK, 1850, 800);
        placeMonster(s8, 1, 2, 1200, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 1000);
        s8.lastAttackerLocalCtrl = 1;
        s8.lastAttackerSeq = 2;
        s8.lastDefenderLocalCtrl = 0;
        s8.lastDefenderSeq = 2;
        RpgAiStrategy strat8 = new RpgAiStrategy(s8, null, "GOOD_STUFF");
        ByteBuffer hatsChain = ByteBuffer.allocate(11 + 14).order(ByteOrder.LITTLE_ENDIAN);
        hatsChain.put((byte) 0).put((byte) 1).put((byte) 0).putInt(0).putInt(0);
        hatsChain.put((byte) 0).put((byte) 0)
                .putInt(RpgAiCardKnowledge.MAGICAL_HATS)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_SZONE).put((byte) 2).put((byte) 0)
                .putInt(0);
        hatsChain.flip();
        assertEquals("Magical Hats MUST NOT activate when defender (1850) already beats attacker (1200)!",
                -1, strat8.chooseChain(hatsChain));

        // 9) Hannibal Necromancer ignition in MSG_SELECT_CHAIN MUST NOT destroy own face-up Trap!
        RpgAiDuelState s9 = new RpgAiDuelState(catalog, tributeRule, "1999-12-18");
        s9.myProtocolPlayer = 0;
        s9.turnPlayer = 0;
        s9.turnCount = 4;
        s9.phase = RpgAiDuelState.PHASE_MAIN1;
        RpgAiDuelState.CardSlot myTrap = new RpgAiDuelState.CardSlot();
        myTrap.code = RpgAiCardKnowledge.MIRROR_WALL;
        myTrap.controller = 0;
        myTrap.location = RpgAiDuelState.LOC_SZONE;
        myTrap.sequence = 2;
        myTrap.position = RpgAiDuelState.POS_FACEUP_ATTACK;
        myTrap.type = RpgAiDuelState.TYPE_TRAP;
        s9.szone[0][2] = myTrap;
        RpgAiStrategy strat9 = new RpgAiStrategy(s9, null, "GOOD_STUFF");
        ByteBuffer hanniChain = ByteBuffer.allocate(11 + 14).order(ByteOrder.LITTLE_ENDIAN);
        hanniChain.put((byte) 0).put((byte) 1).put((byte) 0).putInt(0).putInt(0);
        hanniChain.put((byte) 0).put((byte) 0)
                .putInt(RpgAiCardKnowledge.HANNIBAL_NECROMANCER)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0)
                .putInt(0);
        hanniChain.flip();
        assertEquals("Hannibal Necromancer MUST NOT fire in chain when only AI controls a face-up Trap (-1)!",
                -1, strat9.chooseChain(hanniChain));
    }

    @Test
    public void aiRosterReviewAndMultiEraAuditGuards() {
        final int GEMINI_ELF = 69140098;
        final int EXODIA_HEAD = 33396948;
        final int EXODIA_RARM = 70903634;

        // 1) Waboku once-per-turn guard: after activating Waboku once in a turn, a 2nd Waboku chain
        //    on a later Battle Step of the same turn MUST pass (-1), and reset on next turn!
        RpgAiDuelState s1 = new RpgAiDuelState(catalog, tributeRule, "1999-12-16");
        s1.myProtocolPlayer = 0;
        s1.turnPlayer = 1;
        s1.turnCount = 4;
        s1.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        s1.lp[0] = 2000;
        placeMonster(s1, 1, 2, RpgAiCardKnowledge.SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        s1.lastAttackerLocalCtrl = 1;
        s1.lastAttackerSeq = 2;
        s1.lastDefenderLocalCtrl = -1;
        s1.lastDefenderSeq = -1;
        RpgAiStrategy strat1 = new RpgAiStrategy(s1, null, "EXODIA_DRAW");
        ByteBuffer wabokuChain = ByteBuffer.allocate(11 + 14).order(ByteOrder.LITTLE_ENDIAN);
        wabokuChain.put((byte) 0).put((byte) 1).put((byte) 0).putInt(0).putInt(0);
        wabokuChain.put((byte) 0).put((byte) 0)
                .putInt(RpgAiCardKnowledge.WABOKU)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_SZONE).put((byte) 2).put((byte) 0)
                .putInt(0);
        wabokuChain.flip();
        assertEquals("First Waboku against lethal 2500 direct attack SHOULD activate (0)!",
                0, strat1.chooseChain(wabokuChain));
        s1.wabokuActivatedThisTurn = true;
        wabokuChain.rewind();
        assertEquals("Second Waboku in the same turn MUST NOT double-activate (-1)!",
                -1, strat1.chooseChain(wabokuChain));
        ByteBuffer newTurn = ByteBuffer.allocate(1).put((byte) 1);
        newTurn.flip();
        s1.onNewTurn(newTurn);
        assertFalse("onNewTurn MUST reset wabokuActivatedThisTurn!", s1.wabokuActivatedThisTurn);

        // 2) Post-1999-12-20 errata Sangan/Witch discard protection:
        //    Graceful Charity MUST NOT discard Sangan (idx 0) over a normal monster (idx 1) after 1999-12-20,
        //    whereas pre-errata 1999-11-18 SHOULD still prefer discarding Sangan for free search!
        RpgAiDuelState s2Post = new RpgAiDuelState(catalog, tributeRule, "1999-12-20");
        s2Post.myProtocolPlayer = 0;
        s2Post.turnPlayer = 0;
        s2Post.turnCount = 3;
        s2Post.lastActivatingCode = RpgAiCardKnowledge.GRACEFUL_CHARITY;
        addHandCard(s2Post, RpgAiCardKnowledge.SANGAN);
        addHandCard(s2Post, GEMINI_ELF);
        RpgAiStrategy strat2Post = new RpgAiStrategy(s2Post, null, "EXODIA_DRAW");
        ByteBuffer discBuf = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        discBuf.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 2);
        discBuf.putInt(RpgAiCardKnowledge.SANGAN).put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) 0).put((byte) 0);
        discBuf.putInt(GEMINI_ELF).put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) 1).put((byte) 0);
        discBuf.flip();
        byte[] postResp = strat2Post.chooseSelectCard(discBuf);
        assertEquals("Post-errata 1999-12-20 Graceful Charity MUST NOT discard Sangan (idx 0), should discard Gemini Elf (idx 1)!",
                1, postResp[1] & 0xFF);

        RpgAiDuelState s2Pre = new RpgAiDuelState(catalog, tributeRule, "1999-11-18");
        s2Pre.myProtocolPlayer = 0;
        s2Pre.turnPlayer = 0;
        s2Pre.turnCount = 3;
        s2Pre.lastActivatingCode = RpgAiCardKnowledge.GRACEFUL_CHARITY;
        addHandCard(s2Pre, RpgAiCardKnowledge.SANGAN);
        addHandCard(s2Pre, GEMINI_ELF);
        RpgAiStrategy strat2Pre = new RpgAiStrategy(s2Pre, null, "EXODIA_DRAW");
        discBuf.rewind();
        byte[] preResp = strat2Pre.chooseSelectCard(discBuf);
        assertEquals("Pre-errata 1999-11-18 Graceful Charity SHOULD still discard Sangan (idx 0) to trigger search!",
                0, preResp[1] & 0xFF);

        // 3) Exodia Graceful Charity 2-fodder guard: holding 2 unique Exodia pieces + only 1 safe non-Exodia
        //    card MUST defer Graceful Charity (drawing 3 unique pieces would force discarding 1 piece!).
        RpgAiDuelState s3 = new RpgAiDuelState(catalog, tributeRule, "1999-12-20");
        s3.myProtocolPlayer = 0;
        s3.turnPlayer = 0;
        s3.turnCount = 5;
        s3.phase = RpgAiDuelState.PHASE_MAIN1;
        s3.deckCount[0] = 20;
        s3.lp[0] = 8000;
        addHandCard(s3, EXODIA_HEAD);
        addHandCard(s3, EXODIA_RARM);
        addHandCard(s3, RpgAiCardKnowledge.GRACEFUL_CHARITY);
        addHandCard(s3, RpgAiCardKnowledge.WABOKU);
        RpgAiStrategy strat3 = new RpgAiStrategy(s3, null, "EXODIA_DRAW");
        RpgAiStrategy.IdleCmdPrompt gracePrompt = new RpgAiStrategy.IdleCmdPrompt();
        gracePrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.GRACEFUL_CHARITY, 0, 0, RpgAiDuelState.LOC_HAND, 2, 0, 0, 0));
        gracePrompt.canEnd = true;
        assertEquals("Exodia with 2 unique pieces and only 1 safe discard MUST defer Graceful Charity (End = 7)!",
                7, strat3.chooseIdleCmd(gracePrompt));
        addHandCard(s3, GEMINI_ELF); // Now 2 safe non-Exodia cards -> 100% safe to activate!
        assertEquals("Exodia with 2 unique pieces and 2 safe discards SHOULD activate Graceful Charity (5)!",
                5, strat3.chooseIdleCmd(gracePrompt));

        // 4) Change of Heart DEF-position guard: face-up DEF Mask of Darkness (900/400) is NOT an Attack-Position
        //    attacker, so AI MUST NOT fire Change of Heart to steal opponent's lone face-down monster!
        RpgAiDuelState s4 = new RpgAiDuelState(catalog, tributeRule, "1999-11-18");
        s4.myProtocolPlayer = 0;
        s4.turnPlayer = 0;
        s4.turnCount = 6;
        s4.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s4, 0, 2, RpgAiCardKnowledge.MASK_OF_DARKNESS, RpgAiDuelState.POS_FACEUP_DEFENSE, 900, 400);
        placeMonster(s4, 1, 2, RpgAiCardKnowledge.MORPHING_JAR, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 700, 600);
        RpgAiStrategy strat4 = new RpgAiStrategy(s4, null, "HIGH_ATK");
        RpgAiStrategy.IdleCmdPrompt cohDefPrompt = new RpgAiStrategy.IdleCmdPrompt();
        cohDefPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.CHANGE_OF_HEART, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        cohDefPrompt.canBattle = true;
        cohDefPrompt.canEnd = true;
        assertEquals("With only a face-up DEF Mask of Darkness, MUST NOT waste Change of Heart on face-down (End = 7)!",
                7, strat4.chooseIdleCmd(cohDefPrompt));

        // 5) Swords of Revealing Light deferral when AI controls a temporarily stolen attacker:
        //    MUST enter Battle Phase (6) first instead of flipping opponent's face-down into a wall before attacking!
        RpgAiDuelState s5 = new RpgAiDuelState(catalog, tributeRule, "1999-12-16");
        s5.myProtocolPlayer = 0;
        s5.turnPlayer = 0;
        s5.turnCount = 5;
        s5.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s5, 0, 2, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, RpgAiDuelState.POS_FACEUP_ATTACK, 1100, 1200);
        s5.mzone[0][2].owner = 1;
        s5.mzone[0][2].temporaryControl = true;
        placeMonster(s5, 1, 2, RpgAiCardKnowledge.SANGAN, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1000, 600);
        RpgAiStrategy strat5 = new RpgAiStrategy(s5, null, "MILL_MORPHING");
        RpgAiStrategy.IdleCmdPrompt swordsStolenPrompt = new RpgAiStrategy.IdleCmdPrompt();
        swordsStolenPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        swordsStolenPrompt.canBattle = true;
        swordsStolenPrompt.canEnd = true;
        assertEquals("When controlling a temporarily stolen attacker with a profitable attack, MUST enter BP (6) before Swords!",
                6, strat5.chooseIdleCmd(swordsStolenPrompt));
    }

    @Test
    public void year2000PreErrataLuaAndAiDecisionsWorkProperly() {
        // 1) Pre-errata Lua patches for Year 2000 staples (Sinister Serpent 8131171, Imperial Order 61740673, Ring of Destruction 83555666)
        String lua2000 = cn.garymb.ygomobile.rpg.engine.RpgHistoricalLuaBuilder.buildScript(
                catalog.rules.get(catalog.rules.size() - 1), "2000-12-31");
        assertTrue("2000-12-31 Lua must patch pre-errata Sinister Serpent (8131171)", lua2000.contains("8131171"));
        assertTrue("2000-12-31 Lua must patch pre-errata Imperial Order (61740673)", lua2000.contains("61740673"));
        assertTrue("2000-12-31 Lua must patch pre-errata Ring of Destruction (83555666)", lua2000.contains("83555666"));

        // 2) Megamorph (22046459) must NOT be equipped to own monster when AI LP > Opponent LP (would halve ATK!)
        RpgAiDuelState s1 = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        s1.myProtocolPlayer = 0;
        s1.turnPlayer = 0;
        s1.turnCount = 4;
        s1.phase = RpgAiDuelState.PHASE_MAIN1;
        s1.lp[0] = 8000;
        s1.lp[1] = 4000;
        placeMonster(s1, 0, 2, RpgAiCardKnowledge.SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        addHandCard(s1, RpgAiCardKnowledge.MEGAMORPH);
        RpgAiStrategy strat1 = new RpgAiStrategy(s1, null, "HAND_CONTROL_GOODSTUFF");
        RpgAiStrategy.IdleCmdPrompt megaPrompt = new RpgAiStrategy.IdleCmdPrompt();
        megaPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.MEGAMORPH, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        megaPrompt.canBattle = true;
        megaPrompt.canEnd = true;
        assertEquals("When AI LP (8000) > Opp LP (4000), MUST NOT equip Megamorph to own monster (enter Battle = 6)!",
                6, strat1.chooseIdleCmd(megaPrompt));

        // When AI LP < Opp LP -> Megamorph DOUBLES ATK -> MUST activate Megamorph (5)!
        s1.lp[0] = 3000;
        s1.lp[1] = 8000;
        assertEquals("When AI LP (3000) < Opp LP (8000), SHOULD activate Megamorph (5) to double ATK!",
                5, strat1.chooseIdleCmd(megaPrompt));

        // 3) Imperial Order (61740673) Standby Phase upkeep (chooseYesNo): pay 700 LP when healthy & no power spells in hand, drop when low LP
        RpgAiDuelState s2 = new RpgAiDuelState(catalog, tributeRule, "2000-09-28");
        s2.myProtocolPlayer = 0;
        s2.turnPlayer = 0;
        s2.phase = RpgAiDuelState.PHASE_STANDBY;
        s2.lp[0] = 6000;
        s2.szone[0][2] = new RpgAiDuelState.CardSlot();
        s2.szone[0][2].code = RpgAiCardKnowledge.IMPERIAL_ORDER;
        s2.szone[0][2].position = RpgAiDuelState.POS_FACEUP;
        s2.szone[0][2].controller = 0;
        RpgAiStrategy strat2 = new RpgAiStrategy(s2, null, "HAND_CONTROL_GOODSTUFF");
        ByteBuffer ioBuf1 = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN)
                .put((byte) 0).putInt(RpgAiCardKnowledge.IMPERIAL_ORDER << 4);
        ioBuf1.flip();
        assertEquals("Should pay 700 LP to maintain Imperial Order at 6000 LP with no power spells in hand",
                1, strat2.chooseYesNo(ioBuf1));
        s2.lp[0] = 1200;
        ByteBuffer ioBuf2 = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN)
                .put((byte) 0).putInt(RpgAiCardKnowledge.IMPERIAL_ORDER << 4);
        ioBuf2.flip();
        assertEquals("Should NOT pay 700 LP for Imperial Order when LP is critically low (1200)",
                0, strat2.chooseYesNo(ioBuf2));

        // 4) Sinister Serpent (8131171) must be strongly preferred as discard fodder for Graceful Charity
        RpgAiDuelState s3 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        s3.myProtocolPlayer = 0;
        s3.turnPlayer = 0;
        s3.phase = RpgAiDuelState.PHASE_MAIN1;
        s3.lastActivatingCode = RpgAiCardKnowledge.GRACEFUL_CHARITY;
        s3.lastSelectHint = 501; // HINTMSG_DISCARD
        RpgAiStrategy strat3 = new RpgAiStrategy(s3, null, "HAND_CONTROL_GOODSTUFF");
        ByteBuffer selBuf = ByteBuffer.allocate(5 + 3 * 8).order(ByteOrder.LITTLE_ENDIAN);
        selBuf.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 3);
        selBuf.putInt(RpgAiCardKnowledge.RAIGEKI).put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) 0).put((byte) 0);
        selBuf.putInt(RpgAiCardKnowledge.SINISTER_SERPENT).put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) 1).put((byte) 0);
        selBuf.putInt(69140098).put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) 2).put((byte) 0);
        selBuf.flip();
        byte[] picked = strat3.chooseSelectCard(selBuf);
        assertEquals("Must pick 1 discard card", 1, picked[0]);
        assertEquals("Sinister Serpent (idx 1) must be chosen first as discard fodder!", 1, picked[1]);
    }

    @Test
    public void userDuelLogRegressionsAreFixed() {
        final int GIANT_SOLDIER = 13039848;      // 1300/2000
        final int MONSTER_HUNTER = 45247637;     // Battle Ox / 1500/1200 vanilla (use Armored Lizard 15480588)
        final int ARMORED_LIZARD = 15480588;     // 1500/1200 vanilla
        final int MECHANICALCHASER = 7359741;    // 1850/800
        final int GEMINI_ELF = 69140098;         // 1900/900

        // 1) T5: AI has Armored Lizard (1500) on field, Dark Hole (idx 0) + Monster Reborn (idx 1) in hand,
        //    Gemini Elf (1900) in opponent's GY, facing only Mechanicalchaser (1850).
        //    AI MUST activate Monster Reborn (idx 1 -> (1<<16)+5) instead of blowing up its own monster with Dark Hole!
        RpgAiDuelState s1 = new RpgAiDuelState(catalog, tributeRule, "1999-12-01");
        s1.myProtocolPlayer = 0;
        s1.turnPlayer = 0;
        s1.turnCount = 5;
        s1.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s1, 0, 2, ARMORED_LIZARD, RpgAiDuelState.POS_FACEUP_ATTACK, 1500, 1200);
        placeMonster(s1, 1, 2, MECHANICALCHASER, RpgAiDuelState.POS_FACEUP_ATTACK, 1850, 800);
        RpgAiDuelState.CardSlot gyGemini = new RpgAiDuelState.CardSlot();
        gyGemini.code = GEMINI_ELF;
        gyGemini.atk = 1900;
        gyGemini.def = 900;
        gyGemini.type = RpgAiDuelState.TYPE_MONSTER;
        s1.grave[1].add(gyGemini);

        RpgAiStrategy strat1 = new RpgAiStrategy(s1, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt p1 = new RpgAiStrategy.IdleCmdPrompt();
        p1.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DARK_HOLE, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p1.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MONSTER_REBORN, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        p1.canBattle = true;
        p1.canEnd = true;
        assertEquals("T5: MUST activate Monster Reborn (idx 1) to beat 1850 Mechanicalchaser instead of self-wiping with Dark Hole!",
                (1 << 16) + 5, strat1.chooseIdleCmd(p1));

        // 2) T17: Opponent has face-up Swords of Revealing Light + Witch of the Black Forest (1100/1200).
        //    AI has Giant Soldier of Stone (1300/2000) in Face-up Attack Position -> MUST switch to DEF ((0<<16)+2)!
        RpgAiDuelState s2 = new RpgAiDuelState(catalog, tributeRule, "1999-12-01");
        s2.myProtocolPlayer = 0;
        s2.turnPlayer = 0;
        s2.turnCount = 17;
        s2.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s2, 0, 3, GIANT_SOLDIER, RpgAiDuelState.POS_FACEUP_ATTACK, 1300, 2000);
        placeMonster(s2, 1, 2, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, RpgAiDuelState.POS_FACEUP_ATTACK, 1100, 1200);
        RpgAiDuelState.CardSlot oppSwords = new RpgAiDuelState.CardSlot();
        oppSwords.code = RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT;
        oppSwords.controller = 1;
        oppSwords.location = RpgAiDuelState.LOC_SZONE;
        oppSwords.sequence = 2;
        oppSwords.position = RpgAiDuelState.POS_FACEUP_ATTACK;
        oppSwords.type = RpgAiDuelState.TYPE_SPELL;
        s2.szone[1][2] = oppSwords;

        RpgAiStrategy strat2 = new RpgAiStrategy(s2, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt p2 = new RpgAiStrategy.IdleCmdPrompt();
        p2.reposable.add(new RpgAiStrategy.CmdEntry(GIANT_SOLDIER, 0, 0, RpgAiDuelState.LOC_MZONE, 3, 0, 0, 0));
        p2.canBattle = true;
        p2.canEnd = true;
        assertEquals("T17: Under opponent Swords, Giant Soldier (1300/2000) MUST switch from ATK to DEF ((0<<16)+2)!",
                2, strat2.chooseIdleCmd(p2));

        // 3) T19/T21: Facing 1850 Mechanicalchaser with Armored Lizard 1500/1200 (idx 0) and Sangan (idx 1),
        //    AI MUST Set Sangan (idx 1 -> (1<<16)+3) instead of doomed vanilla Armored Lizard!
        RpgAiDuelState s3 = new RpgAiDuelState(catalog, tributeRule, "1999-12-01");
        s3.myProtocolPlayer = 0;
        s3.turnPlayer = 0;
        s3.turnCount = 19;
        s3.lp[0] = 1075;
        s3.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s3, 1, 2, MECHANICALCHASER, RpgAiDuelState.POS_FACEUP_ATTACK, 1850, 800);

        RpgAiStrategy strat3 = new RpgAiStrategy(s3, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt p3 = new RpgAiStrategy.IdleCmdPrompt();
        p3.summonable.add(new RpgAiStrategy.CmdEntry(ARMORED_LIZARD, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p3.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SANGAN, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        p3.msetable.add(new RpgAiStrategy.CmdEntry(ARMORED_LIZARD, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p3.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SANGAN, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        p3.canBattle = true;
        p3.canEnd = true;
        assertEquals("T19/T21: Facing 1850 Mechanicalchaser, AI MUST Set Sangan (idx 1 -> (1<<16)+3) over doomed vanilla!",
                (1 << 16) + 3, strat3.chooseIdleCmd(p3));

        // 4) T3: Face-down Giant Soldier of Stone (1300/2000) vs empty board at 8000 LP & 4 cards in opp hand
        //    MUST stay in 2000 DEF (End Phase 7) instead of exposing itself for non-lethal chip damage;
        //    at 1300 opp LP (lethal!), MUST Flip Summon (2)!
        RpgAiDuelState s4 = new RpgAiDuelState(catalog, tributeRule, "1999-12-01");
        s4.myProtocolPlayer = 0;
        s4.turnPlayer = 0;
        s4.turnCount = 3;
        s4.lp[1] = 8000;
        for (int i = 0; i < 4; i++) s4.hand[1].add(new RpgAiDuelState.CardSlot());
        s4.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s4, 0, 2, GIANT_SOLDIER, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1300, 2000);

        RpgAiStrategy strat4 = new RpgAiStrategy(s4, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt p4 = new RpgAiStrategy.IdleCmdPrompt();
        p4.reposable.add(new RpgAiStrategy.CmdEntry(GIANT_SOLDIER, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        p4.canBattle = true;
        p4.canEnd = true;
        assertEquals("T3: Giant Soldier (1300/2000) MUST remain in 2000 DEF at 8000 opp LP (7)!",
                7, strat4.chooseIdleCmd(p4));
        s4.lp[1] = 1300;
        assertEquals("When Giant Soldier secures immediate lethal (1300 >= 1300), MUST Flip Summon (2)!",
                2, strat4.chooseIdleCmd(p4));

        // 5) T16: At 4450 LP with Solemn Judgment set, MUST NOT pay half LP (2225) to negate Graceful Charity,
        //    but SHOULD negate Swords of Revealing Light!
        RpgAiDuelState s5 = new RpgAiDuelState(catalog, tributeRule, "1999-12-01");
        s5.myProtocolPlayer = 0;
        s5.turnPlayer = 1;
        s5.turnCount = 16;
        s5.lp[0] = 4450;
        s5.phase = RpgAiDuelState.PHASE_MAIN1;
        s5.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.GRACEFUL_CHARITY, 1, RpgAiDuelState.LOC_SZONE, 2, 0));
        RpgAiStrategy strat5 = new RpgAiStrategy(s5, null, "GOOD_STUFF");
        assertEquals("T16: At 4450 LP, MUST NOT pay half LP (Solemn) to negate Graceful Charity (-1)!",
                -1, strat5.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));

        // When AI has lethal on board (e.g. Summoned Skull 2500 + Gemini Elf 1900 vs 3500 LP),
        // negating Swords of Revealing Light closes the game -> SHOULD ACTIVATE (0)!
        s5.lp[1] = 3500;
        placeMonster(s5, 0, 2, 70781052, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        placeMonster(s5, 0, 3, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        s5.currentChain.clear();
        s5.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT, 1, RpgAiDuelState.LOC_SZONE, 2, 0));
        assertEquals("T16: SHOULD negate Swords of Revealing Light with Solemn Judgment when holding lethal (0)!",
                0, strat5.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));

        // 6) Defensive Kunai with Chain: MUST NOT interrupt when opponent attacks our face-down Penguin Soldier!
        RpgAiDuelState s6 = new RpgAiDuelState(catalog, tributeRule, "1999-12-01");
        s6.myProtocolPlayer = 0;
        s6.turnPlayer = 1;
        s6.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        placeMonster(s6, 1, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        placeMonster(s6, 0, 2, RpgAiCardKnowledge.PENGUIN_SOLDIER, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 750, 500);
        s6.lastAttackerLocalCtrl = 1;
        s6.lastAttackerSeq = 2;
        s6.lastDefenderLocalCtrl = 0;
        s6.lastDefenderSeq = 2;
        RpgAiStrategy strat6 = new RpgAiStrategy(s6, null, "GOOD_STUFF");
        assertEquals("MUST NOT waste Kunai with Chain stopping an attack into our face-down Penguin Soldier (-1)!",
                -1, strat6.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.KUNAI_WITH_CHAIN)));
    }

    @Test
    public void soloCounterTrapDoesNotNegateBackrowRemoval() {
        // Exact user log T6: AI has LP 1500 and ONLY 1 backrow card (Solemn Judgment).
        // Opponent plays Harpie's Feather Duster -> negating burns 750 LP for 0 extra cards saved! MUST PASS (-1)!
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "1999-12-09");
        state.myProtocolPlayer = 0;
        state.turnPlayer = 1;
        state.turnCount = 6;
        state.lp[0] = 1500;
        state.phase = RpgAiDuelState.PHASE_MAIN1;
        placeSetBackrow(state, 0, 2, RpgAiCardKnowledge.SOLEMN_JUDGMENT);
        state.hand[0].add(new RpgAiDuelState.CardSlot());
        state.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER, 1, RpgAiDuelState.LOC_SZONE, 1, 0));

        RpgAiStrategy strat = new RpgAiStrategy(state, null, "BURN_WALL");
        assertEquals("Solo Solemn Judgment MUST NOT pay half LP to negate Feather Duster (-1)!",
                -1, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));
        assertEquals("Solo Magic Jammer MUST NOT discard a card to negate Feather Duster (-1)!",
                -1, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MAGIC_JAMMER)));

        // Control: when AI ALSO controls another S/T card (e.g. Swords of Revealing Light / Mirror Force),
        // negating Feather Duster actually protects that card -> SHOULD ACTIVATE (0)!
        placeSetBackrow(state, 0, 1, RpgAiCardKnowledge.MIRROR_FORCE);
        assertEquals("With 2+ backrow cards, Solemn Judgment SHOULD protect them from Feather Duster (0)!",
                0, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));
        assertEquals("With 2+ backrow cards, Magic Jammer SHOULD protect them from Feather Duster (0)!",
                0, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MAGIC_JAMMER)));
    }

    @Test
    public void lastWillIsNeverWastedAndTriggersRetroactivelyAcrossAllThreeEras() {
        final int LEFT_ARM = 7902349;
        final int RIGHT_ARM = 70903634;

        // 1) Exact user log T11 (1999-12-16): Exodia AI has Magician of Faith on field, empty opp board,
        //    Exodia limbs in summonable, Last Will in hand, 0 monsters sent to GY this turn ->
        //    MUST NOT waste Last Will (should enter Battle Phase 6 instead of activating Last Will 5)!
        RpgAiDuelState s1 = new RpgAiDuelState(catalog, tributeRule, "1999-12-16");
        s1.myProtocolPlayer = 0;
        s1.turnPlayer = 0;
        s1.turnCount = 11;
        s1.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s1, 0, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEUP_ATTACK, 300, 400);

        RpgAiStrategy strat1 = new RpgAiStrategy(s1, null, "EXODIA_DRAW");
        RpgAiStrategy.IdleCmdPrompt p1 = new RpgAiStrategy.IdleCmdPrompt();
        p1.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.LAST_WILL, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p1.summonable.add(new RpgAiStrategy.CmdEntry(LEFT_ARM, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        p1.summonable.add(new RpgAiStrategy.CmdEntry(RIGHT_ARM, 0, 0, RpgAiDuelState.LOC_HAND, 2, 0, 0, 1));
        p1.canBattle = true;
        p1.canEnd = true;
        assertEquals("T11: MUST NOT waste Last Will when 0 monsters went to GY and no Cannon Soldier combo exists!",
                6, strat1.chooseIdleCmd(p1));

        // 2) 1999-12-16 EX original: ANY monster sent to GY earlier this turn -> MUST activate Last Will (5)!
        s1.anyMonsterSentToGyThisTurn = true;
        assertEquals("1999-12-16: When any monster went to GY this turn, MUST activate Last Will retroactively (5)!",
                5, strat1.chooseIdleCmd(p1));

        // 3) Proactive Cannon Soldier ignition: 0 monsters sent yet, but Cannon Soldier is summonable with MoF on field -> activate (5)!
        s1.anyMonsterSentToGyThisTurn = false;
        p1.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.CANNON_SOLDIER, 0, 0, RpgAiDuelState.LOC_HAND, 3, 0, 0, 2));
        assertEquals("With MoF on field and Cannon Soldier summonable, SHOULD activate Last Will (5)!",
                5, strat1.chooseIdleCmd(p1));

        // 4) 2000-03-20 Jump #16 ruling: opp monster sent to GY does NOT trigger; own hand monster DOES trigger!
        RpgAiDuelState s2 = new RpgAiDuelState(catalog, tributeRule, "2000-03-20");
        s2.myProtocolPlayer = 0;
        s2.turnPlayer = 0;
        s2.turnCount = 5;
        s2.phase = RpgAiDuelState.PHASE_MAIN1;
        s2.anyMonsterSentToGyThisTurn = true;
        RpgAiStrategy strat2 = new RpgAiStrategy(s2, null, "EXODIA_DRAW");
        RpgAiStrategy.IdleCmdPrompt p2 = new RpgAiStrategy.IdleCmdPrompt();
        p2.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.LAST_WILL, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p2.canBattle = false;
        p2.canEnd = true;
        assertEquals("2000-03-20: Opponent monster to GY does NOT meet Jump #16 Last Will condition (7)!",
                7, strat2.chooseIdleCmd(p2));
        s2.myMonsterSentToGyThisTurn = true;
        assertEquals("2000-03-20: Own monster sent from hand to GY DOES meet Jump #16 Last Will condition (5)!",
                5, strat2.chooseIdleCmd(p2));

        // 5) 2000-04-20+ VB2/EX-R ruling: own hand discard does NOT trigger; own field-to-GY DOES trigger!
        RpgAiDuelState s3 = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        s3.myProtocolPlayer = 0;
        s3.turnPlayer = 0;
        s3.turnCount = 5;
        s3.phase = RpgAiDuelState.PHASE_MAIN1;
        s3.anyMonsterSentToGyThisTurn = true;
        s3.myMonsterSentToGyThisTurn = true;
        RpgAiStrategy strat3 = new RpgAiStrategy(s3, null, "EXODIA_DRAW");
        assertEquals("2000-04-20+: Hand discard does NOT meet VB2/EX-R field-only Last Will condition (7)!",
                7, strat3.chooseIdleCmd(p2));
        s3.myFieldMonsterSentToGyThisTurn = true;
        assertEquals("2000-04-20+: Own field monster sent to GY DOES meet VB2/EX-R Last Will condition (5)!",
                5, strat3.chooseIdleCmd(p2));

        // 6) Delayed Last Will resolution right after Sangan resolved:
        //    Even when Sangan was the last chain link, HINT_CARD(85602018) / SelectYesNo(85602018) /
        //    HINTMSG_SPSUMMON(509) MUST attribute the Deck Special Summon to Last Will so Exodia AI
        //    NEVER Special Summons an Exodia limb onto the field and instead recruits Cannon Soldier!
        s1.lastWillActivatedThisTurn = true;
        s1.lastActivatingCode = RpgAiCardKnowledge.SANGAN;
        ByteBuffer hintCard = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN);
        hintCard.put((byte) 10).put((byte) 0).putInt(RpgAiCardKnowledge.LAST_WILL);
        hintCard.flip();
        s1.onHint(hintCard);
        ByteBuffer yesNo = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN);
        yesNo.put((byte) 0).putInt(RpgAiCardKnowledge.LAST_WILL << 4);
        yesNo.flip();
        assertEquals("Last Will delayed summon YesNo prompt must return YES (1)", 1, strat1.chooseYesNo(yesNo));
        ByteBuffer hintSp = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN);
        hintSp.put((byte) 3).put((byte) 0).putInt(509); // HINTMSG_SPSUMMON
        hintSp.flip();
        s1.onHint(hintSp);
        ByteBuffer selDeck = ByteBuffer.allocate(5 + 3 * 8).order(ByteOrder.LITTLE_ENDIAN);
        selDeck.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 3);
        // idx 0: Left Arm of the Forbidden One (Exodia limb — MUST NOT be Special Summoned!)
        selDeck.putInt(LEFT_ARM).put((byte) 0).put((byte) RpgAiDuelState.LOC_DECK).put((byte) 0).put((byte) 0);
        // idx 1: Cannon Soldier (loop igniter — MUST be recruited!)
        selDeck.putInt(RpgAiCardKnowledge.CANNON_SOLDIER).put((byte) 0).put((byte) RpgAiDuelState.LOC_DECK).put((byte) 1).put((byte) 0);
        // idx 2: Witch of the Black Forest
        selDeck.putInt(RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST).put((byte) 0).put((byte) RpgAiDuelState.LOC_DECK).put((byte) 2).put((byte) 0);
        selDeck.flip();
        byte[] spResp = strat1.chooseSelectCard(selDeck);
        assertEquals("Must select 1 monster to Special Summon", 1, spResp[0] & 0xFF);
        assertEquals("Delayed Last Will in Exodia deck MUST recruit Cannon Soldier (index 1), NOT Left Arm (index 0)!",
                1, spResp[1] & 0xFF);
    }

    @Test
    public void mirrorForceAndBattleTrapsRespectCombatOutcomeAndAvoidDuplicateSet() {
        final int SUMMONED_SKULL = 70781052;
        final int NEO_THE_MAGIC_SWORDSMAN = 50930991;

        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "2000-03-23");
        state.turnPlayer = 1; // Opponent's turn
        state.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        state.lp[0] = 8000;
        state.lp[1] = 8000;
        RpgAiStrategy strat = new RpgAiStrategy(state, null, "GOOD_STUFF");

        // 1) Exact duel-log regression (T9): Opponent's lone Witch (1100 ATK) suicides into AI's Summoned Skull (2500 ATK)
        placeMonster(state, 0, 2, SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        placeMonster(state, 1, 2, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, RpgAiDuelState.POS_FACEUP_ATTACK, 1100, 1200);
        state.lastAttackerLocalCtrl = 1;
        state.lastAttackerSeq = 2;
        state.lastDefenderLocalCtrl = 0;
        state.lastDefenderSeq = 2;

        assertEquals("Mirror Force MUST NOT fire when lone 1100 Witch suicides into 2500 Summoned Skull",
                -1, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MIRROR_FORCE)));
        assertEquals("Magic Cylinder MUST NOT fire when lone 1100 Witch suicides into 2500 Summoned Skull",
                -1, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MAGIC_CYLINDER)));
        assertEquals("Widespread Ruin MUST NOT fire when lone 1100 Witch suicides into 2500 Summoned Skull",
                -1, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.WIDESPREAD_RUIN)));
        assertEquals("Negate Attack MUST NOT fire when lone 1100 Witch suicides into 2500 Summoned Skull",
                -1, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.NEGATE_ATTACK)));

        // 2) Multi-monster Mirror Force board wipe: opponent ALSO has Summoned Skull (2500 ATK) in Attack Position
        placeMonster(state, 1, 3, SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        assertEquals("Mirror Force SHOULD fire when wiping Witch + 2500 Summoned Skull together",
                0, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MIRROR_FORCE)));
        assertEquals("Widespread Ruin SHOULD fire to snipe the 2500 Summoned Skull in Attack Position",
                0, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.WIDESPREAD_RUIN)));

        // 3) D.D. Warrior (1200 ATK) suicide-banish attack into our 2500 Summoned Skull -> Mirror Force MUST save boss!
        state.mzone[1][3] = null;
        placeMonster(state, 1, 2, RpgAiCardKnowledge.DD_WARRIOR, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 1000);
        assertEquals("Mirror Force SHOULD stop D.D. Warrior from banishing our 2500 Summoned Skull",
                0, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MIRROR_FORCE)));

        // 4) Mutual crash (2500 vs 2500) -> Mirror Force MUST fire to win +1 board!
        placeMonster(state, 1, 2, SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        assertEquals("Mirror Force SHOULD fire on mutual 2500 vs 2500 crash",
                0, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MIRROR_FORCE)));

        // 5) Direct attack: lone Witch (1100 ATK) poking at 8000 LP -> hold Mirror Force; lethal or 1700 Neo -> fire!
        state.mzone[0][2] = null;
        state.lastDefenderLocalCtrl = 0;
        state.lastDefenderSeq = -1;
        placeMonster(state, 1, 2, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, RpgAiDuelState.POS_FACEUP_ATTACK, 1100, 1200);
        assertEquals("Mirror Force should NOT burn itself on a lone Witch direct poke at 8000 LP",
                -1, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MIRROR_FORCE)));
        state.lp[0] = 1000;
        assertEquals("Mirror Force MUST stop lethal Witch direct attack at 1000 LP",
                0, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MIRROR_FORCE)));
        state.lp[0] = 8000;
        placeMonster(state, 1, 2, NEO_THE_MAGIC_SWORDSMAN, RpgAiDuelState.POS_FACEUP_ATTACK, 1700, 1000);
        assertEquals("Mirror Force SHOULD stop a real 1700 ATK direct attacker",
                0, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MIRROR_FORCE)));

        // 6) Exact duel-log regression (T2): when 1 Mirror Force is already set on field, do NOT set a 2nd Mirror Force!
        RpgAiDuelState setState = new RpgAiDuelState(catalog, tributeRule, "2000-03-23");
        setState.turnPlayer = 0;
        setState.phase = RpgAiDuelState.PHASE_MAIN1;
        setState.lp[0] = 8000;
        setState.lp[1] = 8000;
        placeSetBackrow(setState, 0, 2, RpgAiCardKnowledge.MIRROR_FORCE);
        addHandCard(setState, RpgAiCardKnowledge.MIRROR_FORCE);
        RpgAiStrategy setStrat = new RpgAiStrategy(setState, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt pDup = new RpgAiStrategy.IdleCmdPrompt();
        pDup.ssetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MIRROR_FORCE, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pDup.canBattle = false;
        pDup.canEnd = true;
        assertEquals("Must NOT set a 2nd Mirror Force onto S/T zone while 1st Mirror Force is already set",
                7, setStrat.chooseIdleCmd(pDup));

        // Different trap (e.g. Solemn Judgment) alongside existing Mirror Force IS still set!
        addHandCard(setState, RpgAiCardKnowledge.SOLEMN_JUDGMENT);
        pDup.ssetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SOLEMN_JUDGMENT, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        assertEquals("Different trap (Solemn Judgment) SHOULD still be set alongside Mirror Force",
                (1 << 16) + 4, setStrat.chooseIdleCmd(pDup));
    }

    @Test
    public void solemnJudgmentAppliesCompetitiveLpEconomicsAndBoardValueGating() {
        // 1) Exact user duel log Turn 4: MILL_MORPHING AI at 8000 LP controls face-up spent Needle Worm (750)
        //    + face-down Penguin Soldier (750/500), opponent empty board activates Dark Hole ->
        //    MUST NOT burn 4000 LP to save two weak/spent monsters!
        RpgAiDuelState t4 = new RpgAiDuelState(catalog, tributeRule, "2000-04-18");
        t4.myProtocolPlayer = 0;
        t4.turnPlayer = 1;
        t4.turnCount = 4;
        t4.lp[0] = 8000;
        t4.lp[1] = 7250;
        t4.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(t4, 0, 2, RpgAiCardKnowledge.NEEDLE_WORM, RpgAiDuelState.POS_FACEUP_ATTACK, 750, 600);
        placeMonster(t4, 0, 1, 93920745, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 750, 500); // 企鹅士兵
        placeSetBackrow(t4, 0, 2, RpgAiCardKnowledge.SOLEMN_JUDGMENT);
        t4.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.DARK_HOLE, 1, RpgAiDuelState.LOC_SZONE, 1, 0));
        RpgAiStrategy stratT4 = new RpgAiStrategy(t4, null, "MILL_MORPHING");
        assertEquals("T4: Must NOT pay 4000 LP at 8000 LP to Solemn Dark Hole over spent Needle Worm + Penguin Soldier",
                -1, stratT4.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));

        // 2) Turn 10: At 4000 LP (cost 2000) protecting Boss Summoned Skull (2500) + Wall of Illusion against Raigeki -> SHOULD Solemn!
        RpgAiDuelState t10 = new RpgAiDuelState(catalog, tributeRule, "2000-04-18");
        t10.myProtocolPlayer = 0;
        t10.turnPlayer = 1;
        t10.turnCount = 10;
        t10.lp[0] = 4000;
        t10.lp[1] = 6650;
        t10.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(t10, 0, 2, 70781052, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200); // 恶魔召唤
        placeMonster(t10, 0, 1, RpgAiCardKnowledge.WALL_OF_ILLUSION, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1000, 1850);
        placeSetBackrow(t10, 0, 2, RpgAiCardKnowledge.SOLEMN_JUDGMENT);
        t10.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.RAIGEKI, 1, RpgAiDuelState.LOC_SZONE, 1, 0));
        RpgAiStrategy stratT10 = new RpgAiStrategy(t10, null, "MILL_MORPHING");
        assertEquals("T10: SHOULD pay 2000 LP at 4000 LP to protect Summoned Skull + Wall of Illusion from Raigeki",
                0, stratT10.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));

        // 3) Low LP (< 1000 LP, e.g. 800 LP -> cost 400 LP!) against lethal Raigeki -> MUST Solemn to survive!
        RpgAiDuelState lowLp = new RpgAiDuelState(catalog, tributeRule, "2000-04-18");
        lowLp.myProtocolPlayer = 0;
        lowLp.turnPlayer = 1;
        lowLp.turnCount = 14;
        lowLp.lp[0] = 800;
        lowLp.lp[1] = 3000;
        lowLp.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(lowLp, 0, 2, 13039848, RpgAiDuelState.POS_FACEUP_DEFENSE, 1300, 2000); // 岩石巨兵
        placeMonster(lowLp, 1, 2, 69140098, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);   // 双生精灵
        placeSetBackrow(lowLp, 0, 2, RpgAiCardKnowledge.SOLEMN_JUDGMENT);
        lowLp.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.RAIGEKI, 1, RpgAiDuelState.LOC_SZONE, 1, 0));
        RpgAiStrategy stratLow = new RpgAiStrategy(lowLp, null, "GOOD_STUFF");
        assertEquals("At 800 LP, paying 400 LP to prevent lethal Raigeki is highest-value Solemn -> MUST activate",
                0, stratLow.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));

        // 4) Full LP (8000) against +0 Graceful Charity -> MUST NOT burn 4000 LP!
        RpgAiDuelState gc = new RpgAiDuelState(catalog, tributeRule, "2000-04-18");
        gc.myProtocolPlayer = 0;
        gc.turnPlayer = 1;
        gc.lp[0] = 8000;
        gc.lp[1] = 8000;
        gc.phase = RpgAiDuelState.PHASE_MAIN1;
        gc.hand[1].add(new RpgAiDuelState.CardSlot());
        gc.hand[1].add(new RpgAiDuelState.CardSlot());
        placeSetBackrow(gc, 0, 2, RpgAiCardKnowledge.SOLEMN_JUDGMENT);
        gc.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.GRACEFUL_CHARITY, 1, RpgAiDuelState.LOC_SZONE, 1, 0));
        RpgAiStrategy stratGc = new RpgAiStrategy(gc, null, "GOOD_STUFF");
        assertEquals("Must NOT pay 4000 LP at 8000 LP to negate +0 Graceful Charity",
                -1, stratGc.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));

        // 5) Only Sangan on board against Dark Hole -> let Sangan search, NEVER Solemn!
        RpgAiDuelState sanganOnly = new RpgAiDuelState(catalog, tributeRule, "2000-04-18");
        sanganOnly.myProtocolPlayer = 0;
        sanganOnly.turnPlayer = 1;
        sanganOnly.lp[0] = 4000;
        sanganOnly.lp[1] = 8000;
        sanganOnly.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(sanganOnly, 0, 2, RpgAiCardKnowledge.SANGAN, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1000, 600);
        placeSetBackrow(sanganOnly, 0, 2, RpgAiCardKnowledge.SOLEMN_JUDGMENT);
        sanganOnly.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.DARK_HOLE, 1, RpgAiDuelState.LOC_SZONE, 1, 0));
        RpgAiStrategy stratSangan = new RpgAiStrategy(sanganOnly, null, "GOOD_STUFF");
        assertEquals("Must NOT pay half LP to Solemn Dark Hole when only Sangan is on board",
                -1, stratSangan.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));

        // 6) Never double-stack Solemn Judgment on our own unnegated Solemn Judgment!
        RpgAiDuelState dbl = new RpgAiDuelState(catalog, tributeRule, "2000-04-18");
        dbl.myProtocolPlayer = 0;
        dbl.turnPlayer = 1;
        dbl.lp[0] = 2000;
        dbl.lp[1] = 5000;
        dbl.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(dbl, 0, 2, 70781052, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        placeSetBackrow(dbl, 0, 1, RpgAiCardKnowledge.SOLEMN_JUDGMENT);
        placeSetBackrow(dbl, 0, 2, RpgAiCardKnowledge.SOLEMN_JUDGMENT);
        dbl.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.RAIGEKI, 1, RpgAiDuelState.LOC_SZONE, 1, 0));
        dbl.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.SOLEMN_JUDGMENT, 0, RpgAiDuelState.LOC_SZONE, 1, 0));
        RpgAiStrategy stratDbl = new RpgAiStrategy(dbl, null, "GOOD_STUFF");
        assertEquals("Must NOT stack a 2nd Solemn Judgment on top of our own unnegated Solemn",
                -1, stratDbl.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));

        // 7) Summon gating at 2000 LP: NEVER waste Solemn on a 300 ATK Magician of Faith when we hold a 2500 Boss,
        //    but DO negate Jinzo (77585513)!
        RpgAiDuelState sumWeak = new RpgAiDuelState(catalog, tributeRule, "2000-04-18");
        sumWeak.myProtocolPlayer = 0;
        sumWeak.turnPlayer = 1;
        sumWeak.lp[0] = 2000;
        sumWeak.lp[1] = 5000;
        sumWeak.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(sumWeak, 0, 2, 70781052, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        placeSetBackrow(sumWeak, 0, 2, RpgAiCardKnowledge.SOLEMN_JUDGMENT);
        sumWeak.lastOppSummonedCode = RpgAiCardKnowledge.MAGICIAN_OF_FAITH;
        sumWeak.lastOppSummonedAtk = 300;
        RpgAiStrategy stratWeak = new RpgAiStrategy(sumWeak, null, "GOOD_STUFF");
        assertEquals("Must NOT Solemn a 300 ATK summon at 2000 LP when we control a 2500 Boss",
                -1, stratWeak.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));

        sumWeak.lastOppSummonedCode = RpgAiCardKnowledge.JINZO;
        sumWeak.lastOppSummonedAtk = 2400;
        assertEquals("MUST Solemn Jinzo summon",
                0, stratWeak.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));

        // 8) Exact 2nd user duel log Turn 2: At 8000 LP with Solemn + 1 face-down Mirror Force,
        //    opponent fires Harpie's Feather Duster -> MUST NOT pay 4000 LP just to save 1 face-down trap!
        RpgAiDuelState t2Hfd = new RpgAiDuelState(catalog, tributeRule, "2000-04-18");
        t2Hfd.myProtocolPlayer = 0;
        t2Hfd.turnPlayer = 1;
        t2Hfd.turnCount = 2;
        t2Hfd.lp[0] = 8000;
        t2Hfd.lp[1] = 8000;
        t2Hfd.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(t2Hfd, 0, 2, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1100, 1200);
        placeSetBackrow(t2Hfd, 0, 2, RpgAiCardKnowledge.SOLEMN_JUDGMENT);
        placeSetBackrow(t2Hfd, 0, 1, RpgAiCardKnowledge.MIRROR_FORCE);
        t2Hfd.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER, 1, RpgAiDuelState.LOC_SZONE, 2, 0));
        RpgAiStrategy stratT2 = new RpgAiStrategy(t2Hfd, null, "GOOD_STUFF");
        assertEquals("T2: At 8000 LP, MUST NOT pay 4000 LP to Solemn Feather Duster when only protecting 1 face-down trap",
                -1, stratT2.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)));
    }

    @Test
    public void raigekiConservedAgainstLoneSetMonsterWithoutStrongFollowUp() {
        // 1) Exact user duel log Turn 5: Kaiba AI has Set Witch + Set Sangan on board and Raigeki + Sangan in hand,
        //    opponent only has 1 Set monster (Magician of Faith) -> MUST NOT waste Limited Raigeki!
        RpgAiDuelState t5 = new RpgAiDuelState(catalog, tributeRule, "2000-04-18");
        t5.myProtocolPlayer = 0;
        t5.turnPlayer = 0;
        t5.turnCount = 5;
        t5.lp[0] = 4000;
        t5.lp[1] = 8000;
        t5.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(t5, 0, 2, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1100, 1200);
        placeMonster(t5, 0, 1, RpgAiCardKnowledge.SANGAN, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1000, 600);
        placeMonster(t5, 1, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 400);
        addHandCard(t5, RpgAiCardKnowledge.RAIGEKI);
        addHandCard(t5, RpgAiCardKnowledge.SANGAN);

        RpgAiStrategy stratT5 = new RpgAiStrategy(t5, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt p5 = new RpgAiStrategy.IdleCmdPrompt();
        p5.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.RAIGEKI, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p5.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SANGAN, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        p5.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SANGAN, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        p5.canBattle = true;
        p5.canEnd = true;
        int respT5 = stratT5.chooseIdleCmd(p5);
        assertFalse("T5: Must NOT waste Raigeki on 1 lone Set monster with no attacker follow-up!",
                respT5 == 5); // 5 = activate index 0 (Raigeki)

        // 2) Exact Turn 9: Opponent has 2 monsters (face-up Gemini Elf + Set Man-Eater Bug) -> SHOULD fire Raigeki!
        placeMonster(t5, 1, 1, 69140098, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        assertEquals("T9: Against 2+ opponent monsters, SHOULD activate Raigeki (5)!",
                5, stratT5.chooseIdleCmd(p5));

        // 3) Boss follow-up against 1 lone Set monster in M1 (e.g. Summoned Skull 2500 ready to swing) -> SHOULD fire Raigeki!
        RpgAiDuelState bossState = new RpgAiDuelState(catalog, tributeRule, "2000-04-18");
        bossState.myProtocolPlayer = 0;
        bossState.turnPlayer = 0;
        bossState.turnCount = 6;
        bossState.lp[0] = 8000;
        bossState.lp[1] = 8000;
        bossState.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(bossState, 0, 2, 70781052, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        placeMonster(bossState, 1, 2, RpgAiCardKnowledge.MAN_EATER_BUG, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 450, 600);
        addHandCard(bossState, RpgAiCardKnowledge.RAIGEKI);
        RpgAiStrategy stratBoss = new RpgAiStrategy(bossState, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt pBoss = new RpgAiStrategy.IdleCmdPrompt();
        pBoss.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.RAIGEKI, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pBoss.canBattle = true;
        pBoss.canEnd = true;
        assertEquals("With 2500 Boss ready to attack in M1 vs lone Set Flip threat, SHOULD activate Raigeki (5)!",
                5, stratBoss.chooseIdleCmd(pBoss));

        // 4) Single 1850 beater in hand vs 1 lone Set monster (not lethal) -> conserve Raigeki and summon beater!
        RpgAiDuelState beaterState = new RpgAiDuelState(catalog, tributeRule, "2000-04-18");
        beaterState.myProtocolPlayer = 0;
        beaterState.turnPlayer = 0;
        beaterState.turnCount = 4;
        beaterState.lp[0] = 8000;
        beaterState.lp[1] = 8000;
        beaterState.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(beaterState, 1, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 400);
        addHandCard(beaterState, RpgAiCardKnowledge.RAIGEKI);
        addHandCard(beaterState, 7359741); // 机械猎手 1850
        RpgAiStrategy stratBeater = new RpgAiStrategy(beaterState, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt pBeater = new RpgAiStrategy.IdleCmdPrompt();
        pBeater.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.RAIGEKI, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        pBeater.summonable.add(new RpgAiStrategy.CmdEntry(7359741, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        pBeater.canBattle = true;
        pBeater.canEnd = true;
        assertEquals("With single 1850 beater vs 1 lone Set monster (non-lethal), conserve Raigeki and Normal Summon (0)!",
                0, stratBeater.chooseIdleCmd(pBeater));
    }

    @Test
    public void battleRetaliationRoutingProtectsBossFromDdWarriorAndWallOfIllusion() {
        final int RED_EYES = 74677422;       // 真红眼黑龙 (Lv7, 2400/2000)
        final int BEHEADED_BEAUTY = 16899564; // 斩首的美女 (Lv4, 1600/800)
        final int GEMINI_ELF = 69140098;     // 双生精灵 (Lv4, 1900/900)
        final int DD_WARRIOR = RpgAiCardKnowledge.DD_WARRIOR; // 异次元的战士 (Lv4, 1200/1000)
        final int WALL_OF_ILLUSION = RpgAiCardKnowledge.WALL_OF_ILLUSION; // 幻影壁 (Lv4, 1000/1850)

        // 1) Exact user replay T6: AI has Red-Eyes (2400, M3=seq 2) + 斩首的美女 (1600, M4=seq 3),
        //    opponent has face-up DEF D.D. Warrior (1200/1000, M2=seq 1) + face-down Magician of Faith (M3=seq 2).
        //    AI MUST send 斩首的美女 (index 1) into D.D. Warrior (item 0), NOT Red-Eyes (index 0)!
        RpgAiDuelState state = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        state.myProtocolPlayer = 0;
        state.turnPlayer = 0;
        state.turnCount = 6;
        state.lp[0] = 4800;
        state.lp[1] = 5600;
        state.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        placeMonster(state, 0, 2, RED_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 2400, 2000);
        placeMonster(state, 0, 3, BEHEADED_BEAUTY, RpgAiDuelState.POS_FACEUP_ATTACK, 1600, 800);
        placeMonster(state, 1, 1, DD_WARRIOR, RpgAiDuelState.POS_FACEUP_DEFENSE, 1200, 1000);
        placeMonster(state, 1, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 400);

        RpgAiStrategy strat = new RpgAiStrategy(state, null, "GOOD_STUFF");
        RpgAiStrategy.BattleCmdPrompt bp = new RpgAiStrategy.BattleCmdPrompt();
        // Red-Eyes is listed FIRST (index 0) just like in T6!
        bp.attackable.add(new RpgAiStrategy.CmdEntry(RED_EYES, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        bp.attackable.add(new RpgAiStrategy.CmdEntry(BEHEADED_BEAUTY, 0, 0, RpgAiDuelState.LOC_MZONE, 3, 0, 0, 1));
        bp.canMain2 = true;
        bp.canEnd = true;

        int battleCmd = strat.chooseBattleCmd(bp);
        assertEquals("Attack #1 must declare attack (opcode 1)", 1, battleCmd & 0xFFFF);
        assertEquals("Attack #1 MUST use 斩首的美女 (index 1), NOT Red-Eyes (index 0), to clear D.D. Warrior!",
                1, battleCmd >>> 16);

        // Verify attack target selection for 斩首的美女 selects D.D. Warrior (item index 0, seq 1)
        ByteBuffer targetBuf = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        targetBuf.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 2);
        targetBuf.putInt(DD_WARRIOR).put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 1).put((byte) 0);
        targetBuf.putInt(0).put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0);
        targetBuf.flip();
        byte[] targetResp = strat.chooseSelectCard(targetBuf);
        assertEquals("斩首的美女 MUST target D.D. Warrior (index 0) to trade cleanly!", 0, targetResp[1] & 0xFF);

        // After 斩首的美女 & D.D. Warrior banish each other, Red-Eyes cleanly attacks face-down Magician of Faith!
        state.mzone[0][3] = null;
        state.mzone[1][1] = null;
        RpgAiStrategy.BattleCmdPrompt bp2 = new RpgAiStrategy.BattleCmdPrompt();
        bp2.attackable.add(new RpgAiStrategy.CmdEntry(RED_EYES, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        bp2.canMain2 = true;
        bp2.canEnd = true;
        int battleCmd2 = strat.chooseBattleCmd(bp2);
        assertEquals("Attack #2: Red-Eyes cleanly attacks remaining face-down monster", (0 << 16) + 1, battleCmd2);

        // 2) Lone high-ATK boss (Red-Eyes 2400) vs lone face-up DEF D.D. Warrior (1000 DEF):
        //    MUST hold back (do NOT suicide 2400 boss for 0 damage)!
        RpgAiDuelState loneState = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        loneState.myProtocolPlayer = 0;
        loneState.turnPlayer = 0;
        loneState.turnCount = 6;
        loneState.lp[0] = 5000;
        loneState.lp[1] = 5000;
        loneState.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        placeMonster(loneState, 0, 2, RED_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 2400, 2000);
        placeMonster(loneState, 1, 1, DD_WARRIOR, RpgAiDuelState.POS_FACEUP_DEFENSE, 1200, 1000);
        RpgAiStrategy loneStrat = new RpgAiStrategy(loneState, null, "GOOD_STUFF");
        RpgAiStrategy.BattleCmdPrompt loneBp = new RpgAiStrategy.BattleCmdPrompt();
        loneBp.attackable.add(new RpgAiStrategy.CmdEntry(RED_EYES, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        loneBp.canMain2 = true;
        loneBp.canEnd = true;
        int loneCmd = loneStrat.chooseBattleCmd(loneBp);
        assertTrue("Lone Red-Eyes MUST NOT suicide into 0-damage DEF D.D. Warrior (should enter M2=2 or End=3)",
                loneCmd == 2 || loneCmd == 3);

        // 3) Lone Red-Eyes vs face-up ATK D.D. Warrior (1200) when opponent LP <= 1200 (IMMEDIATE LETHAL!) -> MUST attack!
        loneState.lp[1] = 1200;
        placeMonster(loneState, 1, 1, DD_WARRIOR, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 1000);
        assertEquals("Immediate lethal over ATK D.D. Warrior MUST still attack!",
                1, loneStrat.chooseBattleCmd(loneBp));

        // 4) Stolen monster + Red-Eyes vs DEF D.D. Warrior -> MUST send stolen monster into D.D. Warrior!
        RpgAiDuelState stolenState = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        stolenState.myProtocolPlayer = 0;
        stolenState.turnPlayer = 0;
        stolenState.turnCount = 6;
        stolenState.lp[0] = 5000;
        stolenState.lp[1] = 5000;
        stolenState.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        placeMonster(stolenState, 0, 2, RED_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 2400, 2000);
        placeMonster(stolenState, 0, 3, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        stolenState.mzone[0][3].owner = 1;
        stolenState.mzone[0][3].temporaryControl = true;
        placeMonster(stolenState, 1, 1, DD_WARRIOR, RpgAiDuelState.POS_FACEUP_DEFENSE, 1200, 1000);
        RpgAiStrategy stolenStrat = new RpgAiStrategy(stolenState, null, "GOOD_STUFF");
        RpgAiStrategy.BattleCmdPrompt stolenBp = new RpgAiStrategy.BattleCmdPrompt();
        stolenBp.attackable.add(new RpgAiStrategy.CmdEntry(RED_EYES, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        stolenBp.attackable.add(new RpgAiStrategy.CmdEntry(GEMINI_ELF, 0, 0, RpgAiDuelState.LOC_MZONE, 3, 0, 0, 1));
        stolenBp.canMain2 = true;
        stolenBp.canEnd = true;
        assertEquals("Stolen Gemini Elf (index 1) MUST trade into D.D. Warrior before Red-Eyes!",
                (1 << 16) + 1, stolenStrat.chooseBattleCmd(stolenBp));

        // 5) Red-Eyes (Lv7 2400) + Gemini Elf (Lv4 1900) vs face-up DEF Wall of Illusion (1850 DEF):
        //    MUST send Lv4 Gemini Elf (index 1) so 2-tribute Red-Eyes is NOT bounced back to hand!
        RpgAiDuelState wallState = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        wallState.myProtocolPlayer = 0;
        wallState.turnPlayer = 0;
        wallState.turnCount = 6;
        wallState.lp[0] = 6000;
        wallState.lp[1] = 6000;
        wallState.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        placeMonster(wallState, 0, 2, RED_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 2400, 2000);
        placeMonster(wallState, 0, 3, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        placeMonster(wallState, 1, 1, WALL_OF_ILLUSION, RpgAiDuelState.POS_FACEUP_DEFENSE, 1000, 1850);
        RpgAiStrategy wallStrat = new RpgAiStrategy(wallState, null, "GOOD_STUFF");
        RpgAiStrategy.BattleCmdPrompt wallBp = new RpgAiStrategy.BattleCmdPrompt();
        wallBp.attackable.add(new RpgAiStrategy.CmdEntry(RED_EYES, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        wallBp.attackable.add(new RpgAiStrategy.CmdEntry(GEMINI_ELF, 0, 0, RpgAiDuelState.LOC_MZONE, 3, 0, 0, 1));
        wallBp.canMain2 = true;
        wallBp.canEnd = true;
        assertEquals("Lv4 Gemini Elf (index 1) MUST clear Wall of Illusion instead of bouncing Lv7 Red-Eyes!",
                (1 << 16) + 1, wallStrat.chooseBattleCmd(wallBp));
    }

    @Test
    public void thunderDragonOneForTwoAndOpenBoardLowLpLethalFixes() {
        final int GEMINI_ELF = 69140098;
        final int DARK_ELF = RpgAiCardKnowledge.DARK_ELF;

        // 1) Thunder Dragon deck search (min=1, max=2, HINTMSG_ATOHAND=506): MUST grab BOTH copies (1-for-2)!
        RpgAiDuelState tdState = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        tdState.myProtocolPlayer = 0;
        tdState.lastActivatingCode = RpgAiCardKnowledge.THUNDER_DRAGON;
        tdState.lastSelectHint = 506; // HINTMSG_ATOHAND
        RpgAiStrategy tdStrat = new RpgAiStrategy(tdState, null, "FUSION_COMBO");
        ByteBuffer tdBuf = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        tdBuf.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 2).put((byte) 2); // min=1, max=2, count=2
        tdBuf.putInt(RpgAiCardKnowledge.THUNDER_DRAGON).put((byte) 0).put((byte) RpgAiDuelState.LOC_DECK).put((byte) 0).put((byte) 0);
        tdBuf.putInt(RpgAiCardKnowledge.THUNDER_DRAGON).put((byte) 0).put((byte) RpgAiDuelState.LOC_DECK).put((byte) 1).put((byte) 0);
        tdBuf.flip();
        byte[] tdResp = tdStrat.chooseSelectCard(tdBuf);
        assertEquals("Thunder Dragon MUST search BOTH copies (2) from deck, not 1-for-1!", 2, tdResp[0] & 0xFF);

        // 2) Exact T17 replay: Opponent has EMPTY board and 300 LP; AI holds Sangan (1000 ATK) -> MUST Normal Summon (0), NOT Set (3)!
        RpgAiDuelState t17State = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        t17State.myProtocolPlayer = 0;
        t17State.turnPlayer = 0;
        t17State.turnCount = 17;
        t17State.lp[0] = 1800;
        t17State.lp[1] = 300;
        t17State.phase = RpgAiDuelState.PHASE_MAIN1;
        addHandCard(t17State, RpgAiCardKnowledge.SANGAN);
        RpgAiStrategy t17Strat = new RpgAiStrategy(t17State, null, "FUSION_COMBO");
        RpgAiStrategy.IdleCmdPrompt t17Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t17Prompt.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SANGAN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t17Prompt.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SANGAN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t17Prompt.canBattle = true;
        t17Prompt.canEnd = true;
        assertEquals("Against empty board & 300 LP, MUST Normal Summon Sangan in ATK (0) for lethal, NOT Set (3)!",
                0, t17Strat.chooseIdleCmd(t17Prompt));

        // 2b) Exact T17 replay (Flip Summon): AI has face-down Cyber-Stein (700 ATK) vs empty board & 300 LP -> MUST Flip Summon (2)!
        RpgAiDuelState t17FlipState = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        t17FlipState.myProtocolPlayer = 0;
        t17FlipState.turnPlayer = 0;
        t17FlipState.turnCount = 17;
        t17FlipState.lp[0] = 1800;
        t17FlipState.lp[1] = 300;
        t17FlipState.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(t17FlipState, 0, 2, RpgAiCardKnowledge.CYBER_STEIN, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 700, 500);
        RpgAiStrategy t17FlipStrat = new RpgAiStrategy(t17FlipState, null, "FUSION_COMBO");
        RpgAiStrategy.IdleCmdPrompt t17FlipPrompt = new RpgAiStrategy.IdleCmdPrompt();
        t17FlipPrompt.reposable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.CYBER_STEIN, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        t17FlipPrompt.canBattle = true;
        t17FlipPrompt.canEnd = true;
        assertEquals("Face-down Cyber-Stein (700 ATK) vs empty board & 300 LP MUST Flip Summon (2) for lethal!",
                2, t17FlipStrat.chooseIdleCmd(t17FlipPrompt));

        // 3) Exact T15 overkill lethal: Opp LP=1100 with ATK D.D. Warrior (1200); AI has Gemini Elf (1900) + face-down Cyber-Stein (700)
        //    (1900-1200) + 700 = 1400 >= 1100 -> MUST Flip Summon Cyber-Stein (2) for lethal!
        RpgAiDuelState t15State = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        t15State.myProtocolPlayer = 0;
        t15State.turnPlayer = 0;
        t15State.turnCount = 15;
        t15State.lp[0] = 2800;
        t15State.lp[1] = 1100;
        t15State.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(t15State, 0, 1, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        placeMonster(t15State, 0, 2, RpgAiCardKnowledge.CYBER_STEIN, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 700, 500);
        placeMonster(t15State, 1, 2, RpgAiCardKnowledge.DD_WARRIOR, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 1000);
        RpgAiStrategy t15Strat = new RpgAiStrategy(t15State, null, "FUSION_COMBO");
        RpgAiStrategy.IdleCmdPrompt t15Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t15Prompt.reposable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.CYBER_STEIN, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        t15Prompt.canBattle = true;
        t15Prompt.canEnd = true;
        assertEquals("Overkill + direct attack lethal (700 + 700 >= 1100) MUST Flip Summon Cyber-Stein (2)!",
                2, t15Strat.chooseIdleCmd(t15Prompt));

        // 4) Open-board low-LP closeout (non-lethal): Opp LP=1500 empty board, AI holds Sangan (1000 ATK) -> Normal Summon (0)!
        t17State.lp[1] = 1500;
        assertEquals("Against empty board & low LP (1500), Sangan (1000 ATK) SHOULD Normal Summon (0) to push damage!",
                0, t17Strat.chooseIdleCmd(t17Prompt));

        // 5) Exact T9 replay: Magician of Faith in FUSION_COMBO with 0 fusion materials MUST recover Pot of Greed (index 1), NOT dead Polymerization (index 0)!
        RpgAiDuelState t9State = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        t9State.myProtocolPlayer = 0;
        t9State.lastActivatingCode = RpgAiCardKnowledge.MAGICIAN_OF_FAITH;
        RpgAiStrategy t9Strat = new RpgAiStrategy(t9State, null, "FUSION_COMBO");
        ByteBuffer mofBuf = ByteBuffer.allocate(5 + 3 * 8).order(ByteOrder.LITTLE_ENDIAN);
        mofBuf.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 3);
        mofBuf.putInt(RpgAiCardKnowledge.POLYMERIZATION).put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 0).put((byte) 0);
        mofBuf.putInt(RpgAiCardKnowledge.POT_OF_GREED).put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 1).put((byte) 0);
        mofBuf.putInt(RpgAiCardKnowledge.RAIGEKI).put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 2).put((byte) 0);
        mofBuf.flip();
        byte[] mofResp = t9Strat.chooseSelectCard(mofBuf);
        assertEquals("Magician of Faith MUST recover Pot of Greed (index 1) over dead Polymerization (index 0)!",
                1, mofResp[1] & 0xFF);

        // 6) Exact T1 Graceful Charity discard: Hand has Gemini Elf (1900), 2x MST, Heavy Storm, dead Poly, Witch -> NEVER discard Gemini Elf!
        RpgAiDuelState gcState = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        gcState.myProtocolPlayer = 0;
        gcState.lastActivatingCode = RpgAiCardKnowledge.GRACEFUL_CHARITY;
        addHandCard(gcState, GEMINI_ELF);
        addHandCard(gcState, RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON);
        addHandCard(gcState, RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON);
        addHandCard(gcState, RpgAiCardKnowledge.HEAVY_STORM);
        addHandCard(gcState, RpgAiCardKnowledge.POLYMERIZATION);
        addHandCard(gcState, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST);
        RpgAiStrategy gcStrat = new RpgAiStrategy(gcState, null, "FUSION_COMBO");
        ByteBuffer gcBuf = ByteBuffer.allocate(5 + 6 * 8).order(ByteOrder.LITTLE_ENDIAN);
        gcBuf.put((byte) 0).put((byte) 0).put((byte) 2).put((byte) 2).put((byte) 6);
        int[] handCodes = { GEMINI_ELF, RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON, RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON,
                RpgAiCardKnowledge.HEAVY_STORM, RpgAiCardKnowledge.POLYMERIZATION, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST };
        for (int i = 0; i < handCodes.length; i++) {
            gcBuf.putInt(handCodes[i]).put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) i).put((byte) 0);
        }
        gcBuf.flip();
        byte[] gcResp = gcStrat.chooseSelectCard(gcBuf);
        int gd1 = gcResp[1] & 0xFF;
        int gd2 = gcResp[2] & 0xFF;
        assertTrue("Graceful Charity MUST NOT discard unique 1900 ATK Gemini Elf (index 0) when holding dead Poly + duplicate MST!",
                gd1 != 0 && gd2 != 0);

        // 7) Low-LP Monster Reborn: AI LP=2800 vs ATK 1200 D.D. Warrior, GY has opp Dark Elf (2000, costs 1000 LP) + own Gemini Elf (1900, free)
        //    -> MUST revive free Gemini Elf (index 1) instead of paying 1000 LP for Dark Elf!
        RpgAiDuelState mrState = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        mrState.myProtocolPlayer = 0;
        mrState.lp[0] = 2800;
        mrState.lp[1] = 1100;
        mrState.lastActivatingCode = RpgAiCardKnowledge.MONSTER_REBORN;
        placeMonster(mrState, 1, 2, RpgAiCardKnowledge.DD_WARRIOR, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 1000);
        RpgAiStrategy mrStrat = new RpgAiStrategy(mrState, null, "FUSION_COMBO");
        ByteBuffer mrBuf = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        mrBuf.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 2);
        mrBuf.putInt(DARK_ELF).put((byte) 1).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 0).put((byte) 0);
        mrBuf.putInt(GEMINI_ELF).put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 1).put((byte) 0);
        mrBuf.flip();
        byte[] mrResp = mrStrat.chooseSelectCard(mrBuf);
        assertEquals("At low LP (2800), Monster Reborn should revive free 1900 Gemini Elf (index 1) over 1000-LP-cost Dark Elf!",
                1, mrResp[1] & 0xFF);
    }

    @Test
    public void millDeckAndSolemnSelfLethalGuardFixes() {
        final int GEMINI_ELF = 69140098;
        final int TRI_HORNED_DRAGON = 39111158;

        // 1) Exact T11 replay: AI LP=2100 with 1 Set Magician of Faith + Set Solemn Judgment;
        //    opponent has face-up ATK Gemini Elf (1900) + Witch (1100) -> 1900 unblocked direct damage (survivable at 2100!).
        //    Paying 1050 LP on Graceful Charity drops LP to 1050 <= 1900 (self-lethal!) -> MUST decline (-1)!
        RpgAiDuelState t11State = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        t11State.myProtocolPlayer = 0;
        t11State.turnPlayer = 1;
        t11State.turnCount = 11;
        t11State.lp[0] = 2100;
        t11State.lp[1] = 6000;
        t11State.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(t11State, 0, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 400);
        placeMonster(t11State, 1, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        placeMonster(t11State, 1, 3, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, RpgAiDuelState.POS_FACEUP_ATTACK, 1100, 1200);
        t11State.hand[1].add(new RpgAiDuelState.CardSlot());
        t11State.hand[1].add(new RpgAiDuelState.CardSlot());
        t11State.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.GRACEFUL_CHARITY, 1, RpgAiDuelState.LOC_SZONE, 2, 0));

        RpgAiStrategy t11Strat = new RpgAiStrategy(t11State, null, "MILL_MORPHING");
        ByteBuffer solemnBuf = ByteBuffer.allocate(11 + 14).order(ByteOrder.LITTLE_ENDIAN);
        solemnBuf.put((byte) 0).put((byte) 1).put((byte) 0).putInt(0).putInt(0);
        solemnBuf.put((byte) 0).put((byte) 0)
                .putInt(RpgAiCardKnowledge.SOLEMN_JUDGMENT)
                .put((byte) 0).put((byte) RpgAiDuelState.LOC_SZONE).put((byte) 2).put((byte) 0)
                .putInt(0);
        solemnBuf.flip();
        assertEquals("At 2100 LP vs 1900+1100 & 1 blocker, MUST NOT pay 1050 Solemn on Graceful Charity (self-lethal)!",
                -1, t11Strat.chooseChain(solemnBuf));

        // On Raigeki in the exact same state (destroys our only blocker -> 3000 >= 2100 lethal), MUST negate (0)!
        t11State.currentChain.clear();
        t11State.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.RAIGEKI, 1, RpgAiDuelState.LOC_SZONE, 2, 0));
        solemnBuf.rewind();
        assertEquals("Against lethal Raigeki removing our last blocker, MUST activate Solemn Judgment (0)!",
                0, t11Strat.chooseChain(solemnBuf));

        // 2) Exact T6 replay: MILL_MORPHING at 8000 LP (heavyCost=4000 LP!) with SINGLE Tri-Horned Dragon + 2x Monster Reborn
        //    vs Mirror Force on non-lethal attack into DEF Witch -> MUST NOT pay 4000 LP (-1)!
        RpgAiDuelState t6State = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        t6State.myProtocolPlayer = 0;
        t6State.turnPlayer = 0;
        t6State.turnCount = 6;
        t6State.lp[0] = 8000;
        t6State.lp[1] = 7000;
        t6State.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        placeMonster(t6State, 0, 2, TRI_HORNED_DRAGON, RpgAiDuelState.POS_FACEUP_ATTACK, 2850, 2350);
        placeMonster(t6State, 1, 2, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, RpgAiDuelState.POS_FACEUP_DEFENSE, 1100, 1200);
        addHandCard(t6State, RpgAiCardKnowledge.MONSTER_REBORN);
        t6State.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.MIRROR_FORCE, 1, RpgAiDuelState.LOC_SZONE, 2, 0));
        RpgAiStrategy t6Strat = new RpgAiStrategy(t6State, null, "MILL_MORPHING");
        solemnBuf.rewind();
        assertEquals("MILL_MORPHING at 8000 LP holding Monster Reborn MUST NOT pay 4000 LP Solemn for a single boss!",
                -1, t6Strat.chooseChain(solemnBuf));

        // 3) Exact T6 tribute protection: MILL_MORPHING with unflipped face-down Magician of Faith + Needle Worm
        //    MUST NOT tribute summon Tri-Horned Dragon!
        RpgAiDuelState tribState = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        tribState.myProtocolPlayer = 0;
        tribState.turnPlayer = 0;
        tribState.turnCount = 6;
        tribState.lp[0] = 8000;
        tribState.lp[1] = 7000;
        tribState.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(tribState, 0, 1, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 400);
        placeMonster(tribState, 0, 2, RpgAiCardKnowledge.NEEDLE_WORM, RpgAiDuelState.POS_FACEUP_ATTACK, 750, 600);
        addHandCard(tribState, TRI_HORNED_DRAGON);
        RpgAiStrategy tribStrat = new RpgAiStrategy(tribState, null, "MILL_MORPHING");
        RpgAiStrategy.IdleCmdPrompt tribPrompt = new RpgAiStrategy.IdleCmdPrompt();
        tribPrompt.summonable.add(new RpgAiStrategy.CmdEntry(TRI_HORNED_DRAGON, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        tribPrompt.canBattle = true;
        tribPrompt.canEnd = true;
        int tribCmd = tribStrat.chooseIdleCmd(tribPrompt);
        assertTrue("MILL_MORPHING MUST NOT sacrifice unflipped Magician of Faith + Needle Worm for Tri-Horned Dragon!",
                (tribCmd & 0xFFFF) != 0);

        // 4) AiDeckGenerator MILL_MORPHING at 2000-04-20 must NOT pad banlist slots with 2-tribute Lv7+ vanillas!
        cn.garymb.ygomobile.rpg.model.AiOpponent millOpp = null;
        for (cn.garymb.ygomobile.rpg.model.AiOpponent o : cn.garymb.ygomobile.rpg.engine.AiDeckGenerator.getDemoOpponents()) {
            if ("ai_mill_morphing".equals(o.id)) {
                millOpp = o;
                break;
            }
        }
        assertNotNull("ai_mill_morphing opponent must exist", millOpp);
        for (int seed = 0; seed < 20; seed++) {
            cn.garymb.ygomobile.rpg.engine.AiDeckGenerator.GeneratedAiDeck millDeck =
                    cn.garymb.ygomobile.rpg.engine.AiDeckGenerator.generateDeck(catalog, millOpp, "2000-04-20", new java.util.Random(seed));
            for (int cid : millDeck.main) {
                cn.garymb.ygomobile.rpg.model.RpgCard card = catalog.findCard(cid);
                if (card != null && card.isMonster()) {
                    assertTrue("MILL_MORPHING 2000-04-20 deck (seed " + seed + ") must NOT contain 2-tribute Lv7+ brick: " + card.nameCn,
                            card.level < 7);
                }
            }
        }
    }

    @Test
    public void penguinSoldierBattleSurvivalTargetTest() {
        final int BEUD = 23995346;       // 青眼究极龙 (4500 Fusion)
        final int GEMINI_ELF = 69140098; // 双生精灵 (1900)
        final int DD_WARRIOR = 37043180; // 异次元的战士 (1200)
        final int CYBER_STEIN = 69015963;// 恶魔科学怪人 (700)

        // 1) Exact T5 replay: AI LP=900, Penguin Soldier flipped in Damage Step by Gemini Elf (1900, ALREADY attacked!).
        //    Opponent still has unattacked BEUD (4500), D.D. Warrior (1200), Cyber-Stein (700).
        //    AI MUST bounce BEUD (idx 0) + D.D. Warrior (idx 2) so only Cyber-Stein (700 < 900) remains -> SURVIVES at 200 LP!
        RpgAiDuelState st = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        st.myProtocolPlayer = 1; // AI is P1 (local 0), opponent is P0 (local 1)
        st.turnPlayer = 1;       // opponent's turn
        st.turnCount = 5;
        st.lp[0] = 900;
        st.lp[1] = 1000;
        st.phase = RpgAiDuelState.PHASE_DAMAGE;
        placeMonster(st, 0, 2, RpgAiCardKnowledge.PENGUIN_SOLDIER, RpgAiDuelState.POS_FACEUP_DEFENSE, 750, 500);
        placeMonster(st, 1, 3, BEUD, RpgAiDuelState.POS_FACEUP_ATTACK, 4500, 3800);
        placeMonster(st, 1, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        placeMonster(st, 1, 0, DD_WARRIOR, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 1000);
        placeMonster(st, 1, 1, CYBER_STEIN, RpgAiDuelState.POS_FACEUP_ATTACK, 700, 500);

        // Simulate MSG_ATTACK: opponent (proto 0) Gemini Elf (seq 2) attacked AI (proto 1) Penguin Soldier (seq 2)
        ByteBuffer atkMsg = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        atkMsg.put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) RpgAiDuelState.POS_FACEUP_ATTACK);
        atkMsg.put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) RpgAiDuelState.POS_FACEDOWN_DEFENSE);
        atkMsg.flip();
        st.onAttack(atkMsg);
        assertTrue("onAttack must mark Gemini Elf as attackedThisTurn", st.mzone[1][2].attackedThisTurn);
        assertFalse("Unattacked BEUD must NOT be marked attackedThisTurn", st.mzone[1][3].attackedThisTurn);

        st.lastActivatingCode = RpgAiCardKnowledge.PENGUIN_SOLDIER;
        st.lastSelectHint = 505; // HINTMSG_RTOHAND

        RpgAiStrategy strat = new RpgAiStrategy(st, null, "MILL_MORPHING");
        // MSG_SELECT_CARD: player=1, cancelable=0, min=1, max=2, count=5 (BEUD=0, Gemini=1, DD=2, Stein=3, Penguin=4)
        ByteBuffer sel = ByteBuffer.allocate(5 + 5 * 8).order(ByteOrder.LITTLE_ENDIAN);
        sel.put((byte) 1).put((byte) 0).put((byte) 1).put((byte) 2).put((byte) 5);
        sel.putInt(BEUD).put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 3).put((byte) 0);       // idx 0
        sel.putInt(GEMINI_ELF).put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0); // idx 1
        sel.putInt(DD_WARRIOR).put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 0).put((byte) 0); // idx 2
        sel.putInt(CYBER_STEIN).put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 1).put((byte) 0);// idx 3
        sel.putInt(RpgAiCardKnowledge.PENGUIN_SOLDIER).put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0); // idx 4
        sel.flip();

        byte[] resp = strat.chooseSelectCard(sel);
        assertEquals("Penguin Soldier must bounce 2 opponent monsters", 3, resp.length);
        assertEquals(2, resp[0]);
        java.util.Set<Integer> picked = new java.util.HashSet<>();
        picked.add((int) resp[1]);
        picked.add((int) resp[2]);
        assertTrue("Must bounce unattacked BEUD (idx 0)", picked.contains(0));
        assertTrue("Must bounce unattacked D.D. Warrior (idx 2) to survive at 200 LP!", picked.contains(2));
        assertFalse("MUST NOT waste bounce on already-attacked Gemini Elf (idx 1)!", picked.contains(1));

        // 2) Partial lethal + Fusion bounce: LP=1000, BEUD already attacked, D.D. Warrior (1200) + Cyber-Stein (700) unattacked.
        //    Bouncing D.D. Warrior (idx 2) drops remaining damage to 700 < 1000 (SAFE!), so 2nd bounce SHOULD return BEUD (idx 0) to Extra Deck!
        st.lp[0] = 1000;
        st.mzone[1][3].attackedThisTurn = true;
        st.lastActivatingCode = RpgAiCardKnowledge.PENGUIN_SOLDIER;
        st.lastSelectHint = 505;
        sel.rewind();
        byte[] resp2 = strat.chooseSelectCard(sel);
        assertEquals(2, resp2[0]);
        java.util.Set<Integer> picked2 = new java.util.HashSet<>();
        picked2.add((int) resp2[1]);
        picked2.add((int) resp2[2]);
        assertTrue("Pick 1 must stop lethal D.D. Warrior (idx 2)", picked2.contains(2));
        assertTrue("Once safe (700 < 1000), Pick 2 should bounce Fusion BEUD (idx 0) to Extra Deck!", picked2.contains(0));

        // 3) New turn resets attackedThisTurn flags
        ByteBuffer nt = ByteBuffer.allocate(1).put((byte) 1);
        nt.flip();
        st.onNewTurn(nt);
        assertFalse("onNewTurn must reset attackedThisTurn", st.mzone[1][2].attackedThisTurn);
        assertFalse("onNewTurn must reset attackedThisTurn", st.mzone[1][3].attackedThisTurn);
    }

    @Test
    public void searcherLoopAndMandatoryMofFixesTest() {
        final int GEMINI_ELF = 69140098;

        // 1) T2 replay: AI chained MST earlier in M1 (stale pendingActivatingCode/lastActivatingCode = MST),
        //    then Set Magician of Faith was flipped by battle (mandatory TRIGGER_F, no EffectYN/Chaining before SelectCard).
        //    GY has MST (idx 0), Pot of Greed (idx 1), Delinquent Duo (idx 2).
        //    MUST recover Pot of Greed (idx 1), NEVER MST (idx 0)!
        RpgAiDuelState t2 = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        t2.myProtocolPlayer = 0;
        t2.turnPlayer = 1;
        t2.turnCount = 2;
        t2.phase = RpgAiDuelState.PHASE_DAMAGE;
        t2.lastActivatingCode = RpgAiCardKnowledge.FORCEFUL_SENTRY; // opponent's last chain!
        RpgAiStrategy t2Strat = new RpgAiStrategy(t2, null, "KEITH_MACHINE_COIN");
        // Simulate stale MST chain from earlier in M1
        t2.szone[1][2] = new RpgAiDuelState.CardSlot();
        t2.szone[1][2].code = RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER;
        t2.szone[1][2].location = RpgAiDuelState.LOC_SZONE;
        t2.szone[1][2].position = RpgAiDuelState.POS_FACEUP_ATTACK;
        t2.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER, 1, RpgAiDuelState.LOC_SZONE, 2, 0));
        // Now mandatory Magician of Faith GY selection (all items are Spells!)
        ByteBuffer mofSel = ByteBuffer.allocate(5 + 3 * 8).order(ByteOrder.LITTLE_ENDIAN);
        mofSel.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 3);
        mofSel.putInt(RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON).put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 0).put((byte) 0); // idx 0
        mofSel.putInt(RpgAiCardKnowledge.POT_OF_GREED).put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 1).put((byte) 0);           // idx 1
        mofSel.putInt(RpgAiCardKnowledge.DELINQUENT_DUO).put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 2).put((byte) 0);         // idx 2
        mofSel.flip();
        byte[] mofResp = t2Strat.chooseSelectCard(mofSel);
        assertEquals("Mandatory Magician of Faith MUST recover Pot of Greed (idx 1), NOT MST!", 1, mofResp[1]);

        // 2) T5/T7 replay: Behind against 2x Gemini Elf (1900+1900), GY has Pot of Greed, hand has Magician of Faith + Witch + Sangan.
        //    AI MUST Set Magician of Faith (idx 0) to recover Pot of Greed instead of passively looping Witch/Sangan!
        RpgAiDuelState t5 = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        t5.myProtocolPlayer = 0;
        t5.turnPlayer = 0;
        t5.turnCount = 5;
        t5.lp[0] = 5100;
        t5.lp[1] = 7000;
        t5.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(t5, 1, 1, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        placeMonster(t5, 1, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        addGraveCard(t5, 0, RpgAiCardKnowledge.POT_OF_GREED);
        addHandCard(t5, RpgAiCardKnowledge.MAGICIAN_OF_FAITH);
        addHandCard(t5, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST);
        addHandCard(t5, RpgAiCardKnowledge.SANGAN);
        RpgAiStrategy t5Strat = new RpgAiStrategy(t5, null, "KEITH_MACHINE_COIN");
        RpgAiStrategy.IdleCmdPrompt t5Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t5Prompt.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MAGICIAN_OF_FAITH, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0)); // idx 0
        t5Prompt.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1)); // idx 1
        t5Prompt.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SANGAN, 0, 0, RpgAiDuelState.LOC_HAND, 2, 0, 0, 2)); // idx 2
        t5Prompt.canEnd = true;
        int t5Cmd = t5Strat.chooseIdleCmd(t5Prompt);
        assertEquals("Should choose MSET action (opcode 3)", 3, t5Cmd & 0xFFFF);
        assertEquals("With Pot of Greed in GY vs 2x Gemini Elf, MUST Set Magician of Faith (idx 0) over Witch/Sangan!",
                0, (t5Cmd >> 16) & 0xFFFF);

        // 3) T6 replay: Witch destroyed vs 2x Gemini Elf, AI already holds Magician of Faith in hand.
        //    Deck has Sangan (idx 0) and Blast Sphere (idx 1). MUST search Blast Sphere (idx 1) to break the board!
        RpgAiDuelState t6 = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        t6.myProtocolPlayer = 0;
        t6.turnPlayer = 1;
        t6.turnCount = 6;
        t6.lp[0] = 5100;
        t6.lp[1] = 7000;
        t6.phase = RpgAiDuelState.PHASE_DAMAGE;
        placeMonster(t6, 1, 1, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        placeMonster(t6, 1, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        addHandCard(t6, RpgAiCardKnowledge.MAGICIAN_OF_FAITH);
        addGraveCard(t6, 0, RpgAiCardKnowledge.SANGAN);
        addGraveCard(t6, 0, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST);
        t6.lastActivatingCode = RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST;
        RpgAiStrategy t6Strat = new RpgAiStrategy(t6, null, "KEITH_MACHINE_COIN");
        ByteBuffer deckSel = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        deckSel.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 2);
        deckSel.putInt(RpgAiCardKnowledge.SANGAN).put((byte) 0).put((byte) RpgAiDuelState.LOC_DECK).put((byte) 0).put((byte) 0);       // idx 0
        deckSel.putInt(RpgAiCardKnowledge.BLAST_SPHERE).put((byte) 0).put((byte) RpgAiDuelState.LOC_DECK).put((byte) 1).put((byte) 0); // idx 1
        deckSel.flip();
        byte[] deckResp = t6Strat.chooseSelectCard(deckSel);
        assertEquals("Behind against 2x Gemini Elf, Witch MUST search Blast Sphere (idx 1) instead of looping Sangan!",
                1, deckResp[1]);

        // 4) T1 replay: Do NOT Set a 2nd duplicate Mystical Space Typhoon face-down when 1 MST is already Set!
        RpgAiDuelState t1 = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        t1.myProtocolPlayer = 0;
        t1.turnPlayer = 0;
        t1.turnCount = 1;
        t1.phase = RpgAiDuelState.PHASE_MAIN1;
        t1.szone[0][2] = new RpgAiDuelState.CardSlot();
        t1.szone[0][2].code = RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON;
        t1.szone[0][2].location = RpgAiDuelState.LOC_SZONE;
        t1.szone[0][2].position = RpgAiDuelState.POS_FACEDOWN_ATTACK;
        RpgAiStrategy t1Strat = new RpgAiStrategy(t1, null, "KEITH_MACHINE_COIN");
        RpgAiStrategy.IdleCmdPrompt t1Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t1Prompt.ssetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t1Prompt.canEnd = true;
        int t1Cmd = t1Strat.chooseIdleCmd(t1Prompt);
        assertEquals("MUST NOT Set a duplicate 2nd MST into Feather Duster/Heavy Storm!", 7, t1Cmd & 0xFFFF);
    }

    @Test
    public void confirmCardsHandSnipeAndSelfLethalConfiscationTest() {
        final int GEMINI_ELF = 69140098;

        // 1) Exact T1 replay: Forceful Sentry reveals opponent's 5-card hand via MSG_CONFIRM_CARDS (31),
        //    then single_duel.cpp masks all 5 codes to 0 in MSG_SELECT_CARD!
        //    Hand: [0: Monster Reborn, 1: Confiscation, 2: Pot of Greed, 3: Swords, 4: Forceful Sentry].
        //    AI MUST pick Pot of Greed (idx 2), NOT blindly pick idx 0 (Monster Reborn)!
        RpgAiDuelState t1 = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        t1.myProtocolPlayer = 0; // AI = proto 0 (local 0), opp = proto 1 (local 1)
        t1.turnPlayer = 0;
        t1.turnCount = 1;
        t1.phase = RpgAiDuelState.PHASE_MAIN1;
        int[] oppHand = {
                RpgAiCardKnowledge.MONSTER_REBORN,
                RpgAiCardKnowledge.CONFISCATION,
                RpgAiCardKnowledge.POT_OF_GREED,
                RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT,
                RpgAiCardKnowledge.FORCEFUL_SENTRY
        };
        ByteBuffer confirmHand = ByteBuffer.allocate(3 + oppHand.length * 7).order(ByteOrder.LITTLE_ENDIAN);
        confirmHand.put((byte) 0).put((byte) 0).put((byte) oppHand.length);
        for (int i = 0; i < oppHand.length; i++) {
            confirmHand.putInt(oppHand[i]).put((byte) 1).put((byte) RpgAiDuelState.LOC_HAND).put((byte) i);
        }
        confirmHand.flip();
        t1.onConfirmCards(confirmHand);

        // Now send single_duel.cpp-masked MSG_SELECT_CARD (all rawCode == 0!)
        ByteBuffer sentrySel = ByteBuffer.allocate(5 + oppHand.length * 8).order(ByteOrder.LITTLE_ENDIAN);
        sentrySel.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) oppHand.length);
        for (int i = 0; i < oppHand.length; i++) {
            sentrySel.putInt(0).put((byte) 1).put((byte) RpgAiDuelState.LOC_HAND).put((byte) i).put((byte) 0);
        }
        sentrySel.flip();
        RpgAiStrategy t1Strat = new RpgAiStrategy(t1, null, "HAND_CONTROL_GOODSTUFF");
        byte[] sentryResp = t1Strat.chooseSelectCard(sentrySel);
        assertEquals("Forceful Sentry MUST snipe Pot of Greed (idx 2) from MSG_CONFIRM_CARDS, NOT idx 0!", 2, sentryResp[1]);

        // 2) Opponent's Painful Choice: MSG_CONFIRM_CARDS reveals 5 opponent deck cards, then MSG_SELECT_CARD masks codes to 0.
        //    AI MUST give opponent the LOWEST-threat card (Dark Elf, idx 2) instead of Pot of Greed (idx 0)!
        int[] oppDeck = {
                RpgAiCardKnowledge.POT_OF_GREED,
                RpgAiCardKnowledge.RAIGEKI,
                RpgAiCardKnowledge.DARK_ELF,
                RpgAiCardKnowledge.SANGAN,
                RpgAiCardKnowledge.MONSTER_REBORN
        };
        ByteBuffer confirmDeck = ByteBuffer.allocate(3 + oppDeck.length * 7).order(ByteOrder.LITTLE_ENDIAN);
        confirmDeck.put((byte) 0).put((byte) 0).put((byte) oppDeck.length);
        for (int i = 0; i < oppDeck.length; i++) {
            confirmDeck.putInt(oppDeck[i]).put((byte) 1).put((byte) RpgAiDuelState.LOC_DECK).put((byte) (10 + i));
        }
        confirmDeck.flip();
        t1.onConfirmCards(confirmDeck);
        ByteBuffer painfulSel = ByteBuffer.allocate(5 + oppDeck.length * 8).order(ByteOrder.LITTLE_ENDIAN);
        painfulSel.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) oppDeck.length);
        for (int i = 0; i < oppDeck.length; i++) {
            painfulSel.putInt(0).put((byte) 1).put((byte) RpgAiDuelState.LOC_DECK).put((byte) i).put((byte) 0);
        }
        painfulSel.flip();
        byte[] painfulResp = t1Strat.chooseSelectCard(painfulSel);
        assertEquals("Against opponent's Painful Choice, MUST give lowest-threat Dark Elf (idx 2)!", 2, painfulResp[1]);

        // 3) Exact T11 replay: AI LP=2300, 0 monsters on board, 0 summonable/settable monsters, opponent has Gemini Elf (1900).
        //    Paying 1000 LP for Confiscation drops LP to 1300 <= 1900 (self-lethal suicide!) -> MUST NOT activate!
        RpgAiDuelState t11 = new RpgAiDuelState(catalog, tributeRule, "2000-04-20");
        t11.myProtocolPlayer = 0;
        t11.turnPlayer = 0;
        t11.turnCount = 11;
        t11.lp[0] = 2300;
        t11.lp[1] = 4200;
        t11.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(t11, 1, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        t11.hand[1].add(new RpgAiDuelState.CardSlot());
        addHandCard(t11, RpgAiCardKnowledge.CONFISCATION);
        RpgAiStrategy t11Strat = new RpgAiStrategy(t11, null, "HAND_CONTROL_GOODSTUFF");
        RpgAiStrategy.IdleCmdPrompt t11Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t11Prompt.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.CONFISCATION, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t11Prompt.canEnd = true;
        int t11Cmd = t11Strat.chooseIdleCmd(t11Prompt);
        assertEquals("At 2300 LP vs 1900 with no blocker, MUST NOT pay 1000 LP Confiscation into self-lethal!", 7, t11Cmd & 0xFFFF);

        // 4) T9 control case: at 3300 LP vs 1900 (3300 - 1000 = 2300 > 1900), activating Confiscation IS safe!
        t11.lp[0] = 3300;
        int t9Cmd = t11Strat.chooseIdleCmd(t11Prompt);
        assertEquals("At safe 3300 LP vs 1900, Confiscation SHOULD activate (opcode 5)!", 5, t9Cmd & 0xFFFF);
    }

    @Test
    public void crushCardVirusNoBackToBackAndDuplicateSetTest() {
        final int DD_WARRIOR = 37043180;
        final int SUMMONED_SKULL = 70781052;

        // 1) T2[M1] replay: Do NOT Set a 2nd duplicate Crush Card Virus face-down when 1 CCV is already Set!
        RpgAiDuelState t2 = new RpgAiDuelState(catalog, tributeRule, "2000-04-25");
        t2.myProtocolPlayer = 1;
        t2.turnPlayer = 0; // AI turn
        t2.turnCount = 2;
        t2.phase = RpgAiDuelState.PHASE_MAIN1;
        t2.szone[0][2] = new RpgAiDuelState.CardSlot();
        t2.szone[0][2].code = RpgAiCardKnowledge.CRUSH_CARD_VIRUS;
        t2.szone[0][2].location = RpgAiDuelState.LOC_SZONE;
        t2.szone[0][2].position = RpgAiDuelState.POS_FACEDOWN_ATTACK;
        addHandCard(t2, RpgAiCardKnowledge.CRUSH_CARD_VIRUS);
        RpgAiStrategy t2Strat = new RpgAiStrategy(t2, null, "DARK_VIRUS");
        RpgAiStrategy.IdleCmdPrompt t2Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t2Prompt.ssetable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.CRUSH_CARD_VIRUS, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t2Prompt.canEnd = true;
        int t2Cmd = t2Strat.chooseIdleCmd(t2Prompt);
        assertEquals("MUST NOT Set a 2nd duplicate Crush Card Virus into Feather Duster / Heavy Storm!",
                7, t2Cmd & 0xFFFF);

        // 2) T3[DP] -> T4[M1] replay: Resolving unnegated CCV #1 sets myCrushCardVirusOppTurnsLeft=3;
        //    opponent End Phase decrements 3 -> 2; on T4[M1] against only D.D. Warrior (1200 ATK),
        //    AI MUST decline (-1) firing a redundant 2nd CCV!
        RpgAiDuelState s = new RpgAiDuelState(catalog, tributeRule, "2000-04-25");
        s.myProtocolPlayer = 1; // AI=proto 1 (local 0), opp=proto 0 (local 1)
        s.turnPlayer = 1;       // T3 opponent's turn
        s.turnCount = 3;
        s.phase = RpgAiDuelState.PHASE_DRAW;
        s.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.CRUSH_CARD_VIRUS, 0, RpgAiDuelState.LOC_SZONE, 2, 0));
        s.onChainEnd();
        assertEquals("Unnegated CCV resolution must start 3 opponent-turn virus countdown",
                3, s.myCrushCardVirusOppTurnsLeft);

        // T3 opponent End Phase -> countdown 3 -> 2
        ByteBuffer epBuf = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN);
        epBuf.putShort((short) RpgAiDuelState.PHASE_END).flip();
        s.onNewPhase(epBuf);
        assertEquals("Opponent End Phase 1 must decrement CCV countdown to 2",
                2, s.myCrushCardVirusOppTurnsLeft);

        // T4[M1] AI's turn: opponent only controls D.D. Warrior (1200 ATK) + 2 cards in hand
        s.turnPlayer = 0;
        s.turnCount = 4;
        s.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(s, 1, 2, DD_WARRIOR, RpgAiDuelState.POS_FACEUP_ATTACK, 1200, 1000);
        s.hand[1].add(new RpgAiDuelState.CardSlot());
        s.hand[1].add(new RpgAiDuelState.CardSlot());
        RpgAiStrategy sStrat = new RpgAiStrategy(s, null, "DARK_VIRUS");
        assertEquals("While CCV #1 is still active (2 opp turns left) and opp has no face-up >=1500 ATK, MUST decline CCV #2!",
                -1, sStrat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.CRUSH_CARD_VIRUS)));

        // 3) Active CCV exception: If opponent revives/Special Summons face-up Summoned Skull (2500 ATK),
        //    CCV #2 SHOULD fire (0) to destroy the >=1500 ATK board threat!
        placeMonster(s, 1, 1, SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        assertEquals("When opponent controls a face-up >=1500 ATK threat even under active CCV, CCV #2 SHOULD fire!",
                0, sStrat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.CRUSH_CARD_VIRUS)));
        s.mzone[1][1] = null; // remove Summoned Skull

        // 4) After 2 more opponent End Phases (T5 EP -> 1, T7 EP -> 0), CCV #1 expires and CCV #2 fires normally!
        s.turnPlayer = 1;
        epBuf.clear();
        epBuf.putShort((short) RpgAiDuelState.PHASE_END).flip();
        s.onNewPhase(epBuf); // 2 -> 1
        assertEquals(1, s.myCrushCardVirusOppTurnsLeft);
        epBuf.clear();
        epBuf.putShort((short) RpgAiDuelState.PHASE_END).flip();
        s.onNewPhase(epBuf); // 1 -> 0
        assertEquals(0, s.myCrushCardVirusOppTurnsLeft);
        s.phase = RpgAiDuelState.PHASE_DRAW;
        assertEquals("Once CCV #1 has expired after 3 opponent turns, CCV #2 SHOULD fire!",
                0, sStrat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.CRUSH_CARD_VIRUS)));

        // 5) Negated CCV #1 (MSG_CHAIN_NEGATED / MSG_CHAIN_DISABLED): countdown MUST stay 0 so backup CCV can fire!
        s.currentChain.clear();
        s.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.CRUSH_CARD_VIRUS, 0, RpgAiDuelState.LOC_SZONE, 2, 0));
        ByteBuffer negBuf = ByteBuffer.allocate(1).put((byte) 1); // 1-based chain index 1
        negBuf.flip();
        s.onChainNegatedOrDisabled(negBuf);
        s.onChainEnd();
        assertEquals("Negated CCV must NOT start the 3-turn virus countdown!",
                0, s.myCrushCardVirusOppTurnsLeft);
        assertEquals("After CCV #1 was negated, backup CCV #2 SHOULD still fire!",
                0, sStrat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.CRUSH_CARD_VIRUS)));

        // 6) T3[DP] replay: DARK_VIRUS Sangan search while CCV #1 is active, CCV #2 is already Set,
        //    and Delinquent Duo is in GY -> MUST search Magician of Faith (idx 1), NOT redundant Mask of Darkness (idx 0)!
        RpgAiDuelState searchState = new RpgAiDuelState(catalog, tributeRule, "2000-04-25");
        searchState.myProtocolPlayer = 1;
        searchState.turnPlayer = 1;
        searchState.turnCount = 3;
        searchState.phase = RpgAiDuelState.PHASE_DRAW;
        searchState.myCrushCardVirusOppTurnsLeft = 3;
        searchState.szone[0][1] = new RpgAiDuelState.CardSlot();
        searchState.szone[0][1].code = RpgAiCardKnowledge.CRUSH_CARD_VIRUS;
        searchState.szone[0][1].location = RpgAiDuelState.LOC_SZONE;
        searchState.szone[0][1].position = RpgAiDuelState.POS_FACEDOWN_ATTACK;
        addGraveCard(searchState, 0, RpgAiCardKnowledge.DELINQUENT_DUO);
        addGraveCard(searchState, 0, RpgAiCardKnowledge.CRUSH_CARD_VIRUS);
        RpgAiStrategy searchStrat = new RpgAiStrategy(searchState, null, "DARK_VIRUS");
        int[] deckOpts = {
                RpgAiCardKnowledge.MASK_OF_DARKNESS,
                RpgAiCardKnowledge.MAGICIAN_OF_FAITH,
                RpgAiCardKnowledge.WALL_OF_ILLUSION
        };
        ByteBuffer deckSel = ByteBuffer.allocate(5 + deckOpts.length * 8).order(ByteOrder.LITTLE_ENDIAN);
        deckSel.put((byte) 1).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) deckOpts.length);
        for (int i = 0; i < deckOpts.length; i++) {
            deckSel.putInt(deckOpts[i]).put((byte) 1).put((byte) RpgAiDuelState.LOC_DECK).put((byte) i).put((byte) 0);
        }
        deckSel.flip();
        byte[] deckResp = searchStrat.chooseSelectCard(deckSel);
        assertEquals("While CCV is active and 2nd CCV is already Set, DARK_VIRUS Sangan MUST search Magician of Faith (idx 1) to recover Delinquent Duo, NOT redundant Mask of Darkness!",
                1, deckResp[1]);
    }

    @Test
    public void darkElfNoSuicideCyberSteinTurn1TrunadeAndDupSolemnTest() {
        final int GEMINI_ELF = 69140098;

        // 1) Exact Game 1 / 5 / 8 / 14 replay: Dark Elf at LP <= 1000 MUST NOT declare an attack (instant LP=0 suicide!),
        //    both on an open board AND against opponent monsters!
        RpgAiDuelState de = new RpgAiDuelState(catalog, tributeRule, "2000-05-15");
        de.myProtocolPlayer = 0;
        de.turnPlayer = 0;
        de.turnCount = 10;
        de.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        de.lp[0] = 1000;
        de.lp[1] = 4100;
        placeMonster(de, 0, 2, RpgAiCardKnowledge.DARK_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 2000, 800);
        RpgAiStrategy deStrat = new RpgAiStrategy(de, null, "HAND_CONTROL_GOODSTUFF");

        RpgAiStrategy.BattleCmdPrompt bpOpen = new RpgAiStrategy.BattleCmdPrompt();
        bpOpen.attackable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.DARK_ELF, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        bpOpen.canMain2 = true;
        bpOpen.canEnd = true;
        int cmdOpen = deStrat.chooseBattleCmd(bpOpen);
        assertNotEquals("Dark Elf MUST NOT suicide by attacking directly at LP=1000!", 1, cmdOpen & 0xFFFF);

        // Even with a face-down opponent monster (Game 1 T9 / Game 14 T14), Dark Elf MUST NOT attack at LP=1000!
        placeMonster(de, 1, 2, RpgAiCardKnowledge.SANGAN, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1000, 600);
        int cmdMon = deStrat.chooseBattleCmd(bpOpen);
        assertNotEquals("Dark Elf MUST NOT suicide into face-down monster at LP=1000!", 1, cmdMon & 0xFFFF);

        // With both Gemini Elf (free) and Dark Elf at LP=1000 vs open board, MUST attack with Gemini Elf (idx 1)!
        de.mzone[1][2] = null;
        placeMonster(de, 0, 1, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        RpgAiStrategy.BattleCmdPrompt bpBoth = new RpgAiStrategy.BattleCmdPrompt();
        bpBoth.attackable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.DARK_ELF, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        bpBoth.attackable.add(new RpgAiStrategy.CmdEntry(
                GEMINI_ELF, 0, 0, RpgAiDuelState.LOC_MZONE, 1, 0, 0, 1));
        bpBoth.canEnd = true;
        int cmdBoth = deStrat.chooseBattleCmd(bpBoth);
        assertEquals("Should declare attack with free Gemini Elf", 1, cmdBoth & 0xFFFF);
        assertEquals("Must pick Gemini Elf (idx 1), NOT suicidal Dark Elf (idx 0)!", 1, cmdBoth >>> 16);

        // At LP=2000 vs opponent LP=1500 (lethal direct!), Dark Elf SHOULD swing for lethal (leaves 1000 LP > 0 and wins)!
        de.lp[0] = 2000;
        de.lp[1] = 1500;
        int cmdLethal = deStrat.chooseBattleCmd(bpOpen);
        assertEquals("At LP=2000 vs opp LP=1500, Dark Elf lethal direct attack SHOULD fire!", 1, cmdLethal & 0xFFFF);

        // At LP=2000 vs opponent LP=4000 (non-lethal), Dark Elf SHOULD NOT drop to 1000 LP on a non-lethal poke!
        de.lp[1] = 4000;
        int cmdLowNonLethal = deStrat.chooseBattleCmd(bpOpen);
        assertNotEquals("At LP=2000 vs opp LP=4000, Dark Elf must NOT burn LP to 1000 on non-lethal poke!",
                1, cmdLowNonLethal & 0xFFFF);

        // 2) Exact Game 4 / 14 replay: Cyber-Stein on Turn 1 going first (no Battle Phase!) MUST NOT summon or activate!
        RpgAiDuelState t1 = new RpgAiDuelState(catalog, tributeRule, "2000-05-15");
        t1.myProtocolPlayer = 0;
        t1.turnPlayer = 0;
        t1.turnCount = 1; // Going first: NO Battle Phase!
        t1.phase = RpgAiDuelState.PHASE_MAIN1;
        t1.lp[0] = 8000;
        t1.lp[1] = 8000;
        addHandCard(t1, RpgAiCardKnowledge.CYBER_STEIN);
        addHandCard(t1, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST);
        RpgAiStrategy fusionStrat = new RpgAiStrategy(t1, null, "FUSION_COMBO");
        RpgAiStrategy.IdleCmdPrompt t1Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t1Prompt.summonable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.CYBER_STEIN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t1Prompt.msetable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        t1Prompt.canEnd = true;
        int t1Cmd = fusionStrat.chooseIdleCmd(t1Prompt);
        assertEquals("On Turn 1 (no Battle Phase), MUST Set Witch (opcode 3), NOT summon Cyber-Stein into T2 OTK!",
                3, t1Cmd & 0xFFFF);

        // Even if Cyber-Stein is somehow on field on Turn 1, MUST NOT activate its 5000 LP ignition effect!
        RpgAiStrategy.IdleCmdPrompt t1ActPrompt = new RpgAiStrategy.IdleCmdPrompt();
        t1ActPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.CYBER_STEIN, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        t1ActPrompt.canEnd = true;
        assertEquals("Cyber-Stein ignition MUST NOT activate on Turn 1!", 7, fusionStrat.chooseIdleCmd(t1ActPrompt) & 0xFFFF);
        assertEquals("Cyber-Stein MR1 priority chain MUST decline on Turn 1!",
                -1, fusionStrat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.CYBER_STEIN)));

        // On Turn 2 Main 1 (Battle Phase available, no Swords lock), Cyber-Stein SHOULD activate!
        t1.turnCount = 2;
        assertEquals("On Turn 2 Main 1 with Battle Phase available, Cyber-Stein SHOULD activate (opcode 5)!",
                5, fusionStrat.chooseIdleCmd(t1ActPrompt) & 0xFFFF);

        // 3) Exact Game 9 T2 replay: Giant Trunade MUST NOT fire against face-down Mirror Force on a passive Set-Sangan turn!
        RpgAiDuelState tr = new RpgAiDuelState(catalog, tributeRule, "2000-05-15");
        tr.myProtocolPlayer = 1;
        tr.turnPlayer = 0;
        tr.turnCount = 2;
        tr.phase = RpgAiDuelState.PHASE_MAIN1;
        tr.lp[0] = 8000;
        tr.lp[1] = 7000;
        placeMonster(tr, 1, 2, RpgAiCardKnowledge.DARK_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 2000, 800);
        tr.szone[1][2] = new RpgAiDuelState.CardSlot();
        tr.szone[1][2].code = 0; // face-down trap (Mirror Force)
        tr.szone[1][2].location = RpgAiDuelState.LOC_SZONE;
        tr.szone[1][2].position = RpgAiDuelState.POS_FACEDOWN_ATTACK;
        addHandCard(tr, RpgAiCardKnowledge.GIANT_TRUNADE);
        addHandCard(tr, RpgAiCardKnowledge.SANGAN);
        RpgAiStrategy trStrat = new RpgAiStrategy(tr, null, "FUSION_COMBO");
        RpgAiStrategy.IdleCmdPrompt trPrompt = new RpgAiStrategy.IdleCmdPrompt();
        trPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.GIANT_TRUNADE, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        trPrompt.msetable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.SANGAN, 1, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        trPrompt.canEnd = true;
        int trCmd = trStrat.chooseIdleCmd(trPrompt);
        assertEquals("With no attacker/push this turn, MUST Set Sangan (opcode 3) instead of wasting Giant Trunade!",
                3, trCmd & 0xFFFF);

        // When holding Cyber-Stein on Turn 2 with free zones, Giant Trunade SHOULD fire FIRST to clear backrow!
        trPrompt.summonable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.CYBER_STEIN, 1, 0, RpgAiDuelState.LOC_HAND, 2, 0, 0, 0));
        int trPushCmd = trStrat.chooseIdleCmd(trPrompt);
        assertEquals("When Cyber-Stein push is ready on Turn 2, Giant Trunade SHOULD fire BEFORE Stein (opcode 5)!",
                5, trPushCmd & 0xFFFF);

        // 4) Exact Game 3 T2 / Game 14 T1 replay: MUST NOT Set a 2nd duplicate Solemn Judgment into Feather Duster!
        RpgAiDuelState sj = new RpgAiDuelState(catalog, tributeRule, "2000-05-15");
        sj.myProtocolPlayer = 0;
        sj.turnPlayer = 0;
        sj.turnCount = 1;
        sj.phase = RpgAiDuelState.PHASE_MAIN1;
        sj.szone[0][2] = new RpgAiDuelState.CardSlot();
        sj.szone[0][2].code = RpgAiCardKnowledge.SOLEMN_JUDGMENT;
        sj.szone[0][2].location = RpgAiDuelState.LOC_SZONE;
        sj.szone[0][2].position = RpgAiDuelState.POS_FACEDOWN_ATTACK;
        addHandCard(sj, RpgAiCardKnowledge.SOLEMN_JUDGMENT);
        RpgAiStrategy sjStrat = new RpgAiStrategy(sj, null, "MILL_MORPHING");
        RpgAiStrategy.IdleCmdPrompt sjPrompt = new RpgAiStrategy.IdleCmdPrompt();
        sjPrompt.ssetable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.SOLEMN_JUDGMENT, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        sjPrompt.canEnd = true;
        assertEquals("MUST NOT Set a duplicate 2nd Solemn Judgment into Feather Duster / Heavy Storm!",
                7, sjStrat.chooseIdleCmd(sjPrompt) & 0xFFFF);
    }

    @Test
    public void charityDiscardContextFlipSearcherPressureAndDarkElfLpLockTest() {
        final int GEMINI_ELF = 69140098;
        final int LA_JINN = 97590747;

        // 1) Exact Log 3 G15 T7 replay: Opponent has 0 cards in hand; Graceful Charity hand has
        //    {Snatch Steal, Harpie's Feather Duster, Delinquent Duo, Magician of Faith} + Monster Reborn in GY.
        //    AI MUST keep Feather Duster & Snatch Steal (or live MoF) and discard dead Delinquent Duo!
        RpgAiDuelState gc1 = new RpgAiDuelState(catalog, tributeRule, "2000-05-15");
        gc1.myProtocolPlayer = 0;
        gc1.turnPlayer = 0;
        gc1.turnCount = 7;
        gc1.phase = RpgAiDuelState.PHASE_MAIN1;
        gc1.lp[0] = 6000;
        gc1.lp[1] = 8000;
        gc1.lastActivatingCode = RpgAiCardKnowledge.GRACEFUL_CHARITY;
        // opp hand is EMPTY (0 cards!)
        addGraveCard(gc1, 0, RpgAiCardKnowledge.MONSTER_REBORN);
        int[] hand1 = {
                RpgAiCardKnowledge.SNATCH_STEAL,
                RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER,
                RpgAiCardKnowledge.DELINQUENT_DUO,
                RpgAiCardKnowledge.MAGICIAN_OF_FAITH
        };
        for (int c : hand1) addHandCard(gc1, c);
        ByteBuffer gc1Sel = ByteBuffer.allocate(5 + hand1.length * 8).order(ByteOrder.LITTLE_ENDIAN);
        gc1Sel.put((byte) 0).put((byte) 0).put((byte) 2).put((byte) 2).put((byte) hand1.length);
        for (int i = 0; i < hand1.length; i++) {
            gc1Sel.putInt(hand1[i]).put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) i).put((byte) 0);
        }
        gc1Sel.flip();
        RpgAiStrategy gc1Strat = new RpgAiStrategy(gc1, null, "HAND_CONTROL_GOODSTUFF");
        byte[] gc1Resp = gc1Strat.chooseSelectCard(gc1Sel);
        int d1 = gc1Resp[1] & 0xFF, d2 = gc1Resp[2] & 0xFF;
        assertTrue("Against 0-card opp hand, MUST discard dead Delinquent Duo (idx 2), NOT Feather Duster (idx 1)!",
                (d1 == 2 || d2 == 2) && d1 != 1 && d2 != 1);

        // 2) Exact Log 4 G11 T8 replay: Opponent board is EMPTY, AI has no usable free attacker on board,
        //    Charity hand is {La Jinn (1800), Witch of the Black Forest, Dark Hole} -> MUST keep La Jinn (idx 0)!
        RpgAiDuelState gc2 = new RpgAiDuelState(catalog, tributeRule, "2000-05-15");
        gc2.myProtocolPlayer = 1;
        gc2.turnPlayer = 0;
        gc2.turnCount = 8;
        gc2.phase = RpgAiDuelState.PHASE_MAIN1;
        gc2.lp[0] = 2000;
        gc2.lp[1] = 5900;
        gc2.lastActivatingCode = RpgAiCardKnowledge.GRACEFUL_CHARITY;
        placeMonster(gc2, 0, 2, RpgAiCardKnowledge.DARK_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 2000, 800);
        int[] hand2 = {
                LA_JINN,
                RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST,
                RpgAiCardKnowledge.DARK_HOLE
        };
        for (int c : hand2) addHandCard(gc2, c);
        ByteBuffer gc2Sel = ByteBuffer.allocate(5 + hand2.length * 8).order(ByteOrder.LITTLE_ENDIAN);
        gc2Sel.put((byte) 1).put((byte) 0).put((byte) 2).put((byte) 2).put((byte) hand2.length);
        for (int i = 0; i < hand2.length; i++) {
            gc2Sel.putInt(hand2[i]).put((byte) 1).put((byte) RpgAiDuelState.LOC_HAND).put((byte) i).put((byte) 0);
        }
        gc2Sel.flip();
        RpgAiStrategy gc2Strat = new RpgAiStrategy(gc2, null, "PEGASUS_TOON_ILLUSION");
        byte[] gc2Resp = gc2Strat.chooseSelectCard(gc2Sel);
        int b1 = gc2Resp[1] & 0xFF, b2 = gc2Resp[2] & 0xFF;
        assertTrue("With no free attacker on board vs empty opp board, MUST keep La Jinn (idx 0), NOT discard both monsters for Dark Hole!",
                b1 != 0 && b2 != 0);

        // 3) Exact Log 2 G5 T3 replay: AI controls Gemini Elf (1900) + face-down Witch (1100) at 6000 LP,
        //    opponent has only 1 face-down monster and 0 backrow -> MUST flip-summon Witch (opcode 2) for +1100 direct pressure!
        RpgAiDuelState fl = new RpgAiDuelState(catalog, tributeRule, "2000-05-15");
        fl.myProtocolPlayer = 0;
        fl.turnPlayer = 0;
        fl.turnCount = 3;
        fl.phase = RpgAiDuelState.PHASE_MAIN1;
        fl.lp[0] = 6000;
        fl.lp[1] = 8000;
        placeMonster(fl, 0, 2, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        placeMonster(fl, 0, 1, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1100, 1200);
        placeMonster(fl, 1, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 400);
        RpgAiStrategy flStrat = new RpgAiStrategy(fl, null, "HAND_CONTROL_GOODSTUFF");
        RpgAiStrategy.IdleCmdPrompt flPrompt = new RpgAiStrategy.IdleCmdPrompt();
        flPrompt.reposable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, 0, 0, RpgAiDuelState.LOC_MZONE, 1, 0, 0, 0));
        flPrompt.canBattle = true;
        flPrompt.canEnd = true;
        assertEquals("Dominating board with Gemini Elf vs 1 face-down & 0 backrow, MUST flip Witch (opcode 2) to push +1100!",
                2, flStrat.chooseIdleCmd(flPrompt) & 0xFFFF);

        // 4) Exact Log 2 G1 T33 replay: At 1800 LP with equipped Dark Elf (3000 ATK) as sole monster,
        //    MUST NOT pay 1000 LP for Delinquent Duo (dropping to 800 LP <= 1000 and locking out Dark Elf)!
        RpgAiDuelState dl = new RpgAiDuelState(catalog, tributeRule, "2000-05-15");
        dl.myProtocolPlayer = 0;
        dl.turnPlayer = 0;
        dl.turnCount = 33;
        dl.phase = RpgAiDuelState.PHASE_MAIN1;
        dl.lp[0] = 1800;
        dl.lp[1] = 1900;
        placeMonster(dl, 0, 2, RpgAiCardKnowledge.DARK_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 800);
        dl.hand[1].add(new RpgAiDuelState.CardSlot());
        dl.hand[1].add(new RpgAiDuelState.CardSlot());
        addHandCard(dl, RpgAiCardKnowledge.DELINQUENT_DUO);
        RpgAiStrategy dlStrat = new RpgAiStrategy(dl, null, "HAND_CONTROL_GOODSTUFF");
        RpgAiStrategy.IdleCmdPrompt dlPrompt = new RpgAiStrategy.IdleCmdPrompt();
        dlPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.DELINQUENT_DUO, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        dlPrompt.canEnd = true;
        assertEquals("At 1800 LP with Dark Elf as sole monster, MUST NOT pay 1000 LP for Duo and disable Dark Elf!",
                7, dlStrat.chooseIdleCmd(dlPrompt) & 0xFFFF);
    }

    @Test
    public void tornadoWallCounterplayManEaterBugTimingAndDarkHoleWallGuards() {
        final int RAINBOW_FISH = 97687912;
        final int AQUA_MADOOR = 85639257;
        final int CURSE_OF_DRAGON = 28279543;
        final int NEO_THE_MAGIC_SWORDSMAN = 50930991;
        final int DARK_ASSAILANT_LIKE = 86988864; // 1600/1500 beater stand-in

        // 1) Exact T32 replay: At 750 LP with Summoned Skull (2500) + Curse of Dragon (2000) + face-down
        //    Man-Eater Bug (450/600) vs opponent's lone face-down Magician of Faith (no Tribute in hand),
        //    MUST NOT Flip-Summon Man-Eater Bug into a lethal 450 ATK Attack-Position target!
        RpgAiDuelState meb = new RpgAiDuelState(catalog, tributeRule, "2000-05-30");
        meb.myProtocolPlayer = 1;
        meb.turnPlayer = 0;
        meb.turnCount = 32;
        meb.phase = RpgAiDuelState.PHASE_MAIN1;
        meb.lp[0] = 750;
        meb.lp[1] = 22000;
        placeMonster(meb, 0, 1, RpgAiCardKnowledge.SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        placeMonster(meb, 0, 2, CURSE_OF_DRAGON, RpgAiDuelState.POS_FACEUP_ATTACK, 2000, 1500);
        placeMonster(meb, 0, 4, RpgAiCardKnowledge.MAN_EATER_BUG, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 450, 600);
        placeMonster(meb, 1, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 400);
        RpgAiStrategy mebStrat = new RpgAiStrategy(meb, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt mebPrompt = new RpgAiStrategy.IdleCmdPrompt();
        mebPrompt.reposable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.MAN_EATER_BUG, 1, 0, RpgAiDuelState.LOC_MZONE, 4, 0, 0, 0));
        mebPrompt.canBattle = true;
        mebPrompt.canEnd = true;
        assertEquals("At 750 LP with strong beaters and only 1 opp Set monster, MUST NOT flip Man-Eater Bug (go BP = 6)!",
                6, mebStrat.chooseIdleCmd(mebPrompt) & 0xFFFF);

        // Contrast 1b: When opponent controls an unbeatable face-up 3000 ATK Blue-Eyes, MUST flip Man-Eater Bug even at 750 LP!
        placeMonster(meb, 1, 2, RpgAiCardKnowledge.BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        assertEquals("Against unbeatable 3000 ATK Blue-Eyes, MUST flip Man-Eater Bug (opcode 2) to survive!",
                2, mebStrat.chooseIdleCmd(mebPrompt) & 0xFFFF);

        // 2) Exact T2 M2 replay: AI controls 1600/1500 beater, opponent controls lone face-up DEF Aqua Madoor (1200/2000)
        //    in Main Phase 2 -> MUST NOT 2-for-1 self-nuke with Dark Hole!
        RpgAiDuelState dh = new RpgAiDuelState(catalog, tributeRule, "2000-05-30");
        dh.myProtocolPlayer = 1;
        dh.turnPlayer = 0;
        dh.turnCount = 2;
        dh.phase = RpgAiDuelState.PHASE_MAIN2;
        dh.lp[0] = 6600;
        dh.lp[1] = 8000;
        placeMonster(dh, 0, 2, DARK_ASSAILANT_LIKE, RpgAiDuelState.POS_FACEUP_ATTACK, 1600, 1500);
        placeMonster(dh, 1, 2, AQUA_MADOOR, RpgAiDuelState.POS_FACEUP_DEFENSE, 1200, 2000);
        addHandCard(dh, RpgAiCardKnowledge.DARK_HOLE);
        RpgAiStrategy dhStrat = new RpgAiStrategy(dh, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt dhPrompt = new RpgAiStrategy.IdleCmdPrompt();
        dhPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.DARK_HOLE, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        dhPrompt.canBattle = false;
        dhPrompt.canEnd = true;
        assertEquals("In Main Phase 2 vs lone passive 1200/2000 DEF Aqua Madoor, MUST NOT self-nuke own 1600 beater with Dark Hole (End = 7)!",
                7, dhStrat.chooseIdleCmd(dhPrompt) & 0xFFFF);

        // 3) Active opponent Tornado Wall + Umi:
        //    - Skip 0-damage empty-board direct attacks (End Phase = 7, not Battle Phase = 6)
        //    - Skip Monster Reborn & Raigeki & vanilla/bluff over-extension when already controlling >=2 strong monsters
        //    - Skip Snatch Steal against a weaker face-up monster we can already beat in battle
        RpgAiDuelState tw = new RpgAiDuelState(catalog, tributeRule, "2000-05-30");
        tw.myProtocolPlayer = 1;
        tw.turnPlayer = 0;
        tw.turnCount = 22;
        tw.phase = RpgAiDuelState.PHASE_MAIN1;
        tw.lp[0] = 1600;
        tw.lp[1] = 17000;
        // Opponent has face-up Umi (field slot 5) + face-up Tornado Wall (slot 2)
        RpgAiDuelState.CardSlot oppUmi = new RpgAiDuelState.CardSlot();
        oppUmi.code = RpgAiCardKnowledge.UMI;
        oppUmi.controller = 1;
        oppUmi.location = RpgAiDuelState.LOC_SZONE;
        oppUmi.sequence = 5;
        oppUmi.position = RpgAiDuelState.POS_FACEUP_ATTACK;
        oppUmi.type = RpgAiDuelState.TYPE_SPELL;
        tw.szone[1][5] = oppUmi;
        RpgAiDuelState.CardSlot oppTw = new RpgAiDuelState.CardSlot();
        oppTw.code = RpgAiCardKnowledge.TORNADO_WALL;
        oppTw.controller = 1;
        oppTw.location = RpgAiDuelState.LOC_SZONE;
        oppTw.sequence = 2;
        oppTw.position = RpgAiDuelState.POS_FACEUP_ATTACK;
        oppTw.type = RpgAiDuelState.TYPE_TRAP;
        tw.szone[1][2] = oppTw;
        placeMonster(tw, 0, 1, RpgAiCardKnowledge.SUMMONED_SKULL, RpgAiDuelState.POS_FACEUP_ATTACK, 2500, 1200);
        placeMonster(tw, 0, 2, CURSE_OF_DRAGON, RpgAiDuelState.POS_FACEUP_ATTACK, 2000, 1500);
        addGraveCard(tw, 0, RpgAiCardKnowledge.SUMMONED_SKULL);
        addHandCard(tw, RpgAiCardKnowledge.MONSTER_REBORN);
        addHandCard(tw, RpgAiCardKnowledge.MYSTICAL_MOON);
        addHandCard(tw, NEO_THE_MAGIC_SWORDSMAN);
        RpgAiStrategy twStrat = new RpgAiStrategy(tw, null, "GOOD_STUFF");
        assertTrue("hasOpponentActiveTornadoWall() MUST detect face-up Tornado Wall + Umi!",
                twStrat.hasOpponentActiveTornadoWall());

        RpgAiStrategy.IdleCmdPrompt twEmptyPrompt = new RpgAiStrategy.IdleCmdPrompt();
        twEmptyPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.MONSTER_REBORN, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        twEmptyPrompt.ssetable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.MYSTICAL_MOON, 1, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        twEmptyPrompt.summonable.add(new RpgAiStrategy.CmdEntry(
                NEO_THE_MAGIC_SWORDSMAN, 1, 0, RpgAiDuelState.LOC_HAND, 2, 0, 0, 0));
        twEmptyPrompt.canBattle = true;
        twEmptyPrompt.canEnd = true;
        assertEquals("Under active Tornado Wall with 2 strong monsters vs empty board, MUST hold Reborn/Neo/bluff and skip 0-dmg BP (End = 7)!",
                7, twStrat.chooseIdleCmd(twEmptyPrompt) & 0xFFFF);

        // Even if already in Battle Phase against an empty board under Tornado Wall, skip direct attack -> End (3)!
        RpgAiStrategy.BattleCmdPrompt twBp = new RpgAiStrategy.BattleCmdPrompt();
        twBp.attackable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.SUMMONED_SKULL, 1, 0, RpgAiDuelState.LOC_MZONE, 1, 1, 0, 0));
        twBp.canMain2 = false;
        twBp.canEnd = true;
        assertEquals("In Battle Phase vs empty board under active Tornado Wall, MUST skip 0-dmg direct attack (End = 3)!",
                3, twStrat.chooseBattleCmd(twBp));

        // Against opponent's weaker Rainbow Fish (2000 ATK) under Tornado Wall when we already control 2500 Summoned Skull:
        // MUST NOT fire Snatch Steal (would feed +1000 LP/turn for 0 damage) — enter Battle Phase (6) to destroy it instead!
        placeMonster(tw, 1, 2, RAINBOW_FISH, RpgAiDuelState.POS_FACEUP_ATTACK, 2000, 800);
        RpgAiStrategy.IdleCmdPrompt twSnatchPrompt = new RpgAiStrategy.IdleCmdPrompt();
        twSnatchPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.SNATCH_STEAL, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        twSnatchPrompt.canBattle = true;
        twSnatchPrompt.canEnd = true;
        assertEquals("Under Tornado Wall when Summoned Skull (2500) beats Rainbow Fish (2000), MUST hold Snatch Steal and enter BP (6)!",
                6, twStrat.chooseIdleCmd(twSnatchPrompt) & 0xFFFF);

        // Against opponent's lone face-down monster under Tornado Wall with 2 strong beaters: MUST hold Raigeki and enter BP (6)!
        placeMonster(tw, 1, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 400);
        RpgAiStrategy.IdleCmdPrompt twRaigekiPrompt = new RpgAiStrategy.IdleCmdPrompt();
        twRaigekiPrompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.RAIGEKI, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        twRaigekiPrompt.canBattle = true;
        twRaigekiPrompt.canEnd = true;
        assertEquals("Under Tornado Wall vs lone Set monster with 2 strong beaters, MUST conserve Raigeki and enter BP (6)!",
                6, twStrat.chooseIdleCmd(twRaigekiPrompt) & 0xFFFF);

        // 4) MST targeting under Tornado Wall: MUST snipe face-up Tornado Wall (idx 1) ahead of blind Set backrow (idx 0)!
        RpgAiDuelState.CardSlot oppSetSt = new RpgAiDuelState.CardSlot();
        oppSetSt.code = 0;
        oppSetSt.controller = 1;
        oppSetSt.location = RpgAiDuelState.LOC_SZONE;
        oppSetSt.sequence = 0;
        oppSetSt.position = RpgAiDuelState.POS_FACEDOWN_ATTACK;
        tw.szone[1][0] = oppSetSt;
        tw.lastActivatingCode = RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON;
        ByteBuffer mstSel = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        mstSel.put((byte) 1).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 2);
        mstSel.putInt(0).put((byte) 0).put((byte) RpgAiDuelState.LOC_SZONE).put((byte) 0).put((byte) 0);
        mstSel.putInt(RpgAiCardKnowledge.TORNADO_WALL).put((byte) 0).put((byte) RpgAiDuelState.LOC_SZONE).put((byte) 2).put((byte) 0);
        mstSel.flip();
        byte[] mstResp = twStrat.chooseSelectCard(mstSel);
        assertEquals("MST MUST snipe face-up Tornado Wall (idx 1) ahead of random Set backrow (idx 0)!",
                1, mstResp[1] & 0xFF);

        // 5) Magician of Faith recovery under Tornado Wall: MUST recover Harpie's Feather Duster (idx 1) over Pot of Greed (idx 0)!
        tw.lastActivatingCode = RpgAiCardKnowledge.MAGICIAN_OF_FAITH;
        ByteBuffer mofSel = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        mofSel.put((byte) 1).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 2);
        mofSel.putInt(RpgAiCardKnowledge.POT_OF_GREED).put((byte) 1).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 0).put((byte) 0);
        mofSel.putInt(RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER).put((byte) 1).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 1).put((byte) 0);
        mofSel.flip();
        byte[] mofResp = twStrat.chooseSelectCard(mofSel);
        assertEquals("Under active Tornado Wall, Magician of Faith MUST recover Harpie's Feather Duster (idx 1) over Pot of Greed (idx 0)!",
                1, mofResp[1] & 0xFF);
    }

    @Test
    public void keithDuelLogContextualRecoveryPositionRebornAndRepositionGuards() {
        final int BUGROTH_LIKE_1800 = 69140098; // 1900/900 or set explicit 1800/1600 stats on slot

        // 1) Exact T11 replay: Opponent has 0 cards in hand + 1 Set Witch; AI holds Delinquent Duo + Raigeki;
        //    GY has {Delinquent Duo (0), Snatch Steal (1), Monster Reborn (2)} + 1800 beater in GY.
        //    Magician of Faith MUST recover Monster Reborn (idx 2), NOT dead Duo or unplayable Snatch Steal!
        RpgAiDuelState t11 = new RpgAiDuelState(catalog, tributeRule, "2000-05-30");
        t11.myProtocolPlayer = 0;
        t11.turnPlayer = 0;
        t11.turnCount = 11;
        t11.phase = RpgAiDuelState.PHASE_MAIN1;
        t11.lp[0] = 2100;
        t11.lp[1] = 4200;
        // opp hand is EMPTY (0 cards!) and opp only has 1 face-down monster
        placeMonster(t11, 0, 1, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEUP_ATTACK, 300, 400);
        placeMonster(t11, 1, 2, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1100, 1200);
        addHandCard(t11, RpgAiCardKnowledge.DELINQUENT_DUO);
        addHandCard(t11, RpgAiCardKnowledge.RAIGEKI);
        addGraveCard(t11, 0, BUGROTH_LIKE_1800);
        t11.lastActivatingCode = RpgAiCardKnowledge.MAGICIAN_OF_FAITH;
        RpgAiStrategy t11Strat = new RpgAiStrategy(t11, null, "KEITH_MACHINE_COIN");
        ByteBuffer t11Sel = ByteBuffer.allocate(5 + 3 * 8).order(ByteOrder.LITTLE_ENDIAN);
        t11Sel.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 3);
        t11Sel.putInt(RpgAiCardKnowledge.DELINQUENT_DUO).put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 0).put((byte) 0);
        t11Sel.putInt(RpgAiCardKnowledge.SNATCH_STEAL).put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 1).put((byte) 0);
        t11Sel.putInt(RpgAiCardKnowledge.MONSTER_REBORN).put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) 2).put((byte) 0);
        t11Sel.flip();
        byte[] t11Resp = t11Strat.chooseSelectCard(t11Sel);
        assertEquals("Against 0-card opp hand & only Set monster, Magician of Faith MUST recover Monster Reborn (idx 2)!",
                2, t11Resp[1] & 0xFF);

        // 2) Exact T3 replay (Magician of Faith exposure guard): Opponent controls face-up Dark Elf (2000 ATK),
        //    1 card in hand, 0 backrow; AI GY only has Delinquent Duo + MST -> keep MoF Set in DEF (End = 7)!
        RpgAiDuelState t3 = new RpgAiDuelState(catalog, tributeRule, "2000-05-30");
        t3.myProtocolPlayer = 0;
        t3.turnPlayer = 0;
        t3.turnCount = 3;
        t3.phase = RpgAiDuelState.PHASE_MAIN1;
        t3.lp[0] = 7000;
        t3.lp[1] = 7000;
        t3.hand[1].add(new RpgAiDuelState.CardSlot()); // 1 card in opp hand
        placeMonster(t3, 0, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 400);
        placeMonster(t3, 1, 2, RpgAiCardKnowledge.DARK_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 2000, 800);
        addGraveCard(t3, 0, RpgAiCardKnowledge.DELINQUENT_DUO);
        addGraveCard(t3, 0, RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON);
        addGraveCard(t3, 0, 58314394); // Ground Attacker Bugroth (1500/1000) or 1800/1600 monster
        // Ensure GY monster is strictly weaker than 2000 Dark Elf in both ATK and DEF
        t3.grave[0].get(t3.grave[0].size() - 1).atk = 1800;
        t3.grave[0].get(t3.grave[0].size() - 1).def = 1600;
        RpgAiStrategy t3Strat = new RpgAiStrategy(t3, null, "KEITH_MACHINE_COIN");
        RpgAiStrategy.IdleCmdPrompt t3Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t3Prompt.reposable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.MAGICIAN_OF_FAITH, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        t3Prompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.MONSTER_REBORN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t3Prompt.canBattle = true;
        t3Prompt.canEnd = true;
        assertEquals("Against 2000 Dark Elf with only Duo/MST in GY and 1800/1600 in GY, MUST hold both MoF flip and Monster Reborn (End = 7)!",
                7, t3Strat.chooseIdleCmd(t3Prompt) & 0xFFFF);

        // 3) Exact T3 choosePosition: Special Summoning an 1800/1600 monster (ATK < 2000 Dark Elf) MUST pick POS_FACEUP_DEFENSE!
        ByteBuffer posBuf = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN);
        posBuf.put((byte) 0)
                .putInt(BUGROTH_LIKE_1800) // 1900 < 2000 Dark Elf
                .put((byte) (RpgAiDuelState.POS_FACEUP_ATTACK | RpgAiDuelState.POS_FACEUP_DEFENSE));
        posBuf.flip();
        assertEquals("Special Summoning 1900 beater into opponent's 2000 ATK Dark Elf MUST choose POS_FACEUP_DEFENSE!",
                RpgAiDuelState.POS_FACEUP_DEFENSE, t3Strat.choosePosition(posBuf));

        // 4) Exact T7 replay (redundant DEF->ATK under 2000 Dark Elf):
        //    Opp has Dark Elf (2000 ATK) + 1 face-down MoF; AI already controls 1 face-up ATK 1800 + 1 face-up DEF 1800/1600.
        //    AI MUST NOT flip the 2nd 1800 from DEF to ATK (should enter BP = 6 directly)!
        RpgAiDuelState t7 = new RpgAiDuelState(catalog, tributeRule, "2000-05-30");
        t7.myProtocolPlayer = 0;
        t7.turnPlayer = 0;
        t7.turnCount = 7;
        t7.phase = RpgAiDuelState.PHASE_MAIN1;
        t7.lp[0] = 4300;
        t7.lp[1] = 6000;
        placeMonster(t7, 0, 2, BUGROTH_LIKE_1800, RpgAiDuelState.POS_FACEUP_ATTACK, 1800, 1600);
        placeMonster(t7, 0, 1, BUGROTH_LIKE_1800, RpgAiDuelState.POS_FACEUP_DEFENSE, 1800, 1600);
        placeMonster(t7, 1, 2, RpgAiCardKnowledge.DARK_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 2000, 800);
        placeMonster(t7, 1, 1, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 400);
        RpgAiStrategy t7Strat = new RpgAiStrategy(t7, null, "KEITH_MACHINE_COIN");
        RpgAiStrategy.IdleCmdPrompt t7Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t7Prompt.reposable.add(new RpgAiStrategy.CmdEntry(
                BUGROTH_LIKE_1800, 0, 0, RpgAiDuelState.LOC_MZONE, 1, 0, 0, 0));
        t7Prompt.canBattle = true;
        t7Prompt.canEnd = true;
        assertEquals("With 1st 1800 ATK already covering opp's lone Set monster under 2000 Dark Elf, MUST keep 2nd 1800 in DEF and enter BP (6)!",
                6, t7Strat.chooseIdleCmd(t7Prompt) & 0xFFFF);
    }

    private void placeFaceUpSzone(RpgAiDuelState state, int localPlayer, int seq, int code) {
        RpgAiDuelState.CardSlot slot = new RpgAiDuelState.CardSlot();
        slot.code = code;
        slot.controller = localPlayer;
        slot.location = RpgAiDuelState.LOC_SZONE;
        slot.sequence = seq;
        slot.position = RpgAiDuelState.POS_FACEUP;
        state.szone[localPlayer][seq] = slot;
    }

    @Test
    public void millCounterplayGravekeepersServantAndBackrowDisciplineFromLog() {
        final int RED_EYES = 74677422;
        final int AXE_RAIDER = 48305365;

        // 1) Exact T4 replay: Opponent controls Messenger of Peace + Needle Worm (750 ATK).
        //    AI has Red-Eyes (2400) in GY and Monster Reborn in hand -> MUST conserve Monster Reborn (End = 7)
        //    instead of reviving a paralyzed 2400 beatstick under Messenger of Peace!
        RpgAiDuelState t4 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t4.myProtocolPlayer = 0;
        t4.turnPlayer = 0;
        t4.turnCount = 4;
        t4.phase = RpgAiDuelState.PHASE_MAIN1;
        t4.lp[0] = 8000;
        t4.lp[1] = 8000;
        placeMonster(t4, 0, 2, RpgAiCardKnowledge.SINISTER_SERPENT, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 250);
        placeMonster(t4, 1, 2, RpgAiCardKnowledge.NEEDLE_WORM, RpgAiDuelState.POS_FACEUP_ATTACK, 750, 600);
        placeFaceUpSzone(t4, 1, 2, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        addGraveCard(t4, 0, RED_EYES);
        t4.grave[0].get(0).atk = 2400;
        t4.grave[0].get(0).def = 2000;
        RpgAiStrategy t4Strat = new RpgAiStrategy(t4, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt t4Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t4Prompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.MONSTER_REBORN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t4Prompt.canBattle = true;
        t4Prompt.canEnd = true;
        assertEquals("Under Messenger of Peace with only 750 ATK Needle Worm on opp board, MUST hold Monster Reborn (End = 7)!",
                7, t4Strat.chooseIdleCmd(t4Prompt) & 0xFFFF);

        // 2) Exact T6 replay: AI already has 1 Widespread Ruin Set -> MUST NOT set a 2nd duplicate Widespread Ruin!
        //    And when AI already has 2 attack-reactive traps (Widespread Ruin + Kunai) + 1 other S/T (freeSzone=2),
        //    MUST NOT clog the 4th S/T zone with a 3rd attack-reactive trap (Mirror Force) vs passive board!
        RpgAiDuelState t6 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t6.myProtocolPlayer = 0;
        t6.turnPlayer = 0;
        t6.turnCount = 6;
        t6.phase = RpgAiDuelState.PHASE_MAIN1;
        placeSetBackrow(t6, 0, 1, RpgAiCardKnowledge.WIDESPREAD_RUIN);
        addHandCard(t6, RpgAiCardKnowledge.WIDESPREAD_RUIN);
        addHandCard(t6, RpgAiCardKnowledge.SNATCH_STEAL);
        RpgAiStrategy t6Strat = new RpgAiStrategy(t6, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt t6Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t6Prompt.ssetable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.WIDESPREAD_RUIN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t6Prompt.canBattle = false;
        t6Prompt.canEnd = true;
        assertEquals("MUST NOT set a 2nd duplicate Widespread Ruin alongside an existing copy (End = 7)!",
                7, t6Strat.chooseIdleCmd(t6Prompt) & 0xFFFF);

        placeSetBackrow(t6, 0, 2, RpgAiCardKnowledge.KUNAI_WITH_CHAIN);
        placeFaceUpSzone(t6, 0, 3, RpgAiCardKnowledge.SNATCH_STEAL); // freeSzone = 2, attackTraps = 2
        RpgAiStrategy.IdleCmdPrompt t6Prompt2 = new RpgAiStrategy.IdleCmdPrompt();
        t6Prompt2.ssetable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.MIRROR_FORCE, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t6Prompt2.canBattle = false;
        t6Prompt2.canEnd = true;
        assertEquals("MUST NOT clog 4th S/T zone with a 3rd attack-reactive trap against passive opponent (End = 7)!",
                7, t6Strat.chooseIdleCmd(t6Prompt2) & 0xFFFF);

        // 3) Exact T8 replay: Opponent has 2x Gravekeeper's Servant face-up + Needle Worm in GY; AI deck = 9,
        //    holding playable hand (Axe Raider + Snatch Steal + Monster Reborn + Graceful Charity) ->
        //    MUST hold Graceful Charity instead of self-milling 3 cards toward deck-out!
        RpgAiDuelState t8 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t8.myProtocolPlayer = 0;
        t8.turnPlayer = 0;
        t8.turnCount = 8;
        t8.phase = RpgAiDuelState.PHASE_MAIN1;
        t8.deckCount[0] = 9;
        placeFaceUpSzone(t8, 1, 0, RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT);
        placeFaceUpSzone(t8, 1, 3, RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT);
        addGraveCard(t8, 1, RpgAiCardKnowledge.NEEDLE_WORM);
        addHandCard(t8, RpgAiCardKnowledge.GRACEFUL_CHARITY);
        addHandCard(t8, AXE_RAIDER);
        addHandCard(t8, RpgAiCardKnowledge.SNATCH_STEAL);
        addHandCard(t8, RpgAiCardKnowledge.MONSTER_REBORN);
        RpgAiStrategy t8Strat = new RpgAiStrategy(t8, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt t8Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t8Prompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.GRACEFUL_CHARITY, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t8Prompt.canBattle = false;
        t8Prompt.canEnd = true;
        assertEquals("Under Mill pressure with 9 cards in deck and playable hand, MUST hold Graceful Charity (End = 7)!",
                7, t8Strat.chooseIdleCmd(t8Prompt) & 0xFFFF);

        // 4) Exact T10 replay: Opponent has 2x Gravekeeper's Servant face-up + Needle Worm in GY + 1 face-down
        //    monster, LP 6250; AI has Red-Eyes (2400 ATK) and ONLY 3 cards left in deck ->
        //    MUST NOT suicide-attack the face-down monster (would mill 2 -> 1 card + Needle Worm flip = instant deck-out)!
        RpgAiDuelState t10 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t10.myProtocolPlayer = 0;
        t10.turnPlayer = 0;
        t10.turnCount = 10;
        t10.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        t10.lp[0] = 8000;
        t10.lp[1] = 6250;
        t10.deckCount[0] = 3;
        placeMonster(t10, 0, 4, RED_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 2400, 2000);
        placeMonster(t10, 1, 2, RpgAiCardKnowledge.NEEDLE_WORM, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 750, 600);
        placeFaceUpSzone(t10, 1, 0, RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT);
        placeFaceUpSzone(t10, 1, 3, RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT);
        addGraveCard(t10, 1, RpgAiCardKnowledge.NEEDLE_WORM);
        RpgAiStrategy t10Strat = new RpgAiStrategy(t10, null, "GOOD_STUFF");
        RpgAiStrategy.BattleCmdPrompt t10Bp = new RpgAiStrategy.BattleCmdPrompt();
        t10Bp.attackable.add(new RpgAiStrategy.CmdEntry(RED_EYES, 0, 0, RpgAiDuelState.LOC_MZONE, 4, 0, 0, 0));
        t10Bp.canMain2 = false;
        t10Bp.canEnd = true;
        assertEquals("At 3 deck cards under 2x Gravekeeper's Servant vs non-lethal face-down monster, MUST NOT attack (End BP = 3)!",
                3, t10Strat.chooseBattleCmd(t10Bp));

        // Control: Direct lethal attack (opp empty board, LP 2000 <= Red-Eyes 2400) MUST still attack and win even at deck = 2!
        t10.mzone[1][2] = null;
        t10.lp[1] = 2000;
        t10.deckCount[0] = 2;
        assertEquals("Immediate direct lethal MUST still attack even when deck <= Gravekeeper's Servant count!",
                1, t10Strat.chooseBattleCmd(t10Bp) & 0xFFFF);

        // 5) MST chain response MUST immediately respond to opponent's Gravekeeper's Servant activation!
        RpgAiDuelState mstState = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        mstState.myProtocolPlayer = 0;
        mstState.turnPlayer = 1;
        mstState.phase = RpgAiDuelState.PHASE_MAIN1;
        placeSetBackrow(mstState, 0, 0, RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON);
        placeFaceUpSzone(mstState, 1, 1, RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT);
        mstState.currentChain.add(new RpgAiDuelState.ChainLink(
                RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT, 1, RpgAiDuelState.LOC_SZONE, 1, 0));
        RpgAiStrategy mstStrat = new RpgAiStrategy(mstState, null, "GOOD_STUFF");
        assertEquals("Set MST SHOULD chain immediately to opponent's Gravekeeper's Servant activation (0)!",
                0, mstStrat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON)));
    }

    @Test
    public void millMirrorSwordsMorphingJarAndSpearCretinGuardsFromLog() {
        // 1) Exact T3 replay: Opponent has Messenger of Peace + ONLY 1 face-down monster (Needle Worm), 0 face-up ATK.
        //    AI (MILL_MORPHING) has 2 monsters + Widespread Ruin Set + 8000 LP ->
        //    MUST NOT fire Swords of Revealing Light to free-flip opponent's face-down Needle Worm!
        RpgAiDuelState t3 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t3.myProtocolPlayer = 0;
        t3.turnPlayer = 0;
        t3.turnCount = 3;
        t3.phase = RpgAiDuelState.PHASE_MAIN1;
        t3.lp[0] = 8000;
        t3.lp[1] = 8000;
        placeMonster(t3, 0, 2, RpgAiCardKnowledge.NEEDLE_WORM, RpgAiDuelState.POS_FACEUP_ATTACK, 750, 600);
        placeMonster(t3, 0, 1, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 400);
        placeSetBackrow(t3, 0, 2, RpgAiCardKnowledge.WIDESPREAD_RUIN);
        placeMonster(t3, 1, 2, RpgAiCardKnowledge.NEEDLE_WORM, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 750, 600);
        placeFaceUpSzone(t3, 1, 2, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        addHandCard(t3, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT);
        RpgAiStrategy t3Strat = new RpgAiStrategy(t3, null, "MILL_MORPHING");
        RpgAiStrategy.IdleCmdPrompt t3Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t3Prompt.activatable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t3Prompt.canBattle = false;
        t3Prompt.canEnd = true;
        assertEquals("With 0 face-up opp ATK and only a Set monster, MUST NOT fire Swords of Revealing Light (End = 7)!",
                7, t3Strat.chooseIdleCmd(t3Prompt) & 0xFFFF);

        // 2) Exact T9 replay (Morphing Jar losing mill race): AI deck = 8, opp deck = 15, holding Needle Worm.
        //    AI MUST NOT flip Morphing Jar (would drop to 3 cards vs opp's 10 and discard Needle Worm)!
        RpgAiDuelState t9Jar = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t9Jar.myProtocolPlayer = 0;
        t9Jar.turnPlayer = 0;
        t9Jar.turnCount = 9;
        t9Jar.phase = RpgAiDuelState.PHASE_MAIN1;
        t9Jar.deckCount[0] = 8;
        t9Jar.deckCount[1] = 15;
        placeMonster(t9Jar, 0, 0, RpgAiCardKnowledge.MORPHING_JAR, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 700, 600);
        addHandCard(t9Jar, RpgAiCardKnowledge.NEEDLE_WORM);
        addHandCard(t9Jar, RpgAiCardKnowledge.CYBER_JAR);
        addHandCard(t9Jar, RpgAiCardKnowledge.PENGUIN_SOLDIER);
        addHandCard(t9Jar, RpgAiCardKnowledge.SINISTER_SERPENT);
        t9Jar.hand[1].add(new RpgAiDuelState.CardSlot());
        t9Jar.hand[1].add(new RpgAiDuelState.CardSlot());
        t9Jar.hand[1].add(new RpgAiDuelState.CardSlot());
        RpgAiStrategy t9JarStrat = new RpgAiStrategy(t9Jar, null, "MILL_MORPHING");
        RpgAiStrategy.IdleCmdPrompt t9JarPrompt = new RpgAiStrategy.IdleCmdPrompt();
        t9JarPrompt.reposable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.MORPHING_JAR, 0, 0, RpgAiDuelState.LOC_MZONE, 0, 0, 0, 0));
        t9JarPrompt.canBattle = false;
        t9JarPrompt.canEnd = true;
        assertEquals("When losing deck race 8 vs 15, MUST NOT flip Morphing Jar to accelerate self-deck-out (End = 7)!",
                7, t9JarStrat.chooseIdleCmd(t9JarPrompt) & 0xFFFF);

        // Control: When AI deck = 7 and opp deck = 4 -> flipping Morphing Jar wins IMMEDIATELY (repos = 2)!
        t9Jar.deckCount[0] = 7;
        t9Jar.deckCount[1] = 4;
        assertEquals("When myDeck >= 5 and oppDeck < 5, flipping Morphing Jar wins immediately (repos = 2)!",
                2, t9JarStrat.chooseIdleCmd(t9JarPrompt) & 0xFFFF);

        // 3) Exact T9 Battle replay: AI has 5/5 M-zones full, deck = 3, Morphing Jar (700 ATK) face-up;
        //    Opponent has face-up Spear Cretin (500/500) + Needle Worm in GY + LP 8000 ->
        //    MUST NOT attack Spear Cretin for 200 chip damage and hand opponent a free Needle Worm!
        RpgAiDuelState t9Bp = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t9Bp.myProtocolPlayer = 0;
        t9Bp.turnPlayer = 0;
        t9Bp.turnCount = 9;
        t9Bp.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        t9Bp.lp[0] = 9000;
        t9Bp.lp[1] = 8000;
        t9Bp.deckCount[0] = 3;
        placeMonster(t9Bp, 0, 0, RpgAiCardKnowledge.MORPHING_JAR, RpgAiDuelState.POS_FACEUP_ATTACK, 700, 600);
        placeMonster(t9Bp, 0, 1, RpgAiCardKnowledge.CYBER_JAR, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 900, 900);
        placeMonster(t9Bp, 0, 2, RpgAiCardKnowledge.SANGAN, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1000, 600);
        placeMonster(t9Bp, 0, 3, RpgAiCardKnowledge.SANGAN, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1000, 600);
        placeMonster(t9Bp, 0, 4, RpgAiCardKnowledge.MORPHING_JAR, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 700, 600);
        placeMonster(t9Bp, 1, 2, RpgAiCardKnowledge.SPEAR_CRETIN, RpgAiDuelState.POS_FACEUP_ATTACK, 500, 500);
        addGraveCard(t9Bp, 1, RpgAiCardKnowledge.NEEDLE_WORM);
        RpgAiStrategy t9BpStrat = new RpgAiStrategy(t9Bp, null, "MILL_MORPHING");
        RpgAiStrategy.BattleCmdPrompt bpPrompt = new RpgAiStrategy.BattleCmdPrompt();
        bpPrompt.attackable.add(new RpgAiStrategy.CmdEntry(
                RpgAiCardKnowledge.MORPHING_JAR, 0, 0, RpgAiDuelState.LOC_MZONE, 0, 0, 0, 0));
        bpPrompt.canMain2 = false;
        bpPrompt.canEnd = true;
        assertEquals("With 5/5 full M-zones and Needle Worm in opp GY, MUST NOT kill face-up Spear Cretin for 200 dmg (End BP = 3)!",
                3, t9BpStrat.chooseBattleCmd(bpPrompt));

        // Control: When killing face-up Spear Cretin is immediate lethal (200 dmg >= 200 LP), MUST attack and win!
        t9Bp.lp[1] = 200;
        assertEquals("Immediate lethal attack over face-up Spear Cretin MUST still attack and win (1)!",
                1, t9BpStrat.chooseBattleCmd(bpPrompt) & 0xFFFF);
    }

    @Test
    public void wabokuBattleStopBossFaceDownOrderingAndMultiBlockerMillTests() {
        final int BLUE_EYES = 89631139;
        final int MECHANICALCHASER = 7359741;
        final int LA_JINN = 97590747;
        final int MYSTIC_TOMATO = 83011277;

        // 1) Exact T5 replay: Opponent chained Waboku (和睦的使者) to Blue-Eyes's first attack!
        //    state.oppWabokuActivatedThisTurn == true, Mechanicalchaser & La Jinn can still attack
        //    opponent's face-down Morphing Jar -> MUST exit Battle Phase immediately (Main 2 = 2)
        //    and NEVER free-flip opponent's Morphing Jar for 0 damage & 0 destruction!
        RpgAiDuelState t5 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t5.myProtocolPlayer = 0;
        t5.turnPlayer = 0;
        t5.turnCount = 5;
        t5.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        t5.oppWabokuActivatedThisTurn = true;
        t5.lp[0] = 7000;
        t5.lp[1] = 8000;
        placeMonster(t5, 0, 1, MECHANICALCHASER, RpgAiDuelState.POS_FACEUP_ATTACK, 1850, 800);
        placeMonster(t5, 0, 0, LA_JINN, RpgAiDuelState.POS_FACEUP_ATTACK, 1800, 1000);
        placeMonster(t5, 1, 2, RpgAiCardKnowledge.MORPHING_JAR, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 700, 600);
        RpgAiStrategy t5Strat = new RpgAiStrategy(t5, null, "GOOD_STUFF");
        RpgAiStrategy.BattleCmdPrompt t5Bp = new RpgAiStrategy.BattleCmdPrompt();
        t5Bp.attackable.add(new RpgAiStrategy.CmdEntry(MECHANICALCHASER, 0, 0, RpgAiDuelState.LOC_MZONE, 1, 0, 0, 0));
        t5Bp.attackable.add(new RpgAiStrategy.CmdEntry(LA_JINN, 0, 0, RpgAiDuelState.LOC_MZONE, 0, 0, 0, 1));
        t5Bp.canMain2 = true;
        t5Bp.canEnd = true;
        assertEquals("After opponent activates Waboku mid-BP, MUST stop attacking immediately and move to Main 2 (2)!",
                2, t5Strat.chooseBattleCmd(t5Bp));

        t5Bp.canMain2 = false;
        assertEquals("After opponent activates Waboku mid-BP without Main 2, MUST end BP immediately (3)!",
                3, t5Strat.chooseBattleCmd(t5Bp));

        // 2) Exact T7 replay: AI controls BOTH Blue-Eyes (3000, Lv8 boss) AND La Jinn (1800, Lv4 beater)
        //    vs 1 unknown face-down monster -> MUST probe the face-down with La Jinn (idx 1) FIRST
        //    so Blue-Eyes stays safe for direct attack or avoids Man-Eater Bug / Wall of Illusion!
        RpgAiDuelState t7 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t7.myProtocolPlayer = 0;
        t7.turnPlayer = 0;
        t7.turnCount = 7;
        t7.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        t7.lp[0] = 6000;
        t7.lp[1] = 8000;
        placeMonster(t7, 0, 3, BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        placeMonster(t7, 0, 0, LA_JINN, RpgAiDuelState.POS_FACEUP_ATTACK, 1800, 1000);
        placeMonster(t7, 1, 2, RpgAiCardKnowledge.CYBER_JAR, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 900, 900);
        RpgAiStrategy t7Strat = new RpgAiStrategy(t7, null, "GOOD_STUFF");
        RpgAiStrategy.BattleCmdPrompt t7Bp = new RpgAiStrategy.BattleCmdPrompt();
        t7Bp.attackable.add(new RpgAiStrategy.CmdEntry(BLUE_EYES, 0, 0, RpgAiDuelState.LOC_MZONE, 3, 0, 0, 0));
        t7Bp.attackable.add(new RpgAiStrategy.CmdEntry(LA_JINN, 0, 0, RpgAiDuelState.LOC_MZONE, 0, 0, 0, 1));
        t7Bp.canMain2 = true;
        t7Bp.canEnd = true;
        int t7Resp = t7Strat.chooseBattleCmd(t7Bp);
        assertEquals("Must declare an attack (opcode 1)", 1, t7Resp & 0xFFFF);
        assertEquals("Must probe unknown face-down with Lv4 La Jinn (index 1), NOT Lv8 Blue-Eyes (index 0)!",
                1, t7Resp >>> 16);

        // 3) Exact T13 replay: Opponent has 2x Gravekeeper's Servant + 3 monsters (Needle Worm DEF + 2 FD),
        //    AI has 4 cards left in deck + 2x La Jinn + FD Mystic Tomato -> MUST NOT flip Mystic Tomato to ATK!
        RpgAiDuelState t13 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t13.myProtocolPlayer = 0;
        t13.turnPlayer = 0;
        t13.turnCount = 13;
        t13.phase = RpgAiDuelState.PHASE_MAIN1;
        t13.deckCount[0] = 4;
        placeMonster(t13, 0, 0, LA_JINN, RpgAiDuelState.POS_FACEUP_ATTACK, 1800, 1000);
        placeMonster(t13, 0, 1, LA_JINN, RpgAiDuelState.POS_FACEUP_ATTACK, 1800, 1000);
        placeMonster(t13, 0, 4, MYSTIC_TOMATO, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 1400, 1100);
        placeMonster(t13, 1, 2, RpgAiCardKnowledge.NEEDLE_WORM, RpgAiDuelState.POS_FACEUP_DEFENSE, 750, 600);
        placeMonster(t13, 1, 1, RpgAiCardKnowledge.SPEAR_CRETIN, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 500, 500);
        placeMonster(t13, 1, 3, RpgAiCardKnowledge.CYBER_JAR, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 900, 900);
        placeFaceUpSzone(t13, 1, 1, RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT);
        placeFaceUpSzone(t13, 1, 2, RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT);
        addGraveCard(t13, 1, RpgAiCardKnowledge.NEEDLE_WORM);
        RpgAiStrategy t13Strat = new RpgAiStrategy(t13, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt t13Prompt = new RpgAiStrategy.IdleCmdPrompt();
        t13Prompt.reposable.add(new RpgAiStrategy.CmdEntry(MYSTIC_TOMATO, 0, 0, RpgAiDuelState.LOC_MZONE, 4, 0, 0, 0));
        t13Prompt.canBattle = true;
        t13Prompt.canEnd = true;
        assertEquals("With 4 deck cards, 2x Gravekeeper's Servant, and 3 opp blockers, MUST NOT flip Mystic Tomato or enter BP (End = 7)!",
                7, t13Strat.chooseIdleCmd(t13Prompt) & 0xFFFF);
    }

    @Test
    public void millAiActivatesGravekeepersServantAndSpearCretinRevivesNeedleWormOverSangan() {
        final int BLUE_EYES = 89631139;
        final int MYSTIC_TOMATO = 83011277;

        // 1) Mill AI must activate Gravekeeper's Servant in Main Phase 1 when S/T zones have space
        RpgAiDuelState st = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        st.myProtocolPlayer = 0;
        st.turnPlayer = 0;
        st.turnCount = 1;
        st.phase = RpgAiDuelState.PHASE_MAIN1;
        addHandCard(st, RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT);
        RpgAiStrategy strat = new RpgAiStrategy(st, null, "MILL_MORPHING");
        RpgAiStrategy.IdleCmdPrompt p = new RpgAiStrategy.IdleCmdPrompt();
        p.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT,
                0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p.canEnd = true;
        int resp = strat.chooseIdleCmd(p);
        assertEquals("Mill AI must activate Gravekeeper's Servant (opcode 5)!", 5, resp & 0xFFFF);

        // 2) After Dark Hole's chain ends (onChainEnd increments chainGeneration), Spear Cretin triggers
        //    in a new chain: stale pendingActivatingCode (DARK_HOLE) must NOT hijack Spear Cretin's GY selection,
        //    so Mill AI must revive Needle Worm (idx 1) over Sangan (idx 0) and Mystic Tomato (idx 2)!
        RpgAiDuelState sc = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        sc.myProtocolPlayer = 0;
        sc.turnPlayer = 0;
        sc.turnCount = 13;
        sc.phase = RpgAiDuelState.PHASE_MAIN1;
        addGraveCard(sc, 0, RpgAiCardKnowledge.SANGAN);
        addGraveCard(sc, 0, RpgAiCardKnowledge.NEEDLE_WORM);
        addGraveCard(sc, 0, MYSTIC_TOMATO);
        RpgAiStrategy scStrat = new RpgAiStrategy(sc, null, "MILL_MORPHING");
        // Simulate activating Dark Hole in chain gen 0, then Dark Hole chain ending (gen -> 1)
        RpgAiStrategy.IdleCmdPrompt dhPrompt = new RpgAiStrategy.IdleCmdPrompt();
        dhPrompt.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DARK_HOLE,
                0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        placeMonster(sc, 1, 2, BLUE_EYES, RpgAiDuelState.POS_FACEUP_ATTACK, 3000, 2500);
        dhPrompt.canEnd = true;
        scStrat.chooseIdleCmd(dhPrompt);
        sc.onChainEnd(); // increments chainGeneration -> invalidates stale DARK_HOLE pending code!
        sc.lastActivatingCode = RpgAiCardKnowledge.SPEAR_CRETIN;

        ByteBuffer sel = ByteBuffer.allocate(5 + 3 * 8).order(ByteOrder.LITTLE_ENDIAN);
        sel.put((byte) 0); // player
        sel.put((byte) 0); // cancelable
        sel.put((byte) 1); // min
        sel.put((byte) 1); // max
        sel.put((byte) 3); // count
        int[] codes = new int[] { RpgAiCardKnowledge.SANGAN, RpgAiCardKnowledge.NEEDLE_WORM, MYSTIC_TOMATO };
        for (int i = 0; i < codes.length; i++) {
            sel.putInt(codes[i]);
            sel.put((byte) 0);
            sel.put((byte) RpgAiDuelState.LOC_GRAVE);
            sel.put((byte) i);
            sel.put((byte) 0);
        }
        sel.flip();
        byte[] chosen = scStrat.chooseSelectCard(sel);
        assertEquals(1, chosen[0] & 0xFF);
        assertEquals("Spear Cretin in Mill deck must revive Needle Worm (index 1) over Sangan/Tomato!",
                1, chosen[1] & 0xFF);
    }

    @Test
    public void millMirrorHoldsDrawSpellsRecoversNonDrawAndRecyclesOwnNeedleWormWithPenguinSoldier() {
        RpgAiDuelState st = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        st.myProtocolPlayer = 0;
        st.turnPlayer = 0;
        st.turnCount = 7;
        st.phase = RpgAiDuelState.PHASE_MAIN1;
        st.deckCount[0] = 27;
        st.deckCount[1] = 30;
        st.oppRevealedMillEngine = true;
        addHandCard(st, RpgAiCardKnowledge.POT_OF_GREED);
        addHandCard(st, RpgAiCardKnowledge.GRACEFUL_CHARITY);
        addHandCard(st, RpgAiCardKnowledge.NEEDLE_WORM);
        addHandCard(st, RpgAiCardKnowledge.WABOKU);

        RpgAiStrategy strat = new RpgAiStrategy(st, null, "MILL_MORPHING");
        RpgAiStrategy.IdleCmdPrompt p = new RpgAiStrategy.IdleCmdPrompt();
        p.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.POT_OF_GREED, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.GRACEFUL_CHARITY, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        p.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.NEEDLE_WORM, 0, 0, RpgAiDuelState.LOC_HAND, 2, 0, 0, 0));
        p.canEnd = true;
        int resp = strat.chooseIdleCmd(p);
        assertEquals("In a Mill Mirror behind on deck count, AI must NOT fire Pot/Graceful; should Set Needle Worm (opcode 3)!",
                3, resp & 0xFFFF);

        // Magician of Faith recovery in Mill Mirror: pick Dark Hole (idx 1) over Pot of Greed (idx 0) and Swords (idx 2)
        st.lastActivatingCode = RpgAiCardKnowledge.MAGICIAN_OF_FAITH;
        ByteBuffer mof = ByteBuffer.allocate(5 + 3 * 8).order(ByteOrder.LITTLE_ENDIAN);
        mof.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 3);
        int[] spells = new int[] {
                RpgAiCardKnowledge.POT_OF_GREED,
                RpgAiCardKnowledge.DARK_HOLE,
                RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT
        };
        for (int i = 0; i < spells.length; i++) {
            mof.putInt(spells[i]).put((byte) 0).put((byte) RpgAiDuelState.LOC_GRAVE).put((byte) i).put((byte) 0);
        }
        mof.flip();
        byte[] mofChosen = strat.chooseSelectCard(mof);
        assertEquals("Magician of Faith in Mill Mirror must recover Dark Hole (index 1) over Pot of Greed/Swords!",
                1, mofChosen[1] & 0xFF);

        // Penguin Soldier in Mill deck: activates even with 0 opp monsters to bounce own face-up Needle Worm,
        // and skips bouncing opponent's face-up spent Needle Worm!
        placeMonster(st, 0, 2, RpgAiCardKnowledge.NEEDLE_WORM, RpgAiDuelState.POS_FACEUP_ATTACK, 750, 600);
        ByteBuffer yn = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN);
        yn.put((byte) 0).putInt(RpgAiCardKnowledge.PENGUIN_SOLDIER).putLong(0);
        yn.flip();
        assertEquals("Penguin Soldier must activate in Mill deck to recycle own face-up Needle Worm!",
                1, strat.chooseEffectYn(yn));

        placeMonster(st, 1, 2, RpgAiCardKnowledge.NEEDLE_WORM, RpgAiDuelState.POS_FACEUP_ATTACK, 750, 600);
        ByteBuffer bounce = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        bounce.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 2).put((byte) 2);
        // idx 0: own face-up Needle Worm; idx 1: opp face-up spent Needle Worm
        bounce.putInt(RpgAiCardKnowledge.NEEDLE_WORM).put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0);
        bounce.putInt(RpgAiCardKnowledge.NEEDLE_WORM).put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0);
        bounce.flip();
        byte[] bounceChosen = strat.chooseSelectCard(bounce);
        assertEquals("Should only bounce own Needle Worm (1 target), NOT recycle opponent's spent Needle Worm!",
                1, bounceChosen[0] & 0xFF);
        assertEquals("Chosen bounce target must be own face-up Needle Worm (index 0)!",
                0, bounceChosen[1] & 0xFF);
    }

    @Test
    public void antiMillAiPressuresUnderMessengerHoldsMstAndSkipsBlankCcv() {
        final int BLUE_EYES = 89631139;
        final int MYSTIC_TOMATO = 83011277;

        // 1) Under opponent's face-up Messenger of Peace, Beatdown must NOT tribute 2x Mystic Tomato
        //    for a paralyzed Blue-Eyes (3000), and Witch (1100) must attack Mill's face-down monster!
        RpgAiDuelState st = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        st.myProtocolPlayer = 0;
        st.turnPlayer = 0;
        st.turnCount = 4;
        st.phase = RpgAiDuelState.PHASE_MAIN1;
        st.oppRevealedMillEngine = true;
        placeFaceUpSzone(st, 1, 2, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        placeMonster(st, 0, 1, MYSTIC_TOMATO, RpgAiDuelState.POS_FACEUP_ATTACK, 1400, 1100);
        placeMonster(st, 0, 2, MYSTIC_TOMATO, RpgAiDuelState.POS_FACEUP_ATTACK, 1400, 1100);
        placeMonster(st, 1, 2, RpgAiCardKnowledge.NEEDLE_WORM, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 750, 600);
        addHandCard(st, BLUE_EYES);
        addHandCard(st, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST);

        RpgAiStrategy strat = new RpgAiStrategy(st, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt p = new RpgAiStrategy.IdleCmdPrompt();
        p.summonable.add(new RpgAiStrategy.CmdEntry(BLUE_EYES, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        p.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        p.canBattle = true;
        p.canEnd = true;
        int resp = strat.chooseIdleCmd(p);
        assertEquals("Should Normal Summon (opcode 0)", 0, resp & 0xFFFF);
        assertEquals("Under Messenger of Peace, MUST summon <1500 Witch (idx 1), NOT tribute for paralyzed Blue-Eyes (idx 0)!",
                1, resp >>> 16);

        // Witch (1100) in Battle Phase under Messenger of Peace must attack Mill's face-down monster!
        RpgAiDuelState bpState = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        bpState.myProtocolPlayer = 0;
        bpState.turnPlayer = 0;
        bpState.turnCount = 4;
        bpState.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        placeFaceUpSzone(bpState, 1, 2, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        placeMonster(bpState, 0, 2, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, RpgAiDuelState.POS_FACEUP_ATTACK, 1100, 1200);
        placeMonster(bpState, 1, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 300, 400);
        RpgAiStrategy bpStrat = new RpgAiStrategy(bpState, null, "GOOD_STUFF");
        RpgAiStrategy.BattleCmdPrompt bp = new RpgAiStrategy.BattleCmdPrompt();
        bp.attackable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        bp.canMain2 = true;
        bp.canEnd = true;
        assertEquals("Under Messenger of Peace, Witch (1100) MUST attack opponent's face-down monster (opcode 1)!",
                1, bpStrat.chooseBattleCmd(bp) & 0xFFFF);

        // 2) Against known Mill with ONLY face-down backrow, hold MST instead of blind-sniping Waboku
        RpgAiDuelState mstSt = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        mstSt.myProtocolPlayer = 0;
        mstSt.turnPlayer = 0;
        mstSt.turnCount = 5;
        mstSt.phase = RpgAiDuelState.PHASE_MAIN1;
        mstSt.oppRevealedMillEngine = true;
        placeSetBackrow(mstSt, 1, 2, RpgAiCardKnowledge.WABOKU);
        addHandCard(mstSt, RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON);
        RpgAiStrategy mstStrat = new RpgAiStrategy(mstSt, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt mstP = new RpgAiStrategy.IdleCmdPrompt();
        mstP.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        mstP.canEnd = true;
        assertEquals("Must hold MST in M1 against known Mill with only face-down backrow (End = 7)!",
                7, mstStrat.chooseIdleCmd(mstP) & 0xFFFF);

        // 3) Against known Mill with 0 seen >=1500 ATK monsters, skip blank Crush Card Virus!
        RpgAiDuelState ccvSt = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        ccvSt.myProtocolPlayer = 0;
        ccvSt.turnPlayer = 0;
        ccvSt.turnCount = 6;
        ccvSt.phase = RpgAiDuelState.PHASE_MAIN1;
        ccvSt.oppRevealedMillEngine = true;
        placeMonster(ccvSt, 0, 2, RpgAiCardKnowledge.SANGAN, RpgAiDuelState.POS_FACEUP_ATTACK, 1000, 600);
        addGraveCard(ccvSt, 1, RpgAiCardKnowledge.NEEDLE_WORM);
        RpgAiStrategy ccvStrat = new RpgAiStrategy(ccvSt, null, "DARK_VIRUS");
        assertEquals("Must skip blank Crush Card Virus against 0-high-ATK Mill deck!",
                -1, ccvStrat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.CRUSH_CARD_VIRUS)));
    }

    @Test
    public void wabokuDoesNotStackOnWidespreadRuinOrFireOnGhostAttackerOrSpentFlip() {
        final int LA_JINN = 97590747;
        RpgAiDuelState st = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        st.myProtocolPlayer = 1;
        st.turnPlayer = 1;
        st.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        st.lp[0] = 7500;
        placeMonster(st, 1, 2, LA_JINN, RpgAiDuelState.POS_FACEUP_ATTACK, 1800, 1000);
        st.lastAttackerLocalCtrl = 1;
        st.lastAttackerSeq = 2;

        RpgAiStrategy strat = new RpgAiStrategy(st, null, "MILL_MORPHING");

        // 1) Never stack Waboku on top of our own Widespread Ruin
        st.currentChain.clear();
        st.currentChain.add(new RpgAiDuelState.ChainLink(RpgAiCardKnowledge.WIDESPREAD_RUIN, 0, RpgAiDuelState.LOC_SZONE, 0, 0));
        assertEquals("Waboku must NOT stack on top of Widespread Ruin!",
                -1, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.WABOKU)));

        // 2) After Mirror Force destroys the attacker (MSG_MOVE removes it from MZONE), Waboku must NOT fire!
        st.currentChain.clear();
        ByteBuffer mv = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
        mv.putInt(LA_JINN);
        mv.put((byte) 0); // proto 0 -> opponent (since myProtocolPlayer == 1)
        mv.put((byte) RpgAiDuelState.LOC_MZONE);
        mv.put((byte) 2);
        mv.put((byte) RpgAiDuelState.POS_FACEUP_ATTACK);
        mv.put((byte) 0);
        mv.put((byte) RpgAiDuelState.LOC_GRAVE);
        mv.put((byte) 0);
        mv.put((byte) RpgAiDuelState.POS_FACEUP);
        mv.putInt(0);
        mv.flip();
        st.onMove(mv);
        assertEquals("After attacker is destroyed by Mirror Force, Waboku must NOT fire on ghost attacker!",
                -1, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.WABOKU)));

        // 3) Do not waste Waboku saving a face-up spent Magician of Faith (300 ATK) from a 750 ATK chip attack at 7500 LP
        placeMonster(st, 1, 1, RpgAiCardKnowledge.PENGUIN_SOLDIER, RpgAiDuelState.POS_FACEUP_ATTACK, 750, 500);
        placeMonster(st, 0, 2, RpgAiCardKnowledge.MAGICIAN_OF_FAITH, RpgAiDuelState.POS_FACEUP_ATTACK, 300, 400);
        st.lastAttackerLocalCtrl = 1;
        st.lastAttackerSeq = 1;
        st.lastDefenderLocalCtrl = 0;
        st.lastDefenderSeq = 2;
        assertEquals("Must NOT waste Waboku to save a face-up spent 300 ATK Magician of Faith from 450 chip damage!",
                -1, strat.chooseChain(buildSingleChainPrompt(RpgAiCardKnowledge.WABOKU)));
    }

    @Test
    public void pegasusRelinquishedToonAndDarkHoleMillLogFixes() {
        final int GEMINI_ELF = 69140098;

        // 1) T8 replay: Opponent has 1 lone Set Needle Worm; AI holds BOTH Dark Hole AND live Black Illusion Ritual.
        //    AI must hold Dark Hole and activate Black Illusion Ritual (idx 1) to absorb Needle Worm cleanly!
        RpgAiDuelState t8 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t8.myProtocolPlayer = 1;
        t8.turnPlayer = 0;
        t8.turnCount = 8;
        t8.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(t8, 1, 2, RpgAiCardKnowledge.NEEDLE_WORM, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 750, 600);
        addHandCard(t8, RpgAiCardKnowledge.DARK_HOLE);
        addHandCard(t8, RpgAiCardKnowledge.BLACK_ILLUSION_RITUAL);
        addHandCard(t8, RpgAiCardKnowledge.RELINQUISHED);
        addHandCard(t8, RpgAiCardKnowledge.TOON_MERMAID);
        RpgAiStrategy t8Strat = new RpgAiStrategy(t8, null, "PEGASUS_TOON_ILLUSION");
        RpgAiStrategy.IdleCmdPrompt t8P = new RpgAiStrategy.IdleCmdPrompt();
        t8P.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DARK_HOLE, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t8P.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.BLACK_ILLUSION_RITUAL, 1, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        t8P.canEnd = true;
        int t8Resp = t8Strat.chooseIdleCmd(t8P);
        assertEquals("Should activate a Spell (opcode 5)", 5, t8Resp & 0xFFFF);
        assertEquals("Must activate Black Illusion Ritual (idx 1) instead of wasting Dark Hole (idx 0) on lone Set monster!",
                1, t8Resp >>> 16);

        // 2) Empty opponent board: NEVER Ritual Summon a naked 0/0 Relinquished!
        RpgAiDuelState emptyOpp = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        emptyOpp.myProtocolPlayer = 1;
        emptyOpp.turnPlayer = 0;
        emptyOpp.turnCount = 8;
        emptyOpp.phase = RpgAiDuelState.PHASE_MAIN1;
        addHandCard(emptyOpp, RpgAiCardKnowledge.BLACK_ILLUSION_RITUAL);
        addHandCard(emptyOpp, RpgAiCardKnowledge.RELINQUISHED);
        addHandCard(emptyOpp, RpgAiCardKnowledge.TOON_MERMAID);
        RpgAiStrategy emptyStrat = new RpgAiStrategy(emptyOpp, null, "PEGASUS_TOON_ILLUSION");
        RpgAiStrategy.IdleCmdPrompt emptyP = new RpgAiStrategy.IdleCmdPrompt();
        emptyP.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.BLACK_ILLUSION_RITUAL, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        emptyP.canEnd = true;
        assertEquals("Must NOT Ritual Summon naked 0/0 Relinquished onto an empty opponent board (End = 7)!",
                7, emptyStrat.chooseIdleCmd(emptyP) & 0xFFFF);

        // 3) T2 replay: Opponent has 1 lone Set monster + Messenger of Peace; AI has NO attackers in hand -> hold Dark Hole!
        RpgAiDuelState t2 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t2.myProtocolPlayer = 1;
        t2.turnPlayer = 0;
        t2.turnCount = 2;
        t2.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(t2, 1, 2, RpgAiCardKnowledge.CYBER_JAR, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 900, 900);
        placeFaceUpSzone(t2, 1, 2, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        addHandCard(t2, RpgAiCardKnowledge.DARK_HOLE);
        RpgAiStrategy t2Strat = new RpgAiStrategy(t2, null, "PEGASUS_TOON_ILLUSION");
        RpgAiStrategy.IdleCmdPrompt t2P = new RpgAiStrategy.IdleCmdPrompt();
        t2P.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.DARK_HOLE, 1, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t2P.canEnd = true;
        assertEquals("Must NOT waste Limited Dark Hole on 1 lone Set monster with 0 attack follow-up (End = 7)!",
                7, t2Strat.chooseIdleCmd(t2P) & 0xFFFF);

        // 4) T10 replay: Graceful Charity discard with [Toon Mermaid, Toon Mermaid, Monster Reborn, Gemini Elf, Sonic Bird]
        //    and NO Toon World -> MUST discard BOTH unplayable Toon Mermaids (idx 0 & 1), NEVER Gemini Elf (1900)!
        RpgAiDuelState t10 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t10.myProtocolPlayer = 0;
        t10.turnPlayer = 0;
        t10.turnCount = 10;
        t10.phase = RpgAiDuelState.PHASE_MAIN1;
        t10.lastActivatingCode = RpgAiCardKnowledge.GRACEFUL_CHARITY;
        int[] handCodes = new int[] {
                RpgAiCardKnowledge.TOON_MERMAID,
                RpgAiCardKnowledge.TOON_MERMAID,
                RpgAiCardKnowledge.MONSTER_REBORN,
                GEMINI_ELF,
                RpgAiCardKnowledge.SONIC_BIRD
        };
        for (int c : handCodes) addHandCard(t10, c);
        RpgAiStrategy t10Strat = new RpgAiStrategy(t10, null, "PEGASUS_TOON_ILLUSION");
        ByteBuffer disc = ByteBuffer.allocate(5 + handCodes.length * 8).order(ByteOrder.LITTLE_ENDIAN);
        disc.put((byte) 0).put((byte) 0).put((byte) 2).put((byte) 2).put((byte) handCodes.length);
        for (int i = 0; i < handCodes.length; i++) {
            disc.putInt(handCodes[i]).put((byte) 0).put((byte) RpgAiDuelState.LOC_HAND).put((byte) i).put((byte) 0);
        }
        disc.flip();
        byte[] discRes = t10Strat.chooseSelectCard(disc);
        assertEquals(2, discRes[0] & 0xFF);
        int p1 = discRes[1] & 0xFF;
        int p2 = discRes[2] & 0xFF;
        assertTrue("Graceful Charity must discard BOTH unplayable Toon Mermaids (0 & 1), NOT Gemini Elf! Got: " + p1 + "," + p2,
                (p1 == 0 && p2 == 1) || (p1 == 1 && p2 == 0));

        // 5) T18 replay: Under opponent's Messenger of Peace, do NOT pay 1000 LP for Toon World or tribute
        //    Gemini Elf to Special Summon paralyzed Toon Summoned Skull (2500 >= 1500)!
        RpgAiDuelState t18 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t18.myProtocolPlayer = 0;
        t18.turnPlayer = 0;
        t18.turnCount = 18;
        t18.phase = RpgAiDuelState.PHASE_MAIN1;
        t18.lp[0] = 6900;
        placeFaceUpSzone(t18, 1, 2, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        placeMonster(t18, 0, 1, GEMINI_ELF, RpgAiDuelState.POS_FACEUP_ATTACK, 1900, 900);
        addHandCard(t18, RpgAiCardKnowledge.TOON_WORLD);
        addHandCard(t18, RpgAiCardKnowledge.TOON_SUMMONED_SKULL);
        RpgAiStrategy t18Strat = new RpgAiStrategy(t18, null, "PEGASUS_TOON_ILLUSION");
        RpgAiStrategy.IdleCmdPrompt t18P = new RpgAiStrategy.IdleCmdPrompt();
        t18P.activatable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.TOON_WORLD, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t18P.spSummonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.TOON_SUMMONED_SKULL, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 0));
        t18P.canEnd = true;
        assertEquals("Under Messenger of Peace, must NOT pay 1000 LP for Toon World or tribute for paralyzed Toon Summoned Skull (End = 7)!",
                7, t18Strat.chooseIdleCmd(t18P) & 0xFFFF);

        // 6) T16 replay: Against known Mill with only 2 Set monsters (no Messenger/Swords), Normal Summon Sangan (1000) in ATK!
        RpgAiDuelState t16 = new RpgAiDuelState(catalog, tributeRule, "2000-07-13");
        t16.myProtocolPlayer = 0;
        t16.turnPlayer = 0;
        t16.turnCount = 16;
        t16.phase = RpgAiDuelState.PHASE_MAIN1;
        t16.oppRevealedMillEngine = true;
        placeMonster(t16, 1, 2, RpgAiCardKnowledge.CYBER_JAR, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 900, 900);
        placeMonster(t16, 1, 1, RpgAiCardKnowledge.SPEAR_CRETIN, RpgAiDuelState.POS_FACEDOWN_DEFENSE, 500, 500);
        addHandCard(t16, RpgAiCardKnowledge.SANGAN);
        RpgAiStrategy t16Strat = new RpgAiStrategy(t16, null, "PEGASUS_TOON_ILLUSION");
        RpgAiStrategy.IdleCmdPrompt t16P = new RpgAiStrategy.IdleCmdPrompt();
        t16P.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SANGAN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t16P.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SANGAN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t16P.canBattle = true;
        t16P.canEnd = true;
        assertEquals("Against known Mill with only Set monsters, must Normal Summon Sangan (opcode 0) to pressure instead of Setting!",
                0, t16Strat.chooseIdleCmd(t16P) & 0xFFFF);
    }

    @Test
    public void megamorphOrderCcvSelfAttackAndCombatLethalOverWeakMonsterAreFixed() {
        final int MECHANICALCHASER = 7359741; // 1850/800 DARK
        final int BEUD = 23995346;            // 4500/3800

        // 1) T7 replay (LP 100:200): Opponent controls Blue-Eyes Ultimate Dragon (4500), Mechanicalchaser (1850),
        //    and face-up Attack-Position Cyber-Stein (700 ATK). AI holds Sangan (1000/600).
        //    AI MUST Normal Summon Sangan in ATK (opcode 0) to attack Cyber-Stein for 300 >= 200 LETHAL,
        //    instead of Setting Sangan face-down (opcode 3)!
        RpgAiDuelState t7 = new RpgAiDuelState(catalog, tributeRule, "2000-08-10");
        t7.myProtocolPlayer = 0;
        t7.turnPlayer = 0;
        t7.turnCount = 7;
        t7.lp[0] = 100;
        t7.lp[1] = 200;
        t7.phase = RpgAiDuelState.PHASE_MAIN1;
        placeMonster(t7, 1, 2, BEUD, RpgAiDuelState.POS_FACEUP_ATTACK, 4500, 3800);
        placeMonster(t7, 1, 4, MECHANICALCHASER, RpgAiDuelState.POS_FACEUP_ATTACK, 1850, 800);
        placeMonster(t7, 1, 3, RpgAiCardKnowledge.CYBER_STEIN, RpgAiDuelState.POS_FACEUP_ATTACK, 700, 500);
        addHandCard(t7, RpgAiCardKnowledge.SANGAN);
        addHandCard(t7, RpgAiCardKnowledge.SINISTER_SERPENT);

        RpgAiStrategy t7Strat = new RpgAiStrategy(t7, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt t7P = new RpgAiStrategy.IdleCmdPrompt();
        t7P.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SANGAN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t7P.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SANGAN, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t7P.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SINISTER_SERPENT, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        t7P.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.SINISTER_SERPENT, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        t7P.canBattle = true;
        t7P.canEnd = true;
        assertEquals("T7: Must Normal Summon Sangan (idx 0, opcode 0) for immediate combat lethal over 700 ATK Cyber-Stein!",
                0, t7Strat.chooseIdleCmd(t7P));

        // 1b) Battle target priority: Opponent has Witch (1100 ATK, non-lethal) AND Cyber-Stein (700 ATK, LETHAL!)
        //     at 600 LP. AI has Mystic Tomato (1400 ATK) -> MUST pick Cyber-Stein (seq 3) over Witch (seq 2)!
        RpgAiDuelState t7b = new RpgAiDuelState(catalog, tributeRule, "2000-08-10");
        t7b.myProtocolPlayer = 0;
        t7b.turnPlayer = 0;
        t7b.turnCount = 7;
        t7b.lp[0] = 1000;
        t7b.lp[1] = 600;
        t7b.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        placeMonster(t7b, 0, 2, RpgAiCardKnowledge.MYSTIC_TOMATO, RpgAiDuelState.POS_FACEUP_ATTACK, 1400, 1100);
        placeMonster(t7b, 1, 2, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, RpgAiDuelState.POS_FACEUP_ATTACK, 1100, 1200);
        placeMonster(t7b, 1, 3, RpgAiCardKnowledge.CYBER_STEIN, RpgAiDuelState.POS_FACEUP_ATTACK, 700, 500);
        RpgAiStrategy t7bStrat = new RpgAiStrategy(t7b, null, "GOOD_STUFF");
        RpgAiStrategy.BattleCmdPrompt bpLethal = new RpgAiStrategy.BattleCmdPrompt();
        bpLethal.attackable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MYSTIC_TOMATO, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 0, 0, 0));
        bpLethal.canEnd = true;
        assertEquals("Must declare attack with Mystic Tomato", 1, t7bStrat.chooseBattleCmd(bpLethal));
        ByteBuffer selTarget = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        selTarget.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 2);
        selTarget.putInt(RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST).put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0);
        selTarget.putInt(RpgAiCardKnowledge.CYBER_STEIN).put((byte) 1).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 3).put((byte) 0);
        selTarget.flip();
        byte[] targetResp = t7bStrat.chooseSelectCard(selTarget);
        assertEquals("Must target lethal 700 ATK Cyber-Stein (idx 1) over non-lethal 1100 ATK Witch!",
                1, targetResp[1] & 0xFF);

        // 2) T3 replay (LP 7150:8000): Megamorph-doubled Mechanicalchaser (3700 ATK, seq 3) + Mystic Tomato (1400 ATK, seq 2)
        //    on open board. AI MUST attack with Mechanicalchaser (idx 1) FIRST while lp[0] < lp[1],
        //    instead of swinging with Mystic Tomato first (which would halve Mechanicalchaser to 925)!
        RpgAiDuelState t3bp = new RpgAiDuelState(catalog, tributeRule, "2000-08-10");
        t3bp.myProtocolPlayer = 0;
        t3bp.turnPlayer = 0;
        t3bp.turnCount = 3;
        t3bp.lp[0] = 7150;
        t3bp.lp[1] = 8000;
        t3bp.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        placeMonster(t3bp, 0, 2, RpgAiCardKnowledge.MYSTIC_TOMATO, RpgAiDuelState.POS_FACEUP_ATTACK, 1400, 1100);
        placeMonster(t3bp, 0, 3, MECHANICALCHASER, RpgAiDuelState.POS_FACEUP_ATTACK, 3700, 800);
        placeFaceUpSzone(t3bp, 0, 2, RpgAiCardKnowledge.MEGAMORPH);
        ByteBuffer eqBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        eqBuf.put((byte) 0).put((byte) RpgAiDuelState.LOC_SZONE).put((byte) 2).put((byte) 0);
        eqBuf.put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 3).put((byte) 0);
        eqBuf.flip();
        t3bp.onEquip(eqBuf);

        RpgAiStrategy t3bpStrat = new RpgAiStrategy(t3bp, null, "GOOD_STUFF");
        RpgAiStrategy.BattleCmdPrompt bpMega = new RpgAiStrategy.BattleCmdPrompt();
        bpMega.attackable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MYSTIC_TOMATO, 0, 0, RpgAiDuelState.LOC_MZONE, 2, 1, 0, 0));
        bpMega.attackable.add(new RpgAiStrategy.CmdEntry(MECHANICALCHASER, 0, 0, RpgAiDuelState.LOC_MZONE, 3, 1, 0, 1));
        bpMega.canEnd = true;
        assertEquals("T3: Must attack FIRST with Megamorph-doubled Mechanicalchaser (idx 1 -> (1<<16)+1) before Mystic Tomato!",
                (1 << 16) + 1, t3bpStrat.chooseBattleCmd(bpMega));

        // 3) T3 replay: Crush Card Virus MUST NOT fire unprovoked during AI's own attack declaration
        //    (cancelling AI's own declaring attacker for 0 damage!), but MUST fire once attack ends or opp chains!
        RpgAiDuelState t3ccv = new RpgAiDuelState(catalog, tributeRule, "2000-08-10");
        t3ccv.myProtocolPlayer = 0;
        t3ccv.turnPlayer = 0;
        t3ccv.turnCount = 3;
        t3ccv.phase = RpgAiDuelState.PHASE_BATTLE_STEP;
        t3ccv.lastAttackerLocalCtrl = 0;
        t3ccv.lastAttackerSeq = 3;
        for (int i = 0; i < 4; i++) t3ccv.hand[1].add(new RpgAiDuelState.CardSlot());
        placeMonster(t3ccv, 0, 3, MECHANICALCHASER, RpgAiDuelState.POS_FACEUP_ATTACK, 925, 800);
        RpgAiDuelState.CardSlot setCcv = new RpgAiDuelState.CardSlot();
        setCcv.code = RpgAiCardKnowledge.CRUSH_CARD_VIRUS;
        setCcv.controller = 0;
        setCcv.location = RpgAiDuelState.LOC_SZONE;
        setCcv.sequence = 3;
        setCcv.position = RpgAiDuelState.POS_FACEDOWN_ATTACK;
        setCcv.type = RpgAiDuelState.TYPE_TRAP;
        t3ccv.szone[0][3] = setCcv;

        RpgAiStrategy t3ccvStrat = new RpgAiStrategy(t3ccv, null, "GOOD_STUFF");
        ByteBuffer ccvChain = buildSingleChainPrompt(RpgAiCardKnowledge.CRUSH_CARD_VIRUS);
        assertEquals("T3: Must NOT fire CCV unprovoked on AI's own declaring attacker!",
                -1, t3ccvStrat.chooseChain(ccvChain));
        // After Damage Step ends (clearActiveAttack), CCV fires cleanly!
        t3ccv.clearActiveAttack();
        ccvChain.rewind();
        assertEquals("After own attack connects (clearActiveAttack), CCV should activate cleanly (idx 0)!",
                0, t3ccvStrat.chooseChain(ccvChain));

        // 4) T3 replay: Permanent Equip Spell (Megamorph) prefers permanent Mystic Tomato (1400)
        //    over Change of Heart temporarily-stolen Mechanicalchaser (1850) when not lethal!
        RpgAiDuelState t3eq = new RpgAiDuelState(catalog, tributeRule, "2000-08-10");
        t3eq.myProtocolPlayer = 0;
        t3eq.turnPlayer = 0;
        t3eq.turnCount = 3;
        t3eq.lp[0] = 7150;
        t3eq.lp[1] = 8000;
        t3eq.phase = RpgAiDuelState.PHASE_MAIN1;
        t3eq.lastActivatingCode = RpgAiCardKnowledge.MEGAMORPH;
        placeMonster(t3eq, 0, 2, RpgAiCardKnowledge.MYSTIC_TOMATO, RpgAiDuelState.POS_FACEUP_ATTACK, 1400, 1100);
        placeMonster(t3eq, 0, 3, MECHANICALCHASER, RpgAiDuelState.POS_FACEUP_ATTACK, 1850, 800);
        t3eq.mzone[0][3].temporaryControl = true;

        RpgAiStrategy t3eqStrat = new RpgAiStrategy(t3eq, null, "GOOD_STUFF");
        ByteBuffer selEquip = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        selEquip.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 2);
        selEquip.putInt(RpgAiCardKnowledge.MYSTIC_TOMATO).put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0);
        selEquip.putInt(MECHANICALCHASER).put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 3).put((byte) 0);
        selEquip.flip();
        byte[] eqPicked = t3eqStrat.chooseSelectCard(selEquip);
        assertEquals("T3: Non-lethal Megamorph must target permanent Mystic Tomato (idx 0) over temporarily-stolen Mechanicalchaser!",
                0, eqPicked[1] & 0xFF);

        // 5) T1 replay: Going first in GOOD_STUFF with Mechanicalchaser (1850), Mask of Darkness (900 DARK),
        //    and Crush Card Virus in hand -> MUST Set Mask of Darkness (idx 1 -> (1<<16)+3) to turn on live T2 CCV!
        RpgAiDuelState t1 = new RpgAiDuelState(catalog, tributeRule, "2000-08-10");
        t1.myProtocolPlayer = 0;
        t1.turnPlayer = 0;
        t1.turnCount = 1;
        t1.phase = RpgAiDuelState.PHASE_MAIN1;
        addHandCard(t1, MECHANICALCHASER);
        addHandCard(t1, RpgAiCardKnowledge.MASK_OF_DARKNESS);
        addHandCard(t1, RpgAiCardKnowledge.CRUSH_CARD_VIRUS);

        RpgAiStrategy t1Strat = new RpgAiStrategy(t1, null, "GOOD_STUFF");
        RpgAiStrategy.IdleCmdPrompt t1P = new RpgAiStrategy.IdleCmdPrompt();
        t1P.summonable.add(new RpgAiStrategy.CmdEntry(MECHANICALCHASER, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t1P.msetable.add(new RpgAiStrategy.CmdEntry(MECHANICALCHASER, 0, 0, RpgAiDuelState.LOC_HAND, 0, 0, 0, 0));
        t1P.summonable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MASK_OF_DARKNESS, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        t1P.msetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.MASK_OF_DARKNESS, 0, 0, RpgAiDuelState.LOC_HAND, 1, 0, 0, 1));
        t1P.ssetable.add(new RpgAiStrategy.CmdEntry(RpgAiCardKnowledge.CRUSH_CARD_VIRUS, 0, 0, RpgAiDuelState.LOC_HAND, 2, 0, 0, 0));
        t1P.canEnd = true;
        assertEquals("T1: Opening with CCV + Mask of Darkness + Mechanicalchaser must Set Mask of Darkness ((1<<16)+3) for live T2 CCV!",
                (1 << 16) + 3, t1Strat.chooseIdleCmd(t1P));

        // 6) Bonus audit catch: Equip Spell must target unlocked Witch (1100) over Spellbinding-Circle-locked Mechanicalchaser (1850)!
        RpgAiDuelState lockEq = new RpgAiDuelState(catalog, tributeRule, "2000-05-15");
        lockEq.myProtocolPlayer = 0;
        lockEq.turnPlayer = 0;
        lockEq.turnCount = 3;
        lockEq.phase = RpgAiDuelState.PHASE_MAIN1;
        lockEq.lastActivatingCode = RpgAiCardKnowledge.MALEVOLENT_NUZZLER;
        placeMonster(lockEq, 0, 2, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST, RpgAiDuelState.POS_FACEUP_ATTACK, 1100, 1200);
        placeMonster(lockEq, 0, 3, MECHANICALCHASER, RpgAiDuelState.POS_FACEUP_ATTACK, 1850, 800);
        placeFaceUpSzone(lockEq, 1, 2, RpgAiCardKnowledge.SPELLBINDING_CIRCLE);
        lockEq.mzone[0][3].lockedByOppTrapSeq = 2;
        RpgAiStrategy lockStrat = new RpgAiStrategy(lockEq, null, "EQUIP_LIGHT_EARTH");
        ByteBuffer lockSel = ByteBuffer.allocate(5 + 2 * 8).order(ByteOrder.LITTLE_ENDIAN);
        lockSel.put((byte) 0).put((byte) 0).put((byte) 1).put((byte) 1).put((byte) 2);
        lockSel.putInt(RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST).put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 2).put((byte) 0);
        lockSel.putInt(MECHANICALCHASER).put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE).put((byte) 3).put((byte) 0);
        lockSel.flip();
        byte[] lockPicked = lockStrat.chooseSelectCard(lockSel);
        assertEquals("Equip Spell must target unlocked Witch (idx 0) over attack-locked Mechanicalchaser!",
                0, lockPicked[1] & 0xFF);
    }

    private static void sendPacket(OutputStream out, int proto, byte[] body) throws Exception {
        int len = 1 + body.length;
        ByteBuffer b = ByteBuffer.allocate(2 + len).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort((short) len);
        b.put((byte) proto);
        b.put(body);
        out.write(b.array());
        out.flush();
    }

    private static byte[] readPacket(InputStream in) throws Exception {
        byte[] hdr = new byte[2];
        int n = 0;
        while (n < 2) {
            int r = in.read(hdr, n, 2 - n);
            if (r < 0) throw new IllegalStateException("EOF reading header");
            n += r;
        }
        int len = (hdr[0] & 0xFF) | ((hdr[1] & 0xFF) << 8);
        byte[] buf = new byte[len];
        n = 0;
        while (n < len) {
            int r = in.read(buf, n, len - n);
            if (r < 0) throw new IllegalStateException("EOF reading body");
            n += r;
        }
        return buf;
    }
}
