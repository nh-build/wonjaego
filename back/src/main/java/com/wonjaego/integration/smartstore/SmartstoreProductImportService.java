package com.wonjaego.integration.smartstore;

import com.wonjaego.channel.ChannelCredentialNotFoundException;
import com.wonjaego.channel.ChannelCredentialService;
import com.wonjaego.channel.ChannelType;
import com.wonjaego.config.ImportExecutorConfig;
import com.wonjaego.integration.external.ExternalProduct;
import com.wonjaego.integration.external.ExternalProductSyncService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

// 스마트스토어 상품 가져오기 작업. 상품마다 상세 조회가 필요하고 호출이 초당 2회로 묶여 있어 뒤에서 돈다(ADR 0013).
// 응답을 채널 중립적인 ExternalProduct로 바꾸는 일까지 하고, 저장은 ExternalProductSyncService가 맡는다.
@Slf4j
@Service
public class SmartstoreProductImportService {

    // 재고가 0이 되면 네이버가 OUTOFSTOCK으로 바꾸므로 SALE만 부르면 품절 상품이 빠진다.
    private static final List<String> IMPORTED_STATUS_TYPES = List.of("SALE", "OUTOFSTOCK");
    private static final int MAX_OPTION_GROUPS = 4;

    private final SmartstoreApiClient smartstoreApiClient;
    private final SmartstoreAuthService smartstoreAuthService;
    private final SmartstoreFailureGuide failureGuide;
    private final ChannelCredentialService channelCredentialService;
    private final ExternalProductSyncService externalProductSyncService;
    private final Executor importExecutor;

    public SmartstoreProductImportService(SmartstoreApiClient smartstoreApiClient,
                                          SmartstoreAuthService smartstoreAuthService,
                                          SmartstoreFailureGuide failureGuide,
                                          ChannelCredentialService channelCredentialService,
                                          ExternalProductSyncService externalProductSyncService,
                                          @Qualifier(ImportExecutorConfig.IMPORT_EXECUTOR) Executor importExecutor) {
        this.smartstoreApiClient = smartstoreApiClient;
        this.smartstoreAuthService = smartstoreAuthService;
        this.failureGuide = failureGuide;
        this.channelCredentialService = channelCredentialService;
        this.externalProductSyncService = externalProductSyncService;
        this.importExecutor = importExecutor;
    }

    // 작업을 시작만 하고 돌아온다. 결과는 ChannelCredential의 가져오기 상태로 남는다. "가져오는 중"이 커밋된 뒤에
    // 작업이 시작돼야 하므로 트랜잭션 안에서 부르지 않는다.
    public void start(Long memberId) {
        channelCredentialService.startImport(memberId, ChannelType.SMARTSTORE);
        importExecutor.execute(() -> run(memberId));
    }

