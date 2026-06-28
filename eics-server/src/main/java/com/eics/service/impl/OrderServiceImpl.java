package com.eics.service.impl;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.eics.entity.CsServiceOrder;
import com.eics.entity.CsChatSession;
import com.eics.mapper.CsServiceOrderMapper;
import com.eics.mapper.CsChatSessionMapper;
import com.eics.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {

    private final CsServiceOrderMapper orderMapper;
    private final CsChatSessionMapper sessionMapper;

    @Override
    @Transactional
    public CsServiceOrder createOrder(Map<String, String> params) {
        CsServiceOrder order = new CsServiceOrder();
        order.setSessionId(params.get("session_id"));
        order.setPhone(params.get("phone"));
        order.setFaultDescription(params.get("fault_description"));
        order.setDeviceId(params.getOrDefault("device_id", ""));
        order.setIssueType(params.getOrDefault("issue_type", "OTHER"));
        order.setStatus("PENDING");
        orderMapper.insert(order);

        // 更新会话状态
        CsChatSession session = sessionMapper.selectById(params.get("session_id"));
        if (session != null && "BOT".equals(session.getStatus())) {
            session.setStatus("WAITING");
            sessionMapper.updateById(session);
        }

        log.info("工单创建成功: orderId={}, phone={}", order.getId(),
                order.getPhone().replaceAll("(\\d{3})\\d{4}(\\d{4})", "$1****$2"));
        return order;
    }

    @Override
    public CsServiceOrder getById(String orderId) {
        return orderMapper.selectById(orderId);
    }

    @Override
    @Transactional
    public void assign(String orderId, Long agentId) {
        CsServiceOrder order = orderMapper.selectById(orderId);
        if (order != null) {
            order.setAgentId(agentId);
            order.setStatus("PROCESSING");
            orderMapper.updateById(order);
            log.info("工单 {} 已分配给坐席 {}", orderId, agentId);
        }
    }

    @Override
    @Transactional
    public void resolve(String orderId) {
        CsServiceOrder order = orderMapper.selectById(orderId);
        if (order != null) {
            order.setStatus("RESOLVED");
            order.setResolveTime(LocalDateTime.now());
            orderMapper.updateById(order);
            log.info("工单 {} 已解决", orderId);
        }
    }
}
