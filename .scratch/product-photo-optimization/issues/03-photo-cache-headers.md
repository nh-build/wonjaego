# 03 — 사진·썸네일 응답에 캐시 헤더 (사진을 바꾸면 주소가 바뀜)

**What to build:** 한 번 본 상품 사진과 썸네일은 브라우저가 다시 받지 않는다. 사진을 새로 바꾸면 화면이 새 주소를 쓰므로, 목록과 상세에 바로 새 사진이 보인다.

**Blocked by:** 02 — 서버가 썸네일(긴 변 300px)을 만들고 목록·검색 화면은 썸네일 쓰기

**Status:** done

- [x] 화면이 쓰는 사진·썸네일 주소에 버전을 붙인다. 버전은 저장 키에서 뽑은 값이라 사진을 바꾸면 달라진다.
- [x] 버전이 현재 사진과 맞으면 `Cache-Control: private, max-age=31536000, immutable`이다.
- [x] 버전이 없거나 맞지 않으면 현재 사진을 `Cache-Control: private, no-cache`로 준다.
- [x] Spring Security 기본 no-store 헤더가 이 응답에서 실제로 바뀐 것을 테스트로 확인한다.
- [x] 소유자 확인과 404 규칙은 그대로다. 오류 응답에는 긴 캐시가 붙지 않는다.
- [x] 채널 이미지 주소(외부 CDN)는 손대지 않는다.
- [x] MockMvc 테스트:
  - 버전이 맞을 때, 틀릴 때, 없을 때의 헤더
  - 사진 교체 후 목록·상세 HTML의 주소가 바뀌는지
  - 다른 회원 404 응답에 긴 캐시가 없는지

## Comments

구현 메모(2026-12-11):
- 버전은 파일 키 SHA-256의 앞 16자(hex)다. 키 형식(확장자, S3 접두어)에 기대지 않는다.
  - Product가 `resolveThumbnailUrl()`·`resolvePhotoUrl()`에서 `?v=`를 붙인다.
  - 현재 버전인지는 `isCurrentPhotoVersion`·`isCurrentThumbnailVersion`으로 판단한다.
- 헤더 값
  - 버전이 맞으면 `max-age=31536000, private, immutable`, 아니면 `no-cache, private`다.
  - Spring의 `CacheControl`이 쓰는 순서이고, 지시어 순서는 의미가 없다. 테스트도 지시어 집합으로 비교한다.
  - Spring Security 기본 헤더(no-store, Pragma, Expires)가 사라지는 것을 테스트로 확인했다.
  - 404는 Spring Security 기본값(no-store)을 그대로 쓴다.
- 서비스 워커는 확장자가 없는 사진 주소를 가로채지 않는다. sw.js에 주의 주석을 남겼다.
- 새 테스트(`ProductPhotoCacheTest`)를 먼저 쓰고 실패하는 것을 확인했다(red).
- 버전 없는 예전 주소는 ETag가 없어 재검증할 때마다 파일 전체를 다시 받는다. 화면은 항상 버전 주소를 쓰므로 그대로 두었다.
