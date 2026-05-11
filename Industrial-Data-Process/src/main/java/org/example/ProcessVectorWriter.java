package org.example;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.*;

public class ProcessVectorWriter {

    // ===== 有效数据SQL =====
    private static final String UPSERT_SQL =
            "INSERT INTO batch_process (" +
                    "batch_no, material_code, data_month, create_date, device_name, remark, core_diameter, sheath_diameter, " +
                    "extrude_inner, extrude_outer, screw_speed, screw_speed_aux, " +
                    "screw_current, production_speed, actual_production_speed, occurrence) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1) " +
                    "ON DUPLICATE KEY UPDATE " +
                    "occurrence = occurrence + 1";

    // ===== 无效数据SQL =====
    private static final String UPSERT_INVALID_SQL =
            "INSERT INTO batch_process_invalid (" +
                    "batch_no, material_code, data_month, create_date, device_name, remark, " +
                    "core_diameter, sheath_diameter, extrude_inner, extrude_outer, " +
                    "screw_speed, screw_speed_aux, screw_current, production_speed, actual_production_speed, error_reason) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                    "ON DUPLICATE KEY UPDATE " +
                    "data_month=VALUES(data_month), create_date=VALUES(create_date), device_name=VALUES(device_name), remark=VALUES(remark), " +
                    "core_diameter=VALUES(core_diameter), sheath_diameter=VALUES(sheath_diameter), extrude_inner=VALUES(extrude_inner), " +
                    "extrude_outer=VALUES(extrude_outer), screw_speed=VALUES(screw_speed), screw_speed_aux=VALUES(screw_speed_aux), " +
                    "screw_current=VALUES(screw_current), production_speed=VALUES(production_speed), actual_production_speed=VALUES(actual_production_speed), " +
                    "error_reason=VALUES(error_reason)";

    // ===== 工艺向量明细表SQL =====
    private static final String INSERT_VECTOR_STAT_SQL =
            "INSERT INTO material_param_vector_stats " +
                    "(material_code, param_vector, occurrence, purity) " +
                    "VALUES (?, ?, ?, ?) " +
                    "ON DUPLICATE KEY UPDATE occurrence = VALUES(occurrence), purity = VALUES(purity)";

    // ===== 工艺种类汇总表SQL =====
    private static final String INSERT_TYPE_COUNT_SQL =
            "INSERT INTO material_param_type_count " +
                    "(material_code, param_type_count, batch_count) " +
                    "VALUES (?, ?, ?) " +
                    "ON DUPLICATE KEY UPDATE param_type_count = ?, batch_count = ?";

    private static final String sql = "INSERT INTO operator_param_stats " +
            "(operator_name, param_vector, batch_count, total_occurrence, purity) " +
            "VALUES (?, ?, ?, ?, ?) " +
            "ON DUPLICATE KEY UPDATE " +
            "batch_count = ?, total_occurrence = ?, purity = ?";

    // ======================== 公共参数设置 ========================
    private void setPSParams(PreparedStatement ps, ProcessVector d, boolean includeErrorReason) throws SQLException {
        int i = 1;
        ps.setString(i++, d.batchNo);
        ps.setString(i++, d.materialCode);
        ps.setString(i++, d.dataMonth);
        ps.setString(i++, d.createDate);
        ps.setString(i++, d.deviceName);
        ps.setString(i++, d.remark); // JDBC自动处理null值，remark允许为空

        setDecimal(ps, i++, d.coreDiameter);
        setDecimal(ps, i++, d.sheathDiameter);
        setDecimal(ps, i++, d.extrudeInner);
        setDecimal(ps, i++, d.extrudeOuter);
        setDecimal(ps, i++, d.screwSpeed);
        setDecimal(ps, i++, d.screwSpeedAux);
        setDecimal(ps, i++, d.screwCurrent);
        setDecimal(ps, i++, d.productionSpeed);
        setDecimal(ps, i++, d.actualProductionSpeed);
        if (includeErrorReason) {
            ps.setString(i++, d.getErrorReason());
        }
    }

