package com.agent.service.service;

import com.agent.service.agent.TurnTraceContext;
import com.agent.service.domain.enums.RiskDecision;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 企业售后政策知识库服务（Qdrant 向量检索 + 本地关键词兜底检索）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeBaseService {

    // 使用 ObjectProvider 延迟注入，确保未开启 Embedding 自动装配时也能正常启动
    private final ObjectProvider<VectorStore> vectorStoreProvider;

    @Value("${spring.ai.openai.embedding.api-key:}")
    private String embeddingApiKey;

    private final List<PolicyChunk> localChunks = new ArrayList<>();
    private volatile boolean vectorStoreReady = false;

    /**
     * 解析后的知识库章节切片结构
     */
    public record PolicyChunk(String id, String docTitle, String sectionTitle, String content) {
    }

    /**
     * 应用启动完成后加载 classpath:knowledge/*.md，并以确定性 UUID 幂等写入 Qdrant 向量库
     */
    @EventListener(ApplicationReadyEvent.class)
    public void loadAndIndexKnowledge() {
        loadMarkdownChunks();
        VectorStore vectorStore = vectorStoreProvider.getIfAvailable();
        if (vectorStore == null) {
            log.info("VectorStore is disabled (AI_EMBEDDING_PROVIDER=none); using local policy fallback retrieval.");
            return;
        }
        if (embeddingApiKey == null || embeddingApiKey.isBlank() || "your-embedding-api-key".equals(embeddingApiKey)) {
            log.warn("Embedding API key not configured; Qdrant indexing skipped and local fallback search enabled.");
            return;
        }
        try {
            List<Document> docs = localChunks.stream()
                    .map(chunk -> new Document(
                            chunk.id(),
                            chunk.docTitle() + " - " + chunk.sectionTitle() + "\n" + chunk.content(),
                            Map.of(
                                    "docTitle", chunk.docTitle(),
                                    "sectionTitle", chunk.sectionTitle()
                            )
                    ))
                    .toList();
            vectorStore.add(docs);
            vectorStoreReady = true;
            log.info("Indexed {} policy knowledge chunks into Qdrant.", docs.size());
        } catch (Exception ex) {
            vectorStoreReady = false;
            log.warn("Failed to index knowledge base into Qdrant (will use local fallback retrieval): {}", ex.getMessage());
        }
    }

    /**
     * 检索与消费者问题最相关的企业政策条款（优先走 Qdrant 向量相似度检索，失败时降级本地检索）
     */
    public String search(String query, TurnTraceContext trace) {
        trace.setIntent("售前/售后政策咨询");
        trace.putSlot("policyQuery", query);
        trace.emitStage("正在检索企业售后政策知识库…");

        VectorStore vectorStore = vectorStoreProvider.getIfAvailable();
        if (vectorStoreReady && vectorStore != null) {
            try {
                List<Document> hits = vectorStore.similaritySearch(
                        SearchRequest.builder()
                                .query(query)
                                .topK(3)
                                .similarityThreshold(0.35)
                                .build()
                );
                if (!hits.isEmpty()) {
                    return formatVectorHits(hits, trace);
                }
            } catch (Exception ex) {
                log.warn("Qdrant similarity search failed, switching to local fallback: {}", ex.getMessage());
            }
        }

        // 当 Qdrant 或 Embedding 接口不可用时，降级使用本地中文双字重叠检索兜底
        List<PolicyChunk> fallbackHits = localKeywordSearch(query);
        Set<String> docTitles = new LinkedHashSet<>();
        StringBuilder sb = new StringBuilder();
        for (PolicyChunk chunk : fallbackHits) {
            docTitles.add(chunk.docTitle());
            sb.append("【规则文档】").append(chunk.docTitle())
                    .append("（").append(chunk.sectionTitle()).append("）\n")
                    .append(chunk.content()).append("\n\n");
        }
        trace.addStep("知识库检索（本地兜底）", "searchPolicyKnowledge", RiskDecision.PASS,
                "命中规则文档：" + String.join("、", docTitles));
        return sb.toString();
    }

    // 格式化向量检索命中的文档，显式附带《规则文档》名称以便模型在回复中引用出处
    private String formatVectorHits(List<Document> hits, TurnTraceContext trace) {
        Set<String> docTitles = new LinkedHashSet<>();
        StringBuilder sb = new StringBuilder();
        for (Document doc : hits) {
            String docTitle = String.valueOf(doc.getMetadata().getOrDefault("docTitle", "企业售后规则"));
            String sectionTitle = String.valueOf(doc.getMetadata().getOrDefault("sectionTitle", "条款详情"));
            docTitles.add(docTitle);
            sb.append("【规则文档】").append(docTitle)
                    .append("（").append(sectionTitle).append("）\n")
                    .append(doc.getText()).append("\n\n");
        }
        trace.addStep("知识库 Qdrant RAG 检索", "searchPolicyKnowledge", RiskDecision.PASS,
                "向量检索命中 " + hits.size() + " 条规则：" + String.join("、", docTitles));
        return sb.toString();
    }

    // 扫描并解析类路径下的所有 Markdown 政策文档
    private void loadMarkdownChunks() {
        localChunks.clear();
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        try {
            Resource[] resources = resolver.getResources("classpath:knowledge/*.md");
            for (Resource res : resources) {
                String text = new String(res.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                parseMarkdownFile(res.getFilename(), text);
            }
        } catch (IOException ex) {
            log.error("Failed to load classpath knowledge markdown files", ex);
        }
    }

    // 按二级标题（##）将单个 Markdown 文档拆分为语义切片
    private void parseMarkdownFile(String filename, String text) {
        String[] lines = text.split("\\r?\\n");
        String docTitle = filename == null ? "企业规则" : filename;
        String currentSection = "总则";
        StringBuilder buffer = new StringBuilder();

        for (String line : lines) {
            if (line.startsWith("# ")) {
                docTitle = line.substring(2).trim();
            } else if (line.startsWith("## ")) {
                flushChunk(filename, docTitle, currentSection, buffer);
                currentSection = line.substring(3).trim();
            } else if (!line.isBlank()) {
                buffer.append(line.trim()).append("\n");
            }
        }
        flushChunk(filename, docTitle, currentSection, buffer);
    }

    // 根据“文件名+章节名”生成确定性 UUID，保证多次重启写入 Qdrant 幂等覆盖不重复
    private void flushChunk(String filename, String docTitle, String sectionTitle, StringBuilder buffer) {
        String content = buffer.toString().trim();
        buffer.setLength(0);
        if (content.isEmpty()) {
            return;
        }
        String deterministicId = UUID.nameUUIDFromBytes((filename + "::" + sectionTitle).getBytes(StandardCharsets.UTF_8)).toString();
        localChunks.add(new PolicyChunk(deterministicId, docTitle, sectionTitle, content));
    }

    private List<PolicyChunk> localKeywordSearch(String query) {
        String q = query == null ? "" : query.trim();
        record ScoredChunk(PolicyChunk chunk, int score) {
        }
        List<ScoredChunk> scored = new ArrayList<>();
        for (PolicyChunk chunk : localChunks) {
            String fullText = chunk.docTitle() + " " + chunk.sectionTitle() + " " + chunk.content();
            int score = getScore(q, fullText);
            scored.add(new ScoredChunk(chunk, score));
        }
        scored.sort(Comparator.comparingInt(ScoredChunk::score).reversed());
        return scored.stream().limit(3).map(ScoredChunk::chunk).toList();
    }

    private static int getScore(String q, String fullText) {
        int score = 0;
        // 使用中文二元字符（Bigram）重叠度加核心词加权作为离线兜底打分策略
        for (int i = 0; i < q.length() - 1; i++) {
            String bigram = q.substring(i, i + 2);
            if (fullText.contains(bigram)) {
                score += 2;
            }
        }
        if (q.contains("耳机") && fullText.contains("耳机")) {
            score += 10;
        }
        if (q.contains("拆封") && fullText.contains("拆封")) {
            score += 10;
        }
        if (q.contains("运费") && fullText.contains("运费")) {
            score += 10;
        }
        if (q.contains("退款") && fullText.contains("到账")) {
            score += 6;
        }
        return score;
    }
}