    private void run(Long memberId) {
        try {
            importProducts(memberId);
        } catch (SmartstoreApiException e) {
            log.warn("스마트스토어 상품 가져오기 실패. memberId={}, reason={}", memberId, e.getReason());
            fail(memberId, failureGuide.importMessageFor(e.getReason()));
        } catch (ChannelCredentialNotFoundException e) {
            log.info("스마트스토어 연결이 해제돼 상품 가져오기를 멈춥니다. memberId={}", memberId);
            fail(memberId, "스마트스토어 연결이 해제돼 가져오기를 멈췄어요.");
        } catch (RuntimeException e) {
            log.error("스마트스토어 상품 가져오기 중 예상하지 못한 오류. memberId={}", memberId, e);
            fail(memberId, "상품을 저장하지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
    }

    private void fail(Long memberId, String reason) {
        channelCredentialService.failImport(memberId, ChannelType.SMARTSTORE, reason);
    }

    private void importProducts(Long memberId) {
        List<ExternalProduct> products = new ArrayList<>();
        int skippedCount = 0;
        for (String originProductNo : fetchOriginProductNos(memberId)) {
            Optional<JsonNode> found = fetchOriginProduct(memberId, originProductNo);
            if (found.isEmpty()) {
                continue;
            }
            JsonNode originProduct = found.get();
            Optional<ExternalProduct> product = toExternalProduct(originProductNo, originProduct);
            if (product.isPresent()) {
                products.add(product.get());
            } else {
                skippedCount++;
                log.info("[스마트스토어 가져오기 검증] 건너뜀: {} {}", originProductNo, originProduct.path("name").asString(""));
            }
        }
        externalProductSyncService.sync(memberId, ChannelType.SMARTSTORE, products);
        channelCredentialService.completeImport(memberId, ChannelType.SMARTSTORE, products.size(), skippedCount);
        log.info("스마트스토어 상품 {}건 가져오기 완료, {}건 건너뜀. memberId={}", products.size(), skippedCount, memberId);
    }

    // 페이지를 넘기는 사이 목록이 밀려 같은 상품이 두 번 올 수 있어 겹치는 번호는 한 번만 남긴다.
    private Set<String> fetchOriginProductNos(Long memberId) {
        Set<String> originProductNos = new LinkedHashSet<>();
        int pageNumber = 1;
        SmartstoreProductPage page;
        do {
            int current = pageNumber++;
            page = smartstoreAuthService.withToken(memberId,
                    token -> smartstoreApiClient.searchProducts(token, IMPORTED_STATUS_TYPES, current));
            originProductNos.addAll(page.originProductNos());
        } while (!page.last());
        return originProductNos;
    }

    // 목록을 받은 뒤 삭제된 상품은 빈 값이다. 처음부터 목록에 없던 상품처럼 다룬다.
    private Optional<JsonNode> fetchOriginProduct(Long memberId, String originProductNo) {
        try {
            return Optional.of(smartstoreAuthService.withToken(memberId,
                    token -> smartstoreApiClient.getOriginProduct(token, originProductNo)));
        } catch (SmartstoreApiException e) {
            if (e.getReason() != SmartstoreApiException.Reason.NOT_FOUND) {
                throw e;
            }
            log.info("가져오는 사이 삭제된 스마트스토어 상품을 뺍니다. originProductNo={}", originProductNo);
            return Optional.empty();
        }
    }

    // 재고 단위로 옮길 수 없는 상품은 빈 값이다: 표준형 옵션 상품(응답 모양 확인 후 별도 티켓)과, 조합이 모두
    // '사용 안 함'인 상품.
    private Optional<ExternalProduct> toExternalProduct(String originProductNo, JsonNode originProduct) {
        JsonNode detail = originProduct.path("detailAttribute");
        JsonNode optionInfo = detail.path("optionInfo");
        if (!optionInfo.path("optionStandards").isEmpty()) {
            return Optional.empty();
        }

        BigDecimal salePrice = originProduct.path("salePrice").asDecimal(BigDecimal.ZERO);
        String productCode = detail.path("sellerCodeInfo").path("sellerManagementCode").asString("");
        List<ExternalProduct.Variant> variants = new ArrayList<>();
        JsonNode combinations = optionInfo.path("optionCombinations");
        for (JsonNode combination : combinations) {
            if (combination.path("usable").asBoolean(true)) {
                variants.add(toVariant(combination, optionInfo.path("optionCombinationGroupNames"), salePrice, productCode));
            }
        }
        if (combinations.isEmpty()) {
            variants.add(new ExternalProduct.Variant(
                    originProductNo, List.of(), originProduct.path("stockQuantity").asInt(0), salePrice, productCode));
        }
        if (variants.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ExternalProduct(
                originProductNo,
                originProduct.path("name").asString(),
                originProduct.path("images").path("representativeImage").path("url").asString(null),
                variants));
    }

    private ExternalProduct.Variant toVariant(JsonNode combination, JsonNode groupNames, BigDecimal salePrice,
                                              String productCode) {
        List<ExternalProduct.Option> options = new ArrayList<>();
        for (int i = 1; i <= MAX_OPTION_GROUPS; i++) {
            String groupName = groupNames.path("optionGroupName" + i).asString("");
            String value = combination.path("optionName" + i).asString("");
            if (!groupName.isBlank() && !value.isBlank()) {
                options.add(new ExternalProduct.Option(groupName, value));
            }
        }
        String optionCode = combination.path("sellerManagerCode").asString("");
        return new ExternalProduct.Variant(
                combination.path("id").asString(),
                options,
                combination.path("stockQuantity").asInt(0),
                salePrice.add(combination.path("price").asDecimal(BigDecimal.ZERO)),
                optionCode.isBlank() ? productCode : optionCode);
    }
}
