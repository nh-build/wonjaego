package com.wonjaego.product;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

/**
 * 저장소 검증 모드. `--wonjaego.photo-storage.verify=true` 와 웹 서버 없이(`--spring.main.web-application-type=none`)
 * 띄우면 검증 요약을 로그로 남기고 종료한다. 빠진 파일이 있으면 종료 코드 1. 기존 사진 일회성 작업과 같은 방식이다.
 */
@Component
@ConditionalOnProperty(name = "wonjaego.photo-storage.verify", havingValue = "true")
@RequiredArgsConstructor
public class PhotoStorageVerificationRunner implements ApplicationRunner {

    private final PhotoStorageVerificationService verificationService;
    private final ConfigurableApplicationContext context;

    @Override
    public void run(ApplicationArguments args) {
        int missing = verificationService.verify().missingProductIds().size();
        System.exit(SpringApplication.exit(context, () -> missing > 0 ? 1 : 0));
    }
}
