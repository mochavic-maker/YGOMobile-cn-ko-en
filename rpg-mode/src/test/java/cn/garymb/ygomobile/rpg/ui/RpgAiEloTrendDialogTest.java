package cn.garymb.ygomobile.rpg.ui;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import cn.garymb.ygomobile.rpg.engine.EraBountyCalibrator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class RpgAiEloTrendDialogTest {

    private static EraBountyCalibrator.RewardTriple rt(int elo, double wr, String tier) {
        return new EraBountyCalibrator.RewardTriple(500, 200, 100, elo, wr, tier);
    }

    @Test
    public void buildRankingRowsComputesRankDeltasEloDeltasNewAndInactiveOrder() {
        Map<String, EraBountyCalibrator.RewardTriple> snap0Map = new LinkedHashMap<>();
        snap0Map.put("ai_alpha", rt(1700, 72.0, "S")); // prev rank #1
        snap0Map.put("ai_beta", rt(1600, 61.0, "A"));  // prev rank #2
        snap0Map.put("ai_retired", rt(1550, 55.0, "B")); // prev rank #3, retires in snap1

        Map<String, EraBountyCalibrator.RewardTriple> snap1Map = new LinkedHashMap<>();
        snap1Map.put("ai_beta", rt(1680, 68.0, "S"));  // cur rank #1 (prev #2 -> +1 rank, +80 Elo)
        snap1Map.put("ai_alpha", rt(1640, 63.0, "A")); // cur rank #2 (prev #1 -> -1 rank, -60 Elo)
        snap1Map.put("ai_newbie", rt(1580, 58.0, "A")); // cur rank #3 (NEW!)

        List<EraBountyCalibrator.EloTimelineSnapshot> snaps = Arrays.asList(
                new EraBountyCalibrator.EloTimelineSnapshot("2000-02-01", snap0Map),
                new EraBountyCalibrator.EloTimelineSnapshot("2000-03-01", snap1Map)
        );

        // First milestone: no deltas, 3 active + 1 not-yet-debuted inactive
        List<RpgAiEloTrendDialog.OpponentRow> r0 = RpgAiEloTrendDialog.buildRankingRows(snaps, 0);
        assertEquals(4, r0.size());
        assertEquals("ai_alpha", r0.get(0).id);
        assertEquals(1, r0.get(0).rank);
        assertNull(r0.get(0).rankDelta);
        assertNull(r0.get(0).eloDelta);
        assertFalse(r0.get(0).newlyEntered);
        assertEquals("ai_newbie", r0.get(3).id);
        assertFalse(r0.get(3).activeAtScrub);
        assertEquals(-1, r0.get(3).rank);

        // Second milestone: rank deltas, Elo deltas, NEW badge, retired appended at bottom
        List<RpgAiEloTrendDialog.OpponentRow> r1 = RpgAiEloTrendDialog.buildRankingRows(snaps, 1);
        assertEquals(4, r1.size());

        RpgAiEloTrendDialog.OpponentRow first = r1.get(0);
        assertEquals("ai_beta", first.id);
        assertEquals(1, first.rank);
        assertEquals(1680, first.elo);
        assertEquals(Integer.valueOf(1), first.rankDelta);   // #2 -> #1 = +1
        assertEquals(Integer.valueOf(80), first.eloDelta);   // 1680 - 1600 = +80
        assertFalse(first.newlyEntered);

        RpgAiEloTrendDialog.OpponentRow second = r1.get(1);
        assertEquals("ai_alpha", second.id);
        assertEquals(2, second.rank);
        assertEquals(1640, second.elo);
        assertEquals(Integer.valueOf(-1), second.rankDelta); // #1 -> #2 = -1
        assertEquals(Integer.valueOf(-60), second.eloDelta); // 1640 - 1700 = -60
        assertFalse(second.newlyEntered);

        RpgAiEloTrendDialog.OpponentRow third = r1.get(2);
        assertEquals("ai_newbie", third.id);
        assertEquals(3, third.rank);
        assertTrue(third.newlyEntered);
        assertNull(third.rankDelta);
        assertNull(third.eloDelta);

        RpgAiEloTrendDialog.OpponentRow fourth = r1.get(3);
        assertEquals("ai_retired", fourth.id);
        assertFalse(fourth.activeAtScrub);
        assertEquals(1550, fourth.peakElo);

        assertTrue(RpgAiEloTrendDialog.buildRankingRows(Collections.emptyList(), 0).isEmpty());
    }

    @Test
    public void playerDecksAutoIncludedInTopPresetsAndDedicatedPlayerPreset() {
        String deckA = cn.garymb.ygomobile.rpg.model.RpgProfile.PLAYER_DECK_ID_PREFIX + "deck_a";
        String deckB = cn.garymb.ygomobile.rpg.model.RpgProfile.PLAYER_DECK_ID_PREFIX + "deck_b";

        Map<String, EraBountyCalibrator.RewardTriple> snap0Map = new LinkedHashMap<>();
        snap0Map.put("ai_1", rt(1800, 80.0, "S"));
        snap0Map.put("ai_2", rt(1750, 75.0, "S"));
        snap0Map.put("ai_3", rt(1700, 70.0, "A"));
        snap0Map.put("ai_4", rt(1650, 65.0, "A"));
        snap0Map.put("ai_5", rt(1600, 60.0, "B"));
        snap0Map.put("ai_6", rt(1550, 55.0, "B"));
        // Player deck A ranked #7 (outside Top 5) on snap0
        snap0Map.put(deckA, rt(1500, 50.0, "C"));

        // Snap 1 has NO player decks at all (future milestone)
        Map<String, EraBountyCalibrator.RewardTriple> snap1Map = new LinkedHashMap<>();
        snap1Map.put("ai_1", rt(1810, 80.0, "S"));
        snap1Map.put("ai_2", rt(1740, 74.0, "S"));
        snap1Map.put("ai_3", rt(1710, 71.0, "A"));
        snap1Map.put("ai_4", rt(1640, 64.0, "A"));
        snap1Map.put("ai_5", rt(1610, 61.0, "B"));
        snap1Map.put(deckB, rt(1420, 40.0, "D"));

        List<EraBountyCalibrator.EloTimelineSnapshot> snaps = Arrays.asList(
                new EraBountyCalibrator.EloTimelineSnapshot("2000-05-15", snap0Map),
                new EraBountyCalibrator.EloTimelineSnapshot("2000-06-01", snap1Map)
        );

        // Top 5 at scrubIndex=0 must include Top 5 AIs AND both player decks (deckA & deckB)
        List<String> top5 = RpgAiEloTrendDialog.resolvePresetIds(snaps, 0, RpgAiEloTrendDialog.PRESET_TOP5);
        assertTrue(top5.contains("ai_1"));
        assertTrue(top5.contains("ai_5"));
        assertTrue("Player deckA outside Top 5 must still be auto-selected", top5.contains(deckA));
        assertTrue("Player deckB from another date must still be auto-selected", top5.contains(deckB));

        // Dedicated PLAYER preset returns strictly the player decks sorted by peak Elo desc
        List<String> onlyPlayer = RpgAiEloTrendDialog.resolvePresetIds(snaps, 1, RpgAiEloTrendDialog.PRESET_PLAYER);
        assertEquals(Arrays.asList(deckA, deckB), onlyPlayer);
    }

    @Test
    public void buildRankingRowsComputesPlayerDeckDeltaAcrossNonAdjacentPlayDates() {
        String deckA = cn.garymb.ygomobile.rpg.model.RpgProfile.PLAYER_DECK_ID_PREFIX + "deck_a";
        String deckNew = cn.garymb.ygomobile.rpg.model.RpgProfile.PLAYER_DECK_ID_PREFIX + "deck_new";

        // Day 0: player plays deckA (rank #3, Elo 1550)
        Map<String, EraBountyCalibrator.RewardTriple> snap0Map = new LinkedHashMap<>();
        snap0Map.put("ai_alpha", rt(1700, 72.0, "S"));
        snap0Map.put("ai_beta", rt(1620, 62.0, "A"));
        snap0Map.put(deckA, rt(1550, 55.0, "B"));

        // Day 1: pure AI milestone (player did NOT duel on this date)
        Map<String, EraBountyCalibrator.RewardTriple> snap1Map = new LinkedHashMap<>();
        snap1Map.put("ai_alpha", rt(1690, 71.0, "S"));
        snap1Map.put("ai_beta", rt(1630, 63.0, "A"));

        // Day 2: player plays deckA again (rises to rank #1, Elo 1730) and debuts deckNew (rank #4, Elo 1500)
        Map<String, EraBountyCalibrator.RewardTriple> snap2Map = new LinkedHashMap<>();
        snap2Map.put(deckA, rt(1730, 78.0, "S"));
        snap2Map.put("ai_alpha", rt(1680, 70.0, "A"));
        snap2Map.put("ai_beta", rt(1610, 60.0, "B"));
        snap2Map.put(deckNew, rt(1500, 50.0, "C"));

        List<EraBountyCalibrator.EloTimelineSnapshot> snaps = Arrays.asList(
                new EraBountyCalibrator.EloTimelineSnapshot("2000-05-15", snap0Map),
                new EraBountyCalibrator.EloTimelineSnapshot("2000-05-18", snap1Map),
                new EraBountyCalibrator.EloTimelineSnapshot("2000-05-25", snap2Map)
        );

        List<RpgAiEloTrendDialog.OpponentRow> r2 = RpgAiEloTrendDialog.buildRankingRows(snaps, 2);
        assertEquals(4, r2.size());

        RpgAiEloTrendDialog.OpponentRow deckARow = r2.get(0);
        assertEquals(deckA, deckARow.id);
        assertEquals(1, deckARow.rank);
        assertFalse("Returning player deck should compare against prior play date, not NEW", deckARow.newlyEntered);
        assertEquals(Integer.valueOf(2), deckARow.rankDelta);    // #3 -> #1 = +2
        assertEquals(Integer.valueOf(180), deckARow.eloDelta);   // 1730 - 1550 = +180

        RpgAiEloTrendDialog.OpponentRow deckNewRow = r2.get(3);
        assertEquals(deckNew, deckNewRow.id);
        assertEquals(4, deckNewRow.rank);
        assertTrue("First-ever appearance of deckNew should show NEW", deckNewRow.newlyEntered);
        assertNull(deckNewRow.rankDelta);
        assertNull(deckNewRow.eloDelta);
    }
}