    // ======================== 保存有效数据 ========================
    public int saveValidToMySQL(List<ProcessVector> dataList) throws SQLException {
        if (dataList.isEmpty()) {
            System.out.println("  无有效数据可入库，跳过");
            return 0;
        }

        int count = 0;
        try (Connection conn = DBUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPSERT_SQL)) {

            conn.setAutoCommit(false);

            for (ProcessVector d : dataList) {
                setPSParams(ps, d, false);
                ps.addBatch();
                count++;

                if (count % 100 == 0) {
                    ps.executeBatch();
                    conn.commit();
                }
            }

            ps.executeBatch();
            conn.commit();
            conn.setAutoCommit(true);
        }
        return count;
    }

    // ======================== 保存无效数据 ========================
    public int saveInvalidToMySQL(List<ProcessVector> invalidDataList) throws SQLException {
        if (invalidDataList.isEmpty()) {
            System.out.println("  无无效数据可入库，跳过");
            return 0;
        }

        int count = 0;
        try (Connection conn = DBUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPSERT_INVALID_SQL)) {

            conn.setAutoCommit(false);

            for (ProcessVector d : invalidDataList) {
                setPSParams(ps, d, true);
                ps.addBatch();
                count++;

                if (count % 100 == 0) {
                    ps.executeBatch();
                    conn.commit();
                }
            }

            ps.executeBatch();
            conn.commit();
            conn.setAutoCommit(true);
        }
        return count;
    }

    // 保存工艺向量明细
    public void saveMaterialVectorStatsToDB(List<ProcessVector> validData) throws SQLException {
        // 1. 按物料统计：新工艺向量（含设备名称）→ 出现次数
        Map<String, Map<String, Integer>> vectorCountMap = new LinkedHashMap<>();
        // 2. 新增：按物料统计【总出现次数】（所有向量次数之和）
        Map<String, Integer> materialTotalOccurrence = new HashMap<>();

        // 第一步：统计每个物料下，各向量的出现次数
        for (ProcessVector dp : validData) {
            String material = dp.materialCode;
            String vectorKey = dp.getNewVectorKey();

            // 记录向量出现次数
            vectorCountMap.computeIfAbsent(material, k -> new LinkedHashMap<>())
                    .put(vectorKey, vectorCountMap.get(material).getOrDefault(vectorKey, 0) + 1);
        }

        // 第二步：计算每个物料的【总出现次数】（所有向量次数之和）
        for (String material : vectorCountMap.keySet()) {
            Map<String, Integer> countMap = vectorCountMap.get(material);
            int total = countMap.values().stream().mapToInt(Integer::intValue).sum();
            materialTotalOccurrence.put(material, total);
        }

        // 第三步：写入数据库，纯度计算逻辑
        try (Connection conn = DBUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_VECTOR_STAT_SQL)) {

            conn.setAutoCommit(false);
            int batch = 0;

            for (String material : vectorCountMap.keySet()) {
                Map<String, Integer> countMap = vectorCountMap.get(material);
                int totalOccurrence = materialTotalOccurrence.get(material);

                for (Map.Entry<String, Integer> entry : countMap.entrySet()) {
                    String vectorKey = entry.getKey();
                    int occurrence = entry.getValue();

                    double purity = (double) occurrence / totalOccurrence;

                    // 设置参数（和SQL匹配，4个参数）
                    ps.setString(1, material);
                    ps.setString(2, vectorKey);
                    ps.setInt(3, occurrence);
                    ps.setDouble(4, purity);

                    ps.addBatch();
                    if (++batch % 100 == 0) {
                        ps.executeBatch();
                        conn.commit();
                    }
                }
            }

            ps.executeBatch();
            conn.commit();
            System.out.println("✅ 修正后的工艺向量纯度已写入数据库");
        }
    }

    // ======================== 保存工艺种类汇总到数据库 ========================
    /**
     * 统计并保存：物料工艺参数种类数量 + 物料生产次数（唯一批号数量）
     */
    public void saveVectorCountToDB(List<ProcessVector> validData) throws SQLException {
        // 统计 每个物料 → 工艺参数种类数量
        Map<String, Integer> typeCountMap = new LinkedHashMap<>();
        // 统计 每个物料 → 唯一批号集合（用于计算生产次数）
        Map<String, Set<String>> materialBatchMap = new HashMap<>();
        Set<String> countedVector = new HashSet<>();

        for (ProcessVector dp : validData) {
            String material = dp.materialCode;
            String batchNo = dp.batchNo;

            // 1. 原有逻辑：统计工艺参数种类（去重向量）
            String materialVectorKey = dp.getMaterialParamVectorKey();
            if (!countedVector.contains(materialVectorKey)) {
                countedVector.add(materialVectorKey);
                typeCountMap.put(material, typeCountMap.getOrDefault(material, 0) + 1);
            }

            // ======================================================================
            // 统计【生产次数=唯一批号数量】
            // 用Set自动去重，同一个批号只存一次
            materialBatchMap.computeIfAbsent(material, k -> new HashSet<>()).add(batchNo);
            // ======================================================================
        }

        try (Connection conn = DBUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_TYPE_COUNT_SQL)) {

            conn.setAutoCommit(false);
            int batch = 0;

            for (String material : typeCountMap.keySet()) {
                int typeCount = typeCountMap.get(material);
                // ======================================================================
                // 🔥🔥🔥 生产次数 = 去重后的批号集合大小
                int batchCount = materialBatchMap.get(material).size();
                // ======================================================================

                // 设置SQL参数
                ps.setString(1, material);
                ps.setInt(2, typeCount);
                ps.setInt(3, batchCount);
                ps.setInt(4, typeCount);
                ps.setInt(5, batchCount);

                ps.addBatch();
                if (++batch % 100 == 0) {
                    ps.executeBatch();
                    conn.commit();
                }
            }

            ps.executeBatch();
            conn.commit();
            System.out.println("✅ 物料工艺种类数 + 生产次数 统计完成");
        }
    }

    // ===================== 操机手工艺参数纯度统计 入库 =====================
    public void saveOperatorParamStatsToDB(List<ProcessVector> validData) throws SQLException {
        // 1. 操机手 → 向量 → 唯一批号集合（统计生产次数）
        Map<String, Map<String, Set<String>>> operatorVectorBatchMap = new HashMap<>();
        // 2. 操机手 → 向量 → 总出现次数
        Map<String, Map<String, Integer>> operatorVectorCountMap = new HashMap<>();

        // 第一步：数据分组统计
        for (ProcessVector dp : validData) {
            String operator = dp.getOperatorName();
            // 无操机手则跳过
            if (operator == null) continue;

            String vectorKey = dp.getNewVectorKey();
            String batchNo = dp.batchNo;

            // 统计生产次数（唯一批号）
            operatorVectorBatchMap.computeIfAbsent(operator, k -> new HashMap<>())
                    .computeIfAbsent(vectorKey, k -> new HashSet<>())
                    .add(batchNo);
            // 统计总出现次数
            operatorVectorCountMap.computeIfAbsent(operator, k -> new HashMap<>())
                    .put(vectorKey, operatorVectorCountMap.get(operator).getOrDefault(vectorKey, 0) + 1);
        }

        // 第二步：计算每个操机手的总生产次数（纯度分母）
        Map<String, Integer> operatorTotalBatchCount = new HashMap<>();
        for (String operator : operatorVectorBatchMap.keySet()) {
            int total = operatorVectorBatchMap.get(operator).values().stream()
                    .mapToInt(Set::size)
                    .sum();
            operatorTotalBatchCount.put(operator, total);
        }

        // 第三步：写入数据库
        try (Connection conn = DBUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            conn.setAutoCommit(false);
            int batch = 0;

            for (String operator : operatorVectorBatchMap.keySet()) {
                int totalBatch = operatorTotalBatchCount.get(operator);
                Map<String, Set<String>> vectorBatchMap = operatorVectorBatchMap.get(operator);
                Map<String, Integer> vectorCountMap = operatorVectorCountMap.get(operator);

                for (String vector : vectorBatchMap.keySet()) {
                    int batchCount = vectorBatchMap.get(vector).size();
                    int occurrence = vectorCountMap.get(vector);
                    // 核心：操机手纯度 = 向量生产次数 / 操机手总生产次数
                    double purity = (double) batchCount / totalBatch;

                    // 设置参数
                    ps.setString(1, operator);
                    ps.setString(2, vector);
                    ps.setInt(3, batchCount);
                    ps.setInt(4, occurrence);
                    ps.setDouble(5, purity);
                    ps.setInt(6, batchCount);
                    ps.setInt(7, occurrence);
                    ps.setDouble(8, purity);

                    ps.addBatch();
                    if (++batch % 100 == 0) {
                        ps.executeBatch();
                        conn.commit();
                    }
                }
            }

            ps.executeBatch();
            conn.commit();
            System.out.println("✅ 操机手工艺参数纯度统计完成！");
        }
    }

    // ======================== 导出汇总Excel ========================
    private static final String[] HEADERS = {
            "数据月份", "批号", "物料品名",
            "缆芯外径(mm)", "护套外径(mm)", "挤出内模(mm)", "挤出外模(mm)",
            "螺杆速度(主机)", "螺杆速度(辅助)", "螺杆电流(A)",
            "生产速度(米/分)", "实际生产速度(m/min)", "出现次数"
    };

    public void exportExcel(List<ProcessVector> dataList, String outputPath) throws IOException {
        if (dataList.isEmpty()) {
            System.out.println("  无数据可导出，跳过");
            return;
        }

        try (Workbook wb = new XSSFWorkbook();
             FileOutputStream fos = new FileOutputStream(outputPath)) {

            Sheet sheet = wb.createSheet("工艺参数汇总");
            Row header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                header.createCell(i).setCellValue(HEADERS[i]);
            }

            int rowNum = 1;
            for (ProcessVector d : dataList) {
                Row row = sheet.createRow(rowNum++);
                row.createCell(0).setCellValue(d.createDate);
                row.createCell(1).setCellValue(d.batchNo);
                row.createCell(2).setCellValue(d.materialCode);
                writeBigDecimalToCell(row, 3, d.coreDiameter);
                writeBigDecimalToCell(row, 4, d.sheathDiameter);
                writeBigDecimalToCell(row, 5, d.extrudeInner);
                writeBigDecimalToCell(row, 6, d.extrudeOuter);
                writeBigDecimalToCell(row, 7, d.screwSpeed);
                writeBigDecimalToCell(row, 8, d.screwSpeedAux);
                writeBigDecimalToCell(row, 9, d.screwCurrent);
                writeBigDecimalToCell(row, 10, d.productionSpeed);
                writeBigDecimalToCell(row, 11, d.actualProductionSpeed);
                row.createCell(12).setCellValue(1);
            }

            for (int i = 0; i < HEADERS.length; i++) sheet.autoSizeColumn(i);
            wb.write(fos);
        }
    }

    // ======================== 导出物料工艺种类统计Excel ========================
    public void exportMaterialParamTypeStats(
            List<ProcessVector> list,
            String outputPath
    ) throws IOException {

        try (Workbook wb = new XSSFWorkbook();
             FileOutputStream fos = new FileOutputStream(outputPath)) {

            Sheet sheet = wb.createSheet("物料-工艺种类统计");
            int row = 0;

            Row header = sheet.createRow(row++);
            header.createCell(0).setCellValue("物料品名");
            header.createCell(1).setCellValue("工艺参数种类数量");

            Map<String, Integer> typeCount = new LinkedHashMap<>();
            Set<String> counted = new HashSet<>();

            for (ProcessVector dp : list) {
                String key = dp.getMaterialParamVectorKey();
                if (!counted.contains(key)) {
                    counted.add(key);
                    typeCount.put(dp.materialCode, typeCount.getOrDefault(dp.materialCode, 0) + 1);
                }
            }

            for (Map.Entry<String, Integer> entry : typeCount.entrySet()) {
                Row r = sheet.createRow(row++);
                r.createCell(0).setCellValue(entry.getKey());
                r.createCell(1).setCellValue(entry.getValue());
            }

            sheet.autoSizeColumn(0);
            sheet.autoSizeColumn(1);
            wb.write(fos);
        }
    }

    // ======================== 工具方法 ========================
    //处理 BigDecimal 类型、防止空值报错
    private void setDecimal(PreparedStatement ps, int idx, BigDecimal val) throws SQLException {
        if (val != null) ps.setBigDecimal(idx, val);
        else ps.setNull(idx, java.sql.Types.DECIMAL);
    }

    //把 BigDecimal 转成 double 写入、空值留空，并且把字符串转换为 double 用于比较
    private void writeBigDecimalToCell(Row row, int col, BigDecimal val) {
        Cell cell = row.createCell(col);
        if (val != null) cell.setCellValue(val.doubleValue());
        else cell.setCellValue("");
    }
}