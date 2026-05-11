# Industrial-Data-Process

> 工业生产数据采集与处理系统 —— 面向电缆制造工序的批次工艺参数管理平台

---

## 项目简介

本项目是一个面向电缆制造行业的工业数据处理工具，核心功能为：从原始工序记录 Excel 文件中批量读取工艺参数数据，进行合法性校验与清洗，将有效/无效数据分别入库，并对物料-工艺参数向量进行多维度统计分析，同时支持品质检验数据的独立导入与入库。

**适用场景：** 多月份批次工序数据的集中归档、工艺参数纯度分析、操机手操作一致性评估。

---

## 技术栈

| 类别 | 技术 / 版本 |
|------|------------|
| 编程语言 | Java 24 |
| 构建工具 | Maven |
| Excel 读写 | Apache POI 5.2.4（`poi` + `poi-ooxml`） |
| 数据库 | MySQL 8.0 |
| 连接池 | Alibaba Druid 1.2.18 |
| 日志接口 | SLF4J 2.0.7 |

---

## 项目结构

```
Industrial-Data-Process/
├── pom.xml                                           # Maven 依赖配置
├── 工艺参数汇总_所有月份.xlsx                           # 历史导出结果（工艺参数汇总）
├── 物料_工艺种类统计.xlsx                               # 导出结果（物料工艺种类统计）
├── 物料工艺参数向量统计.xlsx                             # 导出结果（向量统计）
└── src/
    └── main/
        ├── java/org/example/
        │   ├── Main.java                             # 程序入口，流程总编排
        │   ├── DBUtil.java                           # Druid 数据库连接池工具
        │   ├── ProcessVector.java                    # 工艺参数数据模型（核心实体）
        │   ├── ProcessVectorReader.java              # 工序 Excel 读取器
        │   ├── ProcessVectorWriter.java              # 工序数据入库 + 统计分析 + Excel 导出
        │   ├── QualityRecord.java                    # 品质检验数据模型
        │   ├── QualityReader.java                    # 品质检验 Excel 读取器
        │   └── QualityWriter.java                    # 品质检验数据入库
        └── resources/
            ├── HT_工序纪录明细查询(2024年6月).xlsx      # 原始工序数据（6月）
            ├── HT_工序纪录明细查询(2024年7月).xlsx      # 原始工序数据（7月）
            ├── HT_工序纪录明细查询(2024年8月).xlsx      # 原始工序数据（8月）
            ├── 品质检验(2024年06月).xlsx               # 品质检验数据（6月）
            ├── 品质检验(2024年07月).xlsx               # 品质检验数据（7月）
            └── 品质检验(2024年08月).xlsx               # 品质检验数据（8月）
```

---

## 核心功能

### 1. 工序数据读取与解析

- 自动扫描指定目录下所有文件名含 `工序纪录明细查询` 的 `.xlsx` 文件
- 从文件名中提取数据月份（正则匹配 `YYYY年M月`）
- 按批次（批号 + 物料品名）聚合工艺参数，多文件自动去重合并
- 支持目标参数过滤：仅提取 9 个指定工艺参数字段（见下表）

| 参数名 | 字段 | 单位 |
|--------|------|------|
| 缆芯外径 | `coreDiameter` | mm |
| 护套外径 | `sheathDiameter` | mm |
| 挤出内模 | `extrudeInner` | mm |
| 挤出外模 | `extrudeOuter` | mm |
| 螺杆速度（主机） | `screwSpeed` | rpm |
| 螺杆速度（辅助） | `screwSpeedAux` | rpm |
| 螺杆电流 | `screwCurrent` | A |
| 生产速度 | `productionSpeed` | 米/分 |
| 实际生产速度 | `actualProductionSpeed` | m/min |

### 2. 数据校验

对每条工艺参数记录执行以下校验规则：

- **完整性校验：** 所有工艺参数字段及 `createDate`、`deviceName` 均不能为空
- **逻辑校验：** 挤出内模必须 < 挤出外模
- **逻辑校验：** 缆芯外径必须 < 护套外径

校验失败的记录将被标记为无效数据，并附带错误原因写入 `batch_process_invalid` 表。

### 3. 数据入库

程序使用 **批量提交（每 100 条 commit 一次）** 的方式写入 MySQL，所有写入均使用 `INSERT ... ON DUPLICATE KEY UPDATE` 实现幂等操作（重复运行不产生重复数据）。

涉及数据库表：

| 表名 | 说明 |
|------|------|
| `batch_process` | 有效工艺参数原始数据 |
| `batch_process_invalid` | 无效工艺参数数据（附错误原因） |
| `material_param_vector_stats` | 物料-工艺参数向量出现次数及纯度 |
| `material_param_type_count` | 物料工艺参数种类数量 + 生产次数 |
| `operator_param_stats` | 操机手-工艺参数向量纯度统计 |
| `quality_inspection_records` | 品质检验记录 |

### 4. 工艺向量统计分析

