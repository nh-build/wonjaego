package com.wonjaego.member;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class WithdrawalForm {

    @NotBlank(message = "현재 비밀번호를 입력해주세요.")
    private String currentPassword;

    @AssertTrue(message = "모든 데이터가 삭제되며 되돌릴 수 없음을 확인해주세요.")
    private boolean confirmed;
}
