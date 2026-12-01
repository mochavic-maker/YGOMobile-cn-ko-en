package cn.garymb.ygomobile.rpg.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Empirical OCG 1999 AI bounty calibrator derived from real native {@code ocgcore} full round-robin
 * Bradley-Terry Elo benchmarks across all 23 distinct 1999 meta-change milestones (15,552 real duels,
 * balanced first/second games per pairing with exact 1999 OCG rules & pre-errata Lua scripts).
 *
 * <p>Guarantees that within every single timeline era, an AI opponent's win/draw/loss token bounty
 * is strictly aligned with its true measured combat strength (Elo) in that exact meta — even as
 * older decks get power-crept or counter-meta decks surge.
 */
public final class EraBountyCalibrator {
    public static final int MIN_WIN_BOUNTY = 120;
    public static final int MAX_WIN_BOUNTY = 300;

    private EraBountyCalibrator() {}

    public static final class RewardTriple {
        public final int win;
        public final int draw;
        public final int loss;
        public final int benchmarkElo;
        public final double benchmarkWinRate;
        public final String tierLabel;

        public RewardTriple(int win, int draw, int loss, int benchmarkElo, double benchmarkWinRate, String tierLabel) {
            this.win = win;
            this.draw = draw;
            this.loss = loss;
            this.benchmarkElo = benchmarkElo;
            this.benchmarkWinRate = benchmarkWinRate;
            this.tierLabel = tierLabel != null ? tierLabel : "B";
        }

        public String getTierLabel() {
            return tierLabel;
        }
    }

    private static final class Entry {
        final int elo;
        final double winRate;

        Entry(int elo, double winRate) {
            this.elo = elo;
            this.winRate = winRate;
        }
    }

    private static final class EraSnapshot {
        final String effectiveDate;
        final int floorWin;
        final int ceilingWin;
        final Map<String, Entry> ratings;
        final Map<String, String> dynamicTiers;
        final int effMinElo;
        final int effMaxElo;

        EraSnapshot(String effectiveDate, int floorWin, int ceilingWin, Map<String, Entry> ratings) {
            this.effectiveDate = effectiveDate;
            this.floorWin = Math.max(MIN_WIN_BOUNTY, floorWin);
            this.ceilingWin = Math.min(MAX_WIN_BOUNTY, ceilingWin);
            this.ratings = Collections.unmodifiableMap(ratings);
            int min = Integer.MAX_VALUE;
            int max = Integer.MIN_VALUE;
            List<Map.Entry<String, Entry>> sorted = new ArrayList<>(ratings.entrySet());
            Collections.sort(sorted, (a, b) -> Integer.compare(b.getValue().elo, a.getValue().elo));
            int[] sortedElos = new int[sorted.size()];
            for (int i = 0; i < sorted.size(); i++) {
                int elo = sorted.get(i).getValue().elo;
                sortedElos[i] = elo;
                if (elo < min) min = elo;
                if (elo > max) max = elo;
            }
            String[] tiers = RoundRobinLeagueEngine.computeDynamicTiers(sortedElos);
            Map<String, String> tierMap = new LinkedHashMap<>();
            for (int i = 0; i < sorted.size(); i++) {
                tierMap.put(sorted.get(i).getKey(), tiers[i]);
            }
            this.dynamicTiers = Collections.unmodifiableMap(tierMap);
            // Clamp extreme 0-win outliers (e.g. Elo 548) to 950 so the rest of the field spreads cleanly
            this.effMinElo = Math.max(950, min == Integer.MAX_VALUE ? 1000 : min);
            this.effMaxElo = Math.max(this.effMinElo + 250, max == Integer.MIN_VALUE ? 1800 : max);
        }

        RewardTriple computeFor(String opponentId) {
            Entry e = ratings.get(opponentId);
            if (e == null) return null;
            double t = (e.elo - effMinElo) / (double) (effMaxElo - effMinElo);
            if (t < 0.0) t = 0.0;
            if (t > 1.0) t = 1.0;
            int win = roundTo5(floorWin + t * (ceilingWin - floorWin));
            win = Math.max(MIN_WIN_BOUNTY, Math.min(MAX_WIN_BOUNTY, win));
            int draw = roundTo5(win * 0.43);
            int loss = roundTo5(win * 0.25);
            String tier = dynamicTiers.getOrDefault(opponentId, "B");
            return new RewardTriple(win, draw, loss, e.elo, e.winRate, tier);
        }
    }

