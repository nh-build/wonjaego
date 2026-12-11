package com.wonjaego.product;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 기존 사진 일회성 작업을 실행하는 모드. `--wonjaego.photo-backfill.mode=dry-run`(미리보기) 또는 `=run`(실행)을
 * 주고 웹 서버 없이(`--spring.main.web-application-type=none`) 띄우면, 작업 후 요약을 로그로 남기고 종료한다.
 * 설정이 없으면 이 빈은 만들어지지 않는다. 절차는 docs/ops/product-photo-backfill.md.
 */
@Component
@ConditionalOnProperty(name = "wonjaego.photo-backfill.mode")
@RequiredArgsConstructor
public class ProductPhotoBackfillRunner implements ApplicationRunner {

    private final ProductPhotoBackfillService backfillService;
    private final ConfigurableApplicationContext context;
    private final Environment environment;

    @Override
    public void run(ApplicationArguments args) {
        String mode = environment.getProperty("wonjaego.photo-backfill.mode");
        if (!"dry-run".equals(mode) && !"run".equals(mode)) {
            throw new IllegalArgumentException("wonjaego.photo-backfill.mode 는 dry-run 또는 run 이어야 합니다: " + mode);
        }
        int failed = backfillService.run("dry-run".equals(mode)).failed();
        // 예상하지 못한 오류가 있었으면 종료 코드 1 — 운영자가 로그를 다시 보게 한다(파일 없음 등 예상된 건너뜀은 0).
        System.exit(SpringApplication.exit(context, () -> failed > 0 ? 1 : 0));
    }
}
