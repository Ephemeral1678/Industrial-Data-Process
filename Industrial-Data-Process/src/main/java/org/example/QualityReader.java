package org.example;

import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.*;

public class QualityReader {

    private static final String COL_WORK_ORDER = "工单号";
    private static final String COL_MATERIAL_CODE = "物料品名";
    private static final String COL_INSPECTION_ITEM = "检查项目";

    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy/M/d HH:mm");

    public List<QualityRecord> readAll(String excelDir) throws IOException {
        File dir = new File(excelDir);
        if (!dir.isDirectory()) {
            throw new IOException("目录不存在: " + excelDir);
        }
        File[] files = dir.listFiles((d, name) -> name.endsWith(".xlsx"));
        if (files == null || files.length == 0) {
            throw new IOException("未找到Excel文件");
        }

        List<QualityRecord> allRecords = new ArrayList<>();
        for (File file : files) {
            try {
                allRecords.addAll(parseSingleFile(file));
            } catch (InvalidFormatException e) {
                System.err.println("文件格式错误，跳过: " + file.getName());
            }
        }
        System.out.println("品质检验数据读取完成，总行数: " + allRecords.size());
        return allRecords;
    }

    private List<QualityRecord> parseSingleFile(File file) throws IOException, InvalidFormatException {
        List<QualityRecord> records = new ArrayList<>();
        try (Workbook workbook = new XSSFWorkbook(file)) {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) return records;
            Map<String, Integer> colIndex = parseHeader(sheet.getRow(0));

            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;

                // 🔥 核心修复：必填字段校验（工单号/物料品名/检查项目 不能为空）
                String workOrderNo = cellToString(row, colIndex.get("工单号"));
                String materialCode = cellToString(row, colIndex.get("物料品名"));
                String inspectionItem = cellToString(row, colIndex.get("检查项目"));

                // 任意一个为空，直接跳过该行
                if (workOrderNo == null || materialCode == null || inspectionItem == null) {
                    continue;
                }

                QualityRecord record = new QualityRecord();
                record.workOrderNo = workOrderNo;
                record.materialCode = materialCode;
                record.inspectionItem = inspectionItem;

                record.materialDesc = cellToString(row, colIndex.get("物料描述"));
                record.materialSpec = cellToString(row, colIndex.get("物料规格"));
                record.productionDate = cellToDateFormat(row, colIndex.get("生产日期"));
                record.standardParam = cellToString(row, colIndex.get("标准参数"));
                record.inspectionParam = cellToString(row, colIndex.get("检验参数(标准参数为数字时无需填写)"));
                record.deviceName = cellToString(row, colIndex.get("设备名称"));
                record.isOk = cellToBoolean(row, colIndex.get("IsOK"));
                record.inspectionValue = cellToString(row, colIndex.get("检验值"));
                record.productionOrderNo = cellToString(row, colIndex.get("生产订单编号"));

                records.add(record);
            }
        }
        return records;
    }

    private Map<String, Integer> parseHeader(Row headerRow) {
        Map<String, Integer> map = new HashMap<>();
        if (headerRow == null) return map;
        for (Cell cell : headerRow) {
            String name = cell.getStringCellValue().trim();
            if (!name.isEmpty()) map.put(name, cell.getColumnIndex());
        }
        return map;
    }

    private String cellToString(Row row, Integer colIdx) {
        if (row == null || colIdx == null) return null;
        Cell cell = row.getCell(colIdx);
        if (cell == null) return null;
        cell.setCellType(CellType.STRING);
        String val = cell.getStringCellValue().trim();
        return val.isEmpty() ? null : val;
    }

    private String cellToDateFormat(Row row, Integer colIdx) {
        if (row == null || colIdx == null) return null;
        Cell cell = row.getCell(colIdx);
        if (cell == null) return null;

        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            Date date = cell.getDateCellValue();
            return DATE_FORMAT.format(date);
        }
        return cellToString(row, colIdx);
    }

    private Boolean cellToBoolean(Row row, Integer colIdx) {
        String val = cellToString(row, colIdx);
        if (val == null) return null;
        return "TRUE".equalsIgnoreCase(val) || "是".equals(val);
    }
}