package com.wonjaego.channel;

// 뒤에서 도는 상품 가져오기 작업의 상태. 요청 안에서 끝나는 지그재그 가져오기는 쓰지 않아 늘 NONE이다.
public enum ImportStatus {
    NONE,
    IMPORTING,
    COMPLETED,
    FAILED
}
