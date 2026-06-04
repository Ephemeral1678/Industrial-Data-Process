# Industrial-Data-Process

> 工业生产数据采集、工艺参数统计与质量评价系统 —— 面向电缆制造工序的批次工艺参数管理与工艺向量优选平台

---

## 1. 项目简介

本项目面向电缆制造过程中的批次工序数据与品质检验数据，基于 Java + MySQL 实现对 Excel 原始数据的批量读取、清洗校验、数据库入库、工艺参数向量统计、操机手工艺一致性分析、质检合格率计算以及 TOP 工艺向量筛选。

系统以“批号 + 物料品名”为工序数据的唯一业务键，将同一批次下分散记录的多个工艺参数聚合为一个完整工艺参数向量；同时将品质检验记录与工艺向量进行关联，计算定量检验合格率、定性检验合格率和综合评分，为后续工艺参数优化与稳定生产提供数据依据。

**适用场景：**

- 多月份工序 Excel 数据集中归档；
- 工艺参数完整性与逻辑合理性校验；
- 物料维度下的工艺参数向量纯度分析；
- 操机手操作参数分布与一致性评估；
- 工艺向量与品质检验结果关联分析；
- 各物料 TOP N 推荐工艺向量筛选。

---

## 2. 技术栈

| 类别 | 技术 / 版本 |
|---|---|
| 编程语言 | Java |
| 构建工具 | Maven |
| Excel 处理 | Apache POI（`poi`、`poi-ooxml`） |
| 数据库 | MySQL |
| 数据库连接池 | Alibaba Druid |
| 日志 / 控制台输出 | `System.out` / `System.err` |

> 注：实际版本以 `pom.xml` 中配置为准。

---

## 3. 项目结构

```text
Industrial-Data-Process/
├── pom.xml
├── README.md
└── src/
    └── main/
        ├── java/org/example/
        │   ├── Main.java                         # 程序入口，负责任务流程总编排
        │   ├── DBUtil.java                       # Druid 数据库连接池工具类
        │   ├── ProcessParam.java                 # 工序参数实体类，包含字段映射、校验、向量生成、操机手提取
        │   ├── ProcessVectorReader.java          # 工序 Excel 读取器，负责扫描、解析、聚合、去重
        │   ├── ProcessVectorWriter.java          # 工序数据、无效数据、统计数据入库模块
        │   ├── Operator.java                     # 操机手工艺参数向量分布统计模块
        │   ├── QualityCheck.java                 # 品质检验实体类，包含 IsOK 复算、上下界解析、定量/定性判断
        │   ├── QualityCheckReader.java           # 品质检验 Excel 读取器
        │   ├── QualityCheckWriter.java           # 品质检验数据入库模块
        │   ├── ProcessVectorQualityPair.java     # 工艺向量与质检结果关联评分、TOP 向量保存模块
        │   └── TopVector.java                    # TOP 工艺向量辅助实体
        └── resources/
            ├── HT_工序纪录明细查询(2024年6月).xlsx
            ├── HT_工序纪录明细查询(2024年7月).xlsx
            ├── HT_工序纪录明细查询(2024年8月).xlsx
            ├── 品质检验(2024年06月).xlsx
            ├── 品质检验(2024年07月).xlsx
            └── 品质检验(2024年08月).xlsx
```

---

## 4. 核心功能

### 4.1 工序数据读取与批次聚合

`ProcessVectorReader` 负责扫描指定目录下所有文件名包含 `工序纪录明细查询` 且后缀为 `.xlsx` 的 Excel 文件，并执行以下处理：

1. 读取第一个 Sheet；
2. 校验必要列是否存在；
3. 从文件名中提取数据月份，格式为 `YYYY年M月`；
4. 仅保留目标工艺参数字段；
5. 按 `批号 + 物料品名` 聚合多行参数记录；
6. 多文件之间通过业务键去重合并。

必要列如下：

| Excel 列名 | 说明 |
|---|---|
| `批号` | 批次编号 |
| `物料品名` | 物料编码 / 物料名称 |
| `设备名称` | 生产设备名称 |
| `备注信息` | 用于提取操机手姓名 |
| `创建日期` | 工艺记录创建日期 |
| `项目名称` | 工艺参数名称 |
| `项目记录结果` | 工艺参数值 |

---

### 4.2 工艺参数字段映射

系统当前提取 9 个核心工艺参数字段，字段映射由 `ProcessParam` 中的 `FIELD_MAP` 统一维护。

