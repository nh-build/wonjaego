package com.wonjaego.member;

import com.wonjaego.legal.Consent;
import com.wonjaego.legal.ConsentItem;
import com.wonjaego.legal.ConsentRepository;
import com.wonjaego.legal.MissingRequiredConsentException;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberService {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final ConsentRepository consentRepository;

    // 아이디 찾기 — 이 흐름은 (비밀번호 재설정과 달리) 계정 존재 여부를 감춰야 하는 요건이
    // 없으므로, 찾은 계정의 마스킹된 아이디를 그대로 보여준다. 비어 있으면 "계정 없음".
    // 입력 이메일은 가입 때와 같은 규칙으로 정규화해 찾는다(이메일 하나 = Member 하나).
    @Transactional(readOnly = true)
    public Optional<String> findMaskedUsernameByEmail(String email) {
        return memberRepository.findByEnteredEmail(email)
                .map(member -> UsernameMasker.mask(member.getUsername()));
    }

    // Member와 약관 동의 기록을 한 트랜잭션에서 저장한다 — 가입이 실패하면(아이디 중복 등)
    // 동의 기록도 남지 않고, 필수 동의가 빠지면 Member도 만들지 않는다(ADR 0009).
    @Transactional
    public Member signUp(String username, String rawPassword, String businessName, String email,
                         Set<ConsentItem> agreedItems) {
        Set<ConsentItem> missing = EnumSet.copyOf(ConsentItem.required());
        missing.removeAll(agreedItems);
        if (!missing.isEmpty()) {
            throw new MissingRequiredConsentException(missing);
        }
        String normalizedEmail = EmailNormalizer.normalize(email);
        if (memberRepository.existsByUsername(username)) {
            throw new DuplicateUsernameException(username);
        }
        if (normalizedEmail != null && memberRepository.existsByEmail(normalizedEmail)) {
            throw new DuplicateEmailException();
        }
        Member member = saveNewMember(
                new Member(username, passwordEncoder.encode(rawPassword), businessName, normalizedEmail));
        LocalDateTime agreedAt = LocalDateTime.now();
        for (ConsentItem item : agreedItems) {
            consentRepository.save(new Consent(member, item, agreedAt));
        }
        return member;
    }

    // 저장하며 중복 오류로 바꾼다: 위 검사를 통과한 뒤 다른 요청이 같은 아이디·이메일로 먼저 가입했으면(동시 가입) DB unique 제약이 막는다.
    // 그 위반을 사용자가 보는 같은 중복 오류로 바꾼다. 예외가 나가므로 가입 트랜잭션은 통째로 롤백된다.
    private Member saveNewMember(Member member) {
        try {
            return memberRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException e) {
            String message = String.valueOf(e.getMostSpecificCause().getMessage()).toLowerCase(Locale.ROOT);
            if (message.contains(Member.EMAIL_UNIQUE_KEY)) {
                throw new DuplicateEmailException();
            }
            // members 의 나머지 unique 는 username 뿐이다(키 이름은 Hibernate 가 지어 MySQL 메시지에 컬럼명이 없다).
            // 중복 키 위반만 아이디 중복으로 바꾸고, NOT NULL 같은 다른 무결성 오류는 그대로 던진다.
            if (message.contains("duplicate") || message.contains("unique")) {
                throw new DuplicateUsernameException(member.getUsername());
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public int getLowStockThreshold(Long memberId) {
        return memberRepository.findById(memberId).orElseThrow().getLowStockThreshold();
    }

    @Transactional
    public void updateLowStockThreshold(Long memberId, int lowStockThreshold) {
        if (lowStockThreshold < 0) {
            throw new InvalidLowStockThresholdException("재고 임박 기준은 0 이상이어야 합니다.");
        }
        memberRepository.getReferenceById(memberId).updateLowStockThreshold(lowStockThreshold);
    }

    // 프로필/더보기 화면은 principal.getMember()를 쓰지 않고 항상 이걸로 다시 조회한다 —
    // MemberPrincipal은 로그인 시점에 세션에 캐시된 Member라서, 프로필 수정 후 재로그인
    // 전까지는 바뀐 이름이 세션에 반영되지 않는다(세션 재인증을 강제하지 않는 한).
    @Transactional(readOnly = true)
    public Member getMember(Long memberId) {
        return memberRepository.findById(memberId).orElseThrow();
    }

    @Transactional
    public void updateBusinessName(Long memberId, String businessName) {
        memberRepository.getReferenceById(memberId).updateBusinessName(businessName);
    }

    @Transactional
    public void changePassword(Long memberId, String currentPassword, String newPassword) {
        Member member = memberRepository.findById(memberId).orElseThrow();
        if (!passwordEncoder.matches(currentPassword, member.getPassword())) {
            throw new InvalidCurrentPasswordException("현재 비밀번호가 올바르지 않습니다.");
        }
        member.updatePassword(passwordEncoder.encode(newPassword));
    }
}
