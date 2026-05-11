package org.example;

import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 批次工艺参数的Excel读取器
 * 职责：扫描目录 → 解析Excel → 返回DataProcessor列表
 */
public class ProcessVectorReader {

    // Excel列名
    private static final String COL_BATCH_NO = "批号";
    private static final String COL_MATERIAL = "物料品名";
    private static final String COL_DEVICE_NAME = "设备名称";
    private static final String COL_REMARK = "备注信息";
    private  static final String COL_CREATE_DATE = "创建日期";
    private static final String COL_ITEM_NAME = "项目名称";
    private static final String COL_ITEM_RESULT = "项目记录结果";

    private static final Pattern MONTH_PATTERN = Pattern.compile("(\\d{4}年\\d{1,2}月)");

    /**
     * 读取指定目录下所有符合条件的Excel文件，返回去重合并后的数据列表
     */
    public List<ProcessVector> readAll(String excelDir) throws IOException {
        File dir = new File(excelDir);
        if (!dir.isDirectory()) {
            throw new IOException("目录不存在: " + excelDir);
        }

        // 筛选文件：.xlsx + 包含"工序纪录明细查询"
        File[] files = dir.listFiles((d, name) ->
                name.endsWith(".xlsx") && name.contains("工序纪录明细查询"));

        if (files == null || files.length == 0) {
            throw new IOException("未找到符合条件的Excel文件，目录: " + excelDir);
        }

        System.out.println("========== 扫描Excel文件 ==========");
        System.out.println("找到 " + files.length + " 个文件:");

        // 用LinkedHashMap按批次去重合并（保持顺序）
        Map<String, ProcessVector> mergedMap = new LinkedHashMap<>();

        for (File file : files) {
            System.out.println("  📄 " + file.getName());
            List<ProcessVector> parsed = parseSingleFile(file);
            for (ProcessVector bp : parsed) {
                mergedMap.put(bp.uniqueKey(), bp);
            }
        }

        List<ProcessVector> result = new ArrayList<>(mergedMap.values());
        System.out.println("整合去重后总批次数: " + result.size());
        return result;
    }

    /**
     * 解析单个Excel文件
     */
    private List<ProcessVector> parseSingleFile(File file) throws IOException {
        Map<String, ProcessVector> batchMap = new LinkedHashMap<>();

        try (Workbook workbook = new XSSFWorkbook(file)) {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                System.err.println("    ⚠️ 无有效Sheet，跳过");
                return Collections.emptyList();
            }

            // 解析表头
            Map<String, Integer> colIndex = parseHeader(sheet.getRow(0));
            List<String> required = Arrays.asList(COL_BATCH_NO, COL_MATERIAL, COL_ITEM_NAME, COL_ITEM_RESULT, COL_DEVICE_NAME, COL_REMARK, COL_CREATE_DATE);
            for (String col : required) {
                if (!colIndex.containsKey(col)) {
                    System.err.println("   ❌ 缺少列: " + col + "，实际列名: " + colIndex.keySet());
                    return Collections.emptyList();
                }
            }

            // 从文件名提取月份
            String month = extractMonth(file.getName());

            // 逐行解析
            int totalRows = 0, validRows = 0, targetRows = 0;
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                totalRows++;

                String batchNo = cellToString(row, colIndex.get(COL_BATCH_NO));
                String material = cellToString(row, colIndex.get(COL_MATERIAL));
                String itemName = cellToString(row, colIndex.get(COL_ITEM_NAME));
                String itemResult = cellToString(row, colIndex.get(COL_ITEM_RESULT));
                String deviceName = cellToString(row, colIndex.get(COL_DEVICE_NAME));
                String remark = cellToString(row, colIndex.get(COL_REMARK)); // 允许为空，cellToString返回null则remark为null
                String createDate = cellToString(row, colIndex.get(COL_CREATE_DATE));

                if (batchNo == null || material == null || itemName == null) continue;
                validRows++;

                if (!ProcessVector.isTargetParam(itemName)) continue;
                targetRows++;

                // 获取或创建该批次
                String key = batchNo + "_" + material;
                ProcessVector bp = batchMap.computeIfAbsent(key, k -> {
                    ProcessVector newBp = new ProcessVector();
                    newBp.batchNo = batchNo;
                    newBp.materialCode = material;
                    newBp.dataMonth = month;
                    newBp.createDate = createDate;
                    newBp.deviceName = deviceName;
                    newBp.remark =  remark; // 直接赋值，允许为null
                    return newBp;
                });

                // 设置工艺参数值
                BigDecimal value = toBigDecimal(itemResult);
                bp.setFieldByItemName(itemName, value);
            }

            System.out.println("    ✅ 总行=" + totalRows + " 有效行=" + validRows
                    + " 目标参数行=" + targetRows + " 批次数=" + batchMap.size());
        } catch (InvalidFormatException e) {
            throw new RuntimeException(e);
        }

        return new ArrayList<>(batchMap.values());
    }

    // ========================= 工具方法 =========================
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

    private String extractMonth(String fileName) {
        Matcher m = MONTH_PATTERN.matcher(fileName);
        return m.find() ? m.group(1) : "未知月份";
    }

    private String cellToString(Row row, int colIdx) {
        if (row == null) return null;
        Cell cell = row.getCell(colIdx);
        if (cell == null) return null;

        // 新增：判断是否为日期类型，格式化日期
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            Date date = cell.getDateCellValue();
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
            return sdf.format(date);
        }

        cell.setCellType(CellType.STRING);
        String val = cell.getStringCellValue().trim();
        return val.isEmpty() || "/".equals(val) ? null : val; // 空值返回null，使remark可以为null
    }

    private BigDecimal toBigDecimal(String str) {
        if (str == null || str.trim().isEmpty()) return null;
        try {
            return new BigDecimal(str.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}