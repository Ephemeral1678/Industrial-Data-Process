package org.example;

public class QualityRecord {
    // 对应Excel表头的公有字段
    public String workOrderNo;        // 工单号
    public String materialCode;      // 物料品名
    public String materialDesc;      // 物料描述
    public String materialSpec;      // 物料规格
    public String productionDate;    // 生产日期（格式：yyyy/M/d HH:mm，和Excel一致）
    public String inspectionItem;    // 检查项目
    public String standardParam;     // 标准参数
    public String inspectionParam;   // 检验参数(标准参数为数字时无需填写)
    public String deviceName;        // 设备名称
    public Boolean isOk;             // IsOK 是否合格
    public String inspectionValue;   // 检验值
    public String productionOrderNo; // 生产订单编号

    // 无参构造（和ProcessVector保持一致）
    public QualityRecord() {
    }
}