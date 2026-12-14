package com.agent.service.repository;

import com.agent.service.domain.entity.RefundTicket;
import com.agent.service.domain.enums.TicketStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 售后工单数据访问接口
 */
public interface RefundTicketRepository extends JpaRepository<RefundTicket, String> {

    // 查询指定订单是否已存在指定状态的工单（用于防重复提交校验）
    Optional<RefundTicket> findFirstByOrderNoAndStatusInOrderByCreatedAtDesc(
            String orderNo,
            Collection<TicketStatus> statuses
    );

    // 按创建时间倒序查询全量工单台账
    List<RefundTicket> findAllByOrderByCreatedAtDesc();

    // 按状态统计工单数量（用于透视面板指标）
    long countByStatus(TicketStatus status);
}
