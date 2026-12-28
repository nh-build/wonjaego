package com.wonjaego.channel;

// One row on the /channels connect-list screen. open is whether ChannelAvailability lets this
// seller connect the channel ("준비중" otherwise). credentialId is null unless connected —
// only a connected channel has a "관리" link (screen 2 needs the credential's id).
public record ChannelListItem(ChannelType channelType, boolean open, boolean connected, Long credentialId) {
}
