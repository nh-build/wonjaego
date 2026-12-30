package com.wonjaego.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.integration.smartstore.SmartstoreApiClient;
import com.wonjaego.integration.smartstore.SmartstoreApiException.Reason;
import com.wonjaego.member.Member;
import com.wonjaego.member.MemberRepository;
import com.wonjaego.movement.Movement;
import com.wonjaego.movement.MovementRepository;
import com.wonjaego.movement.MovementType;
import com.wonjaego.product.Product;
import com.wonjaego.product.ProductRepository;
import com.wonjaego.product.ProductVariant;
import com.wonjaego.product.ProductVariantRepository;
import com.wonjaego.testsupport.AuthTestSupport;
import com.wonjaego.testsupport.FakeSmartstoreApiClient;
import com.wonjaego.testsupport.StubSmartstoreApiClientConfig;
import com.wonjaego.testsupport.SyncImportExecutorConfig;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 스마트스토어 상품 가져오기: 관리 화면의 버튼에서 시작해 저장된 상품·재고와 화면에 보이는 결과까지 본다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import({StubSmartstoreApiClientConfig.class, SyncImportExecutorConfig.class})
@TestPropertySource(properties = {
        "wonjaego.smartstore.pilot-usernames=pilot01",
        "wonjaego.smartstore.server-ip=203.0.113.7"
})
@Transactional
class SmartstoreProductImportTest {

    private static final String PILOT = "pilot01";

    // 값과 모양은 네이버 원상품 조회 응답을 따른다. 상품 재고(999)는 조합 재고와 일부러 다르게 둔다.
    private static final String DRESS = """
            {
              "statusType": "SALE", "name": "린넨 원피스", "salePrice": 39000, "stockQuantity": 999,
              "images": { "representativeImage": { "url": "https://shop-phinf.pstatic.net/dress.jpg" } },
              "detailAttribute": {
                "sellerCodeInfo": { "sellerManagementCode": "DRESS" },
                "optionInfo": {
                  "optionSimple": [], "optionCustom": [], "standardOptionGroups": [], "optionStandards": [],
                  "optionCombinationGroupNames": { "optionGroupName1": "색상", "optionGroupName2": "사이즈" },
                  "optionCombinations": [
                    { "id": 101, "usable": true, "price": 0, "stockQuantity": 10, "sellerManagerCode": "DRESS-BK-S",
                      "optionName1": "블랙", "optionName2": "S" },
                    { "id": 102, "usable": true, "price": 2000, "stockQuantity": 5, "sellerManagerCode": "DRESS-BK-M",
                      "optionName1": "블랙", "optionName2": "M" }
                  ]
                }
              }
            }
            """;

