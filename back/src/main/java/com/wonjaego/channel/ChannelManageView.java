package com.wonjaego.channel;

import java.time.LocalDateTime;

// The /channels/{id} management screen's view model. canImportProducts is true only for a
// PRODUCT_SOURCE channel wonjaego can import from (지그재그, 연결된 스마트스토어) — the button must not
// appear for any other channel/role combo even though role itself is a generic per-connection concept.
// importStatus 이하는 뒤에서 도는 가져오기(스마트스토어)의 상태다.
public record ChannelManageView(Long credentialId, ChannelType channelType, ChannelConnectionStatus status,
                                 ChannelRole role, LocalDateTime connectedAt, boolean canImportProducts,
                                 LocalDateTime lastImportedAt, Integer lastImportedCount,
                                 ImportStatus importStatus, LocalDateTime importStartedAt, String importFailureReason,
                                 Integer lastSkippedCount) {
}
