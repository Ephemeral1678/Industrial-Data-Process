package org.example;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ProcessParam {
    public String batchNo;
    public String materialNo;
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

    private List<String> errorMessages = new ArrayList<>();

    private static final Pattern OPERATOR_PATTERN =
            Pattern.compile("主机手[:\\s]*([\\u4e00-\\u9fa5]+?)(?=[\\s\\p{Punct}]|$)");

    private static final Map<String, BiConsumer<ProcessParam, BigDecimal>> FIELD_MAP = new LinkedHashMap<>();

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
        BiConsumer<ProcessParam, BigDecimal> setter = FIELD_MAP.get(itemName);
        if (setter != null) {
            setter.accept(this, value);
        }
    }

    public String getOperatorName() {
        if (remark == null || remark.isBlank()) {
            return null;
        }

        Matcher matcher = OPERATOR_PATTERN.matcher(remark);
        return matcher.find() ? matcher.group(1).trim() : null;
    }

    public String uniqueKey() {
        return String.join("_",
                Objects.toString(batchNo, ""),
                Objects.toString(materialNo, "")
        );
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

    public List<String> validate() {
        List<String> errors = new ArrayList<>();

        if (coreDiameter == null
                || sheathDiameter == null
                || extrudeInner == null
                || extrudeOuter == null
                || screwSpeed == null
                || screwSpeedAux == null
                || productionSpeed == null
                || screwCurrent == null
                || actualProductionSpeed == null
                || createDate == null
                || deviceName == null) {

            errors.add("核心工艺参数/基础信息缺失");
            this.errorMessages = errors;
            return errors;
        }

        if (extrudeInner.compareTo(extrudeOuter) >= 0) {
            errors.add("挤出内模 >= 挤出外模");
        }

        if (coreDiameter.compareTo(sheathDiameter) >= 0) {
            errors.add("缆芯外径 >= 护套外径");
        }

        this.errorMessages = errors;
        return errors;
    }

    public String getErrorReason() {
        return String.join("; ", errorMessages);
    }
}