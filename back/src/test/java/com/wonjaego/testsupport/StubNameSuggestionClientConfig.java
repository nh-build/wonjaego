package com.wonjaego.testsupport;

import com.wonjaego.ai.NameSuggestionClient;
import com.wonjaego.ai.NameSuggestionFailedException;
import java.util.List;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class StubNameSuggestionClientConfig {

    public static final String FAILURE_TRIGGER_CATEGORY = "__FAIL__";

    @Bean
    @Primary
    public NameSuggestionClient stubNameSuggestionClient() {
        return (photoBytes, mimeType, category) -> {
            if (FAILURE_TRIGGER_CATEGORY.equals(category)) {
                throw new NameSuggestionFailedException("stub-triggered failure for test");
            }
            // Echo category into the response so tests can assert it actually reached the
            // client, rather than just asserting a fixed canned response regardless of input.
            String suffix = (category == null || category.isBlank()) ? "" : "(" + category + ")";
            return List.of("이름1" + suffix, "이름2" + suffix, "이름3" + suffix);
        };
    }
}
