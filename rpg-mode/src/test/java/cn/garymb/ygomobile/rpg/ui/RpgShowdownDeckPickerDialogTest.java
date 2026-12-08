package cn.garymb.ygomobile.rpg.ui;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RpgShowdownDeckPickerDialogTest {

    @Test
    public void sortOptionsKeepsPlayerDecksOnTopAndRanksAiByEloDescending() {
        List<RpgShowdownDeckPickerDialog.DeckOption> raw = Arrays.asList(
                new RpgShowdownDeckPickerDialog.DeckOption("ai:low", false, false, "ai_low", "低分AI", "策略", "D", 1320, 30.0, -1),
                new RpgShowdownDeckPickerDialog.DeckOption("current", true, true, null, "当前卡组", "主40", "", -1, 0.0, -1),
                new RpgShowdownDeckPickerDialog.DeckOption("ai:mid", false, false, "ai_mid", "中分AI", "策略", "B", 1540, 52.0, -1),
                new RpgShowdownDeckPickerDialog.DeckOption("saved:1", true, false, null, "三神器自构", "主40", "", -1, 0.0, -1),
                new RpgShowdownDeckPickerDialog.DeckOption("ai:top", false, false, "ai_top", "榜首AI", "策略", "S", 1690, 74.0, -1),
                new RpgShowdownDeckPickerDialog.DeckOption("ai:mid_higher_wr", false, false, "ai_mid2", "高胜率同分AI", "策略", "B", 1540, 58.0, -1)
        );

        List<RpgShowdownDeckPickerDialog.DeckOption> sorted = RpgShowdownDeckPickerDialog.sortOptions(raw);
        assertEquals(6, sorted.size());

        // Player decks MUST stay on top in original order
        assertEquals("current", sorted.get(0).key);
        assertTrue(sorted.get(0).isPlayerDeck);
        assertEquals(-1, sorted.get(0).aiRank);

        assertEquals("saved:1", sorted.get(1).key);
        assertTrue(sorted.get(1).isPlayerDeck);
        assertEquals(-1, sorted.get(1).aiRank);

        // AI decks MUST follow sorted by Elo descending, tie-breaking by winRate descending, with 1-based aiRank
        assertEquals("ai:top", sorted.get(2).key);
        assertFalse(sorted.get(2).isPlayerDeck);
        assertEquals(1, sorted.get(2).aiRank);
        assertEquals(1690, sorted.get(2).elo);

        assertEquals("ai:mid_higher_wr", sorted.get(3).key);
        assertEquals(2, sorted.get(3).aiRank);

        assertEquals("ai:mid", sorted.get(4).key);
        assertEquals(3, sorted.get(4).aiRank);

        assertEquals("ai:low", sorted.get(5).key);
        assertEquals(4, sorted.get(5).aiRank);
    }
}
