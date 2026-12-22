package com.wonjaego.integration.external;

import static org.assertj.core.api.Assertions.assertThat;

import com.wonjaego.channel.ChannelType;
import com.wonjaego.legal.ConsentItem;
import com.wonjaego.member.MemberService;
import com.wonjaego.movement.Movement;
import com.wonjaego.movement.MovementRepository;
import com.wonjaego.movement.MovementType;
import com.wonjaego.product.Product;
import com.wonjaego.product.ProductRepository;
import com.wonjaego.product.ProductVariant;
import com.wonjaego.product.ProductVariantEditForm;
import com.wonjaego.product.ProductVariantRepository;
import com.wonjaego.product.ProductVariantService;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@ActiveProfiles("test")
@SpringBootTest
@Transactional
class ExternalProductSyncServiceTest {

    @Autowired
    private ExternalProductSyncService externalProductSyncService;

    @Autowired
    private MemberService memberService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductVariantRepository productVariantRepository;

    @Autowired
    private ProductVariantService productVariantService;

    @Autowired
    private MovementRepository movementRepository;

    @Test
    void 상품의_외부_채널과_채널_태그와_메모는_넘긴_채널_것으로_정해진다() {
        Long memberId = createMember("extsync1");

        sync(memberId, variant("V1", "블랙", 7, null));

        Product product = onlyProduct(memberId);
        assertThat(product.getExternalChannelType()).isEqualTo(ChannelType.SMARTSTORE);
        List<Movement> movements = movementRepository.findAllByProductIdWithChannelAndVariant(product.getId());
        assertThat(movements).singleElement().satisfies(movement -> {
            assertThat(movement.getType()).isEqualTo(MovementType.INBOUND);
            assertThat(movement.getQuantityChange()).isEqualTo(7);
            assertThat(movement.getSalesChannel().getName()).isEqualTo("스마트스토어");
            assertThat(movement.getMemo()).isEqualTo("채널 임포트(스마트스토어)");
        });
    }

    @Test
    void 새로_가져온_조합의_SKU에_판매자_관리코드가_채워진다() {
        Long memberId = createMember("extsync2");

        sync(memberId, variant("V1", "블랙", 1, " CODE-1 "));

        assertThat(variantOf(memberId, "V1").getSku()).isEqualTo("CODE-1");
    }

    @Test
    void 다시_가져올_때_비어_있던_SKU는_채워지고_이미_있는_SKU는_그대로_남는다() {
        Long memberId = createMember("extsync3");
        sync(memberId, variant("V1", "블랙", 1, null), variant("V2", "화이트", 1, null));
        ProductVariantEditForm form = new ProductVariantEditForm();
        form.setSku("MY-SKU");
        productVariantService.update(memberId, variantOf(memberId, "V1").getId(), form);

        sync(memberId, variant("V1", "블랙", 1, "CODE-1"), variant("V2", "화이트", 1, "CODE-2"));

        assertThat(variantOf(memberId, "V1").getSku()).isEqualTo("MY-SKU");
        assertThat(variantOf(memberId, "V2").getSku()).isEqualTo("CODE-2");
    }

    @Test
    void 판매자_관리코드가_공백이면_SKU는_비어_있다() {
        Long memberId = createMember("extsync4");

        sync(memberId, variant("V1", "블랙", 1, " "));

        assertThat(variantOf(memberId, "V1").getSku()).isNull();
    }

    // SKU는 셀러 안에서 하나뿐이어야 한다. 여러 조합이 같은 관리코드를 쓰면(상품 관리코드를 함께 쓰는 경우 등)
    // 가져오기 전체가 실패하는 대신 먼저 온 조합에만 채운다.
    @Test
    void 이미_쓰인_판매자_관리코드는_SKU로_채우지_않고_가져오기는_계속된다() {
        Long memberId = createMember("extsync5");

        sync(memberId, variant("V1", "블랙", 3, "SAME"), variant("V2", "화이트", 4, "SAME"));
        productVariantRepository.flush();

        assertThat(variantOf(memberId, "V1").getSku()).isEqualTo("SAME");
        assertThat(variantOf(memberId, "V2").getSku()).isNull();
        assertThat(variantOf(memberId, "V2").getStockQuantity()).isEqualTo(4);
    }

    private Long createMember(String username) {
        return memberService.signUp(username, "password123", "가게-" + username, null, ConsentItem.required()).getId();
    }

    private void sync(Long memberId, ExternalProduct.Variant... variants) {
        externalProductSyncService.sync(memberId, ChannelType.SMARTSTORE,
                List.of(new ExternalProduct("P1", "린넨 원피스", null, Arrays.asList(variants))));
    }

    private static ExternalProduct.Variant variant(String externalId, String color, int quantity, String sellerCode) {
        return new ExternalProduct.Variant(externalId, List.of(new ExternalProduct.Option("색상", color)),
                quantity, new BigDecimal("10000"), sellerCode);
    }

    private Product onlyProduct(Long memberId) {
        List<Product> products = productRepository.findAllByMemberId(memberId);
        assertThat(products).hasSize(1);
        return products.get(0);
    }

    private ProductVariant variantOf(Long memberId, String externalId) {
        return productVariantRepository
                .findByProductIdAndExternalItemId(onlyProduct(memberId).getId(), externalId).orElseThrow();
    }
}
