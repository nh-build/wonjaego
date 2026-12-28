package com.wonjaego.testsupport;

import com.wonjaego.integration.smartstore.SmartstoreApiClient;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class StubSmartstoreApiClientConfig {

    @Bean
    @Primary
    public SmartstoreApiClient smartstoreApiClient() {
        return new FakeSmartstoreApiClient();
    }
}
