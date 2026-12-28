package com.wonjaego.channel;

// The fixed set of platforms selectable on the 채널 연동 screen. Distinct from SalesChannel
// (a seller's free-text channel tag, ADR 0005) — this enumerates platforms wonjaego knows how
// to talk to via API, not channels a seller has manually registered. Role is no longer a
// static property of the platform — see ChannelCredential.role, which a seller sets per
// connection on the management screen. Whether a seller may connect a platform depends on the
// seller, so that lives in ChannelAvailability, not here.
public enum ChannelType {

    ZIGZAG("지그재그"),
    SMARTSTORE("스마트스토어"),
    COUPANG("쿠팡"),
    ABLY("에이블리");

    private final String label;

    ChannelType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