    private static final List<EraSnapshot> SNAPSHOTS = buildSnapshots();

    private static Map<String, Entry> era(Object... triples) {
        Map<String, Entry> m = new LinkedHashMap<>();
        for (int i = 0; i + 2 < triples.length; i += 3) {
            String id = (String) triples[i];
            int elo = ((Number) triples[i + 1]).intValue();
            double wr = ((Number) triples[i + 2]).doubleValue();
            m.put(id, new Entry(elo, wr));
        }
        return m;
    }

    private static List<EraSnapshot> buildSnapshots() {
        List<EraSnapshot> list = new ArrayList<>();

        // 1999-02-04: Vol.1 Official Rule (N=4, 24 gpp, 144 games)
        list.add(new EraSnapshot("1999-02-04", 120, 220, era(
                "ai_burn_mage", 1826, 83.3,
                "ai_vol1_yugi", 1813, 81.9,
                "ai_street_novice", 1227, 22.2,
                "ai_shop_regular", 1134, 12.5
        )));

        // 1999-02-21: VJump / Early Promo Fill Update (N=4, 24 gpp, 144 games)
        list.add(new EraSnapshot("1999-02-21", 120, 220, era(
                "ai_burn_mage", 1885, 86.1,
                "ai_vol1_yugi", 1831, 80.6,
                "ai_street_novice", 1142, 16.7,
                "ai_shop_regular", 1142, 16.7
        )));

        // 1999-03-01: Booster 1 + Joey debut (N=5, 24 gpp, 240 games)
        list.add(new EraSnapshot("1999-03-01", 120, 225, era(
                "ai_burn_mage", 1826, 87.5,
                "ai_vol1_yugi", 1698, 74.0,
                "ai_weekend_challenger", 1517, 52.1,
                "ai_shop_regular", 1254, 20.8,
                "ai_street_novice", 1205, 15.6
        )));

        // 1999-03-06: Toei Movie Promo Fill Update (N=5, 24 gpp, 240 games)
        list.add(new EraSnapshot("1999-03-06", 120, 225, era(
                "ai_burn_mage", 1798, 85.4,
                "ai_vol1_yugi", 1737, 79.2,
                "ai_street_novice", 1405, 38.5,
                "ai_weekend_challenger", 1356, 32.3,
                "ai_shop_regular", 1205, 14.6
        )));

        // 1999-03-18: Starter Box + Kaiba No-Tribute Blue-Eyes (N=6, 24 gpp, 360 games)
        list.add(new EraSnapshot("1999-03-18", 120, 240, era(
                "ai_starter_kaiba", 1741, 78.3,
                "ai_vol1_yugi", 1666, 69.2,
                "ai_burn_mage", 1666, 69.2,
                "ai_weekend_challenger", 1536, 52.5,
                "ai_street_novice", 1248, 20.0,
                "ai_shop_regular", 1143, 10.8
        )));

        // 1999-03-27: Vol.2 Monster Reborn / Swords (N=6, 24 gpp, 360 games)
        list.add(new EraSnapshot("1999-03-27", 120, 245, era(
                "ai_starter_kaiba", 1946, 84.2,
                "ai_vol1_yugi", 1936, 83.3,
                "ai_burn_mage", 1729, 63.3,
                "ai_weekend_challenger", 1572, 49.2,
                "ai_shop_regular", 995, 15.0,
                "ai_street_novice", 821, 5.0
        )));

        // 1999-05-05: Expert Rule (Tribute Summon; last active day of ai_shop_regular) (N=6, 24 gpp, 360 games)
        list.add(new EraSnapshot("1999-05-05", 120, 245, era(
                "ai_vol1_yugi", 1850, 85.8,
                "ai_weekend_challenger", 1707, 70.8,
                "ai_starter_kaiba", 1671, 66.7,
                "ai_burn_mage", 1526, 50.0,
                "ai_shop_regular", 1214, 20.0,
                "ai_street_novice", 1033, 6.7
        )));

        // 1999-05-06: Post-retirement of ai_shop_regular (N=5) (N=5, 24 gpp, 240 games)
        list.add(new EraSnapshot("1999-05-06", 120, 245, era(
                "ai_vol1_yugi", 1753, 81.3,
                "ai_weekend_challenger", 1662, 69.8,
                "ai_starter_kaiba", 1570, 57.3,
                "ai_burn_mage", 1405, 35.4,
                "ai_street_novice", 1109, 6.3
        )));

        // 1999-05-25: Booster 2 + Equip Beat debut (N=6, 24 gpp, 360 games)
        list.add(new EraSnapshot("1999-05-25", 120, 255, era(
                "ai_equip_beat", 1728, 81.7,
                "ai_vol1_yugi", 1595, 64.2,
                "ai_weekend_challenger", 1522, 53.3,
                "ai_starter_kaiba", 1461, 44.2,
                "ai_burn_mage", 1422, 38.3,
                "ai_street_novice", 1272, 18.3
        )));

        // 1999-05-27: Vol.3 + Flip Control debut (N=7, 24 gpp, 504 games)
        list.add(new EraSnapshot("1999-05-27", 120, 260, era(
                "ai_vol1_yugi", 1652, 69.4,
                "ai_starter_kaiba", 1603, 62.5,
                "ai_weekend_challenger", 1588, 60.4,
                "ai_flip_control", 1579, 59.0,
                "ai_equip_beat", 1550, 54.9,
                "ai_burn_mage", 1428, 37.5,
                "ai_street_novice", 1100, 6.3
        )));

        // 1999-06-01: June Promo / Fill Pool Update (N=7, 24 gpp, 504 games)
        list.add(new EraSnapshot("1999-06-01", 120, 260, era(
                "ai_vol1_yugi", 1679, 74.3,
                "ai_starter_kaiba", 1589, 61.8,
                "ai_equip_beat", 1589, 61.8,
                "ai_flip_control", 1519, 51.4,
                "ai_weekend_challenger", 1505, 49.3,
                "ai_burn_mage", 1452, 41.7,
                "ai_street_novice", 1167, 9.7
        )));

        // 1999-07-05: Booster 3 + Street Novice 1600 Beat upgrade (N=7, 24 gpp, 504 games)
        list.add(new EraSnapshot("1999-07-05", 120, 260, era(
                "ai_vol1_yugi", 1629, 68.8,
                "ai_starter_kaiba", 1577, 61.1,
                "ai_weekend_challenger", 1550, 56.9,
                "ai_equip_beat", 1550, 56.9,
                "ai_flip_control", 1514, 51.4,
                "ai_burn_mage", 1436, 39.6,
                "ai_street_novice", 1244, 15.3
        )));

        // 1999-07-08: DM2 + Crush Card Virus debut (pre-errata 3-turn draw check) (N=8, 24 gpp, 672 games)
        list.add(new EraSnapshot("1999-07-08", 120, 260, era(
                "ai_vol1_yugi", 1671, 73.2,
                "ai_flip_control", 1626, 67.3,
                "ai_weekend_challenger", 1588, 61.9,
                "ai_starter_kaiba", 1538, 54.8,
                "ai_equip_beat", 1518, 51.8,
                "ai_virus_control", 1452, 42.3,
                "ai_burn_mage", 1410, 36.3,
                "ai_street_novice", 1196, 12.5
        )));

        // 1999-07-22: Vol.4 Summoned Skull / MoF / Mask of Darkness (N=8, 24 gpp, 672 games)
        list.add(new EraSnapshot("1999-07-22", 120, 270, era(
                "ai_flip_control", 1694, 75.6,
                "ai_vol1_yugi", 1647, 69.6,
                "ai_weekend_challenger", 1594, 62.5,
                "ai_starter_kaiba", 1536, 54.2,
                "ai_virus_control", 1469, 44.6,
                "ai_equip_beat", 1461, 43.5,
                "ai_burn_mage", 1431, 39.3,
                "ai_street_novice", 1168, 10.7
        )));

        // 1999-08-26: Tokyo Dome 1st Banlist + 1-Day Tokyo Dome Finalist + PP1 Exodia (N=10, 24 gpp, 1080 games)
        list.add(new EraSnapshot("1999-08-26", 120, 285, era(
                "ai_flip_control", 1660, 69.9,
                "ai_exodia_master", 1632, 66.2,
                "ai_tokyo_dome", 1622, 64.8,
                "ai_equip_beat", 1579, 58.8,
                "ai_vol1_yugi", 1540, 53.2,
                "ai_weekend_challenger", 1507, 48.6,
                "ai_starter_kaiba", 1507, 48.6,
                "ai_virus_control", 1504, 48.1,
                "ai_burn_mage", 1421, 37.0,
                "ai_street_novice", 1029, 4.6
        )));

        // 1999-08-27: Post-Tokyo Dome (ai_tokyo_dome retired after 08-26) (N=9, 24 gpp, 864 games)
        list.add(new EraSnapshot("1999-08-27", 120, 285, era(
                "ai_flip_control", 1701, 75.0,
                "ai_exodia_master", 1632, 66.1,
                "ai_virus_control", 1565, 56.8,
                "ai_starter_kaiba", 1546, 54.2,
                "ai_weekend_challenger", 1536, 52.6,
                "ai_equip_beat", 1536, 52.6,
                "ai_vol1_yugi", 1514, 49.5,
                "ai_burn_mage", 1434, 38.5,
                "ai_street_novice", 1038, 4.7
        )));

        // 1999-09-23: Vol.5 Change of Heart / Three Gods (N=9, 24 gpp, 864 games)
        list.add(new EraSnapshot("1999-09-23", 120, 285, era(
                "ai_flip_control", 1650, 69.8,
                "ai_vol1_yugi", 1631, 67.2,
                "ai_equip_beat", 1585, 60.9,
                "ai_virus_control", 1574, 59.4,
                "ai_starter_kaiba", 1559, 57.3,
                "ai_weekend_challenger", 1534, 53.6,
                "ai_exodia_master", 1449, 41.7,
                "ai_burn_mage", 1352, 29.2,
                "ai_street_novice", 1165, 10.9
        )));

        // 1999-10-17: Booster 5 Morphing Jar / Needle Worm Mill (N=10, 24 gpp, 1080 games)
        list.add(new EraSnapshot("1999-10-17", 120, 290, era(
                "ai_vol1_yugi", 1600, 62.5,
                "ai_virus_control", 1590, 61.1,
                "ai_starter_kaiba", 1574, 58.8,
                "ai_flip_control", 1574, 58.8,
                "ai_equip_beat", 1571, 58.3,
                "ai_weekend_challenger", 1568, 57.9,
                "ai_burn_mage", 1555, 56.0,
                "ai_exodia_master", 1448, 40.7,
                "ai_mill_morphing", 1440, 39.6,
                "ai_street_novice", 1079, 6.3
        )));

        // 1999-11-18: Vol.6 Pre-Errata Sangan/Witch + Solemn Judgment + Cannon Soldier (N=10, 24 gpp, 1080 games)
        list.add(new EraSnapshot("1999-11-18", 120, 300, era(
                "ai_exodia_master", 1626, 67.1,
                "ai_burn_mage", 1613, 65.3,
                "ai_flip_control", 1587, 61.6,
                "ai_starter_kaiba", 1545, 55.6,
                "ai_vol1_yugi", 1533, 53.7,
                "ai_virus_control", 1520, 51.9,
                "ai_weekend_challenger", 1492, 47.7,
                "ai_equip_beat", 1473, 44.9,
                "ai_mill_morphing", 1453, 42.1,
                "ai_street_novice", 1159, 10.2
        )));

        // 1999-12-01: Booster 6 Penguin Soldier + Fusion/Cyber-Stein (N=11, 24 gpp, 1320 games)
        list.add(new EraSnapshot("1999-12-01", 120, 300, era(
                "ai_burn_mage", 1650, 70.0,
                "ai_exodia_master", 1650, 70.0,
                "ai_virus_control", 1577, 60.0,
                "ai_flip_control", 1553, 56.7,
                "ai_starter_kaiba", 1539, 54.6,
                "ai_equip_beat", 1527, 52.9,
                "ai_vol1_yugi", 1493, 47.9,
                "ai_weekend_challenger", 1487, 47.1,
                "ai_mill_morphing", 1449, 41.7,
                "ai_fusion_stein", 1434, 39.6,
                "ai_street_novice", 1141, 9.6
        )));

        // 1999-12-09: PS Promo Metalmorph Equip Beat & Joey upgrade (N=11, 24 gpp, 1320 games)
        list.add(new EraSnapshot("1999-12-09", 120, 300, era(
                "ai_exodia_master", 1687, 74.6,
                "ai_burn_mage", 1628, 67.1,
                "ai_starter_kaiba", 1553, 56.7,
                "ai_virus_control", 1539, 54.6,
                "ai_flip_control", 1524, 52.5,
                "ai_equip_beat", 1513, 50.8,
                "ai_vol1_yugi", 1510, 50.4,
                "ai_weekend_challenger", 1487, 47.1,
                "ai_mill_morphing", 1472, 45.0,
                "ai_fusion_stein", 1452, 42.1,
                "ai_street_novice", 1135, 9.2
        )));

        // 1999-12-16: EX Starter Set (Yugi/Kaiba EX + Last Will + Anti-Exodia Morphing Jar) (N=11, 24 gpp, 1320 games)
        list.add(new EraSnapshot("1999-12-16", 120, 300, era(
                "ai_burn_mage", 1667, 72.9,
                "ai_exodia_master", 1616, 66.3,
                "ai_flip_control", 1569, 59.6,
                "ai_vol1_yugi", 1552, 57.1,
                "ai_equip_beat", 1523, 52.9,
                "ai_virus_control", 1489, 47.9,
                "ai_fusion_stein", 1486, 47.5,
                "ai_weekend_challenger", 1469, 45.0,
                "ai_starter_kaiba", 1463, 44.2,
                "ai_mill_morphing", 1449, 42.1,
                "ai_street_novice", 1216, 14.6
        )));

        // 1999-12-20: Sangan/Witch 1st Errata (field-to-GY only) (N=11, 24 gpp, 1320 games)
        list.add(new EraSnapshot("1999-12-20", 120, 300, era(
                "ai_exodia_master", 1651, 71.3,
                "ai_burn_mage", 1620, 67.1,
                "ai_flip_control", 1555, 57.9,
                "ai_vol1_yugi", 1524, 53.3,
                "ai_equip_beat", 1508, 50.8,
                "ai_fusion_stein", 1496, 49.2,
                "ai_mill_morphing", 1494, 48.8,
                "ai_starter_kaiba", 1474, 45.8,
                "ai_virus_control", 1468, 45.0,
                "ai_weekend_challenger", 1454, 42.9,
                "ai_street_novice", 1256, 17.9
        )));

        return Collections.unmodifiableList(list);
    }

