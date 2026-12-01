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

# 1. 全时间轴每个节点全 AI 循环赛审计（默认每对 2 局 1先1后；可用 4 局深化审计）
bash rpg-mode/tools/ocg-audit/run_audit.sh roundrobin 2 20261130

# 1b. 全环境变动节点高精度 Elo 标定并一键回写 EraBountyCalibrator.java（自动识别全部卡组/阵容/规则/禁限表/勘误变动日期含限定对手退场次日，每对 24 局 12先12后）
bash rpg-mode/tools/ocg-audit/run_audit.sh calibrate 24 20261206
bash rpg-mode/tools/ocg-audit/run_audit.sh inject_calibration

# 2. 每场决斗还原双方 100 局快战审计与胜率排查（日志落盘至 /tmp/ocg_linux/canon_logs/）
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

## 2. 标准迭代优化工作流（阵容复审 + 四阶段闭环 + 决斗还原胜率平衡）

### 阶段 0：全时间点 AI 对手阵容生命周期复审与「策略→卡组」双层迭代
在运行循环赛审计之前，每次延长时间线或大版本复审时，先按以下 **3 条准则** 逐一审查 `AiDeckGenerator.java` 中的全部 AI 对手与 [`AiOpponent.ActiveWindow`](file:///home/antigravity/mochavic-maker/YGOMobile-cn-ko-en/rpg-mode/src/main/java/cn/garymb/ygomobile/rpg/model/AiOpponent.java)：
1. **时间限定型 AI 对手（过期即退场）**：
   - 代表特定赛事或纪念日的对手（如 `ai_tokyo_dome` 东京巨蛋大会决赛选手，`1999-08-26 ~ 1999-08-26`），通过 `ActiveWindow(eventDate, eventDate)` 绑定，**超过该时间点即自动退出**对战列表、锦标赛、天梯与循环赛，当日展示 `⏳当日限定` 徽章并在「当期动态」播报退场。
2. **原著角色型 AI 对手（精确使用原著正名 + 当期卡池极致优化）**：
   - 统一使用原著正名（如 `暗游戏`、`海马濑人`、`城之内克也`，保持内部 ID `ai_vol1_yugi`/`ai_starter_kaiba`/`ai_weekend_challenger` 不变以兼容存档与头像）；
   - **在保留角色招牌卡牌与主题特色且绝不串场敌对角色王牌（`CanonCharacterCardRegistry`）的前提下，按每个时期的 OCG 最优卡池全力优化构筑**，不再人为将其降配锁死在低强度娱乐档。
3. **流派型 AI 对手（保留流派持续迭代，掉队即退场，新卡补强再复活）**：
   - 保留各流派（烧血、装备 Beat、反转控、死毒暗控、艾克佐迪亚、卡组破坏、融合科学怪人等）的核心打法并按每期卡池深度优化；
   - 若某流派/早期休闲卡组在环境提速后彻底失去竞争力（连娱乐卡组都算不上，如早期的 `ai_shop_regular` 在 `1999-05-05` 后胜率跌至 0.9%~4.2%），关闭其当前 `ActiveWindow` 并注明 `retireReason`；待日后发售该流派新卡补强时，再追加新 `ActiveWindow` 触发 **复活回归（`AiChange.Kind.REVIVED`）**。
4. **「循环赛日志 → AI 策略优化 → 卡组再优化」闭环**：
   - 调整阵容后对每个时间点执行全员循环赛并产出战报日志；
   - **先依据日志优化 AI 策略**（消除不合理操作至双种子 0 异常），**再在保留角色招牌/流派特色的前提下依据循环赛战报与胜率榜优化偏弱/卡手牌组**（例如消除死卡、修正勘误后构筑如 `12-20` 勘误后炮兵·遗言状老艾），随后再跑循环赛复验直至**策略零异常且所有活跃角色/流派均具健康竞争力**；
   - 最终跑 `bash rpg-mode/tools/ocg-audit/run_audit.sh calibrate 24 <seed>`（自动识别所有卡组/阵容/规则/禁限表/勘误变动日期含限定对手退场次日，每对 24 局 12先12后），以最新实测 Elo、胜率与 Fisher-Jenks S~D 分档更新 `EraBountyCalibrator.java`（且 `resolve()` 仅从最新快照解析，绝不为已退场对手返回过期评分；AI 对战页严格按实测 Elo 降序展示）。

---

### 阶段 1：全时间轴 AI 循环赛审计（`RpgRoundRobinAudit`）
1. 自动枚举 `TimelineEngine.getTimelineEventDates()` 的**每一个**历史日期节点，为每个日期实时生成对应规则与勘误覆写脚本 `RpgHistoricalLuaBuilder.buildScript(rule, date)`，并仅拉入当日 `opp.isActiveOn(date)` 的活跃 AI 对手。
2. 生成该日期全部活跃 AI 的卡组并进行两两循环赛（每对至少 2~4 局，互换先后手），每场输出完整中文战报日志至 `/tmp/ocg_linux/logs/<date>/`，并实时打印当日 Bradley-Terry Elo 与 Fisher-Jenks S~D 排名。
3. 自动化检测器逐条检查以下战术异常：
   - **流程与合法性**：`MSG_RETRY`、`RETRY_OR_FALLBACK`、`IDLE_LOOP`、`STALEMATE_MAX_TURNS`
   - **召唤与阵型**：`SUICIDE_SUMMON_INTO_BOSS`（无战阶陷阱/解场下通招送头给高攻 Boss，豁免 `栗子球+增殖` 等起动连招）、`ZERO_ATK_WALL_IN_ATK_POS`、`UNPLAYED_BEATER_OPEN_BOARD`、`SELF_FLIP_REMOVAL_EMPTY_OPP`
   - **战阶与斩杀**：`SUICIDE_ATTACK_ATK` / `SUICIDE_ATTACK_DEF`、`MISSED_BATTLE_LETHAL`、`MISSED_CANNON_LETHAL`（在进入 End Phase `0x200` 瞬间检查，避开 EP 遗言状误报）
   - **魔陷与资源纪律**：`WASTED_CHANGE_OF_HEART`、`WASTED_COH_UNDER_SWORDS`、`WASTED_STOP_DEFENSE`、`WASTED_EQUIP_IN_M2_OR_T1`、`WASTED_EQUIP_NO_ATTACK`、`SELF_EQUIP_OPP_MONSTER`、`BAD_DARK_HOLE`、`DARK_HOLE_DESTROYS_OWN_WALL`、`WASTED_SWORDS_STACKED`、`WASTED_SWORDS_DOMINATING`、`BAD_HEAVY_STORM_SELF_LOSS`、`SELF_DESTROY_ACID_TRAP`、`BAD_TIME_WIZARD`、`BAD_MIRROR_WALL_UPKEEP`、`CLOGGED_5TH_SZONE_BLUFF`、`BLUFF_SET_THEN_ACTIVATED`、`EXODIA_DISCARD_UNIQUE`（检查整条 `currentChain` 以豁免对手 CL1 变形壶/手牌抹杀/死毒强制丢手）
4. **迭代规则**：按异常数量降序打开原始战报日志定位根因 → 修改 `RpgAiCardKnowledge.java` / `RpgAiDuelState.java` / `RpgAiStrategy.java` / `RpgAiDuelClient.java` → 重新跑循环赛 → **用 2 组独立随机种子验证均达到 0 异常、0 重试**。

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

### 阶段 2.5：决斗还原双方卡组 `1/3 ~ 2/3`（`33.3% ~ 66.7%`）胜率平衡迭代调优
在确保 AI 策略无异常后，必须复审全部决斗还原的 100 局对抗胜率，确保**每一组决斗还原都具备良好的双视角可玩性，双方胜率均严格落在 `1/3 ~ 2/3`（即 `33.3% ~ 66.7%`）区间内**：
1. **导出完整 40 张实装卡组**：调用 `CanonDuelDeckBuilder.buildDeck(catalog, duel, side, duel.timelineDate)` 检查双方实际构建出的 40 张主卡（区分 `[原著 canonCardIds]` 与 `[补位 lotdEraPaddingIds / auto-pad]`），定位低胜率方的真实短板（常见原因：自动补位堆了过多高星卡手怪或弱装备、缺少当期基础抽滤/解场、面对对手护封剑或艾克佐迪亚缺乏针对卡、`fillStyle` 仍停留在偏保守的 `MID_TIER_THEME`）。
2. **仅加强低胜率方、严守四大底线**：
   - **100% 保留全部原著用卡**：绝不删改双方的 `canonCardIds` 与 `canonExtraIds`；
   - **保留角色与卡组特色**：通过 `ocg_canon_duels.json` 中低胜率方的 `lotdEraPaddingIds`（及必要时的 `fillStyle`）进行精调，继续凸显该角色主题（如羽蛾的昆虫+机甲铠、渔太的海+水属性+企鹅士兵、城之内的战士/真红眼/锁链回力镖与 1999 抗老艾变形壶、迷宫兄弟的岩石高守壁垒+施舍苏生拉三魔神、孔雀舞的鹰身+鸟兽装备、海马的高攻强压+羽毛扫破护封剑）；
   - **严守事件日期合法性与禁限表**：每张 `lotdEraPaddingIds` 必须满足 `首次 OCG 发售日 <= duel.timelineDate` 且不超当期禁限卡表上限；
   - **严禁串场敌对王牌**：每张补位卡必须通过 `CanonCharacterCardRegistry.isForbiddenRivalAce(side.characterId, id)`（例如城之内与暗游戏绝不补位 `双生精灵`/`机械猎手`/`灯之魔精`）。
3. **100 局迭代收敛至全组达标**：
   - 每次调优后运行 `bash rpg-mode/tools/ocg-audit/run_audit.sh canon100 100 <seed>` 测量全部对决的 100 局胜率；
   - 若加强后某组出现过冲（如原弱方反超至 `> 66.7%`）或仍在边缘（`< 35%` / `> 65%`），小幅回调其泛用抽滤/清场张数并换回角色主题打手，继续 100 局迭代，直至**所有对决还原 100% 稳定落入 `33.3% ~ 66.7%`（推荐留足余量在 `36% ~ 64%`）**；
   - 该红线已固化于单元测试 [`RpgEnginesTest#canonDuelsHaveEmpiricalWinRateEloAndTierBenchmarks`](file:///home/antigravity/mochavic-maker/YGOMobile-cn-ko-en/rpg-mode/src/test/java/cn/garymb/ygomobile/rpg/RpgEnginesTest.java#L1085-L1112)，任何越界都会直接拦截构建。

---

### 阶段 3：全部决斗还原卡组 vs 同时期全 AI 循环赛审计（`RpgCanonDuelAudit canon_vs_era`）
1. 对每场决斗还原，将 **Side A 与 Side B 分别与 `cd.timelineDate` 当日全部活跃的常规 AI 对手（`opp.isActiveOn(date)`）**进行 1先1后 循环对决，重点检验还原特化卡组面对环境主流卡组时的跨体系交互漏洞。
2. 抽查并修复跨体系边界问题后，用双独立种子跑 `canon100` + `canon_vs_era` + 全时间轴 `roundrobin` 回归验证，确认全线 **0 异常、0 回退**。

---

### 阶段 4：决斗还原胜率、评级（S~D）与 Elo 实测及 UI/赏金同步（`RpgCanonBenchmark`）
1. 在所有对决还原均通过阶段 2.5 平衡调优与阶段 3 审计后，运行 `bash rpg-mode/tools/ocg-audit/run_audit.sh benchmark 100 6 <seed>`：
   - **双方对决胜率**：每场决斗还原双方执行 **100 局快战（50先50后）**，记录精确 `headToHeadWinRate`（A + B = 100%，且每组均在 `33.3% ~ 66.7%`）。
   - **环境评级与 Elo**：组建 `{ Side A, Side B } ∪ 当日全部活跃 AI`，执行全循环赛（每对 **6 局，3先3后**，确保每一对在最大似然估计中权重相等），直接调用 [`RoundRobinLeagueEngine.computeBradleyTerryElo`](file:///home/antigravity/mochavic-maker/YGOMobile-cn-ko-en/rpg-mode/src/main/java/cn/garymb/ygomobile/rpg/engine/RoundRobinLeagueEngine.java#L611-L693) 计算全局 **Bradley-Terry Elo** 与 **Fisher-Jenks 1D 自然断点动态 S/A/B/C/D 评级**。
2. 运行 `bash rpg-mode/tools/ocg-audit/run_audit.sh inject_benchmark`，自动将 `headToHeadWinRate`、`eraBenchmarkElo`、`eraBenchmarkTier` 写回 `rpg-mode/src/main/assets/rpg/ocg_canon_duels.json`；对决还原卡片由 [`RpgHomeActivity.buildCanonBenchmarkPanel`](file:///home/antigravity/mochavic-maker/YGOMobile-cn-ko-en/rpg-mode/src/main/java/cn/garymb/ygomobile/rpg/ui/RpgHomeActivity.java#L3414-L3533) 自动展示双方的 S~D 彩色评级徽章、Elo 分数、对决胜率与双色比例进度条。
3. **【强制 · AI 对战 Elo / 分档 / 排序同步，严禁遗漏】**：凡新增时间轴节点、调整常规 AI 卡组/活跃窗口/退场日或升级 AI 策略后，在打包发布前**必须**执行：
   - `bash rpg-mode/tools/ocg-audit/run_audit.sh calibrate 24 <seed>` → `bash rpg-mode/tools/ocg-audit/run_audit.sh inject_calibration`；
   - **禁止使用旧的 `milestones` 手工日期列表**（会漏掉新卡组/补位池变动日与限定对手退场次日，如 `1999-05-06`、`1999-07-05`、`1999-08-27`），也**禁止低于 24 局/对**（12 局/对在 11 人循环赛下存在明显抽样抖动）；
   - AI 对战页列表必须经 [`EraBountyCalibrator.sortOpponentsByEloDesc`](file:///home/antigravity/mochavic-maker/YGOMobile-cn-ko-en/rpg-mode/src/main/java/cn/garymb/ygomobile/rpg/engine/EraBountyCalibrator.java#L427-L441) **严格以实测 `benchmarkElo` 作为第一排序键降序排列**（禁止先按四舍五入后的奖金排序），卡片须显示彩色 S/A/B/C/D 评级徽章、Elo 与实测胜率；
   - 单元测试 `RpgEnginesTest#eraBountyCalibratorCoversEveryMetaChangeAndRetirementBoundaryDate` 与 `RpgEnginesTest#aiDecksStrictlyObeyFull1999TimelineAndBanlist` 会自动拦截任何漏标定变动日、退场次日残留旧快照或非 Elo 降序问题。

---

## 3. 常见 AI 缺陷与根因速查表（1999 期 20,000+ 局实战沉淀）

| 现象 / 异常 | 常见根因 | 标准修复模式 |
| :--- | :--- | :--- |
| 装备贴完没攻击 (`WASTED_EQUIP_NO_ATTACK`) | 1) `canEquipTarget` 漏校验卡名/种族导致强行贴给低攻怪；2) 目标怪被 `暗之咒缚/六芒星` 锁定；3) 战阶前又开了 `怪兽回收` 或 `光之护封剑` 翻出 `企鹅士兵` | 传入 `monsterCode` 精确校验；通过 `MSG_CARD_TARGET`/`MSG_CANCEL_TARGET` 在 `RpgAiDuelState` 追踪锁定槽位；战阶有有利攻击时延后 `光封` 与 `怪兽回收` |
| `心变`/`洗脑` 抢完不用 (`WASTED_CHANGE_OF_HEART`) | 1) 在对方 `光之护封剑` 下抢怪；2) 把场上表侧**守备**怪（如 `暗之假面`）误当成表侧攻击手；3) `canAttackAfterStealingLegalTarget` 与 `scoreChangeOfHeartTarget` 评分函数不一致；4) 偷来的表侧守备怪因 M1 暂时打不过高防墙而没转攻，导致队友解墙后白白错失直攻；5) 抢完在 M1 没进战阶就直接 EP 而未用场上 `加农炮兵`/`弹射龟` 发射；6) 被对方大怪压制时拒绝用偷来的怪上级召唤 | 区分 `BRAIN_CONTROL` 仅限表侧；仅统计未锁定的表侧攻击表示怪 `myFaceUpAttackers`；抽离共享 `scoreChangeOfHeartCandidate` 保证预检与实选 100% 一致；M1 将偷来的正攻守备怪无条件转攻；控场有偷来攻击手时延后 `光封` 至 M2；无法进攻时在 M1 直接炮兵/弹射龟发射；被大怪压制时改用偷来的怪执行**上级里侧盖放**（`scoreMonsterSet`）永久解怪且 0 战伤 |
| 同回合多次叠开《和睦的使者》 | 不同战斗步骤各自触发独立 `MSG_SELECT_CHAIN`，未记录本回合已发动 | 在 `RpgAiDuelState` 维护 `wabokuActivatedThisTurn`（每回合 `onNewTurn` 重置、`onChaining` 置位），本回合已开则直接跳过 |
| 12.20 勘误后盲弃《三眼怪》/《黑森林的魔女》 | `scoreDiscardCard` 未区分 `isPreErrataSanganEra()`，误以为 12.20 后手牌弃置仍能检索 | `1999-12-20` 起 `GRACEFUL_CHARITY` 等弃牌逻辑对三眼/魔女给予强保护负分（`-4500`/`-3200`） |
| 艾克佐迪亚被逼弃置唯一组件 (`EXODIA_DISCARD_UNIQUE`) | OCG 规则下《天使的施舍》结算完弃 2 后才判胜；手握 2 唯一部件 + 仅 1 安全弃牌时，若抽齐其余 3 部件会被迫丢 1 部件！ | `EXODIA_DRAW` 手握 `>= 2` 唯一部件时，除非当下即面临斩杀，一律要求 `canSafelyDiscardExcluding(2, GRACEFUL_CHARITY)`（至少 2 张安全非部件手牌）才发动施舍 |
| 《漆黑之豹战士》空场错失战阶斩杀 | `canPantherWarriorAttackProfitably` 判断 `otherBestAtk < oppLp` 时把已攻击过的友军大怪算作未攻击 | 敌方空场且 `pantherAtk >= state.lp[1]` 时无条件允许献祭已攻击友军直接斩杀 |
| 标志魔法/陷阱发动率 0% | 1) 仪式/专属特招错放在 `tryMonsterRemoval` 被空场拦截；2) 场地魔法无处理器连带锁死依赖陷阱；3) 陷阱漏注册于 `scoreChainItem` 与 `isKnownTrap` | 读取 `scripts.zip` 中 `c<code>.lua` 确认真实触发条件，分别接入 `trySpecialSummonsAndCombos` / `tryFieldSpells` / `scoreChainItem` / `isKnownTrap` |
| 强力特招怪以守备表示出场 | `choosePosition` 对所有 `def > atk` 一刀切选守备（如 `鹰身女郎三姐妹 1950/2100`） | 己方回合 M1 且 `atk >= eraTopLowerAtk && atk >= oppStrongest` 时优先攻击表示 |
| 启动效果在召唤后乱开（炸自己陷阱/空场扔时间魔术师） | Master Rule 1 召唤优先权会在 `MSG_SELECT_CHAIN` 提供起动效果，未显式处理则落入 `default -> 400` | 所有带起动效果的怪兽均在 `scoreChainItem` 显式加 `case`（条件不满足返回 `0`） |

