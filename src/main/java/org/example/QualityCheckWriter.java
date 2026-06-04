package org.example;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

public class QualityCheckWriter {

    private static final String INSERT_SQL =
            "INSERT INTO quality_inspection_records ("
                    + "batch_no, material_code, inspection_item, inspection_param, "
                    + "is_ok, lower_bound, upper_bound"
                    + ") VALUES (?, ?, ?, ?, ?, ?, ?)";

    public void saveToMySQL(List<QualityCheck> list) throws SQLException {
        if (list == null || list.isEmpty()) {
            return;
        }

        try (Connection conn = DBUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_SQL)) {

            conn.setAutoCommit(false);

            for (QualityCheck qr : list) {
                ps.setString(1, qr.batchNo);
                ps.setString(2, qr.materialCode);
                ps.setString(3, qr.inspectionItem);
                ps.setString(4, qr.inspectionParam);

                Boolean realIsOK = qr.calculateRealIsOK();

                if (realIsOK != null) {
                    ps.setBoolean(5, realIsOK);
                } else {
                    ps.setNull(5, java.sql.Types.BOOLEAN);
                }

                Double[] bounds = QualityCheck.parseBounds(qr.inspectionParam);

                if (bounds[0] != null) {
                    ps.setDouble(6, bounds[0]);
                } else {
                    ps.setNull(6, java.sql.Types.DOUBLE);
                }

                if (bounds[1] != null) {
                    ps.setDouble(7, bounds[1]);
                } else {
                    ps.setNull(7, java.sql.Types.DOUBLE);
                }

                ps.addBatch();
            }

            ps.executeBatch();
            conn.commit();
        }
    }
}