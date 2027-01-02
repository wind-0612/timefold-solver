# APS 术语清单（aps-banquet）

来源：`examples/aps-banquet` 领域模型、约束、构造/搜索算法、命令行与导出数据，以及 `CONSTITUTION.md` 和 Timefold 用户指南中的建模术语。本清单是模块内命名、注释与字段含义的统一依据。

## 1. 核心业务概念

| 中文 | 英文 / 缩写 | 模块内含义 |
|---|---|---|
| 高级计划与排程 | Advanced Planning and Scheduling, APS | 在有限产能、工序依赖、日历窗口与交期约束下，为任务分配资源与开始时刻并优化目标 |
| 作业车间调度 | Job Shop Scheduling Problem, JSP | 每个工件（job）有固定的工序顺序，每道工序在指定机器上加工；对应 `JobShopData` |
| 柔性作业车间调度 | Flexible Job Shop Scheduling Problem, FJSP | 工序可在多个候选机器上加工，且不同机器对应不同工时；对应 `FjspData`、`candidateResources`、`candidateDurations` |
| 流水车间 | Flow Shop | 所有工件按相同机器顺序加工；`ApplicationSettings.flowShopFile()` 提供算例文件 |
| 工序 / 生产任务 | Production Task / Operation | 排程的最小执行单元，占用一台资源一个连续时段；规划实体为 `ProductionTask`（原 `CookingTask`） |
| 工件 / 品项 | Item / Job | 工序所属的产品或工件；字段 `itemName`（原 `dishName`） |
| 资源 / 机台 | Production Resource / Machine | 互斥加工单元，一次最多执行一道工序；`ProductionResource`（原 `KitchenResource`） |
| 工艺路线 | Routing | 工序可选择的资源集合与各资源上的加工时长，即 `candidateResources` / `candidateDurations` |
| 紧前 / 紧后约束 | Precedence Constraint / Task Dependency | 两道工序之间的时间先后关系，可带最小/最大延迟与 START/END 锚点；`TaskDependency` |
| 日历 / 工作窗口 | Resource Calendar / Working Window | 资源可用的半开区间 `[start, end)`；工序须完整落在单个窗口内；`ResourceCalendar`、`TimeGrid` |
| 交期 | Due Date / Due Minute | 订单要求的最晚完工时刻；`ProductionOrder.dueMinute` |
| 逾期 | Tardiness | `max(0, 完工时刻 - 交期)`，按订单最晚完工工时计算；订单权重放大为加权逾期 |
| 总工期 | Makespan | 全部工序的最晚完工时刻 |
| 固定 / 冻结 | Pinning | `@PlanningPin` 标记规划实体在求解中不可变更，用于人工确认后局部重排 |
| 滚动重排 | Rolling Reschedule | 固定已确认任务，只对其余任务重新求解；`banquet resolve` 命令实现 |

## 2. 领域模型与字段

| 类 / 字段 | 中文含义 | 类型与语义 |
|---|---|---|
| `ProductionSchedule` | 生产排程解 | `@PlanningSolution`，持有 `taskList`、`dependencyList`、`calendarList`、`startMinuteList`、`score` |
| `ProductionTask` | 生产工序（规划实体） | `@PlanningEntity`；规划变量 `resource`、`startMinute`，阴影变量 `durationMinutes`，固定标志 `pinned` |
| `ProductionTask.itemName` | 品项名称 | 工序所属工件/菜品名；导出 JSON 仍保留兼容键 `dish` |
| `ProductionTask.operationName` | 工序名称 | 该工序的操作名 |
| `ProductionTask.candidateResources` | 候选资源列表 | 可加工该工序的资源集合；长度 1 为固定路线，>1 为柔性路线 |
| `ProductionTask.candidateDurations` | 候选工时数组 | 与候选资源一一对应的加工分钟数 |
| `ProductionTask.durationMinutes` | 实际工时 | 按当前资源从候选工时推导的阴影变量 |
| `ProductionTask.startMinute` / `endMinute` | 开始 / 结束时刻 | 整数分钟轴；半开区间 `[start, end)`，`end = start + duration` |
| `ProductionTask.order` | 所属订单 | 可为空；空表示无交付承诺 |
| `ProductionTask.pinned` | 是否固定 | `@PlanningPin`；为 true 时求解器不得移动该工序 |
| `ProductionResource` | 生产资源 | `record(id, displayName)`；内置 `PREPARATION`、`FRYER`、`STEAMER`、`WOK`，`of(id)` 构造机台 |
| `ProductionOrder` | 生产订单 | `record(id, displayName, dueMinute, weight)`；`weight` 为每分钟逾期的惩罚倍数 |
| `OrderDelivery` | 订单交付结果 | `record(order, completionMinute, tardinessMinutes)`；完工时刻取该订单所有工序的最晚结束 |
| `TaskDependency` | 工序依赖 | `record(id, predecessorId, predecessorAnchor, successorId, minimumDelay, maximumDelay)` |
| `DependencyAnchor` | 依赖锚点 | `START` / `END`：延迟以前道工序的开始或结束时刻为基准 |
| `ResourceCalendar` | 资源日历 | 某资源的排序、互不重叠工作窗口列表；`violationMinutes` 计算窗口违规分钟 |
| `TimeGrid` | 时间网格 | `ALL_DAY` 为 24×7 恒等日历；`fits` / `nextStart` / `violationMinutes` 基于半开窗口 |
| `ScheduleObjective` | 排程目标 | 字典序目标 `(weightedTardiness, makespan)`，与评分 `MEDIUM`/`SOFT` 层级对齐 |

