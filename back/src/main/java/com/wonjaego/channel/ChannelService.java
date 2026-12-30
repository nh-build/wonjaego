package com.wonjaego.channel;

import com.wonjaego.integration.smartstore.SmartstoreProductImportService;
import com.wonjaego.integration.zigzag.ZigzagImportResult;
import com.wonjaego.integration.zigzag.ZigzagProductImportService;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChannelService {

    // Display order for the /channels screens — deliberately not ChannelType's declared
    // order, to match the mockups (지그재그, 쿠팡, 스마트스토어, 에이블리) without reordering
    // the enum itself and risking unrelated call sites that iterate ChannelType.values().
    private static final List<ChannelType> DISPLAY_ORDER =
            List.of(ChannelType.ZIGZAG, ChannelType.COUPANG, ChannelType.SMARTSTORE, ChannelType.ABLY);

    private final ChannelCredentialRepository channelCredentialRepository;
    private final ChannelCredentialService channelCredentialService;
    private final ZigzagProductImportService zigzagProductImportService;
    private final SmartstoreProductImportService smartstoreProductImportService;
    private final ChannelAvailability channelAvailability;

    @Transactional(readOnly = true)
    public List<ChannelListItem> listChannels(Long memberId, String username) {
        return DISPLAY_ORDER.stream()
                .map(type -> toListItem(memberId, type, channelAvailability.isOpen(type, username)))
                .toList();
    }

    private ChannelListItem toListItem(Long memberId, ChannelType type, boolean open) {
        return channelCredentialRepository.findByMemberIdAndChannelType(memberId, type)
                .filter(credential -> credential.getStatus() == ChannelConnectionStatus.CONNECTED)
                .map(credential -> new ChannelListItem(type, open, true, credential.getId()))
                .orElseGet(() -> new ChannelListItem(type, open, false, null));
    }

    @Transactional(readOnly = true)
    public ChannelManageView getManageView(Long memberId, Long credentialId) {
        ChannelCredential credential = getOwned(memberId, credentialId);
        return new ChannelManageView(
                credential.getId(),
                credential.getChannelType(),
                credential.getStatus(),
                credential.getRole(),
                credential.getConnectedAt(),
                canImportProducts(credential),
                credential.getLastImportedAt(),
                credential.getLastImportedCount(),
                credential.getImportStatus(),
                credential.getImportStartedAt(),
                credential.getImportFailureReason(),
                credential.getLastSkippedCount());
    }

    @Transactional
    public void changeRole(Long memberId, Long credentialId, ChannelRole newRole) {
        ChannelCredential credential = getOwned(memberId, credentialId);
        channelCredentialService.changeRole(credential, newRole);
    }

    @Transactional
    public void disconnect(Long memberId, Long credentialId) {
        ChannelCredential credential = getOwned(memberId, credentialId);
        channelCredentialService.disconnect(credential);
    }

    // 지그재그는 요청 안에서 끝나 결과를 돌려주고, 스마트스토어는 뒤에서 도는 작업을 시작만 하고 빈 값을 돌려준다.
    // 작업은 "가져오는 중"이 커밋된 뒤에 시작돼야 하므로 여기에는 트랜잭션을 걸지 않는다.
    public Optional<ZigzagImportResult> importProducts(Long memberId, Long credentialId) {
        ChannelCredential credential = getOwned(memberId, credentialId);
        if (!canImportProducts(credential)) {
            throw new InvalidChannelOperationException(credential.getChannelType() == ChannelType.SMARTSTORE
                    ? "상품 소스로 지정된, 연결된 스마트스토어만 상품을 가져올 수 있어요."
                    : "상품 소스로 지정된 지그재그 채널만 상품을 가져올 수 있어요.");
        }
        if (credential.getChannelType() == ChannelType.SMARTSTORE) {
            smartstoreProductImportService.start(memberId);
            return Optional.empty();
        }
        return Optional.of(zigzagProductImportService.importProducts(memberId));
    }

    private boolean canImportProducts(ChannelCredential credential) {
        if (credential.getRole() != ChannelRole.PRODUCT_SOURCE) {
            return false;
        }
        return switch (credential.getChannelType()) {
            case ZIGZAG -> true;
            case SMARTSTORE -> credential.getStatus() == ChannelConnectionStatus.CONNECTED;
            case COUPANG, ABLY -> false;
        };
    }

    private ChannelCredential getOwned(Long memberId, Long credentialId) {
        return channelCredentialRepository.findByIdAndMemberId(credentialId, memberId)
                .orElseThrow(() -> new ChannelCredentialNotFoundException(credentialId));
    }
}
