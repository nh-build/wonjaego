package com.wonjaego.admin;

import com.wonjaego.member.Member;
import com.wonjaego.member.MemberPrincipal;
import com.wonjaego.member.MemberRepository;
import com.wonjaego.plan.AiUsageService;
import com.wonjaego.plan.MonthlyUsage;
import com.wonjaego.plan.PastExpiryDateException;
import com.wonjaego.plan.PlanService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

// 관리자 회원 조회(/admin/** 는 SecurityConfig 에서 ADMIN 만 통과). 아이디로 Member를 찾아 적용 요금제,
// 저장된 구독, 이번 달 AI 사용량/한도, 요금제 변경 이력을 보여 주고 PRO를 켜고 끈다.
// 켜기·끄기 뒤에는 같은 Member의 조회 결과로 돌아간다(PRG).
@Controller
@RequiredArgsConstructor
public class AdminSubscriptionController {

    private static final String PAGE = "/admin/subscriptions";

    private final MemberRepository memberRepository;
    private final AiUsageService aiUsageService;
    private final PlanService planService;
    private final Clock clock;

    @GetMapping(PAGE)
    public String lookup(@RequestParam(required = false) String username, Model model) {
        String query = normalize(username);
        model.addAttribute("query", query);
        if (query.isEmpty()) {
            return "admin/subscriptions";
        }
        findMember(query).ifPresentOrElse(member -> addMemberAttributes(model, member),
                () -> model.addAttribute("notFound", true));
        return "admin/subscriptions";
    }

    @PostMapping(PAGE + "/pro")
    public String grantPro(@AuthenticationPrincipal MemberPrincipal principal,
                           @RequestParam String username,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiresOn,
                           Model model, RedirectAttributes redirectAttributes) {
        String query = normalize(username);
        Optional<Member> member = findMember(query);
        if (member.isPresent()) {
            try {
                planService.grantPro(principal.getUsername(), member.get().getId(), expiresOn);
            } catch (PastExpiryDateException e) {
                model.addAttribute("query", query);
                model.addAttribute("grantError", e.getMessage());
                addMemberAttributes(model, member.get());
                return "admin/subscriptions";
            }
            redirectAttributes.addFlashAttribute("message", "PRO를 켰습니다.");
        }
        return redirectToLookup(query);
    }

    @PostMapping(PAGE + "/free")
    public String revokePro(@AuthenticationPrincipal MemberPrincipal principal,
                            @RequestParam String username, RedirectAttributes redirectAttributes) {
        String query = normalize(username);
        findMember(query).ifPresent(member -> {
            planService.revokePro(principal.getUsername(), member.getId());
            redirectAttributes.addFlashAttribute("message", "PRO를 껐습니다.");
        });
        return redirectToLookup(query);
    }

    private void addMemberAttributes(Model model, Member member) {
        model.addAttribute("member", member);
        MonthlyUsage usage = aiUsageService.monthlyUsage(member.getId());
        model.addAttribute("usage", usage);
        model.addAttribute("planStatus", usage.planStatus());
        model.addAttribute("history", planService.history(member.getId()));
        model.addAttribute("defaultExpiresOn", LocalDate.now(clock).plusMonths(1));
    }

    private Optional<Member> findMember(String username) {
        return username.isEmpty() ? Optional.empty() : memberRepository.findByUsername(username);
    }

    private static String redirectToLookup(String username) {
        return "redirect:" + UriComponentsBuilder.fromPath(PAGE).queryParam("username", username)
                .encode().build().toUriString();
    }

    // 아이디 입력 정리: 앞뒤 공백을 지우고 null 은 빈 문자열로.
    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }
}
