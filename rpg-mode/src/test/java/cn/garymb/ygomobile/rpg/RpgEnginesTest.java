package cn.garymb.ygomobile.rpg;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import cn.garymb.ygomobile.rpg.ai.RpgAiDuelState;
import cn.garymb.ygomobile.rpg.data.RpgCatalogLoader;
import cn.garymb.ygomobile.rpg.data.RpgRepository;
import cn.garymb.ygomobile.rpg.engine.AiDeckGenerator;
import cn.garymb.ygomobile.rpg.engine.CardErrataEngine;
import cn.garymb.ygomobile.rpg.engine.CraftingEngine;
import cn.garymb.ygomobile.rpg.engine.DeckValidator;
import cn.garymb.ygomobile.rpg.engine.DuelRewardEngine;
import cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator;
import cn.garymb.ygomobile.rpg.engine.EventClaimEngine;
import cn.garymb.ygomobile.rpg.engine.PackOpeningEngine;
import cn.garymb.ygomobile.rpg.engine.TimelineEngine;
import cn.garymb.ygomobile.rpg.engine.TournamentEngine;
import cn.garymb.ygomobile.rpg.model.AiOpponent;
import cn.garymb.ygomobile.rpg.model.OcgBanlist;
import cn.garymb.ygomobile.rpg.model.OcgCardErrata;
import cn.garymb.ygomobile.rpg.model.OcgEvent;
import cn.garymb.ygomobile.rpg.model.OcgPack;
import cn.garymb.ygomobile.rpg.model.OcgRuleSet;
import cn.garymb.ygomobile.rpg.model.Rarity;
import cn.garymb.ygomobile.rpg.model.RpgCard;
import cn.garymb.ygomobile.rpg.model.RpgCatalog;
import cn.garymb.ygomobile.rpg.model.RpgProfile;

public class RpgEnginesTest {
    private static final int DARK_MAGICIAN = 46986414;  // Vol.1 UR
    private static final int DARK_HOLE = 53129443;      // Vol.1 SR
    private static final int TRAP_HOLE = 4206964;       // Vol.1 SR
    private static final int FISSURE = 66788016;        // Vol.1 R
    private static final int BLUE_EYES = 89631139;      // Starter Box UR
    private static final int RAIGEKI = 12580477;        // Starter Box SR
    private static final int MONSTER_REBORN = 83764718; // Vol.2 SR
    private static final int CELTIC_GUARDIAN = 91152256;// Starter Box pre-order promo SR
    private static final int POT_OF_GREED = 55144522;   // Vol.3 N
    private static final int EXODIA_HEAD = 33396948;    // Premium Pack UR
    private static final int BLACK_LUSTER = 5405694;    // Premium Pack 2 UR
    private static final int DE_SPELL = 19159413;       // EX x6
    private static final int SANGAN = 26202165;         // Vol.6 R
    private static final int WITCH = 78010363;          // Vol.6 R
    private static final int CCV = 57728570;            // DM2 Promo UR
    private static final int TIME_WIZARD = 71625222;    // PP1 UR
    private static final int GRACEFUL_CHARITY = 79571449;// Vol.5 SR
    private static final int CHAOS_EMPEROR = 82301904;  // Series 3 Unban Errata
    private static final int FIREWALL_DRAGON = 5043010; // Series 10 Unban Errata

    private RpgCatalog catalog;

    @Before
    public void setUp() throws Exception {
        File assetFile = new File("src/main/assets/rpg/ocg_demo_catalog.json");
        File errataFile = new File("src/main/assets/rpg/ocg_errata_history.json");
        File canonFile = new File("src/main/assets/rpg/ocg_canon_duels.json");
        try (FileInputStream fis = new FileInputStream(assetFile);
             FileInputStream efis = new FileInputStream(errataFile);
             FileInputStream cfis = new FileInputStream(canonFile)) {
            catalog = RpgCatalogLoader.loadFromStreams(fis, efis, cfis);
        }
        EraBountyCalibrator.configureEloAnchorDates(catalog);
    }

    @Test
    public void catalogContainsFull1999OcgLineupWithAuthenticJpyPrices() {
        assertEquals("OCG", catalog.format);
        assertEquals("1999-02-04", catalog.minTimelineDate);
        assertEquals("2000-12-31", catalog.maxTimelineDate);
        assertEquals(37, catalog.packs.size());
        assertEquals(20, catalog.events.size());
        assertEquals("Full 1999~2000 catalog should have exactly 969 unique OCG cards",
                969, catalog.getAllCardsMap().size());

        // Authentic JPY pricing (variant Starter Box Theater removed; only retail STARTER BOX kept)
        assertEquals(150, catalog.findPack("ocg_vol1").priceTokens);
        assertEquals(100, catalog.findPack("ocg_booster1").priceTokens);
        assertEquals(3, catalog.findPack("ocg_booster1").cardsPerPack);
        assertNull(catalog.findPack("ocg_starter_box_theater"));
        assertEquals(3480, catalog.findPack("ocg_starter_box").priceTokens);
        assertEquals(50, catalog.findPack("ocg_starter_box").cards.size());
        assertEquals(300, catalog.findPack("ocg_le1_yugi").priceTokens);
        assertEquals(200, catalog.findPack("ocg_pp1").priceTokens);
        assertEquals(2000, catalog.findPack("ocg_ex_starter_box").priceTokens);
        assertEquals(102, catalog.findPack("ocg_ex_starter_box").cardsPerPack);
        assertEquals(500, catalog.findPack("ocg_pp2").priceTokens);
        // 2000 OCG Series 1 finale + Series 2 key packs
        assertEquals(150, catalog.findPack("ocg_vol7").priceTokens);
        assertEquals(150, catalog.findPack("ocg_magic_ruler").priceTokens);
        assertEquals(150, catalog.findPack("ocg_pharaohs_servant").priceTokens);
        assertEquals(150, catalog.findPack("ocg_curse_of_anubis").priceTokens);
        assertEquals(150, catalog.findPack("ocg_thousand_eyes_bible").priceTokens);
        assertEquals(300, catalog.findPack("ocg_pp4").priceTokens);

        assertEquals("黑魔术师", catalog.findCard(DARK_MAGICIAN).nameCn);
        assertEquals("青眼白龙", catalog.findCard(BLUE_EYES).nameCn);
        assertEquals("雷击", catalog.findCard(RAIGEKI).nameCn);
        assertEquals("死者苏生", catalog.findCard(MONSTER_REBORN).nameCn);
    }

    @Test
    public void timelineControls1999ProductsBanlistAndBounds() {
        assertEquals("1999-02-04", TimelineEngine.clampDate(catalog, "1998-01-01"));
        assertEquals("2000-12-31", TimelineEngine.clampDate(catalog, "2001-01-01"));

        // 1999-02-04: only Vol.1
        List<OcgPack> febPacks = TimelineEngine.getAvailablePacks(catalog, "1999-02-04");
        assertEquals(1, febPacks.size());
        assertEquals("ocg_vol1", febPacks.get(0).id);

        // 1999-03-01: Vol.1 + Booster 1
        assertEquals(2, TimelineEngine.getAvailablePacks(catalog, "1999-03-01").size());

        // 1999-03-18: Vol.1 + Booster 1 + Starter Box (retail only)
        assertEquals(3, TimelineEngine.getAvailablePacks(catalog, "1999-03-18").size());

        // 1999-03-27: + Vol.2
        assertEquals(4, TimelineEngine.getAvailablePacks(catalog, "1999-03-27").size());

        // 1999-12-31: all 19 1999 products unlocked; 2000-12-31: all 37 products unlocked
        assertEquals(19, TimelineEngine.getAvailablePacks(catalog, "1999-12-31").size());
        assertEquals(37, TimelineEngine.getAvailablePacks(catalog, "2000-12-31").size());
        // 2000-04-20 New Expert Rule (8000 LP, 5 hand, deck-out loss)
        OcgRuleSet rule2000 = TimelineEngine.getActiveRuleSet(catalog, "2000-04-20");
        assertEquals("ocg_new_expert_2000", rule2000.id);
        assertEquals(8000, rule2000.startLp);
        assertFalse(rule2000.deckOutCompareLp);
        // 2000 official banlist milestones
        assertEquals(1, TimelineEngine.getActiveBanlist(catalog, "2000-04-01").getMaxCopies(33396948));
        assertEquals(1, TimelineEngine.getActiveBanlist(catalog, "2000-07-15").getMaxCopies(17375316));
        assertEquals(1, TimelineEngine.getActiveBanlist(catalog, "2000-08-15").getMaxCopies(22046459));
        assertEquals(1, TimelineEngine.getActiveBanlist(catalog, "2000-11-01").getMaxCopies(77585513));
        assertEquals(2, TimelineEngine.getActiveBanlist(catalog, "2000-11-01").getMaxCopies(61740673));
        assertEquals(12, TimelineEngine.getAvailableEvents(catalog, "1999-12-31").size());

        // 1999-02-04: unrestricted
        OcgBanlist febBan = TimelineEngine.getActiveBanlist(catalog, "1999-02-04");
        assertEquals(3, febBan.getMaxCopies(DARK_HOLE));
        assertEquals(3, febBan.getMaxCopies(TRAP_HOLE));
        assertEquals(3, febBan.getMaxCopies(RAIGEKI));

        // 1999-08-26: First OCG banlist (Dark Hole, Trap Hole, Raigeki limited to 1)
        OcgBanlist augBan = TimelineEngine.getActiveBanlist(catalog, "1999-08-26");
        assertEquals(1, augBan.getMaxCopies(DARK_HOLE));
        assertEquals(1, augBan.getMaxCopies(TRAP_HOLE));
        assertEquals(1, augBan.getMaxCopies(RAIGEKI));
        assertEquals(3, augBan.getMaxCopies(MONSTER_REBORN));
        assertEquals(3, augBan.getMaxCopies(POT_OF_GREED));
    }

    @Test
    public void packOpeningSupportsVolBoosterFixedStarterBoxAndExBox() {
        RpgProfile profile = new RpgProfile();
        profile.currentTimelineDate = "1999-02-04";
        PackOpeningEngine engine = new PackOpeningEngine(new Random(42L));

        // Cannot buy Booster 1 before 1999-03-01
        assertFalse(engine.openPacks(profile, catalog.findPack("ocg_booster1"), 1).success);

        // Open 5 packs of Vol.1 -> 25 cards, 750 tokens spent (150 x 5), guaranteed >= 1 R+
        PackOpeningEngine.PackOpenResult res = engine.openPacks(profile, catalog.findPack("ocg_vol1"), 5);
        assertTrue(res.success);
        assertEquals(25, res.pulledCards.size());
        assertEquals(750, res.tokensSpent);
        assertEquals(750, profile.tokens);
        boolean hasRareOrBetter = false;
        for (PackOpeningEngine.PulledCard pc : res.pulledCards) {
            if (pc.card.getRarityEnum().ordinal() >= 1) {
                hasRareOrBetter = true;
                break;
            }
        }
        assertTrue("5-pack pity must guarantee at least one R or higher card", hasRareOrBetter);

        // Advance to 1999-03-01 -> Booster 1 Carddass vending machine (100 tokens -> 3 OCG cards)
        profile.currentTimelineDate = "1999-03-01";
        PackOpeningEngine.PackOpenResult booRes = engine.openPacks(profile, catalog.findPack("ocg_booster1"), 2);
        assertTrue(booRes.success);
        assertEquals(6, booRes.pulledCards.size());
        assertEquals(200, booRes.tokensSpent);

        // Advance to 1999-03-18 -> buy Starter Box (fixed 50 cards, 3480 tokens)
        profile.currentTimelineDate = "1999-03-18";
        profile.tokens = 4000;
        PackOpeningEngine.PackOpenResult stRes = engine.openPacks(profile, catalog.findPack("ocg_starter_box"), 1);
        assertTrue(stRes.success);
        assertEquals(50, stRes.pulledCards.size());
        assertEquals(3480, stRes.tokensSpent);
        assertEquals(1, profile.getOwnedCount(BLUE_EYES));
        assertEquals(1, profile.getOwnedCount(RAIGEKI));

        // Advance to 1999-12-16 -> buy EX Starter Box (fixed 102 cards including 6x De-Spell, 2000 tokens)
        // Copies beyond 3 must be automatically dismantled into dust.
        profile.currentTimelineDate = "1999-12-16";
        profile.tokens = 2500;
        int dustBeforeEx = profile.dust;
        PackOpeningEngine.PackOpenResult exRes = engine.openPacks(
                profile, catalog.findPack("ocg_ex_starter_box"), 1, catalog.craftingRules);
        assertTrue(exRes.success);
        assertEquals(102, exRes.pulledCards.size());
        assertEquals(2000, exRes.tokensSpent);
        assertEquals("EX Starter Box De-Spell must cap at 3 owned copies", 3, profile.getOwnedCount(DE_SPELL));
        assertTrue("Surplus copies beyond 3 must auto-dismantle into dust",
                exRes.autoDismantledCount >= 3 && exRes.autoDismantledDust > 0);
        assertEquals(dustBeforeEx + exRes.autoDismantledDust, profile.dust);
        for (Integer count : profile.collection.values()) {
            assertTrue("No card in collection may exceed 3 copies after pack purchase", count <= 3);
        }
    }

    @Test
    public void specialPromoEventsEnforceDateWinRequirementAndClaimOnce() {
        RpgProfile profile = new RpgProfile();
        profile.currentTimelineDate = "1999-02-04";

        // Starter Box pre-order Celtic Guardian not unlocked on 1999-02-04
        OcgEvent preorder = catalog.findEvent("evt_1999_03_18_starter_preorder");
        assertNotNull(preorder);
        assertFalse(EventClaimEngine.claim(profile, preorder, new Random(1L)).success);

        // Advance to 1999-03-18 -> claim Celtic Guardian once
        profile.currentTimelineDate = "1999-03-18";
        EventClaimEngine.ClaimResult r1 = EventClaimEngine.claim(profile, preorder, new Random(1L));
        assertTrue(r1.success);
        assertEquals(1, r1.grantedCards.size());
        assertEquals(1, profile.getOwnedCount(CELTIC_GUARDIAN));
        // Second claim blocked
        assertFalse(EventClaimEngine.claim(profile, preorder, new Random(1L)).success);

        // DM2 GBC promo: RANDOM_PICK 3 distinct cards on 1999-07-08
        profile.currentTimelineDate = "1999-07-08";
        OcgEvent dm2 = catalog.findEvent("evt_1999_07_08_dm2_game");
        EventClaimEngine.ClaimResult rDm2 = EventClaimEngine.claim(profile, dm2, new Random(7L));
        assertTrue(rDm2.success);
        assertEquals(3, rDm2.grantedCards.size());

        // Tokyo Dome championship prizes require >= 1 win
        profile.currentTimelineDate = "1999-08-26";
        OcgEvent domePrizes = catalog.findEvent("evt_1999_08_26_tokyo_dome_prizes");
        assertFalse(EventClaimEngine.claim(profile, domePrizes, new Random(1L)).success);
        profile.wins = 1;
        EventClaimEngine.ClaimResult rDome = EventClaimEngine.claim(profile, domePrizes, new Random(1L));
        assertTrue(rDome.success);
        assertEquals(6, rDome.grantedCards.size());
    }

    @Test
    public void craftingAndDismantlingObeyTimelineAndUpdateDeck() {
        RpgProfile profile = new RpgProfile();
        profile.currentTimelineDate = "1999-02-04";
        profile.dust = 2000;

        // Cannot craft Vol.2 card on 1999-02-04
        assertFalse(CraftingEngine.craft(profile, catalog, MONSTER_REBORN, 1).success);

        // Can craft Vol.1 Dark Hole (SR = 240 dust)
        assertTrue(CraftingEngine.craft(profile, catalog, DARK_HOLE, 2).success);
        assertEquals(2, profile.getOwnedCount(DARK_HOLE));
        assertEquals(1520, profile.dust);

        // Cannot craft beyond 3 owned copies
        assertTrue(CraftingEngine.craft(profile, catalog, DARK_HOLE, 1).success);
        assertEquals(3, profile.getOwnedCount(DARK_HOLE));
        assertFalse("Crafting beyond 3 copies must be blocked",
                CraftingEngine.craft(profile, catalog, DARK_HOLE, 1).success);

        profile.activeDeckMain.add(DARK_HOLE);
        profile.activeDeckMain.add(DARK_HOLE);
        assertTrue(CraftingEngine.dismantle(profile, catalog, DARK_HOLE, 2).success);
        assertEquals(1, profile.getOwnedCount(DARK_HOLE));
        assertEquals(1, profile.activeDeckMain.size());

        // Advance to 1999-12-18 -> Premium Pack 2 Black Luster Soldier can be crafted
        profile.currentTimelineDate = "1999-12-18";
        assertTrue(CraftingEngine.craft(profile, catalog, BLACK_LUSTER, 1).success);
        assertEquals(1, profile.getOwnedCount(BLACK_LUSTER));
    }

    @Test
    public void craftingCostUsesLowestReleasedRarityAndMatchesUi() {
        final int TRIAL_OF_NIGHTMARE = 77827521; // 1999-03-06 N, 1999-06-21 SCR
        final int CELTIC_GUARDIAN = 91152256;    // 1999-03-18 SR, 1999-12-16 N

        // On 1999-03-18, Trial of Nightmare is N (30 dust), NOT future 1999-06-21 SCR (900 dust)
        assertEquals(Rarity.N, CraftingEngine.getCraftingRarity(catalog, TRIAL_OF_NIGHTMARE, "1999-03-18"));
        assertEquals(30, CraftingEngine.getCraftCost(catalog, TRIAL_OF_NIGHTMARE, "1999-03-18"));

        RpgProfile profile = new RpgProfile();
        profile.currentTimelineDate = "1999-03-18";
        profile.dust = 265;
        profile.addCard(TRIAL_OF_NIGHTMARE, 2);
        CraftingEngine.CraftResult r = CraftingEngine.craft(profile, catalog, TRIAL_OF_NIGHTMARE, 1);
        assertTrue("Crafting Trial of Nightmare with 265 dust on 1999-03-18 must succeed: " + r.message, r.success);
        assertEquals(-30, r.dustDelta);
        assertEquals(235, profile.dust);

        // Even after 1999-06-21 SCR collector reprint, lowest released rarity remains N (30 dust)
        assertEquals(Rarity.N, CraftingEngine.getCraftingRarity(catalog, TRIAL_OF_NIGHTMARE, "1999-06-21"));
        assertEquals(30, CraftingEngine.getCraftCost(catalog, TRIAL_OF_NIGHTMARE, "1999-06-21"));

        // Celtic Guardian debuts as SR (240 dust) on 1999-03-18, then drops to N (30 dust) on EX 1999-12-16
        assertEquals(Rarity.SR, CraftingEngine.getCraftingRarity(catalog, CELTIC_GUARDIAN, "1999-03-18"));
        assertEquals(240, CraftingEngine.getCraftCost(catalog, CELTIC_GUARDIAN, "1999-03-18"));
        assertEquals(Rarity.N, CraftingEngine.getCraftingRarity(catalog, CELTIC_GUARDIAN, "1999-12-16"));
        assertEquals(30, CraftingEngine.getCraftCost(catalog, CELTIC_GUARDIAN, "1999-12-16"));

        // Dark Hole debuts as SR (240 dust) in Vol.1, then drops to N (30 dust) on EX 1999-12-16
        assertEquals(Rarity.SR, CraftingEngine.getCraftingRarity(catalog, DARK_HOLE, "1999-02-04"));
        assertEquals(240, CraftingEngine.getCraftCost(catalog, DARK_HOLE, "1999-02-04"));
        assertEquals(Rarity.N, CraftingEngine.getCraftingRarity(catalog, DARK_HOLE, "1999-12-16"));
        assertEquals(30, CraftingEngine.getCraftCost(catalog, DARK_HOLE, "1999-12-16"));
    }

    @Test
    public void deckValidatorEnforcesOwnershipTimelineAnd1999Banlist() {
        RpgProfile profile = new RpgProfile();
        profile.currentTimelineDate = "1999-03-27";

        for (RpgCard c : TimelineEngine.getReleasedCards(catalog, "1999-03-27")) {
            profile.addCard(c.id, 3);
        }

        List<Integer> deck = new ArrayList<>();
        for (int i = 0; i < 3; i++) deck.add(DARK_HOLE);
        for (int i = 0; i < 3; i++) deck.add(TRAP_HOLE);
        for (int i = 0; i < 3; i++) deck.add(RAIGEKI);
        for (int i = 0; i < 3; i++) deck.add(MONSTER_REBORN);
        for (RpgCard c : catalog.findPack("ocg_vol1").cards) {
            if (c.id == DARK_HOLE || c.id == TRAP_HOLE) continue;
            for (int i = 0; i < 3 && deck.size() < 40; i++) {
                deck.add(c.id);
            }
        }
        profile.activeDeckMain = deck;

        // Legal on 1999-03-27
        assertTrue(DeckValidator.validatePlayerDeck(profile, catalog).valid);

        // Move BACK to 1999-02-04 -> Raigeki & Monster Reborn not yet released
        profile.currentTimelineDate = "1999-02-04";
        assertFalse(DeckValidator.validatePlayerDeck(profile, catalog).valid);

        // Move FORWARD to 1999-08-26 -> Dark Hole, Trap Hole, Raigeki exceed limit 1
        profile.currentTimelineDate = "1999-08-26";
        DeckValidator.ValidationResult augRes = DeckValidator.validatePlayerDeck(profile, catalog);
        assertFalse(augRes.valid);
        assertTrue(augRes.errors.size() >= 3);
    }

