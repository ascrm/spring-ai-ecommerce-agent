package com.agent.service.service;

import com.agent.service.domain.entity.ChatMessage;
import com.agent.service.domain.enums.SenderRole;
import com.agent.service.domain.enums.SessionStatus;
import com.agent.service.repository.ChatMessageRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 会话记忆与 Redis 状态/并发锁管理服务
 * 负责维护滑动窗口对话上下文、缓存会话四态、提供退款分布式幂等锁及统计风控拦截次数
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionMemoryService {

    // Redis Key 前缀定义
    private static final String MEMORY_KEY_PREFIX = "agent:memory:";
    private static final String STATE_KEY_PREFIX = "agent:session:state:";
    private static final String REFUND_LOCK_PREFIX = "agent:lock:refund:";
    private static final String RISK_BLOCK_COUNT_KEY = "agent:metrics:blocked_count";

    private final StringRedisTemplate redisTemplate;
    private final ChatMessageRepository chatMessageRepository;
    private final ObjectMapper objectMapper;

    // 滑动窗口保留的最近消息条数
    @Value("${app.memory.max-messages:12}")
    private int maxMessages;

    // Redis 记忆键过期时间（分钟）
    @Value("${app.memory.ttl-minutes:120}")
    private long ttlMinutes;

    /**
     * 缓存在 Redis 中的单条记忆结构
     */
    public record MemoryTurn(String role, String content) {
    }

    /**
     * 读取指定会话的最近若干轮对话记忆（优先走 Redis，未命中时从 PostgreSQL 回源加载）
     */
    public List<MemoryTurn> getRecentMessages(String sessionId) {
        String key = MEMORY_KEY_PREFIX + sessionId;
        try {
            List<String> rawList = redisTemplate.opsForList().range(key, 0, -1);
            if (rawList != null && !rawList.isEmpty()) {
                List<MemoryTurn> turns = new ArrayList<>(rawList.size());
                for (String json : rawList) {
                    turns.add(objectMapper.readValue(json, MemoryTurn.class));
                }
                return turns;
            }
        } catch (Exception ex) {
            log.warn("Redis read memory failed for session {}, falling back to PostgreSQL: {}", sessionId, ex.getMessage());
        }

        // 缓存未命中兜底：从 PostgreSQL 回源截取最近 maxMessages 条记录并回写 Redis
        List<ChatMessage> persisted = chatMessageRepository.findBySessionIdOrderByIdAsc(sessionId);
        List<MemoryTurn> hydrated = new ArrayList<>();
        for (ChatMessage msg : persisted) {
            if (msg.getSenderRole() == SenderRole.USER || msg.getSenderRole() == SenderRole.AI
                    || msg.getSenderRole() == SenderRole.HUMAN_AGENT) {
                hydrated.add(new MemoryTurn(msg.getSenderRole().name(), msg.getContent()));
            }
        }
        int fromIdx = Math.max(0, hydrated.size() - maxMessages);
        List<MemoryTurn> window = hydrated.subList(fromIdx, hydrated.size());
        cacheWindow(key, window);
        return new ArrayList<>(window);
    }

    /**
     * 追加一条新消息到 Redis 滑动窗口，并裁剪超出长度的历史消息
     */
    public void appendMessage(String sessionId, SenderRole role, String content) {
        if (role != SenderRole.USER && role != SenderRole.AI && role != SenderRole.HUMAN_AGENT) {
            return;
        }
        String key = MEMORY_KEY_PREFIX + sessionId;
        try {
            String json = objectMapper.writeValueAsString(new MemoryTurn(role.name(), content));
            redisTemplate.opsForList().rightPush(key, json);
            redisTemplate.opsForList().trim(key, -maxMessages, -1);
            redisTemplate.expire(key, Duration.ofMinutes(ttlMinutes));
        } catch (Exception ex) {
            log.warn("Redis append memory failed for session {}: {}", sessionId, ex.getMessage());
        }
    }

    /**
     * 缓存当前会话的四态生命周期状态
     */
    public void cacheSessionStatus(String sessionId, SessionStatus status) {
        try {
            redisTemplate.opsForValue().set(
                    STATE_KEY_PREFIX + sessionId,
                    status.name(),
                    Duration.ofMinutes(ttlMinutes)
            );
        } catch (Exception ex) {
            log.warn("Redis cache session status failed: {}", ex.getMessage());
        }
    }

    /**
     * 基于 SETNX 尝试获取订单售后分布式锁（10 秒自动过期），防止并发重复建单
     */
    public boolean tryAcquireRefundLock(String orderNo) {
        try {
            Boolean acquired = redisTemplate.opsForValue()
                    .setIfAbsent(REFUND_LOCK_PREFIX + orderNo, "1", Duration.ofSeconds(10));
            return Boolean.TRUE.equals(acquired);
        } catch (Exception ex) {
            log.warn("Redis refund lock unavailable for {}: {}", orderNo, ex.getMessage());
            return true;
        }
    }

    /**
     * 释放订单售后分布式锁
     */
    public void releaseRefundLock(String orderNo) {
        try {
            redisTemplate.delete(REFUND_LOCK_PREFIX + orderNo);
        } catch (Exception ex) {
            log.warn("Redis release refund lock failed for {}: {}", orderNo, ex.getMessage());
        }
    }

    /**
     * 累加一次风控拦截计数（供右侧决策透视面板展示）
     */
    public void incrementBlockedRiskCount() {
        try {
            redisTemplate.opsForValue().increment(RISK_BLOCK_COUNT_KEY);
        } catch (Exception ex) {
            log.warn("Redis increment blocked count failed: {}", ex.getMessage());
        }
    }

    /**
     * 读取累计风控拦截次数
     */
    public long getBlockedRiskCount() {
        try {
            String val = redisTemplate.opsForValue().get(RISK_BLOCK_COUNT_KEY);
            return val == null ? 0L : Long.parseLong(val);
        } catch (Exception ex) {
            return 0L;
        }
    }

    /**
     * 重置沙箱时清空所有 agent:* 相关的 Redis 缓存与计数器
     */
    public void clearAllSandboxKeys() {
        try {
            Set<String> keys = redisTemplate.keys("agent:*");
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
        } catch (Exception ex) {
            log.warn("Redis clear sandbox keys failed: {}", ex.getMessage());
        }
    }

    private void cacheWindow(String key, List<MemoryTurn> window) {
        if (window.isEmpty()) {
            return;
        }
        try {
            List<String> serialized = new ArrayList<>(window.size());
            for (MemoryTurn turn : window) {
                serialized.add(objectMapper.writeValueAsString(turn));
            }
            redisTemplate.delete(key);
            redisTemplate.opsForList().rightPushAll(key, serialized);
            redisTemplate.expire(key, Duration.ofMinutes(ttlMinutes));
        } catch (JsonProcessingException ex) {
            log.warn("Serialize memory window failed: {}", ex.getMessage());
        }
    }
}