---

## 4. 延长时间线（2000 年第 2 期及以后）新增机制检查清单

当时间轴延伸至 2000+（新专家规则、速攻魔法、场地规则变更、反击陷阱、墓地/除外互动等）时，在运行上述闭环前应同步检查：
1. **先期勘误 Lua (`RpgHistoricalLuaBuilder.java`)**：核查所有新进入卡池的经典强卡（如 `王宫的敕命`、`破坏轮`、`杀手蛇`、`现世与冥界的逆转`、`处刑人-摩休罗`、`王家的神殿`、`苦涩的选择`、`强夺`、`押收`、`强引的番兵` 等），确保在对应历史日期使用原版效果。
2. **AI 阵容生命周期复审 (`AiDeckGenerator.java`)**：复查上期退场流派是否因新卡发售具备复活条件（追加 `ActiveWindow`），淘汰已彻底落后环境的旧流派，并按当期最优卡池迭代全部原著角色（保留正名与招牌特色）与活跃流派，时间限定赛事对手到期即退场。
3. **新卡类 AI 处理器**：
   - **速攻魔法**（`旋风`、`替罪羊`、`月之书`、`突进`、`收缩` 等）：同时评估己方回合主动发动与盖放后在对方回合 `scoreChainItem` 连锁。
   - **强力装备/夺取/苏生**（`强夺`、`早埋`、`恶魔之斧`、`团结之力`、`魔导士之力`）：纳入 `RpgAiCardKnowledge` 精准加攻与目标评估。
   - **新场地魔法**（`魔导书院`、`通灵盘`、`王家长眠之谷`、`传奇之都 亚特兰蒂斯` 等）：扩展 `tryFieldSpells` 收益评估。
   - **新审计规则**：将新年代高频强卡加入 `RpgRoundRobinAudit.java` 与 `RpgCanonDuelAudit.java` 的专项检查器。
4. **决斗还原平衡与单元测试回归**：每新增或调整原著对决，均须通过阶段 2.5 将 100 局胜率调优至 **`1/3 ~ 2/3`（`33.3% ~ 66.7%`）** 并用阶段 4 重算 Elo 与 S~D 分段；将新增策略与边界守卫固化为 `RpgAiStrategyTest.java` 与 `RpgEnginesTest.java` 的单元测试（含 `canonDuelsHaveEmpiricalWinRateEloAndTierBenchmarks`、`aiRosterReviewAndMultiEraAuditGuards` 等），并运行 `bash ./gradlew :rpg-mode:testDebugUnitTest :mobile:assembleCnRelease` 全绿通过。

