package com.agent.service.domain.dto;

import java.util.List;

/**
 * 转人工一页式结构化交接摘要卡片 DTO
 */
public record HandoffSummary(
        // 消费者账号信息
        String customerAccount,
        // 关联订单号
        String orderNo,
        // 核心诉求摘要
        String coreAppeal,
        // 系统已执行的查询与风控动作清单
        List<String> executedActions,
        // 用户情绪判断
        String userEmotion,
        // 推荐人工客服发送的首句安抚话术
        String recommendedOpening,
        // 触发转人工原因
        String triggerReason,
        // 摘要生成时间
        String generatedAt
) {
}
