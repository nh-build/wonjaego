package com.wonjaego.testsupport;

import com.wonjaego.integration.smartstore.SmartstoreApiClient;
import com.wonjaego.integration.smartstore.SmartstoreApiException;
import com.wonjaego.integration.smartstore.SmartstoreProductPage;
import com.wonjaego.integration.smartstore.SmartstoreToken;
import java.time.Duration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 실제 커머스API 대신 쓰는 가짜. 토큰은 받을 때마다 "애플리케이션 ID#순번"으로 새로 준다 — 다시 받았는지,
// 어느 키로 받았는지가 토큰 값에서 보인다.
public class FakeSmartstoreApiClient implements SmartstoreApiClient {

    private int issuedCount;
    private SmartstoreApiException.Reason failure;
    private final Map<String, JsonNode> products = new LinkedHashMap<>();
    private final Set<String> deletedAfterListing = new HashSet<>();
    private int pageSize = 100;

    public void reset() {
        issuedCount = 0;
        failure = null;
        products.clear();
        deletedAfterListing.clear();
        pageSize = 100;
    }

    // 스토어에 상품을 둔다. originProduct는 원상품 조회 응답의 originProduct JSON이고, statusType이 판매 상태다.
    public void putProduct(String originProductNo, String originProduct) {
        products.put(originProductNo, new ObjectMapper().readTree(originProduct));
    }

    public void removeProduct(String originProductNo) {
        products.remove(originProductNo);
    }

    // 목록에는 있지만 상세를 조회할 때는 이미 지워진 상품.
    public void deleteAfterListing(String originProductNo) {
        deletedAfterListing.add(originProductNo);
    }

    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }

    public void failWith(SmartstoreApiException.Reason reason) {
        this.failure = reason;
    }

    @Override
    public SmartstoreToken issueToken(String applicationId, String applicationSecret) {
        failIfNeeded();
        issuedCount++;
        return new SmartstoreToken(applicationId + "#" + issuedCount, Duration.ofHours(3));
    }

    @Override
    public SmartstoreProductPage searchProducts(String accessToken, List<String> statusTypes, int page) {
        failIfNeeded();
        List<String> matched = products.entrySet().stream()
                .filter(product -> statusTypes.contains(product.getValue().path("statusType").asString()))
                .map(Map.Entry::getKey)
                .toList();
        int from = Math.min((page - 1) * pageSize, matched.size());
        int to = Math.min(from + pageSize, matched.size());
        return new SmartstoreProductPage(matched.subList(from, to), to == matched.size());
    }

    @Override
    public JsonNode getOriginProduct(String accessToken, String originProductNo) {
        failIfNeeded();
        if (deletedAfterListing.contains(originProductNo)) {
            throw new SmartstoreApiException(SmartstoreApiException.Reason.NOT_FOUND, "가짜 실패: 없는 상품");
        }
        return products.get(originProductNo);
    }

    private void failIfNeeded() {
        if (failure != null) {
            throw new SmartstoreApiException(failure, "가짜 실패: " + failure);
        }
    }
}
