package cn.garymb.ygomobile.rpg.ai;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Curated 1999 OCG card role & tactical value tables used by the pure-Java RPG AI.
 * Keeps card-specific knowledge declarative so future 2000+ era expansions can extend it cleanly.
 */
public final class RpgAiCardKnowledge {
    private RpgAiCardKnowledge() {}

    // ===== Draw / Search / Combo Enablers =====
    public static final int POT_OF_GREED = 55144522;           // 强欲之壶
    public static final int GRACEFUL_CHARITY = 79571449;       // 天使的施舍
    public static final int FUSION_SAGE = 26902560;            // 融合贤者
    public static final int LAST_WILL = 85602018;              // 遗言状
    public static final int POLYMERIZATION = 24094653;         // 融合
    public static final int MONSTER_REBORN = 83764718;         // 死者苏生
    public static final int SWORDS_OF_REVEALING_LIGHT = 72302403; // 光之护封剑
    public static final int CONFISCATION = 17375316;           // 押收 (MR 2000-04-20)
    public static final int DELINQUENT_DUO = 44763025;         // 恶作剧的双子恶魔 (MR)
    public static final int FORCEFUL_SENTRY = 42829885;        // 强引的番兵 (MR)
    public static final int SNATCH_STEAL = 45986603;           // 强夺 (MR)
    public static final int PAINFUL_CHOICE = 74191942;         // 苦涩的选择 (MR)
    public static final int UPSTART_GOBLIN = 70368879;         // 成金哥布林 (MR)
    public static final int PREMATURE_BURIAL = 70828912;       // 过早的埋葬 (CA 2000-09-28)
    public static final int THE_SHALLOW_GRAVE = 43434803;      // 过浅的墓穴 (CA)
    public static final int CARD_DESTRUCTION = 72892473;       // 手札抹杀 (EX-R 2000-11-23)
    public static final int SOUL_EXCHANGE = 68005187;          // 灵魂交错 (EX-R)
    public static final int DARK_MAGIC_CURTAIN = 99789342;     // 黑魔术的幕帘 (PP4 2000-12-23)
    public static final int THOUSAND_KNIVES = 63391643;        // 千把刀 (PP4)
    public static final int MYSTIC_BOX = 25774450;             // 死之魔术箱 (PP4)
    public static final int RIRYOKU = 34016756;                // 原力 (DM4 2000-12-07)

    // ===== Removal & Board Control Spells =====
    public static final int HARPIES_FEATHER_DUSTER = 18144506; // 鹰身女妖的羽毛扫
    public static final int HEAVY_STORM = 19613556;            // 大风暴 (Booster 7)
    public static final int GIANT_TRUNADE = 42703248;          // 飓风 (MR)
    public static final int MYSTICAL_SPACE_TYPHOON = 5318639;  // 旋风 (MR)
    public static final int NOBLEMAN_OF_CROSSOUT = 71044499;   // 抹杀之使徒 (CA)
    public static final int NOBLEMAN_OF_EXTERMINATION = 17449108; // 扑灭之使徒 (CA)
    public static final int RUSH_RECKLESSLY = 70046172;        // 突进 (MR)
    public static final int LIMITER_REMOVAL = 23171610;        // 限制解除 (TB 2000-12-14)
    public static final int COLD_WAVE = 60682203;              // 大寒波 (TB)
    public static final int MESSENGER_OF_PEACE = 44656491;     // 和平使者 (PS 2000-07-13)
    public static final int GRAVEKEEPERS_SERVANT = 16762927;   // 守墓的使魔 (MR-31)
    public static final int NIGHTMARES_STEELCAGE = 58775978;   // 噩梦之铁槛 (VB3 2000-12-21)
    public static final int INSECT_BARRIER = 23615409;         // 昆虫障壁 (TB)
    public static final int RAIGEKI = 12580477;                // 雷击
    public static final int DARK_HOLE = 53129443;              // 黑洞
    public static final int CHANGE_OF_HEART = 4031928;         // 心变
    public static final int FISSURE = 66788016;                // 地割
    public static final int TRIBUTE_TO_THE_DOOMED = 79759861;  // 对死者的供奉
    public static final int STOP_DEFENSE = 63102017;           // 『守备』封禁

    // ===== Burn & LP Spells =====
    public static final int TREMENDOUS_FIRE = 46918794;        // 火炎地狱 (B7: 1000 opp / 500 self)
    public static final int OOKAZI = 19523799;                 // 昼夜的大火灾 (800)
    public static final int FINAL_FLAME = 73134081;            // 火刑 (600)
    public static final int HINOTAMA = 46130346;               // 火球 (500)
    public static final int RAIMEI = 56260110;                 // 雷鸣 (300)
    public static final int SPARKS = 76103675;                 // 火星 (200)
    public static final int BLUE_MEDICINE = 20871001;          // 蓝色药剂 (+400)
    public static final int RED_MEDICINE = 38199696;           // 红色药剂 (+500)
    public static final int GOBLINS_SECRET_REMEDY = 11868825;  // 哥布林的秘药 (+600)
    public static final int SOUL_OF_THE_PURE = 47852924;       // 天使的鲜血 (+800)
    public static final int DIAN_KETO = 84257639;              // 治疗之神 迪安·凯特 (+1000)

    // ===== Utility / Backrow / Combo Spells =====
    public static final int DE_SPELL = 19159413;               // 魔法除去 (Vol.2)
    public static final int REMOVE_TRAP = 51482758;            // 陷阱拆除 (Starter Box)
    public static final int FLUTE_OF_SUMMONING_DRAGON = 43973174; // 呼龙笛 (EX)

