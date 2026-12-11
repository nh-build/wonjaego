package com.wonjaego.plan;

import com.wonjaego.member.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@RequiredArgsConstructor
public class PlanController {

    private final AiUsageService aiUsageService;

    // 내 요금제: 적용 요금제와 기간(만료일/무기한/만료됨), AI 기능별 이번 달 사용량/월 한도, PRO 혜택, 문의하기.
    @GetMapping("/plan")
    public String myPlan(@AuthenticationPrincipal MemberPrincipal principal, Model model) {
        MonthlyUsage usage = aiUsageService.monthlyUsage(principal.getMemberId());
        model.addAttribute("usage", usage);
        model.addAttribute("planStatus", usage.planStatus());
        return "plan/index";
    }
}
