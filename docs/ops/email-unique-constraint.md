# 운영 DB: 회원 이메일 unique 제약 적용 절차

회원 이메일에 unique 제약(`uk_members_email`)을 건다. 이메일 하나로는 Member 하나만 가입할 수 있다(스펙 `.scratch/email-unique/spec.md`).

> **배포 전에 이 절차를 먼저 끝낸다.**
> 운영도 `spring.jpa.hibernate.ddl-auto=update`라서 앱이 뜰 때 제약 추가를 시도한다. 하지만 중복 이메일이 하나라도 있으면 **조용히 실패**(경고 로그만 남김)하고, 제약 없이 앱이 계속 뜬다. 그러니 앱이 알아서 걸어 줄 거라고 믿지 말고, 아래 6단계의 확인으로 제약이 실제로 생겼는지 본다.

> **개인정보 주의:** 확인 SQL의 결과에는 아이디·이메일이 나온다. 결과는 **서버에서만** 보고, 캡처나 복사로 공유할 때는 가린다.

## 0. 준비

- 서버에서 DB 콘솔에 접속한다. 예: `docker compose exec db mysql -u root -p wonjaego`
- 작업 전에 백업을 받는다. 예: `mysqldump ... wonjaego members > members-backup-YYYYMMDD.sql`. 백업 파일도 개인정보이므로 서버 밖으로 꺼내지 않고, 작업이 끝나면 지운다.

## 1. 확인 SQL 3종 (읽기 전용)

```sql
-- 1) 중복 이메일 그룹: 대소문자·앞뒤 공백 무시 (unique 제약이 판단하는 기준과 같음)
SELECT LOWER(TRIM(email)) AS normalized_email,
       COUNT(*)           AS accounts,
       GROUP_CONCAT(CONCAT(id, ':', username, ' (', created_at, ')') ORDER BY id SEPARATOR ', ') AS members
FROM members
WHERE email IS NOT NULL AND TRIM(email) <> ''
GROUP BY LOWER(TRIM(email))
HAVING COUNT(*) > 1
ORDER BY accounts DESC;

-- 2) 빈 문자열 이메일: NULL은 제약에 안 걸리지만 ''끼리는 서로 충돌함
SELECT id, username FROM members WHERE email IS NOT NULL AND TRIM(email) = '';

-- 3) 정규화(소문자·공백 제거)가 필요한 행 수: 1)이 0건이어도 이 값이 있으면 정규화 UPDATE를 먼저 실행
--    BINARY 비교가 꼭 필요하다: 기본 콜레이션(utf8mb4_0900_ai_ci)은 대소문자를 구분하지 않아서
--    그냥 email <> LOWER(email) 이라고 쓰면 'Nana@x.com' 같은 행을 놓치고 0을 돌려준다.
SELECT COUNT(*) AS needs_normalize FROM members WHERE BINARY email <> BINARY LOWER(TRIM(email));
```

## 2. 빈 문자열을 NULL로 (2번 결과가 있을 때만)

```sql
UPDATE members SET email = NULL WHERE email IS NOT NULL AND TRIM(email) = '';
```

NULL은 여러 개 있어도 제약에 걸리지 않는다. 앱도 빈 이메일을 NULL로 본다.

## 3. 정규화 UPDATE (3번 결과가 0보다 클 때)

```sql
UPDATE members SET email = LOWER(TRIM(email)) WHERE BINARY email <> BINARY LOWER(TRIM(email));
```

중복이 남아 있어도 이 UPDATE는 실패하지 않는다. 아직 제약이 없기 때문이다.

## 4. 중복이 나왔을 때의 판단 기준

1번 결과가 1건 이상이면 **제약을 걸지 말고 멈춘다.**

- 자동으로 합치거나 지우지 않는다. 어느 계정을 남길지는 운영자가 계정별 데이터를 보고 정한다.
- 계정별로 볼 것:
  - 상품 수와 마지막 입출고 기록
  - 최근 로그인 여부(접속 로그)
  - 요금제(구독)
  - 가입 시각
- 정리하는 방법은 둘 중 하나다.
  - 남기지 않을 계정의 주인에게 연락해, 그 계정을 탈퇴시키거나 이메일을 바꾸도록 합의한다.
  - 합의한 경우에만, 운영자가 그 계정의 이메일을 다른 주소로 바꾼다.
- 정리한 뒤 1번을 다시 실행해 **0건**인지 확인한다.

## 5. unique 키 추가

1번·2번이 0건이고 3번이 0인지 다시 확인한 뒤 실행한다.

```sql
ALTER TABLE members ADD CONSTRAINT uk_members_email UNIQUE (email);
```

키 이름은 반드시 `uk_members_email`이어야 한다. 엔티티(`Member.EMAIL_UNIQUE_KEY`)가 같은 이름을 선언하므로, 이름이 같으면 앱이 뜰 때 제약을 또 만들지 않는다. 가입 서비스도 이 이름으로 이메일 중복을 알아본다.

## 6. 적용 확인

```sql
SHOW CREATE TABLE members;
-- 출력에 다음 줄이 있어야 한다:  UNIQUE KEY `uk_members_email` (`email`)

SHOW INDEX FROM members WHERE Key_name = 'uk_members_email';
-- Non_unique = 0 인 행이 나와야 한다
```

그다음 앱을 배포하고 다음을 확인한다.
- 같은 이메일로 가입하면 "이미 가입된 이메일입니다"가 나온다.
- 앱 로그에 `uk_members_email` 관련 DDL 경고가 없다.

## 7. 실패 시 되돌리기

제약 때문에 문제가 생기면 제약만 삭제한다. 데이터는 그대로다.

```sql
ALTER TABLE members DROP INDEX uk_members_email;
```

- 제약을 지운 상태로 이 버전의 앱을 띄우면 `ddl-auto=update`가 제약을 다시 만들려고 한다. 되돌린 채로 운영하려면 이전 버전의 앱을 배포한다.
- 3단계 정규화(소문자·공백 제거)는 되돌릴 필요가 없다. 같은 메일함을 가리키는 값이고, 이전 버전 앱도 그대로 동작한다. 꼭 원래 값이 필요하면 0단계의 백업에서 복원한다.
