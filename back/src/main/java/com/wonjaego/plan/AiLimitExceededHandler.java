package com.wonjaego.plan;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 한도 초과 응답 계약(모든 AI 기능 공통): HTTP 429 +
 * { code: "AI_LIMIT_EXCEEDED", feature, plan, limit, used, planUrl: "/plan" }.
 * 화면 스크립트(/js/upgrade-sheet.js)가 이 본문으로 업그레이드 안내 팝업을 채운다.
 */
@RestControllerAdvice
public class AiLimitExceededHandler {

    @ExceptionHandler(AiLimitExceededException.class)
    public ResponseEntity<Map<String, Object>> handle(AiLimitExceededException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of(
                "code", "AI_LIMIT_EXCEEDED",
                "feature", e.getFeature().name(),
                "plan", e.getPlan().name(),
                "limit", e.getLimit(),
                "used", e.getUsed(),
                "planUrl", "/plan"));
    }
}
