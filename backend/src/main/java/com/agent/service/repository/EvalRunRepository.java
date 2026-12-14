package com.agent.service.repository;

import com.agent.service.domain.entity.EvalRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 评测历史记录数据访问接口
 */
public interface EvalRunRepository extends JpaRepository<EvalRun, String> {

    // 按评测时间倒序获取最近 15 次评测批次
    List<EvalRun> findTop15ByOrderByCreatedAtDesc();
}
