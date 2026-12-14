package com.agent.service.repository;

import com.agent.service.domain.entity.CustomerAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 消费者账号数据访问接口
 */
public interface CustomerAccountRepository extends JpaRepository<CustomerAccount, String> {

    // 按用户 ID 升序查询所有演示账号
    List<CustomerAccount> findAllByOrderByUserIdAsc();
}