    // ===== Equip Spells =====
    public static final int AXE_OF_DESPAIR = 40619825;         // 恶魔之斧 (MR, +1000)
    public static final int MALEVOLENT_NUZZLER = 99597615;     // 恶魔之吻 (MR, +700)
    public static final int MEGAMORPH = 22046459;              // 巨大化 (PS, 2x if lower LP)
    public static final int SWORD_OF_DRAGONS_SOUL = 61405855;  // 龙魂之剑 (DM4, Warrior +700)
    public static final int SWORD_OF_DARK_DESTRUCTION = 37120512; // 暗之破神剑 (DARK +400/-200)
    public static final int ELFS_LIGHT = 39897277;             // 精灵之光 (LIGHT +400/-200)
    public static final int INVIGORATION = 98374133;           // 觉醒 (EARTH +400/-200)
    public static final int BURNING_SPEAR = 18937875;          // 灼热之枪 (FIRE +400/-200)
    public static final int STEEL_SHELL = 2370081;             // 钢甲壳 (WATER +400/-200)
    public static final int GUST_FAN = 55321970;               // 突风之扇 (WIND +400/-200)
    public static final int LEGENDARY_SWORD = 61854111;        // 传说之剑 (Warrior +300/+300)
    public static final int BEAST_FANGS = 46009906;            // 猛兽之齿 (Beast +300/+300)
    public static final int BOOK_OF_SECRET_ARTS = 91595718;    // 秘术之书 (Spellcaster +300/+300)
    public static final int DARK_ENERGY = 4614116;             // 暗能量 (Fiend +300/+300)
    public static final int VIOLET_CRYSTAL = 15052462;         // 紫水晶 (Zombie +300/+300)
    public static final int LASER_CANNON_ARMOR = 77007920;     // 激光炮机甲 (Insect +300/+300)
    public static final int VILE_GERMS = 39774685;             // 魔菌 (Plant +300/+300)
    public static final int POWER_OF_KAISHIN = 77027445;       // 波塞冬之力 (Aqua +300/+300)
    public static final int MACHINE_CONVERSION_FACTORY = 25769732; // 机械改造工厂 (Machine +300/+300)
    public static final int RAISE_BODY_HEAT = 51267887;        // 体温上升 (Dinosaur +300/+300)
    public static final int DRAGON_TREASURE = 1435851;         // 龙之秘宝 (Dragon +300/+300)
    public static final int SILVER_BOW_AND_ARROW = 1557499;    // 银之弓矢 (Fairy +300/+300)
    public static final int ELECTRO_WHIP = 37820550;           // 电击鞭 (Thunder +300/+300)
    public static final int MYSTICAL_MOON = 36607978;          // 魔性之月 (Beast-Warrior +300/+300)
    public static final int FOLLOW_WIND = 98252586;            // 随风翼 (Winged Beast +300/+300)
    public static final int SALAMANDRA = 32268901;             // 飞龙炎 (FIRE +700)
    public static final int INSECT_ARMOR_WITH_LASER_CANNON = 3492538; // 附火器的机甲铠 (Insect +700)
    public static final int BLACK_PENDANT = 65169794;          // 黑项坠 (+500)
    public static final int CYBER_SHIELD = 63224564;           // 电子护盾 (Harpie Lady +500)
    public static final int SEVEN_COMPLETED = 86198326;        // 7卡片 (Machine +700)
    public static final int HORN_OF_THE_UNICORN = 64047146;    // 独角兽之角 (+700)

    // ===== Canon Duel Signature Spells =====
    public static final int BRAIN_CONTROL = 87910978;          // 洗脑
    public static final int TOON_WORLD = 15259703;             // 卡通世界
    public static final int ELEGANT_EGOTIST = 90219263;        // 万华镜-华丽的分身-
    public static final int MULTIPLY = 40703222;               // 增殖
    public static final int SHIELD_AND_SWORD = 52097679;       // 右持盾左持剑
    public static final int MAKIU = 27827272;                  // 魔雾雨
    public static final int BURNING_LAND = 24294108;           // 燃烧的大地
    public static final int SPELL_SHATTERING_ARROW = 93260132; // 魔法效果之矢
    public static final int DE_FUSION = 95286165;              // 融合解除
    public static final int MONSTER_RECOVERY = 93108433;       // 怪兽回收
    public static final int MAGICAL_LABYRINTH = 64389297;      // 迷宫变化
    public static final int BLACK_LUSTER_RITUAL = 55761792;    // 混沌的仪式
    public static final int BLACK_MAGIC_RITUAL = 76792184;     // 混沌-黑魔术的仪式
    public static final int BLACK_ILLUSION_RITUAL = 41426869;  // 幻想的仪式
    public static final int FORTRESS_WHALES_OATH = 77454922;   // 要塞鲸的誓言
    public static final int MESMERIC_CONTROL = 48642904;       // 催眠术

    // ===== Classic 1999 Field Spells =====
    public static final int UMI = 22702055;                    // 海 (Fish/Sea Serpent/Thunder/Aqua +200, Machine/Pyro -200)
    public static final int FOREST = 87430998;                 // 森 (Insect/Beast/Plant/Beast-Warrior +200)
    public static final int MOUNTAIN = 50913601;               // 山 (Dragon/Winged Beast/Thunder +200)
    public static final int YAMI = 59197169;                   // 暗 (Fiend/Spellcaster +200, Fairy -200)
    public static final int WASTELAND = 23424603;              // 荒野 (Dinosaur/Zombie/Rock +200)
    public static final int SOGEN = 86318356;                  // 草原 (Warrior/Beast-Warrior +200)

