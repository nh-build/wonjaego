package com.wonjaego.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.testsupport.AuthTestSupport;
import com.wonjaego.testsupport.TestImages;
import java.util.Arrays;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.transaction.annotation.Transactional;

// 한 번 본 상품 사진·썸네일은 브라우저가 다시 받지 않는다. 화면이 쓰는 주소에는 저장 키에서 뽑은 버전이 붙어
// 사진을 바꾸면 주소가 바뀌므로, 긴 캐시를 줘도 예전 사진이 남아 보이지 않는다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Transactional
class ProductPhotoCacheTest {

    // Cache-Control 지시어는 순서와 상관없이 같은 뜻이라 집합으로 비교한다.
    private static final Set<String> LONG_CACHE = Set.of("private", "max-age=31536000", "immutable");
    private static final Set<String> REVALIDATE = Set.of("private", "no-cache");

    private static ResultMatcher cacheControl(Set<String> expected) {
        return result -> assertThat(directives(result.getResponse().getHeader("Cache-Control"))).isEqualTo(expected);
    }

    private static Set<String> directives(String headerValue) {
        return headerValue == null ? Set.of()
                : Arrays.stream(headerValue.split(",")).map(String::trim).collect(Collectors.toSet());
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ProductRepository productRepository;

    private Long createProduct(MockHttpSession session, String name) throws Exception {
        mockMvc.perform(multipart("/products").file(TestImages.smallJpegPhoto("p.jpg")).session(session).with(csrf())
                        .param("name", name).param("price", "1000"))
                .andExpect(status().is3xxRedirection());
        return productRepository.findAll().stream().filter(p -> p.getName().equals(name))
                .findFirst().orElseThrow().getId();
    }

    // 화면 HTML에 실제로 쓰인 사진 주소(버전 포함)를 꺼낸다.
    private String urlOnPage(MockHttpSession session, String page, String pathPattern) throws Exception {
        String html = mockMvc.perform(get(page).session(session)).andReturn().getResponse().getContentAsString();
        Matcher matcher = Pattern.compile("\"(" + pathPattern + "\\?v=[^\"]+)\"").matcher(html);
        assertThat(matcher.find()).as(page + " 에 버전이 붙은 " + pathPattern).isTrue();
        return matcher.group(1).replace("&amp;", "&");
    }

    @Test
    void 화면이_쓰는_버전_주소의_사진과_썸네일은_1년_캐시한다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "cache01", "password123", "가게");
        Long id = createProduct(session, "캐시상품");

        String thumbnailUrl = urlOnPage(session, "/products", "/products/" + id + "/photo/thumbnail");
        mockMvc.perform(get(thumbnailUrl).session(session))
                .andExpect(status().isOk())
                .andExpect(cacheControl(LONG_CACHE))
                .andExpect(header().doesNotExist("Pragma"))
                .andExpect(header().doesNotExist("Expires"));

        String photoUrl = urlOnPage(session, "/products/" + id, "/products/" + id + "/photo");
        mockMvc.perform(get(photoUrl).session(session))
                .andExpect(status().isOk())
                .andExpect(cacheControl(LONG_CACHE));
    }

    @Test
    void 버전이_없거나_맞지_않으면_현재_사진을_주되_매번_확인하게_한다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "cache02", "password123", "가게");
        Long id = createProduct(session, "버전상품");

        mockMvc.perform(get("/products/" + id + "/photo").session(session))
                .andExpect(status().isOk())
                .andExpect(cacheControl(REVALIDATE));
        mockMvc.perform(get("/products/" + id + "/photo").param("v", "old-version").session(session))
                .andExpect(status().isOk())
                .andExpect(cacheControl(REVALIDATE));
        mockMvc.perform(get("/products/" + id + "/photo/thumbnail").session(session))
                .andExpect(status().isOk())
                .andExpect(cacheControl(REVALIDATE));
        mockMvc.perform(get("/products/" + id + "/photo/thumbnail").param("v", "old-version").session(session))
                .andExpect(status().isOk())
                .andExpect(cacheControl(REVALIDATE));
    }

    @Test
    void 사진을_바꾸면_목록과_상세의_사진_주소가_바뀐다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "cache03", "password123", "가게");
        Long id = createProduct(session, "교체상품");
        String thumbnailBefore = urlOnPage(session, "/products", "/products/" + id + "/photo/thumbnail");
        String photoBefore = urlOnPage(session, "/products/" + id, "/products/" + id + "/photo");

        mockMvc.perform(multipart("/products/" + id + "/edit").file(TestImages.smallJpegPhoto("new.jpg"))
                        .session(session).with(csrf()).param("name", "교체상품").param("price", "1000"))
                .andExpect(status().is3xxRedirection());

        String thumbnailAfter = urlOnPage(session, "/products", "/products/" + id + "/photo/thumbnail");
        String photoAfter = urlOnPage(session, "/products/" + id, "/products/" + id + "/photo");
        assertThat(thumbnailAfter).isNotEqualTo(thumbnailBefore);
        assertThat(photoAfter).isNotEqualTo(photoBefore);
        // 예전 주소는 이제 버전이 맞지 않아 긴 캐시를 받지 않는다
        mockMvc.perform(get(thumbnailBefore).session(session))
                .andExpect(cacheControl(REVALIDATE));
    }

    @Test
    void 다른_회원의_사진_주소는_404이고_긴_캐시가_붙지_않는다() throws Exception {
        MockHttpSession owner = AuthTestSupport.signUpAndLogin(mockMvc, "cache04", "password123", "가게");
        Long id = createProduct(owner, "남의상품");
        String thumbnailUrl = urlOnPage(owner, "/products", "/products/" + id + "/photo/thumbnail");
        MockHttpSession other = AuthTestSupport.signUpAndLogin(mockMvc, "cache05", "password123", "가게");

        String cacheControl = mockMvc.perform(get(thumbnailUrl).session(other))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getHeader("Cache-Control");
        assertThat(cacheControl).doesNotContain("max-age=31536000");
    }
}
