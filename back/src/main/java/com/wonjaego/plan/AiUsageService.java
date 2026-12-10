package com.wonjaego.plan;

import com.wonjaego.member.MemberRepository;
import java.time.Clock;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 사용 관문 — AI 기능은 이곳을 거쳐 호출한다. 호출이 성공했을 때만 이번 달(한국 시간) 사용량을 1 늘리고,
 * 실패(예외)하면 아무것도 세지 않는다. 월 한도로 막는 일은 다음 단계에서 이 관문에 더한다.
 *
 * 전제: use() 는 트랜잭션 밖(컨트롤러 → 서비스)에서 부른다. 수 초 걸리는 AI 호출 동안 DB 트랜잭션을 잡지 않고,
 * 사용량 증가는 저장소 메서드가 각자 짧은 트랜잭션으로 한다. AiUsageOutsideTransactionTest 가 이 경로를 지킨다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiUsageService {

    private final AiUsageRepository aiUsageRepository;
    private final MemberRepository memberRepository;
    private final PlanLimits planLimits;
    private final PlanService planService;
    private final Clock clock;

    public <T> T use(Long memberId, AiFeature feature, Supplier<T> aiCall) {
        T result = aiCall.get();
        try {
            increment(memberId, feature);
        } catch (DataAccessException e) {
            // AI 결과는 이미 받았다 — 사용량 기록 실패로 사용자에게 오류를 주지 않고, 놓친 1회는 로그로 남긴다.
            log.error("AI 사용량 기록 실패: memberId={}, feature={}", memberId, feature, e);
        }
        return result;
    }

    /** 내 요금제 화면용: 적용 요금제와 기능별 이번 달 사용량/한도. */
    @Transactional(readOnly = true)
    public MonthlyUsage monthlyUsage(Long memberId) {
        Plan plan = planService.currentPlan(memberId);
        Map<AiFeature, Integer> counts = aiUsageRepository.findByMemberIdAndUsageMonth(memberId, currentMonth())
                .stream()
                .collect(Collectors.toMap(AiUsage::getFeature, AiUsage::getCount));
        List<MonthlyUsage.FeatureUsage> features = Arrays.stream(AiFeature.values())
                .map(feature -> new MonthlyUsage.FeatureUsage(feature,
                        counts.getOrDefault(feature, 0), planLimits.limitOf(plan, feature)))
                .toList();
        return new MonthlyUsage(plan, features);
    }

    // 저장소 메서드가 각자 트랜잭션을 연다(관문은 수 초 걸리는 AI 호출을 트랜잭션 밖에서 기다린다).
    // 이번 달 첫 사용을 두 요청이 동시에 만들면 한쪽이 유일 제약에 걸린다 — 그때는 이미 생긴 행을 올린다.
    private void increment(Long memberId, AiFeature feature) {
        String month = currentMonth();
        if (aiUsageRepository.increment(memberId, feature, month) > 0) {
            return;
        }
        try {
            aiUsageRepository.saveAndFlush(new AiUsage(memberRepository.getReferenceById(memberId), feature, month, 1));
        } catch (DataIntegrityViolationException alreadyCreated) {
            if (aiUsageRepository.increment(memberId, feature, month) == 0) {
                log.warn("AI 사용량 행을 만들지도 올리지도 못했다: memberId={}, feature={}, month={}",
                        memberId, feature, month, alreadyCreated);
            }
        }
    }

    private String currentMonth() {
        return YearMonth.now(clock).toString();
    }
}