    // ===== Traps =====
    public static final int TRAP_HOLE = 4206964;               // 落穴
    public static final int ACID_TRAP_HOLE = 41356845;         // 蓄积硫酸的落穴
    public static final int CRUSH_CARD_VIRUS = 57728570;       // 死之卡组破坏病毒
    public static final int KUNAI_WITH_CHAIN = 37390589;       // 附锁链的回力镖 (DM2 1999-07-08)
    public static final int CASTLE_WALLS = 44209392;           // 城壁 (Booster 3)
    public static final int JUST_DESSERTS = 24068492;          // 自业自得 (Booster 5)
    public static final int HORN_OF_HEAVEN = 98069388;         // 升天之角笛 (Vol.6)
    public static final int SOLEMN_JUDGMENT = 41420027;        // 神之宣告
    public static final int SEVEN_TOOLS = 3819470;             // 盗贼的七道具
    public static final int WABOKU = 12607053;                 // 和睦的使者
    public static final int METALMORPH = 68540058;             // 金属化·魔法反射装甲
    public static final int ROYAL_DECREE = 51452091;           // 王宫的通告
    public static final int TWO_PRONGED_ATTACK = 83887306;     // 夹击
    public static final int MIRROR_FORCE = 44095762;           // 神圣防护罩 -反射镜力-
    public static final int MAGIC_JAMMER = 77414722;           // 魔法干扰阵
    public static final int REINFORCEMENTS = 17814387;         // 援军
    public static final int MIRROR_WALL = 22359980;            // 银幕的镜壁
    public static final int CALL_OF_THE_HAUNTED = 97077563;    // 活死人的呼声
    public static final int NEGATE_ATTACK = 14315573;          // 攻击无力化
    public static final int SHADOW_SPELL = 29267084;           // 暗之咒缚
    public static final int SPELLBINDING_CIRCLE = 18807108;    // 六芒星的咒缚
    public static final int GRAVEROBBER = 61705417;            // 盗墓者
    public static final int MAGICAL_HATS = 81210420;           // 魔术礼帽
    public static final int TORNADO_WALL = 18605135;           // 龙卷海流壁
    public static final int SHADOW_OF_EYES = 58621589;         // 诱惑之影
    public static final int GIFT_OF_THE_MYSTICAL_ELF = 98299011; // 圣精灵的祝福
    public static final int IMPERIAL_ORDER = 61740673;         // 王宫的敕命 (CA)
    public static final int RING_OF_DESTRUCTION = 83555666;    // 破坏轮 (DM4)
    public static final int MAGIC_CYLINDER = 62279055;         // 魔法筒 (PP4)
    public static final int WIDESPREAD_RUIN = 77754944;        // 万能地雷 阔剑式 (DM3)
    public static final int CEASEFIRE = 36468556;              // 停战协定 (CA)
    public static final int BACKUP_SOLDIER = 36280194;         // 补充要员 (CA)
    public static final int GRAVITY_BIND = 85742772;           // 超重力网 (TB)
    public static final int DUST_TORNADO = 60082869;           // 沙尘大龙卷 (CA)
    public static final int WINDSTORM_OF_ETAQUA = 59744639;    // 伊塔库亚的暴风 (DM4)
    public static final int ANTI_SPELL_FRAGRANCE = 58921041;   // 魔封的芳香 (DM4)
    public static final int TIME_MACHINE = 80987696;           // 时间机械 (DM3 Guide2)
    public static final int MAGICAL_ARM_SHIELD = 96008713;     // 魔术臂盾 (DM4)
    public static final int TIME_SEAL = 35316708;              // 刻之封印 (PS)

    // ===== Key Monsters =====
    public static final int EXODIA_HEAD = 33396948;            // 被封印的艾克佐迪亚
    public static final int EXODIA_RIGHT_ARM = 70903634;       // 被封印者的右腕
    public static final int EXODIA_LEFT_ARM = 7902349;         // 被封印者的左腕
    public static final int EXODIA_RIGHT_LEG = 8124921;        // 被封印者的右足
    public static final int EXODIA_LEFT_LEG = 44519536;        // 被封印者的左足

