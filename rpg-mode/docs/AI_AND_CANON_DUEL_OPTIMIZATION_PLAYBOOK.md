# YGOMobile RPG 模式：AI 策略与决斗还原自动化审计优化手册

本手册记录了基于**真实原生 `ocgcore` 引擎（Linux x86_64 JNI 无头高速对决）**对 **AI 策略**与**决斗还原（Canon Duels）**进行大规模自动化日志审计、多轮闭环迭代优化与实测评级（胜率 / Bradley-Terry Elo / Fisher-Jenks S~D 评级）的标准工程方法。

> **【自动触发原则】**：今后每次延长 OCG 时间轴（如扩展至 2000 年第 2 期及以后）、新增卡包/规则/勘误、新增或修改 AI 对手卡组、或新增决斗还原时，均须**自动执行**本手册的四阶段闭环流程，直至全部实测对决达到 **0 异常、0 重试** 且所有标志性卡牌具备合理的实战发动率与实测评级。
>
> 本流程已同步写入 Agent Skill **`ocg-timeline-expansion`**，后续任何对话延长时间线时将自动调用。

---

## 1. 工具链结构（零污染 APK 构建）

所有无头审计与基准测试源码均存放在 Gradle `src/` 目录之外的 `rpg-mode/tools/ocg-audit/`（不会打入 Android APK，也不影响移动端的编译与体积），编译中间产物与日志统一落盘到 `/tmp/ocg_linux/`：

| 文件 | 作用 |
| :--- | :--- |
| `rpg-mode/tools/ocg-audit/run_audit.sh` | 一键构建 `libygoengine.so`、编译并运行全部审计/利用率扫描/基准/回写命令 |
| `rpg-mode/tools/ocg-audit/RpgRoundRobinAudit.java` | **阶段 1**：遍历时间轴上**每一个**历史日期节点，按当日规则+先期勘误 Lua 对所有已解锁 AI 执行循环赛并逐回合日志审计 |
| `rpg-mode/tools/ocg-audit/RpgCanonDuelAudit.java` | **阶段 2 & 3**：支持 `canon100`（每场决斗还原双方 100 局快战审计）与 `canon_vs_era`（全部还原双方 vs 当日全 AI 循环赛审计） |
| `rpg-mode/tools/ocg-audit/RpgCanonBenchmark.java` | **阶段 4**：每场决斗还原跑 100 局快战胜率 + `{Side A, Side B} ∪ 当日全部AI` 全循环赛（每对 6 局，3先3后），直接调用 `RoundRobinLeagueEngine.computeBradleyTerryElo()` 计算 Elo 与动态 S~D 评级 |
| `rpg-mode/tools/ocg-audit/stubs/` | Linux JNI 最小编译桩（`android/log.h`、`android/util/Log.java`） |

### 一键常用命令

```bash
# 0. 构建原生 ocgcore 动态库（/tmp/ocg_linux/libygoengine.so）并编译全部 Java 审计器
bash rpg-mode/tools/ocg-audit/run_audit.sh build

# 1. 全时间轴每个节点全 AI 循环赛审计（默认每对 2 局 1先1后）
bash rpg-mode/tools/ocg-audit/run_audit.sh roundrobin 2 20261130

# 2. 每场决斗还原双方 100 局快战审计（日志落盘至 /tmp/ocg_linux/canon_logs/）
bash rpg-mode/tools/ocg-audit/run_audit.sh canon100 100 20261130

# 2b. 扫描 100 局日志中的“0% 发动率死卡 / 盖放永不开卡”
bash rpg-mode/tools/ocg-audit/run_audit.sh card_usage /tmp/ocg_linux/canon_logs

# 3. 全部决斗还原双方 vs 当日全 AI 循环赛审计（日志落盘至 /tmp/ocg_linux/canon_era_logs/）
bash rpg-mode/tools/ocg-audit/run_audit.sh canon_vs_era 2 20261130

# 4. 计算全部决斗还原的 100 局胜率 + 当日全 AI 循环赛 Elo & S~D 评级，并写回 ocg_canon_duels.json
bash rpg-mode/tools/ocg-audit/run_audit.sh benchmark 100 6 20261130
bash rpg-mode/tools/ocg-audit/run_audit.sh inject_benchmark

# 一键运行全量回归（阶段 1 + 阶段 2 双种子 + 阶段 3 双种子 + 发动率扫描）
bash rpg-mode/tools/ocg-audit/run_audit.sh all
```

