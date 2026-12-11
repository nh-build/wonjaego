# 운영: 기존 상품 사진 축소·썸네일 일회성 작업

썸네일 기능(상품 사진 최적화 티켓 02) **이전에** 올린 상품 사진은 받은 원본 그대로이고 썸네일이 없다. 이 작업은 그 사진들을 업로드 때와 같은 규칙으로 처리한다.
- 긴 변이 1600px을 넘으면 JPEG로 줄인다. 새 파일로 저장하고 Product가 새 키를 가리키게 바꾼 뒤, 옛 파일을 지운다.
- 썸네일(긴 변 300px)이 없으면 만든다.

작업 전에도 화면은 깨지지 않는다. 썸네일이 없는 사진은 저장된 사진으로 대신 보인다. 이 작업은 목록 속도와 데이터 사용량을 위한 것이다.

> **개인정보 주의:** 작업 로그에는 Product id와 건너뛴 이유만 남는다. 백업 폴더는 상품 사진이므로 서버 밖으로 꺼내지 않고, 확인이 끝나면 지운다.

## 성질

- **여러 번 실행해도 결과가 같다.** 이미 1600px 이하이고 썸네일이 있으면 건너뛴다. 중간에 끊기면 그대로 다시 실행하면 된다.
- **Product 하나씩 처리한다.** 사진 키는 처음 읽은 값 그대로일 때만 바꾼다(조건부 UPDATE, 사진 키 두 컬럼만 씀). 처리하는 동안 셀러가 그 사진을 바꿨으면, 그 상품은 건너뛰고 이번에 만든 파일을 지운다. 셀러가 같은 순간에 고친 이름·가격은 덮어쓰지 않는다.
- **이 실행 모드에서는 스케줄 작업(새벽 4시 탈퇴 기록 정리 등)이 돌지 않는다.** 그래서 떠 있는 본 앱과 겹치지 않는다.
- **종료 코드**: 0은 정상이다. 파일 없음 같은 예상된 건너뜀도 0이다. 예상하지 못한 오류가 1건이라도 있으면 1이고, 이때는 로그의 스택트레이스를 확인한다.
- **문제 있는 사진은 건너뛴다.** 파일이 없거나 읽을 수 없으면 아무것도 지우지 않는다. 요약의 "건너뜀" 목록에 `productId`와 이유가 나온다.
- **사용량이 적은 시간(새벽)에 실행한다.** 사진마다 디코딩하므로 CPU를 쓴다. 앱은 계속 떠 있어도 된다.

## 0. 준비 (서버, docker-compose.yml 이 있는 폴더)

이 기능이 들어간 버전을 먼저 배포한다. 앱이 떠야 `products.thumbnail_key` 컬럼이 생긴다.

```bash
# 사진 폴더 백업 (되돌리기용)
sudo cp -a data/product-photos data/product-photos-backup-$(date +%Y%m%d)
du -sh data/product-photos data/product-photos-backup-*

```

DB 콘솔(`docker compose exec db mysql -u root -p wonjaego`)에서 사진 키 두 컬럼을 백업 테이블로 복사해 둔다. 작업은 이 두 컬럼만 바꾼다.

```sql
CREATE TABLE products_photo_keys_backup AS SELECT id, photo_key, thumbnail_key FROM products;
SELECT COUNT(*) FROM products_photo_keys_backup;   -- products 행 수와 같아야 함
```

## 1. 미리보기 (아무것도 바꾸지 않음)

```bash
docker compose run --rm app \
  --wonjaego.photo-backfill.mode=dry-run \
  --spring.main.web-application-type=none
```

로그 마지막에 다음 한 줄이 나오면 정상이다.

```
상품 사진 일회성 작업 미리보기: 대상 N건, 축소 A건, 썸네일 생성 B건, 변경 없음 C건, 건너뜀 D건 [...]
```

미리보기의 축소와 썸네일 생성 숫자는 "바꿀 대상 수"다. 건너뜀이 있으면 목록의 `productId`를 확인한다. 파일이 없는 상품은 이 작업으로 고칠 수 없다. 셀러가 사진을 다시 올리면 된다.

## 2. 실제 실행

```bash
docker compose run --rm app \
  --wonjaego.photo-backfill.mode=run \
  --spring.main.web-application-type=none
```

- 요약의 축소와 썸네일 생성 숫자가 미리보기와 거의 같아야 한다. 그사이 바뀐 사진만큼 차이가 날 수 있다.
- 같은 명령을 한 번 더 실행하면 축소 0건, 썸네일 생성 0건이어야 한다(여러 번 실행해도 결과가 같은지 확인).

## 3. 결과 확인

```sql
-- 썸네일이 없는 저장 사진 수 (건너뜀 건수와 같아야 함)
SELECT COUNT(*) FROM products WHERE photo_key IS NOT NULL AND thumbnail_key IS NULL;
```

```bash
du -sh data/product-photos   # 백업보다 작아졌는지
```

앱에서 상품 목록을 열어 사진이 보이는지 확인한다. 브라우저 개발자 도구로 보면 목록 이미지 주소가 `/photo/thumbnail?v=…`이다.

## 4. 되돌리기

작업 결과에 문제가 있으면 다음 순서로 되돌린다.

1. 앱을 멈춘다: `docker compose stop app`
2. 사진 폴더 백업을 현재 폴더 위에 덮어쓴다. 지우지 않으므로 백업 뒤에 셀러가 올린 새 사진도 남는다.
   ```bash
   sudo cp -a data/product-photos-backup-YYYYMMDD/. data/product-photos/
   ```
3. DB의 사진 키 두 컬럼을 0단계 백업 테이블로 되돌린다. 작업 시작 뒤 셀러가 수정한 상품은 셀러가 올린 사진을 지키려고 제외한다. 일회성 작업의 키 교체는 `updated_at`을 바꾸지 않고, 셀러의 수정은 바꾼다. 그래서 `updated_at`으로 구분할 수 있다.
   ```sql
   -- 미리 볼 행 수: 작업으로 키가 바뀐 상품
   SELECT COUNT(*) FROM products p JOIN products_photo_keys_backup b ON b.id = p.id
   WHERE NOT (p.photo_key <=> b.photo_key AND p.thumbnail_key <=> b.thumbnail_key);

   UPDATE products p JOIN products_photo_keys_backup b ON b.id = p.id
   SET p.photo_key = b.photo_key, p.thumbnail_key = b.thumbnail_key
   WHERE NOT (p.photo_key <=> b.photo_key AND p.thumbnail_key <=> b.thumbnail_key)
     AND p.updated_at < '작업_시작_시각';   -- 작업 뒤 셀러가 고친 상품은 제외
   ```
   - 썸네일만 문제라면 키 복원 대신 썸네일 키만 비워도 된다: `UPDATE products SET thumbnail_key = NULL;` 화면은 저장된 사진으로 대신 보인다.
4. 앱을 다시 띄운다: `docker compose start app`

## 5. 정리

확인이 끝나면(예: 1주 뒤) 사진 폴더 백업과 백업 테이블을 지운다.

```bash
sudo rm -rf data/product-photos-backup-YYYYMMDD
```
```sql
DROP TABLE products_photo_keys_backup;
```