    public static final int SANGAN = 26202165;                 // 三眼怪
    public static final int WITCH_OF_BLACK_FOREST = 78010363;  // 黑森林的魔女
    public static final int MAGICIAN_OF_FAITH = 31560081;      // 圣魔术师
    public static final int MASK_OF_DARKNESS = 28933734;       // 暗之假面
    public static final int MAN_EATER_BUG = 54652250;          // 食人虫
    public static final int HANE_HANE = 7089711;               // 哈尼哈尼
    public static final int PENGUIN_SOLDIER = 93920745;        // 企鹅士兵
    public static final int SKELENGEL = 60694662;              // 骸骨天使
    public static final int ARMED_NINJA = 9076207;             // 青衣忍者
    public static final int REAPER_OF_THE_CARDS = 33066139;    // 猎卡死神 (Vol.3)
    public static final int TRAP_MASTER = 46461247;            // 陷阱大师 (Booster 5)
    public static final int MORPHING_JAR = 33508719;           // 变形壶
    public static final int CYBER_JAR = 34124316;              // 电子壶 (PS)
    public static final int MORPHING_JAR_2 = 79106360;         // 混沌壶 (CA)
    public static final int NEEDLE_WORM = 81843628;            // 针虫
    public static final int SPEAR_CRETIN = 58551308;           // 暗黑使魔 (PS-36)
    public static final int WALL_OF_ILLUSION = 13945283;       // 幻影壁
    public static final int DD_WARRIOR = 37043180;             // 异次元战士 (Booster 7)
    public static final int LORD_OF_D = 17985575;              // 龙之支配者 (EX)
    public static final int CANNON_SOLDIER = 11384280;         // 加农炮兵
    public static final int CATAPULT_TURTLE = 95727991;        // 弹射龟
    public static final int CYBER_STEIN = 69015963;            // 恶魔科学怪人
    public static final int TIME_WIZARD = 71625222;            // 时间魔术师
    public static final int BARREL_DRAGON = 81480460;          // 左轮手枪龙
    public static final int RELINQUISHED = 64631466;           // 纳祭之魔
    public static final int THOUSAND_EYES_RESTRICT = 63519819; // 千眼纳祭神
    public static final int MONSTER_EYE = 84133008;            // 眼球怪
    public static final int WICKED_WORM_BEAST = 6285791;       // 邪恶蠕虫兽
    public static final int KURIBOH = 40640057;                // 栗子球
    public static final int PANTHER_WARRIOR = 42035044;        // 漆黑之豹战士
    public static final int HANNIBAL_NECROMANCER = 5640330;    // 汉尼拔死灵师
    public static final int LABYRINTH_WALL = 67284908;         // 迷宫壁
    public static final int WALL_SHADOW = 63162310;            // 墙壁之影
    public static final int MILLENNIUM_SHIELD = 32012841;      // 千年盾
    public static final int HARPIE_LADY = 76812113;            // 鹰身女郎
    public static final int HARPIE_LADY_SISTERS = 12206212;    // 鹰身女郎三姐妹
    public static final int JINZO = 77585513;                  // 人造人-念力震慑者 (CA)
    public static final int SINISTER_SERPENT = 8131171;        // 杀人蛇 (DM3)
    public static final int GOBLIN_ATTACK_FORCE = 78658564;    // 哥布林突击部队 (TB)
    public static final int VORSE_RAIDER = 14898066;           // 血腥魔兽人 (DM4)
    public static final int MAHA_VAILO = 93013676;             // 魔导战士 马哈·瓦伊洛 (MR)
    public static final int THUNDER_DRAGON = 31786629;         // 雷龙 (Vol.7)
    public static final int SONIC_BIRD = 57617178;             // 音速鸟 (MR)
    public static final int SENJU_THOUSAND_HANDS = 23401839;   // 千手神 (MR)
    public static final int MYSTIC_TOMATO = 83011277;          // 杀手番茄 (PS)
    public static final int GIANT_RAT = 97017120;              // 巨大老鼠 (PS)
    public static final int SHINING_ANGEL = 95956346;          // 闪光天使 (PS)
    public static final int MOTHER_GRIZZLY = 57839750;         // 母灰熊 (PS)
    public static final int UFO_TURTLE = 60806437;             // UFO龟 (PS)
    public static final int FLYING_KAMAKIRI = 84834865;        // 飞螳螂 (PS)
    public static final int GEARFRIED_IRON_KNIGHT = 423705;    // 铁骑士 基亚·弗里德 (TB)
    public static final int DARK_MAGICIAN_GIRL = 38033121;     // 黑魔术少女 (DM3 Tourney)
    public static final int BUSTER_BLADER = 78193831;          // 破坏剑士 (CA)
    public static final int FIEND_MEGACYBER = 66362965;        // 魔导电子巨人 (TB)
    public static final int LEGENDARY_FISHERMAN = 3643300;     // 传说之渔人 (TB)
    public static final int INSECT_QUEEN = 91512835;           // 昆虫女王 (DM3)
    public static final int PARASITE_PARACIDE = 27911549;      // 寄生虫 帕拉赛德 (CA)
    public static final int WHITE_MAGICAL_HAT = 15150365;      // 白魔导士 绒儿 (PS)
    public static final int DARK_ELF = 21417692;               // 暗精灵 (Vol.6, 2000/800, 攻击需付1000LP)

    public static final int BLUE_EYES_ULTIMATE = 23995346;     // 青眼究极龙
    public static final int METEOR_BLACK_DRAGON = 90660762;    // 陨石黑龙
    public static final int BLACK_SKULL_DRAGON = 11901678;     // 暗黑魔龙
    public static final int TWIN_HEADED_THUNDER_DRAGON = 54752875; // 双头雷龙
    public static final int BLUE_EYES = 89631139;              // 青眼白龙
    public static final int SUMMONED_SKULL = 70781052;         // 恶魔召唤
    public static final int DARK_MAGICIAN = 46986414;          // 黑魔术师
    public static final int GODDESS_THIRD_EYE = 53493204;      // 心眼之女神
    public static final int BEASTKING_SWAMPS = 99426834;       // 沼地的魔兽王
    public static final int VERSAGO = 50259460;                // 破坏神 瓦沙克

