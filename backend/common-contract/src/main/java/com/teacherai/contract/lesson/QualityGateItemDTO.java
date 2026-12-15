package com.teacherai.contract.lesson;

/** 课时质量门禁单条检查结果 DTO。 */
public record QualityGateItemDTO(String ruleId, String status, String message, String fixHint) {}
