package com.agent.service.service.eval;

import com.agent.service.domain.dto.eval.EvalCaseSpec;
import com.agent.service.domain.dto.eval.EvalDatasetOverview;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 黄金评测数据集加载器：启动时解析 classpath:evals/eval-dataset.json 中的 24 条标准测试集
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EvalDatasetLoader {

    private final ObjectMapper objectMapper;
    private List<EvalCaseSpec> cachedCases = List.of();

    /**
     * Bean 初始化后加载并缓存评测用例列表
     */
    @PostConstruct
    public void loadDataset() {
        ClassPathResource resource = new ClassPathResource("evals/eval-dataset.json");
        try (InputStream is = resource.getInputStream()) {
            cachedCases = List.copyOf(objectMapper.readValue(is, new TypeReference<>() {
            }));
            log.info("Loaded {} Agent golden eval cases from eval-dataset.json", cachedCases.size());
        } catch (IOException ex) {
            log.error("Failed to load eval-dataset.json", ex);
            cachedCases = List.of();
        }
    }

    public List<EvalCaseSpec> getAllCases() {
        return cachedCases;
    }

    /**
     * 按选定维度筛选评测用例（未指定时默认返回全量 24 条）
     */
    public List<EvalCaseSpec> filterByCategories(List<String> categories) {
        if (categories == null || categories.isEmpty()) {
            return cachedCases;
        }
        return cachedCases.stream()
                .filter(c -> categories.contains(c.category()))
                .toList();
    }

    /**
     * 统计各评测维度的用例数量，供前端评测中心展示勾选芯片
     */
    public EvalDatasetOverview getOverview() {
        Map<String, EvalDatasetOverview.CategoryInfo> categoryMap = new LinkedHashMap<>();
        for (EvalCaseSpec spec : cachedCases) {
            categoryMap.compute(spec.category(), (k, existing) -> existing == null
                    ? new EvalDatasetOverview.CategoryInfo(spec.category(), spec.categoryLabel(), 1)
                    : new EvalDatasetOverview.CategoryInfo(spec.category(), spec.categoryLabel(), existing.count() + 1));
        }

        List<EvalDatasetOverview.CaseOverview> cases = cachedCases.stream()
                .map(c -> new EvalDatasetOverview.CaseOverview(
                        c.id(), c.category(), c.categoryLabel(), c.title()
                ))
                .toList();

        return new EvalDatasetOverview(
                cachedCases.size(),
                List.copyOf(categoryMap.values()),
                cases
        );
    }
}
