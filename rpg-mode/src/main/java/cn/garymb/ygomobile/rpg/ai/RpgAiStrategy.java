package cn.garymb.ygomobile.rpg.ai;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cn.garymb.ygomobile.rpg.model.AiOpponent;
import cn.garymb.ygomobile.rpg.model.RpgCard;

/**
 * Pure-Java 1999 OCG tactical & archetype-aware decision engine.
 * Replaces WindBot's generic random "Deck=Lucky" with genuine card-aware and
 * per-archetype decision making across all 1999 RPG AI opponents.
 */
public class RpgAiStrategy {

    /**
     * Authoritative registry of AI deck fillStyles with dedicated tactics implemented in this class.
     * Enforced by RpgAiStrategyTest#allAiOpponentDeckStylesHaveDedicatedStrategySupport():
     * whenever adding a new AI opponent or new EraDeckProfile in AiDeckGenerator, register its
     * signature cards in RpgAiCardKnowledge, implement its archetype logic here, and add its style below.
     */
    public static final Set<String> SUPPORTED_STYLES = Collections.unmodifiableSet(new HashSet<>(java.util.Arrays.asList(
            "NOVICE_NR",
            "CASUAL_MID",
            "MID_TIER_THEME",
            "NO_TRIBUTE_BEAT",
            "LOWER_BEAT",
            "GOOD_STUFF",
            "HAND_CONTROL_GOODSTUFF",
            "PEGASUS_TOON_ILLUSION",
            "KEITH_MACHINE_COIN",
            "BURN_WALL",
            "EQUIP_LIGHT_EARTH",
            "FLIP_CONTROL",
            "MILL_MORPHING",
            "DARK_VIRUS",
            "EXODIA_DRAW",
            "FUSION_COMBO"
    )));

    /** Ordered AI strategies exposed to the player when manually assigning a strategy to custom decks. */
    public static final List<String> PLAYER_SELECTABLE_STYLES = Collections.unmodifiableList(java.util.Arrays.asList(
            "GOOD_STUFF",
            "HAND_CONTROL_GOODSTUFF",
            "NO_TRIBUTE_BEAT",
            "FLIP_CONTROL",
            "DARK_VIRUS",
            "EXODIA_DRAW",
            "FUSION_COMBO",
            "PEGASUS_TOON_ILLUSION",
            "KEITH_MACHINE_COIN",
            "BURN_WALL",
            "MILL_MORPHING",
            "EQUIP_LIGHT_EARTH",
            "LOWER_BEAT"
    ));

    // ===== Parsed Command DTOs =====

    public static class CmdEntry {
        public final int code;
        public final int protoCtrl;
        public final int localCtrl;
        public final int location;
        public final int sequence;
        public final int desc;
        public final int flag;
        public final int index;

        public CmdEntry(int code, int protoCtrl, int localCtrl, int location, int sequence,
                        int desc, int flag, int index) {
            this.code = code;
            this.protoCtrl = protoCtrl;
            this.localCtrl = localCtrl;
            this.location = location;
            this.sequence = sequence;
            this.desc = desc;
            this.flag = flag;
            this.index = index;
        }
    }

    public static class IdleCmdPrompt {
        public final List<CmdEntry> summonable = new ArrayList<>();
        public final List<CmdEntry> spSummonable = new ArrayList<>();
        public final List<CmdEntry> reposable = new ArrayList<>();
        public final List<CmdEntry> msetable = new ArrayList<>();
        public final List<CmdEntry> ssetable = new ArrayList<>();
        public final List<CmdEntry> activatable = new ArrayList<>();
        public boolean canBattle;
        public boolean canEnd;
        public boolean canShuffle;
    }

    public static class BattleCmdPrompt {
        public final List<CmdEntry> activatable = new ArrayList<>();
        public final List<CmdEntry> attackable = new ArrayList<>();
        public boolean canMain2;
        public boolean canEnd;
    }

    public static class SelectCardItem {
        public final int code;
        public final int protoCtrl;
        public final int localCtrl;
        public final int location;
        public final int sequence;
        public final int subSeq;
        public final int index;
        public final int opParam;

        public SelectCardItem(int code, int protoCtrl, int localCtrl, int location, int sequence,
                              int subSeq, int index, int opParam) {
            this.code = code;
            this.protoCtrl = protoCtrl;
            this.localCtrl = localCtrl;
            this.location = location;
            this.sequence = sequence;
            this.subSeq = subSeq;
            this.index = index;
            this.opParam = opParam;
        }
    }

    public static class ChainItem {
        public final int flag;
        public final boolean forced;
        public final int code;
        public final int protoCtrl;
        public final int localCtrl;
        public final int location;
        public final int sequence;
        public final int subSeq;
        public final int desc;
        public final int index;

        public ChainItem(int flag, boolean forced, int code, int protoCtrl, int localCtrl,
                         int location, int sequence, int subSeq, int desc, int index) {
            this.flag = flag;
            this.forced = forced;
            this.code = code;
            this.protoCtrl = protoCtrl;
            this.localCtrl = localCtrl;
            this.location = location;
            this.sequence = sequence;
            this.subSeq = subSeq;
            this.desc = desc;
            this.index = index;
        }
    }

    private final RpgAiDuelState state;
    private final AiOpponent opponent;
    private final String style;

    private int lastDecisionTurn = -1;
    private int idleActionsThisTurn = 0;
    private int pendingAttackerSeq = -1;
    private int pendingAttackTargetSeq = -1;
    private int pendingActivatingCode = 0;
    private int pendingActivationChainGen = -1;
    private int deferredTributeToMain2Turn = -1;

    private void setPendingActivatingCode(int code) {
        this.pendingActivatingCode = code;
        this.pendingActivationChainGen = (code != 0) ? state.chainGeneration : -1;
    }

    private int getPendingActivatingCode() {
        if (pendingActivatingCode != 0 && pendingActivationChainGen == state.chainGeneration) {
            return pendingActivatingCode;
        }
        return 0;
    }

    public RpgAiStrategy(RpgAiDuelState state, AiOpponent opponent, String fillStyle) {
        this.state = state;
        this.opponent = opponent;
        this.style = (fillStyle != null && !fillStyle.isEmpty()) ? fillStyle : "GOOD_STUFF";
    }

    public String getStyle() {
        return style;
    }

    /**
     * Resolves the effective AI strategy for a player-authored deck: honors a valid manual
     * {@code styleOverride} if provided, otherwise falls back to {@link #inferStyleFromDeck}.
     */
    public static String resolveStyleForDeck(String styleOverride,
                                             List<Integer> main, List<Integer> extra,
                                             cn.garymb.ygomobile.rpg.model.OcgRuleSet ruleSet) {
        if (styleOverride != null) {
            String trimmed = styleOverride.trim();
            if (!trimmed.isEmpty() && SUPPORTED_STYLES.contains(trimmed)) {
                return trimmed;
            }
        }
        return inferStyleFromDeck(main, extra, ruleSet);
    }

    /**
     * Automatically infers the best-matching dedicated AI strategy style for an arbitrary/player deck
     * based on its card composition and active OCG rule set.
     */
    public static String inferStyleFromDeck(List<Integer> main, List<Integer> extra,
                                            cn.garymb.ygomobile.rpg.model.OcgRuleSet ruleSet) {
        if (main == null || main.isEmpty()) {
            return (ruleSet != null && !ruleSet.tributeSummonEnabled) ? "NO_TRIBUTE_BEAT" : "GOOD_STUFF";
        }
        Set<Integer> exodiaDistinct = new HashSet<>();
        int ccvCount = 0;
        int fusionCore = 0;
        int cannonCount = 0;
        int burnSpellCount = 0;
        int millCore = 0;
        int flipCount = 0;
        int equipCount = 0;
        int handControlCount = 0;
        int pegasusCore = 0;
        int keithCore = 0;

        for (Integer idObj : main) {
            if (idObj == null) continue;
            int id = idObj;
            if (RpgAiCardKnowledge.isExodiaPiece(id)) exodiaDistinct.add(id);
            if (id == RpgAiCardKnowledge.CRUSH_CARD_VIRUS) ccvCount++;
            if (id == RpgAiCardKnowledge.CYBER_STEIN || id == RpgAiCardKnowledge.POLYMERIZATION) fusionCore++;
            if (id == RpgAiCardKnowledge.CANNON_SOLDIER) cannonCount++;
            if (RpgAiCardKnowledge.getBurnDamage(id) > 0) burnSpellCount++;
            if (id == RpgAiCardKnowledge.NEEDLE_WORM || id == RpgAiCardKnowledge.MORPHING_JAR
                    || id == RpgAiCardKnowledge.MORPHING_JAR_2 || id == RpgAiCardKnowledge.CARD_DESTRUCTION) millCore++;
            if (RpgAiCardKnowledge.isFlipMonster(id)) flipCount++;
            if (RpgAiCardKnowledge.isEquipSpell(id) || id == RpgAiCardKnowledge.METALMORPH) equipCount++;
            if (id == RpgAiCardKnowledge.CONFISCATION || id == RpgAiCardKnowledge.DELINQUENT_DUO
                    || id == RpgAiCardKnowledge.FORCEFUL_SENTRY) handControlCount++;
            if (id == RpgAiCardKnowledge.TOON_WORLD || id == RpgAiCardKnowledge.RELINQUISHED
                    || id == RpgAiCardKnowledge.BLACK_ILLUSION_RITUAL) pegasusCore++;
            if (id == RpgAiCardKnowledge.BARREL_DRAGON || id == RpgAiCardKnowledge.LIMITER_REMOVAL
                    || id == RpgAiCardKnowledge.SEVEN_COMPLETED) keithCore++;
        }

        if (exodiaDistinct.size() >= 4) return "EXODIA_DRAW";
        if (ccvCount >= 1) return "DARK_VIRUS";
        if (pegasusCore >= 2) return "PEGASUS_TOON_ILLUSION";
        if (keithCore >= 2) return "KEITH_MACHINE_COIN";
        if (fusionCore >= 2 && extra != null && !extra.isEmpty()) return "FUSION_COMBO";
        if (cannonCount >= 1 || burnSpellCount >= 5) return "BURN_WALL";
        if (millCore >= 4) return "MILL_MORPHING";
        if (handControlCount >= 3) return "HAND_CONTROL_GOODSTUFF";
        if (flipCount >= 6) return "FLIP_CONTROL";
        if (equipCount >= 4) return "EQUIP_LIGHT_EARTH";
        if (ruleSet != null && !ruleSet.tributeSummonEnabled) return "NO_TRIBUTE_BEAT";
        return "GOOD_STUFF";
    }

    public static String getStyleDisplayName(String fillStyle) {
        if (fillStyle == null) return "Good Stuff 竞技强攻";
        switch (fillStyle) {
            case "EXODIA_DRAW":            return "艾克佐迪亚抽滤";
            case "DARK_VIRUS":             return "死毒暗控";
            case "FUSION_COMBO":           return "融合＆科学怪人";
            case "HAND_CONTROL_GOODSTUFF": return "三神器削手标准";
            case "PEGASUS_TOON_ILLUSION":  return "卡通＆纳祭魔幻想";
            case "KEITH_MACHINE_COIN":     return "机械族＆限解枪龙";
            case "BURN_WALL":              return "烧血射出壁垒";
            case "MILL_MORPHING":          return "变形壶＆卡组破坏";
            case "FLIP_CONTROL":           return "反转控制";
            case "EQUIP_LIGHT_EARTH":      return "装备重击流";
            case "NO_TRIBUTE_BEAT":        return "免祭品高攻强攻";
            case "LOWER_BEAT":             return "下级重击";
            case "NOVICE_NR":              return "新手凡骨";
            case "CASUAL_MID":             return "休闲中游";
            case "MID_TIER_THEME":         return "主题中坚";
            case "GOOD_STUFF":
            default:                       return "Good Stuff 竞技强攻";
        }
    }

    private boolean isExodiaStyle() {
        return "EXODIA_DRAW".equals(style);
    }

    private boolean isBurnStyle() {
        return "BURN_WALL".equals(style);
    }

    private boolean isMillStyle() {
        return "MILL_MORPHING".equals(style);
    }

    private boolean isFlipStyle() {
        return "FLIP_CONTROL".equals(style);
    }

    private boolean isDarkVirusStyle() {
        return "DARK_VIRUS".equals(style);
    }

    private boolean isFusionStyle() {
        return "FUSION_COMBO".equals(style);
    }

    private boolean isEquipStyle() {
        return "EQUIP_LIGHT_EARTH".equals(style);
    }

    private boolean isHandControlStyle() {
        return "HAND_CONTROL_GOODSTUFF".equals(style);
    }

    private boolean isPegasusStyle() {
        return "PEGASUS_TOON_ILLUSION".equals(style);
    }

    private boolean isKeithStyle() {
        return "KEITH_MACHINE_COIN".equals(style);
    }

    private boolean isNoviceStyle() {
        return "NOVICE_NR".equals(style) || "CASUAL_MID".equals(style);
    }

    /**
     * Decides whether to go first (true) or second (false) after winning RPS.
     * Under 1999 rules (Turn 1 does NOT draw), aggressive beatdown decks benefit strongly
     * from going second (extra draw + immediate Battle Phase), while Exodia/Burn/Mill/Virus/Flip
     * decks prefer going first to set traps/flip walls and draw/filter undisturbed.
     */
    public boolean chooseGoFirst() {
        if (isExodiaStyle() || isBurnStyle() || isMillStyle() || isFlipStyle() || isDarkVirusStyle()) {
            return true;
        }
        return state.ruleSet != null && state.ruleSet.firstTurnDrawEnabled;
    }

    // =========================================================================
    // MSG_SELECT_IDLECMD (Main Phase 1 / Main Phase 2)
    // =========================================================================

    public IdleCmdPrompt parseIdleCmd(ByteBuffer data) {
        IdleCmdPrompt p = new IdleCmdPrompt();
        if (data.remaining() < 1) return p;
        data.get(); // selecting_player
        readSimpleCmdList(data, p.summonable);
        readSimpleCmdList(data, p.spSummonable);
        readSimpleCmdList(data, p.reposable);
        readSimpleCmdList(data, p.msetable);
        readSimpleCmdList(data, p.ssetable);
        int actCount = data.remaining() >= 1 ? (data.get() & 0xFF) : 0;
        for (int i = 0; i < actCount && data.remaining() >= 11; i++) {
            int rawCode = data.getInt();
            int flag = (rawCode & 0x80000000) != 0 ? 1 : 0;
            int code = rawCode & 0x7FFFFFFF;
            int con = data.get() & 0xFF;
            int loc = data.get() & 0xFF;
            int seq = data.get() & 0xFF;
            int desc = data.getInt();
            p.activatable.add(new CmdEntry(code, con, state.localPlayer(con & 1), loc, seq, desc, flag, i));
        }
        p.canBattle = data.remaining() >= 1 && (data.get() & 0xFF) != 0;
        p.canEnd = data.remaining() >= 1 && (data.get() & 0xFF) != 0;
        p.canShuffle = data.remaining() >= 1 && (data.get() & 0xFF) != 0;
        return p;
    }

    private void readSimpleCmdList(ByteBuffer data, List<CmdEntry> out) {
        int count = data.remaining() >= 1 ? (data.get() & 0xFF) : 0;
        for (int i = 0; i < count && data.remaining() >= 7; i++) {
            int code = data.getInt();
            int con = data.get() & 0xFF;
            int loc = data.get() & 0xFF;
            int seq = data.get() & 0xFF;
            out.add(new CmdEntry(code, con, state.localPlayer(con & 1), loc, seq, 0, 0, i));
        }
    }

    /**
     * Core Main Phase decision waterfall:
     * 0. Burn / Cannon Soldier immediate lethal
     * 1. Draw & search spells (Pot of Greed, Graceful Charity, Fusion Sage, Last Will)
     * 2. Backrow wipe (Harpie's Feather Duster / Heavy Storm)
     * 3. Board wipes & removal BEFORE committing Normal/Special Summons (NEVER summon then Dark Hole!)
     * 4. Beneficial Flip Summons (Magician of Faith, Mask of Darkness, Man-Eater Bug w/ target, etc.)
     * 5. Archetype Special Summons (Cyber-Stein, Polymerization, Monster Reborn)
     * 6. Normal Summon / Tribute Summon / Monster Set
     * 7. Equip Spells AFTER summoning our monster (NEVER equip opponent's monster!)
     * 8. Position changes (DEF->ATK in M1 for attackers; weak ATK->DEF in M2/threatened)
     * 9. Burn / Heal / Swords of Revealing Light / Cannon Soldier utility
     * 10. Set Traps (never clutter S/T zone by blindly setting normal spells)
     * 11. Battle Phase (if profitable attack exists) or End Phase
     */
    public int chooseIdleCmd(IdleCmdPrompt p) {
        if (state.turnCount != lastDecisionTurn) {
            lastDecisionTurn = state.turnCount;
            idleActionsThisTurn = 0;
        }
        pendingAttackerSeq = -1;
        pendingAttackTargetSeq = -1;
        setPendingActivatingCode(0);
        state.lastCardHintCode = 0;

        if (idleActionsThisTurn++ >= 35) {
            return finishMainPhase(p);
        }

        // If Imperial Order is face-up on EITHER field, Spell effects on the field are negated —
        // filter out Spell activations from p.activatable so AI never wastes Raigeki, Change of Heart,
        // Equip Spells, or Pot of Greed into Imperial Order!
        boolean imperialOrderActive = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.IMPERIAL_ORDER)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.IMPERIAL_ORDER);
        if (imperialOrderActive && !p.activatable.isEmpty()) {
            IdleCmdPrompt filtered = new IdleCmdPrompt();
            filtered.summonable.addAll(p.summonable);
            filtered.spSummonable.addAll(p.spSummonable);
            filtered.reposable.addAll(p.reposable);
            filtered.msetable.addAll(p.msetable);
            filtered.ssetable.addAll(p.ssetable);
            filtered.canBattle = p.canBattle;
            filtered.canEnd = p.canEnd;
            for (CmdEntry e : p.activatable) {
                RpgCard meta = state.lookupCard(e.code);
                boolean isSpell = meta != null ? "spell".equalsIgnoreCase(meta.frameType)
                        : (e.location == RpgAiDuelState.LOC_HAND || e.location == RpgAiDuelState.LOC_SZONE) && !isKnownTrap(e.code);
                if (!isSpell || e.location == RpgAiDuelState.LOC_MZONE || e.location == RpgAiDuelState.LOC_GRAVE) {
                    filtered.activatable.add(e);
                }
            }
            p = filtered;
        }

        // 0. Check immediate burn / Cannon Soldier lethal
        Integer lethalResp = tryImmediateLethal(p);
        if (lethalResp != null) return lethalResp;

        // 1. Draw / Search / Combo Setup Spells FIRST
        Integer drawResp = tryDrawAndSearchSpells(p);
        if (drawResp != null) return drawResp;

        // 2. Backrow Wipe before committing monsters/attacks
        Integer backrowResp = tryBackrowWipe(p);
        if (backrowResp != null) return backrowResp;

        // 3. Board Wipes & Monster Removal BEFORE Normal/Special Summon!
        Integer removalResp = tryMonsterRemoval(p);
        if (removalResp != null) return removalResp;

        // 4. Flip Summon our face-down utility/flip monsters when beneficial
        Integer flipResp = tryFlipSummon(p);
        if (flipResp != null) return flipResp;

        // 5. Special Summons & Archetype Combos (Cyber-Stein, Polymerization, Monster Reborn)
        Integer spResp = trySpecialSummonsAndCombos(p);
        if (spResp != null) return spResp;

        // 6. Normal Summon / Tribute Summon / Monster Set
        Integer summonResp = tryNormalSummonOrSet(p);
        if (summonResp != null) return summonResp;

        // 6.5. Classic Field Spells (Umi / Forest / Mountain / Yami / Wasteland / Sogen) when net-beneficial
        Integer fieldResp = tryFieldSpells(p);
        if (fieldResp != null) return fieldResp;

        // 7. Equip Spells AFTER summoning our best monster
        Integer equipResp = tryEquipSpells(p);
        if (equipResp != null) return equipResp;

        // 7.5. Stop Defense AFTER summoning & equipping so we only switch a DEF wall when an on-field attacker will beat it
        Integer stopDefResp = tryStopDefense(p);
        if (stopDefResp != null) return stopDefResp;

        // 7.6. Shield & Sword AFTER summoning & equipping when swapping ATK/DEF unlocks a kill or big direct damage
        Integer shieldSwordResp = tryShieldAndSword(p);
        if (shieldSwordResp != null) return shieldSwordResp;

        // 8. Position Changes (DEF -> ATK for attack in M1, or ATK -> DEF for defense in M2/behind)
        Integer reposResp = tryReposition(p);
        if (reposResp != null) return reposResp;

        // 9. Burn / Heal / Swords of Revealing Light / Cannon Soldier utility
        Integer utilResp = tryUtilitySpellsAndEffects(p);
        if (utilResp != null) return utilResp;

        // 9.5. Before ending the turn (Main 2, or Main 1 when Battle Phase is unavailable),
        //      flip any remaining temporarily-stolen face-down monster (e.g., Change of Heart'd
        //      Man-Eater Bug / Penguin Soldier / Hane-Hane) so its Flip effect is wasted and
        //      Man-Eater Bug self-destructs instead of returning to the opponent as live Flip + Tribute fodder!
        Integer disposeStolenResp = tryDisposeStolenFaceDownMonsters(p);
        if (disposeStolenResp != null) return disposeStolenResp;

        // 10. Set Traps
        Integer setTrapResp = trySetTraps(p);
        if (setTrapResp != null) return setTrapResp;

        // 11. Enter Battle Phase if profitable, else End Phase
        return finishMainPhase(p);
    }

    private Integer tryImmediateLethal(IdleCmdPrompt p) {
        int oppLp = state.lp[1];
        // Direct burn spell lethal (including Spell Shattering Arrow: 500 per opponent face-up Spell)
        int totalBurnInHand = 0;
        CmdEntry firstBurn = null;
        for (CmdEntry e : p.activatable) {
            int dmg = RpgAiCardKnowledge.getBurnDamage(e.code);
            if (dmg == 0 && e.code == RpgAiCardKnowledge.SPELL_SHATTERING_ARROW) {
                dmg = countFaceUpSpellsOnField(1) * 500;
            }
            if (dmg > 0) {
                totalBurnInHand += dmg;
                if (firstBurn == null) firstBurn = e;
                if (dmg >= oppLp) {
                    return activateIdle(e);
                }
            }
        }
        int myMonsters = state.getMonsters(0).size();
        CmdEntry cannon = findActivatable(p, RpgAiCardKnowledge.CANNON_SOLDIER);
        int cannonMax = cannon != null ? myMonsters * 500 : 0;
        CmdEntry catapult = findActivatable(p, RpgAiCardKnowledge.CATAPULT_TURTLE);
        int catapultMax = catapult != null ? getMaxCatapultTurtleBurn() : 0;
        // If both Cannon Soldier and Catapult Turtle are on field, Catapult consumes 1 monster for max(atk/2)
        // and Cannon Soldier can still tribute the remaining monsters.
        int combinedFieldBurn = cannonMax;
        if (catapult != null) {
            combinedFieldBurn = Math.max(combinedFieldBurn, catapultMax);
            if (cannon != null && myMonsters >= 2) {
                combinedFieldBurn = Math.max(combinedFieldBurn, catapultMax + (myMonsters - 1) * 500);
            }
        }
        if (firstBurn != null && totalBurnInHand + combinedFieldBurn >= oppLp) {
            return activateIdle(firstBurn);
        }
        if (catapult != null && catapultMax >= oppLp) {
            return activateIdle(catapult);
        }
        if (cannon != null && cannonMax >= oppLp) {
            return activateIdle(cannon);
        }
        if (catapult != null && cannon != null && combinedFieldBurn >= oppLp) {
            return activateIdle(catapult);
        }
        return null;
    }

    private int countFaceUpSpellsOnField(int localPlayer) {
        int count = 0;
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(localPlayer)) {
            if (s.isFaceUp() && (s.isSpell() || (state.lookupCard(s.code) != null && "spell".equalsIgnoreCase(state.lookupCard(s.code).frameType)))) {
                count++;
            }
        }
        return count;
    }

    private int getTotalHandBurnDamage() {
        int sum = 0;
        for (RpgAiDuelState.CardSlot c : state.hand[0]) {
            if (c != null) {
                sum += RpgAiCardKnowledge.getBurnDamage(c.code);
            }
        }
        return sum;
    }

    /** Catapult Turtle is once-per-turn (errata script): returns max single-tribute burn (max face-up ATK / 2). */
    private int getMaxCatapultTurtleBurn() {
        int best = 0;
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (m.isFaceUp() && m.atk > 0) {
                best = Math.max(best, m.atk / 2);
            }
        }
        return best;
    }

    /** Counts opponent's face-up Gravekeeper's Servant copies (each mills 1 card per attack declaration). */
    private int countOpponentGravekeepersServant() {
        int count = 0;
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(1)) {
            if (s != null && s.isFaceUp() && s.code == RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT) {
                count++;
            }
        }
        return count;
    }

    /** Returns true when public information (face-up field, GY, or prior activations) shows opponent is running a Mill engine. */
    private boolean hasOpponentPublicMillEngine() {
        if (state.oppRevealedMillEngine || countOpponentGravekeepersServant() > 0) return true;
        for (RpgAiDuelState.CardSlot m : state.getMonsters(1)) {
            if (m != null && m.isFaceUp() && (m.code == RpgAiCardKnowledge.NEEDLE_WORM
                    || m.code == RpgAiCardKnowledge.MORPHING_JAR
                    || m.code == RpgAiCardKnowledge.SPEAR_CRETIN)) {
                return true;
            }
        }
        for (RpgAiDuelState.CardSlot g : state.grave[1]) {
            if (g == null) continue;
            if (g.code == RpgAiCardKnowledge.NEEDLE_WORM
                    || g.code == RpgAiCardKnowledge.MORPHING_JAR
                    || g.code == RpgAiCardKnowledge.SPEAR_CRETIN
                    || g.code == RpgAiCardKnowledge.CARD_DESTRUCTION
                    || g.code == RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT) {
                return true;
            }
        }
        return false;
    }

    private boolean isUnderMillPressure() {
        return hasOpponentPublicMillEngine();
    }

    private Integer tryDrawAndSearchSpells(IdleCmdPrompt p) {
        boolean millPressure = isUnderMillPressure();
        boolean millMirror = isMillStyle() && millPressure;
        boolean hasPlayableResources = state.hand[0].size() >= 4
                && (getBestPlayableSummonAtk(p) >= state.eraTypicalLowerAtk
                || hasPowerSpellInHand()
                || state.getStrongestAtk(0) >= state.eraTypicalLowerAtk);
        boolean facingLethalNow = state.getMonsters(0).isEmpty()
                && state.getTotalFaceUpAtk(1) >= state.lp[0]
                && !state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)
                && !hasSetTrapInSzone(RpgAiCardKnowledge.WABOKU);
        int uniqueExodia = state.getUniqueExodiaPiecesInHand().size();

        CmdEntry pot = findActivatable(p, RpgAiCardKnowledge.POT_OF_GREED);
        if (pot != null && state.deckCount[0] >= 2) {
            boolean deckTooLowForPot = (state.deckCount[0] <= 3 && !facingLethalNow && uniqueExodia < 3)
                    || (millPressure && state.deckCount[0] <= 12 && state.hand[0].size() >= 4
                    && hasPlayableResources && !facingLethalNow && uniqueExodia < 3)
                    // In a Mill Mirror, every self-draw speeds up our own deck-out! Hold Pot of Greed
                    // whenever our hand is healthy (>=3 cards) or we aren't comfortably ahead in deck count.
                    || (millMirror && (state.hand[0].size() >= 3 || state.deckCount[0] <= state.deckCount[1] + 4));
            if (!deckTooLowForPot) {
                return activateIdle(pot);
            }
        }

        // Upstart Goblin: free 1-card deck thin (avoid if Burn near lethal, Mill Mirror, or under Mill pressure!)
        CmdEntry upstart = findActivatable(p, RpgAiCardKnowledge.UPSTART_GOBLIN);
        if (upstart != null && state.deckCount[0] >= 2
                && !(isBurnStyle() && state.lp[1] <= 1500)
                && !(state.deckCount[0] <= 5 && uniqueExodia < 4)
                && !(millMirror && state.hand[0].size() >= 2)
                && !(millPressure && state.deckCount[0] <= 22 && uniqueExodia < 4)) {
            return activateIdle(upstart);
        }

        // Thunder Dragon: free +1 hand advantage (1-for-2!) & 2-card deck thin from hand (Vol.7 2000-01-27)!
        CmdEntry thunderDragon = findActivatable(p, RpgAiCardKnowledge.THUNDER_DRAGON);
        if (thunderDragon != null && thunderDragon.location == RpgAiDuelState.LOC_HAND) {
            int inHand = state.countInHand(RpgAiCardKnowledge.THUNDER_DRAGON);
            int minDeck = inHand >= 2 ? 6 : 4;
            if (millPressure) minDeck = Math.max(minDeck, 18);
            if (!millMirror && state.deckCount[0] >= minDeck) {
                return activateIdle(thunderDragon);
            }
        }

        CmdEntry grace = findActivatable(p, RpgAiCardKnowledge.GRACEFUL_CHARITY);
        if (grace != null && state.deckCount[0] >= 3) {
            boolean deferGrace = false;
            if (uniqueExodia >= 1) {
                // Exodia does not win mid-resolution of Graceful Charity: drawing 2-3 unique pieces while
                // holding < 2 safe non-Exodia cards forces discarding a unique piece! Require >= 2 safe
                // non-Exodia fodder whenever holding any unique piece (unless facing lethal right now).
                if (!canSafelyDiscardExcluding(2, RpgAiCardKnowledge.GRACEFUL_CHARITY) && !facingLethalNow) {
                    deferGrace = true;
                }
            }
            // Graceful Charity is 0 net card advantage (-3 deck): NEVER self-mill in a Mill Mirror
            // (unless nearly empty-handed) or when facing Mill with playable resources and deck <= 22!
            if (!deferGrace && !facingLethalNow && uniqueExodia < 3) {
                if (state.deckCount[0] <= 5) {
                    deferGrace = true;
                } else if (millMirror && state.hand[0].size() >= 2) {
                    deferGrace = true;
                } else if ((millPressure && state.deckCount[0] <= 22 && hasPlayableResources)
                        || (state.deckCount[0] <= 8 && hasPlayableResources)) {
                    deferGrace = true;
                }
            }
            if (!deferGrace) {
                return activateIdle(grace);
            }
        }

        // 2000 Hand Control Trio ("三神器"): Forceful Sentry -> Delinquent Duo -> Confiscation!
        // Fire early in M1 while opponent has cards in hand to strip key threats and gain full information,
        // but NEVER pay 1000 LP for Duo/Confiscation if it drops us from survivable into immediate on-board lethal!
        int oppHandSize = state.hand[1].size();
        if (oppHandSize >= 1) {
            CmdEntry sentry = findActivatable(p, RpgAiCardKnowledge.FORCEFUL_SENTRY);
            if (sentry != null) return activateIdle(sentry);

            boolean lp1000SelfLethal = isLpCostSelfLethalInMain(p, 1000);
            boolean disablesDarkElf = state.lp[0] > 1000 && (state.lp[0] - 1000) <= 1000
                    && state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.DARK_ELF)
                    && !hasUsableFreeAttackerOnMyField();
            CmdEntry duo = findActivatable(p, RpgAiCardKnowledge.DELINQUENT_DUO);
            if (duo != null && state.lp[0] > 1500 && !lp1000SelfLethal && !disablesDarkElf
                    && (oppHandSize >= 2 || isHandControlStyle())) {
                return activateIdle(duo);
            }

            CmdEntry confisc = findActivatable(p, RpgAiCardKnowledge.CONFISCATION);
            if (confisc != null && state.lp[0] > 1500 && !lp1000SelfLethal && !disablesDarkElf) {
                return activateIdle(confisc);
            }
        }

        // Painful Choice (苦涩的选择, MR): massive 5-card deck thin + GY setup (Backup Soldier Exodia / Reborn / Serpent)
        CmdEntry painful = findActivatable(p, RpgAiCardKnowledge.PAINFUL_CHOICE);
        int painfulMinDeck = (millPressure && !isExodiaStyle()) ? 24 : 8;
        if (painful != null && !millMirror && state.deckCount[0] >= painfulMinDeck) {
            return activateIdle(painful);
        }

        // Card Destruction (手札抹杀, EX-R): core weapon for Mill, NEVER waste in Exodia!
        CmdEntry cardDest = findActivatable(p, RpgAiCardKnowledge.CARD_DESTRUCTION);
        if (cardDest != null && !isExodiaStyle()) {
            boolean oppHasHand = oppHandSize >= 2;
            boolean millGo = isMillStyle() && oppHandSize >= 1 && state.deckCount[1] <= state.deckCount[0] + 6;
            boolean brickedHand = oppHasHand && state.hand[0].size() >= 2 && !hasPowerSpellInHand()
                    && getBestPlayableSummonAtk(p) < state.eraTypicalLowerAtk;
            if (millGo || brickedHand) {
                return activateIdle(cardDest);
            }
        }

        CmdEntry sage = findActivatable(p, RpgAiCardKnowledge.FUSION_SAGE);
        if (sage != null) return activateIdle(sage);

        // Last Will: activate retroactively once a valid monster has ALREADY gone to GY this turn
        // (zero waste if setup gets negated!), or proactively right before an immediate Cannon Soldier loop.
        CmdEntry lastWill = findActivatable(p, RpgAiCardKnowledge.LAST_WILL);
        if (lastWill != null && !state.lastWillActivatedThisTurn && shouldActivateLastWill(p)) {
            return activateIdle(lastWill);
        }
        return null;
    }

    private boolean shouldActivateLastWill(IdleCmdPrompt p) {
        if (state.deckCount[0] <= 0) return false;
        int myMons = state.getMonsters(0).size();
        // 1) Retroactive activation (ZERO waste!): a monster satisfying this era's Last Will rule
        //    has ALREADY been sent to the Graveyard this turn and we have a free Monster Zone.
        if (state.isLastWillConditionAlreadyMetThisTurn() && state.getFreeMainMzoneCount(0) > 0) {
            return true;
        }
        // 2) Proactive activation ONLY when an immediate Cannon Soldier / Catapult Turtle sacrifice
        //    is ready right now on this turn (e.g. igniting the 1999 EX Cannon Soldier + Last Will loop).
        if ((hasMonsterOnField(0, RpgAiCardKnowledge.CANNON_SOLDIER)
                || hasMonsterOnField(0, RpgAiCardKnowledge.CATAPULT_TURTLE))
                && myMons >= 2) {
            return true;
        }
        if (myMons >= 1) {
            for (CmdEntry e : p.summonable) {
                if (e.code == RpgAiCardKnowledge.CANNON_SOLDIER) {
                    return true;
                }
            }
        }
        return false;
    }

    private Integer tryBackrowWipe(IdleCmdPrompt p) {
        int oppBackrow = state.getSpellTraps(1).size();
        int myBackrow = state.getSpellTraps(0).size();
        int oppFaceDownBackrow = countFaceDownBackrow(1);

        CmdEntry deSpell = findActivatable(p, RpgAiCardKnowledge.DE_SPELL);
        CmdEntry removeTrap = findActivatable(p, RpgAiCardKnowledge.REMOVE_TRAP);
        CmdEntry spellArrow = findActivatable(p, RpgAiCardKnowledge.SPELL_SHATTERING_ARROW);
        CmdEntry hannibal = findActivatable(p, RpgAiCardKnowledge.HANNIBAL_NECROMANCER);
        CmdEntry mst = findActivatable(p, RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON);
        CmdEntry nobleExt = findActivatable(p, RpgAiCardKnowledge.NOBLEMAN_OF_EXTERMINATION);

        // Spell Shattering Arrow: destroys ALL opponent face-up Spells + 500 burn per destroyed Spell!
        if (spellArrow != null && hasFaceUpSpellOnField(1)) {
            return activateIdle(spellArrow);
        }
        // Hannibal Necromancer: remove counter to destroy an opponent face-up Trap (never our own!)
        if (hannibal != null && hasFaceUpTrapOnField(1)) {
            return activateIdle(hannibal);
        }
        // Burning Land: destroy opponent's Field Spell (e.g. Umi / Forest) when we don't rely on our own!
        CmdEntry burningLand = findActivatable(p, RpgAiCardKnowledge.BURNING_LAND);
        if (burningLand != null && state.szone[1][5] != null && state.szone[0][5] == null
                && (state.lp[0] > 1500 || state.lp[0] >= state.lp[1])) {
            return activateIdle(burningLand);
        }

        // Against a known Mill deck, hold MST instead of blind-sniping a face-down Waboku when
        // opponent has NO face-up continuous lock Spell/Trap (set MST or hold it to immediately snipe
        // Messenger of Peace / Swords of Revealing Light / Gravekeeper's Servant!).
        boolean holdMstForMillLocks = !isMillStyle() && isUnderMillPressure()
                && !hasFaceUpSpellOnField(1) && !hasFaceUpTrapOnField(1);

        // Conserve Harpie's Feather Duster / Heavy Storm when opponent has ONLY 1 backrow card
        // and a cheaper single-target removal (De-Spell / Remove Trap / Nobleman of Extermination / MST) solves it!
        if (oppBackrow == 1) {
            if (deSpell != null && hasFaceUpSpellOnField(1)) {
                return activateIdle(deSpell);
            }
            if (removeTrap != null && hasFaceUpTrapOnField(1)) {
                return activateIdle(removeTrap);
            }
            if (nobleExt != null && oppFaceDownBackrow >= 1) {
                return activateIdle(nobleExt);
            }
            if (mst != null && !holdMstForMillLocks) {
                return activateIdle(mst);
            }
        }

        CmdEntry hfd = findActivatable(p, RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER);
        if (hfd != null && oppBackrow >= 1) {
            return activateIdle(hfd);
        }
        CmdEntry storm = findActivatable(p, RpgAiCardKnowledge.HEAVY_STORM);
        if (storm != null && oppBackrow > myBackrow && oppBackrow >= 1) {
            return activateIdle(storm);
        }
        // Giant Trunade (飓风, MR): only bounces backrow to hand (does NOT destroy them),
        // so NEVER waste it on a passive turn just to let opponent re-set Mirror Force next turn!
        // Fire Trunade ONLY when pushing damage / Cyber-Stein / Fusion THIS turn, OR lifting/recycling
        // high-value face-up continuous/equip Spell/Traps (e.g. Swords, Snatch Steal, Imperial Order).
        CmdEntry trunade = findActivatable(p, RpgAiCardKnowledge.GIANT_TRUNADE);
        if (trunade != null && oppBackrow >= 1
                && !state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.IMPERIAL_ORDER)) {
            boolean hasSteinInHand = false;
            for (CmdEntry se : p.summonable) {
                if (se.code == RpgAiCardKnowledge.CYBER_STEIN) {
                    hasSteinInHand = true;
                    break;
                }
            }
            boolean battleEligibleTurn = !state.isMain2() && state.turnCount > 1 && !state.oppWabokuActivatedThisTurn;
            boolean steinPush = battleEligibleTurn && state.lp[0] > 5000
                    && ((hasMonsterOnField(0, RpgAiCardKnowledge.CYBER_STEIN)
                            || findActivatable(p, RpgAiCardKnowledge.CYBER_STEIN) != null)
                        || (hasSteinInHand && state.getFreeMainMzoneCount(0) >= 2));
            boolean offensivePush = battleEligibleTurn
                    && (state.getStrongestAtk(0) >= 1400
                        || getBestPlayableSummonAtk(p) >= 1400
                        || steinPush
                        || findActivatable(p, RpgAiCardKnowledge.POLYMERIZATION) != null
                        || (findActivatable(p, RpgAiCardKnowledge.MONSTER_REBORN) != null
                            && state.getBestGraveMonsterAtk() >= 1400));
            if (offensivePush || hasHighValueFaceUpSpellTrapForTrunade()) {
                return activateIdle(trunade);
            }
        }
        // Nobleman of Extermination (扑灭之使徒, CA): banish opponent's face-down S/T (never our own!)
        if (nobleExt != null && oppFaceDownBackrow >= 1) {
            return activateIdle(nobleExt);
        }
        // Mystical Space Typhoon (旋风, MR): snipe opponent's backrow (NEVER target our own!)
        if (mst != null && oppBackrow >= 1 && !holdMstForMillLocks) {
            return activateIdle(mst);
        }
        // De-Spell (Vol.2): snipe opponent's face-up Spell (e.g. Swords of Revealing Light / Equip)
        if (deSpell != null && hasFaceUpSpellOnField(1)) {
            return activateIdle(deSpell);
        }
        // Remove Trap (Starter Box): snipe opponent's face-up Trap (e.g. Royal Decree / Dragon Capture Jar)
        if (removeTrap != null && hasFaceUpTrapOnField(1)) {
            return activateIdle(removeTrap);
        }
        return null;
    }

    /**
     * Returns true when opponent controls a face-up Tornado Wall (龙卷海流壁) while Umi (海)
     * is face-up on either side of the field and Traps are not negated by Jinzo / Royal Decree.
     * Under active Tornado Wall, all battle damage to the opponent is reduced to 0.
     */
    public boolean hasOpponentActiveTornadoWall() {
        if (!state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.TORNADO_WALL)) {
            return false;
        }
        boolean umiOnField = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.UMI)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.UMI);
        if (!umiOnField) {
            return false;
        }
        if (state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.JINZO)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.JINZO)
                || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.ROYAL_DECREE)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.ROYAL_DECREE)) {
            return false;
        }
        return true;
    }

    private boolean isBackrowRemovalSpell(int code) {
        return code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER
                || code == RpgAiCardKnowledge.HEAVY_STORM
                || code == RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON
                || code == RpgAiCardKnowledge.DE_SPELL
                || code == RpgAiCardKnowledge.BURNING_LAND
                || code == RpgAiCardKnowledge.SPELL_SHATTERING_ARROW
                || code == RpgAiCardKnowledge.GIANT_TRUNADE;
    }

    private int countMyStrongFaceUpMonsters() {
        int count = 0;
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (m != null && m.isFaceUp()
                    && !RpgAiCardKnowledge.isSearcherMonster(m.code)
                    && !RpgAiCardKnowledge.isFlipMonster(m.code)) {
                int atk = getSlotEffectiveAtk(m);
                if (atk >= state.eraTypicalLowerAtk) {
                    count++;
                }
            }
        }
        return count;
    }

    private boolean hasHighValueFaceUpSpellTrapForTrunade() {
        boolean oppTornadoWall = hasOpponentActiveTornadoWall();
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(1)) {
            if (s != null && s.isFaceUp()) {
                int c = s.code;
                if (c == RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT
                        || c == RpgAiCardKnowledge.NIGHTMARES_STEELCAGE
                        || c == RpgAiCardKnowledge.SNATCH_STEAL
                        || c == RpgAiCardKnowledge.AXE_OF_DESPAIR
                        || c == RpgAiCardKnowledge.GRAVITY_BIND
                        || c == RpgAiCardKnowledge.MESSENGER_OF_PEACE
                        || c == RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT
                        || c == RpgAiCardKnowledge.ROYAL_DECREE
                        || c == RpgAiCardKnowledge.TOON_WORLD
                        || c == RpgAiCardKnowledge.MIRROR_WALL
                        || c == RpgAiCardKnowledge.CALL_OF_THE_HAUNTED
                        || c == RpgAiCardKnowledge.PREMATURE_BURIAL
                        || c == RpgAiCardKnowledge.TORNADO_WALL
                        || (oppTornadoWall && c == RpgAiCardKnowledge.UMI)) {
                    return true;
                }
            }
        }
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(0)) {
            if (s != null && s.isFaceUp()) {
                int c = s.code;
                if (c == RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT
                        || c == RpgAiCardKnowledge.PREMATURE_BURIAL
                        || c == RpgAiCardKnowledge.SNATCH_STEAL) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasFaceUpSpellOnField(int localPlayer) {
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(localPlayer)) {
            if (s.isFaceUp() && (s.isSpell() || (state.lookupCard(s.code) != null && "spell".equalsIgnoreCase(state.lookupCard(s.code).frameType)))) {
                return true;
            }
        }
        return false;
    }

    private boolean hasFaceUpTrapOnField(int localPlayer) {
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(localPlayer)) {
            if (s.isFaceUp() && (s.isTrap() || isLikelyTrapCode(s.code))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Evaluates Raigeki, Dark Hole, Change of Heart, Snatch Steal, Nobleman of Crossout, De-Fusion,
     * Makiu, Thousand Knives, Mystic Box, Fissure, Tribute to the Doomed, and Time Wizard BEFORE Normal Summoning
     * so the AI never commits a monster then blows it up!
     */
    private Integer tryMonsterRemoval(IdleCmdPrompt p) {
        List<RpgAiDuelState.CardSlot> myMons = state.getMonsters(0);
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        if (oppMons.isEmpty()) {
            return null;
        }

        int myBestOnField = state.getStrongestAtk(0);
        int myBestReviveOrSpAtk = getBestPlayableReviveOrSpSummonAtk(p);
        int myBestInHand = Math.max(getBestPlayableSummonAtk(p), myBestReviveOrSpAtk);
        int myEffectiveBest = Math.max(myBestOnField, myBestInHand);
        int oppStrongestAtk = state.getStrongestAtk(1);
        int oppStrongestThreat = state.getStrongestThreatValue(1);
        RpgAiDuelState.CardSlot oppWeakestFaceUp = getWeakestFaceUpMonster(1);
        int oppWeakestFaceUpThreat = oppWeakestFaceUp != null
                ? oppWeakestFaceUp.effectiveCombatValue(state.eraEstimatedFaceDownDef)
                : 0;
        boolean oppHasFaceDown = hasFaceDownMonster(1);
        boolean oppHasFaceUp = oppWeakestFaceUp != null;
        // First Flip monsters (Man-Eater Bug / Hane-Hane / Needle Worm) debuted in Vol.3 (1999-05-27)
        boolean flipMonstersExist = state.currentTimelineDate.compareTo("1999-05-27") >= 0;
        boolean canAttackThisTurn = canAttackInBattlePhase(p);
        boolean oppTornadoWall = hasOpponentActiveTornadoWall();
        boolean clearForLethal = canAttackThisTurn && !oppTornadoWall
                && (state.getTotalFaceUpAtk(0) + myBestInHand >= state.lp[1]);

        // 0a) Nobleman of Crossout (抹杀之使徒, CA): banish opponent's face-down Flip/wall monster cleanly!
        //     NEVER activate if opponent has NO face-down monster (would target our own set monster!).
        CmdEntry nobleCross = findActivatable(p, RpgAiCardKnowledge.NOBLEMAN_OF_CROSSOUT);
        if (nobleCross != null && oppHasFaceDown) {
            return activateIdle(nobleCross);
        }

        // 0b) De-Fusion: instant 1-card bounce against opponent's face-up Fusion boss (Blue-Eyes Ultimate,
        //     Black Skull Dragon, Meteor B. Dragon, Thousand Dragon, etc.)! NEVER bounce our own Fusion in M1!
        CmdEntry deFusion = findActivatable(p, RpgAiCardKnowledge.DE_FUSION);
        if (deFusion != null && hasOppFaceUpFusionMonster()) {
            return activateIdle(deFusion);
        }

        // 1) Change of Heart / Snatch Steal / Brain Control: huge tempo play ONLY when we actually have a meaningful payoff:
        //    - Tribute fodder or Cannon/Catapult burn fodder, OR
        //    - We can attack this turn AND (steal secures immediate lethal, OR steals a face-down Flip/blocker,
        //      OR steals a real combat threat / high-ATK monster we profit from swinging with).
        //    NEVER waste Change of Heart on a lone weak already-flipped monster (e.g. 300/400 Magician of Faith)
        //    that our monster can simply destroy in battle, nor under opponent's Swords of Revealing Light!
        CmdEntry coh = findActivatable(p, RpgAiCardKnowledge.CHANGE_OF_HEART);
        if (coh == null && oppHasFaceUp && state.getFreeMainSzoneCount(0) >= 1) {
            coh = findActivatable(p, RpgAiCardKnowledge.SNATCH_STEAL);
        }
        if (coh == null && state.lp[0] > 1200) {
            coh = findActivatable(p, RpgAiCardKnowledge.BRAIN_CONTROL);
        }
        if (coh != null && state.getFreeMainMzoneCount(0) > 0) {
            boolean faceUpOnlySteal = (coh.code == RpgAiCardKnowledge.BRAIN_CONTROL
                    || coh.code == RpgAiCardKnowledge.SNATCH_STEAL);
            boolean wantForTribute = hasUsableTributeSummonCandidate(p);
            // Only treat Cannon Soldier / Catapult Turtle as a Change of Heart sacrifice outlet once
            // it is ALREADY face-up on field (if Cannon Soldier is still in hand, Normal Summon it FIRST
            // so we don't waste Change of Heart if Cannon Soldier is negated/Trap-Holed!).
            boolean wantForCannon = hasFaceUpMonsterOnField(0, RpgAiCardKnowledge.CANNON_SOLDIER)
                    || hasFaceUpMonsterOnField(0, RpgAiCardKnowledge.CATAPULT_TURTLE);
            boolean virusFodderTurn = (isDarkVirusStyle() || state.hasCardInHand(RpgAiCardKnowledge.CRUSH_CARD_VIRUS))
                    && !state.hasDarkVirusTributeOnMyField()
                    && hasCrushCardVirusReady()
                    && hasVirusFodderInSettable(p);
            int cohHandAtk = virusFodderTurn ? 0 : getCommittedAttackSummonAtkForCoh(p);
            int myFaceUpAttackers = 0;
            int myStrongestFaceUpAttackAtk = 0;
            for (RpgAiDuelState.CardSlot m : myMons) {
                if (m.isFaceUp() && m.isAttackPos() && !isMonsterAttackLocked(m) && m.atk > 0) {
                    myFaceUpAttackers++;
                    if (m.atk > myStrongestFaceUpAttackAtk) myStrongestFaceUpAttackAtk = m.atk;
                }
            }
            boolean stealForLethal = canAttackThisTurn && !oppTornadoWall
                    && oppMons.size() == 1
                    && (!faceUpOnlySteal || oppHasFaceUp)
                    && (state.getTotalFaceUpAtk(0) + cohHandAtk + oppStrongestAtk >= state.lp[1]);
            // Stealing a face-down for battle creates value when we ALREADY have a face-up Attack-Position
            // attacker on board (if not, Normal Summon our attacker FIRST so we don't walk into Trap Hole /
            // Solemn Judgment and waste Change of Heart; also never count a face-up DEF monster as ready!),
            // and hasAttackAfterSteal confirms our attacker can cleanly clear/attack after the steal!
            boolean stealFaceDown = !faceUpOnlySteal && canAttackThisTurn && !oppTornadoWall && oppHasFaceDown
                    && myFaceUpAttackers > 0;
            boolean stolenCanActSolo = oppMons.size() == 1
                    ? (oppStrongestAtk > 0 && !oppTornadoWall)
                    : canBestStealableMonsterActAgainstRemainingOpp(oppMons);
            int myAttackerAfterSteal = Math.max(myStrongestFaceUpAttackAtk, cohHandAtk);
            boolean hasAttackAfterSteal = canAttackAfterStealingLegalTarget(oppMons, myAttackerAfterSteal, faceUpOnlySteal);
            int effectiveOppThreatForSteal = faceUpOnlySteal
                    ? Math.max(oppStrongestAtk, state.getStrongestFaceUpDef(1))
                    : oppStrongestThreat;
            boolean stealRealThreat;
            if (oppTornadoWall && coh.code == RpgAiCardKnowledge.SNATCH_STEAL) {
                // Under opponent's active Tornado Wall, Snatch Steal deals 0 face damage while healing
                // opponent +1000 LP every Standby Phase! Only use it defensively against a real threat
                // our board cannot beat (or when immediately consuming it via Tribute/Cannon).
                stealRealThreat = oppHasFaceUp
                        && (effectiveOppThreatForSteal >= myEffectiveBest
                        || myMons.isEmpty()
                        || (!canAttackThisTurn && oppStrongestAtk >= state.lp[0] && myBestOnField < oppStrongestAtk));
            } else {
                stealRealThreat = canAttackThisTurn
                        && oppHasFaceUp
                        && hasAttackAfterSteal
                        && (effectiveOppThreatForSteal >= myEffectiveBest
                        || (!oppTornadoWall && oppStrongestAtk >= state.eraTypicalLowerAtk))
                        && (myFaceUpAttackers > 0 || cohHandAtk > 0 || stolenCanActSolo);
            }
            boolean wantForBattle = (stealForLethal && hasAttackAfterSteal && (oppHasFaceUp || myFaceUpAttackers > 0))
                    || (stealFaceDown && hasAttackAfterSteal)
                    || stealRealThreat;
            // Under opponent's Swords (or M2) when Raigeki is also available, never steal before Raigeki
            // unless we are genuinely Tribute-Summoning or Cannon-burning the stolen monster!
            boolean holdForRaigeki = !canAttackThisTurn
                    && findActivatable(p, RpgAiCardKnowledge.RAIGEKI) != null
                    && !wantForTribute && !wantForCannon;
            if (!holdForRaigeki && (wantForTribute || wantForBattle || wantForCannon)) {
                return activateIdle(coh);
            }
        }

        // 1b) Canon boss monster ignition effects (Relinquished, Thousand-Eyes Restrict, Barrel Dragon)
        CmdEntry relinq = findActivatable(p, RpgAiCardKnowledge.RELINQUISHED);
        if (relinq == null) relinq = findActivatable(p, RpgAiCardKnowledge.THOUSAND_EYES_RESTRICT);
        if (relinq != null && !oppMons.isEmpty()) {
            return activateIdle(relinq);
        }
        CmdEntry barrel = findActivatable(p, RpgAiCardKnowledge.BARREL_DRAGON);
        if (barrel != null && !oppMons.isEmpty()) {
            return activateIdle(barrel);
        }

        // 1c) Thousand Knives (千把刀, PP4) & Mystic Box (死之魔术箱, PP4): targeted monster removal!
        CmdEntry knives = findActivatable(p, RpgAiCardKnowledge.THOUSAND_KNIVES);
        if (knives != null && !oppMons.isEmpty()) {
            return activateIdle(knives);
        }
        CmdEntry mysticBox = findActivatable(p, RpgAiCardKnowledge.MYSTIC_BOX);
        if (mysticBox != null && !oppMons.isEmpty() && !myMons.isEmpty()) {
            RpgAiDuelState.CardSlot myWeakest = getWeakestFaceUpMonster(0);
            int giveVal = myWeakest != null ? myWeakest.effectiveCombatValue(state.eraEstimatedFaceDownDef) : 9999;
            // Worth trading when we destroy an opponent threat stronger than the weakest monster we hand over
            if (oppStrongestThreat >= Math.max(giveVal + 400, state.eraTypicalLowerAtk)
                    || (oppMons.size() == 1 && oppStrongestThreat >= myEffectiveBest)) {
                return activateIdle(mysticBox);
            }
        }

        // Pre-evaluate Fissure (destroys opponent's LOWEST-ATK face-up monster):
        // Hold Fissure if our field/hand already beats over that target in battle (save Fissure for
        // threats we can't run over, high-DEF face-up walls, lethal clears, or M2 after battle!).
        CmdEntry fissure = findActivatable(p, RpgAiCardKnowledge.FISSURE);
        boolean fissureWorthIt = false;
        if (fissure != null && oppHasFaceUp) {
            boolean targetBeatsOrTiesUs = oppWeakestFaceUpThreat >= myEffectiveBest;
            boolean singleBlockerLethal = oppMons.size() == 1 && clearForLethal;
            boolean stallClear = (isExodiaStyle() || isBurnStyle()) && oppWeakestFaceUpThreat >= state.eraTypicalLowerAtk;
            fissureWorthIt = targetBeatsOrTiesUs || singleBlockerLethal || stallClear;
        }

        // 1d) Resource conservation: when opponent has ONLY 1 monster and it is face-up,
        //     ALWAYS fire Fissure BEFORE Raigeki / Dark Hole! It achieves the exact same 1-for-1
        //     clear while conserving strictly superior multi-kill / anti-set board wipes.
        if (fissureWorthIt && oppMons.size() == 1 && oppHasFaceUp) {
            return activateIdle(fissure);
        }

        // 2) Raigeki: one-sided wipe — preserve unless it earns real value (multi-kill, answers a face-up
        //    threat we can't beat in battle, protects a Boss/big direct push from a lone Set monster, or
        //    secures immediate lethal!). NEVER waste Limited Raigeki on a lone Set monster when we have
        //    NO real attack follow-up (e.g. only Set Sangan/Witch on board & in hand, or under Swords / M2),
        //    nor under active Tornado Wall when we already control strong beaters (0 face damage anyway)!
        boolean loneFaceDown = oppMons.size() == 1 && oppHasFaceDown && !oppHasFaceUp;
        boolean liveRelinquishedRitual = findActivatable(p, RpgAiCardKnowledge.BLACK_ILLUSION_RITUAL) != null
                && state.getFreeMainMzoneCount(0) > 0;
        int myFollowUpAtk = state.getTotalFaceUpAtk(0) + myBestInHand;
        CmdEntry raigeki = findActivatable(p, RpgAiCardKnowledge.RAIGEKI);
        if (raigeki != null) {
            boolean worthIt;
            if (oppMons.size() == 1 && liveRelinquishedRitual && !clearForLethal) {
                // Prefer Ritual Summoning Relinquished to absorb the lone monster cleanly (no Flip/GY trigger + equip shield!)
                worthIt = false;
            } else if (loneFaceDown) {
                if (oppTornadoWall && countMyStrongFaceUpMonsters() >= 2) {
                    worthIt = false;
                } else {
                    worthIt = clearForLethal
                            || (canAttackThisTurn && !oppTornadoWall && flipMonstersExist && myEffectiveBest >= state.eraBossAtk)
                            || (canAttackThisTurn && !oppTornadoWall && myFollowUpAtk >= 2500);
                }
            } else {
                worthIt = oppMons.size() >= 2
                        || oppStrongestThreat >= myEffectiveBest
                        || (flipMonstersExist && oppHasFaceDown && canAttackThisTurn && !oppTornadoWall && myEffectiveBest >= state.eraBossAtk)
                        || clearForLethal
                        || ((isExodiaStyle() || isBurnStyle()) && oppStrongestAtk >= state.eraTypicalLowerAtk);
            }
            if (worthIt) {
                return activateIdle(raigeki);
            }
        }

        // 2b) Makiu, the Magical Mist (魔雾雨): forfeits Battle Phase this turn, destroys all opp monsters
        //     with DEF <= our chosen Summoned Skull / Thunder monster's ATK!
        //     Fire when it wipes >= 2 opp monsters OR answers a threat we can't beat in battle (e.g. Blue-Eyes 3000/2500!)
        //     and does NOT throw away immediate battle lethal!
        CmdEntry makiu = findActivatable(p, RpgAiCardKnowledge.MAKIU);
        if (makiu != null && !state.isMain2() && !clearForLethal) {
            int makiuAtk = getBestMakiuSourceAtk();
            if (makiuAtk > 0) {
                int kills = 0;
                boolean killsUnbeatable = false;
                for (RpgAiDuelState.CardSlot om : oppMons) {
                    if (om.isFaceUp() && om.def <= makiuAtk) {
                        kills++;
                        if (om.effectiveCombatValue(state.eraEstimatedFaceDownDef) >= myEffectiveBest) {
                            killsUnbeatable = true;
                        }
                    }
                }
                if (kills >= 2 || killsUnbeatable) {
                    return activateIdle(makiu);
                }
            }
        }

        // 2c) Soul Exchange (灵魂交错, EX-R): sacrifice opponent's monster for our Tribute Summon (skips BP)
        CmdEntry soulEx = findActivatable(p, RpgAiCardKnowledge.SOUL_EXCHANGE);
        if (soulEx != null && !state.isMain2() && !clearForLethal && hasTributeMonsterInMyHand()
                && oppStrongestThreat >= myEffectiveBest) {
            return activateIdle(soulEx);
        }

        // 2d) Riryoku (原力, DM4): halve opponent's strongest face-up monster and add it to ours for combat/lethal!
        CmdEntry riryoku = findActivatable(p, RpgAiCardKnowledge.RIRYOKU);
        if (riryoku != null && canAttackThisTurn && oppHasFaceUp && !myMons.isEmpty()
                && (oppStrongestThreat >= myBestOnField || clearForLethal)) {
            return activateIdle(riryoku);
        }

        // 3) Dark Hole: STRICT anti-self-sabotage + resource conservation check!
        //    - NEVER blow up our own advantage or impenetrable DEF walls!
        //    - Don't waste Dark Hole on a single weak/face-down monster when we have no follow-up or
        //      when Relinquished can cleanly absorb that lone monster instead!
        CmdEntry darkHole = findActivatable(p, RpgAiCardKnowledge.DARK_HOLE);
        if (darkHole != null
                && !(oppMons.size() == 1 && liveRelinquishedRitual && !clearForLethal)
                && shouldActivateDarkHole(myMons, oppMons, myBestOnField, myBestInHand,
                oppStrongestThreat, flipMonstersExist, clearForLethal, canAttackThisTurn)) {
            return activateIdle(darkHole);
        }

        // 4) Fissure (fallback when opponent has 2+ monsters and we don't have / can't use board wipes)
        if (fissureWorthIt) {
            return activateIdle(fissure);
        }

        // 5) Tribute to the Doomed: costs a discard (-1), so ONLY use against threats we can't beat over
        //    in battle (or for immediate lethal / pre-errata Exodia Sangan discard combo / Sinister Serpent free fodder)!
        //    Never go -1 discarding for a lone Set monster when we have no real attack follow-up!
        CmdEntry ttd = findActivatable(p, RpgAiCardKnowledge.TRIBUTE_TO_THE_DOOMED);
        if (ttd != null && canSafelyDiscard(1)) {
            boolean hasFreeSerpent = state.hasCardInHand(RpgAiCardKnowledge.SINISTER_SERPENT);
            boolean exodiaDiscardCombo = isExodiaStyle() && state.isPreErrataSanganEra() && hasSearcherInHand();
            boolean bigThreat;
            if (loneFaceDown) {
                bigThreat = clearForLethal
                        || exodiaDiscardCombo
                        || (canAttackThisTurn && (myEffectiveBest >= state.eraBossAtk
                        || (hasFreeSerpent && myFollowUpAtk >= state.eraTypicalLowerAtk)));
            } else {
                bigThreat = oppStrongestThreat >= myEffectiveBest
                        || (oppMons.size() == 1 && clearForLethal)
                        || (hasFreeSerpent && oppStrongestThreat >= state.eraTypicalLowerAtk)
                        || exodiaDiscardCombo;
            }
            if (bigThreat) {
                return activateIdle(ttd);
            }
        }

        // 6) Time Wizard: only gamble when genuinely behind on board and backfire risk is acceptable!
        CmdEntry timeWiz = findActivatable(p, RpgAiCardKnowledge.TIME_WIZARD);
        if (timeWiz != null && shouldActivateTimeWizardOnField(false)) {
            return activateIdle(timeWiz);
        }

        return null;
    }

    /**
     * When AI has no monsters on field or in hand and opponent has 2+ monsters, checks whether
     * stealing opponent's strongest face-up ATK monster actually lets it kill, crash-trade,
     * or safely probe another opponent monster.
     */
    private boolean canBestStealableMonsterActAgainstRemainingOpp(List<RpgAiDuelState.CardSlot> oppMons) {
        if (oppMons.size() < 2) return false;
        boolean oppHasLordOfD = hasFaceUpMonsterCode(1, RpgAiCardKnowledge.LORD_OF_D);
        RpgAiDuelState.CardSlot bestSteal = null;
        int bestAtk = 0;
        for (RpgAiDuelState.CardSlot m : oppMons) {
            if (oppHasLordOfD && isFaceUpDragon(m)) continue;
            if (m.isFaceUp() && m.atk > bestAtk) {
                bestAtk = m.atk;
                bestSteal = m;
            }
        }
        if (bestSteal == null || bestAtk <= 0) return false;
        int faceDownThreshold = Math.max(900, state.eraEstimatedFaceDownDef + 100);
        for (RpgAiDuelState.CardSlot other : oppMons) {
            if (other == bestSteal) continue;
            if (other.isFaceUp() && other.isAttackPos() && bestAtk >= other.atk) return true;
            if (other.isFaceUp() && other.isDefensePos() && bestAtk > other.def) return true;
            if (other.isFaceDown() && bestAtk >= faceDownThreshold) return true;
        }
        return false;
    }

    /**
     * Simulates stealing the highest-priority legal target (respecting Lord of D.'s Dragon targeting
     * immunity) and checks whether AI will actually have at least one profitable attack (or direct attack)
     * against the remaining opponent board after the steal. Prevents wasting Change of Heart when an
     * unbreakable face-up DEF wall (e.g. 2000 DEF Mystical Elf) or untargetable Blue-Eyes still blocks
     * every attacker!
     */
    private boolean canAttackAfterStealingLegalTarget(List<RpgAiDuelState.CardSlot> oppMons,
                                                      int myBestAtk,
                                                      boolean faceUpOnly) {
        if (oppMons.isEmpty()) return false;
        boolean oppHasLordOfD = hasFaceUpMonsterCode(1, RpgAiCardKnowledge.LORD_OF_D);
        boolean flipEra = state.currentTimelineDate.compareTo("1999-05-27") >= 0;
        boolean hasSacrificeOutlet = hasFaceUpMonsterOnField(0, RpgAiCardKnowledge.CANNON_SOLDIER)
                || hasFaceUpMonsterOnField(0, RpgAiCardKnowledge.CATAPULT_TURTLE)
                || hasTributeMonsterInMyHand();
        int myTargetScoreBest = Math.max(state.getStrongestAtk(0), state.getBestPlayableHandMonsterAtk());
        int oppMonCount = oppMons.size();
        RpgAiDuelState.CardSlot chosen = null;
        int chosenScore = Integer.MIN_VALUE;
        for (RpgAiDuelState.CardSlot m : oppMons) {
            if (faceUpOnly && m.isFaceDown()) continue;
            if (oppHasLordOfD && isFaceUpDragon(m)) continue;
            int sc = scoreChangeOfHeartCandidate(m, oppMonCount, hasSacrificeOutlet, myTargetScoreBest, flipEra);
            if (sc > chosenScore) {
                chosenScore = sc;
                chosen = m;
            }
        }
        if (chosen == null) return false;
        int stolenAtk = chosen.isFaceUp() ? Math.max(0, chosen.atk) : 0;
        if (oppMons.size() == 1) {
            return myBestAtk > 0 || stolenAtk > 0;
        }
        int faceDownThreshold = Math.max(900, state.eraEstimatedFaceDownDef + 100);
        for (RpgAiDuelState.CardSlot other : oppMons) {
            if (other == chosen) continue;
            if (other.isFaceUp() && other.isAttackPos()) {
                if (myBestAtk > other.atk || stolenAtk >= other.atk) return true;
                if (stolenAtk > 0 && (other.atk - stolenAtk) < state.lp[0] - 1500) return true;
            } else if (other.isFaceUp() && other.isDefensePos()) {
                if (myBestAtk > other.def || stolenAtk > other.def) return true;
            } else {
                if (myBestAtk >= faceDownThreshold || stolenAtk >= Math.min(1000, faceDownThreshold)) return true;
            }
        }
        return false;
    }

    private boolean hasFaceUpMonsterCode(int localPlayer, int code) {
        for (RpgAiDuelState.CardSlot m : state.getMonsters(localPlayer)) {
            if (m.isFaceUp() && m.code == code) return true;
        }
        return false;
    }

    private boolean isFaceUpDragon(RpgAiDuelState.CardSlot m) {
        if (m == null || !m.isFaceUp()) return false;
        int race = m.race != 0 ? m.race : state.getCardRaceMask(m.code);
        return (race & 0x2000) != 0;
    }

    private boolean hasOppFaceUpFusionMonster() {
        for (RpgAiDuelState.CardSlot m : state.getMonsters(1)) {
            if (!m.isFaceUp()) continue;
            if ((m.type & 0x40) != 0) return true; // TYPE_FUSION
            RpgCard c = state.lookupCard(m.code);
            if (c != null && "fusion".equalsIgnoreCase(c.frameType)) return true;
        }
        return false;
    }

    private int getBestMakiuSourceAtk() {
        int best = 0;
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (!m.isFaceUp()) continue;
            int race = m.race != 0 ? m.race : state.getCardRaceMask(m.code);
            if (m.code == RpgAiCardKnowledge.SUMMONED_SKULL || (race & 0x1000) != 0) { // Summoned Skull or Thunder
                int atk = (m.atk > 0 || m.statsQueried) ? m.atk : state.getCardBaseAtk(m.code);
                if (atk > best) best = atk;
            }
        }
        return best;
    }

    private RpgAiDuelState.CardSlot getWeakestFaceUpMonster(int localPlayer) {
        RpgAiDuelState.CardSlot weakest = null;
        int minAtk = Integer.MAX_VALUE;
        for (RpgAiDuelState.CardSlot m : state.getMonsters(localPlayer)) {
            if (m.isFaceUp()) {
                int atk = Math.max(0, m.atk);
                if (weakest == null || atk < minAtk) {
                    minAtk = atk;
                    weakest = m;
                }
            }
        }
        return weakest;
    }

    /**
     * Returns the highest DEF among AI's own Defense-Position monsters (both face-up and AI's
     * own known face-down walls like Mystical Elf / Spirit of the Harp / Giant Soldier of Stone).
     */
    private int getStrongestOwnDefWall() {
        int best = 0;
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (m.isDefensePos()) {
                int d = (m.def > 0 || m.statsQueried) ? m.def : state.getCardBaseDef(m.code);
                if (d > best) best = d;
            }
        }
        return best;
    }

    /**
     * Decides whether Dark Hole is genuinely advantageous (never self-sabotaging, and conserving
     * Dark Hole when our monster in hand cleanly beats over a lone weak opponent monster).
     */
    boolean shouldActivateDarkHole(List<RpgAiDuelState.CardSlot> myMons,
                                   List<RpgAiDuelState.CardSlot> oppMons,
                                   int myBestOnField,
                                   int myBestInHand,
                                   int oppStrongestThreat,
                                   boolean flipMonstersExist,
                                   boolean clearForLethal,
                                   boolean canAttackThisTurn) {
        if (oppMons.isEmpty()) return false;

        // If we already have monsters on field, NEVER blow up our own advantage or impenetrable DEF walls!
        if (!myMons.isEmpty()) {
            int myBestDefWall = getStrongestOwnDefWall();
            int oppStrongestAtk = state.getStrongestAtk(1);
            // If we control an impenetrable DEF wall that opponent's attackers cannot break, do NOT self-nuke!
            if (myBestDefWall >= state.eraWallDefThreshold
                    && oppStrongestAtk <= myBestDefWall
                    && oppMons.size() < myMons.size() + 2) {
                return false;
            }
            // Check if all our monsters are expendable (e.g., Sangan/Witch or weak < eraTypicalLowerAtk)
            int myValuableCount = 0;
            for (RpgAiDuelState.CardSlot m : myMons) {
                int mAtk = (m.atk > 0 || m.statsQueried) ? m.atk : state.getCardBaseAtk(m.code);
                int mDef = (m.def > 0 || m.statsQueried) ? m.def : state.getCardBaseDef(m.code);
                int myVal = m.isFaceUp()
                        ? Math.max(mAtk, mDef)
                        : Math.max(m.effectiveCombatValue(state.eraEstimatedFaceDownDef), mDef);
                if (!RpgAiCardKnowledge.isSearcherMonster(m.code)
                        && myVal >= state.eraTypicalLowerAtk) {
                    myValuableCount++;
                }
            }
            int myBestBoardPresence = Math.max(myBestOnField, myBestDefWall);
            // If we have valuable monsters and are NOT strictly outclassed, hold Dark Hole!
            if (myValuableCount > 0) {
                boolean oppLonePassiveDefWall = oppMons.size() == 1
                        && oppMons.get(0).isFaceUp()
                        && oppMons.get(0).isDefensePos()
                        && oppStrongestAtk <= myBestBoardPresence;
                // NEVER go 2-for-1 blowing up our own valuable beater + Dark Hole just to clear a lone
                // passive DEF wall (e.g. Aqua Madoor 1200/2000) that cannot even attack over our monster!
                if (oppLonePassiveDefWall && !clearForLethal) {
                    return false;
                }
                // In Main Phase 2, we cannot follow up with attacks: never self-nuke our own board if
                // opponent's face-up ATK cannot threaten our monster and opponent isn't swarming us!
                if (state.isMain2() && oppStrongestAtk <= myBestBoardPresence
                        && oppMons.size() < myMons.size() + 2) {
                    return false;
                }
                boolean strictlyOutclassed = oppStrongestThreat > myBestBoardPresence;
                boolean heavilyOutnumbered = oppMons.size() >= myMons.size() + 2;
                if (!strictlyOutclassed && !heavilyOutnumbered) {
                    return false;
                }
            }
            // If opponent only controls 1 face-up monster and our hand summon / Monster Reborn can
            // already beat over it cleanly in battle, preserve our own monster(s) and conserve Dark Hole!
            if (oppMons.size() == 1 && oppMons.get(0).isFaceUp() && myBestInHand > oppStrongestThreat
                    && myBestInHand < state.lp[1]) {
                return false;
            }
            // Even with weak monsters, don't blow up our own board unless opponent has a real threat
            if (oppStrongestThreat < Math.max(state.eraTopLowerAtk, myBestInHand) && oppMons.size() <= myMons.size()) {
                return false;
            }
            return true;
        }

        // Our monster zone is EMPTY -> Dark Hole is effectively a one-sided wipe.
        // Still conserve it unless it hits 2+ monsters, answers a face-up monster our hand can't beat,
        // clears a post-Vol.3 Flip threat before our Boss attacks, or secures immediate lethal!
        if (oppMons.size() >= 2) return true;
        if (clearForLethal) return true;
        boolean loneFaceDown = oppMons.size() == 1 && oppMons.get(0).isFaceDown();
        if (loneFaceDown) {
            // NEVER burn Limited Dark Hole 1-for-1 on a lone face-down monster when we cannot even
            // follow up with a Boss/high-ATK attack (e.g. empty hand attackers or locked by Swords/Messenger)!
            return canAttackThisTurn && !hasOpponentActiveTornadoWall()
                    && ((flipMonstersExist && myBestInHand >= state.eraBossAtk) || myBestInHand >= 2500);
        }
        if (oppStrongestThreat >= myBestInHand) return true;
        if ((isExodiaStyle() || isBurnStyle()) && oppStrongestThreat >= state.eraTypicalLowerAtk) return true;
        return false;
    }

    /**
     * Computes the strongest immediate attacker ATK available via playable revival Spells
     * (Monster Reborn / Premature Burial) or intrinsic Special Summons (excluding Toons that
     * suffer summoning sickness on the turn they are summoned).
     */
    private int getBestPlayableReviveOrSpSummonAtk(IdleCmdPrompt p) {
        if (state.getFreeMainMzoneCount(0) <= 0) return 0;
        int best = 0;
        if (findActivatable(p, RpgAiCardKnowledge.MONSTER_REBORN) != null) {
            best = Math.max(best, state.getBestGraveMonsterAtk());
        }
        if (state.lp[0] > 1200 && state.getFreeMainSzoneCount(0) >= 1
                && findActivatable(p, RpgAiCardKnowledge.PREMATURE_BURIAL) != null) {
            best = Math.max(best, getBestMyGraveMonsterAtk());
        }
        for (CmdEntry sp : p.spSummonable) {
            if (RpgAiCardKnowledge.isToonMonster(sp.code)) continue;
            best = Math.max(best, state.getCardBaseAtk(sp.code));
        }
        return best;
    }

    /**
     * Evaluates whether an on-field Time Wizard should activate its coin-toss board wipe.
     * Enforces:
     * <ul>
     *   <li>NEVER activate when the opponent controls 0 monsters (0% upside, 50% self-wipe + burn!).</li>
     *   <li>In Master Rule 1 summon-response priority ({@code MSG_SELECT_CHAIN}), defer to Main Phase
     *       when a guaranteed non-gamble removal spell (Raigeki / Fissure / Dark Hole) is already playable.</li>
     *   <li>NEVER risk blowing up our own stronger monster(s) when our board already beats the opponent's threat.</li>
     *   <li>Avoid suicidal backfire ({@code sum(myFaceUpAtk)/2 >= lp[0]}) unless opponent already threatens lethal.</li>
     * </ul>
     */
    boolean shouldActivateTimeWizardOnField(boolean deferToCleanHandRemoval) {
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        if (oppMons.isEmpty()) {
            return false;
        }
        List<RpgAiDuelState.CardSlot> myMons = state.getMonsters(0);
        if (deferToCleanHandRemoval && hasGuaranteedRemovalInHand(myMons, oppMons)) {
            return false;
        }

        int myBestOnField = state.getStrongestAtk(0);
        int oppStrongestThreat = state.getStrongestThreatValue(1);
        int oppTotalAtk = state.getTotalFaceUpAtk(1);

        int backfireSum = 0;
        int otherStrongMyMons = 0;
        boolean skippedOneTimeWizard = false;
        for (RpgAiDuelState.CardSlot m : myMons) {
            if (m.isFaceUp() && m.atk > 0) {
                backfireSum += m.atk;
            }
            if (!skippedOneTimeWizard && m.code == RpgAiCardKnowledge.TIME_WIZARD) {
                skippedOneTimeWizard = true;
                continue;
            }
            if (!RpgAiCardKnowledge.isSearcherMonster(m.code)
                    && m.effectiveCombatValue(state.eraEstimatedFaceDownDef) >= state.eraTypicalLowerAtk) {
                otherStrongMyMons++;
            }
        }
        int backfireDamage = backfireSum / 2;

        int estNextTurnDamage = Math.max(0, oppTotalAtk - myBestOnField);
        boolean facingLethalNextTurn = oppTotalAtk >= state.lp[0]
                && (myMons.size() < oppMons.size() || estNextTurnDamage >= state.lp[0]);
        if (backfireDamage >= state.lp[0] && !facingLethalNextTurn) {
            return false;
        }

        // Never risk blowing up our own dominating board when we already beat opponent's threats!
        if (myBestOnField >= oppStrongestThreat && otherStrongMyMons > 0) {
            if (oppMons.size() < myMons.size() + 2 || oppStrongestThreat < state.eraTypicalLowerAtk) {
                return false;
            }
        }

        boolean outclassed = oppStrongestThreat > myBestOnField;
        boolean outnumberedWithOnlyWeakBoard = oppMons.size() >= myMons.size() + 1
                && otherStrongMyMons == 0
                && oppStrongestThreat >= state.eraTypicalLowerAtk;
        boolean heavilyOutnumbered = oppMons.size() >= myMons.size() + 2
                && oppTotalAtk >= state.getTotalFaceUpAtk(0);
        return outclassed || outnumberedWithOnlyWeakBoard || heavilyOutnumbered;
    }

    private boolean hasGuaranteedRemovalInHand(List<RpgAiDuelState.CardSlot> myMons,
                                               List<RpgAiDuelState.CardSlot> oppMons) {
        if (state.getFreeMainSzoneCount(0) <= 0) return false;
        if (state.hasCardInHand(RpgAiCardKnowledge.RAIGEKI)) return true;
        if (state.hasCardInHand(RpgAiCardKnowledge.FISSURE) && getWeakestFaceUpMonster(1) != null) {
            return true;
        }
        if (state.hasCardInHand(RpgAiCardKnowledge.DARK_HOLE)) {
            int myStrong = 0;
            for (RpgAiDuelState.CardSlot m : myMons) {
                if (m.code != RpgAiCardKnowledge.TIME_WIZARD
                        && !RpgAiCardKnowledge.isSearcherMonster(m.code)
                        && m.effectiveCombatValue(state.eraEstimatedFaceDownDef) >= state.eraTypicalLowerAtk) {
                    myStrong++;
                }
            }
            if (myStrong == 0 && !oppMons.isEmpty()) return true;
        }
        return false;
    }

    /**
     * Evaluates whether committing Time Wizard (500/400) face-up via Normal Summon or Flip Summon
     * to gamble on its board-wipe effect is tactically justified right now.
     */
    private boolean shouldCommitTimeWizardForGamble(int bestOtherSummonAtk) {
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        if (oppMons.isEmpty()) return false;

        List<RpgAiDuelState.CardSlot> myMons = state.getMonsters(0);
        int myBestOnField = state.getStrongestAtk(0);
        int myBestCombat = Math.max(myBestOnField, bestOtherSummonAtk);
        int oppStrongestFaceUpAtk = state.getStrongestAtk(1);
        int oppStrongestFaceUpDef = state.getStrongestFaceUpDef(1);
        int oppStrongestKnown = Math.max(oppStrongestFaceUpAtk, oppStrongestFaceUpDef);
        int oppTotalAtk = state.getTotalFaceUpAtk(1);

        // Compute backfire damage once Time Wizard (500 ATK) is face-up on field
        int backfireSum = 500;
        int strongMyMons = 0;
        for (RpgAiDuelState.CardSlot m : myMons) {
            if (m.isFaceUp() && m.atk > 0) {
                backfireSum += m.atk;
            }
            if (!RpgAiCardKnowledge.isSearcherMonster(m.code)
                    && m.effectiveCombatValue(state.eraEstimatedFaceDownDef) >= state.eraTypicalLowerAtk) {
                strongMyMons++;
            }
        }
        int backfireDamage = backfireSum / 2;
        int estNextTurnDamage = Math.max(0, oppTotalAtk - myBestOnField);
        boolean facingLethalNextTurn = oppTotalAtk >= state.lp[0]
                && (myMons.size() < oppMons.size() || estNextTurnDamage >= state.lp[0]);
        if (backfireDamage >= state.lp[0] && !facingLethalNextTurn) {
            return false;
        }

        // Only commit Time Wizard from hand/face-down against a real unbeatable face-up threat
        // or a multi-monster opponent swarm when we have no strong board/beater answer.
        boolean oppHasUnbeatableFaceUp = oppStrongestKnown > 0 && oppStrongestKnown > myBestCombat;
        boolean oppSwarm = oppMons.size() >= myMons.size() + 2
                && strongMyMons == 0
                && oppMons.size() >= 2;
        return oppHasUnbeatableFaceUp || oppSwarm;
    }

    private Integer tryFlipSummon(IdleCmdPrompt p) {
        if (p.reposable.isEmpty()) return null;
        int oppMons = state.getMonsters(1).size();
        int oppBackrow = state.getSpellTraps(1).size();
        boolean oppTornadoWall = hasOpponentActiveTornadoWall();

        // Check whether flipping face-down positive-ATK monsters secures immediate lethal or low-LP open-board closeout
        // (e.g. face-down Cyber-Stein 700 / Sangan 1000 / Witch 1100 vs opponent empty board & 300 LP,
        // or 1-blocker overkill lethal like Dark Elf 2000 over 1200 + Cyber-Stein 700 >= 1100 LP!).
        boolean canAttackNow = canAttackInBattlePhase(p) && !state.isMain2()
                && !state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT);
        if (canAttackNow && !oppTornadoWall) {
            int faceUpAtkTotal = state.getTotalFaceUpAtk(0);
            int safeFlipAtkSum = 0;
            CmdEntry firstSafeFlip = null;
            for (CmdEntry e : p.reposable) {
                RpgAiDuelState.CardSlot slot = state.getCard(0, e.location, e.sequence);
                if (slot == null || !slot.isFaceDown()) continue;
                int code = slot.code != 0 ? slot.code : e.code;
                if (oppMons == 0 && (code == RpgAiCardKnowledge.MAN_EATER_BUG
                        || code == RpgAiCardKnowledge.HANE_HANE
                        || code == RpgAiCardKnowledge.PENGUIN_SOLDIER)) {
                    continue; // would destroy/bounce our own monster on an empty opponent board!
                }
                if (code == RpgAiCardKnowledge.MORPHING_JAR
                        && isExodiaStyle() && state.getUniqueExodiaPiecesInHand().size() >= 2) {
                    continue;
                }
                int atk = state.getCardBaseAtk(code);
                if (atk > 0) {
                    if (oppMons > 0 && canMonsterAttackScoreImmediateLethal(code, atk, false, true)) {
                        return reposIdle(e); // Immediate single-hit combat lethal over weak ATK opp monster!
                    }
                    safeFlipAtkSum += atk;
                    if (firstSafeFlip == null) firstSafeFlip = e;
                }
            }
            if (firstSafeFlip != null) {
                if (oppMons == 0 && (faceUpAtkTotal + safeFlipAtkSum) >= state.lp[1]) {
                    return reposIdle(firstSafeFlip); // Immediate open-board lethal!
                }
                if (oppMons == 1) {
                    RpgAiDuelState.CardSlot soleOpp = state.getMonsters(1).get(0);
                    int myBestFaceUp = state.getStrongestAtk(0);
                    if (soleOpp != null && soleOpp.isFaceUp() && soleOpp.isAttackPos()
                            && myBestFaceUp > soleOpp.atk) {
                        int overkillDmg = (myBestFaceUp - soleOpp.atk) + (faceUpAtkTotal - myBestFaceUp);
                        if (overkillDmg + safeFlipAtkSum >= state.lp[1]) {
                            return reposIdle(firstSafeFlip); // Overkill + direct attack lethal!
                        }
                    }
                }
            }
        }

        boolean canDisposeFlipped = hasUsableTributeSummonCandidate(p)
                || hasFaceUpMonsterOnField(0, RpgAiCardKnowledge.CANNON_SOLDIER)
                || hasFaceUpMonsterOnField(0, RpgAiCardKnowledge.CATAPULT_TURTLE);

        for (CmdEntry e : p.reposable) {
            RpgAiDuelState.CardSlot slot = state.getCard(0, e.location, e.sequence);
            if (slot == null || !slot.isFaceDown()) continue;
            int code = slot.code != 0 ? slot.code : e.code;

            if (code == RpgAiCardKnowledge.MAGICIAN_OF_FAITH) {
                boolean hasWallBreakerInGy = oppTornadoWall && hasBackrowRemovalSpellInMyGrave();
                if (hasWallBreakerInGy) return reposIdle(e);
                if (state.hasGoodSpellInMyGrave()) {
                    int bestGySpellScore = getBestSpellRecoveryScoreInMyGrave();
                    // At critical low LP without immediate Tribute disposal, only expose 300 ATK
                    // Magician of Faith to recover a truly high-impact Spell (score >= 80).
                    if (state.lp[0] <= 1500 && !canDisposeFlipped && bestGySpellScore < 80) {
                        continue;
                    }
                    // Against a stronger face-up opponent attacker (e.g. 2000 ATK Dark Elf), don't
                    // flip-summon 300 ATK Magician of Faith into 1700+ free battle damage just to
                    // grab a currently dead/low-value Spell (e.g. Delinquent Duo vs 0-1 opp hand):
                    // keeping it face-down absorbs the attack for 0 LP damage and STILL flips!
                    int oppFaceUpAtk = state.getStrongestAtk(1);
                    if (!canDisposeFlipped && oppFaceUpAtk >= 1500
                            && state.getStrongestAtk(0) < oppFaceUpAtk
                            && bestGySpellScore < 60) {
                        continue;
                    }
                    return reposIdle(e);
                }
                continue;
            }
            if (code == RpgAiCardKnowledge.MASK_OF_DARKNESS) {
                if (state.hasGoodTrapInMyGrave()) return reposIdle(e);
                continue;
            }
            if (code == RpgAiCardKnowledge.MAN_EATER_BUG
                    || code == RpgAiCardKnowledge.HANE_HANE
                    || code == RpgAiCardKnowledge.PENGUIN_SOLDIER) {
                if (shouldFlipRemovalMonster(code, p, canAttackNow, oppTornadoWall, canDisposeFlipped)) {
                    return reposIdle(e);
                }
                continue;
            }
            if (code == RpgAiCardKnowledge.ARMED_NINJA
                    || code == RpgAiCardKnowledge.REAPER_OF_THE_CARDS
                    || code == RpgAiCardKnowledge.TRAP_MASTER) {
                if (oppBackrow >= 1) return reposIdle(e);
                continue;
            }
            if (code == RpgAiCardKnowledge.SKELENGEL || code == RpgAiCardKnowledge.NEEDLE_WORM) {
                return reposIdle(e);
            }
            if (code == RpgAiCardKnowledge.SPEAR_CRETIN) {
                boolean hasMillReviveInGy = hasCodeInMyGrave(RpgAiCardKnowledge.NEEDLE_WORM)
                        || hasCodeInMyGrave(RpgAiCardKnowledge.CYBER_JAR)
                        || hasCodeInMyGrave(RpgAiCardKnowledge.MORPHING_JAR)
                        || hasCodeInMyGrave(RpgAiCardKnowledge.MAGICIAN_OF_FAITH);
                if (hasMillReviveInGy && (isMillStyle() || isFlipStyle()) && state.lp[0] > 2000) {
                    return reposIdle(e);
                }
                continue;
            }
            if (code == RpgAiCardKnowledge.TIME_WIZARD) {
                if (shouldCommitTimeWizardForGamble(0)) return reposIdle(e);
                continue;
            }
            if (code == RpgAiCardKnowledge.MORPHING_JAR) {
                int myHand = state.hand[0].size();
                int oppHand = state.hand[1].size();
                int myDeck = state.deckCount[0];
                int oppDeck = state.deckCount[1];
                if (isExodiaStyle() && state.getUniqueExodiaPiecesInHand().size() >= 2) {
                    continue; // NEVER discard our Exodia pieces!
                }
                // Instant win: we survive the 5-card draw while opponent decks out during resolution!
                if (myDeck >= 5 && oppDeck < 5) {
                    return reposIdle(e);
                }
                // Hard self-deck-out guard: drawing 5 with <= 5 cards in deck kills us immediately or next turn!
                if (myDeck <= 5) {
                    continue;
                }
                boolean facingLethalNow = state.getTotalFaceUpAtk(1) >= state.lp[0]
                        && state.getStrongestAtk(1) > state.getStrongestAtk(0);
                // Losing a deck-out race (e.g. 8 vs 15 in a Mill mirror): flipping Morphing Jar accelerates
                // our own deck-out (8->3 vs 15->10) and discards our asymmetric mill tools like Needle Worm!
                if (myDeck <= 10 && myDeck < oppDeck && !(myHand == 0 && facingLethalNow)) {
                    continue;
                }
                if (isMillStyle()) {
                    // If holding Needle Worm with a free M-zone and not comfortably ahead in deck count,
                    // don't discard Needle Worm to a symmetric Morphing Jar before setting Needle Worm!
                    if (state.hasCardInHand(RpgAiCardKnowledge.NEEDLE_WORM)
                            && !state.normalSummonedThisTurn
                            && state.getFreeMainMzoneCount(0) > 0
                            && myDeck <= oppDeck + 2) {
                        continue;
                    }
                    // Mill / Anti-Exodia Morphing Jar: flip whenever opponent holds cards or our hand is small!
                    if (oppHand >= 2 || myHand <= 3) return reposIdle(e);
                    continue;
                }
                if (myHand <= 2 || myHand < oppHand) {
                    return reposIdle(e);
                }
                continue;
            }
            if (code == RpgAiCardKnowledge.CYBER_JAR) {
                int myDeck = state.deckCount[0];
                int oppDeck = state.deckCount[1];
                if (myDeck <= 5) {
                    continue; // Never self-deck-out on Cyber Jar's 5-card excavation!
                }
                if (isUnderMillPressure() && myDeck <= 10 && myDeck < oppDeck) {
                    continue; // Never accelerate own deck-out while behind in a Mill race!
                }
                int oppStrongest = state.getStrongestThreatValue(1);
                int myStrongest = state.getStrongestAtk(0);
                boolean losingBoard = (oppStrongest > myStrongest && oppStrongest >= 1500)
                        || (oppMons >= state.getMonsters(0).size() + 2);
                boolean millAdvantageFlip = isMillStyle() && myDeck >= 10 && myDeck > oppDeck + 2
                        && state.getMonsters(0).size() <= 2;
                boolean millBoardReset = isMillStyle() && myDeck >= 12 && myDeck >= oppDeck
                        && hasFaceUpMonsterOnField(0, RpgAiCardKnowledge.SPEAR_CRETIN);
                if (losingBoard || millAdvantageFlip || millBoardReset || (state.hand[0].size() <= 1 && myDeck >= 12)) {
                    return reposIdle(e);
                }
                continue;
            }
            // Normal face-down monster: flip to ATK in Main 1 only if we can actually attack profitably
            // and we are not prematurely exposing a pure high-DEF wall (e.g. Giant Soldier 1300/2000)
            // for non-lethal chip damage! On an open board with low opponent LP, close out aggressively!
            int atk = state.getCardBaseAtk(code);
            int def = state.getCardBaseDef(code);
            boolean isStolen = slot.isStolenFromOpponent();
            if (canAttackNow && !oppTornadoWall && oppMons == 0 && !isExodiaStyle() && !isMillStyle()
                    && atk >= 700 && (state.lp[1] <= 1500 || atk * 2 >= state.lp[1])) {
                return reposIdle(e);
            }
            // Under Messenger of Peace (blocks >= 1500 ATK), actively flip <1500 ATK beaters
            // (Mystic Tomato 1400, Witch 1100, Sangan 1000, Giant Soldier 1300) to punch through the lock!
            boolean messengerActive = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MESSENGER_OF_PEACE)
                    || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
            if (messengerActive && canAttackNow && !oppTornadoWall
                    && !isExodiaStyle() && !isMillStyle() && !isBurnStyle()
                    && atk >= 1000 && atk < 1500
                    && canMonsterAttackProfitably(atk, isStolen)) {
                return reposIdle(e);
            }
            // Flip-summon Sangan (1000) / Witch of the Black Forest (1100) to push free direct damage
            // when dominating a board with 0 face-up enemy threats and 0 enemy backrow!
            if (canAttackNow && !oppTornadoWall && !isExodiaStyle() && !isMillStyle() && !isBurnStyle()
                    && state.lp[0] >= 3500
                    && (code == RpgAiCardKnowledge.SANGAN || code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST)
                    && (oppBackrow == 0 || state.lp[1] <= 3000)) {
                boolean oppHasFaceUp = false;
                for (RpgAiDuelState.CardSlot om : state.getMonsters(1)) {
                    if (om != null && om.isFaceUp()) {
                        oppHasFaceUp = true;
                        break;
                    }
                }
                if (!oppHasFaceUp && (oppMons == 0
                        || (oppMons == 1 && state.getStrongestAtk(0) >= state.eraTypicalLowerAtk))) {
                    return reposIdle(e);
                }
            }
            int minAtk = isStolen ? 1 : state.eraTypicalLowerAtk;
            if (canAttackInBattlePhase(p) && atk >= minAtk
                    && !shouldKeepHighDefWallInDefense(atk, def, isStolen)
                    && canMonsterAttackProfitably(atk, isStolen)) {
                return reposIdle(e);
            }
        }
        return null;
    }

    /**
     * Evaluates whether Flip-Summoning Man-Eater Bug (450/600), Hane-Hane (450/500), or
     * Penguin Soldier (750/500) into face-up Attack Position is tactically safe and worthwhile.
     * Prevents:
     * <ul>
     *   <li>Self-destructing/self-bouncing on an empty opponent board.</li>
     *   <li>Exposing a 450–750 ATK Attack-Position target at critical low LP (e.g. 750 LP) when we
     *       cannot Tribute/dispose of it or win this turn and opponent has no unbeatable face-up threat.</li>
     *   <li>Wasting Flip removal on a lone Set monster under opponent's active Tornado Wall when we
     *       already control strong beaters (save it for actual boss threats like Fortress Whale!).</li>
     * </ul>
     */
    private boolean shouldFlipRemovalMonster(int code, IdleCmdPrompt p, boolean canAttackNow,
                                             boolean oppTornadoWall, boolean canDisposeFlipped) {
        // In Mill decks, Penguin Soldier's killer combo is bouncing OUR OWN face-up spent Needle Worm
        // back to hand to re-Set and mill 5 again (even if opponent has 0 threatening beaters)!
        if (code == RpgAiCardKnowledge.PENGUIN_SOLDIER && isMillStyle()
                && hasFaceUpMonsterOnField(0, RpgAiCardKnowledge.NEEDLE_WORM)
                && state.lp[0] > 2000) {
            return true;
        }
        List<RpgAiDuelState.CardSlot> oppList = state.getMonsters(1);
        if (oppList.isEmpty()) {
            return false; // CRITICAL: NEVER flip Man-Eater Bug on an empty opponent board!
        }
        int myAtk = state.getCardBaseAtk(code);
        int removableCount = (code == RpgAiCardKnowledge.PENGUIN_SOLDIER) ? 2 : 1;
        boolean canLethalThisTurn = !oppTornadoWall && canAttackNow
                && oppList.size() <= removableCount
                && (state.getTotalFaceUpAtk(0) + getBestPlayableSummonAtk(p) + myAtk >= state.lp[1]);
        if (canLethalThisTurn) {
            return true;
        }

        int myBestOtherCombat = Math.max(state.getStrongestAtk(0),
                Math.max(getBestPlayableSummonAtk(p), getBestPlayableReviveOrSpSummonAtk(p)));
        boolean oppHasFaceUp = false;
        int oppStrongestFaceUpThreat = 0;
        for (RpgAiDuelState.CardSlot om : oppList) {
            if (om != null && om.isFaceUp()) {
                oppHasFaceUp = true;
                int v = om.effectiveCombatValue(state.eraEstimatedFaceDownDef);
                if (v > oppStrongestFaceUpThreat) {
                    oppStrongestFaceUpThreat = v;
                }
            }
        }
        boolean oppHasUnbeatableFaceUp = oppHasFaceUp
                && oppStrongestFaceUpThreat >= state.eraTypicalLowerAtk
                && oppStrongestFaceUpThreat >= myBestOtherCombat;
        boolean oppThreatensLethal = state.getTotalFaceUpAtk(1) >= state.lp[0];
        if (oppHasUnbeatableFaceUp || oppThreatensLethal) {
            return true;
        }

        // Low-LP exposure guard: Flip Summoning leaves this monster in Attack Position for the entire
        // opponent turn (cannot manually switch to DEF on the same turn). If LP is low enough that a
        // standard Lv4 beater attacking our 450–750 ATK monster would kill us, hold it safely in Set DEF!
        int lowLpThreshold = Math.max(1800, state.eraTopLowerAtk - myAtk + 300);
        if (!canDisposeFlipped && myAtk <= 800 && state.lp[0] <= lowLpThreshold) {
            return false;
        }

        // Under active Tornado Wall (0 battle damage to opponent), don't waste a Set Man-Eater Bug /
        // Hane-Hane on a lone face-down monster when we already have strong beaters on board!
        if (oppTornadoWall && !oppHasFaceUp && !canDisposeFlipped
                && state.getStrongestAtk(0) >= state.eraTypicalLowerAtk) {
            return false;
        }
        return true;
    }

    private boolean hasBackrowRemovalSpellInMyGrave() {
        for (RpgAiDuelState.CardSlot c : state.grave[0]) {
            if (c != null && isBackrowRemovalSpell(c.code)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Disposes of temporarily stolen face-down monsters (via Change of Heart / Brain Control)
     * before End Phase when they were not consumed by a Tribute Summon or Cannon Soldier:
     * <ul>
     *   <li>Flipping a stolen Man-Eater Bug on an empty opponent board forces it to self-destruct,
     *       simultaneously wasting its Flip effect and denying the opponent free Tribute fodder.</li>
     *   <li>Flipping a stolen Hane-Hane / Penguin Soldier bounces itself back to the opponent's hand
     *       (denying free board Tribute fodder and wasting the live Flip threat).</li>
     *   <li>Flipping other stolen face-down Flip/wall monsters (except Morphing Jar or unsafe
     *       backrow-destroyers when only AI has backrow) wastes their Flip effect before returning.</li>
     * </ul>
     * Runs ONLY in Main Phase 2 or in Main Phase 1 when Battle Phase cannot be used to attack,
     * after all Tribute Summons and utility sacrifices have already been evaluated.
     */
    private Integer tryDisposeStolenFaceDownMonsters(IdleCmdPrompt p) {
        if (p.reposable.isEmpty()) return null;
        if (canAttackInBattlePhase(p) && hasProfitableAttackAvailable()) return null;

        int oppBackrow = state.getSpellTraps(1).size();
        int myBackrow = state.getSpellTraps(0).size();

        for (CmdEntry e : p.reposable) {
            RpgAiDuelState.CardSlot slot = state.getCard(0, e.location, e.sequence);
            if (slot == null || !slot.isFaceDown() || !slot.isStolenFromOpponent()) continue;
            int code = slot.code != 0 ? slot.code : e.code;

            // Never blindly trigger symmetric hand-resetting Flip effects like Morphing Jar
            if (code == RpgAiCardKnowledge.MORPHING_JAR) continue;

            // Mandatory S/T destroyers: only flip if opponent has backrow or AI has no backrow to blow up
            if (code == RpgAiCardKnowledge.ARMED_NINJA
                    || code == RpgAiCardKnowledge.REAPER_OF_THE_CARDS
                    || code == RpgAiCardKnowledge.TRAP_MASTER) {
                if (oppBackrow >= 1 || myBackrow == 0) {
                    return reposIdle(e);
                }
                continue;
            }

            // Man-Eater Bug (self-destructs!), Hane-Hane / Penguin Soldier (self-bounces!),
            // Magician of Faith / Mask of Darkness / other stolen face-down monsters: flip before End Phase!
            return reposIdle(e);
        }
        return null;
    }

    /**
     * Returns true when paying 5000 LP for Cyber-Stein is tactically sound:
     * must have LP > 5000, free Monster Zone, and an upcoming Battle Phase this turn
     * (NEVER on Turn 1 going first, NEVER in Main Phase 2, and NEVER while locked by
     * Swords of Revealing Light / Gravity Bind / Messenger of Peace / Waboku!).
     */
    private boolean shouldActivateCyberSteinNow() {
        if (state.lp[0] <= 5000 || state.getFreeMainMzoneCount(0) <= 0) {
            return false;
        }
        if (state.turnCount <= 1 || state.isMain2()) {
            return false;
        }
        if (state.oppWabokuActivatedThisTurn
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.NIGHTMARES_STEELCAGE)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.GRAVITY_BIND)
                || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.GRAVITY_BIND)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE)
                || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MESSENGER_OF_PEACE)) {
            return false;
        }
        return true;
    }

    private Integer trySpecialSummonsAndCombos(IdleCmdPrompt p) {
        // 1) Cyber-Stein (恶魔科学怪人): pay 5000 LP for Blue-Eyes Ultimate (4500) / Black Skull (3200)!
        CmdEntry stein = findActivatable(p, RpgAiCardKnowledge.CYBER_STEIN);
        if (stein != null && shouldActivateCyberSteinNow()) {
            return activateIdle(stein);
        }

        // 2) Flute of Summoning Dragon (呼龙笛, EX): drop Blue-Eyes / Dragons from hand when Lord of D. is out!
        CmdEntry flute = findActivatable(p, RpgAiCardKnowledge.FLUTE_OF_SUMMONING_DRAGON);
        if (flute != null && state.getFreeMainMzoneCount(0) > 0 && hasDragonInHand()) {
            return activateIdle(flute);
        }

        // 3) Polymerization (融合)
        CmdEntry poly = findActivatable(p, RpgAiCardKnowledge.POLYMERIZATION);
        if (poly != null && state.getFreeMainMzoneCount(0) > 0) {
            return activateIdle(poly);
        }

        boolean messengerActiveSp = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MESSENGER_OF_PEACE)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE);

        // 3.5) Ritual Spells (Fortress Whale's Oath, Black Luster Ritual, Black Magic Ritual, Black Illusion Ritual)
        //      — must run here instead of tryMonsterRemoval so beatstick Rituals summon even on empty opp board,
        //      EXCEPT Black Illusion Ritual (Relinquished, 0/0) MUST NEVER summon onto an empty opponent board!
        for (CmdEntry e : p.activatable) {
            if (RpgAiCardKnowledge.RITUAL_SPELLS.contains(e.code)) {
                if (e.code == RpgAiCardKnowledge.BLACK_ILLUSION_RITUAL && state.getMonsters(1).isEmpty()) {
                    continue;
                }
                return activateIdle(e);
            }
        }

        // 3.6) Elegant Egotist (万华镜-华丽的分身): Special Summon Harpie Lady Sisters when Harpie Lady is on field!
        CmdEntry egotist = findActivatable(p, RpgAiCardKnowledge.ELEGANT_EGOTIST);
        if (egotist != null && state.getFreeMainMzoneCount(0) > 0) {
            return activateIdle(egotist);
        }

        // 3.7) Toon World (卡通世界): only pay 1000 LP when we actually hold a playable Toon monster in hand!
        //      Under Messenger of Peace, only pay 1000 LP if we hold Toon Mermaid (1400 < 1500) to attack under the lock.
        CmdEntry toonWorld = findActivatable(p, RpgAiCardKnowledge.TOON_WORLD);
        if (toonWorld != null && state.lp[0] > 2000
                && !state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.TOON_WORLD)) {
            boolean hasUsableToonInHand = false;
            int myMonCount = state.getMonsters(0).size();
            for (RpgAiDuelState.CardSlot hc : state.hand[0]) {
                if (hc == null || !RpgAiCardKnowledge.isToonMonster(hc.code)) continue;
                int toonAtk = state.getCardBaseAtk(hc.code);
                if (messengerActiveSp && toonAtk >= 1500 && state.getStrongestAtk(1) < 1500) {
                    continue; // >=1500 Toon would be paralyzed under Messenger of Peace!
                }
                int tributesNeeded = state.tributesNeededForLevel(state.getCardLevel(hc.code));
                if (myMonCount >= tributesNeeded) {
                    hasUsableToonInHand = true;
                    break;
                }
            }
            if (hasUsableToonInHand) {
                return activateIdle(toonWorld);
            }
        }

        // 3.8) Magical Labyrinth (迷宫变化): equip onto face-up Labyrinth Wall, then trigger its S/T Ignition to summon Wall Shadow (1600/3000)!
        CmdEntry magLab = findActivatable(p, RpgAiCardKnowledge.MAGICAL_LABYRINTH);
        if (magLab != null && state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.LABYRINTH_WALL)) {
            return activateIdle(magLab);
        }

        // 4) Any intrinsic Special Summon (spSummonable)
        //    Under Messenger of Peace, skip sacrificing monsters to Special Summon paralyzed >=1500 Toons!
        if (!p.spSummonable.isEmpty()) {
            List<CmdEntry> eligibleSp = new ArrayList<>();
            for (CmdEntry e : p.spSummonable) {
                int spAtk = state.getCardBaseAtk(e.code);
                int spTributes = state.tributesNeededForLevel(state.getCardLevel(e.code));
                if (messengerActiveSp && RpgAiCardKnowledge.isToonMonster(e.code)
                        && spAtk >= 1500 && spTributes > 0 && state.getStrongestAtk(1) < 1500) {
                    continue;
                }
                eligibleSp.add(e);
            }
            CmdEntry bestSp = pickHighestAtkEntry(eligibleSp);
            if (bestSp != null) return (bestSp.index << 16) + 1;
        }

        // 5) Monster Reborn (死者苏生) & Premature Burial (过早的埋葬, CA)
        CmdEntry reborn = findActivatable(p, RpgAiCardKnowledge.MONSTER_REBORN);
        boolean isPremature = false;
        if (reborn == null && state.lp[0] > 1200 && state.getFreeMainSzoneCount(0) >= 1) {
            reborn = findActivatable(p, RpgAiCardKnowledge.PREMATURE_BURIAL);
            isPremature = (reborn != null);
        }
        if (reborn != null && state.getFreeMainMzoneCount(0) > 0) {
            int bestGraveAtk = isPremature ? getBestMyGraveMonsterAtk() : state.getBestGraveMonsterAtk();
            int bestGraveDef = getBestGraveMonsterDef(!isPremature);
            boolean hasSearcherInGrave = hasCodeInMyGrave(RpgAiCardKnowledge.SANGAN)
                    || hasCodeInMyGrave(RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST);
            boolean hasSteinInGrave = isFusionStyle() && state.lp[0] > 5000
                    && hasCodeInMyGrave(RpgAiCardKnowledge.CYBER_STEIN);
            boolean styleSearcherNeed = (isExodiaStyle() || isDarkVirusStyle() || isBurnStyle()) && hasSearcherInGrave;
            boolean worthIt = bestGraveAtk >= state.eraTopLowerAtk
                    || (bestGraveAtk >= state.eraTypicalLowerAtk && state.getMonsters(0).isEmpty())
                    || hasSteinInGrave
                    || styleSearcherNeed;
            // Under opponent's active Tornado Wall, battle damage to opponent is 0: don't burn
            // Monster Reborn just to over-extend a 3rd/4th beater into Dark Hole when we already
            // dominate the board with >=2 strong face-up monsters (unless reviving Jinzo to shut off
            // Tornado Wall itself, or reviving Cyber-Stein / Exodia/Burn/Virus searchers)!
            boolean hasJinzoInGrave = hasCodeInMyGrave(RpgAiCardKnowledge.JINZO)
                    || (!isPremature && hasCodeInOppGrave(RpgAiCardKnowledge.JINZO));
            if (worthIt && hasOpponentActiveTornadoWall()
                    && !hasJinzoInGrave && !hasSteinInGrave && !styleSearcherNeed
                    && countMyStrongFaceUpMonsters() >= 2
                    && state.getStrongestAtk(0) >= state.getStrongestThreatValue(1)) {
                worthIt = false;
            }
            // Don't waste Monster Reborn / Premature Burial to revive a monster that loses in BOTH ATK
            // and DEF to opponent's stronger face-up attacker (e.g. reviving 1800/1600 into 2000 Dark Elf)
            // when we already have a monster or settable blocker, have no Tribute boss / Equip combo to
            // overcome it, and cannot cleanly attack another opponent monster with the revived body!
            int oppStrongestFaceUpAtk = state.getStrongestAtk(1);
            if (worthIt && oppStrongestFaceUpAtk > 0
                    && !hasJinzoInGrave && !hasSteinInGrave && !styleSearcherNeed
                    && state.getStrongestAtk(0) < oppStrongestFaceUpAtk) {
                int maxHandEquipBonus = getMaxGeneralHandEquipBonus();
                boolean canBeatOrWallOpp = (bestGraveAtk + maxHandEquipBonus >= oppStrongestFaceUpAtk)
                        || (bestGraveDef >= oppStrongestFaceUpAtk);
                boolean canAttackAnotherTarget = canAttackInBattlePhase(p)
                        && canMonsterWinAttackCleanly(bestGraveAtk);
                boolean hasTributePayoff = hasTributeMonsterInMyHand();
                boolean myBoardEmpty = state.getMonsters(0).isEmpty();
                boolean survivalEmergency = myBoardEmpty
                        && (state.getTotalFaceUpAtk(1) >= state.lp[0]
                        || (p.msetable.isEmpty() && p.summonable.isEmpty()));
                if (!canBeatOrWallOpp && !canAttackAnotherTarget && !hasTributePayoff && !survivalEmergency) {
                    worthIt = false;
                }
            }
            // Under active Messenger of Peace (blocks >= 1500 ATK attacks) or opponent's Swords of
            // Revealing Light (blocks ALL attacks), don't waste Monster Reborn / Premature Burial to
            // revive a paralyzed high-ATK beatstick (e.g. Red-Eyes 2400 into Needle Worm 750) when we
            // have no immediate defensive emergency and no non-battle utility payoff (Jinzo / Stein /
            // Exodia-Burn-Virus searcher / Cannon Soldier / Catapult Turtle). Hold it for after the lock!
            boolean messengerActive = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MESSENGER_OF_PEACE)
                    || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
            boolean oppSwordsActive = state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT);
            boolean revivedLockedOut = (oppSwordsActive)
                    || (messengerActive && bestGraveAtk >= 1500);
            boolean hasUtilityBurnInGrave = hasCodeInMyGrave(RpgAiCardKnowledge.CANNON_SOLDIER)
                    || hasCodeInMyGrave(RpgAiCardKnowledge.CATAPULT_TURTLE);
            if (worthIt && revivedLockedOut
                    && !hasJinzoInGrave && !hasSteinInGrave && !styleSearcherNeed && !hasUtilityBurnInGrave) {
                boolean urgentWallNeeded = state.getMonsters(0).isEmpty()
                        && (oppStrongestFaceUpAtk >= 1500
                        || state.getTotalFaceUpAtk(1) >= state.lp[0]);
                if (!urgentWallNeeded) {
                    worthIt = false;
                }
            }
            if (worthIt) {
                return activateIdle(reborn);
            }
        }

        // 6) Dark Magic Curtain (黑魔术的幕帘, PP4): pay half LP to Special Summon Dark Magician (2500) from Deck!
        CmdEntry curtain = findActivatable(p, RpgAiCardKnowledge.DARK_MAGIC_CURTAIN);
        if (curtain != null && state.lp[0] >= 2000 && state.getFreeMainMzoneCount(0) > 0) {
            return activateIdle(curtain);
        }

        // 7) The Shallow Grave (过浅的墓穴, CA): revive Flip monster / Sangan / Witch face-down (huge in Mill/Flip/Exodia)
        CmdEntry shallow = findActivatable(p, RpgAiCardKnowledge.THE_SHALLOW_GRAVE);
        if (shallow != null && state.getFreeMainMzoneCount(0) > 0) {
            boolean hasGoodFaceDownRevive = hasFlipOrSearcherInMyGrave();
            if (hasGoodFaceDownRevive && (isMillStyle() || isFlipStyle() || isExodiaStyle()
                    || state.getMonsters(0).isEmpty())) {
                return activateIdle(shallow);
            }
        }

        // 8) Insect Barrier (昆虫障壁, TB): lock opponent's Insects (especially after Parasite Paracide!)
        CmdEntry insectBarrier = findActivatable(p, RpgAiCardKnowledge.INSECT_BARRIER);
        if (insectBarrier != null && !state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.INSECT_BARRIER)
                && state.getFreeMainSzoneCount(0) >= 2 && hasOppFaceUpInsect()) {
            return activateIdle(insectBarrier);
        }

        return null;
    }

    private int getBestMyGraveMonsterAtk() {
        int best = 0;
        for (RpgAiDuelState.CardSlot c : state.grave[0]) {
            if (c == null) continue;
            RpgCard card = state.lookupCard(c.code);
            if (card != null && card.isMonster() && !RpgAiCardKnowledge.isExodiaPiece(c.code)) {
                int atk = Math.max(c.atk, card.atk);
                if (atk > best) best = atk;
            }
        }
        return best;
    }

    private int getBestGraveMonsterDef(boolean includeOpp) {
        int best = 0;
        int limit = includeOpp ? 2 : 1;
        for (int p = 0; p < limit; p++) {
            for (RpgAiDuelState.CardSlot c : state.grave[p]) {
                if (c == null) continue;
                RpgCard card = state.lookupCard(c.code);
                if (card != null && card.isMonster() && !RpgAiCardKnowledge.isExodiaPiece(c.code)) {
                    int def = Math.max(c.def, card.def);
                    if (def > best) best = def;
                }
            }
        }
        return best;
    }

    private int getMaxGeneralHandEquipBonus() {
        int best = 0;
        for (RpgAiDuelState.CardSlot c : state.hand[0]) {
            if (c == null) continue;
            if (RpgAiCardKnowledge.isEquipSpell(c.code) && c.code != RpgAiCardKnowledge.SNATCH_STEAL) {
                int b = RpgAiCardKnowledge.getEquipAtkBonus(c.code);
                if (b > best) best = b;
            }
        }
        return best;
    }

    private boolean hasFlipOrSearcherInMyGrave() {
        for (RpgAiDuelState.CardSlot c : state.grave[0]) {
            if (c != null && (RpgAiCardKnowledge.isFlipMonster(c.code)
                    || RpgAiCardKnowledge.isSearcherMonster(c.code))) {
                return true;
            }
        }
        return false;
    }

    private boolean hasOppFaceUpInsect() {
        for (RpgAiDuelState.CardSlot m : state.getMonsters(1)) {
            if (m.isFaceUp()) {
                int race = m.race != 0 ? m.race : state.getCardRaceMask(m.code);
                if ((race & 0x800) != 0) return true; // RACE_INSECT
            }
        }
        return false;
    }

    private boolean hasDragonInHand() {
        for (RpgAiDuelState.CardSlot c : state.hand[0]) {
            if (c == null) continue;
            int race = c.race != 0 ? c.race : state.getCardRaceMask(c.code);
            if ((race & 0x2000) != 0) return true; // Dragon
        }
        return false;
    }

    private Integer tryNormalSummonOrSet(IdleCmdPrompt p) {
        if (p.summonable.isEmpty() && p.msetable.isEmpty()) return null;

        int oppStrongest = state.getStrongestThreatValue(1);
        int oppStrongestFaceUpAtk = state.getStrongestAtk(1);
        int myStrongestOnField = state.getStrongestAtk(0);
        boolean myBoardEmpty = state.getMonsters(0).isEmpty();
        boolean oppBoardEmpty = state.getMonsters(1).isEmpty();
        boolean hasBoardAdvantage = oppBoardEmpty || myStrongestOnField >= oppStrongest;
        boolean hasStolen = state.hasStolenMonsterOnMyField();

        // Special case: Fusion deck with Cyber-Stein in hand on a battle-eligible Main 1 turn -> summon Cyber-Stein!
        // NEVER drop Cyber-Stein on Turn 1 (no Battle Phase) or under Swords/Waboku lock!
        if (isFusionStyle() && shouldActivateCyberSteinNow() && state.getFreeMainMzoneCount(0) >= 2) {
            boolean riskyLowLpIntoBackrow = state.lp[0] <= 6000 && countFaceDownBackrow(1) > 0
                    && state.getTotalFaceUpAtk(1) < state.lp[0]
                    && (p.summonable.size() > 1 || p.msetable.size() > 1);
            if (!riskyLowLpIntoBackrow) {
                for (CmdEntry e : p.summonable) {
                    if (e.code == RpgAiCardKnowledge.CYBER_STEIN) {
                        return e.index << 16;
                    }
                }
            }
        }

        // Special case: EX Kaiba combo — Lord of D. + Flute of Summoning Dragon + Dragon in hand!
        if (state.hasCardInHand(RpgAiCardKnowledge.FLUTE_OF_SUMMONING_DRAGON)
                && hasDragonInHand()
                && state.getFreeMainMzoneCount(0) >= 2) {
            for (CmdEntry e : p.summonable) {
                if (e.code == RpgAiCardKnowledge.LORD_OF_D) {
                    return e.index << 16;
                }
            }
        }

        // Special case: Yugi iconic combo — Kuriboh + Multiply (create a wall of Defense Kuriboh Tokens!)
        if (state.hasCardInHand(RpgAiCardKnowledge.MULTIPLY)
                && state.getFreeMainMzoneCount(0) >= 3
                && state.getFreeMainSzoneCount(0) >= 1
                && (myBoardEmpty || oppStrongestFaceUpAtk > myStrongestOnField)) {
            for (CmdEntry e : p.summonable) {
                if (e.code == RpgAiCardKnowledge.KURIBOH) {
                    return e.index << 16;
                }
            }
        }

        // Classic 1999 OCG tactic ("落穴踏み" / Trap Hole Baiting):
        // When opponent has face-down Spell/Trap(s) and we hold BOTH a Boss/Tribute monster AND a
        // 1000+ ATK non-tribute beater, probe the set backrow with the lower beater first instead of
        // walking Dark Magician / Gaia / Blue-Eyes / Summoned Skull straight into Trap Hole!
        boolean oppHasSetBackrow = countFaceDownBackrow(1) > 0;
        int bestBossAtk = 0;
        int bestBaitAtk = 0;
        boolean hasBossOrTribute = false;
        if (oppHasSetBackrow && !hasStolen && !isExodiaStyle() && !isBurnStyle()) {
            for (CmdEntry e : p.summonable) {
                int atk = state.getCardBaseAtk(e.code);
                int def = state.getCardBaseDef(e.code);
                int lv = state.getCardLevel(e.code);
                int tributes = state.tributesNeededForLevel(lv);
                if (atk >= state.eraBossAtk || tributes > 0) {
                    hasBossOrTribute = true;
                    bestBossAtk = Math.max(bestBossAtk, atk);
                } else if (tributes == 0
                        && !RpgAiCardKnowledge.isFlipMonster(e.code)
                        && !RpgAiCardKnowledge.isExodiaPiece(e.code)
                        && !RpgAiCardKnowledge.isSearcherMonster(e.code)
                        && atk >= 1000 && atk < state.eraBossAtk && atk >= def) {
                    bestBaitAtk = Math.max(bestBaitAtk, atk);
                }
            }
        }
        boolean canAttackThisTurn = canAttackInBattlePhase(p);
        boolean oppTornadoWall = hasOpponentActiveTornadoWall();
        boolean bossWouldBeLethal = oppBoardEmpty && canAttackThisTurn && !oppTornadoWall
                && (state.getTotalFaceUpAtk(0) + bestBossAtk >= state.lp[1]);
        boolean preferTrapHoleBait = oppHasSetBackrow
                && hasBossOrTribute
                && bestBaitAtk >= 1000
                && !bossWouldBeLethal
                && oppStrongestFaceUpAtk <= Math.max(bestBaitAtk, myStrongestOnField)
                && (state.lp[0] > 2500 || oppStrongestFaceUpAtk <= bestBaitAtk);

        // 5th Monster Zone discipline: when AI already dominates with 4 monsters on field,
        // avoid clogging the final monster zone with a non-lethal redundant Normal/Vanilla monster
        // (keeps the slot open for Flip/utility monsters, Change of Heart / Monster Reborn, and plays around board wipes).
        int freeMzone = state.getFreeMainMzoneCount(0);
        boolean reserveLastMonsterZone = (freeMzone == 1) && hasBoardAdvantage;
        // Under opponent's active Tornado Wall (0 battle damage), once we already control >=2 strong
        // face-up monsters dominating the board, avoid over-extending extra vanillas/walls into Dark Hole!
        // Still allow Jinzo, burn outlets, Tribute upgrades, and wall-breaker search/recovery engines.
        boolean holdOverextensionVsTornadoWall = oppTornadoWall && hasBoardAdvantage
                && countMyStrongFaceUpMonsters() >= 2
                && !hasStolen
                && state.hand[0].size() <= 6;
        boolean hasSettableFlipOrUtility = false;
        if (reserveLastMonsterZone) {
            for (CmdEntry e : p.msetable) {
                if (RpgAiCardKnowledge.isFlipMonster(e.code)
                        || RpgAiCardKnowledge.isSearcherMonster(e.code)) {
                    hasSettableFlipOrUtility = true;
                    break;
                }
            }
        }

        // Evaluate best Normal Summon candidate
        int bestOtherSummonAtk = getBestNonTimeWizardSummonAtk(p);
        CmdEntry bestSummon = null;
        int bestSummonScore = Integer.MIN_VALUE;
        for (CmdEntry e : p.summonable) {
            int score = scoreNormalSummon(e, oppStrongest, oppStrongestFaceUpAtk, myStrongestOnField,
                    oppBoardEmpty, hasBoardAdvantage, hasStolen, canAttackThisTurn, bestOtherSummonAtk);
            if (preferTrapHoleBait && score > 0) {
                int atk = state.getCardBaseAtk(e.code);
                int def = state.getCardBaseDef(e.code);
                int tributes = state.tributesNeededForLevel(state.getCardLevel(e.code));
                if (atk >= state.eraBossAtk || tributes > 0) {
                    // Hold Boss/Tribute behind the bait beater when probing opponent's set backrow
                    score -= 1900;
                } else if (tributes == 0 && atk >= 1000 && atk < state.eraBossAtk && atk >= def
                        && !RpgAiCardKnowledge.isFlipMonster(e.code)
                        && !RpgAiCardKnowledge.isSearcherMonster(e.code)) {
                    score += 450;
                }
            }
            if ((reserveLastMonsterZone || holdOverextensionVsTornadoWall) && score >= 0) {
                int atk = state.getCardBaseAtk(e.code);
                int tributes = state.tributesNeededForLevel(state.getCardLevel(e.code));
                boolean isLethalSummon = oppBoardEmpty && canAttackThisTurn && !oppTornadoWall
                        && (state.getTotalFaceUpAtk(0) + atk >= state.lp[1]);
                boolean isKeyEffectMonster = e.code == RpgAiCardKnowledge.CYBER_STEIN
                        || e.code == RpgAiCardKnowledge.LORD_OF_D
                        || e.code == RpgAiCardKnowledge.CANNON_SOLDIER
                        || e.code == RpgAiCardKnowledge.CATAPULT_TURTLE
                        || e.code == RpgAiCardKnowledge.JINZO
                        || e.code == RpgAiCardKnowledge.BARREL_DRAGON
                        || e.code == RpgAiCardKnowledge.TIME_WIZARD;
                if (tributes == 0 && !isLethalSummon && !isKeyEffectMonster
                        && !RpgAiCardKnowledge.isFlipMonster(e.code)
                        && !RpgAiCardKnowledge.isSearcherMonster(e.code)) {
                    if (holdOverextensionVsTornadoWall || hasSettableFlipOrUtility || atk <= myStrongestOnField) {
                        score = -200;
                    }
                }
            }
            if (score > bestSummonScore) {
                bestSummonScore = score;
                bestSummon = e;
            }
        }

        // Evaluate best Monster Set candidate
        CmdEntry bestSet = null;
        int bestSetScore = Integer.MIN_VALUE;
        for (CmdEntry e : p.msetable) {
            int score = scoreMonsterSet(e, oppStrongest, oppStrongestFaceUpAtk, myStrongestOnField,
                    myBoardEmpty, oppBoardEmpty, hasBoardAdvantage, canAttackThisTurn);
            if (holdOverextensionVsTornadoWall && score >= 0) {
                boolean isWallBreakEngine = e.code == RpgAiCardKnowledge.MAGICIAN_OF_FAITH
                        || e.code == RpgAiCardKnowledge.SANGAN
                        || e.code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST
                        || e.code == RpgAiCardKnowledge.MORPHING_JAR
                        || e.code == RpgAiCardKnowledge.SKELENGEL
                        || e.code == RpgAiCardKnowledge.ARMED_NINJA
                        || e.code == RpgAiCardKnowledge.TRAP_MASTER
                        || e.code == RpgAiCardKnowledge.REAPER_OF_THE_CARDS;
                if (!isWallBreakEngine) {
                    score = -200;
                }
            } else if (reserveLastMonsterZone && score >= 0) {
                boolean isUsefulSet = RpgAiCardKnowledge.isFlipMonster(e.code)
                        || RpgAiCardKnowledge.isSearcherMonster(e.code)
                        || e.code == RpgAiCardKnowledge.WALL_OF_ILLUSION
                        || (isDarkVirusStyle() && !state.hasDarkVirusTributeOnMyField()
                        && hasCrushCardVirusReady() && isDarkVirusFodder(e.code));
                if (!isUsefulSet) {
                    score = -200;
                }
            }
            if (score > bestSetScore) {
                bestSetScore = score;
                bestSet = e;
            }
        }

        if (bestSummon == null && bestSet == null) return null;
        if (bestSummonScore < 0 && bestSetScore < 0) return null;

        if (bestSummon != null && bestSummonScore >= bestSetScore) {
            int bestTributes = state.tributesNeededForLevel(state.getCardLevel(bestSummon.code));
            if (bestTributes > 0 && canAttackThisTurn
                    && shouldDeferTributeSummonToMain2(bestSummon, bestTributes)) {
                deferredTributeToMain2Turn = state.turnCount;
                return null;
            }
            return bestSummon.index << 16;
        }
        if (bestSet != null) {
            return (bestSet.index << 16) + 3;
        }
        return null;
    }

    /**
     * Pro Yu-Gi-Oh! fundamental ("Attack first, Tribute Summon in Main Phase 2"):
     * When in Main Phase 1 with Battle Phase available, checks whether attacking with our current
     * face-up ATK monsters BEFORE tributing deals strictly more guaranteed battle damage than
     * Tribute Summoning immediately in Main Phase 1 (e.g., two 1900 ATK Gemini Elves dealing
     * 3800 direct damage before tributing both for 3000 ATK Blue-Eyes White Dragon in Main 2!).
     */
    private boolean shouldDeferTributeSummonToMain2(CmdEntry tributeEntry, int tributesNeeded) {
        if (tributeEntry == null || tributesNeeded <= 0) return false;
        if (state.isMain2() || state.turnCount <= 1) return false;
        if (state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)) return false;
        if (hasOpponentActiveTornadoWall()) return false;

        List<RpgAiDuelState.CardSlot> myMons = new ArrayList<>(state.getMonsters(0));
        if (myMons.size() < tributesNeeded) return false;

        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        // Only defer when all opponent monsters are face-up (or opponent field is empty) so attacks
        // cannot hit an unknown face-down Man-Eater Bug / high-DEF wall and lose our tributes before M2.
        for (RpgAiDuelState.CardSlot om : oppMons) {
            if (!om.isFaceUp()) return false;
        }

        // Rank our monsters in the exact order chooseSelectTribute sacrifices them:
        // stolen opponent monsters first -> Sangan/Witch -> lowest ATK.
        Collections.sort(myMons, (a, b) -> {
            int pa = tributeSacrificeRank(a);
            int pb = tributeSacrificeRank(b);
            if (pa != pb) return Integer.compare(pb, pa);
            return Integer.compare(getSlotEffectiveAtk(a), getSlotEffectiveAtk(b));
        });

        List<Integer> attackersNow = new ArrayList<>();
        List<Integer> attackersAfter = new ArrayList<>();
        for (int i = 0; i < myMons.size(); i++) {
            RpgAiDuelState.CardSlot m = myMons.get(i);
            if (m.isFaceUp() && m.isAttackPos()) {
                int atk = getSlotEffectiveAtk(m);
                attackersNow.add(atk);
                if (i >= tributesNeeded) {
                    attackersAfter.add(atk);
                }
            }
        }
        if (attackersNow.isEmpty()) return false;

        int tributeEffectiveAtk = state.getCardBaseAtk(tributeEntry.code)
                + getBestHandEquipBonusFor(tributeEntry.code);
        attackersAfter.add(tributeEffectiveAtk);

        int[] simNow = simulateCleanBattleDamage(attackersNow, oppMons);
        int[] simAfter = simulateCleanBattleDamage(attackersAfter, oppMons);
        int dmgNow = simNow[0];
        int remainingOppNow = simNow[1];
        int dmgAfter = simAfter[0];
        int remainingOppAfter = simAfter[1];

        // If our current board leaves an opponent monster alive that the Tribute monster could kill,
        // summon the Tribute monster immediately in M1 to clear that threat.
        if (remainingOppNow > remainingOppAfter) {
            return false;
        }
        return dmgNow > dmgAfter;
    }

    private int tributeSacrificeRank(RpgAiDuelState.CardSlot slot) {
        if (slot.isStolenFromOpponent()) return 3;
        if (RpgAiCardKnowledge.isSearcherMonster(slot.code)) return 2;
        return 1;
    }

    private int getSlotEffectiveAtk(RpgAiDuelState.CardSlot slot) {
        return (slot.atk > 0 || slot.statsQueried) ? slot.atk : state.getCardBaseAtk(slot.code);
    }

    /**
     * Deterministic battle simulation assuming only clean kills (myAtk > oppThreat so no attacker dies)
     * and direct attacks once all opponent monsters are cleared.
     * Returns {@code {totalDamage, remainingOpponentMonsters}}.
     */
    private int[] simulateCleanBattleDamage(List<Integer> attackerAtks, List<RpgAiDuelState.CardSlot> oppFaceUp) {
        List<Integer> pool = new ArrayList<>(attackerAtks);
        Collections.sort(pool); // smallest first so weakest capable monster clears each blocker
        int totalDmg = 0;
        int remainingOpp = 0;

        if (!oppFaceUp.isEmpty()) {
            List<RpgAiDuelState.CardSlot> targets = new ArrayList<>(oppFaceUp);
            // Prioritize killing highest-ATK face-up threats first
            Collections.sort(targets, (a, b) -> {
                int va = a.isAttackPos() ? a.atk : a.def;
                int vb = b.isAttackPos() ? b.atk : b.def;
                return Integer.compare(vb, va);
            });
            for (RpgAiDuelState.CardSlot opp : targets) {
                int needed = opp.isAttackPos() ? opp.atk : opp.def;
                int pickIdx = -1;
                for (int i = 0; i < pool.size(); i++) {
                    if (pool.get(i) > needed) {
                        pickIdx = i;
                        break;
                    }
                }
                if (pickIdx >= 0) {
                    int usedAtk = pool.remove(pickIdx);
                    if (opp.isAttackPos()) {
                        totalDmg += (usedAtk - opp.atk);
                    }
                } else {
                    remainingOpp++;
                }
            }
        }

        if (remainingOpp == 0) {
            for (int directAtk : pool) {
                totalDmg += directAtk;
            }
        }
        return new int[]{totalDmg, remainingOpp};
    }

    private int getBestNonTimeWizardSummonAtk(IdleCmdPrompt p) {
        int best = 0;
        for (CmdEntry e : p.summonable) {
            if (e.code == RpgAiCardKnowledge.TIME_WIZARD
                    || e.code == RpgAiCardKnowledge.KURIBOH
                    || RpgAiCardKnowledge.isFlipMonster(e.code)
                    || RpgAiCardKnowledge.isExodiaPiece(e.code)) {
                continue;
            }
            int atk = state.getCardBaseAtk(e.code);
            int tributes = state.tributesNeededForLevel(state.getCardLevel(e.code));
            if (tributes > 0 && estimateMaxNonStolenTributeAtk(tributes) >= atk) {
                continue;
            }
            best = Math.max(best, atk + getBestHandEquipBonusFor(e.code));
        }
        return best;
    }

    private int scoreNormalSummon(CmdEntry e, int oppStrongest, int oppStrongestFaceUpAtk, int myStrongestOnField,
                                  boolean oppBoardEmpty, boolean hasBoardAdvantage, boolean hasStolen,
                                  boolean canBattle, int bestOtherSummonAtk) {
        int code = e.code;
        int atk = state.getCardBaseAtk(code);
        int def = state.getCardBaseDef(code);
        int lv = state.getCardLevel(code);
        int tributes = state.tributesNeededForLevel(lv);

        // NEVER summon Exodia pieces unless empty board and about to die!
        if (RpgAiCardKnowledge.isExodiaPiece(code)) {
            return -10000;
        }

        // NEVER Attack-Position summon 0-ATK pure Defense walls (Labyrinth Wall 0/3000, Millennium Shield 0/3000, Cocoon 0/2000)!
        if (atk == 0 && def >= 2000
                && code != RpgAiCardKnowledge.RELINQUISHED
                && code != RpgAiCardKnowledge.THOUSAND_EYES_RESTRICT) {
            return -2000;
        }

        int equipBonusEarly = getBestHandEquipBonusFor(code);
        int effectiveAtkEarly = atk + equipBonusEarly;
        boolean oppSwordsActive = state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT);
        boolean battleDmgBlocked = oppSwordsActive || hasOpponentActiveTornadoWall();
        // UNIVERSAL IMMEDIATE BATTLE LETHAL CHECK (open board OR over ANY weak face-up ATK opponent monster!):
        // E.g. Normal Summoning Sangan (1000 ATK) to attack face-up ATK Cyber-Stein (700 ATK) at 200 LP
        // wins the game immediately even when opponent also controls Blue-Eyes Ultimate Dragon (4500 ATK)!
        if (!state.isMain2() && canBattle && !battleDmgBlocked) {
            boolean rawLethal = canMonsterAttackScoreImmediateLethal(code, atk, false, true);
            boolean equipLethal = equipBonusEarly > 0
                    && canMonsterAttackScoreImmediateLethal(code, effectiveAtkEarly, false, true);
            if (tributes == 0 && (rawLethal || equipLethal)) {
                return 5500 + (rawLethal ? atk : effectiveAtkEarly);
            }
            if (tributes > 0 && !oppBoardEmpty
                    && (canSingleHitCombatLethal(code, atk) || (equipBonusEarly > 0 && canSingleHitCombatLethal(code, effectiveAtkEarly)))) {
                return 5200 + effectiveAtkEarly;
            }
        }

        // Kuriboh (300/200): hold in hand as a Battle Damage hand trap (unless exact direct lethal handled above!)
        if (code == RpgAiCardKnowledge.KURIBOH) {
            return -600;
        }

        // Flip monsters strongly prefer Set, NEVER Attack Position summon (unless exact lethal handled above!)
        if (RpgAiCardKnowledge.isFlipMonster(code)) {
            return -500;
        }

        // Copycat (88032456, 0/0): copies opponent's face-up monster ATK/DEF on summon!
        if (code == RpgAiCardKnowledge.COPYCAT) {
            if (oppStrongestFaceUpAtk >= 1000 && !state.isMain2()) {
                return oppStrongestFaceUpAtk >= state.eraBossAtk ? 2400 : (1400 + oppStrongestFaceUpAtk / 2);
            }
            return -500;
        }

        // Catapult Turtle (1000/2000 Lv5): prefer Tribute Set (2000 DEF) over ATK-summon into a stronger opp boss
        // unless we can immediately burn for lethal this turn!
        if (code == RpgAiCardKnowledge.CATAPULT_TURTLE && oppStrongestFaceUpAtk > 1000) {
            int maxBurn = 500 + getTotalHandBurnDamage();
            if (maxBurn < state.lp[1]) {
                return -800;
            }
        }

        // Time Wizard (500/400): hold in hand as a comeback board-wipe / Thousand Dragon Fusion piece
        // on empty or winning boards! Only Attack-Summon for exact lethal (handled above) or a justified gamble!
        if (code == RpgAiCardKnowledge.TIME_WIZARD) {
            if (shouldCommitTimeWizardForGamble(bestOtherSummonAtk)) {
                return oppStrongestFaceUpAtk >= state.eraBossAtk ? 2020 : 1960;
            }
            return -400;
        }

        // Check if tribute summon is actually profitable!
        boolean messengerActive = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MESSENGER_OF_PEACE)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        if (tributes > 0) {
            // Under Messenger of Peace (blocks >= 1500 ATK attacks), NEVER sacrifice legal <1500 ATK
            // attackers (e.g. 2x Mystic Tomato 1400) to Tribute Summon a paralyzed >=1500 ATK statue
            // like Blue-Eyes White Dragon! Allow utility bosses (Jinzo, Barrel Dragon, Catapult Turtle).
            boolean isUtilityBoss = code == RpgAiCardKnowledge.JINZO
                    || code == RpgAiCardKnowledge.BARREL_DRAGON
                    || code == RpgAiCardKnowledge.CATAPULT_TURTLE;
            if (messengerActive && atk >= 1500 && !isUtilityBoss && oppStrongestFaceUpAtk < 1500) {
                return -800;
            }
            int tributeCost = estimateTributeFodderValue(tributes);
            int maxNonStolenTributeAtk = estimateMaxNonStolenTributeAtk(tributes);
            // Never sacrifice a permanent (non-temporarily-stolen) monster that is already stronger
            // or equal in ATK than the Tribute monster we are trying to summon!
            if (maxNonStolenTributeAtk >= atk) {
                return -800;
            }
            // Temporarily stolen monsters (Change of Heart / Brain Control) are already valued at 0
            // in tributeCost; add a modest bonus for removing opponent's stolen monster permanently.
            int stolenBonus = hasStolen ? 350 : 0;
            // Don't tribute a stronger monster (or 2 good monsters) for a weaker one!
            if (atk + stolenBonus <= tributeCost + 100) {
                return -800;
            }
        }

        // Under Messenger of Peace (blocks >= 1500 ATK), non-stall decks LOVE Normal Summoning
        // <1500 ATK attackers (e.g. Mystic Tomato 1400, Witch 1100, Sangan 1000, D.D. Warrior 1200)
        // in ATK position to punch straight through the lock instead of Setting them or summoning 1850 bricks!
        if (messengerActive && tributes == 0 && atk >= 1000 && atk < 1500
                && !isMillStyle() && !isExodiaStyle() && !isBurnStyle()
                && !state.isMain2() && canBattle && !battleDmgBlocked
                && (oppBoardEmpty || oppStrongestFaceUpAtk < atk)) {
            return 2300 + atk;
        }
        // Against a known Mill deck with no face-up threat (even without Messenger of Peace),
        // actively Normal Summon 1000-1499 ATK monsters (e.g. Sangan 1000 / Witch 1100) to pressure
        // opponent's Set Flip monsters instead of passively Setting them (while still preferring 1800+ beaters!).
        if (!messengerActive && isUnderMillPressure() && tributes == 0 && atk >= 1000 && atk < 1500
                && !isMillStyle() && !isExodiaStyle() && !isBurnStyle()
                && !state.isMain2() && canBattle && !battleDmgBlocked
                && (oppBoardEmpty || oppStrongestFaceUpAtk < atk)) {
            return 1680 + atk / 10;
        }

        // Calculate potential equip boost from hand
        int equipBonus = equipBonusEarly;
        int effectiveAtk = effectiveAtkEarly;

        // Defensive/wall monsters (era-calibrated, e.g. Giant Soldier 1300/2000, Mystical Elf 800/2000)
        if (def >= state.eraWallDefThreshold && def > atk && atk <= state.eraTypicalLowerAtk) {
            if (isExodiaStyle() || isBurnStyle() || isFlipStyle()) return -200;
            if (!hasBoardAdvantage && oppStrongest > effectiveAtk) return -200;
            if (state.isMain2() || state.turnCount == 1 || !canBattle) return -200;
        }

        // Sangan / Witch: prefer Set unless we have Cannon Soldier / Crush Card Virus / open board low LP
        if (RpgAiCardKnowledge.isSearcherMonster(code)) {
            if (isExodiaStyle() && !hasMonsterOnField(0, RpgAiCardKnowledge.CANNON_SOLDIER)) {
                return 100; // Set scores higher
            }
            if (!oppBoardEmpty && oppStrongest > atk) {
                return 150;
            }
        }

        // Cannon Soldier: great in Burn/Exodia — especially when we stole a monster with Change of Heart
        // (must Normal Summon face-up over Setting Flip monsters to immediately fire the stolen monster!)
        if (code == RpgAiCardKnowledge.CANNON_SOLDIER && (isBurnStyle() || isExodiaStyle())) {
            int cannonScore = effectiveAtk + 400;
            if (hasStolen) cannonScore += 2200;
            else if (!oppBoardEmpty && state.hasCardInHand(RpgAiCardKnowledge.CHANGE_OF_HEART)) cannonScore += 900;
            return cannonScore;
        }

        int score = effectiveAtk;
        // Open-board low-LP closeout: when opponent's board is empty and their LP is low (<= 2000 or <= 2x ATK),
        // push direct damage with Sangan / Witch / Cyber-Stein / beaters instead of passively Setting face-down!
        if (tributes == 0 && oppBoardEmpty && !state.isMain2() && canBattle && !battleDmgBlocked
                && !isExodiaStyle() && !isMillStyle()
                && effectiveAtk >= 700 && (state.lp[1] <= 2000 || effectiveAtk * 2 >= state.lp[1])) {
            score += 1300;
        }
        // Era top beaters (e.g. 1200 ATK in Vol.1, 1600+ in Vol.4, 1800+ in EX) strongly prefer Attack Summon!
        if (effectiveAtk >= state.eraTopLowerAtk && effectiveAtk >= def) {
            score += 250;
        }
        // Under 1999-02-04 no-tribute rule, Lv5+ beaters cost 0 tributes -> pure ATK wins!
        if (tributes == 0 && lv >= 5 && effectiveAtk >= state.eraHighThreatAtk) {
            score += 350;
        }
        if (tributes > 0 && hasStolen) {
            score += 700;
        }
        // Never throw 700-ATK Cyber-Stein onto the field when we cannot profitably activate & attack this turn
        // (e.g. Turn 1 going first with no Battle Phase, Main Phase 2, or under opponent's Swords of Revealing Light)!
        if (code == RpgAiCardKnowledge.CYBER_STEIN && !shouldActivateCyberSteinNow()) {
            return -1500;
        }
        // In Main 2 or Turn 1, only avoid leaving a weak DEF-leaning monster exposed in Attack Position
        if ((state.isMain2() || state.turnCount == 1)
                && effectiveAtk < state.eraTypicalLowerAtk && def > atk) {
            score -= 400;
        }
        // NEVER Attack-Summon a monster that is suppressed by opponent's stronger face-up attacker
        // when we have no way to beat over it this turn and no battle trick —
        // Setting it face-down absorbs the attack for 0 LP damage and hides information!
        boolean isIgnitionUtility = code == RpgAiCardKnowledge.CANNON_SOLDIER
                || code == RpgAiCardKnowledge.TIME_WIZARD
                || code == RpgAiCardKnowledge.CYBER_STEIN
                || code == RpgAiCardKnowledge.BARREL_DRAGON
                || code == RpgAiCardKnowledge.RELINQUISHED;
        boolean suppressedByFaceUp = !oppBoardEmpty
                && isSuppressedByFaceUpAttacker(effectiveAtk, oppStrongestFaceUpAtk, myStrongestOnField, canBattle);
        if (suppressedByFaceUp && !isIgnitionUtility) {
            return tributes > 0 ? -800 : -300;
        } else if (hasStolen && canBattle && !state.isMain2() && effectiveAtk >= state.eraTypicalLowerAtk) {
            // Capitalize on Change of Heart / Brain Control by summoning an attacker and swinging!
            score += 550;
        } else if (!hasBoardAdvantage && oppStrongest > Math.max(effectiveAtk, myStrongestOnField) && def >= atk) {
            score -= 600;
        }
        return score;
    }

    private int scoreMonsterSet(CmdEntry e, int oppStrongest, int oppStrongestFaceUpAtk, int myStrongestOnField,
                                boolean myBoardEmpty, boolean oppBoardEmpty, boolean hasBoardAdvantage,
                                boolean canBattle) {
        int code = e.code;
        int atk = state.getCardBaseAtk(code);
        int def = state.getCardBaseDef(code);
        int lv = state.getCardLevel(code);
        int tributes = state.tributesNeededForLevel(lv);

        // NEVER Set a monster face-down when Normal Summoning it in Attack Position wins immediately
        // (either on an open board OR by attacking over a weak face-up ATK opponent monster like Cyber-Stein)!
        if (tributes == 0 && !state.isMain2() && canBattle
                && (canMonsterAttackScoreImmediateLethal(code, atk, false, true)
                || canMonsterAttackScoreImmediateLethal(code, atk + getBestHandEquipBonusFor(code), false, true))) {
            return -500;
        }

        // Normally don't Tribute-Set — EXCEPT:
        //  1) 1-tribute 3000-DEF fortress walls (Labyrinth Wall / Millennium Shield), OR
        //  2) Disposing of a temporarily stolen monster (Change of Heart / Brain Control) when our
        //     Tribute monster would be suppressed by opponent's stronger face-up boss in Attack Position!
        if (tributes > 0) {
            if (tributes == 1 && state.hasStolenMonsterOnMyField()
                    && !oppBoardEmpty
                    && isSuppressedByFaceUpAttacker(atk + getBestHandEquipBonusFor(code),
                    oppStrongestFaceUpAtk, myStrongestOnField, canBattle)) {
                return 2200;
            }
            if (tributes == 1 && atk == 0 && def >= 2800 && oppStrongestFaceUpAtk <= def) {
                int fodderVal = estimateTributeFodderValue(1);
                boolean urgentWall = !hasBoardAdvantage && oppStrongestFaceUpAtk > myStrongestOnField && fodderVal < 1900;
                if (fodderVal < 1500 || urgentWall) {
                    int bonus = (code == RpgAiCardKnowledge.LABYRINTH_WALL
                            && state.hasCardInHand(RpgAiCardKnowledge.MAGICAL_LABYRINTH)) ? 400 : 0;
                    return 2100 + bonus;
                }
            }
            return -900;
        }

        // NEVER set Exodia pieces unless board is empty and we're facing lethal
        if (RpgAiCardKnowledge.isExodiaPiece(code)) {
            boolean facingLethal = myBoardEmpty && state.getTotalFaceUpAtk(1) >= state.lp[0];
            return facingLethal ? 50 : -10000;
        }

        // Kuriboh (300/200): keep in hand as hand trap (never waste as a 200-DEF set unless facing multi-hit lethal!)
        if (code == RpgAiCardKnowledge.KURIBOH) {
            return -400;
        }

        // Time Wizard (500/400): hold in hand instead of throwing away as a 400 DEF set unless
        // our board is empty and we urgently need a chump-blocker to survive lethal / low LP!
        if (code == RpgAiCardKnowledge.TIME_WIZARD) {
            if (myBoardEmpty && (state.getTotalFaceUpAtk(1) >= state.lp[0] || state.lp[0] <= 1800)) {
                return 350;
            }
            return -400;
        }

        // Turn-1 live Crush Card Virus setup (applies to ALL decks running CCV, e.g. GOOD_STUFF & DARK_VIRUS):
        // On Turn 1 (no Battle Phase), Setting a DARK <=1000 fodder monster (e.g. Sangan, Mask of Darkness)
        // turns on a live Turn-2 pre-errata CCV wipe — strictly better than summoning a 1850 beater alongside a dead Set CCV!
        if (state.turnCount == 1
                && state.myCrushCardVirusOppTurnsLeft == 0
                && !state.hasDarkVirusTributeOnMyField()
                && hasCrushCardVirusReady()
                && isDarkVirusFodder(code)
                && !isUnderMillPressure()) {
            int floaterBonus = RpgAiCardKnowledge.isSearcherMonster(code) ? 100 : 0;
            return 2250 + floaterBonus + Math.min(def, 1000) / 10;
        }

        // Flip monsters LOVE being Set!
        if (RpgAiCardKnowledge.isFlipMonster(code)) {
            int base = 1750;
            if (isFlipStyle() || isMillStyle() || isExodiaStyle() || isBurnStyle()) base += 450;
            if (isMillStyle()) {
                if (code == RpgAiCardKnowledge.NEEDLE_WORM) {
                    base += 550; // Pure asymmetric 5-card mill: #1 priority!
                } else if (code == RpgAiCardKnowledge.CYBER_JAR) {
                    base += (state.deckCount[0] >= 10) ? 480 : 150;
                } else if (code == RpgAiCardKnowledge.MORPHING_JAR) {
                    base += (state.deckCount[0] >= 10 || state.deckCount[0] > state.deckCount[1]) ? 450 : 100;
                } else if (code == RpgAiCardKnowledge.SPEAR_CRETIN) {
                    boolean hasGyMill = hasCodeInMyGrave(RpgAiCardKnowledge.NEEDLE_WORM)
                            || hasCodeInMyGrave(RpgAiCardKnowledge.CYBER_JAR)
                            || hasCodeInMyGrave(RpgAiCardKnowledge.MORPHING_JAR);
                    base += hasGyMill ? 420 : 180;
                } else if (code == RpgAiCardKnowledge.PENGUIN_SOLDIER
                        && hasFaceUpMonsterOnField(0, RpgAiCardKnowledge.NEEDLE_WORM)) {
                    base += 420; // Set Penguin Soldier to bounce & re-use face-up Needle Worm next turn!
                }
            }
            if (!oppBoardEmpty && oppStrongestFaceUpAtk >= 1200) {
                if (code == RpgAiCardKnowledge.MAN_EATER_BUG) base += 600;
                else if (code == RpgAiCardKnowledge.PENGUIN_SOLDIER) {
                    base += (state.getMonsters(1).size() >= 2) ? 700 : 550;
                } else if (code == RpgAiCardKnowledge.HANE_HANE) {
                    base += 480;
                }
            } else if (code == RpgAiCardKnowledge.MAN_EATER_BUG && !oppBoardEmpty) {
                base += 350;
            }
            if (code == RpgAiCardKnowledge.MAGICIAN_OF_FAITH) {
                int bestGySpell = getBestSpellRecoveryScoreInMyGrave();
                if (bestGySpell >= 80) {
                    // Recovering a game-breaking power Spell (Pot of Greed, Raigeki, Monster Reborn,
                    // Snatch Steal, Change of Heart, Dark Hole, Graceful Charity, Delinquent Duo, etc.)
                    // strictly beats passively looping Sangan/Witch while bleeding LP!
                    base += 650;
                    if (myBoardEmpty && state.getTotalFaceUpAtk(1) >= 1800) {
                        base += 150;
                    }
                } else if (state.hasGoodSpellInMyGrave()) {
                    base += 300;
                } else {
                    // 0 recoverable Spells in GY (e.g. T1 opening): prefer active engines like Cyber Jar / Needle Worm!
                    base -= 350;
                }
            }
            if (code == RpgAiCardKnowledge.MASK_OF_DARKNESS && isDarkVirusStyle()) base += 350;
            if (code == RpgAiCardKnowledge.MORPHING_JAR && isExodiaStyle() && state.getUniqueExodiaPiecesInHand().size() >= 2) {
                base -= 1000;
            }
            if (code == RpgAiCardKnowledge.SKELENGEL && isExodiaStyle()) base += 400;
            return base;
        }

        // Blast Sphere (26302522): when attacked face-down, equips to the attacker, destroys it AND burns for its ATK!
        if (code == RpgAiCardKnowledge.BLAST_SPHERE) {
            if (!oppBoardEmpty && oppStrongestFaceUpAtk >= 1500) {
                return 2420; // Actively kills 1900+ beaters + burns 1900 instead of passively chump-blocking with Sangan/Witch!
            }
            return 1800;
        }

        // Sangan / Witch: love being Set defensively (and serve as Crush Card Virus / search fodder).
        // When opponent ALREADY controls a face-up monster that will destroy a set monster in battle,
        // Setting a floater (free search!) strictly beats Setting a doomed vanilla chump-blocker!
        if (RpgAiCardKnowledge.isSearcherMonster(code)) {
            int base = 1550;
            if (isExodiaStyle() || isDarkVirusStyle() || isFusionStyle() || isMillStyle()) base += 500;
            if (!oppBoardEmpty && oppStrongestFaceUpAtk > Math.max(atk, def)) {
                base += 650;
            }
            return base;
        }

        // DARK_VIRUS combo setup: when we hold or have set Crush Card Virus and don't yet control
        // a DARK <= 1000 ATK tribute on board, prioritize Setting a DARK <= 1000 ATK monster!
        if (isDarkVirusStyle()
                && !state.hasDarkVirusTributeOnMyField()
                && hasCrushCardVirusReady()
                && isDarkVirusFodder(code)) {
            return Math.max(def, 1200) + 750;
        }

        // Wall of Illusion (1000/1850) & era-high-DEF walls
        if (code == RpgAiCardKnowledge.WALL_OF_ILLUSION) {
            return (oppBoardEmpty && !isExodiaStyle() && !isBurnStyle() && !isMillStyle()) ? 1400 : 1950;
        }
        if (def >= state.eraWallDefThreshold && def > atk) {
            int base = def - 100;
            if (isExodiaStyle() || isBurnStyle() || isMillStyle() || state.turnCount == 1 || (!hasBoardAdvantage && oppStrongest > atk)) {
                base += 400;
            }
            return base;
        }

        // When opponent has a face-up monster strictly stronger than this card and we have no
        // way to clear it or battle trick to win, Setting face-down saves LP (0 battle damage vs
        // taking oppAtk - myAtk) and conceals our card — even if we already have another monster on board!
        int effectiveAtk = atk + getBestHandEquipBonusFor(code);
        boolean suppressedByFaceUp = !oppBoardEmpty
                && isSuppressedByFaceUpAttacker(effectiveAtk, oppStrongestFaceUpAtk, myStrongestOnField, canBattle);
        if (suppressedByFaceUp) {
            // Distinguish true DEF walls (that actually survive the attacker) from doomed vanilla
            // chump-blockers (that die anyway and MUST yield to Flip/Sangan/Witch floaters!).
            if (def >= oppStrongestFaceUpAtk) {
                return Math.max(def, state.eraWallDefThreshold) + 500;
            }
            return 1350 + Math.min(def, 1200) / 4;
        }
        if (!hasBoardAdvantage && !oppBoardEmpty && oppStrongest > Math.max(effectiveAtk, myStrongestOnField)) {
            if (def >= atk || def >= state.eraWallDefThreshold) {
                return Math.max(def, state.eraTypicalLowerAtk) + 450;
            }
            // Even for low-DEF monsters when completely outclassed with an empty board, chump-blocking saves LP
            if (myBoardEmpty && oppStrongest - effectiveAtk >= 500) {
                return effectiveAtk + 400;
            }
        }

        // Otherwise normal beatsticks strongly prefer Attack Position summon
        return def - 300;
    }

    /**
     * Activates classic 1999 Field Spells (Umi, Forest, Mountain, Yami, Wasteland, Sogen) when they
     * net-benefit our board/hand over the opponent's face-up monsters (or enable Tornado Wall / replace
     * a hostile Field Spell), without ever overwriting our own identical Field Spell.
     */
    private Integer tryFieldSpells(IdleCmdPrompt p) {
        RpgAiDuelState.CardSlot myField = state.szone[0][5];
        RpgAiDuelState.CardSlot oppField = state.szone[1][5];
        for (CmdEntry e : p.activatable) {
            if (!RpgAiCardKnowledge.isClassicFieldSpell(e.code)) continue;
            // Never overwrite our own identical face-up Field Spell!
            if (myField != null && myField.isFaceUp() && myField.code == e.code) continue;

            int myScore = 0;
            int oppScore = 0;
            for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
                int race = m.race != 0 ? m.race : state.getCardRaceMask(m.code);
                myScore += RpgAiCardKnowledge.getFieldSpellAtkDelta(e.code, race) * (m.isFaceUp() ? 2 : 1);
            }
            for (RpgAiDuelState.CardSlot h : state.hand[0]) {
                if (h == null) continue;
                int race = h.race != 0 ? h.race : state.getCardRaceMask(h.code);
                myScore += RpgAiCardKnowledge.getFieldSpellAtkDelta(e.code, race);
            }
            for (RpgAiDuelState.CardSlot m : state.getMonsters(1)) {
                if (!m.isFaceUp()) continue;
                int race = m.race != 0 ? m.race : state.getCardRaceMask(m.code);
                oppScore += RpgAiCardKnowledge.getFieldSpellAtkDelta(e.code, race) * 2;
            }
            // Umi also unlocks Tornado Wall (prevents all battle damage!)
            if (e.code == RpgAiCardKnowledge.UMI && hasTornadoWallReady()) {
                myScore += 500;
            }
            // Replacing an active opponent Field Spell that favors the opponent earns an extra bonus
            if (oppField != null && oppField.isFaceUp() && oppField.code != e.code
                    && RpgAiCardKnowledge.isClassicFieldSpell(oppField.code)) {
                myScore += 300;
            }
            if (myScore > oppScore && myScore >= 200) {
                return activateIdle(e);
            }
        }
        return null;
    }

    private boolean hasTornadoWallReady() {
        if (state.hasCardInHand(RpgAiCardKnowledge.TORNADO_WALL)) return true;
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(0)) {
            if (s != null && s.code == RpgAiCardKnowledge.TORNADO_WALL) return true;
        }
        return false;
    }

    private Integer tryEquipSpells(IdleCmdPrompt p) {
        // Anti-2-for-1 discipline: NEVER equip in Main 2, Turn 1, under opponent's Swords, or when deferring a Tribute Summon to M2!
        if (!canAttackInBattlePhase(p) || state.turnCount == 1
                || deferredTributeToMain2Turn == state.turnCount) {
            return null;
        }
        int freeSzone = state.getFreeMainSzoneCount(0);
        if (freeSzone <= 0) {
            return null;
        }
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        int oppBackrow = countFaceDownBackrow(1);

        boolean messengerActive = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MESSENGER_OF_PEACE)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE);

        for (CmdEntry e : p.activatable) {
            if (!RpgAiCardKnowledge.isEquipSpell(e.code)) continue;
            // Megamorph: ONLY equip onto our own monster when our LP is strictly LOWER than opponent's!
            // (Equipping when lp[0] >= lp[1] HALVES our own monster's ATK — classic catastrophic misplay!)
            if (e.code == RpgAiCardKnowledge.MEGAMORPH && state.lp[0] >= state.lp[1]) {
                continue;
            }
            RpgAiDuelState.CardSlot target = findBestFriendlyAttackEquipTarget(e.code);
            if (target == null) continue;

            int bonus;
            if (e.code == RpgAiCardKnowledge.MEGAMORPH) {
                int baseAtk = Math.max(target.atk, state.getCardBaseAtk(target.code));
                bonus = Math.max(500, baseAtk); // doubles original ATK
            } else {
                bonus = Math.max(300, RpgAiCardKnowledge.getEquipAtkBonus(e.code));
            }
            if (target.code == RpgAiCardKnowledge.MAHA_VAILO) {
                bonus += 500; // Maha Vailo gains an additional +500 per Equip!
            }
            // Under Messenger of Peace, NEVER equip if the boost pushes target ATK >= 1500 (would lock it out of attacking!)
            if (messengerActive && target.atk + bonus >= 1500) {
                continue;
            }
            // 1) Secures immediate lethal (open board OR combat lethal over a weak face-up ATK opp monster)
            boolean securesLethal = (oppMons.isEmpty() && state.getTotalFaceUpAtk(0) + bonus >= state.lp[1])
                    || canSingleHitCombatLethal(target.code, target.atk + bonus);
            if (securesLethal) {
                return activateIdle(e);
            }
            // Reserve the 5th (final) S/T zone so Normal/Quick-Play Spells stay playable!
            if (freeSzone <= 1) {
                continue;
            }
            // Compute total playable compatible equip bonus in hand (up to freeSzone - 1 equips)
            // so 2x Beast Fangs (+600) cleanly flips a matchup just as getBestHandEquipBonusFor planned!
            int totalCompatBonus = Math.max(bonus, getPlayableHandEquipBonusForSlot(target, freeSzone - 1));
            int boostedSingle = target.atk + bonus;
            int boostedTotal = target.atk + totalCompatBonus;
            // 2) Flips a losing/tied combat matchup into a clean win (or crosses face-down poke threshold)
            boolean flipsCombat = false;
            for (RpgAiDuelState.CardSlot opp : oppMons) {
                int oppVal = opp.effectiveCombatValue(state.eraEstimatedFaceDownDef);
                if (opp.isFaceUp()) {
                    if (target.atk <= oppVal && boostedTotal > oppVal) {
                        flipsCombat = true;
                        break;
                    }
                } else {
                    int pokeThreshold = Math.max(900, state.eraEstimatedFaceDownDef + 100);
                    if (target.atk < pokeThreshold && boostedTotal >= pokeThreshold) {
                        flipsCombat = true;
                        break;
                    }
                }
            }
            if (flipsCombat && !target.isStolenFromOpponent()
                    && canMonsterAttackProfitably(boostedTotal, false)) {
                return activateIdle(e);
            }
            // 3) Dedicated Equip Beatdown style (or Megamorph OTK / Axe of Despair / Maha Vailo) pushing tempo
            //    when opponent has no set backrow AND the equipped monster is a permanent friendly attacker
            //    (NEVER hand a permanent Equip Spell onto a Change of Heart stolen monster returning at End Phase!).
            if (!target.isStolenFromOpponent()
                    && (isEquipStyle() || e.code == RpgAiCardKnowledge.MEGAMORPH || target.code == RpgAiCardKnowledge.MAHA_VAILO)
                    && oppBackrow == 0 && (target.atk < state.eraBossAtk || e.code == RpgAiCardKnowledge.MEGAMORPH)
                    && canMonsterAttackProfitably(boostedSingle, false)) {
                return activateIdle(e);
            }
        }
        return null;
    }

    private int getPlayableHandEquipBonusForSlot(RpgAiDuelState.CardSlot target, int maxEquips) {
        if (target == null || maxEquips <= 0) return 0;
        int attr = target.attribute != 0 ? target.attribute : state.getCardAttrMask(target.code);
        int race = target.race != 0 ? target.race : state.getCardRaceMask(target.code);
        List<Integer> bonuses = new ArrayList<>();
        for (RpgAiDuelState.CardSlot c : state.hand[0]) {
            if (c != null && RpgAiCardKnowledge.isEquipSpell(c.code)
                    && RpgAiCardKnowledge.canEquipTarget(c.code, target.code, attr, race)) {
                bonuses.add(Math.max(300, RpgAiCardKnowledge.getEquipAtkBonus(c.code)));
            }
        }
        if (bonuses.isEmpty()) return 0;
        Collections.sort(bonuses, Collections.reverseOrder());
        int sum = 0;
        for (int i = 0; i < Math.min(maxEquips, bonuses.size()); i++) {
            sum += bonuses.get(i);
        }
        return sum;
    }

    /**
     * Activates Stop Defense AFTER summoning and equipping so AI NEVER switches an opponent's
     * defense monster to Attack Position unless AI already controls an on-field Attack-Position
     * monster ready to attack and destroy it this Battle Phase!
     */
    private Integer tryStopDefense(IdleCmdPrompt p) {
        if (!canAttackInBattlePhase(p)) return null;
        CmdEntry stopDef = findActivatable(p, RpgAiCardKnowledge.STOP_DEFENSE);
        if (stopDef == null) return null;

        int myBestAtkOnField = state.getStrongestAtk(0);
        if (myBestAtkOnField <= 0 || !hasFaceUpAttackMonster(0)) return null;

        boolean flipMonstersExist = state.currentTimelineDate.compareTo("1999-05-27") >= 0;
        boolean hasGoodTarget = false;
        for (RpgAiDuelState.CardSlot opp : state.getMonsters(1)) {
            if (!opp.isDefensePos()) continue;
            if (opp.isFaceUp()) {
                // Switching a face-up DEF wall whose DEF blocks us but whose ATK we beat (e.g. Mystical Elf 800/2000)
                if (opp.def >= myBestAtkOnField && myBestAtkOnField > opp.atk) {
                    hasGoodTarget = true;
                    break;
                }
            } else if (!flipMonstersExist && myBestAtkOnField >= state.eraHighThreatAtk) {
                // Pre-Vol.3 (no Flip removal monsters): a boss-class attacker can safely flip and crush face-down walls
                hasGoodTarget = true;
                break;
            }
        }
        if (hasGoodTarget) {
            return activateIdle(stopDef);
        }
        return null;
    }

    /**
     * Activates Shield & Sword (右手持盾左手持剑) in Main Phase 1 when swapping base ATK/DEF of all
     * face-up monsters either unlocks a clean kill on an unbeatable opponent threat (e.g., Summoned Skull
     * 2500/1200 -> 1200/2500, or Giant Soldier 1300/2000 -> 2000/1300) or boosts open-board direct
     * damage by >= 500 / secures immediate lethal.
     */
    private Integer tryShieldAndSword(IdleCmdPrompt p) {
        if (!canAttackInBattlePhase(p) || state.turnCount <= 1) return null;
        CmdEntry shieldSword = findActivatable(p, RpgAiCardKnowledge.SHIELD_AND_SWORD);
        if (shieldSword == null) return null;

        List<RpgAiDuelState.CardSlot> myMons = state.getMonsters(0);
        if (myMons.isEmpty()) return null;

        int myAtkSumBefore = 0;
        int myAtkSumAfter = 0;
        int myBestAtkBefore = 0;
        int myBestAtkAfter = 0;
        boolean hasFaceUpAtkAttackerAfter = false;
        for (RpgAiDuelState.CardSlot m : myMons) {
            if (!m.isFaceUp() || !m.isAttackPos() || isMonsterAttackLocked(m)) continue;
            int baseAtk = m.baseAtk > 0 ? m.baseAtk : state.getCardBaseAtk(m.code);
            int baseDef = m.baseDef > 0 ? m.baseDef : state.getCardBaseDef(m.code);
            int delta = m.statsQueried ? (m.atk - baseAtk) : 0;
            int curAtk = Math.max(0, m.atk);
            int swapAtk = Math.max(0, baseDef + delta);
            myAtkSumBefore += curAtk;
            myAtkSumAfter += swapAtk;
            if (curAtk > myBestAtkBefore) myBestAtkBefore = curAtk;
            if (swapAtk > myBestAtkAfter) myBestAtkAfter = swapAtk;
            if (swapAtk > 0) hasFaceUpAtkAttackerAfter = true;
        }
        if (!hasFaceUpAtkAttackerAfter) return null;

        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        if (oppMons.isEmpty()) {
            // Open board: fire if swap secures immediate lethal or increases direct damage by >= 500!
            if ((myAtkSumBefore < state.lp[1] && myAtkSumAfter >= state.lp[1])
                    || (myAtkSumAfter >= myAtkSumBefore + 500)) {
                return activateIdle(shieldSword);
            }
            return null;
        }

        // Opponent has monsters: check if swap unlocks a clean kill on a face-up monster we couldn't beat before!
        boolean unlocksUnbeatableKill = false;
        int oppStrongestAfter = 0;
        for (RpgAiDuelState.CardSlot opp : oppMons) {
            if (!opp.isFaceUp()) continue;
            int baseAtk = opp.baseAtk > 0 ? opp.baseAtk : state.getCardBaseAtk(opp.code);
            int baseDef = opp.baseDef > 0 ? opp.baseDef : state.getCardBaseDef(opp.code);
            int atkDelta = opp.statsQueried ? (opp.atk - baseAtk) : 0;
            int defDelta = opp.statsQueried ? (opp.def - baseDef) : 0;
            int curVal = opp.isAttackPos() ? Math.max(0, opp.atk) : Math.max(0, opp.def);
            int swapVal = opp.isAttackPos()
                    ? Math.max(0, baseDef + atkDelta)
                    : Math.max(0, baseAtk + defDelta);
            if (swapVal > oppStrongestAfter) oppStrongestAfter = swapVal;
            if (myBestAtkBefore <= curVal && myBestAtkAfter > swapVal) {
                unlocksUnbeatableKill = true;
            }
        }
        if (unlocksUnbeatableKill && myBestAtkAfter >= oppStrongestAfter) {
            return activateIdle(shieldSword);
        }
        return null;
    }

    private boolean isMonsterAttackLocked(RpgAiDuelState.CardSlot m) {
        if (m == null) return true;
        if (state.isAttackLockedByOppTrap(m)) return true;
        if (m.code == RpgAiCardKnowledge.PANTHER_WARRIOR && state.getMonsters(0).size() <= 1) {
            return true;
        }
        boolean oppShadowSpell = state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SHADOW_SPELL);
        boolean oppSpellbinding = state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SPELLBINDING_CIRCLE);
        if (oppShadowSpell) {
            int baseAtk = m.baseAtk > 0 ? m.baseAtk : state.getCardBaseAtk(m.code);
            if ((m.statsQueried && m.atk < baseAtk) || state.getMonsters(0).size() == 1) {
                return true;
            }
        }
        if (oppSpellbinding && state.getMonsters(0).size() == 1) {
            return true;
        }
        return false;
    }

    private RpgAiDuelState.CardSlot findBestFriendlyAttackEquipTarget(int equipCode) {
        boolean lordOfDActive = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.LORD_OF_D)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.LORD_OF_D);
        RpgAiDuelState.CardSlot bestPermanent = null;
        RpgAiDuelState.CardSlot bestStolenLethal = null;
        List<RpgAiDuelState.CardSlot> myMons = state.getMonsters(0);
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        for (RpgAiDuelState.CardSlot m : myMons) {
            if (!m.isFaceUp() || !m.isAttackPos()) continue;
            if (isMonsterAttackLocked(m)) continue;
            if (m.code == RpgAiCardKnowledge.PANTHER_WARRIOR && myMons.size() < 2) continue;
            int attr = m.attribute != 0 ? m.attribute : state.getCardAttrMask(m.code);
            int race = m.race != 0 ? m.race : state.getCardRaceMask(m.code);
            // Lord of D. prevents targeting Dragon-Type monsters with Spells (would force equip onto opp!)
            if (lordOfDActive && (race & 0x2000) != 0) continue;
            if (!RpgAiCardKnowledge.canEquipTarget(equipCode, m.code, attr, race)) continue;
            if (!m.isStolenFromOpponent()) {
                if (bestPermanent == null || m.atk > bestPermanent.atk) {
                    bestPermanent = m;
                }
            } else {
                int bonus = estimateEquipBonusForSlot(equipCode, m);
                boolean stolenLethal = (oppMons.isEmpty() && state.getTotalFaceUpAtk(0) + bonus >= state.lp[1])
                        || canSingleHitCombatLethal(m.code, m.atk + bonus);
                if (stolenLethal && (bestStolenLethal == null || m.atk > bestStolenLethal.atk)) {
                    bestStolenLethal = m;
                }
            }
        }
        if (bestStolenLethal != null) {
            if (bestPermanent == null) return bestStolenLethal;
            int permBonus = estimateEquipBonusForSlot(equipCode, bestPermanent);
            boolean permLethal = (oppMons.isEmpty() && state.getTotalFaceUpAtk(0) + permBonus >= state.lp[1])
                    || canSingleHitCombatLethal(bestPermanent.code, bestPermanent.atk + permBonus);
            if (!permLethal) return bestStolenLethal;
        }
        return bestPermanent;
    }

    private int estimateEquipBonusForSlot(int equipCode, RpgAiDuelState.CardSlot target) {
        if (target == null) return 0;
        int bonus;
        if (equipCode == RpgAiCardKnowledge.MEGAMORPH) {
            int baseAtk = Math.max(target.atk, state.getCardBaseAtk(target.code));
            bonus = (state.lp[0] < state.lp[1]) ? Math.max(500, baseAtk) : 0;
        } else {
            bonus = Math.max(300, RpgAiCardKnowledge.getEquipAtkBonus(equipCode));
        }
        if (target.code == RpgAiCardKnowledge.MAHA_VAILO) {
            bonus += 500;
        }
        return bonus;
    }

    private Integer tryReposition(IdleCmdPrompt p) {
        if (p.reposable.isEmpty()) return null;
        int oppStrongest = state.getStrongestThreatValue(1);
        int oppStrongestFaceUpAtk = state.getStrongestAtk(1);
        int myStrongestOnField = state.getStrongestAtk(0);
        int attackFloor = Math.min(1000, state.eraTypicalLowerAtk);
        for (CmdEntry e : p.reposable) {
            RpgAiDuelState.CardSlot slot = state.getCard(0, e.location, e.sequence);
            if (slot == null || slot.isFaceDown()) continue; // face-downs already handled in tryFlipSummon

            boolean canAttackThisTurn = canAttackInBattlePhase(p);
            int slotAtk = (slot.atk > 0 || slot.statsQueried) ? slot.atk : state.getCardBaseAtk(slot.code);
            int slotDef = (slot.def > 0 || slot.statsQueried) ? slot.def : state.getCardBaseDef(slot.code);
            if (slot.isDefensePos()) {
                // Switch DEF -> ATK in Main 1 if it secures immediate lethal, is stolen, or can profitably attack!
                if (canAttackThisTurn && !isMonsterAttackLocked(slot)) {
                    if (canMonsterAttackScoreImmediateLethal(slot.code, slotAtk, false, true)) {
                        return reposIdle(e);
                    }
                    if (slot.isStolenFromOpponent() && slotAtk > 0) {
                        return reposIdle(e);
                    }
                    if (slotAtk >= attackFloor
                            && !shouldKeepHighDefWallInDefense(slotAtk, slotDef, false)
                            && canMonsterAttackProfitably(slotAtk, false)) {
                        boolean suppressedByBoss = oppStrongestFaceUpAtk > slotAtk
                                && myStrongestOnField <= oppStrongestFaceUpAtk
                                && !hasLethalBattleTrickAgainst(slotAtk, oppStrongestFaceUpAtk);
                        if (!suppressedByBoss || hasUncoveredAttackTargetWhileSuppressed(slotAtk)) {
                            return reposIdle(e);
                        }
                    }
                }
            } else if (slot.isAttackPos()) {
                // Never waste a position change putting a temporarily stolen monster into Defense Position
                // right before returning it to the opponent!
                if (slot.isStolenFromOpponent()) continue;
                // Never switch an Attack-Position monster to Defense in Main 1 if it has an immediate lethal attack!
                if (canAttackThisTurn && !isMonsterAttackLocked(slot)
                        && canMonsterAttackScoreImmediateLethal(slot.code, slotAtk, true, true)) {
                    continue;
                }
                // Switch weak/flipped monsters (Magician of Faith, Man-Eater Bug, Sangan, low ATK wall),
                // high-DEF walls (e.g. Giant Soldier 1300/2000 under Swords of Revealing Light or M2),
                // OR ANY monster suppressed by opponent's stronger face-up attacker to Defense Position!
                boolean isWeakUtility = slotAtk <= state.eraTypicalLowerAtk && slotDef > slotAtk;
                boolean highDefWall = slotDef >= state.eraWallDefThreshold && slotDef > slotAtk;
                boolean outclassedWall = slotDef > slotAtk && oppStrongest > slotAtk;
                boolean suppressedByFaceUp = isSuppressedByFaceUpAttacker(
                        slotAtk, oppStrongestFaceUpAtk, myStrongestOnField, canAttackThisTurn);
                if (suppressedByFaceUp
                        || ((!canAttackThisTurn || !canMonsterAttackProfitably(slotAtk))
                        && (isWeakUtility || highDefWall || outclassedWall))) {
                    return reposIdle(e);
                }
            }
        }
        return null;
    }

    /**
     * Prevents prematurely flipping/switching pure high-DEF walls (e.g. Giant Soldier of Stone
     * 1300/2000, Mystical Elf 800/2000, Aqua Madoor 1200/2000) into vulnerable Attack Position
     * just for non-lethal chip damage, unless it secures lethal, puts opponent in immediate lethal
     * range, punishes a topdecking opponent, or clears a face-up monster our ATK monsters cannot.
     */
    private boolean shouldKeepHighDefWallInDefense(int atk, int def, boolean isStolen) {
        if (isStolen) return false;
        if (def < state.eraWallDefThreshold || def < atk + 500 || atk >= state.eraTopLowerAtk) {
            return false;
        }
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        if (oppMons.isEmpty()) {
            // Allow switching to Attack for immediate lethal, 2-hit closing range, or empty/1-card opp hand
            if (state.getTotalFaceUpAtk(0) + atk >= state.lp[1]) return false;
            if (state.lp[1] <= atk * 2) return false;
            if (state.hand[1].size() <= 1) return false;
            return true;
        }
        // If this wall can cleanly destroy a face-up opponent monster that our existing face-up ATK
        // monsters cannot beat, allow switching to ATK to clear it; otherwise stay safely in DEF!
        int myFaceUpAtk = state.getStrongestAtk(0);
        for (RpgAiDuelState.CardSlot opp : oppMons) {
            if (!opp.isFaceUp()) continue;
            int oppStat = opp.isAttackPos() ? opp.atk : opp.def;
            if (atk > oppStat && myFaceUpAtk <= oppStat) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns true when opponent controls a face-up monster with strictly higher ATK than
     * {@code myAtk}, we have no lethal battle trick to beat or trade with it, and we cannot
     * profitably clear it or attack around it during this turn's Battle Phase.
     */
    private boolean isSuppressedByFaceUpAttacker(int myAtk, int oppStrongestFaceUpAtk,
                                                   int myStrongestOnField, boolean canBattle) {
        if (oppStrongestFaceUpAtk <= myAtk) return false;
        if (hasLethalBattleTrickAgainst(myAtk, oppStrongestFaceUpAtk)) return false;
        if (!state.isMain2() && canBattle) {
            // If we already control a stronger attacker to clear opponent's boss, or this monster
            // itself can cleanly defeat another target this turn, stay aggressive in Main 1.
            if (myStrongestOnField > oppStrongestFaceUpAtk) return false;
            if (canMonsterWinAttackCleanly(myAtk)) return false;
        }
        return true;
    }

    /**
     * Returns true when a single attack with {@code attackAtk} can immediately reduce opponent LP to 0
     * by attacking over ANY face-up Attack-Position opponent monster (e.g. Sangan 1000 over Cyber-Stein 700
     * at 200 LP, even if opponent also controls a 4500 ATK Blue-Eyes Ultimate Dragon!).
     */
    private boolean canSingleHitCombatLethal(int code, int attackAtk) {
        if (attackAtk <= 0 || state.lp[1] <= 0) return false;
        if (state.oppWabokuActivatedThisTurn
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)
                || hasOpponentActiveTornadoWall()) {
            return false;
        }
        if (code == RpgAiCardKnowledge.DARK_ELF && state.lp[0] <= 1000) {
            return false;
        }
        boolean messengerActive = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MESSENGER_OF_PEACE)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        if (messengerActive && attackAtk >= 1500) {
            return false;
        }
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        if (oppMons.isEmpty()) return false;
        boolean oppHasFaceUpToon = false;
        if (RpgAiCardKnowledge.isToonMonster(code)) {
            for (RpgAiDuelState.CardSlot opp : oppMons) {
                if (opp.isFaceUp() && RpgAiCardKnowledge.isToonMonster(opp.code)) {
                    oppHasFaceUpToon = true;
                    break;
                }
            }
        }
        for (RpgAiDuelState.CardSlot opp : oppMons) {
            if (!opp.isFaceUp() || !opp.isAttackPos()) continue;
            if (oppHasFaceUpToon && !RpgAiCardKnowledge.isToonMonster(opp.code)) continue;
            if (attackAtk > opp.atk && (attackAtk - opp.atk) >= state.lp[1]) {
                return true;
            }
        }
        return false;
    }

    /**
     * Universal immediate battle-lethal check covering:
     * 1) Open-board direct attack lethal,
     * 2) Single-hit combat lethal over ANY weak face-up Attack-Position opponent monster, and
     * 3) Sole-blocker overkill + follow-up direct lethal.
     */
    private boolean canMonsterAttackScoreImmediateLethal(int code, int attackAtk,
                                                         boolean alreadyOnField, boolean canBattle) {
        if (!canBattle || state.isMain2() || attackAtk <= 0 || state.lp[1] <= 0) return false;
        if (state.oppWabokuActivatedThisTurn
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)
                || hasOpponentActiveTornadoWall()) {
            return false;
        }
        if (code == RpgAiCardKnowledge.DARK_ELF && state.lp[0] <= 1000) {
            return false;
        }
        if (code == RpgAiCardKnowledge.PANTHER_WARRIOR
                && state.getMonsters(0).size() < (alreadyOnField ? 2 : 1)) {
            return false;
        }
        boolean messengerActive = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MESSENGER_OF_PEACE)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        if (messengerActive && attackAtk >= 1500) {
            return false;
        }
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        if (oppMons.isEmpty()) {
            int totalAtk = alreadyOnField ? state.getTotalFaceUpAtk(0) : (state.getTotalFaceUpAtk(0) + attackAtk);
            return totalAtk >= state.lp[1];
        }
        if (canSingleHitCombatLethal(code, attackAtk)) {
            return true;
        }
        if (!alreadyOnField && oppMons.size() == 1) {
            RpgAiDuelState.CardSlot sole = oppMons.get(0);
            if (sole != null && sole.isFaceUp() && sole.isAttackPos()) {
                int existingTotal = state.getTotalFaceUpAtk(0);
                if (attackAtk > sole.atk && (attackAtk - sole.atk) + existingTotal >= state.lp[1]) {
                    return true;
                }
                int myBest = state.getStrongestAtk(0);
                if (myBest > sole.atk && (myBest - sole.atk) + (existingTotal - myBest) + attackAtk >= state.lp[1]) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasImmediateBoardLethalNow() {
        if (!state.isMyTurn() || state.isMain2() || state.turnCount <= 1) return false;
        if (state.oppWabokuActivatedThisTurn
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)
                || hasOpponentActiveTornadoWall()) {
            return false;
        }
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (!m.isFaceUp() || !m.isAttackPos() || m.attackedThisTurn || isMonsterAttackLocked(m)) continue;
            int mAtk = (m.atk > 0 || m.statsQueried) ? m.atk : state.getCardBaseAtk(m.code);
            if (canMonsterAttackScoreImmediateLethal(m.code, mAtk, true, true)) {
                return true;
            }
        }
        return false;
    }

    private boolean isAttackerMegamorphDoubled(int seq, int myAtk, int code) {
        if (state.lp[0] >= state.lp[1]) return false;
        if (state.isMonsterEquippedWith(0, seq, 0, RpgAiCardKnowledge.MEGAMORPH)) {
            return true;
        }
        if (!state.hasExplicitEquipTargetForCode(0, RpgAiCardKnowledge.MEGAMORPH)
                && state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MEGAMORPH)) {
            RpgAiDuelState.CardSlot slot = (seq >= 0 && seq < 7) ? state.mzone[0][seq] : null;
            int baseAtk = (slot != null && slot.baseAtk > 0) ? slot.baseAtk : state.getCardBaseAtk(code);
            if (baseAtk > 0 && myAtk >= baseAtk * 2 - 50) {
                return true;
            }
        }
        return false;
    }

    /**
     * Minimum ATK to poke an unknown face-down DEF monster.
     * Under Messenger of Peace (where >=1500 ATK cannot attack) or against a Mill Flip engine
     * (MoF 400 / Spear Cretin 500 / Needle Worm 600 / Morphing Jar 600 / Cyber Jar 900),
     * 1000+ ATK legal attackers (Witch 1100, Sangan 1000, Mystic Tomato 1400) MUST pressure Set monsters!
     */
    private int getFaceDownPokeThreshold() {
        int base = Math.max(900, state.eraEstimatedFaceDownDef + 100);
        boolean messengerActive = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MESSENGER_OF_PEACE)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        if (messengerActive || isUnderMillPressure()) {
            return Math.min(base, 1000);
        }
        return base;
    }

    private boolean canMonsterWinAttackCleanly(int myAtk) {
        if (myAtk <= 0) return false;
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        if (oppMons.isEmpty()) return true;
        int faceDownThreshold = getFaceDownPokeThreshold();
        for (RpgAiDuelState.CardSlot opp : oppMons) {
            if (opp.isFaceUp() && opp.isAttackPos() && myAtk > opp.atk) return true;
            if (opp.isFaceUp() && opp.isDefensePos() && myAtk > opp.def) return true;
            if (opp.isFaceDown() && myAtk >= faceDownThreshold) return true;
        }
        return false;
    }

    /**
     * When opponent controls a stronger face-up attacker that suppresses {@code candidateAtk}
     * (preventing us from clearing the board to attack directly), checks whether opponent still
     * has a beatable/probable monster NOT already covered by AI's existing face-up Attack-Position
     * monsters. Prevents exposing a 2nd suppressed beater in Attack Position for 0 extra attacks.
     */
    private boolean hasUncoveredAttackTargetWhileSuppressed(int candidateAtk) {
        if (candidateAtk <= 0) return false;
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        if (oppMons.isEmpty()) return false;
        int faceDownThreshold = getFaceDownPokeThreshold();
        List<Integer> targetThresholds = new ArrayList<>();
        for (RpgAiDuelState.CardSlot opp : oppMons) {
            if (opp.isFaceUp() && opp.isAttackPos() && candidateAtk > opp.atk) {
                targetThresholds.add(opp.atk + 1);
            } else if (opp.isFaceUp() && opp.isDefensePos() && candidateAtk > opp.def) {
                targetThresholds.add(opp.def + 1);
            } else if (opp.isFaceDown() && candidateAtk >= faceDownThreshold) {
                targetThresholds.add(faceDownThreshold);
            }
        }
        if (targetThresholds.isEmpty()) return false;
        Collections.sort(targetThresholds);

        List<Integer> readyAttackers = new ArrayList<>();
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (m != null && m.isFaceUp() && m.isAttackPos() && !isMonsterAttackLocked(m)) {
                int a = getSlotEffectiveAtk(m);
                if (a > 0) readyAttackers.add(a);
            }
        }
        Collections.sort(readyAttackers);

        int attIdx = 0;
        for (int req : targetThresholds) {
            while (attIdx < readyAttackers.size() && readyAttackers.get(attIdx) < req) {
                attIdx++;
            }
            if (attIdx < readyAttackers.size()) {
                attIdx++; // covered by an existing Attack-Position monster
            } else {
                return true; // at least one target still needs another attacker!
            }
        }
        return false;
    }

    /**
     * Checks whether AI currently controls (or can Set from hand) a combat-swing trap capable of
     * letting a face-up Attack-Position monster with {@code myAtk} defeat or trade with
     * opponent's {@code oppFaceUpAtk} attacker.
     */
    private boolean hasLethalBattleTrickAgainst(int myAtk, int oppFaceUpAtk) {
        if (oppFaceUpAtk <= 0) return false;
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(0)) {
            if (isBattleTrickCapableOfWinning(s.code, myAtk, oppFaceUpAtk)) {
                return true;
            }
        }
        int freeSzone = state.getFreeMainSzoneCount(0);
        if (freeSzone > 0) {
            for (RpgAiDuelState.CardSlot h : state.hand[0]) {
                if (h != null && isBattleTrickCapableOfWinning(h.code, myAtk, oppFaceUpAtk)
                        && (freeSzone >= 2 || isEmergencyLastSzoneTrapAllowed(h.code))) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isBattleTrickCapableOfWinning(int code, int myAtk, int oppFaceUpAtk) {
        if (code == RpgAiCardKnowledge.REINFORCEMENTS || code == RpgAiCardKnowledge.KUNAI_WITH_CHAIN) {
            return myAtk + 500 >= oppFaceUpAtk;
        }
        if (code == RpgAiCardKnowledge.MIRROR_WALL) {
            return (oppFaceUpAtk / 2) <= myAtk;
        }
        if (code == RpgAiCardKnowledge.METALMORPH) {
            return myAtk + 300 >= oppFaceUpAtk;
        }
        return false;
    }

    private Integer tryUtilitySpellsAndEffects(IdleCmdPrompt p) {
        int freeSzone = state.getFreeMainSzoneCount(0);
        // Multiply (增殖): tribute face-up Kuriboh to flood Defense-Position Kuriboh Tokens!
        CmdEntry multiply = findActivatable(p, RpgAiCardKnowledge.MULTIPLY);
        if (multiply != null && state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.KURIBOH)
                && state.getFreeMainMzoneCount(0) >= 2) {
            return activateIdle(multiply);
        }

        // Burning Land (燃烧的大地): pressure opponent with 500 Standby burn when we hold a solid LP lead or lethal range!
        CmdEntry burningLand = findActivatable(p, RpgAiCardKnowledge.BURNING_LAND);
        if (burningLand != null
                && !state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.BURNING_LAND)
                && state.szone[0][5] == null
                && freeSzone >= 2
                && (state.lp[1] <= 500 || (state.lp[0] >= state.lp[1] + 1000 && state.lp[0] >= 2500))) {
            return activateIdle(burningLand);
        }

        // Mesmeric Control (催眠术): lock opponent's face-down Flip/wall monsters from changing position next turn!
        CmdEntry mesmeric = findActivatable(p, RpgAiCardKnowledge.MESMERIC_CONTROL);
        if (mesmeric != null && freeSzone >= 2 && hasFaceDownMonster(1)) {
            return activateIdle(mesmeric);
        }

        // Monster Recovery (怪兽回收): emergency hand-mulligan ONLY when behind with a bricked hand,
        // weak board, and NO profitable attack available this turn!
        CmdEntry monRec = findActivatable(p, RpgAiCardKnowledge.MONSTER_RECOVERY);
        if (monRec != null && state.hand[0].size() >= 2 && state.deckCount[0] >= state.hand[0].size()
                && (!canAttackInBattlePhase(p) || !hasProfitableAttackAvailable())
                && state.getStrongestAtk(0) < 1600
                && getBestPlayableSummonAtk(p) < 1400
                && !hasPowerSpellInHand()) {
            return activateIdle(monRec);
        }

        // Burn spells (hold low-impact Sparks for a 1-card Trap Hole bluff when we have 0 backrow,
        // no real traps, and >= 2 free S/T zones so bluff-setting will not lock the final S/T zone;
        // note lethal Sparks already fired in tryImmediateLethal! Never immediately flip a bluff-set
        // Sparks from LOC_SZONE for non-lethal 200 burn!)
        boolean wantBluffSparks = !isBurnStyle() && !isExodiaStyle()
                && freeSzone >= 2
                && countFaceDownBackrow(0) == 0 && !hasRealTrapInSsetable(p);
        for (CmdEntry e : p.activatable) {
            if (RpgAiCardKnowledge.getBurnDamage(e.code) > 0) {
                if (e.code == RpgAiCardKnowledge.SPARKS) {
                    if (e.location != RpgAiDuelState.LOC_HAND) continue;
                    if (wantBluffSparks) continue;
                }
                return activateIdle(e);
            }
        }
        // Heal spells (when damaged, in burn decks, or in MILL_MORPHING to lock in 1999 deck-out LP lead!
        // Never flip a bluff-set Heal Spell from LOC_SZONE at healthy LP just for a tiny top-up.)
        for (CmdEntry e : p.activatable) {
            if (RpgAiCardKnowledge.isHealSpell(e.code)) {
                if (e.location != RpgAiDuelState.LOC_HAND && state.lp[0] > 4000) continue;
                if (state.lp[0] < 8000 || isBurnStyle() || isMillStyle()) {
                    return activateIdle(e);
                }
            }
        }
        // Swords of Revealing Light / Nightmare's Steelcage: activate when opponent has threats/face-downs, in stall decks,
        // or whenever we are about to pass on an open board with no real protective trap. Never stack two stall barriers!
        boolean hasActiveStallBarrier = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)
                || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.NIGHTMARES_STEELCAGE)
                || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        CmdEntry swords = findActivatable(p, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT);
        if (swords == null) {
            swords = findActivatable(p, RpgAiCardKnowledge.NIGHTMARES_STEELCAGE);
        }
        if (swords != null && !hasActiveStallBarrier) {
            boolean isSwords = (swords.code == RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT);
            boolean myBoardEmpty = state.getMonsters(0).isEmpty();
            boolean oppHasMonsters = !state.getMonsters(1).isEmpty();
            boolean oppHasFaceDown = hasFaceDownMonster(1);
            int oppFaceUpTotalAtk = state.getTotalFaceUpAtk(1);
            int oppStrongestFaceUpAtk = state.getStrongestAtk(1);
            boolean oppHasRealAttackThreat = oppStrongestFaceUpAtk >= 1200
                    || oppFaceUpTotalAtk >= 2000
                    || oppFaceUpTotalAtk >= state.lp[0];
            boolean strictlyDominating = !myBoardEmpty
                    && state.getStrongestAtk(0) > state.getStrongestThreatValue(1)
                    && state.getMonsters(0).size() >= state.getMonsters(1).size()
                    && state.lp[0] > 3000;
            boolean behind = oppStrongestFaceUpAtk > 0
                    && state.getStrongestThreatValue(1) >= state.getStrongestAtk(0);
            boolean needStall = isExodiaStyle() || isBurnStyle() || isMillStyle() || state.lp[0] <= 3000;
            boolean openAndDefenseless = myBoardEmpty && !hasProtectiveTrapReady(p);
            boolean lastZoneEmergency = state.lp[0] <= 2500
                    || (oppHasMonsters && oppFaceUpTotalAtk >= state.lp[0])
                    || (openAndDefenseless && oppFaceUpTotalAtk >= 1500)
                    || (isExodiaStyle() && oppHasMonsters && oppFaceUpTotalAtk >= 1000);
            boolean deferSwordsUntilAfterBattle = canAttackInBattlePhase(p)
                    && hasProfitableAttackAvailable()
                    && (state.hasStolenMonsterOnMyField()
                    || (!isExodiaStyle() && !isBurnStyle() && !isMillStyle()
                    && state.getStrongestAtk(0) > oppStrongestFaceUpAtk));
            // Swords of Revealing Light flips ALL opponent face-down monsters face-up (triggering Flip
            // effects like Needle Worm, Morphing Jar, Cyber Jar, Spear Cretin, Man-Eater Bug!).
            // NEVER fire Swords just to flip a passive Set monster when opponent has no real face-up
            // attacking threat — and under Mill pressure / low deck, only flip Set monsters if facing
            // genuine lethal/unblocked beatdown!
            boolean avoidFreeFlipRisk = false;
            if (isSwords && oppHasFaceDown) {
                if (!oppHasRealAttackThreat) {
                    avoidFreeFlipRisk = true;
                } else if (isUnderMillPressure() || state.deckCount[0] <= 8) {
                    boolean urgentDefense = oppFaceUpTotalAtk >= state.lp[0]
                            || (myBoardEmpty && oppFaceUpTotalAtk >= 1500)
                            || (oppStrongestFaceUpAtk >= 1500
                            && oppStrongestFaceUpAtk > state.getStrongestAtk(0)
                            && !hasProtectiveTrapReady(p));
                    if (!urgentDefense) {
                        avoidFreeFlipRisk = true;
                    }
                }
            }
            if (!strictlyDominating && !deferSwordsUntilAfterBattle && !avoidFreeFlipRisk
                    && (freeSzone >= 2 || lastZoneEmergency)
                    && ((oppHasMonsters && (behind || (!isSwords && oppHasFaceDown)
                            || (needStall && oppHasRealAttackThreat)))
                    || (needStall && myBoardEmpty)
                    || openAndDefenseless)) {
                return activateIdle(swords);
            }
        }

        // Messenger of Peace (和平使者, PS): continuous lock against >= 1500 ATK attackers!
        // Ideal for Burn / Exodia / Mill / Pegasus, or emergency stall when behind on board.
        CmdEntry messenger = findActivatable(p, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        if (messenger != null && !hasActiveStallBarrier && freeSzone >= 2 && state.lp[0] > 800) {
            boolean stallArchetype = isExodiaStyle() || isBurnStyle() || isMillStyle() || isPegasusStyle();
            boolean oppHasBeater = state.getStrongestAtk(1) >= 1500;
            boolean behind = oppHasBeater && state.getStrongestAtk(1) > state.getStrongestAtk(0);
            if (stallArchetype || behind) {
                return activateIdle(messenger);
            }
        }

        // Gravekeeper's Servant (守墓的使魔, MR-31): each copy forces opponent to mill 1 card per attack
        // declaration! Core lock & deck-destruction engine for Mill decks (stackable up to 2-3 copies
        // while keeping >= 2 open S/T zones for Spells/Traps!).
        CmdEntry gkServant = findActivatable(p, RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT);
        if (gkServant != null && freeSzone >= 2) {
            int myGkCount = 0;
            for (RpgAiDuelState.CardSlot s : state.getSpellTraps(0)) {
                if (s != null && s.isFaceUp() && s.code == RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT) {
                    myGkCount++;
                }
            }
            if (isMillStyle() || myGkCount == 0) {
                return activateIdle(gkServant);
            }
        }

        // Cold Wave (大寒波, TB): lock all Spells/Traps until next turn when pushing with strong board!
        CmdEntry coldWave = findActivatable(p, RpgAiCardKnowledge.COLD_WAVE);
        if (coldWave != null && canAttackInBattlePhase(p) && !state.isMain2()
                && countFaceDownBackrow(1) >= 1
                && state.getStrongestAtk(0) >= state.eraTopLowerAtk
                && state.getStrongestAtk(0) >= state.getStrongestThreatValue(1)) {
            return activateIdle(coldWave);
        }

        // Cannon Soldier non-lethal utility: tribute stolen monster before returning (M2, non-battle M1,
        // or M1 when no profitable attack is available so we won't enter BP/M2!),
        // tribute Sangan/Witch in Exodia/Burn after Battle Phase (or when it cannot attack profitably),
        // or tribute low-ATK fodder during active 1999 EX unlimited Last Will to chain Sangan/Witch/burn!
        CmdEntry cannon = findActivatable(p, RpgAiCardKnowledge.CANNON_SOLDIER);
        if (cannon != null) {
            if ((!canAttackInBattlePhase(p) || !hasProfitableAttackAvailable()) && state.hasStolenMonsterOnMyField()) {
                return activateIdle(cannon);
            }
            if ((isExodiaStyle() || isBurnStyle())
                    && (hasMonsterOnField(0, RpgAiCardKnowledge.SANGAN)
                    || hasMonsterOnField(0, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST))) {
                boolean searcherCanAttack = canAttackInBattlePhase(p) && hasFaceUpAttackingSearcher();
                if (!searcherCanAttack) {
                    return activateIdle(cannon);
                }
            }
            if (state.lastWillActivatedThisTurn
                    && state.currentTimelineDate.compareTo("2000-03-16") < 0
                    && state.deckCount[0] >= 2
                    && hasLowAtkCannonFodderForLastWill()) {
                return activateIdle(cannon);
            }
        }

        // Catapult Turtle non-lethal utility: tribute a temporarily stolen face-up ATK>0 monster before returning!
        CmdEntry catapult = findActivatable(p, RpgAiCardKnowledge.CATAPULT_TURTLE);
        if (catapult != null && (!canAttackInBattlePhase(p) || !hasProfitableAttackAvailable()) && hasStolenPositiveAtkMonster()) {
            return activateIdle(catapult);
        }

        // Monster Eye: pay 1000 LP to recover Polymerization if we have LP > 2500
        CmdEntry monEye = findActivatable(p, RpgAiCardKnowledge.MONSTER_EYE);
        if (monEye != null && state.lp[0] > 2500) {
            return activateIdle(monEye);
        }

        return null;
    }

    /**
     * Returns true when AI controls at least one non-Cannon-Soldier monster with ATK &lt;= 1500
     * (e.g. Magician of Faith, Sangan, Witch, Skelengel) that can be profitably tributed by Cannon
     * Soldier during an active 1999 EX unlimited Last Will turn to burn for 500 and immediately
     * recruit a replacement from Deck.
     */
    private boolean hasLowAtkCannonFodderForLastWill() {
        List<RpgAiDuelState.CardSlot> myMons = state.getMonsters(0);
        if (myMons.size() < 2) return false;
        for (RpgAiDuelState.CardSlot m : myMons) {
            if (m == null || m.code == RpgAiCardKnowledge.CANNON_SOLDIER) continue;
            if (RpgAiCardKnowledge.isSearcherMonster(m.code)) return true;
            int atk = (m.atk > 0 || m.statsQueried) ? m.atk : state.getCardBaseAtk(m.code);
            if (atk <= 1500) return true;
        }
        return false;
    }

    private Integer trySetTraps(IdleCmdPrompt p) {
        int freeSzone = state.getFreeMainSzoneCount(0);
        if (p.ssetable.isEmpty() || freeSzone <= 0) return null;
        boolean jinzoOnMyField = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.JINZO);
        // 1) Always prioritize real Traps first — but reserve the 5th (final) S/T zone unless
        //    under an emergency/game-saving condition so Normal/Quick-Play Spells never get locked out!
        for (CmdEntry e : p.ssetable) {
            RpgCard card = state.lookupCard(e.code);
            boolean isTrap = (card != null && "trap".equalsIgnoreCase(card.frameType))
                    || isKnownTrap(e.code);
            if (!isTrap) continue;
            // Don't clog S/T zones with traps if OUR OWN Jinzo is already face-up on field (keep <= 1 backup)
            if (jinzoOnMyField && countFaceDownBackrow(0) >= 1) {
                continue;
            }
            // Don't set Royal Decree if we're playing Crush Card Virus trap-heavy deck
            if (e.code == RpgAiCardKnowledge.ROYAL_DECREE && isDarkVirusStyle()) {
                continue;
            }
            // Don't overcommit duplicate non-stackable battle/floodgate traps (e.g. 2nd Mirror Force,
            // 2nd/3rd Widespread Ruin) onto the field at once where a single Duster / Heavy Storm wipes both!
            if (shouldAvoidDuplicateTrapSet(e.code)) {
                continue;
            }
            if (shouldAvoidOvercommittingAttackTraps(e.code, freeSzone)) {
                continue;
            }
            if (freeSzone == 1 && !isEmergencyLastSzoneTrapAllowed(e.code)) {
                continue;
            }
            return (e.index << 16) + 4;
        }
        // 1.5) Set reactive Quick-Play Spells (MST, Rush Recklessly, Limiter Removal, De-Fusion) when >= 2 free S/T zones!
        if (freeSzone >= 2) {
            for (CmdEntry e : p.ssetable) {
                if (e.code == RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON
                        && hasSetTrapInSzone(RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON)) {
                    continue; // Avoid setting 2x MST at once into Harpie's Feather Duster / Heavy Storm
                }
                if (e.code == RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON
                        || e.code == RpgAiCardKnowledge.RUSH_RECKLESSLY
                        || e.code == RpgAiCardKnowledge.DE_FUSION
                        || (e.code == RpgAiCardKnowledge.LIMITER_REMOVAL && hasFaceUpMachineOnMyField())) {
                    return (e.index << 16) + 4;
                }
            }
        }

        // 2) Classic 1999/2000 OCG Bluff Setting ("ブラフ伏せ"):
        //    If we have 0 face-down backrow, >= 2 free S/T zones (NEVER lock the final S/T zone with a bluff!),
        //    and no real Traps, set 1 low-opportunity-cost Spell (e.g. unused Equip Spell, Stop Defense,
        //    full-LP Heal, or Sparks) to threaten Trap Hole and deter opponent from slamming bosses!
        //    NEVER bluff-set core power Spells (Dark Hole, Raigeki, Fissure, Monster Reborn, etc.).
        if (freeSzone >= 2
                && countFaceDownBackrow(0) == 0
                && !isExodiaStyle()
                && !state.hasCardInHand(RpgAiCardKnowledge.HEAVY_STORM)
                && !(hasOpponentActiveTornadoWall() && countMyStrongFaceUpMonsters() >= 1)) {
            CmdEntry bestBluff = null;
            int bestBluffScore = 0;
            for (CmdEntry e : p.ssetable) {
                if (!RpgAiCardKnowledge.isSafeBluffSpell(e.code)) continue;
                int score = 100;
                if (RpgAiCardKnowledge.isEquipSpell(e.code)) {
                    // Dead/unmatched Equip Spell is the ideal zero-cost bluff!
                    score = state.hasEligibleFriendlyEquipTarget(e.code) ? 120 : 200;
                } else if (e.code == RpgAiCardKnowledge.SPARKS) {
                    score = 180;
                } else if (e.code == RpgAiCardKnowledge.STOP_DEFENSE) {
                    score = 160;
                } else if (RpgAiCardKnowledge.isHealSpell(e.code) && state.lp[0] >= 8000) {
                    score = 150;
                }
                if (score > bestBluffScore) {
                    bestBluffScore = score;
                    bestBluff = e;
                }
            }
            if (bestBluff != null) {
                return (bestBluff.index << 16) + 4;
            }
        }
        return null;
    }

    private boolean hasFaceUpMachineOnMyField() {
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (m.isFaceUp()) {
                int race = m.race != 0 ? m.race : state.getCardRaceMask(m.code);
                if ((race & 0x20) != 0) return true; // RACE_MACHINE
            }
        }
        return false;
    }

    /**
     * Determines whether occupying the 5th (final) Main Spell/Trap zone with a Set Trap is justified.
     */
    private boolean isEmergencyLastSzoneTrapAllowed(int trapCode) {
        if (state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.ROYAL_DECREE)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.ROYAL_DECREE)
                || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.JINZO)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.JINZO)) {
            return false;
        }
        if (trapCode == RpgAiCardKnowledge.JUST_DESSERTS
                && state.getMonsters(1).size() * 500 >= state.lp[1]) {
            return true;
        }
        if (trapCode == RpgAiCardKnowledge.CRUSH_CARD_VIRUS
                && state.myCrushCardVirusOppTurnsLeft == 0
                && state.hasDarkVirusTributeOnMyField()
                && (!state.getMonsters(1).isEmpty() || state.hand[1].size() >= 3)) {
            return true;
        }
        if (trapCode == RpgAiCardKnowledge.IMPERIAL_ORDER && state.lp[0] > 2000) {
            return true;
        }
        if (hasProtectiveOrNegationTrapOnField()
                || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)
                || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.NIGHTMARES_STEELCAGE)) {
            return false;
        }
        if (!isProtectiveTrap(trapCode) && trapCode != RpgAiCardKnowledge.SOLEMN_JUDGMENT) {
            return false;
        }
        int oppTotalAtk = state.getTotalFaceUpAtk(1);
        int oppStrongest = state.getStrongestAtk(1);
        int myStrongest = state.getStrongestAtk(0);
        boolean myBoardEmpty = state.getMonsters(0).isEmpty();
        return oppTotalAtk >= state.lp[0]
                || (myBoardEmpty && oppTotalAtk >= 1500)
                || state.lp[0] <= 2000
                || (oppStrongest > myStrongest && state.lp[0] <= 2500);
    }

    private boolean hasProtectiveOrNegationTrapOnField() {
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(0)) {
            if (s != null && (isProtectiveTrap(s.code) || s.code == RpgAiCardKnowledge.SOLEMN_JUDGMENT)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasCardInMySzone(int code) {
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(0)) {
            if (s != null && s.code == code) {
                return true;
            }
        }
        return false;
    }

    /**
     * Non-stackable battle/floodgate traps where setting a 2nd copy alongside the 1st copy
     * provides zero same-chain value and only exposes both copies to Harpie's Feather Duster
     * or Heavy Storm. Keep the 2nd copy safely in hand unless forced by the 6-card hand limit.
     */
    private boolean shouldAvoidDuplicateTrapSet(int code) {
        if (!hasCardInMySzone(code)) {
            return false;
        }
        boolean nonStackable = code == RpgAiCardKnowledge.MIRROR_FORCE
                || code == RpgAiCardKnowledge.WIDESPREAD_RUIN
                || code == RpgAiCardKnowledge.MAGIC_CYLINDER
                || code == RpgAiCardKnowledge.NEGATE_ATTACK
                || code == RpgAiCardKnowledge.CRUSH_CARD_VIRUS
                || code == RpgAiCardKnowledge.SOLEMN_JUDGMENT
                || code == RpgAiCardKnowledge.KUNAI_WITH_CHAIN
                || code == RpgAiCardKnowledge.WABOKU
                || code == RpgAiCardKnowledge.MIRROR_WALL
                || code == RpgAiCardKnowledge.GRAVITY_BIND
                || code == RpgAiCardKnowledge.ROYAL_DECREE
                || code == RpgAiCardKnowledge.IMPERIAL_ORDER
                || code == RpgAiCardKnowledge.ANTI_SPELL_FRAGRANCE
                || code == RpgAiCardKnowledge.TORNADO_WALL;
        if (!nonStackable) {
            return false;
        }
        boolean hasSixCardHandLimit = state.ruleSet != null && !state.ruleSet.deckOutCompareLp;
        if (hasSixCardHandLimit && state.hand[0].size() > 6) {
            return false;
        }
        return true;
    }

    private boolean isAttackReactiveTrap(int code) {
        return code == RpgAiCardKnowledge.MIRROR_FORCE
                || code == RpgAiCardKnowledge.WIDESPREAD_RUIN
                || code == RpgAiCardKnowledge.MAGIC_CYLINDER
                || code == RpgAiCardKnowledge.NEGATE_ATTACK
                || code == RpgAiCardKnowledge.KUNAI_WITH_CHAIN
                || code == RpgAiCardKnowledge.WABOKU
                || code == RpgAiCardKnowledge.MIRROR_WALL
                || code == RpgAiCardKnowledge.MAGICAL_ARM_SHIELD;
    }

    private int countAttackReactiveTrapsInMySzone() {
        int count = 0;
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(0)) {
            if (s != null && isAttackReactiveTrap(s.code)) {
                count++;
            }
        }
        return count;
    }

    /**
     * Prevents clogging 4/5 S/T zones with 3+ attack-reactive traps (e.g. 2x Widespread Ruin +
     * Kunai with Chain + Mirror Force) against passive/stall decks, preserving >= 2 open S/T zones
     * for Snatch Steal, Equip Spells, and normal Spells while reducing Duster / Heavy Storm exposure.
     */
    private boolean shouldAvoidOvercommittingAttackTraps(int code, int freeSzone) {
        if (!isAttackReactiveTrap(code)) return false;
        if (freeSzone > 2) return false;
        if (countAttackReactiveTrapsInMySzone() < 2) return false;
        boolean hasSixCardHandLimit = state.ruleSet != null && !state.ruleSet.deckOutCompareLp;
        if (hasSixCardHandLimit && state.hand[0].size() > 6) {
            return false;
        }
        // Only allow a 3rd attack-reactive trap in the 4th S/T zone if opponent actually fields >= 2 strong attackers
        int oppStrongAttackers = 0;
        for (RpgAiDuelState.CardSlot m : state.getMonsters(1)) {
            if (m != null && m.isFaceUp() && m.isAttackPos() && m.atk >= 1500) {
                oppStrongAttackers++;
            }
        }
        return oppStrongAttackers < 2;
    }

    private boolean hasRealTrapInSsetable(IdleCmdPrompt p) {
        for (CmdEntry e : p.ssetable) {
            RpgCard card = state.lookupCard(e.code);
            boolean isTrap = (card != null && "trap".equalsIgnoreCase(card.frameType))
                    || isKnownTrap(e.code);
            if (isTrap) return true;
        }
        return false;
    }

    /**
     * Returns true when AI already controls (or can Set from hand this turn) a real attack- or
     * summon-stopping trap that protects an open board, assuming Royal Decree / Jinzo is not active.
     */
    private boolean hasProtectiveTrapReady(IdleCmdPrompt p) {
        if (state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.ROYAL_DECREE)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.ROYAL_DECREE)
                || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.JINZO)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.JINZO)) {
            return false;
        }
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(0)) {
            if (s != null && isProtectiveTrap(s.code)) {
                return true;
            }
        }
        int freeSzone = state.getFreeMainSzoneCount(0);
        if (freeSzone > 0) {
            for (CmdEntry e : p.ssetable) {
                if (isProtectiveTrap(e.code)
                        && (freeSzone >= 2 || isEmergencyLastSzoneTrapAllowed(e.code))) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isProtectiveTrap(int code) {
        return code == RpgAiCardKnowledge.TRAP_HOLE
                || code == RpgAiCardKnowledge.MIRROR_FORCE
                || code == RpgAiCardKnowledge.MAGIC_CYLINDER
                || code == RpgAiCardKnowledge.WIDESPREAD_RUIN
                || code == RpgAiCardKnowledge.RING_OF_DESTRUCTION
                || code == RpgAiCardKnowledge.WABOKU
                || code == RpgAiCardKnowledge.NEGATE_ATTACK
                || code == RpgAiCardKnowledge.MIRROR_WALL
                || code == RpgAiCardKnowledge.KUNAI_WITH_CHAIN
                || code == RpgAiCardKnowledge.SHADOW_SPELL
                || code == RpgAiCardKnowledge.SPELLBINDING_CIRCLE
                || code == RpgAiCardKnowledge.MAGICAL_HATS
                || code == RpgAiCardKnowledge.WINDSTORM_OF_ETAQUA
                || code == RpgAiCardKnowledge.MAGICAL_ARM_SHIELD
                || code == RpgAiCardKnowledge.GRAVITY_BIND
                || code == RpgAiCardKnowledge.TIME_MACHINE;
    }

    private boolean hasCrushCardVirusReady() {
        if (state.myCrushCardVirusOppTurnsLeft > 0) {
            return false;
        }
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(0)) {
            if (s != null && s.code == RpgAiCardKnowledge.CRUSH_CARD_VIRUS) {
                return true;
            }
        }
        int freeSzone = state.getFreeMainSzoneCount(0);
        return (freeSzone >= 2
                || (freeSzone == 1 && isEmergencyLastSzoneTrapAllowed(RpgAiCardKnowledge.CRUSH_CARD_VIRUS)))
                && state.hasCardInHand(RpgAiCardKnowledge.CRUSH_CARD_VIRUS);
    }

    private boolean isDarkVirusFodder(int code) {
        int attr = state.getCardAttrMask(code);
        return (attr & 0x20) != 0 && state.getCardBaseAtk(code) <= 1000;
    }

    private int countFaceDownBackrow(int localPlayer) {
        int count = 0;
        for (int i = 0; i < 5; i++) {
            RpgAiDuelState.CardSlot s = state.szone[localPlayer][i];
            if (s != null && (s.isFaceDown() || !s.isFaceUp())) {
                count++;
            }
        }
        return count;
    }

    /**
     * Returns true when AI is in Main Phase 1, the engine permits entering Battle Phase, AND neither
     * opponent's Swords of Revealing Light nor Waboku blocks profitable battle declarations this turn.
     */
    private boolean canAttackInBattlePhase(IdleCmdPrompt p) {
        return !state.isMain2() && p.canBattle
                && !state.oppWabokuActivatedThisTurn
                && !state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT);
    }

    private int finishMainPhase(IdleCmdPrompt p) {
        if (canAttackInBattlePhase(p) && hasProfitableAttackAvailable()) {
            return 6; // Enter Battle Phase
        }
        return p.canEnd ? 7 : (p.canBattle ? 6 : 7);
    }

    // =========================================================================
    // MSG_SELECT_BATTLECMD (Battle Phase)
    // =========================================================================

    public BattleCmdPrompt parseBattleCmd(ByteBuffer data) {
        BattleCmdPrompt p = new BattleCmdPrompt();
        if (data.remaining() < 1) return p;
        data.get(); // selecting_player
        int actCount = data.remaining() >= 1 ? (data.get() & 0xFF) : 0;
        for (int i = 0; i < actCount && data.remaining() >= 11; i++) {
            int rawCode = data.getInt();
            int flag = (rawCode & 0x80000000) != 0 ? 1 : 0;
            int code = rawCode & 0x7FFFFFFF;
            int con = data.get() & 0xFF;
            int loc = data.get() & 0xFF;
            int seq = data.get() & 0xFF;
            int desc = data.getInt();
            p.activatable.add(new CmdEntry(code, con, state.localPlayer(con & 1), loc, seq, desc, flag, i));
        }
        int atkCount = data.remaining() >= 1 ? (data.get() & 0xFF) : 0;
        for (int i = 0; i < atkCount && data.remaining() >= 8; i++) {
            int code = data.getInt();
            int con = data.get() & 0xFF;
            int loc = data.get() & 0xFF;
            int seq = data.get() & 0xFF;
            int diratt = data.get() & 0xFF;
            p.attackable.add(new CmdEntry(code, con, state.localPlayer(con & 1), loc, seq, diratt, 0, i));
        }
        p.canMain2 = data.remaining() >= 1 && (data.get() & 0xFF) != 0;
        p.canEnd = data.remaining() >= 1 && (data.get() & 0xFF) != 0;
        return p;
    }

    public int chooseBattleCmd(BattleCmdPrompt p) {
        // Under opponent's active Waboku (和睦的使者), opponent takes 0 battle damage AND their
        // monsters cannot be destroyed by battle: any further attack or battle-buff activation can
        // ONLY free-flip opponent's Flip monsters (Morphing Jar, Needle Worm, Cyber Jar, etc.) or
        // trigger Wall of Illusion / D.D. Warrior / Mirror Force for zero gain! Exit BP immediately!
        if (state.oppWabokuActivatedThisTurn) {
            pendingAttackerSeq = -1;
            pendingAttackTargetSeq = -1;
            if (p.canMain2 && shouldEnterMain2()) {
                return 2;
            }
            return p.canEnd ? 3 : (p.canMain2 ? 2 : 3);
        }
        boolean oppTornadoWall = hasOpponentActiveTornadoWall();
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        // Optional battle-phase trap / Quick-Play activations (Metalmorph / Reinforcements / Rush Recklessly / Limiter Removal)
        // before attacking ONLY if we control a face-up Attack-Position monster AND the buff wins combat or secures lethal!
        if (!(oppTornadoWall && oppMons.isEmpty())) {
            for (CmdEntry e : p.activatable) {
                if (e.code == RpgAiCardKnowledge.METALMORPH
                        || e.code == RpgAiCardKnowledge.REINFORCEMENTS
                        || e.code == RpgAiCardKnowledge.RUSH_RECKLESSLY) {
                    if (!p.attackable.isEmpty() && shouldActivateBattleBuffTrap(e.code, true)) {
                        setPendingActivatingCode(e.code);
                        return e.index << 16; // BATTLECMD activate opcode = 0
                    }
                } else if (e.code == RpgAiCardKnowledge.LIMITER_REMOVAL) {
                    if (!p.attackable.isEmpty() && shouldActivateLimiterRemoval()) {
                        setPendingActivatingCode(e.code);
                        return e.index << 16;
                    }
                }
            }
        }

        if (!p.attackable.isEmpty()) {
            if (oppMons.isEmpty()) {
                // Under opponent's active Tornado Wall, direct attacks deal 0 damage and only risk
                // running into Mirror Force / Magic Cylinder / Waboku — skip direct attacks cleanly!
                if (!oppTornadoWall) {
                    // Direct attack! Attack with smallest FREE attacker first (classic Mirror Force / Waboku
                    // discipline AND avoids paying Dark Elf's 1000 LP when free monsters already secure lethal).
                    // NEVER declare a Dark Elf attack at LP <= 1000 (instant self-suicide before damage calc)!
                    int directMillCost = countOpponentGravekeepersServant();
                    boolean preferBiggestForMillBudget = directMillCost > 0
                            && state.deckCount[0] <= directMillCost * p.attackable.size() + 2;
                    CmdEntry chosenMegamorph = null;
                    int bestMegamorphAtk = Integer.MIN_VALUE;
                    CmdEntry chosenFree = null;
                    int bestFreeAtk = preferBiggestForMillBudget ? Integer.MIN_VALUE : Integer.MAX_VALUE;
                    CmdEntry chosenDarkElf = null;
                    int bestDarkElfAtk = preferBiggestForMillBudget ? Integer.MIN_VALUE : Integer.MAX_VALUE;
                    for (CmdEntry a : p.attackable) {
                        int atk = getFieldMonsterAtk(0, a.sequence, a.code);
                        if (isAttackBlockedByMillDeckOut(a.sequence, atk, null, p.attackable, true)) {
                            continue;
                        }
                        if (a.code == RpgAiCardKnowledge.PANTHER_WARRIOR
                                && !canPantherWarriorAttackProfitably(a.sequence, atk, true)) {
                            continue;
                        }
                        if (a.code == RpgAiCardKnowledge.DARK_ELF) {
                            if (state.lp[0] <= 1000) {
                                continue;
                            }
                            boolean isImmediateLethal = atk >= state.lp[1];
                            if (state.lp[0] <= 2000 && !isImmediateLethal) {
                                continue;
                            }
                            if (preferBiggestForMillBudget ? (atk > bestDarkElfAtk) : (atk < bestDarkElfAtk)) {
                                bestDarkElfAtk = atk;
                                chosenDarkElf = a;
                            }
                            continue;
                        }
                        // Megamorph discipline: when our LP < opponent's LP, a Megamorph-equipped monster has 2x ATK.
                        // Attack with it FIRST before other direct attackers can drop opponent's LP below ours and
                        // shrink our Megamorph monster from 2x to 0.5x!
                        if (isAttackerMegamorphDoubled(a.sequence, atk, a.code)) {
                            if (atk > bestMegamorphAtk) {
                                bestMegamorphAtk = atk;
                                chosenMegamorph = a;
                            }
                            continue;
                        }
                        if (preferBiggestForMillBudget ? (atk > bestFreeAtk) : (atk < bestFreeAtk)) {
                            bestFreeAtk = atk;
                            chosenFree = a;
                        }
                    }
                    CmdEntry chosen = chosenMegamorph != null ? chosenMegamorph
                            : (chosenFree != null ? chosenFree : chosenDarkElf);
                    if (chosen != null) {
                        pendingAttackerSeq = chosen.sequence;
                        pendingAttackTargetSeq = -1;
                        return (chosen.index << 16) + 1;
                    }
                }
            } else {
                // Find best profitable (attacker, target) pairing among attackable monsters.
                // Evaluates battle-retaliation targets (D.D. Warrior banish, Wall of Illusion bounce)
                // across ALL attackable monsters so cheaper beaters clear retaliation threats while
                // high-ATK bosses stay alive to clear clean targets or attack directly!
                CmdEntry bestAttacker = null;
                int bestTargetSeq = -1;
                int bestPriority = Integer.MIN_VALUE;
                int[] targetSeqOut = new int[] { -1 };
                for (CmdEntry a : p.attackable) {
                    int myAtk = getFieldMonsterAtk(0, a.sequence, a.code);
                    targetSeqOut[0] = -1;
                    int prio = evaluateBestAttackForMonster(a, myAtk, oppMons, p.attackable, targetSeqOut);
                    if (prio > bestPriority) {
                        bestPriority = prio;
                        bestAttacker = a;
                        bestTargetSeq = targetSeqOut[0];
                    }
                }
                if (bestAttacker != null && bestPriority > 0) {
                    pendingAttackerSeq = bestAttacker.sequence;
                    pendingAttackTargetSeq = bestTargetSeq;
                    return (bestAttacker.index << 16) + 1;
                }
            }
        }

        pendingAttackerSeq = -1;
        pendingAttackTargetSeq = -1;
        // Go to Main Phase 2 if we have traps to set, stolen monster to Cannon, or weak monsters to flip to DEF
        if (p.canMain2 && shouldEnterMain2()) {
            return 2;
        }
        return p.canEnd ? 3 : (p.canMain2 ? 2 : 3);
    }

    private boolean canPantherWarriorAttackProfitably(int pantherSeq, int pantherAtk, boolean openBoard) {
        List<RpgAiDuelState.CardSlot> myMons = state.getMonsters(0);
        if (myMons.size() <= 1) return false;
        int cheapestOtherAtk = Integer.MAX_VALUE;
        int otherBestAtk = 0;
        int pantherCount = 0;
        for (RpgAiDuelState.CardSlot m : myMons) {
            if (m.code == RpgAiCardKnowledge.PANTHER_WARRIOR && m.isFaceUp() && m.isAttackPos()) {
                pantherCount++;
            }
            if (m.sequence == pantherSeq) continue;
            if (m.isStolenFromOpponent() || RpgAiCardKnowledge.isSearcherMonster(m.code)) {
                return true;
            }
            int mAtk = (m.atk > 0 || m.statsQueried) ? m.atk : state.getCardBaseAtk(m.code);
            if (mAtk < cheapestOtherAtk) cheapestOtherAtk = mAtk;
            if (m.isFaceUp() && m.isAttackPos() && mAtk > otherBestAtk) otherBestAtk = mAtk;
        }
        if (cheapestOtherAtk < 1600) return true;
        if (cheapestOtherAtk < 2000 && !openBoard) return true;
        // Immediate lethal on an open board ALWAYS wins the game immediately (including multi-Panther lethal
        // when extra monsters on field—such as beaters that already attacked—supply tributes)!
        int maxPantherAttacks = Math.min(pantherCount, myMons.size() - 1);
        return openBoard && (pantherAtk >= state.lp[1] || maxPantherAttacks * pantherAtk >= state.lp[1]);
    }

    private static boolean isBattleBanishRetaliation(int code) {
        return code == RpgAiCardKnowledge.DD_WARRIOR;
    }

    private static boolean isBattleBounceRetaliation(int code) {
        return code == RpgAiCardKnowledge.WALL_OF_ILLUSION;
    }

    /**
     * Estimates how painful it is to lose (banish/bounce) our attacking monster in battle retaliation.
     * Temporarily stolen monsters cost 0 (banishing opponent's own monster is a net gain!);
     * Tribute / Fusion / Ritual / equipped bosses have significantly higher loss value than Lv4 beaters.
     */
    private int computeAttackerLossValue(int seq, int code, int myAtk) {
        if (isStolenSlot(seq)) return 0;
        RpgAiDuelState.CardSlot slot = (seq >= 0 && seq < 7) ? state.mzone[0][seq] : null;
        int actualCode = (code != 0) ? code : (slot != null ? slot.code : 0);
        int level = Math.max(slot != null ? slot.level : 0, state.getCardLevel(actualCode));
        int baseAtk = state.getCardBaseAtk(actualCode);
        int val = Math.max(0, myAtk);
        if (level >= 7 || (slot != null && (slot.type & 0xC0) != 0)) {
            val += 600;
        } else if (level >= 5) {
            val += 350;
        }
        if (baseAtk > 0 && myAtk > baseAtk) {
            val += 300;
        }
        return val;
    }

    private boolean isAttackerLegallyAbleToAttack(CmdEntry a, int atk, List<RpgAiDuelState.CardSlot> oppMons,
                                                  RpgAiDuelState.CardSlot target) {
        if (a.code == RpgAiCardKnowledge.PANTHER_WARRIOR
                && !canPantherWarriorAttackProfitably(a.sequence, atk, false)) {
            return false;
        }
        if (a.code == RpgAiCardKnowledge.DARK_ELF && state.lp[0] <= 1000) {
            return false;
        }
        boolean messengerActive = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MESSENGER_OF_PEACE)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        if (messengerActive && atk >= 1500) {
            return false;
        }
        if (RpgAiCardKnowledge.isToonMonster(a.code)) {
            for (RpgAiDuelState.CardSlot opp : oppMons) {
                if (opp.isFaceUp() && RpgAiCardKnowledge.isToonMonster(opp.code) && opp != target) {
                    if (!(target.isFaceUp() && RpgAiCardKnowledge.isToonMonster(target.code))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private boolean hasCheaperEligibleAttackerForBanish(List<CmdEntry> allAttackable, int mySeq, int myLossVal,
                                                        RpgAiDuelState.CardSlot opp,
                                                        List<RpgAiDuelState.CardSlot> oppMons) {
        if (allAttackable == null || allAttackable.size() <= 1) return false;
        for (CmdEntry other : allAttackable) {
            if (other.sequence == mySeq) continue;
            int otherAtk = getFieldMonsterAtk(0, other.sequence, other.code);
            if (!isAttackerLegallyAbleToAttack(other, otherAtk, oppMons, opp)) continue;
            int otherLoss = computeAttackerLossValue(other.sequence, other.code, otherAtk);
            if (otherLoss >= myLossVal) continue;
            if (opp.isAttackPos()) {
                int recoil = Math.max(0, opp.atk - otherAtk);
                if (recoil == 0 || (recoil <= 600 && recoil < state.lp[0] - 1500)) {
                    return true;
                }
            } else {
                int recoil = Math.max(0, opp.def - otherAtk);
                if (recoil == 0 || (recoil <= 500 && recoil < state.lp[0] - 1500)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasCheaperEligibleAttackerForBounce(List<CmdEntry> allAttackable, int mySeq, int myLossVal,
                                                        RpgAiDuelState.CardSlot opp,
                                                        List<RpgAiDuelState.CardSlot> oppMons) {
        if (allAttackable == null || allAttackable.size() <= 1) return false;
        for (CmdEntry other : allAttackable) {
            if (other.sequence == mySeq) continue;
            int otherAtk = getFieldMonsterAtk(0, other.sequence, other.code);
            if (!isAttackerLegallyAbleToAttack(other, otherAtk, oppMons, opp)) continue;
            int otherLoss = computeAttackerLossValue(other.sequence, other.code, otherAtk);
            if (otherLoss >= myLossVal) continue;
            int needed = opp.isAttackPos() ? opp.atk : opp.def;
            if (otherAtk > needed) {
                return true;
            }
        }
        return false;
    }

    private boolean hasStrongerFollowUpAttacker(List<CmdEntry> allAttackable, int mySeq, int myAtk,
                                                List<RpgAiDuelState.CardSlot> oppMons) {
        if (allAttackable == null || allAttackable.size() <= 1) return false;
        boolean messengerActive = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MESSENGER_OF_PEACE)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        for (CmdEntry other : allAttackable) {
            if (other.sequence == mySeq) continue;
            int otherAtk = getFieldMonsterAtk(0, other.sequence, other.code);
            if (messengerActive && otherAtk >= 1500) continue;
            if (other.code == RpgAiCardKnowledge.PANTHER_WARRIOR
                    && !canPantherWarriorAttackProfitably(other.sequence, otherAtk, false)) continue;
            if (other.code == RpgAiCardKnowledge.DARK_ELF && state.lp[0] <= 1000) continue;
            if (otherAtk >= Math.max(1800, myAtk + 300)) {
                return true;
            }
        }
        return false;
    }

    private boolean canOtherAttackersFinishLethal(List<CmdEntry> allAttackable, int excludeSeq, int maxFollowUpAttacks) {
        if (allAttackable == null || allAttackable.size() <= 1 || maxFollowUpAttacks <= 0) return false;
        List<Integer> otherAtks = new ArrayList<>();
        for (CmdEntry other : allAttackable) {
            if (other.sequence == excludeSeq) continue;
            int oAtk = getFieldMonsterAtk(0, other.sequence, other.code);
            if (oAtk > 0) otherAtks.add(oAtk);
        }
        if (otherAtks.isEmpty()) return false;
        Collections.sort(otherAtks, Collections.reverseOrder());
        int sum = 0;
        for (int i = 0; i < Math.min(maxFollowUpAttacks, otherAtks.size()); i++) {
            sum += otherAtks.get(i);
        }
        return sum >= state.lp[1];
    }

    /**
     * Guards against self-deck-out attacks caused by opponent's face-up Gravekeeper's Servant
     * (1 milled card per copy per attack) or blindly poking an unknown face-down DEF monster
     * (potential Needle Worm = 5 milled cards) when remaining deck is critically low.
     * Immediate lethal attacks ALWAYS bypass this guard and win the game!
     */
    private boolean isAttackBlockedByMillDeckOut(int mySeq, int myAtk, RpgAiDuelState.CardSlot opp,
                                                 List<CmdEntry> allAttackable, boolean isDirect) {
        int millCost = countOpponentGravekeepersServant();
        int deckLeft = state.deckCount[0];
        boolean isImmediateLethal = false;
        if (isDirect) {
            isImmediateLethal = myAtk >= state.lp[1];
        } else if (opp != null && opp.isFaceUp() && opp.isAttackPos() && myAtk > opp.atk) {
            isImmediateLethal = (myAtk - opp.atk) >= state.lp[1];
        }
        if (isImmediateLethal) {
            return false; // Immediate lethal wins before next Draw Phase!
        }

        // 1) Under Gravekeeper's Servant: NEVER mill our deck down to 0 on a non-lethal attack,
        //    and in a Mill Mirror NEVER pay Gravekeeper's Servant mill cost for non-lethal chip damage!
        if (millCost > 0) {
            int remainingAfter = deckLeft - millCost;
            if (remainingAfter <= 0) {
                return true;
            }
            if (isMillStyle() && isUnderMillPressure()) {
                return true;
            }
            // Attacking a 0-damage DEF monster (face-up or face-down) when our deck drops to critically
            // low (<= 2 cards, or <= 6 cards against a known Mill deck) is suicidal unless clearing this
            // sole blocker enables follow-up attackers to finish opponent's LP THIS turn within deck budget!
            boolean zeroDamageTarget = !isDirect && (opp == null || opp.isFaceDown() || opp.isDefensePos());
            if (zeroDamageTarget && (remainingAfter <= 2 || (isUnderMillPressure() && remainingAfter <= 6))) {
                boolean canFinishLethalThisTurn = state.getMonsters(1).size() == 1
                        && canOtherAttackersFinishLethal(allAttackable, mySeq, remainingAfter / millCost);
                if (!canFinishLethalThisTurn) {
                    return true;
                }
            }
        }

        // 2) Even without Gravekeeper's Servant: if opponent is publicly playing a Mill engine
        //    (Needle Worm / Spear Cretin / Morphing Jar seen in GY or field) and our deck has <= 5 cards,
        //    do NOT blindly flip an unknown face-down DEF monster for 0 damage into a lethal 5-card Needle Worm!
        if (!isDirect && opp != null && opp.isFaceDown() && deckLeft <= 5 && hasOpponentPublicMillEngine()) {
            boolean canFinishLethalThisTurn = state.getMonsters(1).size() == 1
                    && canOtherAttackersFinishLethal(allAttackable, mySeq,
                    allAttackable != null ? allAttackable.size() - 1 : 0);
            if (!canFinishLethalThisTurn) {
                return true;
            }
        }
        return false;
    }

    /**
     * Prevents destroying a face-up Spear Cretin (暗黑使魔, 500/500) for non-lethal chip damage when
     * its armed graveyard trigger would hand opponent a free Monster Reborn (e.g. reviving Needle Worm,
     * Morphing Jar, Cyber Jar, or a superior beatstick) while giving us nothing (full Monster Zones)
     * or a worse trade. Immediate lethal attacks ALWAYS bypass this guard!
     */
    private boolean shouldAvoidKillingFaceUpSpearCretin(RpgAiDuelState.CardSlot opp, int myAtk) {
        if (opp == null || !opp.isFaceUp() || opp.code != RpgAiCardKnowledge.SPEAR_CRETIN) {
            return false;
        }
        int battleDamage = (opp.isAttackPos() && myAtk > opp.atk) ? (myAtk - opp.atk) : 0;
        if (battleDamage >= state.lp[1]) {
            return false; // Immediate lethal wins before Spear Cretin resolves!
        }
        boolean oppHasAnyGyMonster = false;
        boolean oppHasMillOrFlipRevive = false;
        int oppBestGyThreat = 0;
        for (RpgAiDuelState.CardSlot g : state.grave[1]) {
            if (g == null) continue;
            RpgCard card = state.lookupCard(g.code);
            boolean isMon = (card != null && card.isMonster()) || g.atk > 0 || g.def > 0;
            if (!isMon) continue;
            oppHasAnyGyMonster = true;
            int threat = Math.max(Math.max(g.atk, g.def),
                    card != null ? Math.max(card.atk, card.def) : 0);
            if (threat > oppBestGyThreat) oppBestGyThreat = threat;
            if (g.code == RpgAiCardKnowledge.NEEDLE_WORM
                    || g.code == RpgAiCardKnowledge.CYBER_JAR
                    || g.code == RpgAiCardKnowledge.MORPHING_JAR
                    || g.code == RpgAiCardKnowledge.SPEAR_CRETIN
                    || g.code == RpgAiCardKnowledge.MAN_EATER_BUG
                    || g.code == RpgAiCardKnowledge.PENGUIN_SOLDIER
                    || g.code == RpgAiCardKnowledge.MAGICIAN_OF_FAITH) {
                oppHasMillOrFlipRevive = true;
            }
        }
        if (!oppHasAnyGyMonster) {
            return false; // Nothing for opponent to revive!
        }
        int myBestGyThreat = 0;
        if (state.getFreeMainMzoneCount(0) > 0) {
            for (RpgAiDuelState.CardSlot g : state.grave[0]) {
                if (g == null) continue;
                RpgCard card = state.lookupCard(g.code);
                boolean isMon = (card != null && card.isMonster()) || g.atk > 0 || g.def > 0;
                if (!isMon) continue;
                int threat = Math.max(Math.max(g.atk, g.def),
                        card != null ? Math.max(card.atk, card.def) : 0);
                if (threat > myBestGyThreat) myBestGyThreat = threat;
            }
        }
        // Mill deck / full M-zone / low deck: never hand opponent a free Needle Worm / Jar / Flip revive!
        if (oppHasMillOrFlipRevive && (state.getFreeMainMzoneCount(0) == 0
                || state.deckCount[0] <= 12
                || isMillStyle()
                || battleDamage < 1500)) {
            return true;
        }
        // Full M-zone (we get ZERO revive!) or opponent gets a much stronger monster than we do for tiny chip damage
        if (state.getFreeMainMzoneCount(0) == 0 && (oppBestGyThreat >= 1200 || battleDamage < 1500)) {
            return true;
        }
        if (oppBestGyThreat > myBestGyThreat + 300 && battleDamage < 1500) {
            return true;
        }
        return false;
    }

    private int evaluateBestAttackForMonster(CmdEntry attacker, int myAtk, List<RpgAiDuelState.CardSlot> oppMons) {
        return evaluateBestAttackForMonster(attacker, myAtk, oppMons, Collections.singletonList(attacker), null);
    }

    private int evaluateBestAttackForMonster(CmdEntry attacker, int myAtk, List<RpgAiDuelState.CardSlot> oppMons,
                                             List<CmdEntry> allAttackable, int[] bestTargetSeqOut) {
        if (attacker.code == RpgAiCardKnowledge.PANTHER_WARRIOR
                && !canPantherWarriorAttackProfitably(attacker.sequence, myAtk, false)) {
            return -1;
        }
        // Dark Elf pays 1000 LP BEFORE damage calculation to declare an attack:
        // attacking at LP <= 1000 is instant self-suicide (LP drops straight to 0)!
        if (attacker.code == RpgAiCardKnowledge.DARK_ELF && state.lp[0] <= 1000) {
            return -1;
        }
        boolean messengerActive = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MESSENGER_OF_PEACE)
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
        if (messengerActive && myAtk >= 1500) {
            return -1;
        }

        // OCG Toon Monster rule: if opponent controls ANY face-up Toon monster, our Toon monster
        // MUST attack opponent's Toon monster (cannot attack non-Toons or directly)!
        // Conversely, if opponent controls NO Toon monsters and diratt != 0, Toon can attack directly!
        List<RpgAiDuelState.CardSlot> legalTargets = oppMons;
        if (RpgAiCardKnowledge.isToonMonster(attacker.code)) {
            List<RpgAiDuelState.CardSlot> oppToons = new ArrayList<>();
            for (RpgAiDuelState.CardSlot opp : oppMons) {
                if (opp.isFaceUp() && RpgAiCardKnowledge.isToonMonster(opp.code)) {
                    oppToons.add(opp);
                }
            }
            if (!oppToons.isEmpty()) {
                legalTargets = oppToons;
            } else if (attacker.desc != 0) {
                if (isAttackBlockedByMillDeckOut(attacker.sequence, myAtk, null, allAttackable, true)) {
                    return -1;
                }
                // Direct attack over opponent's non-Toon board!
                if (bestTargetSeqOut != null) bestTargetSeqOut[0] = -1;
                return 1900 + myAtk;
            }
        }

        int bestTargetScore = -1;
        int bestTargetSeq = -1;
        boolean isSearcher = RpgAiCardKnowledge.isSearcherMonster(attacker.code);
        boolean isStolen = isStolenSlot(attacker.sequence);
        int myLossVal = computeAttackerLossValue(attacker.sequence, attacker.code, myAtk);
        boolean hasStrongerFollowUp = hasStrongerFollowUpAttacker(allAttackable, attacker.sequence, myAtk, oppMons);

        for (RpgAiDuelState.CardSlot opp : legalTargets) {
            if (isAttackBlockedByMillDeckOut(attacker.sequence, myAtk, opp, allAttackable, false)) {
                continue;
            }
            if (shouldAvoidKillingFaceUpSpearCretin(opp, myAtk)) {
                continue;
            }
            int score = -1;
            if (opp.isFaceUp() && isBattleBanishRetaliation(opp.code)) {
                // Mandatory battle-banish retaliation (e.g. D.D. Warrior):
                // 1) Immediate lethal always wins.
                if (opp.isAttackPos() && myAtk > opp.atk && (myAtk - opp.atk) >= state.lp[1]) {
                    score = 10000 + (myAtk - opp.atk);
                } else if (hasCheaperEligibleAttackerForBanish(allAttackable, attacker.sequence, myLossVal, opp, oppMons)) {
                    // NEVER banish a boss like Red-Eyes (2400) when a cheaper beater like Headless Knight (1600)
                    // or a stolen monster can clear D.D. Warrior instead!
                    score = -1;
                } else if (isStolen) {
                    // Trading opponent's stolen monster for their D.D. Warrior is a massive +1!
                    int recoil = opp.isAttackPos() ? Math.max(0, opp.atk - myAtk) : Math.max(0, opp.def - myAtk);
                    if (recoil < state.lp[0] - 1500) {
                        score = 2200 + (opp.isAttackPos() ? opp.atk : opp.def) - recoil;
                    }
                } else if (opp.isAttackPos()) {
                    if (myAtk > opp.atk) {
                        if (hasStrongerFollowUp) {
                            // Cheaper beater clears D.D. Warrior so our bigger boss survives to crush the board!
                            score = 1850 + (myAtk - opp.atk) / 2;
                        } else if (myLossVal >= 2000) {
                            // Lone boss vs ATK D.D. Warrior: prefer killing clean targets first
                            score = 900 + (myAtk - opp.atk) / 2;
                        } else {
                            score = 1400 + (myAtk - opp.atk) / 2;
                        }
                    } else if (myAtk == opp.atk
                            || (hasStrongerFollowUp && (opp.atk - myAtk) <= 600
                            && (opp.atk - myAtk) < state.lp[0] - 1500)) {
                        score = 1750 - (opp.atk - myAtk);
                    }
                } else {
                    // Face-up DEF D.D. Warrior (1000 DEF):
                    if (myAtk >= opp.def) {
                        if (hasStrongerFollowUp) {
                            // Cheaper beater clears DEF D.D. Warrior first, keeping our high-ATK boss alive!
                            score = 1850 - Math.max(0, myAtk - opp.def) / 8;
                        } else if (myLossVal >= 2000) {
                            // Lone high-value boss (e.g. Red-Eyes 2400) vs 0-damage DEF D.D. Warrior:
                            // hold back and force opponent to switch to ATK & take 1200+ LP or let us draw removal!
                            score = -1;
                        } else {
                            // Lone normal Lv4 beater: acceptable 1-for-1 trade if no clean target exists
                            score = 850;
                        }
                    } else if (hasStrongerFollowUp && (opp.def - myAtk) <= 500
                            && (opp.def - myAtk) < state.lp[0] - 1500) {
                        score = 1600 - (opp.def - myAtk);
                    }
                }
            } else if (opp.isFaceUp() && opp.isAttackPos()) {
                if (myAtk > opp.atk) {
                    if (!hasOpponentActiveTornadoWall() && (myAtk - opp.atk) >= state.lp[1]) {
                        // Immediate lethal battle damage ALWAYS beats non-lethal kills on larger monsters!
                        score = 10000 + (myAtk - opp.atk);
                    } else {
                        // Prefer using the smallest attacker that beats this target, saving big beaters for direct hits;
                        // prioritize Megamorph-doubled attackers (+900) so they deal 2x damage before LP flips,
                        // and temporarily stolen attackers (+80) so they are utilized before returning at EP!
                        int megamorphBonus = isAttackerMegamorphDoubled(attacker.sequence, myAtk, attacker.code) ? 900 : 0;
                        score = 2000 + opp.atk - (myAtk - opp.atk) / 4 + (isStolen ? 80 : 0) + megamorphBonus;
                        if (isBattleBounceRetaliation(opp.code)) {
                            if (hasCheaperEligibleAttackerForBounce(allAttackable, attacker.sequence, myLossVal, opp, oppMons)
                                    && myLossVal >= 2200) {
                                score = -1;
                            } else {
                                score -= (myLossVal >= 2200 ? 900 : 400);
                            }
                        }
                    }
                } else if (myAtk == opp.atk) {
                    // Crash trade if stolen, searcher, or we have more monsters
                    if (isStolen || isSearcher || state.getMonsters(0).size() > oppMons.size()) {
                        score = 800 + opp.atk / 2;
                    }
                } else {
                    // Suicide ONLY for stolen monster crash if LP is safe
                    if (isStolen && (opp.atk - myAtk) < state.lp[0] - 1500) {
                        score = 300;
                    }
                }
            } else if (opp.isFaceUp() && opp.isDefensePos()) {
                if (myAtk > opp.def) {
                    // Prefer the smallest attacker that cleanly beats DEF, saving bigger bosses for face-down/direct hits!
                    score = 1500 + opp.def / 2 - (myAtk - opp.def) / 4 + (isStolen ? 80 : 0);
                    if (isBattleBounceRetaliation(opp.code)) {
                        if (hasCheaperEligibleAttackerForBounce(allAttackable, attacker.sequence, myLossVal, opp, oppMons)
                                && myLossVal >= 2200) {
                            score = -1;
                        } else {
                            score -= (myLossVal >= 2200 ? 850 : 500);
                        }
                    }
                }
            } else {
                // Face-down defense monster: poke if our ATK beats the era's typical Set DEF.
                // Prefer temporarily stolen monsters first, then cheaper Lv4 beaters that still clear
                // the threshold before risking Tribute/Fusion bosses (e.g. Blue-Eyes 3000) into
                // Man-Eater Bug / Penguin Soldier / Wall of Illusion / D.D. Warrior / Widespread Ruin!
                int threshold = getFaceDownPokeThreshold();
                if (myAtk >= threshold || isStolen) {
                    int bossPenalty = (!isStolen && myLossVal >= 2400) ? 160 : 0;
                    score = 1150 + Math.min(myAtk, 2000) / 8 - bossPenalty + (isStolen ? 450 : 0);
                }
            }

            if (attacker.code == RpgAiCardKnowledge.DARK_ELF && score > 0) {
                boolean isLethalBattle = opp.isFaceUp() && opp.isAttackPos()
                        && myAtk > opp.atk && (myAtk - opp.atk) >= state.lp[1];
                if (state.lp[0] <= 2000 && !isLethalBattle) {
                    // At LP <= 2000, dropping to <= 1000 LP is only justified to remove an immediate lethal threat!
                    boolean removesLethalThreat = opp.isFaceUp() && opp.isAttackPos()
                            && opp.atk >= state.lp[0] && myAtk >= opp.atk;
                    if (!removesLethalThreat) {
                        score = -1;
                    }
                } else if (!isLethalBattle) {
                    // Prefer free attackers (e.g. Gemini Elf) before paying Dark Elf's 1000 LP cost!
                    score = Math.max(1, score - 350);
                }
            }

            if (score > bestTargetScore) {
                bestTargetScore = score;
                bestTargetSeq = opp.sequence;
            }
        }
        if (bestTargetSeqOut != null) {
            bestTargetSeqOut[0] = bestTargetSeq;
        }
        return bestTargetScore;
    }

    private boolean shouldEnterMain2() {
        // 1) Post-battle lethal check: ALWAYS enter Main 2 if Cannon Soldier, Catapult Turtle,
        //    or burn spells in hand can immediately finish the opponent's remaining LP!
        int handBurn = getTotalHandBurnDamage();
        if (handBurn >= state.lp[1]) {
            return true;
        }
        boolean hasCannon = hasMonsterOnField(0, RpgAiCardKnowledge.CANNON_SOLDIER);
        boolean hasCatapult = hasMonsterOnField(0, RpgAiCardKnowledge.CATAPULT_TURTLE);
        int myMonsterCount = state.getMonsters(0).size();
        int fieldBurn = 0;
        if (hasCannon) {
            fieldBurn = myMonsterCount * 500;
        }
        if (hasCatapult) {
            int catBurn = getMaxCatapultTurtleBurn();
            fieldBurn = Math.max(fieldBurn, catBurn);
            if (hasCannon && myMonsterCount >= 2) {
                fieldBurn = Math.max(fieldBurn, catBurn + (myMonsterCount - 1) * 500);
            }
        }
        if (fieldBurn + handBurn >= state.lp[1]) {
            return true;
        }
        // In Exodia/Burn decks, enter Main 2 to tribute Sangan/Witch with Cannon Soldier after attacking
        if (hasCannon && (isExodiaStyle() || isBurnStyle())
                && (hasMonsterOnField(0, RpgAiCardKnowledge.SANGAN)
                || hasMonsterOnField(0, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST))) {
            return true;
        }

        // Check if we have traps in hand that we would actually set (respecting 5th S/T zone reservation
        // and duplicate / redundant attack-trap limits)
        int freeSzone = state.getFreeMainSzoneCount(0);
        if (freeSzone > 0) {
            for (RpgAiDuelState.CardSlot c : state.hand[0]) {
                if (c != null && (c.isTrap() || isKnownTrap(c.code))
                        && !shouldAvoidDuplicateTrapSet(c.code)
                        && !shouldAvoidOvercommittingAttackTraps(c.code, freeSzone)
                        && (freeSzone >= 2 || isEmergencyLastSzoneTrapAllowed(c.code))) {
                    return true;
                }
            }
        }
        // Check if opponent still has a monster after Battle Phase and we hold removal (e.g. kill small monster in BP -> Fissure isolated Boss in M2!)
        if (!state.getMonsters(1).isEmpty()) {
            for (RpgAiDuelState.CardSlot c : state.hand[0]) {
                if (c == null) continue;
                if (c.code == RpgAiCardKnowledge.FISSURE
                        || c.code == RpgAiCardKnowledge.RAIGEKI
                        || c.code == RpgAiCardKnowledge.DARK_HOLE
                        || c.code == RpgAiCardKnowledge.TRIBUTE_TO_THE_DOOMED) {
                    return true;
                }
            }
        }
        // Check if we have a stolen monster & Cannon Soldier or tribute monster
        if (state.hasStolenMonsterOnMyField()) return true;
        // Check if we have a monster we haven't summoned yet
        if (!state.normalSummonedThisTurn) return true;
        return false;
    }

    private boolean hasFaceUpAttackingSearcher() {
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (m.isFaceUp() && m.isAttackPos() && RpgAiCardKnowledge.isSearcherMonster(m.code)
                    && canMonsterAttackProfitably(Math.max(m.atk, state.getCardBaseAtk(m.code)))) {
                return true;
            }
        }
        return false;
    }

    private boolean hasStolenPositiveAtkMonster() {
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (m.isStolenFromOpponent() && m.isFaceUp() && m.atk > 0) {
                return true;
            }
        }
        return false;
    }

    // =========================================================================
    // MSG_SELECT_CHAIN (Traps, Quick-Plays, Triggers)
    // =========================================================================

    public int chooseChain(ByteBuffer data) {
        if (data.remaining() < 11) return -1;
        data.get(); // selecting_player
        int count = data.get() & 0xFF;
        data.get(); // specount
        data.getInt(); // hint0
        data.getInt(); // hint1

        List<ChainItem> items = new ArrayList<>();
        boolean anyForced = false;
        for (int i = 0; i < count && data.remaining() >= 14; i++) {
            int flag = data.get() & 0xFF;
            boolean forced = (data.get() & 0xFF) != 0;
            if (forced) anyForced = true;
            int code = data.getInt();
            int ctrl = data.get() & 0xFF;
            int loc = data.get() & 0xFF;
            int seq = data.get() & 0xFF;
            int subSeq = data.get() & 0xFF;
            int desc = data.getInt();
            items.add(new ChainItem(flag, forced, code, ctrl, state.localPlayer(ctrl & 1), loc, seq, subSeq, desc, i));
        }

        if (items.isEmpty()) return -1;

        // First: if any forced trigger exists, pick the first forced one
        if (anyForced) {
            for (ChainItem it : items) {
                if (it.forced) {
                    setPendingActivatingCode(it.code);
                    return it.index;
                }
            }
            setPendingActivatingCode(items.get(0).code);
            return items.get(0).index;
        }

        // Evaluate optional chains tactically
        ChainItem best = null;
        int bestScore = 0;
        for (ChainItem it : items) {
            int score = scoreChainItem(it);
            if (score > bestScore) {
                bestScore = score;
                best = it;
            }
        }
        if (best != null) {
            setPendingActivatingCode(best.code);
            return best.index;
        }
        return -1; // Pass
    }

    /**
     * Returns true if we already have an activation of one of {@code codes} on the current chain
     * that has NOT been threatened with negation by a later opponent chain link (e.g. Seven Tools,
     * Solemn Judgment, Royal Decree, Magic Jammer). Prevents double-firing 2 Trap Holes, 2 Mirror
     * Forces, Mirror Force + Waboku, etc. in the same chain!
     */
    private boolean hasActiveUnnegatedMyChain(int... codes) {
        int n = state.currentChain.size();
        for (int i = 0; i < n; i++) {
            RpgAiDuelState.ChainLink link = state.currentChain.get(i);
            if (link.controller != 0) continue;
            boolean match = false;
            for (int c : codes) {
                if (link.code == c) {
                    match = true;
                    break;
                }
            }
            if (!match) continue;

            boolean negatedByOpponent = false;
            for (int j = i + 1; j < n; j++) {
                RpgAiDuelState.ChainLink later = state.currentChain.get(j);
                if (later.controller == 1 && isOpponentNegateTrapOrCounter(later.code)) {
                    negatedByOpponent = true;
                    break;
                }
            }
            if (!negatedByOpponent) {
                return true;
            }
        }
        return false;
    }

    private boolean isOpponentNegateTrapOrCounter(int code) {
        return code == RpgAiCardKnowledge.SEVEN_TOOLS
                || code == RpgAiCardKnowledge.SOLEMN_JUDGMENT
                || code == RpgAiCardKnowledge.ROYAL_DECREE
                || code == RpgAiCardKnowledge.MAGIC_JAMMER;
    }

    private boolean isLikelyTrapCode(int code) {
        if (isKnownTrap(code)) return true;
        RpgCard c = state.lookupCard(code);
        return c != null && "trap".equalsIgnoreCase(c.frameType);
    }

    private boolean isMustTrapHoleEffectMonster(int code) {
        return code == RpgAiCardKnowledge.CANNON_SOLDIER
                || code == RpgAiCardKnowledge.CYBER_STEIN
                || code == RpgAiCardKnowledge.TIME_WIZARD
                || code == RpgAiCardKnowledge.WALL_OF_ILLUSION
                || code == RpgAiCardKnowledge.JINZO
                || code == RpgAiCardKnowledge.MAHA_VAILO
                || code == RpgAiCardKnowledge.GOBLIN_ATTACK_FORCE;
    }

    /**
     * Tactically evaluates whether to fire Trap Hole immediately on the opponent's just-summoned
     * monster or hold it for a bigger future boss (e.g. Dark Magician / Gaia / Blue-Eyes / Summoned Skull).
     */
    private int scoreTrapHoleActivation() {
        int targetCode = state.lastOppSummonedCode;
        // Fallback when summon event wasn't observed (e.g. synthetic unit prompt)
        if (targetCode == 0) return 850;

        int targetAtk = state.lastOppSummonedAtk > 0
                ? state.lastOppSummonedAtk
                : state.getCardBaseAtk(targetCode);
        int targetLv = state.lastOppSummonedLevel > 0
                ? state.lastOppSummonedLevel
                : state.getCardLevel(targetCode);

        // Compute opponent's total attacking power including the newly summoned monster
        int oppTotalAtk = state.getTotalFaceUpAtk(1);
        RpgAiDuelState.CardSlot summonedSlot = (state.lastOppSummonedSeq >= 0 && state.lastOppSummonedSeq < 7)
                ? state.mzone[1][state.lastOppSummonedSeq] : null;
        if (summonedSlot == null || summonedSlot.code != targetCode || !summonedSlot.isAttackPos()) {
            oppTotalAtk += targetAtk;
        }

        // 1. Always stop immediate lethal or dangerous field/ignition effect monsters!
        if (oppTotalAtk >= state.lp[0]) return 920;
        if (isMustTrapHoleEffectMonster(targetCode)) return 900;

        // 2. Avoid wasting Trap Hole on Sangan / Witch (triggers their free deck search) unless LP is critical
        if (RpgAiCardKnowledge.isSearcherMonster(targetCode) && state.lp[0] > targetAtk + 1500) {
            return 0;
        }

        // 3. Always fire on era boss-tier monsters (e.g. Dark Magician 2500, Gaia 2300, Blue-Eyes 3000, Summoned Skull 2500)
        //    or any Tribute-Summoned Lv5+ monster (massive 2-for-1 / 3-for-1 tempo swing!)
        if (targetAtk >= state.eraBossAtk
                || (state.isTributeSummonEnabled() && targetLv >= 5)) {
            return 900;
        }

        int myBestFieldAtk = state.getStrongestAtk(0);
        int myBestFieldDef = state.getStrongestFaceUpDef(0);
        int myBestHandAtk = state.getBestPlayableHandMonsterAtk();
        boolean myBoardEmpty = state.getMonsters(0).isEmpty();
        int oppOtherMaxAtk = 0;
        for (RpgAiDuelState.CardSlot m : state.getMonsters(1)) {
            if (m.sequence == state.lastOppSummonedSeq && m.code == targetCode) continue;
            if (m.isFaceUp() && m.isAttackPos()) {
                oppOtherMaxAtk = Math.max(oppOtherMaxAtk, m.atk);
            }
        }

        // 4. If we ALREADY control a strictly stronger face-up monster on field (e.g. Dark Magician 2500 vs Mammoth 1200)
        //    and opponent can't break our field monster with another attacker -> HOLD Trap Hole for their boss!
        if (myBestFieldAtk > targetAtk && oppOtherMaxAtk <= myBestFieldAtk) {
            return 0;
        }

        // 5. If we control a solid face-up Defense Wall that blocks this monster and opponent has no bigger attacker,
        //    HOLD Trap Hole (if they tribute it later, Trap Hole punishes their boss 2-for-1!)
        if (myBestFieldDef > targetAtk && oppOtherMaxAtk <= myBestFieldDef && state.lp[0] > 2000) {
            return 0;
        }

        // 6. Stall/combo styles (Exodia / Burn) don't rely on battle beatdowns: clear incoming attackers!
        if (isExodiaStyle() || isBurnStyle()) {
            return 850;
        }

        // 7. If opponent only has this single lower monster, our LP is healthy, and we hold a clearly stronger
        //    playable monster in hand (e.g. Dark Magician 2500 / Gaia 2300 in Vol.1 vs Mammoth 1200, or an 1800
        //    beater vs a 1200 monster in late 1999) that will beat over it next turn for free +1 card advantage,
        //    HOLD Trap Hole to snipe their real boss!
        int potentialDamage = myBoardEmpty ? oppTotalAtk : Math.max(0, oppTotalAtk - myBestFieldAtk);
        boolean lpSafe = (state.lp[0] - potentialDamage >= 3000) && (potentialDamage <= state.lp[0] / 3);
        if (lpSafe && oppOtherMaxAtk == 0
                && myBestHandAtk >= targetAtk + 400
                && targetAtk <= state.eraTopLowerAtk) {
            return 0;
        }

        return 850;
    }

    private int scoreChainItem(ChainItem it) {
        int code = it.code;
        RpgAiDuelState.ChainLink top = state.currentChain.isEmpty()
                ? null : state.currentChain.get(state.currentChain.size() - 1);
        boolean oppTopChain = top != null && top.controller == 1;

        switch (code) {
            case RpgAiCardKnowledge.CRUSH_CARD_VIRUS: {
                // Never double-chain two Crush Card Viruses on the same chain
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.CRUSH_CARD_VIRUS)) return 0;
                boolean oppHasFaceUp1500 = false;
                for (RpgAiDuelState.CardSlot m : state.getMonsters(1)) {
                    if (m.isFaceUp() && m.atk >= 1500) {
                        oppHasFaceUp1500 = true;
                        break;
                    }
                }
                // Pre-2015 OCG Crush Card Virus stays active for 3 opponent turns (destroys ALL >=1500 ATK draws).
                // Never fire a redundant 2nd CCV while Virus #1 is still active unless opponent currently controls
                // a face-up >=1500 ATK monster on board (e.g. revived from GY / Special Summoned from Extra Deck).
                if (state.myCrushCardVirusOppTurnsLeft > 0) {
                    return oppHasFaceUp1500 ? 900 : 0;
                }
                // Against a known Mill deck or Messenger of Peace stall deck that has shown ZERO >=1500 ATK
                // monsters on field or in GY, Crush Card Virus is a complete blank: do NOT sacrifice monsters
                // (not even Sangan/Witch, which are our only <1500 attackers and searching self-mills us vs Mill!).
                boolean oppStallLock = isUnderMillPressure()
                        || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE);
                if (!oppHasFaceUp1500 && oppStallLock) {
                    boolean oppEverHad1500 = false;
                    for (RpgAiDuelState.CardSlot g : state.grave[1]) {
                        if (g != null && Math.max(g.atk, state.getCardBaseAtk(g.code)) >= 1500) {
                            oppEverHad1500 = true;
                            break;
                        }
                    }
                    if (!oppEverHad1500) {
                        return 0;
                    }
                }
                // Never fire CCV unprovoked during OUR OWN attack declaration — tributing our own declaring
                // attacker (e.g., Sangan 1000, Mask of Darkness 900, or a Megamorph-halved DARK monster) cancels
                // the attack for 0 damage! Let the attack connect first, then fire CCV after Damage Step / M2 / Opp DP.
                // (If opponent chained Mirror Force / removal / MST, oppTopChain is true and chaining CCV is good!)
                if (state.isMyTurn() && state.isBattlePhase()
                        && state.lastAttackerLocalCtrl == 0 && state.lastAttackerSeq >= 0
                        && !oppTopChain) {
                    return 0;
                }
                // Never tribute away an immediate battle lethal on our own Main Phase 1 when unprovoked!
                if (state.isMyTurn() && !state.isMain2() && !oppTopChain && !oppHasFaceUp1500
                        && hasImmediateBoardLethalNow()) {
                    return 0;
                }
                // Even when no virus is active, on our own turn if opponent has no >=1500 face-up monster
                // and 0 cards in hand, wait for opponent's Draw Phase so we catch their draw too.
                if (state.isMyTurn() && !oppHasFaceUp1500 && state.hand[1].isEmpty()) {
                    return 0;
                }
                // Always fire Crush Card Virus! Especially devastating in 1999-2000 OCG!
                return 1000;
            }

            case RpgAiCardKnowledge.MIRROR_FORCE:
                // Never stack Mirror Force with another Mirror Force, Mirror Wall, Negate Attack, or Waboku
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.MIRROR_WALL,
                        RpgAiCardKnowledge.NEGATE_ATTACK,
                        RpgAiCardKnowledge.WABOKU)) {
                    return 0;
                }
                if (!state.isMyTurn() && state.isBattlePhase() && shouldActivateMirrorForce()) {
                    return 950;
                }
                return 0;

            case RpgAiCardKnowledge.MIRROR_WALL:
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.MIRROR_WALL,
                        RpgAiCardKnowledge.NEGATE_ATTACK,
                        RpgAiCardKnowledge.WABOKU)) {
                    return 0;
                }
                if (!state.isMyTurn() && state.isBattlePhase() && state.lastAttackerLocalCtrl == 1
                        && !state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MIRROR_WALL)
                        && shouldActivateMirrorWallOnAttack()) {
                    return 910;
                }
                return 0;

            case RpgAiCardKnowledge.NEGATE_ATTACK:
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.MIRROR_WALL,
                        RpgAiCardKnowledge.NEGATE_ATTACK,
                        RpgAiCardKnowledge.MAGICAL_HATS,
                        RpgAiCardKnowledge.WABOKU)) {
                    return 0;
                }
                if (!state.isMyTurn() && state.isBattlePhase() && state.lastAttackerLocalCtrl == 1
                        && shouldInterruptOpponentAttack(false)) {
                    return 840;
                }
                return 0;

            case RpgAiCardKnowledge.MAGICAL_HATS:
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.MIRROR_WALL,
                        RpgAiCardKnowledge.NEGATE_ATTACK,
                        RpgAiCardKnowledge.MAGICAL_HATS,
                        RpgAiCardKnowledge.WABOKU)) {
                    return 0;
                }
                if (!state.isMyTurn() && state.isBattlePhase() && state.lastAttackerLocalCtrl == 1
                        && shouldActivateMagicalHats()) {
                    return 830;
                }
                return 0;

            case RpgAiCardKnowledge.KURIBOH:
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.KURIBOH,
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.NEGATE_ATTACK,
                        RpgAiCardKnowledge.WABOKU,
                        RpgAiCardKnowledge.TORNADO_WALL)) {
                    return 0;
                }
                if (!state.isMyTurn() && state.isBattlePhase() && shouldActivateKuriboh()) {
                    return 880;
                }
                return 0;

            case RpgAiCardKnowledge.TORNADO_WALL:
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.TORNADO_WALL,
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.WABOKU)) {
                    return 0;
                }
                if (!state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.TORNADO_WALL)
                        && !state.isMyTurn() && state.isBattlePhase() && state.lastAttackerLocalCtrl == 1) {
                    return 870;
                }
                return 0;

            case RpgAiCardKnowledge.SHADOW_OF_EYES:
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.SHADOW_OF_EYES)) return 0;
                if (!state.isMyTurn()) {
                    return 790;
                }
                return 0;

            case RpgAiCardKnowledge.GIFT_OF_THE_MYSTICAL_ELF: {
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.GIFT_OF_THE_MYSTICAL_ELF)) return 0;
                int totalMons = state.getMonsters(0).size() + state.getMonsters(1).size();
                if (totalMons >= 3) return 760;
                if (totalMons >= 2 && state.lp[0] <= 3500) return 760;
                if (totalMons >= 1 && oppTopChain && (top.code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER
                        || top.code == RpgAiCardKnowledge.HEAVY_STORM)) {
                    return 710;
                }
                return 0;
            }

            case RpgAiCardKnowledge.GRAVEROBBER:
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.GRAVEROBBER)) return 0;
                // Graverobber returns the stolen Spell at End Phase -> ONLY fire on OUR OWN Main Phase 1!
                if (state.isMyTurn() && state.isMain1()
                        && state.lp[0] >= 3500
                        && getBestOppGraveSpellScore() >= 55) {
                    return 780;
                }
                return 0;

            case RpgAiCardKnowledge.DE_FUSION:
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.DE_FUSION)) return 0;
                if (hasOppFaceUpFusionMonster()) {
                    return 920;
                }
                return 0;

            case RpgAiCardKnowledge.MULTIPLY:
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.MULTIPLY)) return 0;
                if (!state.isMyTurn() && state.isBattlePhase()
                        && state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.KURIBOH)
                        && state.getFreeMainMzoneCount(0) >= 2) {
                    return 850;
                }
                return 0;

            case RpgAiCardKnowledge.SHADOW_SPELL:
            case RpgAiCardKnowledge.SPELLBINDING_CIRCLE:
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.SHADOW_SPELL,
                        RpgAiCardKnowledge.SPELLBINDING_CIRCLE,
                        RpgAiCardKnowledge.MIRROR_FORCE)) {
                    return 0;
                }
                if (!state.isMyTurn() && state.getStrongestAtk(1) >= state.eraTypicalLowerAtk) {
                    return 810;
                }
                return 0;

            case RpgAiCardKnowledge.CALL_OF_THE_HAUNTED:
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.CALL_OF_THE_HAUNTED)) return 0;
                if (state.getFreeMainMzoneCount(0) > 0 && !state.grave[0].isEmpty()) {
                    if (!state.isMyTurn() && state.isBattlePhase()) return 860;
                    if (state.isMyTurn()) return 780;
                }
                return 0;

            case RpgAiCardKnowledge.TRAP_HOLE:
                // Never waste a second Trap Hole on the same summon when ours is already resolving!
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.TRAP_HOLE,
                        RpgAiCardKnowledge.ACID_TRAP_HOLE,
                        RpgAiCardKnowledge.CRUSH_CARD_VIRUS)) {
                    return 0;
                }
                return scoreTrapHoleActivation();

            case RpgAiCardKnowledge.ACID_TRAP_HOLE: {
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.TRAP_HOLE,
                        RpgAiCardKnowledge.ACID_TRAP_HOLE,
                        RpgAiCardKnowledge.CRUSH_CARD_VIRUS)) {
                    return 0;
                }
                // Acid Trap Hole targets ANY face-down Defense monster on the field!
                // NEVER activate unless the OPPONENT controls a face-down Defense monster
                // (otherwise it is forced to flip and blow up our own Set monster like Magician of Faith!).
                boolean oppHasFaceDownDef = false;
                for (RpgAiDuelState.CardSlot m : state.getMonsters(1)) {
                    if (m.isFaceDown() && m.isDefensePos()) {
                        oppHasFaceDownDef = true;
                        break;
                    }
                }
                return oppHasFaceDownDef ? 850 : 0;
            }

            case RpgAiCardKnowledge.SOLEMN_JUDGMENT:
                // Never stack a second Solemn Judgment on top of our own unnegated negate!
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.SOLEMN_JUDGMENT,
                        RpgAiCardKnowledge.MAGIC_JAMMER,
                        RpgAiCardKnowledge.SEVEN_TOOLS,
                        RpgAiCardKnowledge.HORN_OF_HEAVEN)) {
                    return 0;
                }
                // Only pay half LP to negate genuinely game-swinging opponent cards/summons or lethal threats!
                if (oppTopChain && shouldSolemnOpponentSpellOrTrap(top.code)) {
                    return 900;
                }
                if (!state.isMyTurn() && state.currentChain.isEmpty() && shouldSolemnOpponentSummon()) {
                    return 750;
                }
                return 0;

            case RpgAiCardKnowledge.SEVEN_TOOLS:
                if (oppTopChain && state.lp[0] > 1500) {
                    return 880;
                }
                return 0;

            case RpgAiCardKnowledge.MAGIC_JAMMER:
                if (oppTopChain && RpgAiCardKnowledge.HIGH_THREAT_SPELLS_TO_NEGATE.contains(top.code)
                        && !state.hand[0].isEmpty()
                        && (!isPureBackrowRemovalSpell(top.code) || state.getSpellTraps(0).size() >= 2)) {
                    return 870;
                }
                return 0;

            case RpgAiCardKnowledge.ROYAL_DECREE:
                if (oppTopChain && isLikelyTrapCode(top.code)
                        && !hasActiveUnnegatedMyChain(RpgAiCardKnowledge.ROYAL_DECREE)) {
                    return 820;
                }
                return 0;

            case RpgAiCardKnowledge.WABOKU:
                // Never double-activate Waboku in the same turn or stack on top of our own attack-stopping trap
                if (state.wabokuActivatedThisTurn || hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.WABOKU,
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.WIDESPREAD_RUIN,
                        RpgAiCardKnowledge.MAGIC_CYLINDER,
                        RpgAiCardKnowledge.NEGATE_ATTACK,
                        RpgAiCardKnowledge.KUNAI_WITH_CHAIN,
                        RpgAiCardKnowledge.RING_OF_DESTRUCTION)) {
                    return 0;
                }
                // ONLY activate Waboku during opponent's Battle Phase when a LIVE opponent attacker genuinely threatens us!
                // Checking mzone[1][lastAttackerSeq] != null prevents firing Waboku AFTER Mirror Force / Widespread Ruin
                // already resolved and destroyed the attacking monster!
                if (!state.isMyTurn() && state.isBattlePhase()) {
                    boolean attackerStillAlive = state.lastAttackerLocalCtrl == 1
                            && (state.lastAttackerSeq < 0
                            || (state.lastAttackerSeq < 7 && state.mzone[1][state.lastAttackerSeq] != null));
                    if (attackerStillAlive && shouldInterruptOpponentAttack(false)) {
                        return 800;
                    }
                }
                // Or if opponent is about to destroy our Waboku with Feather Duster/Heavy Storm
                if (oppTopChain && (top.code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER
                        || top.code == RpgAiCardKnowledge.HEAVY_STORM)
                        && !state.isMyTurn() && !state.getMonsters(1).isEmpty()) {
                    return 700;
                }
                return 0;

            case RpgAiCardKnowledge.KUNAI_WITH_CHAIN:
                // Iconic 1999 DM2 battle trap: stop opponent's attack (switch to DEF) and/or buff +500 ATK!
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.KUNAI_WITH_CHAIN,
                        RpgAiCardKnowledge.METALMORPH,
                        RpgAiCardKnowledge.REINFORCEMENTS,
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.WABOKU)) {
                    return 0;
                }
                if (state.isBattlePhase()) {
                    if (!state.isMyTurn() && state.lastAttackerLocalCtrl == 1
                            && shouldInterruptOpponentAttack(true)) {
                        return 830;
                    }
                    if (state.isMyTurn() && shouldActivateBattleBuffTrap(RpgAiCardKnowledge.KUNAI_WITH_CHAIN, false)) {
                        return 770;
                    }
                }
                return 0;

            case RpgAiCardKnowledge.CASTLE_WALLS:
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.CASTLE_WALLS,
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.WABOKU)) {
                    return 0;
                }
                // Only use +500 DEF when opponent is attacking one of our Defense monsters
                if (!state.isMyTurn() && state.isBattlePhase()
                        && state.lastAttackerLocalCtrl == 1
                        && state.lastDefenderLocalCtrl == 0
                        && state.lastDefenderSeq >= 0 && state.lastDefenderSeq < 7) {
                    RpgAiDuelState.CardSlot defSlot = state.mzone[0][state.lastDefenderSeq];
                    if (defSlot != null && defSlot.isDefensePos()) {
                        return 720;
                    }
                }
                return 0;

            case RpgAiCardKnowledge.JUST_DESSERTS: {
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.JUST_DESSERTS)) return 0;
                int oppCount = state.getMonsters(1).size();
                if (oppCount == 0) return 0;
                int burn = oppCount * 500;
                if (burn >= state.lp[1]) return 960; // immediate lethal!
                if (oppCount >= 2) return 780;
                if (oppTopChain && (top.code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER
                        || top.code == RpgAiCardKnowledge.HEAVY_STORM)) {
                    return 720; // chain before destruction for free 500 burn
                }
                return 0;
            }

            case RpgAiCardKnowledge.HORN_OF_HEAVEN: {
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.HORN_OF_HEAVEN,
                        RpgAiCardKnowledge.SOLEMN_JUDGMENT)) {
                    return 0;
                }
                // Tribute 1 monster to negate a summon: only worth it against a real Boss/threat
                // when we have a weaker/expendable monster (or Sangan/Witch) to tribute!
                if (!state.isMyTurn() && state.currentChain.isEmpty() && !state.getMonsters(0).isEmpty()) {
                    int summonCode = state.lastOppSummonedCode;
                    int summonAtk = summonCode != 0 ? state.lastOppSummonedAtk : state.getStrongestAtk(1);
                    int weakestMyVal = Integer.MAX_VALUE;
                    boolean hasSearcher = false;
                    for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
                        if (RpgAiCardKnowledge.isSearcherMonster(m.code)) hasSearcher = true;
                        weakestMyVal = Math.min(weakestMyVal, m.effectiveCombatValue(state.eraEstimatedFaceDownDef));
                    }
                    boolean worthNegating = summonAtk >= state.eraBossAtk
                            || isMustTrapHoleEffectMonster(summonCode)
                            || (summonAtk >= state.eraTopLowerAtk && (hasSearcher || weakestMyVal + 400 <= summonAtk));
                    if (worthNegating && (hasSearcher || weakestMyVal < summonAtk)) {
                        return 790;
                    }
                }
                return 0;
            }

            case RpgAiCardKnowledge.METALMORPH:
            case RpgAiCardKnowledge.REINFORCEMENTS:
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.METALMORPH,
                        RpgAiCardKnowledge.REINFORCEMENTS,
                        RpgAiCardKnowledge.KUNAI_WITH_CHAIN,
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.WABOKU)) {
                    return 0;
                }
                if (state.isBattlePhase() && shouldActivateBattleBuffTrap(code, false)) {
                    return 760;
                }
                return 0;

            case RpgAiCardKnowledge.DRAGON_CAPTURE_JAR: {
                for (RpgAiDuelState.CardSlot opp : state.getMonsters(1)) {
                    if (opp.isFaceUp() && opp.isAttackPos()) {
                        int race = opp.race != 0 ? opp.race : state.getCardRaceMask(opp.code);
                        if ((race & 0x2000) != 0 && opp.atk >= 1500) {
                            return 720;
                        }
                    }
                }
                return 0;
            }

            case RpgAiCardKnowledge.TWO_PRONGED_ATTACK:
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.TWO_PRONGED_ATTACK,
                        RpgAiCardKnowledge.TRAP_HOLE,
                        RpgAiCardKnowledge.MIRROR_FORCE)) {
                    return 0;
                }
                // Only if opponent has an era-defining boss monster and we have >= 2 expendable monsters
                int bossThreshold = Math.max(state.eraHighThreatAtk, state.eraTopLowerAtk + 400);
                if (state.getStrongestThreatValue(1) >= bossThreshold
                        && state.getStrongestThreatValue(1) > state.getStrongestAtk(0)
                        && state.getMonsters(0).size() >= 2) {
                    return 600;
                }
                return 0;

            case RpgAiCardKnowledge.MAGICIAN_OF_FAITH:
                return state.hasGoodSpellInMyGrave() ? 900 : 0;
            case RpgAiCardKnowledge.MASK_OF_DARKNESS:
                return state.hasGoodTrapInMyGrave() ? 900 : 0;
            case RpgAiCardKnowledge.SANGAN:
            case RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST:
            case RpgAiCardKnowledge.LAST_WILL:
            case RpgAiCardKnowledge.SKELENGEL:
            case RpgAiCardKnowledge.NEEDLE_WORM:
            case RpgAiCardKnowledge.WALL_OF_ILLUSION:
                return 920;
            case RpgAiCardKnowledge.MAN_EATER_BUG:
            case RpgAiCardKnowledge.HANE_HANE:
            case RpgAiCardKnowledge.PENGUIN_SOLDIER:
                return (!state.getMonsters(1).isEmpty() || state.hasStolenMonsterOnMyField()) ? 860 : 0;
            case RpgAiCardKnowledge.ARMED_NINJA:
            case RpgAiCardKnowledge.REAPER_OF_THE_CARDS:
            case RpgAiCardKnowledge.TRAP_MASTER:
                return !state.getSpellTraps(1).isEmpty() ? 840 : 0;
            case RpgAiCardKnowledge.MORPHING_JAR:
                if (isExodiaStyle() && state.getUniqueExodiaPiecesInHand().size() >= 2) return 0;
                return state.hand[0].size() <= 3 ? 750 : 0;
            case RpgAiCardKnowledge.CYBER_JAR:
            case RpgAiCardKnowledge.MORPHING_JAR_2:
            case RpgAiCardKnowledge.PARASITE_PARACIDE:
            case RpgAiCardKnowledge.SINISTER_SERPENT:
            case RpgAiCardKnowledge.SONIC_BIRD:
            case RpgAiCardKnowledge.SENJU_THOUSAND_HANDS:
            case RpgAiCardKnowledge.MYSTIC_TOMATO:
            case RpgAiCardKnowledge.GIANT_RAT:
            case RpgAiCardKnowledge.SHINING_ANGEL:
            case RpgAiCardKnowledge.MOTHER_GRIZZLY:
            case RpgAiCardKnowledge.UFO_TURTLE:
            case RpgAiCardKnowledge.FLYING_KAMAKIRI:
                return 910;

            // ===== 2000 Traps & Quick-Play Spells =====
            case RpgAiCardKnowledge.IMPERIAL_ORDER:
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.IMPERIAL_ORDER)) return 0;
                // Chain to opponent's Spell card (especially high-threat Spells) while our LP is healthy!
                if (oppTopChain && state.lp[0] > 1400) {
                    RpgCard topCard = state.lookupCard(top.code);
                    boolean isSpell = (topCard != null && "spell".equalsIgnoreCase(topCard.frameType))
                            || RpgAiCardKnowledge.HIGH_THREAT_SPELLS_TO_NEGATE.contains(top.code);
                    if (isSpell && !isLikelyTrapCode(top.code)) {
                        return 940;
                    }
                }
                return 0;

            case RpgAiCardKnowledge.RING_OF_DESTRUCTION: {
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.RING_OF_DESTRUCTION)) return 0;
                int bestSafeAtk = getBestRingOfDestructionTargetAtk();
                if (bestSafeAtk <= 0) return 0; // never self-suicide!
                // 1) Immediate non-suicide lethal!
                if (bestSafeAtk >= state.lp[1] && bestSafeAtk < state.lp[0]) {
                    return 990;
                }
                // 2) Opponent's turn (Battle Phase or End Phase) against a strong monster when safe
                if (!state.isMyTurn() && bestSafeAtk < state.lp[0] - 500
                        && (bestSafeAtk >= state.eraTopLowerAtk || bestSafeAtk >= state.getStrongestAtk(0))) {
                    return 895;
                }
                // 3) Chain to opponent's backrow wipe to get value out of Ring before losing it
                if (oppTopChain && (top.code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER
                        || top.code == RpgAiCardKnowledge.HEAVY_STORM
                        || top.code == RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON)
                        && bestSafeAtk < state.lp[0] - 500 && bestSafeAtk >= 1200) {
                    return 830;
                }
                return 0;
            }

            case RpgAiCardKnowledge.MAGIC_CYLINDER:
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.MAGIC_CYLINDER,
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.WIDESPREAD_RUIN,
                        RpgAiCardKnowledge.NEGATE_ATTACK,
                        RpgAiCardKnowledge.WABOKU)) {
                    return 0;
                }
                if (!state.isMyTurn() && state.isBattlePhase() && state.lastAttackerLocalCtrl == 1
                        && shouldActivateMagicCylinder()) {
                    return 940;
                }
                return 0;

            case RpgAiCardKnowledge.WIDESPREAD_RUIN:
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.WIDESPREAD_RUIN,
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.MAGIC_CYLINDER,
                        RpgAiCardKnowledge.NEGATE_ATTACK,
                        RpgAiCardKnowledge.WABOKU)) {
                    return 0;
                }
                if (!state.isMyTurn() && state.isBattlePhase() && state.lastAttackerLocalCtrl == 1
                        && shouldActivateWidespreadRuin()) {
                    return 910;
                }
                return 0;

            case RpgAiCardKnowledge.WINDSTORM_OF_ETAQUA:
            case RpgAiCardKnowledge.MAGICAL_ARM_SHIELD:
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.MAGIC_CYLINDER,
                        RpgAiCardKnowledge.WIDESPREAD_RUIN,
                        RpgAiCardKnowledge.WINDSTORM_OF_ETAQUA,
                        RpgAiCardKnowledge.MAGICAL_ARM_SHIELD,
                        RpgAiCardKnowledge.WABOKU)) {
                    return 0;
                }
                if (!state.isMyTurn() && state.isBattlePhase() && state.lastAttackerLocalCtrl == 1
                        && shouldInterruptOpponentAttack(false)) {
                    return 850;
                }
                return 0;

            case RpgAiCardKnowledge.TIME_MACHINE:
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.TIME_MACHINE)) return 0;
                return state.getFreeMainMzoneCount(0) > 0 ? 840 : 0;

            case RpgAiCardKnowledge.GRAVITY_BIND:
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.GRAVITY_BIND)
                        || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.GRAVITY_BIND)) {
                    return 0;
                }
                if (!state.isMyTurn() && state.isBattlePhase() && state.lastAttackerLocalCtrl == 1
                        && (isBurnStyle() || isExodiaStyle() || isMillStyle() || isPegasusStyle()
                        || state.getStrongestAtk(1) > state.getStrongestAtk(0))) {
                    return 880;
                }
                return 0;

            case RpgAiCardKnowledge.CEASEFIRE: {
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.CEASEFIRE)) return 0;
                int effectMons = 0;
                int oppFaceDowns = 0;
                for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
                    RpgCard c = state.lookupCard(m.code);
                    if (c != null && "effect".equalsIgnoreCase(c.frameType)) effectMons++;
                }
                for (RpgAiDuelState.CardSlot m : state.getMonsters(1)) {
                    if (m.isFaceDown()) {
                        oppFaceDowns++;
                        effectMons++;
                    } else {
                        RpgCard c = state.lookupCard(m.code);
                        if (c != null && "effect".equalsIgnoreCase(c.frameType)) effectMons++;
                    }
                }
                int estBurn = effectMons * 500;
                if (estBurn >= state.lp[1]) return 975;
                if (estBurn >= 1500 || oppFaceDowns >= 2) return 835;
                if (oppTopChain && (top.code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER
                        || top.code == RpgAiCardKnowledge.HEAVY_STORM) && estBurn >= 500) {
                    return 750;
                }
                return 0;
            }

            case RpgAiCardKnowledge.BACKUP_SOLDIER: {
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.BACKUP_SOLDIER)) return 0;
                int targets = countBackupSoldierTargetsInMyGrave();
                if (targets >= 3) return isExodiaStyle() ? 960 : 840;
                if (targets >= 2 && isExodiaStyle()) return 920;
                if (targets >= 1 && oppTopChain && (top.code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER
                        || top.code == RpgAiCardKnowledge.HEAVY_STORM)) {
                    return 780;
                }
                return 0;
            }

            case RpgAiCardKnowledge.DUST_TORNADO:
            case RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON:
                if (hasActiveUnnegatedMyChain(code)) return 0;
                if (state.getSpellTraps(1).isEmpty()) return 0; // NEVER blow up our own backrow!
                if (oppTopChain) {
                    if (top.code == RpgAiCardKnowledge.IMPERIAL_ORDER
                            || top.code == RpgAiCardKnowledge.ROYAL_DECREE
                            || top.code == RpgAiCardKnowledge.CALL_OF_THE_HAUNTED
                            || top.code == RpgAiCardKnowledge.PREMATURE_BURIAL
                            || top.code == RpgAiCardKnowledge.SNATCH_STEAL
                            || top.code == RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT
                            || top.code == RpgAiCardKnowledge.TOON_WORLD
                            || top.code == RpgAiCardKnowledge.MESSENGER_OF_PEACE
                            || top.code == RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT
                            || top.code == RpgAiCardKnowledge.GRAVITY_BIND
                            || top.code == RpgAiCardKnowledge.MIRROR_WALL
                            || top.code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER
                            || top.code == RpgAiCardKnowledge.HEAVY_STORM) {
                        return 900;
                    }
                }
                if (!state.isMyTurn() && state.phase == RpgAiDuelState.PHASE_END) {
                    return 810;
                }
                return 0;

            case RpgAiCardKnowledge.ANTI_SPELL_FRAGRANCE:
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.ANTI_SPELL_FRAGRANCE)
                        || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.ANTI_SPELL_FRAGRANCE)) {
                    return 0;
                }
                if (!state.isMyTurn() && state.hand[1].size() >= 2) {
                    return 815;
                }
                return 0;

            case RpgAiCardKnowledge.TIME_SEAL:
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.TIME_SEAL)) return 0;
                if (!state.isMyTurn() || (oppTopChain && (top.code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER
                        || top.code == RpgAiCardKnowledge.HEAVY_STORM))) {
                    return 805;
                }
                return 0;

            case RpgAiCardKnowledge.RUSH_RECKLESSLY:
                if (hasActiveUnnegatedMyChain(
                        RpgAiCardKnowledge.RUSH_RECKLESSLY,
                        RpgAiCardKnowledge.METALMORPH,
                        RpgAiCardKnowledge.REINFORCEMENTS,
                        RpgAiCardKnowledge.MIRROR_FORCE,
                        RpgAiCardKnowledge.WABOKU)) {
                    return 0;
                }
                if (state.isBattlePhase() && shouldActivateBattleBuffTrap(RpgAiCardKnowledge.RUSH_RECKLESSLY, false)) {
                    return 790;
                }
                return 0;

            case RpgAiCardKnowledge.LIMITER_REMOVAL:
                if (hasActiveUnnegatedMyChain(RpgAiCardKnowledge.LIMITER_REMOVAL)) return 0;
                if (state.isBattlePhase() && shouldActivateLimiterRemoval()) {
                    return 890;
                }
                return 0;

            // Master Rule 1 (1999/2000 OCG) Ignition Effect Summon Priority:
            // ocgcore offers turn-player Ignition Effects inside MSG_SELECT_CHAIN right after
            // MSG_SUMMONED. Never let them fall into the generic monster default (400) and fire blindly!
            case RpgAiCardKnowledge.TIME_WIZARD:
                return shouldActivateTimeWizardOnField(true) ? 720 : 0;
            case RpgAiCardKnowledge.HANNIBAL_NECROMANCER:
                return hasFaceUpTrapOnField(1) ? 740 : 0;
            case RpgAiCardKnowledge.CANNON_SOLDIER:
                return (state.getMonsters(0).size() * 500 >= state.lp[1]) ? 950 : 0;
            case RpgAiCardKnowledge.CATAPULT_TURTLE:
                return getMaxCatapultTurtleBurn() >= state.lp[1] ? 950 : 0;
            case RpgAiCardKnowledge.CYBER_STEIN:
                return shouldActivateCyberSteinNow() ? 820 : 0;
            case RpgAiCardKnowledge.RELINQUISHED:
            case RpgAiCardKnowledge.THOUSAND_EYES_RESTRICT:
                return !state.getMonsters(1).isEmpty() ? 820 : 0;
            case RpgAiCardKnowledge.BARREL_DRAGON:
                return !state.getMonsters(1).isEmpty() ? 780 : 0;
            case RpgAiCardKnowledge.MONSTER_EYE:
                return 0;

            default:
                // Unknown trigger/quick effect: activate on opponent's turn only if chaining to something,
                // or if it's a monster trigger effect
                RpgCard c = state.lookupCard(code);
                if (c != null && c.isMonster()) return 400;
                return 0;
        }
    }

    private boolean shouldActivateLimiterRemoval() {
        if (!hasFaceUpMachineOnMyField()) return false;
        int machineAtk = 0;
        int otherAtk = 0;
        int strongestMachineAtk = 0;
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (!m.isFaceUp() || !m.isAttackPos()) continue;
            int race = m.race != 0 ? m.race : state.getCardRaceMask(m.code);
            if ((race & 0x20) != 0) {
                machineAtk += m.atk;
                if (m.atk > strongestMachineAtk) strongestMachineAtk = m.atk;
            } else {
                otherAtk += m.atk;
            }
        }
        if (machineAtk <= 0) return false;
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        if (state.isMyTurn()) {
            if (oppMons.isEmpty() && (machineAtk * 2 + otherAtk) >= state.lp[1]
                    && (machineAtk + otherAtk) < state.lp[1]) {
                return true;
            }
            int oppMax = state.getStrongestThreatValue(1);
            return oppMax >= strongestMachineAtk && strongestMachineAtk * 2 > oppMax && oppMax >= state.eraTopLowerAtk;
        }
        if (state.lastAttackerLocalCtrl == 1 && state.lastDefenderLocalCtrl == 0
                && state.lastAttackerSeq >= 0 && state.lastAttackerSeq < 7
                && state.lastDefenderSeq >= 0 && state.lastDefenderSeq < 7) {
            RpgAiDuelState.CardSlot att = state.mzone[1][state.lastAttackerSeq];
            RpgAiDuelState.CardSlot def = state.mzone[0][state.lastDefenderSeq];
            if (att != null && def != null && def.isFaceUp() && def.isAttackPos()) {
                int race = def.race != 0 ? def.race : state.getCardRaceMask(def.code);
                if ((race & 0x20) != 0 && def.atk <= att.atk && def.atk * 2 > att.atk) {
                    return true;
                }
            }
        }
        return false;
    }

    private int getBestRingOfDestructionTargetAtk() {
        int best = 0;
        for (RpgAiDuelState.CardSlot m : state.getMonsters(1)) {
            if (!m.isFaceUp()) continue;
            int atk = Math.max(0, m.atk);
            if (atk > 0 && atk < state.lp[0] && atk > best) {
                best = atk;
            }
        }
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (!m.isFaceUp()) continue;
            int atk = Math.max(0, m.atk);
            if (atk >= state.lp[1] && atk < state.lp[0] && atk > best) {
                best = atk;
            }
        }
        return best;
    }

    private int countBackupSoldierTargetsInMyGrave() {
        int count = 0;
        for (RpgAiDuelState.CardSlot c : state.grave[0]) {
            if (c == null) continue;
            RpgCard card = state.lookupCard(c.code);
            if (card != null && card.isMonster() && "normal".equalsIgnoreCase(card.frameType) && card.atk <= 1500) {
                count++;
            }
        }
        return count;
    }

    boolean shouldPayImperialOrderMaintenance() {
        if (state.lp[0] <= 2000) return false;
        if (hasPowerSpellInHand() && state.getStrongestAtk(0) < state.getStrongestThreatValue(1)) {
            return false;
        }
        return state.getStrongestAtk(0) >= state.getStrongestThreatValue(1)
                || (state.hand[1].size() >= 2 && !hasPowerSpellInHand());
    }

    boolean shouldPayMessengerOfPeaceMaintenance() {
        if (state.lp[0] <= 500) return false;
        if (isExodiaStyle() || isBurnStyle() || isMillStyle() || isPegasusStyle()) {
            return true;
        }
        return state.getStrongestAtk(1) >= 1500 && state.getStrongestAtk(1) > state.getStrongestAtk(0);
    }

    /**
     * Evaluates whether paying HALF our LP for Solemn Judgment against an opponent's Spell/Trap is
     * genuinely worth it. Follows real competitive OCG Solemn Judgment economics:
     * <ul>
     *   <li>Half LP costs MUCH MORE at high LP (e.g., 4000 LP at 8000 LP) than at low LP (e.g., 400 LP at 800 LP).</li>
     *   <li>Never waste 4000 LP on Dark Hole / Raigeki solely to protect spent/weak monsters (e.g. a face-up
     *       750 ATK Needle Worm + face-down flip when opponent has no lethal board) or GY searchers (Sangan/Witch).</li>
     *   <li>At low LP (even < 1000 LP), paying half LP to stop lethal/game-swinging threats is high-value
     *       because Solemn Judgment can never self-kill.</li>
     *   <li>Never negate +0 hand filtering (Graceful Charity / Card Destruction) or 1-for-1 single-target
     *       removal/hand-rips at full LP (cost >= 3000).</li>
     * </ul>
     */
    private boolean shouldSolemnOpponentSpellOrTrap(int code) {
        if (!RpgAiCardKnowledge.HIGH_THREAT_SPELLS_TO_NEGATE.contains(code)) {
            return false;
        }
        int myLp = state.lp[0];
        if (myLp <= 0) {
            return false;
        }
        int lpCost = (myLp + 1) / 2;
        boolean heavyCost = lpCost >= 3000;     // LP >= 6000 (e.g. paying 3000-4000 LP!)
        boolean moderateCost = lpCost >= 1500;  // LP >= 3000 (paying 1500-2999 LP)
        boolean survivalStyle = "MILL_MORPHING".equals(style)
                || "EXODIA_DRAW".equals(style)
                || "BURN_WALL".equals(style);

        // Gather board metrics
        List<RpgAiDuelState.CardSlot> myMons = state.getMonsters(0);
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        int myRealCount = 0; // excludes Sangan/Witch GY searchers that benefit from going to GY
        int myAttackPosCount = 0;
        int myBestAtk = 0;
        int myTotalFaceUpAtk = 0;
        boolean myHasUnflippedHighValueFlip = false;
        for (RpgAiDuelState.CardSlot m : myMons) {
            if (m == null) continue;
            boolean isGySearcher = m.code == RpgAiCardKnowledge.SANGAN
                    || m.code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST;
            if (!isGySearcher) {
                myRealCount++;
            }
            int atk = Math.max(0, m.atk > 0 ? m.atk : state.getCardBaseAtk(m.code));
            if (atk > myBestAtk) myBestAtk = atk;
            if (m.isFaceUp() && m.isAttackPos()) {
                myAttackPosCount++;
                myTotalFaceUpAtk += atk;
            }
            if (m.isFaceDown() && (m.code == RpgAiCardKnowledge.MORPHING_JAR
                    || m.code == RpgAiCardKnowledge.CYBER_JAR
                    || m.code == RpgAiCardKnowledge.MAGICIAN_OF_FAITH
                    || (survivalStyle && m.code == RpgAiCardKnowledge.NEEDLE_WORM))) {
                myHasUnflippedHighValueFlip = true;
            }
        }
        int oppBestAtk = 0;
        int oppTotalAtk = 0;
        for (RpgAiDuelState.CardSlot m : oppMons) {
            if (m == null) continue;
            int atk = Math.max(0, m.atk > 0 ? m.atk : state.getCardBaseAtk(m.code));
            if (atk > oppBestAtk) oppBestAtk = atk;
            if (m.isFaceUp() && m.isAttackPos()) oppTotalAtk += atk;
        }
        boolean myHasBoss = myBestAtk >= state.eraBossAtk;
        boolean myHasRealThreat = myBestAtk >= state.eraTypicalLowerAtk;

        // 1. Pure Backrow Removal (HFD / Heavy Storm / Trunade / MST / etc.)
        if (isPureBackrowRemovalSpell(code)) {
            int myBackrow = state.getSpellTraps(0).size();
            if (myBackrow <= 1) {
                return false; // Solemn is our ONLY backrow -> never pay half LP to protect nothing!
            }
            if (!heavyCost) {
                return true; // Mid/low LP protecting 1+ other backrow card is solid
            }
            // At 6000+ LP (cost >= 3000): only protect 2+ OTHER backrow cards, or a critical face-up floodgate/stall
            if (myBackrow >= 3) return true;
            boolean hasCriticalFaceUpBackrow = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)
                    || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.TOON_WORLD)
                    || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.IMPERIAL_ORDER)
                    || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.ROYAL_DECREE)
                    || state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.MIRROR_WALL);
            return hasCriticalFaceUpBackrow || (oppTotalAtk >= myLp);
        }

        // 2. Monster Board Wipes (Dark Hole / Raigeki)
        if (code == RpgAiCardKnowledge.DARK_HOLE || code == RpgAiCardKnowledge.RAIGEKI) {
            if (myRealCount == 0) {
                return false; // Empty board or only Sangan/Witch -> let it resolve!
            }
            // If opponent is Dark-Holing away their own equally-strong or stronger board, don't pay half LP!
            if (code == RpgAiCardKnowledge.DARK_HOLE
                    && oppMons.size() >= myRealCount
                    && oppBestAtk >= myBestAtk + 300) {
                return false;
            }
            // Lethal prevention: wiping our board lets opponent kill us this turn!
            boolean wipeExposesLethal = !state.isMyTurn()
                    && (oppTotalAtk + state.eraTypicalLowerAtk >= myLp)
                    && (oppTotalAtk > 0 || myLp <= state.eraHighThreatAtk);
            if (wipeExposesLethal) {
                return true;
            }
            if (heavyCost) {
                // Paying 3000-4000 LP: ONLY save a genuinely major board!
                // Never pay 4000 LP to save a 750 ATK spent Needle Worm + 1 face-down flip!
                if (survivalStyle) {
                    // Mill/Exodia/Burn decks value LP as their survival clock!
                    return (myHasBoss && myRealCount >= 2 && oppMons.isEmpty())
                            || (myRealCount >= 3 && myHasRealThreat);
                }
                return (myHasBoss && myRealCount >= 2)
                        || (myRealCount >= 3 && myHasRealThreat)
                        || (myBestAtk >= 2400 && oppMons.isEmpty());
            }
            if (moderateCost) {
                // Paying 1500-2999 LP: worth saving a Boss or 2+ combat-viable monsters / key unflipped engine
                return myHasBoss
                        || (myRealCount >= 2 && (myHasRealThreat || myHasUnflippedHighValueFlip));
            }
            // Cheap cost (< 1500 LP): worth saving 2+ monsters, any solid beater, or key unflipped flip
            return myRealCount >= 2 || myHasRealThreat || myHasUnflippedHighValueFlip;
        }

        // Compute whether paying half LP right now drops us from SURVIVABLE into IMMEDIATE LETHAL
        // from opponent's EXISTING face-up Attack-Position monsters after accounting for our blockers!
        int lpAfterSolemn = myLp - lpCost;
        int oppUnblockedDmg = estimateOppBoardUnblockedDamage(oppMons, myMons);
        boolean solemnSelfLethal = !state.isMyTurn()
                && !state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)
                && !hasSetTrapInSzone(RpgAiCardKnowledge.WABOKU)
                && !hasSetTrapInSzone(RpgAiCardKnowledge.MIRROR_FORCE)
                && oppUnblockedDmg > 0
                && myLp > oppUnblockedDmg
                && lpAfterSolemn <= oppUnblockedDmg;

        // 3. +0 Hand Filtering (Graceful Charity / Card Destruction)
        if (code == RpgAiCardKnowledge.GRACEFUL_CHARITY || code == RpgAiCardKnowledge.CARD_DESTRUCTION) {
            // Card Destruction threatening Exodia pieces in our hand is always worth stopping
            if (code == RpgAiCardKnowledge.CARD_DESTRUCTION && "EXODIA_DRAW".equals(style)) {
                for (RpgAiDuelState.CardSlot h : state.hand[0]) {
                    if (h != null && RpgAiCardKnowledge.EXODIA_PIECES.contains(h.code)) {
                        return true;
                    }
                }
            }
            // NEVER put ourselves into immediate board lethal just to negate a +0 hand filter!
            if (solemnSelfLethal) {
                return false;
            }
            // Otherwise NEVER pay 3000-4000 LP for a +0 hand filter; only negate when LP cost is cheap!
            return !moderateCost && state.hand[1].size() >= 2;
        }

        // 4. +1 Draw / Tutor (Pot of Greed / Painful Choice)
        if (code == RpgAiCardKnowledge.POT_OF_GREED || code == RpgAiCardKnowledge.PAINFUL_CHOICE) {
            if (solemnSelfLethal) {
                return false; // Save Solemn for actual lethal / removal instead of suiciding into on-board lethal!
            }
            if (heavyCost) {
                // At 6000+ LP, only trade 3000-4000 LP to deny opponent an out when we dominate the board
                return myBestAtk >= state.eraHighThreatAtk && oppMons.isEmpty() && !survivalStyle;
            }
            return true;
        }

        // 5. Hand-Rip Spells (Delinquent Duo / Confiscation / Forceful Sentry)
        if (code == RpgAiCardKnowledge.DELINQUENT_DUO) {
            if (solemnSelfLethal || state.hand[0].size() < 2) return false;
            return !heavyCost || (state.hand[0].size() >= 3 && lpCost <= 3000);
        }
        if (code == RpgAiCardKnowledge.CONFISCATION || code == RpgAiCardKnowledge.FORCEFUL_SENTRY) {
            // 1-for-1 hand rip: only worth negating at cheap LP cost (< 1500 LP) and never if self-lethal
            return !solemnSelfLethal && !moderateCost && state.hand[0].size() >= 2;
        }

        // 6. Control Steal (Change of Heart / Brain Control / Snatch Steal)
        if (code == RpgAiCardKnowledge.CHANGE_OF_HEART
                || code == RpgAiCardKnowledge.BRAIN_CONTROL
                || code == RpgAiCardKnowledge.SNATCH_STEAL) {
            if (myMons.isEmpty()) return false;
            boolean stealEnablesLethal = (oppTotalAtk + myBestAtk) >= myLp;
            if (stealEnablesLethal) return true;
            if (heavyCost) {
                return myHasBoss || (code == RpgAiCardKnowledge.SNATCH_STEAL && myBestAtk >= state.eraHighThreatAtk);
            }
            return myHasRealThreat || myHasUnflippedHighValueFlip;
        }

        // 7. Revival (Monster Reborn / Premature Burial / Call of the Haunted)
        if (code == RpgAiCardKnowledge.MONSTER_REBORN
                || code == RpgAiCardKnowledge.PREMATURE_BURIAL
                || code == RpgAiCardKnowledge.CALL_OF_THE_HAUNTED) {
            int bestGyAtk = getBestRevivableMonsterAtk(code == RpgAiCardKnowledge.MONSTER_REBORN);
            if (bestGyAtk + oppTotalAtk >= myLp && bestGyAtk >= 1000) {
                return true; // prevents lethal!
            }
            if (heavyCost) {
                return bestGyAtk >= state.eraBossAtk;
            }
            return bestGyAtk >= state.eraTypicalLowerAtk;
        }

        // 8. Single-Target Monster Removal (Trap Hole / Tribute / Nobleman / Thousand Knives / Widespread Ruin)
        if (code == RpgAiCardKnowledge.TRAP_HOLE
                || code == RpgAiCardKnowledge.TRIBUTE_TO_THE_DOOMED
                || code == RpgAiCardKnowledge.NOBLEMAN_OF_CROSSOUT
                || code == RpgAiCardKnowledge.THOUSAND_KNIVES
                || code == RpgAiCardKnowledge.WIDESPREAD_RUIN) {
            boolean pushingLethal = state.isMyTurn() && myTotalFaceUpAtk >= state.lp[1];
            if (pushingLethal) return true;
            if (heavyCost) {
                return myHasBoss;
            }
            if (moderateCost) {
                return myHasBoss || (code == RpgAiCardKnowledge.NOBLEMAN_OF_CROSSOUT && myHasUnflippedHighValueFlip);
            }
            return myHasRealThreat || myHasUnflippedHighValueFlip;
        }

        // 9. Stall / Field / Continuous (Swords of Revealing Light / Toon World)
        if (code == RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT) {
            if (myTotalFaceUpAtk >= state.lp[1] && myTotalFaceUpAtk > 0) return true; // lethal right now!
            return !moderateCost && myTotalFaceUpAtk >= 2500 && oppMons.isEmpty();
        }
        if (code == RpgAiCardKnowledge.TOON_WORLD) {
            return lpCost <= 2000;
        }

        // 10. Battle Blowout Traps (Mirror Force / Mirror Wall)
        if (code == RpgAiCardKnowledge.MIRROR_FORCE || code == RpgAiCardKnowledge.MIRROR_WALL) {
            boolean pushingOpenLethal = state.isMyTurn() && oppMons.isEmpty() && myTotalFaceUpAtk >= state.lp[1];
            if (pushingOpenLethal) {
                return true;
            }
            if (myAttackPosCount >= 2 && (myHasRealThreat || !heavyCost)) {
                return true;
            }
            if (myHasBoss) {
                // At 6000+ LP (paying 3000-4000 LP!), don't burn half our LP to protect a SINGLE boss
                // in survival/mill decks OR when we already hold Monster Reborn / Premature Burial in hand!
                boolean hasRevivalInHand = state.hasCardInHand(RpgAiCardKnowledge.MONSTER_REBORN)
                        || state.hasCardInHand(RpgAiCardKnowledge.PREMATURE_BURIAL);
                if (heavyCost && myAttackPosCount <= 1 && (survivalStyle || hasRevivalInHand)) {
                    return false;
                }
                return true;
            }
            return !heavyCost && myAttackPosCount >= 1 && myHasRealThreat;
        }

        // 11. Burn / Direct Damage Traps (Ring of Destruction / Magic Cylinder / Ceasefire)
        if (code == RpgAiCardKnowledge.RING_OF_DESTRUCTION
                || code == RpgAiCardKnowledge.MAGIC_CYLINDER
                || code == RpgAiCardKnowledge.CEASEFIRE) {
            int estBurn = (code == RpgAiCardKnowledge.CEASEFIRE)
                    ? (myMons.size() + oppMons.size()) * 500
                    : Math.max(myBestAtk, oppBestAtk);
            if (estBurn >= myLp) return true; // stops lethal burn!
            return estBurn >= lpCost || !heavyCost;
        }

        // 12. Game-deciding Blowouts, Floodgates & Combo Enablers
        //     (Crush Card Virus, Imperial Order, Royal Decree, Limiter Removal, Solemn Judgment,
        //      Last Will, Polymerization, Dark Magic Curtain)
        if (code == RpgAiCardKnowledge.POLYMERIZATION || code == RpgAiCardKnowledge.DARK_MAGIC_CURTAIN) {
            return !heavyCost || oppMons.size() >= 1 || state.hand[1].size() >= 3;
        }
        return true;
    }

    /**
     * Estimates guaranteed direct battle damage from opponent's EXISTING face-up Attack-Position
     * monsters after accounting for our monsters blocking the smallest attackers first.
     * Example: opponent controls Gemini Elf (1900) + Witch (1100), we control 1 Set Magician of Faith ->
     * Witch clears our Set blocker and Gemini Elf hits directly for 1900!
     */
    private int estimateOppBoardUnblockedDamage(List<RpgAiDuelState.CardSlot> oppMons,
                                                List<RpgAiDuelState.CardSlot> myMons) {
        List<Integer> oppAtks = new ArrayList<>();
        for (RpgAiDuelState.CardSlot m : oppMons) {
            if (m == null || !m.isFaceUp() || !m.isAttackPos()) continue;
            int atk = Math.max(0, m.atk > 0 ? m.atk : state.getCardBaseAtk(m.code));
            if (atk > 0) oppAtks.add(atk);
        }
        if (oppAtks.isEmpty()) return 0;
        Collections.sort(oppAtks); // ascending: use smallest attacker that can clear each blocker

        List<Integer> myDefBlockers = new ArrayList<>();
        List<Integer> myAtkBlockers = new ArrayList<>();
        if (myMons != null) {
            for (RpgAiDuelState.CardSlot m : myMons) {
                if (m == null) continue;
                if (m.isAttackPos()) {
                    int mAtk = (m.atk > 0 || m.statsQueried) ? m.atk : state.getCardBaseAtk(m.code);
                    myAtkBlockers.add(Math.max(0, mAtk));
                } else {
                    int mDef = (m.def > 0 || m.statsQueried) ? m.def : state.getCardBaseDef(m.code);
                    myDefBlockers.add(Math.max(0, mDef));
                }
            }
        }
        Collections.sort(myDefBlockers, Collections.reverseOrder());
        Collections.sort(myAtkBlockers, Collections.reverseOrder());

        boolean[] used = new boolean[oppAtks.size()];
        boolean boardCleared = true;
        int totalDamage = 0;

        for (int def : myDefBlockers) {
            int chosen = -1;
            for (int i = 0; i < oppAtks.size(); i++) {
                if (!used[i] && oppAtks.get(i) > def) {
                    chosen = i;
                    break;
                }
            }
            if (chosen >= 0) {
                used[chosen] = true;
            } else {
                boardCleared = false;
                break;
            }
        }

        if (boardCleared) {
            for (int atk : myAtkBlockers) {
                int chosen = -1;
                for (int i = 0; i < oppAtks.size(); i++) {
                    if (!used[i] && oppAtks.get(i) >= atk) {
                        chosen = i;
                        break;
                    }
                }
                if (chosen >= 0) {
                    used[chosen] = true;
                    totalDamage += Math.max(0, oppAtks.get(chosen) - atk);
                } else {
                    boardCleared = false;
                    break;
                }
            }
        }

        if (boardCleared) {
            for (int i = 0; i < oppAtks.size(); i++) {
                if (!used[i]) totalDamage += oppAtks.get(i);
            }
            return totalDamage;
        }

        // Opponent cannot clear our monster zone for direct attacks, but can still attack exposed ATK monsters.
        int exposedDamage = 0;
        if (!myAtkBlockers.isEmpty()) {
            List<Integer> myAtkAsc = new ArrayList<>(myAtkBlockers);
            Collections.sort(myAtkAsc);
            int oppIdx = oppAtks.size() - 1;
            for (int myAtk : myAtkAsc) {
                if (oppIdx < 0) break;
                int diff = oppAtks.get(oppIdx) - myAtk;
                if (diff > 0) {
                    exposedDamage += diff;
                    oppIdx--;
                } else {
                    break;
                }
            }
        }
        return exposedDamage;
    }

    /** Evaluates whether paying HALF our LP to negate an opponent's Normal/Flip/Special Summon is worth it. */
    private boolean shouldSolemnOpponentSummon() {
        int myLp = state.lp[0];
        if (myLp <= 0) return false;
        int lpCost = (myLp + 1) / 2;
        boolean heavyCost = lpCost >= 3000;

        int summonCode = state.lastOppSummonedCode;
        int summonAtk = summonCode != 0 ? state.lastOppSummonedAtk : state.getStrongestAtk(1);
        int myBestAtk = state.getStrongestAtk(0);
        int oppTotalAtk = 0;
        for (RpgAiDuelState.CardSlot m : state.getMonsters(1)) {
            if (m != null && m.isFaceUp() && m.isAttackPos()) {
                oppTotalAtk += Math.max(0, m.atk > 0 ? m.atk : state.getCardBaseAtk(m.code));
            }
        }

        // 1. Immediate lethal summon prevention (even at very low LP!)
        if (summonAtk >= myLp || (state.getMonsters(0).isEmpty() && oppTotalAtk + summonAtk >= myLp && summonAtk >= 1000)) {
            return true;
        }
        // 2. Game-breaking effect monsters (Jinzo locks traps, Cyber-Stein/Cannon Soldier/Catapult Turtle OTK)
        if (summonCode == RpgAiCardKnowledge.JINZO
                || summonCode == RpgAiCardKnowledge.CYBER_STEIN
                || summonCode == RpgAiCardKnowledge.CANNON_SOLDIER
                || summonCode == RpgAiCardKnowledge.CATAPULT_TURTLE) {
            return true;
        }
        if (isMustTrapHoleEffectMonster(summonCode)) {
            return !heavyCost || summonAtk >= state.eraBossAtk;
        }
        // 3. Boss monster summon (e.g. Summoned Skull 2500, Blue-Eyes 3000)
        if (summonAtk >= state.eraBossAtk) {
            return !heavyCost || summonAtk > myBestAtk;
        }
        // 4. High-threat beater at moderate/low LP when we can't beat over it
        if (summonAtk >= state.eraHighThreatAtk && summonAtk > myBestAtk && lpCost <= 2000) {
            return true;
        }
        // 5. Low-LP survival (< 2500 LP): stop any genuine combat threat, never waste on 300 ATK weaklings
        if (myLp <= 2500 && (summonAtk >= state.eraTypicalLowerAtk
                || (state.getMonsters(0).isEmpty() && summonAtk >= 1200))) {
            return true;
        }
        return false;
    }

    private int getBestRevivableMonsterAtk(boolean includeMyGrave) {
        int best = 0;
        for (RpgAiDuelState.CardSlot g : state.grave[1]) {
            if (g == null) continue;
            RpgCard card = state.lookupCard(g.code);
            if ((card != null && !card.isMonster()) || (card == null && (g.type & 0x1) == 0 && g.atk <= 0)) continue;
            int atk = Math.max(0, g.atk > 0 ? g.atk : (card != null ? card.atk : state.getCardBaseAtk(g.code)));
            if (atk > best) best = atk;
        }
        if (includeMyGrave) {
            for (RpgAiDuelState.CardSlot g : state.grave[0]) {
                if (g == null) continue;
                RpgCard card = state.lookupCard(g.code);
                if ((card != null && !card.isMonster()) || (card == null && (g.type & 0x1) == 0 && g.atk <= 0)) continue;
                int atk = Math.max(0, g.atk > 0 ? g.atk : (card != null ? card.atk : state.getCardBaseAtk(g.code)));
                if (atk > best) best = atk;
            }
        }
        return best;
    }

    private boolean isPureBackrowRemovalSpell(int code) {
        return code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER
                || code == RpgAiCardKnowledge.HEAVY_STORM
                || code == RpgAiCardKnowledge.GIANT_TRUNADE
                || code == RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON
                || code == RpgAiCardKnowledge.NOBLEMAN_OF_EXTERMINATION
                || code == RpgAiCardKnowledge.DE_SPELL;
    }

    /**
     * Evaluates whether activating Mirror Force on the current incoming opponent attack earns real value.
     * Prevents wasting Mirror Force on losing/suicide attacks (e.g. Witch of the Black Forest 1100 ATK
     * suiciding into our 2500 ATK Summoned Skull) or lone weak searcher pokes when our LP is healthy,
     * while still firing eagerly on multi-monster board wipes, lethal/strong direct attacks, combat
     * losses/trades, and D.D. Warrior suicide-banish attacks against our strong monsters.
     */
    private boolean shouldActivateMirrorForce() {
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        int oppAtkCount = 0;
        int oppNonFieldGySearcherCount = 0;
        int oppTotalAtkPosAtk = 0;
        int oppOtherMaxAtk = 0;
        for (RpgAiDuelState.CardSlot m : oppMons) {
            if (m != null && m.isFaceUp() && m.isAttackPos()) {
                int atk = Math.max(0, m.atk > 0 ? m.atk : state.getCardBaseAtk(m.code));
                oppAtkCount++;
                oppTotalAtkPosAtk += atk;
                if (m.code != RpgAiCardKnowledge.SANGAN
                        && m.code != RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST) {
                    oppNonFieldGySearcherCount++;
                }
                if (m.sequence != state.lastAttackerSeq && atk > oppOtherMaxAtk) {
                    oppOtherMaxAtk = atk;
                }
            }
        }

        RpgAiDuelState.CardSlot att = (state.lastAttackerLocalCtrl == 1
                && state.lastAttackerSeq >= 0 && state.lastAttackerSeq < 7)
                ? state.mzone[1][state.lastAttackerSeq] : null;
        RpgAiDuelState.CardSlot def = (state.lastDefenderLocalCtrl == 0
                && state.lastDefenderSeq >= 0 && state.lastDefenderSeq < 7)
                ? state.mzone[0][state.lastDefenderSeq] : null;

        if (att == null) {
            return oppAtkCount > 0 || !oppMons.isEmpty();
        }
        int attAtk = Math.max(0, att.atk > 0 ? att.atk : state.getCardBaseAtk(att.code));
        boolean attIsFieldGySearcher = att.code == RpgAiCardKnowledge.SANGAN
                || att.code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST;

        boolean defWinsCleanly = false;
        boolean defBlocksCleanly = false;
        int defAtk = 0;
        int defVal = 0;
        if (def != null) {
            defAtk = Math.max(0, def.atk > 0 ? def.atk : state.getCardBaseAtk(def.code));
            defVal = Math.max(0, def.def > 0 ? def.def : state.getCardBaseDef(def.code));
            if (def.isFaceUp() && def.isAttackPos()) {
                defWinsCleanly = defAtk > attAtk && att.code != RpgAiCardKnowledge.DD_WARRIOR;
            } else if (def.isDefensePos()) {
                defBlocksCleanly = defVal >= attAtk && att.code != RpgAiCardKnowledge.DD_WARRIOR;
            }
        }

        // 1) Multi-monster Mirror Force board wipe (2+ opponent face-up Attack Position monsters):
        //    Only skip if ALL their Attack monsters are Sangan/Witch AND we already win/block this battle.
        if (oppAtkCount >= 2) {
            if (oppNonFieldGySearcherCount == 0 && (defWinsCleanly || defBlocksCleanly)
                    && oppTotalAtkPosAtk < state.lp[0]) {
                return false;
            }
            if (oppAtkCount >= 3
                    || oppTotalAtkPosAtk >= state.lp[0]
                    || oppOtherMaxAtk >= state.eraTypicalLowerAtk
                    || oppOtherMaxAtk >= 1200
                    || (!defWinsCleanly && !defBlocksCleanly)) {
                return true;
            }
        }

        // 2) Single Attack Position monster: evaluate the actual combat outcome
        if (def != null) {
            if (att.code == RpgAiCardKnowledge.DD_WARRIOR
                    && (defAtk >= state.eraHighThreatAtk || defVal >= 1800)) {
                return true;
            }
            if (def.isFaceUp() && def.isAttackPos()) {
                if (defWinsCleanly) {
                    return false; // Our monster already destroys the attacker AND deals battle damage!
                }
                if (defAtk == attAtk) {
                    return defAtk >= 1200 || !attIsFieldGySearcher;
                }
                int battleDmg = Math.max(0, attAtk - defAtk);
                if (battleDmg >= state.lp[0]) {
                    return true;
                }
                if (attIsFieldGySearcher && RpgAiCardKnowledge.isSearcherMonster(def.code)
                        && state.lp[0] - battleDmg >= 2500) {
                    return false;
                }
                return true;
            }

            // Defender is in Defense Position (face-up or face-down)
            if (defBlocksCleanly) {
                return false; // Our Defense wall already blocks for 0 damage and deals recoil!
            }
            if (attIsFieldGySearcher && defVal <= 800 && state.lp[0] >= 2500) {
                return false; // Don't waste Mirror Force on a lone Sangan/Witch poking weak Flip/searcher bait
            }
            if (def.isFaceDown()) {
                if (attAtk <= 1200) {
                    return false;
                }
                if ((def.code == RpgAiCardKnowledge.MAN_EATER_BUG
                        || def.code == RpgAiCardKnowledge.PENGUIN_SOLDIER
                        || def.code == RpgAiCardKnowledge.HANE_HANE
                        || def.code == RpgAiCardKnowledge.WALL_OF_ILLUSION)
                        && oppAtkCount <= 1 && attAtk < state.eraBossAtk && state.lp[0] >= 3000) {
                    return false;
                }
            }
            return true;
        }

        // 3) Direct attack (empty Monster Zone)
        if (attAtk >= state.lp[0] || state.lp[0] - attAtk <= 2000) {
            return true;
        }
        if (attIsFieldGySearcher && state.lp[0] - attAtk >= 2500) {
            return false; // Don't waste Mirror Force on a lone Sangan/Witch direct poke at healthy LP
        }
        if (attAtk < 1000 && state.lp[0] - attAtk >= 2500) {
            return false;
        }
        return attAtk >= state.eraTypicalLowerAtk || attAtk >= 1200 || state.lp[0] <= 4000;
    }

    /**
     * Evaluates whether activating Magic Cylinder earns real value (immediate lethal burn, or stopping
     * a real threatening attack without wasting it on a suicide attack our monster already beats cleanly).
     */
    private boolean shouldActivateMagicCylinder() {
        RpgAiDuelState.CardSlot att = (state.lastAttackerLocalCtrl == 1
                && state.lastAttackerSeq >= 0 && state.lastAttackerSeq < 7)
                ? state.mzone[1][state.lastAttackerSeq] : null;
        if (att == null) {
            return true;
        }
        int attAtk = Math.max(0, att.atk > 0 ? att.atk : state.getCardBaseAtk(att.code));
        if (attAtk <= 0) {
            return false;
        }
        if (attAtk >= state.lp[1]) {
            return true; // Immediate lethal burn!
        }
        RpgAiDuelState.CardSlot def = (state.lastDefenderLocalCtrl == 0
                && state.lastDefenderSeq >= 0 && state.lastDefenderSeq < 7)
                ? state.mzone[0][state.lastDefenderSeq] : null;
        if (def != null) {
            if (def.isFaceUp() && def.isAttackPos()) {
                int defAtk = Math.max(0, def.atk > 0 ? def.atk : state.getCardBaseAtk(def.code));
                if (defAtk > attAtk && att.code != RpgAiCardKnowledge.DD_WARRIOR) {
                    return false; // We already destroy the attacker AND inflict battle damage!
                }
            } else if (def.isDefensePos()) {
                int defVal = Math.max(0, def.def > 0 ? def.def : state.getCardBaseDef(def.code));
                if (defVal >= attAtk && att.code != RpgAiCardKnowledge.DD_WARRIOR) {
                    return false;
                }
            }
        }
        return attAtk >= state.lp[0] || attAtk >= 1200 || (attAtk >= 800 && state.lp[0] <= 2500);
    }

    /**
     * Evaluates whether activating Widespread Ruin earns real value. Since it destroys the opponent's
     * highest-ATK Attack Position monster (not necessarily the current attacker), sniping a high-ATK
     * boss sitting in Attack Position is valuable even if a weaker monster declared the attack.
     */
    private boolean shouldActivateWidespreadRuin() {
        RpgAiDuelState.CardSlot att = (state.lastAttackerLocalCtrl == 1
                && state.lastAttackerSeq >= 0 && state.lastAttackerSeq < 7)
                ? state.mzone[1][state.lastAttackerSeq] : null;
        if (att != null) {
            int attAtk = Math.max(0, att.atk > 0 ? att.atk : state.getCardBaseAtk(att.code));
            int otherMaxAtk = 0;
            for (RpgAiDuelState.CardSlot m : state.getMonsters(1)) {
                if (m != null && m.isFaceUp() && m.isAttackPos() && m.sequence != state.lastAttackerSeq) {
                    int atk = Math.max(0, m.atk > 0 ? m.atk : state.getCardBaseAtk(m.code));
                    if (atk > otherMaxAtk) otherMaxAtk = atk;
                }
            }
            if (otherMaxAtk > attAtk && otherMaxAtk >= state.eraTypicalLowerAtk) {
                return true;
            }
        }
        return shouldActivateMirrorForce();
    }

    /**
     * Evaluates whether an incoming opponent attack warrants spending Waboku or defensive Kunai with Chain.
     * Avoids wasting battle traps when our attacked monster ALREADY wins/walls the combat cleanly
     * or when a face-down reactive Flip/Bounce monster (Man-Eater Bug, Penguin Soldier, Hane-Hane,
     * Wall of Illusion) wants to resolve its battle trigger.
     */
    private boolean shouldInterruptOpponentAttack(boolean isKunai) {
        RpgAiDuelState.CardSlot att = (state.lastAttackerLocalCtrl == 1
                && state.lastAttackerSeq >= 0 && state.lastAttackerSeq < 7)
                ? state.mzone[1][state.lastAttackerSeq] : null;
        RpgAiDuelState.CardSlot def = (state.lastDefenderLocalCtrl == 0
                && state.lastDefenderSeq >= 0 && state.lastDefenderSeq < 7)
                ? state.mzone[0][state.lastDefenderSeq] : null;
        if (att == null) return true;
        int attAtk = Math.max(0, att.atk > 0 ? att.atk : state.getCardBaseAtk(att.code));
        int attDef = Math.max(0, att.def > 0 ? att.def : state.getCardBaseDef(att.code));

        // Direct attack: protect against meaningful damage or lethal
        if (def == null) {
            return attAtk >= 600 || attAtk >= state.lp[0];
        }

        if (def.isFaceUp() && def.isAttackPos()) {
            int defAtk = Math.max(0, def.atk > 0 ? def.atk : state.getCardBaseAtk(def.code));
            if (defAtk > attAtk && att.code != RpgAiCardKnowledge.DD_WARRIOR) {
                return false; // We already win this combat cleanly!
            }
            // Don't burn Waboku / attack-stoppers just to save an already-flipped spent Flip monster
            // (e.g. face-up Magician of Faith 300 / Morphing Jar 700 / Needle Worm 750) from tiny chip damage!
            if (!isKunai && defAtk <= 900 && RpgAiCardKnowledge.isFlipMonster(def.code)
                    && def.code != RpgAiCardKnowledge.SPEAR_CRETIN) {
                int dmg = Math.max(0, attAtk - defAtk);
                int oppTotalAtk = state.getTotalFaceUpAtk(1);
                if (dmg < 1000 && oppTotalAtk < 1800 && dmg < state.lp[0] / 3 && oppTotalAtk < state.lp[0]) {
                    return false;
                }
            }
            return true;
        }

        // Attacked monster is in Defense Position (face-down or face-up)
        int defVal = Math.max(0, def.def > 0 ? def.def : state.getCardBaseDef(def.code));
        if (def.isFaceDown()) {
            int defCode = def.code;
            // Reactive Flip/Bounce monsters (Man-Eater Bug, Penguin Soldier, Hane-Hane, Wall of Illusion):
            // do NOT waste Kunai interrupting our own Flip removal when LP is safe!
            if (isKunai && (defCode == RpgAiCardKnowledge.MAN_EATER_BUG
                    || defCode == RpgAiCardKnowledge.PENGUIN_SOLDIER
                    || defCode == RpgAiCardKnowledge.HANE_HANE
                    || defCode == RpgAiCardKnowledge.WALL_OF_ILLUSION)) {
                return false;
            }
        }
        if (defVal >= attAtk) {
            // Our Defense wall already blocks this attacker for 0 damage!
            if (!isKunai) {
                // Save Waboku unless opponent has another face-up attacker that CAN break through
                return state.getStrongestAtk(1) > defVal;
            }
            // For Kunai with Chain: only spend it on an already-blocked attack if switching the
            // attacker to DEF makes it killable next turn OR we also gain a permanent +500 equip!
            int followUpAtk = Math.max(state.getStrongestAtk(0), state.eraTypicalLowerAtk);
            return (attDef < followUpAtk && attAtk >= state.eraTopLowerAtk) || hasFaceUpMonster(0);
        }
        return true;
    }

    private boolean shouldActivateMagicalHats() {
        RpgAiDuelState.CardSlot att = (state.lastAttackerLocalCtrl == 1
                && state.lastAttackerSeq >= 0 && state.lastAttackerSeq < 7)
                ? state.mzone[1][state.lastAttackerSeq] : null;
        RpgAiDuelState.CardSlot def = (state.lastDefenderLocalCtrl == 0
                && state.lastDefenderSeq >= 0 && state.lastDefenderSeq < 7)
                ? state.mzone[0][state.lastDefenderSeq] : null;
        if (att != null && def != null && def.isFaceUp()) {
            int attAtk = Math.max(0, att.atk > 0 ? att.atk : state.getCardBaseAtk(att.code));
            if (def.isAttackPos()) {
                int defAtk = Math.max(0, def.atk > 0 ? def.atk : state.getCardBaseAtk(def.code));
                if (defAtk > attAtk) return false; // We already win this combat cleanly!
            } else if (def.isDefensePos()) {
                int defVal = Math.max(0, def.def > 0 ? def.def : state.getCardBaseDef(def.code));
                if (defVal >= attAtk) return false; // Our Defense wall already blocks cleanly!
            }
        }
        return true;
    }

    private boolean shouldActivateKuriboh() {
        RpgAiDuelState.CardSlot att = (state.lastAttackerLocalCtrl == 1
                && state.lastAttackerSeq >= 0 && state.lastAttackerSeq < 7)
                ? state.mzone[1][state.lastAttackerSeq] : null;
        if (att == null) return state.lp[0] <= 2000;
        int attAtk = Math.max(0, att.atk > 0 ? att.atk : state.getCardBaseAtk(att.code));
        int dmg = attAtk;
        if (state.lastDefenderLocalCtrl == 0 && state.lastDefenderSeq >= 0 && state.lastDefenderSeq < 7) {
            RpgAiDuelState.CardSlot def = state.mzone[0][state.lastDefenderSeq];
            if (def != null) {
                if (def.isDefensePos()) {
                    dmg = 0; // Defense-position monsters take 0 battle damage in 1999 OCG
                } else if (def.isFaceUp() && def.isAttackPos()) {
                    int defAtk = Math.max(0, def.atk > 0 ? def.atk : state.getCardBaseAtk(def.code));
                    dmg = Math.max(0, attAtk - defAtk);
                }
            }
        }
        if (dmg <= 0) return false;
        if (dmg >= state.lp[0]) return true; // Prevent lethal!
        if (dmg >= 1000) return true;
        return dmg >= 600 && state.lp[0] <= 2500;
    }

    private int getBestOppGraveSpellScore() {
        int best = 0;
        for (RpgAiDuelState.CardSlot c : state.grave[1]) {
            if (c == null) continue;
            RpgCard card = state.lookupCard(c.code);
            boolean isSpell = c.isSpell() || (card != null && "spell".equalsIgnoreCase(card.frameType));
            if (!isSpell) continue;
            int sc = RpgAiCardKnowledge.getSpellRecoveryScore(c.code, style, state.lp[1]);
            if (sc > best) best = sc;
        }
        return best;
    }

    /**
     * Evaluates whether activating Metalmorph / Reinforcements / offensive Kunai with Chain is legal
     * on OUR OWN face-up monster AND produces a genuine combat swing or immediate lethal.
     * Prevents equipping/buffing opponent's monster when AI only controls face-down monsters!
     */
    private boolean shouldActivateBattleBuffTrap(int code, boolean fromBattleCmd) {
        if (!hasFaceUpMonster(0)) {
            return false;
        }
        int baseBuff = (code == RpgAiCardKnowledge.METALMORPH) ? 300
                : (code == RpgAiCardKnowledge.RUSH_RECKLESSLY ? 700 : 500);
        if (!state.isMyTurn()) {
            // Opponent's Battle Phase: only buff when opponent is attacking our FACE-UP Attack monster
            // and the buff flips a losing/tied battle into a win or trade!
            if (state.lastAttackerLocalCtrl != 1 || state.lastDefenderLocalCtrl != 0) {
                return false;
            }
            RpgAiDuelState.CardSlot attacker = (state.lastAttackerSeq >= 0 && state.lastAttackerSeq < 7)
                    ? state.mzone[1][state.lastAttackerSeq] : null;
            RpgAiDuelState.CardSlot defender = (state.lastDefenderSeq >= 0 && state.lastDefenderSeq < 7)
                    ? state.mzone[0][state.lastDefenderSeq] : null;
            if (attacker == null || !attacker.isFaceUp() || !attacker.isAttackPos()
                    || defender == null || !defender.isFaceUp() || !defender.isAttackPos()) {
                return false;
            }
            int attAtk = Math.max(0, attacker.atk > 0 ? attacker.atk : state.getCardBaseAtk(attacker.code));
            int defAtk = Math.max(0, defender.atk > 0 ? defender.atk : state.getCardBaseAtk(defender.code));
            return defAtk <= attAtk && (defAtk + baseBuff) >= attAtk;
        }

        // AI's own Battle Phase: must have a face-up Attack-Position monster to benefit!
        if (!hasFaceUpAttackMonster(0)) {
            return false;
        }
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        if (oppMons.isEmpty()) {
            // On an open board, only burn Reinforcements/Kunai/Metalmorph if it secures immediate lethal!
            int totalAtk = state.getTotalFaceUpAtk(0);
            return totalAtk < state.lp[1] && (totalAtk + baseBuff) >= state.lp[1];
        }

        // During an active attack declaration/damage step, evaluate our attacking monster vs defender!
        if (!fromBattleCmd && state.lastAttackerLocalCtrl == 0
                && state.lastAttackerSeq >= 0 && state.lastAttackerSeq < 7) {
            RpgAiDuelState.CardSlot att = state.mzone[0][state.lastAttackerSeq];
            RpgAiDuelState.CardSlot def = (state.lastDefenderLocalCtrl == 1
                    && state.lastDefenderSeq >= 0 && state.lastDefenderSeq < 7)
                    ? state.mzone[1][state.lastDefenderSeq] : null;
            if (att != null && att.isFaceUp() && att.isAttackPos() && def != null) {
                int myAtk = Math.max(0, att.atk);
                int effBuff = baseBuff;
                if (code == RpgAiCardKnowledge.METALMORPH && def.isFaceUp()) {
                    effBuff += Math.max(0, def.atk) / 2;
                }
                int oppVal = def.isFaceUp()
                        ? (def.isAttackPos() ? def.atk : def.def)
                        : state.eraEstimatedFaceDownDef;
                return myAtk <= oppVal && (myAtk + effBuff) >= oppVal;
            }
        }

        // Pre-attack battle step: check if buffing our strongest face-up Attack monster flips a combat matchup!
        int bestMyAtk = state.getStrongestAtk(0);
        for (RpgAiDuelState.CardSlot opp : oppMons) {
            if (!opp.isFaceUp()) continue;
            int oppVal = opp.isAttackPos() ? opp.atk : opp.def;
            int effBuff = baseBuff;
            if (code == RpgAiCardKnowledge.METALMORPH) {
                effBuff += Math.max(0, opp.atk) / 2;
            }
            if (bestMyAtk <= oppVal && (bestMyAtk + effBuff) > oppVal) {
                return true;
            }
        }
        return false;
    }

    /**
     * Evaluates whether activating Mirror Wall on the current incoming opponent attack earns real value.
     * Avoids wasting Mirror Wall on weak attacks our monster already beats cleanly or tiny non-lethal pokes.
     */
    private boolean shouldActivateMirrorWallOnAttack() {
        RpgAiDuelState.CardSlot attacker = (state.lastAttackerSeq >= 0 && state.lastAttackerSeq < 7)
                ? state.mzone[1][state.lastAttackerSeq] : null;
        if (attacker == null) {
            return true; // synthetic/untracked attack event fallback
        }
        int attackerAtk = Math.max(0, attacker.atk > 0 ? attacker.atk : state.getCardBaseAtk(attacker.code));
        if (attackerAtk <= 0) {
            return false;
        }
        RpgAiDuelState.CardSlot defender = (state.lastDefenderLocalCtrl == 0
                && state.lastDefenderSeq >= 0 && state.lastDefenderSeq < 7)
                ? state.mzone[0][state.lastDefenderSeq] : null;
        if (defender != null) {
            if (defender.isFaceUp() && defender.isAttackPos()) {
                int defAtk = Math.max(0, defender.atk > 0 ? defender.atk : state.getCardBaseAtk(defender.code));
                return attackerAtk >= defAtk;
            }
            if (defender.isFaceUp() && defender.isDefensePos()) {
                int defVal = Math.max(0, defender.def > 0 ? defender.def : state.getCardBaseDef(defender.code));
                return attackerAtk > defVal;
            }
            // Face-down defense monster: fire against real attackers
            return attackerAtk >= Math.min(state.eraTypicalLowerAtk, state.eraEstimatedFaceDownDef);
        }
        // Direct attack: always stop lethal or significant direct damage, skip tiny pokes at healthy LP
        return attackerAtk >= state.lp[0] || attackerAtk >= state.eraTypicalLowerAtk;
    }

    /**
     * Evaluates whether to pay Mirror Wall's 2000 LP Standby Phase maintenance cost.
     * Mirror Wall already earned its surprise value when activated; paying 2000 LP every turn
     * when the opponent has no major attacking threat (or when we can remove it for free in Main 1)
     * simply bleeds AI's LP down into lethal range.
     */
    boolean shouldPayMirrorWallMaintenance() {
        if (state.lp[0] < 3500) {
            return false;
        }
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        if (oppMons.isEmpty()) {
            return false;
        }
        int oppStrongestAtk = state.getStrongestAtk(1);
        int oppTotalAtk = state.getTotalFaceUpAtk(1);
        if (oppStrongestAtk <= 0) {
            return false;
        }
        // If we already hold guaranteed removal (Raigeki / Fissure / Dark Hole) for Main 1, don't pay 2000 LP!
        if (hasGuaranteedRemovalInHand(state.getMonsters(0), oppMons)) {
            return false;
        }
        int myBestOnField = state.getStrongestAtk(0);
        // Only worth paying 2000 LP against a real >=2000 ATK attacker that outclasses our current field
        if (oppStrongestAtk > myBestOnField && oppStrongestAtk >= 2000) {
            return true;
        }
        // Stall decks (Exodia/Burn/Mill) may pay 2000 LP at >=4000 LP to survive >=2500 incoming damage
        if ((isExodiaStyle() || isBurnStyle() || isMillStyle())
                && state.lp[0] >= 4000 && oppTotalAtk >= 2500 && oppStrongestAtk > myBestOnField) {
            return true;
        }
        return false;
    }

    // =========================================================================
    // MSG_SELECT_EFFECTYN & MSG_SELECT_YESNO
    // =========================================================================

    public int chooseEffectYn(ByteBuffer data) {
        if (data.remaining() < 13) return 1;
        data.get(); // player
        int code = data.getInt();
        // Sinister Serpent (pre-errata infinite GY return), Sanga/Suijin/Kazejin, Sangan/Witch/Last Will, etc.
        if (code == RpgAiCardKnowledge.SINISTER_SERPENT) {
            setPendingActivatingCode(code);
            return 1;
        }
        // Malevolent Nuzzler GY effect (pay 500 LP to top-deck a +700 equip): almost always worse than drawing a fresh card!
        if (code == RpgAiCardKnowledge.MALEVOLENT_NUZZLER) {
            return 0;
        }
        // Axe of Despair GY effect (tribute 1 monster to top-deck): only worth it when tributing Sangan/Witch or a stolen monster!
        if (code == RpgAiCardKnowledge.AXE_OF_DESPAIR) {
            boolean hasFreeTribute = state.hasStolenMonsterOnMyField()
                    || hasMonsterOnField(0, RpgAiCardKnowledge.SANGAN)
                    || hasMonsterOnField(0, RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST);
            if (!hasFreeTribute) {
                return 0;
            }
        }
        if (code == RpgAiCardKnowledge.MAN_EATER_BUG || code == RpgAiCardKnowledge.HANE_HANE
                || code == RpgAiCardKnowledge.PENGUIN_SOLDIER) {
            if (code == RpgAiCardKnowledge.PENGUIN_SOLDIER
                    && isMillStyle()
                    && hasFaceUpMonsterOnField(0, RpgAiCardKnowledge.NEEDLE_WORM)) {
                setPendingActivatingCode(code);
                return 1;
            }
            if (!state.getMonsters(1).isEmpty() || state.hasStolenMonsterOnMyField()) {
                setPendingActivatingCode(code);
                return 1;
            }
            return 0;
        }
        if (code == RpgAiCardKnowledge.MORPHING_JAR && isExodiaStyle()
                && state.getUniqueExodiaPiecesInHand().size() >= 2) {
            return 0;
        }
        setPendingActivatingCode(code);
        return 1;
    }

    public int chooseYesNo(ByteBuffer data) {
        if (data.remaining() < 5) return 1;
        data.get(); // player
        int desc = data.getInt();
        // sys 210 ("Continue selecting?" / optional extra action) -> no by default
        if (desc == 210) return 0;
        // sys 30 (ocgcore processor.cpp Battle Replay: "Do you want to re-select an attack target?")
        // Cancel the replay if our attacking monster can no longer profitably attack any opponent monster!
        if ((desc == 30 || desc == 211) && state.isBattlePhase()) {
            pendingAttackTargetSeq = -1;
            List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
            if (!oppMons.isEmpty() && pendingAttackerSeq >= 0 && pendingAttackerSeq < 7) {
                RpgAiDuelState.CardSlot att = state.mzone[0][pendingAttackerSeq];
                if (att != null) {
                    int myAtk = getFieldMonsterAtk(0, pendingAttackerSeq, att.code);
                    CmdEntry dummy = new CmdEntry(att.code, 0, 0, RpgAiDuelState.LOC_MZONE, pendingAttackerSeq, 0, 0, 0);
                    if (evaluateBestAttackForMonster(dummy, myAtk, oppMons) <= 0) {
                        return 0;
                    }
                }
            }
            return 1;
        }
        int cardCode = (desc >>> 4);
        // Mirror Wall Standby Phase 2000 LP maintenance prompt
        if (cardCode == RpgAiCardKnowledge.MIRROR_WALL) {
            return shouldPayMirrorWallMaintenance() ? 1 : 0;
        }
        // Pre-errata Imperial Order Standby Phase 700 LP optional maintenance prompt
        if (cardCode == RpgAiCardKnowledge.IMPERIAL_ORDER) {
            return shouldPayImperialOrderMaintenance() ? 1 : 0;
        }
        // Messenger of Peace Standby Phase 100 LP optional maintenance prompt
        if (cardCode == RpgAiCardKnowledge.MESSENGER_OF_PEACE) {
            return shouldPayMessengerOfPeaceMaintenance() ? 1 : 0;
        }
        // Last Will (85602018) immediate/delayed Special Summon prompt: tag pendingActivatingCode
        // so the following MSG_SELECT_CARD knows it is a Last Will Deck Special Summon, not Sangan/Witch!
        if (cardCode == RpgAiCardKnowledge.LAST_WILL) {
            setPendingActivatingCode(RpgAiCardKnowledge.LAST_WILL);
            return 1;
        }
        return 1;
    }

    // =========================================================================
    // MSG_SELECT_CARD (Attack Target, Equip Target, Discard, Search, Reborn, Destroy, Bounce)
    // =========================================================================

    public byte[] chooseSelectCard(ByteBuffer data) {
        if (data.remaining() < 5) return intBytes(0);
        data.get(); // player
        boolean cancelable = (data.get() & 0xFF) != 0;
        int min = data.get() & 0xFF;
        int max = data.get() & 0xFF;
        int count = data.get() & 0xFF;

        List<SelectCardItem> items = new ArrayList<>();
        for (int i = 0; i < count && data.remaining() >= 8; i++) {
            int rawCode = data.getInt();
            int ctrl = data.get() & 0xFF;
            int loc = data.get() & 0xFF;
            int seq = data.get() & 0xFF;
            int subSeq = data.get() & 0xFF;
            int localCtrl = state.localPlayer(ctrl & 1);
            int code = rawCode;
            if (code == 0) {
                if (localCtrl == 1 && loc == RpgAiDuelState.LOC_DECK
                        && i < state.lastConfirmedOppDeckOrder.size()) {
                    code = state.lastConfirmedOppDeckOrder.get(i);
                } else {
                    RpgAiDuelState.CardSlot s = state.getCard(localCtrl, loc, seq);
                    if (s != null) code = s.code;
                }
            }
            items.add(new SelectCardItem(code, ctrl, localCtrl, loc, seq, subSeq, i, 0));
        }
        if (items.isEmpty()) return intBytes(cancelable ? -1 : 0);

        int hint = state.lastSelectHint;
        int pendingCode = getPendingActivatingCode();
        int activeCode = state.lastCardHintCode != 0
                ? state.lastCardHintCode
                : (pendingCode != 0 ? pendingCode : state.lastActivatingCode);

        List<Integer> chosenIndices = selectBestCards(items, min, max, hint, activeCode);
        state.lastSelectHint = 0;
        state.lastCardHintCode = 0;

        if (chosenIndices.isEmpty() && cancelable) {
            return intBytes(-1);
        }
        // Clamp count to [min, max]
        while (chosenIndices.size() < min) {
            for (SelectCardItem it : items) {
                if (!chosenIndices.contains(it.index)) {
                    chosenIndices.add(it.index);
                    if (chosenIndices.size() >= min) break;
                }
            }
            if (chosenIndices.size() < min) break;
        }
        while (chosenIndices.size() > max && max > 0) {
            chosenIndices.remove(chosenIndices.size() - 1);
        }

        byte[] resp = new byte[1 + chosenIndices.size()];
        resp[0] = (byte) chosenIndices.size();
        for (int i = 0; i < chosenIndices.size(); i++) {
            resp[1 + i] = (byte) chosenIndices.get(i).intValue();
        }
        return resp;
    }

    private List<Integer> selectBestCards(List<SelectCardItem> items, int min, int max, int hint, int activeCode) {
        boolean allMyHand = allMatch(items, 0, RpgAiDuelState.LOC_HAND);
        boolean allOppHand = allMatch(items, 1, RpgAiDuelState.LOC_HAND);
        boolean allMyDeck = allMatch(items, 0, RpgAiDuelState.LOC_DECK);
        boolean allOppDeck = allMatch(items, 1, RpgAiDuelState.LOC_DECK);
        boolean allGrave = allInLocation(items, RpgAiDuelState.LOC_GRAVE);
        boolean allExtra = allInLocation(items, RpgAiDuelState.LOC_EXTRA);
        boolean allOppMzone = allMatch(items, 1, RpgAiDuelState.LOC_MZONE);
        boolean hasOppField = anyOnField(items, 1);
        boolean hasMyField = anyOnField(items, 0);

        // 0) Confiscation / Forceful Sentry: picking from OPPONENT's hand -> strip highest-impact threat!
        if (allOppHand) {
            return pickTopN(items, min, (a, b) -> Integer.compare(
                    scoreOppHandSnipePriority(b), scoreOppHandSnipePriority(a)));
        }

        // 0b) Opponent's Painful Choice prompt (choosing 1 of opponent's 5 revealed deck cards to give them)
        //     -> ALWAYS give them the LOWEST-threat card!
        if (allOppDeck) {
            return pickTopN(items, min, (a, b) -> Integer.compare(
                    scoreOppHandSnipePriority(a), scoreOppHandSnipePriority(b)));
        }

        // 1) Attack target selection in Battle Phase!
        if (state.isBattlePhase() && pendingAttackerSeq >= 0 && allOppMzone) {
            int attackerAtk = getFieldMonsterAtk(0, pendingAttackerSeq, 0);
            return pickTopN(items, min, (a, b) -> Integer.compare(
                    scoreAttackTarget(b, attackerAtk), scoreAttackTarget(a, attackerAtk)));
        }

        // 2) Equip Spell / Metalmorph / Reinforcements / Rush Recklessly / Makiu target:
        //    ALWAYS pick OUR OWN highest-ATK monster (except Snatch Steal which targets OPPONENT)!
        if ((RpgAiCardKnowledge.isEquipSpell(activeCode) && activeCode != RpgAiCardKnowledge.SNATCH_STEAL)
                || activeCode == RpgAiCardKnowledge.METALMORPH
                || activeCode == RpgAiCardKnowledge.REINFORCEMENTS
                || activeCode == RpgAiCardKnowledge.RUSH_RECKLESSLY
                || activeCode == RpgAiCardKnowledge.MAKIU
                || (hint == 518 && activeCode != RpgAiCardKnowledge.SNATCH_STEAL)) {
            final int buffCode = activeCode;
            return pickTopN(items, min, (a, b) -> Integer.compare(
                    scoreFriendlyBuffTarget(b, buffCode), scoreFriendlyBuffTarget(a, buffCode)));
        }

        // 2b) Ring of Destruction: strictly non-suicide target selection!
        if (activeCode == RpgAiCardKnowledge.RING_OF_DESTRUCTION && (hasOppField || hasMyField)) {
            return pickTopN(items, min, (a, b) -> Integer.compare(
                    scoreRingOfDestructionTarget(b), scoreRingOfDestructionTarget(a)));
        }

        // 3) Discard from hand (Graceful Charity, Tribute to the Doomed, Delinquent Duo, End Phase discard hint=501/504)
        //    Pick sequentially while decrementing remaining copy counts so a 2-of Exodia piece can only
        //    have ONE duplicate discarded and NEVER throws away its last remaining copy!
        if (allMyHand && (hint == 501 || hint == 504
                || activeCode == RpgAiCardKnowledge.GRACEFUL_CHARITY
                || activeCode == RpgAiCardKnowledge.TRIBUTE_TO_THE_DOOMED
                || activeCode == RpgAiCardKnowledge.DELINQUENT_DUO)) {
            return pickDiscardCards(items, min);
        }

        // 4) Search / Special Summon / Painful Choice from Deck
        //    For multi-search effects like Thunder Dragon (min=1, max=2, HINTMSG_ATOHAND=506),
        //    ALWAYS grab up to max copies (1-for-2!) instead of stopping at min=1!
        if (allMyDeck) {
            boolean isThunderDragonSearch = activeCode == RpgAiCardKnowledge.THUNDER_DRAGON
                    || (!items.isEmpty() && items.get(0).code == RpgAiCardKnowledge.THUNDER_DRAGON);
            int want = (max > min && (isThunderDragonSearch || hint == 506))
                    ? Math.min(max, items.size()) : min;
            return pickTopN(items, want, (a, b) -> Integer.compare(
                    scoreDeckSearchTarget(b, activeCode, hint), scoreDeckSearchTarget(a, activeCode, hint)));
        }

        // 5) Extra Deck selection (Cyber-Stein / Polymerization)
        if (allExtra) {
            return pickTopN(items, min, (a, b) -> Integer.compare(
                    state.getCardBaseAtk(b.code), state.getCardBaseAtk(a.code)));
        }

        // 6) Graveyard selection (Monster Reborn, Premature Burial, Call of the Haunted, The Shallow Grave,
        //    Backup Soldier, Magician of Faith, Mask of Darkness)
        if (allGrave) {
            int want = (activeCode == RpgAiCardKnowledge.BACKUP_SOLDIER && max > min)
                    ? Math.min(max, items.size()) : min;
            return pickTopN(items, want, (a, b) -> Integer.compare(
                    scoreGraveTarget(b, activeCode), scoreGraveTarget(a, activeCode)));
        }

        // 7) Destroy / Bounce / Steal / Target on field (Man-Eater Bug, Penguin Soldier, Hane-Hane,
        //    Change of Heart, Snatch Steal, Tribute to the Doomed, Nobleman of Crossout/Extermination,
        //    MST, Dust Tornado, Armed Ninja, Stop Defense, Two-Pronged Attack)
        boolean isBounceEffect = activeCode == RpgAiCardKnowledge.PENGUIN_SOLDIER
                || activeCode == RpgAiCardKnowledge.HANE_HANE
                || hint == 505;
        if (activeCode == RpgAiCardKnowledge.PENGUIN_SOLDIER && isMillStyle() && hasMyField) {
            // In Mill decks, Penguin Soldier (up to 2 bounces) can bounce our own face-up spent
            // Needle Worm back to hand so we can re-Set and mill 5 again! Only skip when opponent
            // has lethal unblocked Battle Phase damage requiring all bounces on enemy attackers.
            List<SelectCardItem> myNeedleWorms = new ArrayList<>();
            List<SelectCardItem> oppOnly = new ArrayList<>();
            for (SelectCardItem it : items) {
                if (it.localCtrl == 1) {
                    oppOnly.add(it);
                } else if (it.localCtrl == 0 && it.location == RpgAiDuelState.LOC_MZONE) {
                    RpgAiDuelState.CardSlot slot = state.getCard(0, it.location, it.sequence);
                    if (slot != null && slot.isFaceUp() && slot.code == RpgAiCardKnowledge.NEEDLE_WORM) {
                        myNeedleWorms.add(it);
                    }
                }
            }
            if (!myNeedleWorms.isEmpty()) {
                int cap = max > 0 ? max : min;
                boolean oppBpLethal = !state.isMyTurn() && state.isBattlePhase()
                        && oppOnly.size() >= 2
                        && state.getTotalFaceUpAtk(1) >= state.lp[0];
                if (!oppBpLethal) {
                    List<Integer> chosen = new ArrayList<>();
                    if (oppOnly.isEmpty()) {
                        for (int i = 0; i < Math.min(cap, myNeedleWorms.size()); i++) {
                            chosen.add(myNeedleWorms.get(i).index);
                        }
                        return chosen;
                    }
                    if (cap >= 2) {
                        // Recycle 1 own face-up Needle Worm + bounce 1 worthwhile enemy monster (or 2nd own Needle Worm)
                        chosen.add(myNeedleWorms.get(0).index);
                        List<Integer> oppPicks = pickEnemyRemovalTargets(oppOnly, 1, activeCode, hint);
                        if (!oppPicks.isEmpty()) {
                            int oppIdx = oppPicks.get(0);
                            SelectCardItem oppPicked = null;
                            for (SelectCardItem o : oppOnly) {
                                if (o.index == oppIdx) {
                                    oppPicked = o;
                                    break;
                                }
                            }
                            if (oppPicked != null && scoreEnemyRemovalTarget(oppPicked, activeCode, hint) >= 2500) {
                                chosen.add(oppIdx);
                            } else if (myNeedleWorms.size() >= 2) {
                                chosen.add(myNeedleWorms.get(1).index);
                            }
                        }
                        return chosen;
                    }
                }
            }
        }
        if (hasOppField) {
            // For multi-target bounce like Penguin Soldier (min=1, max=2): ONLY select opponent's monsters,
            // do NOT select our own monsters beyond min, and do NOT optionally bounce opponent's spent Mill
            // monsters (Needle Worm / Morphing Jar / Cyber Jar / Spear Cretin) back to their hand for free!
            List<SelectCardItem> oppOnly = new ArrayList<>();
            for (SelectCardItem it : items) {
                if (it.localCtrl == 1) oppOnly.add(it);
            }
            if (!oppOnly.isEmpty()) {
                List<SelectCardItem> targetPool = oppOnly;
                if (isBounceEffect && max > min) {
                    List<SelectCardItem> worthBouncing = new ArrayList<>();
                    for (SelectCardItem it : oppOnly) {
                        if (scoreEnemyRemovalTarget(it, activeCode, hint) >= 2500) {
                            worthBouncing.add(it);
                        }
                    }
                    if (worthBouncing.size() >= min) {
                        targetPool = worthBouncing;
                    }
                }
                int want = Math.min(max, Math.max(min, targetPool.size()));
                if (targetPool.size() >= want) {
                    return pickEnemyRemovalTargets(targetPool, want, activeCode, hint);
                }
            }
            return pickTopN(items, min, (a, b) -> Integer.compare(
                    scoreEnemyRemovalTarget(b, activeCode, hint), scoreEnemyRemovalTarget(a, activeCode, hint)));
        }

        // 8) Tribute/Cost from our own field (Cannon Soldier, Catapult Turtle, Crush Card Virus, Two-Pronged Attack)
        if (hasMyField) {
            return pickTopN(items, min, (a, b) -> Integer.compare(
                    scoreTributeSacrificePriority(b, activeCode), scoreTributeSacrificePriority(a, activeCode)));
        }

        // Default: highest base ATK / value
        return pickTopN(items, min, (a, b) -> Integer.compare(
                state.getCardBaseAtk(b.code), state.getCardBaseAtk(a.code)));
    }

    /** Higher score = BIGGER threat in opponent's hand (Confiscation / Forceful Sentry). */
    private int scoreOppHandSnipePriority(SelectCardItem item) {
        int code = item.code;
        if (RpgAiCardKnowledge.isExodiaPiece(code)) return 100000;
        if (code == RpgAiCardKnowledge.POT_OF_GREED) return 95000;
        if (code == RpgAiCardKnowledge.RAIGEKI) return 92000;
        if (code == RpgAiCardKnowledge.CHANGE_OF_HEART || code == RpgAiCardKnowledge.SNATCH_STEAL) return 90000;
        if (code == RpgAiCardKnowledge.DELINQUENT_DUO || code == RpgAiCardKnowledge.CONFISCATION
                || code == RpgAiCardKnowledge.FORCEFUL_SENTRY) return 89000;
        if (code == RpgAiCardKnowledge.MONSTER_REBORN || code == RpgAiCardKnowledge.PREMATURE_BURIAL) return 87000;
        if (code == RpgAiCardKnowledge.GRACEFUL_CHARITY || code == RpgAiCardKnowledge.PAINFUL_CHOICE) return 86000;
        if (code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER || code == RpgAiCardKnowledge.HEAVY_STORM) return 85000;
        if (code == RpgAiCardKnowledge.DARK_HOLE) return 84000;
        if (code == RpgAiCardKnowledge.IMPERIAL_ORDER || code == RpgAiCardKnowledge.MIRROR_FORCE
                || code == RpgAiCardKnowledge.RING_OF_DESTRUCTION || code == RpgAiCardKnowledge.CRUSH_CARD_VIRUS) return 82000;
        if (code == RpgAiCardKnowledge.JINZO || code == RpgAiCardKnowledge.CYBER_JAR
                || code == RpgAiCardKnowledge.CYBER_STEIN || code == RpgAiCardKnowledge.SANGAN
                || code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST) return 78000;
        if (code == RpgAiCardKnowledge.SINISTER_SERPENT) return 100; // NEVER discard opponent's Serpent!
        RpgCard c = state.lookupCard(code);
        if (c != null && c.isMonster()) {
            return 30000 + Math.max(c.atk, c.def);
        }
        return 40000;
    }

    /** Dedicated target scorer for Ring of Destruction: maximize safe lethal / threat removal, NEVER suicide! */
    private int scoreRingOfDestructionTarget(SelectCardItem item) {
        RpgAiDuelState.CardSlot slot = state.getCard(item.localCtrl, item.location, item.sequence);
        int atk = slot != null ? Math.max(0, slot.atk) : state.getCardBaseAtk(item.code);
        // Absolute hard veto against self-suicide!
        if (atk >= state.lp[0]) {
            return -100000 - atk;
        }
        // Immediate non-suicide lethal on ANY monster!
        if (atk >= state.lp[1]) {
            return 100000 + atk;
        }
        // Prefer destroying opponent's highest-ATK monster over our own
        if (item.localCtrl == 1) {
            return 20000 + atk;
        }
        return -20000 - atk;
    }

    private int scoreAttackTarget(SelectCardItem item, int attackerAtk) {
        RpgAiDuelState.CardSlot slot = state.getCard(item.localCtrl, item.location, item.sequence);
        if (slot == null) return 0;
        RpgAiDuelState.CardSlot attackerSlot = (pendingAttackerSeq >= 0 && pendingAttackerSeq < 7)
                ? state.mzone[0][pendingAttackerSeq] : null;
        int attackerCode = attackerSlot != null ? attackerSlot.code : 0;
        boolean attackerStolen = pendingAttackerSeq >= 0 && isStolenSlot(pendingAttackerSeq);
        int attackerLossVal = pendingAttackerSeq >= 0
                ? computeAttackerLossValue(pendingAttackerSeq, attackerCode, attackerAtk)
                : attackerAtk;
        int plannedBonus = (pendingAttackTargetSeq >= 0 && item.sequence == pendingAttackTargetSeq) ? 12000 : 0;

        if (slot.isFaceUp() && isBattleBanishRetaliation(slot.code)) {
            if (slot.isAttackPos() && attackerAtk > slot.atk && (attackerAtk - slot.atk) >= state.lp[1]) {
                return 30000 + (attackerAtk - slot.atk); // Immediate lethal
            }
            if (attackerStolen) {
                return 11000 + (slot.isAttackPos() ? slot.atk : slot.def) + plannedBonus;
            }
            // If chooseBattleCmd explicitly assigned this cheaper attacker to clear D.D. Warrior, honor it!
            if (plannedBonus > 0) {
                return plannedBonus + (slot.isAttackPos() ? slot.atk : slot.def);
            }
            // Otherwise (e.g. Battle Replay or boss attacker): strongly avoid ramming a high-ATK boss into D.D. Warrior
            if (attackerLossVal >= 2000) {
                return -2000 - attackerLossVal + (slot.isAttackPos() ? (attackerAtk - slot.atk) : 0);
            }
            return (slot.isAttackPos() && attackerAtk >= slot.atk) ? (3500 + slot.atk) : 2500;
        }

        if (slot.isFaceUp() && slot.isAttackPos()) {
            if (attackerAtk > slot.atk) {
                int s = 10000 + slot.atk + plannedBonus;
                if (isBattleBounceRetaliation(slot.code)) {
                    s -= (attackerLossVal >= 2200 ? 7000 : 2500);
                }
                return s;
            }
            if (attackerAtk == slot.atk) return 3000 + slot.atk + plannedBonus;
            return -5000 - (slot.atk - attackerAtk);
        }
        if (slot.isFaceUp() && slot.isDefensePos()) {
            if (attackerAtk > slot.def) {
                int s = 6000 + slot.def + plannedBonus;
                if (isBattleBounceRetaliation(slot.code)) {
                    s -= (attackerLossVal >= 2200 ? 7000 : 2500);
                }
                return s;
            }
            return -4000 - (slot.def - attackerAtk);
        }
        // Face-down defense
        return 4500 + plannedBonus;
    }

    private int scoreFriendlyBuffTarget(SelectCardItem item, int activeCode) {
        if (item.localCtrl != 0) return -100000; // NEVER buff opponent's monster!
        RpgAiDuelState.CardSlot slot = state.getCard(0, item.location, item.sequence);
        int atk = slot != null ? slot.atk : state.getCardBaseAtk(item.code);
        int bonus = (slot != null && slot.isAttackPos()) ? 1000 : 0;
        if (item.code == RpgAiCardKnowledge.MAHA_VAILO) bonus += 600;
        if (slot != null && isMonsterAttackLocked(slot)) {
            bonus -= 6000; // NEVER waste Equip Spells on a monster attack-locked by Spellbinding Circle / Shadow Spell!
        }
        boolean isPermanentEquip = (RpgAiCardKnowledge.isEquipSpell(activeCode)
                && activeCode != RpgAiCardKnowledge.SNATCH_STEAL)
                || activeCode == RpgAiCardKnowledge.METALMORPH;
        if (isPermanentEquip && slot != null && slot.isStolenFromOpponent()) {
            int eqBonus = estimateEquipBonusForSlot(activeCode, slot);
            boolean stolenLethal = (state.getMonsters(1).isEmpty()
                    && state.getTotalFaceUpAtk(0) + eqBonus >= state.lp[1])
                    || canSingleHitCombatLethal(slot.code, atk + eqBonus);
            if (!stolenLethal) {
                bonus -= 5000; // Keep permanent equips on our own monsters instead of handing them back at EP!
            }
        }
        return atk + bonus;
    }

    private List<Integer> pickDiscardCards(List<SelectCardItem> items, int count) {
        List<SelectCardItem> pool = new ArrayList<>(items);
        java.util.Map<Integer, Integer> remainingCopies = new java.util.HashMap<>();
        for (SelectCardItem it : items) {
            int cur = remainingCopies.containsKey(it.code)
                    ? remainingCopies.get(it.code)
                    : Math.max(0, state.countInHand(it.code));
            if (!remainingCopies.containsKey(it.code)) {
                int inItems = 0;
                for (SelectCardItem other : items) {
                    if (other.code == it.code) inItems++;
                }
                remainingCopies.put(it.code, Math.max(cur, inItems));
            }
        }
        List<Integer> chosen = new ArrayList<>();
        int target = Math.min(count, pool.size());
        for (int step = 0; step < target; step++) {
            SelectCardItem best = null;
            int bestScore = Integer.MIN_VALUE;
            for (SelectCardItem it : pool) {
                int rem = remainingCopies.containsKey(it.code) ? remainingCopies.get(it.code) : 1;
                int s = scoreDiscardPriority(it, rem);
                if (best == null || s > bestScore) {
                    best = it;
                    bestScore = s;
                }
            }
            if (best == null) break;
            chosen.add(best.index);
            pool.remove(best);
            int rem = remainingCopies.containsKey(best.code) ? remainingCopies.get(best.code) : 1;
            remainingCopies.put(best.code, Math.max(0, rem - 1));
        }
        return chosen;
    }

    /** Higher score = MORE eager to discard. */
    private int scoreDiscardPriority(SelectCardItem item, int remainingCopiesInHand) {
        int code = item.code;
        // Pre-errata Sinister Serpent is INFINITE free discard fodder!
        if (code == RpgAiCardKnowledge.SINISTER_SERPENT) {
            return 9000;
        }
        // NEVER discard the last remaining copy of any Exodia piece!
        if (RpgAiCardKnowledge.isExodiaPiece(code)) {
            return remainingCopiesInHand >= 2 ? 5000 : -100000;
        }
        // Pre-errata Sangan/Witch discarded by Graceful Charity/Tribute to the Doomed triggers search!
        // Post-1999-12-20 errata: Sangan/Witch ONLY trigger from field to GY, so keep 1st copy to Summon/Set,
        // while allowing redundant 2nd/3rd duplicates to yield ahead of unique top beaters/power spells.
        if (RpgAiCardKnowledge.isSearcherMonster(code)) {
            if (state.isPreErrataSanganEra()
                    && (code == RpgAiCardKnowledge.SANGAN || code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST)) {
                return isExodiaStyle() ? 4500 : 2200;
            }
            if (remainingCopiesInHand >= 2) {
                return -1400;
            }
            return (isExodiaStyle() || isFusionStyle() || isBurnStyle()) ? -4500 : -3200;
        }
        // Thunder Dragon: protect 2 copies ONLY when Polymerization is live in hand for Twin-Headed Thunder Dragon (2800)!
        // Otherwise Thunder Dragon is prime +1 discard fodder for Graceful Charity / Tribute to the Doomed!
        if (code == RpgAiCardKnowledge.THUNDER_DRAGON) {
            if (state.hasCardInHand(RpgAiCardKnowledge.POLYMERIZATION)
                    && state.countInHand(RpgAiCardKnowledge.THUNDER_DRAGON) >= 2
                    && remainingCopiesInHand <= 2) {
                return -3500;
            }
            return 2200;
        }
        // Polymerization: protect if we actually have usable fusion materials; otherwise prime discard fodder!
        if (code == RpgAiCardKnowledge.POLYMERIZATION) {
            return hasUsableFusionMaterialsForPoly() ? -4500 : 1500;
        }
        // High-level brick when Monster Reborn / Premature Burial is in hand (classic discard Blue-Eyes + Reborn!)
        if ((state.hasCardInHand(RpgAiCardKnowledge.MONSTER_REBORN)
                || state.hasCardInHand(RpgAiCardKnowledge.PREMATURE_BURIAL))
                && state.tributesNeededForLevel(state.getCardLevel(code)) >= 2) {
            return 2800;
        }
        // In a Mill Mirror, self-draw spells accelerate our own deck-out!
        // Allow discarding them ahead of Needle Worm / Morphing Jar / Spear Cretin / Messenger of Peace.
        boolean millMirror = isMillStyle() && isUnderMillPressure();
        if (isMillStyle()) {
            if (code == RpgAiCardKnowledge.NEEDLE_WORM) {
                return remainingCopiesInHand >= 2 ? -3200 : -7500;
            }
            if (code == RpgAiCardKnowledge.MORPHING_JAR || code == RpgAiCardKnowledge.CYBER_JAR) {
                return remainingCopiesInHand >= 2 ? -3000 : -7200;
            }
            if (code == RpgAiCardKnowledge.MESSENGER_OF_PEACE) {
                return remainingCopiesInHand >= 2 ? -2200 : -6200;
            }
            if (code == RpgAiCardKnowledge.SPEAR_CRETIN) {
                return remainingCopiesInHand >= 2 ? -2500 : -6000;
            }
            if (code == RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT) {
                return remainingCopiesInHand >= 2 ? -2000 : -5500;
            }
            if (code == RpgAiCardKnowledge.THE_SHALLOW_GRAVE) {
                return remainingCopiesInHand >= 2 ? -1800 : -5000;
            }
            if (millMirror && (code == RpgAiCardKnowledge.UPSTART_GOBLIN)) {
                return 1200;
            }
        }
        // Never discard top-tier power spells & traps
        if (code == RpgAiCardKnowledge.POT_OF_GREED) {
            return (millMirror && state.deckCount[0] <= state.deckCount[1] + 5) ? -500 : -9000;
        }
        if (code == RpgAiCardKnowledge.GRACEFUL_CHARITY) {
            return (millMirror && state.deckCount[0] <= state.deckCount[1] + 5) ? -500 : -8500;
        }
        if (code == RpgAiCardKnowledge.RAIGEKI) return -8000;
        if (code == RpgAiCardKnowledge.MONSTER_REBORN || code == RpgAiCardKnowledge.PREMATURE_BURIAL) return -7500;
        if (code == RpgAiCardKnowledge.CHANGE_OF_HEART || code == RpgAiCardKnowledge.SNATCH_STEAL) return -7000;
        if (code == RpgAiCardKnowledge.DELINQUENT_DUO || code == RpgAiCardKnowledge.CONFISCATION
                || code == RpgAiCardKnowledge.FORCEFUL_SENTRY) {
            if ((code == RpgAiCardKnowledge.DELINQUENT_DUO || code == RpgAiCardKnowledge.CONFISCATION)
                    && state.lp[0] <= 1500) {
                return 600; // unplayable at low LP
            }
            if (state.hand[1].isEmpty()) {
                return -3200; // currently dead vs empty opponent hand; keep Feather Duster / live MoF ahead of it!
            }
            if (remainingCopiesInHand >= 2 && state.hand[1].size() <= 1) {
                return -2500;
            }
            return -7200;
        }
        if (code == RpgAiCardKnowledge.PAINFUL_CHOICE) return -7000;
        if (code == RpgAiCardKnowledge.DARK_HOLE) {
            return state.getMonsters(1).isEmpty() ? -3400 : -6500;
        }
        if (code == RpgAiCardKnowledge.MIRROR_FORCE || code == RpgAiCardKnowledge.IMPERIAL_ORDER
                || code == RpgAiCardKnowledge.RING_OF_DESTRUCTION) return -6500;
        if (code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER) return -6000;
        if (code == RpgAiCardKnowledge.CRUSH_CARD_VIRUS) return -6000;
        if (code == RpgAiCardKnowledge.LAST_WILL) return -5500;
        if (code == RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT) return -5000;
        if (code == RpgAiCardKnowledge.SOLEMN_JUDGMENT || code == RpgAiCardKnowledge.MAGIC_CYLINDER) return -5000;
        if (code == RpgAiCardKnowledge.TRAP_HOLE || code == RpgAiCardKnowledge.WIDESPREAD_RUIN) return -4500;
        if (code == RpgAiCardKnowledge.MIRROR_WALL) return -4500;
        if (code == RpgAiCardKnowledge.CALL_OF_THE_HAUNTED) return -4500;
        if (code == RpgAiCardKnowledge.MAGICIAN_OF_FAITH && remainingCopiesInHand == 1) {
            if (getBestSpellRecoveryScoreInMyGrave() >= 80) return -4200;
            if (state.hasGoodSpellInMyGrave()) return -2800;
        }
        if (code == RpgAiCardKnowledge.FISSURE || code == RpgAiCardKnowledge.NOBLEMAN_OF_CROSSOUT) return -4000;
        if (code == RpgAiCardKnowledge.HEAVY_STORM || code == RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON) {
            // Redundant duplicate backrow removal (e.g. 2x MST + Heavy Storm in hand) should be discarded
            // BEFORE throwing away our only 1900 ATK Level 4 beater like Gemini Elf!
            if (remainingCopiesInHand >= 2 || countBackrowRemovalInHand() >= 3) {
                return code == RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON ? 200 : -600;
            }
            return -4000;
        }
        if (code == RpgAiCardKnowledge.BRAIN_CONTROL || code == RpgAiCardKnowledge.CEASEFIRE) return -4000;
        if (code == RpgAiCardKnowledge.TRIBUTE_TO_THE_DOOMED) return -3500;
        if (code == RpgAiCardKnowledge.SEVEN_TOOLS) return -3500;
        if (code == RpgAiCardKnowledge.MAGIC_JAMMER) return -3500;
        if (code == RpgAiCardKnowledge.ROYAL_DECREE) return -3500;
        if (code == RpgAiCardKnowledge.KUNAI_WITH_CHAIN) return -3000;
        if (code == RpgAiCardKnowledge.WABOKU) return -2500;

        // Unplayable Toon monsters (Toon Mermaid / Toon Summoned Skull / Blue-Eyes Toon Dragon)
        // CANNOT be Normal Summoned or Set without Toon World! When Toon World is neither face-up
        // on field nor in hand, discard dead Toon bricks BEFORE throwing away playable Level 4 beaters!
        if (RpgAiCardKnowledge.isToonMonster(code)) {
            boolean hasToonWorldAccess = state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.TOON_WORLD)
                    || state.hasCardInHand(RpgAiCardKnowledge.TOON_WORLD);
            if (!hasToonWorldAccess) {
                return remainingCopiesInHand >= 2 ? 1800 : 1200;
            }
        }

        // Unplayable high-tribute monster with no tributes on field
        int tributes = state.tributesNeededForLevel(state.getCardLevel(code));
        if (tributes > 0 && state.getMonsters(0).size() < tributes) {
            return 1800 - state.getCardBaseAtk(code) / 10;
        }

        // Protect Level 4 beaters (e.g. Gemini Elf 1900, Mechanicalchaser 1850, La Jinn 1800) from being
        // discarded ahead of dead Spells or weaker 1400 utility monsters — scale by ATK/5 so 1900 beaters
        // (-3780) beat 1400 monsters (-2480) and empty-board Dark Hole (-3400) while keeping Exodia/Burn/Fusion
        // Sangan (-4500) strictly protected!
        int atk = state.getCardBaseAtk(code);
        if (tributes == 0 && atk >= state.eraTypicalLowerAtk) {
            if (!hasUsableFreeAttackerOnMyField() && remainingCopiesInHand == 1) {
                return (atk >= state.eraTopLowerAtk ? -3400 : -2200) - atk / 5;
            }
            if (atk >= state.eraTopLowerAtk) {
                return (remainingCopiesInHand >= 2 ? -800 : -2200) - atk / 5;
            }
            return (remainingCopiesInHand >= 2 ? -400 : -1800) - atk / 5;
        }

        // Duplicate cards are easier to discard
        int dupBonus = remainingCopiesInHand >= 2 ? 400 : 0;
        return 1000 + dupBonus - atk / 2;
    }

    private boolean hasUsableFreeAttackerOnMyField() {
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (m != null && m.isFaceUp() && m.code != RpgAiCardKnowledge.DARK_ELF
                    && m.atk >= state.eraTypicalLowerAtk) {
                return true;
            }
        }
        return false;
    }

    private int countBackrowRemovalInHand() {
        int count = 0;
        for (RpgAiDuelState.CardSlot c : state.hand[0]) {
            if (c == null) continue;
            if (c.code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER
                    || c.code == RpgAiCardKnowledge.HEAVY_STORM
                    || c.code == RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON
                    || c.code == RpgAiCardKnowledge.GIANT_TRUNADE
                    || c.code == RpgAiCardKnowledge.DUST_TORNADO) {
                count++;
            }
        }
        return count;
    }

    private boolean hasUsableFusionMaterialsForPoly() {
        int thunderCount = state.countInHand(RpgAiCardKnowledge.THUNDER_DRAGON);
        int fusionSubs = 0;
        int dragonsOrBossMats = 0;
        for (RpgAiDuelState.CardSlot c : state.hand[0]) {
            if (c == null) continue;
            if (RpgAiCardKnowledge.FUSION_SUBS.contains(c.code)) fusionSubs++;
            if (c.code == RpgAiCardKnowledge.BLUE_EYES
                    || c.code == RpgAiCardKnowledge.SUMMONED_SKULL
                    || c.code == 74677422 /* Red-Eyes */
                    || c.code == RpgAiCardKnowledge.DARK_MAGICIAN) {
                dragonsOrBossMats++;
            }
        }
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (m == null) continue;
            if (m.code == RpgAiCardKnowledge.THUNDER_DRAGON) thunderCount++;
            if (RpgAiCardKnowledge.FUSION_SUBS.contains(m.code)) fusionSubs++;
            if (m.code == RpgAiCardKnowledge.BLUE_EYES
                    || m.code == RpgAiCardKnowledge.SUMMONED_SKULL
                    || m.code == 74677422 /* Red-Eyes */
                    || m.code == RpgAiCardKnowledge.DARK_MAGICIAN) {
                dragonsOrBossMats++;
            }
        }
        return thunderCount >= 2
                || (thunderCount >= 1 && fusionSubs >= 1)
                || dragonsOrBossMats >= 2
                || (dragonsOrBossMats >= 1 && fusionSubs >= 1);
    }

    private int scoreDeckSearchTarget(SelectCardItem item, int activeCode, int hint) {
        int code = item.code;
        if (activeCode == RpgAiCardKnowledge.PAINFUL_CHOICE) {
            // Painful Choice picks 5 cards from Deck (1 to hand, 4 to GY)!
            if (isExodiaStyle()) {
                // Classic 2000 OCG Painful Choice + Backup Soldier Exodia: dump limbs + Sangan/Witch/Serpent!
                if (RpgAiCardKnowledge.isExodiaPiece(code) && code != RpgAiCardKnowledge.EXODIA_HEAD) return 100000;
                if (code == RpgAiCardKnowledge.SINISTER_SERPENT) return 95000;
                if (code == RpgAiCardKnowledge.SANGAN || code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST) return 90000;
                if (code == RpgAiCardKnowledge.POT_OF_GREED || code == RpgAiCardKnowledge.GRACEFUL_CHARITY) return 85000;
            }
            if (code == RpgAiCardKnowledge.SINISTER_SERPENT) return 98000;
            if (code == RpgAiCardKnowledge.POT_OF_GREED || code == RpgAiCardKnowledge.RAIGEKI
                    || code == RpgAiCardKnowledge.CHANGE_OF_HEART || code == RpgAiCardKnowledge.MONSTER_REBORN
                    || code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER || code == RpgAiCardKnowledge.DELINQUENT_DUO) {
                return 88000;
            }
            if (code == RpgAiCardKnowledge.JINZO || code == RpgAiCardKnowledge.SUMMONED_SKULL
                    || code == RpgAiCardKnowledge.DARK_MAGICIAN) {
                return 80000; // Either given to hand or dumped to GY for Monster Reborn / Premature / CotH!
            }
            return 10000 + state.getCardBaseAtk(code);
        }
        if (activeCode == RpgAiCardKnowledge.LAST_WILL
                || (hint == 509 && state.lastWillActivatedThisTurn)) {
            // Special Summon directly FACE-UP to field: NEVER waste on Exodia pieces or face-up Flip monsters!
            if (RpgAiCardKnowledge.isExodiaPiece(code)) return -50000;
            if (code == RpgAiCardKnowledge.CYBER_STEIN && state.lp[0] > 5000) return 95000;
            if (code == RpgAiCardKnowledge.CANNON_SOLDIER
                    && (isExodiaStyle() || isBurnStyle())
                    && !hasMonsterOnField(0, RpgAiCardKnowledge.CANNON_SOLDIER)) {
                return 80000;
            }
            if (code == RpgAiCardKnowledge.SANGAN || code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST) return 9000;
            int flipPenalty = RpgAiCardKnowledge.isFlipMonster(code) ? -1500 : 0;
            return 2000 + Math.max(state.getCardBaseAtk(code), state.getCardBaseDef(code) / 2) + flipPenalty;
        }
        // Battle floaters (Giant Rat, Mystic Tomato, Shining Angel, Mother Grizzly, Flying Kamakiri, UFO Turtle)
        // Special Summon in FACE-UP ATTACK POSITION — NEVER summon 0-ATK pure DEF walls (Labyrinth Wall / Millennium Shield) in ATK!
        if (activeCode == RpgAiCardKnowledge.GIANT_RAT
                || activeCode == RpgAiCardKnowledge.MYSTIC_TOMATO
                || activeCode == RpgAiCardKnowledge.SHINING_ANGEL
                || activeCode == RpgAiCardKnowledge.MOTHER_GRIZZLY
                || activeCode == RpgAiCardKnowledge.FLYING_KAMAKIRI
                || activeCode == RpgAiCardKnowledge.UFO_TURTLE) {
            int atk = state.getCardBaseAtk(code);
            int def = state.getCardBaseDef(code);
            if (atk == 0 && def >= 2000) return -50000;
            if (RpgAiCardKnowledge.isExodiaPiece(code)) return -40000;
            if (code == RpgAiCardKnowledge.SANGAN || code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST) return 12000;
            if (code == activeCode) return 10000; // Chain into another floater to wall!
            return 3000 + atk - (RpgAiCardKnowledge.isFlipMonster(code) ? 1000 : 0);
        }
        if (isExodiaStyle()) {
            Set<Integer> owned = state.getUniqueExodiaPiecesInHand();
            if (RpgAiCardKnowledge.isExodiaPiece(code)) {
                // HINTMSG_SPSUMMON (509): never Special Summon an Exodia piece onto the field from Deck!
                if (hint == 509) return -50000;
                return !owned.contains(code) ? 100000 : 10;
            }
            if (code == RpgAiCardKnowledge.SANGAN || code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST) return 5000;
            if (code == RpgAiCardKnowledge.MAGICIAN_OF_FAITH) return 4000;
            if (code == RpgAiCardKnowledge.SKELENGEL) return 3500;
        }
        if (isFusionStyle()) {
            if (code == RpgAiCardKnowledge.CYBER_STEIN && state.lp[0] > 5000) return 95000;
            if (code == RpgAiCardKnowledge.POLYMERIZATION) return 90000;
            if (RpgAiCardKnowledge.FUSION_SUBS.contains(code)) return 5000;
            if (code == RpgAiCardKnowledge.SANGAN || code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST) return 4500;
        }
        if (isBurnStyle()) {
            if (code == RpgAiCardKnowledge.MORPHING_JAR
                    && state.hand[0].size() <= 2 && state.hand[1].size() >= 4) {
                return 85000;
            }
            if (code == RpgAiCardKnowledge.CANNON_SOLDIER
                    && !state.hasCardInHand(RpgAiCardKnowledge.CANNON_SOLDIER)
                    && !hasMonsterOnField(0, RpgAiCardKnowledge.CANNON_SOLDIER)) {
                return 80000;
            }
            if (code == RpgAiCardKnowledge.MAGICIAN_OF_FAITH && state.hasGoodSpellInMyGrave()) {
                return 6500;
            }
            if (code == RpgAiCardKnowledge.SANGAN || code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST) return 6000;
            if (code == RpgAiCardKnowledge.MAGICIAN_OF_FAITH) return 5500;
        }
        if (isDarkVirusStyle()) {
            boolean virusActive = state.myCrushCardVirusOppTurnsLeft > 0
                    || hasActiveUnnegatedMyChain(RpgAiCardKnowledge.CRUSH_CARD_VIRUS);
            boolean hasCcvReady = hasCardInMySzone(RpgAiCardKnowledge.CRUSH_CARD_VIRUS)
                    || state.hasCardInHand(RpgAiCardKnowledge.CRUSH_CARD_VIRUS);
            boolean hasCcvInGrave = false;
            for (RpgAiDuelState.CardSlot g : state.grave[0]) {
                if (g != null && g.code == RpgAiCardKnowledge.CRUSH_CARD_VIRUS) {
                    hasCcvInGrave = true;
                    break;
                }
            }
            if (code == RpgAiCardKnowledge.MASK_OF_DARKNESS
                    && !virusActive && !hasCcvReady && hasCcvInGrave
                    && !state.hasCardInHand(RpgAiCardKnowledge.MASK_OF_DARKNESS)) {
                return 75000;
            }
            if (code == RpgAiCardKnowledge.SANGAN
                    && !virusActive && hasCcvReady
                    && !state.hasDarkVirusTributeOnMyField()
                    && !state.hasCardInHand(RpgAiCardKnowledge.SANGAN)) {
                return 70000;
            }
            if (code == RpgAiCardKnowledge.JINZO) return 68000;
            if (code == RpgAiCardKnowledge.SUMMONED_SKULL) return 65000;
        }
        // General priority: Jinzo, Cyber Jar, Summoned Skull, Magician of Faith (power spell),
        // board-breaking removals when behind, then Sangan/Witch (with anti-loop diminishing returns!)
        boolean behindOnBoard = state.getMonsters(0).isEmpty() && state.getTotalFaceUpAtk(1) >= 1800;
        int bestGySpell = getBestSpellRecoveryScoreInMyGrave();
        boolean hasSearcherInHand = state.hasCardInHand(RpgAiCardKnowledge.SANGAN)
                || state.hasCardInHand(RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST);
        int searchersInGrave = countSearchersInMyGrave();

        if (code == RpgAiCardKnowledge.JINZO) return 6000;
        if (code == RpgAiCardKnowledge.CYBER_JAR) return 5700;
        if (code == RpgAiCardKnowledge.SUMMONED_SKULL) return 5500;
        if (code == RpgAiCardKnowledge.MAGICIAN_OF_FAITH) {
            boolean alreadyHaveMof = state.hasCardInHand(RpgAiCardKnowledge.MAGICIAN_OF_FAITH);
            if (bestGySpell >= 80 && !alreadyHaveMof) return 5450;
            if (state.hasGoodSpellInMyGrave() && !alreadyHaveMof) return 5200;
            if (state.hasGoodSpellInMyGrave()) return 4200;
        }
        if (behindOnBoard) {
            // Behind against 1800+ board pressure: fetch an actual board-breaker/removal instead of looping Sangan/Witch!
            if (code == RpgAiCardKnowledge.PENGUIN_SOLDIER && !state.hasCardInHand(code)) {
                return state.getMonsters(1).size() >= 2 ? 5350 : 5150;
            }
            if (code == RpgAiCardKnowledge.MAN_EATER_BUG && !state.hasCardInHand(code)) return 5250;
            if (code == RpgAiCardKnowledge.BLAST_SPHERE && !state.hasCardInHand(code)) return 5200;
            if (code == RpgAiCardKnowledge.HANE_HANE && !state.hasCardInHand(code)) return 5050;
        }
        if (code == RpgAiCardKnowledge.SANGAN || code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST) {
            // Avoid endless Sangan -> Witch -> Sangan looping when already holding a searcher or bleeding LP behind on board!
            if (behindOnBoard && searchersInGrave >= 2) return 3400;
            if (hasSearcherInHand) return 3600;
            return 4800;
        }
        if (code == RpgAiCardKnowledge.SINISTER_SERPENT) return 4700;
        if (code == RpgAiCardKnowledge.MAN_EATER_BUG || code == RpgAiCardKnowledge.PENGUIN_SOLDIER) return 4500;
        if (code == RpgAiCardKnowledge.BLAST_SPHERE) return 4300;
        return 1000 + state.getCardBaseAtk(code);
    }

    private int scoreGraveTarget(SelectCardItem item, int activeCode) {
        int code = item.code;
        if (activeCode == RpgAiCardKnowledge.BACKUP_SOLDIER) {
            // Backup Soldier recovers Normal <=1500 monsters to hand: Exodia limbs are TOP priority!
            if (RpgAiCardKnowledge.isExodiaPiece(code)) return 100000;
            return 1000 + Math.max(state.getCardBaseAtk(code), state.getCardBaseDef(code));
        }
        if (activeCode == RpgAiCardKnowledge.THE_SHALLOW_GRAVE
                || (activeCode == RpgAiCardKnowledge.SPEAR_CRETIN && isMillStyle())) {
            // Shallow Grave & Mill-deck Spear Cretin revive FACE-DOWN Defense -> Flip monsters (Needle Worm, Jars, Spear Cretin, MoF) shine!
            if (code == RpgAiCardKnowledge.NEEDLE_WORM && isMillStyle()) return 100000;
            if (code == RpgAiCardKnowledge.MORPHING_JAR || code == RpgAiCardKnowledge.CYBER_JAR
                    || code == RpgAiCardKnowledge.MORPHING_JAR_2) {
                if (!isMillStyle() && isUnderMillPressure()) return 200;
                return 90000;
            }
            if (code == RpgAiCardKnowledge.SPEAR_CRETIN && isMillStyle()) return 87000;
            if (code == RpgAiCardKnowledge.MAGICIAN_OF_FAITH || code == RpgAiCardKnowledge.MASK_OF_DARKNESS) return 85000;
            if (code == RpgAiCardKnowledge.SANGAN || code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST) return 80000;
            if (RpgAiCardKnowledge.isFlipMonster(code)) return 75000;
            return 1000 + state.getCardBaseDef(code);
        }
        RpgCard itemCard = state.lookupCard(code);
        boolean isSpellItem = itemCard != null && "spell".equalsIgnoreCase(itemCard.frameType);
        boolean isTrapItem = itemCard != null && "trap".equalsIgnoreCase(itemCard.frameType);
        if (activeCode == RpgAiCardKnowledge.MAGICIAN_OF_FAITH
                || activeCode == RpgAiCardKnowledge.GRAVEROBBER
                || isSpellItem) {
            return scoreSpellRecoveryContextual(code);
        }
        if (activeCode == RpgAiCardKnowledge.MASK_OF_DARKNESS || isTrapItem) {
            return RpgAiCardKnowledge.getTrapRecoveryScore(code, style);
        }
        // Monster Reborn / Premature Burial / Call of the Haunted: always Special Summons FACE-UP!
        if (isExodiaStyle()) {
            if (code == RpgAiCardKnowledge.SANGAN || code == RpgAiCardKnowledge.WITCH_OF_BLACK_FOREST) return 9000;
        }
        if (isFusionStyle() && code == RpgAiCardKnowledge.CYBER_STEIN && state.lp[0] > 5000) {
            return 10000;
        }
        if (code == RpgAiCardKnowledge.JINZO) return 9500;
        int atk = state.getCardBaseAtk(code);
        int def = state.getCardBaseDef(code);
        int ownerBonus = (item.localCtrl == 1) ? 100 : 0; // slightly prefer stealing opponent's boss!
        int flipPenalty = RpgAiCardKnowledge.isFlipMonster(code) ? -1000 : 0;
        int darkElfPenalty = 0;
        if (code == RpgAiCardKnowledge.DARK_ELF) {
            // Dark Elf requires paying 1000 LP to declare an attack!
            if (state.lp[0] <= 1000) {
                darkElfPenalty = -2000; // Literally cannot attack at <= 1000 LP!
            } else if (state.lp[0] <= 3000) {
                int oppBest = state.getStrongestAtk(1);
                boolean neededForThreshold = (oppBest >= 1900 && oppBest < 2000)
                        || (state.getMonsters(1).isEmpty() && state.lp[1] > 1900 && state.lp[1] <= 2000);
                if (!neededForThreshold) {
                    darkElfPenalty = -300; // Prefer free 1900 Gemini Elf over 1000-LP-cost Dark Elf when LP is low
                }
            }
        }
        return Math.max(atk, def / 2) + ownerBonus + flipPenalty + darkElfPenalty;
    }

    private boolean isBattleFlipRemoval(int activeCode) {
        return activeCode == RpgAiCardKnowledge.PENGUIN_SOLDIER
                || activeCode == RpgAiCardKnowledge.MAN_EATER_BUG
                || activeCode == RpgAiCardKnowledge.HANE_HANE;
    }

    /**
     * Returns true if opponent's monster {@code slot} can STILL deal attack damage during the
     * current opponent Battle Phase. Monsters that already declared an attack earlier this turn
     * (or are currently resolving in Damage Step / Flip battle trigger) CANNOT attack again!
     */
    private boolean canOppMonsterStillAttackThisTurn(RpgAiDuelState.CardSlot slot, int activeCode) {
        if (slot == null || !slot.isFaceUp() || !slot.isAttackPos()) return false;
        boolean inDamageOrBattleFlip = state.isDamageStep() || isBattleFlipRemoval(activeCode);
        boolean isCurrentAttacker = (state.lastAttackerLocalCtrl == 1 && slot.sequence == state.lastAttackerSeq);
        if (slot.attackedThisTurn) {
            if (inDamageOrBattleFlip || !isCurrentAttacker) {
                return false;
            }
        } else if (inDamageOrBattleFlip && isCurrentAttacker) {
            return false;
        }
        return true;
    }

    /**
     * Picks {@code want} enemy removal/bounce targets (e.g., Penguin Soldier min=1..2, Man-Eater Bug,
     * Hane-Hane). During opponent's Battle Phase, greedily removes the highest-ATK monsters that can
     * STILL attack this turn whenever remaining unattacked board damage is lethal against our LP,
     * preventing deaths caused by bouncing an already-attacked monster instead of active lethal attackers!
     */
    private List<Integer> pickEnemyRemovalTargets(List<SelectCardItem> oppOnly, int want, int activeCode, int hint) {
        if (state.isMyTurn() || !state.isBattlePhase()) {
            return pickTopN(oppOnly, want, (a, b) -> Integer.compare(
                    scoreEnemyRemovalTarget(b, activeCode, hint), scoreEnemyRemovalTarget(a, activeCode, hint)));
        }

        // Exclude our defender if it is already marked for battle destruction in Damage Step / Flip trigger
        List<RpgAiDuelState.CardSlot> survivingMyMons = new ArrayList<>();
        boolean inDamageOrBattleFlip = state.isDamageStep() || isBattleFlipRemoval(activeCode);
        int doomedDefSeq = -1;
        if (inDamageOrBattleFlip && state.lastDefenderLocalCtrl == 0 && state.lastDefenderSeq >= 0) {
            RpgAiDuelState.CardSlot def = state.getCard(0, RpgAiDuelState.LOC_MZONE, state.lastDefenderSeq);
            RpgAiDuelState.CardSlot atk = (state.lastAttackerLocalCtrl == 1 && state.lastAttackerSeq >= 0)
                    ? state.getCard(1, RpgAiDuelState.LOC_MZONE, state.lastAttackerSeq) : null;
            if (def != null && atk != null) {
                int aAtk = atk.atk > 0 ? atk.atk : state.getCardBaseAtk(atk.code);
                int dStat = def.isAttackPos()
                        ? (def.atk > 0 ? def.atk : state.getCardBaseAtk(def.code))
                        : (def.def > 0 ? def.def : state.getCardBaseDef(def.code));
                if ((def.isAttackPos() && aAtk >= dStat) || (!def.isAttackPos() && aAtk > dStat)) {
                    doomedDefSeq = def.sequence;
                }
            }
        }
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (m != null && m.sequence != doomedDefSeq) {
                survivingMyMons.add(m);
            }
        }

        List<Integer> result = new ArrayList<>();
        List<SelectCardItem> remainingPool = new ArrayList<>(oppOnly);
        Set<Integer> removedSeqs = new HashSet<>();

        for (int step = 0; step < want && !remainingPool.isEmpty(); step++) {
            List<RpgAiDuelState.CardSlot> activeOppAttackers = new ArrayList<>();
            for (RpgAiDuelState.CardSlot m : state.getMonsters(1)) {
                if (m == null || removedSeqs.contains(m.sequence)) continue;
                if (canOppMonsterStillAttackThisTurn(m, activeCode)) {
                    activeOppAttackers.add(m);
                }
            }
            int remainingThreatDmg = estimateOppBoardUnblockedDamage(activeOppAttackers, survivingMyMons);

            SelectCardItem chosen = null;
            if (remainingThreatDmg >= state.lp[0]) {
                // Lethal threat THIS Battle Phase! Prioritize removing the highest-ATK monster that can STILL attack!
                int bestAtk = -1;
                int bestTieScore = Integer.MIN_VALUE;
                for (SelectCardItem it : remainingPool) {
                    if (it.location != RpgAiDuelState.LOC_MZONE) continue;
                    RpgAiDuelState.CardSlot slot = state.getCard(1, it.location, it.sequence);
                    if (!canOppMonsterStillAttackThisTurn(slot, activeCode)) continue;
                    int slotAtk = Math.max(0, slot.atk > 0 ? slot.atk : state.getCardBaseAtk(slot.code));
                    int tieScore = scoreEnemyRemovalTarget(it, activeCode, hint);
                    if (slotAtk > bestAtk || (slotAtk == bestAtk && tieScore > bestTieScore)) {
                        bestAtk = slotAtk;
                        bestTieScore = tieScore;
                        chosen = it;
                    }
                }
            }
            if (chosen == null) {
                int bestScore = Integer.MIN_VALUE;
                for (SelectCardItem it : remainingPool) {
                    int sc = scoreEnemyRemovalTarget(it, activeCode, hint);
                    if (sc > bestScore) {
                        bestScore = sc;
                        chosen = it;
                    }
                }
            }
            if (chosen == null) break;
            result.add(chosen.index);
            remainingPool.remove(chosen);
            if (chosen.location == RpgAiDuelState.LOC_MZONE) {
                removedSeqs.add(chosen.sequence);
            }
        }
        return result;
    }

    private int scoreEnemyRemovalTarget(SelectCardItem item, int activeCode, int hint) {
        if (item.localCtrl == 0) {
            // Avoid targeting our own cards! If forced, pick weakest own card
            return -50000 - getCardCombatValue(item);
        }
        if (activeCode == RpgAiCardKnowledge.CHANGE_OF_HEART
                || activeCode == RpgAiCardKnowledge.SNATCH_STEAL
                || activeCode == RpgAiCardKnowledge.BRAIN_CONTROL) {
            return scoreChangeOfHeartTarget(item);
        }
        if (activeCode == RpgAiCardKnowledge.STOP_DEFENSE) {
            return scoreStopDefenseTarget(item);
        }
        RpgAiDuelState.CardSlot slot = state.getCard(1, item.location, item.sequence);
        boolean flipEra = state.currentTimelineDate.compareTo("1999-05-27") >= 0;
        boolean isBounce = activeCode == RpgAiCardKnowledge.PENGUIN_SOLDIER
                || activeCode == RpgAiCardKnowledge.HANE_HANE
                || hint == 505;
        if (slot != null && slot.isFaceUp()) {
            if (item.location == RpgAiDuelState.LOC_SZONE) {
                int sc = slot.code != 0 ? slot.code : item.code;
                if (sc == RpgAiCardKnowledge.TORNADO_WALL) return 22500;
                if (sc == RpgAiCardKnowledge.UMI && state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.TORNADO_WALL)) {
                    return 22000; // Destroying Umi automatically self-destructs Tornado Wall too!
                }
                if (sc == RpgAiCardKnowledge.IMPERIAL_ORDER) return 21000;
                if (sc == RpgAiCardKnowledge.SNATCH_STEAL) return 20500;
                if (sc == RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT
                        || sc == RpgAiCardKnowledge.NIGHTMARES_STEELCAGE) return 20000;
                if (sc == RpgAiCardKnowledge.GRAVITY_BIND
                        || sc == RpgAiCardKnowledge.MESSENGER_OF_PEACE
                        || sc == RpgAiCardKnowledge.ROYAL_DECREE) return 19500;
                if (sc == RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT) {
                    return (state.deckCount[0] <= 15 || countOpponentGravekeepersServant() >= 2) ? 19500 : 16500;
                }
                if (sc == RpgAiCardKnowledge.MIRROR_WALL
                        || sc == RpgAiCardKnowledge.CALL_OF_THE_HAUNTED
                        || sc == RpgAiCardKnowledge.PREMATURE_BURIAL
                        || sc == RpgAiCardKnowledge.TOON_WORLD
                        || sc == RpgAiCardKnowledge.SHADOW_SPELL
                        || sc == RpgAiCardKnowledge.SPELLBINDING_CIRCLE) return 18000;
                if (RpgAiCardKnowledge.isEquipSpell(sc)) return 14000;
                return 11000; // Any other face-up continuous/field Spell/Trap
            }
            int atk = Math.max(0, slot.atk > 0 ? slot.atk : state.getCardBaseAtk(slot.code));
            int def = Math.max(0, slot.def > 0 ? slot.def : state.getCardBaseDef(slot.code));
            int threat = Math.max(atk, def);
            int myBest = state.getStrongestAtk(0);
            RpgCard rc = state.lookupCard(slot.code);
            if (isBounce) {
                // NEVER bounce opponent's already-flipped spent Mill monsters (Needle Worm / Morphing Jar /
                // Cyber Jar / Spear Cretin) back to their hand for free re-Sets!
                if (slot.code == RpgAiCardKnowledge.NEEDLE_WORM
                        || slot.code == RpgAiCardKnowledge.MORPHING_JAR
                        || slot.code == RpgAiCardKnowledge.CYBER_JAR
                        || slot.code == RpgAiCardKnowledge.MORPHING_JAR_2
                        || slot.code == RpgAiCardKnowledge.SPEAR_CRETIN) {
                    return 500 + threat;
                }
                // Bouncing a Fusion monster sends it back to Extra Deck (permanent removal!)
                if ((slot.type & 0x40) != 0 || (rc != null && rc.isExtraDeckCard())) {
                    threat += 4000;
                } else if (slot.level >= 5 || (rc != null && rc.level >= 5)) {
                    threat += 1200;
                }
            }
            if (!state.isMyTurn() && state.isBattlePhase()) {
                if (canOppMonsterStillAttackThisTurn(slot, activeCode)) {
                    threat += Math.min(atk, 1500);
                } else if (slot.attackedThisTurn) {
                    threat -= 400;
                }
            }
            if (slot.code == RpgAiCardKnowledge.JINZO) threat += 600;
            if (isBattleBanishRetaliation(slot.code)) threat += 400;
            if (!isBounce && slot.code == RpgAiCardKnowledge.SPEAR_CRETIN
                    && shouldAvoidKillingFaceUpSpearCretin(slot, 0)) {
                return 1000 + threat; // Strongly prefer targeting other monsters over triggering Spear Cretin's GY revive!
            }
            if (threat >= state.eraTypicalLowerAtk || (myBest > 0 && threat >= myBest)) {
                return 10000 + threat;
            }
            return 5000 + threat;
        }
        return flipEra ? 9500 : 8000; // face-down opponent card (potential Flip monster or 2000+ DEF wall)
    }

    /**
     * Dedicated target priority for Stop Defense: strongly prefer face-up DEF walls whose DEF
     * blocks our attacker but whose ATK we cleanly destroy (maximizing battle damage!), followed
     * by unknown face-down DEF monsters. Never switch a face-up monster whose ATK beats our attacker!
     */
    private int scoreStopDefenseTarget(SelectCardItem item) {
        RpgAiDuelState.CardSlot slot = state.getCard(1, item.location, item.sequence);
        int myBest = state.getStrongestAtk(0);
        if (slot == null || slot.isFaceDown()) {
            return 10000;
        }
        if (slot.def >= myBest && myBest > slot.atk) {
            return 15000 + (myBest - slot.atk) + slot.def / 2;
        }
        if (myBest > slot.atk) {
            return 7000 + (myBest - slot.atk);
        }
        return 1000 - slot.atk;
    }

    /**
     * Dedicated target priority for Change of Heart / Brain Control:
     * <ol>
     *   <li>Face-up boss/beater monsters we can't beat or that deal huge damage (14000+).</li>
     *   <li>Face-down Defense monsters (13000 in Flip era): stealing them hijacks Flip effects
     *       (Magician of Faith, Skelengel, Man-Eater Bug), avoids crashing into walls/bugs, and
     *       lets AI self-destruct stolen Man-Eater Bug in M2!</li>
     *   <li>Face-up high-DEF walls blocking our attackers (12500 + def).</li>
     *   <li>Weak already-flipped face-up utility bodies (e.g. 300/400 Magician of Faith in DEF):
     *       lowest priority (3000-4500), NEVER preferred over a face-down monster or real attacker!</li>
     * </ol>
     */
    private int scoreChangeOfHeartTarget(SelectCardItem item) {
        RpgAiDuelState.CardSlot slot = state.getCard(1, item.location, item.sequence);
        boolean flipEra = state.currentTimelineDate.compareTo("1999-05-27") >= 0;
        boolean hasSacrificeOutlet = hasFaceUpMonsterOnField(0, RpgAiCardKnowledge.CANNON_SOLDIER)
                || hasFaceUpMonsterOnField(0, RpgAiCardKnowledge.CATAPULT_TURTLE)
                || hasTributeMonsterInMyHand();
        int oppMonCount = state.getMonsters(1).size();
        int myBest = Math.max(state.getStrongestAtk(0), state.getBestPlayableHandMonsterAtk());
        return scoreChangeOfHeartCandidate(slot, oppMonCount, hasSacrificeOutlet, myBest, flipEra);
    }

    private int scoreChangeOfHeartCandidate(RpgAiDuelState.CardSlot slot,
                                            int oppMonCount,
                                            boolean hasSacrificeOutlet,
                                            int myBest,
                                            boolean flipEra) {
        if (slot == null || slot.isFaceDown()) {
            // When opponent has 2+ monsters and we have no tribute/cannon outlet, stealing an unflipped
            // face-down rarely accomplishes anything unless we can beat the rest — prefer face-up attackers!
            if (oppMonCount >= 2 && !hasSacrificeOutlet) {
                return 6000;
            }
            return flipEra ? 13000 : 11000;
        }
        if (slot.isAttackPos()) {
            if (slot.atk >= state.eraTypicalLowerAtk && slot.atk >= myBest) {
                return 14000 + slot.atk * 2;
            }
            if (slot.atk >= state.eraTypicalLowerAtk) {
                return 11500 + slot.atk * 2;
            }
            if (oppMonCount >= 2 && !hasSacrificeOutlet && slot.atk >= 1000) {
                return 7000 + slot.atk * 2;
            }
            return 4000 + slot.atk;
        }
        // Face-up Defense Position (remember a stolen face-up DEF monster can switch to ATK in M1!)
        if (slot.def >= myBest && slot.def >= state.eraTypicalLowerAtk) {
            return 12500 + slot.def;
        }
        if (slot.atk >= state.eraTypicalLowerAtk) {
            return 10500 + slot.atk * 2;
        }
        if (oppMonCount >= 2 && !hasSacrificeOutlet && slot.atk >= 1000) {
            return 7000 + slot.atk * 2;
        }
        return 3000 + slot.atk + slot.def / 2;
    }

    private boolean hasTributeMonsterInMyHand() {
        for (RpgAiDuelState.CardSlot c : state.hand[0]) {
            if (c != null && state.tributesNeededForLevel(state.getCardLevel(c.code)) > 0) {
                return true;
            }
        }
        return false;
    }

    /** Higher score = MORE willing to sacrifice/tribute. */
    private int scoreTributeSacrificePriority(SelectCardItem item, int activeCode) {
        RpgAiDuelState.CardSlot slot = state.getCard(item.localCtrl, item.location, item.sequence);
        int atk = (slot != null && (slot.atk > 0 || slot.statsQueried))
                ? slot.atk
                : state.getCardBaseAtk(item.code);

        // When firing Cannon Soldier, NEVER tribute Cannon Soldier itself while any other monster
        // remains on field — otherwise a multi-shot lethal chain self-aborts on shot #1!
        if (activeCode == RpgAiCardKnowledge.CANNON_SOLDIER
                && item.code == RpgAiCardKnowledge.CANNON_SOLDIER) {
            return -50000;
        }
        // When firing Catapult Turtle (deals half tributed monster's ATK), save Catapult Turtle itself
        // for last and prefer tributing the highest-ATK other monster (stolen monsters first)!
        if (activeCode == RpgAiCardKnowledge.CATAPULT_TURTLE) {
            if (item.code == RpgAiCardKnowledge.CATAPULT_TURTLE) {
                return -50000;
            }
            if (slot != null && slot.isStolenFromOpponent()) {
                return 100000 + Math.max(0, atk) * 2;
            }
            return 20000 + Math.max(0, atk) * 2;
        }

        // Always tribute / self-destroy temporarily stolen opponent monsters (Change of Heart / Brain Control) first!
        if (slot != null && slot.isStolenFromOpponent()) return 100000 + Math.max(0, atk);
        // Sangan / Witch trigger search when sent from field to GY!
        if (RpgAiCardKnowledge.isSearcherMonster(item.code)) return 80000;
        // Already-flipped Magician of Faith / Man-Eater Bug / weak monsters
        return 10000 - atk;
    }

    // =========================================================================
    // MSG_SELECT_TRIBUTE
    // =========================================================================

    public byte[] chooseSelectTribute(ByteBuffer data) {
        if (data.remaining() < 5) return intBytes(0);
        data.get(); // player
        boolean cancelable = (data.get() & 0xFF) != 0;
        int min = data.get() & 0xFF;
        int max = data.get() & 0xFF;
        int count = data.get() & 0xFF;

        List<SelectCardItem> items = new ArrayList<>();
        for (int i = 0; i < count && data.remaining() >= 8; i++) {
            int rawCode = data.getInt();
            int ctrl = data.get() & 0xFF;
            int loc = data.get() & 0xFF;
            int seq = data.get() & 0xFF;
            int tribVal = data.get() & 0xFF;
            int localCtrl = state.localPlayer(ctrl & 1);
            int code = rawCode;
            if (code == 0) {
                RpgAiDuelState.CardSlot s = state.getCard(localCtrl, loc, seq);
                if (s != null) code = s.code;
            }
            items.add(new SelectCardItem(code, ctrl, localCtrl, loc, seq, 0, i, tribVal));
        }
        if (items.isEmpty()) return intBytes(cancelable ? -1 : 0);

        int pendingCode = getPendingActivatingCode();
        int activeCode = pendingCode != 0 ? pendingCode : state.lastActivatingCode;
        List<SelectCardItem> sorted = new ArrayList<>(items);
        Collections.sort(sorted, (a, b) -> Integer.compare(
                scoreTributeSacrificePriority(b, activeCode), scoreTributeSacrificePriority(a, activeCode)));

        List<Integer> chosen = new ArrayList<>();
        int sum = 0;
        for (SelectCardItem it : sorted) {
            chosen.add(it.index);
            sum += Math.max(1, it.opParam & 0xFF);
            if (sum >= min && chosen.size() >= min) break;
            if (chosen.size() >= max && max > 0) break;
        }
        byte[] resp = new byte[1 + chosen.size()];
        resp[0] = (byte) chosen.size();
        for (int i = 0; i < chosen.size(); i++) {
            resp[1 + i] = (byte) chosen.get(i).intValue();
        }
        return resp;
    }

    // =========================================================================
    // MSG_SELECT_POSITION
    // =========================================================================

    public int choosePosition(ByteBuffer data) {
        if (data.remaining() < 6) return RpgAiDuelState.POS_FACEUP_ATTACK;
        data.get(); // player
        int code = data.getInt();
        int positions = data.get() & 0x0F;

        // If only 1 option is legal, return it immediately
        if (Integer.bitCount(positions) == 1) return positions;

        int atk = state.getCardBaseAtk(code);
        int def = state.getCardBaseDef(code);
        int oppStrongest = state.getStrongestThreatValue(1);
        int oppStrongestFaceUpAtk = state.getStrongestAtk(1);
        int myStrongestOnField = state.getStrongestAtk(0);
        int effectiveAtk = atk + getBestHandEquipBonusFor(code);
        boolean canBattleNow = state.isMyTurn() && !state.isMain2() && state.turnCount > 1
                && !state.oppWabokuActivatedThisTurn
                && !state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT);
        boolean suppressedByFaceUp = oppStrongestFaceUpAtk > effectiveAtk
                && (!state.isMyTurn()
                || isSuppressedByFaceUpAttacker(effectiveAtk, oppStrongestFaceUpAtk, myStrongestOnField, canBattleNow));

        boolean immediateLethal = canBattleNow
                && (canMonsterAttackScoreImmediateLethal(code, atk, false, true)
                || (effectiveAtk > atk && canMonsterAttackScoreImmediateLethal(code, effectiveAtk, false, true)));
        if (immediateLethal && (positions & RpgAiDuelState.POS_FACEUP_ATTACK) != 0) {
            return RpgAiDuelState.POS_FACEUP_ATTACK;
        }
        boolean isHighAtkBeater = atk >= state.eraTopLowerAtk && atk >= oppStrongest
                && state.isMyTurn() && !state.isMain2() && state.turnCount > 1;
        boolean preferDefense = RpgAiCardKnowledge.isFlipMonster(code)
                || RpgAiCardKnowledge.isExodiaPiece(code)
                || suppressedByFaceUp
                || (!isHighAtkBeater && def > atk && (def >= state.eraWallDefThreshold || isExodiaStyle() || isBurnStyle() || oppStrongest > atk))
                || (RpgAiCardKnowledge.isSearcherMonster(code) && oppStrongest > atk);

        if (preferDefense) {
            if ((positions & RpgAiDuelState.POS_FACEDOWN_DEFENSE) != 0) return RpgAiDuelState.POS_FACEDOWN_DEFENSE;
            if ((positions & RpgAiDuelState.POS_FACEUP_DEFENSE) != 0) return RpgAiDuelState.POS_FACEUP_DEFENSE;
        }
        if ((positions & RpgAiDuelState.POS_FACEUP_ATTACK) != 0) return RpgAiDuelState.POS_FACEUP_ATTACK;
        if ((positions & RpgAiDuelState.POS_FACEUP_DEFENSE) != 0) return RpgAiDuelState.POS_FACEUP_DEFENSE;
        if ((positions & RpgAiDuelState.POS_FACEDOWN_DEFENSE) != 0) return RpgAiDuelState.POS_FACEDOWN_DEFENSE;
        return RpgAiDuelState.POS_FACEDOWN_ATTACK;
    }

    // =========================================================================
    // MSG_SELECT_PLACE / MSG_SELECT_DISFIELD
    // =========================================================================

    public byte[] choosePlace(ByteBuffer data) {
        if (data.remaining() < 6) return new byte[]{(byte) state.protoPlayer(0), RpgAiDuelState.LOC_MZONE, 2};
        int player = data.get() & 0xFF;
        int count = Math.max(1, data.get() & 0xFF);
        int rawMask = data.getInt();
        int available = ~rawMask;

        // Preferred center-outward zone order (2, 1, 3, 0, 4, 5, 6)
        int[] mOrder = new int[]{2, 1, 3, 0, 4, 5, 6};
        int[] sOrder = new int[]{2, 1, 3, 0, 4, 5, 6, 7};

        int selfProto = player & 1;
        int otherProto = 1 - selfProto;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int picked = 0;

        // Own MZone (bits 0..6)
        for (int seq : mOrder) {
            if (picked >= count) break;
            if ((available & (1 << seq)) != 0) {
                out.write(selfProto);
                out.write(RpgAiDuelState.LOC_MZONE);
                out.write(seq);
                picked++;
            }
        }
        // Own SZone (bits 8..15)
        for (int seq : sOrder) {
            if (picked >= count) break;
            if ((available & (1 << (8 + seq))) != 0) {
                out.write(selfProto);
                out.write(RpgAiDuelState.LOC_SZONE);
                out.write(seq);
                picked++;
            }
        }
        // Opponent MZone (bits 16..22)
        for (int seq : mOrder) {
            if (picked >= count) break;
            if ((available & (1 << (16 + seq))) != 0) {
                out.write(otherProto);
                out.write(RpgAiDuelState.LOC_MZONE);
                out.write(seq);
                picked++;
            }
        }
        // Opponent SZone (bits 24..31)
        for (int seq : sOrder) {
            if (picked >= count) break;
            if ((available & (1 << (24 + seq))) != 0) {
                out.write(otherProto);
                out.write(RpgAiDuelState.LOC_SZONE);
                out.write(seq);
                picked++;
            }
        }
        if (picked == 0) {
            return new byte[]{(byte) selfProto, 0, 0};
        }
        return out.toByteArray();
    }

    // =========================================================================
    // Remaining MSG_SELECT_* & MSG_ANNOUNCE_* (complete deadlock-free coverage)
    // =========================================================================

    public int chooseOption(ByteBuffer data) {
        if (data != null && data.remaining() >= 6) {
            data.get(); // player
            int count = data.get() & 0xFF;
            if (count == 3 && data.remaining() >= 12) {
                int desc0 = data.getInt();
                if ((desc0 >>> 4) == RpgAiCardKnowledge.KUNAI_WITH_CHAIN) {
                    return 2; // Both change attacker to DEF AND equip +500 ATK to our face-up monster!
                }
            }
        }
        return 0;
    }

    public byte[] chooseSelectSum(ByteBuffer data) {
        if (data.remaining() < 9) return intBytes(0);
        int selectMode = data.get() & 0xFF;
        data.get(); // player
        int sumVal = data.getInt();
        int min = data.get() & 0xFF;
        int max = data.get() & 0xFF;
        int mustCount = data.get() & 0xFF;
        int mustSum = 0;
        for (int i = 0; i < mustCount && data.remaining() >= 11; i++) {
            data.getInt(); data.get(); data.get(); data.get();
            mustSum += (data.getInt() & 0xFFFF);
        }
        int count = data.remaining() >= 1 ? (data.get() & 0xFF) : 0;
        int[] vals = new int[count];
        for (int i = 0; i < count && data.remaining() >= 11; i++) {
            data.getInt(); data.get(); data.get(); data.get();
            vals[i] = Math.max(1, data.getInt() & 0xFFFF);
        }
        List<Integer> picked = new ArrayList<>();
        int target = Math.max(0, sumVal - mustSum);
        findSumCombination(vals, 0, target, selectMode, min, max == 0 ? count : max, picked);
        byte[] resp = new byte[1 + mustCount + picked.size()];
        resp[0] = (byte) (mustCount + picked.size());
        for (int i = 0; i < mustCount; i++) resp[1 + i] = 0;
        for (int i = 0; i < picked.size(); i++) resp[1 + mustCount + i] = (byte) picked.get(i).intValue();
        return resp;
    }

    private boolean findSumCombination(int[] vals, int idx, int rem, int mode, int min, int max, List<Integer> cur) {
        if (cur.size() >= min && ((mode == 0 && rem <= 0) || (mode != 0 && rem == 0))) {
            return true;
        }
        if (idx >= vals.length || cur.size() >= max) return false;
        cur.add(idx);
        if (findSumCombination(vals, idx + 1, rem - vals[idx], mode, min, max, cur)) return true;
        cur.remove(cur.size() - 1);
        return findSumCombination(vals, idx + 1, rem, mode, min, max, cur);
    }

    public byte[] chooseUnselectCard(ByteBuffer data) {
        if (data.remaining() < 6) return intBytes(-1);
        data.get(); // player
        boolean finishable = (data.get() & 0xFF) != 0;
        boolean cancelable = (data.get() & 0xFF) != 0;
        data.get(); // min
        data.get(); // max
        int count1 = data.get() & 0xFF;
        if (finishable) return intBytes(-1);
        if (count1 > 0) return new byte[]{1, 0};
        return intBytes(cancelable ? -1 : 0);
    }

    public byte[] chooseSortCard(ByteBuffer data) {
        if (data.remaining() < 2) return new byte[0];
        data.get(); // player
        int count = data.get() & 0xFF;
        byte[] resp = new byte[count];
        for (int i = 0; i < count; i++) resp[i] = (byte) i;
        return resp;
    }

    public byte[] chooseCounter(ByteBuffer data) {
        if (data.remaining() < 6) return new byte[0];
        data.get(); // player
        data.getShort(); // type
        int need = data.getShort() & 0xFFFF;
        int count = data.get() & 0xFF;
        ByteBuffer resp = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < count && data.remaining() >= 9; i++) {
            data.getInt(); data.get(); data.get(); data.get();
            int avail = data.getShort() & 0xFFFF;
            int take = Math.min(need, avail);
            need -= take;
            resp.putShort((short) take);
        }
        return resp.array();
    }

    public int chooseAnnounceBitmask(ByteBuffer data) {
        if (data.remaining() < 6) return 1;
        data.get(); // player
        int count = Math.max(1, data.get() & 0xFF);
        int avail = data.getInt();
        int chosen = 0;
        int picked = 0;
        for (int b = 0; b < 32 && picked < count; b++) {
            if ((avail & (1 << b)) != 0) {
                chosen |= (1 << b);
                picked++;
            }
        }
        return chosen != 0 ? chosen : 1;
    }

    public int chooseAnnounceNumber(ByteBuffer data) {
        return 0;
    }

    public int chooseAnnounceCard(ByteBuffer data) {
        return RpgAiCardKnowledge.POT_OF_GREED;
    }

    // =========================================================================
    // Helper Utilities
    // =========================================================================

    public void clearPendingActivation() {
        setPendingActivatingCode(0);
    }

    /**
     * Context-aware Spell recovery scoring for Magician of Faith / Graverobber / GY Spell checks.
     * Prevents recovering dead hand-rip cards (e.g. Delinquent Duo vs 0-1 opp hand or duplicate in hand),
     * unplayable Snatch Steal vs 0 face-up opp monsters, or dead backrow wipes over live power Spells
     * such as Monster Reborn / Pot of Greed / Raigeki.
     */
    private int scoreSpellRecoveryContextual(int code) {
        if (code == RpgAiCardKnowledge.POLYMERIZATION && !hasUsableFusionMaterialsForPoly()) {
            return 10; // Dead Polymerization with zero fusion materials
        }
        boolean oppTornadoWall = hasOpponentActiveTornadoWall();
        if (oppTornadoWall && isBackrowRemovalSpell(code)) {
            // Breaking Tornado Wall / Umi is the #1 win condition while battle damage is locked to 0!
            if (code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER) return 140;
            if (code == RpgAiCardKnowledge.HEAVY_STORM) return 135;
            if (code == RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON) return 130;
            if (code == RpgAiCardKnowledge.DE_SPELL || code == RpgAiCardKnowledge.BURNING_LAND
                    || code == RpgAiCardKnowledge.SPELL_SHATTERING_ARROW) return 128;
            return 125; // Giant Trunade
        }

        int score = RpgAiCardKnowledge.getSpellRecoveryScore(code, style, state.lp[1]);
        int oppHand = state.hand[1].size();

        // Mill Mirror & Anti-Mill Spell recovery restraint:
        // In a Mill Mirror, recovering Pot of Greed / Graceful Charity / Upstart Goblin accelerates our own deck-out,
        // and Swords of Revealing Light flips opponent's face-down Needle Worm / Jars for free!
        // Instead prefer The Shallow Grave / Card Destruction / Raigeki / Dark Hole / MST / Feather Duster.
        if (isMillStyle() && isUnderMillPressure()) {
            if (code == RpgAiCardKnowledge.POT_OF_GREED
                    || code == RpgAiCardKnowledge.GRACEFUL_CHARITY
                    || code == RpgAiCardKnowledge.UPSTART_GOBLIN) {
                return 5;
            }
            if (code == RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT) {
                return 10;
            }
            if (code == RpgAiCardKnowledge.THE_SHALLOW_GRAVE) {
                score = Math.max(score, 118);
            }
            if (code == RpgAiCardKnowledge.CARD_DESTRUCTION && state.hand[1].size() >= 3
                    && state.deckCount[0] > state.hand[0].size() + 3) {
                score = Math.max(score, 120);
            }
        } else if (!isMillStyle() && isUnderMillPressure()) {
            // Non-Mill AI facing Mill: avoid recovering draw spells once deck is getting low,
            // and heavily prioritize backrow wipes against Messenger of Peace / Swords / Gravekeeper's Servant!
            if (state.deckCount[0] <= 22
                    && (code == RpgAiCardKnowledge.POT_OF_GREED
                    || code == RpgAiCardKnowledge.GRACEFUL_CHARITY
                    || code == RpgAiCardKnowledge.UPSTART_GOBLIN)) {
                return 10;
            }
            boolean oppHasMillLock = state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.MESSENGER_OF_PEACE)
                    || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)
                    || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.GRAVEKEEPERS_SERVANT);
            if (oppHasMillLock && isBackrowRemovalSpell(code)) {
                score = Math.max(score, 125);
            }
        }

        // Hand-rip Spells: heavily penalize when opponent has 0 cards (dead!), 1 card (poor Duo value),
        // when we already hold a copy in hand, or when paying 1000 LP is unsafe.
        if (code == RpgAiCardKnowledge.DELINQUENT_DUO
                || code == RpgAiCardKnowledge.CONFISCATION
                || code == RpgAiCardKnowledge.FORCEFUL_SENTRY) {
            int lpCost = (code == RpgAiCardKnowledge.DELINQUENT_DUO || code == RpgAiCardKnowledge.CONFISCATION) ? 1000 : 0;
            if (oppHand == 0) {
                return state.hasCardInHand(code) ? 5 : 15;
            }
            if (lpCost > 0 && state.lp[0] <= lpCost + 800) {
                return 15;
            }
            if (code == RpgAiCardKnowledge.DELINQUENT_DUO && oppHand == 1) {
                score = Math.min(score, 35);
            }
            if (state.hasCardInHand(code) && oppHand <= 2) {
                score -= 45;
            }
            return Math.max(5, score);
        }

        // Revival Spells: verify there is actually a revivable monster and boost when board is empty/weak!
        if (code == RpgAiCardKnowledge.MONSTER_REBORN || code == RpgAiCardKnowledge.PREMATURE_BURIAL) {
            if (code == RpgAiCardKnowledge.PREMATURE_BURIAL && state.lp[0] <= 1200) {
                return 15;
            }
            int bestReviveAtk = (code == RpgAiCardKnowledge.MONSTER_REBORN)
                    ? state.getBestGraveMonsterAtk()
                    : getBestMyGraveMonsterAtk();
            if (bestReviveAtk <= 0) {
                return 20;
            }
            if (state.getStrongestAtk(0) < state.eraTypicalLowerAtk && bestReviveAtk >= state.eraTypicalLowerAtk) {
                score += 6;
            }
            return score;
        }

        // Snatch Steal requires a face-up opponent monster and is weak under Tornado Wall
        if (code == RpgAiCardKnowledge.SNATCH_STEAL) {
            boolean oppHasFaceUp = state.getStrongestAtk(1) > 0 || state.getStrongestFaceUpDef(1) > 0;
            if (!oppHasFaceUp) {
                score -= 20;
            }
            if (oppTornadoWall) {
                score -= 30;
            }
            return Math.max(10, score);
        }

        // Backrow removal: penalize when opponent has 0 Spell/Traps, boost when facing 2+ backrow
        if (code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER
                || code == RpgAiCardKnowledge.HEAVY_STORM
                || code == RpgAiCardKnowledge.MYSTICAL_SPACE_TYPHOON) {
            int oppBackrow = state.getSpellTraps(1).size();
            if (oppBackrow == 0) {
                score -= 25;
            } else if (oppBackrow >= 2
                    && (code != RpgAiCardKnowledge.HEAVY_STORM || oppBackrow > state.getSpellTraps(0).size())) {
                score += 10;
            }
            return Math.max(10, score);
        }

        // Avoid redundant 2nd board wipe over live Monster Reborn / Pot of Greed
        if ((code == RpgAiCardKnowledge.RAIGEKI || code == RpgAiCardKnowledge.DARK_HOLE)
                && state.hasCardInHand(code)) {
            score -= 15;
        }
        return score;
    }

    private int getBestSpellRecoveryScoreInMyGrave() {
        int best = 0;
        for (RpgAiDuelState.CardSlot c : state.grave[0]) {
            if (c == null) continue;
            RpgCard rc = state.lookupCard(c.code);
            boolean isSpell = c.isSpell() || (rc != null && "spell".equalsIgnoreCase(rc.frameType));
            if (!isSpell) continue;
            int sc = scoreSpellRecoveryContextual(c.code);
            if (sc > best) best = sc;
        }
        return best;
    }

    private int countSearchersInMyGrave() {
        int count = 0;
        for (RpgAiDuelState.CardSlot c : state.grave[0]) {
            if (c != null && RpgAiCardKnowledge.isSearcherMonster(c.code)) {
                count++;
            }
        }
        return count;
    }

    /**
     * Returns true when paying {@code lpCost} on a non-board-affecting Spell (Confiscation /
     * Delinquent Duo) drops us from SURVIVABLE into IMMEDIATE ON-BOARD LETHAL from opponent's
     * existing face-up Attack-Position monsters (even after accounting for any blocker we can
     * deploy or removal/steal spell we can activate this turn).
     */
    private boolean isLpCostSelfLethalInMain(IdleCmdPrompt p, int lpCost) {
        if (state.hasFaceUpCardOnField(0, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)
                || hasSetTrapInSzone(RpgAiCardKnowledge.WABOKU)
                || hasSetTrapInSzone(RpgAiCardKnowledge.MIRROR_FORCE)) {
            return false;
        }
        // If we hold an activatable board-wipe, removal, steal, or revival spell this turn,
        // we can neutralize opponent's on-board threat before passing.
        if (findActivatable(p, RpgAiCardKnowledge.RAIGEKI) != null
                || findActivatable(p, RpgAiCardKnowledge.DARK_HOLE) != null
                || findActivatable(p, RpgAiCardKnowledge.CHANGE_OF_HEART) != null
                || findActivatable(p, RpgAiCardKnowledge.SNATCH_STEAL) != null
                || findActivatable(p, RpgAiCardKnowledge.FISSURE) != null
                || findActivatable(p, RpgAiCardKnowledge.TRIBUTE_TO_THE_DOOMED) != null
                || findActivatable(p, RpgAiCardKnowledge.MONSTER_REBORN) != null
                || findActivatable(p, RpgAiCardKnowledge.PREMATURE_BURIAL) != null
                || findActivatable(p, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT) != null) {
            return false;
        }
        List<RpgAiDuelState.CardSlot> projectedMyMons = new ArrayList<>(state.getMonsters(0));
        // If we can deploy a monster this turn (Normal Summon / Set / Special Summon), account for 1 blocker!
        if (!p.summonable.isEmpty() || !p.msetable.isEmpty() || !p.spSummonable.isEmpty()) {
            int bestDef = 0;
            for (CmdEntry e : p.msetable) {
                bestDef = Math.max(bestDef, state.getCardBaseDef(e.code));
            }
            for (CmdEntry e : p.summonable) {
                bestDef = Math.max(bestDef, state.getCardBaseDef(e.code));
            }
            for (CmdEntry e : p.spSummonable) {
                bestDef = Math.max(bestDef, state.getCardBaseDef(e.code));
            }
            RpgAiDuelState.CardSlot virtualBlocker = new RpgAiDuelState.CardSlot();
            virtualBlocker.position = RpgAiDuelState.POS_FACEDOWN_DEFENSE;
            virtualBlocker.def = bestDef;
            virtualBlocker.statsQueried = true;
            projectedMyMons.add(virtualBlocker);
        }
        int oppDmg = estimateOppBoardUnblockedDamage(state.getMonsters(1), projectedMyMons);
        return oppDmg > 0 && state.lp[0] > oppDmg && (state.lp[0] - lpCost) <= oppDmg;
    }

    private int activateIdle(CmdEntry e) {
        setPendingActivatingCode(e.code);
        return (e.index << 16) + 5;
    }

    private int reposIdle(CmdEntry e) {
        setPendingActivatingCode(e.code);
        return (e.index << 16) + 2;
    }

    private CmdEntry findActivatable(IdleCmdPrompt p, int code) {
        for (CmdEntry e : p.activatable) {
            if (e.code == code) return e;
        }
        return null;
    }

    private CmdEntry pickHighestAtkEntry(List<CmdEntry> list) {
        CmdEntry best = null;
        int bestAtk = -1;
        for (CmdEntry e : list) {
            int atk = state.getCardBaseAtk(e.code);
            if (atk > bestAtk) {
                bestAtk = atk;
                best = e;
            }
        }
        return best;
    }

    private int getBestPlayableSummonAtk(IdleCmdPrompt p) {
        int best = 0;
        for (CmdEntry e : p.summonable) {
            if (RpgAiCardKnowledge.isFlipMonster(e.code)
                    || RpgAiCardKnowledge.isExodiaPiece(e.code)
                    || e.code == RpgAiCardKnowledge.TIME_WIZARD) {
                continue;
            }
            if (RpgAiCardKnowledge.isSearcherMonster(e.code)
                    && (isExodiaStyle() || isDarkVirusStyle() || isMillStyle())) {
                continue;
            }
            int atk = state.getCardBaseAtk(e.code);
            int def = state.getCardBaseDef(e.code);
            if (def >= state.eraWallDefThreshold && def > atk && atk <= state.eraTypicalLowerAtk
                    && (isExodiaStyle() || isBurnStyle() || isFlipStyle())) {
                continue;
            }
            best = Math.max(best, atk + getBestHandEquipBonusFor(e.code));
        }
        return best;
    }

    private boolean hasVirusFodderInSettable(IdleCmdPrompt p) {
        for (CmdEntry e : p.msetable) {
            if (isDarkVirusFodder(e.code)) return true;
        }
        return false;
    }

    private boolean hasTributeSummonCandidate(IdleCmdPrompt p) {
        if (state.normalSummonedThisTurn) return false;
        for (CmdEntry e : p.summonable) {
            if (state.tributesNeededForLevel(state.getCardLevel(e.code)) > 0) return true;
        }
        int myCount = state.getMonsters(0).size();
        for (RpgAiDuelState.CardSlot c : state.hand[0]) {
            if (c != null && c.isMonster()) {
                int req = state.tributesNeededForLevel(state.getCardLevel(c.code));
                if (req > 0 && myCount + 1 >= req) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Stricter check used before firing Change of Heart / Brain Control for Tribute fodder:
     * verifies we haven't already Normal Summoned, actually have a Tribute monster whose cost
     * becomes payable (+1 stolen monster), won't sacrifice a stronger permanent monster for it,
     * and won't have a higher-priority DARK_VIRUS fodder Set or Cyber-Stein/Lord of D. summon
     * override the Tribute Summon.
     */
    private boolean hasUsableTributeSummonCandidate(IdleCmdPrompt p) {
        if (state.normalSummonedThisTurn) return false;
        // If Polymerization is activatable, fuse FIRST so we don't steal a tribute for a Summoned Skull/Red-Eyes
        // that Step 5 Polymerization is about to fuse away from hand! (If a Tribute monster remains after fusion,
        // the next idle prompt will still activate Change of Heart cleanly.)
        if (findActivatable(p, RpgAiCardKnowledge.POLYMERIZATION) != null && state.getFreeMainMzoneCount(0) > 0) {
            return false;
        }
        // Same for Ritual Spells (e.g. Black Luster Ritual): Ritual Summon FIRST so we don't steal tribute
        // fodder for a Summoned Skull / Dark Magician that Step 5 Ritual Spell is about to tribute from hand!
        for (CmdEntry e : p.activatable) {
            if (RpgAiCardKnowledge.RITUAL_SPELLS.contains(e.code)) {
                return false;
            }
        }
        // If Cyber-Stein or Lord of D.+Flute special-case summon will override Tribute Summon, don't steal for tribute!
        if (isFusionStyle() && state.lp[0] > 5000 && !state.isMain2() && state.getFreeMainMzoneCount(0) >= 2
                && state.hasCardInHand(RpgAiCardKnowledge.CYBER_STEIN)) {
            return false;
        }
        if (state.hasCardInHand(RpgAiCardKnowledge.FLUTE_OF_SUMMONING_DRAGON)
                && hasDragonInHand() && state.getFreeMainMzoneCount(0) >= 2
                && state.hasCardInHand(RpgAiCardKnowledge.LORD_OF_D)) {
            return false;
        }
        int myCount = state.getMonsters(0).size();
        int oppMaxFaceUpAtk = state.getStrongestAtk(1);
        int myMaxOnField = state.getStrongestAtk(0);
        int bestTributeAtk = 0;
        for (CmdEntry e : p.summonable) {
            int req = state.tributesNeededForLevel(state.getCardLevel(e.code));
            if (req <= 0) continue;
            int atk = state.getCardBaseAtk(e.code);
            if (req >= 2 && estimateMaxNonStolenTributeAtk(req - 1) >= atk) continue;
            int effAtk = atk + getBestHandEquipBonusFor(e.code);
            if (oppMaxFaceUpAtk > effAtk && myMaxOnField <= oppMaxFaceUpAtk
                    && !hasLethalBattleTrickAgainst(effAtk, oppMaxFaceUpAtk)) {
                continue;
            }
            if (atk > bestTributeAtk) bestTributeAtk = atk;
        }
        for (RpgAiDuelState.CardSlot c : state.hand[0]) {
            if (c == null || !c.isMonster()) continue;
            // NEVER treat Special-Summon-only (Toons, Great Moth, Gate Guardian, Metalzoa) or Ritual monsters
            // as Tribute Summon candidates for Change of Heart!
            if (RpgAiCardKnowledge.isCannotNormalSummon(c.code)) continue;
            RpgCard meta = state.lookupCard(c.code);
            if (meta != null && "ritual".equalsIgnoreCase(meta.frameType)) continue;
            if ((c.type & 0x80) != 0) continue; // TYPE_RITUAL
            int req = state.tributesNeededForLevel(state.getCardLevel(c.code));
            if (req <= 0 || myCount + 1 < req) continue;
            int atk = state.getCardBaseAtk(c.code);
            // If 2 tributes are needed, make sure our 1 existing permanent tribute isn't already stronger
            if (req >= 2 && estimateMaxNonStolenTributeAtk(req - 1) >= atk) continue;
            // Don't steal tribute fodder for a Tribute monster strictly weaker than opponent's face-up boss
            // (once we steal opponent's smaller monster as tribute, scoreNormalSummon will refuse to summon into the boss!)
            int effAtk = atk + getBestHandEquipBonusFor(c.code);
            if (oppMaxFaceUpAtk > effAtk && myMaxOnField <= oppMaxFaceUpAtk
                    && !hasLethalBattleTrickAgainst(effAtk, oppMaxFaceUpAtk)) {
                continue;
            }
            if (atk > bestTributeAtk) bestTributeAtk = atk;
        }
        if (bestTributeAtk <= 0) return false;
        // If DARK_VIRUS has Crush Card Virus ready and a fodder monster in hand, check if Set fodder outscores Tribute Summon
        if (isDarkVirusStyle() && !state.hasDarkVirusTributeOnMyField() && hasCrushCardVirusReady()) {
            int bestFodderSetScore = 0;
            for (CmdEntry e : p.msetable) {
                if (isDarkVirusFodder(e.code)) {
                    int s = RpgAiCardKnowledge.isFlipMonster(e.code)
                            ? 2100 : (Math.max(state.getCardBaseDef(e.code), 1200) + 750);
                    bestFodderSetScore = Math.max(bestFodderSetScore, s);
                }
            }
            if (bestFodderSetScore > bestTributeAtk + 700) {
                return false;
            }
        }
        return true;
    }

    private int estimateTributeFodderValue(int tributesNeeded) {
        List<Integer> vals = new ArrayList<>();
        boolean engineDeck = isMillStyle() || isExodiaStyle() || isFlipStyle();
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (m.isStolenFromOpponent()) {
                vals.add(0); // temporarily stolen monster (Change of Heart / Brain Control) is free fodder!
            } else if (RpgAiCardKnowledge.isSearcherMonster(m.code)) {
                vals.add(200); // tributing Sangan/Witch triggers search!
            } else if (m.isFaceDown() && (m.code == RpgAiCardKnowledge.MAGICIAN_OF_FAITH
                    || m.code == RpgAiCardKnowledge.MORPHING_JAR
                    || m.code == RpgAiCardKnowledge.CYBER_JAR
                    || m.code == RpgAiCardKnowledge.NEEDLE_WORM
                    || m.code == RpgAiCardKnowledge.MASK_OF_DARKNESS
                    || m.code == RpgAiCardKnowledge.MAN_EATER_BUG
                    || m.code == RpgAiCardKnowledge.PENGUIN_SOLDIER)) {
                // Unflipped high-value Flip engines are NOT disposable 600-ATK vanilla fodder!
                vals.add(engineDeck ? 2500 : 1800);
            } else {
                int mAtk = (m.atk > 0 || m.statsQueried) ? m.atk : state.getCardBaseAtk(m.code);
                int mDef = (m.def > 0 || m.statsQueried) ? m.def : state.getCardBaseDef(m.code);
                int wallVal = (mDef >= state.eraWallDefThreshold) ? (mDef - 200) : Math.max(mAtk, mDef / 2);
                vals.add(m.isFaceUp() ? Math.max(mAtk, wallVal) : Math.max(600, wallVal));
            }
        }
        Collections.sort(vals);
        int sum = 0;
        for (int i = 0; i < Math.min(tributesNeeded, vals.size()); i++) {
            sum += vals.get(i);
        }
        return sum;
    }

    /**
     * Returns the highest ATK among the cheapest {@code tributesNeeded} permanent (non-temporarily-stolen,
     * non-searcher) monsters that would have to be sacrificed for a Tribute Summon.
     */
    private int estimateMaxNonStolenTributeAtk(int tributesNeeded) {
        List<int[]> candidates = new ArrayList<>();
        for (RpgAiDuelState.CardSlot m : state.getMonsters(0)) {
            if (m.isStolenFromOpponent()) {
                candidates.add(new int[]{0, 0});
            } else if (RpgAiCardKnowledge.isSearcherMonster(m.code)) {
                candidates.add(new int[]{200, 0});
            } else {
                int mAtk = (m.atk > 0 || m.statsQueried) ? m.atk : state.getCardBaseAtk(m.code);
                int mDef = (m.def > 0 || m.statsQueried) ? m.def : state.getCardBaseDef(m.code);
                int cost = m.isFaceUp() ? Math.max(mAtk, mDef / 2) : 600;
                candidates.add(new int[]{cost, m.isFaceUp() ? mAtk : 0});
            }
        }
        Collections.sort(candidates, (a, b) -> Integer.compare(a[0], b[0]));
        int maxAtk = 0;
        for (int i = 0; i < Math.min(tributesNeeded, candidates.size()); i++) {
            maxAtk = Math.max(maxAtk, candidates.get(i)[1]);
        }
        return maxAtk;
    }

    private int getBestHandEquipBonusFor(int monsterCode) {
        // Equips are never played on Turn 1, in Main Phase 2, or under opponent's Swords of Revealing Light,
        // and leave 1 S/T zone reserved — mirror tryEquipSpells so summon evaluation never over-promises!
        if (state.isMain2() || state.turnCount <= 1
                || state.hasFaceUpCardOnField(1, RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT)) {
            return 0;
        }
        int maxEquips = Math.max(0, state.getFreeMainSzoneCount(0) - 1);
        if (maxEquips <= 0) return 0;
        int attr = state.getCardAttrMask(monsterCode);
        int race = state.getCardRaceMask(monsterCode);
        List<Integer> bonuses = new ArrayList<>();
        for (RpgAiDuelState.CardSlot c : state.hand[0]) {
            if (c != null && RpgAiCardKnowledge.isEquipSpell(c.code)
                    && RpgAiCardKnowledge.canEquipTarget(c.code, monsterCode, attr, race)) {
                bonuses.add(Math.max(300, RpgAiCardKnowledge.getEquipAtkBonus(c.code)));
            }
        }
        if (bonuses.isEmpty()) return 0;
        Collections.sort(bonuses, Collections.reverseOrder());
        int bonus = 0;
        for (int i = 0; i < Math.min(maxEquips, bonuses.size()); i++) {
            bonus += bonuses.get(i);
        }
        return bonus;
    }

    private boolean hasFaceDownMonster(int localPlayer) {
        for (RpgAiDuelState.CardSlot m : state.getMonsters(localPlayer)) {
            if (m.isFaceDown()) return true;
        }
        return false;
    }

    private boolean hasFaceUpMonster(int localPlayer) {
        for (RpgAiDuelState.CardSlot m : state.getMonsters(localPlayer)) {
            if (m.isFaceUp()) return true;
        }
        return false;
    }

    private boolean hasFaceUpAttackMonster(int localPlayer) {
        for (RpgAiDuelState.CardSlot m : state.getMonsters(localPlayer)) {
            if (m.isFaceUp() && m.isAttackPos()) return true;
        }
        return false;
    }

    private boolean hasDefenseMonster(int localPlayer) {
        for (RpgAiDuelState.CardSlot m : state.getMonsters(localPlayer)) {
            if (m.isDefensePos()) return true;
        }
        return false;
    }

    private boolean hasMonsterOnField(int localPlayer, int code) {
        for (RpgAiDuelState.CardSlot m : state.getMonsters(localPlayer)) {
            if (m.code == code) return true;
        }
        return false;
    }

    private boolean hasFaceUpMonsterOnField(int localPlayer, int code) {
        for (RpgAiDuelState.CardSlot m : state.getMonsters(localPlayer)) {
            if (m.code == code && m.isFaceUp()) return true;
        }
        return false;
    }

    private boolean hasSetTrapInSzone(int code) {
        for (RpgAiDuelState.CardSlot s : state.getSpellTraps(0)) {
            if (s.code == code && s.isFaceDown()) return true;
        }
        return false;
    }

    private CmdEntry findSummonable(IdleCmdPrompt p, int code) {
        if (p == null || p.summonable == null) return null;
        for (CmdEntry e : p.summonable) {
            if (e.code == code) return e;
        }
        return null;
    }

    /**
     * Returns the best ATK of a monster in {@code p.summonable} that the AI will genuinely commit
     * to Normal Summoning face-up in Attack Position after activating Change of Heart (excluding
     * defensive/Set-preferred monsters such as Mask of Darkness, Mask of Sorcerer, Flip/Searcher/Walls,
     * and avoiding steals when a Set-preferred Flip monster in hand would outscore every summonable attacker).
     */
    private int getCommittedAttackSummonAtkForCoh(IdleCmdPrompt p) {
        int bestAtk = 0;
        int bestSummonScore = Integer.MIN_VALUE;
        for (CmdEntry e : p.summonable) {
            int code = e.code;
            if (RpgAiCardKnowledge.isFlipMonster(code)
                    || RpgAiCardKnowledge.isExodiaPiece(code)
                    || RpgAiCardKnowledge.isSearcherMonster(code)
                    || code == RpgAiCardKnowledge.TIME_WIZARD
                    || code == RpgAiCardKnowledge.WALL_OF_ILLUSION) {
                continue;
            }
            int atk = state.getCardBaseAtk(code);
            int def = state.getCardBaseDef(code);
            int effectiveAtk = atk + getBestHandEquipBonusFor(code);
            // Defensive low-ATK monsters (e.g. Masked Sorcerer 900/1400, Aqua Madoor 1200/2000) will be Set, not Attack-Summoned
            if (def > effectiveAtk && effectiveAtk < state.eraTypicalLowerAtk) {
                continue;
            }
            if (def >= state.eraWallDefThreshold && def > atk && atk <= state.eraTypicalLowerAtk) {
                continue;
            }
            if (effectiveAtk < state.eraTypicalLowerAtk && code != RpgAiCardKnowledge.CANNON_SOLDIER) {
                continue;
            }
            int estScore = effectiveAtk + 550; // matches hasStolen summon bonus
            if (effectiveAtk >= state.eraTopLowerAtk && effectiveAtk >= def) estScore += 250;
            if (estScore > bestSummonScore) {
                bestSummonScore = estScore;
                bestAtk = effectiveAtk;
            }
        }
        if (bestAtk <= 0) return 0;
        // Ensure a Set-preferred Flip/Searcher/Wall in hand won't outscore our Attack Summon!
        int maxSetScore = Integer.MIN_VALUE;
        for (CmdEntry se : p.msetable) {
            int sc = scoreMonsterSet(se, 0, 0, state.getStrongestAtk(0),
                    state.getMonsters(0).isEmpty(), true, true, true);
            if (sc > maxSetScore) maxSetScore = sc;
        }
        return bestSummonScore > maxSetScore ? bestAtk : 0;
    }

    private boolean hasCodeInMyGrave(int code) {
        for (RpgAiDuelState.CardSlot c : state.grave[0]) {
            if (c != null && c.code == code) return true;
        }
        return false;
    }

    private boolean hasCodeInOppGrave(int code) {
        for (RpgAiDuelState.CardSlot c : state.grave[1]) {
            if (c != null && c.code == code) return true;
        }
        return false;
    }

    private boolean hasSearcherInHand() {
        for (RpgAiDuelState.CardSlot c : state.hand[0]) {
            if (c != null && RpgAiCardKnowledge.isSearcherMonster(c.code)) return true;
        }
        return false;
    }

    private boolean hasPowerSpellInHand() {
        for (RpgAiDuelState.CardSlot c : state.hand[0]) {
            if (c == null) continue;
            if (c.code == RpgAiCardKnowledge.POT_OF_GREED
                    || c.code == RpgAiCardKnowledge.GRACEFUL_CHARITY
                    || c.code == RpgAiCardKnowledge.RAIGEKI
                    || c.code == RpgAiCardKnowledge.DARK_HOLE
                    || c.code == RpgAiCardKnowledge.MONSTER_REBORN
                    || c.code == RpgAiCardKnowledge.PREMATURE_BURIAL
                    || c.code == RpgAiCardKnowledge.CHANGE_OF_HEART
                    || c.code == RpgAiCardKnowledge.SNATCH_STEAL
                    || c.code == RpgAiCardKnowledge.DELINQUENT_DUO
                    || c.code == RpgAiCardKnowledge.CONFISCATION
                    || c.code == RpgAiCardKnowledge.FORCEFUL_SENTRY
                    || c.code == RpgAiCardKnowledge.PAINFUL_CHOICE
                    || c.code == RpgAiCardKnowledge.HARPIES_FEATHER_DUSTER
                    || c.code == RpgAiCardKnowledge.SWORDS_OF_REVEALING_LIGHT) {
                return true;
            }
        }
        return false;
    }

    private boolean canSafelyDiscard(int need) {
        return canSafelyDiscardExcluding(need, RpgAiCardKnowledge.TRIBUTE_TO_THE_DOOMED);
    }

    private boolean canSafelyDiscardExcluding(int need, int excludeCode) {
        int discardable = 0;
        Set<Integer> seenExodia = new HashSet<>();
        for (RpgAiDuelState.CardSlot c : state.hand[0]) {
            if (c == null) continue;
            if (RpgAiCardKnowledge.isExodiaPiece(c.code)) {
                if (seenExodia.contains(c.code)) discardable++;
                else seenExodia.add(c.code);
            } else if (c.code != excludeCode) {
                discardable++;
            }
        }
        return discardable >= need;
    }

    private boolean hasFaceDownMonsterCode(IdleCmdPrompt p, int code) {
        for (CmdEntry e : p.reposable) {
            RpgAiDuelState.CardSlot slot = state.getCard(0, e.location, e.sequence);
            if (slot != null && slot.isFaceDown() && (slot.code == code || e.code == code)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasProfitableAttackAvailable() {
        List<RpgAiDuelState.CardSlot> myMons = state.getMonsters(0);
        if (myMons.isEmpty()) return false;
        boolean oppEmpty = state.getMonsters(1).isEmpty();
        for (RpgAiDuelState.CardSlot m : myMons) {
            if (!m.isFaceUp() || !m.isAttackPos()) continue;
            if (isMonsterAttackLocked(m)) continue;
            if (m.code == RpgAiCardKnowledge.PANTHER_WARRIOR
                    && !canPantherWarriorAttackProfitably(m.sequence, m.atk, oppEmpty)) {
                continue;
            }
            if (canMonsterAttackProfitably(m.atk, m.isStolenFromOpponent())) {
                return true;
            }
        }
        return false;
    }

    private boolean canMonsterAttackProfitably(int myAtk) {
        return canMonsterAttackProfitably(myAtk, false);
    }

    private boolean canMonsterAttackProfitably(int myAtk, boolean isStolen) {
        if (myAtk <= 0) return false;
        int millCost = countOpponentGravekeepersServant();
        int deckLeft = state.deckCount[0];
        List<RpgAiDuelState.CardSlot> oppMons = state.getMonsters(1);
        if (oppMons.isEmpty()) {
            if (hasOpponentActiveTornadoWall()) return false;
            if (millCost > 0 && myAtk < state.lp[1]
                    && (deckLeft <= millCost || (isMillStyle() && isUnderMillPressure()))) {
                return false;
            }
            return true;
        }
        int faceDownThreshold = getFaceDownPokeThreshold();
        for (RpgAiDuelState.CardSlot opp : oppMons) {
            boolean isImmediateLethal = opp.isFaceUp() && opp.isAttackPos()
                    && myAtk > opp.atk && (myAtk - opp.atk) >= state.lp[1];
            if (!isImmediateLethal && millCost > 0
                    && (deckLeft <= millCost || (isMillStyle() && isUnderMillPressure()))) {
                continue;
            }
            if (shouldAvoidKillingFaceUpSpearCretin(opp, myAtk)) {
                continue;
            }
            if (opp.isFaceUp() && opp.isAttackPos()) {
                if (myAtk > opp.atk) return true;
                // Stolen monsters crash-trade (==) for a free 2-for-1 or chip-suicide safely;
                // equal-ATK crash-trades also profit when we outnumber opponent!
                if (isStolen && (myAtk == opp.atk || (opp.atk - myAtk) < state.lp[0] - 1500)) return true;
                if (myAtk == opp.atk && state.getMonsters(0).size() > oppMons.size()) return true;
            }
            if (opp.isFaceUp() && opp.isDefensePos() && myAtk > opp.def) {
                if (millCost > 0 && (deckLeft - millCost <= 2 || (isUnderMillPressure() && deckLeft - millCost <= 6))
                        && (oppMons.size() != 1 || state.getMonsters(0).size() < 2)) {
                    continue;
                }
                return true;
            }
            if (opp.isFaceDown() && (myAtk >= faceDownThreshold || isStolen)) {
                if (millCost > 0 && (deckLeft - millCost <= 2 || (isUnderMillPressure() && deckLeft - millCost <= 6))
                        && (oppMons.size() != 1 || state.getMonsters(0).size() < 2)) {
                    continue;
                }
                if (deckLeft <= 5 && hasOpponentPublicMillEngine()
                        && (oppMons.size() != 1 || state.getMonsters(0).size() < 2)) {
                    continue;
                }
                return true;
            }
        }
        return false;
    }

    private int getFieldMonsterAtk(int localPlayer, int seq, int fallbackCode) {
        RpgAiDuelState.CardSlot s = state.getCard(localPlayer, RpgAiDuelState.LOC_MZONE, seq);
        if (s != null && s.isFaceUp()) return s.atk;
        return state.getCardBaseAtk(fallbackCode);
    }

    private boolean isStolenSlot(int seq) {
        RpgAiDuelState.CardSlot s = state.getCard(0, RpgAiDuelState.LOC_MZONE, seq);
        return s != null && s.isStolenFromOpponent();
    }

    private int getCardCombatValue(SelectCardItem item) {
        RpgAiDuelState.CardSlot s = state.getCard(item.localCtrl, item.location, item.sequence);
        if (s != null) return s.effectiveCombatValue();
        return state.getCardBaseAtk(item.code);
    }

    private boolean isKnownTrap(int code) {
        return code == RpgAiCardKnowledge.TRAP_HOLE
                || code == RpgAiCardKnowledge.ACID_TRAP_HOLE
                || code == RpgAiCardKnowledge.CRUSH_CARD_VIRUS
                || code == RpgAiCardKnowledge.KUNAI_WITH_CHAIN
                || code == RpgAiCardKnowledge.CASTLE_WALLS
                || code == RpgAiCardKnowledge.JUST_DESSERTS
                || code == RpgAiCardKnowledge.HORN_OF_HEAVEN
                || code == RpgAiCardKnowledge.SOLEMN_JUDGMENT
                || code == RpgAiCardKnowledge.SEVEN_TOOLS
                || code == RpgAiCardKnowledge.WABOKU
                || code == RpgAiCardKnowledge.METALMORPH
                || code == RpgAiCardKnowledge.ROYAL_DECREE
                || code == RpgAiCardKnowledge.TWO_PRONGED_ATTACK
                || code == RpgAiCardKnowledge.MIRROR_FORCE
                || code == RpgAiCardKnowledge.MIRROR_WALL
                || code == RpgAiCardKnowledge.CALL_OF_THE_HAUNTED
                || code == RpgAiCardKnowledge.NEGATE_ATTACK
                || code == RpgAiCardKnowledge.SHADOW_SPELL
                || code == RpgAiCardKnowledge.SPELLBINDING_CIRCLE
                || code == RpgAiCardKnowledge.GRAVEROBBER
                || code == RpgAiCardKnowledge.MAGICAL_HATS
                || code == RpgAiCardKnowledge.TORNADO_WALL
                || code == RpgAiCardKnowledge.SHADOW_OF_EYES
                || code == RpgAiCardKnowledge.GIFT_OF_THE_MYSTICAL_ELF
                || code == RpgAiCardKnowledge.MAGIC_JAMMER
                || code == RpgAiCardKnowledge.REINFORCEMENTS
                || code == RpgAiCardKnowledge.IMPERIAL_ORDER
                || code == RpgAiCardKnowledge.RING_OF_DESTRUCTION
                || code == RpgAiCardKnowledge.MAGIC_CYLINDER
                || code == RpgAiCardKnowledge.WIDESPREAD_RUIN
                || code == RpgAiCardKnowledge.CEASEFIRE
                || code == RpgAiCardKnowledge.BACKUP_SOLDIER
                || code == RpgAiCardKnowledge.GRAVITY_BIND
                || code == RpgAiCardKnowledge.DUST_TORNADO
                || code == RpgAiCardKnowledge.WINDSTORM_OF_ETAQUA
                || code == RpgAiCardKnowledge.ANTI_SPELL_FRAGRANCE
                || code == RpgAiCardKnowledge.TIME_MACHINE
                || code == RpgAiCardKnowledge.MAGICAL_ARM_SHIELD
                || code == RpgAiCardKnowledge.TIME_SEAL;
    }

    private static boolean allMatch(List<SelectCardItem> items, int localCtrl, int loc) {
        for (SelectCardItem it : items) {
            if (it.localCtrl != localCtrl || (it.location & 0x7F) != loc) return false;
        }
        return !items.isEmpty();
    }

    private static boolean allInLocation(List<SelectCardItem> items, int loc) {
        for (SelectCardItem it : items) {
            if ((it.location & 0x7F) != loc) return false;
        }
        return !items.isEmpty();
    }

    private static boolean anyOnField(List<SelectCardItem> items, int localCtrl) {
        for (SelectCardItem it : items) {
            int loc = it.location & 0x7F;
            if (it.localCtrl == localCtrl && (loc == RpgAiDuelState.LOC_MZONE || loc == RpgAiDuelState.LOC_SZONE)) {
                return true;
            }
        }
        return false;
    }

    private static List<Integer> pickTopN(List<SelectCardItem> items, int n, Comparator<SelectCardItem> cmp) {
        List<SelectCardItem> copy = new ArrayList<>(items);
        Collections.sort(copy, cmp);
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < Math.min(n, copy.size()); i++) {
            out.add(copy.get(i).index);
        }
        return out;
    }

    public static byte[] intBytes(int v) {
        ByteBuffer b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(v);
        return b.array();
    }
}
