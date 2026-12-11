package com.wonjaego.member;

import com.wonjaego.channel.ChannelCredentialRepository;
import com.wonjaego.channel.SalesChannelRepository;
import com.wonjaego.legal.Consent;
import com.wonjaego.legal.ConsentItem;
import com.wonjaego.legal.ConsentRepository;
import com.wonjaego.movement.MovementRepository;
import com.wonjaego.plan.AiUsageRepository;
import com.wonjaego.plan.PlanChangeRepository;
import com.wonjaego.plan.SubscriptionRepository;
import com.wonjaego.product.OptionGroupRepository;
import com.wonjaego.product.OptionValueRepository;
import com.wonjaego.product.Product;
import com.wonjaego.product.ProductRepository;
import com.wonjaego.product.ProductVariantRepository;
import com.wonjaego.storage.FileStorage;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 회원 탈퇴(ADR 0010): 본인 확인 → 탈퇴 기록 저장 → 소유 데이터 전부 물리 삭제를 한 트랜잭션에서 하고,
 * 상품 사진 파일은 커밋이 끝난 뒤에 지운다. DB 삭제가 실패하면 아무것도 지워지지 않고, 파일 삭제가
 * 실패해도 탈퇴는 되돌리지 않는다(남은 파일은 경고 로그로 추적).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WithdrawalService {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final WithdrawalRecordRepository withdrawalRecordRepository;
    private final ConsentRepository consentRepository;
    private final ProductRepository productRepository;
    private final ProductVariantRepository productVariantRepository;
    private final OptionValueRepository optionValueRepository;
    private final OptionGroupRepository optionGroupRepository;
    private final MovementRepository movementRepository;
    private final SalesChannelRepository salesChannelRepository;
    private final ChannelCredentialRepository channelCredentialRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final AiUsageRepository aiUsageRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final PlanChangeRepository planChangeRepository;
    private final FileStorage fileStorage;

    @Transactional
    public void withdraw(Long memberId, String currentPassword) {
        Member member = memberRepository.findById(memberId).orElseThrow();
        if (!passwordEncoder.matches(currentPassword, member.getPassword())) {
            throw new InvalidCurrentPasswordException("현재 비밀번호가 올바르지 않습니다.");
        }

        List<Consent> consents = consentRepository.findByMemberId(memberId);
        withdrawalRecordRepository.save(new WithdrawalRecord(memberId,
                latestAgreedAt(consents, ConsentItem.TERMS_OF_SERVICE),
                latestAgreedAt(consents, ConsentItem.PRIVACY_COLLECTION),
                LocalDateTime.now()));

        List<String> photoKeys = productRepository.findAllByMemberId(memberId).stream()
                .map(Product::getPhotoKey)
                .filter(Objects::nonNull)
                .toList();

        // FK 의존 순서: 참조하는 쪽부터 지운다.
        movementRepository.bulkDeleteByMemberId(memberId);
        productVariantRepository.bulkDeleteOptionLinksByMemberId(memberId);
        productVariantRepository.bulkDeleteByMemberId(memberId);
        optionValueRepository.bulkDeleteByMemberId(memberId);
        optionGroupRepository.bulkDeleteByMemberId(memberId);
        productRepository.bulkDeleteByMemberId(memberId);
        salesChannelRepository.bulkDeleteByMemberId(memberId);
        channelCredentialRepository.bulkDeleteByMemberId(memberId);
        passwordResetTokenRepository.bulkDeleteByMemberId(memberId);
        consentRepository.bulkDeleteByMemberId(memberId);
        aiUsageRepository.bulkDeleteByMemberId(memberId);
        subscriptionRepository.bulkDeleteByMemberId(memberId);
        planChangeRepository.bulkDeleteByMemberId(memberId);
        memberRepository.bulkDeleteById(memberId);

        deletePhotosAfterCommit(photoKeys);
    }

    private static LocalDateTime latestAgreedAt(List<Consent> consents, ConsentItem item) {
        return consents.stream()
                .filter(consent -> consent.getItem() == item)
                .map(Consent::getAgreedAt)
                .max(Comparator.naturalOrder())
                .orElse(null);
    }

    private void deletePhotosAfterCommit(List<String> photoKeys) {
        if (photoKeys.isEmpty()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (String key : photoKeys) {
                    try {
                        fileStorage.delete(key);
                    } catch (RuntimeException e) {
                        log.warn("탈퇴한 Member의 상품 사진 삭제 실패 — 저장소에 남음. key={}", key, e);
                    }
                }
            }
        });
    }
}
