package com.agent.service.repository;

import com.agent.service.domain.entity.ChatSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 客服会话数据访问接口
 */
public interface ChatSessionRepository extends JpaRepository<ChatSession, String> {

    // 获取指定用户最近一次活跃的会话
    Optional<ChatSession> findFirstByUserIdOrderByUpdatedAtDesc(String userId);
}