    @Test
    public void aiDecksStrictlyObeyFull1999TimelineAndBanlist() {
        List<AiOpponent> opps = AiDeckGenerator.getDemoOpponents();
        assertEquals(17, opps.size());
        String[] dates = {
                "1999-02-04", "1999-03-01", "1999-03-06", "1999-03-27", "1999-05-05",
                "1999-05-25", "1999-05-27", "1999-07-08", "1999-07-22",
                "1999-08-26", "1999-10-17", "1999-11-18", "1999-12-01",
                "1999-12-16", "1999-12-31",
                "2000-01-27", "2000-04-01", "2000-04-20", "2000-05-15",
                "2000-07-13", "2000-08-15", "2000-08-20", "2000-08-21",
                "2000-09-28", "2000-11-01", "2000-12-14", "2000-12-23", "2000-12-31"
        };

        for (String date : dates) {
            List<AiOpponent> avail = TimelineEngine.getAvailableOpponents(opps, date);
            assertFalse(avail.isEmpty());
            for (AiOpponent opp : avail) {
                AiDeckGenerator.GeneratedAiDeck aiDeck =
                        AiDeckGenerator.generateDeck(catalog, opp, date, new Random(123L));
                assertNotNull("Active EraDeckProfile must be selected", aiDeck.appliedProfile);
                assertTrue("Applied deck profile date must be <= currentDate",
                        aiDeck.appliedProfile.effectiveDate.compareTo(date) <= 0);
                assertEquals("AI main deck must be 40 cards for " + opp.id + " at " + date,
                        40, aiDeck.main.size());
                DeckValidator.ValidationResult res =
                        DeckValidator.validateDeck(aiDeck.main, aiDeck.extra, catalog, date, null);
                assertTrue("AI deck for " + opp.id + " (" + aiDeck.appliedProfile.deckName + ") at "
                        + date + " must be legal: " + res.errors, res.valid);
                // Verify beginner/casual AIs do NOT run blowout staples like Raigeki / Dark Hole / Pot of Greed
                if ("ai_street_novice".equals(opp.id) || "ai_shop_regular".equals(opp.id)) {
                    assertFalse(opp.id + " should not pack Raigeki", aiDeck.main.contains(RAIGEKI));
                    assertFalse(opp.id + " should not pack Dark Hole", aiDeck.main.contains(DARK_HOLE));
                    assertFalse(opp.id + " should not pack Pot of Greed", aiDeck.main.contains(POT_OF_GREED));
                }
                // Verify any AI deck packing Crush Card Virus (57728570) has enough DARK <= 1000 ATK tributes
                if (aiDeck.main.contains(57728570)) {
                    int darkVirusFodder = 0;
                    for (Integer cid : aiDeck.main) {
                        RpgCard card = catalog.findCard(cid);
                        if (card != null && card.isMonster()
                                && "DARK".equalsIgnoreCase(card.attribute)
                                && card.atk <= 1000) {
                            darkVirusFodder++;
                        }
                    }
                    assertTrue("AI deck with Crush Card Virus (" + opp.id + " at " + date
                                    + ") must have >= 6 DARK <= 1000 ATK tributes, got " + darkVirusFodder,
                            darkVirusFodder >= 6);
                }
            }
        }

        // Verify exact canon character names, ActiveWindow lifecycles, and automatic deck switching along timeline
        AiOpponent yugi = null;
        AiOpponent kaiba = null;
        AiOpponent joey = null;
        AiOpponent tokyoDome = null;
        AiOpponent exodia = null;
        AiOpponent millMorphing = null;
        AiOpponent virus = null;
        AiOpponent flip = null;
        AiOpponent shop = null;
        AiOpponent novice = null;
        AiOpponent keith = null;
        AiOpponent pegasus = null;
        AiOpponent handControl = null;
        AiOpponent asiaChamp2000 = null;
        for (AiOpponent o : opps) {
            if ("ai_vol1_yugi".equals(o.id)) yugi = o;
            if ("ai_starter_kaiba".equals(o.id)) kaiba = o;
            if ("ai_weekend_challenger".equals(o.id)) joey = o;
            if ("ai_tokyo_dome".equals(o.id)) tokyoDome = o;
            if ("ai_exodia_master".equals(o.id)) exodia = o;
            if ("ai_mill_morphing".equals(o.id)) millMorphing = o;
            if ("ai_virus_control".equals(o.id)) virus = o;
            if ("ai_flip_control".equals(o.id)) flip = o;
            if ("ai_shop_regular".equals(o.id)) shop = o;
            if ("ai_street_novice".equals(o.id)) novice = o;
            if ("ai_bandit_keith".equals(o.id)) keith = o;
            if ("ai_pegasus".equals(o.id)) pegasus = o;
            if ("ai_hand_control".equals(o.id)) handControl = o;
            if ("ai_asia_champ_2000".equals(o.id)) asiaChamp2000 = o;
        }
        assertNotNull(yugi);
        assertNotNull(kaiba);
        assertNotNull(joey);
        assertNotNull(tokyoDome);
        assertNotNull(exodia);
        assertNotNull(millMorphing);
        assertNotNull(virus);
        assertNotNull(flip);
        assertNotNull(shop);
        assertNotNull(novice);
        assertNotNull(keith);
        assertNotNull(pegasus);
        assertNotNull(handControl);
        assertNotNull(asiaChamp2000);

        // Canon character opponents use exact canon names
        assertEquals("暗游戏", yugi.name);
        assertEquals("海马濑人", kaiba.name);
        assertEquals("城之内克也", joey.name);
        assertEquals("盗贼基斯", keith.name);
        assertEquals("贝卡斯·J·克劳佛多", pegasus.name);

        // Time-limited Tokyo Dome Finalist is ONLY active on 1999-08-26 and retires immediately afterward
        assertFalse(tokyoDome.isActiveOn("1999-08-25"));
        assertTrue(tokyoDome.isActiveOn("1999-08-26"));
        assertTrue(tokyoDome.isTimeLimitedOn("1999-08-26"));
        assertFalse(tokyoDome.isActiveOn("1999-08-27"));
        assertFalse(tokyoDome.isActiveOn("1999-09-23"));
        assertFalse("Tokyo Dome Finalist must not appear in available opponents on 1999-09-23",
                TimelineEngine.getAvailableOpponents(opps, "1999-09-23").contains(tokyoDome));

        // Time-limited Asia Championship 2000 Champion is ONLY active on 2000-08-20 and retires on 2000-08-21
        assertFalse(asiaChamp2000.isActiveOn("2000-08-19"));
        assertTrue(asiaChamp2000.isActiveOn("2000-08-20"));
        assertTrue(asiaChamp2000.isTimeLimitedOn("2000-08-20"));
        assertFalse(asiaChamp2000.isActiveOn("2000-08-21"));
        assertFalse("Asia Champ 2000 must not appear in available opponents on 2000-08-21",
                TimelineEngine.getAvailableOpponents(opps, "2000-08-21").contains(asiaChamp2000));

        // Obsolete casual deck (ai_shop_regular) is active through 1999-05-05 and retired on 1999-05-25+
        assertTrue(shop.isActiveOn("1999-02-04"));
        assertTrue(shop.isActiveOn("1999-05-05"));
        assertFalse(shop.isActiveOn("1999-05-25"));
        assertFalse(shop.isActiveOn("1999-12-20"));

        // Kaiba auto-switches from No-Tribute Blue-Eyes (03-18) -> Expert Transition (05-05) -> High ATK (08-26) -> EX (12-16)
        assertEquals("1999-03-18", kaiba.getActiveDeckProfile("1999-03-18").effectiveDate);
        assertEquals("1999-05-05", kaiba.getActiveDeckProfile("1999-05-05").effectiveDate);
        assertEquals("1999-08-26", kaiba.getActiveDeckProfile("1999-08-26").effectiveDate);
        assertEquals("1999-12-16", kaiba.getActiveDeckProfile("1999-12-31").effectiveDate);

        // Exodia Master auto-switches from PP1 Hybrid (08-26) -> Vol.5 (09-23) -> Vol.6 (11-18) -> EX (12-16) -> Post-Errata (12-20)
        assertEquals("1999-08-26", exodia.getActiveDeckProfile("1999-08-26").effectiveDate);
        assertEquals("1999-09-23", exodia.getActiveDeckProfile("1999-09-23").effectiveDate);
        assertEquals("1999-11-18", exodia.getActiveDeckProfile("1999-11-18").effectiveDate);
        assertEquals("1999-12-16", exodia.getActiveDeckProfile("1999-12-19").effectiveDate);
        assertEquals("1999-12-20", exodia.getActiveDeckProfile("1999-12-31").effectiveDate);

        // Mill Morphing auto-switches from Booster 5 Deck Destruction (10-17) -> EX Anti-Exodia Morphing Jar (12-16)
        assertEquals("1999-10-17", millMorphing.getActiveDeckProfile("1999-11-01").effectiveDate);
        assertEquals("1999-12-16", millMorphing.getActiveDeckProfile("1999-12-31").effectiveDate);

        // Monotonicity proof across all calibrated milestone dates: higher empirical Elo MUST yield >= win reward!
        for (String milestone : cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getCalibratedMilestoneDates()) {
            List<AiOpponent> avail = TimelineEngine.getAvailableOpponents(opps, milestone);
            for (int i = 0; i < avail.size(); i++) {
                AiOpponent a = avail.get(i);
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple ca =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(a.id, milestone);
                assertNotNull("Missing calibrated Elo for " + a.id + " @ " + milestone, ca);
                int winA = a.getWinRewardTokens(milestone);
                assertTrue("Win bounty must stay within [120, 300] at " + milestone + " for " + a.id + " (got " + winA + ")",
                        winA >= 120 && winA <= 300);
                for (int j = 0; j < avail.size(); j++) {
                    AiOpponent b = avail.get(j);
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple cb =
                            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(b.id, milestone);
                    assertNotNull(cb);
                    if (ca.benchmarkElo > cb.benchmarkElo) {
                        assertTrue("Reward must be monotonic with Elo at " + milestone + ": "
                                        + a.id + "(" + ca.benchmarkElo + "->" + winA + ") vs "
                                        + b.id + "(" + cb.benchmarkElo + "->" + b.getWinRewardTokens(milestone) + ")",
                                winA >= b.getWinRewardTokens(milestone));
                    }
                }
            }
        }
        assertTrue("Flip Control must outpay Virus Control on 1999-07-08",
                flip.getWinRewardTokens("1999-07-08") > virus.getWinRewardTokens("1999-07-08"));
        assertTrue("Virus Control reward must increase from 1999-07-08 debut to 1999-11-18 Vol.6 upgrade",
                virus.getWinRewardTokens("1999-11-18") > virus.getWinRewardTokens("1999-07-08"));
        assertTrue("Exodia reward must peak in 1999-11-18 pre-errata dark age above 1999-08-26 PP1 hybrid",
                exodia.getWinRewardTokens("1999-11-18") > exodia.getWinRewardTokens("1999-08-26"));
        assertTrue("On 1999-12-16 EX dark age, Exodia and Yugi EX must both significantly outpay Street Novice",
                exodia.getWinRewardTokens("1999-12-16") > novice.getWinRewardTokens("1999-12-16")
                        && yugi.getWinRewardTokens("1999-12-16") > novice.getWinRewardTokens("1999-12-16"));
        assertNull("Retired Tokyo Dome Finalist must immediately stop resolving Elo on 1999-08-27+",
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_tokyo_dome", "1999-08-27"));
        assertNull("Retired Shop Regular must immediately stop resolving Elo on 1999-05-06+",
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_shop_regular", "1999-05-06"));
        assertNull("Retired Asia Champ 2000 must immediately stop resolving Elo on 2000-08-21+",
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_asia_champ_2000", "2000-08-21"));

        // Verify Elo-descending sorting across all 1999~2000 timeline event dates + retirement boundary dates
        List<String> sortCheckDates = new ArrayList<>(TimelineEngine.getTimelineEventDates(catalog, opps));
        sortCheckDates.add("1999-05-06");
        sortCheckDates.add("1999-08-27");
        sortCheckDates.add("1999-12-31");
        sortCheckDates.add("2000-08-21");
        sortCheckDates.add("2000-12-31");
        for (String d : sortCheckDates) {
            List<AiOpponent> sorted = new ArrayList<>(TimelineEngine.getAvailableOpponents(opps, d));
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.sortOpponentsByEloDesc(sorted, d);
            int prevElo = Integer.MAX_VALUE;
            for (AiOpponent o : sorted) {
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple cal =
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve(o.id, d);
                assertNotNull("Active opponent " + o.id + " must have calibrated Elo on " + d, cal);
                assertTrue("AI list must be sorted by Elo descending on " + d + " (" + prevElo + " >= " + cal.benchmarkElo + ")",
                        cal.benchmarkElo <= prevElo);
                prevElo = cal.benchmarkElo;
            }
        }
    }

    @Test
    public void duelRewardAndRepositoryRoundTripWork() throws Exception {
        File tmpDir = Files.createTempDirectory("rpg_repo_test").toFile();
        RpgRepository repo = new RpgRepository(tmpDir);
        RpgProfile profile = repo.loadProfile();
        int initialTokens = profile.tokens;
        AiOpponent opp = AiDeckGenerator.getDemoOpponents().get(0);
        int expectedWin = opp.getWinRewardTokens(profile.currentTimelineDate);

        DuelRewardEngine.RewardSettlement win = DuelRewardEngine.settle(profile, opp, true, false);
        assertEquals(expectedWin, win.tokensEarned);
        assertEquals(initialTokens + expectedWin, profile.tokens);
        assertEquals(1, profile.wins);

        profile.claimedEventIds.add("evt_1999_02_21_dm1_nationals");
        repo.saveProfile(profile);
        RpgProfile reloaded = repo.loadProfile();
        assertEquals(initialTokens + expectedWin, reloaded.tokens);
        assertTrue(reloaded.claimedEventIds.contains("evt_1999_02_21_dm1_nationals"));
    }

    @Test
    public void timelineRuleVersionAutoSelects1999OfficialAndExpertRules() {
        OcgRuleSet rFeb = TimelineEngine.getActiveRuleSet(catalog, "1999-02-04");
        assertEquals("ocg_official_1999", rFeb.id);
        assertEquals(8000, rFeb.startLp);
        assertFalse(rFeb.tributeSummonEnabled);
        assertTrue(rFeb.spellTrapOncePerTurnLimit);
        assertFalse(rFeb.firstTurnDrawEnabled);
        assertTrue(rFeb.deckOutCompareLp);
        assertEquals(0, rFeb.requiredTributes(8));

        OcgRuleSet rMay = TimelineEngine.getActiveRuleSet(catalog, "1999-05-05");
        assertEquals("ocg_expert_1999", rMay.id);
        assertEquals(8000, rMay.startLp);
        assertTrue(rMay.tributeSummonEnabled);
        assertFalse(rMay.spellTrapOncePerTurnLimit);
        // Series 1 Expert Rule (1999.05 ~ 2000.04) still had no Turn 1 draw and compared LP on deck-out
        assertFalse(rMay.firstTurnDrawEnabled);
        assertTrue(rMay.deckOutCompareLp);
        assertEquals(1, rMay.requiredTributes(5));
        assertEquals(2, rMay.requiredTributes(8));

        OcgRuleSet rDec = TimelineEngine.getActiveRuleSet(catalog, "1999-12-31");
        assertEquals("ocg_expert_1999", rDec.id);
        assertFalse(rDec.firstTurnDrawEnabled);
    }

    @Test
    public void quickDuelSimulatorSupports1999RulesAndExodiaCheck() {
        RpgProfile profile = new RpgProfile();
        profile.currentTimelineDate = "1999-08-26";
        profile.tokens = 5000;
        PackOpeningEngine packEngine = new PackOpeningEngine(new Random(7L));
        packEngine.openPacks(profile, catalog.findPack("ocg_starter_box"), 1);
        DeckValidator.autoBuildLegalPlayerDeck(profile, catalog);

        AiOpponent opp = AiDeckGenerator.getDemoOpponents().get(4);
        AiDeckGenerator.GeneratedAiDeck aiDeck =
                AiDeckGenerator.generateDeck(catalog, opp, profile.currentTimelineDate, new Random(7L));
        assertEquals("ocg_expert_1999", TimelineEngine.getActiveRuleSet(catalog, profile.currentTimelineDate).id);
        assertEquals(40, aiDeck.main.size());
        assertNotNull(catalog.findCard(EXODIA_HEAD));
    }

    @Test
    public void errataDatabaseCoversSeries1To13AndTimelineMilestones() {
        assertTrue("Full OCG errata DB should contain 100+ cards",
                catalog.getErrataRecords().size() >= 100);

        int count1999 = 0;
        for (OcgCardErrata rec : catalog.getErrataRecords()) {
            if (rec.in1999Catalog) count1999++;
        }
        assertTrue("1999 catalog should have 25+ cards with official errata records", count1999 >= 25);

        // 1999-12-20 (Sangan's first errata) must appear in timeline milestones
        List<String> milestones = TimelineEngine.getTimelineMilestones(catalog);
        assertTrue("1999-12-20 Sangan errata milestone must be included",
                milestones.contains("1999-12-20"));

        // Series 3 & Series 10 major errata cards present and resolve by date
        OcgCardErrata.Revision cedV1 = CardErrataEngine.getActiveRevision(catalog, CHAOS_EMPEROR, "2003-04-24");
        OcgCardErrata.Revision cedV2 = CardErrataEngine.getActiveRevision(catalog, CHAOS_EMPEROR, "2015-01-01");
        assertNotNull(cedV1);
        assertNotNull(cedV2);
        assertEquals(1, cedV1.versionIndex);
        assertTrue(cedV2.versionIndex >= 2);

        OcgCardErrata.Revision fwdV1 = CardErrataEngine.getActiveRevision(catalog, FIREWALL_DRAGON, "2017-04-15");
        OcgCardErrata.Revision fwdV2 = CardErrataEngine.getActiveRevision(catalog, FIREWALL_DRAGON, "2021-01-01");
        assertNotNull(fwdV1);
        assertNotNull(fwdV2);
        assertEquals(1, fwdV1.versionIndex);
        assertTrue(fwdV2.versionIndex >= 2);
    }

    @Test
    public void sanganWitchCcvTimeWizardAnd1999CardsAutoSwitchByTimeline() {
        // Sangan: 1999-11-18 (any GY) -> 1999-12-20 (field only) -> 2016-04-01 (HOPT + search lock)
        assertTrue(CardErrataEngine.hasFlag(catalog, SANGAN, "1999-11-18", "SANGAN_ANY_GY"));
        assertTrue(CardErrataEngine.hasFlag(catalog, SANGAN, "1999-12-19", "SANGAN_ANY_GY"));
        assertFalse(CardErrataEngine.hasFlag(catalog, SANGAN, "1999-12-20", "SANGAN_ANY_GY"));
        assertTrue(CardErrataEngine.hasFlag(catalog, SANGAN, "1999-12-20", "SANGAN_FIELD_ONLY"));
        assertFalse(CardErrataEngine.hasFlag(catalog, SANGAN, "1999-12-20", "HOPT"));
        assertTrue(CardErrataEngine.hasFlag(catalog, SANGAN, "2016-04-01", "HOPT"));
        assertTrue(CardErrataEngine.hasFlag(catalog, SANGAN, "2016-04-01", "SEARCH_LOCK"));

        // Witch of the Black Forest: 1999-11-18 (any GY) -> 1999-12-20 (field only, Jump 2000 #3-4) -> 2017-04-01
        assertTrue(CardErrataEngine.hasFlag(catalog, WITCH, "1999-11-18", "WITCH_ANY_GY"));
        assertTrue(CardErrataEngine.hasFlag(catalog, WITCH, "1999-12-19", "WITCH_ANY_GY"));
        assertFalse(CardErrataEngine.hasFlag(catalog, WITCH, "1999-12-20", "WITCH_ANY_GY"));
        assertTrue(CardErrataEngine.hasFlag(catalog, WITCH, "1999-12-20", "WITCH_FIELD_ONLY"));
        assertFalse(CardErrataEngine.hasFlag(catalog, WITCH, "1999-12-20", "HOPT"));
        assertTrue(CardErrataEngine.hasFlag(catalog, WITCH, "2017-04-01", "HOPT"));

        // Crush Card Virus: 1999-07-08 3-turn draw destroy -> 2015-01-01 nerfed
        assertTrue(CardErrataEngine.hasFlag(catalog, CCV, "1999-07-08", "CCV_ORIGINAL_3TURN_DRAW"));
        assertTrue(CardErrataEngine.hasFlag(catalog, CCV, "1999-12-31", "CCV_ORIGINAL_3TURN_DRAW"));
        assertFalse(CardErrataEngine.hasFlag(catalog, CCV, "2015-01-01", "CCV_ORIGINAL_3TURN_DRAW"));
        assertTrue(CardErrataEngine.hasFlag(catalog, CCV, "2015-01-01", "CCV_2015_NERFED"));

        // Time Wizard: 1999-08-26 no OPT -> 2000-09-21 OPT
        assertTrue(CardErrataEngine.hasFlag(catalog, TIME_WIZARD, "1999-08-26", "TIME_WIZARD_NO_OPT"));
        assertFalse(CardErrataEngine.hasFlag(catalog, TIME_WIZARD, "2000-09-21", "TIME_WIZARD_NO_OPT"));

        // Early 1999 text revisions: Fissure & Trap Hole change on 1999-05-05
        assertEquals(1, CardErrataEngine.getActiveRevision(catalog, FISSURE, "1999-02-04").versionIndex);
        assertEquals(2, CardErrataEngine.getActiveRevision(catalog, FISSURE, "1999-05-05").versionIndex);
        assertEquals(1, CardErrataEngine.getActiveRevision(catalog, TRAP_HOLE, "1999-02-04").versionIndex);
        assertEquals(2, CardErrataEngine.getActiveRevision(catalog, TRAP_HOLE, "1999-05-05").versionIndex);

        // Pre-errata script IDs required on 1999-12-31 include Sangan, Witch, CCV, Time Wizard
        List<Integer> preIds = CardErrataEngine.getRequiredPreErrataScriptIds(catalog, "1999-12-31");
        assertTrue(preIds.contains(SANGAN));
        assertTrue(preIds.contains(WITCH));
        assertTrue(preIds.contains(CCV));
        assertTrue(preIds.contains(TIME_WIZARD));
    }

    @Test
    public void allErrataRevisionsHaveCompleteStandaloneChineseDescriptions() {
        assertNotNull(catalog.errataRecords);
        assertTrue("Expected at least 100 errata records", catalog.errataRecords.size() >= 100);
        for (OcgCardErrata rec : catalog.errataRecords) {
            assertNotNull("revisions null for " + rec.cardId, rec.revisions);
            assertFalse("revisions empty for " + rec.cardId, rec.revisions.isEmpty());
            for (OcgCardErrata.Revision rev : rec.revisions) {
                String tag = rec.cardId + " " + rec.nameCn + " v" + rev.versionIndex;
                assertNotNull("descCn null for " + tag, rev.descCn);
                assertTrue("descCn too short for " + tag + ": " + rev.descCn, rev.descCn.length() >= 15);
                assertFalse("descCn must not be diff stub (参考现行版) for " + tag,
                        rev.descCn.contains("参考现行版"));
                assertFalse("descCn must not contain placeholder label (勘误前初版) for " + tag,
                        rev.descCn.contains("勘误前初版"));
                assertFalse("descCn must not contain raw label (勘误后】) for " + tag,
                        rev.descCn.contains("勘误后】"));
                assertFalse("descCn must not contain CR for " + tag, rev.descCn.contains("\r"));
                if (rev.effectiveDate != null && !rev.effectiveDate.isEmpty()) {
                    String expectedPrefix = "【" + rev.effectiveDate.replace("-", ".");
                    assertTrue("descCn date prefix mismatch for " + tag + ": " + rev.descCn,
                            rev.descCn.startsWith(expectedPrefix));
                }
            }
        }

        // Spot-check 2000-04-20 MR cards reported by user (Ameba, Electric Snake, Darkness Approaches)
        RpgCard ameba = catalog.findCard(95174353);
        RpgCard electricSnake = catalog.findCard(11324436);
        RpgCard darknessApproaches = catalog.findCard(80168720);
        assertNotNull(ameba);
        assertNotNull(electricSnake);
        assertNotNull(darknessApproaches);

        String amebaDesc = CardErrataEngine.getEffectiveDescCn(catalog, ameba, "2000-04-20");
        assertTrue(amebaDesc.contains("控制权转移给对方") && amebaDesc.contains("2000"));
        assertFalse(amebaDesc.contains("参考现行版"));

        String snakeDesc = CardErrataEngine.getEffectiveDescCn(catalog, electricSnake, "2000-04-20");
        assertTrue(snakeDesc.contains("从手卡送去墓地") && snakeDesc.contains("抽2张卡"));
        assertFalse(snakeDesc.contains("参考现行版"));

        String darkDesc = CardErrataEngine.getEffectiveDescCn(catalog, darknessApproaches, "2000-04-20");
        assertTrue(darkDesc.startsWith("【2000.04.20 初版】"));
        assertTrue(darkDesc.contains("丢弃2张手卡") && darkDesc.contains("保持原本表示形式变成里侧表示"));
        assertFalse(darkDesc.contains("参考现行版"));
    }

    @Test
    public void tournamentEngineSupportsRandomBracketsAndChampionSettlement() {
        TournamentEngine.setAutoDuelExecutorForTest(
                (cat, nameA, mainA, extraA, styleA, nameB, mainB, extraB, styleB, rule, date, aFirst, rec, rng) -> {
                    assertNotNull(styleA);
                    assertNotNull(styleB);
                    List<cn.garymb.ygomobile.rpg.ai.RpgAiAutoDuelModels.ReplayFrame> frames = new ArrayList<>();
                    frames.add(new cn.garymb.ygomobile.rpg.ai.RpgAiAutoDuelModels.ReplayFrame(
                            0, 1, "开局", nameA, 8000, 8000, 5, 5, 35, 35, null, null, null));
                    frames.add(new cn.garymb.ygomobile.rpg.ai.RpgAiAutoDuelModels.ReplayFrame(
                            1, 5, "决胜", nameA, 5500, 0, 3, 2, 30, 30, null, null, null));
                    return new cn.garymb.ygomobile.rpg.ai.RpgAiAutoDuelModels.DuelResult(
                            true, false, 5500, 0, 5, rule, java.util.Collections.singletonList("真引擎测试对局"),
                            nameA, nameB, styleA, styleB, frames);
                });
        try {
            RpgProfile profile = new RpgProfile();
            profile.currentTimelineDate = "1999-08-26";
            profile.tokens = 50000;
            PackOpeningEngine engine = new PackOpeningEngine(new Random(7L));
            engine.openPacks(profile, catalog.findPack("ocg_starter_box"), 1);
            engine.openPacks(profile, catalog.findPack("ocg_vol4"), 5);
            DeckValidator.autoBuildLegalPlayerDeck(profile, catalog);
            assertEquals(40, profile.activeDeckMain.size());

            // 1) 4-player Shop Cup: player wins Semi + Final -> Champion (+600 tokens)
            TournamentEngine.TournamentBracket b4 =
                    TournamentEngine.createBracket(catalog, profile, 4, new Random(11L));
            assertEquals(4, b4.size);
            assertEquals(1, b4.rounds.size());
            assertEquals(2, b4.rounds.get(0).size());
            assertNotNull(b4.findPendingPlayerMatch());
            for (TournamentEngine.Match m : b4.rounds.get(0)) {
                assertEquals(40, m.p1.deckMain.size());
                assertEquals(40, m.p2.deckMain.size());
                assertNotNull(m.p1.fillStyle);
                assertNotNull(m.p2.fillStyle);
            }

            int tokensBefore = profile.tokens;
            TournamentEngine.recordPlayerMatchResult(
                    catalog, b4, true, "半决赛获胜", null, new Random(12L));
            assertFalse(b4.finished);
            assertEquals(1, b4.currentRound);
            assertNotNull(b4.findPendingPlayerMatch());

            TournamentEngine.recordPlayerMatchResult(
                    catalog, b4, true, "决赛夺冠", null, new Random(13L));
            assertTrue(b4.finished);
            assertTrue(b4.champion.isPlayer);
            assertEquals(600, b4.rewardTokens);
            int claimed = TournamentEngine.claimRewardIfFinished(profile, b4);
            assertEquals(600, claimed);
            assertEquals(tokensBefore + 600, profile.tokens);
            assertEquals(1, profile.tournamentWins);
            assertEquals(1, profile.tournamentsPlayed);
            assertEquals(0, TournamentEngine.claimRewardIfFinished(profile, b4));

            // 2) 8-player Grand Tournament: player loses round 1 -> simulateRemainingToChampion crowns an AI
            TournamentEngine.TournamentBracket b8 =
                    TournamentEngine.createBracket(catalog, profile, 8, new Random(21L));
            assertEquals(8, b8.size);
            assertEquals(4, b8.rounds.get(0).size());
            TournamentEngine.recordPlayerMatchResult(
                    catalog, b8, false, "首轮惜败", null, new Random(22L));
            assertTrue(b8.playerEliminated);
            assertFalse(b8.finished);
            TournamentEngine.simulateRemainingToChampion(
                    catalog, b8, new Random(23L));
            assertTrue(b8.finished);
            assertNotNull(b8.champion);
            assertFalse(b8.champion.isPlayer);
            assertEquals(3, b8.rounds.size());
            assertEquals(120, b8.rewardTokens);
            assertEquals(120, TournamentEngine.claimRewardIfFinished(profile, b8));
            assertEquals(1, profile.tournamentWins);
            assertEquals(2, profile.tournamentsPlayed);

            for (TournamentEngine.Match m : b8.rounds.get(0)) {
                if (!m.involvesPlayer()) {
                    assertNotNull("AI match should have replayReport", m.replayReport);
                    assertTrue("AI match replayReport should have >= 2 frames", m.replayReport.replayFrames.size() >= 2);
                    assertEquals(8000, m.replayReport.replayFrames.get(0).sideALp);
                    assertEquals(8000, m.replayReport.replayFrames.get(0).sideBLp);
                }
            }
        } finally {
            TournamentEngine.setAutoDuelExecutorForTest(null);
        }
    }

    @Test
    public void recentTwentyMatchWinRateTracksRollingWindowPerDateAndOpponent() throws Exception {
        RpgProfile profile = new RpgProfile();
        profile.currentTimelineDate = "1999-02-04";
        List<AiOpponent> opponents = AiDeckGenerator.getDemoOpponents();
        AiOpponent opp0 = opponents.get(0);
        AiOpponent opp1 = opponents.get(1);

        // Initially 0/20
        RpgProfile.RecentMatchStats empty = profile.getRecentStats("1999-02-04", opp0.id);
        assertEquals(0, empty.total);
        assertEquals(0.0, empty.winRatePercent, 0.001);

        // Settle 10 losses followed by 20 wins on 1999-02-04 vs opp0 -> oldest 10 losses must roll out
        for (int i = 0; i < 10; i++) {
            DuelRewardEngine.settle(profile, opp0, false, false);
        }
        for (int i = 0; i < 20; i++) {
            DuelRewardEngine.settle(profile, opp0, true, false);
        }
        RpgProfile.RecentMatchStats allWins = profile.getRecentStats("1999-02-04", opp0.id);
        assertEquals(20, allWins.total);
        assertEquals(20, allWins.wins);
        assertEquals(0, allWins.losses);
        assertEquals(0, allWins.draws);
        assertEquals(100.0, allWins.winRatePercent, 0.001);

        // Add 1 loss and 1 draw -> rolling window keeps last 20 (18W, 1L, 1D => 90.0%)
        DuelRewardEngine.settle(profile, opp0, false, false);
        DuelRewardEngine.settle(profile, opp0, false, true);
        RpgProfile.RecentMatchStats mixed = profile.getRecentStats("1999-02-04", opp0.id);
        assertEquals(20, mixed.total);
        assertEquals(18, mixed.wins);
        assertEquals(1, mixed.losses);
        assertEquals(1, mixed.draws);
        assertEquals(90.0, mixed.winRatePercent, 0.001);

        // Strict isolation across timeline dates and opponents
        assertEquals(0, profile.getRecentStats("1999-03-27", opp0.id).total);
        assertEquals(0, profile.getRecentStats("1999-02-04", opp1.id).total);

        // Record separate match at a later timeline date
        profile.currentTimelineDate = "1999-05-25";
        DuelRewardEngine.settle(profile, opp0, true, false);
        DuelRewardEngine.settle(profile, opp0, false, false);
        RpgProfile.RecentMatchStats mayStats = profile.getRecentStats("1999-05-25", opp0.id);
        assertEquals(2, mayStats.total);
        assertEquals(1, mayStats.wins);
        assertEquals(1, mayStats.losses);
        assertEquals(50.0, mayStats.winRatePercent, 0.001);
        // Earlier date stats remain untouched
        assertEquals(20, profile.getRecentStats("1999-02-04", opp0.id).total);

        // Verify RpgRepository save/load round-trip preserves recentMatchHistory
        java.io.File tempDir = java.nio.file.Files.createTempDirectory("rpg_recent_winrate_test").toFile();
        try {
            cn.garymb.ygomobile.rpg.data.RpgRepository repo = new cn.garymb.ygomobile.rpg.data.RpgRepository(tempDir);
            repo.saveProfile(profile);
            RpgProfile reloaded = repo.loadProfile();
            RpgProfile.RecentMatchStats febReloaded = reloaded.getRecentStats("1999-02-04", opp0.id);
            assertEquals(20, febReloaded.total);
            assertEquals(18, febReloaded.wins);
            assertEquals(1, febReloaded.losses);
            assertEquals(1, febReloaded.draws);
            assertEquals(90.0, febReloaded.winRatePercent, 0.001);
            assertEquals(50.0, reloaded.getRecentStats("1999-05-25", opp0.id).winRatePercent, 0.001);
        } finally {
            for (java.io.File f : tempDir.listFiles() != null ? tempDir.listFiles() : new java.io.File[0]) {
                f.delete();
            }
            tempDir.delete();
        }
    }

    @Test
    public void multiDeckSaveLoadOverwriteDeleteAndPersistence() throws Exception {
        RpgProfile profile = new RpgProfile();
        profile.currentTimelineDate = "1999-03-27";
        profile.activeDeckMain = new ArrayList<>(java.util.Arrays.asList(89631139, 46986414, 53129443));
        profile.activeDeckExtra = new ArrayList<>(java.util.Arrays.asList(23995346));

        // 1. Save deck A
        RpgProfile.SavedDeck deckA = profile.saveCurrentDeck("青眼强攻");
        assertNotNull(deckA);
        assertEquals("青眼强攻", deckA.name);
        assertEquals(3, deckA.main.size());
        assertEquals(1, deckA.extra.size());
        assertEquals("1999-03-27", deckA.savedAtDate);
        assertEquals(deckA.id, profile.activeDeckId);
        assertEquals(1, profile.savedDecks.size());

        // 2. Edit active deck -> must NOT mutate saved deck A (defensive copy)
        profile.activeDeckMain.clear();
        profile.activeDeckMain.add(33396948);
        profile.activeDeckExtra.clear();
        assertEquals(3, profile.findSavedDeck(deckA.id).main.size());

        // 3. Save deck B under a different name
        profile.currentTimelineDate = "1999-05-25";
        RpgProfile.SavedDeck deckB = profile.saveCurrentDeck("封印大法师");
        assertEquals(2, profile.savedDecks.size());
        assertEquals(deckB.id, profile.activeDeckId);
        assertEquals(1, deckB.main.size());
        assertEquals(0, deckB.extra.size());

        // 4. Load deck A -> restores A's cards into active editor
        assertTrue(profile.loadSavedDeck(deckA.id));
        assertEquals(deckA.id, profile.activeDeckId);
        assertEquals(3, profile.activeDeckMain.size());
        assertEquals(1, profile.activeDeckExtra.size());
        assertEquals(Integer.valueOf(89631139), profile.activeDeckMain.get(0));

        // 5. Overwrite deck B with current active deck (or save with same name)
        profile.activeDeckMain.add(55144522);
        assertTrue(profile.overwriteSavedDeck(deckB.id));
        assertEquals(4, profile.findSavedDeck(deckB.id).main.size());
        assertEquals(deckB.id, profile.activeDeckId);

        // Saving with an existing name updates in-place instead of creating a duplicate
        RpgProfile.SavedDeck updatedA = profile.saveCurrentDeck("  青眼强攻  ");
        assertEquals(deckA.id, updatedA.id);
        assertEquals(2, profile.savedDecks.size());
        assertEquals(4, updatedA.main.size());

        // 6. Verify RpgRepository persistence round-trip
        java.io.File tempDir = java.nio.file.Files.createTempDirectory("rpg_saved_decks_test").toFile();
        try {
            cn.garymb.ygomobile.rpg.data.RpgRepository repo = new cn.garymb.ygomobile.rpg.data.RpgRepository(tempDir);
            repo.saveProfile(profile);
            RpgProfile reloaded = repo.loadProfile();
            assertEquals(2, reloaded.savedDecks.size());
            assertEquals(deckA.id, reloaded.activeDeckId);
            assertEquals("青眼强攻", reloaded.findSavedDeck(deckA.id).name);
            assertEquals(4, reloaded.findSavedDeck(deckA.id).main.size());
            assertEquals("封印大法师", reloaded.findSavedDeck(deckB.id).name);

            // 7. Delete deck A -> removes slot & clears activeDeckId, keeps editing buffer intact
            assertTrue(reloaded.deleteSavedDeck(deckA.id));
            assertEquals(1, reloaded.savedDecks.size());
            assertNull(reloaded.activeDeckId);
            assertNull(reloaded.findSavedDeck(deckA.id));
            assertEquals(4, reloaded.activeDeckMain.size());
            assertFalse(reloaded.deleteSavedDeck("non_existent_id"));
        } finally {
            for (java.io.File f : tempDir.listFiles() != null ? tempDir.listFiles() : new java.io.File[0]) {
                f.delete();
            }
            tempDir.delete();
        }
    }

    @Test
    public void timelineDigestTracksAllHistoricalChanges() {
        List<AiOpponent> opps = AiDeckGenerator.getDemoOpponents();

        // 1999-02-04: Vol.1, official rule, initial AI opponents
        TimelineEngine.TimelineDigest d1 = TimelineEngine.buildDigestAtDate(catalog, opps, "1999-02-04");
        assertEquals(1, d1.newPacks.size());
        assertEquals("ocg_vol1", d1.newPacks.get(0).id);
        assertEquals(1, d1.ruleChanges.size());
        assertFalse(d1.aiChanges.isEmpty());

        // 1999-08-26: Tokyo Dome PP1 + Booster 4 + promo events + 1999 first banlist + AI evolutions
        TimelineEngine.TimelineDigest dDome = TimelineEngine.buildDigestAtDate(catalog, opps, "1999-08-26");
        assertTrue(dDome.newPacks.size() >= 2);
        assertFalse(dDome.newEvents.isEmpty());
        assertFalse(dDome.banlistChanges.isEmpty());
        assertFalse(dDome.aiChanges.isEmpty());

        // 1999-12-20: Sangan & Witch of the Black Forest official Jump 2000 #3-4 ruling errata
        TimelineEngine.TimelineDigest dErrata = TimelineEngine.buildDigestAtDate(catalog, opps, "1999-12-20");
        assertEquals("1999-12-20 must surface both Sangan and Witch errata", 2, dErrata.errataChanges.size());
        assertEquals(26202165, dErrata.errataChanges.get(0).errata.cardId);
        assertEquals(78010363, dErrata.errataChanges.get(1).errata.cardId);

        // Forward multi-month transition 1999-03-27 -> 1999-05-27 aggregates Expert Rule + Booster 2 + Vol.3 + AI changes
        TimelineEngine.TimelineDigest range = TimelineEngine.buildDigestForTransition(
                catalog, opps, "1999-03-27", "1999-05-27");
        assertTrue(range.isRange);
        assertEquals(1, range.ruleChanges.size());
        assertEquals("ocg_expert_1999", range.ruleChanges.get(0).id);
        assertTrue(range.newPacks.size() >= 2);
        assertFalse(range.aiChanges.isEmpty());
        assertTrue(range.buildShortSummary().contains("规则变更"));

        // Backward transition 1999-08-26 -> 1999-05-05 shows exact events at 1999-05-05
        TimelineEngine.TimelineDigest back = TimelineEngine.buildDigestForTransition(
                catalog, opps, "1999-08-26", "1999-05-05");
        assertFalse(back.isRange);
        assertEquals(1, back.ruleChanges.size());
    }

    @Test
    public void timelineEventDatesStepperAndYearMonthHelpersWork() {
        List<AiOpponent> opps = AiDeckGenerator.getDemoOpponents();
        List<String> eventDates = TimelineEngine.getTimelineEventDates(catalog, opps);
        assertFalse(eventDates.isEmpty());
        assertEquals("1999-02-04", eventDates.get(0));
        // Empty filler date 1999-12-31 has no OCG events and must NOT appear in event-only picker
        assertFalse("1999-12-31 has no events and should not be selectable", eventDates.contains("1999-12-31"));
        assertTrue("1999-12-20 Sangan errata must be selectable", eventDates.contains("1999-12-20"));

        // Every returned event date must actually have >= 1 real historical change
        for (String d : eventDates) {
            TimelineEngine.TimelineDigest digest = TimelineEngine.buildDigestAtDate(catalog, opps, d);
            assertTrue("Event date " + d + " must have at least 1 change", digest.getTotalChangeCount() > 0);
        }

        // Prev / Next stepper navigation
        assertNull(TimelineEngine.getPreviousEventDate(eventDates, eventDates.get(0)));
        assertEquals(eventDates.get(1), TimelineEngine.getNextEventDate(eventDates, eventDates.get(0)));
        assertEquals(eventDates.get(0), TimelineEngine.getPreviousEventDate(eventDates, eventDates.get(1)));
        assertNull(TimelineEngine.getNextEventDate(eventDates, eventDates.get(eventDates.size() - 1)));
        // Even if an old save sits on a non-event date (e.g., 2000-12-31), prev cleanly lands on the latest event
        assertEquals(eventDates.get(eventDates.size() - 1),
                TimelineEngine.getPreviousEventDate(eventDates, "2000-12-31"));

        // Year & Month grouping helpers
        List<String> years = TimelineEngine.getEventYears(eventDates);
        assertEquals(2, years.size());
        assertEquals("1999", years.get(0));
        assertEquals("2000", years.get(1));
        List<String> months = TimelineEngine.getEventMonthsForYear(eventDates, "1999");
        assertTrue(months.contains("02"));
        assertTrue(months.contains("03"));
        assertTrue(months.contains("08"));
        assertTrue(months.contains("12"));
        assertFalse("January 1999 had no OCG events", months.contains("01"));
        assertFalse("April 1999 had no OCG events", months.contains("04"));
        List<String> months2000 = TimelineEngine.getEventMonthsForYear(eventDates, "2000");
        assertTrue(months2000.contains("01"));
        assertTrue(months2000.contains("04"));
        assertTrue(months2000.contains("07"));
        assertTrue(months2000.contains("09"));
        assertTrue(months2000.contains("12"));
    }

    @Test
    public void canonDuels1999LoadReconstruct40CardsHaveAvatarsAndRegisterTimelineDates() {
        List<cn.garymb.ygomobile.rpg.model.OcgCanonDuel> duels = catalog.getCanonDuels();
        assertEquals("Should contain all 19 Anime/Movie 1999~2000 canon duels", 19, duels.size());

        File avatarsDir = new File("src/main/assets/rpg/avatars");
        List<String> eventDates = TimelineEngine.getTimelineEventDates(catalog, AiDeckGenerator.getDemoOpponents());

        // Exact Japanese theatrical release / TV Tokyo broadcast dates must register as timeline events
        String[] expectedUnlockDates = {
                "1999-03-06",
                "2000-04-18", "2000-04-25", "2000-05-16", "2000-05-23", "2000-05-30",
                "2000-06-20", "2000-07-04", "2000-07-11", "2000-08-01", "2000-08-08",
                "2000-08-22", "2000-09-12", "2000-10-03", "2000-10-10", "2000-10-24",
                "2000-11-14", "2000-11-28", "2000-12-12"
        };
        for (String d : expectedUnlockDates) {
            assertTrue("Canon duel broadcast/release date " + d + " must be registered as a timeline event date",
                    eventDates.contains(d));
            TimelineEngine.TimelineDigest digest = TimelineEngine.buildDigestAtDate(
                    catalog, AiDeckGenerator.getDemoOpponents(), d);
            assertFalse("TimelineDigest at " + d + " must include canon duel(s)",
                    digest.newCanonDuels.isEmpty());
        }

        // Verify progressive unlocking across 1999~2000 (0 on Vol.1 launch day, 1 Movie in 1999, 19 total by end of 2000)
        assertEquals("No canon duel should unlock prematurely on 1999-02-04",
                0, TimelineEngine.getAvailableCanonDuels(catalog, "1999-02-04").size());
        assertEquals("1999 Movie duel unlocks on 1999-03-06",
                1, TimelineEngine.getAvailableCanonDuels(catalog, "1999-03-06").size());
        assertEquals("1 Movie duel should unlock by 1999-12-31",
                1, TimelineEngine.getAvailableCanonDuels(catalog, "1999-12-31").size());
        assertEquals("DM Ep.1 unlocks on 2000-04-18",
                2, TimelineEngine.getAvailableCanonDuels(catalog, "2000-04-18").size());
        assertEquals("All 19 Anime/Movie duels should unlock by 2000-12-31",
                19, TimelineEngine.getAvailableCanonDuels(catalog, "2000-12-31").size());

        // Verify exact-date-only query (used by Canon Duels tab so players only battle on exact broadcast/release dates)
        assertEquals(0, TimelineEngine.getCanonDuelsOnDate(catalog, "1999-02-04").size());
        assertEquals(1, TimelineEngine.getCanonDuelsOnDate(catalog, "1999-03-06").size());
        assertEquals("Later date without its own canon duel must NOT carry over earlier duels",
                0, TimelineEngine.getCanonDuelsOnDate(catalog, "1999-03-07").size());
        assertEquals(1, TimelineEngine.getCanonDuelsOnDate(catalog, "2000-04-18").size());
        assertEquals(1, TimelineEngine.getCanonDuelsOnDate(catalog, "2000-07-11").size());
        assertEquals(1, TimelineEngine.getCanonDuelsOnDate(catalog, "2000-10-10").size());
        assertEquals(1, TimelineEngine.getCanonDuelsOnDate(catalog, "2000-12-12").size());
        assertEquals("Year-end non-canon date must show 0 exact-day duels",
                0, TimelineEngine.getCanonDuelsOnDate(catalog, "2000-12-31").size());
        java.util.Set<String> canonDates = TimelineEngine.getCanonDuelDates(catalog);
        assertEquals(19, canonDates.size());
        for (String d : expectedUnlockDates) {
            assertTrue("Calendar canon date set must include " + d, canonDates.contains(d));
        }

        // Verify Anime/Movie-only policy, exact broadcast-date alignment (timelineDate == originalDate),
        // ascending chronological order, 40-card deck reconstruction, and bundled avatars
        String prevDate = "";
        for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel duel : duels) {
            assertNotNull(duel.id);
            assertTrue("Canon duels must be Anime or Movie only (no manga): " + duel.id + " (" + duel.mediaType + ")",
                    "DM_ANIME".equals(duel.mediaType) || "MOVIE".equals(duel.mediaType));
            assertEquals("duel.timelineDate must equal exact broadcast/release originalDate: " + duel.id,
                    duel.originalDate, duel.timelineDate);
            assertTrue("Broadcast/release date must be within 1999-02-04..2000-12-31: " + duel.id,
                    duel.timelineDate.compareTo("1999-02-04") >= 0
                            && duel.timelineDate.compareTo("2000-12-31") <= 0);
            assertTrue("Canon duels must be sorted ascending by timelineDate: " + duel.id,
                    duel.timelineDate.compareTo(prevDate) >= 0);
            prevDate = duel.timelineDate;

            assertNotNull("coreCardIds must be defined for " + duel.id, duel.coreCardIds);
            assertFalse("coreCardIds must be non-empty for " + duel.id, duel.coreCardIds.isEmpty());
            for (Integer coreId : duel.coreCardIds) {
                assertNotNull("Core card " + coreId + " in " + duel.id + " must resolve via findCardOrCanon",
                        catalog.findCardOrCanon(coreId));
            }

            assertNotNull(duel.sideA);
            assertNotNull(duel.sideB);
            cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DuelSide[] sides = {duel.sideA, duel.sideB};
            for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DuelSide side : sides) {
                assertTrue("AI fillStyle must be registered in SUPPORTED_STYLES: " + side.fillStyle,
                        cn.garymb.ygomobile.rpg.ai.RpgAiStrategy.SUPPORTED_STYLES.contains(side.fillStyle));
                File avatarFile = new File(avatarsDir, side.avatarId + ".webp");
                assertTrue("Missing bundled character avatar: " + avatarFile.getPath(),
                        avatarFile.exists() && avatarFile.length() > 1000);

                cn.garymb.ygomobile.rpg.engine.CanonDuelDeckBuilder.BuiltCanonDeck built =
                        cn.garymb.ygomobile.rpg.engine.CanonDuelDeckBuilder.buildDeck(catalog, duel, side, duel.timelineDate);
                assertEquals("Reconstructed canon deck must be exactly 40 cards: " + duel.id + "/" + side.characterName,
                        40, built.main.size());
                // 100% of canon cards must be preserved (including future anime cards via findCardOrCanon)
                for (Integer cid : side.canonCardIds) {
                    RpgCard meta = catalog.findCardOrCanon(cid);
                    assertNotNull("Missing card metadata for canon card " + cid, meta);
                    assertFalse("Main canon card must not be Extra Deck: " + cid, meta.isExtraDeckCard());
                    assertTrue("Canon card must be preserved in main deck: " + cid, built.main.contains(cid));
                }
                for (Integer eid : side.canonExtraIds) {
                    assertNotNull("Missing extra card metadata " + eid, catalog.findCardOrCanon(eid));
                    assertTrue("Canon extra card must be preserved: " + eid, built.extra.contains(eid));
                }
                assertFalse("canonCardIds should be populated for visual deck tagging", built.canonCardIds.isEmpty());
                for (Integer cid : side.canonCardIds) {
                    assertTrue("canonCardIds must include canon main card " + cid, built.canonCardIds.contains(cid));
                }
                for (Integer eid : side.canonExtraIds) {
                    assertTrue("canonCardIds must include canon extra card " + eid, built.canonCardIds.contains(eid));
                }
                // Main deck must never contain Extra Deck cards, and every padded filler card must be released <= duel.timelineDate
                for (Integer mid : built.main) {
                    RpgCard mc = catalog.findCardOrCanon(mid);
                    assertNotNull("Every built main card must have metadata: " + mid, mc);
                    assertFalse("Main deck must not contain Extra Deck card: " + mid, mc.isExtraDeckCard());
                    if (!built.canonCardIds.contains(mid)) {
                        assertTrue("Padded filler card " + mid + " must be released <= " + duel.timelineDate,
                                TimelineEngine.isCardReleased(catalog, mid, duel.timelineDate));
                    }
                }
            }
        }

        // Verify post-2000 future canon cards (e.g. Dark Sage 92377303, Copycat 88032456) never leak into 1999~2000 shop catalog
        assertNull("Post-2000 Dark Sage (92377303) must NOT leak into 1999~2000 shop catalog", catalog.findCard(92377303));
        assertNotNull("Post-2000 Dark Sage (92377303) must resolve via findCardOrCanon", catalog.findCardOrCanon(92377303));
        assertNull("Post-2000 Copycat (88032456) must NOT leak into 1999~2000 shop catalog", catalog.findCard(88032456));
        assertNotNull("Post-2000 Copycat (88032456) must resolve via findCardOrCanon", catalog.findCardOrCanon(88032456));
    }

    @Test
    public void canonDuelsHaveEmpiricalWinRateEloAndTierBenchmarks() {
        List<cn.garymb.ygomobile.rpg.model.OcgCanonDuel> duels = catalog.getCanonDuels();
        assertEquals(19, duels.size());
        java.util.Set<String> validTiers = new java.util.HashSet<>(java.util.Arrays.asList("S", "A", "B", "C", "D"));
        for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel duel : duels) {
            assertTrue("Side A must have benchmark stats: " + duel.id, duel.sideA.hasBenchmarkStats());
            assertTrue("Side B must have benchmark stats: " + duel.id, duel.sideB.hasBenchmarkStats());
            double wrA = duel.sideA.headToHeadWinRate;
            double wrB = duel.sideB.headToHeadWinRate;
            assertTrue("Win rates must be balanced within 1/3..2/3 [33.3%, 66.7%]: " + duel.id
                            + " (A=" + wrA + "%, B=" + wrB + "%)",
                    wrA >= 33.3 && wrA <= 66.7 && wrB >= 33.3 && wrB <= 66.7);
            assertEquals("Side A + Side B H2H win rates must sum to 100%: " + duel.id, 100.0, wrA + wrB, 0.2);
            assertTrue("Side A Elo must be reasonable (500..2500): " + duel.id,
                    duel.sideA.eraBenchmarkElo >= 500 && duel.sideA.eraBenchmarkElo <= 2500);
            assertTrue("Side B Elo must be reasonable (500..2500): " + duel.id,
                    duel.sideB.eraBenchmarkElo >= 500 && duel.sideB.eraBenchmarkElo <= 2500);
            assertTrue("Side A tier must be S/A/B/C/D: " + duel.sideA.eraBenchmarkTier,
                    validTiers.contains(duel.sideA.eraBenchmarkTier));
            assertTrue("Side B tier must be S/A/B/C/D: " + duel.sideB.eraBenchmarkTier,
                    validTiers.contains(duel.sideB.eraBenchmarkTier));
        }
        assertEquals("#F43F5E", cn.garymb.ygomobile.rpg.model.OcgCanonDuel.getTierColorHex("S"));
        assertEquals("#F59E0B", cn.garymb.ygomobile.rpg.model.OcgCanonDuel.getTierColorHex("A"));
        assertEquals("#38BDF8", cn.garymb.ygomobile.rpg.model.OcgCanonDuel.getTierColorHex("B"));
        assertEquals("#34D399", cn.garymb.ygomobile.rpg.model.OcgCanonDuel.getTierColorHex("C"));
        assertEquals("#94A3B8", cn.garymb.ygomobile.rpg.model.OcgCanonDuel.getTierColorHex("D"));
    }