    /**
     * Resolves empirically calibrated token rewards and benchmark Elo for {@code opponentId}
     * at {@code currentDate}, or {@code null} if this opponent is not active in the latest snapshot.
     */
    public static RewardTriple resolve(String opponentId, String currentDate) {
        if (opponentId == null || opponentId.isEmpty()) return null;
        String date = (currentDate != null && !currentDate.trim().isEmpty())
                ? currentDate.trim()
                : "1999-02-04";
        EraSnapshot latest = null;
        for (EraSnapshot snap : SNAPSHOTS) {
            if (snap.effectiveDate.compareTo(date) <= 0) {
                latest = snap;
            }
        }
        return (latest != null && latest.ratings.containsKey(opponentId))
                ? latest.computeFor(opponentId)
                : null;
    }

    /** Returns all 23 calibrated milestone dates in chronological order. */
    public static List<String> getCalibratedMilestoneDates() {
        List<String> dates = new ArrayList<>(SNAPSHOTS.size());
        for (EraSnapshot snap : SNAPSHOTS) {
            dates.add(snap.effectiveDate);
        }
        return dates;
    }

    /**
     * Sorts AI opponents strictly by calibrated empirical Bradley-Terry Elo descending for
     * {@code currentDate}, breaking exact Elo ties by win bounty descending, then unlock date ascending.
     */
    public static void sortOpponentsByEloDesc(List<cn.garymb.ygomobile.rpg.model.AiOpponent> opponents,
                                              final String currentDate) {
        if (opponents == null || opponents.size() <= 1) return;
        Collections.sort(opponents, (a, b) -> {
            RewardTriple ca = resolve(a.id, currentDate);
            RewardTriple cb = resolve(b.id, currentDate);
            int ea = ca != null ? ca.benchmarkElo : Integer.MIN_VALUE;
            int eb = cb != null ? cb.benchmarkElo : Integer.MIN_VALUE;
            int cmp = Integer.compare(eb, ea);
            if (cmp != 0) return cmp;
            cmp = Integer.compare(b.getWinRewardTokens(currentDate), a.getWinRewardTokens(currentDate));
            if (cmp != 0) return cmp;
            return a.unlockDate.compareTo(b.unlockDate);
        });
    }

    private static int roundTo5(double value) {
        return (int) (Math.round(value / 5.0) * 5L);
    }
}
