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
 * AI 사용 관문 — AI 기능은 이곳을 거쳐 호출한다.
 * 1) 이번 달(한국 시간) 사용량이 적용 요금제의 월 한도에 이르렀으면 AI를 부르지 않고 AiLimitExceededException.
 * 2) AI를 호출한다. 3) 성공했을 때만 사용량을 1 늘린다 — 실패(예외)하면 아무것도 세지 않는다.
 *
 * 동시성(스펙 결정): 확인과 증가 사이에 수 초짜리 AI 호출이 끼어 있어, 같은 Member의 동시 요청은 한도를 1~2회
 * 넘을 수 있다. 1인 셀러 앱이라 허용하고 확인 단계에서 잠그지 않는다. 증가 자체는 원자적이다.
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
        checkLimit(memberId, feature);
        T result = aiCall.get();
        try {
            increment(memberId, feature);
        } catch (DataAccessException e) {
            // AI 결과는 이미 받았다 — 사용량 기록 실패로 사용자에게 오류를 주지 않고, 놓친 1회는 로그로 남긴다.
            log.error("AI 사용량 기록 실패: memberId={}, feature={}", memberId, feature, e);
        }
        return result;
    }

    private void checkLimit(Long memberId, AiFeature feature) {
        Plan plan = planService.currentPlan(memberId);
        Integer limit = planLimits.limitOf(plan, feature);
        if (limit == null) {
            return; // 무제한 — 사용량을 읽을 필요도 없다.
        }
        int used = aiUsageRepository.findByMemberIdAndFeatureAndUsageMonth(memberId, feature, currentMonth())
                .map(AiUsage::getCount)
                .orElse(0);
        if (new MonthlyUsage.FeatureUsage(feature, used, limit).exhausted()) {
            throw new AiLimitExceededException(feature, plan, limit, used);
        }
    }

    /** 내 요금제·관리자 화면용: 요금제 상태와 기능별 이번 달 사용량/한도(한 번 판단한 적용 요금제 기준). */
    @Transactional(readOnly = true)
    public MonthlyUsage monthlyUsage(Long memberId) {
        PlanStatus status = planService.status(memberId);
        Plan plan = status.applied();
        Map<AiFeature, Integer> counts = aiUsageRepository.findByMemberIdAndUsageMonth(memberId, currentMonth())
                .stream()
                .collect(Collectors.toMap(AiUsage::getFeature, AiUsage::getCount));
        List<MonthlyUsage.FeatureUsage> features = Arrays.stream(AiFeature.values())
                .map(feature -> new MonthlyUsage.FeatureUsage(feature,
                        counts.getOrDefault(feature, 0), planLimits.limitOf(plan, feature)))
                .toList();
        return new MonthlyUsage(status, features);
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
