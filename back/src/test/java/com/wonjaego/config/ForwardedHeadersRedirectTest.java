package com.wonjaego.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

// 앱이 HTTPS 프록시(Codespaces 포트 포워딩, 운영 리버스 프록시) 뒤에 있을 때, 가입 후 리다이렉트가
// 내부 주소(http://localhost:8080)가 아니라 사용자가 접속한 공개 주소로 나가야 한다.
// 내부 주소로 나가면 폰 브라우저가 자기 자신의 localhost 로 이동해, 계정은 만들어졌는데 화면은
// "연결할 수 없음"이 되어 가입이 안 된 것처럼 보인다. RemoteIpValve(forward-headers-strategy=native)는
// Tomcat 레벨이라 MockMvc 로는 재현되지 않아 실제 포트로 띄워 확인한다.
// 실제 포트로 띄우는 테스트는 @Transactional 롤백이 없어 가입한 Member가 커밋된다. 다른 테스트와 같은
// 메모리 DB를 쓰면 그 Member가 남아 "회원이 0명일 때만" 도는 샘플 데이터 테스트(BaseInitDataTest)를
// 실행 순서에 따라 깨뜨린다 — 이 테스트 전용 DB로 격리한다.
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:forwarded-headers-test;DB_CLOSE_DELAY=-1")
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class ForwardedHeadersRedirectTest {

    private static final Pattern CSRF = Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"");
    private static final Pattern SESSION = Pattern.compile("(JSESSIONID=[^;]+)");

    @LocalServerPort
    private int port;

    @Test
    void 프록시_뒤에서_가입하면_공개_주소의_로그인_화면으로_리다이렉트된다() throws Exception {
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        String base = "http://127.0.0.1:" + port;

        HttpResponse<String> form = client.send(proxied(HttpRequest.newBuilder(URI.create(base + "/signup"))).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        Matcher csrf = CSRF.matcher(form.body());
        assertThat(csrf.find()).as("가입 폼에 CSRF 토큰").isTrue();
        String cookie = form.headers().allValues("set-cookie").stream()
                .map(SESSION::matcher).filter(Matcher::find).map(m -> m.group(1)).findFirst().orElseThrow();

        String body = "_csrf=" + csrf.group(1)
                + "&username=proxyuser1&email=proxyuser1%40example.com&password=Passw0rd%2123&businessName=x"
                + "&agreeTermsOfService=true&agreePrivacyCollection=true&agreeAgeOver14=true";
        HttpResponse<Void> signup = client.send(proxied(HttpRequest.newBuilder(URI.create(base + "/signup")))
                        .header("Cookie", cookie)
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.discarding());

        assertThat(signup.statusCode()).isEqualTo(302);
        String location = signup.headers().firstValue("location").orElseThrow();
        assertThat(URI.create(base).resolve(location).toString())
                .isEqualTo("https://shop.example.com/login?registered");
    }

    private static HttpRequest.Builder proxied(HttpRequest.Builder builder) {
        return builder.header("X-Forwarded-Proto", "https")
                .header("X-Forwarded-Host", "shop.example.com")
                .header("X-Forwarded-For", "203.0.113.7");
    }
}
