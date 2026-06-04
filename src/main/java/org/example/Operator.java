package org.example;

import java.util.*;
import java.util.stream.Collectors;

public class Operator {

    public String operatorName;
    public String paramVector;
    public int batchCount;
    public int totalOccurrence;
    public double purity;

    // ======================== 操机手工艺参数分布统计 ========================
    /**
     * 计算操机手工艺参数使用分布（核心逻辑迁移至此）
     */
    public static List<Operator> calculateOperatorParamStats(List<ProcessParam> validData) {
        if (validData == null || validData.isEmpty()) {
            return Collections.emptyList();
        }

        Map<String, Map<String, Set<String>>> operatorVectorBatchMap = new HashMap<>();
        Map<String, Map<String, Integer>> operatorVectorCountMap = new HashMap<>();

        for (ProcessParam dp : validData) {
            String operator = dp.getOperatorName();
            if (operator == null) {
                continue;
            }

            String vectorKey = dp.getNewVectorKey();
            String batchNo = dp.batchNo;

            operatorVectorBatchMap.computeIfAbsent(operator, k -> new HashMap<>())
                    .computeIfAbsent(vectorKey, k -> new HashSet<>())
                    .add(batchNo);

            operatorVectorCountMap.computeIfAbsent(operator, k -> new HashMap<>())
                    .put(vectorKey, operatorVectorCountMap.get(operator).getOrDefault(vectorKey, 0) + 1);
        }

        Map<String, Integer> operatorTotalBatchCount = new HashMap<>();

        for (String operator : operatorVectorBatchMap.keySet()) {
            int total = operatorVectorBatchMap.get(operator).values().stream()
                    .mapToInt(Set::size)
                    .sum();
            operatorTotalBatchCount.put(operator, total);
        }

        List<Operator> result = new ArrayList<>();

        for (String operator : operatorVectorBatchMap.keySet()) {
            int totalBatch = operatorTotalBatchCount.get(operator);
            Map<String, Set<String>> vectorBatchMap = operatorVectorBatchMap.get(operator);
            Map<String, Integer> vectorCountMap = operatorVectorCountMap.get(operator);

            if (totalBatch == 0) {
                continue;
            }

            for (String vector : vectorBatchMap.keySet()) {
                Operator stat = new Operator();
                stat.operatorName = operator;
                stat.paramVector = vector;
                stat.batchCount = vectorBatchMap.get(vector).size();
                stat.totalOccurrence = vectorCountMap.get(vector);
                stat.purity = (double) stat.batchCount / totalBatch;
                result.add(stat);
            }
        }

        return result;
    }

    /**
     * 辅助方法：获取操机手使用的工艺参数向量分布（按占比排序）
     */
    public static Map<String, Map<String, Double>> getOperatorParamDistribution(List<Operator> operatorStats) {
        Map<String, Map<String, Double>> distribution = new HashMap<>();
        for (Operator stat : operatorStats) {
            distribution.computeIfAbsent(stat.operatorName, k -> new HashMap<>())
                    .put(stat.paramVector, stat.purity);
        }
        // 按占比降序排序
        for (String operator : distribution.keySet()) {
            Map<String, Double> sortedMap = distribution.get(operator).entrySet().stream()
                    .sorted((e1, e2) -> Double.compare(e2.getValue(), e1.getValue()))
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (e1, e2) -> e1, LinkedHashMap::new));
            distribution.put(operator, sortedMap);
        }
        return distribution;
    }
}