---

## 2. 四阶段标准迭代优化工作流

### 阶段 1：全时间轴 AI 循环赛审计（`RpgRoundRobinAudit`）
1. 自动枚举 `TimelineEngine.getTimelineEventDates()` 的**每一个**历史日期节点（1999 期共 26 个日期），为每个日期实时生成对应规则与勘误覆写脚本 `RpgHistoricalLuaBuilder.buildScript(rule, date)`。
2. 生成该日期全部已解锁 AI 的卡组并进行两两循环赛（每对至少 2 局，互换先后手），每场输出完整中文战报日志至 `/tmp/ocg_linux/logs/<date>/`。
3. 自动化检测器逐条检查以下战术异常：
   - **流程与合法性**：`MSG_RETRY`、`RETRY_OR_FALLBACK`、`IDLE_LOOP`、`STALEMATE_MAX_TURNS`
   - **召唤与阵型**：`SUICIDE_SUMMON_INTO_BOSS`（无战阶陷阱/解场下通招送头给高攻 Boss）、`ZERO_ATK_WALL_IN_ATK_POS`（0攻高守墙攻击表示召唤）、`UNPLAYED_BEATER_OPEN_BOARD`（空场手握打手空过）、`SELF_FLIP_REMOVAL_EMPTY_OPP`（对方空场反转自爆食人虫/哈尼哈尼）
   - **战阶与斩杀**：`SUICIDE_ATTACK_ATK` / `SUICIDE_ATTACK_DEF`、`MISSED_BATTLE_LETHAL`、`MISSED_CANNON_LETHAL`
   - **魔陷与资源纪律**：`WASTED_CHANGE_OF_HEART`、`WASTED_COH_UNDER_SWORDS`、`WASTED_STOP_DEFENSE`、`WASTED_EQUIP_IN_M2_OR_T1`、`WASTED_EQUIP_NO_ATTACK`、`SELF_EQUIP_OPP_MONSTER`、`BAD_DARK_HOLE`、`DARK_HOLE_DESTROYS_OWN_WALL`、`WASTED_SWORDS_STACKED`、`WASTED_SWORDS_DOMINATING`、`BAD_HEAVY_STORM_SELF_LOSS`、`SELF_DESTROY_ACID_TRAP`、`BAD_TIME_WIZARD`、`BAD_MIRROR_WALL_UPKEEP`、`CLOGGED_5TH_SZONE_BLUFF`、`BLUFF_SET_THEN_ACTIVATED`、`EXODIA_DISCARD_UNIQUE`
4. **迭代规则**：按异常数量降序打开原始战报日志定位根因 → 修改 `RpgAiCardKnowledge.java` / `RpgAiDuelState.java` / `RpgAiStrategy.java` / `RpgAiDuelClient.java` → 重新跑循环赛 → **用 2 组独立随机种子（如 `20261130` & `20261201`）验证均达到 0 异常、0 重试**。

---

