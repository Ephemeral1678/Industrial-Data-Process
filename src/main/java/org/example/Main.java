package org.example;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class Main {
    private static final int TOP_N = 5;

    public static void main(String[] args) {
        String excelDir = "D:\\javapro\\Industrial-Data-Process\\src\\main\\resources";

        ProcessVectorReader reader = new ProcessVectorReader();
        ProcessVectorWriter writer = new ProcessVectorWriter();

        QualityCheckReader qReader = new QualityCheckReader();
        QualityCheckWriter qWriter = new QualityCheckWriter();

        try {
            // 1. 读取 Excel
            System.out.println("========== 开始读取 Excel 文件 ==========");
            List<ProcessParam> allData = reader.readAll(excelDir);
            System.out.println("读取完成，总数据量：" + allData.size() + " 条\n");

            // 2. 拆分有效/无效数据
            List<ProcessParam> validData = new ArrayList<>();
            List<ProcessParam> invalidData = new ArrayList<>();

            for (ProcessParam dp : allData) {
                if (dp.validate().isEmpty()) {
                    validData.add(dp);
                } else {
                    invalidData.add(dp);
                }
            }

            System.out.println("========== 数据校验完成 ==========");
            System.out.println("有效数据：" + validData.size() + " 条");
            System.out.println("无效数据：" + invalidData.size() + " 条\n");

            // 3. 入库原始数据
            System.out.println("========== 开始入库原始数据 ==========");
            int savedValid = writer.saveValidToMySQL(validData);
            int savedInvalid = writer.saveInvalidToMySQL(invalidData);
            System.out.println("有效数据已入库：" + savedValid + " 条");
            System.out.println("无效数据已入库：" + savedInvalid + " 条\n");

            // 4. 入库物料工艺统计
            System.out.println("========== 开始入库物料工艺统计 ==========");
            writer.saveMaterialProcessStatsToDB();
            System.out.println("✅ 物料工艺向量明细和工艺种类汇总已写入数据库\n");

            // 5. 操机手统计
            System.out.println("========== 开始统计操机手工艺纯度 ==========");
            writer.saveOperatorParamStatsToDB(validData);

            // 6. 品质检验数据导入
            System.out.println("========== 开始导入品质检验数据 ==========");
            List<QualityCheck> records = qReader.readAll(excelDir);
            qWriter.saveToMySQL(records);
            System.out.println("✅ 品质检验数据已完成入库\n");

            // 7. 质检评分统计与 TOP 向量分析
            System.out.println("========== 开始计算质检评分（定量/定性合格率）==========");
            ProcessVectorQualityPair calculator = new ProcessVectorQualityPair();

            try (Connection conn = DBUtil.getConnection()) {
                calculator.calculateAndUpdateStats(conn, validData);
                calculator.saveTopVectorsToDB(conn, TOP_N);
            }

            System.out.println("✅ 质检评分统计完成，TOP" + TOP_N + "工艺向量已保存\n");

            System.out.println("========================================");
            System.out.println("           🎉 全部执行完成！");
            System.out.println("========================================");

        } catch (IOException | SQLException e) {
            System.err.println("❌ 程序执行出错：");
            e.printStackTrace();
        } finally {
            DBUtil.close();
        }
    }
}