package cn.garymb.ygomobile.rpg.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import cn.garymb.ygomobile.rpg.model.RpgProfile;

/**
 * Empirical OCG 1999 AI bounty calibrator derived from real native {@code ocgcore} full round-robin
 * Bradley-Terry Elo benchmarks across all 45 distinct meta-change milestones (20,512 real duels,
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

        // 1999-02-04: Empirical calibration (N=4, 8 gpp, 48 games)
        list.add(new EraSnapshot("1999-02-04", 120, 220, era(
                "ai_vol1_yugi", 1781, 83.3,
                "ai_burn_mage", 1781, 83.3,
                "ai_street_novice", 1294, 25.0,
                "ai_shop_regular", 1144, 8.3
        )));

        // 1999-02-21: Empirical calibration (N=4, 8 gpp, 48 games)
        list.add(new EraSnapshot("1999-02-21", 120, 220, era(
                "ai_burn_mage", 1911, 95.8,
                "ai_vol1_yugi", 1668, 70.8,
                "ai_street_novice", 1210, 16.7,
                "ai_shop_regular", 1210, 16.7
        )));

        // 1999-03-01: Empirical calibration (N=5, 8 gpp, 80 games)
        list.add(new EraSnapshot("1999-03-01", 120, 225, era(
                "ai_burn_mage", 1796, 84.4,
                "ai_weekend_challenger", 1691, 71.9,
                "ai_vol1_yugi", 1642, 65.6,
                "ai_street_novice", 1235, 18.8,
                "ai_shop_regular", 1136, 9.4
        )));

        // 1999-03-06: Empirical calibration (N=5, 8 gpp, 80 games)
        list.add(new EraSnapshot("1999-03-06", 120, 225, era(
                "ai_burn_mage", 1812, 90.6,
                "ai_vol1_yugi", 1603, 65.6,
                "ai_street_novice", 1433, 40.6,
                "ai_weekend_challenger", 1433, 40.6,
                "ai_shop_regular", 1219, 12.5
        )));

        // 1999-03-18: Empirical calibration (N=6, 8 gpp, 120 games)
        list.add(new EraSnapshot("1999-03-18", 120, 240, era(
                "ai_starter_kaiba", 1779, 80.0,
                "ai_vol1_yugi", 1716, 72.5,
                "ai_weekend_challenger", 1637, 62.5,
                "ai_burn_mage", 1637, 62.5,
                "ai_street_novice", 1202, 17.5,
                "ai_shop_regular", 1029, 5.0
        )));

        // 1999-03-27: Empirical calibration (N=6, 8 gpp, 120 games)
        list.add(new EraSnapshot("1999-03-27", 120, 245, era(
                "ai_vol1_yugi", 1792, 82.5,
                "ai_burn_mage", 1705, 72.5,
                "ai_starter_kaiba", 1685, 70.0,
                "ai_weekend_challenger", 1522, 50.0,
                "ai_shop_regular", 1210, 17.5,
                "ai_street_novice", 1086, 7.5
        )));

        // 1999-05-05: Empirical calibration (N=6, 8 gpp, 120 games)
        list.add(new EraSnapshot("1999-05-05", 120, 245, era(
                "ai_weekend_challenger", 1779, 80.0,
                "ai_vol1_yugi", 1736, 75.0,
                "ai_starter_kaiba", 1674, 67.5,
                "ai_burn_mage", 1573, 55.0,
                "ai_shop_regular", 1169, 15.0,
                "ai_street_novice", 1070, 7.5
        )));

        // 1999-05-06: Empirical calibration (N=5, 8 gpp, 80 games)
        list.add(new EraSnapshot("1999-05-06", 120, 245, era(
                "ai_weekend_challenger", 1646, 68.8,
                "ai_vol1_yugi", 1646, 68.8,
                "ai_starter_kaiba", 1626, 65.6,
                "ai_burn_mage", 1482, 43.8,
                "ai_street_novice", 1100, 3.1
        )));

        // 1999-05-25: Empirical calibration (N=6, 8 gpp, 120 games)
        list.add(new EraSnapshot("1999-05-25", 120, 255, era(
                "ai_equip_beat", 1662, 75.0,
                "ai_vol1_yugi", 1548, 57.5,
                "ai_starter_kaiba", 1533, 55.0,
                "ai_weekend_challenger", 1487, 47.5,
                "ai_burn_mage", 1487, 47.5,
                "ai_street_novice", 1283, 17.5
        )));

        // 1999-05-27: Empirical calibration (N=7, 8 gpp, 168 games)
        list.add(new EraSnapshot("1999-05-27", 120, 260, era(
                "ai_starter_kaiba", 1679, 75.0,
                "ai_equip_beat", 1578, 60.4,
                "ai_vol1_yugi", 1550, 56.3,
                "ai_burn_mage", 1537, 54.2,
                "ai_weekend_challenger", 1510, 50.0,
                "ai_flip_control", 1482, 45.8,
                "ai_street_novice", 1164, 8.3
        )));

        // 1999-06-01: Empirical calibration (N=7, 8 gpp, 168 games)
        list.add(new EraSnapshot("1999-06-01", 120, 260, era(
                "ai_vol1_yugi", 1668, 68.8,
                "ai_starter_kaiba", 1597, 58.3,
                "ai_equip_beat", 1597, 58.3,
                "ai_weekend_challenger", 1583, 56.3,
                "ai_flip_control", 1583, 56.3,
                "ai_burn_mage", 1555, 52.1,
                "ai_street_novice", 914, 0.0
        )));

        // 1999-07-05: Empirical calibration (N=7, 8 gpp, 168 games)
        list.add(new EraSnapshot("1999-07-05", 120, 260, era(
                "ai_vol1_yugi", 1608, 66.7,
                "ai_starter_kaiba", 1594, 64.6,
                "ai_equip_beat", 1554, 58.3,
                "ai_flip_control", 1516, 52.1,
                "ai_weekend_challenger", 1503, 50.0,
                "ai_burn_mage", 1437, 39.6,
                "ai_street_novice", 1288, 18.8
        )));

        // 1999-07-08: Empirical calibration (N=8, 8 gpp, 224 games)
        list.add(new EraSnapshot("1999-07-08", 120, 260, era(
                "ai_vol1_yugi", 1693, 76.8,
                "ai_flip_control", 1613, 66.1,
                "ai_weekend_challenger", 1600, 64.3,
                "ai_starter_kaiba", 1480, 46.4,
                "ai_equip_beat", 1480, 46.4,
                "ai_virus_control", 1480, 46.4,
                "ai_burn_mage", 1444, 41.1,
                "ai_street_novice", 1208, 12.5
        )));

        // 1999-07-22: Empirical calibration (N=8, 8 gpp, 224 games)
        list.add(new EraSnapshot("1999-07-22", 120, 270, era(
                "ai_vol1_yugi", 1751, 82.1,
                "ai_flip_control", 1645, 69.6,
                "ai_weekend_challenger", 1605, 64.3,
                "ai_starter_kaiba", 1516, 51.8,
                "ai_virus_control", 1503, 50.0,
                "ai_equip_beat", 1440, 41.1,
                "ai_burn_mage", 1345, 28.6,
                "ai_street_novice", 1194, 12.5
        )));

        // 1999-08-26: Empirical calibration (N=10, 8 gpp, 360 games)
        list.add(new EraSnapshot("1999-08-26", 120, 285, era(
                "ai_flip_control", 1674, 72.2,
                "ai_equip_beat", 1603, 62.5,
                "ai_exodia_master", 1593, 61.1,
                "ai_starter_kaiba", 1574, 58.3,
                "ai_tokyo_dome", 1564, 56.9,
                "ai_virus_control", 1526, 51.4,
                "ai_vol1_yugi", 1516, 50.0,
                "ai_weekend_challenger", 1506, 48.6,
                "ai_burn_mage", 1405, 34.7,
                "ai_street_novice", 1040, 4.2
        )));

        // 1999-08-27: Empirical calibration (N=9, 8 gpp, 288 games)
        list.add(new EraSnapshot("1999-08-27", 120, 285, era(
                "ai_exodia_master", 1703, 71.9,
                "ai_flip_control", 1691, 70.3,
                "ai_equip_beat", 1621, 60.9,
                "ai_starter_kaiba", 1609, 59.4,
                "ai_virus_control", 1609, 59.4,
                "ai_vol1_yugi", 1564, 53.1,
                "ai_weekend_challenger", 1518, 46.9,
                "ai_burn_mage", 1361, 28.1,
                "ai_street_novice", 824, 0.0
        )));

        // 1999-09-23: Empirical calibration (N=9, 8 gpp, 288 games)
        list.add(new EraSnapshot("1999-09-23", 120, 285, era(
                "ai_vol1_yugi", 1697, 76.6,
                "ai_equip_beat", 1624, 67.2,
                "ai_starter_kaiba", 1579, 60.9,
                "ai_virus_control", 1579, 60.9,
                "ai_flip_control", 1568, 59.4,
                "ai_weekend_challenger", 1449, 42.2,
                "ai_exodia_master", 1416, 37.5,
                "ai_burn_mage", 1357, 29.7,
                "ai_street_novice", 1232, 15.6
        )));

        // 1999-10-17: Empirical calibration (N=10, 8 gpp, 360 games)
        list.add(new EraSnapshot("1999-10-17", 120, 290, era(
                "ai_vol1_yugi", 1599, 63.9,
                "ai_weekend_challenger", 1580, 61.1,
                "ai_equip_beat", 1580, 61.1,
                "ai_virus_control", 1571, 59.7,
                "ai_burn_mage", 1543, 55.6,
                "ai_starter_kaiba", 1525, 52.8,
                "ai_flip_control", 1525, 52.8,
                "ai_mill_morphing", 1451, 41.7,
                "ai_exodia_master", 1441, 40.3,
                "ai_street_novice", 1184, 11.1
        )));

        // 1999-11-18: Empirical calibration (N=10, 8 gpp, 360 games)
        list.add(new EraSnapshot("1999-11-18", 120, 300, era(
                "ai_exodia_master", 1761, 81.9,
                "ai_burn_mage", 1602, 62.5,
                "ai_flip_control", 1573, 58.3,
                "ai_vol1_yugi", 1563, 56.9,
                "ai_starter_kaiba", 1553, 55.6,
                "ai_virus_control", 1553, 55.6,
                "ai_equip_beat", 1484, 45.8,
                "ai_weekend_challenger", 1454, 41.7,
                "ai_mill_morphing", 1423, 37.5,
                "ai_street_novice", 1034, 4.2
        )));

        // 1999-12-01: Empirical calibration (N=11, 8 gpp, 440 games)
        list.add(new EraSnapshot("1999-12-01", 120, 300, era(
                "ai_exodia_master", 1696, 76.3,
                "ai_burn_mage", 1609, 65.0,
                "ai_vol1_yugi", 1565, 58.8,
                "ai_starter_kaiba", 1540, 55.0,
                "ai_equip_beat", 1540, 55.0,
                "ai_flip_control", 1514, 51.3,
                "ai_fusion_stein", 1480, 46.3,
                "ai_virus_control", 1472, 45.0,
                "ai_mill_morphing", 1472, 45.0,
                "ai_weekend_challenger", 1454, 42.5,
                "ai_street_novice", 1160, 10.0
        )));

        // 1999-12-09: Empirical calibration (N=11, 8 gpp, 440 games)
        list.add(new EraSnapshot("1999-12-09", 120, 300, era(
                "ai_burn_mage", 1654, 70.0,
                "ai_exodia_master", 1654, 70.0,
                "ai_flip_control", 1573, 58.8,
                "ai_starter_kaiba", 1564, 57.5,
                "ai_vol1_yugi", 1556, 56.3,
                "ai_virus_control", 1513, 50.0,
                "ai_weekend_challenger", 1495, 47.5,
                "ai_equip_beat", 1495, 47.5,
                "ai_mill_morphing", 1495, 47.5,
                "ai_fusion_stein", 1442, 40.0,
                "ai_street_novice", 1058, 5.0
        )));

        // 1999-12-16: Empirical calibration (N=11, 8 gpp, 440 games)
        list.add(new EraSnapshot("1999-12-16", 120, 300, era(
                "ai_burn_mage", 1614, 66.3,
                "ai_flip_control", 1605, 65.0,
                "ai_equip_beat", 1579, 61.3,
                "ai_vol1_yugi", 1546, 56.3,
                "ai_fusion_stein", 1546, 56.3,
                "ai_exodia_master", 1512, 51.3,
                "ai_mill_morphing", 1504, 50.0,
                "ai_weekend_challenger", 1479, 46.3,
                "ai_starter_kaiba", 1471, 45.0,
                "ai_virus_control", 1428, 38.8,
                "ai_street_novice", 1215, 13.8
        )));

        // 1999-12-20: Empirical calibration (N=11, 8 gpp, 440 games)
        list.add(new EraSnapshot("1999-12-20", 120, 300, era(
                "ai_exodia_master", 1604, 65.0,
                "ai_flip_control", 1570, 60.0,
                "ai_vol1_yugi", 1562, 58.8,
                "ai_starter_kaiba", 1562, 58.8,
                "ai_equip_beat", 1562, 58.8,
                "ai_burn_mage", 1537, 55.0,
                "ai_weekend_challenger", 1520, 52.5,
                "ai_fusion_stein", 1479, 46.3,
                "ai_virus_control", 1445, 41.3,
                "ai_mill_morphing", 1428, 38.8,
                "ai_street_novice", 1230, 15.0
        )));

        // 2000-01-27: Empirical calibration (N=12, 8 gpp, 528 games)
        list.add(new EraSnapshot("2000-01-27", 120, 300, era(
                "ai_exodia_master", 1695, 76.1,
                "ai_burn_mage", 1606, 64.8,
                "ai_vol1_yugi", 1590, 62.5,
                "ai_starter_kaiba", 1582, 61.4,
                "ai_flip_control", 1558, 58.0,
                "ai_bandit_keith", 1503, 50.0,
                "ai_weekend_challenger", 1480, 46.6,
                "ai_virus_control", 1480, 46.6,
                "ai_mill_morphing", 1480, 46.6,
                "ai_fusion_stein", 1424, 38.6,
                "ai_equip_beat", 1399, 35.2,
                "ai_street_novice", 1204, 13.6
        )));

        // 2000-03-01: Empirical calibration (N=12, 8 gpp, 528 games)
        list.add(new EraSnapshot("2000-03-01", 120, 300, era(
                "ai_exodia_master", 1838, 88.6,
                "ai_burn_mage", 1608, 64.8,
                "ai_flip_control", 1583, 61.4,
                "ai_starter_kaiba", 1566, 59.1,
                "ai_vol1_yugi", 1533, 54.5,
                "ai_bandit_keith", 1533, 54.5,
                "ai_weekend_challenger", 1468, 45.5,
                "ai_equip_beat", 1435, 40.9,
                "ai_virus_control", 1435, 40.9,
                "ai_fusion_stein", 1435, 40.9,
                "ai_mill_morphing", 1419, 38.6,
                "ai_street_novice", 1146, 10.2
        )));

        // 2000-03-16: Empirical calibration (N=12, 8 gpp, 528 games — Jump #16 Last Will nerf)
        list.add(new EraSnapshot("2000-03-16", 120, 300, era(
                "ai_exodia_master", 1625, 67.0,
                "ai_vol1_yugi", 1617, 65.9,
                "ai_starter_kaiba", 1592, 62.5,
                "ai_burn_mage", 1580, 60.8,
                "ai_weekend_challenger", 1557, 57.4,
                "ai_bandit_keith", 1545, 55.7,
                "ai_flip_control", 1537, 54.5,
                "ai_equip_beat", 1467, 44.3,
                "ai_virus_control", 1459, 43.2,
                "ai_mill_morphing", 1435, 39.8,
                "ai_fusion_stein", 1427, 38.6,
                "ai_street_novice", 1159, 10.2
        )));

        // 2000-04-01: Empirical calibration (N=12, 8 gpp, 528 games)
        list.add(new EraSnapshot("2000-04-01", 120, 300, era(
                "ai_exodia_master", 1579, 61.4,
                "ai_flip_control", 1571, 60.2,
                "ai_starter_kaiba", 1556, 58.0,
                "ai_weekend_challenger", 1548, 56.8,
                "ai_mill_morphing", 1548, 56.8,
                "ai_vol1_yugi", 1541, 55.7,
                "ai_bandit_keith", 1541, 55.7,
                "ai_virus_control", 1503, 50.0,
                "ai_burn_mage", 1466, 44.3,
                "ai_equip_beat", 1458, 43.2,
                "ai_fusion_stein", 1450, 42.0,
                "ai_street_novice", 1240, 15.9
        )));

        // 2000-04-20: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-04-20", 120, 300, era(
                "ai_hand_control", 1634, 69.2,
                "ai_starter_kaiba", 1592, 63.5,
                "ai_flip_control", 1592, 63.5,
                "ai_burn_mage", 1559, 58.7,
                "ai_equip_beat", 1559, 58.7,
                "ai_virus_control", 1520, 52.9,
                "ai_vol1_yugi", 1514, 51.9,
                "ai_bandit_keith", 1497, 49.5,
                "ai_weekend_challenger", 1481, 47.1,
                "ai_fusion_stein", 1468, 45.2,
                "ai_pegasus", 1462, 44.2,
                "ai_mill_morphing", 1419, 38.0,
                "ai_exodia_master", 1381, 32.7,
                "ai_street_novice", 1320, 25.0
        )));

        // 2000-05-15: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-05-15", 120, 300, era(
                "ai_hand_control", 1657, 72.1,
                "ai_flip_control", 1603, 64.9,
                "ai_bandit_keith", 1553, 57.7,
                "ai_equip_beat", 1527, 53.8,
                "ai_pegasus", 1527, 53.8,
                "ai_burn_mage", 1514, 51.9,
                "ai_vol1_yugi", 1508, 51.0,
                "ai_starter_kaiba", 1508, 51.0,
                "ai_fusion_stein", 1508, 51.0,
                "ai_virus_control", 1482, 47.1,
                "ai_mill_morphing", 1479, 46.6,
                "ai_weekend_challenger", 1436, 40.4,
                "ai_exodia_master", 1423, 38.5,
                "ai_street_novice", 1278, 20.2
        )));

        // 2000-05-18: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-05-18", 120, 300, era(
                "ai_hand_control", 1655, 72.1,
                "ai_bandit_keith", 1591, 63.5,
                "ai_starter_kaiba", 1558, 58.7,
                "ai_vol1_yugi", 1519, 52.9,
                "ai_flip_control", 1519, 52.9,
                "ai_weekend_challenger", 1507, 51.0,
                "ai_pegasus", 1507, 51.0,
                "ai_burn_mage", 1503, 50.5,
                "ai_fusion_stein", 1494, 49.0,
                "ai_virus_control", 1487, 48.1,
                "ai_equip_beat", 1462, 44.2,
                "ai_exodia_master", 1443, 41.3,
                "ai_mill_morphing", 1426, 38.9,
                "ai_street_novice", 1330, 26.0
        )));

        // 2000-05-21: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-05-21", 120, 300, era(
                "ai_starter_kaiba", 1606, 65.4,
                "ai_hand_control", 1606, 65.4,
                "ai_flip_control", 1579, 61.5,
                "ai_vol1_yugi", 1566, 59.6,
                "ai_bandit_keith", 1559, 58.7,
                "ai_burn_mage", 1539, 55.8,
                "ai_equip_beat", 1533, 54.8,
                "ai_weekend_challenger", 1494, 49.0,
                "ai_pegasus", 1475, 46.2,
                "ai_fusion_stein", 1456, 43.3,
                "ai_virus_control", 1443, 41.3,
                "ai_mill_morphing", 1436, 40.4,
                "ai_exodia_master", 1388, 33.7,
                "ai_street_novice", 1321, 25.0
        )));

        // 2000-07-13: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-07-13", 120, 300, era(
                "ai_mill_morphing", 1743, 81.3,
                "ai_hand_control", 1619, 66.8,
                "ai_flip_control", 1567, 59.6,
                "ai_vol1_yugi", 1553, 57.7,
                "ai_burn_mage", 1553, 57.7,
                "ai_starter_kaiba", 1533, 54.8,
                "ai_equip_beat", 1513, 51.9,
                "ai_weekend_challenger", 1480, 47.1,
                "ai_exodia_master", 1467, 45.2,
                "ai_bandit_keith", 1453, 43.3,
                "ai_fusion_stein", 1440, 41.3,
                "ai_pegasus", 1412, 37.5,
                "ai_virus_control", 1405, 36.5,
                "ai_street_novice", 1262, 19.2
        )));

        // 2000-07-15: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-07-15", 120, 300, era(
                "ai_mill_morphing", 1649, 71.2,
                "ai_equip_beat", 1606, 65.4,
                "ai_exodia_master", 1559, 58.7,
                "ai_flip_control", 1552, 57.7,
                "ai_vol1_yugi", 1545, 56.7,
                "ai_burn_mage", 1513, 51.9,
                "ai_weekend_challenger", 1510, 51.4,
                "ai_fusion_stein", 1491, 48.6,
                "ai_hand_control", 1491, 48.6,
                "ai_starter_kaiba", 1484, 47.6,
                "ai_bandit_keith", 1475, 46.2,
                "ai_virus_control", 1409, 36.5,
                "ai_pegasus", 1388, 33.7,
                "ai_street_novice", 1329, 26.0
        )));

        // 2000-08-15: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-08-15", 120, 300, era(
                "ai_mill_morphing", 1788, 85.6,
                "ai_vol1_yugi", 1616, 66.8,
                "ai_flip_control", 1570, 60.6,
                "ai_starter_kaiba", 1543, 56.7,
                "ai_fusion_stein", 1530, 54.8,
                "ai_equip_beat", 1510, 51.9,
                "ai_hand_control", 1484, 48.1,
                "ai_exodia_master", 1477, 47.1,
                "ai_burn_mage", 1470, 46.2,
                "ai_weekend_challenger", 1434, 40.9,
                "ai_virus_control", 1417, 38.5,
                "ai_bandit_keith", 1417, 38.5,
                "ai_pegasus", 1386, 34.1,
                "ai_street_novice", 1357, 30.3
        )));

        // 2000-08-20: Empirical calibration (N=15, 8 gpp, 840 games)
        list.add(new EraSnapshot("2000-08-20", 120, 300, era(
                "ai_mill_morphing", 1740, 80.8,
                "ai_flip_control", 1641, 69.6,
                "ai_vol1_yugi", 1581, 61.6,
                "ai_weekend_challenger", 1561, 58.9,
                "ai_equip_beat", 1555, 58.0,
                "ai_burn_mage", 1530, 54.5,
                "ai_hand_control", 1530, 54.5,
                "ai_starter_kaiba", 1511, 51.8,
                "ai_bandit_keith", 1465, 45.1,
                "ai_exodia_master", 1449, 42.9,
                "ai_pegasus", 1430, 40.2,
                "ai_fusion_stein", 1427, 39.7,
                "ai_asia_champ_2000", 1395, 35.3,
                "ai_virus_control", 1378, 33.0,
                "ai_street_novice", 1306, 24.1
        )));

        // 2000-08-21: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-08-21", 120, 300, era(
                "ai_mill_morphing", 1753, 82.2,
                "ai_starter_kaiba", 1571, 60.1,
                "ai_equip_beat", 1571, 60.1,
                "ai_vol1_yugi", 1560, 58.7,
                "ai_burn_mage", 1527, 53.8,
                "ai_flip_control", 1527, 53.8,
                "ai_exodia_master", 1527, 53.8,
                "ai_fusion_stein", 1514, 51.9,
                "ai_hand_control", 1494, 49.0,
                "ai_bandit_keith", 1474, 46.2,
                "ai_weekend_challenger", 1444, 41.8,
                "ai_virus_control", 1440, 41.3,
                "ai_pegasus", 1343, 28.4,
                "ai_street_novice", 1257, 18.8
        )));

        // 2000-09-21: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-09-21", 120, 300, era(
                "ai_mill_morphing", 1821, 88.0,
                "ai_flip_control", 1598, 64.4,
                "ai_equip_beat", 1556, 58.7,
                "ai_starter_kaiba", 1543, 56.7,
                "ai_exodia_master", 1510, 51.9,
                "ai_hand_control", 1510, 51.9,
                "ai_weekend_challenger", 1496, 50.0,
                "ai_vol1_yugi", 1496, 50.0,
                "ai_burn_mage", 1483, 48.1,
                "ai_bandit_keith", 1463, 45.2,
                "ai_virus_control", 1420, 38.9,
                "ai_fusion_stein", 1413, 38.0,
                "ai_pegasus", 1370, 32.2,
                "ai_street_novice", 1321, 26.0
        )));

        // 2000-09-28: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-09-28", 120, 300, era(
                "ai_mill_morphing", 1650, 71.2,
                "ai_burn_mage", 1607, 65.4,
                "ai_equip_beat", 1582, 62.0,
                "ai_starter_kaiba", 1569, 60.1,
                "ai_hand_control", 1566, 59.6,
                "ai_weekend_challenger", 1530, 54.3,
                "ai_fusion_stein", 1517, 52.4,
                "ai_bandit_keith", 1507, 51.0,
                "ai_pegasus", 1474, 46.2,
                "ai_vol1_yugi", 1448, 42.3,
                "ai_street_novice", 1432, 39.9,
                "ai_exodia_master", 1411, 37.0,
                "ai_flip_control", 1365, 30.8,
                "ai_virus_control", 1343, 27.9
        )));

        // 2000-11-01: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-11-01", 120, 300, era(
                "ai_mill_morphing", 1610, 65.9,
                "ai_vol1_yugi", 1606, 65.4,
                "ai_starter_kaiba", 1583, 62.0,
                "ai_weekend_challenger", 1576, 61.1,
                "ai_hand_control", 1563, 59.1,
                "ai_fusion_stein", 1527, 53.8,
                "ai_equip_beat", 1517, 52.4,
                "ai_flip_control", 1495, 49.0,
                "ai_bandit_keith", 1469, 45.2,
                "ai_pegasus", 1466, 44.7,
                "ai_burn_mage", 1449, 42.3,
                "ai_exodia_master", 1436, 40.4,
                "ai_street_novice", 1409, 36.5,
                "ai_virus_control", 1296, 22.1
        )));

        // 2000-11-21: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-11-21", 120, 300, era(
                "ai_mill_morphing", 1616, 66.8,
                "ai_equip_beat", 1578, 61.5,
                "ai_starter_kaiba", 1565, 59.6,
                "ai_vol1_yugi", 1552, 57.7,
                "ai_hand_control", 1536, 55.3,
                "ai_weekend_challenger", 1533, 54.8,
                "ai_bandit_keith", 1533, 54.8,
                "ai_fusion_stein", 1507, 51.0,
                "ai_flip_control", 1504, 50.5,
                "ai_burn_mage", 1498, 49.5,
                "ai_pegasus", 1443, 41.3,
                "ai_exodia_master", 1410, 36.5,
                "ai_virus_control", 1382, 32.7,
                "ai_street_novice", 1345, 27.9
        )));

        // 2000-11-23: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-11-23", 120, 300, era(
                "ai_equip_beat", 1603, 64.9,
                "ai_mill_morphing", 1599, 64.4,
                "ai_weekend_challenger", 1572, 60.6,
                "ai_vol1_yugi", 1559, 58.7,
                "ai_hand_control", 1556, 58.2,
                "ai_bandit_keith", 1546, 56.7,
                "ai_fusion_stein", 1533, 54.8,
                "ai_starter_kaiba", 1527, 53.8,
                "ai_burn_mage", 1514, 51.9,
                "ai_flip_control", 1436, 40.4,
                "ai_pegasus", 1423, 38.5,
                "ai_exodia_master", 1416, 37.5,
                "ai_virus_control", 1381, 32.7,
                "ai_street_novice", 1337, 26.9
        )));

        // 2000-12-07: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-12-07", 120, 300, era(
                "ai_starter_kaiba", 1623, 67.8,
                "ai_mill_morphing", 1572, 60.6,
                "ai_virus_control", 1559, 58.7,
                "ai_hand_control", 1559, 58.7,
                "ai_equip_beat", 1555, 58.2,
                "ai_weekend_challenger", 1546, 56.7,
                "ai_fusion_stein", 1526, 53.8,
                "ai_vol1_yugi", 1514, 51.9,
                "ai_burn_mage", 1501, 50.0,
                "ai_flip_control", 1466, 44.7,
                "ai_bandit_keith", 1466, 44.7,
                "ai_exodia_master", 1389, 33.7,
                "ai_pegasus", 1389, 33.7,
                "ai_street_novice", 1337, 26.9
        )));

        // 2000-12-14: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-12-14", 120, 300, era(
                "ai_weekend_challenger", 1606, 65.4,
                "ai_equip_beat", 1603, 64.9,
                "ai_hand_control", 1599, 64.4,
                "ai_burn_mage", 1592, 63.5,
                "ai_virus_control", 1549, 57.2,
                "ai_mill_morphing", 1536, 55.3,
                "ai_starter_kaiba", 1533, 54.8,
                "ai_vol1_yugi", 1488, 48.1,
                "ai_exodia_master", 1475, 46.2,
                "ai_bandit_keith", 1452, 42.8,
                "ai_flip_control", 1435, 40.4,
                "ai_street_novice", 1422, 38.5,
                "ai_fusion_stein", 1362, 30.3,
                "ai_pegasus", 1347, 28.4
        )));

        // 2000-12-21: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-12-21", 120, 300, era(
                "ai_burn_mage", 1608, 65.4,
                "ai_hand_control", 1608, 65.4,
                "ai_starter_kaiba", 1601, 64.4,
                "ai_vol1_yugi", 1580, 61.5,
                "ai_equip_beat", 1560, 58.7,
                "ai_weekend_challenger", 1554, 57.7,
                "ai_mill_morphing", 1540, 55.8,
                "ai_virus_control", 1537, 55.3,
                "ai_fusion_stein", 1462, 44.2,
                "ai_bandit_keith", 1439, 40.9,
                "ai_flip_control", 1428, 39.4,
                "ai_street_novice", 1397, 35.1,
                "ai_exodia_master", 1380, 32.7,
                "ai_pegasus", 1306, 23.6
        )));

        // 2000-12-23: Empirical calibration (N=14, 8 gpp, 728 games)
        list.add(new EraSnapshot("2000-12-23", 120, 300, era(
                "ai_burn_mage", 1644, 70.2,
                "ai_equip_beat", 1629, 68.3,
                "ai_weekend_challenger", 1587, 62.5,
                "ai_hand_control", 1583, 62.0,
                "ai_mill_morphing", 1580, 61.5,
                "ai_starter_kaiba", 1566, 59.6,
                "ai_virus_control", 1533, 54.8,
                "ai_exodia_master", 1480, 47.1,
                "ai_bandit_keith", 1437, 40.9,
                "ai_flip_control", 1427, 39.4,
                "ai_fusion_stein", 1407, 36.5,
                "ai_street_novice", 1393, 34.6,
                "ai_vol1_yugi", 1385, 33.7,
                "ai_pegasus", 1349, 28.8
        )));

        return Collections.unmodifiableList(list);
    }

    /** Runtime custom round-robin Elo snapshots keyed by canonical Elo anchor date (YYYY-MM-DD). */
    private static final Map<String, EraSnapshot> CUSTOM_SNAPSHOTS = new TreeMap<>();
    /**
     * Live Elo snapshots combining pure-AI baseline + player-deck duels, keyed by canonical Elo
     * anchor date (YYYY-MM-DD). Dates without new cards/rules/banlists/errata/AI roster changes
     * bind directly to their preceding anchor date so reads & updates stay 100% synchronized.
     */
    private static final Map<String, EraSnapshot> DAILY_LIVE_SNAPSHOTS = new TreeMap<>();
    /** Cached human-readable display names for player deck IDs (player_deck:...). */
    private static final Map<String, String> PLAYER_DECK_DISPLAY_NAMES = new LinkedHashMap<>();
    /** Sorted set of dates where the OCG meta or active AI roster changes; all other dates bind to floor(date). */
    private static volatile java.util.TreeSet<String> ELO_ANCHOR_DATES = buildDefaultAnchorDates();

    private static final double SYNTHETIC_AI_BASE_GPP = 8.0;

    private static java.util.TreeSet<String> buildDefaultAnchorDates() {
        java.util.TreeSet<String> set = new java.util.TreeSet<>();
        for (EraSnapshot snap : SNAPSHOTS) {
            if (snap != null && snap.effectiveDate != null && !snap.effectiveDate.isEmpty()) {
                set.add(snap.effectiveDate);
            }
        }
        return set;
    }

    /**
     * Configures the full set of OCG meta-change anchor dates (new card first releases, rule shifts,
     * banlist changes, card errata revisions, and AI roster/deck changes) from {@code catalog}.
     * Any timeline date NOT in this set binds its Elo directly to the latest preceding anchor date.
     */
    public static void configureEloAnchorDates(cn.garymb.ygomobile.rpg.model.RpgCatalog catalog) {
        if (catalog == null) {
            ELO_ANCHOR_DATES = buildDefaultAnchorDates();
            return;
        }
        java.util.TreeSet<String> anchors = TimelineEngine.getEloMetaAnchorDates(
                catalog, AiDeckGenerator.getDemoOpponents());
        if (anchors.isEmpty()) {
            ELO_ANCHOR_DATES = buildDefaultAnchorDates();
        } else {
            ELO_ANCHOR_DATES = anchors;
        }
    }

    /**
     * Resolves {@code currentDate} to its canonical Elo anchor date: if {@code currentDate} has
     * no new card release, rule revision, banlist change, errata revision, or AI roster change,
     * returns the latest preceding anchor date so both dates share & synchronously update one Elo.
     */
    public static String resolveEloAnchorDate(String currentDate) {
        String norm = (currentDate != null && !currentDate.trim().isEmpty())
                ? currentDate.trim()
                : "1999-02-04";
        java.util.TreeSet<String> anchors = ELO_ANCHOR_DATES;
        if (anchors == null || anchors.isEmpty()) {
            return norm;
        }
        String floor = anchors.floor(norm);
        return floor != null ? floor : anchors.first();
    }

    /** Returns true if {@code currentDate} is bound to an earlier meta-anchor date rather than having its own Elo epoch. */
    public static boolean isDateBoundToPreviousAnchor(String currentDate) {
        String norm = (currentDate != null && !currentDate.trim().isEmpty())
                ? currentDate.trim()
                : "1999-02-04";
        return !norm.equals(resolveEloAnchorDate(norm));
    }

    /**
     * Aggregates the player's AI-battle record across all timeline dates belonging to the same
     * canonical Elo/meta anchor period as {@code currentDate} (i.e. all battles since the latest
     * card-pool, rule, errata, banlist, or AI-roster change). Preserves per-date granularity in
     * {@link RpgProfile#dailyBattleRecords} without mutating historical entries.
     */
    public static RpgProfile.DailyBattleRecord getEraBattleRecord(RpgProfile profile, String currentDate) {
        if (profile == null || profile.dailyBattleRecords == null || profile.dailyBattleRecords.isEmpty()) {
            return new RpgProfile.DailyBattleRecord(0, 0, 0);
        }
        String anchor = resolveEloAnchorDate(currentDate);
        int wins = 0;
        int losses = 0;
        int draws = 0;
        for (Map.Entry<String, RpgProfile.DailyBattleRecord> entry : profile.dailyBattleRecords.entrySet()) {
            if (entry == null || entry.getValue() == null) continue;
            if (anchor.equals(resolveEloAnchorDate(entry.getKey()))) {
                wins += entry.getValue().wins;
                losses += entry.getValue().losses;
                draws += entry.getValue().draws;
            }
        }
        return new RpgProfile.DailyBattleRecord(wins, losses, draws);
    }

    /** Unified leaderboard entry for both AI opponents and player decks on a specific date. */
    public static final class RankedRating {
        public final String id;
        public final String displayName;
        public final boolean isPlayer;
        public final int rank;
        public final int totalCount;
        public final RewardTriple triple;

        public RankedRating(String id,
                            String displayName,
                            boolean isPlayer,
                            int rank,
                            int totalCount,
                            RewardTriple triple) {
            this.id = id;
            this.displayName = displayName;
            this.isPlayer = isPlayer;
            this.rank = rank;
            this.totalCount = totalCount;
            this.triple = triple;
        }
    }

    private static int[] resolveBaselineBounds(String effectiveDate) {
        EraSnapshot latest = null;
        for (EraSnapshot snap : SNAPSHOTS) {
            if (snap.effectiveDate.compareTo(effectiveDate) <= 0) {
                latest = snap;
            }
        }
        if (latest != null) {
            return new int[]{latest.floorWin, latest.ceilingWin};
        }
        return new int[]{MIN_WIN_BOUNTY, MAX_WIN_BOUNTY};
    }

    private static EraSnapshot buildCustomEraSnapshot(String effectiveDate,
                                                      Map<String, RpgProfile.CustomEloEntry> customEntries) {
        Map<String, Entry> ratings = new LinkedHashMap<>();
        if (customEntries != null) {
            for (Map.Entry<String, RpgProfile.CustomEloEntry> e : customEntries.entrySet()) {
                if (e.getKey() != null && !e.getKey().isEmpty() && e.getValue() != null) {
                    double wr = Math.round(e.getValue().winRate * 10.0) / 10.0;
                    ratings.put(e.getKey(), new Entry(e.getValue().elo, wr));
                }
            }
        }
        if (ratings.isEmpty()) return null;
        int[] bounds = resolveBaselineBounds(effectiveDate);
        return new EraSnapshot(effectiveDate, bounds[0], bounds[1], ratings);
    }

    /**
     * Replaces all in-memory custom Elo overrides with those loaded from persistent {@link RpgProfile}.
     */
    public static void loadCustomSnapshots(Map<String, Map<String, RpgProfile.CustomEloEntry>> saved) {
        synchronized (CUSTOM_SNAPSHOTS) {
            CUSTOM_SNAPSHOTS.clear();
            if (saved == null || saved.isEmpty()) return;
            for (Map.Entry<String, Map<String, RpgProfile.CustomEloEntry>> e : saved.entrySet()) {
                String rawDate = e.getKey() != null ? e.getKey().trim() : "";
                if (rawDate.isEmpty() || e.getValue() == null || e.getValue().isEmpty()) continue;
                String date = resolveEloAnchorDate(rawDate);
                EraSnapshot snap = buildCustomEraSnapshot(date, e.getValue());
                if (snap != null) {
                    CUSTOM_SNAPSHOTS.put(date, snap);
                }
            }
        }
    }

    /**
     * Normalizes any legacy non-anchor dates inside {@link RpgProfile} into their canonical Elo
     * anchor dates, then synchronizes both custom AI round-robin snapshots AND all per-anchor live
     * player+AI Elo snapshots. Call on startup, resume, and before duel settlement.
     */
    public static void syncProfileSnapshots(RpgProfile profile) {
        if (profile == null) {
            clearCustomSnapshots();
            return;
        }
        // Migrate any persisted non-anchor date entries into their canonical anchor dates
        if (profile.customEloSnapshots != null && !profile.customEloSnapshots.isEmpty()) {
            List<String> keys = new ArrayList<>(profile.customEloSnapshots.keySet());
            for (String rawDate : keys) {
                String anchor = resolveEloAnchorDate(rawDate);
                if (!anchor.equals(rawDate)) {
                    Map<String, RpgProfile.CustomEloEntry> entries = profile.customEloSnapshots.remove(rawDate);
                    if (entries != null && !entries.isEmpty()) {
                        profile.putCustomEloSnapshot(anchor, entries);
                    }
                }
            }
        }
        if (profile.customAiPairMatrices != null && !profile.customAiPairMatrices.isEmpty()) {
            List<String> keys = new ArrayList<>(profile.customAiPairMatrices.keySet());
            for (String rawDate : keys) {
                String anchor = resolveEloAnchorDate(rawDate);
                if (!anchor.equals(rawDate)) {
                    Map<String, int[]> mat = profile.customAiPairMatrices.remove(rawDate);
                    if (mat != null && !mat.isEmpty()) {
                        profile.putCustomAiPairMatrix(anchor, mat);
                    }
                }
            }
        }
        if (profile.dailyPlayerEloHistory != null && !profile.dailyPlayerEloHistory.isEmpty()) {
            List<String> keys = new ArrayList<>(profile.dailyPlayerEloHistory.keySet());
            for (String rawDate : keys) {
                String anchor = resolveEloAnchorDate(rawDate);
                if (!anchor.equals(rawDate)) {
                    profile.mergePlayerEloHistoryDate(rawDate, anchor);
                }
            }
        }
        if (profile.dailyAiRandomMatches != null && !profile.dailyAiRandomMatches.isEmpty()) {
            List<String> keys = new ArrayList<>(profile.dailyAiRandomMatches.keySet());
            for (String rawDate : keys) {
                String anchor = resolveEloAnchorDate(rawDate);
                if (!anchor.equals(rawDate)) {
                    profile.mergeDailyAiRandomMatchesDate(rawDate, anchor);
                }
            }
        }

        loadCustomSnapshots(profile.customEloSnapshots);
        synchronized (CUSTOM_SNAPSHOTS) {
            DAILY_LIVE_SNAPSHOTS.clear();
            PLAYER_DECK_DISPLAY_NAMES.clear();
        }
        java.util.Set<String> liveDates = new java.util.LinkedHashSet<>();
        if (profile.dailyPlayerEloHistory != null && !profile.dailyPlayerEloHistory.isEmpty()) {
            liveDates.addAll(profile.dailyPlayerEloHistory.keySet());
        }
        if (profile.dailyAiRandomMatches != null && !profile.dailyAiRandomMatches.isEmpty()) {
            liveDates.addAll(profile.dailyAiRandomMatches.keySet());
        }
        for (String date : liveDates) {
            recomputeDailyEloWithPlayerHistory(date, profile);
        }
    }

    /**
     * Installs or updates a custom round-robin Elo snapshot for {@code effectiveDate} (bound to its
     * canonical Elo anchor date). Automatically recomputes Fisher-Jenks S/A/B/C/D tiers, rewards,
     * AI sort order, and trend chart points.
     */
    public static void putCustomSnapshot(String effectiveDate,
                                         Map<String, RpgProfile.CustomEloEntry> customEntries) {
        if (effectiveDate == null || effectiveDate.trim().isEmpty()) return;
        String date = resolveEloAnchorDate(effectiveDate);
        EraSnapshot snap = buildCustomEraSnapshot(date, customEntries);
        if (snap == null) return;
        synchronized (CUSTOM_SNAPSHOTS) {
            CUSTOM_SNAPSHOTS.put(date, snap);
        }
    }

    /** Extracts AI-only Elo & win-rate entries from a completed round-robin {@link RoundRobinLeagueEngine.LeagueResult}. */
    public static Map<String, RpgProfile.CustomEloEntry> buildCustomEntriesFromLeague(
            RoundRobinLeagueEngine.LeagueResult result) {
        Map<String, RpgProfile.CustomEloEntry> out = new LinkedHashMap<>();
        if (result == null || result.standings == null) return out;
        List<RoundRobinLeagueEngine.Participant> aiList = new ArrayList<>();
        for (RoundRobinLeagueEngine.Participant p : result.standings) {
            if (p != null && !p.isPlayer && p.id != null && !p.id.isEmpty()) {
                aiList.add(p);
            }
        }
        Collections.sort(aiList, (a, b) -> Integer.compare(b.eloRating, a.eloRating));
        for (RoundRobinLeagueEngine.Participant p : aiList) {
            double wr = Math.round(p.getWinRatePercent() * 10.0) / 10.0;
            out.put(p.id, new RpgProfile.CustomEloEntry(p.eloRating, wr));
        }
        return out;
    }

    /**
     * Extracts the exact AI-vs-AI head-to-head match matrix from a completed round-robin league,
     * keyed by {@code "aiA|aiB"} (lexicographically ordered) -> {@code [winsA, winsB, draws]}.
     */
    public static Map<String, int[]> extractAiPairMatrixFromLeague(RoundRobinLeagueEngine.LeagueResult result) {
        Map<String, int[]> matrix = new LinkedHashMap<>();
        if (result == null || result.standings == null) return matrix;
        for (RoundRobinLeagueEngine.Participant p : result.standings) {
            if (p == null || p.isPlayer || p.id == null || p.id.isEmpty() || p.headToHead == null) {
                continue;
            }
            for (Map.Entry<String, int[]> e : p.headToHead.entrySet()) {
                String oppId = e.getKey();
                int[] rec = e.getValue();
                if (oppId == null || oppId.isEmpty() || RpgProfile.isPlayerDeckId(oppId)
                        || rec == null || rec.length < 3) {
                    continue;
                }
                if (p.id.compareTo(oppId) < 0) {
                    int total = rec[0] + rec[1] + rec[2];
                    if (total > 0) {
                        matrix.put(p.id + "|" + oppId, new int[]{rec[0], rec[1], rec[2]});
                    }
                }
            }
        }
        return matrix;
    }

    /**
     * Applies a finished AI round-robin {@link RoundRobinLeagueEngine.LeagueResult} as the active
     * calibrated Elo snapshot for {@code effectiveDate} (bound to its canonical anchor date),
     * returning the persistable map for {@link RpgProfile}.
     */
    public static Map<String, RpgProfile.CustomEloEntry> applyLeagueResult(
            String effectiveDate,
            RoundRobinLeagueEngine.LeagueResult result) {
        Map<String, RpgProfile.CustomEloEntry> entries = buildCustomEntriesFromLeague(result);
        if (!entries.isEmpty()) {
            putCustomSnapshot(resolveEloAnchorDate(effectiveDate), entries);
        }
        return entries;
    }

    /**
     * Recomputes the Bradley-Terry Elo, Fisher-Jenks S~D tiers, and token bounties for
     * {@code currentDate} (resolved to its canonical Elo anchor date) by combining:
     * <ol>
     *   <li>The pure-AI baseline on that anchor date (exact {@code customAiPairMatrices} if user
     *       recalibrated this anchor, else BT-consistent 8-games/pair synthetic AI matrix matching
     *       the active pure-AI baseline Elos), and</li>
     *   <li>All accumulated player-deck-vs-AI matches recorded on that anchor date in
     *       {@link RpgProfile#dailyPlayerEloHistory} (each distinct player deck rated separately).</li>
     * </ol>
     *
     * @return {@code true} if a live player+AI snapshot was computed and installed for the anchor date;
     *         {@code false} if no player duels exist on that anchor date (reverts to pure-AI baseline).
     */
    public static boolean recomputeDailyEloWithPlayerHistory(String currentDate, RpgProfile profile) {
        String rawDate = (currentDate != null && !currentDate.trim().isEmpty())
                ? currentDate.trim()
                : "1999-02-04";
        String date = resolveEloAnchorDate(rawDate);
        if (profile == null) {
            removeDailyLiveSnapshot(date);
            return false;
        }
        if (!rawDate.equals(date)) {
            profile.mergePlayerEloHistoryDate(rawDate, date);
            profile.mergeDailyAiRandomMatchesDate(rawDate, date);
        }
        Map<String, RpgProfile.PlayerDeckDailyEloHistory> deckHistMap =
                profile.getPlayerEloHistoryForDate(date);
        List<RpgProfile.PlayerDeckDailyEloHistory> activePlayerDecks = new ArrayList<>();
        for (RpgProfile.PlayerDeckDailyEloHistory h : deckHistMap.values()) {
            if (h != null && h.deckKey != null && !h.deckKey.isEmpty() && h.getTotalGames() > 0) {
                activePlayerDecks.add(h);
            }
        }
        Map<String, int[]> aiRandomMatches = profile.getDailyAiRandomMatchesForDate(date);
        boolean hasAiRandom = profile.hasDailyAiRandomMatchesForDate(date);
        if (activePlayerDecks.isEmpty() && !hasAiRandom) {
            removeDailyLiveSnapshot(date);
            return false;
        }

        EraSnapshot baseSnap;
        boolean hasExactCustomOnDate;
        synchronized (CUSTOM_SNAPSHOTS) {
            baseSnap = findLatestBaseSnapshotLocked(date);
            hasExactCustomOnDate = CUSTOM_SNAPSHOTS.containsKey(date);
        }

        List<cn.garymb.ygomobile.rpg.model.AiOpponent> availableOpps =
                TimelineEngine.getAvailableOpponents(AiDeckGenerator.getDemoOpponents(), date);
        List<String> aiIds = new ArrayList<>();
        Map<String, Integer> aiBaseElos = new LinkedHashMap<>();
        for (cn.garymb.ygomobile.rpg.model.AiOpponent opp : availableOpps) {
            if (opp == null || opp.id == null || opp.id.isEmpty()) continue;
            aiIds.add(opp.id);
            Entry be = baseSnap != null ? baseSnap.ratings.get(opp.id) : null;
            aiBaseElos.put(opp.id, be != null ? be.elo : 1500);
        }
        if (aiIds.isEmpty() && baseSnap != null) {
            for (Map.Entry<String, Entry> e : baseSnap.ratings.entrySet()) {
                aiIds.add(e.getKey());
                aiBaseElos.put(e.getKey(), e.getValue().elo);
            }
        }
        if (aiIds.isEmpty()) {
            removeDailyLiveSnapshot(date);
            return false;
        }

        int m = aiIds.size();
        int k = activePlayerDecks.size();
        int n = m + k;
        List<String> allIds = new ArrayList<>(n);
        Map<String, Integer> idxById = new LinkedHashMap<>(n * 2);
        for (int i = 0; i < m; i++) {
            String id = aiIds.get(i);
            allIds.add(id);
            idxById.put(id, i);
        }
        for (int r = 0; r < k; r++) {
            String id = activePlayerDecks.get(r).deckKey;
            allIds.add(id);
            idxById.put(id, m + r);
        }

        double[] rawWins = new double[n];
        double[][] games = new double[n][n];

        // 1. Seed AI-vs-AI baseline pairwise matrix
        Map<String, int[]> exactAiMatrix = hasExactCustomOnDate ? profile.getCustomAiPairMatrix(date) : null;
        for (int i = 0; i < m; i++) {
            String idI = aiIds.get(i);
            int eloI = aiBaseElos.get(idI);
            for (int j = i + 1; j < m; j++) {
                String idJ = aiIds.get(j);
                int eloJ = aiBaseElos.get(idJ);
                boolean seededExact = false;
                if (exactAiMatrix != null) {
                    boolean iFirst = idI.compareTo(idJ) < 0;
                    String pairKey = iFirst ? (idI + "|" + idJ) : (idJ + "|" + idI);
                    int[] rec = exactAiMatrix.get(pairKey);
                    if (rec != null && rec.length >= 3) {
                        int g = rec[0] + rec[1] + rec[2];
                        if (g > 0) {
                            double wI = (iFirst ? rec[0] : rec[1]) + 0.5 * rec[2];
                            double wJ = (iFirst ? rec[1] : rec[0]) + 0.5 * rec[2];
                            games[i][j] = g;
                            games[j][i] = g;
                            rawWins[i] += wI;
                            rawWins[j] += wJ;
                            seededExact = true;
                        }
                    }
                }
                if (!seededExact) {
                    double pIJ = 1.0 / (1.0 + Math.pow(10.0, (eloJ - eloI) / 400.0));
                    games[i][j] = SYNTHETIC_AI_BASE_GPP;
                    games[j][i] = SYNTHETIC_AI_BASE_GPP;
                    rawWins[i] += SYNTHETIC_AI_BASE_GPP * pIJ;
                    rawWins[j] += SYNTHETIC_AI_BASE_GPP * (1.0 - pIJ);
                }
            }
        }

        // 2. Fold in all player-deck-vs-AI real duels recorded on this anchor date
        for (int r = 0; r < k; r++) {
            RpgProfile.PlayerDeckDailyEloHistory hist = activePlayerDecks.get(r);
            int pIdx = m + r;
            if (hist.vsAi == null) continue;
            for (Map.Entry<String, int[]> e : hist.vsAi.entrySet()) {
                Integer aiIdx = idxById.get(e.getKey());
                int[] rec = e.getValue();
                if (aiIdx == null || rec == null || rec.length < 3) continue;
                int pw = Math.max(0, rec[0]);
                int pl = Math.max(0, rec[1]);
                int pd = Math.max(0, rec[2]);
                int g = pw + pl + pd;
                if (g <= 0) continue;
                games[pIdx][aiIdx] += g;
                games[aiIdx][pIdx] += g;
                rawWins[pIdx] += pw + 0.5 * pd;
                rawWins[aiIdx] += pl + 0.5 * pd;
            }
        }

        // 2b. Additively fold in AI-vs-AI concurrent random-round duels recorded on this anchor date
        if (aiRandomMatches != null && !aiRandomMatches.isEmpty()) {
            for (Map.Entry<String, int[]> e : aiRandomMatches.entrySet()) {
                String pairKey = e.getKey();
                int[] rec = e.getValue();
                if (pairKey == null || rec == null || rec.length < 3) continue;
                int sep = pairKey.indexOf('|');
                if (sep <= 0 || sep >= pairKey.length() - 1) continue;
                Integer idxA = idxById.get(pairKey.substring(0, sep));
                Integer idxB = idxById.get(pairKey.substring(sep + 1));
                if (idxA == null || idxB == null || idxA.equals(idxB)) continue;
                int wa = Math.max(0, rec[0]);
                int wb = Math.max(0, rec[1]);
                int d = Math.max(0, rec[2]);
                int g = wa + wb + d;
                if (g <= 0) continue;
                games[idxA][idxB] += g;
                games[idxB][idxA] += g;
                rawWins[idxA] += wa + 0.5 * d;
                rawWins[idxB] += wb + 0.5 * d;
            }
        }

        // 3. Solve global Bradley-Terry MLE across all AIs + participating player decks:
        //    - Established AIs keep light PRIOR_GAMES=2 (already backed by ~100+ round-robin games).
        //    - Player decks use realistic PLAYER_PRIOR_GAMES=10 (5W-5L @ 1500, ~K=32) so 1-2 wins
        //      climb steadily instead of vaulting straight to #1/#2, while fading naturally as games grow.
        //    - Geometric mean is anchored to the m established AIs so newly joining player decks do not
        //      pull bystander AIs' baseline Elos down/up.
        double[] priorGames = new double[n];
        for (int i = 0; i < m; i++) {
            priorGames[i] = RoundRobinLeagueEngine.PRIOR_GAMES;
        }
        for (int r = 0; r < k; r++) {
            priorGames[m + r] = RoundRobinLeagueEngine.PLAYER_PRIOR_GAMES;
        }
        int[] elos = RoundRobinLeagueEngine.computeBradleyTerryEloScores(rawWins, games, priorGames, m);

        List<Integer> order = new ArrayList<>(n);
        for (int i = 0; i < n; i++) order.add(i);
        Collections.sort(order, (a, b) -> {
            int cmp = Integer.compare(elos[b], elos[a]);
            if (cmp != 0) return cmp;
            return allIds.get(a).compareTo(allIds.get(b));
        });

        Map<String, Entry> ratings = new LinkedHashMap<>(n * 2);
        for (int idx : order) {
            double totalG = 0.0;
            for (int j = 0; j < n; j++) {
                totalG += games[idx][j];
            }
            double wr = totalG > 0.0
                    ? (Math.round((rawWins[idx] * 100.0 / totalG) * 10.0) / 10.0)
                    : 50.0;
            ratings.put(allIds.get(idx), new Entry(elos[idx], wr));
        }

        int[] bounds = resolveBaselineBounds(date);
        EraSnapshot liveSnap = new EraSnapshot(date, bounds[0], bounds[1], ratings);
        synchronized (CUSTOM_SNAPSHOTS) {
            DAILY_LIVE_SNAPSHOTS.put(date, liveSnap);
            for (RpgProfile.PlayerDeckDailyEloHistory h : activePlayerDecks) {
                if (h.deckKey != null && h.deckName != null && !h.deckName.trim().isEmpty()) {
                    PLAYER_DECK_DISPLAY_NAMES.put(h.deckKey, h.deckName.trim());
                }
            }
        }
        return true;
    }

    /** Removes the live player+AI Elo snapshot for {@code effectiveDate} (resolved to its canonical anchor date). */
    public static boolean removeDailyLiveSnapshot(String effectiveDate) {
        if (effectiveDate == null || effectiveDate.trim().isEmpty()) return false;
        String date = resolveEloAnchorDate(effectiveDate);
        synchronized (CUSTOM_SNAPSHOTS) {
            return DAILY_LIVE_SNAPSHOTS.remove(date) != null;
        }
    }

    /** Returns true if {@code effectiveDate}'s canonical Elo anchor currently has a live player+AI snapshot. */
    public static boolean hasDailyLiveSnapshot(String effectiveDate) {
        if (effectiveDate == null || effectiveDate.trim().isEmpty()) return false;
        String date = resolveEloAnchorDate(effectiveDate);
        synchronized (CUSTOM_SNAPSHOTS) {
            return DAILY_LIVE_SNAPSHOTS.containsKey(date);
        }
    }

    /** Returns the cached display name for a player deck ID, or {@code null} if unknown. */
    public static String getPlayerDeckDisplayName(String deckKey) {
        if (deckKey == null) return null;
        synchronized (CUSTOM_SNAPSHOTS) {
            return PLAYER_DECK_DISPLAY_NAMES.get(deckKey);
        }
    }

    /** Returns an immutable copy of all known player deck display names (for trend chart labels). */
    public static Map<String, String> getAllPlayerDeckDisplayNames() {
        synchronized (CUSTOM_SNAPSHOTS) {
            return new LinkedHashMap<>(PLAYER_DECK_DISPLAY_NAMES);
        }
    }

    /** Removes the custom Elo override for {@code effectiveDate} (resolved to its canonical anchor date). */
    public static boolean removeCustomSnapshot(String effectiveDate) {
        if (effectiveDate == null || effectiveDate.trim().isEmpty()) return false;
        String date = resolveEloAnchorDate(effectiveDate);
        synchronized (CUSTOM_SNAPSHOTS) {
            return CUSTOM_SNAPSHOTS.remove(date) != null;
        }
    }

    /** Clears all runtime custom and daily live Elo overrides (reverts entire timeline to built-in benchmarks). */
    public static void clearCustomSnapshots() {
        synchronized (CUSTOM_SNAPSHOTS) {
            CUSTOM_SNAPSHOTS.clear();
            DAILY_LIVE_SNAPSHOTS.clear();
            PLAYER_DECK_DISPLAY_NAMES.clear();
        }
    }

    /** Returns true if an explicit user-recalibrated pure-AI Elo snapshot exists for {@code effectiveDate}'s anchor. */
    public static boolean hasCustomSnapshot(String effectiveDate) {
        if (effectiveDate == null || effectiveDate.trim().isEmpty()) return false;
        String date = resolveEloAnchorDate(effectiveDate);
        synchronized (CUSTOM_SNAPSHOTS) {
            return CUSTOM_SNAPSHOTS.containsKey(date);
        }
    }

    /** Returns true if the effective snapshot active at {@code currentDate} comes from user recalibration. */
    public static boolean isEffectiveSnapshotCustom(String currentDate) {
        String date = resolveEloAnchorDate(currentDate);
        synchronized (CUSTOM_SNAPSHOTS) {
            if (CUSTOM_SNAPSHOTS.isEmpty()) return false;
            EraSnapshot latest = findLatestBaseSnapshotLocked(date);
            return latest != null && CUSTOM_SNAPSHOTS.containsKey(latest.effectiveDate);
        }
    }

    private static List<EraSnapshot> getMergedBaseSnapshotsLocked() {
        if (CUSTOM_SNAPSHOTS.isEmpty()) {
            return SNAPSHOTS;
        }
        TreeMap<String, EraSnapshot> merged = new TreeMap<>();
        for (EraSnapshot snap : SNAPSHOTS) {
            merged.put(snap.effectiveDate, snap);
        }
        merged.putAll(CUSTOM_SNAPSHOTS);
        return new ArrayList<>(merged.values());
    }

    private static List<EraSnapshot> getMergedHistorySnapshotsLocked() {
        if (CUSTOM_SNAPSHOTS.isEmpty() && DAILY_LIVE_SNAPSHOTS.isEmpty()) {
            return SNAPSHOTS;
        }
        TreeMap<String, EraSnapshot> merged = new TreeMap<>();
        for (EraSnapshot snap : SNAPSHOTS) {
            merged.put(snap.effectiveDate, snap);
        }
        merged.putAll(CUSTOM_SNAPSHOTS);
        merged.putAll(DAILY_LIVE_SNAPSHOTS);
        return new ArrayList<>(merged.values());
    }

    private static EraSnapshot findLatestBaseSnapshotLocked(String date) {
        EraSnapshot latest = null;
        for (EraSnapshot snap : getMergedBaseSnapshotsLocked()) {
            if (snap.effectiveDate.compareTo(date) <= 0) {
                latest = snap;
            }
        }
        return latest;
    }

    private static EraSnapshot findEffectiveSnapshotLocked(String date) {
        EraSnapshot live = DAILY_LIVE_SNAPSHOTS.get(date);
        if (live != null) {
            return live;
        }
        return findLatestBaseSnapshotLocked(date);
    }

    /**
     * Resolves empirically calibrated token rewards and benchmark Elo for {@code participantId}
     * (either an AI opponent ID or a player deck key {@code player_deck:...}) at {@code currentDate}
     * (resolved to its canonical Elo anchor date), or {@code null} if not active on that anchor.
     */
    public static RewardTriple resolve(String participantId, String currentDate) {
        if (participantId == null || participantId.isEmpty()) return null;
        String date = resolveEloAnchorDate(currentDate);
        EraSnapshot effective;
        synchronized (CUSTOM_SNAPSHOTS) {
            effective = findEffectiveSnapshotLocked(date);
        }
        return (effective != null && effective.ratings.containsKey(participantId))
                ? effective.computeFor(participantId)
                : null;
    }

    /**
     * Returns the complete unified leaderboard (all active AI opponents + any player decks that
     * dueled in {@code currentDate}'s Elo anchor epoch) sorted by Elo descending, with 1-based ranks.
     */
    public static List<RankedRating> getDailyLeaderboard(String currentDate) {
        String date = resolveEloAnchorDate(currentDate);
        EraSnapshot effective;
        Map<String, String> playerNamesCopy;
        synchronized (CUSTOM_SNAPSHOTS) {
            effective = findEffectiveSnapshotLocked(date);
            playerNamesCopy = new LinkedHashMap<>(PLAYER_DECK_DISPLAY_NAMES);
        }
        if (effective == null || effective.ratings.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, String> aiNames = new LinkedHashMap<>();
        for (cn.garymb.ygomobile.rpg.model.AiOpponent opp : AiDeckGenerator.getDemoOpponents()) {
            if (opp != null && opp.id != null) {
                aiNames.put(opp.id, opp.name);
            }
        }
        List<Map.Entry<String, Entry>> entries = new ArrayList<>(effective.ratings.entrySet());
        Collections.sort(entries, (a, b) -> {
            int cmp = Integer.compare(b.getValue().elo, a.getValue().elo);
            if (cmp != 0) return cmp;
            cmp = Double.compare(b.getValue().winRate, a.getValue().winRate);
            if (cmp != 0) return cmp;
            return a.getKey().compareTo(b.getKey());
        });
        int total = entries.size();
        List<RankedRating> out = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            String id = entries.get(i).getKey();
            RewardTriple rt = effective.computeFor(id);
            if (rt == null) continue;
            boolean isPlayer = RpgProfile.isPlayerDeckId(id);
            String name = isPlayer
                    ? playerNamesCopy.getOrDefault(id, id)
                    : aiNames.getOrDefault(id, id);
            out.add(new RankedRating(id, name, isPlayer, i + 1, total, rt));
        }
        return out;
    }

    /** Returns {@code [1-based rank, totalParticipants]} for {@code participantId} on {@code currentDate}, or null. */
    public static int[] getUnifiedRank(String participantId, String currentDate) {
        if (participantId == null || participantId.isEmpty()) return null;
        for (RankedRating rr : getDailyLeaderboard(currentDate)) {
            if (participantId.equals(rr.id)) {
                return new int[]{rr.rank, rr.totalCount};
            }
        }
        return null;
    }

    /** Returns all 45 built-in calibrated milestone dates in chronological order. */
    public static List<String> getCalibratedMilestoneDates() {
        List<String> dates = new ArrayList<>(SNAPSHOTS.size());
        for (EraSnapshot snap : SNAPSHOTS) {
            dates.add(snap.effectiveDate);
        }
        return dates;
    }

    /** Immutable snapshot of all active participants' empirical Elo / tier / win-rate on a date. */
    public static final class EloTimelineSnapshot {
        public final String date;
        /** Ordered descending by benchmark Elo. */
        public final Map<String, RewardTriple> ratings;

        public EloTimelineSnapshot(String date, Map<String, RewardTriple> ratings) {
            this.date = date;
            this.ratings = Collections.unmodifiableMap(ratings);
        }
    }

    /**
     * Returns chronological empirical Elo snapshots across all calibrated milestones (merged with
     * any user-recalibrated custom snapshots and exact-date player+AI live snapshots),
     * optionally bounded to {@code effectiveDate <= maxDateInclusive}.
     */
    public static List<EloTimelineSnapshot> getEloHistorySnapshots(String maxDateInclusive) {
        String cap = (maxDateInclusive != null && !maxDateInclusive.trim().isEmpty())
                ? maxDateInclusive.trim()
                : null;
        List<EraSnapshot> snapshots;
        synchronized (CUSTOM_SNAPSHOTS) {
            snapshots = new ArrayList<>(getMergedHistorySnapshotsLocked());
        }
        List<EloTimelineSnapshot> result = new ArrayList<>(snapshots.size());
        for (EraSnapshot snap : snapshots) {
            if (cap != null && snap.effectiveDate.compareTo(cap) > 0) {
                break;
            }
            List<Map.Entry<String, Entry>> entries = new ArrayList<>(snap.ratings.entrySet());
            Collections.sort(entries, (a, b) -> Integer.compare(b.getValue().elo, a.getValue().elo));
            Map<String, RewardTriple> ordered = new LinkedHashMap<>(entries.size());
            for (Map.Entry<String, Entry> entry : entries) {
                RewardTriple rt = snap.computeFor(entry.getKey());
                if (rt != null) {
                    ordered.put(entry.getKey(), rt);
                }
            }
            result.add(new EloTimelineSnapshot(snap.effectiveDate, ordered));
        }
        return result;
    }

    /** Returns up to {@code limit} participant IDs sorted by Elo descending in {@code snapshot}. */
    public static List<String> getTopOpponentIdsAt(EloTimelineSnapshot snapshot, int limit) {
        List<String> ids = new ArrayList<>();
        if (snapshot == null || limit <= 0) return ids;
        for (String oppId : snapshot.ratings.keySet()) {
            ids.add(oppId);
            if (ids.size() >= limit) break;
        }
        return ids;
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

    /** Gaussian spread (in Elo points) controlling how tightly the Elo-proximity channel clusters around player Elo. */
    public static final double MATCHMAKING_ELO_SIGMA = 150.0;
    /** Gaussian spread (in ordinal rank steps) controlling how tightly the rank-proximity channel clusters around player rank. */
    public static final double MATCHMAKING_RANK_SIGMA = 1.8;
    /** Mixture weight of the normalized Elo-proximity distribution. */
    public static final double MATCHMAKING_ELO_MIX_WEIGHT = 0.50;
    /** Mixture weight of the normalized Rank-proximity distribution. */
    public static final double MATCHMAKING_RANK_MIX_WEIGHT = 0.50;
    /** Small non-zero floor so even distant opponents retain a tiny upset-match probability. */
    public static final double MATCHMAKING_WEIGHT_FLOOR = 0.02;

    /**
     * Computes the unnormalized Elo-proximity kernel weight for an AI opponent at {@code opponentElo}
     * against a player deck at {@code playerElo}: strictly higher the closer the two Elos are.
     */
    public static double computeMatchmakingWeight(int playerElo, int opponentElo) {
        double diff = opponentElo - playerElo;
        double gaussian = Math.exp(-(diff * diff) / (2.0 * MATCHMAKING_ELO_SIGMA * MATCHMAKING_ELO_SIGMA));
        return gaussian + MATCHMAKING_WEIGHT_FLOOR;
    }

    /**
     * Computes the unnormalized Rank-proximity kernel weight for an AI opponent at ordinal distance
     * {@code rankDistance} from the player's virtual position in the sorted opponent pool.
     */
    public static double computeRankMatchmakingWeight(double rankDistance) {
        double d = Math.abs(rankDistance);
        double gaussian = Math.exp(-(d * d) / (2.0 * MATCHMAKING_RANK_SIGMA * MATCHMAKING_RANK_SIGMA));
        return gaussian + MATCHMAKING_WEIGHT_FLOOR;
    }

    /**
     * Computes the normalized matchmaking probability distribution over {@code opponentElos} using a
     * 50/50 additive mixture of two normalized Gaussian kernels:
     * <ul>
     *   <li><b>Elo-proximity channel</b> ({@code P_elo}): favors opponents close in rating (prevents
     *       over-matching a much weaker punching bag that happens to sit one rank below).</li>
     *   <li><b>Rank-proximity channel</b> ({@code P_rank}): uses tie-aware mid-ranks in descending Elo
     *       order and the player's continuous insertion position {@code countAbove - 0.5 + 0.5 * countEqual},
     *       guaranteeing that immediate rank neighbors (e.g. #1 when you are #2 across a 300+ Elo cliff)
     *       always keep a healthy challenge probability (~13%–18%).</li>
     * </ul>
     * The result is order-invariant with respect to {@code opponentElos} and sums to 1.0.
     */
    public static double[] computeMatchmakingProbabilitiesForElos(int[] opponentElos, int playerElo) {
        if (opponentElos == null || opponentElos.length == 0) {
            return new double[0];
        }
        int n = opponentElos.length;
        if (n == 1) {
            return new double[]{1.0};
        }

        // Sort indices by Elo descending (order-invariant tie-aware mid-ranks)
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> Integer.compare(opponentElos[b], opponentElos[a]));

        double[] midIdx = new double[n];
        int i = 0;
        while (i < n) {
            int j = i;
            int refElo = opponentElos[order[i]];
            while (j + 1 < n && opponentElos[order[j + 1]] == refElo) {
                j++;
            }
            double avgPos = (i + j) * 0.5;
            for (int k = i; k <= j; k++) {
                midIdx[order[k]] = avgPos;
            }
            i = j + 1;
        }

        int countAbove = 0;
        int countEqual = 0;
        for (int e : opponentElos) {
            if (e > playerElo) countAbove++;
            else if (e == playerElo) countEqual++;
        }
        double playerPos = countAbove - 0.5 + 0.5 * countEqual;

        double[] eloWeights = new double[n];
        double[] rankWeights = new double[n];
        double eloSum = 0.0;
        double rankSum = 0.0;
        for (int idx = 0; idx < n; idx++) {
            eloWeights[idx] = computeMatchmakingWeight(playerElo, opponentElos[idx]);
            rankWeights[idx] = computeRankMatchmakingWeight(midIdx[idx] - playerPos);
            eloSum += eloWeights[idx];
            rankSum += rankWeights[idx];
        }

        double[] probs = new double[n];
        double total = 0.0;
        for (int idx = 0; idx < n; idx++) {
            double pElo = eloSum > 0.0 ? (eloWeights[idx] / eloSum) : (1.0 / n);
            double pRank = rankSum > 0.0 ? (rankWeights[idx] / rankSum) : (1.0 / n);
            probs[idx] = MATCHMAKING_ELO_MIX_WEIGHT * pElo + MATCHMAKING_RANK_MIX_WEIGHT * pRank;
            total += probs[idx];
        }
        if (total > 0.0) {
            for (int idx = 0; idx < n; idx++) {
                probs[idx] /= total;
            }
        }
        return probs;
    }

    /**
     * Computes normalized hybrid (Elo-proximity + Rank-proximity) matchmaking probabilities
     * aligned 1-to-1 with {@code candidates} on {@code currentDate}.
     */
    public static double[] computeMatchmakingProbabilities(
            List<cn.garymb.ygomobile.rpg.model.AiOpponent> candidates,
            int playerElo,
            String currentDate) {
        if (candidates == null || candidates.isEmpty()) {
            return new double[0];
        }
        int n = candidates.size();
        int[] elos = new int[n];
        for (int i = 0; i < n; i++) {
            cn.garymb.ygomobile.rpg.model.AiOpponent opp = candidates.get(i);
            RewardTriple cal = opp != null ? resolve(opp.id, currentDate) : null;
            elos[i] = cal != null ? cal.benchmarkElo : 1500;
        }
        return computeMatchmakingProbabilitiesForElos(elos, playerElo);
    }

    /**
     * Picks one AI opponent from {@code candidates} at random using the hybrid Elo-proximity +
     * Rank-proximity mixture distribution on {@code currentDate}.
     */
    public static cn.garymb.ygomobile.rpg.model.AiOpponent pickRandomMatchedOpponent(
            List<cn.garymb.ygomobile.rpg.model.AiOpponent> candidates,
            int playerElo,
            String currentDate,
            java.util.Random rng) {
        if (candidates == null || candidates.isEmpty()) return null;
        if (candidates.size() == 1) return candidates.get(0);
        java.util.Random random = rng != null ? rng : new java.util.Random();
        double[] probs = computeMatchmakingProbabilities(candidates, playerElo, currentDate);
        double roll = random.nextDouble();
        double acc = 0.0;
        for (int i = 0; i < candidates.size(); i++) {
            acc += probs[i];
            if (roll <= acc) {
                return candidates.get(i);
            }
        }
        return candidates.get(candidates.size() - 1);
    }

    /** Represents one AI-vs-AI pairing in a concurrent random-duel league round. */
    public static class AiPairing {
        public final cn.garymb.ygomobile.rpg.model.AiOpponent sideA;
        public final cn.garymb.ygomobile.rpg.model.AiOpponent sideB;
        public final boolean isBonusMatch;

        public AiPairing(cn.garymb.ygomobile.rpg.model.AiOpponent sideA,
                         cn.garymb.ygomobile.rpg.model.AiOpponent sideB,
                         boolean isBonusMatch) {
            this.sideA = sideA;
            this.sideB = sideB;
            this.isBonusMatch = isBonusMatch;
        }
    }

    /**
     * Pairs all active AI opponents who did not face the player in this round into 1v1 non-player
     * matches using the exact same hybrid Elo+Rank random matchmaking distribution
     * ({@link #pickRandomMatchedOpponent}). When an odd number of AIs remain, the final AI is
     * paired with a random non-player AI opponent from the full active pool ({@code isBonusMatch=true})
     * so every active AI participates in the round.
     */
    public static List<AiPairing> pairRandomAiConcurrentRound(
            List<cn.garymb.ygomobile.rpg.model.AiOpponent> activeOpponents,
            String playerOpponentId,
            String currentDate,
            java.util.Random rng) {
        List<AiPairing> pairings = new ArrayList<>();
        if (activeOpponents == null || activeOpponents.size() < 2) {
            return pairings;
        }
        java.util.Random random = rng != null ? rng : new java.util.Random();
        List<cn.garymb.ygomobile.rpg.model.AiOpponent> allValid = new ArrayList<>();
        List<cn.garymb.ygomobile.rpg.model.AiOpponent> pool = new ArrayList<>();
        for (cn.garymb.ygomobile.rpg.model.AiOpponent opp : activeOpponents) {
            if (opp == null || opp.id == null || opp.id.isEmpty()) continue;
            allValid.add(opp);
            if (playerOpponentId == null || !playerOpponentId.equals(opp.id)) {
                pool.add(opp);
            }
        }
        if (allValid.size() < 2) {
            return pairings;
        }
        Collections.shuffle(pool, random);

        while (pool.size() >= 2) {
            cn.garymb.ygomobile.rpg.model.AiOpponent a = pool.remove(0);
            RewardTriple calA = resolve(a.id, currentDate);
            int eloA = calA != null ? calA.benchmarkElo : 1500;
            cn.garymb.ygomobile.rpg.model.AiOpponent b = pickRandomMatchedOpponent(pool, eloA, currentDate, random);
            if (b == null) {
                b = pool.remove(0);
            } else {
                pool.remove(b);
            }
            RewardTriple calB = resolve(b.id, currentDate);
            int eloB = calB != null ? calB.benchmarkElo : 1500;
            if (eloB > eloA) {
                pairings.add(new AiPairing(b, a, false));
            } else {
                pairings.add(new AiPairing(a, b, false));
            }
        }

        if (pool.size() == 1) {
            cn.garymb.ygomobile.rpg.model.AiOpponent leftover = pool.remove(0);
            List<cn.garymb.ygomobile.rpg.model.AiOpponent> others = new ArrayList<>();
            for (cn.garymb.ygomobile.rpg.model.AiOpponent opp : allValid) {
                if (!opp.id.equals(leftover.id)) {
                    others.add(opp);
                }
            }
            if (!others.isEmpty()) {
                RewardTriple calL = resolve(leftover.id, currentDate);
                int eloL = calL != null ? calL.benchmarkElo : 1500;
                cn.garymb.ygomobile.rpg.model.AiOpponent partner =
                        pickRandomMatchedOpponent(others, eloL, currentDate, random);
                if (partner != null) {
                    RewardTriple calP = resolve(partner.id, currentDate);
                    int eloP = calP != null ? calP.benchmarkElo : 1500;
                    if (eloP > eloL) {
                        pairings.add(new AiPairing(partner, leftover, true));
                    } else {
                        pairings.add(new AiPairing(leftover, partner, true));
                    }
                }
            }
        }

        Collections.sort(pairings, (p1, p2) -> {
            RewardTriple a1 = resolve(p1.sideA.id, currentDate);
            RewardTriple b1 = resolve(p1.sideB.id, currentDate);
            RewardTriple a2 = resolve(p2.sideA.id, currentDate);
            RewardTriple b2 = resolve(p2.sideB.id, currentDate);
            int max1 = Math.max(a1 != null ? a1.benchmarkElo : 1500, b1 != null ? b1.benchmarkElo : 1500);
            int max2 = Math.max(a2 != null ? a2.benchmarkElo : 1500, b2 != null ? b2.benchmarkElo : 1500);
            return Integer.compare(max2, max1);
        });
        return pairings;
    }

    private static int roundTo5(double value) {
        return (int) (Math.round(value / 5.0) * 5L);
    }
}
