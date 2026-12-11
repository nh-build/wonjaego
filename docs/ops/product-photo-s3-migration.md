# 운영: 상품 사진 저장소를 서버 디스크에서 S3로 이전

상품 사진과 썸네일을 서버 디스크(`data/product-photos`)에서 S3 비공개 버킷으로 옮긴다. 서버를 잃거나 옮겨도 사진이 남게 하려는 것이다.

달라지지 않는 것:
- 셀러가 보는 화면과 사진 주소(`/products/{id}/photo?v=…`)는 그대로다.
- 사진은 지금처럼 앱이 소유자를 확인한 뒤 S3에서 읽어 내보낸다. 미리 서명된 URL은 쓰지 않는다(ADR 0003 덧붙임).
- 저장소 키 규칙은 디스크와 S3가 같다. 그래서 폴더를 접두어 `product-photos/` 아래로 그대로 동기화하면 옮겨진다.

먼저 할 일: 기존 사진 일회성 작업(`docs/ops/product-photo-backfill.md`)을 디스크에서 끝낸다. 옮길 바이트가 줄고, 작업 중에 저장소가 바뀌는 위험이 없다.

> **개인정보 주의:** 검증 결과에는 빠진 파일이 있는 상품 id만 남는다. 버킷은 퍼블릭 액세스를 모두 차단한다. 사진 폴더 백업은 서버 밖으로 꺼내지 않고, 확인 기간이 끝나면 지운다.

아래 명령의 `<버킷>`은 실제 버킷 이름으로 바꾼다(예: `wonjaego-product-photos-<계정 id 끝 4자리>`, 전 세계에서 유일해야 한다).

## 1. EC2 리전 확인

개인정보처리방침의 국외 이전 항목에는 "호주 (시드니 리전)"이라고 적혀 있다(`templates/legal/privacy.html`). 버킷은 EC2와 같은 리전에 만든다.

```bash
# 서버에서 (IMDSv2)
TOKEN=$(curl -sX PUT http://169.254.169.254/latest/api/token -H "X-aws-ec2-metadata-token-ttl-seconds: 60")
curl -sH "X-aws-ec2-metadata-token: $TOKEN" http://169.254.169.254/latest/meta-data/placement/region; echo
```

- `ap-southeast-2`(시드니)이면 계속한다.
- **다른 리전이면 여기서 멈춘다.** 개인정보처리방침부터 실제 리전으로 바로잡은 뒤, 그 리전으로 아래를 진행한다(`S3_REGION`도 그 값으로).

## 2. 버킷 만들기 (AWS 콘솔 또는 관리자 권한의 AWS CLI)

```bash
aws s3api create-bucket --bucket <버킷> --region ap-southeast-2 \
  --create-bucket-configuration LocationConstraint=ap-southeast-2
# 퍼블릭 액세스 모두 차단
aws s3api put-public-access-block --bucket <버킷> --public-access-block-configuration \
  BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
# 기본 서버 측 암호화(SSE-S3)
aws s3api put-bucket-encryption --bucket <버킷> --server-side-encryption-configuration \
  '{"Rules":[{"ApplyServerSideEncryptionByDefault":{"SSEAlgorithm":"AES256"}}]}'
```

## 3. IAM 역할 만들고 인스턴스에 붙이기

앱은 액세스 키 없이 인스턴스 역할로 S3에 접근한다. `.env`에 AWS 키를 넣지 않는다.

1. 신뢰 대상이 EC2인 역할(예: `wonjaego-app`)을 만든다. 이미 인스턴스에 역할이 붙어 있으면 그 역할에 정책만 더한다.
2. 아래 인라인 정책을 붙인다. 권한은 객체의 읽기·쓰기·삭제를 접두어 아래로만 준다. 목록 권한(`ListBucket`)은 이 앱 전용 버킷에 조건 없이 준다(버킷에 다른 데이터를 두지 않는다). 접두어 조건을 달면 없는 객체 조회(HeadObject)가 다시 403이 될 수 있다. 목록 권한이 없으면 S3는 없는 객체에 404가 아니라 403을 돌려준다. 그러면 앱이 "파일 없음"을 오류로 보고, 동기화(`aws s3 sync`)도 할 수 없다.
   ```json
   {
     "Version": "2012-10-17",
     "Statement": [
       { "Effect": "Allow", "Action": ["s3:GetObject", "s3:PutObject", "s3:DeleteObject"],
         "Resource": "arn:aws:s3:::<버킷>/product-photos/*" },
       { "Effect": "Allow", "Action": "s3:ListBucket",
         "Resource": "arn:aws:s3:::<버킷>" }
     ]
   }
   ```
3. 인스턴스에 역할을 붙인다(콘솔: 인스턴스 → 작업 → 보안 → IAM 역할 수정).
4. **컨테이너가 IMDSv2로 역할 자격 증명을 받도록 hop 제한을 2로 올린다.** 도커 브리지 네트워크가 hop을 하나 더하기 때문에, 기본값 1이면 앱이 자격 증명을 못 받는다.
   ```bash
   aws ec2 modify-instance-metadata-options --instance-id <인스턴스 id> \
     --http-put-response-hop-limit 2 --http-endpoint enabled
   ```
5. 서버에서 확인한다: `aws sts get-caller-identity`의 Arn에 역할 이름이 보이면 된다. 서버에 AWS CLI가 없으면 먼저 설치한다.

## 4. 백업 후 S3로 동기화 (서버, docker-compose.yml 이 있는 폴더)

이 기능이 들어간 버전을 먼저 배포한다. 저장소 설정은 아직 `local`이다.

