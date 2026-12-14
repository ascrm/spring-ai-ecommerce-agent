package com.agent.service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 智能客服 Agent 工作台后端启动类
 */
@SpringBootApplication
public class AgentApplication {

    /**
     * 应用主入口
     */
    public static void main(String[] args) {
        SpringApplication.run(AgentApplication.class, args);
    }
}
