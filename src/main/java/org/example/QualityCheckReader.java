package org.example;

import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class QualityCheckReader {

    public List<QualityCheck> readAll(String excelDir) throws IOException {
        File dir = new File(excelDir);

        if (!dir.isDirectory()) {
            throw new IOException("目录不存在: " + excelDir);
        }

        File[] files = dir.listFiles((d, name) -> name.endsWith(".xlsx"));

        if (files == null || files.length == 0) {
            throw new IOException("未找到Excel文件");
        }

        List<QualityCheck> allRecords = new ArrayList<>();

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

    private List<QualityCheck> parseSingleFile(File file) throws IOException, InvalidFormatException {
        List<QualityCheck> records = new ArrayList<>();

        try (Workbook workbook = new XSSFWorkbook(file)) {
            Sheet sheet = workbook.getSheetAt(0);

            if (sheet == null) return records;

            Map<String, Integer> colIndex = parseHeader(sheet.getRow(0));

            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);

                if (row == null) continue;

                String batchNo = cellToString(row, colIndex.get("批号"));
                String materialCode = cellToString(row, colIndex.get("物料品名"));
                String inspectionItem = cellToString(row, colIndex.get("检查项目"));

                if (batchNo == null || materialCode == null || inspectionItem == null) {
                    continue;
                }

                QualityCheck record = new QualityCheck();
                record.batchNo = batchNo;
                record.materialCode = materialCode;
                record.inspectionItem = inspectionItem;
                record.standardParam = cellToString(row, colIndex.get("标准参数"));
                record.inspectionParam = cellToString(row, colIndex.get("检验参数(标准参数为数字时无需填写)"));
                record.isOk = cellToBoolean(row, colIndex.get("IsOK"));
                record.inspectionValue = cellToString(row, colIndex.get("检验值"));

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

            if (!name.isEmpty()) {
                map.put(name, cell.getColumnIndex());
            }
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

    private Boolean cellToBoolean(Row row, Integer colIdx) {
        String val = cellToString(row, colIdx);
        if (val == null) return null;
        return "TRUE".equalsIgnoreCase(val) || "是".equals(val);
    }
}