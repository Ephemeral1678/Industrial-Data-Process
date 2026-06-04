package org.example;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

public class ProcessVectorWriter {

    private static final int BATCH_SIZE = 100;

    // ======================== 有效数据入库 SQL ========================
    private static final String INSERT_VALID_SQL =
            "INSERT INTO batch_process (" +
                    "batch_no, material_code, data_month, create_date, device_name, remark, " +
                    "core_diameter, sheath_diameter, extrude_inner, extrude_outer, " +
                    "screw_speed, screw_speed_aux, screw_current, production_speed, actual_production_speed, operator_name) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                    "ON DUPLICATE KEY UPDATE " +
                    "data_month = VALUES(data_month), " +
                    "create_date = VALUES(create_date), " +
                    "device_name = VALUES(device_name), " +
                    "remark = VALUES(remark), " +
                    "core_diameter = VALUES(core_diameter), " +
                    "sheath_diameter = VALUES(sheath_diameter), " +
                    "extrude_inner = VALUES(extrude_inner), " +
                    "extrude_outer = VALUES(extrude_outer), " +
                    "screw_speed = VALUES(screw_speed), " +
                    "screw_speed_aux = VALUES(screw_speed_aux), " +
                    "screw_current = VALUES(screw_current), " +
                    "production_speed = VALUES(production_speed), " +
                    "actual_production_speed = VALUES(actual_production_speed), " +
                    "operator_name = VALUES(operator_name)";

    // ======================== 无效数据入库 SQL ========================
    private static final String INSERT_INVALID_SQL =
            "INSERT INTO batch_process_invalid (" +
                    "batch_no, material_code, data_month, create_date, device_name, remark, " +
                    "core_diameter, sheath_diameter, extrude_inner, extrude_outer, " +
                    "screw_speed, screw_speed_aux, screw_current, production_speed, actual_production_speed, operator_name, error_reason) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                    "ON DUPLICATE KEY UPDATE " +
                    "data_month = VALUES(data_month), " +
                    "create_date = VALUES(create_date), " +
                    "device_name = VALUES(device_name), " +
                    "remark = VALUES(remark), " +
                    "core_diameter = VALUES(core_diameter), " +
                    "sheath_diameter = VALUES(sheath_diameter), " +
                    "extrude_inner = VALUES(extrude_inner), " +
                    "extrude_outer = VALUES(extrude_outer), " +
                    "screw_speed = VALUES(screw_speed), " +
                    "screw_speed_aux = VALUES(screw_speed_aux), " +
                    "screw_current = VALUES(screw_current), " +
                    "production_speed = VALUES(production_speed), " +
                    "actual_production_speed = VALUES(actual_production_speed), " +
                    "operator_name = VALUES(operator_name), " +
                    "error_reason = VALUES(error_reason)";

    // ======================== 物料工艺向量明细统计 SQL ========================
    private static final String INSERT_VECTOR_STAT_SQL =
            "INSERT INTO material_param_vector_stats " +
                    "(material_code, param_vector, occurrence, purity, quantitative_pass_rate, qualitative_pass_rate, composite_score) " +
                    "SELECT t.material_code, t.param_vector, t.occurrence, t.occurrence / m.total_occurrence, NULL, NULL, NULL " +
                    "FROM ( " +
                    "    SELECT material_code, " +
                    "           CONCAT(IFNULL(core_diameter, ''), '_', IFNULL(sheath_diameter, ''), '_', " +
                    "                  IFNULL(extrude_inner, ''), '_', IFNULL(extrude_outer, ''), '_', " +
                    "                  IFNULL(screw_speed, ''), '_', IFNULL(screw_current, ''), '_', " +
                    "                  IFNULL(actual_production_speed, ''), '_', IFNULL(device_name, '')) AS param_vector, " +
                    "           COUNT(DISTINCT batch_no) AS occurrence " +
                    "    FROM batch_process " +
                    "    WHERE material_code IS NOT NULL AND batch_no IS NOT NULL " +
                    "    GROUP BY material_code, " +
                    "             CONCAT(IFNULL(core_diameter, ''), '_', IFNULL(sheath_diameter, ''), '_', " +
                    "                    IFNULL(extrude_inner, ''), '_', IFNULL(extrude_outer, ''), '_', " +
                    "                    IFNULL(screw_speed, ''), '_', IFNULL(screw_current, ''), '_', " +
                    "                    IFNULL(actual_production_speed, ''), '_', IFNULL(device_name, '')) " +
                    ") t " +
                    "JOIN ( " +
                    "    SELECT material_code, COUNT(DISTINCT batch_no) AS total_occurrence " +
                    "    FROM batch_process " +
                    "    WHERE material_code IS NOT NULL AND batch_no IS NOT NULL " +
                    "    GROUP BY material_code " +
                    ") m ON t.material_code = m.material_code " +
                    "ON DUPLICATE KEY UPDATE " +
                    "occurrence = VALUES(occurrence), " +
                    "purity = VALUES(purity)";

    // ======================== 物料工艺种类汇总 SQL ========================
    private static final String INSERT_TYPE_COUNT_SQL =
            "INSERT INTO material_param_type_count " +
                    "(material_code, param_type_count, batch_count) " +
                    "SELECT material_code, " +
                    "       COUNT(param_vector) AS param_type_count, " +
                    "       SUM(occurrence) AS batch_count " +
                    "FROM material_param_vector_stats " +
                    "GROUP BY material_code " +
                    "ON DUPLICATE KEY UPDATE " +
                    "param_type_count = VALUES(param_type_count), " +
                    "batch_count = VALUES(batch_count)";

