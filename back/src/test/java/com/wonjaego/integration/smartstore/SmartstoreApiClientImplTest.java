package com.wonjaego.integration.smartstore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.wonjaego.integration.smartstore.SmartstoreApiException.Reason;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

// 네이버는 등록한 IP에서만 부를 수 있어 로컬 서버로 응답을 흉내 낸다. 요청 모양과 HTTP 상태 → 실패 종류를 확인한다.
class SmartstoreApiClientImplTest {

    private static final String SECRET = "$2a$04$abcdefghijklmnopqrstuv";

    private HttpServer server;
    private int status;
    private String responseBody;
    private String requestPath;
    private String requestContentType;
    private String requestBody;
    private String requestAuthorization;
    private int requestCount;
    private int rateLimitedCount;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requestPath = exchange.getRequestURI().toString();
            requestContentType = exchange.getRequestHeaders().getFirst("Content-Type");
            requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requestAuthorization = exchange.getRequestHeaders().getFirst("Authorization");
            requestCount++;
            int status = requestCount <= rateLimitedCount ? 429 : this.status;
            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private SmartstoreToken issueToken() {
        return client(Duration.ZERO).issueToken("my-app", SECRET);
    }

    private SmartstoreApiClientImpl client(Duration callInterval) {
        String baseUrl = "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort();
        return new SmartstoreApiClientImpl(baseUrl, callInterval);
    }

    @Test
    void 서명과_SELF_방식으로_토큰을_요청하고_남은_유효_시간과_함께_받는다() {
        status = 200;
        responseBody = "{\"access_token\":\"token-1\",\"expires_in\":10800,\"token_type\":\"Bearer\"}";

        SmartstoreToken token = issueToken();

        assertThat(token).isEqualTo(new SmartstoreToken("token-1", Duration.ofHours(3)));
        assertThat(requestPath).isEqualTo("/external/v1/oauth2/token");
        assertThat(requestContentType).startsWith("application/x-www-form-urlencoded");
        assertThat(requestBody).contains("client_id=my-app", "grant_type=client_credentials", "type=SELF", "client_secret_sign=")
                .containsPattern("timestamp=\\d{13}(&|$)")
                .doesNotContain("abcdefghijklmnopqrstuv");
    }

    @ParameterizedTest
    @CsvSource({
            "400, AUTH_FAILED",
            "401, AUTH_FAILED",
            "403, IP_NOT_ALLOWED",
            "404, TEMPORARY",
            "429, RATE_LIMITED",
            "500, TEMPORARY",
            "503, TEMPORARY"
    })
    void HTTP_상태에_따라_실패_종류를_나눈다(int httpStatus, Reason reason) {
        status = httpStatus;
        responseBody = "{\"code\":\"ERROR\",\"message\":\"실패\"}";

        assertFailsWith(reason);
    }

    @Test
    void 연결할_수_없으면_일시_오류다() {
        server.stop(0);

        assertFailsWith(Reason.TEMPORARY);
    }

    @Test
    void 성공_응답에_토큰이_없으면_일시_오류다() {
        status = 200;
        responseBody = "<html>점검 중</html>";

        assertFailsWith(Reason.TEMPORARY);
    }

    @Test
    void 상품_목록_한_페이지를_주어진_판매_상태로_조회한다() {
        status = 200;
        responseBody = """
                {"contents":[{"originProductNo":7694292593,"channelProducts":[{"name":"원피스"}]},{"originProductNo":6621210967}],
                 "page":2,"size":100,"totalElements":302,"totalPages":4,"first":false,"last":false}""";

        SmartstoreProductPage page = client(Duration.ZERO).searchProducts("token-1", List.of("SALE", "OUTOFSTOCK"), 2);

        assertThat(page).isEqualTo(new SmartstoreProductPage(List.of("7694292593", "6621210967"), false));
        assertThat(requestPath).isEqualTo("/external/v1/products/search");
        assertThat(requestAuthorization).isEqualTo("Bearer token-1");
        assertThat(requestContentType).startsWith("application/json");
        assertThat(requestBody).contains("\"productStatusTypes\":[\"SALE\",\"OUTOFSTOCK\"]", "\"page\":2");
    }

