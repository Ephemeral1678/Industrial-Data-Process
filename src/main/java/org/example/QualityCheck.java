package org.example;

public class QualityCheck {
    public String batchNo;
    public String materialCode;
    public String inspectionItem;
    public String inspectionParam;
    public String standardParam;
    public String inspectionValue;
    public Boolean isOk;

    // 计算正确的 IsOK
    private static Double extractNumber(String valueWithUnit) {
        if (valueWithUnit == null) {
            return null;
        }

        String numStr = valueWithUnit.replaceAll("[^0-9.-]", "").trim();

        if (numStr.isEmpty()) {
            return null;
        }

        try {
            return Double.parseDouble(numStr);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public Boolean calculateRealIsOK() {
        if (inspectionParam != null && inspectionParam.startsWith("V=")) {
            if (standardParam == null) {
                return null;
            }

            String paramText = inspectionParam.substring(2).trim();
            return standardParam.trim().equals(paramText);
        }

        if (inspectionParam != null && inspectionValue != null) {
            Double actual = extractNumber(inspectionValue);

            if (actual == null) {
                return null;
            }

            String expr = inspectionParam.trim();

            try {
                if (expr.contains("≤V≤")) {
                    String[] parts = expr.split("≤V≤");
                    Double min = extractNumber(parts[0]);
                    Double max = extractNumber(parts[1]);

                    if (min != null && max != null) {
                        return actual >= min && actual <= max;
                    }
                } else if (expr.startsWith("V≥")) {
                    Double min = extractNumber(expr.replace("V≥", ""));

                    if (min != null) {
                        return actual >= min;
                    }
                } else if (expr.startsWith("V≤")) {
                    Double max = extractNumber(expr.replace("V≤", ""));

                    if (max != null) {
                        return actual <= max;
                    }
                }
            } catch (Exception e) {
                return null;
            }
        }

        return null;
    }


    // 解析检验参数上下界
    public static Double[] parseBounds(String inspectionParam) {
        Double[] bounds = {null, null};

        if (inspectionParam == null) {
            return bounds;
        }

        String expr = inspectionParam.trim();
        try {
            if (expr.contains("≤V≤")) {
                String[] parts = expr.split("≤V≤");
                bounds[0] = extractNumber(parts[0]);
                bounds[1] = extractNumber(parts[1]);
            } else if (expr.startsWith("V≥")) {
                bounds[0] = extractNumber(expr.replace("V≥", ""));
            } else if (expr.startsWith("V≤")) {
                bounds[1] = extractNumber(expr.replace("V≤", ""));
            }
        } catch (Exception e) {
            return bounds;
        }

        return bounds;
    }

    // ======================== 判断是否为定量检验 ========================
    public static boolean isQuantitative(String inspectionParam) {
        if (inspectionParam == null) {
            return false;
        }

        String expr = inspectionParam.trim();

        return (expr.contains("≤V≤") || expr.startsWith("V≥") || expr.startsWith("V≤"))
                && !expr.startsWith("V=");
    }
    // ======================== 判断是否为定性检验 ========================
    public static boolean isQualitative(String inspectionParam) {
        return inspectionParam != null && inspectionParam.trim().startsWith("V=");
    }
}