    // ======================== 操机手统计 SQL ========================
    private static final String OPERATOR_PARAM_STATS =
            "INSERT INTO operator_param_stats " +
                    "(operator_name, param_vector, batch_count, total_occurrence, purity) " +
                    "VALUES (?, ?, ?, ?, ?) " +
                    "ON DUPLICATE KEY UPDATE " +
                    "batch_count = VALUES(batch_count), " +
                    "total_occurrence = VALUES(total_occurrence), " +
                    "purity = VALUES(purity)";

    @FunctionalInterface
    private interface BatchSetter<T> {
        void set(PreparedStatement ps, T data) throws SQLException;
    }

    // ======================== 保存有效数据 ========================
    public int saveValidToMySQL(List<ProcessParam> dataList) throws SQLException {
        int count = executeBatch(dataList, INSERT_VALID_SQL, this::setValidParams, "  无有效数据可入库，跳过");
        System.out.println("  实际插入/更新记录数: " + count);
        return count;
    }

    // ======================== 保存无效数据 ========================
    public int saveInvalidToMySQL(List<ProcessParam> invalidDataList) throws SQLException {
        return executeBatch(invalidDataList, INSERT_INVALID_SQL, this::setInvalidParams, "  无无效数据可入库，跳过");
    }

    // ======================== 保存物料工艺统计 ========================
    public void saveMaterialProcessStatsToDB() throws SQLException {
        try (Connection conn = DBUtil.getConnection()) {
            conn.setAutoCommit(false);

            try (PreparedStatement vectorPs = conn.prepareStatement(INSERT_VECTOR_STAT_SQL);
                 PreparedStatement typePs = conn.prepareStatement(INSERT_TYPE_COUNT_SQL)) {

                int vectorCount = vectorPs.executeUpdate();
                int typeCount = typePs.executeUpdate();

                conn.commit();

                System.out.println("✅ 物料工艺向量统计完成，影响记录数：" + vectorCount);
                System.out.println("✅ 物料工艺种类汇总完成，影响记录数：" + typeCount);

            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    // ======================== 保存操机手统计 ========================
    public void saveOperatorParamStatsToDB(List<ProcessParam> validData) throws SQLException {
        List<Operator> statsList = Operator.calculateOperatorParamStats(validData);

        int count = executeBatch(statsList, OPERATOR_PARAM_STATS, (ps, stat) -> {
            ps.setString(1, stat.operatorName);
            ps.setString(2, stat.paramVector);
            ps.setInt(3, stat.batchCount);
            ps.setInt(4, stat.totalOccurrence);
            ps.setDouble(5, stat.purity);
        }, "  无操机手工艺参数统计数据可入库，跳过");

        if (count > 0) {
            System.out.println("✅ 操机手工艺参数纯度统计完成，共处理 " + count + " 条记录");
        }
    }

    // ======================== 批量执行工具方法 ========================
    private <T> int executeBatch(
            List<T> dataList,
            String sql,
            BatchSetter<T> setter,
            String emptyMessage
    ) throws SQLException {

        if (dataList == null || dataList.isEmpty()) {
            System.out.println(emptyMessage);
            return 0;
        }

        try (Connection conn = DBUtil.getConnection()) {
            conn.setAutoCommit(false);

            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                int count = 0;

                for (T data : dataList) {
                    setter.set(ps, data);
                    ps.addBatch();

                    if (++count % BATCH_SIZE == 0) {
                        ps.executeBatch();
                        conn.commit();
                    }
                }

                ps.executeBatch();
                conn.commit();

                return count;

            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    // ======================== 有效数据参数设置 ========================
    private void setValidParams(PreparedStatement ps, ProcessParam d) throws SQLException {
        setProcessParams(ps, d, false);
    }

    // ======================== 无效数据参数设置 ========================
    private void setInvalidParams(PreparedStatement ps, ProcessParam d) throws SQLException {
        setProcessParams(ps, d, true);
    }

    // ======================== 公共参数设置 ========================
    private void setProcessParams(PreparedStatement ps, ProcessParam d, boolean includeErrorReason) throws SQLException {
        int i = 1;

        ps.setString(i++, d.batchNo);
        ps.setString(i++, d.materialNo);
        ps.setString(i++, d.dataMonth);
        ps.setString(i++, d.createDate);
        ps.setString(i++, d.deviceName);
        ps.setString(i++, d.remark);

        setDecimal(ps, i++, d.coreDiameter);
        setDecimal(ps, i++, d.sheathDiameter);
        setDecimal(ps, i++, d.extrudeInner);
        setDecimal(ps, i++, d.extrudeOuter);
        setDecimal(ps, i++, d.screwSpeed);
        setDecimal(ps, i++, d.screwSpeedAux);
        setDecimal(ps, i++, d.screwCurrent);
        setDecimal(ps, i++, d.productionSpeed);
        setDecimal(ps, i++, d.actualProductionSpeed);

        ps.setString(i++, d.getOperatorName());

        if (includeErrorReason) {
            ps.setString(i, d.getErrorReason());
        }
    }

    private void setDecimal(PreparedStatement ps, int idx, BigDecimal val) throws SQLException {
        if (val == null) {
            ps.setNull(idx, java.sql.Types.DECIMAL);
        } else {
            ps.setBigDecimal(idx, val);
        }
    }
}