```bash
sudo cp -a data/product-photos data/product-photos-backup-$(date +%Y%m%d)
aws s3 sync data/product-photos s3://<버킷>/product-photos/
aws s3 ls s3://<버킷>/product-photos/ | wc -l;  ls data/product-photos | wc -l   # 두 수가 같아야 함
```

`sync`는 이어서 돌릴 수 있다. 다시 실행하면 빠진 파일만 올린다.

## 5. 검증: 빠진 키가 0인지

`.env`에 `S3_BUCKET=<버킷>`과 `S3_REGION`을 적는다. `STORAGE_TYPE`은 아직 `local`로 둔다. 그다음 검증 모드만 S3로 띄운다(웹 서버 없음, 끝나면 종료).

```bash
docker compose run --rm -e STORAGE_TYPE=s3 app \
  --wonjaego.photo-storage.verify=true --spring.main.web-application-type=none
echo "exit=$?"
```

- 로그: `상품 사진 저장소 검증: 상품 N건, 키 M개 확인, 빠진 파일이 있는 상품 0건 []`
- 종료 코드 0이면 빠진 파일이 없다. 1이면 대괄호 안의 상품 id에 빠진 파일이 있다. 단, 위 요약 줄이 로그에 없는데 1이면 검증이 아니라 실행 자체가 실패한 것이다(자격 증명·권한 오류 등). 스택트레이스를 본다. 4단계의 `sync`를 다시 돌리고 검증을 반복한다.
- 이 모드에서는 스케줄 작업(새벽 4시 정리 등)이 돌지 않아 본 앱과 겹치지 않는다.
- 자격 증명 오류가 나면 3단계의 역할 연결과 hop 제한을 확인한다.

## 6. 전환

사진이 깨지는 구간이 없도록 앱을 멈춘 상태에서 마지막 동기화를 한다(1~2분 중단, 사용량이 적은 시간에).

1. 앱을 멈춘다: `docker compose stop app`
2. 마지막 동기화: `aws s3 sync data/product-photos s3://<버킷>/product-photos/`
3. `.env`에서 `STORAGE_TYPE=s3`로 바꾸고 앱을 띄운다: `docker compose up -d app`
4. 검증 모드를 다시 돌린다. 이제 `.env`가 s3이므로 `-e STORAGE_TYPE=s3`는 없어도 된다. 빠진 상품이 0이어야 한다.

## 7. 화면 확인

셀러 계정(테스트 계정)으로 다음을 확인한다.
- 목록·검색의 썸네일, 상세의 사진이 뜬다.
- 새 상품을 사진과 함께 등록하면 S3에 객체 2개(사진·썸네일)가 생긴다: `aws s3 ls s3://<버킷>/product-photos/ | tail`
- 사진을 바꾸면 옛 객체가 지워진다.
- 상품을 삭제하면 그 상품의 객체가 지워진다.
- 개발자 도구에서 사진 응답의 `Cache-Control`이 `max-age=31536000, private, immutable`이다.

## 8. 디스크 폴더 남겨 두기

`data/product-photos`와 백업 폴더는 **30일** 동안 지우지 않는다. 되돌리기에 쓴다. docker-compose의 볼륨 연결도 그대로 둔다.

## 되돌리기

S3 전환 뒤에 문제가 생기면 다음 순서로 되돌린다.

1. 앱을 멈춘다: `docker compose stop app` (멈춘 뒤 동기화해야 그사이 S3에 올라온 사진이 빠지지 않는다)
2. 전환 이후 S3에만 올라간 사진을 디스크로 받는다: `sudo aws s3 sync s3://<버킷>/product-photos/ data/product-photos/`
3. `.env`에서 `STORAGE_TYPE=local`로 바꾸고 `docker compose up -d app`
4. 검증 모드(`-e STORAGE_TYPE=s3` 없이)로 디스크에 빠진 키가 0인지 확인한다. 0이 아니면 앱을 멈추고 2단계를 다시 한다.

S3에 있는 동안 지운 사진(교체·삭제·탈퇴)은 디스크에 그대로 남는다. 가리키는 상품이 없는 파일이라 해는 없고, 공간만 차지한다.

## 9. 정리 (30일 뒤, 문제가 없으면)

```bash
sudo rm -rf data/product-photos-backup-YYYYMMDD
```
`data/product-photos` 폴더 자체는 되돌리기 기간이 끝났다고 판단하면 지운다. 볼륨 연결은 남겨 둬도 해가 없다.

## 로컬 리허설 기록 (2026-12-11)

MinIO 공식 이미지는 공개 레지스트리에서 더는 받을 수 없어, S3 호환 서버 `adobe/s3mock:5.2.3` 컨테이너로 리허설했다. 동기화에는 `amazon/aws-cli` 컨테이너를 썼다.

리허설 순서와 결과:
1. 디스크 저장으로 상품 2개를 등록했다.
2. 백업 후 `sync`했다(객체 4개).
3. 검증 모드 결과
   - 처음에는 0건이고 종료 코드 0이었다.
   - 객체 하나를 지우자 그 상품 id 1건이 나오고 종료 코드 1이었다.
   - 다시 `sync`하자 0건이었다.
4. s3로 전환한 뒤에는 디스크를 비운 상태에서도 목록·상세가 정상으로 표시됐다. 등록한 사진은 S3에만 생겼고, 사진 교체와 상품 삭제로 옛 객체가 지워졌다.
5. 되돌리기(S3에서 디스크로 `sync`한 뒤 local로 전환)를 하자 검증 결과 0건이었고 화면도 정상이었다.
