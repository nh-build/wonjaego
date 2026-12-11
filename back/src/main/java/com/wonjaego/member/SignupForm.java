package com.wonjaego.member;

import com.wonjaego.legal.ConsentItem;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.EnumSet;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SignupForm {

    @NotBlank
    private String username;

    @NotBlank
    private String password;

    @NotBlank
    private String businessName;

    // 필수 입력 — 아이디찾기/비밀번호재설정이 이 값으로 계정을 조회하므로 비워둘 수 없다.
    // (기존에 이미 가입된, email이 비어 있는 계정은 그대로 유효 — 이건 신규 가입에만 적용.)
    @NotBlank
    @Email
    private String email;

    // 앞뒤 공백만 형식 검사 전에 지운다 — " Nana@X.com " 이 형식 오류가 아니라 같은 이메일로 다뤄지게.
    // 소문자 변환을 포함한 정규화는 가입 서비스(EmailNormalizer)가 한다. 폼을 다시 보일 때는 입력한 대소문자 그대로다.
    public void setEmail(String email) {
        this.email = email == null ? null : email.trim();
    }

    // 필수 약관 동의 — "전체 동의"는 화면(JS) 편의 기능일 뿐 서버로 오지 않고, 서버는 항목별로만 검증한다.
    @AssertTrue(message = "이용약관에 동의해주세요.")
    private boolean agreeTermsOfService;

    @AssertTrue(message = "개인정보 수집·이용에 동의해주세요.")
    private boolean agreePrivacyCollection;

    @AssertTrue(message = "만 14세 이상만 가입할 수 있어요.")
    private boolean agreeAgeOver14;

    public Set<ConsentItem> agreedConsentItems() {
        Set<ConsentItem> items = EnumSet.noneOf(ConsentItem.class);
        if (agreeTermsOfService) {
            items.add(ConsentItem.TERMS_OF_SERVICE);
        }
        if (agreePrivacyCollection) {
            items.add(ConsentItem.PRIVACY_COLLECTION);
        }
        if (agreeAgeOver14) {
            items.add(ConsentItem.AGE_OVER_14);
        }
        return items;
    }
}
