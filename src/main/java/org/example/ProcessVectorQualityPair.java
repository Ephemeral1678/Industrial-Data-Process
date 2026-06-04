package org.example;

import java.sql.*;
import java.util.*;

public class ProcessVectorQualityPair {

    public void calculateAndUpdateStats(Connection conn, List<ProcessParam> validData) throws SQLException {
        if (validData == null || validData.isEmpty()) {
            System.out.println("   ⚠️ 无有效工艺向量数据，跳过质检统计");
            return;
        }

        // 1. 构建 batch_no + material_code -> param_vector 的映射
        Map<String, String> batchToVectorMap = new HashMap<>();
        for (ProcessParam pv : validData) {
            String key = pv.batchNo + "|" + pv.materialNo;
            String vectorKey = pv.getNewVectorKey();
            batchToVectorMap.put(key, vectorKey);
        }

        System.out.println("   有效批次数量: " + batchToVectorMap.size());
        // 2. 查询质检记录并关联到工艺向量
        String sql =
                "SELECT " +
                        "  qi.batch_no, " +
                        "  qi.material_code, " +
                        "  qi.inspection_param, " +
                        "  qi.is_ok " +
                        "FROM quality_inspection_records qi " +
                        "WHERE qi.is_ok IS NOT NULL";

        // 统计映射：物料|向量 -> {定量通过, 定量总数, 定性通过, 定性总数}
        Map<String, int[]> statsMap = new HashMap<>();
        int totalMatched = 0;
        int unmatchedCount = 0;

        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                String batchNo = rs.getString("batch_no");
                String materialCode = rs.getString("material_code");
                String inspectionParam = rs.getString("inspection_param");
                boolean isOk = rs.getBoolean("is_ok");

                String key = batchNo + "|" + materialCode;
                String paramVector = batchToVectorMap.get(key);

                if (paramVector == null) {
                    unmatchedCount++;
                    continue;
                }
                totalMatched++;

                String statsKey = materialCode + "|" + paramVector;
                int[] stats = statsMap.computeIfAbsent(statsKey, k -> new int[4]);

                if (QualityCheck.isQuantitative(inspectionParam)) {
                    stats[1]++; // 定量总数
                    if (isOk) stats[0]++; // 定量通过
                } else if (QualityCheck.isQualitative(inspectionParam)) {
                    stats[3]++; // 定性总数
                    if (isOk) stats[2]++; // 定性通过
                }
            }
        }

        System.out.println("   匹配到质检记录数: " + totalMatched);
        System.out.println("   未匹配的质检记录数: " + unmatchedCount);
        System.out.println("   生成统计实体数: " + statsMap.size());

        if (statsMap.isEmpty()) {
            System.out.println("   ⚠️ 无质检统计数据，请检查 quality_inspection_records 表");
            return;
        }

        // 3. 更新 material_param_vector_stats 表
        updateVectorStatsTable(conn, statsMap);
    }

     //更新 material_param_vector_stats 表, 把计算好的合格率写回统计表
    private void updateVectorStatsTable(Connection conn, Map<String, int[]> statsMap) throws SQLException {
        String sql = "UPDATE material_param_vector_stats SET " +
                "quantitative_pass_rate = ?, " +
                "qualitative_pass_rate = ?, " +
                "composite_score = ? " +
                "WHERE material_code = ? AND param_vector = ?";

        int updateCount = 0;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (Map.Entry<String, int[]> entry : statsMap.entrySet()) {
                String key = entry.getKey();
                int[] stats = entry.getValue();

                String[] parts = key.split("\\|", 2);
                String materialCode = parts[0];
                String paramVector = parts[1];

                int passedQuant = stats[0];
                int totalQuant = stats[1];
                int passedQual = stats[2];
                int totalQual = stats[3];

                double quantRate = totalQuant == 0 ? 0 : (double) passedQuant / totalQuant;
                double qualRate = totalQual == 0 ? 0 : (double) passedQual / totalQual;
                double compositeScore = quantRate * 0.5 + qualRate * 0.5;

                ps.setDouble(1, quantRate);
                ps.setDouble(2, qualRate);
                ps.setDouble(3, compositeScore);
                ps.setString(4, materialCode);
                ps.setString(5, paramVector);

                int affected = ps.executeUpdate();
                if (affected > 0) {
                    updateCount++;
                }
            }
        }

        System.out.println("✅ 物料工艺向量质检统计更新完成，共更新 " + updateCount + " 条记录");
    }

    public void saveTopVectorsToDB(Connection conn, int topN) throws SQLException {
        // 检查是否有数据
        String checkSql = "SELECT COUNT(*) FROM material_param_vector_stats WHERE composite_score IS NOT NULL";
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(checkSql)) {
            rs.next();
            int count = rs.getInt(1);
            System.out.println("   material_param_vector_stats 中有 composite_score 的记录数: " + count);
            if (count == 0) {
                System.out.println("   ⚠️ 没有可用的综合得分数据，跳过TOP向量保存");
                return;
            }
        }

        // 查询并排名
        String sql =
                "SELECT material_code, param_vector, composite_score, occurrence " +
                        "FROM material_param_vector_stats " +
                        "WHERE composite_score IS NOT NULL " +
                        "ORDER BY material_code, composite_score DESC, occurrence DESC";

        Map<String, List<TopVectorResult>> topResults = new LinkedHashMap<>();

        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {

            String currentMaterial = null;
            int rank = 0;

            while (rs.next()) {
                String material = rs.getString("material_code");
                String vector = rs.getString("param_vector");
                double score = rs.getDouble("composite_score");

                if (!material.equals(currentMaterial)) {
                    currentMaterial = material;
                    rank = 0;
                }
                rank++;

                if (rank <= topN) {
                    topResults.computeIfAbsent(material, k -> new ArrayList<>())
                            .add(new TopVectorResult(vector, score, rank));
                }
            }
        }

        if (topResults.isEmpty()) {
            System.out.println("   ⚠️ 无TOP排名数据");
            return;
        }

        // 清空旧数据
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("TRUNCATE TABLE material_top_vectors");
        }

        // 写入新数据
        String insertSql = "INSERT INTO material_top_vectors " +
                "(material_code, param_vector, rank_num, composite_score, analysis_date) " +
                "VALUES (?, ?, ?, ?, NOW())";

        int total = 0;
        try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
            for (String material : topResults.keySet()) {
                for (TopVectorResult result : topResults.get(material)) {
                    ps.setString(1, material);
                    ps.setString(2, result.vector);
                    ps.setInt(3, result.rank);
                    ps.setDouble(4, result.score);
                    ps.addBatch();
                    total++;
                }
            }
            ps.executeBatch();
        }

        System.out.println("✅ 物料TOP" + topN + "工艺向量保存完成，共 " + total + " 条记录");
    }

    private static class TopVectorResult {
        String vector;
        double score;
        int rank;

        TopVectorResult(String vector, double score, int rank) {
            this.vector = vector;
            this.score = score;
            this.rank = rank;
        }
    }
}