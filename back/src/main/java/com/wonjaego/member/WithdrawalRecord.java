package com.wonjaego.member;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 탈퇴 기록 — 회원 탈퇴 사실만 남긴다. 의도적으로 이 네 값 말고는 아무것도 담지 않는다:
 * 이메일·아이디·상호명 같은 식별 정보를 넣으면 이 기록 자체가 개인정보가 된다(ADR 0010).
 * memberId는 FK가 아니다 — 가리키는 Member는 이미 삭제되고 없다. 1년 뒤 삭제된다.
 * BaseEntity를 상속하지 않는다: created_at/updated_at 같은 추가 컬럼도 두지 않기 위해서다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "withdrawal_records")
public class WithdrawalRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long memberId;

    // 약관 동의 기능 도입 전 계정은 동의 기록이 없으므로 nullable.
    private LocalDateTime termsAgreedAt;

    private LocalDateTime privacyAgreedAt;

    @Column(nullable = false)
    private LocalDateTime withdrawnAt;

    public WithdrawalRecord(Long memberId, LocalDateTime termsAgreedAt, LocalDateTime privacyAgreedAt,
                            LocalDateTime withdrawnAt) {
        this.memberId = memberId;
        this.termsAgreedAt = termsAgreedAt;
        this.privacyAgreedAt = privacyAgreedAt;
        this.withdrawnAt = withdrawnAt;
    }
}