| Excel 项目名称 | Java 字段 | 含义 |
|---|---|---|
| `缆芯外径（mm)` | `coreDiameter` | 缆芯外径 |
| `护套外径(mm)` | `sheathDiameter` | 护套外径 |
| `挤出内模(mm)` | `extrudeInner` | 挤出内模 |
| `挤出外模(mm)` | `extrudeOuter` | 挤出外模 |
| `螺杆速度(rpm)-(挤塑主机速度)（转/分）` | `screwSpeed` | 主机螺杆速度 |
| `螺杆速度(rpm)-(辅助挤塑速度)（转/分）` | `screwSpeedAux` | 辅助螺杆速度 |
| `螺杆电流（A）` | `screwCurrent` | 螺杆电流 |
| `生产速度（米/分）` | `productionSpeed` | 生产速度 |
| `实际生产速度（m/min）` | `actualProductionSpeed` | 实际生产速度 |

---

### 4.3 数据校验规则

`ProcessParam.validate()` 对每条聚合后的工序记录执行校验，校验失败的数据写入无效数据表。

| 校验类型 | 校验规则 | 失败原因 |
|---|---|---|
| 完整性校验 | 9 个核心工艺参数、`createDate`、`deviceName` 均不能为空 | `核心工艺参数/基础信息缺失` |
| 逻辑校验 | `extrudeInner < extrudeOuter` | `挤出内模 >= 挤出外模` |
| 逻辑校验 | `coreDiameter < sheathDiameter` | `缆芯外径 >= 护套外径` |

---

### 4.4 工艺参数向量生成

系统使用 `ProcessParam.getNewVectorKey()` 生成工艺参数向量。当前向量由以下字段按顺序拼接得到：

```text
coreDiameter_sheathDiameter_extrudeInner_extrudeOuter_screwSpeed_screwCurrent_actualProductionSpeed_deviceName
```

需要注意的是，`screwSpeedAux` 与 `productionSpeed` 参与完整性校验和原始数据入库，但当前版本未纳入 `getNewVectorKey()` 的向量拼接字段。

---

### 4.5 有效 / 无效工序数据入库

`ProcessVectorWriter` 将校验后的数据分别写入数据库：

| 数据类型 | 目标表 | 说明 |
|---|---|---|
| 有效工序数据 | `batch_process` | 保存完整且通过逻辑校验的工艺参数记录 |
| 无效工序数据 | `batch_process_invalid` | 保存校验失败记录，并记录 `error_reason` |

有效数据与无效数据均采用批量写入，每 100 条提交一次事务。写入语句使用 `INSERT ... ON DUPLICATE KEY UPDATE`，可重复执行而不产生重复业务数据。

---

### 4.6 物料工艺向量统计

系统基于 `batch_process` 表生成物料维度的工艺参数向量统计结果，并写入 `material_param_vector_stats` 表。

| 统计字段 | 含义 |
|---|---|
| `material_code` | 物料编码 / 物料品名 |
| `param_vector` | 工艺参数向量 |
| `occurrence` | 当前物料下该向量出现的不同批次数 |
| `purity` | 当前向量出现批次数 / 当前物料总批次数 |
| `quantitative_pass_rate` | 定量检验合格率，后续由质检关联模块更新 |
| `qualitative_pass_rate` | 定性检验合格率，后续由质检关联模块更新 |
| `composite_score` | 综合评分，后续由质检关联模块更新 |

同时，系统会根据 `material_param_vector_stats` 汇总生成 `material_param_type_count` 表：

| 统计字段 | 含义 |
|---|---|
| `material_code` | 物料编码 / 物料品名 |
| `param_type_count` | 当前物料对应的不同工艺向量数量 |
| `batch_count` | 当前物料累计生产批次数 |

---

### 4.7 操机手工艺参数分布统计

系统从工序记录的 `remark` 字段中提取操机手姓名，并统计不同操机手使用各工艺向量的批次数与纯度。

操机手提取规则如下：

```java
主机手[:\s]*([\u4e00-\u9fa5]+?)(?=[\s\p{Punct}]|$)
```

可识别示例：

```text
主机手张三
主机手 张三
主机手:张三
主机手：张三
```

统计结果写入 `operator_param_stats` 表。

| 字段 | 含义 |
|---|---|
| `operator_name` | 操机手姓名 |
| `param_vector` | 工艺参数向量 |
| `batch_count` | 当前操机手使用该向量的不同批次数 |
| `total_occurrence` | 当前操机手使用该向量的记录出现次数 |
| `purity` | 当前向量批次数 / 当前操机手总批次数 |

---

### 4.8 品质检验数据导入与 IsOK 复算

