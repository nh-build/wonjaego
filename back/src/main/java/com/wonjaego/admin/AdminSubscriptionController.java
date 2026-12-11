package com.wonjaego.admin;

import com.wonjaego.member.MemberRepository;
import com.wonjaego.plan.AiUsageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

// 관리자 회원 조회(/admin/** 는 SecurityConfig 에서 ADMIN 만 통과). 아이디로 Member를 찾아
// 적용 요금제와 이번 달 AI 사용량/한도를 보여 준다. PRO 켜기·끄기와 변경 이력은 요금제 티켓 05에서 붙는다.
@Controller
@RequiredArgsConstructor
public class AdminSubscriptionController {

    private final MemberRepository memberRepository;
    private final AiUsageService aiUsageService;

    @GetMapping("/admin/subscriptions")
    public String lookup(@RequestParam(required = false) String username, Model model) {
        String query = username == null ? "" : username.trim();
        model.addAttribute("query", query);
        if (query.isEmpty()) {
            return "admin/subscriptions";
        }
        memberRepository.findByUsername(query).ifPresentOrElse(member -> {
            model.addAttribute("member", member);
            model.addAttribute("usage", aiUsageService.monthlyUsage(member.getId()));
        }, () -> model.addAttribute("notFound", true));
        return "admin/subscriptions";
    }
}