    public static final Set<Integer> EXODIA_PIECES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            EXODIA_HEAD, EXODIA_RIGHT_ARM, EXODIA_LEFT_ARM, EXODIA_RIGHT_LEG, EXODIA_LEFT_LEG
    )));

    public static final Set<Integer> RITUAL_SPELLS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            BLACK_LUSTER_RITUAL, BLACK_MAGIC_RITUAL, BLACK_ILLUSION_RITUAL, FORTRESS_WHALES_OATH
    )));

    public static final Set<Integer> FLIP_MONSTERS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            MAGICIAN_OF_FAITH, MASK_OF_DARKNESS, MAN_EATER_BUG, HANE_HANE, PENGUIN_SOLDIER,
            SKELENGEL, ARMED_NINJA, REAPER_OF_THE_CARDS, TRAP_MASTER, MORPHING_JAR,
            CYBER_JAR, MORPHING_JAR_2, NEEDLE_WORM, SPEAR_CRETIN, PARASITE_PARACIDE
    )));

    public static final Set<Integer> SEARCHER_MONSTERS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            SANGAN, WITCH_OF_BLACK_FOREST, MYSTIC_TOMATO, GIANT_RAT, SHINING_ANGEL,
            MOTHER_GRIZZLY, UFO_TURTLE, FLYING_KAMAKIRI
    )));

    public static final Set<Integer> FUSION_SUBS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            GODDESS_THIRD_EYE, BEASTKING_SWAMPS, VERSAGO
    )));

    public static final Set<Integer> EQUIP_SPELLS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            AXE_OF_DESPAIR, MALEVOLENT_NUZZLER, MEGAMORPH, SWORD_OF_DRAGONS_SOUL,
            SWORD_OF_DARK_DESTRUCTION, ELFS_LIGHT, INVIGORATION, BURNING_SPEAR, STEEL_SHELL, GUST_FAN,
            LEGENDARY_SWORD, BEAST_FANGS, BOOK_OF_SECRET_ARTS, DARK_ENERGY, VIOLET_CRYSTAL,
            LASER_CANNON_ARMOR, VILE_GERMS, POWER_OF_KAISHIN, MACHINE_CONVERSION_FACTORY,
            RAISE_BODY_HEAT, DRAGON_TREASURE, SILVER_BOW_AND_ARROW, ELECTRO_WHIP, MYSTICAL_MOON,
            FOLLOW_WIND, SALAMANDRA, INSECT_ARMOR_WITH_LASER_CANNON, BLACK_PENDANT,
            CYBER_SHIELD, SEVEN_COMPLETED, HORN_OF_THE_UNICORN
    )));

    public static final Set<Integer> HIGH_THREAT_SPELLS_TO_NEGATE = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            RAIGEKI, DARK_HOLE, HARPIES_FEATHER_DUSTER, HEAVY_STORM, GIANT_TRUNADE, MONSTER_REBORN,
            PREMATURE_BURIAL, SNATCH_STEAL, CONFISCATION, DELINQUENT_DUO, FORCEFUL_SENTRY, PAINFUL_CHOICE,
            CARD_DESTRUCTION, NOBLEMAN_OF_CROSSOUT, LIMITER_REMOVAL, DARK_MAGIC_CURTAIN, THOUSAND_KNIVES,
            CHANGE_OF_HEART, BRAIN_CONTROL, POT_OF_GREED, GRACEFUL_CHARITY, LAST_WILL, POLYMERIZATION,
            TRIBUTE_TO_THE_DOOMED, SWORDS_OF_REVEALING_LIGHT, CRUSH_CARD_VIRUS, MIRROR_FORCE,
            MIRROR_WALL, CALL_OF_THE_HAUNTED, TOON_WORLD, SOLEMN_JUDGMENT, TRAP_HOLE, ROYAL_DECREE,
            IMPERIAL_ORDER, RING_OF_DESTRUCTION, MAGIC_CYLINDER, WIDESPREAD_RUIN, CEASEFIRE
    )));

    private static final Map<Integer, Integer> BURN_DAMAGE = new HashMap<>();
    private static final Map<Integer, Integer> SPELL_RECOVERY_PRIORITY = new HashMap<>();
    private static final Map<Integer, Integer> TRAP_RECOVERY_PRIORITY = new HashMap<>();

    static {
        BURN_DAMAGE.put(TREMENDOUS_FIRE, 1000);
        BURN_DAMAGE.put(OOKAZI, 800);
        BURN_DAMAGE.put(FINAL_FLAME, 600);
        BURN_DAMAGE.put(HINOTAMA, 500);
        BURN_DAMAGE.put(RAIMEI, 300);
        BURN_DAMAGE.put(SPARKS, 200);

        // Magician of Faith priority
        SPELL_RECOVERY_PRIORITY.put(POT_OF_GREED, 100);
        SPELL_RECOVERY_PRIORITY.put(RAIGEKI, 95);
        SPELL_RECOVERY_PRIORITY.put(DELINQUENT_DUO, 94);
        SPELL_RECOVERY_PRIORITY.put(GRACEFUL_CHARITY, 92);
        SPELL_RECOVERY_PRIORITY.put(SNATCH_STEAL, 91);
        SPELL_RECOVERY_PRIORITY.put(MONSTER_REBORN, 90);
        SPELL_RECOVERY_PRIORITY.put(PREMATURE_BURIAL, 89);
        SPELL_RECOVERY_PRIORITY.put(CHANGE_OF_HEART, 88);
        SPELL_RECOVERY_PRIORITY.put(FORCEFUL_SENTRY, 87);
        SPELL_RECOVERY_PRIORITY.put(CONFISCATION, 86);
        SPELL_RECOVERY_PRIORITY.put(BRAIN_CONTROL, 86);
        SPELL_RECOVERY_PRIORITY.put(HARPIES_FEATHER_DUSTER, 84);
        SPELL_RECOVERY_PRIORITY.put(HEAVY_STORM, 83);
        SPELL_RECOVERY_PRIORITY.put(DARK_HOLE, 82);
        SPELL_RECOVERY_PRIORITY.put(PAINFUL_CHOICE, 81);
        SPELL_RECOVERY_PRIORITY.put(LAST_WILL, 80);
        SPELL_RECOVERY_PRIORITY.put(NOBLEMAN_OF_CROSSOUT, 78);
        SPELL_RECOVERY_PRIORITY.put(CARD_DESTRUCTION, 77);
        SPELL_RECOVERY_PRIORITY.put(SWORDS_OF_REVEALING_LIGHT, 75);
        SPELL_RECOVERY_PRIORITY.put(MYSTICAL_SPACE_TYPHOON, 74);
        SPELL_RECOVERY_PRIORITY.put(TOON_WORLD, 72);
        SPELL_RECOVERY_PRIORITY.put(TRIBUTE_TO_THE_DOOMED, 70);
        SPELL_RECOVERY_PRIORITY.put(AXE_OF_DESPAIR, 69);
        SPELL_RECOVERY_PRIORITY.put(FISSURE, 68);
        SPELL_RECOVERY_PRIORITY.put(OOKAZI, 65);
        SPELL_RECOVERY_PRIORITY.put(FINAL_FLAME, 60);
        SPELL_RECOVERY_PRIORITY.put(POLYMERIZATION, 58);
        SPELL_RECOVERY_PRIORITY.put(HINOTAMA, 55);

        // Mask of Darkness priority
        TRAP_RECOVERY_PRIORITY.put(CRUSH_CARD_VIRUS, 100);
        TRAP_RECOVERY_PRIORITY.put(IMPERIAL_ORDER, 98);
        TRAP_RECOVERY_PRIORITY.put(RING_OF_DESTRUCTION, 96);
        TRAP_RECOVERY_PRIORITY.put(MIRROR_FORCE, 95);
        TRAP_RECOVERY_PRIORITY.put(MAGIC_CYLINDER, 93);
        TRAP_RECOVERY_PRIORITY.put(MIRROR_WALL, 92);
        TRAP_RECOVERY_PRIORITY.put(SOLEMN_JUDGMENT, 90);
        TRAP_RECOVERY_PRIORITY.put(CALL_OF_THE_HAUNTED, 89);
        TRAP_RECOVERY_PRIORITY.put(WIDESPREAD_RUIN, 87);
        TRAP_RECOVERY_PRIORITY.put(CEASEFIRE, 86);
        TRAP_RECOVERY_PRIORITY.put(TRAP_HOLE, 85);
        TRAP_RECOVERY_PRIORITY.put(KUNAI_WITH_CHAIN, 83);
        TRAP_RECOVERY_PRIORITY.put(NEGATE_ATTACK, 82);
        TRAP_RECOVERY_PRIORITY.put(DUST_TORNADO, 81);
        TRAP_RECOVERY_PRIORITY.put(WABOKU, 80);
        TRAP_RECOVERY_PRIORITY.put(SHADOW_SPELL, 79);
        TRAP_RECOVERY_PRIORITY.put(METALMORPH, 78);
        TRAP_RECOVERY_PRIORITY.put(SPELLBINDING_CIRCLE, 77);
        TRAP_RECOVERY_PRIORITY.put(HORN_OF_HEAVEN, 76);
        TRAP_RECOVERY_PRIORITY.put(BACKUP_SOLDIER, 75);
        TRAP_RECOVERY_PRIORITY.put(GRAVITY_BIND, 74);
        TRAP_RECOVERY_PRIORITY.put(ROYAL_DECREE, 72);
        TRAP_RECOVERY_PRIORITY.put(SEVEN_TOOLS, 70);
        TRAP_RECOVERY_PRIORITY.put(JUST_DESSERTS, 68);
        TRAP_RECOVERY_PRIORITY.put(ACID_TRAP_HOLE, 65);
    }

    public static boolean isExodiaPiece(int code) {
        return EXODIA_PIECES.contains(code);
    }

    public static boolean isFlipMonster(int code) {
        return FLIP_MONSTERS.contains(code);
    }

    public static boolean isSearcherMonster(int code) {
        return SEARCHER_MONSTERS.contains(code);
    }

    public static boolean isEquipSpell(int code) {
        return EQUIP_SPELLS.contains(code);
    }

    public static int getBurnDamage(int code) {
        Integer d = BURN_DAMAGE.get(code);
        return d != null ? d : 0;
    }

    public static boolean isHealSpell(int code) {
        return code == BLUE_MEDICINE || code == RED_MEDICINE
                || code == GOBLINS_SECRET_REMEDY || code == SOUL_OF_THE_PURE
                || code == DIAN_KETO;
    }

    public static int getSpellRecoveryScore(int code, String style, int oppLp) {
        int burn = getBurnDamage(code);
        if (burn > 0 && oppLp <= burn) return 200;
        if ("EXODIA_DRAW".equals(style)) {
            if (code == POT_OF_GREED) return 150;
            if (code == GRACEFUL_CHARITY) return 145;
            if (code == LAST_WILL) return 130;
            if (code == SWORDS_OF_REVEALING_LIGHT) return 120;
            if (code == MONSTER_REBORN) return 110;
        } else if ("BURN_WALL".equals(style)) {
            if (code == POT_OF_GREED) return 130;
            if (code == OOKAZI) return 120;
            if (code == SWORDS_OF_REVEALING_LIGHT) return 115;
            if (code == FINAL_FLAME) return 105;
        } else if ("FUSION_COMBO".equals(style)) {
            if (code == POT_OF_GREED) return 130;
            if (code == LAST_WILL) return 125;
            if (code == POLYMERIZATION) return 85;
        } else if ("MILL_MORPHING".equals(style)) {
            if (code == SWORDS_OF_REVEALING_LIGHT) return 145;
            if (code == DIAN_KETO || code == SOUL_OF_THE_PURE) return 130;
            if (code == POT_OF_GREED) return 120;
            if (code == GRACEFUL_CHARITY) return 115;
        }
        Integer base = SPELL_RECOVERY_PRIORITY.get(code);
        return base != null ? base : 30;
    }

    public static int getTrapRecoveryScore(int code, String style) {
        if ("DARK_VIRUS".equals(style) && code == CRUSH_CARD_VIRUS) return 150;
        if ("EXODIA_DRAW".equals(style) && code == WABOKU) return 120;
        if ("MILL_MORPHING".equals(style) && (code == WABOKU || code == SOLEMN_JUDGMENT)) return 130;
        if ("BURN_WALL".equals(style) && code == JUST_DESSERTS) return 115;
        Integer base = TRAP_RECOVERY_PRIORITY.get(code);
        return base != null ? base : 30;
    }

    /** Returns true if the given 1999 equip spell can legally equip a face-up monster with the given attribute/race. */
    public static boolean canEquipTarget(int equipCode, int attribute, int race) {
        return canEquipTarget(equipCode, 0, attribute, race);
    }

    /** Returns true if the given equip spell can legally equip the specific face-up monster. */
    public static boolean canEquipTarget(int equipCode, int monsterCode, int attribute, int race) {
        if (monsterCode == GEARFRIED_IRON_KNIGHT) {
            return false; // Gearfried immediately destroys any Equip Card equipped to it!
        }
        // YGOPro attribute bitmasks: EARTH=0x1, WATER=0x2, FIRE=0x4, WIND=0x8, LIGHT=0x10, DARK=0x20
        // YGOPro race bitmasks: Warrior=0x1, Spellcaster=0x2, Fairy=0x4, Fiend=0x8, Zombie=0x10,
        // Machine=0x20, Aqua=0x40, Pyro=0x80, Rock=0x100, WingedBeast=0x200, Plant=0x400,
        // Insect=0x800, Thunder=0x1000, Dragon=0x2000, Beast=0x4000, BeastWarrior=0x8000, Dinosaur=0x10000
        switch (equipCode) {
            case CYBER_SHIELD:
                return monsterCode == HARPIE_LADY || monsterCode == HARPIE_LADY_SISTERS;
            case SEVEN_COMPLETED:                return (race & 0x20) != 0;
            case SWORD_OF_DRAGONS_SOUL:          return (race & 0x01) != 0;
            case SWORD_OF_DARK_DESTRUCTION:      return (attribute & 0x20) != 0;
            case ELFS_LIGHT:
            case 82878489:                       return (attribute & 0x10) != 0; // 光之城
            case INVIGORATION:                   return (attribute & 0x01) != 0;
            case STEEL_SHELL:                    return (attribute & 0x02) != 0;
            case BURNING_SPEAR:
            case SALAMANDRA:                     return (attribute & 0x04) != 0;
            case GUST_FAN:                       return (attribute & 0x08) != 0;
            case LEGENDARY_SWORD:                return (race & 0x01) != 0;
            case BOOK_OF_SECRET_ARTS:            return (race & 0x02) != 0;
            case SILVER_BOW_AND_ARROW:           return (race & 0x04) != 0;
            case DARK_ENERGY:                    return (race & 0x08) != 0;
            case VIOLET_CRYSTAL:                 return (race & 0x10) != 0;
            case MACHINE_CONVERSION_FACTORY:     return (race & 0x20) != 0;
            case POWER_OF_KAISHIN:               return (race & 0x40) != 0;
            case FOLLOW_WIND:                    return (race & 0x200) != 0;
            case VILE_GERMS:                     return (race & 0x400) != 0;
            case LASER_CANNON_ARMOR:
            case INSECT_ARMOR_WITH_LASER_CANNON: return (race & 0x800) != 0;
            case ELECTRO_WHIP:                   return (race & 0x1000) != 0;
            case DRAGON_TREASURE:                return (race & 0x2000) != 0;
            case BEAST_FANGS:                    return (race & 0x4000) != 0;
            case MYSTICAL_MOON:                  return (race & 0x8000) != 0;
            case RAISE_BODY_HEAT:                return (race & 0x10000) != 0;
            default:                             return true;
        }
    }

    /** Returns ATK bonus granted by a known equip spell (used for summoning & combat planning). */
    public static int getEquipAtkBonus(int equipCode) {
        switch (equipCode) {
            case AXE_OF_DESPAIR: return 1000;
            case MALEVOLENT_NUZZLER:
            case SWORD_OF_DRAGONS_SOUL:
            case SALAMANDRA:
            case 82878489:
            case SEVEN_COMPLETED:
            case HORN_OF_THE_UNICORN:
            case INSECT_ARMOR_WITH_LASER_CANNON: return 700;
            case BLACK_PENDANT:
            case CYBER_SHIELD: return 500;
            case SWORD_OF_DARK_DESTRUCTION:
            case ELFS_LIGHT:
            case INVIGORATION:
            case BURNING_SPEAR:
            case STEEL_SHELL:
            case GUST_FAN: return 400;
            case LEGENDARY_SWORD:
            case BOOK_OF_SECRET_ARTS:
            case DARK_ENERGY:
            case VIOLET_CRYSTAL:
            case VILE_GERMS:
            case LASER_CANNON_ARMOR:
            case POWER_OF_KAISHIN:
            case MACHINE_CONVERSION_FACTORY:
            case RAISE_BODY_HEAT:
            case DRAGON_TREASURE:
            case SILVER_BOW_AND_ARROW:
            case ELECTRO_WHIP:
            case MYSTICAL_MOON:
            case FOLLOW_WIND:
            case BEAST_FANGS: return 300;
            default: return 0;
        }
    }

    public static final int COPYCAT = 88032456;                // 复制猫 (0/0 copies opp ATK/DEF)
    public static final int BLAST_SPHERE = 26302522;           // 球体时限炸弹 (equips to opp attacker)
    public static final int DRAGON_CAPTURE_JAR = 50045299;     // 龙族封印之壶
    public static final int TOON_MERMAID = 65458948;           // 卡通人鱼
    public static final int MANGA_RYU_RAN = 38369349;          // 卡通蛋龙
    public static final int BLUE_EYES_TOON_DRAGON = 53183600;  // 青眼卡通龙
    public static final int TOON_SUMMONED_SKULL = 91842653;    // 卡通恶魔
    public static final int GREAT_MOTH = 14141448;             // 大飞蛾
    public static final int PERFECTLY_ULTIMATE_GREAT_MOTH = 48579379; // 究极完全态大飞蛾
    public static final int LARVAE_MOTH = 87756343;            // 飞蛾幼虫
    public static final int GATE_GUARDIAN = 25833572;          // 门之守护神
    public static final int METALZOA = 50705071;               // 钢铁恶魔兽灵
    public static final int RED_EYES_BLACK_METAL_DRAGON = 64335804; // 真红眼黑铁龙

    public static boolean isToonMonster(int code) {
        return code == TOON_MERMAID
                || code == MANGA_RYU_RAN
                || code == BLUE_EYES_TOON_DRAGON
                || code == TOON_SUMMONED_SKULL;
    }

    /** Monsters that CANNOT be Normal Summoned / Tribute Summoned (Special Summon only). */
    public static boolean isCannotNormalSummon(int code) {
        return isToonMonster(code)
                || code == GREAT_MOTH
                || code == PERFECTLY_ULTIMATE_GREAT_MOTH
                || code == LARVAE_MOTH
                || code == GATE_GUARDIAN
                || code == WALL_SHADOW
                || code == METALZOA
                || code == RED_EYES_BLACK_METAL_DRAGON
                || code == 75347539 // Valkyrion
                || code == 49064413 // The Masked Beast
                || code == 31829185; // Dark Necrofear
    }

    /**
     * Returns true if this Spell is low-opportunity-cost enough to Set face-down as a 1-card
     * Trap Hole bluff ("ブラフ伏せ") when we have 0 Traps set. High-value core Spells (Dark Hole,
     * Raigeki, Fissure, Monster Reborn, Change of Heart, Pot of Greed, Axe of Despair, Megamorph, etc.) are NEVER bluffed.
     */
    public static boolean isSafeBluffSpell(int code) {
        if (code == AXE_OF_DESPAIR || code == MALEVOLENT_NUZZLER || code == MEGAMORPH
                || code == SNATCH_STEAL || code == PREMATURE_BURIAL || code == BLACK_PENDANT) {
            return false;
        }
        return isEquipSpell(code)
                || code == STOP_DEFENSE
                || code == DE_SPELL
                || code == REMOVE_TRAP
                || isHealSpell(code)
                || code == SPARKS;
    }

    public static boolean isClassicFieldSpell(int code) {
        return code == UMI
                || code == FOREST
                || code == MOUNTAIN
                || code == YAMI
                || code == WASTELAND
                || code == SOGEN;
    }

    /** Returns the ATK/DEF modifier (+200 / -200 / 0) applied by a classic 1999 Field Spell to {@code raceMask}. */
    public static int getFieldSpellAtkDelta(int fieldCode, int raceMask) {
        switch (fieldCode) {
            case UMI:
                if ((raceMask & (0x20000 | 0x40000 | 0x1000 | 0x40)) != 0) return 200; // Fish/Sea Serpent/Thunder/Aqua
                if ((raceMask & (0x20 | 0x80)) != 0) return -200; // Machine/Pyro
                return 0;
            case FOREST:
                return (raceMask & (0x800 | 0x4000 | 0x400 | 0x8000)) != 0 ? 200 : 0; // Insect/Beast/Plant/Beast-Warrior
            case MOUNTAIN:
                return (raceMask & (0x2000 | 0x200 | 0x1000)) != 0 ? 200 : 0; // Dragon/Winged Beast/Thunder
            case YAMI:
                if ((raceMask & (0x08 | 0x02)) != 0) return 200; // Fiend/Spellcaster
                if ((raceMask & (0x04)) != 0) return -200; // Fairy
                return 0;
            case WASTELAND:
                return (raceMask & (0x10000 | 0x10 | 0x100)) != 0 ? 200 : 0; // Dinosaur/Zombie/Rock
            case SOGEN:
                return (raceMask & (0x01 | 0x8000)) != 0 ? 200 : 0; // Warrior/Beast-Warrior
            default:
                return 0;
        }
    }
}
