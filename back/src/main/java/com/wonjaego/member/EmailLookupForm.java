package com.wonjaego.member;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

// 아이디 찾기 / 비밀번호 재설정 요청 폼 — 둘 다 이메일 하나만 받는다.
@Getter
@Setter
public class EmailLookupForm {

    @NotBlank
    @Email
    private String email;

    // 앞뒤 공백은 형식 검사 전에 지운다(가입 폼과 같음). 소문자 변환을 포함한 정규화는 서비스가 한다.
    public void setEmail(String email) {
        this.email = email == null ? null : email.trim();
    }
}