`QualityCheckReader` 会读取指定目录下所有 `.xlsx` 文件中的品质检验记录。当前代码未按文件名过滤 `品质检验`，因此目录中若存在非品质检验结构的 `.xlsx` 文件，需要确保表头兼容，或建议后续补充文件名过滤逻辑。

品质检验必填字段如下：

| Excel 列名 | Java 字段 | 说明 |
|---|---|---|
| `批号` | `batchNo` | 批次编号 |
| `物料品名` | `materialCode` | 物料编码 / 物料品名 |
| `检查项目` | `inspectionItem` | 检查项目 |

可选字段如下：

| Excel 列名 | Java 字段 | 说明 |
|---|---|---|
| `标准参数` | `standardParam` | 标准参数 |
| `检验参数(标准参数为数字时无需填写)` | `inspectionParam` | 检验规则表达式 |
| `IsOK` | `isOk` | 原始合格标志，仅读取，不直接作为最终结果 |
| `检验值` | `inspectionValue` | 实际检验值 |

`QualityCheck.calculateRealIsOK()` 会根据检验规则重新计算合格结果：

| 检验类型 | 规则格式 | 判断方式 |
|---|---|---|
| 定性检验 | `V=xxx` | 比较 `standardParam` 与 `xxx` 是否一致 |
| 定量区间 | `a≤V≤b` | 判断检验值是否位于闭区间 `[a,b]` |
| 定量下限 | `V≥a` | 判断检验值是否大于等于 `a` |
| 定量上限 | `V≤b` | 判断检验值是否小于等于 `b` |

最终写入 `quality_inspection_records` 表的字段包括：

```text
batch_no, material_code, inspection_item, inspection_param, is_ok, lower_bound, upper_bound
```

---

### 4.9 工艺向量与质检结果关联评分

`ProcessVectorQualityPair` 负责将有效工序数据与品质检验数据进行关联，关联键为：

```text
batch_no + "|" + material_code
```

关联成功后，系统按 `material_code + param_vector` 维度统计：

| 指标 | 计算方法 |
|---|---|
| 定量检验合格率 | 定量合格数量 / 定量检验总数量 |
| 定性检验合格率 | 定性合格数量 / 定性检验总数量 |
| 综合评分 | 定量检验合格率 × 0.5 + 定性检验合格率 × 0.5 |

计算结果回写至 `material_param_vector_stats` 表中的以下字段：

```text
quantitative_pass_rate, qualitative_pass_rate, composite_score
```

---

### 4.10 TOP N 工艺向量筛选

系统在完成综合评分计算后，按物料维度筛选 TOP N 工艺向量。当前 `Main.java` 中设置：

```java
private static final int TOP_N = 5;
```

排序规则如下：

1. 按 `material_code` 分组；
2. 组内按 `composite_score` 降序排序；
3. 若综合评分相同，则按 `occurrence` 降序排序；
4. 每个物料保留前 `TOP_N` 个工艺向量。

保存 TOP 向量前，系统会先清空 `material_top_vectors` 表，再写入最新结果。

目标表字段：

```text
material_code, param_vector, rank_num, composite_score, analysis_date
```

---

## 5. 数据库表说明

| 表名 | 说明 |
|---|---|
| `batch_process` | 有效工序参数记录表 |
| `batch_process_invalid` | 无效工序参数记录表 |
| `material_param_vector_stats` | 物料-工艺向量统计表，包含纯度与质检评分 |
| `material_param_type_count` | 物料工艺向量种类汇总表 |
| `operator_param_stats` | 操机手工艺参数向量分布统计表 |
| `quality_inspection_records` | 品质检验记录表 |
| `material_top_vectors` | 各物料 TOP N 工艺向量结果表 |

---

## 6. 程序运行流程

```text
程序启动
  │
  ├─ Step 1  扫描并读取工序 Excel 文件
  │
  ├─ Step 2  按“批号 + 物料品名”聚合工艺参数，并进行多文件去重
  │
  ├─ Step 3  执行完整性校验与逻辑校验
  │
  ├─ Step 4  有效数据写入 batch_process
  │           无效数据写入 batch_process_invalid
  │
  ├─ Step 5  统计物料-工艺向量明细，写入 material_param_vector_stats
  │
  ├─ Step 6  统计物料工艺向量种类，写入 material_param_type_count
  │
  ├─ Step 7  统计操机手工艺参数分布，写入 operator_param_stats
  │
  ├─ Step 8  读取品质检验 Excel 数据
  │
  ├─ Step 9  复算品质检验 IsOK，并写入 quality_inspection_records
  │
  ├─ Step 10 关联工艺向量与质检结果，更新定量/定性合格率和综合评分
  │
  ├─ Step 11 筛选并保存各物料 TOP 5 工艺向量
  │
  └─ Step 12 关闭数据库连接池，程序结束
```

