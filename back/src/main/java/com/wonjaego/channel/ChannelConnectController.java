package com.wonjaego.channel;

import com.wonjaego.integration.smartstore.SmartstoreApiException;
import com.wonjaego.integration.smartstore.SmartstoreAuthService;
import com.wonjaego.integration.smartstore.SmartstoreFailureGuide;
import com.wonjaego.member.MemberPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequiredArgsConstructor
public class ChannelConnectController {

    private final ChannelCredentialService channelCredentialService;
    private final ChannelCredentialRepository channelCredentialRepository;
    private final ChannelAvailability channelAvailability;
    private final SmartstoreAuthService smartstoreAuthService;
    private final SmartstoreFailureGuide smartstoreFailureGuide;

    @GetMapping("/channels/connect")
    public String form(@AuthenticationPrincipal MemberPrincipal principal,
                       @RequestParam(required = false) ChannelType channelType, Model model) {
        ChannelConnectForm form = new ChannelConnectForm();
        if (channelType != null && channelAvailability.isOpen(channelType, principal.getUsername())) {
            form.setChannelType(channelType);
        }
        model.addAttribute("form", form);
        addFormOptions(principal, model);
        return "channels/connect";
    }

    @PostMapping("/channels/connect")
    public String connect(@AuthenticationPrincipal MemberPrincipal principal,
                           @Valid @ModelAttribute("form") ChannelConnectForm form,
                           BindingResult bindingResult,
                           Model model) {
        if (!bindingResult.hasErrors()) {
            if (!channelAvailability.isOpen(form.getChannelType(), principal.getUsername())) {
                bindingResult.reject("invalid", "아직 연동을 지원하지 않는 채널이에요.");
            } else if (isBlank(form.getAccessKey()) || isBlank(form.getSecretKey())) {
                bindingResult.reject("invalid", form.getChannelType() == ChannelType.SMARTSTORE
                        ? "애플리케이션 ID와 시크릿을 모두 입력해주세요."
                        : "Access Key와 Secret Key를 모두 입력해주세요.");
            } else {
                try {
                    // 연동만 한다 — 상품 가져오기는 관리 화면에서 역할을 상품 소스로 정한 뒤
                    // 별도로 트리거하는 동작이다 (연동 먼저 → 관리화면에서 역할 선택).
                    ChannelCredential credential = connect(principal.getMemberId(), form.getChannelType(),
                            form.getAccessKey().trim(), form.getSecretKey().trim());
                    return "redirect:/channels/" + credential.getId();
                } catch (SmartstoreApiException e) {
                    bindingResult.reject("invalid", smartstoreFailureGuide.messageFor(e.getReason()));
                }
            }
        }
        model.addAttribute("form", form);
        addFormOptions(principal, model);
        return "channels/connect";
    }

    private ChannelCredential connect(Long memberId, ChannelType channelType, String accessKey, String secretKey) {
        if (channelType == ChannelType.SMARTSTORE) {
            return smartstoreAuthService.connect(memberId, accessKey, secretKey);
        }
        return channelCredentialService.connect(memberId, channelType, accessKey, secretKey);
    }

    private void addFormOptions(MemberPrincipal principal, Model model) {
        model.addAttribute("channelTypes", ChannelType.values());
        model.addAttribute("openTypes", channelAvailability.openTypes(principal.getUsername()));
        model.addAttribute("zigzagConnected", isConnected(principal, ChannelType.ZIGZAG));
        model.addAttribute("smartstoreConnected", isConnected(principal, ChannelType.SMARTSTORE));
        model.addAttribute("smartstoreServerIp", smartstoreFailureGuide.getServerIp());
    }

    private boolean isConnected(MemberPrincipal principal, ChannelType channelType) {
        return channelCredentialRepository.findByMemberIdAndChannelType(principal.getMemberId(), channelType)
                .filter(credential -> credential.getStatus() == ChannelConnectionStatus.CONNECTED)
                .isPresent();
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
