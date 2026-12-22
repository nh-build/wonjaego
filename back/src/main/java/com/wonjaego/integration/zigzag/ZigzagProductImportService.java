package com.wonjaego.integration.zigzag;

import com.wonjaego.channel.ChannelCredentialService;
import com.wonjaego.channel.ChannelType;
import com.wonjaego.channel.DecryptedCredential;
import com.wonjaego.integration.external.ExternalProduct;
import com.wonjaego.integration.external.ExternalProductSyncService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

// Fetches a member's Zigzag products and translates the GraphQL response into channel-neutral
// ExternalProducts. Saving them (find-or-create, 재고 맞추기, 채널 태그) is ExternalProductSyncService's job.
@Slf4j
@Service
public class ZigzagProductImportService {

    // product_list는 확인 결과(2026-08-23) 인자를 하나도 받지 않는다 — 페이지네이션은 물론
    // 날짜/판매상태/카테고리 같은 필터 인자도 공식 스키마(zigzag.kr/_openapi/openapi.graphql)에
    // 전혀 없다. 실제 계정으로 호출해봐도 응답 헤더·바디 어디에도 total_count/cursor 등
    // 다음 페이지를 가리키는 정보가 없고, 항상 최대 100건까지만 잘려서 온다(문서화되지 않은
    // 서버 측 하드캡으로 보임) — 지그재그 파트너센터에 문의 중. 그때까지는 100건을 넘는 셀러의
    // 경우 이 한계를 넘어설 방법이 없으므로, 정확히 캡에 걸린 것 같으면 로그로 경고한다.
    private static final int KNOWN_PRODUCT_LIST_CAP = 100;

    // item_list appears at two nesting levels: ProductList.item_list (products) and
    // Product.item_list (그 상품의 품목/SKU). attribute_list carries the option name/value pair
    // per 품목 (Item), inventory.quantity is its 가용 재고, site_list its site별 가격.
    private static final String PRODUCT_LIST_QUERY = """
            query {
              product_list {
                item_list {
                  id name sales_status display_status
                  image_list { image_url image_type }
                  site_list { site country original_price discount_price }
                  option_list { name value_list { value } }
                  item_list {
                    id name item_code sales_status
                    attribute_list { name value }
                    inventory { quantity }
                    site_list { site country sales_price original_price }
                  }
                }
              }
            }
            """;

    private final ZigzagOpenApiClient zigzagOpenApiClient;
    private final ChannelCredentialService channelCredentialService;
    private final ExternalProductSyncService externalProductSyncService;
    private final String baseUrl;

    public ZigzagProductImportService(ZigzagOpenApiClient zigzagOpenApiClient,
                                       ChannelCredentialService channelCredentialService,
                                       ExternalProductSyncService externalProductSyncService,
                                       @Value("${wonjaego.zigzag.base-url}") String baseUrl) {
        this.zigzagOpenApiClient = zigzagOpenApiClient;
        this.channelCredentialService = channelCredentialService;
        this.externalProductSyncService = externalProductSyncService;
        this.baseUrl = baseUrl;
    }

    @Transactional
    public ZigzagImportResult importProducts(Long memberId) {
        DecryptedCredential credential = channelCredentialService.getDecrypted(memberId, ChannelType.ZIGZAG);
        JsonNode data = zigzagOpenApiClient.query(credential.accessKey(), credential.secretKey(), baseUrl, PRODUCT_LIST_QUERY);

        List<ExternalProduct> products = new ArrayList<>();
        for (JsonNode zigzagProduct : data.path("product_list").path("item_list")) {
            products.add(toExternalProduct(zigzagProduct));
        }
        // 저장 전 검증 — 실제로 뭘 가져왔는지 로그로 먼저 남긴다. 이 환경엔 실제 지그재그 계정이
        // 없어 라이브로 눈으로 확인할 수는 없지만, 매핑이 잘못됐을 때 원인을 바로 알 수 있도록
        // 커밋 전에 항상 남기는 상시 로그로 둔다 (일회성 디버그 출력이 아님). SalesChannel
        // 생성조차 이 로그보다 먼저 DB에 쓰지 않도록 반영(sync)은 뒤에 둔다.
        products.forEach(this::logParsedProduct);

        externalProductSyncService.sync(memberId, ChannelType.ZIGZAG, products);

        int productCount = products.size();
        channelCredentialService.recordImport(memberId, ChannelType.ZIGZAG, productCount);
        log.info("지그재그 상품 {}건 가져오기 완료. memberId={}", productCount, memberId);
        if (productCount == KNOWN_PRODUCT_LIST_CAP) {
            log.warn("지그재그 상품이 정확히 {}건 조회됨 — product_list의 (문서화되지 않은) 상한에 걸려 "
                    + "실제로는 더 많은 상품이 있는데 잘렸을 수 있습니다. memberId={}", KNOWN_PRODUCT_LIST_CAP, memberId);
        }
        return new ZigzagImportResult(productCount);
    }

    private void logParsedProduct(ExternalProduct product) {
        log.info("[지그재그 가져오기 검증] 상품: {}", product.name());
        for (ExternalProduct.Variant variant : product.variants()) {
            String optionLabel = variant.options().stream()
                    .map(ExternalProduct.Option::value)
                    .dropWhile(String::isEmpty)
                    .collect(Collectors.joining(" / "));
            log.info("[지그재그 가져오기 검증]  - {} | 재고 {} | 가격 {}",
                    optionLabel.isEmpty() ? product.name() : optionLabel, variant.stockQuantity(), variant.price());
        }
    }

    private ExternalProduct toExternalProduct(JsonNode zigzagProduct) {
        List<ExternalProduct.Variant> variants = new ArrayList<>();
        for (JsonNode zigzagItem : zigzagProduct.path("item_list")) {
            variants.add(toExternalVariant(zigzagItem));
        }
        return new ExternalProduct(
                zigzagProduct.path("id").asString(),
                zigzagProduct.path("name").asString(),
                zigzagProduct.path("image_list").path(0).path("image_url").asString(null),
                variants);
    }

    private ExternalProduct.Variant toExternalVariant(JsonNode zigzagItem) {
        List<ExternalProduct.Option> options = new ArrayList<>();
        for (JsonNode attribute : zigzagItem.path("attribute_list")) {
            options.add(new ExternalProduct.Option(
                    attribute.path("name").asString(), attribute.path("value").asString()));
        }
        // item_code는 지금 SKU로 쓰지 않으므로 판매자 관리코드는 비워 넘긴다.
        return new ExternalProduct.Variant(
                zigzagItem.path("id").asString(),
                options,
                zigzagItem.path("inventory").path("quantity").asInt(0),
                itemPrice(zigzagItem),
                null);
    }

    // ItemSite.sales_price is deprecated in the real Open API schema (its own doc says the
    // openapi surface doesn't populate it — the actual price comes back via original_price)
    // — original_price is the field that actually carries real data despite the name.
    private BigDecimal itemPrice(JsonNode zigzagItem) {
        JsonNode firstSite = zigzagItem.path("site_list").path(0);
        return BigDecimal.valueOf(firstSite.path("original_price").asInt(0));
    }
}
