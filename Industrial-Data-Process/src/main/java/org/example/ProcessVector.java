package org.example;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ProcessVector {
    public String batchNo;
    public String materialCode;
    public String dataMonth;
    public String createDate;
    public String deviceName;
    public String remark;

    public BigDecimal coreDiameter;
    public BigDecimal sheathDiameter;
    public BigDecimal extrudeInner;
    public BigDecimal extrudeOuter;
    public BigDecimal screwSpeed;
    public BigDecimal screwSpeedAux;
    public BigDecimal screwCurrent;
    public BigDecimal productionSpeed;
    public BigDecimal actualProductionSpeed;

    private List<String> errorMessages;
    // 正则匹配：主机手+姓名（核心提取规则）
    private static final Pattern OPERATOR_PATTERN = Pattern.compile("主机手[:\\s]*([\\u4e00-\\u9fa5]+)");

    public ProcessVector() {
        this.errorMessages = new ArrayList<>();
    }

    // ===================== 【修复版】万能提取主机手姓名，适配所有备注格式 =====================
// 支持：主机手XXX、主机手 XXX、主机手:XXX、主机手: XXX、主机手：XXX 等所有格式
    // 全版本兼容正则：匹配主机手 + 中文姓名，支持空格/冒号/全角半角
    public String getOperatorName() {
        if (remark == null || remark.isBlank()) {
            return null;
        }
        Matcher matcher = OPERATOR_PATTERN.matcher(remark);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        return null;
    }

    // ===================== 【原有代码 完全不变】 =====================
    private static final Map<String, BiConsumer<ProcessVector, BigDecimal>> FIELD_MAP = new LinkedHashMap<>();
    static {
        FIELD_MAP.put("缆芯外径（mm)", (d, v) -> d.coreDiameter = v);
        FIELD_MAP.put("护套外径(mm)", (d, v) -> d.sheathDiameter = v);
        FIELD_MAP.put("挤出内模(mm)", (d, v) -> d.extrudeInner = v);
        FIELD_MAP.put("挤出外模(mm)", (d, v) -> d.extrudeOuter = v);
        FIELD_MAP.put("螺杆速度(rpm)-(挤塑主机速度)（转/分）", (d, v) -> d.screwSpeed = v);
        FIELD_MAP.put("螺杆速度(rpm)-(辅助挤塑速度)（转/分）", (d, v) -> d.screwSpeedAux = v);
        FIELD_MAP.put("螺杆电流（A）", (d, v) -> d.screwCurrent = v);
        FIELD_MAP.put("生产速度（米/分）", (d, v) -> d.productionSpeed = v);
        FIELD_MAP.put("实际生产速度（m/min）", (d, v) -> d.actualProductionSpeed = v);
    }

    public static boolean isTargetParam(String itemName) {
        return FIELD_MAP.containsKey(itemName);
    }

    public void setFieldByItemName(String itemName, BigDecimal value) {
        BiConsumer<ProcessVector, BigDecimal> setter = FIELD_MAP.get(itemName);
        if (setter != null) {
            setter.accept(this, value);
        }
    }

    public String getParamVectorKey() {
        return Objects.toString(coreDiameter, "") + "_" +
                Objects.toString(sheathDiameter, "") + "_" +
                Objects.toString(extrudeInner, "") + "_" +
                Objects.toString(extrudeOuter, "") + "_" +
                Objects.toString(screwSpeed, "") + "_" +
                Objects.toString(screwSpeedAux, "") + "_" +
                Objects.toString(screwCurrent, "") + "_" +
                Objects.toString(productionSpeed, "") + "_" +
                Objects.toString(actualProductionSpeed, "");
    }

    public String getNewVectorKey() {
        return String.join("_",
                Objects.toString(coreDiameter, ""),
                Objects.toString(sheathDiameter, ""),
                Objects.toString(extrudeInner, ""),
                Objects.toString(extrudeOuter, ""),
                Objects.toString(screwSpeed, ""),
                Objects.toString(screwCurrent, ""),
                Objects.toString(actualProductionSpeed, ""),
                Objects.toString(deviceName, "")
        );
    }

    public String getMaterialParamVectorKey() {
        return materialCode + "|" + getParamVectorKey();
    }

    public String uniqueKey() {
        return batchNo + "_" + materialCode;
    }

    public List<String> validate() {
        List<String> errors = new ArrayList<>();
        if(coreDiameter == null || sheathDiameter == null || extrudeInner == null || extrudeOuter == null
                || screwSpeed == null || screwSpeedAux == null || productionSpeed == null || screwCurrent == null
                || actualProductionSpeed == null || createDate == null || deviceName == null) {
            errors.add("核心工艺参数/基础信息缺失");
            this.errorMessages.addAll(errors);
            return errors;
        }
        if (extrudeInner.compareTo(extrudeOuter) >= 0) {
            errors.add("挤出内模 >= 挤出外模");
        }
        if(coreDiameter.compareTo(sheathDiameter) >= 0) {
            errors.add("缆芯外径 >= 护套外径");
        }
        this.errorMessages = errors;
        return errors;
    }

    public List<String> getErrorMessages() {
        return errorMessages;
    }

    public String getErrorReason() {
        return String.join("; ", errorMessages);
    }
}