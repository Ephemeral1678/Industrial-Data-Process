package org.example;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class Main {
    public static void main(String[] args) {
        String excelDir = "C:\\javapro\\Industrial-Data-Process\\src\\main\\resources";
        ProcessVectorReader reader = new ProcessVectorReader();
        ProcessVectorWriter writer = new ProcessVectorWriter();

        // ===================== 新增：品质检验 工具类实例化 =====================
        QualityReader qcReader = new QualityReader();
        QualityWriter qcWriter = new QualityWriter();

        try {
            // 1. 读取Excel
            System.out.println("========== 开始读取 Excel 文件 ==========");
            List<ProcessVector> allData = reader.readAll(excelDir);
            System.out.println("读取完成，总数据量：" + allData.size() + " 条\n");

            // 2. 拆分有效/无效数据
            List<ProcessVector> validData = new ArrayList<>();
            List<ProcessVector> invalidData = new ArrayList<>();
            for (ProcessVector dp : allData) {
                if (dp.validate().isEmpty()) {
                    validData.add(dp);
                } else {
                    invalidData.add(dp);
                }
            }

            // 输出校验结果
            System.out.println("========== 数据校验完成 ==========");
            System.out.println("有效数据：" + validData.size() + " 条");
            System.out.println("无效数据：" + invalidData.size() + " 条\n");

            // 3. 入库原始数据
            System.out.println("========== 开始入库原始数据 ==========");
            int savedValid = writer.saveValidToMySQL(validData);
            int savedInvalid = writer.saveInvalidToMySQL(invalidData);
            System.out.println("有效数据已入库：" + savedValid + " 条");
            System.out.println("无效数据已入库：" + savedInvalid + " 条\n");

            // 4. 入库物料工艺向量统计
            System.out.println("========== 开始入库物料工艺向量统计 ==========");
            writer.saveMaterialVectorStatsToDB(validData);
            System.out.println("✅ 物料工艺向量明细已写入数据库\n");

            // 5. 入库物料工艺种类汇总
            System.out.println("========== 开始入库物料工艺种类汇总 ==========");
            writer.saveVectorCountToDB(validData);
            System.out.println("✅ 物料工艺种类数量已写入数据库\n");

            // 【新增】调用操机手统计
            System.out.println("========== 开始统计操机手工艺纯度 ==========");
            writer.saveOperatorParamStatsToDB(validData);

            // 6. 导出Excel
            System.out.println("========== 开始导出统计 Excel ==========");
            writer.exportMaterialParamTypeStats(validData, "物料_工艺种类统计.xlsx");
            System.out.println("✅ Excel 已导出：物料_工艺种类统计.xlsx\n");

            // ===================== 【新增】品质检验数据导入（完全独立，不影响原有功能） =====================
            System.out.println("========== 开始导入品质检验数据 ==========");
            List<QualityRecord> qcRecords = qcReader.readAll(excelDir);
            qcWriter.saveToMySQL(qcRecords);
            System.out.println("✅ 品质检验数据已完成入库\n");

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