package cn.garymb.ygomobile.rpg.model;

/**
 * Single OCG card entry inside an OCG booster set.
 */
public class RpgCard {
    /** 8-digit Konami passcode matching YGOMobile cards.cdb id. */
    public int id;
    public String setCode;
    public String rarity;
    /** Copy count granted per purchase for fixed products (e.g., EX Starter Box). */
    public int quantity = 1;
    public String nameCn;
    public String nameJp;
    public String nameEn;
    public String frameType;
    public String cardType;
    public String typesCn;
    public String attribute;
    public String race;
    public int level;
    public int atk;
    public int def;
    public String descCn;

    public Rarity getRarityEnum() {
        return Rarity.fromCode(rarity);
    }

    public boolean isExtraDeckCard() {
        if (frameType == null) return false;
        String ft = frameType.toLowerCase();
        return ft.contains("fusion") || ft.contains("synchro")
                || ft.contains("xyz") || ft.contains("link");
    }

    public boolean isMonster() {
        if (frameType == null) return false;
        String ft = frameType.toLowerCase();
        return !ft.equals("spell") && !ft.equals("trap");
    }

    public String getDisplayName() {
        return (nameCn != null && !nameCn.isEmpty()) ? nameCn : nameEn;
    }

    /** Returns official Chinese OCG attribute label (e.g. DARK -> 暗, LIGHT -> 光). */
    public String getAttributeCn() {
        if (attribute == null || attribute.trim().isEmpty()) return "";
        switch (attribute.trim().toUpperCase(java.util.Locale.US)) {
            case "DARK": return "暗";
            case "LIGHT": return "光";
            case "EARTH": return "地";
            case "WATER": return "水";
            case "FIRE": return "炎";
            case "WIND": return "风";
            case "DIVINE": return "神";
            default: return attribute;
        }
    }

    /** Returns official Chinese OCG monster race label (e.g. Fiend -> 恶魔族, Spellcaster -> 魔法师族). */
    public String getRaceCn() {
        if (race == null || race.trim().isEmpty()) return "";
        switch (race.trim().toLowerCase(java.util.Locale.US)) {
            case "aqua": return "水族";
            case "beast": return "兽族";
            case "beast-warrior": return "兽战士族";
            case "creator god":
            case "creator-god": return "创造神族";
            case "cyberse": return "电子界族";
            case "dinosaur": return "恐龙族";
            case "divine-beast": return "幻神兽族";
            case "dragon": return "龙族";
            case "fairy": return "天使族";
            case "fiend": return "恶魔族";
            case "fish": return "鱼族";
            case "illusion": return "幻想魔族";
            case "insect": return "昆虫族";
            case "machine": return "机械族";
            case "plant": return "植物族";
            case "psychic": return "念动力族";
            case "pyro": return "炎族";
            case "reptile": return "爬虫类族";
            case "rock": return "岩石族";
            case "sea serpent": return "海龙族";
            case "spellcaster": return "魔法师族";
            case "thunder": return "雷族";
            case "warrior": return "战士族";
            case "winged beast": return "鸟兽族";
            case "wyrm": return "幻龙族";
            case "zombie": return "不死族";
            default: return race;
        }
    }

    /** Returns Chinese Spell/Trap/Monster type label, falling back cleanly if typesCn is missing. */
    public String getDisplayTypeCn() {
        if (typesCn != null && !typesCn.trim().isEmpty()) {
            return typesCn.trim();
        }
        if (frameType != null) {
            String ft = frameType.trim().toLowerCase(java.util.Locale.US);
            if ("spell".equals(ft)) return "魔法卡";
            if ("trap".equals(ft)) return "陷阱卡";
            if ("fusion".equals(ft)) return "融合怪兽";
            if ("ritual".equals(ft)) return "仪式怪兽";
            if ("effect".equals(ft)) return "效果怪兽";
            if ("normal".equals(ft)) return "通常怪兽";
        }
        return (cardType != null && !cardType.isEmpty()) ? cardType : "魔法/陷阱";
    }

    public static String formatStatValue(int value) {
        return value < 0 ? "?" : String.valueOf(value);
    }

    /** Formats monster level/attribute/race/ATK/DEF concisely in Chinese, e.g. "4星 暗/恶魔族  攻 920 / 守 1930". */
    public String formatMonsterStatsCn() {
        String attr = getAttributeCn();
        String rc = getRaceCn();
        String attrRace;
        if (!attr.isEmpty() && !rc.isEmpty()) {
            attrRace = attr + "/" + rc;
        } else {
            attrRace = !attr.isEmpty() ? attr : rc;
        }
        return String.format(java.util.Locale.US, "%d星 %s  攻 %s / 守 %s",
                level, attrRace, formatStatValue(atk), formatStatValue(def));
    }
}
