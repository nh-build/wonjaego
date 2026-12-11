package com.wonjaego.plan;

public class PastExpiryDateException extends RuntimeException {

    public PastExpiryDateException() {
        super("만료일은 오늘 또는 그 이후 날짜여야 합니다.");
    }
}
