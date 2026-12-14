package com.agent.service.domain.dto;

/**
 * 人工审核工单（通过/驳回）备注请求参数
 */
public record TicketReviewRequest(
        String remark
) {
}
