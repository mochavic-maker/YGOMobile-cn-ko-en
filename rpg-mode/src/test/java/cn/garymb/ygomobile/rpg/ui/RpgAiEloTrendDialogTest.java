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
}
