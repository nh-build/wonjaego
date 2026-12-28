package com.wonjaego.integration.smartstore;

import com.wonjaego.integration.smartstore.SmartstoreApiException.Reason;
import java.net.http.HttpClient;
import java.time.Duration;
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

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public SmartstoreApiClientImpl(@Value("${wonjaego.smartstore.base-url}") String baseUrl) {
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
            throw new SmartstoreApiException(reasonOf(e.getStatusCode()), "스마트스토어 토큰 발급 실패: " + e.getStatusCode(), e);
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

    private static Reason reasonOf(HttpStatusCode status) {
        return switch (status.value()) {
            case 400, 401 -> Reason.AUTH_FAILED;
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
