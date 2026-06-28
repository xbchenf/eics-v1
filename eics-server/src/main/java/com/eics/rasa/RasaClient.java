package com.eics.rasa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Recover;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

/**
 * Rasa HTTP 客户端 — 带重试机制
 */
@Slf4j
@Component
public class RasaClient {

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final String rasaUrl;

    public RasaClient(ObjectMapper objectMapper,
                      @Value("${rasa.callback-url}") String rasaUrl) {
        this.objectMapper = objectMapper;
        this.rasaUrl = rasaUrl;
        this.restTemplate = new RestTemplate();
    }

    /**
     * 发送消息到 Rasa webhook，失败自动重试 3 次（指数退避）
     */
    @Retryable(retryFor = Exception.class, maxAttempts = 3,
               backoff = @Backoff(delay = 500, multiplier = 2))
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> sendMessage(String senderId, String message) {
        try {
            String body = objectMapper.writeValueAsString(Map.of(
                    "sender", senderId,
                    "message", message
            ));

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> entity = new HttpEntity<>(body, headers);

            ResponseEntity<String> response = restTemplate.postForEntity(rasaUrl, entity, String.class);

            if (response.getStatusCode() == HttpStatus.OK && response.getBody() != null) {
                JsonNode root = objectMapper.readTree(response.getBody());
                return objectMapper.convertValue(root, List.class);
            }
            return List.of();
        } catch (Exception e) {
            // 抛出以触发 @Retryable 重试
            throw new RuntimeException("Rasa 调用失败: " + e.getMessage(), e);
        }
    }

    /** 重试耗尽后的兜底 — 返回空列表，由上层处理 */
    @Recover
    public List<Map<String, Object>> recoverSendMessage(Exception e, String senderId, String message) {
        log.error("Rasa 调用重试耗尽: senderId={}, error={}", senderId, e.getMessage());
        return List.of();
    }

    /**
     * 通知 Rasa 重置指定会话的对话状态
     * 在人工坐席关闭会话后调用，确保下次用户发消息时 Rasa 从初始状态开始
     */
    public void restartConversation(String senderId) {
        try {
            // 从 webhook URL 推导 Rasa Core 基地址
            // callback-url 格式: http://host:5005/webhooks/rest/webhook
            String baseUrl = rasaUrl.replace("/webhooks/rest/webhook", "");
            String restartUrl = baseUrl + "/conversations/" + senderId + "/tracker/events";

            // 发送 restart 事件清空 Rasa tracker
            String body = "[{\"event\": \"restart\"}]";
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> entity = new HttpEntity<>(body, headers);

            restTemplate.put(restartUrl, entity);
            log.info("已通知 Rasa 重置会话: senderId={}", senderId);
        } catch (Exception e) {
            log.warn("通知 Rasa 重置会话失败 (非致命): senderId={}, error={}",
                    senderId, e.getMessage());
        }
    }
}
