package com.wonjaego.legal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

// 앱스토어 제출용 공개 URL — 로그인 여부와 상관없이 같은 내용을 보여준다(SecurityConfig permitAll).
@Controller
public class LegalController {

    private final String effectiveDate;
    private final String businessName;
    private final String businessRegistrationNumber;

    public LegalController(@Value("${wonjaego.legal.effective-date:}") String effectiveDate,
                           @Value("${wonjaego.legal.business-name:}") String businessName,
                           @Value("${wonjaego.legal.business-registration-number:}") String businessRegistrationNumber) {
        this.effectiveDate = effectiveDate;
        this.businessName = businessName;
        this.businessRegistrationNumber = businessRegistrationNumber;
    }

    @GetMapping("/terms")
    public String terms(Model model) {
        addCommonAttributes(model, LegalDocuments.TERMS_OF_SERVICE_VERSION);
        return "legal/terms";
    }

    @GetMapping("/privacy")
    public String privacy(Model model) {
        addCommonAttributes(model, LegalDocuments.PRIVACY_POLICY_VERSION);
        return "legal/privacy";
    }

    private void addCommonAttributes(Model model, String documentVersion) {
        model.addAttribute("documentVersion", documentVersion);
        model.addAttribute("effectiveDate", effectiveDate);
        model.addAttribute("businessName", businessName);
        model.addAttribute("businessRegistrationNumber", businessRegistrationNumber);
    }
}
