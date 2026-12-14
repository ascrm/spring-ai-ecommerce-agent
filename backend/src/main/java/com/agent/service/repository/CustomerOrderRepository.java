package com.agent.service.repository;

import com.agent.service.domain.entity.CustomerOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 消费者订单数据访问接口
 */
public interface CustomerOrderRepository extends JpaRepository<CustomerOrder, String> {

    // 查询指定用户自己的订单（按创建时间倒序）
    List<CustomerOrder> findByUserIdOrderByCreatedAtDesc(String userId);

    // 查询沙箱全量订单（用于右侧数据台账演示）
    List<CustomerOrder> findAllByOrderByCreatedAtDesc();
}