## 3. 约束与评分

`HardMediumSoftScore` 按层级字典序比较：先硬约束可行，再 medium 交付，最后 soft 工期。

| 约束标识 | 层级 | 业务含义 |
|---|---|---|
| `resourceConflict` | HARD | 同一资源上两道工序不得重叠，按重叠分钟惩罚 |
| `resourceEligibility` | HARD | 分配的资源必须在 `candidateResources` 内 |
| `taskTiming` | HARD | 满足 `TaskDependency` 的锚点、最小延迟与最大延迟 |
| `windowFit` | HARD | 工序须完整落在资源工作窗口内，按窗口外分钟惩罚 |
| `orderTardiness` | MEDIUM | 按订单最晚完工计算逾期，乘以 `order.weight` 惩罚 |
| `makespan` | SOFT | 最小化总工期 |

## 4. 构造与搜索算法术语

| 术语 / 缩写 | 全称与含义 |
|---|---|
| GT | Giffler-Thompson 算法，生成 JSP 的 active schedule（主动排程） |
| active schedule | 无法在不推迟其他工序的前提下提前任一工序的可行排程 |
| SPT / LPT | Shortest / Longest Processing Time，短/长工时优先 |
| MWKR / LWKR | Most / Least Work Remaining，剩余工作量最多/最少优先 |
| MOPNR | Most Operations Remaining，剩余工序数最多优先 |
| MIN_EST | Minimum Earliest Start Time，最早可开始时刻最小优先 |
| critical path | 关键路径，决定 makespan 的零 Slack 工序链 |
| critical block | 关键块，同一资源上连续无空闲的关键工序段 |
| N7 neighborhood | N7 邻域，关键块内交换相邻工序的禁忌搜索邻域 |
| tabu search / tenure / aspiration | 禁忌搜索 / 禁忌期限 / 特赦准则（优于全局最优时解除禁忌） |
| ILS | Iterated Local Search，随机重启 + 2-opt 局部搜索，用于非纯 JSP 模型 |
| `PrecedenceNetwork` | 前置网络，按拓扑顺序前向传播最早开始时间与目标 |

## 5. 数据与接口约定

| 标识 | 含义 |
|---|---|
| OR-Library / `jobshop1.txt` | 经典 JSP 基准算例文件 |
| Demirkol | 大规模 JSP 基准算例目录 |
| `hurink/edata`、`hurink/vdata` | FJSP 基准算例目录（edata 固定路线，vdata 柔性路线） |
| `gantt-data.json` | 甘特图结构化数据：`scenarios[].tasks / resources / orders / dependencies / calendars / totalWeightedTardiness` |
| `reschedule-request.txt` | 重求解请求：`scenario`、`seconds`、`pin=<taskId>:<startMinute>` |
| `banquet` / `jobshop` / `fjsp` / `gantt` / `resolve` | 命令行子命令 |

## 6. 命名统一映射

| 原标识 | 统一标识 | 处理 |
|---|---|---|
| `CookingTask` | `ProductionTask` | 已统一（核心规划实体实为工序，不应绑定烹饪场景） |
| `KitchenResource` | `ProductionResource` | 已统一（其 Javadoc 已按 machine 定义） |
| `BanquetSchedule` | `ProductionSchedule` | 已统一（同一解对象也承载 JSP/FJSP 算例） |
| `dishName` / `getDishName()` | `itemName` / `getItemName()` | 已统一（导出 JSON 键 `dish` 保持不变以兼容报表） |
| `BanquetData` / `BanquetApp` / `BanquetCli` / `BanquetSolver` / `BanquetConstraintProvider` / `BanquetConstructionCommand` | 保持 | 示例入口与内置宴席数据，保留场景前缀以控制改动范围 |
| `FjspOperation`、`JobShopData`、`FjspData`、`ProductionOrder`、`TaskDependency`、`ResourceCalendar`、`TimeGrid`、`ScheduleObjective` | 保持 | 已是标准 APS 术语 |
| `ApplicationSettings` 系统属性键、`gantt-data.json` 字段、`reschedule-request.txt` 键 | 保持 | 外部兼容契约，不随内部重命名变动 |
