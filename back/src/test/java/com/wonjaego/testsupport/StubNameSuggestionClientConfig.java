package com.wonjaego.testsupport;

import com.wonjaego.ai.NameSuggestionClient;
import com.wonjaego.ai.NameSuggestionFailedException;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class StubNameSuggestionClientConfig {

    public static final String FAILURE_TRIGGER_CATEGORY = "__FAIL__";

    @Bean
    @Primary
    public StubNameSuggestionClient stubNameSuggestionClient() {
        return new StubNameSuggestionClient();
    }

    /** 가짜 AI 클라이언트. 호출 횟수를 세어 "AI를 부르지 않았다"를 확인할 수 있다. */
    public static class StubNameSuggestionClient implements NameSuggestionClient {

        private final AtomicInteger calls = new AtomicInteger();

        @Override
        public List<String> suggest(byte[] photoBytes, String mimeType, String category) {
            calls.incrementAndGet();
            if (FAILURE_TRIGGER_CATEGORY.equals(category)) {
                throw new NameSuggestionFailedException("stub-triggered failure for test");
            }
            // Echo category into the response so tests can assert it actually reached the
            // client, rather than just asserting a fixed canned response regardless of input.
            String suffix = (category == null || category.isBlank()) ? "" : "(" + category + ")";
            return List.of("이름1" + suffix, "이름2" + suffix, "이름3" + suffix);
        }

        public int callCount() {
            return calls.get();
        }
    }
}
