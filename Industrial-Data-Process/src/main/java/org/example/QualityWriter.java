package org.example;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

public class QualityWriter {

    // 插入SQL（支持重复数据更新）
    private static final String UPSERT_SQL =
            "INSERT INTO quality_inspection_records (" +
                    "work_order_no, material_code, material_desc, material_spec, production_date, " +
                    "inspection_item, standard_param, inspection_param, device_name, is_ok, " +
                    "inspection_value, production_order_no) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                    "ON DUPLICATE KEY UPDATE " +
                    "material_desc=VALUES(material_desc), material_spec=VALUES(material_spec), production_date=VALUES(production_date), " +
                    "standard_param=VALUES(standard_param), inspection_param=VALUES(inspection_param), is_ok=VALUES(is_ok), " +
                    "inspection_value=VALUES(inspection_value), production_order_no=VALUES(production_order_no)";

    /**
     * 批量写入品质检验数据
     */
    public int saveToMySQL(List<QualityRecord> records) throws SQLException {
        if (records.isEmpty()) {
            System.out.println("无品质检验数据可入库");
            return 0;
        }

        int count = 0;
        try (Connection conn = DBUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPSERT_SQL)) {

            conn.setAutoCommit(false);
            for (QualityRecord r : records) {
                setPSParams(ps, r);
                ps.addBatch();
                count++;
                if (count % 100 == 0) {
                    ps.executeBatch();
                    conn.commit();
                }
            }
            ps.executeBatch();
            conn.commit();
        }
        System.out.println("✅ 品质检验数据入库完成：" + count + " 条");
        return count;
    }

    // 设置SQL参数（直接访问公有字段）
    private void setPSParams(PreparedStatement ps, QualityRecord r) throws SQLException {
        ps.setString(1, r.workOrderNo);
        ps.setString(2, r.materialCode);
        ps.setString(3, r.materialDesc);
        ps.setString(4, r.materialSpec);
        ps.setString(5, r.productionDate);
        ps.setString(6, r.inspectionItem);
        ps.setString(7, r.standardParam);
        ps.setString(8, r.inspectionParam);
        ps.setString(9, r.deviceName);
        ps.setObject(10, r.isOk);
        ps.setString(11, r.inspectionValue);
        ps.setString(12, r.productionOrderNo);
    }
}