    @Test
    public void profileCanonDuelClearTrackingWorks() {
        RpgProfile p = new RpgProfile();
        String duelId = "canon_1999_03_06_movie_yugi_kaiba";
        assertEquals(0, p.getCanonDuelClearedCount(duelId));
        assertFalse(p.isCanonDuelModeCleared(duelId, RpgProfile.CANON_MODE_ROLE_A));

        p.recordCanonDuelClear(duelId, RpgProfile.CANON_MODE_ROLE_A);
        p.recordCanonDuelClear(duelId, RpgProfile.CANON_MODE_ROLE_A); // duplicate idempotent
        assertTrue(p.isCanonDuelModeCleared(duelId, RpgProfile.CANON_MODE_ROLE_A));
        assertFalse(p.isCanonDuelModeCleared(duelId, RpgProfile.CANON_MODE_ROLE_B));
        assertEquals(1, p.getCanonDuelClearedCount(duelId));

        p.recordCanonDuelClear(duelId, RpgProfile.CANON_MODE_ROLE_B);
        p.recordCanonDuelClear(duelId, RpgProfile.CANON_MODE_OWN_VS_A);
        p.recordCanonDuelClear(duelId, RpgProfile.CANON_MODE_OWN_VS_B);
        assertEquals(4, p.getCanonDuelClearedCount(duelId));
    }