### 阶段 2：每场决斗还原 100 局快战审计 + 卡牌发动率覆盖扫描（`RpgCanonDuelAudit canon100`）
1. 对 `ocg_canon_duels.json` 中的每一场决斗还原，按其 `timelineDate` 规则与勘误 Lua，使用 `CanonDuelDeckBuilder.buildDeck()` 重建双方 40 卡卡组，执行 **100 局快战（50 A先 + 50 B先）**。
2. 除了阶段 1 的全部通用检查器，追加**决斗还原专属卡检测器**（并随新年代扩充）：
   - `WASTED_MAKIU_ZERO_KILLS`、`BAD_SHIELD_AND_SWORD`、`BAD_MONSTER_RECOVERY`、`BAD_BURNING_LAND`、`BAD_SPELL_SHATTERING_ARROW`、`BAD_KURIBOH_WASTE`、`BAD_GRAVEROBBER_LOW_LP`、`BAD_MAGICAL_HATS_WINNING`、`BAD_PANTHER_WARRIOR_TRIBUTE`、`BAD_HANNIBAL_SELF_TRAP`、`BAD_SELF_DE_FUSION`、`BAD_FIELD_SPELL_OVERWRITE`。
3. **关键步骤 —— 卡牌利用率扫描（`card_usage`）**：
   - **即使异常数为 0，也必须跑 `card_usage`！** 自动化异常检测器只能抓到“瞎发动”，抓不到“永远烂在手里/盖下去永不翻开”的 0% 利用率卡。
   - 凡是抽取 `>= 15` 次却 `发动=0 且 召唤=0`（或盖放 `>= 15` 次却 `发动=0`）的卡，直接从 `mobile/assets/data/scripts.zip` 读取对应 `c<code>.lua` 核实发动条件与时点，在 `RpgAiCardKnowledge.java` 与 `RpgAiStrategy.java` 中补全针对性逻辑：
     - **场地魔法**：在 `tryFieldSpells` 按双方场上+己方手牌种族净收益评估（绝不覆盖己方同名场地），并联动依赖场地的陷阱（如 `海` → `龙卷海流壁`）。
     - **仪式/融合/专属特招魔法**：必须放在 `trySpecialSummonsAndCombos`，绝不可被 `oppMons.isEmpty()` 挡在 `tryMonsterRemoval` 门外。
     - **装备魔法**：`canEquipTarget(equipCode, monsterCode, attr, race)` 必须按卡号/种族/属性精确校验（如 `电子护盾` 仅限鹰身女郎系、`7卡片` 仅限机械族），且 `getEquipAtkBonus` 数值必须与实际 Lua 一致。
     - **手坑/自由时点陷阱/永续陷阱**：必须在 `scoreChainItem` 与 `isKnownTrap` 中显式注册并设计合理触发门槛（如 `盗墓者` 仅在己方 M1 发动以免回合末还回无法使用；`栗子球` 留手牌挡斩杀或 `>= 1000` 伤害）。
     - **Master Rule 1 启动效果优先权**：`ocgcore` 会在召唤成功后的 `MSG_SELECT_CHAIN` 中直接询问起动效果（如 `时间魔术师`、`汉尼拔死灵师`、`加农炮兵`、`恶魔科学怪人`），必须在 `scoreChainItem` 显式接管，**严禁落入通用怪兽默认分支（400 分）盲目乱开**！
4. 迭代至双独立种子均 **0 异常、0 重试**，且每张标志性还原卡（场地、仪式、融合解除、战阶陷阱、连招等）在日志中均表现合理。

---

### 阶段 3：全部决斗还原卡组 vs 同时期全 AI 循环赛审计（`RpgCanonDuelAudit canon_vs_era`）
1. 对每场决斗还原，将 **Side A 与 Side B 分别与 `cd.timelineDate` 当日全部已解锁的常规 AI 对手**进行 1先1后 循环对决，重点检验还原特化卡组面对环境主流卡组（死毒暗控、变形壶卡组破坏、艾克佐迪亚、三眼黑森林、削血、科学怪人融合等）时的跨体系交互漏洞。
2. 必须抽查并修复跨体系边界问题（例如：对手盖放 `六芒星/暗之咒缚` 锁定怪兽时借助 `MSG_CARD_TARGET` 精确禁贴装备；`洗脑` 仅限表侧目标不误抢里守；主阶段有可发动仪式魔法时先做仪式再决定是否 `心变/洗脑` 抢祭品；己方已能战破对手表侧主力时延后发动 `光之护封剑` 避免翻开对手里守 `企鹅士兵/食人虫`；艾克佐迪亚持有 `>= 2` 唯一组件且弃牌不足时先反转 `骸骨天使` 再开 `天使的施舍`）。
3. 所有修复完成后，**必须用双独立种子跑 `canon100` + `canon_vs_era` + 全时间轴 `roundrobin` 回归验证**，确认全线 **0 异常、0 回退**。

