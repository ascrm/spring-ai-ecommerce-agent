package com.agent.service.controller;

import com.agent.service.common.ApiResponse;
import com.agent.service.domain.dto.WorkspaceBootstrapResponse;
import com.agent.service.service.SandboxService;
import com.agent.service.service.WorkspaceQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作台初始化与演示沙箱重置控制器
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class WorkspaceController {

    private final WorkspaceQueryService workspaceQueryService;
    private final SandboxService sandboxService;

    /**
     * 拉取指定模拟登录用户的完整工作台数据（账号、当前会话、历史消息、透视追踪、订单与工单）
     */
    @GetMapping("/workspace/bootstrap")
    public ApiResponse<WorkspaceBootstrapResponse> bootstrap(
            @RequestParam(defaultValue = "user_a") String userId
    ) {
        return ApiResponse.ok(workspaceQueryService.getBootstrap(userId));
    }

    /**
     * 一键重置沙箱业务数据（清空 PostgreSQL 业务表与 Redis 缓存并重新写入初始预置数据）
     */
    @PostMapping("/sandbox/reset")
    public ApiResponse<WorkspaceBootstrapResponse> resetSandbox(
            @RequestParam(defaultValue = "user_a") String userId
    ) {
        sandboxService.resetSandbox();
        return ApiResponse.ok("演示数据已重置", workspaceQueryService.getBootstrap(userId));
    }
}