    @Test
    public void profileTabOrderNormalizationAndPersistenceWorks() {
        RpgProfile p = new RpgProfile();
        // Empty saved tabOrder defaults to [0, 1, ..., 8]
        List<Integer> def = p.getNormalizedTabOrder(9);
        assertEquals(9, def.size());
        for (int i = 0; i < 9; i++) {
            assertEquals(Integer.valueOf(i), def.get(i));
        }

        // Reorder tabs (e.g., move Canon Duels 8 and AI Duel 4 to the front)
        p.setTabOrder(java.util.Arrays.asList(8, 4, 0, 1, 2, 3, 5, 6, 7), 9);
        List<Integer> custom = p.getNormalizedTabOrder(9);
        assertEquals(Integer.valueOf(8), custom.get(0));
        assertEquals(Integer.valueOf(4), custom.get(1));
        assertEquals(Integer.valueOf(0), custom.get(2));
        assertEquals(9, custom.size());

        // Sanitize duplicates, nulls, out-of-range IDs, and append any newly added tabs
        p.tabOrder = new java.util.ArrayList<>(java.util.Arrays.asList(8, 8, -1, 99, null, 3));
        List<Integer> sanitized = p.getNormalizedTabOrder(9);
        assertEquals(9, sanitized.size());
        assertEquals(Integer.valueOf(8), sanitized.get(0));
        assertEquals(Integer.valueOf(3), sanitized.get(1));
        assertEquals(Integer.valueOf(0), sanitized.get(2));
        assertEquals(Integer.valueOf(7), sanitized.get(8));
    }

    @Test
    public void roundRobinLeaguePairsAllUnlockedAisAndPlayerDeckAndSortsByWins() {
        String date = "1999-07-08";
        OcgRuleSet rule = TimelineEngine.getActiveRuleSet(catalog, date);
        AiOpponent sampleOpp = AiDeckGenerator.getDemoOpponents().get(0);
        AiDeckGenerator.GeneratedAiDeck playerDeck =
                AiDeckGenerator.generateDeck(catalog, sampleOpp, date, new Random(7L));

        List<cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant> parts =
                cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.buildParticipants(
                        catalog, date, rule, true, "测试自组",
                        playerDeck.main, playerDeck.extra, new Random(42L));

        // 1999-07-08 has 8 active AI opponents (ai_shop_regular retired after 1999-05-05) + 1 player deck = 9 participants
        assertEquals(9, parts.size());
        assertTrue(parts.get(0).isPlayer);
        for (cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant p : parts) {
            assertEquals("Each contestant must have 40-card main deck", 40, p.main.size());
        }

        // Deterministic executor: higher id rank wins so standings order is predictable
        final java.util.Map<String, Integer> power = new java.util.HashMap<>();
        for (int i = 0; i < parts.size(); i++) {
            power.put(parts.get(i).id, i * 10);
        }
        power.put("player_deck", 999); // Player deck strongest -> must finish #1 with 100% win rate!

        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.LeagueResult res =
                cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.runRoundRobin(
                        parts, rule, date, 5,
                        (a, b, r, d, aFirst, rng) -> {
                            boolean aWon = power.get(a.id) > power.get(b.id);
                            return new cn.garymb.ygomobile.rpg.ai.RpgAiAutoDuelModels.DuelResult(
                                    aWon, false, aWon ? 8000 : 0, aWon ? 0 : 8000, 6, r,
                                    java.util.Collections.emptyList(), a.name, b.name, a.style, b.style, null);
                        },
                        null, null, new Random(99L));

        assertFalse(res.cancelled);
        assertEquals(36, res.totalPairs);
        assertEquals(36, res.completedPairs);
        assertEquals(180, res.totalGames);
        assertEquals(180, res.completedGames);
        assertEquals("player_deck", res.standings.get(0).id);
        assertEquals(40, res.standings.get(0).wins);
        assertEquals(100.0, res.standings.get(0).getWinRatePercent(), 0.01);

        // Standings must be monotonically non-increasing by wins
        for (int i = 1; i < res.standings.size(); i++) {
            assertTrue("Standings must be sorted by wins desc",
                    res.standings.get(i - 1).wins >= res.standings.get(i).wins);
            assertEquals("Every contestant plays (N-1)*5 = 40 games", 40, res.standings.get(i).gamesPlayed);
        }
        assertTrue(res.formatPlainTextReport().contains("全环境 AI 循环赛排行榜"));

        // Verify mid-run cancellation stops immediately
        List<cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant> cancelParts =
                cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.buildParticipants(
                        catalog, date, rule, false, null, null, null, new Random(1L));
        java.util.concurrent.atomic.AtomicBoolean cancelFlag = new java.util.concurrent.atomic.AtomicBoolean(false);
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.LeagueResult cancelledRes =
                cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.runRoundRobin(
                        cancelParts, rule, date, 5,
                        (a, b, r, d, aFirst, rng) -> new cn.garymb.ygomobile.rpg.ai.RpgAiAutoDuelModels.DuelResult(
                                true, false, 8000, 0, 5, r,
                                java.util.Collections.emptyList(), a.name, b.name, a.style, b.style, null),
                        (done, tot, doneP, totP, lbl) -> {
                            if (done >= 7) cancelFlag.set(true);
                        },
                        cancelFlag, new Random(2L));
        assertTrue(cancelledRes.cancelled);
        assertEquals(7, cancelledRes.completedGames);
    }

    @Test
    public void swissLadderAndBradleyTerryEloScaleAndRespectOpponentStrength() {
        // 1) Scaling verification: O(N log N) Swiss rounds at 2 games/pair (1 first + 1 second)
        assertEquals(2, cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.DEFAULT_SWISS_GAMES_PER_PAIR);
        assertEquals(4, cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.DEFAULT_SWISS_APPEND_ROUNDS);
        assertEquals(18, cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.recommendedSwissRounds(10));
        assertEquals(18, cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.recommendedSwissRounds(14));
        assertEquals(21, cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.recommendedSwissRounds(30));

        // 1b) Global Minimum-Weight Matching beats top-down greedy (never strands tail pairs in forced rematches)
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant pA =
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant("pA", "A", "", false, null, null, "GOOD_STUFF");
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant pB =
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant("pB", "B", "", false, null, null, "GOOD_STUFF");
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant pC =
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant("pC", "C", "", false, null, null, "GOOD_STUFF");
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant pD =
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant("pD", "D", "", false, null, null, "GOOD_STUFF");
        pA.eloRating = 1800; pB.eloRating = 1790; pC.eloRating = 1500; pD.eloRating = 1490;
        java.util.Map<String, Integer> meetMap = new java.util.HashMap<>();
        meetMap.put("pC|pD", 1); // C & D already met -> greedy pairs (A,B) forcing C vs D rematch!
        List<cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant[]> optPairs =
                cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.pairRoundGloballyOptimal(
                        java.util.Arrays.asList(pA, pB, pC, pD), meetMap);
        assertEquals(2, optPairs.size());
        for (cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant[] pair : optPairs) {
            boolean isCD = ("pC".equals(pair[0].id) && "pD".equals(pair[1].id))
                    || ("pD".equals(pair[0].id) && "pC".equals(pair[1].id));
            assertFalse("Global min-weight matching MUST avoid forcing C vs D rematch when zero-rematch exists", isCD);
        }

        // 2) Full 1999-12-31 field (11 active AIs + player = 12 contestants; ai_tokyo_dome & ai_shop_regular retired):
        //    18 rounds * 6 pairs * 2 games = 216 games (100% full opponent coverage + close-Elo tie-breaker rounds!)
        String date = "1999-12-31";
        OcgRuleSet rule = TimelineEngine.getActiveRuleSet(catalog, date);
        AiDeckGenerator.GeneratedAiDeck playerDeck =
                AiDeckGenerator.generateDeck(catalog, AiDeckGenerator.getDemoOpponents().get(0), date, new Random(5L));
        List<cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant> parts =
                cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.buildParticipants(
                        catalog, date, rule, true, "测试天梯", playerDeck.main, playerDeck.extra, new Random(11L));
        assertEquals(12, parts.size());

        final java.util.Map<String, Integer> trueRank = new java.util.HashMap<>();
        for (int i = 0; i < parts.size(); i++) {
            trueRank.put(parts.get(i).id, i * 100);
        }
        trueRank.put("player_deck", 9999);

        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.DuelExecutor exec =
                (a, b, r, d, aFirst, rng) -> {
                    boolean aWon = trueRank.get(a.id) > trueRank.get(b.id);
                    return new cn.garymb.ygomobile.rpg.ai.RpgAiAutoDuelModels.DuelResult(
                            aWon, false, aWon ? 8000 : 0, aWon ? 0 : 8000, 7, r,
                            java.util.Collections.emptyList(), a.name, b.name, a.style, b.style, null);
                };

        int recRounds = cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.recommendedSwissRounds(parts.size());
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.LeagueResult swiss =
                cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.runSwissLadder(
                        parts, rule, date, recRounds,
                        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.DEFAULT_SWISS_GAMES_PER_PAIR,
                        0, 0L, exec, null, null, new Random(77L));

        assertTrue(swiss.isSwissMode());
        assertEquals(18, swiss.roundsPlayed);
        assertEquals(216, swiss.completedGames);
        assertEquals("player_deck", swiss.standings.get(0).id);
        assertTrue("Top undefeated contestant must have Elo >= 1620 (S tier)",
                swiss.standings.get(0).eloRating >= 1620);
        assertEquals("S", swiss.standings.get(0).getTierLabel());
        assertTrue("Standings must be sorted by Elo descending",
                swiss.standings.get(0).eloRating > swiss.standings.get(swiss.standings.size() - 1).eloRating);
        // With 18 rounds of 2 games/pair + global min-weight matching on N=12, EVERY pair MUST have met!
        for (cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant p : swiss.standings) {
            assertEquals("Every contestant in 12-player 18-round Swiss MUST face all 11 distinct opponents",
                    11, p.headToHead.size());
        }
        int midSeBefore = swiss.standings.get(6).eloStdError;
        assertTrue("Mid-field Elo standard error must be reasonable (>0 and <120)",
                midSeBefore > 0 && midSeBefore < 120);

        // 3) Append 4 more Swiss rounds incrementally -> accumulates from 216 -> 264 games
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.LeagueResult extended =
                cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.runSwissLadder(
                        new java.util.ArrayList<>(swiss.standings), rule, date,
                        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.DEFAULT_SWISS_APPEND_ROUNDS,
                        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.DEFAULT_SWISS_GAMES_PER_PAIR,
                        swiss.roundsPlayed, swiss.elapsedMs, exec, null, null, new Random(88L));
        assertEquals(22, extended.roundsPlayed);
        assertEquals(264, extended.completedGames);
        assertEquals("player_deck", extended.standings.get(0).id);
        assertTrue("Appending rounds keeps positive Elo SE",
                extended.standings.get(6).eloStdError > 0);
        assertTrue(extended.formatPlainTextReport().contains("Bradley-Terry"));
        assertTrue(extended.formatPlainTextReport().contains("±"));

        // 3b) Multiple player decks (active + saved decks) can enter the same ladder with unique IDs & styles
        AiDeckGenerator.GeneratedAiDeck savedExodia =
                AiDeckGenerator.generateDeck(catalog, AiDeckGenerator.getDemoOpponents().get(10), date, new Random(6L));
        List<cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.PlayerDeckEntry> multiEntries = java.util.Arrays.asList(
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.PlayerDeckEntry(
                        "player_deck", "我的卡组", "当前编辑", playerDeck.main, playerDeck.extra),
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.PlayerDeckEntry(
                        "player_saved_1", "自组 · 老艾收藏", "已存卡组", savedExodia.main, savedExodia.extra),
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.PlayerDeckEntry(
                        "player_saved_2", "自组 · 凡骨二号", "已存卡组", playerDeck.main, playerDeck.extra)
        );
        List<cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant> multiParts =
                cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.buildParticipants(
                        catalog, date, rule, multiEntries, new Random(19L));
        assertEquals("11 active AIs + 3 player decks = 14 contestants", 14, multiParts.size());
        int playerCount = 0;
        for (cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant mp : multiParts) {
            if (mp.isPlayer) playerCount++;
        }
        assertEquals(3, playerCount);
        assertEquals("player_deck", multiParts.get(0).id);
        assertEquals("player_saved_1", multiParts.get(1).id);
        assertEquals("EXODIA_DRAW", multiParts.get(1).style);
        assertEquals("player_saved_2", multiParts.get(2).id);

        // 4) Strength-of-Schedule proof: MidStrong (50% vs Boss & Mid) MUST outrank MidWeak (50% vs Mid & Dummy)
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant boss =
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant("boss", "Boss", "", false, null, null, "GOOD_STUFF");
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant midStrong =
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant("midS", "MidStrong", "", false, null, null, "GOOD_STUFF");
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant midBridge =
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant("midB", "MidBridge", "", false, null, null, "GOOD_STUFF");
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant midWeak =
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant("midW", "MidWeak", "", false, null, null, "GOOD_STUFF");
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant dummy =
                new cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant("dummy", "Dummy", "", false, null, null, "GOOD_STUFF");

        // Boss crushes MidBridge 5-0, edges MidStrong 3-2
        boss.headToHead.put("midB", new int[]{5, 0, 0}); boss.wins += 5; boss.gamesPlayed += 5;
        midBridge.headToHead.put("boss", new int[]{0, 5, 0}); midBridge.losses += 5; midBridge.gamesPlayed += 5;
        boss.headToHead.put("midS", new int[]{3, 2, 0}); boss.wins += 3; boss.losses += 2; boss.gamesPlayed += 5;
        midStrong.headToHead.put("boss", new int[]{2, 3, 0}); midStrong.wins += 2; midStrong.losses += 3; midStrong.gamesPlayed += 5;
        // MidStrong beats MidBridge 3-2 -> MidStrong total = 5-5 (50%)
        midStrong.headToHead.put("midB", new int[]{3, 2, 0}); midStrong.wins += 3; midStrong.losses += 2; midStrong.gamesPlayed += 5;
        midBridge.headToHead.put("midS", new int[]{2, 3, 0}); midBridge.wins += 2; midBridge.losses += 3; midBridge.gamesPlayed += 5;
        // MidBridge beats MidWeak 3-2, MidWeak beats Dummy 3-2 -> MidWeak total = 5-5 (50%)
        midBridge.headToHead.put("midW", new int[]{3, 2, 0}); midBridge.wins += 3; midBridge.losses += 2; midBridge.gamesPlayed += 5;
        midWeak.headToHead.put("midB", new int[]{2, 3, 0}); midWeak.wins += 2; midWeak.losses += 3; midWeak.gamesPlayed += 5;
        midWeak.headToHead.put("dummy", new int[]{3, 2, 0}); midWeak.wins += 3; midWeak.losses += 2; midWeak.gamesPlayed += 5;
        dummy.headToHead.put("midW", new int[]{2, 3, 0}); dummy.wins += 2; dummy.losses += 3; dummy.gamesPlayed += 5;
        // MidBridge crushes Dummy 5-0 so Boss >> MidStrong > MidBridge > MidWeak > Dummy
        midBridge.headToHead.put("dummy", new int[]{5, 0, 0}); midBridge.wins += 5; midBridge.gamesPlayed += 5;
        dummy.headToHead.put("midB", new int[]{0, 5, 0}); dummy.losses += 5; dummy.gamesPlayed += 5;

        List<cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant> sosList =
                java.util.Arrays.asList(boss, midStrong, midBridge, midWeak, dummy);
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.computeBradleyTerryElo(sosList);

        assertEquals("Both MidStrong and MidWeak have 50% raw win rate",
                midStrong.getWinRatePercent(), midWeak.getWinRatePercent(), 0.01);
        assertTrue("Bradley-Terry Elo must rank MidStrong (" + midStrong.eloRating
                        + ") strictly above MidWeak (" + midWeak.eloRating + ") due to stronger opponents!",
                midStrong.eloRating > midWeak.eloRating);
        assertTrue("MidStrong avgOpponentElo (" + midStrong.avgOpponentElo
                        + ") must exceed MidWeak avgOpponentElo (" + midWeak.avgOpponentElo + ")",
                midStrong.avgOpponentElo > midWeak.avgOpponentElo);

        // 5) Doubling games per pairing strictly shrinks Elo standard error (±SE)
        int seBefore2x = midStrong.eloStdError;
        for (cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant p : sosList) {
            p.wins *= 2;
            p.losses *= 2;
            p.gamesPlayed *= 2;
            for (int[] h : p.headToHead.values()) {
                h[0] *= 2;
                h[1] *= 2;
            }
        }
        cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.computeBradleyTerryElo(sosList);
        assertTrue("Doubling games must strictly shrink Elo SE (" + midStrong.eloStdError
                        + " < " + seBefore2x + ")",
                midStrong.eloStdError < seBefore2x);
    }

    @Test
    public void historicalLuaBuilderGeneratesPreErrataCrushCardVirusAndSanganScripts() {
        OcgRuleSet rule1999 = TimelineEngine.getActiveRuleSet(catalog, "1999-07-08");
        String lua199907 = cn.garymb.ygomobile.rpg.engine.RpgHistoricalLuaBuilder.buildScript(rule1999, "1999-07-08");

        // 1999-07-08 MUST override c57728570 with 3-opponent-turn draw destruction and NO 2015 damage-0 nerf!
        assertTrue("Must define c57728570 table before newCard", lua199907.contains("c57728570={}"));
        assertTrue("Must register EVENT_DRAW 3-turn opponent check",
                lua199907.contains("e1:SetCode(EVENT_DRAW)")
                        && lua199907.contains("RESET_PHASE+PHASE_END+RESET_OPPO_TURN,3"));
        assertFalse("Must NOT contain 2015 nerfed EFFECT_CHANGE_DAMAGE zero-damage penalty",
                lua199907.contains("EFFECT_CHANGE_DAMAGE"));

        // 1999-11-18 ~ 1999-12-19: Sangan & Witch trigger from ANY zone (no LOCATION_ONFIELD condition)
        String luaPreErrataSangan = cn.garymb.ygomobile.rpg.engine.RpgHistoricalLuaBuilder.buildScript(rule1999, "1999-12-16");
        assertTrue(luaPreErrataSangan.contains("c26202165={}"));
        assertTrue(luaPreErrataSangan.contains("c78010363={}"));
        assertFalse("Pre-1999-12-20 Sangan/Witch must NOT restrict to LOCATION_ONFIELD",
                luaPreErrataSangan.contains("IsPreviousLocation(LOCATION_ONFIELD)"));

        // 1999-12-20+: Sangan & Witch restrict to LOCATION_ONFIELD, still without 2016/2017 HOPT/search lock
        String luaPost1stErrata = cn.garymb.ygomobile.rpg.engine.RpgHistoricalLuaBuilder.buildScript(rule1999, "1999-12-20");
        assertTrue("Post-1999-12-20 Sangan/Witch must check LOCATION_ONFIELD",
                luaPost1stErrata.contains("IsPreviousLocation(LOCATION_ONFIELD)"));
        assertFalse("1999-12-20 Sangan/Witch must NOT have 2016/2017 EFFECT_CANNOT_ACTIVATE lock",
                luaPost1stErrata.contains("EFFECT_CANNOT_ACTIVATE"));

        // 1999-07-08 also restores pre-2014 Catapult Turtle (no once-per-turn)
        assertTrue(lua199907.contains("c95727991={}"));

        // Last Will (85602018) 3-stage historical rulings:
        // 1) 1999-12-16 EX original: unlimited triggers per turn, any monster from any location
        String luaLastWill1999 = cn.garymb.ygomobile.rpg.engine.RpgHistoricalLuaBuilder.buildScript(null, "1999-12-16");
        assertTrue("1999-12-16 must override Last Will (85602018)", luaLastWill1999.contains("c85602018={}"));
        String lw1999Section = luaLastWill1999.substring(luaLastWill1999.indexOf("c85602018={}"));
        assertTrue("1999-12-16 Last Will must support multi-trigger credit consumption",
                lw1999Section.contains("c85602018.consume_credits"));
        assertFalse("1999-12-16 Last Will must NOT have SetCountLimit(1) on lingering trigger",
                lw1999Section.contains("SetCountLimit(1)"));
        // 2) 2000-03-20 Jump #16 ruling: own monster from any location, once per copy, triggers immediately on EVENT_CHAIN_END
        String luaLastWillJump = cn.garymb.ygomobile.rpg.engine.RpgHistoricalLuaBuilder.buildScript(null, "2000-03-20");
        assertTrue("2000-03-20 must override Last Will (85602018)", luaLastWillJump.contains("c85602018={}"));
        String lwJumpSection = luaLastWillJump.substring(luaLastWillJump.indexOf("c85602018={}"));
        assertTrue("2000-03-20 Last Will must enforce strict once-per-copy reset",
                lwJumpSection.contains("box.used=true") && lwJumpSection.contains("e1:Reset()") && lwJumpSection.contains("e2:Reset()"));
        assertTrue("2000-03-20 Last Will must register EVENT_CHAIN_END so Cannon Soldier triggers immediately in Main 1",
                lwJumpSection.contains("EVENT_CHAIN_END"));
        assertFalse("2000-03-20 Last Will must still allow hand/deck-to-GY (no LOCATION_MZONE filter)",
                lwJumpSection.contains("IsPreviousLocation(LOCATION_MZONE)"));
        // 3) 2000-04-20+ Valuable Book 2 / EX-R: delegates to modern scripts.zip (field-to-GY, once per copy)
        String luaLastWill200004 = cn.garymb.ygomobile.rpg.engine.RpgHistoricalLuaBuilder.buildScript(null, "2000-04-20");
        assertFalse("2000-04-20+ must use modern scripts.zip for Last Will",
                luaLastWill200004.contains("c85602018={}"));

        // 2018-01-01+: no pre-errata overrides for CCV / Sangan / Witch / Catapult Turtle / Last Will
        String luaModern = cn.garymb.ygomobile.rpg.engine.RpgHistoricalLuaBuilder.buildScript(null, "2018-01-01");
        assertFalse(luaModern.contains("c57728570={}"));
        assertFalse(luaModern.contains("c26202165={}"));
        assertFalse(luaModern.contains("c78010363={}"));
        assertFalse(luaModern.contains("c95727991={}"));
        assertFalse(luaModern.contains("c85602018={}"));
    }

