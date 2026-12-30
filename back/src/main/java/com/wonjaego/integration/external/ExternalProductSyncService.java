package com.wonjaego.integration.external;

import com.wonjaego.channel.ChannelType;
import com.wonjaego.channel.SalesChannel;
import com.wonjaego.channel.SalesChannelService;
import com.wonjaego.member.Member;
import com.wonjaego.member.MemberRepository;
import com.wonjaego.movement.MovementService;
import com.wonjaego.movement.MovementType;
import com.wonjaego.product.OptionGroup;
import com.wonjaego.product.OptionGroupRepository;
import com.wonjaego.product.OptionValue;
import com.wonjaego.product.OptionValueRepository;
import com.wonjaego.product.Product;
import com.wonjaego.product.ProductRepository;
import com.wonjaego.product.ProductVariant;
import com.wonjaego.product.ProductVariantRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 외부 상품 반영 — 채널에서 가져온 상품·옵션·재고·가격을 원재고의 Product/ProductVariant에 만들거나 맞춘다.
// Every stock change still goes through MovementService (ADR 0001) — never a direct set.
// A previously-imported product/variant (matched by the channel's own id, see Product/ProductVariant
// external key fields) is updated in place rather than duplicated; its stock is reconciled to
// the freshly-fetched quantity via an ADJUSTMENT movement instead of a raw INBOUND, so re-running
// an import doesn't double-count stock already recorded on a previous run (ADR 0007).
@Slf4j
@Service
@RequiredArgsConstructor
public class ExternalProductSyncService {

    private final SalesChannelService salesChannelService;
    private final ProductRepository productRepository;
    private final ProductVariantRepository productVariantRepository;
    private final OptionGroupRepository optionGroupRepository;
    private final OptionValueRepository optionValueRepository;
    private final MemberRepository memberRepository;
    private final MovementService movementService;

    @Transactional
    public void sync(Long memberId, ChannelType channelType, List<ExternalProduct> externalProducts) {
        // 저장 전 검증 — 실제로 뭘 가져왔는지 DB에 쓰기 전에 남기는 상시 로그(일회성 디버그 출력이 아님). 실제 채널
        // 계정으로는 운영에서만 확인할 수 있어, 매핑이 잘못됐을 때 원인을 바로 찾기 위해서다.
        externalProducts.forEach(product -> logParsedProduct(channelType, product));

        SalesChannel channel = salesChannelService.findOrCreateByName(memberId, channelType.getLabel());
        String memo = "채널 임포트(" + channelType.getLabel() + ")";
        Member member = memberRepository.getReferenceById(memberId);

        for (ExternalProduct externalProduct : externalProducts) {
            Product product = syncProduct(member, channelType, externalProduct);
            for (ExternalProduct.Variant externalVariant : externalProduct.variants()) {
                syncVariant(memberId, channel, memo, product, externalVariant);
            }
        }
    }

    private void logParsedProduct(ChannelType channelType, ExternalProduct product) {
        log.info("[{} 가져오기 검증] 상품: {}", channelType.getLabel(), product.name());
        for (ExternalProduct.Variant variant : product.variants()) {
            String optionLabel = variant.options().stream()
                    .map(ExternalProduct.Option::value)
                    .dropWhile(String::isEmpty)
                    .collect(Collectors.joining(" / "));
            log.info("[{} 가져오기 검증]  - {} | 재고 {} | 가격 {}", channelType.getLabel(),
                    optionLabel.isEmpty() ? product.name() : optionLabel, variant.stockQuantity(), variant.price());
        }
    }

    private Product syncProduct(Member member, ChannelType channelType, ExternalProduct externalProduct) {
        Product product = productRepository
                .findByMemberIdAndExternalChannelTypeAndExternalProductId(
                        member.getId(), channelType, externalProduct.externalId())
                .orElseGet(() -> productRepository.save(
                        new Product(member, externalProduct.name(), channelType, externalProduct.externalId())));
        product.updateInfo(externalProduct.name());
        product.updateExternalImageUrl(externalProduct.imageUrl());
        return product;
    }

    private void syncVariant(Long memberId, SalesChannel channel, String memo, Product product,
                             ExternalProduct.Variant externalVariant) {
        ProductVariant existing = productVariantRepository
                .findByProductIdAndExternalItemId(product.getId(), externalVariant.externalId())
                .orElse(null);
        if (existing != null) {
            existing.updatePrice(externalVariant.price());
            fillSkuIfEmpty(memberId, existing, externalVariant.sellerCode());
            reconcileStock(memberId, channel, memo, existing, externalVariant.stockQuantity());
            return;
        }

        Set<OptionValue> optionValues = new LinkedHashSet<>();
        for (ExternalProduct.Option option : externalVariant.options()) {
            OptionGroup group = findOrCreateOptionGroup(product, option.name());
            optionValues.add(findOrCreateOptionValue(group, option.value()));
        }

        ProductVariant created = productVariantRepository.save(
                new ProductVariant(product, optionValues, externalVariant.price(), externalVariant.externalId()));
        fillSkuIfEmpty(memberId, created, externalVariant.sellerCode());
        if (externalVariant.stockQuantity() > 0) {
            movementService.record(memberId, created.getId(), channel.getId(), MovementType.INBOUND,
                    externalVariant.stockQuantity(), memo);
        }
    }

    // 셀러가 직접 넣은 SKU는 덮어쓰지 않는다. SKU는 셀러 안에서 하나뿐이어야 하므로(ProductVariant 유일 제약),
    // 다른 조합이 이미 쓰는 관리코드면 가져오기를 실패시키지 않고 비워 둔다.
    private void fillSkuIfEmpty(Long memberId, ProductVariant variant, String sellerCode) {
        if (variant.getSku() != null || sellerCode == null || sellerCode.isBlank()) {
            return;
        }
        String sku = sellerCode.trim();
        if (productVariantRepository.existsByMemberIdAndSkuAndIdNot(memberId, sku, variant.getId())) {
            log.warn("판매자 관리코드가 이미 다른 조합의 SKU로 쓰여 채우지 않습니다. memberId={}, variantId={}, sellerCode={}",
                    memberId, variant.getId(), sku);
            return;
        }
        variant.assignSku(sku);
    }

    private void reconcileStock(Long memberId, SalesChannel channel, String memo, ProductVariant variant,
                                int targetQuantity) {
        int delta = targetQuantity - variant.getStockQuantity();
        if (delta == 0) {
            return;
        }
        MovementType type = delta > 0 ? MovementType.ADJUSTMENT_IN : MovementType.ADJUSTMENT_OUT;
        movementService.record(memberId, variant.getId(), channel.getId(), type, Math.abs(delta), memo);
    }

    private OptionGroup findOrCreateOptionGroup(Product product, String name) {
        return optionGroupRepository.findByProductIdAndName(product.getId(), name)
                .orElseGet(() -> optionGroupRepository.save(new OptionGroup(product, name)));
    }

    private OptionValue findOrCreateOptionValue(OptionGroup group, String value) {
        return optionValueRepository.findByOptionGroupIdAndValue(group.getId(), value)
                .orElseGet(() -> optionValueRepository.save(new OptionValue(group, value)));
    }
}
