# moveThreadCount 社区版多线程求解 — 实现说明与 Rebase 升级指南

> 本文档面向未来在本 fork 上跟进官方 Timefold Solver 新版本的人员。
> 目标：rebase 时**不需要重读全部实现代码**，照此清单即可定位改动、处理冲突、完成验证。

---

## 1. 背景

Timefold 在 2023 年(commit `dc7eafec30`, PR #108)把 `moveThreadCount`
(单个求解问题内部的多线程 move 评估)挪进了闭源 Enterprise Edition,
社区版源码仅保留了线程基础设施骨架(`ChildThreadType`、`DefaultSolverThreadFactory`、`ThreadUtils`)。

本 fork 参照 OptaPlanner(同为 Apache-2.0)的历史开源实现,将该能力移植回社区版。
移植蓝本**取自本仓库 git 历史**(即 OptaPlanner 代码改包名的直系后代):

```powershell
# 历史实现(enterprise 化重构前最后一个版本)可随时查看:
git show f23ceddf89^:core/core-impl/src/main/java/ai/timefold/solver/core/impl/localsearch/decider/MultiThreadedLocalSearchDecider.java
git show f23ceddf89^:core/core-impl/src/main/java/ai/timefold/solver/core/impl/heuristic/thread/MoveThreadRunner.java
git show f23ceddf89^:core/core-impl/src/main/java/ai/timefold/solver/core/impl/heuristic/thread/OrderByMoveIndexBlockingQueue.java
```

License 合规:所有参考自 OptaPlanner 的新增 Java 文件顶部均保留完整 Apache License 2.0
header,并注明 "Adapted from OptaPlanner (Apache License 2.0), originally licensed under the
same terms, modified for ai.timefold.solver package structure"。

---

## 2. 本次改动面速览

**硬性约束:只修改已有装配/配置/XSD 文件,核心实现全部为新增文件(LS 与 CH 各一份自包含实现)。**

### 2.1 修改的已有文件

| 文件 | 性质 | 关键位置 |
|---|---|---|
| `core/.../config/localsearch/LocalSearchPhaseConfig.java` | 配置层 | `@XmlType(propOrder)` 末尾追加 `"moveThreadCount"`;`@XmlElement` 字段;getter/setter/with;`inherit()` 合并 |
| `core/.../config/constructionheuristic/ConstructionHeuristicPhaseConfig.java` | 配置层 | 同上(为 CH 阶段提供 phase 级 `moveThreadCount`) |
| `core/.../impl/localsearch/DefaultLocalSearchPhaseFactory.java` | 装配层 | `buildDecider(...)` 仅改分支,其余为 3 个新增私有方法 |
| `core/.../impl/constructionheuristic/DefaultConstructionHeuristicPhaseFactory.java` | 装配层 | `buildDecider(...)` 改分支,其余为 3 个新增私有方法(EE 优先、社区回退) |
| `core/src/main/resources/solver.xsd`、`tools/benchmark/src/main/resources/benchmark.xsd` | XSD | `localSearchPhaseConfig` 与 `constructionHeuristicPhaseConfig` 各加一行 `moveThreadCount` |
| `core/.../impl/solver/thread/ChildThreadType.java` | **零改动** | `MOVE_THREAD` 枚举值官方本就保留,无需补 |

### 2.2 新增文件(官方永远不会有同名路径 → **rebase 零冲突**)

| 文件 | 说明 |
|---|---|
| `core/src/main/java/ai/timefold/solver/core/impl/solver/thread/MoveThreadCountResolver.java` | 静态工具类,解析 `"NONE"` / `"AUTO"` / 正整数字符串;无任何状态、无依赖,冲突面为零 |
| `core/src/main/java/ai/timefold/solver/core/impl/localsearch/decider/MultiThreadedLocalSearchDecider.java` | LS 核心实现,单文件自包含(~650 行):继承 `LocalSearchDecider`;嵌套 sealed `MoveThreadOperation` + 4 个 record 操作类 + `MoveThreadRunner` + `OrderedMoveResultQueue` |
| `core/src/main/java/ai/timefold/solver/core/impl/constructionheuristic/decider/MultiThreadedConstructionHeuristicDecider.java` | CH 核心实现,同构自包含(~550 行):继承 `ConstructionHeuristicDecider`;主线程过滤 `isAllowedNonDoableMove` 与非 doable move,确保与单线程 CH 索引对齐;区分 `QUIT_EARLY` 与 `PHASE_TERMINATED` 两种提前终止 |
| `core/src/test/java/ai/timefold/solver/core/impl/localsearch/decider/MultiThreadedLocalSearchTest.java` | 5 个测试:默认/NONE/1 等价性、MT=2 两次可复现、MT=2 与单线程结果一致、异常传播、线程池清理 |
| `core/src/test/java/ai/timefold/solver/core/impl/constructionheuristic/decider/MultiThreadedConstructionHeuristicTest.java` | 7 个测试:同上 5 项 + solver 级 `moveThreadCount` 同时驱动 CH+LS 双阶段 + 小 `moveThreadBufferSize` 仍评估全部 move |

### 2.3 可回退性

官方若将该功能开源回归,删除 3 个新文件 + factory 内分支 + config 字段即可干净回退;
phase 级 `moveThreadCount` 的字段名与取值语义(`NONE`/`AUTO`/数字)与官方历史命名一致,用户配置无需修改。

---

## 3. 使用方式(供使用方/验证方参考)

### 3.1 编程式(推荐)

```java
SolverConfig solverConfig = new SolverConfig()
        .withSolutionClass(MySolution.class)
        .withEntityClasses(MyEntity.class)
        .withConstraintProvider(MyConstraints::build)
        .withRandomSeed(0L)                     // 配合可复现模式
        .withPhases(
                new ConstructionHeuristicPhaseConfig(),
                new LocalSearchPhaseConfig()
                        .withTerminationConfig(new TerminationConfig().withSecondsSpentLimit(30))
                        .withMoveThreadCount("2"));   // ← 多线程 move 评估
```

取值:`"NONE"` / 不配置(默认,单线程,行为与改动前完全一致)| `"AUTO"`(CPU 核数 − 1,
下限 1)| `"3"` 等正整数(`"1"` 等价单线程;非法值抛 `IllegalArgumentException`)。

### 3.2 solver 级配置

`SolverConfig.setMoveThreadCount("2")`(solver 级)对本 fork 的 **CH 与 LS 两个阶段同时生效**,
默认 CH+LS 组合无需再额外配置。phase 级(`<constructionHeuristic>` / `<localSearch>` 内)配置优先于 solver 级。

### 3.3 XML

`<localSearch>` 和 `<constructionHeuristic>` 内均可加 `<moveThreadCount>2</moveThreadCount>`。
带 `https://timefold.ai/xsd/solver` 命名空间的 XML 会触发 `core/src/main/resources/solver.xsd`
校验,已同步在 `localSearchPhaseConfig` 与 `constructionHeuristicPhaseConfig` 序列中添加
`<xs:element minOccurs="0" name="moveThreadCount" type="xs:string"/>`(benchmark.xsd 同理);
若官方重新生成 XSD,请核对这两处元素存在。

### 3.4 使用前提

- 自定义 `Move` 必须实现 `rebase(Lookup)`,否则多线程下抛 `UnsupportedOperationException`
  (内置 move 均已实现);使用 Entity/Value Tabu 时还须实现 `getPlanningEntities()` / `getPlanningValues()`
- 可复现性保证:同种子 + 同 `moveThreadCount`,在 `NO_ASSERT`(即 REPRODUCIBLE 语义)下,
  多线程与单线程的最终解与分数轨迹完全一致(由 `MultiThreadedLocalSearchTest` 锁定)
- 原理:move 生成序号由主线程单点分配,`OrderedMoveResultQueue.take()` 严格按原始序号递增阻塞
  取数,**选中哪个 move 由生成序号仲裁,与线程返回快慢无关**

---

## 4. Rebase 三步哨兵(官方升级后的标准动作)

```powershell
# 哨兵 1:编译——所有接口签名漂移在编译期暴露,不会静默出错
mvn -pl core compile

# 哨兵 2:多线程专项测试,锁定行为
mvn -pl core test "-Dtest=MultiThreadedLocalSearchTest,MultiThreadedConstructionHeuristicTest"

# 哨兵 3:相关包回归(共 600+ 用例)
mvn -pl core test "-Dtest=ai.timefold.solver.core.impl.localsearch.**.*Test,ai.timefold.solver.core.config.**.*Test"
mvn -pl core test "-Dtest=ai.timefold.solver.core.impl.solver.**.*Test,ai.timefold.solver.core.impl.neighborhood.**.*Test"
```

三个哨兵全绿即升级完成;编译报错会直接指明需要适配的签名。

---

## 5. 冲突点清单(按概率排序,rebase 时逐项核对)

### ① `DefaultLocalSearchPhaseFactory.buildDecider`(最可能冲突)

官方最可能改动的区域是 enterprise 装配分支。我们的形态:

```java
// buildDecider(...) 方法体内(约 L176-180),仅 3 行分支:
var moveThreadCount = resolveMoveThreadCount(configPolicy);
var decider = moveThreadCount <= 1
        ? new LocalSearchDecider<>(...)                        // 原单线程路径,未动
        : buildMultiThreadedDecider(...);                       // 替换了原 enterprise 分支
```

新增的 3 个私有方法(冲突时**整块搬移**,无需逐行理解):

| 方法 | 职责 | 官方变更时的处理 |
|---|---|---|
| `resolveMoveThreadCount(configPolicy)` | phase 级配置优先(`phaseConfig.getMoveThreadCount()` → `MoveThreadCountResolver`),solver 级 `configPolicy.getMoveThreadCount()` 兜底,null → 1 | 官方改 `buildDecider` 参数列表时,检查对 `phaseConfig` 与 `configPolicy` 的引用 |
| `buildMultiThreadedDecider(...)` | 默认 buffer(未配置时 10,`selectedMoveBufferSize = moveThreadCount × buffer`);`configPolicy.buildThreadFactory(ChildThreadType.MOVE_THREAD)`;构造 decider;断言设置(`isFullyAsserted()` → setAssertStepScoreFromScratch;`isIntrusivelyAsserted()` → setAssertExpectedStepScore + setAssertShadowVariablesAreNotStaleAfterStep) | 官方若改 `HeuristicConfigPolicy.buildThreadFactory` / `getMoveThreadBufferSize` 签名,在此适配 |
| `tryBuildEnterpriseMultiThreadedDecider(...)` | classpath 有 Enterprise Edition 时优先走官方 enterprise 实现(license 异常照常抛 `IllegalStateException`);不在时返回 null → 社区实现 | **官方改 `TimefoldSolverEnterpriseService.buildLocalSearch` 签名时只需改这一处** |

### ①b `DefaultConstructionHeuristicPhaseFactory.buildDecider`(与 ① 同构)

形态与 LS 工厂一致:`resolveMoveThreadCount` → `moveThreadCount <= 1` 单线程,否则
`buildMultiThreadedDecider`,内部先 `tryBuildEnterpriseMultiThreadedDecider` 调用
`TimefoldSolverEnterpriseService.load().buildConstructionHeuristic(termination, forager, configPolicy)`,
无 EE 时回退 `MultiThreadedConstructionHeuristicDecider`。官方改 SPI 签名时只需改这一处。

### ② `LocalSearchPhaseConfig` / `ConstructionHeuristicPhaseConfig`(官方新增字段时必然冲突,但无逻辑冲突)

- `@XmlType(propOrder)` 末尾的 `"moveThreadCount"`(JAXB 要求 propOrder 列全所有映射属性,合并方式:逐行拼接)
- `@XmlElement(name = "moveThreadCount")` 字段声明
- `inherit()` 方法内最后一段的合并行:
  `moveThreadCount = ConfigUtils.inheritOverwritableProperty(moveThreadCount, inheritedConfig.getMoveThreadCount());`
- 官方若重构继承合并机制(如 record builder / copy 构造),将该字段的合并逻辑迁移到新机制中即可

### ③ `ChildThreadType`(零改动,无冲突)

官方若新增枚举值,rebase 自动合并;`MOVE_THREAD` 若被官方删除(概率极低),恢复它即可
——`HeuristicConfigPolicy.buildThreadFactory` 与 `AbstractScoreDirector.createChildThreadScoreDirector`
的 switch 都依赖它。

### ④ `MultiThreadedLocalSearchDecider` 的接口依赖(不是 git 冲突,是编译哨兵)

新文件本身零冲突,但依赖下列现有 API;官方重构这些签名时编译报错,按报错逐个适配:

1. 父类 `LocalSearchDecider` 的 protected 字段(`termination` / `moveRepository` / `acceptor` /
   `forager` / `logIndentation` / `assertMoveScoreFromScratch` / `assertExpectedUndoMoveScore`)
   与 `pickMove()` / `logger` ——字段私有化或改名时同步
2. `InnerScoreDirector`:`createChildThreadScoreDirector` / `executeTemporaryMove` / `executeMove` /
   `calculateScore` / `requiresFlushing` / `assertExpectedUndoMoveScore` / `getMoveDirector` / `close`
3. `Move.rebase(Lookup)` 与 `MoveAdapters.isDoable(MoveDirector, Move)`
4. `SolverLifecyclePoint.of(int moveThreadIndex, int phaseIndex, int stepIndex, int moveIndex)`
   (该工厂方法的官方注释即 "Used in multi-threaded solving",官方保留概率高)
5. `HeuristicConfigPolicy.buildThreadFactory(ChildThreadType)` / `getMoveThreadBufferSize`
6. `ThreadUtils.shutdownAwaitOrKill`、`AbstractPhaseScope.addChildThreadsScoreCalculationCount`、
   `MoveRepository extends Iterable<Move>` 的迭代语义
7. `DefaultLocalSearchPhase` 的交互契约:`decideNextStep` 后由 phase 调 `doStep`
   (`stepScope.getScoreDirector().executeMove(step)`);`pickMove` 内 `stepScope.setStep(...)`

---

## 6. 语义适配点(Review 时容易踩的坑,勿"顺手恢复"旧行为)

1. **不可行 move 抛异常而非跳过**:当前单线程版 `LocalSearchDecider.doMove` 对非 doable move
   直接抛 `IllegalStateException`。多线程版在 move 线程 rebase 后用
   `MoveAdapters.isDoable(...)` 校验并抛**同款异常**。旧版 OptaPlanner 是优雅跳过
   (addUndoableMove)——不要在 rebase 时恢复旧行为,否则 ST/MT 行为分叉,
   `twoThreadsMatchesSingleThreadedResult` 测试会失败。
2. **EnvironmentMode 枚举改名**:旧 `isNonIntrusiveFullAsserted()` / `isIntrusiveFastAsserted()`
   → 现 `isFullyAsserted()` / `isIntrusivelyAsserted()`;旧 `REPRODUCIBLE` 枚举值已并入
   `NO_ASSERT`(仅 `NON_REPRODUCIBLE` 不可复现)。测试使用 `EnvironmentMode.NO_ASSERT`。
3. **分数类型**:`Score` → `InnerScore<Score_>`(`calculateScore` / `executeTemporaryMove` /
   `MoveResult` 全链路);`ApplyStepOperation` 应用 step 后用
   `solutionDescriptor.setScore(workingSolution, score.raw())` 写入已知分数
   (等价单线程 `predictWorkingStepScore`,不重算)。
4. **子线程不调用 `setAllChangesWillBeUndoneBeforeStepEnds`**:该标志只影响挂载在
   score director 上的 move repository 通知,子线程 director 无 repository(官方语义如此),
   保持默认 false 与历史版一致。
5. **统计口径**:主线程 director 在 `forageResult` 中 `incrementCalculationCount()`
   (驱动 `ScoreCalculationCountTermination`);子线程真实计算量在 `phaseEnded` 汇总进
   `addChildThreadsScoreCalculationCount`;`forager.addMove` 内部自带 moveEvaluationCount 统计。
6. **线程模型**:非守护线程 + `phaseEnded` / `solvingError` 双保险
   `ThreadUtils.shutdownAwaitOrKill`(与官方一致;勿改为守护线程,避免 JVM 提前退出留下半写状态)。
7. **队列容量公式**(勿改动,与历史版一字不差):
   `operationQueue = bufferSize + 2×moveThreadCount`;`resultQueue = bufferSize + moveThreadCount`;
   默认 buffer 10(官方 TODO 注释保留在 `buildMultiThreadedDecider` 中)。

---

## 7. 两种长期走向

- **官方持续闭源该功能**:按本文档第 4/5/6 节处理,预计每次 rebase 十分钟内完成。
- **官方开源回归**:见第 2.3 节,干净回退,用户配置无需修改。

---

## 8. 验证命令汇总

```powershell
mvn -pl core compile                                                     # 编译哨兵
mvn -pl core test "-Dtest=MultiThreadedLocalSearchTest,MultiThreadedConstructionHeuristicTest"  # 11 个专项测试
mvn -pl core test                                                        # core 模块全量回归
```

`MultiThreadedLocalSearchTest` 的 5 个用例(任一失败都说明行为分叉,先查第 6 节):

| 用例 | 锁定的行为 |
|---|---|
| `unconfiguredNoneAndExplicitOneAreIdentical` | 未配置 / `"NONE"` / `"1"` 三者解与分数轨迹一致(默认行为零变化) |
| `twoThreadsIsReproducible` | MT=2 同种子跑两次,解与分数轨迹完全一致 |
| `twoThreadsMatchesSingleThreadedResult` | MT=2 与单线程(改动前行为)解与分数轨迹完全一致——核心回归断言 |
| `exceptionInCustomMovePropagatesToCaller` | move 线程异常传播至调用方,不吞、不挂死 |
| `noMoveThreadLingersAfterSolve` | 求解结束后无残留 MoveThread 线程 |

`MultiThreadedConstructionHeuristicTest` 的 6 个用例(前 5 个同上,新增):

| 用例 | 锁定的行为 |
|---|---|
| `solverLevelMoveThreadCountAppliesToBothPhases` | solver 级 `moveThreadCount` 同时驱动 CH 与 LS 双阶段,结果与单线程一致 |

CH 实现的两个语义要点(勿"顺手简化"):

1. 主线程先过滤 `!isAllowedNonDoableMove(move) && !MoveAdapters.isDoable(...)` 再分配 `moveIndex`,
   与单线程 `ConstructionHeuristicDecider` 的索引语义一致,否则 `OrderedMoveResultQueue` 会等待缺失索引而挂死。
2. `forager.isQuitEarly()` 与 `termination.isPhaseTerminated()` 必须区分:前者仍调用 `pickMove`,
   后者设 `terminatedPrematurely = true` 并跳过 `pickMove`,避免选中劣化 move。
3. `selectedMoveBufferSize` **只限定在途 move 窗口**,不能用作每步评估的 move 总数上限。
   `decideNextStep` 必须以「有界在途窗口 + 流式消费结果」把 step 的全部 move 送进 `forager`,
   再调用 `pickMove`,否则当每步 move 数超过缓冲区时会静默丢弃后续 move、劣化 CH 初解
   (`smallMoveThreadBufferStillEvaluatesEveryMove` 锁定该语义)。