    @Test
    public void allAiAndCanonDecksHaveZeroUnsummonableNomiOrDeadDependencyFillers() {
        List<AiOpponent> allOpps = AiDeckGenerator.getDemoOpponents();
        for (String date : cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getCalibratedMilestoneDates()) {
            List<AiOpponent> unlocked = TimelineEngine.getAvailableOpponents(allOpps, date);
            for (AiOpponent opp : unlocked) {
                AiDeckGenerator.GeneratedAiDeck deck = AiDeckGenerator.generateDeck(
                        catalog, opp, date, new Random(1999L + date.hashCode() + opp.id.hashCode()));
                assertEquals(opp.id + " @ " + date + " must have 40 cards", 40, deck.main.size());
                String style = deck.appliedProfile != null ? deck.appliedProfile.fillStyle : "";
                java.util.Set<Integer> uniq = new java.util.HashSet<>(deck.main);
                for (int id : uniq) {
                    RpgCard c = catalog.findCard(id);
                    assertNotNull(c);
                    if (AiDeckGenerator.isSpecialSummonOnlyMonster(c)) {
                        boolean pairedToon = cn.garymb.ygomobile.rpg.ai.RpgAiCardKnowledge.isToonMonster(id)
                                && uniq.contains(cn.garymb.ygomobile.rpg.ai.RpgAiCardKnowledge.TOON_WORLD);
                        boolean pairedRelinquishedMonster = (id == 64631466 && uniq.contains(41426869));
                        assertTrue(opp.id + " @ " + date + " must NOT contain unsummonable Nomi monster " + c.nameCn,
                                pairedToon || pairedRelinquishedMonster);
                    }
                    if (AiDeckGenerator.isRitualSpell(c)) {
                        boolean pairedRelinquished = (id == 41426869 && uniq.contains(64631466));
                        assertTrue(opp.id + " @ " + date + " must NOT contain unpaired Ritual Spell " + c.nameCn,
                                pairedRelinquished);
                    }
                    if (id == 90219263) {
                        assertTrue(opp.id + " @ " + date + " has Elegant Egotist without Harpie Lady",
                                uniq.contains(76812113));
                    }
                    if (id == 63224564) {
                        assertTrue(opp.id + " @ " + date + " has Cyber Shield without Harpie Lady",
                                uniq.contains(76812113) || uniq.contains(12206212));
                    }
                    if (id == 40240595) {
                        assertTrue(opp.id + " @ " + date + " has Cocoon of Evolution without Petit Moth",
                                uniq.contains(58192742));
                    }
                    if ((id == 24094653 || id == 26902560) && deck.extra.isEmpty()) {
                        org.junit.Assert.fail(opp.id + " @ " + date + " leaked Fusion Spell " + c.nameCn + " with empty Extra Deck");
                    }
                    if ((id == 69015963 || id == 84133008) && !"FUSION_COMBO".equals(style)) {
                        org.junit.Assert.fail(opp.id + " @ " + date + " leaked Fusion-only card " + c.nameCn + " into non-Fusion deck");
                    }
                    String eqReq = AiDeckGenerator.getEquipTargetRequirement(id);
                    if (eqReq != null) {
                        int targets = AiDeckGenerator.countEquipCompatibleMonsters(eqReq, deck.main, catalog);
                        assertTrue(opp.id + " @ " + date + " has dead Equip " + c.nameCn
                                        + " with only " + targets + " valid targets (" + eqReq + ")",
                                targets >= 3);
                    }
                }
            }
        }

        // Also enforce zero Nomi / Ritual / dead Equip bricks in Canon Duel filler padding
        for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel duel : catalog.canonDuels) {
            for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DuelSide side
                    : new cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DuelSide[]{duel.sideA, duel.sideB}) {
                cn.garymb.ygomobile.rpg.engine.CanonDuelDeckBuilder.BuiltCanonDeck built =
                        cn.garymb.ygomobile.rpg.engine.CanonDuelDeckBuilder.buildDeck(catalog, duel, side, null);
                for (int id : new java.util.HashSet<>(built.main)) {
                    if (built.canonCardIds.contains(id)) continue; // canon cards are preserved faithfully
                    RpgCard c = catalog.findCardOrCanon(id);
                    if (c == null) continue;
                    assertFalse("Canon filler for " + duel.id + "/" + side.characterName
                                    + " must NOT pad Nomi monster " + c.nameCn,
                            AiDeckGenerator.isSpecialSummonOnlyMonster(c));
                    assertFalse("Canon filler for " + duel.id + "/" + side.characterName
                                    + " must NOT pad Ritual Spell " + c.nameCn,
                            AiDeckGenerator.isRitualSpell(c));
                }
            }
        }
    }

    @Test
    public void canonCharacterFidelityAndCoreSynergyGuard() {
        String[] dates = {
                "1999-02-04", "1999-03-01", "1999-03-18", "1999-03-27",
                "1999-05-05", "1999-05-25", "1999-05-27", "1999-07-05",
                "1999-07-08", "1999-07-22", "1999-08-26", "1999-09-23",
                "1999-10-17", "1999-11-18", "1999-12-01", "1999-12-09",
                "1999-12-16", "1999-12-18"
        };
        List<AiOpponent> opponents = AiDeckGenerator.getDemoOpponents();

        // 1) Character-themed AI opponents MUST NEVER contain rival exclusive signature aces across any era
        for (String date : dates) {
            for (AiOpponent opp : opponents) {
                if (!opp.isActiveOn(date)) continue;
                String charId = cn.garymb.ygomobile.rpg.engine.CanonCharacterCardRegistry.resolveCharacterId(opp.id);
                if (charId == null) continue;
                AiDeckGenerator.GeneratedAiDeck deck = AiDeckGenerator.generateDeck(catalog, opp, date, new Random(42L));
                assertEquals(opp.id + " @ " + date + " must have 40 cards", 40, deck.main.size());
                for (int id : deck.main) {
                    RpgCard c = catalog.findCard(id);
                    String cardLabel = c != null ? c.nameCn : String.valueOf(id);
                    assertFalse(opp.id + " (" + charId + ") @ " + date
                                    + " must NOT include rival signature card " + cardLabel + " (" + id + ")",
                            cn.garymb.ygomobile.rpg.engine.CanonCharacterCardRegistry.isForbiddenRivalAce(charId, id));
                }
            }
        }

        // 2) All 14 Canon Duels (28 decks): padding MUST NEVER introduce rival signature aces
        //    AND must actively support key core-card combos (e.g., Petit Moth for Weevil, Labyrinth Tank mats for Paradox)
        for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel duel : catalog.canonDuels) {
            for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DuelSide side
                    : new cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DuelSide[]{duel.sideA, duel.sideB}) {
                cn.garymb.ygomobile.rpg.engine.CanonDuelDeckBuilder.BuiltCanonDeck built =
                        cn.garymb.ygomobile.rpg.engine.CanonDuelDeckBuilder.buildDeck(catalog, duel, side, null);
                assertEquals(duel.id + "/" + side.characterName + " must have 40 cards", 40, built.main.size());
                for (int id : built.main) {
                    if (built.canonCardIds.contains(id)) continue; // explicit canonCardIds are always preserved 100%
                    RpgCard c = catalog.findCardOrCanon(id);
                    String cardLabel = c != null ? c.nameCn : String.valueOf(id);
                    assertFalse("Canon duel " + duel.id + "/" + side.characterId
                                    + " must NOT pad rival signature card " + cardLabel + " (" + id + ")",
                            cn.garymb.ygomobile.rpg.engine.CanonCharacterCardRegistry.isForbiddenRivalAce(side.characterId, id));
                }
                // Key core-card synergy checks:
                if ("canon_2000_05_16_dm_ep05_yugi_weevil".equals(duel.id) && "weevil".equals(side.characterId)) {
                    assertTrue("Weevil Cocoon deck should pad Petit Moth (58192742) to make Cocoon playable!",
                            built.main.contains(58192742));
                }
                if ("canon_2000_05_30_dm_ep07_yugi_mako".equals(duel.id) && "mako".equals(side.characterId)) {
                    assertTrue("Mako Ocean deck should include Umi (22702055) and Water support",
                            built.main.contains(22702055) && (built.main.contains(77027445) || built.main.contains(2370081)));
                }
                if ("canon_2000_07_04_dm_ep12_joey_rex".equals(duel.id) && "rex".equals(side.characterId)) {
                    assertTrue("Rex Dinosaur deck should prioritize Wasteland (23424603) and Raise Body Heat (51267887)",
                            built.main.contains(23424603) && built.main.contains(51267887));
                }
            }
        }
    }

    @Test
    public void canonDuelPaddingMatchesEventDateCardPoolStrength() {
        boolean checkedEp01Yugi = false;
        boolean checkedEp01Kaiba = false;
        for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel duel : catalog.canonDuels) {
            List<RpgCard> pool = TimelineEngine.getReleasedCards(catalog, duel.timelineDate);
            OcgBanlist banlist = TimelineEngine.getActiveBanlist(catalog, duel.timelineDate);
            int eraTopLowerAtk = 1200;
            int eraTopLowerDef = 1300;
            for (RpgCard c : pool) {
                if (c == null || !c.isMonster() || c.isExtraDeckCard()) continue;
                if (banlist.getMaxCopies(c.id) <= 0) continue;
                if (c.level <= 4) {
                    if (c.atk > eraTopLowerAtk) eraTopLowerAtk = c.atk;
                    if (c.def > eraTopLowerDef) eraTopLowerDef = c.def;
                }
            }
            int eraAtkFloor = Math.max(800, eraTopLowerAtk - 400);
            int eraDefFloor = Math.max(1000, eraTopLowerDef - 300);

            for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DuelSide side
                    : new cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DuelSide[]{duel.sideA, duel.sideB}) {
                cn.garymb.ygomobile.rpg.engine.CanonDuelDeckBuilder.BuiltCanonDeck built =
                        cn.garymb.ygomobile.rpg.engine.CanonDuelDeckBuilder.buildDeck(catalog, duel, side, duel.timelineDate);
                assertEquals(40, built.main.size());

                java.util.Set<Integer> charCanonPool =
                        cn.garymb.ygomobile.rpg.engine.CanonCharacterCardRegistry.getCharacterCanonPool(side.characterId, catalog);
                for (int id : built.main) {
                    if (built.canonCardIds.contains(id)) continue; // explicit canon cards preserved 100%
                    RpgCard c = catalog.findCardOrCanon(id);
                    assertNotNull(c);
                    if (!c.isMonster() || !"normal".equalsIgnoreCase(c.frameType)) continue;
                    boolean directSynergy = cn.garymb.ygomobile.rpg.engine.CanonCharacterCardRegistry
                            .isDirectMechanicalSynergy(c, side.canonCardIds, side.canonExtraIds);
                    if (directSynergy) continue; // direct mechanical combo piece (e.g. Petit Moth, Fusion material)

                    boolean isCharCanon = charCanonPool.contains(id);
                    if (eraTopLowerAtk >= 1400) {
                        assertFalse("Canon duel " + duel.id + " (" + duel.timelineDate + ") / " + side.characterName
                                        + " must NOT pad obsolete sub-1000 normal monster "
                                        + c.nameCn + " (" + c.atk + "/" + c.def + ") in a " + eraTopLowerAtk + " ATK era",
                                c.atk < 1000 && c.def < 1000);
                    }
                    if (!isCharCanon && eraTopLowerAtk >= 1800) {
                        boolean meetsEra = (c.level <= 4 && (c.atk >= eraAtkFloor || c.def >= eraDefFloor))
                                || (c.level >= 5 && (c.atk >= eraTopLowerAtk + 400 || c.def >= eraTopLowerDef));
                        assertTrue("Canon duel " + duel.id + " (" + duel.timelineDate + ") / " + side.characterName
                                        + " padded out-of-era non-canon normal monster " + c.nameCn
                                        + " (Lv" + c.level + " " + c.atk + "/" + c.def
                                        + ", expected ATK>=" + eraAtkFloor + " or DEF>=" + eraDefFloor + ")",
                                meetsEra);
                    }
                    if ("canon_2000_04_18_dm_ep01_yugi_kaiba".equals(duel.id)) {
                        assertTrue("DM Ep.1 (" + side.characterName + ") padded normal monster must match 2000-04-18 era strength: "
                                        + c.nameCn + " (" + c.atk + "/" + c.def + ")",
                                c.atk >= eraAtkFloor || c.def >= eraDefFloor);
                    }
                }

                if ("canon_2000_04_18_dm_ep01_yugi_kaiba".equals(duel.id)) {
                    assertEquals("2000-04-18", duel.timelineDate);
                    if ("seto_kaiba".equals(side.characterId)) {
                        checkedEp01Kaiba = true;
                        assertTrue("DM Ep.1 Kaiba (2000-04-18) should include Mechanicalchaser (7359741) or La Jinn (97590747)",
                                built.main.contains(7359741) || built.main.contains(97590747));
                    } else if ("yami_yugi".equals(side.characterId)) {
                        checkedEp01Yugi = true;
                        assertTrue("DM Ep.1 Yugi (2000-04-18) should include era-viable walls/flips/searchers",
                                built.main.contains(13039848) || built.main.contains(15025844)
                                        || built.main.contains(54652250) || built.main.contains(31560081)
                                        || built.main.contains(26202165));
                    }
                }
            }
        }
        assertTrue("DM Ep.1 Yugi & Kaiba must both be present and verified", checkedEp01Yugi && checkedEp01Kaiba);
    }

    @Test
    public void canonDuelsHaveLotdBlueprintsThemePureExodiaAndAvgDialogues() {
        int exodiaDecksChecked = 0;
        for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel duel : catalog.canonDuels) {
            // 1) AVG Dialogue scenes (Legacy of the Duelist style Intro + outcome-branching Outros)
            assertNotNull("Missing introDialogue for " + duel.id, duel.introDialogue);
            assertTrue("introDialogue must have >= 3 lines for " + duel.id, duel.introDialogue.size() >= 3);
            assertNotNull("Missing outroDialogue for " + duel.id, duel.outroDialogue);
            assertTrue("outroDialogue must have >= 2 lines for " + duel.id, duel.outroDialogue.size() >= 2);
            assertTrue("canonWinnerSide must be A or B for " + duel.id,
                    "A".equals(duel.canonWinnerSide) || "B".equals(duel.canonWinnerSide));
            if ("canon_2000_04_25_dm_ep02_yugi_pegasus".equals(duel.id)
                    || "canon_2000_10_03_dm_ep24_yugi_kaiba_castle".equals(duel.id)
                    || "canon_2000_10_24_dm_ep27_kaiba_pegasus".equals(duel.id)) {
                assertEquals("Canonical winner must be Side B for " + duel.id, "B", duel.canonWinnerSide);
            }
            assertNotNull("Missing outroSideAWin for " + duel.id, duel.outroSideAWin);
            assertTrue("outroSideAWin must have >= 2 lines for " + duel.id, duel.outroSideAWin.size() >= 2);
            assertNotNull("Missing outroSideBWin for " + duel.id, duel.outroSideBWin);
            assertTrue("outroSideBWin must have >= 2 lines for " + duel.id, duel.outroSideBWin.size() >= 2);

            for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DialogueLine dl : duel.introDialogue) {
                assertTrue("Invalid speakerSide in intro of " + duel.id,
                        "A".equals(dl.speakerSide) || "B".equals(dl.speakerSide) || "NARRATOR".equals(dl.speakerSide));
                assertNotNull(dl.speakerName);
                assertFalse(dl.speakerName.trim().isEmpty());
                assertNotNull(dl.text);
                assertFalse(dl.text.trim().isEmpty());
            }

            List<cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DialogueLine> outroA = duel.getOutroForWinner("A");
            List<cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DialogueLine> outroB = duel.getOutroForWinner("B");
            StringBuilder textA = new StringBuilder();
            StringBuilder textB = new StringBuilder();
            boolean aBranchHasA = false, aBranchHasB = false;
            for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DialogueLine dl : outroA) {
                assertTrue("Invalid speakerSide in outroSideAWin of " + duel.id,
                        "A".equals(dl.speakerSide) || "B".equals(dl.speakerSide) || "NARRATOR".equals(dl.speakerSide));
                assertNotNull(dl.speakerName);
                assertFalse(dl.speakerName.trim().isEmpty());
                assertNotNull(dl.text);
                assertFalse(dl.text.trim().isEmpty());
                if ("A".equals(dl.speakerSide)) aBranchHasA = true;
                if ("B".equals(dl.speakerSide)) aBranchHasB = true;
                textA.append(dl.speakerSide).append(':').append(dl.text).append('\n');
            }
            boolean bBranchHasA = false, bBranchHasB = false;
            for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DialogueLine dl : outroB) {
                assertTrue("Invalid speakerSide in outroSideBWin of " + duel.id,
                        "A".equals(dl.speakerSide) || "B".equals(dl.speakerSide) || "NARRATOR".equals(dl.speakerSide));
                assertNotNull(dl.speakerName);
                assertFalse(dl.speakerName.trim().isEmpty());
                assertNotNull(dl.text);
                assertFalse(dl.text.trim().isEmpty());
                if ("A".equals(dl.speakerSide)) bBranchHasA = true;
                if ("B".equals(dl.speakerSide)) bBranchHasB = true;
                textB.append(dl.speakerSide).append(':').append(dl.text).append('\n');
            }
            assertTrue("outroSideAWin must include lines from both A and B for " + duel.id, aBranchHasA && aBranchHasB);
            assertTrue("outroSideBWin must include lines from both A and B for " + duel.id, bBranchHasA && bBranchHasB);
            assertFalse("Side A win and Side B win outros must be distinct for " + duel.id,
                    textA.toString().equals(textB.toString()));
            assertFalse("First lines of Side A win and Side B win must differ for " + duel.id,
                    outroA.get(0).text.equals(outroB.get(0).text));

            for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DuelSide side
                    : new cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DuelSide[]{duel.sideA, duel.sideB}) {
                // 2) LotD blueprint label + event-date legality of lotdEraPaddingIds
                assertNotNull("Missing lotdDeckName for " + duel.id + "/" + side.characterId, side.lotdDeckName);
                assertFalse(side.lotdDeckName.trim().isEmpty());
                if (side.lotdEraPaddingIds != null) {
                    for (Integer pid : side.lotdEraPaddingIds) {
                        assertTrue("lotdEraPaddingId " + pid + " in " + duel.id + "/" + side.characterId
                                        + " must be released <= " + duel.timelineDate,
                                TimelineEngine.isCardReleased(catalog, pid, duel.timelineDate));
                        assertFalse("lotdEraPaddingId " + pid + " must not be rival ace",
                                cn.garymb.ygomobile.rpg.engine.CanonCharacterCardRegistry
                                        .isForbiddenRivalAce(side.characterId, pid));
                    }
                }

                // 3) Theme-pure EXODIA_DRAW guard: ZERO padded Field/Equip/self-discard cards!
                cn.garymb.ygomobile.rpg.engine.CanonDuelDeckBuilder.BuiltCanonDeck built =
                        cn.garymb.ygomobile.rpg.engine.CanonDuelDeckBuilder.buildDeck(catalog, duel, side, duel.timelineDate);
                assertEquals(40, built.main.size());
                if ("EXODIA_DRAW".equals(side.fillStyle)) {
                    exodiaDecksChecked++;
                    for (int id : built.main) {
                        if (built.canonCardIds.contains(id)) continue;
                        RpgCard c = catalog.findCardOrCanon(id);
                        assertNotNull(c);
                        assertFalse("EXODIA_DRAW " + duel.id + "/" + side.characterName
                                        + " must NOT pad Field Spell " + c.nameCn,
                                AiDeckGenerator.isFieldSpell(c));
                        assertFalse("EXODIA_DRAW " + duel.id + "/" + side.characterName
                                        + " must NOT pad Equip Spell " + c.nameCn,
                                cn.garymb.ygomobile.rpg.ai.RpgAiCardKnowledge.EQUIP_SPELLS.contains(id)
                                        || AiDeckGenerator.getEquipTargetRequirement(id) != null);
                        assertFalse("EXODIA_DRAW " + duel.id + "/" + side.characterName
                                        + " must NOT pad self-discard card " + c.nameCn,
                                id == 72892473 || id == 33508719 || id == 79759861);
                    }
                    assertTrue("EXODIA_DRAW deck should include Pot of Greed (55144522)",
                            built.main.contains(55144522));
                    assertTrue("EXODIA_DRAW deck should include Swords of Revealing Light (72302403)",
                            built.main.contains(72302403));
                    assertTrue("EXODIA_DRAW deck should include Giant Soldier of Stone (13039848)",
                            built.main.contains(13039848));
                }
            }
        }
        assertTrue("Should validate DM Ep.1 EXODIA_DRAW canon deck", exodiaDecksChecked >= 1);
    }

    @Test
    public void dynamicJenksTieringSeparatesNaturalClustersAndLocksTies() {
        // 1) 1999-11-18 real field: Jenks Natural Breaks cleanly partitions S/A/B/C/D
        //    instead of wasting 3 cuts on the sparse bottom decks like naive Top-4-Gaps.
        int[] elos1118 = {1889, 1889, 1755, 1755, 1720, 1652, 1566, 1539, 1423, 1253, 1013, 548};
        String[] tiers1118 = cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.computeDynamicTiers(elos1118);
        assertEquals("S", tiers1118[0]);
        assertEquals("Tied 1889 decks MUST share S tier", "S", tiers1118[1]);
        assertEquals("A", tiers1118[2]);
        assertEquals("Tied 1755 decks MUST share A tier", "A", tiers1118[3]);
        assertEquals("A", tiers1118[5]); // 1652
        assertEquals("B", tiers1118[6]); // 1566
        assertEquals("B", tiers1118[8]); // 1423
        assertEquals("C", tiers1118[9]); // 1253
        assertEquals("D", tiers1118[10]); // 1013
        assertEquals("D", tiers1118[11]); // 548

        // 2) Small Vol.1 field (N=4): near-tied top 2 (1799 vs 1781, only 18 Elo apart) BOTH receive S!
        int[] elos0204 = {1799, 1781, 1278, 1142};
        String[] tiers0204 = cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.computeDynamicTiers(elos0204);
        assertEquals("S", tiers0204[0]);
        assertEquals("Near-tied 1781 in 4-deck field should stay S alongside 1799", "S", tiers0204[1]);
        assertEquals("D", tiers0204[3]);

        // 3) EraBountyCalibrator uses the exact same dynamic tiering (and excludes retired opponents across 1999~2000)
        assertEquals("S", cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_exodia_master", "1999-11-18").getTierLabel());
        assertEquals("D", cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_street_novice", "1999-11-18").getTierLabel());
        assertNotNull(cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_tokyo_dome", "1999-08-26"));
        assertNull(cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_tokyo_dome", "1999-11-18"));
        assertNull(cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_shop_regular", "1999-11-18"));
        assertNotNull("Asia Champ 2000 must be calibrated on 2000-08-20",
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_asia_champ_2000", "2000-08-20"));
        assertNull("Asia Champ 2000 must be retired on 2000-08-21",
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_asia_champ_2000", "2000-08-21"));
        assertNotNull("Hand Control must be calibrated on 2000-04-20",
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_hand_control", "2000-04-20"));
    }

    @Test
    public void eventsOnDateReturnsOnlyExactDayEvents() {
        java.util.Set<String> eventDates = TimelineEngine.getEventDates(catalog);
        assertFalse("Should discover 1999 OCG event dates", eventDates.isEmpty());
        assertTrue("1999-08-26 Tokyo Dome should have events", eventDates.contains("1999-08-26"));
        List<OcgEvent> domeEvents = TimelineEngine.getEventsOnDate(catalog, "1999-08-26");
        assertEquals("1999-08-26 should return exactly its 2 Tokyo Dome events", 2, domeEvents.size());
        for (OcgEvent ev : domeEvents) {
            assertEquals("1999-08-26", ev.releaseDate);
        }
        assertTrue("Non-event date 1999-02-04 should return 0 exact-day events",
                TimelineEngine.getEventsOnDate(catalog, "1999-02-04").isEmpty());
    }

    @Test
    public void eraBountyCalibratorCoversEveryMetaChangeAndRetirementBoundaryDate() {
        List<AiOpponent> opps = AiDeckGenerator.getDemoOpponents();
        java.util.TreeSet<String> candidates = new java.util.TreeSet<>(
                TimelineEngine.getTimelineEventDates(catalog, opps));
        for (AiOpponent opp : opps) {
            if (opp.activeWindows == null) continue;
            for (AiOpponent.ActiveWindow w : opp.activeWindows) {
                if (w != null && w.endDate != null && !w.endDate.trim().isEmpty()) {
                    String nextDay = java.time.LocalDate.parse(w.endDate.trim()).plusDays(1).toString();
                    if (catalog.maxTimelineDate == null || nextDay.compareTo(catalog.maxTimelineDate) <= 0) {
                        candidates.add(nextDay);
                    }
                }
            }
        }
        java.util.Set<String> errataMilestones =
                cn.garymb.ygomobile.rpg.engine.CardErrataEngine.getErrataMilestonesInRange(catalog);
        java.util.Set<String> calibrated = new java.util.HashSet<>(
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getCalibratedMilestoneDates());
        String prevSig = "";
        for (String d : candidates) {
            OcgRuleSet rule = TimelineEngine.getActiveRuleSet(catalog, d);
            OcgBanlist ban = TimelineEngine.getActiveBanlist(catalog, d);
            StringBuilder sig = new StringBuilder();
            sig.append(rule != null ? rule.id : "").append('|');
            sig.append(ban != null ? ban.id : "").append('|');
            int errCnt = 0;
            for (String ed : errataMilestones) {
                if (ed.compareTo(d) <= 0) errCnt++;
            }
            sig.append("ERR:").append(errCnt).append('|');
            for (AiOpponent opp : opps) {
                if (!opp.isActiveOn(d)) continue;
                AiDeckGenerator.GeneratedAiDeck gen = AiDeckGenerator.generateDeck(
                        catalog, opp, d, new java.util.Random(42L + opp.id.hashCode()));
                List<Integer> m = new ArrayList<>(gen.main);
                java.util.Collections.sort(m);
                List<Integer> ex = new ArrayList<>(gen.extra);
                java.util.Collections.sort(ex);
                sig.append(opp.id).append(':').append(m.hashCode()).append('/').append(ex.hashCode()).append(';');
            }
            String curSig = sig.toString();
            if (!curSig.equals(prevSig)) {
                assertTrue("Meta/deck/roster/retirement change on " + d
                                + " MUST have an explicit calibrated snapshot in EraBountyCalibrator "
                                + "(run `run_audit.sh calibrate 24 && run_audit.sh inject_calibration`)",
                        calibrated.contains(d));
                prevSig = curSig;
            }
        }
    }

    @Test
    public void eloHistorySnapshotsAreChronologicalAndSortedByEloDesc() {
        List<cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.EloTimelineSnapshot> all =
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getEloHistorySnapshots(null);
        assertEquals(cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getCalibratedMilestoneDates().size(), all.size());
        assertTrue(all.size() >= 44);

        String prevDate = "";
        for (cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.EloTimelineSnapshot snap : all) {
            assertTrue("Snapshots must be strictly chronological: " + prevDate + " < " + snap.date,
                    prevDate.isEmpty() || prevDate.compareTo(snap.date) < 0);
            prevDate = snap.date;
            assertFalse(snap.ratings.isEmpty());
            int prevElo = Integer.MAX_VALUE;
            for (cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple rt : snap.ratings.values()) {
                assertTrue("Snapshot " + snap.date + " must be sorted by Elo desc", rt.benchmarkElo <= prevElo);
                prevElo = rt.benchmarkElo;
            }
        }

        List<cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.EloTimelineSnapshot> capped =
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getEloHistorySnapshots("1999-12-31");
        assertTrue(capped.size() > 10 && capped.size() < all.size());
        assertTrue(capped.get(capped.size() - 1).date.compareTo("1999-12-31") <= 0);

        List<String> top5 = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getTopOpponentIdsAt(
                all.get(all.size() - 1), 5);
        assertEquals(5, top5.size());
    }

    @Test
    public void allCatalogAndCanonCardsHaveOfflineArtworkInPicsZip() throws Exception {
        File picsZip = new File("../mobile/assets/data/pics.zip");
        if (!picsZip.isFile()) {
            picsZip = new File("mobile/assets/data/pics.zip");
        }
        assertTrue("Expected mobile/assets/data/pics.zip to exist", picsZip.isFile());

        java.util.Set<Integer> bundled = new java.util.HashSet<>();
        try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(picsZip)) {
            java.util.Enumeration<? extends java.util.zip.ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                int slash = name.lastIndexOf('/');
                String base = slash >= 0 ? name.substring(slash + 1) : name;
                int dot = base.lastIndexOf('.');
                if (dot > 0) base = base.substring(0, dot);
                try {
                    bundled.add(Integer.parseInt(base));
                } catch (NumberFormatException ignored) {
                }
            }
        }

        java.util.Set<Integer> required = new java.util.TreeSet<>();
        for (OcgPack pack : catalog.packs) {
            if (pack.cards == null) continue;
            for (RpgCard c : pack.cards) required.add(c.id);
        }
        for (OcgEvent ev : catalog.events) {
            if (ev.rewardCards == null) continue;
            for (RpgCard c : ev.rewardCards) required.add(c.id);
        }
        for (RpgCard c : catalog.canonCardCatalog) {
            required.add(c.id);
        }
        for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel duel : catalog.canonDuels) {
            for (int id : duel.coreCardIds) required.add(id);
            for (cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DuelSide side
                    : new cn.garymb.ygomobile.rpg.model.OcgCanonDuel.DuelSide[]{duel.sideA, duel.sideB}) {
                for (int id : side.canonCardIds) required.add(id);
                for (int id : side.canonExtraIds) required.add(id);
                for (int id : side.lotdEraPaddingIds) required.add(id);
            }
        }

        List<Integer> missing = new ArrayList<>();
        for (int id : required) {
            if (!bundled.contains(id)) {
                missing.add(id);
            }
        }
        assertTrue("All RPG catalog & Canon Duel cards must be bundled in mobile/assets/data/pics.zip, missing: "
                + missing, missing.isEmpty());
    }

    @Test
    public void roundRobinEloRecalibrationUpdatesOrderTierBountyTrendAndPersists() throws Exception {
        final String date = "1999-12-16";
        OcgRuleSet rule = TimelineEngine.getActiveRuleSet(catalog, date);
        List<AiOpponent> opponents = new ArrayList<>(TimelineEngine.getAvailableOpponents(
                AiDeckGenerator.getDemoOpponents(), date));
        assertTrue("Expected >= 6 active AIs on 1999-12-16", opponents.size() >= 6);

        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.clearCustomSnapshots();
        try {
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple origNovice =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_street_novice", date);
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple origExodia =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_exodia_master", date);
            assertNotNull(origNovice);
            assertNotNull(origExodia);

            // Build AI-only round-robin participants and simulate a tournament where ai_street_novice
            // wins every game and ai_exodia_master loses every game (complete hierarchy inversion!).
            List<cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.Participant> participants =
                    cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.buildParticipants(
                            catalog, date, rule, java.util.Collections.emptyList(), new Random(1999L));
            cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.DuelExecutor mockExec =
                    (a, b, r, d, aFirst, rng) -> {
                        boolean aWins;
                        if ("ai_street_novice".equals(a.id)) aWins = true;
                        else if ("ai_street_novice".equals(b.id)) aWins = false;
                        else if ("ai_exodia_master".equals(a.id)) aWins = false;
                        else if ("ai_exodia_master".equals(b.id)) aWins = true;
                        else aWins = a.id.compareTo(b.id) < 0;
                        return new cn.garymb.ygomobile.rpg.ai.RpgAiAutoDuelModels.DuelResult(
                                aWins, false, aWins ? 8000 : 0, aWins ? 0 : 8000,
                                8, r, java.util.Collections.emptyList(),
                                a.name, b.name, a.style, b.style, java.util.Collections.emptyList());
                    };
            cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.LeagueResult rr =
                    cn.garymb.ygomobile.rpg.engine.RoundRobinLeagueEngine.runRoundRobin(
                            participants, rule, date, 2, mockExec, null, null, new Random(42L));
            assertFalse(rr.cancelled);
            assertEquals(participants.size() * (participants.size() - 1), rr.completedGames);

            // Apply to calibrator & persist via RpgRepository
            java.util.Map<String, RpgProfile.CustomEloEntry> entries =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.applyLeagueResult(date, rr);
            assertEquals(participants.size(), entries.size());
            assertTrue(cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.hasCustomSnapshot(date));
            assertTrue(cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.isEffectiveSnapshotCustom(date));

            // 1) Elo, Tier & Bounties immediately update!
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple newNovice =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_street_novice", date);
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.RewardTriple newExodia =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_exodia_master", date);
            assertNotNull(newNovice);
            assertNotNull(newExodia);
            assertEquals("S", newNovice.getTierLabel());
            assertEquals("D", newExodia.getTierLabel());
            assertTrue("Sweeping novice must have higher Elo than winless exodia",
                    newNovice.benchmarkElo > newExodia.benchmarkElo + 300);
            assertTrue("Sweeping novice must have higher win bounty than winless exodia",
                    newNovice.win > newExodia.win);

            // 2) AI Duel ordering immediately reflects recalculated Elo!
            List<AiOpponent> sorted = new ArrayList<>(opponents);
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.sortOpponentsByEloDesc(sorted, date);
            assertEquals("ai_street_novice", sorted.get(0).id);
            assertEquals("ai_exodia_master", sorted.get(sorted.size() - 1).id);
            assertEquals(newNovice.win, sorted.get(0).getWinRewardTokens(date));
            assertEquals(newNovice.draw, sorted.get(0).getDrawRewardTokens(date));
            assertEquals(newNovice.loss, sorted.get(0).getLossRewardTokens(date));

            // 3) Elo trend chart history reflects updated 1999-12-16 snapshot!
            List<cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.EloTimelineSnapshot> history =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getEloHistorySnapshots(date);
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.EloTimelineSnapshot lastSnap =
                    history.get(history.size() - 1);
            assertEquals(date, lastSnap.date);
            assertEquals(newNovice.benchmarkElo, lastSnap.ratings.get("ai_street_novice").benchmarkElo);
            assertEquals("S", lastSnap.ratings.get("ai_street_novice").getTierLabel());

            // 4) Non-milestone custom date inserts chronologically into Elo trend history!
            int baseHistoryCount = cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getEloHistorySnapshots(null).size();
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.putCustomSnapshot("1999-12-18", entries);
            List<cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.EloTimelineSnapshot> withExtra =
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.getEloHistorySnapshots(null);
            assertEquals(baseHistoryCount + 1, withExtra.size());
            boolean foundMid = false;
            for (int i = 1; i < withExtra.size(); i++) {
                assertTrue("Merged snapshots must stay strictly chronological",
                        withExtra.get(i - 1).date.compareTo(withExtra.get(i).date) < 0);
                if ("1999-12-18".equals(withExtra.get(i).date)) foundMid = true;
            }
            assertTrue("Custom date 1999-12-18 must appear in Elo trend history", foundMid);

            // 5) Persistence round-trip via RpgRepository preserves customEloSnapshots!
            File tmpDir = new File(System.getProperty("java.io.tmpdir"), "rpg_elo_persist_" + System.nanoTime());
            try {
                cn.garymb.ygomobile.rpg.data.RpgRepository repo =
                        new cn.garymb.ygomobile.rpg.data.RpgRepository(tmpDir);
                RpgProfile savedProfile = new RpgProfile();
                savedProfile.putCustomEloSnapshot(date, entries);
                repo.saveProfile(savedProfile);

                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.clearCustomSnapshots();
                assertFalse(cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.hasCustomSnapshot(date));

                RpgProfile reloaded = repo.loadProfile();
                cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.loadCustomSnapshots(reloaded.customEloSnapshots);
                assertTrue(cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.hasCustomSnapshot(date));
                assertEquals(newNovice.benchmarkElo,
                        cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_street_novice", date).benchmarkElo);
            } finally {
                File[] children = tmpDir.listFiles();
                if (children != null) {
                    for (File f : children) f.delete();
                }
                tmpDir.delete();
            }

            // 6) Restoring default cleanly reverts to built-in benchmark!
            assertTrue(cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.removeCustomSnapshot(date));
            assertEquals(origNovice.benchmarkElo,
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_street_novice", date).benchmarkElo);
            assertEquals(origExodia.benchmarkElo,
                    cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.resolve("ai_exodia_master", date).benchmarkElo);
        } finally {
            cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator.clearCustomSnapshots();
        }
    }

    @Test
    public void allCatalogCardsFormatChineseAttributeRaceAndStats() {
        // Exact card from user screenshot: 暗晦之城 (62121)
        RpgCard castle = catalog.findCardOrCanon(62121);
        assertNotNull("Expected Castle of Dark Illusions (62121) in catalog", castle);
        assertEquals("暗", castle.getAttributeCn());
        assertEquals("恶魔族", castle.getRaceCn());
        assertEquals("4星 暗/恶魔族  攻 920 / 守 1930", castle.formatMonsterStatsCn());

        // Verify 100% of monster cards across all packs, events, and canon catalog map cleanly to Chinese!
        List<RpgCard> allCards = new ArrayList<>();
        for (OcgPack p : catalog.packs) {
            if (p.cards != null) allCards.addAll(p.cards);
        }
        for (OcgEvent ev : catalog.events) {
            if (ev.rewardCards != null) allCards.addAll(ev.rewardCards);
        }
        if (catalog.canonCardCatalog != null) {
            allCards.addAll(catalog.canonCardCatalog);
        }
        int monsterChecked = 0;
        for (RpgCard c : allCards) {
            if (c.isMonster()) {
                monsterChecked++;
                String attrCn = c.getAttributeCn();
                String raceCn = c.getRaceCn();
                String statsCn = c.formatMonsterStatsCn();
                assertFalse("Attribute must be localized to Chinese for " + c.id + ": " + attrCn,
                        attrCn.matches(".*[A-Za-z].*"));
                assertFalse("Race must be localized to Chinese for " + c.id + ": " + raceCn,
                        raceCn.matches(".*[A-Za-z].*"));
                assertFalse("Monster stats must not contain English ATK/DEF/Lv for " + c.id + ": " + statsCn,
                        statsCn.matches(".*[A-Za-z].*"));
                assertTrue("Stats must contain 攻 and 守: " + statsCn,
                        statsCn.contains("攻 ") && statsCn.contains("守 "));
            } else {
                String typeCn = c.getDisplayTypeCn();
                assertFalse("Spell/Trap display type must be Chinese for " + c.id + ": " + typeCn,
                        typeCn.matches(".*[A-Za-z].*"));
            }
        }
        assertTrue("Expected hundreds of monsters checked", monsterChecked > 500);
    }

    @Test
    public void banlistChangeArrowsAndUnlimitedDiffTest() {
        // 1) Synthetic matrix covering all 16 transitions across Forbidden(0)/Limited(1)/Semi(2)/Unlimited(3)
        OcgBanlist prev = new OcgBanlist();
        prev.effectiveDate = "2000-01-01";
        prev.forbidden = java.util.Arrays.asList(100, 101, 102, 103);
        prev.limited = java.util.Arrays.asList(200, 201, 202, 203);
        prev.semiLimited = java.util.Arrays.asList(300, 301, 302, 303);

        OcgBanlist curr = new OcgBanlist();
        curr.effectiveDate = "2000-06-01";
        curr.forbidden = java.util.Arrays.asList(100, 200, 300, 400); // 0->0, 1->0, 2->0, 3->0
        curr.limited = java.util.Arrays.asList(101, 201, 301, 401);   // 0->1, 1->1, 2->1, 3->1
        curr.semiLimited = java.util.Arrays.asList(102, 202, 302, 402); // 0->2, 1->2, 2->2, 3->2
        // 103 (0->3), 203 (1->3), 303 (2->3), 403 (3->3) are unlimited in curr

        assertEquals("", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 100));
        assertEquals("(↑)", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 200));
        assertEquals("(↑↑)", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 300));
        assertEquals("(↑↑↑)", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 400));

        assertEquals("(↓)", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 101));
        assertEquals("", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 201));
        assertEquals("(↑)", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 301));
        assertEquals("(↑↑)", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 401));

        assertEquals("(↓↓)", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 102));
        assertEquals("(↓)", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 202));
        assertEquals("", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 302));
        assertEquals("(↑)", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 402));

        assertEquals("(↓↓↓)", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 103));
        assertEquals("(↓↓)", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 203));
        assertEquals("(↓)", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 303));
        assertEquals("", TimelineEngine.formatBanlistChangeSuffix(prev, curr, 403));

        List<Integer> freed = TimelineEngine.getNewlyUnlimitedCardIds(prev, curr);
        assertEquals(java.util.Arrays.asList(103, 203, 303), freed);

        // 2) Real catalog check: 2000-05-15 (exact screen from user screenshot)
        OcgBanlist bl20000515 = TimelineEngine.getActiveBanlist(catalog, "2000-05-15");
        assertEquals("2000-05-15", bl20000515.effectiveDate);
        OcgBanlist prev20000515 = TimelineEngine.getPreviousBanlist(catalog, bl20000515);
        assertNotNull(prev20000515);
        assertEquals("2000-04-01", prev20000515.effectiveDate);

        String limitedLine0515 = TimelineEngine.formatBanlistCardsWithDelta(
                catalog, prev20000515, bl20000515, bl20000515.limited);
        assertTrue("Harpie's Feather Duster moved 2->1 so must show (↑): " + limitedLine0515,
                limitedLine0515.contains("鹰身女妖的羽毛扫(↑)"));
        assertTrue("Dark Hole unchanged at 1 so must NOT have parens: " + limitedLine0515,
                limitedLine0515.contains("黑洞、") && !limitedLine0515.contains("黑洞("));
        String semiLine0515 = TimelineEngine.formatBanlistCardsWithDelta(
                catalog, prev20000515, bl20000515, bl20000515.semiLimited);
        assertEquals("强夺(↑)、死者苏生、天使的施舍", semiLine0515);
        assertTrue(TimelineEngine.getNewlyUnlimitedCardIds(prev20000515, bl20000515).isEmpty());

        // 3) Real catalog check: 2000-04-01 (Trap Hole loosened from Limited 1 -> Unlimited 3 = (↓↓))
        OcgBanlist bl20000401 = TimelineEngine.getActiveBanlist(catalog, "2000-04-01");
        OcgBanlist prev20000401 = TimelineEngine.getPreviousBanlist(catalog, bl20000401);
        assertNotNull(prev20000401);
        assertEquals("1999-08-26", prev20000401.effectiveDate);
        List<Integer> freed0401 = TimelineEngine.getNewlyUnlimitedCardIds(prev20000401, bl20000401);
        assertEquals("Trap Hole was freed from Limited(1) to Unlimited(3)",
                "落穴(↓↓)",
                TimelineEngine.formatBanlistCardsWithDelta(catalog, prev20000401, bl20000401, freed0401));
        String limitedLine0401 = TimelineEngine.formatBanlistCardsWithDelta(
                catalog, prev20000401, bl20000401, bl20000401.limited);
        assertTrue("Pot of Greed jumped 3->1 so must show (↑↑): " + limitedLine0401,
                limitedLine0401.contains("强欲之壶(↑↑)"));
        assertTrue("Dark Hole remained at 1 so must NOT show parens: " + limitedLine0401,
                !limitedLine0401.contains("黑洞("));

        // 4) Real catalog check: 2000-11-01 (Snatch Steal & Monster Reborn 2->1 (↑), Jinzo 3->1 (↑↑), Imperial Order 3->2 (↑))
        OcgBanlist bl20001101 = TimelineEngine.getActiveBanlist(catalog, "2000-11-01");
        OcgBanlist prev20001101 = TimelineEngine.getPreviousBanlist(catalog, bl20001101);
        assertNotNull(prev20001101);
        assertEquals("2000-08-15", prev20001101.effectiveDate);
        String limitedLine1101 = TimelineEngine.formatBanlistCardsWithDelta(
                catalog, prev20001101, bl20001101, bl20001101.limited);
        assertTrue(limitedLine1101.contains("强夺(↑)"));
        assertTrue(limitedLine1101.contains("死者苏生(↑)"));
        assertTrue(limitedLine1101.contains("人造人-念力震慑者(↑↑)"));
        String semiLine1101 = TimelineEngine.formatBanlistCardsWithDelta(
                catalog, prev20001101, bl20001101, bl20001101.semiLimited);
        assertTrue(semiLine1101.contains("王宫的敕命(↑)"));
        assertTrue(!semiLine1101.contains("天使的施舍("));
    }

    @Test
    public void batchShowdownAllGamesLogFormatTest() {
        // 1) Verify formatActionLogFromFrames decodes raw ocgcore binary frames for a single game
        List<byte[]> sampleFrames = new ArrayList<>();
        // MSG_DRAW (p=0, count=1, card=89631139 Blue-Eyes)
        sampleFrames.add(java.nio.ByteBuffer.allocate(7).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .put((byte) cn.garymb.ygomobile.rpg.util.RpgReplayLogFormatter.MSG_DRAW)
                .put((byte) 0).put((byte) 1).putInt(89631139).array());
        // MSG_NEW_TURN (tp=0)
        sampleFrames.add(new byte[]{(byte) cn.garymb.ygomobile.rpg.util.RpgReplayLogFormatter.MSG_NEW_TURN, 0});
        // MSG_NEW_PHASE (MAIN1 = 0x04)
        sampleFrames.add(java.nio.ByteBuffer.allocate(3).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .put((byte) cn.garymb.ygomobile.rpg.util.RpgReplayLogFormatter.MSG_NEW_PHASE)
                .putShort((short) RpgAiDuelState.PHASE_MAIN1).array());
        // MSG_SUMMONING (code=89631139, p=0, loc=4, seq=2, pos=1)
        sampleFrames.add(java.nio.ByteBuffer.allocate(9).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .put((byte) cn.garymb.ygomobile.rpg.util.RpgReplayLogFormatter.MSG_SUMMONING)
                .putInt(89631139).put((byte) 0).put((byte) RpgAiDuelState.LOC_MZONE)
                .put((byte) 2).put((byte) RpgAiDuelState.POS_FACEUP_ATTACK).array());
        // MSG_DAMAGE (p=1, amt=3000)
        sampleFrames.add(java.nio.ByteBuffer.allocate(6).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .put((byte) cn.garymb.ygomobile.rpg.util.RpgReplayLogFormatter.MSG_DAMAGE)
                .put((byte) 1).putInt(3000).array());
        // MSG_WIN (winner=0, reason=1)
        sampleFrames.add(new byte[]{(byte) cn.garymb.ygomobile.rpg.util.RpgReplayLogFormatter.MSG_WIN, 0, 1});

        String singleLog = cn.garymb.ygomobile.rpg.util.RpgReplayLogFormatter.formatActionLogFromFrames(
                new String[]{"卡组A", "卡组B"}, 8000, sampleFrames,
                cn.garymb.ygomobile.rpg.util.RpgReplayLogFormatter.catalogResolver(catalog));
        assertTrue(singleLog.contains("[开局手牌] 卡组A：青眼白龙"));
        assertTrue(singleLog.contains("通常召唤「青眼白龙」"));
        assertTrue(singleLog.contains("卡组B 受到 3000 伤害 (LP 8000:5000)"));
        assertTrue(singleLog.contains("终局：卡组A 获胜"));

        // 2) Verify formatBatchShowdownLog records ALL 20 games (not just game 20)
        List<cn.garymb.ygomobile.rpg.ai.RpgAiAutoDuelModels.BatchGameLog> allLogs = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            boolean aFirst = (i % 2 == 1);
            boolean aWon = (i <= 12);
            allLogs.add(new cn.garymb.ygomobile.rpg.ai.RpgAiAutoDuelModels.BatchGameLog(
                    i, aFirst, aWon, false, aWon ? 4500 : 0, aWon ? 0 : 3200, 6 + (i % 4),
                    "━━ T1 · " + (aFirst ? "卡组A" : "卡组B") + " (LP 8000:8000) ━━\n"
                            + "T1[M1] 第" + i + "局测试动作\n"));
        }
        OcgRuleSet rule = TimelineEngine.getActiveRuleSet(catalog, "2000-05-15");
        List<Integer> deckA = java.util.Arrays.asList(89631139, 53129443);
        List<Integer> deckB = java.util.Arrays.asList(70781052, 12580477);
        cn.garymb.ygomobile.rpg.ai.RpgAiAutoDuelModels.BatchResult batch =
                new cn.garymb.ygomobile.rpg.ai.RpgAiAutoDuelModels.BatchResult(
                        "卡组A", "卡组B", "GOOD_STUFF", "DARK_VIRUS",
                        "2000-05-15", rule,
                        20, 12, 8, 0,
                        10, 7, 10, 5,
                        7.5, 420L, null,
                        allLogs, deckA, Collections.emptyList(), deckB, Collections.emptyList());

        String fullText = cn.garymb.ygomobile.rpg.util.RpgReplayLogFormatter.formatBatchShowdownLog(
                batch, batch.mainA, batch.extraA, batch.mainB, batch.extraB,
                cn.garymb.ygomobile.rpg.util.RpgReplayLogFormatter.catalogResolver(catalog));

        assertTrue(fullText.contains("AI 批量快战完整日志（共 20 局）"));
        assertTrue(fullText.contains("【逐局对战操作日志（共 20 / 20 局）】"));
        assertTrue(fullText.contains("[A方 卡组A]"));
        assertTrue(fullText.contains("[B方 卡组B]"));
        assertTrue(fullText.contains("青眼白龙"));
        assertTrue(fullText.contains("恶魔召唤"));
        for (int i = 1; i <= 20; i++) {
            assertTrue("Missing section header for game " + i,
                    fullText.contains("---------- 第 " + i + " / 20 局 ----------"));
            assertTrue("Missing action body for game " + i,
                    fullText.contains("第" + i + "局测试动作"));
        }
        // Check alternating first-player header: game 1 = A first, game 2 = B first
        assertTrue(fullText.contains("先攻(P0)：卡组A（A方） | 后攻(P1)：卡组B（B方）"));
        assertTrue(fullText.contains("先攻(P0)：卡组B（B方） | 后攻(P1)：卡组A（A方）"));
    }

    @Test
    public void testDailyBattleRecordIsolatedPerTimelineDate() {
        RpgProfile profile = new RpgProfile();
        profile.recordDailyBattleOutcome("2000-05-15", true, false);
        profile.recordDailyBattleOutcome("2000-05-15", true, false);
        profile.recordDailyBattleOutcome("2000-05-15", false, false);
        profile.recordDailyBattleOutcome("2000-05-15", false, true);
        profile.recordDailyBattleOutcome("2000-05-16", false, false);

        RpgProfile.DailyBattleRecord d1 = profile.getDailyBattleRecord("2000-05-15");
        assertEquals(2, d1.wins);
        assertEquals(1, d1.losses);
        assertEquals(1, d1.draws);
        assertEquals(4, d1.getTotal());

        RpgProfile.DailyBattleRecord d2 = profile.getDailyBattleRecord("2000-05-16");
        assertEquals(0, d2.wins);
        assertEquals(1, d2.losses);
        assertEquals(0, d2.draws);

        RpgProfile.DailyBattleRecord d3 = profile.getDailyBattleRecord("2000-05-17");
        assertEquals(0, d3.getTotal());
    }

    @Test
    public void testDistinctPlayerDecksRatedSeparatelyAndResortAiOpponentsWithoutLeakingToNextAnchor() {
        EraBountyCalibrator.clearCustomSnapshots();
        EraBountyCalibrator.configureEloAnchorDates(catalog);
        try {
            final String day = "2000-05-15";           // Banlist change -> independent anchor
            final String sameEpochDay = "2000-05-16";  // No new card/rule/banlist/errata -> binds to 2000-05-15
            final String nextAnchorDay = "2000-05-18"; // Series 2 errata -> new independent anchor
            RpgProfile profile = new RpgProfile();
            profile.currentTimelineDate = day;

            // Create two distinct saved decks + one modified unsaved deck
            profile.activeDeckMain = new ArrayList<>(Arrays.asList(89631139, 70781052, 4031928, 53129443));
            profile.activeDeckExtra = new ArrayList<>();
            RpgProfile.SavedDeck deckA = profile.saveCurrentDeck("红莲Beat");

            profile.activeDeckMain = new ArrayList<>(Arrays.asList(46986414, 38033121, 55144522, 79571449));
            RpgProfile.SavedDeck deckB = profile.saveCurrentDeck("暗黑控制");

            profile.loadSavedDeck(deckA.id);
            RpgProfile.PlayerDeckIdentity idA = profile.resolveActivePlayerDeckIdentity();
            profile.loadSavedDeck(deckB.id);
            RpgProfile.PlayerDeckIdentity idB = profile.resolveActivePlayerDeckIdentity();
            // Modify deckB without saving -> must get a 3rd distinct key
            profile.activeDeckMain.add(44095762);
            RpgProfile.PlayerDeckIdentity idBMod = profile.resolveActivePlayerDeckIdentity();

            assertNotEquals(idA.key, idB.key);
            assertNotEquals(idB.key, idBMod.key);
            assertTrue(RpgProfile.isPlayerDeckId(idA.key));
            assertTrue(RpgProfile.isPlayerDeckId(idB.key));
            assertEquals("红莲Beat", idA.displayName);
            assertEquals("暗黑控制", idB.displayName);

            List<AiOpponent> opps = new ArrayList<>(TimelineEngine.getAvailableOpponents(
                    AiDeckGenerator.getDemoOpponents(), day));
            EraBountyCalibrator.sortOpponentsByEloDesc(opps, day);
            AiOpponent weakAi = opps.get(opps.size() - 1);
            EraBountyCalibrator.RewardTriple weakBefore = EraBountyCalibrator.resolve(weakAi.id, day);
            EraBountyCalibrator.RewardTriple nextAnchorWeakBefore = EraBountyCalibrator.resolve(weakAi.id, nextAnchorDay);
            assertNotNull(weakBefore);
            assertNotNull(nextAnchorWeakBefore);

            // Deck A dominates the entire roster (wins 4-0 vs every AI)
            for (AiOpponent opp : opps) {
                for (int g = 0; g < 4; g++) {
                    profile.recordPlayerDeckEloMatch(day, idA.key, idA.displayName, opp.id, true, false);
                }
            }
            // Deck B loses 0-20 exclusively to the weakest AI -> boosts weakAi's Elo/bounty dramatically
            for (int g = 0; g < 20; g++) {
                profile.recordPlayerDeckEloMatch(day, idB.key, idB.displayName, weakAi.id, false, false);
            }

            assertTrue(EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(day, profile));
            assertTrue(EraBountyCalibrator.hasDailyLiveSnapshot(day));
            assertTrue("Non-meta day 2000-05-16 should bind directly to 2000-05-15",
                    EraBountyCalibrator.hasDailyLiveSnapshot(sameEpochDay));
            assertFalse("Next errata anchor 2000-05-18 must start fresh",
                    EraBountyCalibrator.hasDailyLiveSnapshot(nextAnchorDay));

            EraBountyCalibrator.RewardTriple calA = EraBountyCalibrator.resolve(idA.key, day);
            EraBountyCalibrator.RewardTriple calB = EraBountyCalibrator.resolve(idB.key, day);
            assertNotNull(calA);
            assertNotNull(calB);
            assertTrue("Strong Deck A Elo (" + calA.benchmarkElo + ") must far exceed weak Deck B Elo ("
                    + calB.benchmarkElo + ")", calA.benchmarkElo > calB.benchmarkElo + 300);

            // Non-meta day 2000-05-16 shares exact same player + AI Elo as 2000-05-15
            assertEquals(calA.benchmarkElo, EraBountyCalibrator.resolve(idA.key, sameEpochDay).benchmarkElo);
            assertEquals(calB.benchmarkElo, EraBountyCalibrator.resolve(idB.key, sameEpochDay).benchmarkElo);

            // Unified daily leaderboard must contain both player decks and all active AIs
            List<EraBountyCalibrator.RankedRating> board = EraBountyCalibrator.getDailyLeaderboard(day);
            assertEquals(opps.size() + 2, board.size());
            assertEquals("Undefeated Deck A should rank #1", idA.key, board.get(0).id);

            // Weak AI gained Elo & bounty from crushing Deck B
            EraBountyCalibrator.RewardTriple weakAfter = EraBountyCalibrator.resolve(weakAi.id, day);
            assertNotNull(weakAfter);
            assertTrue("Weak AI Elo should rise after winning 20 games vs Deck B (before="
                            + weakBefore.benchmarkElo + ", after=" + weakAfter.benchmarkElo + ")",
                    weakAfter.benchmarkElo > weakBefore.benchmarkElo);

            // Next true meta-anchor (2000-05-18) must NOT inherit 2000-05-15's player decks or Elo shift
            assertNull(EraBountyCalibrator.resolve(idA.key, nextAnchorDay));
            assertNull(EraBountyCalibrator.resolve(idB.key, nextAnchorDay));
            EraBountyCalibrator.RewardTriple nextAnchorWeakAfter = EraBountyCalibrator.resolve(weakAi.id, nextAnchorDay);
            assertNotNull(nextAnchorWeakAfter);
            assertEquals(nextAnchorWeakBefore.benchmarkElo, nextAnchorWeakAfter.benchmarkElo);
            assertEquals(nextAnchorWeakBefore.win, nextAnchorWeakAfter.win);
        } finally {
            EraBountyCalibrator.clearCustomSnapshots();
            EraBountyCalibrator.configureEloAnchorDates(null);
        }
    }

    @Test
    public void testNoMetaChangeDatesBindBidirectionallyToPreviousAnchor() {
        EraBountyCalibrator.clearCustomSnapshots();
        EraBountyCalibrator.configureEloAnchorDates(catalog);
        try {
            // Pure reprint packs/events & anime/filler dates MUST bind to their preceding meta-anchor
            assertEquals("1999-06-01", EraBountyCalibrator.resolveEloAnchorDate("1999-06-21")); // V-Jump reprint promo (0 new cards)
            assertEquals("2000-05-21", EraBountyCalibrator.resolveEloAnchorDate("2000-06-06")); // Anime ep / no meta change
            assertEquals("2000-05-21", EraBountyCalibrator.resolveEloAnchorDate("2000-06-23")); // Booster R1 reprint pack (0 new cards)
            assertEquals("2000-08-27", EraBountyCalibrator.resolveEloAnchorDate("2000-09-09")); // Booster R2 reprint pack (0 new cards)
            assertEquals("2000-09-28", EraBountyCalibrator.resolveEloAnchorDate("2000-10-26")); // Dark Revival reprint pack (0 new cards)
            assertTrue(EraBountyCalibrator.isDateBoundToPreviousAnchor("2000-06-23"));

            // Dates with actual new cards / rules / banlists / errata MUST stay independent anchors
            assertEquals("2000-04-20", EraBountyCalibrator.resolveEloAnchorDate("2000-04-20")); // Rule + Magic Ruler
            assertEquals("2000-05-18", EraBountyCalibrator.resolveEloAnchorDate("2000-05-18")); // Series 2 errata
            assertEquals("2000-07-13", EraBountyCalibrator.resolveEloAnchorDate("2000-07-13")); // Pharaoh's Servant new cards
            assertEquals("2000-07-15", EraBountyCalibrator.resolveEloAnchorDate("2000-07-15")); // Banlist update
            assertFalse(EraBountyCalibrator.isDateBoundToPreviousAnchor("2000-07-13"));

            final String anchorDay = "2000-05-21";
            final String reprintDay = "2000-06-23"; // Booster R1 (0 new cards -> bound to 2000-05-21)
            final String nextMetaDay = "2000-07-13";
            final String deckKey = RpgProfile.PLAYER_DECK_ID_PREFIX + "deck_bind";

            RpgProfile profile = new RpgProfile();
            // 1. Play 2 wins on anchorDay (2000-05-21)
            profile.recordPlayerDeckEloMatch(anchorDay, deckKey, "绑定测试卡组", "ai_hand_control", true, false);
            profile.recordPlayerDeckEloMatch(anchorDay, deckKey, "绑定测试卡组", "ai_hand_control", true, false);
            assertTrue(EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(anchorDay, profile));

            int eloAfterAnchor = EraBountyCalibrator.resolve(deckKey, anchorDay).benchmarkElo;
            assertEquals("Reprint day must immediately share anchor day's player Elo",
                    eloAfterAnchor, EraBountyCalibrator.resolve(deckKey, reprintDay).benchmarkElo);

            // 2. Play 10 losses on reprintDay (2000-06-23) -> must synchronously update anchorDay (2000-05-21)!
            for (int i = 0; i < 10; i++) {
                profile.recordPlayerDeckEloMatch(reprintDay, deckKey, "绑定测试卡组", "ai_street_novice", false, false);
            }
            assertTrue(EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(reprintDay, profile));

            int eloAnchorSynced = EraBountyCalibrator.resolve(deckKey, anchorDay).benchmarkElo;
            int eloReprintSynced = EraBountyCalibrator.resolve(deckKey, reprintDay).benchmarkElo;
            assertEquals("Elo change on bound reprintDay must sync identically back to anchorDay",
                    eloAnchorSynced, eloReprintSynced);
            assertTrue("Player deck Elo should drop after 10 losses vs weak AI on bound day",
                    eloAnchorSynced < eloAfterAnchor);
            assertEquals(EraBountyCalibrator.resolve("ai_street_novice", anchorDay).benchmarkElo,
                    EraBountyCalibrator.resolve("ai_street_novice", reprintDay).benchmarkElo);

            // History trend snapshots must NOT contain a duplicate point for non-anchor reprintDay (2000-06-23)
            for (EraBountyCalibrator.EloTimelineSnapshot snap : EraBountyCalibrator.getEloHistorySnapshots(null)) {
                assertNotEquals("Bound non-meta date must not spawn duplicate Elo trend snapshot",
                        reprintDay, snap.date);
            }

            // Next true meta anchor (2000-07-13) stays isolated
            assertNull(EraBountyCalibrator.resolve(deckKey, nextMetaDay));

            // 3. Legacy save migration: matches persisted under non-anchor reprintDay merge into anchorDay on sync
            RpgProfile legacy = new RpgProfile();
            legacy.recordPlayerDeckEloMatch(reprintDay, deckKey, "旧存档卡组", "ai_hand_control", true, false);
            EraBountyCalibrator.syncProfileSnapshots(legacy);
            assertFalse(legacy.dailyPlayerEloHistory.containsKey(reprintDay));
            assertTrue(legacy.hasPlayerEloHistoryForDate(anchorDay));
            assertNotNull(EraBountyCalibrator.resolve(deckKey, anchorDay));
            assertEquals(EraBountyCalibrator.resolve(deckKey, anchorDay).benchmarkElo,
                    EraBountyCalibrator.resolve(deckKey, reprintDay).benchmarkElo);
        } finally {
            EraBountyCalibrator.clearCustomSnapshots();
            EraBountyCalibrator.configureEloAnchorDates(null);
        }
    }

    @Test
    public void testEraBattleRecordAggregatesAcrossUnchangedMetaDates() {
        EraBountyCalibrator.clearCustomSnapshots();
        EraBountyCalibrator.configureEloAnchorDates(catalog);
        try {
            // 2000-08-27 is a real meta anchor; 2000-09-09 (Booster R2 reprint, 0 new cards) binds to 2000-08-27.
            // 2000-09-28 is the next real meta anchor (new cards), and 2000-10-26 (Dark Revival reprint) binds to 2000-09-28.
            final String anchor1 = "2000-08-27";
            final String bound1 = "2000-09-09";
            final String anchor2 = "2000-09-28";
            final String bound2 = "2000-10-26";
            assertEquals(anchor1, EraBountyCalibrator.resolveEloAnchorDate(bound1));
            assertEquals(anchor2, EraBountyCalibrator.resolveEloAnchorDate(bound2));

            RpgProfile profile = new RpgProfile();
            profile.recordDailyBattleOutcome(anchor1, true, false);
            profile.recordDailyBattleOutcome(anchor1, true, false);
            profile.recordDailyBattleOutcome(anchor1, false, false);
            profile.recordDailyBattleOutcome(bound1, true, false);
            profile.recordDailyBattleOutcome(bound1, false, true);
            profile.recordDailyBattleOutcome(anchor2, false, false);
            profile.recordDailyBattleOutcome(bound2, true, false);

            // Both anchor1 and bound1 report the full combined record since anchor1: 3W 1L 1D
            RpgProfile.DailyBattleRecord era1AtAnchor = EraBountyCalibrator.getEraBattleRecord(profile, anchor1);
            RpgProfile.DailyBattleRecord era1AtBound = EraBountyCalibrator.getEraBattleRecord(profile, bound1);
            assertEquals(3, era1AtAnchor.wins);
            assertEquals(1, era1AtAnchor.losses);
            assertEquals(1, era1AtAnchor.draws);
            assertEquals(3, era1AtBound.wins);
            assertEquals(1, era1AtBound.losses);
            assertEquals(1, era1AtBound.draws);

            // Next meta era (anchor2 / bound2) is completely isolated: 1W 1L 0D
            RpgProfile.DailyBattleRecord era2AtAnchor = EraBountyCalibrator.getEraBattleRecord(profile, anchor2);
            RpgProfile.DailyBattleRecord era2AtBound = EraBountyCalibrator.getEraBattleRecord(profile, bound2);
            assertEquals(1, era2AtAnchor.wins);
            assertEquals(1, era2AtAnchor.losses);
            assertEquals(0, era2AtAnchor.draws);
            assertEquals(1, era2AtBound.wins);
            assertEquals(1, era2AtBound.losses);
            assertEquals(0, era2AtBound.draws);

            // Raw per-day records remain non-destructively preserved
            assertEquals(2, profile.getDailyBattleRecord(anchor1).wins);
            assertEquals(1, profile.getDailyBattleRecord(bound1).wins);
        } finally {
            EraBountyCalibrator.clearCustomSnapshots();
            EraBountyCalibrator.configureEloAnchorDates(null);
        }
    }

    @Test
    public void testRecalculateEloResetsPlayerHistoryAndUsesPureAiBaseline() {
        EraBountyCalibrator.clearCustomSnapshots();
        try {
            final String day = "2000-05-15";
            RpgProfile profile = new RpgProfile();
            profile.currentTimelineDate = day;

            String deckKey = RpgProfile.PLAYER_DECK_ID_PREFIX + "deck_test";
            profile.recordPlayerDeckEloMatch(day, deckKey, "测试卡组", "ai_hand_control", true, false);
            profile.recordPlayerDeckEloMatch(day, deckKey, "测试卡组", "ai_hand_control", true, false);
            assertTrue(EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(day, profile));
            assertNotNull(EraBountyCalibrator.resolve(deckKey, day));
            assertTrue(EraBountyCalibrator.hasDailyLiveSnapshot(day));

            // Simulate user clicking 🔄重算Elo: clears curDate player history + applies pure AI custom snapshot
            assertTrue(profile.clearPlayerEloHistoryForDate(day));
            EraBountyCalibrator.removeDailyLiveSnapshot(day);

            Map<String, RpgProfile.CustomEloEntry> pureAiEntries = new LinkedHashMap<>();
            pureAiEntries.put("ai_hand_control", new RpgProfile.CustomEloEntry(1720, 78.0));
            pureAiEntries.put("ai_virus_control", new RpgProfile.CustomEloEntry(1610, 63.0));
            pureAiEntries.put("ai_street_novice", new RpgProfile.CustomEloEntry(1180, 15.0));
            EraBountyCalibrator.putCustomSnapshot(day, pureAiEntries);
            profile.putCustomEloSnapshot(day, pureAiEntries);

            assertFalse(profile.hasPlayerEloHistoryForDate(day));
            assertFalse(EraBountyCalibrator.hasDailyLiveSnapshot(day));
            assertNull("Player deck must be removed from Elo ranking after 🔄重算Elo reset",
                    EraBountyCalibrator.resolve(deckKey, day));
            assertEquals(1720, EraBountyCalibrator.resolve("ai_hand_control", day).benchmarkElo);

            // Re-syncing profile after reset must stay pure AI
            EraBountyCalibrator.syncProfileSnapshots(profile);
            assertNull(EraBountyCalibrator.resolve(deckKey, day));
            assertEquals(1720, EraBountyCalibrator.resolve("ai_hand_control", day).benchmarkElo);
        } finally {
            EraBountyCalibrator.clearCustomSnapshots();
        }
    }

    @Test
    public void testDailyRecordAndPlayerEloHistoryGsonRoundTripAndSync() {
        EraBountyCalibrator.clearCustomSnapshots();
        try {
            final String day = "2000-05-15";
            RpgProfile profile = new RpgProfile();
            profile.currentTimelineDate = day;
            profile.recordDailyBattleOutcome(day, true, false);
            profile.recordDailyBattleOutcome(day, false, false);

            String deckKey = RpgProfile.PLAYER_DECK_ID_PREFIX + "deck_persist";
            profile.recordPlayerDeckEloMatch(day, deckKey, "持久化卡组", "ai_hand_control", true, false);
            profile.recordPlayerDeckEloMatch(day, deckKey, "持久化卡组", "ai_virus_control", false, false);

            Map<String, int[]> pairMatrix = new LinkedHashMap<>();
            pairMatrix.put("ai_hand_control|ai_virus_control", new int[]{6, 2, 0});
            profile.putCustomAiPairMatrix(day, pairMatrix);

            com.google.gson.Gson gson = new com.google.gson.Gson();
            String json = gson.toJson(profile);
            RpgProfile restored = gson.fromJson(json, RpgProfile.class);

            assertEquals(1, restored.getDailyBattleRecord(day).wins);
            assertEquals(1, restored.getDailyBattleRecord(day).losses);
            assertTrue(restored.hasPlayerEloHistoryForDate(day));
            assertNotNull(restored.getCustomAiPairMatrix(day));
            assertEquals(6, restored.getCustomAiPairMatrix(day).get("ai_hand_control|ai_virus_control")[0]);

            EraBountyCalibrator.syncProfileSnapshots(restored);
            assertTrue(EraBountyCalibrator.hasDailyLiveSnapshot(day));
            EraBountyCalibrator.RewardTriple rt = EraBountyCalibrator.resolve(deckKey, day);
            assertNotNull("Player deck Elo should restore automatically via syncProfileSnapshots", rt);
            assertEquals("持久化卡组", EraBountyCalibrator.getPlayerDeckDisplayName(deckKey));
        } finally {
            EraBountyCalibrator.clearCustomSnapshots();
        }
    }

    @Test
    public void testRandomMatchmakingFavorsCloserEloOpponents() {
        // Weight function monotonicity, symmetry, and positive floor
        double w0 = EraBountyCalibrator.computeMatchmakingWeight(1500, 1500);
        double w50 = EraBountyCalibrator.computeMatchmakingWeight(1500, 1550);
        double w50Neg = EraBountyCalibrator.computeMatchmakingWeight(1500, 1450);
        double w200 = EraBountyCalibrator.computeMatchmakingWeight(1500, 1700);
        double w500 = EraBountyCalibrator.computeMatchmakingWeight(1500, 2000);
        assertEquals(w50, w50Neg, 1e-9);
        assertTrue("Closer Elo must yield strictly higher weight", w0 > w50 && w50 > w200 && w200 > w500);
        assertTrue("Even distant opponent keeps positive floor weight", w500 >= EraBountyCalibrator.MATCHMAKING_WEIGHT_FLOOR);

        // Empirical sampling on a real multi-opponent OCG date
        String date = "2000-07-13";
        List<AiOpponent> pool = new ArrayList<>();
        for (AiOpponent candidate : AiDeckGenerator.getDemoOpponents()) {
            if (candidate.isActiveOn(date)) {
                pool.add(candidate);
            }
        }
        assertTrue("Need multiple opponents for matchmaking distribution test", pool.size() >= 4);
        EraBountyCalibrator.sortOpponentsByEloDesc(pool, date);
        AiOpponent highest = pool.get(0);
        AiOpponent lowest = pool.get(pool.size() - 1);
        int highElo = EraBountyCalibrator.resolve(highest.id, date).benchmarkElo;
        int lowElo = EraBountyCalibrator.resolve(lowest.id, date).benchmarkElo;
        assertTrue("Expected meaningful Elo spread between top and bottom opponents", highElo - lowElo >= 300);

        // Edge cases
        assertNull(EraBountyCalibrator.pickRandomMatchedOpponent(Collections.emptyList(), 1500, date, new Random(1)));
        assertEquals(highest.id, EraBountyCalibrator.pickRandomMatchedOpponent(
                Collections.singletonList(highest), 1500, date, new Random(1)).id);

        // Sampling near top Elo strongly favors highest over lowest
        Random rngHigh = new Random(20261209L);
        int pickedHighWhenHigh = 0;
        int pickedLowWhenHigh = 0;
        for (int i = 0; i < 5000; i++) {
            AiOpponent picked = EraBountyCalibrator.pickRandomMatchedOpponent(pool, highElo, date, rngHigh);
            assertNotNull(picked);
            if (highest.id.equals(picked.id)) pickedHighWhenHigh++;
            if (lowest.id.equals(picked.id)) pickedLowWhenHigh++;
        }
        assertTrue("Near-Elo top opponent (" + pickedHighWhenHigh + ") must be picked much more often than distant bottom opponent ("
                + pickedLowWhenHigh + ")", pickedHighWhenHigh > pickedLowWhenHigh * 5);

        // Sampling near bottom Elo strongly favors lowest over highest
        Random rngLow = new Random(20261210L);
        int pickedHighWhenLow = 0;
        int pickedLowWhenLow = 0;
        for (int i = 0; i < 5000; i++) {
            AiOpponent picked = EraBountyCalibrator.pickRandomMatchedOpponent(pool, lowElo, date, rngLow);
            assertNotNull(picked);
            if (highest.id.equals(picked.id)) pickedHighWhenLow++;
            if (lowest.id.equals(picked.id)) pickedLowWhenLow++;
        }
        assertTrue("Near-Elo bottom opponent (" + pickedLowWhenLow + ") must be picked much more often than distant top opponent ("
                + pickedHighWhenLow + ")", pickedLowWhenLow > pickedHighWhenLow * 5);
    }

    @Test
    public void testRandomDuelSessionFlagSeparatesTargetedDuels() {
        AiOpponent opp = AiDeckGenerator.getDemoOpponents().get(0);
        try {
            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.beginRpgDuel(opp);
            assertTrue(cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.hasActiveRpgDuel());
            assertFalse("Targeted manual duel must NOT be marked as random match",
                    cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.isActiveDuelRandomMatch());

            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.beginRpgRandomDuel(opp);
            assertTrue(cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.hasActiveRpgDuel());
            assertTrue("Random duel must be marked as random match",
                    cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.isActiveDuelRandomMatch());

            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.cancelActiveRpgDuel();
            assertFalse(cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.hasActiveRpgDuel());
            assertFalse(cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.isActiveDuelRandomMatch());
        } finally {
            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.cancelActiveRpgDuel();
        }
    }

    @Test
    public void testHybridRankEloMatchmakingHandlesLargeEloCliffsAndOrderInvariance() {
        // 1. Upward +450 Elo cliff: #2 player (1565) chasing runaway #1 (2015) must still get >= 12% match chance
        int[] runawayTopPool = {2015, 1560, 1550, 1540, 1520, 1500, 1480, 1450, 1420, 1380, 1320, 1200};
        double[] probsTop = EraBountyCalibrator.computeMatchmakingProbabilitiesForElos(runawayTopPool, 1565);
        double sum = 0.0;
        for (double p : probsTop) {
            assertTrue(p > 0.0);
            sum += p;
        }
        assertEquals(1.0, sum, 1e-9);
        assertTrue("Immediate rank #1 across +450 Elo cliff should keep >= 12% probability, got " + probsTop[0],
                probsTop[0] >= 0.12);
        assertTrue("Immediate close-Elo peer #2 should remain highest", probsTop[1] > probsTop[0]);
        assertTrue("Distant #12 should stay < 2%", probsTop[11] < 0.02);

        // 2. Downward -646 Elo cliff (real 1999-06-01 distribution): 914 punching bag stays well below true peers
        int[] cliffBelowPool = {1668, 1597, 1597, 1583, 1583, 1555, 914};
        double[] probsBelow = EraBountyCalibrator.computeMatchmakingProbabilitiesForElos(cliffBelowPool, 1560);
        assertEquals("Tied opponents must receive identical probabilities", probsBelow[1], probsBelow[2], 1e-12);
        assertEquals("Tied opponents must receive identical probabilities", probsBelow[3], probsBelow[4], 1e-12);
        assertTrue("Punching bag 646 Elo below must be matched far less often than close peer #6",
                probsBelow[6] < probsBelow[5] * 0.55);
        assertTrue("Punching bag 646 Elo below must be matched far less often than close peers #4/#5",
                probsBelow[6] < probsBelow[4] * 0.60);

        // 3. Top-of-ladder defending crown (+300 Elo above #1 AI): strictly prioritizes #1 > #2 > #3 > #12
        double[] probsCrown = EraBountyCalibrator.computeMatchmakingProbabilitiesForElos(runawayTopPool, 2315);
        assertTrue("#1 AI must be highest challenger", probsCrown[0] > probsCrown[1]);
        assertTrue("#2 AI must beat #3 AI", probsCrown[1] > probsCrown[2]);
        assertTrue("#2 AI must be much more frequent than #12 AI", probsCrown[1] > probsCrown[11] * 4.0);

        // 4. Order-invariance: permuting input array preserves exact per-opponent probabilities
        int[] shuffled = {1200, 1550, 2015, 1480, 1560, 1320, 1520, 1450, 1540, 1380, 1500, 1420};
        double[] probsShuffled = EraBountyCalibrator.computeMatchmakingProbabilitiesForElos(shuffled, 1565);
        assertEquals(probsTop[0], probsShuffled[2], 1e-12);  // 2015
        assertEquals(probsTop[1], probsShuffled[4], 1e-12);  // 1560
        assertEquals(probsTop[11], probsShuffled[0], 1e-12); // 1200
    }

    @Test
    public void testConcurrentAiRandomRoundPairingCoversEveryAiWithoutSelfOrPlayerMatch() {
        // Case A: 9 active AIs (1999-08-27) -> 1 played vs player, 8 remaining -> 4 clean disjoint pairs
        String evenDate = "1999-08-27";
        List<AiOpponent> opps9 = TimelineEngine.getAvailableOpponents(AiDeckGenerator.getDemoOpponents(), evenDate);
        assertEquals(9, opps9.size());
        String playerOpp9 = opps9.get(0).id;
        List<EraBountyCalibrator.AiPairing> pairsEven = EraBountyCalibrator.pairRandomAiConcurrentRound(
                opps9, playerOpp9, evenDate, new Random(101L));
        assertEquals(4, pairsEven.size());
        java.util.Set<String> seenEven = new java.util.HashSet<>();
        for (EraBountyCalibrator.AiPairing p : pairsEven) {
            assertFalse("No bonus match needed when remaining count is even", p.isBonusMatch);
            assertNotEquals("AI must never pair with itself", p.sideA.id, p.sideB.id);
            assertNotEquals(playerOpp9, p.sideA.id);
            assertNotEquals(playerOpp9, p.sideB.id);
            assertTrue("Disjoint pairing must not duplicate AI " + p.sideA.id, seenEven.add(p.sideA.id));
            assertTrue("Disjoint pairing must not duplicate AI " + p.sideB.id, seenEven.add(p.sideB.id));
        }
        assertEquals(8, seenEven.size());

        // Case B: 10 active AIs (1999-11-18) -> 1 played vs player, 9 remaining -> 4 disjoint + 1 bonus match
        String oddDate = "1999-11-18";
        List<AiOpponent> opps10 = TimelineEngine.getAvailableOpponents(AiDeckGenerator.getDemoOpponents(), oddDate);
        assertEquals(10, opps10.size());
        String playerOpp10 = opps10.get(0).id;
        List<EraBountyCalibrator.AiPairing> pairsOdd = EraBountyCalibrator.pairRandomAiConcurrentRound(
                opps10, playerOpp10, oddDate, new Random(202L));
        assertEquals(5, pairsOdd.size());
        int bonusCount = 0;
        java.util.Set<String> seenOdd = new java.util.HashSet<>();
        for (EraBountyCalibrator.AiPairing p : pairsOdd) {
            assertNotEquals("AI must never pair with itself", p.sideA.id, p.sideB.id);
            if (p.isBonusMatch) bonusCount++;
            seenOdd.add(p.sideA.id);
            seenOdd.add(p.sideB.id);
        }
        assertEquals(1, bonusCount);
        for (AiOpponent opp : opps10) {
            if (!opp.id.equals(playerOpp10)) {
                assertTrue("Every remaining AI must be paired: missing " + opp.id, seenOdd.contains(opp.id));
            }
        }

        // Case C: Minimal 2-AI pool -> 1 pairing between the 2 AIs
        List<AiOpponent> twoOpps = opps9.subList(0, 2);
        List<EraBountyCalibrator.AiPairing> pairsTwo = EraBountyCalibrator.pairRandomAiConcurrentRound(
                twoOpps, twoOpps.get(0).id, evenDate, new Random(303L));
        assertEquals(1, pairsTwo.size());
        assertNotEquals(pairsTwo.get(0).sideA.id, pairsTwo.get(0).sideB.id);
    }

    @Test
    public void testDailyAiRandomMatchesFoldIntoEloBountySortAndResetCleanly() {
        EraBountyCalibrator.clearCustomSnapshots();
        try {
            final String day = "2000-07-13";
            List<AiOpponent> opps = new ArrayList<>(
                    TimelineEngine.getAvailableOpponents(AiDeckGenerator.getDemoOpponents(), day));
            EraBountyCalibrator.sortOpponentsByEloDesc(opps, day);
            AiOpponent topAi = opps.get(0);
            AiOpponent bottomAi = opps.get(opps.size() - 1);

            int topBefore = EraBountyCalibrator.resolve(topAi.id, day).benchmarkElo;
            int botBefore = EraBountyCalibrator.resolve(bottomAi.id, day).benchmarkElo;

            RpgProfile profile = new RpgProfile();
            profile.currentTimelineDate = day;
            // Record upset AI-vs-AI random-round wins for bottomAi over topAi
            for (int i = 0; i < 6; i++) {
                profile.recordDailyAiRandomMatch(day, bottomAi.id, topAi.id, true, false);
            }
            assertTrue(profile.hasDailyAiRandomMatchesForDate(day));
            assertTrue(EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(day, profile));
            assertTrue(EraBountyCalibrator.hasDailyLiveSnapshot(day));

            int topAfter = EraBountyCalibrator.resolve(topAi.id, day).benchmarkElo;
            int botAfter = EraBountyCalibrator.resolve(bottomAi.id, day).benchmarkElo;
            assertTrue("Underdog AI winning random-round matches must gain Elo (" + botBefore + " -> " + botAfter + ")",
                    botAfter > botBefore + 15);
            assertTrue("Favorite AI losing random-round matches must lose Elo (" + topBefore + " -> " + topAfter + ")",
                    topAfter < topBefore - 15);

            // Gson persistence + syncProfileSnapshots restores exact live Elo
            com.google.gson.Gson gson = new com.google.gson.Gson();
            RpgProfile restored = gson.fromJson(gson.toJson(profile), RpgProfile.class);
            EraBountyCalibrator.clearCustomSnapshots();
            EraBountyCalibrator.syncProfileSnapshots(restored);
            assertEquals(botAfter, EraBountyCalibrator.resolve(bottomAi.id, day).benchmarkElo);
            assertEquals(topAfter, EraBountyCalibrator.resolve(topAi.id, day).benchmarkElo);

            // Clearing AI random matches cleanly reverts Elo back to baseline
            assertTrue(restored.clearDailyAiRandomMatchesForDate(day));
            assertFalse(EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(day, restored));
            assertEquals(botBefore, EraBountyCalibrator.resolve(bottomAi.id, day).benchmarkElo);
            assertEquals(topBefore, EraBountyCalibrator.resolve(topAi.id, day).benchmarkElo);
        } finally {
            EraBountyCalibrator.clearCustomSnapshots();
        }
    }

    @Test
    public void testPlayerDeckEloPriorClimbsSteadilyWithoutShiftingBystanderAis() {
        EraBountyCalibrator.clearCustomSnapshots();
        try {
            final String day = "2000-07-13";
            List<AiOpponent> opps = new ArrayList<>(
                    TimelineEngine.getAvailableOpponents(AiDeckGenerator.getDemoOpponents(), day));
            EraBountyCalibrator.sortOpponentsByEloDesc(opps, day);
            assertTrue("Expected at least 8 AIs on 2000-07-13", opps.size() >= 8);

            AiOpponent rank1Ai = opps.get(0);
            AiOpponent rank2Ai = opps.get(1);
            AiOpponent rank3Ai = opps.get(2);
            AiOpponent rank6Ai = opps.get(5);
            AiOpponent bystanderAi = opps.get(opps.size() - 1);

            int rank1Base = EraBountyCalibrator.resolve(rank1Ai.id, day).benchmarkElo;
            int bystanderBase = EraBountyCalibrator.resolve(bystanderAi.id, day).benchmarkElo;

            RpgProfile profile = new RpgProfile();
            profile.currentTimelineDate = day;
            final String deckKey = "player_deck:prior_test";

            // 1) Win 1st game vs #6 AI -> should climb modestly (~+30..45 Elo), NOT vault straight to #1/#2!
            profile.recordPlayerDeckEloMatch(day, deckKey, "测试卡组", rank6Ai.id, true, false);
            assertTrue(EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(day, profile));
            int elo1W = EraBountyCalibrator.resolve(deckKey, day).benchmarkElo;
            int[] rank1W = EraBountyCalibrator.getUnifiedRank(deckKey, day);
            int bystanderAfter1W = EraBountyCalibrator.resolve(bystanderAi.id, day).benchmarkElo;
            assertTrue("1st win vs #6 should land in 1520..1555, got " + elo1W, elo1W >= 1520 && elo1W <= 1555);
            assertTrue("1st win vs #6 must NOT vault to #1 or #2, got rank #" + rank1W[0], rank1W[0] >= 3);
            assertTrue("Bystander AI Elo stays close to baseline on synthetic live matrix (was "
                    + bystanderBase + ", now " + bystanderAfter1W + ")",
                    Math.abs(bystanderAfter1W - bystanderBase) <= 10);

            // 2) Win 2nd game vs #3 AI -> climbs further (~1555..1590), still not crushing #1 by 100 Elo!
            profile.recordPlayerDeckEloMatch(day, deckKey, "测试卡组", rank3Ai.id, true, false);
            assertTrue(EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(day, profile));
            int elo2W = EraBountyCalibrator.resolve(deckKey, day).benchmarkElo;
            assertTrue("2nd win (+#3) should strictly increase Elo (" + elo1W + " -> " + elo2W + ")", elo2W > elo1W + 20);
            assertTrue("2nd win should not overfit past 1605, got " + elo2W, elo2W <= 1605);

            // 3) Win 3rd (#2) + 4th (#1) + 5th (#1) -> climbs solidly into upper contender range (~1650+),
            //    and a sustained 10-0 streak against the dominant #1 AI (1743 Elo) legitimately claims #1!
            profile.recordPlayerDeckEloMatch(day, deckKey, "测试卡组", rank2Ai.id, true, false);
            profile.recordPlayerDeckEloMatch(day, deckKey, "测试卡组", rank1Ai.id, true, false);
            profile.recordPlayerDeckEloMatch(day, deckKey, "测试卡组", rank1Ai.id, true, false);
            assertTrue(EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(day, profile));
            int elo5W = EraBountyCalibrator.resolve(deckKey, day).benchmarkElo;
            assertTrue("5-0 streak against top AIs should reach 1640+, got " + elo5W, elo5W >= 1640);
            assertTrue("5-0 streak should strictly beat 2-0 Elo (" + elo2W + " -> " + elo5W + ")", elo5W > elo2W + 60);

            for (int extra = 0; extra < 5; extra++) {
                profile.recordPlayerDeckEloMatch(day, deckKey, "测试卡组", rank1Ai.id, true, false);
            }
            assertTrue(EraBountyCalibrator.recomputeDailyEloWithPlayerHistory(day, profile));
            int elo10W = EraBountyCalibrator.resolve(deckKey, day).benchmarkElo;
            int[] rank10W = EraBountyCalibrator.getUnifiedRank(deckKey, day);
            int bystanderAfter10W = EraBountyCalibrator.resolve(bystanderAi.id, day).benchmarkElo;
            assertTrue("10-0 streak including 7 wins over #1 should surpass old #1 (" + rank1Base + "), got " + elo10W,
                    elo10W > rank1Base);
            assertEquals("10-0 streak over top AIs should legitimately reach #1", 1, rank10W[0]);
            assertTrue("Bystander AI Elo must NOT drift as player climbs from 1W to 10W (1W="
                    + bystanderAfter1W + ", 10W=" + bystanderAfter10W + ")",
                    Math.abs(bystanderAfter10W - bystanderAfter1W) <= 1);
        } finally {
            EraBountyCalibrator.clearCustomSnapshots();
        }
    }

    @Test
    public void testRandomDuelPreScoredLossPreventsQuitDodgingAndAdjustsOnWinOrDraw() {
        EraBountyCalibrator.clearCustomSnapshots();
        try {
            final String day = "2000-07-13";
            List<AiOpponent> opps = new ArrayList<>(
                    TimelineEngine.getAvailableOpponents(AiDeckGenerator.getDemoOpponents(), day));
            EraBountyCalibrator.sortOpponentsByEloDesc(opps, day);
            AiOpponent midAi = opps.get(Math.min(5, opps.size() - 1));

            RpgProfile profile = new RpgProfile();
            profile.currentTimelineDate = day;
            profile.activeDeckMain.clear();
            for (int i = 0; i < 40; i++) profile.activeDeckMain.add(89631139);
            RpgProfile.PlayerDeckIdentity deckId = profile.resolveActivePlayerDeckIdentity();

            // 1) Start Random Duel -> provisional LOSS is immediately recorded & Elo drops BEFORE duel finishes!
            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.PreScoredRandomMatch pre1 =
                    cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.beginRpgRandomDuelPreScored(profile, midAi);
            assertNotNull(pre1);
            assertNull("Brand-new deck had no prior rating before 1st duel", pre1.beforeDeckCal);
            assertEquals(1, profile.getDailyBattleRecord(day).losses);
            assertEquals(0, profile.getDailyBattleRecord(day).wins);
            int eloAfterPreLoss = EraBountyCalibrator.resolve(deckId.key, day).benchmarkElo;
            assertTrue("Pre-scored loss must immediately drop player Elo below 1500, got " + eloAfterPreLoss,
                    eloAfterPreLoss < 1490);

            // Simulate ragequit / mid-duel exit: cancelActiveRpgDuel does NOT undo the loss, and persistence keeps it!
            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.cancelActiveRpgDuel();
            com.google.gson.Gson gson = new com.google.gson.Gson();
            RpgProfile afterQuitReload = gson.fromJson(gson.toJson(profile), RpgProfile.class);
            EraBountyCalibrator.clearCustomSnapshots();
            EraBountyCalibrator.syncProfileSnapshots(afterQuitReload);
            assertEquals("Abandoned random duel must permanently keep 1 loss in daily record",
                    1, afterQuitReload.getDailyBattleRecord(day).losses);
            assertEquals("Abandoned random duel must permanently keep dropped Elo after reload",
                    eloAfterPreLoss, EraBountyCalibrator.resolve(deckId.key, day).benchmarkElo);

            // 2) Start 2nd Random Duel & actually LOSE -> must NOT double-count the loss!
            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.PreScoredRandomMatch pre2 =
                    cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.beginRpgRandomDuelPreScored(afterQuitReload, midAi);
            assertEquals("Pre-scoring 2nd duel sets losses to 2", 2, afterQuitReload.getDailyBattleRecord(day).losses);
            int eloBefore2nd = pre2.beforeDeckCal.benchmarkElo;
            assertEquals(eloAfterPreLoss, eloBefore2nd);
            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.RandomDuelReveal lossReveal =
                    cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.settleRandomDuelOutcomeOnProfile(
                            afterQuitReload, midAi, pre2, false, false);
            assertEquals("Confirming loss must NOT double-count (still 2 losses, 0 wins)",
                    2, afterQuitReload.getDailyBattleRecord(day).losses);
            assertEquals(0, afterQuitReload.getDailyBattleRecord(day).wins);
            assertEquals("Reveal must show true pre-duel before Elo",
                    Integer.valueOf(eloBefore2nd), lossReveal.playerBeforeElo);
            assertTrue("2nd loss must strictly drop Elo below before-2nd Elo",
                    lossReveal.playerAfterElo < eloBefore2nd);

            // 3) Start 3rd Random Duel & WIN -> converts the 1 provisional loss into 1 WIN and recomputes Elo upward!
            int eloBefore3rd = lossReveal.playerAfterElo;
            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.PreScoredRandomMatch pre3 =
                    cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.beginRpgRandomDuelPreScored(afterQuitReload, midAi);
            assertEquals("During 3rd duel, provisional losses = 3", 3, afterQuitReload.getDailyBattleRecord(day).losses);
            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.RandomDuelReveal winReveal =
                    cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.settleRandomDuelOutcomeOnProfile(
                            afterQuitReload, midAi, pre3, true, false);
            assertEquals("Winning 3rd duel must revert provisional loss back to 2 losses",
                    2, afterQuitReload.getDailyBattleRecord(day).losses);
            assertEquals("Winning 3rd duel must record 1 win",
                    1, afterQuitReload.getDailyBattleRecord(day).wins);
            assertEquals("Win reveal must compare against true pre-3rd Elo",
                    Integer.valueOf(eloBefore3rd), winReveal.playerBeforeElo);
            assertTrue("Winning 3rd duel must raise Elo above pre-3rd Elo (" + eloBefore3rd + " -> " + winReveal.playerAfterElo + ")",
                    winReveal.playerAfterElo > eloBefore3rd + 15);

            // 4) Start 4th Random Duel & DRAW -> converts the 1 provisional loss into 1 DRAW!
            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.PreScoredRandomMatch pre4 =
                    cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.beginRpgRandomDuelPreScored(afterQuitReload, midAi);
            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.settleRandomDuelOutcomeOnProfile(
                    afterQuitReload, midAi, pre4, false, true);
            assertEquals(2, afterQuitReload.getDailyBattleRecord(day).losses);
            assertEquals(1, afterQuitReload.getDailyBattleRecord(day).wins);
            assertEquals(1, afterQuitReload.getDailyBattleRecord(day).draws);

            // 5) Launch failure rollback restores exact pre-launch losses & Elo!
            int eloBefore5th = EraBountyCalibrator.resolve(deckId.key, day).benchmarkElo;
            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.PreScoredRandomMatch pre5 =
                    cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.beginRpgRandomDuelPreScored(afterQuitReload, midAi);
            assertEquals(3, afterQuitReload.getDailyBattleRecord(day).losses);
            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.rollbackPreScoredRandomDuel(afterQuitReload, pre5);
            assertEquals("Launch failure rollback must restore losses back to 2",
                    2, afterQuitReload.getDailyBattleRecord(day).losses);
            assertEquals("Launch failure rollback must restore exact pre-launch Elo",
                    eloBefore5th, EraBountyCalibrator.resolve(deckId.key, day).benchmarkElo);
        } finally {
            cn.garymb.ygomobile.rpg.bridge.RpgSessionManager.cancelActiveRpgDuel();
            EraBountyCalibrator.clearCustomSnapshots();
        }
    }
}
