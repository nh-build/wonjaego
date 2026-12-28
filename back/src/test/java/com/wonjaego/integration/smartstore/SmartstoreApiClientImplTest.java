package com.wonjaego.integration.smartstore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.wonjaego.integration.smartstore.SmartstoreApiException.Reason;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 네이버는 등록한 IP에서만 부를 수 있어 로컬 서버로 응답을 흉내 낸다. 요청 모양과 HTTP 상태 → 실패 종류를 확인한다.
class SmartstoreApiClientImplTest {

    private static final String SECRET = "$2a$04$abcdefghijklmnopqrstuv";

    private HttpServer server;
    private int status;
    private String responseBody;
    private String requestPath;
    private String requestContentType;
    private String requestBody;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requestPath = exchange.getRequestURI().toString();
            requestContentType = exchange.getRequestHeaders().getFirst("Content-Type");
            requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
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
        String baseUrl = "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort();
        return new SmartstoreApiClientImpl(baseUrl).issueToken("my-app", SECRET);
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

    private void assertFailsWith(Reason reason) {
        assertThatThrownBy(this::issueToken)
                .isInstanceOfSatisfying(SmartstoreApiException.class, e -> assertThat(e.getReason()).isEqualTo(reason));
    }
}
