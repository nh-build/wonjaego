package com.wonjaego.member;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WithdrawalRecordRepository extends JpaRepository<WithdrawalRecord, Long> {

    Optional<WithdrawalRecord> findByMemberId(Long memberId);

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM WithdrawalRecord r WHERE r.withdrawnAt < :cutoff")
    int bulkDeleteWithdrawnBefore(@Param("cutoff") LocalDateTime cutoff);
}
