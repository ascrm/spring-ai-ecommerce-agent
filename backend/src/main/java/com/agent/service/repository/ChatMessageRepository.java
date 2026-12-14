package com.agent.service.repository;

import com.agent.service.domain.entity.ChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 会话消息流水数据访问接口
 */
public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    // 按消息主键升序读取会话完整聊天记录
    List<ChatMessage> findBySessionIdOrderByIdAsc(String sessionId);
}