---

## 7. 快速开始

### 7.1 环境要求

- JDK 版本与 `pom.xml` 保持一致；
- Maven 3.6+；
- MySQL；
- 本地数据库端口默认为 `3306`。

### 7.2 创建数据库

```sql
CREATE DATABASE process_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

### 7.3 配置数据库连接

数据库连接配置位于 `DBUtil.java`：

```java
dataSource.setUrl("jdbc:mysql://localhost:3306/process_db?useUnicode=true&characterEncoding=utf8&useSSL=false&serverTimezone=Asia/Shanghai");
dataSource.setUsername("root");
dataSource.setPassword("请修改为本机数据库密码");
```

> 安全说明：请勿将真实数据库密码提交至公开仓库。建议将数据库账号、密码迁移至配置文件、环境变量或本地私有配置中。

### 7.4 准备 Excel 文件

将原始 Excel 文件放入 `src/main/resources/` 目录，建议按以下规则命名：

```text
HT_工序纪录明细查询(2024年6月).xlsx
品质检验(2024年06月).xlsx
```

工序文件必须包含 `工序纪录明细查询`，否则不会被 `ProcessVectorReader` 读取。

### 7.5 修改资源目录路径

当前 `Main.java` 中使用绝对路径：

```java
String excelDir = "D:\\javapro\\Industrial-Data-Process\\src\\main\\resources";
```

在其他电脑或部署环境运行时，需要修改为本机项目的 `resources` 目录路径。

### 7.6 构建与运行

```bash
# 编译项目
mvn clean package

# 运行主程序
mvn exec:java -Dexec.mainClass="org.example.Main"
```

---

## 8. 类职责说明

| 类名 | 主要职责 |
|---|---|
| `Main` | 程序入口，顺序编排工序读取、校验、入库、统计、质检关联和 TOP 向量保存流程 |
| `DBUtil` | 封装 Druid 数据源，提供数据库连接获取与连接池关闭方法 |
| `ProcessParam` | 工序参数实体类，负责字段映射、业务唯一键生成、工艺向量生成、数据校验、操机手提取 |
| `ProcessVectorReader` | 扫描并解析工序 Excel 文件，按批次聚合工艺参数并去重 |
| `ProcessVectorWriter` | 写入有效 / 无效工序数据，生成物料工艺统计和操机手统计 |
| `Operator` | 根据有效工序数据计算操机手-工艺向量分布 |
| `QualityCheck` | 品质检验实体类，负责检验值解析、IsOK 复算、上下界解析、定量 / 定性判断 |
| `QualityCheckReader` | 读取品质检验 Excel 文件，提取可入库质检记录 |
| `QualityCheckWriter` | 将质检记录批量写入 MySQL |
| `ProcessVectorQualityPair` | 将工艺向量与质检结果关联，计算合格率、综合评分并保存 TOP 工艺向量 |
| `TopVector` | TOP 工艺向量辅助实体 |

---

## 9. 注意事项与改进建议

1. **数据库密码不应硬编码。** 当前数据库密码配置在 `DBUtil.java` 中，建议改为环境变量或外部配置文件。
2. **资源目录路径当前为绝对路径。** 建议改为相对路径或通过命令行参数传入。
3. **品质检验读取器当前未按文件名过滤。** `QualityCheckReader` 会读取目录下所有 `.xlsx` 文件，建议增加 `name.contains("品质检验")` 过滤条件，避免误读工序文件。
4. **质检数据写入当前未使用幂等更新。** `QualityCheckWriter` 当前为普通 `INSERT`，若重复运行且数据库存在唯一约束，可能产生重复数据或插入失败；建议补充唯一键和 `ON DUPLICATE KEY UPDATE`。
5. **TOP 向量保存会清空旧结果。** `saveTopVectorsToDB()` 每次执行前会 `TRUNCATE TABLE material_top_vectors`，适合保存最新分析结果，不适合保留历史快照。
6. **工艺向量字段需与业务口径保持一致。** 当前向量未包含 `screwSpeedAux` 与 `productionSpeed`，若业务要求完整 9 维参数向量，应同步修改 `getNewVectorKey()` 与 SQL 中的 `CONCAT(...)`。
7. **定量 / 定性综合评分权重当前固定为 0.5 / 0.5。** 如需适应不同检验项目重要性，可将权重改为配置项。

---

## 10. License

本项目为课程实践项目，仅供学习、实验报告撰写与课程交流使用。