---

### 阶段 4：决斗还原胜率、评级（S~D）与 Elo 实测及 UI/赏金同步（`RpgCanonBenchmark`）
1. 运行 `bash rpg-mode/tools/ocg-audit/run_audit.sh benchmark 100 6 20261130`：
   - **双方对决胜率**：每场决斗还原双方执行 **100 局快战（50先50后）**，记录精确 `headToHeadWinRate`（A + B = 100%）。
   - **环境评级与 Elo**：组建 `{ Side A, Side B } ∪ 当日全部已解锁 AI`，执行全循环赛（每对 **6 局，3先3后**，确保每一对在最大似然估计中权重相等），直接调用 [`RoundRobinLeagueEngine.computeBradleyTerryElo`](file:///home/antigravity/mochavic-maker/YGOMobile-cn-ko-en/rpg-mode/src/main/java/cn/garymb/ygomobile/rpg/engine/RoundRobinLeagueEngine.java#L611-L693) 计算全局 **Bradley-Terry Elo** 与 **Fisher-Jenks 1D 自然断点动态 S/A/B/C/D 评级**。
2. 运行 `bash rpg-mode/tools/ocg-audit/run_audit.sh inject_benchmark`，自动将 `headToHeadWinRate`、`eraBenchmarkElo`、`eraBenchmarkTier` 写回 `rpg-mode/src/main/assets/rpg/ocg_canon_duels.json`；对决还原卡片由 [`RpgHomeActivity.buildCanonBenchmarkPanel`](file:///home/antigravity/mochavic-maker/YGOMobile-cn-ko-en/rpg-mode/src/main/java/cn/garymb/ygomobile/rpg/ui/RpgHomeActivity.java#L3414-L3533) 自动展示双方的 S~D 彩色评级徽章、Elo 分数、对决胜率与双色比例进度条。
3. 若时间轴新增了里程碑日期或常规 AI 实力格局发生变动，同步使用全时间轴循环赛实测 Elo 更新 `EraBountyCalibrator.java`（保持单胜赏金严格在 `120 ~ 300` 代币区间且与 Elo 单调一致）。

---

## 3. 常见 AI 缺陷与根因速查表（1999 期 10,000+ 局实战沉淀）

| 现象 / 异常 | 常见根因 | 标准修复模式 |
| :--- | :--- | :--- |
| 装备贴完没攻击 (`WASTED_EQUIP_NO_ATTACK`) | 1) `canEquipTarget` 漏校验卡名/种族导致强行贴给低攻怪；2) 目标怪被 `暗之咒缚/六芒星` 锁定；3) 战阶前又开了 `怪兽回收` 或 `光之护封剑` 翻出 `企鹅士兵` | 传入 `monsterCode` 精确校验；通过 `MSG_CARD_TARGET`/`MSG_CANCEL_TARGET` 在 `RpgAiDuelState` 追踪锁定槽位；战阶有有利攻击时延后 `光封` 与 `怪兽回收` |
| `心变`/`洗脑` 抢完不用 (`WASTED_CHANGE_OF_HEART`) | 1) 在对方 `光之护封剑` 下抢怪；2) 抢完后 Step 5 `融合`/`仪式` 消耗了手牌上级怪；3) `洗脑` 当成可抢里守误发；4) 战阶优先用了自己的小怪打完导致偷来的怪闲置 | 区分 `BRAIN_CONTROL` 仅限表侧；`hasUsableTributeSummonCandidate` 避让可发动 `POLYMERIZATION` 与 `RITUAL_SPELLS`；`evaluateBestAttackForMonster` 给 `isStolen` 加 `+80` 优先战破；M2 反转处置偷来的里守怪 |
| 标志魔法/陷阱发动率 0% | 1) 仪式/专属特招错放在 `tryMonsterRemoval` 被空场拦截；2) 场地魔法无处理器连带锁死依赖陷阱；3) 陷阱漏注册于 `scoreChainItem` 与 `isKnownTrap` | 读取 `scripts.zip` 中 `c<code>.lua` 确认真实触发条件，分别接入 `trySpecialSummonsAndCombos` / `tryFieldSpells` / `scoreChainItem` / `isKnownTrap` |
| 强力特招怪以守备表示出场 | `choosePosition` 对所有 `def > atk` 一刀切选守备（如 `鹰身女郎三姐妹 1950/2100`） | 己方回合 M1 且 `atk >= eraTopLowerAtk && atk >= oppStrongest` 时优先攻击表示 |
| 启动效果在召唤后乱开（炸自己陷阱/空场扔时间魔术师） | Master Rule 1 召唤优先权会在 `MSG_SELECT_CHAIN` 提供起动效果，未显式处理则落入 `default -> 400` | 所有带起动效果的怪兽均在 `scoreChainItem` 显式加 `case`（条件不满足返回 `0`） |
| 艾克佐迪亚被逼弃置唯一组件 | 持有 2+ 组件且安全弃牌 `< 2` 时先开了 `天使的施舍`，没先反转场上的 `骸骨天使` | 检测到场上可反转 `SKELENGEL` 时先延后 `GRACEFUL_CHARITY` |