    private static final String BAG = """
            {
              "statusType": "SALE", "name": "에코백", "salePrice": 12000, "stockQuantity": 7,
              "images": { "representativeImage": { "url": "https://shop-phinf.pstatic.net/bag.jpg" } },
              "detailAttribute": { "sellerCodeInfo": { "sellerManagementCode": "BAG-01" }, "optionInfo": {} }
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SmartstoreApiClient smartstoreApiClient;

    @Autowired
    private ChannelCredentialService channelCredentialService;

    @Autowired
    private ChannelCredentialRepository channelCredentialRepository;

    @Autowired
    private SalesChannelService salesChannelService;

    @Autowired
    private SalesChannelRepository salesChannelRepository;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductVariantRepository productVariantRepository;

    @Autowired
    private MovementRepository movementRepository;

    private MockHttpSession session;
    private Long memberId;
    private ChannelCredential credential;
    private String manageUrl;

    @BeforeEach
    void connectAsProductSource() throws Exception {
        fakeClient().reset();
        session = AuthTestSupport.signUpAndLogin(mockMvc, PILOT, "password123", "시험상점");
        memberId = memberRepository.findAll().stream()
                .filter(member -> member.getUsername().equals(PILOT)).map(Member::getId).findFirst().orElseThrow();
        credential = channelCredentialService.connect(memberId, ChannelType.SMARTSTORE, "app", "secret");
        channelCredentialService.changeRole(credential, ChannelRole.PRODUCT_SOURCE);
        manageUrl = "/channels/" + credential.getId();
    }

    private FakeSmartstoreApiClient fakeClient() {
        return (FakeSmartstoreApiClient) smartstoreApiClient;
    }

    private void importProducts() throws Exception {
        mockMvc.perform(post(manageUrl + "/import").session(session).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(manageUrl));
    }

    private ResultActions managePage() throws Exception {
        return mockMvc.perform(get(manageUrl).session(session)).andExpect(status().isOk());
    }

    private Product product(String originProductNo) {
        return productRepository.findByMemberIdAndExternalChannelTypeAndExternalProductId(
                memberId, ChannelType.SMARTSTORE, originProductNo).orElseThrow();
    }

    private Map<String, ProductVariant> variantsByLabel(Product product) {
        return productVariantRepository.findAllByProductIdWithOptions(product.getId()).stream()
                .collect(Collectors.toMap(ProductVariant::getOptionLabel, variant -> variant));
    }

    private List<Movement> movements(Product product) {
        return movementRepository.findAllByProductIdWithChannelAndVariant(product.getId());
    }

    @Test
    void 조합형_옵션_상품은_조합마다_재고와_가격을_가진_상품으로_들어온다() throws Exception {
        fakeClient().putProduct("1001", DRESS);

        importProducts();

        Product dress = product("1001");
        assertThat(dress.getName()).isEqualTo("린넨 원피스");
        assertThat(dress.getExternalImageUrl()).isEqualTo("https://shop-phinf.pstatic.net/dress.jpg");
        Map<String, ProductVariant> variants = variantsByLabel(dress);
        assertThat(variants).containsOnlyKeys("블랙 / S", "블랙 / M");
        ProductVariant small = variants.get("블랙 / S");
        assertThat(small.getOptionValues()).extracting(value -> value.getOptionGroup().getName())
                .containsExactlyInAnyOrder("색상", "사이즈");
        assertThat(small.getExternalItemId()).isEqualTo("101");
        assertThat(small.getStockQuantity()).isEqualTo(10);
        assertThat(small.getPrice()).isEqualByComparingTo("39000");
        assertThat(small.getSku()).isEqualTo("DRESS-BK-S");
        assertThat(variants.get("블랙 / M").getStockQuantity()).isEqualTo(5);
        assertThat(variants.get("블랙 / M").getPrice()).isEqualByComparingTo("41000");
        assertThat(movements(dress)).hasSize(2).allSatisfy(movement -> {
            assertThat(movement.getType()).isEqualTo(MovementType.INBOUND);
            assertThat(movement.getSalesChannel().getName()).isEqualTo("스마트스토어");
            assertThat(movement.getMemo()).isEqualTo("채널 임포트(스마트스토어)");
        });
    }

    @Test
    void 끝나면_관리_화면에_완료_시각과_상품_수가_보인다() throws Exception {
        fakeClient().putProduct("1001", DRESS);
        fakeClient().putProduct("1002", BAG);

        importProducts();

        assertThat(credential.getImportStatus()).isEqualTo(ImportStatus.COMPLETED);
        assertThat(credential.getImportStartedAt()).isNotNull();
        assertThat(credential.getLastImportedAt()).isNotNull();
        assertThat(credential.getLastImportedCount()).isEqualTo(2);
        managePage().andExpect(content().string(containsString("최근 2개 · ")));
    }

    @Test
    void 버튼_옆에_재고가_덮어써진다는_안내가_보인다() throws Exception {
        managePage()
                .andExpect(content().string(containsString("스마트스토어 상품 가져오기")))
                .andExpect(content().string(containsString("다시 가져오면 원재고 재고가 스마트스토어 재고 수량으로 맞춰져요")));
    }

    @Test
    void 옵션이_없는_상품은_상품_재고를_가진_조합_하나로_들어온다() throws Exception {
        fakeClient().putProduct("1002", BAG);

        importProducts();

        Map<String, ProductVariant> variants = variantsByLabel(product("1002"));
        assertThat(variants).containsOnlyKeys("");
        ProductVariant only = variants.get("");
        assertThat(only.getExternalItemId()).isEqualTo("1002");
        assertThat(only.getStockQuantity()).isEqualTo(7);
        assertThat(only.getPrice()).isEqualByComparingTo("12000");
        assertThat(only.getSku()).isEqualTo("BAG-01");
    }

    // 단독형·직접입력형 옵션은 재고 단위가 아니다.
    @Test
    void 단독형_옵션_상품은_옵션이_없는_상품처럼_들어온다() throws Exception {
        fakeClient().putProduct("1002", BAG.replace("\"optionInfo\": {}", """
                "optionInfo": { "optionSimple": [ { "id": 1, "groupName": "포장", "name": "선물 포장", "usable": true } ] }"""));

        importProducts();

        assertThat(variantsByLabel(product("1002"))).containsOnlyKeys("");
    }

    @Test
    void 옵션_관리코드가_없으면_상품_관리코드를_SKU로_쓴다() throws Exception {
        fakeClient().putProduct("1001", DRESS.replace("\"sellerManagerCode\": \"DRESS-BK-S\",", ""));

        importProducts();

        assertThat(variantsByLabel(product("1001")).get("블랙 / S").getSku()).isEqualTo("DRESS");
    }

    @Test
    void 품절_상품은_재고_0으로_들어오고_입출고_기록이_없다() throws Exception {
        fakeClient().putProduct("1002", BAG.replace("\"SALE\"", "\"OUTOFSTOCK\"").replace("\"stockQuantity\": 7", "\"stockQuantity\": 0"));

        importProducts();

        assertThat(variantsByLabel(product("1002")).get("").getStockQuantity()).isZero();
        assertThat(movements(product("1002"))).isEmpty();
    }

    @Test
    void 판매중과_품절_상품만_모든_페이지에서_가져온다() throws Exception {
        fakeClient().setPageSize(2);
        for (int i = 1; i <= 4; i++) {
            fakeClient().putProduct("200" + i, BAG.replace("BAG-01", "BAG-0" + i));
        }
        fakeClient().putProduct("2005", BAG.replace("\"SALE\"", "\"OUTOFSTOCK\""));
        fakeClient().putProduct("2006", BAG.replace("\"SALE\"", "\"SUSPENSION\""));
        fakeClient().putProduct("2007", BAG.replace("\"SALE\"", "\"CLOSE\""));

        importProducts();

        assertThat(productRepository.findAllByMemberId(memberId)).extracting(Product::getExternalProductId)
                .containsExactlyInAnyOrder("2001", "2002", "2003", "2004", "2005");
    }

    @Test
    void 사용_안_함_조합은_가져오지_않는다() throws Exception {
        fakeClient().putProduct("1001", DRESS.replace("\"id\": 102, \"usable\": true", "\"id\": 102, \"usable\": false"));

        importProducts();

        assertThat(variantsByLabel(product("1001"))).containsOnlyKeys("블랙 / S");
    }

    @Test
    void 옮길_수_없는_옵션_상품은_건너뛰고_그_수를_보여준다() throws Exception {
        fakeClient().putProduct("1002", BAG);
        fakeClient().putProduct("1003", BAG.replace("\"optionInfo\": {}", """
                "optionInfo": { "optionStandards": [ { "id": 1, "stockQuantity": 3, "usable": true } ] }"""));
        fakeClient().putProduct("1004", DRESS.replace("\"usable\": true", "\"usable\": false"));

        importProducts();

        assertThat(productRepository.findAllByMemberId(memberId)).extracting(Product::getExternalProductId)
                .containsExactly("1002");
        assertThat(credential.getLastImportedCount()).isEqualTo(1);
        assertThat(credential.getLastSkippedCount()).isEqualTo(2);
        managePage().andExpect(content().string(containsString("옵션을 옮길 수 없는 상품 2개는 건너뛰었어요")));
    }

    @Test
    void 다시_가져오면_중복_없이_갱신되고_재고는_차이만_조정된다() throws Exception {
        fakeClient().putProduct("1001", DRESS);
        importProducts();
        variantsByLabel(product("1001")).get("블랙 / S").assignSku("내가-정한-SKU");
        fakeClient().putProduct("1001", DRESS
                .replace("린넨 원피스", "린넨 롱 원피스")
                .replace("dress.jpg", "dress-new.jpg")
                .replace("39000", "42000")
                .replace("\"stockQuantity\": 10", "\"stockQuantity\": 6"));

        importProducts();

        assertThat(productRepository.findAllByMemberId(memberId)).hasSize(1);
        Product dress = product("1001");
        assertThat(dress.getName()).isEqualTo("린넨 롱 원피스");
        assertThat(dress.getExternalImageUrl()).endsWith("dress-new.jpg");
        Map<String, ProductVariant> variants = variantsByLabel(dress);
        assertThat(variants).hasSize(2);
        assertThat(variants.get("블랙 / S").getStockQuantity()).isEqualTo(6);
        assertThat(variants.get("블랙 / S").getPrice()).isEqualByComparingTo("42000");
        assertThat(variants.get("블랙 / S").getSku()).isEqualTo("내가-정한-SKU");
        assertThat(movements(dress)).hasSize(3)
                .anyMatch(movement -> movement.getType() == MovementType.ADJUSTMENT_OUT && movement.getQuantityChange() == -4);
    }

    @Test
    void 이번_목록에_없는_예전_상품은_그대로_둔다() throws Exception {
        fakeClient().putProduct("1001", DRESS);
        fakeClient().putProduct("1002", BAG);
        importProducts();
        fakeClient().removeProduct("1002");

        importProducts();

        assertThat(variantsByLabel(product("1002")).get("").getStockQuantity()).isEqualTo(7);
        assertThat(movements(product("1002"))).hasSize(1);
    }

    @Test
    void 이미_만든_스마트스토어_채널_태그가_있으면_그것을_쓴다() throws Exception {
        SalesChannel tag = salesChannelService.findOrCreateByName(memberId, "스마트스토어");
        fakeClient().putProduct("1002", BAG);

        importProducts();

        assertThat(salesChannelRepository.findAllByMemberId(memberId)).hasSize(1);
        assertThat(movements(product("1002")).get(0).getSalesChannel().getId()).isEqualTo(tag.getId());
    }

    @ParameterizedTest
    @CsvSource({
            "AUTH_FAILED, 애플리케이션 ID나 시크릿이 맞지 않아요",
            "IP_NOT_ALLOWED, 원재고 서버 IP(203.0.113.7) 등록과 상품 조회 권한을 확인해 주세요",
            "RATE_LIMITED, 잠시 후 다시 시도해 주세요",
            "TEMPORARY, 잠시 후 다시 시도해 주세요"
    })
    void 네이버_호출이_실패하면_이유가_보이고_예전_기록은_남는다(Reason reason, String message) throws Exception {
        fakeClient().putProduct("1002", BAG);
        importProducts();
        fakeClient().failWith(reason);

        importProducts();

        assertThat(credential.getImportStatus()).isEqualTo(ImportStatus.FAILED);
        assertThat(credential.getLastImportedCount()).isEqualTo(1);
        managePage()
                .andExpect(content().string(containsString("상품 가져오기가 실패했어요")))
                .andExpect(content().string(containsString(message)));
    }

    @Test
    void 가져오는_사이_삭제된_상품은_빼고_나머지를_가져온다() throws Exception {
        fakeClient().putProduct("1001", DRESS);
        fakeClient().putProduct("1002", BAG);
        fakeClient().deleteAfterListing("1001");

        importProducts();

        assertThat(credential.getImportStatus()).isEqualTo(ImportStatus.COMPLETED);
        assertThat(productRepository.findAllByMemberId(memberId)).extracting(Product::getExternalProductId)
                .containsExactly("1002");
    }

    @Test
    void 상품을_가져올_수_없는_역할로_바꾸면_실패_안내가_보이지_않는다() throws Exception {
        fakeClient().failWith(Reason.TEMPORARY);
        importProducts();

        channelCredentialService.changeRole(credential, ChannelRole.ORDER_SYNC);

        managePage().andExpect(content().string(not(containsString("상품 가져오기가 실패했어요"))));
    }

    @Test
    void 실패한_뒤_다시_성공하면_실패_안내가_사라진다() throws Exception {
        fakeClient().putProduct("1002", BAG);
        fakeClient().failWith(Reason.TEMPORARY);
        importProducts();
        fakeClient().failWith(null);

        importProducts();

        assertThat(credential.getImportStatus()).isEqualTo(ImportStatus.COMPLETED);
        managePage().andExpect(content().string(not(containsString("상품 가져오기가 실패했어요"))));
    }

    @Test
    void 가져오는_중이면_관리_화면에_보인다() throws Exception {
        channelCredentialService.startImport(memberId, ChannelType.SMARTSTORE);

        managePage().andExpect(content().string(containsString("가져오는 중이에요")));
    }

    @Test
    void 주문_연동_역할이면_거절한다() throws Exception {
        channelCredentialService.changeRole(credential, ChannelRole.ORDER_SYNC);

        assertRejected();
    }

    @Test
    void 연결이_해제돼_있으면_거절한다() throws Exception {
        channelCredentialService.disconnect(credential);

        assertRejected();
    }

    private void assertRejected() throws Exception {
        fakeClient().putProduct("1002", BAG);
        managePage().andExpect(content().string(not(containsString("스마트스토어 상품 가져오기"))));

        mockMvc.perform(post(manageUrl + "/import").session(session).with(csrf()))
                .andExpect(redirectedUrl(manageUrl))
                .andExpect(flash().attribute("error", containsString("연결된 스마트스토어만 상품을 가져올 수 있어요")));

        assertThat(credential.getImportStatus()).isEqualTo(ImportStatus.NONE);
        assertThat(productRepository.findAllByMemberId(memberId)).isEmpty();
    }
}
