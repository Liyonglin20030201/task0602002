# 仓库多智能体调度系统

基于JADE和JavaFX的多AGV（自动导引车）协同调度系统，采用合同网协议（Contract Net Protocol）进行任务分配，A*算法进行路径规划。

## 系统架构

```
┌──────────────────────────────────────────────────┐
│                 JavaFX 监控界面                    │
├──────────────────────────────────────────────────┤
│                 JADE Agent Platform               │
│  ┌─────────┐ ┌─────────┐ ┌─────────────────────┐│
│  │仓库环境  │ │任务智能体│ │  机器人智能体 x N   ││
│  │ Agent   │ │  Agent  │ │ (竞标/路径/避碰)    ││
│  └─────────┘ └─────────┘ └─────────────────────┘│
├──────────────────────────────────────────────────┤
│        A* Pathfinder + Collision Avoidance        │
├──────────────────────────────────────────────────┤
│              Warehouse Model Layer                │
└──────────────────────────────────────────────────┘
```

## 五大模块

| 模块 | 类 | 功能 |
|------|------|------|
| 仓库环境智能体 | `WarehouseAgent` | 管理地图、货架、充电桩状态，为机器人充电 |
| 任务智能体 | `TaskAgent` | 生成上架/拣货任务，发起合同网招标 |
| 机器人智能体 | `RobotAgent` | 投标、A*路径规划、移动执行、碰撞避让 |
| 拍卖协调 | `ContractNetInitiator` | 评估投标价格，将任务分配给最优机器人 |
| 监控界面 | `MonitoringUI` | JavaFX实时显示地图、机器人位置、任务状态 |

## 核心算法

- **路径规划**: A*算法，曼哈顿距离启发式，支持动态避障
- **任务分配**: FIPA合同网协议，投标价 = 距离 + 电量惩罚
- **碰撞避免**: 实时路径重规划 + 让行请求协议

## 环境要求

- JDK 17+
- Maven 3.8+

## 构建与运行

```bash
# 编译
mvn clean compile

# 运行
mvn javafx:run

# 打包
mvn clean package
java -jar target/warehouse-multi-agent-system-1.0-SNAPSHOT.jar
```

## 仓库地图布局 (20×15)

```
C=充电桩  P=取货点  D=送货点  █=货架  ·=通道

C · · · · · · · · · · · · · · · · · · C
P · · █ █ █ █ · █ █ █ █ · █ █ █ █ · · D
· · · · · · · · · · · · · · · · · · · ·
· · · █ █ █ █ · █ █ █ █ · █ █ █ █ · · ·
· · · · · · · · · · · · · · · · · · · ·
P · · █ █ █ █ · █ █ █ █ · █ █ █ █ · · D
· · · · · · · · · · · · · · · · · · · ·
· · · █ █ █ █ · █ █ █ █ · █ █ █ █ · · ·
· · · · · · · · · · · · · · · · · · · ·
P · · █ █ █ █ · █ █ █ █ · █ █ █ █ · · D
· · · · · · · · · · · · · · · · · · · ·
· · · █ █ █ █ · █ █ █ █ · █ █ █ █ · · ·
· · · · · · · · · · · · · · · · · · · ·
P · · █ █ █ █ · █ █ █ █ · █ █ █ █ · · D
C · · · · · · · · · · · · · · · · · · C
```

## 项目结构

```
src/main/java/com/warehouse/
├── MainLauncher.java          # 启动入口
├── model/
│   ├── CellType.java          # 格子类型枚举
│   ├── Position.java          # 坐标位置
│   ├── RobotInfo.java         # 机器人信息
│   ├── RobotStatus.java       # 机器人状态枚举
│   ├── TaskStatus.java        # 任务状态枚举
│   ├── TaskType.java          # 任务类型枚举
│   ├── WarehouseMap.java      # 仓库地图
│   ├── WarehouseState.java    # 全局状态管理
│   └── WarehouseTask.java     # 任务模型
├── pathfinding/
│   ├── AStarPathfinder.java   # A*路径规划
│   └── Node.java              # 搜索节点
├── agent/
│   ├── WarehouseAgent.java    # 仓库环境智能体
│   ├── TaskAgent.java         # 任务管理智能体
│   └── RobotAgent.java        # 机器人智能体
└── ui/
    └── MonitoringUI.java      # JavaFX监控界面
```
