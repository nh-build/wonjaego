package com.wonjaego.integration.smartstore;

import com.wonjaego.integration.smartstore.SmartstoreApiException.Reason;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Component
public class SmartstoreApiClientImpl implements SmartstoreApiClient {

    private static final String TOKEN_PATH = "/external/v1/oauth2/token";
    private static final String PRODUCT_SEARCH_PATH = "/external/v1/products/search";
    private static final String ORIGIN_PRODUCT_PATH = "/external/v2/products/origin-products/{originProductNo}";
    private static final int PRODUCT_PAGE_SIZE = 100;

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Duration callInterval;
    private long nextProductCallAt = System.nanoTime();

    public SmartstoreApiClientImpl(@Value("${wonjaego.smartstore.base-url}") String baseUrl,
                                   @Value("${wonjaego.smartstore.call-interval}") Duration callInterval) {
        this.callInterval = callInterval;
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(timeoutRequestFactory())
                .build();
    }

    @Override
    public SmartstoreToken issueToken(String applicationId, String applicationSecret) {
        long timestamp = System.currentTimeMillis();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", applicationId);
        form.add("timestamp", String.valueOf(timestamp));
        form.add("client_secret_sign", SmartstoreSignature.create(applicationId, applicationSecret, timestamp));
        form.add("grant_type", "client_credentials");
        form.add("type", "SELF");

        try {
            String responseBody = restClient.post()
                    .uri(TOKEN_PATH)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
            return parseToken(responseBody);
        } catch (RestClientResponseException e) {
            // 오류 본문에는 코드·메시지·추적 ID만 있다(키나 토큰은 없다). 네이버에 문의할 때 추적 ID가 필요하다.
            log.warn("스마트스토어 토큰 발급 실패: {} {}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new SmartstoreApiException(tokenFailureReason(e.getStatusCode()), "스마트스토어 토큰 발급 실패: " + e.getStatusCode(), e);
        } catch (RestClientException e) {
            log.warn("스마트스토어 토큰 발급 요청을 보내지 못했습니다", e);
            throw new SmartstoreApiException(Reason.TEMPORARY, "스마트스토어 API에 연결하지 못했습니다.", e);
        }
    }

    private SmartstoreToken parseToken(String responseBody) {
        try {
            JsonNode json = objectMapper.readTree(responseBody == null ? "" : responseBody);
            String accessToken = json.path("access_token").asString("");
            if (!accessToken.isBlank()) {
                return new SmartstoreToken(accessToken, Duration.ofSeconds(json.path("expires_in").asLong(0)));
            }
        } catch (JacksonException e) {
            throw new SmartstoreApiException(Reason.TEMPORARY, "스마트스토어 토큰 응답을 읽지 못했습니다.", e);
        }
        throw new SmartstoreApiException(Reason.TEMPORARY, "스마트스토어 토큰 응답에 토큰이 없습니다.");
    }

    @Override
    public SmartstoreProductPage searchProducts(String accessToken, List<String> statusTypes, int page) {
        Map<String, Object> request = Map.of(
                "productStatusTypes", statusTypes, "page", page, "size", PRODUCT_PAGE_SIZE);
        JsonNode json = callProductApi("상품 목록 조회", () -> restClient.post()
                .uri(PRODUCT_SEARCH_PATH)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .contentType(MediaType.APPLICATION_JSON)
                .body(objectMapper.writeValueAsString(request))
                .retrieve()
                .body(String.class));
        JsonNode contents = json.path("contents");
        if (!contents.isArray()) {
            throw new SmartstoreApiException(Reason.TEMPORARY, "스마트스토어 상품 목록 응답에 목록이 없습니다.");
        }
        if (contents.isEmpty()) {
            return new SmartstoreProductPage(List.of(), true);
        }
        // 전체 페이지 수를 모른 채 끝난 것으로 보면 첫 페이지만 가져오고 "완료"가 된다.
        int totalPages = json.path("totalPages").asInt(0);
        if (totalPages < 1) {
            throw new SmartstoreApiException(Reason.TEMPORARY, "스마트스토어 상품 목록 응답에 전체 페이지 수가 없습니다.");
        }
        List<String> originProductNos = new ArrayList<>();
        contents.forEach(content -> originProductNos.add(content.path("originProductNo").asString()));
        return new SmartstoreProductPage(originProductNos, page >= totalPages);
    }

    @Override
    public JsonNode getOriginProduct(String accessToken, String originProductNo) {
        JsonNode originProduct = callProductApi("원상품 조회", () -> restClient.get()
                .uri(ORIGIN_PRODUCT_PATH, originProductNo)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .retrieve()
                .body(String.class))
                .path("originProduct");
        if (!originProduct.isObject()) {
            throw new SmartstoreApiException(Reason.TEMPORARY, "스마트스토어 원상품 응답에 상품이 없습니다.");
        }
        return originProduct;
    }

    // 호출 한도에 걸리면 간격만큼 더 쉬고 한 번만 다시 부른다.
    private JsonNode callProductApi(String name, Supplier<String> request) {
        try {
            return requestProductApi(name, request);
        } catch (SmartstoreApiException e) {
            if (e.getReason() != Reason.RATE_LIMITED) {
                throw e;
            }
        }
        sleep(callInterval);
        return requestProductApi(name, request);
    }

    private JsonNode requestProductApi(String name, Supplier<String> request) {
        waitForTurn();
        try {
            String responseBody = request.get();
            return objectMapper.readTree(responseBody == null ? "" : responseBody);
        } catch (RestClientResponseException e) {
            log.warn("스마트스토어 {} 실패: {} {}", name, e.getStatusCode(), e.getResponseBodyAsString());
            Reason reason = e.getStatusCode().value() == 404 ? Reason.NOT_FOUND : reasonOf(e.getStatusCode());
            throw new SmartstoreApiException(reason, "스마트스토어 " + name + " 실패: " + e.getStatusCode(), e);
        } catch (RestClientException e) {
            log.warn("스마트스토어 {} 요청을 보내지 못했습니다", name, e);
            throw new SmartstoreApiException(Reason.TEMPORARY, "스마트스토어 API에 연결하지 못했습니다.", e);
        } catch (JacksonException e) {
            throw new SmartstoreApiException(Reason.TEMPORARY, "스마트스토어 " + name + " 응답을 읽지 못했습니다.", e);
        }
    }

    // 내 스토어 애플리케이션은 초당 2회까지만 부를 수 있다. 한도는 셀러(애플리케이션)마다 따로지만, 가져오기
    // 작업이 한 번에 하나씩 돌므로(ImportExecutorConfig) 셀러를 나누지 않고 모든 상품 조회 사이에 간격을 둔다.
    private void waitForTurn() {
        long waitNanos;
        synchronized (this) {
            long now = System.nanoTime();
            long turn = Math.max(now, nextProductCallAt);
            nextProductCallAt = turn + callInterval.toNanos();
            waitNanos = turn - now;
        }
        sleep(Duration.ofNanos(waitNanos));
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SmartstoreApiException(Reason.TEMPORARY, "스마트스토어 호출을 기다리다 중단됐습니다.", e);
        }
    }

    // 토큰 발급에서는 잘못된 키가 400으로도 온다. 상품 조회의 400은 키 문제가 아니다.
    private static Reason tokenFailureReason(HttpStatusCode status) {
        return status.value() == 400 ? Reason.AUTH_FAILED : reasonOf(status);
    }

    private static Reason reasonOf(HttpStatusCode status) {
        return switch (status.value()) {
            case 401 -> Reason.AUTH_FAILED;
            case 403 -> Reason.IP_NOT_ALLOWED;
            case 429 -> Reason.RATE_LIMITED;
            default -> Reason.TEMPORARY;
        };
    }

    // SimpleClientHttpRequestFactory(HttpURLConnection)는 본문이 있는 요청의 401을 응답이 아닌 입출력
    // 오류로 던질 수 있어, 키 오류를 네트워크 오류로 잘못 안내하게 된다. 그래서 JDK HttpClient를 쓴다.
    private static ClientHttpRequestFactory timeoutRequestFactory() {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        return factory;
    }
}
