package com.wonjaego.testsupport;

import com.wonjaego.config.ImportExecutorConfig;
import java.util.concurrent.Executor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

// 뒤에서 도는 상품 가져오기를 요청 스레드에서 바로 끝내, 버튼 요청 하나로 결과까지 확인하게 한다.
@TestConfiguration
public class SyncImportExecutorConfig {

    @Bean
    @Primary
    @Qualifier(ImportExecutorConfig.IMPORT_EXECUTOR)
    public Executor syncImportExecutor() {
        return Runnable::run;
    }
}