    @Test
    void 상품이_하나도_없으면_마지막_페이지다() {
        status = 200;
        responseBody = "{\"contents\":[],\"page\":1,\"size\":50,\"totalElements\":0,\"totalPages\":0,\"first\":true,\"last\":true}";

        assertThat(client(Duration.ZERO).searchProducts("token-1", List.of("SALE"), 1))
                .isEqualTo(new SmartstoreProductPage(List.of(), true));
    }

    @Test
    void 원상품_상세를_조회한다() {
        status = 200;
        responseBody = "{\"originProduct\":{\"name\":\"원피스\",\"salePrice\":99000}}";

        JsonNode originProduct = client(Duration.ZERO).getOriginProduct("token-1", "7694292593");

        assertThat(originProduct.path("name").asString()).isEqualTo("원피스");
        assertThat(requestPath).isEqualTo("/external/v2/products/origin-products/7694292593");
        assertThat(requestAuthorization).isEqualTo("Bearer token-1");
    }

    // 빈 목록이나 빈 상품으로 넘기면 가져오기가 "완료 0개"로 잘못 끝난다.
    @ParameterizedTest
    @ValueSource(strings = {"<html>점검 중</html>", "{}"})
    void 상품_응답을_알아볼_수_없으면_일시_오류다(String body) {
        status = 200;
        responseBody = body;

        assertReason(Reason.TEMPORARY, () -> client(Duration.ZERO).searchProducts("token-1", List.of("SALE"), 1));
        assertReason(Reason.TEMPORARY, () -> client(Duration.ZERO).getOriginProduct("token-1", "1"));
    }

    @Test
    void 상품이_있는데_전체_페이지_수가_없으면_일시_오류다() {
        status = 200;
        responseBody = "{\"contents\":[{\"originProductNo\":1}]}";

        assertReason(Reason.TEMPORARY, () -> client(Duration.ZERO).searchProducts("token-1", List.of("SALE"), 1));
    }

    // 토큰 발급과 달리 상품 조회의 400은 키 문제가 아니다.
    @ParameterizedTest
    @CsvSource({"400, TEMPORARY", "401, AUTH_FAILED", "403, IP_NOT_ALLOWED", "404, NOT_FOUND", "500, TEMPORARY"})
    void 상품_조회의_HTTP_상태에_따라_실패_종류를_나눈다(int httpStatus, Reason reason) {
        status = httpStatus;
        responseBody = "{\"code\":\"ERROR\"}";

        assertReason(reason, () -> client(Duration.ZERO).getOriginProduct("token-1", "1"));
        assertThat(requestCount).isEqualTo(1);
    }

    @Test
    void 호출_한도에_걸리면_기다렸다가_한_번_다시_시도한다() {
        status = 200;
        responseBody = "{\"originProduct\":{\"name\":\"원피스\"}}";
        rateLimitedCount = 1;

        assertThat(client(Duration.ZERO).getOriginProduct("token-1", "1").path("name").asString()).isEqualTo("원피스");
        assertThat(requestCount).isEqualTo(2);
    }

    @Test
    void 다시_시도해도_호출_한도면_실패한다() {
        responseBody = "{\"code\":\"GW.RATE_LIMIT\"}";
        rateLimitedCount = 5;

        assertReason(Reason.RATE_LIMITED, () -> client(Duration.ZERO).getOriginProduct("token-1", "1"));
        assertThat(requestCount).isEqualTo(2);
    }

    @Test
    void 상품_조회_사이에_간격을_둔다() {
        status = 200;
        responseBody = "{\"originProduct\":{\"name\":\"원피스\"}}";
        SmartstoreApiClientImpl client = client(Duration.ofMillis(200));

        long start = System.nanoTime();
        client.getOriginProduct("token-1", "1");
        client.getOriginProduct("token-1", "2");
        client.getOriginProduct("token-1", "3");

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(400));
    }

    private void assertReason(Reason reason, ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(SmartstoreApiException.class, e -> assertThat(e.getReason()).isEqualTo(reason));
    }

    private void assertFailsWith(Reason reason) {
        assertReason(reason, this::issueToken);
    }
}
