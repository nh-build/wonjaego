package com.wonjaego.integration.smartstore;

import com.wonjaego.channel.ChannelConnectionStatus;
import com.wonjaego.channel.ChannelCredential;
import com.wonjaego.channel.ChannelCredentialNotFoundException;
import com.wonjaego.channel.ChannelCredentialRepository;
import com.wonjaego.channel.ChannelCredentialService;
import com.wonjaego.channel.ChannelType;
import com.wonjaego.channel.DecryptedCredential;
import com.wonjaego.integration.smartstore.SmartstoreApiException.Reason;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

// 스마트스토어 인증: 셀러 키 연결과 토큰 발급·보관. 상품 가져오기는 withToken만 쓰고 키나 토큰 발급 방식을
// 알지 못한다 — 커머스솔루션(type=SELLER)으로 옮길 때 이 모듈만 바꾸기 위해서다(ADR 0013).
@Service
@RequiredArgsConstructor
public class SmartstoreAuthService {

    // 네이버는 남은 시간이 30분 미만일 때만 새 토큰을 준다(그 전에는 같은 토큰을 돌려준다) — 30분보다 짧아야 한다.
    private static final Duration RENEW_BEFORE_EXPIRY = Duration.ofMinutes(10);

    private final SmartstoreApiClient smartstoreApiClient;
    private final ChannelCredentialService channelCredentialService;
    private final ChannelCredentialRepository channelCredentialRepository;
    private final Clock clock;

    // memberId별 토큰. 서버가 재시작돼 잃어도 다시 받으면 되므로 DB에 두지 않는다.
    private final Map<Long, CachedToken> tokens = new ConcurrentHashMap<>();

    // 토큰을 실제로 받아 본 뒤에만 저장한다. 실패하면 SmartstoreApiException이 나가고 아무것도 바뀌지 않는다.
    // 네이버 응답을 기다리는 동안 DB 연결을 잡지 않도록 여기에는 트랜잭션을 걸지 않는다.
    public ChannelCredential connect(Long memberId, String applicationId, String applicationSecret) {
        SmartstoreToken token = smartstoreApiClient.issueToken(applicationId, applicationSecret);
        ChannelCredential credential = channelCredentialService.connect(
                memberId, ChannelType.SMARTSTORE, applicationId, applicationSecret);
        remember(credential, memberId, token);
        return credential;
    }

    // 셀러의 토큰으로 call을 부른다. 토큰이 거절되면(401) 다시 받아 한 번만 더 부른다.
    public <T> T withToken(Long memberId, Function<String, T> call) {
        ChannelCredential credential = getConnected(memberId);
        CachedToken cached = tokens.get(memberId);
        String accessToken = cached != null && cached.isUsableFor(credential, clock.instant())
                ? cached.accessToken()
                : renew(memberId);
        try {
            return call.apply(accessToken);
        } catch (SmartstoreApiException e) {
            if (e.getReason() != Reason.AUTH_FAILED) {
                throw e;
            }
        }
        return call.apply(renew(memberId));
    }

    // 부르는 사이에 해제됐을 수 있으므로 연결 상태를 다시 읽는다.
    private String renew(Long memberId) {
        ChannelCredential credential = getConnected(memberId);
        DecryptedCredential keys = channelCredentialService.getDecrypted(memberId, ChannelType.SMARTSTORE);
        SmartstoreToken token = smartstoreApiClient.issueToken(keys.accessKey(), keys.secretKey());
        remember(credential, memberId, token);
        return token.accessToken();
    }

    private ChannelCredential getConnected(Long memberId) {
        return channelCredentialRepository.findByMemberIdAndChannelType(memberId, ChannelType.SMARTSTORE)
                .filter(credential -> credential.getStatus() == ChannelConnectionStatus.CONNECTED)
                .orElseThrow(() -> new ChannelCredentialNotFoundException(ChannelType.SMARTSTORE));
    }

    private void remember(ChannelCredential credential, Long memberId, SmartstoreToken token) {
        Instant now = clock.instant();
        // 해제·탈퇴한 셀러의 토큰은 다시 찾는 일이 없으므로, 만료된 것을 여기서 함께 치운다.
        tokens.values().removeIf(cached -> !now.isBefore(cached.expiresAt()));
        tokens.put(memberId, new CachedToken(
                token.accessToken(), now.plus(token.validFor()), credential.getEncryptedSecretKey()));
    }

    // encryptedSecretKey: 이 토큰을 받은 키. 암호문은 저장할 때마다 달라지므로, 키를 바꾸거나 다시 연결하면
    // 예전 토큰은 저절로 쓰이지 않는다.
    private record CachedToken(String accessToken, Instant expiresAt, String encryptedSecretKey) {

        boolean isUsableFor(ChannelCredential credential, Instant now) {
            return encryptedSecretKey.equals(credential.getEncryptedSecretKey())
                    && now.isBefore(expiresAt.minus(RENEW_BEFORE_EXPIRY));
        }
    }
}
