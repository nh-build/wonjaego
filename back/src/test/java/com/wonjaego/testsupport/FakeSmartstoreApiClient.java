package com.wonjaego.testsupport;

import com.wonjaego.integration.smartstore.SmartstoreApiClient;
import com.wonjaego.integration.smartstore.SmartstoreApiException;
import com.wonjaego.integration.smartstore.SmartstoreToken;
import java.time.Duration;

// 실제 커머스API 대신 쓰는 가짜. 토큰은 받을 때마다 "애플리케이션 ID#순번"으로 새로 준다 — 다시 받았는지,
// 어느 키로 받았는지가 토큰 값에서 보인다.
public class FakeSmartstoreApiClient implements SmartstoreApiClient {

    private int issuedCount;
    private SmartstoreApiException.Reason failure;

    public void reset() {
        issuedCount = 0;
        failure = null;
    }

    public void failWith(SmartstoreApiException.Reason reason) {
        this.failure = reason;
    }

    @Override
    public SmartstoreToken issueToken(String applicationId, String applicationSecret) {
        if (failure != null) {
            throw new SmartstoreApiException(failure, "가짜 실패: " + failure);
        }
        issuedCount++;
        return new SmartstoreToken(applicationId + "#" + issuedCount, Duration.ofHours(3));
    }
}
