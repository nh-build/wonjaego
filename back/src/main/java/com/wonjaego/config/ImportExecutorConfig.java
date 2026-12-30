package com.wonjaego.config;

import java.util.concurrent.Executor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

// 요청 안에서 끝내지 않는 상품 가져오기 작업이 도는 곳. 한 번에 하나씩 돌려, 같은 셀러가 버튼을 두 번 눌러도
// 두 작업이 동시에 재고를 맞추지 않게 하고 네이버 호출 간격(SmartstoreApiClientImpl)도 지킨다.
@Configuration
public class ImportExecutorConfig {

    public static final String IMPORT_EXECUTOR = "importExecutor";

    // defaultCandidate = false: 이름으로 고를 때만 쓰인다. Spring Boot 기본 실행기를 대신하지 않게 한다.
    @Bean(name = IMPORT_EXECUTOR, defaultCandidate = false)
    public Executor importExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setThreadNamePrefix("import-");
        return executor;
    }
}
