package com.agent.service.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 消费者账号实体（对应演示沙箱中的模拟登录账号）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "customer_account")
public class CustomerAccount {

    /**
     * 用户唯一标识（如 user_a / user_b）
     */
    @Id
    @Column(name = "user_id", length = 64)
    private String userId;

    /**
     * 登录用户名
     */
    @Column(name = "username", nullable = false, length = 64)
    private String username;

    /**
     * 前端界面展示昵称
     */
    @Column(name = "display_name", nullable = false, length = 64)
    private String displayName;

    /**
     * 脱敏手机号
     */
    @Column(name = "phone", nullable = false, length = 32)
    private String phone;
}
