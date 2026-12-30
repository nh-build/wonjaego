package com.wonjaego.channel;

import com.wonjaego.common.BaseEntity;
import com.wonjaego.member.Member;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// Access/secret key are always stored encrypted (via CredentialEncryptor) — this entity never
// holds plaintext, in memory or otherwise, past the moment ChannelCredentialService receives it.
// A row survives disconnect (status flips to NOT_CONNECTED, keys are cleared) so a seller's
// role choice and import history aren't lost on reconnect.
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "channel_credentials", uniqueConstraints = @UniqueConstraint(columnNames = {"member_id", "channel_type"}))
public class ChannelCredential extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChannelType channelType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChannelRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChannelConnectionStatus status;

    private String encryptedAccessKey;

    private String encryptedSecretKey;

    private LocalDateTime connectedAt;

    private LocalDateTime lastImportedAt;

    private Integer lastImportedCount;

    // 뒤에서 도는 상품 가져오기 작업의 상태. 이 컬럼이 생기기 전 행은 null이다(getImportStatus가 NONE으로 읽는다).
    @Enumerated(EnumType.STRING)
    private ImportStatus importStatus;

    private LocalDateTime importStartedAt;

    private String importFailureReason;

    // 마지막으로 완료된 가져오기에서 옮길 수 없어 건너뛴 상품 수.
    private Integer lastSkippedCount;

    public ChannelCredential(Member member, ChannelType channelType, String encryptedAccessKey, String encryptedSecretKey,
                              LocalDateTime connectedAt) {
        this.member = member;
        this.channelType = channelType;
        this.role = ChannelRole.ORDER_SYNC;
        this.status = ChannelConnectionStatus.CONNECTED;
        this.encryptedAccessKey = encryptedAccessKey;
        this.encryptedSecretKey = encryptedSecretKey;
        this.connectedAt = connectedAt;
    }

    public void connect(String encryptedAccessKey, String encryptedSecretKey, LocalDateTime connectedAt) {
        this.encryptedAccessKey = encryptedAccessKey;
        this.encryptedSecretKey = encryptedSecretKey;
        this.status = ChannelConnectionStatus.CONNECTED;
        this.connectedAt = connectedAt;
    }

    public void disconnect() {
        this.encryptedAccessKey = null;
        this.encryptedSecretKey = null;
        this.status = ChannelConnectionStatus.NOT_CONNECTED;
    }

    public void changeRole(ChannelRole role) {
        this.role = role;
    }

    public void recordImport(LocalDateTime importedAt, int count) {
        this.lastImportedAt = importedAt;
        this.lastImportedCount = count;
    }

    public ImportStatus getImportStatus() {
        return importStatus == null ? ImportStatus.NONE : importStatus;
    }

    public void startImport(LocalDateTime startedAt) {
        this.importStatus = ImportStatus.IMPORTING;
        this.importStartedAt = startedAt;
        this.importFailureReason = null;
    }

    public void completeImport(LocalDateTime importedAt, int count, int skippedCount) {
        recordImport(importedAt, count);
        this.lastSkippedCount = skippedCount;
        this.importStatus = ImportStatus.COMPLETED;
    }

    // 마지막으로 성공한 가져오기 기록은 그대로 둔다.
    public void failImport(String reason) {
        this.importStatus = ImportStatus.FAILED;
        this.importFailureReason = reason;
    }
}
