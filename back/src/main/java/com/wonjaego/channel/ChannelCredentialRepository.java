package com.wonjaego.channel;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChannelCredentialRepository extends JpaRepository<ChannelCredential, Long> {

    Optional<ChannelCredential> findByMemberIdAndChannelType(Long memberId, ChannelType channelType);

    Optional<ChannelCredential> findByIdAndMemberId(Long id, Long memberId);

    boolean existsByMemberIdAndRoleAndStatusAndIdNot(Long memberId, ChannelRole role, ChannelConnectionStatus status, Long id);

    // 회원 탈퇴 전용 일괄 삭제(ADR 0010) — 단건 delete의 "참조가 있으면 거부" 규칙 없이 그 회원 소유분을 모두 지운다.
    @Modifying
    @Query("DELETE FROM ChannelCredential x WHERE x.member.id = :memberId")
    void bulkDeleteByMemberId(@Param("memberId") Long memberId);
}