- **物料工艺向量明细统计：** 统计每个物料下各参数组合（向量）的出现次数，计算向量纯度（= 该向量出现次数 / 物料总出现次数）
- **物料工艺种类汇总：** 统计每个物料拥有多少种不同参数组合，以及总生产批次数
- **操机手工艺纯度统计：** 从备注字段中正则提取操机手姓名（支持 `主机手XXX`、`主机手:XXX`、`主机手：XXX` 等格式），统计其操作的各参数组合的批次数与纯度

### 5. 品质检验数据导入（独立模块）

- 读取文件名含 `品质检验` 的所有 `.xlsx` 文件
- 必填字段：工单号、物料品名、检查项目（任一缺失则跳过该行）
- 支持字段：物料描述、物料规格、生产日期、标准参数、检验参数、设备名称、IsOK（合格标志）、检验值、生产订单编号
- 数据入库至 `quality_inspection_records` 表，支持幂等写入

### 6. Excel 导出

- **工艺参数汇总：** 导出所有有效批次的工艺参数明细（`exportExcel`）
- **物料-工艺种类统计：** 导出每个物料的工艺参数种类数量（`exportMaterialParamTypeStats`）

---

## 运行流程

```
程序启动
  │
  ├─ [Step 1] 扫描并读取所有「工序纪录明细查询」Excel 文件
  │
  ├─ [Step 2] 按批次聚合工艺参数，多文件去重合并
  │
  ├─ [Step 3] 数据校验，拆分有效 / 无效数据
  │
  ├─ [Step 4] 有效数据入库 → batch_process
  │           无效数据入库 → batch_process_invalid
  │
  ├─ [Step 5] 物料工艺向量明细统计入库 → material_param_vector_stats
  │
  ├─ [Step 6] 物料工艺种类汇总入库 → material_param_type_count
  │
  ├─ [Step 7] 操机手工艺纯度统计入库 → operator_param_stats
  │
  ├─ [Step 8] 导出物料-工艺种类统计 Excel
  │
  ├─ [Step 9] 独立读取所有「品质检验」Excel 文件
  │
  ├─ [Step 10] 品质检验数据入库 → quality_inspection_records
  │
  └─ [完成] 关闭数据库连接池
```

---

## 快速开始

### 环境要求

- JDK 24+
- Maven 3.6+
- MySQL 8.0（本地，端口 `3306`）

### 数据库配置

在 MySQL 中创建数据库并建立所需数据表：

```sql
CREATE DATABASE process_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

数据库连接信息在 `DBUtil.java` 中配置：

```java
URL:      jdbc:mysql://localhost:3306/process_db
用户名:    root
密码:      （见 DBUtil.java）
```

> ⚠️ **注意：** 正式部署前请修改 `DBUtil.java` 中的数据库密码，避免明文暴露敏感信息。

### 数据文件准备

将原始 Excel 文件放入 `src/main/resources/` 目录：

- 工序文件命名须包含 `工序纪录明细查询` 且为 `.xlsx` 格式
- 品质检验文件命名须包含 `品质检验` 且为 `.xlsx` 格式

### 修改资源路径

在 `Main.java` 中，将 `excelDir` 修改为实际的 `resources` 目录绝对路径：

```java
String excelDir = "你的项目路径\\src\\main\\resources";
```

### 构建与运行

```bash
# 编译打包
mvn clean package

# 运行（以 Maven exec 插件为例）
mvn exec:java -Dexec.mainClass="org.example.Main"
```

---

## 类说明

| 类名 | 职责 |
|------|------|
| `Main` | 程序入口，顺序编排所有处理步骤 |
| `DBUtil` | Druid 连接池封装，提供 `getConnection()` 和 `close()` |
| `ProcessVector` | 工艺参数实体类，含字段映射、向量键生成、数据校验逻辑 |
| `ProcessVectorReader` | 扫描目录、解析 Excel、按批次聚合并去重返回 `ProcessVector` 列表 |
| `ProcessVectorWriter` | 有效/无效数据入库、向量统计入库、操机手统计入库、Excel 导出 |
| `QualityRecord` | 品质检验记录实体类 |
| `QualityReader` | 读取品质检验 Excel，过滤无效行，返回 `QualityRecord` 列表 |
| `QualityWriter` | 批量写入品质检验记录至 MySQL |

---

## 注意事项

1. **路径硬编码：** `Main.java` 中的 `excelDir` 为绝对路径，迁移环境时需手动修改。
2. **幂等性：** 所有入库操作均为 `INSERT ... ON DUPLICATE KEY UPDATE`，可重复运行，不会产生重复数据。
3. **备注解析：** 操机手姓名从备注字段中提取，若备注格式不符（不含"主机手"关键字），该记录将不参与操机手统计。
4. **数据精度：** 工艺参数使用 `BigDecimal` 存储，保证数值精度不丢失。
5. **品质检验模块独立：** 品质检验数据处理流程与工序数据完全独立，即使工序模块出现异常，品质检验模块也不受影响（但当前均在同一 try 块中，若工序步骤抛出异常则品质检验不会执行）。

---

## License

本项目为课程实践项目，仅供学习交流使用。
