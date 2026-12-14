package com.agent.service.domain.entity;

import com.agent.service.domain.enums.SenderRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 客服会话消息流水实体
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "chat_message")
public class ChatMessage {

    /**
     * 自增主键 ID
     */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 所属会话 ID
     */
    @Column(name = "session_id", nullable = false, length = 64)
    private String sessionId;

    /**
     * 发送方角色（消费者 / AI 坐席 / 人工客服 / 系统通知）
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "sender_role", nullable = false, length = 32)
    private SenderRole senderRole;

    /**
     * 消息正文
     */
    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    /**
     * 扩展元数据 JSON
     */
    @Column(name = "meta_json", columnDefinition = "TEXT")
    private String metaJson;

    /**
     * 消息发送时间
     */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