---

## 4. 延长时间线（2000 年第 2 期及以后）新增机制检查清单

当时间轴延伸至 2000+（新专家规则、速攻魔法、场地规则变更、反击陷阱、墓地/除外互动等）时，在运行四阶段审计前应同步检查：
1. **先期勘误 Lua (`RpgHistoricalLuaBuilder.java`)**：核查所有新进入卡池的经典强卡（如 `王宫的敕命`、`破坏轮`、`杀手蛇`、`现世与冥界的逆转`、`处刑人-摩休罗`、`王家的神殿`、`苦涩的选择`、`强夺`、`押收`、`强引的番兵` 等），确保在对应历史日期使用原版效果。
2. **新卡类 AI 处理器**：
   - **速攻魔法**（`旋风`、`替罪羊`、`月之书`、`突进`、`收缩` 等）：同时评估己方回合主动发动与盖放后在对方回合 `scoreChainItem` 连锁。
   - **强力装备/夺取/苏生**（`强夺`、`早埋`、`恶魔之斧`、`团结之力`、`魔导士之力`）：纳入 `RpgAiCardKnowledge` 精准加攻与目标评估。
   - **新场地魔法**（`魔导书院`、`通灵盘`、`王家长眠之谷`、`传奇之都 亚特兰蒂斯` 等）：扩展 `tryFieldSpells` 收益评估。
   - **新审计规则**：将新年代高频强卡加入 `RpgRoundRobinAudit.java` 与 `RpgCanonDuelAudit.java` 的专项检查器。
3. **单元测试回归**：每次迭代发现的新策略与边界守卫，必须固化为 `RpgAiStrategyTest.java` 与 `RpgEnginesTest.java` 的单元测试（例如 `roundRobinAuditRegressionGuards`、`canonDuelAuditRegressionGuards`、`canonDuelsHaveEmpiricalWinRateEloAndTierBenchmarks`），并运行 `./gradlew :rpg-mode:testDebugUnitTest :mobile:assembleCnRelease` 全绿通过。
