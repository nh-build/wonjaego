package com.wonjaego.channel;

import com.wonjaego.common.UsernameList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// 셀러에게 어떤 ChannelType의 연동이 열려 있는지 정한다. 지그재그는 모두에게, 스마트스토어는 시험 운영 대상
// 셀러(wonjaego.smartstore.pilot-usernames)에게만 열려 있고(ADR 0013), 나머지는 "준비중"이다.
@Component
public class ChannelAvailability {

    private final UsernameList smartstorePilots;

    public ChannelAvailability(@Value("${wonjaego.smartstore.pilot-usernames:}") String smartstorePilotUsernames) {
        this.smartstorePilots = UsernameList.parse(smartstorePilotUsernames);
    }

    public boolean isOpen(ChannelType channelType, String username) {
        return switch (channelType) {
            case ZIGZAG -> true;
            case SMARTSTORE -> smartstorePilots.contains(username);
            case COUPANG, ABLY -> false;
        };
    }

    public Set<ChannelType> openTypes(String username) {
        return Arrays.stream(ChannelType.values())
                .filter(type -> isOpen(type, username))
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(ChannelType.class)));
    }
}
