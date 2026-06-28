package com.eics.controller;

import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.eics.auth.JwtUtil;
import com.eics.common.Result;
import com.eics.entity.CsAgent;
import com.eics.mapper.CsAgentMapper;
import com.eics.security.LoginRateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Tag(name = "认证", description = "坐席登录 / Token 签发")
@Slf4j
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final CsAgentMapper agentMapper;
    private final JwtUtil jwtUtil;
    private final LoginRateLimiter rateLimiter;

    @Operation(summary = "坐席登录", description = "用户名密码登录，返回 JWT Token。同一 IP 5 次失败后锁定 15 分钟")
    @PostMapping("/login")
    public Result<Map<String, Object>> login(@RequestBody Map<String, String> request,
                                              HttpServletRequest servletRequest) {
        String username = request.get("username");
        String password = request.get("password");
        String ip = getClientIp(servletRequest);

        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            return Result.badRequest("用户名和密码不能为空");
        }

        // 检查是否被限速
        if (!rateLimiter.allow(ip)) {
            long remaining = rateLimiter.remainingLockSeconds(ip);
            return Result.fail(429, "登录尝试过于频繁，请 " + (remaining / 60 + 1) + " 分钟后再试");
        }

        CsAgent agent = agentMapper.selectOne(
                new LambdaQueryWrapper<CsAgent>()
                        .eq(CsAgent::getUsername, username)
                        .eq(CsAgent::getStatus, "ACTIVE")
        );

        if (agent == null || !BCrypt.checkpw(password, agent.getPasswordHash())) {
            rateLimiter.recordFailure(ip);
            return Result.fail(401, "用户名或密码错误");
        }

        // 登录成功，清除失败记录
        rateLimiter.clearFailure(ip);
        String token = jwtUtil.createToken(agent.getId(), agent.getUsername(), agent.getRole());
        log.info("坐席登录成功: username={}, role={}", username, agent.getRole());

        return Result.ok(Map.of(
                "token", token,
                "agent_id", agent.getId(),
                "name", agent.getName(),
                "role", agent.getRole()
        ));
    }

    /** 获取客户端真实 IP（考虑代理场景） */
    private String getClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isBlank() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isBlank() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        // X-Forwarded-For 可能包含多个 IP，取第一个
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip;
    }
}
