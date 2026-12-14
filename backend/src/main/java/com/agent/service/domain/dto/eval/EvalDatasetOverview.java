package com.agent.service.domain.dto.eval;

import java.util.List;

/**
 * 黄金评测集概览 DTO（返回给前端评测中心渲染维度芯片与用例总数）
 */
public record EvalDatasetOverview(
        int totalCases,
        List<CategoryInfo> categories,
        List<CaseOverview> cases
) {
    /**
     * 单个维度的统计信息
     */
    public record CategoryInfo(String category, String categoryLabel, int count) {
    }

    /**
     * 单条用例的简要信息
     */
    public record CaseOverview(String id, String category, String categoryLabel, String title) {
    }
}
