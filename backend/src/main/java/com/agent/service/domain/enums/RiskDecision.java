package com.agent.service.domain.enums;

/**
 * 业务动作与风控校验结果枚举（用于右侧决策透视轴标色）
 */
public enum RiskDecision {
    // 校验或审批通过
    PASS,
    // 触发越权、状态或静默规则拦截
    BLOCKED,
    // 触发大额/退货/情绪等升级转人工
    ESCALATED,
    // 中性状态提示（如防重复提交返回已有工单进度）
    INFO
}
